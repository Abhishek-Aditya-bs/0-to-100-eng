# Design a Real-Time Ad Click Aggregation & Deduplication Analytics Pipeline

> **Target Context:** Stream Analytics & AdTech (Google Ads, Meta Ads, Amazon Ads, Apple Search Ads)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Ad Click Aggregation & Deduplication Pipeline sits at the financial heartbeat of every modern ad network. Whenever a user views an ad (an **impression**) or taps it (a **click**), this pipeline must validate authenticity, strip out accidental double-taps and organized click-farm fraud, aggregate counts and spend across dozens of dimensions in near real time, power sub-second advertiser dashboards and live budget-pacing throttles, and emit penny-accurate billable records for CPC (Cost-Per-Click) and CPM (Cost-Per-Mille) invoicing. Unlike generic web telemetry where losing or double-counting 1% of events is harmless, **every billable ad click is a direct financial transaction**.

Three core architectural tensions make this pipeline uniquely challenging at internet scale:

1. **Sub-Minute Freshness vs. Audit-Grade Financial Accuracy:** Advertisers demand live dashboards and real-time budget pacing within seconds so runaway campaigns stop spending immediately. Yet mobile SDKs routinely flush offline click batches hours later, and sophisticated click-farm fraud rings are only caught via multi-hour graph analysis. Optimizing purely for speed produces wrong bills; waiting for total completeness breaks real-time visibility.
2. **Massive-Scale Deduplication vs. Bounded State Memory:** At **1M+ clicks/sec** (~86B/day), verifying whether a click has already been counted across a 24-hour window requires tracking **~2 TB of active keys**. Synchronous lookups against an external OLTP database collapse under latency and load, while keeping terabytes of keys in pure RAM (Redis) is prohibitively expensive.
3. **Extreme Partition Skew ("Super Bowl" Viral Ads) vs. Parallel Stream Processing:** Traffic across ads follows a brutal power-law distribution. During the Super Bowl, Prime Day, or a viral product launch, a single `ad_id` can absorb 15–25% of global click volume. Naive stream partitioning (`keyBy(ad_id)`) pins hundreds of thousands of events/sec onto a single worker slot, causing catastrophic backpressure, checkpoint timeouts, and cluster-wide stalls.

---

## 2. Requirements & Scope

### Functional Requirements
1. **High-Throughput Event Ingestion:** Ingest global ad impressions and click redirects without ever slowing down the user's browser/app redirect to the advertiser landing page.
2. **Cryptographic Verification & Multi-Tier Deduplication:** Reject forged, tampered, expired, or replayed click URLs at the edge, and deduplicate legitimate duplicate clicks (double-taps, SDK retries, Kafka redelivery) across a configurable attribution window (up to 24 hours).
3. **Real-Time Multi-Dimensional Aggregation:** Compute tumbling/sliding window metrics (`clicks`, `impressions`, `spend_micros`, `CTR`, `top-K ads`) across `1m`, `5m`, `1h`, and `1d` granularities sliced by `advertiser_id`, `campaign_id`, `ad_id`, `country`, and `device_type`.
4. **Live Advertiser Dashboards & Real-Time Budget Pacing:** Serve sub-second analytical queries to advertiser consoles and emit sub-second spend deltas to upstream Ad Servers to prevent campaign budget overspend.
5. **Exact Billing & Reconciliation:** Reconcile provisional real-time streaming aggregates against late-arriving mobile events and offline Invalid Traffic (IVT) fraud audits to produce immutable hourly/daily billing facts.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **1M clicks/sec avg (3M peak)**; **10M impressions/sec avg (25M peak)**. |
| **Latency** | Edge click redirect (`302`): **`< 30ms` p99**; Stream-to-Dashboard freshness: **`< 30s` p99**; Budget pacing signal: **`< 3s` p99**; OLAP query: **`< 500ms` p99**. |
| **Correctness (Top Priority)** | **Exactly-once** billable click accounting; zero double-billing on retries/replays; streaming-vs-finalized billing drift `< 0.5%` (reconciled hourly to `0.00%`). |
| **Availability** | **99.99%** for Edge Click Redirect & Collector (never break user navigation); **99.95%** for Advertiser Analytics Query API. |
| **Durability & Retention** | **RPO = 0** once ACKed to ingestion log (multi-AZ Kafka + S3 Iceberg); 90 days hot OLAP; **7 years** immutable billing/audit archive (MRC / SOX compliance). |
| **Security & Privacy** | Tamper-proof signed click tokens; zero raw PII in analytics/OLAP (salted rotating hashes for user/IP signals); GDPR/CCPA deletion compliance. |

### Out of Scope
- Real-time bidding (RTB) ad auction, targeting, and ad ranking (upstream Ad Server produces signed impression tokens).
- Deep-learning CTR / conversion prediction model training pipelines (downstream consumers of our Iceberg lakehouse).
- External credit card charging, dunning, and ERP invoicing (downstream Billing Engine consumes our finalized hourly spend facts).

---

## 3. Back-of-the-Envelope Estimations

Assume a tier-1 global ad platform (**Google / Meta / Amazon** scale) serving ~10M impressions/sec and ~1M clicks/sec average, with 2.5x–3x spikes during major global events.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Impressions / sec** | ~864B / day avg; 2.5x global event peak | **10M/s avg, 25M/s peak** |
| **Clicks / sec** | ~86.4B / day avg; 3x Super Bowl / sale peak | **1M/s avg, 3M/s peak** |
| **Click Ingress Bandwidth** | 1M/s × 500 B raw (3M/s peak) | **500 MB/s avg, 1.5 GB/s peak** |
| **Impression Ingress BW** | 10M/s × 300 B raw (25M/s peak) | **3 GB/s avg, 7.5 GB/s peak** |
| **Daily Raw Storage** | Clicks (43 TB) + Impressions (259 TB) | **~302 TB/day raw (~60 TB/day Zstd)** |
| **24-Hr Click Dedup State** | 86.4B clicks × 24 B (`16B imp_id + 8B ts`) | **~2.07 TB active state** (~86 GB/hr) |
| **1-Min OLAP Rollup Rows** | 5M active ads × 5 active slices/min = 25M/m | **~417K rows/s (~1.2 TB/day OLAP)** |
| **OLAP Dashboard Read QPS** | 50K active advertiser consoles × 0.3 QPS | **~15K–25K complex OLAP QPS** |

