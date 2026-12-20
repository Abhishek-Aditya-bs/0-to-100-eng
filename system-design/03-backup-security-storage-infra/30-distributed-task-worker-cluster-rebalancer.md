# Design a Distributed Task & Worker Cluster Rebalancer (Preventing Hot-Spotting)

> **Target Context:** Cluster Orchestration & Auto-Sharding (Google Slicer, Databricks Dicer, Meta Shard Manager, Rubrik CDM, Amazon Control Planes)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Task & Worker Cluster Rebalancer (often called an **Auto-Sharding Control Plane**) continuously maps millions of logical work units—such as stateful cache slices, streaming partitions, backup-ingest pipelines, or long-lived actor shards—onto a dynamic fleet of **10,000 to 100,000 workers**. In real clusters, workloads are fiercely skewed (Zipfian hot tenants and bursty jobs) while hardware is ephemeral (spot preemptions, rolling deploys, rack failures, and autoscaling). Left unmanaged, static partitioning or naive hashing creates severe **hot-spotting**: 5% of workers burn at 99% CPU/RAM and cascade into OOMs while 80% of the fleet sits idle.

Three core architectural tensions make cluster rebalancing extraordinarily hard at scale:

1. **Skew Reactivity vs. Rebalancing Oscillation (Thrashing):** Reacting aggressively to short-lived traffic bursts moves stateful shards back and forth ("ping-ponging"), flushing warm caches, saturating east-west NIC bandwidth, and causing more latency than the original hot-spot. Reacting too slowly lets hot workers OOM-crash and trigger cascading failover storms.
2. **Strict Single-Owner Safety (Zero Split-Brain) vs. Fast Failover & Availability:** For stateful tasks (e.g., Rubrik incremental backup metadata or Databricks stateful stream operators), two workers simultaneously believing they own Shard X corrupts state. Yet waiting conservatively during handovers or cold-loading gigabytes of state causes unacceptable tail-latency spikes and availability drops.
3. **Global Multi-Dimensional Optimization vs. Control-Plane Scalability:** Packing millions of shards across 100K heterogeneous workers while balancing CPU, RAM, network, QPS, cache affinity, and multi-AZ anti-affinity is an NP-hard bin-packing problem. Computing and disseminating new plans must scale linearly without turning the Control Plane into a single point of failure for the Data Plane.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Dynamic Shard & Task Placement:** Assign millions of logical key-range slices (stateful or stateless) to a fleet of 10K–100K workers, continuously balancing multi-dimensional load (CPU, memory, network I/O, QPS).
2. **Hot-Spot Mitigation & Auto-Split/Merge:** Detect overloaded workers and hot slices in real time; migrate slices away from hot workers, dynamically **split** hot slices that exceed single-worker capacity, and **merge** cold adjacent slices to curb metadata bloat.
3. **Safe Stateful Handover & Zero Split-Brain:** Support cooperative pre-warming (warm standbys) for planned moves and strict ownership fencing so partitioned "zombie" workers can never corrupt durable state.
4. **Failure-Domain & Fleet-Lifecycle Awareness:** Enforce anti-affinity across Availability Zones (AZs) and racks, handle heterogeneous instance types (CPU/RAM ratios, Spot vs. On-Demand), and gracefully drain workers during rolling upgrades or scale-downs.
5. **Real-Time Routing Table Dissemination:** Push updated slice-to-worker mappings to hundreds of thousands of stateless frontend routers (**Clerks**) with minimal bandwidth and latency.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Fleet & Workload Scale** | **10K–100K workers**, **1M–10M logical slices/tasks**, **100K+ frontend Clerks** routing millions of RPCs/sec. |
| **Data-Plane Availability** | **99.999%**—Data-plane routing MUST continue uninterrupted even if the entire Control Plane (Assigner + Consensus) is offline. |
| **Control-Plane Availability** | **99.99%**—Leader failover `< 10s`; no split-brain assignments. |
| **Reaction & Cutover Latency** | Clerk local route lookup: `< 1ms` p99; Crash failover: `< 10–15s`; Load-skew rebalance trigger: `< 30–60s`; Cooperative cutover pause: `< 50ms`. |
| **Consistency Model** | **Linearizable** assignment generations and monotonic fencing tokens in Consensus Store; **eventual (`< 1s`)** diff push to Clerks, verified by workers via generation checks. |
| **Stability & Churn Budget** | Strictly bounded churn: `<= 2%` of total shards migrating concurrently; zero unbounded oscillation under bursty traffic. |

### Out of Scope
- Building the underlying Paxos/Raft consensus engine from scratch (we rely on proven consensus stores like etcd, ZooKeeper, Chubby, or FoundationDB).
- Application-specific data serialization or internal storage-engine compaction (we define the lifecycle hooks: `PrepareStandby`, `Flush`, `Acquire`, `Revoke`).
- Bare-metal VM/container provisioning and cluster autoscaling policies (we expose fleet utilization signals to K8s/EC2 Autoscaler and consume node-drain hooks).

---

## 3. Back-of-the-Envelope Estimations

Assume a large multi-tenant orchestration cluster at **Google Slicer / Databricks Dicer / Rubrik** scale: **50,000 active workers** (bursting to 100,000) managing **2,000,000 stateful slices** (avg 40 slices/worker, ~200 MB warm local state per slice) routed by **100,000 frontend Clerks**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Worker Heartbeats (Avg / Peak)** | 50K–100K workers × 1 heartbeat / 2s | **25K avg, 50K peak RPC/s** |
| **Telemetry Payload Ingress** | 50K RPC/s × 4 KB (node + top-K slices) | **~200 MB/s** raw telemetry |
| **Full Assignment Snapshot** | 2M slices × ~48 B (range + primary + standby + gen) | **~96 MB** (compressed ~40 MB) |
| **Naive Full-Table Fan-Out** | 40 MB × 100K Clerks on every change | **4 TB per rebalance** (Fatal!) |
| **Incremental Delta Fan-Out** | 500 moved slices × 64 B = 32 KB × 100K Clerks | **~3.2 GB total** across fan-out tier |
| **Control-Plane RAM (Assigner)** | 2M slices × 256 B + 100K workers × 2 KB + load windows | **~1.5–2 GB RAM** (fits easily!) |
| **State Migration Network Load** | Moving 1% of fleet (20K slices × 200 MB) over 5 min | **~13.3 GB/s** cluster-wide (~260 KB/s/node) |
| **Worst-Case Unbounded Churn** | Moving 25% of fleet simultaneously (500K × 200 MB) | **100 TB** east-west storm (Cascading Meltdown!) |

