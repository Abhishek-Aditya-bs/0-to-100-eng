# Design a Sliding-Window Rate Limiter & Log Metrics Aggregator

> **Target Context:** Systems Coding & Concurrency LLD (Goldman Sachs, Databricks, Rubrik, Apple)

---

## 1. Problem Overview & Core Concurrency Tensions

Modern high-throughput infrastructure—API gateways, trading risk engines, storage nodes, and telemetry agents—relies on two tightly coupled in-process sliding-window data structures:

- **Part A — Sliding-Window Rate Limiter:** Enforces per-key admission quotas (tenant, user, endpoint) over a rolling window `W` and burst cap `B` in sub-microsecond latency while automatically evicting idle keys so memory never leaks.
- **Part B — Concurrent Log Metrics Aggregator:** Continuously ingests millions of latency/size events per second across 64+ producer threads and serves rolling `1m / 5m / 1h` snapshots of exact `count`, `sum`, `avg`, `min`, `max`, and streaming percentiles (`p50 / p95 / p99 / p99.9`) with zero lock contention and zero GC pauses.

Although Part A drives **admission control** and Part B powers **real-time observability**, both rest on the exact same low-level substrate: **monotonic nanosecond time**, **epoch-stamped circular ring buffers**, **cache-line-padded lock-free primitives**, and **strictly bounded memory**.

Three core tensions make this problem a favorite in senior systems coding interviews:

1. **Exactness vs. Bounded `O(1)/O(K)` Memory:** Storing every raw timestamp or latency sample gives 100% precision, but under a 500K req/s burst an unbounded log explodes heap usage and triggers Stop-The-World GC pauses.
2. **64-Core Write Throughput vs. Reader Consistency:** Guarding buckets with `synchronized` or `ReentrantLock` serializes 64 cores onto one mutex; worse, even lock-free code collapses 10x in throughput when two hot `AtomicLong` fields share a single **64-byte L1 CPU cache line** (false sharing).
3. **Time Instability & Cardinality Leaks:** Wall-clock time (`System.currentTimeMillis()`) jumps backward during NTP syncs and corrupts sliding windows, while unbounded maps of ephemeral user IDs or URL labels silently OOM long-running daemons.

---

## 2. Requirements, Constraints & Design Goals

### Functional Requirements
- **Part A (Rate Limiter):**
  1. `tryAcquire(String key, int permits)` returning an immediate `RateLimitDecision` (`allowed`, `remainingPermits`, `retryAfterNanos`).
  2. Support configurable rolling quota (`limit` per `window`) and explicit burst tolerance (`burst`) with zero fixed-window boundary spikes.
  3. Race-safe automatic eviction of idle keys plus a hard upper bound on tracked keys (`maxKeys`).
- **Part B (Log Metrics Aggregator):**
  1. `record(long value)` and `record(long value, long eventNanos)` supporting 64+ concurrent producer threads with zero locks.
  2. `snapshot()` returning exact rolling `count`, `sum`, `avg`, `min`, `max`, and accurate streaming `p50 / p95 / p99 / p99.9` across `1m`, `5m`, and `1h` horizons.
  3. Graceful handling of burst spikes, multi-minute idle gaps, and late out-of-order timestamps.

### Non-Functional Requirements (Hardware & Concurrency SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Rate-Limit Latency** | `< 100 ns` p99 uncontended; `< 500 ns` under contention (single lock-free CAS). |
| **Metric Ingest Throughput** | `>= 10M–50M events/sec` across 64 producer threads (`0` mutexes on hot path). |
| **Allocation & GC Budget** | **Zero heap allocations per `record()` or `tryAcquire()`** on warm keys. |
| **Memory Bounds** | Part A: `O(1)`/key (GCRA) or `O(K)`/key (ring), capped at `maxKeys`. Part B: fixed pre-allocated `O(capacity * sketchBytes)` ring. |
| **Time Safety** | Strictly monotonic (`System.nanoTime()`), immune to NTP step-backs and 64-bit signed wrap-around. |
| **Determinism & Testing** | 100% deterministic unit tests via injected `NanoClock` (zero `Thread.sleep`). |

### Out of Scope
- Distributed multi-node quota synchronization (Redis Lua / Envoy global rate-limit service).
- Durable disk persistence (WAL, Gorilla TSDB compression, PromQL query engine).
- Dynamic control-plane rule distribution across clusters.

---

## 3. Core Entities, Key Interfaces & ASCII Class Diagram

Both engines share an injectable `NanoClock` (decoupling time math from hardware clocks) and cleanly isolate the **lock-free hot data path** from **eviction and query coordination**.

