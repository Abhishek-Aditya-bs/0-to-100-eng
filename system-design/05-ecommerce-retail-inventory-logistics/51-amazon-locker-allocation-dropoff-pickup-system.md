# Design an Amazon Locker Allocation, Drop-Off & Pickup Management System

> **Target Context:** Physical-Digital Logistics (Amazon, Walmart)

---

## 1. Problem Overview & Core Architectural Tension

An Amazon Locker Allocation, Drop-Off & Pickup Management System bridges online e-commerce checkout promises, last-mile courier operations, and a distributed fleet of tens of thousands of unmanned physical steel kiosk banks located inside convenience stores, apartment lobbies, transit stations, and retail storefronts. Every package transitions across a tightly coupled digital-physical lifecycle: promised at checkout days in advance, dynamically slotted into a specific 3D steel compartment when the courier arrives, unlocked on demand by the customer via PIN/QR/Bluetooth, and automatically reclaimed for return-to-sender if left unclaimed past its 3-day pickup window.

Three core architectural tensions make this system uniquely challenging at scale:

1. **Checkout-Time Capacity Promise (T-2 Days) vs. Physical Reality at Drop-Off (T0):** Customers select a locker at checkout 24–72 hours before delivery. Hard-locking a physical compartment at checkout leaves steel doors sitting idle for days (destroying utilization), yet promising blindly risks a courier arriving at a full bank—or discovering the package was overboxed at the warehouse or a door latch jammed overnight.
2. **Cloud Consistency vs. Edge Autonomy (The Steel Door Must Always Open):** Cloud logistics demands strict serialization (no two packages assigned to one compartment, instant credential revocation on pickup/expiry). Yet kiosks sit in concrete basements and rural gas stations where cellular/Wi-Fi drops routinely. A customer standing in front of a locker during an outage *must* still unlock their door locally without weakening physical security.
3. **3D Spatial Packing Efficiency vs. High-Throughput Courier Ergonomics:** Slotting small parcels into XL compartments starves capacity for bulky packages during peak waves, yet forcing rigid pre-assignments stalls couriers who must drop 40+ parcels in under 4 minutes—while physical hardware reality (unlatched doors, dirty IR sensors, broken solenoids) constantly threatens to desync digital state from physical occupancy.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Checkout-Time Locker Discovery & Capacity Promise:** Search eligible lockers near a user's address (filtering by distance, store operating hours, and 3D package dimensions/weight) and issue a forecast-backed virtual capacity reservation for the expected delivery window.
2. **Courier Batch Drop-Off & Dynamic Physical Assignment:** Authenticate couriers at the kiosk, scan parcels sequentially, compute optimal 3D best-fit physical compartments in real time, pop the assigned door, and handle oversized boxes, jammed doors, or bank-full cascading overflows seamlessly.
3. **Customer Self-Service Pickup (Online & Offline):** Let customers unlock their compartment via touchscreen 6-digit PIN/QR code or one-tap mobile Bluetooth Low Energy (BLE)—continuing to function seamlessly during kiosk WAN/cloud outages.
4. **Strict Compartment Lifecycle & Hardware Telemetry:** Track every compartment through an auditable finite state machine (`AVAILABLE -> RESERVED -> OCCUPIED -> EXPIRED_RETURN_PENDING -> MAINTENANCE`), gated by door-latch reed switches, infrared (IR) occupancy arrays, and chassis tamper sensors.
5. **Unclaimed Expiry & Automated Return-Pickup Workflow:** Enforce a 3-day pickup window with automated reminders, atomically revoke expired pickup credentials, transition compartments to `EXPIRED_RETURN_PENDING`, and dispatch batched courier return-pickup jobs.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Physical Safety & Correctness** | **Zero double-occupancy**, **zero wrong-door unlocks**, and immediate local token revocation after pickup or expiry. |
| **Consistency Model** | **Strong consistency (ACID)** per locker bank for compartment allocation and state transitions; **eventual consistency (< 30s)** for geospatial search/forecast cache; **edge-authoritative monotonic sync** for offline unlocks. |
| **Availability** | **99.99%** for Customer Pickup Unlock (via edge-autonomous offline mode even during cloud/WAN outages); **99.95%** for Checkout Search & Courier Drop-Off APIs. |
| **Latency** | Checkout locker search: `< 150ms` p99; Courier scan-to-door-pop: `< 300ms` p99 (local `< 100ms`); Customer PIN/BLE unlock-to-pop: `< 300ms` p99. |
| **Durability & Custody Audit** | **Zero lost custody events** (`RPO = 0` via local WAL + cloud replication); **2–5 year** immutable chain-of-custody log for lost-parcel disputes. |
| **Security & Tamper Defense** | Hardware TPM 2.0 mTLS device certs per kiosk; zero plaintext PINs on edge disk; short-lived signed BLE tokens; PIN brute-force lockout & real-time chassis pry alarms. |

### Out of Scope
- Upstream fulfillment center warehouse picking, cartonization ML, and linehaul freight scheduling (consumed as parcel dimension & ETA events).
- Full last-mile vehicle routing optimization (VRP/TSP) across city streets (we emit stop manifests and return-pickup jobs to the Routing Service).
- Mechanical cabinet fabrication, electrical schematic design, and power-grid installation (we integrate via an edge Hardware Abstraction Layer over RS-485/CAN bus).

---

## 3. Back-of-the-Envelope Estimations

Assume an **Amazon / Walmart** national-to-global locker fleet: **50,000 locker banks** averaging **60 physical compartments per bank** (**3,000,000+ total compartments**, split ~40% Small, 35% Medium, 20% Large, 5% XL).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Fleet Footprint** | 50,000 banks × 60 compartments avg | **3,000,000 compartments** |
| **Daily Parcels (Avg / Peak)** | 3M × 75% util / 1.5-day avg dwell (2.5x peak) | **1.5M/day avg (~3.75M peak)** |
| **Checkout Geo-Search QPS** | 1.5M locker orders × 20 views / 86,400s (10x peak) | **~350 QPS avg, ~3,500 peak** |
| **Courier Drop-Off QPS** | 1.5M drops in 6-hr delivery window (3x wave burst) | **~70 QPS avg, ~500 peak** |
| **Customer Pickup QPS** | 1.5M pickups in 3-hr evening commute (5–8 PM) | **~140 QPS avg, ~1,200 peak** |
| **Kiosk Heartbeats & Telemetry** | 50,000 kiosks × 1 heartbeat / 30s + sensor events | **~2,000 EPS steady** |
| **Compartment Master State** | 3M rows × 1 KB | **~3 GB** (fits in RAM!) |
| **Geo & Forecast Cache RAM** | 50,000 banks × 4 KB (coords + 7-day tier buckets) | **~200 MB RAM** |
| **Custody & Sensor Audit Log** | 1.5M/day × 6 events × 500 B × 5 years | **~4.5 GB/day (~8.2 TB / 5 yr)** |
| **Edge Kiosk Local SQLite** | 60–150 doors + 7-day tokens + offline event queue | **< 50 MB / kiosk** |

