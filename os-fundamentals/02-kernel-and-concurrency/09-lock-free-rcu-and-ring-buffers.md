[← OS Fundamentals Index](../README.md) · Chapter 09 of 22 · Track: Kernel & Concurrency

# 09. Lock-Free Programming, RCU & Ring Buffers

> **Lock-free is not "a faster mutex."** You trade mutual exclusion for a hard **memory reclamation** problem—and Read-Copy-Update (RCU), seqlocks, and pre-allocated ring buffers are the three ways systems engineers make that bargain pay off on hot paths.

---

## 1. The Engineering Problem

A `ConcurrentHashMap` or `pthread_mutex_t` feels flat at one or two threads, then falls off a latency cliff when twelve cores push 40 million reads/sec under a 2 µs p99.9 budget.

Under contention, you are not paying for the lock instruction. You are paying to migrate the lock's cache line in the Modified state of the Modified-Exclusive-Shared-Invalid (MESI) coherence protocol across cores—and across Non-Uniform Memory Access (NUMA) sockets ([Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md), [Chapter 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)).

The classic LMAX Disruptor benchmark (500 million increments of a 64-bit counter on an Intel Core i7) captures the coherence ratios that still govern modern servers:

| Strategy | 500M Increments | Slowdown |
| :--- | :--- | :--- |
| 1 thread, no sync | 300 ms | 1× |
| 1 thread, uncontended lock | 10,000 ms | 33× |
| 2 threads, contended lock | 224,000 ms | **747×** |
| 1 thread, CAS loop | 5,700 ms | 19× |
| 2 threads, contended CAS | 30,000 ms | 100× |

Three costs stack to build that cliff:
- **Coherence traffic:** Every acquire steals the cache line across the interconnect.
- **Context switches:** A failed `pthread_mutex_lock` parks via `futex(FUTEX_WAIT)` and wakes cold on another core ([Chapter 07](07-scheduling-eevdf-cgroups-and-isolation.md)).
- **Lock convoying:** If the scheduler preempts a thread *while it holds a mutex*, every waiter stalls for milliseconds until the holder runs again. Your p99.9 is now your scheduler's tick.

Removing the mutex eliminates convoying because no thread's progress depends on another thread staying on-CPU. Yet the bill arrives immediately: if Thread 2 reads a node while Thread 1 unlinks and frees it, Thread 2 dereferences freed memory. Safe reclamation is the real problem of lock-free design.

---

## 2. The Mental Model in One Picture

Lock-free algorithms trade mutual exclusion for optimistic Compare-And-Swap (CAS) retries plus deferred memory reclamation. Progress guarantees form a strict ladder:

```text
PROGRESS GUARANTEES (strongest -> weakest)
  Wait-free        : EVERY thread finishes in bounded
                     steps (SPSC ring, fetch_add).
  Lock-free        : SOME thread always progresses;
                     losers retry (CAS retry loops).
  Obstruction-free : Runs to completion if ALONE;
                     can livelock under contention.
  Blocking (mutex) : Preempted holder stalls EVERYONE.

THE LOCK-FREE BARGAIN
  [Mutex]  T1: ==lock== (preempted -> all waiters stop)
           T2:   ..wait..|..wait..|==lock==

  [CAS]    T1: read -> CAS ok -> defer free(old)
           T2: read -> CAS fail -> retry -> CAS ok
           (preempt T2 -> T1 never stalls;
            BUT old node cannot be freed until all
            in-flight readers finish!)
```

---

## 3. How It Actually Works

### 3.1 CAS, Fetch-Add & Retry Herds

CAS executes `CAS(addr, expected, desired) -> bool` atomically: if `*addr == expected`, store `desired` and succeed; otherwise leave memory untouched, reload `expected`, and fail. Hardware MESI Read-For-Ownership (RFO) costs and memory ordering rules live in [Chapter 08](08-memory-models-barriers-and-futexes.md).

```c
uint64_t old = atomic_load_explicit(&c, relaxed);
uint64_t neu;
do {
    neu = old + 1;
} while (!atomic_compare_exchange_weak_explicit(
             &c, &old, neu, release, relaxed));
```

Use `_weak` inside loops and `_strong` when there is no retry loop. On failure, `old` is automatically refreshed with the current value, and `relaxed` failure ordering skips unnecessary fences.

