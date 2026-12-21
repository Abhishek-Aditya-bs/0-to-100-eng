# Design a High-Concurrency Limited-Inventory Voucher / "First N Users Free" Allocation System

> **Target Context:** Concurrency & Locking (Intuit, Walmart, Amazon, Goldman Sachs)

---

## 1. Problem Overview & Core Architectural Tension

A High-Concurrency Limited-Inventory Voucher ("First N Users Free") Allocation System distributes a strictly capped promotional pool—such as **"First 100,000 Users Get $20 Free"** ($2,000,000 total budget)—at an exact campaign launch timestamp (`T = 00:00:00`). Unlike steady-state e-commerce inventory that sells gradually over days, a flash voucher drop triggers a **vertical traffic cliff**: millions of mobile apps, web browsers, and automated bot scripts fire claim requests in the exact same second, draining the entire allocation in hundreds of milliseconds.

Three core architectural tensions make this problem a classic test of distributed concurrency and financial correctness:

1. **Zero Budget Overshoot (`<= N`) vs. 2M RPS Instant Burst:** A single database row lock (`UPDATE campaigns SET remaining = remaining - 1`) tops out around `~1,000 TPS`, and even a single Redis counter hits a single-core wall around `~80,000 ops/sec`. Scaling horizontally across nodes solves throughput—but naive distributed counters race and overshoot `N`, turning a capped $2M marketing budget into an uncapped financial liability.
2. **Sub-50ms Claim UX vs. Strict Once-Per-User & Anti-Sybil Integrity:** Users furiously double-tap on flaky mobile networks, open multiple devices simultaneously, and malicious actors deploy bot farms with thousands of fresh accounts. Enforcing `<= 1` voucher per real user without serializing the entire cluster on global locks requires careful decoupling of user deduplication from quota allocation.
3. **In-Memory Speed vs. Crash / Split-Brain Durability:** Handling hundreds of thousands of atomic decrements per second demands RAM-speed execution (local memory + Redis). Yet in-memory primaries crash and replicate asynchronously; a naive Redis failover after a crash resurrects already-spent quota and causes silent budget overshoot unless backed by an authoritative, fenced conservation model.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Campaign Configuration & Pre-Allocation:** Marketing/FinOps configures a campaign with exact unit cap `N` (e.g., `100,000`), face value (`$20.00`), eligibility rules, start time, claim TTL (e.g., `24h`), and optional expiry recycling policy.
2. **High-Concurrency Atomic Claim ("First N"):** Authenticated users tap "Claim" at launch; the system grants a unique, bound voucher to at most `N` distinct users and immediately returns a clean `"Sold Out"` response to everyone else.
3. **Strict Once-Per-User & Anti-Abuse Enforcement:** Guarantee a single user cannot claim twice across retries, parallel taps, or multi-device races, and block Sybil/bot-farm draining via device/payment fingerprinting and risk checks.
4. **Two-Phase Checkout Redemption:** Claimed vouchers are stored in the user's wallet and later applied at checkout via a two-phase `LOCK -> REDEEM` (or `RELEASE` on payment failure) lifecycle so a single voucher can never be double-spent across concurrent orders.
5. **Expiry Recycling & Financial Audit Ledger:** Automatically expire unclaimed-at-checkout vouchers past their TTL, optionally recycle unused budget back into controlled waves, and maintain an immutable audit trail proving total redeemed value never exceeds `N × face_value`.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Budget Conservation (Top Priority)** | **Strict zero overshoot** (`allocated <= N`, zero extra dollar liability); configurable bounded-overshoot mode (`< 0.5%`) only if explicitly approved by business. |
| **Uniqueness / Idempotency** | **Strictly `<= 1` voucher per `(campaign_id, user_id)`**; idempotent retries return the original claimed voucher without consuming extra quota. |
| **Throughput (Burst Scale)** | Absorb **2,000,000 RPS** instant burst at Edge; sustain **400,000–600,000 RPS** authenticated claim attempts at the Allocator tier without cascading failure. |
| **Latency** | Claim API: `< 50ms` p99 (including fast `"Sold Out"` rejections `< 10ms` at Edge); Checkout Lock/Redeem: `< 100ms` p99. |
| **Availability & Isolation** | **99.99%** edge availability; **strict bulkhead isolation** so a viral promo stampede can never degrade core retail checkout or payments. |
| **Durability & Auditability** | **RPO = 0** on confirmed claims and redemptions; immutable append-only ledger for every mint, lease, claim, redeem, and recycle event. |

### Out of Scope
- Core e-commerce cart, payment processing, and order fulfillment (we expose `lock`, `redeem`, and `release` hooks to Checkout).
- Training offline fraud/bot ML models (we integrate real-time risk scores and device attestation tokens at the Edge).
- Push notification / SMS fan-out infrastructure that announces the campaign drop.

---

## 3. Back-of-the-Envelope Estimations

Consider a flagship launch—**"First 100,000 Users Get $20 Free"** (`$2,000,000` budget)—triggered by a broadcast push notification / live event countdown at `T = 00:00:00`.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Campaign Cap & Liability** | 100,000 vouchers × $20.00 | **$2,000,000 hard cap** |
| **Instant Peak Burst (Edge)** | 10M notified users, 20% tap within 1st second | **2,000,000 RPS** |
| **Post-Edge Allocator Load** | 75% shed at Edge (bots, jitter/waiting room, fast sold-out) | **~500,000 RPS** |
| **Peak Bandwidth (Edge)** | 2M RPS × ~1 KB (req + resp) | **~2 GB/s (~16 Gbps)** |
| **Total Winning Claims** | Strictly capped at `N` | **100,000 writes** (drains in `~0.2s–2s`) |
| **Single Postgres Row Lock** | Contended `UPDATE` on 1 campaign row | **~500–1,500 TPS** (1,000x too slow) |
| **Single Redis Counter Key** | Single-threaded Lua `DECR` on 1 shard | **~60,000–100,000 ops/sec** (5x–20x too slow) |
| **Voucher Metadata / Campaign** | 100,000 rows × 512 B | **~50 MB** (1,000 campaigns/yr = `50 GB/yr`) |
| **Dedup Cache RAM / Campaign** | 5M unique attempting users × 48 B | **~240 MB RAM** (fits easily in Redis) |
| **5-Year Audit Ledger Storage** | 100K × 5 lifecycle events × 250 B × 1,000/yr × 5 yr | **~625 GB** |

