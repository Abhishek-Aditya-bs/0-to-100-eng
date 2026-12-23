# Design a Multi-Party Food Delivery Marketplace & ETA Prediction System (like UberEats)

> **Target Context:** Logistics & Matching (Uber, Amazon, Salesforce, Walmart)

---

## 1. Problem Overview & Core Architectural Tension

A Multi-Party Food Delivery Marketplace coordinates three independent, real-world actors in real time: **Eaters** browsing local restaurants and expecting hot food on schedule, **Restaurants (Merchants)** preparing perishable meals inside chaotic kitchens with finite capacity, and **Couriers** navigating dynamic road networks to pick up and deliver orders. Unlike two-sided rideshare matching (rider + driver), food delivery introduces an asynchronous, non-deterministic **third party—the kitchen**—turning every order into a physical supply-chain workflow governed by food temperature decay and human reliability.

Three core architectural tensions make this system notoriously hard at scale:

1. **Three-Party Consistency Over Unreliable Human Edges:** Eaters pay via external PSPs, restaurants confirm via flaky Wi-Fi tablets or legacy POS systems (Toast, Square, Clover), and couriers can reject or unassign mid-route. The platform must guarantee zero double-charges, zero ghost orders, and exact three-way financial splits without blocking checkout on slow human actions.
2. **Coupled Perishable Logistics & Asymmetric ETA Error Cost:** Dispatching a courier too early wastes courier earnings waiting idle at the counter; dispatching too late leaves hot food getting cold on a shelf. Worse, ETA errors are sharply asymmetric: arriving **10 minutes late hurts eater trust and retention ~5x more than arriving 5 minutes early**, yet blindly over-padding ETAs destroys home-feed conversion.
3. **Hyper-Local Friday Dinner Rush & Rain-Storm Bursts:** Demand is neither uniform across time nor across geography. Over 35% of daily orders slam localized urban zones during the 18:00–20:00 Friday dinner peak—and a sudden rainstorm simultaneously spikes eater demand 2–3x while knocking 30% of bike/scooter couriers offline, triggering kitchen queues, item stockouts, and marketplace death spirals without active throttling.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Geo-Contextual Store Discovery & Live Menu Browsing:** Serve a personalized feed of nearby open restaurants with real-time item availability, dynamic delivery fees, and pre-checkout ETA ranges (`20–30 min`).
2. **Three-Party Distributed Order Workflow (Saga):** Execute cart price-lock, payment authorization, restaurant POS/tablet sync with timeout escalation, just-in-time courier dispatch, pickup/drop-off verification, and multi-party split settlement.
3. **Decomposed End-to-End ETA Prediction:** Compute pre-checkout ETAs across 50–100 candidate restaurants per home-feed view and continuously recalibrate live in-flight ETAs every 10–15 seconds using kitchen signals and courier GPS.
4. **Just-In-Time (JIT) Dispatch & Multi-Order Batching:** Match orders to couriers as kitchen prep nears completion and stack compatible orders (same-store or en-route multi-store) under strict freshness and time-window bounds.
5. **Live Menu Availability Sync & Surge Throttling:** Propagate merchant item stockouts ("86'ing") and kitchen busy overrides in seconds, and automatically throttle overloaded stores or rain-hit zones before queues collapse.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness & Finance** | **Zero double-captures**, zero uncompensated ghost orders, and strictly balanced 3-way double-entry split ledger (`Eater = Merchant + Courier + Platform + Tax`). |
| **Consistency Model** | **Strong consistency (ACID)** for Order State Machine, Payment Auth/Capture, and Split Ledger; **eventual consistency (`< 2s`)** for Courier GPS & Menu 86'ing; `< 5s` for Feed ETA freshness. |
| **Availability** | **99.99%** for Order Checkout & Active Delivery Tracking; **99.95%** for Home Feed/Search; graceful fallback to heuristic ETAs if ML inference degrades. |
| **Latency** | Home Feed (w/ 100 candidate ETAs): `< 200ms` p99; Checkout (`POST /orders`): `< 400ms` p99; GPS Ping ACK: `< 50ms` p99; Dispatch Solver tick: `< 1.5s` per metro cell. |
| **ETA & Sync Accuracy** | Post-checkout ETA MAE `< 3.5 min`, Late-by-10-min rate `< 4%`; POS/Tablet item stockout visible to eaters in `< 3s` p99. |
| **Durability & Privacy** | **RPO = 0** on Orders & Split Ledger (multi-AZ sync replication); PCI-DSS tokenization; masked proxy phone numbers and eater address hidden until drop-off geofence. |

### Out of Scope
- Building standalone restaurant POS hardware/operating systems (we integrate via Partner POS APIs/webhooks and a lightweight Merchant Tablet app).
- Autonomous drone/sidewalk-robot low-level flight/navigation control.
- Ad-auction bidding internals for sponsored restaurant placements (we consume pre-ranked ad slots).

---

## 3. Back-of-the-Envelope Estimations

Assume a global marketplace at **UberEats / DoorDash** scale: **60M DAU eaters**, **25M daily orders**, **1.2M active restaurants**, and **1.5M peak online couriers** across **500+ metro regions**.

| Metric | Calculation (Friday Dinner Rush Spike Math) | Estimate |
| :--- | :--- | :--- |
| **Orders / Sec (Avg)** | 25M orders / 86,400 sec | **~290 orders/sec** |
| **Orders / Sec (Fri Rush)** | 35% of daily orders in 2-hr overlapping evening peaks (~10x avg; 15x in rain) | **~3,000–4,500 orders/sec** (~500/sec in NYC) |
| **Home Feed / Search QPS** | 60M DAU x 20 feed/search views/day; 8.5x Friday dinner burst | **~14K avg, ~120K peak QPS** |
| **Candidate ETA Evals** | 120K peak feed QPS x 80 candidate stores per viewport | **~9.6M ETA evals/sec peak** |
| **Courier GPS Telemetry** | 1.5M online couriers x 1 ping every 4 seconds | **~375K GPS writes/sec** |
| **Menu / Busy-Mode Writes** | 1.2M stores x ~15 86'ing/status edits over 2-hr rush (5x POS bulk burst) | **~2.5K avg, ~15K peak WPS** |
| **Order & Ledger Storage** | 25M orders/day x 4 KB (order, items, saga history, split ledger) | **~100 GB/day (~182 TB / 5 yr)** |
| **GPS & ML Feature Logs** | 375K pings/s x 100 B x 8 peak hrs -> S3 Parquet (5x compression) | **~1 TB/day raw (~75 TB/yr Parquet)** |
| **Hot Regional RAM Cache** | 1.5M couriers (0.8 GB) + 1.2M store state/86 sets (5 GB) + 5M live orders (10 GB) | **~16–25 GB total** (<2 GB/metro) |

