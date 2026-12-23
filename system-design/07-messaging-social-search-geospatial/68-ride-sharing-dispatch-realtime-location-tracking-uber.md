# Design a Ride-Sharing Dispatch & Real-Time Location Tracking Service (like Uber)

> **Target Context:** Geospatial & Real-Time Matching (Uber, Google, Amazon, Meta)

---

## 1. Problem Overview & Core Architectural Tension

A Ride-Sharing Dispatch & Real-Time Location Tracking Service connects millions of moving drivers and riders in the physical world with sub-second geospatial precision. It must continuously ingest high-frequency GPS telemetry from every online vehicle, snap noisy coordinates onto a live road network, compute realistic road-travel ETAs, solve a continuously shifting two-sided marketplace matching problem, and coordinate an irreversible physical handoff—all while streaming live vehicle positions to rider maps and surviving entire data-center outages without stranding active trips.

Three core architectural tensions make this system uniquely hard at scale:

1. **Write-Heavy Ephemeral Location Streams vs. Low-Latency Spatial Queries:** Millions of drivers emit GPS coordinates every few seconds, generating over a million location mutations per second. Traditional disk-backed spatial databases (e.g., PostGIS R-trees) choke on index churn and lock contention, yet dispatch and nearby-car map queries require sub-50ms spatial lookups over fresh positions.
2. **Instant Greedy Matching vs. Global Marketplace Efficiency:** Matching each rider the instant they tap "Request" to the single nearest driver feels fast locally, but degrades global wait times and creates cascading deadhead miles. Holding requests briefly to optimize globally over a real road network slashes city-wide ETAs—at the cost of carefully bounded matching latency.
3. **Zero Double-Dispatch Consistency vs. Sub-Second Availability & Regional Failover:** Two riders must *never* be confirmed with the same driver simultaneously, and an offer accepted at millisecond `14,990` must reconcile cleanly against a 15-second timeout or rider cancellation. Yet synchronous cross-region consensus adds unacceptable latency and fragility when an entire regional cell fails mid-ride.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Real-Time Driver Location Ingestion:** Online drivers stream GPS coordinates (`lat`, `lng`, `heading`, `speed`, `accuracy`) every ~4 seconds; stale or disconnected drivers automatically drop out of dispatchable supply.
2. **Pre-Booking Nearby Cars & Upfront ETA/Fare Quote:** Riders opening the app view nearby available vehicles smoothly animated on the map and receive an upfront ETA and price estimate (incorporating real-time surge multipliers) before requesting.
3. **Global Batched Ride Matching & Offer Dispatch:** Match requesting riders to optimal available drivers using road-network ETAs, lock the chosen driver exclusively, push a time-bounded ride offer (15s timeout), and cascade cleanly on decline or expiry.
4. **End-to-End Trip Lifecycle Management:** Coordinate strictly ordered state transitions (`REQUESTED -> OFFERED -> ACCEPTED -> ARRIVING -> IN_PROGRESS -> COMPLETED | CANCELED`) with idempotent accept/cancel semantics.
5. **Live On-Trip Tracking:** Stream the assigned driver's real-time snapped road position and continuously updated ETA to the matched rider until drop-off.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **5M active online drivers** (~1.25M GPS writes/sec), **30M trips/day** (~2,000 peak requests/sec), partitioned across ~1,000 cities. |
| **Correctness (Matching)** | **Zero double-dispatches** (a driver holds at most one active offer or trip at any instant); strict monotonic trip state transitions. |
| **Consistency Model** | **Strong consistency (atomic leases + CAS)** for driver locking and trip state; **eventual consistency (2–4s)** for rider nearby-car displays and surge heatmaps. |
| **Latency** | GPS ingestion ACK: `< 50ms` p99; Nearby cars query: `< 100ms` p99; Match & first driver offer: `< 3–5s` p95 (includes 2–3s batch window). |
| **Availability & Failover** | **99.99%** dispatch availability per city; **Active-Active multi-region failover** with `< 15s` RTO and zero stranded active trips. |
| **Durability & Privacy** | Ephemeral in-memory live positions (auto-evicted in 15–20s); durable encrypted trip records + compressed GPS breadcrumbs for safety/billing disputes. |

### Out of Scope
- Payment card acquiring, driver weekly payout ledgers, and tax withholding (handled by an asynchronous Payments & Ledger subsystem after `COMPLETED`).
- Turn-by-turn voice navigation tile rendering and map base-layer cartography authoring (we consume compiled road-graph routing tiles).
- Driver onboarding, background checks, and support ticketing workflows.

---

## 3. Back-of-the-Envelope Estimations

Assume global **Uber-class** peak scale: **5M active online drivers** pinging GPS every **4 seconds**, **10M concurrent riders** viewing the app or on active trips, and **30M trips/day** distributed across ~1,000 cities (with top mega-cities like NYC, London, or São Paulo holding up to **5% of global load** = **250K active drivers**).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Global GPS Write QPS** | 5M active drivers / 4s interval | **1.25M writes/sec** |
| **Mega-City Cell GPS QPS** | 250K drivers (5% peak city) / 4s | **62.5K writes/sec / city** |
| **Ride Request QPS** | 30M trips/day (~350 avg; ~6x rush-hour peak) | **~2,000 req/s global (~150/s mega-city)** |
| **Location Read / Fan-Out** | ~1.2M active trips + ~800K nearby-car map refreshes/s | **~2.0M reads/sec** |
| **Location Ingress Bandwidth** | 1.25M writes/s × 120 B Protobuf packet | **~150 MB/s (~1.2 Gbps)** |
| **Hot Supply Index RAM** | 5M drivers × 250 B record × 4x index overhead | **~5 GB globally (~250 MB/mega-city)** |
| **Road Graph + CH RAM** | Mega-city (~1M nodes, 2.5M edges + live speeds) | **~1.5 GB RAM / city routing worker** |
| **Trip Metadata Storage** | 30M trips/day × 2 KB × 365d × 5 yrs | **~60 GB/day (~110 TB / 5 yr)** |
| **Historical GPS Archive** | ~54B pts/day × 12 B (Delta+Parquet compressed) | **~650 GB/day (~1.2 PB / 5 yr)** |

