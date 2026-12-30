← [06. Actors, CSP & Message Passing](06-actors-csp-and-message-passing.md) · [Index](../README.md) · Next: [08. Green Threads, Virtual Threads & Work-Stealing →](08-green-threads-virtual-threads-and-work-stealing.md)

# 07. Async/Await, Event Loops & Structured Concurrency

> **Replacing 29 KiB OS threads with ~1.7 KiB user-space state machines multiplexed on an event loop buys 10–20× concurrency per gigabyte, but transfers preemption and task lifetime onto your code. Structured concurrency restores local reasoning by welding every child task's lifetime to a lexical scope.**

---

## 1. The Engineering Problem

A typical backend handler spends almost its entire life waiting: 18 ms on Postgres, 31 ms on HTTP, 9 ms on gRPC, and 0.2 ms actually computing — a **0.34% CPU duty cycle**. For the other 99.66%, an OS thread holds ~29.5 KiB of Resident Set Size (RSS) stack (plus 1–8 MiB of reserved virtual address space) just to remember a **continuation**: which line to resume at and three local pointers.

By Little's Law (`L = λ × W`), serving `λ = 50,000` req/s at `W = 58.2 ms` keeps `L = 2,910` concurrent requests in flight; at `500,000` req/s, OS threads exhaust RAM and kernel scheduler queues. Storing continuations in heap state machines (~1.7 KiB in Node/V8, ~3.2 KiB in Python `asyncio`) multiplexed onto a single thread solves memory density, but creates **two structural bills**:

- **Cooperative scheduling & function coloring:** Without kernel timer interrupts, one blocking call stalls *every* connection on the loop, and `async` virally splits sync and async code into incompatible worlds.
- **Unbounded task lifetimes (`go`, `submit`, `create_task`):** As Nathaniel J. Smith argued (extending Dijkstra's 1968 `goto` critique), fire-and-forget spawning breaks the single-entry, single-exit black-box rule. One root defect manifests four ways: **leaked orphans** (a failed 120 ms request whose abandoned sibling still commits a side effect at 2,021 ms), **silently swallowed exceptions** (`ExecutorService.submit`, unjoined `CompletableFuture`), **non-recursive cancellation**, and **loss of local reasoning**.

---

## 2. The Mental Model in One Picture

An event loop trades kernel preemption for a user-space readiness loop, while structured concurrency replaces arbitrary task graphs with a strict lexical lifetime tree:

```text
PART A: SINGLE-THREADED EVENT LOOP
==================================
  +----------------------------------------------------+
  |  [Task / Microtask Queue] --drain 1 by 1--> Run    |
  |             ^                             callback |
  |       push ready                           to next |
  |             |                              `await` |
  |  [Reactor: epoll / kqueue] <----register------+    |
  |  (or Proactor: io_uring / IOCP)                    |
  +----------------------------------------------------+
  Invariant: while a callback runs, NOTHING else runs.

PART B: UNSTRUCTURED SPAWN vs STRUCTURED SCOPE
==============================================
  UNSTRUCTURED (goto)         STRUCTURED (nursery)
    caller                      caller
      |-- submit(A) --> A...      |
      |-- submit(B) --> B...      v
      v                       +---scope---------------+
    returns                   |  |-- fork(A) ---+     |
    (A still writes 2s        |  |-- fork(B) ---+     |
     after caller died!)      |  v  join + close      |
                              +-----------------------+
    1 entry, 2 exits              |  (all children dead)
    lifetime = graph              v  returns (1 exit)
```

---

## 3. How It Actually Works

### 3.1 Event Loops, Reactor vs Proactor & Starvation

Strip runtime branding away and every event loop runs three steps: drain ready tasks until empty, sleep once in the OS multiplexor until descriptors or timers become ready, and push newly ready callbacks onto the queue. Kernel mechanics for Linux `epoll` and `io_uring` live in [OS Fundamentals Ch 12–13](../../os-fundamentals/03-storage-and-networking/12-sockets-epoll-tcp-tuning-and-c10m.md); in user space, the split is **Reactor** (readiness) vs **Proactor** (completion, such as Windows I/O Completion Ports (IOCP) and `io_uring`):

| Dimension | Reactor (Readiness) | Proactor (Completion) |
|---|---|---|
| Kernel signal | "fd 7 is readable" | "fd 7 read 4 KiB here" |
| Buffer lifetime | Alloc on demand | Pinned before submit |
| OS APIs | `epoll`, `kqueue` | `io_uring`, Win IOCP |
| Examples | Node, Netty, Redis | `tokio-uring`, .NET |

Proactor buffers must remain immovable from submission to completion. That single constraint splits Rust's async I/O ecosystem: `epoll`-based `AsyncRead` borrows `&mut [u8]`, whereas `io_uring` requires owned buffers. In Node, `libuv` enabled `io_uring` for file I/O in 1.45, reverted it to the thread pool by default in 1.49 after production regressions, and now requires opting in via `UV_LOOP_USE_IO_URING_SQPOLL`.

**Loop phases & microtask starvation:** Between *every* callback in Node/libuv's cycle, the runtime drains `process.nextTick`, then the entire Promise microtask queue:

```text
  Node / libuv loop turn (priority order)
  +---------------------------------------------------+
  | 1. timers   : setTimeout / setInterval due now    |
  | 2. pending  : deferred OS callbacks               |
  | 3. poll     : epoll_wait  <-- the ONLY sleep      |
  | 4. check    : setImmediate                        |
  | 5. close    : 'close' handlers                    |
  +---------------------------------------------------+
       Between EVERY callback, drain completely:
         (a) process.nextTick queue  (highest)
         (b) Promise microtask queue
       A self-refilling queue here starves poll I/O!
```

A self-refilling chain of 2M–3M microtasks or `nextTick` callbacks starves I/O for **115–368 ms** without a single blocking syscall. Meanwhile, `setTimeout(fn, 0)` clamps to 1 ms (**1.15 ms** round trip) vs `setImmediate` at **1.55 µs** (700× faster). Netty's `NioEventLoop` mitigates task-queue starvation with `ioRatio` (default 50), bounding queued task time relative to I/O processing.

**Cooperative starvation math:** Because one thread serves all handlers, the utilization law predicts throughput collapse to within 1.2%:

```text
  rho   = lambda * (t_loop + f * t_block)
  l_max = 1 / (t_loop + f * t_block)

  Baseline: t_loop = 0.1225 ms (8,160 req/s, p50 6.0 ms)
  1% slow path (f = 0.01) holding CPU t_block = 50 ms:
    l_max = 1 / (0.1225 + 0.01 * 50) ms = 1,606 req/s
    Measured: 1,587 req/s, p50 40.4 ms (-80% capacity!)
```

Chunking the 50 ms block into ten 5 ms yields cuts p50 (40.4 → 28.0 ms) but worsens p99.9 (65 → **189 ms**) via scheduling jitter; only offloading CPU to three worker threads restores **5,330 req/s** at p50 8.3 ms. Worse, blocking sections cannot overlap on one thread — they form a **convoy** where `worst_lag ≈ N × T`. Twenty handlers each blocking 50 ms produce **996 ms** p99 lag while p50 stays a deceptive **0.30 ms**.

| Common Blocker | Typical Stall | Production Fix |
|---|---|---|
| Large `JSON.parse` | 10–200 ms | Streaming parser, size cap |
| `bcrypt` / `pbkdf2Sync` | 50–500 ms | Async pool / worker thread |
| Catastrophic regex | Unbounded | Linear engine (RE2) |
| `dns.lookup` / `fs` | 1 ms–5 s | `dns.resolve`, size pool |

Watch that last row: Node's `dns.lookup` (`getaddrinfo`), `fs`, `crypto`, and `zlib` share a default **4-thread** libuv pool (`UV_THREADPOOL_SIZE`); four slow DNS lookups stall every file read while loop lag looks clean.

### 3.2 Compiler State Machines, Coloring & Backpressure

Callbacks failed structurally: no return values, no `try/finally`, no runtime call-once check, and vanished call stacks. **Promises/Futures** restored composition via a settle-once state machine (`PENDING → FULFILLED | REJECTED`) that always schedules subscribers asynchronously (preventing "release Zalgo" sync/async races). **`async`/`await`** is compiler desugaring onto that exact graph:

```text
  Source Function             Compiler State Machine
  -----------------------     -------------------------
  async fn handle(id):        struct Frame {
    u = await getUser(id)       state: 0 | 1 | 2,
    p = await quote(u)          id, u, p  // live only
    return u.name+p.total     }
                              step(frame, val):
  `await` = split point         switch (frame.state)...
  Resume  = indirect call       (no OS stack switch)
```

Runtimes realize this three-part object (resume index, live locals, completion handle) differently:

- **JavaScript (V8):** Heap generator frame, starts eagerly up to first `await` (~83 ns/await, ~133 ns per `.then` hop).
- **Python (`asyncio`):** `cr_frame` heap object + `f_lasti` bytecode offset; `await` compiles to `SEND`/`RESUME` (formerly `YIELD_FROM`). Creating a `Task` costs ~5.5 µs (~57 plain calls), making `uvloop` standard in production.
- **C# (.NET):** Stack `struct` implementing `IAsyncStateMachine`, boxed to the heap *only* on the first real suspension (`ValueTask<T>` extends this to return values). .NET 11's **Runtime Async** moves suspension into the runtime, shrinking a 3-deep trace from 13 frames to 5.
- **Rust (`Future::poll` + `Pin<P>`):** Zero-cost and inert until polled. The compiler packs all split points into one flat `enum` (`size_of` = largest variant, zero heap allocation unless boxed):

```rust
enum HandleFut {
    Start { id: u64 },
    WaitUser { id: u64, f: GetUserFut },
    WaitQuote { u: User, f: QuoteFut },
    Done,
}
// poll(&mut Pin<Self>, cx: &mut Context) -> Poll<T>
// Pending => register cx.waker(); Pin forbids moving
// self-referential buffers after the first poll.
```

**Memory & resume cost:** `cost_async = A_frame + (S × R)` vs `cost_thread = A_stack + (S × C)`, where `S` is suspensions per request and `R`/`C` are resume vs kernel switch costs. Measured across 200,000 parked 3-frame operations (10,000 for platform threads):

| Runtime | Resident / Op | Resume Cost | Footprint Model |
|---|---|---|---|
| Node 22 `async fn` | **1,718 B** | **83 ns** | Heap generator |
| Python 3.10 `asyncio` | **3,246 B** | **1,218 ns** | `Task` + `cr_frame` |
| JDK 21 virtual thread | **1,143 B** | **344 ns** | Shallow continuation |
| JDK 21 platform thread | **29,496 B** | 1–3 µs | Kernel + user stack |

For 3–8 awaits, memory dominates: async wins 10–20× on *density per GiB*, not raw CPU speed — and virtual threads match async's memory class for shallow stacks.

**Function coloring & backpressure:** Sync functions cannot `await` async ones without blocking — and calling `.get()`, `.Result`, or `block_on()` from inside an event loop or bounded pool causes a **sync-over-async deadlock** because the blocked thread is the only thread able to complete the inner future. Thus `async` virally colors callers all the way to `main`, splitting libraries (`requests`/`aiohttp`, `std::sync::Mutex`/`tokio::sync::Mutex`). Valid bridges are offloading sync work (`spawn_blocking`, `worker_threads`, Reactor `boundedElastic`) or adopting color-free virtual threads. Note one thing `await` never gives you: **stream backpressure**. `await` paces one value at a time; Reactive Streams (`Subscription.request(n)`) implement a credit protocol letting slow consumers bound fast producers — a need that survives virtual threads intact.

### 3.3 Layouts, Cancellation Safety & Deadlines

Multi-core async runtimes choose between two layouts: **shard-per-core** (nginx, Redis `ae` + TLS-capable `io-threads` in Redis 8, Netty `EventLoopGroup`, Node `cluster`) pins each connection to one loop for zero locking and `!Send` locals, at the cost of hot-core skew. **Work-stealing** (Tokio multi-thread, .NET ThreadPool) balances skew across workers: Tokio uses a 256-slot local First-In, First-Out (FIFO) queue, a single unstealable Last-In, First-Out (LIFO) slot (throttled after 3 consecutive uses), half-queue stealing, an `event_interval = 61` reactor check to prevent I/O starvation, and a 512-thread blocking pool (`tokio::fs` runs there). Work-stealing imposes the **`Send` tax**: anything held across an `await` may resume on another thread, breaking `std::sync::MutexGuard`, `ThreadLocal`, and Mapped Diagnostic Context (MDC). Ecosystems replace thread-locals with async-propagated context (`AsyncLocalStorage`, `contextvars`, `AsyncLocal<T>`, Java `ScopedValue`).

**Two cancellation models, two hazards:**

- **Drop-based (Rust):** Cancelling stops polling so `Drop` runs (no async `Drop`). **Cancellation safety hazard:** `tokio::select!` drops losing futures immediately:

```rust
tokio::select! {
    // UNSAFE: dropping read() mid-flight loses bytes!
    n = reader.read(&mut buf) => { /* ... */ }
    // SAFE: mpsc::Receiver::recv preserves messages
    Some(msg) = rx.recv() => { /* ... */ }
}
```

- **Cooperative signal (Python, Java, Kotlin, C#, JS):** Cancellation injects an exception (`CancelledError`, `InterruptedException`, `CancellationException`) or sets a flag (`CancellationToken`, `AbortSignal`) observed *only* at suspension or check points: `T_teardown = T_deliver + max(Δ_check)`. A 100 ms timeout around a 1 s CPU loop exits at **1,000 ms**; conversely, cancelling a 4-deep, 781-node tree of 625 parked virtual threads finishes in **39 ms**.

Because a timeout throws between `await`s (leaving Phase 1 committed and Phase 2 skipped), side-effecting async code requires idempotency or `finally` compensation — shielded when cleanup itself performs I/O (`trio.CancelScope(shield=True)`, Kotlin `withContext(NonCancellable)`, or Java save/clear/restore `Thread.interrupted()`). Always propagate **absolute deadlines** (like gRPC's `grpc-timeout`), never relative per-hop durations:

```text
  edge deadline = now + 500 ms
    |-- hop 1 budget = min(def_1, deadline - now) = 500 ms
    |   (hop 1 finishes in 380 ms)
    |-- hop 2 budget = min(def_2, deadline - now) = 120 ms
        (hop 2 needs 200 ms -> fail fast, no retry -> 504)
  Rule: deadline_eff = min(enclosing scope deadlines)
```

### 3.4 Structured Concurrency: Nurseries & Laminar Lifetimes

Structured concurrency enforces a **laminar family** of real-time task intervals `live(t) = [start(t), end(t))`:

```text
  For all tasks a, b:
    live(a) ∩ live(b) = ∅
    OR live(a) ⊆ live(b)  OR  live(b) ⊆ live(a)

  Scope S with children c_1..c_n:
    enter(S) ≤ start(c_i)  AND  end(c_i) ≤ exit(S)
  ==> Black-Box Theorem: effects(f) ⊆ [call(f), return(f))
```

Partial overlap (starting inside `f` and finishing after `f` returns) becomes unrepresentable. Four guarantees follow: **G1 Containment** (no child outlives the block), **G2 Propagation** (errors reach the parent), **G3 Recursive Cancellation** (cancelling parent cancels the whole subtree), and **G4 Locality** (verifiable at the block without reading callees).

**Bounded math & zero-cost overhead:** Structured concurrency turns an unbounded Little's Law leak queue (`L_leak = λ_fail × W_orphan`) into a source-readable fan-out product (`L_max = Π f_d`, e.g., depth 4 × fan-out 5 = 625 exact leaves). Across 20,000 requests with a 2% early failure rate and a 200 ms sibling, unstructured executors burned **76.4 thread-seconds** of invisible orphan compute vs **0** for `StructuredTaskScope`, with identical wall time and **1.08 µs** p50 scope overhead.

**Mechanism, happens-before & use-after-close:** A scope separates `open()` (pushes onto the owner's scope stack), `fork(t)` (parent→child happens-before edge), `join()` (policy + child→parent happens-before edge, so post-`join` reads need no `volatile` or locks), and `close()` (cancels stragglers and performs an **uncancellable wait** until all children exit). Declaring a resource and scope in reverse-closing `try-with-resources` makes use-after-close unspellable:

```text
  UNSTRUCTURED (bug)          STRUCTURED (safe by rule)
  t=0   open conn, fork C     t=0   open conn, open scope
  t=10  close conn  <-- BUG   t=10  owner reaches close()
  t=100 C queries closed      t=100 C ends -> scope closes
        conn -> crash!        t=100 conn closes (safe!)
```

**Completion policies & error aggregation:**

| Policy | `join()` Unblocks | Cancels Rest? | Java `Joiner` Factory |
|---|---|---|---|
| **All-or-throw** | All ok or 1st fail | Yes (on fail) | `allSuccessfulOrThrow()` |
| **All-settle** | All finish | No | `awaitAll()` |
| **Any-success** | 1st ok or all fail | Yes (on ok) | `anySuccessfulOrThrow()` |
| **Until-pred** | Predicate true | Yes | `allUntil(Predicate)` |

When multiple children fail simultaneously, Java's built-in fail-fast policy reports the first observed error and drops siblings (collect them via `addSuppressed` in a custom `Joiner` if all causes matter), whereas Python's `TaskGroup` and Trio aggregate concurrent failures into an `ExceptionGroup` handled via `except*` (Python Enhancement Proposal (PEP) 654; Trio strict mode always wraps and re-checks cancellation at checkpoint exit). Crucially, scope failures preserve *both* caller frames and child failure frames in one stack trace, fixing `CompletableFuture.join()`'s shredded traces.

### 3.5 Production Structured Concurrency APIs

| Ecosystem | Primary Primitive | Enforcement | Error Model |
|---|---|---|---|
| **Java** | `StructuredTaskScope` | Runtime + try-close | `ExecutionException` |
| **Kotlin** | `coroutineScope` | Type system | First fail / supervisor |
| **Python** | `TaskGroup` / Trio | Opt-in / library | `ExceptionGroup` |
| **Swift** | `withTaskGroup` | Compiler escape | First throw |
| **Go** | `errgroup` + `Context` | Library opt-in | First error |
| **Rust** | `thread::scope`/`JoinSet` | Lifetime / drop | Per-task `Result` |
| **C++26** | `std::execution` | Sender graph | Channel / `async_scope` |

- **Java (`StructuredTaskScope` + `ScopedValue`):** Evolved across JDK Enhancement Proposals (JEPs) from JDK 21's subclassed `ShutdownOnFailure` to **JEP 505** (JDK 25, 5th Preview: static `open()` + composable `Joiner`), **JEP 525** (JDK 26, 6th Preview: `onTimeout()`, `allSuccessfulOrThrow()` returning `List<T>`, `anySuccessfulOrThrow()`), **JEP 533** (JDK 27, 7th Preview: 3rd type parameter `R_X` for custom checked exceptions and standard `ExecutionException`), and **JEP 543** targeting finalization in JDK 28. Paired with finalized **`ScopedValue`** (JEP 506, JDK 25), immutable request context inherits across 50,000 virtual-thread children (~53 MiB, 389 ms) at zero per-child copy cost — and splitting critical vs optional work into nested scopes makes degradation explicit:

```java
// JEP 505/525/533 + ScopedValue (JEP 506): checkout page
Page checkout(long id) throws Exception {
  try (var crit = StructuredTaskScope.open(
      Joiner.<Object>allSuccessfulOrThrow(),
      c -> c.withTimeout(Duration.ofMillis(400)))) {
    var u = crit.fork(() -> findUser(TENANT.get(), id));
    var c = crit.fork(() -> fetchCart(TENANT.get(), id));
    List<Item> recs = List.of();
    try (var opt = StructuredTaskScope.open(
        Joiner.<List<Item>>allSuccessfulOrThrow(),
        cf -> cf.withTimeout(Duration.ofMillis(150)))) {
      var r = opt.fork(() -> recommend(id));
      opt.join();
      recs = r.get();
    } catch (Exception ignored) {
      metrics.counter("recs.degraded").increment();
    }
    crit.join();
    return new Page(u.get(), c.get(), recs);
  }
}
```

- **Kotlin Coroutines:** Structured by default since 1.0: `launch`/`async` are extension functions on `CoroutineScope`, binding every coroutine into a `Job` tree. Use `coroutineScope` for fail-fast fan-out, `supervisorScope` for isolated siblings, and `withContext(NonCancellable)` for critical cleanup (`kotlinx.coroutines` 1.11 deprecated passing raw `Job` to builders to block accidental tree detachment).
- **Python:** Trio nurseries (`open_nursery`, first-class `CancelScope`, strict `ExceptionGroup`) inspired stdlib `asyncio.TaskGroup` + `asyncio.timeout` (3.11+). Python 3.14 added per-thread task lists so free-threaded `asyncio` loops scale linearly across cores.
- **Go:** `context.Context` propagates deadlines and cancel signals cleanly, but *never waits*. `errgroup.WithContext` adds structured join and first-error cancel as an opt-in library; because Go lacks lexical child containment, goroutine leaks remain expressible (Go 1.25+ mitigates via `testing/synctest` bubble leak detection).
- **Rust:** `std::thread::scope` safely borrows stack data across sync threads. In async Rust, Tokio's `JoinSet` + `CancellationToken` provide structured management (dropping `JoinSet` aborts tasks), while fully general borrowed async scopes remain unsound because `std::mem::forget` can skip a scope future's `Drop`, leaving background tasks with dangling stack references.
- **C++26 (`std::execution`, P2300):** Models async graphs via zero-allocation **Senders**, **Receivers**, and **Schedulers**, with structured `async_scope` bounding dynamic task lifetimes.

---

## 4. In Production & Live Inspection

Production systems pair these primitives deliberately: **nginx** (`worker_processes auto`), **Redis** (`ae` loop + `io-threads`), **Netty/WebFlux** (`EventLoopGroup` = `2 × cores`, blocking offloaded to `DefaultEventExecutorGroup`), and **Cloudflare Workers** (isolates sharing one loop, billing CPU time because blocking hurts neighbors). On Android, Kotlin's `viewModelScope` eliminated post-destroy UI callback crashes across millions of apps.

**Live inspection recipes** — measure loop lag and scope trees before guessing:

```js
// Node: alert on p99/max loop lag & ELU, never CPU%
const { monitorEventLoopDelay, performance } =
  require('perf_hooks');
const h = monitorEventLoopDelay({ resolution: 1 });
h.enable();
setInterval(() => {
  const elu = performance.eventLoopUtilization();
  console.log({ p99: h.percentile(99)/1e6,
    max: h.max/1e6, elu: elu.utilization });
  h.reset();
}, 5000).unref();
```

```bash
# Node: find CPU blocker or test libuv pool saturation
node --cpu-prof --cpu-prof-interval 100 app.js
UV_THREADPOOL_SIZE=32 node app.js

# Python 3.14+: live async task tree & stack sampler
python -m asyncio pstree <pid>
py-spy top --pid <pid>

# Rust: per-task poll times (spots blocking futures)
tokio-console

# JVM: JSON thread dump grouped by StructuredTaskScope
jcmd <pid> Thread.dump_to_file -format=json /tmp/d.json
# Containers with owner == null are leaked scopes!
jq '.threadDump.threadContainers[]
    | select(.owner == null) | .container' /tmp/d.json
```

For JVM cancellation stalls, record with JDK Flight Recorder (JFR) (`jdk.VirtualThreadPinned`, `jdk.ThreadPark`): any subtask hot in CPU samples and absent from `ThreadPark` is missing a `Thread.interrupted()` poll. In CI, fail builds loudly on `unhandledRejection` (Node) or `loop.set_exception_handler` (Python), and test endpoints under hostile timeouts just below median latency to expose missing `finally` compensations.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Alerting on CPU% or p50 lag hides outages:** A 1% 50 ms block cuts Node throughput by 80% while multi-core CPU looks low; a 20-handler convoy drives p99 lag to 1 s while p50 stays 0.30 ms. Alert on loop lag p99/max (>100 ms warning, >500 ms incident) and Event Loop Utilization (ELU).
- **`CompletableFuture` cancellation & error traps:** `CompletableFuture.cancel(true)` and `orTimeout()` only complete the *future* exceptionally — they do **not** interrupt the running task. Calling `ExecutorService.submit()` or `supplyAsync()` without joining silently drops exceptions into GC.
- **CPython weak-ref task vanishing:** `asyncio.create_task()` is held only weakly by the event loop; dropping the returned handle lets GC kill the task mid-flight. Use `TaskGroup` or retain handles in a strong `set` with a done-callback.
- **Java scope enforcement gaps & preview churn:** `StructuredTaskScope` throws `WrongThreadException` on cross-thread forks and `StructureViolationException` on misnested closes, but does **not** detect a scope you forget to `close()`. Enforce `try-with-resources` via static analysis (`@MustBeClosed`), and wrap preview APIs behind an internal `Fanout` seam until JDK 28 finalization.
- **Swallowing cancellation breaks bounded teardown:** Catching `InterruptedException` without re-interrupting (`Thread.currentThread().interrupt()`), or catching `BaseException` in Python, turns a bounded timeout into an infinite hang.
- **When NOT to reach for async/await or request scopes:**
  - *JVM/Go CRUD services (<10k req/s):* Virtual threads (1.14 KiB shallow stack, 344 ns start/exit, zero `synchronized` pinning on JDK 24+ via JEP 491) give single-color blocking code with real stack traces. Keep Reactor/WebFlux only when you genuinely need `request(n)` stream backpressure.
  - *Intentionally decoupled background work:* Metrics flushers or post-response Kafka publishes do not belong in a request scope — nor as orphans. Route them through a **bounded (or durable) queue** consumed by an **application-scoped nursery** tied to `main`.

**4-question stall triage:** (1) Which scope owns this task? (2) Does it carry an absolute deadline? (3) What is the child's `Δ_check` polling interval? (4) Is a shielded `finally` block doing slow I/O?

---

## 6. 60-Second Cheat Sheet

- **Memory density, not CPU speed:** Async state machines cost ~1.7 KiB vs ~29.5 KiB for OS threads (`cost = A_frame + S × R`); ideal for proxies/gateways holding 10⁵–10⁶ idle connections.
- **Starvation law:** `λ_max = 1 / (t_loop + f × t_block)` and convoy lag `≈ N × T` — one 50 ms block on 1% of traffic destroys 80% of single-loop capacity; offload CPU/blocking I/O, never chunk it.
- **`async` is a compiler split:** Live locals move to a state-machine frame (`switch` on resume index); Rust packs variants into one pinned `enum` (`Future::poll` + `Waker`), while `tokio::select!` can drop non-cancellation-safe futures mid-read.
- **Laminar lifetime invariant:** `live(child) ⊆ live(parent)` restores the Black-Box Theorem (`effects(f) ⊆ [call(f), return(f))`), turning `L_leak = λ_fail × W_orphan` into readable `L_max = Π f_d` for ~1.1 µs/scope.
- **`join()` vs `close()`:** `join()` enforces the completion policy (`all-or-throw`, `any-success`, `all-settle`, `until-predicate`); `close()` performs an uncancellable wait so zero orphans survive.
- **Cooperative cancellation + deadlines:** `T_teardown = T_deliver + max(Δ_check)`; never swallow cancel exceptions, shield critical cleanup, and compose absolute instants by `min`.
- **Late-2026 standard:** Java `StructuredTaskScope` (JEP 505/525/533 → JEP 543 finalization) + `ScopedValue`, Kotlin `coroutineScope`/`supervisorScope`, Python `TaskGroup` + `ExceptionGroup`, Rust `JoinSet`, Go `errgroup` + `synctest`, C++26 `std::execution`.

← [06. Actors, CSP & Message Passing](06-actors-csp-and-message-passing.md) · [Index](../README.md) · Next: [08. Green Threads, Virtual Threads & Work-Stealing →](08-green-threads-virtual-threads-and-work-stealing.md)
