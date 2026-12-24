# Design a Concurrent Dependency-Graph Job Scheduler (Thread Pools & Topological Execution)

> **Target Context:** Concurrency & Low-Level Design (Rubrik, Adobe, Salesforce, Goldman Sachs)

---

## 1. Problem Overview & Core Concurrency Tensions

A Concurrent Dependency-Graph Job Scheduler accepts Directed Acyclic Graphs (DAGs) of executable tasks—such as Rubrik backup/snapshot pipelines, Goldman Sachs end-of-day risk recalculations, Adobe Creative Cloud media render graphs, or Salesforce metadata deployment plans—and executes them across a bounded pool of worker threads with **maximum safe parallelism**. Every job runs if and only if all of its upstream dependencies have succeeded, while independent branches execute concurrently without artificial barriers.

Building a toy sequential topological sort takes 20 lines of code. Building a **production-grade concurrent DAG executor** inside a single JVM/process is hard because of three fundamental concurrency tensions:

1. **Maximum Fan-Out Parallelism vs. Lock Contention & Race Conditions:** Every time a job finishes, its worker thread must unlock downstream dependents. Using a global mutex around the graph serializes fan-out bursts and creates lock convoys; going lock-free without strict atomic state invariants risks **double-dispatching** a diamond-dependency child (`D` launched twice when `B` and `C` finish simultaneously) or **lost wakeups** (hanging the graph forever).
2. **Thread Pool Utilization vs. Thread-Starvation Deadlocks:** A naive scheduler submits parent tasks that call `childFuture.get()` inside the same bounded thread pool. Under moderate nesting, all worker threads block waiting for queued jobs that can never be scheduled—causing an instant, unrecoverable **thread-starvation deadlock**.
3. **Failure Cascades & Dynamic Cancellation vs. Clean Termination:** In the real world, jobs throw `OutOfMemoryError`, time out, require exponential-backoff retries, or get cancelled mid-flight. Coordinating `FAIL_FAST`, `SKIP_DEPENDENTS`, and `RETRY_WITH_BACKOFF` across concurrent threads—without leaking retry timers, double-counting terminal nodes, or hanging callers awaiting completion—requires a strict finite-state machine enforced via Compare-And-Swap (CAS).

---

## 2. Requirements & Concurrency Invariants

### Functional Requirements
1. **DAG Submission & Upfront Validation:** Submit a named graph of jobs and directed edges (`u -> v` meaning `v` depends on `u`). Reject cycles, unknown job references, and duplicate job IDs synchronously at submission time.
2. **Parallel Topological Execution:** Execute all root jobs (`inDegree == 0`) immediately in parallel, and dispatch each downstream job the instant its last upstream dependency completes—respecting job priorities (or critical-path weighting).
3. **Configurable Failure Policies:** Support per-graph or per-job failure handling:
   - `FAIL_FAST`: Abort the entire graph on first unrecoverable failure; cancel running jobs and skip unstarted ones.
   - `SKIP_DEPENDENTS`: Mark only transitive downstream dependents of the failed job as `SKIPPED`; allow unrelated branches to finish.
   - `RETRY_WITH_BACKOFF`: Retry transient failures up to `maxAttempts` using non-blocking exponential backoff + jitter before triggering the fallback policy.
4. **Dynamic Cancellation & Observability:** Allow callers to cancel an individual job (cascading to its dependents) or an entire graph at any time, inspect live job states, and subscribe to lifecycle events (`onStart`, `onSuccess`, `onRetry`, `onFailure`, `onSkip`, `onCancel`).
5. **Graceful & Forced Shutdown:** Support `shutdown()` (reject new graphs, drain in-flight graphs cleanly) and `shutdownNow()` (interrupt running workers, cancel pending retry timers, fail awaiting handles immediately).

### Concurrency & Reliability Invariants (SLOs)
| Invariant | Guarantee |
| :--- | :--- |
| **Causal Ordering (Safety)** | Job `v` NEVER enters `RUNNING` until every upstream `u` (`u -> v`) is in `SUCCEEDED` (*happens-before* memory visibility guaranteed). |
| **At-Most-Once Dispatch (Uniqueness)** | Absent configured retries, every job executes **at most once**—even under diamond fan-in races. |
| **Exactly-Once Termination (Liveness)** | Every node transitions into a terminal state (`SUCCEEDED`, `FAILED`, `SKIPPED`, `CANCELLED`) **exactly once**, guaranteeing `ExecutionHandle.await()` never hangs. |
| **Deadlock Freedom** | Worker threads NEVER block awaiting another job in the same pool; all dependency resolution is non-blocking continuation-driven. |
| **Bounded Resource Footprint** | Fixed worker thread cap, bounded admission backpressure (`Semaphore`), and non-blocking retry timers (zero `Thread.sleep()` on worker threads). |

### Out of Scope
- Distributed multi-node scheduling across machines (consensus/Raft, etcd leases, persistent WAL recovery—that belongs to Temporal/Airflow HLD).
- OS-level cgroup/container sandboxing for untrusted arbitrary binaries (jobs run as trusted in-process `Callable`/`Job` tasks).
- Cron/calendar recurrence expressions (this engine executes submitted DAG instances on demand).

---

## 3. Core Entities & Class Diagram

To keep mutation localized and eliminate shared mutable graph corruption, we separate the **immutable validated DAG definition** (`JobGraph`) from its **per-run concurrent execution state** (`GraphExecution` and `JobNode`). That way, the same DAG blueprint can even be executed multiple times concurrently without cross-run interference.