### Architectural Implications
- **We Shard for CPU, Matching Locality & Blast Radius—Not RAM:** The entire planet's live driver working set is only **~5 GB**, and a mega-city fits in **~250 MB**. Sharding purely by `city_id` (geo-partitioned cells) keeps each city's write rate (<= 62.5K/s) comfortably in memory on a small ring of stateful nodes, eliminates cross-city network hops during matching, and isolates outages to a single metro.
- **No Disk-Backed Spatial DB on the Live Location Path:** Writing 1.25M row updates/sec to Postgres/PostGIS or Cassandra would explode write amplification and compaction lag. Live positions belong in an **in-memory sharded spatial store** with TTL auto-eviction, while raw coordinates stream asynchronously through Kafka to cold object storage for safety/audit history.
- **In-Memory Road Graph Makes Real ETA Matrices Feasible:** Because an entire mega-city road graph with live edge speeds fits in **~1.5 GB RAM**, stateless city-scoped Routing/ETA workers can evaluate a 50×50 road-network ETA matrix in `< 15ms`—making global bipartite optimization practical inside a 2–5s batch window.

---

## 4. Core Entities & Data Model

The data architecture splits cleanly between **ephemeral spatial state** (high-churn, rebuilt in 4 seconds from mobile GPS pings) and **transactional trip/offer state** (strongly consistent, strictly versioned).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Live Driver Supply & H3 Index** | **In-Memory Sharded Go/Rust State Service (or Redis Cluster)** per `city_id` | Sub-millisecond 62.5K/s per-city writes, zero disk I/O, native O(1) H3 cell hash maps, built-in 15–20s TTL eviction of stale drivers. |
| **Driver Offer Lease Locks** | **Redis (Single-City Shard w/ Lua CAS) or Raft-backed KV** | Atomic `SET NX PX` with monotonic fencing tokens guarantees at most one active offer per driver in `< 2ms`. |
| **Trips & Offer Audit History** | **City-Sharded PostgreSQL / CockroachDB (Multi-AZ Sync)** | ACID state machine transitions via `WHERE version = $expected`, unique `idempotency_key` constraints, strong relational integrity. |
| **Road Network & Traffic Speeds** | **In-Memory Contraction Hierarchies (C++/Rust) + Kafka Traffic Stream** | Sub-millisecond shortest-path / many-to-many ETA matrix queries over live edge weights updated every 30s. |
| **Historical GPS Breadcrumbs** | **Kafka -> Apache Flink -> S3 Iceberg / Parquet (ClickHouse for recent 30d)** | Handles 1.25M pts/s append-only ingestion cheaply for trip receipts, safety investigations, and ML ETA training. |

### Concrete Schema Outline

```sql
-- 1. Trips (City-sharded OLTP DB, strict optimistic version locking)
CREATE TABLE trips (
  city_id             INT          NOT NULL, -- Shard Key (geo-cell affinity)
  trip_id             UUID         NOT NULL,
  rider_id            UUID         NOT NULL,
  driver_id           UUID,                  -- NULL until ACCEPTED
  status              VARCHAR(24)  NOT NULL, -- REQUESTED|OFFERED|ACCEPTED|
                                             -- ARRIVING|IN_PROGRESS|COMPLETED|CANCELED
  pickup_lat          DOUBLE PRECISION NOT NULL,
  pickup_lng          DOUBLE PRECISION NOT NULL,
  pickup_h3_res9      BIGINT       NOT NULL, -- Precomputed H3 cell for matching
  dropoff_lat         DOUBLE PRECISION NOT NULL,
  dropoff_lng         DOUBLE PRECISION NOT NULL,
  vehicle_tier        VARCHAR(20)  NOT NULL, -- UBERX | XL | BLACK
  quoted_fare_minor   BIGINT       NOT NULL, -- Integer minor units (cents)
  currency_code       CHAR(3)      NOT NULL,
  surge_multiplier    NUMERIC(4,2) NOT NULL DEFAULT 1.00,
  idempotency_key     VARCHAR(128) NOT NULL, -- Prevents duplicate rider taps
  state_version       BIGINT       NOT NULL DEFAULT 1, -- Monotonic CAS fence
  created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (city_id, trip_id),
  UNIQUE (city_id, rider_id, idempotency_key)
);
CREATE INDEX idx_trips_active_rider ON trips (city_id, rider_id)
  WHERE status NOT IN ('COMPLETED', 'CANCELED');

-- 2. Dispatch Offers (Immutable audit + timeout/cascade tracking)
CREATE TABLE dispatch_offers (
  city_id          INT          NOT NULL,
  offer_id         UUID         NOT NULL,
  trip_id          UUID         NOT NULL,
  driver_id        UUID         NOT NULL,
  attempt_seq      SMALLINT     NOT NULL, -- 1, 2, 3... cascade order
  lease_epoch      BIGINT       NOT NULL, -- Fencing token from lock store
  status           VARCHAR(20)  NOT NULL, -- PENDING|ACCEPTED|DECLINED|EXPIRED|CANCELED
  eta_pickup_sec   INT          NOT NULL,
  expires_at       TIMESTAMPTZ  NOT NULL, -- created_at + 15s
  responded_at     TIMESTAMPTZ,
  PRIMARY KEY (city_id, offer_id),
  UNIQUE (city_id, trip_id, driver_id)    -- Never re-offer same rejected driver
);
```

```text
In-Memory Supply Store (Per City Cell, Sharded by H3 Res-7 Parent Cell):
  driver_state[driver_id] -> {
    lat, lng, snapped_edge_id, edge_offset_m, heading_deg, speed_mps,
    h3_res9: uint64,          // ~0.1 km^2 fine dispatch cell
    status:  AVAILABLE|OFFERED|ON_TRIP,
    tier:    UBERX|XL|BLACK,
    updated_at_ms: int64,     // Evicted if NOW() - updated_at > 15_000ms
    lease_epoch:   int64      // Monotonic fence for active offer/trip
  }
  h3_cell_drivers[h3_res9][tier] -> HashSet<driver_id>  // O(1) move/lookup
```

> **Why `h3_cell_drivers` is sharded by H3 Res-7 parent:** A Resolution-9 hexagon is ~174m across (~0.1 km²), while a Resolution-7 parent covers ~5.16 km² (~49 child Res-9 cells). Sharding in-memory supply workers by Res-7 parent guarantees that most nearby-car queries and local k-ring expansions stay on 1–2 memory nodes instead of fanning out to the entire city.

---

## 5. API & System Interface Contract

Mobile clients maintain persistent **gRPC / QUIC (HTTP/3)** or **WebSocket** connections to the nearest regional Edge Gateway to avoid repeated TLS handshakes on flaky cellular networks. All mutating REST/gRPC calls require a JWT auth token and an `Idempotency-Key`.

