# Design a Distributed Rate Limiter & API Gateway (with Priority/VIP Tiers & Multi-Region Sync)

> **Target Context:** Core Infrastructure (Apple, Intuit, Adobe, Salesforce, Google, Amazon, Netflix)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Rate Limiter & API Gateway sits at the global network edge in front of every backend microservice, authenticating requests, routing traffic, enforcing multi-dimensional usage quotas (per API key, tenant, IP, or route), and dynamically shedding load when origins degrade. Unlike a simple single-node Nginx throttle, a planetary-scale gateway processes **10M+ requests per second (RPS)** across dozens of Points of Presence (PoPs) and must distinguish a paying enterprise checkout from a distributed scraper botnet in under two milliseconds.

Three core architectural tensions make this system notoriously hard at scale:

1. **Global Quota Accuracy vs. Sub-2ms Edge Latency:** A user with a global quota of `1,000 req/min` can hit edge PoPs in US-East, EU-West, and AP-South simultaneously. Checking a centralized counter across oceans adds `80–180ms` RTT (shattering our latency budget); keeping fully isolated regional counters lets an attacker trivially bypass limits by `Nx` (where `N` is the number of regions).
2. **Distributed Atomicity vs. Redis Hot-Key Meltdown:** Naive `GET` + `INCR` checks suffer race conditions that allow bursts past the cap. Moving to atomic Redis Lua scripts fixes race conditions, yet a single viral API key or shared enterprise NAT IP sending `500K RPS` hashes to **one Redis shard**, saturating its single CPU core and spiking gateway p99 latency from `1ms` to `50ms+`.
3. **Static Per-Client Quotas vs. Dynamic Backend Collapse:** Static quotas fail in two opposite ways—they reject legitimate traffic when backends are idle, yet fail to stop a distributed botnet (1M unique IPs each staying *under* per-IP quotas) or a slow downstream database from triggering cascading timeouts and retry storms. True resiliency requires coupling per-client rate limiting with **priority-aware adaptive concurrency load shedding**.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Dimensional & Weighted Rate Limiting:** Enforce hierarchical rules keyed by any combination of `tenant_id`, `api_key`, `user_id`, `ip/asn`, `http_route`, and `priority_tier`, supporting weighted request costs (e.g., `1` unit for GET, `25` units for expensive GraphQL/AI queries).
2. **Priority / VIP Tiers & Adaptive Load Shedding:** Classify traffic into strict priority tiers (`P0: Auth/Checkout`, `P1: Enterprise/VIP`, `P2: Free Tier`, `P3: Anonymous/Batch`) so VIP and revenue-critical traffic survives DDoS floods or backend degradation while lower tiers receive `429 Too Many Requests`.
3. **Multi-Region Global Quota Enforcement:** Prevent clients from multiplying their global allowance by spreading traffic across geographically distributed regions without sacrificing edge latency.
4. **Standardized Client Feedback & Shadow Mode:** Return standard `429` responses with `Retry-After` (with jitter) and `RateLimit-Limit` / `RateLimit-Remaining` / `RateLimit-Reset` headers; support **Shadow (`dry_run`) Mode** to evaluate new rules safely before enforcement.
5. **Zero-Downtime Hot Rule Reloading & Failure Policies:** Propagate emergency DDoS or quota changes globally in `< 5 seconds` without dropping live connections, supporting per-rule `FAIL_OPEN` vs. `FAIL_CLOSED` policies.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput Scale** | **10M+ RPS** sustained global edge ingress; **25M–30M RPS** burst / DDoS absorption across 50 edge PoPs (10 core regions). |
| **Added Latency** | **`< 1ms` p50**, **`< 2ms` p99** added gateway + rate-limit overhead on the hot path (cross-region RTT strictly forbidden). |
| **Availability** | **99.999%** ("five nines") on the Edge Data Plane; **99.95%** on the Control Plane (Data Plane must operate indefinitely if Control Plane dies). |
| **Accuracy / Consistency** | Tunable per rule tier: **Strict (`< 1%` drift)** for Auth/Payments/OTP; **Bounded Eventual (`< 5%` drift)** for high-throughput API quotas. |
| **Rule Propagation** | **`< 5 seconds`** p99 global convergence from Control Plane commit to all edge gateway memory caches. |
| **Isolation & Security** | Zero noisy-neighbor blast radius; immune to random-key cardinality OOM attacks; never log raw API secrets/PII. |

### Out of Scope
- L3/L4 volumetric BGP/Anycast SYN-flood and UDP amplification scrubbing (handled upstream by Anycast network scrubbers / AWS Shield / Cloudflare Magic Transit).
- Offline ML training for bot fingerprinting or behavioral fraud scoring (the gateway consumes pre-computed risk-score headers/tokens).
- East-west internal service mesh mTLS routing (we focus on the North-South Edge API Gateway and Distributed Rate Limiter).

---

## 3. Back-of-the-Envelope Estimations

Assume a global platform at **Apple / Salesforce / Netflix / Amazon** scale: **10M RPS sustained** (`25M RPS` peak) across **10 regions (50 edge PoPs)**, serving **500M active `(rule_id, entity_key)` buckets** and **100K active rate-limit rules**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Global Edge Traffic** | 10M RPS avg across 50 PoPs (~200K/PoP avg; hot PoP 1.5M) | **10M avg / 25M peak RPS** |
| **Gateway Fleet Sizing** | Envoy/Rust proxy @ ~50K RPS/node + 2x headroom | **~400–500 gateway nodes** |
| **Added Latency Budget** | Parse/TLS (`0.3ms`) + L1 check (`0.05ms`) + PoP Redis (`1.0ms`) | **`< 2ms` p99 total** |
| **Naive Redis Load** | 10M RPS × 1 Redis call/req (single shard max ~100K ops/s) | **10M ops/s (UNVIABLE!)** |
| **Batched Redis Load** | Local quota batching / 50ms delta sync (~50x–100x reduction) | **~100K–200K ops/s global** |
| **Counter State RAM (GCRA)** | 500M active keys × 64 B (`TAT` int64 + key overhead) | **~32 GB global (~3.2 GB/reg)** |
| **Counter RAM (Window Log)** | 500M keys × 1,000 timestamps × 8 B (why Log fails!) | **~4 TB RAM (UNVIABLE!)** |
| **Rule Config Footprint** | 100K active rules × 500 B serialized Protobuf | **~50 MB** (fits in L1 RAM) |
| **Cross-Region Sync BW** | 1M hot global keys × 16 B delta every 200ms | **~80 MB/s (~640 Mbps)** |

