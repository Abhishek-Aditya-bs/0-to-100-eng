# Design a Fleet Insurance / Bulk Enterprise Policy Onboarding Platform

> **Target Context:** Enterprise FinTech & Insurance (JPMorgan Chase, Salesforce)

---

## 1. Problem Overview & Core Architectural Tension

A Fleet Insurance & Bulk Enterprise Policy Onboarding Platform enables commercial insurers, brokers, and risk managers to ingest, validate, enrich, rate, underwrite, and legally bind insurance coverage for massive enterprise fleets—ranging from 50-van regional couriers to 150,000-vehicle logistics, rideshare, and utility empires—via bulk CSV/Excel uploads and enterprise APIs. Unlike personal auto insurance where a single consumer quotes one car synchronously in 3 seconds, commercial fleet onboarding is a **heavyweight, multi-stage distributed workflow** that reconciles messy customer spreadsheets against slow, expensive third-party regulatory APIs (DMV/MVR, VIN decoders, telematics, credit bureaus) while enforcing legally binding, audit-grade policy versioning.

Three core architectural tensions define this system at enterprise scale:

1. **Massive Burst Ingestion vs. Slow, Expensive External Enrichers:** A single Fortune 500 renewal spreadsheet can drop 150,000 vehicles and drivers in seconds. Meanwhile, downstream DMV/MVR aggregators enforce strict rate limits (50–150 TPS), take seconds to hours to respond, and charge $5–$15 per pull. Naive synchronous processing causes OOM crashes, HTTP timeouts, and millions of dollars in duplicate vendor charges.
2. **All-or-Nothing Legal Binding vs. Pragmatic Partial-Success Workflows:** Enterprise brokers rarely upload 100,000 spotless rows on the first try—300 rows will have typoed VINs or suspended licenses. Some master policies legally require **all-or-nothing** coverage (e.g., financing covenant requires 100% fleet coverage before binding), whereas others demand **partial-success binding** (bind 99,700 valid units immediately so trucks can legally roll at midnight, quarantine 300 exceptions for remediation). Both modes must interact cleanly with fleet-wide volume discount tiers.
3. **Bi-Temporal Audit Truth vs. Fast Operational Lookups:** Insurance contracts routinely change **retroactively**—on Jan 15, a fleet manager submits an endorsement adding a truck effective Jan 1, or removing a sold truck effective Dec 28. Regulators and claims adjusters must query *two* time axes simultaneously: *"Was VIN X covered on Jan 10?"* (effective time) and *"What did our system believe on Jan 12 when we processed the claim?"* (system time)—while roadside and claims services demand `< 20ms` live coverage checks.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Channel Bulk Ingestion & Validation:** Accept bulk fleet schedules up to **250,000 vehicles/drivers per upload** via CSV, Excel (`.xlsx`), and REST batch APIs; perform streaming schema, checksum (ISO 3779 VIN check-digit), and duplicate detection with downloadable row-level error reports.
2. **Asynchronous External Enrichment:** Enrich valid units against third-party **VIN Decoders** (vehicle specs/GVWR), **DMV/MVR** (driver license status & violations), **Telematics** (ELD/safety scores), and **Commercial Credit/Loss-Run** APIs with caching, deduplication, and vendor pacing.
3. **Deterministic Rating & Quote Generation:** Compute reproducible, itemized premiums (liability, collision, cargo, fleet tier discounts, state taxes/surcharges) pinned to immutable rate-table versions, supporting both **All-or-Nothing** and **Partial-Success** binding modes.
4. **Idempotent Batch Resumption & Real-Time Progress:** Allow brokers to track live stage-by-stage progress (`PARSED -> VALIDATED -> ENRICHED -> RATED -> BOUND`), pause/resume failed batches from exact checkpoints, fix quarantined rows, and re-submit without re-paying for completed vendor enrichments.
5. **Bi-Temporal Endorsements & Policy Lifecycle:** Support mid-term fleet additions, removals, coverage modifications, and retroactive (backdated) or future-dated endorsements with exact pro-rata premium adjustments and immutable audit history.
6. **Issuance & Downstream Handoff:** Generate bulk Certificates of Insurance (COIs) and auto ID cards, post immutable double-entry premium/commission journals to billing, and serve low-latency claims coverage lookups.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness & Auditability** | **Zero silent row loss** (exact accounting: `total == valid + invalid`), **deterministic re-ratability** (bit-exact replay of any historical quote), **zero overlapping active coverage** per VIN/policy. |
| **Consistency Model** | **Strong consistency (ACID)** for policy versions, bi-temporal windows, batch state transitions, and financial postings; **eventual consistency (`< 5s`)** for live progress dashboards and Claims Coverage Read cache. |
| **Availability** | **99.99%** for Claims Coverage Lookup API and Upload Ingress; **99.95%** for Onboarding & Endorsement Control Plane. |
| **Latency** | Coverage lookup: `< 20ms` p99; Presigned upload initiation & progress poll: `< 150ms` p99; Parse + validate 100K rows: `< 3 min`; Full enrich + rate 100K rows: `< 45 min` (bounded by DMV/MVR quotas). |
| **Durability & Retention** | **RPO = 0** across Multi-AZ synchronous replication; **10+ years** immutable retention of quotes, policy versions, and MVR audit proofs (NAIC, SOX, state Department of Insurance regulations). |
| **Security & Compliance** | **DPPA** (Driver's Privacy Protection Act) & **FCRA** permissible-purpose logging for every MVR pull; field-level encryption (KMS envelope) for driver SSN/license numbers; strict multi-tenant isolation. |

### Out of Scope
- Claims adjudication workflow, FNOL (First Notice of Loss) intake, and body-shop payout management (we expose a read-only Coverage Verification API to Claims).
- Actuarial ML model training pipelines (actuaries publish versioned, compiled rating tables/WASM bundles into our Rating Registry).
- Payment rail processing (we emit finalized premium invoices and commission splits to an external Recurring Billing / AR Ledger service).

---

## 3. Back-of-the-Envelope Estimations

Assume a tier-1 commercial insurer/platform serving **20,000 enterprise fleets** (18,000 SMB/mid-market fleets of 20–500 units; 2,000 mega-enterprises of 5,000–150,000 units), totaling **15M active insured vehicles** and **20M drivers**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Single Mega-Upload Size** | 150K rows × 400 B CSV (~25 MB `.xlsx`) | **~60 MB CSV / ~500 MB DOM XML** |
| **Peak Renewal Burst** | 50 fleets × 40K rows avg in 15-min Jan 1 cliff | **2M rows (~2.2K avg, 10K peak RPS)** |
| **VIN Decode Vendor Calls** | 2M peak rows × 5% cache miss (immutable VINs) | **~100K vendor calls** |
| **DMV/MVR Vendor Calls** | 2M rows × 70% uncached × $8/pull (100 TPS cap) | **1.4M calls (~3.9 hrs; $11.2M spend)** |
| **Coverage Read QPS** | Claims, roadside, state DMV verification APIs | **~5K QPS avg, ~25K QPS peak** |
| **Bi-Temporal Policy Store** | 15M units × 3 versions/yr × 2 KB × 10 yrs | **~90 GB/yr (~900 GB / 10 yrs)** |
| **Staging & Enrichment Payloads** | 50M rows/yr × 4 KB (90d hot DB, then S3) | **~200 GB/yr (~50 GB hot)** |
| **Generated COIs / ID Cards** | 30M PDFs/yr × 150 KB | **~4.5 TB/yr (Object Storage)** |
| **Hot Cache RAM** | 50M VIN specs (25 GB) + 15M coverage ptrs (4 GB) | **~30 GB Redis Cluster** |

### Architectural Implications
- **Streaming Object-Store Ingestion is Mandatory:** A 25 MB `.xlsx` file inflates to ~500 MB of XML if loaded into an API server's heap; 20 concurrent uploads would OOM-kill the API tier immediately. Clients must upload straight to **S3 via presigned URLs**, and stateless workers must stream-parse files chunk-by-chunk with constant `O(1)` memory.
- **External MVR Quotas & Cost Dictate Async Caching + Fair-Share Queuing:** At **$8 per MVR pull** and a **100 TPS vendor ceiling**, duplicate retries or a single 150K-row enterprise batch can burn millions of dollars and block every other broker for hours. We need **idempotent enrichment deduplication**, **permissible-purpose TTL caching**, **per-vendor token buckets**, and **weighted fair-share tenant scheduling**.
- **Decouple Heavy Bulk Writes from Coverage Reads:** Committing 150K rows into PostgreSQL generates heavy WAL and index churn. Serving 25K QPS of claims coverage checks from a dedicated **Redis + Read-Replica Coverage Plane** (only ~4 GB hot footprint) guarantees `< 20ms` reads regardless of onboarding bursts.

---

## 4. Core Entities & Data Model

Two strict domain invariants govern every schema decision below:
1. **Separation of Staging from Binding:** Raw uploaded rows live in isolated **Onboarding Staging Tables** until explicitly committed. Live policy tables never hold half-baked, unrated, or invalid spreadsheet rows.
2. **Bi-Temporal Immutability & Integer Money:** Policy coverage rows are **never updated in place**—every endorsement inserts a new version row with `(effective_range, system_range)`. All premiums, taxes, and deductibles are stored as `BIGINT` minor units (cents) with ISO-4217 currency codes.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Batches, Chunks, Staging Rows, Live Bi-Temporal Policies, Outbox** | **Sharded PostgreSQL** (sharded by `tenant_id` / `policy_id`) | ACID transactions across batch commits; native `TSTZRANGE` + `EXCLUDE USING GIST` prevents overlapping effective coverage; `SKIP LOCKED` for chunk claiming; strong unique constraints. |
| **Raw Uploads, Error CSVs, Enrichment Blobs, COI PDFs** | **Amazon S3 (Versioned, WORM Object Lock for Audits)** | Unlimited streaming throughput for 60 MB+ spreadsheets and 4.5 TB/yr of PDFs; immutable compliance archive for 10+ years. |
| **Chunk Orchestration & Enrichment Queues** | **Apache Kafka** (partitioned by `tenant_id` / vendor lane) | Durable backpressure buffer between 10K RPS parser bursts and 100 TPS external DMV/MVR APIs; replayable consumer offsets. |
| **VIN Cache, MVR Dedup, Progress Counters, Coverage Read Plane** | **Redis Cluster** (backed by PostgreSQL Read Replicas) | Atomic `HINCRBY` progress tracking without hot-row DB locks; `< 5ms` VIN lookups and `< 20ms` claims coverage checks. |

### Concrete Schema Outline (PostgreSQL, Sharded by `tenant_id`)

```sql
-- 1. Onboarding Batches (State machine + binding policy + pinned rate table)
CREATE TABLE onboarding_batches (
  tenant_id             UUID         NOT NULL,  -- Shard Key
  batch_id              UUID         NOT NULL,
  policy_id             UUID         NOT NULL,
  binding_mode          VARCHAR(24)  NOT NULL,  -- ALL_OR_NOTHING | PARTIAL_BIND
  max_error_pct         NUMERIC(5,2) NOT NULL DEFAULT 0.00,
  rate_table_version_id UUID         NOT NULL,  -- Pinned immutable actuarial version
  effective_start_at    TIMESTAMPTZ  NOT NULL,
  s3_source_uri         TEXT         NOT NULL,
  file_sha256           CHAR(64)     NOT NULL,
  status                VARCHAR(24)  NOT NULL,  -- UPLOADED|PARSING|ENRICHING|RATED|
                                                -- COMMITTING|BOUND|FAILED|EXPIRED
  total_rows            INT          NOT NULL DEFAULT 0,
  idempotency_key       VARCHAR(128) NOT NULL,
  version               BIGINT       NOT NULL DEFAULT 1,
  PRIMARY KEY (tenant_id, batch_id),
  UNIQUE (tenant_id, idempotency_key)
);

-- 2. Deterministic Chunks (Enables exact checkpointing & idempotent resumption)
CREATE TABLE batch_chunks (
  tenant_id      UUID        NOT NULL,
  batch_id       UUID        NOT NULL,
  chunk_index    INT         NOT NULL,          -- 0..N (1,000 rows per chunk)
  row_start      INT         NOT NULL,
  row_end        INT         NOT NULL,
  stage          VARCHAR(24) NOT NULL,          -- PARSE|ENRICH|RATE|COMMIT
  status         VARCHAR(20) NOT NULL,          -- PENDING|LEASED|DONE|FAILED
  lease_owner    VARCHAR(64),
  lease_until    TIMESTAMPTZ,
  PRIMARY KEY (tenant_id, batch_id, chunk_index, stage)
);

-- 3. Staging Rows (Per-unit validation, enrichment refs, deterministic quote)
CREATE TABLE staging_fleet_units (
  tenant_id             UUID        NOT NULL,
  batch_id              UUID        NOT NULL,
  row_num               INT         NOT NULL,
  unit_type             VARCHAR(16) NOT NULL,   -- VEHICLE | DRIVER
  natural_key           VARCHAR(64) NOT NULL,   -- VIN or hashed License+State
  normalized_payload    JSONB       NOT NULL,
  status                VARCHAR(24) NOT NULL,   -- VALID|INVALID|ENRICHED|RATED|
                                                -- BOUND|QUARANTINED
  error_codes           TEXT[],                 -- e.g., {'ERR_VIN_CHECKSUM'}
  enrichment_snapshot_id UUID,                  -- Ref to cached/immutable enrichment
  unit_premium_minor    BIGINT,                 -- Base unit premium (cents)
  fleet_adj_minor       BIGINT,                 -- Pass-2 volume/experience discount
  PRIMARY KEY (tenant_id, batch_id, row_num),
  UNIQUE (tenant_id, batch_id, unit_type, natural_key) -- Intra-file duplicate guard
);

-- 4. Bi-Temporal Live Policy Units (Append-only; NEVER mutated in place)
CREATE TABLE policy_unit_versions (
  tenant_id           UUID        NOT NULL,
  policy_id           UUID        NOT NULL,
  unit_version_id     UUID        NOT NULL,
  natural_key         VARCHAR(64) NOT NULL,     -- VIN (17-char ISO 3779)
  endorsement_id      UUID        NOT NULL,     -- Originating batch or endorsement
  coverage_json       JSONB       NOT NULL,     -- Limits, deductibles, endorsements
  annual_premium_minor BIGINT     NOT NULL,
  rate_table_version_id UUID      NOT NULL,
  effective_range     TSTZRANGE   NOT NULL,     -- [effective_from, effective_to)
  system_range        TSTZRANGE   NOT NULL,     -- [recorded_at, superseded_at)
  is_active_coverage  BOOLEAN     NOT NULL,     -- FALSE represents explicit removal
  PRIMARY KEY (tenant_id, policy_id, unit_version_id)
);

-- Prevents two currently-believed versions from overlapping in effective time!
CREATE INDEX idx_policy_unit_bitemporal ON policy_unit_versions
  USING GIST (tenant_id, policy_id, natural_key, effective_range)
  WHERE upper_inf(system_range); -- Active system-time slice only

-- 5. Transactional Outbox (Same shard & transaction as policy commits)
CREATE TABLE outbox_events (
  event_id      UUID        PRIMARY KEY,
  tenant_id     UUID        NOT NULL,
  topic         VARCHAR(64) NOT NULL,           -- policy.bound | coi.generate | billing.ar
  payload       JSONB       NOT NULL,
  published_at  TIMESTAMPTZ,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

---

## 5. API & System Interface Contract

All mutating APIs require `Authorization: Bearer <JWT>` (carrying `tenant_id` and RBAC roles), `Idempotency-Key`, and strict tenant isolation.

### 1. Initiate Bulk Onboarding Upload (Presigned S3 Handshake)
```http
POST /v1/policies/{policy_id}/onboarding-batches
Idempotency-Key: batch_acme_2027_renewal_01
```
**Request:**
```json
{
  "file_name": "acme_2027_fleet_150k.xlsx",
  "file_sha256": "e3b0c44298fc1c149afbf4c8996fb924...",
  "binding_mode": "PARTIAL_BIND",
  "max_error_pct": 2.0,
  "effective_start_at": "2027-01-01T00:00:00Z"
}
```
**Response (`201 Created`):**
```json
{
  "batch_id": "bat_991a",
  "upload_url": "https://s3.amazonaws.com/fleet-ingest/bat_991a?X-Amz-...",
  "upload_expires_in_sec": 900,
  "status": "AWAITING_UPLOAD"
}
```
*(Client streams the 60 MB file directly to S3; an S3 Event Notification triggers the ingestion pipeline automatically—or the client calls `POST /v1/onboarding-batches/{batch_id}:start`.)*

### 2. Poll Batch Progress & Download Quarantined Error Report
```http
GET /v1/onboarding-batches/{batch_id}
```
**Response (`200 OK`):**
```json
{
  "batch_id": "bat_991a",
  "status": "RATED",
  "binding_mode": "PARTIAL_BIND",
  "progress": {
    "total_rows": 150000,
    "parsed": 150000,
    "valid": 149680,
    "quarantined": 320,
    "enriched": 149680,
    "rated": 149680
  },
  "quote_summary": {
    "rate_table_version_id": "rt_comm_auto_2027_v4",
    "eligible_units": 149680,
    "fleet_tier": "TIER_4_ENTERPRISE_100K_PLUS",
    "total_annual_premium_minor": 18452000000,
    "currency_code": "USD",
    "quote_expires_at": "2026-12-31T23:59:59Z"
  },
  "error_report_url": "https://s3.amazonaws.com/fleet-reports/bat_991a_err.csv?..."
}
```

### 3. Commit / Bind Rated Batch (Atomic Quote -> Live Policy Transition)
```http
POST /v1/onboarding-batches/{batch_id}:bind
Idempotency-Key: bind_bat_991a_v1
If-Match: "version-7"
```
**Request:**
```json
{
  "accepted_quote_hash": "sha256:9f86d081884c7d659a2feaa0c55ad015...",
  "override_quarantine_ack": true
}
```
*Returns `202 Accepted` (tracking commit job) if large (>10K rows) or `200 OK` for small fleets. The `accepted_quote_hash` guarantees the broker is legally binding the exact premium and fleet tier they reviewed.*

### 4. Submit Effective-Dated Mid-Term Endorsement (Retroactive or Future)
```http
POST /v1/policies/{policy_id}/endorsements
Idempotency-Key: end_acme_2027_01_15_004
```
**Request:**
```json
{
  "effective_at": "2027-01-01T00:00:00Z",
  "reason": "LATE_REPORTED_ACQUISITION",
  "operations": [
    { "op": "ADD_VEHICLE", "vin": "1FTFW1E84MFA12345", "coverage_tier": "FULL" },
    { "op": "REMOVE_VEHICLE", "vin": "1HGCM82633A004352" }
  ]
}
```

### 5. Point-in-Time Claims Coverage Lookup (Bi-Temporal Read API)
```http
GET /internal/v1/coverage/lookup?vin=1FTFW1E84MFA12345
    &effective_at=2027-01-10T14:30:00Z
    &as_of=2027-01-12T09:00:00Z
```
*(Omitting `as_of` defaults to `NOW()` and hits the sub-20ms Redis Coverage Read Plane; specifying a historical `as_of` executes an exact bi-temporal audit query against the PostgreSQL Read Replica.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture separates **Streaming Ingestion**, **Paced Enrichment**, **Deterministic Rating & Bi-Temporal Policy Control Plane**, and the **Low-Latency Coverage Read Plane**.

```text
  [Broker Portal / Enterprise API]
        |                   |
        | (1) Presigned URL | (2) Direct 60MB CSV/XLSX Upload
        v                   v
  +-----+------------+    +------------------+
  | Onboarding API   |    | Amazon S3        |
  | (Auth, Idemp)    |    | (Raw + Reports)  |
  +-----+------------+    +--------+---------+
        |                          | S3 Event
        v                          v
  +-----+------------+    +--------+---------+
  | Sharded PG DB    |<---+ Stream Splitter  |  (SAX/CSV O(1) RAM)
  | (Batches, Chunks,|    | & Validator Pool |
  |  Staging, Live   |    +--------+---------+
  |  Bi-Temporal,    |             | Kafka: fleet.chunk.enrich
  |  Outbox)         |             v
  +--+----+----------+    +--------+---------+     +-----------------+
     |    |               | Fair-Share Queue |---->| Multi-Tier Cache|
     |    |               | & Vendor Pacer   |     | (Redis + PG)    |
     |    |               +--------+---------+     +-----------------+
     |    |                        | Token Buckets
     |    |        +---------------+---------------+
     |    |        v               v               v
     |    |  [VIN Decoder]   [DMV / MVR API]  [Telematics/Credit]
     |    |
     |    +-----------------------+ (CDC / Outbox Relay -> Kafka)
     v                            v
  +--+---------------+    +-------+----------+    +------------------+
  | Deterministic    |    | Async Fan-Out    |    | Coverage Read    |
  | Rating Engine    |    | Workers          |    | Service (Redis + |
  | (2-Pass Pricing) |    | (COI PDF, Ledger |    | Read Replica)    |
  +------------------+    |  Billing, Notify)|    +------------------+
                          +------------------+
```

### Write Path Walkthrough (Bulk 150K-Vehicle Onboarding)
1. **Upload Handshake:** The broker calls `POST /onboarding-batches` and streams the 60 MB `.xlsx` file directly to **Amazon S3**, bypassing application server memory entirely.
2. **Stream Split & Validate:** An S3 event triggers the **Stream Splitter Pool**, which parses the spreadsheet sequentially into deterministic **1,000-row chunks** (`chunk_index 0..149`), validates schema + ISO 3779 VIN checksums + intra-file duplicates, bulk-inserts rows via PostgreSQL `COPY` into `staging_fleet_units`, and updates live Redis progress counters.
3. **Paced Enrichment:** Valid chunks flow into **Kafka (`fleet.chunk.enrich`)**. Enrichment workers check the **Multi-Tier Cache** first (hitting 95% on VIN specs), then pull missing DMV/MVR and telematics records through **per-vendor Token Buckets** and **fair-share tenant queues**, writing immutable enrichment snapshots back to staging.
4. **Two-Pass Deterministic Rating:** Once all chunks finish enrichment (or exceed the `PARTIAL_BIND` threshold), the **Rating Engine** runs Pass 1 (per-unit base rates using pinned `rate_table_version_id`) and Pass 2 (fleet-wide volume discount & experience modification factor), computing a cryptographic `accepted_quote_hash` and generating a downloadable CSV of any quarantined rows.
5. **Bind & Fan-Out:** When the broker calls `:bind`, the Control Plane commits valid staging rows into `policy_unit_versions` (with bi-temporal bounds) and writes `policy.bound`, `coi.generate`, and `billing.ar` events into the **Transactional Outbox**. Async workers generate 150K COI/ID card PDFs, post double-entry premium receivables to billing, and warm the **Coverage Read Plane**.

### Read Path Walkthrough (Claims Coverage & Progress Queries)
1. **Live Progress Polling:** Broker UI polls `GET /onboarding-batches/{batch_id}` every 2 seconds. The API reads counters directly from **Redis (`HGETALL batch:prog:{id}`)** in `< 5ms` without touching PostgreSQL.
2. **Current Coverage Check:** A claims adjuster or state DMV gateway calls `GET /internal/v1/coverage/lookup?vin=...&effective_at=NOW()`. The **Coverage Read Service** resolves active policy bindings from **Redis Cluster** (`< 10ms` p99), falling back to a **PostgreSQL Read Replica** on cache miss.
3. **Historical Audit Query:** When a dispute asks *"What did we believe on Jan 12 about Jan 10?"*, the query includes `as_of` and routes directly to the **PostgreSQL Read Replica**, executing a GiST index lookup on `effective_range @> $effective_at AND system_range @> $as_of`.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline design shows the end-to-end flow, but five hard production walls break naive fleet onboarding platforms under real enterprise loads. Let's engineer through each one.

---

### Deep Dive 1: Streaming Chunked Ingestion, Validation & Idempotent Batch Resumption

#### The Bottleneck & Failure Scenario
An enterprise risk manager uploads a 150,000-row Excel workbook (`.xlsx`). Two classic failures strike immediately:
1. **Parser OOM & Row Loss:** Standard libraries (like Apache POI UserModel or `openpyxl` default mode) inflate the zipped XML DOM into ~500–800 MB of heap per file. If a worker pod is OOM-killed at row 94,000, naive systems either restart from row 0 (wasting compute and creating duplicate staging rows) or leave the batch silently stuck at 62% forever.
2. **Progress Counter Lock Contention:** If 50 parallel chunk workers run `UPDATE onboarding_batches SET parsed = parsed + 1000` on the same single batch row concurrently, PostgreSQL row-level lock contention stalls throughput and creates deadlocks.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous API Upload + In-Memory Parse** | Simple code; immediate HTTP response. | OOMs above ~10K rows; hits load balancer 60s timeouts; zero crash resumption. | Tiny SMB uploads (<500 rows). |
| **B. Spark / EMR Batch ETL Job** | Scales to millions of rows easily. | 2–5 min cluster spin-up latency; awkward integration with interactive broker UI and ACID OLTP staging state. | Nightly warehouse analytics, not interactive quoting. |
| **C. S3 Presigned Stream (SAX/CSV) + Deterministic 1K-Row Chunks + Redis Progress Counters** | Constant `O(1)` (~20 MB) RAM per file; exact chunk-level crash resumption; lock-free live progress; native PG `COPY` speed. | Requires deterministic row-numbering and chunk reconciliation on completion. | **Chosen Approach** (Interactive enterprise bulk onboarding). |

#### Concrete Mechanics
1. **Constant-Memory Streaming Split:** Workers open the S3 byte stream directly using a **SAX streaming XML parser** for `.xlsx` (or streaming byte scanner for CSV), converting rows on-the-fly into canonical JSONL micro-files of exactly **1,000 rows** (`s3://chunks/{batch_id}/chunk_{0000..0149}.jsonl`) and inserting `batch_chunks` rows with `ON CONFLICT DO NOTHING`. Because each chunk has an immutable `(batch_id, chunk_index)` and deterministic `row_num = chunk_index * 1000 + offset`, a worker crashing mid-stream safely restarts or skips already-persisted chunks.
2. **Fast Idempotent Staging Writes:** Each validation worker claims a `PENDING` chunk via `FOR UPDATE SKIP LOCKED` with a 2-minute lease, validates every row (schema types, ISO 3779 VIN check-digit, state code, date bounds), and loads all 1,000 rows into `staging_fleet_units` using a temporary table + `INSERT ... ON CONFLICT (tenant_id, batch_id, row_num) DO NOTHING`.
3. **Cross-Chunk Duplicate Detection:** Intra-chunk duplicates are caught in memory; cross-chunk duplicates (e.g., same VIN on row 12 and row 140,000) are caught deterministically by the `UNIQUE (tenant_id, batch_id, unit_type, natural_key)` constraint, routing the second occurrence to `status = 'QUARANTINED'` with `ERR_DUPLICATE_VIN_IN_BATCH`.
4. **Lock-Free Progress & Exact Reconciliation:** Workers increment per-batch counters in Redis (`HINCRBY batch:prog:{id} valid 997`) for live UI polling. Crucially, **Redis is never trusted for state transitions**—the **Batch Coordinator** transitions `PARSING -> ENRICHING` only when PostgreSQL confirms `COUNT(*) FILTER (WHERE status != 'DONE') == 0` in `batch_chunks` and reconciles exact SQL totals (`total == valid + quarantined`).

```text
[S3 Raw .xlsx] --(SAX Stream, O(1) RAM)--> [Splitter Worker]
                                                 |
            +------------------------+-----------+--------------+
            v                        v                          v
     [Chunk 0: 1..1K]       [Chunk 1: 1K..2K]        [Chunk 149: ..150K]
            |                        |                          |
            +------------------------+--------------------------+
                                     v
     [PG Staging: ON CONFLICT DO NOTHING] + [Redis HINCRBY Progress]
                                     |
 (Crash on Chunk 74? Lease expires -> Worker B resumes Chunk 74 safely!)
```

---

### Deep Dive 2: Asynchronous External Enrichment with Rate-Limit Pacing & Multi-Tier Caching

#### The Bottleneck & Failure Scenario
External insurance data vendors are slow, heterogeneous, and expensive:
- **VIN Decoder (NHTSA/Polk):** Synchronous REST, ~40ms latency, cheap, **immutable data** (a VIN's make/model/GVWR never changes).
- **DMV / MVR Aggregator (LexisNexis / SambaSafety):** Synchronous or async webhook (500ms to 4 hours for rural state DMVs), strict **50–150 TPS merchant cap**, and **$5–$15 per driver pull**.
- **The Noisy-Neighbor & Cost-Explosion Trap:** On Jan 1, MegaCorp uploads 150,000 drivers at 9:00 AM. At 9:01 AM, an SMB broker uploads 25 vans needing immediate coverage. With a plain FIFO queue, the 25-van broker waits 4 hours behind MegaCorp. Worse, if MegaCorp fixes 300 typos and re-uploads the 150,000-row spreadsheet an hour later, naive re-enrichment burns another **$1.2M in duplicate MVR pulls**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct Vendor Calls Inside Validation Workers** | Fewer queues. | Instantly triggers HTTP 429 bans; blocks parser threads on slow MVR webhooks; impossible to fair-share. | Never at commercial scale. |
| **B. Single FIFO Kafka Topic + Static Consumer Pool** | Simple backpressure. | Head-of-line blocking (150K whale starves 25-unit SMB for hours); no per-vendor cost dedup. | Homogeneous single-tenant pipelines. |
| **C. Multi-Tier Deduplicated Cache + Weighted Fair-Share Dispatcher + Per-Vendor Token Buckets** | Cuts vendor bills by 50–90%; guarantees SMB SLOs alongside whales; respects exact vendor TPS caps & async callbacks. | Requires separate fair-share queue/dispatcher and DPPA-compliant cache keys. | **Chosen Approach** (Enterprise FinTech/InsurTech). |

#### Concrete Mechanics
1. **3-Tier Cost-Saving Cache & Deduplication:**
   - **Tier 1 (VIN Specs — Infinite TTL):** Keyed by `vin_prefix_11` (WMI + VDS + model year) in Redis + PG. Achieves **95%+ hit rate**, dropping 2M peak calls to ~100K.
   - **Tier 2 (DMV/MVR — Legally Bounded TTL):** Under DPPA/FCRA rules, an MVR pulled for Tenant A **cannot** be shared with Tenant B. Cache key is strictly `(tenant_id, driver_license_hash, state_code)` with a 30-day TTL and recorded `consent_proof_id`. Re-uploading a corrected spreadsheet hits 99.8% cache—**$0 extra MVR spend**.
   - **Tier 3 (In-Flight Single-Flight Coalescing):** If two concurrent batches for the same tenant contain the same driver, an atomic `INSERT INTO enrichment_requests ... ON CONFLICT DO NOTHING` coalesces both into a single outbound vendor call.
2. **Weighted Fair-Share Scheduling (Deficit Round-Robin):** Instead of dumping all 150K units directly into one FIFO worker queue, chunks enter **tier-isolated Kafka topics** (`enrich.small < 1K`, `enrich.medium 1K-20K`, `enrich.whale > 20K`) or a Redis-backed **Deficit Round-Robin (DRR)** dispatcher allocating e.g. **40% vendor TPS to small/interactive**, **30% to medium**, and **30% to whale batches** (with work-conserving borrowing when other lanes are idle).
3. **Per-Vendor Token Bucket & Async Webhook Bridge:** Outbound calls acquire tokens from a Redis Lua **Token Bucket** per vendor (dynamically throttled via AIMD—halving rate on `HTTP 429`, slowly ramping up on `200 OK`). For async state DMVs that return `202 Pending`, the worker persists `vendor_order_id`, releases the thread immediately, and lets the **Enrichment Webhook Ingress** resume the staging row when the DMV calls back (with a 15-minute reconciliation poller as a safety net).

```text
[Small <1K] --(40%)--+
[Med 1-20K] --(30%)--+-> [DRR Fair-Share] -> [Cache Check (VIN/MVR)]
[Whale 20K+]--(30%)--+      Dispatcher           |            |
                                            Hit (Free)      Miss
                                                 |            v
                                                 |  [Vendor Token Bucket]
                                                 |    (AIMD 429 Pacer)
                                                 |            |
                                                 v            v
                                         [Update Staging] <- [DMV/VIN/API]
```

---

### Deep Dive 3: Deterministic Rating Engine & Partial-Success vs. All-or-Nothing Binding

#### The Bottleneck & Failure Scenario
Insurance pricing is legally regulated—state Departments of Insurance can audit a policy 5 years later and demand proof of *how* a `$184.5M` premium was calculated to the exact penny. Two tricky problems emerge during bulk onboarding:
1. **Binding Semantics vs. The Fleet Volume Discount Cliff:** Commercial fleet pricing is **non-linear**. Suppose a fleet qualifies for `Tier 4 (15% Volume Discount)` at `>= 10,000 vehicles`. A broker uploads `10,050` vehicles in `PARTIAL_BIND` mode (`max_error_pct = 2%`). Validation/MVR quarantines `120` rows (`1.19%`—within threshold), leaving `9,930` valid vehicles. Suddenly the fleet drops into `Tier 3 (10% Discount)`, raising the per-vehicle price on all 9,930 *already-rated* vehicles!
2. **Stale Quotes & Non-Deterministic Drift:** If actuaries deploy a new 2027 rate table while a 150K-row batch is halfway through rating, chunks 0–74 get rated on v3 while chunks 75–149 get rated on v4—producing an illegal, unreproducible Frankenstein quote.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single-Pass Streaming Rating (Rate Each Row as Enriched)** | Low latency; simple pipeline. | Breaks completely on fleet-wide volume tiers, aggregate deductibles, and loss-ratio experience mods. | Personal auto (1–4 cars), not commercial fleets. |
| **B. Hard-Coded Pricing Logic in Microservice** | Fast execution. | Deploying rate changes requires code deploys; impossible to reproduce 2024 quotes in 2027 without running ancient binaries. | Early prototypes only. |
| **C. Immutable Versioned Rating Artifacts + Two-Pass Rating Barrier + Mode-Aware Bind Gate** | Bit-exact historical reproducibility; handles volume cliffs & experience mods cleanly; supports both `ALL_OR_NOTHING` and `PARTIAL_BIND`. | Adds a brief synchronization barrier between Pass 1 and Pass 2. | **Chosen Approach** (Enterprise commercial underwriting). |

#### Concrete Mechanics
1. **Immutable Pinned Rating Artifacts:** When a batch is created, it pins `rate_table_version_id` (an immutable bundle of base rates, territory factors, class tables, and WASM/DSL formula rules). Every calculation uses **integer minor units** with explicit **half-to-even (banker's) rounding** and zero floating-point variance, guaranteeing deterministic replay 10 years later.
2. **Two-Pass Fleet Rating Pipeline:**
   - **Pass 1 (Unit-Level Parallel Rating):** As chunks finish enrichment, workers compute each vehicle's standalone `unit_premium_minor` (VIN symbol × territory × driver MVR tier × coverage limits) in parallel across 150 chunks.
   - **Pass 2 (Fleet-Level Aggregate Barrier):** Once all chunks complete Pass 1, the **Fleet Aggregator** evaluates the binding gate:
     - If `binding_mode == ALL_OR_NOTHING` and `quarantined > 0` -> transition batch to `REMEDIATION_REQUIRED` (quote blocked; broker fixes only the failed rows via delta upload and resumes).
     - If `binding_mode == PARTIAL_BIND` and `(quarantined / total_rows) <= max_error_pct` -> compute fleet-wide modifiers (`fleet_tier_discount`, `experience_mod_factor`, `aggregate_loss_limit`) using the **exact eligible count (`9,930`)**, apply `fleet_adj_minor` in a vectorized SQL batch update across staging chunks, and seal an immutable `accepted_quote_hash = SHA256(rate_table_version_id || eligible_count || total_premium_minor || unit_merkle_root)`.
3. **Quarantine Delta Remediation (No Full Re-Upload):** For the 320 quarantined rows (or if the volume cliff makes the broker want to fix those 120 rows before binding), the broker downloads `bat_991a_err.csv`, edits just those rows, and submits a **Delta Patch** (`POST /batches/bat_991a/remediate`). Only those rows re-run validation/enrichment, then Pass 2 re-runs in `< 5 seconds` to recalculate the fleet tier and issue a fresh `accepted_quote_hash`.

```text
[Enriched Chunks 0..149] --(Parallel Pass 1)--> [Unit Base Premiums]
                                                        |
                                             (All Chunks Complete)
                                                        v
                                         +--------------+--------------+
                                         | Pass 2: Fleet Bind Gate     |
                                         | Check mode & max_error_pct  |
                                         +------+---------------+------+
                                                |               |
                       (Fail / All-or-Nothing)  |               | (Pass)
                                                v               v
                                     [REMEDIATION_REQ]  [Apply Fleet Tier
                                     (Delta Fix CSV)     & Seal Quote Hash]
```

---

### Deep Dive 4: Bi-Temporal Policy Versioning & Effective-Dated Endorsements

#### The Bottleneck & Failure Scenario
Enterprise fleets change daily—buying 50 trucks, selling 30, swapping drivers—and brokers frequently report changes **weeks late**. Consider this real-world sequence:
- **Jan 1:** Policy bound for VIN `ABC` effective `[Jan 1, Dec 31)`.
- **Jan 10:** Truck `ABC` gets into a collision at 2:00 PM.
- **Jan 12:** Claims adjuster checks coverage -> VIN `ABC` is covered -> Claim approved.
- **Jan 15:** Fleet manager submits a **backdated endorsement** claiming VIN `ABC` was sold on **Jan 5** (requesting a refund from Jan 5 onward), OR alternatively adds a newly acquired truck `XYZ` backdated to **Jan 1**.

If you overwrite `policy_units` in place, you destroy the evidence of what your system knew on Jan 12 (regulatory violation during litigation/audits). Worse, if two endorsements arrive **out of order** (an endorsement effective Jan 20 arrives before one effective Jan 10), naive versioning corrupts the timeline or creates overlapping active policies for the same VIN.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Mutable Current Table + Audit Trigger Log** | Easy `SELECT` for current state. | Reconstructing "state effective on Jan 10 as known on Jan 12" requires slow, error-prone audit log replay; cannot enforce non-overlap constraints. | Basic CRUD apps, not regulated insurance. |
| **B. Uni-Temporal Effective Dating Only (`valid_from`, `valid_to`)** | Handles future/past effective dates. | Backdated edits overwrite historical knowledge; fails SOX/DOI "as-of" audit queries. | Pricing catalogs without retroactive dispute audits. |
| **C. True Bi-Temporal Modeling (`effective_range` × `system_range`) + PostgreSQL GiST Exclusion** | Exact point-in-time AND as-of time-travel queries in one indexed SQL read; DB mathematically guarantees zero overlapping active coverage. | Requires disciplined interval-splitting logic on retroactive endorsements. | **Chosen Approach** (Gold standard in insurance & banking). |

#### Concrete Mechanics
Every row in `policy_unit_versions` occupies a rectangle in 2D time:
- **Effective Time (`effective_range`):** When coverage is legally in force in the real world.
- **System Time (`system_range`):** When the insurer's database believed that version was true (`[recorded_at, infinity)` for current belief).

```text
System Time (When Recorded)
  ^
  |  Jan 15+ | [V2: Covered Jan1..Jan5) | [V3: Removed Jan5..Dec31) |
  |          +--------------------------+---------------------------+
  |  Jan 1.. | [V1: Covered Jan 1 .. Dec 31)  (superseded Jan 15)   |
  |  Jan 15  +------------------------------------------------------+
  +------------------------------------------------------------------->
            Jan 1       Jan 5        Jan 10                    Dec 31
                         Effective Time (Real-World Coverage)

  Query A (Effective=Jan 10, AsOf=Jan 12) -> Hits V1 -> COVERED!
  Query B (Effective=Jan 10, AsOf=Jan 16) -> Hits V3 -> NOT COVERED!
```

1. **Atomic Interval Splitting on Retroactive Endorsement:** Inside a single shard transaction (locking `(tenant_id, policy_id, natural_key)` via advisory/row lock), the Endorsement Engine:
   - Closes `V1`'s system time: `UPDATE ... SET system_range = tstzrange(lower(system_range), $now)` (the *only* permitted field update, preserving full history).
   - Inserts `V2` covering `[Jan 1, Jan 5)` with `system_range = [$now, infinity)` and `is_active_coverage = TRUE`.
   - Inserts `V3` covering `[Jan 5, Dec 31)` with `system_range = [$now, infinity)` and `is_active_coverage = FALSE`.
2. **Handling Out-of-Order Endorsements & Fraud Guardrails:**
   - If an endorsement effective Jan 10 arrives *after* an endorsement effective Jan 20, the engine splits the `[Jan 1, Jan 20)` interval cleanly while preserving `[Jan 20, Dec 31)` (or flags a conflict if both modify the exact same coverage field, routing to underwriter review).
   - **Anti-Fraud ("Coverage Shopping") Guardrail:** Any backdated addition or retroactive removal crossing a date with an **open FNOL/claim** (checked via Claims Service hook) or exceeding a configurable lookback threshold (e.g., `> 14 days`) automatically blocks self-service binding and routes to an **Underwriting Referral Queue** requiring dual approval + Statement of No Loss (SNL).
3. **Pro-Rata Endorsement Premium Delta:** Compute exact day-level (or second-level) earned vs. unearned premium delta (`(remaining_days / 365) * (new_annual - old_annual)`) and emit an immutable adjustment event to the Billing Ledger without mutating the original policy invoice.

---

### Deep Dive 5: Bulk Policy Commit, COI Document Fan-Out & Financial Ledger Handoff

#### The Bottleneck & Failure Scenario
The broker clicks **Bind Policy** on a 150,000-vehicle fleet at 4:00 PM on Dec 31 for coverage starting at midnight. Three bottlenecks erupt simultaneously:
1. **Mega-Transaction WAL & Lock Stall:** Inserting 150,000 rows into `policy_unit_versions` plus updating GiST indexes in a single giant PostgreSQL transaction holds locks for 30–90 seconds, bloats WAL replication lag, and can trip statement timeouts.
2. **Document Generation Storm:** Every commercial vehicle legally needs a state-specific **Auto ID Card** and enterprise **Certificate of Insurance (COI)** PDF (plus electronic DMV SR-22/liability filings). Rendering 150,000 PDFs synchronously takes hours.
3. **Dual-Write Consistency with Billing & Claims:** If we bind the policy in PostgreSQL but crash before notifying the Billing Ledger (`$184.5M` Accounts Receivable) or updating the Claims Coverage Cache, trucks drive legally insured while the insurer bills `$0`—or claims wrongly denies a covered accident.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Giant SQL Transaction + Sync PDF/Billing Calls** | Conceptually atomic. | Guaranteed timeouts, replication lag spikes, and partial failure across external PDF/billing services. | Small fleets (<500 vehicles). |
| **B. Chunked Staged Commit + Atomic Master Policy Activation Pointer + Outbox Fan-Out** | Sub-second visibility flip for all 150K units; zero long DB locks; guaranteed delivery to Billing, COIs, and Claims Cache. | Requires `policy_activations` pointer join/check during commit window. | **Chosen Approach** (Mega-fleet scale). |

#### Concrete Mechanics
1. **Pointer-Flip Atomic Activation (Zero Mega-Locks):**
   - Instead of one 150K-row transaction, commit workers copy staging chunks into `policy_unit_versions` in **150 small 1,000-row transactions** tagged with `endorsement_id = bat_991a` and `activation_state = 'PENDING_COMMIT'`. None of these rows are visible to coverage readers yet.
   - Once all 150 chunks finish (`batch_chunks` commit stage = 100% `DONE`), a **single tiny 5ms ACID transaction** flips the master endorsement row `policy_endorsements.status = 'ACTIVE'`, transitions `onboarding_batches.status = 'BOUND'`, and writes three events to `outbox_events`: `policy.bound` (triggers Coverage Cache hydration), `billing.premium_booked` (immutable AR + broker commission double-entry journal), and `coi.batch_requested`.
2. **Lazy + Priority COI PDF Fan-Out:** Immediately issue the **Master Fleet COI** (1 document covering the whole enterprise) within 10 seconds so the broker has proof of coverage. Fan out the 150,000 individual vehicle ID cards across an autoscaling headless-PDF worker pool (rendering HTML/SVG templates -> S3), with **on-demand priority bypass**: if a driver requests their specific VIN's ID card in the mobile app before the batch reaches it, render and cache that VIN on-the-fly in `< 500ms`.
3. **Double-Entry Financial Handoff:** The `billing.premium_booked` event carries `idempotency_key = "book:{policy_id}:{endorsement_id}"` so the downstream Billing Ledger posts balanced entries (`DR Accounts Receivable / CR Unearned Premium Liability` + `DR Broker Commission Expense / CR Commission Payable`) exactly once.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **DMV/MVR Vendor Outage (4+ Hours on Dec 31)** | Fleet renewals miss midnight binding deadline; trucks legally grounded. | **Circuit Breaker** pauses MVR token bucket; offer underwriter-approved **Provisional Binding (Subjectivity Clause)** where vehicles bind immediately on VIN + fleet history with a 15-day subjectivity window to clear pending MVRs asynchronously. |
| **Worker Crash Mid-Parse / Mid-Commit** | Stuck batches or duplicate rows. | `batch_chunks` lease timeouts (`2 min`) automatically reassign uncompleted chunks; every write uses deterministic `ON CONFLICT DO NOTHING` keyed by `(batch_id, row_num)`. |
| **Malformed / Malicious `.xlsx` (ZIP Bomb)** | OOM crash or CPU exhaustion across parser fleet. | Enforce strict pre-parse S3 size caps (e.g., `<= 250 MB`), ZIP inflation-ratio limits (`max 100:1`), row caps (`250K`), and isolate parsers in ephemeral memory-capped containers with zero DB superuser privileges. |
| **Coverage Read Cache Outage / Stale Read** | Claims adjuster sees outdated coverage during a retroactive endorsement. | Outbox CDC pushes invalidations to Redis within `< 2s`. On Redis failure, Coverage Service fails over seamlessly to PostgreSQL Read Replicas (with connection-pool bulkheads); all coverage responses return `policy_version_etag` and `as_of_timestamp`. |
| **Rating Engine Bug Underprices Fleet by 50%** | Multi-million dollar underwriting loss locked into legal contracts. | **Underwriting Guardrail Gate:** Any batch whose aggregate rate-per-vehicle deviates `> 20%` from prior-term expiring rate or actuarial benchmark auto-freezes in `UNDERWRITER_REVIEW` instead of allowing straight-through `:bind`. |

### Resiliency Patterns
- **Multi-Tenant Bulkheads:** Partition Kafka topics and worker pools by fleet tier (`Small/Interactive`, `Mid-Market`, `Mega-Fleet`) so a 250K-row Fortune 500 renewal can never degrade interactive API latency for smaller brokers.
- **Dead-Letter Queues (DLQs) & Selective Replay:** Poison-pill enrichment responses (e.g., unexpected state DMV XML schema change) move to a vendor-specific DLQ after exponential backoff + jitter without blocking healthy rows; once the parser patch deploys, operators replay only the DLQ messages.
- **Idempotency Everywhere:** Every boundary—S3 upload, chunk parse, vendor MVR pull, Pass-2 rating seal, policy pointer flip, and billing ledger posting—is keyed by deterministic business identity, making every stage safely re-entrant.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Correctness (P0):* Row accounting mismatch (`total != valid + quarantined`), GiST overlap rejection count, duplicate MVR billable calls per `(tenant_id, license_hash)` within 24h, and unmatched outbox lag (`> 60s`).
  - *Health:* Chunk throughput (rows/sec), vendor HTTP 429 rate & p99 latency, enrichment cache hit ratios (VIN target `> 92%`, MVR target `> 30%` on re-uploads), and Coverage Lookup p99 (`< 20ms`).
- **End-to-End Lineage Tracing:** Propagate `(tenant_id, batch_id, chunk_index, endorsement_id)` across logs, Kafka headers, vendor correlation IDs, and PostgreSQL audit tables so any single VIN's journey from spreadsheet line `#48,291` to bound policy & COI PDF is traceable in one query.
- **DPPA / FCRA & PII Security:** Driver license numbers and SSNs are encrypted at rest via per-tenant **KMS envelope encryption** and masked in logs/error CSVs (showing only last 4 chars). Every outbound MVR request writes an immutable **Permissible Purpose Audit Record** (`actor_id`, `tenant_id`, `consent_ref`, `timestamp`) retained in S3 Object Lock (WORM) storage for 10+ years.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A broker uploads a 25 MB `.xlsx` file that turns out to be a 10 GB XML bomb or contains broken Excel formulas (`#REF!`, scientific notation corrupting 17-digit VINs). How do you handle it?**
> Never parse `.xlsx` directly on API servers or trust cell formulas blindly. In isolated, memory-capped streaming workers using SAX XML parsing, enforce a hard **uncompressed byte ceiling** (e.g., 1.5 GB) and inflation-ratio guard before extracting rows. Read cached formula values as raw strings, reject scientific-notation/truncated VINs via the strict ISO 3779 17-character alphanumeric + Position-9 check-digit validator, and report exact `(sheet_name, row_num, column)` diagnostics in the downloadable error CSV.

**Q2: In `PARTIAL_BIND` mode, what if quarantining 120 bad vehicles drops the fleet from 10,050 to 9,930 vehicles—knocking it below the 10,000-vehicle volume discount tier?**
> Because our Rating Engine uses a **Two-Pass Architecture**, Pass 2 always computes fleet-wide volume tiers strictly from the **post-validation eligible count (`9,930`)**, never the raw uploaded row count. We surface a prominent `TIER_DOWNGRADE_WARNING` banner in the quote summary ("120 quarantined rows moved this fleet from Tier 4 to Tier 3, increasing premium by +$420K") and let the broker submit a fast **Delta Remediation** for just those 120 rows before sealing the final `accepted_quote_hash`.

**Q3: How do you stop a dishonest fleet manager from backdating a vehicle addition *after* an uninsured truck gets into an accident yesterday?**
> Enforce an **Anti-Fraud Retroactive Endorsement Gate**. Any endorsement with `effective_at < NOW() - grace_window` (e.g., > 24h or > 7 days per contract tier) automatically queries the Claims/FNOL service for that VIN/driver and blocks straight-through binding. It transitions to `UNDERWRITER_REFERRAL`, requiring a signed **Statement of No Loss (SNL)** document, underwriter dual-approval, and immutable logging of both `effective_at` and `recorded_at` in our bi-temporal table so fraud investigators have airtight proof.

**Q4: What if an enterprise customer already binds 100K vehicles on Jan 1, and on Jan 2 uploads another 100K-row "Full Replacement Roster" (instead of a delta) containing 98K unchanged vehicles, 2K additions, and 2K removals?**
> Support an explicit `upload_mode = FULL_SNAPSHOT_DIFF | DELTA_OPERATIONS`. In `FULL_SNAPSHOT_DIFF` mode, after staging the 100K rows, run a set-based SQL diff (`FULL OUTER JOIN` on `natural_key`) against the currently active `policy_unit_versions` slice (`upper_inf(system_range) AND effective_range @> $effective_at`). Emit `NO_OP` for the 98K unchanged units (zero re-enrichment, zero new version rows, zero wasted MVR cost), and generate bi-temporal endorsement versions exclusively for the 2K additions, 2K removals, and modified fields.

**Q5: How do you handle state DMV/MVR delays when 5% of drivers (rural state DMVs) take 24 hours to return results, threatening a midnight policy effective deadline?**
> Decouple **Enrichment Completeness** from **Binding Eligibility** using insurance-native **Subjectivity Rules**. If 95% of drivers are cleared and the remaining 5% are `VENDOR_PENDING` (not `FAILED`), the underwriter or pre-approved rule can bind the fleet at midnight with `driver_status = PROVISIONAL_PENDING_MVR` using an average fleet risk surcharge. When the async DMV webhook arrives 18 hours later, a lightweight automated post-bind endorsement adjusts the final premium or flags excluded high-risk drivers.

**Q6: How do you scale PostgreSQL if a single mega-enterprise tenant (e.g., Amazon/UPS with 500K vehicles and daily telematics/endorsement churn) becomes a hot shard?**
> Keep `tenant_id` as the default shard key for SMB/mid-market tenants (giving fast cross-policy reporting), but assign **dedicated physical shards** (silo isolation) to mega-enterprise tenants and sub-partition their `policy_unit_versions` and `staging_fleet_units` tables by **hash of `policy_id` or `natural_key` (VIN)** plus time-based archival of superseded system-time slices (`NOT upper_inf(system_range)`) older than 24 months to cold partitioned tables / S3 Iceberg.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Presigned **S3 Streaming Ingress** -> Deterministic **1K-Row Chunks** -> **Fair-Share Paced Enrichers** -> **2-Pass Rating** -> **Bi-Temporal PG** + **Redis Coverage Plane**. |
| **Bulk Ingestion & Resumption** | Direct S3 upload + `O(1)` RAM SAX/CSV splitter; deterministic `(batch_id, chunk_index)` leases + `ON CONFLICT DO NOTHING` staging; Redis progress counters reconciled by SQL. |
| **External Enrichment** | 3-tier cache (immutable VIN 95%+ hit, DPPA-scoped `(tenant, license)` MVR TTL, single-flight dedup) + **DRR Fair-Share** queues + **AIMD per-vendor Token Buckets**. |
| **Rating & Binding Modes** | Pinned immutable `rate_table_version_id` + integer minor-unit math; **2-Pass Rating** (unit pass -> fleet volume-tier barrier) supporting `ALL_OR_NOTHING`, `PARTIAL_BIND`, and delta remediation. |
| **Bi-Temporal Versioning** | Append-only `policy_unit_versions` with `effective_range` × `system_range`; PostgreSQL **GiST exclusion** prevents overlapping active coverage; supports `effective_at` + `as_of` audit time-travel. |
| **Mega-Fleet Commit & Fan-Out** | 1K-row staged chunk inserts + **5ms master pointer-flip ACID commit** + **Transactional Outbox** -> Billing Double-Entry Ledger, Coverage Cache, and lazy/priority COI PDF generation. |
| **Claims Coverage Read Path** | Dedicated **Redis Cluster** (`~4 GB` active pointers) + PG Read Replicas serving `< 20ms` p99 live checks, completely isolated from onboarding write bursts. |
| **Compliance & Guardrails** | DPPA/FCRA permissible-purpose WORM audit logs, KMS field-level PII encryption, anti-fraud backdated FNOL checks, and underwriting rate-deviation circuit breakers. |
