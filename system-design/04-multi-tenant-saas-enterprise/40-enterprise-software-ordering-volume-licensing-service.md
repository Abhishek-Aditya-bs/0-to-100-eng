# Design an Enterprise Software Ordering & Volume Licensing Provisioning Service

> **Target Context:** Enterprise SaaS Commerce (Microsoft 365, Adobe Creative Cloud, Salesforce)

---

## 1. Problem Overview & Core Architectural Tension

An Enterprise Software Ordering & Volume Licensing Provisioning Service is the commercial and technical backbone behind platforms like **Microsoft 365 (EA/CSP)**, **Adobe Creative Cloud (VIP/ETLA)**, and **Salesforce Enterprise**. It converts complex multi-tier B2B software orders—quotes, Purchase Orders (POs), distributor/reseller margins, and multi-year Enterprise Agreements—into minted tenant **entitlement pools**, assigns hundreds of thousands of named or floating seats to employees, provisions downstream SaaS workspaces, and issues cryptographically verifiable online/offline license tokens to endpoints.

Three core architectural tensions make this system fundamentally harder than consumer checkout or simple feature-flagging:

1. **Multi-Party B2B Commerce Integrity vs. Heterogeneous Downstream Provisioning:** An enterprise order traverses credit checks, two-tier distributor/reseller validation, ERP invoicing, SKU bundle explosion, and 15+ downstream SaaS provisioning APIs (Exchange, Teams, Photoshop, Acrobat, CRM). Because external ERPs and SaaS apps fail independently and return ambiguous timeouts, naive synchronous orchestration leaves customers paying for unprovisioned "ghost seats" or consuming unbilled software.
2. **Strict Seat Pool Accounting vs. 50K-User Directory Sync Bursts:** When a Fortune-500 IT admin maps a 50,000-employee Entra ID or Okta group to `Microsoft_365_E5`, SCIM sync fires a sudden concurrency storm against a single tenant's seat pool. Updating a single pool counter row causes catastrophic database lock contention; relaxing locks risks illegal over-allocation on hard-capped pools.
3. **Instant Security Revocation vs. Offline / Air-Gapped Execution:** Desktop suites (Photoshop, Office LTSC, AutoCAD) must continue operating on flights or air-gapped networks for 30–90 days using cryptographically signed local licenses—yet security teams demand immediate seat reclamation and license revocation when an employee is terminated or a laptop is stolen.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Tier Quote-to-Order & Channel Commerce:** Support direct enterprise orders and 2-tier channel flows (`Enterprise -> Reseller -> Distributor -> Vendor`) with Purchase Orders, partner authorization checks, volume discount tiers, and ERP credit-limit validation.
2. **Order-to-Provisioning Saga & Entitlement Minting:** Explode commercial SKU bundles (e.g., `M365_E5` -> 18 sub-services) into tenant **Entitlement Pools** and orchestrate idempotent provisioning across downstream SaaS applications.
3. **Seat Pool Accounting & Bulk Directory Sync:** Assign, transfer, and revoke named-user seats individually or in 50K-user SCIM 2.0 / Active Directory group sync batches without over-allocating hard-capped pools.
4. **Floating / Concurrent License Leasing:** Support shared concurrent seat pools (e.g., 500 floating licenses shared by 3,000 shift/VDI workers) with dynamic check-out, periodic heartbeats, and automatic reclamation on client crash.
5. **Cryptographic Online & Offline License Issuance:** Issue hardware-bound, asymmetrically signed license tokens (JWT / X.509 certificates) with configurable offline grace periods and near-instant revocation lists.
6. **Co-Terming & Annual Enterprise True-Up:** Automatically align mid-year add-on orders to a master Enterprise Agreement anniversary date (co-terming with day-level proration), track controlled mid-year over-deployment high-water marks, and generate auditable annual **True-Up** reconciliation orders.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **500M+ active licensed seats** across **2M+ enterprise tenants** (10 to 500K seats each) and **100K+ resellers/distributors**. |
| **Correctness** | **Zero duplicate seat minting** (idempotent sagas); **strict zero over-allocation** on hard-cap pools; exact high-water-mark tracking on EA burst pools. |
| **Consistency Model** | **Strong ACID consistency** for orders, entitlement pools, and seat assignments; **eventual consistency (`< 30s` SLA)** for downstream SaaS provisioning and CRL revocation fan-out. |
| **Availability** | **99.99%** for License Verification, Token Refresh, and Floating Lease APIs; **99.95%** for Ordering & Admin APIs; offline apps survive 100% network outage up to grace window. |
| **Latency** | Online token refresh / lease heartbeat: `< 20ms` p99; single seat assignment: `< 100ms` p99; 50K-user SCIM sync: `< 60s` end-to-end; post-approval entitlement minting: `< 5s` p99. |
| **Security & Compliance** | FIPS 140-3 HSM-backed signing keys (never exported); mTLS partner APIs; **SOX / SOC 2 Type II** immutable entitlement & audit trail (**7-year retention**, RPO = 0). |

### Out of Scope
- Payment gateway card acquiring, consumer credit-card dunning, and bank settlement rails (handled by the adjacent Billing/Payments platform).
- Implementing the internal business logic of downstream SaaS apps (Exchange, Photoshop, Salesforce CRM—we invoke their Provisioning Adapters).
- Operating a full Identity Provider (IdP) like Okta or Microsoft Entra ID (we consume SCIM 2.0 / Graph directory sync events and OIDC identity tokens).

---

## 3. Back-of-the-Envelope Estimations

Model a **Microsoft 365 / Adobe Creative Cloud** global licensing platform: **500M licensed seats**, **2M enterprise tenants**, **100K channel partners**, and **50M active floating/VDI sessions**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Enterprise Orders (Avg)** | ~5M orders/mo (new, add-ons, renewals, true-ups) | **~2 TPS avg** |
| **Peak Orders (Quarter-End)** | Fiscal close (Mar 31, Jun 30, Dec 31): 250x avg | **~500 TPS peak** |
| **Seat Assignments / SCIM** | 20M mutations/day avg; Fortune-500 group sync burst | **~230 TPS avg / 50K ops/s burst** |
| **Token Refresh QPS** | 500M seats × 1 refresh per 4 hrs (3x Monday AM peak) | **~35K QPS avg / 105K peak** |
| **Floating Lease Heartbeats** | 50M concurrent sessions × 1 heartbeat / 60s (3x peak) | **~833K QPS avg / 2.5M peak** |
| **Entitlement Pools Storage** | 2M tenants × 10 SKUs avg × 1 KB | **~20 GB** (tiny, ultra-hot) |
| **Seat Assignments Storage** | 500M active seats × 500 B (+ 5-yr history) | **~250 GB active (~2.5 TB / 5 yr)** |
| **Device Activations Storage** | 500M seats × 2.5 devices avg × 600 B | **~750 GB** |
| **Orders & Channel Ledger** | 60M orders/yr × 4 KB × 7-yr SOX retention | **~1.7 TB** |
| **True-Up & Audit Telemetry** | 100B events/yr × 250 B (tiered to Parquet on S3) | **~25 TB/yr raw (~4 TB/yr Parquet)** |
| **Hot Edge & Lease RAM** | 50M leases (10 GB) + Pools (20 GB) + Delta CRLs | **~120 GB Redis / Edge RAM** |

