# Design a Thread-Safe In-Memory LRU / LFU Cache with TTL & Eviction Policies

> **Target Context:** Concurrency & LLD (Goldman Sachs, Adobe, Salesforce, Walmart, Apple, Databricks)

---

## 1. Problem Overview & Core Concurrency Tensions

An in-memory cache sits directly on the hottest path of low-latency backend services—pricing engines, feature-flag stores, auth session validators, and query planners—serving millions of lookups per second in sub-microsecond latency while strictly bounding heap usage. A single-threaded LRU cache is a 40-line LeetCode exercise; turning it into a production, multi-core, TTL-aware, stampede-safe cache (like **Caffeine** or **Guava Cache**) is a classic systems concurrency problem.

Three fundamental concurrency tensions govern the entire design:

1. **The Read-Mutates-State Paradox (Why `ReadWriteLock` Fails):** In a naive cache, `get(key)` looks like a read-only operation, tempting engineers to reach for `ReentrantReadWriteLock`. **This breaks completely under LRU/LFU:** every cache hit must splice a doubly-linked list (LRU) or promote a node between frequency buckets (LFU). A logical *read* is physically a *structural write*. Acquiring a write lock on every `get()` serializes all CPU cores behind one global mutex; attempting to upgrade a read lock to a write lock deadlocks in Java; and even pure read-lock acquisition suffers severe L1/L2 cache-line bouncing on the shared reader count across 32–64 cores.
2. **Strict Eviction Accuracy vs. Multi-Core Throughput:** Maintaining exact, globally serialized recency or frequency order on every access caps throughput at ~1–3M ops/sec due to lock contention. Relaxing strict synchronous ordering via **sharding** or **buffered asynchronous replay** unlocks 20–100M+ ops/sec with negligible hit-rate loss.
3. **Timely TTL Reclamation vs. Hot-Path Latency:** Relying solely on lazy expiration during `get()` leaks memory indefinitely for "write-once, never-read-again" expired keys. Conversely, running an aggressive background sweeper that scans or locks the main map causes tail-latency spikes (`p99` jitter) for hot reads.

---

## 2. Requirements, Invariants & Scope

### Functional Requirements
1. **Core Cache Operations:** `get(K key)`, `put(K key, V value, Duration ttl)`, `remove(K key)`, and `size()`, supporting both a cache-wide default TTL and per-entry custom TTL.
2. **Pluggable Eviction Strategy:** Swap eviction policies cleanly at construction time—**O(1) LRU**, **O(1) LFU**, and **W-TinyLFU**—without modifying core concurrency or storage code.
3. **Dual TTL Expiration:** Guarantee expired entries are never served (lazy check) *and* reclaim memory promptly for unaccessed expired entries (active background expiration).
4. **Stampede Protection (`getOrLoad`):** Coalesce concurrent cache misses for the same key so the backing data loader executes **at most once** per miss burst (Singleflight).
5. **Observability & Lifecycle Hooks:** Expose hit/miss/eviction counters (`CacheStats`) and an optional `EvictionListener<K, V>` invoked safely upon capacity eviction or expiry.

### Non-Functional Requirements (Concurrency SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Time Complexity** | **O(1)** amortized for `get`, `put`, `remove`, eviction victim selection, and TTL scheduling. |
| **Throughput & Scaling** | Near-linear read scaling across cores (**lock-free read fast path**); zero global write-lock on `get()`. |
| **Memory Bound** | Strict `entryCount <= maxCapacity` invariant (or bounded total weight); zero memory leaks from abandoned expired keys. |
| **Clock Safety** | Immune to NTP wall-clock jumps or DST shifts—use monotonic `System.nanoTime()` exclusively for TTL math. |
| **Liveness & Safety** | Deadlock-free (strict lock hierarchy; never invoke user loaders or eviction callbacks while holding internal locks); starvation-free under read storms. |

### Hard Correctness Invariants
1. **No Stale Expiry Leakage:** `get(k)` must *never* return a value whose `expireAtNanos` has passed, even if the background reaper has not run yet.
2. **Atomic Identity Removal (ABA Safety):** An eviction or expiry event for an older `CacheEntry` instance must never accidentally delete a *newer* `put(k, newVal)` stored under the same key (`map.remove(k, expectedEntry)`).
3. **Bounded Policy-Map Divergence:** Under asynchronous replay, the eviction structure may lag the map by at most one bounded buffer flush; capacity enforcement runs deterministically during every maintenance drain.

### Out of Scope
- Distributed cross-node replication, Raft consensus, or Redis-style wire protocol networking.
- Off-heap memory allocators / disk spillover (Tiered NVMe caching).

---

## 3. Core Entities, Key Interfaces & Class Architecture

To prevent concurrency mechanics, storage, eviction math, and TTL tracking from tangling into one monolithic lock-heavy class, we separate the design into five clean components wired together by explicit interfaces.

| Component | Responsibility | Thread-Safety Model |
| :--- | :--- | :--- |
| `Cache<K, V>` | Public facade (`get`, `put`, `getOrLoad`, `remove`, `stats`). | Fully thread-safe for arbitrary concurrent callers. |
| `CacheEntry<K, V>` | Immutable value wrapper + monotonic `expireAtNanos` + atomic state (`ALIVE`, `EXPIRED`, `RETIRED`). | Lock-free reads; CAS state transitions prevent double-eviction. |
| `EvictionPolicy<K>` | Pluggable O(1) eviction metadata (`LRU`, `LFU`, `W-TinyLFU`). | **Single-threaded by contract** (mutated only under `maintenanceLock`). |
| `ExpiryScheduler<K>` | Hierarchical Timing Wheel (or Min-Heap) tracking active TTLs. | **Single-threaded by contract** (mutated only under `maintenanceLock`). |
| `StripedRingBuffer<E>` | Per-thread-stripe padded MPSC ring buffers capturing read/write events. | Lock-free producer `offer()`; single-consumer `drain()` under lock. |

