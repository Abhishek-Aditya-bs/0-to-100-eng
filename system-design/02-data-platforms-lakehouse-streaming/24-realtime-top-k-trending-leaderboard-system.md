# Design a Real-Time Top-K Trending Items / Sales / Gaming Leaderboard System

> **Target Context:** Real-Time Stream Analytics (Microsoft, Google, Amazon, Walmart, Meta)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Top-K & Leaderboard System ingests high-velocity interaction, purchase, or match-score events and continuously ranks entities across global and sliced dimensions (region, category, time window) with sub-second to few-second freshness. In production, this single interview prompt actually hides **two fundamentally different workloads** under one umbrella: **Exact Leaderboards** (e.g., Xbox Live, Clash Royale, or Amazon Best-Seller rank where 100M entities need exact integer ranks, deterministic tie-breaking, and `±5` peer neighborhoods) and **Heavy-Hitter Sliding-Window Trending Top-K** (e.g., Meta trending topics, Walmart flash-sale movers, or YouTube trending where billions of raw events per hour must surface breakout items over `5m`, `1h`, and `24h` sliding windows).

Three core architectural tensions make this system notoriously hard at scale:

1. **Exact Arbitrary Rank vs. Sub-Linear Memory Heavy-Hitters:** Answering *"What is Player #42,819,003's exact rank?"* demands ordered state over all 100M entities (e.g., sharded Redis Sorted Sets + Bucketed Rank Trees). Trying to use that same exact structure across 1,000+ sliced sliding windows (`region × category × time`) explodes memory into terabytes—forcing probabilistic sketches (**Count-Min Sketch / HeavyKeeper**) for trending streams while keeping exact state strictly for gaming leaderboards.
2. **Viral Hot-Key Write Skew vs. Low-Latency Materialization:** Real-world traffic follows an extreme Zipf/power-law distribution. One flash-sale SKU, breaking news topic, or celebrity livestream can attract 20% of global traffic (`500K+ EPS` on a single key), instantly melting naive hash-partitioned stream workers and single-threaded Redis shards unless absorbed by **two-level local combiners** and salted aggregation.
3. **Raw Volume vs. True "Trending" Velocity & Anti-Gaming:** Ranking by raw 1-hour event counts merely surfaces evergreen giants ("iPhone", "weather", "Taylor Swift") rather than sudden breakouts—and invites botnets or click farms to hijack the front page. Surfacing authentic trends requires **velocity/anomaly scoring (EWMA + Z-score)** paired with unique-user cardinality checks and server-verified anti-cheat defenses.

---

## 2. Requirements & Scope

### Functional Requirements
1. **High-Velocity Event & Score Ingestion:** Ingest continuous streams of views, purchases, mentions, and gaming match scores at millions of events per second with idempotent deduplication.
2. **Sliding-Window Trending Top-K with Multi-Dimensional Slicing:** Return the Top-K (`K <= 1,000`) trending items across rolling `5m`, `1h`, and `24h` windows, sliced by `global`, `region`, `category`, and `region × category`.
3. **Exact Gaming & Sales Leaderboard Queries:** Support Top-K retrieval, exact rank lookup for any arbitrary `user_id` (`GET /rank/{user_id}`), surrounding peer neighborhood (`±N` ranks around a user), and per-user friends leaderboards.
4. **Velocity-Decay Scoring & Deterministic Tie-Breaking:** Rank trending items by breakout velocity (burst above historical baseline) rather than raw volume alone; break exact score ties deterministically (e.g., earlier achiever wins).
5. **Anti-Gaming, Late Events & Trust-and-Safety Controls:** Resist bot/duplicate-click inflation, gracefully handle out-of-order mobile events via event-time watermarking, and allow instant (`< 1s`) suppression of abusive topics or recalled products.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **500K avg / 5M peak EPS** (trending stream); **100K avg / 500K peak writes/sec** (gaming scores); **200K avg / 1M peak Read QPS**. |
| **Read Latency** | Trending Top-K: `< 20ms` p99 (CDN/cache hit `< 5ms`); Exact User Rank + `±5` Peers: `< 50ms` p99. |
| **Freshness (E2E Lag)** | Gaming score visible in `< 500ms` p99; Sliding-window Trending Top-K updated every `2s–5s` (`< 5s` p99 lag). |
| **Consistency & Accuracy** | **Exact Leaderboard:** Read-your-writes & exact ordering (`0` approximation error). **Trending Top-K:** Eventual, bounded approximation (`ε <= 0.001`, `δ <= 0.001`) acceptable for long-tail counts. |
| **Availability** | **99.99%** for Read APIs (degrade gracefully to slightly stale snapshots); **99.95%** for Ingestion Pipeline. |
| **Durability & Recovery** | **Gaming Scores:** `RPO = 0` (durable NoSQL source of truth, rebuildable Redis). **Trending Stream:** `RPO <= 5s` via Kafka retention + Flink checkpoints (`RTO < 2 min`). |

### Out of Scope
- User-level personalized feed ranking / collaborative filtering ML recommendations (we produce global and cohort-level Top-K candidate sets).
- Financial settlement, prize-pool payouts, or e-commerce order fulfillment pipelines (we consume confirmed order/match events).
- Interactive ad-hoc BI SQL analytics over multi-year raw clickstreams (archived to Iceberg/Parquet for downstream data warehouse teams).

---

## 3. Back-of-the-Envelope Estimations

Assume a planetary platform at **Amazon / Meta / Xbox Live** scale: **500M DAU**, **100M active ranked players** in a seasonal global leaderboard, **100M distinct catalog items/topics**, and **1,000 active dimensional slices** (e.g., 50 regions × 20 categories).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Trending Ingestion Rate** | 43B events/day -> 500K avg; 10x flash-sale / viral spike | **500K avg / 5M peak EPS** |
| **Gaming Score Updates** | 100M players × ~86 score updates/day; 5x peak | **100K avg / 500K peak WPS** |
| **Read QPS (Top-K + Rank)** | 80% shared Top-K polling, 20% exact rank/peer lookups | **200K avg / 1M peak QPS** |
| **Ingress Bandwidth** | 300 B compact Protobuf event × 500K avg / 5M peak | **150 MB/s avg / 1.5 GB/s peak** |
| **Exact Leaderboard RAM** | 100M players × ~130 B/entry (Redis ZSET skiplist + dict) | **~13 GB raw (~26 GB w/ replicas)** |
| **Naive Exact Sliding RAM** | 100M items × 60 1m-panes × 4 slices × 32 B | **~768 GB – 2+ TB RAM (Unsustainable)** |
| **Sketched Sliding RAM** | 1,000 slices × 60 panes × ~80 KB (CMS/HeavyKeeper) | **~4.8 GB RAM total (Fits in Flink!)** |
| **Daily Raw Event Archive** | 43B events × 300 B raw (3x Zstd Parquet compression) | **~12.9 TB/day raw (~4.3 TB/day S3)** |

