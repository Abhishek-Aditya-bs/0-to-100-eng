# Design a High-Throughput Real-Time File Auto-Loader & Streaming Ingestion Engine

> **Target Context:** Streaming & Data Ingestion (Databricks Auto Loader, AWS Glue/Snowpipe, Google Cloud Storage Streaming, Rubrik Data Pipelines)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time File Auto-Loader & Streaming Ingestion Engine continuously discovers, parses, validates, and loads newly arriving files (JSON, CSV, Parquet, Avro, Binary) from cloud object stores (Amazon S3, Google Cloud Storage, Azure Data Lake Storage) into analytical Lakehouse tables (Delta Lake / Apache Iceberg) with **exactly-once semantics** and **seconds-level latency**. Rather than forcing data engineers to write brittle cron jobs that repeatedly scan buckets, track processed paths manually, and crash whenever an upstream JSON payload gains a new field, the engine turns an eventually-consistent cloud object store into a reliable, schema-evolving streaming source.

Three core architectural tensions make this system notoriously hard at scale:

1. **Billion-File Discovery Cost & Latency vs. Completeness:** Polling a bucket with 2 billion objects via `ListObjectsV2` takes hours and burns thousands of dollars per day in API calls. Switching to event notifications (`S3 -> SQS`) delivers sub-second discovery at near-zero cost, but cloud queues are **at-least-once**, deliver out-of-order, and occasionally drop notifications during misconfigurations or outages—forcing a hybrid architecture that heals blind spots without re-scanning the world.
2. **Exactly-Once Statefulness vs. Unbounded Metadata Growth:** Guaranteeing every file is ingested *exactly once* across driver crashes, SQS redeliveries, and retries requires durable state tracking of every seen path (and optional ETag/mtime). At 50M new files/day, naive in-memory HashSets OOM the driver within hours, while querying an external OLTP database per file creates a catastrophic throughput bottleneck.
3. **Strict Lakehouse Schemas vs. Messy Semi-Structured Upstream Reality:** Analytical tables demand typed, columnar Parquet files (`128–256 MB`), yet upstream producers dump millions of 5 KB JSON/CSV files whose schemas drift unannounced (new nested fields, `INT` suddenly containing `"N/A"`, truncated GZIPs). Failing the pipeline on every drift wakes engineers at 3 AM; silently dropping malformed fields causes silent data loss.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Incremental Continuous File Discovery:** Automatically detect new files arriving under a cloud storage prefix across S3, GCS, and ADLS via both **File Notification Mode** (cloud queues) and **Directory Listing Mode** (full or incremental lexical listing), plus a **Hybrid Backfill** mode.
2. **Exactly-Once Ingestion Semantics:** Process every discovered file exactly once into the target Lakehouse table despite duplicate queue deliveries, driver restarts, executor speculative retries, or partial failures (with optional opt-in re-ingestion on file overwrite).
3. **Dynamic Schema Inference, Evolution & Data Rescue:** Automatically infer schemas from raw JSON/CSV/Parquet, evolve target table schemas safely on upstream changes, and capture unexpected types, mismatched columns, or corrupt records into a `_rescued_data` JSON column with zero silent data loss.
4. **Adaptive Throughput & Backpressure Control:** Bound micro-batch work via configurable rate limits (`maxFilesPerTrigger`, `maxBytesPerTrigger`), bin-pack tiny files into balanced worker tasks, and emit optimally sized columnar Parquet files (`128–256 MB`).
5. **Multi-Cloud Resource Lifecycle & Observability:** Optionally provision and clean up cloud notification plumbing (SNS/SQS, GCS Pub/Sub, ADLS Event Grid) or attach to user-managed queues, while exposing discovery lag, backlog depth, and bad-record metrics.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **End-to-end exactly-once** file ingestion into Delta/Iceberg; **zero silent data loss** (every unparseable byte lands in `_rescued_data` or `badRecordsPath`). |
| **Scale** | Up to **10B historical files** in a single bucket/prefix; **50M–100M new files/day** (~1.1K avg, **15K peak files/sec**); **50–100 TB/day** ingested volume. |
| **End-to-End Latency** | **< 10s p50, < 60s p99** from cloud `ObjectCreated` to queryable Lakehouse table commit (Notification Mode, healthy steady state). |
| **Availability & Recovery** | **99.95%** stream uptime; **RPO = 0** (checkpointed WAL + RocksDB state on object storage); **RTO < 2 min** automated driver restart & replay. |
| **Cost Efficiency** | **> 95% reduction** in cloud `LIST` API costs vs. full directory scans; bounded driver RAM regardless of total historical file count. |
| **Security & Governance** | Least-privilege IAM/Managed Identity, SSE-KMS/CMEK encryption in transit & at rest, VPC PrivateLink endpoints, full file-to-table lineage audit trail. |

### Out of Scope
- Sub-second (<100ms) complex event processing (CEP) or stateful stream-stream joins (handled downstream by Flink / Spark Structured Streaming after ingestion).
- Building the underlying cloud object store (S3/GCS/ADLS) or distributed compute scheduler (Kubernetes/YARN/Photon).
- Arbitrary cross-row ACID updates/deletes on raw files (handled by downstream Lakehouse `MERGE INTO` / CDC pipelines).

---

## 3. Back-of-the-Envelope Estimations

Assume a large multi-tenant enterprise Lakehouse ingestion deployment (e.g., telemetry, IoT logs, CDC dumps, backup snapshots at Databricks / Amazon / Rubrik scale):

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Historical Bucket Size** | Existing prefix depth | **2 Billion files** |
| **Daily New Files** | Steady + bursty upstream dumps | **50M files/day (~580 avg, 15K peak/sec)** |
| **Avg File Size (Bimodal)** | 90% small JSON/CSV (50 KB), 10% Parquet (10 MB) | **~1.05 MB weighted avg** |
| **Daily Ingest Volume** | 50M files × ~1.05 MB | **~52.5 TB/day (~610 MB/s avg, 5 GB/s peak)** |
| **Naive Full `LIST` Cost** | 2B objects / 1,000 keys per `ListObjectsV2` | **2M API calls/scan (~$10/scan, ~30 min @ 1K req/s)** |
| **Notification Queue Cost** | 50M SQS msgs/day × 3 ops (Send+Recv+Del) | **150M SQS reqs/day (~$60/day vs. $480+/day hourly LIST)** |
| **RocksDB State Size** | 1B active tracked paths × ~120 B (prefix-compressed) | **~120 GB on local NVMe SSD (~20–30 GB after Zstd)** |
| **Driver Heap (Hot Index)** | RocksDB Bloom filters + block cache (10 bits/key) | **~1.5–4 GB RAM** (fits on 1 driver node!) |
| **Output Parquet Files** | 52.5 TB raw -> ~12 TB Parquet / 256 MB target | **~48,000 Parquet files/day** (1,000x compaction!) |

