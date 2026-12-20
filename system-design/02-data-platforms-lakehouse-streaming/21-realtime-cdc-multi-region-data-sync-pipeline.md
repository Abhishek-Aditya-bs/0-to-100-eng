# Design a Real-Time Change Data Capture (CDC) & Multi-Region Data Sync Pipeline

> **Target Context:** Data Streaming & Replication (Databricks, Goldman Sachs, Amazon, Uber)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Change Data Capture (CDC) & Multi-Region Data Sync Pipeline continuously captures every committed row-level mutation (`INSERT`, `UPDATE`, `DELETE`) and schema change (`DDL`) from heterogeneous OLTP databases (PostgreSQL, MySQL, Oracle) and streams them in sub-second real time to two distinct classes of destinations: **downstream analytical/serving sinks** (Databricks Delta/Iceberg lakehouses, Elasticsearch, Redis caches, fraud engines) and **geo-distributed active-active OLTP peers** across continents. Rather than coupling application services to brittle dual-writes or running nightly batch ETL dumps that go stale for 24 hours, the database transaction log itself becomes the single, authoritative event stream.

Three core architectural tensions make this system notoriously hard at production scale:

1. **Zero OLTP Blast Radius vs. Sub-Second Freshness & Zero Data Loss:** Capturing mutations and bootstrapping multi-terabyte tables must never lock OLTP tables, saturate primary IOPS, or bloat database disks with unconsumed Write-Ahead Logs (WAL)—yet the pipeline must guarantee exact commit ordering, sub-second intra-region lag, and zero dropped rows.
2. **Multi-Region Active-Active Latency vs. Infinite Loops & Write Conflicts:** Accepting local writes in `us-east`, `eu-west`, and `ap-south` delivers sub-20ms user latency and regional fault isolation. However, asynchronous cross-region replication introduces circular echo loops (Region A replicates to B, which replicates right back to A), causal reordering, and concurrent conflicting writes to the same primary key.
3. **Source Schema Velocity vs. Heterogeneous Sink Stability:** Product engineers run `ALTER TABLE` migrations daily on OLTP shards. Propagating DDL seamlessly across binary Kafka streams, columnar Iceberg/Delta lakehouses, search indexes, and remote SQL engines—without stalling pipelines, corrupting types, or losing historical rows—requires synchronized schema versioning at the exact log position.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Heterogeneous Log-Based CDC Capture:** Capture committed row-level mutations (`before`/`after` images, transaction ID, commit LSN/GTID) from PostgreSQL and MySQL clusters without modifying application write paths.
2. **Lock-Free Initial Snapshot & Live Log Stitching:** Bootstrap existing multi-terabyte tables into new sinks or regions with zero table locks and seamlessly stitch historical rows with live in-flight mutations without duplicates or gaps.
3. **Schema Registry & Automated DDL Evolution:** Track schema versions at exact log boundaries, validate compatibility rules, and automatically evolve heterogeneous downstream sinks (Lakehouse, Search, Remote SQL).
4. **Multi-Region Active-Active Replication:** Bi-directionally sync designated tables across regions with deterministic infinite-loop suppression, causal per-key ordering, and configurable conflict resolution (HLC/LWW, CRDTs, or home-region affinity).
5. **Exactly-Once Sink Delivery & Transformations:** Guarantee exactly-once materialization into transactional sinks and analytical lakehouses, with inline field-level PII masking/tokenization and regional data residency routing.
6. **Continuous End-to-End Verification & Self-Healing:** Continuously verify row-level data parity between source and sinks/peers using checksums and automatically repair detected drift.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Replication Latency** | Intra-region (OLTP -> Kafka -> Sink): `< 500ms` p99; Lakehouse queryable freshness: `< 60s`; Cross-region Active-Active sync: `< 1.5s` p99 (WAN RTT + batching). |
| **Throughput** | **250K row changes/sec** sustained fleet-wide; **1M+ row changes/sec** peak burst (bulk updates, flash sales, snapshot backfill). |
| **Ordering & Consistency** | **Strict per-primary-key and transaction commit order** intra-region; **causal / strongly convergent eventual consistency** across active-active regions. |
| **Availability** | **99.99%** Data Plane uptime; Control Plane outages must never interrupt already-running capture/apply connectors. |
| **Durability & Recovery** | **RPO = 0** intra-region via persistent WAL/LSN checkpoints; **RPO < 5s** cross-region under sudden region loss; **RTO < 2 min** automated connector failover. |
| **Security & Compliance** | TLS 1.3 + mTLS across WAN links; column-level PII tokenization/redaction in-flight; GDPR/regional geofencing rules preventing restricted EU rows from exiting EU clusters. |

### Out of Scope
- Synchronous cross-region strong consensus databases (e.g., Google Spanner / CockroachDB Paxos/Raft write coordination—we are building asynchronous log-based replication).
- Complex multi-table stateful stream SQL joins or ML feature engineering (handled downstream by Flink/Spark consuming from our CDC Kafka topics).
- Full database migration cutover orchestration for stored procedures and application query rewriting.

---

## 3. Back-of-the-Envelope Estimations

Assume a global enterprise data platform (Uber / Amazon / Goldman Sachs scale): **200 OLTP database clusters** (1,000 shards total), **50 TB** aggregate logical dataset (largest single table: **10 TB / 5B rows**), operating across **3 active regions** (`us-east`, `eu-west`, `ap-south`).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Sustained CDC Events (Avg)** | 1,000 shards × 250 mutations/sec | **250K EPS** |
| **Peak CDC Events (Burst)** | 4x burst during batch jobs / peak hours | **1M EPS** |
| **Raw WAL / Binlog Stream** | 250K avg (1M peak) × ~1 KB/event (envelope + before/after) | **250 MB/s avg, 1 GB/s peak** |
| **Daily Raw Change Volume** | 250 MB/s × 86,400 sec | **~21.6 TB / day** |
| **Compressed Wire Throughput** | Binary Avro + Zstd (~4:1 ratio on structured row diffs) | **62.5 MB/s avg, 250 MB/s peak** |
| **Cross-Region WAN Bandwidth** | 40% tables active-active synced × 250 MB/s peak × 2 peer links | **~200 MB/s (~1.6 Gbps) egress/region** |
| **Kafka Buffer (72-hr Replay)** | 62.5 MB/s × 86,400s × 3 days × RF=3 | **~48.6 TB disk / region** |
| **10 TB Initial Snapshot Time** | 10 TB throttled at 200 MB/s safe OLTP read ceiling | **~14 hours (~50,000 sec)** |
| **WAL Pinning Risk (14h Lock)** | 1 shard at 30 MB/s WAL × 50,000 sec | **~1.5 TB unvacuumed WAL!** |

