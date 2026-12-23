# Design a Multi-Channel Distributed Notification & Alerting System (Push / SMS / Email / APNs)

> **Target Context:** Notification Platform (Walmart, Intuit, Salesforce, Apple, Amazon, JPMorgan Chase)

---

## 1. Problem Overview & Core Architectural Tension

A Multi-Channel Distributed Notification & Alerting System is the unified communications backbone that turns internal business events—a JPMorgan Chase wire-transfer OTP, an Amazon shipment scan, a Salesforce workflow alert, or a Walmart Black Friday flash sale—into timely, localized messages delivered across **Mobile Push (APNs/FCM)**, **SMS**, **Email**, and **In-App** channels. On paper, it looks like a thin fan-out wrapper around third-party APIs. At billion-message scale, it is a hard distributed-systems scheduling, routing, and isolation problem where every downstream gateway is slow, rate-limited, expensive, and prone to silent degradation.

Three core architectural tensions make this system notoriously difficult at scale:

1. **Priority Isolation vs. Shared Infrastructure (Head-of-Line Blocking):** The exact same platform serves a **50M-user breaking promo blast** and a **login 2FA OTP / fraud alert** that must land in `< 3 seconds`. If marketing campaigns share queues, worker pools, database connections, or carrier rate limits with security alerts, a single flash sale causes catastrophic head-of-line blocking that locks millions of users out of their accounts.
2. **Guaranteed Delivery vs. User Fatigue & Duplicate Spam:** Network timeouts and provider retries push us toward at-least-once delivery, yet sending a customer three identical SMS fraud alerts destroys trust and triples telecom spend. Simultaneously, the platform must enforce **timezone-aware quiet hours (DND)**, **frequency caps**, and **smart channel fallbacks** (Push -> SMS if unacknowledged in 30s) without losing messages.
3. **Unreliable External Gateways & Deliverability Hygiene:** Unlike internal microservices, APNs, FCM, Twilio, Vonage, SES, and SendGrid suffer gray failures (accepting HTTP `200 OK` while a regional telecom carrier drops 60% of texts) and enforce strict sender reputation rules. Blasting stale device tokens or bounced email addresses gets your sending IPs blacklisted by Gmail/Yahoo—causing even critical password resets to land in Spam.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Channel Dispatch & Localized Templating:** Deliver notifications across Push (APNs/FCM), SMS, Email, and In-App channels using versioned, pre-validated templates with full i18n/locale fallback and dynamic variable substitution.
2. **Strict Priority Tiers:** Support explicit traffic classes—**`P0` Critical/Security** (2FA OTP, fraud alerts, login verification), **`P1` Transactional** (order confirmation, payment receipt, delivery updates), and **`P2` Marketing/Bulk** (flash-sale promos, newsletters, digests)—with strict SLO isolation.
3. **User Preferences, Quiet Hours & Frequency Capping:** Enforce per-user, per-channel opt-ins/opt-outs, timezone-aware Do-Not-Disturb (DND) deferral (with mandatory `P0` security bypass), and sliding-window promo caps (e.g., max 2 marketing pushes/day).
4. **Smart Channel Fallback & Escalation:** Support configurable escalation chains (e.g., attempt Push first -> if undelivered or unacknowledged within 30s, automatically escalate to SMS) while preventing duplicate delivery if the first channel succeeds late.
5. **Multi-Provider Routing & Deliverability Hygiene:** Dynamically route across multiple vendors per channel (e.g., Twilio + Vonage for SMS; SES + SendGrid for Email) using real-time delivery-rate health scoring, ingest async provider Delivery Receipts (DLRs)/bounces, and automatically prune invalid APNs/FCM tokens and email hard-bounces.
6. **Campaign Fan-Out & Delivery Audit Trail:** Support both real-time single-user triggers and 50M-user bulk campaign fan-outs with pause/kill switches and queryable per-notification delivery timelines.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **1B+ notifications/day** baseline; bursty **50M-user breaking promo blasts** without degrading interactive traffic. |
| **End-to-End Latency** | **`P0` Critical:** `< 3s` p99 (provider handoff `< 500ms` p99); **`P1` Transactional:** `< 30s` p99; **`P2` Bulk:** paced over 15–60 min. |
| **Availability** | **99.99%** for `P0` ingestion & dispatch (active-active multi-region); **99.95%** for `P1`/`P2` APIs and preference updates. |
| **Delivery Semantics** | At-least-once durable pipeline with **effectively-once user-visible delivery** via idempotent deduplication; zero silent drops for `P0`/`P1`. |
| **TTL & Freshness** | Strict message expiration (`expires_at`): never deliver a stale 2FA OTP 10 minutes after an outage recovers. |
| **Security & Compliance** | Instant legal opt-out enforcement (**TCPA, CAN-SPAM, GDPR**); PII/OTP redaction in logs & encryption at rest; **SPF/DKIM/DMARC** email signing. |

### Out of Scope
- Building cellular SMSC / telecom carrier switches or mobile OS push daemons (we integrate with APNs, FCM, Twilio, Vonage, SES, SendGrid).
- Full WYSIWYG drag-and-drop marketing campaign authoring UI and A/B audience segmentation query builder (we consume pre-materialized audience manifests).
- Two-way conversational customer-support chat or live agent SMS ticketing.

---

## 3. Back-of-the-Envelope Estimations

Assume a global enterprise platform at **Amazon / Walmart / Chase** scale: **200M active users** (avg 2.5 registered devices/user = **500M device tokens**) generating **1B notifications/day**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Total Daily Volume** | 650M Push + 250M Email + 100M SMS | **1B / day (~11.6K msg/s avg)** |
| **`P0` Critical (OTP / Fraud)** | 50M / day (~5% of total); 15–20x peak login/fraud spikes | **~580/s avg, ~10K/s peak** |
| **`P1` Transactional** | 250M / day (~25%); checkout / market-open peaks | **~2.9K/s avg, ~15K/s peak** |
| **`P2` Bulk Promo Blast** | 50M users fanned out over 15 min (900s) | **~55.5K/s sustained (~100K/s burst)** |
| **User Prefs + Device Registry** | 200M users × 500 B + 500M tokens × 300 B | **~250 GB hot dataset** |
| **Delivery Log & Audit Trail** | 1B / day × 500 B (90d hot, 5yr S3 Parquet ~4x compress) | **500 GB/d (~45 TB hot, ~225 TB 5yr)** |
| **Email Egress Bandwidth** | 250M emails/day × 25 KB avg HTML | **6.25 TB/d (~72 MB/s avg, ~1 GB/s pk)** |
| **APNs HTTP/2 Connections** | 50K push/s ÷ ~100 concurrent streams/conn (100ms RTT) | **~500–1,000 persistent TLS conns** |