| Platform | CAS Mechanism | Spurious Fail? |
| :--- | :--- | :--- |
| x86-64 | `LOCK CMPXCHG` | No |
| AArch64 (pre-8.1) | `LDXR` / `STXR` (LL/SC) | Yes |
| AArch64 + LSE | `CASAL`, `LDADD` | No |
| RISC-V (A ext.) | `LR`/`SC` or `AMO*` | Yes (`LR`/`SC`) |

Early 64-bit ARM used Load-Linked/Store-Conditional (LL/SC): any interrupt, context switch, or unrelated write to the same reservation granule makes `STXR` fail spuriously, so an allocation or function call inside a CAS loop can livelock. Modern ARMv8.1+ Large System Extensions (LSE) on AWS Graviton3/4 and Ampere servers provide single-instruction atomics (`CASAL`, `LDADD`) that can run as far-atomics at the shared cache. Build with `-moutline-atomics` or `-mcpu=neoverse-v2` so you do not silently fall back to LL/SC.

**Prefer `fetch_add` over CAS.** `LOCK XADD` (and JVM `AtomicInteger.incrementAndGet()`) is **wait-free**: hardware queues cores and every call commits once. A CAS loop (`AtomicInteger.updateAndGet()`) is only **lock-free**: under `n` contenders, expected attempts grow harmonically (`1 + 1/2 + ... + 1/n`), each causing a cross-core line steal. Mitigate contention in order: (1) shard per core (`LongAdder`, kernel per-CPU vars), (2) use `fetch_add`, (3) add exponential backoff with `_mm_pause()` (x86) or `WFE` (ARM) to yield Simultaneous Multithreading (SMT) pipeline slots.

### 3.2 The Worked ABA Bug & Memory Reclamation

CAS checks that a *word* equals `A`, not that the *world* stayed unchanged. If an address transitions `A → B → A` while a thread is preempted, CAS succeeds on stale assumptions. Consider a lock-free Treiber stack (`head → A → B → C`) where `pop()` loads `h = head` and `next = h->next`, then runs `CAS(&head, h, next)`:

```text
Initial: head -> A(0x1000) -> B(0x2000) -> C(0x3000)

t1  T1: reads h=0x1000 (A), next=0x2000 (B)
t2  T1: *** PREEMPTED ***
t3  T2: pop() -> A, pop() -> B, free(B) [0x2000 freed!]
t4  T2: push(A) [allocator reuses 0x1000 -> C]
        Live list is now: head -> A(0x1000) -> C(0x3000)
t5  T1: wakes, CAS(&head, 0x1000, 0x2000) -> SUCCEEDS!
        head now points to FREED memory 0x2000 (UAF!)
```

Fast per-thread allocators (`tcmalloc`, `jemalloc`, glibc `tcache`) make ABA *more* likely because they immediately hand back L1-hot freed addresses.

**Why tagged pointers are not enough.** Packing a version tag beside the pointer—either 128-bit `CMPXCHG16B` (`-mcx16`) / `CASP` (ARM LSE) or stealing the top 16 non-canonical bits of a 48-bit virtual address ([Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md), which wraps every 65,536 ops—6.5 ms at 10M ops/sec)—blocks T1's CAS at `t5`. It does **not** prevent a Use-After-Free (UAF) at `t1`: if T2 freed `A` before T1 dereferenced `h->next`, the read itself accessed freed memory. Tagging fixes the *decision*, not the *read*.

**Why `free()` is illegal in lock-free C/C++/Rust.** Java's garbage collector hides this by keeping objects alive while any thread holds a reference—at the price of GC pauses. Without a GC, naive `shared_ptr` reference counting stops UAF but destroys read scaling: every reader executes an atomic Read-Modify-Write (RMW) on the control block, turning reads into write contention. Production systems choose among three reclamation families:

| Scheme | Reader Cost | Garbage Bound | Stalled Reader |
| :--- | :--- | :--- | :--- |
| Refcounting | Atomic RMW/read | Immediate | Safe |
| Hazard Pointers | Store + full fence | **Bounded** | Safe |
| Epoch (EBR) | 1 relaxed store | Unbounded | Stalls all |
| RCU / QSBR | **Zero** (ideal) | Unbounded | Stalls all |

**Hazard Pointers** protect individual pointers via per-thread announcement slots:

```text
Per-thread hazard slots (1 writer each, all readable):
  T1: [hp0=0x2000, hp1=0]   T2: [hp0=0x3000, hp1=0]
  retire(0x2000) -> seen in T1 -> keep on retry list
  retire(0x9000) -> seen nowhere -> free() now
```

