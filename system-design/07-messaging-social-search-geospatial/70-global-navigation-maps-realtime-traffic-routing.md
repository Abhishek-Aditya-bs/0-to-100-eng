# Design a Global Navigation, Maps & Real-Time Traffic Routing Service

> **Target Context:** Geospatial & Graph Routing (Google Maps, Apple Maps, Uber)

---

## 1. Problem Overview & Core Architectural Tension

A Global Navigation, Maps & Real-Time Traffic Routing Service turns a continuously mutating physical planet—hundreds of millions of road segments, turn restrictions, live construction closures, and shifting congestion—into smooth interactive vector maps and sub-100ms optimal turn-by-turn routes for over a billion users. Unlike typical CRUD web services, a navigation platform is a **closed-loop cyber-physical control system**: users' phones act as millions of noisy GPS sensors whose telemetry continuously updates the road graph, which in turn changes the routes recommended to those very same drivers seconds later.

Three core architectural tensions make this system notoriously hard at scale:

1. **Continental Graph Size vs. Live-Traffic Edge Updates (<100ms Routing):** A global road network has **150M+ nodes and 350M+ directed edges**. Vanilla Dijkstra/A* takes several seconds per continental query. Classic speedup techniques like Contraction Hierarchies (CH) achieve `< 1ms` queries on *static* graphs, yet updating edge weights for live traffic breaks their precomputed shortcuts and takes minutes to rebuild—far too slow for 1-second traffic freshness.
2. **Noisy Physical Sensors vs. Sub-Segment Accuracy & User Privacy:** Smartphone GPS suffers from 5–30m urban-canyon multipath drift, overpass/underpass altitude ambiguity, and tunnel dropouts. We must snap 30M noisy probes/sec onto exact directed road segments with lane-level fidelity and detect sudden road closures within seconds, without ever retaining linkable personal home/work trajectories.
3. **Greedy Optimal Rerouting vs. Global Traffic Oscillation:** When an accident blocks a highway, greedily pushing the new shortest path to 10,000 active navigators simultaneously floods a single 2-lane residential side street, creating worse gridlock there while the highway clears—causing violent **traffic-diversion oscillation (flapping)** unless routing accounts for its own projected load.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Interactive Vector Map Rendering (21 Zoom Levels):** Render smooth, pan/zoomable global maps across zoom levels `z = 0..20` with dynamic client-side styling (day/night, live traffic color overlays, 3D buildings, localized labels) and downloadable **offline region packs**.
2. **Multi-Modal Optimal Routing & Turn-by-Turn Navigation:** Compute fastest, shortest, toll-free, or eco routes (driving, walking, cycling) between origin/destination and waypoints with turn restrictions, lane guidance, and alternate routes (`k = 2..3`).
3. **Real-Time Crowdsourced Traffic & Incident Detection:** Ingest anonymized live GPS telemetry to estimate real-time segment speeds, display live traffic congestion tiles, and automatically detect accidents, stalled traffic, and sudden road closures.
4. **Accurate Spatiotemporal ETA Prediction:** Predict arrival times that account for *future* traffic evolution along a 45-minute trip (not merely current speeds), traffic signals, turn delays, and historical rush-hour patterns.
5. **Dynamic Mid-Trip Rerouting:** Continuously monitor active navigators against changing traffic/closures and push stable, high-confidence detours mid-trip without inducing neighborhood cut-through gridlock.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **1.2B MAU / 300M DAU**, **20M** peak concurrent active navigators, **150M+ nodes / 350M+ directed edges**, **500K+ peak routing QPS**. |
| **Latency** | Vector tile fetch (CDN): `< 40ms` p99; Continental route compute: `< 100ms` p99 (`< 30ms` urban); Live traffic ingestion-to-route visibility: `< 10s` p99. |
| **Availability** | **99.99%** for Vector Tile CDN & Core Routing; graceful degradation to cached static/historical speeds if the live traffic pipeline degrades. |
| **Consistency Model** | **Eventual consistency** across map builds (hourly/daily map edits, `< 10s` live traffic weight propagation); **monotonic epoch versioning** so clients never mix mismatched tile/graph versions. |
| **Accuracy & Stability** | Median ETA error `< 5%`; zero routing across hard-closed roads within 60s of verified closure; bounded mid-trip reroute churn (hysteresis). |
| **Privacy & Security** | Zero long-term storage of user-linked GPS trails; ephemeral rotating probe session IDs; automatic start/end trip truncation (~200m) to hide home/work addresses. |

### Out of Scope
- Place Search / Local POI Ranking / Reviews (e.g., *"best coffee near me"*—handled by an adjacent Geospatial Search & Geocoding service that hands us `(lat, lng)` coordinates).
- Street-level panoramic imagery capture pipelines (Street View computer vision ingestion), though map-edit feeds from CV sign detection enter our Map Data Compiler.
- Public transit timetable routing (RAPTOR / Transfer Patterns algorithms—distinct from road-network graph routing).

---

## 3. Back-of-the-Envelope Estimations

Assume **Google Maps / Apple Maps** global scale: **1.2B MAU**, **300M DAU**, **20M peak concurrent navigators**, and a global road graph of **150M nodes / 350M directed edges**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Vector Tile Read QPS** | 300M DAU × 40 pans × 12 tiles / 86,400s (3.5× peak) | **~1.7M avg / ~6M peak QPS** |
| **Materialized Vector Tiles** | `z = 0..14` non-empty land (~110M) + urban `z = 15` (~100M) | **~210M tiles** (overzoom `z=15..20`) |
| **Planet Vector Tile Store** | 210M tiles × ~35 KB avg compressed MVT Protobuf | **~7.3 TB** (fits easily on CDN/S3) |
| **CDN Tile Egress Bandwidth** | 6M peak QPS × 35 KB (95%+ edge cache hit ratio) | **~210 GB/s (~1.7 Tbps)** |
| **Routing & ETA QPS** | 20M active navs/60s (333K) + initial/matrix routes (167K) | **~150K avg / ~500K peak QPS** |
| **GPS Probe Throughput** | 30M active+passive probes × 1 Hz (batched every 15s) | **30M pts/s (~2M batch req/s)** |
| **GPS Ingest Bandwidth** | 2M batch req/s × 400 B compressed Protobuf | **~800 MB/s (~6.4 Gbps)** |
| **Global Routing Graph RAM** | 150M nodes + 350M edges + CRP overlays + 5 profile metrics | **~56 GB global** (~18 GB/continent) |
| **Traffic History Storage** | 350M edges × 10% active/min × 16 B × 525,600 min/yr | **~300 TB/yr** (Parquet/Iceberg) |

