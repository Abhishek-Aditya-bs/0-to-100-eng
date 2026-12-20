# Design an Idempotent Payment Processing Gateway (Handling Retries & Timeouts)

> **Target Context:** FinTech & Core Payments (JPMorgan Chase, Goldman Sachs, Stripe, Amazon, Intuit)

---

## 1. Problem Overview & Core Architectural Tension

An Idempotent Payment Processing Gateway sits on the critical revenue path between merchants (checkout UIs, mobile apps, subscription engines) and external financial rails (Payment Service Providers like Stripe/Adyen, card acquiring banks like JPMorgan Chase Paymentech, and card networks like Visa/Mastercard). Its primary job is deceptively simple: accept a payment intent (`Authorize`, `Capture`, `Refund`, `Void`), route it safely to an upstream processor, record immutable accounting truth, and return a deterministic outcome—even when clients retry aggressively, mobile networks drop packets mid-flight, worker pods crash mid-execution, or acquiring banks hang for 30 seconds and return `504 Gateway Timeout`.

Three core architectural tensions make this system uniquely unforgiving at scale:

1. **The Two Generals' Problem of Money Movement (At-Least-Once Networks vs. Exactly-Once Financial Effect):** TCP networks and HTTP APIs cannot guarantee whether a timed-out request failed *before* or *after* the acquiring bank debited the customer's card. Retrying blindly creates double-charges, regulatory fines, and chargebacks; refusing to retry drops legitimate checkout revenue during transient network blips.
2. **Strong Transactional Serialization vs. External I/O Latency:** Deduplicating concurrent retries requires strict serialization per `Idempotency-Key` and payment record. Yet calling an external PSP takes `250ms–3,000ms` (up to `30s` under tail latency). Holding a database transaction or row lock open across an external HTTP call exhausts connection pools and triggers cascading outages within seconds.
3. **High Availability via Multi-PSP Failover vs. Split-Brain Double-Charging:** To achieve `99.995%` checkout availability, the gateway must route around degraded processors. However, failing over an *ambiguous* timeout from PSP A to PSP B can charge the same customer on *both* rails simultaneously unless the gateway strictly separates **safe pre-auth failover** from **unknown-state reconciliation**.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Idempotent Payment Lifecycle:** Support `Authorize`, `Capture` (full or partial), `Sale` (auth + capture), `Void` (cancel pre-settlement auth), and `Refund` (full or partial) with strict client-supplied `Idempotency-Key` guarantees.
2. **Request Payload Fingerprinting & Concurrency Control:** Detect when a client reuses an `Idempotency-Key` with different parameters (reject with `422`), gracefully handle simultaneous in-flight retries (`409 Conflict` with `Retry-After`), and replay exact original responses on safe retries.
3. **Crash-Safe Multi-Step Orchestration:** Survive gateway pod crashes, restarts, or downstream timeouts between fraud checks, token vault lookups, PSP calls, and ledger commits without corrupting state or charging twice.
4. **Ambiguous Timeout Resolution & Multi-PSP Routing:** Route transactions dynamically across multiple PSPs/acquirers using portable tokenized cards, fail over safely on verified pre-execution errors, and reconcile `AMBIGUOUS` timeouts asynchronously via status polling, webhooks, and settlement files.
5. **Immutable Ledger & Reliable Merchant Notifications:** Post balanced double-entry accounting records for every state transition and deliver signed, at-least-once webhooks to merchants without dual-write gaps.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Non-Negotiable)** | **Zero double-charges** across client retries, pod crashes, and multi-PSP failovers; **zero lost money** (every finalized payment has a balanced ledger journal). |
| **Consistency Model** | **Strong consistency (ACID / Serializable or Read-Committed + Row Locks)** for idempotency locks, payment state transitions, and ledger postings; **eventual consistency (<5s)** for merchant webhooks and analytics. |
| **Availability** | **99.995%** (`<= 26 min/yr` downtime) for Payment Ingress and Authorize/Sale APIs via active-active stateless tiers and multi-PSP routing. |
| **Latency** | Gateway internal overhead: `< 40ms` p99 (excluding external PSP round-trip); end-to-end Authorize/Sale: `< 600ms` p50, `< 2,500ms` p99; Idempotent replay hit: `< 25ms` p99. |
| **Durability & Retention** | **RPO = 0** via synchronous multi-AZ database replication; idempotency keys retained hot for **24–72 hours** (with cold lookup/business-key dedup beyond); **7+ years** immutable financial audit trail (SOX / PCI). |
| **Security & Compliance** | **PCI-DSS Level 1** isolated Cardholder Data Environment (CDE) / Token Vault; TLS 1.3 + mTLS for PSP links; HMAC-SHA256 webhook signing; full actor & API audit log. |

### Out of Scope
- Building a merchant onboarding/KYC underwriting platform or consumer wallet UI.
- Implementing the card network switch itself (VisaNet / Banknet) or direct ACH clearinghouse settlement rails (we integrate with acquirers/PSPs via HTTPS/REST or ISO 8583 gateways).
- Training real-time ML fraud models (we call an external synchronous Risk/Fraud Scoring API with a strict latency budget).

---

## 3. Back-of-the-Envelope Estimations

Assume a tier-1 global payment gateway at **Stripe / Amazon Pay / JPMorgan Chase Commerce** scale processing **~$1.2T annualized GMV** across **5M active merchants**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Average Payment TPS** | 250M payments / day ÷ 86,400s | **~2,900 TPS** |
| **Peak TPS (Black Friday / Flash Sale)** | 10× peak burst (includes ~15% client retries) | **~30,000 TPS** |
| **Idempotency Store Ops** | 30K peak TPS × 3 ops/txn (lock + checkpoint + finalize) | **~90K write ops/sec** |
| **Status / Replay Reads** | 30K TPS × 0.5 (retries + polling + merchant lookups) | **~15K read QPS** |
| **Hot Idempotency Storage (72h)** | 250M/day × 3 days × 4 KB (key + hash + cached response) | **~3 TB hot SSD** |
| **Payment & Attempt Records (5 Yr)** | 250M/day × 365 × 5 × 2.5 KB | **~1.1 PB (tiered)** |
| **Double-Entry Ledger (5 Yr)** | 250M/day × 4 lines/txn × 250 B × 1,825 days | **~456 TB (partitioned)** |
| **Network Bandwidth (Peak)** | 30K TPS × 8 KB avg request+response + PSP call | **~240 MB/s (~2 Gbps)** |