### Architectural Implications
- **No Stream-Stream Join for Click Validation:** Joining a 1M/s click stream against a 10M/s impression stream over a 24-hour window would require **> 250 TB of stateful join memory**! Instead, embedding ad/bid metadata inside a **cryptographically signed `impression_token`** makes click validation stateless (`< 100 us`) and eliminates the join completely.
- **Disk-Backed State + Bloom Filters Are Mandatory:** Storing **~2.1 TB** of 24-hour deduplication keys in pure JVM heap or Redis is cost-prohibitive and causes GC pauses. We must use **Apache Flink with embedded RocksDB on local NVMe SSDs**, shielded by in-memory **Bloom filters** so 99% of unique first-time clicks avoid disk I/O.
- **Pre-Aggregate Before OLAP & Separate Raw Lakehouse:** Querying 86B raw click rows/day interactively is impossible at `< 500ms`. Flink must pre-aggregate into 1-minute columnar rollups in **ClickHouse / Apache Pinot** (90-day hot window), while raw events stream directly to **S3 Apache Iceberg** for cheap compression, offline ML fraud detection, and authoritative hourly billing reconciliation.

---

## 4. Core Entities, Event Contracts & Data Model

In high-throughput streaming systems, we separate the **Control Plane** (low-volume campaign metadata, signing keys, fraud rules) from the **Data Plane** (high-velocity immutable event streams, stateful rollups, and columnar OLAP).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Durable Ingestion Bus** | **Apache Kafka** (Regional clusters + Tiered Storage) | Linear horizontal partitioning for 3.5+ GB/s ingress, multi-AZ durability, decoupled consumer groups (OLAP, Pacing, Lakehouse), replayability. |
| **Stateful Stream Processing** | **Apache Flink + RocksDB (NVMe) + S3 Checkpoints** | True event-time watermarking, Chandy-Lamporte exactly-once checkpoints, multi-TB embedded state with Bloom filters & background TTL compaction. |
| **Real-Time Advertiser OLAP** | **ClickHouse** (`ReplacingMergeTree`) or **Apache Pinot** (Upsert) | Sub-second multi-dimensional `GROUP BY` over billions of pre-aggregated rollup rows; deterministic idempotent upserts for late/reconciled updates. |
| **Immutable Lakehouse & Audit** | **Apache Iceberg on S3/GCS** (Parquet + Zstd) | ACID table snapshots, time-travel auditability, partition pruning, cheap 7-year retention, unified engine for hourly billing reconciliation & offline ML. |
| **Budget Pacing & Fraud Lists** | **Redis Cluster / Aerospike** | Sub-millisecond atomic counters (`INCRBY`) for live campaign spend pacing and hot IP/device blocklists pushed from stream fraud detectors. |

### Concrete Schemas & Token Structure

#### 1. Compact Cryptographic `impression_token` (Embedded in Ad URL)
```text
+----+--------+-------+---------+-----------+--------+------+----------+
|Ver | imp_id | ad_id | camp_id | bid_micros| exp_ts |key_id| HMAC-256 |
|1 B | 16 B   | 8 B   | 8 B     | 8 B       | 4 B    | 2 B  | 16 B*    |
+----+--------+-------+---------+-----------+--------+------+----------+
*Truncated 128-bit HMAC-SHA256 (URL-safe Base64 -> ~84 chars total).
Includes pub_id + salted user_sig_hash in MAC to stop cross-user replay.
```

#### 2. Real-Time OLAP Rollup Table (ClickHouse `ReplacingMergeTree`)
```sql
CREATE TABLE ad_metrics_1m (
    bucket_ts       DateTime('UTC'),        -- Truncated to 1-minute boundary
    advertiser_id   UInt64,                 -- Primary tenant isolation key
    campaign_id     UInt64,
    ad_id           UInt64,
    country         LowCardinality(String),
    device_type     LowCardinality(String), -- IOS | ANDROID | WEB
    impressions     UInt64,
    valid_clicks    UInt64,
    invalid_clicks  UInt64,                 -- Filtered bots/dups (transparency)
    spend_micros    UInt64,                 -- Integer 10^-6 USD (never FLOAT!)
    unique_users    AggregateFunction(uniqHLL12, UInt64), -- Mergeable HLL sketch
    is_final        UInt8,                  -- 0 = streaming provisional, 1 = reconciled
    emit_version    UInt64                  -- Monotonic watermark/batch version
)
ENGINE = ReplacingMergeTree(emit_version)
PARTITION BY toYYYYMMDD(bucket_ts)
ORDER BY (advertiser_id, campaign_id, ad_id, bucket_ts, country, device_type);
```
> **Why `spend_micros` (`UInt64`) + `ReplacingMergeTree(emit_version)`:** Storing money in integer micro-dollars (`$0.000001`) eliminates floating-point rounding drift across billions of clicks. Keying on the full dimension tuple with a monotonic `emit_version` ensures both Flink checkpoint replays and hourly batch backfills cleanly overwrite prior provisional values without double-counting.

#### 3. Authoritative Hourly Billing Fact Table (Apache Iceberg / Billing DB)
```sql
CREATE TABLE billing_hourly_facts (
    hour_bucket_utc TIMESTAMP,
    advertiser_id   BIGINT,
    campaign_id     BIGINT,
    ad_id           BIGINT,
    billable_clicks BIGINT,
    billable_imps   BIGINT,
    spend_micros    BIGINT,
    ivt_clawback_micros BIGINT, -- Retroactive Tier-3 fraud credits
    reconcile_run_id STRING,    -- Lineage back to exact Iceberg snapshot
    sealed_at       TIMESTAMP
) PARTITIONED BY (days(hour_bucket_utc), bucket(64, advertiser_id));
```

---

## 5. API & System Interface Contract