### Architectural Implications
- **Two Specialized Data Engines Are Mandatory:** A single Redis ZSET easily fits 100M gaming players in ~13 GB RAM, yet **500K peak score writes/sec** exceeds a single Redis primary's ~80K–100K ZADD/sec ceiling—forcing **score-range sharding + bucketed rank trees**. Conversely, exact per-minute counters for 100M trending items across 1,000 slices explode to terabytes of RAM, whereas probabilistic **HeavyKeeper / Count-Min Sketch** shrinks that entire sliding state to **~4.8 GB**.
- **Two-Level Aggregation Before Shuffle:** Moving 1.5 GB/s (5M EPS) over the network directly into item-keyed Flink reducers guarantees hot-partition collapse during viral surges. Pre-aggregating deltas in a **local combiner** every 500ms cuts cross-node shuffle volume by **100x–1,000x**.
- **Reads Are Massively Cacheable for Top-K, Personal for Ranks:** 800K peak QPS of Top-K reads hit only ~3,000 materialized snapshots (`1,000 slices × 3 windows`). Pushing pre-serialized snapshots to **CDN + in-process API caches** handles 1M QPS with near-zero load on the stream engine.

---

## 4. Core Entities & Data Model

To prevent schema drift and isolate operational management from 5M EPS data flows, we enforce a strict **Control Plane vs. Data Plane** separation.

### Storage Engine Selection
| Plane / Workload | Engine | Why |
| :--- | :--- | :--- |
| **Control Plane** (Board configs, slice allowlists, season metadata, denylists) | **PostgreSQL (Multi-AZ)** | Low QPS, strong relational integrity, auditable admin changes synced to data plane via CDC/config bus. |
| **Ingestion Log** (Raw clicks, sales, verified score events) | **Apache Kafka** (Partitioned) | Durable multi-AZ log buffering 5M EPS bursts, decoupling producers from Flink/Leaderboard consumers, supporting 24h–7d replay. |
| **Trending Stream State** (Sliding-window sketches, EWMA baselines, HLL) | **Apache Flink + RocksDB** (Checkpoints to S3) | Event-time watermarking, exactly-once incremental checkpoints, native local-combiner + stateful sliding panes. |
| **Exact Leaderboard Serving** (Ordered scores, bucket counts, Top-K snapshots) | **Sharded Redis Cluster** | `O(log N)` ZSET ops, atomic Lua scripts for cross-bucket moves, sub-5ms materialized Top-K JSON serving. |
| **Durable Score Truth & History** (Per-player scores, season archives) | **Cassandra / DynamoDB** | Linear write scaling (500K WPS) with `RPO = 0`; source of truth to rebuild Redis shards after catastrophic memory loss. |
| **Cold Archive & Replay** | **S3 + Apache Iceberg (Parquet)** | Cheap long-term storage (~4.3 TB/day compressed) for offline audits, backfills, and anti-gaming ML training. |

### Concrete Data Model & Key Layouts

#### 1. Control Plane Schema (PostgreSQL)
```sql
CREATE TABLE ranking_definitions (
  board_id          VARCHAR(64) PRIMARY KEY,  -- e.g. "trending_sales" | "xbox_s14"
  mode              VARCHAR(16) NOT NULL,     -- EXACT_LEADERBOARD | SLIDING_TOPK
  scoring_strategy  VARCHAR(24) NOT NULL,     -- MAX | SUM | EWMA_ZSCORE
  allowed_slices    JSONB       NOT NULL,     -- ["global","region","cat","region:cat"]
  windows_sec       INT[]       NOT NULL,     -- [300, 3600, 86400]
  top_k_materialized INT        NOT NULL DEFAULT 200, -- Over-fetch 2x-4x for T&S filter
  active_season_id  VARCHAR(32),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

#### 2. Durable Gaming Score Store (Cassandra — Partitioned by `(board_id, user_id)`)
```sql
CREATE TABLE player_scores (
  board_id        TEXT,
  user_id         UUID,
  score           BIGINT,
  tie_breaker_ts  BIGINT,      -- Epoch ms when score was first achieved
  last_match_id   UUID,        -- Idempotency guard against duplicate score commits
  updated_at      TIMESTAMP,
  PRIMARY KEY ((board_id, user_id))
);
```

#### 3. Sharded Redis Keys (Exact Leaderboard + Materialized Top-K)
```text
# Exact Leaderboard: Score-Range Bucket ZSET + Global Bucket Count Hash
ZSET   lb:{board}:b:{bucket}     -> member=user_id, score=packed_f64
HASH   lb:{board}:bucket_counts  -> field=bucket_id, val=member_count
HASH   lb:{board}:user_bkt:{p}   -> field=user_id, val="{bkt}:{score}"