### Architectural Implications
- **Storage Is Tiny; Contention Is Everything:** The entire campaign's winning dataset (`50 MB`) fits in a single server's L3 cache. We are **not** solving a storage-volume problem—we are solving an extreme **write-contention and admission-control problem** where 2M concurrent actors fight over a single logical counter.
- **Single Counter (DB or Redis) Cannot Survive:** Even after shedding 75% of traffic at the Edge, **500,000 RPS** still overwhelms a single Redis core by `5x–8x` and a single SQL row by `500x`. We must **eliminate the hot key** via **Sharded Quota Buckets + Local In-Memory Edge Quota Leases**.
- **Edge Sold-Out Short-Circuit Is Mandatory:** Once the 100,000th voucher is claimed (within `< 1s`), another **1.9M+ RPS** of trailing taps keep arriving for minutes. Pushing a `"Sold Out"` signal to the Edge in `< 200ms` absorbs 99% of post-drain traffic at zero origin cost.

---

## 4. Core Entities & Data Model

To prevent budget overshoot even when caches crash, our data model follows one foundational invariant: **never rely on a mutable counter in RAM as the financial source of truth.** Instead, model the `N = 100,000` budget as **100,000 discrete, pre-minted serial tokens (`1..100,000`)** parceled out in disjoint ranges by a strongly consistent Lease Authority.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Campaign Config & Authoritative Lease Ledger** | **PostgreSQL (Multi-AZ Sync Standby, `RPO = 0`)** | Low QPS (thousands of lease ops per campaign, not millions), demands strict serializable range partitioning so two shards never receive overlapping serial ranges. |
| **User Vouchers & Checkout Redemption State** | **Sharded PostgreSQL (sharded by `user_id`)** | Enforces `UNIQUE(campaign_id, user_id)` and `UNIQUE(campaign_id, voucher_serial)` (via global/campaign-keyed unique index or serial partition); supports ACID row locks for checkout `LOCK -> REDEEM`. |
| **Hot Dedup & Sharded Quota Buckets** | **Redis Cluster (Hash-Tagged Shards)** | Sub-millisecond atomic Lua scripts for per-user dedup (`{user:uid}`) and sharded quota pools (`{camp:cid:bkt:0..63}`). |
| **Edge Local Leases** | **Allocator Pod RAM (`AtomicLong` / Ring Buffer)** | Lock-free nanoseconds-scale serial dispensing inside stateless pods, multiplying throughput to millions of RPS without hitting Redis per request. |
| **Durable Claim Pipeline** | **Kafka (`acks=all`, `min.insync.replicas=2`)** | Smooths the 100K-write spike into Postgres without dropping accepted claims; provides replayable ordered log for crash recovery and analytics. |

### Concrete Schema Outline (PostgreSQL)

```sql
-- 1. Campaign Definition (Control Plane DB)
CREATE TABLE campaigns (
  campaign_id        UUID        PRIMARY KEY,
  name               TEXT        NOT NULL,
  face_value_minor   BIGINT      NOT NULL,  -- e.g., 2000 ($20.00 in cents)
  currency_code      CHAR(3)     NOT NULL,
  total_quota        INT         NOT NULL,  -- N = 100,000
  next_unleased_seq  INT         NOT NULL DEFAULT 1, -- Next free serial
  claim_ttl_seconds  INT         NOT NULL DEFAULT 86400,
  recycle_enabled    BOOLEAN     NOT NULL DEFAULT TRUE,
  status             VARCHAR(20) NOT NULL,  -- DRAFT|ACTIVE|SOLD_OUT|ENDED
  starts_at          TIMESTAMPTZ NOT NULL,
  ends_at            TIMESTAMPTZ NOT NULL,
  version            BIGINT      NOT NULL DEFAULT 1
);

-- 2. Authoritative Disjoint Serial Leases (Control Plane DB)
-- Invariant: [serial_start, serial_end] ranges NEVER overlap for a campaign!
CREATE TABLE quota_leases (
  lease_id        UUID        PRIMARY KEY,
  campaign_id     UUID        NOT NULL REFERENCES campaigns(campaign_id),
  redis_shard_id  SMALLINT    NOT NULL,      -- 0..63
  owner_node_id   VARCHAR(64) NOT NULL,      -- Allocator pod or shard owner
  fencing_epoch   BIGINT      NOT NULL,      -- Monotonic epoch on failover
  serial_start    INT         NOT NULL,      -- Inclusive (e.g., 1001)
  serial_end      INT         NOT NULL,      -- Inclusive (e.g., 1100)
  reuse_gen       SMALLINT    NOT NULL DEFAULT 0, -- Increments on recycle
  status          VARCHAR(20) NOT NULL,      -- ACTIVE|DRAINED|FENCED|EXPIRED
  expires_at      TIMESTAMPTZ NOT NULL,
  CHECK (serial_start <= serial_end)
);
CREATE INDEX idx_lease_camp_status ON quota_leases (campaign_id, status);

-- 3. User Vouchers (Sharded by user_id for wallet & checkout queries)
CREATE TABLE user_vouchers (
  user_id          UUID        NOT NULL,     -- Shard Key
  voucher_id       UUID        NOT NULL,     -- Opaque public ID
  campaign_id      UUID        NOT NULL,
  voucher_serial   INT         NOT NULL,     -- 1..N (from leased range)
  reuse_gen        SMALLINT    NOT NULL DEFAULT 0,
  lease_id         UUID        NOT NULL,
  face_value_minor BIGINT      NOT NULL,
  currency_code    CHAR(3)     NOT NULL,
  status           VARCHAR(24) NOT NULL,     -- CLAIMED|LOCKED|REDEEMED|EXPIRED
  order_id         UUID,                     -- Set during LOCKED/REDEEMED
  claimed_at       TIMESTAMPTZ NOT NULL,
  expires_at       TIMESTAMPTZ NOT NULL,
  lock_expires_at  TIMESTAMPTZ,
  version          BIGINT      NOT NULL DEFAULT 1, -- Optimistic lock
  PRIMARY KEY (user_id, voucher_id),
  UNIQUE (user_id, campaign_id)              -- Strictly <= 1 per user!
);
CREATE INDEX idx_voucher_expiry ON user_vouchers (status, expires_at)
  WHERE status IN ('CLAIMED', 'LOCKED');

-- 4. Serial Uniqueness & Audit Ledger (Partitioned by campaign_id)
-- Guarantees serial S (at reuse_gen G) can NEVER be redeemed twice globally!
CREATE TABLE voucher_serial_registry (
  campaign_id      UUID        NOT NULL,
  voucher_serial   INT         NOT NULL,
  reuse_gen        SMALLINT    NOT NULL DEFAULT 0,
  user_id          UUID        NOT NULL,
  voucher_id       UUID        NOT NULL,
  status           VARCHAR(24) NOT NULL,     -- CLAIMED|REDEEMED|RECYCLED
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (campaign_id, voucher_serial, reuse_gen)
);
```

