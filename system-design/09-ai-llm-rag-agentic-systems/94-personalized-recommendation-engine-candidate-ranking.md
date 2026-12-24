# Design a Personalized Recommendation Engine (Candidate Generation, Ranking & Serving)

> **Target Context:** ML Recommendations (Amazon, Netflix, Google, Meta, Walmart)

---

## 1. Problem Overview & Core Architectural Tension

A Personalized Recommendation Engine selects, scores, and orders the top `K` items (e.g., `20` products, videos, shows, or posts) for a specific user in a specific real-time context out of a dynamic catalog of **100M+ items** and **500M+ users**—all inside a strict **`< 100ms` p99** budget. Unlike deterministic search where an explicit query narrows the universe, a recommender must infer latent intent from long-term history, sub-second in-session behavior, item semantics, and business constraints simultaneously.

Three core architectural tensions make this system notoriously hard at scale:

1. **Catalog Scale vs. Sub-100ms Tail Latency:** Evaluating a rich deep neural ranker (with hundreds of user-item cross features) across `100M` items per request would take hours of GPU time. The system must compress `100M -> 2,000 -> 200 -> 20` through a **4-stage cascading funnel**, trading progressively finer precision against strict per-stage latency budgets without dropping the best items early.
2. **Real-Time In-Session Freshness vs. Offline Model Depth:** Offline batch-trained models learn rich cross-user patterns across billions of rows, but if a user rapidly skips 3 short videos or just purchased a stroller, stale batch recommendations immediately feel broken. Capturing `< 5s` in-session feedback requires a streaming feature pipeline tightly synchronized with online serving—without introducing **training-serving skew**.
3. **Short-Term Exploitation vs. Long-Term Ecosystem Health:** Greedily maximizing `P(click)` optimizes for clickbait, homogeneous filter bubbles, and rich-get-richer popularity bias—starving new items/creators and eroding long-term retention. Production recommenders must balance multi-objective value (clicks, completion, purchases, negative feedback), **exploration** (cold-start bandits), **diversity** (DPP/MMR), and hard business rules (inventory, geo-licensing, ads).

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Surface Personalized Serving:** Return ranked Top-`K` recommendations (`K = 20`) with cursor pagination across surfaces (Home feed, Next-Up/Detail page, Similar-Items) personalized to user profile, device, time, and locale.
2. **Real-Time In-Session Adaptation (`< 5s`):** Ingest live user interactions (clicks, skips, watch duration, cart adds, purchases, "Not Interested") so subsequent page loads immediately pivot away from skipped topics and suppress seen/bought items.
3. **Multi-Objective Value Optimization:** Jointly predict multiple user behaviors—`P(click)`, `P(watch_complete)`, `P(buy)`, and `P(not_interested)`—and combine them via a tunable business value formula.
4. **Diversity, Eligibility & Policy Enforcement:** Deduplicate recently seen items, filter out-of-stock/geo-blocked/policy-violating items in near real time, enforce topic/creator diversity and fairness caps, and interleave sponsored ads or promo cards cleanly.
5. **Cold-Start & Controlled Exploration:** Recommend relevant items to brand-new users (zero history) and give newly uploaded items/creators fair exposure via content embeddings and contextual bandits.
6. **Experimentation & Point-in-Time Logging:** Support safe online Interleaving and layered A/B tests while logging exact serving-time features for zero-skew offline training.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **500M+ MAU** (`150M` DAU), **100M+ active catalog items** (`~1M` new items/day). |
| **Serving Latency** | **`< 100ms` p99** end-to-end (`< 45ms` p50) across all 4 funnel stages. |
| **Feature Freshness** | **`< 5s` p99** from user click/skip event to updated Online Feature Store & seen-item filter. |
| **Catalog/Policy Freshness** | **`< 1s`** for hard policy takedowns and out-of-stock suppression; **`< 15 min`** for new-item indexing into cold-start/ANN pools. |
| **Availability** | **99.99%** serving SLA with automated multi-tier **graceful degradation** (never return an empty feed). |
| **Consistency** | Eventual consistency (`< 5s`) for behavioral features & embeddings; near-strong consistency for inventory/compliance kill-switches. |
| **ML Correctness & Privacy** | **Zero training-serving skew** (logged serving features + shared transform specs); GDPR/CCPA user deletion & opt-out compliance. |

### Out of Scope
- Core transactional checkout, payment processing, or media CDN video transcoding/delivery.
- Building a full real-time bidding (RTB) ad exchange (we integrate an Ad Candidate Service via clean slotting contracts in the L3 Re-Ranker).
- Custom CUDA kernel authoring (we deploy models on Triton Inference Server / TensorRT / ONNX Runtime).

---

## 3. Back-of-the-Envelope Estimations

Assume a consumer scale platform (**YouTube / Amazon / Netflix / Meta** tier): **500M MAU** (`150M` DAU) and **100M active items**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Rec Serving Read QPS** | `150M` DAU × `20` feeds/day / `86,400s` (4x peak) | **~35K QPS avg, ~140K QPS peak** |
| **Interaction Event Write QPS** | `3B` req/day × `20` impr + clicks/skips (~25% ratio) | **~300K EPS avg, ~1.2M EPS peak** |
| **L1 Pre-Ranker Evaluations** | `140K` peak QPS × `2,000` candidates | **~280M item-scores / sec peak** |
| **L2 Deep Ranker Evaluations** | `140K` peak QPS × `200` candidates | **~28M neural scores / sec peak** |
| **ANN Vector Index RAM** | `100M` items × `128`-dim FP16 (`256B`) × `2.5x` HNSW | **~64 GB / replica** (`~16 GB` w/ PQ) |
| **Online Feature Store (Users)** | `500M` users × `2 KB` (profile + seq + Bloom filter) | **~1.0 TB RAM** (`~3 TB` w/ 3x rep) |
| **Online Feature Store (Items)** | `100M` items × `2 KB` (stats + flags + sparse IDs) | **~200 GB RAM** (`~600 GB` w/ 3x rep) |
| **Feature Fetch Fan-Out (Peak)** | `140K` QPS × `200` L2 items (if remote RPC per item) | **~28M item lookups / sec!** |
| **Training Impression Logs** | `3B` req × `20` items × `1 KB` logged features | **~60 TB/day raw (~10 TB/day Parquet)** |

