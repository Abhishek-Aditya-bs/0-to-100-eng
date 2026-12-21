# Design a Global Data & Record De-Duplication Service for Massive Ingestion Streams

> **Target Context:** Enterprise Data Platform (Salesforce, Rubrik, Databricks, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Global Data & Record De-Duplication Service sits at the front door of an enterprise data platform, continuously inspecting massive ingestion streams and historical lakehouse tables to eliminate duplicate events, resolve fuzzy cross-source entity duplicates (e.g., `"Jon Smith, Acme Inc."` in Salesforce vs. `"J. Smith, ACME Corp"` in Marketo), and synthesize a single authoritative **Golden Record** per real-world entity. In modern enterprise platforms, this service must solve **two fundamentally different problems** under one roof: **Exact Event/ID Deduplication** (filtering at-least-once producer retries and duplicate backup/CDC payloads at millions of records per second) and **Fuzzy Entity Resolution** (probabilistic matching, clustering, and survivorship across billions of heterogeneous multi-tenant records).

Three core architectural tensions make this system notoriously hard at scale:

1. **Sub-Millisecond Exact Throughput vs. Unbounded Historical Memory (False Positives vs. False Negatives):** At 1M–3M records/sec across 10B+ historical records, an exact hash map cannot fit in RAM, yet raw disk lookups collapse under NVMe IOPS saturation. Probabilistic L1 filters (Bloom/Cuckoo) solve RAM pressure, but a **false positive** silently drops a legitimate customer order or financial event, whereas a **false negative** corrupts downstream analytics, double-bills usage, or duplicates warehouse rows.
2. **Sub-Linear Fuzzy Recall vs. $O(N^2)$ Pairwise Explosion & Cluster Snowballing:** Comparing every incoming record against 10B historical entities requires $10^{10}$ evaluations per event—physically impossible. Blocking and LSH cut comparisons to sub-linear space, but naive blocking collapses on high-frequency skew keys (`"Smith"`, `"N/A"`), and naive transitive merging (`A≈B` and `B≈C => A=C`) causes catastrophic **cluster snowballing**, swallowing thousands of unrelated records into one giant corrupted cluster.
3. **Real-Time Streaming Freshness vs. Batch Backfill Consistency & Reversibility:** Enterprise tenants constantly stream real-time Kafka events *while* backfilling 500M legacy rows from Snowflake/S3 or updating custom matching rules. Both paths must converge to identical Golden Records without race-induced clobbering—and every automated merge must remain **100% reversible** via an immutable lineage audit trail when a steward spots a false merge.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Exact Event & Payload Deduplication:** Deduplicate incoming streaming events by deterministic `event_id` or canonical `content_hash` over configurable sliding windows (24h hot, 30d warm, infinite for canonical keys) with zero silent false-positive drops.
2. **Multi-Tenant Schema-Agnostic Rule Configuration:** Allow tenants to onboard arbitrary entity schemas (Contacts, Accounts, Product SKUs, Backup Assets) and configure declarative normalization, blocking keys, fuzzy match weights, and field-level survivorship rules without code deployments.
3. **Fuzzy Entity Resolution & Golden-Record Materialization:** Detect near-duplicate records across disparate sources (typos, abbreviations, phonetic variants, semantic aliases), group them into entity clusters, and materialize a unified Golden Record with per-field source provenance.
4. **Reversible Merge, Manual Un-Merge & Stewardship:** Quarantine ambiguous borderline matches for human review, support manual merges and **lossless un-merges** (re-materializing split clusters from immutable source records), and enforce persistent `DO_NOT_MERGE` negative constraints.
5. **Unified Real-Time Streaming & Batch Backfill:** Process both low-latency Kafka streams and multi-hundred-million-row S3/Iceberg batch backfills through the same matching semantics, plus **shadow-mode rule dry runs** before promoting new rule versions.
6. **Low-Latency Read & CDC Broadcast:** Serve Golden Records by `golden_id` or any contributing `(source_system, source_id)` alias, and emit ordered CDC events (`GOLDEN_CREATED`, `GOLDEN_MERGED`, `GOLDEN_SPLIT`) to downstream consumers.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Exact)** | **0% false-positive drops** (every L1 hit verified against exact store); **< 0.001% false-negative leakage** across crashes via WAL/checkpointed state. |
| **Correctness (Fuzzy)** | Tenant-configurable operating point; default **>= 99.5% auto-merge precision** and **>= 95% recall**, with borderline matches routed to review. |
| **Throughput & Corpus** | **1M records/sec avg**, **3M records/sec peak** exact ingestion; **100K avg / 300K peak** fuzzy entity upserts/sec; **10B+ historical entities** across **50K tenants**. |
| **Latency** | Exact Dedup Gate: `< 10ms` p99; Streaming Fuzzy Resolution: `< 500ms` p99; Golden-Record Read API: `< 15ms` p99; 100M-row Batch Backfill: `< 30 min`. |
| **Availability** | **99.99%** for Exact Ingestion Gate & Golden-Record Read API; **99.95%** for Fuzzy Resolution & Control Plane. |
| **Consistency Model** | **Strong per-key linearizability** inside each Exact Dedup partition; **eventual monotonic convergence (`< 2s` SLA)** for Fuzzy Clusters & Golden Records. |
| **Durability & Privacy** | **RPO = 0** for immutable raw source records and merge graph; strict tenant isolation, PII blind-indexing (HMAC), and GDPR/CCPA crypto-shredding. |

### Out of Scope
- Building upstream CDC capture connectors or SaaS polling extractors (handled by Debezium, Fivetran, or Airbyte).
- Training foundational multilingual embedding models from scratch (we serve compact, fine-tuned off-the-shelf encoders like MiniLM/BGE).
- General-purpose OLAP BI dashboarding or ad-hoc SQL warehouse execution over deduplicated tables.

---

## 3. Back-of-the-Envelope Estimations

Assume an enterprise multi-tenant data platform at **Salesforce Data Cloud / Databricks / Amazon Catalog** scale: **50,000 tenants**, **1M records/sec avg (3M peak)** total stream ingestion, and **10B historical canonical entity records** (10% of incoming events are entity upserts requiring fuzzy resolution; 100% traverse the Exact Dedup Gate first).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Stream Ingestion** | 1M rec/sec × 86,400 sec | **~86.4B events/day** |
| **Ingress Network Bandwidth** | 1M rec/s × 1.5 KB avg (3M peak) | **1.5 GB/s avg (4.5 GB/s peak)** |
| **L1 Exact Filter RAM (24h Hot)** | 86.4B keys × 10 bits/key (~0.8% FPR) | **~108 GB RAM** (fleet-wide) |
| **L2 Exact NVMe State (24h Hot)** | 86.4B keys × 40 B compressed RocksDB | **~3.5 TB NVMe** (fleet-wide) |
| **L3 Warm Exact Index (30d)** | 2.6T keys × 10 B compressed Parquet | **~26 TB on S3** |
| **Historical Canonical Corpus** | 10B entities × 2 KB avg raw (~600 B Parquet) | **20 TB raw (~6 TB Parquet)** |
| **Canonical L1/L2 Key Index** | 10B keys (16b Cuckoo / 48B RocksDB) | **20 GB RAM / 480 GB NVMe** |
| **Fuzzy Blocking Inverted Index** | 10B entities × 5 keys × 16 B/posting | **~800 GB NVMe/RAM** |
| **Semantic Vector Index (ANN)** | 10B entities × 64 B (PQ-compressed) | **~640 GB DiskANN/NVMe** |
| **Unblocked Pairwise Math** | 100K upserts/s × 10B historical | **$10^{15}$ pairs/s (Impossible!)** |
| **Blocked Pairwise Math** | 100K upserts/s × 50 avg candidates | **5M pairs/s (~100 CPU nodes)** |