> **Why split `user_vouchers` and `voucher_serial_registry`?** Sharding `user_vouchers` by `user_id` makes wallet reads, once-per-user constraints, and checkout locks fast single-shard transactions. Partitioning `voucher_serial_registry` by `campaign_id` adds an ironclad global `PRIMARY KEY (campaign_id, voucher_serial, reuse_gen)` backstop ensuring that even after a Redis split-brain, serial `#412` can **never** be committed or redeemed by two users.

---

## 5. API & System Interface Contract

All mutating APIs require `Authorization: Bearer <JWT>`, a client-generated `Idempotency-Key`, and (for claims) an edge-verified device attestation header (`X-Device-Attest`).

### 1. Claim Limited Voucher (Hot Path — 2M RPS Edge)
```http
POST /v1/campaigns/{campaign_id}/claim
Authorization: Bearer <user_jwt>
Idempotency-Key: claim_camp42_usr9901
X-Device-Attest: <signed_app_attest_token>
```
**Response (`201 Created` on new claim, `200 OK` on idempotent retry):**
```json
{
  "voucher_id": "vch_8f3a9c12",
  "campaign_id": "camp_42",
  "face_value_minor": 2000,
  "currency_code": "USD",
  "status": "CLAIMED",
  "expires_at": "2026-12-22T16:50:00Z",
  "claim_receipt": "<hmac_signed_receipt_jwt>"
}
```
*Error Contracts:* `410 Gone` (`SOLD_OUT` — served directly at Edge once drained), `409 Conflict` (`ALREADY_CLAIMED` — includes existing `voucher_id`), `429 Too Many Requests` (`RATE_LIMITED` / waiting-room retry-after).

### 2. Lock Voucher at Checkout (Phase 1 of Redemption)
```http
POST /v1/vouchers/{voucher_id}/lock
Idempotency-Key: lock_ord8812_vch8f3a
```
**Request:**
```json
{
  "user_id": "usr_9901",
  "order_id": "ord_8812",
  "order_subtotal_minor": 6500,
  "claim_receipt": "<optional_signed_receipt_for_instant_redemption>"
}
```
**Response (`200 OK`):**
```json
{
  "voucher_id": "vch_8f3a9c12",
  "status": "LOCKED",
  "discount_minor": 2000,
  "lock_expires_at": "2026-12-21T17:05:00Z",
  "version": 2
}
```

### 3. Commit Redemption / Release Lock (Phase 2 of Redemption)
```http
POST /v1/vouchers/{voucher_id}/redeem
Idempotency-Key: redeem_ord8812_vch8f3a
```
**Request:** `{ "user_id": "usr_9901", "order_id": "ord_8812", "expected_version": 2 }`
*(If payment fails or the user abandons checkout, Checkout Service calls `POST /v1/vouchers/{voucher_id}/release` with the same `order_id` to restore status to `CLAIMED` if `expires_at > NOW()`.)*

### 4. List User Voucher Wallet (Read Path)
```http
GET /v1/users/me/vouchers?status=CLAIMED&limit=20&cursor=eyJ0cyI6...
```
*Returns cursor-paginated vouchers from the user's Postgres shard (cached in Redis with write-through invalidation).*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits the viral claim stampede from transactional checkout across four isolated layers: **Edge Admission Shield**, **Stateless Allocator Tier (with Local Leases)**, **Redis Sharded Coordination Layer**, and **Durable Settlement & Redemption Tier**.

```text
                       +----------------------------+
                       | Edge CDN / WAF / Gateway   |
                       | - Bot/Attest Check         |
                       | - Waiting Room / Jitter    |
                       | - Fast "Sold Out" Flag     |
                       +-------------+--------------+
                                     | (~500K RPS Auth Claims)
                                     v
                       +----------------------------+
                       | Voucher Allocator Pods     |
                       | (100+ Stateless Instances) |
                       | [Local RAM Lease Buffer]   |
                       +------+-------------+-------+
                              |             |
            (1) User Dedup    |             | (2) Refill Lease / Tail Pop
            {user:uid}        v             v {camp:cid:bkt:0..63}
                       +------+-------------+-------+
                       | Redis Cluster              |
                       | - User Dedup Shards        |
                       | - 64 Quota Bucket Shards   |
                       | - 64-bit Non-Empty Bitmap  |
                       +-------------+--------------+
                                     |
         (Pre-Minted Disjoint        | (3) Durable Claim Event
          Serial Ranges)             |     (acks=all)
  +-----------------------+          v
  | Control Plane:        |   +------+--------------+
  | Lease Authority PG    |   | Kafka:              |
  | (quota_leases +       |   | voucher.claimed     |
  |  fencing_epoch)       |   +------+--------------+
  +-----------+-----------+          |
              |                      v
              |               +------+--------------+
              +-------------->| Settlement Workers  |
                              | (Batch Upsert +     |
                              |  Serial Registry)   |
                              +------+--------------+
                                     |
                                     v
                              +------+--------------+    +----------------+
                              | Sharded Voucher PG  |<---+ Checkout Svc   |
                              | - user_vouchers     |    | (Lock/Redeem/  |
                              | - serial_registry   |    |  Release)      |
                              +------+--------------+    +----------------+
                                     ^
                                     | (Expire & Wave Recycle)
                              +------+--------------+
                              | Expiry & Lease      |
                              | Reconciler Worker   |
                              +---------------------+
```

### Claim Write Path Walkthrough (T = 00:00:00 Burst)
1. **Edge Admission (`< 5ms`):** Edge CDN/WAF validates JWT signature, verifies `X-Device-Attest` (blocking headless bots), checks the local `SOLD_OUT` broadcast flag, and sheds invalid/post-drain traffic immediately with `410 Gone` or `429`.
2. **Per-User Atomic Dedup (`< 2ms`):** An Allocator Pod executes an atomic Redis Lua `SETNX` on `{user:<uid>}` for `(campaign_id, user_id)` (and optional device/payment fingerprint check). If the user already claimed or has an in-flight claim, the pod returns the existing voucher or `409 Conflict` immediately—never touching quota!
3. **Local RAM Serial Dispensing (`< 0.1ms`):** The Allocator Pod pops the next discrete `voucher_serial` (e.g., `#42,819`) from its local in-memory leased range (`AtomicLong`). If its local lease is empty, it borrows a fresh sub-batch from a non-empty Redis Quota Bucket (Deep Dive 1).
4. **Durable Commit & Receipt (`< 15ms`):** Depending on strictness mode (Deep Dive 3), the pod writes the claim record to Kafka (`acks=all`, or synchronously to the serial registry for strict financial promos), stamps `{user:<uid>}` in Redis with `CLAIMED:vch_8f3a:42819`, and returns `201 Created` with an HMAC-signed `claim_receipt`.
5. **Async DB Settlement:** Settlement Workers consume `voucher.claimed` in micro-batches (500 rows/tx) and upsert into `user_vouchers` and `voucher_serial_registry` idempotently.

