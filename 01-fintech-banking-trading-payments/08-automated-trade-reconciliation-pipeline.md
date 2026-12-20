# Design an Automated Trade Reconciliation Pipeline (Internal Books vs. Exchanges)

> **Target Context:** Capital Markets & Banking (Goldman Sachs, JPMorgan Chase)

---

## 1. Problem Overview & Core Architectural Tension

An Automated Trade Reconciliation Pipeline continuously verifies that a bank's internal trading books (Order Management Systems, Execution Management Systems, and middle-office risk ledgers) agree penny-for-penny and share-for-share with external sources of truth—exchanges (NYSE, Nasdaq, CME, LSE), clearinghouses/CCPs (DTCC/NSCC, OCC, LCH, Eurex), and prime brokers. In capital markets, an undetected trade discrepancy ("break") is not a minor reporting glitch: a missing hedge leaves a trading desk exposed to unhedged market swings, an unagreed trade fails settlement and triggers punitive regulatory fines (EU CSDR cash penalties, NSCC fail charges), and misstated books violate SEC/FINRA/MiFID II rules.

Three core architectural tensions make institutional trade reconciliation uniquely hard at scale:

1. **Real-Time Intraday Streaming vs. Heterogeneous EOD Batch Files:** Internal OMS/EMS engines and exchange FIX drop-copy lines emit millions of sub-millisecond execution events all day, while clearinghouses and custodians still deliver authoritative settlement confirmations as massive end-of-day (EOD) batch files (ISO 20022, FIXML, SWIFT MT, proprietary CSVs) over SFTP/MQ in a compressed post-close window. The pipeline must unify streaming and batch worlds into a single deterministic matching engine.
2. **Compressed T+1 Settlement Deadlines vs. Non-Trivial M:N Matching Semantics:** Following the US shift to **T+1 settlement** (SEC Rule 15c6-1), banks have roughly **5 hours** between US equities close (16:00 ET) and the DTCC affirmation cutoff (21:00 ET on T+0) to ingest, normalize, match, triage, and resolve breaks. Yet trades rarely match cleanly 1:1—street fills split, block orders allocate across dozens of client accounts (N:1), clearinghouses net executions (M:N), and fees/FX rounding differ slightly between venues.
3. **Aggressive Auto-Matching vs. Zero False Positives & Fraud Prevention:** Ops teams cannot manually inspect millions of trades, so the engine must achieve **>99.5% Straight-Through Processing (STP)** via tolerance rules and auto-remediation. However, overly loose fuzzy matching masks real P&L leakage (or rogue trading), while naive alerts flood Operations with thousands of transient "timing breaks" caused by normal feed latency.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Heterogeneous Multi-Asset Ingestion & Normalization:** Ingest real-time FIX drop-copy feeds (4.2/4.4/5.0) alongside EOD batch files (ISO 20022 `sese`/`camt`/`semt`, FIXML, FpML, SWIFT MT515/MT544, CSV) across Equities, Options, Listed Futures, FX, and Fixed Income. Normalize venue-specific symbology (CUSIP, ISIN, SEDOL, RIC, FIGI) and timestamps into a canonical trade schema.
2. **Multi-Stage Trade & Position Matching Engine:** Reconcile internal vs. external records across four deterministic passes: **1:1 Exact**, **N:1 Split/Block Allocation**, **M:N Netted Settlement**, and **Configurable Fuzzy/Tolerance** matching (fees, commissions, accrued interest, FX rounding). Handle intraday/T+1 trade **Busts (Cancels) and Amends (Corrects)**.
3. **Break Taxonomy & Automated Exception Workflow:** Classify unmatched records into actionable break types (Timing Break vs. True Economic Break: `MISSING_INTERNAL`/DK, `MISSING_EXTERNAL`, `PRICE_DIFF`, `QTY_DIFF`, `FEE_DIFF`, `SETTLE_DATE_DIFF`), track aged break SLAs against T+0/T+1 cutoffs, route by desk/notional risk, enforce **Four-Eyes (Maker-Checker)** approval for manual overrides, and execute rule-based auto-remediation for low-risk variances.
4. **Intraday Position & Cash-Flow Rollup:** Produce live T+0 intraday reconciliation views (so risk desks spot unbooked fills in seconds) and authoritative T+0 EOD / T+1 pre-settlement sign-off views.
5. **Immutable Audit Trail & Regulatory Reporting:** Preserve bitemporal lineage and WORM-compliant records (SEC Rule 17a-4) to answer historical "As-Of" audit queries and feed downstream regulatory reporting checks (**CAT**, **MiFID II RTS 22**, **EMIR Refit**).

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **Zero silent false matches** on quantity/security/side; **100% completeness verification** (every ingested trade is either matched or in an active break—zero silent drops). |
| **Consistency Model** | **Strong ACID consistency** for match state transitions, break resolutions, and audit journals; **at-least-once ingestion** with deterministic idempotency keys. |
| **Latency (Intraday vs. EOD)** | Intraday FIX drop-copy matching: `< 2s` p99 from both legs arriving; EOD batch file ingestion-to-break-availability: `< 15 min` for 50M rows (must finish well before 21:00 ET DTCC cutoff). |
| **Availability** | **99.99%** during global market & post-trade settlement windows (23×5 follow-the-sun across APAC, EMEA, Americas). |
| **Durability & Retention** | **RPO = 0** (synchronous multi-AZ replication); **7-year WORM immutable retention** (SEC 17a-4(f) / FINRA 4511 / MiFID II) with cryptographic hash verification. |
| **Security & Governance** | Strict **Segregation of Duties** (Front Office traders have read-only access and can never approve/write-off breaks); mTLS/PGP on external feeds; row-level desk/legal-entity isolation. |

### Out of Scope
- Building the low-latency electronic order routing / matching engine inside the exchange itself (we consume post-execution fills and clearing confirmations).
- Calculating real-time market risk Greeks or VaR (we feed clean reconciled positions to the Risk Engine).
- Physical securities movement / wire initiation on Fedwire or SWIFT (we emit affirmed instructions to the Settlement Gateway).

---

## 3. Back-of-the-Envelope Estimations

Assume a Tier-1 global investment bank (**Goldman Sachs / JPMorgan Chase** scale) trading across **200+ global venues, dark pools, CCPs, and prime brokers**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Internal Executions** | Equities + Options + Futures + FX/FI (normal vs. Quad Witching 4x) | **50M/day avg, 200M/day peak** |
| **Total Daily Records Ingested** | 50M internal + 50M street/venue + ~20M CCP/PB clearing legs | **~120M records/day (480M peak)** |
| **Intraday FIX Peak Rate** | Market Open (09:30 ET) & Market-on-Close (16:00 ET) bursts | **~150K msg/sec peak** (~5K avg) |
| **EOD Batch File Burst** | 500+ venue/CCP files arriving in 16:30–18:30 ET window | **~150 GB/day raw (~600 GB peak)** |
| **Canonical Trade Row Size** | Normalized fields + symbology + JSON raw ref (~1.2 KB) | **~144 GB/day canonical data** |
| **Annual & 7-Year Storage** | ~144 GB/day × 260 trading days × 1.5x (breaks/audit) × 7 yr | **~56 TB/yr (~392 TB / 7 yr WORM)** |
| **Hot Intraday Matching State** | Active T+0 + open T+1 trades (~80M legs × 500 B compact index) | **~40 GB RAM** (sharded cluster) |
| **Daily Break Volume (99.5% STP)** | 0.5% unmatched intraday -> 0.05% true EOD breaks | **~250K intraday -> ~25K true EOD** |