### 1. Driver GPS Location Stream (Persistent gRPC / QUIC Bi-Directional)
```json
// Client -> Server (every 4s, compact Protobuf on wire)
{
  "driver_id": "drv_88412",
  "city_id": 101,
  "seq_no": 49102,
  "timestamp_ms": 1797871204000,
  "points": [
    { "lat": 37.77492, "lng": -122.41941, "speed_mps": 11.4, "heading": 87, "acc_m": 6.0 }
  ],
  "active_trip_snapshot": { "trip_id": "trp_551", "state_version": 4, "sig": "hmac_9a..." }
}
```
*Sending the last 2–3 buffered GPS points (short sliding window) lets the server's Map-Matcher resolve road direction cleanly even if one cellular packet drops; attaching the compact `active_trip_snapshot` enables zero-loss failover recovery (Deep Dive 4).*

### 2. Request a Ride (Idempotent REST / gRPC)
```http
POST /v1/trips
Idempotency-Key: req_rdr204_7c8f1a
Authorization: Bearer <rider_jwt>
```
**Request:**
```json
{
  "rider_id": "rdr_204",
  "city_id": 101,
  "pickup": { "lat": 37.7751, "lng": -122.4180 },
  "dropoff": { "lat": 37.7897, "lng": -122.3972 },
  "vehicle_tier": "UBERX",
  "quote_token": "qt_eyJwcmljZSI6MTg1MCwic3VyZ2UiOjEuMjUsImV4cCI6MTc5Nzg3MTUwMH0"
}
```
**Response (`202 Accepted`):**
```json
{
  "trip_id": "trp_99201",
  "status": "REQUESTED",
  "state_version": 1,
  "stream_channel": "wss://edge-us-west.ride.io/v1/trips/trp_99201/stream"
}
```

### 3. Driver Offer Response (Accept / Decline with Fencing Token)
```http
POST /v1/offers/{offer_id}/respond
Idempotency-Key: off_resp_88412_99201
```
**Request:**
```json
{
  "driver_id": "drv_88412",
  "action": "ACCEPT",
  "lease_epoch": 17,
  "client_timestamp_ms": 1797871216200
}
```
**Response (`200 OK` on win, or `409 Conflict` if offer already expired/canceled):**
```json
{
  "trip_id": "trp_99201",
  "status": "ACCEPTED",
  "state_version": 3,
  "trip_snapshot_sig": "hmac_f28b9c..."
}
```

### 4. Real-Time Rider Tracking & Nearby Cars Subscription (WebSocket / SSE)
```json
// Server -> Rider Push (every 2-4s on trip, or 4-5s pre-booking)
{
  "type": "DRIVER_LOCATION",
  "trip_id": "trp_99201",
  "snapped_lat": 37.7758,
  "snapped_lng": -122.4162,
  "heading": 265,
  "eta_sec": 145,
  "route_polyline_delta": "u~feF~...",
  "state_version": 3
}
```

### 5. Cancel Trip (Idempotent for Both Rider and Driver)
```http
POST /v1/trips/{trip_id}/cancel
Idempotency-Key: cancel_trp_99201_rdr204
```
*Includes `expected_state_version` (optional) and `reason_code`; returns final trip state + cancellation fee determination idempotently on retries.*

---

## 6. High-Level Design (HLD) — Working Baseline

Every metro area runs inside a self-contained **City Cell** (deployed Active-Active across at least two regional data centers). The Edge Gateway terminates persistent mobile connections and routes traffic directly to the home City Cell by `city_id`.

```text
+-------------------+                         +-------------------+
|   Driver App      |                         |    Rider App      |
| (GPS 4s + Offers) |                         | (Request + Map)   |
+---------+---------+                         +---------+---------+
          | QUIC/gRPC                                   | HTTPS/WSS
          v                                             v
+-----------------------------------------------------------------+
|          Geo-DNS / Anycast Edge Gateway (TLS, Auth, Routing)    |
+-------------------+---------------------------+-----------------+
                    |                           |
     (1.25M/s GPS)  v                           v  (Trips / Map)
+-------------------+-------+       +-----------+-----------------+
| Location Ingestion &      |       | Trip Service (State Machine)|
| Map-Matcher (HMM Snap)    |       | + City-Sharded Trip DB      |
+------+-------------+------+       +-----+-----------------+-----+
       |             |                    |                 ^
       | (Async)     | (Live Update)      | (Enqueue)       | (CAS)
       v             v                    v                 |
+------+------+ +----+--------------+ +---+-----------------+-----+
| Kafka Bus   | | In-Memory Supply  | | Batched Dispatch Engine   |
| (Telemetry, | | Store (H3 Index + |<+ (2-5s Window + Hungarian) |
|  Surge, ML) | | 15s TTL Eviction) | +---+--------+--------+-----+
+------+------+ +---------+---------+     |        |        |
       |                  |               |        |        |
       v                  v               v        v        v
+------+------+ +---------+---------+ +---+----+ +-+------+ +-----+
| ClickHouse/ | | Live Traffic &    | | ETA    | | Driver | |Push/|
| S3 Iceberg  | | Surge Pricing Svc | | Matrix | | Lock   | |WSS  |
| (Cold Log)  | | (H3 Heatmaps)     | | (CH)   | | (Lease)| |Hub  |
+-------------+ +-------------------+ +--------+ +--------+ +-----+
```

### Write Path Walkthrough (Location Ingestion & Ride Dispatch)
1. **Location Ingestion:** The Driver App sends a GPS packet every 4s over QUIC to the **Location Ingestion & Map-Matcher**. The Map-Matcher snaps noisy coordinates to the nearest valid directed road edge, updates the driver's H3 Res-9 bucket and TTL in the **In-Memory Supply Store**, and publishes the raw point asynchronously to **Kafka** (feeding live traffic speeds, H3 surge pricing, and S3 telemetry archives).
2. **Ride Request:** The Rider taps "Request Ride." The **Trip Service** validates the upfront quote token, inserts a `REQUESTED` trip row in the **City-Sharded Trip DB** (enforcing `idempotency_key`), and enqueues the request into the city's **Batched Dispatch Engine**.
3. **Global Match & Offer Lock:** Every 2–5 seconds, the Dispatch Engine harvests nearby `AVAILABLE` drivers from the **In-Memory Supply Store** (H3 k-ring), queries the **ETA Matrix Service** for true road-network ETAs, runs a **Min-Cost Bipartite Matcher**, and acquires an atomic **Driver Lease Lock** (15s offer + 3s server buffer) for each winner.
4. **Offer Push & Confirmation:** The **Push/WSS Hub** sends the offer to the Driver App with a 15-second countdown. On driver accept, the Trip Service validates the lease fencing token, transitions the trip to `ACCEPTED` via optimistic CAS, marks the driver `ON_TRIP` in the Supply Store, and notifies the Rider App. On decline or 15s timeout, the lock releases and the trip cascades to the next candidate or re-enters the next batch window.