### ASCII Class & Collaboration Diagram

```text
  +--------------------------------------------------------------------+
  |                     <<interface>> Cache<K, V>                      |
  | + get(key: K): Optional<V>                                         |
  | + put(key: K, val: V, ttl: Duration): void                         |
  | + getOrLoad(key: K, loader: Function<K, V>, ttl: Duration): V      |
  | + remove(key: K): void         + stats(): CacheStats               |
  +---------------------------------^----------------------------------+
                                    | implements
  +---------------------------------+----------------------------------+
  |                  ConcurrentCache<K, V> (Facade)                    |
  | - store: ConcurrentHashMap<K, CacheEntry<K, V>>                    |
  | - inFlight: ConcurrentHashMap<K, CompletableFuture<V>>             |
  | - readBuffers: StripedRingBuffer<CacheEntry<K, V>>                 |
  | - writeQueue: MpscLinkedQueue<WriteTask<K, V>>                     |
  | - maintenanceLock: ReentrantLock   - clock: Ticker (nanoTime)      |
  +----------+-----------------------+-----------------------+---------+
             | delegates             | schedules             | emits
             v                       v                       v
  +--------------------+  +---------------------+  +-------------------+
  | <<interface>>      |  | <<interface>>       |  | <<interface>>     |
  | EvictionPolicy<K>  |  | ExpiryScheduler<K>  |  | EvictionListener  |
  | + onAccess(k)      |  | + schedule(entry)   |  | + onEvict(k,v,r)  |
  | + onInsert(k)      |  | + cancel(entry)     |  +-------------------+
  | + onRemove(k)      |  | + drainExpired(now) |
  | + evictVictim(): K |  +----------+----------+
  +---^------^------^--+             | implements
      |      |      |        +-------+---------------+
  +---+--+ +-+----+ ++-----+ | TimingWheelScheduler  |
  | LRU  | | LFU  | | W-   | | (Hierarchical O(1)    |
  | DLL  | | Freq | | Tiny | |  tick buckets)        |
  |      | | Buck | | LFU  | +-----------------------+
  +------+ +------+ +------+
```

### Design Patterns Applied
- **Strategy Pattern (`EvictionPolicy<K>` & `ExpiryScheduler<K>`):** Isolates eviction algorithms (LRU vs. LFU vs. W-TinyLFU) and expiry engines (Timing Wheel vs. Min-Heap) from concurrent hash table storage.
- **Single-Writer / Event-Sourced Maintenance (Actor-like Drain):** Instead of making complex doubly-linked lists lock-free with error-prone DCAS/hazard pointers, we confine all list/wheel mutations to a single thread holding `maintenanceLock` while producers append events lock-free.
- **Promise / Singleflight Coalescing (`CompletableFuture<V>`):** Deduplicates concurrent cache-miss loads per key without holding map bucket locks during I/O.
- **Dependency-Injected `Ticker` (`Clock`):** Replaces hardcoded `System.nanoTime()` calls so deterministic unit tests can advance virtual time across hours in milliseconds.

---

## 4. Deep Dive 1: Pluggable `EvictionPolicy<K>` — LRU, LFU & W-TinyLFU

Keeping `EvictionPolicy<K>` **single-threaded by contract** (protected externally by either a shard lock or the `maintenanceLock` drain) lets us implement textbook O(1) pointer structures with zero internal synchronization overhead.

### 1. O(1) LRU Policy (Hash Map + Doubly-Linked List)
Maintains a `HashMap<K, Node<K>>` pointing directly into a sentinel-bounded Doubly-Linked List (`head <-> ... <-> tail`):
- `onAccess(k)`: Look up `node` in O(1), unlink from current position, insert right after `head` (MRU).
- `onInsert(k)`: Create `node`, insert right after `head`.
- `evictVictim()`: Pop `tail.prev` (LRU) in O(1).

```text
  index: HashMap<K, Node>
   "A" --------+        "B" --------+        "C" --------+
               v                    v                    v
  [HEAD] <--> (A) <---------------> (B) <--------------> (C) <--> [TAIL]
              ^ MRU (most recent)                        ^ LRU (victim)
```

### 2. O(1) LFU Policy (Frequency-Bucket Doubly-Linked List)
A naive min-heap LFU costs O(log N) on every access. To achieve strict **O(1)** time with **LRU tie-breaking** among keys of equal frequency, we maintain two nested doubly-linked lists plus a `minFreq` cursor:
- Outer DLL: `FreqBucket` nodes sorted strictly by `freq` (`1 <-> 2 <-> 5`).
- Inner DLL inside each `FreqBucket`: `KeyNode` items ordered by recency (MRU at head, LRU at tail).
- `keyMap`: `HashMap<K, KeyNode<K>>` where each `KeyNode` holds a direct pointer to its owning `FreqBucket`.
- **On `onAccess(k)`:** Unlink `KeyNode` from `bucket(f)`. If `bucket.next` has `freq == f + 1`, move into it; otherwise splice in a new `FreqBucket(f + 1)` right after `bucket(f)`. If `bucket(f)` becomes empty, unlink it (and if `f == minFreq`, increment `minFreq`). All O(1)!
- **On `evictVictim()`:** Remove the tail (LRU) node of `freqMap.get(minFreq)`.

```text
  minFreq = 1
     |
     v
  +--------------+        +--------------+        +--------------+
  | Bucket(f=1)  | <----> | Bucket(f=2)  | <----> | Bucket(f=5)  |
  +--------------+        +--------------+        +--------------+
         |                       |                       |
   [H]<->(K4)<->(K1)<->[T]  [H]<->(K7)<->[T]     [H]<->(K9)<->(K2)<->[T]
                 ^
         Victim: lowest freq (1), oldest tie-break (K1)
```