### Architectural Implications
- **Hot-State Partitioning Drives Latency:** At **150K FIX messages/sec** during Market-on-Close, doing full table scans in an RDBMS to match trades will lock up immediately. Because the active T+0/T+1 matching working set is only **~40 GB**, keeping open legs in **partitioned in-memory/RocksDB state** keyed by `(trade_date, security_id, legal_entity_id)` yields sub-second intraday matching and absorbs 4x Quadruple Witching bursts cleanly.
- **Two-Speed Ingestion Into One Canonical Backbone:** EOD batch files dump **150 GB** in 2 hours right before the 21:00 ET DTCC T+1 cutoff. We must parse and validate batch files in parallel (Spark/worker pools) and stream normalized canonical records onto the exact same **Kafka canonical bus** used by real-time FIX adapters, so the matching engine runs one unified logic path.
- **Tiered WORM Archival:** Keeping 7 years (**~392 TB**) in hot OLTP Postgres is prohibitively expensive and degrades index maintenance. Hot OLTP holds T+0 through T+30 days (~4.5 TB, partitioned by `trade_date`), while closed partitions roll off automatically into **S3 Object Lock (WORM) Parquet/Iceberg** for fast regulatory "As-Of" SQL queries.

---

## 4. Core Entities & Data Model

Capital markets reconciliation obeys three ironclad data rules:
1. **Fixed-Point Exact Arithmetic Only:** Never store prices, quantities, notional amounts, FX rates, or accrued interest as `FLOAT`/`DOUBLE`. Use `NUMERIC(28, 10)` (or scaled `BIGINT` with explicit scale) to handle fractional shares, 6-decimal FX pips, and 8-decimal bond prices without IEEE-754 drift.
2. **Preserve Raw Provenance Alongside Canonical Form:** Regulators and Ops need to compare the *normalized* trade with the *exact raw FIX tag string or ISO 20022 XML node* received from the exchange. Every canonical record stores an immutable pointer (`raw_object_uri` + `raw_payload_hash`).
3. **Bitemporal Immutability:** Never overwrite a matched record or break history. Track both **business time** (`trade_date`, `settle_date`) and **system time** (`recorded_at`, `superseded_at`) so the firm can prove what it knew at any historical timestamp.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Raw Feed Landing & 7-Yr Audit Archive** | **S3 / GCS with Object Lock (WORM) + Apache Iceberg** | Enforces SEC 17a-4(f) immutability natively; stores raw FIX/ISO/CSV files and closed Parquet partitions cheaply; supports SQL time-travel for regulators. |
| **Canonical Streaming Bus** | **Apache Kafka** (partitioned by `hash(security_id, trade_date)`) | Buffers 150K msg/sec MOC spikes; co-locates internal and external legs of the same instrument on the exact same partition for lock-free stateful matching. |
| **Stateful Matching Engine** | **Apache Flink (RocksDB state) + Sharded PostgreSQL** | Flink handles real-time 1:1 and windowed N:1 matching at `< 2s` p99; Sharded Postgres persists authoritative match groups, M:N batch runs, and ACID break workflows. |
| **Break Case Mgmt & Search** | **PostgreSQL (Authoritative) + OpenSearch (Read Index)** | Postgres guarantees ACID Four-Eyes approvals and optimistic concurrency; OpenSearch powers multi-dimensional Ops dashboards (filter by desk, aging SLA, notional risk, CUSIP). |

### Concrete Schema Outline (PostgreSQL, Partitioned by `trade_date`)

