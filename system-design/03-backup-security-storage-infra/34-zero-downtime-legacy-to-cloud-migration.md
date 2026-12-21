# Design a Zero-Downtime Legacy-to-Cloud Cache or Database Migration Architecture

> **Target Context:** Cloud Modernization & Infrastructure (Salesforce, Intuit, JPMorgan Chase, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Zero-Downtime Legacy-to-Cloud Migration Architecture moves mission-critical, multi-terabyte OLTP databases (e.g., on-premises Oracle, SQL Server, or monolithic PostgreSQL) and ultra-high-QPS caching clusters (Memcached / legacy Redis) into cloud-native sharded databases (e.g., Amazon Aurora, Cloud Spanner, CockroachDB, DynamoDB) and managed cloud caches (ElastiCache / Valkey) **while serving 100% live production traffic with zero data loss and near-zero downtime**. Unlike offline ETL pipelines where a Sunday maintenance window is acceptable, Tier-0 banking, tax, CRM, and e-commerce workloads cannot go dark for 28 hours while 20 TB copies across a WAN.

Three core architectural tensions make live stateful migration one of the hardest problems in distributed infrastructure:

1. **Zero Data Loss & Split-Brain Prevention vs. Zero Write Downtime:** Keeping legacy and cloud stores synchronized across a high-latency on-prem-to-cloud link (`10–30 ms` RTT) without sacrificing ACID consistency is tricky. Synchronous cross-WAN writes destroy OLTP tail latency; asynchronous replication introduces replication lag and cutover race windows where in-flight writes can be dropped or applied out of order.
2. **Fast Historical Backfill vs. Production Stability:** Copying 20 TB of historical rows while production serves 250K QPS creates a fierce resource tug-of-war. Scanning too aggressively saturates legacy disk IOPS, buffers, and WAN links, causing customer outages; throttling too conservatively stretches the migration into weeks, ballooning schema drift and operational risk.
3. **Instant Safe Rollback vs. Irreversible Post-Cutover Writes:** Moving traffic to the cloud is only half the battle. If a subtle cloud query-plan regression or cold-cache stampede surfaces three hours *after* cutover, rolling back blindly discards three hours of live customer mutations—unacceptable for regulated financial or SaaS records.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Live Online Historical Backfill + Continuous Delta Sync:** Migrate multi-TB historical tables and active working sets without locking production tables or requiring extended downtime windows.
2. **Automated Verification & Drift Detection:** Continuously compare live read responses (Dark Reads / Shadow Traffic) and cold historical datasets (checksum sweeps) between legacy and cloud, surfacing schema, dialect, or replication drift before cutover.
3. **Progressive Traffic Shifting (Strangler Fig):** Decouple read migration from write migration, enabling tenant-by-tenant or percentage-based canary read ramps (`1% -> 10% -> 50% -> 100%`) before switching the write authority.
4. **Atomic Cutover & Instant Zero-Loss Rollback:** Transition write authority to the cloud within a sub-second to single-digit-second bounded window while maintaining a live **Reverse Replication** safety net so rolling back hours or days later loses zero writes (`RPO = 0`).
5. **Zero-Downtime Cache Warming & Migration:** Migrate live caching clusters without triggering a cold-start database stampede, preserving TTL semantics and mitigating stale-read anomalies.
6. **Schema & ID-Generation Transformation:** Support non-1:1 migrations—transforming monolithic sequences, triggers, and joins into cloud-native sharded schemas and collision-free distributed IDs.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Data Correctness (Top Priority)** | **RPO = 0** (zero lost writes across cutover and rollback); **100% row-level parity** verified before write cutover. |
| **Cutover Downtime (RTO)** | **Zero read downtime**; write pause **`<= 2 seconds`** (or `< 500 ms` per shard/tenant cohort) during authoritative primary swap. |
| **Latency Impact on Prod** | Migration overhead adds **`< 2 ms` p99** to legacy OLTP reads/writes and **`< 0.5 ms` p99** to cache operations; prod DB CPU/IOPS headroom kept **`>= 60%`**. |
| **Replication Lag** | Steady-state Change Data Capture (CDC) lag **`< 500 ms` p99** during normal load; drained to **`0 ms` (LSN parity)** at cutover barrier. |
| **Rollback Readiness** | Triggerable in **`< 60 seconds`** for at least **7–14 days** post-cutover with zero write loss. |
| **Security & Compliance** | End-to-end mTLS + KMS envelope encryption over private WAN (AWS Direct Connect / Azure ExpressRoute); PII redacted in diff logs; immutable SOX/PCI audit log of every phase transition. |

### Out of Scope
- Migrating offline petabyte data lakes / cold Hadoop warehouses (covered by batch object transfer / Snowball workflows).
- Active-active multi-master conflict resolution for permanent cross-cloud operation (our system uses single-writer primary authority at every instant, even during cutover and rollback).
- Rewriting legacy UI frontends (we assume application services talk through a Data Access Layer or proxy abstraction).

---

## 3. Back-of-the-Envelope Estimations

Assume a flagship enterprise modernization at **Intuit / JPMorgan Chase / Salesforce** scale: migrating a **20 TB on-premises OLTP monolith** (40B rows across 120 tables) and a **1.5 TB on-premises cache cluster** into a cloud-native sharded DB and managed Valkey/Redis cluster over redundant **2 × 10 Gbps Direct Connect** links (20 Gbps aggregate = `2.5 GB/s` theoretical, **`1.5 GB/s` safe usable ceiling**).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Legacy OLTP Dataset** | 40B rows × ~500 B avg (with indexes ~28 TB raw) | **20 TB logical data** |
| **Live OLTP Traffic** | 50K write TPS + 200K read QPS (peak 2x) | **250K QPS avg / 500K peak** |
| **CDC WAL Generation** | 50K writes/s × 1 KB WAL + envelope (peak 100K/s) | **50 MB/s avg / 100 MB/s peak** |
| **Backfill Speed Budget** | Capped at 200 MB/s logical (~15% WAN, safe IOPS) | **20 TB / 200 MB/s ≈ 28 hours** |
| **CDC Buffer Retention** | 48h safety buffer in Kafka (3x RF) at 50 MB/s avg | **~26 TB Kafka disk** |
| **Shadow Read Bandwidth** | 10% sampled dark reads (20K QPS × 2 KB) | **~40 MB/s WAN + Cloud load** |
| **Live Cache Cluster** | 1.5 TB RAM (~3B keys × 500 B), 99% hit ratio | **2M QPS (1.8M R / 200K W)** |
| **Cache Cold-Flip Impact** | 2M QPS × (100% miss) -> hits DB directly | **2M QPS DB storm (10x limit!)** |
| **Cache Write-Mirror BW** | 200K cache writes/s × 500 B | **~100 MB/s async WAN** |

### Architectural Implications
- **Stop-the-World is Mathematically Impossible:** Copying 20 TB at a safe 200 MB/s takes **~28 hours** (and closer to **48–72 hours** with index builds, cloud compaction, and peak-hour throttling). Therefore, **online CDC delta capture MUST start before backfill begins**, buffering deltas in Kafka so the cutover window only drains milliseconds of tail lag rather than 20 TB.
- **Read Replicas & AIMD Throttling Protect Prod OLTP:** Reading 200 MB/s (`~400K rows/s`) from the primary legacy DB would blow out buffer pools and spike customer p99 latency. Backfill must scan a dedicated **legacy standby/read replica** with dynamic AIMD throttling tied to primary/replica health signals.
- **Cold Cache Cutover Guarantees a Total Outage:** A 99% hit rate on 2M cache QPS means the DB normally sees only 20K cache-miss QPS alongside direct queries. Flipping to an empty cloud cache unleashes **2M QPS** onto a database provisioned for 200K QPS—instant cascading failure. Warm-up via snapshot seeding, async write-mirroring, and dark-read hydration is mandatory.

---

## 4. Core Entities & Data Model

A zero-downtime migration introduces two distinct data planes: the **Migration Control Plane Metadata** (which coordinates phases, fencing tokens, watermarks, and drift audits) and the **Transformed Business Data Model** (mapping the legacy monolith onto cloud shards).

### Storage Engine Selection
| Component | Engine | Why |
| :--- | :--- | :--- |
| **Migration Control Plane & Epoch Fencing** | **etcd / ZooKeeper** (Consensus) + **PostgreSQL** (Audit & Checkpoints) | Linearizable compare-and-swap (CAS) for monotonically increasing `migration_epoch` fencing tokens; durable SQL state for millions of resumable backfill chunk checkpoints and drift logs. |
| **CDC Transport & Replay Buffer** | **Apache Kafka** (Partitioned by `shard_key` / `pk_hash`) | Decouples legacy WAL extraction from cloud ingestion; preserves strict per-key write ordering; provides 48–72h replayability during target outages or transformer bug fixes. |
| **Cloud OLTP Target** | **Sharded PostgreSQL / Aurora / CockroachDB / Spanner** | Horizontal write scalability beyond a single monolith; co-locates tenant/account entities under a composite shard key for single-shard ACID transactions. |
| **Cloud Cache Target** | **Managed Redis / Valkey Cluster** | Sub-millisecond p99 reads, hash-slot sharding across nodes, native `PTTL` preservation, and non-blocking replica sync. |

### Concrete Schema Outline (Control Plane Metadata)

```sql
-- 1. Migration Job & Phase State Machine (Per table-group or tenant cohort)
CREATE TABLE migration_jobs (
  job_id              UUID        PRIMARY KEY,
  cohort_name         VARCHAR(64) NOT NULL UNIQUE, -- e.g., "ledger_shard_01"
  phase               VARCHAR(32) NOT NULL, -- EXPAND|SYNC|DARK_READ|CANARY|CUTOVER|SOAK|CONTRACT
  active_write_target VARCHAR(16) NOT NULL, -- LEGACY | CLOUD | FROZEN
  read_cloud_pct      SMALLINT    NOT NULL DEFAULT 0, -- 0..100
  shadow_read_pct     SMALLINT    NOT NULL DEFAULT 0, -- 0..100
  migration_epoch     BIGINT      NOT NULL DEFAULT 1, -- Monotonic fencing token!
  cutover_lsn_legacy  VARCHAR(64),          -- Exact legacy LSN at cutover barrier
  cutover_lsn_cloud   VARCHAR(64),          -- Exact cloud LSN where reverse CDC starts
  version             BIGINT      NOT NULL DEFAULT 1, -- Optimistic CAS lock
  updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Resumable Online Backfill Checkpoints (Range-chunked by PK)
CREATE TABLE backfill_chunks (
  job_id              UUID        NOT NULL,
  table_name          VARCHAR(64) NOT NULL,
  chunk_id            BIGINT      NOT NULL,
  pk_range_start      VARCHAR(128) NOT NULL,
  pk_range_end        VARCHAR(128) NOT NULL,
  snapshot_lsn        VARCHAR(64) NOT NULL, -- Consistent snapshot watermark T0
  status              VARCHAR(16) NOT NULL, -- PENDING|RUNNING|DONE|FAILED
  rows_copied         BIGINT      DEFAULT 0,
  checksum_sha256     CHAR(64),             -- Chunk fingerprint for drift sweeps
  lease_until         TIMESTAMPTZ,
  PRIMARY KEY (job_id, table_name, chunk_id)
);

-- 3. Drift Audit & Auto-Repair Log
CREATE TABLE drift_audit_log (
  drift_id            UUID        PRIMARY KEY,
  job_id              UUID        NOT NULL,
  source              VARCHAR(16) NOT NULL, -- SHADOW_READ | MERKLE_SWEEP
  entity_key          VARCHAR(128) NOT NULL,
  diff_type           VARCHAR(24) NOT NULL, -- MISSING_IN_CLOUD|VALUE_MISMATCH|EXTRA_IN_CLOUD
  legacy_hash         CHAR(64),
  cloud_hash          CHAR(64),
  redacted_diff_json  JSONB,                -- PII-scrubbed field-level delta
  recheck_attempts    SMALLINT    DEFAULT 0,
  status              VARCHAR(16) NOT NULL, -- PENDING_RECHECK|CONFIRMED|AUTO_REPAIRED|FALSE_POS
  detected_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 4. Cloud Target Replication Guard & Loop Prevention Metadata (Embedded per row/tx)
-- Every migrated cloud table carries lightweight metadata (or a sidecar tx marker table):
--   _mig_lsn    BIGINT   -- Source LSN/timestamp preventing stale backfill overwrites
--   _mig_origin CHAR(1)  -- 'L' (Forward CDC from Legacy) | 'C' (Native Cloud Write)
```

> **Why `_mig_lsn` and `_mig_origin` are essential:** `_mig_lsn` guarantees that a slow backfill worker copying an old row from `T0` can **never** overwrite a newer CDC mutation from `T0 + 5 min` (`WHERE target._mig_lsn < excluded._mig_lsn`). Meanwhile, `_mig_origin` (or a dedicated transaction marker table read by CDC) stops **infinite ping-pong replication loops** once Reverse CDC is turned on after cutover.

---

## 5. API & System Interface Contract

Control Plane APIs enforce strict RBAC, dual-approval for cutover/rollback actions, optimistic concurrency (`If-Match`), and `Idempotency-Key` headers.

### 1. Advance Migration Phase (With Automated Pre-Flight Gates)
```http
POST /v1/migrations/{job_id}/phases:advance
Idempotency-Key: adv_job42_to_canary_01
If-Match: "epoch-4"
```
**Request:**
```json
{
  "target_phase": "CANARY_READ",
  "read_cloud_pct": 10,
  "shadow_read_pct": 25,
  "require_gates": {
    "max_cdc_lag_ms": 250,
    "max_confirmed_drift_count": 0,
    "min_cloud_cache_hit_ratio": 0.96
  }
}
```
**Response (`200 OK` or `412 Precondition Failed` if any gate fails):**
```json
{
  "job_id": "job_42",
  "phase": "CANARY_READ",
  "migration_epoch": 5,
  "gate_snapshot": {
    "cdc_lag_ms": 84,
    "confirmed_drift_count": 0,
    "cloud_cache_hit_ratio": 0.984
  }
}
```

### 2. Execute Atomic Write Cutover
```http
POST /v1/migrations/{job_id}/cutover:execute
Idempotency-Key: cutover_job42_20261221
If-Match: "epoch-8"
```
**Request:**
```json
{
  "max_write_freeze_ms": 2000,
  "enable_reverse_cdc": true,
  "revoke_legacy_app_write_role": true,
  "abort_on_lag_drain_timeout": true
}
```
*If the CDC tail fails to drain to `LSN parity` within `max_write_freeze_ms`, the orchestrator automatically aborts, unfreezes Legacy writes, and returns `409 Conflict` with zero user impact.*

### 3. Execute Instant Zero-Loss Rollback
```http
POST /v1/migrations/{job_id}/rollback:execute
Idempotency-Key: rollback_job42_inc991
```
**Request:**
```json
{
  "reason": "cloud_p99_regression_order_lookup",
  "max_write_freeze_ms": 3000,
  "require_reverse_cdc_drain": true
}
```
*Drains the Reverse CDC queue back into Legacy until Cloud LSN parity is reached, increments `migration_epoch`, re-enables Legacy write roles, and flips the DAL/Proxy back to Legacy with **RPO = 0**.*

### 4. Dynamic Backfill & Shadow Throttle Control (AIMD Override)
```http
PUT /v1/migrations/{job_id}/throttles
```
```json
{
  "backfill_max_mb_per_sec": 200,
  "backfill_aimd_enabled": true,
  "prod_db_cpu_ceiling_pct": 65,
  "shadow_read_timeout_ms": 150,
  "shadow_circuit_breaker_err_pct": 1.0
}
```

### 5. Internal DAL / Migration Proxy Routing Contract
Every application service interacts with a thin **Migration-Aware Data Access Layer (DAL)** or sidecar proxy that watches `etcd` for live routing config (`< 50 ms` propagation) and tags every DB/cache request with `X-Migration-Epoch: <epoch>`. Any DB call carrying a stale epoch is rejected immediately—eliminating split-brain zombie writers.

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture decouples application code from physical storage via a **Migration Proxy / DAL** and establishes two asymmetric replication rails across the WAN: a **Forward Pipeline** (CDC + Throttled Backfill) to hydrate the cloud, and a **Reverse Pipeline** pre-wired to guarantee zero-loss rollback.

```text
                       +----------------------------+
                       |   Application Services     |
                       |  (Orders, Ledger, Users)   |
                       +-------------+--------------+
                                     |
                       +-------------v--------------+
                       | Migration Proxy / Thin DAL |<--+ Control Plane
                       | (Epoch Fence, Dark Reads,  |   | (Orchestrator,
                       |  Cache Mirror, Traffic %)  |   |  etcd Epochs,
                       +------+--------------+------+   |  AIMD Throttler)
                              |              |          +--------+
         [On-Premises DC]     |              | [Cloud Region]    |
   +--------------------------+--+        +--+-------------------+------+
   |                          v  |        |  v                          |
   |  +------------+   +------+--+        +--+------+   +------------+  |
   |  | Legacy     |   | Legacy  |        | Cloud   |   | Cloud      |  |
   |  | Cache      |   | OLTP DB |        | Sharded |   | Cache      |  |
   |  | (1.5 TB)   |   | (20 TB) |        | OLTP DB |   | (Valkey)   |  |
   |  +------------+   +--+---+--+        +--+---+--+   +------------+  |
   |                      |   |              ^   |                      |
   |          (Standby)   |   | WAL          |   | WAL (Post-Cutover)   |
   |       +--------------+   |              |   +---------------+      |
   |       v                  v              |                   v      |
   |  +----+------+    +------+------+       |            +------+----+ |
   |  | Backfill  |    | Forward CDC |       |            | Reverse   | |
   |  | Scanner   |    | (Debezium)  |       |            | CDC       | |
   |  +----+------+    +------+------+       |            +------+----+ |
   +-------+------------------+--------------+-------------------+------+
           |  (Direct Connect | WAN: mTLS)   |                   |
           +--------+---------+              |                   |
                    v                        |                   |
          +---------+---------+       +------+------+     +------+------+
          | Kafka Migration   +------>| Transformer |     | Reverse     |
          | Bus (Key-Ordered) |       | & Applier   |     | Applier     |
          +-------------------+       | (LSN Guard) |     | (To Legacy) |
                                      +-------------+     +-------------+
          +-------------------------------------------------------------+
          | Verification Plane: Shadow Diff Engine + Merkle Sweeper     |
          +-------------------------------------------------------------+
```

### Write Path Walkthrough
1. **Pre-Cutover (Phases 1–4 — Legacy is Primary):**
   - Application writes hit the **Migration Proxy / DAL**, which validates `migration_epoch` and executes the ACID write synchronously against the **Legacy OLTP DB** (zero WAN latency added to user requests).
   - Legacy commits to its Write-Ahead Log (WAL / Oracle Redo / Binlog). **Forward CDC** tails the WAL asynchronously, wraps each mutation with its source `LSN` and `_mig_origin = 'L'`, and publishes to **Kafka** partitioned by `shard_key`.
   - The **Transformer & Applier** consumes Kafka in strict per-key order, applies schema/ID transformations, and executes an idempotent LSN-guarded `UPSERT` into the **Cloud Sharded DB**.
2. **Post-Cutover (Phases 5–6 — Cloud is Primary):**
   - After the brief atomic cutover barrier bumps `migration_epoch`, the Proxy routes all writes synchronously to the **Cloud Sharded DB** (`_mig_origin = 'C'`).
   - **Reverse CDC** tails Cloud WAL, filters exclusively for `_mig_origin = 'C'` (ignoring old Forward CDC writes), reverse-transforms records into legacy schema format, and applies them to the **Legacy OLTP DB** asynchronously. Legacy remains a hot, near-real-time standby ready for instant rollback.

### Read Path Walkthrough
1. **Dark Read Phase (Phase 3):** The Proxy reads synchronously from Legacy and returns immediately to the caller. For a sampled `X%` of requests, it asynchronously dispatches an identical **Dark Read** to Cloud (with a tight timeout and circuit breaker) and streams both `(legacy_resp, cloud_resp)` tuples to the **Shadow Diff Engine**.
2. **Canary Read Shift (Phase 4):** Once shadow diff rate hits `0.00%` and CDC lag stays `< 250 ms`, the Proxy gradually routes live reads (`1% -> 10% -> 50% -> 100%`) directly to Cloud. Critical read-your-own-writes flows stick to Legacy (or check a short-lived session LSN cookie) until write cutover completes.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture draws clean boxes, but live 20 TB migrations fail in the cracks between those boxes: backfill-vs-CDC race conditions, false-positive shadow diffs, ping-pong replication loops during rollback, cache stampedes, and ID collisions. Let's engineer through all five walls.

---

### Deep Dive 1: The 6-Phase Expand-Contract State Machine, CDC-First Replication & AIMD Throttled Backfill

#### The Bottleneck & Failure Scenario
Engineers often reach for **Application Dual-Writes** (writing to both Legacy and Cloud in the app request path) because it looks simple on a whiteboard. In production at 50K TPS across a WAN, App Dual-Writes fail catastrophically in three ways:
1. **Partial Failure Drift:** Write succeeds on Legacy, then times out across WAN to Cloud (or vice versa) with no distributed 2PC—silently diverging the two databases.
2. **Interleaved Ordering Races:** Thread A (`SET status=PAID`) and Thread B (`SET status=REFUNDED`) commit in order `A -> B` on Legacy, but arrive over the network in order `B -> A` on Cloud, leaving Cloud permanently corrupted with `PAID`.
3. **Tail-Latency & Outage Coupling:** Synchronous dual-writes add 20–50 ms WAN latency to every transaction, and a Cloud hiccup takes down on-prem production.

Conversely, when using **CDC + Online Backfill**, a subtle race arises: if Backfill reads a row's stale state from `T0`, and meanwhile a user updates that row at `T0 + 10s` (replicated via CDC), the slow Backfill worker arriving at `T0 + 12s` will **clobber the newer value with stale historical data** unless writes are strictly ordered by LSN.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Stop-the-World Dump & Restore** | Zero race conditions; trivial tooling. | 28–72 hours of total downtime for 20 TB. | Non-critical internal tools (<50 GB). |
| **B. App-Level Synchronous Dual-Write** | No CDC infra required; immediate cloud visibility. | Partial-write corruption; ordering races; WAN latency hit; couples prod uptime to cloud. | Never for mission-critical OLTP. |
| **C. Synchronous Storage-Level Mirroring** | Strong consistency. | Requires identical vendor engine; unacceptable WAN RTT penalty on commits. | Same-region, same-engine DR only. |
| **D. CDC-First Async Replication + Throttled Online Backfill (LSN-Guarded)** | Zero prod latency impact; strict WAL commit order preserved; works across heterogeneous DB engines; resumable. | Requires CDC/Kafka infra, LSN conflict guards, and brief cutover drain. | **Chosen Approach** (Salesforce, Stripe, Intuit, Amazon standard). |

#### Concrete Mechanics
1. **The 6-Phase Expand-Contract / Strangler Fig State Machine:**

```text
[1. EXPAND]       Deploy dual-compatible cloud schema + Migration Proxy
     |
     v
[2. SYNC]         Start Forward CDC at LSN T0 -> Buffer in Kafka ->
     |            Start AIMD Throttled Backfill from Standby @ T0
     v
[3. DARK READ]    0% live cloud reads; Shadow Diff + Merkle Chunk Sweeps
     |            (Gate: 0 confirmed drift, CDC lag < 250ms)
     v
[4. CANARY READ]  Ramp live reads 1% -> 10% -> 50% -> 100% on Cloud
     |            (Read-your-writes pinned until write cutover)
     v
[5. CUTOVER]      Freeze Legacy writes (<=2s) -> Drain CDC to LSN Parity
     |            -> Bump Epoch -> Cloud Primary + Reverse CDC ON
     |   \
     |    +-----(Incident? Drain Reverse CDC -> Bump Epoch -> LEGACY!)
     v
[6. CONTRACT]     Soak 7-14d -> Stop Reverse CDC -> Retire Legacy & Proxy
```

2. **Eliminating Backfill-vs-CDC Races (Watermark & LSN Fencing):**
   - **Step A:** Start Forward CDC *first* at `snapshot_lsn = T0` and hold/buffer in Kafka (or apply continuously).
   - **Step B:** Open a consistent read snapshot at `T0` on the **Legacy Standby Replica** (or chunk by PK using `SELECT ... WHERE pk BETWEEN $start AND $end ORDER BY pk LIMIT 5000`).
   - **Step C:** Every Backfill write executes an **insert-if-absent / LSN-guarded merge**:
     ```sql
     INSERT INTO cloud_orders (id, ..., _mig_lsn, _mig_origin)
     VALUES ($1, ..., $T0, 'L')
     ON CONFLICT (id) DO NOTHING; -- Never overwrite a newer CDC row!
     ```
     Meanwhile, CDC `UPDATE`/`DELETE` applies carry their real `wal_lsn > T0` and execute `ON CONFLICT (id) DO UPDATE ... WHERE cloud_orders._mig_lsn < EXCLUDED._mig_lsn`. Deletes write a lightweight **tombstone** (kept until backfill finishes) so a lagging backfill chunk cannot resurrect a deleted row!
3. **AIMD Dynamic Backfill Throttling (Zero Prod Starvation):**
   - Backfill workers poll a central **AIMD Controller** every 5 seconds.
   - The controller inspects 4 golden signals: Legacy Standby replication lag (`< 1s`), Legacy IOPS/CPU (`< 65%`), Cloud write throttle/CPU (`< 65%`), and WAN link saturation (`< 70%`).
   - **Additive Increase:** When all signals are green for 30s, increase chunk rate by `+5 MB/s` (up to `200 MB/s`).
   - **Multiplicative Decrease:** If *any* signal breaches threshold (e.g., 9:00 AM market open spike), immediately halve throughput (`rate *= 0.5`) or pause to `0 MB/s` until traffic subsides.

---

### Deep Dive 2: Dark Reads / Shadow Traffic Comparison, Automated Diffing & Drift Detection

#### The Bottleneck & Failure Scenario
Even with lossless CDC transport, **semantic drift** is rampant during legacy-to-cloud migrations: Oracle treats empty strings `''` as `NULL` whereas PostgreSQL distinguishes them; SQL Server uses case-insensitive collations by default; floating-point `DECIMAL` rounding or timestamp timezone offsets differ subtly; or a forgotten legacy trigger mutates an audit column differently than the new cloud service. Worse, comparing live queries during async replication creates **massive false-positive noise** whenever a read hits a row modified 80 ms ago that hasn't finished replicating yet.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. One-Time Full Table Dump Diff Pre-Cutover** | Simple script; catches cold rows. | Takes hours; stale immediately on live OLTP; misses query/index/serialization bugs. | Small static reference tables. |
| **B. Online Shadow Reads Only** | Tests real prod queries, indexes, latency, and app deserialization live. | Blind to cold/archived rows (90% of a 20 TB DB isn't read during a 3-day test!). | Validating hot read paths only. |
| **C. Dual-Layer Verification: Online Shadow Diff (with Lag Re-Check) + Continuous Merkle/Chunk Hash Sweeps** | Validates both live query semantics/performance AND 100% byte-level parity across all 20 TB; eliminates lag false positives. | Requires normalizer rules and background read capacity on replicas. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Latency-Isolated Dark Reads:**
   - Inside the Migration Proxy, the legacy response is returned to the caller immediately. A non-blocking goroutine/async worker clones the request onto a bounded queue (drop-if-full, `timeout = 150 ms`) and executes it against Cloud. A circuit breaker trips automatically if Cloud error rate exceeds `1%` or adds `> 1 ms` proxy overhead.
2. **Semantic Normalizer & Replication-Lag False-Positive Suppression:**
   - Before diffing, both responses pass through a **Canonical Normalizer** (sorting unordered JSON arrays/SQL result sets, normalizing timezone offsets to UTC, ignoring known volatile fields like `read_timestamp`, and validating intentional schema translations like `'' -> NULL`).
   - **Handling Async Lag:** If Legacy and Cloud disagree on `key = K`, do **not** page an engineer yet! Enqueue `(key=K, legacy_val, cloud_val)` into a **Delayed Re-Check Queue** (`delay = 2 * p99_cdc_lag`, e.g., `2 seconds`). On re-check, fetch both sides again (or compare the row's `_mig_lsn`):
     - If they now match -> classify as `FALSE_POSITIVE_LAG` (expected async noise).
     - If they still diverge -> classify as `CONFIRMED_DRIFT`, log redacted field diff to `drift_audit_log`, alert engineers, and optionally trigger an **Idempotent Auto-Repair** re-fetch from Legacy (for non-bug transient gaps).
3. **Continuous Chunk-Hash / Merkle Tree Sweep (Cold Data Parity):**
   - Shadow reads only touch the ~10% hot working set. To verify all 40B rows across 20 TB, a background **Merkle Sweeper** hashes 10,000-row primary-key ranges (`SHA256(concat_canonical_rows)`) on both Legacy Standby and Cloud Replica.
   - If a chunk hash matches, 10,000 rows are verified in one round trip. If it differs, binary-split the range (5,000 -> 2,500 -> ...) down to the exact mismatched row IDs, then pass those IDs through the 2-second lag re-check before flagging real drift.

```text
  [App Read] ---> [Migration Proxy] --(Sync)--> [Legacy DB] ---> Caller
                         |
                 (Async, Circuit-Broken)
                         v
                    [Cloud DB]
                         |
                         v
            [Canonical Normalizer & Diff]
                   /             \
               (Match)         (Mismatch)
                 v                 v
         [Metric: Parity++]  [Delayed Re-Check Queue (+2s)]
                                   |
                         (Re-query Legacy & Cloud)
                             /               \
                         (Match)          (Still Diff!)
                           v                   v
                    [Lag Noise]        [CONFIRMED DRIFT]
                                       -> Alert + Auto-Repair
```

---

### Deep Dive 3: Instant Safe Rollback via Reverse Replication & Loop Prevention

#### The Bottleneck & Failure Scenario
Cutover succeeds at 2:00 AM. Everything looks green. Then at 9:30 AM peak traffic, an obscure quarterly reporting query hits a Cloud sharded DB scatter-gather bottleneck, pushing checkout latency from 40 ms to 4 seconds. The incident commander calls for an immediate rollback.
- **Without Reverse Replication:** Legacy DB stopped receiving writes at 2:00 AM. Rolling back either **permanently destroys 7.5 hours of live financial transactions** (~1.3 billion writes!) or forces an emergency reverse-backfill that takes hours of full outage.
- **With Naive Bidirectional Replication:** Turning on Reverse CDC while Forward CDC is still warm causes an **infinite ping-pong loop** (Cloud writes row X -> Reverse CDC applies X to Legacy -> Legacy WAL emits X -> Forward CDC applies X back to Cloud -> forever!).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Point-in-Time Snapshot Fallback** | No extra infra post-cutover. | Loses all post-cutover writes (catastrophic RPO breach). | Read-only / stateless catalogs only. |
| **B. Active-Active Multi-Master** | Zero cutover freeze; both sides writable. | Conflict resolution nightmares (LWW loses financial updates); split-brain risk; double complexity. | Eventual-consistency social/CRDT apps, NOT OLTP ledgers. |
| **C. Single-Writer Cutover + Pre-Wired Reverse CDC + Origin Tagging + Epoch Fencing** | **RPO = 0** rollback in `< 60s`; strictly one writer at every instant (zero conflicts); loop-proof. | Must maintain Reverse Transformer & Legacy capacity for a 7–14 day soak period. | **Chosen Approach** (Tier-0 FinTech & SaaS). |

#### Concrete Mechanics
1. **Strict Single-Writer Authority via Monotonic Fencing Epochs:**
   - Every phase transition increments `migration_epoch` atomically in `etcd` (`Epoch 8: LEGACY` -> `Epoch 9: FROZEN` -> `Epoch 10: CLOUD` -> if rollback: `Epoch 11: FROZEN` -> `Epoch 12: LEGACY`).
   - All Migration Proxies reject writes immediately when `FROZEN` (holding/retrying lightweight client requests for up to 2 seconds so users only feel a brief pause, not an HTTP 500 error!).
   - To guard against **zombie app pods** frozen in GC pauses, the cutover script simultaneously revokes write privileges on the Legacy DB app role (`ALTER ROLE app_writer SET default_transaction_read_only = on`) while keeping only `reverse_cdc_applier` writable.
2. **Loop-Proof Reverse Replication (Origin Tagging):**
   - Before cutover opens Cloud to writes, the orchestrator records `cutover_lsn_cloud` and starts **Reverse CDC** from that exact LSN.
   - Every native Cloud write stamps `_mig_origin = 'C'` (or writes a transaction-scoped row into a `_cdc_tx_markers(tx_id, origin)` table).
   - **Rule:** Forward CDC *only* publishes transactions with `origin = 'L'`; Reverse CDC *only* publishes transactions with `origin = 'C'`. Moreover, Forward CDC is explicitly **stopped and deregistered** at the cutover barrier before Reverse CDC starts applying, giving defense-in-depth against ping-pong loops.
3. **The Zero-Loss Rollback Sequence (`< 60s` RTO, `RPO = 0`):**

```text
Epoch 10 (CLOUD PRIMARY)        Epoch 11 (FREEZE)       Epoch 12 (LEGACY)
========================        =================       =================
App -> Proxy -> Cloud DB        1. Proxy holds writes   5. Flip primary
          (origin='C')             (<= 2-3s buffer)        -> LEGACY
               |                2. Cloud DB -> RO       6. Legacy app role
               v                3. Drain Reverse CDC       -> READ WRITE
          Reverse CDC              to exact Cloud LSN   7. Unfreeze Proxy
               |                4. Verify 0 lag &       8. Resume Forward
               v                   LSN parity              CDC if retrying
           Legacy DB
     (Hot Standby, ~100ms lag)
```
Because Legacy was kept within ~100 ms of Cloud via Reverse CDC, draining the final tail takes `< 1 second`, and Legacy resumes serving as primary with **100% of Cloud-era writes intact**.

---

### Deep Dive 4: Zero-Downtime Cache Cluster Migration, Warming & Cold-Start Stampede Mitigation

#### The Bottleneck & Failure Scenario
Databases get all the attention, yet **cache migration outages are often faster and deadlier**. Our legacy on-prem cache serves **2M QPS** across **1.5 TB** of RAM at a **99% hit ratio** (shielding the database from 1.98M QPS). Cache migration introduces four unique hazards:
1. **Cold-Start Stampede:** Routing even 20% of 2M QPS (`400K QPS`) to an empty cloud cache immediately unleashes 400K cache-miss queries onto the database—double its entire capacity—causing cascading timeouts.
2. **Read-Heavy Key Blindness:** Write-mirroring (`SET`/`DEL`) only warms keys that are *mutated*. A hot product page, auth public key, or feature flag written once a week and read 50,000 times/sec will still be cold in the new cache!
3. **Stale Data & Delete Ordering:** If an async mirrored `SET` arrives at Cloud *after* a subsequent `DEL` (cache invalidation), Cloud caches stale data until TTL expires.
4. **Non-Idempotent Mutations (`INCR`, `ZINCRBY`, `LPUSH`):** Blindly replaying or dual-writing counter increments across retries double-counts rate limiters or inventory counters.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Cold Cutover + Over-Provision DB 10x** | Zero migration proxy logic. | Prohibitive cost; still risks hot-key DB lock storms; violates latency SLOs. | Tiny caches (<50K QPS). |
| **B. Offline RDB Snapshot Restore Only** | Fast bulk load of read-heavy keys. | Snapshot goes stale during the 30-min WAN transfer; misses all recent invalidations. | Immutable static config caches only. |
| **C. 3-Stage Live Cache Migration: Snapshot/Replica Seed + Ordered Async Write-Mirror + Dark-Read Hydration + Single-Flight Guard** | Eliminates cold stampedes (`>97%` hit rate before live traffic); protects prod cache p99 (`<0.5ms`); handles both read-heavy and write-heavy keys. | Requires smart cache proxy (Envoy/Mcrouter/DAL) and per-key version/ordering discipline. | **Chosen Approach** (Amazon/Meta/Intuit scale). |

#### Concrete Mechanics
1. **Stage 1 — Baseline Seeding (Cold/Read-Heavy Bulk Load):**
   - If migrating **Redis -> Cloud Valkey/Redis**, attach a temporary cloud node as a replication follower (or stream a non-blocking replica RDB snapshot via `RIOT` / managed live migration) to bulk-transfer the 1.5 TB dataset **preserving exact remaining `PTTL` values**.
   - If migrating **heterogeneous engines (Memcached -> Cloud Redis)** where snapshots aren't portable, skip bulk RDB and rely on **Stage 2 + Stage 3** over 1–2 TTL cycles (e.g., 24 hours).
2. **Stage 2 — Per-Key Ordered Async Write-Mirroring:**
   - The **Cache Proxy** executes `SET`/`DEL`/`EXPIRE` synchronously on Legacy (`< 0.5 ms`) and enqueues the mutation onto a **key-hashed async worker ring buffer** targeting Cloud.
   - **Per-Key Ordering:** Hashing by `cache_key` into dedicated async shards guarantees `SET(k)` followed by `DEL(k)` always executes in exact order on Cloud (preventing stale resurrection).
   - **Delete-Before-Set / Tombstone Guard:** If the async mirror queue overflows during a WAN blip, drop `SET`s (safe—just a cache miss) and **always prioritize `DEL`/invalidations** (converting dropped `SET`s into `DEL`s on Cloud so stale data is never served!).
3. **Stage 3 — Dark-Read Hydration (Warming Read-Heavy Hot Keys):**
   - For read-heavy keys that rarely mutate, the Cache Proxy samples `GET(k)` hits from Legacy and asynchronously executes `SETNX(k, val, PX remaining_ttl)` into Cloud (only setting if absent so it never overwrites a newer mirrored mutation!).
   - Within a few hours, Cloud's **Simulated Shadow Hit Ratio** climbs past **97–99%**—measured live via shadow `GET` telemetry *before* a single user depends on Cloud!
4. **Stage 4 — Stampede-Safe Canary Ramp & Atomic Counters:**
   - Ramp live reads (`1% -> 5% -> 25% -> 50% -> 100%`) with an automated **Hit-Rate Floor Circuit Breaker** (instantly snaps reads back to Legacy if Cloud hit ratio drops `< 95%` or DB CPU jumps `> 10%`).
   - Enforce **Request Coalescing (Single-Flight)** per hot key at the Proxy/App tier (if 1,000 requests miss on key `K` simultaneously, only 1 queries the DB while 999 await its result) plus **Probabilistic Early Expiration (XFetch)** to prevent synchronized TTL expiration waves.
   - For **non-idempotent counters (`INCR` rate limiters)**, migrate by keyspace hash-slot micro-cutover (flipping 1/1024 slots at a time, reading Legacy value once into Cloud via `SETNX`, then routing that slot exclusively to Cloud) rather than dual-writing increments.

```text
  [App Cache Call]
         |
         v
  [Cache Proxy / Mcrouter / DAL]
     |             |
     | (Sync)      | (Async, Key-Hashed Queue, Drop-SET-Keep-DEL)
     v             v
  [Legacy Cache]  [Cloud Cache] <--- (Dark-Read SETNX Hydrator for hot keys)
                         |
                 (Canary Ramp 1%->100%)
                 (Single-Flight Guard + Hit-Rate >= 95% Circuit Breaker)
```

---

### Deep Dive 5: Schema & ID-Generation Transformation Across Legacy Monolith and Cloud Sharded DB

#### The Bottleneck & Failure Scenario
Enterprise migrations are rarely lift-and-shift. Legacy Oracle/SQL Server monoliths accumulate 15 years of anti-patterns that break immediately on a cloud sharded database:
1. **Auto-Increment ID Collisions:** Legacy uses `SEQUENCE` (`1, 2, 3...`). If Cloud also starts its sequence at `max(id) + 1`, any rollback—or brief dual-region tenant split—causes duplicate primary key collisions that shatter foreign references.
2. **Hot-Spotting Monotonic Keys:** Sharding a cloud DB (Spanner/DynamoDB/CockroachDB) by a sequential `BIGINT` funnels 100% of new inserts onto the single rightmost shard (classic append-only hotspot).
3. **Cross-Shard Foreign Keys & Stored Procedures:** Monoliths rely on DB-side triggers, stored procedures (`PL/SQL`), and 7-way `JOIN`s across unsharded tables that either don't exist in cloud NoSQL/NewSQL or cause brutal distributed 2PC latencies.

#### Trade-Off Matrix (ID Generation Strategy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Keep Shared Central DB Sequence** | Zero app changes. | Cross-WAN SPOF bottleneck; breaks sharding locality; collides on rollback. | Never in distributed cloud. |
| **B. Disjoint Sequence Offsets / Strides** (e.g., Legacy: `< 10^12` or Odd; Cloud: `>= 10^12` or Even) | Preserves 64-bit `BIGINT` wire compatibility for legacy clients & APIs; zero collisions across cutover AND rollback! | Still monotonically increasing (needs composite `tenant_id` shard prefix to avoid hot shards). | **Chosen for Legacy-API-Bound Tables**. |
| **C. Distributed Snowflake / UUIDv7** | Globally unique, zero central coordinator, time-sortable, shard-friendly when paired with `tenant_id`. | Requires 64-bit/128-bit ID schema expansion in Expand phase. | **Chosen for New / Modernized Entities**. |

#### Concrete Mechanics
1. **Expand-Contract Anti-Corruption Layer (ACL):**
   - **Never rewrite application business logic and swap databases in the same release.** Introduce an ACL/Repository layer first.
   - **Composite Shard Key Co-Location:** Transform legacy primary key `(order_id)` into cloud sharded primary key `(tenant_id, order_id)` so all rows for a tenant (`orders`, `order_items`, `payments`) live on the same shard—keeping OLTP transactions single-shard ACID without distributed 2PC.
   - Maintain a lightweight secondary lookup index `(order_id -> tenant_id)` during transition so legacy external APIs querying solely by `order_id` still work with `< 5 ms` overhead.
2. **Zero-Collision ID Allocation:**
   - For externalized `BIGINT` IDs that mobile apps or partner webhooks expect as integers, reserve a **disjoint high-water offset** for Cloud (e.g., Legacy max is `40B`; Legacy capped at `< 100B`; Cloud sequence starts at `1,000,000,000,000` (`1T`) or uses stride `+2` odd/even). Even if we cut over to Cloud, mint 50M IDs above `1T`, and roll back to Legacy, Reverse CDC writes those `>= 1T` rows safely into Legacy with **zero PK collisions**!
   - For newly minted internal IDs, adopt **UUIDv7** or **64-bit Snowflake IDs** (timestamp + datacenter/cloud bit + worker + seq) where the datacenter bit (`0 = on-prem`, `1 = cloud`) mathematically guarantees collision immunity.
3. **Strangling Stored Procedures & Triggers:**
   - **Why CDC Beats App Dual-Write for Triggers:** Because Forward CDC reads the legacy WAL/redo log, it **automatically captures mutations made by forgotten legacy triggers and batch PL/SQL jobs** without requiring us to find every legacy caller upfront.
   - Before cutover, migrate trigger logic into explicit stateless application services (or sidecar event consumers) in the Cloud path and verify byte-for-byte equivalence via **Shadow Diffing** before decommissioning the legacy trigger.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **WAN Direct Connect Flap / Partition (30 min)** | Sync dual-writes crash prod; async replication lags and drops events. | **Zero prod impact pre-cutover:** Legacy continues serving 100% locally; Forward CDC buffers 48h of WAL deltas in on-prem Kafka and auto-catches up via AIMD burst once WAN recovers. Cutover gate automatically locks (`lag > 250ms`). |
| **Massive Legacy Batch Job (e.g., EOD Payroll) Spikes CDC Lag** | Cloud canary reads serve stale data (`30s` old); shadow diff floods alerts. | Automated **Lag Circuit Breaker** instantly shifts canary reads back to Legacy (`read_cloud_pct -> 0%`) if CDC lag exceeds `500 ms` for 10s, and pauses shadow diff alerts until lag recovers. |
| **Zombie App Pod Writes to Legacy Post-Cutover** | Split-brain corruption; writes silently stranded in Legacy. | **Dual Defense:** (1) Proxy rejects stale `migration_epoch`; (2) Legacy DB app role is flipped to `READ ONLY` at cutover barrier, leaving only `reverse_cdc_applier` writable. |
| **Poison-Pill Row Fails Schema Transformation** | Blocks Kafka partition head-of-line; stalls entire shard CDC lag. | Transformer validates schema against strict contract; after 3 retries, routes poison record + key tombstone lock to **Migration DLQ**, alerts on-call, and blocks cutover gate until patched and replayed. |
| **Cloud Cache Node OOM / Eviction Storm During Ramp** | Sudden cache miss spike slams Cloud DB. | **Hit-Rate Floor Circuit Breaker** (`< 95%`) snaps cache reads back to Legacy within seconds; Single-Flight coalescing prevents DB meltdown; auto-scale Valkey shards before resuming ramp. |

### Resiliency & Safety Guardrails
- **Automated Kill Switches (Single-Button Revert):** Every proxy reads a kill-switch flag from `etcd` (`force_legacy_reads`, `pause_backfill`, `disable_shadow_reads`) that propagates to all pods in `< 100 ms` without redeploying code.
- **Dry-Run Cutover Rehearsals (GameDays):** Before the production cutover, execute at least two **end-to-end cutover + rollback rehearsals** on a cloned staging environment and on internal/dogfood tenant cohorts (`tenant_internal_test`) to measure exact freeze duration (`p99 < 1.2s`) and verify Reverse CDC drain speed.
- **Blast-Radius Isolation via Cohort Sharding:** Never cut over 100% of customers in one monolithic switch if the domain is multi-tenant. Cut over by **tenant cohort** (`Tier 3 Internal -> Tier 2 SMB -> Tier 1 Enterprise`) so any unforeseen bug impacts `< 1%` of traffic.

### Observability, Security & Compliance
- **Golden Migration SLIs & P0 Pages:**
  - *Correctness:* Confirmed drift count (`must be 0` pre-cutover), DLQ message depth (`must be 0`), zombie write rejections on Legacy post-cutover, Reverse CDC lag post-cutover (`< 500 ms`).
  - *Performance & Safety:* Forward CDC end-to-end lag (`ms`), Backfill throughput (`MB/s`) vs. ETA, Legacy primary/standby CPU & IOPS headroom (`>= 60%`), Shadow Read p99 delta (`Cloud - Legacy`), Cloud vs. Legacy Cache Hit Ratio parity.
- **Security & Regulatory Auditability (SOX / PCI-DSS / GDPR):**
  - Encrypt all WAN replication streams (Direct Connect MACsec + mTLS + KMS envelope encryption); isolate CDC Kafka topics in private VPC subnets.
  - **PII Scrubbing in Diff Logs:** Never log raw SSNs, card numbers, or customer names in `drift_audit_log`—store only SHA-256 salted hashes and redacted field paths (`"ssn": "HASH_MISMATCH"`).
  - Record an immutable audit log of every phase change, gate metrics snapshot, approving engineer identity, cutover LSN, and rollback execution for compliance sign-off.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle `DELETE`s and out-of-order updates when Backfill and CDC run concurrently?**
> Always start Forward CDC *before* taking the Backfill snapshot at `LSN = T0`. Every target row stores `_mig_lsn`. Backfill uses `INSERT ... ON CONFLICT DO NOTHING` (never overwriting newer CDC rows), while CDC `UPDATE`s apply conditionally (`WHERE target._mig_lsn < excluded._mig_lsn`). For `DELETE`s arriving during backfill, write a lightweight **tombstone record** (`deleted = true, _mig_lsn = wal_lsn`) instead of physically deleting immediately, preventing a lagging backfill chunk from resurrecting the deleted row; purge tombstones cleanly once backfill finishes.

**Q2: A "whale" Fortune 500 tenant owns 5 TB of our 20 TB DB and cannot tolerate a global freeze. How do you migrate them safely?**
> Apply **Tenant-Cohort Strangler Fig** migration: cut over 99% of smaller tenants first to battle-test the cloud stack, then isolate the whale tenant into its own dedicated CDC pipeline, Kafka partitions, and cloud shard(s). Pre-drain its CDC lag to `< 50 ms` during its lowest-traffic local window (e.g., 3:00 AM Sunday), and execute a **tenant-scoped fencing pause** (`~500 ms` buffered in the proxy, invisible to end users as minor latency rather than dropped errors) while swapping just that tenant's epoch.

**Q3: Feature teams ship 50 deployments a day. How do you handle `ALTER TABLE` DDL changes during a 3-week migration?**
> Enforce an **Expand-Only Additive DDL Policy** during the migration window (allow `ADD COLUMN NULL` and new indexes; freeze destructive renames/column drops until Phase 6 Contract). Use a **Schema Registry + CDC DDL Parser** (e.g., Debezium schema history topic) that intercepts additive DDL events in the WAL, automatically translates and applies the compatible DDL to the Cloud DB (and updates the Transformer mapping), and rejects non-additive DDL in CI/CD before it reaches production.

**Q4: What if the legacy database has tables with NO primary key or heavy hidden triggers?**
> For hidden triggers, **CDC-first is our superpower**: because Debezium/GoldenGate reads the physical WAL/redo log, every row mutated by a trigger or cron job is captured automatically without hunting down callers. For tables lacking a primary key, either add a hidden nullable/auto-populated surrogate key during Phase 1 (`EXPAND`), or chunk backfill using engine-specific physical row locators (Oracle `ROWID` / Postgres `ctid`) paired with full-row hashing in Kafka (`REPLICA IDENTITY FULL`) so updates/deletes remain deterministic.

**Q5: How do you prove to an auditor or CTO that ZERO rows were lost or corrupted before shutting down the legacy DB?**
> Combine three independent proofs: (1) **Exact LSN Watermark Continuity** proving Forward CDC captured every single transaction from `T0` to `cutover_lsn_legacy` with `0` DLQ drops; (2) **100% Merkle Chunk Checksum Parity** across all 40B rows (plus `0` confirmed diffs across millions of live shadow reads); and (3) **7–14 Days of Zero-Drift Reverse CDC Soak**, where post-cutover parity sweeps confirm Cloud and Legacy remain identical before decommissioning Legacy.

**Q6: How does this architecture change if we migrate from Legacy RDBMS (Oracle) to Cloud NoSQL (DynamoDB)?**
> The **6-phase state machine, epoch fencing, and Reverse CDC safety net stay identical**, but the **Transformer & Applier** upgrades into a stateful stream processor (**Apache Flink / Kafka Streams**) that joins multi-table normalized Oracle CDC streams (`orders` + `order_items`) into denormalized DynamoDB items (using DynamoDB Streams as Reverse CDC to decompose JSON back into Legacy SQL rows for rollback). Shadow Diffing shifts from row-level SQL comparison to **domain-object comparison** inside the DAL!

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Pattern** | **6-Phase Expand-Contract / Strangler Fig**: `Expand -> CDC+Backfill -> Dark Read -> Canary Read -> Atomic Cutover (+Reverse CDC) -> Soak & Contract`. |
| **Sync Strategy** | **CDC-First (WAL -> Kafka -> LSN-Guarded Applier)** + **AIMD-Throttled Standby Backfill** (never app-level synchronous dual-writes!). |
| **Backfill-CDC Race** | Start CDC at `T0` first; Backfill uses `ON CONFLICT DO NOTHING`; CDC uses `_mig_lsn` guard + temporary **delete tombstones**. |
| **Verification** | **Dual-Layer**: Latency-isolated **Online Shadow Reads** (with `2s` lag re-check queue) + **Merkle / Chunk Hash Sweeps** for cold rows. |
| **Zero-Loss Rollback** | Pre-wired **Reverse CDC** post-cutover + **`_mig_origin` loop prevention** + **`etcd` Monotonic Fencing Epochs** + Legacy app role set `READ ONLY` (`RPO = 0`, `< 60s` RTO). |
| **Cache Migration** | **Snapshot/Replica Seed (`PTTL`) + Key-Ordered Async Write-Mirror (drop `SET`, keep `DEL`) + Dark-Read `SETNX` Warming + Single-Flight** & `>= 95%` hit-rate circuit breaker. |
| **Schema & IDs** | Co-locate on composite `(tenant_id, id)` shard key; **disjoint sequence offsets/strides** (for legacy `BIGINT` APIs) or **UUIDv7 / Snowflake** (with DC/cloud bit) for collision-free cutover & rollback. |
| **Safety Guardrails** | Prod DB `>= 60%` headroom via AIMD; automated cutover pre-flight gates (`lag < 250ms`, `drift == 0`); tenant-cohort progressive rollouts; PII-scrubbed audit logs. |
