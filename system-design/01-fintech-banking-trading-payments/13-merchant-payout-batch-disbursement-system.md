# Design a Merchant Payout & Batch Disbursement System

> **Target Context:** FinTech & Payments (Stripe, Intuit, Amazon, JPMorgan Chase)

---

## 1. Problem Overview & Core Architectural Tension

A Merchant Payout & Batch Disbursement System moves settled funds from a platform's pooled custodial bank accounts (FBO — *For Benefit Of*) out to millions of merchants, marketplace sellers, gig workers, and payroll recipients across global banking rails. Whereas payment acceptance collects money *into* the platform, disbursement pushes real, often irreversible money *out* through both scheduled batch clearing networks (ACH/NACHA, SEPA, UK Faster Payments) and 24/7 real-time rails (FedNow, RTP, Push-to-Card).

Three core architectural tensions make disbursement systems uniquely unforgiving at scale:

1. **Irreversible Outbound Money Movement vs. At-Least-Once Infrastructure:** If an inbound card charge accidentally fires twice, you can issue a refund. If a NACHA batch file is transmitted twice to an Originating Depository Financial Institution (ODFI) or a FedNow transfer duplicates after an HTTP `504`, cash leaves your FBO account irreversibly—causing direct principal loss, overdrafts, and regulatory breaches.
2. **Millisecond Balance Volatility vs. Rigid Bank Cutoff Windows:** A merchant's withdrawable balance changes continuously as card captures clear, rolling reserves unlock, refunds post, and risk engines freeze suspicious accounts. Yet legacy bank clearing networks impose hard daily deadlines (e.g., 16:00 ET Same-Day ACH) where millions of balances must be snapshotted, OFAC-screened, netted, and serialized into fixed-width bank files in minutes.
3. **Fragmented Multi-Rail & Multi-Bank Treasury vs. Unified Payout SLAs:** Outbound payouts span heterogeneous rails with incompatible semantics—T+1 batch files vs. 5-second synchronous APIs, asynchronous T+2 NACHA returns, per-rail dollar caps, and separate prefunded bank accounts. Without real-time liquidity forecasting and automated inter-bank sweeps, a Friday payout surge will either bounce an entire bank file or trap billions in idle float.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Available-for-Payout Ledger & Hold Engine:** Maintain real-time, double-entry sub-balances per merchant (`PENDING`, `RESERVE`, `AVAILABLE`, `IN_TRANSIT`, `NEGATIVE_RECOVERY`) incorporating clearing windows, rolling reserves, and fraud/dispute holds.
2. **Scheduled & On-Demand Instant Payouts:** Execute automated daily/weekly/monthly sweeps alongside 24/7 merchant-initiated instant payouts (FedNow, RTP, Visa Direct / Mastercard Send) with transparent fee calculation.
3. **Multi-Rail Routing & Cutoff Batch Assembly:** Select the optimal settlement rail per disbursement by corridor, urgency, cost, and bank capability; assemble compliant fixed-width NACHA and ISO 20022 (`pain.001`) files deterministically before ODFI cutoffs.
4. **Bank Return Processing & Negative Balance Recovery:** Ingest asynchronous return files (NACHA `R01`/`R03`/`R04`, Notifications of Change) and post-payout chargebacks, reverse ledger state, disable invalid bank destinations, and recover negative balances automatically.
5. **Treasury Liquidity Forecasting & FBO Sweep Orchestration:** Forecast net outbound cash obligations by bank, rail, and currency ahead of cutoffs and orchestrate inter-bank sweeps (Fedwire / book transfers) to ensure funded payout accounts.
6. **Sanctions Screening & 3-Way Reconciliation:** Screen payouts against OFAC/sanctions lists pre-dispatch, enforce FBO fund segregation, and reconcile internal payout ledgers against ODFI acknowledgments and daily bank statements (BAI2/MT940).

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **Zero duplicate disbursements** (deterministic idempotency from payout instruction through NACHA trace numbers) and **zero unbacked FBO overdrafts**. |
| **Consistency Model** | **Strong consistency (ACID)** for merchant sub-balances, holds, payout state transitions, and double-entry ledger; **eventual consistency (<5s)** for dashboard search & analytics. |
| **Availability** | **99.99%** for Instant Payout API and Bank Return/Webhook Ingress; **99.95%** for Cutoff Batch Orchestrator with multi-AZ active-standby failover. |
| **Latency** | Instant Payout E2E: `< 2s` p99; Balance Read API: `< 50ms` p99; Peak cutoff assembly of 15M payouts: `< 15 min` (hard SLA: complete ≥ 30 min pre-cutoff). |
| **Durability & Retention** | **RPO = 0** via synchronous multi-AZ replication; **7–10 years** immutable WORM archive (S3 Object Lock) for every dispatched NACHA/ISO 20022 file and ledger journal. |
| **Security & Compliance** | Tokenized bank routing/account numbers in dedicated PII/Bank Vault; OFAC/BSA screening; SOX dual-control treasury limits; State Money Transmitter FBO fund segregation. |

### Out of Scope
- Upstream card acquiring, checkout authorization, and interchange fee negotiation (ingested as settled pay-in events).
- Merchant KYC/KYB document onboarding UI (upstream compliance service provides verified `payouts_enabled` status).
- Annual merchant tax filing generation (1099-K / W-9 batch jobs read our immutable ledger offline).

---

## 3. Back-of-the-Envelope Estimations

Assume **Stripe Connect / Amazon Marketplace / Intuit QuickBooks Payments** scale: **20M active merchants/payees**, **$500B annual disbursement volume** (`~$1.37B/day` avg, `~$5B` peak Friday / month-end).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Scheduled Payouts (Avg)** | 20M merchants, avg 1 payout / 4 days | **~5M payouts/day** |
| **Peak Cutoff Burst (Friday / 1st)** | 15M payouts assembled in 15-min window (900s) | **~16.7K payouts/sec** |
| **Instant Payouts (24/7 Real-Time)** | 1M/day (10x evening/Friday surge) | **~12 TPS avg, ~600 TPS peak** |
| **Upstream Balance Events** | Pay-ins, refunds, holds, reserve releases | **500M/day (~5.8K avg, 35K peak TPS)** |
| **Peak NACHA File Payload** | 15M entries × 94 bytes/record (+ headers/addenda) | **~1.5 GB/day (~150 files × 100K rows)** |
| **Merchant Balance Read QPS** | Dashboard polls + instant payout checks | **~20K QPS avg, ~80K QPS peak** |
| **Payout & Ledger Storage (7-Yr)** | 2B payouts + 15B ledger lines/yr × 250 B × 7 yr | **~4 TB/yr (~28 TB / 7 yr)** |
| **WORM Bank File Archive (7-Yr)** | ~1 GB/day avg (NACHA + Returns + BAI2) × 2,555d | **~2.5 TB** (cheap S3 Glacier/Lock) |