### Architectural Implications
- **Control Plane vs. Data Plane Decoupling is Non-Negotiable:** Clerks must cache the **~96 MB** routing map locally in memory for `< 1ms` lookups. The Assigner is never on the hot RPC request path—if the Assigner crashes, 100% of live traffic keeps flowing.
- **Hierarchical Distribution Tier is Mandatory:** A single Assigner leader easily holds **2 GB** of state in RAM, but it cannot maintain 200K direct gRPC connections or push **3.2 GB** of diffs every few seconds. A stateless **Distributor tier** (100–200 pods) must aggregate worker heartbeats inbound and fan out incremental deltas outbound.
- **Hard Churn Budgets Protect the Network:** Because 2M slices represent **400 TB** of live in-memory/NVMe state, even a 25% rebalance dumps **100 TB** onto cluster NICs. Rebalancing *must* be rate-limited by both a global churn budget and per-worker migration bandwidth caps.

---

## 4. Core Entities & Data Model

The system separates **durable control-plane truth** (small, strongly consistent, versioned) from **high-frequency telemetry** (ephemeral, aggregated in memory).

### Storage Engine Selection
| Data Domain | Engine | Why |
| :--- | :--- | :--- |
| **Leader Lease, Committed Generations, Service Config & Policies** | **Consensus Store (etcd / ZooKeeper / Spanner)** | Strict linearizability for single-leader Assigner election and strictly monotonic `generation_id` fencing tokens. |
| **Full Assignment Snapshots & WAL** | **Consensus Store (metadata pointer) + Object Store (S3/GCS)** | Storing 96 MB full snapshots directly in etcd bloats Raft logs; store immutable compressed snapshots in S3/GCS and commit the monotonic `(generation_id, snapshot_uri, checksum)` atomically in etcd. |
| **Live Worker Leases & Sliding Load Histograms** | **In-Memory Assigner State (Reconstructible)** | Sub-millisecond solver access over 2M slices; reconstructed in `< 5s` on leader failover by loading latest snapshot + fresh worker heartbeats. |
| **Historical Load & Rebalance Audit Log** | **ClickHouse / Prometheus + S3** | Offline simulation of solver tuning, post-mortem debugging of thrashing events, and capacity planning. |

### Concrete Schema Outline

```sql
-- 1. Service Target (Multi-tenant isolation boundary; each service has its own key space)
CREATE TABLE service_targets (
  target_id            VARCHAR(64) PRIMARY KEY, -- e.g., "rubrik-ingest-prod"
  key_space_bits       SMALLINT    NOT NULL DEFAULT 64, -- [0, 2^64)
  current_generation   BIGINT      NOT NULL,    -- Strictly monotonic fencing epoch
  max_churn_pct_per_min FLOAT      NOT NULL DEFAULT 2.0,
  min_healthy_fleet_pct FLOAT      NOT NULL DEFAULT 75.0, -- Circuit breaker threshold
  rebalance_frozen     BOOLEAN     NOT NULL DEFAULT FALSE
);

-- 2. Worker Registry (Backed by in-memory lease table + cluster inventory)
CREATE TABLE workers (
  worker_id            VARCHAR(64) PRIMARY KEY,
  target_id            VARCHAR(64) NOT NULL,
  endpoint             VARCHAR(128) NOT NULL,   -- "10.24.8.19:9090"
  az                   VARCHAR(32) NOT NULL,    -- Failure domain L1 (e.g., us-east-1a)
  rack_id              VARCHAR(64) NOT NULL,    -- Failure domain L2
  lifecycle_tier       VARCHAR(16) NOT NULL,    -- ON_DEMAND | SPOT
  state                VARCHAR(16) NOT NULL,    -- ACTIVE | DRAINING | SUSPECT | DEAD
  cap_cpu_cores        FLOAT       NOT NULL,    -- Heterogeneous capacity vector
  cap_mem_gb           FLOAT       NOT NULL,
  cap_net_mbps         FLOAT       NOT NULL,
  lease_expiry_mono_ms BIGINT      NOT NULL
);

-- 3. Logical Slice Assignment (Partition of 64-bit hash space [key_start, key_end))
CREATE TABLE slice_assignments (
  target_id            VARCHAR(64) NOT NULL,
  slice_id             UUID        NOT NULL,
  key_start            BYTEA       NOT NULL,    -- Inclusive 64-bit hash boundary
  key_end              BYTEA       NOT NULL,    -- Exclusive 64-bit hash boundary
  generation_id        BIGINT      NOT NULL,    -- Fencing token for this ownership epoch
  primary_worker_id    VARCHAR(64) NOT NULL,
  standby_worker_ids   TEXT[]      NOT NULL,    -- Warm standbys (different AZ/rack)
  replication_mode     VARCHAR(16) NOT NULL,    -- SINGLE_OWNER | READ_REPLICATED
  last_moved_at_ms     BIGINT      NOT NULL,    -- Enforces per-slice cooldown
  PRIMARY KEY (target_id, slice_id)
);

-- 4. Incremental Assignment Delta Log (Used to stream diffs to Distributors/Clerks)
CREATE TABLE assignment_deltas (
  target_id            VARCHAR(64) NOT NULL,
  from_generation      BIGINT      NOT NULL,
  to_generation        BIGINT      NOT NULL,
  delta_proto_zstd     BYTEA       NOT NULL,    -- Compressed added/removed/changed slices
  created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (target_id, to_generation)
);
```

> **Why continuous key ranges `[key_start, key_end)` instead of fixed bucket IDs?** Fixed buckets (e.g., 4,096 Kafka-style partitions) cannot adapt if one tenant grows 100x larger than average. Continuous 64-bit ranges let the Assigner split *any* hot range in half—and merge cold adjacent ranges—without ever rehashing or migrating the rest of the cluster.

---

## 5. API & System Interface Contract

Internal control-plane RPCs use **gRPC with mTLS (SPIFFE workload identity)** for persistent streaming, compact protobuf payloads, and built-in flow control. Operator APIs expose idempotent REST/gRPC endpoints.