A reader publishes `p` into its slot, executes a full `seq_cst` (`StoreLoad`) barrier, and re-reads the source pointer to verify it did not move mid-publish. On x86-64 Total Store Order (TSO), skipping that `MFENCE`/`LOCK` fence lets the reader's store stay buffered while the writer scans an empty slot—causing a UAF (~20–40 cycles per protected pointer). Linux's `sys_membarrier(MEMBARRIER_CMD_PRIVATE_EXPEDITED)` shifts that fence onto the rare writer via inter-processor interrupts ([Chapter 06](06-syscalls-interrupts-and-context-switches.md)).

Retiring threads batch `R` nodes, scan all `T × K` slots into a hash set, and free everything unannounced. Unreclaimed garbage has a hard static ceiling: `max_unreclaimed ≤ T × K + T × R`. For 8 threads, 2 slots each (`cur` and `next`), and batch `R = 64`, deferred memory never exceeds `8×2 + 8×64 = 528` nodes (66 KB at 128 B/node). Meta Folly ships `hazptr_holder` (~5 ns) and `hazptr_local` (~2 ns), and C++26 standardizes `std::hazard_pointer` alongside `std::rcu`.

**Epoch-Based Reclamation (EBR)** tracks coarse global time instead of individual pointers:

```text
Global epoch = 7
  T1 pinned at 7 | T2 pinned at 7 | T3 unpinned
  bag[7] (current)   -> keep
  bag[6] (last ep)   -> keep (T1/T2 may hold refs)
  bag[5] (e <= 7-2)  -> FREE! No thread pinned < 6
```

Entering a read section pins a thread to global epoch `e` with one relaxed store, protecting *any* number of dereferences (a full tree walk costs one pin). `bag[e]` is safe to free once `min(pinned_epoch) ≥ e + 2`. Rust's `crossbeam-epoch` ties `Shared<'g, T>` lifetimes to the pin `Guard` via the borrow checker (`seize` adds a refcount hybrid for bounded garbage). The trade-off: a single pinned thread that blocks on I/O or a page fault freezes the epoch and accumulates unbounded garbage.

### 3.3 Read-Copy-Update (RCU) & Seqlocks

**RCU** turns "when may I free `X`?" from per-object tracking into a per-CPU timing question. Readers execute zero locks, zero atomics, and zero cache-line writes. Writers copy the object, mutate the private copy, atomically publish the pointer via `rcu_assign_pointer()` (store-release), wait one **grace period**, and free the old version:

```text
Writer: copy old->new -> rcu_assign_pointer(cfg, new)
        -> synchronize_rcu() [wait] -> free(old)

CPU0: --[R]---cs------------------------------->
CPU1: -----[R]-----cs-------------------------->
CPU2: ----------------idle--------------------->
CPU3: -----[ long R ]------cs------------------>
      ^                    |
   unlink + sync_rcu()     +-> GP ends HERE -> free(old)
([R] = read section; cs = context switch / quiescent)
```

Readers pair `rcu_assign_pointer()` with `rcu_dereference()`—a data-dependency load compiling to a plain `READ_ONCE()` (zero extra CPU instructions on all modern architectures) that stops the compiler from refetching or value-speculating the pointer.

A **quiescent state** is any moment a CPU cannot be inside an RCU read section (context switch, return to userspace, or idle). A **grace period** finishes once every CPU passes a quiescent state after the unlink. If `synchronize_rcu()` starts at `t = 0 µs` and CPUs 0–3 hit quiescent states at `12 µs`, `30 µs`, `0 µs` (idle), and `940 µs`, the grace period completes at `940 µs`. Real kernels batch `synchronize_rcu()` over multiple milliseconds, amortizing the wait across all concurrent writers.

In non-preemptible kernels (`CONFIG_PREEMPT_NONE`), `rcu_read_lock()` disables preemption (zero cost). In modern preemptible kernels (`CONFIG_PREEMPT_RCU`, standard on Linux 6.12 / 6.18 / 7.3 LTS and 7.4 mainline), it increments a non-atomic per-task nesting counter (~1–2 ns). Four strict reader rules apply: never sleep or page-fault inside `rcu_read_lock()`; never let a pointer escape `rcu_read_unlock()` without a refcount; never call `rcu_dereference()` outside a read section; and rate-limit async `call_rcu()` / `kfree_rcu()` callbacks to avoid OOM.

For linked lists, `list_del_rcu()` deliberately **omits pointer poisoning** (`LIST_POISON1/2`) so in-flight readers can still walk out through `->next`:

```text
list_del_rcu(B):
  before: H -> A -> B -> C -> H
  after : H -> A -------> C -> H
                    B --> C  (B->next kept intact!)
  Then call_rcu(&B->rcu, free_B) frees B after GP.