# Materialized Trending Top-K Snapshot (Pre-hydrated JSON / Protobuf)
STRING topk:{board}:{slice}:{w}  -> {"epoch":17977,"wm":...,"items":[]}
SET    t_and_s:denylist:{board}  -> blocked item_ids (edge-filtered)
```

#### 4. Canonical Stream Event Envelope (Protobuf over Kafka)
```text
EventEnvelope {
  event_id    : UUID      // Idempotency / dedup key
  event_type  : ENUM      // CLICK | PURCHASE | MENTION | MATCH_SCORE
  entity_id   : string    // item_id, hashtag, or user_id
  actor_id    : string    // hashed user/device id (HLL unique count)
  delta_value : double    // 1.0 click, order_amt sales, match points
  dimensions  : map<k,v>  // {"region":"US", "cat":"electronics"}
  event_time  : int64     // Client/server creation timestamp (ms)
  ingest_time : int64     // Edge gateway receipt timestamp (ms)
}
```

---

## 5. API & System Interface Contract

All write APIs enforce TLS, JWT/mTLS authentication, and idempotency; read APIs support HTTP `ETag` / `Cache-Control` for edge offloading.

### 1. Ingest High-Velocity Trending Events (Batch)
```http
POST /v1/events:batch
X-Tenant-Id: retail_prod
```
**Request:**
```json
{
  "events": [
    {
      "event_id": "evt_019b2c4e",
      "event_type": "PURCHASE",
      "entity_id": "sku_airpods_pro3",
      "actor_id": "usr_hash_991a",
      "delta_value": 1,
      "dimensions": { "region": "US-WEST", "cat": "electronics" },
      "event_time": 1797769600120
    }
  ]
}
```
*Returns `202 Accepted` immediately upon Kafka `acks=1` (or `acks=all` for sales) durability.*

### 2. Submit Authoritative Gaming Score Update
```http
POST /v1/leaderboards/{board_id}/scores
Idempotency-Key: match_88412_usr_4410
X-Match-Signature: hmac-sha256=4a9f...
```
**Request:**
```json
{
  "user_id": "usr_4410",
  "match_id": "match_88412",
  "score_delta": 150,
  "update_mode": "INCREMENT",
  "achieved_at": 1797769602450
}
```
**Response (`200 OK`):**
```json
{
  "user_id": "usr_4410",
  "new_score": 48250,
  "estimated_rank": 12491,
  "updated_at": 1797769602510
}
```

### 3. Query Sliced Sliding-Window Trending Top-K
```http
GET /v1/trending/top-k?board=trending_sales&slice=region:US-WEST,cat:electronics&window=1h&k=50
If-None-Match: "snap_1797769600"
```
**Response (`200 OK`, `Cache-Control: public, max-age=3, stale-while-revalidate=10`):**
```json
{
  "board": "trending_sales",
  "slice": "region:US-WEST,cat:electronics",
  "window": "1h",
  "watermark_ms": 1797769598000,
  "items": [
    {
      "rank": 1,
      "entity_id": "sku_airpods_pro3",
      "trend_score": 14.82,
      "window_volume": 48920,
      "unique_actors_est": 46100,
      "metadata": { "title": "AirPods Pro 3", "price_cents": 24900 }
    }
  ]
}
```

### 4. Query Exact User Rank & Peer Neighborhood (`±N`)
```http
GET /v1/leaderboards/{board_id}/users/{user_id}/rank?neighbors=5
```
**Response (`200 OK`, `< 50ms` p99):**
```json
{
  "board_id": "xbox_s14",
  "user": { "user_id": "usr_4410", "score": 48250, "rank": 12491 },
  "neighbors": [
    { "user_id": "usr_9102", "score": 48290, "rank": 12489 },
    { "user_id": "usr_1188", "score": 48250, "rank": 12490 },
    { "user_id": "usr_4410", "score": 48250, "rank": 12491 },
    { "user_id": "usr_7731", "score": 48210, "rank": 12492 }
  ]
}
```
*(Global Top-K pagination uses keyset/rank cursor `offset` + `limit` up to `K=1,000`.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture unifies ingestion and query routing while deliberately bifurcating the Data Plane into **Path A (Exact Leaderboard Engine)** and **Path B (Streaming Heavy-Hitter Trending Engine)**, both governed by a shared **Control Plane**.

```text
  [Clients / Game Servers / Retail Edge]     [Admin / T&S Control Plane]
             |                  |                         |
             v                  v                         v
   +-------------------+  +-------------------+   +---------------+
   | Edge CDN + Query  |  | Ingest Gateway    |   | Postgres CFG  |
   | Gateway (1M QPS)  |  | (Auth, HMAC, Cap) |   | (Slices,Deny) |
   +----+---------+----+  +---------+---------+   +-------+-------+
        |         |                 |                     | (CDC)
        |         |       +---------+---------+           |
        |         |       |                   |           v
        |         |       v (Path A: Exact)   v (Path B: Trending)
        |         |  +---------+         +---------+   +----------+
        |         |  | Score   |         | Kafka:  |   | Config / |
        |         |  | Service |         | raw.evt |   | Denylist |
        |         |  +----+----+         +----+----+   | Cache    |
        |         |       |                   |        +----+-----+
        |         |       +--------+          v             |
        |         |       |        |   +-------------+      |
        |         |       v        |   | Flink Stage1|      |
        |         |  +---------+   |   | Local Comb. |      |
        |         |  |Cassandra|   |   +------+------+      |
        |         |  |(RPO = 0)|   |          | (Compact)   |
        |         |  +---------+   |          v             |
        |         |                |   +-------------+      |
        |         v                v   | Flink Stage2|      |
        |   +-----------------------+  | Sketches +  |      |
        |   | Sharded Redis Cluster |  | EWMA/ZScore |      |
        |   | (Bucket ZSETs + Counts|  +------+------+      |
        |   +-----------------------+         | (Push 2-5s) |
        |                                     v             |
        |                              +-------------+      |
        +----------------------------->| Materialized|<-----+
            (In-Proc LRU + Redis Read) | Top-K Store |
                                       +-------------+
                                              | (Raw Sink)
                                              v
                                       [S3 Iceberg Archive]
```

### Write Path Walkthrough
- **Path A — Exact Gaming Score Update (`< 500ms` freshness):**
  1. The authoritative game server sends a signed score update (`Idempotency-Key = match_id + user_id`) to the **Ingest Gateway**, which verifies the HMAC signature.
  2. The **Score Service** performs an idempotent durable write to **Cassandra** (`player_scores`), guaranteeing `RPO = 0` even if memory is lost.
  3. The Score Service computes the user's bit-packed tie-breaking score and target **score-range bucket**, then executes an atomic Redis update moving `user_id` from `old_bucket` to `new_bucket` (if the score crossed a bucket boundary) and updating `bucket_counts`.
- **Path B — Streaming Trending Event (`< 5s` freshness):**
  1. Edge clients / checkout services emit batched events to the **Ingest Gateway**, which drops obvious malformed/rate-limited traffic and publishes to partitioned **Kafka (`raw.evt`)** (with a parallel sink archiving raw Parquet to **S3 Iceberg**).
  2. **Flink Stage 1 (Local Combiner)** deduplicates `event_id`s over a short window, applies slice fan-out *after* micro-batching (`500ms`), and collapses viral hot-key spikes into compact deltas.
  3. **Flink Stage 2 (Windowed Heavy-Hitter & Velocity Engine)** updates per-slice 1-minute ring-buffer sketches (**HeavyKeeper / CMS**) and **HLL unique-actor counters**, computes the **EWMA + Z-score** trending rank, hydrates top-`200` item metadata once, and pushes immutable snapshots into the **Materialized Top-K Store** (Redis) every 2–5 seconds.

### Read Path Walkthrough
- **Trending Top-K Read (`< 20ms` p99):**
  1. User app requests `/v1/trending/top-k?slice=region:US&window=1h&k=50`.
  2. **Edge CDN** absorbs 80%+ of traffic via `max-age=3, stale-while-revalidate=10`.
  3. On CDN miss, the **Query Gateway** checks its local in-process LRU cache (`1s` refresh), falling back to a single `GET` from a **Materialized Top-K Store** read replica.
  4. The Gateway strips any item present in the in-memory **T&S Denylist**, slices the top `50` from the over-fetched `200`, and returns.
- **Exact User Rank & Peer Read (`< 50ms` p99):**
  1. Query Gateway looks up `user_id`'s `(bucket_id, score)` from the Redis user-bucket hash.
  2. It fetches the tiny `bucket_counts` map (~100 integers, cached/pipelined) to sum all members in strictly higher score buckets, then runs `ZREVRANK` on the user's single bucket shard: `exact_rank = higher_buckets_sum + local_rank + 1`.
  3. For `±5` peers, it runs `ZREVRANGE` around `local_rank` (spanning into the adjacent bucket only if `local_rank < 5` or within 5 of the bucket tail).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram establishes the dual-engine separation. Now let's dissect the **five hardest scaling walls** where production ranking systems actually break.

---

### Deep Dive 1: Exact Gaming Leaderboards at 100M Players — Sharding, Rank Trees & Tie-Breaking

#### The Bottleneck & Failure Scenario
A single Redis `ZSET` is brilliant up to ~5M players and ~50K writes/sec. At **100M players** and **500K peak score updates/sec**, a single Redis primary hits three walls simultaneously: (1) single-threaded CPU saturates well before 500K `ZADD`/sec, (2) 13+ GB memory causes multi-minute fork/RDB stalls and painful failover rebuilds, and (3) naive **hash-sharding by `user_id`** across 16 Redis nodes destroys global ranking—answering `GET /rank/{user_id}` requires scattering `ZCOUNT (score, +inf)` to all 16 shards, and fetching `±5` neighbors requires a 16-way distributed merge-sort on every request!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Redis ZSET** | Dead simple; exact `O(log N)` rank & `±N` peers. | Hits single-core CPU wall (~80K WPS) and large failover blast radius past ~10M users. | Mid-size games (<5M active players). |
| **B. Hash-Sharded ZSETs (`hash(user_id) % S`)** | Perfect write load balance; zero score skew. | Every `rank` or `±5` read does `O(S)` scatter-gather; tail latency degrades as `S` grows. | Write-heavy boards with rare rank reads. |
| **C. Relational DB B-Tree (`ORDER BY score DESC`)** | Durable ACID storage; zero extra infra. | `COUNT(*) WHERE score > X` is `O(N)` index scan—completely unusable at 100M rows. | Small internal dashboards (<100K rows). |
| **D. Score-Range Buckets + Prefix-Sum Count Tree** | Exact rank in `O(1)` bucket sum + 1 shard `ZREVRANK`; `±5` peers hit 1 shard (2 at boundary); scales linearly across shards. | Requires dynamic bucket splitting on score skew and two-step moves when crossing bucket bounds. | **Chosen Approach** (100M+ exact leaderboards). |

#### Concrete Mechanics
1. **Score-Range Partitioning with Hierarchical Count Tree:** Partition the score space into `B` ordered buckets (e.g., `B = 128` shards/keys, each holding ~800K users, dynamically split via an offline rebalancer if any bucket exceeds 2M users—just like B-Tree node splitting, since scores often cluster around a Gaussian bell curve). Maintain a tiny **Bucket Count Hash / Fenwick Tree** storing the exact cardinality of every bucket.
   - **Same-Bucket Update (95% of writes):** Single `ZADD` on 1 shard; `bucket_counts` unchanged!
   - **Cross-Bucket Move (5% of writes):** Execute `ZREM` on `old_bucket`, `ZADD` on `new_bucket`, and atomic `HINCRBY -1 / +1` on `bucket_counts`. (A periodic reconciliation sweep compares `ZCARD` vs. `bucket_counts` to eliminate any partial-crash drift.)
   - **Exact Rank Lookup:** Read `bucket_counts` (cached 200ms or fetched in 1 pipeline round-trip) + 1 `ZREVRANK` on the user's shard. Total: **1–2 Redis ops**, zero scatter-gather!

```text
  Score Space:  [0..999]   [1000..4999]   [5000..19999]   [20000..+inf]
  Bucket ID:       B0           B1              B2              B3
  Shard:        Redis-1      Redis-2         Redis-3         Redis-4
  Count:        42.1M        38.4M           17.2M            2.3M
                                               ^
  Query Rank of usr_4410 (score=14,200 in B2): |
   1) Higher buckets sum = count(B3) = 2,300,000
   2) Local ZREVRANK in B2 (Redis-3) =   184,120
   3) Exact Global Rank              = 2,484,121  (1 shard hit!)
