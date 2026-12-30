← [07. Async/Await & Structured Concurrency](07-async-await-event-loops-and-structured-concurrency.md) · [Index](../README.md) · Next: [09. SIMD & Parallel Patterns →](../03-data-parallelism-and-testing/09-simd-data-parallelism-and-parallel-patterns.md)

# 08. Green Threads, Virtual Threads & Work-Stealing

> **Move scheduling from the OS kernel into user space and waiting becomes 100× cheaper—letting plain thread-per-request code scale to millions of concurrent I/O waits. Pair that with asymmetric Chase-Lev work-stealing deques and both I/O-bound services and skewed recursive compute trees saturate every core with near-zero coordination.**

---

## 1. The Engineering Problem

A microservice request typically burns ~2 ms of CPU wrapped around ~200 ms waiting on databases, Remote Procedure Calls (RPCs), and message brokers. By **Little's Law** (`L = λ × W`), in-flight concurrency `L` equals arrival rate `λ` times wall-clock latency `W`. At 5,000 req/s with `W = 0.202 s`, you hold `L ≈ 1,010` requests in flight while needing only `5,000 × 0.002 = 10` busy CPU cores.

Invert that formula and classic 1:1 thread pools hit a hard wall: `λ_max = N ÷ W`. A default 200-thread Tomcat pool caps out at `200 ÷ 0.202 ≈ 990 req/s` at 1–3% CPU utilization. Measured on a 4-core server at 5,000 req/s offered against a 200 ms downstream, a 200-thread pool achieved **998 req/s** while queueing p99 latency to **16,047 ms**; virtual threads sustained **4,762 req/s** at **200 ms** p99.

```text
  SIZING ONE SERVICE (5,000 req/s, W=202ms, L=1,010)
  1:1 OS threads : ~1 GiB virt (~30 MiB RSS), ~1,010 tasks
  Go goroutines  : ~4 MiB stacks,  16 Ms (GOMAXPROCS)
  Java VTs       : ~5-10 MiB heap, 16 FJP carriers
  Rust Tokio     : ~1-2 MiB enums, 16 workers
  4 blocks/req = 20k switches/s (~20% core on OS vs noise)
```

Each 1:1 Operating System (OS) thread reserves `1–8 MiB` of virtual address space (`-Xss` default `1 MiB` on HotSpot, `8 MiB` on glibc), commits `~28–31 KiB` Resident Set Size (RSS) plus `task_struct` and a `16 KiB` kernel stack, takes `~156–221 µs` to create, and costs `~1–10 µs` per context switch including Translation Lookaside Buffer (TLB) and L1/L2 cache pollution. By contrast, a parked Java virtual thread costs **~802 bytes** of heap, spawns in **~1.1 µs**, and switches in **~0.7–1.3 µs**.

**Why M:N died in 2003 and returned after 2009.** Solaris Light-Weight Processes (LWP), Java 1.1 green threads, and Linux Next Generation POSIX Threads (NGPT) lost to 1:1 Native POSIX Thread Library (NPTL) in 2003 due to five blockers: blocking syscalls froze carriers, no preemption allowed CPU loops to starve everyone, single-core designs couldn't scale, debuggers saw nothing, and native C frames couldn't move. Modern runtimes solved four via integrated `epoll`/`kqueue`/I/O Completion Ports (IOCP) pollers, multi-core work-stealing, preemption/safepoints, and precise Garbage Collector (GC) stack maps. Only the fifth—native/Foreign Function Interface (FFI) frames—remains.

**The scheduling half: why naive pools fail on compute.** Once tasks are cheap, two standard schedulers still break down:
- **Static partitioning** loses to skew: across 4,096 tiles with linearly growing cost, the last quarter holds `7/16` of total work, capping 4-core speedup at `16 ÷ 7 ≈ 2.29×` (measured `2.28×` vs `3.86×` under work-stealing).
- **Centralized queues** (`BlockingQueue` in `ThreadPoolExecutor`) serialize handoffs on a contended lock and cache line: measured **303.3 ns/task** vs **21.8 ns/task** for work-stealing fork-join.

---

## 2. The Mental Model in One Picture

