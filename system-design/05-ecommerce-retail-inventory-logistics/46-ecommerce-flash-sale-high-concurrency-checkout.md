# Design an E-Commerce Flash Sale & High-Concurrency Checkout System (Black Friday Scale)

> **Target Context:** High-Concurrency E-Commerce (Walmart, Amazon, Intuit, Microsoft)

---

## 1. Problem Overview & Core Architectural Tension

An E-Commerce Flash Sale & High-Concurrency Checkout System sells a severely constrained pool of high-demand inventory (e.g., **10,000 units of a PS5 or flagship iPhone** at 50% off) to **millions of concurrent shoppers** arriving at the exact same second—such as Black Friday midnight, Amazon Prime Day, or a Walmart holiday drop. Unlike steady-state e-commerce where traffic spreads organically across millions of SKUs, a flash sale concentrates **1,000x normal traffic onto a single hot SKU row** for less than ten seconds, while automated scalper bots race human buyers to drain stock in milliseconds.

Three core architectural tensions make this system notoriously hard at scale:

1. **1,000:1 Fan-In Contention vs. Zero Overselling:** Ten million shoppers competing for 10,000 units creates catastrophic hot-key lock contention. Serializing every request against a relational database row collapses throughput at ~500 TPS; relaxing consistency to stay fast causes overselling, forced order cancellations, and regulatory/brand backlash.
2. **Sub-Second Interactive Checkout vs. Slow, Unreliable Payment Settlement:** Holding inventory requires atomic sub-50ms execution, yet completing checkout involves multi-second external Payment Service Provider (PSP) authorizations, tax calculation, fraud checks, and durable order creation. Holding stock too long starves waiting buyers; releasing stock prematurely risks selling the same unit twice if a delayed PSP capture succeeds.
3. **Fair Human Access & Bot Defense vs. Origin Survival:** Automated headless browsers and credential-stuffed botnets can consume 100% of flash-sale inventory in under 200ms while hammering origin APIs into a cascading outage. We must shed 99.8% of traffic at the network edge and enforce strict per-user purchase limits without degrading checkout conversion for legitimate shoppers.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Synchronized Flash Sale Catalog & Countdown:** Serve flash-sale landing pages, exact server-synchronized countdown timers, and near-real-time stock states (`UPCOMING`, `IN_STOCK`, `WAITLIST`, `SOLD_OUT`) to millions of concurrent viewers.
2. **Fair Virtual Waiting Room & Bot Defense:** Gate access at launch (`T=0s`) through an edge waiting room that filters bots/scalpers and paces legitimate users into checkout via tamper-proof admission tokens.
3. **Atomic Inventory Reservation & Per-User Limits:** Atomically reserve SKU units for a bounded checkout window (e.g., 5–7 minutes) while strictly enforcing per-user purchase caps (e.g., max 1 unit per account/household) and guaranteeing zero overselling.
4. **High-Concurrency Checkout & Payment Saga:** Allow admitted users with active reservations to submit shipping/payment details, create durable orders, authorize payment idempotently via external PSPs, and automatically release unpaid/declined reservations back into the active inventory pool.
5. **Graceful Degradation & Operational Kill Switches:** Dynamically shed non-critical e-commerce features (recommendations, reviews, loyalty points, live chat) during peak load to protect the core checkout critical path.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **Zero overselling** (`confirmed_orders <= physical_stock` strictly enforced) and **zero double-charging** (idempotent PSP execution). |
| **Consistency Model** | **Strong atomic consistency** for inventory deduction and per-user purchase limits; **eventual consistency (< 5s)** for catalog stock badges, order history, and analytics. |
| **Availability** | **99.99%** for CDN countdown pages & Edge Waiting Room; **99.95%** for Reservation & Checkout Critical Path (isolated from normal site traffic). |
| **Latency** | Countdown page: `< 50ms` p99 (Edge); Atomic reservation: `< 100ms` p99; End-to-end checkout (incl. PSP auth): `< 1.5s` p99. |
| **Throughput & Burst** | Absorb **10M concurrent users** at `T=0s` at the edge; sustain **5,000+ Reservation TPS** per hero SKU and **100K+ TPS** site-wide across concurrent Black Friday deals. |
| **Security & Fairness** | **PCI-DSS Level 1 scope minimization** (client-side card tokenization only); cryptographic admission tokens bound to user/device; anti-bot/scalper enforcement. |

### Out of Scope
- Warehouse robotics, physical pick-pack-ship routing, and last-mile carrier dispatch (downstream fulfillment consumes `order.confirmed` events).
- Merchant catalog authoring, dynamic ad auctions, and product search indexing.
- Building a card acquiring bank or training custom deep-learning fraud models (we call external PSPs and a synchronous risk-scoring hook).

---

## 3. Back-of-the-Envelope Estimations

Assume a flagship Black Friday drop at **Amazon / Walmart** scale: **10,000 units** of a hero SKU (PS5 / iPhone) targeted by **10,000,000 concurrent users** hitting "Buy Now" within the **first 1 second** of launch, alongside 500 smaller concurrent flash deals site-wide.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Concurrent Viewers (T-10s)** | Hero SKU countdown page viewers | **10M concurrent users** |
| **Peak Edge Page QPS** | 10M users refreshing / polling within 1s | **~10M QPS** (100% CDN) |
| **Peak Edge Bandwidth** | 10M req/s × 50 KB compressed page/assets | **500 GB/s (~4 Tbps)** |
| **Peak "Buy Now" Spike (T=0s)** | 10M clicks in 1–2s (incl. ~20% bot traffic) | **5M–10M RPS at Edge** |
| **Origin Admitted Funnel** | 10K units × 1.5x over-admission paced over 3s | **~5,000 Reservation TPS** |
| **Site-Wide Peak Checkout** | 500 concurrent Black Friday deals combined | **~100K Checkout TPS** |
| **Hero SKU Sell-Out Time** | 10,000 units at ~3,000–5,000 TPS | **~3 to 5 seconds** |
| **Redis Hot Working Set** | 10K SKUs × 64 buckets + 10M limit/res keys | **~1.5 GB RAM** (tiny!) |
| **Black Friday Daily Orders** | 20M site-wide orders × 4 KB (order + items) | **~80 GB / day** |
| **5-Year Order Storage** | Avg 5M orders/day × 4 KB × 365 × 5 | **~36.5 TB / 5 yr** |

