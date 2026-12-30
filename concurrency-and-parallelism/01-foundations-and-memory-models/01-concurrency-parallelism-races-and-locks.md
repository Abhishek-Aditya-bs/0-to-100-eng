← [Concurrency & Parallelism](../README.md) · Next: [02. Coordination Primitives & Concurrent Patterns →](02-coordination-primitives-and-concurrent-patterns.md)

# 01. Concurrency, Parallelism, Races & Locks

> **Concurrency is how you structure a program; parallelism is how hardware executes it.** Adding cores or threads without eliminating serial sections, cache-line bouncing, and unsynchronized interleavings does not merely plateau throughput — it pushes real systems into retrograde collapse.

---

## 1. The Engineering Problem

A pricing service runs on 16-vCPU boxes at 2,400 req/s. To handle 3× traffic, the team upgrades to 96-vCPU instances expecting at least 4× throughput. Instead, throughput limps to **3,100 req/s** (1.3× for 6× cost), p99 latency jumps from 40 ms to 180 ms, and CPU sits at a misleading "38% utilized".

The same pattern hits single locks. Moving a `synchronized` rate limiter from 8 vCPUs (64 threads) to 64 vCPUs (400 threads) drops throughput from **240k req/s to 96k req/s** at 94% CPU — only ~12% of which is useful work.

Both failures share one root cause: treating **cores**, **threads**, and **locks** as linear multipliers. Cores are hardware you buy; parallelism is a property of your dependency graph. Threads carry real kernel RAM and cache-eviction costs. And a contended lock is a physical protocol bouncing a 64-byte cache line between cores.

---

## 2. The Mental Model in One Picture

```text
  CONCURRENCY (code structure)  PARALLELISM (execution)
  1 core, interleaved:          2 cores, simultaneous:
  [core 0: AAA BBB AAA BBB]     [core 0: AAAAAAAAAAAAA]
                                [core 1: BBBBBBBBBBBBB]
  Wins: I/O overlap, UX,        Wins: job latency &
        clean state machines          throughput
                         │
                         ▼
  ┌───────────────────────────────────────────────────┐
  │ 1. SCALING LAWS: Amdahl (s), Gustafson (scaled),  │
  │    USL (contention σ + quadratic coherency κ)     │
  ├───────────────────────────────────────────────────┤
  │ 2. THREADS: OS thread = 36–95 KiB real RAM        │
  │    + ~1.9 µs direct switch + 4–30+ µs cache miss  │
  ├───────────────────────────────────────────────────┤
  │ 3. HAZARDS: Data Race (missing happens-before)    │
  │    ≠ Race Condition (broken check-then-act spec)  │
  ├───────────────────────────────────────────────────┤
  │ 4. LOCK PHYSICS: Uncontended ~15–20 ns vs Sleep   │
  │    3–10 µs (200–500×). Rank by coherence/handoff: │
  │    TAS O(n)/spin → TTAS O(n) → MCS/CLH O(1)       │
  └───────────────────────────────────────────────────┘
```

---

## 3. How It Actually Works

### 3.1 Concurrency, Parallelism & the Four Scaling Laws

Rob Pike's distinction is exact: **concurrency** is dealing with many things at once (source semantics with no total order), while **parallelism** is doing many things at once (simultaneity on distinct hardware). They are orthogonal:

| Quadrant | Example | Why |
|---|---|---|
| Neither | Sequential `for` loop | 1 stream, 1 core |
| Parallel only | SIMD vector add, ParallelGC | Many lanes, 1 order |
| Concurrent only | Node.js, 1-vCPU virtual thr | Many tasks, 1 core |
| Both | Netty on 16 cores, ZGC | Many tasks, many cores |

Single Instruction Multiple Data (SIMD) executes 8+ lanes at once with one program counter and zero races (**parallel, not concurrent**). Overlapping three 40 ms I/O calls on one core cuts latency from 120 ms to 40 ms with zero parallelism (**concurrent, not parallel**).

