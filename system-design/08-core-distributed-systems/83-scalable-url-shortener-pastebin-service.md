# Design a Scalable URL Shortener & Pastebin Service

> **Target Context:** Classic Web Scale (Intuit, Amazon, Google, Microsoft, Adobe)

---

## 1. Problem Overview & Core Architectural Tension

A Scalable URL Shortener & Pastebin Service maps arbitrarily long URLs or multi-megabyte text payloads (code snippets, crash logs, config dumps) to compact, globally unique short identifiers (e.g., `https://sh.rt/7kX9mP2`) and resolves them at global edge latency. Though frequently dismissed as an "easy warmup," building both workloads under one unified platform at **10 billion reads/day** turns into a masterclass in distributed ID generation, HTTP caching semantics, tiered storage isolation, real-time streaming analytics, and internet-scale abuse defense.

Three core architectural tensions define this system at Staff level:

1. **Unpredictable, Collision-Free Short Keys vs. Write-Path Coordination:** Generating short 7-character keys without a central database bottleneck is easy with auto-increment counters—until competitors scrape every paste sequentially and estimate your daily creation volume. Conversely, hashing or random keys risk collisions and extra DB round trips unless engineered with mathematical bijections or pre-allocated key pools.
2. **Maximum Edge Cacheability (`301`) vs. Real-Time Control & Analytics (`302/307`):** Returning `HTTP 301 Moved Permanently` offloads 90%+ of repeat traffic to browser caches, slashing infrastructure cost. Yet `301` blinds your click analytics, blocks destination A/B edits, and makes emergency phishing takedowns impossible once cached on millions of user devices.
3. **Tiny Hot Metadata vs. Large Cold Blobs & Adversarial 404 Floods:** URL redirects are tiny (`~500 B`), extreme read-heavy (`100:1`), and latency-critical (`< 20ms` p99). Pastebin payloads can reach **10 MB**, which will evict millions of hot URL keys from Redis and bloat OLTP databases if stored inline. Meanwhile, bots scanning random 7-char codes can trigger devastating cache-penetration storms directly against primary storage.

---

## 2. Requirements & Scope

### Functional Requirements
1. **URL Shortening:** Given a valid `long_url`, generate a unique 7-character Base62 short code with optional custom alias (`/launch-2026`), expiration TTL, and owner metadata.
2. **Low-Latency Redirection:** Resolve `GET /{short_code}` to the target URL with configurable redirect semantics (`302`/`307`, or `301` for immutable static links) and custom interstitial warnings if flagged malicious.
3. **Pastebin Creation & Retrieval:** Store text/code payloads up to **10 MB** with syntax language hints, optional `zstd` compression, raw download streaming, rendered syntax-highlighted views, TTL expiration, and optional **burn-after-read** (`max_views = 1`).
4. **Real-Time Click & View Analytics:** Track clicks/views per short code with breakdowns by time window, country, referrer, device class, and unique visitors—without adding latency to the redirect hot path.
5. **Anti-Abuse, Phishing Defense & Deletion:** Block malicious URLs at creation and continuously re-scan active high-velocity links; support instant global takedown and owner-initiated link revocation.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Read/Write Ratio** | **100:1 read-heavy** (100M writes/day vs. 10B redirects + paste reads/day). |
| **Availability** | **99.99%** for Redirect & Paste Read path; **99.95%** for Creation & Analytics APIs. |
| **Latency** | Edge-cached redirect: **`< 20ms` p99**; Regional miss redirect: **`< 80ms` p99**; URL write: **`< 150ms` p99**; 10 MB paste upload: **`< 1.5s` p99**. |
| **Consistency Model** | **Strong consistency** for key uniqueness and `burn_after_read` consumption; **eventual consistency (`< 5s` global propagation)** for metadata updates, phishing takedowns, and analytics dashboards. |
| **Durability & Retention** | Zero silent loss of non-expired mappings (`99.999999999%` blob durability on S3); hard TTL enforcement on read (`410 Gone`) + async reclamation. |
| **Security & Safety** | Non-enumerable short codes; SSRF/XSS scheme validation; GDPR-compliant IP hashing in analytics; per-IP and per-tenant abuse rate limiting. |

