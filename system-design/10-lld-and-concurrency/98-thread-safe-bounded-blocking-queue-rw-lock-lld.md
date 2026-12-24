# Design a Thread-Safe Bounded Blocking Queue & Custom Reader-Writer Lock

> **Target Context:** Systems Coding & Concurrency (Rubrik, Goldman Sachs, Salesforce, Adobe)

---

## 1. Problem Overview & Core Concurrency Tensions

Low-level concurrency primitives are the bedrock of high-throughput runtime engines—from Rubrik's parallel backup/deduplication pipelines and Goldman Sachs' low-latency order-matching rings to Salesforce and Adobe's in-memory metadata caches and worker pools. Building a **Thread-Safe Bounded Blocking Queue** (producer-consumer backpressure) and a **Custom Reader-Writer Lock** (high-concurrency read sharing with exclusive writes) from scratch tests whether an engineer truly understands memory visibility, monitor semantics, fairness, and hardware cache mechanics—not just library APIs.

Three core engineering tensions govern both primitives:

1. **Safety (Mutual Exclusion & Visibility) vs. Liveness (Deadlock & Starvation):** Guarding shared state prevents data races, yet naive locking triggers lost-signal deadlocks, lock-upgrade deadlocks, or indefinite writer/reader starvation under skewed workloads.
2. **Throughput vs. Fairness:** Allowing newly arriving threads to "barge" ahead of parked waiters maximizes throughput by keeping hot cache lines on active cores, whereas strict FIFO queuing guarantees bounded tail latency at the cost of extra context switches.
3. **Lock Granularity vs. Hardware Cache Coherence:** Splitting locks or going lock-free with CAS removes mutex serialization, but if independent `head` and `tail` counters share a single **64-byte CPU cache line**, MESI cache-line invalidations ("false sharing") collapse multi-core scaling.

---

## 2. Requirements & Behavioral Contract

### Functional Requirements
- **Part A — Bounded Blocking Queue (`BoundedQueue<E>`):**
  1. Fixed capacity `N > 0` allocated upfront; reject `null` elements.
  2. Blocking `put(E item)` (blocks when full) and `take()` (blocks when empty).
  3. Timed `offer(E item, long timeout, TimeUnit unit)` and `poll(long timeout, TimeUnit unit)` returning `false` / `null` upon deadline expiration.
  4. Interruptible blocking waits and graceful `close()` (poisoning/draining).
- **Part B — Custom Reader-Writer Lock (`CustomReadWriteLock`):**
  1. Concurrent shared read access (`lockRead`/`unlockRead`) when no writer holds or blocks the lock; mutually exclusive write access (`lockWrite`/`unlockWrite`).
  2. Starvation-free scheduling (neither continuous readers nor writers starve).
  3. **Reentrancy** for both readers and writers, plus atomic **Lock Downgrading** (`Write -> Read`).
  4. Safe rejection of **Lock Upgrading** (`Read -> Write`) and strict ownership enforcement (`IllegalMonitorStateException` on unbalanced unlocks).

### Non-Functional Requirements & Concurrency Guarantees
| Dimension | Guarantee / Constraint |
| :--- | :--- |
| **Thread Safety** | Linearizable operations; zero torn reads, lost updates, or race conditions under arbitrary thread interleavings. |
| **Memory Visibility** | Strict **Java Memory Model (JMM) happens-before** edge from producer `put` -> consumer `take`, and from `unlockWrite` -> subsequent `lockRead` / `lockWrite`. |
| **Liveness** | Zero lost-signal deadlocks; zero starvation under fair mode; bounded wakeups (avoid thundering herd where possible). |
| **Interruptibility** | Blocked threads respond promptly to `Thread.interrupt()` without corrupting queue/lock invariants or swallowing signals. |
| **Resource Hygiene** | Zero memory leaks: null out dequeued array slots (GC reachability) and clean up `ThreadLocal` hold entries when hold count reaches `0`. |

### Out of Scope
- Distributed queues/locks across network nodes (Kafka, ZooKeeper/etcd).
- Unbounded queues or lock-free dynamic memory reclamation (Hazard Pointers / Epoch-Based Reclamation in C++).
- OS kernel futex / spin-then-park scheduler internals (`LockSupport` / pthread internals are treated as our lowest OS boundary).

---

## 3. Core Entities, Interfaces & Class Architecture

Both primitives follow clean interface segregation so callers depend on contracts while implementations can swap between monitor-based, lock-split, or lock-free strategies.