### Architectural Implications
- **Two-Tier ETA Serving is Mandatory:** At **9.6M candidate ETA evaluations/sec**, running street-level Dijkstra/A* routing plus heavy ML per restaurant on every scroll would melt the compute fleet. Pre-checkout feed ETAs must use **pre-computed H3 hex-to-hex travel-time matrices + cached per-store prep predictions** (O(1) lookup + lightweight vectorized scoring), reserving exact road-network routing (OSRM/Valhalla) for checkout and active dispatch.
- **Regional Cell Sharding Isolates Local Storms:** Food logistics is strictly bounded by physics—a courier in Chicago never delivers sushi in London. Partitioning Dispatch, Geo-Index, Store State, and Order Shards by `metro_region_id` (and Uber **H3** cells internally) ensures a rainy Friday night in NYC never degrades Tokyo or Dallas.
- **Separate High-Frequency Telemetry from Transactional OLTP:** Ingesting **375K GPS writes/sec** into PostgreSQL would saturate WAL and vacuuming instantly. GPS pings write into an in-memory geo-index (Redis / sharded RAM) and stream via Kafka into Flink for real-time traffic/kitchen-wait features and S3 Iceberg archival.

---

## 4. Core Entities & Data Model

The data model enforces strict ownership across five bounded contexts: **Order & Saga Control**, **Merchant Catalog & Live Availability**, **Dispatch & Route Execution**, **Online ETA Feature Store**, and **Multi-Party Split Ledger**. All monetary columns use integer `BIGINT` minor units + ISO-4217 currency (never floating-point).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Orders, Saga State, Split Ledger, Outbox** | **Regional Sharded PostgreSQL** (sharded by `(metro_region_id, order_id)`) | Local ACID transactions across order state transition, payment intent, split ledger postings, and transactional outbox; strict unique idempotency constraints. |
| **Static Restaurant Menus** | **Document DB (DynamoDB/MongoDB) + Edge CDN** | Deeply nested modifier trees (pizza size -> crust -> toppings -> exclusions); read-heavy (1000:1), immutable versioned snapshots cached at edge. |
| **Live Courier Geo, Menu 86'ing, Store Backlog** | **Regional Redis Cluster + In-Memory H3 Index** | Sub-2ms reads/writes for 375K GPS pings/s, dynamic out-of-stock item sets, courier offer locks, and cached kitchen prep predictions (<2 GB per metro). |
| **Geo-Bounded Store & Dish Search** | **Elasticsearch / OpenSearch** (regional) | Fast spatial bounding-box + full-text dish search (`"spicy ramen open now"`) merged with live Redis availability filters. |
| **Streaming Features & ML Training Data** | **Kafka + Apache Flink + Redis Online Store + S3 Iceberg** | Exact sliding-window kitchen backlog (5m/15m), H3 supply-demand ratios, and point-in-time-correct offline training tables (zero training-serving skew). |

### Concrete Schema Outline (PostgreSQL + Redis)

```sql
-- 1. Orders (Primary state machine, co-located on metro shard)
CREATE TABLE orders (
  metro_region_id       VARCHAR(32) NOT NULL, -- Regional Shard Key
  order_id              UUID        NOT NULL,
  eater_id              UUID        NOT NULL,
  store_id              UUID        NOT NULL,
  courier_id            UUID,                 -- Populated upon JIT assignment
  batch_id              UUID,                 -- Shared if stacked with other orders
  status                VARCHAR(32) NOT NULL, -- AUTH_HELD|POS_PENDING|PREPARING|...
  menu_version_id       UUID        NOT NULL, -- Frozen catalog version at checkout
  promised_eta_min      TIMESTAMPTZ NOT NULL, -- Shown to Eater (e.g., p75-p80)
  promised_eta_max      TIMESTAMPTZ NOT NULL,
  internal_prep_ready   TIMESTAMPTZ,          -- p50 target used by JIT Dispatch
  quoted_total_minor    BIGINT      NOT NULL,
  captured_total_minor  BIGINT,               -- Final post-adjustment capture
  currency_code         CHAR(3)     NOT NULL,
  idempotency_key       VARCHAR(128) NOT NULL,
  version               BIGINT      NOT NULL DEFAULT 1, -- Optimistic locking
  PRIMARY KEY (metro_region_id, order_id),
  UNIQUE (metro_region_id, idempotency_key)
);

-- 2. Dispatch Batches & Ordered Route Stops (Supports 1-to-3 order stacking)
CREATE TABLE dispatch_batches (
  metro_region_id   VARCHAR(32) NOT NULL,
  batch_id          UUID        NOT NULL,
  courier_id        UUID,
  status            VARCHAR(24) NOT NULL, -- OFFERED|ASSIGNED|IN_PROGRESS|DONE
  route_stops_json  JSONB       NOT NULL, -- Ordered [{seq, type:PICKUP|DROPOFF, order_id, h3, eta}]
  offer_version     INT         NOT NULL DEFAULT 1,
  PRIMARY KEY (metro_region_id, batch_id)
);

-- 3. Multi-Party Split Ledger (Append-only; SUM(DR) == SUM(CR) per journal_id)
CREATE TABLE split_ledger_entries (
  journal_id      UUID        NOT NULL,
  entry_seq       SMALLINT    NOT NULL,
  metro_region_id VARCHAR(32) NOT NULL,
  order_id        UUID        NOT NULL,
  ledger_account  VARCHAR(64) NOT NULL, -- CASH:psp | MERCH_PAYABLE:s1 | COURIER_PAY:c1 | COMM_REV | TAX
  direction       CHAR(1)     NOT NULL, -- 'D' or 'C'
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code   CHAR(3)     NOT NULL,
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (posted_at, journal_id, entry_seq)
) PARTITION BY RANGE (posted_at);
```

```text
-- Regional Redis Hot State (TTL-bounded, rebuilt from Kafka/DB on failover)
HSET  store:live:{store_id}   active_orders 14  busy_offset_m 10  prep_p50 19
SADD  store:86:{store_id}     item_8821  item_9044     # Live out-of-stock IDs
HSET  courier:loc:{cid}       lat 40.741 lng -73.989 h3 892a100d2c3ffff ts ..
SET   courier:lock:{cid}      offer_9921  NX  PX 25000 # Offer acceptance lock
HSET  h3:sdr:{res7_hex}       couriers 42  demand_5m 78  surge_mult 1.4
```