### Architectural Implications
- **Tiny Cloud Hot Core, Massive Distributed Edge:** At just **3 GB** for all 3M compartments and **200 MB** for the global spatial availability cache, cloud QPS (3,500 peak) is straightforward. The true engineering difficulty is reliably orchestrating **50,000 physical edge Linux nodes** over flaky cellular links without breaking custody invariants.
- **Per-Bank Sharding Eliminates Distributed Locks:** Every allocation, overflow, and courier batch session operates strictly within one `locker_bank_id` (60–150 rows). Sharding PostgreSQL by `locker_bank_id` gives us local single-shard ACID transactions with zero cross-shard 2PC overhead.
- **Virtual Capacity Promises Are Mandatory:** With a 1.5-day average dwell time and 2-day shipping lead time, locking physical compartment #14 at checkout would keep it empty for 48 hours—slashing fleet throughput by **> 50%**. Checkout must reserve *time-bucketed virtual capacity*, deferring physical compartment binding until courier arrival.

---

## 4. Core Entities & Data Model

Physical-digital logistics requires clean separation between **virtual checkout promises** (probabilistic future capacity), **physical compartment state** (authoritative hardware reality), and **immutable custody events** (audit proof).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Locker Banks, Compartments, Reservations, Allocations, Outbox** | **Sharded PostgreSQL** (sharded by `locker_bank_id`) | Local ACID locks (`SELECT ... FOR UPDATE`) across all compartments in a bank; strict unique constraints preventing double-occupancy; transactional outbox. |
| **Checkout Geo-Discovery & 7-Day Availability Index** | **Redis Cluster (Geo / H3 Cells + Bank Hash)** | 200 MB working set served in `< 10ms` p99; absorbs 3,500+ QPS checkout spikes without touching OLTP shards. |
| **Kiosk Control Plane & Event Stream** | **MQTT Broker (mTLS) + Kafka** | Persistent low-overhead bidirectional links to 50K edge devices; ordered per-bank partitions (`key = locker_bank_id`). |
| **Edge Kiosk Local State** | **SQLite (WAL Mode + SQLCipher)** | Zero-ops embedded ACID store on kiosk SSD; survives sudden power cuts; stores encrypted token hashes and offline event outbox. |
| **Chain-of-Custody & Telemetry Archive** | **ClickHouse / S3 Parquet** | 8+ TB 5-year audit trail for dispute resolution, dwell-time ML training, and predictive solenoid failure analytics. |

### Concrete Schema Outline (PostgreSQL, Sharded by `locker_bank_id`)

```sql
-- 1. Locker Banks (Metadata + spatial cell + hardware health)
CREATE TABLE locker_banks (
  locker_bank_id   UUID         PRIMARY KEY, -- Shard Key
  region_id        VARCHAR(16)  NOT NULL,
  h3_cell_res8     BIGINT       NOT NULL,    -- Spatial index bucket (~0.7 km2)
  lat              DOUBLE PRECISION NOT NULL,
  lon              DOUBLE PRECISION NOT NULL,
  timezone         VARCHAR(48)  NOT NULL,
  operating_hours  JSONB        NOT NULL,    -- Store open/close windows
  status           VARCHAR(20)  NOT NULL,    -- ACTIVE|DEGRADED|OFFLINE|RETIRED
  last_heartbeat   TIMESTAMPTZ  NOT NULL
);

-- 2. Physical Compartments (Authoritative hardware + logical state)
CREATE TABLE compartments (
  locker_bank_id     UUID        NOT NULL,
  compartment_id     UUID        NOT NULL,
  door_index         SMALLINT    NOT NULL,   -- Physical RS-485 bus address
  size_tier          VARCHAR(4)  NOT NULL,   -- S | M | L | XL
  width_mm           SMALLINT    NOT NULL,
  height_mm          SMALLINT    NOT NULL,
  depth_mm           SMALLINT    NOT NULL,
  status             VARCHAR(28) NOT NULL,   -- AVAILABLE|RESERVED|OCCUPIED|
                                             -- EXPIRED_RETURN_PENDING|MAINTENANCE
  current_alloc_id   UUID,                   -- NULL unless RESERVED/OCCUPIED/EXPIRED
  ir_occupied        BOOLEAN     NOT NULL DEFAULT FALSE,
  door_closed        BOOLEAN     NOT NULL DEFAULT TRUE,
  fault_code         VARCHAR(32),            -- SOLENOID_JAM|IR_DRIFT|DOOR_AJAR
  version            BIGINT      NOT NULL DEFAULT 1,
  PRIMARY KEY (locker_bank_id, compartment_id),
  UNIQUE (locker_bank_id, door_index)
);
CREATE INDEX idx_comp_avail ON compartments (locker_bank_id, status, size_tier)
  WHERE status = 'AVAILABLE';

-- 3. Virtual Capacity Reservations (Checkout T-2 Days promise)
CREATE TABLE capacity_reservations (
  locker_bank_id    UUID         NOT NULL,
  reservation_id    UUID         NOT NULL,
  order_id          VARCHAR(64)  NOT NULL,
  size_tier         VARCHAR(4)   NOT NULL,   -- Estimated tier from catalog dims
  promised_date     DATE         NOT NULL,   -- Expected courier delivery date
  status            VARCHAR(20)  NOT NULL,   -- PROMISED|FULFILLED|REDIRECTED|CANCELLED
  idempotency_key   VARCHAR(128) NOT NULL,
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (locker_bank_id, reservation_id),
  UNIQUE (locker_bank_id, idempotency_key)
);

-- 4. Package Allocations (Physical custody binding at drop-off)
CREATE TABLE package_allocations (
  locker_bank_id    UUID         NOT NULL,
  allocation_id     UUID         NOT NULL,
  compartment_id    UUID         NOT NULL,
  tracking_id       VARCHAR(64)  NOT NULL,
  customer_id       UUID         NOT NULL,
  pickup_group_id   UUID,                    -- Links multi-box orders
  pin_hash          BYTEA        NOT NULL,   -- Salted HMAC/Argon2 hash (no plaintext)
  totp_key_version  INT          NOT NULL,
  status            VARCHAR(28)  NOT NULL,   -- ASSIGNED|DROPPED|PICKED_UP|
                                             -- EXPIRED|RETURNED
  dropped_at        TIMESTAMPTZ,
  expires_at        TIMESTAMPTZ,             -- dropped_at + 72h (store-hours adjusted)
  picked_up_at      TIMESTAMPTZ,
  PRIMARY KEY (locker_bank_id, allocation_id),
  UNIQUE (locker_bank_id, tracking_id)
);
CREATE INDEX idx_alloc_expiry ON package_allocations (expires_at, status)
  WHERE status = 'DROPPED';

-- 5. Custody Audit Events (Append-only, synced from Edge & Cloud)
CREATE TABLE custody_audit_events (
  locker_bank_id    UUID         NOT NULL,
  edge_seq_no       BIGINT       NOT NULL,   -- Monotonic per-kiosk sequence!
  event_id          UUID         NOT NULL,
  compartment_id    UUID,
  allocation_id     UUID,
  actor_type        VARCHAR(16)  NOT NULL,   -- COURIER|CUSTOMER|SYSTEM|TECH
  event_type        VARCHAR(32)  NOT NULL,   -- DOOR_POP|DROP_CONFIRMED|PICKUP_BLE|
                                             -- PICKUP_PIN|TAMPER_ALARM|EXPIRED
  sensor_snapshot   JSONB        NOT NULL,   -- {ir: true, reed: closed, ms: 4200}
  occurred_at       TIMESTAMPTZ  NOT NULL,
  PRIMARY KEY (locker_bank_id, edge_seq_no)
);
```