### Architectural Implications
- **Priority Bulkheads Are Non-Negotiable:** A single 50M-user `P2` flash-sale blast generates **55K–100K msg/sec**—roughly **10x our entire `P0` peak**. Any shared queue, worker pool, or external rate bucket will immediately breach our `< 3s` OTP SLO. `P0`, `P1`, and `P2` must run on physically or strictly logically isolated lanes end to end.
- **Hot-Cache Enrichment Drives Everything:** Every notification requires reading user preferences, suppression status, and device tokens. At 100K+ QPS, hitting a primary disk-backed DB directly melts IOPS. Because the entire active preference + device working set is only **~250 GB**, sharding it across a **Redis Cluster** (backed by DynamoDB/Cassandra) delivers `< 2ms` enrichment reads.
- **Tiered Delivery Storage + Streaming Analytics:** Writing 500 GB/day of delivery state transitions into a single relational database will choke vacuuming and indexes. We store hot 90-day delivery records in a horizontally partitioned wide-column/KV store (Cassandra/DynamoDB), stream real-time carrier metrics to ClickHouse, and tier cold audit logs to S3 Parquet.

---

## 4. Core Entities & Data Model

A notification platform balances **ultra-fast point lookups** on the hot dispatch path (preferences, suppression, dedup, device tokens) with **high-throughput append/update writes** (delivery attempts, carrier DLRs) and **strongly consistent metadata** (templates, campaigns).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **User Preferences, Device Tokens & Suppression Lists** | **DynamoDB / Cassandra** + **Redis Cluster** (write-through cache) | Simple `user_id` / `destination_hash` point lookups at 100K+ QPS (`< 2ms` via Redis); linear horizontal sharding; multi-region global replication for `P0` availability. |
| **Templates & Campaigns** | **PostgreSQL** (Primary + Read Replicas) + Worker In-Memory LRU | Small footprint (`< 5 GB`), needs strict ACID versioning, approval workflows, and schema validation; cached in worker RAM with pub/sub invalidation. |
| **Deduplication, Rate Caps & Active Fallback State** | **Redis Cluster** (+ DynamoDB conditional write for `P0`/`P1` durability) | Sub-millisecond atomic `SETNX` / sliding-window counters with native TTLs; DynamoDB backing prevents `P0` state loss on Redis node failure. |
| **Delivery Logs & Attempt Audit** | **Cassandra / DynamoDB** (90d TTL) -> **S3 Parquet** (5yr) | Sustains 100K+ writes/sec of immutable attempt logs + status transitions without index bloat; cheap compliance archival. |
| **Real-Time Provider Health** | **Kafka -> Flink -> Redis / ClickHouse** | Sub-minute sliding-window aggregation of delivery rates and p99 latency per `(provider, country, carrier)` to drive adaptive routing. |

### Concrete Schema Outline

```sql
-- 1. User Preferences (DynamoDB / Cassandra, PK = user_id)
-- Cached in Redis as compact protobuf/JSON (~500 B/user)
TABLE user_preferences (
  user_id            UUID PRIMARY KEY,
  timezone_iana      VARCHAR(64),       -- e.g., "America/Los_Angeles"
  locale             VARCHAR(16),       -- e.g., "en-US", "es-MX"
  quiet_hours_start  SMALLINT,          -- Minutes from midnight (e.g., 1320 = 22:00)
  quiet_hours_end    SMALLINT,          -- e.g., 480 = 08:00
  channel_opt_ins    MAP<TEXT, BOOL>,   -- {"push":true, "sms":true, "email":false}
  category_opt_ins   MAP<TEXT, BOOL>,   -- {"marketing":false, "orders":true}
  promo_daily_cap    SMALLINT DEFAULT 2,
  updated_at         TIMESTAMP
);

-- 2. Device Token Registry (Partition Key = user_id, Sort Key = device_id)
TABLE user_devices (
  user_id            UUID,
  device_id          VARCHAR(64),
  platform           VARCHAR(16),       -- APNS | FCM | WEB_PUSH
  push_token         VARCHAR(256),
  app_version        VARCHAR(32),
  status             VARCHAR(16),       -- ACTIVE | INVALIDATED | LOGGED_OUT
  last_seen_at       TIMESTAMP,
  PRIMARY KEY (user_id, device_id)
);

-- 3. Global Suppression List (Partition Key = channel#destination_hash)
-- Checked BEFORE every external dispatch (< 1ms in Redis + DynamoDB)
TABLE suppression_list (
  dest_key           VARCHAR(128) PRIMARY KEY, -- "email:sha256(a@b.com)" | "sms:+1..."
  scope              VARCHAR(32),              -- GLOBAL | MARKETING_ONLY
  reason             VARCHAR(32),              -- HARD_BOUNCE | SPAM_FBL | TCPA_STOP
  provider_code      VARCHAR(64),              -- e.g., "SMTP_550_5_1_1"
  suppressed_at      TIMESTAMP
);

-- 4. Versioned Templates (PostgreSQL, strongly consistent)
CREATE TABLE templates (
  template_id        VARCHAR(64) NOT NULL,
  version            INT         NOT NULL,
  locale             VARCHAR(16) NOT NULL,
  channel            VARCHAR(16) NOT NULL,     -- PUSH | SMS | EMAIL | IN_APP
  subject_tpl        TEXT,
  body_tpl           TEXT        NOT NULL,
  required_vars_json JSONB       NOT NULL,     -- ["otp_code", "expires_min"]
  status             VARCHAR(16) NOT NULL,     -- DRAFT | ACTIVE | ARCHIVED
  PRIMARY KEY (template_id, version, locale, channel)
);

-- 5. Notification Delivery Log (Cassandra/DynamoDB, PK = notification_id)
-- Secondary index by (user_id, created_day) for support & user history queries
TABLE notification_deliveries (
  notification_id    UUID PRIMARY KEY,
  dedup_key          VARCHAR(128),             -- Idempotency / caller business key
  user_id            UUID,
  priority           VARCHAR(4),               -- P0 | P1 | P2
  channel            VARCHAR(16),
  provider           VARCHAR(32),              -- APNS | FCM | TWILIO | VONAGE | SES
  provider_msg_id    VARCHAR(128),             -- External correlation ID for DLRs
  status             VARCHAR(24),              -- QUEUED|DEFERRED|SENT|DELIVERED|ACKED|
                                               -- FALLBACK_TRIGGERED|FAILED|EXPIRED
  fallback_step      SMALLINT DEFAULT 0,
  expires_at         TIMESTAMP,                -- Hard TTL (e.g., +3 min for OTP)
  created_at         TIMESTAMP,
  updated_at         TIMESTAMP
);
```