### Architectural Implications
- **Lock-Free Chunked Snapshots Are Existential:** Scanning a 10 TB table safely takes **~14 hours**. Holding a single `REPEATABLE READ` snapshot or blocking `VACUUM` for 14 hours accumulates **~1.5 TB of WAL and dead tuples**, crashing the OLTP primary. We must bootstrap in small, resumable primary-key chunks stitched with live WAL watermarks.
- **Binary Framing + Compression + WAN Batching Are Mandatory:** Sending verbose JSON over intercontinental links would consume `8+ Gbps` at peak and drown network buffers. Serializing to **Avro/Protobuf** (referencing Schema Registry IDs instead of repeating column names) plus **Zstd batch compression** cuts WAN traffic by ~75% to `~1.6 Gbps` per region.
- **Control Plane vs. Data Plane Separation + WAL Guardrails:** With 1,000 shards generating **21.6 TB/day**, a single slow sink or stalled connector cannot be allowed to pin source WAL slots indefinitely. Each region runs an autonomous Data Plane backed by a 72-hour Kafka shock absorber, plus automated WAL-lag circuit breakers.

---

## 4. Core Entities & Data Model

A resilient CDC platform enforces a strict boundary between the **Control Plane** (pipeline definitions, schema governance, checkpoint state, conflict audit) and the **Data Plane** (high-throughput immutable event logs, source watermarks, and sink state).

### Storage Engine Selection
| Subsystem / Workload | Engine | Why |
| :--- | :--- | :--- |
| **Control Plane Metadata** | **PostgreSQL (Multi-AZ)** + **etcd/ZooKeeper** | ACID pipeline configs, RBAC, reconciliation run history; etcd/Raft for connector leader election & fencing epochs. |
| **Durable Event Transport** | **Apache Kafka** (regional clusters, RF=3) | Partitioned sequential log guaranteeing per-PK order, 72-hour sink outage buffering, zero-copy multi-sink fan-out. |
| **Schema Registry** | **Confluent/Apicurio Schema Registry** (backed by compacted Kafka `_schemas` topic) | Low-latency immutable `(subject, version) -> Avro/Protobuf schema` store with compatibility enforcement. |
| **Analytical Lakehouse Sink** | **Apache Iceberg / Databricks Delta** on S3/GCS | Columnar Parquet storage, ACID snapshot transactions, Merge-on-Read delete vectors, schema evolution by field ID. |
| **Active-Active OLTP Peers** | **PostgreSQL / MySQL** (per region) | Local sub-20ms OLTP reads/writes; stores hidden `_cdc_hlc` & origin metadata for conflict resolution and loop suppression. |

### Concrete Schema Outline

#### 1. Control Plane Metadata (PostgreSQL)
```sql
-- Registered CDC replication pipelines & routing policies
CREATE TABLE cdc_pipelines (
  pipeline_id       UUID        PRIMARY KEY,
  tenant_id         UUID        NOT NULL,
  source_cluster_id VARCHAR(64) NOT NULL,
  source_region     VARCHAR(32) NOT NULL,
  sink_type         VARCHAR(32) NOT NULL, -- LAKEHOUSE|OLTP_SYNC|SEARCH|KAFKA
  conflict_policy   VARCHAR(32) NOT NULL, -- HLC_LWW|CRDT|HOME_REGION_ONLY
  pii_rules_json    JSONB       NOT NULL, -- Column masking / EU residency rules
  status            VARCHAR(20) NOT NULL, -- ACTIVE|SNAPSHOTTING|PAUSED|FAILED
  fencing_epoch     BIGINT      NOT NULL DEFAULT 1, -- Prevents zombie workers
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Durable connector offsets & incremental snapshot progress
CREATE TABLE connector_checkpoints (
  pipeline_id       UUID        NOT NULL,
  shard_id          VARCHAR(64) NOT NULL,
  table_fqn         VARCHAR(128) NOT NULL,
  confirmed_lsn     VARCHAR(128) NOT NULL, -- Postgres LSN or MySQL GTID set
  snapshot_state    VARCHAR(20) NOT NULL,  -- NOT_STARTED|IN_PROGRESS|COMPLETED
  snapshot_last_pk  BYTEA,                 -- Resumable chunk high-water mark
  fencing_epoch     BIGINT      NOT NULL,
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (pipeline_id, shard_id, table_fqn)
);

-- Audit log of losing writes in Active-Active conflict resolution
CREATE TABLE conflict_audit_log (
  conflict_id       UUID        PRIMARY KEY,
  table_fqn         VARCHAR(128) NOT NULL,
  primary_key_json  JSONB       NOT NULL,
  winning_region    VARCHAR(32) NOT NULL,
  winning_hlc       VARCHAR(64) NOT NULL,
  losing_region     VARCHAR(32) NOT NULL,
  losing_hlc        VARCHAR(64) NOT NULL,
  losing_payload    JSONB       NOT NULL,
  detected_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
) PARTITION BY RANGE (detected_at);
```