### Architectural Implications
- **A Multi-Layer Edge Funnel Is Non-Negotiable:** Serving **4 Tbps** and **10M RPS** from origin data centers is economically and physically impossible. Global CDN caching must absorb 100% of static countdown traffic, and an **Edge Virtual Waiting Room** must collapse **10M RPS down to ~5,000 TPS** (a **2,000x reduction**) before a single packet touches origin checkout services.
- **No Reactive Auto-Scaling Can Save a 5-Second Drop:** The hero SKU sells out in **3 to 5 seconds**, whereas Kubernetes HPA / cloud VM scaling takes 60–180 seconds to boot and warm up. Origin compute, Redis shards, and DB connection pools must be **pre-warmed 30+ minutes before launch**.
- **In-Memory Sharded Inventory Deduction Is Mandatory:** Even after collapsing traffic to 5,000 TPS on a single SKU, a traditional relational DB `SELECT ... FOR UPDATE` on one `inventory` row saturates at ~500–1,000 TPS due to lock-queue thrashing and disk fsync latency. Because the entire flash-sale inventory working set fits in **~1.5 GB of RAM**, atomic deduction belongs in **sharded Redis Cluster Lua scripts**, reconciled asynchronously with durable PostgreSQL via Kafka.

---

## 4. Core Entities & Data Model

Flash-sale checkout splits state cleanly by speed and durability: **ephemeral hot contention state** (stock buckets, reservation leases, per-user gates) lives in Redis Cluster for sub-millisecond atomicity, while **durable legal/financial state** (orders, payment attempts, inventory ledger, outbox) lives in sharded PostgreSQL.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Static Countdown & Stock Badge** | **Global CDN + Edge KV** (Cloudflare / Akamai / CloudFront) | Absorbs 10M QPS and 4 Tbps at edge PoPs; instant global `SOLD_OUT` flag propagation in `< 1s`. |
| **Hot Inventory Buckets, Reservations & User Gates** | **Redis Cluster** (with Lua scripts + semi-sync `WAIT`) | Single-threaded atomic Lua execution (`< 1ms`); sharded buckets eliminate single-shard hot keys. |
| **Async Durability & Saga Buffer** | **Apache Kafka** (partitioned by `order_id` / `sku_id`) | Absorbs bursty reservation -> order persistence without coupling Redis latency to DB write spikes. |
| **Orders, Payments, Ledger & Outbox** | **Sharded PostgreSQL** (sharded by `user_id`) | ACID guarantees for order + payment attempt + outbox; `UNIQUE` constraints backstop per-user limits and idempotency. |

### Concrete Data Model & Schema Outline

#### A. Redis Cluster Key Layout (Hot Contention Plane)
```text
# 1. Per-User Purchase Limit Gate (User shard; prevents parallel tab abuse)
KEY:   user_limit:{sale_id}:{user_id}:{sku_id}
VALUE: "{reservation_id}"   TTL: 86400s (sale duration)

# 2. Sharded SKU Stock Buckets (K = 64 buckets per hero SKU across shards)
#    Hash tag {sku:ps5:b17} pins bucket + its local reservation/expiry keys
KEY:   {sku:ps5:b17}:stock          -> INT (e.g., 154 remaining units)
KEY:   {sku:ps5:b17}:res:{res_id}   -> HASH {user_id, qty, status, exp_ts}
KEY:   {sku:ps5:b17}:exp_zset       -> ZSET (score=exp_ts, member=res_id)

# 3. Sale-Level Active Bucket Bitmask (cached in app memory for 200ms)
KEY:   sale:{sale_id}:sku:ps5:mask  -> 64-bit bitmap (1 = stock > 0)
```