> **Why store `timezone_iana` instead of a static UTC offset?** Storing `-07:00` breaks twice a year during Daylight Saving Time, waking millions of users at 7:00 AM or silently shrinking quiet hours. IANA zone IDs (`America/New_York`, `Asia/Kolkata`) let workers compute exact local time using the `tzdata` database.

---

## 5. API & System Interface Contract

All internal producer APIs require mutual TLS or service JWT authentication (`X-Service-Id`), explicit priority classification, and a caller-supplied `Idempotency-Key` for retry safety.

### 1. Trigger Real-Time Notification (`P0` / `P1`)
```http
POST /v1/notifications:send
Idempotency-Key: fraud_alert_txn_994812
X-Service-Id: chase-fraud-engine
```
**Request:**
```json
{
  "user_id": "usr_44109",
  "priority": "P0",
  "category": "SECURITY_FRAUD",
  "template_id": "card_suspicious_txn",
  "template_version": 4,
  "variables": { "merchant": "ElectroHub", "amount": "$1,420.00", "last4": "8821" },
  "channel_strategy": {
    "primary": "PUSH",
    "fallback": "SMS",
    "fallback_after_sec": 30
  },
  "bypass_dnd": true,
  "ttl_seconds": 180
}
```
**Response (`202 Accepted`, `< 40ms` p99):**
```json
{
  "notification_id": "ntf_01J9X7K2M8",
  "status": "ACCEPTED",
  "priority_lane": "P0_FAST",
  "expires_at": "2026-12-21T17:14:38Z"
}
```

### 2. Trigger Bulk Marketing Campaign (`P2`)
```http
POST /v1/campaigns/{campaign_id}:dispatch
Idempotency-Key: camp_blackfriday_us_2026
```
**Request:**
```json
{
  "template_id": "bf_flash_sale_push",
  "template_version": 2,
  "channel": "PUSH",
  "audience_manifest_uri": "s3://notif-audiences/2026/bf_50m_us.parquet",
  "pacing_max_qps": 50000,
  "respect_quiet_hours": true,
  "expires_at": "2026-12-21T23:59:59Z"
}
```

### 3. Update Preferences / Register Device Token
```http
PUT /v1/users/{user_id}/preferences
POST /v1/users/{user_id}/devices
```
*Writes synchronously to DynamoDB and updates Redis cache (`write-through`), ensuring an opt-out or new APNs token takes effect across the fleet in `< 100ms`.*

### 4. Query Delivery Status & Audit Trail
```http
GET /v1/notifications/{notification_id}
```
*Returns ordered lifecycle events (`ACCEPTED -> PUSH_SENT(APNS) -> PUSH_UNACKED_30S -> FALLBACK_SMS_SENT(VONAGE) -> SMS_DELIVERED`) with timestamps and sanitized error codes.*

### 5. Provider DLR / Bounce / Client Push-ACK Webhook Ingress
```http
POST /v1/webhooks/providers/{provider}
X-Provider-Signature: sha256=8a9c4e...
```
*Validates provider HMAC signature, pushes raw event to `notif.feedback.raw` Kafka topic, and returns `200 OK` in `< 50ms` so carrier webhook bursts never time out.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture isolates traffic into **Priority Lanes** from ingress through provider dispatch, decouples heavy **50M-user campaign fan-out** from interactive `P0`/`P1` requests, and closes the loop via an **Async Feedback & Hygiene Pipeline** that feeds both carrier health scores and suppression lists.

```text
               +-------------------------------------------+
               |     API Gateway (Auth, Quota, Dedup)      |
               +----+-------------------+-------------+----+
                    | (P0 Fast Route)   | (P1 Route)  | (P2 Bulk)
                    v                   v             v
          +---------+-------+   +-------+-------+   +-+-----------------+
          | P0 Ingress Pool |   | P1 Ingress    |   | Campaign Fan-Out  |
          | (Dedicated Pods)|   | Service       |   | Splitter (S3->P2) |
          +--------+--------+   +-------+-------+   +---------+---------+
                   |                    |                     |
                   v                    v                     v
          +--------+--------+   +-------+-------+   +---------+---------+
          | Kafka: notif.p0 |   | Kafka:notif.p1|   | Kafka: notif.p2   |
          +--------+--------+   +-------+-------+   +---------+---------+
                   |                    |                     |
                   v                    v                     v
        +----------+--------------------+---------------------+----------+
        |   Priority-Isolated Policy, Render & Routing Worker Pools      |
        |  (1) Prefs/DND/Cap (Redis+DDB)  (2) Render i18n Template (RAM) |
        |  (3) Dedup Claim  (4) DND Deferral / 30s Fallback Timer        |
        +----------+--------------------+---------------------+----------+
                   |                    |                     |
                   v                    v                     v
        +----------+--------------------+---------------------+----------+
        |        Adaptive Multi-Provider Router & Rate Pacer             |
        |   (Per-Provider Token Buckets + Real-Time Health Weights)      |
        +----+------------------+------------------+----------------+----+
             |                  |                  |                |
             v                  v                  v                v
      +------+------+    +------+------+    +------+------+  +------+------+
      | APNs HTTP/2 |    | FCM Worker  |    | SMS Workers |  | Email Pool  |
      | Pool (TLS)  |    | Pool        |    | Twilio/Von. |  | SES/SendGrd |
      +------+------+    +------+------+    +------+------+  +------+------+
             |                  |                  |                |
             +------------------+--------+---------+----------------+
                                         | (Async DLRs, Bounces, Push ACKs)
                                         v
                      +------------------+------------------+
                      |  Webhook / ACK Ingress -> Feedback  |
                      |  Kafka (notif.feedback.raw)         |
                      +---------+-----------------+---------+
                                |                 |
                                v                 v
                   +------------+------+   +------+-------------+
                   | Hygiene & State   |   | Flink Health Scorer|
                   | (Prune Tokens,    |   | (Per-Carrier DLR % |
                   |  Suppress Bounces,|   |  -> Router Weights)|
                   |  Cancel Fallback) |   +--------------------+
                   +-------------------+
```