### Architectural Implications
- **Why the 4-Stage Funnel is Non-Negotiable:** Running a heavy DLRM/MMoE model (`~0.05ms` amortized batched GPU cost per item) on `100M` items would require `5,000 seconds` per request. Narrowing `100M -> 2,000 -> 200 -> 20` caps peak L2 GPU throughput at **28M item-scores/sec** (~1,400–1,800 inference GPUs using FP16 dynamic batching at ~15K–20K items/sec/GPU), fitting comfortably under `< 35ms` for L2.
- **Avoid Remote Network Fan-Out for Item Features:** Fetching `28M` item feature records/sec over Redis RPCs saturates network NICs and spikes p99 tail latency. Because the hot item working set (top `10M` items serving >95% of candidate hits) is only **~20 GB**, L1/L2 ranker hosts keep a **local in-memory / RocksDB item-feature cache** synced asynchronously, leaving remote Redis solely for `140K` QPS single-key user-context fetches.
- **Partitioned Streaming + Log-and-Wait Lakehouse:** `1.2M` peak EPS and `60 TB/day` raw serving logs cannot hit OLTP databases. Events flow through **Kafka -> Flink** for `< 5s` stateful updates and sink as columnar **Apache Iceberg / Parquet** on S3/GCS for distributed GPU training.

---

## 4. Core Entities & Data Model

A production recommender splits cleanly across **four storage planes**: real-time serving state, ANN vector indexes, streaming state, and the offline training lakehouse.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Online Feature Store (User + Session + Seen Filter)** | **Redis Cluster / Aerospike** (sharded by `user_id`) | Sub-3ms point lookups at `140K+` QPS; native TTLs, byte arrays for Bloom filters, and ring buffers for last-50 session events. |
| **Item Feature & Eligibility Store** | **Aerospike / ScyllaDB** + **Local Host Cache (RocksDB/RAM)** | `~200 GB` total; hot items cached in ranker RAM to eliminate `28M/s` network fan-out; fast Kafka push updates for `< 1s` out-of-stock/policy flags. |
| **ANN Vector Index (Stage 1 Retrieval)** | **Distributed ScaNN / FAISS (IVF-PQ) / HNSW Shards** | Sub-15ms approximate nearest neighbor search across `100M` 128-dim vectors with horizontal sharding and atomic blue-green index swaps. |
| **Real-Time Feedback Pipeline** | **Apache Kafka + Apache Flink (RocksDB State)** | Partitioned by `user_id` for ordered per-user session sequences and sliding-window aggregations in `< 5s`. |
| **Offline Training Lakehouse & Feature Store** | **S3 / GCS + Apache Iceberg (Parquet) + Spark** | Handles `10 TB/day` compressed impression/feature logs; time-travel snapshots for reproducible offline replay and point-in-time joins. |
| **Model & Experiment Registry** | **PostgreSQL + S3 Artifact Store** | Versioned model weights (ONNX/TensorRT), feature schemas, business value weights (`w1..w4`), and A/B experiment hash-layer configs. |

### Concrete Schema Outline

```json
// 1. Online User Feature Record (Redis / Aerospike, Key: "u:{user_id}")
{
  "user_id": "u_884210",
  "user_emb_v42": [0.12, -0.44, "... (128 FP16 dims)"],
  "long_term_cats": {"sci_fi": 0.81, "running": 0.64},
  "session_seq": [
    {"item_id": "i_991", "act": "SKIP", "dwell_ms": 800, "ts": 1797745501},
    {"item_id": "i_994", "act": "SKIP", "dwell_ms": 600, "ts": 1797745503},
    {"item_id": "i_998", "act": "CLICK", "dwell_ms": 42000, "ts": 1797745510}
  ],
  "neg_topic_decay": {"prank_videos": 0.92},
  "seen_bloom_b64": "H4sIAAAAAAAA... (2 KB rolling 7d Bloom filter)",
  "updated_at_ms": 1797745512000
}
```

```json
// 2. Online Item Feature & Eligibility Record (Key: "i:{item_id}")
{
  "item_id": "i_77312",
  "creator_id": "c_4410",
  "category_id": "cat_trail_shoes",
  "item_emb_v42": [0.09, -0.39, "... (128 FP16 dims)"],
  "content_emb_v7": [0.21, 0.14, "... (multimodal cold-start vector)"],
  "stats_1h": {"impr": 18200, "ctr": 0.084, "comp_rate": 0.71, "buy": 0.022},
  "price_minor": 12999,
  "margin_bps": 3200,
  "eligible_geos": ["US", "CA", "UK"],
  "in_stock": true,
  "policy_status": "ACTIVE",
  "created_at": 1797700000
}
```

```sql
-- 3. Offline Logged-at-Serving Training Table (Iceberg, Partitioned by dt/hr)
CREATE TABLE rec_training_examples (
  impression_token   STRING    NOT NULL, -- Joins serving features to labels
  request_id         STRING    NOT NULL,
  user_id            STRING    NOT NULL,
  item_id            STRING    NOT NULL,
  surface            STRING    NOT NULL, -- HOME | NEXT_UP | PDP_SIMILAR
  shown_position     INT       NOT NULL, -- Used by Position-Bias Tower!
  propensity_score   DOUBLE,             -- For IPS counterfactual eval
  experiment_bucket  STRING    NOT NULL,
  dense_features     ARRAY<FLOAT>,       -- Exact snapshot served online
  sparse_features    MAP<STRING, BIGINT>,
  label_click        TINYINT,            -- Joined async (5m / 24h window)
  label_complete     TINYINT,
  label_buy          TINYINT,
  label_not_interest TINYINT,
  event_ts           TIMESTAMP NOT NULL
) PARTITIONED BY (days(event_ts), hours(event_ts));
```

> **Why `impression_token` is mandatory:** Every item shown to a user carries a signed, opaque `impression_token` encoding `(request_id, item_id, position, model_version, exp_id)`. When a user clicks 10 seconds later or buys 6 hours later, the client echoes that token—enabling exact attribution and zero-skew feature-to-label joins.

---

## 5. API & System Interface Contract