### Architectural Implications
- **Never Pre-Render 21 Zoom Levels:** At `z = 20`, a quadtree has `4^20 ≈ 1.1 trillion` tiles. Materializing vector tiles only through `z = 14` (and `z = 15` in dense cities) shrinks the entire planet to **~7.3 TB**, while client GPUs smoothly **overzoom** `z = 15..20` with razor-sharp curves and labels.
- **Whole-Continent Graph Fits in Single-Node RAM:** At **~18–20 GB per continent** (or ~56 GB globally), a routing server needs **zero distributed graph RPC hops** during shortest-path search. Instead of sharding a single continent across machines (which kills latency with network round-trips), we load the full regional graph into contiguous memory-mapped arrays and scale horizontally via stateless replicas (~250–300 64-core servers handle **500K peak QPS**).
- **Decouple Edge Telemetry Ingestion from Graph Customization:** Pushing 30M raw GPS points/sec directly into routing engines would overwhelm CPU caches. Probes must be spatially partitioned (S2 cells), map-matched in a streaming pipeline (Kafka + Flink), compacted into dense edge-weight delta vectors (~350M × 2 B = ~700 MB full snapshot; ~5 MB/sec sparse deltas), and broadcast to routing replicas every 5–10 seconds.

---

## 4. Core Entities & Data Model

A navigation platform maintains three distinct physical representations of the same world—each optimized for a totally different access pattern: an **Authoritative Canonical Map Store** (for edits & auditing), **Compiled Immutable Vector Tiles** (for CDN rendering), and a **Cache-Friendly Binary Routing Graph** (for sub-100ms in-memory pathfinding).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Canonical Map Features (Roads, Turns, Polygons)** | **Spatially Sharded PostgreSQL + PostGIS** (or Google Spanner with S2 prefixes) | Rich geospatial geometry (`GEOMETRY`/`LINESTRING`), ACID map-edit versioning, topological integrity constraints before compilation. |
| **Compiled Vector Map Tiles & Offline Packs** | **Object Storage (S3/GCS) + Multi-Tier Global CDN** | Immutable content-addressed blobs (`/{map_epoch}/{z}/{x}/{y}.mvt`), ~7.3 TB total, absorbed 95%+ at edge POPs. |
| **In-Memory Routing Graph (CRP)** | **Custom Memory-Mapped Flat Binary Arrays (`mmap` CSR)** | Pointer-chasing object graphs trash L1/L2 CPU caches; Compressed Sparse Row (CSR) arrays + CRP overlay cliques keep shortest-path scans cache-local. |
| **Live Traffic Telemetry & Speed State** | **Kafka + Apache Flink (RocksDB state) + Redis Cluster** | 30M pts/s spatially partitioned by **S2 Cell (Level 12)**; Redis holds current `(edge_id -> live_speed, confidence, incident_flags)` and projected flow buckets. |
| **Historical Speed Profiles & GNN Training** | **ClickHouse / Apache Iceberg on S3** | Columnar 5-minute time-of-week speed cubes (`350M edges × 2,016 weekly buckets`) for historical fallbacks and spatiotemporal GNN training. |

### Concrete Schema & Binary Graph Layout

```sql
-- 1. Canonical Road Segments (Spatially sharded by s2_cell_l10)
CREATE TABLE road_segments (
  s2_cell_l10       BIGINT      NOT NULL, -- Spatial shard key (~10km x 10km)
  segment_id        BIGINT      NOT NULL, -- Stable 64-bit global edge ID
  from_node_id      BIGINT      NOT NULL,
  to_node_id        BIGINT      NOT NULL,
  functional_class  SMALLINT    NOT NULL, -- 1=Motorway .. 5=Residential
  length_meters     INT         NOT NULL,
  speed_limit_kph   SMALLINT    NOT NULL,
  lanes             SMALLINT    NOT NULL,
  flags             INT         NOT NULL, -- bitmask: ONEWAY|TOLL|HOV|TUNNEL|FERRY
  geom              GEOMETRY(LINESTRING, 4326) NOT NULL,
  map_version       BIGINT      NOT NULL,
  PRIMARY KEY (s2_cell_l10, segment_id)
);
CREATE INDEX idx_road_geom ON road_segments USING GIST (geom);

-- 2. Turn Restrictions (Prevents illegal U-turns / time-of-day no-left-turns)
CREATE TABLE turn_restrictions (
  via_node_id       BIGINT      NOT NULL,
  from_segment_id   BIGINT      NOT NULL,
  to_segment_id     BIGINT      NOT NULL,
  restriction_type  VARCHAR(24) NOT NULL, -- NO_LEFT|ONLY_STRAIGHT|NO_UTURN
  active_schedule   JSONB,                -- e.g., Mon-Fri 07:00-09:00
  PRIMARY KEY (via_node_id, from_segment_id, to_segment_id)
);
```

**Compiled In-Memory Routing Graph (Compressed Sparse Row + CRP Overlay):**
In production routing servers (OSRM/Valhalla/Google Maps internal engines), SQL rows are compiled offline into flat, contiguous binary buffers:

```text
Nodes[N] (150M): [ lat_e7(4B) | lon_e7(4B) | first_edge(4B) | cell_id(4B) ]
Edges[M] (350M): [ dst_node(4B) | len_m(2B) | flags(2B) | base_ms(2B) ]
TurnTable[K]:    [ edge_pair_hash -> turn_cost_ms (0xFFFF = forbidden) ]
LiveWeights[M]:  [ live_ms(2B) | pred_delta_ms(2B) ]  <-- Atomic swap!
CRP_Overlays[L]: [ Level 1..6 boundary-to-boundary shortcut matrices ]
```

> **Why turn restrictions force an Edge-Expanded (or Turn-Aware) Graph:** In a naive node-based graph, arriving at intersection `V` from the North vs. the East looks identical—so Dijkstra cannot represent *"No Left Turn from North to East."* Modeling turns via compact **turn-cost tables indexed by `(in_edge, out_edge)`** (or an edge-expanded graph where road segments become vertices) preserves exact legality and realistic left-turn signal delays without blowing up memory.

---

## 5. API & System Interface Contract

All public endpoints sit behind an Anycast Edge API Gateway / CDN with OAuth/API-key auth, per-client token-bucket rate limiting, and `X-Map-Epoch` version headers.