### Architectural Implications
- **Hard Split Between Control Plane and License Data Plane:** At **2.6M combined peak QPS** (heartbeats + token refreshes), hitting the transactional order/entitlement database is impossible. Offline/online verification must rely on **stateless asymmetric cryptography (Ed25519/ECDSA) + Edge CDN Delta CRLs**, while floating seat leases live exclusively in **sharded Redis**.
- **Single-Row Seat Counters Collapse Under SCIM Storms:** A single PostgreSQL row locked via `UPDATE` tops out around ~500–1,000 TPS. A 50K-user SCIM burst against one Fortune-500 pool would stall for over a minute and cause lock timeouts. We must use **striped sub-pool buckets + sorted batch chunk reservations**.
- **250x Quarter-End Order Spikes Require Async Durable Sagas:** Enterprise software ordering is notoriously spiky—up to 40% of quarterly volume closes in the final 48 hours of a fiscal quarter, overloading partner credit systems and downstream SaaS tenant provisioners. Every order must execute as an **asynchronous, checkpointed Saga** with priority bulkheads and backpressure.

---

## 4. Core Entities & Data Model

Three invariants shape the schema: (1) **Tenant co-location**—every transactional table is sharded by `tenant_id` so pool accounting, seat assignment, and outbox emission stay inside a single-shard ACID transaction; (2) **SKU immutability**—orders pin an immutable `sku_bundle_version_id` so catalog changes never mutate historic entitlements; and (3) **Append-only auditability**—orders, entitlement grants, and True-Up snapshots are never deleted or overwritten.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Orders, Sagas, Entitlement Pools, Seat Assignments, Outbox** | **Sharded PostgreSQL** (sharded by `tenant_id`) | Single-shard ACID invariants (`assigned <= committed + burst`), `UNIQUE` idempotency keys, `SKIP LOCKED` worker claims, relational integrity for SOX audits. |
| **Floating License Leases & SCIM Batch Buffers** | **Redis Cluster** (sharded by `{tenant_id}:pool`) | Sub-5ms atomic Lua lease acquisition & TTL heartbeat expiry at 2.5M QPS without Postgres WAL amplification. |
| **Cryptographic Signing Keys** | **FIPS 140-3 HSM** (CloudHSM / Thales Luna) | Root and Intermediate private keys never leave tamper-resistant hardware; high-speed Ed25519/ECDSA signing. |
| **Revocation Lists (Delta CRLs) & Public JWKS** | **Object Store + Global CDN** (Cloudflare / Fastly) | Sub-20ms global edge reads for millions of desktop/SaaS endpoints with zero origin load. |
| **True-Up High-Water Marks & Audit Trail** | **Kafka + ClickHouse / S3 Iceberg** | Cheap immutable 7-year storage for daily seat snapshots, dispute evidence, and partner margin analytics. |

### Concrete Schema Outline (PostgreSQL, Sharded by `tenant_id`)