### 1. Personalized Recommendation Serving API (Edge -> Rec Orchestrator)
```http
POST /v1/recommendations:rank
Authorization: Bearer <user_jwt>
X-Request-Id: req_99a81f2c
```
**Request:**
```json
{
  "user_id": "u_884210",
  "session_id": "sess_39f10",
  "surface": "HOME_FEED",
  "limit": 20,
  "page_token": "cursor_eyJvZmZzZXQiOjIwfQ==",
  "context": {
    "geo": "US-CA",
    "device": "IOS_MOBILE",
    "locale": "en-US",
    "local_hour": 21,
    "client_recent_seen_ids": ["i_991", "i_994", "i_998"]
  }
}
```
**Response (`200 OK`, `< 100ms` p99):**
```json
{
  "request_id": "req_99a81f2c",
  "model_version": "l2_mmoe_v42_canary",
  "degradation_tier": 0,
  "next_page_token": "cursor_eyJvZmZzZXQiOjQwfQ==",
  "items": [
    {
      "item_id": "i_77312",
      "position": 1,
      "slot_type": "ORGANIC",
      "reason_tag": "Because you watched Trail Tech",
      "impression_token": "imp_v1.eyJyZXEiOiI5OWE4MSIsInBvcyI6MX0.sig"
    }
  ]
}
```
*(Passing `client_recent_seen_ids` for the last ~20 items guarantees zero instant duplicates even if the async Flink pipeline is lagging by 2 seconds.)*

### 2. Real-Time User Interaction Event Ingest (Client -> Kafka Edge)
```http
POST /v1/events:ingest
```
**Request:**
```json
{
  "events": [
    {
      "event_id": "evt_7f881a",
      "user_id": "u_884210",
      "session_id": "sess_39f10",
      "item_id": "i_77312",
      "impression_token": "imp_v1.eyJyZXEiOiI5OWE4MSIsInBvcyI6MX0.sig",
      "action": "SKIP",
      "dwell_ms": 750,
      "client_ts_ms": 1797745515200
    }
  ]
}
```
*Returns `202 Accepted` immediately upon Kafka ACK. `event_id` deduplicates mobile network retries in Flink.*

### 3. Internal L2 Deep Ranker RPC (Orchestrator -> Triton GPU Cluster, gRPC)
```text
rpc ScoreBatch(ScoreBatchRequest) returns (ScoreBatchResponse)
  deadline_ms: 35
  request:  { user_dense[], user_seq_ids[50], item_ids[200], context{} }
  response: { scores[200]: { p_click, p_complete, p_buy, p_not_int } }
```

### 4. Near-Real-Time Eligibility / Takedown Hook (Catalog/Trust -> Edge)
```http
POST /v1/catalog/items/{item_id}:status
Idempotency-Key: inv_77312_oos_1797745520
```
**Request:** `{"in_stock": false, "policy_status": "ACTIVE", "geo_block": []}`
*Publishes to a high-priority compacted Kafka topic (`catalog.eligibility`) consumed in `< 1s` by L3 Re-Rankers and local caches.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture unites **three continuous loops**: the `< 100ms` **Online 4-Stage Serving Funnel**, the `< 5s` **Real-Time In-Session Feedback Loop**, and the **Offline Training & Index Publishing Loop**.

```text
+----------------------------------------------------------------------------+
|                       ONLINE SERVING PATH (< 100ms p99)                    |
|                                                                            |
| [Client] -> [API GW] -> [Rec Orchestrator] <--> [Exp / A-B Router]         |
|                              |   |                                         |
|           (1) User+Ctx (4ms) |   | (2) Log Serving Features (Async Kafka)  |
|                              v   +------------------------+                |
|                    [Online Feature Store]                 |                |
|                    (Redis/Aerospike: User,                |                |
|                     Seq, Seen Bloom)                      |                |
|                              |                            |                |
|  +---------------------------v-------------------------+  |                |
|  | STAGE 1: Multi-Source Candidate Gen (100M -> 2,000) |  |                |
|  | [Two-Tower ANN] [Item-Item] [Session Seq] [Explore] |  |                |
|  +---------------------------+-------------------------+  |                |
|                              v (~15ms)                    |                |
|  +-----------------------------------------------------+  |                |
|  | STAGE 2: L1 Pre-Ranker (2,000 -> 200)       (~12ms) |  |                |
|  | Lightweight Dot-Product / Distilled MLP + Local Ram |  |                |
|  +---------------------------+-------------------------+  |                |
|                              v                            |                |
|  +-----------------------------------------------------+  |                |
|  | STAGE 3: L2 Heavy Deep Ranker (200 -> 50)   (~35ms) |  |                |
|  | GPU Triton (DLRM/DCN/MMoE) -> P(clk,cmp,buy,neg)    |  |                |
|  +---------------------------+-------------------------+  |                |
|                              v                            |                |
|  +-----------------------------------------------------+  |                |
|  | STAGE 4: L3 Re-Ranker & Business Policy (50 -> 20)  |  |                |
|  | Eligibility, Bloom Dedup, DPP/MMR, Fairness, Ads    |  |                |
|  +---------------------------+-------------------------+  |                |
|                              v (~10ms)                    |                |
|                    [Ranked Top-20 Response]               |                |
+-----------------------------------------------------------|----------------+
                               |                            |
        (Clicks, Skips, Buys)  v                            v
+------------------------------+----------------------------+----------------+
|          REAL-TIME FEEDBACK (< 5s)      |    OFFLINE TRAINING & INDEX      |
| [Event Ingest] -> [Kafka: interactions] | [Kafka: served_features]         |
|                          |              |        |                         |
|                          v              |        v (Point-in-Time Join)    |
|                 [Flink Stream Engine]   | [S3 Iceberg Lakehouse + Spark]   |
|                 (Dedup, 50-Seq, Bloom,  |        |                         |
|                  1h Rolling Item Stats) |        v                         |
|                          |              | [GPU Training: Two-Tower / MMoE] |
|                          +---> Updates  |        |                         |
|                          Online Feature |        v (Blue-Green Swap)       |
|                          Store (< 5s)   | [ANN Index Builder & Model Reg]  |
+----------------------------------------------------------------------------+
```

### End-to-End Latency Budget (`< 100ms` p99)
```text
Stage                        Item Count      p50     p99 Budget
---------------------------------------------------------------
Gateway + User Feature Fetch    --            4ms       10ms
Stage 1: Candidate Gen (Par) 100M -> 2,000    9ms       18ms
Stage 2: L1 Pre-Ranker       2,000 -> 200     6ms       12ms
Stage 3: L2 Multi-Task GPU   200 -> 50       18ms       35ms
Stage 4: L3 Re-Rank/Policy   50 -> 20         5ms       12ms
Serialize + Async Log + Net     --            3ms       13ms
---------------------------------------------------------------
TOTAL END-TO-END                             45ms      100ms
```