### Read Path Walkthrough (Nearby Cars & Active Trip Tracking)
1. **Pre-Booking Map View:** When a Rider opens the app, the Edge Gateway queries the city's **In-Memory Supply Store** for `AVAILABLE` drivers inside the rider's H3 Res-9 cell plus its 1-ring/2-ring neighbors (7 to 19 hexagons). It returns up to 10 snapped driver vectors (interpolated smoothly on the client) plus the cell's cached surge multiplier in `< 50ms`.
2. **Live On-Trip Tracking:** Once matched, the Rider App subscribes via the **Push/WSS Hub** to a lightweight pub/sub channel keyed by `trip_id`. Every time the assigned driver's 4s GPS ping clears the Map-Matcher, the Location service publishes the snapped coordinate directly to that `trip_id` channel for `< 200ms` end-to-end map updates without ever touching the Trip DB.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks tidy on paper, yet four brutal physical-world constraints break naive implementations at 1.25M GPS writes/sec. Let's engineer through each bottleneck in detail.

---

### Deep Dive 1: High-Frequency Geospatial Indexing (H3 Hexagons, Map-Matching & TTL Eviction)

#### The Bottleneck & Failure Scenario
Three spatial failure modes cripple naive geospatial tracking systems:
1. **Index Churn & Boundary Distortion:** Updating a balanced tree (QuadTree/R-Tree) 62,500 times/sec per city triggers constant splits, merges, and lock contention. Conversely, square grid indexes (Geohash, S2) suffer from **non-uniform neighbor distances**—diagonal neighbors are `√2 ≈ 1.414x` farther away than edge neighbors—and Geohash has severe longitudinal distortion near the poles plus awkward base-32 prefix jumps across prime meridians.
2. **GPS Multipath & Overpass Mis-Indexing:** In Manhattan or Tokyo "urban canyons," raw GPS drifts 15–40 meters. A driver cruising northbound on an elevated highway directly above a local street appears "20 meters from the rider," triggering a match that actually requires a 12-minute highway exit and loop-back.
3. **Ghost Drivers:** Drivers lose signal in underground garages or force-kill the app without sending a `GO_OFFLINE` event. Dispatching offers to dead drivers wastes 15 seconds per timeout cascade and ruins rider conversion.

#### Trade-Off Matrix (Geospatial Indexing)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dynamic QuadTree** | Adapts leaf size to driver density automatically. | High lock contention under 1.25M writes/s (tree rebalancing); poor cache locality; awkward serialization across shards. | Static POIs (restaurants, stores) with rare writes. |
| **B. Geohash** | Simple prefix string; built into Redis `GEO` (52-bit sorted set). | Non-uniform neighbor distances (`1.41x` diagonal); severe shape distortion at high latitudes; edge-case prefix jumps require 8-neighbor math. | Simple radius queries at modest write scale. |
| **C. Google S2** | Spherical cube projection (low distortion); exact hierarchical containment; `uint64` IDs. | Squares still have 2 neighbor types (4 edge + 4 diagonal corners), complicating smooth radius/surge smoothing. | Polygon containment, geofencing (airports, city borders). |
| **D. Uber H3 (Hexagonal Hierarchical Index)** | **All 6 neighbors are equidistant**; smooth circular k-ring approximation; compact `uint64` cell IDs; ideal for both dispatch search & spatial surge smoothing. | Child hexagons don't tile parent hexagons with 100% geometric exactness (small ~7% aperture-7 edge overlap). | **Chosen Approach** (Real-time dispatch & surge heatmaps). |

#### Concrete Mechanics
1. **H3 Resolution Strategy & O(1) Cell Moves:** We index drivers at **H3 Resolution 9** (~174m edge, ~0.1 km² area) for fine-grained dispatch and **Resolution 7** (~1.22 km edge, ~5.16 km²) for shard routing and macro surge pricing. Because H3 mapping is a pure CPU calculation (`latLngToCell(lat, lng, 9)` takes `< 2 microseconds`), a driver moving within the same hexagon updates only their in-memory coordinate struct (`O(1)`). Only when `new_h3 != old_h3` do we execute two O(1) hash-set mutations (`delete old`, `insert new`)—zero tree rebalancing ever!
2. **Expanding k-Ring Candidate Search:** Starting from the rider's H3 Res-9 cell, we read `k=0` (1 hex), then `k=1` (7 hexes, ~500m radius), then `k=2` (19 hexes, ~900m radius), up to `k=4` until we collect ~50 `AVAILABLE` drivers. Because every hex step has uniform center-to-center distance, search rings approximate true circles cleanly:

```text
         ___                 H3 Uniform Neighbors:
     ___/ 1 \___             - Center cell (0) has 6 equidistant neighbors
    / 1 \___/ 1 \            - k=1 ring = 7 cells   (~0.7 km^2)
    \___/ 0 \___/            - k=2 ring = 19 cells  (~1.9 km^2)
    / 1 \___/ 1 \            - Zero diagonal distortion (unlike squares)
    \___/ 1 \___/
        \___/                Raw GPS -> HMM Map-Matcher -> Road Edge Snap:
                             [GPS (noisy)] --Kalman+Viterbi--> [Edge #402 N]
```

3. **Real-Time Map-Matching (HMM + Viterbi):** Before indexing, the Location Ingestion worker runs a lightweight **Hidden Markov Model (Viterbi)** over the driver's last 3–5 GPS samples against the local road graph. It weights emission probability (distance from candidate road edge) and transition probability (heading alignment + legal turn continuity), snapping the vehicle onto a specific **directed road edge (`snapped_edge_id`, `offset_m`)**. Elevated highway vs. surface street ambiguity vanishes because transition history knows the car entered via the highway on-ramp.
4. **TTL Auto-Eviction of Stale Drivers:** Every driver entry carries `updated_at_ms`. A lightweight lock-free timing wheel sweeps buckets every second and evicts any driver silent for **> 15 seconds** (3–4 missed heartbeats), immediately removing ghost supply from the H3 index before dispatch can waste an offer on them.

