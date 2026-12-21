# Design a Multi-Tenant Resource Quota & Governor Limits Enforcement Service

> **Target Context:** Cloud SaaS Governance (Salesforce, Amazon, Microsoft, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Multi-Tenant Resource Quota & Governor Limits Enforcement Service is the central nervous system that protects shared cloud infrastructure from noisy neighbors while enforcing contractual entitlements across millions of organizations, workspaces, teams, and users. Unlike a standalone API rate limiter that only counts HTTP requests per second, an enterprise SaaS governor (such as Salesforce Governor Limits, AWS Service Quotas, or Google Cloud Quota Enforcement) must unify **four fundamentally different resource limit classes** behind a single enforcement interface: ephemeral **short-window rate limits** (RPS/TPM), **concurrent in-flight execution leases** (active queries/workflows/LLM jobs), **hard storage/count quotas** (max custom objects, seats, GB), and **rolling daily/monthly API & AI-credit quotas**.

Three core architectural tensions define this system at scale:

1. **Sub-2ms Inline Enforcement vs. Global Multi-Region Accuracy:** Quota checks sit directly on the critical path of every API request, database query, and LLM invocation (millions of checks/sec). A cross-region consensus round-trip on every request would blow the latency budget by 50x, yet naive local-only counters allow a botnet or runaway script spread across 2,000 edge gateways to overshoot a tenant's quota by orders of magnitude.
2. **Heterogeneous Consistency Semantics Under One API:** A 2% overshoot on a 10,000 RPS burst rate limit is operationally harmless; an overshoot on a `max_seats = 50` license quota or `max_custom_objects = 500` schema limit breaks contracts and corrupts storage layouts; a leaked concurrency slot from a crashed worker permanently deadlocks a tenant's execution pipeline. One naive counter implementation cannot satisfy all four classes.
3. **Strict Tenant Isolation vs. Shared Infrastructure Utilization (Oversubscription):** Cloud SaaS platforms routinely oversubscribe physical compute and DB capacity by 5x–10x because tenants rarely peak simultaneously. During a correlated spike or downstream brownout, every tenant may still be *under* its static contractual quota while the shared cluster melts down—requiring dynamic hierarchical borrowing in calm periods and priority-aware adaptive load shedding under stress.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Unified 4-Class Quota Enforcement:** Enforce (a) **Short-Window Rate Limits** (RPS, LLM tokens/min), (b) **Concurrent In-Flight Execution Leases** (active queries, async jobs, agent runs with TTL heartbeats), (c) **Hard Storage/Count Quotas** (seats, custom objects, GB stored), and (d) **Rolling Daily/Monthly Quotas** (24-hr rolling API calls, monthly AI credits) through a single `CheckAndAcquire` contract.
2. **Hierarchical Quota Trees & Burst Borrowing:** Evaluate multi-level scopes (`Org -> Workspace -> Team -> User`) with guaranteed floors, soft limits, hard caps, and dynamic overage borrowing from spare parent pool capacity.
3. **Sub-2ms Edge Enforcement & Policy Propagation:** Serve inline allow/deny decisions with actionable explainability headers (`Retry-After`, `X-Quota-Scope`, `X-Quota-Remaining`) and propagate admin limit upgrades/overrides globally within `< 5s`.
4. **Adaptive Overload Protection & Priority Tiers:** Automatically shed lower-priority and burst-borrowing traffic (`P3 -> P2 -> P1`) when shared backend health degrades, preserving SLA floors for `P0` interactive enterprise traffic.
5. **Shadow Mode, Alerts & Audit Trail:** Support `DRY_RUN / SHADOW` enforcement for new policies, threshold webhooks (80%/95%/100% consumed), and auditable rejection/override logs for customer support and billing reconciliation.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Inline Latency** | Local fast-path (99% of rate/rolling checks): `< 0.1ms` p50, `< 0.5ms` p99; Regional Authority RPC (leases/tail checks): `< 2ms` p99; Hard count mutations: `< 15ms` p99. |
| **Throughput** | **5M checks/sec** sustained, **20M checks/sec** peak globally across 5 regions. |
| **Availability** | **99.995%** for the inline Enforcement Data Plane; **99.95%** for Control Plane policy CRUD. |
| **Accuracy / Overshoot** | Rate/Rolling quotas: bounded global overshoot `<= 1–2%` during bursts (exact at tail); Hard storage/count quotas: **0% overshoot (strict ACID)**; Concurrency leases: bounded zombie recovery `<= 30s`. |
| **Failure Safety** | Per-resource configurable **`FAIL_OPEN`** (protect revenue/UX for soft rate limits) vs. **`FAIL_CLOSED`** (protect DB/GPU stability for heavy concurrency & hard limits). |
| **Policy Propagation** | Quota increases / emergency tenant blocks propagate to all edge nodes within `< 5s` p99. |

### Out of Scope
- Invoicing, payment collection, and dunning (we emit metered usage/overage rollups to the Billing System; see Billing & Subscription Management).
- Fine-grained RBAC / OAuth authentication and row-level ACL evaluation (we consume verified `org_id`, `workspace_id`, `team_id`, `user_id`, and `tier` claims from the Auth Gateway).
- L3/L4 volumetric DDoS mitigation (handled upstream by edge WAF/CDN before tenant-aware governance).

---

## 3. Back-of-the-Envelope Estimations

Assume a global enterprise cloud SaaS platform (Salesforce / AWS / M365 scale): **10M organizations**, **50M workspaces/teams**, **200M users**, and **2,000 Edge API Gateways / Envoy Sidecar Nodes** distributed evenly across **5 global regions** (400 edge nodes/region).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Global Check QPS (Avg / Peak)** | 500K active enterprise orgs + long tail | **5M avg / 20M peak QPS** |
| **Per-Region Peak Check QPS** | 20M peak / 5 regions (40% max skew to US-East) | **~4M avg / ~8M peak QPS** |
| **Naive Remote RPCs (No Leasing)** | 20M QPS × 3 hierarchy levels (User/Team/Org) | **60M RPCs/sec** (unviable) |
| **Batched Authority RPCs (Leasing)** | 99.5% local hit rate (avg batch = 200 credits) | **~100K–300K RPCs/sec global** |
| **Hard Count Quota Mutations** | Object/seat creates (~0.25% of total traffic) | **~50K QPS global** |
| **Active In-Flight Leases (Peak)** | 20M concurrent queries/jobs × 128 B/lease | **~2.56 GB RAM global** |
| **Hot Quota State Working Set** | 20M active buckets (10% of 200M) × 256 B | **~5 GB RAM / region** |
| **Policy Metadata Store (Control)** | 200M rules + hierarchy nodes × 500 B | **~100 GB** (SQL) |
| **Telemetry / Audit Event Volume** | Edge-aggregated allowed + raw denies (~100K EPS × 300 B) | **~30 MB/s (~2.6 TB/day raw)** |

### Architectural Implications
- **Local Token-Batch Leasing Is Non-Negotiable:** Calling a central Redis or RPC service on **20M checks/sec** across 3 hierarchy levels (**60M RPCs/sec**) would consume thousands of CPUs, saturate intra-DC NICs, and inject multi-millisecond tail latency into every API call. Handing dynamically-sized credit batches to edge gateways collapses central authority load by **~200x** while delivering `< 0.1ms` in-memory enforcement for 99%+ of requests.
- **Co-Locate an Org's Entire Hierarchy on One Authority Shard:** With only **~5 GB** of active counter/lease state per region, a 32-shard in-memory Regional Quota Authority cluster holds an entire region's hot state in RAM (~160 MB/shard) with massive headroom. Sharding by `org_id` guarantees that evaluating `Org -> Workspace -> Team -> User` and borrowing parent capacity executes atomically on a single shard—zero distributed locks.
- **Aggregate Allowed Telemetry at the Edge:** Emitting 20M raw check logs/sec would generate `~500 TB/day` of logging spend. Gateways must aggregate allowed metrics into 10-second tumbling counters in memory and stream only raw `DENIED`, `BORROWED`, and `POLICY_CHANGE` events to Kafka.

---

## 4. Core Entities & Data Model

Because the four limit classes require fundamentally different consistency guarantees, we separate **durable policy & hard-count ownership** (Control Plane SQL) from **high-velocity ephemeral counters & leases** (Regional Quota Authority RAM) and **lock-free edge caches**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Quota Policies, Hierarchy Tree, Hard Storage/Count Quotas** | **Distributed SQL (CockroachDB / Spanner) or Sharded PostgreSQL** (`shard = org_id`) | Strict ACID transactions for `hard_resource_counters` (zero seat/object overshoot); strong versioning for policy updates; clean auditability. |
| **Rate Limits, Concurrency Leases, Rolling Quota Authority** | **Custom Sharded In-Memory Go/Rust Authority** (or **Redis Cluster** w/ Lua + AOF) | Sub-millisecond atomic evaluation across an entire org's hierarchy tree; native min-heap/ZSET lease expiration; predictable latency without GC pauses. |
| **Edge Policy & Credit Lease Cache** | **In-Process Lock-Free Map (Sidecar / Gateway RAM)** | `< 0.1ms` atomic CAS decrement on the hot path; survives brief Authority hiccups via remaining leased credits. |
| **Usage Rollups, Billing Overage & Audit Logs** | **Kafka + Flink + ClickHouse / S3 Iceberg** | Durable monthly AI-credit ledger reconciliation, customer quota dashboards, and forensic denial debugging. |

### Concrete Schema Outline

#### A. Control Plane & Hard Count Quotas (Sharded SQL by `org_id`)
```sql
-- 1. Organizational Hierarchy Tree (Materialized Path for O(1) ancestor lookup)
CREATE TABLE quota_nodes (
  org_id         UUID        NOT NULL, -- Shard key: co-locates entire tree
  node_id        UUID        NOT NULL,
  parent_node_id UUID,
  node_type      VARCHAR(16) NOT NULL, -- ORG | WORKSPACE | TEAM | USER
  tree_path      TEXT        NOT NULL, -- "/org_1/ws_4/team_9/usr_42"
  tier           VARCHAR(24) NOT NULL, -- ENTERPRISE | PRO | FREE
  PRIMARY KEY (org_id, node_id)
);

-- 2. Unified Quota Rules Across All 4 Limit Classes
CREATE TABLE quota_limits (
  org_id               UUID        NOT NULL,
  node_id              UUID        NOT NULL,
  resource_key         VARCHAR(64) NOT NULL, -- "api.calls", "llm.tokens", "soql.conc"
  limit_class          VARCHAR(20) NOT NULL, -- RATE | CONCURRENCY | HARD_COUNT | ROLLING
  guaranteed_floor     BIGINT      NOT NULL DEFAULT 0, -- Reserved under overload
  soft_limit           BIGINT      NOT NULL, -- Triggers alerts / burst-borrowing
  hard_limit           BIGINT      NOT NULL, -- Absolute ceiling (w/ borrowing)
  window_seconds       INT,                  -- 1/60 for RATE; 86400/2592000 for ROLLING
  borrow_from_parent   BOOLEAN     NOT NULL DEFAULT FALSE,
  enforcement_mode     VARCHAR(12) NOT NULL DEFAULT 'ENFORCE', -- ENFORCE | SHADOW
  fail_policy          VARCHAR(12) NOT NULL DEFAULT 'FAIL_OPEN', -- FAIL_OPEN|FAIL_CLOSED
  policy_version       BIGINT      NOT NULL DEFAULT 1,
  PRIMARY KEY (org_id, node_id, resource_key)
);

-- 3. Authoritative Hard Storage / Count Quotas (Strict ACID, Zero Overshoot)
-- Supports 2-phase reserve -> commit/release for slow object provisioning
CREATE TABLE hard_resource_counters (
  org_id          UUID        NOT NULL,
  node_id         UUID        NOT NULL,
  resource_key    VARCHAR(64) NOT NULL, -- "custom_objects", "licensed_seats", "storage_mb"
  committed_count BIGINT      NOT NULL DEFAULT 0 CHECK (committed_count >= 0),
  reserved_count  BIGINT      NOT NULL DEFAULT 0 CHECK (reserved_count >= 0),
  hard_limit      BIGINT      NOT NULL,
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (org_id, node_id, resource_key),
  CONSTRAINT chk_within_limit CHECK (committed_count + reserved_count <= hard_limit)
);
```

#### B. Regional Quota Authority (In-Memory State Structures, Sharded by `org_id`)
```text
Shard Key: hash(org_id) % NUM_SHARDS (One Org Tree = One Authority Shard)
  1. RATE State:
       GCRA { tat_ns, emission_interval_ns, burst_offset_ns }
  2. CONCURRENCY State:
       LeaseSet { active_count, limit,
                  leases: Map<lease_id, expiry_ms>,
                  expiry_heap: MinHeap<(expiry_ms, lease_id)> }
  3. ROLLING State:
       WindowedLedger { bucket_epoch, consumed_total,
                        leased_batches: Map<edge_id, Lease> }
```

---

## 5. API & System Interface Contract

Inline enforcement uses **gRPC (Protobuf)** from local sidecars/SDKs and Envoy `ext_authz` filters, while admin policy management uses authenticated REST with optimistic concurrency (`If-Match`).

### 1. Unified Inline Enforcement RPC (`CheckAndAcquire`)
```protobuf
rpc CheckAndAcquire(QuotaCheckRequest) returns (QuotaCheckResponse);
```
**Request Payload (Logical JSON View):**
```json
{
  "request_id": "req_9f81c2a0",
  "org_id": "org_acme",
  "hierarchy_path": ["org_acme", "ws_sales", "team_emea", "usr_881"],
  "priority_tier": "P1_STANDARD",
  "demands": [
    { "resource_key": "api.rps", "limit_class": "RATE", "cost": 1 },
    { "resource_key": "soql.concurrent", "limit_class": "CONCURRENCY", "cost": 1, "lease_ttl_ms": 15000 },
    { "resource_key": "ai.credits.monthly", "limit_class": "ROLLING", "cost": 250 }
  ]
}
```
**Response (`ALLOWED` or `DENIED`):**
```json
{
  "decision": "ALLOWED",
  "lease_id": "ls_7741a9",
  "fencing_token": 489201,
  "lease_expires_at_ms": 1797871789000,
  "borrowed_from_node": "ws_sales",
  "enforcement_source": "LOCAL_BATCH_AND_REGIONAL_LEASE",
  "headers": {
    "X-Quota-Remaining": "14200",
    "X-Quota-Scope": "team_emea",
    "Retry-After": "0"
  }
}
```
*(When `DENIED`, returns `denied_resource_key`, `denied_node_id`, `reason` such as `HARD_LIMIT_EXCEEDED` or `CLUSTER_OVERLOAD_SHED`, and exact `retry_after_ms`.)*

### 2. Concurrency Lease Heartbeat & Release (Idempotent)
```protobuf
rpc HeartbeatLease(LeaseRenewRequest) returns (LeaseRenewResponse);
rpc ReleaseLease(LeaseReleaseRequest) returns (LeaseReleaseResponse);
```
- `HeartbeatLease` extends `expiry_ms` by `lease_ttl_ms` for long-running queries/workflows.
- `ReleaseLease` is strictly idempotent (keyed by `lease_id`): releasing an already-released or expired lease is a safe no-op returning `OK`.

### 3. Edge-to-Authority Credit Batch Lease Sync (Background Async RPC)
```protobuf
rpc AcquireTokenBatch(BatchLeaseRequest) returns (BatchLeaseResponse);
```
- Edge gateway reports `{edge_id, org_id, node_id, resource_key, consumed_since_last, ewma_burn_rate_per_sec, unused_return}`.
- Authority returns `{granted_credits, lease_ttl_ms, mode: "BATCH" | "EXACT_SYNC", remaining_pct}`.

### 4. Two-Phase Hard Count Quota Reservation (Control Plane Write Path)
```http
POST /v1/orgs/{org_id}/hard-quotas/reserve
Idempotency-Key: create_obj_acme_7712
```
- Atomically increments `reserved_count` inside SQL `CHECK (committed + reserved <= hard_limit)` and returns a `reservation_id` (TTL 5 min). Once the downstream service finishes creating the custom object or seat, it calls `POST .../commit` (moving `reserved -> committed`); on failure or timeout, a sweeper aborts the reservation cleanly.

---

## 6. High-Level Design (HLD) — Working Baseline

The system splits cleanly into three planes: the **Control Plane** (durable policies, hierarchy, and ACID hard-count quotas), the **Regional Enforcement Data Plane** (Stateful Authority Shards + In-Process Edge Lease Caches), and the **Telemetry & Overload Control Plane** (streaming rollups + cluster health signals).

```text
  [Tenant Admin / Billing]                [Shared Backend Clusters]
             |                           (DB Shards, Compute, GPUs)
             v                                        |
  +----------+-------------+                          | Health Telemetry
  | Quota Control Plane    |                          | (p99, Queue Depth)
  | (Policy CRUD, Hard     |                          v
  |  Count SQL, Validation)|              +-----------+-------------+
  +----+--------------+----+              | Overload Controller     |
       |              |                   | (AIMD Shedding Factor)  |
       | Policy Push  | Hard Count ACID   +-----------+-------------+
       | (xDS/Stream) | (50K QPS)                     | Broadcast (1s)
       v              v                               v
  +----+--------------+-------------------------------+-------------+
  |             Edge API Gateways / Envoy Sidecars (2,000)          |
  |  [Local Compiled Policy]  [Local Token-Batch Cache (<0.1ms)]    |
  |  [Priority Shedder]       [Async Telemetry Aggregator]          |
  +-------------+--------------------------------+------------------+
                |                                |
                | Async Batch Refill (~200x less | Concurrency Leases &
                | RPCs) & Exact Tail (<2ms RPC)  | Exact Sync Checks
                v                                v
  +-------------+--------------------------------+------------------+
  |        Regional Quota Authority Cluster (32 Shards / Region)    |
  |        Sharded by org_id -> Atomic Hierarchy Tree Execution     |
  |  [GCRA Rate]  [Lease Min-Heap/ZSET]  [Rolling Credit Allocator] |
  +-------------+--------------------------------+------------------+
                |                                |
                | Cross-Region Async Delta Sync  | Denies & 10s Rollups
                v                                v
  +-------------+----------+          +----------+------------------+
  | Peer Region Authorities|          | Kafka -> Flink -> ClickHouse|
  | (Global Quota Rebal.)  |          | (Alerts, Billing, Audit)    |
  +------------------------+          +-----------------------------+
```

### Inline Enforcement Path Walkthrough (Hot Data Plane)
1. **Context Extraction:** An incoming request hits an **Edge API Gateway / Sidecar** carrying verified identity claims (`org_id`, `hierarchy_path`, `tier`, `priority_tier`) and requested resource demands.
2. **Adaptive Overload Check (`< 0.01ms`):** The gateway checks the locally broadcast **Cluster Overload Shedding Factor** (updated every 1s). If the target backend pool is healthy, all priorities pass; if overloaded, `P3` (burst/free) traffic is shed immediately unless within its `guaranteed_floor`.
3. **Local Fast-Path Evaluation (`< 0.1ms`):** For `RATE` and `ROLLING` demands, the gateway atomically decrements its **Local Token-Batch Cache** across the compiled hierarchy path. If sufficient leased credits exist (99%+ of calls), the decision completes in RAM with zero network calls.
4. **Background Prefetch / Regional Authority RPC (`< 2ms`):** When a local batch drops below its watermark (e.g., 25% remaining), a background goroutine invokes `AcquireTokenBatch` against the owning **Regional Quota Authority Shard** (`hash(org_id)`). For `CONCURRENCY` demands or when a quota enters `EXACT_SYNC` tail mode (last 5% of quota), the gateway makes a single synchronous `< 2ms` RPC to the Authority Shard.
5. **Hard Count Mutation Path (`< 15ms`):** Infrequent control-plane creates (new seat, custom object, workspace) call the **Control Plane SQL** two-phase `reserve -> commit` endpoint, guaranteeing zero overshoot.

### Control Plane & Telemetry Path Walkthrough
1. **Policy Propagation:** When an Enterprise Admin upgrades an Org's limit (or Billing upgrades their plan), the Control Plane commits the versioned rule to Distributed SQL, appends an outbox event, and streams the compiled diff via gRPC/xDS to Regional Authorities and Edge Gateways within `< 5s`.
2. **Telemetry & Reconciliation:** Gateways flush 10-second aggregated usage deltas + raw denial events to Kafka. Flink updates real-time tenant dashboards, fires 80%/95%/100% customer webhook alerts, and streams billable overage rollups to the Billing engine.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram establishes the planes, but five subtle engineering walls separate a textbook rate limiter from an enterprise Salesforce/AWS/GCP-grade Governor Limits engine. Let's break down each wall.

---

### Deep Dive 1: Unifying the 4 Distinct Limit Classes Under One Engine

#### The Bottleneck & Failure Scenario
A naive design tries to shove every quota into a single Redis `INCR + EXPIRE` fixed-window counter. That breaks catastrophically across our four limit classes:
- **Short-Window Rate Limits** suffer 2x boundary spikes under fixed windows (sending 100% of quota at `00:59` and another 100% at `01:01`).
- **Concurrency Limits** leak permanently if modeled as `INCR`/`DECR` because crashed workers never execute `DECR`.
- **Hard Storage/Count Quotas** cannot tolerate even 0.1% eventual-consistency overshoot (two concurrent "Create Custom Object" calls at `499/500` both succeed under async caching, breaking database schema limits).
- **Rolling Daily/Monthly AI-Credit Quotas** require durability across restarts, variable request costs (1 LLM call = 14,500 tokens, another = 80 tokens), and post-execution cost adjustments (you only know exact output tokens *after* LLM generation finishes!).

#### Trade-Off Matrix
| Limit Class | Consistency & Latency | Chosen Algorithm / Store | Why This Wins |
| :--- | :--- | :--- | :--- |
| **1. Short-Window Rate (RPS/TPM)** | Bounded overshoot (`<= 2%`), `< 0.1ms` local | **GCRA (Generic Cell Rate Algorithm)** + Local Token-Batch Leasing | Smooths bursts without 2x window-edge spikes; stores only a single `tat_ns` timestamp per key (O(1) memory). |
| **2. In-Flight Concurrency** | Strong in-region, `< 2ms` | **TTL Lease Set** (Min-Heap + Hash in Authority Shard) + Heartbeats | Self-heals crashed callers automatically; eliminates permanent slot leaks. |
| **3. Hard Storage / Count** | Strict ACID (`0%` overshoot), `< 15ms` | **2-Phase Reserve/Commit in Sharded SQL** (`CHECK` constraint) | Infrequent writes (50K QPS) tolerate 15ms SQL transactions; guarantees contractual & storage invariants. |
| **4. Rolling Daily/Monthly** | Bounded overshoot (`<= 1%`), durable, `< 0.1ms` local | **Time-Bucketed Sub-Windows + Batch Leasing + Kafka Checkpoint** | Survives Authority node crashes via WAL/Kafka replay; supports variable-cost pre-reservation + post-settlement refund. |

#### Concrete Mechanics: Two-Step Cost Settlement for Variable AI/LLM Credits
For LLM API calls (OpenAI/Anthropic/Bedrock style), the gateway cannot know exact output tokens before inference runs. Our unified engine handles this natively:
1. **Pre-Flight Reserve:** Before forwarding the prompt, `CheckAndAcquire` deducts `estimated_cost = prompt_tokens + max_output_tokens` from the local `ROLLING` batch and acquires a `CONCURRENCY` lease.
2. **Post-Flight Settle:** When the LLM stream completes, the gateway calculates `refund = estimated_cost - actual_total_tokens` and atomically credits `refund` back into its local batch cache while calling `ReleaseLease`. No extra RPC is needed on the hot path!

```text
[Incoming Request]
        |
        v
+-------+-------------------------------------------------------------+
| Unified CheckAndAcquire Router (Single Atomic Plan Per Request)     |
+---+-------------------+--------------------+-------------------+----+
    |                   |                    |                   |
    v                   v                    v                   v
[1. RATE]          [2. ROLLING]       [3. CONCURRENCY]    [4. HARD_COUNT]
Local GCRA Batch   Local Credit Batch Regional Authority  Control Plane SQL
(<0.1ms RAM CAS)   (<0.1ms RAM CAS)   TTL Lease Acquire   2PC Reserve/Commit
Async Refill       + Post-Call Refund (<2ms gRPC)         (<15ms ACID)
```

---

### Deep Dive 2: Local Token-Batch Leasing — `< 0.1ms` Latency with Bounded Global Overshoot

#### The Bottleneck & Failure Scenario
Suppose Org X has a quota of `10,000 RPS` (or `1,000,000` daily AI credits) distributed across `400` edge gateways in a region.
- **If every gateway calls the Regional Authority per request:** latency jumps to `~2ms`, and 20M global checks/sec melts the Authority cluster.
- **If the Authority hands out static batches of 1,000 credits to each gateway:** 400 gateways hoard `400,000` credits—causing false denials on busy gateways while idle gateways sit on unused credits, OR allowing massive overshoot if batches aren't deducted centrally!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous Central Redis Check Per Request** | Exact global counting. | 60M RPCs/sec at peak; adds 2–5ms p99 to every API call; central Redis is a massive SPOF. | Low-QPS internal APIs (<50K QPS). |
| **B. Async Gossip / Eventually Consistent Counters** | Zero hot-path RPCs; high availability. | Unbounded overshoot during sudden flash bursts (10x–50x overshoot before gossip converges). | Soft analytics / best-effort telemetry. |
| **C. Adaptive Local Token-Batch Leasing w/ Tail Sync** | 99%+ checks `< 0.1ms` in RAM; zero hoarding via dynamic batch sizing; mathematically bounded overshoot (`<= 1–2%`). | Moderate client complexity (EWMA burn rate, async prefetch, unused credit return). | **Chosen Approach** (Google Cloud Quota / Envoy Global RL / Salesforce scale). |

#### Concrete Mechanics
1. **Authority-Deducted Credit Leases:** When Edge Gateway `E` needs credits for `(org_id, resource_key)`, it sends its locally tracked `ewma_burn_rate` to the Regional Authority Shard. The Authority **deducts** `batch_size` from the global remaining pool *upfront* and grants `E` a time-bounded lease (`lease_ttl = 2s` for rate limits, `10s` for rolling quotas).
2. **Dynamic Batch Sizing Formula:**
   - Target each batch to last `T_target = 100ms` (for RPS) or `1s` (for rolling credits) at the gateway's current burn rate: `desired = ceil(ewma_burn_rate * T_target)`.
   - **Proportional Fairness & Adaptive Shrinkage:** Cap every grant at `min(desired, remaining_pool / (2 * active_edge_count))`.
   - As `remaining_pool` drops below **5%** of the limit, the Authority transitions the key into **`EXACT_SYNC` Tail Mode** (`batch_size = 1`, or tells edges to bypass local cache and check synchronously).
3. **Preventing Hoarding & Bounding Overshoot:**
   - Because credits are deducted centrally *before* granting, **global consumption can NEVER exceed the limit** inside a single region! The only trade-off is temporary *under-utilization* if an edge dies holding unused credits—strictly bounded by `lease_ttl` (2–10s), after which unconsumed leased credits automatically expire back into the Authority pool (or are returned early via `unused_return` on the next heartbeat).
   - Across **multiple regions** (5 regions), each Regional Authority holds a regional sub-allocation rebalanced every 500ms by a Global Coordinator based on regional burn rates, bounding cross-region overshoot to `< 1–2%` even during sudden failover spikes.

```text
Edge Gateway (Local RAM)                   Regional Authority Shard
------------------------                   ------------------------
[Remaining: 100% -> High Headroom]
  Check #1..#199 -> Atomic CAS (<0.1ms)
  Hits 25% watermark (50 left) ----------> AcquireTokenBatch(rate=2000/s)
  Check #200..#249 (no blocking!)          Deducts 200 from pool (80% left)
                               <---------- Grant(credits=200, mode=BATCH)

[Remaining: < 5% -> Tail Headroom]
  Hits watermark ------------------------> AcquireTokenBatch(rate=2000/s)
                                           Pool low! Shrinks batch to 0
                               <---------- Grant(credits=0, mode=EXACT_SYNC)
  Check #9951 ---------------------------> Synchronous Check (<2ms)
                               <---------- ALLOWED / DENIED (Exact!)
```

---

### Deep Dive 3: Hierarchical Quota Trees & Dynamic Burst/Overage Borrowing

#### The Bottleneck & Failure Scenario
Enterprise customers like Fortune 500 banks do not have flat quotas. An **Org** buys `100,000 RPS` and `50M monthly AI credits`, then delegates limits across **Workspaces** (Prod, Staging), **Teams** (Sales, Support, R&D), and individual **Users**. Two gnarly problems emerge:
1. **Atomicity Across Tree Levels:** Checking `User` -> `Team` -> `Workspace` -> `Org` across separate shards risks partial deduction leaks (User passes and deducts, Org fails, now you must roll back User).
2. **Rigid Sub-Quotas Waste Capacity:** If Sales is allocated `30,000 RPS` and Support `30,000 RPS` (leaving `40,000` in the Org shared pool), rejecting Sales at `30,001 RPS` during an end-of-quarter close while Support is idle at `2,000 RPS` infuriates enterprise admins. Conversely, letting Staging borrow unlimited Org capacity must **never** starve Production when Prod wakes up!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Independent Flat Counters Per Level (Separate Shards)** | Simple sharding by `node_id`. | Requires 4 sequential RPCs or distributed rollback on failure; cannot atomically evaluate borrowing. | Non-hierarchical consumer apps. |
| **B. Hard Partitioning Only (No Borrowing)** | Predictable isolation; zero contention between siblings. | Massive wasted capacity (stranding); constant admin ticket churn to rebalance sub-quotas. | Strict regulatory air-gapped divisions. |
| **C. Co-Located Org Tree + Guaranteed Floor / Soft Limit / Shared Burst Pool** | Single-shard atomic check & borrow; high utilization without starving siblings; clean preemption when siblings reclaim floor. | Requires careful Org-level shard sizing (whale org splitting for mega-tenants). | **Chosen Approach** (Enterprise SaaS & Cloud Hierarchy). |

#### Concrete Mechanics
Every node in the tree defines three thresholds: **`guaranteed_floor <= soft_limit <= hard_limit`**, with the parent invariant `SUM(children.guaranteed_floor) <= parent.hard_limit`.

```text
                    [Org: ACME (Hard: 100K RPS)]
                 (Guaranteed Floors Allocated: 70K)
                   (Shared Org Burst Pool: 30K)
                    /                         \
                   /                           \
    [WS: Production]                       [WS: Staging]
    Floor: 50K | Soft: 60K | Hard: 90K     Floor: 20K | Soft: 20K | Hard: 40K
    (Can borrow up to +30K from Org)       (Can borrow up to +20K as P3 Burst)
          /                \
   [Team: Sales]      [Team: Support]
   Floor: 25K         Floor: 25K
   Soft:  30K         Soft:  30K
   Hard:  60K         Hard:  50K
```

1. **Single-Shard Atomic Evaluation:** Because all nodes for `org_acme` live on one Authority Shard, an evaluation runs in one lock-free/single-threaded actor step (zero 2PC):
   - **Pass 1 (Validate Bottom-Up):** Check every node in `hierarchy_path` (`User -> Team -> Workspace -> Org`). If a child is `<= soft_limit`, it consumes from its own allocation. If it is between `soft_limit` and `hard_limit` AND `borrow_from_parent == true`, it checks if the parent's `available_burst_pool > 0` (excluding capacity reserved for sibling `guaranteed_floor`s!).
   - **Pass 2 (Commit Atomically):** Only if every ancestor passes (or approves burst borrowing) does the shard deduct across all nodes in the path. If any node denies, zero deductions occur—no rollback bugs.
2. **Preemptive Clawback via Priority Downgrade:** Any traffic authorized via parent borrowing is automatically tagged **`priority_tier = P3_BURST_OVERAGE`** (and billed/metered as burst if applicable). If `WS: Production` suddenly surges from `10K` to `50K`, its requests consume its `guaranteed_floor` (`P0/P1`), immediately shrinking the Org's `available_burst_pool` to zero and starving `WS: Staging`'s `P3` borrowed requests on the very next batch refresh (`<= 100ms`) without dropping a single Production request.

---

### Deep Dive 4: Concurrent In-Flight Execution Leases, Heartbeats & Zombie Recovery

#### The Bottleneck & Failure Scenario
In Salesforce (max 10 long-running Apex/SOQL requests per org), AWS Lambda (account concurrency limit), or AI Agent platforms (max 50 parallel tool-use runs), the bottleneck isn't requests per second—it's **simultaneous open resources** holding DB connections, worker threads, or GPU KV-cache memory.
If you implement concurrency with `INCR` on start and `DECR` on finish, any OOM kill, spot-instance preemption, or network partition drops the `DECR`. After 10 pod crashes, the tenant's counter is permanently stuck at `10/10`, locking them out of the platform until an SRE manually flushes Redis!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Simple `INCR` / `DECR` Counter** | Trivial implementation; O(1) memory. | Permanent slot leaks on worker crashes; impossible to audit which jobs hold slots. | Never for production concurrency limits. |
| **B. Long Static TTL Per Request (e.g., 10 min)** | No heartbeats needed. | Crashed jobs tie up tenant capacity for 10 full minutes (unacceptable DoS risk). | Ultra-short fixed-timeout RPCs (<5s). |
| **C. Short-TTL Leases (15s) + Async Heartbeat + Lazy/Active Expiry + Fencing** | Self-heals crashed jobs in `<= 15s`; supports multi-hour jobs safely; prevents late-zombie double-writes via fencing tokens. | Requires background heartbeat client SDK & min-heap/ZSET per active tenant key. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Data Structure on the Authority Shard:** Each active concurrency key maintains a Hash Map (`lease_id -> expiry_ms`) and a Min-Heap (or Redis `ZSET` scored by `expiry_ms`).
2. **Lazy Reclaim on Acquire (Zero-Lag Recovery):** Every time `CheckAndAcquire` arrives for `(org_id, resource_key)`, the shard first pops all entries from `expiry_heap` where `expiry_ms <= now_ms` (capped at e.g. 64 evictions per call to bound tail latency) *before* checking `len(leases) < hard_limit`. A background sweeper cleans idle keys so memory never leaks.
3. **Batched Background Heartbeating:** For jobs lasting longer than `5s` (e.g., a 3-minute analytical query or LLM agent loop), the client SDK runs a single background heartbeat thread that batches all active `lease_id`s on that worker pod into one `HeartbeatLease` RPC every `TTL / 3` (`5s`), extending each lease by `15s`.
4. **Fencing Tokens for Zombie Split-Brain:** If a worker undergoes a 20-second GC pause, its lease expires at `t=15s` and a new job acquires the slot with `fencing_token = 489202`. When the paused worker wakes up and tries to commit to the downstream DB or send a heartbeat, the stale `fencing_token = 489201` (or rejected heartbeat) instructs the worker to abort cleanly rather than corrupting state or exceeding real concurrency.

```text
Worker / Service                        Regional Authority Shard
----------------                        ------------------------
  1. Acquire(ttl=15s) ----------------> Pop expired leases from Min-Heap
                                        active (9) < limit (10) -> Insert
                      <---------------- lease_id=L1, fencing=489201
  2. Work runs...
     [t=5s]  Heartbeat(L1) -----------> Update L1.expiry = now + 15s
     [t=10s] Heartbeat(L1) -----------> Update L1.expiry = now + 15s

  Case A: Normal Finish
     [t=12s] Release(L1) -------------> Delete L1 immediately (slot free!)

  Case B: Worker OOM Crashes at t=11s
     [No further heartbeats]
     [t=25s] Next Acquire() arrives --> Lazy Pop evicts expired L1!
                                        Slot auto-recovered in <=15s!
```

---

### Deep Dive 5: Adaptive Load Shedding & Priority Tiers During Cluster Overload

#### The Bottleneck & Failure Scenario
Static quotas govern **contractual fairness**, not **physical survival**. A multi-tenant database cluster capable of `100K QPS` routinely sells `10K QPS` limits to 100 tenants (`1M QPS` total allocated — 10x oversubscription). If 20 tenants legitimately surge to `8K QPS` simultaneously (`160K QPS` total), *every single tenant is legally under its quota*, yet the database falls over into retry-induced death spirals!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Zero Oversubscription (Static Capacity Reservation)** | Cluster never overloads from legitimate traffic. | 5x–10x hardware cost; economically unviable for SaaS. | Dedicated single-tenant bare-metal tiers. |
| **B. Uniform Random Load Shedding at Edge** | Simple to implement; protects DB from melting. | Punishes well-behaved Enterprise `P0` tenants equally alongside noisy Free-tier batch jobs. | Stateless unauthenticated public endpoints. |
| **C. AIMD Overload Controller + Priority Waterfall + Floor Protection** | Preserves shared cluster health; sheds burst/free/batch traffic first; protects paying tenants' `guaranteed_floor`. | Requires closed-loop backend latency telemetry and strict request priority tagging. | **Chosen Approach** (Google Load Shedding / AWS Adaptive Governance). |

#### Concrete Mechanics
1. **Closed-Loop Backend Health Signal (AIMD):** A lightweight **Overload Controller** monitors each shared backend pool's p99 queueing latency and CPU saturation every `500ms`. Using **Little's Law / Vegas-style AIMD** (Additive Increase, Multiplicative Decrease), it computes a global **Admission Throttle Level `L`** in `[0.0, 1.0]` (0 = healthy, 1 = severe brownout) and broadcasts `L` to all edge gateways every `1s`.
2. **Priority Waterfall & Guaranteed Floor Protection:** Edge gateways map every incoming request to a priority bucket based on `(tier, operation_type, borrowing_status)` and shed progressively as `L` rises:

```text
Cluster Health Signal (Overload Level L: 0.0 -> 1.0)
==========================================================================
L = 0.00 (Healthy)   : Admit ALL [P0, P1, P2, P3]
L = 0.25 (Warm)      : Shed P3 (Free-Tier + Parent-Borrowed Burst Overage)
L = 0.50 (Stressed)  : Shed P2 (Async Batch, Webhooks, Analytics Exports)
L = 0.75 (Critical)  : Shed P1 above each tenant's guaranteed_floor
                       (Probabilistic drop proportional to tenant excess)
L = 0.95 (Emergency) : Admit ONLY P0 (Auth, Billing, Enterprise Interactive
                       strictly within guaranteed_floor)
==========================================================================
```

3. **Zero Retry Storms:** Every shed response returns `HTTP 429` with `Retry-After` computed with **randomized exponential jitter** (plus `X-Shed-Reason: CLUSTER_OVERLOAD` vs. `TENANT_QUOTA`) so well-behaved SDKs back off smoothly rather than hammering the gateway in synchronized waves.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Regional Quota Authority Shard Crash** | Batch refills & concurrency acquires for 1/32 of orgs fail. | **Active-Standby Replication (Raft/async-sync)** per shard (`failover < 3s`). During the 3s gap, Edge Gateways continue serving from their local cached credit batches (zero visible impact for 99% of rate/rolling traffic). Concurrency limits apply configured `FAIL_OPEN` or `FAIL_CLOSED` policy. |
| **Complete Authority Cluster Outage / Partition** | Gateways cannot refill batches or acquire leases. | **Graceful Local Fallback Mode:** Gateways switch to a **local static fallback quota** (`limit / active_edge_count` with conservative cap) for `FAIL_OPEN` APIs so customers keep working, while strictly enforcing `FAIL_CLOSED` on high-risk resources (e.g., expensive GPU training jobs or DB schema alters). |
| **Mega-Tenant ("Whale") Hot-Key Skew** | One massive Enterprise Org firing 500K QPS saturates its single Authority Shard. | **Adaptive Whale Splitting:** When a single `org_id` exceeds a shard's RPC threshold (e.g., 20K refill RPCs/sec), the Authority automatically increases its `batch_target_ms` (from 100ms to 500ms) to cut RPCs 5x, and—if still hot—splits independent `resource_key`s across dedicated **Salted Sub-Shards** (`org_id#resource_key`). |
| **Cross-Region Split-Brain / WAN Partition** | Multi-region active-active tenant double-spends global monthly AI credits across US and EU. | Each region holds a **bounded regional sub-quota** (e.g., dynamically proportional to recent traffic). During a WAN partition, each region can exhaust at most its pre-allocated regional slice (bounding max global overshoot) and reconciles exact deltas asynchronously upon heal. |
| **Bad Policy Rollout (Accidental Limit = 0)** | Global outage locking out paying Enterprise customers. | **Staged Policy Rollouts + Mandatory Shadow Mode + Safety Guardrails:** Control Plane rejects limit drops `> 50%` without dual-approval; new default tier policies run in `SHADOW` mode for 24h comparing simulated vs. actual denials before switching to `ENFORCE`; one-click version rollback via policy version pin. |

### Resiliency Patterns & Safety
- **Fail-Open vs. Fail-Closed Matrix (Never One-Size-Fits-All):**
  - *Fail-Open (with local fallback cap):* Standard API RPS limits, read-heavy UI requests, rolling daily analytics — revenue and customer UX beat 3 seconds of exact counting.
  - *Fail-Closed:* Expensive LLM batch jobs, unindexed heavy SOQL/SQL queries, hard seat/object creations — protecting shared storage and billing integrity beats temporary convenience.
- **Bulkheads:** Isolate Authority thread pools and gRPC channels by `limit_class` so a spike in slow `HARD_COUNT` SQL calls or `CONCURRENCY` heartbeats can never starve `RATE` batch refills.

### Observability, Explainability & Security
- **Golden SLIs / Alerts:**
  - *Latency:* Local fast-path p99 (`< 0.5ms`), Authority RPC p99 (`< 2ms`), Hard-count SQL p99 (`< 15ms`).
  - *Accuracy & Health:* Local batch hit ratio (`> 98%` target — drop indicates thrashing or whale skew), Zombie lease eviction rate (spike signals crashing downstream workers!), Overload Shedding Level `L`, and cross-region reconciliation drift (`< 1%`).
- **Customer & SRE Explainability:** Every `429 Too Many Requests` / `402 Quota Exceeded` response returns structured diagnostic headers (`X-Quota-Limit-Class`, `X-Quota-Scope-Node`, `X-Quota-Limit`, `X-Quota-Remaining`, `X-Quota-Reset-At`, `X-Quota-Trace-Id`) so customers know *which* team/workspace hit *which* limit and when to retry—cutting support tickets dramatically.
- **Security & Multi-Tenant Integrity:** Never trust client-supplied `org_id` or `priority_tier` headers; derive them strictly from cryptographically verified mTLS / JWT tokens minted by the Auth Gateway. All quota overrides, temporary limit bumps, and kill-switch activations write immutable audit logs with actor, ticket ID, and expiration timestamp.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle "Cost-Weighted" APIs (e.g., GraphQL queries or LLM calls where 1 request can cost 1 unit or 50,000 units)?**
> Treat all `RATE` and `ROLLING` buckets as **cost units (tokens/credits)** rather than raw request counts. For GraphQL, run a lightweight static AST complexity analyzer at the gateway to compute `estimated_cost` pre-execution. For LLMs where output length is unknown upfront, use **Two-Step Reserve & Refund**: pre-deduct `prompt_tokens + max_tokens` before calling the model, then atomically refund `max_tokens - actual_output_tokens` directly into the edge gateway's local batch cache when the stream finishes.

**Q2: What happens if a customer suddenly upgrades their plan (e.g., 10x limit increase) while currently rate-limited (`429`)? How fast does the block lift?**
> The Control Plane publishes the updated `policy_version` over the persistent xDS/gRPC push stream to both the Regional Authority Shard and Edge Gateways (`< 1–3s` global fan-out). Upon seeing a higher `policy_version`, the Authority immediately recomputes headroom (adding the delta to the active pool) and Edge Gateways invalidate any locally cached `DENIED` / `EXACT_SYNC` states, lifting the block within seconds without waiting for the current window or billing cycle to expire.

**Q3: Why not just use Envoy's built-in Redis Global Rate Limiter for everything instead of building Local Token-Batch Leasing + a Custom Sharded Authority?**
> Envoy's standard Global Rate Limit service makes a synchronous gRPC call to Redis on **every single request**. At 20M peak QPS across 3 hierarchy levels, that creates 60M Redis ops/sec, adds 2–5ms of tail latency to every call, cannot atomically manage hierarchical burst borrowing with guaranteed floors, and lacks native TTL-heartbeat concurrency leases or ACID hard-count reservations. Local Token-Batch Leasing cuts remote RPCs by ~200x while keeping 99% of checks under `0.1ms`.

**Q4: How do you enforce a strict "Rolling 24-Hour" quota (like Salesforce's 24-hour rolling API limit) without storing every individual request timestamp?**
> Use **Sub-Window Ring Buffers (Sliding Window Counter)** rather than raw timestamp logs. Divide the 24-hour window into `96` fifteen-minute buckets (or `24` one-hour buckets, storing just 96 `int64`s = 768 bytes per key!). To compute current 24-hour usage at time `t`, sum the 95 complete buckets plus a linearly weighted fraction of the oldest expiring bucket: `total = SUM(b[1..95]) + b[0] * (remaining_fraction_of_oldest_bucket)`. This yields `< 0.5%` approximation error in O(1) space and O(1) time.

**Q5: How do you prevent a malicious or buggy tenant from exhausting the Quota Service itself by spamming 1M denied requests/sec?**
> Implement **Negative Caching & Local Fast-Drop** at the Edge Gateway. When a tenant exhausts its quota and enters `DENIED` state, the Authority returns a short `deny_until_ms` lease (e.g., `500ms` or until the next token refill boundary). The Edge Gateway immediately rejects subsequent requests in `< 0.05ms` in RAM without forwarding any RPCs to the Authority Shard—and escalates sustained abusive floods to L4/WAF edge tarpitting.

**Q6: How do you test and safely roll out a tighter governor limit across 10M existing tenants without breaking production enterprise integrations?**
> Every rule carries an `enforcement_mode` (`SHADOW` vs. `ENFORCE`) and optional percentage ramp (`canary_pct`). New or tightened limits always deploy in **`SHADOW` mode** first: the full enforcement engine evaluates the rule and emits `would_have_denied` telemetry to ClickHouse without rejecting traffic. Account teams use those exact logs to notify impacted enterprise customers and adjust limits before flipping `SHADOW -> ENFORCE` progressively by cohort.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **4 Unified Limit Classes** | **Rate** (GCRA + Local Batch), **Concurrency** (TTL Leases + Heartbeats), **Hard Count** (2-Phase SQL ACID), **Rolling Quota** (Sub-Window Ring Buffer + Reserve/Refund). |
| **Latency & Scale Trick** | **Local Token-Batch Leasing** at Edge Gateways cuts 60M naive RPCs/sec by **~200x**; 99% of checks resolve in `< 0.1ms` RAM CAS; switches to **`EXACT_SYNC`** on final 5% tail. |
| **Sharding & Hierarchy** | Shard Regional Authority by **`org_id`** so `Org -> Workspace -> Team -> User` evaluates & borrows atomically on one shard (zero 2PC); split whale orgs by `org_id#resource_key`. |
| **Borrowing & Isolation** | Each node defines `guaranteed_floor <= soft_limit <= hard_limit`; parent-borrowed traffic is tagged `P3_BURST` and preempted in `< 100ms` when siblings claim their floor. |
| **Concurrency Safety** | Short-TTL leases (`15s`) in Authority Min-Heap/ZSET + async batched worker heartbeats + lazy expiry reclaim + **fencing tokens** to block zombies. |
| **Cluster Overload** | Closed-loop **AIMD Overload Controller** broadcasts throttle level `L` every 1s; sheds `P3 Burst -> P2 Batch -> P1 Excess` while preserving `P0` Enterprise floors. |
| **Failure Posture** | Configurable per resource: **`FAIL_OPEN`** (with conservative local fallback cap) for soft rate limits; **`FAIL_CLOSED`** for heavy concurrency & hard count quotas. |
| **Safe Operations** | Negative caching (`deny_until_ms`) stops spam from melting Authority; mandatory **`SHADOW` mode** before `ENFORCE`; explainable `X-Quota-*` headers + immutable audit logs. |
