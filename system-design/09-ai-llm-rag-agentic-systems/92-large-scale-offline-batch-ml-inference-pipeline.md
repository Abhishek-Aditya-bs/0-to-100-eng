# Design a Large-Scale Offline Batch ML Inference Pipeline with Progress-Aware Retries

> **Target Context:** ML Batch Infrastructure (Google, Databricks, Amazon, Meta)

---

## 1. Problem Overview & Core Architectural Tension

A Large-Scale Offline Batch ML Inference Pipeline executes heavy neural models (LLMs, multimodal encoders, embedding models, ranking networks) over billions of rows stored in cloud data lakes (Apache Iceberg / Delta Lake / Parquet) and writes enriched predictions back to production tables within strict SLA windows (e.g., 24 hours). Unlike real-time online serving that optimizes for `< 50ms` tail latency per request, offline batch inference optimizes for **maximum throughput per dollar**—running across 1,000+ elastic Spot or harvested idle GPUs to keep unit economics viable at billion-row scale.

Three core architectural tensions make this system notoriously hard at scale:

1. **Expensive GPU Saturation vs. Storage/CPU I/O Starvation:** Spot and on-demand GPUs dominate the bill, yet tightly coupling S3 Parquet reads, image decoding, JSON parsing, and CPU tokenization into the same worker loop leaves GPUs idling at 15–35% utilization while waiting on CPU and network I/O.
2. **60–75% Spot Savings vs. Catastrophic Recompute Waste on Preemption:** Running 1,000 GPUs on Spot cuts a $40K job down to ~$13K, but cloud providers can reclaim Spot nodes with 30–120 seconds of warning. Without fine-grained, progress-aware checkpointing, a single preemption or driver crash at 92% completion restarts the job from 0%, burning `$10K+` in wasted compute and blowing the 24-hour SLA.
3. **Throughput-Optimal Packing vs. Variable-Length Skew, Poison Pills & Atomic Visibility:** Large dynamic batches saturate GPU tensor cores, yet mixing a 16K-token outlier with sixty-three 128-token rows wastes >90% of FLOPs on padding, and a single malformed/huge input can trigger CUDA OOM across an entire worker pool. Meanwhile, partial Parquet files written by 1,000 concurrent workers must never leak into production tables until all data passes quality gates and swaps atomically.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Declarative Batch Job Orchestration:** Submit batch inference jobs specifying a pinned input table snapshot (Iceberg/Delta/Parquet), immutable model artifact + runtime digest, output table, SLA deadline, and cost budget cap.
2. **Heterogeneous Pipelined Execution:** Decouple CPU data-loading, decoding, and tokenization from GPU forward-pass inference so both pools scale independently with bounded backpressure.
3. **Progress-Aware Checkpointing & Resumable Retries:** Track execution at fine-grained deterministic micro-batch chunks so preempted workers or paused jobs resume from exact uncommitted work with zero duplicate rows.
4. **Dynamic Batching, Length Bucketing & Poison-Pill Isolation:** Pack variable-length inputs efficiently to minimize padding waste and isolate malformed or OOM-inducing rows into a Dead-Letter Queue (DLQ) without aborting the job.
5. **Opportunistic Spot & Off-Peak GPU Harvesting:** Execute primarily on Spot GPU pools and idle overnight online-serving GPUs, with graceful preemption hooks and automatic On-Demand SLA fallback.
6. **Pre-Commit Shadow Evaluation, Drift Gates & Atomic Table Swap:** Validate row completeness, output schema, statistical drift, and golden shadow accuracy on an isolated staging branch before atomically publishing to production.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **1B+ rows / 100 TB** Parquet/Iceberg input per job; **1,000+ Spot GPU workers** and **4,000–6,000 CPU preprocessing cores**. |
| **GPU Utilization** | **> 85% sustained GPU utilization** (SM duty cycle / active compute), with `< 5%` recompute overhead under 15%/hr Spot churn. |
| **SLA & Latency** | **< 24 hours** end-to-end SLA (target **8–10 hours nominal** to leave 14h headroom for Spot capacity dips and QA gates). |
| **Correctness & Semantics** | **Exactly-once logical table output** (at-least-once chunk execution + idempotent deterministic paths + atomic Iceberg/Delta swap); zero dirty partial reads. |
| **Fault Tolerance** | Survive **10–20%/hr Spot preemption churn**, head-node loss, and up to **0.1% poison-pill rows** without manual intervention or job abort. |
| **Governance & Security** | Full ML lineage (input snapshot ID + model SHA256 + container digest); strict per-tenant GPU quotas & budget caps; KMS encryption + PII redaction pre-inference. |

### Out of Scope
- Real-time low-latency online inference serving (`< 50ms` p99)—though we **harvest** idle off-peak capacity from online serving GPU clusters.
- Distributed model training, gradient synchronization, or RLHF fine-tuning.
- Building a general-purpose SQL query engine (we integrate natively with open lakehouse formats like Apache Iceberg and Delta Lake).

---

## 3. Back-of-the-Envelope Estimations

Consider a flagship daily offline workload at **Amazon / Meta / Databricks** scale: running an **8B-parameter LLM or multimodal encoder** over **1 billion rows (100 TB Parquet/Iceberg input)**—such as nightly catalog enrichment, document summarization, or embedding refresh—inside a **24-hour SLA**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Input Dataset Size** | 1B rows × ~100 KB avg Parquet/multimodal row | **100 TB input** |
| **Output Dataset Size** | 1B rows × ~6 KB (1536-d FP16 vec + JSON + meta) | **~6 TB Parquet output** |
| **Target Nominal Runtime** | 10 hrs inside 24-hr SLA (14-hr safety buffer) | **36,000 seconds** |
| **Required Throughput** | 10^9 rows / 36,000 s | **~27,800 rows / sec** |
| **GPU Fleet Sizing** | ~28 rows/sec per A100/H100 (vLLM FP8, ~350 tok) | **~1,000 Spot GPUs** |
| **CPU Preprocess Fleet** | 4–6 CPU cores per GPU for Parquet/decode/tok | **~5,000 CPU cores** |
| **S3 Read Bandwidth** | 100 TB / 36,000 s avg (3–4x cold-start burst) | **2.8 GB/s avg, 12 GB/s pk** |
| **Chunk Granularity** | 10,000 rows/chunk (~1 GB in, ~60 MB Parquet out) | **100,000 chunks total** |
| **GPU Work per Chunk** | 10,000 rows / 28 rows/s (sub-ckpts every ~70s) | **~6 min / chunk** |
| **Control Plane DB Size** | 100,000 chunks × 500 B metadata per active job | **~50 MB / job (tiny)** |
| **Checkpoint Write QPS** | 100,000 commits / 36,000 s + heartbeats (1K/30s) | **~36 QPS avg, ~200 QPS pk** |
| **Cost: On-Demand vs Spot** | 1K GPUs × 10h: $4.00/hr OD vs $1.30/hr Spot | **$40K OD -> $13K Spot** |
| **Naive Restart Penalty** | Preemption at 92% progress w/o progress retries | **~$11,960 wasted / fail** |