---

### Deep Dive 2: Batched Global Dispatch Optimization & Road-Network ETA Matrix

#### The Bottleneck & Failure Scenario
Two classic traps destroy marketplace efficiency in ride-sharing:
1. **Greedy First-Come-First-Served Matching:** Suppose Rider A requests at `t = 0.0s` and Rider B requests at `t = 1.5s`. Under greedy matching, Rider A immediately grabs Driver 1 (2 min away), leaving Rider B stuck with Driver 2 (10 min away)—total wait = **12 min**. Had the dispatcher waited just 2 seconds to evaluate both riders together, Rider A gets Driver 2 (3 min) and Rider B gets Driver 1 (3 min)—total wait = **6 min** (50% faster globally!).
2. **Straight-Line Haversine Distance Fallacy:** Two points 200m apart across the East River in NYC or separated by a highway median look "closest" by Euclidean/Haversine distance, yet require a 14-minute detour in real traffic.

```text
Greedy Match (t=0s, then t=1.5s):       Batched Match (2-5s window):
  R1 --(2m)--> D1                         R1 --(3m)--> D2
  R2 --(10m)-> D2                         R2 --(3m)--> D1
  Total ETA = 12 min (Suboptimal!)        Total ETA = 6 min (Global Min!)
```

#### Trade-Off Matrix (Dispatch Matching Strategy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Greedy Nearest (Haversine)** | Sub-10ms match decision; trivial code. | Terrible ETAs across rivers/one-ways; high global wait times and driver deadhead miles. | Toy demos only. |
| **B. Greedy Nearest (Road-Network ETA)** | Accurate individual pickup ETA; instant dispatch. | Locally optimal, globally wasteful; starves riders in busy corridors during bursts. | Very sparse suburbs (1 rider / min). |
| **C. Batched Bipartite Optimization (2–5s Window + Road ETA Matrix)** | Cuts city-wide average ETA & deadhead driving by **15–25%**; handles multi-objective weights (wait aging, driver earnings, airport queues). | Adds 2–5s intentional batching delay before first offer; requires fast N×M ETA matrix computation. | **Chosen Approach** (Dense urban markets, auto-shortens window in sparse zones). |

#### Concrete Mechanics
1. **Two-Stage Spatial Filtering + Road-Network ETA Matrix:**
   Computing exact road ETAs from every open rider to every driver in NYC (`500 × 20,000 = 10M` pairs) is impossible in 2 seconds. Instead, we run a 2-stage funnel inside each city dispatch partition:
   - **Stage 1 (Candidate Harvest, `< 5ms`):** For each rider in the 2–5s batch window, fetch the top `K = 30` `AVAILABLE` drivers via H3 k-ring expansion from the In-Memory Supply Store. Union all candidate drivers across riders in the geographic cluster to form a bounded bipartite graph (`~50 riders × ~150 drivers`).
   - **Stage 2 (Many-to-Many Road ETA Matrix, `< 15ms`):** Query the in-memory **Routing/ETA Service** using **Contraction Hierarchies (CH) / Customizable Route Planning (CRP)** over the snapped directed road edges (`driver.snapped_edge_id -> rider.pickup_edge_id`). Edge travel times reflect live speeds aggregated from our 1.25M/s GPS stream every 30s, refined by a lightweight **ML Residual Model** (accounting for traffic lights, left turns, and pickup drop-off friction).
2. **Global Optimization Solver (Hungarian / Jonker-Volgenant):**
   Build an edge cost matrix `Cost(rider_i, driver_j)` combining road ETA with marketplace fairness:
   - `Cost(i, j) = ETA_sec(i, j) - alpha * rider_wait_age_sec(i) + beta * cancellation_risk(i, j)`
   - The aging term `-alpha * rider_wait_age_sec` prevents starvation (a rider waiting 45 seconds in an awkward alley gets priority over a fresh 2-second request).
   - Run the **Jonker-Volgenant (`O(N³)` LAPJV)** variant of the Hungarian Algorithm (or Min-Cost Max-Flow) on the pruned bipartite matrix. For `N = 100`, LAPJV finishes in **`< 3ms`** in C++/Rust!
3. **Adaptive Batch Window:** In dense downtowns (high arrival rate), use a **3–5s window** to maximize bipartite match quality; in sparse late-night suburbs where only 1 rider requests per minute, short-circuit immediately (`<= 1s`) so riders don't wait pointlessly when no batching synergy exists.

---

### Deep Dive 3: Exactly-Once Driver Offer Locking, 15s Timeout Cascades & Trip State Machine

#### The Bottleneck & Failure Scenario
Once the Hungarian solver assigns Driver D to Rider R, reality gets messy:
1. **Double-Dispatch Across Overlapping Batches:** Two adjacent H3 dispatch partitions (or an immediate retry cascade and a fresh batch) both read Driver D as `AVAILABLE` at `t = 100ms` and attempt to offer Driver D to two different riders simultaneously.
2. **The 14.9-Second Accept vs. Timeout/Cancel Race:** The driver receives a 15-second offer countdown. At `t = 14.9s`, the driver taps **ACCEPT** on a lagging 3G network. At `t = 15.0s`, the server's timeout worker fires and begins cascading Rider R's trip to Driver D2—or Rider R taps **CANCEL** at `t = 14.95s`. Without strict fencing and atomic transitions, **both** Driver D and Driver D2 think they won the trip, or the driver drives to a canceled rider!

