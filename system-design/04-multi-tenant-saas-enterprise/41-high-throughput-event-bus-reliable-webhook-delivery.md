# Design a High-Throughput Event Bus & Reliable Webhook Delivery System

> **Target Context:** Event-Driven Integrations (Salesforce Platform Events, Stripe Webhooks, Amazon EventBridge, Intuit QuickBooks Webhooks)

---

## 1. Problem Overview & Core Architectural Tension

A High-Throughput Event Bus & Reliable Webhook Delivery System (like Salesforce Platform Events, Stripe Webhooks, or Amazon EventBridge) decouples internal state changes from external customer integrations. Whenever a domain event occurs—an invoice is paid, a CRM opportunity closes, or an inventory SKU updates—the platform durably ingests the event, evaluates subscriber routing rules, and reliably pushes signed HTTP `POST` callbacks to customer-owned endpoints across the public internet.

Unlike internal pub/sub where both producers and consumers live inside a trusted datacenter with predictable latencies, a multi-tenant webhook platform faces **untrusted, slow, flaky, and occasionally adversarial external receivers**. Three core architectural tensions define the system:

1. **Multi-Tenant Isolation vs. Resource Efficiency (The Slow-Endpoint Trap):** One enterprise customer's webhook endpoint hanging for 30 seconds (or returning `500`s during a deploy) must **never** cause Head-of-Line (HoL) Blocking for the other 999,999 healthy endpoints. Yet spinning up dedicated Kafka topics or worker threads per endpoint collapses broker metadata and memory at 1M+ endpoints.
2. **Rich Content-Based Fan-Out vs. Ultra-Low Latency:** At 500K+ events/sec and 1M+ subscriptions with custom JSON filter predicates (e.g., `amount > 10000 AND status == "paid"`), evaluating rules naively melts CPU, while fan-out spikes on popular topics multiply write and egress traffic by orders of magnitude.
3. **Zero-Trust Outbound Security vs. Open Internet Reachability:** A webhook dispatcher is effectively a **customer-controlled HTTP proxy** running inside your cloud. Without airtight SSRF isolation, DNS-rebinding defenses, and zero-downtime cryptographic signing, a single malicious tenant can exfiltrate cloud metadata credentials or spoof financial callbacks.

---

## 2. Requirements & Scope

### Functional Requirements
1. **High-Throughput Event Ingestion:** Internal producers publish typed JSON/Avro events with `event_id`, `topic`, `event_type`, optional `partition_key`, and idempotency keys; receive durable ack in milliseconds.
2. **Content-Based Routing & Fan-Out:** Tenants subscribe webhook endpoints to topics/event types with declarative filter expressions (exact match, prefix, numeric range, set membership) and fan out matching events.
3. **Reliable Webhook Delivery & Smart Retries:** Deliver HTTP `POST` payloads with adaptive concurrency, per-endpoint circuit breakers, exponential backoff + jitter (up to 72 hours), and Dead-Letter Queue (DLQ) capture.
4. **Zero-Trust Outbound Security:** Prevent SSRF/DNS rebinding via isolated egress proxies; sign every request with HMAC-SHA256 + anti-replay timestamps supporting zero-downtime dual-secret rotation.
5. **Delivery Observability & Self-Serve Replay:** Provide filterable delivery attempt logs (HTTP status, latency, error reason, response snippet) and a self-serve Replay API to re-drive DLQ items or historical time windows.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **500K events/sec avg**, **1.5M events/sec peak** ingested; **1M+ active endpoints**; **~1.25M deliveries/sec avg**, **3.75M deliveries/sec peak**. |
| **Latency (Healthy Endpoint)** | Ingest ACK: `< 20ms` p99; Ingest-to-first-HTTP-attempt: `< 500ms` p99 (target `< 150ms` p50). |
| **Delivery Semantics** | **At-least-once** delivery guaranteed (zero silent event drops once ingested); optional per-key FIFO ordering; consumer-side idempotency via `event_id`. |
| **Isolation & Availability** | **99.99%** Ingestion API availability; **zero cross-tenant HoL blocking** when 5% of endpoints stall or fail continuously. |
| **Durability & Retention** | **RPO = 0** (multi-AZ replicated commit log); **72h** hot event bus retention; **30-day** replayable archive & delivery attempt logs; **14-day** DLQ retention. |
| **Security & Compliance** | Strict tenant isolation, zero internal-network SSRF exposure, TLS 1.2+ outbound enforcement, KMS envelope encryption for sensitive payloads, SOC2/GDPR audit logs. |

### Out of Scope
- Bidirectional RPC / synchronous request-response webhooks (webhooks are fire-and-verify async notifications, not API gateways).
- Arbitrary Turing-complete user code execution (e.g., running custom JS/WASM transforms per event—filters are strictly declarative, non-looping predicates).
- Building custom client-side push protocols (mobile APNs/FCM or browser WebSockets).

---

## 3. Back-of-the-Envelope Estimations

Assume a global SaaS / FinTech platform (Stripe / Salesforce / EventBridge scale): **500K tenants**, **1M active webhook endpoints**, **500K avg / 1.5M peak ingested events/sec**, average **2.5 matching subscriptions per event**, and **2 KB average event payload**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Ingested Events / Day** | 500K EPS × 86,400s | **43.2B events / day** |
| **Peak Ingest Bandwidth** | 1.5M EPS × 2 KB | **~3.0 GB/s (~24 Gbps)** |
| **Outbound Deliveries / Sec** | 500K EPS × 2.5 fan-out (avg) / 1.5M × 2.5 (peak) | **1.25M/s avg, 3.75M/s peak** |
| **Outbound Egress Bandwidth** | 3.75M/s × 2.5 KB (payload + headers + TLS) | **~9.4 GB/s (~75 Gbps peak)** |
| **Concurrent Outbound Sockets** | 1.25M/s × 200ms avg RTT (250K healthy) + slow tail | **~500K–1.5M open TCP conns** |
| **Hot Event Log (72h, RF=3)** | 43.2B/day × 2 KB × 3 days × 3 replicas (zstd ~3x) | **~260 TB raw (~85 TB compressed)** |
| **30-Day Replay Archive (S3)** | 43.2B × 30d × 2 KB / 3.5x Parquet/zstd | **~740 TB object storage** |
| **Delivery Attempt Logs (30d)** | ~1.4M attempts/s (incl. ~12% retries) × 200 B × 30d | **~725 TB raw (~145 TB compressed)** |
| **Routing Table Cache RAM** | 1M endpoints × 3 subscriptions × 512 B compiled | **~1.5 GB RAM** (fits per router!) |