```text
                        +-----------------------------+
                        | <<interface>> NanoClock     |
                        +-----------------------------+
                        | + nanoTime(): long          |
                        +--------------+--------------+
                                       ^
                                       | injects
            +--------------------------+--------------------------+
            |                                                     |
+-----------+-------------------+             +-------------------+----------+
| <<interface>> RateLimiter     |             | <<interface>>                |
+-------------------------------+             | MetricsAggregator            |
| + tryAcquire(permits):        |             +------------------------------+
|     RateLimitDecision         |             | + record(val): void          |
+---------------+---------------+             | + record(val, nanos): void   |
                ^                             | + snapshot(): WindowSnapshot |
       implements (Strategy)                  +---------------+--------------+
       +--------+---------+                                   ^
       |                  |                                   | implements
+------+----------+ +-----+------------------+   +------------+-------------+
| GcraRateLimiter | | RingBufferRateLimiter  |   | LockFreeMetricsAggregator|
+-----------------+ +------------------------+   +--------------------------+
| - tatNanos:     | | - buckets[N]:          |   | - ring[N]: MetricBucket[]|
|   PaddedAtomic  | |   PaddedCounterBucket  |   | - bucketWidthNanos: long |
| - emissionNs    | | - bucketWidthNs        |   | - windowBuckets: int     |
| - burstLimitNs  | | - windowBuckets        |   | - mask: int              |
+-----------------+ +------------------------+   +------------+-------------+
        ^                                                     | owns N slots
        | manages (bounded, idle-evicted)                     v
+-------+-----------------------+                +------------+-------------+
| BoundedKeyedRateLimiter       |                | MetricBucket (Padded)    |
+-------------------------------+                +--------------------------+
| - map: ConcurrentHashMap      |                | - epoch: AtomicLong      |
| - maxKeys: int                |                | - count, sum: LongAdder  |
| - idleTtlNanos: long          |                | - min, max: AtomicLong   |
| + tryAcquire(key, permits)    |                | - hist: PercentileSketch |
| + evictIdle(): int            |                +------------+-------------+
+-------------------------------+                             | embeds
                                                              v
                                                 +------------+-------------+
                                                 | <<interface>>            |
                                                 | PercentileSketch         |
                                                 +--------------------------+
                                                 | + record(val): void      |
                                                 | + mergeInto(dst): void   |
                                                 | + quantile(q): long      |
                                                 | + reset(): void          |
                                                 +--------------------------+
```

### Design Patterns Applied
| Pattern | Where Applied | Why It Matters Here |
| :--- | :--- | :--- |
| **Strategy** | `RateLimiter` (`GCRA` vs `RingBuffer`) & `PercentileSketch` (`Hdr` vs `DDSketch`) | Swaps accuracy/memory trade-offs cleanly without touching callers or registries. |
| **Dependency Injection** | `NanoClock` injected into all engines | Enables nanosecond-exact tests of bursts, rollovers, and wrap-around without sleeps. |
| **Pre-Allocated Ring Pool** | Fixed power-of-2 `MetricBucket[]` array | Eliminates per-event and per-second heap allocations (zero GC pauses). |
| **Striped Accumulation** | `LongAdder` inside `MetricBucket` | Eliminates CAS retry storms when 64 threads increment the same bucket simultaneously. |
| **Optimistic Read (Seqlock)** | `epoch` check before & after `snapshot()` | Delivers lock-free snapshots that detect and discard torn buckets during rollover. |

---

## 4. Part A Deep Dive: Sliding-Window Rate Limiter

How do we enforce *"at most `L` requests per rolling window `W`, with max burst `B`"* across 64 threads in under 100 nanoseconds without exploding RAM?

### Algorithm Trade-Off Matrix
| Approach | Time | Memory / Key | Accuracy & Burst Behavior | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Exact Sliding Window Log (`ArrayDeque<Long>`)** | `O(1)` amort., `O(N)` eviction spike | `O(L)` (~16–24 B * L) | 100% exact timestamps; requires per-key lock around dequeue/enqueue. | Tiny limits (`L <= 100`), strict legal audit quotas. |
| **B. Circular Ring-Buffer Bucketed Counter** | `O(1)` (`epoch & mask`) | `O(K)` (~1–2 KB for `K=64`) | Smooths fixed-window 2x boundary spike via weighted oldest bucket (`<= 1/K` error). | API quotas requiring explicit per-second sub-window counts. |
| **C. Lock-Free CAS GCRA (Virtual Token Bucket)** | **Strict `O(1)`** (1 CAS) | **Strict `O(1)`** (1 padded `AtomicLong`, 64B) | Equivalent to continuous Token Bucket; exact burst cap `B`, zero boundary spike. | **Chosen Default** for high-cardinality, sub-microsecond limiting. |

> **Why Exact Sliding Window Log Fails at Scale:** At `100,000 req/min`, an `ArrayDeque<Long>` stores 100K boxed timestamps (~2.4 MB **per single key**). Across 500K active keys that demands **>1 TB of RAM**, plus mutex contention on every request.

### Concrete Mechanics

#### 1. Monotonic Time (`System.nanoTime()`) & Signed Wrap-Around Safety
Never use `System.currentTimeMillis()` for sliding windows: an NTP adjustment stepping wall-clock time backward by 2 seconds produces negative elapsed deltas, freezing refills or indexing out-of-bounds buckets.

Always read monotonic time via `NanoClock` (`System::nanoTime`). Because `System.nanoTime()` starts at an arbitrary JVM-chosen origin—often negative—and wraps from `Long.MAX_VALUE` to `Long.MIN_VALUE` every 292 years:
- **NEVER** write `if (now >= deadline)` or `if (t1 < t2)`.
- **ALWAYS** compare signed differences: `if ((now - deadline) >= 0)` or `if ((t1 - t2) < 0)`. Two's-complement subtraction remains exact across the wrap boundary as long as the true elapsed span is under 292 years.

#### 2. Lock-Free CAS GCRA (Generic Cell Rate Algorithm)
Rather than running a background refill thread or storing a token counter + timestamp pair (which would require a lock or double-wide CAS), GCRA collapses the entire limiter state into **one 64-bit `AtomicLong`**: **`tat` (Theoretical Arrival Time)**—the future instant when the virtual bucket becomes completely empty again.

- `emissionInterval (T) = windowNanos / limit` (virtual time cost of 1 permit).
- `burstLimitNanos (tau) = burst * T` (max distance `tat` may run ahead of `now`).
- On `tryAcquire(permits)` at monotonic time `now`:
  1. `increment = permits * T`
  2. `base = ((now - oldTat) >= 0) ? now : oldTat` (wrap-safe `max(now, oldTat)`)
  3. `newTat = base + increment`
  4. If `(newTat - now) > burstLimitNanos`: **REJECT** with `retryAfter = (newTat - now) - burstLimitNanos`.
  5. Else execute `tatNanos.compareAndSet(oldTat, newTat)`: on success **ADMIT**; on contention spin with `Thread.onSpinWait()` and retry.

