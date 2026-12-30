← [01. Concurrency, Races & Locks](01-concurrency-parallelism-races-and-locks.md) · [Index](../README.md) · Next: [03. The Java Memory Model →](03-java-memory-model-and-concurrency-internals.md)

# 02. Coordination Primitives & Concurrent Patterns

> **A mutex answers "may I touch this?" A coordination primitive answers "has it happened yet?" Every primitive—condition variables, semaphores, latches, barriers, blocking queues, futures—is one three-part machine: a lock, a predicate, and a wait queue. Violate its protocol and you ship silent hangs: an open lost-wakeup window fires in 98.9% of trials versus 0% when closed.**

## 1. The Engineering Problem

A payments service ingests webhook callbacks onto a queue for background workers. The first version most teams write polls non-blockingly and sleeps when empty:

```java
while (running) {
  Job job = queue.poll();       // null when empty
  if (job == null) {
    Thread.sleep(1);            // "just 1 ms"
    continue;
  }
  process(job);
}
```

This fails in two dimensions simultaneously. Measured over 2,000 jobs on a 4-core ARM64 Neoverse-N1 host (Linux 6.8, OpenJDK 21, identical `ArrayBlockingQueue`), only changing `poll()+sleep(1)` to blocking `take()`:

| Consumer Strategy | p50 Latency | p99 Latency |
| :--- | :--- | :--- |
| `poll()` + `sleep(1)` | **530.8 µs** | **1,065.7 µs** |
| Blocking `take()` | **30.5 µs** | **83.1 µs** |

Polling is **17× worse at p50** and **13× worse at p99** while burning timer interrupts. Because work arrives uniformly inside sleep interval `S`, expected idle wait is `E[delay] = S ÷ 2`:

```text
  S = 1 ms   -> E[delay] = 500 µs
  S = 100 µs -> E[delay] =  50 µs (10x wakeups)
  S = 10 µs  -> E[delay] =   5 µs (100x wakeups; Linux
                timer slack ~50 µs eats the gain)
```

Shrinking `S` trades latency for CPU linearly with no sweet spot, and polling provides zero backpressure to throttle runaway producers. Coordination primitives keep events as events: sleep until told, pay one wakeup per arrival, and wake the exact right waiter.

## 2. The Mental Model in One Picture

Exclusion ([Chapter 01](01-concurrency-parallelism-races-and-locks.md)) bounds waits to a critical section and fails via data corruption. Coordination waits *unboundedly* on world state and fails via silent hangs—no exception, no log line, 0% CPU. Every coordination primitive is one monitor wearing a different mask:

```text
  ┌────────────────────────────────────────────────────┐
  │                   THE MONITOR                      │
  │  (1) MUTEX       protects shared state below       │
  │  (2) PREDICATE   size > 0 / permits > 0 /          │
  │                  count == 0 / arrived == parties   │
  │  (3) WAIT QUEUE  threads sleeping until (2) might  │
  │                  be true:  T4 -> T7 -> T2          │
  └────────────────────────────────────────────────────┘
   wait():   atomically { enqueue on (3); unlock (1) }
             sleep; on wake: lock (1), RE-CHECK (2)
   signal(): move one sleeper from (3) toward (1)
```

| Primitive | Hidden Predicate |
| :--- | :--- |
| `Object.wait()` / `Condition.await()` | Custom boolean expression |
| `Semaphore.acquire()` | `permits > 0` |
| `CountDownLatch.await()` | `count == 0` |
| `CyclicBarrier.await()` | `arrived == parties` |
| `BlockingQueue.take()` / `put()` | `size > 0` / `size < cap` |
| `Future.get()` / Go `<-ch` | `COMPLETED` / item ready |

## 3. How It Actually Works

### 3.1 Condition Variables & Monitor Semantics

A condition variable is **stateless and edge-triggered**: a signal delivered to an empty wait queue is discarded, not saved. Therefore, `wait(cv, m)` must **atomically** enqueue the caller and release mutex `m`. If `unlock(m)` happened before `sleep()`, a producer could slip into the gap, mutate state, signal an empty queue, and leave the consumer asleep forever.