### Read Path Walkthrough (Online Recommendation Request)
1. **Hydrate User & Experiment Context:** The **Rec Orchestrator** resolves the user's experiment layer assignments and executes a single pipelined read from the **Online Feature Store** (`Redis/Aerospike`) to retrieve the user's dense embedding, last-50 session sequence, negative-topic decay weights, and 7-day seen-item Bloom filter (`< 10ms`).
2. **Stage 1 — Multi-Source Retrieval (`100M -> 2,000`):** The Orchestrator fans out in parallel with a hard `18ms` deadline to four candidate generators (Two-Tower Neural ANN, Item-Item Co-occurrence, Session Sequence Retriever, and Trending/Explore), merges and deduplicates candidate IDs, and caps the merged pool at `2,000`.
3. **Stage 2 — L1 Pre-Ranking (`2,000 -> 200`):** A lightweight CPU/ONNX scoring service evaluates all `2,000` candidates using pre-cached local item features and compact dot-product/shallow MLP models to prune down to the top `200` in `< 12ms`.
4. **Stage 3 — L2 Heavy Multi-Task Ranking (`200 -> 50`):** The top `200` candidates are packed into a single batched gRPC tensor and sent to **Triton GPU** running a deep multi-task model (DLRM/DCN-v2/MMoE). It returns calibrated probabilities `[P(click), P(watch_complete), P(buy), P(not_interested)]` for each item, combined via the business value formula.
5. **Stage 4 — L3 Re-Ranking & Business Policy (`50 -> 20`):** The top `50` items pass through hard eligibility filters (live inventory/geo/policy), seen-item Bloom filter + client recent IDs, **DPP/MMR diversification**, creator fairness caps, and sponsored ad/promo interleaving to emit the final `20` items with signed `impression_token`s.
6. **Async Feature Logging:** Non-blocking fire-and-forget writes push the exact served feature snapshots (sampled 10–100% by surface) to Kafka for zero-skew offline training.

### Write Path Walkthrough (Feedback & Model Refresh)
1. **Real-Time Loop (`< 5s`):** Client interaction events hit `Event Ingest -> Kafka`. **Apache Flink** deduplicates by `event_id`, appends the event to the user's rolling 50-item session sequence, updates negative-feedback decay counters and the seen-item Bloom filter, updates 1-hour sliding item CTR/velocity counters, and writes directly to the Online Feature Store.
2. **Offline Training Loop (Hourly / Daily):** Served feature logs and interaction labels join in **Iceberg/Spark** via `impression_token`. Distributed PyTorch/TF GPU jobs retrain the Two-Tower Retrieval model and L2 MMoE Ranker (with incremental hourly online fine-tuning for hot ID embeddings).
3. **Index & Model Rollout:** The offline pipeline encodes all `100M` items into fresh embeddings, builds quantized ANN index shards, validates offline AUC/Recall@K gates, and performs an atomic **Blue-Green swap** on serving nodes.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline funnel sketches the right boxes, but five subtle engineering walls separate toy recommenders from systems powering Amazon, Netflix, YouTube, and Meta.

---

### Deep Dive 1: The 4-Stage Funnel & Multi-Source Candidate Generation

#### The Bottleneck & Failure Scenario
No single retrieval algorithm captures every dimension of user intent. A pure Two-Tower neural embedding excels at broad long-term semantics but misses exact item-to-item complements (buying a camera -> needs an SD card) and lags behind a user's sudden shift in mood 10 seconds ago. Conversely, sending `2,000` raw candidates directly into a heavy L2 cross-network blows our GPU budget by **10x** (`280M` heavy scores/sec).

#### Trade-Off Matrix (Stage 1 ANN Vector Index Engines)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Exact Brute-Force (`FLAT`)** | 100% recall; zero index build time. | `O(N)` scan; takes seconds on `100M` items even on GPU. | Tiny catalogs (`< 100K` items). |
| **B. Pure HNSW Graph** | High recall (>97%) at sub-10ms latency; supports dynamic incremental inserts. | High RAM overhead (`~64–80 GB` per `100M` replica) and slow full graph rebuilds. | Medium catalogs (`1M–20M`) or fresh hot-item index shard. |
| **C. FAISS IVF-PQ** | Massive compression (`8–16x` smaller RAM via Product Quantization). | Lower recall unless oversampling (`nprobe` high); quantization distorts inner-product ranking. | Memory-constrained giant catalogs (`1B+`). |
| **D. Sharded ScaNN (Anisotropic Quantization) + Hot HNSW Delta Shard** | Best speed/recall Pareto frontier for MIPS (Maximum Inner Product Search); tiny RAM (`~16 GB` quantized); Delta HNSW absorbs new items in `< 5 min`. | Requires two-shard query merge + periodic nightly full compaction. | **Chosen Approach** (100M+ dynamic catalog). |

#### Concrete Mechanics
1. **Four Parallel Retrieval Sources (Fan-Out Budget `18ms`):**
   - **Two-Tower Neural ANN (`~1,000` candidates):** User Tower encodes user profile + long-term history into a `128`-d vector `u` at request time; Item Tower pre-computes `128`-d vectors `v_i` offline into sharded ScaNN. Inner product `u · v_i` retrieves personalized semantic matches.
   - **Item-Item Co-occurrence / Swing Graph (`~400` candidates):** Seeded from the user's last 5 clicked/purchased items, looks up precomputed high-lift neighbors in Redis/RocksDB (captures exact complements like *iPhone -> MagSafe case* better than dense embeddings).
   - **Real-Time Session Sequence Retriever (`~400` candidates):** Runs a lightweight Transformer/GRU encoder (e.g., SASRec) over the user's *live* last-20 session actions to produce a short-term intent vector `u_session` and queries ANN—catching sudden intent pivots mid-session.
   - **Trending / Geo-Popular & Exploration Pool (`~200` candidates):** Pre-materialized per-geo velocity lists + Contextual Bandit cold-start candidates (guarantees fresh viral hits and new items enter the funnel).