```

| RCU Flavor / Tool | Reader Rule / Cost | Primary Use Case |
| :--- | :--- | :--- |
| Vanilla RCU | No sleeping (~0–2 ns) | `dcache`, routes, VMAs |
| Sleepable RCU (SRCU) | May sleep (small atomic) | Blocking read paths |
| RCU-Tasks / Trace | No explicit sections | Tracing, sleepable eBPF |
| `rcu_nocbs` (boot flag) | Offloads callbacks | Isolated low-latency CPUs |

In userspace, **liburcu** mirrors the kernel API across four flavors: `urcu-memb` (default: plain store + writer `sys_membarrier`), `urcu-qsbr` (Quiescent-State-Based Reclamation: near-zero reads, event loop calls `urcu_qsbr_quiescent_state()` each iteration), `urcu-mb` (explicit fences, faster grace periods), and `urcu-bp` (bulletproof, no thread registration). Modern C++26 standardizes `std::rcu_domain`, `std::rcu_synchronize()`, and `std::rcu_retire()` (modeled on Meta Folly).

**Seqlocks** are the write-mostly cousin for small, fixed-size, pointer-free structs. Writers increment an even counter to odd, mutate fields, then increment back to even. Lockless readers snapshot `seq1` (spinning if odd), **copy** all fields out, then verify `seq2 == seq1`:

```text
seq:   4(even) -> 5(odd: writing) -> 6(even)
Read1: seq1=4 -> copy fields -> seq2=4 -> OK
Read2: seq1=4 -> copy fields -> seq2=6 -> RETRY
```

Three unbreakable rules: **never put pointers inside seqlock data** (readers intentionally see torn writes mid-copy), **always copy out before computing**, and **never allow writers to sleep or be preempted** while odd (livelocks readers). Linux's double-buffered `seqcount_latch_t` updates the inactive copy and flips the low bit so even Non-Maskable Interrupts (NMIs) read without retrying—and the Linux Virtual Dynamic Shared Object (vDSO) uses a seqcount so `clock_gettime()` runs lockless in ~15–20 ns without a syscall ([Chapter 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md)).

### 3.4 Ring Buffers from Nothing: SPSC → MPSC → MPMC

The **Single-Producer Single-Consumer (SPSC)** ring buffer is the most important lock-free structure in production because it is **wait-free on both sides with zero CAS instructions**. Use a power-of-two capacity (`slot = seq & (cap - 1)`: a 1-cycle AND vs. 20–40 cycle division) and monotonic 64-bit `head` (producer-owned) and `tail` (consumer-owned) counters. Size is `head - tail` with zero empty/full ambiguity and zero ABA:

```text
cap = 8, mask = 7, head = 13, tail = 10 (size = 3)
  idx:  0   1   2   3   4   5   6   7
      [ 8 | 9 |10 |11 |12 |13 | - | - ]
                ^           ^
            tail&7=2    head&7=5
```

A naive SPSC ring still stalls from **false sharing** (`head` and `tail` sharing one 64-byte cache line) and cross-core reads of `tail` on every `push()`. Fix both by padding each hot counter to **128 bytes** (covering Apple Silicon/POWER 128 B lines and Intel's adjacent-line prefetcher) and keeping a private **cached shadow index** (`cached_tail` / `cached_head`) reloaded only when the ring appears full or empty:

```text
[ Line 0 (128B) ] Producer: head, cached_tail, pad
[ Line 1 (128B) ] Consumer: tail, cached_head, pad
[ Line 2 (128B) ] Shared RO: cap, mask, buf*
```

```c
bool push(struct ring *r, void *v) {
    uint64_t h = r->head;                // mine
    if (h - r->cached_tail == r->cap) {  // looks full?
        r->cached_tail =
            atomic_load_explicit(&r->tail, acquire);
        if (h - r->cached_tail == r->cap) return false;
    }
    r->buf[h & r->mask] = v;
    atomic_store_explicit(&r->head, h + 1, release);
    return true;
}
```

The producer's `release` store on `head` pairs with the consumer's `acquire` load (`MOV` on x86-64 TSO; `LDAR`/`STLR` on AArch64). For a 1,024-slot ring pushing 1,000,000 items into a healthy pipeline:

| SPSC Ring Design | Cross-Core Transfers / 1M |
| :--- | :--- |
| Unpadded (`head`+`tail` shared) | ~2,000,000 |
| 128 B padded only | ~1,000,000 |
| Padded + cached shadow index | **~1,000** |

Consumers also get a self-correcting **batching effect**: read `head` once and drain all ready slots up to it without further synchronization—like Kafka's `max.poll.records`.

**Multi-Producer rings (MPSC & MPMC).** Multiple producers break simple `head` increments due to the **reservation-vs-visibility gap**: Producer 1 claims slot 5 while Producer 2 claims and writes slot 6 first; publishing `head = 7` would expose uninitialized slot 5. Production protocols close this gap without CAS herds:

```text
Vyukov Bounded MPMC (per-slot sequence number):
  Producer: pos = fetch_add(&head, 1)
            spin until slot[pos & mask].seq == pos
            write data -> store_rel(slot.seq, pos + 1)
  Consumer: pos = fetch_add(&tail, 1)
            spin until slot[pos & mask].seq == pos + 1
            read data  -> store_rel(slot.seq, pos + cap)