```text
  M:N RUNTIMES + ASYMMETRIC WORK-STEALING DEQUES
  ========================================================

   1,000,000 cheap tasks (G / VirtualThread / Future)
         |            |            |            |
         v            v            v            v
  +------------------------------------------------------+
  |  User-Space Work-Stealing Scheduler (P ~= #cores)    |
  |                                                      |
  |  Worker 0 Deque             Worker 1 Deque (idle)    |
  |  +------------------+       +------------------+     |
  |  | top: oldest task |<--steal (FIFO, 1 CAS)----+     |
  |  | ...              |       |  (empty)         |     |
  |  | bot: newest task |       +------------------+     |
  |  +--------+---------+                                |
  |           ^ owner push/pop (LIFO, fast path)         |
  +-----------+------------------------+-----------------+
              |                        |
        OS Thread M0             OS Thread M1
              |                        |
  +-----------v------------------------v-----------------+
  |  OS Kernel: P runnable threads + epoll/kqueue/IOCP   |
  +------------------------------------------------------+

  BLOCKED TASK = CONTINUATION IN HEAP (no kernel stack)
  [Carrier Stack] --freeze--> [Heap StackChunk / Enum]
                  <--thaw---- (or Go 2 KiB growable stack)
```

Every lightweight concurrency model captures the same primitive—a **continuation** ("what happens next")—and differs only in *who* captures it and *how* its stack is represented (`virtual thread = continuation + scheduler + identity`):