2. **Stage 2 — Why L1 Pre-Ranking Exists (`2,000 -> 200`):**
   L1 bridges the **recall-vs-compute gap**. Unlike Two-Tower (which forbids user-item interaction until the final dot product), L1 uses a fast **distilled 2-layer MLP / COLD model** trained via knowledge distillation from L2's outputs, ingesting ~30 cheap pre-cached features (category match, item 1h CTR, price tier, user affinity) to discard 90% of weak candidates in `< 12ms` on CPU.
3. **Stage 3 — L2 Heavy Multi-Task Deep Ranker (`200 -> 50`):**
   L2 runs **DLRM / DCN-v2** (explicit bounded-degree feature crosses) combined with **MMoE (Multi-gate Mixture-of-Experts)** to share lower representations while avoiding *negative transfer* between conflicting objectives (e.g., clickbait has high `P(click)` but terrible `P(watch_complete)` and high `P(not_interested)`). Each task head outputs a calibrated probability, combined via a tunable **Business Value Formula**:

```text
  [100M Items]
       |
       +--> Two-Tower ANN (1000) --+
       +--> Item-Item Graph (400) -+--> [Merge & Dedup: 2,000]  (< 18ms)
       +--> Session Seq ANN (400) -+              |
       +--> Trending/Explore (200)-+              v
                                      [L1 Pre-Ranker: 200]      (< 12ms)
                                                  |
                                                  v
                                      [L2 MMoE/DCN GPU Ranker]  (< 35ms)
                                       |    |       |       |
                                    P(clk) P(cmp) P(buy) P(neg)
                                       \    |       |      /
                                        v   v       v     v
Value(u,i) = w1*P(clk) + w2*P(cmp) + w3*P(buy)*log(1+margin) - w4*P(neg)
                                                  |
                                                  v
                                      [L3 Policy/DPP: Top 20]   (< 12ms)
```
*(Weights `w1..w4` are tuned via Bayesian Optimization / Pareto frontier search against online A/B North Star metrics—never hardcoded permanently.)*

---

### Deep Dive 2: Real-Time In-Session Feedback Loop (`< 5s`) & Feature Fan-Out

#### The Bottleneck & Failure Scenario
Imagine a user opens the feed and immediately swipes past 3 cooking videos in 4 seconds (`dwell_ms < 800ms`). If user features update via hourly Spark jobs, Page 2 serves 5 more cooking videos and the user closes the app. Simultaneously, serving real-time features at `140K` QPS × `200` L2 items means **`28M` item feature reads/sec**—which will melt any centralized KV cluster if queried per request.

#### Trade-Off Matrix (Real-Time Feature Pipeline & Serving)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Hourly Batch Spark -> Redis** | Simple ops, low streaming infra cost. | Blind to in-session skips/purchases; terrible short-video & e-commerce UX. | Slow-moving weekly email digests. |
| **B. Direct App Writes to Redis + Remote Item Multi-Get** | Low latency writes. | No deduplication or windowed aggregation; `28M` item reads/sec saturates Redis NICs & inflates p99. | Small-scale (<5K QPS) systems. |
| **C. Kafka + Flink Stateful Stream -> Dual-Tier Store (Redis User + Local Host Item Cache)** | `< 2–5s` end-to-end freshness; exact sliding-window & decay math; eliminates `28M/s` network fan-out. | Operational overhead of Flink RocksDB checkpoints + local cache memory management. | **Chosen Approach** (Meta/TikTok/Amazon scale). |

#### Concrete Mechanics
1. **Sub-5-Second Streaming State (`Kafka -> Flink -> Redis`):**
   - Events partition in Kafka by `user_id` (for user sequences) and branch into a second topic partitioned by `item_id` (for real-time item velocity/CTR).
   - **User-Side Flink Job:** Maintains a RocksDB ring buffer of the last 50 interactions per user. On 3 rapid skips (`dwell_ms < 1,500ms`) in the same category/cluster, Flink increments `neg_topic_decay[cat]` with an exponential half-life (e.g., 30 minutes) and sets the item's bits in the user's **Scalable Bloom Filter** (`seen_bloom_b64`), flushing an atomic delta to Redis in `< 2s`.
   - **Item-Side Flink Job:** Aggregates 5-minute and 1-hour sliding windows (`impr`, `clicks`, `completions`, `velocity_ratio`) using salted pre-aggregation for viral hot items to prevent hot-partition skew, pushing updates to the Item Feature Store.
2. **Eliminating the `28M/s` Item Feature Storm:**
   - **User Features (`140K` QPS):** Single Redis `HGETALL u:{user_id}` per request (`< 3ms`).
   - **Item Features (`28M` lookups/sec):** Ranker pods maintain a **local in-memory LFU/RocksDB cache** holding the top `10M` hot items (`~20 GB` RAM per host, >95% hit rate), continuously refreshed via a lightweight Kafka delta stream. Only the <5% cold-tail misses trigger a batched `MGET` to Aerospike/Redis.
   - **Cross Features (`user × item`):** Never pre-stored (`500M × 100M` is intractable). Computed on the fly inside the C++/GPU ranker (e.g., `user_cat_affinity[item.cat]`, `item.price / user.avg_price`, target-attention over `user.session_seq` against `item_emb`).

```text
[Client: 3 Skips] -> [Kafka (by user_id)] -> [Flink RocksDB State]
                                                |
                 +------------------------------+--------------------+
                 v (< 2s)                                            v
   [Redis: User Feature Store]                         [Kafka: item_stats]
   (seq[50], neg_decay, Bloom)                                       |
                 | (140K QPS)                                        v
                 +-----------> [L2 Ranker Pod] <-- [Local 20GB Item Cache]
                               (0 remote item RPCs for 95% hot items!)
```

---

### Deep Dive 3: Cold-Start (New Users & New Items) & Exploration vs. Exploitation

#### The Bottleneck & Failure Scenario
Collaborative filtering and ID-based Two-Tower embeddings suffer from a classic **chicken-and-egg deadlock**:
- **New User Cold-Start:** A first-time visitor has zero interaction history, so `user_emb` is undefined.
- **New Item / Creator Cold-Start:** A brand-new product or video has `0` clicks and an untrained random ID embedding. Because L2 predicts a low score due to zero historical CTR, it never gets shown—so it never collects clicks and dies in obscurity.