```text
GCRA Virtual Schedule (limit=10/s -> T=100ms, burst=3 -> tau=300ms)

  now=0ms   Req1 -> newTat=100ms  (100-0 <= 300)  ADMIT  [tat=100ms]
  now=0ms   Req2 -> newTat=200ms  (200-0 <= 300)  ADMIT  [tat=200ms]
  now=0ms   Req3 -> newTat=300ms  (300-0 <= 300)  ADMIT  [tat=300ms]
  now=0ms   Req4 -> newTat=400ms  (400-0 >  300)  REJECT (retry in 100ms)
  now=100ms Req5 -> newTat=400ms  (400-100<=300)  ADMIT  [tat=400ms]

Ring-Buffer Weighted Sliding Counter (W=60s, K=6 buckets of 10s each)
  [ b0: 12 ][ b1: 18 ][ b2: 9 ][ b3: 22 ][ b4: 15 ][ b5: 10 ]
     ^oldest (30% elapsed)                             ^current bucket
  estCount = round(b0 * 0.70) + b1 + b2 + b3 + b4 + b5
```

#### 3. Circular Ring-Buffer Sliding Counter (Alternative When Counts Per Slice Are Needed)
When requirements explicitly ask for a **bucketed sliding-window counter** instead of GCRA, pre-allocate a power-of-2 array of `N >= K + 2` epoch-stamped buckets (e.g., `K = 60` 1s buckets inside `N = 64` slots, indexed via `epoch & 63`). On check, sum the `K - 1` completed buckets plus `(1 - elapsedFraction) * oldestBucket` to smooth boundary bursts to `<= 1/K` error, then atomically increment the current bucket if below `limit`.

#### 4. Idle Key Eviction Without OOM Leaks or Lost-Update Races
An unbounded `ConcurrentHashMap<String, GcraRateLimiter>` leaks memory linearly under IP rotation or credential-stuffing attacks. Yet calling `map.remove(key)` naively from a background reaper creates a classic race:

- **The Lost-State Eviction Race:** Thread A calls `map.get(key)` and gets `entry`. Thread B (reaper) sees `entry` was idle and removes `key`. Thread A admits a request on the orphaned `entry`. Thread C arrives for `key`, inserts a fresh `entry`, and bypasses Thread A's consumed quota!
- **The Fix (Eviction Tombstone + Atomic `computeIfPresent` + Hard Cap):**
  1. Each `Entry` holds a `volatile boolean evicted` tombstone. Notice that for GCRA, `tatNanos` *already* tells us whether a key is both idle and fully replenished (`(now - tatNanos) >= idleTtlNanos`), saving an extra timestamp write on every request!
  2. On the **hot path**, `map.get(key)` is completely lock-free. If `entry != null && !entry.evicted`, invoke `tryAcquire()`. If `entry.evicted` flipped true concurrently, retry via `computeIfAbsent`.
  3. On **eviction**, run `map.computeIfPresent(key, (k, e) -> ...)` (which synchronizes per hash bin with `computeIfAbsent`): if idle, set `e.evicted = true` and return `null`.
  4. **DDoS Cardinality Cap (`maxKeys`):** Bound map size strictly; if `approxSize >= maxKeys` even after an eviction pass (or back with a Caffeine W-TinyLFU cache), route excess unknown keys through a shared `overflowLimiter` instead of letting the heap grow unbounded.

---

## 5. Part B Deep Dive: Concurrent Sliding-Window Log Metrics Aggregator

Now apply the same concurrency lens to telemetry: **64 producer threads** calling `record(latencyNanos)` at `20M+ ops/sec`, while monitoring scrapers query rolling `1m / 5m / 1h` `count, sum, avg, min, max, p50, p95, p99` every second.

### Why Naive Concurrency Collapses Under 64 Producer Threads
1. **Coarse Locking (`synchronized` / `ReentrantLock`):** 64 cores queue behind one futex, capping throughput at ~1–2M ops/sec with millisecond tail-latency stalls.
2. **Unstriped `AtomicLong` Counters:** Even lock-free `AtomicLong.incrementAndGet()` suffers severe **CAS cache-line bouncing** as 64 cores fight for exclusive (`M`-state) ownership of one 64-byte L1 line over the interconnect.
3. **Cache-Line False Sharing:** Even if Thread 1 writes `bucket[0].max` and Thread 2 reads `bucket[1].epoch`, placing them inside the same 64-byte cache line forces MESI invalidation ping-pong across cores—silently cutting throughput by 5–10x.

### Memory Layout & Cache-Line False-Sharing Mitigation

