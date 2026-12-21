# Design a Large-Scale E-Commerce Product Catalog, Search & Ranking System

> **Target Context:** E-Commerce Search & Discovery (Walmart, Amazon, Google, Apple)

---

## 1. Problem Overview & Core Architectural Tension

A Large-Scale E-Commerce Product Catalog, Search & Ranking System ingests hundreds of millions of first-party (1P) and third-party (3P) marketplace products, deduplicates messy seller listings into a clean canonical catalog, and serves sub-200ms search, dynamic faceted filtering, and revenue-optimizing ranked results to tens of millions of shoppers. Unlike generic web search, e-commerce discovery is **transactional and inventory-bound**: ranking an out-of-stock item at position #1 or showing a stale `$19.99` price that jumps to `$49.99` at checkout immediately destroys conversion and shopper trust.

Three core architectural tensions make this system notoriously hard at scale:

1. **Slow Catalog Stability vs. High-Velocity Price & Stock Volatility:** Product titles, specs, and taxonomy rarely change, yet prices, flash-sale promo badges, and store-level inventory mutate **hundreds of thousands of times per second**. Pushing volatile updates straight into an inverted search index triggers catastrophic Lucene segment merge storms and kills read p99 latency.
2. **Recall-Precision Depth vs. Strict Latency Budget:** Searching **500M+ SKUs** requires combining exact lexical matching (for part numbers like `"B09XS7JWHH"`), semantic vector understanding (for `"quiet blender for frozen fruit"`), live dynamic facet counts, and deep ML multi-objective ranking—all inside a **< 150ms p99** scatter-gather budget.
3. **Marketplace Offer Explosion vs. Clean Discovery:** Five million 3P sellers upload overlapping listings for the exact same physical item with noisy titles and conflicting prices. Exposing raw seller offers floods search pages with duplicates; collapsing 2B+ offers dynamically at query time blows CPU budgets.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Canonical Catalog & 3P Marketplace Ingestion:** Ingest 1P items and 3P seller feeds, enforce category-specific attribute schemas, deduplicate identical items into a canonical SKU (ASIN/WPID), group variants (size/color), and compute the winning **"Buy Box"** offer.
2. **Hybrid Search & Query Understanding:** Support typo-tolerant keyword search, synonym/entity extraction (`"red nike size 10 under $120"`), semantic retrieval for long-tail queries, and autocomplete/did-you-mean suggestions.
3. **Multi-Stage ML Ranking & Commercial Blending:** Rank candidates optimizing click-through rate (CTR), conversion (CVR), margin/GMV, delivery speed, and personalization while enforcing brand/seller diversity and blending sponsored product ads.
4. **Dynamic Faceted Filtering & Omnichannel Availability:** Render category-relevant filter counts (Brand, Price, Rating, RAM, Pickup Today at Store #4102) with disjunctive multi-select semantics without degrading search latency.
5. **Near-Real-Time Volatile Updates & Instant Takedowns:** Reflect price, promo badge, and store-level inventory changes in search within seconds, and suppress legally recalled/prohibited products globally within seconds.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **500M+ canonical SKUs**, **2B+ active offers** (1P + 5M 3P sellers + 5,000 physical stores), **500K+ peak search QPS**. |
| **Latency** | Search & Facets API: `< 60ms` p50, **`< 150ms` p99**; Product Detail (PDP) Catalog Read: `< 30ms` p99. |
| **Availability** | **99.99%** for Search & PDP reads (degrade gracefully to lexical/cached results rather than returning 5xx); **99.95%** for Seller Ingestion APIs. |
| **Consistency & Freshness** | **Strong consistency** on Catalog SoT writes; **bounded eventual consistency** on Search: `< 5s` for price/stock/Buy Box, `< 10s` for safety takedowns, `< 5 min` for new SKU text/embeddings. |
| **Relevance Quality** | Continuous offline/online gating on **NDCG@10**, **Zero-Result Rate (< 1.5%)**, and **Stale-OOS Click Rate (< 0.5%)**. |
| **Abuse & Security** | Multi-tenant seller isolation, bot/scraper rate limiting, price-anomaly guardrails, and automated anti-spam/keyword-stuffing detection. |

### Out of Scope
- Shopping cart, checkout payment processing, and exact ACID inventory reservation locks (handled by Inventory/Order Management; Search consumes inventory availability snapshots).
- Sponsored ad billing ledger, advertiser campaign budgeting UI, and click-fraud settlement (Search calls an Ad Auction Service for scored sponsored slots).
- Physical warehouse robotics, fulfillment routing, and supplier ERP replenishment.

---

## 3. Back-of-the-Envelope Estimations

Assume an **Amazon / Walmart** omnichannel marketplace: **500M canonical SKUs**, **2B active 1P/3P offers**, **5,000 physical retail stores**, and **300M monthly active shoppers**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Search Read QPS** | 150K avg; 3.5x Black Friday / Prime Day peak | **150K avg / 525K peak QPS** |
| **PDP Catalog Read QPS** | ~3x search click-through + direct SEO/links | **450K avg / 1.5M peak QPS** |
| **Catalog Attribute Writes** | New listings, spec edits, images (slow-changing) | **15K avg / 50K peak WPS** |
| **Volatile Updates (Price/Stock)** | Repricer bots, flash promos, POS store checkouts | **150K avg / 500K peak WPS** |
| **Canonical Catalog Storage** | 500M SKUs × 4 KB JSON specs/media pointers | **~2 TB** (SoT DB) |
| **3P Seller Offers Storage** | 2B offers × 500 B | **~1 TB** (KV/Wide-Column) |
| **Lexical Index + DocValues** | 500M docs × 3 KB × 3 replicas | **~4.5 TB** across search shards |
| **Dense Vector Index (ANN)** | 500M × 256-dim PQ8/SQ8 (~300 B/vec + HNSW graph) | **~200 GB** hot tier / **~1 TB** full NVMe |
| **Volatile Sidecar Cache RAM** | 500M Buy Box prices (128 B) + 10M store bitmaps (625 B) | **~70 GB RAM** (fits easily in Redis/RAM!) |
| **Peak Search Egress Bandwidth** | 525K QPS × 40 KB compressed JSON payload | **~21 GB/s (~168 Gbps)** |

### Architectural Implications
- **Two-Speed Data Path Is Non-Negotiable:** Re-indexing **500K price/stock mutations/sec** into a 4.5 TB inverted index will saturate disk I/O with segment merges and blow p99 latency. Because the entire Buy Box price + store-availability working set fits in **~70 GB RAM**, we keep volatile fields completely outside the core inverted index via a low-latency sidecar store and in-memory bitmaps.
- **Tiered Sharding Beats Brute-Force Fan-Out:** Storing 500M docs at ~3M docs/shard requires **~160 shards** (plus ~10–15 replicas per shard to serve 525K peak QPS). Fanning every query out to 160 shards creates brutal tail-latency amplification (`1 - 0.99^160 = 80%` chance one shard is slow). Separating a **Hot/Head Tier (top 20M SKUs = 80% GMV)** from the **480M Long-Tail Tier** slashes compute and tail latency.
- **Vector Compression & Hybrid Placement:** Raw FP32 768-dim vectors for 500M SKUs would require **1.5 TB of pure RAM per replica** (unaffordable across 15 replicas). Dimension reduction (256-dim Matryoshka embeddings) + **Product Quantization (PQ8/SQ8)** + **DiskANN on NVMe** cuts memory by ~10x while keeping `< 15ms` ANN recall.

---

## 4. Core Entities & Data Model

Retail catalogs fail when engineers treat a seller's raw CSV row as the searchable product. Production marketplaces separate three strict entity layers:

1. **Product Group (Parent / Variation Family):** Logical umbrella grouping siblings that share reviews and core identity (e.g., *"Nike Pegasus 41"* spanning 12 sizes × 6 colors).
2. **Canonical Item / SKU (ASIN / WPID):** One unique physical sellable unit (*"Nike Pegasus 41, Men's 10, Black"*). **This is the unit indexed in Search.**
3. **Seller Offer (1P / 3P / Store):** One merchant's commercial terms (price, stock, fulfillment speed, condition) for a Canonical Item. Multiple offers collapse into one **Buy Box Snapshot**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Canonical Catalog & Taxonomy SoT** | **Sharded PostgreSQL** (sharded by `canonical_id`, JSONB specs) | Strong consistency, transactional outbox for CDC, category schema validation, strict parent-child referential integrity. |
| **3P Offers & Ingestion Store** | **ScyllaDB / DynamoDB** (partition key `canonical_id`, sort key `seller_id`) | Linear write throughput (500K+ WPS), fast partition read of all offers for one SKU during Buy Box recomputation. |
| **Volatile Price, Promo & Store Stock Sidecar** | **Aerospike / Redis Cluster + Local In-Memory Bitmaps** | `< 2ms` batch multi-get for 500 hydrated candidates; zero Lucene segment churn. |
| **Lexical & Faceted Search Index** | **Vespa / Sharded OpenSearch (Lucene)** | BM25 inverted index, Roaring Bitmap filter caching, columnar DocValues for fast sorting & facet aggregation. |
| **Dense Semantic Vector Index** | **Vespa HNSW / DiskANN on NVMe** | Sub-15ms approximate nearest neighbor (ANN) recall over quantized product embeddings alongside metadata pre-filtering. |
| **Online LTR Feature Store** | **Redis / DynamoDB (Feast)** | Low-latency lookup of precomputed 7d/30d SKU CTR, CVR, return rate, seller quality, and user affinity vectors. |

### Concrete Schema Outline

```sql
-- 1. Canonical Item (PostgreSQL, Sharded by canonical_id)
CREATE TABLE canonical_items (
  canonical_id      UUID         PRIMARY KEY, -- e.g., ASIN / WPID
  parent_group_id   UUID         NOT NULL,    -- Variation family (collapse siblings)
  gtin_upc          VARCHAR(14),              -- Deterministic dedup key
  taxonomy_path     LTREE        NOT NULL,    -- e.g., 'electronics.audio.headphones'
  brand_id          INT          NOT NULL,
  title             TEXT         NOT NULL,
  attributes_json   JSONB        NOT NULL,    -- Validated against taxonomy schema
  variation_axes    JSONB,                    -- {"color": "Black", "size": "10"}
  status            VARCHAR(16)  NOT NULL,    -- ACTIVE|SUPPRESSED|RECALLED|DRAFT
  content_version   BIGINT       NOT NULL DEFAULT 1,
  updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_canonical_gtin ON canonical_items (gtin_upc)
  WHERE gtin_upc IS NOT NULL;

-- 2. Seller Offers (ScyllaDB / Wide-Column, PK = canonical_id, CK = offer_id)
-- Partitioned by canonical_id so Buy Box engine reads all offers in 1 IO!
-- Columns:
--   canonical_id       UUID (Partition Key)
--   offer_id           UUID (Clustering Key)
--   seller_id          UUID
--   fulfillment_type   TEXT  -- 1P_FC | 3P_FBA | 3P_FBM | STORE_PICKUP
--   price_minor        BIGINT -- Integer cents (never FLOAT!)
--   shipping_minor     BIGINT
--   promo_badge_id     TEXT   -- "FLASH_DEAL" | "ROLLBACK" | NULL
--   available_qty      INT
--   delivery_days_est  SMALLINT
--   seller_score       FLOAT  -- Precomputed defect/SLA rating (0..1)
--   seq_no             BIGINT -- Monotonic seller feed sequence for ordering
```

### Search Document vs. Volatile Sidecar Partitioning
```text
+----------------------------------+  +------------------------------------+
| SEARCH INDEX DOC (Slow-Changing) |  | VOLATILE SIDECAR (Fast-Changing)   |
| Updated: minutes (CDC / Batch)   |  | Updated: < 2s (Kafka Stream)       |
+----------------------------------+  +------------------------------------+
| Inverted Index (BM25):           |  | Sidecar KV (Key: canonical_id):    |
|  - title, brand, bullet_tokens   |  |  - buy_box_price_minor ($249.00)   |
|  - synonyms, normalized_gtin     |  |  - strike_through_price ($299.00)  |
|                                  |  |  - winning_offer_id, seller_name   |
| Columnar DocValues (Facets/Sort):|  |  - promo_badges ["DEAL","PRIME"]   |
|  - taxonomy_ids[], brand_id      |  |  - in_stock_online (bool)          |
|  - rating_avg, review_count      |  |  - delivery_promise_ts             |
|  - price_bucket_coarse (updated  |  |                                    |
|    only on >10% price shift!)    |  | In-Memory Store Bitmaps (5K bits): |
|  - static_quality_score          |  |  - store_pickup_bitmap[canonical]  |
|                                  |  |  - same_day_bitmap[canonical]      |
| Dense Vector (HNSW / DiskANN):   |  |  - suppressed_sku_set (Recall!)    |
|  - title_image_emb_256d (PQ8)    |  +------------------------------------+
+----------------------------------+
```

---

## 5. API & System Interface Contract

All mutating endpoints accept `Idempotency-Key` and tenant/seller RBAC tokens. Search APIs accept shopper context (`zip_code`, `store_id`, `session_id`) for omnichannel availability and personalization.

### 1. Search & Faceted Discovery API
```http
POST /v1/search
X-Request-Id: req_992a8f
```
**Request:**
```json
{
  "query": "noise cancelling headphones sony under 300",
  "filters": {
    "brand_id": [104, 209],
    "fulfillment": ["PICKUP_TODAY", "TWO_DAY"],
    "price_minor": { "min": 5000, "max": 30000 },
    "min_rating": 4.0
  },
  "sort": "RELEVANCE",
  "location": { "zip_code": "94107", "preferred_store_id": 4102 },
  "page_size": 48,
  "cursor": "eyJzY29yZSI6MC44OTIsImlkIjoiYXNpbjEyMyJ9",
  "user_ctx": { "user_id": "u_8812", "session_id": "sess_7f1" }
}
```
**Response (`200 OK`, `< 150ms` p99):**
```json
{
  "query_meta": {
    "corrected_query": "noise canceling headphones sony under 300",
    "inferred_category": "electronics.audio.headphones",
    "total_hits_estimate": 1420,
    "is_approximate_count": false
  },
  "items": [
    {
      "canonical_id": "wpid_88912",
      "parent_group_id": "grp_4410",
      "title": "Sony WH-1000XM5 Wireless Noise Canceling Headphones",
      "buy_box": {
        "offer_id": "off_912", "price_minor": 27800,
        "promo_badge": "LIMITED_TIME_DEAL", "in_stock": true,
        "pickup_today_store_4102": true
      },
      "is_sponsored": false,
      "swatch_variants": [{"color": "Black", "id": "wpid_88912"}]
    }
  ],
  "facets": [
    {
      "field": "brand_id", "multi_select": true,
      "buckets": [{"val": 104, "label": "Sony", "count": 48, "selected": true},
                  {"val": 209, "label": "Bose", "count": 31, "selected": true},
                  {"val": 315, "label": "Apple", "count": 19, "selected": false}]
    }
  ],
  "next_cursor": "eyJzY29yZSI6MC43NDMsImlkIjoiYXNpbjQ1NiJ9"
}
```
*(Cursor pagination via `search_after` avoids catastrophic deep-pagination sorting like `OFFSET 10000`.)*

### 2. High-Throughput 3P Offer Price/Stock Batch Upsert
```http
POST /v1/offers:batchUpsert
Idempotency-Key: seller_551_batch_20261221_0911
```
**Request:**
```json
{
  "seller_id": "sell_551",
  "updates": [
    {
      "offer_id": "off_912", "canonical_id": "wpid_88912",
      "price_minor": 27400, "available_qty": 42, "seq_no": 18442
    }
  ]
}
```
*Returns `202 Accepted` immediately after Kafka durable ACK. `seq_no` enforces monotonic ordering so delayed network retries never overwrite a newer price with an older one.*

### 3. Emergency Compliance / Safety Takedown
```http
POST /internal/v1/catalog/takedown
Idempotency-Key: recall_fda_2026_881
```
**Request:**
```json
{
  "canonical_ids": ["wpid_33901", "wpid_33902"],
  "reason": "FDA_SAFETY_RECALL",
  "effective_immediately": true
}
```
*Broadcasts directly to the distributed Suppression Set in RAM across all search coordinators (`< 10s` global convergence) while asynchronously triggering DB + Index deletion.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into two asymmetric write speeds (**Slow Catalog Pipeline** vs. **Fast Volatile Price/Stock Stream**) feeding a **Multi-Stage Search & Ranking Serving Plane**.

```text
   [1P/3P Catalog Feeds]                   [POS / Seller Price & Stock]
             |                                           |
             v                                           v
  +----------+-----------+                    +----------+-----------+
  | Schema Validator &   |                    | Offer Ingest API     |
  | Entity Resolution /  |                    | (Monotonic seq_no)   |
  | Deduplication Engine |                    +----------+-----------+
  +----------+-----------+                               |
             |                                           v
             v                                +----------+-----------+
  +----------+-----------+                    | Kafka: offer.updates |
  | Canonical Catalog DB |                    +----------+-----------+
  | (Sharded PostgreSQL) |                               |
  +----------+-----------+                               v
             | (CDC / Outbox)                 +----------+-----------+
             v                                | ScyllaDB Offers +    |
  +----------+-----------+                    | Buy Box Engine       |
  | Embedding & Feature  |                    +----+------------+----+
  | Pipeline (GPU Batch) |                         |            |
  +----------+-----------+             (Slow >10%  |            | (Fast <2s)
             |                         price drift)|            |
             v                                     v            v
  +----------+-------------------------------------+---+  +-----+----------+
  | Search Index Cluster (Tiered Shards: Hot + Tail)   |  | Volatile Store |
  | [BM25 Inverted Index] + [HNSW/DiskANN] + [DocVals] |  | (Redis/Aero +  |
  +--------------------------+-------------------------+  |  Store Bitmaps)|
                             ^                            +--------+-------+
                             | Scatter-Gather                      ^
                             | (Top 500 + Facets)                  | Hydrate
  [Shopper] -> [CDN/Edge] -> [Search Orchestrator] ----------------+
                               |    |    |
          +--------------------+    |    +----------------------+
          v                         v                           v
  +-------+--------+       +--------+--------+        +---------+--------+
  | Query Underst. |       | L2 LTR Ranker   |        | L3 Diversity &   |
  | (Spell/NER/Emb)|       | (GBDT/Deep +    |        | Sponsored Ads    |
  +----------------+       |  Feature Store) |        | Blender + Recall |
                           +-----------------+        +------------------+
```

### Write Path Walkthrough (Two-Speed Ingestion)
1. **Slow Catalog Path (New/Edited SKUs):** A 1P buyer or 3P seller uploads a product payload. The **Schema Validator** enforces taxonomy rules (e.g., Laptops require `ram_gb`, `screen_inches`). The **Entity Resolution Engine** matches it against existing SKUs using GTIN/UPC + multimodal embeddings to either attach it as an offer on an existing `canonical_id` or mint a new `canonical_id` in Sharded PostgreSQL.
2. **Async Indexing & Embeddings:** PostgreSQL CDC streams committed changes to Kafka. The **Embedding Pipeline** generates quantized 256-dim semantic vectors from title + attributes + hero image, and the **Index Builder** updates the Lucene/Vespa search shards (`< 5 min` SLA).
3. **Fast Volatile Path (Price, Stock & Promos):** Repricers and store POS terminals push up to 500K updates/sec into `offer.updates`. The **Buy Box Engine** persists the latest offer in ScyllaDB (guarding against stale `seq_no`), recomputes the winning offer for that `canonical_id`, and writes the winning price/promo/stock directly into the **Volatile Sidecar** and broadcasts store-availability bitmap deltas to search nodes (`< 2s` SLA)—never touching the Lucene inverted index unless the price shifts by >10% (updating coarse range filters).

### Read Path Walkthrough (150ms End-to-End Search Budget)
1. **Query Understanding (`~15ms`):** The **Search Orchestrator** invokes Query Understanding for spell correction, synonym expansion, intent/category prediction, NER constraint extraction (`"under 300"` -> `price <= 30000`), and query embedding generation.
2. **Hybrid Scatter-Gather & L1 Scoring (`~45ms`):** The Orchestrator fans out to Search Shards (Hot Tier first, Tail Tier conditionally). Each shard evaluates cached Roaring Bitmap filters + store-availability bitmaps, runs **BM25 + ANN vector recall** in parallel, scores ~2,000 candidates with a fast **L1 Linear/Shallow GBDT**, computes shard-local facet counts, and returns its top ~50–100 `canonical_id`s.
3. **Merge, Deduplicate & Volatile Hydration (`~15ms`):** The Orchestrator merges ~500 candidates, removes any IDs in the in-memory **Recall Suppression Set**, collapses variation siblings (`parent_group_id`) if configured, and executes one batched multi-get to the **Volatile Sidecar** to hydrate exact live prices, promo badges, and stock flags (re-checking strict `price <= 30000` to eliminate stale-bucket edge cases!).
4. **L2 Learning-to-Rank (`~40ms`):** The top 200 hydrated candidates fetch real-time engagement/margin features from the **Online Feature Store** and pass through the **L2 Deep/GBDT LTR Ranker** predicting `P(CTR)`, `P(CVR)`, and expected GMV.
5. **L3 Diversity, Sponsored Ads & Response (`~15ms`):** The **L3 Blender** runs parallel ad auction results (already fetched during Step 2), injects sponsored slots at policy positions (#1, #5, #12), enforces brand/seller diversity caps, and returns page 1 (`~130ms` total, leaving 20ms network headroom).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on a whiteboard, yet five subtle scaling traps shatter naive e-commerce search systems in production. Let's engineer through each wall.

---

### Deep Dive 1: Separating Slow Catalog Attributes from High-Velocity Volatile Fields

#### The Bottleneck & Failure Scenario
Lucene (powering Elasticsearch/OpenSearch) stores inverted indexes in **immutable segments**. Updating a single field (`price = $19.99 -> $18.99` or `store_4102_stock = 0`) marks the old document deleted in a tombstone bitmap and re-indexes the *entire* 4 KB document (re-tokenizing title, descriptions, synonyms, and updating HNSW graphs). At **500K price/stock writes/sec** during Black Friday repricer storms, background segment merges saturate NVMe I/O, evict the OS page cache holding hot inverted lists, and spike search p99 latency from 80ms to >2,000ms.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Full Document Re-Index on Every Price/Stock Change** | Simplest query engine (everything inside Lucene). | Catastrophic write amplification & merge storms at >20K WPS; kills p99 latency. | Small catalogs (<1M SKUs, low write velocity). |
| **B. In-Place Numeric DocValues Updates Only** | Avoids re-tokenizing text; native Lucene range filtering. | Still requires shard refresh/flush cycles; cannot represent 5,000-store stock matrix efficiently per doc; struggles at 500K WPS across 15 replicas. | Moderate volatility (10K–50K WPS, single national warehouse). |
| **C. Pure Sidecar KV Lookup Only (No Price in Index)** | Zero index write load; sub-second freshness. | Cannot execute range filter (`price <= $50`) or `SORT BY price ASC` before retrieving 500K docs! | Display-only badges/promos, not filterable attributes. |
| **D. Hybrid: Sidecar KV + In-Memory Store Bitmaps + Coarse Price DocValues (Oversampled Post-Filter)** | Zero text re-indexing; `< 2s` freshness for 500K WPS; exact price/store filtering with `< 5ms` overhead. | Requires two-step filter (coarse index filter + exact sidecar verification) and slight oversampling near filter boundaries. | **Chosen Approach** (Amazon / Walmart omnichannel scale). |

#### Concrete Mechanics
1. **Display-Only Volatile Fields Live 100% in Sidecar:** Promo badges (`"Deal of the Day"`), strike-through MSRP, exact inventory count (`"Only 3 left"`), and winning seller name never enter Lucene. The Search Coordinator hydrates them in one batched `< 3ms` multi-get after L1 merge.
2. **Coarse-Bucket + Exact Post-Filter for Price:** Store a **coarse price field** (`price_docval`) inside the search shard's in-memory Numeric DocValues (Vespa supports lock-free in-memory attribute updates without segment merges; in Lucene, only emit an in-place DocValue update when `|new_price - indexed_price| / indexed_price > 10%` or crosses standard facet boundaries like `$25, $50, $100`). When a shopper filters `price <= $100`, the shard widens the coarse filter by a safety margin (`price_docval <= $115`), oversamples slightly, and the Coordinator enforces the **exact `<= $100` check** against the live Sidecar price before L2 ranking.
3. **In-Memory Store Availability Bitmaps (Omnichannel):** For Walmart's 5,000 physical stores, indexing `available_stores: [101, 102, ...]` as 5,000 inverted tokens per SKU creates massive posting lists that mutate constantly as shoppers check out in stores. Instead, each search shard holds an **in-memory bitset matrix** (`store_id -> RoaringBitmap of local docIDs in stock`), updated via an append-only Kafka delta stream (`(store_id, canonical_id, in_stock_bool)` -> single atomic bit flip in RAM!). Checking `"Pickup Today at Store #4102"` becomes an O(1) CPU bitwise `AND` against the shard's candidate docIDs with zero Lucene merges.

```text
[POS Checkout: Store #4102] --> [Kafka: store.inv.delta]
                                          |
                 (Broadcast to Shard Replicas: flip 1 bit in RAM)
                                          v
  Shard Memory: store_bitmap[4102] = [0, 1, 0, 1, 1, 0, ...] (Roaring)
                                          |
  Query "milk" + Pickup #4102:            v
    BM25 Posting("milk")  AND  store_bitmap[4102]  --> Instant exact match!
```

---

### Deep Dive 2: Multi-Stage Search & Ranking Funnel

#### The Bottleneck & Failure Scenario
Running a deep neural LTR model (evaluating 200 cross-features per product) over 500M SKUs would take hours per query. Conversely, relying purely on lexical BM25 fails miserably on vocabulary mismatches (`"couch"` vs. `"sectional sofa"`, `"gift for 5 year old boy"`, `"shoes for plantar fasciitis"`), inflating Zero-Result Rates to 10%+ and leaving billions in GMV on the table. Meanwhile, pure vector search fails catastrophically on exact model numbers (`"iPhone 15 Pro 256GB"` matching `"iPhone 14 Pro 128GB"` or `"iPhone 15 case"`).

#### Trade-Off Matrix (Retrieval Layer)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Lexical BM25 Only** | Exact SKU/brand/spec precision; ultra-fast; explainable. | High zero-result rate on colloquial/long-tail queries; blind to semantic intent. | B2B industrial part-number catalogs only. |
| **B. Dense Semantic Vector ANN Only** | Great recall on vague/symptom queries (`"back pain mattress"`). | Hallucinates wrong models/accessories (`"PS5"` returns `"PS5 controller skin"`), poor on rare alphanumeric SKUs. | Image/vibe discovery feeds, not core search. |
| **C. Hybrid Retrieval (BM25 + Quantized Vector ANN) + Multi-Stage Cascade (L1 -> L2 -> L3)** | Combines exact SKU precision with semantic recall; allocates heavy ML compute strictly to top ~200 candidates within 150ms. | Higher infrastructure complexity (dual retrieval + score fusion + model serving fleet). | **Chosen Approach** (Modern Amazon / Walmart / Google Shopping). |

#### Concrete Mechanics
```text
 500M SKUs  [Stage 0: Query Understanding (~15ms)]
    |        Spell-fix -> NER ("sony"->brand, "<300"->price) -> 256d Emb
    v
 500M -> 2K [Stage 1: Hybrid Retrieval + L1 Shard Scorer (~45ms)]
  per shard  (A) BM25 Inverted Index  +  (B) HNSW/DiskANN Semantic Vector
             Fuse via Reciprocal Rank Fusion (RRF) -> L1 Linear/Shallow
    v
 ~500 Docs  [Stage 1.5: Coordinator Merge + Sidecar Hydration (~15ms)]
             Live price/stock filter + Recall suppress + Variant dedup
    v
 ~200 Docs  [Stage 2: L2 Multi-Objective LTR Ranker (~40ms)]
             GBDT / Deep Two-Tower + Cross-Features (Query x SKU x User)
             Score = w1*P(CTR) + w2*P(CVR)*Margin + w3*Ship - w4*Return
    v
  ~60 Docs  [Stage 3: L3 Business Rules, Diversity & Ads Blender (~15ms)]
             Brand/Seller diversity (MMR) + GSP Sponsored Ads -> 48 UI
```

1. **Query Understanding & Soft vs. Hard Constraints:** When NER extracts `"red nike shoes under $100"`, treat `price <= $100` as a **hard filter**, but treat `"red"` as a **soft boost** unless the user explicitly clicked the Red facet (so a product titled `"Crimson Nike Pegasus"` isn't dropped!). Always cache Query Understanding outputs for the top 10M head queries (~60% of traffic) in Redis (`< 1ms`).
2. **Hybrid Score Fusion & Dynamic Weighting:** BM25 scores (unbounded) and Cosine Similarity scores (`[-1, 1]`) are not directly additive. Fuse candidate lists using **Reciprocal Rank Fusion** (`RRF = sum(1 / (k + rank_i))`) or a learned query-class router that gives high weight to BM25 for navigational/SKU queries (`"B09XS7"`) and high weight to Dense ANN for exploratory queries (`"cozy living room throw"`).
3. **Multi-Objective L2 LTR:** Optimizing pure CTR causes clickbait (cheap accessories or flashy thumbnails with terrible conversion). The L2 ranker predicts calibrated probabilities (`P(click)`, `P(add_to_cart)`, `P(purchase)`, `P(return)`) using an ONNX/TensorRT-accelerated GBDT/Deep model over batched 200-item tensors, combining them into an expected utility score weighted by business goals (e.g., penalizing 7-day shipping when same-day delivery exists).
4. **L3 Diversity & Sponsored-Ad Blending:** Run the Sponsored Ads Auction **in parallel** with organic retrieval so it adds zero latency to the critical path. Enforce strict guardrails: never show >2 consecutive items from the same brand/seller on page 1, never inject an irrelevant ad (minimum semantic relevance floor), and cap sponsored slot density (e.g., max 20% of above-the-fold slots).

---

### Deep Dive 3: Dynamic Faceted Filtering & Counts at Scale

#### The Bottleneck & Failure Scenario
Suppose a shopper searches `"shoes"` (matching **15M SKUs** across 160 shards) and checks `Brand = Nike`. The UI must display 15–20 left-rail facets (Brand, Size, Color, Price Range, Rating, Material, Pickup Today) with **disjunctive multi-select counts**—meaning while `Brand = Nike` is checked, the Brand facet must *still* show accurate counts for `Adidas (4,120)` and `New Balance (2,890)` so the shopper can select multiple brands! Computing exact facet counts across 15M matched docs and 20 attributes on every request burns 10x more CPU than scoring the top 48 results.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Exact Full-Corpus Aggregation on Every Query** | 100% exact counts on every facet. | CPU explosion on head queries (`"shoes"`, `"gifts"`); blows 150ms p99 SLA. | Small catalogs (<2M docs). |
| **B. Static Pre-Computed Category Facets Only** | Sub-millisecond reads. | Cannot reflect free-text search queries or arbitrary multi-filter combinations. | Static browse/department landing pages only. |
| **C. Adaptive Faceting: Roaring Bitmap Filter Cache + Exact-Below-Threshold / Sampled-Above-Threshold + Disjunctive Post-Filter** | Exact counts on 95% of specific queries; bounded `< 15ms` CPU on 15M-hit head queries; supports true multi-select UX. | Shows `"10,000+"` or approximate rounded counts on huge head queries (which shoppers actually prefer!). | **Chosen Approach** (Amazon / Walmart / Algolia scale). |

#### Concrete Mechanics
1. **Category-Driven Dynamic Facet Registry:** Never aggregate all 500 possible catalog attributes. Use the Query Understanding predicted category (`electronics.laptops` vs. `apparel.jeans`) to pick only the **top 8–12 meaningful facets** for that query (`RAM, CPU, Screen Size` vs. `Waist, Inseam, Fit`).
2. **Disjunctive Multi-Select Execution:** Build a base query bitset `B_base` (Query + all active filters). For any active multi-select facet `F_i` (like `Brand`), exclude `F_i` when evaluating `F_i`'s own counts (`B_no_brand = Query AND Size AND Color`), then aggregate `Brand` DocValues over `B_no_brand`. Cache individual filter bitsets (`Brand=Nike`, `Rating>=4`) as compressed **Roaring Bitmaps** so intersecting filters takes microseconds.
3. **Bounded-Work Adaptive Sampling:** Inside each shard, if the matched doc count exceeds a threshold (e.g., `> 25,000` docs per shard), stop scanning the full posting list for facet counts! Instead, accumulate facet histograms over the **top-N highest-static-quality docs** (or uniform stride sample) and extrapolate (`count_est = sample_count * (total_hits / sample_size)`), displaying `"10K+"` in the UI. When the shopper narrows down with filters (`< 25,000` docs/shard), seamlessly switch to **100% exact counts**.

```text
Query: "running shoes" + [Brand: Nike] + [Size: 10]
  |
  +--> Main Results & Non-Brand Facets:
  |      Bitset = Match("running shoes") AND BM(Brand:Nike) AND BM(Size:10)
  |      -> If hits <= 25K/shard: Exact DocValues count
  |      -> If hits >  25K/shard: Sampled count + UI badge ("50K+")
  |
  +--> Brand Facet (Disjunctive Multi-Select):
         Bitset = Match("running shoes") AND BM(Size:10)  (Excludes Brand!)
         -> Shows: [x] Nike (1,420), [ ] Adidas (980), [ ] ASICS (640)
```

---

### Deep Dive 4: Product Taxonomy, Variant Modeling & 3P Deduplication ("Buy Box")

#### The Bottleneck & Failure Scenario
On an open marketplace, 80 different 3P sellers upload *"Apple AirPods Pro 2nd Gen USB-C"* with typos (`"AirPod Pro 2 USB C"`), missing or recycled UPC barcodes, and wildly different prices (`$189` from an unverified seller with 3-week shipping vs. `$199` from 1P with Tomorrow delivery). Two disasters happen if poorly designed:
- **Search Pollution:** Indexing seller offers directly returns 15 identical AirPods cards on page 1.
- **False Merge Corruption:** Over-aggressive deduplication accidentally merges *"AirPods Pro 2"* with *"AirPods Pro 2 Silicone Case ($9.99)"*, causing the `$9.99` case to win the Buy Box on the `$249` headphones listing!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Index All 2B Offers + Query-Time `GROUP BY`** | Always fresh; no offline dedup needed. | 4x larger index; query-time collapse breaks pagination & facet counts; slow tail latency. | Classifieds/eBay-style unique used listings. |
| **B. Strict UPC / GTIN Exact Match Only** | Zero false merges when barcodes are clean. | Fails on 30–50% of 3P listings (missing, fake, or private-label UPCs); leaves massive duplicates. | Closed 1P-only grocery/retail catalogs. |
| **C. Tiered Entity Resolution (GTIN + Multimodal ML + Guardrails) + Pre-Computed Buy Box Rollup** | Clean 1-card-per-SKU search; fast 500M index; prevents accessory false merges; deterministic Buy Box winner. | Requires ML dedup pipeline, human review queue for ambiguous scores, and async Buy Box recomputation. | **Chosen Approach** (Amazon ASIN / Walmart Item Setup). |

#### Concrete Mechanics
1. **3-Stage Entity Resolution Pipeline:**
   - **Stage 1 (Deterministic Key):** Match normalized `GTIN/UPC/EAN` or `(Brand + Manufacturer Part Number)`—instant high-confidence attach if category also matches.
   - **Stage 2 (ANN Blocking):** For uncoded 3P listings, compute a multimodal **CLIP (Title + Hero Image)** embedding and retrieve top-20 nearest canonical SKUs in the same taxonomy leaf.
   - **Stage 3 (Cross-Encoder Verification + Guardrails):** A pairwise classifier compares structured attributes (`brand`, `model`, `pack_count`, `price_ratio`) and outputs `match_prob`:
     - `> 0.95` **AND** price within `0.4x–2.5x` of canonical median (blocks `$9.99` case merging into `$249` headphones!): **Auto-Attach** to existing `canonical_id`.
     - `0.60 – 0.95`: Route to **Human-in-the-Loop Catalog Ops** queue (temporarily live as standalone SKU or quarantined depending on seller trust).
     - `< 0.60`: **Mint new `canonical_id`**.
2. **Parent-Child Variation Collapsing:** Sibling sizes/colors share a `parent_group_id`. During search, either index each canonical SKU and apply **query-time field collapsing** (keep highest-scoring sibling per `parent_group_id` on the coordinator, attaching color swatches from the parent doc) so `"red dress"` surfaces the red variant hero image rather than a random black default!
3. **Async Buy Box Engine:** Whenever any offer for `canonical_id` updates price, stock, or seller SLA, the Buy Box Engine reads that SKU's single ScyllaDB partition (typically 2–50 offers), filters out ineligible/OOS/poor-rating sellers, computes:
   `BuyBoxScore = f(landed_price, delivery_days, fulfillment_tier, seller_defect_rate)`
   and publishes the winning offer snapshot to the **Volatile Sidecar**.

```text
[3P Feed] -> [GTIN Exact?] --No--> [CLIP ANN Top-20] -> [Cross-Encoder]
                  |                                       |    |    |
                 Yes                            >0.95 &  /     |     \ <0.60
                  |                         price guard /   0.6-0.95  \
                  v                                    v       |       v
          [Attach Offer to Existing canonical_id] <----+    [Human] [New SKU]
                              |                             [Queue]
                              v
          [ScyllaDB Partition: All Offers for SKU]
                              |
                              v
          [Buy Box Scorer] -> [Volatile Sidecar Snapshot (< 2s)]
```

---

### Deep Dive 5: Search Sharding, Tail-Latency Control & Zero-Downtime Index Lifecycle

#### The Bottleneck & Failure Scenario
Two operational monsters define day-2 search engineering:
1. **Fan-Out Tail Latency Amplification:** With 500M docs across 160 shards, even if each shard has a stellar 99% chance of responding in `< 45ms`, the probability that *at least one* of 160 shards takes >45ms is `1 - 0.99^160 = 80%`. One JVM GC pause or noisy neighbor shard stalls the entire user request!
2. **Schema & Embedding Model Upgrades:** Upgrading from Embedding v3 to v4 or changing a Lucene analyzer requires re-indexing all **500M documents**—a 6-to-12 hour bulk operation that cannot degrade live Black Friday read traffic or drop real-time CDC updates arriving mid-rebuild.

#### Trade-Off Matrix (Sharding & Retrieval Topology)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Uniform Hash Sharding (All 160 Shards Queried)** | Even write distribution; simple routing. | Severe tail-latency amplification; wastes CPU scanning 480M low-velocity SKUs on common queries like `"milk"`. | Uniformly accessed log/event search. |
| **B. Category-Partitioned Sharding** | Only queries 1–2 shards if category is known. | Massive hot-shard skew (Electronics/Grocery melt while Industrial sits idle); fails on ambiguous queries (`"apple"`). | Multi-tenant SaaS where tenant_id is always known. |
| **C. Tiered Index Sharding (Hot Head Tier + Long-Tail Tier) + Hedged Requests + Partial Cutoff** | 80% of queries served by ~20 Hot Shards in `< 40ms`; isolates tail-latency spikes; huge hardware savings. | Requires nightly tier-promotion job (moving viral items into Tier 1) and dual-tier merge logic. | **Chosen Approach** (Google / Amazon / Walmart search). |

#### Concrete Mechanics
1. **Two-Tier Corpus Partitioning:**
   - **Tier 1 (Hot/Head Tier — Top 20M SKUs, ~16 shards, high replication):** Products driving ~80–85% of clicks, conversions, and 1P inventory, kept 100% pinned in RAM/NVMe page cache.
   - **Tier 2 (Long-Tail Tier — 480M SKUs, ~144 shards, lower replication, DiskANN NVMe):** Rare parts, niche books, long-tail 3P listings.
   - **Adaptive Tier Routing:** Query Tier 1 first (or in parallel only when Query Understanding classifies the query as long-tail/SKU-specific). If Tier 1 returns sufficient high-confidence matches (`>= 200` hits with strong BM25/L1 score), **skip Tier 2 completely**, cutting cluster CPU by >60% and eliminating 144-shard fan-out!
2. **Tail-Latency Defense (Hedged Requests + Deadline Cutoffs):**
   - **Speculative Hedging:** If a shard replica hasn't responded by the shard's p95 latency (`~28ms`), the Coordinator sends a duplicate hedged request to a second replica of that same shard, taking whichever returns first (capped at 5% extra load via a token budget to avoid retry storms).
   - **Partial-Result Deadline:** Enforce a hard `50ms` shard-wait deadline. If 98% of shards have responded and 2 shards are stalled in GC, proceed immediately with partial results rather than stalling the shopper (logging a `partial_response` metric).
3. **Zero-Downtime Blue-Green Index Rebuilds:**
   - Snapshot the Canonical Catalog Lakehouse (Iceberg/Parquet) at Kafka offset `T0` -> run Spark/MapReduce + GPU batch job to build immutable Lucene/Vespa index segments offline on **Green Cluster** -> stream catch-up CDC events from offset `T0` to `NOW()` -> replay 1% dark shadow production traffic against Green to verify p99 latency & **offline NDCG@10** -> atomically flip the read alias from Blue to Green via gradual canary (1% -> 10% -> 50% -> 100%).

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **L2 Deep LTR Ranker Timeout / GPU OOM** | All search requests hang until timeout (504s across site). | Strict `45ms` circuit breaker; **graceful degradation** instantly serves L1-scored candidates hydrated with live Buy Box prices (revenue dips ~2–3%, but availability stays 99.99%). |
| **Vector ANN Cluster Overload** | Hybrid retrieval stalls; p99 spikes >500ms. | Per-branch `25ms` deadline + circuit breaker; fall back cleanly to **BM25 Lexical + Query Synonyms** until ANN recovers. |
| **Volatile Sidecar (Redis/Aerospike) Outage** | Missing live prices/stock on search cards. | Local in-process L1 LRU cache (30s TTL) on coordinators for hot SKUs + fallback to coarse `price_docval` in search index with UI warning badge (`"See price in cart"`); auto-failover to multi-AZ replica. |
| **Corrupt 3P Price Feed (`$0.01` for `$2,000 TV`)** | Viral bot buys out inventory; massive financial loss & chargebacks. | **Ingestion Price-Anomaly Guardrail:** Quarantine any price drop `> 70%` below 30-day median or category floor unless explicitly signed with a verified `PROMO_APPROVAL_TOKEN`. |
| **Search Shard Crash / Bad Deploy** | 1/N of catalog disappears or 5xx errors spike. | Multi-AZ shard replicas (`RF = 3`), hedged requests route around dead replicas in `< 30ms`, and partial-result cutoff hides single-shard loss from shoppers. |

### Resiliency & Graceful Degradation Ladder
During extreme Black Friday surges (e.g., 2x above provisioned capacity), an automated **Load Shedding Controller** steps down non-essential compute progressively:
```text
Level 0 (Normal):   QU + Hybrid(BM25+ANN) + Exact Facets + L2 Deep LTR + Pers.
Level 1 (High CPU): Drop real-time user personalization + widen facet sampling
Level 2 (Severe):   Skip Tier 2 Long-Tail + bypass L2 Deep LTR (serve L1)
Level 3 (Survival): Serve CDN/Redis cached top 1M head queries + BM25 only
```

### Observability & Security
- **Golden SLIs & Alerts:**
  - *Latency & Infra:* End-to-end p50/p99 (`< 150ms`), per-stage latency breakdown (QU vs. Shard vs. Sidecar vs. L2), hedged-request ratio, partial-response rate (`< 0.1%`).
  - *Freshness & Correctness:* Price/Buy Box end-to-end lag (`p99 < 5s`), Store-bitmap lag, **Stale-OOS Click Rate** (`% of search clicks that hit an OOS PDP—must be < 0.5%`), Recall suppression propagation time (`< 10s`).
  - *Relevance & Business:* **Zero-Result Rate (`< 1.5%`)**, Add-to-Cart Rate (ATC@10), NDCG@10 on golden query sets, Sponsored Ad relevance floor violations.
- **Security & Anti-Abuse:** Edge bot/scraper defense (JA3/TLS fingerprinting + behavioral rate limits to prevent competitor price scraping), strict seller RBAC isolation on ingestion feeds, and an automated **Content Trust Classifier** blocking counterfeit brands, prohibited weapons/drugs, and SEO keyword-stuffed titles (`"iPhone Charger Cable Fast USB Samsung Sony Apple"`).

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How does Walmart support omnichannel "Pickup Today" and "2-Hour Delivery" across 4,700 physical stores without multiplying the search index size by 4,700x?**
> Never duplicate catalog documents per store. Index each canonical SKU **once** globally, and store store-level availability as **compressed in-memory Roaring Bitmaps** (`store_id -> bitset of in-stock local docIDs`) alongside a compact `(canonical_id, store_id) -> local_price_override` hash map in the Volatile Sidecar for the ~10M store-carried SKUs (~6–10 GB total RAM). Store POS checkout events stream bit-flip deltas via Kafka directly into shard memory in `< 2s`.

**Q2: How do you solve the "Cold-Start Problem" for newly launched products that have zero clicks, zero reviews, and zero sales history?**
> L2 LTR models heavily weight historical CTR/CVR, starving brand-new items. Mitigate this via three levers: (1) **Content & Prior Features**—feed brand-level prior CVR, category-average CTR, and semantic query-product embedding similarity into L2; (2) **Controlled Explore-Exploit Bandits**—allocate a bounded exploration budget (e.g., Thompson Sampling / UCB boosting new SKUs into positions #4–#10 on 2–5% of impressions); and (3) **Fast Impression Feedback Loops**—stream live clicks/ATCs via Flink into the Online Feature Store within minutes so winners graduate rapidly.

**Q3: Why do e-commerce search engines struggle with exact part numbers (`"WD12X10327"`) vs. natural language queries (`"best quiet dishwasher under 800"`), and how do you handle both?**
> Standard tokenizers/stemmers mangle alphanumeric part numbers, and dense vector models blur adjacent model digits (`"iPhone 14"` vs. `"iPhone 15"`). Add a **Query Intent Classifier** in Stage 0: when regex/ML detects an exact SKU, GTIN, or model number, bypass stemming/synonyms, boost exact `keyword`/n-gram fields heavily, and down-weight or skip dense semantic ANN. For natural language queries, enable full NER attribute extraction (`price <= 800`), synonym expansion, and high-weight Hybrid ANN retrieval.

**Q4: A government agency issues an urgent safety recall for a contaminated baby formula. How do you guarantee it disappears from all search results globally in `< 10 seconds`?**
> Do **not** wait for a Lucene index refresh or CDC pipeline lag! Maintain a lightweight, strongly-broadcast **In-Memory Recall Suppression Set** (`canonical_id` + `parent_group_id` + `gtin`) pushed via ZooKeeper/etcd or high-priority Kafka broadcast directly into every Search Orchestrator and CDN/Cache invalidator. Stage 1.5 strips any suppressed ID before hydration (`< 3s` convergence globally), while the slower catalog pipeline asynchronously deletes it from PostgreSQL, ScyllaDB, and Search Shards.

**Q5: How do you stop malicious 3P sellers from gaming search ranking via keyword stuffing, fake 90%-off discounts, or click farms?**
> Enforce defense-in-depth across ingestion and ranking: (1) **Catalog Ingestion Gate** scores title readability/stuffing density and strips unverified brand keywords; (2) **Reference Price Validator** tracks a rolling 90-day median selling price so fake inflated MSRPs cannot earn `"50% OFF"` promo badges; and (3) **Real-Time Click-Spam Filter (Flink)** discards anomalous clicks/ATCs from bot subnets, new accounts, or zero-dwell sessions before they update Online Feature Store engagement counters.

**Q6: How do you incorporate real-time in-session personalization (e.g., shopper clicks 3 gluten-free snacks -> adapt results on the very next search) within our 150ms latency budget?**
> Stream click/cart events into a low-latency **Session State Store (Redis)** keyed by `session_id` storing the last 10 interacted `(canonical_id, brand_id, category_id, price_tier, embedding)` tuples (TTL 30 min). During Stage 1.5/Stage 2, the Search Orchestrator fetches the session vector in `< 2ms` in parallel with Volatile Sidecar hydration and passes pre-aggregated affinity features (cosine similarity to session centroid, brand affinity, price sensitivity) straight into the L2 LTR Ranker—adding zero critical-path latency.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | **Two-Speed Ingestion** (Slow Catalog CDC vs. Fast Volatile Price/Stock Stream) + **Multi-Stage Search & Ranking Funnel (`< 150ms` p99)**. |
| **Catalog Hierarchy** | `Product Group (Parent)` -> `Canonical SKU (Indexed Unit)` -> `3P/1P/Store Offers` collapsed into 1 **Buy Box Snapshot**. |
| **Volatile Fields Trick** | Never full re-index Lucene on price/stock updates; use **Volatile Sidecar KV** (`< 2s` hydration) + **In-Memory Store Roaring Bitmaps** + coarse price DocValues with exact post-filter. |
| **Hybrid Retrieval** | **BM25 Inverted Index** (exact SKU/brand precision) + **Quantized HNSW/DiskANN Vectors** (semantic/long-tail recall), fused via RRF / query-intent routing. |
| **Ranking Cascade** | `500M` -> `QU (15ms)` -> `Hybrid + L1 Shard (45ms)` -> `Merge + Hydrate (15ms)` -> `L2 Multi-Obj LTR (40ms)` -> `L3 Diversity + Parallel Ads (15ms)`. |
| **Dynamic Facets** | Category-driven facet registry + **Roaring Bitmap filter cache** + disjunctive multi-select + **exact-below / sampled-above threshold** counts. |
| **3P Dedup & Buy Box** | Deterministic GTIN -> CLIP Multimodal ANN -> Cross-Encoder + price-ratio guardrails; ScyllaDB partitioned by `canonical_id` for 1-IO Buy Box scoring. |
| **Scale & Resiliency** | **Tiered Shards** (20M Hot Head vs. 480M Long-Tail), **Hedged Requests** at p95, partial cutoff, **Blue-Green shadow rebuilds**, `< 10s` RAM Recall Set. |