### Architectural Implications
- **In-Memory Compiled Routing is Feasible and Mandatory:** At **1.5 GB**, the *entire* active subscription & filter catalog fits comfortably in RAM on every Router node! There is zero reason to ever touch a database or remote cache on the hot routing path.
- **Pointer-Based Delivery Logs Save Petabytes:** Storing the 2 KB payload inside every delivery attempt log would balloon 30-day log storage past **7 PB**. Instead, store each event payload **once** in the Event Store and keep delivery attempt rows compact (~200 B metadata + `event_id` pointer) in a columnar/wide-column store.
- **Decouple Slow Endpoints from Dispatcher Threads & Kafka Partitions:** With **~1M concurrent outbound sockets** and a long tail of 10s–30s hanging endpoints, thread-per-request dispatchers or direct Kafka-to-HTTP consumers will exhaust thread pools and stall partitions instantly. We must use **non-blocking async I/O** (Go/Rust/Netty) plus **Virtual Per-Endpoint Queues** and **Tiered Retry Wheels**.
- **Egress Capacity & Ephemeral Port Planning:** At **3.75M peak HTTP deliveries/sec**, a single NAT IP only has ~64K ephemeral ports per destination `(dst_ip, 443)`. The isolated Egress Proxy fleet must pool persistent HTTP/2 / Keep-Alive connections and span a pool of static egress IPs.

---

## 4. Core Entities & Data Model

The system separates **Control Plane metadata** (low write QPS, strongly consistent), **Event Data Plane** (append-only high-throughput streams), **Virtual Queue / Retry State** (high-churn transient state), and **Delivery Observability Logs** (massive append-only analytical writes).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Endpoints, Subscriptions, Secrets, Replay Jobs** | **PostgreSQL (Multi-AZ, Read Replicas)** | Strong ACID guarantees for secret rotation, subscription CRUD, and filter versioning; tiny footprint (<50 GB); streams updates via CDC/gRPC to Router RAM. |
| **Durable Event Bus (Hot 72h) + Archive (30d)** | **Kafka (or Pulsar) + S3 Iceberg/Parquet** | Handles 1.5M+ EPS with zero data loss (`acks=all`, RF=3); Kafka Tiered Storage / Flink sink archives immutable events by `(tenant_id, topic, hour)` for replay. |
| **Virtual Per-Endpoint Queues & Circuit Breakers** | **Sharded RocksDB / FoundationDB (or Redis Cluster w/ AOF)** | Sub-millisecond enqueue/dequeue for 1M+ logical endpoint queues without creating 1M Kafka topics; supports atomic semaphore/AIMD & circuit-breaker state. |
| **Delivery Attempt Logs & DLQ Index** | **ClickHouse (or ScyllaDB)** | Sustains 1.5M+ inserts/sec with 5x columnar compression; fast tenant-scoped queries (`WHERE tenant_id = ? AND endpoint_id = ? AND status >= 400 ORDER BY ts DESC`). |

### Concrete Schema Outline

```sql
-- 1. Control Plane: Webhook Endpoints (PostgreSQL)
CREATE TABLE webhook_endpoints (
  tenant_id           UUID         NOT NULL,
  endpoint_id         UUID         NOT NULL,
  url                 TEXT         NOT NULL,
  status              VARCHAR(16)  NOT NULL, -- ACTIVE|PAUSED|DISABLED_AUTO
  api_version         VARCHAR(16)  NOT NULL, -- Pinned payload schema version
  max_concurrency     INT          NOT NULL DEFAULT 25,
  timeout_ms          INT          NOT NULL DEFAULT 10000,
  ordering_mode       VARCHAR(16)  NOT NULL DEFAULT 'UNORDERED', -- |KEYED_FIFO
  retry_policy_json   JSONB        NOT NULL, -- Max attempts, backoff cap
  custom_headers_enc  BYTEA,                 -- KMS-encrypted static headers
  version             BIGINT       NOT NULL DEFAULT 1,
  created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, endpoint_id)
);

-- 2. Control Plane: Dual-Secret Signing Keys (Zero-Downtime Rotation)
CREATE TABLE endpoint_secrets (
  endpoint_id   UUID        NOT NULL,
  secret_id     UUID        NOT NULL,
  secret_enc    BYTEA       NOT NULL, -- Envelope-encrypted w/ tenant KMS DEK
  status        VARCHAR(16) NOT NULL, -- ACTIVE | RETIRING | REVOKED
  expires_at    TIMESTAMPTZ,          -- Grace window end for RETIRING key
  PRIMARY KEY (endpoint_id, secret_id)
);

-- 3. Control Plane: Content-Based Subscriptions (PostgreSQL -> Compiled in RAM)
CREATE TABLE subscriptions (
  tenant_id       UUID         NOT NULL,
  subscription_id UUID         NOT NULL,
  endpoint_id     UUID         NOT NULL,
  topic           VARCHAR(128) NOT NULL, -- e.g., "billing.invoices"
  event_type      VARCHAR(128) NOT NULL, -- e.g., "invoice.paid" or "*"
  filter_ast_json JSONB,                 -- Declarative predicate AST
  enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
  PRIMARY KEY (tenant_id, subscription_id)
);
CREATE INDEX idx_sub_routing ON subscriptions (tenant_id, topic, event_type)
  WHERE enabled = TRUE;

-- 4. Delivery Attempt Logs (ClickHouse - Partitioned by Day, TTL 30 Days)
CREATE TABLE delivery_attempts (
  tenant_id        UUID,
  endpoint_id      UUID,
  event_id         UUID,           -- Pointer to canonical payload in Event Store
  delivery_id      UUID,
  attempt_no       UInt8,
  attempted_at     DateTime64(3),
  http_status      UInt16,         -- 0 for network/TLS/SSRF/timeout error
  error_code       LowCardinality(String), -- TIMEOUT|DNS_ERR|SSRF_BLOCK|HTTP_5XX
  latency_ms       UInt32,
  resp_snippet     String,         -- Truncated to <= 1 KB for safe debugging
  next_retry_at    Nullable(DateTime64(3))
) ENGINE = MergeTree()
PARTITION BY toYYYYMMDD(attempted_at)
ORDER BY (tenant_id, endpoint_id, attempted_at, event_id)
TTL attempted_at + INTERVAL 30 DAY;

-- 5. Dead-Letter Queue Entries (ScyllaDB / Partitioned PG, TTL 14 Days)
CREATE TABLE dlq_entries (
  tenant_id      UUID,
  endpoint_id    UUID,
  failed_at      TIMESTAMPTZ,
  event_id       UUID,
  event_offset   VARCHAR(128), -- Kafka/S3 pointer for zero-copy replay
  last_status    SMALLINT,
  last_error     VARCHAR(64),
  replayed_at    TIMESTAMPTZ,
  PRIMARY KEY ((tenant_id, endpoint_id), failed_at, event_id)
);
```

---

## 5. API & System Interface Contract