### 1. Edge Click Redirect & Tracking Endpoint (Data Plane — Public Edge)
```http
GET /c?t=AQF9xK2..._hmac_token&r=https%3A%2F%2Fshop.example.com%2Fshoe
User-Agent: Mozilla/5.0 ...
X-Forwarded-For: 203.0.113.42
```
**Response (`302 Found`, `< 30ms` p99):**
```http
HTTP/1.1 302 Found
Location: https://shop.example.com/shoe?gclid=AQF9xK2...
Cache-Control: no-store, private
```
*Behavior:* The Edge Collector validates the HMAC signature and expiry in memory, emits a `ClickEvent` asynchronously to its local memory/disk batch buffer (flushed to Kafka every 50–100ms), and **immediately** returns the `302` redirect. Even if HMAC fails (potential fraud), the collector still redirects legitimate-looking users or drops bots per policy while tagging `edge_status = INVALID_SIG` to a sampled forensics topic—never failing open into billing.

### 2. Mobile SDK Offline Event Batch Ingest (Late-Arriving Clicks & Impressions)
```http
POST /v1/events/batch
X-Batch-Id: batch_ios_99812a
Content-Encoding: zstd
```
**Request (Protobuf/JSON):**
```json
{
  "sdk_version": "4.12.0",
  "client_sent_at_ms": 1797761000000,
  "events": [
    {
      "event_type": "CLICK",
      "impression_token": "AQF9xK2...",
      "client_event_ts_ms": 1797746600000
    }
  ]
}
```
*Returns `202 Accepted` once persisted to regional Kafka. `client_event_ts_ms` is validated against `impression_token.issued_at` and `server_ingest_ts` to prevent client clock spoofing.*

### 3. Advertiser Real-Time Analytics Query API
```http
POST /v1/analytics/reports/query
Authorization: Bearer <advertiser_jwt>
```
**Request:**
```json
{
  "advertiser_id": 884210,
  "time_range": { "start": "2026-12-20T00:00:00Z", "end": "2026-12-20T12:00:00Z" },
  "granularity": "5m",
  "group_by": ["campaign_id", "country"],
  "metrics": ["impressions", "valid_clicks", "ctr", "spend_micros", "unique_users"],
  "include_provisional": true
}
```
**Response (`200 OK`, `< 500ms` p99):**
```json
{
  "finalized_watermark": "2026-12-20T11:00:00Z",
  "streaming_watermark": "2026-12-20T11:59:35Z",
  "rows": [
    {
      "bucket": "2026-12-20T11:55:00Z",
      "campaign_id": 55102,
      "country": "US",
      "impressions": 412900,
      "valid_clicks": 8258,
      "ctr": 0.02,
      "spend_micros": 12387000000,
      "unique_users": 7940,
      "status": "PROVISIONAL"
    }
  ]
}
```

### 4. Real-Time Top-K Campaigns Endpoint
```http
GET /v1/analytics/top-ads?advertiser_id=884210&window=5m&metric=valid_clicks&k=20
```
*Served directly from ClickHouse/Pinot `ORDER BY sum(valid_clicks) DESC LIMIT 20` over the hot 5-minute materialized view (`< 100ms` p99).*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture uses a **Unified Kappa-First + Lakehouse Reconciliation** design: one real-time Flink pipeline delivers sub-30s dashboards and sub-3s budget pacing, while raw events flow untouched into an immutable S3 Iceberg lakehouse for exact hourly billing reconciliation and retroactive ML fraud detection.

```text
 [Ad Server] --(Signs imp_token)--> [Web / Mobile Clients]
                                              |
                            (Click / Imp HTTP + SDK Batch)
                                              v
                       +-------------------------------+
                       |  Edge Click / Imp Collectors  |
                       |  (HMAC Verify, 302, Batcher)  |
                       +---------------+---------------+
                                       |
            +--------------------------+-------------------------+
            v                                                    v
  +--------------------+                               +--------------------+
  | Kafka: clicks.raw  |                               | Kafka: imps.raw    |
  | (Keyed by imp_id)  |                               | (Keyed by ad_salt) |
  +----+----------+----+                               +----+----------+----+
       |          |                                         |          |
       |          +---------------+       +-----------------+          |
       v                          v       v                            v
+-----------------------+  +------------------------+  +--------------------+
| Flink Real-Time Click |  | Iceberg Lakehouse Sink |  | Flink Imp Counter  |
| 1. Dedup (RocksDB+Blm)|  | (Raw S3 Parquet Store) |  | (2-Stage Rollup)   |
| 2. Tier-2 Velocity IVT|  +-----------+------------+  +---------+----------+
| 3. 2-Stage Skew Rollup|              |                         |
+----+-------------+----+              v                         |
     |             |       +------------------------+            |
     | (1s delta)  |(1m)   | Hourly Batch Reconciler|            |
     v             |       | + Tier-3 Offline ML IVT|            |
+--------------+   |       | (Shared SQL/Beam Logic)|            |
| Redis Pacing |   |       +----+--------------+----+            |
| (Budget Cap) |   |            |              |                 |
+------+-------+   |(Upsert v=0)| (Upsert v=1) | (Sealed Truth)  |
       |           v            v              v                 |
       |    +--------------------------+  +------------------+   |
       |    | ClickHouse / Pinot OLAP  |  | Billing Ledger DB|   |
       |    |(ReplacingMergeTree/Upsrt)|  | (CPC/CPM Invoice)|   |
       |    +-------------+------------+  +------------------+   |
       v                  |                                      |
 [Ad Servers]      [Analytics API] <---(Imp Rollups Upserted)----+
```

### Write / Ingestion Path Walkthrough
1. **Impression Signing:** When an upstream Ad Server wins an auction, it mints a UUIDv7 `imp_id`, packs `(imp_id, ad_id, camp_id, bid_micros, exp_ts, pub_id)` into an `impression_token`, signs it with a rotating KMS-managed HMAC-SHA256 key, and returns the ad creative with that token embedded in the click URL.
2. **Edge Validation & Non-Blocking Redirect:** When the user taps the ad, the closest PoP **Edge Collector** verifies the HMAC signature and expiration timestamp in memory (`< 100 us`), immediately returns `302 Found` to the user, and appends the validated click into a local memory/disk batch buffer flushed asynchronously to regional **Kafka (`clicks.raw`)**, partitioned by `imp_id`.
3. **Real-Time Deduplication & Pacing:** **Flink** consumes `clicks.raw`, checks RocksDB state (shielded by Bloom filters) to drop duplicate `imp_id`s, applies Tier-2 streaming velocity filters (e.g., >10 clicks/min from one device), emits sub-second spend deltas to **Redis Budget Pacing** so Ad Servers pause exhausted campaigns, and computes 1-minute salted rollups.
4. **Idempotent OLAP Upsert:** Flink writes complete 1-minute rollup snapshots (`is_final = 0`) into **ClickHouse / Pinot** (`ReplacingMergeTree`). Simultaneously, a lightweight **Flink Impression Counter** rolls up `imps.raw` independently—no cross-stream join required.
5. **Lakehouse Archive & Hourly Reconciliation:** In parallel, a dedicated sink archives raw clicks and impressions into **Apache Iceberg on S3**. Every hour (after the late-event watermark passes and offline Tier-3 ML fraud jobs run), the **Batch Reconciler** computes exact billable totals, commits them to the **Billing Ledger DB**, and backfills authoritative rows (`is_final = 1`, higher `emit_version`) into ClickHouse/Pinot.