### Architectural Implications
- **3-Tier Exact Dedup Storage Is Non-Negotiable:** Keeping 86.4B daily keys in a plain RAM hash table requires `> 5 TB` of expensive memory, while sending 3M lookups/sec straight to disk melts NVMe IOPS. A **108 GB L1 probabilistic filter** eliminates `99.2%` of disk reads for novel records, leaving L2 RocksDB (`3.5 TB NVMe`) to verify only true duplicates and the `0.8%` L1 false positives (`~24K/sec` peak—trivial for a 128-shard NVMe fleet).
- **Sub-Linear Candidate Generation Is Mandatory for Fuzzy Matching:** Checking every entity upsert against 10B records requires $10^{15}$ comparisons/sec. Multi-key blocking + MinHash LSH + ANN compresses the candidate set by **8 orders of magnitude** (from 10B down to ~50 candidates per record), turning an intractable problem into a `5M pairs/sec` stateless scoring tier.
- **Strict Separation of Exact Gate vs. Fuzzy Plane:** Because the Exact Gate runs in `< 10ms` at 3M EPS with fixed per-key state, while Fuzzy Resolution performs multi-index scatter-gather, ML inference, and graph clustering (`< 500ms`), coupling them synchronously would stall stream ingestion during fuzzy spikes or backfills.

---

## 4. Core Entities & Data Model

One invariant governs the entire data architecture: **Raw Source Records are immutable; Clusters and Golden Records are derived projections.** We never overwrite or discard an original record during a merge. Instead, merges and un-merges append edges to an explicit entity graph, and the Golden Record is deterministically re-computed from its member source records. This single choice guarantees auditability, rule replayability, and 100% lossless un-merge.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Exact Dedup (L1/L2/L3)** | **Stateful Sharded Workers (Cuckoo/Bloom RAM + RocksDB/Aerospike NVMe) + S3 Iceberg** | Sub-millisecond local key lookups, O(1) time-sliced TTL expiry, zero-copy incremental checkpoints, cheap 30d cold spill to S3. |
| **Fuzzy Blocking & LSH Index** | **Sharded RocksDB Inverted Index** (partitioned by `tenant_id, block_key`) | High write throughput for posting appends, prefix scans for phonetic/LSH bands, compact delta-encoded posting lists (`800 GB` total). |
| **Semantic Vector Index** | **DiskANN / HNSW-PQ** (sharded by `tenant_id`) | Sub-20ms top-K approximate nearest neighbors over 10B PQ-compressed embeddings without requiring terabytes of DRAM. |
| **Entity Graph, Clusters & Golden Records** | **Sharded PostgreSQL / CockroachDB** (sharded by `tenant_id`, sub-sharded by `cluster_id`) | ACID optimistic locking (`cluster_version`) on concurrent merges/splits, fast point lookups by `golden_id` and `(source_system, source_id)`. |
| **Raw Records & Merge Audit Log** | **Apache Iceberg on S3 + Kafka** | Immutable, time-travelable raw record archive (`6 TB` compressed) enabling unified Spark batch backfills and regulatory audit trails. |
| **Tenant Rules & Schema Registry** | **PostgreSQL + Local Worker Cache** | Strongly consistent versioned matching DSL rules pushed via control-plane invalidation in `< 1s`. |

### Concrete Schema Outline

```sql
-- 1. Tenant Matching & Survivorship Rule Registry (Control Plane)
CREATE TABLE tenant_match_rules (
  tenant_id        UUID        NOT NULL,
  entity_type      VARCHAR(64) NOT NULL, -- e.g., 'contact', 'sku', 'asset'
  rule_version     INT         NOT NULL,
  status           VARCHAR(16) NOT NULL, -- DRAFT|SHADOW|ACTIVE|DEPRECATED
  exact_ttl_sec    INT         NOT NULL DEFAULT 86400,
  rule_spec_json   JSONB       NOT NULL, -- Normalization, blocking, weights,
                                         -- thresholds, survivorship rules
  created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, entity_type, rule_version)
);

-- 2. Immutable Source Record Index (Metadata; full payload in S3 Iceberg)
CREATE TABLE source_records (
  tenant_id        UUID        NOT NULL,
  source_system    VARCHAR(64) NOT NULL, -- 'salesforce', 'marketo', 'erp'
  source_id        VARCHAR(128) NOT NULL,
  record_id        UUID        NOT NULL, -- Internal immutable ULID/UUID
  content_hash     BYTEA       NOT NULL, -- SHA-256 of canonicalized fields
  cluster_id       UUID        NOT NULL, -- Current owning cluster
  payload_uri      TEXT        NOT NULL, -- Iceberg/S3 pointer + offset
  source_ts        TIMESTAMPTZ NOT NULL, -- Event timestamp from source
  ingested_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, source_system, source_id),
  UNIQUE (tenant_id, record_id)
);

-- 3. Entity Cluster Header (Optimistic concurrency anchor)
CREATE TABLE entity_clusters (
  tenant_id        UUID        NOT NULL,
  cluster_id       UUID        NOT NULL,
  entity_type      VARCHAR(64) NOT NULL,
  member_count     INT         NOT NULL DEFAULT 1,
  cluster_version  BIGINT      NOT NULL DEFAULT 1, -- CAS fencing epoch
  status           VARCHAR(16) NOT NULL, -- ACTIVE|MERGED_INTO|QUARANTINED
  redirect_id      UUID,                 -- Forwarding pointer if merged
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, cluster_id)
);

-- 4. Explicit Entity Graph Edges (Enables anti-snowballing & un-merge!)
CREATE TABLE cluster_edges (
  tenant_id        UUID        NOT NULL,
  record_a_id      UUID        NOT NULL, -- Canonical ordering: a < b
  record_b_id      UUID        NOT NULL,
  edge_type        VARCHAR(20) NOT NULL, -- AUTO_MATCH|MANUAL_MERGE|DO_NOT_MERGE
  match_score      REAL        NOT NULL, -- [0.0 .. 1.0]
  rule_version     INT         NOT NULL,
  evidence_json    JSONB       NOT NULL, -- Which features/blocks fired
  active           BOOLEAN     NOT NULL DEFAULT TRUE,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, record_a_id, record_b_id)
);

-- 5. Materialized Golden Records (Derived View; re-computable from members)
CREATE TABLE golden_records (
  tenant_id        UUID        NOT NULL,
  golden_id        UUID        NOT NULL, -- Matches active cluster_id
  entity_type      VARCHAR(64) NOT NULL,
  cluster_version  BIGINT      NOT NULL,
  attributes_json  JSONB       NOT NULL, -- Unified surviving field values
  provenance_json  JSONB       NOT NULL, -- { "email": "rec_91", "phone": "rec_44" }
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, golden_id)
);

-- 6. Immutable Merge / Split Audit Trail (Append-only, partitioned by month)
CREATE TABLE merge_audit_log (
  audit_id         UUID        NOT NULL,
  tenant_id        UUID        NOT NULL,
  action           VARCHAR(24) NOT NULL, -- AUTO_MERGE|MANUAL_MERGE|UNMERGE|SPLIT
  actor_id         VARCHAR(64) NOT NULL, -- 'system:rule_v4' or 'user:steward_7'
  before_clusters  UUID[]      NOT NULL,
  after_clusters   UUID[]      NOT NULL,
  reason           TEXT,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (created_at, tenant_id, audit_id)
) PARTITION BY RANGE (created_at);
```