### Architectural Implications
- **Full Directory Listing Dies Immediately:** Scanning 2B files once per minute would cost **$14,400/day** in S3 `LIST` charges alone and never finish before the next trigger starts. **Event Notification Mode** (or **Incremental Lexical Listing** when notifications are unavailable) is mandatory.
- **File State Cannot Live in JVM Heap:** Holding 1B file paths (`~150 bytes` each in Java `String` objects + HashMap overhead) requires **> 200 GB of JVM heap**, causing catastrophic GC pauses. An **embedded local RocksDB** store (prefix-compressed LSM-tree on NVMe SSD, checkpointed incrementally as SST deltas to object storage) brings driver RAM down to a few GB while sustaining >100K lookups/sec.
- **1,000:1 Small-File Compaction is Mandatory:** Writing one Parquet file per incoming 50 KB JSON file would dump 45M tiny files/day into Delta/Iceberg, destroying metadata planning and query performance. The ingestion engine **must** bin-pack incoming micro-batches and coalesce output writes into 128–256 MB columnar files.

---

## 4. Core Entities & Data Model

In a data platform streaming engine, state splits cleanly across **Control Plane Metadata** (low-QPS pipeline configuration), **Data Plane Checkpoint State** (high-throughput RocksDB + WAL on object storage), and the **Target Lakehouse Transaction Log**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Control Plane (Stream Configs, Queue Registry, Lineages)** | **PostgreSQL / Spanner** | Low-QPS ACID metadata, tenant RBAC, idempotent cloud resource tracking (which SQS ARN belongs to which stream). |
| **File Notification Buffer** | **AWS SQS / GCP Pub/Sub / Azure Queue Storage** | Managed, serverless, durable buffering of `ObjectCreated` events at 100K+ EPS with zero cluster management. |
| **Seen-File Deduplication State** | **Embedded RocksDB (Local NVMe) + S3/GCS SST Checkpoints** | O(1) amortized Bloom-filtered point lookups at >100K ops/sec; prefix compression shrinks repetitive S3 paths (`s3://bucket/year=2026/...`) by 5–8x; native incremental SSTable snapshotting to object storage. |
| **Micro-Batch WAL & Schema Log** | **Cloud Object Store (Atomic Put-If-Absent / Multipart)** | Zero external DB dependencies for the data plane; immutable batch offset files (`offsets/42`) and versioned schema files (`_schemas/00003.json`) guarantee deterministic crash replay. |
| **Target Analytical Table** | **Delta Lake / Apache Iceberg** | Optimistic Concurrency Control (OCC) atomic commits with built-in idempotent transaction markers (`txn(appId, batchId)`). |

### Concrete Data Model & Storage Layouts

#### 1. Control Plane Stream Spec (PostgreSQL)
```sql
CREATE TABLE ingestion_streams (
  stream_id             UUID         PRIMARY KEY,
  tenant_id             UUID         NOT NULL,
  source_uri            TEXT         NOT NULL,  -- e.g., s3://raw-logs/events/
  checkpoint_uri        TEXT         NOT NULL,  -- e.g., s3://meta/chk/stream_42/
  target_table_id       UUID         NOT NULL,
  discovery_mode        VARCHAR(24)  NOT NULL,  -- NOTIFICATION|LISTING|LEXICAL|HYBRID
  queue_arn             TEXT,                   -- Managed or BYO SQS/PubSub ARN
  file_format           VARCHAR(16)  NOT NULL,  -- JSON|CSV|PARQUET|AVRO|BINARY
  schema_evolution_mode VARCHAR(24)  NOT NULL,  -- ADD_NEW|RESCUE|FAIL|NONE
  max_files_per_trigger INT          DEFAULT 1000,
  max_bytes_per_trigger BIGINT       DEFAULT 10737418240, -- 10 GB
  backfill_interval_sec INT          DEFAULT 86400,       -- 24h hybrid safety net
  state                 VARCHAR(16)  NOT NULL,  -- RUNNING|PAUSED|FAILED|SCHEMA_EVOLVED
  version               BIGINT       NOT NULL DEFAULT 1
);
```

#### 2. RocksDB Key-Value Layout (Embedded on Driver, Checkpointed to Object Store)
```text
Column Family 1: seen_files (Deduplication & Overwrite Detection)
  Key:   <prefix_compressed_file_path> (UTF-8 bytes)
  Value: [batch_id:i64 | size:i64 | mtime_ms:i64 | etag_hash:16B]

Column Family 2: expiry_index (Bounded State Eviction by Ingestion Time)
  Key:   [ingest_ts_ms: big_endian_int64 | path_hash: 8B]
  Value: <file_path>
  --> Enables O(k) range-delete of keys older than maxFileAge (e.g., 30d)

Column Family 3: discovery_cursor (Lexical Listing / Backfill Watermark)
  Key:   "lexical_high_watermark"
  Value: [last_lex_path: UTF-8 | last_backfill_epoch_ms: int64]
```

#### 3. Checkpoint Directory Layout on Object Storage (`checkpoint_uri`)
```text
s3://meta/chk/stream_42/
  |-- metadata              # Immutable { "id": "app_uuid_stream_42" }
  |-- offsets/
  |     |-- 0000000001      # WAL: file manifest for batch 1
  |     +-- 0000000002      # WAL: batch 2 files (written BEFORE exec)
  |-- commits/
  |     |-- 0000000001      # Marker written AFTER Lakehouse commit
  |     +-- 0000000002
  |-- sources/0/rocksdb/
  |     |-- 000001.zip      # Delta SSTable snapshot for batch 1
  |     +-- 000002.zip      # Incremental SST delta + MANIFEST (batch 2)
  +-- _schemas/
        |-- 00000.json      # Initial inferred StructType schema
        +-- 00001.json      # Evolved schema v1 (immutable version log)
```

---

## 5. API & System Interface Contract

The engine exposes a declarative **Control Plane API** (used by SDKs, SQL `CREATE STREAMING TABLE`, and Terraform) and consumes standardized **Cloud Object Notification Events**.

### 1. Create / Configure Auto-Loader Ingestion Stream
```http
POST /v1/streams
Idempotency-Key: create-stream-clickstream-prod-v1
Authorization: Bearer <tenant_jwt>
```
**Request:**
```json
{
  "name": "clickstream_raw_to_bronze",
  "source": {
    "uri": "s3://acme-raw-prod/clickstream/",
    "format": "json",
    "discovery_mode": "HYBRID",
    "use_managed_notifications": true,
    "backfill_interval": "12h",
    "allow_overwrites": false
  },
  "schema": {
    "location": "s3://acme-meta/chk/clickstream/_schemas/",
    "evolution_mode": "addNewColumns",
    "infer_column_types": true,
    "hints": "user_id BIGINT, event_ts TIMESTAMP",
    "rescued_data_column": "_rescued_data"
  },
  "rate_limits": {
    "max_files_per_trigger": 5000,
    "max_bytes_per_trigger": "10g"
  },
  "target": {
    "table": "catalog.bronze.clickstream_events",
    "checkpoint_uri": "s3://acme-meta/chk/clickstream/"
  }
}
```
**Response (`201 Created`):**
```json
{
  "stream_id": "str_9f82a1",
  "status": "PROVISIONING_NOTIFICATIONS",
  "provisioned_queue_arn": "arn:aws:sqs:us-west-2:123456:al-str-9f82a1",
  "schema_version": 0
}
```