```sql
-- 1. Enterprise Agreements (Master Contract for Co-Terming & True-Up)
CREATE TABLE enterprise_agreements (
  tenant_id           UUID        NOT NULL, -- Shard Key
  agreement_id        UUID        NOT NULL,
  tier_level          VARCHAR(16) NOT NULL, -- SMB|VIP|EA_LEVEL_A..D
  anniversary_date    DATE        NOT NULL, -- Master co-term anchor
  term_end_date       DATE        NOT NULL,
  reseller_partner_id UUID,                 -- Direct if NULL
  distributor_id      UUID,                 -- 2-tier channel parent
  burst_policy        VARCHAR(16) NOT NULL, -- HARD_CAP | TRUE_UP_BURST
  burst_ceiling_pct   SMALLINT    NOT NULL DEFAULT 0, -- e.g. 20% over-deploy
  PRIMARY KEY (tenant_id, agreement_id)
);

-- 2. Commercial Orders & Saga State (Idempotent PO Ingestion)
CREATE TABLE orders (
  tenant_id           UUID        NOT NULL,
  order_id            UUID        NOT NULL,
  agreement_id        UUID        NOT NULL,
  po_number           VARCHAR(64) NOT NULL,
  order_type          VARCHAR(20) NOT NULL, -- NEW|ADDON_COTERM|RENEWAL|TRUE_UP
  reseller_partner_id UUID,
  distributor_id      UUID,
  saga_state          VARCHAR(32) NOT NULL, -- VALIDATING|CREDIT_OK|MINTED|PROVISIONED|FAILED
  total_minor         BIGINT      NOT NULL, -- Integer minor units (never float)
  currency_code       CHAR(3)     NOT NULL,
  idempotency_key     VARCHAR(128) NOT NULL,
  created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, order_id),
  UNIQUE (tenant_id, idempotency_key)
);

-- 3. Entitlement Pools (Logical Capacity per Tenant + SKU)
CREATE TABLE entitlement_pools (
  tenant_id             UUID        NOT NULL,
  pool_id               UUID        NOT NULL,
  agreement_id          UUID        NOT NULL,
  sku_bundle_version_id UUID        NOT NULL, -- Pinned immutable SKU definition
  license_model         VARCHAR(16) NOT NULL, -- NAMED_USER | FLOATING | DEVICE
  committed_seats       INT         NOT NULL CHECK (committed_seats >= 0),
  burst_limit_seats     INT         NOT NULL DEFAULT 0,
  status                VARCHAR(16) NOT NULL, -- ACTIVE | GRACE | SUSPENDED | EXPIRED
  expires_at            TIMESTAMPTZ NOT NULL, -- Co-termed to agreement
  revocation_epoch      BIGINT      NOT NULL DEFAULT 1,
  PRIMARY KEY (tenant_id, pool_id)
);

-- 4. Striped Seat Pool Buckets (Eliminates Hot-Row Contention on 50K Bursts)
CREATE TABLE seat_pool_buckets (
  tenant_id       UUID     NOT NULL,
  pool_id         UUID     NOT NULL,
  bucket_id       SMALLINT NOT NULL, -- 0..N-1 (N=1 for SMB, 32..64 for Fortune-500)
  allocated_cap   INT      NOT NULL CHECK (allocated_cap >= 0),
  assigned_count  INT      NOT NULL CHECK (assigned_count >= 0),
  PRIMARY KEY (tenant_id, pool_id, bucket_id),
  CHECK (assigned_count <= allocated_cap)
);

-- 5. Named-User Seat Assignments (Deterministic Mapping)
CREATE TABLE seat_assignments (
  tenant_id        UUID        NOT NULL,
  pool_id          UUID        NOT NULL,
  user_id          UUID        NOT NULL,
  bucket_id        SMALLINT    NOT NULL,
  source_group_id  UUID,                 -- Entra/Okta group (NULL if direct)
  status           VARCHAR(16) NOT NULL, -- ASSIGNED | PROVISIONING | REVOKED
  assigned_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  revoked_at       TIMESTAMPTZ,
  PRIMARY KEY (tenant_id, pool_id, user_id)
);

-- 6. Hardware-Bound Device Activations (Offline/Online Crypto Licensing)
CREATE TABLE device_activations (
  tenant_id         UUID        NOT NULL,
  activation_id     UUID        NOT NULL,
  pool_id           UUID        NOT NULL,
  user_id           UUID        NOT NULL,
  hw_fingerprint    CHAR(64)    NOT NULL, -- Salted SHA-256 of TPM/HW signals
  cert_serial       VARCHAR(64) NOT NULL UNIQUE,
  offline_exp_at    TIMESTAMPTZ NOT NULL,
  status            VARCHAR(16) NOT NULL, -- ACTIVE | REVOKED
  PRIMARY KEY (tenant_id, activation_id)
);

-- 7. Transactional Outbox (Same Shard & ACID Commit as Domain State)
CREATE TABLE outbox_events (
  event_id     UUID        PRIMARY KEY,
  tenant_id    UUID        NOT NULL,
  topic        VARCHAR(64) NOT NULL,
  payload      JSONB       NOT NULL,
  published_at TIMESTAMPTZ,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

---

## 5. API & System Interface Contract

All mutating endpoints enforce `Idempotency-Key`, tenant/partner mTLS or OAuth2 scopes, and cursor-based pagination for list queries.

### 1. Submit Enterprise Software Order (Direct or 2-Tier Channel)
```http
POST /v1/orders
Idempotency-Key: ord_dist_ingram_po99412
Authorization: Bearer <Partner_mTLS_JWT>
```
**Request:**
```json
{
  "tenant_id": "ten_acme_corp",
  "agreement_id": "agr_ea_2026_01",
  "quote_id": "qt_88412",
  "po_number": "PO-2026-88120",
  "order_type": "ADDON_COTERM",
  "channel": {
    "distributor_id": "dist_ingram_micro",
    "reseller_partner_id": "res_cdw_us"
  },
  "line_items": [
    { "sku_code": "M365_E5_ENT", "quantity": 5000, "license_model": "NAMED_USER" },
    { "sku_code": "ADOBE_CC_FLOAT", "quantity": 250, "license_model": "FLOATING" }
  ]
}
```
**Response (`202 Accepted`):**
```json
{
  "order_id": "ord_901283",
  "saga_state": "VALIDATING",
  "co_term_end_date": "2027-06-30",
  "prorated_days": 191,
  "status_url": "/v1/orders/ord_901283"
}
```

### 2. Bulk Seat Assignment / Revocation (SCIM 2.0 / AD Group Sync)
```http
POST /v1/tenants/{tenant_id}/seat-assignments:bulk
Idempotency-Key: scim_sync_grp44_seq912
```
**Request:**
```json
{
  "pool_id": "pool_m365_e5_01",
  "source_group_id": "entra_grp_engineering",
  "operations": [
    { "op": "ASSIGN", "user_id": "usr_10001" },
    { "op": "REVOKE", "user_id": "usr_10002" }
  ],
  "force_bulk_revoke": false
}
```
*Returns `202 Accepted` with `batch_id` for batches `> 500` users (or `200 OK` synchronously for small payloads), reporting per-user success/failure codes and remaining pool capacity.*

### 3. Floating License Lease Acquire & Heartbeat
```http
POST /v1/licensing/leases/acquire
```
**Request:**
```json
{
  "tenant_id": "ten_acme_corp",
  "pool_id": "pool_adobe_float_09",
  "user_id": "usr_4421",
  "device_id": "dev_mac_991a",
  "requested_ttl_sec": 180
}
```
**Response (`200 OK` or `409 Conflict` when pool exhausted):**
```json
{
  "lease_id": "ls_77a91c",
  "fencing_token": 489201,
  "expires_at": "2026-12-21T16:52:35Z",
  "heartbeat_interval_sec": 60,
  "signed_lease_jwt": "eyJhbGciOiJFZERTQSIsImtpZCI6ImtzLTIwMjYtMTIifQ..."
}
```

### 4. Cryptographic Device Activation (Online / Offline Token Issuance)
```http
POST /v1/licensing/activate
```
**Request:**
```json
{
  "tenant_id": "ten_acme_corp",
  "user_id": "usr_10001",
  "sku_code": "ADOBE_CC_ENT",
  "device_attestation": {
    "tpm_quote_b64": "MEUCIQDf...",
    "hw_signals_hash": "9f86d081884c7d659a2feaa0c55ad015...",
    "client_utc_ts": "2026-12-21T16:49:35Z"
  }
}
```
**Response (`200 OK`):** Returns an **Ed25519-signed License Token (JWT)** or **X.509 Attribute Certificate** containing `cert_serial`, `sku_features`, `hw_fingerprint`, `soft_exp` (`+4h`), `hard_exp` (`+30d` offline grace), and `crl_endpoint`.

### 5. Annual Enterprise True-Up Reconciliation Preview
```http
POST /v1/agreements/{agreement_id}/true-up:preview
```
**Response (`200 OK`):** Returns SKU-by-SKU `committed_seats`, `peak_hwm_seats`, `peak_hwm_date`, `true_up_delta_seats`, applicable volume-tier unit price, and a signed `reconciliation_hash` used to commit the binding True-Up order.

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into three isolated planes: the **Order & Channel Control Plane** (Saga Orchestrator + Sharded Postgres), the **Provisioning & Directory Sync Plane** (Kafka + Bulk Workers + SaaS Adapters), and the **Ultra-Low-Latency License Data Plane** (Redis Floating Leases + HSM/PKI Authority + Edge CDN CRLs).

```text
           +---------------------------------------------+
           | Edge API Gateway / Partner mTLS / AuthZ     |
           +-------+---------------+-------------+-------+
                   |               |             |
         +---------+               |             +--------------+
         v                         v                            v
+--------+---------+     +---------+--------+         +---------+--------+
| Order & Channel  |     | SCIM / Directory |         | License & Lease  |
| Service (CPQ/PO) |     | Sync Ingest API  |         | Edge Service     |
+--------+---------+     +---------+--------+         +---+----------+---+
         |                         |                      |          |
         v                         v                      v          v
+--------+---------+     +---------+--------+   +---------+--+ +-----+------+
| Order-to-Prov    |     | Kafka: scim.ops  |   | Redis      | | PKI / HSM  |
| Saga Orchestrator|     +---------+--------+   | Floating   | | Token      |
+---+----------+---+               |            | Lease Pool | | Signer     |
    |          |                   v            +------------+ +-----+------+
    |          |         +---------+--------+                        |
    |          |         | Bulk Seat Worker |                        v
    |          |         | (Chunk + Stripe) |                 +------+------+
    |          |         +---------+--------+                 | Global CDN  |
    |          |                   |                          | (JWKS +     |
    v          v                   v                          |  Delta CRL) |