### Architectural Implications
- **Shard OLTP Strictly by `merchant_id`:** Locking a merchant's balance, applying risk holds, creating a payout, and posting double-entry ledger lines must happen inside a single local ACID transaction. Sharding PostgreSQL by `merchant_id` across 32–64 shards turns **35K peak balance TPS** and **16.7K cutoff sweep TPS** into ~500 TPS per shard with zero cross-shard 2PC.
- **Parallel Chunked Batch Assembly:** Serializing 15M rows into one 1.5 GB NACHA file from a single worker will miss bank cutoffs and amplify single-row rejection risk. Instead, shard-local assemblers claim payouts in parallel and emit bounded **100K-entry immutable NACHA files** (~10 MB each), isolating failures and hitting `< 15 min` total assembly time.
- **Isolate Instant Fast-Lane from Batch Heavy-Lane:** A 16:00 ET batch storm must never degrade 24/7 Push-to-Card / FedNow latency (`< 2s` p99). Instant payouts use a dedicated low-latency worker pool, isolated Kafka topics, and pre-warmed rail connections.

---

## 4. Core Entities & Data Model

Three non-negotiable financial invariants govern the schema:
1. **Integer minor units only (`BIGINT`):** Store `$125.50` as `12550` with ISO-4217 `currency_code` (`USD`, `EUR`, `JPY`). Never use floats.
2. **Explicit Merchant Sub-Account Buckets:** Never store a single mutable `balance` column. Separate `PENDING`, `RESERVE`, `AVAILABLE`, `IN_TRANSIT`, and `NEGATIVE_RECOVERY` buckets so every dollar is accounted for across clearing, holds, and in-flight payouts.
3. **Append-Only Accounting & Deterministic Identity:** Ledger rows and finalized batch files are never updated or deleted. Every payout and bank file carries a deterministic business idempotency key.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Merchant Sub-Balances, Holds, Payouts, Double-Entry Ledger, Outbox** | **Sharded PostgreSQL** (sharded by `merchant_id`) | Local ACID transactions across balance deduction, payout creation, ledger journal, and outbox; strict `UNIQUE` idempotency constraints; row-level `FOR UPDATE` locking. |
| **Payout Batches, Treasury FBO Accounts, Routing Rules, Forecasts** | **Control-Plane PostgreSQL** (range-partitioned by date) | Low-volume, high-consistency coordination for cutoff windows, batch manifests, ODFI routing tables, and liquidity positions. |
| **NACHA / ISO 20022 / Return / BAI2 Files** | **S3 with Object Lock (WORM) + KMS** | Regulatory immutability, SHA-256 content addressing, cheap 7–10 year archival for bank disputes and SOX audits. |
| **Upstream Pay-In Stream, Search & Reconciliation Analytics** | **Kafka + ClickHouse / S3 Iceberg** | Absorbs 35K TPS pay-in bursts, powers fast merchant payout history filtering without touching OLTP shards, and runs daily 3-way reconciliation joins. |

### Concrete Schema Outline (PostgreSQL)

```sql
-- 1. Materialized Merchant Sub-Account Balances (Sharded by merchant_id)
-- Always updated in the SAME ACID tx as ledger_entries!
CREATE TABLE merchant_balances (
  merchant_id     UUID        NOT NULL,  -- Shard Key
  currency_code   CHAR(3)     NOT NULL,
  bucket          VARCHAR(24) NOT NULL,  -- PENDING|RESERVE|AVAILABLE|IN_TRANSIT|NEG_RECOVERY
  balance_minor   BIGINT      NOT NULL,
  version         BIGINT      NOT NULL DEFAULT 1,
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, currency_code, bucket)
);

-- 2. Clearing Schedules, Rolling Reserves & Risk Holds (Sharded by merchant_id)
CREATE TABLE balance_holds (
  merchant_id     UUID        NOT NULL,
  hold_id         UUID        NOT NULL,
  hold_type       VARCHAR(24) NOT NULL,  -- CLEARING|ROLLING_RESERVE|RISK_HOLD|DISPUTE
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code   CHAR(3)     NOT NULL,
  status          VARCHAR(16) NOT NULL,  -- ACTIVE|RELEASED|SEIZED
  release_at      TIMESTAMPTZ,           -- NULL for indefinite risk holds
  idempotency_key VARCHAR(128) NOT NULL,
  PRIMARY KEY (merchant_id, hold_id),
  UNIQUE (merchant_id, idempotency_key)
);
CREATE INDEX idx_holds_release ON balance_holds (release_at, status)
  WHERE status = 'ACTIVE' AND release_at IS NOT NULL;

-- 3. Payout Instructions (Sharded by merchant_id)
CREATE TABLE payouts (
  merchant_id          UUID        NOT NULL,
  payout_id            UUID        NOT NULL,
  destination_token_id UUID        NOT NULL, -- Vaulted bank RTN/acct or debit card token
  amount_minor         BIGINT      NOT NULL CHECK (amount_minor > 0),
  fee_minor            BIGINT      NOT NULL DEFAULT 0,
  currency_code        CHAR(3)     NOT NULL,
  rail                 VARCHAR(24) NOT NULL, -- ACH|SAME_DAY_ACH|SEPA|FPS|FEDNOW|PUSH_TO_CARD
  odfi_bank_id         VARCHAR(32) NOT NULL, -- e.g., JPMC_US_FBO, CITI_EU_FBO
  batch_id             VARCHAR(64),          -- NULL for real-time instant rails
  bank_trace_number    VARCHAR(32),          -- Unique 15-digit NACHA trace or FedNow UETR
  status               VARCHAR(24) NOT NULL, -- CREATED|SCREENING|BATCHED|SENT|SETTLED|RETURNED|FAILED
  idempotency_key      VARCHAR(128) NOT NULL,-- e.g., "sched:{merchant}:{cutoff}" or API key
  created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, payout_id),
  UNIQUE (merchant_id, idempotency_key)
);

-- 4. Payout Batch Manifests (Control Plane DB)
CREATE TABLE payout_batches (
  batch_id         VARCHAR(64) PRIMARY KEY,  -- Deterministic: hash(bank,rail,cutoff,shard,chunk)
  odfi_bank_id     VARCHAR(32) NOT NULL,
  rail             VARCHAR(24) NOT NULL,
  cutoff_window_id VARCHAR(32) NOT NULL,     -- e.g., "2026-12-20T16:00ET_ACH"
  entry_count      INT         NOT NULL,
  total_minor      BIGINT      NOT NULL,
  currency_code    CHAR(3)     NOT NULL,
  file_sha256      CHAR(64),                 -- Populated once immutable WORM file is written
  s3_uri           TEXT,
  status           VARCHAR(24) NOT NULL,     -- ASSEMBLING|SEALED|DISPATCHED|ACKED|REJECTED
  created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 5. Append-Only Double-Entry Ledger (Sharded by merchant_id, partitioned by month)
-- Invariant: SUM(debit) == SUM(credit) for every journal_id
CREATE TABLE ledger_entries (
  merchant_id     UUID        NOT NULL,
  journal_id      UUID        NOT NULL,
  entry_seq       SMALLINT    NOT NULL,
  ledger_account  VARCHAR(64) NOT NULL, -- e.g., MERCH:AVAIL, MERCH:IN_TRANSIT, FBO:JPMC_USD
  direction       CHAR(1)     NOT NULL, -- 'D' or 'C'
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code   CHAR(3)     NOT NULL,
  ref_type        VARCHAR(24) NOT NULL, -- PAYIN_CLEAR|RESERVE|PAYOUT|RETURN|CLAWBACK|SWEEP
  ref_id          UUID        NOT NULL,
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (merchant_id, posted_at, journal_id, entry_seq)
) PARTITION BY RANGE (posted_at);
```