### 1. Worker Heartbeat & Multi-Dimensional Load Stream (Worker -> Distributor -> Assigner)
```protobuf
service WorkerControlPlane {
  // Bidirectional stream: worker sends load + acks; Assigner pushes slice commands.
  rpc SyncWorkerState(stream WorkerHeartbeat) returns (stream WorkerCommand);
}

message WorkerHeartbeat {
  string worker_id = 1;
  uint64 applied_generation = 2;      // Highest assignment gen active on worker
  ResourceUsage node_usage = 3;       // cpu_pct, mem_pct, net_mbps, disk_iops, p99_ms
  repeated SliceLoad slice_loads = 4; // Per-slice load + optional hot sub-key split hint
  repeated SliceState slice_states = 5; // WARMING | READY | SERVING | DRAINED
}
```

### 2. Assigner-to-Worker Lifecycle Command (Control Plane -> Worker)
```protobuf
message WorkerCommand {
  uint64 generation_id = 1;           // Monotonic fencing token
  uint64 lease_ttl_ms = 2;            // Local monotonic lease validity window
  repeated SliceDirective directives = 3;
}

message SliceDirective {
  string slice_id = 1;
  bytes key_start = 2;
  bytes key_end = 3;
  enum Action { PREPARE_STANDBY = 0; PROMOTE_PRIMARY = 1; DRAIN_AND_REVOKE = 2; SPLIT = 3; }
  Action action = 4;
  uint64 fencing_token = 5;           // Must be attached to all durable storage writes
  string peer_worker_endpoint = 6;    // Source/target peer for state streaming
}
```

### 3. Clerk Incremental Routing Watch (Clerk -> Distributor)
```protobuf
service AssignmentDistributor {
  // Clerk sends its last_seen_generation; Distributor streams compressed diffs.
  rpc WatchAssignments(WatchRequest) returns (stream AssignmentDelta);
}
```
*If `last_seen_generation` is older than the Distributor's delta retention ring buffer (e.g., a newly booted Clerk), the Distributor sends a signed URL to the latest compressed S3/GCS snapshot followed by live deltas.*

### 4. Graceful Node Drain & Rebalancer Policy API (Operator / Cluster Autoscaler -> Control Plane)
```http
POST /v1/targets/{target_id}/workers/{worker_id}:drain
Idempotency-Key: drain-node-10-24-8-19-20261220
Authorization: Bearer <SPIFFE_JWT>
```
**Request:**
```json
{
  "reason": "SPOT_INTERRUPTION_NOTICE",
  "deadline_seconds": 90,
  "bypass_normal_churn_budget": true
}
```
**Response (`202 Accepted`):**
```json
{
  "worker_id": "wrk_88412",
  "state": "DRAINING",
  "remaining_primary_slices": 42,
  "estimated_drain_seconds": 18
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture enforces strict **Control Plane / Distribution Tier / Data Plane** isolation so control-plane hiccups never interrupt live traffic, while Distributors absorb fan-in and fan-out scale.

```text
+----------------------------------------------------------------------------+
|                        CONTROL PLANE (Per Target)                          |
|  +-----------------------+          +-----------------------------------+  |
|  | Consensus Store       |<-------->| Active Assigner Leader            |  |
|  | (etcd / ZK / Spanner) |  Leader  |  - Lease & Health Manager         |  |
|  |  - Leader Lock        |  Lease & |  - Multi-Dim Load Aggregator      |  |
|  |  - Monotonic Gen ID   |  Commit  |  - Rebalance & Split/Merge Solver |  |
|  |  - Snapshot Pointer   |          |  - Handover State Machine         |  |
|  +-----------------------+          +----------------+------------------+  |
|       | (Full Snapshots -> S3/GCS)                   | (Batched Digest In /|
+-------|----------------------------------------------|  Delta Stream Out)  |
        |                                              v                     |
+-------|--------------------------------------------------------------------+
|       |               DISTRIBUTION TIER (Stateless, Multi-AZ)              |
|       |   +-------------------+  +-------------------+  +---------------+  |
|       +-->| Distributor (AZ1) |  | Distributor (AZ2) |  | Distributor N |  |
|           +----+---------+----+  +----+---------+----+  +---+-------+---+  |
+----------------|---------|------------|---------|-----------|-------|------+
                 | Deltas  | Heartbeats | Deltas  | Heartbeats|       |
                 v         ^            v         ^           v       ^