**Exact Dedup L2 RocksDB Key Layout (Per Partition):**
```text
Key:   [tenant_hash: 8B][time_bucket: 4B][dedup_key_sha256: 16B]  (28 bytes)
Value: [first_seen_ts: 8B][record_id: 16B][status_flags: 1B]      (25 bytes)
```
*(Prefixing by `time_bucket` allows dropping expired 1-hour SSTables via `DeleteFilesInRange` in $O(1)$ without tombstone compaction storms.)*

---

## 5. API & System Interface Contract

All APIs require `Authorization: Bearer <JWT>` carrying a cryptographically signed `tenant_id` claim; mutating calls enforce `Idempotency-Key` headers stored for 48 hours.

### 1. High-Throughput Batch Stream Ingestion (gRPC / HTTP2)
```http
POST /v1/ingest:batch
X-Tenant-Id: tnt_acme_01
Idempotency-Key: batch_019a_8821
```
**Request:**
```json
{
  "entity_type": "contact",
  "dedup_mode": "EXACT_AND_FUZZY",
  "records": [
    {
      "event_id": "evt_sf_998120",
      "source_system": "salesforce",
      "source_id": "0035f00000A1b2C",
      "source_ts": "2026-12-21T16:40:00Z",
      "payload": {
        "full_name": "Jonathon Smith",
        "email": "j.smith@acme.io",
        "phone": "+1-415-555-0199"
      }
    }
  ]
}
```
**Response (`202 Accepted`, `< 10ms` p99 after Exact Gate):**
```json
{
  "accepted": 1,
  "exact_duplicates_dropped": 0,
  "results": [
    {
      "event_id": "evt_sf_998120",
      "exact_status": "NEW",
      "record_id": "rec_01JFK89A",
      "fuzzy_status": "QUEUED"
    }
  ]
}
```

### 2. Declare / Version Schema-Agnostic Matching Rule
```http
POST /v1/rules
X-Tenant-Id: tnt_acme_01
Idempotency-Key: rule_contact_v5
```
**Request:**
```json
{
  "entity_type": "contact",
  "rollout_mode": "SHADOW",
  "exact_dedup": { "key_fields": ["event_id"], "ttl_seconds": 86400 },
  "blocking": [
    { "type": "COMPOSITE", "fields": ["norm_email_domain", "phonetic_last"] },
    { "type": "MINHASH_LSH", "field": "full_name_address", "bands": 20, "rows": 5 }
  ],
  "scoring": { "model": "fellegi_sunter_v2", "auto_merge": 0.92, "review": 0.70 },
  "survivorship": {
    "email": { "strategy": "SOURCE_PRIORITY", "order": ["billing", "salesforce", "marketo"] },
    "phone": { "strategy": "MOST_RECENT_NON_NULL" }
  }
}
```

### 3. Golden-Record Lookup (By Golden ID or Any Source Alias)
```http
GET /v1/golden-records?source_system=marketo&source_id=mk_4421
X-Tenant-Id: tnt_acme_01
```
**Response (`200 OK`, `< 15ms` p99, `ETag: "cv-14"`):**
```json
{
  "golden_id": "cl_88412",
  "cluster_version": 14,
  "member_count": 3,
  "attributes": {
    "full_name": "Jonathon Smith",
    "email": "jon.smith@acme.io",
    "phone": "+1-415-555-0199"
  },
  "provenance": {
    "full_name": { "source": "salesforce", "record_id": "rec_01JFK89A" },
    "email": { "source": "billing", "record_id": "rec_01JAA10B" }
  },
  "source_aliases": ["salesforce:0035f00000A1b2C", "marketo:mk_4421", "billing:cus_88"]
}
```

### 4. Reversible Manual Un-Merge / Split
```http
POST /v1/clusters/cl_88412/unmerge
X-Tenant-Id: tnt_acme_01
Idempotency-Key: unmerge_cl88412_rec4421
If-Match: "cv-14"
```
**Request:**
```json
{
  "detach_record_ids": ["rec_01JAA10B"],
  "add_never_match_rule": true,
  "reason": "Father and son sharing family home phone number"
}
```
*Returns `200 OK` with both newly re-materialized Golden Records (`cl_88412` v15 and new `cl_99004` v1) plus `audit_id`.*