---

## 5. API & System Interface Contract

All mutating cloud APIs require `Authorization: Bearer <JWT>` (or kiosk mTLS client cert) and an `Idempotency-Key` header for retry safety.

### 1. Checkout Locker Search & Eligibility
```http
POST /v1/lockers/search
```
**Request:**
```json
{
  "lat": 47.6205,
  "lon": -122.3493,
  "radius_km": 3.0,
  "package_dims_mm": { "w": 240, "h": 180, "d": 120, "weight_g": 1800 },
  "expected_delivery_date": "2026-12-23"
}
```
**Response (`200 OK`, `< 150ms` p99):**
```json
{
  "candidates": [
    {
      "locker_bank_id": "bank_sea_0412",
      "name": "Whole Foods Market - Denny Way",
      "distance_m": 420,
      "eligible_tier": "M",
      "availability_status": "AVAILABLE",
      "operating_hours_today": "07:00-22:00"
    }
  ]
}
```

### 2. Reserve Virtual Locker Capacity (Checkout Promise)
```http
POST /v1/reservations
Idempotency-Key: res_ord_9981234
```
**Request:**
```json
{
  "locker_bank_id": "bank_sea_0412",
  "order_id": "ord_9981234",
  "size_tier": "M",
  "promised_date": "2026-12-23"
}
```
**Response (`201 Created`):** Returns `{ "reservation_id": "res_8841", "status": "PROMISED" }`.

### 3. Courier Batch Drop-Off Scan (Dynamic Physical Assignment)
```http
POST /v1/kiosks/{locker_bank_id}/dropoff-sessions/{session_id}/scan
Idempotency-Key: drop_trk_TBA881203
```
**Request:**
```json
{
  "tracking_id": "TBA881203",
  "measured_dims_mm": { "w": 265, "h": 190, "d": 135, "rotatable": true },
  "override_reason": null
}
```
**Response (`200 OK`):**
```json
{
  "action": "ASSIGN_DOOR",
  "allocation_id": "alloc_55201",
  "compartment_id": "comp_019",
  "door_index": 19,
  "allocated_tier": "M",
  "upgraded_from_tier": null
}
```
*(If the courier taps "Too Big" or "Door Jammed", the handheld retries with `"override_reason": "OVERSIZED"` or `"DOOR_FAULT"` to trigger immediate cascaded reassignment.)*

### 4. Mint Short-Lived Offline BLE Unlock Token (Customer Mobile App)
```http
POST /v1/allocations/{allocation_id}/ble-token
```
**Response (`200 OK`):**
```json
{
  "payload_b64": "eyJiYW5rX2lkIjoiYmFua19zZWFfMDQxMiIsImRvb3IiOjE5LCJleHAiOjE3OTgwODk2MDB9",
  "ecdsa_signature": "MEUCIQDf9a...8kL==",
  "expires_at": "2026-12-24T18:00:00Z"
}
```
*(App fetches this token once it has connectivity; at the kiosk, the phone transmits it directly over BLE GATT—zero kiosk internet required.)*

### 5. Kiosk-to-Cloud Monotonic Telemetry & Custody Sync (MQTT over mTLS)
```json
// Topic: kiosks/bank_sea_0412/events
{
  "locker_bank_id": "bank_sea_0412",
  "edge_seq_no": 48291,
  "event_type": "PICKUP_BLE_OFFLINE",
  "allocation_id": "alloc_55201",
  "compartment_id": "comp_019",
  "sensor_snapshot": { "door_closed": true, "ir_occupied": false, "open_ms": 6400 },
  "occurred_at": "2026-12-23T19:14:22Z",
  "tpm_sig": "9f2a8b..."
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into two cooperating worlds: a **Cloud Control & Logistics Plane** (geo-discovery, forecasting, ACID bank shards, expiry/return orchestration) and 50,000 **Edge-Autonomous Physical Kiosks** connected via persistent mTLS MQTT channels.

```text
  [Checkout / App]        [Courier Handheld]         [Customer at Kiosk]
         |                        |                    (PIN / QR / BLE)
         v                        v                           |
  +------+------------------------+-------+                   |
  |       API Gateway / Auth / Rate       |                   |
  +---+---------------+---------------+---+                   |
      |               |               |                       |
      v               v               v                       |
