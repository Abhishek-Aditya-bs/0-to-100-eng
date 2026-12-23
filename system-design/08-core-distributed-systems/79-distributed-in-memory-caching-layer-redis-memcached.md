# Design a Distributed In-Memory Caching Layer (like Redis / Memcached)

> **Target Context:** Caching Infrastructure (Apple, Goldman Sachs, Netflix, Salesforce, Amazon, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed In-Memory Caching Layer sits between latency-sensitive application fleets and disk-backed persistent databases, serving hot reads and ephemeral state directly from RAM across hundreds of nodes. At hyper-scale platforms like Netflix (EVCache), Meta (Memcache/TAO), Amazon (ElastiCache), Apple, and Goldman Sachs, the cache is not a minor optimization—it is a load-bearing structural shield that absorbs **95–99% of read traffic** at **sub-millisecond p99 latency**. If the cache hit ratio drops from 99% to 90%, traffic hitting downstream OLTP databases jumps **10x instantly**, triggering cascading outages.

Three core architectural tensions make building and operating a distributed cache notoriously difficult at scale:

1. **Sub-Millisecond Tail Latency (`< 1ms` p99) vs. Massive Throughput (`50M+ ops/sec`):** A single slow lock acquisition, stop-the-world hash table resize, `fork()` page-table stall, or O(N) command on one node spikes p99 latency across an entire fan-out request tree. Achieving millions of operations per second requires lock-free or single-threaded event loops, zero-copy wire framing, and strict memory allocator discipline.
2. **Elastic Horizontal Scaling vs. Hit-Ratio Stability & Zero-Downtime Resharding:** Adding or removing shards in a 200-shard fleet must not invalidate the cluster's working set or freeze live traffic. Moving gigabytes of live, mutating keys between nodes without losing writes, breaking multi-key operations, or dropping hit rates below SLA demands careful hash-slot partitioning and incremental migration protocols.
3. **High Availability & Hit Ratio vs. Cache-DB Consistency & Disaster Amplification:** Because RAM is volatile and decoupled from the primary database's transaction log, dual writes inevitably race, keys expire in waves, and celebrity hot keys crush individual shards. Preventing stale overwrites, thundering herds, and cache avalanches requires explicit coherence protocols (leases, CDC invalidation) and multi-tier defenses.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Core Key-Value & Data Structure Operations:** Support `GET`, `SET` (with optional `TTL`, `NX`/`XX`, and `CAS` version checks), `DELETE`, batched `MGET`/`MSET`, atomic counters (`INCR`/`DECR`), and rich structures (Hashes, Sets, Sorted Sets) for sessions, feeds, and leaderboards.
2. **Bounded Memory & Automated Eviction / Expiration:** Enforce strict per-node and per-tenant RAM ceilings via high-hit-rate eviction policies (Sampled LRU / W-TinyLFU) alongside accurate TTL expiration without blocking live requests.
3. **Horizontal Partitioning & Live Resharding:** Partition TB-scale datasets transparently across hundreds of shards with automatic request routing and zero-downtime shard addition, removal, or rebalancing.
4. **Coherence Primitives:** Provide native concurrency primitives—such as **Lease Tokens** (`LEASE_GET`/`LEASE_SET`) or Compare-And-Swap (`CAS`)—plus CDC-driven invalidation hooks to prevent stale cache writes and stampedes.
5. **High Availability & Optional Warm-Restart Persistence:** Replicate primary shards asynchronously to cross-AZ replicas for fast automatic failover, with configurable point-in-time snapshots (RDB) or append-only logs (AOF) for fast warm recovery.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **50M+ ops/sec peak** (45M reads/sec, 5M writes/sec; 90:10 read-heavy) across the fleet. |
| **Latency** | **< 0.5ms p50**, **< 1ms p99** intra-AZ for single-key `GET`/`SET` (payload <= 4 KB). |
| **Scale (Memory)** | **10+ TB hot working set** across **30–40 TB** total provisioned fleet RAM (with replication & headroom). |
| **Availability** | **99.99%** cluster availability; single-node or single-AZ failure recovers in **< 15s** with graceful degradation on miss. |
| **Consistency Model** | **Linearizable per-key** on a primary shard; **eventual consistency** across read replicas and multi-region pools; **lease-guarded coherence** with origin DBs. |
| **Multi-Tenancy & Security** | Namespace/ACL isolation, per-tenant memory & QPS quotas, TLS 1.3 in transit, optional client-side envelope encryption for PII. |

### Out of Scope
- Multi-shard distributed ACID transactions or relational SQL query execution (belongs in OLTP databases like PostgreSQL/Spanner).
- Zero-data-loss (`RPO = 0`) primary system-of-record durability across simultaneous multi-AZ failure (cache is an accelerator; origin DB remains ground truth).
- Edge CDN static media/object caching (e.g., CloudFront/Akamai for video chunks and images).

---

## 3. Back-of-the-Envelope Estimations

Assume a global platform at **Amazon / Netflix / Apple** scale serving **50M peak ops/sec** over a **10 billion key** active working set.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Peak Throughput** | 90% reads (45M/s) + 10% writes (5M/s) | **50M ops/sec peak (~20M avg)** |
| **Avg Item Size** | 1 KB value + 64 B key + ~136 B header/allocator overhead | **~1.2 KB effective / item** |
| **Logical Working Set** | 10B active keys x 1.2 KB | **~12 TB logical RAM** |
| **Fleet RAM (RF=2 + Headroom)** | 12 TB / 0.67 (33% fragmentation/CoW buffer) x 2 copies | **~36 TB provisioned RAM** |
| **Shard Count (CPU-Driven)** | 50M ops/sec / 250K ops/sec safe ceiling per primary | **200 Shards** (200 Prim + 200 Rep) |
| **RAM per Instance** | 36 TB / 400 instances (200 Primaries + 200 Replicas) | **~90 GB used** (128 GB node/proc) |
| **Aggregate Network Egress** | 50M ops/sec x 1.2 KB | **~60 GB/s (~480 Gbps)** |
| **Per-Shard Network Egress** | 480 Gbps / 200 shards (split across Prim + Rep if read-scaled) | **~2.4 Gbps / shard** |

### Architectural Implications
- **CPU & Tail Latency—Not Just RAM—Dictate Shard Count:** Storing 12 TB logical RAM could theoretically fit on 24 massive 512 GB nodes, yet those 24 nodes would each face **2.1M ops/sec** and completely choke on CPU and NIC interrupts. Sizing to **200 shards** caps each primary at **250K ops/sec** (or **125K ops/sec** when replicas absorb read traffic), preserving `< 1ms` p99 latency. Because Redis executes commands on a single thread, physical 32-core / 256 GB hosts typically run **2–4 pinned cache processes** rather than one giant instance.
- **33%+ Memory Headroom Is Non-Negotiable:** Running RAM at 95% triggers continuous eviction thrashing, allocator fragmentation, and instant OOM kills the moment a background snapshot invokes `fork()` Copy-on-Write.
- **Network Framing & Pipelining Matter:** At **480 Gbps** and **50M packets/sec**, HTTP/JSON serialization would burn 60%+ of CPU cycles. We need persistent TCP connections, compact binary/RESP3 framing, and client-side command pipelining to amortize syscalls.

---

## 4. Core Entities, Internal Memory Layout & Data Model

Unlike disk-oriented B-Trees or LSM-Trees, an in-memory cache engine optimizes for **CPU L1/L2 cache-line locality, O(1) lookups, minimal per-key metadata overhead, and zero stop-the-world pauses**.

### Core Engine Entities & Memory Ownership
| Entity | Location | Responsibility |
| :--- | :--- | :--- |
| **Main Keyspace Dictionary (`dict`)** | Shard RAM | Open-chained hash table mapping `key -> Entry`. Maintains **two tables (`ht[0]`, `ht[1]`)** for non-blocking incremental rehashing. |
| **Entry Metadata Header** | Shard RAM (per key) | Compact 24–32 B header holding `type/encoding`, `24-bit LRU/LFU clock`, `cas_version` / `lease_token`, and pointer to payload. |
| **Expires Dictionary** | Shard RAM | Secondary hash table holding only keys with TTLs (`key -> expire_epoch_ms`), avoiding full-keyspace scans during active expiry. |
| **Memory Allocator (`jemalloc` / Slabs)** | Shard Process | Eliminates `glibc malloc` fragmentation via fixed size classes (`jemalloc` arenas in Redis; 1 MB Slab Pages in Memcached). |
| **Cluster Slot Map & Epoch** | Control Plane + Nodes | Maps all **16,384 hash slots** to `(primary_node, replica_nodes, config_epoch, migration_state)`. |

### Compact In-Memory Object Layout (Per Key)
```text
+----------------------------------------------------------------------+
| Main Hash Bucket -> Entry Node (~32 B metadata + key + value)        |
+----------------------------------------------------------------------+
| [Key Ptr]      -> SDS / length-prefixed byte string (e.g. "u:42")    |
| [Type | Enc]   -> 4b type (STR/HASH/ZSET) | 4b encoding (INT/EMBSTR) |
| [LRU / LFU]    -> 24b timestamp (LRU) OR 16b decay-min + 8b Morris   |
| [CAS / Lease]  -> 64b monotonic version or active lease token        |
| [Expire Ptr]   -> Optional entry in expires_dict (epoch_ms)          |
| [Value Ptr]    -> Inline embstr (<= 44 B) OR slab/jemalloc payload   |
+----------------------------------------------------------------------+
```

### Memory Allocator Trade-Off: `jemalloc` vs. Slab Allocation
- **Redis (`jemalloc` + Type-Specific Encodings):** Uses `jemalloc` size classes and compact encodings (`int` for numeric strings, `listpack` for small hashes/sorted sets under 128 entries) to slash pointer overhead by 5x. Risk: varied value sizes over weeks can cause external fragmentation (`RSS / used_memory > 1.5`), mitigated by **active defragmentation** (background incremental copying of fragmented allocations).
- **Memcached (Slab Allocator):** Pre-allocates RAM in **1 MB pages**, carving each page into fixed-size **chunks** (e.g., 96 B, 120 B, 152 B... growing by factor `1.25x`). Zero external fragmentation and O(1) allocation! Risk: **Slab Calcification**—if workload shifts from 1 KB objects to 4 KB objects after all pages are locked into the 1 KB slab class, 4 KB keys evict aggressively while 1 KB pages sit stale. Mitigated by **Slab Automove / Rebalancer** migrating cold pages across classes.

---

## 5. API & Wire Protocol Contract

On the hot path (`< 1ms` p99), clients never speak REST/JSON. They maintain persistent multiplexed TCP connections using a compact framed wire protocol (**RESP3** for Redis-like rich types, or **Memcached Binary Protocol** with fixed 24-byte headers).

### 1. Core Read/Write & Optimistic Concurrency (`CAS`)
```text
# Single-key read (returns value + 64-bit CAS version)
GETS  tenant_a:user:42:profile
-> VALUE 512 cas=9081723  <512 raw bytes>

# Conditional write (succeeds only if CAS matches; prevents lost update)
CAS   tenant_a:user:42:profile  ttl=300  cas=9081723  <512 bytes>
-> STORED | EXISTS (conflict -> caller re-reads & retries)

# Pipelined / batched read (amortizes RTT across 50 keys in 1 packet)
MGET  {u:42}:profile  {u:42}:prefs  {u:42}:flags
-> [val1, val2, nil]
```
*(Notice the `{u:42}` **hash tag**: only the substring inside `{}` is hashed, guaranteeing all three keys land on the same shard so `MGET` executes in a single network hop.)*

### 2. Lease-Guarded Cache-Aside Contract (Meta Memcache Pattern)
```text
# 1. Read returns value on HIT, or a 64-bit lease_token on MISS
LEASE_GET  prod:sku:9981
-> HIT   <payload>
-> MISS  lease_token=7741092   # 1st miss gets token; concurrent misses
-> HOT_MISS  retry_after_ms=10 # get HOT_MISS to coalesce herd!

# 2. Only valid, un-invalidated lease_token can populate the key
LEASE_SET  prod:sku:9981  ttl=600  lease_token=7741092  <payload>
-> STORED | STALE_LEASE_REJECTED
```

### 3. Cluster Topology & Live Migration Redirects
```text
# Client bootstraps or refreshes slot map from any node or Control Plane
CLUSTER SLOTS
-> [ [0..81, prim=10.0.1.1:6379, rep=10.0.2.1:6379, epoch=42], ... ]

# Permanent ownership change (client updates local slot table)
-> -MOVED 3999 10.0.1.8:6379

# Transient in-flight slot migration (client retries ONCE on target)
-> -ASK   3999 10.0.1.8:6379
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture uses a **two-tier cache hierarchy** (tiny in-process L1 micro-cache for ultra-hot keys + 200-shard distributed L2 RAM fleet) backed by a **Control Plane** for topology/failover and a **CDC Invalidation Pipeline** to keep caches aligned with origin databases.

```text
+----------------------------------------------------------------------+
| Application Fleet (Stateless API / Microservice Pods)                |
|  +-----------------------+    +-----------------------------------+  |
|  | L1 In-Process Cache   |    | Smart Cache Client / Sidecar      |  |
|  | (Tiny 1-5s TTL, W-LFU)|    | (Slot Map, Singleflight, Pool)    |  |
|  +-----------+-----------+    +-----------------+-----------------+  |
+--------------|----------------------------------|--------------------+
               | (L1 Miss)                        | (Optional Proxy:
               +--------------------------------->|  Mcrouter / Envoy)
                                                  v
               +----------------------------------+--------------------+
               |                                                       |
               v (Topology / Failover)               (Direct 1-Hop TCP)|
+--------------+--------------+                                        |
| Control Plane / Config Svc  |                                        |
| (etcd/Raft or Gossip Bus:   |                                        |
|  16,384 Slots, Quotas, ACL) |                                        |
+--------------+--------------+                                        |
               | (Heartbeat / Promotion)                               |
               v                                                       v
+----------------------------------------------------------------------+
| Distributed L2 Cache Data Plane (200 Shards x 2 AZs = 400 Instances) |
|  +------------------------+          +------------------------+      |
|  | Shard 001 (Slots 0-81) |          | Shard 200 (16302-16383)|      |
|  | [Primary AZ-a]         |   ...    | [Primary AZ-b]         |      |
|  |    | (Async Repl)      |          |    | (Async Repl)      |      |
|  | [Replica AZ-b]         |          | [Replica AZ-c]         |      |
|  +-----------+------------+          +-----------+------------+      |
+--------------|-----------------------------------|-------------------+
               | (Cache Miss / Lease Fill)         ^ (Async DELETE)
               v                                   |
+--------------+--------------+        +-----------+------------+
| Origin Databases (OLTP)     |-(WAL)->| CDC Invalidation Bus   |
| (Postgres / MySQL / Dynamo) |        | (Debezium -> Kafka)    |
+-----------------------------+        +------------------------+
```

### Read Path Walkthrough (Cache-Aside + L1/L2 + Lease)
1. **L1 Micro-Cache Check:** The application checks its local in-process L1 cache (bounded to ~64 MB, 1–5s TTL, storing only detected hot keys). If hit, returns in **< 10 microseconds** with zero network I/O.
2. **Slot Routing:** On L1 miss, the Smart Client (or sidecar proxy like Mcrouter/Envoy) hashes the key (or `{hashtag}`) via `CRC16(key) & 16383`, looks up the target shard in its cached slot map, and sends `LEASE_GET` over a persistent pooled TCP connection (1 network hop, `< 0.5ms`).
3. **Cache Hit:** The shard performs an O(1) lookup in `dict`, checks lazy TTL expiration, updates the 24-bit LRU/LFU clock, and returns the payload.
4. **Cache Miss & Coalesced Fill:** On miss, the shard issues a 64-bit `lease_token` (returning `HOT_MISS` to concurrent herd callers). The single lease-holder queries the Origin DB, writes back via `LEASE_SET(key, val, lease_token, ttl + jitter)`, and returns the value to the caller.

### Write Path Walkthrough (Origin-First + Invalidation)
1. **Commit to Source of Truth:** The application writes the mutation to the Origin DB inside a normal ACID transaction.
2. **Synchronous Best-Effort Delete:** Immediately after DB commit, the application issues `DELETE key` to the L2 Primary shard (invalidating both the cached entry and any active `lease_token`!).
3. **Async Replication & CDC Safety Net:** The L2 Primary propagates the `DELETE` asynchronously to its cross-AZ Replica. Independently, the **CDC Invalidation Pipeline** tails the Origin DB WAL/binlog via Kafka and replays an idempotent `DELETE key` to both local and remote regions—guaranteeing eventual cleanup even if the application pod crashed right after committing to the DB.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks deceptively simple—until 50M ops/sec exposes single-core bottlenecks, live resharding races, four catastrophic production cache disasters, subtle DB consistency bugs, and `fork()` memory spikes. Let's solve each wall cleanly.

---

### Deep Dive 1: Node Engine Architecture (Redis vs. Memcached) & Eviction/Expiry Mechanics

#### The Bottleneck & Failure Scenario
At **250K–500K ops/sec per instance**, lock contention destroys throughput. A naive multi-threaded hash table wrapped in a global `pthread_mutex` spends 80% of CPU time spinning on cache-line bouncing across cores. Worse, if a hash table containing 50M keys resizes in one shot, or if a background sweeper scans 50M keys to purge expired TTLs, the server freezes for hundreds of milliseconds—violating our `< 1ms` p99 SLO.

#### Trade-Off Matrix (Node Concurrency & Memory Model)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single-Threaded Event Loop + I/O Threads (Redis / Valkey)** | Zero mutex locks on data; atomic rich structures (`ZSET`, Lua); predictable latency; Redis 6+ offloads TCP read/parse to I/O threads. | One slow command (`KEYS *`, huge `HGETALL`) blocks all clients on that shard; requires multi-process per host to use all cores. | **Rich data structures**, counters, rate limiters, leaderboards, pub/sub. |
| **B. Multi-Threaded Worker Pool + Slab Allocator (Memcached)** | Scales vertically across all CPU cores in one process; zero external memory fragmentation (slabs); ultra-low per-key overhead. | Flat key-value blobs only (no rich structures); lock contention on hot LRU heads (mitigated via segmented LRU); slab calcification risk. | **Pure high-QPS object caching** (Meta, Netflix EVCache). |
| **C. Thread-per-Core Shared-Nothing + `io_uring` (Dragonfly)** | Shards keyspace internally per CPU core with zero cross-core locks; massive single-node throughput (>1M ops/sec); dash-table resizing. | Younger ecosystem; multi-key commands across internal core shards need lightweight synchronization. | Ultra-dense modern cloud nodes maximizing single-box efficiency. |

**Architectural Choice:** For a general-purpose enterprise caching platform (Apple/Amazon/Salesforce), support **Single-Threaded Event Loop + Multi-Threaded Network I/O** (Redis/Valkey model) running **multiple pinned instances per host** for rich structures, OR **Multi-Threaded Slab-Allocated workers** (Memcached model) when pure flat object caching with massive vertical scaling is the sole workload.

#### Concrete Internal Mechanics
1. **Event-Loop I/O Multiplexing & Threaded I/O:** The main thread uses `epoll`/`kqueue` to monitor 10K+ non-blocking sockets. In Redis 6+/Valkey, worker I/O threads read raw bytes from sockets and parse RESP commands in parallel, then hand parsed commands to the single main thread for lock-free execution, and finally flush response buffers back to sockets in parallel—boosting single-instance throughput **2–3x** without adding a single data-structure lock.
2. **Incremental Rehashing (Zero Stop-the-World Resizes):** When load factor exceeds 1.0, the engine allocates `ht[1]` (2x size) alongside `ht[0]` but does **not** copy everything at once. Every subsequent `GET`/`SET`/`DEL` migrates **1 bucket** from `ht[0]` to `ht[1]` (plus 1ms background cron work). Reads check both tables; writes go strictly to `ht[1]`. Latency stays flat at `< 0.5ms`.
3. **Eviction Policies (Sampled LRU vs. W-TinyLFU):**
   - Exact doubly-linked LRU adds 16 bytes of pointers per key and serializes updates on the list head.
   - **Approximated Sampled LRU (Redis):** Store only a 24-bit clock per key. When RAM hits `maxmemory`, randomly sample `K=5..10` keys, insert the oldest into a tiny 16-slot **eviction pool**, and evict the oldest entry from the pool. Uses **zero extra pointer RAM** and matches true LRU hit rates within ~1%.
   - **W-TinyLFU (Modern Gold Standard for Scan Resistance):** A one-time batch job scanning 10M cold keys flushes an entire LRU cache ("scan pollution"). **W-TinyLFU** places a compact **4-bit Count-Min Sketch** frequency filter in front of a segmented LRU: a newly arrived item only replaces an eviction victim if its estimated frequency exceeds the victim's frequency—delivering **+5–15% higher hit rates** on skewed Zipfian traffic.
4. **Dual-Mode TTL Expiration (Lazy + Active Probabilistic):**
   - **Lazy Expiry:** On `GET(k)`, if `now > expire_ts`, delete `k` inline and return `nil`. Costs zero CPU for idle keys, but unaccessed expired keys would leak RAM forever.
   - **Active Probabilistic Expiry:** Every 100ms, a bounded background loop samples **20 random keys** from `expires_dict` and deletes expired ones. If **> 25%** of the sample was expired, repeat immediately (capped at a strict 25ms CPU time budget). Keeps expired memory bounded below 25% with zero latency spikes.

```text
+-------------------- Node Internal Execution Path ---------------------+
| Sockets -> [I/O Threads: epoll read & RESP parse]                     |
|                         |                                             |
|                         v                                             |
|            [Main Event Loop: Lock-Free Command Exec]                  |
|             1. Incremental Rehash (1 bucket ht[0]->ht[1])             |
|             2. Lazy TTL Check (expire_ts < now ? delete)              |
|             3. O(1) Dict Lookup + Update 24b LRU/LFU Clock            |
|             4. If RAM > maxmemory: Sampled LRU / W-TinyLFU Evict      |
|                         |                                             |
|                         v                                             |
|            [I/O Threads: Parallel socket write flush]                 |
+-----------------------------------------------------------------------+
```

---

### Deep Dive 2: Cluster Partitioning, Routing Topologies & Zero-Downtime Live Resharding

#### The Bottleneck & Failure Scenario
With `hash(key) % N`, adding 1 node to a 200-shard cluster remaps **99.5% of keys**, causing a total cache miss storm that immediately kills the Origin DB. Even with consistent hashing, moving live keys during a scale-out creates a dangerous race window: if a client reads a migrating key from the wrong node or writes to the old node after the key already moved, the cluster serves silently stale or lost updates.

#### Trade-Off Matrix (Partitioning & Routing)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Consistent Hashing + Vnodes (Ketama / Memcached)** | Minimal key movement (`1/N`) on node add/remove; completely stateless nodes (zero coordination). | No native live key migration (moved keys cold-miss on DB); uneven load without 100+ vnodes; client-side ring skew if lists diverge. | Ephemeral pure caches where brief `1/N` cold misses are tolerable. |
| **B. 16,384 Hash Slots + Smart Client (Redis Cluster)** | Explicit slot ownership enables **zero-downtime live key migration**; 1-hop lowest latency; hash tags `{x}` support multi-key ops. | Every client SDK must implement slot caching, `MOVED`/`ASK` redirects, and connection pooling (200+ sockets per app pod!). | **Lowest latency (`< 1ms`)** when client languages are standardized. |
| **C. Hash Slots / Ring + Proxy Tier (Mcrouter / Twemproxy / Envoy)** | Polyglot-friendly (dumb clients); massive connection pooling (collapses 100K app sockets to 200); enables shadow traffic, regional failover & coalescing. | Adds +0.2–0.4ms extra network hop (eliminated if run as localhost sidecar/DaemonSet); extra component to scale. | **Polyglot fleets & multi-region** (Netflix, Meta, Uber). |

**Architectural Choice:** Partition into **16,384 fixed hash slots** (`CRC16(key) & 16383`) managed by a strongly consistent Control Plane (or gossip cluster bus), paired with a **localhost Sidecar Proxy** (Envoy/Mcrouter) or Smart Client SDK so apps get 1-hop latency alongside connection pooling and topology auto-refresh.

#### Concrete Mechanics: Zero-Downtime Live Slot Migration
Moving Slot `3999` from `Shard A` (Source) to `Shard B` (Target) without pausing traffic works via a 4-phase state machine:
1. **Prepare:** Control plane sets Slot `3999` to `IMPORTING from A` on `Shard B`, then `MIGRATING to B` on `Shard A`. Clients still route Slot `3999` to `Shard A`.
2. **Async Key Streaming:** A background migrator scans keys in Slot `3999` on `Shard A` and executes atomic `MIGRATE` (serialize key + TTL -> `RESTORE` on `Shard B` -> `DELETE` on `Shard A`, pausing only that single key for microseconds).
3. **In-Flight Request Handling (`ASK` Redirect):**
   - If a client requests a key still on `Shard A`, `Shard A` serves it normally.
   - If the key already moved (or is a brand-new `SET`), `Shard A` replies `-ASK 3999 Shard_B`. The client sends `ASKING` + the command directly to `Shard B` **without updating its cached slot map** (because other keys in Slot `3999` are still on `Shard A`).
4. **Atomic Ownership Flip (`MOVED`):** Once Slot `3999` is empty on `Shard A`, the Control Plane increments `config_epoch` and assigns Slot `3999` to `Shard B`. Any client still contacting `Shard A` receives `-MOVED 3999 Shard_B`, triggering a local slot-table refresh.

```text
Client                    Shard A (MIGRATING)         Shard B (IMPORTING)
  |                               |                            |
  |-- GET k1 (still on A) ------->|                            |
  |<-- "val1" --------------------|                            |
  |                               |--- MIGRATE k2 (atomic) --->|
  |-- GET k2 (already moved) ---->|                            |
  |<-- -ASK 3999 Shard_B ---------|                            |
  |-- ASKING + GET k2 ---------------------------------------->|
  |<-- "val2" -------------------------------------------------|
  |                               | (Slot empty -> Epoch++)    |
  |-- GET k1 -------------------->|                            |
  |<-- -MOVED 3999 Shard_B -------| (Client updates slot map)  |
```

---

### Deep Dive 3: The 4 Classic Production Cache Disasters & Exact Fixes

Even a flawlessly partitioned cache cluster will melt your origin database in production if you ignore the four classic cache failure modes.

#### Trade-Off Matrix (Cache Disaster Defenses)
| Disaster | Root Cause | Exact Production Fixes | Residual Trade-Off |
| :--- | :--- | :--- | :--- |
| **1. Cache Stampede (Thundering Herd)** | Single hot key expires; 10K threads miss simultaneously and query DB. | **Singleflight** (in-process/proxy coalescing) + **Meta Leases** (`HOT_MISS` backoff) + **XFetch** (probabilistic early refresh). | Slight added latency (10ms retry) for coalesced waiters or ~1% extra early refreshes. |
| **2. Cache Penetration** | Requests for nonexistent keys (`id=-1`) miss cache 100% and hammer DB. | **Bloom / Cuckoo Filter** before cache + **Short-TTL Negative Caching** (`__NULL__`, TTL 30–60s). | Bloom filters have small false-positive rate (1%) and need periodic rebuilds on deletes. |
| **3. Cache Avalanche** | Massive batch of keys expires together (uniform TTL) OR cache AZ fails. | **TTL Jitter** (`base + rand(0..20%)`) + **Multi-Tier L1/L2** + **Origin Circuit Breaker & Stale-While-Revalidate**. | Brief serving of stale data during outage; slightly harder TTL predictability. |
| **4. Hot-Key Meltdown** | 1 celebrity key draws 500K QPS to 1 shard, saturating CPU/NIC. | **Top-K Hot-Key Detection** -> **In-Process L1 Micro-Cache** (1–5s TTL) + **Key Salting/Replication** (`key#0..N`). | 1–5s staleness window in L1; writes/invalidates must fan out to all `N` salted copies. |

#### Concrete Mechanics for Each Disaster
1. **Cache Stampede — Probabilistic Early Expiration (XFetch) + Leases:**
   - **Singleflight** deduplicates concurrent misses *inside one app pod*, while **Meta Leases** (`LEASE_GET` issuing one token and returning `HOT_MISS, retry=10ms` to all other pods) deduplicate across *1,000 app pods*.
   - **XFetch** prevents the miss from ever happening for hot keys: store `(value, compute_delta_ms)` with each key. On every `GET`, if `now - delta * beta * ln(rand(0,1)) >= expiry_ts`, that single caller proactively recomputes and refreshes the key *before* expiry while everyone else keeps reading the valid cached copy!
2. **Cache Penetration — Bloom Filter + Negative Caching:**
   - Maintain a compact **Bloom Filter** (or **Cuckoo Filter** if deletions are frequent) covering all valid IDs (1B IDs at 1% FP rate takes only **~1.2 GB RAM**). Nonexistent IDs are rejected in O(1) without touching the DB.
   - For the 1% false positives (or dynamic queries), cache an explicit sentinel `__NULL__` with a **short TTL (30–60s)** inside a dedicated memory-capped namespace so attackers cannot use bogus keys to evict real hot items.
3. **Cache Avalanche — Jitter + Stale-While-Revalidate:**
   - Never assign flat TTLs like `EX 3600` during bulk loads; always enforce `ttl = base_ttl + rand(0, 0.2 * base_ttl)` in the client SDK itself.
   - Pair L2 cache with **logical vs. physical TTL**: store `soft_expiry = 5 min` inside the value and `hard_expiry = 30 min` on the cache key. If the Origin DB circuit breaker trips during an avalanche, serve the slightly stale value up to `hard_expiry` rather than returning 500s.
4. **Hot-Key Meltdown — Heavy-Hitter Detection + L1 + Key Salting:**
   - Proxies/nodes run a lightweight **Count-Min Sketch + Min-Heap (HeavyKeeper)** to detect any key exceeding e.g. `10K QPS` in real time.
   - **Read-Heavy Hot Keys:** Push key name to app pods (or flag via response header `X-Cache-Hot: 1`) so pods automatically promote it into their **In-Process L1 Micro-Cache** (2s TTL). Even 1M QPS across 500 pods drops to just `250 QPS` hitting L2!
   - **Write-Active or Huge Fan-Out Hot Keys:** Replicate the key across `N=16` shards as `hotkey#0 .. hotkey#15`. Readers pick `rand(0, 15)` uniformly; writers fan out updates/deletes to all 16 copies (or use local sharded counters summed periodically).

```text
Incoming Request -> [Bloom Filter] --(Definitely Absent)--> 404 (0 DB hit)
                          | (Maybe Exists)
                          v
                   [L1 Micro-Cache] --(Hot-Key Hit)--> Return (< 10 us)
                          | (L1 Miss)
                          v
              [Singleflight + L2 LEASE_GET] --(Hit / XFetch)--> Return
                          | (1st Miss -> Lease Token; Herd -> Wait 10ms)
                          v
               [Origin DB Circuit Breaker] --(Open)--> Stale Fallback
                          | (Closed)
                          v
                     [Origin DB] -> LEASE_SET (TTL + Jitter)
```

---

### Deep Dive 4: Cache-DB Consistency Patterns & Meta's Memcache Lease Protocol

#### The Bottleneck & Failure Scenario
The most notorious bug in distributed caching happens in plain **Cache-Aside (Lazy Loading)**:
1. `Thread A` misses cache for `user:42`, reads stale value `V1` from Origin DB, and gets paused by a 200ms GC/scheduler hiccup.
2. Meanwhile, `Thread B` updates Origin DB to `V2` and executes `DELETE user:42` in cache (succeeds cleanly).
3. `Thread A` wakes up and executes `SET user:42 V1`.
4. **Result:** The cache now holds **permanently stale `V1`** until TTL expires—even though `Thread B` committed and invalidated *after* `Thread A` read!

A second failure occurs if `Thread B` commits `V2` to the DB and **crashes** before issuing `DELETE user:42` (the **dual-write problem**).

#### Trade-Off Matrix (Cache-DB Consistency)
| Pattern | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Cache-Aside + Naive `SET`/`DELETE`** | Simple; only caches actually-read keys (high RAM efficiency). | Vulnerable to stale-read overwrite race and app-crash dual-write drift. | Non-critical UI data with short TTLs (< 30s). |
| **B. Write-Through** | App writes to Cache -> Cache synchronously writes DB; strong read-after-write. | Caches cold write-only data (wastes RAM); couples cache availability to write latency; complex with multi-row SQL transactions. | Point-lookup KV stores (e.g., DAX over DynamoDB). |
| **C. Write-Behind (Write-Back)** | Ultra-fast writes (RAM speed); coalesces bursts (e.g., view counters) into batch DB writes. | High risk of **data loss** if cache node crashes before async flush; complex failure recovery. | Ephemeral counters, analytics, gaming telemetry (never financial balances). |
| **D. Cache-Aside + Meta Lease Tokens + CDC Invalidation** | Eliminates stale-read overwrite race AND dual-write crash drift; keeps cache RAM focused on hot reads; scales across regions. | Requires lease-aware cache engine/wrapper + Debezium/Kafka CDC pipeline. | **Chosen Approach** (Meta, Amazon, Netflix, Goldman Sachs). |

#### Concrete Mechanics
1. **Why Delete-on-Write Beats Update-on-Write:** If two writers concurrently update DB (`T1: V1`, `T2: V2`) and both call `SET`, network reordering can land `SET V2` then `SET V1` in cache (corrupted state). Issuing `DELETE` on write is idempotent and commutative, and avoids wasting RAM on keys nobody reads next.
2. **Meta Memcache Lease Token Protocol (Solves Read-vs-Write Race):**
   - When `Thread A` misses `user:42`, the cache generates and stores a unique 64-bit `lease_token = 99` on an internal placeholder entry and returns it to `Thread A`.
   - When `Thread B` commits `V2` to the DB and sends `DELETE user:42`, the cache **invalidates `lease_token = 99`**.
   - When stalled `Thread A` later attempts `LEASE_SET(user:42, V1, token=99)`, the cache compares tokens, sees `99` is invalidated, and **rejects the write** (`STALE_LEASE_REJECTED`). The next reader cleanly loads fresh `V2`!
3. **CDC-Driven Invalidation (Solves Dual-Write Crash Drift):**
   - Attach a **CDC connector (Debezium / MySQL Binlog / Postgres Logical Replication)** to the Origin DB WAL. Every committed DB row change publishes a lightweight `(table, pk, version)` event to Kafka.
   - A stateless **Invalidation Consumer** maps `(table, pk)` to affected cache keys and sends idempotent `DELETE` commands (including version-checked deletes if using versioned entries). Even if an app pod dies mid-request or a DBA runs a manual SQL migration, the cache converges automatically within ~100–500ms.

```text
Thread A (Read)          L2 Cache Shard         Thread B (Write)   Origin DB
  |                            |                       |              |
  |-- LEASE_GET(k) ----------->|                       |              |
  |<-- MISS (token=99) --------|                       |              |
  |-- SELECT k ------------------------------------------------------>|
  |<-- V1 (Thread A stalls...) ---------------------------------------|
  |                            |                       |-- UPDATE V2->|
  |                            |                       |<-- COMMIT ---|
  |                            |<-- DELETE(k) ---------|              |
  |                            | (Invalidates tok=99!) |              |
  |-- LEASE_SET(k, V1, t=99)-->|                       |              |
  |<-- STALE_LEASE_REJECTED ---| (Stale V1 blocked!)   |              |
  |                            |<-- CDC Async DEL(k) <---(WAL/Kafka)--|
```

---

### Deep Dive 5: Persistence, High Availability & Multi-Region Replication

#### The Bottleneck & Failure Scenario
Two operational nightmares strike large-scale caches in production:
1. **The `fork()` Copy-on-Write Latency & OOM Bomb:** Enabling RDB snapshots on a 90 GB primary Redis instance serving 250K ops/sec triggers `fork()`. Even though Linux uses Copy-on-Write (CoW), copying 90 GB of page tables stalls the single-threaded event loop for **50–300ms**. Worse, if **Transparent Huge Pages (THP)** is enabled (2 MB pages instead of 4 KB), a single 100-byte write forces the kernel to copy an entire 2 MB page—causing instantaneous RAM doubling (OOM kill) and 100ms+ tail latency spikes.
2. **Cross-Region Cache Staleness & WAN Cost:** Serving global users (US-East, EU-West, AP-South) requires local regional cache pools (`< 1ms` reads). Shipping full 10 KB write payloads across transoceanic links burns massive WAN bandwidth and risks out-of-order overwrites.

#### Trade-Off Matrix (Persistence & Recovery)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Ephemeral (No Disk — Memcached)** | Zero disk I/O, zero `fork()` pauses, lowest RAM overhead. | Node restart starts completely cold (risk of DB cold-start storm). | Replicated pools where peers absorb traffic during warm-up. |
| **B. RDB Point-in-Time Snapshots (`fork()`)** | Compact binary file; fast warm reload (~1–2 min for 60 GB); minimal steady-state CPU. | Loses minutes of writes between snapshots; `fork()` CoW memory/latency spikes if run on Primaries. | **Warm-restart durability** (run strictly on **Replicas**). |
| **C. AOF (`appendfsync: everysec`)** | Loses <= 1s of writes; human-readable command log; background rewrite compacts log. | Higher disk I/O; slower restart replay than RDB; rewrite still triggers `fork()`. | Stateful cache-as-store workloads (session state, rate-limit state). |
| **D. Hybrid RDB + AOF Tail (Replicas Only)** | Fast RDB base load + <= 1s AOF tail recovery; Primaries stay 100% disk-free for `< 1ms` p99. | Slightly higher replica RAM/SSD cost. | **Chosen Approach** when fast warm recovery is required. |

#### Concrete Mechanics
1. **Replica-Only Persistence & OS Tuning:** Disable RDB/AOF entirely on **Primary** instances so their event loops never block on `fork()` or `fsync`. Run Hybrid RDB+AOF strictly on **Replicas**, disable Linux **Transparent Huge Pages (`echo never > .../transparent_hugepage/enabled`)**, and keep `vm.overcommit_memory = 1` with 33%+ free RAM headroom.
2. **Partial Resync (`PSYNC2`) & Split-Brain Guardrails:** Each Primary maintains a fixed **Replication Backlog Ring Buffer** (e.g., 512 MB–1 GB) indexed by `(repl_id, offset)`. If a Replica disconnects briefly during a network blip, it resumes incrementally from its last offset instead of triggering a full 90 GB RDB transfer storm. Configure `min-replicas-to-write 1` (optional for stateful caches) to prevent an isolated partitioned Primary from accepting divergent writes indefinitely.
3. **Multi-Region Caching (Regional Pools + Global CDC Invalidation):**
   - Every region runs an independent L2 cache pool so reads stay strictly local (`< 1ms`).
   - Writes commit to the Primary Region DB (or regional active-active DB), whose **CDC stream** replicates lightweight **`DELETE key` invalidations** (just key bytes, not values!) via a regional relay (like Meta's **Mcrouter / McSqueal** or Kafka MirrorMaker) to remote regions.
   - Remote regions drop stale entries and lazily repopulate from their local DB read replica on next miss—protected by local **Lease Tokens** so stale replica lag doesn't poison remote caches.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Primary Shard Crash / AZ Outage** | 1/200th of keyspace unavailable; writes fail; misses hit DB. | Control Plane (Raft quorum or Cluster Gossip `PFAIL -> FAIL`) detects failure in `< 5s` and promotes the cross-AZ Replica (incrementing `config_epoch` to fence the old Primary). Clients refresh slot maps automatically on error/redirect. |
| **Big-Key Blocking (`DEL` on 10M-element Set)** | Single-threaded event loop freezes for 200ms–2s while freeing memory; cascading timeouts. | Forbid synchronous `DEL` on large collections—use **`UNLINK`** (O(1) unlink from dict, async background thread frees memory). Enforce max item size (`<= 1 MB`) and alert on big keys via periodic `SCAN --bigkeys` sampling. |
| **O(N) Command Abuse (`KEYS *`, `SMEMBERS`)** | 1 bad developer query stalls an entire shard serving 250K QPS. | Disable dangerous commands at ACL/config layer (`rename-command KEYS ""`); require cursor-based `SCAN`/`HSCAN`; enforce strict Lua execution timeouts. |
| **Cold-Start / Full Cluster Restart** | 0% hit ratio sends 50M QPS straight into Origin DB -> total outage. | Pre-warm replicas from latest RDB snapshots; use **Progressive Traffic Ramp** (0% -> 10% -> 50% -> 100%) paired with **Origin DB Concurrency Semaphores** and **Shadow Traffic Warming** (mirroring live reads to the cold cluster asynchronously before cutover). |
| **Memory Fragmentation Creep (`ratio > 1.8`)** | Process hits OS OOM limit even though logical `used_memory` is only 55%. | Enable incremental **Active Defragmentation** (CPU-bounded at `< 5%`) for `jemalloc`, or **Slab Automove** for Memcached; perform rolling blue/green replica restarts if fragmentation crosses threshold. |

### Resiliency Patterns
- **Aggressive Client Timeouts + Fail-Open Policy:** Cache calls must use tight timeouts (e.g., `2ms` connect, `5ms` read) with **zero unbounded retries**. If a shard times out, trip a per-shard **Circuit Breaker** and degrade cleanly (serve stale L1, fall back to rate-limited DB, or return graceful empty widget) rather than exhausting application thread pools.
- **Connection Multiplexing & Pool Sizing:** 10,000 app pods opening 10 connections each to 200 shards creates **20M sockets** (exhausting ephemeral ports and kernel memory). Use **multiplexed async clients** (1–2 TCP connections per shard per pod, pipelining concurrent commands) or a **localhost Sidecar Proxy** pooling connections across all containers on the host.
- **Multi-Tenant Guardrails:** Enforce per-tenant ACL key prefixes (`tenant_a:*`), per-tenant QPS rate limits at the proxy, and logical pool isolation (Tier-0 checkout/auth vs. Tier-2 recommendations) so a noisy neighbor can never evict mission-critical keys.

### Observability & Security
- **Golden SLIs / Pager Alerts:**
  - *Efficiency:* **Cache Hit Ratio** sliced by key prefix / tenant (alert if drop > 2% over 5m), **Eviction Rate** (unexpected spike signals undersized RAM or scan pollution).
  - *Latency & Saturation:* **p50 / p99 / p999 command latency**, **Main-Thread CPU %** (alert > 70%—tail latency spikes nonlinearly above 75%), **Memory Fragmentation Ratio**, **Connected Clients**, and **Replication Lag (bytes/ms)**.
  - *Diagnostics:* Real-time **Top-K Hot Keys** (Count-Min Sketch), **Slowlog** (commands > 2ms), and **Key Prefix Memory Breakdown**.
- **Security:** Enforce **mTLS / TLS 1.3** between app pods, proxies, and cache shards (terminated efficiently at the sidecar/proxy to preserve cache CPU). Use fine-grained **ACLs** (`+get +set ~tenant_a:* -@dangerous`). For regulated data (Goldman Sachs / Apple PII), apply **client-side envelope encryption** (AES-GCM via KMS data keys) so raw RAM dumps or RDB snapshots never expose plaintext secrets.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why does Redis Cluster use exactly 16,384 hash slots instead of 65,536 or pure consistent hashing?**
> Every Redis Cluster node broadcasts its owned slots inside periodic gossip heartbeat packets as a compact bitmask: `16,384 bits = 2 KB` per heartbeat, whereas `65,536 bits = 8 KB`—which bloats gossip bandwidth across large clusters. Meanwhile, a single Redis Cluster rarely exceeds ~1,000 master nodes (so ~16+ slots/node is plenty for smooth balancing), and explicit fixed slots make atomic live slot migration (`MIGRATING`/`IMPORTING`) far cleaner than consistent-hashing vnode ranges.

**Q2: A Redis shard is sitting at only 25% CPU utilization, yet p99 latency spikes to 120ms every few minutes. How do you debug and fix it?**
> Check five classic single-thread stalls in order: (1) **Slowlog** for O(N) commands (`KEYS *`, `HGETALL` on a 500K-field hash, unoptimized Lua), (2) **Big-key synchronous `DEL`** or mass TTL expiration spikes (switch to `UNLINK` + `lazyfree-lazy-expire yes`), (3) **`fork()` CoW latency** from RDB/AOF rewrites with **Transparent Huge Pages (THP)** enabled (disable THP and move persistence to replicas), (4) **AOF `fsync` disk stall** blocking writes, or (5) **OS swapping / noisy-neighbor VM steal time**.

**Q3: Can we use our Redis cluster as a Distributed Lock (`SET key uuid NX PX 30000` or Redlock) to protect critical financial transfers?**
> Single-shard `SET NX PX` is great for **efficiency locks** (deduplicating redundant cache rebuilds or background jobs), where an occasional duplicate execution is harmless. It is **unsafe for correctness locks**: under async replication, a Primary can crash right after granting a lock before replicating it—the promoted Replica grants the same lock to a second client! Even multi-master **Redlock** cannot prevent two clients from writing concurrently after a long GC pause unless the downstream database enforces monotonically increasing **fencing tokens** (in which case you should use an etcd/ZooKeeper/Consensus lock service or DB optimistic locking directly).

**Q4: How do you safely warm up a brand-new 12 TB cache cluster (or recover from a total regional wipeout) without taking down the Origin DB?**
> Never cut 100% of live traffic onto a cold cache. First, restore from the latest cross-region **Replica RDB snapshot** if available (gets 70–85% warm immediately). Second, deploy **Shadow Traffic Warming** at the proxy (Mcrouter/Envoy): asynchronously mirror a throttled percentage of live reads to the cold cluster so misses populate it under strict Origin DB QPS caps. Third, progressively shift live traffic (`5% -> 25% -> 100%`) while an **Origin Concurrency Semaphore** sheds non-critical reads if DB CPU crosses 70%.

**Q5: How do you guarantee Read-Your-Own-Writes consistency when a user updates their profile and immediately refreshes, hitting an async read replica or remote region?**
> Pair **synchronous local invalidation** on the write path with a short-lived **Read-Your-Writes session token** (cookie or JWT claim storing `last_write_ts` / `entity_version` for 5–10 seconds). During that short window, reads from that user either route directly to the primary shard/DB or pass `min_version` to the cache layer—if the cached object's version is older than `min_version`, the reader bypasses the stale entry and fetches from the primary DB.

**Q6: How do you prevent a single runaway microservice or noisy tenant from evicting critical auth/session keys in a shared multi-tenant cluster?**
> Global LRU treats all keys equally, so one buggy service writing 10M junk keys will wipe out login sessions across the company. Enforce **tiered physical/logical isolation**: separate **Tier-0 stateful/critical workloads** (auth sessions, feature flags) into dedicated clusters/pools away from **Tier-2 best-effort caches** (recommendations, search). Within shared pools, enforce **per-tenant memory quotas** (separate eviction namespaces/slabs), mandatory max TTL caps, and per-tenant QPS rate limits at the proxy layer.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Fleet Math** | **50M ops/sec**, `< 1ms` p99, **12 TB working set** -> **36 TB RAM** (RF=2 + 33% CoW/frag headroom) across **200 shards** (~250K ops/sec/primary). |
| **Node Engine Trade-Off** | **Redis/Valkey** (Single-threaded lock-free event loop + I/O threads + `jemalloc`, rich types) vs. **Memcached** (Multi-threaded + 1 MB Slab Allocator, pure KV). |
| **Eviction & Expiry** | **Incremental Rehashing** (`ht[0]->ht[1]`); **Sampled LRU / W-TinyLFU** (scan-resistant); **Lazy + Bounded Active Probabilistic TTL** expiry. |
| **Partitioning & Resharding** | **16,384 CRC16 Hash Slots** + `{hashtag}` co-location; Smart Client / Sidecar Proxy; live zero-downtime migration via `MIGRATING`/`IMPORTING` + `ASK`/`MOVED`. |
| **4 Cache Disasters** | **Stampede** (Singleflight + Leases + XFetch); **Penetration** (Bloom Filter + Short Negative Cache); **Avalanche** (TTL Jitter + L1/L2 + Circuit Breaker); **Hot Key** (Top-K + L1 Micro-Cache + `key#0..N` Salting). |
| **Cache-DB Consistency** | **Cache-Aside (Delete-on-Write)** + **Meta Lease Tokens** (blocks stale DB read overwriting fresh update) + **CDC WAL/Kafka Invalidation** (heals dual-write crashes). |
| **Persistence & Multi-Region** | **Replica-Only Hybrid RDB+AOF** (disable THP; keep Primaries `fork()`-free); `PSYNC2` partial resync; local regional pools + lightweight **Global CDC `DELETE`** broadcasts. |
| **Day-2 Safety** | `UNLINK` over `DEL` for big keys; ban `KEYS *`; tight `< 5ms` timeouts + fail-open circuit breakers; shadow-traffic warm-up for cold starts. |