#### B. Sharded PostgreSQL Schema (Durable Order & Financial Plane)
```sql
-- 1. Flash Sale Configuration & Hard Stock Ceiling (Control Plane DB)
CREATE TABLE flash_sales (
  sale_id           UUID        PRIMARY KEY,
  sku_id            VARCHAR(64) NOT NULL,
  physical_stock    INT         NOT NULL CHECK (physical_stock >= 0),
  exposed_stock     INT         NOT NULL, -- e.g., 98.5% pushed to Redis
  reserve_buffer    INT         NOT NULL, -- 1.5% absorbs Redis failover drift
  per_user_limit    SMALLINT    NOT NULL DEFAULT 1,
  starts_at         TIMESTAMPTZ NOT NULL,
  ends_at           TIMESTAMPTZ NOT NULL,
  status            VARCHAR(20) NOT NULL  -- SCHEDULED|ACTIVE|SOLD_OUT|ENDED
);

-- 2. Orders (Sharded by user_id for fast "My Orders" & user-scoped ACID)
CREATE TABLE orders (
  user_id           UUID        NOT NULL, -- Shard Key
  order_id          UUID        NOT NULL,
  sale_id           UUID        NOT NULL,
  sku_id            VARCHAR(64) NOT NULL,
  reservation_id    UUID        NOT NULL,
  quantity          SMALLINT    NOT NULL CHECK (quantity > 0),
  amount_minor      BIGINT      NOT NULL, -- Integer cents (no floats!)
  currency_code     CHAR(3)     NOT NULL,
  status            VARCHAR(24) NOT NULL, -- PENDING_PAY|CONFIRMED|CANCELLED
  idempotency_key   VARCHAR(128) NOT NULL,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, order_id),
  UNIQUE (user_id, idempotency_key),
  UNIQUE (user_id, sale_id, sku_id)       -- Durable backstop for 1-per-user!
);

-- 3. Payment Attempts (Co-located on user_id shard with orders)
CREATE TABLE payment_attempts (
  user_id           UUID        NOT NULL,
  attempt_id        UUID        NOT NULL,
  order_id          UUID        NOT NULL,
  psp_provider      VARCHAR(32) NOT NULL, -- STRIPE | ADYEN | CHASE
  psp_txn_id        VARCHAR(128),
  payment_token_id  UUID        NOT NULL, -- PCI-safe vaulted token
  amount_minor      BIGINT      NOT NULL,
  status            VARCHAR(24) NOT NULL, -- PROCESSING|SUCCEEDED|FAILED|AMBIGUOUS
  idempotency_key   VARCHAR(128) NOT NULL, -- "pay:{order_id}:{attempt_no}"
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, attempt_id),
  UNIQUE (user_id, idempotency_key)
);

-- 4. Transactional Outbox (Same shard & local ACID txn as orders/payments)
CREATE TABLE outbox_events (
  event_id          UUID        PRIMARY KEY,
  user_id           UUID        NOT NULL,
  topic             VARCHAR(64) NOT NULL, -- order.confirmed | order.cancelled
  payload           JSONB       NOT NULL,
  published_at      TIMESTAMPTZ,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

> **Why shard Orders by `user_id` instead of `sku_id`?** During a PS5 drop, sharding by `sku_id` would funnel 100% of writes onto a single database shard—recreating the exact hot-shard bottleneck we escaped! Sharding by `user_id` spreads 10,000 order writes uniformly across all Postgres shards while co-locating `orders`, `payment_attempts`, `outbox_events`, and the `UNIQUE (user_id, sale_id, sku_id)` purchase-limit guard inside one local ACID transaction.

---

## 5. API & System Interface Contract

All mutating origin APIs require user authentication (`Authorization: Bearer <JWT>`), a client-generated `Idempotency-Key`, and—for reservation ingress—the short-lived cryptographic `X-Admission-Token` minted by the Edge Waiting Room.

### 1. Enter Edge Virtual Waiting Room (Served at Edge PoP)
```http
POST /v1/flash-sales/{sale_id}/queue/enter
Authorization: Bearer <user_jwt>
X-Bot-Challenge-Token: <turnstile_or_pow_proof>
```
**Response (`202 Accepted`):**
```json
{
  "queue_ticket": "qt_ed25519_signed_8a9f2c...",
  "poll_after_ms": 2000,
  "sse_url": "https://edge-queue.shop.com/v1/stream/qt_8a9f2c",
  "estimated_wait_sec": 4
}
```

### 2. Poll / Stream Admission Token (Edge PoP)
```http
GET /v1/flash-sales/{sale_id}/queue/status?ticket=qt_8a9f2c...
```
**Response (`200 OK` when admitted):**
```json
{
  "state": "ADMITTED",
  "admission_token": "eyJhbGciOiJFZERTQSJ9...<signed_60s_jwt>",
  "expires_in_sec": 60,
  "checkout_endpoint": "https://checkout-flash.shop.com/v1"
}
```
*(If stock hits zero while queued, the Edge immediately returns `{"state": "SOLD_OUT"}` without ever routing the user to origin.)*

### 3. Atomic Inventory Reservation (Origin Tier-0)
```http
POST /v1/flash-sales/{sale_id}/reservations
Authorization: Bearer <user_jwt>
X-Admission-Token: eyJhbGciOiJFZERTQSJ9...
Idempotency-Key: res_bf26_user42_ps5
```
**Request:**
```json
{
  "sku_id": "sku_ps5_bundle",
  "quantity": 1
}
```
**Response (`201 Created`, `< 100ms` p99):**
```json
{
  "reservation_id": "res_01J9X7K2M4",
  "bucket_id": 17,
  "sku_id": "sku_ps5_bundle",
  "quantity": 1,
  "display_expires_at": "2026-11-27T05:05:00Z",
  "unit_price_minor": 34999,
  "currency_code": "USD"
}
```
*(Returns `409 Conflict` if the user already holds/completed a unit, or `410 Gone` if all buckets are exhausted.)*

### 4. Submit Checkout & Payment (Origin Tier-0)
```http
POST /v1/checkout/orders
Authorization: Bearer <user_jwt>
Idempotency-Key: ord_res_01J9X7K2M4
```
**Request:**
```json
{
  "reservation_id": "res_01J9X7K2M4",
  "shipping_address_id": "addr_8812",
  "payment_token_id": "pm_tok_visa_4242"
}
```
**Response (`201 Created`):**
```json
{
  "order_id": "ord_994120",
  "status": "CONFIRMED",
  "amount_minor": 37799,
  "tax_minor": 2800,
  "currency_code": "USD"
}
```

### 5. Lightweight Stock Availability Badge (Edge-Cached, 1s TTL)
```http
GET /v1/flash-sales/{sale_id}/availability
```
**Response (`200 OK`, served from CDN Edge):**
```json
{
  "sku_id": "sku_ps5_bundle",
  "availability_band": "LOW_STOCK",
  "server_time_ms": 1795755601200
}
```
*(Never return exact live counts like `"remaining": 4312` to 10M viewers—doing so busts edge caches and invites sniper bots. Return coarse bands: `IN_STOCK`, `LOW_STOCK`, `WAITLIST`, `SOLD_OUT`.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture operates as a **five-layer pressure-reduction funnel**: static edge caching absorbs page views, the Edge Virtual Waiting Room absorbs the launch-second click tsunami, Tier-0 bulkheaded origin services execute atomic Redis reservations, and Kafka + Sharded PostgreSQL handle durable order persistence and payment settlement asynchronously.

```text
[10M Users / Bots]
        |
        v
+----------------------------------------------------------------------+
| Layer 1: Global CDN + Edge WAF / Bot Shield (Cloudflare / Akamai)    |
|  - Static Countdown Page (HTML/JS/CSS) & Edge-Cached Stock Status    |
|  - JA3/TLS Fingerprinting, PoW/Turnstile Challenge, IP Rate Limits   |
+----------------------------------+-----------------------------------+
                                   | (Eligible users at T=0s)
                                   v
+----------------------------------------------------------------------+
| Layer 2: Edge Virtual Waiting Room & Admission Token Minter          |
|  - Absorbs 8M+ Clicks -> Paces 5K TPS via Signed Admission JWT       |
|  - Instant Edge Kill-Switch ("SOLD_OUT") when Stock Reaches 0        |
+----------------------------------+-----------------------------------+
                                   | (5K TPS w/ X-Admission-Token)
                                   v
+----------------------------------------------------------------------+
| Layer 3: Checkout Gateway + Kill-Switch Flags (Tier-0 Bulkhead)      |
|  - Verifies Ed25519 Token + Idempotency-Key                          |
|  - Sheds Tier-2 Widgets (Recs, Reviews, Loyalty) Under Peak Load     |
+-------------+------------------------------------------+-------------+
              | (1. Reserve)                             | (2. Pay)
              v                                          v
+-------------+----------------+           +-------------+-------------+
| Inventory Reservation Svc    |           | Checkout & Payment Saga   |
|  - User Limit Gate (SET NX)  |           |  - Order Creation         |
|  - Sharded Bucket Lua Script |           |  - Idempotent PSP Auth    |
+------+---------------+-------+           +------+-------------+------+
       |               |                          |             |
       v               v                          |             v
+------+------+  +-----+----------+               |      +------+------+
| Redis       |  | Kafka Bus      |<--------------+      | Multi-PSP   |
| Cluster     |  | (reserved,     |                      | (Stripe /   |
| (64 Buckets |  |  expired,      |                      |  Adyen)     |
|  + Exp ZSET)|  |  confirmed)    |                      +-------------+
+------+------+  +-----+----------+
       ^               |
       |               v
