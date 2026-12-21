# Design a Global Metadata-Driven Application & Dynamic Configuration Service

> **Target Context:** Multi-Tenant Platform (Salesforce, Intuit, Microsoft, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Global Metadata-Driven Application & Dynamic Configuration Service is the central nervous system of modern multi-tenant platforms like Salesforce Lightning, Intuit QuickBooks, Microsoft 365/Power Platform, and Google's internal config infrastructure (GSLB/Mendel). It serves two tightly coupled missions without requiring code deployments: (1) **Dynamic Configuration & Feature Delivery**—pushing runtime flags, rate limits, routing weights, and emergency kill switches to over a million compute nodes worldwide in under a second; and (2) **Metadata-Driven Application Customization**—allowing hundreds of thousands of enterprise tenants to define custom database schemas, UI page layouts, validation formulas, and workflow rules that the shared multi-tenant runtime interprets live.

Three core architectural tensions make this system extraordinarily unforgiving at global scale:

1. **Sub-Second Global Propagation vs. Instant Global Self-Destruction (Blast Radius):** Every engineer wants an emergency kill switch to reach 1,000,000+ nodes in `< 1s`. Yet that exact same high-speed push pipe can propagate a single malformed regex, empty routing table, or memory-blowing rule to every node on Earth simultaneously—causing Meta- and Cloudflare-class global outages where even the rollback control plane is severed by the bad config it just pushed.
2. **50 Billion Reads/Sec vs. Zero Control-Plane Dependency:** Application request paths evaluate dozens of flags, routing overrides, and tenant validation rules per HTTP call. Making a synchronous RPC to a central config database on the hot path would destroy latency and turn a control-plane blip into a total company-wide outage. Reads must execute locally in microseconds, surviving hours or days of complete control-plane unavailability.
3. **Rich Multi-Tenant Inheritance vs. Predictable O(1) Evaluation:** Enterprise platforms layer defaults across five scopes (`Global -> Region -> Cell -> Tenant -> User`) combined with percentage rollouts and compiled tenant UI/schema definitions. Resolving deep inheritance trees dynamically per request is too slow and fragile, while pre-materializing every `(node, tenant, user)` combination causes a combinatorial storage explosion.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Hierarchical Dynamic Config & Targeting:** Manage strongly typed key-value and structured configs with cascading inheritance (`Global -> Region -> Cell -> Tenant -> User`), explicit override locking, and deterministic percentage/canary targeting.
2. **Metadata-Driven App Definitions:** Allow tenant admins and platform teams to author declarative metadata—custom object schemas, field validation rules, UI layouts, and workflow triggers—compiled and served without application redeploys.
3. **Sub-Second Global Distribution:** Propagate approved config deltas and kill switches globally to 1M+ compute nodes and edge PoPs, while streaming or lazily fetching tenant-specific compiled metadata bundles on demand.
4. **Safe Progressive Rollouts & Instant Rollback:** Enforce schema/semantic validation, shadow testing, staged cell/ring rollouts, automated metric-gated halts, and sub-second pointer-flip rollback to any prior immutable version.
5. **Versioned Auditability & Governance:** Maintain an immutable Git-like version history with cryptographic bundle signing, diff inspection, RBAC approval workflows, and compliance audit logs per tenant and namespace.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Data Plane Availability** | **99.999%** for local config/metadata evaluation—must degrade gracefully with **zero downtime** if the Control Plane is completely unreachable. |
| **Control Plane Availability** | **99.95%** for authoring, validation, and rollout orchestration APIs. |
| **Read Evaluation Latency** | `< 100 µs` p99 for in-process config lookup; `< 5 ms` p99 for cold tenant metadata fetch from cell-local L2 cache. |
| **Global Propagation Latency** | `< 1s` p99 for emergency kill switches and global config deltas to reach 1M+ live nodes (`< 500 ms` p50). |
| **Consistency Model** | **Strong consistency (linearizable)** in the Control Plane authoring store; **bounded eventual consistency (`< 1s`)** with **monotonic version guarantees** (never regress to older versions on a node) in the Data Plane. |
| **Multi-Tenant Isolation** | Strict logical isolation of tenant metadata, per-tenant compilation/cache quotas, and cryptographic separation so Tenant A's malformed rule cannot crash Tenant B. |
| **Security & Integrity** | End-to-end **Ed25519 cryptographic signing** of every published snapshot/delta; envelope encryption for secret configs; full SOC 2 / FedRAMP audit trail. |

### Out of Scope
- General-purpose secrets management / HSM key rotation vaults (we store secret *references/pointers*, while KMS/Vault handles raw cryptographic material).
- Full statistical A/B experimentation analytics pipelines (we handle deterministic bucketing and exposure logging; downstream warehouses compute p-values).
- Physical DDL execution for bespoke dedicated tenant databases (metadata drives logical schemas/virtual columns over a shared multi-tenant storage engine).

---

## 3. Back-of-the-Envelope Estimations

Assume a hyperscale multi-tenant SaaS & cloud platform (Salesforce / Microsoft / Google scale): **1,000,000 compute nodes** (pods, VMs, edge PoPs) across **25 global regions** and **200 deployment cells**, serving **500,000 enterprise tenants**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **In-App Config / Metadata Reads** | 1M nodes × 50,000 local evals/sec/node | **50 Billion evals/sec** |
| **Control Plane Write QPS** | Platform deploys + tenant admin edits + auto-toggles | **~500 QPS avg, ~5,000 QPS peak** |
| **Naive Direct Fan-Out Burst** | 1M nodes × 50 KB snapshot in 1 second | **50 GB burst (400 Gbps!)** |
| **Optimized Delta Fan-Out** | 1M nodes × 2 KB compressed delta via 1,000 relays | **2 MB/s per relay (~16 Mbps)** |
| **Global Config Working Set** | 50K namespaces × 1 KB compiled JSON/Protobuf | **~50 MB per node** (fits in RAM) |
| **Tenant Metadata Artifacts** | 500K tenants × 40 artifacts × 10 KB compiled | **~200 GB active** (all tenants) |
| **Hot Tenant Working Set / Cell** | 2,500 active tenants/cell × 400 KB compiled | **~1 GB per cell** (fits in L2) |
| **5-Year Versioned Storage** | 200 GB active × 50 versions + 5 TB/yr audit logs | **~35 TB total** (immutable blobs) |

### Architectural Implications
- **50B Evals/Sec Mandates Zero-Hop Local Memory Reads:** Even a 10,000-node Redis cluster would melt under 50B RPS. Every compute node must run an **in-process L1 cache** backed by a **host-local Sidecar Daemon** (shared memory / mmap + local NVMe Last-Known-Good disk snapshot) so reads never cross the network.
- **400 Gbps Naive Fan-Out Forces a 3-Tier Push Tree + Deltas:** Connecting 1M nodes directly to the Control Plane consumes ~100 GB of kernel TCP state and saturates egress links on every global push. Inserting **25 Regional Distributors** and **1,000 Cell/AZ Relays** (fan-out factor ~40 -> 40 -> 1,000) drops per-relay egress to a trivial **16 Mbps** for 2 KB deltas, while cold starts download immutable snapshots directly from **CDN / Object Storage**.
- **Split Global Config (Push) from Tenant Metadata (Cell-Scoped Pull + Invalidation):** Global/service configs are only **50 MB**, so pushing them to all 1M nodes is cheap. Pushing all **200 GB** of 500K tenants' custom UI/schema metadata to every node is wasteful and leaks blast radius. Instead, tenant metadata is compiled into content-addressed bundles, served on demand via **Cell-local L2 Redis + in-process LRU L1**, and invalidated via lightweight 100-byte version notifications over the push tree.

---

## 4. Core Entities & Data Model

The data model separates **authoring intent** (layered overlays, schemas, and rollout rules edited by humans or CI/CD) from **immutable compiled artifacts** (signed, content-addressed snapshots and bytecode bundles consumed by the Data Plane).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Authoring Store, Layers, Rollout State, Audit Log** | **Multi-Region Consensus SQL (Google Spanner / CockroachDB)** or **Primary PostgreSQL + Raft** | Linearizable writes for version numbers (`monotonic_rev`), ACID transactions across change-sets + rollout plans + outbox, strict RBAC/uniqueness invariants. |
| **Immutable Snapshots & Compiled Metadata Bundles** | **Object Storage (S3 / GCS) + Global CDN** | Cheap, infinitely scalable, 11-nines durability for immutable content-addressed blobs (`sha256`), offloading cold-start bootstrap storms from the Control Plane. |
| **Cell-Local Tenant Metadata L2 Cache** | **Cell-Scoped Redis Cluster** | Serves 1 GB–20 GB hot tenant compiled bundles at `< 3 ms` p99 per cell without cross-region WAN hops. |
| **Node-Local LKG & L1 State** | **Local NVMe (SQLite/Flat File) + Shared Memory (`mmap`)** | Survives sidecar restarts, app restarts, and multi-day Control Plane outages with zero network calls. |

### Concrete Schema Outline (Control Plane Authoring DB)

```sql
-- 1. Config & Metadata Schemas (Strict contract validation before publish)
CREATE TABLE config_schemas (
  namespace_id   VARCHAR(128) NOT NULL,  -- e.g., "payments.routing" or "ui.layout"
  schema_version INT          NOT NULL,
  schema_type    VARCHAR(24)  NOT NULL,  -- JSON_SCHEMA | PROTOBUF | METADATA_DSL
  schema_body    JSONB        NOT NULL,  -- Constraints, min/max bounds, max_size_bytes
  compat_mode    VARCHAR(24)  NOT NULL,  -- BACKWARD | FORWARD | FULL
  created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (namespace_id, schema_version)
);

-- 2. Hierarchical Overlays (Authoring layer; never directly queried by apps)
CREATE TABLE config_layers (
  namespace_id   VARCHAR(128) NOT NULL,
  scope_level    SMALLINT     NOT NULL,  -- 1=GLOBAL,2=REGION,3=CELL,4=TENANT,5=USER
  scope_id       VARCHAR(128) NOT NULL,  -- "*", "us-east-1", "cell-04", "tnt_99"
  config_key     VARCHAR(256) NOT NULL,
  revision       BIGINT       NOT NULL,  -- Monotonic per namespace
  merge_strategy VARCHAR(16)  NOT NULL,  -- REPLACE | DEEP_MERGE | APPEND
  is_sealed      BOOLEAN      NOT NULL DEFAULT FALSE, -- Blocks lower-scope overrides
  value_json     JSONB        NOT NULL,
  targeting_dsl  JSONB,                  -- Optional % rollout / predicate rules
  updated_by     VARCHAR(128) NOT NULL,
  PRIMARY KEY (namespace_id, scope_level, scope_id, config_key, revision)
);

-- 3. Immutable Compiled Bundles (Content-addressed artifacts pushed to Data Plane)
CREATE TABLE compiled_bundles (
  bundle_hash    CHAR(64)     PRIMARY KEY, -- SHA-256 of canonical binary payload
  namespace_id   VARCHAR(128) NOT NULL,
  tenant_id      VARCHAR(128),             -- NULL for global/service config bundles
  monotonic_rev  BIGINT       NOT NULL,    -- Strictly increasing fence token
  artifact_kind  VARCHAR(24)  NOT NULL,    -- CONFIG_SNAPSHOT | METADATA_BYTECODE
  blob_uri       TEXT         NOT NULL,    -- s3://cfg-bundles/{hash}.zst
  payload_bytes  INT          NOT NULL,
  ed25519_sig    BYTEA        NOT NULL,    -- Signed by Control Plane KMS key
  created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  UNIQUE (namespace_id, tenant_id, monotonic_rev)
);

-- 4. Progressive Rollout State Machine (Ring-by-Ring deployment & auto-rollback)
CREATE TABLE rollout_deployments (
  deployment_id   UUID        PRIMARY KEY,
  namespace_id    VARCHAR(128) NOT NULL,
  target_hash     CHAR(64)    NOT NULL REFERENCES compiled_bundles(bundle_hash),
  prev_safe_hash  CHAR(64)    NOT NULL,    -- Instant pointer-flip rollback target
  current_ring    SMALLINT    NOT NULL,    -- 0=CANARY, 1=CELL, 2=REGION, 3=GLOBAL
  status          VARCHAR(24) NOT NULL,    -- VALIDATING|ROLLING|PAUSED|COMPLETE|ROLLED_BACK
  slo_guardrails  JSONB       NOT NULL,    -- e.g., {"max_5xx_delta": 0.002}
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

> **Why `bundle_hash` + `monotonic_rev` are both stored:** Content-addressing (`bundle_hash`) guarantees deduplication, CDN immutability, and instant rollback by flipping a pointer back to `prev_safe_hash`. Pairing it with a strictly increasing `monotonic_rev` on the *deployment pointer* guarantees that a rollback creates `rev = N + 1` pointing to `prev_safe_hash`—so every node cleanly accepts the rollback without violating monotonic version checks!

---

## 5. API & System Interface Contract

All Control Plane writes enforce RBAC, optimistic concurrency (`If-Match`), and retry-safe `Idempotency-Key` headers.

### 1. Propose & Validate Config / Metadata Change (Control Plane REST)
```http
POST /v1/namespaces/{namespace_id}/changes
Authorization: Bearer <OIDC_JWT>
Idempotency-Key: chg_ui_tnt99_rev412
```
**Request:**
```json
{
  "scope_level": "TENANT",
  "scope_id": "tnt_acme_99",
  "merge_strategy": "DEEP_MERGE",
  "is_sealed": false,
  "entries": {
    "invoice.validation_rule": "total_amount <= credit_limit && status != 'LOCKED'",
    "checkout.new_ui_enabled": { "rollout_pct": 25, "salt": "exp_44" }
  },
  "rollout_policy": {
    "rings": ["CANARY_1PCT", "CELL_US_E1", "GLOBAL_WAVES"],
    "bake_minutes_per_ring": 15,
    "auto_rollback_metrics": ["http_5xx_rate", "rule_eval_error_rate"]
  }
}
```
**Response (`202 Accepted`):**
```json
{
  "deployment_id": "dep_9f8a12",
  "bundle_hash": "e3b0c44298fc1c149afbf4c8996fb924...",
  "monotonic_rev": 412,
  "validation_report": { "schema": "PASS", "bounds_check": "PASS", "diff_pct": 1.4 },
  "status": "ROLLING",
  "current_ring": "CANARY_1PCT"
}
```

### 2. Instant Emergency Rollback (Control Plane & Out-of-Band CLI)
```http
POST /v1/deployments/{deployment_id}:rollback
Idempotency-Key: rb_dep_9f8a12
```
*Creates a new deployment pointer (`monotonic_rev = 413`) referencing `prev_safe_hash`, bypasses ring bake timers, and broadcasts over the high-priority emergency lane in `< 500 ms`.*

### 3. Streaming Delta Subscription (Distribution Plane — Bidirectional gRPC)
```protobuf
service ConfigDistributionService {
  // Cell Relays -> Sidecars (and Regional Distributors -> Cell Relays)
  rpc WatchStream(stream WatchRequest) returns (stream ConfigPushFrame);
}

message WatchRequest {
  string node_id = 1;
  string cell_id = 2;
  map<string, int64> subscribed_revs = 3; // namespace -> current monotonic_rev
}

message ConfigPushFrame {
  string namespace_id = 1;
  int64 monotonic_rev = 2;
  string bundle_hash = 3;
  oneof payload {
    bytes zstd_delta_patch = 4;    // Small incremental patch (< 16 KB)
    string cdn_snapshot_uri = 5;   // Large or cold-start full snapshot pointer
  }
  bytes ed25519_signature = 6;     // Verified on node BEFORE atomic swap
}
```

### 4. In-Process SDK Evaluation API (Data Plane — Zero Network Calls)
```text
// 1. Dynamic Config Lookup (< 100 us, lock-free read from mmap / L1)
val := configSDK.GetBool(
    key: "checkout.new_ui_enabled",
    ctx: EvalContext{
        Region: "us-east-1", Cell: "cell-04",
        TenantId: "tnt_99",  UserId: "u_771",
    },
)

// 2. Compiled Tenant Metadata Evaluation (L1 LRU -> Cell L2 Redis on miss)
result := metadataSDK.EvaluateValidation(
    tenantId: "tnt_99", objectType: "Invoice", recordPayload: invoiceMap,
)
```

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture strictly isolates the **Control Plane** (authoring, validation, compilation, rollout orchestration) from the **Distribution Plane** (CDN snapshots + 3-tier gRPC push tree) and the **Data Plane** (node-local Sidecar + LKG disk + lock-free in-process L1 cache + cell-local Tenant Metadata L2).

```text
+===========================================================================+
|                         CONTROL PLANE (Authoring)                         |
|  [Admin UI / GitOps CI] -> [Authoring API & RBAC] -> [4-Gate Validator]   |
|                                                             |             |
|   [Authoring SQL DB] <--(ACID Commit + Rev)-----------------+             |
|           |                                                 v             |
|           +--> [Metadata Compiler & Ed25519 Signer] --> [S3 / GCS + CDN]  |
|           |                                                 | (Cold Pull) |
|           v                                                 |             |
|   [Rollout Orchestrator] <--(SLO Telemetry)-- [Metrics Bus] |             |
+======================+======================================+=============+
                       | (Signed Delta / Pointer Stream)      |
+======================v======================================+=============+
|                     DISTRIBUTION PLANE (3-Tier Fan-Out)     |             |
|   [Regional Distributors (25 Regions)]                      |             |
|           |  (gRPC Multiplexed Stream)                      |             |
|           v                                                 |             |
|   [Cell / AZ Fan-Out Relays (1,000 Nodes; ~1K streams ea)]   |             |
+======================+======================================+=============+
                       | (Delta < 2KB)                        | (Full Snap)
+======================v======================================v=============+
|                      DATA PLANE (1,000,000+ Compute Nodes)                |
|  +---------------------------------------------------------------------+  |
|  | Host Sidecar Daemon                                                 |  |
|  |  1. Verify Ed25519 Sig & Monotonic Rev                              |  |
|  |  2. Atomic Write -> Local NVMe (LKG Disk) + Shared Memory (mmap)    |  |
|  +----------------------------------+----------------------------------+  |
|                                     | (Zero-copy local read)              |
|  +----------------------------------v----------------------------------+  |
|  | Application Process (In-Process SDK)                                |  |
|  |  - L1 Atomic Pointer (Global Config: <100us)                        |  |
|  |  - L1 LRU + Cell-Local L2 Redis (Compiled Tenant Metadata: <5ms)    |  |
|  +---------------------------------------------------------------------+  |
+===========================================================================+
```

### Write Path Walkthrough (Authoring to Global Delivery)
1. **Author & Validate:** A platform engineer or tenant admin submits a config/metadata change via API or GitOps PR. The **4-Gate Validator** enforces strict schema typing, size/cardinality bounds, and semantic linting before persisting the layered change to the **Authoring SQL DB**.
2. **Compile & Sign:** The **Metadata Compiler** resolves static scope overlays (e.g., Global + Region + Cell) or compiles tenant DSL rules into deterministic bytecode, computes a binary `zstd` delta from the prior revision, signs the bundle with an offline-protected **Ed25519 KMS key**, and uploads the immutable full snapshot to **S3/GCS + CDN**.
3. **Progressive Rollout:** Rather than pushing globally at once, the **Rollout Orchestrator** advances a ring pointer (`Ring 0 Canary -> Ring 1 Single Cell -> Ring 2 Single Region -> Ring 3 Global Waves`), streaming signed `ConfigPushFrame` messages only to **Regional Distributors** and **Cell Relays** belonging to active rings.
4. **Atomic Local Swap:** Each **Host Sidecar** verifies the Ed25519 signature and confirms `incoming_rev > current_rev`, applies the delta in staging memory, validates the post-patch checksum (`bundle_hash`), writes atomically (`fsync` + `rename`) to its **Local NVMe LKG file**, and publishes a new immutable snapshot into shared memory (`mmap`). The **Application SDK** swaps an atomic pointer—zero lock contention, zero network calls.

### Read Path Walkthrough (Global Config vs. Tenant Metadata)
1. **Global/Service Dynamic Config (`< 100 µs`):** Application code calls `configSDK.GetBool(key, ctx)`. The SDK reads the current immutable snapshot via an atomic memory pointer, resolves the pre-indexed overlay chain (`Cell -> Tenant -> User`) and deterministic rollout hash purely in CPU registers/L1 cache, and returns.
2. **Tenant Custom Metadata (`< 5 ms`):** When an HTTP request arrives for `tenant_acme_99`, the app looks up `(tenant_acme_99, expected_rev)` in its **in-process L1 LRU cache** (where `expected_rev` was delivered in a tiny 100-byte invalidation frame over the push tree). On an L1 miss, it fetches the signed compiled bytecode bundle from **Cell-Local Redis L2** (or CDN on cold cell miss), verifies the hash, caches it in L1, and executes the compiled UI/validation rule directly.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on a whiteboard, yet every large cloud provider has suffered major outages in exactly these subsystems. Let's dissect the five hardest engineering problems and engineer concrete defenses.

---

### Deep Dive 1: Hierarchical Overlay, Inheritance & Deterministic Targeting Engine

#### The Bottleneck & Failure Scenario
In a multi-tenant platform (Salesforce / Intuit / Microsoft), a single setting like `api.max_batch_size` or `invoice.tax_engine` can be configured simultaneously at five levels: `Global (100) -> Region EU (50) -> Cell EU-02 (75) -> Tenant Acme (250) -> User Beta (500)`. Two gnarly problems emerge:
1. **Combinatorial Explosion vs. Runtime Latency:** Pre-flattening every `(Region × Cell × Tenant × User)` combination produces trillions of rows. Conversely, walking five nested JSON trees and evaluating regex targeting predicates on every request burns 10–15% of fleet CPU.
2. **Override Conflict & Security Bypass:** What if Security sets a global emergency kill switch (`allow_legacy_tls = false`)—can a tenant-level override accidentally re-enable `allow_legacy_tls = true`? And what if a nested map needs to override *one* key (`timeout_ms`) without wiping out sibling keys (`retry_count`, `backoff_ms`)?

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Full Server-Side Pre-Materialization** | O(1) client lookup. | Combinatorial explosion across 500K tenants × millions of users; impossible for dynamic user attributes. | Tiny static server-only configs. |
| **B. Remote Evaluation Service (RPC per Read)** | Centralized logic; thin SDKs. | Destroys latency (`+5–20 ms`), cannot survive 50B RPS, couples app availability to config service. | Rare admin/control-plane checks. |
| **C. Hybrid Partial Pre-Compilation (Cell-Scoped) + In-Process Directed Overlay Evaluator** | Eliminates upper layers (`Global+Region+Cell`) before push; O(depth) lock-free local lookup for `Tenant/User` + percentage rules; supports `SEAL` locks. | Requires consistent SDK evaluation spec across languages (Go/Java/TS/Rust) via shared Rust/WASM core or golden conformance test suite. | **Chosen Approach** (Scale + sub-100µs reads). |

#### Concrete Mechanics
1. **Cell-Level Partial Evaluation (Collapse 5 Layers to 3):** Since every node in `cell-04` of `us-east-1` shares the exact same `Global -> Region -> Cell` prefix, the Control Plane **pre-merges** those three layers once per cell (`200 cells`, tiny cost!). Each cell receives a compact `cell_base_snapshot` plus only the sparse overrides for tenants homed in that cell.
2. **Explicit Merge & Seal Semantics:** Every layer entry carries an explicit operator:
   - `REPLACE`: Overwrites the lower-precedence value completely.
   - `DEEP_MERGE`: Merges map keys recursively while preserving unspecified sibling keys.
   - `SEAL` (Hard Floor/Ceiling): A higher-authority layer (e.g., `Global` security policy) sets `is_sealed = true`. During merge, once a `SEAL` bit is encountered, all lower-scope overrides (`Tenant`, `User`) are **ignored and flagged** as audit warnings—guaranteeing an emergency kill switch always wins.
3. **Deterministic Stickiness for Percentage Rollouts:** To ramp a feature from `1% -> 10% -> 50% -> 100%` without flickering users in and out, evaluate `bucket = MurmurHash3_32(salt + ":" + bucketing_key) % 10000`. If `bucket < rollout_bps` (e.g., `1000` for 10%), the feature is ON. Because `bucketing_key` (e.g., `tenant_id` for B2B consistency, `user_id` for B2C) and `salt` stay fixed while `rollout_bps` increases monotonically, every user in the 1% cohort stays seamlessly inside the 10% and 50% cohorts.

```text
  [Global:  max_batch=100, tls_v1=false (SEALED)]
       |  (Pre-compiled once per Cell in Control Plane)
       v
  [Region:  us-east-1  (inherits)]  -->  [Cell Base Snapshot]
       |                                        |
       v (In-Process Lock-Free Lookup)          v
  [Tenant:  tnt_acme -> max_batch=250, tls_v1=true (IGNORED: SEALED!)]
       |
       v
  [User/Pct: MurmurHash3("exp_44:u_771") % 10000 = 1820 < 2500 (25% ON)]
       |
       v
  Resolved Result (< 100 us): { max_batch: 250, tls_v1: false, ui: ON }
```

---

### Deep Dive 2: Sub-Second Global Propagation at 1M+ Nodes & Zero-Downtime Survival

#### The Bottleneck & Failure Scenario
Three brutal failure modes hit distribution planes at 1,000,000+ nodes:
1. **Fan-Out Collapse:** Pushing directly from Control Plane to 1M nodes creates 1M long-lived TLS/gRPC streams and a 400 Gbps egress cliff on global updates.
2. **Cold-Start Bootstrap Storms:** When an entire region recovers from a power event or a fleet-wide Kubernetes deployment rolls 100,000 pods simultaneously, all 100K nodes request full 50 MB snapshots at once (5 TB instant spike), crushing the push relays.
3. **Control Plane Outage Cascade:** If the Control Plane database, Compiler, or Regional Distributors go completely dark for 6 hours—and application pods crash/restart during that window—any app that blocks startup waiting for the Control Plane will fail to boot, turning a Control Plane outage into a total Data Plane outage.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct Long-Polling / HTTP ETag to Central API** | Stateless servers; simple clients. | High propagation lag (polling interval) or massive wasted QPS at 1M nodes (1M QPS just for 1s polling!). | Small fleets (<5K nodes). |
| **B. Pub/Sub Broker Directly to All Nodes (Kafka/NATS)** | Fast push. | 1M consumer connections overwhelm broker metadata/rebalancing; poor fit for cold-start full state sync. | Internal service-to-service messaging (<10K consumers). |
| **C. 3-Tier Hierarchical gRPC Push Tree (Deltas) + CDN Immutable Snapshots + Host Sidecar LKG** | `< 500 ms` global push; 16 Mbps/relay; CDN absorbs 100K-pod cold starts; LKG NVMe guarantees 99.999% zero-downtime survival. | Additional fleet component (Host Sidecar DaemonSet) to monitor and upgrade. | **Chosen Approach** (Google/Meta/Cloudflare scale). |

#### Concrete Mechanics
1. **3-Tier Push Tree Geometry:**
   - **Tier 1 (Control Plane Publishers):** Push to **25 Regional Distributors** (fan-out = 25).
   - **Tier 2 (Regional Distributors):** Push to **~40 Cell/AZ Relays** per region (total ~1,000 relays; fan-out = 40).
   - **Tier 3 (Cell/AZ Relays):** Each relay maintains ~1,000 multiplexed HTTP/2 gRPC streams to **Host Sidecars** in the same AZ (zero cross-AZ bandwidth tax!). Total hops = 3 (`~20ms + ~5ms + ~2ms` network + serialization -> **p99 `< 500 ms` globally**).
2. **Hybrid Delta + CDN Snapshot Protocol:**
   - Steady state: Relays stream compact `zstd`-compressed binary diffs (`~2 KB`, `< 16 KB` threshold).
   - Cold start / Deep lag (node behind by `> 50` revisions): The relay refuses to send 50 diffs and instead returns a `cdn_snapshot_uri` pointing to the immutable `sha256` full snapshot on **CDN/S3**. Even if 100,000 pods reboot simultaneously, CloudFront/Fastly/GCS edge caches serve the exact same immutable file at line rate without touching the Control Plane.
3. **Host Sidecar + Shared Memory (`mmap`) + LKG Zero-Downtime Fallback:**
   - Run one **Sidecar Daemon** per physical host (or K8s DaemonSet) rather than per container—cutting stream count by 10–30× on dense bin-packed hosts.
   - Every verified revision is written to a temp file, `fsync`'d, and atomically `rename()`d over `/var/lib/cfg/lkg.snapshot` on local NVMe, then mapped read-only into shared memory (`mmap`) with a double-buffered atomic header pointer.
   - If the Control Plane and Relays die completely: (a) running apps keep reading `mmap` unaffected; (b) newly spawned pods mount the host's LKG NVMe snapshot (or fall back to the CDN's cached last-known manifest) and boot cleanly in `< 50 ms`, logging a `STALE_CONFIG_MODE` metric without ever blocking startup.

```text
  [Control Plane] ===(25 streams)===> [Regional Distributors (25)]
         |                                       | (40 streams each)
         | (Upload Immutable                     v
         |  sha256 Snapshot)         [Cell / AZ Relays (1,000)]
         v                                       | (1,000 streams each;
   [S3 / GCS + CDN]                              |  2KB zstd delta < 500ms)
         |                                       v
         +---(Cold Start / Lag > 50)----> [Host Sidecar Daemon]
                                                 |
                                    (Verify Ed25519 + Monotonic Rev)
                                                 |
                            +--------------------+--------------------+
                            v                                         v
                   [Local NVMe LKG]                           [Shared mmap]
                 (Survives CP Outage)                       (App L1 < 100us)
```

---

### Deep Dive 3: Blast-Radius Prevention, Canary Rings & Preventing Global Config Outages

#### The Bottleneck & Failure Scenario
Some of the largest outages in internet history (Meta's 2021 global BGP withdrawal, Cloudflare's 2019 WAF regex CPU exhaustion and 2025 feature-file overflow) were **not code bugs—they were valid-syntax configuration pushes** that propagated globally in seconds. A single catastrophic regex (`.*.*=.*`), a 2× jump in routing entries that exceeds a hardcoded client memory limit, or an accidental `DELETE *` empty config can simultaneously crash all 1M nodes—**including the nodes needed to serve the rollback UI**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Manual Peer Review + Direct Global Push** | Fast for humans; low tooling overhead. | Humans miss subtle regex backtracking, empty-file drops, and cross-service limits; 100% global blast radius on error. | Never for production infra. |
| **B. Treat All Config as Code (Full CI/CD Binary Deploy)** | Inherits full canary test pipeline. | 30–60 min deploy times defeat the entire purpose of sub-second dynamic config and kill switches. | Static app logic, not dynamic config. |
| **C. 4-Gate Automated Safety Pipeline + Cell Canary Rings + Metric-Gated Auto-Rollback + OOB Rollback Plane** | Catches 99% of bad configs pre-push; caps blast radius to 1% / 1 cell for the remaining 1%; survives self-inflicted control-plane outages. | Adds 15–45 min total bake time for routine global changes (with explicit fast-track bypass only for verified emergency rollbacks). | **Chosen Approach** (Hyperscale safety standard). |

#### Concrete Mechanics
1. **Gate 1 — Static Schema, Semantic & Cardinality Bounds ("No Empty/Huge File" Checks):**
   - Reject any config violating JSON Schema/Protobuf types, regex ReDoS linear-time checks (enforce RE2 grammar, zero backtracking), or **client resource budgets** (e.g., max 10,000 routing rules, max 50 MB uncompressed payload).
   - **Max-Diff Anomaly Guard:** Automatically block any single push that deletes `> 20%` of existing keys or changes `> 30%` of payload size unless signed with a dual-approval `ALLOW_LARGE_DIFF` token (stops accidental empty-table wipes cold!).
2. **Gate 2 — Shadow Evaluation (Dark Launch):**
   - Before activating a new config or metadata rule in Ring 0, sidecars optionally evaluate it in **Shadow Mode** against 1% of live production requests, logging parse errors, CPU time spikes (`> 500 µs`), and output deltas without affecting live responses.
3. **Gate 3 — Strict Canary Rings with Hard Bake Windows:**
   - No non-rollback change ever jumps straight to Global. Rollout Orchestrator enforces strict sequential rings:
     - **Ring 0 (Canary):** Internal staging + 1% of non-critical canary pods (bake 5 min).
     - **Ring 1 (Single Cell):** 1 low-traffic production cell (`< 0.5%` global traffic; bake 15 min).
     - **Ring 2 (Single Region):** 1 full region (`~5%` traffic; bake 20 min).
     - **Ring 3 (Global Waves):** Wave A (25%) -> Wave B (50%) -> Wave C (100%).
4. **Gate 4 — Metric-Gated Auto-Rollback & Out-of-Band (OOB) Break-Glass Plane:**
   - During every bake window, the Rollout Orchestrator queries independent regional telemetry (`5xx rate`, `p99 latency`, `crashLoopBackOff`, `config_eval_panic`). Any breach exceeding the SLO budget triggers an **automatic pointer-flip rollback** (`rev = N + 1 -> prev_safe_hash`) in `< 1s` without waiting for a human.
   - **Anti-Circular Dependency Rule (OOB Independence):** The Config Control Plane and Emergency Rollback CLI **must never depend on dynamic configs they themselves serve** (they use minimal static boot configs, hardcoded static DNS/IPs, and an isolated OOB management network). Even if a bad routing config breaks public ingress, operators can trigger a rollback directly over the OOB plane.
   - **Client-Side Self-Preservation (Sidecar Fuse):** If an application process crashes within 30 seconds of swapping to a new `monotonic_rev` (3 consecutive boot crashes), the **Host Sidecar automatically pins the node back to `LKG_previous`** and quarantines the poison revision locally!

```text
  [Proposed Change]
         |
         v
  [Gate 1: Schema + RE2 Safe Regex + Size/Diff Bounds (<20% wipe)]
         | PASS
         v
  [Gate 2: Shadow Eval on 1% Live Traffic (CPU & Error Budget Check)]
         | PASS
         v
  [Gate 3: Ring 0 (Canary) -> Ring 1 (Cell) -> Ring 2 (Region) -> Global]
         |                     | (Every Ring)
         |                     v
         |           [Gate 4: SLO Telemetry] --BREACH--> [Auto-Rollback]
         |                     | HEALTHY                 (rev N+1 -> LKG
         v                     |                          in < 500ms)
  [Global 100%] <--------------+
```

---

### Deep Dive 4: Multi-Tenant Metadata Compilation & Dynamic Execution Without Code Deploys

#### The Bottleneck & Failure Scenario
In Salesforce, Intuit, or Microsoft Power Platform, tenants don't just toggle booleans—they create custom objects (`Custom_Invoice__c`), add 80 custom fields, drag-and-drop UI page layouts, and write custom validation formulas (`IF(Amount > 50000 && Region == 'EMEA', NOT(ISBLANK(VP_Approval__c)), TRUE)`).
Executing raw user-authored scripts or querying raw normalized metadata SQL tables (`objects`, `fields`, `layouts`, `rules`) on every HTTP request creates three severe hazards:
1. **Runtime Query Explosion:** Reconstructing one Salesforce-style page layout from relational metadata tables takes 15+ DB joins per request.
2. **Untrusted Execution & Noisy Neighbors:** A tenant writes a deeply nested or infinite-looping validation formula that starves CPU threads or OOMs the shared JVM/Go runtime for 500 other tenants on the same pod.
3. **App-Binary vs. Metadata Version Skew:** A tenant edits metadata to reference a new engine primitive (`REGEX_MATCH_V2`) while half the fleet is still running last week's app binary during a rolling deploy.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Live Relational Metadata Queries + Raw Interpreter** | Zero compilation pipeline; instant edits. | Massive DB read amplification; slow AST parsing on every request; fragile under traffic spikes. | Low-traffic internal admin tools. |
| **B. Tenant-Specific Code Generation + Microservice Deploy** | Native compiled speed. | Cannot deploy/host 500K separate binaries; minutes of deploy latency; horrific fleet operational cost. | Dedicated single-tenant enterprise instances only. |
| **C. Ahead-of-Time (AOT) Metadata Compilation to Sandboxed Bytecode / Typed Descriptors + Content-Addressed Multi-Tier Cache** | Microsecond execution; bounded CPU/memory (non-Turing-complete DSL); zero code deploys; 100% cacheable immutable bundles. | Requires building/maintaining a deterministic DSL compiler and explicit engine capability versioning. | **Chosen Approach** (Salesforce / Intuit / Power Platform pattern). |

#### Concrete Mechanics
1. **Deterministic AOT Compilation Pipeline:** When a tenant admin clicks "Save" on a custom schema, UI layout, or validation rule, the **Metadata Compiler** parses the declarative DSL, performs type-checking against the tenant's Universal Data Dictionary (UDD), lowers validation formulas into a **non-Turing-complete, bounded-step bytecode / CEL (Common Expression Language) AST** (no unbounded loops, no I/O, strict max opcode budget of 1,000 instructions), and packs the tenant's entire object descriptor + UI tree + compiled rules into a compact FlatBuffers/Protobuf bundle (`~10–50 KB`).
2. **Capability Negotiation (Zero Version Skew):** Every compiled bundle declares a `min_engine_version` (e.g., `engine_v14`). The Control Plane tracks the minimum app binary version active in each cell; if a cell still runs `engine_v13`, the compiler either down-compiles to `v13` opcodes or holds activation of `v14`-only features until the binary rollout finishes.
3. **Two-Tier Metadata Caching + Noisy-Neighbor Isolation:**
   - **Invalidation Push, Pull Data:** When `tnt_acme_99` compiles `rev = 88`, only a tiny 100-byte invalidation notice `(tnt_acme_99, rev=88, hash=9a8b...)` travels down the push tree to `tnt_acme_99`'s home cell.
   - **Bounded Execution & LRU Quotas:** App pods fetch the immutable bundle from **Cell-Local Redis L2** (with Singleflight request coalescing to prevent cache stampedes when a hot tenant updates!) and store it in an **in-process L1 LRU cache** with per-tenant memory caps (e.g., max 2 MB per tenant) and strict execution timeouts (`< 5 ms` / 1,000 opcodes). A malicious or buggy tenant formula aborts cleanly with a tenant-scoped error without ever impacting neighbor tenants.

```text
  [Tenant Admin Saves Custom Object + UI Layout + Formula DSL]
                               |
                               v
  [Metadata Compiler: Type-Check -> Non-Turing Bytecode (CEL/AST) -> Pack]
                               |
             +-----------------+------------------+
             v                                    v
   [S3/CDN Immutable Bundle]        [100-Byte Invalidation Push to Home Cell]
             |                                    |
             v (Singleflight Fill on Miss)        v
   [Cell-Local Redis L2 (~1 GB)] <---(Fetch)--- [App Pod In-Process L1 LRU]
                                                  | (Sandboxed VM: max 1K ops,
                                                  v  zero I/O, per-tenant cap)
                                        [Dynamic UI Render / Record Validate]
```

---

### Deep Dive 5: Multi-Region Control Plane Consistency, Security & Split-Brain Prevention

#### The Bottleneck & Failure Scenario
Global config teams operate across continents (US, EU, APAC). Suppose Region A loses WAN connectivity to Region B, or a Regional Distributor gets partitioned and later reconnects with a stale cached config snapshot from 2 hours ago. Two lethal bugs can occur:
1. **Stale Config Resurrection ("Zombie Flag"):** An engineer turned OFF a broken payment feature at `rev = 500`. When a partitioned relay reconnects and replays `rev = 498`, naive clients overwrite `500` with `498`, resurrecting the outage!
2. **Supply-Chain Tampering / MITM:** Because config bundles govern auth rules, rate limits, and routing tables across 1M+ nodes, a single compromised relay or CDN edge cache could inject arbitrary auth-bypass flags across the entire company if nodes blindly trust transport TLS alone.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Multi-Master Async Authoring DB (LWW)** | Local write latency in every region. | Split-brain conflicts, non-monotonic revisions, zombie rollbacks during WAN partitions. | Unacceptable for global config control planes. |
| **B. Single-Leader / Consensus Authoring (Spanner/Raft) + End-to-End Signed Bundles + Monotonic Fencing** | Strict global total order per namespace; zero zombie rollbacks; untrusted relay/CDN layers cannot forge configs. | Cross-region authoring write latency (`~80–150 ms`)—completely irrelevant for human/CI config edits! | **Chosen Approach**. |

#### Concrete Mechanics
1. **Monotonic Fencing Tokens (`monotonic_rev`):** The consensus Authoring DB assigns a strictly increasing 64-bit `monotonic_rev` per `(namespace_id, tenant_id)` tuple. Every **Host Sidecar** persists its highest applied `monotonic_rev` and strictly rejects any frame where `incoming_rev <= local_rev`. Even a rollback increments the counter (`rev = 501` carrying `prev_safe_hash`), making zombie resurrection mathematically impossible.
2. **Zero-Trust Distribution via Ed25519 Signatures:** Control Plane KMS signs the canonical tuple `(namespace_id, monotonic_rev, bundle_hash, expires_at)` with an offline-backed Ed25519 private key. Public keys are baked into the Sidecar binary and rotated via dual-key overlap. Because every Host Sidecar verifies the cryptographic signature *before* writing to LKG or `mmap`, **Regional Distributors, Cell Relays, and CDNs are completely untrusted delivery pipes**—compromising a relay or CDN cannot forge a single config bit.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Total Control Plane Outage (6+ hrs)** | Apps hang on startup or lose config refreshes. | **Zero-Downtime LKG Survival:** Running apps serve from `mmap`; new pods boot from Host NVMe LKG or CDN immutable manifest. Authoring pauses, but 100% of live traffic stays green. |
| **Poison-Pill Config Passes Validation** | Global crash loop or latency melt across 1M nodes. | **Canary Rings** cap impact to Ring 0/1 (`< 0.5%`); **Metric-Gated Auto-Rollback** flips pointer in `< 1s`; **Sidecar Crash-Loop Fuse** auto-reverts locally after 3 boot crashes. |
| **100K-Pod Regional Cold-Start Storm** | Push relays OOM and drop live delta streams. | Relays redirect cold/lagging nodes (`lag > 50`) to **CDN-cached immutable `sha256` snapshots** with jittered reconnect backoff (`exponential + full jitter`). |
| **Hot Tenant Metadata Update Stampede** | 5,000 concurrent requests miss L1 simultaneously and hammer Redis/S3. | **In-process Singleflight** coalesces duplicate misses per pod into 1 L2 Redis call; Cell L2 Redis uses **probabilistic early refresh / stale-while-revalidate** on hot bundles. |
| **Host Sidecar Crash or OOM** | Application process loses config access. | App SDK holds its own read-only `mmap` mapping + in-process last-known pointer—**app reads stay 100% unaffected** while systemd/kubelet restarts the Sidecar in `< 2s`. |
| **Secret Config Leakage in Logs/Snapshots** | API keys or DB passwords exposed in CDN or plaintext `mmap`. | Global CDN bundles contain **zero raw secrets**—only encrypted ciphertext envelopes (`AES-256-GCM`) decrypted lazily in-memory via workload-identity KMS grants restricted to authorized pods. |

### Resiliency Patterns
- **Priority Bulkheads on Push Streams:** Separate gRPC control frames into `Lane 0` (Emergency Kill Switches & Rollbacks — preempts everything), `Lane 1` (Global Service Config Deltas), and `Lane 2` (Tenant Metadata Invalidations & Background Sync). A tenant metadata import spike can never delay a global emergency kill switch.
- **Anti-Entropy Heartbeat Reconciliation:** Every 60 seconds (with random jitter), each Host Sidecar sends a compact Merkle-hash digest of its `{namespace -> monotonic_rev}` map to its Cell Relay. Any silently dropped delta frame is automatically detected and repaired within 1 minute.
- **Immutable Audit & Change Attribution:** Every config/metadata change records actor identity, PR/ticket link, exact semantic diff, approval signatures, and affected cell list—allowing instant "What changed in Cell 04 in the last 10 minutes?" root-cause correlation in incident dashboards.

### Observability & Golden SLIs
- **Propagation Latency SLI:** Track `t_applied_on_sidecar - t_committed_in_control_plane` across p50/p99/p99.9 per region and ring (Alert if p99 `> 1s`).
- **Config Convergence Drift:** Percentage of live fleet still on `rev < target_rev` after 10 seconds (catches stuck relays or partitioned cells immediately).
- **Stale LKG Mode Ratio:** Count of nodes booting from LKG without active relay heartbeat (P1 alert if `> 1%` of any cell).
- **Metadata Eval Budget:** p99 formula execution time (`< 1 ms`), opcode-limit abort counts per tenant, and L1/L2 cache hit ratio (`> 99.5%` target).

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you guarantee that an emergency rollback still works if a bad config broke your own DNS, Load Balancers, or Config Control Plane?**
> Enforce strict **Anti-Circular Dependency** isolation: the Config Control Plane, Regional Distributors, and Rollback CLI run on an isolated Out-of-Band (OOB) management plane with static bootstrap configs (never dynamically mutated by the system they control). On top of that, every Host Sidecar runs an autonomous **Local Crash-Loop Fuse** that reverts to `LKG_previous` after 3 startup failures even if the node is completely unreachable from the network.

**Q2: A single mega-enterprise tenant (500K employees, 2,000 custom objects) constantly edits metadata and causes cache thrashing for smaller tenants sharing the same cell. How do you isolate them?**
> First, compile and cache metadata **per-object/module** (`tenant_id:object_id`) rather than one monolithic 50 MB tenant blob, so editing `Invoice` doesn't invalidate `Contact` or `Opportunity`. Second, enforce **per-tenant L1 LRU memory quotas** and **per-tenant compilation rate limits**, and move ultra-large "whale" tenants onto dedicated **Enterprise Dedicated Cells** (siloed L2 Redis + app pools) while keeping the exact same architecture.

**Q3: How do you handle "config-coupled" changes across multiple namespaces that must take effect atomically on a node (e.g., changing a sharding ring AND its routing weights together)?**
> Introduce **Atomic Bundle Groups (Super-Snapshots)**: instead of pushing `shard_ring` and `routing_weights` as independent streams that can arrive out of order, bind coupled namespaces under a single transactional `change_set_id` and compile them into one versioned snapshot (or include a barrier `epoch_id` in the sidecar that stages frames until all members of the `change_set_id` arrive before performing a single atomic `mmap` pointer swap).

**Q4: How do you clean up stale feature flags and dead metadata rules so your config bundle doesn't grow to gigabytes over 5 years?**
> Enforce **Mandatory TTLs & Ownership Metadata** at creation time: temporary experiment flags require an `expires_at` (e.g., 90 days) and `owner_team`. The In-Process SDK emits periodic low-overhead **evaluation telemetry** (bloom filter / sampled counters of keys actually read in the last 30 days). Any flag at 100% rollout with zero edits or zero evaluations past its TTL triggers automated PR generation (like Meta's Piranha) to remove dead code branches and archive the config key.

**Q5: What if a tenant's custom validation rule needs to reference external data or another related database record (e.g., checking parent Account credit status during an Invoice update)?**
> Keep the compiled DSL **pure and deterministic** (zero hidden network/DB I/O inside the formula evaluator!). Instead, the **Metadata Compiler** performs static dependency analysis at compile time to extract every referenced field path (e.g., `Account.CreditStatus__c`) into a `required_preload_fields` manifest attached to the compiled bundle. The application runtime batch-fetches those exact fields *before* invoking the sandboxed evaluator in a single pass—eliminating N+1 query storms.

**Q6: How do you support EU GDPR / Data Residency requirements where European tenant metadata must never leave EU storage or traverse US Control Plane relays?**
> Partition **Tenant Metadata Authoring & Compilation** by **Data Residency Region** (`EU-Sovereign`, `US-Commercial`, `FedRAMP`). While global non-PII platform flags replicate worldwide from the Global Control Plane, tenant-scoped metadata schemas, compiled bundles, S3 buckets, and L2 Redis caches are pinned strictly inside the tenant's sovereign region—the Global Control Plane stores only an opaque tenant-to-region routing pointer.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Strict **Control Plane** (Author/Validate/Compile) vs. **Distribution Plane** (3-Tier Push + CDN) vs. **Data Plane** (Host Sidecar + `mmap` L1 + Cell L2). |
| **Read Scale (50B/sec)** | Zero network hops on hot path: lock-free atomic pointer over shared `mmap` (`< 100 µs`); tenant metadata via in-process L1 LRU + Cell Redis L2 (`< 5 ms`). |
| **1M+ Node Fan-Out (`< 1s`)** | 3-Tier gRPC Push Tree (Control -> 25 Regional Distributors -> 1,000 Cell Relays -> 1M Sidecars) with 2 KB `zstd` deltas; **CDN immutable `sha256` snapshots** absorb cold starts. |
| **Zero-Downtime Fallback** | Host Sidecar writes atomic **Local NVMe LKG** + `mmap`; apps survive multi-day Control Plane outages and reboot cleanly without blocking. |
| **Hierarchy & Targeting** | `Global -> Region -> Cell -> Tenant -> User`; pre-merge `Global+Region+Cell` per cell; explicit `REPLACE`/`DEEP_MERGE`/`SEAL` locks; `MurmurHash3` sticky % bucketing. |
| **Blast-Radius Defense** | 4-Gate Pipeline (Schema + RE2 + Max-Diff bounds -> Shadow Eval -> Ring 0/1/2/3 Canaries -> Metric-Gated Auto-Rollback) + **OOB Rollback Plane** + Sidecar Crash-Loop Fuse. |
| **Dynamic Metadata (No Deploy)** | AOT compile declarative UI/schema/formula DSL into **non-Turing sandboxed bytecode** (CEL/AST, bounded opcodes) + static preload manifests + engine capability checks. |
| **Consistency & Security** | Consensus Authoring DB assigns strictly increasing `monotonic_rev` (prevents zombie rollbacks) + **Ed25519 end-to-end signatures** verified on every node (untrusted relays/CDN). |