Parallelism takes three shapes: **task** (independent branches; span = max branch), **data** (partitioned array + reduce; scales to millions), and **pipeline** (overlapped stages; raises throughput to `1 / max(stage)` but **never** reduces per-item latency).

Four quantitative laws govern what extra cores or concurrency buy:

- **Little's Law (`L = λ × W`):** In-flight count `L` equals arrival rate `λ` times mean time in system `W`. At `λ = 12,000 req/s` and `W = 8 ms`, `L = 96` fits a 200-thread pool. If 5% of downstream calls degrade to 800 ms, `W = 47.6 ms` and `L = 571` — exhausting the pool and triggering queueing collapse.
- **Work-Span Model:** Total work `T_1`, longest dependency chain (span) `T_∞`, Brent's bound `T_p ≤ T_1/p + T_∞`, max parallelism `P = T_1 / T_∞`. Sorting `10⁶` elements with naive parallel mergesort (sequential merge, `T_∞ = Θ(n)`) caps `P = 20`. Parallelizing the merge (as Java's `Arrays.parallelSort` does via `FJMerger`) drops `T_∞` to `Θ(log³ n)` and raises `P ≈ 2,500`.
- **Amdahl's Law (fixed problem):** With serial fraction `s`, `S(p) = 1 / (s + (1 - s)/p)` and `S(∞) = 1 / s`. At `s = 0.05`, 64 cores yield **15.42×** (24% efficiency) and 256 cores yield **18.62×** (7% efficiency). Inverting `s = (1/S - 1/p) / (1 - 1/p)`: achieving 100× on 128 cores requires **`s ≤ 0.22%`** (≤ 2.2 ms serial per 1 s). Adding per-worker coordination `c×p` creates a finite optimum `p* = √((1 - s)×W / c)`.
- **Gustafson's Law (fixed time, scaled problem):** `S(p) = p - s' × (p - 1)`. Applies when bigger hardware buys a larger or finer problem in the same window (LLM training, weather simulation, ray tracing) — **not** fixed-payload user requests with latency SLOs.
- **Universal Scalability Law (USL):** Neil Gunther generalizes Amdahl by adding quadratic **coherency** `κ` (all-pairs agreement across `N(N - 1)/2` core pairs) alongside linear **contention** `σ`:

```text
                       N
  C(N) = ─────────────────────────────────
         1 + σ·(N - 1) + κ·N·(N - 1)

  Peak concurrency:   N* = √( (1 - σ) / κ )

  Worked (σ = 0.03, κ = 0.0005 → N* = 44):
    N =   8  →   6.46×   (81% efficiency)
    N =  44  →  13.60×   ← PEAK (31% eff)
    N = 256  →   6.20×   WORSE than 8 cores!