### 1. Fetch Vector Map Tile (CDN-Cached Static + Dynamic Traffic Overlay)
```http
GET /v1/tiles/vector/{map_epoch}/{z}/{x}/{y}.mvt
Accept-Encoding: br, gzip
```
*Returns immutable Mapbox Vector Tile Protobuf (`Cache-Control: public, max-age=604800, immutable`). Live traffic colors are fetched separately as lightweight 30-second-TTL delta tiles (`/v1/tiles/traffic/{z}/{x}/{y}.pbf`, ~2–4 KB) so base map tiles stay 99% cache-hot!*

### 2. Compute Route & Alternatives (Directions API)
```http
POST /v1/routes:compute
Authorization: Bearer <token>
X-Request-Id: req_9a82f1
```
**Request:**
```json
{
  "origin": { "lat": 37.7749, "lng": -122.4194, "heading_deg": 92 },
  "destination": { "lat": 37.3382, "lng": -121.8863 },
  "travel_mode": "DRIVE",
  "departure_time": "2026-12-21T17:15:00Z",
  "routing_preference": "TRAFFIC_AWARE_OPTIMAL",
  "avoid": ["TOLLS"],
  "compute_alternatives": true
}
```
**Response (`200 OK`, `< 80ms` p99):**
```json
{
  "map_epoch": "20261221_04",
  "routes": [
    {
      "route_id": "rt_8841c",
      "eta_seconds": 3140,
      "eta_confidence_p90_seconds": 3420,
      "distance_meters": 78200,
      "encoded_polyline": "gfo}EtohhU...",
      "legs": [{ "steps": [/* maneuver, lane_guidance, edge_ids */] }],
      "reroute_token": "eyJyb3V0ZSI6InJ0Xzg4NDFjIiwiZXBvY2giOjE3OTc4fQ=="
    }
  ]
}
```

### 3. Crowdsourced Anonymized GPS Probe Ingestion (High-Throughput gRPC/HTTP2)
```http
POST /v1/telemetry/probes:batch
X-Ephemeral-Session: eph_7b319c  (rotates every 15 min; stripped of user_id)
```
**Request (Protobuf over HTTP/2, flushed every 15s):**
```json
{
  "samples": [
    { "ts_ms": 1797873001000, "lat": 37.77512, "lng": -122.41821, "acc_m": 6.2, "speed_mps": 18.4, "bearing": 91 },
    { "ts_ms": 1797873002000, "lat": 37.77510, "lng": -122.41800, "acc_m": 5.8, "speed_mps": 18.1, "bearing": 92 }
  ]
}
```
*Returns `202 Accepted` after edge privacy scrubber + Kafka ACK. Zero PII persisted.*

### 4. Active Navigation Reroute & Live ETA Sync (Bidirectional gRPC / Periodic Poll)
```http
POST /v1/navigation/sessions:heartbeat
```
*Sent every 30–60s (or instantly on off-route deviation) with current matched `(edge_id, offset_m)` and `reroute_token`. Returns updated remaining ETA, traffic-ahead alerts, or a new route only when hysteresis & flow-allocation checks pass.*

### 5. Offline Region Pack Download (Manifest + Delta Patch)
```http
GET /v1/offline/regions/{region_id}/manifest?installed_epoch=20261201
```
*Returns a signed CDN URL to a single compact **PMTiles** archive (vector tiles + compressed regional CH routing graph + local POI prefix index), or a binary `bsdiff` delta patch (~10% size) if updating an existing pack.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture separates three planes: the **Offline Map & Tile Compilation Plane** (slow, deterministic builds), the **Real-Time Traffic & ETA Streaming Plane** (continuous 10-second closed loop), and the **Stateless Low-Latency Serving Plane** (Edge CDN + In-Memory CRP Routing Replicas).

```text
+-----------------------+              +------------------------------+
|  Mobile / Auto Client |              |   Offline Map Build Pipeline |
| (Vector GL, GPS, Nav) |              | (PostGIS -> Tile Compiler +  |
+----+------+-------+---+              |  CRP Topology Partitioner)   |
     |      |       |                  +-------+--------------+-------+
     |1.MVT |2.Route|3.GPS Probes              |              |
     |Tiles |/Rerout|(15s batches)             v              v
     v      |       |                 +--------+-----+ +------+--------+
+----+----+ |       |                 | S3 + Global  | | Base Graph +  |
| Global  | |       |                 | Edge CDN     | | CRP Partitions|
| Edge CDN| |       |                 | (MVT, Offline| | (Weekly Blob) |
+---------+ |       |                 +--------------+ +------+--------+
            v       v                                         |
   +--------+--+ +--+-----------------+                       |
   | API GW /  | | Privacy Scrubber + |                       |
   | Load Bal. | | Ingest GW (2M QPS) |                       |
   +-----+-----+ +---------+----------+                       |
         |                 | (S2-partitioned)                 |
         |                 v                                  |
         |       +---------+----------+                       |
         |       | Kafka: gps.probes  |                       |
         |       +---------+----------+                       |
         |                 v                                  |
         |       +---------+----------+    +---------------+  |
         |       | Flink: HMM Match + |--->| Traffic Tile  |  |
         |       | Speed & Incidents  |    | Generator ->  |  |
         |       +---------+----------+    | CDN (30s TTL) |  |
         |                 |               +---------------+  |
         |                 v                                  |
         |       +---------+----------+                       |
         |       | GNN ETA Service &  |                       |
         |       | Live Metric Builder|                       |
         |       +---------+----------+                       |
         |                 | (5-10s weight deltas)            |
         v                 v                                  v
   +-----+-----------------+----------------------------------+-------+
   | Stateless Regional Routing Fleet (In-Memory CRP + Flow Allocator)|
   | [18-20 GB RAM/continent; 1s metric customize; <100ms p99 query]  |
   +-----------------------+------------------------------------------+
                           |
                           v
               +-----------+------------+
               | Active Nav Flow Store  |
               | (Redis: edge x 5m Load)|
               +------------------------+
```