```

2. **Deterministic Tie-Breaking (Avoiding Float64 Precision Traps):** Redis ZSET scores are IEEE-754 `float64`, giving **53 bits of exact integer precision** (`~9 × 10^15`).
   - If scores fit in `31 bits` (`<= 2.1B`), pack a `22-bit` inverted season-relative second offset (`MAX_SEASON_SEC - elapsed_sec`, covering 48 days) into the low bits: `packed = (score << 22) | (4194303 - elapsed_sec)`. Higher score wins; ties automatically award the earlier achiever a higher `packed` float!
   - If raw scores exceed 31 bits or require millisecond ties, store exact `score` as the ZSET score and break ties within equal-score peers using **lexicographical sub-keys** (`"{inv_ts}:{user_id}"`) or a small secondary sort on the tied score slice.

---

### Deep Dive 2: Heavy-Hitter Sliding-Window Trending Top-K — Sketches, Panes & Watermarks

#### The Bottleneck & Failure Scenario
Computing trending items over `5m`, `1h`, and `24h` sliding windows across **100M distinct items** and **1,000 slices** breaks exact counting: storing a hash map per minute-pane requires **>1 TB of RAM** and creates catastrophic RocksDB compaction/GC pauses. Worse, naive **Count-Min Sketch (CMS)** only supports *additions* (cannot cleanly expire events leaving a sliding window) and suffers from **hash-collision overestimation** where millions of "mice" (low-count items) inflate counts and pollute the Min-Heap.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Exact HashMap + Heap per Sliding Window** | 100% exact counts for all items. | Terabytes of RAM at 100M items × 1,000 slices; OOM under bot cardinality attacks. | Small catalogs (<100K items, few slices). |
| **B. Count-Min Sketch (CMS) + Min-Heap** | Tiny fixed memory (`w = ⌈e/ε⌉, d = ⌈ln(1/δ)⌉` -> ~76 KB for `ε=0.001, δ=0.001`); mergeable across nodes. | Overestimation bias from mice collisions; cannot track item IDs without a side heap; deletions require per-pane ring buffers. | Mergeable distributed frequency estimation. |
| **C. Space-Saving (Stream-Summary)** | Deterministic bounded error; tracks IDs + counts natively in `O(1/ε)` counters; no false negatives for heavy hitters. | Slightly harder to merge across sliding panes with arbitrary decay; new items can briefly displace rising candidates. | Single-window exact-ish top-K streams. |
| **D. HeavyKeeper + Tumbling 1-Min Pane Ring Buffer** | Exponential decay (`b^(-C)`) aggressively evicts mice while shielding elephants; tiny fixed RAM; clean `O(1)` pane expiration. | Slightly more complex tuning (`b = 1.08`, bucket array size) than textbook CMS. | **Chosen Approach** (High-cardinality sliding Top-K). |

#### Concrete Mechanics
1. **Tumbling Micro-Panes + Hierarchical Rollup Ring Buffer:** Never evict individual events from a sliding window! Instead, divide time into **1-minute tumbling panes**:
   - **`5m` Sliding Window:** Sum/merge the 5 active 1-min panes (drop oldest pane every 60s; emit speculative partial updates every 5s).
   - **`1h` Sliding Window:** Sum/merge 60 active 1-min panes (maintained incrementally as `rolling_1h = rolling_1h + new_pane - expired_pane` for CMS, or unioning top-`5K` candidate HeavyKeeper summaries per pane).
   - **`24h` Sliding Window:** Roll up closed 1-min panes into **1-hour panes** (only 24 hourly summaries in memory!).
2. **How HeavyKeeper Protects Elephants from Mice:** Each pane maintains a fixed-size hash table (`d = 2` rows × `w = 2,048` fingerprint/count cells = **~64 KB**) plus a Min-Heap of size `2K` (`400` candidates). When a new item hashes to a cell occupied by a different item with count `C`, HeavyKeeper decrements `C` with probability **`P = b^(-C)`** (e.g., `b = 1.08`):
   - If `C = 2` (a mouse), `1.08^(-2) = 85.7%` decay chance -> evicted immediately!
   - If `C = 10,000` (a viral elephant), `1.08^(-10000) ≈ 0` -> mathematically immune to eviction by bot-generated noise!
   - Merging 60 1-min panes only unions the small set of surviving top candidates (`<= 400` per pane) with exact counts queried/summed across panes.

```text
  Event Stream (Event-Time Watermark = T - 10s, Allowed Lateness = 2m)
        |
        v
  +-----+-----+-----+-----+-----+-----+
  | Pane t-5  | t-4 | t-3 | t-2 | t-1 |  <-- Live Pane t (Flush every 5s)
  | (Expired) | [HeavyKeeper ~64KB ea]|
  +-----------+--+--+--+--+--+--+--+--+
                 |     |     |     |
                 +-----+--+--+-----+
                          v
        [Window Merger: Union Top-400 Candidates per Pane]
        - 5m  window: merge last 5 x 1m panes
        - 1h  window: merge last 60 x 1m panes
        - 24h window: merge last 24 x 1h rolled-up panes
