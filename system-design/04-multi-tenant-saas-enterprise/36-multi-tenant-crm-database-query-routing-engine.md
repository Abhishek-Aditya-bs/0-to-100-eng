# Design a Multi-Tenant CRM Database & Query Routing Engine (Noisy-Neighbor Isolation)

> **Target Context:** Multi-Tenant Cloud SaaS (Salesforce, Microsoft Dynamics 365, Intuit, Adobe)

---

## 1. Problem Overview & Core Architectural Tension

A Multi-Tenant CRM Database & Query Routing Engine powers enterprise SaaS platforms where **100,000+ independent organizations** share cloud compute and storage while each tenant freely customizes its own data model—adding custom objects (`Invoice__c`), custom fields, lookup relationships, and ad-hoc declarative queries (like Salesforce SOQL or OData) on the fly. Beneath the hood, the engine must route every request to the right tenant shard ("Pod" or "Cell"), compile logical CRM queries into high-performance physical SQL, and enforce ironclad compute and security isolation across wildly unequal tenants.

Three core architectural tensions make this system uniquely difficult at scale:

1. **Multi-Tenant Cost Efficiency vs. Strict Noisy-Neighbor Isolation:** Packing thousands of SMB tenants onto shared databases achieves the unit economics of SaaS. Yet enterprise SaaS exhibits extreme power-law skew—a single Fortune 500 "whale" tenant can hold **500x more data and QPS** than an average tenant. Without multi-layer bulkheads, one unindexed report or bulk CSV import from a single tenant saturates shared CPU, IOPS, and connection pools, degrading thousands of innocent neighbors.
2. **Dynamic Per-Tenant Schema Flexibility vs. Relational Query Performance:** Tenants expect to add custom fields and indexes in seconds with zero downtime. Issuing physical `ALTER TABLE` statements or creating millions of tenant-specific tables destroys relational database catalogs and locks live traffic; conversely, naive schemaless JSON blobs or Entity-Attribute-Value (EAV) tables cripple B-Tree indexing and blind the native database query planner.
3. **Physical Co-Location vs. Zero-Trust Tenant Boundary Enforcement:** When multiple tenants share database instances, connection pools, caches, and async workers, a single missing `WHERE tenant_id = ?` predicate, stale pooled session state, or unscoped cache key becomes an existential cross-tenant data breach.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Dynamic Custom Metadata & Online Indexing:** Allow each tenant to create custom objects, custom fields (typed strings, numbers, dates, lookups), and custom indexes online in `< 5s` without locking shared tables or running physical DDL.
2. **Declarative CRM Query Engine:** Parse, authorize, optimize, and execute tenant-scoped queries (filters, sorting, parent-child joins, cursor pagination) using per-tenant data statistics rather than global shared-table statistics.
3. **Cell-Aware Query Routing:** Dynamically route every read/write request to the authoritative Cell (Pod) and primary/replica database hosting that tenant, honoring live routing epochs.
4. **Multi-Layer Noisy-Neighbor Isolation & Governor Limits:** Enforce per-tenant rate limits, concurrency semaphores, connection pool bulkheads, query CPU/memory/row-scan budgets, and isolated async bulk queues.
5. **Live Tenant Cell Migration:** Seamlessly migrate a fast-growing tenant from a shared Cell to a dedicated silo Cell (or rebalance hot Cells) with near-zero downtime and zero data loss.
6. **Zero-Trust Security & Compliance:** Enforce defense-in-depth tenant boundaries down to the storage layer (DB Row-Level Security), per-tenant Customer-Managed Encryption Keys (CMK/BYOK), and immutable audit logging.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Isolation & Security (Top Priority)** | **Zero cross-tenant data leaks** (enforced at Gateway, AST Rewriter, Connection Pool, and DB RLS); noisy-neighbor impact capped at **`< 1%` p99 latency drift** on co-located tenants. |
| **Scale & Skew** | **120,000+ active tenants** spanning a **500x whale-vs-average skew** in both storage volume and QPS. |
| **Latency** | Point CRUD: `< 30ms` p99; Selective indexed CRM query: `< 150ms` p99; Metadata change visibility: `< 5s`. |
| **Availability & Blast Radius** | **99.99% per Cell**; failure of a single Cell impacts `<= 2–3%` of the global tenant fleet (strict Cell fault containment). |
| **Consistency Model** | **Strong consistency (Read-Your-Writes)** for single-tenant OLTP writes and metadata updates; bounded eventual consistency (`< 500ms`) for analytics read replicas and secondary search. |
| **Live Migration SLO** | **RPO = 0** (zero lost writes); cutover write-pause window **`< 5 seconds`**; instant rollback capability during soak. |

### Out of Scope
- Full-text fuzzy search and semantic vector search (delegated asynchronously via CDC to a tenant-partitioned OpenSearch/Lucene tier).
- Long-term BI Data Warehouse / OLAP lakehouse analytics (exported via CDC to Parquet/Iceberg).
- Visual CRM workflow automation, UI page layout rendering, and external webhook marketplace hosting.

---

## 3. Back-of-the-Envelope Estimations

Assume a global enterprise SaaS platform at **Salesforce / Dynamics 365** scale with **120,000 active tenants** exhibiting classic **500x whale-vs-average skew**:

| Tenant Tier | Count (% Fleet) | Avg Rows / Tenant | Total Rows | Avg QPS / Tenant | Total Avg QPS |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **SMB** | 114,000 (95.0%) | 20,000 | 2.28B | 0.5 QPS | 57,000 QPS |
| **Mid-Market** | 5,880 (4.9%) | 500,000 | 2.94B | 10 QPS | 58,800 QPS |
| **Enterprise Whales** | 120 (0.1%) | **50,000,000** | **6.00B** | **1,000 QPS** | **120,000 QPS** |
| **Platform Total** | **120,000 (100%)** | **~93K avg (500x skew)** | **~11.2B rows** | **~2.0 avg (500x skew)** | **~236K avg / ~750K peak** |