### Architectural Implications
- **No Cross-Region Calls on the Hot Path:** With a **`< 2ms` p99** budget, any synchronous WAN call (`70–180ms` US-to-EU) instantly blows our SLO by 50x. All request decisions *must* resolve in local gateway RAM (`~50us`) or local-PoP Redis (`< 1.2ms`).
- **Local Quota Batching + GCRA Are Mandatory:** Calling Redis synchronously 10M times/sec requires 150+ primaries and still collapses on a single hot key. Combining **GCRA** (single 8-byte timestamp per key -> **32 GB** global state vs. **4 TB** for Sliding Window Log) with **local in-memory token leases** slashes Redis traffic by **50x–100x**.
- **Full Rule Set Lives in Every Gateway's RAM:** At only **50 MB**, the entire compiled rule table fits inside every gateway process via an immutable Radix/Trie + Hash structure, enabling zero-network rule matching and total survival during Control Plane outages.

---

## 4. Core Entities & Data Model

The system splits cleanly into **Control Plane metadata** (durable, strongly consistent, low write QPS) and **Data Plane runtime state** (ephemeral, lock-free/atomic, ultra-high QPS).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Rule Definitions, Tier Policies, Audit Logs** | **PostgreSQL (or CockroachDB)** | ACID rule versioning, RBAC audit trails, relational validation across tenants/plans, low write QPS (<100 TPS). |
| **Live Rule Distribution** | **xDS Config Relay (gRPC Stream) + Local Disk Snapshot** | Sub-5s push to 500+ edge nodes without hammering Postgres; local disk cache lets gateways cold-boot during Control Plane outage. |
| **Regional Quota State** | **Regional Redis Cluster (Memory-Only, No AOF)** | Sub-ms atomic Lua execution, predictable hash-slot sharding, native TTL eviction; durability isn't needed for ephemeral 1s–1m windows. |
| **Hot-Path Lease & CoDel State** | **Gateway In-Process RAM (Rust/C++ DashMap / Atomics)** | Sub-50us lock-free reads/CAS updates; absorbs hot keys and Redis blips without network hops. |

### Concrete Schema & Runtime State Outline

```sql
-- Control Plane: Rate Limit Rules (PostgreSQL)
CREATE TABLE rate_limit_rules (
  rule_id           UUID        PRIMARY KEY,
  tenant_id         UUID,                    -- NULL for global/IP rules
  priority_tier     SMALLINT    NOT NULL,    -- 0=P0_CRIT, 1=VIP, 2=FREE, 3=ANON
  match_route       VARCHAR(256) NOT NULL,   -- e.g., "POST /v1/checkout/*"
  key_dimensions    TEXT[]      NOT NULL,    -- e.g., ["tenant_id", "api_key"]
  algorithm         VARCHAR(16) NOT NULL,    -- GCRA | SLIDING_COUNTER
  limit_amount      BIGINT      NOT NULL,    -- Max units per window
  window_sec        INT         NOT NULL,    -- e.g., 1, 60, 3600
  burst_capacity    BIGINT      NOT NULL,    -- Max instantaneous burst
  consistency_mode  VARCHAR(20) NOT NULL,    -- STRICT | BOUNDED_EVENTUAL
  fail_mode         VARCHAR(24) NOT NULL,    -- FAIL_CLOSED | FAIL_OPEN_LOCAL
  dry_run           BOOLEAN     DEFAULT FALSE,
  version           BIGINT      NOT NULL DEFAULT 1,
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

```text
Data Plane Runtime State Layouts (Ultra-Compact Memory Footprint)
------------------------------------------------------------------------------
1. Regional Redis Key (GCRA — Single 8-byte Int64 per key!):
   Key:   "rl:{rule_id}:{hmac_entity_key}"   TTL: window_sec + burst_sec
   Value: tat_micros (e.g., 1797873012450000)  [8 bytes!]

2. Regional Redis Key (Multi-Region CRDT G-Counter per window bucket):
   Key:   "crdt:{rule_id}:{hmac_key}:{win_ts}"  TTL: 2 * window_sec
   Hash:  { "us-east": 420, "eu-west": 310, "ap-south": 95 }
   Total: SUM(values) = 825  (Merge rule: HSET r = MAX(local[r], remote[r]))

3. Gateway Local RAM Entry (Hot-Key Lease Cache):
   Struct: { local_tokens: AtomicI64, lease_exp_ms: u64,
             ewma_rps: f32, pending_delta: AtomicI64 }  [32 bytes!]
```

> **Security Note:** Never store raw `api_key`, session tokens, or raw IPv6 addresses as Redis keys or metric labels—always hash entity identifiers with a rotating keyed **HMAC-SHA256** truncated to 128 bits to protect PII and keep Redis key lengths uniform.

---

## 5. API & System Interface Contract

### 1. Edge Gateway Client Response (Standardized Throttling Contract)
When a request exceeds its quota or is shed under load, the gateway terminates early at the edge—never forwarding to origin backends:
```http
HTTP/1.1 429 Too Many Requests
Retry-After: 4
RateLimit-Limit: 1000
RateLimit-Remaining: 0
RateLimit-Reset: 4
X-RateLimit-Policy: 1000;w=60;tier=FREE
X-Shed-Reason: QUOTA_EXCEEDED
```
*(For `Retry-After`, add randomized jitter—e.g. `base_wait * uniform(1.0, 1.25)`—so 50,000 throttled SDK clients do not retry at the exact same millisecond.)*

### 2. Internal Rate-Limit Check RPC (Gateway -> Local/Sidecar Evaluator, gRPC)
```protobuf
message RateLimitRequest {
  string domain = 1;                  // e.g., "public-api"
  repeated Descriptor descriptors = 2;// [(tenant, acme), (route, /v1/pay)]
  uint32 hits_addend = 3;             // Weighted cost (default 1; GraphQL=25)
  PriorityTier priority = 4;          // P0_CRITICAL .. P3_ANONYMOUS
}