### 5. Submit Batch Backfill / Rule Re-Evaluation Job
```http
POST /v1/backfill/jobs
X-Tenant-Id: tnt_acme_01
Idempotency-Key: backfill_2026_12_21
```
**Request:**
```json
{
  "entity_type": "contact",
  "source_uri": "s3://acme-lake/iceberg/raw_contacts@snap_90421",
  "rule_version": 5,
  "execution_mode": "SHADOW_DIFF",
  "max_write_qps": 25000
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture splits ingestion into a **Fast Exact Gate** (absorbs 1M–3M EPS in `< 10ms`) and an **Asynchronous Fuzzy Resolution Plane** (normalizes, blocks, scores, clusters, and materializes Golden Records in `< 500ms`), unified with a **Batch Backfill Engine** over the exact same Cluster Coordinator and Rule Compiler.

```text
  [Streams: Kafka / SDK / API]              [Batch: S3 / Iceberg / Snowflake]
               |                                            |
               v                                            v
  +------------+---------------+               +------------+---------------+
  | Edge Gateway & Router      |               | Spark/Flink Backfill Runner|
  | (Auth, Tenant Quota, Hash) |               | (Shared Resolution Kernel) |
  +------------+---------------+               +------------+---------------+
               |                                            |
               v                                            |
  +------------+-----------------------------------+        |
  | EXACT DEDUP GATE (Sharded Stateful, 3M EPS)    |        |
  |  L1: Rotating Bloom/Cuckoo RAM (~108 GB)       |        |
  |  L2: RocksDB/Aerospike NVMe TTL (~3.5 TB)      |        |
  |  L3: Cold Iceberg Index on S3 (30d Warm)       |        |
  +------+----------------------------+------------+        |
         | Exact Dup -> Drop & Metric | Unique              |
         v                            v                     |
  [Dedup Audit Log]         [Kafka: records.unique]         |
                                      |                     |
         +----------------------------+---------------------+
         |                            |
         v                            v
  [S3 Iceberg: Raw Archive]  +--------+-------------------------------+
                             | FUZZY RESOLUTION PIPELINE (100K-300K/s)|
                             | 1. Normalizer + Tenant Rule Compiler   |
                             | 2. Candidate Gen: Blocking + LSH + ANN |
                             | 3. Pairwise Scorer (F-S + LightGBM)    |
                             +--------+-------------------------------+
                                      |
            +-------------------------+------------------------+
            | Score >= 0.92           | 0.70 <= Score < 0.92   | < 0.70
            v                         v                        v
  +---------+---------------+  +------+--------------+  [New Singleton
  | Cluster & Survivorship  |  | Steward Review Queue|   Cluster]
  | Coordinator (CAS Epoch) |  | (Human-in-the-Loop) |
  +----+---------------+----+  +---------------------+
       |               |
       v               v
  +----+--------+  +---+-----------------+     +----------------------+
  | Entity DB   |  | Kafka: golden.cdc   |---->| Read Cache (Redis) + |
  | (Graph,     |  | (Created/Merged/    |     | Golden Read API      |
  |  Golden,    |  |  Split Events)      |     | (<15ms p99)          |
  |  Audit Log) |  +---------------------+     +----------------------+
  +-------------+
```

### Write / Ingestion Path Walkthrough
1. **Ingress & Partitioning:** Events enter via gRPC/HTTP batch endpoints or Kafka connectors. The **Edge Router** authenticates `tenant_id`, enforces per-tenant token-bucket quotas, extracts the exact dedup key (`event_id` or canonical `content_hash`), and routes by `hash(tenant_id, dedup_key)` to the owning **Exact Dedup Shard**.
2. **3-Tier Exact Gate (`< 10ms`):** The shard checks its **L1 Rotating Cuckoo/Bloom Filter** in RAM. If L1 returns negative, the key is guaranteed novel—it inserts into L1 and L2 RocksDB, acknowledges `NEW`, and publishes to `records.unique`. If L1 returns positive, it verifies against **L2 RocksDB** (and L3 cold index if within extended lookback) to eliminate false positives before dropping confirmed duplicates.
3. **Immutable Raw Persistence:** Every unique record is written asynchronously to the **S3 Iceberg Raw Archive** (`RPO = 0`) and simultaneously enters the **Fuzzy Resolution Pipeline** (if `EXACT_AND_FUZZY`).
4. **Normalize & Candidate Generation:** The worker applies the tenant's compiled rule spec (lowercasing, address standardization, phone E.164 formatting), generates blocking keys + MinHash LSH bands + optional embedding vector, and scatter-gathers top candidate `record_id`s from the **Blocking Index** and **DiskANN Vector Index**.
5. **Pairwise Scoring & Clustering:** Candidates pass through a two-stage scorer (fast Fellegi-Sunter filter -> calibrated LightGBM model). High-confidence pairs (`>= 0.92`) go to the **Cluster Coordinator**, which validates anti-snowballing constraints, appends weighted edges to `cluster_edges`, re-runs deterministic survivorship rules, commits the updated `golden_records` row with CAS `cluster_version + 1`, and emits a `golden.cdc` event.

### Read / Lookup Path Walkthrough
1. A CRM UI, checkout service, or AI agent calls `GET /v1/golden-records?source_system=marketo&source_id=mk_4421`.
2. The **Golden Read API** checks **Redis Cluster** keyed by `(tenant_id, alias)` -> `golden_id` -> Golden Record payload (`< 5ms` p99).
3. On cache miss, it queries the tenant's **Entity DB** read replica via `source_records` to resolve `cluster_id`. If `entity_clusters.status == 'MERGED_INTO'`, it follows the `redirect_id` forwarding pointer (path-compressed on write to max 1 hop), fetches the active `golden_records` row, populates Redis with `cluster_version`, and returns in `< 15ms` p99.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture cleanly handles steady traffic, but five real-world stress points will shatter a naive implementation at 3M EPS and 10B historical entities.

---

### Deep Dive 1: Tiered Exact Deduplication — Solving False Positives, False Negatives & TTL Expiry

#### The Bottleneck & Failure Scenario
At **3M events/sec** and **86.4B daily keys**, two traps destroy exact deduplication engines:
1. **The False-Positive Data Loss Trap:** A classic Bloom filter configured at 1% FPR says *"already seen"* for 30,000 brand-new unique events *every single second*. If you drop on an L1 Bloom hit without exact verification, you silently destroy 1% of your customers' orders or telemetry!
2. **The TTL Expiry & Crash False-Negative Trap:** Standard Bloom filters do not support deletion—once saturated after 24 hours, FPR spikes to 50%+, flooding disk. Conversely, if a stateful worker crashes and loses in-memory L1 state without durable recovery, it lets duplicates slip through (false negatives).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure RAM Hash Set / Redis** | Exact lookups, trivial TTL. | `86.4B × 64 B ≈ 5.5 TB RAM` (+ replication = `11 TB RAM`); ruinous cloud cost. | Small streams (<50M daily keys). |
| **B. Direct RocksDB / Aerospike Lookups** | Exact, durable on NVMe. | 3M random disk lookups/sec thrash NVMe IOPS and blow `< 10ms` p99 tail latency. | Write-light workloads (<100K EPS). |
| **C. Single Bloom Filter Alone** | Tiny RAM (~108 GB). | **Silent false-positive data loss**; cannot expire old keys cleanly. | Unacceptable for enterprise data. |
| **D. 3-Tier L1 Time-Sliced Cuckoo/Bloom -> L2 RocksDB NVMe -> L3 Cold Iceberg** | **0% false-positive drops**; 99%+ RAM absorption; O(1) hourly TTL drops; WAL-backed crash safety. | Slight engineering complexity coordinating L1 slices with L2 SSTables. | **Chosen Approach** (3M EPS scale). |

#### Concrete Mechanics
1. **Zero-False-Positive Lookup Protocol:** L1 filters mathematically guarantee **zero false negatives** (if L1 says `ABSENT`, the key is 100% new). On an L1 `PRESENT` hit, the worker *always* performs a point lookup in **L2 RocksDB** (using RocksDB's internal block-cache + per-SSTable Ribbon filter) before deciding to drop. Only a confirmed exact match of the full 128/256-bit key triggers a drop.
2. **Time-Sliced Rotating Filters (O(1) TTL Eviction):** Instead of one monolithic Bloom filter, each shard maintains **24 hourly filter slices** (for a 24h window). Writes append only to `Slice[current_hour]`; reads probe active slices in parallel (SIMD bit-probing takes `< 1 µs`). When hour 25 starts, `Slice[hour - 24]` is freed in $O(1)$ RAM, and the matching time-bucketed RocksDB SSTable range is dropped cleanly without compaction amplification.
3. **L3 Cold Index & Crash Recovery (Zero False Negatives):** If a tenant configures a 30-day window and L1/L2 miss on an event whose `source_ts` is older than 24h, the event checks **L3** (hourly-partitioned Parquet files on S3 with embedded Parquet Bloom footers cached on local NVMe). To survive node crashes without false negatives, every L2 write goes to RocksDB's WAL (replicated synchronously via Kafka changelog / Raft peer), and standby replicas maintain warm L1 slices in memory for `< 5s` failover.

```text
Incoming Key (tenant_id, dedup_key)
       |
       v
