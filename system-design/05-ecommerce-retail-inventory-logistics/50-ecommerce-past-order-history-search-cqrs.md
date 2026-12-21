# Design an E-Commerce Past Order History & Search Service (CQRS Architecture)

> **Target Context:** E-Commerce Data Access (Walmart, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

An E-Commerce Past Order History & Search Service gives hundreds of millions of shoppers—and customer support agents—an instant, unified view of every online purchase and in-store POS receipt they have made over the past **10+ years**. Users scroll chronologically through recent orders, open deep shipment and refund breakdowns, search by fuzzy item names, brands, or store locations (*"that Anker USB-C cable I bought in 2023"*), and trigger "Buy It Again" or return flows. Behind the scenes, however, an order is not a single database row: its authoritative truth is fractured across normalized transactional microservices—**Order Management, Fulfillment/WMS, Carrier Tracking, Payments, Returns, and Store POS**—each evolving independently over days or weeks.

Three core architectural tensions make this system notoriously hard at Amazon/Walmart scale:

1. **Write-Side Isolation vs. Ultra-Fast Composite Reads (Why CQRS Is Mandatory):** Serving **200K+ read QPS** by scattering runtime queries across six transactional microservices would multiply internal traffic past **1.2M RPCs/sec**, destroy `p99` tail latency, and risk cascading an order-history browsing spike into live Checkout downtime. We must decouple writes from reads via asynchronous **CQRS Materialized View Projections**.
2. **Async CQRS Eventual Consistency vs. Read-Your-Own-Writes (RYOW):** Asynchronous Kafka projection pipelines normally lag by 50–500ms (and seconds during Prime Day or Black Friday bursts). Yet the exact moment a shopper finishes Checkout and gets redirected from *"Thank You"* to *"My Orders,"* a missing order triggers panic, duplicate purchases, and customer support floods.
3. **50B+ Order Scale & Omnichannel Event Chaos vs. Storage Economics:** Retaining **50B+ historical orders** across 10+ years (~200 TB raw) in hot SSD NoSQL and full-text search RAM would burn millions of dollars annually when **94% of traffic hits the last 12–18 months**. Worse, lifecycle events from independent domains (`OrderPlaced`, `ShipmentSplit`, `Delivered`, `PartialRefund`, `InStoreReturn`) routinely arrive **out of order** and **duplicated** across retries.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Chronological Omnichannel Order History:** Paginate all online orders and linked in-store POS receipts for a `user_id` sorted newest-first, filterable by timeframe (last 30 days, 2025, 2021), channel (`ONLINE`, `IN_STORE`, `PICKUP`), and status (`IN_TRANSIT`, `DELIVERED`, `RETURNED`).
2. **Rich Order Detail View:** Render an immutable purchase snapshot (item titles, SKUs, thumbnails, unit prices paid at checkout) merged with live multi-shipment splits, carrier tracking states, payment method summaries, and partial refund/return breakdowns.
3. **Full-Text & Faceted Order Search:** Search a user's order history by keyword across item titles, brands, SKUs, seller names, recipient names, store cities, and receipt barcodes with typo tolerance and instant facet counts.
4. **Immediate Post-Checkout Visibility (RYOW):** Guarantee that newly placed orders and user-initiated actions (cancellations, return requests) appear immediately on the user's very next page load.
5. **Deep Historical Archive Access & Re-Projection:** Retrieve 3–10 year old tax/warranty receipts on demand, and support zero-downtime projection schema evolution and full historical backfills.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Read Throughput** | **~80K QPS avg, ~235K QPS peak** (Holiday / Prime Day / delivery push-alert spikes). |
| **Write / Event Ingestion** | **~255 new orders/sec avg (~2,550 peak)**; **~1.5K lifecycle events/sec avg (~18K peak)**. |
| **Latency (SLOs)** | Recent list/detail (0–18 mo): `< 50ms` p50, `< 120ms` p99; Search: `< 180ms` p99; Cold archive (3–10 yr): `< 800ms` p99. |
| **Availability** | **99.99%** for chronological Order History & Detail; **99.95%** for Full-Text Search (graceful degradation if search cluster degrades). |
| **Consistency Model** | **Read-Your-Own-Writes (RYOW)** for checkout & user mutations; **Eventual Consistency (`< 2s` p99 lag)** for async carrier/fulfillment/POS updates. |
| **Durability & Retention** | **10+ years** queryable order & receipt retention; zero lost projection updates via replayable CDC/Outbox logs. |
| **Security & Privacy** | Strict **tenant/user authorization** (`user_id` derived solely from verified auth token); PII field-level encryption & GDPR/CCPA erasure compliance. |

### Out of Scope
- Building the transactional Checkout, Inventory Reservation, or Payment Capture engines (we treat them as upstream write-side systems of record).
- Real-time GPS truck map streaming (we project discrete shipment milestones: `LABEL_CREATED`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`).
- Enterprise BI / data warehouse analytics across all customers (our read models serve per-user and CS-agent point/scoped queries).

---

## 3. Back-of-the-Envelope Estimations

Assume a global omnichannel retailer at **Amazon / Walmart** scale: **500M registered accounts**, **150M DAU** across web, mobile app, push notifications, and in-store return kiosks, with **50B+ historical orders** accumulated over 10 years (~8B/year today: 3B online + 5B linked in-store POS receipts).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **New Orders & Receipts** | 8B / yr = 22M / day (Peak Black Friday: 10x) | **~255/s avg, ~2,550/s peak** |
| **Lifecycle Events (Kafka)** | ~6 events/order (placed, paid, split, ship, deliv, refund) | **~1.5K EPS avg, ~18K EPS peak** |
| **Total Read QPS** | 150M DAU × ~45 reads/day (list, detail, widget, search); 3x peak | **~78K QPS avg, ~235K QPS peak** |
| **Read Traffic Split** | 85% List/Detail (~200K), 13% Search (~30K), 2% Archive (~5K) | **200K Hot / 30K Search / 5K Cold** |
| **Raw 10-Yr Corpus (50B)** | 50B orders × 4 KB denormalized JSON document | **~200 TB raw (~60 TB compressed)** |
| **Hot Tier (Last 18 Mo)** | ~12B orders × 4 KB (× 1.4x index overhead) | **~67 TB in DynamoDB/Cassandra** |
| **Search Index (Hot 24 Mo)** | ~16B orders × 1.2 KB compact doc × 1.5x Lucene × 2 replicas | **~58 TB OpenSearch (Hot+Warm)** |
| **Cold Tier (Years 3–10)** | ~38B orders × 1 KB Zstd Parquet on S3 | **~38 TB on S3 (~$900/mo)** |
| **Hot Read Cache (Redis)** | 100M active users' Page-1 summary (~4 KB) + 50M in-transit | **~600 GB RAM** |

### Architectural Implications
- **CQRS Projections Eliminate Fan-Out Collapse:** Serving 200K read QPS directly from 6 transactional write DBs would generate **1.2M+ cross-service queries/sec** and couple checkout availability to browsing spikes. Pre-joining events into a single-key materialized view reduces every read to **one partition lookup**.
- **3-Tier Storage Slashes Cost by >80%:** Only ~24% of orders (last 18 months) serve **~94% of read traffic**. Keeping 38B older orders as compressed **Parquet/Iceberg files on S3** instead of SSD NoSQL and hot Lucene RAM saves millions per year while keeping 10-year tax receipts retrievable in sub-second latency.
- **Compact Search Docs Keep OpenSearch Lean:** Indexing full 4 KB order blobs (addresses, tax breakdowns, carrier logs) across 16B orders would require >200 TB of OpenSearch storage. Indexing a **1.2 KB searchable projection** and hydrating full details from DynamoDB cuts search footprint by ~70%.

---

## 4. Core Entities & Data Model

In CQRS, the write side and read side optimize for completely opposite access patterns. The write side owns **normalized invariants** (acidic inventory, payments, fulfillment splits); the read side owns **pre-joined, query-shaped denormalized projections** that are 100% rebuildable from upstream truth.

### Domain Ownership Boundaries
- **Upstream Write Microservices (Sources of Truth):** `Order Service` (line items, immutable purchase-time titles/prices), `Payment Service` (charges, refunds, payment mask), `Fulfillment/WMS` (shipment splits, tracking numbers, delivery proofs), `Returns Service` (RMA, BORIS in-store returns), and `Store POS Ingestion` (in-store receipts linked via loyalty ID / Walmart Pay / tokenized card).
- **Order History Read Service (Projection Owner):** Owns zero original business mutations. It owns the **Hot Materialized View**, the **Search Index**, the **Cold Archive + Manifest**, and the **RYOW Overlay Cache**.

### Storage Engine Selection
| Workload / Tier | Engine | Why |
| :--- | :--- | :--- |
| **Hot Materialized View (0–18 Mo)** | **DynamoDB** (or **Cassandra / ScyllaDB**) | Single-digit ms `user_id` range queries sorted by `order_ts DESC`; conditional writes (`attribute_not_exists` / version guards) for idempotent merges; effortless horizontal scaling to 200K+ QPS. |
| **Full-Text & Facet Search (0–24 Mo Hot, 2–5 Yr Warm)** | **OpenSearch / Elasticsearch** | Inverted indexes with n-grams, fuzzy matching, synonym expansion, and aggregations; custom `_routing=user_id` prunes every query to 1 shard; UltraWarm/frozen tiers offload years 2–5 to S3. |
| **Cold Historical Archive (Years 3–10)** | **S3 Parquet (Apache Iceberg)** + **Lightweight Manifest in DynamoDB** | ~$0.023/GB/mo storage; compact 150-byte manifest rows in DynamoDB map `(user_id, order_ts)` -> exact S3 Parquet file + row-group offset for fast `< 800ms` hydration without full-table scans. |
| **RYOW & Page-1 Burst Cache** | **Redis Cluster** | Absorbs repetitive "Where is my package?" refreshes and stores synchronous post-checkout overlay entries for 30–60 seconds to mask async CQRS lag. |

### Concrete Read-Model Schemas

#### 1. Hot Order Materialized View (DynamoDB / Cassandra)
Partitioned by `user_id` (with automatic bucketing for extreme B2B whales—see Curveball 1), sorted descending by `order_ts#order_id` for zero-offset keyset pagination:

```text
Table: order_history_hot (TTL: 540 days after order_ts; archived first)
--------------------------------------------------------------------------
PK (Partition Key):  USER#{user_id}            (or USER#{user_id}#B{0..N})
SK (Sort Key):       TS#{order_ts_ms}#{order_id}
GSI1 (Direct Lookup): PK = ORDER#{order_id}, SK = META (for CS / detail)

Attributes (Domain-Partitioned Sub-Documents for Safe Partial Merges):
  order_id        : "ord_9f82a1..."
  channel         : "ONLINE" | "IN_STORE" | "PICKUP"
  order_ts_ms     : 1797841200000
  store_info      : { store_id: "WMT-2145", city: "Bentonville, AR" }
  header_doc      : { status, currency, total_minor, items: [
                      { sku, title_snapshot, brand, qty, unit_minor, img }
                    ] }
  header_ver      : 3          -- Monotonic version from Order Service
  shipments_map   : {          -- Keyed by shipment_id (handles splits!)
    "shp_01": { ver: 4, status: "DELIVERED", carrier: "UPS", items: [...] }
    "shp_02": { ver: 2, status: "IN_TRANSIT", carrier: "FEDEX", ... }
  }
  payments_map    : {
    "pay_01": { ver: 2, method: "VISA ****4242", captured_minor: 8499 }
  }
  refunds_map     : {
    "ref_01": { ver: 1, amount_minor: 1499, reason: "DAMAGED", ts: ... }
  }
  derived_status  : "PARTIALLY_DELIVERED"  -- Recomputed on every merge
  projection_ver  : 11         -- Incremented on every write (for RYOW/ETag)
```

#### 2. Compact OpenSearch Document (Routing Key = `user_id`)
```json
{
  "order_id": "ord_9f82a1",
  "user_id": "usr_44019",
  "order_ts": "2026-12-21T10:15:00Z",
  "order_year": 2026,
  "channel": "ONLINE",
  "derived_status": "PARTIALLY_DELIVERED",
  "store_city": "Bentonville",
  "items_text": "Anker 65W USB-C GaN Charger Cable Black",
  "brands": ["Anker"],
  "skus": ["B09C5RG6KV"],
  "categories": ["Electronics", "Chargers"],
  "total_minor": 8499
}
```
> **Why `title_snapshot` is frozen in `header_doc`:** Never join the live Product Catalog at read time. If a marketplace seller edits a listing title or deletes a SKU two years later, the customer's historical receipt must still prove exactly what they purchased.

#### 3. Cold Archive Manifest (DynamoDB) + S3 Iceberg/Parquet
```text
Table: order_archive_manifest (Cold Index: Years 1.5 - 10)
--------------------------------------------------------------------------
PK: USER#{user_id}              SK: TS#{order_ts_ms}#{order_id}
Attributes (~150 B/row -> ~5.7 TB across 38B archived orders):
  order_id      : "ord_3a91c0..."
  channel       : "ONLINE" | "IN_STORE"
  summary_title : "Apple AirPods Pro + 2 items"
  total_minor   : 24900
  currency      : "USD"
  s3_uri        : "s3://orders-archive/y=2021/m=11/b=a4/part-0012.parquet"
  row_group_idx : 14            -- Direct Parquet row-group byte-range hit
```
- **S3 Parquet Layout:** Partitioned by `year=YYYY/month=MM/user_hash_bucket=00..FF/`, sorted inside each Parquet file by `(user_id, order_ts)` so row-group min/max bloom filters and byte-range reads pull a single user's archived receipt in `< 500ms` without scanning the data lake.

---

## 5. API & System Interface Contract

All external endpoints authenticate via `Authorization: Bearer <JWT>` and extract `user_id` exclusively from verified token claims (preventing IDOR attacks). Pagination strictly uses opaque **keyset cursors** (never `OFFSET`, which degrades linearly and drifts when new orders arrive).

### 1. List Chronological Orders (With RYOW Freshness Hint)
```http
GET /v1/orders?limit=20&channel=ALL&year=2026&cursor=eyJ0cyI6MTc5Nzg...
Authorization: Bearer <JWT>
X-Min-Order-Id: ord_9f82a1
X-Min-Projection-Version: 1
```
*(After checkout or cancellation, the client sends `X-Min-Order-Id` / `X-Min-Projection-Version`—or a short-lived signed `ryow_token` cookie—so the Read API knows whether the CQRS projection has caught up.)*

**Response (`200 OK`, `< 120ms` p99):**
```json
{
  "orders": [
    {
      "order_id": "ord_9f82a1",
      "channel": "ONLINE",
      "order_ts": "2026-12-21T10:15:00Z",
      "derived_status": "ORDER_PLACED",
      "total_minor": 8499,
      "currency": "USD",
      "item_preview": [{ "title": "Anker 65W Charger", "qty": 1, "img": "..." }],
      "data_freshness": "STRONG_RYOW"
    }
  ],
  "next_cursor": "eyJ0cyI6MTc5NTIwMDAwMCwiaWQiOiJvcmRfNzFiIn0=",
  "tier_served": "HOT"
}
```

### 2. Full-Text & Faceted Order Search
```http
GET /v1/orders/search?q=anker+charger&year=2025,2026&channel=ONLINE&limit=20
Authorization: Bearer <JWT>
```
**Response (`200 OK`, `< 180ms` p99):**
```json
{
  "total_hits": 4,
  "facets": {
    "channel": { "ONLINE": 3, "IN_STORE": 1 },
    "year": { "2026": 2, "2025": 2 }
  },
  "orders": [ /* Hydrated full order summaries from DynamoDB BatchGetItem */ ],
  "next_cursor": null
}
```

### 3. Get Single Order Detail (Hot or Cold Transparent Hydration)
```http
GET /v1/orders/{order_id}
Authorization: Bearer <JWT>
```
*Looks up `GSI1 (ORDER#{order_id})` in DynamoDB Hot; if absent, checks the Cold Manifest -> S3 Parquet byte-range reader; verifies `record.user_id == jwt.user_id` before returning `200 OK` (or `404` on mismatch to avoid existence leakage).*

### 4. In-Store POS Receipt Ingestion (Omnichannel Bridge)
```http
POST /internal/v1/pos/receipts
Idempotency-Key: pos_WMT2145_reg08_tx992104
```
**Request:**
```json
{
  "store_id": "WMT-2145",
  "receipt_barcode": "TC# 4812-9031-7721-0041",
  "user_id": "usr_44019",
  "card_fingerprint": "fp_visa_991a2c",
  "order_ts_ms": 1797845100000,
  "total_minor": 4620,
  "items": [{ "sku": "0078742123", "title": "Organic Bananas", "qty": 2, "unit_minor": 148 }]
}
```
*Persists durably via Outbox and emits `IN_STORE_RECEIPT_POSTED` onto Kafka (if `user_id` is null, stages under `card_fingerprint` for retroactive claiming when the shopper links their card).*

### 5. Internal Canonical Event Envelope (Write Side -> Kafka)
Every upstream microservice publishes via its local **Transactional Outbox / Debezium CDC** using a strict envelope:
```json
{
  "event_id": "evt_01JFK9X2...",
  "order_id": "ord_9f82a1",
  "user_id": "usr_44019",
  "source_domain": "FULFILLMENT",
  "sub_entity_id": "shp_01",
  "entity_version": 4,
  "event_type": "SHIPMENT_DELIVERED",
  "occurred_at_ms": 1798012800000,
  "payload": { "carrier": "UPS", "delivered_at": "...", "photo_url": "..." }
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture strictly separates the **Transactional Write Plane** from the **CQRS Read & Search Plane**. An asynchronous streaming projection layer merges multi-domain events into purpose-built stores, while a lightweight **RYOW Overlay** bridges the checkout-to-history redirect gap.

```text
  [Shopper Web/App & Store Kiosks]             [Checkout / User Actions]
         |                  |                              |
   (Reads/Search)     (RYOW Token)                    (Writes)
         v                  v                              v
+-----------------------------------+      +-------------------------------+
|    API Gateway & Auth (JWT)       |      |  Write-Side Microservices     |
+--------+----------------+---------+      |  Order | Fulfill | Pay | POS  |
         |                |                +-------+---------------+-------+
         v                v                        |               |
+--------+------+  +------+--------+       (Sync RYOW)    (Local DB + Outbox
| Order History |  | Order Search  |        Write-Thru       / Debezium CDC)
| Read Service  |  | Service       |               |               |
+--+----+----+--+  +---+------+----+               |               v
   |    |    |         |      |                    |     +---------+-------+
   |    |    +---------+--+   |                    |     | Kafka Event Bus |
   |    |              |  |   |                    |     | (Part: order_id)|
   v    v              v  v   v                    v     +---+----------+--+
+--+----+--+  +--------+--+---+--+  +--------------+--+      |          |
| Redis    |  | DynamoDB Hot MV  |  | OpenSearch      |      v          v
| (Page-1  |<-| (PK: user_id,    |  | (routing:       |  +---+------+ +-+--+
|  + RYOW) |  |  SK: ts#ord_id)  |  |  user_id, 0-24m)|  | Material | |Srch|
+----------+  +--------+---------+  +-----------------+  | izer     | |Idx |
                       |                                 | Workers  | |Wrkr|
              (Archive Sweep >18m)                       +---+------+ +-+--+
                       v                                     |          |
              +--------+---------+                           +----+-----+
              | S3 Parquet Cold  | (Manifest in DynamoDB)         |
              | (Years 3 - 10)   |     (Idempotent Conditional Upserts)
              +------------------+
```

### Write & Projection Path Walkthrough (Async CQRS)
1. **Transactional Commit + Outbox:** When a shopper checks out (or a warehouse scans a split package, or Walmart POS prints a receipt), the owning microservice commits its normalized state **and** appends a canonical event to its local `outbox_events` table in a single ACID transaction.
2. **Event Streaming:** Debezium CDC (or an Outbox Relay) streams events to Kafka topics partitioned by **`order_id`** (guaranteeing all events for the same order route to the same consumer partition for low-contention sequential merging).
3. **Materialized View Projection:** The **Order Materializer** consumes Kafka batches, merges each domain sub-document (`header_doc`, `shipments_map[shp_id]`, `payments_map[pay_id]`, `refunds_map[ref_id]`) into DynamoDB using **per-domain version guards**, recomputes `derived_status`, and invalidates/updates the user's Redis Page-1 cache entry.
4. **Search Indexing:** A parallel **Search Indexer** (consuming the materialized change stream / DynamoDB Streams so it receives already-merged order state!) extracts compact searchable fields and bulk-indexes them into OpenSearch every 1–2 seconds with `_routing=user_id`.
5. **Cold Archival:** A nightly compaction job exports orders older than 18 months from DynamoDB to **S3 Iceberg/Parquet**, writes lightweight pointers to `order_archive_manifest`, and lets DynamoDB TTL expire the hot copy cleanly.

### Read & Search Path Walkthrough
1. **Chronological Browse (`GET /v1/orders`):** The Read Service checks Redis for Page-1 (`user_id` + RYOW overlay). On cache miss or deeper pages, it queries DynamoDB Hot (`PK = USER#{user_id}`, `SK < cursor`, `LIMIT 20`). If the user scrolls past 18 months, the cursor seamlessly switches to `order_archive_manifest` and hydrates details from S3 Parquet only when opened.
2. **Full-Text Search (`GET /v1/orders/search?q=diapers`):** The Search Service routes the query to the **single OpenSearch shard** owning `user_id`, returning top 20 matching `order_id`s plus facet counts in `< 40ms`. It then issues a single `BatchGetItem` to DynamoDB Hot (or S3 Manifest for warm hits) to hydrate live status, prices, and thumbnails before returning.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline CQRS pipeline looks clean on a whiteboard, yet five hard production walls break naive implementations at 50B-order scale. Let's solve each one systematically.

---

### Deep Dive 1: CQRS Read/Write Decoupling & 3-Tier Storage Lifecycle (50B+ Omnichannel Orders)

#### The Bottleneck & Failure Scenario
Storing 50B omnichannel orders (including high-frequency $4 Walmart grocery POS receipts) in a single hot database fails both economically and operationally. At 4 KB/order, 50B rows consume **200 TB raw** (~600 TB replicated across 3 AZs), costing millions per year in SSD storage and provisioned capacity even though **94% of reads target the last 18 months**. Conversely, moving older orders straight to an unindexed data lake (e.g., running Athena/Trino scans over S3 per user click) causes 5–15 second latencies and explodes S3 scan costs under 5,000 archive QPS.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Runtime Fan-Out to Write Microservices** | Zero replication lag; no duplicate storage. | 1.2M+ internal RPCs/s; terrible `p99`; browsing spikes can DDoS Checkout DBs. | Early MVPs (<1K QPS). |
| **B. All 50B Orders in Hot DynamoDB/Cassandra** | Uniform `< 30ms` reads across all 10 years. | Prohibitive SSD cost (~$150K+/mo raw storage + index overhead) for 38B cold rows. | Small corpuses (<5 TB). |
| **C. Hot NoSQL (0–18m) + Compact Manifest + S3 Parquet (18m–10y)** | >80% storage cost reduction; `< 50ms` hot reads; `< 800ms` deterministic cold lookups via byte-range S3 reads (zero full scans). | Requires seamless multi-tier cursor stitching and archival verification before TTL expiry. | **Chosen Approach** (Amazon/Walmart scale). |

#### Concrete Mechanics
1. **Verified Archive-Before-Evict:** Never rely blindly on a naive 18-month TTL on the hot table! A Spark/Flink **Archiver Job** scans monthly partitions older than 18 months (and strictly excluding orders with open disputes/returns), writes sorted Zstd Parquet files to S3 partitioned by `(year, month, hash(user_id) % 256)`, records the exact `(s3_uri, row_group_idx)` in `order_archive_manifest`, verifies row-count & checksum parity, and *only then* stamps `expire_at_ttl = NOW() + 7 days` on the DynamoDB hot items.
2. **Seamless Cross-Tier Pagination Cursor:** The opaque base64 cursor encodes `{ tier: "HOT" | "COLD", last_ts, last_order_id }`. When a user paginates past their last hot item, the Read Service transparently pivots `tier` to `"COLD"` and continues reading lightweight order summaries straight from `order_archive_manifest` (`< 30ms`).
3. **Sub-Second Cold Detail Hydration:** Only when a user clicks an old 2021 order for full line-item/tax receipt detail does the service read the specific Parquet **Footer + Target Row Group** via S3 `Range: bytes=start-end` GET, decompressing ~256 KB instead of scanning gigabytes—and caching the hydrated receipt in Redis for 24h (users downloading tax receipts often click Print/PDF repeatedly).

```text
[GET /v1/orders?year=2021] ---> [Order History Read Service]
                                      |
             +------------------------+------------------------+
             | (0-18 mo: HOT)         | (18m-10y: COLD List)   | (Cold Detail)
             v                        v                        v
   +-------------------+   +----------------------+   +--------------------+
   | DynamoDB Hot MV   |   | DynamoDB Archive     |   | S3 Parquet Byte-   |
   | (Full 4KB doc)    |   | Manifest (150B/row)  |-->| Range Read (1 RG)  |
   | p99 < 40ms        |   | p99 < 35ms           |   | p99 < 500ms        |
   +-------------------+   +----------------------+   +--------------------+
```

---

### Deep Dive 2: Solving Read-Your-Own-Writes (RYOW) Right After Checkout

#### The Bottleneck & Failure Scenario
A shopper clicks **"Place Order"** at `t = 0ms`. Checkout commits to the Order DB and redirects the browser at `t = 120ms` to `/my-orders`. Meanwhile, Debezium CDC -> Kafka -> Order Materializer -> DynamoDB has a normal async lag of `300ms` (or `5–10 seconds` during a Black Friday burst). The shopper lands on `/my-orders` and sees **nothing**. Thinking the payment failed, they click "Buy" again—causing duplicate orders, double charges, and expensive CS escalations.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous Dual-Write from Checkout to Read DB** | Immediate consistency when both succeed. | Violates CQRS isolation: if Read DB hiccups, Checkout fails or slows down; partial failure leaves permanent divergence. | Avoid on critical Checkout path. |
| **B. Always Route User Reads to Write DB for 60s** | Guaranteed fresh state from truth. | Leaks browsing/refresh load back onto transactional Order DB during peak sales; write DB lacks pre-joined read schema. | Low-volume admin tools only. |
| **C. Hybrid: Checkout RYOW Overlay (Redis) + `min_version` Sticky Fallback** | **Zero** added failure coupling to Checkout; instant `< 10ms` visibility on redirect; falls back to Write DB *only* on rare Redis miss + lag. | Slightly more read-path merge logic (deduplicate overlay against Hot MV by `order_id` + `version`). | **Chosen Approach** (High-availability e-commerce). |

#### Concrete Mechanics
1. **Best-Effort Async-Safe Checkout Overlay:** When Checkout completes `POST /orders`, it returns a signed, short-lived **`ryow_token`** (stored in an HttpOnly cookie or response header) containing `{ order_id, user_id, min_ver: 1, exp: now + 60s }`, and fires a **best-effort, non-blocking 15ms timeout write** of the compact order summary into the **Redis RYOW Overlay** (`ryow:{user_id}:{order_id}`, TTL 60s). If Redis times out, Checkout still succeeds 100%!
2. **Read-Path Freshness Gate:** When `GET /v1/orders` arrives with `ryow_token`:
   - Step A: Fetch Page-1 from **DynamoDB Hot MV**. Check if `order_id` is present with `projection_ver >= min_ver`. If yes, async CQRS already caught up (true >85% of the time)—return immediately and clear the token!
   - Step B (CQRS still lagging): Fetch `ryow:{user_id}:{order_id}` from **Redis RYOW Overlay** and **stitch/deduplicate** it at the top of the DynamoDB result list.
   - Step C (Rare double-miss: CQRS lagging AND Redis write dropped/evicted): Perform a **strictly rate-limited, single-order fallback RPC** (`GET /internal/orders/{order_id}`) to the Order Write Service (guarded by a circuit breaker!), merge that single order into the response, and backfill Redis.
3. **Works for Mutations Too:** The exact same `min_version` token pattern works when a user clicks **"Cancel Order"** or **"Request Return"**—preventing the infuriating UX bug where refreshing the page reverts status from `CANCELED` back to `PROCESSING`.

```text
Shopper       Checkout Svc      Redis RYOW      Kafka+Mat.      DynamoDB Hot
  |                |                |               |                 |
  |--Place Order-->|                |               |                 |
  |                |--Commit DB + Outbox----------->| (Async ~300ms)  |
  |                |--Best-effort (15ms)----------->|                 |
  |                |  SET ryow:u:o (TTL 60s)        |                 |
  |<--201 + token--|                |               |                 |
  |                                 |               |                 |
  |--GET /orders (token: o, v>=1)---+---------------+---------------->|
  |   [Read Svc checks Hot MV: o not yet present!]  |                 |
  |   [Reads Redis RYOW -> hits! Stitches o @ top]  |                 |
  |<--200 OK (o visible instantly!)-+               |--Upsert o (v1)->|
```

---

### Deep Dive 3: Idempotent Out-of-Order Multi-Service Event Merging

#### The Bottleneck & Failure Scenario
An online order's lifecycle spans **5+ independent microservices** writing to Kafka simultaneously without a global clock:
- **Out-of-order across domains:** A fast warehouse automation scanner emits `ShipmentCreated` (or `PaymentCaptured`) **200ms before** `OrderPlaced` finishes its Outbox relay.
- **Out-of-order within a domain:** Kafka retries or multi-broker failovers deliver `ShipmentShipped (v2)` *after* `ShipmentDelivered (v3)` has already been projected.
- **Duplicate deliveries:** Consumer group rebalances replay the last 500 messages.
If the Materializer blindly overwrites the DynamoDB document (`PutItem`), an older event wipes out `DELIVERED` back to `SHIPPED`, or a `PartialRefund` overwrites the `shipments_map`!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Full-Document Overwrite (`PutItem`)** | Trivial Materializer code. | Lost updates across domains; out-of-order events corrupt status; unsafe under concurrency. | Never in multi-service CQRS. |
| **B. Centralized Re-Fetch on Every Event (Query all 6 Write DBs)** | Always builds complete view. | Re-introduces massive load onto Write DBs (18K EPS × 6 DBs = 108K QPS!) and breaks write isolation. | Low-TPS internal backoffice tools. |
| **C. Domain-Partitioned Partial Merge + Per-Entity Monotonic Version Guards + Stub Creation** | 100% idempotent; handles out-of-order & early child events cleanly; zero Write-DB readbacks; single atomic DB op. | Requires deterministic `derived_status` reducer and per-source version tracking. | **Chosen Approach** (Production CQRS gold standard). |

#### Concrete Mechanics
1. **Strict Domain Ownership Inside One Document:** Partition the DynamoDB item into disjoint sub-maps owned exclusively by one upstream service: `header_doc` (Order Service), `shipments_map[shp_id]` (Fulfillment), `payments_map[pay_id]` (Payments), `refunds_map[ref_id]` (Returns). **No two services ever write to the same sub-path**, eliminating cross-service merge conflicts completely.
2. **Per-Entity Monotonic Version Guard (Conditional Update):** Every upstream aggregate stamps a strictly monotonic `entity_version` (from its own ACID DB sequence/row version—never wall-clock timestamps, which suffer clock skew!). The Materializer executes an atomic DynamoDB `UpdateItem` with a conditional check:
   ```text
   UPDATE order_history_hot
   SET shipments_map.#shp = :new_shp_doc,
       projection_ver     = if_not_exists(projection_ver, :zero) + :one
   WHERE PK = :pk AND SK = :sk
     AND (attribute_not_exists(shipments_map.#shp)
          OR shipments_map.#shp.ver < :incoming_ver)
   ```
   If a stale `ShipmentShipped (ver=2)` arrives after `ShipmentDelivered (ver=3)`—or a duplicate `ver=3` replays—the condition evaluates to `FALSE` (`ConditionalCheckFailedException`), which the Materializer treats as a **clean, idempotent no-op** and commits the Kafka offset!
3. **Handling Early-Arriving Child Events (Stub/Shell Creation):** What if `ShipmentCreated` arrives before `OrderPlaced`? Because `order_id`, `user_id`, and `order_ts_ms` are mandatory on every canonical envelope, the Materializer creates a **skeleton item** (`header_present = false`, `shipments_map = { shp_01: ... }`). The Read Service filters or gracefully renders skeleton items until `OrderPlaced` lands moments later and populates `header_doc` without touching `shipments_map`.
4. **Deterministic Status Reducer:** Rather than trusting any single service to set a top-level `status` string, the Materializer recomputes `derived_status` as a pure function of `(header_doc, shipments_map, refunds_map)`—e.g., if 1 of 2 shipments is `DELIVERED` and 1 is `IN_TRANSIT`, `derived_status = PARTIALLY_DELIVERED`; if total refunded minor units equals captured minor units, `FULLY_REFUNDED`.

```text
Kafka Partition (key = order_id)
  Event A: [FULFILL, shp_01, v=3, DELIVERED]   --> Applied (shp_01.ver=3)
  Event B: [FULFILL, shp_01, v=2, SHIPPED]     --> v=2 < 3 -> IGNORED
  Event C: [RETURNS, ref_01, v=1, PART_REFUND] --> Applied (disjoint map)
  Event D: [ORDER,   hdr,    v=1, PLACED]      --> Fills header_doc stub
                                                   Recomputes status
```

---

### Deep Dive 4: Full-Text Search Over 50B Orders (Items, Brands, Receipts & Facets)

#### The Bottleneck & Failure Scenario
Unlike global catalog search (searching 500M shared products), **Order History Search is strictly tenant-scoped**: User A only ever searches User A's ~100–500 orders out of 50 billion! If you scatter every search query (`30K peak QPS`) across a 500-shard OpenSearch cluster, you generate **15 million shard queries/sec**, collapsing cluster CPU. Worse, keeping 10 years of 50B orders in hot SSD Lucene shards is financially absurd.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. DynamoDB `FilterExpression` Scan on User's Orders** | No search cluster to operate. | Only viable for users with <50 orders; no tokenization, stemming, typo-tolerance, or brand/SKU fuzzy search; explodes RCUs on heavy users. | Tiny toy apps. |
| **B. Unrouted Global OpenSearch Index (Default `_id` Routing)** | Even shard distribution. | Every query fans out to ALL shards (15M shard QPS!); catastrophic tail latency. | Global catalog search, not per-user history. |
| **C. User-Routed OpenSearch (`_routing=user_id`) + Hot/Warm Tiering + DynamoDB Hydration** | Every query hits **1 shard** (500x less fan-out!); `< 40ms` search latency; compact 1.2 KB docs cut RAM/disk by 70%; S3-backed Warm tier covers years 2–5 cheaply. | Extreme B2B whale accounts can create hot shards (mitigated via dedicated whale index / salted routing). | **Chosen Approach** (Amazon/Walmart scale). |

#### Concrete Mechanics
1. **Single-Shard Pruning via `_routing=user_id`:** Every OpenSearch index request and search query sets `_routing = user_id` (alongside a mandatory `term` filter `{ "user_id": "<jwt_uid>" }`). Instead of hitting 500 shards, each of our 30K QPS queries touches **exactly one primary/replica shard**.
2. **Source of Index Writes = Materialized View Change Stream:** Never index directly from raw domain Kafka topics (which would force OpenSearch to do complex partial script merges under out-of-order events—an OpenSearch anti-pattern that causes version conflicts and Lucene segment thrashing). Instead, stream merged documents from **DynamoDB Streams** (or the Materializer's compacted output topic) into the **Search Indexer**, which emits clean, full-doc bulk upserts (`1,000 docs / bulk call` every 1–2s).
3. **Time-Bucketed Hot / Warm / Cold Search Strategy:**
   - **Hot Tier (0–24 Months, SSD):** Active monthly/quarterly time-based indices (`orders-search-2026-q4`) behind a read alias `orders-search-hot`. Covers ~96% of all user searches in `< 120ms` p99.
   - **Warm Tier (Years 2–5, OpenSearch UltraWarm / Frozen S3-backed):** Older indices are force-merged into read-only Lucene segments and migrated to S3-backed warm nodes (`orders-search-warm`). Searched only when the user selects *"Older Orders (2021–2024)"* or clicks *"Search older history"* when Hot returns 0 hits.
   - **Years 5–10:** Scanned on demand via targeted Parquet predicate pushdown only if the user explicitly filters a historical year (rare `< 0.5%` of searches).
4. **Search-Relevant Analyzers:** Apply edge n-grams + English stemmer + retail synonym maps (`"usb-c" == "type c"`, `"tv" == "television"`) on `items_text`, while keeping `skus` and `receipt_barcode` as exact `keyword` fields for instant barcode/SKU scans.

```text
[GET /v1/orders/search?q=anker&year=2025]
       |
       v
[Order Search Service] --(_routing=usr_44019)--> [OpenSearch: 1 Shard Only!]
       |                                          - Top 20 order_ids + facets
       |  (BatchGetItem: 20 keys)                 - Warm S3 fallback if >24m
       v
[DynamoDB Hot MV / Archive Manifest]
       |
       +--> Hydrates live derived_status, prices, thumbnails (< 180ms p99)
```

---

### Deep Dive 5: Zero-Downtime Projection Rebuilds & Historical Backfills

#### The Bottleneck & Failure Scenario
Six months after launch, Product asks to add a new filterable field—`sustainability_badge` or `fsa_hsa_eligible`—and fix a subtle bug in how split-shipment return totals were calculated across 12B hot orders. In CQRS, materialized views are **disposable derived projections**, yet rebuilding 12B rows in-place while serving **235K live read QPS** will either corrupt live responses, exhaust DynamoDB write capacity (WCU), or stall Kafka consumers with hours of lag.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. In-Place Mutation Script Against Live Table** | No extra storage cost during migration. | Contends with live 235K QPS traffic; partial failures leave mixed v1/v2 schema states; impossible to roll back cleanly. | Tiny tables (<1M rows). |
| **B. Replay All 10 Years of Raw Kafka Events from Offset 0** | Pure event-sourcing theory. | Storing 10 years of uncompressed Kafka logs (~300B events) is impractical; replaying 300B events sequentially takes weeks. | Short-retention streaming topics (<30 days). |
| **C. Blue-Green Shadow Projection + Snapshot Bootstrap + Kafka Offset Catch-Up** | Zero impact on live reads; instant atomic cutover & rollback; validates 100% parity via shadow diffing before traffic switches. | Temporary 2x storage cost during the rebuild window (typically 2–5 days). | **Chosen Approach** (Industry standard for CQRS). |

#### Concrete Mechanics
1. **Provision Shadow Targets (Green):** Spin up `order_history_hot_v2` (DynamoDB) and `orders-search-v2` (OpenSearch) alongside live Blue (`v1`).
2. **Anchor the High-Water Mark (Cutover Offset):** Before starting the bulk snapshot, record the current Kafka consumer offsets (`T0_offsets`) and start a dedicated `Materializer-v2` consumer group from `T0_offsets - 10 min` (overlap margin) writing into `v2`.
3. **Parallel Bulk Snapshot Bootstrap:** Run a distributed **Spark / EMR Backfill Job** reading the write-side DB snapshots (or existing S3 Iceberg golden tables) for the target 18-month window, transforming records with the new `v2` projection code, and bulk-loading into `order_history_hot_v2` using DynamoDB Bulk Import from S3 (zero WCU contention, 10x cheaper than live `PutItem`). Because `v2` uses the exact same **per-domain version guards**, any live Kafka events from `Materializer-v2` that are *newer* than the snapshot automatically win without conflict!
4. **Shadow Read Parity & Atomic Alias Flip:** Enable 1% dark-launch shadow reads (async compare `v1` vs `v2` responses, logging diffs to metrics). Once diff rate is `0.00%` (excluding intended schema upgrades) and `Materializer-v2` Kafka lag is `< 1s`, atomically flip the Read Service config pointer (`active_table = v2`) and OpenSearch alias (`orders-search-hot -> orders-search-v2`), keeping `v1` warm for 48 hours for instant rollback before decommissioning.

```text
Live Traffic (235K QPS) --> [Read Svc] --> [v1 Blue Table & Alias]
                                | (1% Dark Shadow Diff Check)
                                v
[Write DB Snapshots] --(Spark Bulk)--> [v2 Green Table & Alias]
                                             ^
[Kafka Event Bus] --(From T0 Offset)--> [Materializer-v2]
                                             |
  (When diff == 0 & lag < 1s -> Atomic Pointer/Alias Flip Blue -> Green)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Black Friday Kafka Projection Lag (30s–5m)** | Order statuses freeze; new orders disappear from history. | **RYOW Overlay** keeps post-checkout visible immediately; auto-scale Materializer pods via KEDA on Kafka lag; temporarily pause non-critical Search Indexer backfills to prioritize DynamoDB Hot MV writes. |
| **OpenSearch Cluster Outage / Red State** | Full-text search fails; if coupled, entire My Orders page breaks. | **Strict Bulkhead & Graceful Degradation:** Chronological Order List & Detail (`85%` of traffic) bypass OpenSearch completely and stay **99.99% up**. Search endpoint degrades to a clean banner (*"Search temporarily unavailable—browse recent orders below"*). |
| **DynamoDB Hot Partition (B2B Whale / Bot Scrape)** | Single shard throttles (`ProvisionedThroughputExceeded`), hurting neighbors sharing that physical partition. | Redis Page-1 cache absorbs repetitive polling; **adaptive per-user rate limiting** at API Gateway; **bucketed partition keys** (`USER#{id}#B{0..N}`) for flagged high-volume accounts. |
| **Poison-Pill Event in Kafka Partition** | One malformed POS receipt blocks all subsequent orders on that partition indefinitely. | Bounded retries (3x with exponential backoff + jitter) -> route to **Dead-Letter Queue (DLQ)** with `order_id` + error stack trace -> alert on-call -> one-click DLQ replay after parser fix. |
| **Multi-Region Outage (e.g., US-East-1 Down)** | Shoppers lose access to delivery tracking & in-store return barcodes. | **DynamoDB Global Tables** (active-active multi-region replication `< 1s`) + cross-region OpenSearch replication (CCR) + S3 Cross-Region Replication (CRR) for Cold Parquet. |

### Resiliency Patterns
- **Bulkhead Isolation by Traffic Class:** Separate worker pools and Kafka topics for **Priority 0** (`OrderPlaced`, `OrderCanceled`, `Delivered`—customer-facing) vs. **Priority 1** (in-store POS batch syncs, historical backfills, catalog thumbnail refreshes). A batch dump of 5M overnight store receipts can never delay a live online checkout projection.
- **Circuit Breakers on RYOW Write-DB Fallback:** Cap the Step-C fallback to the transactional Order Write Service at `< 1%` of checkout QPS via a strict bulkhead + circuit breaker so a total Redis + Kafka outage can **never** cascade into Checkout.
- **Idempotent Replay Safety:** Because every write to DynamoDB uses monotonic per-domain version guards, SREs can safely reset Kafka consumer offsets back 6 hours after an incident without causing duplicate items or stale overwrites.

### Observability, Security & Compliance
- **Golden SLIs & Alerts:**
  - *Freshness:* End-to-end CQRS projection lag (`event.occurred_at_ms` -> `materializer.write_complete_ms`, alert if `p99 > 5s`), RYOW fallback rate (alert if `> 1%`—signals Redis or projection degradation).
  - *Correctness:* DLQ ingress rate (`> 0` pages on-call), shadow-diff mismatch rate, orphan/skeleton orders stuck without `header_doc` for `> 5 min`.
  - *Latency & Cost:* Hot read `p99 < 120ms`, Search `p99 < 180ms`, Cold S3 byte-range read `p99 < 800ms`, OpenSearch shard CPU & JVM GC pause time.
- **Distributed Tracing:** Propagate `trace_id` from Checkout -> Outbox -> Kafka headers -> Materializer -> DynamoDB/OpenSearch to pinpoint whether freshness lag occurred in CDC, Kafka, or indexing.
- **PII & Security:** Never store raw credit card PANs or CVVs (only masked `VISA ****4242` + opaque payment token). Encrypt sensitive shipping addresses and recipient names using **envelope encryption (per-user or per-region KMS keys)** so crypto-shredding and strict RBAC audit logging (mandatory for CS agents viewing customer order histories) work out of the box.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A B2B wholesale buyer or dropshipper places 150,000 orders under one `user_id`. What breaks in DynamoDB and OpenSearch, and how do you fix it?**
> Two walls hit simultaneously: (1) DynamoDB's **10 GB item-collection limit** (if LSI exists) and single-partition throughput ceiling (`1,000 WCU / 3,000 RCU`), and (2) OpenSearch shard skew because `_routing=user_id` pins all 150K docs onto one shard. Fix both via **Time-Bucketed Salting for Flagged Whales**: once a user crosses a threshold (e.g., 5,000 orders), flip a metadata flag (`bucket_strategy = YEAR_MONTH`) so DynamoDB partitions by `USER#{id}#YYYYMM` (scattering reads/writes across months while keeping chronological paging trivial) and route whale accounts into a dedicated **B2B OpenSearch index** routed by `user_id#YYYY` (fanning out only across 1–2 year-shards).

**Q2: A Walmart shopper pays in-store with a physical Visa card without scanning the app, then links that Visa card to their Walmart account 3 days later. How do past in-store receipts appear in their Order History?**
> Store POS ingests every unlinked receipt under a **tokenized payment-instrument key** (`CARD_HASH#{network_token_fingerprint}`) in an unlinked-receipts staging store (90-day retention). When the shopper verifies and links that card in the app, the Account Service emits a `PaymentInstrumentLinked(user_id, card_fingerprint)` event. A lightweight **Receipt Claim Worker** queries the staging store for the last 90 days of matching receipts and emits standard `InStoreReceiptClaimed` events into Kafka, which flow through the exact same CQRS Materializer and Search Indexer seamlessly.

**Q3: How do you satisfy a GDPR/CCPA "Right to Erasure" request when orders live in DynamoDB, OpenSearch, AND immutable S3 Parquet files—while tax law requires keeping financial records for 7 years?**
> Separate **tax/accounting identity** from **personal PII** and use **Crypto-Shredding + Asynchronous Compaction**. Encrypt PII fields (`shipping_address`, `recipient_name`, `phone`) with a **per-user Data Encryption Key (DEK)** stored in a central KMS-backed Key Table. On erasure: (1) immediately delete the user's DEK (instantly rendering PII unreadable across DynamoDB, backups, and S3 Parquet!), (2) hard-delete the user's docs from OpenSearch (`delete_by_query` routed to `user_id`) and Redis, and (3) run a scheduled monthly **Iceberg Delete/Compaction job** on S3 Parquet to physically purge PII columns while retaining anonymized tax/line-item totals for statutory 7-year compliance.

**Q4: Why didn't you just join the live Product Catalog service to render item titles and thumbnails, saving gigabytes of duplicate text in 50B order projections?**
> Two fatal reasons: **correctness** and **availability**. First, marketplace sellers constantly change product titles, bundle quantities, and images—or delete listings entirely. If a customer bought a "12-Pack AA Batteries" in 2023 and the seller later reuses the listing for a "4-Pack," a live catalog join falsifies the legal receipt. Second, joining Catalog at 200K order-read QPS (× 3.5 items = **700K Catalog QPS**) creates a tight runtime dependency that amplifies tail latency and risks breaking Order History during Catalog deploys. We snapshot immutable `title_snapshot`, `price_minor`, and immutable CDN image hashes at purchase time, and only enrich optional live actions (like *"Buy It Again — Currently In Stock for $19.99"*) asynchronously in a non-blocking secondary call.

**Q5: How does the projection accurately track "Buy Online, Return In Store" (BORIS) and partial returns across split shipments without double-counting refunded items?**
> Never compute return eligibility or display totals by decrementing a mutable `qty` integer (which breaks on duplicate events!). Instead, store **append-only item-level ledger maps** inside the projection: `shipments_map[shp_id].items` records `{ line_item_id, qty_shipped }`, and `refunds_map[ref_id].items` records `{ line_item_id, qty_returned, amount_minor, return_channel: "IN_STORE_BORIS" }`. The Materializer's pure reducer sums across unique `ref_id` keys per `line_item_id`, guaranteeing idempotent display math (*"2 of 3 items returned in store — $29.98 refunded"*) regardless of event arrival order.

**Q6: What happens if a user places an order in `us-east-1`, and DNS routes their redirect to `us-west-2` before DynamoDB Global Tables replication (~800ms) finishes?**
> Because our `ryow_token` embeds the originating region (`origin_region: "us-east-1"`), the Read Service in `us-west-2` detects the missing `order_id` in its local DynamoDB replica and performs a targeted cross-region lookup to the `us-east-1` Redis RYOW Overlay (or routes the session's `ryow_token` sticky header at the edge CDN/Global Accelerator back to `us-east-1` for the 60-second post-checkout window). Once Global Tables replicates the projection within ~1 second, all subsequent reads stay strictly local in `us-west-2`.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | **CQRS Read/Write Split:** Transactional Write Microservices -> Outbox/CDC Kafka -> Async Materializer -> Hot NoSQL + Search + Cold S3. |
| **Scale & QPS Math** | **50B+ orders (10 yr, ~200 TB raw)**, **~235K peak read QPS** (85% list/detail, 13% search, 2% archive), **~18K peak lifecycle EPS**. |
| **Hot Storage & Keys** | **DynamoDB/Cassandra** (0–18 mo): `PK = USER#{user_id}`, `SK = TS#{order_ts}#{order_id}`, `GSI1 = ORDER#{order_id}`; keyset pagination. |
| **Cold Archive (3–10 Yr)** | **S3 Iceberg/Parquet (~38 TB Zstd)** + lightweight 150B **Archive Manifest** in DynamoDB -> sub-second S3 byte-range hydration (`< 800ms`). |
| **Full-Text Search** | **OpenSearch** with **`_routing=user_id`** (1-shard query pruning!), compact 1.2 KB docs fed from Materialized Stream, Hot (0–24m) / Warm (2–5y) ILM. |
| **Read-Your-Own-Writes** | Checkout emits signed `ryow_token` (`order_id, min_ver`) + best-effort **Redis RYOW Overlay** (60s TTL) + circuit-broken Write-DB single-order fallback. |
| **Out-of-Order Merging** | Disjoint per-domain sub-maps (`header_doc`, `shipments_map`, `refunds_map`) + **per-entity monotonic version guards** + skeleton stub creation. |
| **Zero-Downtime Rebuilds** | **Blue-Green shadow projection** + Spark bulk snapshot import + Kafka offset catch-up (`T0`) + 1% shadow diff parity check -> atomic alias flip. |