---

## 5. API & System Interface Contract

All mutating endpoints require an `Idempotency-Key` header (stored with request SHA-256 hash + cached response for 72h) and scoped auth (`Authorization: Bearer <JWT>`). Bank account routing/account numbers are tokenized via a dedicated Vault edge before reaching payout services.

### 1. Request Instant or Manual Payout
```http
POST /v1/payouts
Idempotency-Key: po_inst_m8841_20261220_01
X-Merchant-Id: merch_8841
```
**Request:**
```json
{
  "amount_minor": 450000,
  "currency_code": "USD",
  "destination_token_id": "dest_tok_debit_9912",
  "urgency": "INSTANT",
  "statement_descriptor": "STRIPE PAYOUT"
}
```
**Response (`201 Created` for sync rail settle / `202 Accepted` for async):**
```json
{
  "payout_id": "po_01JFK9X2A",
  "status": "SENT",
  "rail": "FEDNOW",
  "amount_minor": 450000,
  "fee_minor": 450,
  "net_amount_minor": 449550,
  "bank_trace_number": "202612200210000210000192837",
  "estimated_arrival_at": "2026-12-20T12:28:10Z"
}
```

### 2. Query Real-Time Merchant Balance Breakdown
```http
GET /v1/merchants/{merchant_id}/balance?currency=USD
```
**Response (`200 OK`, `< 50ms` p99):**
```json
{
  "merchant_id": "merch_8841",
  "currency_code": "USD",
  "available_minor": 1250000,
  "pending_minor": 3400000,
  "rolling_reserve_minor": 600000,
  "risk_hold_minor": 100000,
  "in_transit_minor": 450000,
  "negative_recovery_owed_minor": 0,
  "withdrawable_now_minor": 1150000,
  "next_scheduled_cutoff_at": "2026-12-20T21:00:00Z"
}
```

### 3. Place or Release a Risk / Dispute Hold (Internal Service Contract)
```http
POST /internal/v1/merchants/{merchant_id}/holds
Idempotency-Key: hold_dispute_dp9921
```
**Request:**
```json
{
  "hold_type": "RISK_HOLD",
  "amount_minor": 250000,
  "currency_code": "USD",
  "reason_code": "VELOCITY_SPIKE_REVIEW",
  "release_at": null
}
```

### 4. Bank Rail & Return File Interfaces (External Async Contracts)
- **Outbound Batch Dispatch (SFTP / AS2 / Host-to-Host API):** Uploads immutable fixed-width NACHA or ISO 20022 `pain.001` XML files accompanied by PGP signatures and SHA-256 manifests; receives Bank ACK (`999` / `pain.002`) confirming file-level acceptance.
- **Inbound Return & Statement Ingestion (`SFTP` Poller + `POST /v1/webhooks/rails/{rail}`):** Ingests asynchronous NACHA Return/NOC files (`R01`/`R03`/`R04`/`C01`), daily BAI2/MT940 bank statements, and real-time FedNow/Push-to-Card settlement webhooks, deduplicated strictly by `(odfi_bank_id, bank_trace_number, event_type)`.

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline separates **Balance & Ledger Truth** (sharded ACID Postgres), the **Instant Fast-Lane** (synchronous API rails), the **Cutoff Batch Heavy-Lane** (parallel deterministic NACHA/SEPA assemblers), and **Treasury & Reconciliation** (liquidity sweeps and return/clawback ingestion).

```text
  [Upstream Pay-Ins / Refunds / Risk]        [Merchant API / Dashboard]
                  |                                      |
                  v                                      v
      +-----------+-----------+              +-----------+-----------+
      |  Kafka: ledger.events |              | API Gateway (Idemp,   |
      +-----------+-----------+              | Auth, Rate Limit)     |
                  |                          +-----------+-----------+
                  v                                      |
      +-----------+--------------------------------------+-----------+
      |         Ledger, Clearing & Hold Engine (Sharded PG)          |
      | (PENDING->RESERVE->AVAILABLE->IN_TRANSIT + Transact. Outbox) |
      +-----+------------------------+-------------------------+-----+
            |                        |                         |
            | Instant Payout         | Cutoff Trigger          | Balance
            v                        v                         | Events
  +---------+----------+   +---------+----------+              v
  | Multi-Rail Router  |   | Cutoff Scheduler & |    +---------+----------+
  | & OFAC Screening   |   | Batch Assembler    |    | Treasury Liquidity |
  +----+----------+----+   | (NACHA/SEPA -> S3) |    | Forecast & Sweeper |
       |          |        +---------+----------+    +---------+----------+
       |          |                  | (WORM File)             | (Fedwire/
       v          v                  v                         |  Book Xfer)
  +----+----+ +---+----+   +---------+----------+              v
  | FedNow/ | | Push-  |   | Bank Gateway       |    +---------+----------+
  | RTP API | | to-Card|   | (SFTP/AS2 + PGP)   |    | Partner FBO Banks  |
  +----+----+ +---+----+   +---------+----------+    | (JPMC, Citi, etc.) |
       |          |                  |               +---------+----------+
       |          |                  +------------+            |
       |          |                               v            v
       |          |                     +---------+------------+----------+
       +----------+-------------------->| Return & 3-Way Recon Engine     |
            (Real-Time Webhooks)        | (R01/R03/R04, BAI2 -> Clawback) |
                                        +---------------------------------+
```