message RateLimitResponse {
  enum Code { OK = 0; OVER_LIMIT = 1; SHED_ADAPTIVE = 2; }
  Code overall_code = 1;
  uint64 remaining = 2;
  uint32 retry_after_ms = 3;
  bool shadow_would_limit = 4;        // True if dry_run rule tripped
}
```

### 3. Control Plane Rule Upsert (Idempotent Admin API)
```http
PUT /v1/control/rules/{rule_id}
Idempotency-Key: rule_upd_checkout_v14
If-Match: "v13"
Authorization: Bearer <RBAC_ADMIN_JWT>
```
**Request:**
```json
{
  "match_route": "POST /v1/auth/login",
  "key_dimensions": ["ip_subnet_24", "username_hash"],
  "priority_tier": 0,
  "algorithm": "GCRA",
  "limit_amount": 10,
  "window_sec": 60,
  "burst_capacity": 3,
  "consistency_mode": "STRICT",
  "fail_mode": "FAIL_CLOSED",
  "dry_run": false
}
```
*Control Plane validates syntax, computes SHA-256 snapshot version, writes PostgreSQL + audit log atomically, and pushes an incremental **xDS delta** to all regional config relays.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture separates a globally distributed, five-nines **Edge Data Plane** from a strongly consistent **Rule Control Plane**, connected by asynchronous streaming config relays and a cross-region quota sync mesh.

```text
                        [Global Clients / SDKs]
                                   |
                         (Anycast DNS / L4 LB)
                                   v
+----------------------------------------------------------------------------+
| EDGE PoP / REGION A (US-East)    [Repeats across 50 PoPs / 10 Regions]     |
|                                                                            |
|  +----------------------------------------------------------------------+  |
|  | Edge API Gateway Fleet (Envoy / Rust Proxy — 10+ Nodes per PoP)      |  |
|  |  1. Auth & Priority Classifier (P0..P3) + Cost Estimator             |  |
|  |  2. Local Compiled Rule Cache (Radix/Trie, Atomic RCU Swap)          |  |
|  |  3. L1 Local Quota Lease Cache + Adaptive Concurrency / CoDel        |  |
|  +---------------+-----------------------------------+------------------+  |
|                  | (Refill / Strict Lua: <1.2ms)     | (Allowed Reqs)      |
|                  v                                   v                     |
|  +-------------------------------+         +----------------------------+  |
|  | Regional Redis Cluster        |         | Upstream Microservices     |  |
|  | (GCRA Lua + CRDT G-Counters)  |         | (Auth, Checkout, Catalog)  |  |
|  +---------------+---------------+         +----------------------------+  |
+------------------|---------------------------------------------------------+
                   | (Async Delta Gossip / Quota Leases: 200ms)
                   v
    +--------------+----------------+        +-------------------------------+
    | Cross-Region Quota Sync Mesh  |<------>| REGION B (EU-West) / C (AP)   |
    | (CRDT G-Counters + Borrowing) |        | (Regional Redis + Gateways)   |
    +-------------------------------+        +---------------+---------------+
                                                             ^
    +-------------------------------+                        | (gRPC xDS
    | Control Plane (Rules & RBAC)  |---[Regional xDS Relay]-+  Hot Push
    | Postgres + Validator + Audit  |                           < 5s)
    +-------------------------------+