```sql
-- 1. Ingestion Control Manifest (Completeness & Duplicate File Guard)
CREATE TABLE feed_batches (
  batch_id           UUID        PRIMARY KEY,
  source_system      VARCHAR(48) NOT NULL,  -- OMS_EQ | CME_FIXML | DTCC_CNS
  feed_type          VARCHAR(16) NOT NULL,  -- FIX_STREAM | EOD_BATCH
  trade_date         DATE        NOT NULL,
  file_sha256        CHAR(64),              -- Prevents duplicate EOD file replay
  expected_row_count BIGINT,                -- From file trailer / control header
  ingested_row_count BIGINT      NOT NULL DEFAULT 0,
  control_notional   NUMERIC(28, 6),        -- Checksum sum of notional from trailer
  status             VARCHAR(24) NOT NULL,  -- RECEIVING|VALIDATED|REJECTED|COMPLETED
  raw_uri            TEXT        NOT NULL,  -- s3://worm-bucket/raw/...
  created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (source_system, trade_date, file_sha256)
);

-- 2. Canonical Trade Legs (Append-only bitemporal normalized records)
CREATE TABLE canonical_trades (
  trade_date         DATE           NOT NULL, -- Partition Key
  trade_leg_id       UUID           NOT NULL,
  side_source        VARCHAR(16)    NOT NULL, -- INTERNAL | EXTERNAL_VENUE | EXTERNAL_CCP
  source_system      VARCHAR(48)    NOT NULL,
  source_exec_id     VARCHAR(128)   NOT NULL, -- Venue ExecID / UTI / OMS Fill ID
  version_seq        INT            NOT NULL DEFAULT 1, -- Increments on Amend/Bust
  action_type        VARCHAR(16)    NOT NULL, -- NEW | AMEND | CANCEL_BUST
  legal_entity_id    VARCHAR(32)    NOT NULL, -- GSCO | JPMS | GSI (London)
  account_id         VARCHAR(64)    NOT NULL,
  security_id        VARCHAR(32)    NOT NULL, -- Canonical Security Master ID
  buy_sell           CHAR(1)        NOT NULL, -- 'B' | 'S'
  quantity           NUMERIC(24, 8) NOT NULL,
  price              NUMERIC(24, 10) NOT NULL,
  currency           CHAR(3)        NOT NULL,
  total_fees         NUMERIC(24, 8) NOT NULL DEFAULT 0,
  settle_date        DATE           NOT NULL,
  exec_timestamp_utc TIMESTAMPTZ    NOT NULL,
  match_status       VARCHAR(24)    NOT NULL, -- OPEN | MATCHED | UNMATCHED_BREAK | SUPERSEDED
  match_group_id     UUID,                    -- FK to match_groups when matched
  raw_payload_hash   CHAR(64)       NOT NULL,
  recorded_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
  superseded_at      TIMESTAMPTZ,             -- NULL = currently active version
  PRIMARY KEY (trade_date, trade_leg_id),
  UNIQUE (trade_date, source_system, source_exec_id, version_seq)
) PARTITION BY RANGE (trade_date);

-- 3. Match Groups (Supports 1:1, N:1, and M:N linkages immutably)
CREATE TABLE match_groups (
  trade_date         DATE           NOT NULL,
  match_group_id     UUID           NOT NULL,
  match_cardinality  VARCHAR(16)    NOT NULL, -- ONE_TO_ONE | N_TO_ONE | M_TO_N
  match_rule_stage   VARCHAR(32)    NOT NULL, -- PASS1_EXACT | PASS2_SPLIT | PASS3_NET | PASS4_FUZZY | FORCE_MATCH
  price_diff         NUMERIC(24, 10) NOT NULL DEFAULT 0,
  fee_diff           NUMERIC(24, 8) NOT NULL DEFAULT 0,
  status             VARCHAR(24)    NOT NULL, -- ACTIVE | BROKEN_BY_AMEND
  matched_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
  PRIMARY KEY (trade_date, match_group_id)
) PARTITION BY RANGE (trade_date);

-- 4. Recon Breaks & Maker-Checker Workflow
CREATE TABLE recon_breaks (
  break_id           UUID           PRIMARY KEY,
  trade_date         DATE           NOT NULL,
  settle_date        DATE           NOT NULL,
  break_category     VARCHAR(32)    NOT NULL, -- TIMING|MISSING_INTERNAL|MISSING_EXTERNAL|PRICE_DIFF|QTY_DIFF|FEE_DIFF
  severity           VARCHAR(16)    NOT NULL, -- P0_CRITICAL|P1_HIGH|P2_MEDIUM|P3_LOW
  notional_at_risk   NUMERIC(28, 4) NOT NULL, -- USD equivalent exposure
  assigned_desk      VARCHAR(64)    NOT NULL,
  status             VARCHAR(32)    NOT NULL, -- SUPPRESSED_TIMING|OPEN|IN_REVIEW|PENDING_CHECKER|RESOLVED|AUTO_CLOSED
  maker_user_id      VARCHAR(64),
  checker_user_id    VARCHAR(64),             -- CHECK (checker_user_id <> maker_user_id)
  resolution_code    VARCHAR(48),             -- AUTO_FEE_ADJ|OMS_BOOKED|VENUE_BUST|FORCE_MATCH_APPROVED
  version            BIGINT         NOT NULL DEFAULT 1, -- Optimistic locking
  opened_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
  sla_deadline_at    TIMESTAMPTZ    NOT NULL,
  resolved_at        TIMESTAMPTZ,
  CONSTRAINT chk_four_eyes CHECK (checker_user_id IS NULL OR checker_user_id <> maker_user_id)
);
```

> **Why `chk_four_eyes` lives at the database level:** Enforcing `checker_user_id <> maker_user_id` directly as a PostgreSQL `CHECK` constraint guarantees that even a bug in the UI or API layer can never let a single operator approve their own force-match or write-off.

---

## 5. API & System Interface Contract

External feeds arrive via FIX sessions and SFTP/MQ gateways; internal Operations UI, Risk Dashboards, and downstream Settlement/Regulatory engines interact over authenticated REST/gRPC APIs with strict RBAC and `Idempotency-Key` headers.

### 1. Canonical Event Contract (Internal Kafka Topic: `recon.trades.canonical`)
```json
{
  "event_id": "evt_9948120a",
  "batch_id": "bat_nyse_fix_20261220",
  "side_source": "EXTERNAL_VENUE",
  "source_system": "NYSE_DROPCOPY_01",
  "source_exec_id": "NY20261220-00884129",
  "action_type": "NEW",
  "legal_entity_id": "GSCO",
  "account_id": "PRIME_HEDGE_402",
  "security_id": "SEC_US0378331005",
  "buy_sell": "B",
  "quantity": "15000.00000000",
  "price": "189.4250000000",
  "currency": "USD",
  "total_fees": "42.15000000",
  "trade_date": "2026-12-20",
  "settle_date": "2026-12-21",
  "exec_timestamp_utc": "2026-12-20T15:59:58.412Z",
  "raw_payload_hash": "e3b0c44298fc1c149afbf4c8996fb924..."
}
```
*Note: All monetary and quantity values are serialized as **strings**, never JSON floating-point numbers, preventing IEEE-754 precision loss across services.*

### 2. Query Active Breaks (Ops Triage Dashboard — Keyset Pagination)
```http
GET /v1/breaks?trade_date=2026-12-20&status=OPEN&min_notional_usd=100000&sort=sla_deadline_at:asc&cursor=eyJpZCI6Ij...&limit=100
Authorization: Bearer <OIDC-JWT with Ops-Desk Claims>
```
**Response (`200 OK`):**
```json
{
  "summary": {
    "total_open_breaks": 142,
    "total_notional_at_risk_usd": "48250190.00",
    "pre_cutoff_critical_count": 7
  },
  "items": [
    {
      "break_id": "brk_88120c",
      "break_category": "PRICE_DIFF",
      "severity": "P0_CRITICAL",
      "notional_at_risk": "1420500.00",
      "internal_price": "189.4250",
      "external_price": "189.4550",
      "sla_deadline_at": "2026-12-20T20:30:00Z",
      "version": 2
    }
  ],
  "next_cursor": "eyJpZCI6ImJya184ODEyMGYifQ=="
}
```

### 3. Propose Break Resolution (Maker Step — Four-Eyes Workflow)
```http
POST /v1/breaks/{break_id}/proposals
Idempotency-Key: prop_brk_88120c_v2
If-Match: "version-2"
```
**Request:**
```json
{
  "action": "TRIGGER_OMS_AMEND",
  "target_price": "189.4550",
  "root_cause_code": "VENUE_AVG_PRICE_ROUNDING",
  "evidence_uri": "s3://worm-bucket/evidence/nyse_confirm_884129.pdf",
  "comment": "Confirmed with NYSE floor desk; OMS missed 3rd decimal tick."
}
```
*Transitions break `OPEN -> PENDING_CHECKER`. Returns `403 Forbidden` if caller holds Front Office trading role.*

### 4. Approve Break Resolution (Checker Step — Four-Eyes Enforcement)
```http
POST /v1/breaks/{break_id}/approvals
Idempotency-Key: appr_brk_88120c_v3
If-Match: "version-3"
```
**Request:**
```json
{
  "decision": "APPROVE",
  "signature_nonce": "mfa_webauthn_assertion_9f8a"
}
```
*Verifies `checker_id != maker_id`, validates MFA assertion for notional > `$1M`, commits state transition + Outbox remediation command atomically.*