+------+---------------+----------+
| Async Order DB (Sharded PG) +   |
| Expiry Sweeper + Reconciler     |
+---------------------------------+
```

### Write Path Walkthrough (End-to-End Flash Sale Purchase)
1. **Edge Queue & Admission:** At `T=0s`, millions click "Buy Now." Layer 1 filters bots via TLS fingerprint + invisible Proof-of-Work challenge. Layer 2 enqueues verified shoppers in the **Edge Virtual Waiting Room** and admits users at a paced rate (e.g., 5,000 TPS) by minting a 60-second signed `admission_token`.
2. **Atomic Reservation:** The client immediately calls `POST /reservations` with `X-Admission-Token`. The **Checkout Gateway** verifies the Ed25519 signature locally (zero network hops). The **Inventory Reservation Service** claims the user's per-sale limit key (`SET NX`) and runs an atomic Lua script against one of 64 sharded Redis stock buckets, decrementing stock by 1, writing a 7-minute reservation lease, and returning `201 Created` in `< 50ms`.
3. **Async Audit Trail:** Upon Redis success, the Reservation Service publishes `inventory.reserved` to Kafka so analytics and the durable reservation log stay synchronized without blocking the user.
4. **Checkout & Payment Saga:** Within the 5-minute displayed timer, the shopper confirms shipping and clicks "Pay." The **Checkout & Payment Saga** extends the Redis reservation TTL (`RESERVED -> PAYMENT_PENDING`), writes a `PENDING_PAY` order + `PROCESSING` payment attempt to the user's PostgreSQL shard, and calls the PSP with deterministic key `pay:{order_id}:1`.
5. **Confirm or Auto-Release:** On PSP `200 OK`, the Saga commits `order.status = CONFIRMED` + `order.confirmed` Outbox event in PostgreSQL and marks the Redis reservation `CONFIRMED` (removing it from the expiry ZSET). On hard decline or TTL expiration, the reservation transitions to `EXPIRED`, returns the unit to its Redis bucket, clears the user-limit gate, and notifies the Waiting Room to admit another shopper.

### Read Path Walkthrough (Countdown & Availability)
1. Pre-launch (`T-30m` to `T=0s`), all 10M users load static HTML/JS/CSS and product media directly from **Layer 1 CDN PoPs**. The page syncs its countdown using the HTTP `Date` header + a tiny `/availability` JSON response cached at the edge with a 1-second TTL (`stale-while-revalidate`).
2. When Redis buckets approach empty, the **Inventory Service** pushes an immediate edge purge/update setting `availability_band = WAITLIST` (while unpaid reservations might still recycle) and finally `SOLD_OUT` once all 10,000 units confirm in PostgreSQL—shutting off origin traffic instantly.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline funnel makes sense on paper, but Black Friday drops routinely collapse at five concrete engineering seams. Let's analyze each bottleneck, compare approaches, and nail the exact mechanics.

---

### Deep Dive 1: Multi-Layer Traffic Funnel, Edge Virtual Waiting Room & Bot Defense

#### The Bottleneck & Failure Scenario
At `00:00:00`, two disasters strike simultaneously: (1) **10M human clicks** synchronize on the exact same second, creating a 10M RPS vertical wall that swamps load balancers and TLS terminators; (2) **organized scalper botnets** (Sneaker/PS5 bots using residential proxies) bypass the UI entirely, hitting `/reservations` directly via raw HTTP at `T+15ms` and buying out all 10,000 units before a human finger even touches the screen.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Origin Rate Limiting (`429 Too Many Requests`)** | Easy to add at API Gateway. | Still hits origin load balancers at 10M RPS; encourages clients/bots to retry in tight loops (retry storm); rewards fastest bots over humans. | Steady-state API protection, not flash drops. |
| **B. Client-Side Random Jitter Only** | Zero server state. | Trivially ignored by bots calling APIs directly; humans still see random errors. | Cooperative internal microservices. |
| **C. Edge Virtual Waiting Room + Cryptographic Admission Tokens + Bot Shield** | Collapses 10M RPS -> 5K TPS at global PoPs; prevents origin bypass via signed tokens; decouples fairness (lottery/FIFO) from raw millisecond latency. | Requires edge compute (Cloudflare Workers / Fastly / Akamai EdgeWorkers) and careful token expiry tuning. | **Chosen Approach** (Amazon/Walmart/Ticketmaster standard). |

#### Concrete Mechanics
```text
 10,000,000 Concurrent Users on Static CDN Countdown (4 Tbps at Edge)
     |
     +--[-2,000,000]--> Dropped by Edge WAF / Bot Shield (JA3, PoW, Rate)
     v
  8,000,000 Legitimate Users Enter Edge Virtual Waiting Room (T=00:00:00)
     |
     +--[-7,985,000]--> Held in Queue -> Fast "SOLD_OUT" Broadcast (T+5s)
     v
     15,000 Admitted (1.5x Over-Admission, Paced at 5K TPS w/ Signed JWT)
     |
     +--[-5,000]------> Payment Declines / Timeouts -> Auto-Recycled
     v
     10,000 Confirmed Orders (Zero Oversell, Origin Never Melts)