```text
BAD: False Sharing (Bucket 0 & Bucket 1 collide on one 64B L1 Cache Line)
+------------------------------------------------------------------------+
| Cache Line #0 (64 Bytes)  <-- Core 1 & Core 2 ping-pong MESI M/I state |
| [b0.epoch 8B][b0.min 8B][b0.max 8B][b1.epoch 8B][b1.min 8B][b1.max 8B] |
+------------------------------------------------------------------------+

GOOD: Oversized Lock-Free Ring (N=128 for K=60) + Padded 64B MetricBucket
+------------------------------------------------------------------------+
| Ring Buffer Array: MetricBucket[128]  (idx = (int)(epoch & 127))       |
|  [0]..[58]..[59]..[60..119 = Active 60s Window]..[120..127 = Grace]    |
+------------------------------------+-----------------------------------+
                                     | each slot isolated on own lines:
                                     v
+------------------------------------------------------------------------+
| Line A (64B): [pad 24B][ volatile epoch (8B) ][pad 32B]  (Read-mostly) |
+------------------------------------------------------------------------+
| Line B (64B): [pad 24B][ AtomicLong min (8B) ][pad 32B]  (Rare CAS)    |
+------------------------------------------------------------------------+
| Line C (64B): [pad 24B][ AtomicLong max (8B) ][pad 32B]  (Rare CAS)    |
+------------------------------------------------------------------------+
| Line D (64B): [ LongAdder count -> Cell[] striped per CPU core! ]      |
| Line E (64B): [ LongAdder sum   -> Cell[] striped per CPU core! ]      |
+------------------------------------------------------------------------+
| Line F+:      [ AtomicLogHistogram: AtomicLongArray (fixed ~7.5 KB) ]  |
+------------------------------------------------------------------------+
```

- **Why `LongAdder` beats `AtomicLong` by 8–12x:** `LongAdder` dynamically allocates an array of `@Contended`-padded `Cell` objects hashed by thread probe ID. All 64 producer threads update their *own* L1 cache line in parallel with zero cross-core invalidation. Only the infrequent `snapshot()` reader loops over `Cell[]` to sum them—shifting coordination off the hot write path onto the cold read path!
- **Why `min` / `max` stay blazingly fast with plain CAS:** Unlike `count` (mutated on 100% of writes), the running minimum or maximum of `M` random samples updates only `O(ln M)` times. Checking `if (val >= min.get()) return;` is a **shared read-only L1 cache hit** 99.99% of the time, generating virtually zero MESI write traffic.
- **Why explicit `long p1..p7` padding (or `@jdk.internal.vm.annotation.Contended`):** Padding guarantees `epoch` (read on every event) never shares a 64B cache line with `min`, `max`, or an adjacent ring slot. (Note: in production JVM flags, `@Contended` requires `-XX:-RestrictContended`, whereas explicit `long` padding in a class hierarchy works out of the box on every JVM!)

### Lock-Free Epoch Rollover Without Dirty-Reset Races
A subtle race destroys naive `K`-slot ring buffers: suppose `K = 60` 1-second buckets sit in a `60`-slot array. At `t = 60.000s`, Thread A (preempted at `t = 0.999s`) resumes and executes `b0.count.increment()` at the exact instant Thread B rolls `b0` to epoch `60` and calls `b0.count.reset()`. Thread A's 60-second-old event either corrupts epoch `60` or gets raced against Thread C's fresh write!

**Production Fix — Oversized Power-of-2 Ring (`N = nextPowerOf2(2 * K)`):**
- For a `K = 60` bucket window, allocate **`N = 128` slots** (`mask = 127`).
- Slot `targetEpoch & 127` was last active **128 seconds ago**—leaving a massive **68-second grace buffer** after it exited the 60-second window, guaranteeing zero live writers are still touching that slot when it is recycled.
- On the first write to a new epoch, competing threads race on a single CAS: `epoch.compareAndSet(oldEpoch, RESETTING)`.
  - **1 Winner** resets `count`, `sum`, `min`, `max`, and `histogram`, then performs a volatile release store `epoch.set(targetEpoch)`.
  - **Losers** execute `Thread.onSpinWait()` for ~1–5 microseconds until `epoch.get() == targetEpoch`, then run completely lock-free for the remaining 999,995 microseconds of that second!
- **Non-Blocking Reader Validation (Seqlock Pattern):** `snapshot()` checks `b.epoch.get() == e` *before* reading `count / sum / min / max / hist`, copies into a local scratch buffer, and re-verifies `b.epoch.get() == e` *after* reading. If a stop-the-world pause caused the slot to wrap mid-read, the torn bucket is cleanly discarded instead of polluting the metrics.

### Streaming Percentiles Trade-Off Matrix
Raw percentiles are **non-additive**: `avg(p99_bucket1, p99_bucket2) != global_p99`. Every bucket must embed a **mergeable quantile sketch**.

| Approach | Write Latency | RAM / Bucket | Accuracy & Mergeability | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Exact Sorted Array** | `O(1)` append, `O(M log M)` read | Unbounded `O(M)` | 100% exact; causes OOM & GC storms under burst. | Offline batch analytics. |
| **B. Reservoir Sampling (Vitter R)** | `O(1)` + RNG | Fixed `O(S)` | Weak `p99.9` tail accuracy; hard to weight-merge across unequal buckets. | Quick uniform histograms. |
| **C. T-Digest** | `O(log C)` + periodic compress | Very small (~2–8 KB) | Stellar extreme tails (`p99.99`), but centroid merging is stateful/mutex-bound. | Distributed SQL / Spark rollups. |
| **D. DDSketch (Datadog)** | `O(1)` (`log_gamma(v)`) | Small (~4–12 KB) | Guaranteed relative error (`<= alpha`) over unbounded values; additive merge. | Unbounded heavy-tailed metrics (bytes, dollars). |
| **E. HdrHistogram / Atomic Log-Linear Array** | **Strict `O(1)`** (bit-scan + atomic add) | Fixed (~7.5–32 KB) | Bounded relative error (2–3 sig digits) over `[1ns..Long.MAX]`; **zero alloc, lock-free `AtomicLongArray`**, exact `O(B)` merge! | **Chosen Default** for ultra-low-latency systems telemetry. |