```

Physically, `κ` is cache-line ping-pong (~59 ns intra-socket, ~138 ns cross-socket vs ~1 ns L1 hit) and Compare-And-Swap (CAS) retry storms. Because `N* ≈ 1 / √κ`, halving `κ` moves the peak by only `√2`. On 192-core Graviton5 or 256-core EPYC hosts, running multiple replicas below `N*` beats scaling one process past `N*`.

### 3.2 OS Threads, Context Switching & Pool Sizing

A **process** is an isolation boundary (virtual address space, page tables, file-descriptor table, crash blast radius). A **thread** is a schedulable register set plus stack sharing that address space.

Linux represents both as `task_struct` created via `clone()` — threads simply pass sharing flags (`CLONE_VM | CLONE_FILES | CLONE_SIGHAND | CLONE_THREAD`). For `task_struct`, syscall trap, and Translation Lookaside Buffer (TLB) shootdown internals, see [OS Fundamentals Ch 06](../../os-fundamentals/02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md).

Threads are not "lightweight". Measured costs on Linux/aarch64:

| Item | OS `pthread` | JVM Platform Thread |
|---|---|---|
| Create + join | ~23.7 µs (`fork` 134 µs) | ~82.6 µs (GC/safepoint) |
| User stack VA | 8 MiB (`ulimit -s`) | 1 MiB x86 / 2 MiB arm64 |
| Idle real RAM | **~36 KiB** | **~90–95 KiB** |
| Kernel stack | 16 KiB unswappable | 16 KiB unswappable |

Every OS thread consumes `THREAD_SIZE = 16 KiB` of pinned, unswappable `KernelStack` plus ~11.5 KiB of kernel slab bookkeeping. Lowering `-Xss` shrinks virtual address space, **not** resident RAM.

Switching threads on the same core costs **~1.9 µs direct** (syscalls, wakeup, EEVDF pick, register swap); switching processes adds **~0.9 µs** for `switch_mm()` (ASID/PCID and TLB churn); cross-core wakeups cost **~4.6 µs** regardless due to Inter-Processor Interrupts (IPI). Worse is the **indirect cost** of refilling evicted L1/L2 caches and branch predictors:

```text
  T_switch = T_direct + T_indirect
  T_indirect ≈ (W / L) × (t_miss / MLP)

  W = hot working set (B)     L = 64 B cache line
  t_miss = 20 ns (L3) / 100 ns (DRAM)    MLP ≈ 10

  1 MiB working set: ~4.1 µs indirect (linear scan),
                     ~33 µs indirect (Java object graph)
```

Two context-switch truths overturn common myths:
- **Voluntary vs involuntary ratios pinpoint bottlenecks:** High voluntary switches mean threads are waiting (I/O, locks); high involuntary switches mean CPU oversubscription or cgroup throttling; high rates of both (>50k/s/core) signal lock convoying.
- **Oversubscribing CPU-bound work hurts latency, not throughput:** Running 64 CPU-bound threads on 4 cores keeps throughput flat (`R × T_switch` is just 0.08% at EEVDF's ~2.4 ms slices), while per-task latency degrades 15× linearly.

**Why M:N threading died in 2003 and returned in Go/Java:** Classic OS M:N libraries (Solaris LWPs, Linux NGPT, FreeBSD KSE) failed because blocking C syscalls stalled kernel carriers, POSIX signals broke on unmounted user threads, two blind schedulers fought each other, and `gdb`/`perf` went blind.

Go goroutines and JDK virtual threads (**~0.67 KiB** heap per parked thread — 140× smaller than platform threads) succeeded because **the managed runtime owns the I/O library** (`netpoll`, `java.nio`) and rebuilds observability.

**Thread pool sizing** follows Little's Law (`C` = container-visible cores, `U` = target utilization 0.7–0.8, `W/S` = wait-to-compute ratio):

```text
  N = C × U × (1 + W / S)

  Example: 4 cores, U = 0.8, 2 ms CPU, 18 ms DB wait
    N = 4 × 0.8 × (1 + 18/2) = 32 threads  (NOT 200!)
  Check: 32 × 50 req/s = 1,600 req/s → 3.2/4 cores = 80%
```

Beware the pool behind the pool: databases hit their USL peak `N*` early. HikariCP's rule — `connections = (DB_cores × 2) + effective_spindles` (~9 for a 4-core SSD Postgres) — caps concurrency at `N*`.

```text
  ThreadPoolExecutor.execute() growth trap:
  [workers < core] ──no──▶ [queue.offer()] ──full──▶
  [workers < max]  ──no──▶ [RejectedExecutionHandler]
  (Unbounded LinkedBlockingQueue makes `max` dead code!)