```

1. **Pre-Drop Randomized Lobby (Defeating Millisecond Bots):** Open the Edge Waiting Room 10 minutes *before* `T=0s`. Everyone who enters during the 10-minute lobby receives a verified ticket; at `T=0s`, assign queue positions via **cryptographically shuffled lottery** (using `HMAC(secret_seed, user_id)` revealed at `T=0s`). Latecomers join FIFO behind the lobby. This destroys the sub-millisecond speed advantage of automated bots!
2. **Multi-Signal Bot & Scalper Filtering:** Before minting a queue ticket, require an authenticated account (optionally phone/SMS verified or minimum account age/order history for ultra-hot drops like PS5), validate TLS/JA3 fingerprint + behavioral telemetry, and require an invisible Proof-of-Work / Cloudflare Turnstile challenge.
3. **Tamper-Proof Admission Tokens (Preventing Origin Bypass):** The Edge Waiting Room admits batches at a rate dynamically driven by origin health (e.g., 5,000 TPS). Each admitted user gets a short-lived (60s) Ed25519-signed JWT containing `{user_id, sale_id, sku_id, device_hash, jti, exp}`. The Origin Checkout Gateway validates the signature in CPU memory (`< 0.1ms`), rejects any request missing a valid token (`403`), and records `jti` in Redis to block token replay across accounts.
4. **Over-Admission Factor (1.5x):** Because ~25–33% of shoppers fail payment or abandon cart, admit ~15,000 users for 10,000 units initially, then dynamically open trickle admissions only when expired/declined reservations recycle units back into Redis.

---

### Deep Dive 2: Ultra-Fast Atomic Inventory Deduction — Sharded SKU Buckets vs. DB Row Locks

#### The Bottleneck & Failure Scenario
Even after the Waiting Room throttles ingress to **5,000 TPS** for one PS5 SKU, all 5,000 requests still mutate the *exact same logical counter* (`sku_ps5 = 10,000`).
- In **PostgreSQL**, `UPDATE inventory SET qty = qty - 1 WHERE sku_id = 'ps5' AND qty >= 1` serializes every transaction on one row-level lock. With 2ms lock hold + WAL fsync, throughput hard-caps at ~500 TPS, causing connection pool exhaustion and timeouts.
- Even in a **Redis Cluster**, placing all 10,000 units in a single key (`sku:ps5`) routes 100% of commands to one single-threaded Redis master node—limiting horizontal scale when dozens of flash SKUs or 50K+ TPS hit the cluster simultaneously.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. DB Pessimistic Lock (`SELECT ... FOR UPDATE`)** | Strongly durable; trivial SQL. | Single-row bottleneck (~500 TPS max); lock wait queues cascade into DB outage. | Regular low-contention catalog SKUs. |
| **B. DB Optimistic Concurrency (`WHERE version = v`)** | No long-held locks. | Under 5K TPS on one row, 99% of CAS updates collide and retry—amplifying DB load 10x. | Low-conflict updates (user profile edits). |
| **C. Single-Key Redis Lua Script** | Atomic `< 1ms`; handles ~30K–50K ops/sec on one core. | Single hot shard bottleneck; single master failure impacts 100% of that SKU; network saturation on one node. | Medium flash sales (< 10K TPS single SKU). |
| **D. Sharded SKU Stock Buckets in Redis Cluster + Lua** | Scales linearly across `K` Redis shards (`K × 30K TPS`); isolates blast radius to `1/K` of stock; `< 1ms` atomic deduction. | Must handle bucket skew / "false sold-out" when one bucket empties before others; cross-shard user-limit coordination needed. | **Chosen Approach** (Black Friday / Amazon / Walmart scale). |

#### Concrete Mechanics
Split the 9,850 exposed units of `sku:ps5` across **`K = 64` buckets** (`{sku:ps5:b0}` through `{sku:ps5:b63}`, ~154 units per bucket) distributed evenly across Redis Cluster hash slots.

```text
[Reservation Request: user_42, sku:ps5, qty:1]
        |
        v
Step 1: Per-User Limit Gate (User Shard)
  SET user_limit:bf26:user_42:ps5 {res_id} NX EX 86400
  |-- Fails? -> Reject 409 (Duplicate / Exceeds Limit of 1)
  v
Step 2: Sharded SKU Deduction (Bucket = hash(user_42) % 64)
  Redis Cluster Lua on {sku:ps5:b17}:
  |-- Stock >= 1? -> DECRBY 1, HSET res:{id}, ZADD exp_zset -> 201 OK
  |-- Stock == 0? -> Probe next active bucket (from local bitmask)
  |-- All 64 empty? -> DEL user_limit key + trigger Edge SOLD_OUT
```

1. **Solving Cross-Shard User-Limit Atomicity:** Because `user_limit:{sale}:{user}:{sku}` hashes to a different Redis shard than `{sku:ps5:b17}`, we cannot put both inside one single-slot Lua script. Instead, we execute a strict **two-step claim**:
   - First, claim the user gate with `SET user_limit:... {res_id} NX EX 86400`. If a bot fires 50 parallel requests from the same account, exactly **1** wins `SET NX`; 49 fail instantly in `< 1ms` without ever touching a SKU bucket!
   - Second, execute the atomic Lua script on the target SKU bucket (using Redis hash tags `{sku:ps5:b17}` so `stock`, `res:{id}`, and `exp_zset` live on the same slot):
     ```text
     -- Atomic Bucket Deduction Lua (runs on single Redis slot)
     local stock = tonumber(redis.call('GET', KEYS[1]) or '0')
     local qty   = tonumber(ARGV[1])
     if stock < qty then return 0 end
     redis.call('DECRBY', KEYS[1], qty)
     redis.call('HSET', KEYS[2], 'uid', ARGV[2], 'qty', qty,
                'st', 'RESERVED', 'exp', ARGV[3])
     redis.call('ZADD', KEYS[3], ARGV[3], ARGV[4])
     return 1
     ```
   - If all buckets return `0` (sold out) or Step 2 errors out, compensate immediately by deleting `user_limit` (using a conditional Lua delete checking `value == res_id` so we never delete another request's lock).
2. **Eliminating "False Sold-Out" Fragmentation:** Maintain a 64-bit `active_buckets` bitmask cached in each Reservation Service instance (refreshed every 200ms or updated immediately on any empty response). Start at `bucket = hash(user_id) % 64`; if empty, mark that bit `0` locally and jump directly to the next set bit (up to 3 hops). Once total remaining stock across all buckets drops below 5% (~500 units), a lightweight **Bucket Merger** consolidates stray units into 2–4 hot buckets so tail purchases complete in 1 hop.

---

### Deep Dive 3: Checkout & Payment Saga — Reservation TTL, Idempotent PSP Auth & Auto-Release

#### The Bottleneck & Failure Scenario
Reserving a PS5 is only half the battle. Shoppers take 60–240 seconds to review their shipping address, choose a card, and complete 3DS/CVV verification. Three classic race conditions ruin naive checkout systems:
1. **The Expiration-vs-Payment Race:** A shopper clicks "Pay" at `4:59`. At `5:00`, the TTL sweeper releases the unit back to Redis and User B grabs it. At `5:02`, Stripe returns `200 OK` for User A—now **two people paid for the last unit**!
2. **Dropped Redis Expiry Events:** Teams often rely on Redis Keyspace Notifications (`__keyevent@0__:expired`) to return expired stock. Keyspace notifications are pub/sub fire-and-forget: if the listener restarts for 2 seconds, 500 expired reservations silently vanish forever (**ghost inventory leak**).
3. **Ambiguous PSP Timeouts (`504`):** If Stripe times out, releasing the reservation immediately risks overselling if Stripe actually captured the payment; retrying with a fresh UUID double-charges the customer.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Deduct Only After Payment Capture** | No TTL logic; zero cart hoarding. | Terrible UX: thousands of shoppers enter card details, get charged, then face instant refunds because stock ran out mid-checkout. | Only when stock is abundant. |
| **B. Redis Keyspace Notification Expiry** | Simple pub/sub setup. | Unreliable (drops events on restart/failover); causes permanent ghost inventory leaks. | Non-critical cache invalidation only. |
| **C. Reserve-with-TTL + Grace Buffer + Deterministic ZSET Sweeper + Idempotent Payment Saga** | Zero expiration-vs-payment races; 100% deterministic stock recycling; zero double-charges on `504`. | Requires explicit Saga state machine and background sweeper + PSP status poller. | **Chosen Approach** (Production e-commerce gold standard). |

#### Concrete Mechanics
```text
                 +-------------------+
                 | RESERVED (TTL 7m) |<---(User sees 5:00 countdown)
                 +---+-----------+---+
                     |           |
   (TTL expires /    |           | (User clicks Pay w/ >60s left;
    Sweeper fires)   |           |  atomically extends TTL +2m)
                     v           v
              +------+----+  +---+-------------+
              |  EXPIRED  |  | PAYMENT_PENDING |
              | (Recycle  |  +---+----+----+---+
              |  to Pool) |      |    |    |
              +-----------+      |    |    +-(504 Timeout)->+-----------+
                     ^           |    |                     | AMBIGUOUS |
                     |           |    | (200 OK / Webhook)  +-----+-----+
                     +-(Decline)-+    v                           |
                     (Auto-Release)+--+----------+                |
                                   |  CONFIRMED  |<-(Poll/Hook)---+
                                   | (Order Paid)|  (NEVER release while
                                   +-------------+   status=AMBIGUOUS!)