```text
+----------------------------------------------------------------------------+
|                        CORE LLD CLASS ARCHITECTURE                         |
+----------------------------------------------------------------------------+
|                                                                            |
|  +---------------------------+        submits         +-----------------+  |
|  |     DagJobScheduler       |----------------------->|   JobGraph      |  |
|  +---------------------------+  validates (3-color)   |  (Immutable)    |  |
|  | - workerPool: ThreadPool  |                        +-----------------+  |
|  | - retryPool: ScheduledSvc |                        | - nodes: Map    |  |
|  | - admission: Semaphore    |                        | - edges: Map    |  |
|  | - accepting: AtomicBool   |                        | - policy: Enum  |  |
|  +-------------+-------------+                        +--------+--------+  |
|                | creates per run                               | builds    |
|                v                                               v           |
|  +---------------------------+    owns 1..N    +------------------------+  |
|  |      GraphExecution       |<>-------------->|        JobNode         |  |
|  +---------------------------+                 +------------------------+  |
|  | - nodes: Map<Id, JobNode> |                 | - id: String           |  |
|  | - remaining: AtomicInt    |                 | - job: Job (Strategy)  |  |
|  | - aborted: AtomicBool     |                 | - priority: int        |  |
|  | - done: CompletableFuture |                 | - inDegree: AtomicInt  |  |
|  | - listeners: CopyOnWrite  |                 | - state: AtomicRef     |  |
|  +-------------+-------------+                 | - dependents: List     |  |
|                | exposes                       | - activeFuture: Ref    |  |
|                v                               +-----------+------------+  |
|  +---------------------------+                             | invokes       |
|  |  ExecutionHandle (Proxy)  |                             v               |
|  +---------------------------+                 +------------------------+  |
|  | + await(): ExecutionReport|                 |   <<interface>> Job    |  |
|  | + cancelGraph(): void     |                 +------------------------+  |
|  | + cancelJob(id): boolean  |                 | + execute(JobContext)  |  |
|  | + getState(id): JobState  |                 +------------------------+  |
|  +---------------------------+                                             |
+----------------------------------------------------------------------------+
```

### Entity Ownership Boundaries
- **`DagJobScheduler`**: Owns the shared `ThreadPoolExecutor` (priority-aware workers), `ScheduledExecutorService` (non-blocking backoff timers), global `Semaphore` (admission backpressure), and active `GraphExecution` registry for shutdown coordination.
- **`JobGraph` (Immutable Blueprint)**: Built via a fluent `Builder` that deduplicates edges (`Set<String>`), validates missing references, and executes **iterative 3-color DFS** before returning. Once built, it is completely thread-safe by immutability.
- **`GraphExecution`**: Represents one live run of a `JobGraph`. Owns the `JobNode` runtime wrappers, `remainingJobs` countdown (`AtomicInteger`), global `aborted` flag, and the terminal `CompletableFuture<ExecutionReport>`.
- **`JobNode`**: Holds the per-node synchronization primitives—specifically `inDegree` (`AtomicInteger`), `state` (`AtomicReference<JobState>`), `attemptCount`, and references to any active `Future<?>` or pending `ScheduledFuture<?>` for interruption on cancellation.
- **`JobContext`**: Passed into `Job.execute(ctx)` so user code can check `ctx.isCancelled()` cooperatively and read upstream outputs from a thread-safe `ConcurrentHashMap<String, Object>` shared within the execution.

---

## 4. Key Interfaces & Design Patterns Applied

### Core API Contracts

```java
@FunctionalInterface
public interface Job {
    Object execute(JobContext ctx) throws Exception;
}

public interface RetryPolicy {
    boolean shouldRetry(int attempt, Throwable cause);
    Duration nextDelay(int attempt); // Exponential backoff + full jitter
}

public interface JobListener {
    default void onStateChange(String jobId, JobState from, JobState to, Throwable err) {}
}

public interface ExecutionHandle {
    CompletableFuture<ExecutionReport> completionFuture();
    boolean cancelJob(String jobId);
    void cancelGraph();
    JobState getJobState(String jobId);
}
```

### Design Patterns Applied (And Why Each Exists)
| Pattern | Concrete Application | Problem It Solves |
| :--- | :--- | :--- |
| **Builder + Immutable Value Object** | `JobGraph.Builder -> JobGraph` | Guarantees a graph is cycle-free, edge-deduplicated, and structurally frozen before any worker thread sees it (*safe publication*). |
| **State Machine (CAS-Guarded)** | `JobState` inside `AtomicReference<JobState>` | Prevents illegal transitions (e.g., `SUCCEEDED -> CANCELLED` or double-`SKIPPED`) under concurrent failure/cancel races. |
| **Strategy** | `FailurePolicy`, `RetryPolicy`, `Comparator<PrioritizedTask>` | Decouples graph traversal mechanics from business rules (backoff math, critical-path vs. explicit priority ordering, abort semantics). |
| **Observer (Isolated)** | `JobListener` notified via `CopyOnWriteArrayList` | Emits telemetry, audit logs, and progress bars without coupling scheduler internals to metrics sinks; wrapped in `try/catch` so faulty listeners cannot break dispatch. |
| **Continuation / Reactive Fan-Out** | Downstream dispatch inside `onSuccess` | Eliminates blocking `Future.get()` calls inside worker threads, making thread-starvation deadlocks structurally impossible. |

---

## 5. Deep Dives & Concurrency Trade-Offs

With the core entities in place, four concurrency problems separate a working prototype from an interview-winning production design. Let's dissect each bottleneck, weigh alternatives, and lock down exact mechanics.

---

### Deep Dive 1: Lock-Free Kahn's `AtomicInteger` In-Degree vs. Coarse-Locked Execution