+------+---------------------------+
| L1: 24x Hourly Bloom/Cuckoo RAM  |-- ABSENT (99.2%) --> Insert L1+L2
+------+---------------------------+                      Emit UNIQUE
       | PRESENT (Dups + 0.8% FP)
       v
+------+---------------------------+
| L2: Local RocksDB NVMe (24h TTL) |-- EXACT HIT --> DROP (Confirmed Dup)
+------+---------------------------+
       | MISS (Was L1 False Positive!)
       v
 [Is source_ts > 24h & 30d window?]
   |-- NO  --> Insert L1+L2, Emit UNIQUE (Zero FP data loss!)
   +-- YES --> Check L3 S3 Iceberg Bloom Footer -> Hit: DROP / Miss: NEW
```

---

### Deep Dive 2: Fuzzy Entity Resolution — Breaking the $O(N^2)$ Wall & Super-Block Skew

#### The Bottleneck & Failure Scenario
Exact keys catch retries, but enterprise records arrive from 20 siloed SaaS tools with typos (`"Jonathon"` vs `"Jonathan"`), formatting noise (`"(415) 555-0199"` vs `"+14155550199"`), and missing fields. Comparing against 10B records is impossible ($O(N^2)$). Even after adding **Blocking Keys** (grouping records by a shared token like `last_name` or `email_domain`), two real-world traps break production pipelines:
- **Recall Blind Spots:** Blocking only on `email` misses records where email changed from `gmail.com` to `acme.io` while name + phone stayed identical.
- **Super-Block Skew (The "John Smith" & `"unknown@gmail.com"` Explosion):** A single block like `last_name=smith` or `phone=0000000000` can accumulate 500,000 postings, turning a 5ms lookup into a 30-second OOM storm!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Deterministic Exact Blocking Only** | Fast, predictable. | Low recall on typos, nicknames, or cross-lingual names. | Strict regulatory IDs (SSN/EIN). |
| **B. Pure Dense Vector ANN (HNSW)** | Captures semantic aliases (`"IBM"` ≈ `"Intl Business Machines"`). | High compute cost per record; poor precision on structured identifiers (zip codes, phone digits). | Unstructured text / product titles only. |
| **C. Hybrid Multi-Index Blocking (Composite + Phonetic + MinHash LSH + SimHash + ANN) + Two-Stage ML Scorer** | Sub-linear latency (`~50` candidates/record); high recall across typos + semantics; skew-resistant. | Multiple lightweight index families to maintain per write. | **Chosen Approach** (Enterprise MDM/CDP). |

#### Concrete Mechanics
1. **Four Complementary Candidate Generators (Union of Small Blocks):**
   - **Deterministic Composite Blocks:** Concatenated normalized fields (e.g., `E164_phone_last7 + country`, `norm_email_prefix + domain_root`) catch exact field overlaps.
   - **Phonetic Blocks:** `DoubleMetaphone(last_name) + zip3` catches spelling/transliteration variants (`"Schmitt"` / `"Schmidt"`).
   - **MinHash LSH & SimHash:** Tokenize noisy strings (company name + street address) into 3-gram shingles. **MinHash LSH** (`100` hashes split into `b=20` bands of `r=5` rows) surfaces pairs with Jaccard similarity $\ge 0.7$ in $O(1)$ band lookups. For long near-duplicate text/JSON descriptions (Amazon product listings / document chunks), **64-bit SimHash** indexed into 4×16-bit pigeonhole prefix tables retrieves all historical records within Hamming distance $\le 3$.
   - **Semantic ANN (Optional Lane):** For cross-lingual or abbreviation-heavy fields (`"Bob"` vs `"Robert"`, `"Corp"` vs `"Incorporated"`), query a PQ-quantized **DiskANN** index for top-10 cosine neighbors (`score > 0.85`).
2. **Super-Block Skew Protection:** Track block cardinality with a lightweight **Count-Min Sketch** per tenant. Any block key exceeding `MAX_BLOCK_SIZE = 500` (e.g., `unknown@none.com`, `123 Main St`) is automatically flagged as a **Stop-Block** (suppressed from posting scans, forcing reliance on tighter composite keys) or capped via **Sorted Neighborhood / Reservoir Windowing** so worst-case fanout is strictly bounded.
3. **Two-Stage Pairwise Scoring:**
   - **Stage 1 (Fast Filter — `< 50 µs`/pair):** Compute **Fellegi-Sunter** probabilistic log-likelihood ratio $\sum w_i$ using pre-computed feature agreement ($m$-probability) vs. random coincidence ($u$-probability, e.g., matching rare last name `"Zychowski"` yields `+6.2` while `"Smith"` yields `+1.1`). Drop pairs below `-2.0`.
   - **Stage 2 (Precision Scorer — `< 1 ms`/batch):** Pass surviving top-10 pairs into a compact **LightGBM** model (Jaro-Winkler, token Jaccard, embedding cosine, field-nullity flags) outputting a calibrated match probability $P \in [0, 1]$: `>= 0.92` Auto-Merge, `0.70–0.92` Steward Review, `< 0.70` Non-Match.

```text
Incoming Normalized Record (1 of 100K/sec)
       |
       +--> [Composite + Phonetic] --+
       +--> [MinHash LSH / SimHash] -+--> Union & Stop-Block Filter
       +--> [DiskANN Vector ANN] ----+         (~50 Candidates)
                                                      |
                                                      v
                                    [Stage 1: Fellegi-Sunter LLR Filter]
                                                      | (~5-10 Pairs)
                                                      v
                                    [Stage 2: LightGBM Calibrated Scorer]
                                      |               |              |
                                   >=0.92         0.70-0.92        <0.70
                                      v               v              v
                                 [Auto-Merge]  [Steward Queue]  [No Match]