> **Why Log-Linear Buckets (HdrHistogram-style) Crush the Hot Path:** Mapping a latency `v` to its bucket index requires zero floating-point math (`Math.log` is slow!) and zero heap allocation: extract `exp = 63 - Long.numberOfLeadingZeros(v)` (a single `LZCNT`/`BSR` CPU instruction!) plus the top `4` mantissa bits as `16` sub-buckets per power-of-2 octave. Covering the entire positive 64-bit integer range takes just `60 * 16 = 960` longs (**7.5 KB**) in one flat `AtomicLongArray`, capping relative error at `<= 3.1%`!

### Multi-Horizon Windows (`1m / 5m / 1h`)
Storing 3,600 1-second buckets for a 1-hour window burns `~27 MB` per metric. Instead, use **3 tiered rings** per metric with resolution matched to horizon:
- **`1m` tier:** `K = 60` buckets @ `1s` (`N = 128` slots, ~1 MB).
- **`5m` tier:** `K = 60` buckets @ `5s` (`N = 128` slots, ~1 MB).
- **`1h` tier:** `K = 60` buckets @ `60s` (`N = 128` slots, ~1 MB).

Either update all 3 tiers on `record()` (3 O(1) writes) or let a lightweight 1-second background rollup thread merge each finalized `1s` bucket into the `5s` and `60s` rings—keeping the producer hot path strictly 1 bucket update!

---

## 6. Clean Thread-Safe Production Java Code Skeleton

The Java 17+ skeleton below implements **Part A** (lock-free CAS GCRA + eviction-safe bounded registry) and **Part B** (oversized lock-free ring buffer with 64B cache-line padding, `LongAdder`, CAS `min/max`, and zero-alloc log-linear `AtomicLogHistogram`).

