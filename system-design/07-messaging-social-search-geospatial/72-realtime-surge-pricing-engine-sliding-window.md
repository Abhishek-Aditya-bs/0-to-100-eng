# Design a Real-Time Surge Pricing Engine Using Sliding Window Streams

> **Target Context:** Streaming & Pricing (Uber, Walmart, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Surge Pricing Engine continuously measures localized supply-demand imbalances across millions of micro-geographies and computes dynamic price multipliers (e.g., `1.0x` to `3.5x`) within seconds. Whether clearing a rainstorm ride-hailing spike at Uber, balancing sub-hour grocery delivery slots at Walmart, or throttling same-day fulfillment capacity at Amazon, dynamic pricing acts as an automated marketplace thermostat: higher prices dampen low-urgency demand while incentivizing idle supply (drivers, couriers, pickers) to reposition toward undersupplied zones.

Three core architectural tensions make this system notoriously hard at global scale:

1. **Real-Time Market Clearing vs. Price Stability (Anti-Oscillation):** If multipliers react too slowly to a stadium letting out, fulfillment collapses and wait times explode. If multipliers react too aggressively to raw point-in-time counts, prices whipsaw wildly—luring drivers into a `2.8x` zone that instantly crashes to `1.0x` upon their arrival ("chasing the surge") while shattering rider trust.
2. **High-Throughput Stateful Stream Processing vs. Ultra-Low-Latency Quotes:** The ingestion plane must absorb **500K+ supply/demand events per second** globally, deduplicate noisy client retries, and maintain sliding windows across millions of geospatial cells. Yet the serving plane must answer upfront price quote requests in `< 20ms` p99—even if the streaming pipeline lags or restarts.
3. **Hyper-Local Spatial Accuracy vs. Boundary Cliffs & Legal Guardrails:** Evaluating supply and demand independently per grid cell creates jarring **spatial price cliffs** where walking 15 meters across an avenue drops a fare from `3.0x` to `1.0x`. Simultaneously, the engine must enforce hard municipal caps and instant disaster kill switches (e.g., hurricanes or emergencies) with zero tolerance for stale overrides.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Real-Time Supply & Demand Ingestion:** Continuously ingest driver/courier GPS heartbeats (available, en-route, busy), rider app opens ("eyeballs"), and active trip/delivery requests, mapped to standardized geospatial hexagons.
2. **Sliding-Window Multiplier Computation:** Compute smoothed, deduplicated surge multipliers per micro-zone over a rolling 5-minute window refreshed every 15 seconds, blending neighboring zones to eliminate abrupt price cliffs.
3. **Upfront Price-Lock Quote Generation:** Return a deterministic fare quote with a cryptographically signed **Price-Lock Token** guaranteeing the quoted price for 2–3 minutes during checkout, plus single-use redemption validation at dispatch.
4. **Driver / Courier Incentive Heatmaps:** Serve real-time city-level surge heatmaps to supply-side apps so idle drivers/couriers can reposition smoothly toward high-demand zones.
5. **Policy Controls, Caps & Emergency Kill Switches:** Enforce per-city/per-zone regulatory multiplier ceilings (e.g., max `2.0x` at airports or state-declared caps) and instant operator-triggered `1.0x` disaster kill switches with full audit logging.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **500K+ events/sec** steady-state ingestion (`1.5M+ EPS` New Year's Eve / storm peaks) across **10M populated H3 hexagons** globally. |
| **Quote Read Latency** | `< 20ms` p99 (`< 5ms` p50) for upfront quote lookup & token signing; `< 50ms` p99 for city heatmap tile fetches. |
| **Freshness (End-to-End)** | `< 20 seconds` from telemetry event emission to updated multiplier live in serving cache (15s window hop + `< 5s` compute/publish). |
| **Availability** | **99.99%** for Quote Serving & Redemption APIs; **zero-lag automatic fallback** to historical baselines if stream processing degrades. |
| **Consistency Model** | **Eventual consistency (`< 20s` bounded staleness)** for live surge multipliers; **strong consistency (`< 1s` global propagation)** for Emergency Kill Switches and single-use Quote Token redemption. |
| **Auditability & Security** | Tamper-proof signed quote tokens; immutable audit log of every published multiplier, cap override, and kill-switch action for regulatory scrutiny. |

### Out of Scope
- Base route ETA calculation, map matching, and turn-by-turn routing (consumed via an internal Routing/ETA microservice).
- Driver dispatch matching optimization (Dispatch consumes our validated quote token and surge multiplier as inputs).
- Offline ML model training for price-elasticity curves (we host compiled elasticity lookup tables / lightweight scoring weights inside the stream/pricing plane).

---

## 3. Back-of-the-Envelope Estimations

Assume a global Uber / Amazon / Walmart-scale marketplace spanning **1,000+ cities** and **~10M populated H3 Resolution-8 hexagons** (~0.74 km² per hexagon, ~461m edge length). Roughly **1M hexagons** are actively warm during any given peak hour.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Supply Heartbeats (Avg/Peak)** | 5M active drivers/couriers × 1 ping / 15s (3x peak) | **~333K avg / 1.0M peak EPS** |
| **Demand Events (Avg/Peak)** | 200K eyeballs + requests/sec avg (2.5x peak) | **~200K avg / 500K peak EPS** |
| **Total Telemetry Ingestion** | Supply + Demand streams combined | **~533K avg / 1.5M peak EPS** |
| **Kafka Ingress Bandwidth** | 533K EPS × 250 B avg event (1.5M peak) | **~133 MB/s avg (~375 MB/s peak)** |
| **Quote Read QPS** | 150K quotes/sec avg (3x surge/rain peak) | **~150K avg / 450K peak QPS** |
| **Flink Window State (5-min)** | 15M unique riders + 5M drivers × 64 B dedup state + 1M active hex panes × 20 panes × 64 B | **~2.6 GB hot state (~8 GB w/ RocksDB overhead & spikes)** |
| **Serving Cache RAM (Redis)** | 10M H3 hex records × 160 B (live + baseline + meta) | **~1.6 GB** (fits easily in memory!) |
| **Historical Baseline Table** | 10M hex × 672 slots/week (15-min bins) × 4 B float | **~26.8 GB** (sharded in Redis/RocksDB) |
| **Immutable Audit Log (S3)** | 1M active hex × 4 ticks/min × 120 B × 86,400/60 | **~690 GB/day raw (~80 GB/day Parquet)** |

### Architectural Implications
- **Decouple Stream Computation from Quote Serving Completely:** At **450K peak Quote QPS**, the pricing API can never query Flink or a relational DB on the hot path. Because all **10M H3 hexagons** occupy only **~1.6 GB** of live multiplier state, we push every 15-second tick into a sharded **Redis Cluster** (plus L1 in-process cache in Pricing Service instances for ultra-hot zones) to guarantee `< 5ms` lookups.
- **Pane-Based Incremental Aggregation Saves 20x Memory:** A 5-minute sliding window advancing every 15 seconds creates **20 overlapping windows** per event. Storing raw events per window would explode Flink state to `50+ GB` and trigger GC pauses. Pre-aggregating into **15-second panes** (20 panes per active H3 key) keeps Flink RocksDB state compact (~8 GB across the cluster) and checkpoint times under 2 seconds.
- **Hot-Cell Partition Skew Will Break Naive Keying:** Even though global state is modest, a single stadium concert or international airport can funnel **30K–50K EPS into 3 H3 hexagons**. Partitioning Kafka and Flink strictly by `city_id:h3_res8` without salting will overload a single Flink TaskManager slot and spike watermark lag city-wide.

---

## 4. Core Entities & Data Model

The data architecture splits cleanly across three planes: **Streaming State** (Kafka + Flink), **Low-Latency Serving & Guardrail State** (Redis + In-Memory Policy Cache), and **Control & Audit Storage** (PostgreSQL + ClickHouse/S3 Iceberg).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Event Transport** | **Apache Kafka** (regional clusters, partitioned by `city_id` / salted H3) | High-throughput durable replay (`1.5M EPS`), ordered partitions, backpressure isolation between ingestion and compute. |
| **Stateful Window Engine** | **Apache Flink + RocksDB State Backend** | True event-time watermarks, incremental pane aggregation, exact per-rider deduplication, fast incremental checkpoints to S3. |
| **Live Multipliers & Baselines** | **Redis Cluster** (replicated across AZs, sharded by `city_id:h3_res8`) | `< 2ms` reads at 450K+ QPS; atomic batch updates via pipelining; TTL-based freshness metadata; fast `SETNX` for single-use quote JTI redemption. |
| **Policy Caps & Kill Switches** | **PostgreSQL** (Control Plane) + **Redis Pub/Sub / etcd** push | Strict ACID & RBAC audit trail for legal/emergency edits, pushed into Pricing Service local RAM in `< 500ms`. |
| **Audit Trail & Elasticity Replay** | **ClickHouse + S3 Apache Iceberg (Parquet)** | Cheap long-term storage (~30 TB/yr Parquet) for regulatory price audits, dispute reconstruction, and offline ML backtesting. |

### Concrete Schema Outline

#### 1. Kafka Telemetry Envelope (`pricing.telemetry.v1`)
```json
{
  "event_id": "evt_01J9X...",
  "event_type": "RIDER_EYEBALL",        // DRIVER_PING | RIDER_EYEBALL | TRIP_REQ
  "actor_id": "rider_884210",           // Dedup key within window
  "city_id": "nyc",
  "h3_res8": "882a107289fffff",         // ~0.74 km^2 H3 hexagon
  "product_type": "STANDARD",           // STANDARD | XL | EXPRESS_DELIVERY
  "driver_state": null,                 // IDLE | EN_ROUTE_DROPOFF (for drivers)
  "event_time_ms": 1797873012450,       // Client/Edge timestamp for watermarks
  "ingest_time_ms": 1797873012810
}
```

#### 2. Redis Serving Schema (Sharded by `{city_id}:h3:{h3_res8}`)
```text
Key:    surge:{nyc}:882a107289fffff:STANDARD
Value (Compact Protobuf / Redis Hash, ~160 bytes):
  multiplier      : 1.80              # Final smoothed, damped, capped value
  raw_multiplier  : 2.15              # Pre-damping diagnostic value
  demand_eff      : 42.5              # Deduped weighted demand in 5m window
  supply_eff      : 18.0              # Weighted available supply in 5m window
  computed_at_ms  : 1797873015000     # Freshness (fallback if > 45s old)
  watermark_ms    : 1797873005000     # Flink event-time watermark
  policy_epoch    : 9412              # Monotonic config version

Key:    baseline:{nyc}:882a107289fffff:STANDARD:{dow_slot_0..671}
Value:  1.30                          # Historical time-of-week fallback

Key:    jti:redeemed:{quote_id}       # Single-use token redemption guard
Value:  "trip_99281"                  # TTL = 300s (token max lifetime + skew)
```

#### 3. Control Plane Policy & Kill-Switch Tables (PostgreSQL)
```sql
CREATE TABLE pricing_policy_rules (
  rule_id          UUID        PRIMARY KEY,
  scope_type       VARCHAR(16) NOT NULL, -- GLOBAL | CITY | GEOFENCE | H3_LIST
  scope_id         VARCHAR(64) NOT NULL, -- e.g., "nyc", "geo_jfk_airport"
  product_type     VARCHAR(32) NOT NULL, -- "*" or specific tier
  rule_type        VARCHAR(24) NOT NULL, -- KILL_SWITCH | REG_CAP | FLOOR
  max_multiplier   NUMERIC(4,2) NOT NULL,-- e.g., 1.00 for kill switch, 2.00 cap
  priority         SMALLINT    NOT NULL, -- 100=KILL_SWITCH, 80=REG_CAP, 50=BIZ
  reason           TEXT        NOT NULL, -- Mandatory regulatory/incident ticket
  actor_id         VARCHAR(64) NOT NULL, -- Operator identity (RBAC)
  effective_from   TIMESTAMPTZ NOT NULL,
  expires_at       TIMESTAMPTZ,          -- Auto-expire safety guard
  policy_epoch     BIGSERIAL   NOT NULL,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Precomputed spatial neighbor adjacency respecting physical barriers
-- (e.g., removes edge across Hudson River or airport perimeter fence)
CREATE TABLE h3_spatial_weights (
  city_id          VARCHAR(32) NOT NULL,
  src_h3           CHAR(15)    NOT NULL,
  dst_h3           CHAR(15)    NOT NULL, -- Ring 0, 1, or 2 neighbor
  weight           REAL        NOT NULL, -- Normalized kernel weight (sum=1.0)
  PRIMARY KEY (city_id, src_h3, dst_h3)
);
```

---

## 5. API & System Interface Contract

### 1. Generate Upfront Price-Lock Quote (Hot Read Path)
```http
POST /v1/pricing/quotes
Authorization: Bearer <rider_jwt>
X-Request-Id: req_44901a
```
**Request:**
```json
{
  "rider_id": "rider_884210",
  "city_id": "nyc",
  "pickup":  { "lat": 40.7580, "lng": -73.9855 },
  "dropoff": { "lat": 40.6413, "lng": -73.7781 },
  "product_type": "STANDARD",
  "currency": "USD"
}
```
**Response (`200 OK`, `< 20ms` p99):**
```json
{
  "quote_id": "qt_01J9X8K2M7",
  "multiplier": 1.80,
  "fare_minor": 6480,
  "currency": "USD",
  "price_source": "LIVE_STREAM",       // LIVE_STREAM | HISTORICAL_FALLBACK | CAP
  "expires_at": "2026-12-21T17:15:30Z",// 180s price lock
  "quote_token": "v1.eyJxdW90ZV9pZCI6InF0XzAxSjlYOEsyTTci...<HMAC/Ed25519>"
}
```

### 2. Validate & Redeem Quote Token (Dispatch / Checkout Path)
```http
POST /v1/pricing/quotes:redeem
Idempotency-Key: redeem_trip_99281
```
**Request:**
```json
{
  "quote_token": "v1.eyJxdW90ZV9pZCI6InF0XzAxSjlYOEsyTTci...",
  "rider_id": "rider_884210",
  "confirmed_pickup":  { "lat": 40.7582, "lng": -73.9854 },
  "confirmed_dropoff": { "lat": 40.6413, "lng": -73.7781 },
  "order_id": "trip_99281"
}
```
**Response (`200 OK`):** Returns `{ "valid": true, "locked_fare_minor": 6480, "locked_multiplier": 1.80, "override_applied": false }`. *(If an Emergency Kill Switch dropped live multiplier below the locked quote, redemption automatically honors the **lower** price `min(locked, kill_switch_cap)`!)*

### 3. Driver / Courier City Surge Heatmap
```http
GET /v1/pricing/heatmap?city_id=nyc&product_type=STANDARD&bbox=40.70,-74.02,40.80,-73.93
If-None-Match: "nyc-epoch-1797873015"
```
*Returns compact Protobuf/Delta-encoded array of `(h3_res8, multiplier)` pairs for active hexagons (`multiplier > 1.0`), served from a pre-aggregated Redis city blob / CDN edge cache refreshed every 15s.*

### 4. Control Plane: Emergency Kill Switch & Regulatory Cap
```http
PUT /v1/admin/pricing/overrides
Authorization: Bearer <ops_rbac_jwt>
Idempotency-Key: kill_nyc_hurricane_2026
```
**Request:**
```json
{
  "scope_type": "CITY",
  "scope_id": "nyc",
  "product_type": "*",
  "rule_type": "KILL_SWITCH",
  "max_multiplier": 1.00,
  "reason": "INC-9042: State of Emergency weather declaration",
  "expires_at": "2026-12-22T06:00:00Z"
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline separates **Asynchronous Stream Computation** (Kafka + Flink), **Ultra-Fast Serving** (Pricing API + Redis + L1 Policy Cache), and **Instant Safety Overrides** (Control Plane -> Redis Pub/Sub).

```text
  [Driver Apps / Couriers]       [Rider / Shopper Apps]        [Ops Console]
   (GPS pings every 15s)         (Eyeballs + Quotes)         (Caps/KillSwitch)
             |                         |     |                       |
             v                         |     v                       v
  +----------+-----------+             |  +--+---------------+  +----+------+
  | Telemetry Edge GW    |<------------+  | Pricing Quote API|  | Policy    |
  | (Auth, LatLng->H3)   | (Async emit    | (Stateless Go/   |  | Control   |
  +----------+-----------+  eyeball evt)  |  Java, L1 Cache) |  | Plane (PG)|
             |                            +--+------+--------+  +----+------+
             v                               |      |                |
  +----------+-----------+                   |      | (Pub/Sub Push  |
  | Kafka: telemetry.v1  |                   |      |  < 500ms!)     |
  | (Regional Clusters)  |                   |      +<---------------+
  +----------+-----------+                   |      |
             |                               |      v
             v                               |  +---+----------------+
  +----------+-----------+                   |  | Redis Cluster      |
  | Apache Flink Cluster |                   |  | - Live Multipliers |
  | 1. Event-Time WM     |                   |  | - Historical Base  |
  | 2. Rider Dedup (5m)  |---(15s batch)---->|  | - JTI Redeemed Set |
  | 3. k-Ring Smoothing  |   (Pipelined)     |  | - City Heatmaps    |
  | 4. EWMA + Hysteresis |                   |  +--------------------+
  +----------+-----------+
             | (Async Audit Sink)
             v
  +----------+-----------+
  | ClickHouse + S3      |
  | Iceberg Audit Log    |
  +----------------------+
```

### Write Path Walkthrough (Telemetry -> Live Surge Multiplier)
1. **Edge Ingestion & H3 Mapping:** Driver GPS heartbeats and Rider app-open/request events hit the **Telemetry Edge Gateway**, which validates device tokens, strips raw PII, maps `(lat, lng)` to an **H3 Resolution-8** index in `< 1ms`, and produces to Kafka (`pricing.telemetry.v1`).
2. **Sliding-Window Aggregation:** **Apache Flink** consumes the stream using **Event-Time Watermarks**. Over a **5-minute sliding window with a 15-second hop**, Flink deduplicates repeated rider eyeballs per `rider_id`, weights supply (idle vs. finishing-trip drivers) and demand (passive eyeballs vs. confirmed requests), and computes raw cell pressure `D_eff / S_eff`.
3. **Spatial Smoothing & Temporal Damping:** Every 15 seconds, Flink applies a **barrier-aware Gaussian k-ring kernel** across neighboring H3 hexagons to eliminate street-level price cliffs, maps smoothed pressure through the city's elasticity curve, applies **EWMA temporal damping + slew-rate caps**, and clamps against configured business bounds.
4. **Atomic Publish & Audit:** Flink pipelines updated `(h3_res8 -> multiplier, computed_at_ms, watermark_ms)` records into **Redis Cluster**, updates the pre-built **City Heatmap** blob, and asynchronously sinks the full calculation snapshot to **ClickHouse / S3 Iceberg** for auditability.

### Read Path Walkthrough (Upfront Price Quote & Redemption)
1. A rider opens checkout; **Pricing Quote API** maps pickup `(lat, lng)` to `h3_res8` and calls the **Routing/ETA Service** in parallel with a Redis lookup for `surge:{city_id}:{h3_res8}:{product_type}`.
2. **Freshness & Override Evaluation:** In memory (`< 0.2ms`), the Pricing API checks the live multiplier's `computed_at_ms`. If stale (`> 45s`), it falls back to the **Historical Time-of-Week Baseline**. Next, it applies its locally cached **Emergency Kill Switch** and **Regulatory Cap** rules (strictly taking the minimum allowed cap).
3. **Token Signing:** The API calculates the final upfront fare (`base + time_rate + dist_rate * multiplier`), signs a compact **Price-Lock Quote Token** valid for 180 seconds, and returns it to the rider (`< 20ms` p99).
4. **Checkout Redemption:** When the rider taps Confirm, Dispatch sends the token to `quotes:redeem`. Pricing API verifies the signature, expiration, rider binding, pickup proximity (`<= 150m`), and atomically marks `jti:redeemed:{quote_id}` via Redis `SETNX`—ensuring single-use price protection.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks deceptively clean. In production, real marketplaces break in five brutal ways: noisy rider spam inflating surge, street-boundary price cliffs and driver oscillation, quote-lock tampering, regulatory/disaster failures during pipeline lag, and stadium-exit hot partitions. Let's solve each one rigorously.

---

### Deep Dive 1: Sliding-Window Aggregation, Watermarks & Rider Eyeball Deduplication

#### The Bottleneck & Failure Scenario
Two data-quality pathologies poison naive real-time demand counters:
1. **Impatient Rider Spam:** When a rider sees a `2.0x` price or slow pickup ETA, they reflexively close and reopen the app—or toggle destination pins—**20 times in 3 minutes**. A naive `COUNT(*)` over a 5-minute window mistakes 1 impatient rider for 20 distinct riders, driving the cell to `3.5x` in a self-reinforcing panic loop!
2. **Mobile Network Jitter & Window Explosion:** Riders in subway stations or underground garages send telemetry packets delayed by 5–12 seconds. Processing on wall-clock *processing time* drops or mis-buckets delayed pings; meanwhile, storing raw events across 20 overlapping sliding windows (5-min window / 15-sec hop) multiplies memory by 20x.

#### Trade-Off Matrix (Sliding-Window Deduplication)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Raw Event List per Sliding Window** | Exact deduplication over arbitrary windows. | 20x memory bloat (`50+ GB` RAM); slow checkpointing; GC stalls at 1.5M EPS. | Low-volume prototypes (<5K EPS). |
| **B. HyperLogLog (HLL) per 15s Pane** | Tiny fixed memory (~1–2 KB/pane); trivially mergeable across 20 panes. | ~1–2% relative error—unacceptable on small hex cells (where 6 vs. 8 riders changes surge noticeably!) and cannot track per-rider max intent weight. | Coarse city-wide dashboards (>10K uniques/cell). |
| **C. Adaptive Pane State (Exact Hash Map for `< 500` actors, HLL/CMS above) + Incremental Pane Rollup** | Exact accuracy in typical cells (10–200 actors); bounded memory under stadium spikes; supports rider intent upgrades (`eyeball -> trip_request`). | Slightly more custom Flink `KeyedProcessFunction` code than built-in window DSL. | **Chosen Approach** (Production marketplace scale). |

#### Concrete Mechanics
1. **Event-Time Watermarks with Bounded Out-of-Orderness:** Assign timestamps from `event_time_ms` (clamped against client clock skew using `min(event_time_ms, ingest_time_ms + 2s)` so a user with a broken phone clock cannot stall the watermark). Emit watermarks with a **10-second `BoundedOutOfOrderness` allowance** (`watermark = max_event_time - 10s`). Events arriving within 10s join their true 15-second pane; events > 10s late are dropped (counted in a `late_events_dropped` metric) so one offline phone reconnecting 2 hours later never corrupts current surge.
2. **20-Pane Circular Ring Buffer per Key (`city_id:h3_res8`):** Instead of materializing 20 copies of each event, Flink maintains a **ring buffer of 20 buckets** (15s each = 300s total) per key in RocksDB:
   - Each 15s pane stores `Map<actor_id, max_intent_weight>` (e.g., `RIDER_EYEBALL = 0.35`, `QUOTE_VIEW = 0.60`, `TRIP_REQUEST = 1.00`; for drivers: `IDLE = 1.00`, `EN_ROUTE_FINISHING_2MIN = 0.50`).
   - On every 15-second event-time timer tick, Flink merges the active 20 panes taking `MAX(weight)` per `actor_id` across the 5-minute horizon, then evicts the oldest pane (`t - 300s`).
   - **Result:** Whether `rider_884210` opens the app once or 20 times across 5 minutes, they contribute **at most `0.35`** (or `1.00` once they actually request a ride)—never `20.0`!
   - *Adaptive Cap:* If any single hex exceeds `500` unique actors in a pane (mega-event), that pane transparently promotes its exact set to an HLL sketch so RocksDB memory stays strictly bounded.

```text
Event-Time Stream (10s Out-of-Orderness Watermark)
  |
  v
+-------------------------------------------------------------------+
| Flink KeyedProcessFunction (Key = city_id:h3_res8)                |
|                                                                   |
|  20-Pane Circular Ring Buffer (15s hop x 20 panes = 5-min window) |
|  +------+------+------+------+---   ---+------+------+            |
|  | P_0  | P_1  | P_2  | P_3  |  ...    | P_18 | P_19 | <--Active  |
|  +------+------+------+------+---   ---+------+------+            |
|     ^                                      |                      |
|  Evict @ t-300s              Merge MAX(weight) per actor_id       |
|                              -> rider_884210 (20 opens) = 0.35!   |
|                              -> driver_1102  (idle)     = 1.00    |
+------------------------------------+------------------------------+
                                     | Every 15s tick
                                     v
                     (D_eff, S_eff) -> Spatial Smoother
```

---

### Deep Dive 2: Spatial Smoothing, Cliff Elimination & Temporal Anti-Oscillation

#### The Bottleneck & Failure Scenario
Computing `multiplier = f(D_eff / S_eff)` independently per H3 hexagon creates two infamous real-world failures:
1. **The Street-Crossing Price Cliff:** Hex `A` has 12 riders and 2 drivers (`3.0x`), while adjacent Hex `B` across the street has 4 riders and 4 drivers (`1.0x`). Riders discover they can drag their pickup pin 30 meters into Hex `B` to save 67%, creating failed pickups and angry drivers.
2. **Surge Chasing / Cobweb Oscillation:** At `18:00`, Hex `A` hits `2.8x`. Every idle driver within 2 km races into Hex `A`. By `18:03`, Hex `A` is flooded with drivers, collapsing surge to `1.0x`—while surrounding Hexes `B–G` are now empty and spike to `2.8x`. Drivers turn around and chase the new blob, wasting fuel and creating erratic UX.

#### Trade-Off Matrix (Spatial & Temporal Stabilization)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Coarse Fixed Zones (Zip Codes / Neighborhoods)** | Large sample sizes; fewer boundary flips. | Huge cliffs at neighborhood borders; insensitive to hyper-local hotspots (e.g., one concert venue). | Legacy taxi dispatch systems. |
| **B. Raw H3 Res-8 Without Smoothing** | Hyper-local and zero cross-cell coupling. | Severe street-level cliffs; noisy low-sample variance (`2 riders / 0 drivers` = infinite ratio!). | Never in consumer pricing. |
| **C. Barrier-Aware H3 k-Ring Gaussian Smoothing + Bayesian Prior + EWMA/Hysteresis** | Smooth spatial gradients; respects rivers/airports; mathematically bounded ratios; prevents driver oscillation. | Requires cross-hex scatter/gather step in Flink and precomputed barrier adjacency table. | **Chosen Approach** (Uber / Lyft gold standard). |

#### Concrete Mechanics
1. **Why H3 Hexagons Over Geohash/S2?** Unlike squares (Geohash/S2), where diagonal neighbors sit `sqrt(2)x` farther away than edge neighbors, every H3 hexagon has **6 equidistant ring-1 neighbors** and **12 ring-2 neighbors**, making isotropic spatial kernels clean and distortion-free.
2. **Smooth Counts First (Not Multipliers!) + Bayesian Prior:** Never average raw multipliers directly (`avg(3.0x, 1.0x)` misweights sparse cells). Instead, smooth effective demand and supply counts across the 2-ring neighborhood (`gridDisk(h3, k=2)`) using precomputed **barrier-aware weights** `w(i, j)` (loaded into Flink broadcast state):
   - Default weights: center `0.50`, ring-1 neighbors `0.35 / 6` each, ring-2 neighbors `0.15 / 12` each.
   - **Physical Barrier Pruning:** Offline GIS pipelines zero out edges crossing unbridgeable barriers (rivers, expressways, airport security perimeters) and re-normalize remaining weights to `1.0`. Thus JFK Airport's `2.5x` never leaks into neighboring residential Queens!
   - **Bayesian Laplace Prior:** Add small virtual baseline counts (`D_prior`, `S_prior`, e.g., `+2.0` each) before dividing so a quiet suburban hex with `1 rider / 0 drivers` produces a gentle `1.1x`, not `Infinity`.
3. **Temporal EWMA Damping, Slew-Rate Clamps & Hysteresis:**
   Once smoothed pressure maps to target multiplier `M_target`:

```text
Step 1: Exponentially Weighted Moving Average (EWMA)
  M_ewma(t) = alpha * M_target(t) + (1 - alpha) * M_published(t - 15s)
              (e.g., alpha = 0.35 -> smooths transient 15s spikes)

Step 2: Asymmetric Slew-Rate Clamp (Max delta per 15s tick)
  M_clamped = clamp(M_ewma(t),
                    M_published(t-15s) - 0.15,   # Controlled decay
                    M_published(t-15s) + 0.25)   # Capped ramp-up

Step 3: Hysteresis Deadband + Step Quantization (0.1x increments)
  if |M_clamped - M_published(t-15s)| < 0.08:
      M_published(t) = M_published(t-15s)        # Suppress micro-jitter!
  else:
      M_published(t) = round_to_tenth(M_clamped) # e.g., 1.7x, 1.8x
```
To execute k-ring blending inside Flink without cross-datacenter shuffles, each cell emits `(neighbor_h3, partial_D * w, partial_S * w)` keyed by `city_id:neighbor_h3` (fan-out factor = 19, keeping all traffic inside the same regional city cluster).

---

### Deep Dive 3: Signed Upfront Price-Lock Quote Tokens (Checkout Guarantees & Security)

#### The Bottleneck & Failure Scenario
Riders and shoppers expect **upfront price certainty**: if you quote `$24.50 (1.8x)` at `18:01:00`, you must honor `$24.50` when they finish selecting a credit card at `18:02:45`—even if live surge jumped to `2.5x`. However, at **450K Quote QPS** (where ~85% of quotes are abandoned window-shopping and never booked!), writing every quote to a durable database creates **450K wasted writes/sec**. Worse, if you trust a client-submitted price without cryptographic protection, attackers replay an old `1.0x` token during a `3.0x` rainstorm or tamper with the fare field.

#### Trade-Off Matrix (Price-Lock Architecture)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Persist Every Quote in PostgreSQL / Cassandra** | Simple server-side validation and atomic `status = REDEEMED`. | Massive write amplification (450K TPS writes, 85% garbage); high storage churn & tail latency. | Low-QPS B2B quoting (<1K QPS). |
| **B. Redis-Only Opaque Quote IDs (TTL 180s)** | Fast lookups; revocable. | Still consumes 450K Redis writes/sec + ~30 GB RAM for abandoned quotes; Redis shard failover invalidates active checkouts! | Moderate QPS (<20K QPS). |
| **C. Stateless Signed Quote Token (Ed25519 / HMAC-SHA256) + Single-Use Redis JTI Set on Redemption** | **Zero DB/Redis writes on quote generation** (450K QPS pure compute!); survives cache restarts; tamper-proof; single-use enforced only on the ~15% that actually book! | Cannot revoke an unredeemed token individually without a policy epoch check (handled cleanly by kill-switch override). | **Chosen Approach** (450K+ QPS scale). |

#### Concrete Mechanics
1. **Compact Binary/JWT Token Payload:** Signed using rotating symmetric keys (**HMAC-SHA256** with `kid` key-ID header rotated weekly via KMS, taking `< 20 microseconds`—50x faster than RSA):
   `payload = { kid, quote_id (UUIDv7), rider_id, product_type, pickup_h3, pickup_lat_lng_quantized, dropoff_h3, fare_minor, multiplier, currency, policy_epoch, exp (now + 180s) }`
2. **Defense-in-Depth Validation at `quotes:redeem`:**
   - **Signature & Expiry:** Verify HMAC using `kid` and check `NOW() <= exp + 5s` (small clock skew buffer).
   - **Actor & Route Binding:** Verify `token.rider_id == auth_rider_id` (prevents token resale/sharing across accounts) and check Haversine distance between quoted and confirmed pickup/dropoff (`<= 150 meters` tolerance for GPS drift; moving pickup 2 km invalidates the lock and forces re-quote!).
   - **Atomic Anti-Replay (`SETNX`):** Execute `SET jti:redeemed:{quote_id} {order_id} NX EX 300` in Redis. Only the **15% of quotes that convert** ever touch Redis for a write (~22K–65K TPS instead of 450K TPS!). If `SETNX` returns `0` for a *different* `order_id`, reject with `409 QUOTE_ALREADY_REDEEMED`; if the *same* `order_id` retries (idempotent network retry), return `200 OK`.

```text
[Rider App]                [Pricing Quote API]           [Redis Cluster]
     |                              |                           |
     |--1. POST /quotes------------>|                           |
     |                              |--GET surge:{city}:{h3}--->|
     |                              |<--1.8x (fresh)------------|
     |                              |  (Zero DB/Redis write!    |
     |<--2. $64.80 + Signed Token---|   HMAC-SHA256 sign <20us) |
     |                              |                           |
     |  ...90s checkout delay (live surge spikes to 2.5x)...    |
     |                              |                           |
     |--3. Confirm Ride (Token)---->| (via Dispatch Service)    |
     |                              |--Verify HMAC, exp, rider  |
     |                              |--Check drift <= 150m      |
     |                              |--SET jti:{qid} ord NX EX->|
     |                              |<--OK (Single-Use Locked)--|
     |<--4. Dispatch @ $64.80-------|                           |
```

---

### Deep Dive 4: Hard Regulatory Caps, Emergency Kill Switches & Zero-Lag Fallback

#### The Bottleneck & Failure Scenario
Two operational emergencies can trigger front-page PR crises, regulatory fines, or marketplace blackouts:
1. **Disaster / Price-Gouging Event:** A hurricane, earthquake, or subway outage hits a city. Demand triples instantaneously. Operators flip an Emergency Kill Switch to cap the city at `1.0x`. If that kill switch flows *through* Kafka and Flink, a 2-minute Flink backlog means the platform keeps charging `3.5x` during an evacuation—breaking state anti-gouging laws.
2. **Streaming Pipeline Lag or Outage:** A bad Flink deployment, RocksDB compaction storm, or Kafka broker failure freezes multiplier updates for 4 minutes. Serving stale `3.2x` multipliers after demand has cleared kills conversion; throwing `500 Internal Server Error` takes down the entire business.

#### Trade-Off Matrix (Override Enforcement Path)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Enforce Caps & Kill Switches Inside Flink Only** | Single place for multiplier logic. | Bound to stream latency; if Flink lags or crashes during a disaster, kill switches fail to apply! | Dangerous; unacceptable for compliance. |
| **B. Query PostgreSQL Policy DB on Every Quote** | Strongly consistent overrides. | Destroys `< 20ms` latency SLO and melts Postgres at 450K QPS. | Never on the hot read path. |
| **C. Out-of-Band Control Plane Push (PG -> Redis Pub/Sub -> Pricing API L1 RAM) + Precedence Ladder** | `< 500ms` global kill-switch activation even if Kafka + Flink are completely dead; zero hot-path DB calls; automatic historical fallback. | Pricing API must keep an in-memory spatial index (small: `< 50 MB` for all active caps/geofences globally). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Strict Precedence Ladder (Evaluated in Pricing API RAM on EVERY Quote & Redemption):**

```text
Priority 1 (Highest): Active Emergency Kill Switch (City / Geofence)
                      -> Hard clamp to 1.0x (or specified emergency ceiling)
Priority 2:           Regulatory / Municipal / Airport Cap (e.g., max 2.0x)
                      -> multiplier = min(candidate, reg_cap)
Priority 3:           Live Flink Multiplier (IF NOW() - computed_at_ms <= 45s)
                      -> candidate = live_multiplier
Priority 4:           Zero-Lag Historical Time-of-Week Baseline (Flink stale)
                      -> candidate = baseline[city][h3][dow_15min_slot]
Priority 5 (Lowest):  Safe Static Floor (if Redis + Baseline unreachable)
                      -> multiplier = 1.0x (never fail-closed / never 5xx!)
```
2. **Sub-Second Kill Switch Propagation (Bypassing Flink):** When Ops executes `PUT /v1/admin/pricing/overrides`, the Policy Control Plane commits to PostgreSQL with a monotonic `policy_epoch` and publishes to **Redis Pub/Sub** (plus a 5-second background polling heartbeat from every Pricing API pod against a replicated policy snapshot in Redis/S3 as a safety net against dropped pub/sub messages). Every Pricing API pod compiles active polygon geofences / H3 cap sets into an immutable in-memory map swapped atomically via pointer flip.
3. **Graceful Staleness Decay (Zero-Lag Fallback):** Rather than abruptly jumping from a 44-second-old `2.6x` to a `1.2x` historical baseline at `t = 46s`, apply a smooth **freshness blend** between `45s` and `120s` of staleness:
   `w_live = clamp(1 - (age_s - 45) / 75, 0, 1)`
   `M_candidate = w_live * M_live + (1 - w_live) * M_historical_baseline`
   By `120s` of Flink outage, the system runs 100% seamlessly on pre-loaded Time-of-Week baselines (e.g., Friday 18:15 historical curve for each H3 cell) with zero user-facing errors.

---

### Deep Dive 5: Hot-Cell Partition Skew (Stadium Exits & New Year's Eve)

#### The Bottleneck & Failure Scenario
On New Year's Eve in Times Square—or when 70,000 fans exit a Taylor Swift concert—**90% of a city's telemetry events collide onto 2–4 H3 Res-8 hexagons** (up to **50,000 EPS on a single key**). Even with 256 Kafka partitions and 256 Flink task slots, hashing strictly by `city_id:h3_res8` routes all 50,000 EPS to **one single Flink thread**. That single subtask falls behind, its checkpoint barrier stalls, and backpressure cascades across the entire city's Flink job.

#### Trade-Off Matrix (Hot-Key Mitigation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Increase Kafka Partitions / Flink Parallelism** | Zero code change. | **Completely ineffective** for single-key skew—1 key still maps to 1 subtask! | Uniform load growth only. |
| **B. Split Hot Cells to H3 Res-9 / Res-10 Dynamically** | Distributes events across ~7x–49x more keys. | Breaks uniform k-ring spatial smoothing geometry; fragments supply/demand across tiny 100m pockets. | Only for visualization density, not pricing. |
| **C. Two-Stage Actor-Salted Pre-Aggregation (`h3#salt` -> `h3`)** | Preserves **100% exact per-rider deduplication** in Stage 1; spreads 50K EPS across `S` subtasks cleanly; Stage 2 only merges `S` tiny summaries per 15s! | Adds one lightweight network shuffle between Stage 1 and Stage 2. | **Chosen Approach** (Mega-event resilient). |

#### Concrete Mechanics
The clever trick here is **how we choose the salt**: if you pick a *random* salt `0..S-1`, two app opens from the same `rider_id` land on different subtasks and break deduplication! Instead, compute the salt deterministically from `actor_id`:
- **Stage 1 Key (Dedup & Pane Aggregation):** `city_id : h3_res8 : (hash(actor_id) % S)` where `S = 16` for flagged high-density venue/airport hexagons (or dynamically enabled when a cell exceeds `1,000 EPS`), and `S = 1` for normal cells.
  - Because `hash(rider_884210) % 16` is deterministic, all 20 refreshes from `rider_884210` hit the **exact same Stage-1 subtask** and deduplicate with 100% accuracy!
- **Stage 2 Key (Global Cell Merge & Smoothing):** Every 15 seconds, each of the `S` Stage-1 subtasks emits just **one 48-byte partial sum** `(city_id, h3_res8, partial_D_eff, partial_S_eff)`—turning `50,000 EPS` into just `16 messages / 15s` (~1 message/sec!) for the Stage-2 subtask that computes the final smoothed multiplier.

```text
50K EPS (Stadium H3 Cell)
     |  Deterministic Actor Salt: hash(actor_id) % 16
     +-------------------+-------------------+
     v                   v                   v
[Subtask S=0]       [Subtask S=1]  ...  [Subtask S=15]   <- Stage 1:
(3.1K EPS, exact    (3.1K EPS, exact    (3.1K EPS, exact    5m window +
 rider dedup!)       rider dedup!)       rider dedup!)      rider dedup
     |                   |                   |
     +----(1 msg/15s)----+----(1 msg/15s)----+           <- 50K EPS ->
                         v                                  16 msgs/15s!
             [Stage 2: Key = city:h3_res8]
             Sum S=0..15 -> k-Ring Smooth -> EWMA -> Redis
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Flink Job Crash / State Corruption** | Live multipliers stop updating; stale surge persists indefinitely. | Pricing API auto-blends to **Historical Time-of-Week Baseline** after 45s (`zero downtime`). Flink auto-restarts from latest **S3 incremental RocksDB checkpoint** (`< 30s` recovery) and replays Kafka offsets from last committed watermark. |
| **Redis Cluster Shard Failover** | Quote lookups for 1/N hexagons fail; JTI redemption blocks. | Multi-AZ Redis replicas with automatic promotion (`< 10s`); Pricing API keeps a **15-second local L1 in-process cache** of recently queried H3 multipliers + falls back to local historical baseline / `1.0x` on total Redis unavailability (never return `5xx` to riders!). |
| **Bad Pricing Model / Elasticity Config Bug** | Runaway `9.9x` fares destroy brand trust and bookings. | **Hard Absolute Ceiling** compiled into Pricing API binary (e.g., hard global max `5.0x` unless signed override) + **Anomaly Circuit Breaker** that auto-clamps a city to historical baseline if average surge exceeds `3σ` above baseline without matching real trip-request volume. |
| **Kafka Ingestion Spike (New Year's Eve 3x)** | Telemetry consumer lag climbs; watermarks stall. | **Load Shedding by Event Priority** at Telemetry Edge Gateway: drop low-signal `RIDER_EYEBALL` events stochastically (e.g., 50% sampling with 2x weight adjustment) while preserving 100% of `TRIP_REQUEST` and `DRIVER_PING` events. |
| **Clock Skew / Malicious Client Timestamps** | Future timestamps advance watermarks and drop all real traffic. | Clamp client `event_time_ms` to `[ingest_time - 30s, ingest_time + 2s]` at Edge Gateway; never trust raw device clocks for watermark generation. |

### Resiliency & Day-2 Safety Patterns
- **Bulkhead Isolation (Quotes vs. Heatmaps):** Driver heatmap polling (`GET /heatmap`) runs on a separate stateless pool reading pre-materialized city blobs from Redis/CDN so a driver app reconnect storm can never starve rider upfront quote checkout latency.
- **Shadow / Canary Flink Pipelines:** Every new elasticity curve or smoothing kernel runs in **Shadow Mode** consuming the exact same production Kafka stream into `surge_shadow:{city}:{h3}`, emitting counterfactual logs to ClickHouse for offline comparison before live rollout.
- **Deterministic Replay for Regulatory Audits:** Because every input Kafka topic is retained for 7 days and every published multiplier + policy epoch is logged to S3 Iceberg, engineers can replay any disputed surge incident (e.g., "Why was downtown Chicago `2.4x` at 17:15?") down to the exact rider/driver counts and active rules.

### Observability & Security
- **Golden SLIs & P0 Alerts:**
  - *Freshness:* `pricing_watermark_lag_seconds` (alert > 25s), `redis_multiplier_age_p99` (alert > 40s), `% quotes served via HISTORICAL_FALLBACK` (page > 2%).
  - *Marketplace Health:* Quote-to-request conversion rate segmented by multiplier bucket, spatial gradient delta between adjacent H3 cells (alerts if cliff > `0.6x` across non-barrier neighbors), and oscillation index (sign flips per 10 min).
  - *Safety (P0 Page):* Kill-switch propagation latency (`p99 < 500ms`), JTI replay rejection spikes (fraud signal), and cap violation count (must strictly equal `0`).
- **Security & Privacy:** Telemetry streams use rotating pseudonymous session/actor hashes (`HMAC(actor_id, daily_salt)`) inside Flink—no raw names, emails, or payment details ever enter the pricing streaming pipeline. Signing keys (`kid`) live in cloud KMS/Vault with automated weekly rotation and 10-minute dual-key overlap so active 3-minute quote tokens never fail verification mid-rotation.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How does this architecture generalize from Uber ride-hailing to Walmart / Amazon instant delivery or dynamic e-commerce pricing?**
> Only the **supply/demand signal definitions and spatial key** change—the streaming engine is identical. For Amazon/Walmart sub-hour delivery, replace `h3_res8` with `fulfillment_store_id:delivery_zone_h3`, replace driver GPS pings with **remaining picker + courier slot capacity**, and replace rider eyeballs with **cart checkout views + active orders**. The exact same 5-minute sliding window, actor deduplication (preventing a shopper refreshing checkout from spiking delivery fees), EWMA damping, and signed checkout price-lock token apply directly.

**Q2: How do you prevent coordinated driver cartels at an airport from logging off simultaneously to manufacture a fake `3.0x` surge?**
> Detect **unnatural supply-drop velocity** inside Flink: if 80 idle drivers inside an airport queue geofence suddenly toggle `OFFLINE` within 60 seconds without matching trip dispatches, flag an **artificial supply shock**. Hold the effective supply denominator at a **smoothed supply floor** (decaying slowly over 10–15 minutes rather than dropping instantaneously), require sustained organic demand elevation before ramping multiplier, and feed the correlated device cohort to the Trust & Safety anti-collusion pipeline.

**Q3: How do you A/B test a new surge pricing algorithm when riders and drivers in the same hexagon interact (network interference / SUTVA violation)?**
> Never randomize by `rider_id` inside the same zone—if Treatment riders pay `2.2x` and Control riders pay `1.5x`, Control riders grab all the drivers and bias Treatment metrics. Instead, use **Switchback Experiments** (alternate Algorithm A vs. Algorithm B across the entire city in 30–60 minute time blocks, discarding a 5-minute washout period at each boundary) or **Clustered Geo-Experiments** across matched synthetic-control cities.

**Q4: Why H3 Resolution 8 (~0.74 km²) globally? Isn't that too coarse for Manhattan and too tiny for rural suburbs?**
> Yes—fixed resolution has density variance, which is why **multi-ring smoothing + Bayesian priors** are essential. Res-8 (~461m edge) hits the sweet spot for urban dispatch (~2–4 minute drive radius) while keeping global state compact (10M cells = 1.6 GB). In sparse suburbs, the ring-2 kernel (~1.5 km radius) and Bayesian prior naturally pool enough signal to prevent noise; in hyper-dense cores like Manhattan or Tokyo, you can optionally run a **hierarchical H3 Res-9 overlay** for high-density metro geofences while keeping Res-8 everywhere else via H3's exact parent-child indexing.

**Q5: What happens to in-flight signed quote tokens if an Emergency Kill Switch is flipped to `1.0x` 30 seconds after a rider received a `2.8x` quote?**
> On `quotes:redeem`, the Pricing API **always** evaluates the live L1 Policy Cache against the token's locked multiplier and applies **rider-favorable clamping**: `final_multiplier = min(token.multiplier, active_kill_switch_cap)`. The rider automatically gets charged the lower `1.0x` emergency fare (avoiding legal/PR disaster), while during normal non-emergency surges the token protects them from upward spikes.

**Q6: How do you handle multi-region active-active failover if `us-east-1` goes dark while NYC riders are booking rides?**
> Partition streaming compute **by city/region** (NYC normally runs in `us-east-1`, with a warm standby Flink pipeline in `us-west-2` consuming replicated Kafka topics via MirrorMaker 2 or running directly off the pre-populated **Historical Time-of-Week Baseline** in `us-west-2` Redis). During a sudden `us-east-1` outage, GeoDNS routes NYC quote traffic to `us-west-2` Pricing APIs, which serve immediately from historical baselines (`< 20ms`, zero errors) for ~30–60 seconds while the standby Flink job warms its 5-minute window from live rerouted telemetry.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Split** | Async **Streaming Plane** (Kafka + Flink) -> **Hot Serving Plane** (Redis + L1 RAM `< 20ms`) + Out-of-Band **Policy Control Plane** (`< 500ms` kill switch). |
| **Spatial Index & Scale** | **H3 Resolution-8** (`city_id:h3_res8`); ~533K avg / 1.5M peak EPS across 10M populated hexagons (`~1.6 GB` live Redis RAM). |
| **Sliding Window & Dedup** | **5-min window / 15s hop** via **20-pane ring buffer** in Flink RocksDB; 10s event-time watermarks; `MAX(weight)` per `actor_id` kills rider refresh spam. |
| **Smoothing & Stability** | **Barrier-aware k-ring Gaussian kernel** on counts (not multipliers) + Bayesian prior + **EWMA damping**, asymmetric slew caps, and `0.08x` hysteresis deadband. |
| **Price-Lock Quotes** | Stateless **HMAC-SHA256 signed tokens** (180s TTL, zero write load at 450K QPS) + **Redis `SETNX` JTI set** only on ~15% redemptions + `150m` pickup drift check. |
| **Safety & Fallback** | Precedence ladder in Pricing API RAM: `Kill Switch` > `Reg Cap` > `Live Flink (<=45s)` > `Smooth Blend to Time-of-Week Baseline` > `1.0x Safe Floor`. |
| **Hot-Cell Skew** | **Two-stage deterministic actor-salted aggregation** (`city:h3:hash(actor_id)%S`) preserves exact rider dedup while spreading 50K EPS stadium exits across `S` tasks. |
| **Experimentation & Audit** | **Switchback A/B tests** (avoid SUTVA interference); Shadow Flink pipelines; immutable **ClickHouse + S3 Iceberg** audit logs for regulatory replay. |