### Read / Query Path Walkthrough
1. An advertiser opens their dashboard and queries `POST /v1/analytics/reports/query` for today's campaign performance.
2. The **Analytics Query Service** validates tenant authorization (`advertiser_id` from JWT), checks a short-TTL query cache (5–10s for identical live refreshes), and translates the request into a single ClickHouse/Pinot SQL query using `FINAL` / `argMax(..., emit_version)` semantics.
3. ClickHouse seamlessly merges **finalized** hourly partitions (`is_final = 1`) with the latest **provisional** 1-minute streaming buckets (`is_final = 0`), aggregates `uniqHLL12` sketches for reach, computes `CTR = sum(valid_clicks) / sum(impressions)`, and returns in `< 500ms` alongside explicit `finalized_watermark` and `streaming_watermark` timestamps.

---

## 7. Deep Dives & Architectural Trade-Offs

Our baseline cleanly handles steady-state ingestion. Now let's solve the five hardest real-world failure modes that separate toy streaming pipelines from Google/Meta-grade AdTech infrastructure.

---

### Deep Dive 1: Cryptographic `impression_token` Signing & Defeating Replay / Click-Farm Fraud

#### The Bottleneck & Failure Scenario
Ad networks are under relentless adversarial attack. Without strong cryptographic provenance, malicious publishers and competitors attack in three ways:
1. **Click Synthesis & URL Tampering:** Attackers invent random `click_id` UUIDs or edit `bid_micros` / `ad_id` query params to inflate publisher payouts or drain a rival's ad budget.
2. **Replay Storms:** A bot captures one genuine click URL and fires `curl` 50,000 times from a residential proxy botnet.
3. **Click-Farm & Device Spoofing:** Real humans or headless browsers click ads continuously on legitimate-looking impressions.

Checking every incoming click against a central "Served Impressions DB" (10M writes/sec + 1M reads/sec) would be astronomically expensive and add unacceptable latency to every click.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Server-Side Impression Lookup DB (Redis/Cassandra)** | Exact proof that impression existed; easy to mark "consumed" atomically. | 10M writes/s + 24h TTL = **> 250 TB hot storage**; massive network hop on every click; single point of failure. | Tiny ad networks (<10K imps/s). |
| **B. Unsigned Client UUID + Post-Hoc Heuristics** | Zero CPU overhead at edge. | Trivially forged; attackers fabricate infinite unique `click_id`s that bypass deduplication completely. | Never in production AdTech. |
| **C. Stateless HMAC-SHA256 Signed `impression_token` + 3-Tier IVT Pipeline** | Zero DB lookup at edge (`< 100 us`); unforgeable `imp_id` & `bid_micros`; bounds dedup window via signed `exp_ts`; catches both naive bots and complex rings. | Requires KMS key rotation infrastructure; cannot detect multi-impression click farms at the edge alone (handled in Tier 2/3). | **Chosen Approach** (Google `gclid` / Meta / Amazon standard). |

#### Concrete Mechanics
1. **Stateless Edge Verification:** The Ad Server signs `(ver, imp_id, ad_id, camp_id, bid_micros, exp_ts, pub_id, user_sig_hash)` using `HMAC-SHA256(payload, secret[key_id])`. Signing keys rotate every 24 hours via the Control Plane (keeping the last 3 keys active in Collector RAM so tokens remain verifiable throughout their 24h TTL). If an attacker mutates *even one bit* of `imp_id` or `bid_micros`, the HMAC check fails instantaneously.
2. **Binding to Impression Uniqueness:** Because the attacker cannot forge a valid new `imp_id`, replaying a real captured click URL 50,000 times always submits the **exact same `imp_id`**—which Tier-2 Flink deduplication collapses down to **1 click**!
3. **Three-Tier Invalid Traffic (IVT) Defense:**

```text
[Incoming Click]
       |
       v
+------------------------------------------------------------------------+
| TIER 1: Edge Collector (< 1ms, Stateless)                              |
| - Verify HMAC-SHA256 + key_id + exp_ts (reject forged/expired tokens)  |
| - Check known datacenter IP / bot UA bloom list (IAB Spiders & Bots)   |
+-----------------------------------+------------------------------------+
                                    | (Passes -> Kafka clicks.raw)
                                    v
+------------------------------------------------------------------------+
| TIER 2: Flink Streaming (< 5s, Stateful)                               |
| - Exact imp_id dedup (24h RocksDB window) -> drops replays/double-taps |
| - Sliding velocity checks: >N clicks/min per (user_sig, IP, pub_id)    |
| - Sub-200ms impossible click-after-impression timing filter            |
+-----------------------------------+------------------------------------+
                                    | (Raw archive -> S3 Iceberg)
                                    v
+------------------------------------------------------------------------+
| TIER 3: Offline ML Fraud Graph (Hourly/Daily Batch)                    |
| - Graph clustering across IP subnets, device fingerprints, low-CVR     |
|   publisher farms -> emits retroactive IVT clawback credits to Billing |
+------------------------------------------------------------------------+
```

---

### Deep Dive 2: Real-Time Deduplication at 1M+ Clicks/Sec (RocksDB + Bloom Filter + TTL)