```

3. **Watermarking & Late Events:** Mobile clients frequently deliver events 15–90 seconds late after exiting a subway tunnel. Flink tracks **Event-Time Watermarks** (`max_observed_event_time - 10s`), fires speculative early triggers every `5s` for fresh UI updates, keeps each 1-min pane mutable for `2 minutes` of **allowed lateness** to absorb stragglers, and routes ultra-late events (`> 2m`) to a side output (logged to S3 Iceberg so they don't corrupt live sliding panes).

---

### Deep Dive 3: Viral Hot-Key Aggregation & Multi-Dimensional Slicing

#### The Bottleneck & Failure Scenario
Suppose a major celebrity launches a product or a flash-sale TV ad airs during the Super Bowl. Suddenly, `sku_9912` receives **600K events/sec** out of 5M total EPS. Two disasters strike simultaneously:
1. **Hot-Partition Meltdown:** Partitioning Kafka or Flink `keyBy(entity_id)` routes all 600K EPS to a **single Kafka partition and a single Flink CPU core**, triggering unbounded backpressure, checkpoint timeouts, and cascading OOM kills.
2. **Dimensional Fan-Out Explosion:** Every event belongs to multiple slices (`global`, `region:US`, `cat:electronics`, `region:US,cat:electronics`). Naively fanning out 5M raw EPS × 4 slices = **20M EPS** before aggregation quadruples network shuffle and CPU cost!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct `keyBy(slice, entity_id)` Shuffle** | Simple Flink topology. | Instant single-core meltdown on viral hot keys; 4x raw shuffle amplification. | Uniform, low-skew workloads only. |
| **B. Static Salting on All Keys (`key#0..N`)** | Smooths hot keys evenly. | Multiplies state & network overhead by `N` even for millions of cold keys. | Small keyspaces with universal skew. |
| **C. Two-Level Local Combiner (Pre-Aggregate Before Fan-Out & Shuffle)** | Collapses 600K viral EPS into ~200 compact deltas/sec per core; eliminates hot-key bottlenecks without wasting state on cold keys. | Adds 500ms–1s micro-batching latency (negligible inside a 5s freshness SLA). | **Chosen Approach** (High-skew stream analytics). |