```text
+-----------------------------------+   +-----------------------------------+
|     <<interface>>                 |   |     <<interface>>                 |
|     BoundedQueue<E>               |   |     CustomReadWriteLock           |
+-----------------------------------+   +-----------------------------------+
| + put(item: E): void              |   | + lockRead(): void                |
| + take(): E                       |   | + unlockRead(): void              |
| + offer(item, time, unit): bool   |   | + lockWrite(): void               |
| + poll(time, unit): E             |   | + unlockWrite(): void             |
| + close(): void                   |   | + activeReaders(): int            |
+-----------------^-----------------+   +-----------------^-----------------+
                  | implements                            | implements
+-----------------+-----------------+   +-----------------+-----------------+
|    BoundedBlockingQueue<E>        |   |    FairReentrantReadWriteLock     |
+-----------------------------------+   +-----------------------------------+
| - items: Object[] (Ring Buffer)   |   | - lock: ReentrantLock             |
| - head, tail, count: int          |   | - waitQueue: Deque<WaitNode>      |
| - closed: boolean                 |   | - activeReaders: int              |
| - lock: ReentrantLock             |   | - writerThread: Thread            |
| - notFull, notEmpty: Condition    |   | - writeHoldCount: int             |
+-----------------------------------+   | - readHolds: ThreadLocal<Integer> |
                                        +-----------------+-----------------+
                                                          | owns 0..*
                                        +-----------------v-----------------+
                                        |        WaitNode (private)         |
                                        +-----------------------------------+
                                        | - mode: Mode { READ, WRITE }      |
                                        | - owner: Thread                   |
                                        | - cond: Condition (per-waiter)    |
                                        | - granted: boolean                |
                                        +-----------------------------------+
```

### Design Patterns Applied
| Pattern | Where Used | Why It Matters |
| :--- | :--- | :--- |
| **Monitor Object + Guarded Suspension** | Queue `put`/`take`, RWLock `lockRead`/`lockWrite` | Atomically combines mutual exclusion with predicate waiting (`while (!predicate) await()`). |
| **Condition Queue Partitioning** | Queue `notFull` vs. `notEmpty`; RWLock per-`WaitNode` `Condition` | Separates waiter classes so `signal()` wakes the exact right thread class—eliminating lost signals and thundering herds. |
| **Lock Splitting** | Two-Lock Queue (`putLock` + `takeLock`) | Decouples producer and consumer critical sections to double parallel throughput under contention. |
| **Cache-Line Padding (`@Contended`)** | Lock-Free Ring Buffer (`head` / `tail`) | Isolates hot write indices onto separate 64-byte L1 cache lines to prevent MESI false sharing. |
| **Bit-Packed State Machine** | AQS-style `AtomicInteger` RWLock | Packs reader count (high 16 bits) + writer count (low 16 bits) into one 32-bit word for single-CAS transitions. |

---

## 4. Part A Deep Dive: Thread-Safe Bounded Blocking Queue

### 4.1 Circular Ring Buffer Mechanics
A bounded queue maps naturally onto a fixed-size **circular array** (`Object[] items`) with two wrap-around cursors (`head` for dequeue, `tail` for enqueue) and an explicit `count` (avoiding the classic `head == tail` empty-vs-full ambiguity):

- **Wrap-Around Arithmetic:** Incrementing with `if (++idx == capacity) idx = 0;` avoids expensive integer division (`%`), or if capacity is forced to a power of 2 ($2^k$), `idx = (idx + 1) & (capacity - 1)` compiles to a single CPU bitwise `AND` instruction.
- **GC Reachability (Anti-Loitering):** Upon `dequeue()`, you **must** execute `items[head] = null;`. Without nulling, the array retains strong references to already-consumed payloads until `tail` wraps all the way around—causing insidious memory leaks when items are large buffers.
- **Spatial Locality:** Contiguous array slots prefetch cleanly into CPU L1/L2 cache, unlike linked nodes that scatter across the heap and trigger GC allocation pressure on every `put()`.

### 4.2 Concurrency Architectures: Single-Lock vs. Two-Lock vs. Lock-Free CAS
Choosing the synchronization strategy is the centerpiece of any systems concurrency interview. Each step up the ladder trades code simplicity for multi-core throughput:

| Approach | Mechanics | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **1. Single Lock + Dual Conditions** (`ArrayBlockingQueue`) | One `ReentrantLock` with `notFull` and `notEmpty` `Condition` queues guarding a ring buffer. | Simple, zero per-item allocation, exact `size()`, strong fairness option. | Producers and consumers serialize on the same lock; cache-line bouncing under high core counts. | **Interview Baseline** & moderate contention (<100K ops/s). |
| **2. Two-Lock Queue** (`LinkedBlockingQueue`) | Separate `putLock` (guards `tail`) and `takeLock` (guards `head`) bridged by `AtomicInteger count` + dummy sentinel node. | Producers & consumers run **in parallel**; ~2x throughput under contention; uses cascading signals (`if (c+1 < cap) notFull.signal()`). | Per-node heap allocation (GC churn); `drainTo`/bulk ops require acquiring both locks in fixed order (`putLock` then `takeLock`). | General high-concurrency JVM workloads (thread pools). |
| **3. Lock-Free CAS Ring Buffer** (Vyukov MPMC / LMAX Disruptor) | Power-of-2 array of sequence-stamped cells; threads claim `head`/`tail` via `CAS` / `getAndIncrement` with **64-byte cache-line padding**. | Sub-microsecond p99 latency, zero OS mutex parks, 10M–50M+ ops/sec. | Burns CPU on spin-wait; complex memory ordering (`acquire`/`release`); preempted producer can stall consumer at its sequence slot. | Ultra-low-latency trading (Goldman Sachs), telemetry rings. |

#### Memory Layout & Cache-Line False Sharing (Why Padding Matters)
Modern x86-64/ARM64 CPUs transfer memory between L1 caches in **64-byte cache lines** using the MESI coherence protocol. Even if Producer Core 1 only writes `tail` (8 bytes) and Consumer Core 2 only writes `head` (8 bytes), placing them adjacent in memory forces both cores to constantly invalidate each other's L1 cache line—turning parallel code slower than a single thread:

```text
UNPADDED (False Sharing — MESI Ping-Pong on Every Enqueue/Dequeue):
+------------------------------------------------------------------------+
| Cache Line 0 (64 bytes): [ head (8B) | tail (8B) | count (4B) | ... ]  |
+------------------------------------------------------------------------+
     ^ Core 1 writes tail -> INVALIDATES Core 2's cache line!
     ^ Core 2 writes head -> INVALIDATES Core 1's cache line!

PADDED (@Contended / 7x long padding — Zero False Sharing):
+------------------------------------------------------------------------+
| Line 0 (64B): [ p1..p7 (56B) | head (8B)                             ] |
+------------------------------------------------------------------------+
| Line 1 (64B): [ p1..p7 (56B) | tail (8B)                             ] |
+------------------------------------------------------------------------+
| Ring Buffer:  [ Cell 0 (seq,val) | Cell 1 (seq,val) | ... | Cell N-1 ] |
+------------------------------------------------------------------------+
```

> **Vyukov MPMC Lock-Free Slot Protocol:** Each ring cell stores a `volatile long sequence` initialized to its index `i`. A producer loads `pos = tail`, checks `cell.seq == pos`, CASes `tail` to `pos + 1`, writes `cell.val`, and publishes `cell.seq = pos + 1` (release store). A consumer checks `cell.seq == pos + 1`, CASes `head` to `pos + 1`, reads `cell.val`, and resets `cell.seq = pos + capacity` so the next lap's producer can reuse the slot—solving wrap-around races and the ABA problem simultaneously.

### 4.3 Monitor Invariants: Spurious Wakeups, `signal()` vs. `signalAll()`, & Lost-Signal Deadlock

#### 1. Why `while` Loop (Never `if`)?
Java and POSIX implement **Mesa-style monitors** (not Hoare monitors): signaling a thread moves it from the condition queue to the lock entry queue, *not* directly onto the CPU. Between `signal()` and the waiter re-acquiring the lock:
- Another thread may "barge" in, acquire the lock first, and consume the slot (**stolen wakeup**).
- The OS kernel (`futex` / `pthread_cond_wait`) is legally permitted to return from `await()` without any signal (**spurious wakeup**).

Therefore, the invariant predicate **must** always be re-checked in a `while` loop.

#### 2. Why Single-Condition `notify()` Causes Lost-Signal Deadlock
A classic interview trap is implementing a bounded queue with `synchronized`, `wait()`, and `notify()` (which share **one** monitor wait-set for both producers and consumers). Watch a capacity-1 queue deadlock permanently:

```text
Capacity = 1, Queue = [X] (FULL). Waiting set = { P1, P2 }
-------------------------------------------------------------------------
Step 1: C1 calls take() -> dequeues X (Queue=[], EMPTY).
        C1 calls notify() -> JVM wakes P1 (good). C1 leaves.
Step 2: C1 calls take() again BEFORE P1 acquires lock -> Queue EMPTY!
        C1 calls wait(). Waiting set = { P2, C1 }.
Step 3: P1 acquires lock -> enqueues Y (Queue=[Y], FULL).
        P1 calls notify() -> JVM picks P2 (WRONG CLASS!) instead of C1!
Step 4: P2 wakes, sees Queue FULL -> calls wait().
        Now Queue=[Y], P1 leaves (or blocks on next put),
        Waiting set = { C1, P2 } -> TOTAL DEADLOCK!
```