```

1. **The 2-Minute Grace Buffer & Atomic Lease Extension:** Display a **5:00 countdown** to the user, but set the backend Redis `exp_ts` to **7:00**. When the user submits payment, an atomic Lua script checks `status == 'RESERVED' && now < exp_ts - 60s`, transitions `status -> PAYMENT_PENDING`, and bumps `exp_ts = now + 180s`. Because the sweeper *only* auto-releases rows where `status == 'RESERVED'`, a live PSP network call can **never** race with an expiration release!
2. **Deterministic ZSET Sweeper (Zero Ghost Leaks):** Every bucket shard maintains `{sku:ps5:b17}:exp_zset` (score = `exp_ts`, member = `res_id`). Stateless Sweeper Workers poll `ZRANGEBYSCORE ... -inf NOW LIMIT 0 200` every 2 seconds across all 64 buckets. For each expired `res_id`, an atomic Lua script verifies `status == 'RESERVED'`, flips it to `EXPIRED`, executes `INCRBY stock qty`, removes it from `exp_zset`, deletes the user's limit key, and emits `inventory.released` to Kafka (prompting the Waiting Room to admit replacement buyers).
3. **Idempotent Payment & `AMBIGUOUS` Resolution:** Before calling Stripe/Adyen, persist `orders (PENDING_PAY)` and `payment_attempts (PROCESSING, idempotency_key="pay:{order_id}:1")` in PostgreSQL. Send `Idempotency-Key: pay:{order_id}:1` to the PSP.
   - **Hard Decline (`402`):** Mark attempt `FAILED`, release Redis reservation immediately (or allow 1 retry if time remains), and prompt for another card.
   - **Timeout / `504`:** Mark attempt `AMBIGUOUS`—**do not release stock and do not issue attempt #2**. A Status Inquiry Worker polls the PSP (`GET /charges?idempotency_key=...`) or waits for the PSP webhook to settle `SUCCEEDED` or `FAILED` cleanly.

---

### Deep Dive 4: Reconciling Volatile Redis with Durable Order DB (Zero Oversell on Failover)

#### The Bottleneck & Failure Scenario
Redis Cluster uses **asynchronous replication** by default. Suppose Redis Master Shard #4 deducts 40 units of PS5 (`154 -> 114`), returns `201 Created` to 40 shoppers, and suffers an abrupt hardware crash 5 milliseconds later—*before* replicating those 40 decrements to its Replica. When Sentinel/Cluster promotes the Replica, its bucket counter resets to `154`! Forty units silently reappear, creating a **+40 unit oversell**. Conversely, if the Reservation Service crashes after Redis deduction but before publishing to Kafka, those units become orphaned reservations until TTL expires.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous Postgres Deduction on Every Request** | `RPO = 0` durability on every click. | Collapses under 5K TPS hot-SKU lock contention; defeats the purpose of Redis. | Non-flash standard checkout. |
| **B. Redis `appendfsync always` + Sync Replication Only** | Narrower loss window. | Cuts Redis throughput by 5–10x; still cannot eliminate split-brain edge cases without consensus. | Medium-throughput systems. |
| **C. Redis `WAIT 1` + Reserve Safety Buffer (1.5%) + Sharded PG Hard Guard + Continuous Reconciler** | Keeps `< 50ms` Redis speed; mathematically absorbs rare failover drift without cancelling customer orders; self-heals ghost leaks. | Slightly holds back 1.5% of stock until the final wave (released at T+2m once waves settle). | **Chosen Approach** (Battle-tested Black Friday pattern). |

#### Concrete Mechanics
```text
Physical Stock = 10,000 Units
  |-- 9,850 Exposed in Redis (64 Buckets) ---> Fast Path (5K TPS, <50ms)
  +--   150 Held in DB Reserve Buffer -------> Absorbs Redis Failover Drift

Continuous Reconciler (Every 10s during Flash Sale):
  Invariant: Physical_Stock == Confirmed_DB + Active_Redis + Available_Redis
  |-- Drift > 0 (Ghost Leak)?  -> Release orphaned reservations to buckets
  +-- Drift < 0 (Failover)?    -> Deduct from 150-unit DB Reserve Buffer