All control-plane and ingestion APIs enforce tenant authentication (`Authorization: Bearer <JWT>` or mTLS for internal services), rate limits, and `Idempotency-Key` headers on mutating writes.

### 1. Ingest Event (Internal Producer -> Event Bus)
```http
POST /v1/events:publish
Idempotency-Key: evt_inv_88219_paid
X-Tenant-Id: tenant_acme
```
**Request:**
```json
{
  "event_id": "01940b7c-9c31-7a21-b811-9c441e82f10a",
  "topic": "billing.invoices",
  "event_type": "invoice.paid",
  "partition_key": "acct_9901",
  "aggregate_version": 14,
  "occurred_at": "2026-12-21T16:40:00.123Z",
  "data": {
    "invoice_id": "inv_88219",
    "amount_minor": 250000,
    "currency": "USD",
    "region": "US"
  }
}
```
**Response (`202 Accepted`, `< 20ms` p99):**
```json
{ "event_id": "01940b7c-9c31-7a21-b811-9c441e82f10a", "status": "DURABLE" }
```

### 2. Create Subscription with Declarative Content Filter
```http
POST /v1/endpoints/{endpoint_id}/subscriptions
Idempotency-Key: sub_acme_highval_v1
```
**Request:**
```json
{
  "topic": "billing.invoices",
  "event_type": "invoice.paid",
  "filter": {
    "all": [
      { "field": "data.amount_minor", "op": "gte", "value": 100000 },
      { "field": "data.region", "op": "in", "value": ["US", "EU"] }
    ]
  }
}
```

### 3. Rotate Endpoint Signing Secret (Zero-Downtime Dual-Secret Window)
```http
POST /v1/endpoints/{endpoint_id}/secrets:rotate
Idempotency-Key: rot_2026_12_21
```
**Request / Response (`200 OK`):**
```json
// Request:  { "grace_period_seconds": 86400 }
// Response:
{
  "active_secret": "whsec_live_9f8a7c...",
  "retiring_secret_id": "sec_old_441",
  "retiring_expires_at": "2026-12-22T16:45:00Z"
}
```

### 4. Outbound Webhook Wire Contract (Platform -> Customer Endpoint)
```http
POST https://hooks.customer.com/v2/billing HTTP/2
Content-Type: application/json
X-Event-Id: 01940b7c-9c31-7a21-b811-9c441e82f10a
X-Delivery-Id: del_99410a
X-Delivery-Attempt: 1
X-Webhook-Timestamp: 1797871200
X-Webhook-Signature: t=1797871200,v1=5257a869e7e...,v1=a91c03d8f12...
```
*Note: During a rotation window, `X-Webhook-Signature` emits **two** `v1=` signatures (active + retiring secret). Receivers verify `|now - t| <= 300s` and check if **any** `v1` matches their configured secret using constant-time comparison.*

### 5. Self-Serve Replay API & Delivery Observability
```http
GET  /v1/endpoints/{endpoint_id}/deliveries?status_class=5xx&limit=50&cursor=...
POST /v1/endpoints/{endpoint_id}/replays
Idempotency-Key: replay_outage_dec21
```
**Replay Request (`202 Accepted`):**
```json
{
  "source": "DLQ",
  "time_range": {
    "from": "2026-12-21T10:00:00Z",
    "to": "2026-12-21T16:00:00Z"
  },
  "max_rate_rps": 50
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture cleanly separates **Ingestion**, **Content-Based Routing**, **Isolated Virtual-Queue Dispatch**, **Zero-Trust Outbound Egress**, and **Observability/Replay**.

```text
  [Internal Producers]                         [Tenant Admin Portal / API]
           |                                                |
           v                                                v
+----------+-----------+                        +-----------+------------+
| Event Ingest Gateway |                        | Control Plane API      |
| (Auth, Schema, Dedup)|                        | (Endpoints, Filters,   |
+----------+-----------+                        |  Secrets, Replay Jobs) |
           |                                    +-----------+------------+
           v                                                |
+----------+-----------+  Tiered Sink  +----------+         v
| Durable Event Bus    +-------------->| S3 /     |   [PostgreSQL DB]
| (Kafka / Pulsar 72h) |               | Iceberg  |         |
+----------+-----------+               | (30d)    |   Config Push (gRPC)
           |                           +----+-----+         |
           v                                |               v
+----------+-----------+                    |   +-----------+------------+
| Content-Based Router |<-------------------+---| In-Memory Rule Engine  |
| (Trie + Filter Eval) |    (Replay Stream) |   | (1.5 GB Compiled RAM)  |
+----------+-----------+                    |   +------------------------+
           | (Emit Delivery Tasks)          |
           v                                |
+----------+-----------+  Retry/Backoff     |   +------------------------+
| Virtual Per-Endpoint |<-------------------+---| Tiered Retry Wheels /  |
| Queues (Sharded)     +----------------------->| Delay Queues (5s..24h) |
+----------+-----------+                        +-----------+------------+
           | (WFQ + AIMD Concurrency + Circuit Breaker)     | (Max Retry)
           v                                                v
+----------+-----------+                        +-----------+------------+
| Async Dispatcher     |--- Attempt Logs ------>| ClickHouse / ScyllaDB  |
| Fleet (HMAC Signer)  |                        | (Logs + DLQ Store)     |
+----------+-----------+                        +------------------------+
           | (mTLS to Untrusted VPC)
           v