### Architectural Implications
- **Single Database Cannot Survive 90K Durable Writes/Sec:** Every payment hits the DB multiple times (acquire idempotency lock, advance recovery points, commit attempt, write outbox + ledger). We must **horizontally shard PostgreSQL by `merchant_id`** (with virtual shards / salting for mega-merchants) so all entities for a payment (`idempotency_keys`, `payments`, `payment_attempts`, `ledger_entries`, `outbox_events`) co-locate on **one shard** for fast local ACID transactions.
- **Hot Idempotency Table Needs Aggressive Partitioning / TTL Drop:** Retaining 72 hours of cached API responses generates **~3 TB** of high-churn data. Running row-by-row `DELETE` triggers PostgreSQL vacuum storms; instead, we **time-partition `idempotency_keys` by hour** (or 6-hour buckets) and `DROP TABLE` expired partitions in milliseconds.
- **Connection Pool Exhaustion is the #1 Kill Switch:** At **30K peak TPS** with a `500ms` average PSP round-trip, `15,000` concurrent payments are in flight simultaneously. Holding a Postgres connection open across external HTTP calls would require `15,000+` active DB connections—instantly crashing Postgres. External network I/O **must always happen outside open DB transactions**.

---

## 4. Core Entities & Data Model

Three strict invariants anchor our schema:
1. **Integer Minor Units Only:** Store money as `BIGINT` minor units (`4999` for `$49.99`) paired with ISO-4217 `currency_code` (handling 0-decimal `JPY` and 3-decimal `KWD`). Zero floating-point math anywhere.
2. **Co-Located Shard Key (`merchant_id`):** Every transactional table shares `merchant_id` as its shard key so idempotency lock acquisition, payment state transitions, ledger entries, and outbox inserts execute atomically inside a single-shard ACID transaction—no distributed 2PC required.
3. **Append-Only Financial Truth:** Payment attempts and ledger entries are immutable. Captures, voids, and refunds create new child rows referencing the parent `payment_id`.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Idempotency Keys, Payments, Attempts, Outbox** | **Sharded PostgreSQL** (sharded by `merchant_id`, Multi-AZ sync replica) | Strict ACID transactions, unique constraints for lock-free race resolution, predictable crash recovery, hourly partition drops for TTL cleanup. |
| **Hot Lock / Fast Replay Cache (Optional Tier)** | **Redis Cluster** (read-through / hint only, never sole source of truth) | Absorbs thundering retry storms on already-completed keys (`< 5ms`) while PostgreSQL remains the authoritative durability gate. |
| **Immutable Double-Entry Ledger** | **Sharded PostgreSQL** (monthly range partitions -> S3 Iceberg after 12m) | Strict `SUM(DR) == SUM(CR)` invariant committed atomically alongside payment finalization; cheap 7-year compliance retention on cold object storage. |
| **PCI Token Vault (CDE)** | **Isolated Hardware-HSM Backed Vault** (separate VPC & DB) | Keeps raw PAN/CVV completely outside the payment gateway's PCI scope; stores portable **Card Network Tokens** (Visa VTS / Mastercard MDES) + PSP tokens. |

### Concrete Schema Outline (PostgreSQL, Sharded by `merchant_id`)

```sql
-- 1. Idempotency Keys (Partitioned by created_at hour/6h for O(1) TTL drops)
CREATE TABLE idempotency_keys (
  merchant_id       UUID         NOT NULL,  -- Shard Key
  idempotency_key   VARCHAR(128) NOT NULL,  -- Client-supplied UUID/business key
  api_endpoint      VARCHAR(64)  NOT NULL,  -- e.g., "POST:/v1/payments"
  request_hash      CHAR(64)     NOT NULL,  -- SHA-256 of canonicalized payload
  recovery_point    VARCHAR(32)  NOT NULL,  -- STARTED|RISK_OK|PSP_SENT|FINISHED
  locked_at         TIMESTAMPTZ,            -- NULL once FINISHED; detects crash
  lock_owner_id     VARCHAR(64),            -- Worker pod ID + fencing epoch
  response_status   SMALLINT,               -- Cached HTTP status (200, 402, etc.)
  response_headers  JSONB,
  response_body     JSONB,                  -- Exact serialized response for replay
  payment_id        UUID,                   -- Bound resource for crash resumption
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  expires_at        TIMESTAMPTZ  NOT NULL,  -- NOW() + INTERVAL '72 hours'
  PRIMARY KEY (merchant_id, idempotency_key, created_at)
) PARTITION BY RANGE (created_at);
-- Note: Active-window unique index enforced on (merchant_id, idempotency_key)
-- via a dedicated hot lookup table or rolling 2-partition check.

-- 2. Payments (Canonical Payment Intent & State Machine)
CREATE TABLE payments (
  merchant_id          UUID        NOT NULL, -- Shard Key
  payment_id           UUID        NOT NULL,
  merchant_order_id    VARCHAR(128) NOT NULL,
  payment_token_id     UUID        NOT NULL, -- Opaque PCI Vault token
  amount_minor         BIGINT      NOT NULL CHECK (amount_minor > 0),
  captured_minor       BIGINT      NOT NULL DEFAULT 0,
  refunded_minor       BIGINT      NOT NULL DEFAULT 0,
  currency_code        CHAR(3)     NOT NULL,
  capture_method       VARCHAR(16) NOT NULL, -- AUTOMATIC | MANUAL
  status               VARCHAR(24) NOT NULL,
  -- CREATED|AUTHORIZED|CAPTURED|PARTIALLY_REFUNDED|REFUNDED|VOIDED|FAILED|AMBIGUOUS
  version              BIGINT      NOT NULL DEFAULT 1, -- Optimistic locking
  created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, payment_id)
);

-- 3. Payment Attempts (One immutable row per outbound PSP leg)
CREATE TABLE payment_attempts (
  merchant_id          UUID         NOT NULL,
  attempt_id           UUID         NOT NULL,
  payment_id           UUID         NOT NULL,
  attempt_seq          SMALLINT     NOT NULL,
  operation            VARCHAR(16)  NOT NULL, -- AUTH | CAPTURE | VOID | REFUND
  psp_provider         VARCHAR(32)  NOT NULL, -- STRIPE | ADYEN | CHASE
  psp_idempotency_key  VARCHAR(128) NOT NULL, -- Deterministic: "gw:{pay}:{op}:{seq}"
  psp_txn_id           VARCHAR(128),          -- External PSP/Acquirer ID
  psp_network_rrn      VARCHAR(32),           -- ISO 8583 Retrieval Ref Num
  amount_minor         BIGINT       NOT NULL,
  status               VARCHAR(24)  NOT NULL,
  -- DISPATCHING|SUCCEEDED|SOFT_FAIL|HARD_FAIL|AMBIGUOUS|VOIDED
  decline_code         VARCHAR(64),
  created_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, attempt_id),
  UNIQUE (merchant_id, payment_id, operation, attempt_seq)
);
CREATE INDEX idx_attempts_ambiguous ON payment_attempts (status, created_at)
  WHERE status IN ('DISPATCHING', 'AMBIGUOUS');

-- 4. Double-Entry Ledger (Append-Only; SUM(DR) == SUM(CR) per journal_id)
CREATE TABLE ledger_entries (
  merchant_id     UUID        NOT NULL,
  journal_id      UUID        NOT NULL,
  entry_seq       SMALLINT    NOT NULL,
  ledger_account  VARCHAR(64) NOT NULL, -- CASH_CLEARING:adyen | MERCHANT_PAYABLE:m1
  direction       CHAR(1)     NOT NULL, -- 'D' or 'C'
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code   CHAR(3)     NOT NULL,
  ref_payment_id  UUID        NOT NULL,
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, posted_at, journal_id, entry_seq)
) PARTITION BY RANGE (posted_at);

-- 5. Transactional Outbox (Same shard & ACID TX as payment/ledger updates)
CREATE TABLE outbox_events (
  merchant_id   UUID        NOT NULL,
  event_id      UUID        NOT NULL,
  topic         VARCHAR(64) NOT NULL, -- payment.succeeded | webhook.merchant
  partition_key VARCHAR(64) NOT NULL,
  payload       JSONB       NOT NULL,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, event_id)
);
```

