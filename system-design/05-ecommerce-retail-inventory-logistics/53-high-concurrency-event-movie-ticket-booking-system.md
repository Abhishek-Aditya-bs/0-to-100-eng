# Design a High-Concurrency Event/Movie Ticket Booking System (Ticketmaster / BookMyShow)

> **Target Context:** Concurrency & Reservations (Apple, Salesforce, Walmart, Adobe, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A High-Concurrency Event & Movie Ticket Booking System powers discovery, real-time interactive seat selection, temporary checkout holds, payment collection, and tamper-proof ticket issuance across cinemas, concerts, and stadiums. Unlike ordinary e-commerce—where buying an iPhone decrements a fungible integer counter (`stock = stock - 1`)—numbered-seat ticketing locks **specific, non-fungible physical coordinates** (`Section 104, Row C, Seats 12–13`) under extreme flash-crowd contention. When Taylor Swift's Eras Tour or an IPL Final drops at `10:00:00 AM`, **5,000,000 fans** collide on **70,000 stadium seats** in the exact same second.

Three core architectural tensions make this system notoriously hard at scale:

1. **Zero Double-Booking vs. Single-Event Write Contention:** Strict linearizability per `(event_id, seat_id)` is non-negotiable—two fans can never receive valid tickets for `Row C, Seat 12`. Yet all 70,000 seats of a mega-drop belong to one hot `event_id`, turning naive database row locks into connection-pool exhaustion and multi-seat deadlocks.
2. **Extreme Flash-Crowd Fan-In (71:1) vs. Transactional Survival:** Read-to-write ratios exceed 100:1 on a single venue map, and 5M uncontrolled browsers refreshing simultaneously will flatten any primary database in milliseconds. We must shape demand at the edge via a **Virtual Waiting Room** while serving **500K QPS** of live seat-map reads without touching PostgreSQL.
3. **Temporary Seat Leases vs. Unreliable Asynchronous Payments:** Fans need ~10 minutes to pick payment methods and complete 3DS/UPI challenges, keeping seats off the market. But if a seat lease expires at `10:00` and the external Payment Service Provider (PSP) approves the charge at `10:01`, naive designs either double-book the seat or charge the fan for a seat already sold to someone else.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Event Discovery & Live Seat-Map Browsing:** Browse events/showtimes and render an interactive venue seat map reflecting near real-time seat availability (`AVAILABLE`, `HELD`, `SOLD`, `BLOCKED`).
2. **Fair Admission Control (Virtual Waiting Room):** Absorb massive on-sale spikes at the edge, randomize pre-sale lobby fans fairly, and pace admission into the venue booking funnel.
3. **Atomic Multi-Seat Hold & Contiguous Allocation:** Lock 1–6 specific numbered seats (or request "best available contiguous N seats") exclusively for a 10-minute checkout window, enforcing per-user caps.
4. **Checkout, Payment & Ticket Issuance:** Process idempotent payments via external PSPs, authoritatively transition seats `HELD -> SOLD`, and issue tamper-proof dynamic QR tickets.
5. **Automatic Hold Reclamation & Gate Validation:** Reclaim unpaid expired holds back onto the live seat map within seconds and validate tickets at venue turnstiles—even if stadium WAN internet drops.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **Zero double-bookings** (strict serializability per `(event_id, seat_id)`) and **zero unrefunded orphan charges** on late payment races. |
| **Consistency Model** | **Strong consistency (CP)** for seat holds, commits, and ticket issuance; **eventual consistency (`< 1–2s` lag)** for live seat-map visualization and catalog search. |
| **Availability** | **99.99%** for Event Browse, Waiting Room, and Venue Gate Validation (offline-capable); **99.95%** for Seat Hold & Checkout APIs. |
| **Latency** | Live seat-map fetch: `< 50ms` p99; Seat hold acquire/reject: `< 150ms` p99; Checkout commit: `< 2s` p99 (PSP-bound); Gate scan: `< 50ms`. |
| **Fairness & Anti-Abuse** | Neutralize millisecond-bot timing advantages, enforce strict per-account/card caps (e.g., max 4–6 tickets), and defeat static screenshot ticket resale. |
| **Security & Compliance** | **PCI-DSS scope minimization** (tokenize cards at client/PSP vault); cryptographically signed admission tokens; encrypted TOTP secrets at rest. |

### Out of Scope
- Secondary peer-to-peer ticket resale marketplace and ML-based dynamic surge pricing.
- Building an acquiring bank or card network rail (we integrate with Stripe, Adyen, Razorpay).
- Physical turnstile hardware design (we design the validation protocol, API, and offline sync).

---

## 3. Back-of-the-Envelope Estimations

Consider a platform at **Ticketmaster / BookMyShow** scale (**50M MAU**, 100K active shows/events) hit by a flagship **Taylor Swift / IPL Final mega-drop**: **5,000,000 concurrent fans** fighting for **70,000 numbered stadium seats** sold out in ~15 minutes.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Pre-Sale Waiting Room Surge** | 5M fans joining in final 60s + status heartbeats every 10s | **~83K join QPS; ~500K poll/SSE QPS at edge** |
| **Paced Active Shoppers** | Cap concurrent shoppers inside mega-event funnel | **~25,000–50,000 active shoppers** (~3K–5K admitted/min) |
| **Live Seat-Map Read QPS** | 50K mega-event viewers + 450K browsing movies/other shows | **~500K QPS peak** across seat-map reads |
| **Seat-Hold Write QPS** | 50K shoppers clicking seats (avg 3–5 retries on contention) | **~15K–25K hold attempts/sec** on 1 hot `event_id` |
| **Checkout Commit TPS** | 70K seats / 2.5 seats per order = 28K orders in 15 min | **~31 avg TPS, ~500 peak TPS** (incl. declines/retries) |
| **Compact Seat-Status Bitmask** | 70,000 seats × 2 bits (`AVAIL/HELD/SOLD/BLOCKED`) | **17.5 KB** per stadium (~6 KB gzipped!) |
| **All Active Shows in RAM** | 100K active shows × avg 500 seats × 2 bits (+ overhead) | **~12.5 MB bitmasks** (~2 GB w/ full hold leases) |
| **Static Venue SVG Layout** | 1 stadium geometry map (sections, rows, `(x, y)` paths) | **~200 KB gzipped** (100% CDN-cached) |
| **5-Year Booking & Ticket DB** | 500M bookings/yr × 2 KB + 1.2B tickets/yr × 1 KB × 5 yr | **~11 TB / 5 years** |

### Architectural Implications
- **5M -> 70K (71:1 Contention) Demands an Edge Virtual Waiting Room:** Letting 5M clients hit backend booking pods creates a 99% contention storm that exhausts DB connections and starves legitimate checkouts. Pacing admission to ~25K–50K active shoppers keeps downstream load flat and predictable.
- **500K Read QPS on a 17.5 KB State Forces Complete Read/Write Split:** A 70,000-seat stadium's entire live availability fits in **17.5 KB**—smaller than a profile photo. Serving static SVG geometry from CDN and live 2-bit bitmasks + deltas from Redis/SSE ensures **zero browse traffic ever hits PostgreSQL**.
- **Single Hot `event_id` Breaks Naive DB Sharding:** Sharding Postgres by `event_id` spreads 100K normal movie shows cleanly, but a Taylor Swift drop sends **25K hold attempts/sec** to *one* shard. We must absorb contention in RAM via **Redis atomic Lua leases** (rejecting losers in `< 1ms`) while isolating mega-events onto **dedicated cells/shards** so a stadium drop never degrades Friday-night cinema bookings.

---

## 4. Core Entities & Data Model

Three non-negotiable invariants govern our data model:
1. **Separate Static Topology from Dynamic Show State:** Venue geometry (`venue_layouts`) is immutable and CDN-cached; only per-event seat status mutates.
2. **Monotonic Fencing Tokens:** Every hold/commit carries a strictly increasing `fencing_token` so delayed workers or stale lease holders can never overwrite a newer seat owner.
3. **Database-Enforced Uniqueness as Ultimate Guardrail:** Even if caches split-brain or application code has a bug, a PostgreSQL partial `UNIQUE` index on active tickets makes double-booking physically impossible.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Events, Show Seats, Bookings, Tickets, Outbox** | **Sharded PostgreSQL** (sharded by `event_id`; dedicated shards for Mega-Events) | ACID single-shard transactions across `show_seats` + `bookings` + `tickets` + `outbox`; partial unique indexes enforce zero double-booking. |
| **Seat Leases, 2-Bit Seat Bitmasks, Waiting Room Queue, User Caps** | **Redis Cluster** (co-located per `{event_id}` hash tag) | Single-threaded atomic Lua scripts evaluate multi-seat holds + cap checks in `< 1ms` RAM without DB lock storms; native bitfields (`SETBIT`/`GET`). |
| **Static Venue SVG Maps & Posters** | **S3 + CloudFront / Cloudflare CDN** | Serves 200 KB venue geometries globally with zero origin load. |
| **Event & Showtime Search** | **OpenSearch / Elasticsearch** | Geo-radius, genre, artist, and date filtering decoupled from OLTP shards. |
| **Event Fan-Out & Async Workflows** | **Apache Kafka** | Decouples seat-map delta projection, ticket generation, emails, and compensating refund sagas. |

### Concrete Schema Outline (PostgreSQL, Sharded by `event_id`)

```sql
-- 1. Events / Showtimes (Pinned to immutable static venue layout)
CREATE TABLE events (
  event_id             UUID         PRIMARY KEY, -- Shard Key
  venue_layout_id      UUID         NOT NULL,    -- Points to CDN SVG manifest
  title                VARCHAR(200) NOT NULL,
  on_sale_at           TIMESTAMPTZ  NOT NULL,
  starts_at            TIMESTAMPTZ  NOT NULL,
  status               VARCHAR(20)  NOT NULL,    -- SCHEDULED|ON_SALE|SOLD_OUT
  max_tickets_per_user SMALLINT     NOT NULL DEFAULT 6,
  is_mega_event        BOOLEAN      NOT NULL DEFAULT FALSE
);

-- 2. Show Seats (Authoritative ownership per physical coordinate)
CREATE TABLE show_seats (
  event_id        UUID        NOT NULL,
  seat_id         INT         NOT NULL,  -- Compact 0..69,999 index (matches bitmask!)
  section_id      VARCHAR(32) NOT NULL,
  row_label       VARCHAR(16) NOT NULL,
  seat_number     SMALLINT    NOT NULL,
  price_minor     BIGINT      NOT NULL,  -- Integer minor units (never FLOAT!)
  currency_code   CHAR(3)     NOT NULL,
  status          VARCHAR(16) NOT NULL,  -- AVAILABLE|HELD|SOLD|BLOCKED
  booking_id      UUID,                  -- Current holder/owner
  fencing_token   BIGINT      NOT NULL DEFAULT 0, -- Monotonic write guard
  hold_expires_at TIMESTAMPTZ,
  PRIMARY KEY (event_id, seat_id)
);
CREATE INDEX idx_seats_held_exp ON show_seats (event_id, hold_expires_at)
  WHERE status = 'HELD';

-- 3. Bookings (Checkout state machine, co-located on event_id shard)
CREATE TABLE bookings (
  event_id          UUID         NOT NULL,
  booking_id        UUID         NOT NULL,
  user_id           UUID         NOT NULL,
  status            VARCHAR(24)  NOT NULL, -- HELD|PAYMENT_PENDING|CONFIRMED|
                                           -- EXPIRED|REFUND_REQUIRED|CANCELED
  seat_ids          INT[]        NOT NULL, -- Always stored sorted ascending!
  fencing_token     BIGINT       NOT NULL,
  total_minor       BIGINT       NOT NULL,
  currency_code     CHAR(3)      NOT NULL,
  hold_expires_at   TIMESTAMPTZ  NOT NULL, -- Hard server lease deadline
  payment_intent_id VARCHAR(128),
  idempotency_key   VARCHAR(128) NOT NULL,
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (event_id, booking_id),
  UNIQUE (event_id, idempotency_key)       -- Retry-safe hold & confirm
);

-- 4. Issued Tickets (Belt-and-suspenders anti-double-booking invariant)
CREATE TABLE tickets (
  event_id         UUID        NOT NULL,
  ticket_id        UUID        NOT NULL,
  booking_id       UUID        NOT NULL,
  seat_id          INT         NOT NULL,
  user_id          UUID        NOT NULL,
  totp_secret_enc  BYTEA       NOT NULL,   -- KMS-encrypted 256-bit rotating QR key
  status           VARCHAR(16) NOT NULL,   -- ACTIVE|SCANNED|TRANSFERRED|VOID
  scanned_at       TIMESTAMPTZ,
  PRIMARY KEY (event_id, ticket_id)
);
-- Physically prevents two live tickets from ever existing for the same seat!
CREATE UNIQUE INDEX uq_live_ticket_per_seat
  ON tickets (event_id, seat_id)
  WHERE status IN ('ACTIVE', 'SCANNED');

-- 5. Transactional Outbox (Same shard & ACID TX as bookings/seats)
CREATE TABLE outbox_events (
  event_id      UUID        NOT NULL,
  outbox_id     UUID        NOT NULL,
  topic         VARCHAR(64) NOT NULL,
  payload       JSONB       NOT NULL,
  published_at  TIMESTAMPTZ,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (event_id, outbox_id)
);
```

> **Why `seat_id` is a compact `INT` (`0..N-1`):** Assigning each venue seat a contiguous zero-based integer index allows the exact same `seat_id` to serve as the PostgreSQL composite key, the sorted lock-ordering key, the SVG DOM element ID, and the direct bit offset (`seat_id * 2`) inside the **17.5 KB Redis bitmask**—zero translation tables needed.

---

## 5. API & System Interface Contract

All mutating endpoints require `Authorization: Bearer <UserJWT>` and `Idempotency-Key`. Mega-events additionally require an edge-verified `X-Admission-Token` issued by the Virtual Waiting Room.

### 1. Join Virtual Waiting Room (Edge Admission)
```http
POST /v1/events/{event_id}/queue/join
Authorization: Bearer <UserJWT>
X-Bot-Challenge-Token: <TurnstilePoWToken>
```
**Response (`200 OK`):**
```json
{
  "queue_ticket_id": "qt_88412",
  "phase": "PRE_SALE_LOBBY",
  "position_ahead": null,
  "stream_url": "wss://queue-edge.example.com/v1/stream/qt_88412"
}
```
*(Once admitted, the stream delivers a signed short-lived `admission_token` valid for 15 minutes.)*

### 2. Fetch Live Seat-Map Snapshot & Subscribe to Delta Stream
```http
GET /v1/events/{event_id}/seatmap
```
**Response (`200 OK`, `< 50ms` p99 via Edge/Redis):**
```json
{
  "event_id": "evt_eras_la_n1",
  "layout_svg_url": "https://cdn.example.com/layouts/sofi_v4.svg.gz",
  "seat_count": 70000,
  "state_version": 184920,
  "bitmask_b64": "AAAAVQAAqqo...",
  "delta_sse_url": "https://maps.example.com/v1/events/evt_eras_la_n1/stream?since=184920"
}
```

### 3. Atomically Hold Contiguous Seats (10-Minute Lock)
```http
POST /v1/events/{event_id}/holds
Idempotency-Key: hold_u991_evt1_7f3a
X-Admission-Token: <SignedEd25519JWT>
```
**Request:**
```json
{
  "seat_ids": [14210, 14211, 14212],
  "selection_mode": "EXACT"
}
```
**Response (`201 Created`, `< 150ms` p99):**
```json
{
  "booking_id": "bkg_9012a",
  "status": "HELD",
  "seat_ids": [14210, 14211, 14212],
  "fencing_token": 482911,
  "total_minor": 105000,
  "currency_code": "USD",
  "ui_expires_at": "2026-12-21T10:10:00Z"
}
```
*(If any requested seat is already taken, returns `409 Conflict` with `unavailable_seat_ids` in `< 20ms`.)*

### 4. Confirm Booking & Execute Payment
```http
POST /v1/bookings/{booking_id}/confirm
Idempotency-Key: pay_bkg_9012a_1
```
**Request:**
```json
{
  "event_id": "evt_eras_la_n1",
  "fencing_token": 482911,
  "payment_token_id": "pm_tok_visa_4242"
}
```
**Response (`200 OK` or `202 Accepted` for async 3DS/UPI):**
```json
{
  "booking_id": "bkg_9012a",
  "status": "CONFIRMED",
  "ticket_ids": ["tkt_101", "tkt_102", "tkt_103"]
}
```

### 5. Venue Turnstile Ticket Validation (Online + Offline Fallback)
```http
POST /v1/gate/validate
```
**Request:**
```json
{
  "event_id": "evt_eras_la_n1",
  "qr_payload": "dGt0XzEwMXwxNzM0Nzg1MDAwfDk4Y2Yx...",
  "gate_id": "NORTH_ENTRY_04"
}
```
**Response (`200 OK`, `< 50ms`):** `{ "valid": true, "seat_label": "SEC 104 ROW C SEAT 12" }`

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture isolates **Edge Admission & Read Fan-Out** from the **High-Contention Seat-Hold & Checkout Core**, ensuring 5M waiting fans and 500K map viewers never contend with the 25K admitted buyers transacting against PostgreSQL.

```text
+------------------------------------------------------------------------+
|  Edge Layer: CDN (Static Venue SVG) + WAF / Bot Defense                |
|  + Virtual Waiting Room (Edge Workers + Signed Admission Token)        |
+-----------------+-----------------------------------+------------------+
                  | Browse / Live Map (500K QPS)      | Admitted Only
                  | (ZERO OLTP DB hits!)              | (~25K-50K max)
                  v                                   v
      +-----------+------------+         +------------+-----------+
      | Seat-Map Read Gateway  |         | Booking & Hold Service |
      | (Edge Cache + SSE Hub) |         | (Token Check + Sorted  |
      +-----------+------------+         |  Seat Lock + Checkout) |
                  ^                      +------+-----------+-----+
                  | 17.5KB Bitmask              |           |
                  | + SSE Deltas                | (1) Lua   | (2) Commit
      +-----------+------------+                | Lease     | + Outbox
      | Redis Cluster          |<---------------+           v
      | (Seat Leases, Bitmask, |                +-----------+----------+
      |  User Caps, Expiry ZSet|                | Sharded PostgreSQL   |
      +-----------+------------+                | (Event Shards +      |
                  ^                             |  Dedicated Mega Cell)|
                  | Delta Sync                  +-----------+----------+
      +-----------+------------+                            | CDC/Outbox
      | Seat-Map Projector     |<---------------+-----------+----------+
      +------------------------+                | Kafka Event Bus      |
                                                +--+-----+----------+--+
                                                   |     |          |
            +--------------------------------------+     |          |
            v                                            v          v
  +---------+------------+                   +-----------+----+ +---+-------+
  | Payment Orchestrator |                   | Ticket Issuer  | | Expiry &  |
  | (PSP Router, Refund  |                   | (TOTP QR Gen,  | | Drift     |
  |  Saga, Webhooks)     |                   |  Gate Pre-Sync)| | Sweeper   |
  +---------+------------+                   +----------------+ +-----------+
            |
     +------+------+
     v             v
[Stripe/Adyen] [Razorpay/UPI]
```

### Write Path Walkthrough (End-to-End Ticket Purchase)
1. **Edge Admission:** A fan completes the bot challenge and waits in the **Virtual Waiting Room**. When their rank is called, they receive a signed 15-minute `X-Admission-Token`.
2. **Fast Contention Filter (Redis Lua):** The fan selects seats `[14212, 14210, 14211]`. The **Booking Service** verifies the admission token, sorts `seat_ids` ascending (`[14210, 14211, 14212]`), and executes an atomic **Redis Lua Hold Script** that checks per-user caps and seat availability, mints a monotonic `fencing_token`, sets 10-minute seat leases, flips the 2-bit bitmask (`00 -> 01`), and emits a map delta. If any seat is taken, it rejects in `< 1ms` without touching Postgres!
3. **Durable Hold Commit:** For winners only, the Booking Service commits a `HELD` booking + updates `show_seats` (`status='HELD'`, `fencing_token`, `hold_expires_at`) in a single local shard PostgreSQL transaction, then returns `201 Created`.
4. **Checkout & Payment:** When the fan clicks "Pay", the Booking Service transitions the booking to `PAYMENT_PENDING`, extends the lease (`+120s` for 3DS/UPI), and invokes the **Payment Orchestrator** with deterministic idempotency key `pay:{booking_id}:1`.
5. **Authoritative Ownership Commit:** Upon PSP approval (sync or webhook), the Booking Service executes a single-shard ACID transaction verifying `fencing_token` and transitioning `show_seats` `HELD -> SOLD`, inserting rows into `tickets` (enforced by `uq_live_ticket_per_seat`), and writing `booking.confirmed` to `outbox_events`.
6. **Fan-Out & Ticket Generation:** Kafka relays `booking.confirmed` to the **Seat-Map Projector** (bitmask `01 -> 10`) and **Ticket Issuer** (encrypts per-ticket TOTP secret, notifies mobile app, updates venue gate snapshot).

### Read Path Walkthrough (Live Seat-Map Rendering at 500K QPS)
1. The client fetches the static stadium geometry (`sofi_v4.svg.gz`, 200 KB) directly from the nearest **CDN Edge PoP** (immutable cache hit).
2. The client calls `GET /v1/events/{id}/seatmap`, hitting an Edge/API **1-second micro-cache** backed by Redis `GET bitmask:{event_id}` (**17.5 KB**). Each 2-bit pair paints the corresponding SVG seat color locally in the browser.
3. The client opens an **SSE stream** (`delta_sse_url`) to a regional **Seat-Map Read Gateway**, receiving batched seat-state deltas every 250–500ms.
4. Even with 500,000 concurrent fans watching seats turn grey in real time, **PostgreSQL receives 0 read QPS**.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks tidy, yet mega-drops shatter naive implementations in five notorious failure zones. Let's engineer each one to production rigor.

---

### Deep Dive 1: Virtual Waiting Room (Fair FIFO / Lottery Queue) at the Edge

#### The Bottleneck & Failure Scenario
At `09:59:59`, 5M fans (and tens of thousands of scalper bots) slam the on-sale button. If you rely on backend rate limiting (`HTTP 429`), real fans suffer random errors while bots retrying 100x/sec win all the seats. Conversely, a naive strict-FIFO queue rewards whichever bot opens a TCP connection 2 milliseconds after `10:00:00.000`. Worse, if the queue is merely a frontend UI overlay, scalpers inspect DevTools and hit `POST /v1/events/{id}/holds` directly, bypassing the line completely.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Backend API Rate Limiting (HTTP 429)** | Simple middleware; zero extra infra. | Unfair (bots win retry wars); origin pods still waste CPU rejecting 5M reqs/sec. | Everyday low-demand shows. |
| **B. Strict First-Come-First-Served (FIFO) Only** | Conceptually transparent. | Incentivizes millisecond-precision bot races at `10:00:00`; thundering herd at open. | General customer support queues. |
| **C. Pre-Sale Lobby Lottery + Edge FIFO + Signed Admission Tokens** | Neutralizes bot timing advantage; enforces hard concurrency cap on backend; cryptographically unbypassable at WAF/Edge. | Requires edge compute (Cloudflare Workers/Lambda@Edge) + feedback pacing loop. | **Chosen Approach** (Ticketmaster / Queue-it gold standard). |

#### Concrete Mechanics
1. **Two-Phase Fairness (Lobby Lottery -> FIFO Tail):**
   - **Pre-Sale Lobby (`09:30–09:59`):** Authenticated fans pass a bot challenge and receive a `queue_ticket_id` stored in a Redis Set keyed by `user_id` (opening 10 tabs returns the exact same ticket!).
   - **Randomization at `10:00:00`:** Every ticket in the lobby is assigned a cryptographically uniform random rank (`HMAC-SHA256(event_secret_seed, user_id)` -> sorted order). Arriving at `09:31` vs `09:58` has identical odds—killing millisecond bot sniping.
   - **Post-Open Arrivals (`>= 10:00:01`):** Assigned monotonically increasing ranks (`INCR queue_tail:{event_id}`) strictly behind the lottery cohort.
2. **Closed-Loop Admission Pacing:** An **Admission Controller** samples live metrics every 5 seconds (`active_shoppers`, `redis_latency_p99`, `db_cpu`, `psp_error_rate`) and advances `admitted_rank_cursor` via AIMD throttling so active venue shoppers stay capped at ~25,000–50,000.
3. **Unbypassable Edge-Verified Admission Token:** When `user_rank <= admitted_rank_cursor`, the Waiting Room mints a short-lived **Ed25519-signed JWT** containing `{ sub: user_id, evt: event_id, dfp: device_hash, jti: token_id, exp: now + 900s }`. The CDN/API Gateway verifies the signature statelessly using cached public keys; any request to `/holds` lacking a valid token is dropped at the edge with `403`.

```text
  5M Fans (09:30-09:59)      10:00:00 Shuffle        Paced Admission
+-----------------------+   +-----------------+   +-------------------+
| Pre-Sale Edge Lobby   |-->| Uniform Lottery |-->| Admitted Cursor   |
| (Bot PoW + 1/user_id) |   | Rank Assignment |   | (~3K-5K fans/min) |
+-----------------------+   +-----------------+   +---------+---------+
                                                            |
   Latecomers (>=10:00) --> [Strict FIFO Tail] -------------+
                                                            v
                                                +-----------+---------+
                                                | Mint Ed25519 JWT    |
                                                | (15m TTL, event+uid)|
                                                +-----------+---------+
                                                            |
                                              Verified at API Edge Gate
                                              (Direct API bypass -> 403)
```

---

### Deep Dive 2: Exact Zero-Double-Booking Seat Hold Mechanics & Deadlock Avoidance

#### The Bottleneck & Failure Scenario
Inside the booking funnel, 500 fans click `Row C, Seats 12 & 13` in the same 50ms window, while another fan clicks `Seats 13 & 14`. Three classic bugs happen here:
1. **Deadlocks on Multi-Seat Requests:** TX1 locks Seat 12 then waits for Seat 13; TX2 locks Seat 13 then waits for Seat 12 -> circular wait deadlock!
2. **DB Lock Saturation:** Under 25K hold attempts/sec on one `event_id`, running `SELECT ... FOR UPDATE` on Postgres causes massive lock-wait queues, burning every DB connection on requests that will 99% fail anyway.
3. **The Distributed Lock Split-Brain Trap (Kleppmann's Critique):** If you trust Redis `SET NX EX` *alone* as your source of truth, a Redis primary crash before async replication to the standby causes the newly promoted primary to lose the lock—allowing User B to lock and buy a seat that User A is actively paying for!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pessimistic DB Locking (`SELECT ... FOR UPDATE SKIP LOCKED`)** | Simple, ACID, zero cache sync; `SKIP LOCKED` shines for "best available" queries. | Fails under 25K/sec mega-drop contention on specific numbered seats (exhausts DB connections & CPU on losing retries). | Normal movie shows (<500 QPS) or "Best Available" allocation. |
| **B. Optimistic DB Version Locking (`UPDATE ... WHERE version=$v`)** | No long-held DB row locks. | Severe write amplification & MVCC tuple bloat (dead rows/VACUUM storms) under 500:1 seat collisions. | Low-to-moderate contention e-commerce checkouts. |
| **C. Pure Redis Distributed Lock (`SET NX` / Redlock)** | Sub-millisecond contention rejection; shields Postgres. | **Unsafe alone:** Async failover or GC pauses can grant two clients overlapping leases -> **double-booking!** | Ephemeral rate limits, never sole financial truth. |
| **D. Redis Atomic Lua Seat Leases + DB Authoritative Commit w/ Fencing Tokens** | Sub-ms rejection of 99% losers in RAM; zero DB deadlocks; **mathematically zero double-booking** even across Redis failovers. | Dual-layer state requires Redis warm-up hydration on failover + drift reconciler. | **Chosen Approach** (Mega-Drops + High-Concurrency Ticketing). |

#### Concrete Mechanics
1. **Strict Global Lock Ordering (Zero Deadlocks):** Before acquiring *any* lock (in Redis or Postgres), always sort `seat_ids` ascending (`[14210, 14211, 14212]`). When every transaction acquires locks in the exact same canonical order, circular waits are mathematically impossible.
2. **Atomic All-or-Nothing Redis Lua Script:** Co-locate all keys for an event on one Redis Cluster hash slot via `{event_id}`. Because Redis executes Lua atomically on a single thread, an entire multi-seat hold evaluates in **~100 microseconds** with zero partial-lock race conditions:
   - Check user cap: `user_held_count + len(seat_ids) <= max_tickets_per_user`.
   - Check orphan-seat policy & verify every `seat_id` in `sorted_ids` is `AVAILABLE` (status bit `00` and no active lease key).
   - If *any* seat fails, abort immediately and return the conflicting `seat_ids` (0 writes, 0 Postgres hits!).
   - Otherwise, mint `fencing_token = INCR seq:{event_id}`, set `lease:{event_id}:{seat_id} = booking_id:fencing_token` with `EX 630` (10m + 30s buffer), add `booking_id` to `expiry_zset:{event_id}`, flip bitmask `00 -> 01`, and `PUBLISH` compact delta.
3. **Authoritative PostgreSQL Commit with Fencing Token Guard:** Redis is our **fast contention filter**, never the sole arbiter of ownership. Immediately after winning the Redis lease, the Booking Service persists the `HELD` state to PostgreSQL (only winners touch Postgres!). Later, at payment commit, PostgreSQL executes:

```text
-- Authoritative Single-Shard Commit (sorted seat_ids!)
UPDATE show_seats
   SET status = 'SOLD', booking_id = $bkg_id, fencing_token = $tok
 WHERE event_id = $evt_id
   AND seat_id = ANY($sorted_seat_ids)
   AND status = 'HELD'
   AND booking_id = $bkg_id
   AND fencing_token = $tok;
-- Assert updated_rows == array_length($sorted_seat_ids); else ROLLBACK!
```
   Combined with `CREATE UNIQUE INDEX uq_live_ticket_per_seat ON tickets (event_id, seat_id) WHERE status IN ('ACTIVE', 'SCANNED')`, even if Redis suffers a catastrophic split-brain and lets two buyers proceed to checkout, **only the first transaction to commit in PostgreSQL wins**; the second rolls back cleanly and triggers an automatic refund!

```text
  25K/s Hold Attempts (Sorted seat_ids: [12, 13])
        |
        v
+-------+-----------------------------------+
| Redis {event_id} Atomic Lua Script (<1ms) |
| 1. Check user cap <= 6                    |
| 2. Verify ALL seats == AVAILABLE          |--(99% Losers)--> 409 Conflict
| 3. token = INCR seq:{event_id}            |   (Never touches Postgres!)
| 4. Set leases + flip bitmask 00 -> 01     |
+-------+-----------------------------------+
        | (Winners only: ~100-500/s)
        v
+-------+-----------------------------------+
| Sharded PostgreSQL (Authoritative Truth)  |
| - Persist HELD w/ fencing_token           |
| - On Pay: CAS (status=HELD & token=$tok)  |
| - UNIQUE(event_id, seat_id) on tickets    |
+-------------------------------------------+
```

---

### Deep Dive 3: Real-Time Live Seat-Map Rendering at 500K QPS

#### The Bottleneck & Failure Scenario
Half a million fans are staring at interactive venue maps simultaneously. A naive implementation querying `SELECT seat_id, status FROM show_seats WHERE event_id = ?` and serializing 70,000 JSON objects (~4 MB raw) at 500K QPS demands **35 billion DB row reads/sec** and **2+ Tbps** of network egress—bankrupting both your database and your cloud bandwidth bill.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. DB Read Replicas + Full JSON Polling** | Zero caching code. | Collapses under >2K QPS; massive JSON egress cost. | Small local theater (<200 seats). |
| **B. Per-Change Unbatched WebSocket Broadcast** | Instant sub-100ms updates. | At 500 holds/sec × 50K viewers = **25M WebSocket frames/sec** -> fan-out melt. | Low-concurrency collaborative docs. |
| **C. CDN Static SVG + 17.5 KB 2-Bit Bitmask + Batched SSE Deltas** | Zero DB browse hits; ~1000x smaller payload; smooth 2–4 frames/sec updates; graceful fallback to CDN micro-cache. | Clients must decode 2-bit vectors + apply incremental patches; 1–2s visual lag possible. | **Chosen Approach** (Stadium & Mega-Drop scale). |

#### Concrete Mechanics
1. **Static Geometry on CDN (`0` Origin Hits):** Compile venue geometry once (`section`, `row`, `(x, y)` coordinates, `price_tier`, and integer `seat_id = 0..69,999`) into a versioned ~200 KB gzipped SVG/JSON asset served permanently from CDN (`Cache-Control: immutable`).
2. **17.5 KB 2-Bit Status Vector:** Pack each seat's dynamic state into 2 bits (`00=AVAILABLE, 01=HELD, 10=SOLD, 11=BLOCKED`). For 70,000 seats, `70,000 * 2 / 8 = 17,500 bytes` (**~6 KB gzipped** via run-length patterns of contiguous sold rows!).
3. **1-Second Edge Micro-Cache for Initial Loads:** Initial `GET /seatmap` requests hit CDN/API edge nodes with `s-maxage=1, stale-while-revalidate=2`. Even if 50,000 fans open the map in the exact same second, each edge PoP issues at most **1 Redis `GET`** per second!
4. **Windowed SSE Delta Coalescing (250–500ms Ticks):** Rather than firing an SSE frame on every individual seat hold, Regional **Seat-Map Read Gateways** buffer incoming deltas from Kafka/Redis Pub/Sub over a **250–500ms window** and flush one tiny packed frame (`[ver: 184925, [[14210,1],[14211,1],[14212,1]]]`) to all connected viewers. If a viewer's connection lags or drops, they simply re-fetch the 6 KB snapshot. Soft visual staleness of 500ms–1s is completely harmless because the **Redis Lua hold script enforces strict consistency** on click!

```text
[Browser Client]
   |--(1) Static Geometry (200KB SVG)--------> [CDN Edge (100% Cache Hit)]
   |--(2) Initial Status (17.5KB Bitmask)----> [Edge 1s Micro-Cache] -> Redis
   |--(3) Live Deltas (2-4 frames/sec)-------> [Regional SSE Gateways]
                                                       ^
                                          (500ms Coalesced Delta Batch)
                                                       |
                                              [Kafka / Redis PubSub]
                                                       ^
                                          [Booking Service / Projector]
```

---

### Deep Dive 4: The 10-Minute Hold Expiry vs. Late Payment Race Condition

#### The Bottleneck & Failure Scenario
Walk through the deadliest race condition in ticket booking:
1. User A locks `Row C, Seat 12` at `10:00:00` (`ui_expires_at = 10:10:00`).
2. At `10:09:57`, User A clicks "Pay $350". The bank's 3DS / UPI authentication takes 4 seconds and succeeds at `10:10:01`.
3. Meanwhile, at `10:10:00.050`, User A's 10-minute Redis key expired, releasing `Seat 12` back to `AVAILABLE`—and at `10:10:00.400`, User B locked `Seat 12`!
4. At `10:10:01`, Stripe fires `payment_intent.succeeded` for User A's `$350`. What happens now? If you blindly mark `Seat 12` sold to User A, you **double-book User B**. If you silently discard the webhook, you **stole $350 from User A**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Redis Keyspace Expiration Events Only** | Easy to prototype. | Redis expiration events are best-effort (dropped on failover/disconnect); no payment-in-flight protection. | Toy prototypes only. |
| **B. Hard Server Cutoff Equal to UI Timer (10:00)** | Predictable release time. | High rate of charged-but-lost-seat failures whenever users submit at `09:55–09:59`. | Unacceptable UX & refund cost. |
| **C. Dual-TTL Grace Buffer + `PAYMENT_PENDING` Lease Extension + Authoritative CAS + Auto-Refund Saga** | Eliminates 99.9% of late-pay races proactively; handles ultra-late webhooks with zero double-bookings and guaranteed automatic refunds. | Requires explicit booking state machine, durable DB sweeper, and compensating refund workflow. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Dual-TTL Buffer (UI 10:00 vs. Server 10:30):** Display a `10:00` countdown timer to User A, but set the server-side `hold_expires_at` to `10:30`. Reject *new* `/confirm` button clicks after `10:00`, while giving in-flight network requests initiated at `09:59` a 30-second clock-skew & latency cushion.
2. **Lease Extension on Payment Start (`HELD -> PAYMENT_PENDING`):** The instant `/confirm` passes pre-check (before `10:00`), atomically transition the booking to `PAYMENT_PENDING` and extend `hold_expires_at` in both Redis and Postgres by **`+120s`** (covering slow 3DS/UPI/bank round-trips). The expiry sweeper ignores `PAYMENT_PENDING` rows until the extended deadline passes.
3. **Deterministic Handling of Ultra-Late Webhooks (e.g., Bank Approves at `10:15:00`):**
   Even with a 2-minute extension, an asynchronous UPI/bank webhook can arrive 5 minutes late after the lease was finally reclaimed. Inside a single-shard Postgres transaction locking `show_seats` in sorted order:
   - **Branch 1 (Seat still `AVAILABLE`):** Lucky path! Re-claim the seat (`AVAILABLE -> SOLD`), bump `fencing_token`, update Redis bitmask, confirm the booking, and issue tickets.
   - **Branch 2 (Seat already `HELD` or `SOLD` to User B):** **Never double-book!** Mark User A's booking `REFUND_REQUIRED`, write a `payment.refund.requested` event to `outbox_events`, and trigger the **Auto-Refund Saga** calling the PSP refund API with deterministic idempotency key `refund:{payment_intent_id}`. Notify User A immediately with an apology + instant refund receipt.
4. **Durable Expiry Reclamation (Never Trust Redis TTL Alone):** Pair a fast Redis Sorted Set poller (`ZRANGEBYSCORE expiry_zset:{event_id} 0 NOW()`) with a durable **PostgreSQL Expiry Sweeper** (`SELECT booking_id FROM bookings WHERE status IN ('HELD','PAYMENT_PENDING') AND hold_expires_at < NOW() FOR UPDATE SKIP LOCKED`) so expired seats reliably return to `AVAILABLE` within 1–2 seconds even after a Redis crash.

```text
10:00:00     10:09:57         10:10:00      10:12:00         10:15:00
   |------------|----------------|-------------|----------------|----> Time
 Hold        Click Pay        UI Cutoff    Extended Lease    Ultra-Late
 Acquired    -> PAYMENT_      (No new      Expires if PSP    PSP Webhook
 (HELD)      PENDING (+120s)  submits)     still silent      Arrives!
                                                                |
                                            +-------------------+-------+
                                            | Lock show_seats in PG:    |
                                            | - Still AVAILABLE? -> SOLD|
                                            | - Taken by User B?        |
                                            |   -> REFUND_REQUIRED      |
                                            |   -> Auto-Refund Saga     |
                                            +---------------------------+
```

---

### Deep Dive 5: Anti-Bot / Scalper Defense & Dynamic Rotating QR Tickets

#### The Bottleneck & Failure Scenario
High-value tickets have massive arbitrage spreads ($200 face value -> $2,000 resale). Organized scalpers attack two surfaces: (1) **Buying Phase:** headless browser farms over residential proxies harvest 50%+ of inventory in seconds; (2) **Fulfillment Phase:** scalpers screenshot static PDF barcodes and sell identical copies to 5 desperate fans—only the first fan through the turnstile gets in, while the stadium entrance descends into chaos when Wi-Fi collapses under 70,000 phones.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. IP Rate Limiting + Static PDF Barcodes** | Trivial to build; works offline easily. | Instantly defeated by residential proxies and QR screenshots; massive fraud chargebacks. | Free community meetups. |
| **B. Hard CAPTCHA on Every Seat Click** | Slows simple scripts. | Infuriates legitimate fans trying to click fast; bypassed by $1/1000 CAPTCHA-solving farms. | Never in checkout flows. |
| **C. Layered Edge Bot Shield + Account/Card Caps + Rotating TOTP QR + Offline Venue Sync** | Neutralizes proxy farms & screenshot fraud; preserves smooth fan UX; `< 50ms` offline-proof stadium gate entry. | Requires mobile app key storage, cryptographic scanner sync, and local venue LAN coordination. | **Chosen Approach** (Ticketmaster SafeTix / Apple Wallet NFC model). |

#### Concrete Mechanics
1. **4-Layer Anti-Bot & Anti-Scalper Defense:**
   - *Layer 1 (Edge Telemetry):* JA3/TLS fingerprinting, headless browser attestation, and invisible Turnstile/Proof-of-Work challenge *before* entering the Waiting Room (never mid-seat-click).
   - *Layer 2 (Verified Fan Identity):* Require SMS/passkey-verified accounts; for mega-drops, require pre-registration 48h in advance and score historical account legitimacy.
   - *Layer 3 (Multi-Dimensional Quotas):* Enforce `max_tickets_per_user` (4–6) not just on `user_id`, but across **tokenized payment card fingerprint** (`card_fp_hash` returned by Stripe/Adyen), phone hash, and device attestation ID.
   - *Layer 4 (Behavioral Velocity Guard):* Flag & soft-challenge inhuman speed (e.g., selecting 4 specific seats `< 300ms` after seat-map load).
2. **Dynamic Rotating QR Tickets (SafeTix / RFC 6238 TOTP):**
   - Each confirmed ticket generates a unique 256-bit `totp_secret` delivered over TLS to the authenticated mobile app (stored in iOS Secure Enclave / Android Keystore, or Apple/Google Wallet NFC pass).
   - Every **15 seconds**, the phone computes a fresh QR payload: `ticket_id | event_id | time_step | HMAC-SHA256(totp_secret, ticket_id || time_step)`. Any screenshot dies within 15–30 seconds (allowing ±1 step clock skew).
3. **Offline-Proof Stadium Gate Validation:**
   - 2 hours before doors open, the venue's **Local Gate Controller** (on-premise server inside the stadium connected to handheld scanners over private venue Wi-Fi/LAN) downloads an encrypted snapshot of `(ticket_id -> totp_secret, seat_label, status)`.
   - When a fan scans their rotating QR, the scanner verifies the HMAC locally in `< 10ms` and performs an atomic `SETNX scanned:{ticket_id}` on the **venue-local Redis/SQLite primary**—preventing pass-back fraud (handing a phone over the fence) even if the stadium's WAN fiber is severed! Scan logs asynchronously sync back to the cloud once WAN is available.

```text
[Fan Mobile App (Offline OK)]              [Venue Turnstile + Local LAN]
  Every 15s:                                 Pre-Show: Download encrypted
  step = floor(epoch / 15)                   ticket_id -> totp_secret map
  sig  = HMAC(secret, tkt_id || step)                      |
  QR   = Base64(tkt_id | step | sig) ------> 1. Verify HMAC (+-1 step)
                                             2. Local LAN SETNX scanned
                                                (Blocks duplicate entry!)
                                             3. Gate opens (< 50ms)
                                             4. Async sync scan -> Cloud
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Redis Seat-Lease Node Crash / Failover** | Active 10-min seat holds vanish; bitmask disappears; potential double-booking. | **Fail-closed pause (5–10s):** Halt Waiting Room admissions; promote Redis replica or run a **Warm-Up Hydration Job** scanning the 70K rows from Postgres (`< 500ms`) to rebuild bitmask + active `HELD` keys. Postgres `fencing_token` + `uq_live_ticket_per_seat` guarantees **zero double-bookings** even during split-brain. |
| **Mega-Event "Noisy Neighbor" Overload** | Taylor Swift drop slows down 100K movie theaters nationwide. | **Cell-Based Isolation:** Flagged mega-events (`is_mega_event = true`) are pre-provisioned on dedicated isolated **Mega-Event Cells** (dedicated Postgres shard, Redis Cluster, and Booking pods) completely physically decoupled from the shared multi-tenant cinema pool. |
| **External PSP Outage / Latency Spike** | Checkouts time out; `PAYMENT_PENDING` bookings pile up and fail. | **Circuit Breaker + Multi-PSP Routing:** Fail over live checkouts to secondary PSP (e.g., Stripe -> Adyen); dynamically pause Waiting Room admissions (`cursor_rate = 0`) and extend active `PAYMENT_PENDING` leases by +5 min so fans in checkout don't lose seats while PSP recovers. |
| **Kafka / SSE Fan-Out Lag** | Seat maps freeze; fans click already-sold seats repeatedly. | Regional SSE Gateways detect lag `> 3s` and signal clients to fall back to **2-second CDN micro-cached bitmask polling**; Redis Lua hold validation remains 100% strongly consistent. |
| **Stadium Internet Outage at Doors Open** | 70,000 fans stranded outside gates. | Venue **Local Gate Controller** validates rotating TOTP QRs and deduplicates entries offline over private stadium LAN using the pre-synced encrypted ticket snapshot. |

### Resiliency Patterns
- **Closed-Loop Adaptive Backpressure:** Feed live Postgres CPU, Redis p99 latency, and PSP authorization success rate directly into the **Virtual Waiting Room Admission Controller**. If downstream health degrades, admission smoothly throttles down instead of crashing active checkouts.
- **Transactional Outbox + Idempotent DLQ Replay:** Every `booking.confirmed` and `payment.refund.requested` event commits atomically inside the same Postgres shard transaction as the booking state change. Poison-pill refund or email jobs route to a DLQ with alerting and one-click replay.
- **Continuous Seat-State Drift Reconciler:** A lightweight background job runs every 30 seconds per active event, scanning the Postgres read replica's 70K seat statuses, computing the authoritative 17.5 KB bitmask, XOR-diffing against Redis, and auto-patching any drifted bits.

### Observability & Security
- **Golden SLIs / P0 Alerts:**
  - *Correctness (P0 Page):* Duplicate active tickets per `(event_id, seat_id)` (`MUST == 0`), `REFUND_REQUIRED` late-payment spike (`> 0.1%` of orders), Redis-vs-Postgres drift count, unresolved `PAYMENT_PENDING` rows past deadline.
  - *Health:* Waiting Room admission throughput, seat-hold contention ratio (`409` vs `201`), seat-hold p99 (`< 150ms`), SSE fan-out lag (`< 1s`), and gate scan p99 (`< 50ms`).
- **Audit & Compliance:** Zero raw PAN/CVV ever touches booking servers (PCI-DSS tokenized via client SDKs). Manual promoter seat holds/releases (`status = 'BLOCKED'`) require RBAC + immutable audit logging.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if Redis crashes right in the middle of a Taylor Swift drop and loses all 20,000 active in-memory holds?**
> Because every winning hold is durably written to PostgreSQL (`bookings` + `show_seats` with `status = 'HELD'`, `fencing_token`, and `hold_expires_at`) *before* returning `201 Created` (only ~100–500 winners/sec hit Postgres, not the 25K/sec contending losers), nothing is lost. We pause new holds for that event for ~2–5 seconds, run a fast Hydration Job reading the 70K rows from Postgres (`< 500ms`) to rebuild the 17.5 KB bitmask and active lease keys in the new Redis primary, and resume seamlessly.

**Q2: How do you handle General Admission (GA / Standing Pit) tickets alongside numbered seats in the same stadium?**
> Never model 20,000 GA standing spots as 20,000 individual `seat_id` rows—that creates artificial key contention. Model GA as a fungible inventory counter per `section_id`, **striped across 16–32 sub-buckets** (`ga_bucket:{event_id}:{sec}:{0..15}`) in Redis and Postgres. Concurrent buyers randomly pick a stripe and atomically decrement `N` tickets, eliminating hot-row contention while falling back to cross-stripe consolidation only when the final few hundred tickets remain.

**Q3: How do you prevent "orphan single seats" (leaving an unsellable 1-seat gap when a fan buys 2 seats out of a 3-seat row block)?**
> Run a deterministic **orphan-seat check** directly inside the Redis Lua hold script (and mirror it client-side for instant UI feedback). After checking that requested seats `[i..j]` are `AVAILABLE`, inspect neighbors `i-1, i-2` and `j+1, j+2` within the same row boundary: if `i-1` is `AVAILABLE` while `i-2` is `SOLD/HELD/AISLE` (leaving a gap of exactly 1), reject with `409 ORPHAN_SEAT_PROHIBITED` and suggest shifting one seat over.

**Q4: How do you stop a fan or scalper from opening 20 browser tabs to get 20 spots in the Virtual Waiting Room or hoard 40 seats?**
> Tie the Waiting Room ticket strictly to an authenticated `user_id` (`HSET lobby:{event_id} {user_id} {ticket_id}`): opening 20 tabs returns the exact same queue ticket and position. During seat holds, enforce the 4–6 ticket cap atomically in Redis and Postgres across **three identity dimensions**: `user_id`, verified `phone_hash`, and `payment_card_fingerprint` (preventing multi-account card reuse).

**Q5: What if a fan buys 4 tickets in one group, and later wants to transfer 2 of them to friends or cancel 1 seat?**
> Because tickets are modeled as individual rows in `tickets` (each with its own `ticket_id` and `totp_secret_enc`), partial transfers are clean: atomically mark the old `ticket_id` `TRANSFERRED` (voiding its old `totp_secret` so the original owner's app can no longer scan it!) and mint a new `ticket_id` + fresh `totp_secret` bound to the recipient's `user_id`. Push the revocation delta to the Venue Gate Controller so the voided ticket is rejected immediately.

**Q6: How would you adapt this architecture for global mega-events (e.g., FIFA World Cup) with buyers across Tokyo, London, and New York?**
> Distribute the **Edge Layer** globally (CDN static SVG maps, Edge WAF/Bot Defense, Virtual Waiting Room PoPs, and Regional SSE Gateways) so 99% of user traffic stays `< 30ms` locally. However, **home-region pin each `event_id`** to a single authoritative region (nearest the venue/primary market) for Redis seat leases and Postgres commits. Trying to run active-active multi-region writes for 70,000 shared seats adds ~150–300ms cross-ocean consensus RTT per lock and destroys throughput.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Edge Admission & Read Fan-Out** (CDN + Waiting Room + SSE) from **Authoritative Booking Core** (Redis Lua + Sharded Postgres). |
| **Traffic Shaping (5M -> 70K)** | **Pre-Sale Lobby Lottery** (kills millisecond bots) + **Edge FIFO Tail** + AIMD cursor pacing (~25K–50K active) + **Ed25519 Signed Admission JWT**. |
| **Zero Double-Booking** | **Sorted `seat_ids`** (zero deadlocks) -> **Redis `{event_id}` Atomic Lua Lease** (sub-ms contention filter) -> **Postgres CAS w/ `fencing_token`** + partial `UNIQUE(event_id, seat_id)` on `tickets`. |
| **Live Seat-Map (500K QPS)** | **CDN Static SVG (200 KB)** + **17.5 KB 2-Bit Redis Bitmask** (1s Edge micro-cache) + **500ms Batched SSE Deltas** (zero Postgres browse reads). |
| **Hold Expiry vs. Late Pay** | UI `10:00` vs. Server `10:30` grace + `PAYMENT_PENDING` `+120s` extension; ultra-late webhook re-acquires if `AVAILABLE` or triggers **Idempotent Auto-Refund Saga** if taken. |
| **Mega-Event Isolation** | Dedicated **Mega-Event Cells** (isolated Postgres shard + Redis Cluster) so Taylor Swift / IPL never degrades normal cinema shows. |
| **Bot & Ticket Security** | Edge Turnstile/JA3 + `user/phone/card_fp` caps + **15-sec Rotating TOTP QR Tickets** + **Offline-Capable Venue Local LAN Gate Validation**. |
| **Self-Healing Ops** | Durable PG Expiry Sweeper (`SKIP LOCKED`), 30s XOR Bitmask Drift Reconciler, and `< 500ms` PG-to-Redis Warm-Up Hydration on cache failover. |