### 5. Regulatory Point-in-Time "As-Of" Reconciliation Attestation
```http
GET /v1/audit/attestations?trade_date=2026-12-19&as_of_timestamp=2026-12-19T21:00:00Z&legal_entity=GSCO
```
*Returns the cryptographically signed Merkle root, total matched/unmatched counts, and reconciliation completeness proof exactly as the books stood at the 21:00 ET T+0 cutoff.*

---

## 6. High-Level Design (HLD) — Working Baseline

To bridge microsecond trading streams with massive EOD clearinghouse batches without maintaining two divergent matching codebases, the architecture unifies all feeds at an **Ingestion & Canonicalization Layer** before feeding a **Multi-Stage Matching Core**, an **Exception & Maker-Checker Engine**, and a **WORM Bitemporal Audit Store**.

```text
  [Internal OMS/EMS]   [Exchanges: NYSE/CME]   [CCPs: DTCC/LCH/OCC]
   (FIX Drop-Copy)       (FIX Drop-Copy)       (SFTP/MQ: ISO/FIXML/CSV)
          |                      |                        |
          v                      v                        v
  +-------+----------------------+---+      +-------------+-------------+
  | Real-Time FIX Gateway Cluster    |      | Batch File Landing &      |
  | (Seq Guard, Gap Fill, Parse)     |      | Completeness Validator    |
  +----------------+-----------------+      +-------------+-------------+
                   |                                      |
                   +------------------+-------------------+
                                      | (Raw Copy -> S3 WORM Archive)
                                      v
                        +-------------+-------------+
                        | Canonical Normalizer      |
                        | (Symbology, TZ, Fixed-Pt) |<-- [Security Master]
                        +-------------+-------------+
                                      |
                                      v
                        +-------------+-------------+
                        | Kafka: recon.canonical    |
                        | (Key: security+trade_date)|
                        +------+-------------+------+
                               |             |
            +------------------+             +-------------------+
            v                                                    v
  +---------+----------------+                        +----------+----------+
  | Intraday Stream Matcher  |                        | EOD Batch Matcher   |
  | (Flink: 1:1 & Window N:1)|                        | (M:N Net & Fuzzy)   |
  +---------+----------------+                        +----------+----------+
            |                                                    |
            +-------------------------+--------------------------+
                                      | (Match Groups & Unmatched Breaks)
                                      v
                        +-------------+-------------+
                        | Sharded Postgres (OLTP)   |
                        | (Bitemporal + Outbox)     |
                        +------+-------------+------+
                               |             |
              +----------------+             +------------------+
              v                                                 v
  +-----------+--------------+                       +----------+----------+
  | Break & Exception Engine |                       | Audit & Reg Engine  |
  | (Timing Filter, SLA,     |                       | (S3 WORM Iceberg,   |
  |  Auto-Fix, Four-Eyes UI) |                       |  CAT/MiFID/EMIR)    |
  +-----------+--------------+                       +---------------------+
              |
              v
  [OMS Amend / Settlement Affirm / Ops Alerts]
```

### Write Path Walkthrough (Intraday Stream + EOD Clearing Reconciliation)
1. **Ingress & Completeness Guard:** Real-time FIX gateways terminate exchange and OMS drop-copy sessions, enforce FIX sequence continuity (`MsgSeqNum`), and persist raw messages to **S3 WORM** asynchronously. For EOD batch files (e.g., DTCC CNS or CME FIXML), the **Batch File Validator** computes SHA-256 deduplication hashes and validates trailer control totals (row count + notional sum) before admitting a single record.
2. **Canonical Normalization:** The **Canonical Normalizer** queries the local cached **Security Master** to translate venue identifiers (`CUSIP`/`SEDOL`/`OCC symbol`) into a single `security_id`, converts prices/quantities to exact decimal strings, aligns UTC timestamps to `trade_date`/`settle_date`, and publishes to `recon.trades.canonical` partitioned by `hash(security_id, trade_date)`.
3. **Intraday Matching (T+0 Real-Time):** The **Flink Stream Matcher** reads both internal and external events for the same security on the same partition. Within `< 2s`, **Pass 1 (1:1 Exact)** and **Pass 2 (Windowed N:1 Split)** match ~98%+ of intraday volume. Any unmatched leg enters a **Timing Grace Window** before opening a real-time break.
4. **EOD Multi-Stage Matching (Pre-Cutoff):** As clearinghouse files arrive between 16:30–18:30 ET, the **EOD Batch Matcher** sweeps remaining open legs through **Pass 3 (M:N Netting)** and **Pass 4 (Configurable Tolerance/Fuzzy)**, writing immutable `match_groups` and `recon_breaks` into Sharded PostgreSQL.
5. **Triage, Remediation & Affirmation:** Low-risk tolerance breaks (e.g., `$0.02` SEC fee rounding) trigger **Auto-Remediation** via the Outbox to post an accounting adjustment. True economic breaks route to Operations desks ranked by **Notional at Risk** and **Time-to-Cutoff**. Once matched/resolved, an affirmation event flows to the Settlement Gateway ahead of the 21:00 ET DTCC deadline.

### Read Path Walkthrough (Ops Triage & Regulatory Audit)
1. **Live Ops Triage (`< 200ms`):** Outbox CDC streams break state mutations from PostgreSQL into **OpenSearch**. Operations analysts filter real-time breaks by desk, legal entity, asset class, aging SLA, and exposure without putting analytical query pressure on the matching database.
2. **Historical Regulatory "As-Of" Query:** When FINRA or an internal auditor asks *"Show me all unresolved EMEA Equities breaks as of 19:00 UTC on November 14th"*, the **Audit Engine** queries the bitemporal **Apache Iceberg** tables on S3 WORM (`WHERE recorded_at <= T AND (superseded_at IS NULL OR superseded_at > T)`), returning exact point-in-time proof backed by raw payload hashes.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline design cleanly handles happy-path 1:1 trades. Production capital markets reconciliation breaks down under five brutal real-world complexities. Let's engineer around each wall.

---

### Deep Dive 1: Heterogeneous Ingestion, Schema Drift & Canonical Symbology Normalization