---

## 5. API & System Interface Contract

Every mutating endpoint mandates an `Idempotency-Key` header (UUIDv4 or deterministic business key like `order_8821_capture_1`, max 128 chars) and bearer/mTLS merchant authentication (`X-Merchant-Id` derived strictly from verified auth credentials, never trusted blindly from payload).

### 1. Create Payment (Authorize or Sale)
```http
POST /v1/payments
Authorization: Bearer sk_live_9f8a...
Idempotency-Key: idem_order_88219_attempt_1
Content-Type: application/json
```
**Request:**
```json
{
  "merchant_order_id": "order_88219",
  "amount_minor": 14950,
  "currency_code": "USD",
  "capture_method": "AUTOMATIC",
  "payment_token_id": "tok_vault_4242_9a1c",
  "customer_ip": "203.0.113.42",
  "metadata": { "cart_id": "cart_771" }
}
```
**Response — Fresh Success (`201 Created`) or Safe Replay (`201 Created` + `Idempotent-Replayed: true`):**
```json
{
  "payment_id": "pay_01JFX9A2K8...",
  "status": "CAPTURED",
  "amount_minor": 14950,
  "currency_code": "USD",
  "psp_provider": "ADYEN",
  "psp_txn_id": "8836712940129384",
  "created_at": "2026-12-20T12:15:02Z"
}
```

### Idempotency Error & Edge-Case Semantics
| HTTP Status | Condition | Client Action |
| :--- | :--- | :--- |
| **`200` / `201` + `Idempotent-Replayed: true`** | Key exists, `request_hash` matches, original execution is `FINISHED`. | Treat identically to original response (zero duplicate charge). |
| **`409 Conflict` + `Retry-After: 2`** | Key exists, `request_hash` matches, original request is **still in flight** (`locked_at` fresh). | Back off with jitter and retry with the **same** `Idempotency-Key`. |
| **`422 Unprocessable Entity`** | Key exists, but `request_hash` **differs** (e.g., merchant accidentally reused key with `$200` instead of `$149.50`). | Hard client bug—do **not** retry; generate a fresh key if genuinely a new payment. |
| **`202 Accepted` (`status: AMBIGUOUS`)** | External PSP timed out (`504`); outcome is currently unknown while background reconciliation runs. | **Do not** generate a new key or re-charge! Poll `GET /v1/payments/{id}` or await signed merchant webhook. |

### 2. Capture or Refund an Existing Payment (Partial-Safe)
```http
POST /v1/payments/{payment_id}/refunds
Idempotency-Key: idem_refund_order_88219_part_1
```
**Request:**
```json
{
  "amount_minor": 5000,
  "reason": "REQUESTED_BY_CUSTOMER"
}
```
*Enforces `refunded_minor + amount_minor <= captured_minor` inside a row-locked `payments` update so concurrent refund requests can never over-refund.*

### 3. Query Payment State (Read / Polling Fallback)
```http
GET /v1/payments/{payment_id}
```
*Returns canonical state, latest attempt summary, and settled amounts directly from the shard primary (or read replica with optional `Consistency: strong` header).*

### 4. Inbound PSP Webhook Ingress
```http
POST /v1/webhooks/psp/{provider}
X-PSP-Signature: t=1797768902,v1=7c4a...
```
*Validates HMAC signature + 5-minute replay tolerance, deduplicates on `(provider, external_event_id)`, enqueues durably, and responds `200 OK` in `< 50ms`.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture separates synchronous checkout execution from asynchronous reconciliation and merchant fan-out, anchored by a **merchant-sharded PostgreSQL tier** and an **isolated PCI Token Vault**.

```text
+------------------------------------------------------------------------+
|  Merchant Clients (Web / Mobile / Checkout APIs / Subscription Engine) |
+------------------------------------+-----------------------------------+
                                     | HTTPS + Idempotency-Key
                                     v
                        +------------+------------+
                        |  API Gateway / L7 Edge  |
                        | (mTLS, Rate Limit, WAF) |
                        +------------+------------+
                                     |
                                     v
                  +------------------+------------------+
                  |    Payment Gateway Core (Stateless) |
                  |  [1. Idempotency Gate & Fingerprnt] |
                  |  [2. Recovery-Point State Machine ] |
                  +----+--------------+------------+----+
                       |              |            |
         (Pre-auth     | (Local ACID  | (Vault     | (Smart Route +
          Risk Check)  |  TX / Shard) |  Detoken)  |  Circuit Breaker)
                       v              v            v
             +---------+---+  +-------+-------+  +-+------------------+
             | Risk Engine |  | Sharded PG DB |  | PCI Token Vault    |
             | (<100ms SLA)|  | (Idemp, Pays, |  | (CDE / Network Tok)|
             +-------------+  |  Attempts,    |  +---------+----------+
                              |  Ledger,      |            |
                              |  Outbox)      |            v
                              +-------+-------+  +---------+----------+
                                      | WAL      | Multi-PSP Adapter  |
                                      | CDC      | (Token Bucket + CB)|
                                      v          +----+----------+----+
                              +-------+-------+       |          |
                              | Kafka Bus     |       v          v
                              +--+---------+--+  +----+----+ +---+----+
                                 |         |     |  PSP A  | |  PSP B |
                                 v         v     | (Stripe/| |(Chase/ |
                     +-----------+--+  +---+---+-+  Adyen) | |  FIS)  |
                     | Merchant     |  | Recon & +----+----+ +---+----+
                     | Webhook Svc  |  | Inquiry      ^          ^
                     | (HMAC, DLQ)  |  | Worker       +----+-----+
                     +--------------+  +--------------+    | (Async
                                          ^                |  Webhooks)
                                          +----------------+
                                          [PSP Webhook Ingress]
```