#### The Bottleneck & Failure Scenario
Even after Edge HMAC checks stop forged tokens, legitimate retries happen constantly: impatient users double-tap mobile banners, flaky LTE connections cause SDK batch retries, and Kafka operates with at-least-once delivery during broker failovers. We must deduplicate **1M–3M clicks/sec** over a **24-hour window** (~86.4B keys = **~2.1 TB of state**).
- Putting 2.1 TB in JVM Heap triggers multi-minute stop-the-world GC pauses.
- Calling an external Redis/Aerospike cluster at 3M ops/sec adds network RTT, breaks Flink's transactional checkpoint consistency (side-effect drift on crash), and costs >$100K/month in RAM.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. External Redis Cluster** | Simple stateless stream workers. | 2.1 TB RAM + replicas (~6 TB total) is hugely expensive; external state isn't aligned with Flink checkpoints (crash = partial dedup loss!). | Small windows (<10 min) or low QPS (<50K/s). |
| **B. Pure Probabilistic Bloom / Cuckoo Filter** | Tiny RAM footprint (~100 GB for 86B keys at 1% FP). | **False positives silently drop legitimate billable clicks!** Unacceptable financial revenue loss (1% of $10B ad revenue = $100M lost!). | Approximate analytics only, never billing. |
| **C. Flink Embedded RocksDB (NVMe) + Per-SSTable Bloom Filters + TTL Compaction** | Exact deduplication (zero false drops!); state aligned with Chandy-Lamporte checkpoints; Bloom filters avoid 99% of SSD reads; cheap NVMe storage. | Requires tuning RocksDB write buffers, compaction threads, and incremental checkpoints. | **Chosen Approach** (Industry standard at Meta/Alibaba/Uber). |

#### Concrete Mechanics
1. **Keying & Exact State Entry:** Partition `clicks.raw` by `imp_id`. Inside Flink's `KeyedProcessFunction`, each key holds a tiny `ValueState<Long>` (`first_click_ts`, 8 bytes). Because `imp_id` is a **UUIDv7** (time-ordered prefix + random suffix), recent keys cluster chronologically in RocksDB's LSM-tree levels, dramatically improving cache locality and compaction efficiency!
2. **Why Bloom Filters Make NVMe Feel Like RAM:** Over 95% of clicks are genuine *first-time* clicks (the key does **not** exist in RocksDB yet). Without Bloom filters, proving a key doesn't exist requires scanning multiple SSTable files on disk (read amplification). With **10-bit-per-key Partitioned Bloom Filters** pinned in RocksDB's RAM Block Cache (~110 GB across a 200-node cluster = ~550 MB/node!), checking a non-existent `imp_id` returns `DEFINITELY NOT PRESENT` in **sub-microsecond RAM time** with **zero NVMe disk reads**. Only actual duplicates (~3–5%) and ~1% Bloom false positives touch NVMe—and on a false positive, RocksDB confirms the key isn't in the SSTable, so **zero valid clicks are ever dropped**.
3. **Zero-Timer TTL Expiration:** Never register 86 billion Flink processing-time timers to expire dedup keys (timer queues would OOM!). Instead, enable **Flink State TTL with `cleanupInRocksdbCompactFilter(1000)`** (`TTL = 24h`, matching `impression_token.exp_ts`). RocksDB passively discards expired `imp_id` entries during normal background LSM compaction with zero extra heap overhead.

```text
Incoming Click (imp_id)
        |
        v
[1. RocksDB MemTable (RAM)] --(Hit: Recent Dup < 5m)--> DROP (Zero Disk I/O!)
        | (Miss)
        v
[2. Per-SSTable Bloom Filter (Pinned in RAM Block Cache)]
        |
        +---(99% First-Time Clicks: "Not Present")---> WRITE to MemTable
        |                                              & EMIT VALID CLICK!
        | (Duplicate OR ~1% Bloom False Positive)
        v
[3. NVMe SSD SSTable Point Lookup]
        |-- Key Found (and within 24h TTL) ---> DROP DUPLICATE!
        |-- Key Not Found (False Positive) ---> WRITE & EMIT VALID CLICK!
```

---

### Deep Dive 3: Event-Time Watermarking, Late-Arriving Mobile Events & Lambda vs. Kappa Reconciliation

#### The Bottleneck & Failure Scenario
Mobile SDKs cache ad events when users enter subways, elevators, or airplane mode, flushing clicks **minutes to 12+ hours late**.
- If Flink aggregates by **Processing Time** (wall clock when the server receives the click), a midnight offline flush from 500K commuters creates a fake spend spike at 00:05 AM and distorts hourly CTR (`clicks / impressions` breaks when clicks land in a different hour than their impressions!).
- If Flink aggregates by **Event Time** and waits 12 hours before closing a window, advertiser dashboards freeze for 12 hours.
- Conversely, classic **Lambda Architecture** maintains two completely separate codebases (e.g., Flink Java for speed + Spark Python for batch), which inevitably drift in business logic—causing endless finance discrepancies.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Processing-Time Only** | Lowest latency; tiny window state. | Corrupts hourly CTR & billing attribution during outages or mobile offline bursts. | Operational server telemetry, never AdTech billing. |
| **B. Classic Dual-Codebase Lambda** | Separates fast dashboards from exact batch truth. | Two codebases (Flink vs. Spark) constantly diverge on edge cases (fraud rules, rounding, timezones). | Legacy big-data stacks. |
| **C. Event-Time Watermarks + Allowed Lateness + Unified Kappa/Batch Iceberg Reconciliation** | Sub-30s provisional dashboards; handles mobile delays up to 24h without inflating Flink state; **single shared Flink/SQL codebase** runs both streaming & hourly Iceberg batch! | Requires versioned upserts in OLAP and explicit `provisional` vs. `finalized` UI semantics. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Bounded-Out-of-Orderness Watermark:** Flink tracks `event_time` (clamped safely: `min(max(client_ts, token.issued_at), ingest_ts)` so broken/malicious phone clocks cannot shift events into the future or past!). Watermarks advance as `W = max_observed_event_ts - 60s` (with idle-partition watermark timeouts so quiet partitions never stall global watermarks).
2. **Three-Phase Lifecycle of a 1-Minute Window `[12:00, 12:01)`:**
   - **Early Firing (Every 10s):** Emits live `provisional` updates to ClickHouse (`emit_version = ts`) so advertisers see clicks within seconds.
   - **On-Time Close + Allowed Lateness (`15 min`):** Window fires when `W >= 12:01`, staying open in RocksDB for 15 minutes to catch moderate network stragglers and emit updated absolute totals.
   - **Side Output for Ultra-Late Events (`15 min .. 24h`):** Clicks arriving after `allowedLateness` do **not** keep Flink window state alive; Flink routes them to a `clicks.late` Side Output written directly into the raw **S3 Iceberg** table (partitioned by `event_hour`).