```

### Hot Data Path Walkthrough (`< 2ms` p99)
1. **Ingress & Classification:** A request hits the nearest Edge PoP via Anycast. The gateway terminates TLS, validates JWT/API key locally (cached JWKS public keys), extracts dimensions `(tenant_id, api_key, route, ip)`, assigns priority (`P0..P3`), and computes weighted `cost` (default `1`).
2. **Local Rule Match:** The gateway matches applicable rules from its in-process compiled Radix/Trie cache (`~15us`, zero locks).
3. **Adaptive Concurrency Pre-Check:** Before spending quota, the gateway checks its per-upstream **Adaptive Concurrency / CoDel** limiter. If the target backend is melting and this is a `P3` anonymous request, it immediately sheds with `429 Retry-After` (`~10us`).
4. **Two-Tier Rate-Limit Evaluation:**
   - If the rule is `BOUNDED_EVENTUAL` (high-QPS API): decrement `local_tokens` via lock-free atomic CAS in gateway RAM (`~20us`). Trigger an async background batch refill from regional Redis when local lease drops below 20% watermark.
   - If the rule is `STRICT` (e.g., login brute-force, OTP): execute an atomic **GCRA Lua script** against the local-PoP Redis Cluster (`~0.8–1.2ms` p99).
5. **Shadow / Enforcement & Telemetry:** If `dry_run=true`, increment `would_limit` metrics and forward; otherwise reject over-limit traffic with `429` + jittered `Retry-After` headers, or proxy allowed traffic to upstream while recording upstream RTT to feed the Adaptive Concurrency loop.

### Control Plane Hot Reload Walkthrough (`< 5s` Global)
1. An SRE or automated DDoS mitigation service updates a rule via `PUT /v1/control/rules/{id}` (e.g., throttling a scraped endpoint).
2. The Control Plane validates syntax (rejecting catastrophic regexes), commits a new monotonic `config_version` to PostgreSQL, and publishes a signed Protobuf delta to **Regional xDS Relays**.
3. Regional relays fan out the delta over persistent gRPC streams to all 500+ gateway nodes. Each node compiles the new rule tree off the hot path, writes a local disk backup, and executes an **atomic RCU pointer swap** with zero dropped connections.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles steady single-region traffic smoothly. At **10M+ RPS** across continents, five deep engineering walls appear—from algorithm boundary spikes and Redis hot-key meltdowns to cross-ocean quota bypass and cascading origin collapse.

---

### Deep Dive 1: Rate-Limiting Algorithms Deep Comparison (Why GCRA & Sliding Window Counter Win)

#### The Bottleneck & Failure Scenario
Choosing the wrong algorithm either lets attackers slip **2x traffic spikes** through window edges, burns **terabytes of Redis RAM**, or unfairly penalizes legitimate bursty API clients.

#### Trade-Off Matrix
| Algorithm | Memory / Key | Burst Handling | Boundary Accuracy | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **1. Fixed Window Counter** | O(1) — 8 B | Allows **2x boundary spike** at window edge | Poor (up to 100% burst leak) | Coarse daily billing quotas only. |
| **2. Sliding Window Log** | **O(N)** — 8 B × N reqs | Exact rolling window | 100% exact | Never at scale (4 TB RAM blowup!). |
| **3. Leaky Bucket (Queue)** | O(1) — 16 B (or queue) | Smooths egress; drops bursts | Strict constant outflow | Shaping traffic into fragile legacy PSPs/DBs. |
| **4. Token Bucket** | O(1) — 16 B (`tokens`, `ts`) | Controlled burst up to `cap` | Good (continuous refill) | General APIs needing burst tolerance. |
| **5. Sliding Window Counter** | O(1) — 16 B (`prev`, `curr`) | Smooths boundary spikes | ~99.997% accurate (0.003% err) | High-volume multi-region CRDT counters. |
| **6. GCRA (Generic Cell Rate)** | **O(1) — 8 B (`TAT` only!)** | Exact burst via tolerance `tau` | **100% exact**, zero drift | **Chosen Primary** for Redis Lua & Edge. |

#### Concrete Mechanics
1. **Why Fixed Window Fails (The Boundary-Spike Flaw):** Suppose the limit is `100 req/min`. A client sends `100` requests at `00:59.9` and another `100` requests at `01:00.1`. Both fixed windows see `100 <= 100`, yet the backend just absorbed **200 requests in 200ms** (2x the limit!).
2. **Why Sliding Window Log Blows Up:** Storing a Redis Sorted Set (`ZADD` timestamp + `ZREMRANGEBYSCORE`) gives exact accuracy, but an enterprise key doing `10K req/min` stores `10,000` timestamps (`~160 KB` with ZSET overhead). Across millions of keys, Redis runs out of RAM and `ZREMRANGEBYSCORE` O(log N + M) stalls the single-threaded event loop.
3. **Why GCRA (Generic Cell Rate Algorithm) Wins for Per-Key Enforcement:** Originating in ATM telecom networks (used by Stripe, Envoy, and Cloudflare), GCRA is mathematically equivalent to a Token Bucket / Virtual Leaky Bucket, yet stores **only a single 8-byte timestamp: `TAT` (Theoretical Arrival Time)**—when the next request *should* arrive under a steady rate:
   - Emission interval per unit: `T = window / limit` (e.g., `60s / 60 = 1s`).
   - Burst tolerance: `tau = T * burst_capacity` (e.g., `1s * 5 = 5s`).
   - On arrival at `now` with weight `cost`:
     - `increment = cost * T`
     - `new_tat = max(now, tat) + increment`
     - `allow_at = new_tat - tau`
     - If `now >= allow_at`: **ALLOW**, persist `tat = new_tat`, `remaining = floor((now + tau - new_tat) / T)`.
     - Else: **REJECT (`429`)**, `retry_after = allow_at - now`.
4. **Why Sliding Window Counter Pairs with CRDT Sync:** For multi-region aggregated counters where monotonic `INCRBY` is needed (CRDTs can't easily merge GCRA timestamps across regions), **Sliding Window Counter** computes `est = prev_count * (1 - elapsed_frac) + curr_count` using just two monotonic buckets—O(1) memory, CRDT-mergeable, and eliminates the 2x boundary spike!

```text
Fixed Window 2x Spike Flaw vs. GCRA Single-Timestamp Precision
------------------------------------------------------------------------------
Fixed Window (Limit = 100/min):
  [00:00 ......... 00:59.9] | [01:00.1 ......... 01:59]
                   ^^^^^^^     ^^^^^^^
                   100 req  +  100 req = 200 req in 0.2s! (2x spike leak!)

GCRA (Rate = 1/s => T = 1s, Burst = 5 => tau = 5s):
  State: ONLY ONE int64 -> TAT (Theoretical Arrival Time)
  now=10.0s, TAT=10.0s -> 5 burst reqs advance TAT to 15.0s (now >= TAT-5s OK)
  6th req at now=10.0s -> new_tat=16.0s -> allow_at=11.0s > now -> 429!
                          Exact Retry-After = 1.0s (Zero clock drift, 8 Bytes)
```

---

### Deep Dive 2: Distributed Atomicity & Eliminating Redis Hot Keys

#### The Bottleneck & Failure Scenario
Two deadly problems hit Redis at 10M RPS:
1. **TOCTOU Race Conditions:** If 50 gateway nodes run `GET key` -> check `< limit` -> `INCR key` separately, all 50 read `99` simultaneously and allow `50` requests past a `100` limit.
2. **Redis Hot-Key Meltdown:** Redis Cluster shards keys by `CRC16(key) % 16384`. Suppose a flagship enterprise tenant (e.g., Salesforce integration or a viral Apple launch endpoint) sends **500,000 RPS** under a single `tenant_id` key. Every single request hashes to **one Redis primary node**, whose single-threaded event loop caps out at `~80K–120K ops/sec`. That shard hits 100% CPU, queues pile up, and p99 latency skyrockets from `1ms` to `50ms+`—taking down every *other* unrelated tenant sharing that same shard!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Naive `GET` + `INCR`** | Simple client code. | Broken under concurrency (TOCTOU race); 2 network RTTs; melts on hot keys. | Never in production. |
| **B. Atomic Redis Lua (`EVALSHA`) per Request** | Strictly atomic; 1 RTT (`~1ms`); zero race conditions. | Still melts a single Redis shard if one key exceeds ~100K RPS; 10M RPS needs huge Redis fleet. | **Strict low/medium-RPS rules** (Auth, OTP, Payments). |
| **C. Local In-Memory Quota Batching + Async Delta Sync** | **50x–100x fewer Redis ops**; `< 50us` hot path; completely eliminates hot-key shard meltdown. | Slight bounded over-admission (`~1–5%`) during burst transitions; more gateway state. | **High-QPS API quotas** & hot keys. |
| **D. Hybrid Two-Tier (Strict Lua + Adaptive Local Batching)** | Exact security for Auth/Billing + massive scale & hot-key immunity for APIs. | Dual code paths governed cleanly by rule's `consistency_mode`. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Strict Tier (`EVALSHA` Atomic GCRA Lua Script):** Pre-load the GCRA Lua script into Redis so gateways send only a 40-byte SHA hash + `(key, cost, T, tau)`. Because Redis executes Lua atomically on its single thread, read-compute-write happens with zero interleaving and reads Redis's own `TIME` command (eliminating gateway clock skew!):

```text
-- Atomic Redis GCRA Lua (Single RTT, 8-Byte TAT State, Zero Clock Skew)
local t = redis.call("TIME")
local now = tonumber(t[1]) * 1000000 + tonumber(t[2])     -- Redis time (us)
local tat = tonumber(redis.call("GET", KEYS[1])) or now
local cost_inc = tonumber(ARGV[1]) * tonumber(ARGV[2])    -- cost * T
local tau = tonumber(ARGV[3])                             -- burst tolerance
local new_tat = math.max(now, tat) + cost_inc
local allow_at = new_tat - tau
if now < allow_at then
  return {0, 0, allow_at - now}                           -- 429 + retry_us