### Write Path Walkthrough (Real-Time `P0` Alert & `P2` Bulk Campaign)
1. **Ingress & Validation:** A fraud alert hits the dedicated **`P0` Ingress Pool**. The service validates the template schema (ensuring `merchant`, `amount`, and `last4` exist), checks the `Idempotency-Key` in Redis/DynamoDB, writes an `ACCEPTED` delivery record, publishes to `notif.p0`, and returns `202 Accepted` in `< 40ms`.
2. **Bulk Fan-Out (`P2` Only):** For a 50M-user promo, the **Campaign Fan-Out Splitter** reads sharded Parquet chunks from S3 using a pool of stateless splitter workers, checks the global campaign kill-switch, and streams user batches into `notif.p2` at the configured `pacing_max_qps` (e.g., 50K/s).
3. **Policy Evaluation & Rendering:** Dedicated per-tier **Notification Workers** fetch the user's preferences, device tokens, and suppression flags from **Redis Cluster** (`< 2ms` p99). They evaluate: *Is destination suppressed? Is user opted in? Is frequency cap exceeded? Is it Quiet Hours?* (For `P0` with `bypass_dnd: true`, caps and DND are skipped). Next, the worker renders the localized template from its in-memory pre-compiled AST cache and checks `NOW() < expires_at`.
4. **Adaptive Routing & Dispatch:** The worker queries the **Adaptive Multi-Provider Router** for the healthiest provider (e.g., APNs HTTP/2 pool for Push, or Twilio vs. Vonage for SMS based on live country/carrier delivery score), enforces per-provider token-bucket limits, and executes the dispatch. If a `fallback` channel is configured, it schedules a 30s fallback timer before committing the offset.

### Feedback & Hygiene Walkthrough (DLRs, Push ACKs & Token Pruning)
1. When a mobile device receives a push, the app's Notification Service Extension sends a lightweight `push.acked` beacon; similarly, Twilio/Vonage/SES POST Delivery Receipts (DLRs), bounces, and spam complaints to **Webhook Ingress**.
2. The **Hygiene & State Consumer** updates `notification_deliveries` to `DELIVERED`/`ACKED`, cancelling any pending 30s SMS fallback timer.
3. If APNs returns `410 Unregistered` or SES reports an SMTP `550` hard bounce, the consumer immediately marks the device `INVALIDATED` or writes the email hash to `suppression_list` (updating both DynamoDB and Redis).
4. In parallel, **Apache Flink** computes rolling 1-minute and 5-minute delivery rates per `(provider, country, carrier)` and publishes updated traffic weights to the Adaptive Router.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram handles steady-state traffic cleanly, but real-world production notification systems break under five sharp bottlenecks. Let's examine each failure mode and engineer the exact fix.

---

### Deep Dive 1: Strict Priority Bulkhead Isolation (`P0` vs. `P1` vs. `P2`)

#### The Bottleneck & Failure Scenario
At 12:00 PM on Black Friday, Marketing launches a **50M-user flash-sale push + email blast**. Simultaneously, 500,000 shoppers hit checkout and trigger **2FA login OTPs and Chase fraud alerts (`P0`)**. If `P0` and `P2` share a Kafka topic, `P0` messages queue behind 40 million `P2` messages (head-of-line blocking for 20+ minutes). Even with separate Kafka topics, if they share worker pods, Redis connection pools, or a single Twilio TPS bucket, the `P2` storm saturates CPU, exhausts ephemeral sockets, and burns 100% of Twilio's 1,000 TPS quota—causing `P0` OTPs to time out past their `< 3s` SLO.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Queue + In-Memory Priority Heap** | Minimal topic count. | Head-of-line blocking once queue spills to disk/broker; noisy-neighbor GC/CPU starvation; impossible to autoscale tiers independently. | Toy systems / single-node apps. |
| **B. Separate Kafka Topics + Shared Worker Pool (Weighted Polling)** | Fewer deployments to manage. | Shared JVM/Go memory, connection pools, and downstream provider rate limits still leak blast radius during a 50M spike. | Mid-scale platforms (<10M/day). |
| **C. End-to-End Physical/Logical Bulkheads + Reserved Provider Quotas** | Zero cross-tier latency interference; independent autoscaling & circuit breakers; guaranteed `P0` headroom under any `P2` flood. | ~15–20% extra baseline idle capacity for dedicated `P0` pods and separate Kafka topics/clusters. | **Chosen Approach** (Billion-scale FinTech & E-Commerce). |

#### Concrete Mechanics
1. **Four-Layer Isolation (Ingress -> Bus -> Compute -> Egress):**
   - **Ingress:** Separate load-balancer target groups and pod pools for `/p0` vs `/p1` vs `/p2`. `P0` pods stay pre-warmed for 3x peak burst (never waiting for Kubernetes HPA cold starts).
   - **Broker Isolation:** `notif.p0` runs on a **dedicated Kafka cluster** (or physically isolated broker rack) with small batch linger (`linger.ms=1`) and `acks=all` for zero-loss, sub-10ms queueing. `notif.p2` uses high-throughput compression (`zstd`, `linger.ms=50`) optimized for bulk fan-out.
   - **Dedicated Worker Pools:** `P0` workers never consume `P1` or `P2` topics. `P2` workers run with strict concurrency ceilings and pause automatically if downstream Redis latency exceeds `5ms` p99 (adaptive backpressure).
   - **Reserved Egress Quotas:** Never put `P0` and `P2` on the same SMS shortcode or email IP pool. Even within a shared vendor account (e.g., Twilio 2,000 TPS contract), the **Rate Pacer** reserves a hard **25% guaranteed slice (500 TPS) exclusively for `P0`**, 35% for `P1`, and caps `P2` at 40% (borrowing unused `P1` capacity only when `P0`/`P1` queue lag is zero).

```text
 [P0: OTP / Fraud]    --> [P0 Pods] -> [Kafka P0] -> [P0 Wrk] --+
  (SLO < 3s p99)          (Pre-warm)   (Dedicated)   (Ded.)     |
                                                                v
 [P1: Order / Pay]    --> [P1 Pods] -> [Kafka P1] -> [P1 Wrk] ->[Egress
  (SLO < 30s p99)                                                Quota
                                                                 Slicer]
 [P2: 50M Promo Blast]--> [Splitter]-> [Kafka P2] -> [P2 Wrk] -> P0:25%
  (Paced 15-60m)          (S3 Chunk)   (Zstd Bulk)   (Backpr.)   P1:35%
                                                                 P2:40%
```

---

### Deep Dive 2: User Preferences, Quiet Hours (DND), Frequency Capping & Smart Channel Fallback