#### The Bottleneck & Failure Scenario
A Tier-1 bank reconciles across 200+ external counterparties—none of whom speak the same dialect. NYSE sends FIX 4.2 with `Tag 55=BRK.B`; Bloomberg/internal OMS sends `BRK/B` or `FIGI`; Euroclear sends ISO 20022 `sese.023` XML keyed by `ISIN`; CME sends FIXML with embedded multi-leg spreads; and an emerging-market local broker drops a fixed-width CSV with shifting columns and no header. Worse, on the morning of a **corporate action** (e.g., a 10-for-1 stock split or ticker rename), the exchange uses the post-split CUSIP/price while a lagging internal back-office system still reports pre-split quantities—instantly generating 500,000 bogus `QTY_DIFF` and `PRICE_DIFF` breaks!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Venue-Specific Matching Logic (No Canonical Model)** | Fast to hack together for 1–2 exchanges. | Combinatorial explosion (`N internal OMS × M venues`); impossible to maintain rules or cross-venue reporting. | Never beyond 2 venues. |
| **B. Centralized ETL Scripts (Nightly Python/Informatica)** | Easy for batch CSVs. | Fails T+0 intraday risk visibility; brittle against FIX streams; slow to recover from schema drift. | Legacy T+2/T+3 back-offices. |
| **C. Schema-Registry Canonical Model + Plug-In Venue Adapters + Temporal Security Master** | Decouples parsing from matching; versioned Protobuf/Avro schemas catch drift at ingress; supports both FIX streams and EOD files identically. | Requires upfront investment in canonical taxonomy and Security Master cache sync. | **Chosen Approach** (Tier-1 global multi-asset banks). |

#### Concrete Mechanics
1. **Two-Layer Ingress Validation (Control Totals Before Parsing):** Never start matching against a truncated EOD file. Every batch adapter checks:
   - File-level SHA-256 against `feed_batches` (rejects accidental SFTP re-uploads).
   - Trailer control checks (`actual_rows == trailer_rows` AND `SUM(notional) == trailer_notional`). If a file is truncated, mark `status = REJECTED`, alert Ops immediately, and **hold** EOD break generation for that venue instead of creating 1M false `MISSING_EXTERNAL` breaks.
2. **Schema Drift Quarantine:** Each venue adapter maps raw messages to a versioned canonical Protobuf schema (`CanonicalTradeV3`). Unparseable rows or unknown enum values (e.g., a new exchange fee code) route to a **Quarantine / Parser-Error Queue** with the raw byte offset, never crashing the consumer or silently dropping trades.
3. **Temporal Security Master & Corporate Action Awareness:** Every normalization call resolves `(external_id_type, external_id, trade_date)` against an in-memory replicated **Security Master** (synced via CDC from GoldenSource/Bloomberg). The Security Master returns the canonical `security_id` plus any active `corporate_action_factor` (e.g., `split_ratio = 10`) for `trade_date`, allowing the normalizer to flag and align pre/post-split quantities automatically.

---

### Deep Dive 2: Multi-Stage Matching Engine — 1:1, N:1 Splits, M:N Netting & Cancel/Corrects

#### The Bottleneck & Failure Scenario
Simple `JOIN ON exec_id` matches barely 60–70% of institutional flow. In real markets:
- **N:1 Splits/Allocations:** An algorithmic VWAP order fills in 40 tiny 100-share street executions on Nasdaq (`40 external legs`), while the bank's prime brokerage books 1 aggregated average-price fill (`1 internal leg`), or 1 street fill gets allocated across 15 hedge fund sub-accounts.
- **M:N Netting:** DTCC/NSCC Continuous Net Settlement (CNS) nets 2,000 intraday buys and sells in `AAPL` for a clearing member down to 1 net delivery obligation.
- **Cancel/Corrects (Busts & Amends):** At 11:00 AM, Trade #100 matches 1:1. At 14:15 PM, the exchange sends a FIX `ExecType=G` (Trade Correct) changing price from `$189.42` to `$189.44`. If you blindly overwrite the trade row, your already-closed match group silently becomes invalid!
- **Combinatorial Explosion:** Naive subset-sum search across M internal and N external legs is NP-hard (`O(2^N)`) and will freeze the matching engine on high-volume tickers like `NVDA` or `SPY`.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. SQL Batch Joins in RDBMS** | Easy to express 1:1 joins. | Collapses under 150K msg/sec intraday load; terrible for stateful N:1/M:N grouping and unmatch-rematch loops. | Low-volume (<100K/day) hedge funds. |
| **B. Full Combinatorial Subset-Sum Solver** | Finds arbitrary hidden M:N combinations. | NP-hard blowup on liquid stocks; high risk of **false-positive matches** between unrelated fills. | Only bounded small groups (<15 legs) with human review. |
| **C. Deterministic Multi-Pass Waterfall (1:1 -> N:1 Keyed -> M:N Net -> Bounded Fuzzy)** | Linear `O(N)` performance; zero false positives on high-confidence passes; cleanly separates deterministic vs. tolerance matches. | Requires domain-configured grouping keys per asset class & venue. | **Chosen Approach** (Goldman/JPM production standard). |

#### Concrete Mechanics
Every trade leg flows through a **4-Pass Deterministic Waterfall**, partitioned by `(trade_date, security_id, legal_entity_id)` so all candidate legs reside on the exact same node:

```text
  [Open Internal & External Legs on Partition (trade_date, security_id)]
                                    |
     +------------------------------v------------------------------+
     | PASS 1: 1:1 Exact Match (Stream: Flink, <2s p99)            |
     | Key: (venue_exec_id | uti) + qty + price + side + settle_dt |
     +------------------------------+------------------------------+
                                    | (~85-92% matched immediately)
     +------------------------------v------------------------------+
     | PASS 2: N:1 / 1:N Split & Allocation Match (Stream/Micro)   |
     | Group by (parent_order_id | block_id, side, settle_dt)      |
     | Check: SUM(qty) exact & VWAP(price) within 1e-6             |
     +------------------------------+------------------------------+
                                    | (~98% cumulative matched)
     +------------------------------v------------------------------+
     | PASS 3: M:N Netted Clearing Match (EOD Batch / Pre-Cutoff)  |
     | Group by (clearing_acct, security_id, settle_dt, currency)  |
     | Check: Net Signed Qty (Buys - Sells) & Net Cash == CCP Net  |
     +------------------------------+------------------------------+
                                    | (~99.3% cumulative matched)
     +------------------------------v------------------------------+
     | PASS 4: Configurable Fuzzy / Tolerance Match (Strict Guard) |
     | Qty & Side MUST be exact! Tolerance ONLY on fees/FX/price   |
     | e.g., |fee_diff| <= MIN($25, 1 bps) -> Match + Auto-Adj     |
     +------------------------------+------------------------------+
                                    | (~99.6%+ matched; remainder -> Breaks)
                                    v
                   [Remaining Unmatched -> Break Engine]
```

**Handling Trade Busts & Amends Safely (Unmatch -> Re-Match State Machine):**
When a `CANCEL_BUST` or `AMEND` arrives referencing `source_exec_id`:
1. Never mutate the old row—append `version_seq = N+1` and stamp `superseded_at = NOW()` on `version_seq = N`.
2. If `version_seq = N` belonged to an active `match_group_id`, mark that match group `BROKEN_BY_AMEND` (atomic single-partition transaction).
3. Release **all** counterparty legs in that match group back to `OPEN` and immediately re-inject them (plus the amended leg, unless busted) into Pass 1. If the counterparty also sent an identical amend, they re-match automatically within milliseconds with zero Ops touch!

---