```

Queue choice also drives overhead: `SynchronousQueue` pays a direct thread handoff (~3,105 ns/item) vs ~277 ns for `LinkedBlockingQueue` and ~339 ns for bounded `ArrayBlockingQueue`.

### 3.3 Data Races, Race Conditions & Critical Sections

"Thread-safety" is actually **three separate properties**:

- **Atomicity:** `count++` is read-modify-write (`getstatic`, `iadd`, `putstatic`). Across 4 threads × 1M increments, plain `int` lost 42% (cold) and **0% (warm, lucky JIT hoisting)**; **`volatile int` lost 71.9% and ran 10× slower** (forcing coherent trips widened the race window); `AtomicInteger` lost 0% and ran 6× faster than `volatile` via single-instruction ARM LSE `ldaddal` / x86 `lock xadd`.
- **Visibility:** Without a happens-before edge, a JIT compiler legally hoists `while (!stop)` into `if (!stop) for(;;);` — spinning forever. Hardware cache coherence (MESI) propagates in tens of nanoseconds; unbounded staleness comes from compiler hoisting and store buffers.
- **Ordering:** Store Buffering (`SB`) breaks Sequential Consistency on every real CPU (x86-TSO, ARM, RISC-V):

```text
  Initially x = y = 0   (core-local store buffers delay)
  Thread 0:  x = 1;  r1 = y      ──┐ Both read stale L1:
  Thread 1:  y = 1;  r2 = x      ──┘ r1 == 0 && r2 == 0!
  Measured (aarch64, 2M runs): 26 hits raw; 0 w/ fence