+----------------|---------|------------|---------|-----------|-------|------+
|                |         |    DATA PLANE        |           |       |      |
|  +-------------v---+     |      +---------------v---+       |       |      |
|  | Frontend Clerks |     |      | Frontend Clerks   |       |       |      |
|  | (100K Routers:  |     |      | (In-Mem Range Map)|       |       |      |
|  |  O(log S) Lookup|     |      +---------+---------+       |       |      |
|  +--------+--------+     |                |                 |       |      |
|           | RPC(key,gen) |                | RPC(key,gen)    |       |      |
|           v              |                v                 |       |      |
|  +--------+--------------+--+    +--------+--------------+--+       |      |
|  | Worker A (AZ1)           |    | Worker B (AZ2)           |       |      |
|  | [Slice 1: Primary (G=5)] |===>| [Slice 1: Warm Standby]  |       |      |
|  | [Fencing Gate: G>=5]     |Sync| [Fencing Gate: G>=5]     |       |      |
|  +-------------+------------+    +-------------+------------+       |      |
|                | Write(token=G)                | Write(token=G+1)   |      |
|                v                               v                    |      |
|  +------------------------------------------------------------------+---+  |
|  | Durable Storage Layer (Enforces: reject if token < stored_max_token) |  |
|  +----------------------------------------------------------------------+  |
+----------------------------------------------------------------------------+
```

### Control Path Walkthrough (Detecting & Mitigating a Hot Worker)
1. **Telemetry Fan-In:** Every 2 seconds, 50K workers stream node resource utilization (CPU, RAM, NIC) and per-slice load stats to their local-AZ **Distributor**. Distributors batch these into compact digests every 2 seconds and forward them to the **Active Assigner Leader**.
2. **Skew Detection:** The Assigner updates dual-timescale EWMA load profiles. It detects Worker A running at 88% CPU (above the 80% high-watermark) while Worker B in AZ2 sits at 35% CPU.
3. **Plan Generation:** The **Rebalance Solver** verifies churn budgets, cooldown timers, and AZ anti-affinity constraints, selecting Slice 1 (a medium-weight slice on Worker A) to migrate to Worker B.
4. **Cooperative Pre-Warm:** The Assigner sends `PREPARE_STANDBY(Slice 1)` to Worker B. Worker B asynchronously warms its local cache/NVMe state from Worker A (or shared WAL/S3) while Worker A continues serving live requests with zero pause.
5. **Atomic Generation Commit & Cutover:** Once Worker B reports `READY`, the Assigner tells Worker A to `DRAIN_AND_REVOKE`, commits Generation `G+1` to the **Consensus Store**, and issues `PROMOTE_PRIMARY(token=G+1)` to Worker B.
6. **Delta Fan-Out:** The Assigner streams `Δ(G -> G+1)` to the **Distributor Tier**, which fans it out to all 100K **Clerks** in `< 500ms`.

### Data Path Walkthrough (Routing & Fencing a Client Request)
1. A client request arrives at a **Frontend Clerk** for `key = "tenant_42:job_918"`.
2. The Clerk hashes the key to a 64-bit integer (`H = farmhash64(key)`) and performs a local in-memory binary search (`O(log S)` over a sorted range array, `< 50µs`) to find Slice 1 -> `Worker B, gen = G+1`.
3. The Clerk sends the RPC directly to **Worker B**, tagging the header with `target_slice = Slice 1, expected_gen = G+1`.
4. **Worker B's Fencing Gate** checks its active lease (`now_mono < lease_expiry`) and ownership table (`owned_gen == G+1`). If valid, it executes the task and attaches `fencing_token = G+1` to any write sent to the **Durable Storage Layer**.
5. If a Clerk had a stale routing table (`G`) and mistakenly hit Worker A after cutover, Worker A immediately rejects the RPC with `WRONG_OWNER(hint: Worker B, gen: G+1)`. The Clerk refreshes its cache and retries Worker B transparently.

---

## 7. Deep Dives & Architectural Trade-Offs

A working baseline moves slices cleanly under calm traffic. Real-world production clusters face five brutal stress tests that destroy naive rebalancers.

---

### Deep Dive 1: Consistent Hashing with Bounded Loads vs. Centralized Dynamic Shard Assigner

#### The Bottleneck & Failure Scenario
Many teams reach for **Consistent Hashing with Virtual Nodes (vnodes)** (like Cassandra/Dynamo) to avoid building a centralized coordinator. At 50K workers with skewed multi-tenant workloads, pure hashing hits three fatal walls:
1. **Load-Blind Placement:** Hashing balances *key count*, not *load*. If 3 whale tenants hash onto Worker 412, Worker 412 melts down while neighbors sit at 15% CPU.
2. **Bounded-Load Hash Spillover Instability:** Google's *Consistent Hashing with Bounded Loads* caps each worker at `(1 + ε) × avg_load` and overflows excess keys clockwise around the ring. It works wonderfully for **stateless caches** (Vimeo/HAProxy), but for **stateful shards** with local state, every time a worker crosses the cap, requests spill to a different node mid-flight—breaking single-writer ownership and wrecking cache locality.
3. **Hard-to-Enforce Multi-Dimensional & Domain Constraints:** Ring topology cannot jointly optimize CPU + RAM + NIC + Rack/AZ anti-affinity + Spot preemption safety.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Consistent Hashing + Virtual Nodes** | Zero centralized coordinator; simple client lookup; minimal key movement (`1/N`) on node add/remove. | Blind to actual CPU/RAM/QPS skew; uneven load unless hundreds of vnodes per node (bloats state). | Uniformly distributed, low-skew key-value stores. |
| **B. Consistent Hashing w/ Bounded Loads** | Provably bounds max worker load to `(1+ε) × avg` with zero central solver; fast stateless failover. | Spillover breaks strict single-owner statefulness; struggles with multi-dimensional resources (RAM vs CPU). | Stateless reverse proxies, CDN edge caches, read-only caches. |
| **C. Decentralized Gossip / Work-Stealing** | No single control plane; scales organically. | Slow global convergence; prone to split-brain ownership and chaotic cluster-wide oscillation. | Stateless batch task queues (pull-based jobs). |
| **D. Centralized Dynamic Shard Assigner (Slicer / Dicer / Shard Manager)** | Global visibility across CPU/RAM/NIC/AZ; handles hot-key splits; guarantees single-owner fencing; minimizes churn via explicit move costs. | Control-plane engineering complexity; requires Distributor tier for 100K fan-out and failover hardening. | **Chosen Approach** (Stateful & high-skew clusters at 10K–100K scale). |

#### Concrete Mechanics
We use a **Centralized Dynamic Assigner** (modeled after Google Slicer & Databricks Dicer) operating over a **continuous 64-bit hash key space `[0, 2^64)`**:
- **Deterministic Initial Seeding, Dynamic Evolution:** On initial cluster bootstrap (zero telemetry), the Assigner partitions `[0, 2^64)` into `K × N` uniform slices (e.g., ~20–40 slices per worker, giving fine granularity without metadata bloat) and assigns them evenly across AZs.
- **Load-Driven Remapping:** Once live telemetry arrives, the Assigner breaks free from hash-ring geometry—any slice can live on *any* worker in *any* AZ, guided purely by the multi-dimensional placement objective and migration cost.
- **Zero-Control-Plane Fallback (Degraded Mode):** If both the Assigner and Consensus Store suffer a total catastrophic outage, existing Clerks keep using their cached assignment map (`G`). For stateless workloads where a worker also dies during that outage, Clerks can optionally fall back to deterministic **Rendezvous / Bounded-Load Hashing** across healthy workers until the Assigner returns.

```text
Naive Consistent Hash Ring (Load-Blind):
  [Worker 1: HotA + HotB = 96% CPU!]  [Worker 2: 14% CPU]  [Worker 3: 18% CPU]

Centralized Continuous Key-Space Slicing (Slicer / Dicer):
  Key Space [0 ................................................. 2^64)
  Slices:   |---S1(HotA)---|--S2--|---S3(HotB)---|-----S4-----|---S5---|
                 |             |         |              |          |
                 v             v         v              v          v
             [Worker 1]    [Worker 2] [Worker 3]   [Worker 2]  [Worker 1]
              (55% CPU)     (52% CPU)  (54% CPU)   (Balanced & AZ-Aware!)
```

---

### Deep Dive 2: Multi-Dimensional Load Balancing & Preventing Rebalancing Oscillation (Thrashing)

#### The Bottleneck & Failure Scenario
Two classic control-loop bugs turn rebalancers into cluster destroyers:
1. **Single-Dimension Blindness:** Balancing solely on QPS puts ten memory-hungry analytics slices onto one worker until it OOM-kills, while another worker hits 100% NIC saturation with tiny QPS.
2. **Rebalancing Oscillation (Thrashing):** Imagine a 30-second burst hits Slice 9 on Worker A (CPU jumps to 85%). A reactive rebalancer immediately moves Slice 9 to Worker B. Transferring 200 MB of state spikes Worker B's CPU/NIC to 86%—so the next solver tick moves Slice 9 *back* to Worker A (or to Worker C)! Under noisy traffic, the cluster enters a positive-feedback death spiral where migration overhead itself triggers endless migrations.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Instantaneous Threshold Trigger (Single Metric)** | Easy to code (`if cpu > 80% move`). | Extreme thrashing on bursty traffic; ignores RAM/NIC; ignores cache-warmth move cost. | Never in production. |
| **B. Exact Global ILP / MILP Bin-Packing Every Tick** | Mathematically optimal packing. | Exponential runtime on 2M slices × 100K workers; tends to reshuffle huge portions of the fleet for tiny gains. | Offline capacity planning, not real-time loops. |
| **C. Multi-Dim Normalized Cost + Dual-EWMA + Hysteresis + Churn Budget (Local Search / Simulated Annealing)** | Runs in `< 1s` incrementally; balances CPU/RAM/NIC simultaneously; provably damps oscillation and caps state-transfer storms. | Locally optimal (typically within 2–3% of theoretical optimum—more than sufficient!). | **Chosen Approach** (Production standard at Meta Shard Manager & Google Slicer). |

#### Concrete Mechanics
1. **Multi-Dimensional Worker Load Vector:** Normalize every worker `w`'s resource usage against its heterogeneous capacity:
   `u_w = [cpu / cap_cpu, mem / cap_mem, net / cap_net, disk_iops / cap_iops]`
   Define worker imbalance penalty using a convex function (e.g., sum of squared utilizations `Σ (u_w,d)^2`, plus a steep barrier penalty above 80% on *any* single dimension). Because squares grow super-linearly, moving load off a 90%-RAM worker onto a 40%-RAM worker yields a massive objective reduction, even if CPU is balanced.
2. **Dual-Timescale EWMA Filtering:**
   - **Slow EWMA (`τ = 5 min`):** Drives steady-state bin-packing and cold merges, ignoring transient 10-second blips.
   - **Fast EWMA (`τ = 15 sec`):** Triggers *only* for **Emergency Overload Shedding** when a worker crosses a critical threshold (e.g., >90% CPU or >88% RAM) to avert an imminent OOM.
3. **Hysteresis Deadband & Explicit Move-Cost Accounting:**
   A candidate move `Slice s: A -> B` is approved **only if**:
   `Imbalance_Reduction(A, B) > Move_Cost(s) + Hysteresis_Margin`
   where `Move_Cost(s)` incorporates `state_size_mb` (network + warm-up cost) and `cache_hit_penalty`. In practice, we enforce a deadband (trigger rebalance only if source > **80%** AND destination post-move stays < **68%** AND net improvement >= **15%**).
4. **Cooldowns & Hierarchical Churn Budgets:**
   - **Per-Slice Cooldown:** A slice moved for load balancing cannot move again for `5 minutes` (unless its host dies or enters emergency OOM).
   - **Global & Per-Worker Churn Budgets:** Cap simultaneous migrations to `<= 2%` of total slices cluster-wide, `<= 2` active outgoing/incoming handovers per worker, and `<= 20%` of each worker's NIC bandwidth reserved for state streaming.

```text
Worker Load %
 100% |================== EMERGENCY SHEDDING (>90%, Fast EWMA 15s) ==========
  90% | - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
  80% |======== REBALANCE TRIGGER (>80%, Slow EWMA 5m) ======================
      |      /\
  70% |-----/--\------- HYSTERESIS DEADBAND (DO NOT MOVE) -------------------
      |    /    \   /\         <-- Absorbs normal traffic noise; zero churn!
  60% |---/------\-/--\------------------------------------------------------
      |  /        v    \_______  (Target destination ceiling: < 68%)
  50% |======================================================================
      +--------------------------------------------------------------------> t
```

---

### Deep Dive 3: Safe Stateful Handover & Split-Brain Prevention

#### The Bottleneck & Failure Scenario
Consider the deadliest distributed-systems bug in stateful clusters—the **Zombie Worker**:
1. Worker A owns Slice 42 (`gen = 7`) and suffers a 20-second JVM GC pause or asymmetric network partition (it can still reach the backend database, but its heartbeats to the Assigner are dropped).
2. The Assigner declares Worker A dead and assigns Slice 42 (`gen = 8`) to Worker B.
3. Worker A wakes up from its GC pause, unaware it lost ownership, and flushes buffered writes for Slice 42 to shared storage *after* Worker B has already written newer state—silently corrupting customer data!
Simultaneously, for *planned* migrations (load balancing or rolling deploys), revoking Worker A before Worker B has loaded 500 MB of warm state causes a multi-second blackout on every rebalance.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Stop-the-World Revoke -> Cold Start** | Simple state machine. | Multi-second outage per moved slice; unacceptable for latency-sensitive services. | Offline batch jobs only. |
| **B. Best-Effort Soft Handover (No Fencing)** | Fast cutover. | Vulnerable to zombie-worker split-brain during GC pauses or partitions. | Stateless/idempotent read-only caches only. |
| **C. Cooperative Pre-Warming + Monotonic Leases + Storage-Enforced Fencing Tokens** | `< 50ms` cutover pause on planned moves; mathematically prevents split-brain writes even under arbitrary GC pauses or clock skew. | Requires `PrepareStandby` app hook and storage-side fencing check. | **Chosen Approach** (Gold standard for stateful orchestration). |

#### Concrete Mechanics
We split ownership transitions into **two distinct paths**—a zero-downtime **Cooperative Path** for planned moves and a lease-fenced **Crash Recovery Path** for sudden failures:

1. **4-Phase Cooperative Stateful Handover (Planned Rebalance / Drain):**
   - **Phase 1 (`PRE_WARM`):** Assigner issues `PREPARE_STANDBY(Slice 42)` to Worker B. Worker B streams the checkpoint/cache snapshot from Worker A (or shared object store/WAL) and tails live updates until replication lag `< 10ms`. Worker A serves 100% of live traffic.
   - **Phase 2 (`DRAIN`):** Assigner issues `DRAIN_AND_REVOKE(Slice 42)` to Worker A. Worker A stops accepting new writes, flushes the final delta, and ACKs `DRAINED` (taking ~10–30ms).
   - **Phase 3 (`COMMIT & PROMOTE`):** Assigner atomically increments `generation_id` (`7 -> 8`) in the Consensus Store and issues `PROMOTE_PRIMARY(token = 8)` to Worker B.
   - **Phase 4 (`ROUTE & FENCE`):** Distributors push `Δ(7 -> 8)` to Clerks. Any stray request hitting A returns `WRONG_OWNER(B, 8)`.
2. **Crash / Partition Path & Monotonic Fencing Tokens:**
   - Every worker holds a **monotonic local lease** (`lease_expiry = now_mono + 10s`, renewed every 2s). If Worker A cannot renew its lease, it proactively **self-fences** (stops serving Slice 42) when its local monotonic timer expires.
   - **Why Leases Alone Are Not Enough:** A 20-second GC pause can freeze Worker A *after* it checks its lease and *before* its TCP packet leaves the kernel. Therefore, **every durable write** from a worker carries `fencing_token = generation_id`. The storage engine (e.g., Raft/Spanner/Postgres/S3 conditional Put) atomically checks:
     `if (req.fencing_token < slice.max_seen_token) return ERR_STALE_FENCING_TOKEN;`
     Once Worker B performs its first write (or explicit fence RPC) with `token = 8`, zombie Worker A's delayed packet (`token = 7`) is guaranteed to be rejected!

```text
Worker A (Old: G=7)      Assigner (Consensus)      Worker B (New)     Storage
       |                          |                      |               |
       |<==== Live Traffic =======|                      |               |
       |                          |--1. PREPARE_STANDBY->|               |
       |<======= Async State/Cache Stream ===============|               |
       |                          |<-2. READY (<10ms)----|               |
       |<--3. DRAIN_AND_REVOKE----|                      |               |
       |--Flush final delta (G=7)-+----------------------+-------------->|
       |--4. ACK DRAINED--------->|                      |               |
       |                   [Commit G=8 in etcd]          |               |
       |                          |--5. PROMOTE (G=8)--->|               |
       |                          |                      |--Fence(G=8)-->|
       | [Zombie A wakes late!]   |                      |  [max=8 set]  |
       |--Stale Write (token=7)---+----------------------+-------------->|
       |<--ERR_STALE_FENCING_TOKEN-----------------------+---------------|
```

---

### Deep Dive 4: Automatic Hot-Shard Splitting, Cold-Shard Merging & Multi-AZ Placement

#### The Bottleneck & Failure Scenario
Moving slices solves *worker-level* imbalance, but fails completely when a **single slice** grows hotter than one worker's entire CPU or NIC capacity (the **"hot-potato problem"**—moving it from Worker A to Worker B just blows up Worker B!). Conversely, after a major event (e.g., Black Friday or a Rubrik mass-recovery drill) finishes, millions of tiny split slices sit cold, wasting Assigner RAM and Clerk routing cache. Finally, if a slice's Primary and Warm Standby land in the same rack or AZ, a single top-of-rack switch failure destroys both live ownership and warm recovery simultaneously.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Over-Provision Fixed Partitions (e.g., 100K static)** | No dynamic split/merge code. | Still defeated by a single skewed range; wastes overhead when cluster is small; painful to re-shard later. | Static small-to-medium systems. |
| **B. Uniform Midpoint Key Splitting** | Simple math (`mid = (L+R)/2`). | Useless if all hot keys sit in the top 5% of the range—requires 5+ cascading splits to isolate the heat. | Uniformly distributed workloads only. |
| **C. Load-Weighted Dynamic Splitting + Hot-Key Read Replication + Cold Merging + Domain Constraints** | Isolates skewed sub-ranges in 1 split; handles un-splittable single hot keys; keeps slice count bounded; survives full AZ outage. | Requires lightweight sub-slice sketch telemetry on workers and split/merge protocol support. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Load-Weighted Sub-Slice Splitting (Not Midpoint Splitting!):**
   - Workers only pay telemetry overhead on **hot slices** (slices exceeding e.g. 50% of target slice budget). For hot slices, the worker maintains a lightweight **Count-Min Sketch / Key-Histogram** across 16–64 sub-buckets of `[L, R)` and reports the **median-load key `M`** (where ~50% of CPU/QPS falls left of `M` and ~50% right).
   - **Zero-Copy Local Split, Then Migrate:** The Assigner issues `SPLIT(Slice [L,R) at M, gen=G+1)` *on the same Worker A first*. Worker A bifurcates its in-memory index locally in milliseconds with zero network transfer, yielding `[L, M)` and `[M, R)`. On the very next solver tick, the standard Cooperative Handover migrates one half (`[M, R)`) to a cool Worker B.
2. **What If a *Single* Key Is Hot (Un-splittable)?**
   - If the histogram shows `> 80%` of slice load comes from a single key `K*`, splitting cannot divide `K*`.
   - For **read-heavy** workloads, the Assigner transitions the slice to `READ_REPLICATED` mode with `R` replicas (`R = 2..N` across workers). Clerks see multiple worker endpoints for that slice and route via **Power-of-Two-Choices (P2C)** least-loaded selection. (For write-heavy single keys, see Curveball Q1.)
3. **Cold-Shard Merging:**
   - Adjacent slices `[A, B)` and `[B, C)` whose combined Slow-EWMA load stays below `20%` of target slice budget for `> 15 min` are co-located onto one worker and atomically merged back into `[A, C)` under generation `G+1`, capping total cluster slice count at `~40 × N_workers`.
4. **Multi-AZ & Rack Failure-Domain Placement:**
   - **Hard Constraints:** `Primary.AZ != WarmStandby.AZ` and `Primary.Rack != WarmStandby.Rack`. Never place Primary and Standby both on Spot instances.
   - **AZ Headroom Invariant:** Across `Z = 3` AZs, balance total load evenly (`~33.3%` per AZ) and keep target utilization `<= 65%` so an entire AZ blackout shifts only `+50%` load onto the two surviving AZs (`65% -> 97%` peak, absorbed without cascading collapse while autoscaler provisions replacement capacity).

```text
Hot-Slice Split & Multi-AZ Anti-Affinity:
  Before: Worker A (AZ-1) holds [0x10..0x90) @ 92% CPU (hot cluster near 0x70)
  Step 1 (Local Split at load-median 0x68, zero net copy):
          Worker A (AZ-1) holds [0x10..0x68) @ 46% + [0x68..0x90) @ 46%
  Step 2 (Cooperative Move of [0x68..0x90) + Cross-AZ Warm Standbys):
          AZ-1 (Worker A): Primary [0x10..0x68) | Standby [0x68..0x90)
          AZ-2 (Worker B): Primary [0x68..0x90) | Standby [0x10..0x68)
          AZ-3 (Worker C): Spare headroom + Secondary Standbys
```

---

### Deep Dive 5: Control-Plane Scalability, Assignment Dissemination & Assigner Failover

#### The Bottleneck & Failure Scenario
Even with an optimal solver, two infrastructure walls threaten a 100K-worker cluster:
1. **The `O(Workers + Clerks)` Connection & Fan-Out Storm:** If 100K workers and 100K Clerks open direct gRPC streams to one Assigner leader, the leader burns 100% CPU on TLS termination, protobuf serialization, and TCP socket management—starving the actual solver loop.
2. **Assigner Crash or Consensus Quorum Loss:** If the Assigner leader gets OOM-killed or etcd loses quorum for 30 seconds, naive workers whose 10-second leases expire would *simultaneously drop all 2,000,000 slices*, turning a brief control-plane hiccup into a catastrophic 100% data-plane outage!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Clerks & Workers Watch etcd Directly** | No custom distributor service. | etcd collapses above a few thousand watchers + high diff churn; leaks consensus limits into data plane. | Small clusters (<500 nodes). |
| **B. Direct Streams to Monolithic Assigner** | One less hop. | Assigner leader becomes CPU/NIC/FD bottleneck past ~5K–10K nodes; blast radius spans all services. | Medium clusters (<5K nodes). |
| **C. Per-Target Sharded Assigners + Stateless Multi-AZ Distributor Tier + Freeze-on-Outage Leases** | Scales linearly past 100K+ workers/Clerks; `< 500ms` delta convergence; Data Plane survives total Control Plane outage cleanly. | Extra stateless hop (Distributor) to operate and monitor. | **Chosen Approach** (Google Slicer / Databricks Dicer architecture). |

#### Concrete Mechanics
1. **Stateless Multi-AZ Distributor Tier:**
   - Deploy 50–200 stateless **Distributor** pods across AZs. Each Distributor handles ~1,000–2,000 worker/Clerk streams locally within its AZ (eliminating cross-AZ fan-out costs!).
   - **Inbound Aggregation:** Distributors coalesce 2,000 worker heartbeats every 2 seconds into a single compressed batch RPC to the Assigner (cutting inbound Assigner RPCs from 50K/s to ~100/s!).
   - **Outbound Delta Fan-Out:** The Assigner pushes each generation diff `Δ(G -> G+1)` once to the 100 Distributors; Distributors fan it out in parallel to 100K Clerks in `< 500ms`.
2. **Per-Target Assigner Isolation:**
   - Partition the Control Plane by `target_id` (service/cluster namespace). Different services run on different Assigner leaders so a chaotic service experiencing a deploy storm cannot delay rebalancing for mission-critical services.
3. **Graceful Control-Plane Outage ("Lease Freeze Mode") & Fast Leader Recovery:**
   - Workers distinguish between *"I am partitioned from everyone"* and *"The Assigner is down."* If Distributors report `ASSIGNER_UNREACHABLE` (while inter-AZ peer mesh / health checks remain healthy), workers enter **Freeze Mode**: they retain existing slice ownership (`gen = G`) and keep serving traffic without triggering self-revocation, while blocking any new migrations.
   - Meanwhile, a **Hot-Standby Assigner** acquires the etcd leader lock in `< 5s`, reads the latest `(generation_id, snapshot_uri)` from etcd/S3, collects one round of fresh worker heartbeats (~2–4s) to rebuild live load state, and resumes normal rebalancing with zero dropped traffic.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Control-Plane Network Partition (20K Workers Look "Dead")** | Assigner thinks 40% of fleet crashed and tries to move 800K slices onto surviving workers -> instant cascading OOM meltdown! | **Min-Healthy-Fleet Circuit Breaker:** If `> 20%` of workers fail heartbeats within 60s, automatically **freeze all reassignments** and page SRE—statistically a network partition or bad rollout, not simultaneous hardware deaths. |
| **Gray Failure (Worker Alive, Heartbeats OK, but Disk/NIC Limping)** | Worker keeps passing ping checks while dropping 30% of data-plane RPCs or serving 5s tail latency. | **Composite Health Scoring:** Combine worker self-reports with **Clerk-observed RPC error rates and p99 latency** (reported via Distributors). Automatically cordon & drain workers whose Clerk-observed error rate exceeds 3σ of fleet peers. |
| **Assigner Leader Crash** | Rebalancing halts; risk of mass lease expiry if mishandled. | Workers/Clerks stay on cached generation `G` (Data Plane 100% unaffected); standby Assigner promotes via etcd lease in `< 5s` and rebuilds telemetry from Distributors. |
| **Full AZ Outage (33% Fleet Lost Suddenly)** | Remaining 2 AZs face +50% load surge; huge simultaneous failover storm. | Pre-provisioned cross-AZ **Warm Standbys** promote immediately (`< 10s`) bypassing normal steady-state churn caps; emergency load shedding drops low-priority traffic until autoscaler replaces capacity. |
| **Buggy Solver Deploy (Runaway Churn)** | Infinite slice reshuffling saturates NICs and wipes caches. | Hard **immutable churn guardrail** enforced outside the solver (in the Commit Gate): reject any plan moving `> max_churn_pct_per_min`; instant global `rebalance_frozen` kill switch; run new solver versions in **Shadow/Dry-Run Mode** first. |
| **Stale Clerk Routing Cache** | Traffic sent to wrong worker after cutover. | Workers reply `WRONG_OWNER(redirect_hint, current_gen)`; Clerk immediately patches local entry + triggers background delta sync from Distributor. |

### Observability & Security
- **Golden SLIs & P0 Alerts:**
  - *Balance Health:* **Load Skew Ratio** (`max_worker_load / mean_worker_load`, target `< 1.25`), hot-worker count (`> 85%` on any resource dimension).
  - *Safety (P0 Page):* **Dual-Owner / Split-Brain Count** (must be `0`), **Storage Fencing Rejections** (spikes indicate zombie workers or lease tuning bugs), **Unassigned Slice-Seconds** (slices with no healthy Primary).
  - *Stability:* **Churn Rate** (% slices moved/min), **Thrashing Detector** (slices moved `>= 3` times in 30 min), **Cooperative Handover Cutover Pause (`p99 < 50ms`)**, and **Clerk Generation Convergence Lag (`p99 < 1s`)**.
- **Distributed Tracing:** Tag every migration with a `rebalance_plan_id` and `generation_id` across Assigner -> Distributor -> Old/New Worker -> Storage Fence so engineers can trace any latency spike to the exact slice handover.
- **Zero-Trust Security:** Every worker and Clerk authenticates via **mTLS + SPIFFE SVIDs**. Assignment tokens (`slice_id, worker_id, generation_id, expiry`) are cryptographically signed by the Assigner so a compromised worker cannot spoof ownership of another tenant's slice or forge a higher fencing token.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if a single *write-heavy* hot key (e.g., a global counter or a mega-tenant ingestion stream) saturates one worker? Read replication won't help writes!**
> Splitting key ranges cannot divide one key, and read replicas don't absorb writes. For write-heavy single hot keys, we combine two patterns: (1) **Bounded Write Salting / Sub-Sharding**—tag the hot key in the Assigner as `SALTED(N)` so Clerks append a deterministic salt (`key#0..N-1`), spreading writes across `N` workers while a background/read-time aggregator merges partial state; (2) **Per-Key Admission Control & Request Coalescing**—protect the host worker from OOMing co-located tenants by isolating the hot key onto a dedicated worker and enforcing per-key rate limits/backpressure.

**Q2: How do you handle a "poison-pill" shard or task that crashes whichever worker it lands on (crash-loop cascade)?**
> Without protection, the Assigner sees Worker A crash, moves the poison slice to Worker B, crashes B, moves it to C, and systematically murders the entire 50K-node cluster! We track a rolling **Slice Crash Counter** (`distinct_workers_crashed_within_10m`). If a slice is implicated in `>= 3` crashes across distinct workers, the Assigner **quarantines** it onto a small, isolated **Quarantine Worker Pool** (or halts assignment and alerts the owning team/DLQ) so it can never infect the main fleet.

**Q3: How do you rebalance a heterogeneous fleet mixing different VM sizes (e.g., `c6i.4xlarge`, `r6i.16xlarge`) and Spot vs. On-Demand instances?**
> Never balance by raw slice count or raw CPU cores. Normalize every worker's utilization by its declared capacity vector `(cap_cpu, cap_mem, cap_net)` so a 64-core node naturally absorbs ~4x the load of a 16-core node at identical `60%` utilization. For Spot instances, enforce a placement rule that a slice's **Primary and Warm Standby can never both run on Spot**, and wire cloud 2-minute Spot interruption notices directly into `POST /workers/{id}:drain` to trigger immediate cooperative handover before VM termination.

**Q4: How do you coordinate with Kubernetes rolling deployments or cluster autoscaler scale-downs without causing SLA drops?**
> Integrate the Control Plane with K8s **PodDisruptionBudgets (PDBs)** and `PreStop` lifecycle hooks. Before terminating a pod, the deployment controller calls our `DrainWorker` API. The Assigner marks the worker `DRAINING` (blocking inbound placements), accelerates cooperative handover of its slices using a dedicated maintenance churn budget, and only returns `DRAINED` (allowing pod termination) once `owned_primary_slices == 0`—ensuring zero-downtime rolling upgrades across 50K nodes.

**Q5: Why build a Stateful Shard Rebalancer instead of just putting all tasks in Kafka / SQS and letting workers pull?**
> Pull-based queues (SQS/Temporal task queues) are ideal for **stateless, independent jobs** where any worker can pick up any message with zero local state. They break down when tasks require **large local warm state** (GBs of in-memory cache, RocksDB/NVMe indexes, ML weights), **strict per-key ordering**, or **sub-millisecond synchronous RPC routing**. Note that Kafka's consumer group protocol (`CooperativeStickyAssignor`) solves basic partition ownership, but lacks multi-dimensional CPU/RAM load awareness, dynamic key-range splitting, warm-standby pre-warming, and 100K-Clerk RPC routing.

**Q6: How do you prevent clock skew across 50,000 servers from breaking lease-based split-brain protection?**
> First, never use wall-clock time (`CLOCK_REALTIME` / NTP, which jumps backward/forward) to measure lease expiration—always measure lease TTL locally using **`CLOCK_MONOTONIC`** with a conservative drift bound (e.g., Assigner waits `lease_ttl × (1 + max_drift)` before assuming expiry). Second, treat time-based leases strictly as an **optimization for fast read fencing**, never as the sole guardian of data integrity: **monotonic fencing tokens (`generation_id`) validated atomically by the durable storage layer** guarantee zero write corruption even under arbitrary clock drift or multi-minute GC pauses.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Strict 3-tier split: **Control Plane** (Per-Target Assigner + etcd/S3) -> **Stateless Multi-AZ Distributors** (fan-in/fan-out) -> **Data Plane** (100K Clerks + 50K–100K Workers). |
| **Placement Paradigm** | **Centralized Dynamic Shard Assigner** (Slicer/Dicer model) over continuous 64-bit key ranges `[start, end)`—beats load-blind consistent hashing on stateful skewed workloads. |
| **Anti-Thrashing & Load Math** | Multi-dim normalized vector `(CPU, RAM, NIC, IOPS)` + convex squared penalty + **Dual-EWMA** (5m steady / 15s emergency) + **Hysteresis Deadband** + **Cooldowns** + **<=2% Churn Budget**. |
| **Split-Brain & Handover** | **4-Phase Cooperative Handover** (`PRE_WARM -> DRAIN -> COMMIT G+1 -> PROMOTE`, `< 50ms` pause) + monotonic local leases + **Storage-Enforced Fencing Tokens** (blocks zombie writes). |
| **Hot-Shard Mitigation** | Worker **Count-Min / Key-Histogram** reports median-load split point -> zero-copy local split -> migrate half; un-splittable read hot keys -> `READ_REPLICATED` + P2C routing; cold adjacent slices auto-merge. |
| **Failure Domains** | Hard anti-affinity (`Primary.AZ != Standby.AZ`, `Rack` isolation, never both on Spot) + `<= 65%` target AZ load so 1 full AZ loss is absorbed without cascading failure. |
| **Scale & Resiliency** | Clerks cache 96 MB map locally (`< 1ms` lookup); Distributors stream compressed `Δ(G->G+1)` diffs (`< 500ms`); **Freeze Mode** survives total Control-Plane outage; **Min-Healthy-Fleet Circuit Breaker** (`>20%` drop) halts partition meltdowns; **Quarantine Pool** stops poison-pill cascades. |