### Deep Dive 3: Timing Breaks vs. True Economic Breaks Under T+1 Windows

#### The Bottleneck & Failure Scenario
In intraday reconciliation, internal OMS fills arrive in 5ms, while a prime broker's drop-copy arrives 4 seconds later, and a CCP clearing confirm doesn't arrive until 17:15 ET. If the matching engine fires a `MISSING_EXTERNAL` alert every time one side arrives first, Operations gets buried under **50 million false alerts per day** ("alert fatigue"), causing analysts to miss the 20 genuine `$10M` unbooked trades before the **21:00 ET DTCC T+1 cutoff**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. EOD-Only Matching (Wait Until 18:00 ET)** | Zero intraday timing noise. | Desk trades all day blind to an unbooked $50M fill; leaves <3 hours before 21:00 ET T+1 cutoff to fix massive pileups. | Obsolete post-T+1 transition. |
| **B. Immediate Unmatched Alerting (Zero Grace)** | Instant detection. | Massive alert storm (millions of transient latency breaks); Ops ignores dashboard. | Never in production. |
| **C. Venue-Aware Grace Watermarks + Dynamic Escalation SLA** | Suppresses 99% of transient timing noise while surfacing real intraday breaks in minutes and accelerating priority as T+1 cutoff nears. | Requires maintaining per-venue latency SLAs & cutoffs calendar (US/EU/APAC holidays). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Venue-Specific Timing Grace Windows:** Each feed configuration declares an expected arrival SLA (`grace_window_sec`):
   - Direct Exchange FIX Drop-Copy (NYSE/Nasdaq): `grace = 30 seconds`.
   - Prime Broker / Algo Give-Up Drop-Copy: `grace = 15 minutes`.
   - EOD Clearinghouse Batch (DTCC/OCC): `grace = expected_file_arrival_time + 15 min` (e.g., `17:45 ET`).
2. **Suppressed Timing State (`SUPPRESSED_TIMING`):** When a single leg sits unmatched, Flink registers an event-time timer for `exec_timestamp + grace_window_sec`. While inside the grace window, the record is visible in "Pending Confirmation" metrics but triggers **zero Ops tickets**. If the matching leg arrives before the timer fires, the timer cancels silently (`auto-healed timing break`).
3. **T+0 to T+1 Escalation Ladder:** Once the grace timer expires, the break promotes to `OPEN` and its severity dynamically ratchets up based on **Time-to-Settlement-Cutoff** and **Notional Exposure**:

```text
  T+0 09:30 ET        16:00 ET     17:30 ET     19:00 ET     21:00 ET
  |---- Intraday -----|-- Close ---|- EOD Files |- Pre-Cut --|- DTCC ---|
  |                   |            |            |            | Cutoff   |
  | [0-30s] SUPPRESS  |            | Pass 3 & 4 | P0 Escalate| Settle   |
  | [>30s]  OPEN (P2) |            | runs on    | page VP Ops| Fail Risk|
  | [>$5M]  P0 Desk   |            | CCP batch  | & Desk Head| (T+1!)   |
  |         Alert now |            | files      |            |          |
```

*Exception override:* If an unmatched internal or external leg exceeds a desk's **Instant Risk Threshold** (e.g., `notional > $10M` or `DK` on an illiquid bond), shorten the grace window to `60 seconds` regardless of feed type so traders spot an unhedged fat-finger fill immediately.

---

### Deep Dive 4: Exception Workflow, Four-Eyes Approval & Auto-Remediation Safety

#### The Bottleneck & Failure Scenario
Even with 99.6% STP, 50M trades still leave ~20,000–25,000 breaks on heavy volume days. Manually keying fixes is too slow to beat T+1, yet naive auto-remediation is terrifying: a buggy rule that automatically posts OMS booking adjustments or force-matches `$100K` price breaks can silently leak millions in P&L—or be exploited by a rogue trader to conceal trading losses.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. 100% Manual Ops Resolution** | Human eyeball on every break. | Fails T+1 SLA at institutional scale; error-prone manual re-keying; massive Ops headcount cost. | Tiny boutique funds (<500 trades/day). |
| **B. Fully Autonomous Auto-Fix on All Breaks** | Fastest T+1 turnaround. | Unacceptable operational & fraud risk; violates SOX / OCC / Fed Model Risk Management (SR 11-7) controls. | Never in regulated banking. |
| **C. Tiered Risk-Gated Auto-Remediation + Strict Four-Eyes Maker-Checker** | Eliminates 70–80% of tedious low-risk noise (fee pennies, static data) automatically while enforcing dual-control on all economic risk. | Requires deterministic policy engine, circuit breakers, and segregation-of-duties IAM. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Risk-Gated Auto-Remediation Policy (Tier 1 Only):** A deterministic rules engine (version-controlled, Maker-Checker approved rules) may auto-remediate **only** when all invariants hold:
   - Quantity, Security, Side, and Settlement Date match **100% exactly**.
   - Break is purely non-principal fee/tax/rounding variance (`|diff| <= $25 USD` AND `<= 0.5 bps` of notional).
   - Daily cumulative auto-remediated dollar cap for the legal entity has **not** tripped its circuit breaker (e.g., `< $50,000/day` across the bank—if a venue fee bug causes 10,000 `$20` breaks, the circuit breaker halts auto-remediation at `$50K` and pages Ops instead of silently absorbing `$200K`!).
2. **Four-Eyes (Maker-Checker) State Machine for Economic Breaks:** Any OMS trade amendment, force-match, or write-off routes through a strict transactional workflow guarded by optimistic locking (`version`) and the DB-level `CHECK (checker_user_id <> maker_user_id)` constraint:

```text
  [OPEN] --(Auto-Rule & Cap OK)--> [AUTO_CLOSED] -> Outbox(Adj Journal)
    |
    |--(Manual Triage by Maker: Ops Analyst A)
    v
  [IN_REVIEW] --(Propose Fix + Root Cause + Evidence URI)
    |
    v
  [PENDING_CHECKER]  <-- Segregated Queue (Maker A & Front Office BLOCKED)
    |          |
    | Reject   | Approve (Ops Supervisor B + MFA if > $1M)
    v          v
  [OPEN]    [RESOLVED] --(ACID + Outbox)--> [OMS Amend/Ledger/Settle]
```

3. **Zero Lost-Update Protection:** If an exchange sends a late `AMEND` that resolves a break *while* Ops Analyst A is typing a manual force-match, the matching engine increments `recon_breaks.version` and transitions the break to `AUTO_CLOSED`. When Analyst A submits their proposal with stale `If-Match: "version-2"`, PostgreSQL rejects it with `409 Conflict`, preventing a duplicate manual booking on an already-healed trade.

---

### Deep Dive 5: Bitemporal Immutable Ledger, WORM Storage & Regulatory Proof (CAT / MiFID II / EMIR)