### Architectural Implications
- **100,000 Chunks Is the Goldilocks Granularity:** Chunking 100 TB into **100,000 chunks (~1 GB input / ~60 MB output each)** keeps Control Plane metadata at just **50 MB** and commit QPS under **200 QPS** (effortless for PostgreSQL), outputs Iceberg-friendly `~60–128 MB` Parquet files (avoiding S3 small-file metadata explosion), and bounds maximum preemption loss to a few minutes (`< $0.15` per preemption).
- **Decoupled CPU/GPU Sizing Saves Millions:** If 1,000 GPUs sit idle 60% of the time waiting on Parquet decompression and tokenization, we need 2,500 GPUs (`+$19.5K/run`) to meet the 10-hour window. Adding 5,000 cheap Spot CPU cores (~$0.015/core-hr = `$750/run`) to keep GPUs above **85% utilization** delivers a **25x ROI**.
- **Model Weight Distribution Needs P2P/Local Caching:** Spawning 1,000 GPU workers simultaneously that each pull a 16 GB FP8 checkpoint directly from S3 triggers a **16 TB read spike** (`> 250 GB/s` burst) and `503 SlowDown` throttling—requiring local NVMe caching, regional S3 Express / GCS Rapid tiers, or P2P distribution (Dragonfly / Kraken).

---

## 4. Core Entities & Data Model

The system strictly separates a **strongly consistent Control Plane** (job specs, content-addressed manifests, fenced chunk leases, quality gate verdicts) from a **high-throughput immutable Data Plane** (S3/GCS object storage backed by Apache Iceberg / Delta Lake).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Job Specs, Chunk Manifests, Leases, Quality Verdicts** | **PostgreSQL (Multi-AZ)** (or CockroachDB / Spanner) | ACID compare-and-swap (`CAS`) on chunk lease epochs; `FOR UPDATE SKIP LOCKED` for fast, contention-free chunk claiming; tiny footprint (~50 MB/job). |
| **Input & Output Lakehouse Tables** | **S3 / GCS + Apache Iceberg (Parquet)** | Immutable snapshot pinning (`snapshot_id`), zero-copy Write-Audit-Publish (WAP) branching, instant atomic table swap & rollback, columnar pushdown. |
| **In-Flight Preprocessing Buffer** | **Ray Object Store (Plasma Shared RAM) / Arrow IPC** | Zero-copy columnar tensor/token transfer between CPU actors and GPU actors without bouncing terabytes of intermediate files through S3. |
| **DLQ & Shadow Eval Artifacts** | **Iceberg DLQ Table + Object Store** | Preserves exact failed `row_pk`, error class, and input pointer for offline debugging and targeted replay without bloating Postgres. |

### Concrete Schema Outline (Control Plane PostgreSQL)

```sql
-- 1. Batch Inference Jobs (Immutable run config + budget/SLA guardrails)
CREATE TABLE inference_jobs (
  job_id              UUID         PRIMARY KEY,
  tenant_id           VARCHAR(64)  NOT NULL,
  idempotency_key     VARCHAR(128) NOT NULL,
  input_table_uri     TEXT         NOT NULL,
  input_snapshot_id   BIGINT       NOT NULL, -- Pinned Iceberg snapshot!
  model_artifact_uri  TEXT         NOT NULL,
  model_sha256        CHAR(64)     NOT NULL, -- Content-addressed weights
  runtime_digest      VARCHAR(128) NOT NULL, -- vLLM / TensorRT image SHA
  config_hash         CHAR(64)     NOT NULL, -- Prompt/temp/schema hash
  output_table_uri    TEXT         NOT NULL,
  wap_branch_name     VARCHAR(128) NOT NULL, -- Isolated Iceberg branch
  status              VARCHAR(24)  NOT NULL, -- PLANNING|RUNNING|AUDITING|
                                             -- COMMITTED|HOLD|FAILED
  sla_deadline_at     TIMESTAMPTZ  NOT NULL,
  budget_usd_cap      NUMERIC(10,2) NOT NULL,
  max_dlq_ratio       DOUBLE PRECISION NOT NULL DEFAULT 0.001,
  created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  UNIQUE (tenant_id, idempotency_key)
);

-- 2. Content-Addressed Input Partition Manifest & Fenced Chunk Leases
CREATE TABLE job_chunks (
  job_id              UUID         NOT NULL REFERENCES inference_jobs,
  chunk_id            CHAR(64)     NOT NULL, -- SHA256(spec||file||rg_range)
  input_file_uri      TEXT         NOT NULL,
  row_group_start     INT          NOT NULL,
  row_group_end       INT          NOT NULL,
  length_bucket_hint  SMALLINT     NOT NULL, -- P90 seq-len bucket for pack
  rows_total          INT          NOT NULL,
  -- Progress-aware checkpointing & fencing state:
  status              VARCHAR(20)  NOT NULL, -- PENDING|LEASED|COMMITTED|
                                             -- DLQ_PARTIAL|FAILED
  lease_owner         VARCHAR(128),          -- Worker pod/actor ID
  lease_epoch         BIGINT       NOT NULL DEFAULT 0, -- Fencing token!
  lease_expires_at    TIMESTAMPTZ,
  checkpoint_offset   INT          NOT NULL DEFAULT 0, -- Sub-chunk watermark
  staged_output_uris  JSONB        NOT NULL DEFAULT '[]', -- Part Parquet URIs
  rows_succeeded      INT          NOT NULL DEFAULT 0,
  rows_dlq            INT          NOT NULL DEFAULT 0,
  attempt_count       SMALLINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (job_id, chunk_id)
);
CREATE INDEX idx_chunks_claimable
  ON job_chunks (job_id, status, length_bucket_hint, lease_expires_at)
  WHERE status IN ('PENDING', 'LEASED');

-- 3. Quality Gate & Shadow Evaluation Audit Report
CREATE TABLE quality_gate_reports (
  job_id              UUID         PRIMARY KEY REFERENCES inference_jobs,
  rows_input          BIGINT       NOT NULL,
  rows_output         BIGINT       NOT NULL,
  rows_dlq            BIGINT       NOT NULL,
  schema_valid        BOOLEAN      NOT NULL,
  nan_inf_count       BIGINT       NOT NULL,
  psi_drift_score     DOUBLE PRECISION NOT NULL,
  shadow_eval_score   DOUBLE PRECISION NOT NULL,
  verdict             VARCHAR(16)  NOT NULL, -- PASS | BLOCK_HOLD
  evaluated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
```