| System Resource | Calculation | Estimate |
| :--- | :--- | :--- |
| **Peak Read / Write Split** | 80% reads / 20% writes at ~3.2x peak multiplier | **~600K Read QPS / ~150K Write QPS** |
| **Active OLTP Storage** | 11.2B rows x ~1 KB logical + 2.2x B-Tree/MVCC overhead | **~35 TB active (~70 TB over 5 yrs)** |
| **Cell / Pod Fleet Sizing** | Shared Cell: ~4,000 SMB/Mid tenants (~1.5 TB, 10K peak QPS); Dedicated Silo: 1–3 Whales per Cell | **~30 Shared Cells + ~60 Silo Cells (~90 Cells)** |
| **Global Routing Directory** | 120K tenants x 2 KB routing & epoch metadata | **~240 MB** (fits 100% in every Router's RAM!) |
| **Per-Cell Metadata & Histograms** | 4,000 tenants/Cell x 50 KB custom schemas + stats | **~200 MB / Cell** (100% in-memory LRU cache) |

### Architectural Implications
- **500x Skew Forces a Hybrid Cell-Based Topology:** Just **0.1% of tenants (120 Whales)** generate **>50% of total rows and QPS**. Putting them on shared databases guarantees constant noisy-neighbor meltdowns, while giving 114,000 SMBs dedicated databases wastes 95% of provisioned compute. We must combine **Shared-Schema Cells** for SMB/Mid-Market with **Dedicated Silo Cells** for Whales, plus automated **Live Cell Migration** as tenants grow.
- **Zero-Hop Routing via L1 RAM Cache:** At **240 MB**, the entire global `tenant_id -> cell_id` directory fits trivially inside the local memory of every stateless Query Router, eliminating a central lookup hop on the 750K QPS hot path.
- **In-Memory Query Compilation:** At **~200 MB per Cell**, every tenant's custom object schemas and selectivity histograms fit comfortably in local Query Engine RAM, allowing sub-millisecond SOQL-to-SQL rewriting before touching PostgreSQL.

---

## 4. Core Entities & Data Model

Traditional RDBMS schemas fail when 120,000 tenants each define 100 custom objects and 500 custom fields (12M logical tables!). Inspired by Salesforce's **Universal Data Table (UDT)** architecture, we separate *logical tenant metadata* from a fixed set of *physical shared tables* inside each Cell.

### Storage Engine Selection
| Component | Engine | Justification |
| :--- | :--- | :--- |
| **Global Tenant Directory (Control Plane)** | **CockroachDB / Spanner** (or Raft-backed PostgreSQL) | Globally consistent source of truth for `tenant_id -> cell_id`, `routing_epoch`, and live migration state machine. |
| **Cell OLTP Data & Metadata Store** | **PostgreSQL (Multi-AZ Primary + Read Replicas)** | Strong ACID transactions across data + pivot indexes, native **Row-Level Security (RLS)**, composite B-Tree indexes, and WAL logical replication for live Cell migrations. |
| **Cell Metadata & Histogram Cache** | **Local Process LRU + Cell-Local Redis** | Sub-millisecond schema/histogram lookups; strictly scoped per Cell so a Redis fault never crosses Cell boundaries. |
| **Async Bulk & Backfill Queues** | **Cell-Scoped Kafka / Partitioned Queue** | Supports **Shuffle Sharding** for bulk CSV imports and online custom index backfills without stalling interactive API traffic. |

### Concrete Schema Outline

```sql
-- ============================================================================
-- CONTROL PLANE: Global Tenant Directory (Strongly Consistent)
-- ============================================================================
CREATE TABLE tenant_directory (
  tenant_id        UUID        PRIMARY KEY,
  cell_id          VARCHAR(32) NOT NULL,  -- e.g., 'us-east-cell-07' or 'silo-acme'
  isolation_tier   VARCHAR(16) NOT NULL,  -- 'SHARED' | 'DEDICATED_SILO'
  migration_state  VARCHAR(24) NOT NULL,  -- 'ACTIVE'|'SNAPSHOT'|'CATCHUP'|'DRAINING'
  target_cell_id   VARCHAR(32),           -- Populated during live migration
  routing_epoch    BIGINT      NOT NULL DEFAULT 1, -- Monotonic fencing token!
  kms_key_arn      TEXT        NOT NULL,  -- Tenant CMK / BYOK for envelope crypto
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- DATA PLANE (Inside Each Cell's PostgreSQL): Metadata + Universal Data Table
-- ============================================================================

-- 1. Logical Custom Objects & Fields Catalog (Cached in Query Engine RAM)
CREATE TABLE mt_objects (
  tenant_id   UUID        NOT NULL,
  obj_id      CHAR(3)     NOT NULL,  -- Compact prefix e.g., '001'=Account, 'a01'=Custom
  api_name    VARCHAR(80) NOT NULL,  -- e.g., 'Deal__c'
  PRIMARY KEY (tenant_id, obj_id),
  UNIQUE (tenant_id, api_name)
);

CREATE TABLE mt_fields (
  tenant_id   UUID        NOT NULL,
  obj_id      CHAR(3)     NOT NULL,
  field_num   SMALLINT    NOT NULL,  -- Maps to mt_data.val{field_num} (0..499)
  api_name    VARCHAR(80) NOT NULL,  -- e.g., 'Stage__c', 'CloseDate__c'
  data_type   VARCHAR(16) NOT NULL,  -- 'STRING'|'NUMBER'|'DATE'|'LOOKUP'|'CLOB'
  index_state VARCHAR(16) NOT NULL DEFAULT 'NONE', -- 'NONE'|'BACKFILL'|'READY'
  PRIMARY KEY (tenant_id, obj_id, field_num),
  UNIQUE (tenant_id, obj_id, api_name)
);

-- 2. Universal Data Table (UDT) — Flex Columns Hold All Tenant Records
-- Partitioned by HASH(tenant_id) across 32 local partitions per Shared Cell
CREATE TABLE mt_data (
  tenant_id   UUID        NOT NULL,
  obj_id      CHAR(3)     NOT NULL,
  record_id   UUID        NOT NULL,
  name        VARCHAR(255),
  val0        TEXT,  -- Flex columns mapped via mt_fields.field_num
  val1        TEXT,  -- (Up to val499; NULL columns cost ~1 bit in PG null bitmap!)
  -- ... val2..val499 ...
  version     INT         NOT NULL DEFAULT 1, -- Optimistic locking
  is_deleted  BOOLEAN     NOT NULL DEFAULT FALSE,
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, obj_id, record_id)
) PARTITION BY HASH (tenant_id);

-- 3. Typed Pivot Index Table — Enables Fast Native B-Tree Range/Equality Scans!
-- Populated synchronously in the same ACID txn whenever mt_fields.index_state != 'NONE'
CREATE TABLE mt_indexes (
  tenant_id   UUID        NOT NULL,
  obj_id      CHAR(3)     NOT NULL,
  field_num   SMALLINT    NOT NULL,
  str_val     VARCHAR(255),          -- Populated for STRING / LOOKUP fields
  num_val     NUMERIC(18,4),         -- Populated for NUMBER / CURRENCY fields
  date_val    TIMESTAMPTZ,           -- Populated for DATE / DATETIME fields
  record_id   UUID        NOT NULL
);
CREATE INDEX idx_pivot_str  ON mt_indexes (tenant_id, obj_id, field_num, str_val, record_id)
  WHERE str_val IS NOT NULL;
CREATE INDEX idx_pivot_num  ON mt_indexes (tenant_id, obj_id, field_num, num_val, record_id)
  WHERE num_val IS NOT NULL;
CREATE INDEX idx_pivot_date ON mt_indexes (tenant_id, obj_id, field_num, date_val, record_id)
  WHERE date_val IS NOT NULL;

-- 4. Per-Tenant Selectivity Histograms (Drives Custom Query Optimizer!)
CREATE TABLE mt_tenant_stats (
  tenant_id      UUID        NOT NULL,
  obj_id         CHAR(3)     NOT NULL,
  field_num      SMALLINT    NOT NULL,
  total_rows     BIGINT      NOT NULL,
  ndv            BIGINT      NOT NULL, -- Number of distinct values
  mcv_json       JSONB,                -- Most Common Values & exact frequencies
  hist_bounds    JSONB,                -- Equi-depth histogram bucket boundaries
  refreshed_at   TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (tenant_id, obj_id, field_num)
);

-- 5. Zero-Trust Row-Level Security (Enforced on EVERY tenant table!)
ALTER TABLE mt_data    ENABLE ROW LEVEL SECURITY;
ALTER TABLE mt_data    FORCE  ROW LEVEL SECURITY;
CREATE POLICY rls_tenant_iso ON mt_data
  USING (tenant_id = NULLIF(current_setting('app.current_tenant_id', true), '')::uuid)
  WITH CHECK (tenant_id = NULLIF(current_setting('app.current_tenant_id', true), '')::uuid);
```

> **Why PostgreSQL's `NULL` bitmap makes wide UDTs cheap:** A 500-column `mt_data` table where an SMB object uses only 15 fields does *not* waste space on 485 empty columns—PostgreSQL stores `NULL`s as 1 bit each in the tuple header (~63 bytes total) and omits them completely from the tuple payload. Large text/JSON blobs spill to an `mt_clobs` overflow table.

---

## 5. API & System Interface Contract

Every external request authenticates via `Authorization: Bearer <JWT>` (or mTLS). **`tenant_id` is extracted exclusively from the cryptographically verified JWT claims**—any tenant identifier in the URL or JSON body is ignored or rejected on mismatch.

### 1. Create Custom Field & Online Index (Zero-DDL Metadata API)
```http
POST /v1/metadata/objects/Deal__c/fields
Authorization: Bearer <signed_jwt_with_tenant_id>
Idempotency-Key: meta_deal_stage_idx_01
```
**Request:**
```json
{
  "api_name": "Stage__c",
  "data_type": "STRING",
  "indexed": true
}
```
**Response (`202 Accepted` — field immediately writable, index backfilling online):**
```json
{
  "obj_id": "a01",
  "field_num": 14,
  "api_name": "Stage__c",
  "index_state": "BACKFILL",
  "backfill_job_id": "job_9821a"
}
```

### 2. Upsert CRM Record (Optimistic Concurrency & Idempotency)
```http
PUT /v1/data/Deal__c/records/rec_88412
Idempotency-Key: deal_upsert_88412_v7
If-Match: "version-6"
```
**Request:**
```json
{
  "Name": "Acme Global Renewal",
  "Stage__c": "Closed Won",
  "Amount__c": 450000.00,
  "CloseDate__c": "2026-12-15T00:00:00Z"
}
```
**Response (`200 OK`):**
```json
{
  "record_id": "rec_88412",
  "version": 7,
  "updated_at": "2026-12-21T16:40:12Z"
}
```

### 3. Execute Declarative CRM Query (SOQL-Style + Keyset Cursor Pagination)
```http
POST /v1/query
Authorization: Bearer <signed_jwt>
X-Read-Preference: PRIMARY | REPLICA_OK
```
**Request:**
```json
{
  "query": "SELECT Id, Name, Amount__c FROM Deal__c WHERE Stage__c = 'Closed Won' AND CloseDate__c >= '2026-01-01' ORDER BY CloseDate__c DESC",
  "page_size": 200,
  "cursor": null
}
```
**Response (`200 OK` with Governor Budget Telemetry Headers):**
```http
X-Tenant-Cell: us-east-cell-07
X-Query-Plan: PIVOT_IDX(field_num=14, est_rows=1420)
X-Governor-Row-Budget-Remaining: 198580
```
```json
{
  "records": [{ "Id": "rec_88412", "Name": "Acme Global Renewal", "Amount__c": 450000.00 }],
  "next_cursor": "eyJ2YWwiOiIyMDI2LTEyLTE1IiwiaWQiOiJyZWNfODg0MTIifQ==",
  "has_more": true
}
```

### 4. Trigger Live Tenant Cell Migration (Internal Control Plane API)
```http
POST /internal/v1/control-plane/migrations
Idempotency-Key: mig_acme_cell07_to_silo88
```
**Request:**
```json
{
  "tenant_id": "tnt_acme_991",
  "source_cell_id": "us-east-cell-07",
  "target_cell_id": "us-east-silo-88",
  "max_cutover_pause_ms": 5000
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture isolates blast radius and noisy neighbors using **stateless Cell-Aware Query Routers**, a **Global Control Plane** (off the hot path via L1 caching), and **autonomous Cells (Pods)** that each contain their own Query Engine, Bulkhead Connection Pooler, PostgreSQL cluster, local Redis, and Shuffle-Sharded Async Workers.

```text
                       +----------------------------+
                       | Edge API Gateway (mTLS/JWT)|
                       | (Auth, Tenant Extract, RL) |
                       +-------------+--------------+
                                     |
        +----------------------------v----------------------------+
        |     Stateless Cell-Aware Query Router Fleet             |
        | [L1 Routing Cache: 240MB] + [Per-Tenant Semaphores]     |
        +-----+----------------------+----------------------+-----+
              | (Watch/Push Epochs)  |                      |
    +---------+----------+           | Route to Cell N      | Route to Silo K
    | Control Plane      |           v                      v
    | - Tenant Directory |  +--------+------------------+  +---------------+
    | - Epoch Service    |  | CELL N (Shared Pod)       |  | CELL K (Silo) |
    | - Migration Orch   |  | +-----------------------+ |  | (Dedicated    |
    +--------------------+  | | Custom Query Engine   | |  |  Enterprise   |
                            | | Parse->Opt(Stats)->SQL| |  |  Whale Pod)   |
                            | +-----------+-----------+ |  +---------------+
                            |             |             |
                            | +-----------v-----------+ |
                            | | Tenant-Aware Pooler   | |
                            | | (Bulkheads+SET LOCAL) | |
                            | +-----+-----------+-----+ |
                            |       |           |       |
                            |       v           v       |
                            | +-----+----+ +----+-----+ |
                            | | PG Prim  | | PG Repl  | |
                            | | UDT+Pivot| | Reports  | |
                            | | +RLS     | | & Reads  | |
                            | +-----+----+ +----------+ |
                            |       | WAL CDC           |
                            | +-----v-----------------+ |
                            | | Shuffle-Sharded Queue | |
                            | | (Bulk / Idx Backfill) | |
                            | +-----------------------+ |
                            +---------------------------+
```

### Write Path Walkthrough (Creating/Updating a Custom Record)
1. **Edge Auth & Routing:** The API Gateway validates the JWT, extracts the immutable `tenant_id`, and forwards the request to a **Query Router**. The Router looks up `tenant_id -> (cell_id, routing_epoch, migration_state)` in its local L1 RAM cache (`< 0.1ms`) and acquires a per-tenant concurrency slot.
2. **Metadata Resolution:** Inside `Cell N`, the **Query Engine** fetches `Deal__c`'s logical-to-physical field mapping (`Stage__c -> val14`, `Amount__c -> val15`, `indexed=true`) from Cell-local memory/Redis.
3. **Epoch & RLS Transaction:** The **Tenant-Aware Connection Pooler** checks out a connection from the tenant's bulkhead quota and opens a transaction prefixed with:
   - Epoch fence verification (`routing_epoch == expected_cell_epoch`), and
   - `SET LOCAL app.current_tenant_id = '<tenant_id>';`.
4. **Atomic Data + Pivot Index Write:** In one single-shard ACID transaction, PostgreSQL upserts the row into `mt_data` (enforcing `version` optimistic lock) and updates corresponding typed rows in `mt_indexes` for every indexed field (`index_state IN ('BACKFILL', 'READY')`).
5. **Commit & Clean Return:** Upon `COMMIT`, `SET LOCAL` automatically clears the tenant context before the physical connection returns to the pool.

### Read Path Walkthrough (Executing an Ad-Hoc CRM Query)
1. **Route & Semaphore:** Router validates tenant rate limits, checks `X-Read-Preference`, and routes the query to `Cell N`'s **Query Engine** (pointing interactive reads to Primary or low-lag Replica, and heavy reports to an isolated Analytics Replica).
2. **Parse & Security Injection:** The Query Engine parses SOQL into an AST, maps logical fields via `mt_fields`, and injects mandatory `tenant_id` + org sharing/RBAC predicates.
3. **Custom Optimization:** Instead of letting PostgreSQL guess blindly on a shared UDT, our **Custom Query Optimizer** consults `mt_tenant_stats` (per-tenant selectivity histograms) to pick the single most selective indexed predicate, checks the estimated row-scan against **Governor Limits**, and rewrites the AST into parameterized SQL joining `mt_indexes -> mt_data`.
4. **Guarded Execution:** The Pooler runs the rewritten SQL under `SET LOCAL app.current_tenant_id`, bounded by `statement_timeout` and `work_mem` caps, and streams keyset-paginated records back to the caller.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles clean, well-behaved traffic effortlessly. In production, however, five architectural walls threaten availability, latency, and security. Let's engineer through each one.

---

### Deep Dive 1: Multi-Tenancy Isolation Spectrum & Cell-Based Pod Architecture

#### The Bottleneck & Failure Scenario
Choosing the wrong tenancy model kills either your margins or your database. If you give all 120,000 tenants separate PostgreSQL instances (pure Silo), idle compute and patching overhead bankrupt the business. If you try **Schema-per-Tenant** (`CREATE SCHEMA tenant_12345`) on shared PostgreSQL clusters, PostgreSQL's system catalog (`pg_class`, `pg_attribute`, `pg_statistic`) explodes to **50+ million catalog rows**—causing catalog cache bloat in every backend process, minutes-long `pg_dump` locks, and catastrophic schema upgrade fan-out. Conversely, putting Fortune 500 whales on a pure Shared-Schema cluster causes constant noisy-neighbor outages.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Shared-Schema + RLS (Global Cluster)** | Highest tenant density; single schema upgrade; lowest idle cost. | 500x whale skew crushes shared CPU/IOPS; huge global blast radius; hard per-tenant point-in-time restore. | Homogeneous SMB SaaS with strict small quotas. |
| **B. Schema-per-Tenant (Separate PG Schemas)** | Logical namespace separation; per-tenant DDL seems easy. | Breaks PostgreSQL above ~1,000–5,000 schemas (catalog bloat, buffer thrashing, O(N) migration scripts). | Low-tenant-count B2B (<500 orgs). |
| **C. Database / Instance-per-Tenant (Pure Silo)** | Strongest physical isolation; trivial per-tenant backup/restore & compliance. | Terrible compute utilization for 114K SMBs; high infra cost; operational toil across 120K DBs. | Ultra-regulated GovCloud / top 0.1% Enterprise Whales. |
| **D. Hybrid Cell-Based Pods (Shared-Schema + RLS Cells for SMB + Silo Cells for Whales)** | Combines 90%+ SMB packing density with physical whale isolation; strictly bounds blast radius to ~2–3% per Cell; uniform operational unit. | Requires Cell-Aware Router, Control Plane Directory, and Live Tenant Migration machinery. | **Chosen Approach** (Salesforce Pods / Hyperforce / Slack Cells). |

#### Concrete Mechanics
1. **Standardized Cell Footprint:** Every Cell is an identical, self-contained deployment stamp (Query Engine pods, PgBouncer poolers, Multi-AZ PostgreSQL Primary + Replicas, Cell-local Redis, Cell-local Kafka). Cells share **zero** data-plane state with other Cells.
2. **Tiered Placement & Bin-Packing:** New SMB sign-ups are assigned by the Control Plane to a Shared Cell with `< 70%` CPU/storage utilization (`~3,000–4,000` SMBs per Cell). Enterprise Whales (or regulated customers paying for Shield/Dedicated) are placed onto Dedicated Silo Cells (`1–3` whales per Cell).
3. **Epoch-Stamped Local Routing Cache:** Every Query Router subscribes to a Control Plane change stream (gRPC watch + 30s delta sync) keeping the 240 MB `tenant_id -> (cell_id, routing_epoch)` table in local RAM. Even if the Control Plane goes completely dark, 100% of steady-state Cell routing continues uninterrupted.

---

### Deep Dive 2: Universal Data Table + Custom Query Optimizer (SOQL -> SQL Rewriting)

#### The Bottleneck & Failure Scenario
Even with a Universal Data Table (`mt_data`) and Typed Pivot Index Table (`mt_indexes`), **PostgreSQL's native query planner makes disastrous execution plans on shared multi-tenant tables**. Why? PostgreSQL's `ANALYZE` builds global histograms across *all 4,000 tenants combined* in `mt_indexes`:
- Suppose **Tenant A** has 2M deals, where `Stage__c = 'Legal Review'` matches only **200 rows (0.01% selectivity)** and `CloseDate__c > '2026-01-01'` matches **1.5M rows (75%)**.
- **Tenant B** has 2M deals where `Stage__c = 'Legal Review'` matches **1.8M rows (90%)** and `CloseDate__c > '2026-01-01'` matches **500 rows (0.025%)**.
- PostgreSQL sees one blended global histogram and picks the wrong index for one of them—triggering **1.8 million random heap fetches** on `mt_data`, blowing out shared buffers and saturating disk IOPS!

#### Trade-Off Matrix (Custom Schema & Query Execution)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Physical `ALTER TABLE ADD COLUMN`** | Native SQL types & planner stats. | AccessExclusiveLock blocks live multi-tenant traffic; hits PG 1,600-column limit immediately across tenants. | Single-tenant apps only. |
| **B. JSONB Column + GIN Index** | Zero DDL; flexible nested fields. | GIN indexes cannot accelerate numeric/date range scans (`>`, `BETWEEN`, `ORDER BY`); huge WAL write amplification on single-field updates. | Document/config storage with rare range queries. |
| **C. Classic EAV (1 Row per Field)** | Unlimited fields without wide tables. | Reconstructing a 40-field record requires 40-way self-joins; abysmal read latency. | Tiny metadata stores. |
| **D. Flex-Column UDT + Typed Pivot Index Table + Custom Per-Tenant Optimizer** | Zero DDL; single-row reads on `mt_data`; native B-Tree range/sort scans on `mt_indexes`; exact per-tenant query plans. | Must maintain custom optimizer, async histogram collector, and dual-write pivot indexes. | **Chosen Approach** (Salesforce Force.com pattern). |

#### Concrete Mechanics

```text
  SOQL: SELECT Name, Amount__c FROM Deal__c
        WHERE Stage__c = 'Legal' AND CloseDate__c >= '2026-01-01'
                                  |
                                  v
  +-------------------------------------------------------------------+
  | 1. Parser & Metadata Resolver (mt_objects + mt_fields in RAM)     |
  |    Deal__c -> obj_id='a01'; Stage__c -> val14 (IDX);              |
  |    CloseDate__c -> val18 (IDX); Amount__c -> val15 (NO IDX)       |
  +-------------------------------+-----------------------------------+
                                  |
                                  v
  +-------------------------------------------------------------------+
  | 2. Custom Cost Estimator (Per-Tenant Histograms: mt_tenant_stats) |
  |    Tenant A: Stage__c='Legal'     -> MCV est =    200 rows (0.01%)|
  |              CloseDate__c>='2026' -> Hist est = 1.5M rows (75.0%) |
  |    WINNER: Drive scan from Pivot Index on field_num=14!           |
  |    Governor Check: est_rows (200) <= Limit (200,000) -> PASS      |
  +-------------------------------+-----------------------------------+
                                  |
                                  v
  +-------------------------------------------------------------------+
  | 3. Parameterized SQL Rewriter (Forces Driving Index Plan)         |
  |    WITH driving AS MATERIALIZED (                                 |
  |      SELECT record_id FROM mt_indexes                             |
  |      WHERE tenant_id=$1 AND obj_id='a01' AND field_num=14         |
  |        AND str_val = $2                                           |
  |      LIMIT 200001                                                 |
  |    )                                                              |
  |    SELECT d.record_id, d.name, d.val15::numeric                   |
  |    FROM driving idx                                               |
  |    JOIN mt_data d ON d.tenant_id=$1 AND d.obj_id='a01'            |
  |                   AND d.record_id = idx.record_id                 |
  |    WHERE d.val18::timestamptz >= $3 AND NOT d.is_deleted          |
  +-------------------------------------------------------------------+
```

1. **Per-Tenant Selectivity Histograms (`mt_tenant_stats`):** A background low-priority Stats Collector samples each tenant's indexed fields (reservoir sampling + HyperLogLog NDV + Top-100 Most Common Values + 64 equi-depth histogram buckets) asynchronously—and triggers immediate incremental refresh when a tenant's row count changes by `> 20%`.
2. **Selectivity Threshold Enforcement:** Before executing any query on a large object (`> 100K` rows), the Custom Optimizer checks if the winning driving predicate's estimated selectivity is under the **Salesforce-style Selectivity Threshold** (e.g., `<= 10%` of the first 1M rows and `<= 5%` above, capped at `200K` driving rows). If no indexed predicate qualifies, the Query Engine **fails fast at compile time** (`422 NON_SELECTIVE_QUERY`) rather than letting a full table scan crush the Cell!
3. **Zero-Downtime Online Custom Index Creation:** When a tenant marks `Stage__c` as `indexed = true`:
   - Step 1: Set `mt_fields.index_state = 'BACKFILL'`. All *new* writes immediately dual-write to `mt_indexes`, while queries do not yet use the incomplete index.
   - Step 2: A low-priority throttled **Backfill Worker** scans the tenant's `mt_data` rows in keyset chunks of 1,000 (`ON CONFLICT DO NOTHING`) into `mt_indexes` and builds the initial `mt_tenant_stats` histogram.
   - Step 3: Flip `index_state = 'READY'`. Queries immediately leverage the new index with zero downtime.

---

### Deep Dive 3: Multi-Layer Noisy-Neighbor Isolation & Governor Limits

#### The Bottleneck & Failure Scenario
Even with a smart query optimizer, a single misbehaving tenant can attack a Shared Cell along **four distinct resource vectors**:
1. **Connection Pool Exhaustion:** A tenant's broken integration spawns 500 concurrent slow queries, draining all 300 PostgreSQL backend connections in the Cell so 3,999 other tenants receive `503 Service Unavailable`.
2. **CPU / Memory / IOPS Starvation:** A tenant runs 20 simultaneous multi-join aggregate queries with complex regex filters, pegging CPU at 100% and evicting other tenants' hot B-Tree pages from PostgreSQL `shared_buffers`.
3. **Cache Thrashing:** One tenant bulk-reads 5M historical records, flushing co-located tenants out of Cell-local Redis.
4. **Async Queue Head-of-Line Blocking:** One whale uploads a 10M-row CSV bulk import into the shared async job queue, delaying password-reset emails and webhook triggers for every SMB tenant for hours.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Reactive Monitoring & Manual Killing** | Zero upfront engineering. | Always too late—neighbors already suffered p99 spikes and outage alerts. | Unacceptable for SaaS SLAs. |
| **B. Hard Static Resource Slicing per Tenant** | Strict theoretical upper bound per tenant. | Massive waste (4,000 tenants x 1 reserved DB conn = impossible; destroys statistical multiplexing). | Only for Dedicated Silo Cells. |
| **C. 4-Layer Bulkheads + Dynamic Governor Limits + Shuffle Sharding** | Preserves high statistical multiplexing while strictly bounding any single tenant's blast radius across API, Pool, DB, and Async layers. | Requires telemetry instrumentation, custom pooler policy, and careful quota tuning. | **Chosen Approach**. |

#### Concrete Mechanics

```text
  Incoming Tenant Request (JWT: tenant_id)
                     |
  [Layer 1: Edge/Router]  Token-Bucket Rate Limit + Per-Tenant In-Flight
                     |    Concurrency Semaphore (e.g., max 25 active/SMB)
                     v
  [Layer 2: Pooler]       Tenant-Aware PgBouncer Bulkhead:
                     |    - Single tenant capped <= 5% of Shared Cell pool
                     |    - Long queries (>5s) / Reports -> Analytics Replica
                     v
  [Layer 3: DB Runtime]   Compile-Time Selectivity Gate + Runtime Governors:
                     |    - statement_timeout (15s OLTP / 120s Report)
                     |    - work_mem cap (16MB) + row-scan limit (200K)
                     v
  [Layer 4: Async Jobs]   Shuffle Sharding (K=2 shards out of N=32 queues)
                          Tenant A -> [Q04, Q19] | Tenant B -> [Q11, Q27]
                          (Whale flooding 2 queues impacts <0.4% neighbors!)
```

1. **Weighted Concurrency Semaphores (Not Just RPS Limits!):** Simple RPS limits fail because one `5,000ms` heavy query consumes **500x more DB worker time** than a `10ms` point lookup. Routers enforce **per-tenant concurrent in-flight slots** (tracked in Cell-local Redis / Envoy adaptive concurrency): an SMB tenant gets at most `25` concurrent DB requests (and at most `5` concurrent "heavy" requests), while a Shared Cell reserves `20%` elastic headroom for bursty neighbors.
2. **Pooler Bulkheads + Interactive vs. Report Lane Separation:** Our Tenant-Aware Connection Pooler (custom proxy or patched PgBouncer in transaction-pooling mode) enforces a hard cap (`max_conns_per_tenant = MAX(5, 5% of pool)`). If a tenant hits its cap, *only* that tenant queues briefly and receives `429 TENANT_CONCURRENCY_EXCEEDED`—other tenants obtain connections instantly. Queries marked `REPLICA_OK` or estimated above cost threshold automatically route to a dedicated **Analytics Read Replica** with its own separate pool and `shared_buffers`.
3. **Runtime Governor Limits & Adaptive Throttling:** Every transaction executes with strict per-tier PG session bounds (`SET LOCAL statement_timeout = '15s'`, `SET LOCAL work_mem = '16MB'`, `SET LOCAL temp_file_limit = '256MB'`). We track **rolling 1-minute CPU/IO "Query Units" per tenant** via `pg_stat_statements` / query proxy telemetry; if a tenant consumes `> 15%` of a Shared Cell's CPU continuously for 5 minutes, an automated **Dynamic Demotion Guard** temporarily halves its concurrency semaphore and emits an alert to the Control Plane to evaluate **Live Cell Migration**.
4. **Shuffle Sharding for Async Bulk Workloads:** Instead of one shared Kafka topic or worker pool per Cell, each Cell maintains `N = 32` isolated worker queues. Each tenant is hashed onto a unique subset of `K = 2` queues (`C(32, 2) = 496` combinations). Even if a whale floods both of its assigned queues with 10M bulk API rows, **99.6% of other tenants** share at most one queue with the whale and continue draining smoothly via their unaffected queue!

---

### Deep Dive 4: Live Tenant Cell Migration (Promoting a Growing "Whale")

#### The Bottleneck & Failure Scenario
Over 18 months, an SMB startup on `Shared Cell-07` explodes into a Fortune 500 whale—growing from 20K rows to 50M rows and 800 QPS. Static governor throttling protects its neighbors, but degrades the paying whale's UX. We must live-migrate `tenant_id = T_acme` from `Cell-07` to `Dedicated Silo-88` **without taking a multi-hour maintenance outage, losing a single committed write, or creating split-brain writes** across the two Cells.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Scheduled Downtime Dump & Restore** | Simple scripts; zero dual-state complexity. | Hours of downtime for 50M rows; unacceptable for 99.99% global SaaS SLAs. | Legacy on-prem software. |
| **B. Application-Level Dual-Write** | No DB replication dependency. | Partial-failure nightmarish bugs (Cell A commits, Cell B times out); hard to order concurrent updates cleanly. | Avoid for ACID relational DBs. |
| **C. WAL Logical Replication (CDC) + Epoch-Fenced Brief Write-Pause Cutover** | Exact transactional ordering from WAL; `< 5s` write pause; RPO = 0; safe rollback via reverse CDC. | Requires logical replication filtering by `tenant_id` and strict epoch fencing on Cells. | **Chosen Approach** (Vitess VReplication / Salesforce Org Migration pattern). |

#### Concrete Mechanics (5-Phase Migration State Machine)

```text
  [ACTIVE on Cell-07] (epoch=41)
          |
          v  (1. Bulk copy from Cell-07 Replica @ consistent start_lsn)
  [SNAPSHOT] -----------------------------------+
          |                                     | (On any error -> Abort
          v  (2. Stream WAL CDC filtered by     |  cleanly; Cell-07 never
  [CATCHUP_CDC]   tenant_id until lag < 100ms)  |  stopped serving!)
          |                                     |
          v  (3. Async checksum & shadow reads) |
  [SHADOW_VERIFY]                               |
          |                                     |
          v  (4. CUTOVER: < 5s write pause!)    |
  [DRAINING_WRITES] (epoch=42: Routers buffer writes for T_acme;
          |          wait for in-flight txns + CDC lag == 0 + exact LSN;
          |          flip Control Plane -> Cell-88, epoch=43)
          v
  [ACTIVE on Cell-88] (epoch=43; reverse CDC active 24h for instant rollback)
          |
          v  (After 24h soak -> drop reverse CDC & throttle-purge Cell-07)
  [CLEANUP_COMPLETE]
```

1. **Snapshot + Tenant-Filtered WAL CDC:** The Migration Orchestrator creates a logical replication slot on `Cell-07` capturing `start_lsn`, exports `T_acme`'s rows across `mt_objects`, `mt_fields`, `mt_data`, `mt_indexes`, and `mt_tenant_stats` from a `Cell-07` Read Replica (zero Primary load!), and bulk-loads them into `Cell-88` (throttled so I/O stays gentle). Once loaded, a CDC worker streams WAL changes for `tenant_id = T_acme` from `start_lsn` forward, applying them idempotently to `Cell-88` until replication lag drops below `100ms`.
2. **Continuous Checksum Verification:** Before cutover, a verifier compares per-bucket rolling XOR/MD5 hashes of `(record_id, version, updated_at)` on `Cell-07` vs. `Cell-88` to guarantee zero silent corruption.
3. **Epoch-Fenced `< 5s` Cutover (Preventing Split-Brain!):**
   - Step A: Control Plane updates `tenant_directory` to `migration_state = 'DRAINING_WRITES'`, `routing_epoch = 42`, and pushes invalidation to all Routers + `Cell-07`'s Pooler.
   - Step B: Routers hold incoming **writes** for `T_acme` in a bounded memory buffer (`max 5s`; reads continue serving seamlessly!). `Cell-07` increments its local `min_accepted_epoch` for `T_acme` to `42` and refuses any stale writes carrying `epoch < 42`.
   - Step C: Wait ~500ms for all in-flight transactions on `Cell-07` to commit, confirm CDC has applied up to `Cell-07`'s current `pg_current_wal_lsn()` (`lag == 0`), and run a final delta row-count check.
   - Step D: Control Plane atomically flips `cell_id = 'us-east-silo-88'`, `migration_state = 'ACTIVE'`, `routing_epoch = 43`. Routers flush buffered writes directly to `Cell-88`. Total write pause: typically **1–2 seconds** (transparent to clients!).
4. **Safe Rollback & Delayed Purge:** Reverse CDC streams `Cell-88 -> Cell-07` for 24 hours so an emergency rollback is equally instantaneous. After soak, a low-priority throttled sweeper deletes `T_acme`'s cold rows from `Cell-07` in small batches (`5,000 rows/sec`) to avoid autovacuum storms.

---

### Deep Dive 5: Zero-Trust Tenant Boundary Enforcement (Zero Cross-Tenant Leaks)

#### The Bottleneck & Failure Scenario
In a Shared-Schema CRM, security cannot rely on developer discipline. Consider three classic real-world multi-tenant breach root causes:
1. **Forgotten `WHERE tenant_id = ?`:** A new feature endpoint runs a complex subquery or raw SQL helper and omits the tenant filter, returning rows from 3,999 neighboring companies.
2. **Connection Pool Session Bleed:** Service code sets `SET app.current_tenant_id = 'tenant_A'` on a pooled PostgreSQL connection, throws an uncaught exception before resetting it, and PgBouncer hands that dirty connection to `tenant_B`.
3. **Cache Key Collision / Raw Snapshot Exposure:** A developer caches `deal:rec_88412` without prefixing `tenant_id`, or an attacker compromises a shared disk backup containing co-located customer PII.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Application ORM Filter Only** | Easy to start. | Single raw SQL bug or forgotten interceptor causes total cross-tenant breach. | Never sufficient for Enterprise SaaS. |
| **B. Separate PostgreSQL Role per Tenant** | OS/DB-level user identity. | Unmanageable at 120K tenants; destroys connection pooling efficiency (cannot share pooled backends across DB users!). | Pure Silo DBs only. |
| **C. Defense-in-Depth Zero-Trust (Signed Context + AST Injection + `SET LOCAL` + `FORCE RLS` + Tenant-Prefixed Cache + Per-Tenant CMK)** | Works seamlessly with transaction pooling; fails closed even on application SQL bugs; satisfies SOC2/HIPAA/GDPR. | Small overhead (~1–2% CPU for RLS predicate + envelope crypto) and strict non-superuser role hygiene. | **Chosen Approach** (Industry Gold Standard). |

#### Concrete Mechanics
1. **Cryptographic Context & Fail-Closed DB RLS:**
   - The application connects to PostgreSQL using a restricted role (`crm_app_role`) that explicitly has `NOBYPASSRLS` and is **not** the table owner (combined with `FORCE ROW LEVEL SECURITY` on every single table).
   - Every transaction begins with **`SET LOCAL app.current_tenant_id = '<uuid>';`**—never session-level `SET`. Because `SET LOCAL` is strictly scoped to the current transaction, PostgreSQL **automatically erases it** upon `COMMIT`, `ROLLBACK`, or connection drop, making PgBouncer session bleed mathematically impossible.
   - The RLS policy uses `NULLIF(current_setting('app.current_tenant_id', true), '')::uuid`. If a developer ever forgets to set the tenant context, `NULLIF` evaluates to `NULL`, `tenant_id = NULL` is `FALSE`, and PostgreSQL **fails closed** (returns zero rows on reads and throws a policy violation error on writes).
2. **Compile-Time AST Isolation & Parameterization:** The SOQL-to-SQL Rewriter never concatenates raw user strings—all literals are bound as `$1, $2...` parameters (eliminating SQL injection), and every rewritten query explicitly includes `tenant_id = $1` so PostgreSQL's B-Tree composite indexes `(tenant_id, ...)` prune cleanly rather than scanning via RLS post-filters.
3. **Mandatory Cache Namespacing & Envelope Encryption (BYOK):** The Cell-local Redis client SDK takes `TenantContext` as a required constructor parameter and cryptographically prefixes every key as `{tenant_id}:{key_hash}`. For sensitive PII fields (`SSN__c`, `Email__c`), the Query Engine performs **Envelope Encryption** using a tenant-specific Data Encryption Key (DEK) wrapped by the tenant's own AWS KMS / Cloud HSM Key (`kms_key_arn`). Even if a DBA reads raw `mt_data` bytes, Tenant A's key can never decrypt Tenant B's ciphertext—and revoking a CMK instantly cryptographically shreds that tenant's data (GDPR Right to Erasure).

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Global Control Plane Outage** | Routers cannot look up `tenant_id -> cell_id`; entire platform halts. | Routers serve 100% of steady-state reads/writes from their **240 MB L1 RAM Routing Cache** (stale-while-revalidate). Only new tenant onboarding and Cell migrations pause until Control Plane recovers. |
| **Cell Primary DB Crash** | All ~4,000 tenants on that Cell lose writes. | Strict Cell fault containment limits blast radius to `~2–3%` of fleet. Multi-AZ **synchronous standby replica** promotes automatically in `< 30s` with **RPO = 0**; read traffic fails over to replicas immediately. |
| **Stale Per-Tenant Histograms After Bulk Load** | Custom Optimizer picks terrible driving index (e.g., estimates 100 rows, scans 500K). | **Plan Feedback Loop:** Query Engine compares `actual_rows` vs. `estimated_rows`. If drift exceeds `10x`, it triggers an immediate async histogram refresh for `(tenant_id, obj_id)` and falls back to safe secondary plan hints. |
| **Stale Router Writes to Old Cell Post-Migration** | Catastrophic split-brain (writes land on `Cell-07` after cutover to `Cell-88`). | **Epoch Fencing:** Every Cell's Pooler/DB maintains a `tenant_epoch_fence` table. Writes carrying `routing_epoch < current_fence` are hard-rejected (`409 STALE_ROUTING_EPOCH`), forcing the Router to refresh its L1 cache and transparently retry against `Cell-88`. |
| **Runaway Tenant Exhausts Shared Cell I/O** | Co-located SMB p99 latency spikes 10x. | **Automated Noisy-Neighbor Quarantine:** Telemetry detector halves the offending tenant's concurrency semaphore, routes its queries exclusively to a throttled replica lane, and auto-schedules a Live Cell Migration to a Silo Cell. |

### Resiliency & Day-2 Safety Patterns
- **Canary & Wave-Based Cell Deployments:** Never push Query Engine code or PostgreSQL extensions globally at once. Roll out in waves (`Wave 0: Internal Dogfood Cell -> Wave 1: 1% Canary Shared Cell -> Wave 2: 10% -> Wave 3: 100%`) with automated rollback on p99 latency or error-rate regression.
- **Per-Tenant Point-in-Time Recovery (PITR) on Shared Cells:** If one SMB tenant accidentally deletes all their `Deal__c` records, you cannot roll back the entire Shared Cell DB (that would wipe 3,999 other tenants!). Instead, keep a **15-day soft-delete Recycle Bin (`is_deleted = TRUE`)** for instant self-service undelete, and for hard-corrupted data, spin up an **ephemeral clone** of the Cell's PITR WAL backup, extract only `WHERE tenant_id = T`, and merge back into live `Cell N`.
- **Circuit Breakers & Shedding by Priority:** Under extreme Cell saturation, shed traffic in strict priority order: `1. Async Backfills & Bulk CSV -> 2. Scheduled Reports -> 3. Background Webhooks -> 4. Interactive User Reads/Writes (protected last)`.

### Observability & Security Telemetry
- **Golden SLIs / P0 Alerts:**
  - *Security (Immediate P0 Page):* RLS policy violation count, missing `app.current_tenant_id` attempts, cross-tenant canary assertion failures (synthetic canary tenants continuously probe boundary isolation!).
  - *Isolation Health:* **Noisy-Neighbor Correlation Index** (ratio of victim-tenant p99 latency during top-tenant spikes vs. baseline — target `< 1.01x`), per-tenant CPU share (`max_tenant_cpu_pct`), connection pool wait time per tenant.
  - *Optimizer & Migration Health:* Selectivity misestimation ratio (`actual / est`), `NON_SELECTIVE_QUERY` rejection rate, CDC migration lag (`ms`), and cutover pause duration (`p99 < 5s`).
- **Tenant-Tagged Distributed Tracing:** Inject `tenant_id`, `cell_id`, `routing_epoch`, and `query_plan_hash` into every OpenTelemetry span and `pg_stat_statements` SQL comment (`/* tnt=..., plan=... */`) so on-call engineers can pinpoint a single noisy tenant in seconds.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why not skip Flex Columns (`mt_data`) + Pivot Indexes and just store custom fields in a PostgreSQL `JSONB` column with a GIN index?**
> Two fatal flaws at CRM scale: First, PostgreSQL **GIN indexes only accelerate equality/containment (`@>`)**, not ordered range queries (`CloseDate__c >= '2026-01-01'`), numeric comparisons (`Amount__c > 50000`), or `ORDER BY` keyset pagination—core CRM bread and butter. Second, updating a single field inside a 5 KB `JSONB` document rewrites the *entire* JSON blob in WAL and TOAST tables, creating massive write amplification and autovacuum pressure. Typed Pivot Index Tables give native B-Tree range/sort performance with minimal index update scope.

**Q2: What happens to PostgreSQL `VACUUM` and MVCC bloat when a large tenant on a Shared Cell bulk-deletes 10 million rows?**
> First, `mt_data` and `mt_indexes` are **hash-partitioned into 32 local partitions per Cell** so autovacuum workers clean partitions in parallel without blocking the whole Cell. Second, massive bulk deletes and post-migration purges are **rate-limited into small batches** (`5,000 rows/txn` with brief sleeps) and soft-delete expirations run during off-peak regional windows, keeping dead-tuple ratio `< 10%` and preventing transaction-ID wraparound freezes.

**Q3: How do you handle complex CRM Row-Level Sharing Rules (e.g., Sales Rep A can only see Deals owned by their team or territory) inside the Custom Query Optimizer?**
> Pre-compute flattened sharing access into a compact **Sharing Pivot Table (`mt_shares(tenant_id, obj_id, record_id, grantee_id)`)** updated asynchronously when org hierarchies change. When a non-admin user runs a query, the Custom Optimizer compares selectivity of the user's filter predicates vs. the size of their visible sharing set (`mt_shares`). If a rep only sees 500 records out of 2M, the optimizer flips the plan to drive from `mt_shares` first; if an executive sees 90% of records, it drives from `mt_indexes` and joins `mt_shares` as a fast semi-join filter.

**Q4: How do you support global features like SSO login routing (`user@acme.com -> which Cell?`) without breaking Cell isolation?**
> Keep a tiny, read-heavy **Global Identity & Domain Lookup Service** inside the Control Plane mapping `email_domain / username -> tenant_id -> cell_id` (replicated globally via read-only edge caches). Once authenticated, the identity service mints a short-lived signed JWT containing `(tenant_id, cell_id, user_id)` and redirects the client directly to its Cell's regional endpoint—the global directory is touched only at login, never on data-plane CRM queries.

**Q5: During a Live Cell Migration, what if a long-running transaction on `Cell-07` stays open for 30 seconds right as you try to execute the `< 5s` cutover?**
> Never wait blindly for a 30-second transaction while holding live writes! Before entering `DRAINING_WRITES`, our Migration Orchestrator queries `pg_stat_activity` on `Cell-07` for any active transactions belonging to `T_acme`. Interactive OLTP queries are already capped at `15s` (typically `< 100ms`). If a straggler transaction refuses to finish within `2s` of entering `DRAINING_WRITES`, the Orchestrator either cancels that single long query (`pg_cancel_backend` — client retries cleanly on `Cell-88`) or **aborts cutover cleanly** (`< 3s`), releases writes back to `Cell-07`, and retries cutover 60 seconds later.

**Q6: How do you roll out a physical schema upgrade (e.g., adding a new system column to `mt_data`) across 90 Cells with zero downtime?**
> Follow **Expand-and-Contract** online DDL rolled out wave-by-wave across Cells: (1) Add nullable columns with no non-volatile default (instant metadata-only operation in PostgreSQL 11+, zero table rewrite); (2) Create new indexes strictly with `CREATE INDEX CONCURRENTLY` to avoid blocking writes; (3) Deploy Query Engine code supporting both old and new columns; (4) Backfill asynchronously in throttled batches; (5) Drop deprecated columns in a later release after full verification.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Topology & Scale** | **Hybrid Cell-Based Architecture (~90 Cells)**: Shared-Schema + RLS Cells for 114K SMBs, Dedicated Silo Cells for 120 Enterprise Whales (**500x skew**), bounded ~2–3% blast radius per Cell. |
| **Dynamic Schema Model** | **Salesforce-Style Universal Data Table (`mt_data` flex columns `val0..499`)** + **Typed Pivot Index Tables (`mt_indexes`)** + **Metadata Catalog (`mt_objects`, `mt_fields`)** -> zero physical `ALTER TABLE` locks. |
| **Custom Query Optimizer** | Compiles SOQL -> AST -> consults **Per-Tenant Selectivity Histograms (`mt_tenant_stats`)** -> enforces compile-time selectivity threshold -> rewrites to parameterized SQL driven by the most selective pivot index. |
| **Noisy-Neighbor Isolation** | **4-Layer Defense**: (1) Weighted per-tenant concurrency semaphores, (2) Pooler bulkheads (`<= 5%` pool/tenant) + Analytics Replica lane, (3) Runtime DB governors (`statement_timeout`, `work_mem`, row-scan cap), (4) **Shuffle Sharding (`K=2` of `N=32`)** for async queues. |
| **Live Cell Migration** | **5-Phase CDC Pipeline**: Replica Snapshot -> Tenant-Filtered WAL Logical Replication -> Checksum Verify -> **Epoch-Fenced `< 5s` Write-Pause Cutover** -> Reverse-CDC 24h Rollback Safety. |
| **Zero-Trust Security** | Immutable JWT `tenant_id` -> AST parameterization -> Transaction-scoped **`SET LOCAL app.current_tenant_id`** -> **`FORCE ROW LEVEL SECURITY` (fail-closed)** -> Tenant-prefixed Redis SDK -> Per-tenant CMK/BYOK encryption. |
| **Routing & Availability** | 240 MB Global `tenant_id -> (cell_id, epoch)` Directory cached 100% in every stateless Router's RAM; monotonic **routing epochs** prevent post-migration split-brain even during Control Plane outages. |