### Write Path Walkthrough (`POST /v1/payments`)
1. **Idempotency Gate (`TX1` — `< 10ms`):** Gateway canonicalizes the JSON payload, computes `request_hash = SHA-256(method + path + canonical_body)`, and attempts an atomic `INSERT` into `idempotency_keys` on the merchant's Postgres shard (`recovery_point = 'STARTED'`, `locked_at = NOW()`). If the key already exists, it either replays the cached response (`FINISHED`), rejects with `422` (hash mismatch), or returns `409 Conflict` (another worker holds a fresh lock).
2. **Pre-Auth Risk Check (External I/O, No DB Lock Held):** Calls the Risk/Fraud service (`timeout = 150ms`, fail-open or fail-closed per merchant policy).
3. **Write-Ahead Intent (`TX2` — `< 10ms`):** Opens a short local ACID transaction: inserts `payments` (`CREATED`), inserts `payment_attempts` (`attempt_seq = 1`, `status = 'DISPATCHING'`, deterministic `psp_idempotency_key = "gw:{payment_id}:AUTH:1"`), and advances `idempotency_keys.recovery_point = 'PSP_SENT'`. Commits and releases the DB connection!
4. **Detokenize & Dispatch to PSP (External I/O, No DB Lock Held):** Resolves the opaque `payment_token_id` via the isolated **PCI Token Vault** (preferably using a portable Card Network Token) and invokes the selected PSP with `Idempotency-Key: gw:{payment_id}:AUTH:1` under a bounded `8s` timeout.
5. **Atomic Finalization (`TX3` — `< 15ms`):**
   - *On Definitive `200 OK` (Approved) or `402` (Declined):* In one shard-local ACID transaction, updates `payment_attempts`, updates `payments` (`CAPTURED` or `FAILED`), writes balanced `ledger_entries` (if approved), writes a `payment.succeeded` / `payment.failed` event to `outbox_events`, and marks `idempotency_keys` as `FINISHED` with the exact serialized response body + `locked_at = NULL`.
   - *On Timeout / `504` / Dropped Socket:* Transitions `payment_attempts` to `AMBIGUOUS`, `payments` to `AMBIGUOUS`, keeps `recovery_point = 'PSP_SENT'`, and returns `202 Accepted` (`status: AMBIGUOUS`) while enqueuing an immediate inquiry task.
6. **Async Side Effects:** Debezium tails Postgres WAL from `outbox_events` into Kafka. The **Merchant Webhook Service** delivers HMAC-signed callbacks to the merchant without ever risking a DB/queue dual-write mismatch.

### Read Path Walkthrough (`GET /v1/payments/{id}` & Idempotent Replay)
1. For a **completed retry** (`POST /v1/payments` with an existing `Idempotency-Key`), the Gateway checks Redis (optional hot cache keyed by `merchant_id:idempotency_key:request_hash`) or hits the merchant's Postgres shard directly, verifies `request_hash`, and returns the exact cached HTTP status, headers, and JSON body with `Idempotent-Replayed: true` in `< 25ms` p99.
2. For **`GET /v1/payments/{id}`**, reads route directly to the merchant's shard (primary for read-after-write polling, read replica for dashboard queries).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on a whiteboard, yet production payment gateways routinely fail in five brutal ways: simultaneous retry races, worker crashes mid-flight, `504` ambiguous timeouts, double-charging during multi-PSP failover, and dual-write drift between ledger and webhooks. Let's engineer through each wall.

---

### Deep Dive 1: Idempotency Key Lifecycle, Concurrent Races & Payload Fingerprinting

#### The Bottleneck & Failure Scenario
Mobile checkout SDKs and load balancers routinely fire **two identical `POST /v1/payments` requests 10 milliseconds apart** (user double-taps "Pay", or client hits a 2-second timeout while the gateway is still waiting on Visa). Even worse, buggy merchant code sometimes reuses the *same* `Idempotency-Key` (`order_123`) after a user goes back, adds another item to the cart, and tries to pay `$200` instead of `$100`. Without atomic mutual exclusion and payload fingerprinting, both requests slip past a naive `SELECT`-then-`INSERT` check and charge the card twice—or silently return the `$100` receipt for a `$200` order!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Redis `SET NX EX` Only** | Sub-2ms latency; automatic TTL expiration. | Redis is volatile/async-replicated; failover drops locks -> double charges; cannot commit atomically with `payments` + `ledger`. | Caching & rate limiting, **never** sole financial idempotency store. |
| **B. Distributed Lock Service (ZooKeeper / etcd)** | Strong consensus (Raft/Zab) for locks. | Poor write throughput (`< 10K ops/s`); cannot store 3 TB of cached responses or join atomically with SQL payment state. | Leader election & cluster config, not per-txn payments. |
| **C. Sharded PostgreSQL `INSERT ... ON CONFLICT` + Hourly Partitions (+ Optional Redis Read Cache for `FINISHED` Keys)** | Single-shard ACID atomicity with payment state & ledger; zero lock-loss on failover (`RPO = 0`); O(1) partition drop for TTL. | Slightly higher write latency (`~5–10ms` vs Redis `1ms`). | **Chosen Approach** (Stripe / Adyen / Amazon Payments pattern). |

#### Concrete Mechanics
1. **Canonical Request Fingerprinting:** Before touching the DB, normalize the request body (sort JSON keys lexicographically, strip insignificant whitespace, include HTTP method + normalized path) and compute `SHA-256`. Store it in `request_hash`. Any replay with the same `(merchant_id, idempotency_key)` whose `request_hash` differs fails fast with **`422 Unprocessable Entity`**.
2. **Atomic Lock Acquisition (Zero TOCTOU Race):** Never do `SELECT` followed by `INSERT`. Execute a single atomic `INSERT INTO idempotency_keys (...) VALUES (...) ON CONFLICT (merchant_id, idempotency_key) DO NOTHING RETURNING *`.
   - **Row inserted:** This worker exclusively owns the lock (`locked_at = NOW()`, `lock_owner_id = pod_uuid:epoch`).
   - **Conflict (0 rows returned):** `SELECT` the existing row:
     - If `request_hash != incoming_hash` -> return `422`.
     - If `recovery_point == 'FINISHED'` -> return cached `response_status` + `response_body` + `Idempotent-Replayed: true`.
     - If `locked_at` is **fresh** (`NOW() - locked_at < 30s`) -> return `409 Conflict` with `Retry-After: 2`.
     - If `locked_at` is **stale** (`NOW() - locked_at >= 30s`, meaning the original worker pod crashed!) -> attempt atomic lease takeover: `UPDATE idempotency_keys SET locked_at = NOW(), lock_owner_id = $new WHERE ... AND locked_at = $old_locked_at` and **resume from `recovery_point`** (Deep Dive 2).