### 2. Cloud Event Notification Envelope (Normalized Across S3 / GCS / ADLS)
```json
{
  "cloud": "AWS_S3",
  "event_id": "sqs-msg-7c21b9",
  "event_type": "OBJECT_CREATED",
  "bucket": "acme-raw-prod",
  "key": "clickstream/dt=2026-12-20/hr=12/part-00841.json.gz",
  "size_bytes": 52480,
  "etag": "9b2cf535f27731c974343645a3985328",
  "event_time_ms": 1797768120412,
  "receipt_handle": "AQEBwJnKyrHigUMZj6rYigCg..."
}
```

### 3. Stream Progress & Backlog Inspection API (Observability)
```http
GET /v1/streams/{stream_id}/status?include_metrics=true
```
**Response (`200 OK`):**
```json
{
  "stream_id": "str_9f82a1",
  "state": "RUNNING",
  "last_committed_batch_id": 48219,
  "schema_version": 4,
  "metrics": {
    "backlog_files_estimate": 14200,
    "backlog_bytes_estimate": 15400960000,
    "discovery_lag_ms_p99": 4200,
    "files_ingested_per_sec": 890,
    "rescued_rows_ratio_5m": 0.0004,
    "rocksdb_tracked_files": 412890112
  }
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture strictly separates the **Control Plane** (stream lifecycle, IAM/queue provisioning, schema metadata, observability) from the **Data Plane** (the Driver/Coordinator running discovery + RocksDB + batch planning, and a horizontally scalable Stateless Executor Fleet that reads raw bytes, parses records, and writes Parquet).

```text
+----------------------------------------------------------------------------+
|                              CONTROL PLANE                                 |
|  [Stream Manager API]  [Cloud Notification Provisioner]  [Schema Registry] |
|  [Postgres Metadata ]  [Backfill / Alert Orchestrator ]  [Metrics/Lineage] |
+------------------------------------+---------------------------------------+
                                     | (Start/Restart, Queue ARN, Config)
                                     v