#### Concrete Mechanics
1. **Stage 0 (Ingest Partitioning):** Partition Kafka `raw.evt` randomly (or by `actor_id` for per-user dedup locality)—**never** by `entity_id`! Every Kafka partition gets an even ~1/P share of the viral SKU.
2. **Stage 1 (Map-Side Local Combiner in Flink):** Each parallel Flink task (say, 200 subtasks) maintains a tiny in-memory hash table buffered for `500ms` (or `10,000` records) keyed by `(entity_id, region, cat)`. Instead of shipping 3,000 raw clicks for `sku_9912` across the network every 500ms, the subtask folds them into **one compacted record**: `(sku_9912, US, electronics, delta=+3000, mini_hll_sketch)`.
3. **Post-Combine Dimensional Fan-Out:** Only *after* local combining reduces 5M raw EPS down to ~150K compacted tuples/sec do we fan out to the Control Plane's allowlisted cube slices (`global`, `region`, `cat`, `region:cat`). Because `global` still receives compacted updates from all 200 subtasks, `global` sees at most `200 tasks × 2 flushes/sec = 400 updates/sec` per hot key instead of `600,000/sec`!
4. **Adaptive Salted Sub-Aggregators for `global` Slice:** Even if 100K distinct items exist in the `global` slice, we shard Stage 2 by `(slice_id, hash(entity_id) % M)` (`M = 16` sub-aggregators per mega-slice), each emitting its local Top-`2K` every 2 seconds to a lightweight **Stage 3 Final Top-K Merger** that merges `16 × 400 = 6,400` entries in `< 2ms`.

```text
 [Kafka: Random/Actor Partitions (Even Load: 600K Viral EPS Spread Evenly)]
       |                    |                    |
       v                    v                    v
 [Flink Local Comb. 1] [Local Comb. 2] ... [Local Comb. 200]
  (500ms buffer: folds 3,000 raw clicks -> 1 delta + mini-HLL)
  (Fan-out to 4 allowed slices ONLY AFTER combining!)
       |                    |                    |
       +--------------------+--------------------+
                            | (Shuffle by slice_id + sub_shard)
                            v
     [Stage 2: Windowed HeavyKeeper + EWMA Scorer (M shards/slice)]
                            | (Emit local Top-200 every 2s)
                            v
     [Stage 3: Global Slice Merger -> Top-200 -> Materialized Redis]
```

---

### Deep Dive 4: True "Trending" Scoring (Velocity Decay & Spike Detection) & Anti-Gaming

#### The Bottleneck & Failure Scenario
If Walmart or Meta ranks solely by 1-hour raw count, *"bananas"*, *"toilet paper"*, and *"good morning"* occupy the Top-10 forever. True trending measures **surprising upward velocity**—an item selling 5,000 units/hour when its normal rate is 50 units/hour should crush an evergreen selling 10,000 units/hour every day. Simultaneously, adversaries attack both engines: click-farms bombard a spam product from 50 bots to force it onto Trending, while game cheaters replay HTTP score packets or hack client memory to submit `score = 999,999,999`.

#### Trade-Off Matrix (Trending Score Formula)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Raw Window Volume (`SUM`)** | Easy to explain ("Best Sellers"). | Dominated by evergreens; fails to detect emerging spikes. | "Top Best-Sellers" (not "Trending"). |
| **B. Gravity Decay (`V / (age + 2)^G`)** | Great for newly created posts (Hacker News / Reddit). | Breaks for pre-existing catalog items (a 2-year-old jacket suddenly going viral has huge `age`). | Fresh UGC feeds (news/forums). |
| **C. EWMA Baseline + Z-Score Burst × Unique-Actor Weight** | Detects breakouts on both brand-new and old catalog items; self-normalizes per item; bot-resistant via HLL. | Requires small per-candidate baseline state (`μ, σ²`) and floor tuning (`σ_floor`). | **Chosen Approach** (Trending items, sales, topics). |
| **D. Real-Time Deep ML Reranker** | Captures rich multi-signal context. | High inference latency/cost; overkill for first-pass streaming Top-K. | Optional Layer-2 rerank over Top-200. |

#### Concrete Mechanics
1. **EWMA + Z-Score Burst Formula:** For each candidate heavy-hitter, maintain an Exponentially Weighted Moving Average (`μ`) and variance (`σ²`) across recent 5-minute buckets (`α = 0.1`):
   ```text
   z_score     = (current_rate - mu) / max(sigma, sigma_floor)
   trend_score = max(0, z_score)
               * log2(1 + hll_unique_actors)
               * decay(t_since_peak)
   ```
   - **`sigma_floor` (e.g., `25` events/5m):** Prevents a dead item jumping from `0 -> 5` clicks (`z = +∞`) from beating a legitimate viral spike of `100 -> 5,000`.
   - **`log2(1 + hll_unique_actors)`:** Each HeavyKeeper candidate carries a compact **HyperLogLog (HLL)** register (~1 KB, `< 2%` error) tracking distinct `actor_id`s. If 10 bots generate 50,000 clicks, `hll_unique_actors ≈ 10` crushes the `trend_score` compared to 50,000 distinct humans!
   - **Time-of-Day Seasonality Adjustment:** To prevent 9:00 AM morning traffic surges from falsely marking *everything* as trending, normalize `current_rate` by the slice's global traffic ratio (`current_slice_total / avg_slice_total_for_hour`) before computing `z_score`.
2. **Multi-Layered Anti-Gaming:**
   - **Trending Pipeline:** (a) Sliding-window `event_id` deduplication in Flink Stage 1; (b) per-`actor_id` contribution cap (e.g., max 1 vote/min per item); (c) HLL unique-actor weighting; (d) authoritative backend events (e.g., confirmed `OrderPaid` events for Sales Trending rather than untrusted browser pixels).
   - **Gaming Leaderboard:** Never trust client-submitted scores! Scores must originate from **authoritative game servers** signed with short-lived HMAC keys (`X-Match-Signature`), validated against per-game sanity bounds (`max_delta_per_match`), and guarded by `match_id` idempotency in Cassandra. Suspected cheaters are moved into a **Shadow-Ban Leaderboard** (they still see themselves ranked, delaying adversary adaptation) while stripped from the public board.