```

- **Vyukov Bounded MPMC** (Rust `crossbeam-queue::ArrayQueue`): wait-free `fetch_add` claims avoid retry herds; per-slot sequence numbers guard visibility.
- **Vyukov Intrusive MPSC** (unbounded): producers execute one wait-free `atomic_exchange(&tail, n)` (`XCHG`) then link `prev->next = n`; consumers seeing `prev->next == NULL` while `tail != head` wait out the two-instruction link window.
- **LMAX Disruptor Claim/Publish & Fan-Out:** One pre-allocated ring feeds `M` consumers via `M` independent consumer cursors (zero copies); multi-producer mode claims via `fetch_add` and publishes readiness through an availability buffer.
- **Avoid Michael-Scott linked CAS queues** (e.g., Java `ConcurrentLinkedQueue`) on sub-microsecond paths: per-element allocation brings back the allocator/GC, ABA, and reclamation. A bounded pre-allocated ring deletes all three in one move.

---

## 4. In Production & Live Inspection

**LMAX Disruptor vs. `ArrayBlockingQueue`.** Published benchmarks on an AMD EPYC 9374F (OpenJDK) show both the single-writer advantage and the multi-producer arbitration tax:

| Topology | ArrayBlockingQueue | Disruptor 4 |
| :--- | :--- | :--- |
| Unicast 1P-1C | 20.9M ops/s | **160.4M ops/s** |
| Pipeline 1P-3C | 5.2M ops/s | **101.3M ops/s** |
| Multicast 1P-3C | 2.4M ops/s | **70.0M ops/s** |
| Sequencer 3P-1C | 18.8M ops/s | 29.7M ops/s |

In a 3-stage pipeline, Disruptor drops mean latency from **32,757 ns to 52 ns** (630×) and p99 from **2,097,152 ns to 128 ns** by removing lock/condvar wakeups. Note two practical boundaries: at 3 producers the speedup narrows under 2×, and busy-spinning ring loops clash with Java virtual threads (`Thread.ofVirtual()`), which expect carrier-parking I/O.

**Aeron & Kernel Fast Paths.** Aeron turns the ring buffer into a wire format using three rotating term buffers memory-mapped in `/dev/shm` for Inter-Process Communication (IPC) and UDP, with Aeron Cluster layering Raft consensus on top. Inside Linux itself, RCU and shared-memory rings power almost every hot path:
- **VFS `dcache` & routing tables:** `d_lookup()` resolves paths lock-free under RCU ([Chapter 10](../03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md), [Chapter 11](../03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md)).
- **Per-VMA page-fault locking:** Looks up Virtual Memory Areas (VMAs) under RCU instead of serializing on global `mmap_lock`—paying an honest ~5% `fork()` regression on fork-heavy workloads.
- **Kernel shared-memory rings:** `kfifo`, `io_uring` SQ/CQ rings ([Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)), `AF_XDP` 4-ring zero-copy NIC queues ([Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)), and `BPF_MAP_TYPE_RINGBUF` for eBPF observability ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).

**Live inspection commands** (prove contention before replacing a mutex):

```bash
# 1. Spot contested mutexes & wait times (kernel + app)
sudo perf lock contention -ab -- sleep 5

# 2. Catch false sharing & cache-line bouncing (HITM)
sudo perf c2c record -F 60000 -a -- sleep 10
sudo perf c2c report --stdio