### Data & Write Path Walkthrough (Map Compilation + Real-Time Traffic Loop)
1. **Offline Map & Topology Build (Daily/Weekly):** The **Map Build Pipeline** snapshots the canonical PostGIS road database, compiles `z = 0..15` MVT vector tiles to S3/CDN, and runs the metric-independent **CRP Topology Partitioner** to produce a versioned binary graph blob loaded by all routing servers.
2. **Privacy-First Probe Ingest (Continuous):** Clients flush 15-second batches of GPS samples tagged with a rotating ephemeral session ID. The **Privacy Scrubber** strips IP/auth headers, truncates the first and last 200m of trips (hiding home/work), and publishes probes to `gps.probes` partitioned by **S2 Level-12 Cell ID**.
3. **HMM Map-Matching & Speed Estimation:** **Apache Flink** workers snap noisy GPS sequences onto exact directed road segments via Hidden Markov Model Viterbi decoding, aggregate live harmonic-mean segment speeds over sliding 60-second windows, and flag sudden road closures/accidents.
4. **Live Metric Broadcast & CRP Customization:** Every 5–10 seconds, the **Live Metric Builder** pushes compact edge-weight deltas to every routing server replica (and updates lightweight traffic overlay tiles at the CDN). Each routing host runs CRP's **1-second parallel metric customization** in a shadow buffer and atomically swaps pointers—zero query stalls!

### Read Path Walkthrough (Map Display, Routing & Dynamic Rerouting)
1. **Vector Map Rendering:** The client computes visible Web Mercator `(z, x, y)` tile coordinates, fetches immutable `.mvt` tiles (`< 40ms` p99 from CDN POPs) plus 30-second-TTL traffic overlays, and renders roads, 3D buildings, and rotated labels locally on the device GPU.
2. **Sub-100ms Route + GNN ETA:** On `POST /v1/routes:compute`, the Geo-DNS routes the user to the nearest regional **Routing Fleet**. A stateless host snaps origin/destination to candidate road edges, executes **Bidirectional Multi-Level Dijkstra (CRP)** in `< 25ms` to find `k` candidate paths (applying projected congestion penalties from the **Active Nav Flow Store**), calls the **Supersegment GNN ETA Service** (`< 15ms` batched) to refine future travel-time curves, and returns the top routes.
3. **Mid-Trip Navigation Loop:** As the driver moves, the client checks off-route locally and sends heartbeats every 60s. If an incident spikes remaining ETA above the stability hysteresis threshold, the Routing Fleet allocates a flow-aware detour and pushes the update.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on a whiteboard, yet five subtle engineering walls separate a toy routing prototype from Google/Apple Maps at 1B+ MAU. Let's solve each one systematically.

---

### Deep Dive 1: Vector Map Tile Pipeline, Quadtree `z/x/y` Indexing & CDN Delivery

#### The Bottleneck & Failure Scenario
Earth's surface projected into Web Mercator (`EPSG:3857`) divides recursively into a **quadtree**: at zoom `z`, the map has `2^z × 2^z = 4^z` square tiles (`256×256` logical pixels). At `z = 20` (building-entrance zoom), `4^20 = 1,099,511,627,776` tiles! Pre-rendering classic **Raster PNG tiles** across 21 zoom levels—and across 6+ visual themes (default, dark mode, driving mode, terrain, transit, 3× Retina DPI)—is mathematically impossible (~100+ Petabytes and days to re-render when a single street name changes). Worse, rotating a raster map during turn-by-turn navigation turns every street label upside-down!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pre-Rendered Raster Tiles (PNG/WebP)** | Zero client GPU work; works on ancient browsers. | Combinatorial explosion across styles/DPIs; 3–5× larger payloads; blurry zoom; upside-down rotated text. | Satellite/aerial raster imagery layers only. |
| **B. On-the-Fly Server Vector Generation** | Zero tile storage; instant edits. | Database/PostGIS CPU melts under 6M QPS; high p99 tail latency on dense cities (Tokyo/NYC). | Internal map-editor preview tools. |
| **C. Pre-Compiled Mapbox Vector Tiles (`z=0..15`) + Client GPU Overzooming (`z=15..20`)** | 1 immutable tile serves all styles/themes/rotations; ~7.3 TB planet total; 95%+ CDN hit rate; crisp 60fps zoom & dynamic offline packs. | Requires client-side OpenGL/Metal/WebGL renderer + careful tile-build geometry clipping. | **Chosen Approach** (Google/Apple/Mapbox standard). |

#### Concrete Mechanics
1. **Quadtree Addressing & Geometry Simplification:** Each `(z, x, y)` tile encodes clipped geometry layers (`roads`, `water`, `buildings`, `pois`) in integer tile-local coordinates (`0..4095` grid) using delta + zigzag Protobuf encoding (**MVT format**). At low zooms (`z = 0..7`), the compiler strips residential streets and applies **Visvalingam-Whyatt / Douglas-Peucker simplification** so a continent tile stays `< 40 KB`.
2. **Overzooming Beyond `z = 14/15`:** Instead of generating 1 trillion `z = 20` tiles, tile generation stops at `z = 14` (rural) and `z = 15` (dense cities, ~1.2m precision on a 4096 grid!). When a user zooms to `z = 19`, the client fetches the parent `z = 15` vector tile and scales the crisp vector coordinates smoothly on the GPU with zero pixelation.
3. **Decoupled Dynamic Layers & Offline PMTiles:** Base geometry is immutable per `map_epoch` (7-day CDN TTL), while live traffic colors live in tiny separate overlay tiles (30s TTL) keyed by the exact same `segment_id`s—avoiding cache invalidation storms. For **Offline Region Packs**, tiles are packed into a single HTTP-range-addressable **PMTiles** Hilbert-curve archive (plus a compact regional CH graph) so devices download one contiguous file and apply weekly `bsdiff` deltas.

```text
Zoom 0 (1 tile) -> Zoom 1 (4) -> ... -> Zoom 14 (268M max; ~110M land)
                                              |
     +----------------------------------------+------------------------+
     | Pre-built MVT Protobuf (S3 + CDN)      | Client GPU Overzoom    |
     | z = 0..14 (rural) / z = 15 (cities)    | z = 16..20 (Zero CDN   |
     | ~35 KB avg -> ~7.3 TB global planet    |  requests, crisp text) |
     +----------------------------------------+------------------------+
```

---

### Deep Dive 2: Continental-Scale Sub-100ms Routing with Live Traffic (CH vs. CRP)