```

---

### Deep Dive 3: Graph Clustering, Anti-Snowballing & Reversible Golden-Record Survivorship

#### The Bottleneck & Failure Scenario
Pairwise scoring only tells you whether `(A, B)` match—it does not maintain global entity identity. Two classic failure modes haunt enterprise MDM systems (Salesforce/Amazon):
1. **Transitive Cluster Snowballing:** Record `A` (`Alice, alice@acme.com`) matches Record `B` (`Alice, Shared Front-Desk Phone 555-0100`). Later, Record `C` (`Bob, 555-0100`) matches `B` on the shared phone. Naive **Disjoint-Set Union-Find** blindly computes transitive closure and merges `A`, `B`, and `C`—and within weeks, a shared corporate switchboard collapses 15,000 employees into one catastrophic "black hole" Golden Record!
2. **Irreversible Destructive Merges:** If you overwrite attributes directly into a single mutable Golden Record row and discard the merged source rows, discovering a bad merge 30 days later leaves you completely unable to undo it.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Naive Union-Find (Pure Transitive Closure)** | $O(\alpha(N))$ ultra-fast incremental merges. | Vulnerable to single noisy bridge edges causing mega-cluster snowballing. | Exact deterministic ID linking only. |
| **B. Offline Batch Graph Clustering Only** | Global view prevents bridges cleanly. | Hours of staleness; cannot serve `< 500ms` real-time CRM/checkout resolution. | Pure nightly warehouse analytics. |
| **C. Bounded Incremental Correlation Clustering + Immutable Edge Graph + Deterministic Survivorship** | Prevents mega-cluster collapse in real time; 100% lossless reversible un-merge; full attribute provenance. | Must persist explicit `cluster_edges` and recompute cluster projection on split. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Anti-Snowballing (Bounded Correlation Clustering & Bridge Guard):**
   - Represent every cluster as an explicit weighted subgraph in `cluster_edges` (typical cluster size is `1–10` records, so loading the subgraph takes `< 2ms`).
   - Before merging two clusters $C_1$ and $C_2$ via a new edge $(u, v)$:
     - **Negative Constraint Check:** If *any* pair $(x \in C_1, y \in C_2)$ has a `DO_NOT_MERGE` edge (from a prior un-merge or explicit conflicting key like two distinct SSNs), **block the merge** immediately.
     - **Cohesion & Bridge Guard:** If $|C_1| + |C_2| > 3$, compute the **average cross-cluster score** (or verify edge density $\ge \tau$, e.g., `0.5`) and enforce a hard tenant cap (`MAX_CLUSTER_SIZE = 50`). A single weak bridge edge (`score = 0.93` on a shared phone) connecting two otherwise dissimilar clusters (`cross_score = 0.15`) fails the correlation-clustering objective $\sum (w_{ij} - \theta) > 0$ and is **quarantined to Steward Review** instead of snowballing.
2. **Deterministic Field-Level Survivorship:**
   - Golden Record attributes are computed via a pure function `materialize(members[], rule_spec)` using configurable field strategies: **Source Authority Priority** (`billing > salesforce > marketo`), **Most Recent Verified Timestamp**, **Most Complete (longest non-null)**, or **Cluster Majority Consensus**.
   - Every surviving field stores its `provenance_record_id` so UIs and auditors know *why* `email = jon.smith@acme.io` won.
3. **100% Lossless Reversible Un-Merge:**
   - When a steward un-merges record `R3` from cluster `C1` (`{R1, R2, R3}`):
     1. Acquire CAS lock on `C1` (`cluster_version = 14`).
     2. Soft-deactivate positive edges touching `R3` and insert `DO_NOT_MERGE` edges `(R3, R1)` and `(R3, R2)` so future streams/backfills never re-merge them.
     3. Run connected components on remaining active edges (`{R1, R2}` stays `C1` v15; `R3` spawns `C2` v1).
     4. Re-run `materialize()` from the immutable Iceberg/DB source records for both `C1` and `C2`, append to `merge_audit_log`, and emit `GOLDEN_SPLIT` on `golden.cdc`.

```text
BEFORE UN-MERGE: Cluster C1 (v14)     AFTER UN-MERGE (Zero Data Loss):
  [R1] ===0.96=== [R2]                  Cluster C1 (v15)     Cluster C2 (v1)
                    |                   [R1] ==0.96== [R2]       [R3]
                  0.93 (Shared Phone)          ^                  ^
                    |                          +-- DO_NOT_MERGE --+
                  [R3] (Son)            Re-materialize C1 & C2 from immutable
                                        source_records -> Emit GOLDEN_SPLIT
```

---

### Deep Dive 4: Streaming Real-Time vs. Batch Backfill Consistency & Rule Evolution

#### The Bottleneck & Failure Scenario
Enterprise data platforms never run purely streaming or purely batch. A customer onboards 500M historical records from Snowflake via a Databricks/Spark backfill job *at the exact same moment* 50K real-time Kafka events/sec update active customer profiles. Or an admin deploys Matching Rule `v5` to tighten fuzzy thresholds. Without strict coordination:
- A slow Spark backfill worker reads `Cluster C1 (v10)`, spends 4 seconds scoring, and blindly overwrites `C1 (v12)`—silently erasing two real-time address updates!
- Dual codebases (Flink streaming rules vs. Spark SQL batch rules) drift subtly in string normalization, producing inconsistent cluster assignments depending on which path saw the record first.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Classic Lambda (Separate Batch & Speed Codebases)** | Easy initial prototype. | Chronic logic drift between streaming & batch; batch overwrites clobber live state. | Legacy analytics pipelines. |
| **B. Freeze Real-Time Stream During Backfill** | Zero concurrency conflicts. | Breaks 99.99% real-time SLA for hours during large backfills. | Unacceptable in production SaaS. |
| **C. Unified Resolution Kernel + CAS Cluster Epochs + Shadow Rule Diffing** | Identical normalization/scoring logic across Flink & Spark; zero lost updates; safe rule rollouts. | Requires versioned CAS commits and throttled backfill pacing. | **Chosen Approach** (Kappa-style unified engine). |

#### Concrete Mechanics
1. **Single Shared Resolution Kernel:** Package normalization, blocking key generation, Fellegi-Sunter/LightGBM scoring, and survivorship logic into a single deterministic **JVM/WASM library** invoked identically by both Flink streaming workers and Spark batch executors.
2. **Optimistic Cluster Epochs & Watermark-Safe Merging:**
   - Every batch job pins an immutable Iceberg snapshot (`@snap_90421`) and routes its proposed merges through the same **Cluster Coordinator** (paced by a per-tenant `max_write_qps` bulkhead so batch never starves live streaming).
   - Writes use optimistic CAS (`UPDATE entity_clusters SET cluster_version = $v + 1 WHERE cluster_id = $id AND cluster_version = $v`). On CAS conflict (a real-time event mutated the cluster mid-flight), the backfill worker reloads the latest cluster state and re-runs deterministic survivorship—preserving newer real-time attributes via `source_ts` comparison without ever clobbering them.
3. **Shadow-Mode Rule Evolution (`v4 -> v5`):**
   - Never flip an enterprise matching rule straight to production. A new rule starts in `SHADOW` mode: a Spark job evaluates `v5` over the Iceberg snapshot into a **shadow cluster table**, generating an automated **Impact Diff Report** (e.g., `+14,200 new merges, 310 splits, 0 clusters > 20 members`, plus 50 sampled diff pairs for steward spot-check).
   - Upon approval, the Control Plane activates `v5` for live traffic and runs a throttled **Delta Re-Indexing Job** only over entities whose blocking keys or scores changed between `v4` and `v5`.

```text
[Flink Real-Time Stream]                 [Spark Batch Backfill (Paced)]
          |                                            |
          +--------> [Shared Deterministic Kernel] <---+
                                   |
                                   v
                   [Cluster Coordinator (CAS v -> v+1)]
                      |                            |
            CAS OK ---+                            +--- CAS Conflict
                      v                                      |
         Commit Edge + Re-Materialize              Reload Latest Cluster +
         (Survivorship preserves newest            Re-run Survivorship & Retry
          source_ts; zero clobbering!)
