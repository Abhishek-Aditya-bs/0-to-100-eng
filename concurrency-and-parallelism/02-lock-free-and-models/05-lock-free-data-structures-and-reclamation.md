← [04. C++26, Go & Rust Memory Models](../01-foundations-and-memory-models/04-cpp-go-and-rust-memory-models.md) · [Index](../README.md) · Next: [06. Actors, CSP & Message Passing →](06-actors-csp-and-message-passing.md)

# 05. Lock-Free Data Structures, Safe Memory Reclamation & RCU

> **Lock-free is a progress guarantee, not a speed guarantee.** An atomic Compare-And-Swap (CAS) updates one word optimistically; turning it into a real data structure requires linearization points, helping, and a Safe Memory Reclamation (SMR) scheme—which is usually harder and costlier than the algorithm itself.

---

## 1. The Engineering Problem

Engineers reach for lock-free code expecting mutex-free speed and run into three hard walls instead.

First, **a contended CAS loop degrades superlinearly**. On a 4-core ARM64 Neoverse-N1 box, four threads incrementing one counter in a relaxed CAS loop burned **3.8 billion cycles to retire 96.6 million instructions**—an Instructions Per Cycle (IPC) of **0.03** (79.0 ns/op, 0.83 failed CAS per success). Replacing it with `fetch-and-add` finished in **520 million cycles** (11.2 ns/op, **7× faster**). Adding exponential backoff ran 3.8× *more* instructions (366M) yet finished **4.4× faster** (18.7 ns/op). Wasted ALU instructions are free; wasted exclusive cache-line transfers are not.

Second, **locks routinely beat lock-free structures under contention**. On the same 4-core host, Java's `synchronized` beat a lock-free Treiber stack at four threads (77.5 vs 135.9 ns/op), and `ReentrantLock` around an `int[]` ring beat a Michael-Scott queue by **3.5× at 4 threads** and **5.2× at 16 threads**. Blocking waiters sleep so the OS schedules the holder; spinning CAS loops keep stealing the hot cache line.

Third, **freeing memory safely is harder than unlinking it**. Unlinking a node in C, C++, or Rust leaves a load-to-load Use-After-Free (UAF) window for concurrent readers. Worse, allocators like glibc `tcache` immediately recycle freed 64-byte chunks into valid nodes: a broken UAF stress test ran **1.28 billion reads across 2.85 million frees with zero detected corruption** until `MALLOC_PERTURB_=165` exposed 1 corrupted read per 1.98 million.

Meanwhile, a `pthread_rwlock` on a read-mostly pointer collapses the opposite way: its "read" lock writes a shared counter, dropping from 29 ns at 1 thread to **404 ns at 4 threads** (224× behind Read-Copy-Update at 1.8 ns/read).

---

## 2. The Mental Model in One Picture