3. **Hourly Unified Reconciliation:** At `H + 15m` (and a final T+24h daily sweep for stragglers + Tier-3 ML fraud clawbacks), a **Flink Batch / Spark SQL job sharing the exact same aggregation module** reads raw Iceberg partitions, executes deterministic dedup + Tier-3 fraud exclusion, seals `billing_hourly_facts`, and upserts `is_final = 1` rows into ClickHouse—cleanly replacing provisional streaming counts.

```text
Event Time:   12:00    12:01             12:16                      13:15
                |========|-----------------|--------------------------|
                |<--1m-->|<-- 15m Allow -->|                          |
                | Window |    Lateness     |                          |
                |  Open  |  (Re-emit abs   |  Ultra-Late (>15m..24h)  |
                | (10s   |   updates to    |  -> Side Output -> S3    |
                |  early |   ClickHouse)   |     Iceberg Raw Table    |
                |  fire) |                 |                          |
                v        v                 v                          v
ClickHouse:  [v=1..6]  [v=7 Close]      [v=8..N]             [Hourly Batch:
             Provisional                                      is_final=1,
                                                              exact billing!]
```

---

### Deep Dive 4: Hot-Ad / "Super Bowl" Partition Skew & Two-Stage Aggregation

#### The Bottleneck & Failure Scenario
Suppose a Super Bowl commercial flashes a QR/banner ad (`ad_id = 999`) triggering **400,000 clicks/sec**—40% of total platform traffic—while 5 million SMB ads get `< 1 click/min`.
- If Kafka or Flink partitions by `ad_id`, a single Kafka broker partition and a single Flink TaskManager slot receive 400K events/sec, hitting 100% CPU, triggering RocksDB compaction stalls, stalling Chandy-Lamporte checkpoint barriers across the **entire job** (backpressure cascades upstream!), and eventually OOMing the cluster.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Static `keyBy(ad_id)` + Over-Provisioning** | Simple single-stage DAG. | Vertical ceiling per single CPU core (~30–50K stateful events/s); fails catastrophically on viral spikes. | Uniform workloads only (never AdTech). |
| **B. Dynamic Hot-Key Detection + Routing Table** | Only salts hot keys, saving shuffle overhead on cold keys. | Extra coordination latency to detect a spike before the hot slot already falls over; complex dual-DAG logic. | Niche latency-critical systems with slow ramp-ups. |
| **C. Decoupled `imp_id` Dedup + Two-Stage Local Pre-Aggregation (`ad_id#salt` -> `ad_id`)** | **Zero skew** in both dedup and heavy aggregation; handles instant 100x spikes with zero warm-up lag; shrinks network shuffle by 1,000x. | Adds one extra lightweight merge stage (~100ms latency) and small map-side combiner memory. | **Chosen Approach** (Battle-tested at Google/Meta/Alibaba). |