### Checkout Redemption & Read Path Walkthrough
1. **Wallet Read:** `GET /v1/users/me/vouchers` reads from the user-sharded cache/Postgres (`< 15ms` p99).
2. **Checkout Two-Phase Redeem:** When the user checks out, Checkout Service calls `POST /lock` (atomic SQL row lock moving `CLAIMED -> LOCKED`). If the user clicks checkout 100ms after claiming—before Kafka finishes settling—`/lock` accepts the signed `claim_receipt` and performs a synchronous write-through upsert first (zero read-your-own-writes gap!). After payment succeeds, Checkout calls `POST /redeem` (`LOCKED -> REDEEMED`).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram hides five brutal concurrency walls. Any one of them—a hot Redis counter, parallel mobile taps, a Redis primary failover, a checkout-vs-expiry race, or post-drain traffic—will either melt the cluster or blow the $2M budget. Let's solve each one rigorously.

---

### Deep Dive 1: Eliminating the Single-Counter Hot Key Bottleneck

#### The Bottleneck & Failure Scenario
Even after Edge filtering drops 2M RPS down to **500,000 RPS**, routing every claim to a single Redis key (`DECR camp:42:remaining`) pins 100% of traffic to **one single-threaded Redis CPU core**. That core saturates at `~80,000 ops/sec`, queueing TCP connections until latency spikes past 5 seconds and clients retry—amplifying traffic to 1.5M RPS and triggering a full outage. Simply sharding Redis into `K = 64` buckets helps (`64 × 80K = 5.1M ops/sec` theoretical), **but** introduces two new problems: (1) network round-trips to Redis on every claim still burn huge cluster CPU/bandwidth, and (2) **bucket skew / stranding**—Shard 7 hits `0` while Shard 42 still holds `600` vouchers, causing false `"Sold Out"` errors while budget remains unspent.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single DB Row (`FOR UPDATE`)** | Trivial strict zero-overshoot. | Caps at `~1,000 TPS`; catastrophic lock contention at 500K RPS. | Low-concurrency admin promos (<500 RPS). |
| **B. Single Redis Counter (`DECR`)** | Simple atomic Lua; ~80K ops/sec. | Single-core hot-key ceiling; melts under 500K RPS; failover overshoot risk. | Medium promos (<30K RPS). |
| **C. Sharded Redis Buckets Only (K=64)** | Scales linearly across 64 cores; zero pod-level stranding. | Every claim still pays Redis RTT + serialization; requires cross-shard fallback when a shard empties. | High-burst campaigns (~100K–300K RPS) with tight tail fairness. |
| **D. 3-Tier Hierarchy: Sharded Redis Buckets + Adaptive Local Edge Leases + Dynamic Borrowing** | **5M+ RPS** in local pod RAM; sub-ms dispense; exact zero-overshoot via disjoint serial ranges; adaptive tail-shrink prevents stranding. | More complex lease lifecycle & crash reclamation for unused pod leases. | **Chosen Approach** (2M RPS flash drops). |

#### Concrete Mechanics
1. **Tier 1 — Pre-Partitioned Redis Quota Buckets (`K = 64`):** Before launch (`T - 5 min`), the Control Plane Lease Authority divides serials `1..100,000` into `64` **disjoint ranges** (~1,562 serials each) and loads each range into its own Redis Cluster hash-tagged slot (`{camp:42:bkt:0}` .. `{camp:42:bkt:63}`). It also sets all 64 bits in a compact `non_empty_bitmap` (`0xFFFFFFFFFFFFFFFF`).
2. **Tier 2 — Adaptive Local In-Memory Leases on Allocator Pods:** Each stateless Allocator Pod maintains a lock-free local range (`AtomicInteger nextSerial`, `int endSerial`). When empty, the pod executes a single Redis Lua call against a bucket to **pop a contiguous sub-range** `[s_start, s_end]`.
   - **Adaptive Batch Sizing:** Batch size dynamically shrinks as the bucket drains: `lease_size = clamp(1, 100, floor(bucket_remaining * 0.05))`.
   - When `bucket_remaining = 1,500`, a pod leases `75` serials in 1 Redis call and serves `75` users purely from RAM (`75x` Redis load reduction!).
   - In the final tail (`bucket_remaining < 20`), `lease_size` automatically collapses to `1`, turning into exact single-unit pops so no pod strands dozens of vouchers.
3. **Tier 3 — Dynamic Bucket Borrowing & Tail-Drain Reclamation:**
   - When a pod's preferred bucket returns `EMPTY`, the bucket clears its bit in the `non_empty_bitmap`. The pod reads the bitmap (cached locally for 20ms) and immediately **borrows** from a randomly chosen non-empty sibling bucket—eliminating false `"Sold Out"` responses.
   - **Active Lease Return (Zero Stranding):** Every pod runs a lightweight `50ms` ticker. If a pod has served `0` claims in the last `50ms` (cold pod) OR the global bitmap shows `< 4` non-empty buckets left (Tail-Drain Mode), the pod atomically zeroes its local `endSerial` and pushes its remaining unused sub-range `[nextSerial, endSerial]` back to its Redis bucket.
   - **Mathematical Zero-Overshoot Guarantee:** Every serial `1..100,000` exists in **at most one place** at any instant (Lease Authority, one Redis bucket, one pod's RAM, or one user's claim). Total dispensed can **never** exceed `100,000` by even 1 unit!

```text
          [Lease Authority PG: Disjoint Ranges 1..100,000]
                                 | (Pre-load T-5m)
         +-----------------------+-----------------------+
         v                       v                       v
  [Redis Bucket 0]        [Redis Bucket 1]  ...   [Redis Bucket 63]
  [1 .. 1,562]            [1,563 .. 3,124]        [98,439 .. 100,000]
    |   ^ (Tail Return)     |
    |   |                   | (Borrow when Bucket 0 hits 0 via
    v   |                   |  64-bit Non-Empty Bitmap)
  [Allocator Pod A]       [Allocator Pod B]
  RAM Lease: [1..75]      RAM Lease: [1563..1637]
  AtomicInc -> 50K RPS/pod (zero Redis RTT per claim!)
```

---

### Deep Dive 2: Strictly Once-Per-User Claim Idempotency & Anti-Sybil Defenses