Lock-free design combines three orthogonal contracts: a **progress guarantee** (what an adversarial scheduler can stall), **linearizability** (Herlihy & Wing's correctness condition: every op takes effect at one instant inside its real-time interval, and linearizable objects *compose* independently—unlike sequential consistency), and **deferred reclamation** (when unlinked memory becomes safe to free).

```text
PROGRESS HIERARCHY (strongest -> weakest)
  Wait-Free        Every thread finishes in <= B own steps
                   (fetch-add, Harris contains()).
  Lock-Free        SOME thread always progresses; one
                   thread may starve (CAS retry loops).
  Obstruction-Free Finishes if run alone; can livelock.
  Blocking         One stalled holder stalls everyone.

HERLIHY CONSENSUS NUMBER (wait-free consensus ceiling)
  Read/Write registers : 1
  Fetch-Add / Swap     : 2   (total, cannot fail)
  CAS / LL-SC          : inf (universal for any object)

THE 3-PHASE LOCK-FREE OP + 3-STEP RECLAMATION
  [1. Prepare]   Read shared state, build private node
        |
        v
  [2. Commit]    ONE atomic CAS  <-- Linearization Point
        |          fail -> discard & retry
        v
  [3. Help/Clean] Fix hints (tail) or unlink marked nodes
        |         (ANY thread may perform this for you)
        v
  [Unlink] -> [Retire to limbo] -> [Grace Period] -> free
```

---

## 3. How It Actually Works

### 3.1 Atomic RMW Primitives, Contention & the ABA Problem

Hardware provides two atomic Read-Modify-Write (RMW) strategies: single-instruction atomics and Load-Linked/Store-Conditional (LL/SC), which arms a per-core reservation monitor that any write to the reservation granule or interrupt disarms.

| Operation | x86-64 | ARM64 (LSE) | RISC-V |
| :--- | :--- | :--- | :--- |
| CAS | `LOCK CMPXCHG` | `CAS` / `CASAL` | `AMOCAS` (Zacas) |
| Fetch-Add | `LOCK XADD` | `LDADD` / `STADD` | `AMOADD` |
| Exchange | `XCHG` (locked) | `SWP` / `SWPAL` | `AMOSWAP` |
| Double CAS | `CMPXCHG16B` | `CASP` / `CASPAL` | `AMOCAS.Q` |
| LL/SC | none | `LDXR` / `STXR` | `LR` / `SC` |

On ARM64, Large System Extensions (LSE, Armv8.1+) changes the algorithm, not just the opcode. Without `-march=armv8.2-a+lse`, `fetch-add` compiles to an `LDXR`/`STXR` retry loop (22.0 ns/op at 4 threads vs 11.0 ns for LSE `LDADD`), and distro-default `-moutline-atomics` adds a libgcc dispatch jump (24.3 ns).

Even inside LSE, result-discarding `STADD` may execute **far** in the interconnect while `LDADD` executes **near** in L1: Linux 6.18 switched arm64 per-CPU atomics to load forms after `STADD` measured ~50 ns on Neoverse V2 meshes.

**Strong vs. weak CAS & retry loops.** `compare_exchange_weak` may fail spuriously on LL/SC hardware (interrupted reservation, false sharing inside a granule up to 2 KB, or memory accesses between `LDXR` and `STXR`). Inside a loop, always use `_weak` to avoid nested loops, keep the pure transform `f(old)` short, and let the failed CAS refresh `old`:

```c
T old = atomic_load_explicit(&obj, memory_order_relaxed);
T next;
do {
    next = f(old); // pure, short, side-effect free
} while (!atomic_compare_exchange_weak_explicit(
    &obj, &old, next,
    memory_order_release, memory_order_relaxed));
```

**Why CAS loops collapse.** One exclusive cache-line transfer caps throughput at `1 / c_line`. Under `n` contenders, failed CAS attempts steal ownership and widen every rival's vulnerability window:

```text
  cost_per_success(n) = c_line * (1 + r(n)) * s(n)
```

At 4 threads (`c_line ≈ 11 ns`, `r = 0.83`), linear queuing predicts 20.5 ns/op, yet reality hits 79.0 ns (`s(4) ≈ 3.9`). Capped exponential backoff plus `PAUSE` (x86) or `ISB` via `Thread.onSpinWait()` (ARM64) cuts retries 7× and drops latency to 19.0 ns.

Better yet: if the update is a **total function** with no precondition (counters, ring indices, bitsets), use `fetch-and-add` (`r = 0` by construction). Remember too that lock-free allows unbounded starvation: adding extra work inside one thread's CAS window yielded 20.7M system ops in 500 ms while the slow thread finished **258 ops** (20,055× starvation).

**The ABA problem.** CAS compares *values*, never *histories*. On a Treiber stack with node recycling:

```text
  Initial: top -> A -> B -> C
  T1: reads top=A, next=B          (preempted here)
  T2: pops A, pops B               (top -> C)
  T2: recycles B (B->next = 0xDEAD)
  T2: pushes A back                (top -> A -> C)
  T1: CAS(top, A -> B) SUCCEEDS!   (value is still A)
  Result: top -> B -> 0xDEAD       (C leaked, UAF/cycle!)
```

In a 4-thread stress run (64 recycled nodes), plain 64-bit CAS corrupted the stack with cycles in **5 of 5 runs** (and 0 of 5 at 2 threads—hiding on small machines until production). Four fixes exist:

- **Tagged pointers:** pack a 16-bit version counter into the upper bits of 48-bit virtual addresses. Wraps every 65,536 updates (6.5 ms at 10M ops/s) and breaks on 5-level paging (x86-64 LA57 57-bit VAs, ARM64 52-bit VAs; ARM Top-Byte Ignore safely yields 8 bits).
- **Double-width CAS (DWCAS):** pair a 64-bit pointer with a 64-bit tag via `CMPXCHG16B` (`-mcx16` on x86), `CASP` (ARM64), or Java's `AtomicStampedReference`. Trap: GCC < 14 silently lowers 16-byte atomics to a **libatomic spinlock table**. Enforce `static_assert(std::atomic<T>::is_always_lock_free)`.
- **LL/SC:** ABA-immune by construction because any intermediate write clears the reservation, but cannot nest, cannot run far, and does not exist on x86.
- **Safe Memory Reclamation (the real fix):** prevent address reuse while any reader holds a reference (§3.3).

### 3.2 Core Lock-Free Data Structures

**Treiber Stack & Elimination Backoff.** Treiber's stack writes `n.next = old_top` and commits `CAS(top, old_top, n)` (release-publish = linearization point); `pop` commits `CAS(top, old, old.next)`. Because `next` is immutable once published, reads stay sound, yet every op contends on one `top` line (2.16 CAS attempts/op at 4 threads).

An **Elimination Backoff Stack** (Hendler et al.) exploits algebra: `push(x)` immediately followed by `pop()` leaves the stack unchanged. CAS losers back off to a cache-line-padded array; a colliding pusher and popper exchange directly and linearize as an adjacent pair without touching `top`. On 4 cores only 0.5% of ops pair (the 2.9× win is mostly backoff); true elimination shines at 16–64+ cores (Java's `Exchanger` dynamically resizes a padded arena).

**Michael-Scott (MS) Lock-Free Queue.** Enqueue updates *two* non-adjacent words: `last.next = n` and `tail = n`. Michael and Scott keep a permanent **dummy `head` node** (decoupling `head` and `tail` on empty/1-item queues), make `CAS(t.next, null, n)` the sole linearization point, and demote `tail` to a **hint** lagging by at most one step:

```text
  T1: CAS(D.next, null, A) ok  <-- enq(A) linearizes
  T1: [PREEMPTED before swinging tail!]   tail still -> D
  T2: sees t=D, t.next=A != null
  T2: CAS(tail, D, A) ok       <-- HELPS T1 finish!
  T2: retries, CAS(A.next, null, B) ok, swings tail -> B
  T1: resumes, CAS(tail, D, A) fails (harmless), returns
```

On `deq()`, `nx.val` **must be read before** `CAS(head, h, nx)` so a concurrent reclaimer cannot free `nx` first; if `h == t` and `h.next != null`, `deq()` helps advance `tail` instead of wrongly returning empty. Helping fires on ~0.6% of ops (`swingFail == helpEnq` exactly). Java's `ConcurrentLinkedQueue` extends MS with **slack of 2** (updating `head`/`tail` every second hop → 1.5 CAS/enq) and **self-linking** (`h.next = h` on dequeue so stale iterators restart instead of pinning dead GC chains).

**Bounded MPMC Queues & Flat Combining.** Pointer-chasing node allocation dominates MS queue latency. Dmitry Vyukov's **bounded Multi-Producer Multi-Consumer (MPMC) ring queue** replaces nodes with pre-allocated `{sequence, data}` cells and `fetch-add` on `enqueue_pos`/`dequeue_pos`: a producer claiming ticket `pos` spins until `cell.seq == pos`, writes data, and stores `cell.seq = pos + 1` (release); consumers wait for `pos + 1` and publish `pos + mask + 1`. Zero allocation, zero ABA, cache-friendly.

When topology allows one writer or one consumer (LMAX Disruptor, JCTools MPSC/SPSC, Aeron), CAS disappears from the hot path—see [OS Fundamentals Ch 09](../../os-fundamentals/02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md) for SPSC cache-line padding. Conversely, **Flat Combining** elects one thread via a combiner lock to batch-apply ops from a publication list sequentially; it is *blocking* (not lock-free) and only pays off for expensive ops on many cores (just 1.75 ops/session at 16 threads on 4 cores).

**Harris-Michael Lock-Free Linked List.** Deleting middle node `B` from `A -> B -> D` with `CAS(A.next, B, D)` suffers the **lost insert** race: a concurrent `CAS(B.next, D, C)` succeeds on unlinked `B` (**3.4% silent lost removes** across 1.2M ops). Harris steals bit 0 of the aligned `next` pointer for **logical deletion**:

```text
  63                                     1   0
  +--------------------------------------+---+
  |  63-bit aligned successor address    | M |
  +--------------------------------------+---+
  Step 1: CAS(B.next, <D,0>, <D,1>)  <-- LP! Poisons B
  Step 2: CAS(A.next, <B,0>, <D,0>)  Unlink (any thread)
```

Marking `B.next` poisons competing inserts after `B`, forcing retries through `find()`, which unlinks marked nodes it passes. Meanwhile `contains()` executes zero CASes and zero retries—it is **wait-free**.

Because Java cannot steal pointer bits (`AtomicMarkableReference` boxes a `Pair` per CAS, adding 38% overhead), `ConcurrentSkipListMap` uses a 3-CAS protocol: `CAS(n.val, v, null)` (LP) → `CAS(n.next, f, MarkerNode(f))` → `CAS(b.next, n, f)`. Still, pointer chasing makes skip lists 12× slower than `ConcurrentHashMap` on single-threaded reads; Cassandra 5.0 replaced `ConcurrentSkipListMap` memtables with off-heap **trie memtables** for ~2× write throughput.

**Lock-Free Hash Maps.** Resizing cannot move every bucket atomically. Three designs solve this:

- **Split-Ordered Lists** (Shalev & Shavit): store all items in *one* Harris list sorted by **bit-reversed** hash keys. Bucket array slots point to dummy sentinels spliced into the list; doubling inserts new sentinels (1 CAS each) with **zero elements moved**:

```text
  Size 2 (mod 2): S0->h6(3)->S1->h1(4)->h5->h3
  Grow to 4:      S0->S2->h6->S1->h1->h5->S3->h3
                  b0  b2      b1          b3
```

- **Cliff Click's Lock-Free Hash Map:** open-addressed table using a per-slot state machine (`EMPTY`, `K/V`, `TOMBSTONE`, `PRIME` boxed value during resize, `TOMBPRIME`) so any writer hitting a `PRIME` slot cooperatively copies chunks to the new table before proceeding.
- **Hybrid pragmatic design (`ConcurrentHashMap`):** lock-free `get()`, CAS on empty bins, per-bin `synchronized` on collisions (`TREEIFY_THRESHOLD = 8`), cooperative lock-free resize via `ForwardingNode` + `helpTransfer` strides (≥16 bins), and `Striped64` `CounterCell`s for `size()`.

### 3.3 Safe Memory Reclamation (SMR): Hazard Pointers, EBR & QSBR

In Treiber's `pop()`, between `h = load(top)` and `n = load(h->next)`, another thread can pop and `free(h)`. **Reference counting** fails twice: (1) **circularity**—incrementing `h->rc` already dereferences `h` before it is protected (even split refcounts like `std::atomic<std::shared_ptr<T>>` use an internal spinlock table in libstdc++/libc++); (2) **coherence collapse**—every read writes the node's cache line, degrading an 8-node walk **22×** from 1 to 4 threads (90.4 → 1,987 ns).

Every working SMR scheme breaks the circle by announcing into **per-thread immortal memory** and freeing only after a **grace period**:

```text
HAZARD POINTERS (Publish-then-Validate)
  Reader:  p = load(src)
           store_seq_cst(hp[tid], p)   // S
           if (load(src) != p) retry   // V (StoreLoad!)
  Writer:  store_seq_cst(src, next)    // U
           fence(seq_cst)              // StoreLoad
           scan all hp[][]             // C: free absent
  Proof:   C missed p => C <so S. U <so C => U <so V.
           So V cannot see p. Contradiction.

EPOCH-BASED RECLAMATION (3-Epoch Ring: epoch % 3)
  epoch e   : limbo[e] filling  | reader: pin(e) + seq_cst
  epoch e+1 : limbo[e] waiting  | advance e->e+1 when all
  epoch e+2 : limbo[e] FREE ALL | active threads saw e
```

**Hazard Pointers (HP)** (Michael 2004) protect individual pointers (`K = 2` alternating hand-over-hand slots for list traversal). Batching retires up to `R = 2·N·K` nodes per thread yields a **strict static memory bound** of `≤ 2·N²·K` nodes regardless of stalls (measured: **exactly 16 nodes / 1.0 KiB** under a 400 ms stall).

The catch: HP charges **per pointer dereferenced** (`a + b·L` with `b = 10.7 ns/node`, 347 ns for a 32-node walk). Linux `membarrier(MEMBARRIER_CMD_PRIVATE_EXPEDITED)` moves the StoreLoad fence to the writer's scan (122 ns/scan), cutting the reader publish-validate from **5.22 ns to 0.59 ns** (never use `MEMBARRIER_CMD_GLOBAL` at 6.39 ms). **C++26 `<hazard_pointer>`** (P1121/P2530) standardizes this pattern with RAII guards so callers never leak slots on early return:

```cpp
struct Node : std::hazard_pointer_obj_base<Node> {
    int val;
    std::atomic<Node*> next;
};
auto hp = std::make_hazard_pointer();
Node* p = hp.protect(head); // publish + validate loop
// safe to dereference p until hp resets/destroys
// on unlink: old_node->retire();
```

**Epoch-Based Reclamation (EBR)** (Fraser 2004) charges **once per critical section** (`a = 2.2 ns` for one `DMB ISH`, `b = 1.53 ns/node`, 6.8× faster than HP on 32-node traversals). Because a pinned reader witnesses at most one advance, three buckets (`e % 3`) suffice. Rust's **`crossbeam-epoch`** implements EBR (`PINNINGS_BETWEEN_COLLECT = 128`, `MAX_OBJECTS = 64`, `lock cmpxchg` instead of `mfence` on x86). The catch is **unbounded memory**: `unfreed ≈ rate × (t_advance + t_stall)`. One reader stalled 400 ms pinned **1.1 million nodes (67.6 MiB)**—and freeing it all on unpin caused a latency spike.

**Quiescent-State-Based Reclamation (QSBR)** drops even the entry/exit store: threads call `quiescent()` at loop boundaries where they hold zero pointers. Amortized over ≥4 ops, read cost hits the **unprotected floor** (~7.8 ns for 8 nodes), provided readers never block inside a read section.

**Managed runtimes (JVM)** solve SMR once via safepoint polls (= quiescent states) and tracing GC: an 8-node Java walk ran in **10.6 ns** (8.5× faster than C HP), trading it for collector pauses and Time-To-Safepoint (ZGC: 15.8 µs STW vs 2.27 ms TTSP). Off-heap code brings SMR back: HotSpot hand-rolls hazard pointers in `threadSMR.cpp` for `ThreadsList`, and Panama's `Arena.ofShared().close()` runs a thread-local handshake—a JVM RCU grace period.

| Scheme | 32-Node Read | Memory Bound | Primary Hazard |
| :--- | :--- | :--- | :--- |
| Hazard Pointers | 347 ns (247 asym) | `2·N²·K` static | High per-hop cost |
| Epoch (EBR) | 51.0 ns | `r·(t_adv+t_stall)` | Stalled reader OOM |
| QSBR / RCU | ~32 ns (amort.) | `r·(t_adv+t_stall)` | Blocking reader |
| Refcount (shared) | 3,422 ns | Tight (but UAF) | 22× coherence cliff |

### 3.4 Read-Mostly Patterns: User-Space RCU, Seqlocks & CoW / Left-Right

For Linux kernel Tree RCU, SRCU, Tasks RCU, and kernel stall mechanics, see [OS Fundamentals Ch 09](../../os-fundamentals/02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md). The universal RCU contract is identical everywhere—**no read-side critical section may wholly contain a grace period**: `NOT (c_begin < g_begin ∧ g_end < c_end)`.

```text
RCU TIMELINE (publish -> wait grace period -> reclaim)
  Updater: [copy]--[publish V2]--[Grace Period]--[free V1]
  R1 (pre):  <-- reads V1 -->    (must finish before free)
  R2 (post):           <-- reads V2 --> (never saw V1)
```

Writers publish via a release store (`rcu_assign_pointer`); readers rely on hardware **address dependency** (plain `ldr` with zero barriers on ARM64, 1.19 ns/read, IPC 3.68). Because optimizers can break dependencies via value-range substitution, C11 `memory_order_consume` failed and compiles as `acquire`. RCU guarantees only **object lifetime**—never freshness, multi-pointer atomicity, writer-writer exclusion, or invisibility of logically deleted objects.

| Read-Mostly Mechanism | 4-Thr ns/read | Writes/s | Memory Bound |
| :--- | :--- | :--- | :--- |
| RCU (QSBR) | 1.8 ns | ~1.5k (sync) | Unbounded |
| Seqlock | 4.5 ns | 1.72 M | Zero |
| `AtomicRef` + GC | 8.2 ns | Snapshot | GC-bounded |
| `pthread_rwlock` | 404 ns | 13.5k | Zero |

**User-Space RCU (`liburcu`) & C++26 `<rcu>`.** Without scheduler-driven quiescent states, `liburcu` ships four flavors:
- `urcu-qsbr`: zero reader barriers, but requires `rcu_quiescent_state()` and `rcu_thread_offline()` before blocking—grace periods are bimodal (**0.6–1.5 µs** on-CPU vs **3–6 ms** if descheduled).
- `urcu-memb` (default): pairs `sys_membarrier()` with lightweight reader fences (`lock addl` replacing `mfence` on x86-64).
- `urcu-mb` / `urcu-bp`: portable barriers, or "bulletproof" auto-registration for injected libraries like LTTng.
- **C++26 `<rcu>`** (P2545): standardizes `std::rcu_domain` (isolating slow readers like SRCU), `std::rcu_obj_base<T>`, `std::rcu_retire()`, and `std::rcu_synchronize()`:

```cpp
struct Cfg : std::rcu_obj_base<Cfg> { int port; };
// Reader:
std::scoped_lock guard(std::rcu_default_domain());
Cfg* c = g_cfg.load(std::memory_order_acquire);
// Writer: swap pointer, then defer destruction:
old_cfg->retire(); // or std::rcu_retire(old_cfg);
```

**Seqlocks.** Writers bump an even version to odd (release), mutate fields, and bump to even (release). Readers loop: load version (retry if odd), copy fields, re-check version. Measured **4.5 ns/read** and **1.72M writes/s** with zero deferred memory—ideal for small fixed-size value blobs (vDSO clocks, or paired with RCU in Linux's dcache `d_seq`). **Never dereference a freeable pointer inside a seqlock**: a torn pointer segfaults before the retry check.

**Copy-on-Write (CoW) & Left-Right Double Buffering.**
- **Immutable snapshots + GC:** `AtomicReference<Routing>` publishes whole configs in one release store (**487 Mops/s** at 4 threads, 8.2 ns/read, atomic multi-field views). Avoid `CopyOnWriteArrayList` when writes scale with traffic: each write allocates `4n + 32` bytes (262 KB at 65k items; 10k items × 1k writes/s = 40 MB/s garbage). For large maps with small edits, **persistent structural sharing** (a 32-way Hash Array Mapped Trie copying `⌈log32 n⌉` nodes) costs **117 ns / 656 B** vs **1.01 ms / 2.62 MB** for full `HashMap` copy.
- **Left-Right (Double Buffering)** (Ramalhete & Correia; Rust `left_right`/`evmap`): zero grace-period memory bloat at 2× RAM and 2× write cost:

```text
LEFT-RIGHT DOUBLE BUFFERING (wait-free reads, 1 writer)
  active_idx (0|1): readers inc cnt[idx], read rep[idx]
  Writer: 1. Mutate INACTIVE replica rep[1 - idx]
          2. Flip active_idx = 1 - idx  (release)
          3. Wait for old cnt[old_idx] == 0
          4. Replay same mutation onto rep[old_idx]
```

---

## 4. In Production & Live Inspection

Production systems rarely hand-roll raw lock-free primitives; they compose battle-tested libraries and eliminate shared lines first:

- **Meta Folly (`folly::hazptr`, `folly::rcu`):** production C++ default while C++26 `<hazard_pointer>`/`<rcu>` roll out in libstdc++/libc++. Defaults: `rcount_threshold = 1000`, `kNumShards = 8` retire shards, 2 s sync period, and `kListTooLarge = 100000` leak warnings.
- **Rust (`crossbeam-epoch`, `arc-swap`, `left_right`):** EBR for lock-free skiplists/deques; `arc-swap` for GC-free atomic config swaps.
- **`liburcu` & DPDK `rte_rcu_qsbr`:** backs Knot DNS, BIND, GlusterFS, LTTng, and DPDK packet pipelines (`rte_rcu_qsbr_dq` reclaims early if its defer queue fills).
- **Envoy & Netty:** post config updates to worker event loops; the event-loop turn boundary acts as a free quiescent state.
- **JVM (`LongAdder`, `ConcurrentHashMap`, `VarHandle`):** `LongAdder` grows `@Contended` (128-byte padded) `Striped64` cells up to `nCPU`, beating an `AtomicLong` CAS loop by **18×** (5.4 vs 99.6 ns/op at 4 threads). Migrate `sun.misc.Unsafe` atomics to `VarHandle` (`Unsafe` memory-access methods throw by default in JDK 26+). JEP 491 (JDK 24+) unpinned virtual threads from `synchronized`, keeping adaptive-spin monitors competitive.

**Live inspection & verification commands:**

```bash
# 1. Confirm 128-bit CAS is lock-free (not libatomic)
# C++: static_assert(std::atomic<T>::is_always_lock_free)
# x86-64 needs -mcx16; ARM64 needs -march=armv8.2-a+lse
objdump -d ./prog | grep -E 'cmpxchg16b|casp|__atomic_'

# 2. Catch CAS contention (IPC < 0.1) & hot cache lines
perf stat -e cycles,instructions ./prog
perf c2c record -- ./prog && perf c2c report

# 3. Verify HP StoreLoad fence exists (critical on ARM64)
objdump -d ./prog | grep -A2 -B2 -E 'dmb|mfence|lock '

# 4. Expose silent UAFs (TSan misses atomic-pointer UAF!)
MALLOC_PERTURB_=165 ./prog
ASAN_OPTIONS=quarantine_size_mb=512 ./prog_asan
```

Add two permanent correctness guards: (1) a **padded failed-CAS counter** per thread (`retries/success > 0.5` means change the algorithm); (2) an **ownership invariant stress test** (each thread exclusively adds/removes `k % N == tid` and asserts `true`—catches Harris marking bugs immediately), backed by **jcstress** (ARM64 ordering) and JetBrains **Lincheck** (bounded model checking for linearizability).

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Lock-free beats a lock only when wasted CAS coherence costs less than lock handoff plus stall risk:

```text
  lock-free wins <=> r(n)*c_line < c_handoff + p*T_stall
```

Against a **spinlock**, preemption makes `T_stall` a full timeslice (pure TAS spinlocks collapsed 15× vs `pthread_mutex` at 16 threads on 4 cores, with 212,685× unfairness). Against a **blocking mutex**, waiters sleep so `p·T_stall` nearly vanishes. Four regimes govern the choice:

- **1 thread:** irrelevant—pick the simplest code (`synchronized` 20.8 ns vs Treiber 36.0 ns).
- **`threads ≤ cores`:** measure—adaptive-spin monitors often beat CAS loops on short critical sections.
- **Oversubscribed (`threads ≫ cores`):** blocking locks win decisively (up to 4–5×) because waiters sleep while CAS loops burn slices.
- **Cannot block at all:** signal handlers, interrupt/NMI contexts (Linux `printk`), hard real-time, or cross-process shared memory—lock-free is the *only* legal choice.

Before writing custom lock-free code, climb the escape hierarchy: **Shard/partition > Single-writer ring > Blocking lock > CoW/RCU > Custom lock-free.** Two narrow escapes often bypass SMR entirely: **bounded pools/arenas** (fixed capacity, reuse slots with version tags) and **type-stable memory** (like Linux's `SLAB_TYPESAFE_BY_RCU`, which never returns slabs to the allocator so stale dereferences still read a valid struct and only need a logical version check).

Remember the maintenance tax: a textbook MS queue is 30 lines, `ConcurrentLinkedQueue` is 1,075 lines, and `ConcurrentSkipListMap` is 3,447 lines. Hardware Transactional Memory (HTM) is dead as a portable target (Intel TSX disabled/removed; IBM dropped TM in POWER10).

| Failure Mode | Symptom / Cause | Triage & Fix |
| :--- | :--- | :--- |
| Silent DWCAS lock | GCC < 14 / no `-mcx16` | `is_always_lock_free` |
| Missing HP fence | Passes x86, ARM64 UAF | `seq_cst` + `objdump` |
| EBR/QSBR stall OOM | `rate × GP_p99 × size` | Dump `ann[]`, unpin I/O |
| `sync_rcu` in loop | 1k deletes take ~10 s | Batch unlink, 1 sync |
| CoW write storm | `Arrays.copyOf` in JFR | Persistent trie or CHM |
| Missing `rcu_barrier` | Crash after unload | Drain callbacks first |

---

## 6. 60-Second Cheat Sheet

- **Count cache-line transfers, not instructions:** a contended CAS loop hits 0.03 IPC because failed CASes steal ownership and widen rivals' windows. Prefer `fetch-and-add` for total updates, striping (`LongAdder`) for counters, and capped backoff when CAS is unavoidable.
- **Lock-free ≠ wait-free ≠ fast:** one slow thread in a CAS loop can starve 20,000× while system throughput looks healthy; under oversubscription, blocking locks routinely beat CAS loops by 2–5×.
- **Linearizability is the only condition that composes** and respects real time—design around one phase-2 CAS linearization point, demote secondary pointers (`tail`, skip indices) to hints, and use **helping** so descheduled threads never stall others.
- **ABA is a consequence of value comparison:** tag bits wrap and break on 5-level paging; DWCAS needs `is_always_lock_free` verification; **Safe Memory Reclamation** is the real fix.
- **Logical deletion poisons the word:** middle-of-list removal requires a mark bit in the pointer LSB (or a marker node in Java) so concurrent inserts fail instead of attaching to unlinked nodes.
- **SMR chooses your failure mode:** **Hazard Pointers** pay per pointer (`10.7 ns/node`) for a strict static memory bound (`2·N²·K`); **EBR** pays once per op (`2.2 ns`) but lets one stalled reader balloon memory; **QSBR/RCU** pays ~0 on reads but forbids blocking inside read sections.
- **Reader-writer locks write on reads:** on read-mostly workloads (`≥10³:1`), replace rwlocks with RCU (`liburcu`/C++26 `<rcu>`), seqlocks (small value blobs only), `AtomicReference` immutable snapshots (on GC runtimes), or Left-Right double buffering.

---

← [04. C++26, Go & Rust Memory Models](../01-foundations-and-memory-models/04-cpp-go-and-rust-memory-models.md) · [Index](../README.md) · Next: [06. Actors, CSP & Message Passing →](06-actors-csp-and-message-passing.md)
