[← OS Fundamentals Index](../README.md) · Chapter 08 of 21 · Track: Kernel & Concurrency

# 08. Memory Models, Barriers & Futexes

> **Your compiler and CPU reorder memory operations aggressively to hide latency. A memory model is the contract specifying which reorderings another core may observe, happens-before is the one portable tool for reasoning about them, and futexes bridge user-space atomics to kernel sleep queues.**

## 1. The Engineering Problem

A Java microservice reads routing rules from Kafka on a background thread and exposes them to hot request threads using two plain static fields:

```java
static Config config;   // shared payload (no volatile)
static boolean ready;   // shared go-flag (no volatile)

// Thread P (Kafka consumer)
config = new Config(250);          // (1) write payload
ready  = true;                     // (2) write flag

// Thread C (request thread)
if (ready) {                       // (3) read flag
    use(config.timeoutMs);         // (4) read payload
}
```

This ran cleanly for three years on Intel/AMD x86-64 fleets. The day the service migrated to AWS Graviton4 (ARM64), production began logging a `NullPointerException` at line (4)—or worse, reading `timeoutMs == 0` instead of `250`—roughly once per 10 million requests. At 10,000 requests/sec, that is one silent corruption every 17 minutes.

It never reproduces in staging, leaves no clue in heap dumps, and vanishes if you add `System.out.println`—because `println` acquires a `synchronized` monitor and injects a barrier. Neither the CPU nor the Just-In-Time (JIT) compiler has a bug; the program never requested ordering, and three independent layers exploited that silence:

- **JIT compiler:** free to hoist `ready` into a register or reorder plain accesses.
- **Store buffer (ARM64):** let store `(2)` become globally visible before store `(1)`.
- **Consumer core (ARM64):** speculatively issued load `(4)` before load `(3)` resolved.

Do not confuse **coherence** with **consistency**. Coherence is *per-address*: the Modified-Exclusive-Shared-Invalid (MESI) protocol guarantees all cores agree on the write order to a single address `X` (see [Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)). Consistency is *across addresses*: what Core 1 may observe about the relative order of a write to `X` and a write to `Y`. MESI gives you zero cross-address consistency; the memory model governs it.

## 2. The Mental Model in One Picture

Every layer between source code and another core preserves single-thread program order for *you* while breaking it for everyone else—a chain of polite liars:

```text
  YOUR SOURCE (store X, store Y, load Z)
        │
        ▼
  ┌────────────────────────────────────────────────────┐
  │ 1. Compiler / JIT                                  │
  │    hoists loads, sinks stores, reorders plain ops  │
  └────────────────────────┬───────────────────────────┘
                           ▼
  ┌────────────────────────────────────────────────────┐
  │ 2. Out-of-Order (OoO) Core 0                       │
  │    speculative loads, register renaming            │
  └────────────────────────┬───────────────────────────┘
                           ▼
  ┌────────────────────────────────────────────────────┐
  │ 3. Store Buffer (Core 0 private FIFO)              │
  │    writes retire here; local loads snoop it early  │
  │    -> invisible to peer cores until drained to L1d │
  └────────────────────────┬───────────────────────────┘
                           ▼
  ┌────────────────────────────────────────────────────┐
  │ 4. L1d Cache <═══ MESI Interconnect ═══> L1d Cache │
  └────────────────────────────────────────┬───────────┘
                                           ▼
  ┌────────────────────────────────────────────────────┐
  │ 5. Invalidation Queue (Core 1)                     │
  │    delays applying MESI invalidates -> stale reads │
  └────────────────────────┬───────────────────────────┘
                           ▼
                   CORE 1'S EYES
```

Four memory models stack in a Linux JVM service: the Java Memory Model (JMM), the JVM runtime, the Linux Kernel Memory Model (LKMM), and the hardware (x86-TSO or ARM64). They compose, and the weakest unconstrained layer wins.

## 3. How It Actually Works

### 3.1 Why Reordering Happens & Happens-Before

