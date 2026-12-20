# Design a Real-Time Foreign Exchange (FX) Pricing, Rate-Lock & Conversion Engine

> **Target Context:** Investment Banking & FX (Goldman Sachs, JPMorgan Chase, Stripe)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Foreign Exchange (FX) Pricing, Rate-Lock & Conversion Engine continuously ingests streaming institutional liquidity from Tier-1 banks and Electronic Communication Networks (ECNs), computes client-specific executable exchange rates, issues time-bound **Guaranteed Rate-Lock Quotes**, executes atomic multi-currency conversions into an immutable double-entry ledger, and dynamically nets and hedges residual currency exposure in the wholesale market. Whether powering an investment bank's single-dealer FX platform (Goldman Sachs Marquee, JPMorgan Execute) or embedded multi-currency commerce (Stripe FX Quotes & Payouts), the engine acts as a **principal risk-bearing market maker**: every rate it quotes is a live financial commitment backed by the firm's own balance sheet.

Three core architectural tensions make this system uniquely demanding at scale:

1. **Sub-Millisecond Market Volatility vs. Guaranteed Rate-Locks (Adverse Selection):** FX is the world's largest, fastest decentralized market ($7.5T+ daily volume). During macro releases (US CPI, FOMC rate decisions), `EUR/USD` can move 50+ basis points in milliseconds. Issuing a locked quote grants the caller a free short-dated option: if stale liquidity leaks into a quote or a fast counterparty spots a lagging price, latency arbitrageurs ("snipers") will harvest risk-free profit straight out of the firm's treasury.
2. **Lock-Free In-Memory Pricing vs. Strictly Consistent Financial Execution:** The pricing pipeline must ingest over a million market-data ticks per second and price tens of thousands of quotes per second with single-digit millisecond latency—impossible if touching a disk-backed database. Yet conversion execution demands strict ACID guarantees: single-use quote redemption, zero double-conversions on retries, and mathematically balanced multi-currency accounting.
3. **Internal Netting Efficiency vs. Unhedged Treasury Risk:** Hedging every $25 cross-border checkout conversion 1-for-1 with an external bank destroys margin via ticket fees and wide odd-lot spreads. Conversely, holding opposing flows too long to maximize internal netting leaves the firm exposed to catastrophic mark-to-market losses if a currency gaps before the residual position is hedged.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-LP Liquidity Aggregation & Consolidated Order Book:** Ingest streaming executable quotes (bid/ask ladders across notional tiers) from 10–20 Tier-1 Liquidity Providers (LPs) and ECNs via FIX/SBE, normalize currency pairs, and build a real-time consolidated Volume-Weighted Average Price (VWAP) book—including synthetic cross-pair triangulation (e.g., `BRL/JPY` via `USD`).
2. **Real-Time Tiered Pricing & Streaming Fan-Out:** Apply client-tier spreads, volume-bracket markups, real-time inventory skew, and weekend/volatility buffers; stream conflated live rates to web/mobile/institutional clients over WebSockets/gRPC/FIX.
3. **Cryptographically Signed Rate-Lock Quotes:** Issue immutable, tamper-proof FX quotes with guaranteed rates and configurable TTLs—ranging from short-lived institutional/API locks (`5–60s`) to extended guaranteed checkout locks (`1–72 hours`)—bounded by notional caps and single-use redemption.
4. **Atomic Multi-Currency Conversion Execution:** Redeem a valid rate-lock (or execute at live market rate within a client's slippage tolerance), atomically debit the source currency and credit the target currency, and post balanced multi-currency double-entry ledger journals.
5. **Real-Time Position Tracking, Internal Netting & Automated Hedging:** Continuously aggregate net open currency exposure across all executed conversions and active extended locks, offset opposing flows internally, and auto-hedge residual risk with external LPs via Smart Order Routing (SOR).
6. **Stale-Price Guardrails & Regulatory Audit Lineage:** Automatically quarantine lagging or outlier LP feeds, score counterparty flow toxicity, and persist a microsecond-timestamped audit trail linking every LP tick -> issued quote -> client conversion -> external LP hedge fill (MiFID II / FX Global Code).

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Pricing & Quote Latency** | Tick-to-consolidated-book: `< 2ms` p99; REST/gRPC Quote API: `< 25ms` p99; WebSocket rate push: `< 50ms` p99. |
| **Execution Latency** | Atomic FX conversion commit (including quote verification & ledger write): `< 100ms` p99. |
| **Correctness (Top Priority)** | **Zero double-redemption** of single-use quotes, **zero unbalanced multi-currency journals**, and **zero unhedged exposure breaches** past hard risk limits. |
| **Consistency Model** | **Strong ACID consistency** for quote redemption, balances, and double-entry ledger; **monotonic sequence-ordered streaming** (latest-wins) for live prices; **< 500ms eventual sync** for risk netting. |
| **Availability** | **99.99%** for Quote & Conversion APIs during global FX hours (Sun 5pm ET – Fri 5pm ET), plus **24/7 graceful weekend pricing** with volatility buffers for commerce. |
| **Durability & Compliance** | **Zero data loss (`RPO = 0`)** on conversions/ledger via synchronous Multi-AZ replication; **7+ years** WORM audit trail with PTP/NTP clock sync (`< 1ms` drift for MiFID II RTS 25). |
| **Security & Anti-Abuse** | Cryptographically signed quotes (Ed25519 / HMAC-SHA256 with HSM key rotation), anti-replay enforcement, per-tenant notional & velocity limits. |

### Out of Scope
- Physical interbank cash settlement rails (CLS, SWIFT MT/ISO 20022 Nostro wires)—our engine emits settled value-date instructions to an external Treasury Settlement Service.
- Exotic FX derivatives (barrier options, non-deliverable swaps, structured notes)—we cover Spot (`T+0`/`T+1`/`T+2`), outright short-dated Forwards, and Guaranteed Rate-Locks.
- Customer KYC/AML onboarding and sanctions screening (enforced by upstream Identity/Compliance gateways).

---

## 3. Back-of-the-Envelope Estimations

Assume a tier-1 global FX platform operating at **Goldman Sachs / JPMorgan / Stripe** combined scale: **150 currency pairs** (28 G10/major + 122 EM/exotic), **15 Tier-1 LPs/ECNs**, **50M daily conversions** (~$50B daily notional volume), and **50K concurrent streaming rate subscribers**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Inbound LP Market Ticks** | 15 LPs × 150 pairs × 50 ticks/s avg (500/s macro peak) | **~112K ticks/s avg, ~1.1M/s peak** |
| **Outbound Stream Updates** | 50K WS clients × 10 pairs × 2 conflated updates/s | **~1M outbound msgs/sec** |
| **Rate-Lock Quote QPS** | 10:1 quote-to-trade ratio × 50M conversions/day | **500M/day (~5.8K avg, ~40K peak)** |
| **Conversion Execution TPS** | 50M conversions/day (10x spike at London 4pm Fix/sales) | **~580 TPS avg, ~6,000 TPS peak** |
| **External LP Hedge Orders** | 85–90% netted internally; residual batched into clips | **~5–50 hedge orders/sec peak** |
| **In-Memory Order Book RAM** | 150 pairs × 15 LPs × 10 depth rungs × 256 B + configs | **< 100 MB** (fits inside CPU cache/RAM) |
| **Active Rate-Lock State** | 2.4M short locks (60s) + 20M extended locks × 512 B | **~12 GB RAM** |
| **Raw Tick Audit Storage** | 112K ticks/s × 120 B × 86,400s (5:1 Parquet compress) | **~1.16 TB/day raw (~84 TB/yr cold)** |
| **Conversion & Ledger DB** | 50M trades/day × 4 ledger legs × 250 B | **~50 GB/day (~18 TB/yr, 90 TB/5yr)** |

### Architectural Implications
- **Pure In-Memory, Lock-Free Pricing Core:** The entire consolidated order book for all 150 pairs occupies `< 100 MB`, yet inbound market data peaks at **1.1M ticks/sec**. Touching PostgreSQL or even Redis on the tick ingestion path is non-starter; each currency-pair shard must run in-memory on pinned threads using lock-free ring buffers (LMAX Disruptor / Aeron pattern).
- **Stateless Cryptographic Quote Issuance:** At **40,000 quotes/sec** with a **90% expiration/abandonment rate**, writing every quote to PostgreSQL would burn 90% of our OLTP write capacity on garbage rows. Short-TTL quotes (`<= 5 min`) must be issued **statelessly as cryptographically signed tokens** and persisted to Postgres *only when redeemed* (extended multi-hour checkout locks are persisted asynchronously for risk delta tracking).
- **Separated Write & Audit Planes:** Conversion commits peak at **6,000 TPS**—easily served by **account-sharded PostgreSQL** (`16–32 shards`)—while the **1.1M ticks/sec** MiFID II audit stream bypasses OLTP entirely, flowing via Aeron/Kafka into ClickHouse and S3 Iceberg (Parquet).

---

## 4. Core Entities & Data Model

Two hard financial engineering invariants govern every schema and wire payload in an FX engine:
1. **Zero Floating-Point Arithmetic (`FLOAT`/`DOUBLE` Forbidden):** Binary floats cannot represent decimal rates like `1.0845` accurately and accumulate silent rounding drift over 50M daily trades. Store all monetary amounts as `BIGINT` minor units (`NUMERIC(20,0)`) paired with ISO-4217 currency codes (respecting 0-decimal `JPY`, 2-decimal `USD`/`EUR`, 3-decimal `KWD`), and store FX rates as **fixed-point `BIGINT` scaled by `10^8`** (e.g., `1.08452500 -> 108452500`, named `*_e8`) with explicit `BASE/QUOTE` convention and deterministic banker's rounding (`HALF_EVEN`).
2. **Independent Per-Currency Double-Entry Balance:** A conversion debits `USD` and credits `EUR`. You cannot balance a `USD` debit directly against a `EUR` credit in one currency bucket. Every conversion posts **two self-balancing currency legs** bridged through `FX_CLEARING` accounts so `SUM(DR) == SUM(CR)` holds *strictly within every single currency*.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Consolidated Book & Pricing Core** | **In-Memory Stateful Service** (Rust/Java + Aeron/Disruptor) | Sub-2ms tick-to-book updates at 1.1M ticks/s; zero DB I/O or lock contention. |
| **Accounts, Redeemed Quotes, Conversions, Outbox** | **Sharded PostgreSQL** (sharded by `account_id`) | Local single-shard ACID transactions across debit, credit, single-use `quote_id` uniqueness, and Outbox emission. |
| **Multi-Currency Ledger** | **PostgreSQL** (Append-Only, Range-Partitioned by `posted_at`) | Enforces per-currency balanced journals (`SUM(D) == SUM(C)`), immutable audit triggers, clean monthly cold archival. |
| **Replay Guard, Exposure Limits & Extended Locks** | **Redis Cluster** (AOF + Sentinel/Replication) | Sub-millisecond check for fast-reject quote replay, rolling client notional caps, and extended checkout lock tracking. |
| **Market Ticks, Quote Audit & Toxic Flow Analytics** | **Kafka + ClickHouse + S3 Iceberg (WORM)** | High-throughput ingestion of 1.1M ticks/s, instant T+1s/T+30s markout queries, 7-year MiFID II compliance at low cost. |

### Concrete Schema Outline (PostgreSQL, Sharded by `account_id`)

```sql
-- 1. Multi-Currency Customer Sub-Accounts (Co-located on account_id shard!)
CREATE TABLE currency_accounts (
  account_id      UUID        NOT NULL, -- Shard Key
  currency_code   CHAR(3)     NOT NULL, -- ISO-4217 (USD, EUR, JPY, ...)
  available_minor BIGINT      NOT NULL CHECK (available_minor >= 0),
  pending_minor   BIGINT      NOT NULL DEFAULT 0,
  version         BIGINT      NOT NULL DEFAULT 1, -- Optimistic lock
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (account_id, currency_code)
);

-- 2. Redeemed & Extended FX Quotes (Short quotes inserted ONLY on redeem)
CREATE TABLE fx_quotes (
  account_id         UUID        NOT NULL,
  quote_id           UUID        NOT NULL,
  currency_pair      CHAR(7)     NOT NULL, -- e.g., 'EUR/USD' (BASE/QUOTE)
  side               VARCHAR(4)  NOT NULL, -- 'BUY' or 'SELL' (of BASE ccy)
  sell_ccy           CHAR(3)     NOT NULL,
  sell_amount_minor  BIGINT      NOT NULL,
  buy_ccy            CHAR(3)     NOT NULL,
  buy_amount_minor   BIGINT      NOT NULL,
  mid_rate_e8        BIGINT      NOT NULL, -- Wholesale mid at quote time
  client_rate_e8     BIGINT      NOT NULL, -- Guaranteed all-in rate
  markup_bps         INT         NOT NULL, -- Client tier + lock premium
  lp_book_seq        BIGINT      NOT NULL, -- Audit pointer to tick snapshot
  value_date         DATE        NOT NULL, -- T+0 / T+1 / T+2 settlement date
  expires_at         TIMESTAMPTZ NOT NULL,
  status             VARCHAR(16) NOT NULL, -- LOCKED|REDEEMED|EXPIRED|VOIDED
  PRIMARY KEY (account_id, quote_id)
);

-- 3. Executed FX Conversions (Single-use quote_id + Idempotency-Key)
CREATE TABLE fx_conversions (
  account_id         UUID        NOT NULL,
  conversion_id      UUID        NOT NULL,
  quote_id           UUID        NOT NULL,
  idempotency_key    VARCHAR(128) NOT NULL,
  sell_ccy           CHAR(3)     NOT NULL,
  sell_amount_minor  BIGINT      NOT NULL,
  buy_ccy            CHAR(3)     NOT NULL,
  buy_amount_minor   BIGINT      NOT NULL,
  executed_rate_e8   BIGINT      NOT NULL,
  mid_rate_e8        BIGINT      NOT NULL, -- Captured for PnL attribution
  value_date         DATE        NOT NULL,
  status             VARCHAR(16) NOT NULL, -- EXECUTED|SETTLED|REVERSED
  created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (account_id, conversion_id),
  UNIQUE (account_id, quote_id),           -- Strict single-use lock!
  UNIQUE (account_id, idempotency_key)     -- Safe retries!
);

-- 4. Multi-Currency Double-Entry Ledger (Append-Only, Partitioned)
-- Invariant: For every (journal_id, currency_code), SUM(D) == SUM(C)
CREATE TABLE fx_ledger_entries (
  journal_id      UUID        NOT NULL,
  entry_seq       SMALLINT    NOT NULL,
  account_id      UUID        NOT NULL,
  ledger_account  VARCHAR(64) NOT NULL, -- CUST:acct:USD | FX_CLEAR:USD | FX_REV:USD
  currency_code   CHAR(3)     NOT NULL,
  direction       CHAR(1)     NOT NULL, -- 'D' (Debit) or 'C' (Credit)
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  conversion_id   UUID        NOT NULL,
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (posted_at, journal_id, entry_seq)
) PARTITION BY RANGE (posted_at);

-- 5. Transactional Outbox (Feeds Risk/Netting Engine & Audit Pipeline)
CREATE TABLE outbox_events (
  event_id     UUID        PRIMARY KEY,
  account_id   UUID        NOT NULL,
  topic        VARCHAR(64) NOT NULL, -- e.g., 'fx.conversion.executed'
  partition_key VARCHAR(32) NOT NULL, -- currency_pair (serializes risk!)
  payload      JSONB       NOT NULL,
  published_at TIMESTAMPTZ,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

> **Why `partition_key = currency_pair` on `outbox_events`:** While OLTP conversions are sharded by `account_id` so a customer's balances commit locally, downstream Risk & Netting aggregates exposure **by currency pair**. Routing `fx.conversion.executed` events to Kafka keyed by `currency_pair` guarantees ordered, lock-free position accumulation per pair.

---

## 5. API & System Interface Contract

An institutional-grade FX engine speaks three distinct protocols: **FIX/SBE** to wholesale Liquidity Providers, **WebSocket/gRPC streaming** for live pricing ladders, and **idempotent REST/gRPC** for rate-locks and conversions.

### 1. LP Inbound Market Data & Outbound Hedge Execution (FIX 4.4 / SBE)
Over dedicated co-located cross-connects (Equinix LD4 / NY4 / TY3), LPs stream incremental depth ladders (`35=W` / `35=X`) and our Auto-Hedger dispatches IOC/FOK orders (`35=D`):
```text
# Inbound LP Ladder Snapshot (FIX 4.4 - JPMorgan EUR/USD)
35=W | 49=LP_JPM | 55=EUR/USD | 262=REQ_01 | 52=20261220-12:15:00.124850
  269=0 (Bid) | 270=1.08450 | 271=1000000  | 299=JPM_Q91A
  269=0 (Bid) | 270=1.08448 | 271=5000000  | 299=JPM_Q91B
  269=1 (Ask) | 270=1.08452 | 271=1000000  | 299=JPM_Q91C

# Outbound Auto-Hedge Order (Immediate-or-Cancel, Deterministic ClOrdID)
35=D | 11=hdg:EURUSD:0098421 | 55=EUR/USD | 54=1 (Buy) | 38=2000000
     | 40=2 (Limit) | 44=1.08453 | 59=3 (IOC) | 117=JPM_Q91C
```

### 2. Streaming Executable Tiered Rates (WebSocket / gRPC Stream)
```http
WSS /v1/fx/stream?pairs=EUR/USD,GBP/USD
Authorization: Bearer <JWT>
```
**Server Push Payload (Conflated every 100–250ms per client tier):**
```json
{
  "pair": "EUR/USD",
  "seq": 88419204,
  "status": "EXECUTABLE",
  "server_ts_us": 1797768900125100,
  "value_date": "2026-12-22",
  "rungs": [
    { "max_notional": 100000,  "bid": "1.08442", "ask": "1.08460" },
    { "max_notional": 1000000, "bid": "1.08438", "ask": "1.08464" },
    { "max_notional": 5000000, "bid": "1.08430", "ask": "1.08472" }
  ]
}
```

### 3. Request Cryptographically Signed Rate-Lock Quote
```http
POST /v1/fx/quotes
Authorization: Bearer <JWT>
X-Tenant-Id: merchant_acme
```
**Request:**
```json
{
  "sell_currency": "USD",
  "buy_currency": "EUR",
  "fixed_side": "SELL",
  "amount_minor": 1000000,
  "lock_duration_sec": 30,
  "value_date_tenor": "SPOT"
}
```
**Response (`200 OK`, `< 25ms` p99):**
```json
{
  "quote_id": "qt_01JH8X9K2M",
  "currency_pair": "EUR/USD",
  "sell_currency": "USD",
  "sell_amount_minor": 1000000,
  "buy_currency": "EUR",
  "buy_amount_minor": 921999,
  "guaranteed_rate": "1.08460000",
  "mid_rate": "1.08451000",
  "fee_breakdown": { "tier_markup_bps": 6, "lock_premium_bps": 2 },
  "issued_at": "2026-12-20T12:15:00.126Z",
  "expires_at": "2026-12-20T12:15:30.126Z",
  "quote_token": "v1.eyJxaWQiOiJxdF8wMUpIOFg5SzJ...<Ed25519_sig>"
}
```

### 4. Execute Atomic FX Conversion (Idempotent Redemption)
```http
POST /v1/fx/conversions
Authorization: Bearer <JWT>
Idempotency-Key: conv_order_994812
```
**Request:**
```json
{
  "account_id": "acct_8812",
  "quote_token": "v1.eyJxaWQiOiJxdF8wMUpIOFg5SzJ...<Ed25519_sig>",
  "client_ref": "checkout_sess_4412"
}
```
**Response (`201 Created`, `< 100ms` p99):**
```json
{
  "conversion_id": "fx_01JH8XAA7P",
  "quote_id": "qt_01JH8X9K2M",
  "journal_id": "jrn_992817",
  "sell": { "currency": "USD", "amount_minor": 1000000 },
  "buy":  { "currency": "EUR", "amount_minor": 921999 },
  "executed_rate": "1.08460000",
  "value_date": "2026-12-22",
  "status": "EXECUTED"
}
```
*(Calling `POST /v1/fx/conversions` again with the same `Idempotency-Key` returns the original `201` response. Calling it with a different `Idempotency-Key` and the same `quote_token` returns `409 Conflict: QUOTE_ALREADY_REDEEMED`.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture splits cleanly into three decoupled planes: the **Ultra-Low-Latency Pricing Plane** (in-memory LP aggregation, stale-price guardrails, and stateless quote signing), the **Transactional Execution Plane** (account-sharded Postgres ACID ledger + Outbox), and the **Real-Time Risk & Hedging Plane** (netting engine, inventory skew feedback loop, and FIX Smart Order Router).

```text
+------------------+  +------------------+  +------------------+
| LP 1: JPMorgan   |  | LP 2: Goldman    |  | ECNs: EBS / LSEG |
+--------+---------+  +--------+---------+  +--------+---------+
         |  FIX / SBE (LD4/NY4 Cross-Connects)       |
         +---------------------+---------------------+
                               v
                  +------------+-------------+
                  | FIX Market Data Gateways |
                  +------------+-------------+
                               | (Aeron / UDP Multicast)
          +--------------------+--------------------+
          v                                         v
+---------+------------------+          +-----------+------------+
| Pricing & Aggregation Core |          | MiFID II Audit Stream  |
| - Consolidated VWAP Book   |          | (Kafka -> ClickHouse   |
| - Stale / Outlier Guard    |          |  + S3 Iceberg WORM)    |
| - Tier Spread + Risk Skew  |<----+    +------------------------+
+----+-------------------+---+     |
     |                   |         | (Real-Time Inventory Skew)
     v                   v         |
+----+-------------+ +---+---------+----+   +--------------------+
| WS/gRPC Stream   | | Stateless Quote  |   | Risk & Netting     |
| Fanout/Conflator | | Signer (Ed25519) |   | Engine (Per-Pair   |
+--------+---------+ +--------+---------+   | Net Open Position) |
         |                    |             +---------+----------+
         +---------+----------+                       ^  |
                   v                                  |  | (Breach)
         +---------+----------+                       |  v
         | API Gateway / Auth |                       | +--------+--------+
         +---------+----------+                       | | Auto-Hedger &   |
                   | (POST /conversions)              | | Smart Order Rtr |
                   v                                  | +--------+--------+
         +---------+----------+                       |          |
         | Conversion Exec    |                       |          v
         | Service (Verify +  |                       | +--------+--------+
         |  Replay/Limit Chk) |                       | | FIX Order GW    |
         +---------+----------+                       | | (ClOrdID / IOC) |
                   |                                  | +--------+--------+
                   v                                  |          |
         +---------+----------+                       |          +--> LPs
         | Sharded PG DB      |--(Outbox CDC)---------+
         | (Balances, Quotes, |
         |  Ledger, Outbox)   |
         +--------------------+
```

### Read / Pricing Path Walkthrough (Streaming & Rate-Lock Issuance)
1. **Market Data Ingestion:** Co-located **FIX/SBE Gateways** normalize raw LP ladders into compact binary structs stamped with PTP hardware timestamps and publish over low-latency Aeron IPC/multicast to the **Pricing & Aggregation Core**.
2. **Book Aggregation & Guardrails:** A dedicated thread per currency-pair shard validates LP heartbeats, filters price outliers, builds the consolidated full-depth VWAP order book, and triangulates synthetic cross-pairs (`A/B` via `USD`).
3. **Price Computation & Fan-Out:** The pricing core layers on client-tier spread, notional-bracket depth adjustment, live **inventory skew** pushed from the Risk Engine, and weekend/volatility buffers. Conflated ladders push out to WebSocket/gRPC subscribers every 100–250ms.
4. **Stateless Quote Signing:** When a client calls `POST /v1/fx/quotes`, the **Stateless Quote Signer** reads the latest in-memory rung for `(pair, tier, notional)`, adds the lock-duration option premium if requested, checks Redis velocity/notional limits, and signs the canonical quote payload with an HSM-backed **Ed25519** private key. Zero OLTP database writes occur for short-TTL quotes.

### Write / Execution Path Walkthrough (Conversion & Automated Hedging)
1. **Token Verification & Fast-Reject:** Client submits `POST /v1/fx/conversions` with `Idempotency-Key` and `quote_token`. The **Conversion Execution Service** verifies the Ed25519 signature locally in `< 0.2ms`, checks `NOW_PTP <= expires_at + transit_grace`, and queries Redis to fast-reject already-redeemed `quote_id`s.
2. **Pre-Trade Risk Check:** Verifies account notional caps and (for market orders or grace-window arrivals) checks live mid-rate slippage bounds.
3. **Single-Shard ACID Commit:** On the customer's `account_id` PostgreSQL shard, one transaction: (a) locks `currency_accounts` rows (`SELECT ... FOR UPDATE`), (b) checks sufficient `available_minor` in `sell_ccy`, (c) inserts into `fx_quotes` (`REDEEMED`) and `fx_conversions` (enforcing `UNIQUE(quote_id)` and `UNIQUE(idempotency_key)`), (d) updates source/target currency balances, (e) writes 4+ balanced multi-currency rows into `fx_ledger_entries`, and (f) inserts `fx.conversion.executed` into `outbox_events`.
4. **Real-Time Netting & Skew Feedback:** CDC relays the outbox event to Kafka partitioned by `currency_pair`. The **Risk & Netting Engine** updates the pair's live Net Open Position (NOP). As NOP drifts long or short, it streams a lightweight skew adjustment back to the Pricing Core to attract offsetting client flow.
5. **Automated Residual Hedging:** Whenever `|NOP|` crosses the pair's hedge threshold (or max hold timer fires), the **Auto-Hedger / SOR** slices the net clip across the top-ranked LPs via FIX `NewOrderSingle (35=D, IOC)` with deterministic `ClOrdID`, receives `ExecutionReport (35=8)`, reduces NOP, and posts the wholesale hedge fill to Treasury Accounting.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram handles steady-state traffic cleanly, but real FX desks and global payment platforms bleed money on five brutal edge cases. Let's engineer through each one.

---

### Deep Dive 1: Multi-LP Price Aggregation, VWAP Tiered Ladders & Synthetic Crosses

#### The Bottleneck & Failure Scenario
Institutional FX has no single central exchange like NASDAQ—liquidity is fragmented across 15+ dealers and ECNs, and **price depends heavily on trade size**. A `$50K` `EUR/USD` conversion fills at the top of the book (`1.08452`), whereas a `$15M` corporate treasury sweep consumes depth across 4 different LPs at progressively worse prices. If you naively quote the Top-of-Book Best Bid/Offer (BBO) for a `$15M` trade, you suffer instant **sweep slippage** when hedging. Furthermore, clients regularly request minor crosses like `AUD/CHF` or `BRL/JPY` where direct LP liquidity is thin or absent.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Primary LP Feed** | Trivial integration; zero aggregation logic. | Single point of failure; uncompetitive spreads; total outage if that bank pulls quotes. | Early MVP / low-volume apps. |
| **B. Consolidated Top-of-Book (BBO) Only** | Fast to compute; works for small retail sizes. | Catastrophic slippage on large notional sizes (`>$1M`); ignores LP depth & fill quality. | Small retail P2P apps (<$10K cap). |
| **C. Full-Depth Consolidated VWAP Book + Synthetic Triangulation** | Accurate size-aware pricing from `$10` to `$50M+`; natural failover across LPs; supports 150+ crosses seamlessly. | Requires strict per-LP credit/fill-ratio weighting and careful bid/ask crossing logic during triangulation. | **Chosen Approach** (Goldman / JPM / Stripe scale). |

#### Concrete Mechanics
1. **Per-Pair Single-Threaded Book Shards:** Partition the 150 pairs across pinned CPU cores (`pair_id % N_cores`). Each core owns an in-memory consolidated order book with zero mutexes—eliminating lock contention at 1.1M ticks/sec.
2. **VWAP Tiered Ladder Construction:** To price a client buying `Q` units of base currency (sweeping LP Asks), sort all active, non-stale LP ask rungs ascending by effective price (adjusted by each LP's historical **Last-Look rejection penalty**). Walk rungs until cumulative size reaches `Q`:
   - `VWAP_Ask(Q) = SUM(rung_price_i * fill_qty_i) / Q`
   - Pre-compute standard client ladder buckets (`$100K`, `$1M`, `$5M`, `$10M`) on every tick update so streaming fan-out is `O(1)` memory read; compute exact custom-size VWAP on demand for bespoke RFQs in `< 50µs`.
3. **Synthetic Cross-Pair Triangulation:** When direct `BRL/JPY` liquidity is wide or absent, synthesize via `USD`:
   - `Synth_Ask(BRL/JPY) = Ask(USD/JPY) / Bid(USD/BRL)` (or `Ask(A/USD) * Ask(USD/B)` depending on quoting convention)
   - `Synth_Bid(BRL/JPY) = Bid(USD/JPY) / Ask(USD/BRL)`
   - Compare direct book vs. synthetic book at target notional `Q` and automatically pick the tighter executable ladder (plus a small dual-leg hedge slippage cushion, e.g., +1–2 bps).
4. **Layered Pricing Pipeline:**
```text
[LP 1..15 Raw Ladders]
         |
         v  (Filter stale/outlier LPs; weight by fill ratio)
[Consolidated VWAP Mid & Depth Spread for Notional Q]
         |
         +--> + Client Tier Markup (e.g., Retail +40bps | Inst +1.5bps)
         +--> +/- Real-Time Inventory Skew (from Risk Engine)
         +--> + Lock Duration Option Premium (if TTL > 60s)
         +--> + Volatility / Weekend Protection Buffer (if market closed)
         v
[Executable Client Bid / Ask Rate (Fixed-Point e8)]
```

---

### Deep Dive 2: Stateless Signed Rate-Lock Tokens, Strict TTL & Clock-Skew Protection

#### The Bottleneck & Failure Scenario
Rate-locks create two adversarial pressures at once:
1. **Storage Amplification:** At 40,000 quote requests/sec where 90% expire unredeemed (users browsing prices on a checkout page or polling APIs), inserting every quote into PostgreSQL creates 3.5 billion dead rows per day and destroys write throughput.
2. **Replay, Tampering & Clock-Skew Races:** If quotes are stateless tokens, what stops a client from modifying the rate, replaying a winning quote 50 times after the market moves, or losing a valid conversion because Node A's clock is 400ms ahead of Node B's clock?

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Persist Every Quote in Postgres** | Simple server-side lookup & locking. | Crushes OLTP DB at 40K QPS (90% wasted writes + vacuum storms); adds DB RTT to quote latency. | Low-volume systems (<500 QPS). |
| **B. Redis-Only Quote Store** | Fast reads/writes; native TTL expiry. | Redis failover/eviction loses valid guaranteed checkout quotes (broken customer SLA); still needs cross-DC sync for global APIs. | Ephemeral indicative quotes only. |
| **C. Hybrid: Stateless Ed25519 Signed Tokens (Short Locks) + Async Persisted Ledger (Extended Locks >5m) + DB `UNIQUE(quote_id)` Redemption** | Zero OLTP writes for 90% abandoned short quotes; `< 0.2ms` local verification anywhere; rock-solid single-use guarantee; durable risk tracking for 24h locks. | Requires HSM key rotation (`kid`) and PTP clock discipline across execution nodes. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Canonical Signed Quote Token (`v1.<base64_proto>.<ed25519_sig>`):**
   The token embeds: `quote_id`, `account_id`, `pair`, `side`, `sell_amount_minor`, `buy_amount_minor`, `client_rate_e8`, `mid_rate_e8`, `lp_book_seq`, `issued_at_ms`, `expires_at_ms`, `key_id (kid)`. Signed with an **Ed25519** private key rotated weekly via HSM/KMS (public keys cached in-memory across all execution nodes for zero-network-hop verification).
2. **Server-Authoritative Monotonic Clocks & Transit Grace:**
   - Never trust client timestamps. All Quote Signers and Conversion Executors run **PTP (IEEE 1588) / Chrony** locked to `< 1ms` drift.
   - Because a client might click "Confirm" at `expires_at - 100ms` and network transit takes `250ms`, allow a strict **in-flight grace window** (e.g., `500ms`) *only if* the live market mid has not moved adversely beyond a micro-tolerance (e.g., `3 bps`). If the market spiked against us during the grace window, reject with `410 GONE: QUOTE_EXPIRED`.
3. **Single-Use Enforcement (Zero Double-Spend):**
   - Fast-path: `SETNX qt:used:{quote_id} 1 EX <ttl+300>` in Redis rejects obvious duplicate replays before hitting Postgres.
   - Authoritative truth: `INSERT INTO fx_conversions (..., quote_id)` enforces `UNIQUE(account_id, quote_id)` inside the ACID commit transaction—guaranteeing mathematical single-use even if Redis restarts or splits.
4. **Pricing Extended Checkout Locks (`1h–72h`, e.g., Stripe Guaranteed FX):**
   - Extended locks carry real option risk (the customer can walk away if FX moves against them, or convert if FX moves in their favor).
   - Price the lock premium using an FX implied-volatility approximation (`k * sigma_pair * sqrt(TTL_years)` plus expected conversion-probability adjustment), persist extended locks asynchronously to the **Risk Engine** so Treasury can **delta-hedge** aggregate extended-lock exposure (`notional * P(conversion)`), and enforce strict per-merchant open-lock notional caps.

```text
[Client] --POST /quotes--> [Stateless Signer] (No DB write for <=5m TTL)
   |                             |-- Signs Proto w/ Ed25519 (kid + exp)
   |<------ quote_token ---------+
   |
   | (Within TTL, clicks Convert)
   +--POST /conversions (quote_token, Idempotency-Key)--> [Exec Service]
                                                                |
            1. Local Ed25519 verify + PTP clock check (<0.2ms) -+
            2. Redis SETNX fast-reject replay check            -+
            3. PG ACID TX: UNIQUE(quote_id) + Debit/Credit     -+
                                                                v
                                                    [201 Created / 409 Dup]
```

---

### Deep Dive 3: Stale-Price Protection, Last-Look & Latency-Arbitrage Guardrails

#### The Bottleneck & Failure Scenario
During a surprise central bank announcement or thin Asian-open hours, suppose LP #3's network link stalls for 1.5 seconds, freezing its `EUR/USD` offer at `1.0845` while the real market (LPs #1, #2, #4) jumps to `1.0890` (+45 bps). If LP #3's stale offer stays at the top of our consolidated book, **every** client quote will be wildly mispriced. Even worse, sophisticated API counterparties monitor direct ECN feeds (EBS/Cboe) and compare them to our rate stream—hitting our API within 5ms whenever our quote lags ("latency arbitrage" or "toxic flow").

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Best-Effort Pricing (No Stale/Outlier Filters)** | Maximum uptime of quotes. | Instant catastrophic PnL bleed during LP freezes or macro spikes. | Unacceptable for real money. |
| **B. Global Circuit Breaker (Halt All Pairs if Any LP Lags)** | Prevents stale fills completely. | Fragile—one flaky bank knocks out the entire FX platform daily. | Never in production. |
| **C. Multi-Layer Per-LP Guardrails + Median Outlier Trimming + Quorum Degradation + Flow Toxicity Scoring** | Isolates broken LPs in milliseconds; preserves uptime on healthy LPs; automatically neutralizes snipers without hurting normal merchants. | Requires careful per-pair threshold tuning (G10 vs. illiquid EM). | **Chosen Approach** (Tier-1 eFX standard). |

#### Concrete Mechanics
Every tick and every trade passes through a **4-layer defense shield**:
1. **Layer 1 — Per-LP Heartbeat, Age & Sequence Watchdog:** Each LP feed must send ticks or FIX heartbeats within `T_stale` (e.g., `500ms` for G10 majors, `3,000ms` for EM pairs). Any missed heartbeat, sequence gap, or crossed book (`lp_bid >= lp_ask`) immediately **evicts all rungs** from that LP in `< 1ms` and flags the LP `DEGRADED`.
2. **Layer 2 — Cross-LP Consensus Median & Outlier Trimming:** Compute the median mid-price across all active LPs. Any LP whose mid deviates by more than `MAX(abs_bps_limit, 4 * median_spread)` (e.g., `> 5 bps` on `EUR/USD`) is quarantined as an outlier—preventing a single fat-finger or frozen LP from poisoning the book.
3. **Layer 3 — Quorum-Based Graceful Degradation:**
   - `>= 3 healthy LPs`: Normal tight spreads (`EXECUTABLE`).
   - `2 healthy LPs`: Auto-widen spread by `1.5x–2x` and lower max quote notional (`DEGRADED_EXECUTABLE`).
   - `< 2 healthy LPs` (or macro volatility spike `> 30 bps / 1s`): Flip pair immediately to `INDICATIVE_ONLY` (stream prices for UI display, reject new executable rate-locks with `503 MARKET_VOLATILITY_HALT`).
4. **Layer 4 — Post-Trade Markout & Client Toxicity Profiling:**
   - We honor validly issued rate-locks transparently (no abusive hidden "last-look" rejections that violate FX Global Code Principle 17!). Instead, an async ClickHouse pipeline computes **client markout PnL** at `T+1s`, `T+5s`, and `T+30s` (`client_fill_rate - market_mid(T+dt)`).
   - Normal commerce/corporate flow has ~0 bps average markout; latency arbitrageurs show persistent strongly negative markout for us. Abusive API accounts are automatically downgraded to a wider spread tier, shorter lock TTL (`5s`), or shifted to a **Hold-Time / Asymmetric-Protection** institutional tier.

```text
[LP Tick] --> [1. Age/Seq/Crossed?] --Fail--> Evict LP Rungs (<1ms)
                     | Pass
                     v
              [2. Median Outlier?]  --Fail--> Quarantine LP Quote
                     | Pass
                     v
              [3. LP Quorum Check]  --(<2)--> INDICATIVE_ONLY (Halt Locks)
                     | (>=3 OK / 2 Widen)
                     v
              [Update Consolidated Book] --> [4. Async T+1s/30s Markout]
                                              (Auto-tier toxic callers)
```

---

### Deep Dive 4: Atomic Multi-Currency Execution & Dual-Currency Double-Entry Accounting

#### The Bottleneck & Failure Scenario
When a merchant converts `$10,000.00 USD` to `€9,219.99 EUR` at guaranteed rate `1.08460000` (while wholesale mid is `1.08451000`), five state mutations must happen atomically:
1. Debit `$10,000.00` from `acct_8812:USD` (failing if insufficient balance).
2. Credit `€9,219.99` to `acct_8812:EUR`.
3. Mark `quote_id` permanently `REDEEMED` (preventing concurrent double-redemption).
4. Record balanced multi-currency accounting entries + FX spread revenue.
5. Notify the Risk & Netting Engine so Treasury hedges the resulting currency exposure.

If currencies lived on *different* DB shards (e.g., sharded by `currency_code`), every single FX conversion would require a slow distributed 2PC lock across shards—collapsing under 6,000 TPS!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Shard Balances by `currency_code` + Distributed 2PC** | Easy to sum total USD across all users. | Every FX conversion is a cross-shard 2PC transaction; massive lock contention on hot `USD`/`EUR` shards. | Never for high-TPS FX. |
| **B. Saga (Debit USD -> Async Credit EUR)** | Avoids distributed locks. | Complex compensating rollbacks; customer sees temporary missing money; awkward partial-failure UX. | Cross-bank external wires, not internal FX. |
| **C. Shard All Currency Sub-Accounts by `account_id` + Local ACID TX + Dual-Currency Clearing Legs + Outbox** | **Single-shard local ACID commit** (`< 15ms`); zero 2PC; strict single-use `quote_id`; mathematically balanced per-currency ledger. | Treasury global balances require async rollups from Kafka/Outbox (acceptable `< 500ms` lag). | **Chosen Approach** (Stripe / Revolut / Bank ledger pattern). |

#### Concrete Mechanics
1. **Deterministic Lock Ordering (Zero Deadlocks):** Inside the single `account_id` shard transaction, always lock the two `currency_accounts` rows in **alphabetical currency order** (`EUR` before `USD` via `SELECT ... FOR UPDATE ORDER BY currency_code ASC`). This mathematically prevents deadlocks when a merchant simultaneously fires a `USD->EUR` and an `EUR->USD` conversion on the same account.
2. **Dual-Currency Clearing Accounting (Per-Currency Trial Balance):**
   Suppose the customer sells `$10,000.00 USD` at `1.08460000` and receives `€9,219.99 EUR`. At wholesale mid `1.08451000`, `€9,219.99` costs our Treasury `$9,999.17 USD`, meaning we earned `$0.83 USD` in gross FX markup revenue. Our single ACID transaction writes two self-balancing currency legs inside `fx_ledger_entries`:

```text
Journal jrn_992817  (Conversion: Sell $10,000.00 USD -> Buy €9,219.99 EUR)
--------------------------------------------------------------------------
[USD Leg — Balances independently: DR $10,000.00 == CR $10,000.00]
  DR  CUST:acct_8812:USD             $10,000.00
    CR  FX_POSITION_CLEARING:USD                  $9,999.17  (Mid Value)
    CR  FX_SPREAD_REVENUE:USD                         $0.83  (Markup PnL)

[EUR Leg — Balances independently: DR €9,219.99 == CR €9,219.99]
  DR  FX_POSITION_CLEARING:EUR        €9,219.99
    CR  CUST:acct_8812:EUR                        €9,219.99
```
3. **Why This Shines at Audit Time:** At any millisecond, Finance can run `SELECT currency_code, SUM(CASE WHEN direction='D' THEN amount_minor ELSE -amount_minor END) FROM fx_ledger_entries GROUP BY currency_code` and every single currency MUST equal `0`. Meanwhile, the net balance of `FX_POSITION_CLEARING` per currency equals our exact real-time Treasury inventory waiting to be offset by opposite client trades or external LP hedges!

---

### Deep Dive 5: Real-Time Internal Netting, Exposure Skew & Automated Risk Hedging

#### The Bottleneck & Failure Scenario
At $50B daily volume, blindly hedging every conversion back-to-back with external LPs throws away hundreds of millions of dollars per year in avoidable interbank spread crossing and ticket fees. In reality, 85–90% of global merchant and institutional flow naturally cancels out within seconds (`Client A sells EUR/USD`, `Client B buys EUR/USD`). Yet if the netting window is too loose—or if a sudden directional wave hits (e.g., everyone dumping `GBP` simultaneously)—our unhedged Net Open Position (NOP) explodes, turning our FX platform from a steady spread collector into an accidental directional hedge fund.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. 100% Back-to-Back External Hedging** | Near-zero directional market risk. | Pays LP spread twice on offsetting flows; slow (adds LP round-trip to customer conversion); poor odd-lot pricing. | Very large bespoke block trades (`>$10M` RFQ). |
| **B. End-of-Day / Hourly Batch Hedging** | Maximum internal netting ratio. | Huge intraday VaR exposure; catastrophic losses on macro news moves. | Tiny non-volatile volumes only. |
| **C. Hybrid: Real-Time Micro-Batch Netting + Inventory Skewing + Threshold/Timer Auto-Hedger (B2B Bypass for Whales)** | Captures 85–90% internal netting; organically flattens risk via skew before paying LP spread; caps tail risk tightly via hard limits. | Requires ordered per-pair position engine, smart order router, and LP last-look retry handling. | **Chosen Approach** (Goldman / JPM / Stripe Treasury). |

#### Concrete Mechanics
1. **Per-Pair Serialized Risk & Netting Engine:**
   - Consumes `fx.conversion.executed` from Kafka partitioned by `currency_pair` (plus `extended_lock.created` weighted by historical conversion probability `p`).
   - Maintains in-memory exact `net_open_position_base`, `avg_cost_rate`, and `open_lock_delta` per pair, snapshotting to a dedicated Treasury Postgres store.
   - **Whale Bypass:** Any single institutional trade exceeding the pair's instant-risk limit (e.g., `> $5M EUR/USD`) bypasses netting and routes immediately to back-to-back LP execution.
2. **First Line of Defense — Automated Inventory Skewing:**
   - Before paying interbank spread to hedge, if we are **long `+€1.5M`** (clients sold us EUR), the Risk Engine streams a continuous skew signal (e.g., `-0.4 bps`) to the Pricing Core for `EUR/USD`.
   - This makes our **Offer slightly cheaper** (attracting buyers who take EUR off our hands) and our **Bid slightly less attractive** (discouraging more sellers)—flattening our book *at a profit*!
3. **Second Line of Defense — Auto-Hedger & Smart Order Router (SOR):**
   - Triggers an active external hedge whenever **any** rule fires:
     - `|NOP| >= hedge_notional_trigger` (e.g., `€2M` on `EUR/USD`, `$250K` on `BRL/USD`), OR
     - `position_age >= max_hold_sec` (e.g., `30s` for volatile pairs), OR
     - `real_time_VaR >= desk_limit`.
   - **Smart Order Routing & Last-Look Handling:** The SOR splits large clips across the top 2–3 LPs (e.g., €1M to JPM, €1M to EBS) as `IOC` Limit orders with deterministic `ClOrdID = "hdg:{pair}:{epoch}:{seq}"` so FIX reconnects never double-hedge. If LP #1 rejects via Last-Look (`35=8, 39=8`), the SOR immediately sweeps the unfilled remainder to LP #2 on the live ladder, logging the reject to penalize LP #1's routing score.

```text
[fx.conversion.executed (Kafka keyed by pair)]
                     |
                     v
       +-------------+--------------+
       | Risk & Netting Engine      |---(Mild NOP: e.g. 20-70% limit)-->+
       | (Net Open Pos + Lock Delta)|                                   |
       +-------------+--------------+                           [Skew Pricing]
                     |                                          (Flatten Book
        (|NOP| >= Limit OR Age >= 30s)                           Organically)
                     v
       +-------------+--------------+
       | Auto-Hedger & Smart Router |
       | (Slice clip across top LPs)|
       +------+--------------+------+
              |              |
       (IOC ClOrdID)   (IOC ClOrdID)
              v              v
          [LP 1: JPM]    [LP 2: EBS]
              |
     (If Last-Look Reject -> Re-route unfilled slice to LP 3 + Penalize LP 1)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Macro Flash Crash / 10x Tick Storm (FOMC/CPI)** | Pricing threads lag, queues OOM, clients snipe stale quotes. | Lock-free ring buffers **conflate** intermediate ticks per `(LP, pair)` keeping only the newest price; auto-widen spreads when 1s volatility `> threshold`; flip to `INDICATIVE_ONLY` if quorum drops `< 2`. |
| **LP Feed Silent Freeze / Cross-Connect Drop** | Frozen LP tops the book, leaking mispriced quotes. | Per-LP heartbeat/age watchdog (`500ms` G10) evicts stale rungs in `< 1ms`; remaining 14 LPs maintain book seamlessly; SOR stops routing hedges to dead LP. |
| **Ambiguous FIX Hedge Timeout (`35=D` no `35=8`)** | Blindly retrying with a new `ClOrdID` double-hedges and flips risk exposure! | Mark hedge slice `AMBIGUOUS`, freeze new auto-hedges on that slice, issue FIX `OrderStatusRequest (35=H)` / `ResendRequest (35=2)` on session reconnect, reconcile exact `CumQty` before adjusting NOP. |
| **Weekend / Bank Holiday Closure (Fri 5pm – Sun 5pm ET)** | Zero live LP feeds; Stripe checkouts fail or lock stale Friday rates into a Sunday gap. | Pricing Core switches automatically to **Weekend Protection Mode**: freezes NY close mid, applies pair-specific gap buffer (`+50–150 bps`), caps per-account notional, and queues NOP for Sunday Sydney open hedge. |
| **Execution DB Shard Failover / KMS Key Rotation** | Conversions fail for 1/N accounts or valid in-flight tokens fail signature check. | Synchronous Multi-AZ PG standby (`RPO=0`, failover `< 30s`); dual-key `kid` verification window keeps old public keys active until `max_lock_ttl` passes while new key signs fresh quotes. |

### Resiliency & Safety Guardrails
- **Tiered Bulkheads:** Isolate Pricing Core thread pools and Kafka consumer groups by pair tier (`Tier 0: G10 Majors` vs. `Tier 1: Liquid EM` vs. `Tier 2: Illiquid Exotics`) so a noisy EM feed flood can never add jitter to `EUR/USD`.
- **Pre-Trade & Treasury Kill Switches:** Hard automated circuit breakers immediately halt executable quoting or auto-hedging if: (1) single trade exceeds fat-finger notional cap, (2) rolling 5-minute realized/unrealized desk PnL loss exceeds threshold, or (3) total unhedged NOP breaches hard regulatory risk cap.
- **WebSocket Backpressure & Conflation:** Never buffer unbounded outbound frames for slow clients. Maintain a single latest-snapshot slot per `(client, pair)` and overwrite in place when a slow socket cannot drain—guaranteeing clients always see the freshest price without OOMing edge gateways.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Financial Integrity (P0 Page):* Per-currency ledger imbalance (`SUM(DR) != SUM(CR)` must always be `0`), duplicate `quote_id` redemptions (`0`), unhedged NOP > hard cap, unresolved `AMBIGUOUS` FIX hedges `> 30s`.
  - *Market & Latency Health:* Tick-to-book p99 (`< 2ms`), active healthy LP count per pair, client markout PnL anomaly (instant latency-arbitrage alarm), quote-to-fill rejection rate, and PTP clock offset (`> 500µs` warning).
- **End-to-End Regulatory Lineage (MiFID II / FX Global Code):** Every conversion records `lp_book_seq` + `quote_id` + `conversion_id` + linked `hedge_cl_ord_id`s, all timestamped by **PTP-synchronized clocks** (`< 100µs` hardware drift in co-lo). Raw ticks, signed quotes, conversions, and FIX execution reports archive immutably to **S3 Iceberg (Object Lock / WORM)** for 7+ years, allowing regulators or clients to reconstruct the exact market state at the microsecond of any trade.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you price and risk-manage a 48-hour Guaranteed Rate-Lock for an e-commerce checkout when 40% of shoppers abandon their carts?**
> Treat a 48-hour rate-lock as a **short-dated FX option** with probabilistic exercise. First, price an explicit volatility premium (`k * sigma * sqrt(T)`) into the quoted rate so the spread mathematically funds the hedging cost. Second, persist extended locks to the Risk Engine and compute **expected delta** (`notional * P(conversion)`, calibrated by merchant/stage—e.g., `0.3` at cart, `0.95` at payment-authorized). Hedge the aggregate expected delta dynamically as conversion probability or spot price moves, and cap max unredeemed lock notional per merchant.

**Q2: What happens during a Black Swan central bank de-peg (like the 2015 Swiss Franc `EUR/CHF` 20% crash) when every LP pulls liquidity simultaneously?**
> Layer 3 of our **Stale-Price Guardrail** trips within milliseconds: as LPs widen spreads past sanity bounds or pull quotes, active healthy LP quorum drops below 2 and the pair automatically flips to `INDICATIVE_ONLY`, immediately halting new executable rate-locks. Existing unhedged NOP triggers an urgent Desk/Treasury P0 page—our Auto-Hedger **must not** blindly fire market orders into an empty book (which would fill 15% off-market); instead, it uses strict price-collared IOC limit orders or pauses for human trader intervention under the volatility kill switch.

**Q3: How do you handle illiquid cross-pairs like `COP/JPY` where no LP quotes directly, and how do you hedge them?**
> The Pricing Core synthesizes `COP/JPY` in real time via `USD` (`COP/USD` × `USD/JPY`), combining full-depth VWAP ladders of both legs and widening the spread slightly to cover dual-leg slippage. When a conversion executes, the **Risk & Netting Engine** immediately decomposes the exposure into its two underlying liquid legs (`COP/USD` and `USD/JPY`) rather than tracking a standalone `COP/JPY` bucket—unlocking massive cross-pair internal netting against all other `USD/JPY` and `COP/USD` flows before hedging each leg independently.

**Q4: How do you stop a sophisticated API client from running latency arbitrage against your 30-second rate-locks without breaking your promise to honest customers?**
> Never silently break a published rate-lock ("abusive last-look")—that violates the FX Global Code and destroys enterprise trust. Instead: (1) prevent stale quotes upstream via `< 2ms` pricing and `500ms` LP stale eviction, (2) enforce strict quote-to-trade ratio throttles (e.g., max 20 quotes per trade) and rolling notional rate limits on short locks, and (3) run real-time **T+1s / T+30s markout analytics** per `account_id`. Accounts exhibiting systematic latency-arb markout are automatically shifted to shorter lock TTLs (`3–5s`), wider spread tiers, or flagged for sales/risk review.

**Q5: How do you handle the 5:00 PM New York value-date rollover and mismatched settlement holidays (e.g., US bank holiday while Europe is open)?**
> Every currency maintains an authoritative **Holiday Calendar** (TARGET2 for EUR, Fedwire for USD, BOJ for JPY). Spot settlement (`T+2`, or `T+1` for `USD/CAD`, `USD/MXN`) skips non-business days in *either* currency (and USD holidays for synthetic crosses). At the **5:00 PM ET NY Cut**, the Value-Date Engine atomically rolls standard Spot forward by one business day (`T+2 -> T+3`), adjusting open treasury positions via an overnight **Tom/Next swap** rollover journal so cash settlement projections and Nostro funding never drift.

**Q6: A merchant executes a `$1,000 USD -> €922 EUR` conversion today, and the buyer demands a refund 4 days later—what FX rate do you use and how do you book the difference?**
> Refunds do **not** magically undo a settled historical FX trade (you cannot unwind a 4-day-old interbank hedge). Either: (a) execute a fresh reverse conversion at **today's live FX rate** (explicitly passing FX movement risk to the merchant or cardholder per contract), or (b) if offering a **Guaranteed Refund FX** product, credit the original exact amount using a dedicated `FX_REFUND_GAIN_LOSS` treasury reserve funded by an upfront fee, posting an immutable new reversal journal rather than mutating the original conversion record.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **In-Memory Pricing Core** (`< 2ms` tick-to-book), **ACID Execution Plane** (Sharded PG), and **Real-Time Risk/Hedging Plane** (Kafka + SOR). |
| **Price Aggregation** | Single-threaded per-pair lock-free **Consolidated VWAP Book** across 15+ LPs + automatic `USD` **synthetic triangulation** for exotic crosses. |
| **Rate-Lock Quotes** | **Stateless Ed25519-signed tokens** for short locks (`<= 5m`, zero DB writes on 90% abandoned quotes); async risk persistence + volatility premium for extended (`1h–72h`) checkout locks. |
| **Clock & Replay Safety** | PTP-synced server clocks (`< 1ms` drift), micro-grace window with slippage check, Redis `SETNX` fast-reject + Postgres `UNIQUE(quote_id)` single-use lock. |
| **Stale & Arb Guardrails** | 4-layer shield: `< 500ms` per-LP heartbeat eviction -> cross-LP median outlier filter -> quorum degradation (`< 2 LPs` = `INDICATIVE_ONLY`) -> `T+1s/30s` client markout toxicity scoring. |
| **Storage & Accounting** | `BIGINT` minor units + `e8` fixed-point rates; **PG sharded by `account_id`** (local ACID across all user currencies, alphabetical lock order); **Dual-Currency Clearing** (`SUM(DR)==SUM(CR)` *per currency*). |
| **Netting & Hedging** | Kafka keyed by `currency_pair` -> 85–90% internal netting -> **Inventory Skew** feedback to Pricing Core -> threshold/timer **Auto-Hedger** (FIX IOC + deterministic `ClOrdID` + Last-Look re-routing). |
| **Compliance & Resiliency** | Weekend Protection Mode (NY close + gap buffer), PnL/notional kill switches, 7-year PTP-timestamped MiFID II lineage in **ClickHouse + S3 Iceberg (WORM)**. |