#### Concrete Mechanics
The architectural breakthrough is recognizing that **deduplication and aggregation have completely different natural keys**:
1. **Stage 1 — Skew-Free Deduplication (`keyBy(imp_id)`):** Even when 10 million people click the *exact same* Super Bowl ad (`ad_id = 999`), each viewer received a globally unique random `imp_id`. Partitioning `clicks.raw` and Stage-1 Flink dedup by `imp_id` guarantees **mathematically uniform load distribution** across all 500+ partitions—zero hot spots!
2. **Stage 2 — Salted Local Pre-Aggregation (`keyBy(ad_id, dims, salt)`):** After dedup emits a valid click, we attach a deterministic or round-robin salt `0..(K-1)` (e.g., `K = 64`, or use Flink's **Mini-Batch Local Pre-Aggregator** inside each TaskManager slot before any network shuffle!). Each slot folds thousands of clicks for `ad_id = 999` per second into a single partial accumulator `(count, spend_micros, HLL_sketch)`.
3. **Stage 3 — Global Final Rollup (`keyBy(ad_id, dims)`):** Instead of shuffling 400,000 raw click records/sec to the `ad_id = 999` reducer, Stage 2 flushes at most `64` partial summaries/sec—a **6,250x traffic reduction**! Stage 3 trivially sums the 64 partial counts and merges the 64 HLL sketches (HLL unions are commutative and associative) before emitting to ClickHouse.

```text
[Kafka clicks.raw]  (400K/s for ad_id=999, spread evenly across imp_id!)
        |
        v  Stage 1: keyBy(imp_id)  --> ZERO SKEW!
+---------------+  +---------------+  +---------------+
| Dedup Slot 1  |  | Dedup Slot 2  |  | Dedup Slot N  |  (RocksDB + Bloom)
+-------+-------+  +-------+-------+  +-------+-------+
        |                  |                  |
        v  Stage 2: Local Pre-Agg / Salted keyBy(ad_id # 0..63)
+---------------+  +---------------+  +---------------+
| Partial Agg 0 |  | Partial Agg 1 |  | Partial Agg63 |  (Folds 400K/s ->
+-------+-------+  +-------+-------+  +-------+-------+   64 tuples/sec!)
        |                  |                  |
        +------------------+------------------+
                           |  Stage 3: keyBy(ad_id, dims)
                           v
                 +-------------------+
                 | Global Merge Slot |  (Sums 64 partial counts + HLL union)
                 +---------+---------+
                           |
                           v
                 [ClickHouse / Pinot]
```

---

### Deep Dive 5: End-to-End Exactly-Once Semantics (Kafka + Flink + Idempotent OLAP)

#### The Bottleneck & Failure Scenario
Distributed streaming failures happen daily: a TaskManager spot/preemptible VM gets reclaimed, a network switch flaps, or ClickHouse slows down during a merge. Suppose Flink writes `ad_id = 42, [12:00..12:01) -> +12,000 clicks` to the OLAP store, then crashes **200ms before** committing its Kafka offset. When Flink restarts from the previous checkpoint, it replays the exact same 12,000 clicks. If the sink performs a blind `INSERT` or `clicks += delta`, the advertiser sees 24,000 clicks and panics—or worse, gets double-billed!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. At-Least-Once + Incremental Delta Sink (`+=`)** | Lowest sink write overhead. | Guaranteed double-counting on any TaskManager restart or sink retry. | Unacceptable for AdTech metrics/billing. |
| **B. Full 2PC Transactional Sink into OLAP DB** | Strict atomic commit in theory. | OLAP engines (ClickHouse/Pinot) are not built for high-QPS distributed XA/2PC locks; blocks visibility until checkpoint finishes (60s lag!). | Transactional lakehouse sinks (Iceberg), NOT real-time OLAP. |
| **C. Chandy-Lamporte Checkpoints + 2PC Iceberg Sink + Absolute-Value Idempotent OLAP Upserts** | True **end-to-end exactly-once** on both billing lakehouse and OLAP dashboards; sub-10s OLAP visibility without waiting for 60s checkpoints; zero distributed OLAP locks. | Requires emitting full window state per update and periodic OLAP merge/compaction. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Kafka -> Flink (Chandy-Lamporte Asynchronous Snapshots):** Every 60 seconds, Flink's JobManager injects **Checkpoint Barriers** into all Kafka source partitions. As barriers flow through Stage 1 (RocksDB dedup), Stage 2 (salted pre-agg), and Stage 3 (global merge), each operator writes only the **incremental RocksDB SSTable deltas** since the last checkpoint asynchronously to S3—pausing event processing for mere milliseconds. Under severe spike backpressure, **Unaligned Checkpoints** allow barriers to overtake in-flight buffers so checkpoints never time out.
2. **Flink -> S3 Iceberg Lakehouse (2PC Atomic Commit):** The Iceberg Sink writes Parquet files during the checkpoint interval and only commits them to the Iceberg table metadata snapshot during `notifyCheckpointComplete()`. If a crash occurs mid-checkpoint, orphaned Parquet files are ignored and cleaned up; zero duplicates ever enter the billing lakehouse.
3. **Flink -> ClickHouse / Pinot (Idempotent Absolute Upserts):** Instead of sending relative deltas (`+50 clicks`), Flink's Stage-3 operator always emits the **full cumulative total** for `(advertiser_id, campaign_id, ad_id, bucket_ts, country, device_type)` stamped with `emit_version = (is_final << 62) | unix_ts_ms`. If Flink crashes and replays the last 60 seconds of Kafka, it recomputes the *exact same* cumulative total from its restored RocksDB state and overwrites the row in ClickHouse `ReplacingMergeTree(emit_version)` / Pinot Upsert table—achieving mathematical **idempotence and end-to-end exactly-once accuracy** with sub-10s dashboard freshness.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Edge Collector Loses Kafka Connectivity** | Click redirects stall (`504`) or valid revenue clicks get silently dropped. | Edge redirect (`302`) is **100% decoupled** from Kafka ACKs. Collectors spill batches to local NVMe ring buffers (up to 30 min capacity) and ship to a backup regional Kafka cluster or S3 emergency drop bucket; zero user impact and zero click loss. |
| **Flink TaskManager Crash / NVMe Failure** | Loss of local RocksDB dedup & window state; duplicate clicks leak. | JobManager restarts the failed slot on a healthy node, restores the latest incremental RocksDB checkpoint from S3 (`< 45s` RTO), and rewinds Kafka offsets atomically (`RPO = 0`). |
| **ClickHouse / Pinot OLAP Outage or Compaction Lag** | Flink sink backpressures upstream, stalling dedup, budget pacing, and billing! | **Strict Sink Isolation (Bulkheads):** Flink writes OLAP rollups to an intermediate compacted Kafka topic (`ads.rollups.1m`) rather than calling ClickHouse synchronously. ClickHouse ingests at its own pace; Budget Pacing and Iceberg Billing stay 100% unaffected. |
| **Multi-AZ or Regional Outage** | Whole continent's ad clicks stop recording or dashboards freeze. | Active-Active regional PoPs (US-East, US-West, EU, APAC) with regional Kafka + local Flink Stage-1/2 clusters. Global Stage-3 merges regional pre-aggregates (1,000x smaller than raw clicks!) across regions—saving massive cross-region egress bandwidth. |
| **Signing Key Leak / Compromised Publisher** | Attackers mint unlimited valid `impression_token`s. | Multi-key ring (`key_id` in token header) enables `< 5 min` emergency key revocation pushed via Control Plane; compromised `key_id` traffic is immediately quarantined for audit. |

### Resiliency & Day-2 Safety Patterns
- **Decoupled Consumer Bulkheads:** Never let a slow downstream sink break ingestion. `clicks.raw` fans out to independent consumer groups: (1) Flink Real-Time Analytics & Pacing, (2) Iceberg Raw Archiver, (3) Security/Fraud Forensics.
- **Poison-Pill Dead-Letter Queues (DLQs):** Corrupted protobufs, clock-skewed anomalies, or failed HMAC clicks route to a sampled `clicks.dlq` topic with reason codes (`INVALID_SIG`, `EXPIRED_TTL`, `MALFORMED`) so bad payloads never crash Flink deserializers.
- **Zero-Downtime Upgrades via Savepoints & Blue/Green Shadowing:** Because our dedup state spans 24 hours, breaking state-schema changes use a **Blue/Green Flink Shadow Cluster** seeded from Kafka offsets at `T - 24h` (replaying at 10x speed to warm up RocksDB) before flipping the OLAP sink pointer cleanly.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Correctness:* Streaming-vs-Hourly-Batch reconciliation drift (`> 0.5%` triggers P1 investigation), duplicate `imp_id` rate in Iceberg billing facts (must be `0`), invalid-HMAC spike rate (early click-fraud attack alarm).
  - *Pipeline Health:* End-to-end **Watermark Lag** (`now - watermark`, alert if `> 120s`), Flink **Checkpoint Duration & Alignment Time**, RocksDB Bloom filter miss rate / disk I/O wait, Kafka consumer lag per partition, and OLAP query p99 latency.
- **Privacy & Auditability:** Strip raw IP addresses and raw Device IDs (IDFA/GAID) at the Edge Collector; replace them with daily-rotating HMAC-salted `user_sig_hash` for Tier-2 velocity checks so no raw PII ever lands in Kafka, RocksDB, or ClickHouse. Immutable 7-year Iceberg billing snapshots satisfy SOX and Media Rating Council (MRC) third-party ad-measurement audits.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you compute exact or near-exact "Unique Clickers (Reach)" across arbitrary 7-day or 30-day ranges without keeping every `user_id` in OLAP?**
> Store a **HyperLogLog (HLL)** sketch (`AggregateFunction(uniqHLL12, UInt64)` in ClickHouse or Pinot HLL) inside every 1-minute rollup row (~4–12 KB fixed size, `< 0.81%` standard error). Because HLL sketches are mathematically associative and commutative, Stage-2 salted pre-aggregators merge sketches cleanly and ClickHouse merges 1-minute sketches on the fly across any arbitrary date range (`7d`, `30d`, `campaign_group`) in milliseconds. For small high-value campaigns requiring exact counts (<100K users), ClickHouse's `uniqCombined` automatically starts as an exact hash set / Roaring Bitmap and promotes seamlessly to HLL past a threshold.

**Q2: How does Real-Time Budget Pacing prevent a viral campaign with a $10,000 daily cap from spending $40,000 in 30 seconds?**
> Do **not** wait for the 1-minute OLAP rollup! Run a lightweight parallel Flink pacing operator that emits 1-second spend deltas per `campaign_id` into **Redis/Aerospike** (`INCRBY`). Upstream Ad Servers do not hit Redis on every impression; instead, each Ad Server leases small local **micro-budgets** (e.g., `$20` token slices refreshed every 1–2s from the central Budget Pacer). As remaining budget drops below 5%, slice sizes shrink dynamically and probabilistic throttling ramps up—bounding worst-case global overspend to `< 0.5%` (which the ad network absorbs as goodwill and never bills the advertiser).

**Q3: What if a user clicks an ad in an email or cached mobile feed 36 hours after the impression—after our 24-hour RocksDB dedup TTL expired?**
> Our signed `impression_token` carries an explicit **`exp_ts` (TTL = 24h)** that strictly matches the RocksDB dedup state TTL. When a click arrives at hour 36, the Edge Collector still redirects the user cleanly to the advertiser's website (`302 Found`, zero broken UX!), but tags the event `EXPIRED_NON_BILLABLE` and never routes it into the billable stream. Matching token expiry to dedup state TTL mathematically closes the infinite-window replay vulnerability while keeping RocksDB state strictly bounded.

**Q4: How do you compute accurate CTR (`clicks / impressions`) when impressions are 10x larger than clicks—do you join the two streams?**
> Never perform a record-level stream-stream join for CTR! Because every click carries a signed `impression_token` containing `(ad_id, campaign_id, country, device_type, bid_micros)`, click enrichment needs zero impression lookup. Aggregate `imps.raw` and `clicks.raw` in **completely independent Flink pipelines** into the same `(bucket_ts, ad_id, dims)` OLAP table, and compute `SUM(valid_clicks) / NULLIF(SUM(impressions), 0)` at query time. Record-level joining is only needed for **View-Through Attribution** (impression -> later web conversion without click), which runs asynchronously in the offline Iceberg lakehouse.

**Q5: What happens when an advertiser sees 100,000 clicks ($50K) on their live dashboard, but the finalized invoice next morning shows 91,500 clicks ($45.75K)?**
> Radical transparency is an industry requirement (MRC accreditation). The Analytics API returns both `finalized_watermark` and `streaming_watermark`, labeling recent hours `PROVISIONAL`. Once the hourly/daily reconciliation job incorporates late mobile events and Tier-3 offline ML fraud clawbacks, it upserts `is_final = 1` rows exposing `gross_clicks`, `invalid_clicks_filtered` (broken down by duplicate vs. bot/IVT), and `billable_clicks` so advertisers clearly see they were *protected* from paying for 8,500 fraudulent clicks.

**Q6: How do you prevent a single Flink partition rebalance or massive mobile backfill storm from blowing up ClickHouse compaction merges ("Too Many Parts")?**
> First, enforce **micro-batch buffering** on the OLAP sink (flush every 5–10 seconds or 50K rows into bulk columnar inserts, never row-by-row inserts). Second, partition the ClickHouse table by `toYYYYMMDD(bucket_ts)` (daily, never hourly) and isolate historical backfills (>24h old) into a dedicated **low-priority backfill queue** with rate-limited partition replacements (`ATTACH PARTITION`) so live 1-minute streaming writes never compete with heavy historical merges.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | **Kappa-First Streaming + Iceberg Lakehouse Reconciliation**: shared Flink/SQL logic drives sub-30s dashboards (`provisional`) & exact hourly billing (`finalized`). |
| **Edge Redirect & Fraud** | Stateless **HMAC-SHA256 signed `impression_token`** (`< 100 us` verify, eliminates 10M/s impression join); async Kafka batcher so `302` redirect never blocks. |
| **Scale Deduplication** | Partition `clicks.raw` by **UUIDv7 `imp_id`**; **Flink Embedded RocksDB (NVMe)** + **RAM-pinned Bloom Filters** (99% zero-disk-read misses) + **24h Compaction TTL**. |
| **Skew ("Super Bowl" Ads)** | **Zero skew** in Stage-1 dedup (`keyBy(imp_id)`); **Two-Stage Salted Pre-Aggregation** (`ad_id#0..63` -> `ad_id`) cuts hot-key shuffle by >1,000x. |
| **Late Mobile Events** | Clamped **Event-Time Watermarks** (`-60s`) + `15m` allowed lateness + **Side Output** to S3 Iceberg; hourly batch reconciler backfills exact truth. |
| **Exactly-Once End-to-End** | Kafka offsets + **Flink Chandy-Lamporte incremental checkpoints** -> **2PC S3 Iceberg Sink** (billing) & **Absolute-Value Idempotent Upserts** (`ReplacingMergeTree`). |
| **OLAP & Unique Reach** | **ClickHouse / Apache Pinot** (1m pre-aggregated rollups, `spend_micros` `UInt64`, mergeable **HyperLogLog** sketches for `< 500ms` arbitrary-range Reach/CTR). |
| **Budget Pacing & Ops** | Parallel 1s Flink spend deltas -> **Redis** -> Ad Server micro-budget leases (`< 0.5%` max overspend); Kafka sink bulkheads; 3-Tier IVT (Edge / Stream / Offline ML). |