### 3. Caffeine-Style W-TinyLFU (The Production Gold Standard)
Pure LRU gets destroyed by **one-time sequential scans** (e.g., a batch job reading 1M cold keys flushes the entire hot working set). Pure LFU suffers from **frequency pollution** (yesterday's viral key with count=100,000 sits in cache forever and blocks new hot items).

**W-TinyLFU (Window TinyLFU)** solves both in O(1) time and tiny RAM (~8 bytes per entry):
1. **Window Cache (1% of capacity, LRU):** Absorbs bursty new arrivals so fresh items get a fair chance to build frequency before facing eviction.
2. **TinyLFU Admission Filter (4-bit Count-Min Sketch):** Tracks approximate historical frequency of *all* recently seen keys (even evicted ones!) using 4 hash functions over a compact bit-packed array. Every `W` samples (typically `10 * capacity`), all counters are **right-shifted by 1 (`>>= 1`)**, decaying stale history exponentially so yesterday's hot keys age out naturally.
3. **Segmented LRU Main Cache (99% of capacity):** Split into **Probation (20%)** and **Protected (80%)**. A Window victim challenges the Probation victim via the Count-Min Sketch: `if freq(candidate) > freq(victim)` -> admit to Probation and evict victim; else discard candidate!

```text
  put(k) -> [ Window LRU (1%) ] --overflow(candidate)--> +----------------+
                                                         | 4-bit CountMin |
  [ Main Cache (99%) - Segmented LRU ]                   | Sketch Filter  |
   +-------------------+     +---------------------+     | freq(cand) >   |
   | Probation (20%)   |<----|   Admission Winner  |<----+ freq(victim)?  |
   | (hit -> promote)  |     +---------------------+     +-------^--------+
   +---------+---------+                                         |
      |      | overflow                                   victim |
   promote   +---------------------------------------------------+
      v
   +-------------------+
   | Protected (80%)   | --overflow--> demote back to Probation head
   +-------------------+
```

### Eviction Policy Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **O(1) LRU (DLL)** | Simple; great for pure recency workloads; tiny metadata. | Vulnerable to scan thrashing; ignores access frequency. | Recency-heavy sessions, small bounded caches. |
| **O(1) LFU (Freq Buckets)** | Protects truly hot keys against scans; strict O(1). | High pointer overhead; stale-frequency hoarding without decay. | Static Zipfian catalogs (e.g., product metadata). |
| **W-TinyLFU (Caffeine)** | Near-optimal hit rates on *both* recency & frequency + scan resistant + automatic aging. | More complex to implement; probabilistic sketch (tiny hash collision noise). | **Chosen Default** for general high-throughput production caches. |

---

## 5. Deep Dive 2: Concurrency Architectures Compared

Now we resolve Tension #1: how do 64 threads execute `get()` and `put()` concurrently without colliding on the eviction list?

### Why `ReentrantReadWriteLock` Fails Spectacularly
Even if you somehow skipped list updates on 90% of hits, `ReentrantReadWriteLock` still degrades at high core counts because acquiring a read lock executes an atomic `CAS` on a single shared 32-bit `state` integer, causing continuous MESI cache-line invalidations ("cache-line ping-pong") across CPU cores. Worse, because LRU/LFU *must* mutate list links on every hit, `get()` requires the **write lock**, making `ReadWriteLock` strictly slower than a plain `ReentrantLock`.

### Concurrency Architecture Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Global `ReentrantLock`** | Trivial; exact global LRU/LFU order; zero divergence between map & policy. | Severe lock contention past 2–4 threads; collapses under read-heavy load. | Single-threaded or <50K QPS internal caches. |
| **B. Lock Striping / Sharded Segments** (`N` independent caches, e.g., `N = 64`) | Linear scaling across uniform keys; simple mental model; bounded per-shard eviction. | **Hot-key skew**: one viral key hammers 1 shard's lock; local capacity causes premature eviction on skewed shards; global `size()` is approximate. | Medium-scale caches with uniform key distribution; quick interview baseline. |
| **C. `ConcurrentHashMap` + Lock-Free Striped Ring Buffers + `TryLock` Drain** | **Lock-free O(1) reads** even on a single hot key! Scales to 100M+ reads/sec; preserves **global** eviction accuracy; single-threaded policy code. | Slightly delayed eviction updates (bounded by buffer size); extra memory for padded ring buffers. | **Chosen Production Architecture** (Caffeine model). |

### Concrete Mechanics: Striped Ring Buffer + `TryLock` Drain
Inspired by database write-ahead logging and **Caffeine**, we decouple *reading* from *reordering*:

```text
  Reader Threads (64 cores)                  Maintenance Consumer (1 thread)
  =========================                  ===============================
  T1: get(k) -> CHM.get(k) (LOCK-FREE!)
         +-> hash(tid) % P -> [RingBuf 0 (64B)] -+
  T2: get(k) -> CHM.get(k) (LOCK-FREE!)          |
         +-> hash(tid) % P -> [RingBuf 1 (64B)] -+-> tryLock()?
                                                 |     |    |
  Writer Thread                                  |   NO| YES|
  T3: put(k,v) -> CHM.put(k,v)                   |     v    v
         +-> [Bounded MPSC WriteQueue] ----------+  Return  Drain buffers:
                                                    fast!   1) WriteQueue
                                                            2) ReadStripes
                                                            3) TimingWheel
                                                            4) Evict excess
```

1. **Lock-Free Read Fast Path:** `get(k)` performs a lock-free lookup in `ConcurrentHashMap`. If found and `!entry.isExpired(now)`, it records a read event into one of `P` (next power of 2 >= CPU cores) **cache-line padded ring buffers** selected by thread probe (`Thread.currentThread().threadId() & (P - 1)`).
2. **Lossy Read Buffer vs. Lossless Write Buffer:**
   - **Reads are lossy by design:** If a reader's ring buffer is full (e.g., 64 slots saturated during a burst), `offer()` simply drops the read event and triggers an async drain. Dropping 1% of recency ticks under extreme bursts **never violates correctness** and barely affects hit rate.
   - **Writes are lossless:** `put()` / `remove()` events go into a lossless MPSC queue (`ConcurrentLinkedQueue` or bounded MPSC array with backpressure) so the eviction policy and timing wheel never lose track of an inserted entry (which would cause a memory leak).
3. **Opportunistic `tryLock()` Drain (Zero Blocking for Readers):** When a ring buffer crosses its threshold (e.g., 50% full) or after a write, the calling thread attempts `maintenanceLock.tryLock()`.
   - If another thread is already draining, `tryLock()` returns `false` immediately—the caller **does not block** and returns its cached value in nanoseconds.
   - The single winner drains bounded batches (e.g., max 64 read events + 64 write events per cycle to prevent starvation), updates `EvictionPolicy` and `ExpiryScheduler`, evicts victims until `size <= maxCapacity`, and releases `maintenanceLock`.
4. **Preventing False Sharing:** Each ring buffer's `producerIndex` and `consumerIndex` counters are separated by 64–128 bytes of padding (or `@jdk.internal.vm.annotation.Contended`) so Core 1 writing to Stripe 0 never invalidates Core 2's L1 cache line for Stripe 1.

---

## 6. Deep Dive 3: Dual TTL Expiration (Lazy + Active Reaper)

### The Bottleneck
- **Lazy expiry alone** checks `now - entry.expireAtNanos >= 0` on `get()`. It is O(1) and guarantees stale data is never returned, **but** if 500,000 short-lived tokens are inserted and never read again, they occupy RAM until capacity eviction pushes them out.
- **Naive Active Reaper (`PriorityQueue` / `DelayQueue`)** incurs O(log N) per insert/update/remove, and scanning a global heap under a lock blocks mutations. Worse, calling `System.currentTimeMillis()` breaks whenever NTP slews the system clock backward (making entries live far longer or expire prematurely).

### TTL Expiration Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Lazy Expiry Only** | Zero background overhead; O(1) read check. | Memory leaks for cold expired keys; inaccurate `size()`. | Fixed-capacity caches where heap pressure is acceptable. |
| **B. Min-Heap (`PriorityQueue` / `DelayQueue`)** | Exact nanosecond expiration ordering; standard library support. | O(log N) insert/remove; heap churn on sliding TTLs (expire-after-access). | Small caches or uniform-write workloads. |
| **C. Dual: Lazy Check + Hierarchical Timing Wheel** | **O(1)** schedule, cancel, and tick advance; zero hot-read blocking; handles arbitrary per-entry TTLs. | Coarse tick granularity (e.g., 1s wheel resolution—compensated by exact lazy check on `get()`!). | **Chosen Production Approach** (Kafka, Netty, Caffeine). |

### Concrete Mechanics
1. **Monotonic Time & Wrap-Around Safety:** Always compute `expireAtNanos = ticker.read() + ttl.toNanos()`. Because `System.nanoTime()` can be negative and wraps around `Long.MAX_VALUE`, **never** compare `now >= expireAtNanos`. Always use signed subtraction:
   ```java
   boolean isExpired(long nowNanos) {
       return (nowNanos - expireAtNanos) >= 0L;
   }
   ```
2. **Hierarchical Timing Wheel (O(1) Active Expiry):** Organizes entries into circular arrays of doubly-linked buckets at cascading time resolutions, updated exclusively inside `maintenanceLock`:

```text
  Wheel 0 (1s tick,   64 slots ~ 1m)  -> [0][1]..[63]  (TTL <= 64s)
  Wheel 1 (64s tick,  64 slots ~ 1h)  -> [0][1]..[63]  (TTL <= 1.1h)
  Wheel 2 (1.1h tick, 32 slots ~ 36h) -> [0][1]..[31]  (TTL <= 36h)
  Wheel 3 (1.5d tick, 32 slots ~ 48d) -> [0][1]..[31]  (long TTLs)

  On tick advance:
   - Wheel 0 current slot -> Evict expired entries (map.remove(k, entry))
   - Higher wheel slot    -> Cascade entries down into finer wheel
```

3. **Non-Blocking Execution:** Expiration runs in two places:
   - **Piggybacked** at the end of every `maintenanceLock.tryLock()` drain (capped at e.g. 64 expired entries per pass to bound latency).
   - **Scheduled Background Reaper** (1 lightweight `ScheduledExecutorService` thread waking every 1s) that calls `maintenanceLock.tryLock()` to advance the wheel even when traffic is completely idle, ensuring cold expired memory is always freed.

---

## 7. Deep Dive 4: Singleflight / Cache Stampede Protection (`getOrLoad`)

### The Bottleneck & The Java `ConcurrentHashMap` Trap
When a hot key (e.g., homepage config or live FX rate) expires at `t = 0`, 500 concurrent worker threads miss the cache simultaneously and fire 500 identical database/RPC queries—a **Cache Stampede (Thundering Herd)**.

Many candidates suggest calling `store.computeIfAbsent(key, k -> loadFromDb(k))`. **This is a dangerous production trap in Java's `ConcurrentHashMap`:**
1. `CHM.computeIfAbsent` holds the **hash-bucket bin lock** for the entire duration of the mapping lambda! Any *other* unrelated key hashing to the same bucket blocks for the entire 50ms DB call.
2. If `loadFromDb(k)` recursively reads or writes another key in the same cache that maps to the same bin, the thread **deadlocks permanently** (or throws `IllegalStateException: Recursive update` in Java 9+).

### Concrete Mechanics: Two-Phase `CompletableFuture` Singleflight
Maintain a dedicated `inFlight = new ConcurrentHashMap<K, CompletableFuture<V>>()` alongside the value store so the bin lock is held for **nanoseconds** (just to publish a `CompletableFuture` shell), never during I/O:

```text
  Thread A (miss)       inFlight CHM         Thread B (miss)       DB / Loader
  ===============       ============         ===============       ===========
  1. putIfAbsent(k,F1) -> [k -> F1] (null)
                          (lock released!)
  2. Call loader(k) ----------------------->                       Running...
                                             3. putIfAbsent(k,F2)
                                                returns existing F1!
                                             4. F1.join() (waits
                                                OUTSIDE CHM lock)
  5. Loader returns V <------------------------------------------- Returns V
  6. store.put(k, V)
  7. inFlight.remove(k, F1)
  8. F1.complete(V) -----------------------> Wakes up with V!
```

**Critical Safety Details:**
- **Always clean up in `finally`:** Whether `loader.apply(k)` succeeds, returns `null`, or throws an exception, `inFlight.remove(k, future)` must execute *before* or alongside `completeExceptionally(ex)` so future callers are not permanently poisoned by a failed future.
- **No Poisoned Cancellation:** If Thread B awaits `F1` with a caller-specific timeout (`F1.get(100, MILLISECONDS)`), Thread B times out cleanly **without** calling `F1.cancel(true)`—preventing one impatient caller from aborting the shared load for 499 other healthy callers.

---

## 8. Edge Cases, Starvation Prevention & Production Pitfalls

| Edge Case / Pitfall | What Breaks Naively | Concrete Defense |
| :--- | :--- | :--- |
| **ABA / Stale Eviction Race** | Key `K` is evicted/expired in the drain queue while another thread calls `put(K, newVal)`. `store.remove(K)` deletes the *new* live value! | Use identity-checked removal: `store.remove(key, victimEntry)` (comparing exact `CacheEntry` reference) and CAS `entry.state` from `ALIVE -> RETIRED`. |
| **Eviction Listener Re-entrancy** | User's `onEvict(k, v)` callback calls `cache.put()` or `cache.get()` while `maintenanceLock` is held, deadlocking or corrupting policy state. | Collect evicted `(k, v, reason)` tuples during the lock-held drain, then dispatch `listener.onEvict(...)` **after releasing `maintenanceLock`** (or on an async executor). |
| **Write Starvation Under Read Storms** | 64 reader threads continuously fill ring buffers; maintenance drain spends 100% of CPU on reads, delaying `put()` evictions and spiking heap OOM. | Enforce strict per-drain budgets: drain **write queue first** (up to 64 writes), then cap read-buffer replay (up to 64 reads per stripe), then run capacity eviction immediately. |
| **Cache Penetration (Missing Keys)** | Attackers or bugs request non-existent IDs repeatedly, bypassing the cache and hammering the DB every time. | Support **Negative Caching**: wrap absent results in a lightweight `NULL_SENTINEL` entry stored with a short TTL (e.g., 5–30s). |
| **Zero / Negative TTL & Null Keys** | `ttl <= 0` inserts an already-dead entry that pollutes eviction stats; `null` keys throw NPE in `ConcurrentHashMap`. | Validate `Objects.requireNonNull(key)` upfront; if `ttl <= 0`, treat `put` as an immediate `remove(key)` + notify listener (`EXPIRED`). |
| **Frequency Counter Overflow (LFU)** | Hot key accessed `> 2^31` times wraps `int` frequency negative, causing the hottest key to be evicted first. | Use `long` counters in exact LFU, or capped 4-bit saturating counters (`max = 15`) with periodic `>>= 1` aging in W-TinyLFU. |
| **Variable Value Sizes (Memory OOM)** | `maxCapacity = 10,000` entries works for 1 KB objects (10 MB) but OOMs if callers insert 10 MB blobs (100 GB). | Support optional `Weigher<K, V>` (`maxWeight` in bytes) so eviction loops until `currentWeight <= maxWeight`. |

---

## 9. Clean Thread-Safe Java Code Skeleton

The skeleton below implements the complete production architecture: pluggable `EvictionPolicy<K>` (with both O(1) **LRU** and O(1) **LFU** implementations), monotonic TTL `CacheEntry`, padded lock-free **Striped Ring Buffer**, opportunistic **`tryLock()` maintenance drain**, dual **lazy + active expiration**, and **Singleflight `getOrLoad`**.

```java
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

// 1. Time abstraction, eviction cause, and strategy contracts
@FunctionalInterface interface Ticker { long readNanos(); Ticker SYSTEM = System::nanoTime; }
enum EvictionCause { EXPIRED, SIZE, EXPLICIT }
@FunctionalInterface interface EvictionListener<K, V> {
    void onEvict(K key, V value, EvictionCause cause);
}

// Single-threaded by contract (invoked strictly under maintenanceLock)
interface EvictionPolicy<K> {
    void onInsert(K key);
    void onAccess(K key);
    void onRemove(K key);
    K evictVictim(); // Returns null if empty
}

// 2a. O(1) LRU Policy via HashMap + Sentinel Doubly-Linked List
final class LruEvictionPolicy<K> implements EvictionPolicy<K> {
    private static final class Node<K> {
        final K key; Node<K> prev, next;
        Node(K key) { this.key = key; }
    }
    private final Map<K, Node<K>> map = new HashMap<>();
    private final Node<K> head = new Node<>(null), tail = new Node<>(null);

    LruEvictionPolicy() { head.next = tail; tail.prev = head; }

    @Override public void onInsert(K key) {
        Node<K> existing = map.get(key);
        if (existing != null) { moveToHead(existing); return; }
        Node<K> n = new Node<>(key);
        map.put(key, n);
        addAfterHead(n);
    }
    @Override public void onAccess(K key) {
        Node<K> n = map.get(key); if (n != null) moveToHead(n);
    }
    @Override public void onRemove(K key) {
        Node<K> n = map.remove(key); if (n != null) unlink(n);
    }
    @Override public K evictVictim() {
        if (tail.prev == head) return null;
        Node<K> lru = tail.prev;
        unlink(lru); map.remove(lru.key);
        return lru.key;
    }
    private void moveToHead(Node<K> n) { unlink(n); addAfterHead(n); }
    private void addAfterHead(Node<K> n) {
        n.next = head.next; n.prev = head; head.next.prev = n; head.next = n;
    }
    private void unlink(Node<K> n) { n.prev.next = n.next; n.next.prev = n.prev; }
}

// 2b. O(1) LFU Policy via Frequency Buckets + LRU Tie-Breaking
final class LfuEvictionPolicy<K> implements EvictionPolicy<K> {
    private final Map<K, Long> keyToFreq = new HashMap<>();
    private final Map<Long, LinkedHashSet<K>> buckets = new HashMap<>();
    private long minFreq = 0L;

    @Override public void onInsert(K key) {
        if (keyToFreq.containsKey(key)) { onAccess(key); return; }
        keyToFreq.put(key, 1L);
        buckets.computeIfAbsent(1L, f -> new LinkedHashSet<>()).add(key);
        minFreq = 1L;
    }
    @Override public void onAccess(K key) {
        Long f = keyToFreq.get(key);
        if (f == null) return;
        LinkedHashSet<K> b = buckets.get(f);
        b.remove(key);
        if (b.isEmpty()) { buckets.remove(f); if (minFreq == f) minFreq = f + 1L; }
        keyToFreq.put(key, f + 1L);
        buckets.computeIfAbsent(f + 1L, k -> new LinkedHashSet<>()).add(key);
    }
    @Override public void onRemove(K key) {
        Long f = keyToFreq.remove(key);
        if (f == null) return;
        LinkedHashSet<K> b = buckets.get(f);
        if (b != null) { b.remove(key); if (b.isEmpty()) buckets.remove(f); }
    }
    @Override public K evictVictim() {
        while (!buckets.isEmpty() && !buckets.containsKey(minFreq)) minFreq++;
        LinkedHashSet<K> b = buckets.get(minFreq);
        if (b == null || b.isEmpty()) return null;
        Iterator<K> it = b.iterator();
        K victim = it.next(); it.remove();
        if (b.isEmpty()) buckets.remove(minFreq);
        keyToFreq.remove(victim);
        return victim;
    }
}

// 3. Monotonic TTL Entry (ABA-Safe via atomic retire)
final class CacheEntry<K, V> {
    static final int ALIVE = 0, RETIRED = 1;
    final K key; final V value; final long expireAtNanos;
    final AtomicInteger state = new AtomicInteger(ALIVE);

    CacheEntry(K key, V value, long expireAtNanos) {
        this.key = key; this.value = value; this.expireAtNanos = expireAtNanos;
    }
    boolean isExpired(long nowNanos) { return (nowNanos - expireAtNanos) >= 0L; }
    boolean retire() { return state.compareAndSet(ALIVE, RETIRED); }
}

// 4. Lossy Lock-Free Ring Buffer Stripe (64B padded against false sharing)
final class LossyRingBuffer<T> {
    private static final int CAP = 64, MASK = CAP - 1;
    long p0, p1, p2, p3, p4, p5, p6, p7; // Padding around producer index
    private final AtomicLong writeIdx = new AtomicLong(0);
    long q0, q1, q2, q3, q4, q5, q6, q7; // Padding around consumer index
    private volatile long readIdx = 0;
    private final AtomicReferenceArray<T> ring = new AtomicReferenceArray<>(CAP);

    /** Returns true when >= 50% full to signal an opportunistic drain. */
    boolean offer(T item) {
        long w = writeIdx.get(), r = readIdx;
        if (w - r >= CAP) return true; // Full: drop read event safely
        if (writeIdx.compareAndSet(w, w + 1)) ring.lazySet((int) (w & MASK), item);
        return (w + 1 - r) >= (CAP >>> 1);
    }
    /** Single consumer only (called under maintenanceLock). */
    void drainTo(java.util.function.Consumer<T> fn, int maxItems) {
        long r = readIdx;
        for (int i = 0; i < maxItems; i++) {
            int slot = (int) (r & MASK);
            T item = ring.get(slot);
            if (item == null) break;
            ring.lazySet(slot, null);
            fn.accept(item);
            r++;
        }
        readIdx = r;
    }
}

// 5. Thread-Safe Cache: Lock-Free Reads + TryLock Drain + Singleflight
public final class ConcurrentCache<K, V> implements AutoCloseable {
    private enum WriteOp { PUT, REMOVE }
    private record WriteEvent<K, V>(WriteOp op, CacheEntry<K, V> entry) {}
    private record EvictRec<K, V>(K key, V value, EvictionCause cause) {}

    private final int maxCapacity;
    private final Duration defaultTtl;
    private final Ticker ticker;
    private final EvictionPolicy<K> policy;
    private final EvictionListener<K, V> listener;
    private final ConcurrentHashMap<K, CacheEntry<K, V>> store = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<K, CompletableFuture<V>> inFlight = new ConcurrentHashMap<>();
    private final LossyRingBuffer<CacheEntry<K, V>>[] readStripes;
    private final Queue<WriteEvent<K, V>> writeQueue = new ConcurrentLinkedQueue<>();
    // Replace PriorityQueue with HierarchicalTimingWheel for O(1) TTL scheduling
    private final PriorityQueue<CacheEntry<K, V>> expiryHeap =
        new PriorityQueue<>(Comparator.comparingLong(e -> e.expireAtNanos));
    private final ReentrantLock maintenanceLock = new ReentrantLock();
    private final ScheduledExecutorService reaper;
    private final LongAdder hits = new LongAdder(), misses = new LongAdder();

    @SuppressWarnings("unchecked")
    public ConcurrentCache(int maxCapacity, Duration defaultTtl, EvictionPolicy<K> policy,
                           Ticker ticker, EvictionListener<K, V> listener) {
        this.maxCapacity = maxCapacity; this.defaultTtl = defaultTtl;
        this.policy = Objects.requireNonNull(policy);
        this.ticker = Objects.requireNonNull(ticker);
        this.listener = listener;
        int stripes = Integer.highestOneBit(
            Math.max(2, Runtime.getRuntime().availableProcessors() * 2) - 1) << 1;
        this.readStripes = new LossyRingBuffer[stripes];
        for (int i = 0; i < stripes; i++) readStripes[i] = new LossyRingBuffer<>();
        this.reaper = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cache-ttl-reaper"); t.setDaemon(true); return t;
        });
        this.reaper.scheduleAtFixedRate(this::tryMaintenance, 1, 1, TimeUnit.SECONDS);
    }

    /** LOCK-FREE fast path for reads with lazy TTL check. */
    public Optional<V> get(K key) {
        CacheEntry<K, V> e = store.get(Objects.requireNonNull(key));
        if (e == null) { misses.increment(); return Optional.empty(); }
        if (e.isExpired(ticker.readNanos())) {
            misses.increment();
            if (store.remove(key, e) && e.retire()) {
                writeQueue.offer(new WriteEvent<>(WriteOp.REMOVE, e));
                notifyOutsideLock(List.of(new EvictRec<>(key, e.value, EvictionCause.EXPIRED)));
                tryMaintenance();
            }
            return Optional.empty();
        }
        hits.increment();
        int idx = (int) (Thread.currentThread().threadId() & (readStripes.length - 1));
        if (readStripes[idx].offer(e)) tryMaintenance();
        return Optional.of(e.value);
    }

    public void put(K key, V value) { put(key, value, defaultTtl); }
    public void put(K key, V value, Duration ttl) {
        Objects.requireNonNull(key); Objects.requireNonNull(value);
        if (ttl.isZero() || ttl.isNegative()) { remove(key); return; }
        CacheEntry<K, V> next = new CacheEntry<>(key, value, ticker.readNanos() + ttl.toNanos());
        CacheEntry<K, V> prev = store.put(key, next);
        if (prev != null) prev.retire();
        writeQueue.offer(new WriteEvent<>(WriteOp.PUT, next));
        tryMaintenance();
    }

    public void remove(K key) {
        CacheEntry<K, V> prev = store.remove(Objects.requireNonNull(key));
        if (prev != null && prev.retire()) {
            writeQueue.offer(new WriteEvent<>(WriteOp.REMOVE, prev));
            notifyOutsideLock(List.of(new EvictRec<>(key, prev.value, EvictionCause.EXPLICIT)));
            tryMaintenance();
        }
    }

    /** Stampede-safe Singleflight loader (never holds CHM bin lock during I/O). */
    public V getOrLoad(K key, Function<K, V> loader, Duration ttl) {
        Optional<V> hit = get(key);
        if (hit.isPresent()) return hit.get();
        CompletableFuture<V> mine = new CompletableFuture<>();
        CompletableFuture<V> existing = inFlight.putIfAbsent(key, mine);
        if (existing != null) return existing.join(); // Coalesce onto leader
        try {
            Optional<V> recheck = get(key);
            if (recheck.isPresent()) { mine.complete(recheck.get()); return recheck.get(); }
            V loaded = loader.apply(key); // Executes OUTSIDE all internal locks
            if (loaded != null) put(key, loaded, ttl);
            mine.complete(loaded); return loaded;
        } catch (Throwable t) { mine.completeExceptionally(t); throw t; }
        finally { inFlight.remove(key, mine); } // Prevents stuck failed futures
    }

    private void tryMaintenance() {
        if (!maintenanceLock.tryLock()) return; // Readers never block!
        List<EvictRec<K, V>> out = new ArrayList<>();
        try {
            drainWrites(64); drainReads(64);
            expireEntries(ticker.readNanos(), 64, out); evictToCapacity(out);
        } finally { maintenanceLock.unlock(); }
        notifyOutsideLock(out); // Dispatch user callback strictly OUTSIDE lock
    }
    private void drainWrites(int maxBatch) {
        for (int i = 0; i < maxBatch; i++) {
            WriteEvent<K, V> ev = writeQueue.poll();
            if (ev == null) break;
            if (ev.op == WriteOp.PUT && ev.entry.state.get() == CacheEntry.ALIVE) {
                policy.onInsert(ev.entry.key); expiryHeap.offer(ev.entry);
            } else if (ev.op == WriteOp.REMOVE && store.get(ev.entry.key) == null) {
                policy.onRemove(ev.entry.key);
            }
        }
    }
    private void drainReads(int maxPerStripe) {
        for (LossyRingBuffer<CacheEntry<K, V>> s : readStripes)
            s.drainTo(e -> { if (e.state.get() == CacheEntry.ALIVE) policy.onAccess(e.key); }, maxPerStripe);
    }

    private void expireEntries(long now, int maxBatch, List<EvictRec<K, V>> out) {
        int count = 0;
        while (count < maxBatch && !expiryHeap.isEmpty()) {
            CacheEntry<K, V> head = expiryHeap.peek();
            if (head.state.get() != CacheEntry.ALIVE) { expiryHeap.poll(); continue; }
            if (!head.isExpired(now)) break;
            expiryHeap.poll();
            if (store.remove(head.key, head) && head.retire()) {
                policy.onRemove(head.key);
                out.add(new EvictRec<>(head.key, head.value, EvictionCause.EXPIRED));
                count++;
            }
        }
    }

    private void evictToCapacity(List<EvictRec<K, V>> out) {
        while (store.size() > maxCapacity) {
            K victimKey = policy.evictVictim();
            if (victimKey == null) break;
            CacheEntry<K, V> victim = store.get(victimKey);
            if (victim != null && store.remove(victimKey, victim) && victim.retire()) {
                out.add(new EvictRec<>(victimKey, victim.value, EvictionCause.SIZE));
            }
        }
    }

    private void notifyOutsideLock(List<EvictRec<K, V>> recs) {
        if (listener == null || recs.isEmpty()) return;
        for (EvictRec<K, V> r : recs) listener.onEvict(r.key, r.value, r.cause);
    }

    @Override public void close() { reaper.shutdownNow(); }
}
```

---

## 10. Interviewer Curveballs & Follow-Up Drills

**Q1: Why not make the LRU doubly-linked list lock-free using CAS instead of using striped ring buffers?**
> Splicing a node out of the middle of a doubly-linked list requires atomically updating **four pointers** (`prev.next`, `next.prev`, `head.next`, `node.prev/next`). Standard CPUs lack multi-word CAS (MCAS), so lock-free DLLs need complex Harris-Michael marking, hazard pointers, and still suffer severe CAS-retry contention at the single hot `head` pointer. Buffering accesses in padded MPSC ring buffers and replaying them under a single `tryLock()` achieves lock-free reads with far simpler, faster, and bug-free single-threaded list mutations.

**Q2: What if a single hot key receives 10 million reads/sec—doesn't its ring-buffer stripe overflow or drop updates?**
> Yes, and that is intentional! Because `LossyRingBuffer.offer()` drops excess read events when full, the 10M readers never block. Meanwhile, the very first few events that *do* land in the buffer already promote the hot key to the MRU head (or bump its TinyLFU sketch count to max `15`). Dropping duplicate promotions for an already-hot key costs zero hit rate and gives bounded latency.

**Q3: How do you support `expireAfterAccess` (sliding TTL) vs. `expireAfterWrite` (fixed TTL) in O(1)?**
> For fixed `expireAfterWrite`, store a single immutable `expireAtNanos` and schedule once in the Timing Wheel. For sliding `expireAfterAccess`, store a `volatile long accessNanos` updated during `drainReads()` and maintain a **separate access-order doubly-linked list** (for uniform sliding TTL, the tail is always the next to expire in O(1) without even needing a wheel!). For variable per-entry sliding TTLs, unlink and re-insert the node into the Hierarchical Timing Wheel in O(1) during `drainReads()`.

**Q4: How do you handle `refreshAfterWrite` (asynchronous background refresh without blocking readers)?**
> Track both `refreshAtNanos` (e.g., 5 min) and `expireAtNanos` (e.g., 10 min). When `getOrLoad` sees `now >= refreshAtNanos` but `< expireAtNanos`, it **immediately returns the stale-but-acceptable value** in nanoseconds while kicking off a singleflight `CompletableFuture.supplyAsync(...)` load in the background to atomically swap in the fresh value—eliminating tail-latency spikes on hot keys.

**Q5: If `store.size()` temporarily exceeds `maxCapacity` between `put()` calls before `tryMaintenance()` wins the lock, could an adversarial write burst cause an OOM?**
> Good catch! While read buffers are lossy, an unbounded `writeQueue` under sustained write bursts from 64 threads can outpace a single draining thread. In production (like Caffeine), you bound the write buffer (e.g., 128–1024 slots) and apply **backpressure**: if the write buffer is full, the writer synchronously acquires `maintenanceLock.lock()` (instead of `tryLock()`) to drain and evict before returning, strictly bounding memory overshoot.

**Q6: How do you accurately measure cache hit rate and debug performance in production without introducing lock contention on counters?**
> Never use `AtomicLong` for `hits`/`misses`—under 64 cores, a single `AtomicLong` causes the exact same cache-line bouncing we eliminated on reads. Use **`LongAdder`** (striped per-thread cells summed lazily on `stats()`), and export hit ratio, eviction count by `EvictionCause`, average load penalty (time spent in `getOrLoad`), and ring-buffer drop rate to Prometheus/Micrometer.

---

## 11. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Paradox** | `get()` mutates LRU/LFU lists -> **`ReadWriteLock` fails** (write-lock serialization + reader-counter cache-line bouncing). |
| **Concurrency Model** | **`ConcurrentHashMap`** (lock-free reads) + **Padded Striped MPSC Ring Buffers** + opportunistic **`maintenanceLock.tryLock()`** single-writer drain. |
| **Buffer Semantics** | **Read buffer is lossy** (bounded latency, negligible hit-rate impact); **Write buffer is lossless + bounded** (backpressure prevents OOM). |
| **Eviction Strategy** | Pluggable `EvictionPolicy<K>`: **O(1) LRU** (DLL), **O(1) LFU** (Freq-Bucket DLL + `minFreq`), **W-TinyLFU** (1% Window + 4-bit Count-Min Sketch + Segmented LRU). |
| **Dual TTL Strategy** | **Lazy expiry** on `get()` (`(now - expireAt) >= 0` using monotonic `System.nanoTime()`) + **Hierarchical Timing Wheel** active reaper (O(1) schedule/cancel). |
| **Stampede Defense** | **Two-phase `CompletableFuture` Singleflight** in separate `inFlight` map (never run I/O inside `CHM.computeIfAbsent()`!). |
| **ABA & Re-entrancy** | Identity-checked `store.remove(k, victimEntry)` + CAS `entry.retire()`; invoke `EvictionListener` strictly **outside** `maintenanceLock`. |
| **Observability** | Use **`LongAdder`** (never `AtomicLong`) for hit/miss/eviction metrics; inject `Ticker` for deterministic time-travel unit tests. |