---

## 5. API & System Interface Contract

All mutating endpoints require an `Idempotency-Key` header and bearer JWT scoped to actor role (`eater`, `merchant`, `courier`).

### 1. Geo-Contextual Home Feed with Live Pre-Checkout ETAs
```http
GET /v1/feed/restaurants?lat=40.7418&lng=-73.9893&cursor=eyJvZmZzZXQiOjIwfQ&limit=20
```
**Response (`200 OK`, `< 200ms` p99):**
```json
{
  "h3_cell": "892a100d2c3ffff",
  "surge_banner": "Busy area due to rain (+$1.99 fee)",
  "stores": [
    {
      "store_id": "st_4410",
      "name": "Joe's Brick Oven Pizza",
      "eta_min": 24,
      "eta_max": 34,
      "delivery_fee_minor": 399,
      "throttled_status": "OPEN",
      "menu_version_id": "mv_9021"
    }
  ],
  "next_cursor": "eyJvZmZzZXQiOjQwfQ"
}
```

### 2. Place Order (Cart Price Lock & Saga Initiation)
```http
POST /v1/orders
Idempotency-Key: ord_eater88_cart9182_v1
```
**Request:**
```json
{
  "cart_quote_token": "qt_signed_jwt_expires_180s",
  "store_id": "st_4410",
  "items": [{"item_id": "it_101", "qty": 2, "modifiers": ["mod_extra_cheese"]}],
  "dropoff_lat": 40.7418,
  "dropoff_lng": -73.9893,
  "payment_token_id": "pm_tok_4242",
  "tip_minor": 500,
  "unavailable_item_pref": "REMOVE_ITEM"
}
```
*Returns `201 Created` with `order_id`, `status: "POS_PENDING"`, and locked `promised_eta_min/max` after validating live Redis `store:86` sets and placing a PSP payment authorization hold.*

### 3. Merchant POS / Tablet Decision & Live Prep Signal
```http
POST /v1/merchant/orders/{order_id}/decision
Idempotency-Key: merch_st4410_ord771_accept
```
**Request:**
```json
{
  "action": "ACCEPT",
  "prep_time_override_min": 22,
  "unavailable_item_ids": []
}
```
*(Merchants also fire `POST /v1/merchant/stores/{store_id}/availability` to 86 items or set `busy_offset_min` in `< 2s`.)*

### 4. Courier Telemetry & Offer Response (gRPC / REST)
```http
POST /v1/courier/telemetry          -- Batched every 4s: {lat, lng, speed_mps, heading, battery}
POST /v1/courier/offers/{offer_id}/respond
```
**Offer Response Payload:**
```json
{
  "courier_id": "cr_7721",
  "decision": "ACCEPT",
  "offer_version": 1
}
```

### 5. Live Order Tracking Stream (WebSocket / SSE)
```http
GET /v1/orders/{order_id}/stream
```
Pushes lightweight JSON frames every 5–10s: `{status, eta_countdown_min, courier_lat, courier_lng, batch_stops_ahead}`.

---

## 6. High-Level Design (HLD) — Working Baseline

Every metro region runs an isolated cell of the services below. Notice how the **Order Orchestrator (Saga)** coordinates all three actors asynchronously while the **ETA Engine**, **JIT Dispatch Solver**, and **Store/Menu Overlay** share real-time streaming state via Kafka + Flink + Regional Redis.

```text
  [Eater App]             [Merchant Tablet/POS]           [Courier App]
       |                            |                           |
       +----------------------------+---------------------------+
                                    v
                  +-----------------------------------+
                  |   Edge API Gateway & WS Ingress   |
                  |  (Auth, Rate Limit, Geo-Routing)  |
                  +---+-------------+-------------+---+
                      |             |             |
         +------------+             |             +------------+
         v                          v                          v
+--------+---------+     +----------+----------+    +----------+---------+
| Feed & Search    |     | Order Orchestrator  |    | Courier Telemetry  |
| Service          |     | (3-Party Saga +     |    | & Offer Gateway    |
| (ES + CDN + 86)  |     |  Price/86 Validate) |    | (375K GPS pings/s) |
+---+----------+---+     +---+------+------+---+    +----+-----------+---+
    |          |             |      |      |             |           |
    |          v             v      |      v             v           |
    |   +------+-------------+--+   |   +--+-------------+------+    |
    |   | Regional Sharded PG   |   |   | Regional Redis & H3   |    |
    |   | (Orders, Saga, Split  |   |   | Geo-Index + 86 Sets + |    |
    |   |  Ledger, Outbox)      |   |   | Online Feature Store  |    |
    |   +-----------+-----------+   |   +--+----------+------+--+    |
    |               | CDC/Relay     |      ^          ^      ^       |
    |               v               |      |          |      |       |
    |   +-----------+---------------+------+--+       |      |       |
    |   |       Kafka Event Bus (Metro)       |<------+------+-------+
    |   +---+-------------------+-------------+       |      |
    |       |                   |                     |      |
    |       v                   v                     |      |
    |   +---+------------+   +--+----------------+    |      |
    |   | Flink Feature  |   | JIT Dispatch &    +----+      |
    |   | & Surge Loop   +-->| Batching Solver   |           |
    |   | (Backlog, SDR) |   | (VRP every 3-5s)  |           |
    |   +----------------+   +---------+---------+           |
    |                                  |                     |
    +------------->+-------------------v-----------+---------+
                   |  Decomposed ETA Prediction    |
                   |  (Tier-1 Feed / Tier-2 Live)  |
                   +---------------+---------------+
                                   |
                   +---------------v---------------+
                   |  Payment & Split Ledger Svc   |
                   |  (PSP Auth -> Capture/Split)  |
                   +-------------------------------+
```