+---+----+ +---+-------------------+--------+                 +-------------+
| ERP /  | | Sharded PostgreSQL (by tenant) |
| Partner| | (Orders, Pools, Striped Buckets|
| Credit | |  Assignments, Activations,     |
+--------+ |  Outbox Table)                 |
           +---------------+----------------+
                           | CDC / Outbox Relay
                           v
           +---------------+----------------+
           | Kafka Event Bus                |
           +-------+------------------+-----+
                   |                  |
                   v                  v
    +--------------+--------+   +-----+------------------+
    | SaaS Provisioning     |   | True-Up & Telemetry    |
    | Adapters (M365/Adobe/ |   | Pipeline (Flink ->     |
    | CRM, Bulkhead Queues) |   | ClickHouse/S3 Iceberg) |
    +-----------------------+   +------------------------+
```

### Write Path Walkthrough (Order-to-Provisioned Seat)
1. **Order Submission:** A reseller (e.g., CDW via Ingram Micro) submits `POST /v1/orders` with an `Idempotency-Key`. The **Order & Channel Service** persists the order in `VALIDATING` state on the tenant's Postgres shard and triggers the **Saga Orchestrator**.
2. **Validation & Co-Terming:** The Saga verifies partner authorization, validates distributor credit limits against the external ERP, explodes SKU bundles (`M365_E5` -> 18 sub-entitlements), and computes co-termed proration to `agreement.anniversary_date`.
3. **Entitlement Pool Minting (Pivot Transaction):** In one single-shard ACID transaction, the Saga increments `entitlement_pools.committed_seats` (distributing capacity across `seat_pool_buckets`), marks `orders.saga_state = 'MINTED'`, and writes `entitlement.minted` to `outbox_events`.
4. **Seat Assignment & Provisioning:** The enterprise admin (or Okta/Entra ID SCIM sync) maps employees to the pool. The **Bulk Seat Worker** deducts capacity from striped buckets, writes `seat_assignments`, and emits `seat.assigned` via Outbox. **SaaS Provisioning Adapters** consume these events and provision downstream mailboxes/workspaces.

### Read / Verification Path Walkthrough (Endpoint License Check)
1. **Online Activation:** A user opens Adobe Photoshop or Word. The desktop client proves OIDC identity + hardware TPM attestation to `POST /v1/licensing/activate`. The service verifies `seat_assignments.status == 'ASSIGNED'`, stores `device_activations`, and requests an Ed25519 signature from the **HSM Token Signer**.
2. **Offline / Subsequent Launch:** On every launch, the app verifies the local token signature against the embedded Root CA public key (**0 network calls**).
3. **Background Refresh & Revocation Check:** Every 4 hours (if online), the client checks the **Global CDN** for the compact **Delta CRL** (`< 2 MB`) and refreshes its rolling 30-day offline grace token. For floating licenses, the client acquires/heartbeats a lease directly against the **Redis Floating Lease Pool** (`< 20ms` p99).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram handles steady-state licensing cleanly. Now let's confront the **five hardest failure modes** where real enterprise platforms like Microsoft 365 and Adobe break down—and design concrete solutions for each.

---

### Deep Dive 1: Order-to-Provisioning Saga Orchestration & Multi-Tier Channel Validation

#### The Bottleneck & Failure Scenario
Enterprise software purchasing is rarely a single API call. A $4M Fortune-500 order flows from Quote -> PO -> **Reseller** (CDW) -> **Distributor** (Ingram Micro) -> **Vendor ERP Credit Check** (SAP) -> **Entitlement Pool Minting** -> **15+ Downstream SaaS App Provisioners** (Exchange, Teams, SharePoint, Defender). At fiscal quarter-end (500 TPS), SAP takes 12 seconds to respond, Exchange throws `HTTP 503`, and a distributor accidentally submits the same PO twice. If step 5 fails after step 3 reserved credit and minted seats, naive microservices leave inconsistent financial and licensing state across six systems.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous Distributed REST / 2PC** | Simple linear mental model. | Impossible across external ERPs and 15 SaaS APIs; one slow app blocks checkout and exhausts threads. | Never at enterprise scale. |
| **B. Event Choreography (Pure Kafka)** | Loosely coupled services. | Cyclic dependencies, "distributed spaghetti," brutal to debug stuck quarter-end orders or coordinate rollbacks. | Simple 2-step async fan-outs. |
| **C. Durable Orchestrated Saga (Temporal / DB State Machine + Outbox)** | Explicit state transitions, durable timers, clear pivot transaction, automated compensating rollbacks, full FinOps visibility. | Requires workflow engine ops and strict idempotency on every downstream adapter. | **Chosen Approach** (Enterprise B2B Commerce). |

#### Concrete Mechanics
1. **Explicit Pivot Transaction Design:** Split the Saga into **Compensatable Steps** (before entitlement minting) and **Retriable Steps** (after minting).
   - *Before Pivot (Compensatable):* Validate Reseller/Distributor authorization & rebate tier -> Reserve Distributor Credit Line in ERP -> Lock Quote pricing & Co-Term dates. If any step fails, execute deterministic **Compensating Actions** (release credit hold, void draft PO, notify partner).
   - *The Pivot Transaction:* A single-shard ACID commit that mints `entitlement_pools`, transitions `order.saga_state = 'MINTED'`, and writes `entitlement.minted` to `outbox_events`.
   - *After Pivot (Retry Forward Only):* Once minted and billed, we **never** roll back the commercial order if Teams or Photoshop provisioning returns `503`. Instead, downstream **SaaS Provisioning Adapters** retry forward with exponential backoff, per-app circuit breakers, and reconciliation sweeps until converged.
2. **Idempotent SKU Bundle Explosion:** A commercial SKU (`M365_E5_v4`) maps to an immutable BOM (Bill of Materials) of service plans. Each downstream provisioning call uses a deterministic key `prov:{order_id}:{tenant_id}:{service_plan_id}` so duplicate replays never create duplicate mailboxes or workspaces.

```text
[Order Received]
       |
       v
(1) Partner & Tier Auth --(Fail)--> [REJECTED]
       | OK
       v
(2) ERP Credit Hold -----(Fail)--> [Compensate: Release Quote] -> [FAILED]
       | OK
       v
(3) Co-Term & Tax Calc --(Fail)--> [Compensate: Void ERP Hold] -> [FAILED]
       | OK
  =====+================ PIVOT TRANSACTION (Single-Shard ACID) ============
       v
