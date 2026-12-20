# Design a Global Data Metadata & Fine-Grained Governance Catalog (like Unity Catalog)

> **Target Context:** Data Platform & Governance (Databricks, Salesforce, Microsoft, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Global Data Metadata & Fine-Grained Governance Catalog (modeled on **Databricks Unity Catalog**, **Microsoft Purview**, and **Google Dataplex**) serves as the single control plane for discovering, securing, auditing, and sharing every data and AI asset across an enterprise's multi-cloud lakehouse. Rather than scattering table schemas across isolated Hive Metastores, bucket policies across raw AWS IAM/Azure RBAC consoles, and lineage spreadsheets across BI tools, it unifies tables, unstructured files (volumes), UDFs, and ML models under one **3-level namespace (`catalog.schema.securable`)** enforced consistently across Spark, SQL warehouses, Trino, Iceberg engines, and external partners.

Three core architectural tensions make this system notoriously hard at global enterprise scale:

1. **Zero-Trust Granular Security vs. Direct Cloud Storage Throughput:** Analytics engines must stream petabytes of Parquet files directly from S3, ADLS, or GCS at line rate—proxying data bytes through the catalog control plane is a non-starter. Yet handing compute clusters broad IAM bucket keys destroys table-, row-, and column-level security the moment a user runs arbitrary Python or reads a raw S3 path directly.
2. **Instant Revocation & Strong DDL Consistency vs. Sub-20ms Metadata Resolution:** Every SQL query, streaming micro-batch, and AI feature lookup hits the catalog to resolve table metadata, evaluate inherited RBAC/ABAC policies, and vend storage tokens. Serving 200K+ QPS across 100M+ objects requires aggressive caching and regional locality, yet `REVOKE SELECT` on a PII table or an atomic Delta/Iceberg table commit cannot tolerate stale caches or split-brain reads.
3. **Open Multi-Engine Interoperability vs. Uniform Policy Enforcement:** Enterprises run Databricks SQL, Apache Spark, Trino, Snowflake, DuckDB, and external SaaS partners against the same lakehouse. Exposing open protocols (Iceberg REST Catalog, Delta Sharing) without duplicating petabytes of data—while still enforcing Row-Level Security (RLS), Column Masking, and automated column-level lineage—pushes governance deep into query-plan rewriting and compute sandboxing.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Unified 3-Level Namespace & Multi-Asset Registry:** Manage catalogs, schemas, managed/external tables (Delta, Iceberg), unstructured volumes, SQL/Python functions, and ML models across multiple workspaces and clouds (`AWS`, `Azure`, `GCP`).
2. **Fine-Grained Access Control (RBAC + ABAC + RLS + Column Masking):** Support ANSI SQL `GRANT`/`REVOKE` with hierarchical inheritance, attribute/tag-based policies (e.g., `tag:pii = 'ssn'`), dynamic row filters, and column-level masking functions.
3. **Zero-Trust Credential Vending:** Issue short-lived, least-privilege, path-scoped cloud tokens (AWS STS, Azure User Delegation SAS, GCP Downscoped Tokens) per table/volume request so compute nodes never possess root bucket credentials.
4. **Automated Column-Level Data Lineage & Audit Trail:** Automatically capture upstream-to-downstream lineage graphs across tables, columns, notebooks, jobs, and dashboards, plus immutable query/access audit logs.
5. **Open Interoperability & Zero-Copy Sharing:** Support **Delta UniForm** (dual Delta + Iceberg metadata over shared Parquet files) via the Iceberg REST Catalog API, and cross-organization **Delta Sharing** without copying underlying data.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **100M+ securable objects** (tables, volumes, models, functions), **2B+ columns**, **50K+ enterprise tenants**, **500K+ workspaces** globally. |
| **Latency** | Table resolution + AuthZ + Credential Vending: **`< 25ms` p50, `< 80ms` p99** (cache-warm AuthZ `< 15ms`); Lineage impact query (3 hops): `< 300ms` p99. |
| **Availability** | **99.99%** for Read/Resolution/Vending Data-Plane APIs (catalog outage halts all company queries); **99.95%** for DDL & Lineage ingestion. |
| **Consistency Model** | **Linearizable / Strong ACID** for DDL, Catalog-Managed Table Commits, and Storage Location overlap checks; **Bounded Staleness (`< 2s`)** for `REVOKE` propagation; **Eventual (`< 60s`)** for lineage & discovery search. |
| **Data Sovereignty & Compliance** | Regional metadata residency (EU tenant metadata never leaves EU regions); zero data-plane payload inspection by the control plane; SOC2/HIPAA/GDPR immutable audit logs (7-year retention). |

### Out of Scope
- Building the underlying distributed query execution engine (Spark/Photon/Trino) or object storage layer (S3/ADLS/GCS)—we govern and integrate with them via clean control/data-plane contracts.
- Full-blown BI visualization dashboards or enterprise data quality anomaly ML training (we expose lineage APIs and metadata webhooks for those tools).
- Managing raw cloud infrastructure IAM provisioning (admins register one trusted cross-account IAM Role / Managed Identity per Storage Credential).

---

## 3. Back-of-the-Envelope Estimations

Assume a global multi-tenant platform at **Databricks / Snowflake / Microsoft Fabric** scale: **50K tenants**, **100M tables/volumes/models**, **2B columns**, **500K active workspaces**, and **50M queries/hour** at peak business hours.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Metadata Read / Resolve QPS** | 50M queries/hr × 4 tables/query (3x peak burst) | **~55K avg, ~170K peak QPS** |
| **Credential Vending Calls** | 170K peak resolves × 30% cache miss (token reuse) | **~50K peak vends/sec** |
| **DDL & Table Commit QPS** | 5% of resolves are writes / commits / schema ops | **~2.5K avg, ~10K peak TPS** |
| **Lineage Events Ingested** | 50M queries/hr × 10 col-to-col edges/query | **~140K avg, ~400K peak EPS** |
| **Core Metadata Storage** | 100M objects × 4 KB + 2B cols × 250 B (w/ indexes) | **~1.5 TB structured metadata** |
| **RBAC / Tag Grants Storage** | 100M objects × avg 5 explicit grants/tags × 200 B | **~100 GB (fits in hot RAM/SSD)** |
| **Raw Lineage Edge Stream** | 400K EPS × 400 B × 86,400s (deduped 20x in graph) | **~14 TB/day raw (~250 TB/yr cold)** |
| **Audit Log Volume** | 200K audited events/sec × 500 B (Parquet/S3) | **~8.6 TB/day raw (~1.5 TB/day comp)** |
| **Policy & Metadata Cache RAM** | Hot 10% working set (10M objects + grants) × 2 KB | **~20 GB per regional cluster** |

### Architectural Implications
- **Strict Control Plane vs. Data Plane Separation:** The catalog handles only small JSON/Protobuf metadata payloads (`< 10 KB`), keeping network egress modest (`~1.5 GB/s` peak) while compute engines stream **TB/s** of Parquet directly from S3/ADLS/GCS using vended tokens.
- **Credential Vending Must Cache & Pool Against Cloud STS Limits:** Calling AWS STS `AssumeRole` **50K times/sec** across a single AWS account will immediately hit cloud API throttling (`~600–2,000 TPS` default soft limit per account/region). We *must* cache scoped tokens per `(principal, securable_path, privilege_mode)` and pool across customer-owned Storage Credential roles.
- **Separate OLTP Metastore from Streaming Lineage & Search:** Writing **400K lineage edges/sec** into the transactional metadata database would destroy p99 latency for query planning. Lineage events must be emitted asynchronously through Kafka, deduplicated/compacted in stream processors, and served from a dedicated Graph + Search tier.

---

## 4. Core Entities & Data Model

The data model centers on a **strictly hierarchical 3-level namespace** bound to cloud storage roots, paired with **immutable UUIDs** (`securable_id`) so renaming a table or schema never orphans grants, lineage edges, or audit trails.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Metastore Entities, Grants, Tags, Commit Pointers** | **Region-Local Sharded Spanner / CockroachDB (or Multi-AZ PostgreSQL sharded by `metastore_id`)** | Strong ACID transactions for renames, storage-path overlap constraints, catalog-managed commits, and hierarchical policy consistency with RPO=0. |
| **Hot Metadata & Policy Evaluation Cache** | **Regional Redis Cluster + In-Process L1 Cache** | 20 GB hot working set served at 170K+ QPS in `< 5ms`; paired with pub/sub epoch invalidation for instant `REVOKE` enforcement. |
| **Column-Level Lineage Graph** | **Dedicated Graph / Adjacency Store (TiKV / Sharded Postgres Adjacency Table + RocksDB/Neptune)** | Fast bidirectional multi-hop traversals (upstream root-cause, downstream blast radius) isolated from OLTP query-planning traffic. |
| **Discovery & Semantic Search** | **OpenSearch / Elasticsearch** | Sub-100ms full-text search across 2B column names, descriptions, AI-generated summaries, and tags, updated asynchronously via CDC. |
| **Immutable Audit Logs & Historical Lineage** | **Kafka -> Delta/Iceberg on S3/ADLS/GCS** | Cheapest durable storage for 7-year compliance logs; directly queryable via system tables (`system.access.audit`). |

### Concrete Schema Outline (Region-Local SQL, Sharded by `metastore_id`)

```sql
-- 1. Unified Securable Hierarchy (Catalog -> Schema -> Table/Volume/Model/Func)
CREATE TABLE securables (
  metastore_id         UUID         NOT NULL, -- Shard Key (1 per tenant-region)
  securable_id         UUID         NOT NULL, -- Immutable across RENAME!
  parent_id            UUID,                  -- NULL for Catalog; Catalog->Schema->Obj
  securable_type       VARCHAR(24)  NOT NULL, -- CATALOG|SCHEMA|TABLE|VIEW|VOLUME|MODEL
  name                 VARCHAR(255) NOT NULL,
  owner_principal_id   UUID         NOT NULL,
  storage_root_uri     TEXT,                  -- Canonical normalized s3://bucket/prefix/
  storage_cred_id      UUID,                  -- Points to registered cloud IAM Role
  table_format         VARCHAR(16),           -- DELTA|ICEBERG|UNIFORM_DELTA_ICEBERG
  head_commit_version  BIGINT       DEFAULT 0,-- Catalog-managed commit pointer
  policy_epoch         BIGINT       NOT NULL DEFAULT 1, -- Cache invalidation fence
  deleted_at           TIMESTAMPTZ,           -- Soft delete w/ 7-day undrop retention
  PRIMARY KEY (metastore_id, securable_id),
  UNIQUE (metastore_id, parent_id, securable_type, name) WHERE deleted_at IS NULL
);

-- 2. Explicit RBAC Privileges + RLS / Column Mask Policy Bindings
CREATE TABLE grants (
  metastore_id         UUID         NOT NULL,
  securable_id         UUID         NOT NULL,
  principal_id         UUID         NOT NULL, -- User, Group, or Service Principal
  privilege            VARCHAR(32)  NOT NULL, -- USE_CATALOG|USE_SCHEMA|SELECT|MODIFY|APPLY_TAG
  effect               VARCHAR(8)   NOT NULL DEFAULT 'ALLOW', -- ALLOW | DENY
  granted_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (metastore_id, securable_id, principal_id, privilege)
);
CREATE INDEX idx_grants_principal ON grants (metastore_id, principal_id, securable_id);

-- 3. ABAC Tag Assignments & Row-Filter / Column-Mask Bindings
CREATE TABLE policy_bindings (
  metastore_id         UUID         NOT NULL,
  binding_id           UUID         NOT NULL,
  target_scope_type    VARCHAR(16)  NOT NULL, -- SECURABLE | TAG_EXPR (e.g., tag:pii='ssn')
  target_ref           VARCHAR(255) NOT NULL, -- securable_id or "pii=ssn"
  policy_type          VARCHAR(16)  NOT NULL, -- ROW_FILTER | COLUMN_MASK
  target_column        VARCHAR(255),          -- NULL for ROW_FILTER
  udf_securable_id     UUID         NOT NULL, -- Governed SQL UDF executing filter/mask
  arg_columns_json     JSONB        NOT NULL, -- Columns passed into UDF at rewrite time
  PRIMARY KEY (metastore_id, binding_id)
);

-- 4. Storage Prefix Registry (Enforces Zero Overlap Across Managed/External Tables)
CREATE TABLE storage_prefixes (
  metastore_id         UUID         NOT NULL,
  normalized_prefix    TEXT         NOT NULL, -- e.g., "s3://lake-prod/cat1/sch2/tbl9/"
  securable_id         UUID         NOT NULL,
  prefix_type          VARCHAR(16)  NOT NULL, -- EXTERNAL_LOCATION | MANAGED_TABLE
  PRIMARY KEY (metastore_id, normalized_prefix)
);

-- 5. Deduplicated Lineage Edges (Stored in Dedicated Lineage DB, sharded by metastore_id)
CREATE TABLE lineage_edges (
  metastore_id         UUID         NOT NULL,
  src_securable_id     UUID         NOT NULL,
  src_column_name      VARCHAR(255) NOT NULL, -- '*' for table-level / file-level edge
  dst_securable_id     UUID         NOT NULL,
  dst_column_name      VARCHAR(255) NOT NULL,
  entity_type          VARCHAR(24)  NOT NULL, -- SQL_QUERY|JOB|NOTEBOOK|DASHBOARD|ML_RUN
  entity_id            VARCHAR(128) NOT NULL,
  first_seen_at        TIMESTAMPTZ  NOT NULL,
  last_seen_at         TIMESTAMPTZ  NOT NULL,
  execution_count      BIGINT       NOT NULL DEFAULT 1,
  PRIMARY KEY (metastore_id, src_securable_id, src_column_name, dst_securable_id, dst_column_name)
);
CREATE INDEX idx_lineage_upstream ON lineage_edges (metastore_id, dst_securable_id, dst_column_name);
```

> **Why `securable_id` is an immutable UUID and `storage_prefixes` is normalized:** Renaming `prod.sales.orders` to `prod.sales.orders_v2` updates a single row in `securables` without rewriting millions of grants or lineage edges. Meanwhile, normalizing and indexing storage URIs prevents a rogue user from registering an external table at `s3://lake-prod/hr/` to steal access to `s3://lake-prod/hr/payroll/`.

---

## 5. API & System Interface Contract

All control-plane APIs authenticate via short-lived **OIDC/mTLS Workload + User JWTs** (`X-Workspace-Id`, `X-User-Principal`, `X-Compute-Isolation-Mode`), and mutating DDL/commit APIs enforce **`Idempotency-Key`** and optimistic **`If-Match` / `expected_version`** fencing.

### 1. Resolve Table + Evaluate Policies + Vend Credentials (Hot Query Path)
```http
POST /api/2.1/unity-catalog/tables/{full_name}:resolve
Authorization: Bearer <user_scoped_oidc_jwt>
X-Compute-Isolation-Mode: SHARED_SANDBOXED
```
**Request:**
```json
{
  "operation": "READ",
  "requested_columns": ["customer_id", "ssn", "region", "revenue"],
  "client_format_preference": "DELTA"
}
```
**Response (`200 OK`, `< 25ms` p50):**
```json
{
  "securable_id": "tbl_9a81f0...",
  "storage_location": "s3://acme-lake-us/managed/tbl_9a81f0/",
  "head_commit_version": 4821,
  "policy_evaluation": {
    "decision": "ALLOW_WITH_TRANSFORMS",
    "row_filters": [
      { "udf": "gov.sec.filter_region", "args": ["region"] }
    ],
    "column_masks": {
      "ssn": { "udf": "gov.sec.mask_ssn", "args": ["ssn"] }
    }
  },
  "vended_credentials": {
    "provider": "AWS_STS",
    "access_key_id": "ASIA...",
    "secret_access_key": "wJalr...",
    "session_token": "IQoJb3JpZ2lu...",
    "expiration_ms": 1797752400000
  }
}
```

### 2. Catalog-Managed Atomic Table Commit (Delta + UniForm Iceberg)
```http
POST /api/2.1/unity-catalog/tables/{securable_id}/commits
Idempotency-Key: commit_tbl9a81_v4822_job77
```
**Request:**
```json
{
  "expected_version": 4821,
  "staged_commit_uri": "s3://acme-lake-us/managed/tbl_9a81f0/_delta_log/_staged_commits/004822.uuid.json",
  "uniform_iceberg_enabled": true,
  "write_stats": { "files_added": 14, "bytes_added": 94218020 }
}
```
*Returns `200 OK` on atomic CAS bump `4821 -> 4822`, or `409 Conflict` with latest commits so the compute engine performs Optimistic Concurrency Control (OCC) retry.*

### 3. Open Iceberg REST Catalog Endpoint (External Engines: Trino / Snowflake / DuckDB)
```http
GET /api/2.1/unity-catalog/iceberg/v1/catalogs/{cat}/namespaces/{sch}/tables/{tbl}
X-Iceberg-Access-Delegation: vended-credentials
```
*Returns standard Apache Iceberg `LoadTableResult` (`metadata-location` pointing to UniForm-generated `v4822.metadata.json` + downscoped `config.s3.session-token`).*

### 4. Delta Sharing Read Endpoint (Cross-Org Zero-Copy Sharing)
```http
POST /api/2.1/delta-sharing/shares/{share}/schemas/{schema}/tables/{table}/query
Authorization: Bearer <recipient_oidc_or_bearer_token>
```
*Evaluates recipient share grants + partition predicates and returns a list of short-lived **Pre-Signed S3/ADLS/GCS URLs** (15-min TTL) for only the pruned Parquet files matching the query.*

### 5. Async Column-Level Lineage Ingestion (From Compute Drivers)
```http
POST /internal/v1/lineage/events:batch
```
*Accepts batches of resolved AST lineage graphs `(query_id, principal, src_cols -> dst_cols, job_context)`, durably ACKs into Kafka (`202 Accepted`), never blocking query completion.*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture enforces a clean boundary between the **Global Control Plane** (routing, tenancy, cross-org sharing), the **Regional Governance & Metadata Plane** (ACID metastore, AuthZ/ABAC evaluator, Credential Vendor, UniForm coordinator), the **Async Lineage & Audit Plane**, and the **Compute/Storage Data Plane**.

```text
+------------------------------------------------------------------------+
|                  COMPUTE & EXTERNAL DATA PLANE                         |
|  +-----------------------+  +------------------+  +-----------------+  |
|  | Governed Compute      |  | External Engines |  | Delta Sharing   |  |
|  | (Sandboxed Spark/SQL) |  | (Trino/Snowflake)|  | Recipients      |  |
|  +-----------+-----------+  +--------+---------+  +--------+--------+  |
+--------------|-----------------------|---------------------|-----------+
               | Resolve + Vend        | Iceberg REST        | Pre-Sign
               v                       v                     v
+------------------------------------------------------------------------+
|              GLOBAL ROUTER & REGIONAL GOVERNANCE PLANE                 |
|  +------------------------------------------------------------------+  |
|  | API Gateway / AuthN (OIDC, mTLS, Tenant->Region Metastore Route) |  |
|  +---------------+------------------+--------------------+----------+  |
|                  |                  |                    |             |
|                  v                  v                    v             |
|  +---------------+---+   +----------+--------+   +-------+----------+  |
|  | Metadata & Commit |   | Policy Engine     |   | Credential Vendor|  |
|  | Service (3-Lvl NS |<->| (RBAC+ABAC+RLS/   |<->| (STS/SAS/GCS     |  |
|  |  + UniForm Coord) |   |  Mask + L1/Redis) |   |  Token Cache)    |  |
|  +---------+---------+   +----------+--------+   +-------+----------+  |
|            |                        |                    |             |
|            v                        v                    v             |
|  +---------+------------------------+--------+   +-------+----------+  |
|  | Region-Local ACID DB (Spanner / Sharded   |   | Cloud IAM / STS  |  |
|  | Postgres: securables, grants, prefixes)   |   | (AWS/Azure/GCP)  |  |
|  +---------+---------------------------------+   +------------------+  |
+------------|-----------------------------------------------------------+
             | CDC / Outbox                ^ Async Query Plans (gRPC)
             v                             |
+------------------------------------------------------------------------+
|               ASYNC LINEAGE, SEARCH & AUDIT PLANE                      |
|  [Kafka Bus] ---> [Lineage Compactor -> Graph DB]                      |
|              ---> [Search Indexer    -> OpenSearch]                    |
|              ---> [Audit Sink        -> S3 Delta Audit Tables]         |
+------------------------------------------------------------------------+
               ^
               | Direct Parquet Read/Write via Vended STS / Pre-Signed URL
+--------------+---------------------------------------------------------+
|       CUSTOMER CLOUD OBJECT STORAGE (S3 / ADLS Gen2 / GCS)             |
|       s3://bucket/managed/<table_uuid>/{_delta_log, *.parquet}         |
+------------------------------------------------------------------------+
```

### Read Path Walkthrough (Governed SQL Query with RLS & Column Masking)
1. **Parse & Resolve:** A user submits `SELECT customer_id, ssn, revenue FROM prod.finance.customers` in a workspace. The trusted SQL Planner calls `POST /tables/prod.finance.customers:resolve` with the user's OIDC token and compute isolation mode.
2. **AuthZ & Policy Evaluation:** The **Policy Engine** checks hierarchical privileges (`USE CATALOG` on `prod`, `USE SCHEMA` on `finance`, `SELECT` on `customers`) plus any ABAC tag policies bound to `tag:pii='ssn'` (using the regional Redis + L1 cache). It returns `ALLOW_WITH_TRANSFORMS` along with the SQL AST definitions for `filter_region(region)` and `mask_ssn(ssn)`.
3. **Credential Vending:** The **Credential Vendor** confirms the caller is a trusted sandboxed compute plane, looks up the table's registered `Storage Credential` IAM role, and returns a cached or freshly assumed **1-hour AWS STS token** scoped strictly to `s3:GetObject` on `s3://acme-lake-us/managed/tbl_9a81f0/*`.
4. **Plan Rewrite & Direct Scan:** The trusted query planner rewrites the logical plan to wrap the table scan with `Filter(filter_region(region))` and `Project(mask_ssn(ssn))`, then dispatches tasks to executors. Executors stream Parquet directly from S3 using the vended STS token—zero data bytes traverse the catalog.
5. **Async Audit & Lineage:** Upon completion, the driver asynchronously pushes an audit record and the resolved column-level lineage event to Kafka.

### Write Path Walkthrough (Managed Table Commit + UniForm Iceberg Translation)
1. **Write Token & Staging:** The compute engine requests a `READ_WRITE` vended token for `tbl_9a81f0`, writes new Parquet files directly to `s3://acme-lake-us/managed/tbl_9a81f0/`, and writes a staged Delta commit file `_staged_commits/004822.uuid.json`.
2. **Atomic Catalog Commit:** The engine calls `POST /tables/tbl_9a81f0/commits` with `expected_version: 4821` and an `Idempotency-Key`. The Metadata Service runs an ACID compare-and-swap updating `head_commit_version` from `4821` to `4822` and writes an outbox event.
3. **Metadata Materialization & Lineage:** An asynchronous **UniForm Coordinator** translates the Delta commit log diff into an Apache Iceberg `v4822.metadata.json` snapshot pointing to the exact same Parquet files. Concurrently, Kafka routes the write's column-level lineage edges to the Lineage Compactor and updates OpenSearch metadata.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture cleanly separates metadata from storage bytes. At enterprise scale, however, five gnarly engineering challenges immediately threaten security, latency, and multi-engine correctness.

---

### Deep Dive 1: Zero-Trust Credential Vending at 50K Vends/Sec

#### The Bottleneck & Failure Scenario
Legacy data platforms attached a broad AWS Instance Profile (e.g., `s3:*` on `s3://company-datalake/*`) directly to Spark EC2 nodes. Any user who could SSH or run `dbutils.fs.ls("s3://company-datalake/hr_payroll/")` bypassed table permissions entirely. Credential Vending solves this by giving compute nodes **zero static cloud credentials** and issuing path-scoped short-lived tokens per table.

However, two severe production walls appear at scale:
1. **Cloud STS Rate Limits & Policy Size Caps:** AWS STS `AssumeRole` enforces per-account/region TPS limits (`~600–2,000 TPS`) and caps inline Session Policy JSON at **2,048 characters**. A Spark query joining 40 tables across 500 concurrent users would instantly get throttled (`ThrottlingException`) if every resolve called STS cold.
2. **Long-Running Jobs & Path-Overlap Privilege Escalation:** Streaming pipelines and ETL jobs run for 8–24 hours, far longer than a 1-hour STS token TTL. Worse, if an attacker registers an external table at `s3://lake/finance/` while `s3://lake/finance/salaries/` is restricted, vending a prefix token for the parent folder leaks the restricted child folder.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Cluster-Wide IAM Instance Profiles** | Zero STS latency; works with any raw S3 tool. | Total breakdown of table/row/column security; lateral movement risk. | Legacy single-tenant dev sandboxes only. |
| **B. Control-Plane Data Proxy (Catalog Streams Parquet)** | Perfect byte-level access control; no cloud STS limits. | Catastrophic bandwidth cost & bottleneck (TB/s through control plane); kills lakehouse economics. | Tiny control datasets (<10 MB). |
| **C. Downscoped Vended STS/SAS/GCS Tokens + Scoped Token Cache + Prefix Tree Lock** | Direct S3 line-rate throughput; strict table-path isolation; works across AWS/Azure/GCP. | Must solve STS throttling, long-job renewal, and prefix overlap enforcement. | **Chosen Approach** (Unity Catalog / Polaris standard). |

#### Concrete Mechanics
1. **Inline Downscoped Session Policies:** The customer registers one IAM Role (`Storage Credential`) trusting the Catalog's AWS account with an `ExternalId` (preventing Confused Deputy attacks). When vending for `tbl_9a81f0`, the Credential Vendor calls `sts:AssumeRole` with an inline `Policy` restricting `s3:GetObject` strictly to `arn:aws:s3:::acme-lake-us/managed/tbl_9a81f0/*` and `s3:ListBucket` with `Condition: { StringLike: { "s3:prefix": ["managed/tbl_9a81f0/*"] } }`.
2. **Coalesced Token Caching (Defeating STS Throttling):** Notice that two users (`Alice` and `Bob`) who both pass AuthZ for `READ` on `tbl_9a81f0` need the *exact same* underlying storage capability (`s3:GetObject` on `tbl_9a81f0/*`) when running on trusted sandboxed compute! By keying the **Credential Cache** on `(storage_cred_id, normalized_table_prefix, access_mode)` (not `user_id`!), 1,000 users querying a hot `dim_customers` table share **1 STS call per 45 minutes** (with singleflight request coalescing), cutting STS API load by >95%.
3. **Proactive Background Renewal & Prefix Overlap Invariant:** The client SDK on the Spark driver refreshes vended tokens asynchronously at **75% of TTL** (minute 45 of 60) via a lightweight `/renew-credentials` endpoint (which re-checks AuthZ so revoked jobs fail renewal cleanly!). On every `CREATE TABLE` or `CREATE EXTERNAL LOCATION`, the Metastore runs a transactional **Radix/Prefix Overlap Check** against `storage_prefixes` (`prefix LIKE target%` and `target LIKE prefix%`) to guarantee no two securables ever share overlapping storage subtrees.

```text
[Trusted Driver] --1. Resolve(Alice, READ, tbl_9a81)--> [Policy Engine]
                                                               |
                                                        (2. AuthZ OK)
                                                               v
[S3: managed/tbl_9a81/*] <--5. Direct Scan-- [Driver]   [Cred Vendor]
                                                ^              |
                    4. Scoped STS (1hr TTL)     |    (3. Cache Lookup:
                    +---------------------------+     cred+prefix+READ)
                                                               |
                                                [Miss? Singleflight ->]
                                                [AWS STS AssumeRole + ]
                                                [Inline Path Policy   ]
```

---

### Deep Dive 2: Fine-Grained RLS, Column Masking & Compute Sandboxing

#### The Bottleneck & Failure Scenario
Row-Level Security (`region = current_user_region()`) and Column Masking (`CASE WHEN is_member('hr_admin') THEN ssn ELSE '***-**-' || right(ssn,4) END`) cannot be enforced by S3 bucket policies—S3 only understands object prefixes, not Parquet row groups or columns. Enforcement *must* happen inside the query engine by rewriting the query plan.

Here is the fatal flaw in naive implementations: **What if a user writes arbitrary Python/Scala code in a notebook?**
If the user's Python code runs in the same JVM/process or container that holds the vended STS token, the user can simply inspect environment memory, extract the STS token, and call `boto3.client('s3').get_object()` directly—completely bypassing the SQL planner's RLS filter and reading unmasked SSNs!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Client-Side Library / Unsandboxed Cluster Rewrite** | Low overhead; supports arbitrary RDD/Scala internals. | Trivially bypassed by reading vended STS token from process memory or raw Parquet path. | Trusted system ETL service accounts only (no RLS). |
| **B. Materialized Per-User / Per-Role Views (Physical Copies)** | Enforced at S3 prefix level. | Storage explodes combinatorially (`N roles × M tables`); stale copies; unmaintainable. | Never at enterprise scale. |
| **C. Query-Plan Rewriting + Split-Process Compute Sandboxing (Spark Connect / Trusted Driver)** | Air-gapped user code; zero-copy RLS & Masking; supports SQL, Python DataFrames, and multi-tenant clusters. | Disallows low-level Spark RDD/JVM reflection APIs; small gRPC serialization overhead. | **Chosen Approach** (Unity Catalog Shared / Serverless Compute). |

#### Concrete Mechanics
1. **Two-Tier Sandboxed Execution Architecture:**
   - **Untrusted User Sandbox (Container/MicroVM):** Runs user Python/R/Scala code inside a cgroup/seccomp-isolated container with **zero outbound cloud storage access** and **zero access to vended STS tokens**.
   - **Trusted Control Runtime (Spark Connect Driver + Executors):** Accepts declarative logical plans (DataFrame / SQL AST) over gRPC from the User Sandbox. Only this trusted process holds the user's OIDC identity, calls Unity Catalog, applies RLS/masking rewrites, and dispatches physical tasks with vended STS tokens to isolated executors.
2. **Deterministic AST Rewriting (Optimizer Safety):** During Catalyst / SQL logical plan analysis, whenever a `CatalogRelation(tbl_9a81f0)` node is resolved, the trusted planner injects:
   - **Row Filter Barrier:** Wraps the scan in `Filter(filter_region(region))` **before** any user-supplied `WHERE`, `JOIN`, or `GROUP BY`—and marks the filter as a **security barrier** so optimizer pushdowns cannot leak filtered rows via side-channel errors (e.g., an attacker writing `WHERE 1 / (CASE WHEN ssn = '123-45-6789' THEN 0 ELSE 1 END) = 1` to probe hidden rows via divide-by-zero exceptions!).
   - **Column Mask Projection:** Replaces every reference to `ssn` with `mask_ssn(ssn)` immediately above the row filter so downstream aggregates, sorts, and joins only ever see masked values.
3. **Single-User / External Engine Degradation Guardrail:** If an un-sandboxed legacy cluster or an external Iceberg engine (e.g., open-source DuckDB that cannot prove it will enforce UC RLS/masking UDFs) calls `:resolve` on a table that has active `ROW_FILTER` or `COLUMN_MASK` policies, the Policy Engine enforces **fail-closed governance**: it refuses raw STS vending unless the request routes through a **Governed Serverless Materialization Endpoint** (which executes the filter/mask server-side and vends a temporary filtered Parquet staging path).

```text
+-------------------------------+      +------------------------------------+
|  UNTRUSTED USER SANDBOX       |      |  TRUSTED ENGINE (Spark Connect)    |
|  (No S3 net, No STS tokens)   |      |                                    |
|  df = spark.table("customers")| gRPC | 1. Call UC :resolve (User OIDC)    |
|  df.filter("rev > 100").show()|----->| 2. Inject Security-Barrier AST:    |
|                               |      |    Project(mask_ssn(ssn), rev)     |
|  [Cannot steal STS or read    |<-----|      Filter(rev > 100) [User]      |
|   raw Parquet directly!]      | Rows |        Filter(filter_region) [RLS] |
|                               | Only |          Scan(s3://.../tbl_9a81)   |
+-------------------------------+      | 3. Executors scan S3 w/ Vended STS |
                                       +------------------------------------+
```

---

### Deep Dive 3: Automated Column-Level Data Lineage at 400K Edges/Sec

#### The Bottleneck & Failure Scenario
Enterprises need instant answers to two critical questions: *"If I drop or change `raw.orders.discount_amt`, which 200 downstream tables, ML models, and executive dashboards break?"* and *"Where did this leaked PII column originate?"*
Naive SQL regex parsers fail immediately on `SELECT *`, nested CTEs, Spark Python DataFrames, `MERGE INTO`, and multi-hop views. Conversely, recording every single edge from every recurring ETL run (e.g., an hourly job producing 500 edges × 8,760 runs/year) floods the graph store with **trillions of redundant edges**, causing "supernode" explosions (e.g., a central `dim_date` table linked to 500,000 downstream columns).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Offline SQL Text Regex / Log Scraper** | Zero engine integration needed. | Breaks on `SELECT *`, views, PySpark DataFrames, dynamic SQL, and aliases. | Legacy uninstrumented warehouses only. |
| **B. Synchronous Lineage Write on Query Commit** | Zero lineage lag. | Adds 50–200ms to query latency; lineage DB outage halts ETL production jobs. | Never at scale. |
| **C. Post-Optimizer AST Hook + Async Kafka Compaction + Time-Windowed Adjacency Graph** | 100% accurate across SQL/Python/views/MERGE; zero impact on query latency; collapses duplicate job runs by >20x. | Eventual consistency (15–60s lag); requires engine plugin/OpenLineage adapter. | **Chosen Approach** (Unity Catalog / OpenLineage standard). |

#### Concrete Mechanics
1. **Post-Analyzer AST Extraction (Engine Hook):** Instead of parsing raw SQL text, a lightweight listener inside the query engine hooks into the **Resolved Logical Plan** (after `SELECT *` expansion, view inlining, and alias resolution, *before* physical optimizations drop columns). It traverses expression trees (`Project`, `Aggregate`, `Join`, `MergeInto`, `InsertInto`) to emit precise tuples:
   `(src_securable_id, src_col) -> (dst_securable_id, dst_col, lineage_type: DIRECT|INDIRECT, entity_id: job_42)`.
   *(Note: Columns used in `WHERE`/`JOIN` predicates are tagged `INDIRECT` so impact analysis distinguishes data-copy dependencies from filter dependencies.)*
2. **Streaming Deduplication & Compaction:** Drivers batch lineage events and fire-and-forget to Kafka (`lineage.events.raw`). A **Flink / Stream Compactor** aggregates identical `(metastore_id, src_id, src_col, dst_id, dst_col, entity_id)` tuples in 5-minute tumbling windows, executing batched `UPSERT ... ON CONFLICT DO UPDATE SET last_seen_at = GREATEST(...), execution_count = execution_count + EXCLUDED.execution_count` against the dedicated Lineage Store. This compresses 400K raw EPS down to **< 15K graph upserts/sec**.
3. **Bounded Graph Traversal & Supernode Protection:** Lineage APIs store dual-indexed adjacency lists (forward index on `src_securable_id` for downstream impact; reverse index on `dst_securable_id` for upstream root cause). Multi-hop traversals enforce **BFS depth caps (default 3–5 hops)**, **time-window filters** (`last_seen_at >= NOW() - 90 days` to ignore dead experiments), and **fan-out truncation** (paginating supernodes like `dim_date` beyond 1,000 edges per hop) to guarantee `< 300ms` p99 graph responses.

---

### Deep Dive 4: Multi-Engine Interoperability (Delta UniForm) & Zero-Copy Delta Sharing

#### The Bottleneck & Failure Scenario
Modern enterprises are never single-engine: Data Engineering runs Spark/Delta, Analytics runs Trino/Snowflake (Iceberg), and external B2B partners consume curated datasets across clouds (`AWS -> GCP`). Copying petabytes of data between Delta and Iceberg doubles storage costs, introduces staleness, and duplicates governance policies. Meanwhile, traditional cross-org sharing forces partners to set up brittle SFTP drops, duplicate S3 buckets, or pay massive cloud egress bills.

#### Trade-Off Matrix (Multi-Engine Format Interop)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dual-Write / Scheduled ETL Sync (Delta -> Iceberg Copy)** | Completely independent engines. | 2x storage & compute cost; sync lag; split-brain schema evolution. | Legacy migration bridges only. |
| **B. Query-Time On-the-Fly Format Translation** | No extra metadata files stored. | Slow planning latency for large tables (100K+ Parquet files); incompatible with standard Iceberg clients. | Small tables only. |
| **C. Catalog-Managed Commits + UniForm Metadata Generation (Single Parquet Copy)** | Zero data duplication; native Delta & Iceberg REST clients read exact same Parquet files; ACID commits across formats. | Slight commit-to-Iceberg visibility lag (~1–5s if async); requires Parquet feature intersection (e.g., deletion vectors materialized or supported in Iceberg v3). | **Chosen Approach** (Delta UniForm + Iceberg REST). |

#### Concrete Mechanics
1. **Delta UniForm + Iceberg REST Catalog:** Because both Delta Lake and Apache Iceberg store data as standard **Apache Parquet** files and differ only in their JSON/Avro metadata logs (`_delta_log/*.json` vs `metadata/*.metadata.json` + Avro manifest lists), Unity Catalog acts as the **Single Commit Coordinator**.
   - On every Delta commit (`v4821 -> v4822`), the **UniForm Coordinator** reads the compact Delta commit delta (added/removed Parquet files + column min/max stats) and incrementally writes an Iceberg manifest + `v4822.metadata.json` pointing to the *identical* Parquet URIs.
   - External engines (Snowflake, Trino, BigQuery) speak the standard **Iceberg REST Catalog API** to Unity Catalog, receive `v4822.metadata.json` + downscoped vended STS tokens, and read the Parquet files directly—governed by the same RBAC grants and audit logs.
2. **Delta Sharing (Zero-Copy Cross-Org Protocol):**
   - A data provider grants a Recipient (`partner_acme`) read access to `prod.curated.market_ticks` (optionally scoped to `partition: country='US'` or a specific history window).
   - The recipient (running Python Pandas, PowerBI, Spark, or Snowflake—with *no* cloud IAM relationship to the provider!) sends an authenticated REST `POST /query` with optional predicate pushdown filters (`date >= '2026-12-01'`).
   - The **Delta Sharing Server** reads the Delta log, prunes 99% of irrelevant Parquet files using partition/min-max stats, generates **short-lived Pre-Signed HTTPS URLs** (15-min TTL) for only the matching Parquet files, and returns them as newline-delimited JSON.
   - To defeat painful cross-cloud egress fees (`AWS S3 -> GCP` at `$0.09/GB`), high-volume shares can optionally replicate curated Parquet blocks asynchronously to zero-egress object storage (**Cloudflare R2**) or regional cloud caches transparently behind the pre-signed URLs.

```text
                +-----------------------------------------+
                |   Unity Catalog (Commit & Share Plane)  |
                +-----+-----------------------------+-----+
                      |                             |
        (Iceberg REST + Vended STS)   (Delta Sharing: Pruned Pre-Signed URLs)
                      |                             |
                      v                             v
         [Trino / Snowflake / DuckDB]      [External Partner: Pandas/BI]
                      |                             |
                      +--------------+--------------+
                                     | (Direct HTTPS Parquet Fetch)
                                     v
       +-------------------------------------------------------------+
       |  s3://acme-lake/tbl_9a81/  (ONE Physical Copy of Parquet!)  |
       |    ├── part-0001.parquet  <-- Referenced by BOTH logs       |
       |    ├── _delta_log/004822.json                               |
       |    └── metadata/v4822.metadata.json (UniForm Iceberg)       |
       +-------------------------------------------------------------+
```

---

### Deep Dive 5: Multi-Region Scaling, Hierarchical AuthZ & Instant `REVOKE` Consistency

#### The Bottleneck & Failure Scenario
Evaluating whether user `Alice` (who belongs to 40 nested corporate IdP groups!) can `SELECT` `prod.finance.customers` requires resolving:
1. Group membership expansion (`Alice -> [eng, eu_staff, finance_readers, ...]`),
2. Hierarchical inheritance (`Metastore -> Catalog -> Schema -> Table`),
3. Explicit `DENY` overrides and ABAC tag expressions (`tag:pii = 'ssn'` inherited from schema or column).

Doing 5–6 recursive SQL joins across 170K QPS will melt the metadata DB. Yet aggressively caching AuthZ decisions for 10 minutes creates an unacceptable security vulnerability: if an employee is terminated or a CISO runs `REVOKE SELECT ON prod.hr.payroll FROM contractor_group`, waiting 10 minutes while they exfiltrate terabytes of payroll data violates enterprise compliance SLOs.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Uncached Live SQL Joins per Query** | Always linearizable. | Collapses above ~5K QPS; high p99 latency (>150ms). | Small internal tools only. |
| **B. Long-TTL Local Caching (10–30 min)** | Sub-5ms latency; effortless scale. | Unacceptable security exposure window after `REVOKE` or offboarding. | Public read-only catalogs only. |
| **C. Regional Metastore Shards + Flattened Group Bitmaps + Epoch-Fenced Push Invalidation** | `< 15ms` p99 AuthZ at 170K+ QPS; `< 2s` `REVOKE` propagation; strict GDPR data residency. | Requires pub/sub invalidation bus and monotonic `policy_epoch` checks. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Regional Metastore Isolation + Global Directory:** Each region (`us-east-1`, `eu-west-1`, `ap-southeast-1`) runs an independent Metastore cluster so EU metadata and PII tags never cross regional borders (GDPR/Schrems II compliance). A tiny, globally replicated **Global Routing Directory** maps `(workspace_id, catalog_name) -> regional_metastore_endpoint`. Cross-region reads route cleanly over mTLS to the owning region's metastore (or via read-only Delta Sharing federation).
2. **Flattened Transitive Group Closure + L1/Redis Policy Cache:** IdP group sync (SCIM) asynchronously pre-computes each principal's transitive `effective_group_ids` set and stores it in Redis keyed by `(metastore_id, principal_id, idp_epoch)`. On a `:resolve` request, the Policy Engine fetches the **Securable Ancestor Bundle** (`[catalog_id, schema_id, table_id]` + their explicit grants + attached ABAC tags) in a single pipelined Redis/L1 lookup and evaluates all 3 levels + tag expressions in-memory in `< 2ms`.
3. **Sub-2-Second `REVOKE` Enforcement via Policy Epochs:**
   - Every `GRANT`, `REVOKE`, `ALTER TAG`, or SCIM group removal commits inside the regional ACID DB, increments the affected `metastore_policy_epoch` (and `securable.policy_epoch`), and publishes an invalidation message on a low-latency **Regional Pub/Sub Bus (Redis Streams / NATS / Kafka)** to all Policy Engine pods.
   - Policy Engine pods immediately evict matching L1/L2 cache entries (`< 500ms` typical, `< 2s` worst-case).
   - **Lease Fallback Safety:** If a Policy Engine pod loses heartbeat to the invalidation bus for `> 5s`, its L1 cache automatically **self-invalidates and fails back to direct DB/Redis reads** (degrading latency slightly from 10ms to 40ms rather than ever serving stale permissions!).
   - *Bonus:* What about STS tokens already vended 10 minutes ago before the `REVOKE`? For high-sensitivity tables, the Credential Vendor reduces STS TTL to **15 minutes** (minimum AWS STS duration) and can optionally attach a short-lived **IAM Role Revocation Policy** (`aws:TokenIssueTime < revoke_timestamp`) on emergency break-glass offboarding to kill even in-flight STS tokens immediately.

```text
[Admin: REVOKE SELECT] --> [Regional ACID DB] (Bump policy_epoch: 41->42)
                                   |
                         (Outbox / PubSub <500ms)
                                   v
                      [Regional Invalidation Bus]
                       |                       |
                       v                       v
          [Policy Pod A: Evict L1]   [Policy Pod B: Evict L1]
          (Heartbeat lost >5s? --> Disable L1, Fail-Safe DB Read!)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Cloud STS / Azure AD Throttling (`429`)** | New queries fail to obtain S3/ADLS credentials; platform-wide query failures. | Coalesced token caching by `(cred, prefix, mode)` eliminates >95% of STS calls; **Adaptive Token TTL** extends cache reuse up to 50 min during cloud STS degradation; jittered exponential backoff + per-tenant bulkheads prevent one noisy tenant from starving others. |
| **Regional Metastore Primary DB Outage** | All DDL, table commits, and cache-miss resolves halt in that region. | Multi-AZ synchronous replication (`RPO = 0`, automated failover `< 30s`); **Read-Only Graceful Degradation Mode** serves cached metadata & read resolves from Redis/Read Replicas so existing BI dashboards and read queries survive while DDL returns `503 Retry-After`. |
| **Pub/Sub Invalidation Bus Partition** | `REVOKE` invalidation messages fail to reach Policy Engine pods (stale ALLOWs). | **Heartbeat Watchdog** on every Policy Engine pod: if no epoch heartbeat arrives for `5s`, disable local L1 cache and read directly from authoritative regional DB (fail-safe security over latency). |
| **Lineage / Search Pipeline Outage** | If coupled, blocks query completion; if dropped, breaks compliance audits. | Strictly decoupled via durable **Kafka buffers** (7-day retention). Drivers drop/spill to local ring buffer only after timeout, never failing user SQL queries. Downstream Lineage Compactors resume and replay smoothly upon recovery. |
| **UniForm Iceberg Translation Lag** | External Trino/Snowflake readers see stale Iceberg snapshot compared to Delta writers. | Track `delta_version - iceberg_version` lag metric per table; support optional `sync_uniform=true` flag for latency-sensitive tables (translates synchronously before commit ACK) and run periodic reconciler sweeps for stragglers. |

### Resiliency Patterns
- **Workload Bulkheads:** Separate API worker pools and DB connection pools into three strict tiers: `Tier 0` (Query Resolve & Credential Vending — highest priority), `Tier 1` (Table Commits & DDL), and `Tier 2` (Catalog Search, Lineage UI, Bulk Metadata Crawlers). A runaway BI crawler listing 10M tables can never starve production SQL execution.
- **Strict Tenant Quotas & Circuit Breakers:** Enforce per-tenant token-bucket rate limits on DDL, metadata listing (`LIST TABLES` cursor pagination capped at 1,000 items/page), and Lineage ingestion. Circuit breakers shed non-critical metadata enrichment (e.g., AI column description generation) under load.
- **Soft Delete + 7-Day Undrop Recovery:** `DROP TABLE` or `DROP SCHEMA` never deletes S3 Parquet files synchronously! It marks `deleted_at = NOW()` in `securables` (hiding it immediately from queries) and schedules physical garbage collection via an asynchronous **Vacuum / Reclamation Worker** after a 7-day grace window, allowing instant `UNDROP TABLE` recovery from human error.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Security (P0 Page):* Any `REVOKE` invalidation lag `> 5s`, any prefix-overlap constraint violation, unauthorized STS `AccessDenied` spike, or non-sandboxed compute attempting RLS-protected table resolution.
  - *Availability & Performance:* `:resolve` p99 latency (`< 80ms`), Credential Cache hit rate (`> 90%`), Cloud STS error/429 rate, UniForm translation lag (`< 10s`), and Kafka lineage consumer lag.
- **Distributed Tracing:** Propagate `x-catalog-trace-id` from Compute Driver -> API Gateway -> Policy Engine -> Credential Vendor -> Audit Log so admins can trace any query's exact authorization path and vended IAM session ARN in seconds.
- **Compliance & Auditability:** Every `:resolve`, `GRANT/REVOKE`, `CREATE/DROP`, Credential Vend (recording the exact STS `AssumedRoleId`), and Delta Share download emits an immutable JSON audit event landed into customer-queryable `system.access.audit` Delta tables (encrypted with Customer-Managed Keys / CMK).

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle `DROP TABLE` or `VACUUM` cleanup on managed tables without risking accidental data deletion during a catalog crash or bug?**
> Two-phase lifecycle decoupling. `DROP TABLE` only flips `deleted_at = NOW()` in the ACID metastore (`UNDROP TABLE` stays instant for 7 days). Only after the retention window passes does an asynchronous **Storage GC Worker** verify `deleted_at < NOW() - 7d`, confirm zero active Delta Sharing snapshots or Time-Travel pins reference the prefix, and batch-delete S3 objects. Every managed table lives under an opaque UUID path (`s3://root/<table_uuid>/`), so a recreated table with the same name never collides with a pending deletion.

**Q2: What happens if a customer has 50,000 tables inside a single schema and runs `SHOW TABLES` or an AI agent tries to discover relevant tables?**
> Never allow unbounded `SELECT * FROM securables WHERE parent_id = ?`. Enforce mandatory **keyset cursor pagination** (`max_results <= 1,000`, indexed on `(metastore_id, parent_id, name)`), and push authorization filtering into a **batch Policy Evaluator** (evaluating 1,000 candidate securables in one vectorized bitmask pass against the user's cached grants rather than 1,000 RPCs). For discovery/AI agents, route natural-language or keyword queries to **OpenSearch** with post-filtered RBAC security trimming so users only see tables they have `BROWSE` or `SELECT` privilege on.

**Q3: How do you prevent a malicious insider from bypassing Column Masking via side-channel inference (e.g., `ORDER BY ssn` or `WHERE ssn LIKE '123%'` or divide-by-zero probes)?**
> In our AST rewriter (Deep Dive 2), the **Column Mask Projection** replaces `ssn` with `mask_ssn(ssn)` *immediately* at the scan boundary—before any user-supplied `WHERE`, `JOIN`, `GROUP BY`, or `ORDER BY` executes. The query planner never evaluates user predicates against the raw underlying column, and **Security Barrier** markers forbid optimizer predicate pushdown below the RLS filter or column mask, closing both value-sorting and divide-by-zero error side channels.

**Q4: How do you support atomic multi-table transactions (e.g., updating `fact_orders` and `dim_inventory` together) in a lakehouse catalog?**
> Because Unity Catalog acts as the **Catalog-Managed Commit Coordinator** over a region-local ACID database (`securables.head_commit_version`), multi-table transactions become a single local ACID database transaction! Both tables write their Parquet files and staged `_delta_log/_staged_commits/` files to S3 independently; then the driver sends one `POST /commits:batch` request specifying `[(tbl_A, expected_v10, staged_A), (tbl_B, expected_v44, staged_B)]`. The Metastore validates both expected versions and bumps both head pointers atomically in one SQL transaction—or aborts both cleanly without exposing partial writes.

**Q5: How do you govern unstructured data (images, PDFs, audio, LLM weights) and AI/ML models alongside tabular SQL data?**
> Treat them as first-class securables in the exact same 3-level namespace: **Volumes** (`catalog.schema.volume_name`) map to dedicated cloud storage prefixes (`s3://bucket/volumes/<vol_uuid>/`) and use the exact same RBAC (`READ_VOLUME`, `WRITE_VOLUME`), prefix-overlap prevention, and **Credential Vending** pipeline so Python/PyTorch loaders access `/Volumes/prod/ml/pdfs/doc1.pdf` via downscoped STS tokens. **Registered Models** (`catalog.schema.fraud_model`) store immutable version pointers, artifact URIs, and lineage edges linking training tables -> model versions -> serving endpoints.

**Q6: How does the catalog stay fast when an organization has 100,000 fine-grained ABAC tag policies or deeply nested views (`View C -> View B -> View A -> Table`)?**
> Two optimizations. First, **View Definer vs. Invoker Semantics:** When a user queries `View C`, the planner resolves permissions at the view boundary (checking if the user has `SELECT` on `View C` and if the view owner has `SELECT` on `View B/A/Table`), avoiding redundant per-caller permission checks on underlying tables while still applying any caller-dependent RLS/Column Masks on the base tables. Second, **Tag-to-Policy Inverted Index:** Rather than scanning 100,000 policies per query, the Policy Engine looks up only the 2–5 tags actually attached to the target table/columns (`(metastore_id, tag_key, tag_val) -> policy_ids`) in `O(tags_on_table)` time—constant time regardless of total policies in the enterprise.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Strict **Control Plane vs. Data Plane** split: catalog serves metadata, AuthZ, AST policies, and tokens (`< 25ms`); compute streams Parquet directly from S3/ADLS/GCS. |
| **Namespace & Data Model** | Unified 3-level namespace (`catalog.schema.securable`) backed by **immutable UUIDs** (`securable_id`) in region-local ACID DB (Spanner / Sharded Postgres by `metastore_id`). |
| **Zero-Trust Storage Access** | **Credential Vending**: downscoped short-lived AWS STS / Azure SAS / GCP tokens per table prefix; coalesced cache by `(cred, prefix, mode)` defeats STS throttling; prefix-overlap DB lock. |
| **RLS & Column Masking** | **Security-Barrier AST Rewriting** inside a **Trusted Runtime** (Spark Connect) air-gapped from the **Untrusted User Sandbox** (no raw S3 access or STS tokens in user containers). |
| **Column-Level Lineage** | Post-optimizer resolved logical plan hooks -> **Kafka** -> **Stream Compactor** (20x dedup) -> dedicated bidirectional **Adjacency Graph Store** (`< 300ms` bounded BFS). |
| **Multi-Engine & Sharing** | **Catalog-Managed Commits + Delta UniForm** (one Parquet copy, dual Delta + Iceberg REST metadata) + **Delta Sharing** (pruned short-lived Pre-Signed URLs, zero copy). |
| **Fast AuthZ & `REVOKE`** | Regional metastores (GDPR residency) + flattened IdP group cache + **monotonic `policy_epoch` pub/sub invalidation (`< 2s`)** with fail-safe DB fallback on heartbeat loss. |
| **Safety & Day-2 Ops** | Soft delete + 7-day `UNDROP` window before async S3 GC; tiered workload bulkheads (`Resolve > DDL > Crawlers`); immutable CMK-encrypted `system.access.audit` tables. |