### Write Path Walkthrough (End-to-End 3-Party Order Lifecycle)
1. **Cart Lock & Auth:** Eater submits `POST /v1/orders`. The **Order Orchestrator** verifies the signed `cart_quote_token`, checks live `store:86:{store_id}` in Redis for last-second stockouts, creates the order row (`AUTH_HELD`) with `Idempotency-Key`, and places a PSP **Authorization Hold** (capturing later allows seamless partial adjustments if an item is unavailable).
2. **Restaurant POS Sync:** The Saga emits `order.placed` via Outbox. The **POS Connector** pushes the ticket to the restaurant's POS webhook (Toast/Square) or Tablet push channel and starts a durable escalation timer (`POS_PENDING`).
3. **Kitchen Acceptance & Prep Calibration:** Restaurant taps `ACCEPT` (optionally tweaking prep time). Order transitions to `PREPARING`; the **ETA Engine** computes `internal_prep_ready (p50)` and schedules a JIT dispatch wake-up time.
4. **JIT Courier Dispatch & Stacking:** When `remaining_prep <= courier_travel_estimate + buffer`, the order enters the **JIT Dispatch Solver**, which pairs it (solo or stacked) with an optimal courier, locks the courier in Redis, and sends a timed push offer (25s TTL).
5. **Pickup, Live Tracking & Drop-off:** Upon courier acceptance (`COURIER_ASSIGNED`), GPS pings stream through the **Telemetry Gateway** -> Redis H3 index + Kafka, triggering live ETA recalculations pushed over WebSocket to the Eater. Courier verifies pickup (`PICKED_UP`), navigates to the drop-off geofence, uploads a drop-off photo (`DELIVERED`).
6. **Capture & 3-Way Split Settlement:** On `DELIVERED`, the **Payment & Split Ledger Service** captures the finalized PSP authorization and posts balanced double-entry journals splitting gross proceeds across Restaurant Payable, Courier Earnings (+100% tip), Platform Commission, and Tax Payable.

### Read Path Walkthrough (Home Feed & Active Order Tracking)
1. **Home Feed (`GET /v1/feed/restaurants`):** The **Feed Service** maps `(lat, lng)` to an H3 cell, queries Elasticsearch for the top ~80 open/deliverable stores within radius, and fetches a single pipelined Redis `MGET` of each store's live `prep_p50`, `throttled_status`, and `h3:sdr` surge multiplier.
2. **Fast Tier-1 ETA Scoring:** The **ETA Engine** reads pre-computed H3-to-H3 travel times + store `prep_p50` in O(1), applies the asymmetric p75–p80 display buffer, ranks the feed, and returns in `< 200ms` p99.
3. **Menu View & Active Tracking:** Static menu JSON streams directly from Edge CDN while the API overlays live `store:86:{store_id}` unavailable item IDs from Redis. Once an order is placed, the Eater app holds a WebSocket connection fed by Kafka order/GPS events—never polling the Postgres shards.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles steady Tuesday-afternoon lunches effortlessly. Friday evening dinner rushes, flaky kitchens, cold fries, and rainstorms expose five hard engineering walls. Let's solve each one rigorously.

---

### Deep Dive 1: Three-Party Distributed Order Workflow (Saga), POS Escalation & Split Settlement

#### The Bottleneck & Failure Scenario
An order spans three autonomous, failure-prone edges: (1) Eater's bank PSP, (2) a loud restaurant kitchen whose Wi-Fi tablet might be muted or out of battery, and (3) a courier who may drop off mid-pickup. If the restaurant ignores an order for 8 minutes while the eater's card is already charged, the eater gets furious and the platform eats a refund. Conversely, if a courier picks up food and the eater disputes a missing side dish, naive single-table payment updates corrupt accounting across three payouts.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Event Choreography (Services react to Kafka)** | Loose coupling, low initial boilerplate. | Impossible to enforce multi-step timers (POS escalation ladder), hidden circular races, brutal to debug stuck orders. | Simple fire-and-forget pipelines. |
| **B. Distributed 2PC Across POS & PSP** | Theoretical atomicity. | External PSPs and human restaurant tablets cannot hold DB locks for minutes. | Never for logistics. |
| **C. Durable Orchestrated Saga (Temporal / DB State Machine + Outbox)** | Explicit durable timers, deterministic retries, clean compensating actions, single source of truth for order state. | Requires disciplined idempotent activity handlers and versioned state transitions. | **Chosen Approach** (Uber/DoorDash standard). |

#### Concrete Mechanics
1. **Durable Saga with Escalating POS Timeouts:** Every order runs as a durable state machine (backed by Temporal or Postgres `orders` + `saga_timers` + Transactional Outbox) guarded by optimistic `version` checks so late/duplicate webhooks cannot regress state:

```text
[CART_LOCKED] -> [AUTH_HELD] -> [POS_PENDING]
                                    |
         +--------------------------+--------------------------+
         | (POS/Tablet ACK)         | (No ACK Escalation)      | (Reject)
         v                          v                          v
    [PREPARING]          +---------------------+        [CANCELED]
         |               | T+60s: Loud Alert   |        (Void PSP Auth)
         | (JIT Trigger) | T+120s: Auto-Call   |
         v               | T+240s: Auto-Cancel |--> [CANCELED + Void Auth]
  [DISPATCH_QUEUED]      +---------------------+
         |
         v
 [COURIER_ASSIGNED] --(Courier Unassigns)--> [DISPATCH_QUEUED (High Prio)]
         |
         v (Geofence + PIN/Photo)
    [PICKED_UP] ---> [DELIVERED] ---> [SETTLED (Capture + 3-Way Split)]
```

2. **Auth-First, Capture-On-Completion & 3-Way Split Ledger:** At checkout, we **authorize** `quoted_total + 10% tip/substitution buffer` rather than capturing immediately. If the merchant marks 1 of 4 items out-of-stock (`REMOVE_ITEM` pref), we adjust the invoice before capture—avoiding refund fees and 5-day bank refund delays. On `DELIVERED`, a single balanced double-entry journal settles all three parties:

```text
Example: $40 Food + $4 Tax + $5 Delivery Fee + $6 Tip = $55.00 Eater Charge
(20% Merchant Commission = $8.00; Courier Base Pay = $4.50 + $6.00 Tip)

  DR Cash Clearing (PSP)                 $55.00
    CR Merchant Payable (store_4410)             $32.00  ($40 - $8 comm)
    CR Courier Payable  (courier_7721)           $10.50  ($4.50 + $6 tip)
    CR Platform Commission & Fee Rev              $8.50  ($8 comm + $0.50 net)
    CR Sales Tax Payable                          $4.00
```
*If a courier unassigns **after** pickup (food lost) or a restaurant hands over the wrong bag, we issue an immutable compensating **Remake/Refund Journal** crediting the eater and debiting `PROMO_LOSS_EXPENSE` or `MERCHANT_ADJUSTMENT`—never mutating settled rows and never clawing back an innocent courier's base pay.*

---

### Deep Dive 2: Decomposed End-to-End ETA Prediction Pipeline & Asymmetric Loss

#### The Bottleneck & Failure Scenario
Predicting food delivery ETA is fundamentally different from Google Maps driving ETA because **two stochastic processes run concurrently**: the kitchen cooking the food and the courier driving to the restaurant. A monolithic ML model fed raw features fails whenever traffic spikes independently of fryer capacity, and worse, standard RMSE/MAE loss treats being 10 minutes late identically to being 10 minutes early. In reality, **late-by-10-min drives ~5x higher order cancellations, support refunds, and eater churn**, while **over-predicting by 12 minutes kills home-feed conversion**.