---

### Deep Dive 5: High-Concurrency Read Serving, Zero-Stampede Caching & Friends Leaderboards

#### The Bottleneck & Failure Scenario
At **1M Read QPS**, every mobile app launch polls `/trending/top-k`. If the API layer uses lazy cache-aside with a 5-second Redis TTL, the exact millisecond a hot key expires (`global:1h`), **50,000 concurrent API workers** miss the cache and stampede the backend simultaneously. On the gaming side, users also want a **Friends Leaderboard** ("Rank among my 300 friends")—materializing a separate Redis ZSET for each of 100M users would create 100M ZSETs (30 billion entries, ~4 TB RAM!) and trigger massive write fan-out every time a popular streamer finishes a match.

#### Trade-Off Matrix (Read Serving Architecture)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct Flink Queryable State** | No external serving store. | Couples 1M read QPS to stateful stream engine; kills checkpoint stability. | Debugging only, never production reads. |
| **B. Lazy Cache-Aside (TTL on Miss)** | Standard web pattern. | Vulnerable to cache stampedes on TTL expiry; requires N+1 metadata hydration per miss. | Long-tail personalized queries. |
| **C. Push-Materialized Hydrated Snapshots + Multi-Tier Cache (CDN -> In-Proc -> Redis)** | Zero cache stampedes; hydrates item metadata once per 5s instead of 1M times/sec; survives complete Flink outage. | 2–5s bounded staleness (well within SLO). | **Chosen Approach** (Trending Top-K). |

#### Concrete Mechanics
1. **Push-Based Double-Buffered Snapshots:** Flink Stage 3 doesn't wait for readers to pull. Every `2s–5s`, a lightweight **Publisher Worker** receives the winning Top-200 IDs for each active slice, batch-fetches item titles/thumbnails/prices from the Catalog Cache **once**, serializes the full response JSON/Protobuf, and executes an atomic `SET topk:{board}:{slice}:{win} <blob> EX 300` in Redis (long 5-minute TTL acts purely as an emergency expiry floor, since fresh pushes overwrite it every 5 seconds!).
2. **Three-Tier Zero-Stampede Read Path:**
   - **Tier 1 (CDN / Edge):** Caches `/trending/top-k` with `max-age=3, stale-while-revalidate=10` (absorbs ~80–90% of global traffic).
   - **Tier 2 (Query Gateway In-Process Cache):** Refreshes hot slice blobs asynchronously via background single-flight polling every `1s` (zero synchronous miss storms).
   - **Tier 3 (Redis Read Replicas):** Serves long-tail slices in `< 3ms`.
3. **Zero-Fanout Friends Leaderboards (Read-Time Scatter):** Never store per-user friend ZSETs! When User A requests their Friends Leaderboard:
   - Fetch User A's friend list (`<= 500` IDs) from the Social Graph Cache (`< 3ms`).
   - Issue a single pipelined `HMGET` against a compact **User Score Cache** (Redis hash sharded by `user_id`, ~2.5 GB total for 100M players: `user_id -> score`).
   - Sort the `<= 500` `(friend_id, score)` pairs in-memory in `< 0.5ms` inside the Query Gateway and return! Zero write amplification, even for a celebrity with 10M followers.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Flink TaskManager / JobManager Crash** | Trending pipeline halts; sliding state lost. | **Incremental RocksDB Checkpoints** to S3 every 30s + Kafka offset rewind. Standby JobManager auto-recovers in `< 60s` (`RTO < 2 min`, `RPO <= 5s`). Meanwhile, CDN + Redis serve the last valid snapshot (`stale-while-revalidate`) so users see zero errors. |
| **Redis Leaderboard Shard Total Loss** | 1/B of exact gaming ranks unavailable or wiped. | **Multi-AZ Redis replicas** handle single-node failover in `< 15s`. For catastrophic full-shard loss, run a **Bucket Rebuild Job** streaming affected score ranges from **Cassandra (`RPO = 0`)** into a warm replacement shard, then swap routing atomically. |
| **Viral Spike Exceeds Flink Capacity (10x)** | Consumer lag climbs; memory pressure; OOM cascade. | Kafka buffers hours of backlog safely. Flink applies **backpressure**; if lag exceeds `30s`, trigger **Adaptive Sampling** (sample `1/N` raw clicks on trending streams, multiplying weight by `N`—statistically unbiased for heavy hitters!) to protect stability. |
| **Bucket Count Drift (Partial Cross-Bucket Move)** | Exact rank off by ±1..N across bucket boundaries. | Wrap same-shard updates in Lua; for cross-shard moves, emit a lightweight async **Bucket Reconciler** every 10s that reads authoritative `ZCARD` per bucket and atomically overwrites `bucket_counts`. |
| **Toxic / Recalled Item Hits #1 Trending** | Brand/legal damage if waiting for window expiration. | Over-fetch **Top-200** in Flink; Query Gateway checks an in-memory **T&S Denylist** synced via Redis Pub/Sub (`< 100ms` global propagation) and filters before slicing to Top-50. |

### Resiliency & Safety Controls
- **Bulkheads:** Isolate Kafka clusters/topics and Flink jobs for **Gaming Scores** (low volume, strict exactness, `< 500ms` SLA) from **Trending Clickstreams** (5M EPS, approximate, `< 5s` SLA). A retail flash-sale storm must never delay a gaming tournament rank update.
- **Graceful Degradation:** If the entire streaming tier fails for 10 minutes, the Query Gateway falls back to the last materialized snapshot in Redis (tagged with `"stale": true, "as_of": <ts>`) and finally to a static daily Best-Sellers fallback—preserving **99.99% read availability**.
- **Zero-Downtime Logic Upgrades:** Use **Flink Savepoints** or a **Blue/Green Shadow Pipeline** reading from Kafka `T - 24h` into a parallel Redis prefix (`topk_v2:*`) before cutting over reads.

### Observability & Security
- **Golden SLIs / Alerts:**
  - *Freshness:* Flink Event-Time Watermark Lag (`now() - watermark_ms`, alert `> 10s`), Snapshot Staleness Age in Redis (`> 15s`).
  - *Skew & Accuracy:* Per-subtask Kafka lag variance / hot-key Gini coefficient, HeavyKeeper decay eviction rate, periodic shadow exact-vs-sketch NDCG@50 accuracy audit against S3 Iceberg.
  - *Exact Leaderboard:* Redis CPU/memory per bucket shard (auto-trigger bucket split when `ZCARD > 2M`), Cassandra write latency, cross-bucket reconciler drift count.