#### The Bottleneck & Failure Scenario
Two opposing failure modes plague user-centric notification logic:
1. **DND & Fatigue Violations:** Sending a marketing notification at 2:30 AM local time causes immediate app uninstalls, while sending 4 promos in an hour triggers spam reports. Worse, when millions of deferred DND notifications all unlock at `08:00 AM EST`, naive release creates a massive morning thundering herd.
2. **Silent Push Drop on Critical Alerts:** Mobile push is inherently best-effort—iOS Low Power Mode, subway tunnels, or disabled app notifications silently swallow pushes without APNs returning an error. For a high-value JPMorgan Chase fraud alert or delivery handoff PIN, we need **Push -> wait 30s -> if unacknowledged, fall back to SMS**, without *ever* sending the SMS if the Push was already seen (and without burning expensive SMS credits unnecessarily).

#### Trade-Off Matrix (Delayed DND Deferral & 30s Fallback Scheduling)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Worker `sleep(30s)` / Long-Lived Coroutines** | Simple imperative code. | Ties up millions of worker slots under load; pod restart loses in-flight fallback timers. | Never in production. |
| **B. Centralized SQL `SELECT ... WHERE due_at <= NOW()`** | Durable and easy to cancel. | Collapses under 50K+ timers/sec (table lock + index vacuum thrashing). | Low-volume systems (<1K/s). |
| **C. Time-Bucketed Delay Store (DND Hours) + Partitioned Kafka/Redis Timer Wheel (30s Fallback)** | O(1) scheduling at 100K/s; durable across pod crashes; handles both 30s fallbacks and 8-hour DND deferrals cleanly. | Two specialized scheduling tiers to operate; requires atomic state guard on trigger. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Ordered Policy Evaluation Pipeline (Executes in `< 3ms` via Redis):**
   - **Step 1 (Suppression):** Check `suppression_list` for target email/phone. Legal TCPA `STOP` / hard-bounce blocks everything except mandatory legal/security exemptions where permitted.
   - **Step 2 (`P0` Bypass):** If `priority == P0 && bypass_dnd == true`, skip frequency caps and DND immediately.
   - **Step 3 (Frequency Capping):** Maintain a Redis sliding-window sorted set or fixed-bucket counter (`cap:{user_id}:{category}:{day}`) via atomic Lua script (`INCR` + `EXPIRE`). If `count > promo_daily_cap`, drop with status `SUPPRESSED_FREQ_CAP` (never silently—emit metric & audit log).
   - **Step 4 (Timezone-Aware Quiet Hours + Jittered Release):** Convert `NOW()` to user's `timezone_iana`. If inside `[quiet_hours_start, quiet_hours_end)` (handling overnight wrap like `22:00 -> 08:00`), compute `release_at = next_08:00_local + (hash(user_id) % 1800s)` (30-minute deterministic jitter spreads the 8:00 AM East Coast thundering herd smoothly!). If `release_at > expires_at`, drop as `EXPIRED_IN_DND`; otherwise write to the **Time-Bucketed DND Store** partitioned by `(minute_bucket, shard_id)`.
2. **Smart Channel Fallback State Machine (Push -> 30s -> SMS):**
   - When `Push` is dispatched, write `state = PUSH_SENT` to Redis/DynamoDB and enqueue a 30s timer event into a dedicated **Delay Topic / Redis ZSET Shard** (`fallback_due_at = T + 30s`).
   - **Fast-Path Escalation (0s wait!):** If APNs/FCM returns a synchronous permanent failure (`410 Unregistered`, `DeviceTokenNotForTopic`) or the user has zero active devices, **skip the 30s wait** and escalate to SMS immediately!
   - **Client Delivery ACK:** The mobile app's background Notification Service Extension (iOS `UNNotificationServiceExtension` / Android `FirebaseMessagingService`) sends a tiny HTTPS `POST /v1/ack/{notification_id}` beacon the instant the payload renders on-device, atomically transitioning state `PUSH_SENT -> PUSH_ACKED`.
   - **Timer Expiration Guard:** At `T + 30s`, the Fallback Worker executes an atomic compare-and-swap (`UPDATE state = FALLBACK_SMS WHERE state == PUSH_SENT`). If the user's device already ACKed (`PUSH_ACKED`), the CAS fails and the SMS is cleanly skipped—saving $0.008–$0.05/SMS and preventing double-alerts.

```text
  [P0/P1 Request]
        |
        +--> (0 active devices or APNs 410?) --YES--> [Immediate SMS Dispatch]
        | NO
        v
  [Dispatch Push] --> Set State = PUSH_SENT + Schedule Timer (T + 30s)
                           |
             +-------------+-------------+
             | (App Extension ACK < 30s) | (Timer Fires at T + 30s)
             v                           v
     CAS: PUSH_SENT -> PUSH_ACKED   CAS: PUSH_SENT -> FALLBACK_SMS
     (Done! SMS Cancelled)               |
                                         +--> (CAS Won?) -> [Dispatch SMS]
                                         +--> (CAS Lost) -> [No-Op / Skip]
```

---

### Deep Dive 3: Multi-Provider Routing, Persistent APNs HTTP/2 Pools & Adaptive Carrier Failover

#### The Bottleneck & Failure Scenario
External messaging vendors fail in subtle, costly ways:
1. **APNs Connection Thrashing:** Apple explicitly warns against opening a new TLS connection per push—doing so triggers DoS throttling and adds 150ms of TCP+TLS handshake overhead per message.
2. **Gray Failures in SMS & Email Carriers:** Hard HTTP `500` outages are easy to detect. The real killer is a **gray failure**: Twilio's API returns `201 Queued` with 100% HTTP success, while their upstream aggregator in India, Brazil, or US T-Mobile silently drops 55% of OTP texts—or delays delivery by 4 minutes. Static primary/backup failover never even notices because HTTP status is green!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Vendor per Channel** | Zero routing logic; volume discount negotiation. | Single vendor outage or regional carrier degradation takes down global logins/2FA. | Early-stage startups. |
| **B. Static Primary / Secondary (Failover on HTTP 5xx)** | Simple circuit breaker logic. | Blind to gray failures (HTTP 200 OK + 0% carrier delivery); manual pager intervention needed to shift traffic. | Low-criticality notifications. |
| **C. Real-Time Health-Scored Adaptive Multi-Provider Router + Canary Probing** | Automatically detects gray carrier failures in < 60s via DLR/ACK ratios; shifts traffic smoothly; optimizes cost vs. delivery rate per country. | Requires dual-vendor integration, normalized DLR webhooks, and streaming health aggregation. | **Chosen Approach** (Global Enterprise / FinTech). |