3. **24–72h Hot Window + Business-Key Guardrail:** Drop expired `idempotency_keys` partitions after 72h to keep indexes hot. To catch ultra-late retries (e.g., a dead batch job re-running 5 days later), also support an optional merchant-scoped `UNIQUE (merchant_id, merchant_order_id)` guardrail when merchants enable strict order-level deduplication.

```text
Req A (K1, $100) --+
                   +-> [PG Shard: INSERT ... ON CONFLICT DO NOTHING]
Req B (K1, $100) --+        |
                            +-> Req A WINS lock (recovery=STARTED)
                            |     |-> Execute PSP -> Commit FINISHED
                            |     +-> Return 201 Created
                            |
                            +-> Req B LOSES (Conflict -> SELECT row)
                                  |-> Hash mismatch? -> 422 Error
                                  |-> Fresh lock?    -> 409 Retry-After
                                  |-> Stale lock?    -> Takeover & Resume
                                  +-> FINISHED?      -> 201 Replay Cache
```

---

### Deep Dive 2: Atomic Recovery Points & Stripe-Style Phase State Machine

#### The Bottleneck & Failure Scenario
A single payment executes multiple sequential steps: validate payload -> run risk check -> write payment intent -> call external PSP -> post double-entry ledger -> emit outbox event -> cache idempotent response.
- If you wrap all steps inside **one** PostgreSQL transaction, the DB connection stays pinned during a `2,000ms` PSP HTTP call. At `30K TPS`, connection pools collapse immediately.
- Conversely, if you split steps into separate transactions *without* durable checkpoints, consider what happens if Worker A dies via OOM right *after* dispatching to the PSP but *before* caching the response: when Worker B takes over the stale lock, how does it know whether to call the PSP again or inspect an in-flight attempt?

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Long-Lived DB Transaction** | Automatic rollback on crash. | Holds locks/connections across external HTTP; catastrophic pool exhaustion at >500 TPS; cannot roll back external PSP charges anyway. | Never for external HTTP APIs. |
| **B. Stateless Microservice Orchestration (No Checkpoints)** | Minimal DB writes. | Pod crash mid-flight leaves orphaned states (`payment` created, `ledger` missing, or duplicate PSP call on takeover). | Non-financial CRUD workflows. |
| **C. Durable Workflow Engine (Temporal)** | Built-in execution history and automatic step replay. | Extra hop & `30–60ms` latency overhead on hot synchronous checkout path; heavy cluster footprint at 30K TPS. | Async multi-day sagas (chargebacks, KYC, dunning). |
| **D. Atomic Recovery Points (Stripe Pattern) in Local PG Shard** | Zero long-held DB locks; `< 30ms` total DB overhead; exact deterministic resumption after any crash; strictly single-shard ACID. | Requires explicit state-machine coding discipline per phase. | **Chosen Approach** (High-TPS synchronous payment gateways). |

#### Concrete Mechanics
Modeled directly on Stripe's idempotency architecture, every request executes as a **deterministic phase state machine** where each short local DB transaction advances `idempotency_keys.recovery_point` alongside the corresponding domain mutation:

```text
[TX 1: ACID <10ms]  Insert idempotency_key (recovery_point = STARTED)
        |           Commit & release DB connection
        v
[IO 1: External]    Risk / Fraud Engine Check (150ms timeout, no DB lock)
        |
        v
[TX 2: ACID <10ms]  Insert payments (CREATED) + payment_attempts (DISPATCHING,
        |           psp_idempotency_key = "gw:{pay_id}:AUTH:1")
        |           Advance recovery_point = PSP_SENT -> Commit & release!
        v
[IO 2: External]    PCI Vault Detokenize -> POST PSP /authorize (up to 8s)
        |           (Passes deterministic psp_idempotency_key!)
        v
[TX 3: ACID <15ms]  Update attempt & payment (CAPTURED | FAILED | AMBIGUOUS)
                    Insert balanced ledger_entries + outbox_events
                    Cache HTTP response & set recovery_point = FINISHED
                    Set locked_at = NULL -> Commit!
```

**Crash Recovery Walkthrough (Why this is bulletproof):**
- **Crash during `IO 1` (`recovery_point == STARTED`):** Worker B takes over the expired lock, sees `STARTED`, and cleanly re-runs the idempotent Risk Check.
- **Crash during `IO 2` (`recovery_point == PSP_SENT`):** Worker B takes over the expired lock, sees `PSP_SENT`, and reads the already-committed `payment_attempts` row (`attempt_seq = 1`, `psp_idempotency_key = "gw:{pay_id}:AUTH:1"`). It **never** creates a new payment or a new key! It either replays the exact same `psp_idempotency_key` to the PSP (if the PSP supports idempotent replay) or queries the PSP status inquiry endpoint for `"gw:{pay_id}:AUTH:1"`, then finishes `TX 3`.
- **Fencing Against Zombie Workers:** Suppose Worker A froze due to a GC pause rather than crashing, Worker B took over the lock with `epoch = 2`, and Worker A wakes up and tries to run `TX 3`. Every transition checks `WHERE lock_owner_id = $my_owner_id` (fencing token). Worker A's stale write affects `0 rows` and aborts cleanly—zero split-brain corruption!

---

### Deep Dive 3: Ambiguous Timeouts (`504` / TCP Reset) & Unknown-State Reconciliation

#### The Bottleneck & Failure Scenario
The most dangerous moment in payment processing happens when `IO 2` fails with a **socket read timeout (`8s`), `TCP RST`, or `HTTP 504 Gateway Timeout`**. Two opposite realities look identical on the wire:
1. The request dropped at the PSP's load balancer—the card was **never charged**.
2. The acquiring bank **approved and captured `$149.50`**, and the response packet died on the way back.

If the gateway marks the payment `FAILED` and tells the merchant *"Try again"*, the customer tries again and gets charged **twice**. If the gateway marks it `SUCCEEDED`, the merchant ships a free laptop for a payment that never happened.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Treat Timeout as `FAILED` & Let Client Retry** | Fast synchronous UX. | Guaranteed double-charges whenever the PSP actually processed the charge. | Completely unacceptable in FinTech. |
| **B. Block Client Indefinitely Until PSP Recovers** | Client eventually gets truth. | Exhausts merchant web threads, API gateway timeouts (`30–60s`), and mobile batteries. | Never at scale. |
| **C. Immediate `AMBIGUOUS` State + 3-Layer Async Resolution (Active Inquiry + Webhook + T+1 Settlement) + Auto-Void Policy** | Zero double-charges; bounded client latency; converges to 100% ground truth even if webhooks drop. | Merchant must handle `202 Accepted` / `PENDING` checkout state (or gateway runs a short bounded auto-reversal on legacy rails). | **Chosen Approach** (Global FinTech standard). |