#### The Bottleneck & Failure Scenario
Consider routing from New York to Los Angeles across **150M nodes and 350M edges**:
- **Vanilla Dijkstra** expands nodes in concentric circles, touching ~80M nodes and taking **4–8 seconds** per query (completely unusable at 500K QPS).
- **Bidirectional A\*** with Haversine heuristic helps slightly, yet highway detours and river bridges still force millions of node expansions (~1–3 seconds), and the heuristic breaks down when live traffic slows down the direct highway.
- **Contraction Hierarchies (CH)** precomputes node importance ordering and adds "shortcut" edges bypassing less important nodes, slashing continental queries to **`< 1ms`** (~500 settled nodes!). **The fatal catch:** CH shortcut weights and contraction order depend intimately on *edge travel times*. When live traffic changes 500,000 edges every 10 seconds—or when a user checks *"Avoid Tolls"*—re-contracting a continental CH graph takes **10–40 minutes**, making pure CH dead on arrival for real-time traffic routing!

#### Trade-Off Matrix
| Approach | Query Time | Live Traffic Update Time | Custom Profiles (Tolls/EV) | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Bidirectional Dijkstra / A\*** | 1,000–5,000 ms | 0 ms (instant) | Trivial | Tiny graphs (<50K nodes). |
| **B. Contraction Hierarchies (CH)** | **0.5–2 ms** | 15–45 min (full rebuild) | Separate graph per profile | **Offline mobile packs** (static/no live traffic). |
| **C. Customizable CH (CCH)** | 2–5 ms | ~2–5 sec | Supported | High-QPS single-metric servers. |
| **D. Customizable Route Planning (CRP / Multi-Level Partitioning)** | **10–30 ms** | **< 1 sec** (parallel bottom-up!) | Instant per metric | **Chosen for Live Server Routing** (Bing/Google/TomTom/OSRM MLD). |

#### Concrete Mechanics (How CRP Achieves 1-Second Live Traffic Updates)
CRP cleanly separates **Graph Topology** (which rarely changes) from **Edge Metrics** (live traffic, tolls, weather, which change every few seconds) into three phases:

1. **Phase 1 — Metric-Independent Topology Preprocessing (Weekly, ~2 hours):**
   Partition the continental road graph hierarchically into nested cells across `L = 5` levels (e.g., Level 1 cells = ~256 nodes/neighborhood, Level 2 = ~4K nodes/city district, ..., Level 5 = ~1M nodes/state) using natural-cut partitioners (PUNCH / InertialFlow) that cut along **rivers, mountains, and sparse highway crossings** so each cell has very few **boundary vertices** (`b ≈ 20–50`). Crucially, *partitions depend only on road connectivity, never on traffic speeds!*
2. **Phase 2 — Metric Customization (Every 5–10 sec, takes < 1 second!):**
   When fresh live edge speeds arrive, every cell at Level 1 computes an all-pairs shortest-path **clique overlay** exclusively between its own boundary vertices (in parallel across 64 CPU cores!). Level 2 then computes boundary-to-boundary cliques using *only* Level 1's precomputed shortcuts—cascading bottom-up to Level 5 in **`< 800ms` total** across all 150M nodes! Updates write into a double-buffered overlay array and swap atomically via an RCU pointer.
3. **Phase 3 — Multi-Level Bidirectional Query (< 20ms):**
   A query from Origin `S` to Target `T` searches the fine road graph *only* inside `S`'s and `T`'s local Level-1 cells, then immediately jumps onto coarse Level-2..5 boundary shortcut overlays across the middle of the continent—touching only **~3,000–8,000 vertices** instead of 80 million! Once the optimal sequence of macro-shortcuts is found, only the ~50 shortcuts along the winning path are lazily unpacked into fine turn-by-turn road edges.

```text
+------------ Level 3 Cell (State) ------------+
|  +--- L2 Cell ---+       +--- L2 Cell ---+   |
|  | [S]--->o======+=======+======o        |   |   o = Boundary vertex
|  | (fine) |  L2 shortcut |      | (fine) |   |   === = Overlay shortcut
|  |        |  (1s update) |      v---> [T]|   |   (Recomputed bottom-up
|  +---------------+       +---------------+   |    in <1s on live traffic)
+----------------------------------------------+
```

> **Hybrid Bonus:** We use **CRP** on our live cloud routing fleet (for instant live traffic + arbitrary user preferences) and compile static **CH** graphs inside downloadable **Offline Region Packs** (where tiny RAM footprint and zero live-traffic customization make CH ideal on phones).

---

### Deep Dive 3: Real-Time Crowdsourced Traffic Pipeline & HMM Map-Matching

#### The Bottleneck & Failure Scenario
Phones stream **30M GPS points/sec**, but raw GPS is brutally noisy: between Manhattan skyscrapers, readings bounce ±25m across parallel avenues; on multi-level highway interchanges, a car on the elevated expressway (`100 km/h`) projects right onto the surface frontage road (`30 km/h`) directly underneath! If naive nearest-neighbor snapping assigns expressway cars to the surface street (or vice versa), traffic speeds oscillate wildly, turning green streets phantom-red. Even worse, delivery vans double-parked with hazards on or city buses stopping every 200m bias raw average speeds downward.

#### Trade-Off Matrix (Map-Matching)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Nearest-Edge Spatial Snap** | `O(log N)` via R-tree; ultra-cheap CPU. | Constant highway/frontage-road ping-ponging; ignores travel direction and turn legality. | Static POI pin drops only. |
| **B. Geometric Curve-to-Curve Matching** | Better than point snap. | Fails on sparse sampling (5–15s gaps) and complex cloverleaf interchanges. | Low-accuracy fleet telemetry. |
| **C. Hidden Markov Model (HMM) + Viterbi Decoding** | Jointly optimizes GPS proximity AND topological road continuity + heading; gracefully handles tunnels and overpasses. | Needs stateful 15–30s sliding trajectory windows and fast local shortest-path lookups. | **Chosen Approach** (Newson & Krumm / Google / Uber standard). |

#### Concrete Mechanics
1. **Spatial Sharding with Halo Overlap:** Partition Kafka (`gps.probes`) by **S2 Cell Level 12 (~3 km²)** using ephemeral `session_id` stickiness within a cell, with Flink workers loading a 500m road-graph halo around cell borders to avoid seam breaks.
2. **HMM Map-Matching (Viterbi):** For each sequence of GPS points `z_1, ..., z_t`:
   - **Candidate States:** Pull road segments within 50m whose direction aligns within ±45° of GPS bearing (eliminating wrong-way lanes immediately).
   - **Emission Probability `P(z_t | edge_i)`:** Gaussian decay on perpendicular distance `d_perp` from GPS point to candidate edge (`sigma ≈ 6–10m`).
   - **Transition Probability `P(edge_j | edge_i)`:** Exponential decay on the difference `|dist_great_circle(z_{t-1}, z_t) - dist_road_route(edge_i, edge_j)|`. Jumping from an overpass to a frontage road requires a 2 km off-ramp loop, giving near-zero transition probability even if the GPS point drifts right over the frontage road!