end
local ttl_us = new_tat - now
redis.call("SET", KEYS[1], new_tat, "PX", math.ceil(ttl_us / 1000) + 1000)
local rem = math.floor((now + tau - new_tat) / tonumber(ARGV[2]))
return {1, rem, 0}                                        -- OK + remaining
```

2. **High-Throughput Tier (Dynamic Local Token Leasing + Async Delta Flush):**
   - Instead of asking Redis for `1` token per request, Gateway Node `i` requests a **batch lease** of `B` tokens (e.g., `B = 100`) valid for `lease_ttl = 100ms` via one atomic Lua call.
   - **Adaptive Batch Sizing:** Don't use a fixed `B` (a fixed `B=100` breaks a `10 req/min` rule!). Compute `B` dynamically per key on each gateway:
     `B = clamp(ceil(local_ewma_rps * 0.05), 1, max(1, remaining_global / active_nodes))`
     - Cold key (`2 RPS`): `B = 1` (behaves strictly!).
     - Hot key (`500K RPS` across 100 gateways = `5K RPS/node`): `B = 250` tokens per 50ms -> Redis load drops from `500,000 ops/sec` to just **`2,000 ops/sec`**!
   - **Pre-Fetch Watermark:** When `local_tokens` drops below `20%` of `B`, an async background fiber refills the lease before it hits zero—so 99%+ of requests never wait on network I/O (`< 50us`!).
   - **Zero-Token Negative Caching (DDoS Shield):** Once Redis reports `remaining = 0` with `retry_after = 4s`, the gateway caches a **negative lease (`DENY_UNTIL = now + 4s`)** in local RAM. The next 499,999 abusive requests are rejected locally in `15us` with **zero Redis calls**!

```text
Gateway Node RAM (Hot Path: <50us)        Regional Redis Shard (Async/Refill)
------------------------------------------------------------------------------
Req arrives (key K, cost 1)
   |
   +--> [Check Negative Cache?] --(Blocked)--> 429 locally (0 Redis calls!)
   |
   +--> [Atomic CAS: local_tokens -= 1]
          |
          +--(>= 0)--> ALLOW immediately!
          |             (If tokens < 20% watermark -> Async Batch Refill)
          |
          +--(empty / STRICT rule)--> Sync EVALSHA GCRA Lua (batch B)
                                         |
                                         v
                                   [Redis Shard: Atomic TAT update]
                                         |
                              (Returns B tokens OR DENY + retry_after)
```

---

### Deep Dive 3: Multi-Region Global Quota Synchronization

#### The Bottleneck & Failure Scenario
An enterprise customer pays for **10,000 req/min globally**. Our gateway runs across **US-East, EU-West, and AP-South**.
- If each region enforces `10,000/min` independently, a globally distributed client (or attacker) blasts all 3 regions and extracts **30,000 req/min (3x bypass)**.
- If every EU-West request calls US-East Redis synchronously, every API call pays **`+90ms` cross-Atlantic RTT**, destroying our `< 2ms` SLO.
- If we statically split the quota `3,333` per region, a customer whose users are 95% in US-East gets unfairly `429`-throttled at `3,333/min` while EU and AP sit idle!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Central Global Redis / Spanner** | 100% strict global accuracy. | `80–180ms` WAN RTT on hot path; global blast radius on WAN cut. | Never for `< 2ms` edge APIs. |
| **B. Static Regional Partitioning (`L / N`)** | Zero cross-region traffic; `< 1ms`. | Wastes unused regional quota; unfairly throttles single-region users. | Coarse emergency fallback only. |
| **C. Sticky Home-Region Routing** | Strict accuracy if all traffic hits 1 home region. | Breaks for multi-region global apps; adds WAN latency for distant users. | Strict Auth / Billing writes only. |
| **D. Async CRDT G-Counters + Dynamic Quota Borrowing** | **`< 2ms` local latency**; adapts smoothly to 100% US or 50/50 US-EU splits; `< 2–5%` worst-case drift; survives WAN partitions. | Brief over-admission equal to `global_rps * sync_interval` during sudden simultaneous spikes. | **Chosen Approach** for Global API Quotas. |

#### Concrete Mechanics
We combine **State-Based CRDT G-Counters** (for fast, partition-tolerant global accounting) with **Dynamic Regional Quota Borrowing** (for tight tail accuracy near the limit):

1. **CRDT G-Counter Gossip (Fast Global Usage Visibility):**
   - For every active multi-region key & time window `W`, each region maintains a vector map `C = { us: u, eu: e, ap: a }`, where a region **only increments its own slot** (`us` only increments `C["us"]`).
   - Every `200ms` (or sooner if delta exceeds 5% of quota), each region's **Quota Sync Agent** batches dirty keys (compressed Protobuf) and gossips its own `(key, window, region_id, count)` over persistent gRPC streams to peer regions.
   - Peer regions merge via `C[peer] = MAX(C_local[peer], C_remote[peer])` using a Redis Lua script. Because `MAX` is **commutative, associative, and idempotent**, duplicate, delayed, or out-of-order WAN packets never corrupt counts!
   - Each region computes the global Sliding Window Counter estimate locally in `< 1ms`:
     `global_used = SUM(C_prev[r] * (1 - elapsed_frac) + C_curr[r] for all regions r)`.
2. **Dynamic Regional Quota Borrowing (For Tight Global Caps):**
   - What if a key is within **20% of its global cap** (danger zone where 200ms gossip lag could overshoot by 10%)?
   - A lightweight **Global Quota Coordinator** (or elected leader shard per tenant hash) dynamically partitions the *remaining* headroom across active regions proportional to their rolling EWMA demand (e.g., `US: 70%, EU: 25%, AP: 5%`).
   - If EU suddenly surges and drains its regional sub-lease, EU's Sync Agent asynchronously requests a **quota borrow** from US's unused reserve. During normal traffic (<80% utilization), zero coordination happens; near exhaustion, borrowing clamps cross-region overshoot to `< 2–3%` without ever blocking the request hot path!

```text
  [US-East Redis]             (200ms Compressed Delta)         [EU-West Redis]
  C = {us:6200, eu:2100}  ========(us: 6200)========>  C = {us:6200, eu:2400}
  (Local check: 8300/10K) <=======(eu: 2400)=========  (Local check: 8600/10K)
           \                                                    /
            \  (Near 80% Cap: Dynamic Borrow Rebalance)        /
             +--------> [Quota Coordinator / EWMA] <----------+
                        Reallocates idle headroom:
                        US: 70% -> 55%  |  EU: 25% -> 40%