| Stack / Capture Model | Mechanism & Memory | Trade-Off |
| :--- | :--- | :--- |
| Hand-written CPS | Continuation-Passing Style closures | No runtime cost; shreds stack traces |
| Stackless (compiler) | `async fn` → state `enum` (Rust, C#, JS) | Exact size (`0.1–2 KiB`), free FFI; **colors fns** |
| Segmented stacks | Linked stacklets (Go <1.3) | Tiny start; **hot-split** thrashing in loops |
| Contiguous growable | Go `2 KiB` → `2×` alloc, copy, fix ptrs | Zero park copy; cgo must switch OS stack |
| Heap stack chunks | HotSpot `StackChunk` freeze / lazy thaw | Uncolored Java APIs; GC scans; JNI pins |

---

## 3. How It Actually Works

### 3.1 Go G-M-P Runtime Scheduler

Go multiplexes **G** (goroutines: `2 KiB` initial contiguous stack, adaptive since Go 1.19, shrinks at GC) onto **M** (OS threads) via **P** (logical processors, count = `GOMAXPROCS`). An M must hold a P to run Go code; each P owns a lock-free **256-slot** local run queue, a 1-slot Last-In-First-Out (LIFO) `runnext` buffer, and its own allocator `mcache`.

```text
  GOMAXPROCS = P (e.g., 4)
  +--- P0 ----------------+    +--- P1 ----------------+
  | runnext: [G17]        |    | runnext: [ ]          |
  | localq (256): [G1..G6]|    | localq (256): [ ]     |
  +-----------+-----------+    +-----------+-----------+
              |  <-- steal half [G1..G3] --+
            [M0]                         [M1]
  Shared: globrunq (checked 1 in 61 ticks) + netpoller
  Watchdog: sysmon (daemon M, no P, wakes 20 us-10 ms)
```

**5-step scheduling lookup.** An M+P seeks its next G in order: (1) `globrunq` once every **61 ticks** (prime number avoiding loop resonance while preventing global starvation), (2) `P.runnext` (keeps channel handoffs hot in L1), (3) `P.localq`, (4) `netpoller` (`epoll`/`kqueue`/IOCP), and (5) **steal half** from a random victim P's local queue (`P0=[G1..G6]` becomes `P0=[G4..G6]`, `P1=[G1..G3]`).

**Blocking, syscalls, and preemption:**
- **Network I/O & channels:** `conn.Read()` parks G on the `netpoller` (`~100–200 ns` switch). Unbuffered channel sends attach a `sudog` waiter to the channel; on receive, the receiver copies directly from the sender's stack and pushes the woken G into `runnext`. `sync.Mutex` likewise parks G, never M.
- **Blocking syscalls & `cgo` P-handoff:** File I/O and C calls genuinely block M, so the runtime hands P to an idle or freshly spawned M (or `sysmon` retakes P after ~20 µs):

```text
  t=0    M0+P0 enters blocking file read (G7)
  t~0    P0 detaches -> binds M3 -> Go runs at full speed
  t=3ms  read returns -> no free P -> G7 queued, M0 idle
```

Because C cannot run on a movable `2 KiB` stack, every `cgo` call switches to M's system stack (baseline overhead cut ~30% in Go 1.26).
- **Asynchronous preemption (Go 1.14+):** Cooperative stack-guard checks at function prologues failed on tight loops with no calls. Now `sysmon` sends `SIGURG` to any G holding a P for **>10 ms**, parking it at an async-safe instruction so rogue loops cannot stall GC or starve peers.
- **Container-aware `GOMAXPROCS` (Go 1.25+):** Reads Linux cgroup CPU quotas automatically and re-evaluates ~every 30 s, eliminating the Kubernetes throttling bug where a 2-CPU pod on a 64-core host spawned 64 Ps. Go 1.26 also shipped the **Green Tea GC** as default (10–40% lower GC overhead on many-core boxes), and Go 1.27 promoted the reachability-based **`goroutineleak` profiler** to Generally Available (GA).

### 3.2 Java Virtual Threads (Project Loom, JDK 21 → 25–27)

Java retrofitted M:N threading under `java.lang.Thread` so blocking Java Database Connectivity (JDBC) and servlet code scales unchanged. Under each virtual thread sits a **delimited, one-shot `jdk.internal.vm.Continuation`** (`ContinuationScope`) scheduled on a dedicated `ForkJoinPool` in **First-In-First-Out (FIFO) (`asyncMode`)** to preserve request fairness (`parallelism = availableProcessors()`, `maxPoolSize = 256`).

**Lazy thaw and the return barrier.** Copying an 80-frame Spring stack on every `mount`/`unmount` would cost `O(D)`. Instead, only the first freeze copies all `D` frames into heap `StackChunk` objects (`~18 B/frame` plus `~802 B` base overhead). On resume, HotSpot copies back only the top 2–4 frames and installs a **return barrier** underneath:

```text
  FIRST FREEZE: O(D)            SUBSEQUENT RESUMES: O(1)
  carrier       heap chunk      carrier       heap chunk
  +--------+    +--------+      +--------+    +--------+
  | read() |    |        |      | read() |    | frm 4  |
  | driver |    | ALL 80 |      | driver |    |  ...   |
  | spring |--->| frames |      |========|<---| frm 80 |
  | ctrl   |    | copied |      | RETURN |    | (stays |
  +--------+    +--------+      | BARRIER|    | frozen)|
                                +--------+    +--------+
```

Because socket reads typically return two frames and park again, later cycles stay `O(1)` in depth: measured flat at **0.7–1.1 µs** from depth 1 to 800, and **4× faster** than a kernel switch (`1.3 µs` vs `5.2 µs`). Note that wake-ups still cost scheduling CPU: 500,000 simultaneous `Thread.sleep()` expirations finish mounting within ~638 ms (~1.3 µs each)—beware synchronized timeout thundering herds.

**Blocking hooks & pinning evolution.** Socket reads register the fd with an internal `Poller` (`epoll`/`kqueue`/IOCP) and call `Continuation.yield()`. Non-pollable file I/O stays mounted and calls `beginCompensatedBlock()`, temporarily growing carrier threads up to `maxPoolSize`.

| Blocking Scenario | JDK 21 (LTS) | JDK 24–25 (LTS) | JDK 26+ |
| :--- | :--- | :--- | :--- |
| Inside `synchronized` / monitor | **Pins carrier** | Unmounts (JEP 491) | Unmounts |
| `Object.wait()` | **Pins carrier** | Unmounts (JEP 491) | Unmounts |
| Waiting on class initializer | Pins carrier | Pins carrier | Unmounts |
| Native frame (JNI / FFM) | **Pins carrier** | **Pins carrier** | **Pins** |

On JDK 21 Long-Term Support (LTS), monitors were keyed to carriers (`P_eff = P − k`), so 4 pinned virtual threads contending on a lock held by an unmounted thread permanently deadlocked a 4-carrier JVM (Netflix's `CLOSE_WAIT` outage). **JDK Enhancement Proposal (JEP) 491 (JDK 24+, first LTS in JDK 25)** re-keyed monitors to virtual threads, eliminating `synchronized` pinning. Offload remaining native Java Native Interface (JNI) or Foreign Function & Memory (FFM) blocking calls to a dedicated platform-thread pool.

**Never pool virtual threads; use `Semaphore` & `ScopedValue`.** Frozen chunks lock in Just-In-Time (JIT) frame width at allocation: C1 warm-up frames need **~1,149 words** vs **~286 words** after C2 (4× smaller). Pooling promotes fat chunks to old-gen (Quarkus benchmark on 1 GiB heap: **461 full GCs** & −34% throughput vs **4 full GCs** unpooled). Spawn one per task (`Executors.newVirtualThreadPerTaskExecutor()`), bound downstream fan-out with a `Semaphore`, and replace `ThreadLocal` caches (hit rate collapses **99.9% → 0%**) with **`ScopedValue`** (JEP 506, final JDK 25) alongside `StructuredTaskScope` (preview through JDK 27 / JEP 533):

```java
static final ScopedValue<String> TENANT =
    ScopedValue.newInstance();
static final Semaphore DB_LIMIT = new Semaphore(50);

ScopedValue.where(TENANT, id).run(() -> {
    DB_LIMIT.acquire();
    try { repo.query(TENANT.get()); }
    finally { DB_LIMIT.release(); }
});
```

### 3.3 Rust Tokio & Stackless Coroutines

Rust removed its pre-1.0 stackful runtime (`libgreen`, RFC 230) to keep zero-cost C FFI, no GC, and embedded compatibility (e.g., `Embassy`). The compiler lowers every `async fn` into a **state-machine `enum`** sized to its largest live-variable variant across `.await` points (`async fn` in traits stable since Rust 1.75; async closures since Rust 1.85):

```rust
enum HandleFuture {
    Start    { sock: TcpStream },
    AwaitReq { sock: TcpStream, f: ReadFut },
    AwaitDb  { sock: TcpStream, f: DbFut },
    Done,
} // One allocation, compile-time size (~0.1-2 KiB)
```

```text
  poll #1 Start    -> read() not ready -> register Waker
                      with mio (epoll) -> return Pending
  [bytes arrive]   -> wake() -> push to worker LIFO slot
  poll #2 AwaitReq -> parse -> db()    -> return Pending
  [db replies]     -> wake() -> poll #3 -> write()
  [write drains]   -> wake() -> poll #4 -> Ready(Ok(()))
```

Every future implements `Future::poll(self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<Self::Output>`. `Pin` guarantees the struct never moves in memory because it can hold self-referential borrows across `.await`. Work-stealing migrates tasks between threads, so spawned futures must be `Send`—catching cross-core data races at compile time.

**Tokio's multi-threaded scheduler** mirrors Go's convergent design: one OS worker per core, a **256-slot** local queue, a **non-stealable 1-slot LIFO slot** for cache-hot wakeups, a global injection queue, and **steal-half** on idle. Without async preemption, Tokio enforces a **128-operation cooperative budget (`coop`)** per poll—after 128 Tokio resource polls, ready channels/sockets return `Pending` to force a yield. Route blocking sync I/O or CPU work to `tokio::task::spawn_blocking` (default cap 512). Dropping a future cancels it instantly—requiring *cancel safety* inside `tokio::select!`. For shared-nothing data planes that avoid cross-core migration entirely, **thread-per-core** runtimes (**Glommio**, **Monoio**, **Compio**) pin one executor per core directly on Linux `io_uring`.

### 3.4 Work-Stealing, Fork-Join & Chase-Lev Deque Internals

Model divide-and-conquer compute as a Directed Acyclic Graph (DAG) with **Work** `T₁` (total single-core cost) and **Span** `T∞` (longest dependency chain). By the Work and Span laws, `T_p ≥ max(T₁ ÷ p, T∞)`, and maximum useful parallelism is `T₁ ÷ T∞`.

**Blumofe–Leiserson bound (1999).** For fully strict fork-join DAGs (tasks join only descendants), randomized work-stealing achieves:

```text
  E[T_p]     <= T_1 / p + O(T_inf)
  E[steals]   = O(P * T_inf)       (independent of T_1!)
  Peak space: S_p <= P * S_1       (LIFO owner bound)
  Cache miss: M_p <= M_1 + 2*C*tau (tau = steal count)
```

Measured on 4 cores over **8,388,607 tasks**: the tree finished with just **11 steals** (1 per 762,600 tasks). On the skewed 4,096-tile workload, steals scaled linearly—`1, 3, 5, 8` for `P = 1..4`—achieving **3.88×** speedup with only 8 steals.

**Worked Span Example (Mergesort).** A sequential merge adds `Θ(n)` to the critical path (`T∞(n) = T∞(n/2) + Θ(n) = Θ(n)`), capping parallelism at `Θ(log n)` (measured **8.4** on 4.2M `long`s via a serial `(elapsed, span)` tree probe). Switching to a binary-search **parallel merge** cuts `T∞` to `Θ(log³ n)` and raises parallelism to `Θ(n ÷ log² n)`: measured **+3% work**, **−84% span** (`49.3 → 7.8 ms`), and parallelism **8.4 → 55.0**.

**Chase-Lev Lock-Free Work-Stealing Deque.** The owner pushes/pops LIFO at `bottom` (depth-first order keeps L1 warm via Acar–Blelloch–Blumofe and bounds live tasks to `P × depth`—measured **37** live tasks under LIFO vs **12,540** under FIFO!). Thieves steal FIFO at `top` (nearest root = biggest remaining subtree). When `bottom − top > 1`, the owner runs zero atomic Read-Modify-Writes (RMWs). The **1-element race** between owner `pop()` and thief `steal()` requires a `seq_cst` (`StoreLoad`) fence + Compare-And-Swap (CAS) on `top`:

```text
  push(t):                       steal():
    b = bottom (relaxed)           t = top (acquire)
    buf[b % cap] = t               fence(seq_cst)
    fence(release)                 b = bottom (acquire)
    bottom = b + 1                 if t >= b: return EMPTY
                                   x = buf[t % cap]
  pop():                           if !CAS(top, t, t+1):
    b = bottom - 1                   return ABORT
    bottom = b (relaxed)           return x
    fence(seq_cst)  <-- StoreLoad prevents missed race!
    t = top (relaxed)
    if t < b: return buf[b % cap]  // fast path: NO CAS!
    if t == b:                     // 1-element race:
      ok = CAS(top, t, t+1)        //   compete via CAS
      bottom = t + 1
      return ok ? buf[b % cap] : EMPTY
    bottom = t + 1; return EMPTY
```

Without `fence(seq_cst)` (`dmb ish` on ARMv8, `mfence`/`lock` on x86), the owner's `bottom` store could reorder past its `top` load, letting both threads pop the last item (proven for weak memory models by Lê et al., PPoPP 2013; see [05. Lock-Free Data Structures & Reclamation](05-lock-free-data-structures-and-reclamation.md)).

**Granularity, Inlining & `ForkJoinPool` Internals:**
- **Cutoff window:** With per-node cost `c` (`~21.8 ns` in Java `ForkJoinPool` (FJP)), per-element work `w`, cutoff `k`, budget `ε` (`0.05`), and slackness `σ` (`4–8` leaves/worker), overhead is `2c ÷ (k × w)`. Parallelizing pays only when serial runtime `n × w ≥ 2σPc ÷ ε` (**~30 µs** on 4 cores). The plateau spans 4 orders of magnitude (`k = 1K..16M`), or use Java's adaptive `getSurplusQueuedTaskCount() >= 3` plus a `MIN_GRAIN` floor. Java streams (`AbstractTask`) default to `LEAF_TARGET = 4 × parallelism`; `Arrays.parallelSort` refuses parallelism below `4,096` elements (`8,192` for objects).
- **Task inlining & child vs continuation stealing:** `left.fork(); right.compute(); left.join();` runs `right` inline; `join()` pops `left` directly 99.98% of the time, or **help-steals** from the thief's deque if stolen:

```java
protected Double compute() {
  if (hi - lo <= MIN_GRAIN
      || getSurplusQueuedTaskCount() >= 3)
    return leaf(lo, hi);           // adaptive base case
  int mid = (lo + hi) >>> 1;
  var left = new Task(lo, mid);
  left.fork();                     // push to MY deque
  double r = new Task(mid, hi).compute(); // inline call
  return r + left.join();          // pop, help, or wait
}
```

Java `ForkJoinPool` (`WorkQueue[]`: even slots = external submissions, odd slots = worker deques), Rust `Rayon` (`crossbeam-deque` + targeted wakeups), and `oneTBB` use **child stealing** (unlike `OpenCilk`'s compiler cactus-stack **continuation stealing**). Never write a flat `for` loop of `fork()` under child stealing: it explodes to **~200k** queued tasks and **~200k** steals vs **45** queued and **10** steals for recursive halving.
- **`ManagedBlocker`:** `commonPool` sizes to `availableProcessors() − 1` (the caller helps). Blocking inside FJP silently deadlocks unless compensation triggers:

| Blocking Call in FJP | Compensates? | Result on Full Pool |
| :--- | :--- | :--- |
| `CountDownLatch.await()` | No | **Permanent deadlock** |
| `FutureTask.get()` | No | **Permanent deadlock** |
| `CompletableFuture.join()` | Yes (auto) | Spawns spare worker |
| `ForkJoinPool.managedBlock` | Yes (explicit) | Spawns spare worker |

```java
// Wrap unavoidable FJP blocking in ManagedBlocker:
ForkJoinPool.ManagedBlocker mb =
    new ForkJoinPool.ManagedBlocker() {
  public boolean isReleasable() {
    return latch.getCount() == 0;
  }
  public boolean block() throws InterruptedException {
    latch.await(); return true;
  }
};
ForkJoinPool.managedBlock(mb);
```

---

## 4. In Production & Live Inspection

| Runtime | Stack & Preemption | Blocking / FFI | Best Fit |
| :--- | :--- | :--- | :--- |
| **Go (1.25–1.27)** | 2 KiB growable; `SIGURG` (10 ms) | P-handoff + `sysmon`; cgo switch | Microservices, Kubernetes, etcd |
| **Rust / Tokio** | Stackless `enum`; 128-op `coop` | `spawn_blocking` (512); free FFI | Proxies/data planes: Pingora, Discord |
| **Java VT (JDK 25+)** | Heap `StackChunk`; no preempt | JEP 491 unmounts sync; JNI pins | Spring Boot 3.2+/4, Helidon 4, Quarkus |
| **Erlang BEAM** | Tiny isolated heaps; reductions | Dirty schedulers for native NIFs | Telecom, WhatsApp, fault-tolerant state |

**Production anchors.** Cloudflare's Rust/Tokio **Pingora** proxy replaced Nginx with ~70% less CPU and ~67% less RAM across >1T req/day. Discord rewrote its Read States service from Go to Rust/Tokio to remove periodic 100+ ms GC tail spikes. On JVM, `spring.threads.virtual.enabled=true` rewires Tomcat/Jetty, `@Async`, and listeners to virtual threads. For parallel compute, `Rayon` (`rayon::join`) and query engines like DuckDB and Velox (morsel-driven parallelism) rely on the exact same work-stealing deque.

**Live Inspection Recipes:**

```bash
# 1. Go: runq depths & steal stats every 1s
GODEBUG=schedtrace=1000 ./server
# Go 1.27+: reachability-based goroutine leak profile
go tool pprof \
  http://localhost:6060/debug/pprof/goroutineleak

# 2. Java: dump virtual threads (jstack omits them!)
# Note: 200k VTs -> ~336 MiB JSON, ~12 s safepoint work
jcmd <pid> Thread.dump_to_file -format=json dump.json

# Aggregate top non-JDK app frames where VTs are parked:
jq -r '.threadDump.threadContainers[].threads[]?
  | .stack | map(select(startswith("java.base/")|not))
  | .[0] // "none"' dump.json | sort | uniq -c | sort -rn

# 3. Java Flight Recorder (JFR): catch pinning & rejects
jfr print \
  --events jdk.VirtualThreadPinned r.jfr | head -40
jfr print \
  --events jdk.VirtualThreadSubmitFailed r.jfr

# 4. Java FJP: spot blocked commonPool workers
jcmd <pid> Thread.print | grep -A4 'commonPool-worker'

# 5. Rust Tokio: live per-task poll times & stuck tasks
RUSTFLAGS="--cfg tokio_unstable" cargo run
# Then attach in another terminal: tokio-console
```

**Carrier-starvation canary** (alert if `queuedMs > 10`):

```java
long t0 = System.nanoTime();
Thread.ofVirtual().start(() -> {}).join();
long queuedMs = (System.nanoTime() - t0) / 1_000_000;
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

1. **Container CPU quota traps.** Under Kubernetes `limits.cpu: 500m`, the JVM's `availableProcessors()` returns **1**—a single carrier where one native pin causes a total outage (set `-Djdk.virtualThreadScheduler.parallelism` or request whole CPUs). Conversely, pre-1.25 Go ignored cgroups and oversubscribed threads; upgrade to Go 1.25+.
2. **Deleted admission control.** Swapping a 200-thread pool for virtual threads removes an accidental throttle: 50,000 requests will queue on a 20-connection HikariCP pool. Put explicit `Semaphore`s and deliberate connection timeouts back per downstream, and never hold `@Transactional` across network I/O.
3. **No preemption in Java & Rust.** A tight CPU loop stalls its carrier indefinitely in Java (measured 383 ms head-of-line stall behind a 404 ms loop) and bypasses Tokio's 128-op budget (which only ticks on Tokio resource polls). Offload heavy compute to a dedicated pool (`ForkJoinPool` / `Rayon` / `spawn_blocking`) or yield explicitly.
4. **`ForkJoinPool.commonPool` latency contagion.** `Stream.parallel()` and no-executor `CompletableFuture.*Async` share `commonPool`. Measured: one background parallel stream sleeping 50 ms pushed an unrelated CPU stream's p99 from **2.53 ms → 104.44 ms (41×)**. Pass explicit executors and run latency-sensitive parallel streams inside a private `ForkJoinPool`.
5. **When NOT to use green threads or work-stealing:**
   - **Pure CPU work on virtual threads:** measured **1.11× slower** than a core-sized fixed pool; sub-µs tasks are **2.3× slower** due to `1.1 µs` creation cost.
   - **Ultra-low-latency / High-Frequency Trading (HFT):** work-stealing migrates tasks across cores and wrecks cache residency; use pinned isolated cores with busy-spinning.
   - **Streaming backpressure:** virtual threads make blocking cheap but provide no demand protocol—keep Reactor/WebFlux for true backpressured streams.

```text
  5-LINE FORK-JOIN & VIRTUAL-THREAD TRIAGE
  1. Serial work < ~30 us?     -> Do not parallelize.
  2. getStealCount() ~= 0?     -> No split happened.
  3. getStealCount() ~= tasks? -> Flat fork; recurse!
  4. Speedup flat vs cores?    -> Span-bound (T_inf).
  5. Unrelated p99 spikes?     -> Pin or FJP block.
```

---

## 6. 60-Second Cheat Sheet

- **Little's Law ceiling:** Thread pools cap at `λ_max = N ÷ W`; M:N runtimes turn blocked threads into heap continuations (`~0.8 KiB` VT / `2 KiB` G / `0.1–2 KiB` Rust `enum`), lifting throughput by `(C + B) ÷ C` up to downstream limits.
- **Stackful vs Stackless:** Stackful (Go contiguous growable stacks, Java lazy-thaw `StackChunk`s) avoids function coloring at the cost of GC scanning and FFI boundaries; stackless (Rust `Future` state machines) yields exact sizing and free FFI at the cost of coloring, `Pin`, and cancel safety.
- **Go G-M-P:** Per-P 256-slot local queue + 1-slot `runnext`, 1-in-61 `globrunq` check, steal-half, `sysmon` + `SIGURG` 10 ms preemption, P-handoff on syscalls, container-aware `GOMAXPROCS` (Go 1.25+).
- **Java Loom (JDK 25+):** `Continuation` lazy thaw keeps park/resume `O(1)` in stack depth (`~0.7 µs`); JEP 491 (JDK 24+) solved `synchronized` pinning (only JNI/FFM still pins); **never pool VTs** (C1/C2 chunk bloat), use `Semaphore` and `ScopedValue` (JEP 506).
- **Rust Tokio:** `Poll::Pending` + `Waker` over `mio`, 256-slot local queue + non-stealable LIFO slot + 128-op `coop` budget + `spawn_blocking`; use Glommio/Monoio/Compio for `io_uring` thread-per-core.
- **Chase-Lev & Blumofe-Leiserson:** Owner LIFO at `bottom` (L1 locality, `S_p ≤ P·S_1`, zero RMWs when `>1` item, `seq_cst` fence + CAS on 1-element race); thief FIFO at `top` (largest subtree); `E[T_p] ≤ T₁/p + O(T∞)` and `E[steals] = O(P·T∞)`.
- **Fork-Join hygiene:** Split recursively (never flat `fork()` loops), inline one branch (`fork(); compute(); join()`), keep leaves `≥20 µs` or `getSurplusQueuedTaskCount() >= 3`, and never block `ForkJoinPool.commonPool` without `ManagedBlocker`.

---

← [07. Async/Await & Structured Concurrency](07-async-await-event-loops-and-structured-concurrency.md) · [Index](../README.md) · Next: [09. SIMD & Parallel Patterns →](../03-data-parallelism-and-testing/09-simd-data-parallelism-and-parallel-patterns.md)