+----------------------------------------------------------------------------+
|                               DATA PLANE                                   |
|                                                                            |
|  +--------------------+   ObjectCreated   +-----------------------------+  |
|  | Cloud Object Store +------------------>| Event Queue (SQS/PubSub/EG) |  |
|  | (S3 / GCS / ADLS)  |<--- Backfill ----+|                             |  |
|  +---------+----------+    (Lexical List) +--------------+--------------+  |
|            |                                             | Long-Poll Batch |
|            | Parallel Range GETs                         v                 |
|            |                         +-------------------+--------------+  |
|            |                         |  DRIVER / DISCOVERY COORDINATOR  |  |
|            |                         |  1. Event Consumer & Normalizer  |  |
|            |                         |  2. RocksDB Dedup Store (NVMe)   |  |
|            |                         |  3. Schema Inference & Validator |  |
|            |                         |  4. Micro-Batch Planner          |  |
|            |                         |     (Rate Limit + Bin-Packing)   |  |
|            |                         +--------+----------------+--------+  |
|            |                                  |                |           |
|            |               (Write WAL & SSTs) |                | Dispatch  |
|            |                                  v                | Tasks     |
|            |                         +--------+--------+       |           |
|            |                         | Checkpoint Store|       |           |
|            |                         | (offsets/commits|       |           |
|            |                         |  rocksdb/schema)|       |           |
|            |                         +-----------------+       |           |
|            v                                                   v           |
|  +---------+---------------------------------------------------+--------+  |
|  |                     DISTRIBUTED EXECUTOR FLEET                       |  |
|  |  [Task 1: 500 small JSON] [Task 2: 500 small JSON] [Task N: Split]  |  |
|  |   -> Parse -> Cast to Schema -> Route bad fields to _rescued_data    |  |
|  |   -> Coalesce & Write 128-256 MB Parquet files to Target Storage     |  |
|  +----------------------------------+-----------------------------------+  |
|                                     | (List of written Parquet paths)      |
|                                     v                                      |
|  +----------------------------------+-----------------------------------+  |
|  |            ATOMIC LAKEHOUSE COMMITTER (Delta / Iceberg)              |  |
|  |   Commit: addFiles + txn(appId=stream_42, version=batch_id) + schema |  |
|  +----------------------------------------------------------------------+  |
+----------------------------------------------------------------------------+
```

### Write / Ingestion Path Walkthrough (Steady-State Micro-Batch `N`)
1. **Discovery:** The **Discovery Coordinator** (on the Driver) long-polls batches of messages from SQS/PubSub (up to 10 messages/request across concurrent poller threads) and normalizes paths, sizes, ETags, and timestamps.
2. **Deduplication & Filtering:** Each candidate path is checked against **local RocksDB** (`seen_files`). Already-ingested files (from SQS at-least-once redeliveries or backfill overlap) are immediately dropped and ACKed. Matching files are buffered into a pending queue.
3. **Batch Planning & Backpressure:** The **Micro-Batch Planner** selects the next slice of pending files bounded by `maxFilesPerTrigger` and `maxBytesPerTrigger`. It runs **Schema Sampling/Validation** if schema inference is active.
4. **WAL Commit (Intent):** Before any executor reads raw data, the Driver writes the exact manifest of selected file paths for Batch `N` to `checkpoint/offsets/N` (atomic object put) and records them in RocksDB (flushing an incremental SST delta to `checkpoint/sources/0/rocksdb/`).
5. **Distributed Execution:** The Planner bin-packs tiny files and splits huge splittable files into evenly sized tasks (~128 MB each) and dispatches them to the **Executor Fleet**. Executors stream bytes directly from S3/GCS/ADLS, parse JSON/CSV/Parquet against the active schema, pack mismatched/extra fields into `_rescued_data`, and write columnar Parquet files into the target table's storage directory.
6. **Atomic Lakehouse Commit & Queue ACK:** Once all tasks finish, the Driver executes an atomic Delta/Iceberg transaction attaching the new Parquet files alongside an idempotency tag `txn(appId, batch_id = N)`. Next, it writes `checkpoint/commits/N` and finally sends `DeleteMessageBatch` to SQS to acknowledge the consumed notifications.

### Recovery / Replay Path Walkthrough (Driver Crash Mid-Batch)
1. A replacement Driver boots, reads `checkpoint/metadata` (`appId`), restores the latest RocksDB SST snapshot from `checkpoint/sources/0/rocksdb/`, and compares the highest `offsets/N` against `commits/N`.
2. **Case A (`offsets/N` exists, `commits/N` missing):** Batch `N` was in-flight when the driver died. The Driver checks the Lakehouse transaction log for `txn(appId, N)`:
   - If `txn(appId, N)` is **already present** in Delta/Iceberg (crash happened right after commit, before writing `commits/N`), it skips execution, writes `commits/N`, and moves to `N+1`.
   - If **not present**, it deterministically replays the exact file list from `offsets/N`, re-writes Parquet, and commits `txn(appId, N)`. (Unreferenced orphan Parquet files from the crashed attempt are cleaned up later by `VACUUM`).
3. **Case B (`offsets/N` missing):** Nothing was planned yet; un-ACKed SQS messages reappear after SQS `VisibilityTimeout` and get cleanly discovered in Batch `N`.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline design runs cleanly at steady state, but production cloud ingestion breaks under five distinct scale and correctness walls. Let's engineer through each one.

---

### Deep Dive 1: Billion-File Discovery (Notifications vs. Incremental Lexical Listing vs. Hybrid)

#### The Bottleneck & Failure Scenario
Cloud object stores expose only flat key-prefix listing (`ListObjectsV2` returning at most 1,000 keys per RPC). A bucket accumulating 50M files/day reaches **2 billion objects** in 40 days. A naive full-prefix listing requires **2 million paginated RPCs** per trigger—taking ~30 minutes even with heavy prefix parallelism and costing ~$10 per scan. Conversely, pure **File Notification Mode** (`S3 -> SNS/SQS`) solves cost and latency, but fails silently in three real-world scenarios: (a) files already existed in the bucket *before* notifications were enabled, (b) an ops engineer accidentally overwrote the bucket's S3 Event Notification rule for 20 minutes, or (c) the stream was paused for >14 days and SQS evicted expired messages.

#### Trade-Off Matrix
| Approach | Discovery Latency | API Cost (2B bucket, 50M/day) | Cloud Setup Needed | Completeness / Pitfalls | Best Fit |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **A. Full Directory Listing** | Minutes–Hours (O(Total Files)) | Extreme ($$$/day) | None (Read-only IAM) | 100% complete, but unusable past ~1M files. | Tiny dev/test buckets (<100K files). |
| **B. Incremental Lexical Listing** (`startAfter`) | Seconds–Minutes (O(New Files)) | Low ($) | None (Read-only IAM) | **Requires strictly monotonically increasing keys** (e.g., `dt=2026-12-20/hr=12/...`); misses backdated drops! | Restricted environments where IAM forbids SQS/EventGrid, AND paths are time-ordered. |
| **C. Pure Event Notification** (S3->SQS / GCS->PubSub) | **Sub-second–Seconds** (O(New Files)) | Very Low ($) | Queue + Bucket Event Rule | Misses pre-existing files, rule outages, or expired SQS messages. | Fresh buckets with strictly managed Terraform infra. |
| **D. Hybrid Mode (Event Notifications + Periodic Async Backfill)** | **Sub-second** steady state | Low ($) | Queue + Periodic Listing | **Best of both worlds:** live low-latency events + guaranteed eventual healing of missed files. | **Chosen Default for Production.** |

#### Concrete Mechanics
1. **Incremental Lexical Listing Mechanics (When Notifications Are Disallowed):**
   - S3/GCS/ADLS return keys in UTF-8 lexicographical order. If upstream writers produce time-ordered prefixes (`2026/12/20/12/part-001.json` — zero-padded!), the engine tracks `last_lex_path` in RocksDB and passes `StartAfter = last_lex_path` (or computes parent prefix lookbacks like `2026/12/20/11/` to catch mildly out-of-order late writes across an hour boundary).
   - **Auto-Detection Heuristic:** On the first few listings, the engine measures whether new keys arrive strictly after the previous max key (with a small bounded lookback window). If random UUID keys (`a1f9/file.json`, `003b/file.json`) are detected, it automatically disables lexical optimization and warns the user to enable Event Notifications.
2. **Hybrid Notification + Backfill Architecture:**
   - **Fast Path (Every Trigger):** Concurrent SQS long-pollers drain `ObjectCreated` events and feed them into RocksDB deduplication.
   - **Healing Path (Async Background Backfill):** Every `backfill_interval` (e.g., 12–24h) — and once on initial stream start — a throttled background **Backfill Scanner** lists the source prefix (using `StartAfter` if lexical, or parallel prefix sharding across `0..f` hex/date sub-prefixes for full scans). Every listed path is checked against RocksDB: 99.99% hit the Bloom filter and are discarded in microseconds; any missed file is injected into the pending queue!

```text
                +-------------------------------+
                |    Cloud Object Store (S3)    |
                +-------+---------------+-------+
                        |               |
         (Fast Path:    |               | (Healing Path: Initial +
          ms latency)   v               |  Every 24h throttled LIST)
             +----------+---------+     |
             | SQS / PubSub Queue |     |
             +----------+---------+     v
                        |     +---------+---------+
                        |     | Async Backfill    |
                        |     | Lister (Sharded)  |
                        |     +---------+---------+
                        |               |
                        +-------+-------+
                                v
                 +--------------+--------------+
                 | RocksDB Seen-File Filter    |
                 | (Bloom Filter -> Drop 99.9% |
                 |  of overlap in < 10 usec)   |
                 +--------------+--------------+
                                | (Strictly New Files Only)
                                v
                      [Pending Batch Queue]