+----------+-----------+
| Zero-Trust Egress    |  (DNS Pinning, CIDR Blocklist, No 3xx Redirects)
| Proxy Fleet (NAT IP) +------------> [1M+ External Customer Endpoints]
+----------------------+
```

### Write & Delivery Path Walkthrough (Happy Path)
1. **Ingest:** An internal service calls `POST /v1/events:publish`. The **Event Ingest Gateway** validates the tenant schema against a cached Schema Registry, checks short-window deduplication (`event_id` Bloom/Redis filter), appends to the **Durable Event Bus** (`acks=all`, partitioned by `(tenant_id, topic, partition_key)`), and returns `202 Accepted` in `< 20ms`.
2. **Route & Fan-Out:** The stateless **Content-Based Router** fleet consumes from Kafka. Using its locally synchronized **In-Memory Rule Engine**, it matches `(tenant_id, topic, event_type)` and evaluates filter ASTs to produce a list of target `endpoint_id`s.
3. **Isolate & Schedule:** Rather than making HTTP calls inside Kafka consumers, the Router enqueues lightweight delivery pointers `(event_id, endpoint_id, payload_ref)` into each target endpoint's **Virtual Per-Endpoint Queue**.
4. **Sign & Dispatch:** **Async Dispatcher** workers pull ready items across virtual queues using Weighted Fair Queueing (WFQ), enforce the endpoint's **AIMD concurrency limit** and **Circuit Breaker**, fetch the cached KMS-decrypted signing secret(s), compute the `HMAC-SHA256` signature(s), and forward the HTTP request over mTLS to the **Zero-Trust Egress Proxy**.
5. **Egress & Record:** The **Egress Proxy** resolves DNS once, blocks private/metadata CIDRs, pins the resolved IP, sends the `POST` over a pooled TLS 1.2+ connection, and returns the status/latency/1KB snippet. On `2xx`, the Dispatcher marks completion and streams an async log record to **ClickHouse**. On `5xx`/timeout/`429`, it schedules a retry in the **Tiered Retry Wheel** (or routes to **DLQ** once attempts exhaust).

### Read & Control Path Walkthrough
1. **Subscription Update:** A tenant updates a filter expression or rotates a secret in the **Control Plane API**. Postgres commits the transaction and emits a changelog event via CDC/gRPC streaming; all Router and Dispatcher nodes update their in-memory routing tables and secret caches within `< 2s`.
2. **Debugging & Replay:** When a customer opens their webhook dashboard, queries hit **ClickHouse** directly using the `(tenant_id, endpoint_id, attempted_at)` sort key (`< 100ms` p99). Clicking **Replay** launches an async Replay Job that streams matching `event_id`s from the **DLQ Store** or **S3/Iceberg Archive** into a low-priority lane of the endpoint's Virtual Queue at the requested `max_rate_rps`.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles steady happy-path traffic smoothly. Now let's attack the five hardest engineering walls that break webhook platforms at 500K+ EPS and 1M+ endpoints.

---

### Deep Dive 1: Content-Based Routing & High Fan-Out (Topic + Event-Type + Filters)

#### The Bottleneck & Failure Scenario
Suppose our platform ingests **1.5M peak events/sec** across **1M+ endpoints** with **3M active subscriptions**, each carrying custom filter predicates like `data.amount_minor >= 100000 AND data.country IN ["US","CA"] AND data.plan PREFIX "ent_"`. Two failure modes hit immediately:
1. **Filter Evaluation Explosion:** Linearly scanning 5,000 subscriptions attached to a popular tenant/topic (`order.created`) and parsing JSON on every rule burns 100% CPU and spikes routing latency past seconds.
2. **Fan-Out Amplification ("Whale Topic"):** A single broadcast event matching 50,000 endpoints takes seconds to enqueue if done serially inside a Kafka consumer, stalling partition commits and triggering consumer group rebalance storms.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Query DB / Redis per Event** | Zero router RAM state. | 1.5M QPS × network RTT obliterates DB/Redis; impossible latency. | Never at >10K EPS. |
| **B. One Kafka Topic + Consumer Group per Subscription** | Native broker fan-out. | 1M+ topics/groups crashes Kafka/KRaft controller metadata and multiplies disk writes. | <500 internal microservices. |
| **C. In-Memory Compiled Inverted Predicate Index (EventRuler / Rete-like Automaton)** | Sub-millisecond matching (`< 200us` per event); parses event JSON **once**; sub-linear scaling with filter count. | Requires control-plane config push + bounded expression grammar (no Turing-complete loops). | **Chosen Approach** (EventBridge / Stripe pattern). |

#### Concrete Mechanics
1. **Two-Stage Lookup + Single-Pass JSON Extraction:**
   - **Stage 1 (Exact Dispatch Map):** Hash lookup on `(tenant_id, topic, event_type)` plus wildcard `(tenant_id, topic, "*")` narrows 3M rules down to the tiny subset for that event type.
   - **Stage 2 (Compiled Predicate Automaton / Quamina-style DFA):** Just like AWS EventBridge's open-source **Event Ruler / Quamina**, compile all declarative JSON filters in a bucket into a **shared Finite State Automaton / Inverted Value Index**. When an event arrives, a zero-allocation streaming JSON scanner walks the payload **exactly once**, extracting only fields referenced by at least one filter, and advances the automaton to yield all matching `endpoint_id`s simultaneously.
2. **Bounding Fan-Out Spikes (Chunked Fan-Out):** If a single event matches `> 1,000` endpoints (whale broadcast), the Router does not enqueue all 50,000 inline. It writes lightweight **Fan-Out Chunk Tasks** (e.g., 50 batches of 1,000 endpoint IDs referencing the same immutable `event_id`) to a dedicated `fanout.expand` Kafka topic, keeping main Kafka consumer lag near zero.
3. **Config Distribution:** Control Plane publishes versioned snapshots to S3 + incremental deltas over gRPC/Kafka compacted topic (`config.subscriptions`). Routers swap compiled immutable index pointers atomically (lock-free RCU pointer swap) with zero lock contention.

```text
[Kafka Event (2 KB JSON)]
           |
           v
+----------+-------------------------------------------------------+
| Stage 1: Hash Bucket -> (tenant_id, topic, event_type) + ("*")   |
+----------+-------------------------------------------------------+
           | (Narrowed to N active rules in bucket)
           v
+----------+-------------------------------------------------------+
| Stage 2: Single-Pass JSON Field Extractor -> Shared Predicate DFA|
|  - Field "data.region"=="US"  --> transitions state S0 -> S1     |
|  - Field "data.amount">=100K  --> transitions state S1 -> MATCH  |
+----------+-------------------------------------------------------+
           |
     +-----+------------------------------+
     | Matches <= 1,000                   | Matches > 1,000 (Whale)
     v                                    v
[Enqueue directly to               [Emit 1K-endpoint Chunk Tasks
 Virtual Endpoint Queues]           to fanout.expand Kafka Topic]
```

---

### Deep Dive 2: Noisy/Slow-Endpoint Isolation & Eliminating Head-of-Line Blocking

#### The Bottleneck & Failure Scenario
This is the #1 real-world killer of multi-tenant webhook systems. Imagine Tenant A and Tenant B share a Kafka partition or a shared HTTP worker pool. Tenant A deploys a bug that causes `https://api.tenant-a.com/hook` to accept TCP connections and **hang for 30 seconds before timing out**.
- In a naive Kafka consumer that retries inline, Tenant A stalls the entire partition—**blocking Tenant B's real-time payment webhooks indefinitely** (Head-of-Line Blocking).
- Even with an async worker pool, Tenant A's 50,000 hanging requests quickly consume all worker sockets/goroutines, starving every healthy tenant on the platform.
- Worse, when Tenant A's endpoint recovers after 2 hours, millions of queued retries slam their server simultaneously (a **retry thundering herd**), crashing them all over again.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Shared FIFO Queue + Inline Retries** | Simple code. | Catastrophic cross-tenant HoL blocking; one slow URL halts millions of events. | Never in multi-tenant SaaS. |
| **B. Physical Queue/Topic per Endpoint** | Complete broker isolation. | 1M+ physical Kafka topics/SQS queues = unmanageable metadata, cost, and polling overhead. | <1,000 static enterprise endpoints. |
| **C. Virtual Per-Endpoint Queues + AIMD Concurrency + Circuit Breakers + Tiered Timing Wheels** | Zero cross-tenant HoL blocking; scales cleanly to 1M+ endpoints on fixed infrastructure; automatically throttles sick receivers. | Requires sharded virtual queue coordinator and careful memory/backpressure tuning. | **Chosen Approach** (Stripe / Svix / Convoy pattern). |