#### The Bottleneck & Failure Scenario
Regulators do not accept *"our current database says it matches."* Under **SEC Rule 17a-4(f)**, **FINRA CAT (Consolidated Audit Trail)**, **MiFID II RTS 22** (EU), and **EMIR Refit** (derivatives UTI matching), a bank must prove:
1. **Tamper-Evident History:** No engineer, DBA, or trader altered historical trade records or break resolutions after the fact.
2. **Point-in-Time Reconstructability:** If a trade on Monday (`T+0`) broke, was manually force-matched on Tuesday (`T+1`), and was then formally amended by the exchange on Thursday (`T+3`), the system must reproduce the exact reconciliation report *as it appeared at 21:00 ET on Monday*, *as of Tuesday*, and *as of Thursday*.
3. **Regulatory Cross-Checks:** A trade can match the exchange economically yet still fail regulatory reporting (e.g., missing **UTI** — Unique Transaction Identifier — under EMIR, or mismatched **FDID** / execution timestamp precision beyond `1ms` under CAT).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Mutable Tables + Nightly DB Backup Snapshots** | Simple schema. | Restoring backups to answer an auditor takes days; cannot query history cleanly; fails WORM tamper-evidence. | Non-regulated apps only. |
| **B. Event Sourcing Only (Kafka Infinite Retention)** | Full raw history. | Painful ad-hoc SQL regulatory queries across 7 years of data; expensive Kafka storage. | Streaming replay, not regulatory warehousing. |
| **C. Bitemporal Tables + S3 Object Lock (WORM) Iceberg + Merkle Run Attestations** | Sub-second SQL "As-Of" queries over 7 years; native SEC 17a-4 WORM compliance; cryptographic proof of run completeness. | Slightly higher storage (~1.5x) and disciplined append-only queries (`superseded_at IS NULL`). | **Chosen Approach** (Tier-1 banking gold standard). |

#### Concrete Mechanics
1. **Bitemporal Lineage:** Every row in `canonical_trades`, `match_groups`, and `recon_breaks` carries business time (`trade_date`, `settle_date`) and system time (`recorded_at`, `superseded_at`). Queries for live state filter `superseded_at IS NULL`; historical "As-Of `T`" queries filter `recorded_at <= T AND (superseded_at IS NULL OR superseded_at > T)`.
2. **Cryptographic Run Attestation:** At each EOD sign-off cutoff (APAC, EMEA, Americas), the Audit Engine computes a **Merkle Tree root hash** over all canonical trade hashes, match group IDs, and open break IDs for `(legal_entity_id, trade_date)` and writes the signed attestation JSON + raw Parquet snapshot to **AWS S3 Object Lock (Compliance Mode, 7-year retention)**—where not even the AWS root account can delete or overwrite files before expiry.
3. **Regulatory-Specific Recon Pass (Pass 5 — Non-Economic Fields):** After economic matching passes, a dedicated **Regulatory Recon Consumer** verifies non-economic compliance fields (EMIR UTI & LEI agreement, CAT timestamp drift `<= 50ms` vs. exchange clock, MiFID II trading capacity `DEAL`/`AOTC`/`MTCH`). Discrepancies open `REGULATORY_BREAK` tickets routed to Regulatory Operations without blocking cash/securities settlement.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Truncated / Corrupt EOD CCP File (e.g., DTCC file cut off at 30%)** | Triggers millions of fake `MISSING_EXTERNAL` breaks; Ops panics; downstream settlement halts. | **Ingress Completeness Gate** checks trailer row count & notional sum before releasing batch to Kafka. Marks batch `REJECTED`, suppresses EOD break promotion for that venue, and pages Ops + venue support to re-pull file. |
| **FIX Drop-Copy Disconnect During MOC Burst (16:00 ET)** | Missing intraday fills cause false breaks and blind risk desks. | FIX session tracks `MsgSeqNum`; on reconnect, issues automated **FIX ResendRequest (`35=2`)** to replay gaps. Deterministic `UNIQUE (trade_date, source_system, source_exec_id, version_seq)` deduplicates overlaps cleanly. |
| **Flink Matching Node Crash Mid-Day** | In-flight open legs lost from memory; breaks silently vanish. | Flink checkpoints RocksDB state incrementally to S3 every 30s aligned with Kafka offsets (`exactly-once` checkpoints). Recovery replays from last checkpoint in `< 45s` with zero lost trades. |
| **Duplicate EOD File Sent by Exchange Over SFTP** | Double-ingested external trades create 100% fake `MISSING_EXTERNAL` breaks. | `feed_batches` enforces `UNIQUE (source_system, trade_date, file_sha256)`. Even if a re-issued file has a new timestamp/hash, canonical `source_exec_id` idempotency absorbs unchanged rows and processes only true deltas. |
| **Auto-Remediation Bug / Venue Fee Schedule Change** | Engine silently absorbs hundreds of thousands in unintended fee write-offs. | **Auto-Remediation Circuit Breaker** tracks rolling hourly & daily USD write-off caps per legal entity and venue. Exceeding threshold halts auto-fixes immediately, leaves breaks `OPEN`, and pages On-Call + Ops Manager. |

### Resiliency Patterns
- **Venue & Asset-Class Bulkheads:** Isolate Kafka topics, parser worker pools, and Flink jobs by liquidity tier (`Tier 0`: US/EU Cash Equities & Listed Options -> `Tier 1`: Futures & FX -> `Tier 2`: Fixed Income & OTC). A malformed 20 GB OTC FpML file from LCH can never stall US Equities T+1 matching.
- **Deterministic Replayability ("Time-Machine Re-Run"):** Because all raw files and FIX logs land immutably in S3 WORM before normalization, Ops/Engineering can fix a broken venue parser or corporate action factor and deterministically replay a single venue's `batch_id` through the pipeline without duplicating unaffected venues.
- **Graceful Degradation Under 4x Volume (Quadruple Witching):** Auto-scale stateless normalizer pods and Flink parallelism; prioritize Pass 1/2 matching and **P0 high-notional breaks (`> $1M`)** ahead of P3 fee-penny breaks so the 21:00 ET DTCC affirmation cutoff is always met.

### Observability, Security & Compliance
- **Golden SLIs / Alerts:**
  - *Completeness (P0 Page):* `ingested_count - (matched_count + open_break_count + superseded_count) != 0` (must **always** be `0`—detects silent record drops!).
  - *T+1 Settlement Risk (P0 Page):* Unmatched notional USD within 2 hours of venue cutoff; missing expected EOD feed past SLA (`feed_arrival_lag > 15m`); aged breaks crossing T+1.
  - *Pipeline Health:* Intraday FIX-to-match latency (`p99 < 2s`), Kafka consumer lag per partition, STP match rate % by venue (sudden drop from 99.5% to 92% indicates parser/corporate-action drift), and Quarantine queue depth.