```

---

### Deep Dive 2: RocksDB State Tracking, WAL Checkpointing & End-to-End Exactly-Once

#### The Bottleneck & Failure Scenario
Event queues (SQS, Pub/Sub, Event Grid) explicitly guarantee **at-least-once** delivery; the same `ObjectCreated` notification may be delivered twice immediately, or redelivered after a visibility timeout during a slow GC pause. Worse, the Driver itself can crash at any millisecond between reading SQS, running executors, committing to Delta/Iceberg, and deleting SQS messages. If we delete SQS messages too early, a crash loses files forever (**data loss**). If we delete SQS messages too late without durable state, a crash re-ingests the entire batch (**duplicate rows**). Finally, if we track every file forever in RocksDB, after 5 years (100B files) RocksDB bloats to 12 TB and checkpoint syncs time out.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Move/Delete Source Files After Ingestion** | Stateless; no RocksDB needed. | Destroys raw landing zone (breaks replay & multi-consumer fan-out); S3 rename is copy+delete (slow & non-atomic!). | Never in shared enterprise data lakes. |
| **B. External OLTP DB (Postgres / DynamoDB) per File** | Decoupled from driver disk. | 15K peak files/sec requires expensive provisioned IOPS + network RTT per batch; dual-write coordination with Delta commit. | Low-volume orchestration (<100 files/sec). |
| **C. Embedded RocksDB + Incremental Object-Store Checkpoints + Lakehouse `txn` Log** | >100K local NVMe lookups/sec; prefix compression shrinks paths 5–8x; zero external DB cost; atomic crash replay via WAL + `txn(appId, batchId)`. | Tied to single driver node; requires state TTL bounding and SST compaction tuning. | **Chosen Approach** (Databricks Auto Loader / Flink / Spark standard). |

#### Concrete Mechanics
1. **End-to-End Exactly-Once Commit Protocol (Zero Dual-Write Bugs):**
   Notice the exact ordering of durable writes below—every possible crash point (`C1`–`C4`) recovers cleanly without duplicates or data loss:

```text
Driver / RocksDB         Checkpoint Store (S3)       Lakehouse (_delta_log)
      |                           |                             |
      |-- 1. Poll SQS & Dedup     |                             |
      |   against RocksDB         |                             |
      |                           |                             |
      |-- 2. Write WAL ---------->| offsets/N (file manifest)   |
      |   + Flush RocksDB SST --->| rocksdb/N.zip (incremental) |
      |     [Crash C1: replay N from offsets/N]                 |
      |                           |                             |
      |-- 3. Executors read raw & write Parquet to table dir    |
      |     [Crash C2: orphan Parquet ignored; replay offsets/N]|
      |                           |                             |
      |-- 4. Atomic OCC Commit -------------------------------->| Commit:
      |                           |                             |  add(files)
      |                           |                             |  txn(app,N)
      |     [Crash C3: on reboot, check _delta_log for txn(N)-> |
      |      found! Skip re-exec, jump straight to step 5!]     |
      |                           |                             |
      |-- 5. Write Commit ------->| commits/N                   |
      |     [Crash C4: batch N done; SQS redelivers filtered by |
      |      RocksDB seen_files!]                               |
      |                           |                             |
      |-- 6. DeleteMessageBatch to SQS (release queue messages) |
```

2. **Incremental SSTable Checkpointing:** Rather than uploading the entire 30 GB RocksDB directory on every 10-second micro-batch, RocksDB is an **immutable SSTable LSM-tree**. On each batch, only newly flushed L0/compacted `.sst` files and the tiny `MANIFEST` delta (~1–5 MB) are uploaded to `checkpoint/sources/0/rocksdb/` using a **Checkpoint File Manager** that verifies checksums and garbage-collects superseded SSTs asynchronously.
3. **Bounding RocksDB State Safely (Preventing Infinite Growth):**
   - Maintain a secondary `expiry_index` (`ingest_ts_ms -> path`) and configure `maxFileAge` (default e.g., **14–30 days**, always strictly greater than SQS retention + `backfill_interval`).
   - During background compaction/maintenance, drop entries older than `maxFileAge` from RocksDB AND enforce the same cutoff filter (`file.mtime >= NOW() - maxFileAge`) during any backfill listing so evicted ancient files are never accidentally re-ingested.
4. **Opt-In Overwrites (`allowOverwrites = true`):** By default, key existence alone marks a file seen. When `allowOverwrites` is enabled, RocksDB compares `(etag_hash, file_size, mtime_ms)` against the stored value; if modified, the file is admitted into a new batch (note: this re-ingests the new snapshot downstream, where Lakehouse `MERGE` deduplicates business keys).

---

### Deep Dive 3: Dynamic Schema Inference, Evolution & Rescued Data (`_rescued_data`)

#### The Bottleneck & Failure Scenario
Upstream application teams rarely warn data engineers before deploying a new microservice release. At 2:14 AM, an event producer adds a nested field `device.os_patch_level`, changes `latency_ms` from integer `42` to float `42.7`, and emits a corrupted row where `user_id` is `"UNKNOWN"` instead of `BIGINT`. Meanwhile, another shard drops a truncated `.json.gz` file. In a rigid ETL pipeline, either the job crashes until morning (breaching SLA) or the parser silently sets `user_id = NULL` and drops `device.os_patch_level` (corrupting analytics forever).

#### Trade-Off Matrix
| Schema Evolution Mode | Behavior on New Column / Type Mismatch | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. `failOnNewColumns`** | Immediately halts stream with `UnknownFieldException`. | Strict governance; zero surprise columns in Silver/Gold tables. | Pages on-call on every harmless upstream field addition. | Regulated financial / PII-controlled tables. |
| **B. `rescue`** | Never alters table schema; routes ALL unknown columns & type mismatches into `_rescued_data` JSON string. | Zero stream restarts; table schema stays 100% stable; zero data loss. | Downstream consumers must parse JSON if they want new columns later. | High-churn raw/Bronze tables with strict uptime SLAs. |
| **C. `addNewColumns` + `_rescued_data`** | Evolves schema in `_schemas/` + target table for additive columns; routes type mismatches & corrupt rows to `_rescued_data`. | Automatic forward evolution + zero silent data loss; pairs cleanly with workflow auto-restart. | Requires brief micro-batch boundary restart/re-plan when schema changes; wide sparse tables if keys are dynamic maps. | **Chosen Default for Bronze Lakehouse Ingestion.** |

#### Concrete Mechanics
1. **Bootstrap Schema Inference & Hints:** On first launch (if `_schemas/` is empty), the engine samples the first `N` bytes or files (e.g., 50 GB or 1,000 files, configurable) in parallel across executors, merges inferred `StructType`s (widening `INT -> BIGINT -> DOUBLE`, preserving map-like dynamic keys if `inferColumnTypes` detects high cardinality), applies user-supplied **Schema Hints** (e.g., pinning `zip_code STRING` so `"02138"` isn't inferred as `INT`), and commits immutable `_schemas/00000.json`.
2. **Runtime Schema Drift & Coordinated Restart Flow:**
   During execution, executors compare every incoming JSON/CSV/Parquet record against the pinned batch schema `vK`:
   - **Additive New Column (`device.os_patch_level`):** In `addNewColumns` mode, the executor does **not** silently drop it. It signals a **Schema Change Exception** back to the Driver with the merged new schema `vK+1`, persists `_schemas/0000(K+1).json` atomically, and cleanly fails the current batch *before* Lakehouse commit. The workflow orchestrator (or built-in stream supervisor) immediately restarts the stream with `vK+1`, executes `ALTER TABLE ADD COLUMNS` inside the Delta/Iceberg commit, and replays `offsets/N` seamlessly!
   - **Incompatible Type (`user_id: "UNKNOWN"` for `BIGINT`) or Corrupt Row:** Never crashes the stream! The executor sets `user_id = NULL` in the typed column and writes a structured JSON entry into `_rescued_data`:
     ```json
     {"user_id": "UNKNOWN", "_file_path": "s3://acme-raw/dt=2026-12-20/part-841.json.gz"}
     ```
   - **Truncated / Unreadable File (Corrupt GZIP header):** Caught at the reader boundary; instead of poisoning the entire 5,000-file batch, the bad record/file metadata is routed to `badRecordsPath` (a dead-letter S3 prefix) and emits a high-severity metric alert.

```text
Incoming Raw Record (JSON / CSV / Parquet)
                   |
                   v
    +--------------+--------------+
    | Parse & Validate vs Schema  |
    | (Pinned Version vK)         |
    +---+----------+----------+---+
        |          |          |
 (Valid)|  (New Col|in        | (Type Mismatch, Case Conflict,
        |   addNew)|          |  or Malformed Record)
        v          v          v
   [Typed      [Persist     [Set typed col = NULL +
    Parquet     _schemas/    Append JSON to _rescued_data:
    Columns]    vK+1 ->      {"bad_col": raw, "_file_path": ...}]
                Restart &             |
                Replay N]             v
        |                     [Typed Parquet Row
        +------------+         + _rescued_data Col]
                     |                |
                     +-------+--------+
                             v
              [Commit to Delta / Iceberg Table]
              (Zero Silent Data Loss Guaranteed!)
