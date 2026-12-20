# Design a Real-Time Payment Fraud Detection & Risk Scoring Pipeline (like Apple Pay)

> **Target Context:** FinTech Security & Risk (Apple, JPMorgan Chase, Goldman Sachs, Stripe, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Payment Fraud Detection & Risk Scoring Pipeline sits directly inline on the payment authorization critical path, evaluating every card provisioning attempt, tap-to-pay transaction, e-commerce checkout, and instant transfer in **tens of milliseconds** to output a binding decision: **Approve**, **Step-Up Challenge** (e.g., 3DS2 / Face ID / OTP), or **Decline**. Unlike offline analytics or batch anti-money-laundering (AML) scans, an inline payment risk engine must intercept automated card-testing bots, account takeovers (ATO), stolen device tokens, and coordinated fraud rings *before* money leaves the issuer—while letting 99%+ of legitimate shoppers breeze through checkout invisibly.

Three core architectural tensions make this system uniquely challenging at scale:

1. **Sub-100ms Inline Latency vs. Deep Contextual Intelligence:** Card network authorization windows (Visa/Mastercard ISO 8583) budget only ~1–2 seconds end-to-end across merchant, acquirer, network, wallet, and issuer—leaving **< 50–80ms p99** for the entire fraud decision. Yet catching sophisticated fraud requires real-time rolling velocity features (last 60 seconds to 30 days), cross-entity graph links (shared devices/IPs/merchants), deterministic compliance rules, and ML ensembles.
2. **False Negatives (Fraud Loss) vs. False Positives (False Declines):** Blocking a fraudulent `$500` purchase saves `$500` plus chargeback fees; wrongly declining a legitimate `$500` Apple Pay purchase loses immediate margin *and* permanently drives customers to a rival card (false declines cost the industry ~3–5x more than actual fraud). Worse, the true ground-truth label (a bank chargeback) arrives **30 to 90 days later**, and blocked transactions *never* generate chargebacks—creating severe feedback delay and selection bias.
3. **Adversarial Speed & Privacy vs. Safe Production Change:** Fraudsters probe defenses continuously and adapt within minutes; risk analysts must ship emergency rules in under 2 minutes without risking a buggy predicate that halts 30% of global checkout volume. Simultaneously, platforms like Apple Pay enforce strict privacy boundaries (no raw PANs or centralized consumer purchase histories), forcing risk scoring to rely on hardware cryptographic proofs and privacy-preserving on-device signals.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Inline Real-Time Transaction Scoring:** Synchronously evaluate payment authorizations and wallet card-provisioning requests, returning a calibrated risk score (`0.000–1.000`), action (`APPROVE`, `CHALLENGE`, `DECLINE`), and explainable reason codes.
2. **Dual-Layer Decisioning (Rules + ML Ensemble):** Combine hot-reloadable deterministic risk rules (OFAC/blocklists, velocity hard caps, emergency attack patches) with real-time ML models (GBDT + Entity Graph/GNN risk embeddings).
3. **Real-Time Streaming Feature Aggregation:** Compute sub-second sliding-window velocity features (e.g., transaction count per card/device in 1m/5m/1h/24h, distinct cards per merchant/IP, geo-velocity impossible travel) and serve them inline in `< 10ms`.
4. **Privacy-Preserving Token & Device Verification:** Validate hardware-backed tokenization cryptograms (e.g., Apple Pay Secure Element DPAN + EMV dynamic cryptogram) and ingest coarse, privacy-preserving device trust telemetry without storing raw PANs.
5. **Closed-Loop Feedback & Safe Rollout:** Ingest delayed chargeback/fraud feeds (Visa TC40, Mastercard SAFE, issuer disputes), log exact inference feature snapshots for skew-free retraining, and support historical replay + live shadow-mode deployment for new rules and models.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Inline Latency (Top Priority)** | **`< 30ms` p50, `< 50ms` p95, `< 80ms` p99** end-to-end inside the Risk Platform (hard timeout cutoff at `100ms`). |
| **Throughput** | **50K TPS average**, **200K+ TPS peak** (Black Friday, Singles' Day, iPhone launch), with linear horizontal scale. |
| **Availability & Resiliency** | **99.995% availability** across multi-region active-active clusters; deterministic **risk-tiered fallback** (never hang checkout!). |
| **Feature Freshness** | Streaming velocity counters reflected inline within **`< 500ms` p99** of transaction arrival; near-real-time entity graph embeddings refreshed in `< 5 min`. |
| **Explainability & Auditability** | Every decision durably logged with exact feature vector, rule hits, model version, and SHAP/reason codes; retained **7 years** for Reg B / ECOA / PSD2 SCA audits. |
| **Security & Privacy** | **PCI-DSS Level 1 scope isolation** (operate exclusively on vaulted `card_token_id` / `dpan_hash`, never raw PAN); zero-trust mTLS; PII pseudonymization & GDPR erasure compatibility. |

### Out of Scope
- Core bank ledger posting, clearing, and interbank settlement rails (we score pre-authorization and emit decision signals to the Payment Gateway / Issuer Host).
- Long-term batch AML / Know-Your-Customer (KYC) sanctions case-management UI (we consume exported sanctions lists and publish high-risk alerts to downstream Case Management).
- Training foundational LLMs from scratch (our inline models are low-latency tabular GBDTs and pre-computed GNN node embeddings).

---

## 3. Back-of-the-Envelope Estimations

Assume a global payments & digital wallet risk engine at **Apple Pay / Stripe / JPMorgan Chase** scale: **4B transactions/day** across **500M active payment tokens (DPANs/cards)** and **800M active devices**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Average Scoring QPS** | 4B txns / 86,400 sec | **~46K TPS (~50K TPS)** |
| **Peak Scoring QPS** | 4x peak (Black Friday / flash sales) | **~200K TPS** |
| **Online Feature Lookups** | 200K TPS × 6 entity keys/txn (card, device, user, merchant, IP, graph) | **1.2M KV reads/sec peak** |
| **Streaming Velocity Writes** | 200K TPS × 8 updated counters/txn | **1.6M KV writes/sec peak** |
| **Decision Audit & Feature Log** | 4B txns/day × 4 KB (features + score + rules) | **~16 TB/day raw (~3.5 TB/day Parquet)** |
| **5-Year Training & Audit Store** | 3.5 TB/day × 365 × 5 | **~6.4 PB on S3 Iceberg** |
| **Hot Online Feature Store RAM** | 500M tokens + 800M devices + 100M IPs/merchants × ~1.5 KB hot state | **~2.1 TB cluster memory/NVMe** |
| **GNN Entity Embeddings** | 1.4B nodes × 64-dim `float16` (128 B/node) | **~180 GB RAM** |

### Architectural Implications
- **Sub-10ms Feature Fetch Eliminates SQL Joins:** At **1.2M KV reads/sec** within a 50ms total budget, hitting an OLTP SQL database or remote graph DB traversal inline is dead on arrival. All hot velocity counters and pre-computed GNN embeddings must live in an in-memory / NVMe-backed **Online Feature Store** (Aerospike or Redis Cluster) fetched via a single parallel pipelined multi-get (`< 6ms` p99).
- **In-Process Model Inference Beats Remote GPU RPCs:** Serialization, network hops, and GPU batching queues add 15–40ms of tail jitter. Compiling tabular **GBDT models (LightGBM / XGBoost via Treelite/ONNX C++)** directly into CPU-optimized scoring workers (or co-located sidecars) runs 1,000-tree inference in **`< 3–5ms` p99** on commodity CPUs at 200K TPS.
- **2.1 TB Hot State Forces Bounded-Memory Sketches & TTLs:** Storing exact raw lists of every transaction per IP or merchant blows up RAM. We use **fixed time-bucketed ring buffers** with strict TTLs (e.g., 60 one-minute buckets for 1h windows) and probabilistic sketches (**HyperLogLog** for distinct cards per IP/device) to cap memory deterministically.

---

## 4. Core Entities & Data Model

Risk pipelines require **two radically different data planes**: an ultra-low-latency **Online Serving Plane** optimized for `< 6ms` point lookups by entity hash, and an immutable **Offline Analytical & Audit Plane** optimized for point-in-time ML training and 7-year regulatory replay.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Online Feature Store (Velocities, Lists, GNN Embeddings)** | **Aerospike (Hybrid NVMe+RAM)** or **Redis Cluster** | Predictable `< 3ms` p99 at 1.2M+ reads/sec & 1.6M writes/sec; Aerospike Hybrid Memory keeps 2.1 TB at 1/5th the RAM cost of pure Redis while preserving sub-5ms p99. |
| **Rule & Model Metadata Control Plane** | **PostgreSQL (Multi-AZ) + etcd / S3 Versioned Bundles** | ACID versioning, RBAC approvals, immutable rule history; compiled bytecode bundles broadcast to scoring nodes for zero-hop in-memory execution. |
| **Near-Real-Time Entity Link Graph** | **ScyllaDB / Neo4j / Custom Adjacency KV + Spark/PyG** | Fast 1-hop adjacency reads (`device -> linked_cards`) and periodic incremental GraphSAGE/GNN embedding generation written back to Aerospike. |
| **Decision Audit Log, Feature Snapshots & Labels** | **Kafka -> Apache Iceberg on S3 + ClickHouse** | Cheap petabyte-scale Parquet storage for 7-year audit & skew-free offline training; ClickHouse gives risk analysts sub-second ad-hoc queries over last 30 days of attacks. |

### Concrete Schema Outline

#### 1. Online Feature Store Layout (Aerospike / Redis Key-Value Namespace)
```text
Namespace: risk_online (TTL-managed, partitioned by entity_hash)

Key: "ent:dpan:{dpan_hash}"  (TTL: 30d)
  Bins:
    vel_1m_buckets  : Bytes[60]    // 1-min sliding counters (cnt, sum)
    vel_1h_buckets  : Bytes[24]    // 1-hr buckets for 24h window
    last_geo_hash   : INT64        // Geohash + ts (impossible travel)
    last_atc        : INT32        // Monotonic EMV App Txn Counter
    gnn_emb_v14     : Float16[64]  // 128B fraud-ring embedding vector
    updated_at_ms   : INT64        // Freshness stamp for staleness

Key: "ent:dev:{device_token_hash}"  (TTL: 90d)
  Bins:
    hll_dpans_24h   : HLL(1.5KB)   // Approx distinct cards on device
    prov_attempts_7d: INT16        // Wallet provisioning velocity
    trust_tier      : TINYINT      // 1=GREEN, 2=YELLOW, 3=RED (SE/OS)
    first_seen_ts   : INT64        // Device tenure in epoch seconds

Key: "list:block:{entity_type}:{entity_hash}"  (L1 RAM replicated)
  Bins:
    reason_code     : VARCHAR(32)  // STOLEN_TOKEN | OFAC | BOT_IP
    expires_at_ms   : INT64
```

#### 2. Immutable Decision Audit & Label Tables (S3 Iceberg + ClickHouse)
```sql
-- 1. Decision Log (Append-only, partitioned by event_date & hour)
CREATE TABLE risk_decisions (
  decision_id        UUID         NOT NULL,
  idempotency_key    VARCHAR(128) NOT NULL, -- "auth:{network_stan}:{dpan_hash}"
  event_ts           TIMESTAMP    NOT NULL,
  tx_type            VARCHAR(24)  NOT NULL, -- PURCHASE | PROVISIONING | P2P
  dpan_hash          CHAR(64)     NOT NULL, -- Salted HMAC-SHA256 (never raw PAN!)
  device_hash        CHAR(64),
  merchant_id        VARCHAR(64)  NOT NULL,
  mcc                CHAR(4)      NOT NULL,
  amount_minor       BIGINT       NOT NULL, -- Integer minor units (cents)
  currency_code      CHAR(3)      NOT NULL,
  action             VARCHAR(16)  NOT NULL, -- APPROVE | CHALLENGE | DECLINE
  risk_score         DOUBLE       NOT NULL, -- Calibrated P(fraud) in [0, 1]
  rule_hits          ARRAY<STRING>,         -- Triggered deterministic rule IDs
  reason_codes       ARRAY<STRING>,         -- Top SHAP / rule explainability codes
  model_version      VARCHAR(32)  NOT NULL,
  ruleset_version    INT          NOT NULL,
  feature_snapshot   MAP<STRING, DOUBLE>,   -- Exact vector served at T0 (no skew!)
  feature_fresh_mask BIGINT       NOT NULL, -- Bitmask flagging stale/missing stores
  shadow_results     JSON,                  -- Challenger model/rule outputs
  latency_ms         INT          NOT NULL
) PARTITIONED BY (days(event_ts), bucket(64, dpan_hash));

-- 2. Ground-Truth Fraud Labels (Populated asynchronously T+1h to T+90d)
CREATE TABLE fraud_labels (
  decision_id        UUID         NOT NULL,
  label_source       VARCHAR(32)  NOT NULL, -- TC40 | SAFE | ETHOCA | 3DS_FAIL | OPS
  is_fraud           BOOLEAN      NOT NULL,
  fraud_type         VARCHAR(32),           -- CARD_TESTING | ATO | FRIENDLY | LOST
  reported_at        TIMESTAMP    NOT NULL,
  chargeback_reason  VARCHAR(16),           -- e.g., Visa 10.4 (Other Fraud - CNP)
  tx_event_ts        TIMESTAMP    NOT NULL  -- Join key to partition-prune decisions
) PARTITIONED BY (days(tx_event_ts));
```

---

## 5. API & System Interface Contract

Inline scoring uses **gRPC over persistent HTTP/2 + mTLS** (Protobuf eliminates JSON parsing overhead, saving ~3–5ms at p99). External webhooks and analyst control-plane actions use REST.

### 1. Inline Real-Time Risk Evaluation (gRPC — Critical Path)
```protobuf
service RiskScoringService {
  // Hard client deadline: 80ms; idempotent via request_id
  rpc EvaluateTransaction (EvaluateRequest) returns (EvaluateResponse);
}

message EvaluateRequest {
  string request_id          = 1; // Idempotency key: e.g., "auth_99182_v1"
  string tenant_id           = 2; // Issuer / Merchant platform ID
  int64  event_ts_ms         = 3;
  string tx_channel          = 4; // APPLE_PAY_NFC | APPLE_PAY_INAPP | CNP_WEB
  string dpan_hash           = 5; // Tokenized card hash (never raw PAN)
  string fpan_vault_id       = 6; // Optional issuer-side token reference
  string device_token_hash   = 7;
  string merchant_id         = 8;
  string mcc                 = 9;
  int64  amount_minor        = 10;
  string currency_code       = 11;
  GeoPoint geo               = 12; // Lat/lon + IP ASN
  CryptoProof crypto_proof   = 13; // EMV cryptogram_valid, ATC, CVM (FaceID/PIN)
  DeviceAttestation device   = 14; // Coarse OS risk tier, jailbreak_flag, tenure_bucket
}

message EvaluateResponse {
  string decision_id         = 1;
  Action action              = 2; // APPROVE | CHALLENGE_3DS | CHALLENGE_OTP | DECLINE
  double risk_score          = 3; // 0.0000 - 1.0000
  repeated string reason_codes = 4; // ["VEL_CARD_5M_HIGH", "NEW_DEVICE_HIGH_AMT"]
  string model_version       = 5;
  int32  ruleset_version     = 6;
  bool   is_fallback         = 7; // True if degraded mode served this decision
  int32  processing_ms       = 8;
}
```

### 2. Async Fraud & Chargeback Feedback Ingestion (REST / Kafka Webhook)
```http
POST /v1/feedback/labels:batch
Authorization: Bearer <issuer_service_jwt>
Idempotency-Key: tc40_batch_20261220_004
```
```json
{
  "labels": [
    {
      "decision_id": "dec_88412f9a",
      "source": "VISA_TC40",
      "is_fraud": true,
      "fraud_type": "PROVISIONING_ATO",
      "chargeback_reason": "10.4",
      "reported_at": "2027-02-04T14:22:00Z"
    }
  ]
}
```
*Returns `202 Accepted` after durable Kafka commit; updates blocklists within `< 2s` for confirmed stolen tokens and feeds the Iceberg training lake.*

### 3. Hot-Reload Risk Rule Promotion (Analyst Control Plane)
```http
POST /v1/rules/{rule_id}/promote
Authorization: Bearer <analyst_rbac_jwt>
X-Approver-Signature: <second_approver_jwt>
```
```json
{
  "target_stage": "SHADOW",
  "dsl_expression": "tx.amount_minor > 50000 && feat.dev_distinct_dpans_24h >= 4 && !crypto.biometric_cvm",
  "action": "CHALLENGE_3DS",
  "guardrail_max_decline_delta_pct": 1.2
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into three decoupled planes: the **Inline Scoring Path** (`< 50ms` synchronous), the **Streaming Feature & Graph Plane** (`< 500ms` async), and the **Offline Training, Label & Safe Rollout Plane** (hours to 90 days).

```text
  [Apple Pay / Gateway / Issuer Host]
                   |  gRPC (80ms deadline, mTLS)
                   v
        +----------+-----------+
        | Risk Decision Engine |<-----(Hot Push: Compiled Rules + ONNX/GBDT)
        | (Orchestrator, L1    |          ^
        |  Cache, Guardrails)  |          |
        +----+------+------+---+   +------+-------------------+
             |      |      |       | Rule & Model Control     |
  +----------+      |      +----+  | Plane (DSL, Shadow,      |
  | (1) Multi-Get   | (2) Local |  | Backtest, Auto-Rollback) |
  |     < 6ms       |  Eval <5ms|  +--------------------------+
  v                 v           |
+-----------+  +----+---------+ | (3) Async Fire-and-Forget
| Online    |  | Dual-Layer   | |     (Non-blocking ring buffer)
| Feature   |  | Scorer:      | |
| Store     |  | Rules + GBDT | v
| (Aerospike|  | + GNN Emb    | +-----------------------------+
|  / Redis) |  +--------------+ | Kafka: risk.events &        |
+-----+-----+                   |        risk.decisions       |
      ^                         +----+-------------------+----+
      | (Update < 500ms)             |                   |
      |                              v                   v
+-----+-------------------+   +------+---------+  +------+-------------+
| Apache Flink Streaming  |   | Near-RT Graph  |  | S3 Iceberg +       |
| (Sliding Velocities,    |   | Builder + GNN  |  | ClickHouse         |
|  HLL, Geo-Velocity)     |   | (Entity Rings) |  | (Feature Snapshots |
+-------------------------+   +------+---------+  |  + 7yr Audit Log)  |
      ^                              |            +------+-------------+
      | (Refresh Embeddings < 5m)    |                   ^
      +------------------------------+                   |
                                           +-------------+-------------+
                                           | Label & Training Pipeline |
                                           | (TC40/SAFE 30-90d, Bandit |
                                           |  Eval, GBDT/GNN Retrain)  |
                                           +---------------------------+
```

### Inline Scoring Path Walkthrough (Critical Path, `< 50ms` p95)
1. **Ingress & Cryptographic Pre-Check:** The Payment Gateway / Issuer Host invokes `EvaluateTransaction` over a persistent gRPC connection. The **Risk Decision Engine** verifies request idempotency (short-lived local/Redis cache so gateway retries return the identical decision without double-counting velocity!) and inspects the hardware-verified `crypto_proof` (EMV cryptogram validity + monotonic `ATC` counter).
2. **L0 Fast-Path Rules:** Before touching any network store, an in-memory **L0 Rules Engine** checks static/L1-cached blocklists (OFAC, confirmed stolen `dpan_hash`, known botnet IPs) and hard allowlists. A hit returns `DECLINE` in **`< 2ms`**.
3. **Parallel Feature Hydration (`< 6ms`):** The Decision Engine fires a single asynchronous pipelined multi-get to the **Online Feature Store** (Aerospike/Redis) for 6 entity keys (`dpan_hash`, `device_hash`, `user_id`, `merchant_id`, `ip_asn`, `1-hop graph neighbor summary`), attaching a strict **15ms read timeout**.
4. **Dual-Layer Scoring (`< 8ms`):** With hydrated features in RAM, the engine runs:
   - **Deterministic Policy Rules (L1):** Evaluates analyst-authored DSL rules (velocity caps, emergency attack patches, regulatory SCA mandates).
   - **Real-Time ML Ensemble:** Executes the compiled **GBDT (LightGBM/XGBoost)** model in-process (consuming raw txn fields + Flink velocity features + pre-computed 64-dim **GNN entity embeddings**) to produce a calibrated probability `P(fraud)`.
5. **Policy Arbitrator & Non-Blocking Emit:** The Arbitrator merges rule overrides and calibrated ML scores against merchant/channel thresholds (`APPROVE` / `CHALLENGE_3DS` / `DECLINE`), computes top reason codes, and immediately returns the gRPC response. Simultaneously, it enqueues the full decision + exact served feature vector onto a local ring buffer flushed asynchronously to **Kafka (`risk.decisions`)**, adding **0ms** to the critical path.

### Asynchronous Feature & Feedback Path Walkthrough
1. **Sub-Second Velocity Update:** **Apache Flink** consumes `risk.decisions` (and incoming authorization events), updates sliding time-window buckets, HyperLogLog distinct counters, and last-seen geohash, and writes back to the **Online Feature Store** within `< 500ms` so the very next tap or bot probe sees updated velocities.
2. **Entity Graph Enrichment:** The **Near-RT Graph Builder** ingests `(device, dpan, ip, shipping_addr, merchant)` edges into the adjacency store and runs periodic incremental **GNN (GraphSAGE)** inference every few minutes, pushing updated 64-dim fraud-ring embeddings into Aerospike.
3. **Audit & Delayed Label Join:** Every decision's exact `feature_snapshot` lands in **S3 Iceberg** (and ClickHouse for live dashboards). As fraud alerts (Ethoca/Verifi within hours) and chargebacks (TC40/SAFE over 30–90 days) arrive via `/v1/feedback/labels:batch`, the offline pipeline joins them onto historical `feature_snapshot` rows to retrain and validate challenger models.

---

## 7. Deep Dives & Architectural Trade-Offs

Our baseline pipeline looks clean on paper, yet five harsh real-world constraints will shatter a naive implementation: strict millisecond budgets, training-serving feature drift, privacy-restricted device signals, 90-day delayed labels, and lethal rule bugs. Let's solve each one systematically.

---

### Deep Dive 1: Sub-50ms Inline Latency Budget & Dual-Layer Decisioning (Rules + ML Ensemble)

#### The Bottleneck & Failure Scenario
During a contactless Apple Pay tap at a London Tube turnstile or a Black Friday Amazon checkout, the issuer has ~300–500ms total before the POS terminal times out and falls back to offline/decline. Inside the risk platform, our **p99 budget is `<= 50ms` (hard cutoff `80ms`)**. Meanwhile, relying on *only* deterministic rules fails against subtle, evolving fraud patterns (high false positives and rigid thresholds), while relying *only* on ML fails during zero-day attacks because retraining and validating a model takes hours—whereas a botnet drains `$500K` in 15 minutes.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Deterministic Rules Engine Only** | Sub-millisecond latency; instant analyst reaction; 100% transparent. | Brittle combinatorial explosion (1,000+ conflicting rules); misses non-linear feature interactions; high false-decline rate. | Early MVP or compliance-only sanction checks. |
| **B. Pure Deep Learning / Remote GPU Inference** | High representation power on raw sequences. | High tail latency (30–120ms RPC + GPU queueing); opaque to regulators; cannot patch zero-day attacks in 2 minutes. | Async post-auth review or offline embeddings. |
| **C. Sequential Cascade (Rules -> Remote ML -> Remote Graph)** | Clean microservice separation. | Serial network hops blow past 100ms p99; one slow service stalls the entire checkout. | Never on inline payment critical path. |
| **D. Parallel Dual-Layer (In-Process Rules + Compiled GBDT + Pre-Computed GNN Embeddings)** | `< 50ms` p99 predictable tail latency; 2-minute analyst attack response + state-of-the-art ML precision; graceful deadline degradation. | Requires compiling models/rules into scoring worker memory and keeping GNN embeddings asynchronously fresh. | **Chosen Approach** (Apple Pay / Stripe Radar / Chase). |

#### Concrete Mechanics
1. **Strict Millisecond Latency Budget Breakdown (`50ms` p95 / `80ms` p99):**
   Every stage carries an explicit context deadline derived from the incoming gRPC budget:

```text
0ms   3ms       10ms           20ms         28ms      34ms    40ms   50ms
|-----|---------|--------------|------------|---------|-------|------|
[TLS/ ][L0 Local][Parallel KV  ][In-Process ][Policy  ][Shadow][Ser/ ]
[Parse][Block/   ][Multi-Get   ][ML Ensemble][Arbiter ][Async ][Resp ]
[Auth ][Allowlist][6 keys ->   ][GBDT(4ms) +][+ Reason][Enqueue][gRPC]
[ 3ms ][  1ms   ][Aerospike 7ms][L1 Rules 3m][Codes 2m][0.5ms ][ 3ms ]
                 |                          |
                 +--(Hard Timeout: 15ms)----+--(Total p50: ~20ms, p99: <50ms)
```

2. **How Rules & ML Compose Cleanly (Priority Tiering):**
   - **Tier 0 — Hard Overrides (`L0`):** Compliance blocklists (OFAC, confirmed stolen DPAN), cryptographic failures (invalid EMV cryptogram or replayed `ATC`), and emergency kill-rules immediately short-circuit to `DECLINE` without waiting for ML.
   - **Tier 1 — Real-Time ML Ensemble:** Combines a fast **LightGBM / XGBoost GBDT** (compiled via Treelite/C++ native library with SIMD, scoring 800 trees over 250 features in `~3.5ms` on CPU) with **pre-computed 64-dim GNN embeddings** (capturing multi-hop fraud rings) and a lightweight **Sequence/Transformer card-history encoder** (running in ONNX Runtime if within remaining budget, else skipped cleanly).
   - **Tier 2 — Policy Arbitrator & Risk-Adjusted Thresholds:** Rather than a static score cutoff (`score > 0.8`), thresholds optimize **expected dollar loss vs. customer LTV**:
     - `Expected_Fraud_Loss = P(fraud) * amount * (1 + chargeback_fee_ratio)`
     - `Expected_False_Decline_Cost = (1 - P(fraud)) * amount * margin * churn_multiplier`
     - Low-risk (`< 0.15`) -> `APPROVE`; Gray zone (`0.15–0.75`, especially regulated EU PSD2 SCA) -> `CHALLENGE_3DS / Biometric`; High-risk (`> 0.75`) -> `DECLINE`.
   - **Explainability in `< 1ms`:** Use fast **TreeSHAP (path-dependent)** on the top 3 contributing tree splits plus triggered rule IDs to emit human-readable reason codes (`VEL_CARD_1H_SPIKE`, `GNN_RING_PROXIMITY_HIGH`) required by US Regulation B / ECOA adverse-action laws.

---

### Deep Dive 2: Sub-10ms Streaming Velocity Features & Eliminating Training-Serving Skew

#### The Bottleneck & Failure Scenario
Fraud is inherently temporal and bursts rapidly: a card-testing script probes 40 `$1` transactions across random merchants in 90 seconds to verify stolen CVVs before buying `$3,000` MacBooks. Three subtle engineering failures break naive feature pipelines:
1. **Training-Serving Skew:** Data scientists write Spark/Python SQL offline (`COUNT(*) OVER 1 HOUR`) while backend engineers code Flink/Redis approximations online. Tiny mismatches (inclusive vs. exclusive boundaries, currency conversion rounding, null defaults `0` vs `NaN`) cause a model with 0.96 offline AUC to plummet to 0.78 in production.
2. **Stale-Zero Poisoning:** If Flink lags by 10 minutes during a traffic spike, Redis returns `0` for `tx_count_5m`. The ML model interprets `0` as "calm, safe user" instead of "missing data," blindly approving an ongoing card-testing flood!
3. **Hot-Key Meltdown:** Partitioning velocity counters by `merchant_id` or `ip_address` melts a single Redis/Aerospike shard when Uber, Apple App Store, or a carrier-grade NAT IP pushes 25,000 TPS to one key.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct OLTP Queries (`SELECT COUNT(*)`)** | Exact consistency. | `200ms–2s` latency; collapses at 5K TPS; locks transactional DB. | Never for real-time fraud. |
| **B. Batch Feature Store (Hourly Spark -> Redis)** | Simple infra; easy offline parity. | Blind to 90-second card-testing bursts and rapid ATO attacks. | Slow-moving user profile features (30d/90d history) only. |
| **C. Recompute Offline Features from Raw Logs** | No extra inline logging storage. | Chronic training-serving skew between Spark SQL and Flink streaming logic. | Prototype ML pipelines. |
| **D. Flink Streaming + Online KV (Aerospike/Redis) + Inference-Time Feature Logging ("Log-and-Wait")** | `< 6ms` inline reads; `< 500ms` velocity freshness; **zero training-serving skew** for live features; bounded memory via ring buckets & HLL. | Requires ~16 TB/day snapshot logging to S3 Iceberg and careful backfill tooling when inventing *brand-new* features. | **Chosen Approach** (Industry gold standard at Stripe/Uber/Apple). |

#### Concrete Mechanics
1. **Bounded-Memory Sliding Windows & Probabilistic Sketches:**
   - For exact short windows (`1m`, `5m`, `1h`), store a fixed **60-slot ring buffer** per entity key (`slot = epoch_min % 60`) containing `(epoch_min, count, amount_sum)`. On read, the Decision Engine sums only slots where `now_min - slot.epoch_min < W`, giving exact 1-minute granularity with `O(1)` fixed storage and zero list-trimming overhead.
   - For high-cardinality distinct counts (`distinct_cards_per_device_24h`, `distinct_merchants_per_card_1h`), store compact **HyperLogLog (HLL)** registers (`~1.5 KB` for `< 2%` error) and merge bucket HLLs on read.
2. **Hot-Key Mitigation for Mega-Merchants & Shared NAT IPs:**
   - For known high-TPS keys (`merchant_id` in top-1000 allowlist or carrier NAT IPs), **salt writes across `N=16` shards** (`m:{merchant_id}:#0..15`) in Flink and run a lightweight background aggregator every 1 second that rolls up the 16 buckets into a **locally replicated L1 in-memory cache** inside every Decision Engine pod—zero hot-shard reads on the critical path!
3. **Eliminating Training-Serving Skew ("Log-and-Wait" + Shared Feature DSL):**
   - **Rule #1 (Served Feature Logging):** At inference time `T0`, the Decision Engine logs the *exact* `feature_snapshot` map that the model actually saw into `risk.decisions -> S3 Iceberg`. When ground-truth labels arrive 30–90 days later, training pipelines join labels directly onto those immutable `T0` snapshots—making **training-serving skew mathematically impossible** for existing features.
   - **Rule #2 (Shared DSL for Brand-New Features):** When adding a brand-new feature requiring historical backfill before live data exists, define it once in a **Declarative Feature Registry** (e.g., Feast/Tecton/Chronon-style DSL) that compiles to both Flink (online) and Spark point-in-time joins (offline), and validate parity automatically via a shadow comparison job (`|online - offline| < 0.1%`).
   - **Freshness Bitmask (Fixing Stale-Zero Poisoning):** Flink stamps `updated_at_ms` on every key and publishes a global watermark heartbeat. If a feature bucket is missing or Flink lag exceeds `10s`, the Decision Engine passes `NaN` (not `0`!) to LightGBM—which natively routes missing values along learned default split branches—and sets the `feature_fresh_mask` bit so fallback policies engage cleanly.

```text
[Online Scoring Engine (T0)] ---Multi-Get---> [Aerospike/Redis]
         |                                           ^
         | (1) Log EXACT feature_snapshot            | (2) Flink updates
         |     used at T0 (Zero Skew!)               |     < 500ms
         v                                           |
[Kafka: risk.decisions] --------------------> [Apache Flink]
         |                                    (Ring Buckets + HLL)
         v
[S3 Iceberg: Feature Snapshots @ T0]
         |
         +---(Left Join at T+30..90d)---> [TC40/SAFE Fraud Labels]
         |
         v
[Point-in-Time Exact Training Dataset] ---> [GBDT / GNN Retraining]
```

---

### Deep Dive 3: Privacy-Preserving Device Signals, Tokenization & Entity Graph (Apple Pay Architecture)

#### The Bottleneck & Failure Scenario
Payment wallets like **Apple Pay** change the fraud landscape fundamentally—and introduce a fascinating privacy vs. security paradox:
- **Transaction Fraud Shifts Upstream to Provisioning:** Because Apple Pay stores a tokenized **DPAN (Device Primary Account Number)** inside the iPhone's hardware **Secure Element (SE)** and signs every tap with a dynamic cryptographic proof unlocked by Face ID / Touch ID, traditional card skimming and replay attacks drop by >80%. Consequently, attackers pivot to **Provisioning Fraud**: stealing a victim's card number via phishing, loading it onto a fraudster's burner iPhone, and social-engineering the SMS OTP to get a valid Apple Pay token.
- **Strict Privacy Boundary:** Apple explicitly promises not to track consumer purchases or store raw card numbers (`FPAN`). How can Apple help JPMorgan Chase or Goldman Sachs stop provisioning fraud *without* spying on user transactions or handing raw Apple ID PII to banks?
- **Organized Fraud Rings:** Even with strong tokens, professional syndicates operate farms of 200 devices rotating stolen cards across colluding merchants. Per-card velocity looks clean (`1 txn/card`), so only **graph-level linkage** reveals that 40 "clean" cards share the same device cluster, ASN subnet, or shipping address.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Centralized Raw PAN + Invasive Device Fingerprinting** | Maximum raw telemetry for bank models. | Massive PCI-DSS breach blast radius; violates Apple privacy guarantees and GDPR/CCPA data minimization. | Legacy CNP gateways (high regulatory risk). |
| **B. Hardware Tokenization Alone (No Risk Signals)** | Strong clone resistance at tap time. | Blind to provisioning fraud (burner phone + phished OTP) and coordinated fraud rings. | Incomplete defense. |
| **C. Hardware SE Tokenization (DPAN + Cryptogram) + Coarse Privacy-Preserving Risk Tiers + Asynchronous GNN Graph** | Zero raw PAN exposure; prevents replay/skimming; stops burner-device provisioning without leaking PII; catches multi-hop rings in `< 5ms` inline. | Complex 3-party coordination (Wallet <-> Token Service Provider <-> Issuer) and async graph infrastructure. | **Chosen Approach** (Apple Pay + Tier-1 Issuer architecture). |

#### Concrete Mechanics
1. **Two-Phase Defense (Provisioning vs. Transaction):**
   - **Phase A — Card Provisioning (Wallet <-> TSP <-> Issuer):** When a user adds a card to Apple Wallet, Apple does *not* send raw iCloud history, GPS tracks, or contact lists to the bank. Instead, Apple computes coarse, privacy-preserving **Risk Buckets & Reason Codes** on-device / on Apple's Tokenization Servers (e.g., `device_score: 1..5`, `account_tenure_bucket: >2yr`, `active_tokens_on_device: 2`, `location_match: APPROX_CITY`, `reason: DEVICE_PROVISIONING_VELOCITY_HIGH`) and passes only those anonymized signals to the Issuer via Visa/Mastercard Token Service Provider (TSP). The Issuer's Risk Engine routes the request onto three paths:
     - **Green Path (Low Risk):** Auto-provision DPAN into the Secure Element immediately.
     - **Yellow Path (Medium Risk):** Require **Step-Up ID&V** (issuer banking app biometric auth—preferred over phishable SMS OTP!).
     - **Red Path (High Risk):** Hard decline provisioning before a token is ever minted.
   - **Phase B — Transaction-Time Cryptographic Proof:** At checkout, the Secure Element generates a one-time **EMV Dynamic Cryptogram** using a hardware-bound session key over `(DPAN, ATC, amount, currency, unpredictable_number, CVM_result)`. The Risk Engine verifies:
     1. Cryptogram signature is valid (proves genuine hardware SE, not cloned software).
     2. **`ATC` (Application Transaction Counter)** is strictly greater than `last_atc` in Aerospike (mathematically blocks replay attacks!).
     3. **`CVM` (Cardholder Verification Method)** confirms local Face ID / Touch ID (`CDCVM`), dramatically lowering fraud prior probability.
2. **Pseudonymized Near-Real-Time Entity Graph (Catching Fraud Rings in `< 5ms`):**
   - Never run live multi-hop graph traversals (`MATCH (c)-[*1..3]-(f)`) on the 50ms critical path—unbounded traversals explode on hub nodes (like Starbucks Wi-Fi IP or a major merchant).
   - Instead, ingest **salted HMAC-SHA256 entity hashes** (`dpan_hash`, `device_hash`, `shipping_addr_hash`, `email_domain_hash`, `ip_subnet`) asynchronously into a **Graph Store** with **hub-degree pruning** (ignore edges on nodes with degree `> 10,000` like public airport Wi-Fi).
   - Run incremental **GraphSAGE / Heterogeneous GNN** every 3–5 minutes on recently touched subgraphs to propagate fraud-label proximity up to 3 hops, writing compact **64-dim `float16` embeddings + `hop1_fraud_neighbor_count`** back into Aerospike. Inline scoring simply reads the pre-computed vector in `< 2ms`!

```text
 [iPhone Secure Element] --(DPAN + Dynamic Cryptogram + ATC + FaceID CVM)-->
          |                                           [Payment Network/TSP]
          | (Coarse Privacy-Preserving Telemetry:                    |
          |  score 1..5, tenure bucket, NO raw PII)                  v
          +-------------------------------------------> [Issuer Risk Engine]
                                                             |
        +----------------------------------------------------+
        | Inline (< 6ms)                                     | Async (Kafka)
        v                                                    v
 [Aerospike KV]                                    [Entity Graph + GNN]
  - Verify ATC > last_atc                           (Hashed Device <-> DPAN
  - Read pre-computed 64-dim                         <-> Addr; prune hubs;
    GNN fraud-ring embedding                         refresh emb every 3m)
```

---

### Deep Dive 4: Delayed Chargeback Labels (30–90 Days), Selection Bias & Concept Drift

#### The Bottleneck & Failure Scenario
Payment fraud ML violates almost every textbook supervised-learning assumption:
1. **Extreme Class Imbalance & Delayed Truth:** True fraud is `< 0.1%` of volume, and cardholders often don't notice a fraudulent charge until their monthly statement arrives, then take weeks to dispute it. Visa **TC40** and Mastercard **SAFE** fraud feeds trickle in **30 to 90 days after the transaction**. If you train today on last week's transactions assuming "no chargeback yet = clean," you mislabel thousands of unmatured frauds as legitimate—teaching the model to approve fraud! Conversely, waiting a full 90 days before training leaves your model blind to attacks that started last month.
2. **Selection Bias (The Reject Inference Trap):** Every transaction your current model `Declines` never settles—so it can *never* produce a chargeback. If you train the next model only on approved transactions, it suffers **covariate shift**: it has no feedback on whether the high-score region it blocks is 95% fraud or 50% false declines!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Train Only on 90-Day Matured Data** | Cleanest ground-truth labels. | 3-month blind spot; completely misses seasonal and novel attack vectors. | Baseline long-term benchmark only. |
| **B. Treat All Recent Unreported Txns as Legitimate** | Fresh data up to yesterday. | Severe label noise (unmatured frauds labeled `0`); degrades recall dramatically. | Never in production fraud ML. |
| **C. Multi-Horizon Maturity Windowing + Fast Proxy Labels + Controlled Counterfactual Exploration** | Captures fresh attacks within 24–48h while staying statistically unbiased; directly measures true False Positive Rate. | Requires careful risk-capped exploration budgets and sample weighting in the training pipeline. | **Chosen Approach** (Stripe / Amazon / Goldman Sachs). |

#### Concrete Mechanics
1. **Multi-Tier Label Ingestion & Maturity Weighting:**
   - **Fast Proxy Labels (`T+0` to `T+48h`):** Ingest **3DS2 / OTP abandonment & failure** signals, **issuer real-time fraud alerts** (Ethoca / Verifi RDR), customer "Not Me" push-notification taps, and human **Ops Case Review** verdicts. These catch ~55–65% of fraud within 48 hours.
   - **Mature Ground Truth (`T+30d` to `T+90d`):** Ingest Visa TC40 / Mastercard SAFE / Amex fraud advisories and chargebacks.
   - **Survival / Right-Censoring Adjustment:** In training, a positive fraud label is included immediately the day it arrives (`weight = 1.0`). Unreported transactions younger than 45 days are **not** blindly marked negative; they are either **excluded from negatives** (for the primary mature model) or weighted by their empirical **maturity curve** `P(reported_by_day_d | fraud)` via positive-unlabeled (PU) / inverse-probability weighting in a fast-adapting **Short-Horizon Model** ensemble member.
2. **Controlled Counterfactual Exploration (Solving Reject Inference):**
   - On a tightly bounded slice of borderline gray-zone transactions (e.g., `risk_score in [0.65, 0.78]`, `amount < $75`, non-sanctioned, capped at `$5K/day` max exposure), run an **epsilon-greedy / contextual bandit holdout** (0.5–1% randomized allow or challenge-only) tagged with its propensity score `p_explore`.
   - When those transactions mature, **Inverse Propensity Scoring (IPS)** estimates true Precision/Recall and False Positive cost in the blocked region without relying on guesswork.
3. **Automated Concept Drift Detection:**
   - Continuously compute **Population Stability Index (PSI)** across top 30 features and output score deciles every 15 minutes in ClickHouse. If `PSI > 0.25` (e.g., a sudden surge in new device fingerprints or a BIN attack), trigger an automated Ops alert and fast-track a Challenger retrain.

```text
 T=0 (Auth)        T+2h..48h (Fast Signals)       T+30..90d (Mature Truth)
     |                        |                              |
     v                        v                              v
[Decision +  ]     [3DS Fail / "Not Me" Push /]    [Visa TC40 / MC SAFE /]
[Feature Snap]     [Ethoca / Ops Case Review  ]    [Bank Chargebacks     ]
     |                        |                              |
     +------------+-----------+------------------------------+
                  v
   [Label Maturity Engine]
    - Positives: ingest immediately (weight=1.0)
    - Unmatured Negatives (<45d): PU-weighted / censored
    - Borderline 0.5% Holdout: IPS counterfactual debiasing
                  |
                  v
   [Ensemble Retrain: Mature GBDT + Fast-Adapting 7d Model]
```

---

### Deep Dive 5: Safe Rule & Model Rollout (Shadow Mode, Hot-Reload & Blast-Radius Guardrails)

#### The Bottleneck & Failure Scenario
Risk engineering operates under a terrifying asymmetry:
- **Speed Requirement:** At 2:00 AM, a fraud syndicate discovers an exploit on a specific virtual card BIN and begins draining `$10,000/minute`. Analysts cannot wait 45 minutes for a Git PR, Docker build, and Kubernetes rolling deploy—they need a rule live globally in **< 60 seconds**.
- **Blast-Radius Terror:** In 2021–2025, multiple major FinTech outages were caused by a single unvalidated fraud rule (e.g., writing `amount > 50` instead of `amount > 5000` minor units, or forgetting a null check on an optional header) that suddenly declined **35% of legitimate global payments**, causing millions in lost sales within minutes.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Hardcoded Rules in App Code (CI/CD Deploy)** | Full unit test & code review safety. | 30–60 min deploy lag during live fraud attacks; ties risk ops to engineering release trains. | Core static compliance logic only. |
| **B. Direct Live Rule Editing in DB** | Instant 5-second updates. | One typo nukes global checkout conversion; zero visibility into false-positive impact before firing. | Dangerous—never allow unguarded live edits. |
| **C. Versioned Sandboxed DSL + Historical Replay + Live Shadow Mode + Automated Kill-Switch Guardrails** | `< 30s` global hot-reload; exact dollar impact preview before live traffic; automatic sub-minute rollback on decline spikes. | Requires building a Rule Compiler, Replay cluster, and Shadow execution harness. | **Chosen Approach** (Stripe Radar / Apple / Amazon). |

#### Concrete Mechanics
1. **Sandboxed Rule DSL & Hot-Reload Push (`< 5s` Global Propagation):**
   - Analysts author rules in a strongly typed, non-Turing-complete DSL (e.g., **CEL — Common Expression Language**—no infinite loops, deterministic `O(1)` memory, static type-checked against the Feature Registry so `amount_minor` is explicitly typed as `USD_CENTS`).
   - On publish, the Control Plane compiles the ruleset into an immutable versioned **AST/bytecode bundle**, signs it cryptographically, writes to object storage/etcd, and pushes a version notification via Kafka/gRPC stream. Scoring pods swap the immutable ruleset pointer atomically in RAM (`std::atomic` / RCU) with **zero request drops or restarts**.
2. **Mandatory 3-Stage Promotion Pipeline:**
   - **Stage 1 — Instant Historical Backtest (`< 30s`):** Before a rule or challenger model can even enter Shadow Mode, a ClickHouse/Spark replay job executes it against the **last 7 days of logged `feature_snapshot`s**, outputting a mandatory Impact Card: *"Would have blocked `$142K` of known fraud (`+4.2%` recall) and falsely declined `$18K` of clean volume (`+0.03%` false positive rate)."*
   - **Stage 2 — Live Shadow / Dark-Launch Mode:** The new rule or Challenger ML model runs in parallel on live traffic (budget-capped asynchronously after the primary response or within spare CPU headroom). Its verdict is written to `shadow_results` in Kafka **without affecting customers**, verifying real-world latency (`p99 < 5ms`), null-handling, and live hit rate against production feature distributions.
   - **Stage 3 — Progressive Canary + Automated Circuit-Breaker Rollback:** Promote `1% -> 10% -> 50% -> 100%` (using deterministic hash of `dpan_hash` so a single user gets consistent decisions). An independent **Rollout Watchdog** monitors 60-second sliding metrics: if global `decline_rate` jumps `> +1.5%` above the seasonal forecast, or `p99 latency > 80ms`, it **auto-reverts** the pointer to `ruleset_version - 1` within `< 15 seconds`—no human wakeup required.
   - *(Emergency Fast-Track: For active P0 attacks, dual-key RBAC approval allows skipping 24h shadow directly to `10% -> 100%` canary, while keeping Historical Backtest and Automated Kill-Switch strictly non-bypassable.)*

```text
[Analyst / ML Scientist]
          | (CEL DSL Rule or ONNX Challenger Bundle)
          v
 [1. Static Type Check + 7d Historical Backtest (< 30s)]
          |  (Must pass Max False-Decline $ Gate)
          v
 [2. Live Shadow / Dark-Launch (100% traffic, 0% impact)]
          |  (Verify p99 latency, null safety, live hit rate)
          v
 [3. Progressive Canary: 1% -> 10% -> 100% (Atomic Hot-Swap)]
          |
          +----[Watchdog: Decline Delta > 1.5% OR p99 > 80ms?]
                           |
                           +--(YES)--> [Auto-Rollback to v-1 in <15s!]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### The Crucial Risk Question: Fail-Open vs. Fail-Closed?
In an interview, **never** give a blanket "always fail-open" or "always fail-closed" answer. Payment fraud is an **expected-value optimization problem**, so degradation must be **Risk-Tiered by Channel, Auth Strength, and Reversibility**:

| Traffic Segment | Degraded / Outage Posture | Why |
| :--- | :--- | :--- |
| **Apple Pay NFC / Biometric CVM `< $250` or Trusted Recurring** | **Fail-Open (Approve + Async Review)** | Baseline fraud rate is `< 0.01%`; declining legitimate shoppers at a grocery store causes massive LTV damage and brand outrage far exceeding expected fraud loss. |
| **E-Commerce CNP `$100–$1,000` or Unrecognized Device** | **Fail-Step-Up (`CHALLENGE_3DS` / OTP)** | Offloads verification to cardholder authentication rather than blind approval or harsh hard decline. |
| **High-Value Wires, Instant P2P, Crypto, Gift Cards (`> $1,000`)** | **Fail-Closed (Decline / Hold for Manual Review)** | Irreversible rails with high attack density; a 5-minute fail-open window on instant wires lets organized attackers drain millions instantaneously. |

### Failure Scenarios & Graceful Degradation Ladder
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Online Feature Store (Aerospike/Redis) Timeout (`> 15ms`) or Partition Loss** | Inline scoring hangs past 80ms; checkout timeouts spike globally. | **Circuit Breaker** trips immediately. Scoring engine degrades from **Full GBDT (250 features)** -> **Stateless Fallback GBDT** (trained strictly on in-request payload: amount, MCC, geo, EMV cryptogram, device attestation) + **L0 Local Rules**, tagging `is_fallback = true` for async post-auth monitoring. |
| **Flink Velocity Pipeline Lag (`> 10s`)** | Velocity counters read stale/zero, missing card-testing bursts. | Heartbeat monitor flags `VEL_STALE` in `feature_fresh_mask`. Decision Engine passes `NaN` for velocity features (never `0`!), automatically tightens **Stateless Fallback** thresholds on high-risk MCCs (digital goods/gift cards), and triggers in-memory per-pod local rate counters for coarse burst protection. |
| **ML Inference Crash / Bad ONNX Artifact** | Scoring pods crash-loop or emit `NaN` scores. | Score validator rejects out-of-range/`NaN` outputs, falls back instantly to **Champion v-1 Model** in memory (always keep previous model warm!) or **Deterministic Rules + Risk-Tiered Fallback**. |
| **Kafka Audit Bus Outage** | Decision logging blocks inline threads, cascading to total payment outage. | **Strict Bulkhead:** Inline threads write to a bounded non-blocking in-memory ring buffer -> local NVMe disk spool (WAL) if Kafka is unreachable. Inline scoring **never blocks** on Kafka; background shipper drains the disk spool once Kafka recovers (maintaining zero audit loss for up to 4 hours of outage). |
| **Full Regional Outage (e.g., `us-east-1` Down)** | Regional merchants/issuers lose risk scoring. | **Multi-Region Active-Active** deployment (`us-east`, `us-west`, `eu-central`). Global Anycast/DNS shifts gRPC traffic in `< 15s`. Aerospike Cross-Datacenter Replication (XDR) asynchronously replicates hot velocity & blocklist state (`RPO ~1–2s`) so fraudsters cannot bypass velocity limits by hopping regions. |

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Latency & Availability:* Inline `p50 / p95 / p99` latency by stage (Feature Fetch vs. Rules vs. ML), timeout/fallback rate (`< 0.05%`), and gRPC error rate.
  - *Risk Health:* Live **Decline Rate** & **Challenge Rate** segmented by channel (`APPLE_PAY_NFC` vs `CNP`), BIN, and top merchants (alert on `> 3σ` deviation), **Feature Staleness Lag**, and **PSI Drift Score**.
  - *Delayed Business KPIs:* True **Fraud Basis Points (bps)** (target `< 5 bps` overall, `< 1 bps` Apple Pay), **False Positive Ratio** (estimated via 0.5% counterfactual holdout + customer support unblock calls), and **3DS2 Challenge Completion Rate**.
- **Security & Regulatory Compliance:**
  - **PCI-DSS Scope Isolation:** Raw PANs are tokenized into vaulted `dpan_hash` / `fpan_vault_id` at the Payment Gateway edge using rotated HSM-backed HMAC salts; the Risk Platform never sees, logs, or caches raw card numbers or CVVs.
  - **GDPR & Right to Erasure:** Entity graphs and ClickHouse logs store pseudonymous salted hashes; deleting a user's salt/mapping key cryptographically shreds linkability while preserving anonymized aggregate ML statistics.
  - **Fair Lending & Explainability (ECOA / Reg B / EU AI Act):** Protected demographic attributes (race, gender, zip-code proxies) are strictly banned from the Feature Registry and audited via fairness checks before model promotion; every decline records immutable human-readable reason codes.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A smart fraudster launches a distributed card-testing attack using 50,000 rotating residential proxy IPs and 10,000 stolen cards—1 attempt per IP and 1 attempt per card. Your per-card and per-IP velocity counters all read `1`. How do you catch them?**
> Pivoting entity granularity defeats distributed low-and-slow probes. Instead of relying solely on `(card)` and `(IP)` counters, Flink also aggregates **merchant-level and BIN-level anomaly velocities** (`declined_auth_rate_by_merchant_1m`, `distinct_cards_per_merchant_amount_bucket_5m`, `card_bin_prefix_6_velocity_1m`) plus **TLS/JA3 & HTTP/2 client fingerprint clusters**. Even when 10,000 different cards and IPs hit a merchant for `$1.00`, the merchant's 1-minute `$1` decline rate and shared TLS fingerprint spike 50x above baseline—triggering an immediate automated merchant/BIN velocity rule and ML anomaly score.

**Q2: How do you prevent a network timeout retry from the Payment Gateway from double-incrementing your velocity counters and falsely triggering a velocity decline?**
> Every `EvaluateTransaction` call carries a deterministic **`request_id`** derived from the ISO 8583 authorization trace (`auth:{network_stan}:{dpan_hash}`). The Decision Engine caches `(request_id -> EvaluateResponse)` in a fast TTL store (5 minutes). On retry, it returns the exact cached verdict immediately without re-emitting a new `risk.decisions` event. Downstream in Flink, stateful deduplication keyed by `request_id` over a rolling window guarantees every authorization increments sliding counters **exactly once**.

**Q3: Why not deploy a large LLM or deep Transformer directly on the 50ms inline authorization path?**
> Three reasons: **tail latency**, **tabular dominance**, and **explainability**. First, LLM/large-Transformer inference introduces high GPU queueing jitter (`50–300ms` p99) and massive compute cost at 200K TPS. Second, on structured tabular + streaming velocity features, **GBDTs (LightGBM/XGBoost)** consistently match or outperform deep models while running in `< 4ms` on CPU with native `NaN` handling. Where deep models *do* shine—raw transaction sequences, merchant text descriptions, and multi-hop graphs—we run them **asynchronously** to produce compact embeddings (`float16[64]`) fed as input features into the inline GBDT.

**Q4: How do you handle "Friendly Fraud" (a legitimate customer buys an iPhone on their own device with Face ID, receives it, and falsely claims a chargeback)?**
> Friendly fraud looks identical to a legitimate purchase at `T=0`, so training your primary unauthorized-fraud model on friendly-fraud chargebacks poisons it into declining genuine Face ID users! We explicitly **separate label taxonomies** (`UNAUTHORIZED_FRAUD` vs `FIRST_PARTY_FRIENDLY_FRAUD`) using dispute reason codes + cryptographic CVM proof (`FaceID + matching device + historical delivery address`). First-party abuse is handled by a separate **Account Abuse / Dispute Propensity** feature (`prior_disputes_per_account_1yr`) and automated **Representment Evidence** generation (submitting the EMV cryptogram + CVM proof to win the chargeback) rather than corrupting the core unauthorized-fraud model.

**Q5: What happens when a brand-new merchant or brand-new user with zero transaction history makes a `$1,500` purchase (the Cold-Start Problem)?**
> Relying on user history alone fails on first-time buyers. For cold-start entities, the model leans heavily on **external & structural signals**: hardware device attestation (`device_tenure_bucket`, Apple Pay SE cryptogram + biometric CVM), **BIN metadata** (prepaid anonymous card vs. high-tier bank credit card), **email/IP reputation** (disposable domain, datacenter ASN vs. residential ISP), **1-hop graph proximity** (is this "new" user sharing a device or address with a previously banned account?), and **progressive step-up** (challenge with 3DS2 on the first high-value purchase to establish a trusted baseline).

**Q6: How do you guarantee cross-region consistency if a fraudster uses a cloned card in New York (`us-east`) and 3 seconds later in Frankfurt (`eu-central`)—an "impossible travel" attack?**
> Because our `50ms` inline budget forbids synchronous cross-ocean consensus (which costs `80–120ms` RTT), we use **Asynchronous Active-Active Replication (Aerospike XDR / Kafka MirrorMaker)** across regions with ~1–2 second replication lag. Three seconds later in Frankfurt, `last_geo_hash` and `last_atc` from New York have already replicated into `eu-central`'s local Aerospike cluster—immediately computing `geo_speed_kmh > 1000 km/h` and tripping the impossible-travel rule! For ultra-high-value irreversible rails (`> $10K` wires), we route deterministically to a single **home-region shard** per account (`hash(account_id) -> home_region`) to enforce strict zero-lag linearizability.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Inline Scoring Path** (`< 50ms` p95 gRPC), **Streaming Feature/Graph Plane** (Flink + Aerospike `< 500ms`), and **Offline Label/Rollout Plane** (S3 Iceberg + ClickHouse). |
| **Latency Budget (`< 50ms`)** | TLS/Auth (`3ms`) -> L0 Local Blocklist (`1ms`) -> Parallel Multi-Get 6 Entity Keys (`7ms`, 15ms timeout) -> In-Process Rules + Compiled GBDT + GNN Emb (`8ms`) -> Async Ring-Buffer Emit (`0.5ms`). |
| **Dual-Layer Decisioning** | **Deterministic CEL Rules** (2-min zero-day attack patch + compliance) + **Calibrated GBDT (LightGBM/Treelite)** consuming **pre-computed GNN fraud-ring embeddings** + **TreeSHAP** reason codes. |
| **Streaming Features & Skew** | Flink updates **fixed time-bucket ring buffers** + **HyperLogLog** sketches in Aerospike; hot keys salted + L1 cached; **Log-and-Wait exact `T0` feature snapshots** to Iceberg eliminate training-serving skew; `NaN` + freshness bitmask prevents stale-zero poisoning. |
| **Apple Pay & Privacy** | **Hardware Secure Element DPAN + Dynamic EMV Cryptogram + monotonic `ATC` + Face ID CVM** prevents cloning/replay; coarse privacy-preserving risk buckets guard **Provisioning (Green/Yellow/Red)** without exposing raw PII/PANs. |
| **Delayed Labels (30–90d)** | Combine fast proxy signals (`T+2h` 3DS/Ethoca/Ops) with mature **TC40/SAFE** chargebacks (`T+30–90d`) using PU/maturity weighting + **0.5% risk-capped counterfactual exploration** to fix selection bias. |
| **Safe Rollout** | Versioned CEL DSL + ONNX bundles: **7d Historical Backtest** -> **Live Shadow Mode** -> **Canary Hot-Swap (`< 5s`)** + **Automated Watchdog Rollback** (`< 15s` if decline rate spikes `> 1.5%`). |
| **Failure Posture** | **Never blanket fail-open/closed:** Risk-tiered fallback (**Fail-Open** on low-value biometric NFC, **Fail-Step-Up 3DS2** on mid CNP, **Fail-Closed** on high-value irreversible wires) + **Stateless Fallback GBDT** on Feature Store timeout. |