```

1. **Semi-Sync Redis Replication (`WAIT 1 20`):** Immediately after the bucket Lua script executes, issue `WAIT 1 20` (wait up to 20ms for 1 in-AZ replica ACK). In the 99.9% healthy case, this adds `< 1ms` while shrinking the replication loss window to near zero.
2. **The 1.5% Reserve Safety Buffer:** Never expose 100% of physical inventory to volatile Redis during the chaotic T+0–T+60s spike. Load **9,850 units** into Redis buckets and hold **150 units** in PostgreSQL's `reserve_buffer`. If a freak Redis primary failover causes 30 duplicate reservations to slip through and reach checkout confirmation, the Order Service cleanly draws those 30 units from `reserve_buffer`—delivering **zero oversells and zero cancelled customer orders**. Once the initial surge settles (e.g., T+3m), any unused buffer units are released into Redis as a final "Second-Chance Wave."
3. **Continuous 10-Second Inventory Reconciler:** A lightweight reconciliation job aggregates `SUM(available_buckets + active_reservations)` across the 64 Redis buckets and compares it against `physical_stock - confirmed_db_orders` (tracked via Kafka stream counter + periodic DB checkpoint). Any positive drift (leaked reservation) is reclaimed; any negative drift alerts on-call and decrements the reserve buffer.

---

### Deep Dive 5: Graceful Degradation, Priority Bulkheads & Kill Switches

#### The Bottleneck & Failure Scenario
Modern e-commerce checkout pages are deceptively complex: rendering a single checkout flow at Walmart or Amazon often invokes **20+ downstream services**—Personalized Recommendations ("Frequently Bought Together"), Product Reviews, Loyalty/Cashback Balance, Gift Wrap Options, Coupon Discovery, Live Chat, and Real-Time Email/SMS Notifications. During a 10M-user flash drop, a single non-critical dependency (like an ML Recommendation cluster or Loyalty DB) slowing from 20ms to 3 seconds ties up API Gateway threads and triggers a **full checkout meltdown**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Over-Provision All 25 Microservices 100x** | Zero UX degradation in theory. | Astronomically expensive; still vulnerable to one unscaled downstream DB or third-party SaaS timeout. | Never viable at Black Friday scale. |
| **B. Manual On-Call Config Changes** | Simple to set up initially. | Humans react in 5–15 minutes—the entire flash sale already crashed and ended in 10 seconds. | Slow-moving outages only. |
| **C. Tiered Service Criticality + Automated Kill Switches + Cell Bulkheads** | Protects Tier-0 revenue path automatically in `< 1s`; isolates flash sales from normal shoppers; cuts Black Friday infra cost by 70%. | Requires disciplined fallback UI states and pre-event Chaos / GameDay testing. | **Chosen Approach**. |

#### Concrete Mechanics
```text
Checkout Latency / Load Monitor (p99 & CPU)
  |-- Normal (<200ms):  [Tier 0: Core] + [Tier 1: Tax/Promo] + [Tier 2: All]
  |-- Elevated (350ms): Shed Tier 2 (Recs, Reviews, Recently Viewed -> OFF)
  |-- Critical (600ms): Defer Loyalty & Emails to Kafka + Static Shipping
  +-- Overload (>1s):   Throttle Edge Waiting Room Admission Rate by 50%