#### Exact Decomposed ETA Formulation
```text
T_total = max(T_kitchen_prep, T_courier_to_store)
          + T_pickup_handoff
          + T_drive_to_eater
          + T_dropoff
```
Notice the **`max()` coupling**: if a pizza takes `24 min` (`T_kitchen_prep`) and the courier takes `6 min` (`T_courier_to_store`), the courier waits 18 min—total time until handoff is governed entirely by the kitchen, not the road! Conversely, during a rainstorm when couriers are scarce (`T_courier_to_store = 30 min`), food sits cold for 6 minutes waiting for pickup.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Merchant Self-Reported Prep + Static Maps ETA** | Zero ML infra. | Restaurants notoriously under/over-report prep times by 50%+; ignores parking, elevator drop-off, and live kitchen backlogs. | Early MVP only. |
| **B. Single End-to-End Deep Neural Net** | Learns implicit interactions directly. | Cannot expose `T_kitchen_prep` separately to JIT Dispatch; brittle when routing or surge changes; hard to debug drift. | Never for logistics marketplaces. |
| **C. Decomposed Multi-Model Pipeline (GBDT Kitchen + Traffic Graph + Asymmetric Quantile Loss)** | Modular (Dispatch uses `T_kitchen_prep` p50; Feed shows calibrated p75–p80); interpretable; handles two-tier scale cleanly. | Requires feature store consistency and careful uncertainty propagation across `max()`. | **Chosen Approach** (UberEats / DoorDash gold standard). |