+-----+-------+ +-----+-------+ +-----+-------+               |
| Geo Search  | | Allocation  | | Expiry &    |               |
| & Forecast  | | & Custody   | | Return Svc  |               |
| (Redis H3)  | | Service     | | (Scheduler) |               |
+-----+-------+ +-----+-------+ +-----+-------+               |
      ^               |               |                       |
      |               v               v                       |
      |         +-----+---------------+-----+                 |
      |         | Sharded PG (by bank_id)   |                 |
      |         | (Compartments + Outbox)   |                 |
      |         +-------------+-------------+                 |
      |                       | CDC / Relay                   |
      |                       v                               |
      |         +-------------+-------------+                 |
      +---------+     Kafka Event Bus       |                 |
                +-------------+-------------+                 |
                              |                               |
                              v                               |
                +-------------+-------------+                 |
                |  IoT Gateway (MQTT mTLS)  |                 |
                +-------------+-------------+                 |
                              | (WAN: LTE / Wi-Fi — may drop!) |
  ============================+===============================+========
  PHYSICAL EDGE KIOSK         v                               v
                +-------------+-------------------------------+-------+
                | Edge Controller (SQLite WAL + TPM Crypto + 3D Fit)  |
                +-------------------------+---------------------------+
                                          | RS-485 / CAN Bus
                +-------------------------+---------------------------+
                | Hardware Bus: Solenoid Latches | IR Arrays | Tamper |
                +-----------------------------------------------------+
```

### Write Path Walkthrough (End-to-End Parcel Journey)
1. **Checkout Promise (T-2 Days):** Customer selects a nearby locker. The **Allocation Service** verifies virtual forecasted capacity for `(bank_id, tier, promised_date)`, writes a `capacity_reservations` row in the bank's PostgreSQL shard, and updates the Redis availability counter via Outbox/Kafka.
2. **Pre-Arrival Manifest Sync (T-1 Hour):** As the courier van departs the delivery station, the Cloud pushes the stop's parcel manifest (tracking IDs, measured box dimensions, and customer token hashes/TOTP metadata) to the kiosk over MQTT (and caches an encrypted backup on the courier's handheld).
3. **Courier Drop-Off (T0):** Courier authenticates at the kiosk, starting an exclusive drop-off session. On each parcel scan, the **Edge Controller** selects the tightest healthy `AVAILABLE` compartment using 3D best-fit, actuates that single solenoid latch, waits for `ir_occupied == true && door_closed == true`, commits `OCCUPIED` locally in SQLite, and emits a signed `DROP_CONFIRMED` event to Cloud MQTT. Cloud updates Postgres and sends the customer's Pickup PIN + BLE push notification.
4. **Customer Pickup (T+18 Hours):** Customer taps "Unlock" via BLE or types their 6-digit PIN on the kiosk touchscreen. The Edge Controller verifies the signature/hash locally (`< 100ms`), pops the solenoid, confirms `ir_occupied == false && door_closed == true`, revokes the credential, transitions the compartment back to `AVAILABLE`, and streams `PICKUP_CONFIRMED` to Cloud.

### Read Path Walkthrough (Checkout Locker Discovery)
1. Checkout UI calls `POST /v1/lockers/search` with customer coordinates, cart dimensions, and estimated delivery date.
2. **Geo Search Service** maps `(lat, lon)` to H3 cells (resolution 8 + neighbors), queries **Redis Cluster** (`< 10ms`) for all active banks within `radius_km`, filters out banks closed at delivery/pickup or offline (`last_heartbeat > 15m`), checks forecasted virtual availability for the required size tier on `expected_delivery_date`, and returns the top 10 banks ranked by distance and availability confidence—never touching PostgreSQL.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline flow looks straightforward on paper, yet five physical-world failure modes break naive locker systems immediately. Below is how we engineer each one cleanly.

---

### Deep Dive 1: 3D Best-Fit Bin Allocation & Predictive Capacity Forecasting

#### The Bottleneck & Failure Scenario
Checkout happens 48 hours before delivery, when two critical variables are still unknown:
1. **Future Dwell-Time Uncertainty:** A 60-door bank might be 95% full right now at 6 PM Monday, yet historical data shows 35 packages will be picked up before the courier arrives Wednesday at 11 AM. Rejecting Monday checkouts wastes massive capacity; over-promising causes the courier to hit a wall of zero empty doors on Wednesday.
2. **Physical Dimension Drift & Hardware Faults:** Catalog item dimensions (`200x150x80mm`) often balloon after warehouse protective packaging (`260x200x130mm`), pushing a promised `S` parcel into `M`. Worse, two `M` doors might break overnight. A rigid 1:1 pre-assignment collapses on contact with physical reality.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Hard-Lock Physical Door at Checkout** | 100% guarantee of exact door at drop-off. | Wastes >50% of fleet capacity (doors sit empty during 2-day transit); breaks if box is oversized or door jams. | Short-hold (<30 min) quick-commerce pickup only. |
| **B. Unbounded Promise (FCFS at Drop-Off)** | Maximum checkout conversion. | Frequent "bank full" delivery failures; angry customers; wasted courier trips. | Never at Amazon/Walmart scale. |
| **C. Two-Phase: Predictive Virtual Capacity (T-2d) + Dynamic 3D Best-Fit & Cascading Overflow (T0)** | Achieves 80–85% utilization with <0.5% overflow rate; handles packaging variance and broken doors gracefully. | Requires dwell-time survival model, tier-fungibility math, and overflow routing logic. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Phase 1 — Checkout Predictive Capacity Equation (Virtual Pool):**
   For each `(locker_bank_id, size_tier, date D)`, a forecasting worker updates a 7-day availability vector in Redis every 5 minutes using a per-bank survival curve `P_remain(t)` (e.g., 55% picked up within 24h, 85% within 48h, 100% cleared by 72h):
   ```text
   Free(tier, D) = HealthyDoors(tier)
                 - SUM(Active_i * P_remain(D - dropped_at_i))
                 - ConfirmedPromises(tier, D)
                 - SafetyBuffer(tier)    // e.g., max(2 doors, 10% headroom)
   ```
   **Upward Fungibility Rule:** An `S` promise may borrow from surplus `M` capacity (`Free(S) + surplus(M)`), and `M` from `L`, but we cap borrowing from `XL` (preserving at least 2 `XL` doors exclusively for bulky parcels).

2. **Phase 2 — Courier Arrival 3D Best-Fit & Cascading Overflow Ladder:**
   When the courier scans a box with actual warehouse-measured dimensions `(w, h, d)`:
   - Apply a **15mm finger-clearance & grip margin** on each axis so customers can actually pull the box out!
   - Test all **6 orthogonal rotations** (or 2 yaw-only rotations if `this_side_up = true`) against every healthy `AVAILABLE` compartment's internal `(W, H, D)`.
   - Score candidates by **Tightest Volume Fit**: `min(V_compartment - V_package)` with a tie-breaker favoring lower/mid ergonomic rows (waist-height doors reduce courier bend fatigue and improve ADA accessibility when customer flags accessibility preference).

```text
[Courier Scans Parcel (w,h,d)]
              |
              v
  (1) Exact-Tier 3D Best-Fit   --Found--> Pop Door & Commit OCCUPIED
              | None / Courier taps "Too Big" or "Door Jammed"
              v
  (2) Cascading Tier Upgrade   --Found--> Pop Next Tier Up (S->M->L)
      (Respect XL reserve cap)            (Mark jammed door MAINTENANCE)
              | Bank Full (0 fitting doors)
              v
  (3) Nearby Bank Redirect     --Found--> Auto-transfer reservation to
      (< 1.5 km partner bank)             sibling bank + notify customer
              | All Nearby Full
              v
  (4) Hold / Next-Day Reattempt --------> Return to depot; priority slot T+1