#### Trade-Off Matrix (Driver Locking & Coordination)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Best-Effort Push + First-Accept-Wins on Trip DB** | Simple dispatch loop. | Terrible driver UX (broadcasting same trip to 5 drivers or showing "already taken" popups); allows driver to receive 2 simultaneous popups. | Food delivery broadcast boards, not 1-to-1 Uber dispatch. |
| **B. Distributed 2PC across Supply Store, Lock & Trip DB** | Strong atomicity in theory. | High latency; blocks locks on coordinator crashes; fragile under high dispatch throughput. | Never for real-time mobile dispatch. |
| **C. Atomic Driver Lease Lock (Fencing Token) + Monotonic Trip CAS State Machine** | Zero double-offers (`< 2ms` lock); resolves accept/timeout/cancel races deterministically; clean cascade rollback. | Requires strict fencing token propagation (`offer_id`, `lease_epoch`, `state_version`). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Atomic Driver Lease Lock with Fencing Token:**
   Before pushing any offer to Driver D, the Dispatch Engine executes a single atomic Lua script on the city's Lease Lock Store (Redis shard / Raft KV):
   - Check that `driver_lock:{driver_id}` does **not** exist (and driver is not `ON_TRIP`).
   - Increment monotonic counter `epoch = INCR driver_epoch:{driver_id}`.
   - Acquire exclusive lease: `SET driver_lock:{driver_id} "{trip_id}:{offer_id}:{epoch}" NX PX 18000`.
   - Notice the **asymmetric lease buffer**: the Driver App displays a **15-second** countdown, while the server holds the lease for **18 seconds** (3s grace for in-flight cellular RTT) so a legitimate tap at `14.8s` isn't prematurely stolen by another batch!
   - If the lock fails (`nil`), Driver D was already claimed by another partition; that rider simply falls back cleanly into the next 2s batch window.
2. **Strict Monotonic Trip State Machine (Resolving Races):**
   All state transitions (`ACCEPT`, `DECLINE`, `TIMEOUT`, `RIDER_CANCEL`) hit the **City-Sharded Trip DB** in a single local ACID transaction enforcing both the **fencing token** (`offer.lease_epoch == request.lease_epoch`) and **optimistic version CAS** (`WHERE trip_id = $1 AND status = 'OFFERED' AND state_version = $expected`):

```text
  [REQUESTED] --(Acquire Lease + Push Offer)--> [OFFERED (offer_1, 15s)]
       ^                                           |       |        |
       |   (Decline / 15s Timeout -> Release Lock) |       |        |
       +-------------------------------------------+       |        |
            (Re-enter next batch; exclude driver_1)        |        |
                                                           |        |
               (Driver Accepts w/ valid lease_epoch)       |        |
                       v                                   |        |
                 [ACCEPTED] -------------------------------+--(Rider Cancel)
                       |                                            v
                       v                                       [CANCELED]
                  [ARRIVING] -> [IN_PROGRESS] -> [COMPLETED]
```

   - **Accept at 14.9s vs. Server Timeout:** Both hit the Trip DB row lock (`SELECT ... FOR UPDATE`). Whoever commits first wins! If `ACCEPT` commits first (`OFFERED -> ACCEPTED`, `state_version: 2 -> 3`), the timeout worker sees `status == ACCEPTED` and becomes a safe no-op. If `TIMEOUT` committed first (`offer_1 -> EXPIRED`, `trip -> REQUESTED`), the late `ACCEPT` fails with `409 Conflict` and the Driver App cleanly dismisses the modal ("Offer expired").
   - **Accept vs. Rider Cancel:** Identical serialization on the `trips` row. If `CANCELED` commits first, the Driver App immediately gets `409 Conflict` ("Rider canceled"). If `ACCEPTED` commits first, the rider's subsequent cancel sees `ACCEPTED`, applies cancellation-fee rules, and releases the driver's lock.
3. **Timeout Cascade & Blacklisting:** When `offer_1` declines or expires, the Dispatcher releases `driver_lock:{driver_1}` (comparing `lease_epoch` via Lua so it can never delete a newer lock!), marks `(trip_id, driver_1)` as declined (preventing ping-pong re-offers to the same driver), and immediately re-enters the trip into the next batch with boosted `rider_wait_age` priority.

---

### Deep Dive 4: Active-Active Multi-Region Failover via City-Sharded Cells & Mobile Trip Recovery

#### The Bottleneck & Failure Scenario
Suppose US-East (Region A) suffers a catastrophic fiber cut or power outage while **400,000 active trips** are mid-flight across NYC, Boston, and Miami.
- If we used **Active-Passive Cold Standby**, failing over databases and warming caches takes 10–30 minutes—stranding riders and breaking live metering.
- If we used **Synchronous Cross-Region Consensus** (Paxos/Raft spanning Virginia <-> Oregon) for every GPS write and offer lock, we add **70–100ms** of WAN RTT to every hot-path operation and stall completely during WAN partitions.

#### Trade-Off Matrix (Multi-Region Architecture)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Active-Passive (Async Replica)** | Low normal-case latency; simple writes. | High RTO (minutes); async replication lag drops recent trips/accepts during hard failover (RPO > 0). | Non-realtime back-office tools. |
| **B. Active-Active Synchronous Cross-Region DB** | Strong RPO = 0 across regions. | 70–120ms cross-continent RTT kills dispatch/lock latency; WAN partition degrades availability. | Low-QPS global financial ledgers. |
| **C. City-Sharded Active-Active Cells + Mobile-Assisted State Recovery (Uber Model)** | Sub-10ms local writes; localized blast radius; **< 15s RTO** & **near-zero RPO** even during abrupt DC loss; zero cross-region locks. | Clients must carry signed state snapshots; backup cell runs deterministic conflict-merge logic on reconnect. | **Chosen Approach** (Proven at Uber scale). |

#### Concrete Mechanics
1. **City-Sharded Active-Active Cells:** Every city has a designated **Home Region** (e.g., NYC -> `us-east`) and a warm **Backup Region** (`us-central`) with pre-loaded city road graphs, routing workers, and empty-but-ready In-Memory Supply rings. Trip DB writes replicate asynchronously (`< 500ms` lag) to the Backup Region.
2. **Ephemeral Supply Self-Heals in 4 Seconds:** Why don't we replicate the 1.25M/s In-Memory Supply Store across regions? Because **physical reality is the database!** The instant Geo-DNS / Edge health checks shift NYC traffic from `us-east` to `us-central`, every online Driver App automatically reconnects its QUIC stream to `us-central` and sends its next 4-second GPS heartbeat. Within **4 to 8 seconds**, `us-central`'s H3 Supply Index is 99%+ rebuilt fresh from live vehicles—zero cross-region location replication bandwidth needed!
3. **Mobile Clients as the Durable State Bridge (Zero Stranded Trips):**
   What about the ~500ms of async Trip DB replication lag for a trip accepted right before `us-east` died? Every time a trip transitions state (`ACCEPTED`, `IN_PROGRESS`), the Trip Service returns a compact, **HMAC-signed `TripStateSnapshot`** (`trip_id`, `rider_id`, `driver_id`, `status`, `state_version`, `pickup/dropoff`, `fare`, `hmac_sig`) cached durably on **both** the Driver and Rider mobile apps.