#### Concrete Mechanics
1. **Strict State Lockout:** When `IO 2` hits a timeout or `5xx`, transition `payment_attempts.status = 'AMBIGUOUS'` and `payments.status = 'AMBIGUOUS'`. While a payment is `AMBIGUOUS`, **no new `attempt_seq` is permitted**, and no failover to PSP B is allowed.
2. **Three-Layer Convergent Resolution:**
   - **Layer 1 — Active Status Inquiry (Seconds to Minutes):** An asynchronous **Reconciliation Worker** immediately picks up `AMBIGUOUS` attempts (exponential backoff: `3s, 10s, 30s, 2m, 10m`) and calls the PSP's inquiry API (`GET /charges?idempotency_key=gw:{pay_id}:AUTH:1` or ISO 8583 `0420` reversal/status message).
   - **Layer 2 — Inbound PSP Webhooks (Real-Time):** If the PSP later pushes `charge.succeeded` or `charge.failed`, our **Webhook Ingress** resolves the `AMBIGUOUS` row immediately. All transitions enforce a **monotonic state machine** (e.g., an out-of-order `PENDING` webhook can never overwrite `CAPTURED`).
   - **Layer 3 — T+1 Settlement File Sweep (Safety Net):** Every night, the Batch Reconciliation Engine ingests the acquirer's EPA/settlement file (e.g., Chase Paymentech / Stripe Balance Transactions). Any `AMBIGUOUS` attempt still open after 24h is settled against the authoritative settlement file—or flagged for P0 FinOps alert.
3. **Late-Success Auto-Void (Protecting UX on Checkout Timeout):** For latency-sensitive checkouts (e.g., Amazon/Uber) where the merchant already aborted the order after `10s`, the gateway supports a merchant flag `auto_void_on_timeout: true`: if Layer 1/2 discovers the timed-out charge actually *succeeded*, the Reconciliation Worker immediately issues a compensating `VOID` (pre-settlement, $0 interchange fee) or `REFUND` (post-settlement) with deterministic key `gw:{pay_id}:VOID:1` so the customer is never left charged for a canceled cart.

```text
                 +---------------+
                 |  DISPATCHING  | (Pre-committed w/ key="gw:{pay}:AUTH:1")
                 +-------+-------+
                         |
         +---------------+---------------+
         | 200 OK        | 504 / RST     | 402 Decline / 400
         v               v               v
  +------+-----+  +------+------+  +-----+------+
  | SUCCEEDED  |  |  AMBIGUOUS  |  | HARD/SOFT  |
  +------------+  +--+---+---+--+  |    FAIL    |
         ^           |   |   |     +------------+
         |           |   |   |            ^
         +-----------+   |   +------------+
         (Resolved via:  |   (Confirmed never
          1. Status Poll |    charged -> safe to
          2. PSP Webhook |    failover/retry!)
          3. T+1 File)   |
                         +--> [If merchant abandoned order:
                               Trigger Auto-VOID / Auto-REFUND!]
```

---

### Deep Dive 4: Multi-PSP Orchestration, Safe vs. Unsafe Failover & Circuit Breakers

#### The Bottleneck & Failure Scenario
Relying on a single PSP violates our `99.995%` availability SLA—even Stripe and Adyen experience regional degradations or acquiring-bank link outages. Yet adding a secondary PSP introduces two subtle disasters:
1. **The Unsafe Failover Double-Charge:** If PSP A returns `504 Gateway Timeout` and the router naively fails over to PSP B, the customer may be charged **$149.50 on Stripe AND $149.50 on Chase**.
2. **Token Lock-In:** If raw cards were vaulted inside Stripe (`pm_123`), Adyen cannot read Stripe's token during a Stripe outage—making failover impossible!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single PSP + PSP-Native Vault** | Fastest MVP; minimal PCI scope. | Single point of failure (`~99.95%` ceiling); zero leverage on interchange/processing fees; vendor lock-in. | Early-stage startups. |
| **B. Multi-PSP + Naive Retry-on-Any-Error** | High apparent availability. | **Catastrophic double-charges** whenever a `504` timeout fails over to PSP B. | Never in production payments. |
| **C. Independent PCI Token Vault (Network Tokens) + Error-Classified Smart Router + Sliding-Window Circuit Breaker** | True `99.995%` active-active failover; zero double-charges on timeout; +1–3% higher auth rates via BIN/geo routing. | Must operate or buy a PCI-DSS Level 1 Token Vault (e.g., VGS/Basis Theory or in-house HSM CDE). | **Chosen Approach** (Stripe/Amazon/JPMorgan/Uber scale). |

#### Concrete Mechanics
1. **Portable Tokenization via PCI Vault & Network Tokens:** Card PANs enter our isolated PCI Token Vault (or client-side iframe). The Vault provisions **Card Network Tokens** directly from Visa (VTS) and Mastercard (MDES). Because Network Tokens are PSP-agnostic (and auto-update when cards expire!), the Multi-PSP Adapter can seamlessly route the same `payment_token_id` to Stripe, Adyen, or JPMorgan Chase with a fresh per-transaction cryptogram.
2. **Strict Safe vs. Unsafe Failover Boundary:** Every PSP error is classified into one of three buckets before routing decides what to do next:

```text
           [Multi-PSP Router: Select Primary PSP A]
                              |
        +---------------------+---------------------+
        |                                           |
 (Circuit OPEN /                           (Circuit CLOSED ->
  Rate Limit Hit)                           Dispatch to PSP A)
        |                                           |
        |               +---------------------------+---------------+
        |               |                           |               |
        v               v                           v               v
 [SAFE FAILOVER]  [Pre-Auth Error]          [Hard Decline]   [504 / Timeout /
 Route to PSP B   (TCP Refused, 429,        (Bad CVV, NSF,    TCP RST]
 as attempt=1      explicit 503)             Stolen Card)         |
                        |                           |             v
                        v                           v     [UNSAFE FAILOVER!]
                  [SAFE FAILOVER]           [STOP/RETURN] NEVER call PSP B!
                  Commit attempt=2           402 Declined Mark AMBIGUOUS ->
                  -> Route to PSP B                       Reconcile PSP A!
```

3. **Adaptive Sliding-Window Circuit Breaker:** Maintain a per-PSP, per-region sliding window (e.g., last 60 seconds, minimum 100 requests). If PSP A's **5xx / connect-timeout rate > 15%** or **p99 latency > 6s**, trip PSP A's circuit breaker to `OPEN` and shift 100% of *new* traffic to PSP B automatically (preventing new requests from ever entering the `AMBIGUOUS` state!). Probe PSP A in `HALF_OPEN` mode with 1% canary traffic after `30s` before ramping back up.
4. **Dynamic Cost & Approval-Rate Routing:** Under normal health, score candidate PSPs by `BIN country`, `currency` (local acquiring avoids 1–2% cross-border fees), historical issuer auth rate, and contracted TPS quotas enforced by a **per-PSP Token Bucket**.

---