(4) Mint Entitlement Pools + Mark MINTED + Write Outbox (Atomic Commit)
  =====+================ RETRY-FORWARD ZONE (No Rollback) =================
       |
       +---> [Adapter: Exchange]  (key: prov:{ord}:exch) --+
       +---> [Adapter: Teams]     (key: prov:{ord}:team) --+--> [PROVISIONED]
       +---> [Adapter: Defender]  (key: prov:{ord}:defn) --+    (retry on 5xx)
```

---

### Deep Dive 2: Seat Pool Accounting Under 50K-User SCIM / AD Group Sync Bursts

#### The Bottleneck & Failure Scenario
Suppose Walmart (`tenant_id = T_WMT`) purchases 100,000 `M365_E5` seats and binds them to an Active Directory security group. Monday at 9:00 AM, Okta/Entra ID fires 50,000 SCIM `ASSIGN` operations—while HR simultaneously revokes 1,500 departed contractors. If every request executes `UPDATE entitlement_pools SET assigned = assigned + 1 WHERE pool_id = X AND assigned < committed`, PostgreSQL serializes all 50,000 transactions on **one physical row lock**. Throughput collapses to ~500 TPS, lock queues overflow `max_connections`, and concurrent assign/revoke transactions deadlock on inconsistent row ordering.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single-Row `SELECT ... FOR UPDATE`** | Exact real-time accuracy; simple SQL. | Hard ceiling ~500–1,000 TPS per pool; 50K burst takes >100s and causes cascading timeouts. | SMB tenants (`< 1,000` seats). |
| **B. Redis Counter + Async Postgres Flush** | Extremely fast increments. | Crash before flush violates strict seat-cap invariant or loses paid assignments; split-brain on failover. | Soft-cap analytics, not hard-cap licensing. |
| **C. Striped Sub-Pool Buckets + Sorted Chunked Batch Reservation** | Linear concurrency scaling (32x–64x throughput); strict ACID `CHECK (assigned <= cap)` invariant preserved; zero deadlocks. | Requires background bucket rebalancer when individual buckets run dry while others have slack. | **Chosen Approach** (Enterprise Scale). |

#### Concrete Mechanics
1. **Adaptive Pool Striping (`seat_pool_buckets`):** Small tenants (`<= 2,000` seats) use `K = 1` bucket (zero overhead). Large enterprise pools (`> 2,000` seats) automatically split capacity across `K = 32` or `64` striped rows (`bucket_id = 0..K-1`). A 100,000-seat pool becomes 50 buckets of `allocated_cap = 2,000` each.
2. **Sorted Batch Chunking for SCIM Bursts:** SCIM bulk ingress pushes operations to a tenant-keyed Kafka topic (`scim.ops`). **Bulk Seat Workers** micro-batch events into deterministic chunks of **500 users** sorted strictly by `user_id` (eliminating A-B / B-A lock-order deadlocks!).
3. **Single-Roundtrip Chunk Reservation:** Instead of 500 separate seat increments, the worker picks a bucket via `hash(batch_id) % K` and runs **one atomic SQL transaction**:
   - Deduplicate already-assigned users (`LEFT JOIN seat_assignments`).
   - Reserve exact delta `N` (`UPDATE seat_pool_buckets SET assigned_count = assigned_count + N WHERE bucket_id = b AND assigned_count + N <= allocated_cap`).
   - Bulk `INSERT INTO seat_assignments` and `INSERT INTO outbox_events` (emitted as chunked provisioning events).
4. **Overflow & Bucket Rebalancing:** If bucket `b` has insufficient slack (`< N`), the worker splits across a second bucket or triggers a fast **Bucket Rebalancer** (locking buckets in ascending `bucket_id` order to transfer unused `allocated_cap` from full buckets to empty ones). This sustains **50K+ assignments/sec** on a single tenant with **zero over-allocation** and `< 15s` end-to-end sync time.

```text
[Entra ID / Okta: 50K Group Sync]
               |
               v
     [Kafka: scim.ops] (Partitioned by tenant_id + batch_group)
               |
     +---------+---------+---------+ (Parallel Workers, 500-user chunks)
     v                   v         v
[Chunk 1: 500 usrs] [Chunk 2] [Chunk 3] (Sorted by user_id -> No deadlocks)
     |                   |         |
     v                   v         v
+----+-------------------+---------+----+   +----------------------------+
| Bucket 0   | Bucket 1  | ... | Bkt 63 |<--| Async Rebalancer           |
| cap: 2000  | cap: 2000 |     | cap:2K |   | (Shifts idle cap between   |
| used: 1850 | used: 900 |     | used:0 |   |  buckets in asc bucket_id) |
+------------+-----------+-----+--------+   +----------------------------+
   CHECK (assigned_count <= allocated_cap) enforced natively in Postgres!
```

---

### Deep Dive 3: Floating / Concurrent License Leases & Heartbeat Reclamation

#### The Bottleneck & Failure Scenario
An automotive engineering firm buys **500 floating licenses** of a $3,000/yr CAD or Creative Suite shared across **3,000 engineers** in Tokyo, Berlin, and Detroit (follow-the-sun shifts) plus ephemeral cloud VDI containers. At 9:00 AM, hundreds of machines race to check out seats, while 50M global active sessions emit heartbeats every 60 seconds (**2.5M QPS peak**). Two nasty failure modes emerge: (1) an engineer's laptop battery dies or a VDI pod gets `SIGKILL`'d without calling `/release`, leaving "zombie leases" that block paying colleagues; (2) a momentary network hiccup causes a client's lease to expire server-side and get reassigned, while the original client keeps running unaware.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Postgres Row Locks + Cron Sweeper** | Strong durability. | 2.5M QPS heartbeats obliterates Postgres write IOPS and causes massive MVCC tuple bloat. | Never at cloud scale. |
| **B. Sticky In-Memory License Server (Classic FlexLM)** | Low latency on LAN. | Single point of failure; requires customer-managed on-prem servers; painful multi-region failover. | Legacy on-prem LANs only. |
| **C. Redis Cluster Atomic Lua Leases + Monotonic Fencing + Soft Client Grace** | Sub-5ms p99 at 2.5M+ QPS; atomic lazy eviction of expired zombies; horizontal scale by `{tenant_id}:pool`. | Redis failover risks losing ~1s of recent leases (mitigated via client re-registration on next heartbeat). | **Chosen Approach** (Cloud Floating Pools). |

#### Concrete Mechanics
1. **Atomic Redis Lua Acquire / Heartbeat:** Each floating pool maps to a Redis Sorted Set `lease:{tenant_id}:{pool_id}` (score = `expiry_epoch_ms`, member = `device_id:session_id`) plus a monotonic counter `fence:{tenant_id}:{pool_id}`. On `acquire` or `heartbeat`, a single atomic Lua script:
   - Lazily evicts expired zombies: `ZREMRANGEBYSCORE key -inf now_ms`.
   - If `session_id` already exists (heartbeat renewal), updates its score to `now_ms + 180_000` (3-min TTL) and returns `OK`.
   - If new checkout, checks `ZCARD key < pool_limit`; if available, runs `ZADD`, increments `fencing_token`, and returns a short-lived signed lease JWT. If full, returns `409 Conflict` with estimated wait time or optional **queue-for-seat** ticket.
2. **Zombie Reclamation vs. Network Blip Grace:** Clients send heartbeats every **60s** for a **180s** server TTL (tolerating 2 dropped packets before eviction). If a client loses Wi-Fi, it does **not** instantaneously crash and lose unsaved user work—it enters a **15-minute local save-only / soft-grace mode** with an alert banner while retrying silently; if the seat was reclaimed during a long outage, the server rejects the stale `fencing_token` and forces a clean re-acquire or save-and-close.
3. **Redis Crash Recovery (Self-Healing State):** If a Redis primary shard crashes and fails over with 1 second of un-replicated leases, active clients naturally rebuild the lease set within 60 seconds via their next heartbeat (which re-inserts their active signed lease JWT if `now < jwt.exp`, briefly allowing a bounded +2% surge tolerance during the 60s recovery window so nobody gets kicked off).

```text
Client App                 Redis Lease Cluster (Lua Atomic)
    |                                    |
    |-- POST /leases/acquire ----------->| 1. ZREMRANGEBYSCORE (evict)
    |                                    | 2. ZCARD < cap -> ZADD(+180s)
    |<-- 200 OK (id, fence=489, 180s) ---| 3. INCR fence_token
    |                                    |
    |   ... 60s elapsed ...              |
    |-- POST /leases/heartbeat (489) --->| ZADD(now+180s) (TTL extended)
    |<-- 200 OK -------------------------|
    |                                    |
    |   [Client Laptop Crashes/SIGKILL]  |
    |   ... 180s elapsed (no hb) ...     |
    |                                    | Next acquire evicts score<now
    |                                    | Seat auto-reclaimed -> User B