# 3. Check cache-miss & stall ratios on a hot PID
perf stat -e cache-misses,LLC-load-misses -p <PID>

# 4. Inspect kernel RCU grace periods, stalls & nocbs
sudo cat /sys/kernel/debug/rcu/rcu_preempt/rcugp
dmesg | grep -i "rcu.*stall"
cat /proc/cmdline | tr ' ' '\n' | grep rcu_nocbs
```

Test custom lock-free C/C++/Rust with **ThreadSanitizer (TSan)** and a weak-memory model checker like **GenMC** or **CDSChecker**—x86-64 TSO hides missing `acquire`/`release` bugs that immediately corrupt state on AWS Graviton ARM64. Kernel RCU paths are stress-tested with `rcutorture`.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Lock-free is a specialist tool, and **a plain mutex wins more often than engineers expect:**

1. **Uncontended futexes cost ~15–20 ns:** One userspace CAS, zero syscalls ([Chapter 08](08-memory-models-barriers-and-futexes.md)). Adaptive glibc and JVM locks also spin briefly before parking.
2. **Modern Linux narrows the gap:** Recent 6.x/7.x kernels added process-local futex hash maps, `FUTEX2_NUMA` placement, and restartable-sequence (`rseq`) time-slice extensions granting critical-section holders a short scheduling grace period—directly blunting convoying.
3. **Fairness under heavy writes:** Under intense write contention, CAS loops can livelock and explode tail latency, whereas a fair queued lock (MCS or Linux `qspinlock`) hands off ownership in FIFO order with a tighter tail.
4. **Two-instruction correctness cliffs:** A missing `StoreLoad` fence, a leaked RCU pointer, or unchecked `call_rcu()` floods cause silent production corruption or OOMs that unit tests never hit.

```text
Need to share mutable state?
  |-- Can you NOT share it? --yes--> Shard per core.
  v no
  |-- Reads >> writes?      --no---> Plain mutex (futex)
  v yes
  |-- Data has pointers?    --no---> Seqlock (copy out)
  v yes
  |-- Hard memory bound?    --yes--> Hazard pointers
  v no
  `-- Kernel -> RCU/SRCU  |  Userspace -> liburcu / EBR
```

**Triage order:** (1) Measure with `perf lock` and `perf c2c`; (2) shard per core to remove sharing; (3) for read-mostly state or hot pipelines, reach for battle-tested libraries (`liburcu`, `crossbeam-epoch`, Folly, C++26 `std::rcu`, Aeron, Disruptor); (4) if you cannot explain every `acquire`/`release` pairing in one sentence, keep the mutex.

---

## 6. 60-Second Cheat Sheet

- **Mutex cliffs come from MESI line bounces and convoying:** preempting a lock holder stalls every waiter for milliseconds.
- **Lock-free ≠ wait-free:** CAS loops are only lock-free (losers retry); `fetch_add` (`LOCK XADD`) and SPSC rings are wait-free.
- **ABA is an address-reuse bug:** tagged pointers (`CMPXCHG16B`) stop the bad CAS *decision*, not the use-after-free *read*—you still need reclamation or a pre-allocated pool.
- **Reclamation trade-off:** Hazard pointers give a hard garbage bound (`T×K + T×R`) at a `StoreLoad` fence per read; EBR and RCU give near-zero/zero reads but unbounded garbage if one reader stalls.
- **RCU vs. Seqlock:** RCU fits pointer-rich structures (grace period ends once every CPU hits a quiescent state; `list_del_rcu` skips poisoning). Seqlocks fit tiny pointer-free structs (readers copy out and retry if odd/changed; powers vDSO `clock_gettime()`).
- **SPSC rings eliminate sync, not just speed it up:** power-of-two masking, 128 B padding, cached shadow `head`/`tail` (~1,000× fewer cross-core transfers), and consumer batching.
- **Multi-producer rings need a visibility protocol:** Vyukov MPMC uses `fetch_add` + per-slot sequence numbers; Disruptor uses claim/publish cursors; avoid unbounded linked CAS queues on low-latency paths.
- **Keep the mutex** for balanced read/write, heavy write contention (avoids CAS livelock), or whenever I/O/allocation happens inside the critical section.

---

**Previous:** [08. Memory Models, Barriers & Futexes](08-memory-models-barriers-and-futexes.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [10. Storage, Page Cache, NVMe & Filesystems](../03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md)