```

---

### Deep Dive 2: Edge-Autonomous Physical Kiosk Architecture

#### The Bottleneck & Failure Scenario
Lockers operate in hostile network environments: underground parking garages, steel-walled grocery stores, and rural convenience stops where LTE drops for hours. If a customer walks up at 6:30 PM during a cell tower outage and enters their 6-digit PIN—or taps "Open Locker" in the mobile app—a cloud-dependent kiosk throws a spinner and locks the customer out of their own package. Yet naively syncing plaintext PINs to a local database on an unattended kiosk exposes every package in the cabinet if an attacker pulls the SSD.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Thin Cloud-Dependent Kiosk** | Simple edge firmware; centralized auth logic. | Any LTE/Wi-Fi blip locks out customers and halts courier drop-offs. | Unacceptable for physical retail. |
| **B. Sync Plaintext PINs to Edge DB** | Works offline effortlessly. | Disk theft or local root exploit exposes all active customer pickup codes. | Unacceptable security risk. |
| **C. Edge-Autonomous Kiosk: Salted PIN Hashes + TPM-Backed TOTP/HMAC + Signed BLE Unlock Tokens** | 99.99% offline pickup availability; zero plaintext secrets on disk; works even if kiosk is offline for 48h. | Requires TPM key rotation, BLE GATT protocol, and monotonic offline reconciliation. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Hardware Root of Trust (TPM 2.0 + SQLCipher):** Every kiosk boots verified signed Linux firmware (Secure Boot) with an embedded TPM 2.0 chip holding its unique mTLS device certificate and SQLCipher disk-encryption key.
2. **Offline-Capable PIN / QR Authentication:**
   - When a package is allocated, Cloud derives a 6-digit pickup code using a per-bank epoch key (`HMAC-SHA256(bank_epoch_key, allocation_id || nonce)`), notifies the customer, and pushes only the **salted hash** (`HMAC-SHA256(salt, pin)`) to the kiosk's encrypted SQLite DB.
   - Even if the kiosk is offline *at the exact moment of courier drop-off*, the Edge Controller derives the deterministic offline pickup code using its TPM-sealed `bank_epoch_key` and passes the opaque reference back via the courier's LTE handheld so Cloud still texts the customer the exact same 6-digit PIN!
3. **Offline-Capable One-Tap BLE Unlock (Zero Kiosk Internet Needed):**
   - Even if the kiosk has been completely offline for 24 hours, the customer's **smartphone** usually has cellular data (or pre-fetches the token in the parking lot).
   - The app fetches a cloud-signed **ECDSA BLE Unlock Token** `{bank_id, compartment_id, allocation_id, exp, nonce, sig}`.
   - Standing in front of the locker, the app connects over BLE GATT, performs a lightweight challenge-response (anti-replay), and sends the token. The kiosk verifies the cloud's pinned public key signature locally, checks `nonce` against its local spent-token table, verifies the compartment is still `OCCUPIED`, and actuates the solenoid in `< 300ms`.

```text
 [Customer Phone (Has LTE)]       [Edge Kiosk (WAN OFFLINE!)]
             |                                 |
 (Pre-fetch signed BLE token                   |
  from Cloud w/ ECDSA sig)                     |
             |                                 |
             +-- BLE GATT: Connect/Challenge ->|
             |<- Random 128-bit Kiosk Nonce ---+
             |                                 |
             +-- Signed BLE Token + Proof ---->|
             |                                 | 1. Verify Cloud ECDSA Sig
             |                                 | 2. Check exp & nonces
             |                                 | 3. SQLite: Mark PICKED_UP
             |                                 | 4. RS-485: Pop Solenoid #19
             |<- "Door #19 Open! Grab Box" ----+
             |                                 | 5. Append edge_seq_no WAL
                                               |    (Syncs on WAN return)