#### The Bottleneck & Failure Scenario
Consider a wide fan-in/fan-out DAG—such as 10,000 financial risk sub-tasks feeding into 500 aggregation nodes. Every completed job must decrement its children's unsatisfied dependency counts and dispatch any child whose count hits zero. If we guard the graph with a single `ReentrantLock`, worker threads stall on the lock during completion bursts. Worse, if we use unsynchronized `int` counters or non-atomic check-then-act (`if (--deg == 0) submit()`), two parents finishing concurrently on a diamond DAG (`B -> D` and `C -> D`) can **both** observe `0` (double-executing `D`) or suffer a lost update where `D`'s count sticks at `1` forever.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Coarse Global `ReentrantLock`** | Trivial invariants; easy to snapshot whole graph atomically. | Severe contention during wide fan-out/fan-in; single slow callback inside lock stalls entire pool. | Low-concurrency (<100 nodes) prototypes. |
| **B. Fine-Grained Per-Node `ReentrantLock`** | Better concurrency than global lock. | High memory overhead per node; risk of AB-BA lock-ordering deadlocks during cascading skips or dynamic edge updates. | Mutable graphs requiring multi-node transactions. |
| **C. Lock-Free Kahn's `AtomicInteger` In-Degree + CAS State** | Zero lock contention on the hot completion path; mathematically guarantees at-most-once zero crossing; hardware `LOCK XADD` establishes Java *happens-before* visibility. | Requires careful CAS state machine to coordinate with concurrent `cancel()` / `FAIL_FAST`. | **Chosen Approach** (High-throughput static DAGs). |

#### Concrete Mechanics
1. **Exact-Once Zero Crossing:** Each `JobNode` initializes `inDegree = new AtomicInteger(upstreamCount)` from a **deduplicated** edge set. When upstream `u` transitions to `SUCCEEDED`, its worker iterates `u.dependents` and calls `child.inDegree.decrementAndGet()`. Because `decrementAndGet()` is an atomic read-modify-write, **at most one thread** can ever observe the return value `0`.
2. **Memory Visibility (*Happens-Before*):** In the Java Memory Model (JMM), `u` writes its output into `ConcurrentHashMap<String, Object> results` *before* calling `child.inDegree.decrementAndGet()`. The worker that observes `0` submits `child` to the `ThreadPoolExecutor` (`execute()` establishes a *happens-before* edge to the worker running `child`). Transitivity guarantees `child` sees every upstream result without additional locks.
3. **Diamond DAG Race Walkthrough:**

```text
       [ A (in=0) ]          1. A finishes -> dec B(0), C(0), enqueue both.
         /      \            2. Worker-1 finishes B & Worker-2 finishes C
        v        v              at the exact same nanosecond.
  [ B (1->0) ] [ C (1->0) ]  3. Both run D.inDegree.decrementAndGet():
        \        /              - Worker-1 sees 1 -> does NOTHING.
         v      v               - Worker-2 sees 0 -> CAS(PENDING->READY)
       [ D (in=2) ]               and enqueues D EXACTLY ONCE!
```

---

### Deep Dive 2: Cycle Detection on Submission (3-Color DFS) & Graph Integrity

#### The Bottleneck & Failure Scenario
If a caller submits `A -> B -> C -> A` (or a self-loop `A -> A`), Kahn's atomic counter algorithm never sees `inDegree == 0` for any node in the cycle. At runtime, the scheduler would silently execute unrelated nodes and then **hang forever** waiting for `remainingJobs` to reach `0`—a catastrophic liveness bug. Additionally, classic recursive DFS blows the JVM stack (`StackOverflowError`) on deep linear pipelines (e.g., 50,000 chained steps).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Lazy Runtime Deadlock Detection** | Zero upfront submission cost. | Wastes compute running partial DAGs before discovering cycle; poor caller UX; complex rollback. | Never for static DAGs. |
| **B. Kahn's Queue Pre-Pass (In-Degree Simulation)** | Simple `O(V + E)` check; iterative (no stack overflow). | Only tells you *that* a cycle exists (`visited < V`), NOT the exact cycle path for debugging. | Minimalist validators without diagnostics. |
| **C. Iterative 3-Color DFS (`WHITE / GRAY / BLACK`)** | `O(V + E)` time, stack-overflow-safe via explicit `Deque`, and reconstructs the exact offending cycle path (`A -> B -> C -> A`) on failure. | Slightly more code (explicit stack frame holding node + neighbor iterator). | **Chosen Approach** (Production LLD). |

#### Concrete Mechanics
1. **3-Color Invariant:**
   - `WHITE (0)`: Unvisited.
   - `GRAY (1)`: Currently on the active DFS path (recursion stack). Encountering a `GRAY` neighbor immediately proves a **back-edge** (cycle).
   - `BLACK (2)`: Completely explored; proven cycle-free downstream, never re-traversed.
2. **Explicit Stack for 100K-Node Safety:** Push `(nodeId, Iterator<String> neighbors)` onto an `ArrayDeque`. When a neighbor is `GRAY`, unwind the stack from that neighbor to build a crisp diagnostic error: `CycleDetectedException: Cycle detected: B -> C -> B`.