#### The Bottleneck & Failure Scenario
Two real-world attacks break naive claim endpoints:
1. **Concurrency Double-Claim:** A user taps "Claim" 5 times in 100ms, or runs a script firing 20 parallel HTTP requests with the same `user_id` across phone + tablet + laptop. Those 20 requests land on **20 different Allocator Pods** simultaneously. If pods pop a voucher *first* and check uniqueness *later*, one user drains 20 vouchers (or forces messy compensating rollbacks under peak load).
2. **Sybil / Bot-Farm Draining:** An attacker registers 50,000 fake accounts before launch and runs headless scripts from residential proxies, stealing `$1,000,000` of vouchers in 200ms before genuine customers see the push notification.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. App Check-Then-Act (`GET` then `SET`)** | Simple code. | Classic TOCTOU race; parallel requests all read `null` and claim multiple vouchers. | Never in production. |
| **B. Postgres `UNIQUE(campaign_id, user_id)` Only** | Ironclad durability. | Sending 500K RPS directly to Postgres melts connection pools and locks. | Low-QPS flows (<5K RPS). |
| **C. Single-Key Redis Lua (`SETNX` + `DECR` on 1 Shard)** | Atomic in 1 RTT. | Forces all users AND the global counter onto **1 Redis shard** -> re-introduces the hot-key bottleneck! | Small campaigns (<50K RPS). |
| **D. Two-Phase User-First Dedup (`{user:uid}`) + Decoupled Local/Sharded Serial Pop + Postgres Backstop** | Horizontally sharded across ALL Redis nodes; zero wasted quota on parallel taps; Postgres `UNIQUE` enforces final durability. | Must handle crash between User-Reserve and Serial-Pop via short `PENDING` lease TTL. | **Chosen Approach** (2M RPS scale). |

#### Concrete Mechanics
Because user dedup is sharded by `user_id` (`{user:9901}`) while quota buckets are sharded by bucket ID (`{camp:42:bkt:0..63}`), they live on **different Redis Cluster slots** and cannot run in one Lua script. We solve this cleanly using **Reserve-User-First, Allocate-Serial-Second**:

1. **Step 1 — Atomic User Gate (Lua on `{user:<uid>}`):**
   ```lua
   -- KEYS[1] = "claim:{user:9901}:camp42", ARGV[1] = "PENDING:<req_id>"
   local existing = redis.call("GET", KEYS[1])
   if existing then return existing end
   redis.call("SET", KEYS[1], ARGV[1], "EX", 10) -- 10s PENDING lease
   return "ACQUIRED"
   ```
   Out of 20 parallel taps across 20 pods, **strictly 1 pod** receives `"ACQUIRED"`. The other 19 immediately see `"PENDING:<req_id>"` (retry after 50ms) or `"CLAIMED:<vch_id>"` (return `200 OK` idempotently). Zero quota is touched by duplicates!