### Deep Dive 5: Eliminating Dual-Writes (Outbox + CDC), Immutable Ledger & Merchant Webhooks

#### The Bottleneck & Failure Scenario
Once `TX3` marks a payment `CAPTURED`, three downstream systems must learn about it immediately: (1) our **Double-Entry Financial Ledger**, (2) the **Merchant's Webhook Endpoint** (so they release the order/digital goods), and (3) **Analytics / Fraud Feedback Loops**.
If the gateway updates Postgres (`COMMIT`) and *then* calls `kafka.publish("payment.succeeded")`, a pod crash or Kafka broker timeout between those two lines produces a **dual-write bug**: the customer's card is charged in Postgres, but the merchant never receives the webhook and never ships the product!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dual-Write (DB Commit -> Direct Kafka Publish)** | Easy to write. | Guaranteed silent message loss on crash or broker hiccup; requires messy manual backfill. | Unacceptable for payments. |
| **B. Direct Synchronous Merchant Webhook Inside `POST /v1/payments`** | No extra queue. | Slow/down merchant webhook server hangs our checkout threads and exhausts connection pools. | Never. |
| **C. Local ACID Ledger + Transactional Outbox + WAL CDC (Debezium) -> Kafka -> Async Webhook Dispatcher** | Zero lost events (`exactly-once` emission from DB truth); ledger is strictly consistent at commit time; merchant outages isolated from gateway. | Adds Debezium CDC ops + requires idempotent downstream consumers (at-least-once delivery). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Single-Shard Atomic Commit (`TX3`):** Because `payments`, `payment_attempts`, `idempotency_keys`, `ledger_entries`, and `outbox_events` all share `merchant_id` as the shard key, `TX3` commits all five in **one local ACID transaction**:
   - **Double-Entry Journal for `$149.50` Capture (`$3.20` Gateway/PSP fee):**
     ```text
     DR Cash Clearing (PSP: Adyen)           $149.50
       CR Merchant Payable (merch_42)                  $146.30
       CR Processing Fee Revenue                         $3.20
     -- Invariant enforced by TX trigger: SUM(DR) == SUM(CR) == $149.50
     ```
   - **Outbox Row:** Insert `event_id`, `topic = 'webhook.merchant'`, `payload = { payment_id, status, version, amount }`.
2. **WAL-Based CDC Relay:** **Debezium** reads PostgreSQL's Write-Ahead Log (WAL) replication slot (zero polling load on primary DB!) and publishes `outbox_events` into Kafka partitioned by `merchant_id` (preserving per-merchant event ordering). Outbox table is hourly partitioned and dropped after 24h.
3. **Resilient Merchant Webhook Dispatcher:**
   - Consumes `webhook.merchant` from Kafka and POSTs to the merchant's registered HTTPS URL with header `X-GW-Signature: t=<unix_ts>,v1=HMAC_SHA256(secret, ts + "." + body)` and `X-GW-Event-Id: evt_...` so merchants can deduplicate safely.
   - **Per-Merchant Isolation & Backoff:** Uses per-merchant concurrency caps and separate slow-lane retry topics (`1m, 5m, 30m, 2h, 6h, 24h` over 72h -> DLQ) so one slow merchant timing out for 10 seconds can never stall webhook delivery for 5M healthy merchants.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Primary DB Shard Crash** | 1/N merchants cannot create or finalize payments. | Synchronous Multi-AZ standby (`RPO = 0`, automated failover `< 20s`); clients retry safely with the same `Idempotency-Key` once failover completes. |
| **Mega-Merchant Flash Sale (Hot Shard)** | Single tenant (e.g., Amazon Prime Day at 15K TPS) saturates one Postgres shard and degrades neighbor merchants. | **Dedicated Shard Isolation** for Tier-0 enterprise merchants + optional **virtual key salting** (`merchant_id#0..15`) for mega-merchants where cross-payment joins aren't required on the hot path. |
| **External Risk/Fraud Engine Outage** | All checkouts stall waiting on fraud score. | Strict `150ms` timeout + bulkhead thread pool + circuit breaker; fallback to **local deterministic rule engine** (velocity checks, BIN blocklist, amount caps) per merchant fail-open/fail-closed SLA. |
| **PSP Returns Duplicate / Out-of-Order Webhooks** | State machine regresses (`CAPTURED` overwritten by stale `AUTHORIZED`) or double ledger posting. | Webhook ingress deduplicates by `(psp_provider, external_event_id)` and enforces **strict monotonic state transitions** inside `SELECT ... FOR UPDATE` on `payments`. |
| **Gateway Worker Pod OOM / Crash Mid-PSP Call** | Idempotency key stuck locked; merchant gets `409 Conflict` forever. | **30-second lock lease (`locked_at`)** + fencing token (`lock_owner_id`); next retry or background sweeper takes over the expired lease and resumes cleanly from `recovery_point = PSP_SENT`. |
| **Regional Cloud Outage (AZ or Full Region)** | Checkout outage across region. | Stateless API/Gateway tiers run active-active across 3 AZs; cross-region DR uses **active-passive per shard** (each merchant shard has a single authoritative write region to prevent active-active split-brain double-charges), with controlled DNS/shard promotion (`RTO < 2 min`). |

### Resiliency & Safety Guardrails
- **Adaptive Concurrency Limits & Load Shedding:** Protect gateway pods and Postgres pools using Little's Law / Vegas-style concurrency limits at the L7 gateway. Shed excess low-priority traffic (`GET` analytics, batch refunds) with `503 + Retry-After` before live `POST /v1/payments` degrades.
- **Bulkheads by Operation & Priority:** Separate worker pools, HTTP client pools, and Kafka topics for `Tier 0` (Live Checkout Auth/Sale), `Tier 1` (Captures/Voids/Reconciliation Inquiries), and `Tier 2` (Batch Refunds & Merchant Webhooks).
- **Kill Switches & Anomaly Circuit Breakers:** Automated guardrails monitor per-PSP auth approval rate, `AMBIGUOUS` rate, and duplicate `psp_txn_id` alerts. If a PSP's `AMBIGUOUS` spike exceeds `3%` over 60 seconds, automatically trip its circuit breaker to protect customers from unknown-state storms.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Financial Correctness (Immediate Page):* Ledger imbalance (`SUM(DR) != SUM(CR) > 0`), duplicate `psp_txn_id` across distinct `payment_id`s (`> 0`), unresolved `AMBIGUOUS` attempts older than 15 minutes, and T+1 settlement reconciliation mismatch (`> $0.01`).
  - *Operational Health:* Gateway internal overhead (`p99 < 40ms`), idempotent replay rate, `409` lock-contention rate, `422` fingerprint-mismatch rate, per-PSP auth approval rate & p99 latency, and CDC replication lag (`< 2s`).