```text
[Normal Operation]                   [US-East Fails -> Failover < 15s]
Driver/Rider -> US-East (Home)       Driver/Rider -> US-Central (Backup)
  |-- Sync Write -> Trip DB (East)     |-- Sends HMAC TripStateSnapshot
  |-- Async CDC  -> Trip DB (Central)  |-- Sends 4s GPS -> Rebuilds H3
  +-- Returns HMAC TripStateSnapshot   +-- Verifies HMAC & merges
      cached on Mobile Devices             MAX(state_version) -> Resumes!
```

   When `us-east` dies and clients reconnect to `us-central`:
   - Clients attach their signed `TripStateSnapshot` on the first reconnect RPC.
   - `us-central` verifies the HMAC signature (preventing client tampering), compares `snapshot.state_version` against its async replica DB, and **upserts the higher version** idempotently—reconstructing in-flight trips and re-locking `ON_TRIP` drivers immediately!
   - If a Rider had `REQUESTED` a ride 2 seconds before failover (not yet matched), the client's idempotent retry re-submits `POST /v1/trips` to `us-central` and enters the next dispatch batch seamlessly.

---

### Deep Dive 5: Real-Time Rider Fan-Out & H3 Dynamic Surge Pricing

#### The Bottleneck & Failure Scenario
The 1.25M/s GPS stream drives two critical consumer-facing features beyond matching:
1. **Smooth Map Fan-Out Without Crushing Mobile Batteries:** Pushing raw 4s updates for 50 nearby cars to 10M idle riders would create 500M messages/sec of mobile fan-out.
2. **Hyper-Local Surge Pricing Without Cliff Effects:** When a concert lets out at Madison Square Garden, demand spikes 20x in two city blocks. If surge is computed over giant ZIP codes, neighborhoods 2 miles away get unfairly surged; if computed independently per tiny 174m H3 Res-9 hex, walking 10 meters across the street drops the price from `3.0x` to `1.0x` (causing rider frustration and gaming).

#### Trade-Off Matrix (Nearby-Car Fan-Out & Surge Aggregation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Push Every Nearby Car Over WSS + Raw Per-Hex Surge** | Lowest theoretical latency for map cars. | 500M+ msgs/s fan-out blows mobile battery & edge CPU; harsh 3.0x-to-1.0x price cliffs across streets. | Never at city scale. |
| **B. City-Wide / ZIP-Code Surge + Direct Supply DB Polling** | Trivial caching. | Unfairly surges calm neighborhoods miles away; DB polling collapses during stadium exits. | Early MVP (<1K users). |
| **C. Edge-Cached H3 Pull (Pre-Booking) + 1-to-1 WSS Push (On-Trip) + Spatially Smoothed H3 Flink Surge** | Caps stadium fan-out via 2s hex cache; sub-200ms on-trip tracking; smooth, game-resistant hyper-local pricing. | Adds 2–4s visual staleness pre-booking (masked cleanly via client road interpolation). | **Chosen Approach**. |

#### Concrete Mechanics
- **Decoupled Fan-Out Tiers:**
  - *Pre-Booking (Pull, 4–5s interval):* Rider apps poll the Edge Supply Cache (which caches H3 Res-9 driver lists for 2 seconds per hex), capping server load regardless of how many riders stand in the same stadium.
  - *On-Trip (1-to-1 Push):* Only the matched rider subscribes to `trip:{trip_id}` on the Push/WSS Hub. Client-side dead-reckoning animates the car smoothly along the road polyline between 4-second server updates.
- **Spatially Smoothed H3 Surge Pipeline:**
  - **Apache Flink** consumes two Kafka topics—`driver.locations` (distinct available `driver_id`s per H3 Res-8 cell) and `rider.intent` (app opens + ride requests per H3 Res-8 cell)—over a **2-minute sliding window** emitted every 30 seconds.
  - To prevent harsh price cliffs across hex borders, the Surge Engine applies **spatial Gaussian smoothing across each H3 cell's 6 equidistant neighbors** (`smoothed_ratio = 0.6 * cell + 0.4 * avg(k1_neighbors)`), maps the supply/demand ratio to a bounded surge multiplier (`1.0x–4.0x`), and caches `(h3_res8 -> multiplier)` in Redis for instant quote generation.