2. **Step 2 — Pop Disjoint Serial:** Only the single winning pod pops serial `#42,819` from its local RAM lease (or borrows from a Redis bucket).
3. **Step 3 — Finalize or Release Gate:**
   - If a serial was obtained: atomically update `KEYS[1]` to `"CLAIMED:vch_8f3a:42819"` with TTL = `campaign_duration + 7d` and emit durable claim event.
   - If the campaign is `SOLD_OUT`: overwrite `KEYS[1]` to `"SOLD_OUT"` (TTL `60s`) and return `410 Gone`.
   - If the winning pod crashes *between* Step 1 and Step 3, the `10s` `PENDING` TTL expires so the user can retry cleanly (and if Step 2 already popped a serial in RAM, the crashed pod's lease audit reclaims it).
4. **Anti-Sybil & Bot-Farm Hardening (Defense-in-Depth):**
   - **Edge Attestation:** Require hardware-backed client integrity tokens (Apple App Attest / Google Play Integrity) or dynamic Edge Proof-of-Work challenge for web clients; reject headless bots before hitting Allocators.
   - **Cross-Account Identity Anchors:** In addition to `user_id`, run a fast Redis `SETNX` on `camp42:fp:<hash(device_id)>` (capped at `<= 2` per device for shared family tablets) and `camp42:pay:<hash(verified_phone_or_card_bin_last4)>` (`<= 1`), plus account-age eligibility (`account_created_at < campaign_announced_at`) to neutralize freshly spun-up Sybil farms.

```text
  User Taps x3 Simultaneously (Phone + Tablet + Retry)
     |             |             |
     v             v             v
  [Pod A]       [Pod B]       [Pod C]
     |             |             |
     +------+------+------+------+
            v             v
     [Redis Shard {user:9901}: Atomic Lua SETNX]
            |             |
   "ACQUIRED" (1 winner)  +--> "PENDING" / "CLAIMED" (2 blocked!)
            |
            v
   [Pod A pops Serial #42819 from Local RAM Lease]
            |
            v
   [Commit Durable Log + Mark {user:9901} = CLAIMED:#42819]
            |
            v
   [PG Shards: UNIQUE(user_id, camp_id) & PK(camp_id, serial)]
```

---

### Deep Dive 3: Handling Split-Brain & Redis Failover Without Budget Overshoot

#### The Bottleneck & Failure Scenario
Redis Cluster uses **asynchronous replication** by default. Suppose Redis Bucket 7 (`[10,000..11,562]`) dispenses 1,200 serials (`[10,000..11,199]`) in 15ms and then its primary VM kernel-panics before the last 5ms of replication bytes reach its replica. Sentinel/Cluster promotes the replica, whose counter is stale by **400 units**—it still thinks `[10,800..11,562]` are available! Worse, under a network partition (split-brain), an isolated old primary continues serving pods for `node-timeout` (e.g., 5s) while the new primary also hands out leases. With naive integer counters, both sides decrement down to `0` and you mint **100,400+ vouchers**—violating the hard `$2,000,000` cap.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Redis Async Replication (Integer `DECR`)** | Fastest (`< 1ms`). | Guaranteed budget overshoot on primary crash or split-brain. | Unacceptable for strict financial caps. |
| **B. Redis `WAIT` (Sync Replication)** | Reduces window of lost writes. | Not true linearizability (still fails on failover + partition); kills latency/throughput during replication stalls. | Best-effort caches only. |
| **C. Raft/CP Store (etcd / CockroachDB) per Claim** | Strict linearizability per request. | Caps out around ~10K–20K writes/sec per consensus group; cannot absorb 500K RPS burst. | Control plane / Lease Authority only. |
| **D. Pre-Minted Disjoint Serial Pool + Fenced Lease Authority + `voucher_serial_registry` Backstop** | **Mathematically impossible to redeem > `N` units** even under Redis split-brain; keeps 500K+ RPS RAM speed! | Requires explicit choice of Sync vs. Async confirmation semantics on the claim API. | **Chosen Approach** (Goldman Sachs / Intuit / Amazon grade). |

#### Concrete Mechanics
1. **Why Pre-Minted Serials Defeat Split-Brain:** Because every unit in the `$2M` budget has an explicit identity (`serial 1..100,000`), a stale Redis replica or split-brain primary can **never invent serial `#100,001`**. The worst it can do is hand out a **duplicate serial** (e.g., `#10,805`) that was already leased before the crash.
2. **Epoch Fencing on Failover:** Every Redis bucket stores `(fencing_epoch, range_start, range_end)`. When a Redis shard restarts or promotes a replica:
   - Its in-memory state is **not trusted** automatically (we run Redis quota buckets with **no stale-replica promotion of live ranges**—a promoted replica boots **empty / quarantined** with `state = FENCED`).
   - The Control Plane Lease Authority increments `fencing_epoch`, marks the crashed shard's old lease `FENCED`, audits which serials in that old range were durably committed in `voucher_serial_registry` / Kafka, and loads only the **uncommitted remainder** (or pulls from a pre-held 2% standby reserve) into the healthy shard under `fencing_epoch + 1`.
3. **The Business Trade-Off: Strict Zero-Overshoot vs. Bounded-Overshoot Mode:**
   - **Strict Zero-Overshoot Mode (Financial / Banking Promo — Goldman Sachs / Intuit):** The Allocator Pod only returns `201 Created` *after* a fast synchronous write to `voucher_serial_registry` (partitioned across 16 Postgres shards by `hash(campaign_id, serial)` -> 16 × 10K batch inserts/sec = `160K TPS`, well matched to draining 100K vouchers in ~0.7s!). If a split-brain hands out duplicate serial `#10,805`, the second insert hits `PK violation` and transparently retries with a fresh serial (or returns `410 Gone`). **Result: Literally `0` overshoot on both Claims AND Redemptions.**
   - **Bounded-Overshoot Mode (Mega-Retail Marketing — Walmart / Amazon):** For `< 15ms` p99 claim latency at 500K RPS, the Allocator returns `201 Created` after local RAM pop + Kafka `acks=all` (avoiding synchronous Postgres latency). In the rare `0.01%` case of a Redis crash causing a duplicate serial conflict during async settlement, Settlement Workers automatically resolve the conflict from a **pre-approved 0.5% Marketing Contingency Pool** (`500` spare vouchers = `$10K` max risk) or issue an apology notification before checkout. Even then, total redemptions remain strictly audited and bounded.

```text
  [Redis Bucket 7 Crashes Mid-Burst]
                |
                v
  [Promoted Replica Boots QUARANTINED (Empty, Rejects Leases)]
                |
                v
  [Lease Authority PG: Bump fencing_epoch 1 -> 2, Fence Old Lease]
                |
                +---> (Option A: Instant) Issue fresh disjoint range
                |     from 2% Standby Reserve -> Bucket 7 Resumes (< 1s)
                |
                +---> (Option B: Audit) Reconcile old range [10000..11562]
                      against voucher_serial_registry -> Recycle unused
                      serials safely (Zero duplicates, Zero overshoot!)
```

---

### Deep Dive 4: Two-Phase Claim vs. Redeem Lifecycle & Expiry Recycling

#### The Bottleneck & Failure Scenario
Claiming a voucher (`T = 0s`) does not immediately spend money; redemption happens minutes or hours later during checkout—and typically **25–40% of claimed vouchers expire unused**. Decoupling claim from redeem exposes two nasty race conditions:
1. **Checkout-vs-Expiry Race:** User A clicks "Place Order" at `T = 23:59:58` (2 seconds before TTL expiry). Payment gateway authorization takes 4 seconds. At `T = 24:00:00`, the Expiry Sweeper marks serial `#42,819` as `EXPIRED` and recycles it to User B. At `T = 24:00:02`, User A's payment succeeds. Both User A and User B now redeem serial `#42,819`—double-spending `$20`!
2. **Expiry Thundering Herd:** Because all 100,000 vouchers were claimed within 1 second (`T = 00:00:00`), all 35,000 unspent vouchers expire at the exact same second (`T + 24h`). Dripping them back into live Redis shards one-by-one causes frantic bot polling and flickering `"Sold Out / Available"` UI.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single-Phase Redeem-Only (First N to Pay)** | Zero expiry recycling needed. | Terrible UX (users lose discount mid-checkout after entering card); causes checkout DB stampede. | Flash-sale checkout coupons without wallet claim. |
| **B. Claim -> Redeem Directly (No Checkout Lock)** | One fewer state transition. | Vulnerable to double-spend across concurrent carts and Checkout-vs-Expiry races. | Never in production. |
| **C. Two-Phase `CLAIMED -> LOCKED -> REDEEMED` + Generation Fencing + Wave Recycling** | Eliminates double-spend & expiry races completely; smooths recycling into predictable drop waves. | Requires stuck-lock reclaimer (15-min timeout) for abandoned checkouts. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Two-Phase Reservation State Machine:**

```text
[UNALLOCATED] -(Lease)-> [LEASED] -(Claim)-> [CLAIMED (24h TTL)]
                                               |              |
                           (/lock: ver++,      |              | (Sweeper:
                            lock_ttl = 15m)    v              |  ONLY if
                                      [LOCKED_AT_CHECKOUT]    |  CLAIMED!)
                                        |              |      |
                   (Payment OK: /redeem)|   (/release  |      v
                                        v    or 15m)   |  [EXPIRED]
                                   [REDEEMED]          |      |
                                     (Final)           |      | (Wave:
                                                       v      |  gen++)
                                          (Back to CLAIMED    v
                                           if unexpired)  [RECYCLED]
```
2. **Atomic SQL Fencing on Lock vs. Expiry:**
   - **Checkout `/lock`:** `UPDATE user_vouchers SET status = 'LOCKED', order_id = $ord, lock_expires_at = NOW() + INTERVAL '15 min', version = version + 1 WHERE user_id = $u AND voucher_id = $v AND status = 'CLAIMED' AND expires_at > NOW();`
   - **Expiry Sweeper:** `UPDATE user_vouchers SET status = 'EXPIRED', version = version + 1 WHERE status = 'CLAIMED' AND expires_at <= NOW();`
   - Because PostgreSQL serializes row-level updates on `(user_id, voucher_id)`, **either** Checkout wins the lock (protecting the voucher for 15 minutes even past `expires_at`, so payment completes cleanly) **or** the Sweeper expires it first (Checkout receives `0 rows updated` and tells User A the voucher expired *before* charging their card).
3. **Stuck-Lock Recovery:** If a Checkout pod crashes mid-payment and never calls `/redeem` or `/release`, a background **Lock Reclaimer** scans `status = 'LOCKED' AND lock_expires_at < NOW()`, queries Order/Payment Service for the authoritative status of `order_id`, and either finalizes `REDEEMED` (if payment actually succeeded) or transitions back to `CLAIMED` / `EXPIRED`.
4. **Generation-Fenced Wave Recycling:** To recycle expired serial `#42,819` safely, the Recycler writes a new lease with `(voucher_serial = 42819, reuse_gen = 1)`. Any stale reference to `(42819, reuse_gen = 0)` is permanently invalid. Instead of trickling 1 voucher/sec back into Redis, expired vouchers accumulate into a **Second-Chance Drop Wave** (e.g., released hourly or at `T + 25h` once `>= 1,000` units accumulate), eliminating constant bot scraping.

---

### Deep Dive 5: Edge Admission Control, Backpressure & Instant "Sold Out" Short-Circuit

#### The Bottleneck & Failure Scenario
At `T = 00:00:00`, 2M users tap simultaneously. Within `~500ms`, all 100,000 vouchers are claimed. Yet users keep tapping `"Claim"` for the next 3–5 minutes—generating **1.9M RPS of doomed requests**. If those requests hit our Allocator pods, Redis dedup shards, or worse, share an API Gateway / database cluster with normal e-commerce checkout, the promo stampede takes down the entire company's revenue stream.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Let Origin Return `410 Gone`** | Always 100% real-time accurate. | Origin must absorb 2M RPS of useless traffic for minutes; massive cloud egress/compute burn. | Low-traffic promos. |
| **B. Static Global Rate Limit (e.g., 50K RPS)** | Protects origin cleanly. | Drops 97.5% of users with ugly `429` errors even when vouchers are available; bots win the retry race. | Emergency last-resort guardrail only. |
| **C. Multi-Layer Edge Shield (Client Jitter + Waiting Room + Global `SOLD_OUT` Push Broadcast)** | Absorbs 2M RPS at Edge (`< 5ms`); shuts off origin traffic within `< 200ms` of drain; isolates core checkout completely. | Small 200ms propagation window where tail requests still reach origin (safely rejected by Allocators). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Pre-Launch Countdown Jitter & Virtual Waiting Room:** Mobile/web clients displaying the countdown timer receive a server-signed launch configuration containing a deterministic jitter offset (`0..1,500ms`) or a **Virtual Waiting Room token** issued 60 seconds prior. This smooths a `2M RPS` 10ms spike into a controlled `400K–500K RPS` ramp without hurting user fairness.
2. **Sub-200ms Global `SOLD_OUT` Broadcast:** When the last Redis bucket empties (`non_empty_bitmap == 0`) AND the Lease Authority confirms `0` active unclaimed pod leases, the Coordinator publishes a signed `CAMPAIGN_SOLD_OUT (campaign_id, epoch)` event over a low-latency control pub/sub channel directly to all CDN Edge PoPs and API Gateways. Every Edge PoP flips an in-memory boolean and immediately answers all trailing requests with a cached `410 Gone` (`< 5ms`, zero origin traffic).
3. **Hard Bulkhead Isolation:** The Voucher Allocator service, its Redis Cluster, and its Lease Authority DB run on **dedicated infrastructure pools** (separate VPC/ASGs, separate API Gateway routes, separate connection pools) from Core Checkout and User Auth. Even if a 10x unexpected Super Bowl spike saturates the promo cluster, normal shoppers check out with zero latency impact.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Allocator Pod OOM / Crash Holding 80 Leased Serials** | 80 vouchers stranded forever (users see "Sold Out" at 99,920). | Every pod lease carries a short TTL (`10s`) + heartbeat. On expiry, the **Lease Auditor** diffs `[serial_start, serial_end]` against `voucher_serial_registry` + Kafka committed offsets and returns only truly uncommitted serials to a healthy Redis bucket. Zero leak, zero double-issue. |
| **Redis Quota Shard Primary Crash / Split-Brain** | Stale replica re-issues already-claimed serials -> budget overshoot. | Replica boots **quarantined/empty** (`FENCED`); Lease Authority bumps `fencing_epoch`, feeds fresh disjoint serials from 2% standby reserve, and audits the fenced range offline. `PK(campaign_id, serial, reuse_gen)` prevents double redemption. |
| **Kafka Cluster Lag / Broker Outage** | Async claims pile up; users can't see vouchers in wallet immediately. | Checkout `/lock` accepts the HMAC-signed `claim_receipt` for synchronous write-through into Postgres (zero read-your-own-writes gap). If Kafka producer buffer exceeds threshold, Allocator trips a **backpressure circuit breaker** (fail closed to protect zero-overshoot). |
| **Postgres User-Shard Primary Failure** | Wallet reads and checkout locks stall for `1/N` users. | Multi-AZ synchronous standby (`RPO = 0`, failover `< 20s`). Kafka Settlement Workers pause and retry idempotently (`ON CONFLICT DO NOTHING`) once primary promotes. |
| **Coordinated Bot Farm / Credential Stuffing** | Bots drain 100K vouchers in `< 100ms`, causing PR crisis. | Edge WAF + App Attest/Play Integrity gate + account-age filter + device/payment fingerprint caps (`<= 1` per verified phone/payment token). Real-time anomaly monitor can auto-pause campaign (`status = PAUSED`) if bot-score distribution spikes. |

### Resiliency & Safety Guardrails
- **Financial Budget Kill Switch (Hard Circuit Breaker):** An independent **Budget Watchdog** continuously compares `SUM(active_leases + claimed + redeemed)` against `total_quota`. If any bug or misconfiguration attempts to mint leases past `N` (or if redemption dollar velocity exceeds `N × face_value`), it flips the global campaign kill switch to `HALTED` and pages FinOps + On-Call immediately.
- **Idempotent Dead-Letter Queue (DLQ):** Poison-pill settlement messages (e.g., malformed user metadata) route to a DLQ after 3 retries without blocking Kafka partition consumers; on-call resolves and replays safely via `ON CONFLICT` idempotency.
- **Non-Enumerable Voucher IDs:** Never expose raw sequential `voucher_serial` (`1..100,000`) to clients! Derive external `voucher_id` using a random UUID or Format-Preserving Encryption (Feistel cipher) + server-side `user_id` ownership verification so attackers cannot guess or hijack another user's voucher.

### Observability & Security
- **Golden SLIs & P0 Alerts:**
  - *Financial Correctness (P0 Page):* `allocated_serials > total_quota` (must be `0`), `duplicate_user_claims > 0` (`0`), `duplicate_serial_redemptions > 0` (`0`), and `unreconciled_expired_leases > 0` after `T + 60s`.
  - *Performance & Health:* Edge shed ratio (`410`/`429` vs. origin pass-through), Allocator `claim` p50/p99 latency (`< 50ms`), Redis bucket skew ratio (`max_bucket / min_bucket`), local lease hit rate (`> 95%` during peak), Kafka consumer lag, and `LOCKED` timeout rate.
- **End-to-End Audit Trail:** Every state transition (`MINT`, `LEASE`, `CLAIM`, `LOCK`, `REDEEM`, `RELEASE`, `EXPIRE`, `RECYCLE`) logs `(campaign_id, voucher_serial, reuse_gen, user_id, lease_id, fencing_epoch, trace_id, timestamp)` to an append-only audit store for SOX/FinOps reconciliation.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: If 100 Allocator Pods hold local leases of 50–100 vouchers each, doesn't that violate strict FIFO "First N Users" by wall-clock millisecond?**
> In a globally distributed network with 20–150ms internet jitter, true global wall-clock FIFO doesn't exist anyway—a user in Mumbai tapping 30ms earlier than a user in Virginia arrives later due to network RTT. "First N" is defined by **causal serialization order at the allocator**. Because our pods dynamically shrink lease sizes down to `1` in the final 5% tail and actively return idle leases every `50ms`, any fairness skew between pods is bounded to `< 50–100ms` while unlocking a `50x` throughput gain (5M+ RPS) and strict zero-overshoot.

**Q2: A user claims a voucher (`201 Created`) and immediately clicks "Apply at Checkout" 100ms later—before the async Kafka Settlement Worker has written their row to Postgres. How do you guarantee Read-Your-Own-Writes?**
> Two mechanisms work together: (1) The Claim API returns an **HMAC-signed `claim_receipt`** encoding `(campaign_id, user_id, voucher_id, voucher_serial, reuse_gen, expires_at)`. When Checkout calls `POST /vouchers/{id}/lock` and doesn't find the row in Postgres yet, it verifies the signed receipt (or checks the user's Redis dedup record) and executes an **idempotent write-through `INSERT ... ON CONFLICT DO NOTHING`** into `user_vouchers` and `voucher_serial_registry` inside the same transaction as the `LOCK` update. When the Kafka worker arrives 200ms later, its upsert is a harmless no-op.