3. **Robust Speed Estimation & Automated Closure Detection:**
   - **Harmonic Mean (Space-Mean Speed) + Outlier Trimming:** Compute segment speed via **harmonic mean** of vehicle traversal times (not arithmetic mean, which overweights fast outliers) and apply a **trimmed median / mode filter** to reject double-parked delivery drivers, curbside taxis, and buses stopping mid-block. Blend live probes with historical baseline via **Bayesian / EWMA smoothing** weighted by probe count `N` (when `N < 3` probes at 3 AM, smoothly decay toward the historical speed prior).
   - **Automated Incident / Road Closure Detector:** Compare live throughput against expected flow for that `(segment_id, day_of_week, 5-min bucket)`. If a major arterial normally sees 40 probes/min and suddenly drops to **0 probes traversing** for 3 consecutive minutes *while* upstream feeder edges show abrupt braking (`< 5 km/h`) and U-turn bursts, emit a high-confidence `SUSPECTED_CLOSURE` event—corroborated with user Waze/Maps reports and DOT feeds to apply an immediate infinite-weight edge block.

```text
[Noisy GPS: 30M pts/s] -> [Privacy Scrubber: drop 200m ends, rotate ID]
         |
         v (Kafka partitioned by S2 Cell L12)
[Flink: HMM Viterbi Snap] -> [Trimmed Harmonic Speed + EWMA Prior]
         |                                    |
         v (Flow drop + upstream braking)     v (5-10s sparse delta)
[Incident / Closure Detector] ---------> [Live Metric Builder -> CRP]
```

---

### Deep Dive 4: Spatiotemporal ETA Prediction (Supersegment GNNs)

#### The Bottleneck & Failure Scenario
Suppose a user asks at 4:45 PM for a 45-minute drive from San Francisco to San Jose. Summing instantaneous segment traversal times (`SUM(length_i / live_speed_i)`) fails for two fundamental reasons:
1. **Non-Stationarity (Time-Dependent Traffic):** By the time the car reaches Highway 101 Mile 25 at 5:15 PM, rush-hour congestion will have built up—meaning `live_speed(4:45 PM)` severely underestimates the true ETA.
2. **Spatial-Temporal Correlations & Intersections:** Treating each 100m road edge independently ignores shockwaves propagating backward from a bottleneck 3 km downstream, as well as asymmetric signalized left-turn delays across consecutive intersections.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Instantaneous Live Speed Summation** | Zero ML serving cost; reacts instantly to accidents. | Systematic 15–30% error during rush-hour ramp-up/cool-down; ignores downstream spillback. | Short 5-minute trips or fallback degraded mode. |
| **B. Independent Per-Edge Time-Series (ARIMA / GBDT)** | Captures edge-level diurnal patterns. | Blind to cross-edge shockwaves; noisy on sparse side streets; accumulates error across 200 sequential edges. | Secondary/rural road baselines. |
| **C. Supersegment Spatiotemporal Graph Neural Network (GNN)** | Captures upstream/downstream congestion propagation across connected corridors + future time horizons; cuts ETA error by 20–50%. | Needs batched GPU/TPU inference infrastructure and high-quality historical + live feature store. | **Chosen Approach** (DeepMind + Google Maps production model). |

#### Concrete Mechanics
1. **Supersegments (Graph Coarsening for ML):** Instead of running neural inference on 350M tiny 50m edges, partition the road network into **Supersegments**—contiguous sequences of edges sharing strong traffic correlation (e.g., 1–5 km highway stretches between major interchanges or signalized urban corridors).
2. **Graph Message Passing:** Each Supersegment node in the GNN encodes:
   - Live probe speeds over the last `t - 60m .. t` (5-minute buckets),
   - Historical seasonal speed profile for `t_arrival`,
   - Static road geometry (lanes, speed limit, traffic light count, grade),
   - Exogenous signals (precipitation/weather radar cell, stadium event end times, active incident flags).
   Message-passing layers aggregate neighbor supersegment states (both upstream inflow and downstream spillback) to output **multi-horizon travel-time distributions** (`p50` median ETA + `p90` tail uncertainty for `t+5m, t+15m, t+30m, t+60m`).
3. **Two-Stage Routing + GNN Serving Architecture:** Running a GNN inside every CRP Dijkstra edge relaxation is way too slow. Instead:
   - **Background GNN Scorer (Continuous):** Runs batched GPU inference every 60 seconds over active urban Supersegments to populate time-dependent edge speed tables directly into CRP (keeping graph queries `< 25ms`!).
   - **On-Demand Route Refiner (`< 15ms`):** After CRP generates the top `k = 3` candidate routes, a lightweight path-level GNN/Transformer refines exact turn-sequence delays and outputs calibrated `eta_seconds` + `p90` confidence bounds.
4. **Closed-Loop Ground Truth:** Completed anonymized trips emit `(route_supersegments, predicted_eta, actual_travel_time)` into Kafka/Iceberg for continuous residual calibration and drift detection.

```text
[Live Probes + History + Weather/Events]
                  |
                  v (Batched GPU every 60s)
  +---------------+----------------+
  | Supersegment GNN Scorer        |---> [Time-Dependent Tables -> CRP]
  | (Message passing: upstream +   |         | (Top k=3 candidates)
  |  downstream spillback shockwave|         v
  +--------------------------------+   +-----+------------------------+
                                       | On-Demand Path Refiner <15ms |
  [Completed Trips: Actual ETA] ------>| (Turn delays + p50/p90 ETA)  |
   (Closed-loop drift calibration)     +------------------------------+
```

---

### Deep Dive 5: Dynamic Mid-Trip Rerouting & Preventing "Traffic-Diversion Oscillation"