#### Trade-Off Matrix (Exploration / Exploitation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Greedy Exploitation** | Maximizes immediate short-term CTR. | Starves new items/creators; severe popularity bias; degrades catalog freshness over weeks. | Never in dynamic marketplaces/UGC. |
| **B. Epsilon-Greedy (`ε = 5%` Random)** | Trivial to implement. | Wastes impressions showing completely irrelevant junk to users; slow convergence. | Simple baselines only. |
| **C. LinUCB (Upper Confidence Bound)** | Deterministic optimism under uncertainty; strong theoretical regret bounds. | Expensive matrix inversion (`O(d^2)`) per update; struggles in batched delayed-feedback serving. | Small action spaces (<1K arms). |
| **D. Multimodal Content Embeddings + Contextual Thompson Sampling + Dedicated Incubation Pool** | Relevant zero-shot retrieval from minute 1; naturally handles batched delayed updates via posterior sampling; bounds UX risk. | Requires maintaining a multimodal content pipeline + posterior variance estimates. | **Chosen Approach**. |

#### Concrete Mechanics
1. **New User Onboarding (Minutes 0 to 5):**
   - **Zero-Click Request:** Back off to a **Contextual User Vector** built from geo, device, OS, locale, referral UTM/deep-link, and time-of-day (plus optional 3-interest onboarding picker).
   - **Click #1 Pivot:** Because our `< 5s` Session Sequence Retriever operates on live `session_seq`, the moment a brand-new user clicks or watches even *one* item, the next page immediately personalizes via Item-Item Graph + Session Sequence ANN—long before nightly retraining creates a permanent `user_id` embedding.
2. **New Item Incubation & Thompson Sampling:**
   - **Content-to-Space Projection:** Upon upload (`< 15 min`), an ingestion pipeline runs a **Multimodal Encoder** (LLM text encoder on title/description + Vision ViT on thumbnail/video frames) and projects the resulting `content_emb` into the *same* 128-d space as the Two-Tower ID embeddings, inserting it into the **Hot HNSW Delta Shard** immediately.
   - **Incubation Pool & Posterior Sampling:** Reserve **5–10%** of Stage 1/L3 slots (capped at e.g., 1–2 explore cards per 20-item page) for newly uploaded items (`impressions < 500`). Instead of point estimates, L2/Explore tracks a posterior distribution `Beta(α, β)` (or neural dropout/ensemble variance `σ_i`) per cold item and ranks by a **Thompson Sample**: `score_explore = μ_i + sample(N(0, σ_i^2))`. High-uncertainty items get fair early shots; winners rapidly tighten variance and graduate into the main ID index, while low-quality items decay out quickly.

---

### Deep Dive 4: L3 Re-Ranking, Diversity (DPP/MMR), Fairness & Policy Enforcement

#### The Bottleneck & Failure Scenario
L2 is a **pointwise** ranker: it scores every item independently (`f(u, i)`). If a user watched one Marvel trailer, the top 10 highest-scoring candidates are all Marvel clips from the same channel. Showing 10 near-identical items causes instant **feed fatigue**, destroys session depth, violates creator exposure fairness, and ignores hard business constraints (an item that sold out 30 seconds ago, geo-restricted Netflix rights, or a contracted sponsored ad slot).

#### Trade-Off Matrix (Listwise Diversification & Re-Ranking)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Hard Heuristic Rules Only (e.g., max 2/cat)** | Ultra-fast (`< 1ms`), easy to explain to PMs. | Brittle; fails to capture semantic similarity *within* a broad category; suboptimal relevance-diversity trade-off. | Hard compliance rules only (not full diversity). |
| **B. MMR (Maximal Marginal Relevance)** | Simple greedy `O(K * N)` loop; directly balances relevance vs. max pairwise similarity. | Only penalizes similarity to the *closest* already-picked item; ignores global set coverage. | Fast feeds with strict `< 5ms` L3 budget. |
| **C. DPP (Determinantal Point Processes) + Hard Policy Engine** | Mathematically optimal subset diversity over the entire slate via kernel determinant; fast greedy MAP inference (`O(K^2 * N)`, `< 4ms` for `N=50, K=20`). | Sensitive to embedding quality and kernel temperature tuning (`θ`). | **Chosen Approach** (YouTube / Amazon / Netflix feeds). |