#### 2. Source-Side Signal & Heartbeat Tables (Inside Each OLTP Shard)
```sql
-- Watermark signal table for lock-free incremental snapshots & heartbeats
CREATE TABLE _cdc_watermark_signals (
  signal_id    UUID        PRIMARY KEY,
  signal_type  VARCHAR(32) NOT NULL, -- SNAPSHOT_OPEN|SNAPSHOT_CLOSE|HEARTBEAT
  payload      JSONB       NOT NULL, -- {"table":"orders","chunk_id":42}
  created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

#### 3. Active-Active Row Metadata Convention (Replicated OLTP Tables)
```sql
-- Hidden metadata columns attached to active-active replicated tables
-- (enables atomic conditional LWW upserts & checksum watermark cutoffs)
ALTER TABLE orders ADD COLUMN _cdc_hlc_ms      BIGINT   NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN _cdc_hlc_logical INT      NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN _cdc_origin_reg  CHAR(8)  NOT NULL DEFAULT 'us-east';
ALTER TABLE orders ADD COLUMN _cdc_is_deleted  BOOLEAN  NOT NULL DEFAULT FALSE;
```

---

## 5. API & System Interface Contract

Control Plane APIs require mTLS + RBAC JWT (`Authorization: Bearer <token>`) and an `Idempotency-Key` header on all mutations.

### 1. Provision a CDC / Multi-Region Sync Pipeline
```http
POST /v1/pipelines
Idempotency-Key: pipe_orders_global_v1
```
**Request:**
```json
{
  "source": {
    "engine": "POSTGRESQL",
    "cluster_id": "pg-orders-us-east-01",
    "slot_name": "cdc_orders_slot",
    "tables": ["public.orders", "public.order_items"],
    "snapshot_mode": "INCREMENTAL_LOCK_FREE",
    "max_snapshot_mbps": 150
  },
  "sinks": [
    {
      "type": "ICEBERG_LAKEHOUSE",
      "catalog_uri": "s3://corp-lakehouse/iceberg",
      "commit_interval_sec": 30
    },
    {
      "type": "OLTP_ACTIVE_ACTIVE",
      "target_region": "eu-west",
      "conflict_policy": "HLC_LWW",
      "geofence_filter": "country_code != 'DE_RESTRICTED'"
    }
  ],
  "pii_transforms": [
    {"column": "customer_email", "action": "TOKENIZE_SHA256_SALTED"}
  ]
}
```
**Response (`201 Created`):**
```json
{
  "pipeline_id": "pipe_9a2f44c1",
  "status": "SNAPSHOTTING",
  "fencing_epoch": 1,
  "kafka_topics": ["cdc.us-east.public.orders", "cdc.us-east.public.order_items"]
}
```

### 2. Trigger Ad-Hoc Lock-Free Snapshot / Backfill
```http
POST /v1/pipelines/{pipeline_id}/snapshots:trigger
Idempotency-Key: snap_orders_20261220
```
**Request:**
```json
{
  "tables": ["public.orders"],
  "pk_range": {"start": "1000000", "end": "5000000"},
  "chunk_size_rows": 10000,
  "max_oltp_cpu_pct": 65
}
```

### 3. Canonical CDC Event Wire Contract (Avro Payload over Kafka)
Kafka record key is `(table_fqn, primary_key)` to guarantee strict per-row ordering inside a partition. Schema ID is encoded in the 5-byte Confluent wire header (`0x00 + 4-byte schema_id`).
```json
{
  "event_id": "evt_01JFK9X2A8",
  "op": "UPDATE",
  "schema_version": 14,
  "source": {
    "region": "us-east",
    "cluster": "pg-orders-us-east-01",
    "lsn": "0/1A4F8C20",
    "tx_id": 98412204,
    "tx_seq": 2,
    "commit_ts_ms": 1797769600120
  },
  "hlc": {"physical_ms": 1797769600125, "logical": 0, "region": "us-east"},
  "key": {"order_id": "ord_77812"},
  "before": {"status": "PENDING", "total_cents": 4999},
  "after":  {"status": "PAID",    "total_cents": 4999}
}
```

### 4. Trigger & Inspect Continuous Row-Checksum Verification
```http
POST /v1/reconciliations/{pipeline_id}:verify
```
**Request:**
```json
{
  "table_fqn": "public.orders",
  "source_region": "us-east",
  "target_sink": "eu-west-pg-orders",
  "bucket_size_rows": 10000,
  "auto_repair": true
}
```
**Response (`202 Accepted`):** `{"run_id": "rec_8821", "status": "SCANNING"}`

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture cleanly separates the **Control Plane** (orchestration, schema governance, verification) from **Region-Autonomous Data Planes** linked by a compressed, origin-aware cross-region WAN bridge.

```text
+------------------------------------------------------------------------+
| CONTROL PLANE (Pipeline API, Schema Registry, Reconciler, Watchdog)    |
+------------------+-----------------------------------+-----------------+
                   | Config / Schemas / Fencing        | Checksum Diffs
                   v                                   v