- **Fix with `synchronized`:** Must use `notifyAll()`, waking *every* blocked producer and consumer (O(N) thundering herd).
- **Superior Fix (`ReentrantLock` + Dual Conditions):** Partition waiters into `notFull` (producers only) and `notEmpty` (consumers only). `enqueue()` calls `notEmpty.signal()` (guaranteed to wake a consumer); `dequeue()` calls `notFull.signal()` (guaranteed to wake a producer)—both **deadlock-free** and **O(1)**.

#### 3. Timed Operations & Interruptibility
- Always compute remaining time using **`System.nanoTime()`** (monotonic clock) via `nanos = condition.awaitNanos(nanos)`. Never use `System.currentTimeMillis()`, which jumps backwards/forwards on NTP adjustments.
- Use **`lock.lockInterruptibly()`** so a thread blocked waiting to acquire the mutex itself can still be cancelled cleanly.
- **Interrupt-Eats-Signal Hazard:** If Thread A is signaled on `notFull` AND interrupted before returning from `await()`, it throws `InterruptedException` without enqueuing—consuming the signal meant for another waiting producer! Always propagate `notFull.signal()` inside `catch (InterruptedException e)` if the predicate is still satisfied.

### 4.4 Production-Ready Java Skeleton: `BoundedBlockingQueue<E>`

```java
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public final class BoundedBlockingQueue<E> {
    private final Object[] items;
    private int head = 0, tail = 0, count = 0;
    private boolean closed = false;

    private final ReentrantLock lock;
    private final Condition notFull;
    private final Condition notEmpty;

    public BoundedBlockingQueue(int capacity, boolean fair) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity <= 0");
        this.items = new Object[capacity];
        this.lock = new ReentrantLock(fair);
        this.notFull = lock.newCondition();
        this.notEmpty = lock.newCondition();
    }

    public void put(E item) throws InterruptedException {
        Objects.requireNonNull(item, "null items not permitted");
        lock.lockInterruptibly();
        try {
            try {
                while (count == items.length && !closed) {
                    notFull.await();
                }
            } catch (InterruptedException e) {
                if (count < items.length && !closed) notFull.signal();
                throw e;
            }
            if (closed) throw new IllegalStateException("Queue is closed");
            enqueue(item);
        } finally {
            lock.unlock();
        }
    }

    public boolean offer(E item, long timeout, TimeUnit unit)
            throws InterruptedException {
        Objects.requireNonNull(item, "null items not permitted");
        long nanos = unit.toNanos(timeout);
        lock.lockInterruptibly();
        try {
            try {
                while (count == items.length && !closed) {
                    if (nanos <= 0L) return false;
                    nanos = notFull.awaitNanos(nanos);
                }
            } catch (InterruptedException e) {
                if (count < items.length && !closed) notFull.signal();
                throw e;
            }
            if (closed) throw new IllegalStateException("Queue is closed");
            enqueue(item);
            return true;
        } finally {
            lock.unlock();
        }
    }

    public E take() throws InterruptedException {
        lock.lockInterruptibly();
        try {
            try {
                while (count == 0 && !closed) {
                    notEmpty.await();
                }
            } catch (InterruptedException e) {
                if (count > 0 && !closed) notEmpty.signal();
                throw e;
            }
            if (count == 0) return null; // Closed & fully drained (EOF)
            return dequeue();
        } finally {
            lock.unlock();
        }
    }

    public E poll(long timeout, TimeUnit unit) throws InterruptedException {
        long nanos = unit.toNanos(timeout);
        lock.lockInterruptibly();
        try {
            try {
                while (count == 0 && !closed) {
                    if (nanos <= 0L) return null;
                    nanos = notEmpty.awaitNanos(nanos);
                }
            } catch (InterruptedException e) {
                if (count > 0 && !closed) notEmpty.signal();
                throw e;
            }
            if (count == 0) return null;
            return dequeue();
        } finally {
            lock.unlock();
        }
    }

    /** Graceful shutdown: rejects new puts; lets consumers drain remaining. */
    public void close() {
        lock.lock();
        try {
            closed = true;
            notFull.signalAll();
            notEmpty.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private void enqueue(E item) {
        items[tail] = item;
        if (++tail == items.length) tail = 0;
        count++;
        notEmpty.signal();
    }

    @SuppressWarnings("unchecked")
    private E dequeue() {
        E item = (E) items[head];
        items[head] = null; // Critical: prevent GC loitering
        if (++head == items.length) head = 0;
        count--;
        notFull.signal();
        return item;
    }
}
```

---

## 5. Part B Deep Dive: Custom Reader-Writer Lock from Scratch

### 5.1 Scheduling Policies & Starvation Analysis
In read-heavy workloads (e.g., 95% reads on a routing table or metadata index, 5% config updates), a standard mutex needlessly serializes readers. However, the scheduling policy you pick between readers and writers dictates whether starvation occurs:

| Policy | Admission Rule | Pros | Cons / Failure Mode | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **1. Reader-Preference** | New reader enters immediately whenever `activeWriters == 0`, ignoring waiting writers. | Max read throughput; trivial 10-line implementation. | **Writer Starvation!** Under continuous overlapping reads (`activeReaders` never hits `0`), a writer waits forever. | Almost never in production (toy/rare read-only bursts). |
| **2. Writer-Preference** | New reader blocks if `activeWriters > 0` OR `waitingWriters > 0`. | Bounded latency for writers; keeps state fresh quickly. | **Reader Starvation!** Continuous stream of writers locks out all readers indefinitely. | Write-critical caches with rare burst writes. |
| **3. Fair FIFO / Phase-Fair Queue** | Explicit FIFO `waitQueue`; new arrivals enqueue behind any waiting opposite-mode thread. Consecutive leading `READ` nodes batch-wake together. | **Zero starvation** for both readers and writers; predictable p99 latency; preserves parallel read phases. | Slight throughput hit vs. barging due to strict handoff serialization. | **Chosen Approach** for general production & interviews. |

#### Fair FIFO Queue & Phase-Fair Batching Walkthrough
Watch how our explicit `waitQueue` eliminates both writer and reader starvation while still letting adjacent queued readers execute concurrently:

```text
Active: [R1] (activeReaders=1)
waitQueue: HEAD -> [W1] -> [R2] -> [R3] -> [W2] <- TAIL

1. R1 calls lockRead() (REENTRANT): bypasses queue! activeReaders=2.
2. R4 arrives (NEW): queue non-empty -> appends after W2. (W1 not starved!)
3. R1 unlocks twice -> activeReaders hits 0 -> dispatchWaiters():
   Pops W1, sets writerThread=W1, signals W1.cond ONLY.
4. W1 finishes -> unlockWrite() -> writerThread=null -> dispatchWaiters():
   Head is R2 (READ)! Batch-pops ALL consecutive leading READs [R2, R3],
   sets activeReaders=2, signals R2.cond & R3.cond. Stops at W2!
5. R2 & R3 run in parallel -> last to unlock wakes W2. (R4 waits behind W2.)
```

### 5.2 Reentrancy, Lock Downgrading & Why Lock Upgrading Deadlocks

1. **Per-Thread Reentrancy Tracking:**
   - **Writer reentrancy:** Store `Thread writerThread` + `int writeHoldCount`. If `writerThread == Thread.currentThread()`, simply increment `writeHoldCount++`.
   - **Reader reentrancy:** Track each thread's hold count in `ThreadLocal<Integer> readHolds` (removing the entry when count hits `0` to prevent thread-pool memory leaks). **Crucial Rule:** A thread that *already* holds a read lock (`holds > 0`) **must bypass `waitQueue`** on reentrant `lockRead()`; otherwise, if a writer is queued ahead of it, the reader blocks waiting for the writer while the writer waits for the reader to release—instant deadlock!
2. **Lock Downgrading (`Write -> Read`) — SAFE & SUPPORTED:**
   - A thread holding the write lock calls `lockRead()` *before* calling `unlockWrite()`. Because it already holds exclusive ownership, `lockRead()` succeeds immediately (`activeReaders++`, `readHolds++`). When `unlockWrite()` runs, `writerThread` clears, keeping `activeReaders >= 1` so no other writer can sneak in and mutate state between the write and subsequent read (atomic handoff!). Even better, any consecutive queued `READ` waiters can immediately join the downgraded reader.
3. **Lock Upgrading (`Read -> Write`) — DEADLOCK HAZARD:**
   - Never allow silent read-to-write upgrading. Trace two threads `T1` and `T2`:

```text
T1: lockRead() [OK, activeReaders=1]
T2: lockRead() [OK, activeReaders=2]
T1: lockWrite() -> waits for activeReaders to drop to 1 (waits for T2)
T2: lockWrite() -> waits for activeReaders to drop to 1 (waits for T1)
==> CLASSIC CIRCULAR WAIT DEADLOCK! Neither thread ever releases read lock.
```

   - **Clean Design Choice:** Detect `readHolds > 0 && writerThread != current` inside `lockWrite()` and **fail fast** with `IllegalStateException` (or require explicit release-then-reacquire with optimistic version re-check).

### 5.3 Condition-Based vs. 32-Bit Atomic Bit-Packed State (AQS Style)
In interviews, writing a `ReentrantLock` + `Condition` implementation is cleanest, fastest to verify, and easiest to reason about. However, knowing how Java's `ReentrantReadWriteLock` (`AbstractQueuedSynchronizer`) packs both counts into a **single 32-bit `AtomicInteger`** is a major differentiator:

```text
32-bit AtomicInteger `state` (AQS Bit-Packed Representation):
+------------------------------------+------------------------------------+
|  Bits 31..16 (High 16 bits)        |  Bits 15..0 (Low 16 bits)          |
|  SHARED / READ HOLD COUNT          |  EXCLUSIVE / WRITE HOLD COUNT      |
|  Max: 65,535 (0xFFFF)              |  Max: 65,535 (0xFFFF)              |
+------------------------------------+------------------------------------+
  sharedCount(c)    = c >>> 16           exclusiveCount(c) = c & 0xFFFF
  Acquire Read CAS  = CAS(c, c + (1 << 16))   [only if (c & 0xFFFF) == 0]
  Acquire Write CAS = CAS(c, c + 1)           [only if c == 0]
```

| Dimension | `ReentrantLock` + `Condition` (Monitor) | `AtomicInteger` Bit-Packing + CLH Queue (AQS) |
| :--- | :--- | :--- |
| **Uncontended Fast Path** | Acquires internal mutex on every `lockRead()`/`unlockRead()`. | Single lock-free `CAS` on `state` (`c + 65536`); zero mutex acquisition! |
| **Waiter Parking** | Managed by `Condition.await()` / `signal()`. | Explicit lock-free CLH FIFO queue + `LockSupport.park()` / `unpark()`. |
| **Complexity & Interview Fit** | ~85 lines, crystal-clear invariants, easy to prove deadlock-free live. | ~600+ lines of subtle CAS/park races; great to explain conceptually after coding the monitor version. |

### 5.4 Production-Ready Java Skeleton: `FairReentrantReadWriteLock`

```java
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public final class FairReentrantReadWriteLock {
    private enum Mode { READ, WRITE }

    private static final class WaitNode {
        final Mode mode;
        final Thread owner;
        final Condition cond;
        boolean granted = false;

        WaitNode(Mode mode, Thread owner, Condition cond) {
            this.mode = mode;
            this.owner = owner;
            this.cond = cond;
        }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final Deque<WaitNode> waitQueue = new ArrayDeque<>();
    private final ThreadLocal<Integer> readHolds = new ThreadLocal<>();

    private int activeReaders = 0;      // Total active read holds across threads
    private Thread writerThread = null; // Current exclusive owner
    private int writeHoldCount = 0;

    public void lockRead() throws InterruptedException {
        Thread current = Thread.currentThread();
        lock.lockInterruptibly();
        try {
            Integer holds = readHolds.get();
            int currentHolds = (holds == null) ? 0 : holds;

            // 1. Reentrant read OR Lock Downgrading (Write -> Read) bypasses queue
            if (currentHolds > 0 || writerThread == current) {
                activeReaders++;
                readHolds.set(currentHolds + 1);
                return;
            }
            // 2. Uncontended fast path: no active writer and no queued waiters
            if (writerThread == null && waitQueue.isEmpty()) {
                activeReaders++;
                readHolds.set(1);
                return;
            }
            // 3. Fair FIFO wait (prevents writer starvation)
            WaitNode node = new WaitNode(Mode.READ, current, lock.newCondition());
            waitQueue.addLast(node);
            try {
                while (!node.granted) {
                    node.cond.await();
                }
            } catch (InterruptedException e) {
                if (node.granted) {
                    // Grant already incremented activeReaders; release cleanly
                    if (--activeReaders == 0) dispatchWaiters();
                } else {
                    waitQueue.remove(node);
                    dispatchWaiters();
                }
                throw e;
            }
            readHolds.set(1);
        } finally {
            lock.unlock();
        }
    }

    public void unlockRead() {
        lock.lock();
        try {
            Integer holds = readHolds.get();
            if (holds == null || holds == 0) {
                throw new IllegalMonitorStateException("No read lock held");
            }
            if (holds == 1) readHolds.remove(); // Prevent ThreadLocal leak
            else readHolds.set(holds - 1);

            if (--activeReaders == 0) {
                dispatchWaiters();
            }
        } finally {
            lock.unlock();
        }
    }

    public void lockWrite() throws InterruptedException {
        Thread current = Thread.currentThread();
        lock.lockInterruptibly();
        try {
            // 1. Reentrant write
            if (writerThread == current) {
                writeHoldCount++;
                return;
            }
            // 2. Reject Lock Upgrading (Read -> Write) to prevent deadlock
            Integer holds = readHolds.get();
            if (holds != null && holds > 0) {
                throw new IllegalStateException(
                    "Lock upgrade (Read -> Write) disallowed: deadlock risk");
            }
            // 3. Uncontended fast path
            if (writerThread == null && activeReaders == 0 && waitQueue.isEmpty()) {
                writerThread = current;
                writeHoldCount = 1;
                return;
            }
            // 4. Fair FIFO wait
            WaitNode node = new WaitNode(Mode.WRITE, current, lock.newCondition());
            waitQueue.addLast(node);
            try {
                while (!node.granted) {
                    node.cond.await();
                }
            } catch (InterruptedException e) {
                if (node.granted) {
                    writerThread = null;
                    writeHoldCount = 0;
                    dispatchWaiters();
                } else {
                    waitQueue.remove(node);
                    dispatchWaiters();
                }
                throw e;
            }
        } finally {
            lock.unlock();
        }
    }

    public void unlockWrite() {
        lock.lock();
        try {
            if (writerThread != Thread.currentThread()) {
                throw new IllegalMonitorStateException("No write lock held");
            }
            if (--writeHoldCount == 0) {
                writerThread = null;
                dispatchWaiters();
            }
        } finally {
            lock.unlock();
        }
    }

    /** Caller must hold `lock`. Transfers ownership atomically to prevent barging. */
    private void dispatchWaiters() {
        if (writerThread != null || waitQueue.isEmpty()) return;

        WaitNode head = waitQueue.peekFirst();
        if (head.mode == Mode.WRITE) {
            if (activeReaders == 0) {
                waitQueue.pollFirst();
                writerThread = head.owner;
                writeHoldCount = 1;
                head.granted = true;
                head.cond.signal();
            }
        } else {
            // Phase-fair: wake ALL consecutive leading readers concurrently
            while (!waitQueue.isEmpty() && waitQueue.peekFirst().mode == Mode.READ) {
                WaitNode r = waitQueue.pollFirst();
                activeReaders++;
                r.granted = true;
                r.cond.signal();
            }
        }
    }
}
```

