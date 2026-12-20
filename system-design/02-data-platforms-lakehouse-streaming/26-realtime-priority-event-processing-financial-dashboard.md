# Design a Real-Time Priority-Based Event Processing & Financial Dashboard System

> **Target Context:** Event-Driven Analytics (Goldman Sachs, JPMorgan Chase, Databricks)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Priority-Based Event Processing & Financial Dashboard System ingests heterogeneous institutional trading streams—live order executions, market data price ticks, risk/margin breach triggers, and historical backfill replays—computes real-time Profit & Loss (P&L), net exposures, and Value-at-Risk (VaR) across thousands of trading desks, and pushes sub-second updates to trader and Chief Risk Officer (CRO) dashboards. Unlike standard web analytics where a 30-second pipeline lag is harmless, institutional trading platforms operate under strict latency hierarchies: a **P0 margin call or rogue-algo circuit-breaker alert** delayed by 5 seconds during a flash crash can cost an investment bank tens of millions of dollars.

Three core architectural tensions make this system notoriously hard at scale:

1. **Priority Isolation vs. Resource Utilization (Head-of-Line Blocking vs. Starvation):** During market open (9:30 AM EST) or a Federal Reserve (FOMC) rate decision, event volume spikes 10–20x while analysts simultaneously run massive P2 historical backfills. Shared FIFO queues suffer catastrophic Head-of-Line (HoL) blocking where P2 backfills delay P0 risk breaches; conversely, strict static preemption starves P2 jobs indefinitely during volatile sessions.
2. **Ultra-High-Frequency Stream Updates vs. Human & Browser Consumption:** Market data feeds fire 1M+ price ticks/sec, which constantly revalues open positions. Pushing every raw P&L tick over WebSockets melts browser tabs and saturates network egress; over-aggregating hides critical P0 risk threshold breaches.
3. **Sub-Second Streaming Latency vs. Regulatory Bitemporal Auditability:** Desks demand `< 250ms` P&L visibility, yet late-arriving trade busts, exchange cancellations, and OTC amendments can arrive minutes or hours later. Financial regulators (SEC, FINRA, MiFID II, Basel III/FRTB) require every cent of P&L to be immutably auditable, reproducible "as-of" any historical timestamp, and reconciled to the penny against official clearinghouse books.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Tier Priority Ingestion & Routing:** Ingest events tagged into strict priority classes: **P0** (risk limit breaches, margin calls, kill-switch/circuit-breaker alerts), **P1** (live trade executions, market ticks, intraday P&L/position updates), and **P2** (historical backfills, stress-test replays, end-of-day analytics).
2. **Real-Time Streaming P&L, Position & Risk Computation:** Incrementally join live trade fills with market data ticks and FX rates to compute realized P&L, unrealized mark-to-market (MtM) P&L, Greeks/sensitivities, and desk-level VaR breach detection continuously.
3. **Live Sub-Second Financial Dashboards:** Push real-time streaming updates to web/desktop trader and risk officer terminals via WebSockets/SSE, supporting drill-downs by firm -> division -> desk -> book -> instrument alongside historical slice-and-dice queries.
4. **Per-Desk Entitlements & Chinese Wall Enforcement:** Enforce fine-grained Attribute-Based Access Control (ABAC) so traders only view their authorized books/desks, while Risk/Compliance officers see firm-wide rollups without leaking restricted M&A or proprietary desk positions.
5. **Late-Event Corrections & Regulatory Audit Trail:** Propagate late trade amendments, cancellations ("busts"), and price restatements cleanly into live dashboards and OLAP tables while preserving an immutable, bitemporal audit log for replay and EOD reconciliation.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **End-to-End Latency (Ingest -> UI)** | **P0 Risk Alerts:** `< 100ms` p99 (hard SLO); **P1 Live P&L:** `< 500ms` p99; **P2 Backfills:** throughput-optimized, bounded lag (`< 15 min`), zero impact on P0/P1. |
| **OLAP Dashboard Query Latency** | Intraday drill-downs & historical rollups: `< 300ms` p95, `< 1s` p99 across 30-day hot window. |
| **Consistency & Semantics** | **Exactly-once** state transitions inside streaming compute (Flink); **monotonic, gap-free** UI deltas; **zero penny drift** against clearinghouse EOD ledger. |
| **Availability** | **99.99%** during global market hours (24x5.5 covering Tokyo, London, NY); seamless active-active / hot-standby failover (`RTO < 30s`, `RPO = 0` for trades/P0 alerts). |
| **Durability & Compliance** | **7–10 years** immutable WORM-compliant storage (SEC Rule 17a-4, MiFID II); full bitemporal (`valid_time` + `system_time`) lineage for every alert and P&L snapshot. |
| **Security** | mTLS service-to-service, field-level encryption for restricted books, server-side ABAC enforcement before any payload leaves the gateway, immutable access audit logs. |

### Out of Scope
- Ultra-low-latency microsecond matching engines or FPGA market-making execution rails (we sit downstream of execution venues and Order Management Systems).
- Full Monte Carlo overnight VaR simulation grid (we compute incremental parametric/delta-normal VaR and intraday risk limits in real time, ingesting overnight base sensitivities from the quant grid).
- Client-facing retail brokerage onboarding or payment settlement rails.

---

## 3. Back-of-the-Envelope Estimations

Assume a Tier-1 global investment bank (**Goldman Sachs / JPMorgan** scale): **10,000 concurrent dashboard users** (traders, desk heads, risk managers) across **500 trading desks**, **5,000 books**, and **50,000 actively traded instruments**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **P0 Risk & Control Events** | Breaches, margin alerts, kill switches (10x spike in crash) | **~500 EPS avg, ~5K EPS peak** |
| **P1 Trade Execution Fills** | 50M trades/day across 8 peak hours (15x at market open) | **~1.7K EPS avg, ~25K EPS peak** |
| **P1 Market Data Ticks (L1/NBBO)** | 50K instruments × 5–40 ticks/sec | **~250K EPS avg, ~2M EPS peak** |
| **P2 Backfill / Replay Streams** | Ad-hoc multi-day re-runs & quant stress tests | **Up to 500K EPS burst** |
| **Ingestion Bandwidth (Peak)** | ~2.53M EPS × 400 B avg (Protobuf/Avro) | **~1.0 GB/s (~8 Gbps)** |
| **Streaming Position State (RAM)** | 5,000 books × 2,000 active positions × 256 B | **~2.56 GB hot state** |
| **Market Price Lookup State** | 50K instruments × 512 B (bid/ask/mid/FX/Greeks) | **~25 MB** (fits in L3/heap!) |
| **Dashboard Outbound Fan-Out** | 10K users × 50 subscribed rows × 4 conflated updates/s × 300 B | **~600 MB/s (~4.8 Gbps)** |
| **Daily Storage (Raw + OLAP)** | 20B events/day × 100 B compressed (Parquet/ClickHouse) | **~2 TB/day (~730 TB/yr, ~3.6 PB / 5 yr)** |