```

---

### Deep Dive 4: Small-File Bin-Packing, Large-File Splitting & Backpressure

#### The Bottleneck & Failure Scenario
Object store workloads exhibit extreme **file size skew**. Consider two failure modes occurring in the same stream:
1. **The Small-File Tsunami:** 500,000 IoT devices flush 5 KB JSON files during a morning spike. Scheduling 1 Spark/compute task per file creates 500,000 tasks -> Driver scheduler OOMs, executors spend 98% of time on HTTP TLS handshakes and task serialization, and the Lakehouse table explodes with 500,000 tiny 2 KB Parquet files ("small file problem").
2. **The Whale File / Backlog Avalanche:** A partner drops a 40 GB backlog (or a single 10 GB uncompressed CSV) into S3. An unbounded micro-batch tries to ingest all 40 GB at once, blowing executor memory, starving sibling tenants, and missing SLA checkpoints for 45 minutes.

#### Trade-Off Matrix (Micro-Batch Sizing & File Packaging)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Unbounded Trigger (Ingest All Available Files)** | Simplest planner logic. | OOMs on burst/backfill; massive checkpoint intervals; unpredictable latency. | Never in production. |
| **B. Fixed File-Count Cap Only (`maxFilesPerTrigger=1000`)** | Predictable driver memory per batch. | Breaks on bimodal sizes: 1,000 × 5 KB = 5 MB (under-utilized cluster + tiny Parquet outputs); 1,000 × 100 MB = 100 GB (OOM!). | Homogeneous file sizes only. |
| **C. Dual-Bound Rate Limiter (`maxFiles` + `maxBytes`) + FFD Bin-Packing + Adaptive Output Coalesce** | Smooths bursts into steady predictable batches; packs tiny files into full 128 MB tasks; splits huge splittable files; writes 128–256 MB Parquet files. | Needs soft-limit exception when 1 single file exceeds `maxBytesPerTrigger`. | **Chosen Approach.** |

#### Concrete Mechanics
1. **Dual-Bound Backpressure (`maxFilesPerTrigger` & `maxBytesPerTrigger`):**
   - The Micro-Batch Planner pulls from the pending file queue until **either** `file_count >= maxFilesPerTrigger` (e.g., 5,000) **or** `total_bytes >= maxBytesPerTrigger` (e.g., 10 GB).
   - **Soft-Limit Rule for Giant Files:** Always admit at least **1 file** per batch even if that single file is 15 GB (> 10 GB `maxBytesPerTrigger`), preventing permanent head-of-line deadlock.
   - **Adaptive Scaling Signal:** Expose `backlog_bytes_estimate` (from SQS `ApproximateNumberOfMessages` × rolling avg file size) to the cluster autoscaler so executor count scales out smoothly during bursts and scales back down at night.
2. **First-Fit Decreasing (FFD) Bin-Packing + Byte-Range Splitting:**
   - **Small files (`< 128 MB`):** Sort pending files by descending size and bin-pack them into logical **File Partitions** targeting `target_partition_bytes = 128 MB` (adding an `openCostInBytes = 4 MB` virtual penalty per file so a single task doesn't get stuck doing 25,000 sequential S3 GETs!). Inside each executor task, use an **async prefetch HTTP pool** (8–16 concurrent S3 GETs) to hide S3 first-byte latency (~20–50ms).
   - **Large splittable files (Parquet, Avro, uncompressed JSONL/CSV, BZIP2):** Slice into independent 128 MB byte-range splits (`Range: bytes=0-134217727`), scanning to the next newline/row-group boundary so 100 executors parallelize one 10 GB file effortlessly.
3. **Output Compaction (Defeating the Small-File Problem):**
   - On write, compute `num_output_files = MAX(1, CEIL(estimated_parquet_bytes / 128 MB))` and coalesce partitions locally (avoiding full shuffles unless partitioning by high-cardinality columns) so a 10 GB raw JSON batch (~2.5 GB Parquet) emits **~16–20 clean Parquet files** instead of 5,000 tiny ones.
   - Pair with asynchronous background **Auto-Compaction (`OPTIMIZE`)** on the Lakehouse table for low-volume trickle periods (e.g., 3 AM when only 5 MB arrives per minute).

```text
Pending Queue: [5,000 x 50KB JSON] + [1 x 512MB CSV]  (Total: ~762 MB)
                        |
                        v
        +---------------+---------------+
        |  Micro-Batch Planner          |
        |  (maxFiles=5K, maxBytes=10GB) |
        +-------+---------------+-------+
                |               |
   (Small Files)|               | (Splittable Large File)
   FFD Bin-Pack |               | Byte-Range Split (4 x 128MB)
   (4MB openCost|               |
    penalty/file)               |
                v               v
   [Task 1..4: ~1,250    [Task 5..8: 128MB
    JSONs + Async GET]    CSV Range Splits]
                \               /
                 +------+------+
                        v
        [Coalesce & Write Parquet Output]
        --> 2 x 128 MB Clean Parquet Files
            (2,500x File Count Reduction!)