#### Concrete Mechanics
1. **Kitchen Prep-Time Model (Gradient Boosted Trees — LightGBM/XGBoost):**
   - **Live Backlog Features (Flink 5m/15m sliding windows):** Active orders in kitchen, total items currently cooking, recent POS acceptance latency (slow taps = slammed staff!), and **live courier geofence dwell time** (if 3 couriers have already been waiting >8 min inside the store's 50m polygon, the kitchen is backed up right now even if the tablet says "15 min").
   - **Menu Complexity Features:** Distinct item count, max single-item historical prep duration (a brick-oven pizza dominates a canned soda), dish category embeddings (sushi/fried vs. cold salad), and historical merchant prep-bias ratio (`actual_prep / tablet_estimate`).
2. **Asymmetric Loss Function & Dual-Quantile Strategy:**
   - Train the display-ETA head with **Asymmetric Pinball (Quantile) Loss**:
     ```text
     L_asym(y, y_hat) = alpha * (y - y_hat)  if y > y_hat  (LATE:  0.80)
                        beta  * (y_hat - y)  if y <= y_hat (EARLY: 0.20)
     ```
     With `alpha / beta = 4` (or `5` for high-LTV/dinner orders), the model learns to output the **80th percentile** (`p80`) upper bound—slashing painful late deliveries without globally bloating every ETA.
   - **Critical Split — Promise `p75–p80`, Dispatch on `p50`:** Show the Eater a calibrated confidence range (`[p50, p80]`, e.g., `25–35 min`) to protect trust and conversion, while feeding **`p50` `T_kitchen_prep`** to the JIT Dispatch Engine so couriers arrive right as food finishes—never 10 minutes late!
3. **Two-Tier Serving & Live In-Flight Recalibration:**
   - **Tier 1 (Home Feed — 9.6M evals/s):** Background workers refresh each active store's baseline `T_kitchen_prep` every 60s into Redis. Feed queries do an O(1) lookup of `store.prep` + pre-computed **H3-to-H3 traffic matrix** + local H3 `T_courier_to_store` density estimate, then run a lightweight vectorized correction.
   - **Tier 2 (Checkout & Live Tracking):** Runs full road-network routing (OSRM/Valhalla with live Flink speed segments) + full GBDT basket-specific prep inference. Once in-flight, residual error updates continuously (e.g., if the courier has waited 6 min past `internal_prep_ready` inside the restaurant geofence, a Bayesian survival curve smoothly extends `T_remaining_prep` and updates the Eater's countdown).

```text
[Kafka: Orders, POS Signals, Courier GPS]
         |
         v
[Flink Streaming Features] ---> [Redis Online Feature Store]
 (Kitchen Backlog, Geofence      (Store Prep Cache, H3 Travel Matrix)
  Dwell, Live Road Speeds)                |
                                          v
    +-------------------------------------+--------------------------------+
    |                                                                      |
    v (Tier-1: Home Feed, <5ms)              v (Tier-2: Checkout & Live)   |
+---+-------------------------+      +-------+---------------------------+ |
| Pre-cached Store Prep +     |      | Basket GBDT (T_kitchen_prep p50)  | |
| H3 Matrix Lookup + p75/p80  |      | + OSRM Route (T_courier, T_drive) | |
| Calibrated Display Range    |      | + Handoff/Dropoff Sub-Models      | |
+-----------------------------+      +-----------------+-----------------+ |
                                                       |                   |
                 +-------------------------------------+                   |
                 v                                     v                   |
     [Eater UI: Promised p75-p80]          [JIT Dispatch: Internal p50]    |
                                                                           |
[Actual Pickup/Dropoff Timestamps] ---> [S3 Iceberg] -> [Daily Retrain] ---+
```

---

### Deep Dive 3: Just-In-Time (JIT) Dispatch & Multi-Order Batching / Stacking

#### The Bottleneck & Failure Scenario
Dispatching the closest idle courier the instant an order is placed is disastrous for food delivery: if `T_kitchen_prep = 22 min` and the courier is `3 min` away, that courier wastes 19 unpaid minutes standing at the counter—draining marketplace supply right during Friday dinner rush. Conversely, serving strictly 1 order per courier makes unit economics bleed money in dense cities. We must **defer dispatch until Just-In-Time** and **batch/stack 2–3 orders** without letting Order A's crispy fries turn soggy while the courier detours to pick up Order B.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Immediate Greedy Nearest-Courier** | Sub-50ms assignment; trivial code. | Massive courier wait time at restaurants; zero batching efficiency; terrible unit economics. | Small local courier fleets. |
| **B. Exact Global MILP / VRP Solver** | Mathematically optimal global routes. | NP-hard; stalls past 100+ orders/couriers; exceeds 2s real-time dispatch budget during Friday spikes. | Offline next-day parcel delivery (UPS/Amazon). |
| **C. JIT Deferred Hold + Rolling-Horizon Windowed Batch Solver (3–5s ticks, VRP Insertion Heuristics)** | Eliminates idle counter wait; boosts deliveries/courier-hour by 30–50%; enforces per-item freshness bounds in `< 1.5s`. | Requires accurate `T_kitchen_prep` p50 and careful offer-timeout handling. | **Chosen Approach** (UberEats / DoorDash). |

#### Concrete Mechanics
1. **JIT Dispatch Trigger (`DISPATCH_HOLD` -> `DISPATCH_QUEUED`):**
   - Hold an accepted order out of the dispatch pool until:
     `T_remaining_prep(p50) <= E[T_courier_to_store(store_h3)] + dispatch_buffer`
   - `E[T_courier_to_store]` is read live from the store's H3 neighborhood courier density; `dispatch_buffer` (~3–4 min) absorbs 1–2 courier offer rejections without delaying pickup.
2. **Rolling-Horizon VRP with Time Windows & Freshness Decay:**
   - Every **3–5 seconds** per metro partition (further clustered into connected geographic sub-graphs so solver latency stays `< 1.5s`), the solver gathers all `DISPATCH_QUEUED` orders and eligible couriers (idle couriers **plus** active couriers within 5 min of their last drop-off or already heading to the same restaurant).
   - It generates feasible **solo** assignments and **2-to-3 order stacks** (`Same-Store Stack` or `Multi-Store En-Route Stack`) subject to hard constraints:
     - Every order meets its `promised_eta_max` SLA window.
     - Total route detour stays below threshold (e.g., `<= 12 min` incremental time).
     - **Food-Temperature Freshness Decay Constraint:** Each dish carries a freshness half-life class (`HOT_CRISPY / ICE_CREAM <= 22 min` from ready-to-door; `STANDARD_HOT <= 32 min`; `COLD_SEALED <= 45 min`). Any candidate stack violating an order's freshness ceiling is pruned immediately.
   - Among feasible candidates, a min-cost bipartite/assignment solver (Hungarian / Min-Cost Max-Flow over candidate bundles) minimizes:
     ```text
     Cost(bundle, courier) = w1 * Courier_Wait_At_Store
                           + w2 * Food_Shelf_Wait_Time
                           + w3 * Incremental_Drive_Minutes
                           + w4 * Freshness_Decay_Penalty(item_class, age)
                           + w5 * Projected_Lateness_Penalty
     ```

```text
Timeline for Order A (Prep=22m) + Stacked Order B (Prep=18m, same block):

T=0m      T=4m         T=14m (JIT Trigger!)        T=22m        T=31m  T=36m
|---------|------------|---------------------------|------------|------|---->
Order A   Order B      Solver stacks (A+B) to      Pickup A+B   Drop A Drop B
Accepted  Accepted     Courier C (8m drive away)   (0m wait!)   (9m    (14m
[HOLD]    [HOLD]       Redis Lock -> Offer ACK                  fresh) fresh)
```

3. **Concurrency & Offer-Acceptance Race Prevention:**
   - Before pushing an offer to Courier C, the solver acquires an atomic Redis lease (`SET courier:lock:{cid} {offer_id} NX PX 25000`). While locked, subsequent 3-second solver ticks skip Courier C.
   - If Courier C rejects or times out after 25s, the lock releases, `offer_version` increments (so stale late taps get `409 Conflict`), and the order returns to `DISPATCH_QUEUED` with boosted urgency weight (`w5`) so it wins the very next tick.

---

### Deep Dive 4: Live Menu/Item Availability Sync & Store Throttling During Rain/Dinner Surges

#### The Bottleneck & Failure Scenario
During a rainy Friday dinner rush, two operational failures cascade into a platform meltdown:
1. **Stale Menu Stockouts ("86'ing"):** A popular Thai restaurant sells out of Pad See Ew at 18:45 and marks it unavailable on their Toast POS. If the menu is cached at the CDN for 15 minutes, hundreds of eaters still add it to cart and check out—causing mass merchant rejections, angry eaters, and wasted PSP auths.
2. **The Rain-Surge Marketplace Death Spiral:** Rain hits Manhattan at 18:30 -> eater demand jumps 2.5x while bike couriers log off (-35% supply). Without automated load shedding, restaurants accept 40 orders beyond kitchen capacity, prep times explode from 20m to 75m, couriers unassign after seeing 20-person pickup lines, and the entire metro enters unrecoverable collapse.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Live-Proxy Every Menu Read to Partner POS** | 100% real-time item stock. | Partner POS APIs rate-limit at 10–50 RPS and have 1–3s latency; instant outage during dinner rush. | Never at scale. |
| **B. Full Menu Re-Publish to CDN on Every Edit** | Single read path. | 30–120s CDN invalidation lag; massive cache churn during 15K WPS rush edits. | Static e-commerce catalogs. |
| **C. Static Menu CDN + Real-Time Redis Delta Overlay + Closed-Loop Surge Throttler** | 99% CDN hit rate for heavy menu JSON; `< 2s` stockout visibility; prevents metro death spirals automatically. | Requires versioned delta merge on read and careful hysteresis on surge throttling. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Static Catalog + Dynamic Delta Overlay:**
   - Heavy immutable menu structure (sections, descriptions, photos, pricing, modifier trees) is published as versioned JSON blobs (`menu_version_id`) cached at the Edge CDN (24h TTL).
   - Volatile state—out-of-stock item IDs (`store:86:{store_id}`), temporary pauses, and `busy_offset_min`—flows from Partner POS webhooks / Merchant Tablets through Kafka into regional Redis in `< 2s`.
   - On menu view, the mobile client fetches cached static JSON (CDN) alongside a tiny 200-byte dynamic delta payload from Redis; Checkout re-validates `SISMEMBER store:86:{store_id}` atomically before placing the PSP auth.
2. **Closed-Loop Supply-Demand & Store Throttling Controller:**
   - Every 30 seconds, a Flink streaming loop computes **per-H3-cell Supply-Demand Ratio (`SDR`)** and **per-store Kitchen Utilization (`active_orders / store_hourly_cap`)**, applying graduated load-shedding with **hysteresis** (different engage/release thresholds to prevent flapping):

```text
[Flink 30s Window: H3 Courier Supply vs. Active Cart/Order Demand]
                              |
       +----------------------+----------------------+
       v                      v                      v
[Level 1: Mild Rush]   [Level 2: Store Overload]  [Level 3: Rain Emergency]
SDR < 0.85             Store Queue > 85% Cap      SDR < 0.45 (Severe)
- Pad Feed ETAs        - Shrink Store Delivery    - Activate Busy-Area Fee
- Boost Courier Pay      Radius (5km -> 2km)      - Pause Low-Reliab Stores
- Prefer Stackable     - Token-Bucket Order Cap   - Soft-Shed: "No Couriers
  Nearby Stores          (Hide/Gray-out in Feed)    Nearby - Schedule Later"
```

---

### Deep Dive 5: Geospatial Indexing (Uber H3) & High-Throughput Telemetry Ingestion

#### The Bottleneck & Failure Scenario
Ingesting **375K GPS pings/sec** from 1.5M couriers while simultaneously powering `< 200ms` home-feed radius lookups, H3 travel-time matrix reads, surge heatmaps, and dispatch candidate queries breaks traditional relational geospatial indexes (`PostGIS R-Tree` cannot absorb 375K updates/sec without severe lock contention). Moreover, rectangular grids like **Geohash** suffer from uneven neighbor distances (diagonal neighbors are `sqrt(2)` farther than orthogonal neighbors) and ugly boundary edge artifacts across cities.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. PostGIS R-Tree / B-Tree** | Exact polygon math, SQL joins. | Collapses under 375K location updates/sec; heavy vacuum/index bloat. | Static geofences & store addresses. |
| **B. Geohash / QuadTree** | Simple prefix matching; adaptive density (QuadTree). | Rectangular cells have 2 neighbor distances (edge vs. corner); QuadTree rebalancing complicates distributed sharding. | Read-heavy POI search. |
| **C. Uber H3 Hexagonal Hierarchical Spatial Index** | Every hex has **6 equidistant neighbors** (smooth radial `kRing` search & surge gradients); fixed 64-bit integer cell IDs across resolutions (Res 7 for surge/matrices, Res 9 for courier indexing). | Hexagons don't nest with exact 100% geometric containment across resolutions (~7% child overlap—handled easily via parent lookup). | **Chosen Approach** (Logistics, ETA Matrices & Surge). |

#### Concrete Mechanics
1. **Multi-Resolution H3 Partitioning:**
   - **Resolution 9 (~0.1 km^2, ~175m edge):** Indexes live courier locations (`SADD h3:couriers:{res9} {cid}`) and restaurant pickup points for fast `kRing(store_h3, k=3)` courier candidate lookups in Dispatch.
   - **Resolution 7 (~5.1 km^2, ~1.2 km edge):** Aggregates Supply-Demand Ratio (`SDR`), dynamic surge pricing zones, and pre-computed **H3-to-H3 Travel-Time Matrices** (refreshed every 2 min from live courier GPS speed segments).
2. **Telemetry Fan-Out Without DB Contention:**
   - Mobile apps batch GPS coordinates every 4s over lightweight gRPC/HTTP2 (adaptive cadence: 4s when `IN_DELIVERY`, 15s when `IDLE` to save battery).
   - The **Telemetry Gateway** applies dead-reckoning / Kalman sanity filtering (rejecting GPS teleportation spikes > 45 m/s), updates the courier's H3 membership atomically in Regional Redis, and publishes asynchronously to Kafka (`telemetry.gps`) for Flink traffic speed estimation, geofence dwell detection, and S3 Iceberg archival.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **ML ETA Inference Cluster Outage / Latency Spike** | Home feed times out (`> 200ms`), checkout stalls, conversion drops to zero. | **Circuit Breaker + Tiered Fallback:** Feed falls back instantly to cached Redis `store_base_prep + h3_historical_travel_time + static_10m_pad` (`< 5ms`), keeping checkout 100% up with slightly wider ETA bounds. |
| **Merchant POS Partner Outage (e.g., Toast Webhook 503)** | Thousands of paid orders sit unacknowledged in `POS_PENDING`, causing mass cancellations. | **Automatic Channel Failover:** POS Connector detects elevated 5xx per partner -> shifts affected stores to backup **Merchant Tablet Push** and **Automated Voice Robocall**, plus auto-pauses stores that remain unreachable past threshold. |
| **Regional Dispatch Solver Pod Crash** | Active orders stall in `DISPATCH_QUEUED`; food goes cold on restaurant shelves. | Solver is **stateless** across 3–5s ticks; standby leader takes over metro lease within `< 5s`, hydrates active `DISPATCH_QUEUED` orders and courier locks from Regional PG/Redis, and resumes seamlessly. |
| **PSP Capture Fails Post-Delivery (Expired Auth / Insufficient Funds)** | Platform loses revenue or fails to pay merchant/courier. | **Decouple Payouts from Collection Risk:** Merchant and courier are paid on schedule from platform clearing; failed eater capture routes to an **Async Dunning / Arrears Recovery Queue** (locking eater's account from new orders until settled). |
| **Metro Primary DB Shard Failover** | Active checkout & state transitions pause in one city. | Multi-AZ **synchronous standby replica** (`RPO = 0`, failover `< 30s`); strict **metro-cell isolation** guarantees zero blast radius to other 499+ cities; Home Feed continues serving from Redis/CDN/ES. |

### Resiliency Patterns
- **Metro-Cell Blast-Radius Isolation:** Every major metro (or shard group of smaller cities) runs independent Kafka clusters, Redis pools, Dispatch solvers, and DB shards so a Friday rainstorm or bad config rollout in NYC cannot impact Chicago or London.
- **Traffic Priority Bulkheads:** Isolate thread pools and rate-limiters into `Tier 0` (Active Order Tracking, Pickup/Dropoff Actions, Checkout) vs. `Tier 1` (Home Feed Browse, Search, Reviews). Under extreme load, shed personalized ranking and reviews first—never drop an active courier's drop-off confirmation.
- **Idempotency & DLQs Everywhere:** Every Saga transition, POS webhook, PSP capture, and split-ledger entry enforces unique idempotency keys; poison-pill POS menu sync payloads route to a Merchant DLQ with automated merchant-ops alerts.

### Observability, Security & Privacy
- **Golden SLIs / P0 Alerts:**
  - *Marketplace Health:* Order Completion Rate (`> 97%`), Unfulfilled/Ghost Order Rate (`< 0.5%`), Late-by-10-Min Rate (`< 4%`), Courier Counter Wait Time (p50 `< 4m`, p90 `< 10m`), Food Shelf-Wait Time (`< 6m`), and Offer Acceptance Rate.
  - *Financial Correctness:* Split-Ledger Imbalance (`SUM(DR) != SUM(CR)` must equal `0`), Orphaned Auth Holds older than 24h, and Daily 3-Way PSP Reconciliation delta.
- **Distributed Tracing:** Propagate a single `order_trace_id` across Eater Checkout -> Saga -> POS Webhook -> ETA Prediction Snapshot -> Dispatch Bundle -> Split Ledger so engineers can replay why *any* single delivery arrived 14 minutes late.
- **Privacy & Safety:** Mask eater/courier phone numbers via a short-lived **VoIP/SMS Relay Proxy** (expires 30m post-delivery). Reveal only the eater's H3 neighborhood to the courier pre-pickup; unlock exact apartment/door code only after `PICKED_UP` and entering the drop-off geofence.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What happens if a courier picks up the food and cancels the order (food theft) or gets a flat tire mid-delivery?**
> If unassigned **before** `PICKED_UP`, the Saga returns the order to `DISPATCH_QUEUED` with elevated priority; if the next courier reports "food already taken," our **Suspected Theft Detector** cross-checks the previous courier's geofence dwell at the store, automatically triggers a high-priority **Remake Order** to the restaurant (compensating the restaurant for both meals), notifies the eater with an updated ETA + courtesy credit, and flags the courier's trust-and-safety fraud score. If a flat tire occurs **after** `PICKED_UP`, the courier taps "Emergency Unassign," triggering either an instant remake or full eater refund while logging a non-fraud incident.

**Q2: Merchants constantly game or ignore tablet prep times (e.g., always leaving the default "15 min" even during a 45-min rush). How do you prevent bad merchant inputs from poisoning ETA and Dispatch?**
> Never trust merchant-entered prep time as ground truth! Treat `tablet_prep_estimate` as just **one noisy input feature** into our GBDT model, paired with each merchant's rolling **historical bias ratio** (`actual_pickup_minus_accept / tablet_estimate`). Even better, use **ground-truth passive telemetry**: track when couriers enter the restaurant's 50m geofence (`arrived_at_store`) vs. when they leave (`departed_store`). If three consecutive couriers are stuck waiting 15+ minutes inside that store right now, Flink immediately raises the store's live `kitchen_delay_feature` and shifts JIT Dispatch back—no manual merchant tap required.

**Q3: How do you support "DoubleDash / Add-On Orders" (an eater adds ice cream from a convenience store 5 minutes after placing a Thai dinner order)?**
> Model a `parent_order_group_id` linking the primary restaurant order (`A`) and the add-on order (`B`), with a strict checkout eligibility window (only offered while `A` is still in `PREPARING` and `B` is within a tight en-route corridor). The **Dispatch Solver** locks `A` and `B` into a **mandatory multi-store stack** with a hard pickup sequence (`Pickup A (hot) -> Pickup B (ice cream, fast 2m grab) -> Drop-off`), enforcing the stricter freshness decay ceiling (`ice cream <= 15 min` after pickup B) and merging both into one consolidated eater tracking view while keeping two independent restaurant Saga/Ledger tracks underneath.

**Q4: How do you A/B test a new ETA model or Dispatch batching algorithm without network interference (Marketplace Spillover Bias)?**
> Classic user-level A/B splitting fails in two- and three-sided marketplaces! If Control couriers and Treatment couriers compete for the same orders in the same city, Treatment "steals" the best stacks from Control and artificially inflates its own metrics. Instead, run **Spatio-Temporal Switchback Experiments**: partition cities into geographically isolated clusters (or entire metros) and alternate Treatment vs. Control across time blocks (e.g., 2-hour windows matched by day-of-week & rush period), using difference-in-differences and clustered standard errors to measure true marketplace lift cleanly.

**Q5: An eater realizes they left their work address instead of home address 10 minutes after ordering—how do Saga, ETA, Dispatch, and Ledger adapt?**
> Expose an `UpdateDropoffAddress` command on the Order Saga. If `status` is still `PREPARING` and the new address is within the store's service radius, recalculate delivery fee delta (requesting incremental auth or confirmation if higher), update `route_stops_json`, and re-run Tier-2 ETA + Dispatch freshness checks (un-stacking the order if the new drop-off breaks a co-batched order's SLA). If already `PICKED_UP` and far away, offer the courier an opt-in re-route bonus via push; if declined, follow policy cancellation.

**Q6: How do you handle an extreme hyper-local spike (e.g., Super Bowl halftime or sudden citywide thunderstorm) when a single metro's traffic jumps 5x in 3 minutes?**
> Pre-warm regional Kubernetes pools and Redis read replicas ahead of scheduled macro events (Super Bowl, New Year's Eve), and rely on the **Closed-Loop Surge Throttler** for unscheduled weather shocks: degrade Home Feed ranking from heavy personalized ML to cached popular-nearby lists, widen H3 matrix refresh intervals slightly, activate Level-2 store radius shrinking (`5 km -> 2 km`) to keep couriers doing fast short loops (maximizing orders/courier-hour), and gracefully load-shed unfulfillable zones with `"High Demand — Schedule for Later"` rather than crashing the Saga database.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Topology** | **Metro-Cell Sharded Architecture** (isolated PG shard, Redis/H3, Kafka, Flink, and Dispatch Solver per city/region). |
| **3-Party Order Saga** | Durable Orchestrated Saga + Outbox: `Cart Lock -> PSP Auth -> POS Sync (60s/120s/240s Escalation) -> JIT Dispatch -> Capture & 3-Way Split Ledger`. |
| **Decomposed ETA Formula** | `T_total = max(T_kitchen_prep, T_courier_to_store) + T_pickup_handoff + T_drive_to_eater + T_dropoff`. |
| **ETA ML & Asymmetric Loss** | LightGBM kitchen prep (live Flink backlog + menu complexity + courier geofence dwell); **Pinball loss (`alpha/beta ≈ 4–5`)** -> **Promise `p75–p80` to Eater, Dispatch on `p50`**. |
| **Two-Tier ETA Scale** | **Tier 1 (Feed, 9.6M/s):** Cached store prep + H3-to-H3 matrix O(1) lookup; **Tier 2 (Checkout/Live):** Full OSRM routing + basket GBDT + live Bayesian recalibration. |
| **JIT Dispatch & Stacking** | Hold order until `T_rem_prep <= T_courier + buffer`; **3–5s rolling-horizon VRP heuristic** optimizing wait + detour + **per-item freshness decay** + Redis courier offer locks. |
| **Menu Sync & Surge Control** | Static menu JSON on Edge CDN + `< 2s` live `store:86` Redis overlay; Flink **Closed-Loop Throttler** (radius shrink, store caps, busy-area fee) stops rain death spirals. |
| **Geo-Indexing & Testing** | **Uber H3 hexagons** (Res 9 couriers, Res 7 surge/matrices); **Spatio-Temporal Switchback Tests** to avoid marketplace A/B interference. |