```text
  Graph: A -> B -> C -> B (cycle)        Explicit Stack (Node, Color)
  +-----------------------------+        +---------------------------+
  | [A:GRAY] -> [B:GRAY]        |        | top: (C, GRAY)            |
  |                ^  \         |        |      (B, GRAY) <-- HIT!   |
  |                |   v        |        |      (A, GRAY)            |
  |             [C:GRAY]        |        +---------------------------+
  +-----------------------------+        Back-edge C -> B (GRAY) found!
  Unwind stack to B => CycleDetectedException: "B -> C -> B"
```
3. **Edge Deduplication Before Counting:** Always store adjacency lists as `Map<String, Set<String>>`. If a caller accidentally adds `A -> B` twice, deduplicating prevents `B.inDegree` from being `2` instead of `1` (which would mimic a cycle hang).
4. **Dynamic Edge Addition (If Required):** If a follow-up asks to add edges to an *already-running* graph, take a `StampedLock` / graph-level `ReadWriteLock` write lock only on `addEdge(u, v)`, check that `v` is still `PENDING`, verify `u` is not reachable from `v` (BFS/DFS), increment `v.inDegree`, and release. Keep the common static-DAG hot path completely lock-free.

---

### Deep Dive 3: Failure Propagation, Dynamic Cancellation & Graceful Shutdown

#### The Bottleneck & Failure Scenario
Happy-path topological execution is easy; failure and cancellation races are where concurrent schedulers break. Imagine a diamond DAG `A -> {B, C} -> D`. Both `B` and `C` fail at the same instant under `SKIP_DEPENDENTS`. Both threads traverse to `D` to mark it `SKIPPED`. Without atomic state ownership, **both threads decrement `remainingJobs` for `D`**, driving `remainingJobs` to `0` prematurely while sibling branch `E` is still running! Worse, what if `cancelGraph()` fires while `B` is sitting inside a 5-second retry backoff timer?

#### Trade-Off Matrix (Failure Policies)
| Policy | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **`FAIL_FAST`** | Saves CPU/money immediately when a pipeline cannot produce a valid final output; fast feedback. | Aborts healthy independent branches that may have done useful partial work. | Atomic deployments, CI build pipelines, financial batch close. |
| **`SKIP_DEPENDENTS`** | Maximizes partial progress across independent subgraphs; isolates blast radius. | Downstream consumers must handle partial `ExecutionReport` results. | Multi-tenant backup jobs (Rubrik), independent ETL tables. |
| **`RETRY_WITH_BACKOFF`** | Absorbs transient blips (network timeouts, DB lock conflicts) transparently without failing the DAG. | Extends tail latency; **MUST NOT sleep on worker threads** or it starves the pool. | I/O-heavy jobs with idempotent side effects (paired with a fallback policy after exhaustion). |

#### Concrete Mechanics
1. **Single-Owner Terminal Transition (CAS State Machine):**

```text
                    (inDegree == 0)
  +---------+ ---------------------------> +-------+
  | PENDING |                              | READY |
  +----+----+                              +---+---+
       |                                       | (worker picks up)
       | (upstream failed /                    v
       |  cancelled)                      +---------+  (transient err &
       v                                  | RUNNING |   attempts < max)
  +---------+                             +----+----+ ---------------+
  | SKIPPED |  <== TERMINAL                    |                     |
  +---------+    (each terminal state    +-----+-----+               v
                  decrements remaining   |           |        +------------+
                  EXACTLY ONCE via CAS)  v           v        | RETRY_WAIT |
                                   +-----------+ +--------+   +------+-----+
                                   | SUCCEEDED | | FAILED |          |
                                   +-----------+ +--------+   (timer fires
                                                              -> re-enqueue)
  * CANCELLED is reachable via CAS from PENDING, READY, RETRY_WAIT, or
    RUNNING (calling activeFuture.cancel(true) to interrupt the worker).
```

2. **Idempotent Cascade Helper (`transitionToTerminal`):**
   Every terminal transition (`SUCCEEDED`, `FAILED`, `SKIPPED`, `CANCELLED`) goes through ONE CAS loop:
   - Read `cur = node.state.get()`. If `cur.isTerminal()`, return `false` immediately!
   - Attempt `node.state.compareAndSet(cur, target)`.
   - Only the **single winning thread** emits the listener event, cancels any pending retry timer / active `Future<?>`, and executes `if (remainingJobs.decrementAndGet() == 0) completeGraph()`.
   - When `B` and `C` both BFS-cascade `SKIPPED` onto `D`, the first winner skips `D` and continues BFS to `D`'s children; the second sees `false` and **prunes immediately** (`O(V + E)` total cascade work, zero double-decrements).
3. **Non-Blocking Backoff Retries:**
   When a job fails and `retryPolicy.shouldRetry(attempt, err)` is `true`, transition `RUNNING -> RETRY_WAITING` via CAS (checking `!aborted.get()` first!) and schedule a lightweight timer on a dedicated 1–2 thread `ScheduledExecutorService`. Store the returned `ScheduledFuture<?>` on `JobNode`. If `cancelGraph()` runs while waiting, it flips `RETRY_WAITING -> CANCELLED` and cancels the timer immediately.
4. **Graceful (`shutdown`) vs. Forced (`shutdownNow`) Shutdown:**
   - `shutdown()`: Atomically flips `accepting.set(false)` so new `submit()` calls throw `RejectedExecutionException`. Registers a completion hook on active `GraphExecution`s (or drains via `workerPool.shutdown()` once `activeGraphs == 0`).
   - `shutdownNow()`: Sets `accepting = false`, iterates `activeGraphs` calling `cancelGraph()` (cancelling every running `Future` with `mayInterruptIfRunning = true` and every pending retry timer), then calls `retryPool.shutdownNow()` and `workerPool.shutdownNow()`.

---

### Deep Dive 4: Thread Pool Sizing & Avoiding Thread-Starvation Deadlocks