```

---

### Deep Dive 4: Priority / VIP Tiers & Adaptive Concurrency Load Shedding

#### The Bottleneck & Failure Scenario
Rate limits protect against *known abusive callers*, not *backend physics*. Imagine two real-world incidents at Netflix or Amazon:
1. **Distributed Botnet DDoS:** 500,000 residential proxy IPs each send `2 RPS`—every single IP stays legally below the `10 RPS` per-IP rate limit, yet `1,000,000 RPS` slams the origin service and kills checkout for paying customers.
2. **Downstream DB Degradation:** A bad query plan makes the Inventory DB 5x slower. Requests queue up in gateway threads, exhaust connection pools, hit client timeouts, and trigger **retry storms** (metastable collapse) even though incoming RPS never increased!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Static Per-Client Rate Limits Only** | Simple, predictable per tenant. | Blind to backend latency spikes & distributed botnets; cannot prevent cascading collapse. | Baseline tenant billing only. |
| **B. Static Max Concurrency Limit per Upstream** | Caps in-flight load. | Always misconfigured: too low wastes hardware during healthy traffic; too high still crashes DB when latency doubles. | Legacy single-thread services. |
| **C. Little's Law Adaptive Concurrency (Vegas / Gradient2) + Priority CoDel Shedding** | Auto-tunes concurrency to live backend capacity; preserves P0/VIP checkout during DDoS & DB brownouts; stops bufferbloat. | Requires careful RTT baseline windowing & priority taxonomy discipline. | **Chosen Approach** (Netflix / Google / Amazon gold standard). |

#### Concrete Mechanics
1. **Little's Law & Adaptive Concurrency (`Gradient2` / `Vegas`):**
   - By Little's Law, an upstream service's sustainable in-flight concurrency is `L = λ × W` (throughput × service time). Once concurrency exceeds true capacity, requests sit in queues and `W` (latency) climbs sharply while throughput plateaus.
   - Every gateway node tracks each upstream cluster's **no-load baseline latency (`min_RTT`)** (slowly decayed over a 1–5 min window so legitimate code regressions don't freeze the limit) and **current smoothed latency (`curr_RTT`)**.
   - Every update interval (e.g., `100ms`), compute the **Gradient2** ratio:
     - `gradient = clamp(min_RTT / curr_RTT, 0.5, 1.0)`
     - `queue_allowance = sqrt(current_limit)` (small headroom to probe upward when healthy)
     - `new_limit = current_limit * gradient + queue_allowance` (clamped to `[min_limit, max_limit]`)
   - **Result:** When the DB slows down by 2x (`gradient = 0.5`), the gateway automatically halves in-flight concurrency within milliseconds—draining backend queues before thread pools or connections collapse!
2. **Priority-Based Shedding & CoDel (Controlled Delay):**
   - Instead of rejecting requests randomly when `in_flight` nears `concurrency_limit`, we slice the concurrency budget into **Priority Watermarks** (plus CoDel queue sojourn tracking—if requests wait `> 5ms` in the gateway queue for `100ms`, enter shedding mode):
     - **`P3` (Anonymous / Scrapers / Batch):** Shed starts at **`60%`** of `concurrency_limit`.
     - **`P2` (Free Logged-In Tier):** Shed starts at **`75%`** of `concurrency_limit`.
     - **`P1` (Paid Enterprise / VIP):** Shed starts at **`90%`** of `concurrency_limit`.
     - **`P0` (Checkout / Auth / Health):** Protected up to **`100%`** (never starved by lower tiers!).
   - **Probabilistic Early Drop (RED):** Between a tier's watermark and `100%`, shed probabilistically so traffic degrades smoothly rather than oscillating on/off.

```text
Adaptive Concurrency & Priority Load Shedding (Per Upstream Cluster)
------------------------------------------------------------------------------
 Upstream RTT Feedback ---> [Gradient2 Controller] ---> Dynamic Limit L
                             (min_RTT / curr_RTT)

 In-Flight Utilization (% of Dynamic Limit L):
 0%                 60%        75%        90%       100%
 |-------------------|----------|----------|---------|
 |  ALL TIERS OK     | Shed P3  | Shed P2  | Shed P1 | Hard Shed (P0 Only)
 |  (P0, P1, P2, P3) | (Anon)   | (Free)   | (VIP)   | (Checkout/Auth Saved!)