### Deterministic Staged S3 Layout (Zero Collisions Across Retries)
```text
s3://ml-lake/staging/{job_id}/{chunk_id}/epoch_{lease_epoch}/
  ├── part_00000_04999.parquet   # Flushed on 2-min preemption checkpoint
  └── part_05000_09999.parquet   # Resumed & completed by next worker
s3://ml-lake/dlq/{job_id}/{chunk_id}/epoch_{lease_epoch}/dlq.parquet
```
Because every staged path embeds `(job_id, chunk_id, lease_epoch, row_offset_range)`, two workers can never overwrite each other's files, and only URIs recorded in committed `job_chunks` rows enter the final Iceberg snapshot.

---

## 5. API & System Interface Contract

All Control Plane APIs use OAuth2/mTLS with `X-Tenant-Id` quota enforcement; mutating endpoints require an `Idempotency-Key`.

### 1. Submit Batch Inference Job
```http
POST /v1/batch-jobs
Idempotency-Key: job_catalog_emb_2026_12_24
X-Tenant-Id: search_ranking_prod
```
```json
{
  "input_table": "iceberg://prod.catalog_items",
  "input_snapshot_id": 884920194821,
  "model_uri": "s3://models/llama3-8b-fp8/v4.2",
  "model_sha256": "e3b0c44298fc1c149afbf4c8996fb924...",
  "output_table": "iceberg://prod.catalog_embeddings",
  "priority": "SLA_24H",
  "sla_deadline_at": "2026-12-25T04:00:00Z",
  "budget_usd_cap": 18000.00,
  "quality_gate": {
    "max_dlq_ratio": 0.001,
    "max_psi_drift": 0.15,
    "golden_eval_dataset": "iceberg://eval.catalog_golden_10k",
    "min_shadow_cosine_sim": 0.96
  }
}
```
**Response (`202 Accepted`):** Returns `job_id`, `status: "PLANNING"`, and `wap_branch_name: "wap_job_92a8f"`.

### 2. Query Job Progress & Efficiency Telemetry
```http
GET /v1/batch-jobs/{job_id}
```
```json
{
  "job_id": "92a8f1c0-...",
  "status": "RUNNING",
  "progress": {
    "chunks_total": 100000,
    "chunks_committed": 74210,
    "chunks_leased": 1000,
    "rows_succeeded": 742081900,
    "rows_dlq": 18100
  },
  "efficiency": {
    "gpu_sm_utilization_pct": 88.4,
    "recompute_waste_pct": 1.3,
    "spot_gpu_count": 820,
    "harvested_online_gpu_count": 180,
    "on_demand_gpu_count": 0,
    "cost_accrued_usd": 9640.50,
    "eta_utc": "2026-12-24T13:52:00Z"
  }
}
```

### 3. Internal Worker Control RPC (gRPC: Lease, Checkpoint & Commit)
```protobuf
service ChunkCoordinator {
  rpc ClaimChunkLease(ClaimRequest) returns (ChunkLease);
  rpc HeartbeatAndCheckpoint(CheckpointRequest) returns (LeaseAck);
  rpc CommitChunk(CommitRequest) returns (CommitAck);
  rpc ReleaseOnPreemption(PreemptReleaseRequest) returns (ReleaseAck);
}
```
*Every mutating RPC carries `(job_id, chunk_id, lease_epoch)`. If `lease_epoch` does not match the DB's active epoch, the coordinator rejects the call (`FAILED_PRECONDITION`) to fence off zombie workers.*

### 4. Progress-Aware Resume & DLQ Replay
```http
POST /v1/batch-jobs/{job_id}/resume
Idempotency-Key: resume_92a8f_attempt2
```
*Re-queues only `PENDING` or `FAILED` chunks (preserving all 74,210 already-`COMMITTED` chunks). A companion `POST /v1/batch-jobs/{job_id}/replay-dlq` re-runs isolated poison-pill rows with relaxed limits (e.g., higher truncation cap or larger-VRAM GPU pool).*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture isolates a lightweight, durable **Control Plane** from an elastically scaled **Heterogeneous Data Plane** (Ray Data / Spark+vLLM Actor Pools). Crucially, **all cluster state lives in PostgreSQL + S3/Iceberg**, so even losing the entire compute cluster mid-run preserves 99%+ of completed progress.

```text
  [Job Submitter / Airflow]
             | (1) POST /v1/batch-jobs (Pinned Snapshot + Model SHA)
             v
  +----------------------------------------------------------------------+
  |                       CONTROL PLANE (Multi-AZ)                       |
  |  +-------------------+   +--------------------+   +---------------+  |
  |  | Manifest Planner  |-->| Chunk Coordinator  |<--| Capacity &    |  |
  |  | (Iceberg Metadata |   | (Postgres: Chunks, |   | Spot/Idle     |  |
  |  |  -> 100K Chunks)  |   |  Fenced Leases)    |   | Harvester     |  |
  |  +-------------------+   +---------+----------+   +-------+-------+  |
  |                                    |                      |          |
  |  +-------------------+   +---------v----------+           |          |
  |  | Quality Gate &    |<--| Atomic Iceberg     |           |          |
  |  | Shadow Evaluator  |   | WAP Committer      |           |          |
  |  +-------------------+   +--------------------+           |          |
  +-----------------------------------------------------------|----------+
                                     | gRPC Lease / Checkpoint| Scale/Evict
  +----------------------------------v------------------------v----------+
  |               DATA PLANE (Elastic Heterogeneous Actors)              |
  |                                                                      |
  |  +----------------+      +------------------+      +--------------+  |
  |  | S3 / Iceberg   |----->| CPU Actor Pool   |----->| Bounded RAM  |  |
  |  | Input (100 TB) |      | (5K Spot Cores:  |      | Prefetch &   |  |
  |  +----------------+      |  Parquet, Decode,|      | Length-Bucket|  |
  |                          |  Tokenize, Sort) |      | Queue (Arrow)|  |
  |                          +------------------+      +------+-------+  |
  |                                                           |          |
  |  +----------------+      +------------------+             |          |
  |  | Model Registry |----->| GPU Actor Pool   |<------------+          |
  |  | + NVMe/P2P     |      | (1K Spot + Idle  |   Async CUDA H2D       |
  |  | Weight Cache   |      |  Online GPUs:    |                        |
  |  +----------------+      |  vLLM / TensorRT)|                        |
  |                          +---+----------+---+                        |
  |                              |          |                            |
  |              Healthy Batches |          | Isolated Poison Pills      |
  |                              v          v                            |
  |                 +--------------+      +----------------+             |
  |                 | Staged S3    |      | DLQ Parquet    |             |
  |                 | Parquet      |      | (row_pk, err)  |             |
  |                 +------+-------+      +----------------+             |
  +------------------------|---------------------------------------------+
                           | (Metadata-only fast-append -> WAP Branch)
                           v
               [Production Iceberg Table]  <-- Atomic Pointer Swap
```