```

---

### Deep Dive 5: Cloud Storage Quirks, Partial Uploads & Multi-Cloud Abstraction

#### The Bottleneck & Failure Scenario
Cloud object stores are *not* POSIX filesystems, and subtle cloud-specific edge cases routinely corrupt naive ingestion engines:
1. **S3 Prefix Throttling (`503 SlowDown`):** S3 allows 5,500 GET/HEAD and 3,500 PUT/LIST requests/sec *per partitioned prefix*. When 200 executors simultaneously fetch 50,000 tiny files under a single hot prefix (`s3://bucket/incoming/`), S3 hammers the cluster with `503 SlowDown` errors.
2. **Zero-Byte Directory Markers & Temporary Staging Files:** Hadoop/Spark writers, SFTP gateways, and ADLS Gen2 HNS emit `0-byte` folder markers (`dt=2026-12-20/`), `_SUCCESS` files, and temporary `.tmp` / `_temporary/` objects before renaming them. Ingesting partial or marker objects produces corrupt rows or empty schema inference failures.
3. **Eventual Visibility / Multipart Upload Race & Cross-Cloud Differences:** On S3/GCS, a multipart upload becomes atomically visible only on `CompleteMultipartUpload` (which fires `ObjectCreated:CompleteMultipartUpload`), **except** on ADLS Gen2 with Hierarchical Namespace (HNS) where `FlushWithClose` vs. `RenameFile` emit different Event Grid event types (`BlobCreated` vs. `BlobRenamed`). Missing `BlobRenamed` drops 100% of files written via atomic write-then-rename!

#### Trade-Off Matrix (Notification Provisioning)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fully Managed Auto-Provisioning** | Zero-touch UX: engine auto-creates SNS/SQS/EventGrid/PubSub & bucket rules via API. | Requires elevated IAM permissions (`s3:PutBucketNotification`, `sqs:CreateQueue`) often blocked by enterprise SecOps. | Self-service teams & rapid onboarding. |
| **B. Bring-Your-Own Queue (BYO SQS/PubSub/EventGrid)** | Strict least-privilege IAM (compute only needs `sqs:ReceiveMessage/DeleteMessage`); works with Terraform/IaC and fan-out EventBridge routing. | Customer ops must configure bucket -> queue wiring manually. | **Enterprise Production (Regulated / Multi-Tenant).** |

*Chosen Design:* Support **both** behind a unified `CloudNotificationAdapter` interface, defaulting to **BYO Queue** in locked-down enterprise workspaces and **Managed Auto-Provisioning** in standard workspaces.

#### Concrete Mechanics
1. **Strict Cloud Event Filtering:** Ignore `0-byte` directory markers (keys ending in `/`), ignore configurable glob patterns (`_temporary/**`, `*.tmp`, `_SUCCESS`), and subscribe explicitly to terminal events per cloud:
   - **AWS S3:** `s3:ObjectCreated:Put`, `CompleteMultipartUpload`, `Copy` (optionally routed via **EventBridge** to support >100 notification rules per bucket!).
   - **Azure ADLS Gen2 (HNS):** Subscribe to **both** `Microsoft.Storage.BlobCreated` (only when `contentLength > 0` or `FlushWithClose`) **and** `Microsoft.Storage.BlobRenamed` (tracking `destinationUrl`).
   - **GCP GCS:** `OBJECT_FINALIZE` via Pub/Sub.
2. **S3 `503 SlowDown` Mitigation:** Implement adaptive AIMD (Additive Increase / Multiplicative Decrease) concurrency control per cloud prefix on executors, exponential backoff with full jitter on `503`, and automatic HTTP/2 connection pooling + DNS round-robin across S3 IP endpoints (avoiding sticky single-IP connection pools).
3. **Glacier / Cold Tier Protection:** Inspect storage class metadata (`GLACIER`, `DEEP_ARCHIVE`, `ARCHIVE`); skip or route archived objects to a warning metric instead of hanging executors on `InvalidObjectState` exceptions.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Driver Crash / Spot Preemption Mid-Batch** | Duplicate data or lost files; RocksDB local NVMe wiped. | Replacement driver restores RocksDB from `checkpoint/sources/0/rocksdb/`, reconciles `offsets/N` against Lakehouse `txn(appId, N)`, replays or skips idempotently (`RPO = 0`, `RTO < 2 min`). |
| **Stream Paused > 14 Days (SQS Retention Expiry)** | Millions of events silently dropped from SQS queue. | **Hybrid Backfill** triggers automatically on restart whenever `NOW() - last_commit_ts > queue_retention_window`, listing the source prefix and healing every expired notification via RocksDB diff. |
| **Upstream Schema Drift + Corrupt Poison-Pill File** | Infinite crash loop blocking all fresh data behind one bad file. | Additive columns auto-evolve via `_schemas/vK+1` + clean restart; type mismatches land in `_rescued_data`; unreadable/truncated files route to `badRecordsPath` DLQ with P2 alert so the stream keeps advancing. |
| **S3 `503 SlowDown` / Cloud Throttling Storm** | Cascading task retries, micro-batch timeouts, cluster thrashing. | Per-prefix AIMD concurrency throttling, exponential backoff + jitter, `openCostInBytes` bin-packing, and reducing `maxFilesPerTrigger` dynamically under sustained 503s. |
| **Delta / Iceberg Optimistic Concurrency Conflict** | Concurrent `OPTIMIZE` / `MERGE` job fails ingestion commit. | Lakehouse OCC automatically retries metadata-only conflicts (append-only `AddFile` commits rarely conflict with compaction when isolation level is `WriteSerializable`). |
| **RocksDB Compaction Lag / Driver Disk Full** | Discovery stalls; OOM or `ENOSPC` crashes driver. | Enforce `maxFileAge` TTL eviction via `expiry_index`, cap RocksDB write-buffer memory, alert at 75% local NVMe utilization, and separate ephemeral shuffle disk from RocksDB state volume. |

### Resiliency Patterns
- **Poison-Pill Quarantine:** Never let a single malformed 10 KB file halt a 50 TB/day pipeline. Bound per-file parse retries, isolate corrupted files to `badRecordsPath` (storing `path`, `reason`, `batch_id`, `timestamp`), and provide a one-command replay CLI once fixed.
- **Bulkhead Isolation Across Streams:** Run critical SLA streams (e.g., Fraud/Payments CDC) on dedicated compute pools and dedicated SQS queues so a 50M-file IoT backfill spike on a Bronze logging stream never starves high-priority pipelines.
- **Graceful Shutdown & Checkpoint Drain:** On SIGTERM / rolling upgrade, stop polling SQS, finish committing the current in-flight micro-batch, flush RocksDB SST deltas, and exit cleanly—cutting restart RTO from ~2 min to < 15 seconds.

### Observability, Security & Governance
- **Golden SLIs & Alerts:**
  - *Freshness:* `end_to_end_latency_p99` (`lakehouse_commit_ts - s3_object_created_ts`), `discovery_lag_ms`, and SQS `ApproximateAgeOfOldestMessage`.
  - *Throughput & Backpressure:* `backlog_files_estimate`, `backlog_bytes_estimate`, `batch_duration_ms / trigger_interval_ms` (alert if > 0.8 sustained = falling behind!).
  - *Data Quality:* `rescued_rows_ratio` (page if sudden jump > 1% signals upstream schema breakage), `bad_records_count`, and `schema_evolution_events`.
  - *State Health:* `rocksdb_tracked_keys`, `rocksdb_checkpoint_upload_ms`, and `s3_503_error_rate`.