```

---

### Deep Dive 3: Strict Compartment State Machine & Physical Sensor Reconciliation

#### The Bottleneck & Failure Scenario
Software engineers assume `openDoor()` means a package was placed or removed. Physical hardware violently disagrees:
- A courier pops Door #19, gets distracted by a phone call, slams the door empty, and moves on. If we blindly commit `OCCUPIED`, the customer walks to an empty steel box!
- A customer opens Door #19, grabs their box, and walks away leaving the door wide open (`door_closed == false`). Assigning a new parcel to an unlatched door invites theft.
- A sticky solenoid jams on command, or a piece of cardboard debris blocks the IR beam on an empty door ("ghost occupancy").

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Command-Driven State (No Sensor Gating)** | Minimal hardware cost; simple state transitions. | Rampant empty-box disputes, unlatched doors, and broken latches assigned to couriers. | Cheap legacy lockers only. |
| **B. Camera-Only CV Verification** | Rich visual evidence. | High edge GPU cost, privacy issues, fails in dark compartments. | Supplementary dispute audit only. |
| **C. Sensor-Gated Finite State Machine + Automated `MAINTENANCE` Quarantine** | Real-time physical truth (`reed + IR` sensors); auto-isolates hardware faults before couriers hit them; clean audit trail. | Requires sensor debounce logic, timeout timers, and field-tech maintenance workflows. | **Chosen Approach**. |

#### Concrete Mechanics
Every compartment obeys a strict, sensor-verified state machine enforced locally on the Edge Controller and mirrored authoritatively in PostgreSQL:

```text
                    +-------------------------------------------+
                    | (Door closed + IR empty after pickup/ret) |
                    v                                           |
              +-----------+  Courier Scan   +----------+        |
              | AVAILABLE +---------------->| RESERVED |        |
              +-----+-----+                 +----+-----+        |
                    |                            |              |
                    |                  (IR=1 AND Door=Closed)   |
                    |                            v              |
                    |                       +----------+        |
                    |                       | OCCUPIED +--------+
                    |                       +----+-----+ (Customer
                    |                            |        Pickup)
                    |                     (72h Unclaimed)
                    |                            v
                    |               +-------------------------+
                    |               | EXPIRED_RETURN_PENDING  +-+
                    |               +------------+------------+ |
                    |                            | (Courier     |
                    |                            |  Return Pull)|
                    | (Hardware Fault / Jam /    |              |
                    |  Door Ajar > 120s / Ghost  v              |
                    |  IR from ANY state)  +-------------+      |
                    +--------------------->| MAINTENANCE |      |
                                           +------+------+      |
                                                  |             |
                                    (Field Tech Reset + Self-Test)
                                                  +-------------+