### Write Path 1: Scheduled Cutoff Batch Payout (ACH / SEPA)
1. **Clearing & Reserve Release:** As upstream card captures settle (T+2) and 90-day rolling reserve timers expire, the **Clearing Sweeper** atomically moves funds from `PENDING`/`RESERVE` into `AVAILABLE` in the merchant's shard ledger.
2. **Cutoff Lock & Eligibility Sweep:** At T-45 minutes before the ODFI cutoff (e.g., 15:15 ET for 16:00 ET ACH), shard-local **Cutoff Workers** scan eligible merchants with `withdrawable_now > min_threshold`, verify `payouts_enabled = true`, screen against the **OFAC/Sanctions Engine**, and in one shard-local ACID transaction deduct `AVAILABLE -> IN_TRANSIT`, create a `payouts` row (`idempotency_key = "sched:{merchant}:{cutoff_window_id}"`), and post the double-entry journal.
3. **Deterministic Batch Assembly:** The **Batch Assembler** pulls `CREATED` payouts for `(odfi_bank_id, rail, cutoff_window_id)` in 100K chunks, fetches tokenized bank details from the Bank Vault, generates a fixed-width NACHA file with unique trace numbers, writes it to **WORM S3** with `file_sha256`, and marks the manifest `SEALED`.
4. **Transmission & Settlement:** The **Bank Gateway** transmits the sealed file via SFTP/AS2 to the ODFI, awaits file-level ACK, and transitions payouts to `SENT`. On T+1/T+2 BAI2 statement confirmation, the **Recon Engine** posts `DR IN_TRANSIT / CR FBO_CASH` and marks payouts `SETTLED`.

### Write Path 2: 24/7 Instant Payout (Push-to-Card / FedNow)
1. Merchant calls `POST /v1/payouts` with `urgency = INSTANT` and an `Idempotency-Key`.
2. In a single shard-local transaction, the **Ledger Engine** acquires `SELECT ... FOR UPDATE` on the merchant's balance rows, validates `available_minor - active_risk_holds >= amount_minor`, verifies OFAC + velocity limits, moves funds `AVAILABLE -> IN_TRANSIT`, and commits a `payouts` row (`status = SCREENING -> PROCESSING`) *before* calling any external rail.
3. The **Multi-Rail Router** selects the lowest-cost eligible real-time rail (e.g., FedNow if receiving RTN participates, else Visa Direct) and dispatches synchronously with deterministic rail idempotency key `payout_id`.
4. On rail confirmation (`< 2s`), the payout transitions to `SETTLED` and posts the final FBO cash clearing journal; on definitive decline, it atomically reverses `IN_TRANSIT -> AVAILABLE`.

### Read Path: Merchant Balance & Payout Status
- `GET /v1/merchants/{id}/balance` routes directly by `merchant_id` shard key to the materialized `merchant_balances` + active `balance_holds` index (`< 20ms` p99) — never scanning millions of historical `ledger_entries`. Historical search/CSV exports hit the async ClickHouse/Iceberg read replica.

---

## 7. Deep Dives & Architectural Trade-Offs

A working baseline moves money cleanly on sunny days. In real FinTech operations, five brutal edge cases decide whether a payout system survives Friday peak cutoffs without losing principal.

---

### Deep Dive 1: Clearing Windows, Rolling Reserves, Risk Holds & Available Balance

#### The Bottleneck & Failure Scenario
A merchant processes `$100,000` in credit card sales today. Can they withdraw `$100,000` right now? **No.** Card networks settle cash on T+1/T+2 (clearing delay); the risk policy holds a **10% 90-day rolling reserve** (`$10,000`) to absorb future chargebacks; and an automated fraud rule just placed a `$15,000` **Risk Hold** due to a sudden ticket-size spike. If your system calculates available balance by running `SUM()` over millions of raw ledger rows at payout time, latency explodes under Friday peak load. Worse, if you maintain a single mutable `balance` column without row-level serialization, a merchant can fire two concurrent Instant Payout requests and withdraw the same `$75,000` twice.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. On-the-Fly `SUM()` over Ledger Table** | Single source of truth; no materialized drift. | Catastrophic latency on whale merchants (10M+ rows/yr); heavy lock contention at cutoff. | Low-volume prototypes (<10K tx/day). |
| **B. Eventual Redis Cache Balance** | Sub-5ms reads. | Stale reads allow double-spend / overdrafts during concurrent payout + hold races. | Read-only dashboard previews only. |
| **C. Materialized Sub-Account Buckets + Ledger (Same ACID Tx) + Release Sweeper** | O(1) locked balance checks; mathematically verifiable against append-only ledger; clean separation of clearing, reserves, and holds. | Requires strict invariant enforcement (every mutation touches both `merchant_balances` and `ledger_entries`). | **Chosen Approach** (Stripe/Amazon/Adyen standard). |

#### Concrete Mechanics
1. **Four Explicit Sub-Account Buckets:** Every dollar in a merchant's lifecycle sits in exactly one bucket, moved only via balanced double-entry journals:
   - `PENDING`: Authorized/captured pay-ins awaiting card-network settlement (`release_at = captured_at + clearing_days`).
   - `RESERVE`: Rolling reserve slice (e.g., 10% of each capture, `release_at = captured_at + 90 days`).
   - `AVAILABLE`: Cleared, unreserved funds eligible for payout.
   - `IN_TRANSIT`: Funds locked for an in-flight payout awaiting bank settlement.
2. **Exact Withdrawable Formula (Under Row Lock):** Inside a single shard-local transaction, acquire `FOR UPDATE` on `(merchant_id, currency_code)` in deterministic bucket order (preventing deadlocks):
   ```text
   withdrawable_now = MAX(0,
       AVAILABLE_bucket
     - SUM(active RISK_HOLD / DISPUTE holds)
     - NEGATIVE_RECOVERY_owed
   )
   ```
   *(Separating indefinite `RISK_HOLD`s from `AVAILABLE` lets risk ops freeze/unfreeze amounts instantaneously without mutating historical clearing schedules.)*
3. **Sub-Account Lifecycle Flow:**

```text
  $1,000 Card Capture (2.9% fee = $29, 10% 90d reserve = $100)
         |
         +---> $871 -> [PENDING (T+2)]  --(Clearing Sweeper)--> [AVAILABLE]
         +---> $100 -> [RESERVE (90d)]  --(Reserve Sweeper)---> [AVAILABLE]
         +--->  $29 -> [PLATFORM_FEE_REV]                           |
                                                                    |
    (Risk Hold -$150 caps withdrawable;              (Payout Sweep  |
     does NOT erase AVAILABLE bucket)                 under LOCK)   v
                                                              [IN_TRANSIT]
                                                                    |
                                                      (Bank BAI2    |
                                                       Settlement)  v
                                                               [FBO_CASH]
```
4. **Scheduled Clearing & Reserve Sweeper:** Shard-local workers poll `balance_holds` via `idx_holds_release` (`WHERE status = 'ACTIVE' AND release_at <= NOW()`) using `FOR UPDATE SKIP LOCKED`, batching matured holds into single-shard `PENDING -> AVAILABLE` or `RESERVE -> AVAILABLE` ledger postings so balances unlock precisely on schedule without giant month-end scans.

---

### Deep Dive 2: Multi-Rail Routing & Instant vs. Batch Disbursement Orchestration