#### Concrete Mechanics
1. **Virtual Per-Endpoint Queues + Fair Scheduling:**
   - Partition the 1M `endpoint_id`s across `K` Dispatcher Shards via consistent hashing (`hash(endpoint_id) % K`).
   - Within each shard, every active endpoint has its own logical **Virtual Queue** (`vq:{endpoint_id}` backed by sharded RocksDB/FoundationDB or Redis Cluster) and a compact ready-set of non-empty endpoints.
   - Workers pull from the ready-set using **Deficit Round Robin (DRR) / Weighted Fair Queueing** across endpoints (with separate priority rings: `Live > Retry > Replay`). If Tenant A has 500,000 queued webhooks, Tenant B's single webhook still gets dispatched on the very next scheduler tick (`< 10ms`).
2. **Adaptive Concurrency Control (AIMD per Endpoint):**
   - Never blast an endpoint with unbounded concurrency. Maintain a dynamic per-endpoint `concurrency_limit` (bounded `[1, max_concurrency]`, e.g., `[1, 50]`) enforced by a lightweight in-flight counter:
     - **Additive Increase:** Every `N` consecutive fast `2xx` responses (`latency < 500ms`), increment `limit += 1`.
     - **Multiplicative Decrease:** On `429 Too Many Requests`, `5xx`, timeout (`> 10s`), or latency spike (`p95 > 3s`), immediately slash `limit = max(1, limit / 2)`.
   - Result: A hanging 30s endpoint automatically shrinks to **1 in-flight probe**, bounding its socket footprint to virtually zero!
3. **Per-Endpoint Circuit Breaker:**
   - Track a sliding 60-second failure window per `endpoint_id`. If failure rate exceeds **90%** over at least 50 attempts (or 20 consecutive network timeouts), trip the breaker to `OPEN` for a cooldown (e.g., 60s -> 5m -> 15m).
   - While `OPEN`, new events bypass HTTP dispatch entirely and move straight into the **Retry Delay Queue**—saving 100% of dispatcher sockets and egress CPU. After cooldown, enter `HALF_OPEN` and allow **one canary request**; if `2xx`, gradually ramp via AIMD (`CLOSED`).
4. **Tiered Retry Delay Queues & Hierarchical Timing Wheels:**
   - Failed deliveries are never slept in memory. Instead, route them to **Tiered Delay Queues** (or a durable **Hierarchical Timing Wheel**):
     - Tier 1 (`5s`), Tier 2 (`30s`), Tier 3 (`2m`), Tier 4 (`10m`), Tier 5 (`1h`), Tier 6 (`6h`), Tier 7 (`24h`)—capped at 72h total (~10 attempts).
   - Always apply **Full Jitter** (`delay = random(base * 0.5, base * 1.5)`) and honor HTTP `Retry-After` headers (clamped to policy max) so a recovering customer endpoint isn't hammered by synchronized spikes.

```text
[Router] ---> Demux by endpoint_id ---> [Sharded Virtual Queues]
                                         |-- vq:ep_healthy (DRR)
                                         |-- vq:ep_slow_A  (AIMD=1)
                                         +-- vq:ep_dead_C  (CB=OPEN)
                                                    |
               +------------------------------------+
               | Fair Scheduler (Live > Retry > Replay)
               v
      [Dispatcher Worker] --(CB=OPEN?)--> Skip HTTP! Direct to Retry
               | (CB=CLOSED/HALF_OPEN & in_flight < AIMD_limit)
               v
       [Egress Proxy] --(Timeout/5xx/429)--> AIMD /= 2
               |                                |
               | 2xx (AIMD += 1)                v
               v                     [Tiered Retry Timing Wheel]
      [ClickHouse Logs]               5s -> 30s -> 2m -> 10m -> 1h -> 24h
                                      (+ Full Jitter / Retry-After)
                                                |
                                  (Exhausted)   |   (Timer Fires)
                                       v        +---> Re-enqueue to vq
                                  [DLQ Store]
```

---

### Deep Dive 3: Zero-Trust Outbound Security (SSRF, DNS Rebinding & HMAC Rotation)

#### The Bottleneck & Failure Scenario
Letting arbitrary external users supply URLs that your backend fetches is a textbook **Critical (CVSS 9.8) SSRF vulnerability**. Attackers routinely try:
- Cloud metadata theft: `http://169.254.169.254/latest/meta-data/iam/security-credentials/`
- Internal service probing: `http://10.0.12.4:6379/`, `http://[::ffff:127.0.0.1]:8080/`
- HTTP Redirect bypass: Register `https://evil.com/ok` -> returns `302 Location: http://169.254.169.254/...`
- **DNS Rebinding (TOCTOU Attack):** Control Plane validates `rebind.evil.com` -> DNS returns public IP `93.184.216.34` with `TTL=0`. Milliseconds later, the HTTP client resolves `rebind.evil.com` again to connect -> attacker's authoritative DNS now returns `10.0.0.15` (internal DB)!

Simultaneously, customer receivers must prove payloads genuinely came from us, block replay attacks, and rotate leaked signing secrets **with zero dropped webhooks**.

#### Trade-Off Matrix (Outbound Egress Security)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. App-Level URL Regex / Pre-Flight DNS Check** | Easy to add to existing HTTP client. | Completely defeated by DNS rebinding, IPv6-mapped IPv4, octal/hex IP encodings, and `302` redirects. | Insecure; never ship. |
| **B. Direct Dispatcher Egress w/ Custom Dialer Only** | Fixes DNS rebinding at app layer. | A single library bug or proxy misconfig still exposes the Dispatcher's internal VPC routes and IAM metadata. | Defense-in-depth layer, insufficient alone. |
| **C. Isolated Untrusted Egress Proxy Tier (Smokescreen) + Atomic DNS-Pinning Dialer + No Redirects** | Dual-layer defense: network-level isolation (zero routes to internal CIDRs) + atomic DNS pinning eliminates TOCTOU and redirects. | Adds ~1–2ms extra internal hop and separate proxy fleet to operate. | **Chosen Approach** (Stripe / GitHub / AWS gold standard). |