### Architectural Implications
- **Priority Bulkheads Are Non-Negotiable:** A single **500K EPS P2 backfill** is 100x larger than peak P0 risk volume. Without physical topic separation and dedicated P0 compute pools, P2 bursts will saturate broker page cache and consumer CPU, violating the `< 100ms` P0 SLO.
- **Broadcast-Joinable Market Data:** All 50,000 live instrument quotes fit in just **25 MB of RAM**, and active book positions fit in **~2.6 GB**. This allows sub-millisecond in-memory/RocksDB incremental P&L revaluation in Flink without ever querying an external database on the hot path.
- **Server-Side Delta Conflation Is Mandatory:** Without conflation, 2M ticks/sec fanned out to 10K dashboards would attempt billions of JSON frames/sec and instantly crash browsers. Conflating P1 updates per `(book, instrument)` every `200ms` caps egress at a manageable **~600 MB/s** across a horizontally scaled WebSocket gateway fleet while letting P0 alerts bypass conflation entirely.

---

## 4. Core Entities & Data Model

Two strict financial engineering invariants govern every record:
1. **Fixed-Point Monetary Precision:** Store prices, quantities, and P&L strictly as `DECIMAL(18, 6)` or scaled `BIGINT` micro-units (`1e-6`) with ISO-4217 `currency_code`—never IEEE-754 `FLOAT`/`DOUBLE`, which accumulate rounding drift across millions of intraday fills.
2. **Bitemporal Immutability:** Financial facts carry two timestamps: `valid_time` (when the trade/tick occurred at the venue) and `system_time` (when our platform ingested or amended it). Records are never mutated in place; corrections emit compensating signed delta events.

### Storage Engine Selection
| Plane / Workload | Engine | Why |
| :--- | :--- | :--- |
| **Priority Event Bus** | **Apache Kafka / Redpanda** (dedicated topics per priority tier) | Durable partitioned log, zero-copy I/O, strict per-key ordering, physical isolation between P0, P1, and P2 traffic. |
| **Stateful Stream Compute** | **Apache Flink** (RocksDB state backend + S3 incremental checkpoints) | True event-time watermarks, sub-50ms per-event latency, exactly-once state via Chandy-Lamport barriers, broadcast state for market ticks. |
| **Hot Real-Time OLAP** | **ClickHouse** (`SummingMergeTree` / `ReplacingMergeTree`) or **Apache Pinot** | Sub-second ingestion of 250K+ P&L/position rows/sec, vectorized columnar rollups across desks/books in `< 300ms`, native upsert/delta merge semantics. |
| **Immutable Audit Lakehouse** | **Delta Lake / Apache Iceberg on S3/ADLS** | ACID transaction log over Parquet, time-travel queries ("show CRO P&L as known at 10:15:00"), cheap 7-year WORM compliance, unified source for P2 replay. |
| **Control Plane & Entitlements** | **PostgreSQL (Multi-AZ)** + **Redis / Kafka Compacted Topic** | Strongly consistent risk limits, desk hierarchy, and ABAC policies broadcast via CDC (Debezium) into Flink and WS Gateways for zero-DB-lookup enforcement. |

### Concrete Schema Outline

```protobuf
// 1. Canonical Event Envelope (Kafka - Protobuf + Schema Registry)
message FinancialEventEnvelope {
  string event_id         = 1; // Deterministic idempotency key (venue + exec_id + rev)
  uint32 priority_tier    = 2; // 0 = P0_CRITICAL, 1 = P1_LIVE, 2 = P2_BACKFILL
  string event_type       = 3; // TRADE_FILL | TRADE_BUST | MD_TICK | RISK_BREACH
  string desk_id          = 4; // Primary partitioning & ABAC scope
  string book_id          = 5;
  string instrument_id    = 6; // e.g., "AAPL.OQ", "ESZ6"
  int64  valid_time_us    = 7; // Exchange/venue event timestamp (micros)
  int64  system_time_us   = 8; // Ingestion timestamp (micros)
  int64  sequence_num     = 9; // Monotonic per-source sequence for gap detection
  bytes  payload          = 10;
}
```

```sql
-- 2. Hot OLAP: Intraday Position & P&L Ledger (ClickHouse - SummingMergeTree)
-- Partitioned by trading_date; ordered for instant desk -> book -> symbol rollups.
-- Late amendments insert signed compensating deltas (-old, +new), never UPDATE!
CREATE TABLE pnl_position_deltas (
  trading_date        Date,
  desk_id             LowCardinality(String),
  book_id             LowCardinality(String),
  instrument_id       LowCardinality(String),
  currency_code       LowCardinality(FixedString(3)),
  event_id            String,
  valid_time          DateTime64(6, 'UTC'),
  system_time         DateTime64(6, 'UTC'),
  qty_delta           Decimal(18, 6),          -- Signed (+buy, -sell, or bust reversal)
  cash_flow_delta     Decimal(18, 6),          -- Signed notional cash impact
  realized_pnl_delta  Decimal(18, 6),
  delta_exposure      Decimal(18, 6),          -- Sensitivity for incremental VaR
  is_amendment        UInt8 DEFAULT 0
) ENGINE = SummingMergeTree((qty_delta, cash_flow_delta, realized_pnl_delta, delta_exposure))
PARTITION BY toYYYYMMDD(trading_date)
ORDER BY (desk_id, book_id, instrument_id, currency_code, trading_date);

-- 3. Hot OLAP: P0 Risk Alerts & Breach Log (ClickHouse - ReplacingMergeTree)
CREATE TABLE risk_alerts (
  alert_id            UUID,
  priority_tier       UInt8,                   -- 0 = P0
  desk_id             LowCardinality(String),
  book_id             LowCardinality(String),
  rule_id             String,                  -- e.g., "DESK_MAX_VAR_50M"
  severity            LowCardinality(String),  -- CRITICAL | BREACH | WARNING
  current_value       Decimal(18, 6),
  threshold_value     Decimal(18, 6),
  status              LowCardinality(String),  -- OPEN | ACKED | RESOLVED
  triggered_at        DateTime64(6, 'UTC'),
  updated_at          DateTime64(6, 'UTC'),
  version             UInt64
) ENGINE = ReplacingMergeTree(version)
PARTITION BY toYYYYMMDD(triggered_at)
ORDER BY (desk_id, alert_id);

-- 4. Control Plane: Desk Hierarchy & Risk Limits (PostgreSQL)
CREATE TABLE risk_limits (
  limit_id        UUID          PRIMARY KEY,
  scope_type      VARCHAR(16)   NOT NULL,      -- FIRM | DESK | BOOK
  scope_id        VARCHAR(64)   NOT NULL,
  metric_name     VARCHAR(32)   NOT NULL,      -- INTRADAY_LOSS | GROSS_NOTIONAL | VAR_99
  hard_limit      NUMERIC(18,6) NOT NULL,
  soft_limit      NUMERIC(18,6) NOT NULL,
  action_on_breach VARCHAR(32)  NOT NULL,      -- ALERT_CRO | AUTO_KILL_SWITCH
  version         BIGINT        NOT NULL,
  updated_by      VARCHAR(64)   NOT NULL,
  updated_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);
```