**Why hardware reorders.** Writing a line absent from L1d requires acquiring exclusive MESI ownership—tens to hundreds of cycles. To avoid stalling, cores retire writes into a private **store buffer** and use *store-to-load forwarding* so the core sees its own buffered writes immediately while peer cores stay blind until the buffer drains. On the read side, OoO cores issue loads speculatively past unresolved branches to overlap cache misses. Intel/AMD x86 tracks speculative loads and squashes any whose line is invalidated before retirement; ARM64 skips that transistor budget for better performance per watt, and weak architectures also buffer incoming MESI invalidations in **invalidation queues**.

**Why compilers reorder hardest.** On a plain spin loop, the compiler sees no write to `flag` in the body and hoists the load out—hanging forever in release builds:

```text
  You wrote:              Compiler emits:
  while (!flag) { }       if (!flag) { for (;;) {} }
  doWork();               doWork();
```

Telling the compiler a variable is shared (`volatile`, `std::atomic`, `READ_ONCE()`) removes this optimization.

**Happens-before replaces instruction-order guesswork.** Every modern memory model defines one partial order:

```text
  hb = transitive_closure(program_order ∪ sync_with)
```

- `program_order`: statement order inside one thread (free, always present).
- `sync_with` (synchronizes-with): cross-thread edges created *only* by explicit synchronization (unlock→lock, release-store→acquire-load, `volatile` write→read, thread start/join).

Think of Kafka: offsets give a total order *inside one partition* (program order), while two different partitions have *no* order unless you construct an edge (synchronizes-with). Marking `ready` release/acquire creates that edge:

```text
  Thread P                      Thread C
  (1) config = new Config(250)
       │ program_order
       ▼
  (2) RELEASE ready = true ═══► (3) ACQUIRE read ready
       sync_with edge                │ program_order
                                     ▼
                                (4) read config.timeoutMs

  hb: (1) -> (2) -> (3) -> (4) by transitivity.
  (4) MUST observe the initialized Config written at (1).
```

Notice `config` itself never needs `volatile`; transitivity carries it. Two accesses form a **data race** when they touch the same address, at least one is a write, at least one is non-atomic, and no happens-before edge orders them. In C/C++/Rust `unsafe`, a data race is **Undefined Behavior (UB)**—the assumption letting optimizers keep values in registers across calls. Java avoids UB for memory safety (allowing reads to return any written value under complex causality rules), while safe Rust makes races a compile error via `Send`/`Sync`. Never rely on "benign races"; use `relaxed` or `getOpaque()`, which emit identical plain instructions without exposing you to compiler miscompilations.

### 3.2 x86-TSO vs ARM64 Weak Ordering (Litmus Tests)

Architectures are specified by tiny multi-thread **litmus tests** asking whether a final state is legal. x86 implements **Total Store Order (TSO)**: all cores agree on a single global store order, and only Store→Load can reorder. ARMv8/v9 forbids *none* of the four pairs unless asked:

| Pair Reordered? | x86-TSO | ARMv8/v9 | POWER |
| :--- | :--- | :--- | :--- |
| `Load  → Load` | No | **Yes** | **Yes** |
| `Load  → Store` | No | **Yes** | **Yes** |
| `Store → Store` | No | **Yes** | **Yes** |
| `Store → Load` | **Yes** | **Yes** | **Yes** |

**Litmus Test 1 — Store Buffering (SB).** Start with `x = 0, y = 0`. Thread 0 runs `x = 1; r0 = y`. Thread 1 runs `y = 1; r1 = x`. Under textbook **Sequential Consistency (SC)**, all `4 choose 2 = 6` valid interleavings yield `(0,1)`, `(1,0)`, or `(1,1)`—never `(0,0)`. Yet real x86 and ARM64 CPUs produce `(0,0)` within milliseconds:

```text
  t  Core 0                     Core 1
  ── ────────────────────────── ──────────────────────────
  t0 x=1 -> [SB0: x=1]          y=1 -> [SB1: y=1]
  t1 r0 = load y (L1 says 0)    r1 = load x (L1 says 0)
  t2 [SB0 drains x=1 to L1]     [SB1 drains y=1 to L1]

  Result: r0 == 0 AND r1 == 0  (legal on x86-TSO & ARM64!)
```

Fixing SB requires draining the store buffer with a **StoreLoad** fence (`mfence` / `LOCK` op on x86, `dmb ish` on ARM64, `smp_mb()` in Linux, or `volatile`/`seq_cst`).

**Litmus Test 2 — Message Passing (MP).** Our Graviton bug in minimal form:

```text
  Thread P (publisher)       Thread C (consumer)
  data = 42                  r1 = flag
  flag = 1                   r2 = data
  Bad outcome: r1 == 1 AND r2 == 0  (saw flag, stale data)
```

Forbidden on x86-TSO (Store→Store and Load→Load stay ordered), **allowed on ARM64**. Fixing MP requires *paired* barriers on both threads: `smp_store_release(&flag, 1)` matched with `smp_load_acquire(&flag)`. A release with no matching acquire orders nothing.

**Litmus Test 3 — Independent Reads of Independent Writes (IRIW).** Can two readers disagree on the global order of two unrelated writes?

```text
  C0: x=1   C1: y=1   C2: r0=x; r1=y   C3: r2=y; r3=x
  Disagreement: C2 sees (1,0) while C3 sees (1,0) reversed
```

No on x86-TSO (*multi-copy atomic*) and no on ARMv8+ (*other-multi-copy atomic*—once a store is visible to any peer core, it is simultaneously visible to all peers, though the writer still sees it early via its store buffer). Only non-multi-copy-atomic designs like POWER/ARMv7 permit IRIW disagreement without full fences.

### 3.3 Barriers, Acquire/Release & Atomics Under MESI

Each ordering maps to concrete hardware fences (Data Memory Barrier Inner Shareable `dmb ish*` on ARM64):

| Barrier | Forbids | x86-64 | ARM64 |
| :--- | :--- | :--- | :--- |
| LoadLoad | later load ↑ | *(free)* | `dmb ishld` |
| LoadStore | later store ↑ | *(free)* | `dmb ishld` |
| StoreStore | later store ↑ | *(free)* | `dmb ishst` |
| StoreLoad | later load ↑ | `mfence`/`LOCK` | `dmb ish` |

Instead of raw fences, use one-way **Acquire** and **Release** semantics (`ldar` and `stlr` on ARM64; plain `mov` on x86):

```text
     ACQUIRE (load)           │     RELEASE (store)
   ...prior ops...            │   ...critical section...
          │ may move DOWN     │          │ may NOT move
          ▼                   │          ▼ past release
   ┌─────────────┐            │   ┌─────────────┐
   │ acquire ldr │            │   │ release str │
   └─────────────┘            │   └─────────────┘
          │ may NOT move UP   │          │ may move UP
          ▼                   │          ▼
   ...critical section...     │   ...later ops...
```

Watch two subtle traps. First, **release + acquire on the same thread is NOT a full barrier**: a release-store followed by an acquire-load can still reorder (StoreLoad survives). Second, **never trust control dependencies** (`if (load) store`) or `memory_order_consume`: compilers optimize away control branches, and C++26 deprecated `memory_order::consume` (use `acquire`; only the kernel keeps `rcu_dereference()` under strict flags).

**Atomics under MESI.** An atomic Read-Modify-Write (RMW) pins the 64-byte cache line in MESI **Modified** state so no peer can steal it mid-operation:
- **x86-64:** `LOCK` prefix (e.g., `LOCK CMPXCHG`) uses a cache lock (not a bus lock, unless the atomic straddles two cache lines—always align!) and implies a full StoreLoad fence.
- **ARM64 legacy LL/SC:** Load-Linked/Store-Conditional (`LDXR`/`STXR`) marks a reservation and loops if invalidated—prone to livelock under contention, which is why `weakCompareAndSet` exists to avoid nested retry loops.
- **ARM64 LSE (Graviton4 / Neoverse):** Large System Extensions (mandatory since ARMv8.1) provide single-instruction far-atomics (`CASAL`, `LDADDAL`, `SWPAL`) that execute at the shared cache or interconnect instead of dragging the line back and forth. Always build with `-moutline-atomics` or a target `-march`.