#### Concrete Mechanics
The L3 Re-Ranker executes a deterministic **4-step pipeline** on the top `50` L2 items (`< 12ms`):
1. **Hard Eligibility & Seen-Item Filter:** Drop any item failing real-time `in_stock == true`, `geo in eligible_geos`, `policy_status == ACTIVE`, or matching the user's `seen_bloom_b64` / `client_recent_seen_ids`. *(Note: Use a **7-day rolling Bloom filter** with ~1% false positive rate—occasionally hiding 1 unseen item out of 100 is harmless, whereas showing an already-watched item ruins UX!)*
2. **Fast Greedy DPP Diversification:** Build a similarity kernel matrix `L` over the `N=50` candidates where `L_ij = q_i * q_j * (e_i · e_j)` (`q_i` = L2 quality score, `e_i` = normalized item embedding). Iteratively pick the next item maximizing log-determinant gain via incremental Cholesky decomposition (`~3ms` in C++/Rust), automatically spreading topics, price bands, and visual styles across the top 20.
3. **Creator Fairness & Sliding-Window Caps:** Enforce soft/hard guardrails (e.g., max `1` item per creator in any 5-slot window, minimum exposure floor for mid-tail verified creators) to prevent winner-take-all ecosystem collapse.
4. **Ad & Promo Interleaving:** Blend sponsored ads from the Ads Server using **Dynamic Reserve / Blended eCPM** (`Organic_Value(u,i)` vs. `Ad_eCPM(u,a) - UX_Harm_Penalty(u,a)`) subject to ad-load caps (e.g., max 1 ad per 6 organic slots, never slot #1 on cold sessions).

---

### Deep Dive 5: Training-Serving Skew, Position-Bias Debiasing & Experimentation

#### The Bottleneck & Failure Scenario
Every seasoned ML infrastructure engineer has lived this nightmare: a new L2 model improves offline ROC-AUC by **+1.8%**, passes every unit test, launches to 5% live traffic—and **online CTR and revenue drop by -2.5%**. Three structural bugs cause this gap:
1. **Training-Serving Skew:** Offline Spark pipelines join yesterday's *end-of-day* item CTR (`data leakage`!) or normalize features slightly differently in Python than the online C++ ranker.
2. **Position & Selection Bias:** Slot #1 gets 5x more clicks than Slot #10 purely because of screen placement. Naive models memorize *"items previously shown at Slot #1 are great"*, locking in a self-reinforcing loop.
3. **Slow, Underpowered A/B Tests:** Detecting a `+0.3%` conversion lift via traditional 50/50 user-split A/B tests takes 2–3 weeks—crippling model iteration velocity.

#### Trade-Off Matrix (Skew Prevention & Debiasing)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Offline Feature Backfill (Time-Travel Joins)** | Lower online logging bandwidth. | High risk of subtle point-in-time leakage and Python-vs-C++ logic drift. | Prototyping brand-new features not yet logged online. |
| **B. Log-and-Wait (Logged Serving Features) + Shared Transform Graph** | Guarantees **bit-exact parity** between training and serving; eliminates timestamp leakage. | Higher log storage (`~10 TB/day` compressed); new features need a shadow-logging window before training. | **Chosen Approach** (Industry gold standard). |

#### Concrete Mechanics
1. **Zero Training-Serving Skew:**
   - **Log-and-Wait:** At serving time, L2 serializes the *exact* raw/transformed feature tensors for impressed items into `Kafka -> Iceberg` keyed by `impression_token`. Labels join asynchronously once attribution windows close (5 min for skips/clicks, 24h for purchases).
   - **Write-Once Feature Transforms:** Bucketization, log-scaling, and hashing live inside the model graph itself (ONNX / TF Transform / TorchScript) rather than duplicated across Spark Python and serving C++.
2. **Position-Bias Debiasing (Shallow Position Tower / PAL):**
   During training, split the L2 logit into two additive towers:

```text
  [User + Item + Context Features]       [Position + Device + Surface]
                 |                                     |
                 v                                     v
       [Deep MMoE / DCN Tower]              [Shallow Bias Tower]
                 |                                     |
            logit_rel(u,i)                        logit_bias(pos)
                 \                                     /
                  +--------> (+) -> sigmoid -> P(click)
                                                       ^
   * Training: Train BOTH towers jointly on logged clicks.
   * Serving:  DROP / zero-out logit_bias(pos) -> rank purely by logit_rel!
```
   Pair this with a tiny **0.5% randomized propensity slice** (swapping adjacent top slots slightly) to compute unbiased **Inverse Propensity Scoring (IPS)** offline replay metrics.
3. **Two-Stage Online Experimentation (Interleaving -> Layered A/B):**
   - **Stage A — Team-Draft Interleaving (24–48 hours):** For 1% of traffic, take the top lists from Control (`Model A`) and Treatment (`Model B`) and alternately draft items into a *single* user's feed, crediting clicks back to whichever model proposed the item. Because within-user variance cancels out, Interleaving detects ranking winners with **10x–50x less traffic**!
   - **Stage B — Orthogonal Layered A/B Test (7–14 days):** Winners advance to full user-split A/B tests using independent hash namespaces (`hash(user_id + "retrieval_layer")`, `hash(user_id + "l2_layer")`, `hash(user_id + "l3_layer")`) so teams can run dozens of concurrent experiments without cross-contamination while measuring long-term guardrails (retention, revenue, unsubscribe rate, p99 latency).

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Graceful Degradation Ladder (Never Serve a Blank Feed)
When latency spikes or downstream clusters fail, the **Rec Orchestrator** drops cleanly down a 4-tier degradation ladder using strict per-stage circuit breakers:

```text
Tier 0 (Normal)     : Stage 1 (4 Sources) -> L1 -> L2 GPU -> L3 DPP/Policy
Tier 1 (L2 Timeout) : Stage 1 (4 Sources) -> L1 Pre-Ranker -> L3 Policy
Tier 2 (Redis/ANN)  : Per-User Async Pre-Computed Top-100 Cache -> L3 Policy
Tier 3 (Catastrophic): Geo-Localized Popular / Trending Edge Cache (CDN)
```

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **L2 GPU Cluster Overload / OOM** | Tail latency shoots to `> 500ms`; cascade timeouts across API Gateway. | Enforce `35ms` gRPC deadline + **dynamic batching with queue-depth load shedding** on Triton; shed requests automatically fall back to **Tier 1** (L1 scores + L3 policy). |
| **Online Feature Store (Redis) Partial Outage** | User profile/sequence lookup hangs; blank pages. | `10ms` strict client timeout + hedged read to replica; on miss, impute **contextual default user vector** (geo/device) and rely on `client_recent_seen_ids` for dedup. |
| **Corrupted Daily ANN Index / Bad L2 Model Deploy** | Recall collapses or irrelevant garbage floods 150M users. | **Automated Canary Gates** validate offline Recall@K, calibration ECE, and shadow-traffic score distributions before **Blue-Green atomic swap**; auto-rollback if online CTR drops >3% or null-feature rate spikes. |
| **Kafka / Flink Feedback Lag (`> 30s`)** | Users see items they just clicked/skipped on Page 2. | Client sends `client_recent_seen_ids` (last 20 items) synchronously in every request so L3 suppresses immediate duplicates even during a full Flink outage. |
| **Out-of-Stock / Legal Takedown Propagation Delay** | Users click unavailable items or banned content (PR/legal risk). | Dedicated high-priority `catalog.eligibility` compacted Kafka topic directly updates L3 in-memory bitmaps in `< 1s`, bypassing batch index rebuilds entirely. |

### Resiliency Patterns & Day-2 Observability
- **Tail-Latency Cutting (Hedged Requests & Partial Fan-Out):** For Stage 1 retrieval across 4 sources and sharded ANN nodes, if one shard exceeds `12ms` (p95), issue a hedged retry to a replica—and if a non-critical source (e.g., Item-Item Graph) misses the `18ms` deadline, proceed cleanly with the remaining 3 sources rather than stalling the entire request.
- **Bulkheads by Surface:** Isolate Triton GPU pools and Orchestrator worker queues between high-revenue surfaces (Checkout/Cart, Home Feed) and lower-priority surfaces (Email batch recs, Footer carousels).
- **Golden ML & Infra SLIs:**
  - *Infra:* End-to-end & per-stage p50/p99 latency, Degradation Tier rate (`Tier 0 > 99.5%`), GPU utilization, Flink consumer lag (`< 5s`).
  - *ML Health:* **Calibration Error (ECE)** (`Predicted CTR / Actual CTR` must stay `0.95–1.05`—critical for ad/organic value blending!), Feature Null/Staleness rate, Input Distribution Drift (**PSI / KL-Divergence**), Catalog Coverage (% of catalog receiving impressions), and Creator Gini Coefficient.
- **Privacy & Compliance:** Honor GDPR/CCPA "Right to be Forgotten" by tombstoning `user_id` in the Online Feature Store within minutes, filtering deleted IDs in Flink, and running scheduled Iceberg compaction purges across offline training snapshots.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A breaking viral video or flash-sale item jumps from 0 to 10M views in 5 minutes—well before nightly model retraining. How does your system catch and surface it?**
> Two mechanisms handle flash virality in `< 1 minute`: first, our **Item-Side Flink Job** tracks 5-minute velocity (`clicks / min` and `acceleration`) and pushes spikes directly into the **Trending/Velocity Candidate Pool** (Stage 1) and local item-feature caches (L1/L2). Second, our **Hot HNSW Delta Shard** indexes new items via multimodal content embeddings within minutes, while L2 consumes real-time `stats_1h` (rolling CTR/completion) so the viral item scores high immediately without waiting for ID-embedding retraining.

**Q2: Why not replace this entire 4-stage pipeline with a single Generative Recommender / Large Language Model?**
> Two hard physics constraints: **latency/cost** and **ID precision**. Running a multi-billion-parameter autoregressive LLM per request at `140K` peak QPS within `< 100ms` p99 would cost orders of magnitude more GPU compute than a quantized ScaNN + DLRM/MMoE funnel, and LLMs lack fine-grained collaborative ID memorization across 100M rapidly shifting SKUs. In practice, leading teams use LLMs **offline** to enrich multimodal item/user semantic embeddings (huge win for cold-start!) or **Semantic IDs (RQ-VAE / Tiger)** inside Stage 1/L3, while keeping the ultra-fast discriminative funnel for serving.

**Q3: Offline ROC-AUC jumped +1.5%, yet online revenue dropped -2% in A/B testing. How do you debug this?**
> Check four culprits in order: (1) **Training-Serving Skew** (compare logged online feature distributions vs. offline training histograms via PSI, and verify zero future-label leakage); (2) **Objective Misalignment** (did AUC improve on `P(click)` clickbait while hurting `P(buy)` or `P(watch_complete)`? Check per-head calibration ECE); (3) **Position/Selection Bias** (the model overfit to top-slot items because the Position Tower wasn't properly zeroed at serving); and (4) **Diversity/Cannibalization** (L2 scores became hyper-confident on one niche, causing L3 to lose variety or starve high-margin items).

**Q4: How do you train on delayed conversions (e.g., an Amazon user clicks a TV today and buys it 6 days later) without waiting 6 days to update your model?**
> Use **Delayed Feedback Modeling (DFM / Importance-Weighted Streaming Labels)**. For fast real-time continuous training (hourly updates), initially label unpurchased clicks as provisional negatives, then emit a **positive correction sample** once the purchase arrives 6 days later—re-weighting the loss using a learned conversion-delay survival curve `P(delay <= elapsed_time)` (or fake-negative weighted loss) so the model stays fresh without systematically under-predicting `P(buy)`.

**Q5: How do you stop bot farms or clickbait spammers from gaming your `< 5s` real-time engagement signals?**
> Defense in depth across three layers: (1) **Edge Fraud Filtering** strips known botnets, headless traffic, and abnormal velocity IPs/accounts *before* events enter the item-velocity Flink aggregator; (2) **Quality-Weighted Signals** ensure raw clicks alone never boost an item—L2 heavily weights post-click depth (`watch_complete`, `verified_purchase`, `add_to_cart`) and heavily penalizes `bounce_back` (`dwell_ms < 2s`) and `not_interested`; and (3) **Trust & Safety Policy Hooks** can demote or shadow-ban flagged creators in `< 1s` via `catalog.eligibility`.

**Q6: How do you serve global users (US, EU, APAC) within `< 100ms` while complying with EU GDPR data residency?**
> Deploy **regional active-active serving cells** (US-East, US-West, EU-Central, APAC) so user requests, Online Feature Stores, ANN shards, and L2 GPU clusters all execute locally within `< 100ms` (zero cross-ocean serving RPCs). Keep EU user PII and raw interaction logs strictly inside EU storage/Kafka clusters; train global item embeddings via **regional model training + federated/aggregated non-PII item embedding sync** (or region-isolated EU models where legally required).

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **4-Stage Industry Funnel** | `100M` -> **Stage 1 Retrieval** (`2,000`, `< 18ms`) -> **Stage 2 L1 Pre-Ranker** (`200`, `< 12ms`) -> **Stage 3 L2 Multi-Task GPU** (`50`, `< 35ms`) -> **Stage 4 L3 Policy/DPP** (`20`, `< 12ms`) = **`< 100ms` p99**. |
| **Multi-Source Retrieval** | Parallel fan-out: **Two-Tower Neural ANN** (ScaNN/IVF-PQ + Hot HNSW Delta) + **Item-Item Graph** + **Real-Time Session Sequence** + **Trending/Explore**. |
| **L2 Multi-Task Ranker** | **DLRM / DCN-v2 + MMoE** on Triton GPUs predicting `P(click)`, `P(complete)`, `P(buy)`, `P(not_interested)` combined via tunable **Business Value Formula**. |
| **Real-Time Loop (`< 5s`)** | `Events -> Kafka -> Flink (RocksDB)` updates user 50-item sequence, negative-topic decay, seen Bloom filter, and 1h item stats in Redis + local 20GB host item caches. |
| **Cold-Start & Exploration** | New users: context vector + Click #1 session pivot. New items: multimodal content embeddings + 5–10% incubation quota via **Thompson Sampling**. |
| **L3 Re-Ranking & Policy** | Hard `< 1s` eligibility (inventory/geo/policy), 7d Bloom + client recent dedup, **Greedy DPP/MMR diversity**, creator fairness caps, blended-eCPM ad interleaving. |
| **Skew, Bias & Evals** | **Log-and-Wait** serving features (`impression_token`) + in-graph transforms; **Shallow Position Tower** zeroed at serving; **Team-Draft Interleaving** -> Orthogonal Layered A/B. |
| **Graceful Degradation** | 4-tier ladder: Full 4-Stage -> Skip L2 (L1+L3) -> Pre-Computed User Top-100 Cache -> Geo-Trending Edge Cache (never an empty feed). |