### Execution Path Walkthrough (Write / Compute Path)
1. **Canary Pre-Flight & Deterministic Planning:** On job submission, the **Manifest Planner** pins `input_snapshot_id` in Iceberg, runs a 2-minute **0.1% Canary Pre-Flight** on 2 GPUs (catching broken model weights, bad prompts, or schema mismatches before spinning up 1,000 GPUs!), and reads Parquet footer metadata to generate **100,000 content-addressed chunks** in PostgreSQL (`~1 GB` / `10,000 rows` each).
2. **Heterogeneous Scaling:** The **Capacity Harvester** provisions decoupled CPU Spot pools (~5,000 cores) and GPU pools (~1,000 Spot + harvested off-peak online GPUs) running vLLM / TensorRT-LLM actors with cached model weights.
3. **Pipelined Execution:** CPU actors claim chunk leases (`FOR UPDATE SKIP LOCKED`), stream Parquet row groups from S3, decode/tokenize, apply windowed length bucketing, and push Arrow record batches into a **bounded memory queue**. GPU actors pull right-sized token-budget batches, execute forward passes via async CUDA streams, and pass outputs to async Parquet writers.
4. **Progress-Aware Staged Commit:** Every chunk writes deterministic Parquet files (`.../epoch_{n}/part_*.parquet`) to S3, then atomically commits its URI list and row counts to PostgreSQL (`CAS` on `lease_epoch`). Any malformed or OOM-inducing rows are bisected out to the **DLQ Parquet table**.
5. **Audit & Atomic Publish:** Once all 100,000 chunks complete, the **Iceberg Committer** appends the exact winning Parquet URIs to an isolated **WAP branch** (metadata-only, zero file copies). The **Quality Gate** runs completeness, schema, drift, and shadow eval checks; on `PASS`, Iceberg fast-forwards the `main` branch pointer in `< 1s`.

### Telemetry & Inspection Path (Read Path)
1. Engineers and Airflow/Dagster orchestrators poll `GET /v1/batch-jobs/{job_id}` (served from PostgreSQL + Prometheus metrics aggregator) for real-time chunk progress, GPU utilization, Spot savings, and projected SLA ETA.
2. Downstream production consumers query the **Production Iceberg Table** via Spark/Trino/Feature Store. Because in-flight writes stay strictly inside staging prefixes and the isolated WAP branch, readers observe **100% snapshot isolation** with zero partial or duplicate rows.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture outlines the stages, but running 1,000 Spot GPUs over 100 TB of messy real-world data exposes five brutal engineering bottlenecks. Let's solve each one concretely.

---

### Deep Dive 1: Decoupled CPU Data-Loading/Preprocessing vs. GPU Inference Pipelining

#### The Bottleneck & Failure Scenario
In naive Spark (`mapPartitions`) or monolithic Python batch loops, a single worker process on a GPU node reads Parquet from S3, decompresses Zstd, decodes JPEGs/JSON, runs CPU BPE tokenization, transfers tensors to GPU VRAM, runs inference, and writes Parquet back to S3—**all synchronously in sequence**. While the CPU spends 60–70% of wall-clock time blocked on S3 latency and Python tokenization, a `$4/hr` H100/A100 GPU sits completely idle (`25–35%` utilization), tripling infrastructure cost and blowing the 24-hour SLA.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Monolithic Spark `mapPartitions` on GPU Nodes** | Simple deployment; single Spark DAG. | Severe GPU starvation (20–35% util); rigid 1:1 CPU-to-GPU ratio; JVM/Python serialization overhead. | Tiny jobs (<10 GPUs, trivial preprocessing). |
| **B. Two-Stage Materialized ETL (CPU -> S3 -> GPU)** | Independent CPU and GPU scaling; simple debugging. | Double S3 I/O + storage cost (writing 100 TB+ of bloated tokenized/decoded tensors to S3); doubles end-to-end latency. | Reusable feature sets consumed by 5+ downstream models. |
| **C. Streaming Producer-Consumer Actor Pools (Ray Data / Spark+vLLM Actors + Bounded Backpressure)** | **>85% GPU utilization**; independent CPU/GPU scaling; zero intermediate S3 writes; pinned-RAM async CUDA prefetch. | Requires tuned backpressure thresholds to prevent host RAM OOM when CPU outpaces GPU. | **Chosen Approach** (1B-row / 100 TB batch ML). |

#### Concrete Mechanics
1. **Asymmetric Actor Pool Topology:** Run stateless **CPU Reader/Preprocessor Actors** on cheap high-network CPU Spot instances (e.g., `c7i`/`m7i`, 4–6 vCPUs per GPU) and persistent **GPU Inference Actors** (holding loaded vLLM/TensorRT weights in VRAM) on GPU nodes. Separate **Async Parquet Writer Threads** flush outputs to S3 so GPU threads never block on `PutObject` network tail latency.
2. **Bounded Object-Store Backpressure:** CPU actors write Arrow/tensor micro-batches into a bounded distributed object store (Ray Plasma shared memory / gRPC ring buffer) capped at **2–4 batches per GPU** (`high_watermark = 70% RAM`). If GPUs slow down (e.g., long prompts), the queue hits the watermark and pauses CPU reads cleanly—preventing host OOM crashes.
3. **Triple-Buffered Async CUDA Streams:** Inside each GPU actor, overlap three operations concurrently:
   - *Stream 0 (H2D):* DMA-copy next batch from pinned host memory into GPU VRAM.
   - *Stream 1 (Compute):* Execute FP8/BF16 model forward pass + KV-cache attention on current batch.
   - *Stream 2 (D2H):* Copy previous batch's logits/embeddings back to host RAM for the async Parquet writer.

```text
[CPU Spot Pool: 5K Cores]        [Bounded Prefetch]   [GPU Actor: H100/A100]
  S3 Range Read (Parquet) ----+
  Decode + BPE Tokenize       |--> [Arrow Ring Buf] --> Stream 0: H2D Copy
  Windowed Length Sort  ------+    (Max 3 batches/     Stream 1: Model Exec
        ^                           GPU; pauses CPU    Stream 2: D2H Copy
        |  Backpressure Signal      at 70% RAM)                 |
        +-------------------------------------------------------|
                                                                v
                                                    [Async Parquet Writer]
                                                    -> S3 Staged Multipart
```