```text
[Kafka: driver.locations] --+--> [Flink 2m Window] --> [H3 k=1 Smoothing]
[Kafka: rider.intent]     --+    (Per H3 Res-8)        (0.6*c + 0.4*avg)
                                                              |
                                                              v
                                                  [Redis Surge Cache]
                                                  (h3_res8 -> 1.0x..4.0x)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **ETA Routing Service Spike / Outage** | Dispatch batches stall; city-wide ride requests time out. | **Graceful Degradation + Circuit Breaker:** If road-ETA latency exceeds `100ms` p99, fall back automatically to **H3-distance × historical cell-pair avg speed** (precomputed table in RAM) so matching continues smoothly with slightly noisier ETAs until routing recovers. |
| **Stadium / New Year's Eve Thundering Herd** | 50K riders open the app simultaneously in 4 H3 cells; dispatch batch explodes `O(N³)`. | **Ingress Load Shedding + Adaptive Batch Splitting:** Cap bipartite sub-problems to `max N = 200` per solver shard (splitting dense cells by `vehicle_tier` + time slice), cache nearby-car responses for 3s per H3 cell, and throttle non-critical map animations. |
| **Push/WSS Notification Drop on Offer** | Driver never sees offer; rider waits 15s for nothing. | Dual-path delivery: send offer over active QUIC/WSS stream **and** fallback high-priority APNs/FCM silent push if no client `OFFER_ACK` arrives within **2 seconds**; shorten timeout to 4s if driver fails to ACK delivery. |
| **In-Memory Supply Shard Crash** | 1/M of a city's H3 cells lose driver positions. | Consistent hashing (or Ringpop) shifts the affected H3 Res-7 shards to healthy peers; drivers' next 4-second GPS heartbeats **self-heal the shard in 4–8 seconds** with zero operator intervention. |
| **Trip DB Primary Node Crash (Single City)** | Active trip transitions stall for one city. | Multi-AZ synchronous standby promotes in `< 15s`; if the entire region fails, Geo-DNS fails the city over to its warm Backup Region using mobile `TripStateSnapshot` recovery. |

### Resiliency Patterns
- **Strict City Bulkheads:** Every mega-city gets isolated compute pools, Redis/lock clusters, and Kafka partitions. A software bug or New Year's spike in London can never exhaust thread pools or DB connections in San Francisco.
- **Retry with Exponential Backoff + Jitter & Idempotency:** Mobile SDKs jitter reconnects over `1–8s` during failover to prevent connection storms on the Backup Edge Gateway; every state-changing RPC carries an `Idempotency-Key` + `state_version`.
- **Dispatch Kill Switch / Shadow Mode:** New matching algorithms or surge models deploy in **shadow mode** (computing matches without locking drivers) and compare simulated ETAs against production before gradual city-by-city canary rollout.

### Observability, Privacy & Security
- **Golden SLIs & Alerts:**
  - *Correctness (P0):* Double-dispatch count (`must be 0`), stale lock leak count (`locks > 30s`), HMAC snapshot verification failures.
  - *Marketplace Health:* Match rate (`% requests accepted < 60s`), p50/p95 pickup ETA vs. actual arrival time (ETA error bias), offer expiry rate (early signal of push/cellular degradation), and GPS ingestion lag (`p99 < 500ms`).
- **Privacy & Safety:** Mask exact Rider/Driver phone numbers via virtual proxy relays; strip rider home pickup coordinates from general analytics tables (aggregate to H3 Res-7/8 after 30 days); encrypt historical GPS trajectories at rest with per-region KMS keys for GDPR/CCPA compliance.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle drivers passing through a 3-minute tunnel or parking garage with zero GPS signal?**
> For **unassigned (`AVAILABLE`) drivers**, our 15-second TTL correctly evicts them so we never dispatch a ghost car; the moment they exit the tunnel, their next 4s GPS ping seamlessly re-registers them. For **`ON_TRIP` drivers**, we never cancel or evict an active trip on GPS loss: the client buffers local GPS/accelerometer breadcrumbs offline, the server dead-reckons position along the active route polyline with a "weak signal" indicator, and upon reconnect the client flushes the buffered track for accurate distance/fare calculation.

**Q2: How do you detect and prevent GPS spoofing (drivers using mock-location apps to camp inside airport surge zones)?**
> Run an asynchronous **Location Integrity Filter** on the GPS stream checking physical impossibility signals: teleportation speed (`> 60 m/s` between consecutive 4s pings), impossible road-graph jumps, zero altitude/bearing jitter (synthetic constant coordinates), mismatch between GPS location and cellular tower / IP / Wi-Fi BSSID triangulation, and OS-level Play Integrity / App Attest flags. Flagged drivers are silently shadow-excluded from surge/airport queues before account review.

**Q3: How do you handle Airport Pickup Queues, where closest-driver matching fails because all drivers sit in one holding lot?**
> Define an explicit **Airport Geofence Polygon** (using S2/H3 cell sets) around the staging lot. Drivers entering the geofence are excluded from standard H3 spatial dispatch and inserted into a **Redis Sorted Set FIFO Virtual Queue** keyed by `(airport_id, vehicle_tier)` with score `entered_at_ms`. When a rider requests at a terminal, dispatch pops the head of the FIFO queue (verified by recent GPS heartbeat inside the lot) rather than running Haversine/H3 radius search.

**Q4: What happens when a trip crosses a city-cell boundary (e.g., New York City -> Newark, NJ, or a suburban metro border)?**
> Trips are **pinned to their originating `city_id`** for their entire lifecycle so Trip DB ownership never migrates mid-ride. For **cross-border driver discovery** (a rider 500m from the border), border H3 cells are configured as **shared overlap halos**: Location Ingestion dual-writes border drivers' lightweight positions to both neighboring city Supply Stores, while the atomic Driver Lease Lock stays anchored to the driver's home city shard (or a shared regional lock cluster) to guarantee zero double-dispatch across borders.

**Q5: How does the matching engine adapt for Shared Rides (UberPool / UberX Share)?**
> Standard UberX is a **1-to-1 bipartite matching** problem (`Driver <-> Rider`). UberPool upgrades this into a **Dynamic Vehicle Routing / Ride-Sharing Insertion** problem: candidate supply expands from `AVAILABLE` drivers to also include `ON_TRIP (POOL_OPEN)` drivers with spare seats. For each candidate car, the Routing Engine evaluates **detour-bounded insertion** (`pickup_new -> dropoff_new` spliced into the car's existing route) filtering out any match that adds `> 8 min` detour or violates existing riders' promised drop-off SLA, then runs the batched optimizer minimizing *marginal incremental route time*.

**Q6: How do you prevent driver starvation or rider timeouts in low-density suburbs at 3:00 AM?**
> Two mechanisms work together: (1) **Adaptive H3 Radius & Batch Window**—expand the H3 search dynamically from `k=2` up to `k=10` (~4 km) and shorten the batch hold from `4s` down to `1s` when local request density drops below threshold; (2) **Proactive "Rematch / En-Route" Supply**—include `ON_TRIP` drivers who are within `< 3 minutes` of completing their current drop-off near the new rider's pickup, using `remaining_dropoff_eta + dropoff_to_new_pickup_eta` as the edge weight in the matching matrix!

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Sharding** | **5M drivers / 4s = 1.25M GPS writes/sec**; ~5 GB global live RAM -> **shard by `city_id` (geo-cells)** for CPU, locality & blast radius. |
| **Geospatial Indexing** | **Uber H3 Hexagons (Res-9 ~174m dispatch, Res-7 sharding)** for equidistant 6-neighbors + **HMM/Viterbi snap-to-road** + **15s TTL auto-eviction**. |
| **Matching & Routing** | **Batched Global Optimization (2–5s window, Hungarian/LAPJV)** over a 2-stage **In-Memory Road-Network ETA Matrix (Contraction Hierarchies + live traffic)**. |
| **Zero Double-Dispatch** | **Atomic Driver Lease Lock** (`SET NX PX 18s` w/ monotonic `lease_epoch`) + **15s client timer** + **CAS Trip State Machine** (`state_version`) resolving accept/timeout/cancel races. |
| **Active-Active Failover** | **City-Sharded Active-Active Cells** (no cross-region locks): live supply self-heals in **4–8s** via GPS pings; **HMAC-signed mobile `TripStateSnapshot`** recovers active trips with `< 15s` RTO. |
| **Fan-Out & Surge** | Edge-cached H3 pull for pre-booking map; 1-to-1 WSS push for active trips; **Kafka + Flink H3 Res-8** spatially smoothed surge heatmaps every 30s. |
