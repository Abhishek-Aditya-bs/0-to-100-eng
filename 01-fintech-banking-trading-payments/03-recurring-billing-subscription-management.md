# Design a Recurring Billing & Subscription Management System

> **Target Context:** FinTech & Enterprise SaaS (Amazon Prime/AWS, Intuit QuickBooks, Adobe Creative Cloud, Salesforce, Microsoft 365)

---

## 1. Problem Overview & Core Architectural Tension

A Recurring Billing & Subscription Management System automates the entire revenue lifecycle—from plan sign-ups, free trials, and seat/usage-based metering to scheduled renewals, mid-cycle proration, tax calculation, payment collection, dunning retries, and audit-grade financial accounting. Unlike a one-off e-commerce checkout triggered by a human clicking "Buy," a billing engine is primarily **time-driven and asynchronous**: it must wake up on exact calendar anchors for tens of millions of accounts, compute legally binding invoices, and move real money across unreliable external Payment Service Providers (PSPs).

Three core architectural tensions make this system notoriously hard at scale:

1. **Zero Double-Charging vs. Zero Revenue Leakage (At-Least-Once Infra, Exactly-Once Financial Effect):** Distributed schedulers, message queues, and PSP network calls all fail with ambiguous timeouts (`504 Gateway Timeout`). Retrying naively double-charges customers (triggering chargebacks and fines); failing to retry silently leaks millions in recurring revenue.
2. **Thundering Herd Renewals vs. External PSP Rate Limits:** Billing dates naturally cluster on the 1st of the month, January 1st, and major promo anniversaries (e.g., Prime Day, Black Friday). Firing millions of synchronous charges simultaneously overwhelms tax engines and breaches PSP TPS quotas, forcing decoupled scheduling, pacing, and backpressure.
3. **Strong Transactional Consistency vs. Low-Latency Entitlement Checks:** The billing control plane demands ACID transactions, immutable double-entry ledgers, and serialized state transitions. Meanwhile, the product data plane needs sub-10ms answers to *"Does User X have active Pro access right now?"* across millions of API calls per second—even if the billing database or PSP is down.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Plan & Subscription Lifecycle:** Create, pause, cancel (immediate or end-of-period), and reactivate subscriptions across monthly/annual cycles, free trials, coupons, and multi-seat enterprise contracts.
2. **Automated Recurring Invoicing & Payment Collection:** Trigger renewal invoices on exact billing anchors, calculate jurisdiction-specific taxes, and charge stored payment methods via multiple PSPs.
3. **Mid-Cycle Plan Changes & Proration:** Support upgrades, downgrades, and seat count adjustments mid-cycle with accurate second-level or day-level proration credits/charges.
4. **Hybrid Usage-Based Metering:** Ingest high-volume billable usage events (e.g., API calls, GB stored, AI tokens) and roll them into end-of-cycle invoices alongside base seat fees.
5. **Smart Dunning & Entitlement Synchronization:** Automatically retry failed payments on configurable schedules, notify customers, manage grace periods, and emit real-time entitlement updates to downstream product services.
6. **Immutable Accounting & Reconciliation:** Maintain an append-only double-entry ledger, support full/partial refunds and credit notes, and reconcile internal records against PSP settlement files.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **Zero double-charges** (idempotent payment execution) and **zero silent missed renewals** (guaranteed at-least-once scheduling + reconciliation). |
| **Consistency Model** | **Strong consistency (ACID)** for subscriptions, invoices, payment attempts, and double-entry ledger; **eventual consistency (<5s SLA)** for downstream entitlement cache and analytics. |
| **Availability** | **99.99%** for Entitlement Read API and Webhook Ingress; **99.95%** for Subscription Management APIs; asynchronous durability for scheduled billing jobs. |
| **Latency** | Entitlement check: `< 10ms` p99; Subscription CRUD: `< 250ms` p99; Renewal batch completion: within `< 4 hours` of anchor window. |
| **Durability & Retention** | **Zero data loss** (RPO = 0) on financial state via synchronous multi-AZ replication; **7+ years** immutable audit trail (SOX, ASC 606 / IFRS 15). |
| **Security & Compliance** | **PCI-DSS Level 1 scope minimization** (never store raw PAN/CVV—tokenize at the edge or via dedicated PCI Vault); tenant isolation; PII encryption at rest/in transit. |

### Out of Scope
- Building a card acquiring bank or direct card-network (Visa/Mastercard) settlement rail (we integrate with external PSPs like Stripe, Adyen, Braintree).
- Full enterprise ERP / General Ledger tax filing software (we export immutable journal entries to NetSuite/SAP).
- Real-time fraud scoring ML model training (we invoke an external risk/fraud check hook pre-authorization).

---

## 3. Back-of-the-Envelope Estimations

Assume a global platform at **Adobe / Microsoft 365 / Amazon Prime** scale: **100M active subscriptions** (95M consumer/SMB fixed-tier, 5M enterprise seat + usage-metered).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Renewals (Avg)** | 100M active / 30 days | **~3.3M / day (~38 TPS)** |
| **Peak Renewals (1st of Month)** | 15% clustered on Day 1 over a 4-hr window (14,400s) | **~1,040 TPS** (~27x avg) |
| **Usage Metering Events** | 5M metered accounts × 1,000 events/day | **5B/day (~58K avg, 200K peak EPS)** |
| **Entitlement Read QPS** | 100M users × 50 product checks/day | **~58K QPS avg, ~250K QPS peak** |
| **Subscription Metadata** | 100M rows × 1 KB | **~100 GB** (tiny, hot) |
| **Invoices & Line Items** | 1.2B/year × 2 KB × 5 years (7-yr retention: 17 TB) | **~2.4 TB/yr (~12 TB / 5 yr)** |
| **Double-Entry Ledger** | ~5B journal lines/yr × 250 B × 5 years | **~1.25 TB/yr (~6.25 TB / 5 yr)** |
| **Raw Usage Events** | 5B/day × 300 B (tiered to Parquet on S3 after 30d) | **~1.5 TB/day raw (~100 TB/yr Parquet)** |
| **Entitlement Cache RAM** | 100M active accounts × 200 B | **~20 GB RAM** |