#### The Bottleneck & Failure Scenario
Two classic production outages plague thread-pool-based DAG schedulers:
1. **Thread-Starvation Deadlock:** Suppose `workerPool` has `N = 2` threads. Parent jobs `P1` and `P2` run on both threads, dynamically submit child jobs `C1` and `C2` to the **same** queue, and synchronously block on `c1Future.get()` and `c2Future.get()`. All threads are now blocked waiting for tasks stuck behind them in the queue—a permanent deadlock.
2. **Priority Inversion & Unbounded Queue OOM:** Using `PriorityBlockingQueue` lets high-priority or critical-path jobs jump ahead of low-priority background work, *but* `PriorityBlockingQueue` is **unbounded** in Java—meaning `ThreadPoolExecutor` will ignore `maximumPoolSize` (only spawning `corePoolSize` threads) and can exhaust heap memory under burst submissions.

```text
  [ANTI-PATTERN: Blocking .get()]        [CHOSEN: Non-Blocking Continuation]
  Pool (2 threads):                      Pool (2 threads):
  +--------+   blocks   +--------+       +--------+   finishes &   +--------+
  |Worker 1|--(get())-->|Queue:  |       |Worker 1|--dec(inDeg)-->|Queue:  |
  | (P1)   |            | [C1]   |       | (A)    |   returns!     | [B][C] |
  +--------+            | [C2]   |       +--------+                +--------+
  +--------+   blocks   |        |       Workers NEVER wait on other jobs.
  |Worker 2|--(get())-->|STUCK!  |       Even with 1 thread (N=1), any valid
  | (P2)   |            +--------+       DAG completes without deadlock!
  +--------+
```

#### Trade-Off Matrix (Execution Pool Architecture)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. `ForkJoinPool` (Work-Stealing)** | Excellent for recursive divide-and-conquer CPU tasks; local deques cut queue contention; `ManagedBlocker` handles blocking. | Poor support for strict global job priority ordering; opaque thread lifecycle; blocking I/O without `ManagedBlocker` stalls carrier threads. | Pure CPU-bound recursive DAGs (e.g., parallel query plans). |
| **B. `Executors.newCachedThreadPool()`** | Never starves for threads. | Unbounded thread creation causes OS thrashing / `OutOfMemoryError: unable to create native thread` under wide DAG fan-out. | Never in production. |
| **C. Bounded `ThreadPoolExecutor` (`core == max`) + `PriorityBlockingQueue` + Admission `Semaphore` + Separate `ScheduledExecutorService`** | Strict thread cap; priority / critical-path scheduling; bounded heap via `Semaphore`; non-blocking retry timers; works identically for CPU or I/O workloads via sizing tuning. | Single shared queue can experience lock contention above ~50K tiny sub-microsecond tasks/sec (mitigate by batching or sharding). | **Chosen Approach** (General enterprise DAG scheduler). |

#### Concrete Mechanics
1. **Pool Sizing Formulas:**
   - **CPU-Bound DAGs** (e.g., matrix risk math, video encoding): `threads = Runtime.getRuntime().availableProcessors()` (or `cores + 1` to absorb occasional page faults).
   - **I/O-Bound DAGs** (e.g., RPCs, DB queries, S3 snapshots): Little's Law / Goetz formula: `threads = cores * (1 + waitTime / computeTime)`, capped by downstream connection pool limits (or Java 21 **Virtual Threads** paired with a concurrency-limiting `Semaphore`!).
   - **Critical Java Gotcha:** Because `PriorityBlockingQueue` is unbounded, always set `corePoolSize == maximumPoolSize` and enable `allowCoreThreadTimeOut(true)` if idle scaling is desired—otherwise `ThreadPoolExecutor` never grows past `corePoolSize`.
2. **Preventing Starvation of Low-Priority Jobs:** Order queued tasks by `(priority DESC, submittedSeq ASC)`. To prevent low-priority graphs from starving indefinitely during continuous high-priority traffic, compute an **effective priority with aging**: `effectivePriority = basePriority + (nowMs - enqueuedAtMs) / agingStepMs` (or prioritize by **Longest Critical Path Remaining** within each graph to minimize makespan!).
3. **Admission Backpressure:** Guard `submit(JobGraph)` with a `Semaphore(maxPendingJobs)` (acquiring `graph.size()` permits or `1` permit per active graph, releasing as jobs reach terminal states). This caps heap usage cleanly instead of crashing with OOM.

---

## 6. Edge Cases & Concurrency Hazards

| Edge Case / Hazard | What Breaks Naively | Concrete Defense |
| :--- | :--- | :--- |
| **Duplicate Edge `(A -> B)` Added Twice** | `B.inDegree` becomes `2`, `A` finishes once, `B` stays at `1` forever (silent hang). | Deduplicate edges into `Set<String>` during `JobGraph.Builder.build()` before computing in-degrees. |
| **`Error` Thrown by User Job (`OOM`, `AssertionError`)** | Catching only `Exception` lets `Error` escape the worker; `remainingJobs` never hits `0`, hanging `await()`. | Catch `Throwable` in worker wrapper, transition node to `FAILED` (triggering failure policy & `remainingJobs` decrement), then rethrow fatal `VirtualMachineError` if needed. |
| **Empty Graph (0 Jobs) or Disconnected Components** | `remainingJobs == 0` never triggers completion callback; disconnected cycle goes unseen if DFS starts only from roots. | Short-circuit empty graph with immediate `CompletableFuture.completedFuture(emptyReport)`; run 3-color DFS across **every** node `v in V`, not just roots. |
| **Faulty `JobListener` Throws Exception** | Listener exception inside `onSuccess` aborts the loop decrementing downstream `inDegree`s, stalling the DAG. | Wrap every listener invocation in `try { ... } catch (Throwable t) { log.warn(...); }` and dispatch downstream jobs even if a listener misbehaves. |
| **Race: `cancel()` vs. Retry Timer vs. Worker Start** | Worker starts a job *after* `cancelGraph()` returned, or a retry timer re-enqueues an already-cancelled job. | Re-check `!aborted.get()` and require `CAS(READY -> RUNNING)` before invoking `job.execute()`; cancel `ScheduledFuture<?>` inside `transitionToTerminal()`. |
| **Self-Loop (`A -> A`)** | `A.inDegree == 1` with no other nodes; never dispatched. | Caught immediately on `Builder.build()` by 3-color DFS (`A` is `GRAY` when checking its own edge). |