---

## 5. API & System Interface Contract

All external/internal APIs authenticate via short-lived mTLS certificates or OAuth2/JWT tokens containing signed `user_id`, `role`, and `entitlement_version` claims.

### 1. Priority Event Ingestion (gRPC Streaming — Internal Producers / FIX Gateways)
```protobuf
rpc PublishEventBatch(stream PublishBatchRequest) returns (stream PublishBatchAck);
```
- **Idempotency:** Each event carries deterministic `event_id` (`{venue}:{exec_id}:{rev}`). The Ingestion Router validates schema + priority policy (preventing rogue producers from self-promoting P2 jobs to P0!) and routes to the matching Kafka priority topic.

### 2. Live Financial Dashboard Stream (WebSocket / SSE Subscription)
```http
GET /v1/stream/dashboard
Authorization: Bearer <JWT>
Upgrade: websocket
```
**Client Subscribe Frame:**
```json
{
  "op": "SUBSCRIBE",
  "subscription_id": "sub_desk_eq_01",
  "view": "DESK_PNL_AND_RISK",
  "filters": { "desk_ids": ["EQ_DERIV_NY", "EQ_CASH_NY"] },
  "conflation_ms": 200,
  "include_p0_bypass": true
}
```
**Server Snapshot + Delta Frames:**
```json
{
  "type": "DELTA",
  "priority": "P1",
  "seq": 884210,
  "watermark_ts": "2026-12-20T14:30:01.200Z",
  "conflated_ticks": 412,
  "updates": [
    {
      "book_id": "BK_NY_44",
      "instrument": "NVDA.OQ",
      "net_qty": "12500.000000",
      "mtm_pnl_usd": "482150.250000",
      "realized_pnl_usd": "112000.000000",
      "is_correction": false
    }
  ]
}
```
```json
{
  "type": "ALERT",
  "priority": "P0",
  "seq": 884211,
  "bypass_conflation": true,
  "alert_id": "alrt_9f12a",
  "desk_id": "EQ_DERIV_NY",
  "rule": "INTRADAY_LOSS_LIMIT",
  "current_usd": "-5240000.00",
  "limit_usd": "-5000000.00",
  "triggered_at": "2026-12-20T14:30:01.238Z"
}
```

### 3. Historical & Bitemporal Drill-Down Query (REST — OLAP Read API)
```http
GET /v1/analytics/pnl?desk_id=EQ_DERIV_NY&as_of=2026-12-20T10:15:00Z&group_by=book_id&limit=100&cursor=eyJib29rIjoiQktfMTAifQ
Authorization: Bearer <JWT>
```
- Uses **keyset cursor pagination** (`cursor`) and enforces desk ABAC filters server-side before querying ClickHouse (intraday) or Delta Lake (historical `as_of` time-travel).

### 4. Risk Alert Acknowledge & Limit Override (Control Plane REST)
```http
POST /v1/risk/alerts/{alert_id}/ack
Authorization: Bearer <JWT>
Idempotency-Key: ack_alrt_9f12a_user77
```
**Request:**
```json
{
  "action": "ACK_AND_RAISE_TEMP_LIMIT",
  "temp_limit_usd": "-7500000.00",
  "expires_in_minutes": 60,
  "justification": "Hedged via ES futures block #9921"
}
```
- Writes atomically to Control Plane Postgres + audit log, and streams the updated limit via CDC to Flink within `< 500ms`.

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture enforces strict **Control Plane vs. Data Plane separation** and **physical lane isolation** across priority tiers so high-volume P2 backfills or market-open P1 storms can never block P0 risk alerts.

```text
  [FIX / OMS Fills]   [Market Ticks]   [Margin/Risk]   [Backfill Jobs]
          \                 |                |                /
           v                v                v               v
       +----------------------------------------------------------+
       |  Priority Ingress Router (mTLS, Schema Check, Quota)     |
       +------+----------------------+---------------------+------+
              | (P0 Critical)        | (P1 Live)           | (P2 Bulk)
              v                      v                     v
      +---------------+      +---------------+     +---------------+
      | Kafka: p0.risk|      |Kafka: p1.trade|     |Kafka: p2.bulk |
      | (Dedicated)   |      | & md.ticks    |     | (Throttled)   |
      +-------+-------+      +-------+-------+     +-------+-------+
              |                      |                     |
              v                      +----------+----------+
      +---------------+                         |
      | Flink P0 Pool | (Dedicated CPU/Net)     v
      | (Rule Eval &  |             +-----------------------+
      |  Kill Switch) |<--Breach----| Flink P1/P2 Cluster   |
      +-------+-------+   Event     | (WFQ + Trade x Tick   |
              |                     |  Join, MtM P&L, VaR)  |
              |                     +----+------+-------+---+
              |                          |      |       |
              |           +--------------+      |       +------------+
              |           v                     v                    v
              |    +--------------+     +---------------+    +-------------+
              |    | Kafka:       |     | ClickHouse /  |    | S3 Delta /  |
              |    | ui.deltas    |     | Pinot (Hot    |    | Iceberg     |
              |    +------+-------+     |  OLAP 30d)    |    | (7yr Audit) |
              |           |             +-------+-------+    +------+------+
              v           v                     |                   |
      +-----------------------------+           |                   |
      | WS / SSE Dashboard Gateway  |<--Snap----+    +--------------+
      | (Conflator + P0 Bypass +    |                | (As-Of / Replay)
      |  ABAC Desk Entitlements)    |<--CDC----------+--------------+
      +--------------+--------------+                | Control Plane|
                     |                               | (Postgres:   |
                     v                               |  Limits,ABAC)|
         [Trader & CRO Dashboards]                   +--------------+
```