#### Concrete Mechanics
1. **Network-Isolated Egress Proxy Tier:**
   - Dispatchers never have direct internet egress. They send requests over mTLS to a dedicated **Egress Proxy Fleet** (e.g., Envoy / Go Smokescreen) deployed in a **quarantined DMZ VPC/subnet** with **zero VPC peering**, IMDSv2 disabled/blocked, and strict egress security groups/eBPF rules blocking RFC1918 (`10/8`, `172.16/12`, `192.168/16`), loopback (`127/8`, `::1`), link-local (`169.254/16`, `fe80::/10`), CGNAT (`100.64/10`), and multicast/reserved IPv4/IPv6 ranges.
2. **Atomic DNS Resolution + IP Pinning (Kills DNS Rebinding):**
   - Inside the proxy's custom `DialContext`, resolve DNS **once**, validate **all** returned A/AAAA records (including unwrapping IPv4-mapped IPv6 `::ffff:x.x.x.x`) against the deny-list, and open the TCP socket **directly to the validated IP** while setting the TLS SNI `ServerName` and HTTP `Host` header to the original hostname.
   - **Disable HTTP redirects (`301/302/307/308`) completely:** Treat `3xx` as a permanent delivery error (customers must update their registered endpoint URL). Enforce HTTPS (TLS 1.2+) with verified public CA chains and strict response body cap (read max 1 KB, discard rest to prevent memory-exhaustion attacks from malicious 10 GB responses).
3. **Zero-Downtime Dual-Secret HMAC-SHA256 Signing & Anti-Replay:**
   - **Signed Payload Format:** `signed_content = "{unix_timestamp}.{raw_utf8_body}"` (binding timestamp inside the MAC prevents attackers from tampering with the timestamp header).
   - **Dual-Secret Rotation Lifecycle:**
     1. Tenant triggers `:rotate` with a 24-hour grace period. Control Plane creates `secret_new (ACTIVE)` and marks `secret_old (RETIRING, expires_at = NOW + 24h)`.
     2. Dispatcher signs every outbound webhook with **both** secrets and emits:
        `X-Webhook-Signature: t=1797871200,v1=<HMAC(new)>,v1=<HMAC(old)>`.
     3. Tenant deploys `secret_new` across their fleet at their own pace (zero downtime—old pods verify `HMAC(old)`, new pods verify `HMAC(new)`).
     4. After 24h (or manual revoke), `secret_old` transitions to `REVOKED` and disappears from headers.
   - **Receiver Anti-Replay:** Customer SDK checks `abs(now - t) <= 300s` (rejecting captured replays) and uses constant-time `hmac.compare_digest` against each `v1` signature.

```text
[Dispatcher]                                     [Customer Webhook Server]
  | 1. Fetch active + retiring DEK secrets                 ^
  | 2. Sign "{t}.{body}" w/ BOTH keys                      |
  |    Header: t=...,v1=sig_new,v1=sig_old                 | 5. TLS 1.2+
  |                                                        |    to PINNED IP
  v (mTLS across VPC boundary)                             |    (No 3xx!)
+-------------------------------------------------------+  |
| Quarantined Egress Proxy VPC (No internal routes!)    |  |
|  3. Resolve DNS ONCE -> validate IP not in RFC1918 /  |  |
|     169.254.169.254 / loopback / IPv6-mapped ranges   |  |
|  4. Dial pinned IP directly (kills DNS rebinding) ----+--+
+-------------------------------------------------------+
```

---

### Deep Dive 4: Event Ordering vs. Throughput & At-Least-Once Semantics

#### The Bottleneck & Failure Scenario
Enterprise customers frequently demand: *"Give me strict FIFO ordering, 100K webhooks/sec, and guaranteed exactly-once delivery."* In distributed systems over public HTTP, those three collide head-on:
1. **The Exactly-Once Myth over HTTP:** If the customer processes `invoice.paid`, commits to their DB, and their load balancer drops the TCP connection right before returning `200 OK`, our Dispatcher **must** retry. Thus, **at-least-once** is the strongest truthful network guarantee.
2. **The FIFO-vs-Throughput Cliff:** If an endpoint demands strict FIFO across *all* events (`concurrency = 1`), throughput collapses to `1 / avg_RTT` (e.g., 5 RPS at 200ms RTT!), and one failing event freezes the entire customer integration for 72 hours.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Endpoint-Wide Strict FIFO** | Trivial ordering guarantee. | Capped at ~5–20 RPS; single poison event blocks entire tenant. | Low-volume legacy ERP connectors only. |
| **B. Pure Unordered Delivery** | Maximum throughput; zero retry HoL blocking. | `order.cancelled` can arrive before `order.created` during retries or multi-partition bursts. | **Chosen Default Mode** (paired with version fencing). |
| **C. Opt-In Entity-Keyed FIFO (`partition_key`) + Monotonic Version Fencing** | Preserves high throughput across distinct entities (`order_1` vs `order_2`) while ordering mutations on the *same* entity. | Slightly higher queue state tracking (per-key in-flight lock); needs clear policy when a key hits DLQ. | **Chosen Enterprise Opt-In Mode**. |

#### Concrete Mechanics
1. **Default High-Throughput Mode + Version Fencing (Recommended Pattern):**
   - Every event carries a globally unique `event_id` (UUIDv7) and a producer-stamped monotonic `aggregate_version` (e.g., `order_v14`).
   - Guide customers (and bake into official Webhook SDKs) to use **idempotent upsert with version fencing**:
     `UPDATE orders SET status = $new, version = $v WHERE id = $id AND version < $v`.
   - Even if `order.paid (v2)` arrives before `order.created (v1)` or is delivered twice, the consumer converges to the exact right state at full parallel throughput.
   - For ultra-sensitive or large payloads, support **Thin Events (Claim-Check)**: deliver `{event_id, type, resource_id}` and let the receiver `GET /v1/orders/{id}` for the latest authoritative state.
2. **Opt-In Keyed FIFO Mode (`ordering_mode = 'KEYED_FIFO'`):**
   - Events for an endpoint are sub-keyed by `(endpoint_id, partition_key)` (e.g., `order_id`).
   - The Dispatcher permits **at most 1 in-flight delivery per `partition_key`**, while still dispatching up to `AIMD_limit` distinct keys in parallel for that endpoint!
   - **DLQ Policy:** Tenants explicitly choose `SKIP_ON_DLQ` (default: after max retries, move failing event to DLQ and unblock subsequent events for that key) vs. `PAUSE_KEY_ON_DLQ` (freeze only that single key until operator resolves it).

---

### Deep Dive 5: DLQ, Self-Serve Replay API & High-Volume Delivery Observability