---

## 6. Edge Cases, Memory-Model Traps & Failure Modes

| Hazard | What Breaks Naively | Hardened Safeguard |
| :--- | :--- | :--- |
| **Cancelled Head Writer Blocks Trailing Readers** | In `waitQueue = [W1, R2, R3]` with `R1` active, if `W1` is interrupted and removed without calling `dispatchWaiters()`, `R2` and `R3` hang forever. | Always invoke `dispatchWaiters()` in the `catch (InterruptedException)` block after removing a cancelled node. |
| **Interrupt-After-Signal Race** | A waiter receives `signal()` (or `node.granted = true`) simultaneously with `interrupt()`, throws `InterruptedException`, and silently drops the ownership/signal. | Check state under the re-acquired lock inside `catch`: forward `signal()` (Queue) or release the granted slot & call `dispatchWaiters()` (RWLock). |
| **Queue Poisoning / Shutdown Hang** | Consumers block forever on `take()` after producers stop. A single "poison pill" sentinel fails with multiple consumers unless you enqueue `M` pills (one per consumer). | Prefer an explicit `closed` flag + `signalAll()` on both conditions so all producers fail fast and all consumers drain remaining items cleanly before returning `null`. |
| **Memory Visibility & Safe Publication** | Passing a mutable POJO from producer to consumer without a happens-before edge lets the consumer see partially constructed fields (CPU store-buffer reordering). | `ReentrantLock.unlock()` happens-before subsequent `lock()`; in lock-free rings, pair a **release store** (`VarHandle.setRelease`) on cell `sequence` with an **acquire load** (`getAcquire`). |
| **`ThreadLocal` Memory Leak** | Leaving `readHolds.set(0)` in long-lived worker thread pools retains entries forever across tasks. | Always call `readHolds.remove()` when a thread's hold count drops from `1` to `0`. |
| **False Sharing on Shared Counters** | Adjacent `head`/`tail` fields or `activeReaders` counter ping-pong L1 cache lines across cores under heavy read/write contention. | Pad hot fields to 64 bytes (`@jdk.internal.vm.annotation.Contended` or 7 dummy `long`s) and use per-CPU striped counters for read-mostly locks. |

---

## 7. Interviewer Curveballs & Follow-Up Drills

**Q1: In your `BoundedBlockingQueue`, why do you re-signal inside `catch (InterruptedException e)`?**
> Because `Condition.await()` can be signaled by another thread and interrupted at virtually the same instant. Java re-acquires the lock and throws `InterruptedException` rather than returning normally. Without forwarding `notFull.signal()` (when `count < items.length`), that single wakeup token is lost, potentially leaving another waiting producer permanently stuck even though space is available.