#### The Bottleneck & Failure Scenario
Not all bank rails are interchangeable. Standard ACH costs pennies (`~$0.02`) and handles `$10M+` batches, but settles T+1/T+2 and is revocable for days. FedNow settles in `< 5 seconds` irrevocably 24/7, but caps transfers at `$500K` and only ~1,200+ US banks currently receive it. Push-to-Card (Visa Direct / Mastercard Send) reaches ~95% of US debit cards in `< 30 seconds`, but costs `~0.5%–1.5%` (capped) and rejects non-fast-funds BINs. Hardcoding a single rail per country either explodes unit economics, fails on unsupported receiving banks, or breaks during a single rail/partner outage.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Static Rail-per-Country Config** | Trivial routing logic. | Fails when receiving RTN lacks FedNow/RTP; cannot fail over during bank outage; leaves cost savings on the table. | Single-rail early MVPs. |
| **B. Blind Lowest-Cost Fallback** | Minimizes fees automatically. | Silently downgrades a merchant who paid for an "Instant Payout" into a 2-day ACH without consent; breaks SLA contracts. | Never for paid instant tiers. |
| **C. Capability-Aware Rule Engine + Rail Health Scoring + Explicit Fallback Policy** | Maximizes instant coverage & unit economics; degrades gracefully per merchant SLA; supports multi-ODFI active-active failover. | Requires maintaining live FedNow/RTP/BIN capability directories and per-rail circuit breakers. | **Chosen Approach** (Stripe/JPMC/Intuit scale). |

#### Concrete Mechanics
1. **Rail Capability & Constraint Matrix:**
| Rail | Speed & Finality | Cap / Limit | Unit Cost | Key Constraint |
| :--- | :--- | :--- | :--- | :--- |
| **Standard ACH (NACHA)** | T+1 / T+2 (Revocable) | `$10M+` | `~$0.01–$0.03` | Banking days only; rigid ODFI cutoff. |
| **Same-Day ACH** | Intraday (3 windows) | `$1,000,000` | `~$0.05–$0.10` | Strict 10:30 / 14:45 / 16:45 ET cutoffs. |
| **SEPA SCT / SCT Inst** | T+1 / `< 10s` (Irrevocable) | `€100K` (Inst) | `€0.05–€0.20` | IBAN reachability check for SCT Inst. |
| **UK Faster Payments** | `< 15s` (Irrevocable) | `£1,000,000` | `£0.05–£0.15` | UK sort-code reachability; 24/7. |
| **FedNow / RTP** | `< 5s` (Irrevocable) | `$500K` / `$1M` | `~$0.045` | Receiving bank RTN must be onboarded. |
| **Push-to-Card (Visa/MC)** | `< 30s` (Near-final) | `$10K–$50K` | `~0.5%–1.5%` | Debit BIN must support OCT / Fast Funds. |

2. **Deterministic Routing Pipeline:**
```text
[Payout Intent: amount, ccy, dest_token, urgency]
                       |
                       v
  1. Directory Lookup: (RTN -> FedNow/RTP/ACH? | BIN -> Visa Direct?)
                       |
                       v
  2. Filter by Hard Constraints: (amount <= rail_cap, ccy, OFAC pass)
                       |
                       v
  3. Health & Liquidity Gate: (Rail CB != OPEN && ODFI_FBO_funded?)
                       |
          +------------+------------+
          | urgency == INSTANT      | urgency == STANDARD
          v                         v
   Rank: FedNow -> RTP ->     Rank: Standard ACH / SEPA / FPS
   Push-to-Card (lowest fee)  (Failover to Secondary ODFI if
   If none up -> 503 / offer   Primary ODFI SFTP is down)
   Same-Day ACH opt-in
```
3. **Splitting Oversized Payouts:** If an enterprise merchant withdraws `$2.4M` via Same-Day ACH (capped at `$1M`), the router deterministically splits the parent `payout_group_id` into three child payouts (`$1M`, `$1M`, `$400K`) with keys `"{parent_id}:part_1..3"`, rolling up status cleanly to the merchant dashboard.

---

### Deep Dive 3: Cutoff-Window Batch Assembly & Exactly-Once NACHA File Dispatch

#### The Bottleneck & Failure Scenario
At 15:15 ET on Black Friday, **15M payouts** across 32 database shards must be assembled into NACHA files and uploaded to JPMorgan before the 16:00 ET cutoff. Three disasters lurk here:
1. **Double-Inclusion Race:** Two batch workers claim overlapping payouts, putting Merchant X into two different NACHA files—paying them twice.
2. **Mid-Transfer SFTP Ambiguity:** The Bank Gateway uploads 98% of a 100K-entry NACHA file and the TCP socket resets. If the worker regenerates a *new* file with new trace numbers and retries, the bank may process both files (`$200M` double disbursement!).
3. **Poison-Record File Rejection:** A single merchant has a non-ASCII character or invalid 9-digit routing check-digit; the ODFI rejects the entire batch file 5 minutes before cutoff.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Monolithic DB Export -> Direct SFTP Stream** | Few moving parts. | Misses 15M cutoff window; one bad row kills the whole day's payouts; unsafe retries on SFTP timeout. | <10K payouts/day. |
| **B. Unbounded Per-Payout Bank REST API** | Avoids batch files entirely. | Most Tier-1 ODFIs throttle REST APIs to <100 TPS (40+ hours for 15M payouts!). | Low-volume B2B disbursements. |
| **C. Window-Fenced Sharded Assembly + Deterministic Batch IDs + WORM S3 Seal + Idempotent Dispatch** | Parallelizes linearly across shards; 100K-entry blast radius isolation; byte-identical retries via SHA-256 & fixed Trace Numbers. | Requires a disciplined two-phase manifest state machine and pre-assembly format linter. | **Chosen Approach** (Industry standard for ACH/SEPA). |

#### Concrete Mechanics
1. **Deterministic Batch & Trace Identity:**
   - Every cutoff window has an immutable identifier (e.g., `2026-12-20T16:00ET_ACH`).
   - Shard-local assemblers claim `CREATED` payouts in deterministic chunks of **100,000 rows** ordered by `payout_id`, updating `payouts.batch_id` and `status = 'BATCHED'` via `FOR UPDATE SKIP LOCKED`.
   - `batch_id = SHA256(odfi_bank_id, rail, cutoff_window_id, shard_id, chunk_seq)`.
   - Each Entry Detail (`Record Type 6`) gets a **deterministic 15-digit NACHA Trace Number** (`8-digit ODFI routing prefix + 7-digit deterministic sequence`) persisted onto `payouts.bank_trace_number` *before* file emission.
2. **Pre-Seal Format Validation & NACHA 94-Byte Anatomy:** Before sealing, a strict validator verifies ABA routing check-digits (`3*(d1+d4+d7) + 7*(d2+d5+d8) + (d3+d6+d9) % 10 == 0`), ASCII-only names, and Record `8`/`9` Entry Hash + Total Credit Dollar checksums. Any malformed single payout is quarantined to a DLQ and rolled back (`IN_TRANSIT -> AVAILABLE`) so it never poisons the other 99,999 entries.
3. **Immutable WORM Seal Before Dispatch:**