```

---

### Deep Dive 5: Fail-Open vs. Fail-Closed Policy Tiers & Zero-Downtime Hot Rule Reloading

#### The Bottleneck & Failure Scenario
Two Day-2 operational disasters break naive rate limiters:
1. **The Redis Outage Dilemma:** If regional Redis loses quorum for 30 seconds, failing closed blocks 100% of paying customers (a self-inflicted P0 outage). Failing open blindly on `/v1/auth/login` or `/v1/sms/send-otp` lets credential-stuffing bots drain SMS budgets and compromise accounts.
2. **Emergency DDoS Rule Push:** During an active scraping attack, security engineers need to ship a new rule to 500 global gateways in `< 5 seconds`. Restarting proxies drops millions of TLS/HTTP2 connections; pushing an untested rule or bad regex (`ReDoS`) can take down the entire global fleet simultaneously.

#### Trade-Off Matrix (Failure Behavior)
| Mode | Behavior When Redis Fails | Risk | Best Fit |
| :--- | :--- | :--- | :--- |
| **Global Fail-Open** | Allow all traffic blindly. | Origin meltdown or auth brute-force breach. | Never globally. |
| **Global Fail-Closed** | Reject all traffic with `503`/`429`. | Total self-inflicted company outage on Redis blip. | Never globally. |
| **Tiered Policy + Local Degraded Fallback** | Per-rule `FAIL_CLOSED` (strict local cap/deny) vs. `FAIL_OPEN_LOCAL` (local `limit/N` + Adaptive Concurrency). | Slightly higher operational config discipline. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Per-Rule Failure Tiers with Local Degraded Fallback:**
   - **Circuit Breaker on Regional Redis:** If Redis error rate exceeds `5%` or timeout exceeds `3ms` over 5 seconds, the gateway trips its Redis circuit breaker (stopping thread-pool blocking immediately!) and switches to **Degraded Mode**:
     - **`FAIL_CLOSED` (Auth, OTP, Card Payments):** Never fail open. Either deny outright (for ultra-sensitive abuse endpoints) or fall back to an ultra-conservative **local in-memory cap** (`max(1, global_limit / fleet_size)`).
     - **`FAIL_OPEN_LOCAL` (Core Revenue / Read APIs):** Do *not* blindly allow infinite traffic; degrade seamlessly to **local per-node GCRA buckets** (`global_limit / active_pop_nodes`) backed by the **Adaptive Concurrency Limiter**, keeping origin backends safe while serving 99%+ of legitimate users!
2. **Zero-Downtime Hot Rule Reloading (xDS + Atomic RCU + Shadow Canary):**
   - **Validation Gate:** The Control Plane rejects invalid schemas, enforces **RE2 linear-time regexes only** (zero backtracking `ReDoS` risk), and runs automated static conflict checks before incrementing `config_version`.
   - **Staged Canary & Shadow Mode:** New or tightened rules roll out first in `dry_run: true` (Shadow Mode) on a 1% canary PoP. Engineers inspect the `rate_limit_shadow_would_reject` dashboard to verify zero false positives on VIP enterprise tenants before flipping `dry_run: false` globally.
   - **Lock-Free Atomic RCU Swap:** Gateways receive signed Protobuf deltas via Regional xDS Relays, compile the new immutable Radix/Trie rule table on a background thread, persist a verified snapshot to local NVMe disk (so gateways can restart even if the Control Plane is dead!), and execute a single **atomic pointer swap (RCU)**—zero mutex stalls, zero dropped connections, `< 5s` global convergence.

```text
Zero-Downtime Hot Rule Reload Pipeline (< 5s Global Convergence)
------------------------------------------------------------------------------
[Rule Edit API] -> [RE2 & Conflict Validator] -> [Postgres + Audit Log]
                                                         |
                                            (Signed Protobuf Delta)
                                                         v
[1% Canary PoP (dry_run=true)] <--- [Regional xDS Relays (gRPC Stream)]
   | (Verify 0 VIP false 429s)                           |
   +--(Auto-Promote)--> [500+ Edge Gateways: Compile Off-Thread + Disk Cache]
                                                         |
                                          (Atomic RCU Pointer Swap: <1ms)
                                                         v
                                          [Live Hot Path: Zero Dropped Conns]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Regional Redis Shard Crash** | 1/N keys fail rate check; latency spikes to timeouts. | Redis Primary -> Multi-AZ Replica failover (`< 5s`); gateway circuit breaker (`3ms` timeout) immediately degrades to local per-node GCRA (`FAIL_OPEN_LOCAL` / `FAIL_CLOSED`) so hot-path latency stays `< 2ms`. |
| **Cross-Region WAN Partition** | Peer regions stop receiving CRDT deltas; global counts go stale. | Gateways continue serving locally (`< 2ms`); Quota Sync detects stale peer heartbeats (`> 2s`) and tightens local dynamic lease caps (e.g., fallback to regional safety cap `0.6 * global_limit`) until WAN heals, then CRDT `MAX` merge auto-converges cleanly. |
| **Control Plane Total Outage** | Gateways cannot fetch rules or restart safely. | Complete Data/Control Plane decoupling: gateways run indefinitely off in-memory RCU rule tables and reload the last-known-good signed Protobuf snapshot from local disk on cold boot. |
| **Random-Key Cardinality DDoS (Redis OOM)** | Attacker sends 5M unique fake API keys/IPs, exhausting Redis RAM and evicting VIP buckets. | **Two-layer defense:** (1) Enforce strict `maxmemory-policy volatile-lru` + tight TTLs (`window_sec`), (2) Pre-filter unauthenticated/unknown keys at the edge using a **Counting Bloom Filter / Heavy-Hitter Sketch** or drop invalid API keys at the Auth layer *before* creating a Redis bucket! |
| **Bad Rule Push (Over-Throttling VIPs)** | Enterprise traffic gets mass-429'd globally. | Mandatory Shadow Mode (`dry_run`) + 1% Canary PoP gate + automated **429 Anomaly Kill-Switch** (auto-reverts `config_version` if `P0/P1` 429 rate jumps `> 5x` baseline within 30s). |
| **Synchronized Client Retry Storm** | 100K clients hit `429` simultaneously and retry on the exact same second, creating sawtooth DDoS. | Always return jittered `Retry-After` headers, enforce exponential backoff in official SDKs, and drop repeat offenders locally via the **Negative Cache (`DENY_UNTIL`)**. |

### Resiliency Patterns
- **Strict Sub-3ms Network Timeouts:** Never let a slow Redis socket block a gateway worker thread; cap Redis client timeouts at `2–3ms` with zero synchronous retries on the hot path.
- **Bulkhead Isolation per Tenant/Upstream:** Isolate upstream connection pools and Adaptive Concurrency controllers per backend service cluster so a slow Recommendations service cannot consume concurrency slots meant for Checkout.
- **Memory-Bounded Local Caches:** Bound every gateway's L1 local lease cache and negative cache with fixed-size sharded LRU/TinyLFU maps (e.g., max `512 MB` RAM per gateway node) so cardinality spikes can never OOM the proxy process.