```java
package com.systems.lld.window;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;

// ===================== SHARED TIME & PART A ========================

@FunctionalInterface
public interface NanoClock {
    long nanoTime();
    NanoClock SYSTEM = System::nanoTime;
}

public record RateLimitDecision(boolean allowed, long remainingPermits, long retryAfterNanos) {}

public interface RateLimiter {
    RateLimitDecision tryAcquire(int permits);
    default RateLimitDecision tryAcquire() { return tryAcquire(1); }
}

/** Lock-free CAS GCRA: strict O(1) time & RAM; immune to NTP jumps & wrap-around. */
public final class GcraRateLimiter implements RateLimiter {
    private final NanoClock clock;
    private final long emissionIntervalNanos, burstLimitNanos;

    // 64B cache-line padding isolates hot tatNanos from adjacent heap fields
    @SuppressWarnings("unused") private long p1, p2, p3, p4, p5, p6, p7;
    private final AtomicLong tatNanos;
    @SuppressWarnings("unused") private long q1, q2, q3, q4, q5, q6, q7;

    public GcraRateLimiter(long limitPerWindow, long windowNanos, long burst, NanoClock clock) {
        if (limitPerWindow <= 0 || windowNanos <= 0 || burst <= 0) throw new IllegalArgumentException();
        this.clock = clock;
        this.emissionIntervalNanos = Math.max(1L, windowNanos / limitPerWindow);
        this.burstLimitNanos = Math.multiplyExact(burst, this.emissionIntervalNanos);
        this.tatNanos = new AtomicLong(clock.nanoTime());
    }

    @Override
    public RateLimitDecision tryAcquire(int permits) {
        if (permits <= 0) throw new IllegalArgumentException("permits > 0");
        final long increment = Math.multiplyExact((long) permits, emissionIntervalNanos);
        if (increment > burstLimitNanos) {
            return new RateLimitDecision(false, 0, increment - burstLimitNanos);
        }
        while (true) {
            final long now = clock.nanoTime();
            final long oldTat = tatNanos.get();
            // Wrap-safe comparison: (now - oldTat) >= 0 means virtual bucket is empty
            final long base = (now - oldTat >= 0) ? now : oldTat;
            final long newTat = base + increment;
            final long aheadNanos = newTat - now;
            if (aheadNanos > burstLimitNanos) {
                long avail = Math.max(0L, (burstLimitNanos - (base - now)) / emissionIntervalNanos);
                return new RateLimitDecision(false, avail, aheadNanos - burstLimitNanos);
            }
            if (tatNanos.compareAndSet(oldTat, newTat)) {
                return new RateLimitDecision(true, (burstLimitNanos - aheadNanos) / emissionIntervalNanos, 0L);
            }
            Thread.onSpinWait();
        }
    }

    boolean isIdleSince(long nowNanos, long idleTtlNanos) {
        return (nowNanos - tatNanos.get()) >= idleTtlNanos;
    }
}

/** Bounded per-key Rate Limiter registry with race-safe idle key eviction. */
public final class BoundedKeyedRateLimiter {
    private static final class Entry {
        final GcraRateLimiter limiter;
        volatile boolean evicted = false;
        Entry(GcraRateLimiter limiter) { this.limiter = limiter; }
    }

    private final ConcurrentHashMap<String, Entry> store = new ConcurrentHashMap<>();
    private final AtomicInteger approxSize = new AtomicInteger();
    private final long limit, windowNanos, burst, idleTtlNanos;
    private final int maxKeys;
    private final NanoClock clock;
    private final GcraRateLimiter overflowLimiter;

    public BoundedKeyedRateLimiter(long limit, long windowNanos, long burst,
                                   int maxKeys, long idleTtlNanos, NanoClock clock) {
        this.limit = limit; this.windowNanos = windowNanos; this.burst = burst;
        this.maxKeys = maxKeys; this.idleTtlNanos = idleTtlNanos; this.clock = clock;
        this.overflowLimiter = new GcraRateLimiter(limit, windowNanos, burst, clock);
    }

    public RateLimitDecision tryAcquire(String key, int permits) {
        for (int attempt = 0; attempt < 2; attempt++) {
            Entry e = store.get(key); // Lock-free fast path
            if (e != null && !e.evicted) return e.limiter.tryAcquire(permits);
            if (approxSize.get() >= maxKeys) {
                evictIdle();
                if (approxSize.get() >= maxKeys) return overflowLimiter.tryAcquire(permits);
            }
            Entry created = store.computeIfAbsent(key, k -> {
                approxSize.incrementAndGet();
                return new Entry(new GcraRateLimiter(limit, windowNanos, burst, clock));
            });
            if (!created.evicted) return created.limiter.tryAcquire(permits);
        }
        return overflowLimiter.tryAcquire(permits);
    }

    public int evictIdle() {
        final long now = clock.nanoTime();
        int removed = 0;
        for (String key : store.keySet()) {
            boolean[] didRemove = {false};
            store.computeIfPresent(key, (k, e) -> {
                if (e.limiter.isIdleSince(now, idleTtlNanos)) {
                    e.evicted = true; didRemove[0] = true; approxSize.decrementAndGet();
                    return null; // Synchronized per-bin with computeIfAbsent
                }
                return e;
            });
            if (didRemove[0]) removed++;
        }
        return removed;
    }
}

// ============= PART B: CONCURRENT LOG METRICS AGGREGATOR ===========

public record WindowSnapshot(
        long count, long sum, double avg, long min, long max,
        long p50, long p95, long p99, long p999) {}

/**
 * Zero-allocation, lock-free log-linear histogram (HdrHistogram-style).
 * 16 sub-buckets per power-of-2 -> max ~3.1% relative error, fixed 7.5 KB RAM.
 */
final class AtomicLogHistogram {
    private static final int SUB_BITS = 4;                  // 16 sub-buckets/octave
    private static final int SUB_COUNT = 1 << SUB_BITS;
    static final int TOTAL_BUCKETS = 60 * SUB_COUNT;        // 960 longs = 7.5 KB
    private final AtomicLongArray counts = new AtomicLongArray(TOTAL_BUCKETS);

    static int bucketIndex(long value) {
        if (value <= 0) return 0;
        if (value < SUB_COUNT) return (int) value;
        int exp = 63 - Long.numberOfLeadingZeros(value);    // Single LZCNT instruction
        int shift = exp - SUB_BITS;
        int sub = (int) ((value >>> shift) & (SUB_COUNT - 1));
        int idx = ((exp - SUB_BITS + 1) << SUB_BITS) + sub;
        return Math.min(idx, TOTAL_BUCKETS - 1);
    }

    static long bucketUpperBound(int idx) {
        if (idx < SUB_COUNT) return idx;
        int exp = (idx >>> SUB_BITS) + SUB_BITS - 1;
        int sub = idx & (SUB_COUNT - 1);
        long base = (1L << exp) | ((long) sub << (exp - SUB_BITS));
        return base + ((1L << (exp - SUB_BITS)) - 1L);
    }

    void record(long value) { counts.getAndIncrement(bucketIndex(value)); }

    void reset() {
        for (int i = 0; i < TOTAL_BUCKETS; i++) counts.set(i, 0L);
    }

    void mergeInto(long[] target) {
        for (int i = 0; i < TOTAL_BUCKETS; i++) target[i] += counts.get(i);
    }

    static long quantile(long[] merged, long totalCount, double q) {
        if (totalCount == 0) return 0L;
        long targetRank = Math.max(1L, (long) Math.ceil(q * totalCount));
        long acc = 0L;
        for (int i = 0; i < TOTAL_BUCKETS; i++) {
            acc += merged[i];
            if (acc >= targetRank) return bucketUpperBound(i);
        }
        return bucketUpperBound(TOTAL_BUCKETS - 1);
    }
}

/**
 * Lock-free oversized ring-buffer sliding-window metrics aggregator.
 * Zero mutexes and zero heap allocation on record().
 */
public final class LockFreeMetricsAggregator {
    private static final long UNINIT = -1L;
    private static final long RESETTING = -2L;

    /** Cache-line padded bucket eliminating false sharing across ring slots. */
    private static final class MetricBucket {
        @SuppressWarnings("unused") long p1, p2, p3, p4, p5, p6, p7;
        final AtomicLong epoch = new AtomicLong(UNINIT);
        @SuppressWarnings("unused") long q1, q2, q3, q4, q5, q6, q7;
        final AtomicLong min = new AtomicLong(Long.MAX_VALUE);
        @SuppressWarnings("unused") long r1, r2, r3, r4, r5, r6, r7;
        final AtomicLong max = new AtomicLong(Long.MIN_VALUE);
        @SuppressWarnings("unused") long s1, s2, s3, s4, s5, s6, s7;

        final LongAdder count = new LongAdder(); // Striped per-CPU Cell[]
        final LongAdder sum = new LongAdder();   // Striped per-CPU Cell[]
        final AtomicLogHistogram hist = new AtomicLogHistogram();

        void resetFor(long newEpoch) {
            count.reset(); sum.reset();
            min.set(Long.MAX_VALUE); max.set(Long.MIN_VALUE);
            hist.reset();
            epoch.set(newEpoch); // Volatile release store publishes clean bucket
        }

        void updateMin(long val) {
            long cur; while (val < (cur = min.get()) && !min.compareAndSet(cur, val)) {}
        }

        void updateMax(long val) {
            long cur; while (val > (cur = max.get()) && !max.compareAndSet(cur, val)) {}
        }
    }

    private final NanoClock clock;
    private final long originNanos, bucketWidthNanos;
    private final int windowBuckets, mask;
    private final MetricBucket[] ring;

    public LockFreeMetricsAggregator(int windowBuckets, long bucketWidthNanos, NanoClock clock) {
        if (windowBuckets <= 0 || bucketWidthNanos <= 0) throw new IllegalArgumentException();
        this.clock = clock;
        this.originNanos = clock.nanoTime();
        this.bucketWidthNanos = bucketWidthNanos;
        this.windowBuckets = windowBuckets;
        // Oversize ring >= 2x window (power of 2) for safe lock-free slot reuse
        int capacity = Integer.highestOneBit(Math.max(windowBuckets * 2, 8) - 1) << 1;
        this.mask = capacity - 1;
        this.ring = new MetricBucket[capacity];
        for (int i = 0; i < capacity; i++) this.ring[i] = new MetricBucket();
    }

    public void record(long value) { record(value, clock.nanoTime()); }

    public void record(long value, long eventNanos) {
        final long nowEpoch = Math.max(0L, (clock.nanoTime() - originNanos) / bucketWidthNanos);
        final long targetEpoch = (eventNanos - originNanos) / bucketWidthNanos;
        if (targetEpoch < 0 || targetEpoch <= nowEpoch - windowBuckets || targetEpoch > nowEpoch + 1) {
            return; // Drop events outside rolling window or unreasonably in the future
        }
        final MetricBucket b = ring[(int) (targetEpoch & mask)];
        while (true) {
            final long cur = b.epoch.get();
            if (cur == targetEpoch) {
                b.count.increment(); b.sum.add(value);
                b.updateMin(value); b.updateMax(value);
                b.hist.record(value);
                return;
            }
            if (cur > targetEpoch) return; // Late event lost race to newer epoch
            if (cur != RESETTING && b.epoch.compareAndSet(cur, RESETTING)) {
                b.resetFor(targetEpoch);
                continue;
            }
            Thread.onSpinWait();
        }
    }

    public WindowSnapshot snapshot() {
        final long endEpoch = Math.max(0L, (clock.nanoTime() - originNanos) / bucketWidthNanos);
        final long startEpoch = Math.max(0L, endEpoch - windowBuckets + 1);

        long totalCount = 0L, totalSum = 0L;
        long globalMin = Long.MAX_VALUE, globalMax = Long.MIN_VALUE;
        long[] mergedHist = new long[AtomicLogHistogram.TOTAL_BUCKETS];
        long[] scratch = new long[AtomicLogHistogram.TOTAL_BUCKETS];

        for (long e = startEpoch; e <= endEpoch; e++) {
            final MetricBucket b = ring[(int) (e & mask)];
            if (b.epoch.get() != e) continue; // Idle bucket, no samples

            Arrays.fill(scratch, 0L);
            long c = b.count.sum();
            long s = b.sum.sum();
            long mn = b.min.get();
            long mx = b.max.get();
            b.hist.mergeInto(scratch);

            // Optimistic seqlock check: ensure bucket did not roll mid-read
            if (b.epoch.get() != e || c == 0) continue;

            totalCount += c;
            totalSum += s;
            if (mn < globalMin) globalMin = mn;
            if (mx > globalMax) globalMax = mx;
            for (int i = 0; i < mergedHist.length; i++) mergedHist[i] += scratch[i];
        }

        if (totalCount == 0) {
            return new WindowSnapshot(0, 0, 0.0, 0, 0, 0, 0, 0, 0);
        }
        return new WindowSnapshot(
                totalCount, totalSum, (double) totalSum / totalCount,
                globalMin, globalMax,
                AtomicLogHistogram.quantile(mergedHist, totalCount, 0.50),
                AtomicLogHistogram.quantile(mergedHist, totalCount, 0.95),
                AtomicLogHistogram.quantile(mergedHist, totalCount, 0.99),
                AtomicLogHistogram.quantile(mergedHist, totalCount, 0.999));
    }
}
```