**Compare-And-Swap (CAS) hygiene.** Any retry loop `do { old = v.get(); next = f(old); } while (!v.compareAndSet(old, next))` must keep `f(old)` pure and side-effect-free. Prefer `fetch_add` / `LDADD` over CAS loops because it never fails or retries; for counters, prefer striped `LongAdder`. Remember CAS compares *values*, not histories—vulnerable to the **ABA problem** (pointer recycled `A → B → A`), solved via double-width tagged CAS (`cmpxchg16b`) or deferred reclamation like hazard pointers, epochs, and Read-Copy-Update (RCU) (covered in [Chapter 09](09-lock-free-rcu-and-ring-buffers.md); C++26 added standard `<hazard_pointer>` and `<rcu>`).

**Worked Micro-Example: Cache-Line Transfers Under Contention.** An uncontended local atomic costs tens of cycles (~5 ns); a contended atomic needing a same-socket cache-line transfer costs ~10× more (~60 ns, and 2–4× higher cross-socket). Suppose 4 threads on 4 cores each perform 1,000,000 increments (`N = 4,000,000` total). Define batching factor `b` as consecutive wins by one core before losing the line:

```text
  transfers ≈ N / b
  time      ≈ transfers × t_c2c  +  N × t_local
```

With `t_c2c = 60 ns` and `t_local = 5 ns` (`N × 5 ns = 20 ms` baseline):

| Scenario | Batch `b` | Transfers | Wall Time |
| :--- | :--- | :--- | :--- |
| 4 threads, ping-pong | `1` | 4,000,000 | **260 ms** |
| 4 threads, mild batch | `4` | 1,000,000 | **80 ms** |
| 1 thread, no sharing | `∞` | 0 | **20 ms** |
| 4 threads, 4 stripes | `∞` | 0 | **5 ms** |

Four threads sharing one counter run **4×–13× slower** than one thread. Padding each thread's counter onto its own 64-byte cache line eliminates every transfer:

```text
  ┌──────────────────┐  ┌──────────────────┐
  │ line 0: c0 + pad │  │ line 1: c1 + pad │  ...
  │ owned by T0      │  │ owned by T1      │  transfers=0
  └──────────────────┘  └──────────────────┘
```

All four threads finish in parallel in **5 ms** (52× faster than ping-pong). Caveat: hardware arbitration often nudges `b > 1`, and striped counters trade exact atomic reads for snapshot sums—great for metrics and rate limiters, wrong for bank balances.

Order-of-magnitude latency ladder (always re-measure on your target SKU):

| Operation | Order | Bottleneck |
| :--- | :--- | :--- |
| Plain L1d load hit | ~1 ns | Pipeline |
| Uncontended atomic RMW | ~5–10 ns | Local L1d (Modified) |
| Contended atomic (same socket) | ~50–80 ns | LLC / mesh transfer |
| Cross-socket line transfer | 2×–4× local | Interconnect hop |
| `futex` wait + wake round-trip | ~1–5 µs | Syscall + scheduler |

### 3.4 Futexes, Spin-vs-Park & Priority Inversion

Blocking a thread requires the kernel (~1–5 µs round-trip including syscall, scheduling, and cache/Translation Lookaside Buffer (TLB) refill), yet an uncontended mutex costs tens of nanoseconds. Linux solves this with the **Fast Userspace Mutex (`futex`)**: a 32-bit aligned user-space integer where the kernel enters *only* on contention.

A classic three-state mutex (`0` = unlocked, `1` = locked, no waiters, `2` = locked, maybe waiters):