**Q3: How would you adapt this design for a global active-active multi-region launch (US, EU, APAC) at the exact same timestamp?**
> Pre-partition the disjoint serial pool across regions proportional to predicted active traffic (e.g., `50,000` US, `30,000` EU, `20,000` APAC) from the single global **Lease Authority** before launch—so each region allocates locally at `< 20ms` latency with zero cross-region RTT on the hot path. If APAC drains early while EU still has 8,000 units, APAC's regional coordinator borrows a disjoint chunk (e.g., 2,000 serials) asynchronously via the Lease Authority. To prevent a user from double-claiming across US and EU simultaneously, route user dedup (`{user:uid}`) to the user's **home region** (encoded in their JWT claims).

**Q4: How does the architecture change if Marketing launches a "First $2,000,000 of Discounts" campaign where each user gets a *variable* discount (e.g., 20% off cart, up to $50 max) instead of a fixed $20 voucher?**
> Replace discrete unit serials (`1..100,000`) with **minor-unit budget pools** (`200,000,000` cents) sharded across `64` Redis buckets (`3,125,000` cents each). At `LOCK` (checkout start), reserve the **upper bound** (`min(cart * 20%, 5000)` cents) from a bucket using atomic `DECRBY` if `remaining >= reserve_amount`. At `REDEEM` (final payment after cart/tax adjustments), refund the unused delta (`reserved - actual_discount`) back into the bucket. Because every checkout reserves its worst-case cap upfront, total discounts can never exceed `$2,000,000`.