```

---

### Deep Dive 5: Multi-Tenant Isolation, Schema-Agnostic Rules & Noisy-Neighbor Protection

#### The Bottleneck & Failure Scenario
Unlike a single-company consumer app, a Salesforce/Databricks/Rubrik dedup service hosts **50,000 tenants** with radically different payloads (CRM contacts, IoT telemetry, backup block metadata, retail SKUs) and vastly uneven traffic (49,900 SMBs at `< 10 EPS` alongside 100 enterprise whales at `50K–200K EPS` each). Without rigorous multi-tenant isolation:
- A whale tenant launching a 200M-row CSV import saturates shared Kafka partitions, fills shared RocksDB write buffers, and degrades p99 latency for every other tenant.
- A misconfigured tenant rule (blocking on a low-cardinality field like `country = "US"`) triggers massive posting list fanout across shared blocking shards.
- Shared Bloom/blocking keys without cryptographic tenant namespacing risk cross-tenant hash interference or timing side-channels.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dedicated Cluster per Tenant** | Perfect isolation. | Operationally impossible and wildly wasteful for 50,000 SMB tenants. | Top 0.1% regulated enterprise whales only. |
| **B. Flat Shared Pool (No Quotas)** | High average utilization. | Severe noisy-neighbor outages; single bad rule breaks global SLOs. | Never in multi-tenant SaaS. |
| **C. Tiered Cell Isolation (Pooled Shards + Salted Whale Cells) + Compiled DSL + Per-Tenant Resource Budgets** | Cost-efficient for 50K SMBs; blast-radius containment for whales; zero custom code per schema. | Requires control-plane placement router and per-tenant quota accounting. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Declarative Schema-Agnostic DSL Compilation:** Tenants never upload arbitrary code. They declare JSONPath field extractors, standardizers (`LOWER`, `E164_PHONE`, `TRIM_CORP_SUFFIX`), blocking specs, and survivorship policies. At registration time, the **Rule Compiler** validates cardinality against a sample of the tenant's data (rejecting blocking keys with selectivity `< 100` distinct values), compiles the DAG into an in-memory bytecode/WASM evaluator, and caches it on workers.
2. **Cryptographic Tenant-Scoped Partitioning:** Every Exact Dedup key, L1 filter bit-probe, and Blocking Index key is prefixed/hashed with `HMAC(tenant_salt, key)` so tenants are mathematically invisible to one another and cannot trigger cross-tenant collisions.
3. **Tiered Cell Routing & Whale Salting:**
   - **SMB Pool:** Sharded across shared cells by `hash(tenant_id, key)` with strict per-tenant token-bucket ingress limits, per-tenant RocksDB memtable/cache budgets, and bounded per-record candidate budgets (`max_candidates = 200`).
   - **Enterprise Whale Tier (`> 50K EPS` or `> 500M records`):** Automatically placed on dedicated isolated cells/Kafka topics, with salted blocking/Kafka routing (`tenant_id#salt_0..N`) so a single mega-tenant's traffic spreads evenly across dozens of shards without touching SMB latency.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Exact Dedup Shard Crash (L1 RAM Lost)** | Duplicates slip through (false negatives) during cold restart. | Hot standby replicas tail the shard's Kafka changelog to maintain warm L1/L2 state (`< 5s` failover). If cold recovery is required, rebuild L1 from L2 RocksDB SSTables before accepting traffic. |
| **Blocking Index Lag Behind Entity DB** | Two simultaneous duplicates arriving 200ms apart miss each other in blocking and form two separate clusters. | **Periodic Asynchronous Sweep (Self-Healing):** A lightweight background Sweeper re-checks recently created singleton clusters (T + 5 min) against the updated Blocking Index to merge any race-window stragglers cleanly. |
| **Bad Rule / ML Drift Causes Mass False Merges** | Thousands of unrelated customers merge into wrong Golden Records. | **Auto-Merge Anomaly Circuit Breaker** halts auto-merges for a tenant if hourly merge rate or p99 cluster size exceeds `3σ` baseline; rollback uses `merge_audit_log` + `rule_version` to bulk-execute lossless **Un-Merge** replays. |
| **DiskANN / ML Scorer Overload or Timeout** | Fuzzy pipeline stalls; Kafka consumer lag explodes. | **Graceful Degradation:** Circuit breaker trips on semantic ANN / LightGBM scorer; pipeline temporarily falls back to fast deterministic + Fellegi-Sunter rules and queues semantic-only candidates for deferred enrichment. |
| **Hot Cluster Contention (1000 updates/s to 1 Entity)** | CAS retry storm on a single `entity_clusters` row (e.g., a bot account or generic `info@company.com`). | **Micro-Batch Coalescing:** Partition Fuzzy Cluster Coordinator by `cluster_id` and coalesce rapid updates for the same cluster over a 50ms window into a single CAS commit; quarantine anomalous high-velocity sink entities. |

### Resiliency & Safety Patterns
- **Strict Bulkheads:** Separate Kafka topics, thread pools, and DB connection pools for `Lane 0: Exact Dedup Gate`, `Lane 1: Real-Time Fuzzy`, `Lane 2: Batch Backfill`, and `Lane 3: Shadow Rule Dry Runs`. A 500M-row backfill can never breach `< 10ms` Exact Gate or `< 15ms` Read API SLOs.
- **Dead-Letter Queues (DLQs) with Schema Quarantine:** Malformed records violating a tenant's schema or missing mandatory exact keys route to a per-tenant DLQ topic with exact error diagnostics instead of poison-pilling a partition.
- **Idempotent Downstream CDC:** Every `golden.cdc` message carries `(tenant_id, golden_id, cluster_version)` so downstream warehouses and search indexes apply updates monotonically and ignore stale out-of-order deliveries.