```text
  [Shard Claim 100K] -> [Lint & Trace #s] -> [Build 94-Byte NACHA]
                                                       |
                             (Persist to WORM S3 +     |
                              compute file_sha256)     v
  +--------------+  SFTP/AS2   +---------------+  Seal  +------+-------+
  |  ODFI Bank   |<------------+ Bank Gateway  |<-------+ SEALED Batch |
  | (Dedupes on  | (PGP+Exact  | (Retries ONLY |        | Manifest DB  |
  |  File ID +   |  WORM Byte) |  Exact Bytes) |        +--------------+
  |  SHA-256)    +------------>|               |
  +--------------+  999 ACK /  +-------+-------+
                    Receipt            |
                                       v
                               [Mark DISPATCHED]
```
4. **Safe SFTP Timeout Recovery:** If SFTP drops mid-upload, the Bank Gateway **never re-assembles** a new file. It first queries the ODFI's file-status endpoint (or checks the inbound `999` ACK folder) using the deterministic `File ID Modifier` and `file_sha256`. Only if the ODFI confirms non-receipt does it re-transmit the **exact byte-identical WORM S3 object**—which the ODFI's duplicate-file detector safely deduplicates even if the first upload partially succeeded.

---

### Deep Dive 4: NACHA Returns (R01/R03/R04), Clawbacks & Negative Balance Recovery