The same **lost wakeup** strikes whenever a predicate is checked outside the lock or signalled unlocked. A ~10 ns race window widens to **1–100 ms** under Earliest Eligible Virtual Deadline First (EEVDF) preemption (1–10 ms), Garbage Collection (GC) safepoints (0.5–20 ms), hypervisor steal (1–100 ms), or cold-stack page faults (10–500 µs). In a 3,000-trial stress test forcing a producer signal inside that window, the unlocked check lost **2,967 wakeups (98.90%)**; holding the mutex lost **0 (0.00%)**.

Even with atomic `wait`, waking up is a **hint**, never a guarantee. Every mainstream runtime ships **Mesa semantics** (Lampson & Redell, 1980) rather than Hoare semantics (1974):

```text
  MESA LOOP & STOLEN / LOST WAKEUP TRACE
  ──────────────────────────────────────────────────────
  Producer (P)           Consumer (C1)      Barger (C3)
  ────────────           ─────────────      ───────────
  lock(m)                lock(m)
  item = produce()       while (!ready) {   // MUST loop
  ready = true             await(cv, m)     // atomic!
  signal(cv) ──────────> } (woken, waits
  unlock(m)                 for lock m) ──> lock(m)
                                            steals item!
                         lock(m) acquired   ready = false
                         re-checks !ready   unlock(m)
                           -> TRUE (stolen!)
                         calls await() again
```

Three real mechanisms trigger **spurious wakeups** alongside barging: (1) `EINTR` on `futex(FUTEX_WAIT)` from POSIX signals like `SIGPROF` (continuously emitted by `async-profiler` and Java Flight Recorder (JFR)), (2) kernel/libc requeue races, and (3) `broadcast()` waking `N` threads where `N − 1` lose the race. Thus `while (!pred) await()` is mandatory—never `if (!pred)`.

| Property | Hoare | Mesa | Brinch Hansen |
| :--- | :--- | :--- | :--- |
| Signal behavior | Immediate handoff | Continue running | Last stmt only |
| `if (!P)` legal? | Yes (urgent queue) | **No (`while`)** | Yes |
| Extra switches | 2 per signal | **0** | 0–1 |
| Futex / real OS | No (needs sched) | **Everyone** | Ada-like RT |

Hoare's urgent queue forces 2 extra context switches (~1.9 µs each plus cache pollution), breaks priority inheritance and cancellation, and cannot run atop Linux futexes. Under Mesa (POSIX, Java, C#, Python, Go, Rust), enforce five auditable rules:

1. **Always hold the lock** while checking the predicate (Rust's `Condvar::wait(guard) -> guard` enforces this at compile time).
2. **Always wait inside `while (!pred)`**—never `if (!pred)`.
3. **Signal while holding the lock** unless you prove the predicate is monotonic.
4. **One condition variable per predicate**, not per data structure.
5. **Track remaining time** in timed loops—relative `await(5, SECONDS)` resets the deadline on every spurious wakeup:

```java
// RIGHT: track remaining nanos across spurious wakes
long nanos = TimeUnit.SECONDS.toNanos(5);
lock.lock();
try {
  while (!ready) {
    if (nanos <= 0L) return false;    // real timeout
    nanos = cond.awaitNanos(nanos);   // remaining time
  }
  return true;
} finally { lock.unlock(); }
```

POSIX avoids this trap via absolute `struct timespec` deadlines in `pthread_cond_timedwait`, whereas `Object.wait(long)` returns nothing—another reason to prefer `Condition`.

**`signal` vs `broadcast` and the thundering herd:** Sharing one monitor (`synchronized`) across two predicates (`notFull` and `notEmpty`) breaks `notify()`: a producer's `notify()` can wake another producer instead of a consumer, discarding progress until all threads deadlock at 0% CPU. Calling `notifyAll()` prevents deadlock but triggers a thundering herd. Measured over 20,000 strict-rendezvous handoffs in C on 4 cores:

| Waiters | `signal` (ns) | `broadcast` (ns) | Bcast Wakes/Op |
| :--- | :--- | :--- | :--- |
| 1 | 8,259 | 8,675 | 1.00 |
| 32 | 8,823 | 10,679 | 2.08 |
| 64 | 8,850 | **14,234 (+61%)** | **3.04** |

On 64-core servers, futile wakeups scale toward `O(n)` per handoff. Both HotSpot (`ObjectMonitor` moving `_WaitSet` → `_EntryList`) and Java's `AbstractQueuedSynchronizer` (AQS `ConditionObject` transferring condition-queue nodes to the sync queue) use **wait morphing** to avoid waking threads only to re-block on the lock, cutting syscall storms—but splitting predicates onto separate `Condition` objects eliminates futile wakeups altogether. Note: calling `pthread_cond_signal` with **zero waiters costs 4 ns** (user-space count check, no syscall), so optimize actual wakeups, not empty signal calls.

### 3.2 Semaphores: Resource Counting, Bulkheads & Ownership

Dijkstra's semaphore (1965) is a non-negative permit counter with `P` (`acquire`, blocks at 0) and `V` (`release`, never blocks), governed by one invariant:

```text
  S = S₀ + (completed V) − (completed P),   with S ≥ 0
```

Unlike a condvar, a semaphore is **level-triggered and stateful**: a `V` with no waiter increments `S` and is remembered by the next `P`, making semaphores immune to lost wakeups. Never confuse a binary semaphore (`S₀ = 1`) with a mutex:

| Property | Binary Semaphore | Mutex |
| :--- | :--- | :--- |
| Ownership | **None** | Owning thread |
| Who may release | **Any thread** | Owner only |
| Priority inherit. | No | Yes (kernel PI) |
| Right job | Signalling / gates | Mutual exclusion |

A classic bounded buffer uses three synchronizers (`empty = Semaphore(N)`, `full = Semaphore(0)`, `mutex`), maintaining `empty + full + in-flight = N`. Producers run `empty.acquire()` → `mutex.lock()` → write → `mutex.unlock()` → `full.release()`. Swapping the first two lines deadlocks when full:

```text
  BROKEN ORDER: mutex.lock(); empty.acquire();
  t0 Buffer FULL (empty == 0 permits)
  t1 Producer: mutex.lock()    -> succeeds
  t2 Producer: empty.acquire() -> BLOCKS holding mutex
  t3 Consumer: full.acquire()  -> succeeds
  t4 Consumer: mutex.lock()    -> BLOCKS (Producer owns)
  -> Deadlock. Zero logs. CPU at 0%.
```

**Rule: never block on a resource while holding an exclusion lock.** Acquire counting semaphores *outside* the mutex.

In modern backends, semaphores serve primarily as **concurrency bulkheads** around databases, rate-limited APIs, and connection pools:

```java
// Fail-fast bulkhead around a flaky downstream service
private final Semaphore permits = new Semaphore(64);

Response call(Request r) throws InterruptedException {
  if (!permits.tryAcquire(50, TimeUnit.MILLISECONDS))
    throw new BulkheadFullException();  // shed load
  try { return downstream.call(r); }
  finally { permits.release(); }        // ALWAYS
}
```

With Java virtual threads (`newVirtualThreadPerTaskExecutor()`), thread pools no longer bound concurrency—10,000 virtual threads will happily open 10,000 Java Database Connectivity (JDBC) connections unless gated by a `Semaphore(N)`. Since **JEP 491 (JDK 24)**, virtual threads unmount cleanly inside `synchronized` and `Object.wait()` instead of pinning carrier threads (expiring the pre-JDK 24 rule to avoid `synchronized`). Uncontended cost: `Semaphore` ~**17 ns**, `ReentrantLock` ~**16–17 ns**, glibc `pthread_mutex` ~**10 ns**.

### 3.3 Bounded Buffers, Blocking Queues & Backpressure

A bounded queue is the fundamental backpressure mechanism. Sizing it is Little's Law (`L = λ · W`) rearranged against your latency budget:

```text
  Q_max = λ · (T_budget − S)
  Example: λ = 30,000 req/s, T_budget = 50 ms, S = 8 ms
  Q_max = 30,000 × (0.050 − 0.008) = 1,260 items
```

Any item queued beyond 1,260 is mathematically guaranteed to breach the 50 ms Service Level Objective (SLO). Unbounded queues (`Executors.newFixedThreadPool`) convert fast, visible rejections into slow timeouts and Out-Of-Memory (OOM) crashes.

Internally, `ArrayBlockingQueue` uses **one lock** and **two conditions** (`notFull`, `notEmpty`), while `LinkedBlockingQueue` splits `putLock` and `takeLock` so producers and consumers execute concurrently (at the cost of per-node allocation and an `AtomicInteger` count):

```text
  BOUNDED BUFFER (ArrayBlockingQueue: 1 lock, 2 conds)
  ──────────────────────────────────────────────────────
  Producer: lock() -> while (count == cap) notFull.await
            enqueue(buf[putIdx++]); count++
            notEmpty.signal() -> unlock()
                     │
                     ▼ (wakes consumer only)
  Consumer: lock() -> while (count == 0) notEmpty.await
            x = dequeue(buf[takeIdx++]); count--
            notFull.signal()  -> unlock()
```

Queue capacity is also a **wakeup-amortization knob**: `cost/item ≈ C_enqueue + (C_wakeup ÷ B)`, where `C_enqueue ≈ 40–80 ns`, `C_wakeup ≈ 8.7 µs` (one park/unpark round trip), and `B` is items drained per wakeup. Measured over 200,000 items:

| Handoff Mechanism | ns / item | Notes |
| :--- | :--- | :--- |
| `ArrayBlockingQueue(1)` | **13,245–16,046** | Park/unpark per item |
| `SynchronousQueue` | 2,646–3,652 | Zero-cap rendezvous |
| `LinkedBlockingQueue(1024)` | 362–433 | Two locks, node alloc |
| `ArrayBlockingQueue(1024)` | **307–377** | **43× faster** than cap 1 |
| `LinkedTransferQueue` | **162–186** | Spins first; unbounded |

Raw 2-thread handoff floors confirm the scheduler dominates: C `pthread_cond` **8,749 ns**, raw Linux `futex` **8,048 ns**, atomic spin **264 ns** (33× faster, burns 1 full core), Java `LockSupport.park/unpark` **10.3–12.8 µs**, `Object.wait`/`Condition` **13.1–16.8 µs**. When full, pick an explicit policy: **Block** (propagate backpressure), **Reject** (fail fast for retries), **Drop oldest/newest** (telemetry/video), or **`CallerRunsPolicy`** (steals producer CPU—great for internal pools, lethal on HTTP acceptors because it stalls socket acceptance).

### 3.4 Barriers, Latches & Optimistic Read Coordination

**Latches** (`CountDownLatch`, C++20 `std::latch`, Go `sync.WaitGroup` with `WaitGroup.Go` in Go 1.25+) are one-shot monotonic gates (`N → 0`, absorbing). Because zero stays zero forever, latches cannot lose wakeups and intentionally cannot reset—swapping a `latch` field to a new instance races waiters on the old latch against `countDown()` on the new one. Always put `countDown()` in `finally` (a thrown exception otherwise hangs `await()` forever) and pass timeouts to `await()` in production. Uncontended `CountDownLatch(1)` costs ~**40 ns**.

**Barriers** (`CyclicBarrier`, `Phaser`, C++20 `std::barrier`) synchronize all parties across repeated phases. A naive shared `boolean released` breaks on reuse because fast threads re-enter phase 2 before slow threads exit phase 1. **Sense reversal** eliminates the reset race completely:

```java
// Correct reusable barrier via thread-local sense bit
localSense = !localSense;
if (count.incrementAndGet() == parties) {
  count.set(0);
  globalSense = localSense;           // volatile store
} else {
  while (globalSense != localSense)   // volatile load
    Thread.onSpinWait();
}
```

Measured pure barrier overhead over 100,000 rounds (4-core box):

| Barrier | 2 Parties | 4 Parties | Mechanism |
| :--- | :--- | :--- | :--- |
| `CyclicBarrier` | 6.5–7.9 µs | 19.7–22.5 µs | Lock + Cond (parks) |
| `Phaser` | **151–165 ns** | 1.2–1.3 µs | 64-bit CAS + spin |
| Sense-rev spin | **108–119 ns** | 440–480 ns | Pure spin (`P ≤ cores`) |

`Phaser` beats `CyclicBarrier` by **40–50×** at 2 parties because it packs phase/parties into a 64-bit word, spins briefly before parking on a Treiber stack, supports dynamic registration (up to 65,535 parties; tier via parent phasers beyond that for `O(log n)` trees), and allows split-phase `arrive()` to overlap compute with communication. `CyclicBarrier` retains one key advantage: `BrokenBarrierException` fails the entire phase loudly if any party times out or interrupts, whereas `Phaser` stalls silently.

In Valiant's Bulk Synchronous Parallel (BSP) model (`T_super = w + h·g + l`), barriers amplify variance because `w` is the **maximum** across `n` threads: `E[max] ≈ μ + σ · √(2 · ln n)`. At `μ = 10 ms, σ = 2 ms`: `n = 4 → 13.3 ms (+33%)`, `n = 64 → 15.8 ms (+58%)`, `n = 256 → 16.7 ms (+67%)`. One GC pause stalls all `n` workers—why Spark/MapReduce kill stragglers rather than optimizing mean task time.

**Read-Write Locks, `StampedLock` & RCU:** `ReentrantReadWriteLock` increments and decrements a shared atomic reader count on every read. Under read-heavy multicore traffic, those writes trigger constant Modified-Exclusive-Shared-Invalid (MESI) cache-line bouncing across cores even with zero writers. **`StampedLock`** breaks this bottleneck via optimistic reads (a user-space seqlock) performing **zero stores** on the fast path:

```text
  STAMPEDLOCK OPTIMISTIC READ (ZERO WRITES ON FAST PATH)
  ──────────────────────────────────────────────────────
  Reader                              Writer
  ──────                              ──────
  stamp = sl.tryOptimisticRead()      // reads seq stamp
  x = this.x; y = this.y;             // plain loads
       ┌──── concurrent write? ────>  w = sl.writeLock()
       │   (bumps stamp odd->even)    this.x = nx; ...
       ▼                              sl.unlockWrite(w)
  if (!sl.validate(stamp)) {          // load-load fence
    stamp = sl.readLock();            // slow fallback
    try { x = this.x; y = this.y; }
    finally { sl.unlockRead(stamp); }
  }
```

Note that `StampedLock` is **not reentrant** and has no `Condition` support; never call `readLock()` recursively on the same thread. For read-mostly snapshots (routing tables, feature flags), `CopyOnWriteArrayList` or swapping a `volatile` immutable `Config` reference gives managed-runtime **Read-Copy Update (RCU)** where the GC serves as the grace-period detector (kernel RCU lives in [OS Fundamentals Ch 09](../../os-fundamentals/02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md); lock-free reclamation in [Ch 05](../02-lock-free-and-models/05-lock-free-data-structures-and-reclamation.md)).

### 3.5 Exchangers, Futures & Async Continuations

`Exchanger<V>` pairs two threads at a rendezvous to swap references atomically—ideal for double-buffering where a producer fills buffer A while a consumer drains buffer B, exchanging pointers in `O(1)` without per-item queueing.

A **Future/Promise** (`CompletableFuture`, C++26 P2300 `std::execution`) is a one-shot monotonic condvar carrying a payload: a single Compare-And-Swap (CAS) transitions `PENDING → COMPLETED(v) | FAILED(e) | CANCELLED` and drains a Treiber stack of dependent continuations. Its real product is the **happens-before edge** ([Ch 03](03-java-memory-model-and-concurrency-internals.md)) guaranteeing writes before `complete(v)` are visible to `get()`, `join()`, or callbacks.

Watch **which thread executes continuations**—this choice causes silent outages:

```text
  cf.thenApply(f)         -> completer OR caller thread
                             (unpredictable; never block)
  cf.thenApplyAsync(f)    -> ForkJoinPool.commonPool()
                             (cores - 1; starves JVM!)
  cf.thenApplyAsync(f,ex) -> YOUR explicit Executor
                             (the only safe prod form)
```

`ForkJoinPool.commonPool()` defaults to `availableProcessors() − 1` (minimum **1 thread** on a 2-vCPU pod!). Three blocking JDBC calls inside `thenApplyAsync` stall every parallel stream in the JVM. Always pass an explicit `Executor`, wrap unavoidable blocking in `ForkJoinPool.managedBlock`, or run blocking I/O on virtual threads. Note that `get()` throws checked `ExecutionException` while `join()` throws unchecked `CompletionException`. Because orphan futures leak lifetime and exceptions, prefer structured scopes (`StructuredTaskScope`, JEP 533 seventh preview in JDK 27; [Ch 07](../02-lock-free-and-models/07-async-await-event-loops-and-structured-concurrency.md)).

## 4. In Production & Live Inspection

**Real-world systems built on these exact mechanics:**
- **PostgreSQL & HikariCP:** Postgres processes coordinate across shared memory via `condition_variable.c`, using `ConditionVariablePrepareToSleep` to enqueue *before* checking the predicate—closing the lost-wakeup window without pthreads. HikariCP bounds database connections with `ConcurrentBag`, trying a lock-free thread-local handoff before falling back to a `SynchronousQueue` transfer.
- **Apache Kafka & Netty:** Kafka 4.x producers apply exact §3.3 math: `buffer.memory = 32 MiB`, `max.block.ms = 60,000 ms`, `batch.size = 16 KiB`, and `linger.ms = 5 ms` (explicitly raising batch factor `B` to amortize wakeups and syscalls). Netty uses hysteresis (`WriteBufferWaterMark`: 32 KiB low / 64 KiB high) so `Channel.isWritable()` does not oscillate on every write; HTTP/2 (RFC 9113) bounds flow via a 65,535-octet initial window.
- **ThreadPoolExecutor & LMAX Disruptor:** Production services replace `Executors.newFixedThreadPool` with explicit `ThreadPoolExecutor` + bounded `ArrayBlockingQueue(Q_max)` + rejection policy. Disruptor exposes the §3.3 handoff curve directly via pluggable `WaitStrategy` (`BusySpin` at ~264 ns vs `BlockingWaitStrategy` at ~8.7 µs).
- **glibc & Linux kernel:** glibc bug **25847** (filed Apr 2020, fixed in **glibc 2.41**, Feb 2025) was a genuine lost wakeup inside `pthread_cond_signal`—proving why timed waits and predicate loops protect against even libc bugs. Linux `futex_waitv` (5.16+) awaits up to 128 futexes at once, and Linux 6.16+ added Non-Uniform Memory Access (NUMA)-aware task-local futex hash tables to cut cross-socket contention.

**Live inspection commands:**

```bash
# 1. Decode Java wait states (Lost wakeup vs deadlock)
jcmd <pid> Thread.print | grep -A3 -E \
  "Object.wait|WAITING|TIMED_WAITING|parking to wait"

# 2. Measure wakeup & pinning costs via JFR (prod-safe)
jcmd <pid> JFR.start name=coord settings=profile \
  duration=60s filename=/tmp/coord.jfr
jfr print --events jdk.JavaMonitorWait /tmp/coord.jfr
jfr print --events jdk.ThreadPark      /tmp/coord.jfr

# 3. Native futex rate (~125k round-trips/s = 1 core)
perf stat -e 'syscalls:sys_enter_futex' -p <pid> \
  -- sleep 10
```

Thread-dump signature decoder: **`in Object.wait()`** sits on `_WaitSet` waiting for `notify`; **`waiting for monitor entry`** sits on `_EntryList` competing for the lock; **`WAITING (parking)`** with `ConditionObject` or `CountDownLatch.Sync` identifies AQS waiters. All threads stuck in `Object.wait()` at 0% CPU indicates a wrong-waiter `notify()` deadlock; a single `WAITING` worker beside a non-empty queue indicates a lost wakeup. On JDK 24+, inspect `jdk.VirtualThreadPinned` (20 ms threshold). Always export a semaphore-leak gauge alerting below 25% of `S₀`:

```java
Gauge.builder("bulkhead.permits.available",
  permits, Semaphore::availablePermits).register(reg);
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Bug | Prod Symptom | Triage / Fix |
| :--- | :--- | :--- |
| Lost wakeup | 1 worker stops | Check/signal under lock; timed wait |
| `if` not `while` | Rare null/corrupt | Loop predicate; test with `jcstress` |
| `notify` w/ 2 preds | Hang at 0% CPU | Use 2 `Condition`s or `notifyAll()` |
| Nested monitor | `waiting to lock` | Never block while holding outer lock |
| Semaphore leak | Slow decay/days | Always `release()` in `finally`; gauge |
| Latch throw hang | CI/prod timeout | `countDown()` in `finally`; timed wait |
| Swallowed intr. | SIGKILL on stop | Restore `Thread.currentThread().interrupt()` |
| Relative timeout | 10× wait overrun | Track remaining time (`awaitNanos`) |

**Nested monitor lockout (Lister, 1977):** `wait()` releases *only* the lock on the target object/condition, keeping every outer lock held while asleep. A recurring production incident mixes `@Transactional` (holding a DB row lock) or `synchronized` with a blocking HTTP call, `Future.get()`, or connection-pool semaphore acquire. Never invoke blocking or alien code while holding a lock.

**When not to over-optimize:**
- **`synchronized` vs `ReentrantLock`:** Measured ping-pong costs are identical (~13–16 µs). Keep `synchronized` for single-predicate blocks (automatic unlock); move to `ReentrantLock` + `Condition` when you need ≥ 2 predicates, `awaitNanos`, `tryLock`, or fairness.
- **Signalling outside the lock:** Rarely worthwhile—uncontended `cond_signal` costs 4 ns and wait morphing already prevents lock storms, while unlocked signalling invites lost-wakeup regressions.
- **Spinning vs parking:** Never spin unless `waiters ≤ cores` and threads are pinned (e.g., trading hot paths). On shared cloud vCPUs, spinning burns quotas against descheduled peers.
- **Channels & Virtual Threads:** Go channels (`runtime/chan.go`: mutex + buffer + `sendq`/`recvq`) bake in a fixed, bug-free queue predicate at the cost of multi-predicate expressiveness ([Ch 06](../02-lock-free-and-models/06-actors-csp-and-message-passing.md)). With JDK 24+ virtual threads, simple blocking coordination replaces complex reactive callbacks unless you need cross-service streaming backpressure ([Ch 08](../02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md)).

## 6. 60-Second Cheat Sheet

- **One machine, twenty APIs:** Every coordination primitive is `(mutex, predicate, wait queue)`. `wait()` must atomically enqueue and unlock; signalling without holding the lock opens the lost-wakeup race (98.9% failure when widened vs 0% when locked).
- **Mesa law:** Always wait in `while (!pred)`—never `if`—because of bargers, broadcasts, and `EINTR` spurious wakeups. Track remaining time via `awaitNanos` or absolute deadlines.
- **One condition per predicate:** Using `notify()` on a shared `synchronized` wait set with two predicates deadlocks; `notifyAll()` fixes correctness but triggers `O(n)` thundering herds.
- **Semaphores vs mutexes:** Semaphores are stateful (`S = S₀ + V − P ≥ 0`), have no owner, and cannot lose wakeups; use them for bulkheads and virtual-thread concurrency limits, never for mutual exclusion. Always acquire resources *outside* exclusion locks.
- **Size queues with Little's Law:** `Q_max = λ · (T_budget − S)`. Capacity amortizes ~8.7 µs wakeups (`ArrayBlockingQueue(1)` 13 µs vs `ArrayBlockingQueue(1024)` 307 ns, 43× faster), bounded above by tail-latency SLOs.
- **Latches vs barriers vs optimistic reads:** Latches are one-shot and monotonic; reuse needs sense-reversing barriers (`Phaser` beats `CyclicBarrier` 40–50×, watch BSP straggler amplification `μ + σ·√(2·ln n)`); `StampedLock` eliminates reader cache-line bouncing via zero-write optimistic reads.
- **Production hygiene:** Always pass an explicit `Executor` to `CompletableFuture.*Async`, put `release()`/`countDown()` in `finally`, restore the interrupt flag on `InterruptedException`, and verify concurrency invariants under `jcstress` ([Ch 10](../03-data-parallelism-and-testing/10-testing-and-debugging-concurrent-code.md)).

← [01. Concurrency, Races & Locks](01-concurrency-parallelism-races-and-locks.md) · [Index](../README.md) · Next: [03. The Java Memory Model →](03-java-memory-model-and-concurrency-internals.md)