#### Concrete Mechanics
1. **APNs HTTP/2 Persistent Connection Pool:**
   - Maintain long-lived HTTP/2 TLS connections per worker using Apple's **Provider Token (ES256 JWT)** authentication (one signing key works across apps and refreshes automatically every 45 minutes, safely before Apple's 60-minute expiry).
   - Multiplex up to `~100–200` in-flight push streams per connection. Honor APNs HTTP/2 `SETTINGS_MAX_CONCURRENT_STREAMS` and gracefully drain connections upon receiving an HTTP/2 `GOAWAY` frame while spinning up replacement sockets seamlessly.
2. **Real-Time Delivery-Rate Health Scoring (Per `(Channel, Provider, Country/Prefix)`):**
   - For every dispatched SMS/Email, Flink correlates `sent_count` against async provider DLRs (`delivered_count`) and end-to-end **OTP verification conversion rates** (the ultimate ground truth: did the user actually type the OTP we sent via Twilio vs. Vonage?!).
   - Over a rolling 3-minute sliding window, compute a composite health score:
     ```text
     HealthScore = 0.55 * DeliveryRate
                 + 0.25 * (1 - min(p99_DLR_Latency / 10s, 1))
                 + 0.20 * (1 - HTTP_5xx_Rate)
     ```
3. **Adaptive Weight Shifting & Canary Recovery:**
   - The Router holds dynamic per-country traffic weights in local memory (refreshed every 5s from Redis/etcd), e.g., US SMS baseline: `Twilio 70% / Vonage 30%` (active-active keeps both vendors warm and calibrated).
   - If Twilio's US-AT&T `DeliveryRate` drops from `98%` to `78%`, the controller smoothly shifts weights to **`Twilio 5% / Vonage 95%`** within 60 seconds—eliminating manual on-call firefighting.
   - Keeping **5% canary probe traffic** (never 0% unless hard-circuit-broken on HTTP 5xx) lets the system automatically observe when Twilio recovers and ramp traffic back up via exponential recovery (`5% -> 20% -> 50% -> 70%`) to avoid slamming a recovering provider.

```text
  [SMS Worker] ---> [Adaptive Router (Local Weight Table)]
                          |                      |
            (Norm: 70% | Deg: 5% Probe)          | (Norm: 30% | Fail: 95%)
                          v                      v
                   [Twilio API]            [Vonage API]
                          |                      |
                  (Async DLR + Latency + OTP Conversion Telemetry)
                          +----------+-----------+
                                     v
                     [Flink 3-Min Sliding Window Scorer]
                      Key: (provider, country, carrier)
                                     |
                     (Publishes updated weights every 5s)
                                     v
                        [Redis / Config Store -> Routers]
```

---

### Deep Dive 4: Deduplication (Effectively-Once UX) & Versioned Template Localization

#### The Bottleneck & Failure Scenario
Duplicate notifications happen in three distinct places: (1) an upstream service (e.g., Order Service) times out waiting for our `202` and retries `POST /send`; (2) a Kafka consumer dispatches a Push/SMS and crashes 2ms before committing its Kafka offset, causing a rebalance replay; (3) a 50M-user campaign splitter crashes at offset 22,000,000 and restarts from the last checkpoint. Without airtight deduplication, users receive 2–3 identical texts—doubling SMS costs and infuriating customers. Separately, rendering localized templates at 100K/s across 40 languages (including RTL Arabic/Hebrew and localized currency/date formatting) breaks catastrophically if a missing variable renders `"Hi {{first_name}}, your code is "` to millions of users.

#### Trade-Off Matrix (Deduplication)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Best-Effort In-Memory LRU Cache** | Zero network hops. | Completely useless across horizontal worker pods or restarts. | Never. |
| **B. Full RDBMS ACID Lock per Notification** | Strongest durability. | Bottlenecks hard at ~10–20K TPS; destroys `P0` latency during spikes. | Low-throughput systems. |
| **C. Two-Layer Idempotency (Ingress + Pre-Dispatch Atomic Claim) with Tier-Specific Crash Semantics** | Scales to 100K+ QPS via Redis + DynamoDB conditional writes; cleanly balances `P0` safety vs. `P2` anti-spam. | Requires deterministic `dedup_key` design and TTL tuning. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Layer 1 (API Ingress & Campaign Idempotency):**
   - Every real-time request carries a caller-provided `Idempotency-Key` (e.g., `order_shipped:{order_id}:{user_id}`). For `P2` bulk campaigns, the deterministic key is `camp:{campaign_id}:{user_id}:{channel}`.
   - Ingress performs an atomic `SET dedup:{key} IN_FLIGHT NX EX 86400` in Redis (and conditional `PutItem` in DynamoDB for `P0`/`P1`). Duplicate API retries immediately return the original `notification_id` (`200 OK`) without re-enqueuing.
2. **Layer 2 (Worker Pre-Dispatch Claim & Tier-Aware Crash Semantics):**
   - Right before calling an external vendor, the worker performs an atomic state transition `QUEUED -> DISPATCHING` keyed by `(notification_id, fallback_step)`.
   - What if the worker crashes *after* calling the provider but *before* marking `SENT`? External providers (APNs, Twilio) generally do not support universal client-side idempotency keys across all endpoints, creating a small residual ambiguity window. We resolve it **differently by priority tier**:
     - **`P0` (OTP / Fraud) -> Favor At-Least-Once:** If a worker dies mid-flight, let the retry dispatch. A rare duplicate OTP is mildly annoying; a silently dropped OTP locks a user out of their bank account.
     - **`P2` (Marketing Promo) -> Favor At-Most-Once:** Commit the `DISPATCHING` claim *before* the HTTP call and never auto-retry ambiguous crashes. Missing 0.001% of promo recipients on a pod crash is invisible; spamming 100K users twice is a PR disaster.
3. **Pre-Compiled Localized Template Engine:**
   - Templates are immutable once published (`(template_id, version)`). Workers compile Handlebars/Liquid syntax into **in-memory ASTs** (`< 0.1ms` render time, zero DB calls).
   - **Strict Ingress Schema Validation:** `required_vars_json` is validated synchronously at `/send`. If a caller omits `otp_code` or `amount`, reject immediately with `400 Bad Request` rather than rendering broken placeholders.
   - **Locale Fallback Chain:** Resolve `user.locale` cleanly down a deterministic chain (`fr-CA -> fr -> en-US`) with ICU MessageFormat support for pluralization and locale-aware currency/dates.

---

### Deep Dive 5: Deliverability Hygiene, Token Pruning & Sender Reputation Protection