```text
  LOCK (user space)               UNLOCK (user space)
  CAS 0 -> 1 ?                    old = XCHG(word, 0)
   ├─ yes -> DONE (0 syscalls)     ├─ old == 1 -> DONE
   └─ no  -> loop:                 └─ old == 2 ->
       old = XCHG(word, 2)            futex_wake(&word, 1)
       if old == 0: DONE
       futex_wait(&word, 2)  <─ sleeps ONLY if *word == 2
       goto loop
```

State `2` is essential: without it, every unlock would need a `futex_wake` syscall. Equally critical is `FUTEX_WAIT(&word, expected)`: the kernel performs the load, compare, and enqueue as **one atomic sequence**. If the holder unlocked right before the syscall, `FUTEX_WAIT` returns `EAGAIN` instead of sleeping forever (closing the lost-wakeup race—the same reason Java requires `while (!cond) wait()` under a monitor).

Inside the kernel, waiters sit in a hash table keyed by `(mm, addr)` for `FUTEX_PRIVATE_FLAG` (fast, default for process-private pthreads) or `(inode, offset)` for shared memory:

```text
  &lock_word ─► hash(key) ─► bucket[i] (spinlock)
                              └─ waiter0 ─► waiter1 ─► ...
```

Modern Linux (`6.16+` through `6.18 / 7.3 LTS` & `7.4 mainline`) fixed global bucket-spinlock contention on large Non-Uniform Memory Access (NUMA) servers with per-process private futex hash tables, `FUTEX2_NUMA` / `FUTEX2_MPOL` placement, `futex_waitv()` (multi-wait up to 128 futexes), and robust-futex fixes (`FUTEX_OWNER_DIED` recovery for crashed lock holders like PostgreSQL backends).

How mainstream runtimes map onto futexes:

| Primitive | Runtime Path | Kernel Syscall |
| :--- | :--- | :--- |
| `pthread_mutex` / `std::mutex` | glibc 3-state fast path | `FUTEX_WAIT_PRIVATE` |
| Java `synchronized` | `ObjectMonitor` spin+park | futex (`pthread_cond`) |
| `ReentrantLock` / `park()` | `AbstractQueuedSynchronizer` | futex |
| **Virtual thread park** | Yield stack to heap | **None (0 syscalls)** |

**Spin vs. Park.** Spinning burns CPU proportional to wait length; parking pays a fixed cost `cost_park`. The break-even spin count is `n* = cost_park / cost_spin`. At `cost_park ≈ 2,000 ns` and `40 ns` per padded spin, `n* = 50` iterations—matching adaptive mutexes (`PTHREAD_MUTEX_ADAPTIVE_NP`, JVM `ObjectMonitor`). If you spin, obey three rules: (1) **test-then-test-and-set** (poll with a plain load so the line stays Shared; CAS only when free); (2) emit a pause hint (`PAUSE` on x86, `YIELD`/`ISB` on ARM64, `Thread.onSpinWait()` in Java—calibrate in nanoseconds since `PAUSE` latency varies by CPU generation); (3) use exponential backoff.

Spinning collapses under **lock-holder preemption** when the scheduler or hypervisor deschedules the holder. Linux 7.0+ attacks this at the root via **restartable sequences (`rseq`) time-slice extensions**, letting a short user-space critical section request a bounded slice extension via shared memory with zero syscalls. Inside the kernel (where interrupt handlers cannot sleep), Linux uses **queued spinlocks (`qspinlock`)**—a Mellor-Crummey & Scott (MCS) queue where each waiter spins on its *own* cache line, bounding hand-off to one coherence transfer.

**Priority Inversion & Proxy Execution.** When a High-priority task blocks on a lock held by a Low-priority task, a Medium-priority task unrelated to the lock can preempt Low indefinitely—the bug that repeatedly reset the 1997 Mars Pathfinder, and the root cause whenever a starved batch job holds a DB/Redis lock needed by a p99 auth path:

```text
  Low  │██ lock L │                   │██ unlock L
  High │          │ wait L (BLOCKED!) │ runs
  Med  │          │███████████████████│ <- preempts Low!
```

Linux **Priority Inheritance (`FUTEX_LOCK_PI`)** stores the owner's Thread ID (`TID`, or `FUTEX_WAITERS | TID`) in the futex word—preserving the uncontended user-space CAS fast path—and links waiters to a kernel `rt_mutex` to boost the holder across lock chains. Because real-time priority boosts do not compose with fair-class Earliest Eligible Virtual Deadline First (EEVDF) or `sched_ext` (see [Chapter 07](07-scheduling-eevdf-cgroups-and-isolation.md)), Linux 7.1+ introduced **Proxy Execution**: the scheduler picks blocked thread A, follows the lock chain to holder B, and runs B using A's scheduling context and deadline. Linux 7.2+ also added **cache-aware scheduling** to co-locate communicating threads inside the same Last-Level Cache (LLC).

### 3.5 The Unified Memory-Order Mapping

Memorize this cross-stack ladder (weakest to strongest):

| C++26 Order | Java `VarHandle` | Linux Kernel | x86 / ARM64 |
| :--- | :--- | :--- | :--- |
| plain *(UB race)* | plain field | plain deref | `mov` / `ldr` |
| *(compiler only)* | `VarHandle` plain | `READ/WRITE_ONCE` | `mov` / `ldr` |
| `relaxed` | `get/setOpaque` | `atomic_read/set` | `mov` / `ldr` |
| `acquire`/`release` | `getAcquire`/`setRelease` | `smp_load_acquire` / `smp_store_release` | `mov` / `ldar`, `stlr` |
| `seq_cst` | `volatile` / `getVolatile` | `smp_mb()` + op | `xchg`, `mfence` / `dmb ish` |

Four subtleties this table hides:
1. **Java `volatile` is full `seq_cst`.** Every `volatile` write emits a locked StoreLoad fence on x86 and full ordering on ARM64. On write-heavy publication paths, `VarHandle.setRelease` beats `volatile`.
2. **Java plain ≠ C++ `relaxed`.** Plain fields can tear or be hoisted; `getOpaque`/`setOpaque` is Java's true `relaxed` equivalent (bitwise atomic, per-variable coherent).
3. **`final` freeze semantics.** Properly constructed `final` fields are safely visible without locks (why `String` is thread-safe). JDK 26+ (JEP 500) warns on reflective `final` mutation (`--illegal-final-field-mutation=deny` enforces it).
4. **Double-Checked Locking (DCL).** Requires `volatile` so the reference cannot publish before constructor writes finish, plus a local variable `c` to cut hot-path volatile reads from 3 to 1:

```java
private static volatile Config instance; // load-bearing
static Config get() {
    Config c = instance;                 // 1st read (hot)
    if (c == null) {
        synchronized (Holder.class) {
            c = instance;
            if (c == null) instance = c = new Config();
        }
    }
    return c;
}
```

In production Java, prefer `static final Config INSTANCE = new Config();` inside a nested holder class—JVM class initialization is already lazy, thread-safe, and zero-overhead after first access.

## 4. In Production & Live Inspection

**Modern runtimes in late 2026.** On **JDK 25 LTS & JDK 27**, lightweight locking is default, **JEP 491** unpinned `synchronized` monitors so virtual threads yield their heap-stored continuations with *zero futex syscalls* instead of stalling carrier threads (only native JNI / Foreign Function & Memory (FFM) frames still pin), **Compact Object Headers** (12B → 8B, default in JDK 27 via JEP 534) pack more objects per cache line, and **Scoped Values** (JEP 506) replace `ThreadLocal` cleanly. Systems that want zero memory-model bugs opt out via single-writer architectures—Redis's single-threaded command loop and the LMAX Disruptor ring buffer—or compile-time `Send`/`Sync` enforcement in Rust. Shared-memory kernel rings like `io_uring` rely directly on the acquire/release pairing above (see [Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)).