```

Key physical-digital guardrails:
1. **Two-Signal Commit Gate:** Transitioning `RESERVED -> OCCUPIED` strictly requires: `door_opened -> ir_occupied == true -> door_closed == true` within a 90-second drop-off timeout. If the courier closes an empty door (`ir_occupied == false`), the kiosk plays an error chime, reverts to `AVAILABLE`, and refuses to confirm the drop.
2. **Door-Ajar Escalation:** After a customer pickup (`ir_occupied` drops `true -> false`), the door must latch within 45s. At 45s, the kiosk sounds an audio prompt ("Please close door #19"). At 120s, the compartment transitions to `MAINTENANCE` (preventing new deliveries into an open door) and alerts the store attendant; if someone later latches it and IR confirms empty, an automated self-check restores it to `AVAILABLE`.
3. **Ghost Occupancy & Solenoid Fault Auto-Quarantine:** If an `AVAILABLE` door's IR array reads `occupied` continuously for > 60s (debris or forgotten personal item) or a solenoid fails to release the reed switch within 500ms of actuation (2 retries), the Edge Controller atomically transitions the door to `MAINTENANCE`, decrements `HealthyDoors(tier)` in Redis, and opens a field-technician repair ticket.

---

### Deep Dive 4: Courier Batch Drop-Off & Multi-Courier Contention

#### The Bottleneck & Failure Scenario
During the 11:00 AM–2:00 PM wave, a single van arrives with 40–50 parcels for one busy apartment locker bank. Three operational walls hit immediately:
1. **Latency Wall:** Making synchronous cloud HTTP calls per scan over shaky basement LTE turns 45 drops into a 12-minute ordeal, killing courier stops-per-hour KPIs.
2. **Cross-Slotting Human Error:** Popping 10 doors at once lets a hurried courier accidentally put Customer A's parcel in Door #12 (assigned to Customer B), triggering a catastrophic privacy & delivery swap!
3. **Contention:** Two couriers (or a customer trying to pick up while a courier is loading) compete for the same touchscreen and physical bank.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous Cloud RPC Per Scan** | Simple edge logic. | Fails in dead zones; 1–3s lag per scan kills courier throughput. | Low-volume rural drops only. |
| **B. Bulk Pop All Assigned Doors at Once** | Fastest raw hardware pop. | Massive human cross-slotting error rate; open doors obstruct aisles and invite theft. | Never in production. |
| **C. Pre-Fetched Batch Manifest + Exclusive Session Lease + Local Scan-Pop-Close Pipelining** | `< 100ms` local scan-to-pop; zero cross-slotting (1 door open at a time); works offline via handheld BLE bridge. | Requires local manifest cache and graceful customer-screen preemption. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Exclusive Kiosk Session Lease:** When the courier scans their badge (or pairs via handheld BLE), the Edge Controller acquires a 10-minute renewable `COURIER_SESSION` lease. Any active customer screen finishes cleanly (or shows *"Courier delivery in progress — back in ~2 min"*), and a second arriving courier enters a local queue.
2. **One-Door-at-a-Time Pipelining:** With the stop manifest pre-loaded into Edge SQLite (via MQTT or pushed over BLE from the courier's handheld if the kiosk WAN is down), the loop runs entirely locally:
   - Courier scans Parcel #1 barcode -> Edge runs local 3D best-fit (`< 20ms`) -> pops **only Door #19** and flashes its green LED bezel.
   - Courier places parcel and shuts Door #19 -> RS-485 confirms `ir_occupied == true && door_closed == true` -> Edge commits `OCCUPIED` to SQLite WAL and immediately unlocks scanning for Parcel #2.
   - Throughput reaches **~5 seconds/parcel** (45 parcels in under 4 minutes) with **zero cross-slotting errors**.
3. **Instant Frictionless Escape Hatches:** On the handheld screen, two one-tap buttons handle physical surprises without aborting the batch:
   - `"Doesn't Fit"` -> Reverts Door #19 to `AVAILABLE`, bumps required tier (`S -> M`), and immediately pops the next larger door.
   - `"Door Broken / Occupied"` -> Quarantines Door #19 to `MAINTENANCE` (`DOOR_FAULT` / `GHOST_OCCUPIED`) and pops the next healthy match.

---

### Deep Dive 5: Unclaimed Expiry (3-Day Window) & Automated Return-Pickup Workflow

#### The Bottleneck & Failure Scenario
Unclaimed packages are locker poison: if 12% of customers forget their parcels for two weeks, the locker bank locks up and checkout availability collapses. Yet enforcing a strict 3-day expiry introduces a brutal distributed race condition: what if the Cloud Expiry Job expires `alloc_55201` at `18:00:00` while the kiosk is offline—and the customer unlocks the door via BLE at `18:02:00`? If the system blindly issues a refund and dispatches a return courier, we lose both the merchandise and the refunded cash!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dedicated On-Demand Return Van per Expired Parcel** | Frees compartments within 1–2 hours. | Astronomically expensive logistics cost per return. | Perishable/cold-chain groceries only. |
| **B. Passive Eviction Only When Bank Hits 100%** | Generous customer grace period. | Unpredictable capacity forecasts; angry customers when sudden evictions happen. | Small private office mailrooms. |
| **C. Sharded Expiry Scheduler + Edge-Revoked Grace Cutoff + Piggybacked Return-First Courier Sessions** | Predictable 3-day turnover; near-zero incremental return transport cost; zero offline split-brain refunds. | Requires strict conflict resolution rules and courier workflow ordering. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Store-Hours-Aware Countdown & Smart Reminders:**
   - Upon `DROP_CONFIRMED`, set `expires_at = dropped_at + 72h`, snapped forward to the store's next open window (never expiring at 2 AM inside a locked grocery store).
   - Emit reminder events at `T-24h` and `T-6h`. If the bank's 48-hour forecast utilization is `< 75%`, offer a 1-tap `"+24h Extension"` in the app to cut return costs.
2. **Atomic Expiry & Piggybacked Reverse Logistics:**
   - A shard-local **Expiry Scheduler** (`SELECT ... FOR UPDATE SKIP LOCKED WHERE expires_at <= NOW()`) transitions `OCCUPIED -> EXPIRED_RETURN_PENDING` and sends a signed `REVOKE_TOKEN(alloc_55201)` command to the kiosk.
   - **Never refund on expiry alone!** Refund issuance waits strictly for physical **Return-Pull Confirmation** (`RETURNED`) by the courier—preventing fraud and offline race losses.
   - **Return-First Courier Piggybacking:** The Return-Pickup Orchestrator attaches all `EXPIRED_RETURN_PENDING` parcels at `bank_sea_0412` to the **next inbound delivery courier's manifest** for that bank (zero extra van stops!). When that courier starts their drop-off session, the kiosk pops all expired doors **first** so the courier removes stale boxes, immediately freeing those exact compartments for the new inbound parcels they are about to load!

```text
[T+72h Expiry Scheduler]
         |
         +--> Cloud DB: OCCUPIED -> EXPIRED_RETURN_PENDING
         +--> MQTT Command: REVOKE_CUSTOMER_TOKEN (alloc_55201)
         +--> Append to Next Delivery Courier's Stop Manifest
                       |
                       v (Next Courier Arrives at Kiosk)
         +--> Step 1 (Return-First): Pop Expired Doors -> Courier Scans Out
         |      -> Door confirmed EMPTY -> Compartment = AVAILABLE!
         |      -> Emit RETURNED -> Trigger Customer Refund & Inventory Credit
         |
         +--> Step 2 (Inbound Drop): Reuse freed doors for new boxes!
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Kiosk LTE/Wi-Fi Outage (24+ Hours)** | Customers locked out; couriers can't drop parcels. | **Edge-Autonomous Mode:** Customers unlock locally via pre-synced PIN hashes or phone-fetched ECDSA BLE tokens. Arriving courier's LTE handheld acts as an **authenticated BLE store-and-forward relay**, downloading new manifests to the kiosk and uploading queued `edge_seq_no` audit logs back to Cloud. |
| **Offline Pickup vs. Cloud Expiry Split-Brain** | Customer picks up parcel offline right after cloud marks it expired -> erroneous refund + phantom return job. | **Edge Physical Authority Rule:** Cloud never issues refunds until `RETURNED` scan. When kiosk reconnects and replays `edge_seq_no` containing `PICKUP_BLE_OFFLINE` (with valid cryptographic proof + IR transition), Cloud deterministically resolves `EXPIRED_RETURN_PENDING -> PICKED_UP` and cancels the return job. |
| **Local Power Outage at Store** | Solenoids lose power; SQLite corruption; theft risk if doors fail open. | **Fail-Secure Latches + On-Board UPS (30–60 min):** Doors stay mechanically locked without power. UPS gives the SBC time to flush SQLite WAL, send a `POWER_LOSS` MQTT distress event, pause new checkout promises, and shut down cleanly. |
| **Bad Edge Firmware OTA Update** | Bricks 50,000 physical steel kiosks requiring truck rolls. | **Immutable A/B RootFS + Watchdog + Canary Rings:** Deploy in rings (`0.1%` lab -> `1%` -> `10%` -> `100%`). If a newly booted partition fails to pass hardware self-test and mTLS MQTT check-in within 5 minutes, the hardware watchdog auto-reverts bootloader to Partition A. |
| **Forecast ML Service Outage** | Checkout cannot estimate T+2d availability -> locker option disappears. | **Circuit Breaker + Deterministic Fallback:** Fall back immediately to a conservative rule-based formula using live `AVAILABLE` counts + fixed 30% daily turnover assumption, keeping checkout conversion alive with safe overbook bounds. |

### Resiliency & Physical Security Patterns
- **Thundering-Herd Reconnect Jitter:** After a regional ISP outage, 10,000 kiosks reconnecting simultaneously will DDoS the MQTT broker. Enforce exponential backoff with full jitter (`rand(0, min(300s, 2^attempt))`) and regional broker connection-rate shaping.
- **Anti-Tamper & Brute-Force Defense:** Five consecutive failed PIN entries trigger exponential touchscreen lockout (15 min) and silently flag the attempt. Chassis vibration/pry sensors immediately fire a Priority-0 MQTT tamper alert, capture a local camera burst to the ring buffer, and alert on-site retail staff.
- **Emergency Mechanical Override:** Every bank includes a concealed physical master keyway (audited by an internal micro-switch that logs `PHYSICAL_OVERRIDE`) for fire-marshal compliance or total controller board failure.

