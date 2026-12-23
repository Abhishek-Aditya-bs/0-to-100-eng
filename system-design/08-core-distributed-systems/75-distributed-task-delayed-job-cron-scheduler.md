# Design a Distributed Task / Delayed Job / Cron Scheduler (At-Least-Once & Exactly-Once)

> **Target Context:** Distributed Orchestration (Salesforce, Microsoft, Rubrik, Google, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Task, Delayed Job, and Cron Scheduler reliably triggers future and recurring workloads—ranging from one-shot payment timeouts and webhook retries to enterprise cron pipelines, backup SLA policies (Rubrik), multi-tenant SaaS Apex jobs (Salesforce), and cloud orchestration timers (AWS EventBridge Scheduler, Google Cloud Scheduler, Azure Durable Functions). Unlike request-response APIs driven by incoming user traffic, a scheduler is **time-driven**: it must store hundreds of millions of dormant schedules cheaply, wake up with sub-second accuracy across violent clock-aligned spikes, and execute tasks safely across unreliable workers.

Three core architectural tensions make this system notoriously hard at scale:

1. **Massive Dormant State vs. Violent Top-of-the-Hour (`:00:00`) Trigger Cliffs:** Storing 100M+ jobs is trivial on disk, yet human-authored cron jobs cluster overwhelmingly at `:00:00` (top of the hour) and `00:00:00 UTC` (midnight). Dispatching 100K+ triggers/sec with `< 1s` trigger jitter destroys naive SQL polling (`ORDER BY next_run_at`) via index latch contention and MVCC vacuum bloat.
2. **At-Least-Once Transport vs. Effectively-Once Side Effects:** In a distributed system, a worker can suffer a GC pause past its lease timeout (becoming a "zombie") or crash *immediately after* completing a side effect (e.g., charging a card or deleting a backup snapshot) before ACKing the scheduler. Without **monotonic fencing tokens** and **deterministic idempotency keys**, retries corrupt downstream state.
3. **Multi-Tenant Fairness & Calendar Fidelity vs. Low Overhead:** A single enterprise tenant scheduling 2M midnight jobs must never starve 10,000 smaller tenants' SLA-critical tasks. Meanwhile, real-world wall clocks jump forward and backward across Daylight Saving Time (DST), leap years, and `tzdata` rule changes, turning "run at 02:30 every day" into an edge-case minefield.

---

## 2. Requirements & Scope

### Functional Requirements
1. **One-Shot Delayed Jobs:** Schedule arbitrary tasks to fire at a future timestamp (`fire_at` from seconds to years ahead) with JSON/binary payloads and target endpoints (HTTP webhook, gRPC, or internal queue).
2. **Recurring Cron Schedules:** Support standard cron expressions with explicit **IANA timezones** (`America/New_York`, `Asia/Kolkata`), configurable **misfire policies** (`SKIP`, `FIRE_ONCE`, `CATCH_UP`), and **concurrency policies** (`ALLOW`, `FORBID`, `REPLACE`).
3. **Lifecycle Management:** Pause, resume, update payload/schedule, and cancel pending jobs before execution—even if already prefetched into memory.
4. **Delivery & Execution Guarantees:** Provide durable **At-Least-Once** dispatch with heartbeats, lease timeouts, and worker-facing **Fencing Tokens + Idempotency Keys** to enable **Effectively-Once** downstream execution.
5. **Retries, Backoff, DLQs & DAG Dependencies:** Automatically retry transient failures with jittered exponential backoff, route exhausted poison-pill jobs to Dead-Letter Queues (DLQs) with replay support, and trigger child jobs only when upstream DAG parent dependencies succeed.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **100M+ active scheduled jobs** (80M recurring cron, 20M one-shot delayed); **100K+ triggers/sec** at top-of-the-hour `:00:00` spikes. |
| **Trigger Precision (Jitter)** | **`< 1s` p99 trigger jitter** (`actual_dispatch_time - scheduled_time`) under normal and peak `:00:00` bursts for `P0`/`P1` lanes. |
| **Availability** | **99.99%** for scheduling control APIs and trigger dispatch pipeline; zero single points of failure across AZs. |
| **Durability & Consistency** | **RPO = 0** (synchronous multi-AZ persistence before returning `201 Created`); **strictly atomic** lease ownership and DAG fan-in transitions. |
| **Isolation & Multi-Tenancy** | Strict per-tenant concurrency/rate quotas, priority lanes (`P0`/`P1`/`P2`), and noisy-neighbor blast-radius containment. |
| **Security & Auditability** | Tenant-isolated RBAC, encrypted payloads (KMS per tenant), signed webhook/worker delivery (HMAC/mTLS), and 90-day queryable run history. |

### Out of Scope
- Building a general-purpose container runtime or cluster compute scheduler (e.g., Kubernetes `kube-scheduler` bin-packing CPU/GPU pods).
- Arbitrary long-running ETL/MapReduce data processing engines (we trigger and track jobs; worker fleets execute the business logic).
- Hard real-time sub-millisecond OS kernel interrupts (`< 1ms` HFT timer loops).

---

## 3. Back-of-the-Envelope Estimations

Assume an enterprise multi-tenant orchestration platform at **AWS EventBridge Scheduler / Salesforce / Rubrik** scale: **100M active scheduled jobs** across 100K tenants.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Active Scheduled Jobs** | 80M recurring cron + 20M one-shot delayed | **100M active jobs** |
| **Average Trigger Rate** | ~432M triggers / day ÷ 86,400 sec | **~5,000 triggers/sec** |
| **Peak Trigger Spike (`:00:00`)** | 1.2M hourly/midnight jobs firing in a 10s edge | **~120,000 triggers/sec** (24x avg) |
| **Control Plane Write QPS** | Creates, updates, cancels, acks (~20K avg, 3x peak) | **~20K avg / 60K peak WPS** |
| **Trigger Jitter Budget (`< 1s`)** | 120K/sec ÷ 128 shards = ~940/sec/shard; pre-loaded 60s ahead | **`< 50ms` wheel + `< 300ms` dispatch** |
| **Active Job Metadata Size** | 100M jobs × 1 KB (spec + payload ref) | **~100 GB** (fits easily in sharded DB) |
| **Timing Wheel RAM (2-min hot)** | Peak 6M due jobs in `:00` min × 128 B wheel node | **~768 MB total (~6 MB / shard)** |
| **Execution History Storage** | 432M runs/day × 500 B (90d hot, 1yr cold) | **~216 GB/day (~19.4 TB / 90d)** |
| **Dispatch Network Bandwidth** | 120K peak triggers/sec × 2 KB payload envelope | **~240 MB/sec (~1.92 Gbps)** |

### Architectural Implications
- **Pre-Hydration Eliminates the `:00:00` DB Read Storm:** Even during a massive **120K triggers/sec** top-of-the-hour cliff, the entire 2-minute lookahead window occupies only **~768 MB of RAM cluster-wide** (~6 MB per shard across 128 shards). Pre-fetching upcoming minute buckets asynchronously into leader-owned **in-memory Hierarchical Timing Wheels** absorbs the `:00:00` spike in RAM instead of hammering disk at the exact second mark.
- **Time-Bucketed LSM Storage Beats Mutable B-Tree Indexes:** At 60K write/reschedule ops/sec plus 120K peak dispatches/sec, a single B-tree index on `next_run_at` suffers severe page-latch contention and MVCC dead-tuple bloat. Partitioning firing triggers into **time-bucketed shards `(bucket_minute, shard_id)`** turns scans into sequential partition reads and lets expired buckets drop via cheap TTL/compaction.
- **Hot Execution State vs. Cold Run History Split:** Active metadata is only **100 GB**, whereas execution logs generate **216 GB/day (~79 TB/year)**. Execution logs must stream asynchronously out of the hot path into an append-only columnar/object store (ClickHouse / S3 Parquet).

---

## 4. Core Entities & Data Model

A clean scheduler separates **four distinct lifecycles**: (1) immutable/versioned **Job Definitions** (what to run), (2) time-indexed **Bucket Triggers** (when to wake up), (3) leased **Execution Attempts** (what is running right now), and (4) **DAG Dependency State** (what unlocks next).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Job Definitions, DAG Graph & Active Leases** | **Sharded PostgreSQL / CockroachDB** (sharded by `tenant_id` or `job_id`) | Strong ACID transactions for CRUD, optimistic locking (`version`), unique idempotency constraints, and atomic DAG `pending_deps` countdowns. |
| **Time-Bucketed Firing Index (`time_bucket_triggers`)** | **ScyllaDB / Cassandra / DynamoDB** (or time-partitioned TiKV) | Partitioned by `(bucket_minute, shard_id)`; absorbs 100K+ writes/sec with LSM append speed, fast sequential minute-range scans, and automatic partition TTL drops (zero vacuum overhead). |
| **Shard Ownership & Fencing Epochs** | **etcd / ZooKeeper** (Raft consensus) | Strongly consistent leader leases per shard (`shard_0..127`) and strictly monotonic `epoch` generation for zombie-leader fencing. |
| **Dispatch Bus, Priority Lanes & DLQs** | **Apache Kafka / Pulsar** | Decouples trigger fire rate from downstream worker throughput; supports priority topic isolation, replayable DLQs, and backpressure. |
| **Execution Audit History** | **ClickHouse + S3 Parquet** | Cheaply stores 216 GB/day of run logs, latencies, and error traces for 90d–1yr tenant debugging without bloating OLTP storage. |

### Concrete Schema Outline

```sql
-- 1. Job Definitions (Sharded Postgres, sharded by tenant_id)
CREATE TABLE job_definitions (
  tenant_id          UUID         NOT NULL,
  job_id             UUID         NOT NULL,
  schedule_type      VARCHAR(16)  NOT NULL, -- ONE_SHOT | CRON | DAG_NODE
  cron_expr          VARCHAR(64),           -- e.g., "0 30 2 * * *"
  timezone           VARCHAR(64)  NOT NULL DEFAULT 'UTC', -- IANA TZ
  tzdata_version     VARCHAR(16)  NOT NULL, -- e.g., "2026a"
  misfire_policy     VARCHAR(16)  NOT NULL DEFAULT 'FIRE_ONCE',
  concurrency_policy VARCHAR(16)  NOT NULL DEFAULT 'ALLOW', -- ALLOW|FORBID|REPLACE
  priority           SMALLINT     NOT NULL DEFAULT 1, -- 0=P0, 1=P1, 2=P2
  max_retries        SMALLINT     NOT NULL DEFAULT 5,
  target_uri         VARCHAR(512) NOT NULL, -- Queue / gRPC / Webhook
  payload_ref        TEXT         NOT NULL, -- Inline JSON (<4KB) or S3 URI
  next_fire_at_ms    BIGINT,                -- Precomputed UTC epoch ms
  status             VARCHAR(16)  NOT NULL, -- ACTIVE | PAUSED | CANCELED | DONE
  version            BIGINT       NOT NULL DEFAULT 1, -- Optimistic lock + cancel
  PRIMARY KEY (tenant_id, job_id)
);

-- 2. Time-Bucketed Trigger Store (ScyllaDB / Cassandra LSM Table)
-- Partition Key: (bucket_minute, shard_id) bounds partition size (<50MB)
-- Clustering Key: (fire_at_ms, job_id) gives sorted sequential range scans!
CREATE TABLE time_bucket_triggers (
  bucket_minute      BIGINT,      -- floor(fire_at_ms / 60000)
  shard_id           INT,         -- hash(tenant_id, job_id) % 128 (or shuffle)
  fire_at_ms         BIGINT,      -- Exact scheduled UTC ms
  job_id             UUID,
  tenant_id          UUID,
  scheduled_epoch    BIGINT,      -- Canonical firing timestamp for idempotency
  job_version        BIGINT,      -- Detects stale triggers after edit/cancel
  priority           SMALLINT,
  attempt_no         SMALLINT,    -- 0 = initial, 1..N = delayed backoff retry
  PRIMARY KEY ((bucket_minute, shard_id), fire_at_ms, job_id, attempt_no)
) WITH CLUSTERING ORDER BY (fire_at_ms ASC, job_id ASC)
  AND default_time_to_live = 604800; -- Auto-expire old minute buckets (7d)

-- 3. Active Job Executions & Leases (Sharded Postgres)
CREATE TABLE job_executions (
  tenant_id          UUID         NOT NULL,
  execution_id       UUID         NOT NULL,
  job_id             UUID         NOT NULL,
  scheduled_epoch    BIGINT       NOT NULL,
  idempotency_key    VARCHAR(128) NOT NULL, -- "{job_id}:{scheduled_epoch}"
  attempt_no         SMALLINT     NOT NULL DEFAULT 0,
  fencing_token      BIGINT       NOT NULL, -- Strictly monotonic per job/shard
  lease_owner        VARCHAR(64),           -- Worker instance ID
  lease_expires_at   TIMESTAMPTZ,           -- Visibility timeout deadline
  status             VARCHAR(20)  NOT NULL, -- DISPATCHED|RUNNING|SUCCEEDED|FAILED|DLQ
  PRIMARY KEY (tenant_id, execution_id),
  UNIQUE (tenant_id, idempotency_key, attempt_no)
);

-- 4. DAG Run Fan-In State (Sharded Postgres, co-located by tenant_id)
CREATE TABLE dag_run_nodes (
  tenant_id          UUID         NOT NULL,
  dag_run_id         UUID         NOT NULL,
  node_id            UUID         NOT NULL,
  pending_deps       INT          NOT NULL, -- Decremented atomically on parent OK
  status             VARCHAR(16)  NOT NULL, -- WAITING | READY | RUNNING | DONE | FAILED
  PRIMARY KEY (tenant_id, dag_run_id, node_id)
);
```

> **Why `job_version` lives in `time_bucket_triggers`:** Updating or canceling a job in the Metadata DB increments `version` (or sets `status = 'CANCELED'`). Because `time_bucket_triggers` is append-heavy, we do not need an expensive cross-DB distributed delete transaction: if a stale trigger reaches dispatch, checking `job_version` against the lightweight Redis/local metadata cache drops it in O(1) time.

---

## 5. API & System Interface Contract

All mutating control-plane APIs require an `Idempotency-Key` header and tenant authentication (`Authorization: Bearer <JWT>` + `X-Tenant-Id`).

### 1. Create Scheduled / Delayed / Cron Job
```http
POST /v1/jobs
Idempotency-Key: sched_acme_nightly_20261221
X-Tenant-Id: tenant_acme
```
**Request:**
```json
{
  "schedule_type": "CRON",
  "cron_expr": "0 0 2 * * *",
  "timezone": "America/New_York",
  "misfire_policy": "FIRE_ONCE",
  "concurrency_policy": "FORBID",
  "priority": "P1",
  "retry_policy": { "max_retries": 5, "base_backoff_ms": 1000, "max_ms": 60000 },
  "target": { "type": "GRPC", "uri": "dns:///backup-svc:443/RunSnapshot" },
  "payload": { "cluster_id": "cl_8842", "policy": "gold_24h" },
  "dag": { "dag_id": "dag_dr_01", "depends_on": [] }
}
```
**Response (`201 Created`):**
```json
{
  "job_id": "job_9a72f1",
  "status": "ACTIVE",
  "next_fire_at": "2026-12-22T07:00:00Z",
  "version": 1
}
```

### 2. Update, Pause, or Cancel a Scheduled Job
```http
PATCH /v1/jobs/{job_id}
If-Match: "version-1"
```
```json
{ "status": "PAUSED" }
```
*(Or `DELETE /v1/jobs/{job_id}` to cancel permanently. Increments `version`, emits a lightweight cancellation tombstone to the shard leader's Timing Wheel cache, and returns `200 OK`.)*

### 3. Worker Execution Envelope, Lease Heartbeat & Completion (Internal gRPC)
When the dispatcher invokes a worker, it delivers an immutable **Execution Envelope**:
```json
{
  "execution_id": "exec_5501",
  "job_id": "job_9a72f1",
  "scheduled_epoch": 1797922800000,
  "idempotency_key": "job_9a72f1:1797922800000",
  "fencing_token": 90412,
  "attempt_no": 0,
  "lease_ttl_ms": 30000,
  "payload": { "cluster_id": "cl_8842", "policy": "gold_24h" }
}
```
Workers extend long-running leases via `POST /internal/v1/executions/{execution_id}/heartbeat` (passing `fencing_token`) and finalize via `POST /internal/v1/executions/{execution_id}/complete` (`status: SUCCEEDED | RETRYABLE_FAIL | FATAL_FAIL`).

### 4. Inspect Run History & Replay DLQ
```http
GET /v1/jobs/{job_id}/executions?status=DLQ&limit=50&cursor=eyJ0cyI6...
POST /v1/tenants/{tenant_id}/dlq:replay
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture decouples **schedule ingestion** (Control Plane), **time-based wakeups** (Sharded Leader Timing Wheels hydrated from Time-Bucketed LSM storage), and **fair task execution** (Priority Kafka Lanes + Tenant-Isolated Dispatcher + Worker Fleets).

```text
                       +----------------------------+
                       | API Gateway (Auth, Quota)  |
                       +-------------+--------------+
                                     |
                                     v
                       +----------------------------+
                       | Job Control Plane Service  |
                       | (Cron/TZ Calc, Validation) |
                       +------+--------------+------+
                              |              | (Atomic Outbox / Dual Write)
                              v              v
              +---------------+--+        +--+---------------------+
              | Sharded Metadata |        | Time-Bucket Store      |
              | DB (Postgres:    |        | (Scylla/Dynamo:        |
              |  Specs, Leases,  |        |  (bucket_min, shard))  |
              |  DAG Fan-In)     |        +--+---------------------+
              +------------------+           |
                                             | Pre-fetch [T, T+2m]
                                             v
+------------------+   Leader Leases  +------+---------------------+
| Coordinator      +----------------->| Shard Scheduler Leaders    |
| (etcd / Raft:    |   + Monotonic    | (128 Shards: Pre-Fetcher + |
|  Shard -> Node)  |   Fencing Epoch  |  In-Mem Timing Wheels)     |
+------------------+                  +------+---------------------+
                                             | Fire @ exact second
                                             v
                                      +------+---------------------+
                                      | Kafka Priority Lanes       |
                                      | (P0_crit | P1_std | P2_bg) |
                                      +------+---------------------+
                                             |
                                             v
                                      +------+---------------------+
                                      | Fair-Queued Dispatcher     |
                                      | (Tenant Quotas, Lease Mgr, |
                                      |  Fencing Token Issuer)     |
                                      +------+--------------+------+
                                             |              |
                          +------------------+              | (Heartbeat /
                          v                                 |  Complete /
              +-----------+------------+                    |  Retry->Bucket
              | Stateless Worker Fleet |--------------------+  or DLQ)
              | (HTTP / gRPC / Queue)  |
              +-----------+------------+
                          | (Passes fencing_token + idempotency_key)
                          v
              +-----------+------------+
              | Downstream Target / DB |
              | (Dedup + Fence Check)  |
              +------------------------+
```

### Write Path Walkthrough (Schedule -> Wakeup -> Execute -> Advance)
1. **Schedule Ingestion:** Client calls `POST /v1/jobs`. The **Job Control Plane** validates the cron expression against the IANA TZ database, computes `next_fire_at_ms`, writes the spec + transactional outbox entry to **Sharded Metadata DB**, and persists the first firing entry into `time_bucket_triggers` under `(bucket_minute, shard_id)`.
2. **Lookahead Pre-Fetch:** Each **Shard Scheduler Leader** (owning e.g. 1 of 128 shards via an etcd lease) sequentially scans its assigned `(bucket_minute, shard_id)` partition **60 seconds ahead of wall-clock time** and loads upcoming triggers into its **in-memory Hierarchical Timing Wheel**.
3. **Sub-Second Wheel Fire:** When the wheel's 1-second tick reaches `fire_at_ms`, the leader checks its local cancellation/version cache (dropping canceled/stale versions in O(1)), advances the cron job's *next* occurrence into its future `bucket_minute` (durable write), and publishes the trigger to the matching **Kafka Priority Lane** (`P0`, `P1`, or `P2`).
4. **Leased Dispatch:** The **Fair-Queued Dispatcher** enforces per-tenant rate/concurrency limits, creates/updates the `job_executions` row with a strictly monotonic `fencing_token` and `lease_expires_at = NOW() + 30s`, and dispatches the envelope to a **Worker**.
5. **Completion & Downstream Safety:** The worker invokes the downstream target passing `fencing_token` and `idempotency_key = job_id:scheduled_epoch`, sends heartbeats if execution exceeds 15s, and calls `complete`. On `SUCCEEDED`, the Dispatcher marks the execution done, streams logs to ClickHouse, and triggers any waiting DAG children.

### Read & Cancel Path Walkthrough
1. **Cancel/Pause:** Client calls `DELETE /v1/jobs/{job_id}`. Control Plane updates `status = 'CANCELED'` and increments `version` in Postgres, then broadcasts a compact `(job_id, new_version)` tombstone via Redis Pub/Sub / Kafka compacted topic to the owning Shard Leader and Dispatcher.
2. **O(1) Cancellation Enforcement:** Both the Timing Wheel (at fire time) and the Dispatcher (at lease time) check the local LRU tombstone/version cache. Even if a canceled job was already loaded into RAM or queued in Kafka, it is dropped silently before invoking any worker.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks tidy on a whiteboard, yet five subtle distributed-systems walls break naive schedulers in production. Let's dissect each bottleneck and engineer the exact fix.

---

### Deep Dive 1: Time-Bucketed Sharded Storage & Hierarchical Timing Wheel vs. DB Polling

#### The Bottleneck & Failure Scenario
Most teams start by putting `next_run_at` in PostgreSQL and running 20 worker pods executing:
```sql
SELECT * FROM jobs WHERE next_run_at <= NOW()
ORDER BY next_run_at LIMIT 500 FOR UPDATE SKIP LOCKED;
```
At **100M jobs and 120K triggers/sec at `:00:00`**, this collapses catastrophically for four reasons:
1. **B-Tree Index Latch Storms:** Every trigger updates `next_run_at` (deleting from the left edge of the B-tree and inserting into the right edge), causing massive page splits and buffer-pool lock contention.
2. **MVCC Vacuum Death Spiral:** Updating 120K rows/sec generates 120K dead tuples/sec. Postgres `autovacuum` falls behind, index bloat explodes 10x, and `SKIP LOCKED` begins scanning millions of dead/locked heap tuples—trigger jitter spikes from `< 1s` to `> 45s`.
3. **Thundering Herd Read Spike:** Polling at `:00:00` hits disk at the exact millisecond peak load arrives.
4. **Polling Interval vs. Jitter Trade-off:** Tight 100ms polling melts DB CPU; loose 5s polling violates our `< 1s` trigger jitter SLO.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Postgres Polling (`FOR UPDATE SKIP LOCKED`)** | Trivial to build; strong ACID state in one DB. | B-tree contention + MVCC bloat kills throughput above ~2K–5K triggers/sec; high polling CPU. | Small apps (`< 1M` jobs, `< 1K/sec`). |
| **B. Redis `ZSET` Polling (`ZRANGEBYSCORE`)** | Very fast in-memory reads; low latency. | 100M jobs = 15–25 GB RAM (expensive & volatile); RDB/AOF durability gaps (RPO > 0); single-threaded hot keys at `:00:00`. | Ephemeral short-term timers, not durable SaaS. |
| **C. Cloud Delay Queues (SQS / RabbitMQ)** | Managed delivery and visibility timeouts. | SQS caps delay at 15 min; impossible to cancel/update arbitrary jobs by `job_id` efficiently. | Short retry delays only. |
| **D. Time-Bucketed Sharded LSM Store + Leader-Owned Hierarchical Timing Wheels** | Sequential scans; zero MVCC vacuum bloat (TTL drops old buckets); `< 50ms` RAM firing absorbs 120K/sec `:00:00` cliffs cleanly. | Requires shard leader election (etcd/Raft) + checkpointed cursor recovery on leader failover. | **Chosen Approach** (100M+ jobs, 100K+/sec). |

#### Concrete Mechanics
1. **Time-Bucketed Sharding `(bucket_minute, shard_id)`:** Every trigger is written to an LSM store (ScyllaDB/Cassandra/DynamoDB) partitioned by `(floor(fire_at_ms / 60000), shard_id)` with clustering order `(fire_at_ms ASC, job_id ASC)`. Instead of random updates across a giant B-tree, writes append to future minute buckets, and expired minute buckets vanish cheaply via partition TTL. At 128 shards, even a 1.2M-job `:00` minute bucket averages only ~9,375 rows (~2 MB) per shard partition!
2. **Leader-Owned Hierarchical Timing Wheel (Hashed Wheel Timer):**
   - Each of the 128 shards has a single active **Shard Scheduler Leader** elected via **etcd** lease (with a strictly monotonic `leader_epoch`).
   - At `T - 60s`, the leader executes **one sequential range read** for `(bucket_minute = T+1, shard_id)` and inserts lightweight 128-byte nodes into a 2-level **Hierarchical Timing Wheel** (a 60-slot Minute Wheel cascading into a 60-slot Second Wheel with `O(1)` insert and `O(1)` tick advancement).
   - Because triggers are already resident in RAM before `:00:00`, firing 940 triggers/sec per shard takes `< 5ms` of CPU—guaranteeing **`< 1s` p99 jitter** even during 24x top-of-the-hour bursts!
3. **Crash-Safe Watermark Checkpointing:** As the leader advances each 1-second slot and flushes triggers to Kafka (with deterministic message keys), it checkpoints `(bucket_minute, last_dispatched_fire_at_ms, last_job_id)` to etcd/DB every 200ms. If the leader dies mid-minute, the standby takes over the shard lease within ~3s, reads the bucket starting from `last_dispatched_fire_at_ms`, and replays only the tiny uncheckpointed slice (downstream dedup absorbs any duplicate).

```text
[ScyllaDB: (bucket_min=T+1, shard=42)] --(1 sequential scan @ T-60s)-->
                                                                      |
   +------------------------------------------------------------------+
   v
+------------------------------------------------------------------------+
| Shard 42 Leader (etcd epoch=19) -- In-Memory Hierarchical Timing Wheel |
|                                                                        |
|  Minute Wheel (60 slots):  [m0] -> [m1: T+1] -> [m2] ... [m59]         |
|                                       | (cascade @ T+00:00)            |
|                                       v                                |
|  Second Wheel (60 slots):  [s00]*->[s01]->[s02]-> ... ->[s59]          |
|                             |  (O(1) tick every 100ms / 1s)            |
|                             v                                          |
|              Linked list of due triggers -> Publish to Kafka           |
|              Checkpoint (bucket_min, fire_at_ms, job_id) every 200ms   |
+------------------------------------------------------------------------+
```

---

### Deep Dive 2: At-Least-Once vs. Effectively-Once Execution (Leases, Fencing & Idempotency)

#### The Bottleneck & Failure Scenario
True "Exactly-Once Execution" across an asynchronous network is mathematically impossible (the Two Generals Problem). Two classic failure modes break naive schedulers:
1. **The Zombie Worker (GC Pause / Network Partition):** Worker A leases `job_9a72f1` for 30s. At `t=20s`, Worker A hits a 25-second JVM stop-the-world GC pause. At `t=30s`, the lease expires; the Dispatcher assumes Worker A died and assigns the job to Worker B. At `t=45s`, Worker A unfreezes and writes stale data to the downstream database—clobbering Worker B's newer write!
2. **Crash-After-Side-Effect:** Worker A successfully executes the business side effect (e.g., sends an invoice email or triggers a cloud snapshot deletion), then gets OOM-killed *1 millisecond before* calling `complete()` back to the scheduler. The lease expires and Worker B re-runs the job, causing a duplicate side effect.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. At-Most-Once (Fire & Forget)** | Lowest latency; zero lease state overhead. | Silent data loss whenever a worker crashes or drops a packet. | Best-effort metrics scraping / cache warming. |
| **B. At-Least-Once + Visibility Timeout Only** | Guarantees eventual completion; simple worker code. | Vulnerable to zombie overwrites and crash-after-side-effect duplicates. | Naturally idempotent tasks (e.g., `SET status = X`). |
| **C. Distributed 2PC (XA Transactions)** | Atomic across scheduler & target in theory. | External webhooks/APIs don't support 2PC; coordinator failure blocks locks indefinitely. | Never for distributed job execution. |
| **D. At-Least-Once Transport + Monotonic Fencing Tokens + Deterministic Idempotency Keys** | Eliminates zombie corruption AND crash-after-side-effect duplicates; works across HTTP/gRPC/DB targets. | Requires downstream target (or worker outbox) to enforce `fencing_token` / `idempotency_key` check. | **Chosen Approach** (Effectively-Once gold standard). |

#### Concrete Mechanics
1. **Clear Responsibility Boundary:** The scheduler guarantees **At-Least-Once delivery** and supplies two cryptographic/logical primitives on every attempt:
   - **`fencing_token`:** A strictly monotonically increasing `BIGINT` generated per job (or from the shard leader's `(leader_epoch << 32) | seq`) incremented every time a new lease is granted.
   - **`idempotency_key`:** A deterministic business identity `"{job_id}:{scheduled_epoch}"` that stays **identical across all retries** of the same logical firing, but changes on the next cron tick.
2. **Defeating Zombie Workers (Fencing Check):** When the worker writes to a stateful downstream resource (e.g., storage engine, billing DB, Rubrik catalog), it passes `fencing_token`. The downstream store rejects any write where `incoming_token < last_seen_token` (`409 Conflict / STALE_FENCING_TOKEN`).
3. **Defeating Crash-After-Side-Effect (Atomic Dedup Ledger):** Downstream services (or worker-side SDKs) record `idempotency_key` in the **same local ACID transaction** as the business mutation (`INSERT INTO processed_jobs (idempotency_key) ... ON CONFLICT DO NOTHING`). If Worker A committed the side effect and crashed before ACKing the scheduler, Worker B's retry hits the `UNIQUE` key, skips re-executing the side effect, and returns `200 OK (ALREADY_PROCESSED)` so the scheduler closes the job cleanly.

```text
Scheduler/Dispatcher    Worker A (Zombie)       Worker B         Downstream DB
        |                      |                   |                   |
        |--Lease(tok=41,key)-->|                   |                   |
        |                      |--[35s GC PAUSE]   |                   |
        | (t=30s Lease Expire) |                   |                   |
        |--Lease(tok=42,key)---------------------->|                   |
        |                      |                   |--Write(tok=42,--->|
        |                      |                   |   key=j1:17979)   |
        |                      |                   |<--200 OK (Saved)--|
        |                      | [Wakes up!]       |                   |
        |                      |--Write(tok=41,key)------------------->|
        |                      |<--409 REJECT (41 < 42 & key exists)---|
        |<--Complete(tok=42)-----------------------|                   |
```

---

### Deep Dive 3: Multi-Tenant Noisy-Neighbor Isolation & Priority Lanes

#### The Bottleneck & Failure Scenario
In Salesforce, AWS EventBridge, or Rubrik SaaS, 100,000 tenants share the scheduler infrastructure. Imagine Tenant MegaCorp accidentally uploads a misconfigured batch that schedules **2,000,000 jobs for `00:00:00 UTC`**. In a naive shared FIFO queue:
- MegaCorp's 2M triggers pack every Kafka partition ahead of other tenants' `00:00:00` jobs.
- MegaCorp's slow webhook endpoints tie up 100% of the shared Worker Fleet threads.
- Ten thousand small tenants experience **15-minute trigger lag** on mission-critical `P0` payment and security jobs, blowing our `< 1s` jitter SLO.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Shared FIFO Queue** | Simplest operations; highest bin-packing utilization. | Complete noisy-neighbor meltdown; head-of-line blocking across tenants and priorities. | Single-tenant internal tools. |
| **B. Dedicated Queue + Worker Pool per Tenant** | Perfect physical isolation. | Operationally unmanageable at 100K tenants (millions of idle partitions/pods; massive cost). | Top 10 VIP regulated enterprise tenants only. |
| **C. Priority Lanes + Shuffle Sharding + Hierarchical Fair Queuing (DRR)** | Bounds blast radius mathematically; guarantees P0 latency; sub-linear cost for 100K tenants. | Moderate dispatcher complexity (per-tenant concurrency/rate accounting in Redis/local state). | **Chosen Approach** (AWS/Salesforce pattern). |

#### Concrete Mechanics
1. **Priority Lanes (Vertical Isolation):** Partition Kafka topics and Worker Pools by strict priority tier: `P0` (Interactive / SLA-critical, reserved 40% headroom), `P1` (Standard business cron, 45%), and `P2` (Bulk analytics/backfills, 15%). A `P2` midnight storm can never delay a `P0` job.
2. **Shuffle Sharding (Horizontal Blast-Radius Containment):** Rather than mapping all tenants onto the same shared dispatcher cells, run e.g. `N = 32` virtual worker/dispatcher cells and assign each tenant a deterministic random subset of `K = 4` cells (`C(32, 4) = 35,960` unique combinations). Even if MegaCorp saturates all 4 of its assigned cells, the probability that another tenant shares *all 4* cells is `1 / 35,960` (~0.0028%)—meaning 99.99%+ of tenants retain unaffected healthy capacity on their other cells!
3. **Hierarchical Token Bucket & Deficit Round Robin (DRR):** Each tenant has a contracted `max_triggers_per_sec` and `max_inflight_concurrent_jobs` quota enforced via distributed Token Buckets at the Dispatcher. If Tenant MegaCorp exhausts its quota, its excess triggers are **parked in a tenant-specific overflow delay bucket** (re-scheduled +5s/+10s ahead) instead of blocking the shared Kafka consumer thread for other tenants.

```text
               +-------------------------------------------+
               | Kafka Priority Topics (P0 | P1 | P2)      |
               +--------------------+----------------------+
                                    |
               +--------------------+----------------------+
               | Fair-Queued Dispatcher (DRR + Token Bkt)  |
               | - Tenant quota OK? -> Route to K=4 cells  |
               | - Tenant over quota? -> Defer to overflow |
               +------+-----------------------------+------+
                      | (Shuffle-Sharded Cells)     |
         +------------+------------+                v (Excess throttled)
         v            v            v          +-----+----------------+
     [Cell 01]    [Cell 02] .. [Cell 32]      | Overflow Delay Queue |
     (Tenant A,   (Tenant B,   (Tenant A,     | (Backpressure only   |
      Tenant C)    Tenant C)    Tenant D)     |  for offending org!) |
                                              +----------------------+
```

---

### Deep Dive 4: Cron Semantics, DST / Leap-Year Edge Cases & Misfire Policies

#### The Bottleneck & Failure Scenario
Calendar scheduling is deceptively treacherous. Engineers routinely get burned by four production bugs:
1. **Daylight Saving Time (DST) Gaps & Ambiguities:** A job scheduled for `"0 30 2 * * *"` in `America/New_York`:
   - On **Spring Forward** (clocks jump `01:59:59 -> 03:00:00`), `02:30` *never exists*! Does the job silently vanish for the day?
   - On **Fall Back** (clocks repeat `01:00–01:59`), a job at `01:30` matches *twice*! Naive local-time evaluators double-fire it!
2. **Government `tzdata` Changes:** If a user schedules a cron job 6 months out and their country cancels DST next month, the precomputed UTC `next_fire_at_ms` stored in our Time-Bucket DB is now **1 hour wrong**.
3. **Leap Years & Short Months:** A monthly job on day `31` or annual job on `Feb 29` must have explicit, documented clamping semantics (e.g., `L` last-day token vs skipping non-existent dates).
4. **Misfires After Outages or Backlogs:** Suppose a regional network outage pauses dispatch for 3 hours on a 30-minute cron job (6 missed ticks). When service recovers, should we unleash a **6x catch-up stampede** or run just once?

#### Trade-Off Matrix (Misfire Policies)
| Policy | Behavior After Missed Window (`NOW - fire_at > threshold`) | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **`SKIP` (Ignore)** | Discard missed ticks; wait for the next future cron slot. | Zero recovery storm; always fresh. | Misses executions during outages. | Health checks, cache refreshes, ephemeral polls. |
| **`FIRE_ONCE` (Coalesce)** | Collapse all N missed ticks into **one** immediate execution, then resume normal schedule. | Guarantees the work happens without a thundering herd. | Loses per-window granularity (e.g., hourly slices). | **Chosen Default** (Nightly reports, SLA backups, syncs). |
| **`CATCH_UP` (Replay All)** | Materialize and fire every missed `scheduled_epoch` sequentially (bounded by `max_catchup`). | Preserves every logical time window (`T1, T2, T3`). | Risk of severe backlog amplification if unbounded. | Hourly ETL / billing window rollups. |

#### Concrete Mechanics
1. **Deterministic DST Resolution Rules (Standardized Across All Shards):**
   - **Spring Forward (Non-Existent Local Time `02:30`):** Advance cleanly to the first valid instant after the gap (`03:00:00 EDT`) and fire **once**.
   - **Fall Back (Ambiguous Local Time `01:30`):** Always resolve to the **first occurrence** (pre-transition offset, `01:30:00 EDT`) and skip the second (`01:30:00 EST`). Never double-fire.
2. **Handling `tzdata` Version Bumps:** Every job stores `timezone` + `tzdata_version` (e.g., `"2026a"`). When IANA ships `"2026b"` changing DST rules for a specific zone (e.g., `America/Sao_Paulo`), an asynchronous **TZ Re-Materialization Sweeper** queries only jobs where `timezone IN (changed_zones) AND tzdata_version != '2026b'`, recomputes `next_fire_at_ms`, writes the corrected bucket entry, and bumps `job_version` (automatically invalidating the stale bucket trigger).
3. **When to Advance the Next Cron Tick (`Concurrency Policy`):**
   - For `concurrency_policy = ALLOW` (default): Advance and persist `next_fire_at_ms` **at dispatch time** (decoupled from worker duration) so a slow run never delays future ticks.
   - For `concurrency_policy = FORBID` (no overlapping runs): Do **not** let the next tick start while an active execution holds a live lease—either skip/coalesce the tick per `misfire_policy` or schedule the next run strictly upon completion.

---

### Deep Dive 5: Retry Backoff, Dead-Letter Queues (DLQs) & DAG Dependencies

#### The Bottleneck & Failure Scenario
Real workloads fail and compose into workflows:
1. **Synchronized Retry Storms:** If a downstream payment or backup API blips for 10 seconds during a `:00:00` spike, 50,000 jobs fail together. Fixed-interval retries (e.g., every 60s) create synchronized hammer waves that keep the recovering service permanently down.
2. **DAG Fan-In Race Conditions:** Enterprise jobs often form Directed Acyclic Graphs—for example, in Rubrik or ETL pipelines: `Job A (Snapshot DB)` and `Job B (Snapshot Logs)` run in parallel, and `Job C (Replicate to DR)` must trigger **once and only once** after *both* A and B succeed. If A and B finish at the exact same millisecond on different workers, naive read-modify-write checks either miss triggering C or trigger C twice!

#### Trade-Off Matrix (DAG Coordination)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Child Job Polling Parent Status** | Zero coordinator state. | Massive wasted polling load; high latency between parent finish and child start. | Legacy cron scripts only. |
| **B. Centralized Monolithic Workflow Poller** | Global view of all DAGs. | Single bottleneck; doesn't scale to millions of concurrent DAG runs. | Small batch orchestrators (`< 1K` DAGs). |
| **C. Event-Driven Atomic Countdown Latch (`pending_deps`) + Outbox** | O(1) per edge completion; zero race conditions; scales horizontally per tenant shard. | Requires cycle detection (topological sort) at DAG registration time. | **Chosen Approach** (High-scale DAG scheduling). |

#### Concrete Mechanics
1. **Zero-Thread Backoff Retries (Self-Referential Time Buckets):** When a worker reports `RETRYABLE_FAIL` (or a lease expires without heartbeat) and `attempt_no < max_retries`, we compute **Full-Jitter Exponential Backoff**:
   ```text
   delay_ms = random(0, min(max_backoff_ms, base_backoff_ms * 2^attempt_no))
   ```
   Instead of blocking a worker thread or maintaining a separate retry service, the Dispatcher simply inserts a delayed one-shot trigger into `time_bucket_triggers` at `fire_at_ms = NOW() + delay_ms` with `attempt_no + 1` and the **exact same `scheduled_epoch`** (preserving `idempotency_key`!).
2. **Poison-Pill Isolation & Replayable DLQs:** When `attempt_no == max_retries` or the worker returns `FATAL_FAIL` (e.g., `HTTP 400 Bad Request` / schema error), the execution transitions to `DLQ` and publishes the full envelope + last stack trace to a per-tenant DLQ topic/table. Tenants can inspect failures, fix downstream bugs, and invoke `POST /dlq:replay` (which resets `attempt_no` and injects back into `P2`).
3. **Race-Free DAG Fan-In via Atomic Decrement:** When a DAG run starts, every node is initialized in `dag_run_nodes` with `pending_deps = in_degree(node)` (e.g., `Job C` has `pending_deps = 2`). When any parent succeeds, the Dispatcher executes a single-shard atomic SQL transaction:
   ```sql
   UPDATE dag_run_nodes
      SET pending_deps = pending_deps - 1,
          status = CASE WHEN pending_deps = 1 THEN 'READY' ELSE status END
    WHERE tenant_id = $1 AND dag_run_id = $2 AND node_id = $3
      AND pending_deps > 0
   RETURNING pending_deps;
   ```
   Because PostgreSQL serializes row updates, **exactly one** completing parent observes `RETURNING pending_deps == 0` and writes `Job C`'s immediate trigger to the Outbox/Time-Bucket Store!

```text
  [Job A: Snapshot DB]        [Job B: Snapshot Logs]
           \                       /
            \ (OK: decr 2 -> 1)   / (OK: decr 1 -> 0! Wins atomic trigger!)
             v                   v
        +-----------------------------+
        | dag_run_nodes (Job C)       | --(Outbox -> Immediate Trigger)-->
        | pending_deps: 2 -> 1 -> 0   |
        +-----------------------------+
                                      |
                                      v
                        [Job C: Replicate to DR]
                          |                  |
                     (RETRYABLE)          (FATAL / Max Retries)
                          v                  v
              [Full-Jitter Backoff]    [Tenant DLQ Store]
              [Re-insert Time Bucket]  [Alert + Replay API]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Shard Scheduler Leader Crash** | 1/128th of jobs pause firing for that shard. | **etcd lease TTL (5s)** expires; hot standby acquires shard lease with `leader_epoch + 1`, reads last checkpointed `(bucket_min, fire_at_ms)`, hydrates the remaining minute into its Timing Wheel, and resumes in `< 5s`. |
| **Network Partition (Split-Brain Leader)** | Old leader and new leader both fire the same shard's Timing Wheel. | Old leader's etcd lease renewal fails -> self-fences immediately. Any in-flight triggers carrying the stale `leader_epoch` are rejected by the Dispatcher/Execution Store (`fencing_token` monotonicity). |
| **Time-Bucket DB Node/AZ Outage** | Pre-fetch fails for upcoming minute buckets. | ScyllaDB/Cassandra runs `RF=3` across 3 AZs with `LOCAL_QUORUM` reads/writes; a single AZ failure causes zero downtime and zero lost schedules. |
| **Top-of-Hour Worker Fleet Saturation** | Kafka lag grows; trigger jitter breaches `< 1s`. | Auto-scale stateless workers on Kafka consumer lag + scheduled predictive pre-warming at `:58:00` (2 minutes before `:00:00`!). Shed/defer `P2` lane first so `P0`/`P1` hold `< 1s` jitter. |
| **Physical Clock Skew / NTP Jump** | Jobs fire early or late across different shard leaders. | Enforce **chrony / AWS Time Sync** (`< 1ms` skew) + monotonic `CLOCK_MONOTONIC` for relative Timing Wheel ticks; alert & auto-drain any leader node whose wall-clock drift exceeds `250ms` against etcd quorum peers. |

### Resiliency & Safety Guardrails
- **Predictive Pre-Warming for Known Cliffs:** Unlike random web traffic, top-of-the-hour load is **100% predictable** because the triggers are already sitting in `time_bucket_triggers`! A lightweight lookahead estimator queries upcoming bucket counts at `T - 5 min` and pre-scales worker fleets *before* the `:00:00` cliff hits.
- **Per-Tenant Circuit Breakers & Bulkheads:** If a tenant's webhook endpoint starts returning 100% `5xx` or timing out (30s hang), a per-target circuit breaker trips fast, moving that tenant's jobs into exponential backoff so hanging HTTP sockets never exhaust shared worker thread pools.
- **Emergency Tenant Kill-Switch:** Ops can flip a single `tenant_paused` flag in etcd/Redis to immediately suspend dispatch for a runaway tenant without deleting their 100K stored schedules.

### Observability, Security & Auditability
- **Golden SLIs & P0 Alerts:**
  - *Precision:* `trigger_jitter_ms` (`actual_dispatch_ts - scheduled_epoch`) p50/p99 per priority lane (`P0` alert if p99 > 1,000ms).
  - *Correctness:* `stale_fencing_token_rejections`, `lease_expiration_rate` (detects GC pauses or undersized TTLs), `missed_bucket_count` (must be `0`), and `misfire_coalesced_count`.
  - *Health:* `dlq_ingress_rate` per tenant, `wheel_hydration_lag_ms`, and per-shard leader failover frequency.
- **End-to-End Traceability:** Inject `schedule_trace_id` at trigger creation and propagate via W3C `traceparent` headers through Kafka -> Dispatcher -> Worker -> Downstream Target so engineers can trace any single delayed or retried run end-to-end.
- **Security:** Encrypt sensitive job payloads at rest using **envelope encryption** (per-tenant KMS DEKs); sign all outbound HTTP webhook deliveries with `X-Scheduler-Signature` (HMAC-SHA256 + timestamp to block replay attacks); enforce egress allowlists/SSRF protection so tenant webhooks cannot hit internal cloud metadata IPs (`169.254.169.254`).

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you cancel or update a job that is already loaded into a Shard Leader's in-memory Timing Wheel or sitting in Kafka?**
> Never try to perform an expensive synchronous delete across ScyllaDB, RAM wheels, and Kafka partitions. Instead, update `status = 'CANCELED'` and increment `version` atomically in the Metadata DB, then broadcast a tiny `(job_id, new_version)` tombstone via Redis Pub/Sub / compacted Kafka topic. Both the Shard Leader (at wheel-fire time) and Dispatcher (before granting a lease) verify the trigger's `job_version` against their in-memory tombstone cache and drop stale triggers in O(1).

**Q2: What happens if a scheduler node's wall clock jumps backward or forward by 5 seconds due to an NTP adjustment or leap second?**
> Use **`CLOCK_MONOTONIC`** (never wall-clock `gettimeofday`) to drive Timing Wheel tick intervals so backward NTP jumps can never freeze or double-fire the wheel. Periodically compare wall-clock UTC against an external reference (chrony/PTP/AWS Time Sync with leap-second smearing). If a Shard Leader detects drift `> 250ms`, it voluntarily surrenders its etcd shard lease and drains itself so a synchronized peer takes over.

**Q3: How do you handle a recurring cron job with `concurrency_policy = FORBID` when a 5-minute job runs for 12 minutes?**
> Store an `active_execution_id` pointer (or check active `RUNNING` rows) on the job record. When the `T+5m` and `T+10m` triggers arrive at the Dispatcher, it sees an active unexpired lease and enforces the job's policy: under `FORBID + SKIP`, those ticks are marked `SKIPPED_OVERLAP` and dropped; under `FORBID + FIRE_ONCE`, a single `pending_coalesced = true` flag is set so the job fires once immediately upon the 12-minute run's completion; under `REPLACE`, the Dispatcher revokes the old lease (issuing a higher `fencing_token`) and launches the new run.

**Q4: Why not just use Kafka's native topics or Redis `ZSET` as the primary storage for 100M scheduled jobs?**
> Kafka is an append-only log ordered by *ingestion time*, not *execution time*—delaying a job by 30 days requires scanning or re-publishing across arbitrary delay-tier topics and makes mid-flight updates/cancellations painful. Redis `ZSET` holds 100M jobs purely in expensive volatile RAM (~20+ GB), risks data loss on primary crash (async replication breaks `RPO = 0`), and turns `:00:00` range pops into a single-threaded bottleneck. Time-bucketed LSM storage + 2-minute RAM pre-hydration combines disk durability with RAM dispatch speed.

**Q5: How do you support 100K tenants scheduling high-frequency 1-second or 5-second recurring heartbeats without hammering the Time-Bucket DB?**
> Distinguish **short-horizon high-frequency timers** (`interval <= 60s`) from **long-horizon cron/delayed jobs**. High-frequency heartbeats bypass per-tick Time-Bucket DB writes: the Shard Leader keeps the recurring spec pinned directly in its in-memory Timing Wheel and re-enqueues the next tick in RAM while only checkpointing liveness/offset periodically to durable storage (falling back to DB hydration on leader failover).

**Q6: How do you add nodes and rebalance the 128 shards without dropping or double-firing jobs in the active minute bucket?**
> Decouple **logical shards** (e.g., 1,024 virtual shards) from **physical nodes** (e.g., 32 scheduler pods, each owning 32 virtual shards). Rebalancing is simply an etcd lease handoff of individual virtual shards—no data migration in ScyllaDB is needed! During handoff, the old pod finishes its current 200ms checkpoint, releases the shard lease, and the new pod acquires it with `leader_epoch + 1`, hydrating from the exact checkpointed `(bucket_minute, fire_at_ms)` with zero missed jobs and fenced against duplicates.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | **Sharded Metadata DB** (specs/leases/DAGs) + **Time-Bucketed LSM Store** (`(bucket_min, shard_id)`) + **Leader-Owned Hierarchical Timing Wheels** + **Priority Kafka Lanes** + **Fair-Queued Dispatcher**. |
| **Beating `:00:00` Cliffs (`< 1s` Jitter)** | Abandon `FOR UPDATE SKIP LOCKED` polling (B-tree + MVCC death); pre-fetch `T+1` minute buckets sequentially into **in-memory Timing Wheels** (~6 MB/shard) + predictive worker pre-warming at `:58:00`. |
| **Effectively-Once Execution** | **At-Least-Once** dispatch + lease heartbeat + monotonic **`fencing_token`** (blocks zombie workers) + deterministic **`idempotency_key = job_id:scheduled_epoch`** (blocks crash-after-side-effect duplicates). |
| **Multi-Tenant Isolation** | Vertical **Priority Lanes** (`P0/P1/P2`) + horizontal **Shuffle Sharding** (`K=4` of `N=32` cells) + **DRR / Token Buckets** with per-tenant overflow delay queues. |
| **Cron, DST & Misfires** | Store `cron_expr + IANA_tz + tzdata_version`; Spring Forward -> fire once at transition; Fall Back -> fire first occurrence only; explicit `SKIP` / `FIRE_ONCE` (default) / bounded `CATCH_UP`. |
| **Retries, DLQ & DAGs** | **Full-jitter exponential backoff** re-inserted as delayed bucket entries (zero sleep threads); poison-pill **DLQs** with replay; **atomic `pending_deps - 1`** SQL countdown latch for race-free DAG fan-in. |
| **O(1) Cancellation** | Bump `job_version` in Metadata DB + broadcast lightweight tombstone; Wheel & Dispatcher drop stale triggers before execution. |