---

## 7. Concurrency Edge Cases, Starvation & Failure Modes

| Edge Case / Failure Mode | What Breaks Naively | Concrete Engineering Mitigation |
| :--- | :--- | :--- |
| **Out-of-Order / Late Timestamps** | A delayed log arrives 45s late; naive code writes into the current bucket or throws `ArrayIndexOutOfBounds`. | Derive `targetEpoch` from `eventNanos`. If inside `[nowEpoch - K + 1, nowEpoch]`, index straight into `targetEpoch & mask`; if older than `K`, increment `droppedLateEvents` and drop cleanly. |
| **Fixed-Window 2x Burst Spike** | A 100 req/min fixed counter allows 100 reqs at `00:59` and 100 at `01:00` (200 in 2s). | Use **GCRA** (strictly caps burst to `B` at every instant) or **weighted sliding-window buckets** (bounds boundary error to `<= 1/K`). |
| **Extreme Single-Key CAS Starvation** | 64 threads hammer 1 hot tenant's `tatNanos`; CAS loop burns CPU and starves threads. | Emit `Thread.onSpinWait()` (x86 `PAUSE` / ARM `YIELD`), add bounded jittered backoff after 4 failed retries, or lease thread-local micro-batches of `P` permits for ultra-hot global keys. |
| **Torn Snapshot During Rollover** | Reader reads `count` from epoch `E` and `sum` post-reset from epoch `E + N`, producing bogus `avg`. | Oversized ring (`N >= 2K`) separates writers from recycled slots; **seqlock double-check** (`b.epoch.get() == e` before and after read) discards any torn bucket cleanly. |
| **Idle Gap Longer Than Window** | Zero traffic for 10 minutes leaves stale counts sitting in ring slots that pollute `snapshot()`. | Every slot stores its exact 64-bit `epoch`; `snapshot()` ignores any slot where `b.epoch.get() != expectedEpoch`—zero background cleanup timer required. |
| **Unbounded Cardinality / OOM** | Attacker floods random `X-API-Key` or URL paths, exhausting JVM heap. | Enforce hard `maxKeys` cap + periodic `evictIdle()` + fallback to a shared `overflowLimiter` (Part A) or `"__other__"` rollup bucket (Part B). |