### Observability & Golden SLIs
- **Customer & Logistics SLIs (Alerting Thresholds):**
  - *Pickup Unlock Success Rate:* `> 99.95%` (tracked separately for online vs. offline BLE/PIN).
  - *Courier Overflow / Redirect Rate:* `< 0.5%` of promised deliveries (spikes indicate forecast model drift or sudden warehouse packaging changes).
  - *Scan-to-Door-Pop Latency:* `< 300ms` p99.
  - *Hardware Health:* Fleet offline `%` (`> 2%` in a region pages NetOps), solenoid jam rate per 10K cycles (predicts wear before failure), and `MAINTENANCE` compartment ratio (`> 5%` in one bank triggers proactive field-tech dispatch).
- **End-to-End Traceability:** Correlate every step (`reservation_id -> tracking_id -> allocation_id -> edge_seq_no`) so support can inspect the exact physical timeline (drop IR reading, pickup auth method, door open duration in ms) during any missing-package claim.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if a courier arrives at an offline kiosk whose local manifest was never synced before the outage?**
> The courier's mobile handheld app downloads the full route's encrypted, cloud-signed **Offline Stop Manifest** (parcel dimensions, expected reservations, and bank-key-derived pickup token metadata) over Wi-Fi at the delivery depot before departing. At the offline kiosk, the handheld pairs over BLE, authenticates via mutual certificates, transfers the stop manifest locally, runs the full drop-off session, and carries the kiosk's signed `DROP_CONFIRMED` and offline `PICKUP` audit events back out to cellular coverage as a **data mule**.

**Q2: How do you stop a customer from grabbing a $1,000 laptop, closing the door, and claiming "the compartment was empty when I opened it"?**
> We never rely on a single signal. Every allocation binds an immutable, TPM-signed chain-of-custody bundle: (1) warehouse scale weight + courier drop scan, (2) kiosk IR/ToF occupancy transition (`empty -> occupied`) and optional weight-plate delta at drop-off, (3) continuous `door_closed == true` telemetry with zero tamper events during dwell time, (4) IR transition (`occupied -> empty`) during the authenticated customer unlock, and (5) a 15-second edge camera clip triggered on door open/close (uploaded to S3 on dispute).

**Q3: How do you handle a multi-box order (e.g., 1 customer order shipped in 3 separate boxes) at the same locker bank?**
> Attach a shared `pickup_group_id` (and `customer_id`) across all three `package_allocations`. Each box gets its own optimal 3D compartment (so 2 Small + 1 Large don't force an XL slot). When the customer authenticates once with a single consolidated PIN or BLE tap, the Edge Controller displays *"You have 3 packages"* and pops their doors sequentially (or lets them tap "Open Next" as they grab each box), preventing them from leaving boxes behind.

**Q4: Can you support label-free customer returns using the same locker bank without starving delivery capacity?**
> Yes—allocate a dynamic virtual sub-quota per bank (`RETURN_QUOTA`, e.g., 10% of `M/L` capacity, expandable during low-utilization periods). A customer initiating a return reserves a same-day return slot, scans their return QR code at the kiosk, and places the item inside a 3D best-fit door, transitioning it `AVAILABLE -> OCCUPIED_RETURN_DROPPED` (confirmed via IR + latch close). That compartment is automatically added to the next delivery courier's **Return-First** manifest so it is swept out on the very next van visit.

**Q5: How do store operating hours (e.g., 7 AM–10 PM) vs. 24/7 outdoor lockers affect checkout promises and 3-day expiry?**
> Each `locker_bank` stores its IANA timezone, weekly `operating_hours`, and holiday overrides. At checkout, the UI explicitly displays store hours and flags banks closing soon. For the 3-day pickup window, `expires_at = dropped_at + 72h` is adjusted forward to guarantee at least 3 full *accessible* store-open windows and never expires overnight when the store is locked—avoiding unfair returns and frustrated customers.

**Q6: How do you prevent cascading "hot-spot" locker starvation in dense downtown apartment buildings during Prime Day / Holiday peaks?**
> Combine three levers: (1) **Dynamic Dwell-Time Incentives** (offer a $1 digital credit for pickups within 12 hours at banks >85% forecasted load), (2) **Shortened Peak Pickup Window** (dynamically tighten new checkout promises from 72h to 48h at saturated banks, disclosed upfront at checkout), and (3) **Smart Geo-Steerage** in the Checkout Search ranker (lightly down-rank >90% full banks in favor of a 200m-away sibling bank at 40% load).

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Fleet Scale & Hot Core** | 50K banks / 3M+ compartments (~3 GB state, ~200 MB Redis geo-cache); hard part is 50K flaky edge nodes, not cloud QPS. |
| **Primary DB & Sharding** | **PostgreSQL sharded by `locker_bank_id`** (single-shard ACID locks per bank) + **Redis H3/Geo** for `< 10ms` checkout search. |
| **Two-Phase Allocation** | **T-2d Checkout:** Forecasted virtual capacity (`Healthy - ExpectedActive - Promised - Buffer`). **T0 Arrival:** Local 3D Best-Fit (6 rotations + 15mm margin) + Cascading Overflow (`S->M->L -> Sibling Bank`). |
| **Edge-Autonomous Offline** | Local **SQLite WAL + SQLCipher + TPM 2.0**; offline PIN via salted hashes/TPM TOTP; offline **BLE Unlock** via phone-fetched ECDSA signed token; courier handheld acts as BLE store-and-forward data mule. |
| **Compartment FSM** | `AVAILABLE -> RESERVED -> OCCUPIED -> EXPIRED_RETURN_PENDING -> MAINTENANCE`; gated strictly by **IR occupancy + reed latch** sensors. |
| **Courier Batch Drop-Off** | Exclusive `COURIER_SESSION` lease + pre-fetched manifest + **1-door-at-a-time local pipelining** (`< 100ms` pop, zero cross-slotting). |
| **3-Day Expiry & Returns** | Sharded expiry scheduler revokes customer token -> **Return-First piggybacking** on next delivery courier's stop -> frees doors before loading inbound parcels; refund fires only on physical `RETURNED` scan. |
| **Day-2 Safety & OTA** | Fail-secure latches + UPS; immutable **A/B RootFS OTA** with 5-min watchdog auto-rollback; monotonic `edge_seq_no` resolves offline split-brain deterministically. |