```

---

### Deep Dive 4: Signed Offline/Online Cryptographic License Tokens, Hardware Binding & Instant Revocation

#### The Bottleneck & Failure Scenario
Adobe Creative Cloud and Microsoft Office desktop apps must launch cleanly on a 14-hour flight or inside a restricted enterprise factory with zero internet connectivity. Yet if you simply ship a long-lived static signed file, two attacks explode immediately: (1) **Cloning / Piracy**—an employee copies their signed license file onto 20 personal laptops; (2) **Revocation Lag**—an employee is terminated at 2:00 PM, IT revokes their seat at 2:01 PM, yet the ex-employee keeps using proprietary enterprise software and accessing cached plugins for 30 days.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Always-Online DRM Check on Launch** | Instant revocation; zero piracy cloning. | Fails on flights, trains, and outages; violates enterprise SLAs for desktop productivity apps. | Pure browser SaaS only. |
| **B. Static Volume Product Keys (MAK)** | Works offline forever; zero server load. | Leaked key compromises millions of seats; impossible to revoke individual seats or enforce seat counts. | Legacy boxed software (deprecated). |
| **C. Asymmetric Signed Tokens (Ed25519 JWT / X.509) + Hardware Binding + Two-Tier Revocation** | Zero-network offline verification; anti-cloning hardware lock; `< 60s` revocation for online clients; bounded offline exposure. | Requires HSM PKI operations, fuzzy hardware fingerprinting, and clock-tamper defense. | **Chosen Approach** (Microsoft 365 / Adobe CC). |

#### Concrete Mechanics
1. **Two-Level PKI Hierarchy & Asymmetric Offline Verification:**
   - The desktop binary ships with a pinned **Root CA Public Key** (rotated annually via app updates, with dual-key overlap).
   - **HSM-backed Intermediate Signing Keys** (`kid = ks-2026-12`, rotated every 90 days) sign compact **Ed25519** License Tokens (64-byte signature, ~0.05ms verification—20x faster than RSA-2048).
   - Each token embeds two expirations: `soft_exp` (**+4 hours**, triggers background refresh when online) and `hard_exp` (**+30 days**, hard offline cutoff; configurable up to 90 days for Enterprise Agreements).
2. **Privacy-Safe Fuzzy Hardware Binding (Anti-Cloning):**
   - To block raw license file copying without breaking legitimate users who swap a battery or dock a monitor, the activation agent collects 5 stable hardware signals (TPM 2.0 Endorsement Key / Apple Secure Enclave key, Motherboard UUID, CPU ID, OS Machine GUID, Primary Disk Serial) and hashes each with a tenant salt.
   - The signed token binds the **TPM public key** (for hardware-backed proof-of-possession via signed nonce) or a **3-of-5 fuzzy hash vector**. If the license file is copied to another machine, `< 3` signals match and local verification immediately rejects it.
3. **Instant Two-Tier Revocation (Zero Origin Meltdown):**
   - **Tier 1 (Online Push + Edge Delta CRL):** When IT revokes `user_id` or `activation_id`, Postgres increments `entitlement_pools.revocation_epoch` and emits `license.revoked` to Kafka. A **CRL Publisher** builds a compact signed **Delta CRL / Cuckoo Filter** every 30 seconds and pushes it to the **Global CDN** (`< 2 MB` globally, cached at edge POPs). Online clients poll the tenant's tiny `revocation_epoch` header (32 bytes); only when the epoch advances do they fetch the Delta CRL and invalidate the local token within **< 60 seconds**.
   - **Tier 2 (Offline Cutoff & Clock-Rollback Defense):** Truly offline devices cannot receive push revocations until they reconnect—bounded strictly by `hard_exp`. To stop users from setting their laptop clock backward to stay inside `hard_exp` forever, the client persists a **monotonic high-water timestamp** sealed via OS keychain/TPM (`last_verified_utc`); if `system_clock < last_verified_utc - 5 min`, the app flags clock tampering and demands online re-attestation.

```text
                +-------------------------------+
                | Desktop / Edge App Launch     |
                +---------------+---------------+
                                |
              +-----------------+-----------------+
              v                                   v
   [1. Local Crypto Verify]            [2. Online Background Check]
   - Verify Ed25519 sig vs Root CA     - Check CDN tenant epoch (32 B)
   - Match TPM / 3-of-5 HW signals     - If epoch changed -> Fetch
   - Check clock >= last_verified_utc    signed Delta CRL (< 60s SLA)
   - Check now < hard_exp (30d)        - If now > soft_exp (4h) ->
              |                          Refresh rolling 30d token
              v                                   |
   [Offline OK if all pass]            [Instant Revoke if in CRL!]