### Write & Streaming Path Walkthrough
1. **Priority Classification & Admission:** Upstream OMS/FIX engines, market data feed handlers, and risk engines stream Protobuf envelopes into the **Priority Ingress Router**. The router verifies producer authorization against a policy table (only certified Risk/OMS services can stamp `P0`) and routes events into physically isolated Kafka topics (`p0.risk`, `p1.trades`, `md.ticks`, `p2.backfill`).
2. **P0 Express Fast-Path:** A dedicated, over-provisioned **Flink P0 Pool** consumes `p0.risk` and immediate breach signals emitted from the P1 compute cluster. It evaluates kill-switch/margin rules in `< 20ms`, persists the alert to ClickHouse/Delta, and pushes directly to the **WS Gateway P0 channel** (bypassing all batching/conflation).
3. **P1/P2 Stateful Streaming & Enrichment:** The **Flink P1/P2 Cluster** maintains live positions per `(book_id, instrument_id)` in RocksDB, continuously joins them against broadcasted `md.ticks` and FX rates, computes incremental MtM P&L and desk VaR, and checks limits pushed from the **Control Plane** via CDC. If a desk breaches a hard limit, Flink immediately emits a `P0` breach event onto `p0.risk`.
4. **Triple Sink Fan-Out:** Flink outputs: (a) compact P&L/risk deltas to `ui.deltas` for live dashboards, (b) append-only delta rows into **ClickHouse** for sub-second OLAP rollups, and (c) raw + computed bitemporal records into **S3 Delta Lake / Iceberg** for 7-year compliance and deterministic replay.

### Read & Dashboard Fan-Out Path Walkthrough
1. **Authenticated Connect & Entitlement Resolution:** When a trader opens the dashboard, the **WS/SSE Gateway** validates the JWT and resolves authorized `desk_ids` / `book_ids` from its local in-memory **ABAC Policy Cache** (kept fresh via Control Plane CDC).
2. **Consistent Snapshot + Stream Handoff:** The Gateway queries **ClickHouse** for the current desk/book snapshot along with its high-watermark `seq`, starts buffering live deltas from `ui.deltas`, drops any delta `<= snapshot.seq`, and streams clean deltas forward.
3. **Adaptive Conflation:** The Gateway conflates high-frequency `P1` P&L ticks per `(book, instrument)` in a `200ms` window before flushing over WebSockets, while forwarding `P0` risk alerts immediately (`< 10ms` gateway overhead). Ad-hoc historical queries route via REST directly to ClickHouse (hot 30d) or Delta Lake/Trino (cold).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram establishes the planes, but five specific engineering bottlenecks determine whether the system survives a flash crash or collapses under its own weight.

---

### Deep Dive 1: Multi-Tier Priority Lanes & Eliminating Head-of-Line Blocking Without Starvation

#### The Bottleneck & Failure Scenario
Kafka topics are strictly FIFO per partition. If P0 margin calls, P1 live trades, and a 500K EPS P2 backfill share one topic—or even separate topics consumed by the same unmanaged consumer group—a P2 replay floods broker page cache, fills consumer fetch buffers, and saturates Flink TaskManager CPU/GC. During a volatile market open, P0 alerts queue behind millions of P2 records (**Head-of-Line Blocking**), blowing the `100ms` SLO. Conversely, if you implement naive strict priority (`always drain P0, then P1, only then P2`), an active 6.5-hour trading session starves P2 risk backfills forever.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Topic + In-Memory Priority Queue in Consumer** | Simple broker topology; single partition ordering. | Fails catastrophically under lag—consumer still must read through gigabytes of P2 bytes off Kafka before ever seeing a P0 record behind it. | Never for hard latency SLOs. |
| **B. Strict Static Priority Across Separate Topics** | Zero HoL blocking for P0; simple polling loop (`poll P0 -> P1 -> P2`). | **Starves P2** indefinitely during sustained P1 spikes; P2 SLA collapses. | Hard real-time telemetry where P2 is strictly best-effort/droppable. |
| **C. Dedicated P0 Physical Lane + WFQ/DRR Scheduler for P1/P2 + Dynamic Preemption** | Hard isolation for P0 (`< 100ms` guaranteed); bounded latency for P1; guaranteed minimum floor (anti-starvation) for P2; dynamic shedding under extreme crises. | Higher operational complexity (separate Kafka clusters/quotas + custom rate-weighted source scheduler). | **Chosen Approach** (Goldman/JPMorgan tier-1 risk platforms). |

#### Concrete Mechanics
1. **Broker-Level Isolation (Dedicated P0):** Place `p0.risk` on dedicated Kafka broker nodes (or isolated broker quotas + separate disk/NVMe volumes with `acks=all`, `min.insync.replicas=2`, `linger.ms=0`, `compression.type=none`). Even if P2 saturates disk I/O on the shared P1/P2 Kafka cluster, P0 brokers remain completely untouched.
2. **Compute-Level Isolation & Weighted Fair Queuing (WFQ):**
   - **P0** runs on an isolated, hot-warmed Flink TaskManager pool sized for 10x peak P0 volume (`bufferTimeout = 1ms`).
   - **P1 & P2** share a larger elastic Flink cluster governed by a **Deficit Round Robin (DRR)** / **WFQ Source Coordinator** with configurable bandwidth shares (e.g., **80% P1 / 20% P2** during market hours, auto-shifting to **30% P1 / 70% P2** after market close).
3. **Dynamic Preemption + Anti-Starvation Aging:**
   - Each consumer worker monitors P1 end-to-end lag (`p1_lag_ms`). If `p1_lag_ms > 250ms` (e.g., FOMC flash spike), the **Adaptive Governor** dynamically preempts P2's share down to a **hard anti-starvation floor of 5%** (or pauses P2 only if a global `CRISIS_MODE` circuit breaker fires).
   - Every P2 batch carries an `enqueued_at` timestamp; if a P2 job ages past its max wait SLA (`> 10 min`), its effective WFQ weight temporarily bumps (`+5%`) once P1 lag drops below `100ms`, guaranteeing progress without starvation.