#### The Bottleneck & Failure Scenario
Sending 1B notifications/day to an uncleaned audience destroys deliverability within weeks:
- **Mobile Push:** 1–3% of APNs/FCM tokens go stale every week (uninstalls, OS wipes, device upgrades). Continuing to fire millions of requests at dead tokens wastes worker CPU and triggers APNs rate-throttling.
- **Email IP Reputation Suicide:** Mailbox providers (Gmail, Yahoo, Microsoft) enforce strict thresholds: exceed **`> 2%` hard bounces** or **`> 0.1%` spam complaints**, and your sending IP is silently routed to the Spam folder or hard-blocked (`SMTP 421/550`). If your marketing blasts share the same IP pool and domain as your password-reset emails, a bad marketing list breaks authentication for your entire company!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Shared Email IP Pool + Weekly Batch Cleanup** | Cheapest infrastructure setup. | One bad promo campaign poisons `P0` transactional IP reputation for weeks; 7-day lag keeps hammering dead tokens. | Hobby projects only. |
| **B. Real-Time Feedback Hygiene Pipeline + Isolated IP/Subdomain Pools + Auto Warm-Up** | Zero reputation bleed across tiers; instant token & hard-bounce suppression; sustains >99% inbox placement. | Requires dedicated IP management, DNS (SPF/DKIM/DMARC) per subdomain, and automated warm-up ramps. | **Chosen Approach** (Enterprise Scale). |

#### Concrete Mechanics
1. **Strict Email IP & Subdomain Isolation:**
   - Isolate sender reputation along the exact same priority boundaries as our bulkheads:
     - `security.mail.company.com` -> Dedicated `P0` IP Pool (OTP, password reset, fraud).
     - `orders.mail.company.com` -> Dedicated `P1` IP Pool (receipts, shipping).
     - `deals.mail.company.com` -> Dedicated `P2` IP Pool (marketing blasts).
   - Every subdomain publishes strict **SPF, DKIM (2048-bit rotating keys), and DMARC (`p=reject`)** records, plus **RFC 8058 One-Click `List-Unsubscribe`** headers (mandatory for Gmail/Yahoo bulk senders since 2024—makes unsubscribing easier than hitting "Report Spam").
   - New dedicated IPs follow an automated **IP Warm-Up Schedule** (doubling daily volume from 5K -> 10K -> 25K -> ... over 3–4 weeks) managed by the Rate Pacer.
2. **Automated Real-Time Feedback Hygiene Loop:**
   - **APNs / FCM Token Pruning:** When APNs returns `410 Unregistered` or `400 BadDeviceToken` (or FCM returns `UNREGISTERED`), the worker emits a `device.invalidated` event. The Hygiene Consumer marks `user_devices.status = INVALIDATED`, evicts Redis, and triggers immediate fallback if this was a `P0` multi-channel alert.
   - **Email Hard Bounces & Spam FBLs:** Provider webhooks for SMTP `5xx` hard bounces (invalid mailbox) or Feedback Loop (FBL) spam complaints write synchronously to `suppression_list` (`scope = GLOBAL` for hard bounces, `MARKETING_ONLY` for promo spam complaints).
   - **Soft Bounce Decay:** Temporary errors (`SMTP 452` mailbox full, temporary defer) retry with exponential backoff (`15m -> 1h -> 4h`); if an address accumulates 3 consecutive soft bounces across 7 days, auto-suppress it to protect IP score.
   - **SMS Regulatory Compliance (TCPA):** Inbound carrier webhooks carrying `STOP`, `CANCEL`, or `UNSUBSCRIBE` write immediately to `suppression_list`, override user preferences, and return a mandatory compliance confirmation SMS.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Regional SMS Provider Outage / Gray Failure** | `P0` 2FA logins fail across an entire country. | **Adaptive Router** detects DLR/conversion drop in `< 60s` and shifts 95% of traffic to secondary carrier (Twilio -> Vonage); keeps 5% canary probe for auto-recovery. |
| **Redis Preference Cache Cluster Outage** | Enrichment QPS hits DynamoDB/Cassandra directly, causing throttling cascades. | **Graceful Tier Degradation:** `P2` workers immediately pause consumption (shed load); `P0` workers fall back directly to DynamoDB (which easily absorbs 10K/s `P0` QPS!) and bypass non-critical frequency caps if needed. |
| **Stale `P0` Queue Backlog After Outage** | Users receive expired 2FA codes 15 minutes late, causing confusion and support tickets. | Workers check `NOW() > expires_at` **before** calling any provider; expired messages are dropped cleanly to `status = EXPIRED` with metrics emitted. |
| **Runaway / Corrupted 50M Promo Campaign** | Wrong template or broken link blasted to 50M users. | **Global Campaign Kill Switch** (propagated via Redis/etcd in `< 1s`) halts both the S3 Fan-Out Splitter and `P2` workers mid-flight; automated **Canary Ramp** sends first 0.5% (250K) and checks bounce/error rates before unleashing full 50M. |
| **APNs/FCM Webhook or DLR Storm** | Massive callback spike saturates Delivery DB writes, starving live dispatch. | Webhook Ingress only validates HMAC + appends to Kafka (`notif.feedback.raw`), returning `200 OK` in `< 50ms`; downstream consumers apply bounded batch writes to Cassandra/DynamoDB. |

### Resiliency Patterns
- **Retries with Exponential Backoff + Full Jitter:** Applied strictly to transient `429` / `5xx` / network errors (`1s -> 2s -> 4s -> 8s` + random jitter), strictly bounded by `expires_at`. Never retry permanent `4xx` (`410 Unregistered`, `400 Invalid Phone Number`).
- **Dead-Letter Queues (DLQs) per Priority Tier:** Poison-pill payloads (e.g., malformed UTF-16 emoji causing vendor parse rejection) route to `notif.p0.dlq` / `notif.p1.dlq` after bounded retries so a single bad payload never stalls a Kafka partition.
- **P0 Multi-Region Active-Active:** Deploy `P0` ingress, Kafka, DynamoDB Global Tables, and vendor egress pools active-active in at least two regions (`us-east-1` + `us-west-2`), with DNS/Anycast health failover `< 30s`.