---

## 7. Clean Production-Ready Java Code Skeleton

The implementation below is self-contained, compilable-style, lock-free on the topological hot path, and free of hand-waving:

```java
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class DagJobScheduler implements AutoCloseable {
    public enum JobState {
        PENDING, READY, RUNNING, RETRY_WAIT, SUCCEEDED, FAILED, SKIPPED, CANCELLED;
        boolean isTerminal() { return ordinal() >= SUCCEEDED.ordinal(); }
    }
    public enum FailurePolicy { FAIL_FAST, SKIP_DEPENDENTS }
    @FunctionalInterface public interface Job { Object execute(Map<String, Object> upstream, AtomicBoolean cancelled) throws Exception; }
    public record JobSpec(String id, Job job, int priority, int maxRetries, Duration backoff) {}
    public record ExecutionReport(Map<String, JobState> states, Map<String, Object> results, Map<String, Throwable> errors) {}

    public record JobGraph(Map<String, JobSpec> specs, Map<String, Set<String>> dependents,
                           Map<String, Integer> inDegrees, FailurePolicy policy) {
        public static JobGraph build(List<JobSpec> jobs, List<String[]> edges, FailurePolicy policy) {
            Map<String, JobSpec> specs = new LinkedHashMap<>();
            Map<String, Set<String>> adj = new HashMap<>();
            Map<String, Integer> inDeg = new HashMap<>();
            for (JobSpec j : jobs) {
                if (specs.putIfAbsent(j.id(), j) != null) throw new IllegalArgumentException("Dup: " + j.id());
                adj.put(j.id(), new LinkedHashSet<>()); inDeg.put(j.id(), 0);
            }
            for (String[] e : edges) {
                if (!specs.containsKey(e[0]) || !specs.containsKey(e[1])) throw new IllegalArgumentException("Bad edge");
                if (adj.get(e[0]).add(e[1])) inDeg.merge(e[1], 1, Integer::sum); // deduplicate edges
            }
            detectCycle3Color(specs.keySet(), adj);
            return new JobGraph(Map.copyOf(specs), adj, inDeg, policy);
        }
        private static void detectCycle3Color(Set<String> nodes, Map<String, Set<String>> adj) {
            Map<String, Integer> color = new HashMap<>(); // 0=WHITE, 1=GRAY, 2=BLACK
            record Frame(String id, Iterator<String> it) {}
            Deque<Frame> stack = new ArrayDeque<>();
            for (String s : nodes) {
                if (color.getOrDefault(s, 0) != 0) continue;
                color.put(s, 1); stack.push(new Frame(s, adj.get(s).iterator()));
                while (!stack.isEmpty()) {
                    Frame top = stack.peek();
                    if (!top.it().hasNext()) { color.put(top.id(), 2); stack.pop(); continue; }
                    String nxt = top.it().next(); int c = color.getOrDefault(nxt, 0);
                    if (c == 1) throw new IllegalStateException("Cycle: " + top.id() + " -> " + nxt);
                    if (c == 0) { color.put(nxt, 1); stack.push(new Frame(nxt, adj.get(nxt).iterator())); }
                }
            }
        }
    }

    private final ThreadPoolExecutor workers;
    private final ScheduledExecutorService retryTimers = Executors.newScheduledThreadPool(2);
    private final Semaphore admission;
    private final AtomicBoolean accepting = new AtomicBoolean(true);
    private final AtomicLong seqGen = new AtomicLong();
    private final Set<GraphExecution> active = ConcurrentHashMap.newKeySet();

    public DagJobScheduler(int threads, int maxActiveGraphs) {
        this.workers = new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        this.workers.allowCoreThreadTimeOut(true);
        this.admission = new Semaphore(maxActiveGraphs);
    }
    public GraphExecution submit(JobGraph graph) {
        if (!accepting.get() || !admission.tryAcquire()) throw new RejectedExecutionException("Closed/saturated");
        GraphExecution exec = new GraphExecution(graph);
        active.add(exec);
        exec.done.whenComplete((r, e) -> { active.remove(exec); admission.release(); });
        exec.start(); return exec;
    }
    public void shutdown() {
        accepting.set(false);
        CompletableFuture.allOf(active.stream().map(e -> e.done).toArray(CompletableFuture[]::new))
                .whenComplete((v, t) -> { workers.shutdown(); retryTimers.shutdown(); });
    }
    public void shutdownNow() { accepting.set(false); active.forEach(GraphExecution::cancelGraph); retryTimers.shutdownNow(); workers.shutdownNow(); }
    @Override public void close() { shutdown(); }

    private record PrioritizedTask(int prio, long seq, Runnable task) implements Runnable, Comparable<PrioritizedTask> {
        public void run() { task.run(); }
        public int compareTo(PrioritizedTask o) { int c = Integer.compare(o.prio, prio); return c != 0 ? c : Long.compare(seq, o.seq); }
    }

    public final class GraphExecution {
        private final JobGraph graph;
        private final Map<String, JobNode> nodes = new HashMap<>();
        private final Map<String, Object> results = new ConcurrentHashMap<>();
        private final Map<String, Throwable> errors = new ConcurrentHashMap<>();
        private final AtomicInteger remaining;
        private final AtomicBoolean aborted = new AtomicBoolean(false);
        final CompletableFuture<ExecutionReport> done = new CompletableFuture<>();

        GraphExecution(JobGraph g) {
            this.graph = g; this.remaining = new AtomicInteger(g.specs().size());
            g.specs().forEach((id, sp) -> nodes.put(id, new JobNode(sp, g.inDegrees().get(id))));
        }
        void start() {
            if (nodes.isEmpty()) { done.complete(new ExecutionReport(Map.of(), Map.of(), Map.of())); return; }
            for (JobNode n : nodes.values())
                if (n.inDegree.get() == 0 && n.state.compareAndSet(JobState.PENDING, JobState.READY)) enqueue(n);
        }
        private void enqueue(JobNode n) {
            if (aborted.get()) { markTerminal(n, JobState.CANCELLED, null); return; }
            FutureTask<Void> ft = new FutureTask<>(() -> { runNode(n); return null; });
            n.activeFuture.set(ft);
            workers.execute(new PrioritizedTask(n.spec.priority(), seqGen.incrementAndGet(), ft));
        }
        private void runNode(JobNode n) {
            if (!n.state.compareAndSet(JobState.READY, JobState.RUNNING)) return;
            try {
                Object out = n.spec.job().execute(results, n.cancelled);
                if (out != null) results.put(n.spec.id(), out);
                if (markTerminal(n, JobState.SUCCEEDED, null)) {
                    for (String depId : graph.dependents().get(n.spec.id())) {
                        JobNode child = nodes.get(depId);
                        if (child.inDegree.decrementAndGet() == 0 && child.state.compareAndSet(JobState.PENDING, JobState.READY)) enqueue(child);
                    }
                }
            } catch (Throwable err) {
                int attempt = n.attempts.incrementAndGet();
                if (!aborted.get() && !n.cancelled.get() && !(err instanceof Error) && attempt <= n.spec.maxRetries()
                        && n.state.compareAndSet(JobState.RUNNING, JobState.RETRY_WAIT)) {
                    long base = Math.max(1L, n.spec.backoff().toMillis()) * (1L << Math.min(attempt - 1, 10));
                    long delay = ThreadLocalRandom.current().nextLong(Math.max(1L, base / 2), base + 1);
                    n.retryFuture.set(retryTimers.schedule(() -> { if (n.state.compareAndSet(JobState.RETRY_WAIT, JobState.READY)) enqueue(n); }, delay, TimeUnit.MILLISECONDS));
                    return;
                }
                if (markTerminal(n, JobState.FAILED, err)) {
                    if (graph.policy() == FailurePolicy.FAIL_FAST) cancelGraph();
                    else cascadeTerminal(n.spec.id(), JobState.SKIPPED);
                }
            }
        }
        public void cancelGraph() { aborted.set(true); nodes.values().forEach(n -> markTerminal(n, JobState.CANCELLED, null)); }
        public boolean cancelJob(String id) {
            JobNode n = nodes.get(id);
            if (n == null || !markTerminal(n, JobState.CANCELLED, null)) return false;
            cascadeTerminal(id, JobState.SKIPPED); return true;
        }
        private void cascadeTerminal(String rootId, JobState st) {
            Deque<String> q = new ArrayDeque<>(graph.dependents().getOrDefault(rootId, Set.of()));
            while (!q.isEmpty()) { JobNode c = nodes.get(q.poll()); if (markTerminal(c, st, null)) q.addAll(graph.dependents().get(c.spec.id())); }
        }
        private boolean markTerminal(JobNode n, JobState target, Throwable err) {
            for (JobState cur = n.state.get(); !cur.isTerminal(); cur = n.state.get()) {
                if (!n.state.compareAndSet(cur, target)) continue;
                if (target == JobState.CANCELLED || target == JobState.SKIPPED) {
                    n.cancelled.set(true);
                    Optional.ofNullable(n.retryFuture.get()).ifPresent(f -> f.cancel(false));
                    Optional.ofNullable(n.activeFuture.get()).ifPresent(f -> f.cancel(true));
                }
                if (err != null) errors.put(n.spec.id(), err);
                if (remaining.decrementAndGet() == 0) {
                    Map<String, JobState> st = new HashMap<>(); nodes.forEach((k, v) -> st.put(k, v.state.get()));
                    done.complete(new ExecutionReport(Map.copyOf(st), Map.copyOf(results), Map.copyOf(errors)));
                }
                return true;
            }
            return false;
        }
    }

    private static final class JobNode {
        final JobSpec spec; final AtomicInteger inDegree, attempts = new AtomicInteger(0);
        final AtomicReference<JobState> state = new AtomicReference<>(JobState.PENDING);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicReference<Future<?>> activeFuture = new AtomicReference<>();
        final AtomicReference<ScheduledFuture<?>> retryFuture = new AtomicReference<>();
        JobNode(JobSpec s, int deg) { this.spec = s; this.inDegree = new AtomicInteger(deg); }
    }
}
```