### Out of Scope
- Full user identity / SSO / billing platform (we consume an authenticated `owner_id` and tier quota from an upstream Auth Gateway).
- Interactive collaborative text editing on pastes (Google Docs / CRDTs); pastes are immutable blobs once created.
- Custom user-owned vanity DNS management / TLS certificate provisioning (e.g., `go.acme.com` via ACME/Let's Encrypt is a thin Edge TLS add-on).

---

## 3. Back-of-the-Envelope Estimations

Assume global web scale: **100M new items/day** (90M short URLs + 10M pastes) and **10B read requests/day** (9B URL redirects + 1B paste views), following a classic **100:1** read-heavy workload with a **3–5x peak-to-average** traffic multiplier.

### Keyspace Capacity Math
- **Alphabet:** Base62 (`[0-9][a-z][A-Z]`) = 62 symbols, URL-safe with zero percent-encoding.
- **7-character capacity:** `62^7 = 3,521,614,606,208` (~**3.52 trillion** unique codes).
- **Runway at 100M writes/day:** `36.5B writes/year` -> `3.52T / 36.5B` ≈ **96.5 years** without ever recycling a single expired code! *(Compare: 6 chars = `62^6 = 56.8B`, exhausted in just 1.5 years—far too small.)*

### Traffic, Storage, Bandwidth & Cache Table
| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Write QPS (Avg / Peak)** | `100M / 86,400s` (Peak ≈ 4x) | **~1,160 avg / ~4,600 peak QPS** |
| **Read QPS (Avg / Peak)** | `10B / 86,400s` (Peak ≈ 4x) | **~116K avg / ~460K peak QPS** |
| **URL Metadata Storage** | `100M/day × 500 B` (5-yr retention) | **50 GB/day (~18.3 TB/yr, ~91 TB / 5 yr)** |
| **Pastebin Blob Storage** | `10M/day × 10 KB` compressed avg (5 yr) | **100 GB/day (~36.5 TB/yr, ~183 TB / 5 yr)** |
| **Click Analytics Events** | `10B/day × 120 B` compressed (~12% ratio) | **~144 GB/day (~52 TB/yr in ClickHouse)** |
| **Redirect Egress Bandwidth** | `104K URL reads/s × 1 KB` HTTP resp | **~104 MB/s avg (~3.3 Gbps peak)** |
| **Paste Egress Bandwidth** | `11.6K paste reads/s × 15 KB` avg | **~174 MB/s avg (~5.6 Gbps peak)** |
| **Hot Working Set (80/20)** | Top `20%` of daily active keys (~200M × 500 B) | **~100 GB RAM** (fits easily in Redis + Edge KV) |

### Architectural Implications
- **Multi-Tier Edge Caching is Non-Negotiable:** Serving **460K peak QPS** directly from a primary database is wasteful and adds cross-continent RTT (`150–300ms`). Because the hot URL working set is only **~100 GB**, pushing hot mappings to **CDN Edge KV** and **Regional Redis** absorbs **85–95%** of read QPS before origin storage is ever touched.
- **Strict Metadata vs. Blob Separation:** Storing **183 TB** of up-to-10 MB pastes inside the same OLTP database as **91 TB** of 500-byte URL rows destroys cache locality, blows past NoSQL item limits (DynamoDB 400 KB), and stalls compaction. Pastes must split compact metadata into the KV store and stream compressed payloads to **Object Storage (S3)** fronted by CDN.
- **Zero-Allocation Hot-Path Analytics:** Updating a SQL counter (`UPDATE urls SET clicks = clicks + 1`) at **460K QPS** causes catastrophic row-lock contention on viral links. Analytics must be 100% asynchronous via **Kafka -> Flink -> ClickHouse**.

---

## 4. Core Entities & Data Model

The data model cleanly separates three access patterns: point-lookup **Link/Paste Metadata**, immutable **Paste Blobs**, and append-only **Clickstream Analytics**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Link & Paste Metadata** | **DynamoDB Global Tables** (or **Cassandra / Sharded Postgres** partitioned by `short_code`) | Predictable single-digit ms point lookups by `short_code`, horizontal sharding to 100+ TB, native background TTL deletion, active-active multi-region replication. |
| **Pastebin Large Blobs** | **Amazon S3 / GCS** (content-addressed by `sha256`, `zstd` compressed) | Unlimited cheap storage (`~$0.023/GB`), native multipart streaming for 10 MB uploads, seamless CDN origin integration, zero impact on OLTP RAM. |
| **Hot Read Cache** | **CDN Edge KV (Cloudflare/Fastly)** + **Regional Redis Cluster** | Absorbs viral hot keys at `< 15ms` globally; Redis handles regional warm set, negative 404 cache, and singleflight locking. |
| **Click & View Analytics** | **Kafka + Apache Flink + ClickHouse** | Columnar compression (8–10x), sub-second rollups over billions of events by `(short_code, day, country, referrer)`, isolated from serving path. |
| **Counter Range Leases** | **etcd / ZooKeeper** (3–5 node Raft quorum) | Strongly consistent atomic range allocation (`fetch_and_add(100_000)`); called only once per 100K writes (~10 QPS globally). |

### Concrete Schema Outline

```sql
-- 1. Primary Metadata Table (DynamoDB / Cassandra / Sharded Postgres)
-- Partition Key: short_code (uniformly distributed via Feistel permutation)
CREATE TABLE short_items (
  short_code      VARCHAR(16)  PRIMARY KEY, -- 7-char Base62 or custom alias
  item_type       SMALLINT     NOT NULL,    -- 1 = URL, 2 = PASTE
  status          SMALLINT     NOT NULL,    -- 1 = ACTIVE, 2 = BLOCKED_PHISH, 3 = DELETED
  owner_id        UUID,                     -- Nullable for anonymous creation
  -- URL-specific fields
  target_url      TEXT,                     -- Canonicalized URL (up to 4 KB)
  redirect_code   SMALLINT     DEFAULT 302, -- 302 | 307 | 301
  -- Paste-specific fields (inline if <= 4 KB, else S3 pointer)
  inline_payload  BYTEA,                    -- zstd-compressed tiny paste (<= 4 KB)
  blob_s3_key     VARCHAR(128),             -- e.g., "blobs/ab/cd/{sha256}.zst"
  payload_bytes   INT,                      -- Original uncompressed byte length
  syntax_lang     VARCHAR(32),              -- "python", "json", "plaintext"
  burn_after_read BOOLEAN      DEFAULT FALSE,
  remaining_views INT,                      -- Atomic decrement if burn_after_read
  -- Lifecycle & audit
  created_at      TIMESTAMPTZ  NOT NULL,
  expires_at      TIMESTAMPTZ,              -- Enforced lazily on read + DB TTL
  version         INT          NOT NULL DEFAULT 1
);

-- Secondary Index (Async GSI / Owner Dashboard Table, sharded by owner_id)
CREATE TABLE owner_items (
  owner_id        UUID         NOT NULL,
  created_at      TIMESTAMPTZ  NOT NULL,
  short_code      VARCHAR(16)  NOT NULL,
  item_type       SMALLINT     NOT NULL,
  title_preview   VARCHAR(120),
  PRIMARY KEY (owner_id, created_at DESC, short_code)
);

-- 2. ClickHouse Analytics Table (Partitioned by Day, Ordered for Fast Dashboards)
CREATE TABLE click_events (
  short_code      String,
  event_date      Date,
  event_ts        DateTime64(3),
  country_code    LowCardinality(FixedString(2)),
  referrer_domain LowCardinality(String),
  device_class    LowCardinality(String),   -- mobile | desktop | bot
  ip_hash         FixedString(16),          -- Daily-rotated salted Blake2b hash
  is_bot          UInt8
) ENGINE = MergeTree()
PARTITION BY toYYYYMM(event_date)
ORDER BY (short_code, event_date, event_ts)
TTL event_date + INTERVAL 365 DAY;
```

> **Why no global `UNIQUE(target_url)` index:** Deduplicating identical long URLs across different users looks like a storage optimization, but breaks real product requirements: User A's link might expire in 24 hours while User B needs a permanent link with isolated click analytics—and returning an existing code leaks whether someone else previously shortened a sensitive internal URL.

---

## 5. API & System Interface Contract

All write APIs accept an optional `Idempotency-Key` header (24h dedup window in Redis) so client retries on mobile timeouts never mint duplicate short codes, and enforce per-IP / per-API-key rate limits.

### 1. Create Short URL
```http
POST /v1/urls
Authorization: Bearer <JWT>          # Optional for anonymous tier
Idempotency-Key: url_req_9a81f2c
```
**Request:**
```json
{
  "target_url": "https://docs.example.com/launch?utm_source=email",
  "custom_alias": null,
  "redirect_code": 302,
  "ttl_seconds": 2592000
}
```
**Response (`201 Created`):**
```json
{
  "short_code": "7kX9mP2",
  "short_url": "https://sh.rt/7kX9mP2",
  "expires_at": "2027-01-20T17:00:00Z"
}
```

### 2. Resolve Short URL (Hot Path — Served at CDN Edge)
```http
GET /7kX9mP2
```
**Response (`302 Found` — Normal Active Link):**
```http
HTTP/1.1 302 Found
Location: https://docs.example.com/launch?utm_source=email
Cache-Control: private, max-age=0, must-revalidate
Referrer-Policy: no-referrer-when-downgrade
```
*(Returns `404 Not Found` for nonexistent codes, `410 Gone` for expired/deleted links, or `200 OK` HTML interstitial warning if `status = BLOCKED_PHISHING`.)*

### 3. Create Pastebin Item (Supports up to 10 MB Streaming)
```http
POST /v1/pastes
Content-Type: application/json
Idempotency-Key: paste_req_44b1e
```
**Request (Inline for `< 1 MB`; for `1–10 MB`, `POST /v1/pastes/upload-init` returns a direct S3 presigned PUT URL so app servers never buffer 10 MB in RAM):**
```json
{
  "content": "def binary_search(arr, target):\n    ...",
  "syntax_lang": "python",
  "ttl_seconds": 604800,
  "burn_after_read": false
}
```
**Response (`201 Created`):**
```json
{
  "short_code": "p9Qw3Tz",
  "view_url": "https://sh.rt/p/p9Qw3Tz",
  "raw_url": "https://sh.rt/raw/p9Qw3Tz",
  "size_bytes": 4218,
  "expires_at": "2026-12-28T17:00:00Z"
}
```

### 4. Read Pastebin Item (Raw or Syntax-Highlighted)
```http
GET /raw/p9Qw3Tz                  # Streams raw text/plain (Accept-Encoding: zstd, gzip)
GET /p/p9Qw3Tz?format=html        # Serves CDN-cached syntax-highlighted HTML
```

### 5. Query Link Analytics
```http
GET /v1/urls/7kX9mP2/analytics?from=2026-12-01&to=2026-12-21&granularity=day
Authorization: Bearer <JWT>
```
**Response (`200 OK`):**
```json
{
  "short_code": "7kX9mP2",
  "total_clicks": 1842910,
  "unique_visitors_approx": 1410200,
  "top_countries": [{"code": "US", "clicks": 912000}, {"code": "IN", "clicks": 380000}],
  "top_referrers": [{"domain": "x.com", "clicks": 1102000}]
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture decouples the **Edge-Accelerated Read Plane** from the **Write & Security Control Plane** and the **Asynchronous Analytics Pipeline**.

```text
                      +------------------------------+
                      | Clients (Browsers / APIs)    |
                      +--------------+---------------+
                                     |
                                     v
             +-----------------------------------------------+
             | CDN Edge PoPs (Workers + Edge KV + Bloom/404) |
             |  - Serves 85%+ redirects & cached pastes      |
             |  - Fires async click beacon (waitUntil)       |
             +----------+--------------------------+---------+
                        | (Cache Miss / Writes)    | (Async Beacon)
                        v                          |
             +----------+-----------+              |
             | Regional API Gateway |              |
             | (Auth, Rate Limit)   |              |
             +----+------------+----+              |
                  |            |                   |
        +---------+            +---------+         |
        v                                v         |
+-------+----------+           +---------+-------+ |
| Write Service    |           | Read / Redirect | |
| - Feistel ID Gen |           | Service         | |
| - URL Sanitizer  |           | - Singleflight  | |
| - SafeBrowsing   |           | - Lazy TTL chk  | |
+--+-----+------+--+           +---+-----+---+---+ |
   |     |      |                  |     |   |     |
   |     |      v                  |     |   |     |
   |     |  +---+-------------+    |     |   |     |
   |     |  | etcd / ZK       |    |     |   |     |
   |     |  | (Range Leases)  |    |     |   |     |
   |     |  +-----------------+    |     |   |     |
   |     |                         v     |   |     |
   |     |                 +-------+---+ |   |     |
   |     |                 | Regional  | |   |     |
   |     |                 | Redis     | |   |     |
   |     |                 +-------+---+ |   |     |
   |     v                         |     |   |     |
   |  +--+-------------------------+--+  |   |     |
   |  | Sharded Metadata DB           |  |   |     |
   |  | (DynamoDB Global / Postgres)  |  |   |     |
   |  +-------------------------------+  |   |     |
   |                                     v   |     |
   +-----------------> +-----------------+   |     |
   (zstd blob stream)  | S3 Object Store |   |     |
                       | (Pastes > 4 KB) |   |     |
                       +-----------------+   |     |
                                             v     v
                                  +----------+-----+---+
                                  | Kafka: clicks.raw  |
                                  +----------+---------+
                                             |
                                             v
                                  +----------+---------+
                                  | Flink Aggregator   |
                                  | (Bot filter + HLL) |
                                  +----------+---------+
                                             |
                                             v
                                  +----------+---------+
                                  | ClickHouse OLAP    |
                                  | (Owner Dashboards) |
                                  +--------------------+
```

### Write Path Walkthrough (URL Shortening & Pastebin Upload)
1. **Validation & Anti-Abuse Gate:** The **Write Service** validates URL scheme (`http`/`https` only, blocking `javascript:`/`data:` and RFC1918/metadata IPs), checks a local in-memory phishing blocklist, and enforces per-IP/tenant token-bucket quotas.
2. **Zero-Round-Trip Key Allocation:** Each Write Service instance owns a pre-allocated counter range leased from **etcd** (e.g., `[400,000 .. 499,999]`). It atomically increments its local counter, passes the integer through a secret-key **Feistel Permutation** to scramble sequentiality, and Base62-encodes it into a 7-character `short_code`.
3. **Payload Split (Pastebin Only):** If `payload <= 4 KB`, compress with `zstd` and store inline in metadata. If `4 KB < payload <= 10 MB`, stream the `zstd`-compressed blob to **S3** under content-addressed key `blobs/{h[0:2]}/{h[2:4]}/{sha256}.zst` (or finalize a client-uploaded presigned S3 object).
4. **Durable Commit & Filter Update:** Write the metadata row to the **Sharded Metadata DB** (`ConditionExpression: attribute_not_exists(short_code)` for custom aliases). Update the regional **Bloom/Cuckoo filter** (or asynchronously stream CDC events to Edge filter snapshots) and publish an async `url.created` event to the **Deep Phishing Scanner**.
5. **Return:** Respond `201 Created` in `< 150ms` p99.

### Read Path Walkthrough (Global Edge Redirect & Paste Fetch)
1. **Edge Fast Path (`< 15ms`):** A user hits `GET /7kX9mP2` at the nearest **CDN Edge PoP**. The Edge Worker first checks its **404 Shield** (negative cache / Bloom filter). On an **Edge KV hit**, it checks `status == ACTIVE` and `expires_at > NOW()`, immediately returns `HTTP 302 Found`, and fires a non-blocking click beacon to Kafka via `ctx.waitUntil()`.
2. **Regional Cache Fallback (`< 50ms`):** On an Edge KV miss, the request routes to the nearest **Regional Read Service**, which checks **Regional Redis** (using **singleflight** coalescing so 1,000 concurrent misses on a viral link trigger only 1 DB read).
3. **Origin DB & Blob Fetch (`< 80ms`):** On a Redis miss, query the **Sharded Metadata DB** by `short_code`. If not found, cache a short-TTL negative tombstone (`NOT_FOUND`, 60s) and return `404`. If expired, return `410 Gone` and enqueue lazy deletion. If active, populate Redis and Edge KV asynchronously.
4. **Pastebin Streaming:** For pastes `> 4 KB`, stream the `zstd` blob from S3 (or serve the pre-rendered syntax-highlighted HTML directly from CDN cache, decompressing on the fly only if the client lacks `zstd` support).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles steady-state traffic well, but five real-world failure modes separate a textbook whiteboard sketch from a Staff-level production design.

---

### Deep Dive 1: Key Generation & Anti-Enumeration Architecture

#### The Bottleneck & Failure Scenario
Naive URL shorteners fall into one of two traps:
1. **Hash Truncation Trap:** Taking `Base62(MD5(long_url))[:7]` looks stateless, but truncating a 128-bit hash to ~41.7 bits (`62^7`) triggers **Birthday Paradox** collisions once you cross `sqrt(3.52T) ≈ 1.87M` keys—requiring a DB existence check on *every* write plus salted retry loops under contention.
2. **Sequential Counter Enumeration Trap:** Leasing monotonic counter ranges from ZooKeeper/etcd (`100001 -> q0v`, `100002 -> q0w`) achieves zero collisions and zero DB checks, **but leaks critical business intelligence and user privacy**. Competitors can mint one link at midnight each day, subtract the IDs, and know your exact daily signup/link velocity (*German Tank Problem*). Worse, attackers can trivially crawl every public/unlisted Pastebin secret (`a, b, c, ...`) in sequential order!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. MD5/SHA Truncation + Salt Retry** | Stateless; deterministic if dedup desired. | DB read-before-write on every insert; collision retries worsen as table grows; breaks per-user links if deduped. | Small internal tools only. |
| **B. Raw etcd/ZK Counter Ranges + Base62** | Zero collisions; zero per-write network hops; linear scale. | Sequential IDs trivially scraped; leaks exact creation volume to competitors. | Internal non-public IDs only. |
| **C. Offline Key Generation Service (KGS)** | Truly random pre-generated keys; easy offline profanity scrubbing (`f*ck`, etc.). | Extra stateful KGS DB + standby pool; wasted unused keys on server crash; two-table sync complexity. | High-security random tokens when non-bijective randomness is mandated. |
| **D. etcd Counter Ranges + Feistel Permutation -> Base62** | **Mathematically 0 collisions** (strict bijection); zero per-write coordination; **non-sequential / anti-enumerable**; tiny stateless math. | Needs cycle-walking if range < power-of-2; minor key gaps if an app pod crashes mid-range (harmless at 3.52T space). | **Chosen Approach** (Best blend of speed, simplicity & security). |

#### Concrete Mechanics: Counter-Range Leasing + Feistel Bijection
1. **Range Leasing:** Each Write Service instance leases a block of `100,000` sequential integers from **etcd** via atomic CAS (`next_counter += 100_000`). At 4,600 peak writes/sec, etcd serves **< 0.05 QPS**—and if etcd suffers a 10-minute outage, app servers continue minting keys uninterrupted from their in-memory local ranges!
2. **Format-Preserving Feistel Permutation (41-bit Bijection):** Because `2^41 = 2.199T < 62^7 (3.52T)` (or use 42-bit with cycle-walking over `[0, 62^7 - 1]`), we pass the sequential 42-bit counter `x` through a **4-round balanced Feistel network** (21-bit left half `L`, 21-bit right half `R`) using a secret HMAC/SipHash round key `K`:

```text
  Sequential Counter x (42 bits) = [ L0 (21b) | R0 (21b) ]
                                       |          |
        +------------------------------+          |
        |     +--- F(R0, K1) <--------------------+
        v     v                                   |
       (  XOR  )                                  |
           |                                      v
           +-------------> R1 (21b)         L1 = R0 (21b)
                  ... repeat for 4 rounds (K1..K4) ...
                                       |
                                       v
            Scrambled 42-bit y = [ L4 | R4 ] (cycle-walk if y >= 62^7)
                                       |
                                       v
                  Base62(y) -> 7-char code (e.g. "7kX9mP2")
```
- **Why this is Staff-grade:** A Feistel network is a **bijection (1-to-1 onto mapping)**: two distinct counters `x1 != x2` can **never** produce the same output `y`, eliminating collision checks completely. Yet consecutive counters (`100001`, `100002`) map to completely unrelated strings (`7kX9mP2`, `a4Bn0Qr`), defeating scraping and volume estimation.
- **Profanity Filtering & Custom Alias Namespace:** Before returning `Base62(y)`, check an in-memory Aho-Corasick trie of offensive substrings (~200 words); if matched, simply burn that counter value and increment once more (`< 0.01%` burn rate). Keep custom aliases (`>= 8` chars or containing `-`/`_`, or checked via conditional DB write) cleanly separated from auto-generated 7-char codes so they can never collide.

---

### Deep Dive 2: `301 Moved Permanently` vs. `302 / 307` Redirect Trade-Off

#### The Bottleneck & Failure Scenario
Choosing the wrong HTTP status code is one of the most expensive mistakes in web systems:
- If you return **`301 Moved Permanently`**, Chrome/Safari/ISP proxies cache `sh.rt/7kX9mP2 -> evil.com` indefinitely. You save bandwidth, **but**:
  1. Your click analytics drop off a cliff (repeat clicks never reach your servers).
  2. Enterprise marketers cannot edit a destination URL or run geo/device A/B routing after printing a QR code on 10M boxes.
  3. **Security nightmare:** If an attacker's clean URL flips into a credential-harvesting phishing site 3 hours after launch, your takedown fails for every user whose browser already cached the `301`.
- If you return **`302 Found`** with `Cache-Control: no-store`, every single click traverses the WAN to your origin—driving up latency (`150ms+`) and origin server costs.

#### Trade-Off Matrix
| Redirect Strategy | Latency & Origin Offload | Click Analytics | Editable / Phishing Kill-Switch | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. `301` (Browser Cached)** | Best latency (`0ms` repeat); minimal origin QPS. | Broken (misses repeat clicks). | Impossible once cached in browsers. | Immutable static CDN assets / SEO domain migrations. |
| **B. `302` / `307` (Origin Direct, `no-store`)** | Poor WAN latency; huge origin load. | 100% accurate. | Instant (`< 1s`). | Low-traffic internal tools. |
| **C. Hybrid Edge-Controlled `302` (`max-age=0` browser, `s-maxage` + Edge KV + async beacon)** | **CDN-edge latency (`< 15ms`)**; 85%+ origin offload. | **100% accurate** via non-blocking Edge beacon. | **Global purge in `< 5s`** via Edge KV push. | **Chosen Approach** (Bitly / modern web-scale standard). |

#### Concrete Mechanics
1. **Split Browser Cacheability from Edge Cacheability:** Return **`302 Found`** (or **`307 Temporary Redirect`** when the link owner enables `preserve_http_method` for POST webhook/API callbacks, since `302` historically downgrades `POST` to `GET`) with:
   ```text
   Cache-Control: private, max-age=0, must-revalidate
   ```
   Browsers always revalidate against our **nearest CDN Edge PoP** (`< 15ms` RTT), never caching stale destinations locally, while **our Edge KV** caches the mapping globally so our regional origin DB sees almost zero traffic.
2. **Non-Blocking Edge Click Beacons:** Inside the Edge Worker (Cloudflare Workers / Fastly Compute), we immediately flush the `302` response headers to the user and invoke `ctx.waitUntil(emitClickEvent(...))` to batch-ship click telemetry to Kafka asynchronously. The user pays **0ms** for analytics.
3. **Optional `301` Opt-In:** Allow verified enterprise accounts to explicitly opt into `301` (with `max-age=3600` bounded TTL) only when SEO "link juice" transfer outweighs click visibility and instant revocation.

---

### Deep Dive 3: Multi-Tier Edge Read Path & Pastebin Large-Blob Split

#### The Bottleneck & Failure Scenario
Combining URL Shortener (`500 B` rows, 460K QPS) and Pastebin (up to **10 MB** text payloads) exposes two severe infrastructure traps:
1. **Cache & DB Polluting Blobs:** A single viral 10 MB debug log paste stored in Redis evicts **~20,000 hot URL mappings**. Storing 10 MB blobs in DynamoDB fails outright (`400 KB` limit), and in Postgres triggers massive TOAST table bloat and WAL replication lag.
2. **Cache Stampede (Thundering Herd) & CPU Exhaustion:** When a viral paste expires from cache, 5,000 concurrent users simultaneously miss Redis, fetch 10 MB from S3, and burn app-server CPU re-running Prism/Chroma syntax highlighting on 200,000 lines of code—causing cascading OOM kills.

#### Trade-Off Matrix (Pastebin Storage & Rendering)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Store Full Paste in OLTP DB + Render on Every Read** | Single storage system. | Breaks DB size limits; massive WAL/RAM bloat; CPU meltdown syntax-highlighting large files. | Toy apps (<10 KB pastes). |
| **B. All Pastes in S3 + Client-Side Highlighting Only** | Cheap storage; zero server CPU for highlighting. | Extra S3 latency (`~40ms`) even for tiny 200-byte pastes; slows mobile browsers on 5 MB files. | Raw log archival services. |
| **C. Hybrid Inline (`<= 4 KB`) + Content-Addressed `zstd` S3 Blobs (`> 4 KB`) + CDN-Cached Highlighted HTML** | Sub-10ms tiny pastes; zero DB/Redis bloat; 3–5x storage savings via `zstd` + dedup; zero repeat CPU for highlighting. | Two read paths (inline vs. S3 stream); async ref-count/GC for deduplicated blobs. | **Chosen Approach**. |

#### Concrete Mechanics
```text
 [GET /p/p9Qw3Tz] -> [CDN Edge Cache: HTML/Raw] --HIT--> Return (< 15ms)
                            | (MISS)
                            v
                 [Regional Read Service]
                  (Singleflight Coalesce)
                            |
           +----------------+----------------+
           v                                 v
    [Regional Redis]                  [Metadata DB]
    (Metadata ONLY!)                 (short_code -> s3_key,
           |                          content_sha256, inline_payload)
           +----------------+----------------+
                            |
         +------------------+------------------+
         | (<= 4 KB inline)                    | (> 4 KB blob)
         v                                     v
   [Decompress zstd]                 [Stream from S3 (zstd)]
         |                            - Raw view: stream directly
         |                            - HTML view: Highlight Worker
         +--------------+-------------+  (capped at 512 KB; >512 KB
                        v                 falls back to virtualized raw)
             [Cache rendered HTML at CDN Edge keyed by
              (content_sha256, lang, highlighter_ver)]
```
1. **Size-Tiered Compression & Deduplication:** Payloads `<= 4 KB` (often 70%+ of all pastes!) are `zstd`-compressed and stored inline in the metadata row, saving an entire S3 network hop. Payloads `> 4 KB` (up to 10 MB) are uploaded via **S3 Presigned PUT URLs** (so API servers never buffer 10 MB in memory), compressed with `zstd` (typically 4:1 ratio on logs/JSON/code), and stored by `sha256` hash so duplicate pastes share one S3 object.
2. **Bounded Syntax Highlighting:** Syntax-highlighting a 10 MB minified JSON file can spike CPU and produce a 60 MB DOM. We run isolated **Highlight Workers** for files `<= 512 KB`, caching the immutable HTML output in CDN keyed by `(content_sha256, syntax_lang, highlighter_ver)`. Files `> 512 KB` stream raw text directly from CDN/S3 with client-side virtualized scrolling.
3. **Thundering Herd Protection:** On a Regional Redis miss, the Read Service uses **in-process singleflight coalescing** (collapsing identical concurrent key misses into one DB query) plus **Probabilistic Early Expiration (PER / XFetch)** so hot keys refresh silently in the background before TTL hits zero.

---

### Deep Dive 4: Real-Time Click Analytics, Anti-Abuse & 404 Cache-Penetration Shield

#### The Bottleneck & Failure Scenario
Opening a free URL shortener / Pastebin to the public internet immediately attracts three adversaries:
1. **Phishing & "Bait-and-Switch" Campaigns:** Attackers shorten benign URLs (`clean-blog.com`), pass write-time checks, distribute 1M SMS messages, and then flip the destination page (or a chain redirect) to a fake bank login 2 hours later.
2. **Random-404 Cache Penetration Storms:** Bots enumerate random 7-char strings at 100K QPS (`GET /z8Qp1Lk`). Every request misses Edge KV and Redis and punches straight through to DynamoDB/Postgres, exhausting read capacity units and spiking latency for real users.
3. **Click Analytics Overload & Bot Inflation:** Naively recording clicks synchronously blocks redirects; failing to filter headless crawlers/link-preview bots (Slackbot, iMessage, Twitterbot) inflates owner dashboards by 3–10x.

#### Trade-Off Matrix (Cache-Penetration Defense)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Rely on DB Autoscaling Alone** | Zero extra infra. | Massive DynamoDB RCU bill spike; latency degradation during DDoS scans. | Never at public web scale. |
| **B. Negative Caching Only (`404 -> Redis`, 60s TTL)** | Stops repeated hits on the *same* bad key; trivial to implement. | Useless against bots generating *distinct* random 7-char keys every request (evicts valid hot keys from Redis!). | Protects against buggy clients retrying one broken link. |
| **C. Edge Bloom / Cuckoo Filter + Negative Cache + Per-IP Rate Limit** | Rejects **99%+ of random-key scans at the Edge** in `O(1)` RAM without touching Redis or DB! | Standard Bloom filters can't delete (use Counting/Cuckoo or periodic rebuilds); memory grows with total active keys. | **Chosen Approach** (Defense-in-depth). |

#### Concrete Mechanics
1. **Bloom Filter Sizing & Sharding:** Storing 3.5B active keys in one Bloom filter at 1% FPR takes `~3.5B × 9.6 bits ≈ 4.2 GB`. Rather than shipping a 4.2 GB blob to every CDN PoP, we run a **two-layer shield**:
   - **Edge Layer:** Per-IP 404 sliding-window rate limiter (if an IP triggers `> 20` 404s/min, drop/tarpit at the Edge) + short-TTL Edge negative cache (`30s`) for repeated broken links.
   - **Regional Shield Layer:** Sharded **Counting Cuckoo Filter** (partitioned by `short_code` prefix across regional read nodes—only ~250 MB per shard!) sits directly in front of the Metadata DB. Any random key absent from the Cuckoo filter returns `404` immediately with **zero DB I/O**.
2. **Async Clickstream Pipeline (Kafka -> Flink -> ClickHouse):**
   - Edge Workers batch click events into compressed payloads every 1s (or 1,000 events) and post to regional **Analytics Collector** endpoints -> **Kafka (`clicks.raw`)**, partitioned by `short_code`.
   - **Apache Flink** tags known preview bots via User-Agent + ASN heuristics (`is_bot = 1`), computes **daily-rotated salted `ip_hash`** (preserving unique-visitor counts without storing raw PII IPs for GDPR compliance), updates **HyperLogLog (HLL)** sketches for fast unique counts, and batch-inserts into **ClickHouse** every 5 seconds.
3. **Continuous Anti-Phishing Defense & Instant Global Kill-Switch:**
   - **At Write Time:** Synchronous check against local bloom/radix trie of known malicious domains (Google Safe Browsing hash prefixes, PhishTank, internal abuse list) + strip/block SSRF schemes.
   - **Post-Creation Velocity Re-Scanner:** Whenever a link crosses velocity thresholds (e.g., `100`, `1K`, `10K` clicks/min in Flink), trigger an async **Headless Sandbox Scanner** that follows the full redirect chain (`max_hops = 5`) and inspects DOM/TLS for bait-and-switch phishing.
   - **Takedown Propagation (`< 5s`):** Setting `status = BLOCKED_PHISHING` writes to the Metadata DB and broadcasts a high-priority **Edge KV Tombstone Push** across all PoPs, immediately switching `302` to a red interstitial warning page.

---

### Deep Dive 5: Multi-Region Active-Active, Hot-Key Viral Spikes & Lifecycle TTL

#### The Bottleneck & Failure Scenario
Two operational edge cases break globally distributed shorteners:
1. **The Super Bowl Viral Link (Single Hot Key):** A celebrity posts `sh.rt/7kX9mP2` to 100M followers. Suddenly **200,000 QPS** hits a *single* `short_code`. Even with Redis Cluster sharded across 100 nodes, one key hashes to **one Redis shard** (max ~100K QPS) and melts that shard's CPU and NIC.
2. **Multi-Region Key Collisions & Expired Storage Bloat:** Running Active-Active write regions (`us-east`, `eu-west`, `ap-south`) risks duplicate short codes if regions share counters, while 100M expiring rows/day can trigger massive DB compaction pauses if purged via naive `DELETE` queries.

#### Trade-Off Matrix (Multi-Region Key Allocation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Global Single-Region Write Master** | Simple coordination. | `150–300ms` cross-ocean write latency; full write outage if primary region fails. | Regional/early-stage apps. |
| **B. Multi-Region Active-Active w/ Region-Disjoint Counter Spaces** | Zero cross-region write coordination; `< 50ms` local writes; survives total region loss. | Must partition counter space upfront (easy with 3.52T keys!). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Disjoint Region Counter Spaces:** Partition the 42-bit input counter space by `region_id` (e.g., top 4 bits = 16 regions, each owning `2^38 = 274B` counters -> ~75 years per region at 10M writes/day/region!). Because the **Feistel Permutation** mixes all 42 bits globally using the same secret key `K`, outputs across regions remain mathematically disjoint (`0` collisions) **and** leak zero region metadata!
2. **Defeating the 200K QPS Viral Hot Key:**
   - **L0 Edge KV** absorbs 95%+ of the viral spike across 300+ global PoPs (each PoP sees `< 1K QPS`).
   - **L1 In-Process TinyLFU Cache** inside each Regional Read Service pod (10–30s TTL for top 10K hot keys) prevents any single key from ever saturating a Redis shard, even during a CDN bypass or cache purge.
3. **Two-Phase TTL Expiration (Lazy + Background Sweep):**
   - **Lazy Expiry on Read (Exactness):** Every read tier (Edge KV, Redis, Origin) checks `expires_at <= NOW()`. Expired items immediately return `410 Gone`—guaranteeing **exact second-level expiry** regardless of background GC lag.
   - **Async Background Reclamation (Cost):** Rely on **DynamoDB native TTL** (free background delete, zero WCU cost) or **time-partitioned table drops** in Postgres. A DynamoDB Streams / CDC consumer decrements S3 content-hash refcounts and tags unreferenced blobs for **S3 Lifecycle deletion** after a 24h safety window.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Analytics Pipeline (Kafka/ClickHouse) Outage** | If coupled, redirects stall or return `500` globally. | **Strict Failure Isolation:** Edge Workers and Read Services fire click beacons asynchronously with short timeouts and bounded in-memory ring buffers; drop telemetry gracefully before ever adding >1ms to a redirect. |
| **etcd / Range Coordinator Outage** | All new URL/paste creations halt instantly. | Each Write pod leases a large range (`100K` IDs) and proactively **prefetches the next range at 50% watermark**, giving 15–60 minutes of full write autonomy during an etcd failover. |
| **Primary Region Outage (`us-east-1` down)** | Regional reads & writes fail. | **Active-Active Multi-Region:** GeoDNS/Anycast shifts traffic to nearest healthy region (`eu-west` / `us-west`). DynamoDB Global Tables + S3 Cross-Region Replication (`< 15s` RPO) serve existing links; local disjoint counter ranges continue minting new keys. |
| **Safe Browsing API Timeout / Rate Limit** | URL creation latency spikes to 5s or fails closed. | **Circuit Breaker + Local Hash-Prefix Cache:** Evaluate Google Safe Browsing Update API (local hash prefixes synced every 30 min) synchronously in `< 1ms`; fail open to async deep sandbox inspection for unknown URLs on external API outage, paired with rapid Edge takedown. |
| **CDN Edge PoP Cold Cache / Global Purge** | 460K QPS stampedes origin Regional Redis & DB. | **Origin Shield + Singleflight + Stale-While-Revalidate:** Route Edge misses through a Regional Origin Shield layer; coalesce concurrent misses; serve slightly stale non-blocked mappings for 60s during origin stress. |

### Resiliency Patterns
- **Multi-Dimensional Rate Limiting:** Enforce token buckets at the Edge across three dimensions: **Per-IP** (stops single-bot spam/404 scans), **Per-API-Key/Tenant** (enforces SaaS tier quotas), and **Per-Destination-Domain** (stops coordinated phishing storms creating 100K short links pointing to one fresh domain).
- **Bulkheads:** Isolate **Paste Upload/Highlight Worker pools** from **URL Redirect pools** so a burst of 10 MB pastes or regex-heavy syntax highlighting never steals threads or heap from sub-20ms URL redirects.
- **Dead-Letter Queues (DLQs):** Failed S3 blob deletions (orphan GC) and failed phishing deep-scans route to DLQs with alerting so leaked S3 storage or missed malware scans are automatically replayed.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Serving Path:* Edge redirect latency (`p99 < 20ms`), origin fallback rate (`> 15%` triggers alert), `5xx` error rate (`< 0.01%`), and Cuckoo filter 404 rejection ratio (sudden spike signals an active scraping/enumeration attack).
  - *Safety & Integrity:* Duplicate key collision count (must always be `0`), phishing takedown global propagation latency (`p99 < 5s`), and etcd range-prefetch failure rate.
- **Privacy & Compliance:** Never log raw client IP addresses in ClickHouse or cold S3 logs; hash IPs with a **daily-rotated cryptographic salt** (`Blake2b(ip || daily_salt)`) to compute daily uniques while remaining GDPR/CCPA compliant. Enforce strict `Content-Security-Policy` and `Content-Disposition: attachment` or sandboxed subdomain (`raw-content.sh.rt`) for raw Pastebin downloads to prevent stored XSS attacks against the primary domain's auth cookies!

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you implement "Burn-After-Read" Pastebin links (`max_views = 1`) safely across global CDN caches and concurrent readers?**
> Never cache `burn_after_read` pastes at the CDN Edge (`Cache-Control: no-store`, and omit from Edge KV). Route reads directly to the home region's Metadata DB and execute a **strongly consistent atomic conditional update** (`UPDATE short_items SET remaining_views = remaining_views - 1, status = DELETED WHERE short_code = $1 AND remaining_views > 0 RETURNING *` or DynamoDB `UpdateItem` with `ConditionExpression: remaining_views > :zero`). Exactly one concurrent reader receives the payload; all simultaneous racers receive `410 Gone`.

**Q2: A user requests a custom vanity alias like `sh.rt/black-friday-2026`. How do you handle collisions, reserved words, and squatting?**
> Separate namespaces cleanly: auto-generated codes are strictly 7-char Base62, while custom aliases can enforce either a prefix (`/c/...`), length `>= 8`, or reserved-word checks (`admin`, `api`, `raw`, `login`). On write, execute an atomic **conditional insert** (`attribute_not_exists(short_code)`) in the Metadata DB—if it fails, return `409 Conflict` immediately. Prevent squatting by restricting custom aliases to authenticated/paid accounts with strict per-account quotas and inactive-alias expiration policies.

**Q3: Why NOT deduplicate identical `long_url` submissions so two users share one `short_code`?**
> Global deduplication saves modest storage (~10–20%) at massive product and security cost: (1) User A and User B can no longer have independent click analytics, custom TTLs, or link deletion; (2) it creates an **oracle privacy leak**—an attacker can submit a private unlisted Google Doc URL and infer whether someone else already shortened it; and (3) it forces an expensive secondary index lookup on `url_hash` on every write. If deduplication is ever wanted, scope it strictly to `(owner_id, url_hash)` per user!

**Q4: Should we recycle expired 7-character short codes to save keyspace?**
> **Never.** Recycling short codes is a severe **Link Hijacking / Domain Takeover vulnerability**: millions of old emails, PDFs, printed QR codes, and forum posts still point to `sh.rt/7kX9mP2`. If an attacker happens to receive that recycled code years later, every legacy user clicking the old trusted link is silently redirected to malware. With `62^7 = 3.52 trillion` codes (96+ years at 100M writes/day—and 8 chars gives `218 trillion`, ~6,000 years), recycling has zero upside and catastrophic security downside.

**Q5: How do you prevent infinite redirect loops and SSRF attacks via shortened URLs?**
> At write time, canonicalize the URL, allow only `http://` and `https://` schemes (blocking `javascript:`, `file:`, `data:`), resolve DNS inside an isolated egress proxy to reject private/loopback/link-local/cloud-metadata IPs (`127.0.0.0/8`, `10.0.0.0/8`, `169.254.169.254`), and block self-referential domains (`sh.rt/*`). During async safety scanning, follow redirect chains with a hard `max_hops = 5` cap and cycle detection; if a loop or known shortener-chain obfuscation is detected, mark the link `BLOCKED`.

**Q6: How do you prevent stored XSS when serving user-uploaded Pastebin HTML/JS snippets?**
> Serve raw pastes strictly with `Content-Type: text/plain; charset=utf-8` and `X-Content-Type-Options: nosniff` (stopping browsers from MIME-sniffing HTML), and host raw/rendered user content on a **completely separate sandboxed origin** (e.g., `usercontent-sh.rt` rather than `sh.rt`) so even a browser bug can never read session cookies or execute actions on the main authenticated app domain.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Keyspace** | `100M` writes/day (`4.6K` peak), `10B` reads/day (`460K` peak, **100:1**); 7-char Base62 = `62^7 = 3.52T` (~96 yrs, **never recycle**). |
| **Key Gen & Anti-Enumeration** | Region-disjoint **etcd Counter-Range Leases** (`100K`/pod) + **4-round 42-bit Feistel Bijection** -> Base62 (0 collisions, non-sequential, zero per-write network hops). |
| **Redirect Semantics** | **Hybrid Edge `302` (`307` for APIs)**: `Cache-Control: private, max-age=0` to browsers + **CDN Edge KV** caching + async `waitUntil()` beacon -> `< 15ms` latency + 100% analytics + `< 5s` phishing kill-switch. |
| **Multi-Tier Read Path** | **CDN Edge KV** (L1, absorbs 85%+ & viral hot keys) -> **Regional Read L0 TinyLFU + Redis** (L2, singleflight + PER) -> **DynamoDB Global Tables / Sharded DB** (partitioned by `short_code`). |
| **Pastebin Blob Split** | Inline `zstd` in metadata if `<= 4 KB`; stream `> 4 KB` (up to **10 MB**) via presigned S3 PUT (`zstd`, `sha256` content-addressed); CDN-cache syntax-highlighted HTML (`<= 512 KB`). |
| **Click Analytics** | Fully async: Edge beacon -> **Kafka (`clicks.raw`)** -> **Flink** (bot filter, daily-salted IP hash, HLL uniques) -> **ClickHouse** OLAP. |
| **404 Shield & Abuse** | Edge per-IP 404 rate limiter + Regional **Counting Cuckoo Filter** blocks random-key DB scans; local Safe Browsing prefixes + velocity-triggered headless sandbox re-scanner + Edge KV tombstones. |
| **Expiry & Burn-After-Read** | **Lazy TTL check on read** (`410 Gone`) + DB native TTL + S3 ref-counted GC; `burn_after_read` bypasses CDN and uses strongly consistent atomic conditional DB decrement. |