#### The Bottleneck & Failure Scenario
ACH is an **optimistic clearing rail**. When JPMorgan accepts our NACHA credit batch at T+0, we do not know whether the merchant's receiving bank (RDFI) actually credited the account. Two to four banking days later, the RDFI sends an asynchronous NACHA Return file: `R03` (*No Account / Unable to Locate*), `R04` (*Invalid Account Number*), or `R02` (*Account Closed*). Even trickier: a customer disputes a `$20,000` card charge *after* the merchant already swept their balance to `$0`—or we attempt a backup ACH debit pull to recover a negative balance and it bounces with `R01` (*Insufficient Funds*). Blindly retrying returned payouts violates NACHA operating rules (triggering `$100K+` monthly fines for excessive return rates >0.5% unauthorized / >15% overall).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Blind Auto-Retry on Any Return** | Simple code. | Violates NACHA rules (fines/ODFI termination); infinitely retries dead accounts (`R02`/`R03`/`R04`). | Never allowed in production. |
| **B. Manual FinOps Triage for All Returns** | High human oversight. | Collapses at 5M payouts/day (even a 0.3% return rate = 15,000 returns/day!). | Tiny volume (<500 payouts/day). |
| **C. Return-Code State Machine + Auto-NOC Patching + Multi-Stage Recovery Waterfall** | Zero manual toil for 98% of returns; NACHA-compliant automatic destination lockouts; automated principal recovery. | Requires strict idempotent return parsing, NOC audit logging, and prioritized waterfall accounting. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Canonical NACHA Return & NOC Action Matrix:**
| Code | Meaning | Automated System Action |
| :--- | :--- | :--- |
| **`R01`** | Insufficient Funds *(on recovery debit pull)* | Keep bank account active; schedule max 2 smart retries (aligned to T+3 / payday, strictly under NACHA's 2-retry limit per entry). |
| **`R02`** | Account Closed | Reverse payout (`IN_TRANSIT -> AVAILABLE`), **permanently deactivate** `destination_token_id`, pause auto-payouts, notify merchant to link new bank. |
| **`R03`** | No Account / Unable to Locate | Same as `R02` + flag for KYC/name-mismatch review; **never auto-retry**. |
| **`R04`** | Invalid Account Number Structure | Same as `R02` + require micro-deposit / Plaid verification before re-enabling. |
| **`R16` / `R29`** | Account Frozen / Corp Not Authorized | Lock destination; escalate to Risk/Compliance queue. |
| **`C01–C07`** | Notification of Change (NOC) *(e.g., bank merger changed RTN)* | Payout **succeeded**, but RDFI requires updating account/RTN within 6 banking days. Auto-patch Bank Vault record + write immutable audit log. |

2. **Double-Entry Reversal & Negative Balance Recovery Waterfall:**
   - **Outbound Payout Return (`R02`/`R03`/`R04`):** Money bounced back into our FBO account, so we owe it back to the merchant (minus any applicable return fee):
     `DR FBO_CASH (JPMC) $5,000 / CR MERCHANT_AVAILABLE $5,000` -> `payout.status = RETURNED`.
   - **Post-Payout Chargeback / Clawback (Merchant `AVAILABLE == $0`):** We lose `$5,000` to the card network while the merchant has `$0` available, creating a `$5,000` balance in `MERCHANT_NEG_RECOVERY` (`DR MERCHANT_NEG_RECOVERY $5,000 / CR CARD_SETTLEMENT_CLEARING $5,000`).
   - **4-Stage Automated Recovery Waterfall:**

```text
  [Negative Balance Created: -$5,000 in MERCH:NEG_RECOVERY]
                             |
                             v
  Stage 1: Future Pay-In Auto-Offset (Continuous)
    Incoming cleared pay-ins credit NEG_RECOVERY before AVAILABLE
                             | (Still < 0 after 24h?)
                             v
  Stage 2: Rolling Reserve Drawdown (Instant Internal Ledger Move)
    Seize active ROLLING_RESERVE holds -> reduce NEG_RECOVERY
                             | (Still < 0 after T+3 days?)
                             v
  Stage 3: Authorized Backup ACH Debit Pull (NACHA CCD/PPD Debit)
    Pull from merchant's linked bank (handles R01 w/ max 2 retries)
                             | (R01 exhausted / R02 / R29?)
                             v
  Stage 4: Payout Freeze + Collections Agency Export + Bad Debt Write-Off
```

---

### Deep Dive 5: Treasury Liquidity Forecasting & FBO Bank-Account Sweep Orchestration

#### The Bottleneck & Failure Scenario
A payout platform does not keep all `$5B` of daily volume in one bank account. Card networks (Visa/Mastercard) settle inbound merchant pay-ins into Acquiring Settlement Accounts (e.g., Bank A) on a T+1/T+2 schedule, while outbound ACH/FedNow payouts leave from JPMorgan FBO (`USD`), SEPA leaves from Citi FBO (`EUR`), and Faster Payments leaves from Barclays FBO (`GBP`). If Friday's `$3B` ACH batch hits JPMorgan at 16:00 ET before Visa's `$2B` inbound settlement wire is swept over from Bank A, **JPMorgan rejects the entire batch for insufficient funds**—or charges massive daylight overdraft fees. Conversely, parking `$5B` of permanent idle capital across every FBO bank ruins corporate treasury yield and violates capital efficiency.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Static Over-Funding Buffer (3x Peak Day per Bank)** | Never runs short of cash. | Traps billions in idle non-yielding liquidity; fails to scale across 30+ currencies/banks. | Only viable for tiny early-stage balances. |
| **B. Manual Daily Treasurer Wires (Excel + Bank Portal)** | Human approval on every wire. | Error-prone; cannot react to intraday instant-payout surges or Friday evening spikes. | Legacy low-velocity B2B. |
| **C. Intraday Liquidity Ledger + ML/Deterministic Forecasting + Automated Sweep Orchestrator** | Just-in-time FBO funding; protects against instant-payout spikes; prevents bank overdrafts via pre-cutoff circuit breakers. | Needs real-time bank balance feeds (BAI2/camt.052 intraday APIs) and strict dual-control sweep caps. | **Chosen Approach** (Stripe/Amazon/JPMC treasury). |

#### Concrete Mechanics
1. **Intraday Position Equation:** Every 5 minutes (and continuously on event streams), the **Treasury Forecasting Engine** computes the projected liquidity position for each `(bank_id, currency_code, cutoff_window)`:
   ```text
   Projected_Net_Cash = Current_Bank_API_Balance
     + Confirmed_Inbound_Settlements (Acquirer T+0 wires)
     - Committed_Scheduled_Payouts   (AVAILABLE <= cutoff)
     - Instant_Payout_P99_Buffer     (12h + weekend ML forecast)
     - Regulatory_Safety_Floor       (Minimum FBO cushion)
   ```
2. **Automated Sweep Orchestration (T-2 Hours Pre-Cutoff):**
   - When `Projected_Net_Cash < 0` on JPMorgan FBO and Bank A has surplus settled funds, the **Sweep Orchestrator** initiates an inter-bank **Fedwire** (for external banks, before 17:00 ET Fedwire close) or an instant **Internal Book Transfer** (for sub-accounts within the same bank).
   - **Guardrails:** Automated sweeps obey strict per-transfer and daily velocity ceilings, whitelist-only FBO destination pairs (treasury automation can *only* move money between our own verified FBO accounts, never external merchants!), and require hardware-key dual-approval from Treasury Ops above policy caps.
3. **Weekend Prefunding & Liquidity Shortfall Circuit Breaker:** Fedwire and ACH close over weekends/holidays, while **FedNow and Push-to-Card run 24/7**. Every Friday at 13:00 ET, the forecaster automatically prefunds a 72-hour weekend instant-payout reserve (99.5th percentile forecast + 20% buffer) into the FedNow/Push-to-Card FBO accounts. If an unexpected shock drains a primary FBO account below `Safety_Floor` at T-15 min before cutoff:

```text
  [T-15m Liquidity Check: JPMC_FBO shortfall = -$120M]
                         |
                         v
      +------------------+------------------+
      | Can Secondary ODFI (BofA_FBO) cover?|
      +--------+-------------------+--------+
               | YES               | NO (Global Liquidity Crunch)
               v                   v
  [Dynamically Re-Route      [Tiered Graceful Deferral:
   Eligible Batch Chunks      1. Dispatch Payroll & Enterprise Tier-0
   to Secondary ODFI]         2. Defer Standard SMB to Next Window
                              3. Page Treasury Ops + Hold Instant > $5K]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Primary ODFI SFTP / API Down at 15:40 ET** | Millions of merchants miss daily payout SLA. | **Active-Active Multi-ODFI Failover:** Circuit breaker detects ODFI unreachable; Router re-assigns unsealed chunks to Secondary ODFI (with pre-funded FBO balance) and seals/dispatches before the 16:00 ET cutoff. |
| **Instant Rail (FedNow / Visa Direct) `504` Timeout** | Ambiguous state—retrying blindly double-pays; failing early traps funds. | Transition payout to `AMBIGUOUS` (keep funds locked in `IN_TRANSIT`). Never spawn a second disbursement! Background **Rail Inquiry Worker** polls status by UETR/`payout_id` or awaits settlement webhook before finalizing `SETTLED` or reversing to `AVAILABLE`. |
| **OFAC / Sanctions Screening Vendor Outage** | Either illegal disbursement to sanctioned entity OR stalled payouts. | **Fail-Closed Policy (Legal Mandate):** Never bypass OFAC screening on outage. Run a **local encrypted sanctions list cache** (updated hourly from OFAC SDN / EU / UN feeds) as a deterministic fallback screener, flagging fuzzy matches for manual compliance hold while clean exact-non-matches proceed. |
| **Batch Assembler Crash Mid-Chunk** | Partial file written; payouts stuck in `BATCHED`. | Unsealed batches (`status = ASSEMBLING` past lease TTL) are safely re-claimed by another worker using the identical deterministic `batch_id` and `payout_id` sort order; because no file was ever sealed to WORM S3 or dispatched, re-assembly is 100% idempotent. |
| **Duplicate or Out-of-Order Bank Return / BAI2 File** | Double credit to merchant on duplicate `R03` return! | Enforce `UNIQUE (odfi_bank_id, bank_trace_number, return_code)` on `bank_returns` and monotonic payout state transitions (`RETURNED` cannot apply twice). |

### Resiliency & Financial Safety Controls
- **Global Payout Velocity Circuit Breaker (Kill Switch):** Before sealing any batch or executing an instant payout, an independent **Risk Guardrail Service** compares rolling outflow against expected forecasts. If total outbound volume exceeds `2.5σ` of forecast, a single merchant's payout jumps `>10x` trailing 30-day average, or global FBO outflow breaches a hard dollar ceiling per minute, the kill switch **halts automated dispatch** and pages On-Call + Treasury immediately.
- **Bulkheads:** Isolate worker pools and Kafka topics across `Tier-0` (Instant Payouts & FedNow/Push-to-Card), `Tier-1` (Scheduled Cutoff Batch Assembly), and `Tier-2` (Returns, BAI2 Reconciliation, Merchant PDF Statements).
- **Zero-Trust Bank Account Vault:** Raw routing and account numbers are encrypted with envelope encryption (per-record DEK wrapped by HSM/KMS) inside an isolated Bank Vault microservice. Only the Batch Assembler and Instant Rail Adapter hold short-lived mTLS permissions to detokenize `destination_token_id` strictly in memory at dispatch time.

### Observability & Compliance (Golden SLIs)
- **P0 Correctness Alerts (Immediate Page):** Ledger imbalance count (`SUM(DR) != SUM(CR)` must be `0`), duplicate `bank_trace_number` count (`0`), unresolved `AMBIGUOUS` instant payouts `> 15 min`, FBO vs. Merchant Liability reconciliation drift `> $0.01`, and OFAC screening bypass count (`0`).
- **Operational Health SLIs:** Cutoff safety margin (`cutoff_time - last_batch_acked_at`, target `>= 20 min`), Instant Payout p99 latency (`< 2s`), NACHA return rate by code (`R01`/`R03`/`R04` trend vs. NACHA penalty thresholds), and projected FBO liquidity runway per currency.
- **End-to-End Financial Lineage:** Stamp a single immutable `payout_id` / `journal_id` from upstream pay-in clearing through `payouts`, NACHA `Trace Number`, S3 WORM manifest, and BAI2 bank statement reconciliation so auditors can trace any single penny in seconds.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you prevent a merchant from exploiting a race condition by clicking "Instant Payout" twice—or withdrawing right as a large chargeback arrives?**
> Both the Instant Payout API and the Dispute/Hold Engine mutate the same `merchant_balances` shard (`merchant_id`) and must acquire `SELECT ... FOR UPDATE` on the merchant's balance rows in a fixed lock order. Combined with the `UNIQUE (merchant_id, idempotency_key)` constraint on `payouts`, two concurrent payout clicks serialize cleanly at the DB row lock: the first deducts `AVAILABLE -> IN_TRANSIT`, and the second immediately sees the reduced balance and rejects with `INSUFFICIENT_FUNDS`. If a chargeback lands 1ms after the payout commits, the balance transitions cleanly into `MERCHANT_NEG_RECOVERY` and triggers the 4-stage recovery waterfall.

**Q2: What happens if an ODFI rejects an entire 100,000-entry NACHA file 10 minutes before cutoff due to one corrupted record?**
> First, our pre-seal linter catches 99.9% of structural/ABA check-digit errors *before* dispatch and isolates bad rows to a DLQ. If an ODFI still rejects a sealed file (`999` NACK with offending line number), our **Auto-Quarantine Remediation Flow** marks that `batch_id` as `REJECTED`, pops the single offending `payout_id` out (reversing its `IN_TRANSIT -> AVAILABLE`), and seals a clean replacement batch with a **new deterministic revision ID** (`chunk_seq:rev2`) and fresh trace numbers—automatically dispatching the remaining 99,999 payouts before cutoff.

**Q3: How do you handle cross-border multi-currency payouts (e.g., collecting USD in the US, paying a seller in EUR or INR) without taking unbounded FX exposure?**
> Maintain separate per-currency sub-balances and lock FX at payout creation using a real-time **Treasury FX Quote Engine** (backed by liquidity providers like JPMC/Citi FX APIs) with a short quote TTL (e.g., 30s) and small spread buffer. In the double-entry ledger, post two balanced currency legs through an `FX_CONVERSION_CLEARING` account (`DR MERCH_USD / CR FX_CLEARING_USD` and `DR FX_CLEARING_EUR / CR MERCH_EUR`), then batch-net the platform's net USD->EUR exposure across all merchants to execute one wholesale institutional FX trade instead of millions of tiny retail conversions.

**Q4: How do you stop a buggy code deploy from draining your entire $500M FBO account in 60 seconds via 24/7 Instant Payouts?**
> Defense in depth across three independent layers: (1) **Per-Merchant & Global Velocity Caps** enforced inside an isolated Risk Guardrail service outside the Payout deployment unit; (2) **Bank-Side Prefunded Sub-Account Partitioning**—the 24/7 FedNow/Push-to-Card FBO account only holds the forecasted 24–72h instant float (e.g., `$25M`), physically air-gapping the `$475M` core settlement FBO account from instant-rail bugs; and (3) **Anomaly Kill Switch** that trips automatically when outflow exceeds `2.5σ` of rolling hourly forecast.

**Q5: Why can't you hold merchant payout funds and your own platform fee revenue in the same bank account?**
> Under US State Money Transmitter laws, EU PSD2 safeguarding rules, and FBO custodial agreements, merchant funds are **legally segregated customer liabilities**, not company operating assets—if the platform goes bankrupt, creditors cannot seize FBO funds. In our ledger and treasury architecture, merchant balances map 1:1 to segregated **FBO Custodial Accounts** (`SUM(merchant_liabilities) <= SUM(FBO_cash)` verified daily), while earned platform fees are periodically swept via explicit, audited **Fee Settlement Transfers** from FBO to the company's Corporate Operating Account.

**Q6: How does 3-way reconciliation handle net vs. gross settlement differences between card acquirers, our ledger, and bank statements?**
> Acquirers deposit net batches (`Gross Sales - Interchange - Chargebacks`), while our outbound NACHA files disburse net merchant payouts (`Cleared Sales - Platform Fees - Reserve Holds`). Our Reconciliation Engine never matches raw bank totals blindly: it ingests **itemized settlement detail files** (e.g., Visa EPX / Adyen Settlement Detail) alongside **BAI2/MT940 bank deposits**, decomposing each lump-sum bank wire into constituent `psp_txn_id` or `bank_trace_number` rows, and verifying that `SUM(itemized_net) == bank_deposit_minor` and every individual row matches our double-entry ledger to the exact cent.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Balance/Ledger Control Plane** (Sharded PG), **Instant Fast-Lane** (`<2s` API rails), **Cutoff Batch Heavy-Lane** (Parallel NACHA/SEPA), and **Treasury/Recon Plane**. |
| **Storage & Sharding** | **PostgreSQL sharded by `merchant_id`** for single-shard ACID balance locks + ledger + outbox; **WORM S3 Object Lock** for immutable bank files; **ClickHouse/Iceberg** for recon & search. |
| **Available Balance Model** | Explicit sub-accounts (`PENDING`, `RESERVE`, `AVAILABLE`, `IN_TRANSIT`, `NEG_RECOVERY`) updated in same ACID tx as double-entry ledger; `withdrawable = MAX(0, AVAIL - RISK_HOLDS - NEG_OWED)`. |
| **Multi-Rail Routing** | Directory + capability + health router across **ACH, Same-Day ACH, SEPA, Faster Payments, FedNow/RTP, Push-to-Card**; enforces rail caps, fee/SLA rules, and active-active ODFI failover. |
| **Cutoff Batch Assembly** | Shard-local 100K-entry chunks, deterministic `batch_id` + 15-digit NACHA `Trace Number`, pre-seal check-digit linter, **WORM S3 seal + SHA-256** before SFTP/AS2 dispatch (byte-identical retries). |
| **Returns & Clawbacks** | Return-code state machine (`R02`/`R03`/`R04` -> reverse + disable bank; `R01` -> max 2 smart debit retries; `C01–C07` NOC auto-patch) + 4-stage Recovery Waterfall (Auto-Offset -> Reserve -> Debit Pull -> Collections). |
| **Treasury & Liquidity** | Intraday cash position forecasting per `(bank, ccy, cutoff)` + automated FBO-only Fedwire/book sweeps (T-2h) + Friday 72h weekend instant prefunding + liquidity shortfall re-routing/deferral. |
| **Safety & Truth** | Fail-closed OFAC screening (w/ local cache), `AMBIGUOUS` rail timeout polling (never blind retry), outflow velocity kill switches, segregated FBO custody, and daily **3-Way Reconciliation** (Ledger vs. Rail Files vs. BAI2/MT940). |