---

### Deep Dive 2: Fine-Grained Micro-Batch Checkpointing & Progress-Aware Retries

#### The Bottleneck & Failure Scenario
On a 1,000-GPU Spot fleet experiencing a realistic **12%/hr preemption rate**, roughly **2 GPUs are terminated every minute**—meaning **~1,200 worker evictions** occur during a single 10-hour run! Traditional Spark/Hadoop stage retries lose in-memory lineage when executors churn, or restart entire 10-hour jobs when the driver/head node dies at **92% progress**—throwing away **~$12,000** in Spot compute and risking infinite restart livelock. Conversely, naive worker-level retries without fencing create **split-brain duplicate rows** when a slow "zombie" worker finishes writing to S3 after its chunk was already re-assigned.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Coarse Job/Stage-Level Retry (Default Spark)** | Zero custom checkpoint code. | Loses hours of work ($10K+) on driver crash or cascading shuffle/executor loss; livelocks on Spot fleets. | Short CPU ETL jobs (<15 min) on On-Demand. |
| **B. Row-Level Streaming Offsets (Kafka + Flink)** | Fine-grained per-row recovery. | 100 TB through Kafka is massively overpriced; terrible fit for batch GPU throughput and columnar Parquet lakes. | Real-time streaming inference, not 100 TB offline lakes. |
| **C. Content-Addressed Partition Manifests + Fenced Chunk Leases + Idempotent Staged Parquet + Atomic Iceberg Commit** | **<1–2% recompute loss** across 1,000+ preemptions; zero duplicates; survives total cluster reboot; zero extra S3 copy at commit. | Requires Control Plane DB + fencing token discipline + S3 orphan GC. | **Chosen Approach** (Production batch ML gold standard). |

#### Concrete Mechanics
1. **Immutable Content-Addressed Manifests:** At `PLANNING` time, pin the exact Iceberg `input_snapshot_id` (protecting against concurrent upstream table appends) and compute deterministic chunk IDs:
   `chunk_id = SHA256(job_spec_hash || input_file_uri || row_group_start..end)`.
   If a job is paused, canceled, or the entire cluster crashes and restarts hours later, re-submitting with the same spec matches the exact manifest and skips every `COMMITTED` chunk automatically.
2. **Monotonic Fencing Leases (`lease_epoch`):** Workers claim a chunk via:
   ```sql
   UPDATE job_chunks
      SET status = 'LEASED', lease_owner = $worker_id,
          lease_epoch = lease_epoch + 1,
          lease_expires_at = NOW() + INTERVAL '90 seconds'
    WHERE (job_id, chunk_id) = (
      SELECT job_id, chunk_id FROM job_chunks
       WHERE job_id = $job_id
         AND (status = 'PENDING'
              OR (status = 'LEASED' AND lease_expires_at < NOW()))
       ORDER BY length_bucket_hint
       LIMIT 1 FOR UPDATE SKIP LOCKED
    ) RETURNING *;
   ```
   Workers extend leases every 30s via heartbeat and report **sub-chunk progress watermarks** (`checkpoint_offset = 4000`, `staged_output_uris += "part_0000_3999.parquet"`). If a worker dies at row 4,000 of 10,000, the next worker seeks straight to row 4,000—zero duplicate compute!
3. **Zombie Fencing & Zero-Copy Atomic Commit:** On completion, the worker executes a strict CAS update (`WHERE chunk_id = $id AND lease_epoch = $my_epoch AND status = 'LEASED'`). If Worker A stalled (GC pause) and Worker B took `epoch = 2`, Worker A's stale commit fails cleanly; its orphaned S3 file (`epoch_1/*.parquet`) is never added to Iceberg and is auto-deleted by a 7-day S3 staging lifecycle rule.

```text
  [PENDING] --(Claim: epoch=1)--> [LEASED (Worker A, epoch=1)]
                                     |      |
        (Preempted at row 4000:      |      | (Worker A stalls; lease
         flush part_0_3999.parquet   |      |  expires after 90s)
         & commit offset=4000)       |      v
                                     |   [LEASED (Worker B, epoch=2)]
                                     |      | (Starts at offset=4000!)
                                     |      | Writes epoch_2/part_4000_9999
                                     |      v
                                     |   [COMMITTED (CAS epoch=2 OK)]
                                     |      ^
                                     +---- X (Zombie Worker A CAS epoch=1
                                              REJECTED; orphan GC'd!)
```

---

### Deep Dive 3: Dynamic Batch Sizing, Sequence-Length Bucketing & Poison-Pill Isolation

#### The Bottleneck & Failure Scenario
Transformer and LLM batch workloads suffer from two silent killers:
1. **Quadratic Attention & Padding Waste:** Natural text/document lengths follow a heavy-tailed Zipf distribution (median 180 tokens, p99 8,192 tokens). Naive fixed-size batching (`batch_size = 64`) pads every short row up to the longest sequence in the batch—wasting **75–95% of GPU FLOPs and VRAM** computing attention over `<PAD>` tokens!
2. **Poison Pills Crashing the Fleet:** In 1 billion real-world web/user rows, thousands contain corrupted UTF-8, decompression bombs, 0-byte images, or 100K-token adversarial text blobs. Without row-level isolation, a single poison pill triggers `CUDA out of memory` (leaving the CUDA context poisoned), crashes the worker process, re-enters the queue, and systematically assassinates healthy GPU workers until the job hits max retries and aborts.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fixed Batch Size + Fail-Fast Job** | Trivial code. | >80% padding waste; single bad row kills a $13K 1B-row job. | Toy benchmarks only. |
| **B. Global Sort of 100 TB Input Before Inference** | Theoretically optimal length packing. | Massive 100 TB distributed shuffle (hours + huge network/disk cost) before GPU work even begins. | Never at 100 TB scale. |
| **C. Windowed Length Bucketing + Token-Budget Continuous Batching + Binary-Split DLQ Isolation** | **<3% padding waste** with zero global shuffle; isolates poison pills in `O(log B)` retries without aborting the job. | Adds slight complexity to CPU preprocessors and GPU error-handling loop. | **Chosen Approach** (vLLM / TensorRT-LLM / Ray Data). |