- **End-to-End Distributed Tracing:** Propagate a single `trace_id` + `payment_id` from Edge Gateway -> Risk Engine -> PCI Vault -> PSP `metadata` -> Webhook Ingress -> Reconciliation Worker so on-call engineers can trace any single disputed transaction in seconds.
- **PCI-DSS Level 1 & Zero-Trust Security:** Isolate the **PCI Token Vault** in a dedicated Cardholder Data Environment (CDE) subnet with HSM-managed envelope encryption (DEK/KEK rotation), strict mTLS, and zero PAN logging (automated regex scrubbing in log pipelines). All manual overrides (force-settling an `AMBIGUOUS` payment or issuing manual adjustments) require RBAC + two-person approval and write immutable audit logs.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if a merchant retries a payment with the exact same `Idempotency-Key` 5 days later—after our 72-hour `idempotency_keys` partition has already been dropped?**
> First, make the TTL explicit in the API contract (e.g., Stripe guarantees 24h, we guarantee 72h). Second, add a defense-in-depth **business-key deduplication layer**: enforce an optional merchant-configured `UNIQUE (merchant_id, merchant_order_id)` index on `payments` (kept for 90+ days) so late batch-job replays still hit a conflict rather than double-charging. For compliance audits beyond 72h, archived idempotency metadata lives cold in S3 Parquet.

**Q2: How do you guarantee idempotency when integrating with a legacy acquiring bank (ISO 8583 rail) that does NOT support HTTP `Idempotency-Key` headers?**
> ISO 8583 rails identify transactions via a composite tuple—typically `(STAN: System Trace Audit Number, RRN: Retrieval Reference Number, Terminal ID, Transmission DateTime)`—generated deterministically before dispatch and persisted in `payment_attempts.psp_network_rrn`. If a socket timeout occurs on an ISO `0100`/`0200` authorization, you do **not** blind-retry; instead, the acquirer protocol dictates sending an automatic **`0420` Reversal Advice** (with repeat flag `0421` until acknowledged) referencing the exact original `STAN/RRN` to cancel any unseen approval before allowing a new attempt.

**Q3: Why not run Multi-Region Active-Active writes for the same `merchant_id` to achieve near-zero regional failover time?**
> Active-active multi-master writes on the same `merchant_id` break mutual exclusion for `Idempotency-Key` locks! If a client's first request routes to `us-east` and its retry 100ms later routes to `eu-west` during a cross-region replication lag (or partition), *both* regions insert the same key and dispatch two live charges to Visa. Instead, use **geo-pinned home shards** (each merchant's write master lives in one home region, while global edge PoPs terminate TLS locally and route over private backbone) with automated cross-region promotion only after fencing the failed primary.

**Q4: How do you handle partial captures and multiple partial refunds idempotently on the same parent payment?**
> Never overwrite the parent payment's single `amount_minor`. Each capture or refund is a separate child operation with its own client `Idempotency-Key` and `payment_attempts` row (`operation = 'REFUND'`, `attempt_seq = 1, 2, ...`). Inside `TX2`, acquire a row-level lock on the parent (`SELECT ... FROM payments WHERE merchant_id = $1 AND payment_id = $2 FOR UPDATE`), verify `refunded_minor + requested_minor <= captured_minor`, increment a `pending_refund_minor` reservation column (so two concurrent `$60` refunds on a `$100` payment cannot both pass validation!), and settle `refunded_minor` once the PSP confirms.

**Q5: A client sends `POST /v1/payments`, gets a `504` from our API Gateway after 10 seconds, gives up, and shows the user "Payment Failed"—but 12 seconds later the PSP actually approves the charge. How do we prevent charging a user who saw an error screen?**
> Two safeguards work together: (1) For interactive checkout APIs, enforce strict **end-to-end deadline propagation** (if client timeout is `10s`, cap our PSP read timeout at `7s` so we still have `3s` to commit and respond). (2) If the PSP still responds *after* our internal deadline or after the client disconnected, our **Late-Success Auto-Void** policy (Deep Dive 3) detects that the response was never delivered to an abandoned synchronous caller (or merchant sends explicit `POST /v1/payments/{id}/cancel`), and automatically triggers a pre-settlement `VOID` (`$0` fee) so the customer's card authorization is released immediately.

**Q6: Why store the entire serialized HTTP response body in `idempotency_keys` instead of just storing `payment_id` and re-fetching the payment on retry?**
> Because the payment's state mutates over time! Suppose `POST /v1/payments` returned `status: AUTHORIZED` at `T=0`, and at `T=5s` another process captured or refunded it (`status: REFUNDED`). If a network retry of the original `POST /v1/payments` arrives at `T=6s` and re-fetches live state, it would return `REFUNDED`—breaking client state machines expecting the exact outcome of the creation call (or worse, re-fetching can't reconstruct validation/decline error responses like `402 Insufficient Funds` that never created a finalized payment). Caching the exact immutable response guarantees deterministic replay.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Guarantee** | **At-least-once network -> Exactly-once financial effect** via atomic idempotency locks, deterministic outbound keys, and convergent reconciliation. |
| **Primary Storage & Sharding** | **PostgreSQL sharded by `merchant_id`** (Sync Multi-AZ, `RPO = 0`); co-locates `idempotency_keys`, `payments`, `attempts`, `ledger`, and `outbox` on one shard. |
| **Idempotency Gate** | `INSERT ... ON CONFLICT DO NOTHING` + canonical `SHA-256` payload fingerprint (`422` on mismatch, `409 + Retry-After` if in-flight, `200/201 + Idempotent-Replayed` when `FINISHED`); hourly partition drops for 72h TTL. |
| **Crash Recovery (Stripe Pattern)** | **Atomic Recovery Points** (`STARTED -> PSP_SENT -> FINISHED`) in short local ACID TXs; **never hold DB locks across external HTTP I/O**; lease expiry (`30s`) + fencing token (`lock_owner_id`) prevent zombie writes. |
| **Ambiguous Timeouts (`504`)** | Never treat timeout as failure! Lock payment in `AMBIGUOUS`; resolve via **Active Status Inquiry + PSP Webhooks + T+1 Settlement File**; optional **Auto-Void** on abandoned checkouts. |
| **Multi-PSP Failover** | Isolated **PCI Token Vault + Card Network Tokens** (no PSP lock-in); fail over **only** on circuit-open or pre-auth failures—**never** fail over an `AMBIGUOUS` timeout to PSP B. |
| **Zero Dual-Writes & Ledger** | Commit `payments` + balanced **Double-Entry Ledger** (`SUM(DR) == SUM(CR)`) + **`outbox_events`** in one local ACID TX -> **Debezium WAL CDC -> Kafka -> Per-Merchant Isolated Webhook Dispatcher**. |
| **Multi-Region Safety** | Geo-pinned **single-writer home shard per `merchant_id`** (never active-active multi-master for same merchant) to eliminate cross-region split-brain double-charges. |