### Architectural Implications
- **Control Plane vs. Data Plane Split is Mandatory:** At **250K QPS**, product entitlement checks would annihilate our transactional billing database if coupled. Because the active entitlement working set is only **20 GB**, we push state changes asynchronously into a distributed Redis/edge cache for sub-10ms reads.
- **Separate OLTP Billing from Streaming Metering:** Ingesting **200K usage events/sec** directly into PostgreSQL will choke WAL and vacuuming. Usage events must flow through Kafka + stream aggregation (Flink) and write only compacted period rollups to the billing DB.
- **Sharding + Pacing for the 1st-of-Month Spike:** A single Postgres instance handles 38 TPS effortlessly, but **1,040 TPS** of complex multi-row billing transactions—plus external PSP TPS limits (~200–500 TPS per merchant account)—will saturate connections and trigger HTTP 429s. We need **tenant/account-sharded Postgres** and a **rate-limited renewal pipeline** with multi-PSP routing.

---

## 4. Core Entities & Data Model

Financial systems live or die by their data model. Two non-negotiable rules govern every table below:
1. **Never store money as floating-point (`FLOAT`/`DOUBLE`).** Always store `BIGINT` minor units (e.g., `1999` for `$19.99`) alongside an ISO-4217 `currency_code` (accounting for 0-decimal currencies like `JPY` and 3-decimal currencies like `KWD`).
2. **Never mutate finalized financial history.** Invoices, tax snapshots, and ledger entries are **append-only**. Corrections happen exclusively via compensating **Credit Notes**, **Refunds**, or **Reversal Journal Entries**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Subscriptions, Invoices, Payment Attempts, Outbox** | **Sharded PostgreSQL** (sharded by `account_id`) | ACID transactions across subscription state + invoice + outbox; `SELECT ... FOR UPDATE SKIP LOCKED` for safe scheduling; strong unique constraints for idempotency. |
| **Immutable Double-Entry Ledger** | **PostgreSQL (Append-Only, Range-Partitioned by Month)** or **CockroachDB / TiDB** | Strict serializability / ACID balance invariants, time-partitioned archival to cold storage after 12 months, zero-update triggers enforcing immutability. |
| **Metered Usage Events** | **Kafka + Apache Flink + ClickHouse / S3 Iceberg** | High-throughput ingestion (200K EPS), exactly-once windowed deduplication, cheap cold retention for billing dispute audits. |
| **Entitlements (Read Path)** | **Redis Cluster** (backed by compact Read DB) | 20 GB working set served at 250K+ QPS with `< 5ms` p99 latency, completely isolated from billing DB maintenance or spikes. |

### Concrete Schema Outline (PostgreSQL, Sharded by `account_id`)