**Q2: Why does Java's `ArrayBlockingQueue` use a single lock whereas `LinkedBlockingQueue` uses two locks (`putLock` and `takeLock`)?**
> In a circular array, `put()` and `take()` can mutate adjacent indices and require maintaining exact array wrap-around invariants, making dual-lock coordination tricky without per-slot flags. In a linked list with a **dummy sentinel head node**, `head` and `tail` never touch the same node when `count >= 1`, letting `putLock` and `takeLock` run concurrently bridged only by an `AtomicInteger count` (with cascading `signal()` to avoid acquiring the opposite lock on every op).

**Q3: How does Java's `StampedLock` outperform `ReentrantReadWriteLock` on read-heavy workloads, and what are its pitfalls?**
> Even in AQS `ReentrantReadWriteLock`, every `lockRead()` executes an atomic CAS on the shared `state` word, causing L1 cache-line contention across 32+ reader cores. `StampedLock.tryOptimisticRead()` performs **zero atomic writes**—it reads a volatile stamp, copies fields locally, and validates `validate(stamp)` (using a load-load fence) to verify no writer intervened, falling back to a real read lock only on conflict. The catch: `StampedLock` is **not reentrant** (self-deadlocks!) and does not support `Condition`s.

**Q4: `ThreadLocal.get()` adds overhead on every `lockRead()`/`unlockRead()`. How does Doug Lea optimize this in `java.util.concurrent.locks.ReentrantReadWriteLock`?**
> AQS maintains two fast-path fields directly on the lock object: `firstReader` + `firstReaderHoldCount` (zero `ThreadLocal` lookup when a single reader is active) and `cachedHoldCounter` (caches the last reader thread's `HoldCounter` object). Only when multiple distinct threads hold overlapping read locks simultaneously does it fall back to `ThreadLocal`.

**Q5: Why is `System.currentTimeMillis()` dangerous for implementing timed `offer(timeout)` / `poll(timeout)`?**
> `currentTimeMillis()` reads wall-clock time, which can jump backwards (e.g., NTP clock slew or DST/VM clock sync), causing a 50ms timeout to block for minutes, or jump forwards, causing spurious premature timeouts. Always use `System.nanoTime()` (or `Condition.awaitNanos(nanos)`), which uses the OS monotonic clock (`CLOCK_MONOTONIC`).

**Q6: In a Lock-Free MPMC Ring Buffer (Vyukov / LMAX Disruptor), what happens if a producer claims slot `k` via `CAS` and is immediately preempted by a GC pause before writing the item?**
> The ring buffer is **lock-free, not wait-free**: consumers reaching sequence `k` see `cell.sequence == k` (not yet `k + 1`) and must spin/yield until that producer resumes and publishes `k + 1`—creating head-of-line stalling (the "slow producer" problem). Production systems like Disruptor mitigate this with dedicated CPU pinning, off-heap/zero-GC pre-allocated event objects, and adaptive `WaitStrategy` (busy-spin -> yield -> `LockSupport.parkNanos`).

---

## 8. 30-Second Quick-Recall Cheat Sheet

| Dimension | Bounded Blocking Queue | Custom Reader-Writer Lock |
| :--- | :--- | :--- |
| **Core Data Structure** | Circular Ring Buffer `Object[]` + `head`/`tail`/`count` (null slot on `dequeue` for GC). | Guard mutex + FIFO `Deque<WaitNode>` (per-waiter `Condition`) + `ThreadLocal<Integer>` read holds. |
| **Primary Invariant** | Always re-check `count == cap` / `count == 0` in a **`while` loop** (Mesa spurious/stolen wakeups). | Mutual exclusion: `writeHoldCount > 0 ==> activeReaders == 0` (except downgrading owner). |
| **Deadlock Traps** | Single-condition `notify()` causes **lost-signal deadlock** -> use dual conditions (`notFull`, `notEmpty`). | **Lock Upgrading (`Read -> Write`)** deadlocks 2 readers -> fail fast; **Reentrant Read** must bypass `waitQueue`. |
| **Starvation Fix** | Fair `ReentrantLock(true)` (FIFO entry) vs. non-fair barging (higher throughput). | **Fair FIFO / Phase-Fair Queue**: enqueue behind waiting opposite mode; batch-wake consecutive leading readers. |
| **High-Scale Upgrade** | Two-Lock Queue (`putLock`/`takeLock` + `AtomicInteger`) or **Vyukov/Disruptor Lock-Free Ring** + 64B `@Contended` padding. | **AQS 32-bit `AtomicInteger`** (high-16 read / low-16 write) + CLH queue, or **`StampedLock`** optimistic reads. |
| **Interrupt & Timing** | `lockInterruptibly()`, `awaitNanos()` (`CLOCK_MONOTONIC`), re-signal in `catch (InterruptedException)`. | Clean up `waitQueue` or release already-granted ownership + call `dispatchWaiters()` on interrupt. |