### Observability, Security & Compliance
- **Golden SLIs / Pager Alerts:**
  - *`P0` Page (Immediate):* `P0` end-to-end latency `p99 > 3s`, `P0` delivery/conversion rate drop `> 3%` in any country, `P0` Kafka consumer lag `> 5s`, or `P0` DLQ spike.
  - *Deliverability Hygiene Alerts:* Email hard-bounce rate `> 1.0%`, spam complaint rate `> 0.08%` (paged *before* Gmail's `0.1%` penalty threshold!), APNs `410` spike, or SMS cost-per-minute anomaly.
- **End-to-End Tracing:** Stamp a `notification_trace_id` at Ingress and attach it as custom metadata/headers (`apns-collapse-id`, Twilio `StatusCallback` query param, SES custom `X-Trace-Id` header) so engineers can reconstruct any single user's notification journey across providers in seconds.
- **PII & Secret Protection:** Flag sensitive template variables (`otp_code`, `reset_link`, `account_balance`) as `sensitive: true` in the template schema. Workers **never write sensitive variables to logs, Kafka audit dumps, or ClickHouse**; encrypt payloads in transit (TLS 1.3) and at rest (KMS envelope encryption), and scrub OTP payloads from hot storage within 15 minutes.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What happens if a `P0` OTP sits in a delayed queue for 6 minutes during an outage—should we still deliver it when systems recover?**
> Never. Every notification carries a hard `expires_at` timestamp (e.g., `+180s` for OTPs, `+15m` for ride-arrival alerts, `+12h` for promos). Both the Policy Worker and Provider Dispatcher check `NOW() > expires_at` right before making the external network call. Expired messages are discarded to `EXPIRED`, preventing useless retry storms and avoiding sending users dead codes that fail verification.

**Q2: How do you prevent an "8:00 AM Quiet Hours Thundering Herd" when 10 million deferred East Coast marketing notifications unlock simultaneously?**
> Two mechanisms work together: first, at DND deferral time, we add **deterministic hash jitter** (`hash(user_id) % 1800` seconds) to the `08:00 AM` local release timestamp, smoothing the cliff into a gentle 30-minute plateau. Second, the DND Release Scheduler feeds exclusively into the rate-limited `P2` Kafka lane, which enforces per-provider pacing ceilings so deferred bulk traffic can never crowd out live morning `P0`/`P1` logins.

**Q3: Attackers script your "Send OTP" API to trigger an SMS Pumping (Toll Fraud) attack on high-cost international prefixes, threatening a $500K overnight telecom bill. How do you stop it?**
> Defend in depth at Ingress and Router layers: (1) Enforce strict per-IP, per-phone-number, and per-device velocity limits (e.g., max 3 OTPs / phone / 10 min) plus progressive CAPTCHA / risk scoring; (2) Track **real-time OTP verification conversion rate per country & carrier prefix**—SMS pumping exhibits high send volume with near-zero (`< 5%`) successful verifications; (3) Maintain an automated **Fraud Prefix Circuit Breaker** that throttles or requires Push/Email/Authenticator fallback whenever a high-cost prefix spikes in volume with anomalous conversion rates.

**Q4: How do you implement cross-device notification sync ("Read on iPhone -> immediately dismiss badge/banner on iPad and Web")?**
> Attach a shared `collapse_key` / `thread_id` to every multi-device alert and maintain lightweight per-user read state in the In-App Notification Store. When the user opens the notification on their iPhone, the client sends a `notification.read` event; the platform immediately fans out a **silent background push** (APNs `content-available: 1` with updated `badge` count and `apns-collapse-id`, or FCM data-only message) plus a WebSocket event to all other `ACTIVE` devices registered under that `user_id` to clear the banner cleanly.

**Q5: How do you reliably fan out a single 50M-user campaign request without blowing up worker memory or restarting from user #1 on crash?**
> Never pass 50M user IDs in an HTTP payload or hold them in memory. The caller uploads a partitioned Parquet/CSV audience manifest to S3 (e.g., 500 shard files of 100K users each). A stateless **Campaign Fan-Out Coordinator** registers 500 chunk jobs in Postgres (`PENDING -> CLAIMED -> DONE`), and Splitter Workers stream each shard with row-offset checkpoints (every 5,000 rows) into `notif.p2` under a global pacing token bucket. If a worker crashes at row 42,000, another worker resumes from checkpoint 40,000, and our deterministic `camp:{id}:{user_id}` dedup key cleanly drops the 2,000 replayed rows.

**Q6: If an entire cloud region (`us-east-1`) goes dark, how do you fail over `P0` alerts to `us-west-2` without losing user opt-outs or double-sending in-flight OTPs?**
> Run the `P0` stack **active-active** across two regions using DynamoDB Global Tables (async replication `< 1s`) for preferences, suppression lists, and `P0` dedup keys, with each region maintaining its own warm APNs HTTP/2 pools and SMS vendor connections. Route 53 / Anycast health checks shift caller traffic to `us-west-2` in `< 30s`. Because `P0` favors availability over strict global consensus during a hard partition, a narrow sub-second split-brain window could theoretically produce a rare duplicate OTP on client retry—an intentional, explicitly accepted CAP trade-off for security alerts.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Isolation** | **Strict Priority Bulkheads (`P0` > `P1` > `P2`)** across Ingress pods, Kafka clusters/topics, worker pools, and reserved egress provider quotas. |
| **Hot Data & Caching** | **DynamoDB/Cassandra + Redis Cluster (~250 GB hot)** partitioned by `user_id` for `< 2ms` preference, device token, and suppression lookups. |
| **DND & Rate Caps** | Evaluate `Suppression -> P0 Bypass -> Redis Sliding-Window Cap -> IANA Timezone Quiet Hours` with **30-min jittered release** to kill 8 AM herds. |
| **Smart Fallback** | Push dispatched -> schedule 30s timer -> mobile extension sends `push.acked` -> atomic CAS escalates to SMS **only** if still `PUSH_SENT` (0s fast-fallback on APNs `410`). |
| **Multi-Provider Routing** | **APNs HTTP/2 persistent multiplexed pools** (JWT auth + `GOAWAY` drain) + **Flink real-time DLR/OTP-conversion health scoring** with 5% canary probing for gray carrier failures. |
| **Dedup & Templates** | Two-layer idempotency (`dedup_key` at ingress + pre-dispatch claim); **`P0` at-least-once vs. `P2` at-most-once** on crash; pre-compiled in-RAM i18n ASTs with strict var validation. |
| **Deliverability Hygiene** | Isolated email subdomains & dedicated IP pools per priority tier (SPF/DKIM/DMARC); real-time pruning of `410` push tokens, SMTP `5xx` hard bounces, FBL complaints, and TCPA `STOP`. |
| **Safety Guardrails** | Hard `expires_at` TTL drops stale OTPs; `< 1s` campaign kill switch + 0.5% canary blast; SMS-pumping conversion circuit breakers; sensitive OTP variable redaction in all logs. |