#### Concrete Mechanics
1. **Windowed Length Bucketing + Token-Budget Packing:**
   - During manifest planning (optional Parquet stats) or inside CPU preprocessors over a rolling **50,000-row memory window**, sort tokenized rows by `seq_len` into coarse buckets (`<=128`, `129–512`, `513–2K`, `2K–8K`, `>8K`).
   - Instead of a fixed row count, assemble GPU batches by a strict **Token Budget** (`SUM(seq_len) <= MAX_TOKENS_PER_BATCH`, e.g., `32,768` tokens for prefill) and execute via **ragged-tensor FlashAttention (`varlen`) + PagedAttention continuous batching** (vLLM/TRT-LLM)—eliminating `<PAD>` compute entirely while guaranteeing KV-cache VRAM never overflows.
   - Route ultra-long outliers (`> 8K` tokens) to a dedicated **long-context GPU sub-pool** (e.g., 80 GB H100/A100 with higher tensor parallelism) so they never cause tail stragglers on 48 GB L40S workers.
2. **Adaptive Binary-Split Poison-Pill Isolation:**
   - Apply a strict pre-inference schema/length guardrail on CPU (truncating or routing impossible rows > `max_model_len` directly to DLQ before ever touching the GPU).
   - If a GPU micro-batch of `B` rows still hits `CUDA OOM`, numerical NaN, or runtime crash, execute **recursive binary bisection** in an isolated subprocess/watchdog: split `B` into `B/2 + B/2` and retry. Healthy halves commit immediately; the offending single row (`1` row) is pinpointed in `log2(64) = 6` steps, quarantined into the **DLQ Parquet table** with `(row_pk, error_class, stack_trace)`, and the chunk finishes with `status = 'DLQ_PARTIAL'`.
   - A job-level circuit breaker aborts the run if `total_dlq_rows / total_processed > max_dlq_ratio` (default `0.1%`), preventing silent systemic bugs from quietly dumping 50% of the dataset into the DLQ.

```text
[Tokenized Window: 50K rows]
   |
   +--> Bucket <= 512 tok   --> Dynamic Batch (64 rows, ~32K tok) -> GPU Pool
   +--> Bucket 513..2K tok  --> Dynamic Batch (16 rows, ~32K tok) -> GPU Pool
   +--> Bucket > 8K tok     --> Long-Context 80GB GPU Sub-Pool

Poison-Pill Binary Bisection (Batch of 64 hits CUDA OOM):
   [64 rows: OOM] ---> [32 OK -> Commit] + [32 OOM]
                                              |
                            [16 OK] + [16 OOM] -> ... -> [1 Bad Row -> DLQ!]
```

---

### Deep Dive 4: Opportunistic Idle-Capacity & Spot GPU Harvesting

#### The Bottleneck & Failure Scenario
Dedicated On-Demand GPU clusters are prohibitively expensive (`$40K/run`, `$14.6M/yr` for a single daily pipeline). Yet companies like Google, Meta, and Amazon already own tens of thousands of GPUs serving **online inference** that follow a diurnal traffic curve—running at 85% load during daytime peak (10:00–21:00) and dropping to **20–30% utilization overnight (01:00–07:00)**. Combining overnight online GPU harvesting with multi-AZ Spot GPUs slashes compute cost by **65–80%**, but introduces sudden involuntary preemptions (cloud 30s–120s notices or daytime online traffic spikes) and regional Spot shortages that threaten the 24-hour SLA.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dedicated On-Demand GPU Fleet** | Zero preemption; predictable wall-clock runtime. | 3x–4x higher compute cost; idle between batch windows. | Hard real-time <15 min SLAs only. |
| **B. Single-AZ / Single-GPU-Type Pure Spot** | Lowest nominal $/hr. | High correlated eviction risk; Spot stockouts blow the 24h SLA. | Best-effort non-SLA research experiments. |
| **C. Hybrid Pool (Harvested Online GPUs + Diversified Multi-AZ Spot + SLA On-Demand Backstop)** | **65–80% cost reduction**; near-zero marginal cost on idle online GPUs; mathematically guaranteed 24-hr SLA. | Requires preemption checkpoint hooks, model-weight pre-warming, and burn-rate autoscaler. | **Chosen Approach** (Hyperscaler ML Infra). |

#### Concrete Mechanics
1. **Diurnal Online-GPU Harvesting (Borg / Kubernetes Priority Preemption):**
   - Online serving pods run at `PriorityClass: prod-online (1000)` with HPA/KEDA scaling; batch inference actors run on the same physical GPU fleet at `PriorityClass: batch-opportunistic (100)`.
   - To avoid cold-start waste when online GPUs free up at 01:00 AM, batch model weights sit pre-cached on local NVMe (`/mnt/nvme/model-cache`), bringing a harvested GPU to full throughput in `< 20s`.
   - As morning online traffic ramps up, the cluster scheduler evicts batch pods cleanly via `SIGTERM` before online p99 latency degrades.
2. **Graceful 2-Minute Preemption Checkpoint Hook:**
   A sidecar daemon polls the cloud instance metadata endpoint (`http://169.254.169.254/.../spot/instance-action` every 2s) and listens for Kubernetes `SIGTERM`:

```text
T=0s    [AWS 120s Spot Notice / K8s SIGTERM Received]
T=1s    -> Stop pulling new micro-batches from CPU prefetch queue
T=15s   -> Finish current in-flight GPU forward pass (~5-15s)
T=35s   -> Flush completed rows to S3: epoch_{n}/part_{start}_{offset}.parquet
T=40s   -> gRPC ReleaseOnPreemption(chunk_id, epoch, checkpoint_offset, uri)
           (DB records partial progress & immediately flips chunk -> PENDING!)
T=42s   -> Clean exit(0); next healthy worker resumes from checkpoint_offset!
```
   *(On GCP's shorter 30-second preemption window, the hook skips draining queued micro-batches, flushes already-completed rows in `< 12s`, and releases the lease immediately.)*
3. **SLA-Aware Burn-Rate Controller (On-Demand Backstop):**
   Every 60 seconds, the **Capacity Harvester** computes:
   `required_gpus = remaining_chunks / ((sla_deadline - now - 2h_qa_buffer) * chunks_per_gpu_hr)`.
   It fulfills demand strictly in cost order: `(1) Harvested Idle Online GPUs ($0 marginal) -> (2) Diversified Multi-AZ Spot GPUs across compatible GPU families (L40S/A100/H100) -> (3) On-Demand Fallback` triggered *only* if Spot eviction rates push projected completion past `SLA - 2 hours`.

---

### Deep Dive 5: Shadow Evaluation, Output Schema Validation & Data-Drift Quality Gates Before Table Swap

#### The Bottleneck & Failure Scenario
In ML batch pipelines, the scariest outage is **silent corruption with HTTP 200 / Exit Code 0**. A subtle tokenizer library upgrade, an FP8 quantization calibration bug, a broken upstream feature join filling 30% of inputs with `NULL`, or an LLM prompt regression can run cleanly across all 1,000 GPUs and overwrite the production recommendations or search embeddings table—quietly tanking click-through rate and revenue across hundreds of millions of users.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct Overwrite of Production Table** | Zero staging overhead. | Partial reads during job; silent model bugs immediately poison production; painful multi-hour rollback. | Never in production ML. |
| **B. Manual Data Scientist Notebook Sign-Off** | High human scrutiny. | Blocks nightly automated 24-hr SLAs; error-prone; doesn't scale to 500+ pipelines. | One-off experimental backfills. |
| **C. Iceberg Write-Audit-Publish (WAP) + 4-Stage Automated Quality & Shadow Gate + Atomic Swap** | Zero dirty reads; catches NaN/drift/accuracy regressions automatically before cutover; **1-second atomic rollback**. | Adds ~15–20 min post-inference audit phase inside the 24-hr SLA. | **Chosen Approach** (Databricks / Meta / Google standard). |

#### Concrete Mechanics
1. **Zero-Copy Staging on an Iceberg WAP Branch:** Once all 100,000 chunks reach `COMMITTED` (or `DLQ_PARTIAL`), the Committer writes a new Iceberg manifest list pointing to the winning staged Parquet files on isolated branch `wap_job_{job_id}`. No data bytes are copied, and production queries on `main` remain completely unaffected.
2. **4-Stage Automated Quality Gate (Spark / Distributed Audit Job):**
   - **Gate 1 — Completeness & Accounting:** Verify `rows_output + rows_dlq == input_snapshot_row_count`, `dlq_ratio <= max_dlq_ratio` (e.g., `0.1%`), and zero duplicate primary keys (`COUNT(*) == COUNT(DISTINCT row_pk)`).
   - **Gate 2 — Schema & Numerical Invariants:** Enforce strict Arrow/Parquet contract, check `nan_count == 0`, `inf_count == 0`, embedding L2-norm within `[0.99, 1.01]`, and valid JSON/enum parse rates for structured LLM outputs (`>= 99.9%`).
   - **Gate 3 — Statistical Distribution & Drift Check:** Compare score histograms, embedding centroid cosine distance, and predicted class shares against the previous production snapshot using **Population Stability Index (`PSI < 0.15`)** and **KS-statistic**—catching upstream feature drift or silent quantization collapse.
   - **Gate 4 — Golden Shadow Evaluation:** Run the exact model container over a curated **10K-row labeled golden dataset** (and shadow-compare predictions against the prior champion model on a 1% stratified sample) to verify accuracy, F1, or embedding cosine similarity (`>= 0.96` vs champion unless an intentional model version bump is flagged).
3. **Atomic Table Swap & Instant Rollback:**
```text
[100K Staged Parquet Files] --(Metadata Append)--> [Iceberg Branch: wap_job]
                                                           |
                     +-------------------------------------+
                     v
        [4-Stage Automated Quality Gate]
          1. Row Accounting & DLQ <= 0.1%
          2. Schema / Zero NaN / Unit Norm
          3. PSI Drift < 0.15 vs Yesterday
          4. 10K Golden & 1% Shadow Eval
                     |
          +----------+----------+
          | PASS                | FAIL
          v                     v
  [Atomic Fast-Forward]   [Status = HOLD + Page ML-Ops]
  main -> wap_job (<1s)   (Prod table untouched; inspect wap_job branch!)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Massive Spot Eviction Wave (40% GPUs lost in 5m)** | Throughput collapses; SLA missed; heartbeat timeouts spike. | 2-min preemption hook flushes partial progress & releases leases cleanly; Capacity Harvester diversifies across AZs/GPU families and activates **On-Demand Backstop** if ETA approaches `SLA - 2h`. |
| **1,000-GPU Model Weight Download Storm (16 TB burst)** | S3 `503 SlowDown`; GPUs stall 15+ min idle on startup. | Pre-warm weights on local NVMe DaemonSet; distribute weights via **P2P cache (Dragonfly/Kraken)** or S3 Express One Zone; stagger actor startup with jitter. |
| **Control Plane Postgres Primary Crash** | Workers cannot claim/commit chunks; leases stall. | Multi-AZ synchronous standby (`RPO = 0`, failover `< 30s`); workers buffer completed chunk commits in local retry queues with exponential backoff + jitter until DB returns. |
| **Head Node / Ray Driver Crash at 92% Progress** | Traditional frameworks lose DAG lineage and restart from 0% (`$12K` lost). | Compute plane is **completely stateless**—a fresh orchestrator/cluster attaches to the same `job_id` in Postgres and resumes solely the remaining 8% uncommitted chunks! |
| **S3 `503 SlowDown` & Prefix Hotspotting** | Read/write throughput tanks below 2.8 GB/s. | Hash-prefix staged paths (`s3://lake/staging/{hash_prefix}/{job_id}/{chunk_id}/...`) to spread across S3 partitions; use adaptive exponential backoff + jitter on multipart writes. |
| **Bad Prompt / Corrupt Checkpoint Deployed** | 1,000 GPUs burn `$13K` generating garbage before Quality Gate rejects it. | Mandatory **2-minute 0.1% Canary Pre-Flight** on 2 GPUs runs Gates 1–4 on 1M rows *before* scaling out to 1,000 GPUs—failing fast for `$2` instead of `$13,000`! |

### Resiliency & Safety Guardrails
- **Cost & Budget Circuit Breakers:** Continuously track accrued GPU-hours (`spot_rate × active_gpus + od_rate × fallback_gpus`). If a bug causes infinite retries or projected spend exceeds `budget_usd_cap`, automatically pause new leases, preserve all committed progress, and alert the owner.
- **Compaction & Orphan Sweeping:** A nightly Iceberg maintenance job compacts any smaller sub-chunk Parquet files (created by mid-chunk preemption flushes) into optimal `256–512 MB` files and purges unreferenced staging prefixes older than 7 days via S3 lifecycle rules.
- **Multi-Tenant Bulkheads:** Enforce per-tenant GPU quotas, weighted fair-share queues (`P0 Revenue-Critical` vs `P2 Research Backfill`), and separate Control Plane connection pools so one runaway backfill cannot starve flagship production jobs.

### Observability, Lineage & Security
- **Golden SLIs & Dashboards:**
  - *Efficiency:* **GPU SM utilization (`> 85%`)**, Model FLOPs Utilization (**MFU**), **Goodput vs. Recompute Ratio (`< 5%` waste)**, **Cost per 1M rows / 1M tokens**, and CPU prefetch queue depth (immediately diagnoses CPU vs. GPU bottleneck!).
  - *Reliability:* Chunk commit rate, active Spot eviction rate by AZ/instance type, SLA burn-down ETA, and DLQ ratio by error class (`OOM`, `PARSE`, `SCHEMA`).
- **End-to-End ML Lineage:** Every published Iceberg snapshot embeds immutable table properties: `input_snapshot_id`, `model_sha256`, `runtime_digest`, `config_hash`, `dlq_table_uri`, and `quality_gate_report_id`—making any production prediction 100% reproducible months later.
- **Security & Privacy:** All data encrypted at rest (S3 KMS) and in transit (mTLS). For LLM batch jobs touching user text, CPU preprocessors execute deterministic **PII scrubbing/tokenization** before prompts leave the VPC boundary or enter model logs, and DLQ tables restrict access via column-level RBAC with 14-day TTLs.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you prevent 1,000 newly spawned Spot GPUs from DDoS-ing S3 when downloading a 70 GB model checkpoint simultaneously?**
> Never let 1,000 workers pull 70 GB (`70 TB` aggregate!) cold from standard S3. Use a three-tier distribution hierarchy: (1) local NVMe host-cache DaemonSet so recycled/harvested nodes load weights in `< 15s`, (2) in-cluster **P2P Bittorrent/Dragonfly** distribution where only a handful of seed nodes fetch from S3 Express / GCS Rapid while peers saturate intra-AZ 100 Gbps links, and (3) streaming Safetensors directly from pinned host RAM into GPU VRAM via `gpudirect`/parallel shard loaders.

**Q2: Your Capacity Harvester mixes H100, A100, and L40S Spot GPUs in one job. Won't FP8 vs. BF16 hardware differences cause inconsistent outputs across rows?**
> Yes—H100/L40S support native FP8 while A100 only supports BF16/INT8, and differing matmul tile orders can shift LLM greedy decoding or embedding cosines slightly. Enforce a **Precision Compatibility Group** per job (e.g., pin BF16 across A100/H100/L40S for strict determinism, or constrain FP8 jobs strictly to Ada/Hopper GPUs) and validate cross-GPU numerical tolerance (`cosine_sim > 0.9995`) in the 2-minute Canary Pre-Flight.

**Q3: What if the 100 TB input dataset has severe skew—10 giant Parquet files hold 40% of rows, or 5% of rows are 32K-token documents causing a 4-hour tail straggler at 99% completion?**
> First, the Manifest Planner splits by **Parquet Row Groups (or byte-range row slices)** rather than whole files, so a 4 TB file still divides into 4,000 uniform 1 GB chunks. Second, chunks are tagged with a `length_bucket_hint` and **scheduled Longest-Processing-Time-First (LPT)** so heavy 8K–32K token chunks start at minute 0 instead of minute 590. Finally, **Work Stealing / Speculative Sub-Splitting** splits any straggler chunk with `> 10 min` remaining into two leases if idle GPUs sit free at 98% completion.

**Q4: For daily batch jobs over 1B catalog items, 95% of rows don't change day-to-day. How do you avoid re-inferencing 950M unchanged rows every night?**
> Implement **Content-Addressed Incremental Inference**: compute a deterministic `input_content_hash = SHA256(normalized_input_columns || model_sha256 || config_hash)` during planning or use Iceberg Change Data Capture (CDC / snapshot diff between `yesterday_snapshot` and `today_snapshot`). Carry forward unchanged predictions via a cheap metadata/Parquet merge and dispatch **only the 50M changed/new rows** (plus any rows when `model_sha256` bumps) to the GPU fleet—cutting daily GPU spend by **~95%**.

**Q5: How does the architecture change for a multi-stage ML pipeline (e.g., Stage 1: Vision Encoder -> Stage 2: 70B LLM -> Stage 3: Toxicity Classifier) over 1B rows?**
> Avoid forcing all three models onto every GPU (VRAM fragmentation + wildly different batch throughput). Instead, evaluate the **intermediate payload size vs. model size**: if Stage 1 -> Stage 2 passes compact embeddings/text (`< 10 KB/row`), fuse them as **pipelined Ray Actor Pools** inside the same job with independent GPU pool ratios (e.g., 100 L40S vision GPUs feeding 800 H100 LLM GPUs feeding 50 small classifier GPUs) and checkpoint only at stage boundaries if a stage's compute cost exceeds its S3 materialization cost.

**Q6: What if a Spot preemption kills the Job Orchestrator / Ray Head Node itself halfway through a 10-hour run?**
> Keep the Head Node / Orchestrator **thin and stateless** (and run it on a tiny On-Demand CPU instance—`$0.50/hr` is negligible compared to `$1,300/hr` of GPUs!). Even if that On-Demand node suffers a hardware failure, all chunk manifests, lease epochs, sub-chunk checkpoints, and staged Parquet URIs live durably in Multi-AZ PostgreSQL and S3. A replacement Head Node boots in `< 60s`, reconciles active leases, and resumes the job seamlessly with `< 1%` recompute.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Thin **ACID Control Plane** (Postgres + Planner + Harvester) + Stateless **Heterogeneous Data Plane** (Decoupled CPU & GPU Actor Pools). |
| **Scale & Unit Economics** | 1B rows / 100 TB input -> **100K chunks** (~1 GB in / ~60 MB out); **~1,000 Spot/Harvested GPUs** + 5K CPU cores; **$40K OD -> $13K Spot** in ~10h (24h SLA). |
| **GPU Saturation (>85%)** | Decoupled CPU Parquet/decode/tokenize actors -> **bounded Arrow prefetch queue** -> triple-buffered async CUDA H2D/Compute/D2H streams -> async S3 writers. |
| **Progress-Aware Retries** | Pin Iceberg `snapshot_id`; content-addressed `chunk_id`; **fenced `lease_epoch` CAS**; deterministic `epoch_{n}/part_*.parquet` paths; `< 1–2%` recompute waste. |
| **Bucketing & Poison Pills** | Windowed sequence-length bucketing + **token-budget continuous batching** (vLLM/PagedAttention, ~0% padding); **binary-split bisection** isolates bad rows to DLQ. |
| **Capacity Harvesting** | Priority order: **Overnight Idle Online GPUs ($0)** -> Multi-AZ Spot -> **SLA Burn-Rate On-Demand Backstop**; **2-min preemption hook** flushes partial chunk & releases lease. |
| **Pre-Publish Safety** | **2-min 0.1% Canary Pre-Flight** before 1K-GPU scale-out; **Iceberg WAP branch** + 4-stage Quality Gate (Accounting, Schema/NaN, PSI Drift, Golden Shadow Eval) -> `< 1s` atomic swap. |