---

## 8. Interviewer Curveballs & Follow-Up Drills

**Q1: In `LockFreeMetricsAggregator`, why didn't we just use `ThreadLocal<MetricBucket>` to eliminate all cross-thread contention?**
> Pure `ThreadLocal` breaks under **dynamic thread pools and Java virtual threads (Project Loom)**: short-lived threads leak buckets unless explicitly deregistered, and `snapshot()` turns into an `O(T * B)` scan across thousands of threads. `LongAdder` already stripes by CPU core count (`<= Runtime.availableProcessors()`), keeping both write latency and snapshot scans bounded to `O(cores)` rather than `O(threads)`.

**Q2: What if a single `AtomicLogHistogram` bin (e.g., the `1ms` latency bin) becomes a CAS hot spot under 64 threads?**
> For extreme >50M ops/sec workloads (HFT matching engines or Rubrik I/O paths), shard `counts` across `4–8` cache-line-padded `AtomicLongArray` stripes indexed by `ThreadLocalRandom` probe (or `Thread.currentThread().threadId() & 7`), or use **HdrHistogram's `Recorder` double-buffer pattern**: producers increment the active half while readers atomically flip active/inactive halves and drain after a quiescent grace period.

**Q3: `GcraRateLimiter` computes `emissionInterval = windowNanos / limit`. What if integer division truncates precision (e.g., `limit = 3` per `1000ns`)?**
> Truncating `1000 / 3 = 333ns` causes a `0.1%` rate drift (`3.003` instead of `3.0`). Fix it via **fixed-point scaling** (represent virtual time in sub-nanosecond ticks or scale numerator/denominator by `1024`) so division stays exact while preserving single-word 64-bit CAS on `tat`.

**Q4: How do you update a tenant's rate limit dynamically at runtime (e.g., upgrading 100 RPS -> 1,000 RPS) without dropping in-flight traffic?**
> Pack `(emissionIntervalNanos, burstLimitNanos)` into an immutable `record Policy` stored in a `volatile` field on `GcraRateLimiter`. Because `tatNanos` is a pure virtual timestamp, swapping `Policy` takes effect atomically on the very next `tryAcquire()`. When *downgrading* a quota sharply, clamp `(oldTat - now)` to the new `burstLimitNanos` so a sudden reduction doesn't accidentally lock the tenant out for hours.

**Q5: How do you protect against `System.nanoTime()` anomalies on misconfigured multi-socket NUMA VMs?**
> Modern Linux exposes synchronized invariant TSC via vDSO (`clock_gettime(CLOCK_MONOTONIC)`, ~15–20 ns, no kernel syscall). On legacy VMs where TSC drifts across sockets, maintain a monotonic watermark (`lastNow = max(lastNow, clock.nanoTime())`) or rely on GCRA's `(now - oldTat >= 0)` guard so a slight clock stall never deadlocks admission or produces negative bucket indices.

**Q6: How does this in-process design extend cleanly to a distributed cluster of 50 API gateway pods?**
> Keep the **in-process GCRA / Ring Buffer as an L1 fast-path** (rejecting abusive spikes in `< 100 ns` with zero network hops), paired with an **async L2 batch sync** to Redis (or gossip) every `50–100ms`—or lease micro-batches of `N` tokens per pod from Redis. You trade tiny bounded overshoot (`<= 1–2%`) for 100x lower Redis QPS and complete immunity to Redis tail-latency hiccups.

---

## 9. 30-Second Quick-Recall Cheat Sheet

| Component / Topic | Key Production Choice & Core Invariant |
| :--- | :--- |
| **Time Source** | Always `System.nanoTime()` behind `NanoClock`; compare signed deltas `(a - b) >= 0` (wrap-safe & NTP-safe). |
| **Part A: Default Algorithm** | **Lock-Free CAS GCRA** (`AtomicLong tatNanos`): strict `O(1)` time, `O(1)` RAM, exact burst `B`, zero boundary spike. |
| **Part A: Bucketed Variant** | Power-of-2 ring of `K` epoch buckets + weighted oldest bucket interpolation (`<= 1/K` boundary error). |
| **Part A: Idle Key Eviction** | Lock-free `map.get()` hot path + `volatile evicted` tombstone + atomic `computeIfPresent` reaper + `maxKeys` cap. |
| **Part B: Ring Buffer** | **Oversized power-of-2 ring (`N >= 2K`)** via `epoch & mask`; CAS rollover (`old -> RESETTING -> target`) eliminates reset races. |
| **Part B: Contention & Cache** | **64B cache-line padding** per hot atomic field; **`LongAdder`** striped counters for `count`/`sum`; read-mostly CAS for `min`/`max`. |
| **Part B: Percentiles** | Fixed **7.5 KB `AtomicLogHistogram` (HdrHistogram-style)** per bucket (`LZCNT` O(1) zero-alloc write, exact `O(B)` merge); DDSketch if unbounded. |
| **Part B: Reader Consistency** | **Lock-free optimistic snapshot** (seqlock double-check `b.epoch.get() == e` before and after reading bucket fields). |
| **Multi-Horizon (`1m/5m/1h`)** | Tiered rings (`60x1s`, `60x5s`, `60x60s`) with background rollup—constant RAM & zero extra write-path latency. |