```

1. **Strict Tiering & Automatic Kill Switches:** Classify every dependency into three tiers controlled by an in-memory distributed flag store (pushed to sidecar/local memory in `< 1s`, zero network lookup per request):
   - **Tier 0 (Protected Core — Never Shed):** Edge Waiting Room, Admission Verification, Redis Reservation, Order DB Write, Payment Auth.
   - **Tier 1 (Degrade Gracefully):** Dynamic Shipping ETA -> fallback to static "Arrives in 3–5 business days"; External Tax API -> fallback to cached state/ZIP lookup table (reconciled post-capture).
   - **Tier 2 (Auto-Kill During Flash Window):** Recommendations, Reviews, Wishlists, Live Chat, Loyalty Points redemption (earn points asynchronously post-sale via Kafka), and synchronous Confirmation Emails (queued to Kafka low-priority topic).
2. **Flash-Sale Bulkhead Isolation (Dedicated Deployment Cell):** Route `/v1/flash-sales/*` and flash checkout traffic to a **physically isolated compute cluster, Redis Cluster, and DB connection pool** (`checkout-flash.shop.com`). Even if a 10M-user PS5 drop hits an unexpected bug or saturates its Redis shards, ordinary shoppers buying everyday groceries on the main site experience zero latency impact.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Redis Primary Shard Crash (1 of 64 buckets)** | `1/64` of stock temporarily unavailable; risk of ~10ms replication loss. | Automated Cluster failover (`< 5s`); Reservation Svc immediately routes around the unreachable bucket using the active-bucket bitmask; `WAIT 1` + 1.5% DB reserve buffer absorbs any lost writes. |
| **Primary PSP Rate-Limit (`429`) or Outage** | Admitted users fail checkout; reservations pile up and expire en masse. | **Per-PSP Token Bucket** + **Circuit Breaker**; automatically route new payment attempts via **Multi-PSP Orchestrator** (using portable Network Tokens) from Stripe to Adyen; temporarily pause Waiting Room admissions so shoppers aren't pulled into a broken checkout. |
| **Stock-Recycle Thundering Herd** | 1,500 abandoned carts expire at the exact `T+7:00` mark, triggering a second stampede. | Apply **random jitter (`±30s`)** to reservation expiration timestamps (`exp_ts = now + 420 + rand(-30, 30)`) so recycled inventory trickles smoothly back to the Waiting Room instead of spiking. |
| **Kafka Broker Slowdown / Consumer Lag** | Confirmed orders slow to appear in "My Orders" or fulfillment queue. | Tier-0 checkout writes `orders` + `outbox_events` directly to Sharded PostgreSQL; Kafka lag only delays async notifications/analytics and never blocks payment confirmation or oversell protection. |
| **Poison-Pill / Out-of-Order PSP Webhooks** | Late `payment.failed` webhook arrives after retry succeeded, cancelling a paid order. | Strict **monotonic state transitions** in PostgreSQL (`CONFIRMED` can never regress to `CANCELLED` via an older attempt webhook); poison messages route to DLQ after bounded retries. |

### Resiliency, Pre-Warming & Day-2 Readiness
- **Pre-Launch Runbook (T-60m to T-0m):** Never rely on reactive auto-scaling. Pre-scale API gateways, Reservation Services, Checkout pods, and Postgres read/write pools to **2x projected peak**; pre-warm CDN PoPs with countdown assets; pre-shard Redis SKU buckets and verify `SUM(buckets) == exposed_stock`; pre-engage Tier-2 kill switches 5 minutes before `T=0s`.
- **Adaptive Concurrency Limits (Little's Law):** Protect origin services using gradient-based adaptive concurrency limiters (like Netflix Concurrency Limits) that feed real-time saturation signals straight back to the **Edge Waiting Room** to tighten admission TPS dynamically before queues back up.
- **Load Testing & GameDays:** Run synthetic **shadow flash sales** (10M virtual edge requests + 5K origin TPS against a dummy `$0.01` SKU) two weeks before Black Friday, injecting chaos (killing a Redis primary and inducing a 2s PSP stall mid-drop) to verify zero oversells.

### Observability, Security & Fairness
- **Golden SLIs & P0 Alerts:**
  - *Correctness (P0 Page):* `oversell_count > 0` (must strictly be `0`), `duplicate_psp_charge_count > 0`, `reconciler_drift_abs > reserve_buffer * 0.5`.
  - *Funnel Health:* Edge WAF drop rate, Waiting Room queue depth & admission TPS, Reservation Lua p99 (`< 50ms`), Bucket skew ratio, Reservation-to-Paid conversion rate (sudden drop signals PSP or bot-hoarding anomaly!), and active Kill-Switch status.
- **End-to-End Tracing:** Attach `sale_trace_id` from Waiting Room admission token -> Reservation Lua -> Order DB -> PSP `metadata` -> Webhook so support/engineering can trace any single customer's checkout millisecond-by-millisecond.
- **PCI-DSS & Anti-Scalper Audit:** Card PAN/CVV never enters checkout servers (tokenized client-side via PSP Elements/Vault). Log anonymized device/IP/address/card-BIN fingerprints asynchronously to a **Post-Order Anti-Scalper Pipeline** that detects coordinated multi-account bots (e.g., 200 accounts shipping to the same freight-forwarder address with the same card prefix) and cancels fraudulent orders before warehouse fulfillment.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if the 10,000 PS5 units are physically spread across 200 regional warehouses (Walmart/Amazon) and a New York shopper buys stock only sitting in California?**
> Separate **Logical Allocation** from **Physical Fulfillment** when cross-region shipping is acceptable: deduct from a unified (or macro-regional: US-East/Central/West) sharded Redis pool during the 5-second drop, then run an async Fulfillment Optimizer post-order to assign the cheapest warehouse. If items are strictly store-pickup or same-day local delivery (e.g., Walmart Store Pickup), key the Redis buckets directly by `{geo_zone}:{sku_id}:b{0..k}` and require the user's ZIP/store selection *before* entering the Waiting Room.

**Q2: Why can't we just use Kubernetes HPA / AWS Auto Scaling to handle the 10M-user spike at midnight?**
> Reactive auto-scaling measures CPU/QPS over a 30–60s window and takes another 60–120s to pull container images, warm JVM/JIT caches, and open DB connection pools. A 10,000-unit flash sale sells out in **3 to 5 seconds**—by the time the first new pod boots, the sale is already over and the site has crashed. Flash sales require **scheduled pre-warming** combined with **Edge Waiting Room pacing** so origin traffic stays inside a flat, pre-allocated envelope.

**Q3: How do you stop "Denial-of-Inventory" attacks where bots reserve all 10,000 units and intentionally never pay, locking out legitimate shoppers?**
> Layer four defenses: (1) Enforce a strict 1-unit limit per verified account/phone/device *before* entering the Waiting Room; (2) Keep checkout timers tight (5 minutes) with jittered auto-recycling; (3) Score accounts on **reserve-without-pay velocity**—any account or IP subnet that lets a reservation expire is shadow-banned from subsequent waves; (4) For ultra-contested sneaker/console drops, switch to **Pre-Authorized Checkout (Pay-First Hold)** where users register a payment token + shipping address in the lobby and the lottery auto-captures payment immediately upon winning, eliminating unpaid holds completely.

**Q4: What happens when 63 of the 64 Redis buckets hit zero while 40 units still sit in Bucket #12—won't users get false "Sold Out" errors?**
> No, because of two safeguards: (1) Every Reservation Service caches a 64-bit `active_buckets` bitmask refreshed every 200ms; if a user's primary hashed bucket returns `0`, the service marks that bit `0` locally and deterministically probes up to 3 remaining active buckets within the same request; (2) Once total remaining stock drops below 5% (~500 units), a background **Bucket Consolidation Worker** atomically drains sparse buckets into 2–4 active buckets so final-second shoppers never waste hops scanning empty shards.

**Q5: How do you stop a tech-savvy user from opening 10 browser tabs or running a curl loop to buy 10 units instead of 1?**
> We enforce defense-in-depth at three layers: (1) Edge Waiting Room binds each `queue_ticket` and `admission_token` to `user_id` (one active ticket per account); (2) Origin Reservation runs `SET user_limit:{sale}:{user}:{sku} {res_id} NX EX 86400` *before* touching any stock bucket—so 9 of 10 parallel requests immediately receive `409 Conflict` in `< 1ms`; (3) Sharded PostgreSQL enforces a hard `UNIQUE (user_id, sale_id, sku_id)` constraint on `orders` as the ultimate durable backstop.

**Q6: What if a customer's PSP payment succeeds 2 seconds AFTER their reservation expired and another shopper already bought the last unit?**
> First, our **2-minute grace buffer** (5:00 UI timer vs. 7:00 backend TTL) plus atomic `RESERVED -> PAYMENT_PENDING` lease extension prevents this race in 99.99% of cases because the sweeper never touches `PAYMENT_PENDING` rows. In the extreme edge case where a PSP webhook arrives 30 minutes late after a timeout, the Order Service checks our **1.5% DB reserve buffer** and fulfills the order seamlessly; if physical inventory is genuinely zero, an automated compensation workflow issues an immediate full PSP refund (idempotent key `refund:{order_id}`), sends an apology + store credit voucher, and logs a P1 incident for review.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Traffic Funnel (10M -> 5K TPS)** | **CDN Static Countdown** (4 Tbps edge) -> **Edge WAF/Bot Shield** -> **Edge Virtual Waiting Room** (lottery lobby + 60s Ed25519 `admission_token`). |
| **Atomic Inventory Deduction** | **Sharded Redis Cluster SKU Buckets** (`K = 64` per hot SKU) + single-slot **Lua script** + active-bucket bitmask + tail bucket merger (`< 50ms`). |
| **Per-User Purchase Cap** | Two-step atomic gate: `SET user_limit:{sale}:{uid}:{sku} NX` first -> deduct bucket (compensate on failure) + DB `UNIQUE (user_id, sale_id, sku_id)`. |
| **Checkout & Payment Saga** | `RESERVED` (5m UI / 7m hard TTL) -> extend lease to `PAYMENT_PENDING` -> **Idempotent PSP Auth** (`pay:{order_id}:1`) -> `CONFIRMED` or **Auto-Release**. |
| **Deterministic Expiration** | Never trust Redis pub/sub keyspace events; use per-bucket **Expiry ZSET + 2s Sweeper** with ±30s jitter to prevent recycle stampedes. |
| **Redis Failover & Zero Oversell** | Semi-sync `WAIT 1` + **1.5% DB Reserve Buffer** + **Sharded Postgres (by `user_id`)** + continuous 10s Inventory Reconciler. |
| **Graceful Degradation** | **Dedicated Flash-Sale Bulkhead Cell** + dynamic `< 1s` **Kill Switches** shedding Tier-2 services (Recs, Reviews, Loyalty, Emails) + **pre-warming** (no HPA). |