**Q5: Marketing sees massive viral engagement 30 seconds into the campaign and wants to raise the cap live from 100,000 to 150,000 without restarting anything. How do you support that cleanly?**
> Because our conservation invariant relies on **disjoint serial ranges**, live cap expansion is trivial and zero-downtime: FinOps updates `campaigns.total_quota = 150,000` (with dual-approval audit), the Lease Authority mints fresh disjoint serials `[100,001..150,000]` across the `64` Redis shards (`+781` per shard), sets the 64-bit `non_empty_bitmap` back to `1`s, increments `campaign.epoch`, and broadcasts `CAMPAIGN_ACTIVE (epoch+1)` to Edge PoPs to clear the `SOLD_OUT` flag. Existing users remain blocked from double-claiming because their `{user:uid}` dedup keys persist.

**Q6: How do you test and load-verify zero overshoot before a real $2M Super Bowl / Prime Day drop?**
> Run automated **Chaos & GameDay Load Tests** in a staging shadow cluster at `2x` peak (`4M RPS` synthetic burst) with **concurrent fault injection**: kill 20% of Allocator pods mid-burst, force a primary failover on 3 Redis shards during peak drain, inject 10x duplicate retries per `user_id`, and simulate Checkout-vs-Expiry collisions. The automated pass/fail assertion runs a post-burst invariant verifier checking: `COUNT(DISTINCT serial) <= N`, `MAX(claims_per_user) == 1`, `stranded_unclaimed_serials == 0` after lease TTL + 30s, and `edge_p99 < 50ms`.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Bottleneck** | **Contention, not storage** (`50 MB` total state, but `2M RPS` hitting 1 logical counter). |
| **Hot-Key Elimination** | **3-Tier Hierarchy:** Disjoint PG Lease Authority -> `64` Hash-Tagged Redis Quota Buckets -> **Adaptive Local RAM Leases** on Allocator Pods + **64-bit Bitmap Borrowing** & `50ms` tail return. |
| **Zero-Overshoot Invariant** | Never trust a mutable RAM counter as financial truth; mint **discrete disjoint serials (`1..N`)** enforced by global `PK(campaign_id, voucher_serial, reuse_gen)`. |
| **Once-Per-User Idempotency** | **Reserve-User-First (`{user:uid}` Lua `SETNX` w/ 10s `PENDING` lease)** -> Pop Serial -> Postgres `UNIQUE(user_id, campaign_id)` backstop + device/payment fingerprinting & App Attest. |
| **Redis Failover / Split-Brain** | Promoted quota replica boots **quarantined/empty (`FENCED`)**; Lease Authority bumps `fencing_epoch` & issues disjoint reserve serials. Choose Sync PG write (zero overshoot) vs. Kafka + 0.5% contingency pool (bounded overshoot). |
| **Claim vs. Redeem Lifecycle** | Two-phase **`CLAIMED -> LOCKED (15m) -> REDEEMED`** with SQL row-lock fencing against Expiry Sweeper; HMAC `claim_receipt` solves read-your-own-writes; **generation-fenced Wave Recycling**. |
| **2M RPS Edge Shield** | Pre-launch client jitter / Waiting Room + **sub-200ms Edge `SOLD_OUT` broadcast** (`410 Gone` in `< 5ms`) + **strict infrastructure bulkheads** isolating promos from Core Checkout. |
| **Audit & Verification** | Append-only lifecycle ledger, Budget Kill Switch watchdog, non-enumerable voucher IDs, and pre-launch chaos GameDays asserting `allocated <= N` and `max_per_user == 1`. |