- **End-to-End Lineage Tracing:** Tag every record with `recon_lineage_id` flowing from Raw S3 URI -> Canonical Event -> Match Group -> Break Ticket -> Remediation Outbox -> Settlement Affirmation.
- **Zero-Trust & Segregation of Duties:** External feeds require mTLS + PGP payload encryption. RBAC enforces strict Chinese Walls: Front Office traders have read-only access to their desk's breaks; only Middle/Back Office Operations can act as Makers/Checkers; DB admins cannot alter S3 WORM archives.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: On a Quadruple Witching or volatile macro shock day, volume spikes 4x (200M internal fills), yet the 21:00 ET DTCC T+1 cutoff does not move. How does your architecture guarantee we still make cutoff?**
> Three mechanisms protect the cutoff: (1) Kafka partitions by `(security_id, trade_date)` with pre-warmed headroom and auto-scaling normalizer/Flink workers absorb the 4x ingest spike linearly; (2) our **Bulkhead Priority Queue** processes high-notional institutional & CNS-eligible trades ahead of low-notional retail/fee-only breaks; and (3) dynamic **T+0 Pre-Cutoff Triage** ranks breaks by `notional_at_risk × fail_penalty_rate`, ensuring Ops resolves the top 5% of breaks representing 95% of settlement exposure well before 21:00 ET.

**Q2: What happens if an exchange sends an unsolicited Trade Bust (`Cancel`) at 19:30 ET for a trade that matched 1:1 at 11:00 AM and was already sent to downstream Settlement?**
> Our bitemporal append-only model appends a `CANCEL_BUST` version (`version_seq = 2`), marks the 11:00 AM `match_group` as `BROKEN_BY_AMEND`, and immediately checks the downstream **Settlement State**. Because the trade was already affirmed, the Exception Engine elevates it to a `P0_POST_AFFIRM_BUST` break, automatically emits a **Settlement Hold / Cancel Instruction** (if prior to DTCC CNS lock), and pages the trading desk (since their intraday hedge just disappeared!).

**Q3: How do you prevent false-positive matches when high-frequency algos execute two identical 100-share `AAPL` buys at `$189.42` within the same millisecond, and one is missing on the exchange?**
> Pass 1 (1:1 Exact) requires a **unique execution identifier** (`venue_exec_id` / FIX Tag `17` ExecID or clearing `UTI`), never matching on `(security, qty, price)` alone. If one fill lacks a matching `ExecID`, it drops to Pass 2/4 where we enforce **strict 1-to-1 consumption** (a matched leg is atomically claimed and removed from the candidate pool) plus tight execution-timestamp proximity (`<= 500ms`) and `clOrdID` linkage. The single matched pair closes, and the genuinely missing second fill reliably surfaces as a `MISSING_EXTERNAL` break.

**Q4: How do you prevent a rogue trader from hiding a $5M trading loss by abusing force-matches or tolerance rules?**
> Defense in depth across four layers: (1) **Segregation of Duties** blocks Front Office IAM roles from ever proposing or approving break resolutions; (2) **DB-enforced Four-Eyes (`CHECK checker <> maker`)** + MFA requires an independent Ops supervisor to approve any force-match or write-off; (3) **Hard Tolerance Caps** forbid fuzzy matching on quantity, security, or price beyond strict basis-point ceilings; and (4) **Daily Cumulative Write-Off Circuit Breakers** + immutable S3 WORM audit trails flag any anomalous pattern of force-matches by desk or operator to Internal Audit.

**Q5: How does this pipeline adapt to complex multi-leg OTC Derivatives (e.g., Interest Rate Swaps cleared at LCH SwapClear via FpML) that don't have a simple `price × quantity`?**
> Our Canonical Schema uses an **extensible asset-class payload** (`asset_class = EQUITY | OPTION | FX | IRS_SWAP`) paired with pluggable **Asset-Class Matching Profiles**. For IRS swaps (`FpML`), Pass 1 matches on the regulatory **UTI (Unique Transaction Identifier)** and economic attributes (`notional`, `fixed_rate`, `floating_index`, `effective_date`, `maturity_date`, `pay_receive_leg`, `day_count_convention` like `ACT/360`), while tolerance rules govern NPV/upfront-fee rounding rather than share price. The exact same ingestion, bitemporal lineage, Four-Eyes workflow, and WORM audit backbone handles all asset classes uniformly.

**Q6: How do you reconcile intraday vs. EOD when an exchange's real-time FIX drop-copy reports gross execution fills, but DTCC's EOD file only reports netted CNS positions?**
> Treat this as a **2-Tier Hierarchical Reconciliation** (Intraday Street Recon + EOD Clearing Recon). Tier 1 reconciles Internal OMS fills against **Exchange FIX Drop-Copy** intraday (1:1 and N:1) to guarantee our trade capture is 100% accurate in real time. Tier 2 takes our already-verified internal fills, aggregates them by `(clearing_account, security_id, settle_date, currency)` using DTCC's exact netting rules (Pass 3: M:N Netting), and reconciles that net position against **DTCC's EOD CNS file**. If Tier 2 breaks while Tier 1 is clean, we immediately know the bug is in clearing submission/give-up routing rather than trade execution!

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Unified **Canonical Kafka Bus** bridging real-time **FIX Drop-Copy** + **EOD Batch Files (ISO 20022/FIXML/CSV)** into **Flink (Intraday)** + **Batch (M:N EOD)** matchers. |
| **Partitioning & Hot State** | Partition Kafka & Flink RocksDB state (~40 GB hot) by **`(trade_date, security_id, legal_entity_id)`** so both legs of a trade co-locate lock-free. |
| **Ingestion Safety** | **Completeness Gate** validates file SHA-256 + trailer row count & notional sum before matching; Temporal **Security Master** resolves CUSIP/ISIN/corporate actions. |
| **Multi-Stage Matching** | 4-Pass Deterministic Waterfall: **1:1 Exact (`ExecID`) -> N:1 Split/Alloc -> M:N Netting (CNS) -> Bounded Tolerance** (exact qty/side always; fees/FX bounded). |
| **Busts & Amends** | Append-only `version_seq`; mark old `match_group` as `BROKEN_BY_AMEND`; release counterparty legs to `OPEN` and auto-re-match cleanly. |
| **Timing vs. True Breaks** | Venue-aware **Grace Windows** (`SUPPRESSED_TIMING`) kill latency alert storms; dynamic SLA escalates by **Notional at Risk** & **Time-to-21:00 ET T+1 Cutoff**. |
| **Exception & Governance** | Risk-gated **Auto-Remediation** with daily USD circuit breaker; DB-enforced **Four-Eyes Maker-Checker** (`checker <> maker`), optimistic locking, zero Front Office write access. |
| **Audit & Compliance** | **Bitemporal schema** (`trade_date` + `recorded_at`/`superseded_at`) + **S3 Object Lock WORM (7-yr SEC 17a-4)** Iceberg + Merkle run attestations + **CAT/MiFID II/EMIR** checks. |