```

---

### Deep Dive 5: Enterprise Agreements — Co-Terming, Proration & Annual True-Up Reconciliation

#### The Bottleneck & Failure Scenario
Fortune-500 enterprises refuse to raise a procurement Purchase Order every time a new engineer joins. Under a **Microsoft Enterprise Agreement (EA)** or **Adobe ETLA**, the enterprise commits to 20,000 seats on Jan 1 (`anniversary_date`), but is contractually permitted to deploy up to **+20% burst seats** (24,000 seats) during the year without blocking onboarding—settling the overage once a year in an **Annual True-Up**. Meanwhile, if the company buys 3,000 add-on seats of a brand-new SKU on July 1, those seats must **co-term** (expire on Dec 31 alongside the master contract) with exact pro-rata pricing and retroactive volume-tier discounts if total seats cross a discount threshold (e.g., 25,000 seats = Level C pricing).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Hard-Block All Over-Deployment** | Zero unbilled seat exposure. | Deal-breaker for Fortune-500 IT; halts onboarding during hiring/M&A surges. | SMB / self-serve SaaS. |
| **B. Unbounded Trust + Manual Year-End Audit** | Simple runtime code. | Massive revenue leakage, bitter customer disputes over peak seat counts, fails SOX auditability. | Legacy on-prem contracts. |
| **C. Dual-Threshold Pools + Daily High-Water-Mark (HWM) Pipeline + Co-Term Engine** | Frictionless burst onboarding; mathematically provable SOX audit trail; automated co-termed proration & True-Up quotes. | Requires daily immutable HWM telemetry and transfer-grace deduplication logic. | **Chosen Approach** (EA / ETLA Standard). |

#### Concrete Mechanics
1. **Dual-Threshold Pool Enforcement:** In `seat_pool_buckets`, each bucket's `allocated_cap` equals its share of `committed_seats + burst_limit_seats` (for `TRUE_UP_BURST` agreements). Assignments up to `committed_seats` are normal; crossing into `[committed_seats + 1 .. committed + burst_limit]` succeeds seamlessly while emitting a `pool.burst_entered` alert to the customer's IT Admin and Account Executive so there is zero year-end "bill shock."
2. **Fair High-Water-Mark (HWM) Calculation (Preventing Transfer Double-Counting):**
   - Every day at `00:00 UTC`, a **Flink / Spark Telemetry Job** reads the immutable seat assignment stream and computes the daily active seat count per `(tenant_id, agreement_id, sku_id)`.
   - *Critical Nuance — Seat Swap Grace Window:* If Alice leaves at 10:00 AM and IT assigns her seat to Bob at 10:05 AM, a naive "unique users per day" count would record **2 seats** instead of **1**. We compute the **concurrent peak** with a configurable **24-hour reassignment cooldown** (or exact minute-level concurrent watermark `MAX_t(active_seats(t))`), writing signed daily snapshots to ClickHouse/S3 Iceberg.
3. **Co-Terming & Annual True-Up Generation:**
   - **Mid-Year Co-Term Add-On:** `prorated_price = ROUND(annual_unit_price * remaining_days / term_days)` using integer minor units and banker's rounding; the new pool's `expires_at` is pinned strictly to `agreement.anniversary_date`.
   - **Annual True-Up (Anniversary - 30 Days):** The **True-Up Engine** queries `peak_hwm = MAX(daily_concurrent_peak)` across the contract year, computes `true_up_delta = MAX(0, peak_hwm - committed_seats)`, generates a tamper-evident **True-Up Reconciliation Report** (drillable down to exact peak date and active user roster), and routes it to the reseller/customer as a pre-filled `order_type = 'TRUE_UP'` quote.

```text
Year 1 Agreement: Committed = 20,000 | Burst Ceiling = 24,000 (+20%)

Seats
24K |.................................... Burst Ceiling (Hard Stop)
22.5K|                    /\  <-- Peak HWM = 22,500 (Aug 14)
20K |--------------------/  \------------ Committed Baseline (20,000)
    |      ____/        /    \______
18K |_____/            /            \____
    +-----+-----+-----+-----+-----+-----+---> Time
     Jan   Mar   May   Jul   Sep   Nov  Dec 31 (Anniversary)

True-Up Formula: MAX(0, 22,500 - 20,000) = 2,500 True-Up Seats
  -> Billed for Year 1 true-up + rolled into Year 2 baseline (22,500)!
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Misconfigured Okta/AD "Empty Group" SCIM Sync** | One bad IdP rule sends an empty group membership list, accidentally revoking 50,000 employees' licenses and locking out an entire Fortune-500 company! | **Mass-Revocation Blast-Radius Guardrail:** Any single sync batch revoking `> 15%` of a pool (and `> 100` seats) automatically **halts in `PENDING_ADMIN_APPROVAL`**, paging the tenant's IT Admin unless explicitly signed with `force_bulk_revoke=true`. |
| **Downstream SaaS Adapter Outage (e.g., Exchange 503)** | Orders hang or fail mid-provisioning; seats stuck unassigned. | **Per-App Bulkhead Queues + Circuit Breaker:** Orders still complete their Pivot Transaction (`MINTED`). Exchange adapter pauses consumption via circuit breaker while Teams/SharePoint continue unaffected; resumes automatically with idempotent replay when Exchange recovers. |
| **Quarter-End ERP / Credit API Latency Spike (15s+)** | Order API threads saturate; partner portals time out and retry blindly. | `POST /v1/orders` returns `202 Accepted` immediately after durable DB write; Saga Orchestrator paces ERP credit calls via a **Token-Bucket Rate Limiter** with exponential backoff + jitter and partner webhooks on state transitions. |
| **HSM Signing Key Compromise or Rotation** | Millions of offline desktop apps fail signature validation or accept forged tokens. | **Zero-Downtime Dual-Key JWKS Rotation:** Rotate Intermediate Keys every 90 days (publish new public key 7 days before signing with it). On compromise, revoke the compromised Intermediate Cert via CDN-distributed Root CRL and force emergency online token re-issuance. |
| **Tenant Postgres Shard Primary Crash** | Seat assignments and new orders for `1/N` tenants stall. | Synchronous Multi-AZ standby (`RPO = 0`, failover `< 30s`). Meanwhile, **100% of existing desktop/SaaS users remain unaffected** because offline/cached tokens, CDN CRLs, and Redis floating leases do not depend on Postgres. |

### Resiliency & Safety Patterns
- **Strict Plane & Priority Bulkheads:** Separate Kafka topics, DB connection pools, and worker fleets across three tiers: `Tier 0` (Interactive Login Activation & Floating Heartbeats) -> `Tier 1` (Interactive Admin Seat Edits & Live Orders) -> `Tier 2` (50K SCIM Bulk Syncs & Annual True-Up Batch Jobs).
- **Fail-Open Grace on Control-Plane Outage:** During an unprecedented licensing control-plane outage, the Edge Token Service can issue short **24-hour emergency grace tokens** for previously verified `device_activations` (cached in read-only edge replicas) so paying enterprise employees are never locked out of work due to our internal incident.
- **Dead-Letter Queues (DLQs) + Automated Drift Reconciler:** A nightly **Entitlement-vs-SaaS Drift Reconciler** diffs our canonical `seat_assignments` table against downstream SaaS app rosters (Exchange/Adobe/CRM) to heal silently dropped webhooks or manual out-of-band edits.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Integrity (P0 Page):* Hard-cap over-allocation count (`assigned > committed` on `HARD_CAP` pools must equal `0`), Saga orders stuck `> 30 min` in `VALIDATING`/`MINTED`, and Entitlement-vs-SaaS drift rate `> 0.05%`.
  - *Performance:* Floating lease Lua latency (`p99 < 20ms`), Delta CRL propagation lag (`p99 < 60s`), SCIM 50K batch completion time (`< 60s`), and HSM signing queue depth.