```text
[p0.risk (Isolated Brokers)] ---> [Dedicated P0 Flink Pool] ---> (<100ms UI)
                                             ^
                                    (CRISIS_MODE Signal)
                                             |
[p1.trades] --(80% WFQ Quota)--> +-----------+---------+
                                 | DRR / WFQ Scheduler | --> [P1/P2 Flink]
[p2.bulk]   --(20% WFQ Floor)--> | (Preempt P2 -> 5%   |     (RocksDB)
             (Aging Boost)       |  if P1 lag > 250ms) |
                                 +---------------------+
```

---

### Deep Dive 2: Real-Time Streaming P&L, Incremental VaR Joins & Hot-Key Skew Mitigation

#### The Bottleneck & Failure Scenario
Computing live unrealized P&L requires joining **two high-velocity streams**: `Trade Fills` (keyed by `book_id`) and `Market Data Ticks` (keyed by `instrument_id`). A naive stream-stream join keyed by `instrument_id` creates a massive **hot-key skew** disaster: mega-liquid instruments (`SPY`, `NVDA`, `EUR/USD`) generate 100x more ticks and trades than illiquid bonds, pinning one Flink subtask at 100% CPU while 99 subtasks sit idle. Similarly, keying solely by `desk_id` breaks when a single High-Frequency Market Making desk produces 40% of firm volume.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Stream-Stream Join Keyed by `instrument_id`** | Conceptually clean; each subtask tracks one instrument's price. | Extreme hot-key skew on `SPY`/`NVDA`; requires expensive downstream shuffle to aggregate by `desk_id`/`book_id`. | Low-volume, uniformly distributed catalogs. |
| **B. External Cache Lookup (Flink Async I/O -> Redis)** | Decouples market data state from Flink memory. | Adds network RTT per trade/tick; Redis becomes a bottleneck at 2M ticks/sec; breaks deterministic replay. | Infrequently changing metadata (e.g., legal entity info). |
| **C. Broadcast Market Data State + Two-Stage Salted Desk Aggregation** | Zero network hops for price lookup (`25 MB` fits in local heap); eliminates both instrument and hot-desk skew; deterministic Flink checkpoints. | Every subtask processes the broadcast tick stream (mitigated by L1 change-threshold filtering before broadcast). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Tick Filtering & Broadcast State:** Before broadcasting `md.ticks` into Flink, a stateless **Market Data Normalizer** drops redundant quotes (where `mid_price` did not change or changed `< 1 tick size`) and converts feeds into compact 32-byte binary structs (`instrument_id_int, bid, ask, mid, fx_to_usd, ts`). Each Flink subtask stores the latest quote table in a local primitive hash map (~25 MB—zero GC pressure via off-heap/array indexing).
2. **Inverted Index Inside Each Subtask:** Trade fills partition by `(book_id, instrument_id)` (or salted `desk_id#salt` for mega-desks). Inside each subtask, we maintain:
   - `PositionState[(book_id, instrument_id)] -> {net_qty, avg_cost, realized_pnl, delta_sens}` in RocksDB.
   - An in-memory inverted map `instrument_id -> Set<book_id>` listing only the books hosted on *this* subtask that hold a non-zero position in that instrument.
   - When a broadcast tick for `NVDA` arrives, the subtask updates the price once and iterates **only** over local books holding `NVDA`, computing incremental `mtm_delta = net_qty * (new_mid - old_mid)` in microseconds.
3. **Two-Stage Salted Aggregation for Desk/Firm VaR:**
   - **Stage 1 (Salted):** Subtasks aggregate partial P&L and linear risk sensitivities (`sum_delta`, `sum_vega`) per `(desk_id#salt_0..15)` every `100ms` (or immediately on large fills) and emit compact partial deltas.
   - **Stage 2 (Desk Rollup):** A lightweight downstream operator keyed by `desk_id` sums the 16 partial buckets, applies the desk's pre-loaded covariance matrix (refreshed nightly from the quant grid) for incremental **Parametric VaR**, and checks `risk_limits`. If breached, it immediately fires a **P0 Risk Breach** event.

```text
[md.ticks] --(Filter & Broadcast: 25MB)--> +--------------------------+
                                           | Stage 1: Position Worker |
[p1.trades] --(Key: book_id, instr)------> | - RocksDB Position State |
                                           | - Local instr->book idx  |
                                           | - Partial desk#salt P&L  |
                                           +------------+-------------+
                                                        | (100ms/large fill)
                                                        v
                                           +------------+-------------+
[Control Plane Limits] --(Broadcast)-----> | Stage 2: Desk Rollup     |
                                           | - Sum 16 salt buckets    |
                                           | - Incremental VaR Check  |
                                           +-----+--------------+-----+
                                                 |              |
                                     (Breach!)   v              v (Normal)
                                         [p0.risk Topic]  [ui.deltas + OLAP]
```

---

### Deep Dive 3: Sub-Second Dashboard Fan-Out, Delta-Conflation & Per-Desk Entitlements