```sql
-- 1. Subscriptions (Mutable state machine, protected by optimistic version)
CREATE TABLE subscriptions (
  account_id           UUID        NOT NULL,  -- Shard Key
  subscription_id      UUID        NOT NULL,
  plan_version_id      UUID        NOT NULL,  -- Pinned immutable plan snapshot
  status               VARCHAR(24) NOT NULL,  -- TRIALING|ACTIVE|PAST_DUE|PAUSED|CANCELED
  quantity             INT         NOT NULL,  -- Seats / licenses
  currency_code        CHAR(3)     NOT NULL,
  billing_anchor_day   SMALLINT    NOT NULL,  -- 1..31 (preserves original anchor!)
  current_period_start TIMESTAMPTZ NOT NULL,
  current_period_end   TIMESTAMPTZ NOT NULL,
  next_billing_at      TIMESTAMPTZ,           -- Indexed for renewal scheduler
  cancel_at_period_end BOOLEAN     DEFAULT FALSE,
  version              BIGINT      NOT NULL DEFAULT 1, -- Optimistic locking
  PRIMARY KEY (account_id, subscription_id)
);
CREATE INDEX idx_sub_due ON subscriptions (next_billing_at, status)
  WHERE status IN ('ACTIVE', 'TRIALING', 'PAST_DUE');

-- 2. Invoices (Draft -> Open -> Paid | Uncollectible | Void; immutable once OPEN)
CREATE TABLE invoices (
  account_id        UUID        NOT NULL,
  invoice_id        UUID        NOT NULL,
  subscription_id   UUID        NOT NULL,
  period_start      TIMESTAMPTZ NOT NULL,
  period_end        TIMESTAMPTZ NOT NULL,
  status            VARCHAR(20) NOT NULL,  -- DRAFT|OPEN|PAID|VOID|UNCOLLECTIBLE
  subtotal_minor    BIGINT      NOT NULL,
  tax_minor         BIGINT      NOT NULL,
  total_minor       BIGINT      NOT NULL,
  amount_due_minor  BIGINT      NOT NULL,
  currency_code     CHAR(3)     NOT NULL,
  tax_snapshot_json JSONB,                 -- Frozen jurisdiction/rate at finalization
  idempotency_key   VARCHAR(128) NOT NULL, -- e.g., "inv:{sub_id}:{period_start}"
  PRIMARY KEY (account_id, invoice_id),
  UNIQUE (account_id, idempotency_key)     -- Prevents duplicate cycle invoices!
);

-- 3. Payment Attempts (One row per PSP charge attempt)
CREATE TABLE payment_attempts (
  account_id        UUID        NOT NULL,
  attempt_id        UUID        NOT NULL,
  invoice_id        UUID        NOT NULL,
  attempt_number    SMALLINT    NOT NULL,
  psp_provider      VARCHAR(32) NOT NULL,  -- STRIPE | ADYEN | BRAINTREE
  psp_txn_id        VARCHAR(128),          -- External reference once returned
  payment_token_id  UUID        NOT NULL,  -- Opaque vaulted token (PCI-safe)
  amount_minor      BIGINT      NOT NULL,
  currency_code     CHAR(3)     NOT NULL,
  status            VARCHAR(24) NOT NULL,  -- PENDING|PROCESSING|SUCCEEDED|SOFT_FAIL|HARD_FAIL|AMBIGUOUS
  idempotency_key   VARCHAR(128) NOT NULL, -- "pay:{invoice_id}:{attempt_number}"
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (account_id, attempt_id),
  UNIQUE (account_id, invoice_id, attempt_number)
);

-- 4. Double-Entry Ledger (Append-only, partitioned by posted_at month)
-- Invariant: SUM(debit) == SUM(credit) for every journal_id
CREATE TABLE ledger_entries (
  journal_id      UUID        NOT NULL,
  entry_seq       SMALLINT    NOT NULL,
  account_id      UUID        NOT NULL,
  ledger_account  VARCHAR(64) NOT NULL, -- e.g., AR:acct, CASH:stripe, DEFERRED_REV, TAX_PAYABLE
  direction       CHAR(1)     NOT NULL, -- 'D' (Debit) or 'C' (Credit)
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code   CHAR(3)     NOT NULL,
  ref_type        VARCHAR(32) NOT NULL, -- INVOICE|PAYMENT|REFUND|CREDIT_NOTE|REV_REC
  ref_id          UUID        NOT NULL,
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (posted_at, journal_id, entry_seq)
) PARTITION BY RANGE (posted_at);

-- 5. Transactional Outbox (Same shard & transaction as domain writes)
CREATE TABLE outbox_events (
  event_id      UUID        PRIMARY KEY,
  account_id    UUID        NOT NULL,
  topic         VARCHAR(64) NOT NULL,
  payload       JSONB       NOT NULL,
  published_at  TIMESTAMPTZ,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

> **Why `plan_version_id` is pinned:** When Adobe or Salesforce raises a plan price from $49 to $59, existing subscribers are often grandfathered until a specific migration date. Pinning immutable plan versions guarantees renewals never accidentally overcharge grandfathered cohorts.

---

## 5. API & System Interface Contract

All mutating APIs require an `Idempotency-Key` header (stored with request hash + response body for 24–72h) and a tenant/account auth token (`Authorization: Bearer <JWT>`).

### 1. Create Subscription (Checkout / Provisioning)
```http
POST /v1/subscriptions
Idempotency-Key: sub_create_acct99_8f7a2c
X-Tenant-Id: tenant_acme
```
**Request:**
```json
{
  "account_id": "acct_9901",
  "plan_version_id": "plan_pro_monthly_v3",
  "quantity": 25,
  "payment_token_id": "pm_tok_visa_4242",
  "trial_days": 14,
  "coupon_code": "ANNUAL20"
}
```
**Response (`201 Created`):**
```json
{
  "subscription_id": "sub_7712",
  "status": "TRIALING",
  "current_period_start": "2026-12-20T00:00:00Z",
  "current_period_end": "2027-01-03T00:00:00Z",
  "latest_invoice_id": null,
  "version": 1
}
```

### 2. Mid-Cycle Plan Upgrade / Seat Change (With Proration Preview & Execution)
```http
PATCH /v1/subscriptions/{subscription_id}
Idempotency-Key: sub_upd_7712_v4
If-Match: "version-3"
```
**Request:**
```json
{
  "plan_version_id": "plan_enterprise_monthly_v2",
  "quantity": 40,
  "proration_behavior": "CREATE_PRORATIONS_AND_INVOICE_NOW",
  "effective_at": "2026-12-20T05:45:00Z"
}
```
*(Clients can also call `POST /v1/subscriptions/{id}/preview` with the same body to display exact proration line items + estimated tax before the user clicks confirm.)*

### 3. Ingest Metered Usage Events (High-Throughput Batch)
```http
POST /v1/metering/events:batch
```
**Request:**
```json
{
  "events": [
    {
      "event_id": "evt_uuid_98123",
      "account_id": "acct_9901",
      "subscription_id": "sub_7712",
      "metric_code": "ai_tokens_1k",
      "value": 450,
      "timestamp": "2026-12-20T05:44:12Z"
    }
  ]
}
```
*Returns `202 Accepted` immediately after Kafka durable ACK. `event_id` acts as the deduplication key.*

### 4. Low-Latency Entitlement Check (Product Data Plane — gRPC / Internal REST)
```http
GET /internal/v1/entitlements/{account_id}
```
**Response (`200 OK`, `< 10ms` p99):**
```json
{
  "account_id": "acct_9901",
  "active": true,
  "grace_period_until": null,
  "plan_tier": "ENTERPRISE",
  "entitled_seats": 40,
  "features": ["sso", "audit_logs", "priority_support"],
  "etag": "ent_v42"
}
```

### 5. PSP Webhook Ingress (Async Payment Settlement / Disputes)
```http
POST /v1/webhooks/psp/{provider}
X-PSP-Signature: t=1797745513,v1=9f8e...
```
*Verifies HMAC signature + timestamp replay window (`<= 5 min`), persists raw payload durably to Kafka/DB keyed by `(provider, external_event_id)`, and returns `200 OK` in `< 100ms` before async processing.*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture cleanly separates three planes: the **Subscription & Billing Control Plane** (ACID Postgres shards + Outbox), the **Streaming Metering Pipeline** (Kafka + Flink), and the **Entitlement Read Plane** (Redis + compact Read DB).

```text
                       +----------------------------+
                       | API Gateway / Edge Auth    |
                       | (TLS, Rate Limit, Idemp)   |
                       +-------------+--------------+
                                     |
          +--------------------------+--------------------------+
          |                          |                          |
          v                          v                          v
+---------+--------+       +---------+--------+       +---------+--------+
| Subscription Svc |       |  Metering Ingest |       | Webhook Ingress  |
| (CRUD, Prorate)  |       |  (Batch -> Kafka)|       | (HMAC + Dedup)   |
+---------+--------+       +---------+--------+       +---------+--------+
          |                          |                          |
          v                          v                          |