- **Security & Privacy:** Hash/pseudonymize `actor_id` at the Ingest Gateway before writing to Kafka/Iceberg (GDPR/CCPA compliance); enforce mTLS + HMAC match signatures on gaming writes; maintain immutable audit logs for all T&S denylist overrides and score adjustments.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: An offensive hashtag or recalled hazardous product hits #1 Trending. How do you remove it globally in under 1 second without restarting Flink or flushing 1-hour windows?**
> Always over-materialize **Top-`4K`** (e.g., Top-200 when clients ask for Top-50) in the Materialized Top-K Store. Maintain a tiny **Trust & Safety Denylist** in PostgreSQL broadcast instantly via Redis Pub/Sub to every Query Gateway's in-memory set (`< 100ms`). Gateways filter out denylisted IDs before truncating to `K=50` (and purge CDN edge keys via surrogate-key invalidation), achieving sub-second global removal with zero pipeline disruption.

**Q2: Redis ZSET scores are IEEE-754 64-bit floats (only 53 bits of exact integer precision). What breaks if your game has 64-bit scores AND millisecond tie-breakers?**
> Bit-packing past 53 bits silently rounds off the lower bits, destroying tie-breaking! If scores fit in `<= 31 bits`, pack `(score << 22) | (MAX_SEC - elapsed_sec)` safely inside 53 bits. If scores exceed 31 bits (e.g., idle RPG damage numbers up to `10^18`), store a coarse `float64` bucket score or use **Redis `ZRANGEBYLEX`** with zero-padded fixed-width ASCII members (`"{inv_score_20d}:{timestamp_13d}:{user_id}"`) all sharing `score = 0`—giving arbitrary-precision exact lexicographical ordering in `O(log N)`!

**Q3: How do you handle monthly gaming season resets (100M players resetting to 0 at midnight UTC) without downtime or a massive write storm?**
> Never execute `DEL` or 100M `ZADD` resets in-place! Namespace every Redis key and Cassandra partition by `season_id` (e.g., `lb:xbox:s14:*` -> `lb:xbox:s15:*`). Pre-create empty bucket metadata for `s15` ahead of midnight, flip `active_season_id = s15` atomically in the Control Plane, let players populate `s15` organically on their first match, and retain read-only `s14` snapshots for historical "Previous Season" lookups before archiving to S3.

**Q4: Can we serve "Top 1.4% of players" (percentile rank) much cheaper than exact integer rank (`#1,412,093`) for 100M players?**
> Yes! If the product only needs percentile badges (e.g., "Top 1% Diamond Tier"), you don't need sharded ZSETs at all. Maintain a mergeable **DDSketch** or **t-digest** (or a 10,000-bin logarithmic score histogram) updated asynchronously in Flink/Redis (~50 KB total RAM!). Answering any user's percentile becomes a pure `O(1)` CDF lookup in memory with `< 0.1%` relative error.

**Q5: A buggy mobile app release retries every click 5 times with different timestamps. How do you stop it from hijacking Trending Top-K?**
> First, client SDKs generate a stable `event_id` per user action so Flink Stage 1 deduplicates network retries immediately. Second, even if the buggy app generates *new* `event_id`s, our **EWMA × `log2(1 + HLL(actor_id))`** scoring formula caps per-actor influence—50 repeated clicks from one device increment `HLL` by only `1`, while our per-`actor_id` rate cap at the Ingest Gateway / Flink drops bursts above `1 event/min/item`.

**Q6: You just discovered a bug in your EWMA trending formula that skewed rankings for the last 6 hours. How do you backfill and fix the live 24h window without dropping current traffic?**
> Leverage **Kappa Architecture** replay. Because Kafka retains 24h–7d of raw events (and S3 Iceberg holds older history), launch a **Shadow Flink Job** with the patched formula starting from offset `T - 24h`, writing materialized snapshots to a shadow Redis namespace (`topk_v2:*`). Once the shadow job catches up to real-time watermark lag `< 5s` and passes automated quality diffs, atomically flip the Query Gateway's active namespace from `topk_v1` to `topk_v2`, then decommission `v1`.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Dual-Engine Split** | **Path A (Exact Leaderboard):** Cassandra (`RPO=0`) + Score-Range Sharded Redis ZSETs + Bucket Count Tree (`< 500ms`). **Path B (Sliding Trending):** Kafka + Flink HeavyKeeper/CMS + Materialized Snapshots (`< 5s`). |
| **100M Exact Rank** | **Score-Range Buckets + Prefix-Sum Count Tree:** `rank = SUM(higher buckets) + local ZREVRANK` (1 shard hit, zero scatter-gather). |
| **Tie-Breaking** | Bit-pack `(score << 22) | (MAX_TS - ts)` inside float64's 53-bit mantissa; fall back to `ZRANGEBYLEX` zero-padded keys for `> 31-bit` scores. |
| **Sliding Window Top-K** | **1-min Tumbling Panes** in a ring buffer (`5m`, `1h`, rolled to `24×1h`) using **HeavyKeeper** (~64 KB/pane, `b^(-C)` decay shields elephants from mice) + Flink Event-Time Watermarks (`2m` allowed lateness). |
| **Viral Hot-Key Skew** | Random/actor Kafka partitioning -> **Flink Two-Level Local Combiner** (500ms micro-batch folds 600K viral EPS -> ~200 deltas/s) -> fan-out to allowlisted slices *after* combining. |
| **Trending & Anti-Cheat** | **EWMA + Z-Score** (`σ_floor` + seasonality norm) × `log2(1 + HLL unique actors)`; HMAC-signed server-only gaming score writes + Shadow-Ban board. |
| **1M QPS Read Serving** | **Push-Materialized Hydrated Top-200 Snapshots** -> CDN (`stale-while-revalidate`) -> In-Proc LRU -> Redis Replicas (zero cache stampedes); in-memory T&S denylist (`< 100ms` suppression). |
| **Friends Leaderboard** | Zero write fan-out: fetch `<= 500` friend IDs -> pipelined `HMGET` on compact User Score Hash -> sort in memory in `< 1ms`. |