- **Security & Compliance:** Enforce VPC PrivateLink / Private Service Connect so raw data never traverses the public internet; support Customer-Managed Encryption Keys (KMS/CMEK) on source buckets, SQS queues, checkpoints, and target Lakehouse tables; attach `_metadata.file_path`, `_metadata.file_modification_time`, and `_batch_id` lineage columns for full GDPR/audit traceability.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if an upstream ETL job overwrites an existing file path in-place with corrected data?**
> By default, `allowOverwrites = false` ignores redelivered paths already in RocksDB (protecting against duplicate ingestion from SQS redeliveries or backfills). When a user explicitly enables `allowOverwrites = true`, RocksDB stores `(etag_hash, size, mtime_ms)` alongside the path; if the new `ObjectCreated` event carries a different ETag/mtime, the engine ingests the updated file into a new batch. Because Auto-Loader appends to a Bronze table, downstream Silver tables must apply a `MERGE INTO` / deduplication window keyed by `(business_pk, _metadata.file_modification_time DESC)` to reflect the overwrite cleanly.

**Q2: How do you onboard a legacy bucket with 2 billion historical files without OOM-ing the driver or starving live real-time arrivals?**
> Never hold 2 billion paths in memory or queue them all in one batch. First, attach the live Event Notification queue immediately so new files stream in cleanly. Second, run the **Initial Backfill Scanner** asynchronously using parallel prefix partitioning (`0..f` or date sub-prefixes) with strict **backpressure** tied to a bounded RocksDB-backed pending queue (e.g., pause listing whenever pending queue > 500K files). Third, optionally split into two priority lanes (or two initial streams merging into one Lakehouse table): a **Live Stream** keeping `< 60s` SLA for today's data, and a throttled **Historical Backfill Stream** draining older date partitions using high `maxBytesPerTrigger` on spot instances.

**Q3: What happens if our ingestion cluster is down for 16 days and AWS SQS's 14-day message retention expires?**
> Pure Event Notification mode would permanently lose the 2-day gap of expired notifications. Our **Hybrid Mode** detects that `NOW() - last_committed_batch_ts > sqs_retention` (or simply on its regular `backfill_interval`), triggers a bounded **Incremental / Date-Scoped Backfill Listing** (`mtime >= last_committed_ts - safety_margin`), filters every discovered path against RocksDB (dropping anything already ingested before the outage), and seamlessly ingests every missed file with zero manual intervention.

**Q4: Why build an object-store File Auto-Loader at all instead of forcing every producer to publish directly to Kafka or Kinesis?**
> Two reasons: **cost and organizational boundaries**. Cloud object storage is ~10–20x cheaper per GB than Kafka brokers, supports arbitrarily large payloads (100 MB Parquet / 2 GB partner batch dumps—Kafka chokes past ~1–10 MB per message), and is the universal drop-zone for third-party vendors, SFTP bridges, database bulk exports, and legacy apps that cannot run Kafka producers. Auto-Loader gives batch-oriented object stores Kafka-like continuous streaming semantics without forcing hundreds of upstream teams to rewrite their producers.

**Q5: How do you prevent a single 10 GB non-splittable `.json.gz` file from OOM-ing an executor and stalling the entire stream?**
> Standard GZIP is non-splittable (must be decompressed sequentially from byte 0), so one executor must stream it—never buffer the whole decompressed file in RAM! We enforce **streaming record-by-record parsing** (iterating 64 KB decompression buffers into fixed-size columnar Arrow/Parquet row-group batches of ~128 MB and flushing immediately to disk/S3), keeping executor memory O(1) (~256 MB) regardless of file size. In parallel, the Micro-Batch Planner isolates giant non-splittable files into dedicated solo tasks (never bin-packed with 500 other files) and emits a `non_splittable_large_file` warning metric advising upstream teams to switch to Parquet, Zstd-framed chunks, or smaller GZIP shards.

**Q6: How do you guarantee strict file ingestion ordering (e.g., ordered CDC dumps `001.parquet`, `002.parquet`) when S3 notifications arrive out of order?**
> Cloud event notifications (`S3 -> SQS`) provide **zero ordering guarantees**, and FIFO SQS caps throughput at 300–3,000 TPS (insufficient at 15K files/sec). Instead of relying on transport order, decouple **ingestion order** from **logical event order**: ingest files into the Bronze table as fast as they arrive while tagging every row with `_metadata.file_path` (or embedded CDC `lsn` / `commit_ts`), and let the downstream Silver layer apply watermarked ordering or `MERGE INTO` using the monotonic sequence/LSN key. If strict file-level sequential processing is non-negotiable for a small stream, switch to **Lexical Directory Listing** with `maxFilesPerTrigger = 1` (accepting lower throughput).

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Control Plane** (Stream Config, Queue Provisioner, Schema Registry) from **Data Plane** (Driver Coordinator + Stateless Executor Fleet). |
| **File Discovery** | **Hybrid Mode:** Fast path via `S3->SQS / GCS->PubSub / ADLS->EventGrid` (sub-second) + periodic **Async Backfill Listing** (heals missed/expired events); **Incremental Lexical Listing** (`startAfter`) if queues are disallowed. |
| **State & Dedup** | **Embedded RocksDB** on local NVMe (prefix-compressed paths + Bloom filters) with incremental SST checkpoints to object storage + `maxFileAge` TTL eviction via `expiry_index`. |
| **Exactly-Once** | Atomic 2-stage commit: write WAL (`offsets/N`) + RocksDB SST -> execute -> Lakehouse OCC commit with `txn(appId, N)` -> write `commits/N` -> `DeleteMessageBatch` on SQS. |
| **Schema Evolution** | Sample & infer initial schema to immutable `_schemas/vK.json`; `addNewColumns` evolves via clean restart/replay; type mismatches & bad fields route to **`_rescued_data`** JSON (zero data loss); corrupt files route to `badRecordsPath`. |
| **Small Files & Skew** | Dual backpressure (`maxFilesPerTrigger` + `maxBytesPerTrigger` with single-file soft override), **FFD Bin-Packing** (with `openCostInBytes` + async S3 GETs), byte-range splitting for splittable formats, and output coalescing to **128–256 MB Parquet**. |
| **Cloud Quirks** | Handle ADLS `BlobRenamed`, ignore `0-byte` markers & `.tmp`, AIMD per-prefix throttling for S3 `503 SlowDown`, skip Glacier/Archive objects, support both Managed & BYO queues. |
| **Key SLIs** | `end_to_end_latency_p99`, `backlog_bytes_estimate`, `batch_duration / trigger_interval`, `rescued_rows_ratio`, `rocksdb_tracked_keys`, and `s3_503_error_rate`. |