#### The Bottleneck & Failure Scenario
Even after Flink aggregates per book, a CRO watching a firm-wide dashboard across 5,000 books can easily face **50,000 updates/sec** during market open. Pushing raw updates over WebSockets causes:
1. **Browser Main-Thread Freeze:** React/ag-Grid collapses above ~10–20 DOM/state updates per second.
2. **Slow Consumer Backpressure:** One trader on flaky hotel Wi-Fi causes TCP send buffers on the WebSocket Gateway to back up, leading to OOM crashes that drop 500 healthy traders on the same gateway pod.
3. **Entitlement Leakage (Chinese Wall Violation):** If a single shared Kafka/Redis pub-sub payload broadcasts firm-wide book details and filtering is left to the frontend UI, a malicious or buggy client can inspect restricted M&A desk positions in Chrome DevTools—an immediate regulatory violation.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Client-Side Polling (REST every 1s)** | Stateless servers; simple caching. | Misses `< 100ms` P0 alerts; wastes massive OLAP query CPU on unchanged rows. | Low-urgency executive BI reports. |
| **B. Raw Push (Every Flink Delta -> WS)** | Lowest possible latency per tick. | Melts browser tabs; saturates egress; slow consumers crash gateways. | Machine-to-machine algo feeds, never human UIs. |
| **C. Stateful WS Gateway + Per-Connection Conflation Buffer + P0 Bypass + Server-Side ABAC** | Caps UI frame rate cleanly (`200ms`); absorbs slow clients via latest-value overwrite (bounded memory!); guarantees `< 100ms` P0 delivery; zero entitlement leakage. | Stateful connection management requires consistent-hash routing or local subscription registries. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Latest-Value Delta Conflation (Bounded Memory):** Each WebSocket connection owns a lightweight in-memory **Conflation Map** (`Map<(book_id, instrument_id), LatestDelta>`). As `P1` updates arrive from Kafka (`ui.deltas`), the gateway overwrites the map entry for that key in `O(1)`—discarding superseded intermediate prices! A per-connection timer flushes the map every `200ms` (or adapts to `500ms` / `1000ms` automatically if the client's TCP socket reports write backpressure). Memory per client stays strictly bounded by visible rows, completely eliminating slow-consumer OOMs.
2. **P0 Express Bypass:** When a `P0` alert arrives on the gateway's dedicated P0 listener, it **never enters the conflation map**—it is serialized and flushed straight to the socket ahead of queued P1 frames (head-of-line priority inside the gateway writer loop).
3. **Server-Side ABAC Enforcement & Revocation:** Every WS Gateway maintains an in-memory **Entitlement Graph** synced via Control Plane CDC (`user_id -> allowed_desk_ids, restricted_books, field_mask`). Every `SUBSCRIBE` request is intersected server-side with the user's allowed desks before registering topics. If Compliance revokes a trader's desk access mid-day (e.g., trader crosses the wall onto a restricted deal), the CDC event instantly drops those books from the live WS subscription and sends a `REVOKE_SCOPE` frame within `< 500ms`.
4. **Gap-Free Snapshot + Delta Handoff:** On connect (or reconnect after network drop), the gateway buffers incoming deltas for the subscribed desks, fetches the ClickHouse snapshot pinned to `snapshot_seq`, drops buffered deltas with `seq <= snapshot_seq`, emits the snapshot, and switches to continuous conflated streaming.

```text
  [ui.deltas (P1)] --> [ABAC Filter] --> [Conflation Map (200ms)] --+
                        (Desk/Book        (O(1) latest-value        |
                         Allowlist)        overwrite; bounded RAM)  v
                                                            +---------------+
  [p0.risk (P0)] ----> [ABAC Filter] --(IMMEDIATE BYPASS)-->| Priority WS   |
                                                            | Socket Writer |
  [ClickHouse] -------(Init Snapshot @ seq=N)-------------->+-------+-------+
                                                                    |
                                                                    v
                                                           [Trader Browser]
```

---

### Deep Dive 4: Exactly-Once Semantics, Late-Arriving Events & Bitemporal Correction Propagation

#### The Bottleneck & Failure Scenario
Institutional finance is messy: an OTC derivatives trade executed at `10:01:00` might be booked late at `10:14:00`, or an exchange might **bust (cancel/amend)** a `$50M` erroneously priced fill 20 minutes after execution. Meanwhile, Flink's event-time watermark has already moved past `10:01`, ClickHouse has already rolled up `10:01`'s P&L, and the trader's dashboard already displays the wrong profit. Worse, if you overwrite the old row in place, you destroy the legal proof of *what the CRO saw on screen at 10:05* when they approved a hedge!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Drop Late Events Past Watermark** | Bounded Flink state; simple aggregations. | **Illegal in finance**—dropping a $50M trade bust causes permanent P&L corruption. | Web clickstream / ad impressions. |
| **B. In-Place SQL `UPDATE` on Historical Rows** | Current totals look clean. | Destroys point-in-time auditability; terrible write amplification in columnar OLAP (ClickHouse/Pinot). | Non-regulated operational CRUD apps. |
| **C. Bitemporal Append-Only Signed Deltas + Flink Changelog Retractions** | Zero in-place mutations; `< 500ms` live correction propagation to UI & ClickHouse; full SEC/MiFID II "as-of" time-travel replay. | Queries must sum deltas (automated by `SummingMergeTree`) and track `(valid_time, system_time)`. | **Chosen Approach**. |

#### Concrete Mechanics
1. **End-to-End Exactly-Once Inside the Stream:**
   - Enable Flink **incremental RocksDB checkpoints** every `10 seconds` with aligned/unaligned barriers (unaligned barriers prevent checkpoint timeouts during market-open backpressure).
   - Use **Kafka Transactional Sink** (`isolation.level=read_committed` on `ui.deltas`? Note: for P0 alerts, prefer **at-least-once + downstream idempotent dedup by `alert_id`** so P0 never waits 10s for a checkpoint commit!). For P1 OLAP and Delta Lake sinks, use idempotent deterministic `event_id` deduplication + two-phase commit to Delta Lake's ACID transaction log.
2. **Trade Busts & Retraction Propagation:**
   - Flink keeps intraday trade execution metadata (`trade_id -> {qty, price, book_id}`) in RocksDB keyed state for the full trading day (plus 24h TTL; ~20 GB across the cluster).
   - When a `TRADE_BUST` or `TRADE_AMEND` arrives for `trade_id = T1` (originally `+1000 @ $50`, amended to `+1000 @ $45`):
     1. Flink looks up `T1` in RocksDB, computes the exact signed compensating delta (`cash_flow_delta = +$5,000`, `qty_delta = 0`), and updates `PositionState`.
     2. Flink emits a **signed delta row** (`is_amendment = 1`, `valid_time = 10:01`, `system_time = 10:15`) to ClickHouse (`SummingMergeTree` automatically folds it into the book's live sum without any `UPDATE`!).
     3. Flink pushes a live `DELTA` with `is_correction: true` to the WS Gateway so the trader's P&L adjusts immediately with a visual badge.
     4. Delta Lake appends the immutable v2 record so regulators can query either *"what actually happened at 10:01 (latest truth)"* (`WHERE valid_time <= 10:01`) or *"what the desk knew at 10:05"* (`WHERE valid_time <= 10:01 AND system_time <= 10:05`).

```text
10:01 Trade T1 (+1000 @ $50) --> [Flink State] --> ClickHouse: -$50K cash
                                               --> Delta Lake: (v1, 10:01)

10:15 Amend T1 (+1000 @ $45) --> [Flink Lookup T1]
                                   Compute Delta: +$5,000 cash
                                       |
           +---------------------------+---------------------------+
           v                           v                           v
   [ClickHouse Insert]          [WS Delta Push]           [Delta Lake Append]
   SummingMergeTree folds:      UI P&L updates +$5K       v2 (valid=10:01,
   -$50K + $5K = -$45K          (badge: Amended!)             sys=10:15)
```

---

### Deep Dive 5: Unified Hot-Warm-Cold Serving & End-of-Day Regulatory Reconciliation

#### The Bottleneck & Failure Scenario
Dashboard users constantly switch between *"live intraday P&L right now"* and *"compare today's desk P&L against the past 90 days."* Putting 7 years of tick-level data in ClickHouse costs millions in NVMe SSDs; querying S3 Delta Lake for sub-second intraday updates is too slow. Meanwhile, maintaining separate batch and streaming codebases (classic Lambda Architecture) introduces subtle formula drift—where real-time streaming P&L disagrees with End-of-Day (EOD) official books by `$12,400`, triggering a regulatory audit failure.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Classic Lambda (Separate Flink + Spark Batch Codebases)** | Mature tooling per layer. | Dual business logic inevitably drifts; double maintenance cost; painful to reconcile discrepancies. | Legacy enterprises migrating off Hadoop. |
| **B. Pure Lakehouse Querying (Delta/Iceberg + Photon/Trino only)** | Single storage engine; cheap S3 cost. | Minute-level ingestion latency (small-file compaction problem); cannot hit `< 500ms` live P&L SLO. | T+1 / near-real-time BI dashboards. |
| **C. Kappa-Style Unified Engine + Tiered Hot/Cold Serving + Automated EOD Recon** | Single P&L/risk calculation library shared by P1 live & P2 replay; `< 300ms` hot queries (ClickHouse 30d); cheap 7-yr S3 Delta Lake; automated penny-level EOD recon. | Requires clean boundary stitching (`T-0` vs `T-30+`) and automated ClickHouse partition TTL + Delta compaction. | **Chosen Approach** (Databricks / modern Wall Street standard). |

#### Concrete Mechanics
1. **Single Calculation Logic (Kappa Replay):** Package all P&L, FX conversion, and Greek formulas into a single deterministic versioned library (`pnl-core-lib`). Live `P1` Flink jobs and `P2` historical replay jobs execute the exact same bytecode—reading either from Kafka (`p1.trades`) or directly from **S3 Delta Lake** (via Flink's Hybrid Source) to backfill ClickHouse after a formula upgrade.
2. **Seamless Hot-Cold Query Federation:** The Analytics Query Service inspects the requested date range:
   - `date >= today - 30d`: routes directly to **ClickHouse** (`< 300ms`).
   - `date < today - 30d`: routes to **Databricks SQL / Trino over S3 Delta Lake** (Z-Ordered by `(trading_date, desk_id, book_id)` with automated background `OPTIMIZE` compaction to prevent small-file bloat).
   - Queries spanning the 30-day boundary execute in parallel and merge on `trading_date` strictly at UTC midnight boundaries (zero overlap, zero double-counting).
3. **Automated T+0 / EOD Reconciliation:** At market close (17:00 EST), the **Reconciliation Service** compares our streaming ClickHouse/Delta positions and P&L against official **Clearinghouse / DTCC / Back-Office Books-and-Records** settlement files. Any break `> $0.01` emits a structured `RECON_BREAK` ticket with exact `trade_id` lineage (missing feed drop, corporate action split, or closing-price mark difference), and injects a signed EOD adjustment journal so next morning's `SOD` (Start-of-Day) base positions start 100% aligned.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Flash Crash (20x Market Tick & Trade Spike)** | Flink P1/P2 CPU saturates; WS Gateways OOM; P0 alerts delayed. | **Tiered Load Shedding:** (1) Adaptive Governor throttles `P2` to 0% (`CRISIS_MODE`); (2) Market Data Normalizer widens tick dedup threshold (e.g., `50ms` micro-conflation); (3) WS Gateways adapt P1 conflation from `200ms -> 1000ms`; (4) Isolated **P0 Pool** runs completely unaffected (`< 100ms`). |
| **Flink TaskManager Crash / OOM** | Live P&L stream stalls; in-memory positions lost. | Hot standby TaskManagers recover from **S3 Incremental RocksDB Checkpoints** in `< 15s` (`RPO = 0` via Kafka offset rewind). P0 Flink Pool runs **active-active redundant evaluation** across 2 AZs (downstream deduplicates by `alert_id`) for `< 1s` P0 failover. |
| **ClickHouse Shard / Node Failure** | Dashboard initial snapshots & drill-down queries fail. | ClickHouse runs **ReplicatedSummingMergeTree** across 3 AZs (`replication_factor = 2`, ZooKeeper/ClickHouse Keeper coordination). Queries automatically route to healthy replicas; live WS deltas continue uninterrupted from Kafka. |
| **Poison-Pill Malformed FIX / Venue Message** | Consumer crash-loop stalls an entire Kafka partition (blocking live trades!). | Schema Registry rejects malformed payloads at Ingress. Runtime deserialization/math errors route to a **Priority-Tagged Dead-Letter Queue (DLQ)** (`dlq.p0`, `dlq.p1`) with instant PagerDuty alert to Ops, allowing healthy trades on that partition to keep flowing. |
| **Primary Region / AZ Outage** | Entire trading floor loses risk visibility during market hours. | **Active-Active Multi-AZ** within primary metro (e.g., NY/NJ) + **Warm-Standby DR Region** (e.g., Chicago) fed via Kafka MirrorMaker 2 / Cluster Linking. DNS + WS Gateway reconnect clients automatically with `snapshot + seq` resync in `< 30s`. |

### Resiliency & Safety Guardrails
- **Circuit Breakers on Stale Market Data:** If a market data feed goes silent for `> 3 seconds` during market hours, Flink marks affected instruments `STALE_PRICE`, freezes automated P0 false-positive loss triggers caused by zero/null ticks, and displays an amber **Stale Feed Banner** on trader dashboards immediately.
- **No-Bypass Admission Quotas:** Ingress enforces per-producer token buckets and cryptographic priority entitlements so a runaway quant script can never flood `p0.risk` or `p1.trades`.
- **Chaos & Replay Drills:** Weekly automated "GameDay" tests inject synthetic 10x P2 backfills and kill a Flink AZ during pre-market hours to verify P0 p99 stays `< 100ms`.

### Observability, Security & Auditability
- **Golden SLIs & Dashboards:**
  - *Priority Latency:* End-to-end watermark latency tracked separately per tier (`p0_e2e_p99 < 100ms`, `p1_e2e_p99 < 500ms`, `p2_lag_min`).
  - *Correctness (P0 Page):* EOD recon break dollar total (`$0.00` target), DLQ message count (`> 0` pages on-call), Flink checkpoint duration & failure count, and stale-feed duration.
  - *Fan-Out Health:* WS Gateway conflation ratio, per-client dropped-frame/backpressure count, and ABAC policy CDC propagation lag (`< 500ms`).
- **End-to-End Distributed Tracing:** Stamp a lightweight `trace_id` + hop timestamps (`t_venue`, `t_ingress`, `t_kafka`, `t_flink_out`, `t_ws_flush`) on sampled P1 and **100% of P0 events** to pinpoint millisecond regressions across hops.
- **Regulatory Security & WORM Compliance:** S3 Delta Lake buckets enforce **S3 Object Lock (WORM)** for 7 years (SEC 17a-4). All Control Plane limit changes, alert acknowledgments, and ABAC entitlement grants require dual-control approval for high limits and write tamper-evident cryptographic audit logs.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why not just use Kafka's `read_committed` exactly-once mode on the P0 risk alert topic too?**
> Enabling Kafka transactions (`read_committed`) forces Flink to hold emitted messages invisible to consumers until the next Flink checkpoint completes (typically 5–10 seconds)—which immediately destroys our `< 100ms` P0 risk alert SLO! Instead, P0 uses **at-least-once delivery with `linger.ms=0`** for sub-50ms visibility, paired with deterministic `alert_id` deduplication at the WebSocket Gateway and ClickHouse `ReplacingMergeTree` so duplicates never double-page or corrupt state.

**Q2: What happens if a P0 risk alert triggers on a book *before* its latest P1 trade fills have finished processing in ClickHouse—won't the CRO click the alert and see stale numbers?**
> Great catch—that is a classic **cross-lane causality hazard**. We solve it two ways: first, every `P0` breach alert embeds the exact triggering snapshot (`current_pnl`, `triggering_trade_id`, `position_qty`, `seq_watermark`) inside the alert payload itself so the alert modal is immediately self-consistent. Second, when the CRO opens the drill-down, the UI displays the exact `as_of_watermark` and merges live `ui.deltas` directly on top of the ClickHouse snapshot, eliminating any stale-read gap.

**Q3: How do you prevent a buggy Flink deployment or bad pricing feed from firing 10,000 false P0 kill-switches and halting the entire bank's trading?**
> Two safeguards: (1) **Data Quality Circuit Breakers** inside Flink reject implausible market ticks (e.g., `price <= 0` or `> 20%` deviation from 1-min VWAP without an exchange halt flag) and route them to `STALE_PRICE` instead of computing bogus `$1B` losses. (2) **Shadow / Canary Deployment Mode:** New Flink risk-rule builds run in parallel against a mirrored copy of live Kafka traffic, outputting to a shadow sink compared against production for 24 hours before promotion, and automated kill-switches require a multi-tick persistence window (e.g., breach sustained for 3 consecutive ticks or confirmed by an executed fill).

**Q4: ClickHouse `SummingMergeTree` merges parts asynchronously in the background—doesn't that mean queries can read unmerged rows and return wrong balances?**
> No, as long as queries aggregate explicitly (`SELECT desk_id, sum(qty_delta), sum(realized_pnl_delta) FROM pnl_position_deltas GROUP BY desk_id`). `SummingMergeTree` is purely a **background storage compaction optimization** that pre-sums matching sort-key rows during merges so fewer rows are scanned; querying with `SUM(...) GROUP BY` always returns mathematically exact totals immediately—even on brand-new unmerged parts!

**Q5: How would you handle a new quant requirement to reprocess the last 6 months of trades with a brand-new VaR formula without disrupting live intraday dashboards?**
> Spin up an isolated **P2 Replay Flink Job** reading directly from the immutable **S3 Delta Lake** (zero impact on live Kafka brokers!). Write its output to a **versioned shadow ClickHouse table** (`pnl_v2`) and a new Delta table version. Once automated reconciliation validates `pnl_v2` against EOD clearing books, atomically flip the Analytics Query Service alias from `v1` to `v2` and cut over live `P1` Flink via a savepoint upgrade.

**Q6: Why use Flink + ClickHouse instead of Materialize (streaming SQL database) for everything?**
> Materialize (built on Differential Dataflow) excels at low-latency incremental SQL views over moderate state, making it compelling for pure intraday P&L views. However, at Tier-1 bank scale (**2M ticks/sec, 30-day multi-terabyte ad-hoc OLAP slice-and-dice, custom Java/C++ quant VaR libraries, and multi-tier P0/P1/P2 WFQ preemption**), Flink gives us full control over RocksDB state, custom broadcast joins, and priority scheduling, while ClickHouse/Pinot delivers superior columnar compression and sub-second ad-hoc analytical aggregations over tens of billions of historical rows.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Priority Isolation (No HoL)** | **Dedicated Kafka brokers + isolated Flink pool for P0** (`< 100ms`); **WFQ / Deficit Round Robin** (80/20 split, dynamic preemption to 5% floor + aging) for shared P1/P2 so P2 never starves. |
| **Streaming P&L & Risk Join** | **Broadcast Market Data State** (`~25 MB` local heap, zero network hops) joined with **RocksDB Position State** + **Two-Stage Salted Desk Aggregation** (`desk_id#salt`) to kill hot-ticker/hot-desk skew. |
| **Live Dashboard Fan-Out** | **Stateful WS/SSE Gateway** with per-connection `O(1)` **200ms Latest-Value Delta Conflation** (bounded RAM, protects browsers), **P0 immediate conflation bypass**, and **Snapshot + `seq` handoff**. |
| **Entitlements & Security** | **Server-side ABAC** (Control Plane Postgres -> CDC -> WS Gateway in-memory cache); instant mid-day Chinese-wall revocation (`< 500ms`); zero client-side filtering. |
| **Exactly-Once & Corrections** | **At-least-once + idempotent dedup** on P0 (avoiding checkpoint latency); **Bitemporal Append-Only Signed Deltas** (`valid_time` + `system_time`) + Flink trade-bust retractions into ClickHouse `SummingMergeTree`. |
| **Storage Tiering** | **ClickHouse / Pinot** (Hot 30d `< 300ms` OLAP) + **S3 Delta Lake / Iceberg** (7-yr WORM audit, time-travel, P2 Kappa replay source). |
| **Financial Correctness** | Fixed-point `DECIMAL(18,6)` (never float); stale-feed circuit breakers; automated **T+0 / EOD Clearinghouse Reconciliation** (`$0.00` penny-drift target). |