#### The Bottleneck & Failure Scenario
Imagine a multi-car crash shuts down two lanes on I-95 during evening rush hour, adding 18 minutes of delay. Within 30 seconds, our HMM traffic engine sees the slowdown and updates CRP weights. Now **10,000 active navigators** approaching the bottleneck simultaneously poll for reroutes.
- **Catastrophe 1 (The Residential Cut-Through Flood):** Every routing server independently runs shortest-path and sees that **Oak Street** (a quiet 1-lane residential street with 0 live probes) saves 12 minutes. All 10,000 drivers receive the exact same detour! Five minutes later, Oak Street is completely paralyzed—with angry residents and worse travel times than staying on I-95.
- **Catastrophe 2 (Feedback-Loop Oscillation / Flapping):** Because 10,000 cars diverted off I-95, I-95 clears while Oak Street turns dark red. On the next 60-second tick, the routing fleet diverts the next wave back onto I-95—oscillating traffic back and forth like an unstable PID controller (**Braess's Paradox in real time**).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Greedy User-Equilibrium Routing** | Always returns current shortest path. | Causes severe cut-through floods and feedback-loop flapping during major incidents. | Low-penetration apps (<1% market share). |
| **B. High Reroute Hysteresis Threshold Only** | Stops rapid UI flapping for individual drivers. | Still sends 10,000 newly-starting or threshold-crossing drivers down the same single side street. | Necessary guardrail, but insufficient alone. |
| **C. Anticipatory Load-Aware Flow Allocation + Randomized k-Path Splitting + Road-Class Penalties** | Predicts congestion *before* diverted cars arrive; distributes load across multiple arterials proportionally to capacity; protects residential streets. | Requires distributed projected-flow counters and slight optimality trade-off (±1–2 min) for system stability. | **Chosen Approach** (Google/Waze/Apple scale). |

#### Concrete Mechanics
1. **Anticipatory Projected-Flow Accounting (Active Nav Flow Store):**
   Whenever a route is assigned (or confirmed via active nav heartbeat), the routing server increments lightweight **projected vehicle volume counters** in a regional Redis Cluster keyed by `(s2_cell_bucket, edge_id, time_bucket_5min)` (using approximate HyperLogLog/atomic counters with 15-min TTL). Before assigning the next driver's detour, CRP adjusts each candidate edge's effective travel time using the classic **Bureau of Public Roads (BPR) volume-delay function**:
   ```text
   t_eff(e, b) = t_live(e) * (1 + alpha * (projected_vol(e, b) / cap(e))^beta)
   (Typical calibration: alpha = 0.15, beta = 4.0; sharp knee near capacity!)
   ```
   Because `beta = 4`, once projected detours approach 80% of Oak Street's physical lane capacity (`cap(e)`), its effective cost skyrockets *minutes before the cars even turn onto Oak Street*, automatically steering the next batch of drivers to alternate Arterial B or keeping them on I-95!
2. **Capacity-Proportional Multi-Path Splitting (Cohort Jitter):**
   Instead of one deterministic shortest path during an incident, compute `k = 3` spatially diverse alternative routes (via **Plateau / Penalty method**—penalizing edges of Route 1 by 15% to discover genuinely distinct Route 2 and Route 3). Assign drivers probabilistically across alternatives using a **Logit / Boltzmann softmax** weighted by `(eta_k, residual_capacity_k)`—seeded deterministically by `hash(session_id)` so a single driver's route never randomly flips between ticks.
3. **Functional Road-Class Protection & Hysteresis Gate:**
   - **Residential Cut-Through Penalty:** Apply a calibrated multiplicative impedance bias (e.g., `+20%` or `+90s` fixed entry penalty) on `functional_class = 5` (residential/unpaved) unless origin or destination lies inside that neighborhood.
   - **Stability Hysteresis Gate:** Mid-trip, suppress a reroute unless **all three** hold: (a) `time_saved >= max(3 min, 10% of remaining_eta)`, (b) the advantage persists across **2 consecutive traffic ticks (60–120s)** (debouncing noisy spikes), and (c) the driver has at least `> 20s` lead time before the diverging exit maneuver!

```text
[Accident on I-95: +18m] -> [10,000 Active Navs Poll Reroute]
                                      |
            +-------------------------+-------------------------+
            | Check Active Nav Flow Store (edge x 5m BPR load)  |
            | + Apply Residential Class-5 Cut-Through Penalty   |
            +------------+-----------------------+--------------+
                         |                       |
          +--------------+--------+    +---------+-------------+
          v (40% capacity split)  v    v (35% capacity split)  v (25%)
   [Arterial Hwy B]         [Arterial Rd C]            [Stay on I-95]
   (Load <= cap -> green)   (Load <= cap -> yellow)    (Prevents overshoot)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Live Traffic Pipeline Lag / Flink Outage** | Stale traffic freezes map colors; routing gets stuck on outdated incident weights. | Every live edge delta carries a `freshness_ts`. Routing hosts automatically decay stale live speeds (`> 10 min` old) smoothly back to the **local in-memory historical 5-min speed cube**—routing stays 99.99% available with `< 100ms` latency. |
| **GNN ETA GPU Cluster Overload / Timeout** | Route API p99 spikes past 500ms or fails completely. | Strict **20ms circuit-breaker timeout** on GNN refiner; falls back seamlessly to CRP's built-in time-dependent edge summation with a slightly wider confidence band. |
| **Bad Map Edit (Deleted Highway Bridge / One-Way Flip)** | Millions of cars routed on 50-km detours or wrong-way down a freeway! | **Automated Canary Map Validation Gate** before publishing any new `map_epoch`: replay 1M golden routes & compare `delta_distance / delta_eta`, check graph strongly-connected components, and run shadow traffic against live GPS trajectories (if 1,000 real cars drive across a "deleted" bridge, auto-block the map release!). |
| **Regional Cloud Outage (e.g., `us-east-1` down)** | Regional routing fleet unreachable. | Stateless continental routing fleets run active-active across 2+ regions per continent (`us-east` + `us-west`); Anycast DNS/Geo-LB shifts traffic in `< 30s`. Mobile clients cache the active route geometry + downloaded offline packs to continue turn-by-turn guidance seamlessly through total cellular blackouts. |
| **GPS Spoofing / Sybil Traffic Attack** | Attacker carts 99 phones in a wagon down an empty street to trigger a fake red jam and divert traffic away from their street! | **Anti-Sybil Probe Clustering:** Deduplicate spatially/temporally identical device trajectories (same `lat/lng/accel` cluster within 3m moving together -> count as 1 vehicle), cross-check with cellular/Wi-Fi/accelerometer signatures, and down-weight low-reputation ephemeral devices. |

### Resiliency, Observability & Privacy
- **Bulkheads & Load Shedding:** Isolate traffic into three priority tiers: `P0` Active Turn-by-Turn Reroutes -> `P1` Interactive User Route Requests -> `P2` Bulk B2B Distance-Matrix APIs. Under extreme regional load (e.g., hurricane evacuation), shed `P2` and skip computing `k = 3` alternatives (`k = 1` only) to protect `P0` navigation.
- **Golden SLIs & Shadow Telemetry Alerts:**
  - *Quality:* Median/p90 ETA absolute percentage error (APE) by metro, **Ghost-Turn / Off-Route Rate** (if >15% of routed drivers ignore a turn at intersection `X`, auto-file a P1 map-error ticket for an unmapped closure/no-turn sign!), and reroute flapping rate (`> 2` reroutes per 20-min trip).
  - *Infra:* CRP customization latency (`< 1s` target), probe-to-route end-to-end freshness (`< 10s` p99), CDN edge hit ratio (`> 95%`), and routing RAM headroom.
- **Privacy by Design:** Never store raw GPS breadcrumbs alongside `user_id` in the traffic pipeline. Strip auth tokens at the edge **Privacy Scrubber**, clip trip start/end by 200m (or until the driver hits a Class 1–3 arterial), rotate `ephemeral_session_id` every 15 minutes, and apply differential-privacy noise before emitting sparse-road speed tiles.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle multi-stop / ride-hail Distance Matrix queries (e.g., Uber computing ETAs from 50 nearby drivers to 1 rider in `< 30ms`)?**
> Never run 50 separate point-to-point routes! Run a **Many-to-One Reverse CRP Search**: start a single backward search from the rider's pickup node up the CRP hierarchy, and intersect with forward searches from the 50 drivers (or pre-cache Level-1/2 cell-to-cell hub labels). Because the backward search tree is shared across all 50 drivers, computing the entire `50 × 1` live-traffic ETA matrix takes **`< 15ms`** total—nearly the same cost as 1 route.

**Q2: How do you support Electric Vehicle (EV) routing with battery state-of-charge, elevation hills, and mid-trip charging stops?**
> Standard shortest-path weights are additive, but EV battery consumption is **state-dependent** (regenerative braking recovers energy downhill, capped at `100%` SoC, and battery can never dip below `0%`). Encode road grade (`elevation_delta_m`) on every edge to compute energy cost `delta_Wh(speed, grade, HVAC)`. Run a **Resource-Constrained CRP Search** over a sparse **Charger Overlay Graph** (connecting origin, destination, and real-time available DC fast chargers), where charger dwell time is modeled as a non-linear charging curve (10%->80% fast, 80%->100% slow).

**Q3: What happens when a driver enters a 3 km underground tunnel with zero GPS signal and an underground fork inside?**
> The mobile client runs **Sensor-Fusion Dead Reckoning (Extended Kalman Filter)** combining the last known GPS velocity, wheel-speed/OBD-II (Android Auto / CarPlay), gyroscope yaw rate, and accelerometer—constrained to the 1D road polyline of the active route—to keep the blue chevron moving smoothly inside the tunnel and announce underground exits on time.

**Q4: How do you detect a brand-new road or sudden unmapped turn restriction before a human map editor ever hears about it?**
> Run an automated **Map-Diff & Trajectory Anomaly Pipeline** on anonymized map-matching residuals. When HMM Viterbi rejects hundreds of consecutive smooth probe trajectories off-road along a consistent geometric curve, cluster those unmatched traces via DBSCAN/skeletonization to propose a **new road segment**. Similarly, if drivers routed to make a left turn at intersection `V` consistently go straight instead (`> 80%` non-compliance), automatically flag a candidate `NO_LEFT_TURN` restriction for verification.

**Q5: Why can't you just use H3 hexagons or Geohash instead of S2 cells for spatial partitioning?**
> All three work for coarse spatial sharding, with clear trade-offs: **Geohash** suffers from severe area distortion near the poles and 1D Hilbert-less boundary jumps (`7ffff` vs `80000`); **H3** (Uber's hexagonal grid) excels at uniform neighbor distances for surge pricing/supply-demand analytics, but hexagons do *not* nest cleanly hierarchically (a child hexagon straddles parent borders). **Google S2** maps the sphere onto a cube via a Hilbert space-filling curve with exact hierarchical parent-child containment (`4` children per cell), making range queries, road-graph partitioning, and CDN tile alignment mathematically clean.

**Q6: How do you keep map tiles, live traffic overlays, and routing edge IDs consistent when a new `map_epoch` deploys globally?**
> Never mutate `segment_id`s in place! Maintain **stable persistent `segment_id`s** across map epochs whenever a road's geometry is untouched (only mint new IDs on splits/merges), and version every artifact by `map_epoch`. During a rolling 30-minute epoch transition, Flink emits live traffic deltas mapped to both `epoch N` and `epoch N+1` via a compact `segment_id` crosswalk table so clients and routing servers never suffer a traffic blind spot mid-rollout.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Vector Map Tiles (`z=0..20`)** | Pre-compile MVT Protobuf up to `z=14/15` (~210M tiles, ~7.3 TB planet, 95%+ CDN hit); client GPU **overzooms `z=15..20`**; live traffic served as separate 30s-TTL overlay tiles. |
| **Routing Graph & Storage** | **150M nodes / 350M edges** compiled from PostGIS into contiguous CSR binary arrays + turn tables (**~18–20 GB RAM/continent**); zero cross-node hops during search. |
| **Sub-100ms Live Routing** | **CRP (Multi-Level Partitioning)** over CH: weekly metric-independent topology partition + **`< 1s` parallel bottom-up metric customization** on live traffic -> `< 30ms` continental queries. (Static **CH** kept for offline mobile packs.) |
| **Crowdsourced Traffic** | 30M pts/s -> **Privacy Scrubber** (clip 200m ends, rotate ID) -> Kafka (S2 L12) -> **Flink HMM Viterbi Map-Matching** -> trimmed harmonic-mean speeds + zero-flow closure detection. |
| **Spatiotemporal ETA** | **Supersegment GNNs** capture upstream/downstream shockwaves & future rush-hour evolution (`t+5..60m`), paired with `< 15ms` path-level refinement and closed-loop telemetry feedback. |
| **Anti-Oscillation Rerouting** | **Active Nav Flow Store** (`edge × 5m` BPR volume-delay curves) + capacity-proportional **k-route splitting** + residential Class-5 cut-through penalties + `max(3m, 10%)` stability hysteresis. |
| **Resiliency & Quality Gates** | Stale live speeds decay gracefully to historical cubes; Anti-Sybil trajectory clustering stops fake jams; Canary route-replay & Ghost-Turn telemetry catch bad map edits automatically. |