#### The Bottleneck & Failure Scenario
At **1.4M delivery attempts/sec** (including retries), logging every attempt generates **120+ billion rows/day**. Two operational nightmares emerge:
1. **Log Storage & Query Collapse:** Writing 1.4M rows/sec with 2 KB payloads into Postgres is impossible; yet tenants expect Stripe-grade debugging dashboards showing exact HTTP status codes, latencies, and response snippets within seconds of a failure.
2. **Replay Storms Killing Production:** A customer's firewall misconfiguration drops webhooks for 6 hours, accumulating **5 million events** in their DLQ. When they fix the firewall and click "Replay All," naively dumping 5M events back into the main Event Bus or live queue both **starves other tenants' live webhooks** and **DDoSes the customer's own recovering server**.

#### Trade-Off Matrix (Observability & Replay Storage)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Store Payloads + Attempts in OLTP Postgres** | Familiar SQL queries. | Explodes at >20K writes/sec; PB-scale storage cost; vacuum storms. | Early-stage startups. |
| **B. Raw Logs to S3 + Athena Batch Search** | Ultra-cheap storage. | Minutes of ingestion lag; terrible interactive debugging UX. | Cold compliance archive only. |
| **C. Pointer-Based Event Archive (Kafka + S3 Iceberg) + ClickHouse Attempt Logs + Paced Replay Lane** | Sub-second tenant dashboards; 5–10x storage savings via single payload copy; safe rate-limited self-serve replays. | Two storage systems to correlate by `event_id`. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Single-Copy Payload Architecture (Claim-Check):**
   - Canonical event payloads live **once** in Kafka (hot 72h) and are streamed continuously into **S3 Iceberg/Parquet** partitioned by `(tenant_id, topic, hour)` with a Bloom filter index on `event_id`.
   - Dispatchers batch delivery attempt telemetry into a dedicated Kafka topic (`telemetry.deliveries`), which **ClickHouse** ingests via Kafka Engine / vectorized micro-batches (10K rows/batch) at >2M rows/sec. Each ClickHouse row stores only ~200 B of metadata + `event_id` pointer + 1 KB truncated response body. When a user inspects a specific delivery in the UI, the API hydrates the payload on demand from Kafka/S3 by `event_id`.
2. **Bulkheaded, Rate-Limited Self-Serve Replay Engine:**
   - `POST /v1/endpoints/{id}/replays` supports three modes: **DLQ Drain**, **Time-Window Replay (`[t1, t2]`)**, and **Event-ID List**.
   - A dedicated **Replay Coordinator** checkpoints cursor progress in Postgres (`last_replayed_ts`, `events_enqueued`) so replay jobs survive worker crashes and can be paused/cancelled anytime.
   - Replay workers read matching events from `dlq_entries` or S3 Iceberg, re-run the endpoint's current filter AST (optional `respect_current_filter=true`), stamp `X-Delivery-Replay: true`, and inject them into the **Low-Priority Replay Ring** of the endpoint's Virtual Queue—governed by BOTH the user's `max_rate_rps` token bucket and the endpoint's live AIMD concurrency limiter.