### Observability, Quality Monitoring & Security
- **Golden SLIs & Alerts:**
  - *Exact Plane:* L1 false-positive rate (alert if `> 2%` -> resize slice), L2 NVMe p99 latency (`< 5ms`), confirmed exact duplicate ratio per tenant, L3 cold-spill QPS.
  - *Fuzzy Plane:* Candidate set size p50/p99 (detects super-block skew), stop-block trigger count, CAS conflict retry rate, **cluster size distribution** (P0 alert if any cluster crosses size `50`), and Steward Review queue depth.
  - *Quality Drift (Offline + Online):* Stratified random sample (`0.1%`) of auto-merges and non-matches continuously audited by human stewards/LLM-as-a-judge to track live Precision/Recall drift per tenant.
- **Security, PII & Compliance:** All PII fields (`email`, `phone`, `ssn`) are encrypted at rest with per-tenant KMS keys (envelope encryption). Blocking keys over PII use **deterministic keyed HMAC-SHA256 blind indexes** (using a tenant-specific pepper) so the Blocking Index never stores plaintext PII in keys.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle Active-Active Multi-Region Deduplication when the exact same event hits US-East and EU-West within 20ms?**
> Cross-region synchronous locking on every one of 3M EPS would add `80–150ms` WAN RTT and violate our `< 10ms` Exact Gate SLO. Instead, use **Tenant Home-Region Routing** whenever possible (pin each tenant's write ingestion to one home region with async cross-region replication). For truly global multi-region tenants, perform fast **Local Regional Exact Dedup** (`< 10ms`) to absorb 95%+ of local retries, then replicate `records.unique` cross-region into a **Global Convergence Consumer** (partitioned by `dedup_key`) that reconciles the rare 20ms cross-region race asynchronously (`< 1s`) using deterministic winner election (`min(region_id, ingest_ts)`).

**Q2: How do you execute a GDPR "Right to Be Forgotten" deletion if User X's record was merged into a Golden Record alongside 3 other source records?**
> Because raw source records are immutable and decoupled from the Golden Record, GDPR deletion is surgical: we **crypto-shred** (destroy the record-level encryption key or physically purge) User X's `source_record` in Iceberg and DB, remove all `cluster_edges` incident to `record_x_id`, delete its postings from the Blocking and DiskANN indexes, and invoke `materialize()` on the remaining 3 source records. If no records remain, we tombstone the Golden Record and emit a `GOLDEN_DELETED` CDC event downstream.

**Q3: Why choose a Cuckoo Filter or Ribbon Filter over a classic Bloom Filter in L1, and when does each win?**
> A **classic Bloom Filter** is unbeatable for write-once, time-sliced append-only windows because it has minimal CPU/cache overhead and predictable 10 bits/key at ~0.8% FPR. A **Cuckoo Filter** wins when you need **in-place deletions** (e.g., removing keys on GDPR delete or LRU eviction) and achieves slightly better space efficiency at ultra-low FPR (`< 0.1%`), at the cost of occasional insertion kick-out failures near 95% load. **Ribbon Filters** (used inside RocksDB SSTables) save ~30% RAM over Bloom filters for **static immutable snapshots** (like sealed hourly SSTables or L3 Iceberg footers), though they cannot be mutated after construction.

**Q4: What if a tenant's matching rule or ML model silently degrades and merges 100,000 unrelated accounts over a weekend?**
> Two defenses contain the blast radius. First, our **Auto-Merge Anomaly Circuit Breaker** monitors rolling merge velocity and cluster-size histograms per tenant, automatically tripping to `REVIEW_ONLY` mode if auto-merges spike `> 3σ` above forecast. Second, because every edge in `cluster_edges` stamps `rule_version` and `created_at` alongside immutable `source_records`, recovery is a **deterministic time-travel rollback**: deactivate all `AUTO_MATCH` edges written by `rule_version = X` after timestamp `T`, recompute connected components + `materialize()` for affected clusters, and emit `GOLDEN_SPLIT` CDC events.

**Q5: How does this design adapt to massive unstructured payload / backup block deduplication (Rubrik / Databricks style) vs. structured CRM entities (Salesforce style)?**
> Unstructured backup/file deduplication replaces fixed-record hashing with **Content-Defined Chunking (CDC, e.g., FastCDC / Rabin fingerprinting)** so inserting 1 byte at the start of a 10 GB VM image does not shift every downstream chunk boundary. Each variable-sized chunk (4–64 KB) is hashed (`SHA-256 / BLAKE3`) and routed directly through our **Exact Dedup Tier (L1 Ribbon/Cuckoo -> L2 RocksDB -> L3 Cold Index)** to store only unique chunks, bypassing the Fuzzy Entity Resolution plane entirely (`dedup_mode = EXACT_ONLY`).

**Q6: How do you live-migrate a fast-growing tenant from a shared multi-tenant shard to a dedicated whale shard with zero missed duplicates?**
> Use **Dual-Check Cutover** (never stop the world): (1) Provision the dedicated target shard and backfill the tenant's active 24h L2 exact keys + Blocking Index snapshot asynchronously via changelog replay; (2) Enter **Dual-Read / Single-Write** transition where incoming events write to the new shard while checking *both* old and new shards for exact/blocking matches for one full hot window (or until cutover watermark completes); (3) Flip the Control Plane routing table atomically and reclaim old shard state after TTL expiry.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Two-Plane Architecture** | Separate **Fast Exact Gate** (`< 10ms`, 3M EPS) from **Async Fuzzy Resolution Plane** (`< 500ms`, 300K EPS) + **Read Cache** (`< 15ms`). |
| **3-Tier Exact Dedup** | **L1 Time-Sliced Bloom/Cuckoo (108 GB RAM)** -> **L2 RocksDB/Aerospike NVMe (3.5 TB)** -> **L3 S3 Iceberg Bloom Footers**; **0% FP drops**. |
| **Breaking $O(N^2)$ Fuzzy Wall** | Hybrid **Composite + Double Metaphone + MinHash LSH / SimHash + DiskANN** + Count-Min Stop-Block skew protection -> **50 candidates/rec**. |
| **Two-Stage Pairwise Scoring** | Fast **Fellegi-Sunter LLR** filter -> calibrated **LightGBM** scorer (`>=0.92` auto-merge, `0.70–0.92` steward review, `<0.70` non-match). |
| **Clustering & Reversibility** | **Bounded Correlation Clustering** (bridge guard prevents snowballing) + **Immutable Source Records** + `cluster_edges` + `DO_NOT_MERGE` -> **100% lossless Un-Merge**. |
| **Survivorship & Provenance** | Deterministic `materialize(members[], rules)` (authority, recency, completeness) storing per-field `provenance_record_id`. |
| **Stream vs. Batch Parity** | Shared deterministic **WASM/JVM Resolution Kernel** across Flink & Spark + **CAS `cluster_version` epochs** + **Shadow-Mode rule diffs**. |
| **Multi-Tenancy & Privacy** | Compiled declarative DSL + **HMAC-SHA256 blind-indexed PII** + Pooled SMB cells vs. Salted Whale cells + Auto-Merge `3σ` kill switch. |