+-----------------------------------+   +--------------------------------+
| REGION A (us-east) DATA PLANE     |   | REGION B (eu-west) DATA PLANE  |
|                                   |   |                                |
| [OLTP Primary] --sync--> [Standby]|   | [OLTP Primary] <--Apply Engine |
|       |                      |    |   |       |            (HLC/CRDT + |
|       | (Signal Write)  (WAL Slot)|   |  (WAL Slot)         Origin Tag)|
|       v                      v    |   |       |                  ^     |
| +-------------------------------+ |   |       v                  |     |
| | CDC Capture Agent (Debezium+) | |   | [CDC Capture]            |     |
| | - Origin Filter (Skip remote) | |   | (Origin Filter)          |     |
| | - Incremental Snapshot Stitch | |   |       |                  |     |
| | - PII Masking & Avro Encode   | |   |       v                  |     |
| +---------------+---------------+ |   | [Local Kafka]            |     |
|                 |                 |   |   |       ^              |     |
|                 v                 |   |   |       | (Geo-Relay)  |     |
| +-------------------------------+ |   |   |  +----+--------------+     |
| | Local Kafka Cluster (RF=3)    | |   |   |  |                         |
| +---+-----------+-----------+---+ |   |   |  |  WAN (mTLS + Zstd)      |
|     |           |           |     |   |   |  |  Region A <---> Region B|
|     v           v           +-----+---+------+                         |
| [Lakehouse]  [Search/Cache]       |   +---+----------------------------+
| (Iceberg /   (ES / Redis)         |       |
|  Delta S3)                        |       +--> (Reverse Sync to Reg A)
+-----------------------------------+
```

### Write & Local Sink Path Walkthrough (OLTP -> Lakehouse & Search)
1. **OLTP Commit:** An application commits an `INSERT`/`UPDATE`/`DELETE` on `us-east` Postgres. Postgres durably appends the change to its Write-Ahead Log (WAL) and streams it synchronously to its Multi-AZ Standby.
2. **Log Capture & Filtering:** The **CDC Capture Agent** consumes the logical replication stream (`pgoutput` on Postgres 16+ standby, or MySQL row-based binlog). It discards aborted transactions and skips any transaction tagged with a remote replication origin (loop prevention).
3. **Schema Lookup & PII Transform:** The agent maps the table's relation metadata to its immutable Schema Registry ID, applies inline PII tokenization/redaction, attaches an **HLC timestamp** and `origin_region = "us-east"`, and serializes the event to compact Avro.
4. **Partitioned Kafka Publish:** The agent publishes the event to `cdc.us-east.public.orders` partitioned by `hash(primary_key)` using idempotent Kafka producers (`acks=all`), advancing `confirmed_flush_lsn` only after broker durability ACK.
5. **Heterogeneous Sink Materialization:**
   - **Search / Cache Sinks** consume continuously and upsert documents keyed by `primary_key` with external version checks (`< 500ms` p99).
   - **Lakehouse Sink (Iceberg / Delta)** micro-batches 30–60s of Kafka events via Flink/Spark, writes Parquet + Merge-on-Read delete files to S3, and atomically commits both table snapshot and Kafka offsets.

### Cross-Region Active-Active Sync Path Walkthrough (Region A -> Region B)
1. **WAN Geo-Relay:** A dedicated **Geo-Relay** (MirrorMaker 2 / custom Zstd-batched gRPC replicator) reads `cdc.us-east.*` topics, enforces geofencing/residency filters (e.g., dropping restricted regional PII), compresses 1–4 MB batches with Zstd, and streams them over dedicated mTLS WAN links to `eu-west` Kafka (`remote.us-east.public.orders`).
2. **Conflict-Aware Apply:** The `eu-west` **Apply Engine** consumes the remote topic in per-PK order, opens a local Postgres transaction tagged with `pg_replication_origin = 'cdc_us_east'`, and executes an atomic conditional upsert comparing incoming `hlc` against stored `_cdc_hlc`.
3. **Loop Termination:** Because the write in `eu-west` carries origin `'cdc_us_east'`, the `eu-west` CDC Capture Agent ignores that WAL transaction, cleanly terminating the replication cycle with zero echo traffic.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on a whiteboard, yet production CDC systems fail catastrophically on five specific engineering boundaries. Let's solve each one rigorously.

---

### Deep Dive 1: Log-Based CDC Capture vs. Triggers & Polling (and Avoiding WAL Exhaustion)

#### The Bottleneck & Failure Scenario
Many teams start by polling `WHERE updated_at > :last_ts` or adding database `AFTER UPDATE` triggers into an audit table. At 250K EPS, polling hammers OLTP indexes, misses hard `DELETE`s and multiple updates within the same millisecond, and skips uncommitted long transactions that appear out-of-order later. Triggers execute synchronously inside the OLTP transaction, doubling write latency, creating massive table bloat, and coupling OLTP uptime to CDC bugs.

Log-based CDC avoids all of these—but introduces a notorious Day-2 killer: **WAL / Binlog Disk Exhaustion**. In PostgreSQL, a Logical Replication Slot instructs the engine never to recycle WAL segments newer than `confirmed_flush_lsn`. If a connector crashes for 4 hours—or worse, if the monitored table is idle while *another* busy table on the same Postgres instance generates 100 MB/s of WAL—the slot pins hundreds of gigabytes of WAL until the primary database disk hits 100% and panics!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Timestamp Query Polling** | Zero DB config changes; simple SQL. | Misses hard deletes & intermediate updates; high read IOPS load; clock-skew gaps. | Low-volume legacy DBs with no log access. |
| **B. DB Triggers -> Outbox Table** | Captures deletes & before/after images transactionally. | 2x write amplification on OLTP; slows user latency; painful DDL maintenance. | Small transactional outbox for 1–2 bounded-context tables. |
| **C. App-Level Dual-Write (DB + Kafka)** | Direct business event semantics. | Impossible to make atomic without 2PC; silent drift on pod crash or rollback. | Never for database replication. |
| **D. Log-Based CDC (Postgres `pgoutput` / MySQL Row Binlog)** | Near-zero OLTP latency overhead; captures exact commit order, deletes, & DDLs; reads sequentially off disk/standby. | Requires WAL/binlog retention tuning, slot lag watchdogs, and schema decoding. | **Chosen Approach** (Industry standard: Debezium, Datastream, DMS). |

#### Concrete Mechanics
1. **Offload Decoding to a Read Replica:** Never run heavy logical decoding CPU directly on a hot primary when avoidable. On **PostgreSQL 16+**, attach logical replication slots directly to a physical streaming standby (with `hot_standby_feedback = on`). On **MySQL**, stream Row-Based Binlogs (`binlog_format=ROW`, `binlog_row_image=FULL`, `gtid_mode=ON`) from a semi-sync read replica.
2. **Preventing the "Idle Slot" WAL Explosion:** Configure a lightweight **Heartbeat Producer** that runs `UPDATE _cdc_watermark_signals SET created_at = NOW() WHERE signal_type = 'HEARTBEAT'` every 15 seconds on each monitored database. Because the heartbeat table is inside the publication, Postgres delivers a tiny WAL event to the slot, allowing the connector to advance `confirmed_flush_lsn` and letting Postgres safely recycle WAL generated by unmonitored tables.
3. **Hard Disk Guardrail (`max_slot_wal_keep_size`):** Set a hard ceiling (e.g., `50 GB` or 20% of free disk) on Postgres `max_slot_wal_keep_size`. If a downstream outage stalls a connector past that threshold, Postgres intentionally invalidates the slot rather than crashing the OLTP primary; the Control Plane catches the invalidation alert and automatically recovers via a throttled incremental snapshot once healthy.

---

### Deep Dive 2: Lock-Free Incremental Initial Snapshot & Log Stitching (DBLog / Watermark Signal)

#### The Bottleneck & Failure Scenario
Adding a new Lakehouse sink or bringing up a new `ap-south` region requires bootstrapping an existing **10 TB / 5B-row** table. As calculated in Section 3, reading 10 TB at a safe 200 MB/s ceiling takes **14 hours**.
- Taking a global `FLUSH TABLES WITH READ LOCK` causes a 14-hour outage.
- Opening a single `REPEATABLE READ` transaction for 14 hours prevents PostgreSQL `VACUUM` from reclaiming dead tuples across the entire cluster, causing catastrophic table bloat and transaction ID wraparound risk.
- Conversely, reading rows without a lock means live `UPDATE`/`DELETE` mutations occur while we scan—if we naively replay WAL after the scan, an older snapshot row can overwrite a newer WAL mutation or resurrect a deleted row!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Global Read Lock + Full Dump** | Trivial consistency point. | Total write outage for hours. | Unacceptable in production. |
| **B. Single Long `REPEATABLE READ` Snapshot** | Consistent MVCC point-in-time view. | 14-hr txn explodes MVCC bloat & WAL; not resumable on crash (starts from 0!). | Small tables (<50 GB) finishing in <15 min. |
| **C. Physical Backup Clone (S3 Snapshot) + WAL Catch-Up** | Zero load on live OLTP primary. | Engine-specific; dumps entire cluster (can't easily filter 1 table or apply row geofencing); slow spin-up. | Full-cluster DR replica provisioning. |
| **D. Chunked Incremental Snapshot + Watermark Signal Table (DBLog / Debezium)** | Zero table locks; short sub-second queries; crash-resumable per PK chunk; stitches cleanly with live WAL. | Requires primary key (sortable/chunkable) & small in-memory deduplication window per chunk. | **Chosen Approach** (Netflix DBLog / Debezium standard). |

#### Concrete Mechanics (Netflix DBLog Watermark Stitching Algorithm)
The key insight: **use the WAL itself as a serialization barrier** around every small 10,000-row chunk.

1. **Chunk Selection:** Read the next chunk range `[last_pk, last_pk + 10,000]` using a fast indexed PK range scan.
2. **Open Watermark:** Insert/update a row in `_cdc_watermark_signals` with `(chunk_id=42, type='OPEN')`. This writes a low-watermark marker directly into the WAL stream.
3. **Chunk Query:** Run a short, lock-free `SELECT * FROM orders WHERE id > :lo AND id <= :hi ORDER BY id` (~50ms) and buffer the returned rows in an in-memory map `chunk_buffer[pk] = row`.
4. **Close Watermark:** Write `(chunk_id=42, type='CLOSE')` to `_cdc_watermark_signals`. This writes a high-watermark marker into the WAL stream.
5. **Stream Stitching & Deduplication:** Continue consuming the live WAL stream normally:
   - Before `OPEN`: emit WAL events immediately as usual.
   - **Between `OPEN` and `CLOSE`:** Whenever a live WAL event (`UPDATE`/`DELETE`/`INSERT`) arrives for a `pk` present in `chunk_buffer`, **remove `pk` from `chunk_buffer`** (the live WAL event is strictly newer or concurrent with the chunk read and will represent the final state!) and emit the WAL event downstream.
   - **At `CLOSE`:** Any `pk` remaining in `chunk_buffer` was untouched during the chunk window. Flush all remaining `chunk_buffer` rows downstream as `op=READ`, persist `snapshot_last_pk = hi`, and move to chunk 43!

```text
OLTP WAL Timeline --->
 [Tx1] [OPEN #42]  [Tx2: UPD pk=5]  [Tx3: DEL pk=9]  [CLOSE #42]
           |                                              |
           v                                              v
   Run fast SELECT                              Flush remaining rows
   chunk #42 (pk 1..10)                         in chunk_buffer
   into chunk_buffer                            (pk 1..4,6..8,10)
           |                                              |
           +--> WAL sees pk=5 & pk=9 inside window:       |
                EVICT pk=5, pk=9 from chunk_buffer;       |
                EMIT live WAL events Tx2, Tx3 instead! ---+
```
6. **Adaptive Throttling:** Between chunks, the Capture Agent polls primary DB CPU, replica lag, and disk queue depth. If primary CPU > 65%, it backs off chunk cadence automatically—zero OLTP degradation, and if the connector restarts at hour 11, it resumes seamlessly from `snapshot_last_pk`.

---

### Deep Dive 3: Schema Registry, DDL Evolution & Heterogeneous Sink Mapping

#### The Bottleneck & Failure Scenario
Suppose an engineer executes `ALTER TABLE orders ADD COLUMN discount_bps INT DEFAULT 0`, followed 200ms later by an `UPDATE` populating `discount_bps = 500`. If schema discovery polls `information_schema` asynchronously instead of tracking the log position, the CDC agent decodes the *older* WAL rows using the *new* schema (shifting column offsets and corrupting binary data!) or crashes the Iceberg/Elasticsearch sink with `SchemaMismatchException`, halting the entire partition.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Schemaless JSON Events** | Never fails on `ADD COLUMN`; simple producers. | 4x wire bloat; silent type drift (`int` vs `string`); breaks strongly-typed Lakehouse Parquet files. | Unstructured log ingestion only. |
| **B. Strict Freeze (Fail Pipeline on Any DDL)** | Zero surprise sink changes. | Blocks product deployments; requires painful manual coordination across teams. | Regulated immutable ledger tables only. |
| **C. In-Band Log DDL Interception + Versioned Schema Registry + Sink Schema Adapters** | Exact LSN-aligned schema transitions; compact binary Avro/Protobuf; zero-downtime safe DDL evolution across sinks. | Requires compatibility policy enforcement and breaking-DDL quarantine path. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Exact Log-Position Schema Binding:**
   - **MySQL:** DDL statements (`ALTER TABLE`) appear inline in the binlog at their exact commit position. The Capture Agent parses the DDL in-stream, updates its in-memory table schema state, registers schema `v(N+1)` in the **Schema Registry**, and tags all subsequent row events with `schema_id = v(N+1)`.
   - **PostgreSQL:** `pgoutput` automatically injects a `Relation` metadata message into the logical replication stream right before the first row event following any `ALTER TABLE`. Every event is therefore strictly paired with its exact schema at that LSN—never polling live `information_schema`!
2. **Compatibility Policy & Breaking Change Quarantine:**
   - Enforce **`BACKWARD_TRANSITIVE`** compatibility in Schema Registry by default: adding nullable columns or columns with defaults is auto-approved and propagated seamlessly.
   - **Breaking DDLs** (column `DROP`, type narrowing like `BIGINT -> INT`, or `RENAME`) are intercepted by the Control Plane policy engine:
     - For **Lakehouse sinks (Iceberg/Delta)**: use **Column ID mapping** (Iceberg assigns immutable integer field IDs) rather than column names, allowing lossless renames and safe `ADD COLUMN` via atomic metadata evolution; dropped columns are retained as nullable historical columns in Parquet rather than breaking time-travel queries.
     - For **Active-Active OLTP peers**: require **Expand-and-Contract** online schema changes (`gh-ost` / `pgroll`) where additive DDLs are applied to all regions *first* before application writes begin populating them. Uncoordinated breaking DDLs route affected events to a schema-quarantine DLQ and page the owning team rather than silently corrupting peer tables.

---

### Deep Dive 4: Multi-Region Active-Active Replication — Loop Prevention, Causal Ordering & Conflict Resolution

#### The Bottleneck & Failure Scenario
In an active-active topology (`us-east` <-> `eu-west`), two fundamental distributed-systems hazards emerge immediately:
1. **The Infinite Echo Loop:** User writes `order_123` in `us-east`. CDC captures it and sends it to `eu-west`. The `eu-west` Applier writes `order_123` into `eu-west` Postgres. That write generates a new WAL entry in `eu-west`. Without origin awareness, `eu-west` CDC captures it and sends it *right back* to `us-east`—creating an infinite ping-pong amplification storm that melts both clusters and saturates the WAN.
2. **Concurrent Write Divergence & Clock Skew:** Because cross-region WAN RTT is ~80–150ms, a user (or two microservices) can update `order_123` in `us-east` at `t=100ms` and in `eu-west` at `t=105ms` before replication arrives. If `us-east` applies `eu-west`'s update while `eu-west` applies `us-east`'s update without a deterministic total order, the two regions **permanently diverge** (`us-east` holds `B`, `eu-west` holds `A`). Worse, wall-clock timestamps (`NTP`) can drift by 50–200ms across data centers, causing causally *newer* writes to lose to *older* ones!

#### Trade-Off Matrix (Conflict Resolution Strategies)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Wall-Clock LWW (`System.currentTimeMillis`)** | Simple to implement. | NTP clock skew breaks causality; silent data loss on concurrent field edits. | Non-critical telemetry/presence state. |
| **B. Halt Replication & Manual Triage** | Zero silent overwrites. | Halts partition availability immediately during any partition/race. | Legacy low-volume finance configs. |
| **C. Hybrid Logical Clocks (HLC) + Deterministic LWW** | Preserves causality (`e1 -> e2 => HLC1 < HLC2`); guaranteed convergence across all regions; bounded clock drift. | Whole-row LWW still drops concurrent sibling update (logged to audit table). | **Chosen Default** for entity state (profiles, order status). |
| **D. Column-Level / Op-Based CRDTs + Home-Region Write Affinity** | Commutative counters/sets never lose updates; home-region affinity eliminates conflicts on financial balances. | Requires domain-specific schema modeling (PN-Counters, OR-Sets) or routing layer. | **Chosen Complement** for counters, carts, & strict financial rows. |

#### Concrete Mechanics
1. **Zero-Overhead Loop Prevention (Replication Origin Tagging):**
   - On **PostgreSQL**, before applying a remote batch from `us-east`, the `eu-west` Apply Engine calls `SELECT pg_replication_origin_session_setup('cdc_origin_us_east')`. Postgres stamps that origin ID natively into the WAL commit record. The `eu-west` CDC Capture Agent configures `pgoutput` with `origin = 'none'` (local-only), instructing Postgres itself to filter out all remotely originated transactions *before they even leave the database engine*.
   - On **MySQL**, the Applier sets a distinct `server_id` or writes a lightweight marker row in `_cdc_tx_origin` inside the same transaction; the Capture Agent drops any binlog transaction carrying a remote origin marker.
2. **Hybrid Logical Clocks (HLC) for Causal Convergence:**
   Every event carries a 3-tuple `HLC = (physical_ms, logical_counter, region_id)`:
   - On a local write, `physical_ms = max(local_wall_ms, last_hlc.physical_ms)`, incrementing `logical_counter` if `physical_ms` didn't advance.
   - On receiving a remote event with `remote_hlc`, the local node advances its clock so any subsequent local write triggered *after* reading that replicated row is guaranteed to have a strictly higher HLC—even if the local NTP clock is 100ms behind!
   - If two concurrent writes happen to produce identical `(physical_ms, logical_counter)`, the lexical `region_id` (`"us-east" > "eu-west"`) acts as a deterministic tie-breaker so **all regions pick the exact same winner**.
3. **Atomic Conditional Upsert + Conflict Audit:**
   ```sql
   -- Executed by Apply Engine inside remote-origin tagged transaction
   INSERT INTO orders (order_id, status, _cdc_hlc_ms, _cdc_hlc_logical, _cdc_origin_reg)
   VALUES ($1, $2, $3, $4, $5)
   ON CONFLICT (order_id) DO UPDATE SET
     status           = EXCLUDED.status,
     _cdc_hlc_ms      = EXCLUDED._cdc_hlc_ms,
     _cdc_hlc_logical = EXCLUDED._cdc_hlc_logical,
     _cdc_origin_reg  = EXCLUDED._cdc_origin_reg
   WHERE (EXCLUDED._cdc_hlc_ms, EXCLUDED._cdc_hlc_logical, EXCLUDED._cdc_origin_reg)
       > (orders._cdc_hlc_ms,   orders._cdc_hlc_logical,   orders._cdc_origin_reg);
   ```
   If `rows_affected == 0` (incoming remote write lost the HLC comparison) or if an overwrite detects a concurrent conflict (incoming `before` HLC != current target HLC), the Applier writes the losing payload into `conflict_audit_log` for visibility and optional business-rule reconciliation.
4. **Preventing Zombie Resurrection on Deletes:** Never hard-delete immediately in active-active replicas—apply a soft tombstone (`_cdc_is_deleted = TRUE` with its `_cdc_hlc`), and asynchronously garbage-collect tombstones older than `7 days` (strictly greater than max partition/outage window) so a delayed `UPDATE` can never resurrect a deleted row.

```text
 Region A (us-east)                            Region B (eu-west)
 ==================                            ==================
 [App Write: pk=7]                             [App Write: pk=7]
 HLC=(1000,0,us)                               HLC=(1000,0,eu)
        |                                             |
        +-----(WAN Async Sync, origin=us)------------>+
        |                                             v
        |                                   Compare HLC: us > eu!
        |                                   Apply A's row (origin=us)
        |                                   Log B's row to conflict_audit
        |                                   B's CDC SKIPS origin=us (No Loop!)
        +<----(WAN Async Sync, origin=eu)-------------+
        v
 Compare HLC: eu < us!
 Reject stale B row (0 rows updated)
 Log B's row to conflict_audit -> BOTH REGIONS CONVERGE ON A'S VALUE!
```

---

### Deep Dive 5: Exactly-Once Sink Delivery & Continuous End-to-End Row-Checksum Verification

#### The Bottleneck & Failure Scenario
Kafka + network retries deliver events **at-least-once**. If an Apply Engine crashes *after* committing a batch to a sink but *before* committing its Kafka consumer offset, replay occurs. For an analytical lakehouse, naive replay duplicates rows in Parquet; for a counter/audit sink, it inflates numbers. Worse, even with clean code, **silent drift** creeps into real-world replication over months: a DBA runs an unlogged manual hotfix, a subtle floating-point/timezone coercion differs between MySQL and Iceberg, or a tombstone gets dropped during an emergency DLQ skip. Without continuous verification, nobody discovers the divergence until a quarterly audit fails.

#### Trade-Off Matrix (Verification Approaches)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Row-Count Parity Checks (`COUNT(*)`)** | Very fast query. | Blind to silent column value corruption or swapped updates (same count, wrong data!). | Basic sanity smoke test only. |
| **B. Periodic Full Table Export & Diff** | 100% thorough. | Transfers 50 TB across WAN; saturates OLTP & network; impossible to run continuously. | One-time migration cutover only. |
| **C. Continuous Watermark-Gated Merkle-Tree Checksum Verifier + Surgical Repair** | Compares exact content of every row using tiny O(log N) hash trees; skips in-flight rows cleanly; repairs only drifted PKs. | Requires canonical cross-engine row serialization & background read throttling. | **Chosen Approach** (Goldman / Databricks / Uber standard). |

#### Concrete Mechanics
1. **Exactly-Once Materialization Per Sink Class:**
   - **Transactional OLTP Sinks:** Store the consumed `(topic, partition, offset)` in a local `_cdc_sink_offsets` table **inside the exact same ACID transaction** as the data upserts. On crash recovery, the Applier reads `_cdc_sink_offsets` and seeks Kafka to `offset + 1`—guaranteeing true exactly-once state application with zero distributed 2PC.
   - **Analytical Lakehouses (Iceberg / Delta):** Micro-batch via Flink/Spark Structured Streaming, apply upserts via **Merge-on-Read** (writing Parquet data files + equality/positional delete files), and persist the high-water Kafka offsets inside the Iceberg/Delta atomic snapshot commit metadata. Background asynchronous compaction merges delete vectors and small files every 15–30 minutes so read queries stay fast.
   - **Search / Key-Value Sinks (Elasticsearch / Redis):** Upsert deterministically using `doc_id = primary_key` and pass `version = pack_monotonic(hlc)` with `version_type=external` (Elasticsearch) or a Lua CAS script (Redis) so replayed or out-of-order events are silently ignored.
2. **Continuous Row-Checksum Verification (Merkle Tree with In-Flight Cutoff):**
   - **Solving the "Moving Target" Problem:** Live tables mutate 250K times/sec, so comparing source and target right now produces false mismatches on in-flight rows. Both source and target filter their verification query to `WHERE _cdc_hlc_ms <= (NOW_MS - 30_000)` (a 30-second quiet-watermark cutoff, well beyond p99 1.5s sync lag!).
   - **Order-Independent Bucket Hashing:** Partition each table into PK buckets of 10,000 rows and compute an order-independent aggregate hash per bucket:
     `bucket_hash = BIT_XOR(xxhash64(canonical_json(pk, col1, col2, ...)))`
     *(Canonical serialization normalizes timestamps to UTC epoch-microseconds, strips trailing decimal zeros, and sorts JSON keys so Postgres, MySQL, and Iceberg produce identical hashes.)*
   - **Drill-Down & Auto-Repair:** Assemble bucket hashes into a Merkle tree and send only the tiny root/branch hashes across the WAN. Only mismatched leaf buckets are scanned row-by-row to isolate exact drifted PKs, which are then fed into our **Ad-Hoc Snapshot Repair API** for surgical single-PK self-healing.

```text
Source Tree (us-east)                  Target Tree (eu-west / Iceberg)
     [Root: 0x9A1F]  <--- Compare ---> [Root: 0x4C2E]  (MISMATCH!)
      /          \                      /          \
 [0x11AB]      [0x88F0]            [0x11AB]      [0x3E91]
  (MATCH!       (DRILL DOWN)        (SKIP)        (MISMATCH!)
   SKIP)         /      \                          /      \
           [0x5521]    [0xCC04]              [0x5521]    [0xAA77]
            (MATCH)     (DIFF: PK 40K..50K)               |
                             |                            v
                             +---> Fetch 2 drifted PKs -> Trigger Surgical
                                   Single-PK Snapshot Repair + Alert!
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Source Primary DB Failover (RDS / Patroni)** | Logical replication slot vanishes on old primary; connector stalls or forces 14-hr resnapshot. | Use **Postgres 17+ synchronized failover slots** (`sync_replication_slots=on`) or Patroni slot-sync; on MySQL, reconnect seamlessly via **GTID set**. Control Plane fences old worker (`fencing_epoch++`) and resumes at exact LSN/GTID (`RTO < 2 min`). |
| **WAL Disk Exhaustion from Stalled Connector** | Unconsumed WAL fills primary disk to 100% -> OLTP crash. | Periodic 15s `_cdc_heartbeat` advances idle slots; enforce `max_slot_wal_keep_size` ceiling; alert at 50% WAL budget; if invalidated, auto-trigger lock-free incremental resnapshot. |
| **Cross-Region WAN Partition (e.g., 2-hr Fiber Cut)** | Active-active writes diverge; Geo-Relay retries saturate memory. | Regional Kafka clusters absorb up to **72 hours** of unsynced changes durably on disk. Local OLTP traffic stays 100% available. When WAN heals, Geo-Relay drains backlog with Zstd batching; HLC LWW / CRDTs converge both regions automatically. |
| **Mega-Transaction / Hot Partition Skew** | Single `UPDATE` on 10M rows OOMs connector or stalls one partition for 20 min. | Enable Postgres **streaming logical replication (`streaming=on`)** & disk-spilled tx buffers in Capture Agent; isolate bulk-batch tables onto dedicated Tier-2 bulkhead topics/workers; applier commits in bounded 5K-row micro-batches. |
| **Poison-Pill / Breaking DDL Event** | Crash-loop blocks entire Kafka partition indefinitely. | Schema Registry catches incompatible DDL; route offending event/table to a **Schema Quarantine DLQ** keyed by `(table, lsn)`, alert owning team, while allowing healthy sibling tables to flow uninterrupted. |

### Resiliency Patterns
- **Fencing Epochs (No Split-Brain Connectors):** During connector failover or Kafka rebalance, a slow GC-paused zombie Capture Agent might attempt to publish stale events or overwrite checkpoints. Every checkpoint update and Kafka transactional producer checks `fencing_epoch` (backed by etcd leader lease) so stale workers self-terminate immediately.
- **Bulkhead Topic & Worker Pools:** Physically separate Kafka clusters/worker pools by criticality: **Tier-0** (Active-Active OLTP transactional sync, `< 1.5s` SLO), **Tier-1** (Search/Cache serving sinks), and **Tier-2** (Bulk Lakehouse backfills & initial snapshots). A 10 TB Iceberg backfill can never add latency to active-active replication.
- **Adaptive Backpressure:** Both Snapshot Workers and Appliers monitor real-time target DB metrics (CPU, write IOPS, lock wait time, replication lag) via a PID-like throttle controller, automatically dialing down chunk size or batch concurrency before OLTP latency degrades.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Freshness:* Synthetic **End-to-End Heartbeat Latency** (`sink_commit_ts - source_heartbeat_ts`, p99 `< 500ms` intra-region, `< 1.5s` cross-region).
  - *OLTP Safety:* Postgres `pg_replication_slots` retained WAL bytes (warn @ 20 GB, page @ 40 GB), primary CPU overhead (`< 5%`).
  - *Correctness (P0):* Continuous Checksum Verifier drifted-row count (`> 0` triggers auto-repair + alert), Conflict Audit rate spike (>3σ indicates broken regional routing), DLQ depth (`> 0`).
- **Security & Data Residency:** All inter-region traffic uses **mTLS over private VPC peering / Direct Connect**. Column-level **PII Tokenization & Redaction SMTs** execute inside the source region's Capture Agent *before* events hit Kafka or cross regional borders. Geofencing predicates enforce GDPR/data-sovereignty policies (e.g., German citizen rows stay strictly inside `eu-central` Kafka and Iceberg buckets).

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A developer runs `UPDATE orders SET archived = true` touching 50 million rows in one massive transaction. What happens to your CDC pipeline?**
> By default, logical decoding buffers an entire uncommitted transaction in memory until `COMMIT`—a 50M-row transaction will OOM the Capture Agent and spike replication lag for everyone. We enable **PostgreSQL 14+ in-progress transaction streaming (`streaming=on`)** and spill large in-flight transactions to local NVMe staging files in the Capture Agent, flushing them downstream only upon `COMMIT` (or discarding cleanly on `ROLLBACK`) while committing at the sink in bounded 5K-row micro-batches.

**Q2: Why can a PostgreSQL logical replication slot fill up the primary disk on a quiet database even when the CDC connector is up and healthy?**
> Postgres WAL is instance-wide, not table-scoped, and a logical slot only advances `confirmed_flush_lsn` when the connector receives and acknowledges an event from a *monitored* table. If your monitored table has zero writes for 6 hours while an unmonitored analytics table on the same Postgres instance writes 200 GB of WAL, the idle slot pins all 200 GB! We fix this with a **15-second `_cdc_heartbeat` write** into a monitored signal table so the slot continuously advances, paired with `max_slot_wal_keep_size` as a hard safety fuse.

**Q3: How do you handle PostgreSQL `TOAST`ed columns (large unchanged `TEXT`/`JSONB` fields) during updates?**
> Under default `REPLICA IDENTITY DEFAULT`, Postgres omits unchanged `TOAST`ed columns from WAL `UPDATE` records to save space, emitting a special sentinel (`__debezium_unavailable_value`). Blindly upserting that sentinel overwrites the sink column with garbage or `NULL`! Either enable `REPLICA IDENTITY FULL` on small/medium tables that require full before/after images, or configure the Applier/Lakehouse Merge SQL to treat the unchanged-toast sentinel as `COALESCE(target.col, ...)` (preserving the existing target value).

**Q4: How do you enforce GDPR "Right to be Forgotten" deletes across Kafka, Iceberg/Delta Lakehouse, and Active-Active replicas?**
> In Kafka, emit an explicit `op=DELETE` event followed by a **null-value tombstone** on log-compacted topics (and cap non-compacted retention at 72 hours, well within GDPR's 30-day erasure SLA). In Iceberg/Delta, write immediate Merge-on-Read delete vectors so queries exclude the user within 60 seconds, then run scheduled Copy-on-Write Parquet compaction to physically rewrite and purge the bytes on S3. In active-active OLTP peers, keep soft tombstones only for the 7-day conflict-GC window (scrubbing all PII columns immediately upon delete), then hard-delete the stub row.

**Q5: How do you avoid millions of tiny files when streaming 250K CDC events/sec into Databricks Delta or Apache Iceberg?**
> Never commit individual row events to object storage. Micro-batch inside Flink or Spark Structured Streaming over 30–60 second windows, partitioning incoming changes by table partition key (`event_date`) to write right-sized Parquet files (`128–256 MB`) and **Merge-on-Read** positional/equality delete files for updates/deletes. Pair this with an asynchronous **Compaction & Z-Order Service** that periodically rewrites small files and applies delete vectors in the background without blocking streaming writers.

**Q6: What if a bank/fintech table (e.g., `account_balances`) requires active-active multi-region reads, but LWW conflict resolution is legally unacceptable because losing a concurrent debit causes double-spending?**
> Never use asynchronous LWW for non-commutative financial invariants. Apply **Home-Region Write Affinity** (`home_region` attribute on each account): `eu-west` accounts accept writes *only* in `eu-west` (if a request hits `us-east`, the edge router proxies the write over the private WAN to `eu-west`), while CDC asynchronously replicates read-only materialized views globally for sub-10ms local reads. Alternatively, model balances as an **append-only double-entry ledger** where each region inserts uniquely keyed debit/credit entries (conflict-free `INSERT`s) combined with per-region pre-allocated spend quotas (escrow/reservation pattern).

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Separate **Control Plane** (API, Schema Registry, Verifier, Fencing) from **Region-Autonomous Data Planes** linked via Zstd-compressed mTLS WAN Geo-Relay. |
| **CDC Capture Engine** | **Log-based CDC** (Postgres `pgoutput` on standby / MySQL Row Binlog + GTID); 15s `_cdc_heartbeat` + `max_slot_wal_keep_size` prevent WAL disk exhaustion. |
| **Initial Bootstrap (10 TB)** | **Lock-Free Incremental Snapshot (DBLog)**: 10K-row PK chunks bracketed by `_cdc_watermark_signals` (`OPEN`/`CLOSE`) in WAL; evict overlapping keys cleanly; crash-resumable & CPU-throttled. |
| **Schema & DDL Evolution** | **In-band LSN-aligned DDL interception** + **Versioned Schema Registry** (Avro/Protobuf, `BACKWARD_TRANSITIVE`); Iceberg/Delta field-ID mapping; quarantine breaking DDLs. |
| **Active-Active Loop Prevention** | **Origin Tagging**: Postgres `pg_replication_origin` (Capture filters `origin='none'`) or MySQL `server_id`/`_cdc_tx_origin`; zero circular echo traffic. |
| **Ordering & Conflicts** | Partition Kafka by `(table, pk)`; **Hybrid Logical Clocks (HLC)** + deterministic lexical `region_id` tie-breaker for atomic conditional LWW upserts; **CRDTs / Home-Region Affinity** for counters & finance; soft-delete tombstones prevent resurrection. |
| **Exactly-Once Sinks** | Co-locate `_cdc_sink_offsets` in same OLTP ACID txn; atomic offset+snapshot commits with Merge-on-Read + async compaction in Iceberg/Delta; external version CAS in ES/Redis. |
| **Continuous Truth Verification** | **Watermark-gated Merkle-Tree Checksums** (`BIT_XOR(xxhash64)` excluding last 30s in-flight HLC window) -> drill down mismatched buckets -> surgical single-PK auto-repair. |