### Day-2 Observability, Telemetry & Concurrency Verification

Even an in-process scheduler requires crisp runtime visibility to diagnose pool saturation, retry storms, or rogue blocking jobs before they degrade upstream SLAs:

| Signal / Verification | What It Measures | Actionable Diagnostic |
| :--- | :--- | :--- |
| **Queue Wait Latency (`READY -> RUNNING`)** | p50/p99 time a ready job waits in `PriorityBlockingQueue`. | High wait + low CPU => I/O-bound pool undersized; high wait + 100% CPU => compute saturation, enforce stricter `Semaphore` admission. |
| **Critical Path Ratio** | `actualMakespan / theoreticalCriticalPathDuration` per DAG. | Ratio `>> 1.0` reveals priority inversion, lock contention inside user jobs, or poor critical-path prioritization. |
| **Retry & Zombie Counters** | `jobs.retried.total`, `jobs.skipped.cascade`, `jobs.zombie.active` (>30s post-cancel). | Surfaces downstream outage retry storms and uninterruptible user tasks leaking worker threads. |
| **Deterministic Barrier & Fuzz Tests** | `CyclicBarrier(2)` diamond races + 10,000 random fault-injected DAGs. | Proves `remaining == 0` liveness, `executionCount <= 1 + maxRetries`, and zero illegal state transitions under CI. |