- **End-to-End Traceability:** Attach `order_trace_id` (and `sync_batch_id`) across Partner Gateway -> Saga -> ERP -> Outbox -> Downstream SaaS Adapter so FinOps/Support can inspect any seat's complete provenance ("Which PO funded Alice's E5 seat?").
- **SOX / SOC 2 Audit Controls:** All manual overrides (emergency grace extensions, credit overrides, manual pool adjustments) require **RBAC + two-person approval** and write cryptographically chained immutable entries to the 7-year audit ledger.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle an enterprise M&A where Company A acquires Company B and needs to merge 100,000 overlapping licenses across two tenants with zero downtime?**
> Never do an in-place destructive cross-shard merge during business hours. Introduce a **Tenant Parent/Child Organization Hierarchy** (`org_id -> [tenant_A, tenant_B]`) first so unified billing and cross-tenant pool sharing work immediately via a shared **Enterprise Pool Grant**. Then run an asynchronous, batched **Seat Migration Saga** that pre-provisions target pools on Tenant A, migrates users in 500-user cohorts with dual-entitlement overlap (preventing service interruption), re-issues updated signed tokens, and finally retires Tenant B's pools.

**Q2: A clever user disconnects from the internet and rolls back their laptop's OS clock by 20 days every week to keep a 30-day offline license running forever. How do you stop this?**
> Never trust `system_clock` alone. Every time the client goes online (or passes a local validation check), persist a **monotonic high-water timestamp** (`last_seen_utc`) sealed inside the OS hardware-backed keystore (TPM NV RAM / Windows DPAPI / macOS Keychain) and signed with a device-derived MAC. On launch, if `system_clock < last_seen_utc - 5 min` (allowing tiny NTP drift), immediately invalidate the offline grace window and require live online re-attestation.

**Q3: A channel reseller submits a PO for 10,000 seats, the order provisions cleanly, and 14 days later the reseller defaults on payment or cancels the PO. How do you handle clawbacks without abruptly locking out an innocent Fortune-500 end customer?**
> Decouple **Channel Financial Dispute** from **Immediate End-Customer Cutoff**. Transition the minted `entitlement_pool` to `GRACE_DISPUTE` (e.g., 30-day protection window) rather than `REVOKED`, freeze *new* unassigned seat allocations, and notify both the end customer's procurement team and our Account Executive so the customer can smoothly re-paper the contract directly or via a healthy reseller (`change-of-channel` transfer) without business disruption.

**Q4: How do you handle in-place SKU upgrades—e.g., upgrading 20,000 users from `M365_E3` to `M365_E5`—without accidentally deleting their Exchange mailboxes or Teams data during the swap?**
> Never implement an upgrade as `REVOKE(E3)` followed by `ASSIGN(E5)`, because a momentary revocation triggers downstream deprovisioning workflows (soft-deleting mailboxes!). Model **Atomic SKU Transition / Diff Provisioning**: in one single-shard transaction, swap the user's pool pointer from `E3` to `E5` and emit a single `seat.upgraded` event containing the **service-plan set difference** (`E5_plans \ E3_plans`, e.g., only adding Audio Conferencing + Defender). Downstream adapters apply purely additive diffs with zero mailbox churn.

**Q5: How do you license completely air-gapped government or defense networks that can NEVER connect to the public internet?**
> Provide an **On-Premises Air-Gapped License Proxy (KMS / Local License Appliance)** paired with an offline **Request/Response File Ceremony**. The customer's air-gapped appliance generates a hardware-attested request bundle (exported via sneaker-net/USB), uploads it to our Licensing Portal from an internet-connected jump host, downloads a long-lived **HSM-signed Subordinate Certificate + Pool Allocation File** (e.g., 1-year validity bound to the appliance's TPM), and imports it back offline. Internal air-gapped workstations then activate and lease floating seats locally against that trusted appliance.

**Q6: How do you stop a noisy Fortune-500 tenant's 50,000-user SCIM sync storm from starving thousands of SMB tenants sharing the same Postgres shard?**
> Combine three defenses: (1) **Weighted Fair Queuing (WFQ) in Kafka / Bulk Workers**—cap concurrent worker slots per `tenant_id` (e.g., max 4 parallel 500-user chunk workers per tenant) so SMBs retain dedicated fast-lane slots; (2) **Dedicated Cell/Shard Isolation for Mega-Tenants**—tenants exceeding 50,000 seats are automatically routed to dedicated enterprise Postgres shards ("siloed cells") via the shard directory; and (3) **Per-Tenant SCIM Ingress Rate Limits** returning `429 Retry-After` with standard SCIM backoff headers.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | 3-Plane Split: **Order/Channel Control Plane** (Saga + Postgres), **Sync/Provisioning Plane** (Kafka + Adapters), **License Data Plane** (Redis Leases + HSM + Edge CDN CRLs). |
| **Primary Storage & Sharding** | **PostgreSQL sharded by `tenant_id`** (single-shard ACID for pools, striped buckets, assignments, and outbox); **Redis Cluster** for 2.5M QPS floating leases; **ClickHouse/Iceberg** for True-Up telemetry. |
| **Order-to-Provisioning Saga** | Durable Orchestrated Saga with explicit **Pivot Transaction** at Entitlement Minting: compensate before minting (ERP credit release), **retry forward only** after minting (per-app bulkhead adapters). |
| **50K-User SCIM Bursts** | **Striped Sub-Pool Buckets** (`K=32..64` rows) + sorted 500-user chunk reservations (prevents hot-row contention & deadlocks) + **Empty-Group Mass-Revoke Guardrail** (`>15%` pauses for admin approval). |
| **Floating License Leases** | **Redis Atomic Lua** (`ZREMRANGEBYSCORE` zombie eviction + `ZCARD < limit` + monotonic `fencing_token`), 60s heartbeats / 180s TTL, and 15-min client soft-grace on Wi-Fi drop. |
| **Offline Crypto Licensing** | **HSM-signed Ed25519 JWT / X.509** verified locally against pinned Root CA; TPM / 3-of-5 fuzzy HW binding; monotonic keychain clock-rollback check; **Edge CDN Delta CRL** (`< 60s` online revocation). |
| **Co-Terming & True-Up** | Mid-year add-ons inherit `agreement.anniversary_date` with integer minor-unit day proration; **Dual-Threshold Pools** (Committed + Burst) + daily concurrent **High-Water-Mark** snapshots feed automated annual True-Up orders. |