### Observability & Security
- **Golden SLIs & Dashboards:**
  - *Latency:* Gateway added overhead (`p50`, `p99`, `p99.9` — alert if `p99 > 2ms`), Redis Lua execution latency.
  - *Throttling & Shedding:* `429` rate broken down by `(priority_tier, rule_id, shed_reason: QUOTA vs ADAPTIVE_CODEL)`, Shadow Mode `would_limit` rate, and Top-K throttled tenants (sampled via Count-Min Sketch to avoid metric cardinality explosion!).
  - *Health:* Redis circuit-breaker open %, CRDT gossip replication lag (`ms`), adaptive `concurrency_limit` vs. `in_flight`, and xDS config version convergence across PoPs.
- **Security & Privacy:** Hash all IP/API-key identifiers via keyed HMAC-SHA256 before Redis storage or logging. All Control Plane rule edits require RBAC + GitOps/dual-approval for `P0` rules, producing an immutable audit trail.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you rate-limit GraphQL or LLM/AI APIs where you don't know the true cost (e.g., query depth or output tokens) until *after* execution?**
> Use a **Two-Phase Reserve-and-Reconcile** pattern with GCRA. On ingress, check if the user has positive balance (or reserve an estimated worst-case/average cost—e.g., `max_tokens` or GraphQL AST complexity score) so already-exhausted callers are rejected immediately at the edge. After the backend responds with exact usage (e.g., `1,420` actual LLM tokens), asynchronously reconcile the delta (`actual - reserved`) against the user's GCRA `TAT`—allowing slight temporary negative balance ("debt") that is transparently paid back before the next request is admitted.

**Q2: How do you prevent an attacker from OOM-ing Redis by blasting millions of random spoofed IPs or fake API keys?**
> Never allocate a Redis rate-limit key for an **unauthenticated/invalid API key**—verify JWT signatures or API-key prefixes against a local Bloom filter / auth cache first and reject invalid credentials with `401` before the rate limiter runs. For public/IP-based endpoints, tier limits by **IPv4 `/24` or IPv6 `/48` subnet** + ASN, use a **local Counting Bloom Filter / Heavy-Hitter Count-Min Sketch** inside the gateway so one-off IPs never even hit Redis (only IPs exceeding a local threshold like `> 5 req/10s` graduate to Redis), and enforce Redis `volatile-lru` with strict `maxmemory` caps.

**Q3: If an attacker ignores `429 Retry-After` and hammers the gateway at 1M RPS on a blocked key, won't checking Redis for every rejected request still melt Redis?**
> No—because of **Local Negative Caching (`DENY_UNTIL`)**. The instant Redis returns `OVER_LIMIT` with `retry_after_ms = 4000`, the gateway stores `(key -> block_until = now + 4000ms)` in its lock-free L1 RAM map. All subsequent abusive requests for the next 4 seconds are terminated directly inside the gateway in `~15us` with **zero Redis calls** (and for sustained L7 floods, the edge can dynamically push a temporary eBPF/XDP kernel drop rule!).

**Q4: How do you handle clock skew across 500 edge gateway nodes and multiple Redis shards when computing GCRA timestamps?**
> Never trust gateway wall-clock timestamps inside shared Redis state. For **Redis Lua GCRA scripts**, always read time inside Redis using `redis.call('TIME')` (monotonic per shard) or pass a monotonically bounded timestamp via Redis's server clock. Inside each gateway node (for local token leases and CoDel queue sojourn time), always use the OS **monotonic clock (`CLOCK_MONOTONIC`)** rather than NTP-adjustable wall clock (`CLOCK_REALTIME`) so NTP jumps can never freeze leases or produce negative durations.

**Q5: How do you avoid falsely throttling a 10,000-employee enterprise office (or mobile carrier) sharing a single public NAT IP?**
> Never rely solely on raw IP limits for authenticated SaaS traffic. Apply **hierarchical rule precedence**: authenticated requests are keyed by `(tenant_id, user_id)` with generous enterprise tier quotas and **bypass** coarse anonymous IP caps. For unauthenticated/login endpoints where IP limiting is mandatory, combine `(ip_address + TLS JA3/JA4 fingerprint + device/cookie token)` so a single rogue script inside an office NAT gets throttled without locking out the other 9,999 corporate users.

**Q6: How do you roll out stricter rate limits to an existing production API without breaking top enterprise customers?**
> Deploy every new rule in **Shadow (`dry_run: true`) Mode** for 7–14 days first. Emit `shadow_would_limit` logs/metrics per `tenant_id` to build a percentile report showing exact impact ("0.02% of Tenant X's traffic would hit 429 during Monday 9 AM batch sync"). Proactively notify affected enterprise accounts, offer burst exceptions or batch-endpoint migration, then graduate enforcement incrementally (`1% -> 10% -> 50% -> 100%`) with automated `P0/P1` anomaly rollback.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Five-nines **Edge Data Plane** (Envoy/Rust + Local L1 Cache + Regional Redis) decoupled from **Control Plane** (Postgres + xDS Relays). |
| **Latency & Scale Math** | **10M+ RPS** global, **`< 2ms` p99** added overhead; zero cross-region WAN calls on hot path; local batching cuts Redis ops **50x–100x**. |
| **Algorithms** | **GCRA** (8 bytes/key `TAT`, exact burst, zero boundary spike) for Redis/Edge; **Sliding Window Counter** (O(1), CRDT-friendly) for global sync. |
| **Atomicity & Hot Keys** | Hybrid Two-Tier: **Atomic Redis Lua (`EVALSHA`)** for strict auth/payments + **Adaptive Local Token Leases** & **Negative Caching** for hot keys. |
| **Multi-Region Sync** | **CRDT G-Counters** (`MAX` merge over 200ms gRPC gossip) + **Dynamic Quota Borrowing** near cap (`< 2–5%` drift, `< 2ms` latency). |
| **VIP & Load Shedding** | **Priority Tiers (`P0`..`P3`)** + **Little's Law Adaptive Concurrency (Netflix Gradient2)** + **CoDel** shedding bottom-up (`P3 -> P2 -> P1`), saving `P0`. |
| **Fail Policy & Reload** | Per-rule **`FAIL_CLOSED`** (Auth/OTP) vs. **`FAIL_OPEN_LOCAL`** (local `limit/N` + Adaptive); **xDS push + Atomic RCU swap + Shadow Mode** (`< 5s`). |
| **Attack & Cardinality** | Auth pre-check + **Counting Bloom Filter / Heavy-Hitter Sketch** before Redis + `volatile-lru` + jittered `Retry-After` + Negative Cache. |