---

## 8. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you minimize total DAG completion time (makespan) when worker threads are scarce?**
> Schedule by **Longest Critical Path Remaining (LPT / Hu's Algorithm)** rather than arbitrary FIFO order. During `JobGraph.build()`, run a reverse topological pass to precompute `criticalPathWeight[u] = estDuration(u) + max(criticalPathWeight[v] for v in dependents[u])` and use that as each job's `priority`. Always running the bottleneck chain first prevents a short leaf branch from starving the long critical path near the end of execution.

**Q2: What if a running job ignores `Thread.interrupt()` (e.g., stuck in uninterruptible socket I/O or an infinite CPU loop)?**
> Java cannot safely force-kill a thread (`Thread.stop()` is removed because it corrupts shared monitors). Enforce **per-job timeouts** via `retryPool.schedule()` that mark the node `FAILED` (timeout) and interrupt the worker, while requiring jobs to respect cooperative cancellation (`JobContext.isCancelled()`) and configure socket/HTTP read timeouts. To isolate rogue jobs from starving the whole scheduler, run untrusted or legacy blocking jobs in a separate **bulkhead thread pool** with strict concurrency limits.

**Q3: How would you support dynamic DAG expansion (a running job spawns new child sub-tasks at runtime)?**
> Never let the parent block on the child! Instead, return a `SubGraphExpansion` descriptor from `Job.execute()` or expose `ctx.spawnChild(spec, downstreamHook)` that runs under a per-execution `ReentrantReadWriteLock` (write lock only during mutation): verify the new edges stay acyclic, increment `remainingJobs` **before** completing the parent (so `remainingJobs` never prematurely hits `0`!), attach the parent's downstream dependents to the newly spawned sink node, and enqueue the new roots.

**Q4: What if a job has a per-resource concurrency limit (e.g., "at most 3 DB-heavy jobs may run concurrently across all DAGs")?**
> Attach a `resourceTag` (e.g., `"postgres-write"`) to `JobSpec` and maintain a registry of named **non-blocking token buckets / `Semaphore`s**. Instead of calling `semaphore.acquire()` inside a worker thread (which wastes a worker thread!), hold ready tasks in a **per-resource waiting queue** when permits hit `0`, and re-enqueue the head of that waiting queue into `workerPool` inside the `finally` block when a permit is released.

**Q5: How would Java 21+ Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`) change this design?**
> For **I/O-bound DAGs**, Virtual Threads eliminate the need to tune `cores * (1 + W/C)` and let thousands of network-bound jobs park cheaply without pinning OS threads (avoiding `synchronized` blocks around I/O—use `ReentrantLock`). However, you **still** must NOT rely on unbounded concurrency: pair Virtual Threads with a `Semaphore` to protect downstream databases/APIs from thundering-herd overload, and keep a bounded platform-thread pool for pure CPU-bound jobs.

**Q6: How do you test this scheduler deterministically for race conditions (e.g., diamond fan-in, cancel-vs-complete)?**
> Inject a controllable `Executor` (e.g., a deterministic single-step queue) plus `CountDownLatch` / `CyclicBarrier` barriers inside test `Job`s to force exact interleavings—such as holding `B` and `C` on a `CyclicBarrier(2)` so they finish simultaneously and race on `D.inDegree.decrementAndGet()`, or pausing `A` right before completion while calling `cancelGraph()`. Pair deterministic unit tests with a high-iteration stress harness (10,000 random DAGs with injected faults) asserting that every node ends terminal and `executionCount <= 1 + maxRetries`.

---

## 9. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Topology Engine** | **Lock-Free Kahn's Algorithm** using per-node `AtomicInteger inDegree`; `decrementAndGet() == 0` guarantees exact-once fan-in dispatch + JMM *happens-before*. |
| **Upfront Validation** | **Iterative 3-Color DFS (`WHITE/GRAY/BLACK`)** on `JobGraph.build()` (`O(V + E)`, stack-overflow-safe, reports cycle path) + edge deduplication via `Set`. |
| **State Machine Safety** | `AtomicReference<JobState>` with a single CAS `markTerminal()` gate—guarantees `remainingJobs` decrements **exactly once** per node even under diamond-skip/cancel races. |
| **Failure & Retries** | `FAIL_FAST` (global abort + interrupt), `SKIP_DEPENDENTS` (pruned BFS cascade), `RETRY_WITH_BACKOFF` via **dedicated `ScheduledExecutorService`** (never `Thread.sleep` on workers). |
| **Thread Pool & Deadlocks** | Bounded `ThreadPoolExecutor` (`core == max`) + `PriorityBlockingQueue` (priority/critical-path + FIFO tie-break) + admission `Semaphore`; **zero blocking `.get()` inside workers**. |
| **Critical Pitfalls Caught** | Catch `Throwable` (not just `Exception`); isolate `JobListener` exceptions; deduplicate edges; cancel pending `ScheduledFuture`s on abort; `shutdown()` drains vs. `shutdownNow()` interrupts. |