```text
                    [Tenant clicks "Replay DLQ (50 RPS)"]
                                     |
                                     v
                         +-----------+-----------+
                         | Replay Coordinator    | (Checkpoints cursor
                         | (Postgres Job State)  |  in PG; pause/cancel)
                         +-----------+-----------+
                                     |
                    +----------------+----------------+
                    v (DLQ Drain)                     v (Time-Window)
          +---------+--------+              +---------+--------+
          | ScyllaDB DLQ     |              | S3 Iceberg 30d   |
          | (event_id ptrs)  |              | Event Archive    |
          +---------+--------+              +---------+--------+
                    +----------------+----------------+
                                     | (Token Bucket: max_rate_rps)
                                     v
                  [Virtual Queue: LOW-PRIORITY REPLAY LANE]
                  (Never starves Live or Retry lanes; still
                   respects AIMD + Circuit Breaker!)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Kafka Broker / AZ Outage** | Event ingestion stalls or loses uncommitted events. | Multi-AZ Kafka cluster (`RF=3`, `min.insync.replicas=2`, `acks=all`) ensures **RPO = 0** and automatic leader election in `< 10s` with zero ingest downtime. |
| **Virtual Queue Shard Crash** | In-flight retry pointers or queued tasks for `1/K` endpoints stall. | Each Virtual Queue shard runs on replicated state (FoundationDB / Raft-backed RocksDB or Redis Sentinel/Cluster across AZs). Unacked deliveries expire via visibility lease (`30s`) and re-dispatch safely (at-least-once). |
| **Egress Proxy Ephemeral Port Exhaustion** | `EADDRNOTAVAIL` errors drop outbound deliveries during traffic bursts. | Pool persistent HTTP/2 & HTTP/1.1 Keep-Alive connections per target origin; allocate a pool of **static egress NAT IPs** across AZs (64K ports × N IPs per destination) and reuse sockets cleanly. |
| **Malicious / Broken Customer Endpoint (10 GB Resp or Slowloris)** | Dispatcher/Proxy OOMs or holds sockets open forever. | Enforce strict `connect_timeout = 3s`, `header_timeout = 5s`, `total_timeout = 10s`, and hard **response body read cap of 1 KB** (immediately `close()` / reset stream beyond 1 KB). |
| **Control Plane DB Outage** | Routers/Dispatchers lose subscription filters or signing secrets. | Complete **Control Plane / Data Plane decoupling**: Routers and Dispatchers run 100% off last-known-good local RAM caches + S3 config snapshots; existing webhooks keep delivering at 99.99% even if Postgres is down for hours. |

### Resiliency & Multi-Tenant Safeguards
- **Strict Priority Bulkheads:** Maintain separate worker quotas and virtual queue rings for `Tier 0: Live Traffic` (80% reserved), `Tier 1: Scheduled Retries` (15%), and `Tier 2: Self-Serve Replays` (5%, bursts into idle capacity).
- **Automatic Endpoint Disabling ("Zombie Cleanup"):** If an endpoint returns 100% failures continuously for **7 consecutive days** (e.g., abandoned staging server), transition its status to `DISABLED_AUTO`, stop burning retry resources, email the tenant admin, and preserve failed pointers in the 14-day DLQ for one-click recovery.
- **Per-Tenant Ingest Quotas & Load Shedding:** Enforce distributed token buckets at the Event Ingest Gateway per `tenant_id` (with burst allowances) so a runaway producer loop in one tenant gets `429 Too Many Requests` instead of saturating Kafka brokers for everyone else.

### Observability & Security Operations
- **Golden SLIs / Alerts:**
  - *Ingest:* Ingest p99 latency (`< 20ms`), Kafka under-replicated partitions (`0`), ingest error rate.
  - *Delivery:* **End-to-end delivery lag** (`first_attempt_ts - ingested_ts` for healthy endpoints, p99 `< 500ms`), Virtual Queue depth per priority lane, global % of endpoints with `OPEN` circuit breakers, and Tiered Retry Wheel lag.
  - *Security (P0 Page):* Any **SSRF block hit** at the Egress Proxy (alert with `tenant_id` and target IP for abuse review), unexpected DNS lookup latency spikes, or KMS decryption failures.
- **Distributed Tracing:** Inject `X-Event-Id` and W3C `traceparent` from Event Ingest -> Kafka headers -> Router -> Virtual Queue -> Dispatcher -> Egress Proxy -> ClickHouse delivery logs so support engineers can trace a single webhook's entire journey in seconds.
- **Data Privacy & Encryption:** Encrypt all endpoint signing secrets and custom headers using envelope encryption (per-tenant KMS DEKs). For regulated tenants (PCI/HIPAA), support **payload field redaction** in ClickHouse/S3 archives or **Thin-Event-Only mode** so PII never leaves the primary transactional DB over webhooks.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Enterprise customers want to allowlist our static egress IPs in their corporate firewall—how does that work with an auto-scaling Egress Proxy fleet?**
> Separate the auto-scaling compute layer from the egress IP identity layer. Run the **Egress Proxy Fleet** behind a **fixed, pre-announced pool of Static NAT Gateway / Elastic IPs** (e.g., 16–32 dedicated egress IPs across 3 AZs, published via a JSON API and DNS record). Proxy pods scale horizontally from 50 to 500 behind those fixed IPs, and because connections are distributed across 16–32 source IPs with HTTP/2 connection pooling, we also eliminate single-IP ephemeral port exhaustion.

**Q2: How do you stop a malicious tenant from crafting a filter expression that causes ReDoS (Regular Expression Denial of Service) on your Router fleet?**
> **Never permit backtracking PCRE regexes** in content-based filters. Restrict the filter grammar to declarative, guaranteed linear-time (`O(n)`) primitives: exact match, `prefix`, `suffix`, `in`, numeric range, `exists`, and (if regex is required) strictly **RE2 / finite-automaton engines** that guarantee linear worst-case time with zero backtracking. Also enforce static limits at subscription creation time (max AST depth = 5, max predicates = 25, max payload size = 256 KB).

**Q3: A major enterprise customer's webhook receiver goes down for 4 hours, accumulating 10M events. When they come back online, how do you avoid DDoSing them during recovery?**
> Two mechanisms protect them automatically. First, when the circuit breaker transitions `OPEN -> HALF_OPEN`, it sends only a **single canary probe**; on `2xx`, the endpoint's **AIMD concurrency controller** starts at `limit = 1` and ramps linearly—backing off immediately if their p95 latency climbs or they emit `429 Retry-After`. Second, all accumulated retries live in the **Retry / DLQ lanes** with full jittered backoff (never released simultaneously in one cliff), and customers can explicitly cap `max_concurrency` or `max_rate_rps` on their Replay Job.

**Q4: How do you handle event schema evolution without breaking 1M external customer webhook parsers?**
> Borrow Stripe's **Pinned Endpoint API Version** model. Store `api_version` on every `webhook_endpoint` row and enforce backward-compatible evolution rules in a **Schema Registry** (additive fields only for minor updates). For breaking schema changes, either emit versioned event types (`v2.invoice.paid`) or run a lightweight deterministic **Version Transformer** inside the Dispatcher (or Router) that projects the canonical internal event into the endpoint's pinned `api_version` before signing and sending.

**Q5: What stops an attacker from registering `https://victim-startup.com/expensive-search` across 1,000 fake tenant accounts to use our 3.75M/s fleet as a DDoS cannon?**
> Enforce three anti-abuse defenses: (1) **Endpoint Ownership Challenge Handshake** upon registration (send a verification challenge token or require `2xx` echo of `challenge_id` before activating high-volume delivery, just like Slack/Salesforce); (2) **Global Per-Destination-Domain / Target-IP Rate Limits** inside the Egress Proxy (across *all* tenants combined) so no third-party host can be flooded; and (3) automatic suspension when a target returns sustained `404/405/410` (endpoint doesn't accept webhooks).

**Q6: How do you handle a full-region cloud outage (Active-Active Multi-Region) without losing scheduled retry timers or sending millions of duplicate webhooks?**
> Partition tenants/endpoints to a **Primary Home Region** (where their Virtual Queue shard and Timing Wheel live) while asynchronously replicating the **Durable Event Bus** (Kafka MirrorMaker 2 / Cluster Linking) and **Control Plane Postgres** to a hot Standby Region. During normal operation, only the Home Region dispatches (preventing active-active duplicate storms). On a confirmed Home Region outage, flip ownership of affected tenants to the Standby Region using the last replicated checkpoint offset—accepting a brief, bounded window of at-least-once replays (which consumer `event_id` idempotency safely absorbs) to guarantee **zero lost events**.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Core Split** | **500K avg / 1.5M peak EPS**, **1M+ endpoints**; split **Control Plane** (PG -> 1.5 GB RAM cache), **Event Bus** (Kafka 72h + S3 30d), **Dispatch Plane** (Virtual Queues), and **Isolated Egress Proxy**. |
| **Content-Based Routing** | Two-stage **In-Memory Compiled Rule Engine** (`(tenant, topic, type)` bucket + single-pass JSON EventRuler/Quamina DFA); chunked fan-out for >1K-subscriber whale topics. |
| **Noisy-Endpoint Isolation** | **Zero HoL blocking** via **Virtual Per-Endpoint Queues** (DRR fair scheduling) + per-endpoint **AIMD Adaptive Concurrency** + **Circuit Breaker** (`CLOSED/OPEN/HALF_OPEN`) + **Tiered Retry Timing Wheels** (exp backoff + full jitter + `Retry-After`). |
| **Zero-Trust Outbound Security** | **Quarantined Egress Proxy VPC** (zero internal routes) + **Atomic DNS-Pinning Dialer** (blocks RFC1918/169.254.169.254 & kills DNS rebinding) + **no 3xx redirects** + 1 KB response cap. |
| **Auth & Key Rotation** | **HMAC-SHA256** over `"{timestamp}.{raw_body}"` (`±5m` anti-replay window) with **Dual-Secret headers** (`v1=new,v1=old`) during rotation grace windows. |
| **Ordering & Semantics** | **At-least-once** delivery (`event_id` idempotency + `aggregate_version` fencing); default **unordered** for max throughput, opt-in **Entity-Keyed FIFO** (`concurrency=1` per `partition_key`, not per endpoint). |
| **DLQ, Replay & Logs** | **Single-copy payloads** in Kafka/S3 Iceberg; compact 200 B attempt logs in **ClickHouse**; **Bulkheaded Self-Serve Replay API** (DLQ/time-range) into low-priority queue lane w/ `max_rate_rps`. |
| **Day-2 Hardening** | Static NAT IP pools + HTTP/2 pooling, RE2/linear-time-only filters, endpoint ownership challenge handshake, auto-disable zombie endpoints after 7d of 100% failures. |