+---------+--------+       +---------+--------+                 |
| Sharded PG DB    |       | Kafka: usage.raw |                 |
| (Subs, Invoices, |       +---------+--------+                 |
|  Outbox Table)   |                 |                          |
+---------+--------+                 v                          |
          |                +---------+--------+                 |
          | CDC/Relay      | Flink Aggregator |                 |
          v                | (Dedup + Rollup) |                 |
+---------+--------+       +---------+--------+                 |
| Kafka Event Bus  |<----------------+                          |
+--+------+-----+--+                                            |
   |      |     |                                               |
   |      |     +-------------------------------+               |
   v      v                                     v               |
+--+------+--------+   +-----------------+   +--+-------------+ |
| Invoicing Engine |<--+ Sharded Renewal |   | Entitlement    | |
| (Tax, Proration, |   | Scheduler       |   | Service        | |
|  PDF, Finalize)  |   | (Time Partitions|   | (Redis + Read) | |
+--------+---------+   +-----------------+   +----------------+ |
         |                                                      |
         v                                                      |
+--------+---------+   +-----------------+                      |
| Immutable Ledger |   | Payment Gateway |<---------------------+
| (Double-Entry)   |   | Orchestrator    |
+------------------+   | (Dunning, Vault)|
                       +--------+--------+
                                |
                   +------------+------------+
                   v                         v
            +------+------+           +------+------+
            | PSP A       |           | PSP B       |
            | (Stripe /   |           | (Adyen /    |
            |  Braintree) |           |  Chase)     |
            +-------------+           +-------------+
```

### Write Path Walkthrough (Automated Monthly Renewal)
1. **Trigger:** The **Sharded Renewal Scheduler** claims subscriptions on each DB shard whose `next_billing_at <= NOW()` using lease locks.
2. **Draft & Usage Seal:** The **Invoicing Engine** creates a `DRAFT` invoice keyed by `inv:{sub_id}:{period_start}`. If the subscription has metered components, it fetches the closed-window rollup from the Metering Store (after the late-event watermark passes).
3. **Tax & Finalization:** The Invoicing Engine calls the external Tax Service (e.g., Avalara/Vertex), freezes the tax snapshot on the invoice, transitions it to `OPEN`, writes the Accounts Receivable + Deferred Revenue entries to the **Immutable Ledger**, and inserts an `invoice.opened` event into the **Outbox**—all in one local shard ACID transaction.
4. **Payment Execution:** The **Payment Gateway Orchestrator** consumes `invoice.opened`, fetches the tokenized card from the PCI Vault, records a `PROCESSING` row in `payment_attempts`, and invokes the optimal PSP with deterministic idempotency key `pay:{invoice_id}:1`.
5. **Settlement & Sync:** On PSP approval (synchronously or via **Webhook Ingress**), the Orchestrator marks the attempt `SUCCEEDED`, marks the invoice `PAID`, advances `current_period_end` and `next_billing_at`, posts the Cash/AR double-entry ledger entries, and emits `subscription.renewed` via Outbox. The **Entitlement Service** consumes this event and updates Redis.

### Read Path Walkthrough (Product Entitlement Check)
1. A downstream product microservice (e.g., Adobe Photoshop license check or Salesforce API router) calls `GET /internal/v1/entitlements/{account_id}`.
2. The **Entitlement Service** serves the response directly from **Redis Cluster** (`< 5ms` p99).
3. On cache miss, it falls back to its own compact **Entitlement Read DB** (populated asynchronously from Kafka events, never hitting the billing shards), repopulates Redis with a TTL + version stamp, and returns.
4. Even during a complete billing DB outage or 1st-of-month renewal storm, product access remains 99.99% available.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture works smoothly at 38 TPS. But real-world production billing breaks under five specific stress scenarios. Let's dissect each wall and engineer around it.

---

### Deep Dive 1: Time-Driven Renewal Scheduling & The "1st-of-the-Month" Thundering Herd

#### The Bottleneck & Failure Scenario
Renewals are not uniform. Enterprise contracts start on the 1st of the month, and promo spikes create massive renewal cliffs. If 15 million subscriptions have `next_billing_at = 2027-01-01T00:00:00Z`, naive cron workers wake up simultaneously, query the same DB rows (duplicate workers racing), hammer the Tax API, and trigger instant `HTTP 429 Too Many Requests` bans from Stripe/Adyen. Worse, calendar math is full of landmines: a customer who subscribes on **Jan 31** must renew on **Feb 28**, then **Mar 31** (not Mar 28!), while respecting customer timezone midnight and Daylight Saving Time.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Centralized Cron + DB Scan** | Simple to implement. | Single point of contention; table lock storms; hard to shard or throttle cleanly. | Early-stage startups (<50K subs). |
| **B. Delay Queues (SQS / RabbitMQ / Kafka Delay)** | Push-based, low DB polling. | Hard to cancel/reschedule when a user upgrades/cancels mid-month; SQS max delay is 15 min (requires hacky re-enqueue loops). | Short delays (minutes/hours), e.g., dunning backoff. |
| **C. Durable Workflow Engine (Temporal)** | Built-in durable timers, retries, state history per subscription. | High cluster memory/cost for 100M long-lived idle workflows; harder to run ad-hoc SQL queries across cohorts. | Complex enterprise B2B multi-step approvals & dunning orchestration. |
| **D. Sharded DB Poller (`SKIP LOCKED`) + Paced Kafka Queue** | Directly reflects live cancellations/changes; horizontally scales per DB shard; Kafka decouples claim rate from PSP execution rate. | Requires careful lease timeouts and indexing on `(next_billing_at, status)`. | **Chosen for Core Renewals** (100M+ scale). |

#### Concrete Mechanics
1. **Preserve Anchor Day + Deterministic Jitter:** Store `billing_anchor_day = 31` separately from `next_billing_at`. Compute the next cycle as `MIN(billing_anchor_day, last_day_of_target_month)` in the customer's billing timezone. To break midnight thundering herds, apply deterministic hash jitter (`hash(account_id) % 3600` seconds) within a permitted collection window (e.g., 00:00–04:00 local time) while keeping the invoice's logical `period_start` pinned cleanly to `00:00:00`.
2. **Shard-Local Claim with Fencing Lease:** Each Postgres shard runs a lightweight Scheduler Worker that claims batches of 500 due subscriptions using `FOR UPDATE SKIP LOCKED` and stamps a `lease_until = NOW() + 5 min` with a monotonically increasing `lease_epoch`. If a worker crashes mid-batch, the lease expires and another worker safely re-claims it.
3. **Token-Bucket Pacing into PSPs:** Claimed renewals are published to a partitioned Kafka topic (`billing.renewal.due`). Downstream Payment Workers consume through a **per-PSP distributed Token Bucket** (Redis/Envoy rate limiter) matched to contracted PSP TPS quotas (e.g., 400 TPS Stripe, 400 TPS Adyen). High-priority interactive checkouts get a dedicated high-priority lane so background renewals never starve live sign-ups.

```text
[Shard N: Postgres]  --SKIP LOCKED (batch 500)-->  [Scheduler Worker]
                                                           |
                                              (Outbox / Publish Job)
                                                           v
                                               [Kafka: renewal.due]
                                                           |
                         +---------------------------------+
                         | (Priority Lanes: Live Checkout > Renewal > Dunning)
                         v
              [Token-Bucket Rate Limiter]  <-- Respects PSP TPS Quota
                         |
           +-------------+-------------+
           v                           v
   [PSP A: 400 TPS max]        [PSP B: 400 TPS max]
```

---

### Deep Dive 2: Exactly-Once Charging & Handling Ambiguous PSP Failures

#### The Bottleneck & Failure Scenario
Consider the deadliest failure mode in payments:
1. Payment Orchestrator sends `POST /charges ($99)` to Stripe.
2. Stripe **successfully charges the customer's card**.
3. Before Stripe's HTTP `200 OK` reaches our server, a network blip drops the connection (`504 Gateway Timeout`), or our worker pod gets OOM-killed.
4. When the orchestrator retries, did the first charge succeed or never arrive? Without airtight idempotency and state transitions, we either charge the customer twice or give away a free month.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Distributed 2PC (XA Transactions)** | Atomic across services in theory. | Impossible with external HTTP PSPs (PSPs don't participate in 2PC); blocks locks on failure. | Never for external payments. |
| **B. Stateless Retries (New UUID per Retry)** | Simple client code. | Guaranteed double-charges on network timeouts. | Unacceptable in FinTech. |
| **C. Pre-Committed Attempt Row + Deterministic Idempotency Key + Outbox + Active Status Polling** | Zero double-charges even across pod crashes; clean recovery from `504` timeouts; works with every modern PSP. | Requires disciplined state machine and async reconciliation sweep for `AMBIGUOUS` rows. | **Chosen Approach** (Industry standard at Stripe/Amazon/Adyen). |

#### Concrete Mechanics
1. **Write-Ahead Intent Before Network Call:** Before touching the PSP, commit a `payment_attempts` row with `status = 'PROCESSING'` and a **deterministic idempotency key** derived strictly from business identity: `idempotency_key = "pay:{invoice_id}:{attempt_number}"` (never a random UUID generated in memory!).
2. **Idempotent External Call:** Pass `idempotency_key` in the PSP's `Idempotency-Key` header. If the worker crashes after sending and a replacement worker retries `attempt_number = 1`, it generates the exact same key; the PSP deduplicates it and returns the cached result of the original charge instead of charging twice.
3. **Resolving `AMBIGUOUS` Timeouts:** If the PSP returns `5xx` or times out, transition the attempt to `AMBIGUOUS` (never `FAILED`!). Do **not** increment `attempt_number` or try another card yet! A background **Status Inquiry Worker** polls the PSP (`GET /charges?idempotency_key=...`) or waits for the PSP webhook to settle `AMBIGUOUS -> SUCCEEDED | SOFT_FAIL | HARD_FAIL`. Only after definitive failure confirmation is `attempt_number = 2` permitted.

```text
                    +-----------+
                    |  PENDING  |
                    +-----+-----+
                          | (Commit row w/ key="pay:{inv}:{n}" BEFORE HTTP)
                          v
                   +------+-------+
         +---------+  PROCESSING  +---------+
         |         +------+-------+         |
         | 200 OK         | 504 / Timeout   | 402 Decline
         v                v                 v
   +-----+-----+   +------+------+   +------+------+
   | SUCCEEDED |   |  AMBIGUOUS  |   | SOFT / HARD |
   +-----------+   +--+-------+--+   |    FAIL     |
         ^            |       |      +-------------+
         |            |       |             ^
         +------------+       +-------------+
           (Webhook or PSP Status Poll resolves truth;
            NEVER spawn attempt n+1 while AMBIGUOUS!)
```

---

### Deep Dive 3: Mid-Cycle Proration, Concurrency Races & Double-Entry Accounting

#### The Bottleneck & Failure Scenario
Two gnarly issues collide in SaaS subscription changes (especially Salesforce/Adobe enterprise seat plans):
1. **Proration & Mutability Trap:** A customer on a `$30/mo` plan upgrades to a `$90/mo` plan at 12:00 PM on Day 10 of a 30-day cycle, then adds 5 seats on Day 20, then requests a partial refund on Day 25. If you simply overwrite `invoice.amount` or maintain a single mutable `account.balance` column, any bug or audit request leaves you unable to prove *why* a customer owes `$X`, violating SOX and ASC 606 revenue recognition rules.
2. **The Upgrade-vs-Renewal Race Condition:** At `23:59:59`, the Renewal Scheduler begins generating next month's `$30` invoice while the customer simultaneously clicks "Upgrade to $90 Enterprise" in the web UI. Without serialization, both transactions read `plan = $30`, creating duplicate or contradictory invoices.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Mutable Balance Column + Overwrite Invoices** | Fewer tables and joins. | Destroys audit history; impossible to reconcile ASC 606 deferred revenue; silent corruption on race conditions. | Never in production billing. |
| **B. Event Sourcing Only (Replay events to compute balance)** | Full history preserved. | Slow balance lookups; painful to enforce synchronous accounting invariants (Debits == Credits). | Analytics/audit logs, not primary OLTP ledger. |
| **C. Immutable Invoice Adjustments + Double-Entry Ledger + Row-Level Subscription Versioning** | Mathematically auditable (`SUM(D) == SUM(C)`); clean ASC 606 revenue schedules; eliminates upgrade/renewal races cleanly. | Slightly higher write amplification (4–6 ledger rows per event) and schema discipline. | **Chosen Approach** (FinTech & Enterprise SaaS gold standard). |

#### Concrete Mechanics
1. **Serializing Concurrent Mutations:** Every mutation to a subscription—whether a user upgrade, cancellation, or automated renewal—acquires a row-level lock (`SELECT ... FROM subscriptions WHERE account_id = $1 AND subscription_id = $2 FOR UPDATE`) and checks `version = expected_version` (optimistic locking on API requests via `If-Match`). Because all subscription + invoice rows live on the same `account_id` shard, this serialization is a fast, local single-shard ACID transaction.
2. **Exact Second-Level Proration Formula:**
   - Unused time credit on old plan: `credit = -ROUND(old_price * (remaining_sec / total_period_sec))`
   - Remaining time charge on new plan: `charge = +ROUND(new_price * (remaining_sec / total_period_sec))`
   - Always compute in integer minor units using banker's rounding (half-to-even) to prevent fractional cent drift.
   - Emit two explicit immutable invoice line items (credit line + charge line) rather than one opaque net number—essential for customer invoices and tax recalculation (tax rules often treat credit notes differently from new charges!).
3. **Double-Entry Ledger & ASC 606 Revenue Recognition:** When a customer pays `$120` upfront for an annual plan, we do **not** recognize `$120` of revenue immediately; we owe 12 months of service (a liability called **Deferred Revenue**):

```text
Event 1: Annual Invoice Finalized ($120 + $12 Tax = $132)
  DR Accounts Receivable (acct_99)      $132.00
    CR Deferred Revenue                           $120.00
    CR Sales Tax Payable                           $12.00

Event 2: PSP Payment Captured ($132 gross, $3.80 PSP fee)
  DR Cash Clearing (Stripe)             $128.20
  DR PSP Processing Fee Expense           $3.80
    CR Accounts Receivable (acct_99)              $132.00

Event 3: Monthly Revenue Recognition Job (Month 1 of 12)
  DR Deferred Revenue                    $10.00
    CR Earned Subscription Revenue                 $10.00
```
Every journal entry is strictly balanced (`SUM(DR) == SUM(CR)`), append-only, and tied by `ref_id` to its originating invoice or payment attempt.

---

### Deep Dive 4: Smart Dunning, Retries & Entitlement Grace Periods

#### The Bottleneck & Failure Scenario
Up to **20–40% of SaaS churn is involuntary**—expired cards, temporary bank NSF (insufficient funds), or over-zealous issuer fraud blocks. If you revoke access the instant a renewal fails, you infuriate paying enterprise customers. If you retry blindly every hour, card networks (Visa/Mastercard) hit you with **Excessive Retry Penalties** (fine per attempt beyond ~15 retries in 30 days) and issuers permanently block your merchant ID. And if a customer logs in to update their card at the exact millisecond a scheduled retry fires, you risk a **concurrent double-charge**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fixed Naive Retries (e.g., Every 24h × 10)** | Trivial to code. | Hits card network retry fines; poor recovery rate (misses payday cycles); wastes PSP fees on hard declines. | Toy systems only. |
| **B. Immediate Hard Cancel on Failure** | Zero bad debt exposure. | Massive involuntary churn; terrible enterprise UX. | Prepaid anonymous burner services. |
| **C. Decline-Aware Smart Dunning + Account Updater + Grace Window** | Recovers 40–60% of failed renewals; respects card network limits; zero UX disruption during grace period. | Requires decline-code taxonomy, webhook race protection, and decoupled entitlement grace state. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Decline Code Taxonomy:** Map PSP-specific decline codes into two canonical buckets:
   - **Hard Declines** (`stolen_card`, `card_not_supported`, `do_not_honor_permanent`, `account_closed`): **Stop automatic retries immediately** (0 wasted fees, avoid network fines). Trigger urgent "Update Payment Method" email/in-app banner.
   - **Soft Declines** (`insufficient_funds`, `issuer_unavailable`, `velocity_limit`): Retry using **Smart Dunning** windows—e.g., Day +1 (issuer blip), Day +3, Day +7, and **Payday-aligned** (1st/15th of month) or local business hours, capped strictly below Visa/Mastercard retry limits (max 4–6 retries over 14 days).
2. **Card Network Account Updater & Network Tokens:** Integrate with Visa/Mastercard Account Updater and store **Network Tokens** instead of raw PANs so expired or reissued cards auto-update seamlessly without customer intervention.
3. **Preventing Manual-Retry vs. Dunning Races:** Before any retry (automated dunning OR customer clicking "Pay Now"), acquire a row lock on `invoices` (`SELECT ... FOR UPDATE`). If `status == 'PAID'` or an active `payment_attempt` is in `PROCESSING`/`AMBIGUOUS`, reject/skip the duplicate attempt cleanly.
4. **Decoupled Grace Period State Machine:**

```text
  [ACTIVE] --(Renewal Fails)--> [PAST_DUE (Grace: 7 days)]
     ^                             |  |
     |  (Retry / Card Update OK)   |  +--> Entitlements stay ACTIVE
     +-----------------------------+       + show in-app billing banner
                                   |
                        (Grace Exhausted)
                                   v
                         [PAST_DUE (Restricted)] --> Entitlements -> READ_ONLY
                                   |
                       (Dunning Exhausted: Day 21)
                                   v
                      [UNCOLLECTIBLE / CANCELED] --> Entitlements -> REVOKED
```

---

### Deep Dive 5: Hybrid Usage Metering & 3-Way Financial Reconciliation

#### The Bottleneck & Failure Scenario
Two enterprise realities break naive billing systems at Amazon/Microsoft/Salesforce scale:
1. **Usage Metering Skew & Late Events:** Metered products emit **200K events/sec** with network retries (duplicates) and mobile/edge offline buffers (late-arriving events up to hours after period close). If you finalize an invoice at `00:00:01` sharp, you drop late usage; if you process duplicate events, you overbill enterprise customers.
2. **Silent Financial Drift:** Even with strong idempotency, reality drifts—PSPs issue unannounced chargebacks, FX rates fluctuate between authorization and settlement, bank deposits batch multiple days together, or a webhook gets dropped during a PSP outage. Without automated reconciliation, finance discovers a `$500K` hole at quarter-end close.

#### Trade-Off Matrix (Metering Aggregation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct SQL `INSERT` + `SUM()` at Invoice Time** | Simple mental model. | Collapses under 200K EPS write load; massive table scans at month-end. | <1K EPS startups. |
| **B. Streaming Dedup + Windowed Rollup (Kafka + Flink)** | Linear horizontal scale; sub-minute usage dashboards; handles late events via watermarks; cheap S3 Iceberg archive for disputes. | Operational complexity of stateful streaming (RocksDB state checkpoints). | **Chosen Approach** (Enterprise SaaS & Cloud). |

#### Concrete Mechanics
1. **Exactly-Once Usage Metering Pipeline:**
   - Partition Kafka (`usage.raw`) by `account_id`.
   - **Flink** maintains a RocksDB deduplication state keyed by `(account_id, event_id)` over a rolling 7-day window to drop duplicate producer retries.
   - Flink emits hourly rolled-up aggregates (`account_id, metric_code, hour_bucket, sum_value`) into a **Metering Rollup Store** (ClickHouse/Postgres) while archiving raw events to **S3 Iceberg/Parquet** for line-by-line customer dispute audits.
   - **Invoice Grace Watermark:** Delay metered invoice finalization by a configurable **ingestion grace window** (e.g., 1–2 hours past period end) to catch straggler events. Any ultra-late events arriving after finalization are transparently rolled into the *next* billing cycle as a `prior_period_adjustment` line item (never mutating the closed invoice).
2. **Automated Daily 3-Way Reconciliation:**
   Every night (T+1), the **Reconciliation Engine** compares three independent sources of truth:

```text
[1. Internal Ledger]      [2. PSP Settlement Files]     [3. Bank Statements]
 (Our Postgres DB)         (Stripe/Adyen SFTP/API)       (MT940 / BAI2 Feed)
         |                           |                            |
         +-------------+-------------+--------------+-------------+
                       v                            v
           [Match by psp_txn_id &        [Match payout_batch_id &
            net amount + currency]        settled bank deposit]
                       |                            |
                       +-------------+--------------+
                                     v
                        [Discrepancy Triage Queue]
                         - Missing webhook? -> Auto-backfill & replay
                         - Chargeback/FX diff? -> Post adjustment journal
                         - True mismatch (> $0.01)? -> Page FinOps + Freeze
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Primary PSP Outage (e.g., Stripe down 2 hrs)** | Renewals fail; live sign-ups blocked; retries pile up. | **Circuit Breaker** trips after error threshold; live checkouts fail over via **Multi-PSP Orchestrator** (using portable Network Tokens) to secondary PSP (Adyen); background renewals pause consumption from Kafka (backpressure) until PSP recovers. |
| **Tax Engine Timeout (Avalara 503)** | Invoices stuck in `DRAFT` or billed with $0 tax (legal liability!). | Never bill $0 tax on error. Keep invoice in `DRAFT`, retry with exponential backoff + jitter; optionally maintain a **cached fallback tax rate table** (US state/EU VAT baselines) only if legally approved, flagging invoices for post-reconciliation. |
| **Billing DB Primary Shard Crash** | Renewals & subscription edits for 1/N accounts stall. | Multi-AZ **synchronous standby replica** (`RPO = 0`, automated failover `< 30s`); Entitlement Read Plane (Redis + Read DB) continues serving 100% of product traffic unaffected. |
| **Dropped / Out-of-Order PSP Webhooks** | Paid invoices stay `OPEN`, triggering erroneous dunning or access revocation. | Every webhook handler is **idempotent & monotonic** (ignore stale transitions like `PENDING` after `SUCCEEDED`). A periodic **Reconciliation Poller** sweeps `PROCESSING`/`AMBIGUOUS` attempts older than 10 min directly against the PSP API. |
| **Duplicate Kafka Delivery / Consumer Rebalance** | Double ledger entries or double emails. | Consumers enforce DB `UNIQUE` constraints (`(account_id, idempotency_key)` on invoices, `journal_id` on ledger, `(event_id)` on notification log). |

### Resiliency Patterns
- **Bulkheads (Queue Isolation):** Isolate Kafka topics and worker pools by priority: `Tier 0` (Live Customer Checkouts & Card Updates) -> `Tier 1` (Active Renewals) -> `Tier 2` (Dunning Retries & PDF/Email Generation). A 1st-of-month renewal backlog can never slow down a new customer signing up.
- **Dead-Letter Queues (DLQs) with Automated Replay Tooling:** Poison-pill invoices (e.g., corrupted tax jurisdiction code) route to a DLQ after bounded retries so they never block partition progress; FinOps gets an alert with one-click replay once fixed.
- **Kill Switches / Billing Circuit Breakers:** Global anomaly guardrails automatically **halt automated charging** if refund rate, decline rate, or total billed dollar volume deviates >3σ from the rolling forecast (preventing a bad pricing bug from charging 10M users `$9,999` instead of `$9.99`).

### Observability, Security & Compliance
- **Golden SLIs / Alerts:**
  - *Correctness (P0 Page):* Ledger imbalance count (`SUM(DR) != SUM(CR)` must always be `0`), duplicate `psp_txn_id` count (`0`), unresolved `AMBIGUOUS` attempts older than 30 min, and 3-way reconciliation unmatched dollar delta.
  - *Health:* Renewal lag (`NOW() - oldest_unprocessed_due_at`), PSP authorization approval rate by BIN/region, entitlement propagation lag (`p99 < 5s`), and DLQ depth.
- **Distributed Tracing:** Propagate a single `billing_trace_id` from Renewal Scheduler -> Invoicing -> Outbox -> Payment Orchestrator -> PSP `metadata` -> Webhook callback so engineers can debug any single invoice lifecycle in seconds.
- **PCI-DSS & Audit Security:** Raw card details hit client-side SDKs (Stripe Elements / PCI Vault iframe) and never touch our billing application servers. Internal services handle only opaque `payment_token_id`s. All pricing catalog edits, manual credit notes, and refund overrides require RBAC + dual-approval above dollar thresholds and write immutable actor audit logs.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle multi-currency pricing and FX fluctuations for global SaaS (e.g., Adobe/Microsoft)?**
> Store prices explicitly per currency in the immutable `plan_version` (localized pricing like `$10 USD` / `€9.99 EUR` / `¥1,500 JPY` rather than live FX conversion, which confuses customers with fluctuating bills). Store every invoice and ledger posting in **both** the transaction currency (`EUR`) and the company's reporting currency (`USD`) using the frozen daily ECB/central-bank spot rate at invoice finalization. Any FX difference between invoice date and bank settlement date is posted to a dedicated `FX_GAIN_LOSS` ledger account during reconciliation.

**Q2: What happens if a buggy deploy accidentally bills 500,000 customers 10x the right amount?**
> First, our **Billing Anomaly Circuit Breaker** compares batch dollar volume against the expected forecast (`expected_mrr_for_cohort`) before dispatching charges, catching macro pricing bugs *before* hitting the PSP. If some charges still slip through, we never delete or overwrite invoices: we run a controlled, rate-limited **Batch Remediation Job** that issues immutable Credit Notes for the 9x delta, triggers partial PSP refunds (with deterministic `refund:{invoice_id}` idempotency keys), posts reversing ledger journals, and notifies affected customers.

**Q3: How do you test time-dependent billing logic (trials, annual renewals, leap years, 21-day dunning) without waiting months?**
> Never call `System.currentTimeMillis()` or `NOW()` directly inside domain logic. Inject a **`Clock` abstraction** (and support isolated **Test Clocks** per sandbox account, just like Stripe Test Clocks). Advancing a Test Clock from `Jan 31` to `Feb 28` to `Mar 31` replays the exact scheduler, proration, tax, and dunning state machines end-to-end in seconds.

**Q4: How do you support complex Enterprise B2B contracts (Net-30 wire/ACH invoices, custom PO numbers, ramp pricing, parent-child consolidated billing)?**
> Decouple **Invoice Generation** from **Collection Method**. Add `collection_method = CHARGE_AUTOMATICALLY | SEND_INVOICE (net_days: 30)` on the subscription. For consolidated billing (a parent enterprise paying for 50 child departments), attach a `billing_account_id` distinct from `entitlement_account_id`, grouping child subscription charges onto one parent invoice. For ramp deals (Year 1: $10/seat, Year 2: $15/seat), model a `subscription_schedule` with ordered immutable phases that transition cleanly at phase boundaries.

**Q5: What if a customer disputes a charge (chargeback) through their bank 45 days later?**
> The PSP sends a `charge.dispute.created` webhook. We immediately post a **Dispute Hold** double-entry journal (`DR Dispute Receivable / CR Cash` + `DR Chargeback Fee`), mark the invoice as `DISPUTED`, attach our automated evidence bundle (usage logs from S3 Iceberg, login timestamps, invoice PDF, ToS acceptance), and optionally trigger a fraud policy to suspend entitlements until resolved. If won, we post a reversal journal; if lost, we write it off to `BAD_DEBT_EXPENSE`.

**Q6: How do you prevent a single "whale" enterprise tenant emitting 50K usage events/sec from starving smaller tenants in the metering pipeline?**
> Avoid partitioning Kafka solely by `account_id` for mega-tenants (hot partition skew). Use **salted partitioning** (`account_id#salt_0..N`) for flagged high-volume tenants in the raw ingestion topic, perform pre-aggregation per salt bucket in Flink, and run a second-stage keyed rollup by `account_id` before writing to the Rollup Store—paired with per-tenant ingress rate limits and bulkhead quotas.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Control Plane** (ACID Billing + Outbox), **Metering Plane** (Kafka + Flink), and **Data Plane** (Redis Entitlements `< 10ms`). |
| **Primary Storage & Sharding** | **PostgreSQL sharded by `account_id`** (co-locates subscription, invoices, attempts, and outbox for single-shard ACID locks). |
| **Money & Accounting** | `BIGINT` minor units + ISO-4217 currency; **append-only Double-Entry Ledger** (`SUM(DR) == SUM(CR)`); ASC 606 Deferred -> Earned Revenue. |
| **Renewal Scheduling** | Shard-local `FOR UPDATE SKIP LOCKED` + lease fencing + deterministic jitter -> Kafka -> **Per-PSP Token Bucket** rate limiter. |
| **Exactly-Once Charging** | Pre-commit `PROCESSING` attempt row with deterministic key `pay:{invoice_id}:{attempt_no}` BEFORE HTTP call; resolve `AMBIGUOUS` via poll/webhook. |
| **Concurrency & Proration** | `SELECT ... FOR UPDATE` + optimistic `version` on subscription; immutable credit + charge proration lines; frozen tax snapshots. |
| **Dunning & Churn** | Hard decline -> stop immediately; Soft decline -> payday-aware smart retries (capped under Visa/MC limits) + Network Account Updater + Grace Period. |
| **Truth Verification** | Daily automated **3-Way Reconciliation** (Internal Ledger vs. PSP Settlement vs. Bank Statement) + Billing Anomaly Circuit Breakers. |