```

Unsafe publication (`config = new Config(); ready = true;`) fails identically; fix with `volatile` or `final` fields (JLS 17.5 freeze — Java `record`s publish safely for free).

**Data race ≠ race condition:** A **data race** holds when two accesses (1) touch the same location, (2) ≥ 1 is a write, (3) run on different threads, (4) lack a happens-before edge, and (5) ≥ 1 is non-atomic. It is **mechanical** — detectable by ThreadSanitizer (TSan) or Go `-race`.

A **race condition** is **semantic** — an allowed interleaving violates your specification even with zero data races. Calling `if (!m.containsKey(k)) m.put(k, new Obj())` on `ConcurrentHashMap` has zero data races (TSan reports clean), yet creates **25–45% duplicate objects**. Fix by widening the atomic region (`computeIfAbsent`, `SELECT ... FOR UPDATE`, optimistic `@Version`, S3 `If-Match`). Filesystem Time-of-Check to Time-of-Use (TOCTOU) bugs (`access()` then `open()`) are the same class.

| | No Data Race | Has Data Race |
|---|---|---|
| **No Race Cond.** | Correct | "Benign" (`String.hashCode`) |
| **Has Race Cond.** | Check-then-act on `CHM` | Plain `count++` (lost sum) |

**The benign-race myth:** `String.hashCode()` caches an idempotent 32-bit `int` without `volatile` only because the Java Memory Model (JMM) forbids Undefined Behavior (UB) and guarantees 32-bit `int` non-tearing (JLS 17.7 still allows torn non-volatile 64-bit `long`/`double`!). In C/C++, *every* data race is UB and can miscompile arbitrary code.

**Critical sections & why Peterson fails on silicon:** Dijkstra's critical section problem requires (1) **Mutual Exclusion** (safety), (2) **Progress** (no deadlock; remainder-section threads cannot block entrants), and (3) **Bounded Waiting** (no starvation).

Peterson's 1981 algorithm (`flag[me]=true; turn=other; while(flag[other] && turn==other);`) proves all three under sequential consistency — yet **fails ~1 time per million entries on real aarch64 silicon** due to store→load reordering (0 failures once a `seq_cst` fence / `dmb ish` / `mfence` is added). Pure-software locks also need `O(n)` space and full fences, proving why hardware atomic read-modify-write instructions are mandatory.

Why races evade staging: `n` threads of `k` steps yield `(n×k)! / (k!)^n` interleavings (4 threads × 10 steps = **4.7 × 10²¹**). Meanwhile, race collision rate scales quadratically with arrival rate `λ` and window `w`: `R = 2 × λ² × w`. A 400× traffic gap (20,000/s prod vs 50/s staging) produces a **160,000×** bug-rate gap (40/s vs once per 67 minutes).

### 3.4 Pathologies: Deadlock, Livelock, Starvation & Priority Inversion

**Deadlock** requires all four **Coffman conditions** simultaneously: (1) Mutual Exclusion, (2) Hold and Wait, (3) No Preemption, (4) Circular Wait. Break any one to prevent it.

In 95% of systems, break **Circular Wait** with **global lock ordering** (lock `min(from.id, to.id)` before `max`, adding a tie-breaker lock if identity hashes collide). `tryLock(timeout)` breaks No Preemption only when paired with rollback and jittered backoff. Databases rely on **lazy detection + rollback** (PostgreSQL waits `deadlock_timeout = 1s` before scanning the wait-for graph; InnoDB detects eagerly).

| Pathology | Threads | CPU | Progress |
|---|---|---|---|
| **Deadlock** | Blocked | 0% | None, forever |
| **Livelock** | Running | 100% | None, forever |
| **Starvation** | Running | 100% | Some; victim stuck |

**Livelock** occurs when active threads cycle without progress — synchronized retries, mutual `tryLock` rollback, or network receive livelock (solved in Linux via NAPI interrupt-to-polling). Cure: **break symmetry** with randomized full jitter (`random(0, min(cap, base × 2^attempt))`). **Starvation** occurs when unfair barging or reader-preference Read-Write (RW) locks permanently shut out a waiter or writer.

**Priority Inversion** mixes locks with thread priorities:

```text
  H (high)  ....[BLOCKED on L's lock]..........[runs]
  M (med)   ....[PREEMPTS L; unrelated work!]..
  L (low)   [acq]..............................[rel]
            ──────── unbounded wait for H ─────────►
```

In July 1997, **Mars Pathfinder** suffered repeated total resets because low-priority `ASI/MET` held VxWorks' `select()` mutex (priority inheritance disabled for speed), got preempted by medium-priority comms tasks, and starved high-priority `bc_dist` past `bc_sched`'s 8 Hz (125 ms) watchdog cycle. JPL reproduced it in <18 hours using always-on ring-buffer tracing and patched the flag remotely.

Standard fixes are the **Priority Inheritance Protocol (PIP)** — boost `L` transitively to `H`'s priority (Linux `FUTEX_LOCK_PI`, mainline `PREEMPT_RT` merged in Linux 6.12) — and **Priority Ceiling Protocol (PCP)** — raise any holder immediately to the lock's declared ceiling (prevents deadlock too, needs static claims).

On Linux/JVM, thread priorities are mostly no-ops, but **Kubernetes CFS cgroup throttling** recreates Pathfinder: a thread holding a hot lock freezes for up to a 100 ms quota period while waiters pile up, creating p99 spikes in 100 ms multiples.

### 3.5 Lock Mechanics, Contention Anatomy & Granularity

Hardware offers non-failing atomics (`xchg`, `lock xadd` / ARM LSE `ldadd` — wait-free, bounded) and failing atomics (`lock cmpxchg` CAS, RISC-V `Zacas` `amocas`, ARM/POWER Load-Linked/Store-Conditional `LDXR/STXR` — universal, consensus number ∞).

CAS loops can starve and suffer pointer ABA unless tagged or epoch-reclaimed; LL/SC avoids ABA but fails spuriously on false sharing. On ARM Neoverse, **far atomics** pipeline `ldadd` at L3, whereas failing far-atomic LSE `CAS` can scale quadratically worse than LL/SC at high thread counts.

Model a lock as a queue with critical section `s` and cache-line handoff `h(n)` across `n` contenders: `Throughput T(n) = 1 / (s + h(n))`, utilization `ρ = λ × (s + h(n))`, waiters `n = λ × W`. Past `ρ ≥ 0.8`, wait time explodes — and if `h(n)` grows with `n`, service time degrades *with* load.

```text
  LOCK EVOLUTION BY COHERENCE MESSAGES PER HANDOFF
  ─────────────────────────────────────────────────────
  TAS spinlock : O(n) RFOs EVERY spin → stalls holder!
  TTAS         : Spin on L1 Shared load (0 traffic held)
                 Θ(n) invalidation storm on release
  Ticket lock  : Wait-free xadd FIFO; still Θ(n) storm
                 on `serving`; VM waiter preemption risk
  MCS / CLH    : Private node per waiter → Θ(1) msgs!
                 (A releases → 1 write to B.locked only)
  Futex mutex  : 0/1/2 user word; 0 syscalls uncontended
                 (~15–25 ns) vs 3–10 µs sleep (200–500×)
```

- **Spin hints & backoff:** `pause` costs **~140 cycles** since Intel Skylake (up from ~10; pre-2016 spin counts are 14× off); ARM `wfe` sleeps until line write; Java uses `Thread.onSpinWait()`. Exponential jittered backoff cuts TTAS traffic toward `Θ(log n)` at the cost of tail latency and fairness.
- **Queue locks in practice:** Setting TTAS `c(n - 1) = 2c` puts the MCS crossover at **`n = 3`**. Linux's 32-bit `qspinlock` uses TAS for 1 waiter, a pending bit for 2, and per-CPU MCS nodes for 3+. MCS spins on its *own* node (NUMA-local); CLH spins on its *predecessor's* node (simpler release, chosen by Java's `AbstractQueuedSynchronizer` (AQS) behind `ReentrantLock` using `LockSupport.park()`).

```text
  MCS QUEUE: O(1) COHERENCE HANDOFF
  lock.tail ──────────────────────────────────┐
                                              ▼
  [Node A: F] ──▶ [Node B: T] ──▶ [Node C: T]
   HOLDER          spins on OWN    spins on OWN
                   cache line      cache line
  A unlocks → writes ONLY B.locked = F (2 msgs total!)
```
- **Adaptive blocking & futex:** Karlin's **2-competitive** theorem says spinning for blocking round-trip cost `B` (**3–10 µs** on Linux) before sleeping never exceeds `2 × min(W, B)`. A **Fast Userspace Mutex (futex)** keeps a 3-state user word (`0` free, `1` locked, `2` locked with *possibly* waiters):

```text
   [0 unlocked] ──CAS 0→1 (0 syscalls)──▶ [1 locked]
        ▲                                      │
        │ xadd -1 == 1 (0 syscalls)  contender │ CAS 1→2
        │                                      ▼
        └── store 0 + FUTEX_WAKE ──── [2 locked+waiters]
                                               │
                                          FUTEX_WAIT
```

Linux `mutex_lock()` spins optimistically via `osq_lock` only while `owner_running()` is true; Linux 6.16 added `FUTEX2_NUMA` and task-local hash tables to stop cross-process bucket collisions. See [OS Fundamentals Ch 08](../../os-fundamentals/02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md) for kernel futex queues and MESI coherence.

- **Reader-Writer locks & Seqlocks:** RW locks serialize every reader on a shared counter line (`2c ≈ 120 ns`), capping speedup at `1 + s_r / (2c)`. For reads under ~200 ns, an RW lock is **slower than a mutex** and risks writer starvation.
- **Seqlocks & `StampedLock`:** Seqlocks (Linux vDSO `clock_gettime` at ~20 ns; Java `StampedLock.tryOptimisticRead`) eliminate reader writes: writer bumps `seq` odd→even; reader copies values and retries if `seq` changed or was odd. Values only (no pointer dereferencing), readers can starve under heavy writes, and `StampedLock` is non-reentrant.
- **Granularity, Striping & False Sharing:** Coarse locking is the right default; stripe only the profiled hot lock using four rules: (1) power-of-2 stripes with bitmask, (2) hash spread `h ^ (h >>> 16)`, (3) **128-byte** padding (`@Contended` default, defeating Intel's L2 adjacent-line prefetcher false sharing), and (4) lock ordering on multi-key ops. `LongAdder` applies padded striping to counters, beating `AtomicLong` by 10×+ at 32+ threads.
- **Convoying & Fairness Tax:** When a holder is preempted, waiters queue and hand off in lockstep. Enforcing strict FIFO (`new ReentrantLock(true)`) forces a park/unpark per handoff — measured **210–300× slower** than default barging under contention (6,500 ns vs 28 ns/op).

---

## 4. In Production & Live Inspection

Modern runtimes have eliminated several legacy concurrency traps:

- **JVM Monitors & Virtual Threads (JDK 25 LTS / 26 / 27):** **JEP 491** (JDK 24+) unpinned virtual threads inside `synchronized`, fixing the 2024 Netflix carrier-starvation deadlock (native frames still pin). **ScopedValue (JEP 506, final JDK 25)** replaces `ThreadLocal` safely at 1M virtual threads.
- **JVM Header & JIT Evolution:** **Biased locking** was removed (JDK 18) because safepoint revocations hurt tail latency; its replacement, **`LM_LIGHTWEIGHT`** per-thread lock stacks (default JDK 23+, legacy `-XX:LockingMode` gone in JDK 27), unblocked **Compact Object Headers (JEP 519)** (opt-in JDK 25, default JDK 27 — 15–25% heap savings). HotSpot C2 **lock elision** (escape analysis) deletes non-escaping locks, and **lock coarsening** merges adjacent blocks.
- **Go (1.25+ / 1.26):** `GOMAXPROCS` reads Linux cgroup CPU quotas by default (matching JVM `-XX:+UseContainerSupport`), stopping worker thrash in small pods. `go test -race` embeds TSan (adding `linux/riscv64` in Go 1.26).
- **Shared-nothing engines:** LMAX Disruptor, Redis, and ScyllaDB/Seastar drive `κ → 0` by confining mutable state to one core per shard, avoiding locks completely.

**Live Inspection & Triage Commands:**

```sh
# 1. Real kernel thread RAM & per-thread switch ratio
grep KernelStack /proc/meminfo   # 16 KiB x threads
pidstat -w -t -p <pid> 1         # cswch vs nvcswch/s

# 2. CPU stalls (IPC < 0.5) & migrations
perf stat -e cycles,instructions,context-switches,\
  cpu-migrations -p <pid> -- sleep 10

# 3. Kernel lock contention (BPF) & false sharing (HITM)
sudo perf lock contention -a -b -- sleep 10
sudo perf c2c record -a -- sleep 5
sudo perf c2c report -NN --stdio

# 4. JVM locks (override 20ms default!), pins & NMT RAM
jcmd <pid> JFR.start settings=profile duration=60s \
  +jdk.JavaMonitorEnter#threshold=1ms \
  +jdk.ThreadPark#threshold=1ms filename=/tmp/l.jfr
jfr print --events jdk.VirtualThreadPinned /tmp/l.jfr
jcmd <pid> VM.native_memory summary   # Thread committed
asprof -e lock -t --lock 1ms -d 30 -f lock.html <pid>

# 5. Instant monitor deadlock & virtual-thread pin dump
jcmd <pid> Thread.dump_to_file -format=json /tmp/t.json
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Symptom | Likely Root Cause | First Action |
|---|---|---|
| Low counter / lost sum | Atomicity (`volatile++`) | Use `LongAdder` / `Atomic*` |
| Loop hangs forever | Visibility (JIT hoist) | Add `volatile` / hb edge |
| Duplicate side effects | Check-then-act race | `computeIfAbsent`/`FOR UPDATE` |
| 0% CPU, quiet service | Monitor deadlock | 3× `jstack` 5 s apart |
| High CPU, IPC < 0.5 | Lock storm / false share | `perf c2c` + `asprof -e lock` |
| p99 in 100 ms steps | CFS cgroup throttling | Check `nr_throttled`, raise cap |

- **The probe effect:** Adding `System.out.println` hides races via two mechanisms: `PrintStream.write` is **`synchronized`** (inserting real happens-before barriers that defeat JIT hoisting even once per 50M loops) and I/O dilates timing by 1,000×. Use lock-free per-thread ring buffers (JFR) instead.
- **"Passed 10,000 times" & `Thread.sleep(10)` are illusions:** One warm JIT compilation hides a 42% lost-update bug indefinitely. Verify primitives with **jcstress** (enumerates JMM outcomes), **Lincheck** (model-checks linearizability), TSan/`go test -race` in nightly aarch64 CI, or deterministic simulation (`rr` / seeded schedulers).
- **Lock-free ≠ faster:** A contended CAS loop generates the same `Θ(n)` coherence traffic as a TAS spinlock. Lock-free buys *progress guarantees* (freedom from priority inversion and convoying), not free throughput.
- **Dead ideas & silent traps:** Intel TSX hardware lock elision is disabled in microcode (TAA side-channels) and non-deployable. Avoid `pthread_mutex_timedlock` (`CLOCK_REALTIME` jumps on NTP step); use `pthread_mutex_clocklock` with `CLOCK_MONOTONIC`.
- **JVM leaks & benchmark traps:** `ThreadLocal` holds **weak keys** and **strong values** — forgetting `.remove()` in a thread pool leaks request graphs and Metaspace classloaders. In JMH lock benchmarks, cross-check with `-XX:-EliminateLocks` so you are not benchmarking C2 lock elision.
- **When NOT to optimize:** Uncontended, cache-hot locks cost **15–20 ns** (0 ns after elision). Below `ρ < 0.3`, stop tuning the lock. When `ρ` is hot, follow this leverage order: (1) shrink the critical section (move I/O, logging, allocation out), (2) eliminate sharing via immutability, thread confinement, or key sharding, (3) stripe with 128-byte padding, and only last swap the lock primitive.

---

## 6. 60-Second Cheat Sheet

- **Concurrency ≠ Parallelism:** Concurrency is source structure (interleaving); parallelism is hardware simultaneity. Virtual threads buy `L = λ × W` concurrency (~0.67 KiB each), not extra cores.
- **Three scaling ceilings:** Amdahl (`S(∞) = 1/s`, 100× on 128 cores needs `s ≤ 0.22%`), Gustafson (only when problem size scales with time), and USL (`N* = √((1 - σ)/κ)` — quadratic coherency makes 256 cores slower than 8).
- **Thread & switch math:** OS threads cost ~36 KiB real (~90 KiB JVM, 16 KiB unswappable kernel stack); switches cost ~1.9 µs direct plus 4–30+ µs cache reload. Size pools via `N = C × U × (1 + W/S)` and cap DB pools at `(DB_cores × 2) + spindles`.
- **Data race ≠ Race condition:** Data races lack happens-before (TSan finds them; UB in C/C++); race conditions break specifications across valid atomic steps (TSan misses them; widen the atomic op). `volatile` fixes visibility + ordering, **never** atomicity.
- **Deadlock, Livelock, Inversion:** Break Circular Wait with global lock ordering; break Livelock with randomized full jitter; watch Kubernetes 100 ms CFS throttling as modern priority inversion.
- **Rank locks by handoff coherence:** TAS `O(n)/spin` < TTAS/Ticket `Θ(n)/handoff` < MCS/CLH `Θ(1)` (Linux `qspinlock`, Java AQS). Uncontended futex/monitor is ~15–25 ns vs 3–10 µs contended (200–500×).
- **Prefer non-failing & no-sharing:** `xadd`/`LongAdder` over CAS loops; Seqlocks/`StampedLock` or immutable snapshots over RW locks for short reads (<200 ns); coarse lock first, measure `ρ`, then shrink or shard.

← [Concurrency & Parallelism](../README.md) · Next: [02. Coordination Primitives & Concurrent Patterns →](02-coordination-primitives-and-concurrent-patterns.md)