**Live inspection commands** (see [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md) for deeper eBPF tracing):

```bash
# 1. Catch true & false cache-line sharing (HITM hotspots)
sudo perf c2c record -F 60000 -a -- sleep 10
sudo perf c2c report --stdio -g

# 2. Measure kernel mutex / futex / spinlock wait times
sudo perf lock contention -ab -E 15 -- sleep 10

# 3. Hardware cache misses & locked instruction overhead
perf stat -e cache-misses,L1-dcache-load-misses -p <PID>

# 4. Trace futex wait latency histogram (ns) via bpftrace
sudo bpftrace -e '
  t:syscalls:sys_enter_futex { @ts[tid] = nsecs; }
  t:syscalls:sys_exit_futex /@ts[tid]/ {
    @us = hist((nsecs - @ts[tid]) / 1000);
    delete(@ts[tid]);
  }'
```

For verification before production: run **ThreadSanitizer** (`-fsanitize=thread`) on C/C++/Go/Rust CI, **jcstress** (OpenJDK's litmus harness) on lock-free Java code, Rust **Loom** for exhaustive unit interleavings, and **`herd7`** (`tools/memory-model`) for Linux kernel litmus tests.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Default to standard locks.** An uncontended `std::mutex`, `ReentrantLock`, or `synchronized` is one user-space CAS—identical in cost to hand-rolled atomics, composable, and readable. Only drop below locks after `perf c2c` or `perf lock contention` proves contention, and fix *design* (sharding, batching, single-writer) before writing lock-free code.
- **Why not SC hardware or Hardware Transactional Memory?** SC hardware kills store buffers and tanks throughput; Intel Transactional Synchronization Extensions (TSX) were disabled or removed across server fleets after side-channel vulnerabilities. Neither is a production foundation.
- **False sharing in disguise.** Unrelated counters sharing one 64-byte line (128 bytes effective with spatial pair-prefetching) trigger full MESI ping-pong. Pad hot fields with `@Contended` or `alignas(64)` (see [Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)).
- **Spinning inside oversubscribed containers.** In Kubernetes pods with CPU throttling or noisy VMs, long user-space spins burn quota waiting on a preempted lock holder. Prefer adaptive futexes or virtual threads.
- **Missing pair or accidental barrier.** Adding debug logs masks races by introducing locks; forgetting the matching `acquire` on the reader side leaves ARM64 wide open to stale reads.

## 6. 60-Second Cheat Sheet

- **Coherence ≠ Consistency:** MESI orders writes to *one* address; the memory model orders accesses *across* addresses.
- **x86-TSO vs ARM64:** x86 only reorders Store→Load; ARM64 reorders all four pairs—and compilers reorder on *both*.
- **Happens-before is portable:** Build `program_order` + `synchronizes-with` edges (release↔acquire); never guess instruction order.
- **Java `volatile` = `seq_cst`:** Expensive StoreLoad fence on write; use `VarHandle.setRelease`/`getAcquire` or `getOpaque` when weaker suffices.
- **Contended atomics cost ~10×–100× local ops:** Sharding onto separate cache lines (`LongAdder`) beats any clever CAS loop on a hot line.
- **Futex fast path = zero syscalls:** State `2` signals waiters; `FUTEX_WAIT` atomically checks and blocks to prevent lost wakeups.
- **Spin only below `cost_park / cost_spin`:** Poll with plain loads, emit `PAUSE`/`onSpinWait()`, back off, and watch for lock-holder preemption.
- **Priority inversion hits p99s:** Use `FUTEX_LOCK_PI` or modern Linux Proxy Execution, and inspect real sharing with `perf c2c`.

---

**Previous:** [07. CPU Scheduling: EEVDF, Cgroups & Isolation](07-scheduling-eevdf-cgroups-and-isolation.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [09. Lock-Free Programming, RCU & Ring Buffers](09-lock-free-rcu-and-ring-buffers.md)
