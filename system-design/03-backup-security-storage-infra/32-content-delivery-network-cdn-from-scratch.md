# Design a Content Delivery Network (CDN) from Scratch

> **Target Context:** Edge & Network Infrastructure (Amazon, Netflix, Apple, Google, Adobe)

---

## 1. Problem Overview & Core Architectural Tension

A Content Delivery Network (CDN) is a globally distributed reverse-proxy and edge-caching fabric deployed across hundreds of Points of Presence (PoPs) at the boundary of the internet. Rather than forcing every user request to traverse congested public transit networks to a centralized origin data center, the CDN terminates TLS/QUIC milliseconds away from the user, serves cached static, video, and API payloads from RAM/NVMe, accelerates dynamic traffic over optimized backbone routes, and absorbs multi-terabit DDoS attacks before they ever reach customer origins.

Three core architectural tensions make building a global CDN notoriously hard at scale:

1. **Edge Proximity (Latency) vs. Cache Fragmentation (Hit Ratio):** Deploying 300+ PoPs with tens of thousands of edge servers shrinks last-mile RTT to `< 15ms`, but naive independent caching shards the working set across thousands of disks—cratering cache hit ratio (CHR) and hammering origins unless solved with intra-PoP consistent hashing and multi-tier L2 Origin Shields.
2. **Aggressive Origin Offload vs. Sub-Second Global Freshness:** Long TTLs (hours to days) are essential to keep origin offload above 99%. Yet breaking news corrections, buggy JavaScript rollouts, or flash-sale price drops require invalidating millions of cached objects across 15,000+ global edge servers in **under 1 second** without scanning petabytes of NVMe storage.
3. **Multi-Tbps Throughput & DDoS Absorption vs. Strict Multi-Tenant Isolation:** A global edge must sustain 100+ Tbps of legitimate egress while dropping tens of millions of malicious packets per second at wire speed—without letting a viral cache miss (thundering herd), an uncacheable endpoint, or a noisy tenant evict another customer's hot cache or melt down the origin.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Global Edge Routing & TLS/QUIC Termination:** Route users to the lowest-latency healthy PoP via Anycast BGP and GeoDNS, terminating TLS 1.3, HTTP/2, and HTTP/3 (QUIC) at the edge.
2. **Multi-Tier Pull-Through & Range Caching:** Cache HTTP responses across L1 Edge PoPs (RAM + NVMe) and L2 Regional Origin Shields respecting `Cache-Control`, `ETag`, `Vary`, and byte-range (`Range`) video/download requests.
3. **Sub-Second Global Cache Purge:** Support instant invalidation by exact URL, path prefix, or logical **Surrogate-Key** (`Cache-Tag`), with both Hard Purge and Soft Purge (`stale-while-revalidate`).
4. **Multi-Tenant Control Plane & Edge Security:** Allow tenants to configure origin pools, routing/caching rules, custom TLS certificates, signed URLs / token authentication, rate limits, and L3/L4/L7 DDoS protection.
5. **Real-Time Telemetry & Origin Health Checks:** Continuously probe origin health, stream edge access logs and cache-hit metrics for billing and dashboards, and fail over automatically on origin degradation.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **100M RPS avg / 250M RPS peak**; **40 Tbps avg / 100 Tbps peak** global egress across **300 PoPs** and **15 Regional Shields**. |
| **Edge Latency** | Cache HIT TTFB: `< 15ms` p50, `< 40ms` p99; Global Purge Propagation: `< 1s` p99 across all 300 PoPs; Config push: `< 5s` p99. |
| **Cache Efficiency** | `>= 95%` L1 Byte Hit Ratio on cacheable static/media traffic; `>= 99%` combined Origin Offload with L2 Origin Shield + Request Collapsing. |
| **Availability** | **99.999%** Data Plane (edge serving continues autonomously even if Control Plane is completely unreachable); **99.95%** Control Plane APIs. |
| **Consistency Model** | **Strong consistency** for tenant config/purge ingestion in Control Plane; **eventual consistency (`< 1s` SLA)** with monotonic versioning at Edge. |
| **Security & Isolation** | TLS 1.3 + mTLS to origins; strict tenant cache-key isolation (zero cross-tenant poisoning); wire-speed L3/L4 XDP DDoS mitigation; stateless signed URLs. |

### Out of Scope
- Full programmable edge serverless runtimes (e.g., V8 isolates / WASM compute platforms beyond declarative header/redirect/auth rules).
- Origin media encoding or live video transcoding (we cache and deliver pre-segmented HLS/DASH chunks).
- Physical submarine fiber construction (we peer directly at Internet Exchange Points and lease transit/backbone capacity).

---

## 3. Back-of-the-Envelope Estimations

Assume a tier-1 global CDN at **Amazon CloudFront / Cloudflare / Netflix Open Connect** scale: **300 global Edge PoPs** (~15,000 edge servers total; Tier-1 metro PoPs hold 100–200 servers, smaller edge PoPs hold 10–30 servers) and **15 Regional Origin Shields**. Blended average response size is **50 KB** (mix of 15 KB API/JS/CSS assets and 1–4 MB images/video segments).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Global Edge RPS** | 100M avg; 2.5x peak (live sports, OS releases) | **100M avg / 250M peak RPS** |
| **Tier-1 PoP Peak RPS** | Major metro (Ashburn/Frankfurt/Tokyo) ~4% traffic | **~10M peak RPS / PoP** |
| **Global Egress Bandwidth** | 100M RPS × 50 KB (400 Kb) avg; 250M peak | **40 Tbps avg / 100 Tbps peak** |
| **Origin Traffic (L1 Only)** | 95% L1 CHR -> 5% misses globally | **5M RPS (~2 Tbps avg)** |
| **Origin Traffic (L1 + L2)** | L2 Shield catches 80% of L1 misses -> 99% offload | **1M RPS (~400 Gbps avg, 1 Tbps peak)** |
| **Edge Server Capacity** | 100 Gbps NIC, 256 GB RAM, 16 TB NVMe / server | **~100K RPS & ~80 Gbps / node** |
| **Global Cache Footprint** | 15,000 servers × (256 GB RAM + 16 TB NVMe) | **~3.8 PB RAM + ~240 PB NVMe** |
| **Raw Access Logs** | 100M RPS × 200 B compressed log line | **~20 GB/s (~1.7 PB/day)** |
| **Purge Fan-Out Bandwidth** | 50K purges/s × 100 B × 300 PoPs | **5 MB/s in -> 1.5 GB/s fan-out** |

### Architectural Implications
- **L2 Origin Shield Pays for Itself 5x Over:** Without an L2 shield, 300 PoPs each independently fetching a newly published iOS binary or breaking news image sends **5x more traffic (2 Tbps vs. 400 Gbps)** to customer origins—often enough to knock origin fleets offline.
- **Standard Linux Filesystems Fail at 100K RPS/Node:** Sustaining 80 Gbps and 100K RPS per 100GbE server makes POSIX filesystem overhead (ext4/XFS inode locks, dentry thrash, random-write amplification on NVMe) a fatal bottleneck. Edge nodes require a **custom raw-block log-structured cache** (`O_DIRECT` / `io_uring`) paired with a compact in-RAM hash index.
- **Edge Log Aggregation & Control/Data Split are Mandatory:** Streaming 20 GB/s of raw logs synchronously from PoPs would saturate control links; edge nodes must batch, compress, and pre-aggregate telemetry asynchronously. Similarly, the data plane must cache immutable config snapshots locally so a Control Plane outage never drops a single edge packet.

---

## 4. Core Entities & Data Model

A CDN cleanly separates **Control Plane Configuration** (low-write, strongly consistent metadata) from **Data Plane Cache Storage** (ultra-high-throughput, lock-free RAM + raw NVMe slabs).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Tenant Distributions, Origin Pools, Certs, Purge Log** | **Multi-Region Distributed SQL (CockroachDB / Spanner)** | ACID config versioning, monotonic global `config_version` and `purge_seq_id`, multi-region durability. |
| **Edge Runtime Config & Routing Table** | **Memory-Mapped Binary Snapshot (LMDB / FlatBuffers)** | Pushed atomically to edge nodes; zero-allocation, lock-free O(1) host/path lookup during HTTP parsing. |
| **Edge Object Cache (L1 & L2 Data Plane)** | **Custom RAM Slab Ring + Raw NVMe Log-Structured Store** | Sequential 4 MB writes bypass POSIX FS overhead, eliminate random-write SSD wear, and serve hits at line rate (80+ Gbps/node). |
| **Surrogate-Key Invalidation Table** | **In-RAM Concurrent Hash Map (`PurgeTable`)** | O(1) lookup on every cache read (`stored_at < purge_ts`); eliminates scanning 16 TB of NVMe on purge. |
| **Telemetry & Egress Billing** | **Edge Aggregator -> Kafka -> ClickHouse** | Compresses 20 GB/s of edge logs into real-time per-tenant CHR, p99 latency, and GB-egress billing rollups. |

### Concrete Schema Outline

#### 1. Control Plane Metadata (Distributed SQL)
```sql
CREATE TABLE distributions (
  tenant_id          UUID        NOT NULL,
  dist_id            UUID        NOT NULL,
  domains            TEXT[]      NOT NULL,  -- e.g., ['cdn.acme.com']
  origin_pool_id     UUID        NOT NULL,
  shield_region      VARCHAR(16) NOT NULL,  -- e.g., 'us-east-l2'
  tls_cert_id        UUID        NOT NULL,
  rules_json         JSONB       NOT NULL,  -- Cache TTL, Vary, Auth, WAF
  config_version     BIGINT      NOT NULL,  -- Monotonic snapshot version
  updated_at         TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (tenant_id, dist_id)
);

CREATE TABLE purge_events (
  purge_seq_id       BIGINT      PRIMARY KEY, -- Global monotonic sequence
  tenant_id          UUID        NOT NULL,
  dist_id            UUID        NOT NULL,
  purge_type         VARCHAR(16) NOT NULL,    -- URL | PREFIX | SURROGATE_KEY
  purge_mode         VARCHAR(8)  NOT NULL,    -- HARD | SOFT
  target_hash        BYTEA       NOT NULL,    -- 128-bit SipHash/Blake3
  effective_ts_ms    BIGINT      NOT NULL,    -- Edge invalidation watermark
  created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

#### 2. Edge Data Plane Cache Layout (In-RAM Index + Raw NVMe Ring)
Each edge server reserves ~32 GB of RAM for an open-addressed **In-RAM Hash Index** (64 bytes/entry -> ~500M cached objects per server!) pointing to either hot **RAM Slabs** or **NVMe Block Offsets**:

```text
Cache Key = Hash128(tenant_id | host | norm_path | allow_qs | vary_vals)

In-RAM Index Entry (64 Bytes, Cache-Line Aligned):
+----------------+-------------+-------------+------------+------------+
| key_tag (8 B)  | tier (1 B)  | flags (1 B) | offset (8B)| size (4 B) |
+----------------+-------------+-------------+------------+------------+
| stored_ts (8B) | ttl_exp (8B)| gen_id (4B) | skey_bloom | next_lru   |
|                |             |             | (12 B)     | (10 B)     |
+----------------+-------------+-------------+------------+------------+
  tier:  0=RAM_SLAB, 1=NVME_LBA, 2=IN_FLIGHT_COALESCE, 3=HIT_FOR_PASS
  flags: gzip/brotli, soft_purged, slice_chunk, stale_if_error_ok
```
> **Why `skey_bloom` (12 B) lives in the index:** On a cache hit, we check the tiny 96-bit bloom filter of the object's `Surrogate-Key`s against active purges in RAM before even reading the full header block from NVMe—keeping p99 hit latency under 1 ms.

---

## 5. API & System Interface Contract

### 1. Data Plane: Edge HTTP Request / Response Contract
```http
GET /video/title_88/seg_042.m4s?token=v1.1797750000.9f8e7c... HTTP/3
Host: media.acme.com
Range: bytes=0-1048575
Accept-Encoding: br, gzip
```
**Response (`206 Partial Content`, Edge Cache Hit):**
```http
HTTP/3 206 Partial Content
Content-Type: video/iso.segment
Content-Range: bytes 0-1048575/2097152
Cache-Control: public, max-age=86400, stale-while-revalidate=60
ETag: "seg042-v9"
Age: 4120
X-Cache: HIT-L1
X-CDN-PoP: IAD-04
Server-Timing: edge;dur=1.4, tls;dur=8.2
Alt-Svc: h3=":443"; ma=86400
```

### 2. Control Plane: Instant Global Cache Purge
```http
POST /v1/distributions/{dist_id}/purge
Authorization: Bearer <tenant_jwt>
Idempotency-Key: purge_acme_promo_20261221
```
**Request:**
```json
{
  "purge_type": "SURROGATE_KEY",
  "purge_mode": "SOFT",
  "targets": ["product-123", "homepage-hero"]
}
```
**Response (`202 Accepted`):**
```json
{
  "purge_seq_id": 984120554,
  "effective_ts_ms": 1797871772410,
  "estimated_global_propagation_ms": 450
}
```

### 3. Control Plane: Publish Distribution Config
```http
PUT /v1/distributions/{dist_id}/config
Authorization: Bearer <tenant_jwt>
Idempotency-Key: cfg_dist88_v43
If-Match: "version-42"
```
**Request:**
```json
{
  "origin_pool": {
    "primary": "origin-us.acme.internal:443",
    "backup": "s3-backup.acme.internal:443",
    "shield_region": "us-east-l2",
    "stale_if_error_sec": 86400
  },
  "cache_rules": [
    {
      "path_prefix": "/video/",
      "slice_size_bytes": 1048576,
      "require_signed_url": true,
      "default_ttl_sec": 86400
    }
  ]
}
```

### 4. Stateless Edge Signed URL Format (Zero Origin Auth Round-Trip)
```text
https://media.acme.com/video/seg_042.m4s
  ?kid=k2026
  &exp=1797875372
  &ip=203.0.113.0/24
  &sig=BASE64URL(HMAC_SHA256(secret[kid], path|exp|ip))
```
*Edge nodes validate `exp > now`, optional client IP subnet match, and constant-time HMAC/Ed25519 signature in `< 50µs` using tenant public/symmetric keys synced via the Control Plane.*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture cleanly decouples the **Control Plane** (Config Store + Hierarchical Purge Fan-Out + Telemetry Pipeline) from the **Global Data Plane** (Anycast/GeoDNS -> PoP L4 Maglev -> Consistent-Hashed L1 Edge Cache -> L2 Regional Origin Shield -> Origin).

```text
  [End User] --(DNS/Anycast BGP)--> [Nearest Edge PoP (1 of 300)]
                                              |
     +----------------------------------------+------------------------+
     |  EDGE PoP DATA PLANE                   v                        |
     |  +-----------------------------------------------------------+  |
     |  | Edge Router (BGP/ECMP) -> XDP/eBPF L3/L4 DDoS Scrubbing   |  |
     |  +-----------------------------+-----------------------------+  |
     |                                v                                |
     |  +-----------------------------------------------------------+  |
     |  | Maglev L4 Load Balancers (Consistent Hash: 5-Tuple / CID) |  |
     |  +-----------------------------+-----------------------------+  |
     |                                v                                |
     |  +-----------------------------------------------------------+  |
     |  | L7 Front-End Proxy (TLS 1.3 / HTTP3, WAF, Signed URLs)    |  |
     |  +-----------------------------+-----------------------------+  |
     |                                | Intra-PoP Consistent Hash      |
     |                                v                                |
     |  +-----------------------------------------------------------+  |
     |  | L1 Cache Tier (RAM Slab + Raw NVMe + Request Collapsing)  |  |
     |  +-------------------+---------------------------------------+  |
     +----------------------|------------------------------------------+
                            | L1 Miss (Over Persistent HTTP/2 Backbone)
                            v
     +-----------------------------------------------------------------+
     | L2 REGIONAL ORIGIN SHIELD (1 of 15)                             |
     | (Consistent-Hashed Regional Cache + L2 Request Collapsing)      |
     +----------------------+------------------------------------------+
                            | L2 Miss (Only ~1% of Global Traffic)
                            v
                  [Customer Origin Pool]

========================================================================
  CONTROL PLANE (Completely Decoupled from Serving Path)
  [Tenant API] -> [Config/Purge DB] -> [Regional Brokers] -> [PoP Agent]
  [PoP Telemetry Collector] -> [Kafka] -> [ClickHouse Analytics/Billing]
```

### Read Path Walkthrough (Serving a Cached or Uncached Asset)
1. **Global Steering:** The client resolves `media.acme.com` via **GeoDNS** (returning an Anycast VIP steered by latency/capacity) and connects via **BGP Anycast** to the nearest healthy Edge PoP (`< 15ms` RTT).
2. **L3/L4 Scrubbing & Routing:** The PoP's border router sprays packets via ECMP across stateless **XDP/eBPF + Maglev L4** servers. Malformed/flood packets drop in the NIC driver; legitimate flows hash consistently to an **L7 Front-End Proxy**.
3. **TLS Termination & Policy:** The L7 proxy terminates TLS 1.3 / HTTP/3, loads the tenant's memory-mapped `config_version`, validates WAF/rate-limit rules and Signed URL HMAC, and builds the canonical `Cache Key`.
4. **Intra-PoP L1 Lookup:** The L7 proxy hashes `Cache Key` via **Bounded-Load Consistent Hashing** to the owner **L1 Cache Node** inside the PoP (or serves directly from local RAM if flagged as a hot key).
5. **L1 Hit:** If present in RAM/NVMe and `stored_ts >= PurgeTable[key]` and unexpired, the L1 node streams the response back immediately (`X-Cache: HIT-L1`, `< 15ms` TTFB).
6. **L1 Miss -> L2 Shield -> Origin:** On an L1 miss, the owner node triggers **Request Collapsing** and opens a single persistent HTTP/2 stream over private backbone to the **L2 Regional Origin Shield**. If L2 hits (`HIT-L2`), it streams back and populates L1. If L2 misses, L2 collapses concurrent misses across all PoPs in that region, fetches once from the **Customer Origin**, and streams chunks through L2 -> L1 -> Client simultaneously.

### Control / Write Path Walkthrough (Config Push & Sub-Second Purge)
1. A tenant calls `POST /v1/distributions/{id}/purge` with `surrogate_key = "product-123"`.
2. The **Control Plane API** validates auth and idempotency, appends the event to the distributed SQL `purge_events` log with a global monotonic `purge_seq_id` and `effective_ts_ms`, and returns `202 Accepted`.
3. A **Regional Broker Mesh** pushes the purge event over persistent gRPC/QUIC streams to all 15 L2 Shields and 300 **PoP Purge Agents**.
4. Each PoP Agent fans out the event locally to all edge servers in `< 20ms`; every edge node updates its in-RAM `PurgeTable` in **O(1)** (`~300–600ms` globally).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture explains the happy path, but five hard distributed systems walls separate a toy reverse proxy from a 100 Tbps production CDN. Let's solve each one concretely.

---

### Deep Dive 1: Global Request Routing (Anycast BGP vs. GeoDNS) & Maglev L4 Load Balancing

#### The Bottleneck & Failure Scenario
Routing 250M RPS to the optimal PoP breaks in two ways:
1. **BGP Blindness:** Pure Anycast BGP routes strictly by shortest **AS-Path**, completely ignoring actual packet loss, latency, or whether a PoP's 10 Tbps uplink is at 99% saturation. Worse, an ISP in Rome might peer with our network only in Frankfurt, hairpinning traffic across Europe.
2. **Stateful L4 Bottleneck Inside the PoP:** A Tier-1 PoP receives 10M RPS. Hardware L4 load balancers (F5/NetScaler) cost millions and become single points of failure. Pure router ECMP (`hash(5-tuple) % N`) breaks every active TCP/QUIC connection in the PoP whenever a single edge server crashes or scales out (`N -> N-1` reshuffles 90%+ of flows!).

#### Trade-Off Matrix (Global Steering)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure GeoDNS** | Fine-grained per-subnet traffic steering; capacity-aware; easy PoP draining. | Slow failover (bound by DNS TTLs 30–300s + resolver caching); weak against L3/L4 DDoS (single PoP IP gets targeted); broken when users use remote public resolvers without EDNS0 ECS. | Legacy video/download CDNs (e.g., early Akamai). |
| **B. Pure Anycast BGP** | Sub-second automatic failover on PoP drop; naturally disperses volumetric DDoS across all 300 PoPs; zero DNS TTL lag. | Blind to PoP congestion and RTT; mid-connection BGP route flaps can reset long-lived TCP streams. | DNS authoritative servers, small API/web assets. |
| **C. Hybrid Anycast BGP + GeoDNS + RUM Capacity Steering** | Combines Anycast DDoS absorption + instant fail-close with capacity-aware steering across multiple Anycast IP pools ("Unicast/Anycast rings"). | Requires global telemetry pipeline (RUM + active BGP traffic engineering controller). | **Chosen Approach** (Cloudflare / CloudFront / Google Edge). |

#### Concrete Mechanics
1. **Multi-Ring Anycast + GeoDNS Steering:** Instead of announcing one global Anycast `/24` from all 300 PoPs, maintain multiple **Anycast Sub-Rings** (e.g., Global Ring for small web/TLS assets, Regional/Tiered Rings for heavy 4K video). A **Global Traffic Controller** ingests Real User Monitoring (RUM) latency probes and per-PoP NIC utilization every 10 seconds:
   - Under normal load, GeoDNS + EDNS0 Client Subnet (ECS) maps clients to the optimal Anycast ring.
   - If a Tier-1 PoP crosses 85% NIC utilization, the controller uses **BGP Traffic Engineering** (selective AS-path prepending or BGP communities to specific transit peers) and shifts DNS weights to spill excess prefixes smoothly to neighboring PoPs.
2. **Stateless Maglev L4 Load Balancing Inside the PoP:** Border routers use ECMP to spray packets across a fleet of commodity Linux servers running **Maglev** (Google's consistent-hashing L4 LB implemented in XDP/DPDK):
   - Maglev precomputes a compact permutation lookup table (e.g., 65,537 slots) mapping flow hashes to healthy L7 backends. Adding/removing an L7 node disrupts only `~1/N` flows instead of `~99%`.
   - For **QUIC (HTTP/3)**, mobile clients change IP addresses when walking from Wi-Fi to 5G. Our L7 servers embed their 16-bit `server_id` directly inside the **QUIC Connection ID** (encrypted with a PoP-local key). Maglev inspects the Connection ID—not the IP 5-tuple—so connections survive network handoffs with zero packet drops!

```text
[Client] -> [GeoDNS + Anycast VIP] -> [PoP Border Router (ECMP)]
                                                |
                 +------------------------------+----------------------+
                 v                                                     v
     [Maglev L4 Node A (XDP)]                  [Maglev L4 Node B (XDP)]
      - Drop L3/L4 DDoS                         - Same Maglev Table
      - Hash(5-tuple / QUIC CID)                - Direct Server Return
                 |                                                     |
                 +-------------------+     +---------------------------+
                                     v     v
                   [L7 Proxy #1]  [L7 Proxy #2] ... [L7 Proxy #100]
```

---

### Deep Dive 2: Multi-Tier Caching, Intra-PoP Consistent Hashing & NVMe Log-Structured Storage

#### The Bottleneck & Failure Scenario
Inside a 100-server Tier-1 PoP, three scaling walls hit simultaneously:
1. **100x Cache Duplication:** If Maglev sprays requests randomly and every L7 server caches locally, the same 2 MB file is stored 100 times—shrinking effective PoP capacity by 99% and triggering 100 redundant misses to L2/Origin.
2. **Hot-Key Meltdown:** If you fix duplication with pure consistent hashing (`hash(cache_key)`), a single viral 500 KB image or Apple iOS manifest receiving 2M RPS inside the PoP routes 100% to **one** cache server, instantly saturating its 100 Gbps NIC (`2M × 500 KB = 8 Tbps`!).
3. **NVMe Write Amplification & One-Hit-Wonders:** Up to 60–70% of unique web URLs are requested **only once** (long-tail images, unique query strings). Writing every miss to an ext4/XFS filesystem shreds NVMe SSDs (write amplification > 5x) and evicts warm working-set objects.

#### Trade-Off Matrix (Intra-PoP Caching)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Independent Local Cache per Server** | Zero intra-PoP network hops; immune to hot-key skew. | 100x duplicate storage; terrible CHR on large catalogs; 100x origin misses. | Tiny PoPs (2–3 servers) or ultra-small hot catalogs. |
| **B. Strict Consistent Hashing (CARP / Jump Hash)** | 100% deduplicated PoP storage (1.6 PB unique NVMe per PoP); local coalescing. | Single viral object melts its owner node's NIC/CPU. | Medium-traffic catalogs without extreme viral skew. |
| **C. Bounded-Load Consistent Hash + Front-End Hot-Key RAM Mirror + L2 Shield** | Deduplicated 1.6 PB NVMe pool + immune to viral hot keys + 99% origin offload via L2 Shield. | One extra ~0.2ms intra-PoP 100GbE hop on non-hot requests; slight RAM overhead for hot-key tracking. | **Chosen Approach** (Production CDN Gold Standard). |

#### Concrete Mechanics
1. **Bounded-Load Consistent Hashing + Hot-Key Promotion:**
   - Every edge node runs both the L7 Front-End and the L1 Cache daemon. On a non-hot key, the Front-End forwards over persistent intra-PoP 100GbE to the owner server selected by **Consistent Hashing with Bounded Loads** (each node has a load cap `(1 + ε) * avg_load`; overloaded nodes spill cleanly to the next clockwise node on the ring).
   - **Hot-Key Promotion:** Each Front-End runs a tiny lock-free **Count-Min Sketch** over recent keys. When a key exceeds a hot threshold (e.g., `> 1,000 RPS` on that node), the Front-End caches a read-only copy directly in its **local RAM slab** (short 10–30s lease). The top 0.01% of viral objects fit in `< 4 GB` of RAM per node, spreading 2M RPS evenly across all 100 servers!
2. **One-Hit-Wonder Admission Filter (W-TinyLFU / Bloom Filter):**
   - Never write an object to NVMe on its **first** miss! Keep first-seen objects briefly in a small RAM ring buffer and record `hash(cache_key)` in a rotating **Bloom Filter**. Only promote objects to NVMe on their **second** request. This single trick cuts NVMe write volume by ~60–70% and doubles SSD lifespan.
3. **Raw-Block Log-Structured NVMe Store (FIFO/S3-FIFO):**
   - Mount NVMe drives as raw block devices (no ext4/XFS). Buffer admitted objects in memory until a **4 MB slab** fills, then flush sequentially via `O_DIRECT` + `io_uring` to a circular append-only ring on disk. Eviction simply advances the ring tail pointer (re-inserting only hot slabs whose hit counter > 0, i.e., **S3-FIFO / Second-Chance**)—zero disk fragmentation, ~1.0x write amplification.

```text
[L7 Front-End]
  |-- Hot Key (>1K RPS)? --YES--> [Serve from Local RAM Slab (0 hops)]
  |
  NO (Consistent Hash w/ Bounded Load, 0.2ms 100GbE hop)
  v
[L1 Owner Node: In-RAM 64B Index]
  |-- RAM Slab / Raw NVMe Ring Hit? --YES--> [Stream to Front-End]
  |                                          (Admission: 2nd-Hit Bloom
  NO (Coalesce L1 Miss)                       Filter before NVMe write)
  v
[L2 Regional Origin Shield (15 Global Regions)] --L2 Miss--> [Origin]
```

---

### Deep Dive 3: Request Collapsing (Coalescing) & Cache Stampede Prevention

#### The Bottleneck & Failure Scenario
Imagine a live sports stream or a breaking news homepage (`/index.html`, TTL 60s) serving 50,000 concurrent requests per second in a Tier-1 PoP. At `t = 60.000s`, the object expires (or gets hard-purged). Within 100ms, 5,000 concurrent requests arrive at the PoP before the first origin response returns. Without coordination, all 5,000 requests miss simultaneously and fire 5,000 parallel HTTP requests at the Origin—triggering an instant **Cache Stampede (Thundering Herd)** that crashes the customer's database and cascades into global 503 errors.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Distributed Lock (Redis / etcd) per Cache Key** | Works across unsharded edge nodes. | External network round-trip on every miss; Redis becomes a single point of failure inside the PoP. | Small app-level caches, never 100M RPS edge. |
| **B. Probabilistic Early Expiration Only** | Smooths steady-state TTL expirations. | Completely helpless against cold cache misses, brand-new viral launches, or explicit Hard Purges. | Supplemental optimization only. |
| **C. In-Memory Owner Request Collapsing + Streaming-While-Fetching + Stale-While-Revalidate + Hit-for-Pass** | Zero external locking; turns 50K misses into 1 origin fetch; sub-RTT TTFB via streaming; handles uncacheable URLs safely. | Requires careful cancellation handling if leader client disconnects; needs Hit-for-Pass to avoid serializing private traffic. | **Chosen Approach** (Varnish / Fastly / Cloudflare standard). |

#### Concrete Mechanics
1. **Zero-Lock Local Coalescing via Consistent Hashing:** Because intra-PoP consistent hashing funnels all 5,000 concurrent misses for `/seg_42.m4s` to the **exact same L1 Owner Node**, coalescing happens strictly in local RAM!
   - Request #1 finds no entry, atomically inserts an `IN_FLIGHT` index slot allocating a shared ring buffer, and opens **1 upstream request** to the L2 Shield (which executes the identical coalescing algorithm across all PoPs in the region!).
   - Requests #2..#5,000 see `IN_FLIGHT`, register as **reader cursors** on that shared buffer, and **stream response chunks out immediately as each 64 KB chunk arrives from the origin** (*Streaming-While-Fetching*). Waiters never block waiting for a 10 MB file to finish downloading.
   - **Detached Leader Protection:** If Request #1's client closes its browser mid-download, the upstream fetch continues uninterrupted as long as any waiter or cache-fill policy remains active.
2. **The Uncacheable Object Trap (`Hit-for-Pass`):** What if 5,000 users concurrently hit `/api/me` which returns `Cache-Control: private, no-store`? If we coalesce all 5,000 requests behind Request #1, wait for headers, then release Request #2 which coalesces again, we accidentally **serialize** 5,000 private requests one-by-one!
   - **Fix:** The moment upstream headers arrive with `private`, `no-store`, or `Set-Cookie`, the L1 node marks the index entry **`HIT_FOR_PASS`** (TTL 60–120s) and immediately wakes all 4,999 waiting requests to proceed to origin in parallel. Future requests seeing `HIT_FOR_PASS` skip coalescing completely until the marker expires.
3. **Stale-While-Revalidate (SWR) & Stale-If-Error (SIE):** For expired objects with `stale-while-revalidate=60`, serve the slightly stale copy to all 5,000 clients in `< 1ms` while a **single** background task refreshes asynchronously—eliminating latency spikes altogether.

```text
Client 1..5000     L1 Owner Node (RAM)           L2 Shield         Origin
  |                       |                          |                |
  |-- Req #1 (MISS) ----->| Insert IN_FLIGHT slot    |                |
  |                       |-- 1 Upstream GET ------->| (L2 Coalesce)  |
  |-- Req #2..5000 ------>| Attach to Ring Buffer    |-- 1 GET ------>|
  |                       |                          |                |
  |                       |<== Chunk 1 (Headers) ====|<== Chunk 1 ====|
  |<== Stream Chunk 1 ====|  [If Cacheable: stream   |                |
  |   (to ALL 5000!)      |   to all 5K & fill slab] |                |
  |                       |  [If private/no-store:   |                |
  |                       |   write HIT_FOR_PASS &   |                |
  |                       |   release 4999 parallel] |                |
```

---

### Deep Dive 4: Sub-Second Global Cache Purge & Surrogate-Key Invalidation

#### The Bottleneck & Failure Scenario
An e-commerce tenant updates the price of `product-123` (referenced across 50,000 localized URLs, mobile APIs, and category pages) or a newsroom pulls a legally sensitive headline. They call `POST /purge` for tag `product-123` and expect global invalidation across **300 PoPs and 15,000 servers in `< 1 second`**. Scanning 16 TB of NVMe per server to find matching URLs takes hours; storing massive in-memory reverse lists of `(tag -> 50,000 URLs)` causes OOM crashes and lock pauses on high-cardinality tags like `site-wide-header`.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous 2PC Push + Disk Scan Delete** | Guarantees bytes erased from disk before API returns. | Minutes-to-hours latency; fails completely if 1 of 15,000 servers is unreachable; destroys NVMe IOPS. | Compliance hard-erasure batch jobs only. |
| **B. Short TTLs Only (e.g., 10s)** | Zero purge infrastructure needed. | Destroys cache hit ratio; massive origin load on steady traffic; still 10x slower than `< 1s` purge. | Rapidly changing stock tickers. |
| **C. Hierarchical Control-Plane Fan-Out + O(1) In-RAM `PurgeTable` Generation Watermark** | `< 500ms` global invalidation; O(1) memory & CPU per purge; zero disk scanning; self-healing anti-entropy on reconnect. | Soft-deleted bytes linger on NVMe until ring wrap-around (acceptable for HTTP caching; separate crypto-shred for GDPR). | **Chosen Approach** (Fastly Instant Purge / CloudFront Invalidation). |

#### Concrete Mechanics
1. **Hierarchical Fan-Out + Anti-Entropy Catch-Up:**
   - Control Plane assigns a global monotonic `purge_seq_id` and `effective_ts_ms` (using synchronized PTP/NTP clocks with conservative +50ms skew buffer, or logical Lamport generation per distribution).
   - **3-Hop Broadcast:** Control Plane pushes over persistent multiplexed gRPC/QUIC streams to **15 Regional Brokers** (~50ms) -> **300 PoP Purge Agents** (~100ms) -> **Local PoP Multicast/Gossip** to all L1 edge servers (~20ms). End-to-end global propagation is **~200–450ms** (p99 `< 1s`).
   - **Self-Healing Anti-Entropy:** Every edge node tracks `last_applied_purge_seq_id`. If a server reboots or experiences a 10-second network partition, its agent immediately pulls the delta `[last_applied + 1 .. latest]` from the Regional Broker before re-entering the active Maglev rotation—guaranteeing zero stale resurrections!
2. **O(1) Lazy Timestamp Validation (Zero Disk Scanning!):**
   - Origins tag responses with `Surrogate-Key: product-123 cat-shoes` (stripped by the edge before sending to end users).
   - When an edge node receives `PURGE("product-123", effective_ts = T)`, it does **one O(1) hash insert**: `PurgeTable[hash(tenant, "product-123")] = T` (entries expire automatically from `PurgeTable` once `now - T > max_cached_object_age`).
   - On every cache lookup, after verifying the object's `skey_bloom` matches an active purge entry, the edge compares `object.stored_at_ts < PurgeTable[key]`. If true:
     - **Hard Purge:** Treat immediately as a `MISS` (coalesce and refetch from origin).
     - **Soft Purge (Recommended Default):** Mark `stale` and serve existing copy via `stale-while-revalidate` while triggering a single background refresh—preventing a tenant purging `homepage-all` from DDoSing their own origin!

```text
[Tenant Purge API] -> [Control Plane SQL (seq=984120, ts=T)]
                              |
              (Persistent gRPC/QUIC Push: ~50ms)
                              v
                  [15 Regional Purge Brokers]
                              |
                (Fan-out to 300 PoPs: ~100ms)
                              v
                 [PoP Purge Agent (Anti-Entropy)]
                              |
                (Local PoP Broadcast: ~20ms)
                              v
     +---------------------------------------------------+
     | Edge L1 Node: O(1) PurgeTable[key] = T (RAM Only) |
     | On Read: if obj.stored_ts < PurgeTable[key]       |
     |            -> HARD: MISS | SOFT: Serve Stale + BG |
     +---------------------------------------------------+
```

---

### Deep Dive 5: Transport Optimization (TLS 1.3, QUIC/HTTP3) & Multi-Layer DDoS Defense

#### The Bottleneck & Failure Scenario
Even a 100% cache hit feels slow if the client spends 250ms negotiating TCP + TLS 1.2 or stalls on a single dropped mobile packet (TCP Head-of-Line blocking). Meanwhile, as the front door of the internet, our 300 PoPs continuously absorb **50M+ PPS L3/L4 SYN/UDP amplification floods** and **20M+ RPS L7 HTTP floods** targeting high-profile tenants. If malicious packets reach the Linux kernel network stack or L7 proxy workers, CPU saturates and legitimate traffic drops.

#### Trade-Off Matrix (DDoS & Transport Architecture)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dedicated Centralized Scrubbing Centers (BGP Redirection)** | Deep inspection hardware in 3–5 mega-centers. | Adds 50–150ms latency detour during attacks; scrubbing capacity bottlenecks at center uplink; slow BGP diversion (minutes). | Legacy enterprise on-prem networks. |
| **B. In-Kernel iptables + TLS 1.2 Termination** | Standard Linux tooling. | `iptables` collapses at ~1–2M PPS per server; TCP/TLS 1.2 incurs 3 RTTs + HoL blocking on mobile. | Low-traffic internal proxies. |
| **C. Distributed Anycast Edge XDP/eBPF Scrubbing + TLS 1.3 / QUIC (HTTP/3) + Edge WAF** | Absorbs 100+ Tbps across all 300 PoPs natively with zero latency detour; drops >20M PPS/core before kernel `sk_buff`; 1-RTT/0-RTT handshakes. | Requires custom eBPF/XDP engineering and careful 0-RTT replay protection. | **Chosen Approach** (Cloudflare / Google / AWS Edge). |

#### Concrete Mechanics
1. **Zero-Detour L3/L4 DDoS Mitigation at Wire Speed (XDP/eBPF):**
   - Because our network uses **Anycast BGP**, a 20 Tbps botnet flood is naturally fractured across 300 PoPs (~65 Gbps per PoP) instead of concentrating on one site.
   - Every edge node attaches an **eBPF/XDP** filter directly in the NIC driver receive ring. Before the Linux kernel allocates an `sk_buff` memory struct, XDP drops UDP floods, invalid TCP flags, and known bad ASN/CIDR signatures at **> 20M PPS per CPU core**, and handles SYN floods via stateless **SYN Cookies**.
2. **L7 Edge Shielding (WAF, Bot Scoring & Rate Limiting):**
   - At the L7 proxy, evaluate tenant **Token-Bucket Rate Limits** (synchronized asynchronously within a PoP via lightweight gossip every ~100ms), **JA4 TLS fingerprints** (catching headless scrapers spoofing Chrome User-Agents), and **Stateless Signed URLs**. Unauthenticated or rate-limited floods receive `403`/`429` at the edge without touching L1 cache or origin.
3. **TLS 1.3, QUIC/HTTP3 & Persistent Origin Backbones:**
   - **Last-Mile:** Terminate **TLS 1.3** (1-RTT full handshake; **0-RTT** early data enabled strictly for idempotent `GET`/`HEAD` requests to block replay attacks) with **OCSP Stapling** and **Keyless/HSM-backed SSL** for high-security enterprise tenants whose private keys cannot leave their vault. Advertise **HTTP/3 (QUIC)** via `Alt-Svc` to eliminate TCP HoL blocking on lossy 4G/5G networks.
   - **Middle-Mile (Edge -> L2 -> Origin):** Maintain **pre-warmed, persistent HTTP/2 & HTTP/3 connection pools** over private backbone links with BBR congestion control. Clients pay only the tiny 10ms last-mile handshake; the long-haul connection to the origin is already open with a maximized congestion window!

```text
[Internet Traffic + DDoS Flood]
              |
              v
+---------------------------------------------------------+
| Stage 1: NIC / eBPF XDP (>20M PPS/core, zero sk_buff)   |
|  -> Drop UDP amp / bad flags / SYN cookies              |
+---------------------------+-----------------------------+
                            v
+---------------------------------------------------------+
| Stage 2: Maglev L4 (5-Tuple / QUIC Connection ID Hash)  |
+---------------------------+-----------------------------+
                            v
+---------------------------------------------------------+
| Stage 3: L7 Edge Proxy (TLS 1.3 / QUIC 1-RTT & 0-RTT)   |
|  -> JA4 Bot Check + PoP Rate Limit + Signed URL HMAC    |
+---------------------------+-----------------------------+
                            v
     [L1 Cache / Persistent HTTP2+BBR Backbone -> Origin]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Entire Edge PoP Fiber Cut / Power Loss** | Users in that metro suffer 100% packet loss. | BGP sessions drop via **BFD (Bidirectional Forwarding Detection)** in `< 1s`; Anycast routers automatically withdraw prefixes and reroute users to the next-closest PoP in `< 5–10s`. Planned maintenance uses **BGP Graceful Shutdown** to drain connections cleanly first. |
| **Customer Origin Down / 5xx Outage** | Cache misses return 502/503 errors to end users. | Active origin health checks trip the per-origin **Circuit Breaker**; edge serves **`stale-if-error`** cached objects for up to 24h (`Always Online`) and fails over to secondary origin / multi-cloud S3 mirror automatically. |
| **Regional L2 Origin Shield Outage** | All L1 PoPs in that region fail on cache misses. | L1 PoPs detect L2 health failure in `< 3s` and fail over via consistent hash to a **Backup L2 Shield Region** (or direct-to-origin with strict per-PoP max-concurrency caps to protect the origin). |
| **Control Plane / Purge Bus Outage** | Edge nodes unable to boot or serve traffic if tightly coupled. | **100% Data Plane Autonomy:** Every edge node serves indefinitely from its local memory-mapped config snapshot. Purges buffer durably in Control Plane SQL and catch up via `purge_seq_id` anti-entropy upon recovery. |
| **Bad Config Deploy / Global Purge Storm** | Syntax/routing bug takes down all 300 PoPs simultaneously. | **Staged Canary Rollout:** Push config snapshots to 1 Shadow PoP -> 1% PoPs -> 10% -> 100% with automated rollback if 5xx rate rises `> 0.1%` or CHR drops `> 5%`. Enforce per-tenant purge rate limits + default Soft Purge. |

### Resiliency & Day-2 Operational Safety
- **Zero-Downtime Edge Proxy Upgrades:** Use `SO_REUSEPORT` + Unix domain socket FD passing so upgraded L7 proxy binaries drain live HTTP/2 and QUIC connections gracefully while new binaries accept fresh traffic—zero dropped video streams during fleet deployments.
- **Multi-Tenant Cache & Origin Bulkheads:** Partition NVMe/RAM slabs with **guaranteed minimum tenant quotas** and per-tenant W-TinyLFU admission caps so one tenant's 100M-object crawl cannot evict another tenant's hot storefront. Enforce per-origin `max_concurrent_fetches` and exponential backoff with jitter on origin `503`/`429`.
- **Cache Security Hygiene (Anti-Poisoning):** Strictly canonicalize cache keys (`tenant_id + host + norm_path + allowlisted_qs + explicit Vary`). Strip unkeyed override headers (`X-Forwarded-Host`, `X-Original-URL`) unless explicitly keyed, and never cache responses containing `Set-Cookie` or `Authorization` by default.

### Observability & Golden SLIs
- **Data Plane Golden Metrics:** Byte Hit Ratio vs. Request Hit Ratio (per tenant & PoP), Origin Offload %, TTFB p50/p99 split by `HIT-L1` / `HIT-L2` / `MISS`, L1->L2->Origin error breakdown (`edge_5xx` vs. `origin_5xx`), XDP drop PPS, and NVMe wear/write-amplification ratio.
- **Control Plane Golden Metrics:** Global Purge Propagation p99 (`< 1s` alert threshold), Config Convergence Lag across 300 PoPs, and Anti-Entropy reconciliation backlog.
- **Debugging Signals:** Inject `X-CDN-Request-ID`, `X-CDN-PoP`, `X-Cache`, and `Server-Timing` response headers (gated by debug header/token) so tenants and SREs can trace any single request from client -> L1 -> L2 -> Origin in seconds.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you efficiently cache and serve a 10 GB 4K movie or OS update when clients send arbitrary `Range: bytes=...` requests?**
> Never cache a 10 GB object as one monolithic blob (it stalls TTFB, blows out slab sizes, and breaks partial downloads). Use **Segmented / Slice Caching**: transparently split large objects into fixed, aligned **1 MB or 4 MB slices** keyed by `(cache_key, slice_index)`. Each slice is independently consistent-hashed, coalesced, cached in NVMe, and purged; when a client requests `Range: bytes=1500000-3500000`, the edge fetches only slices #1, #2, and #3 in parallel and stitches the exact byte range on the fly.

**Q2: How do you prevent Web Cache Poisoning and Web Cache Deception attacks across a shared multi-tenant CDN?**
> For **Cache Poisoning**, enforce strict cache-key hygiene: include `tenant_id`, canonical host, normalized path, and an explicit allowlist of query parameters/headers—never allow unkeyed headers (like `X-Forwarded-Host`) to alter cached HTML/redirect bodies. For **Cache Deception** (tricking a victim into loading `/account/profile.css` so the CDN caches private HTML because of `.css`), never cache solely by URL extension: honor `Cache-Control: private/no-store`, refuse caching when `Set-Cookie` is present, and optionally enforce strict `Content-Type` matching (`text/css` required for `.css`).

**Q3: Why can't you just run stock Nginx on ext4/XFS for a 100 Gbps NVMe edge server?**
> At 100K RPS and 80+ Gbps per node, POSIX filesystems spend >40% of CPU on VFS/inode/dentry locks, directory lookups, and journal commits, while small random writes cause >5x NVMe write amplification that burns through enterprise SSD endurance in months. Replacing the filesystem with a **raw-block log-structured slab cache** (`O_DIRECT` + `io_uring`, sequential 4 MB appends, 64-byte in-RAM index, and a 2nd-hit Bloom admission filter) achieves wire-speed throughput and extends NVMe lifespan by 5x.

**Q4: How can a CDN accelerate dynamic, completely uncacheable API traffic (e.g., `POST /checkout` or personalized GraphQL)?**
> Three layers stack cleanly: (1) **Last-mile termination** moves TCP/TLS 1.3/QUIC handshakes from 150ms away to 10ms away at the edge; (2) **Persistent middle-mile connection pools** reuse warm HTTP/2/3 connections with full BBR congestion windows to the origin; and (3) **Smart Backbone Routing** (like Cloudflare Argo / AWS Global Accelerator) continuously measures RTT and packet loss between PoPs and routes dynamic packets over private congestion-free backbone hops instead of suboptimal public BGP paths—often cutting dynamic p99 latency by 30–50%.

**Q5: What happens when Anycast BGP routes users to a geographically distant or overloaded PoP?**
> Because BGP picks shortest AS-path rather than lowest RTT or available headroom, an ISP's peering policy can misroute traffic or overload a PoP during a viral event. An automated **Edge Capacity Controller** continuously monitors per-PoP NIC saturation and RUM latency: if a PoP exceeds 85% utilization, it selectively applies **BGP AS-path prepending / traffic-engineering communities** on high-volume prefixes and shifts **GeoDNS weights** to neighboring PoPs—and for heavy video traffic, falls back to dedicated regional Anycast rings.

**Q6: How do you handle TLS certificates and private keys for 5 million custom tenant domains without risking mass key exposure at untrusted edge PoPs?**
> Automated certificate issuance (ACME / Let's Encrypt) stores encrypted keys in a hardened central **Key Vault** and pushes short-lived decrypted keys only into **in-memory RAM** (never written to disk) on edge nodes, loaded dynamically via SNI lookup (`< 1ms` LRU cert cache). For regulated banks/governments prohibiting private keys on edge PoPs, support **Keyless SSL**: the edge terminates TCP and proxies only the single cryptographic TLS handshake signature operation over mTLS to the customer's HSM (adding 1 RTT on initial handshake only, while all bulk symmetric encryption stays at the edge).

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | **100% Decoupled Control Plane** (Config/Purge DB + Brokers) vs. **Global Data Plane** (300 Edge PoPs + 15 Regional L2 Shields). |
| **Global Routing** | **Hybrid Anycast BGP + GeoDNS (ECS) + RUM Capacity Steering**; BGP BFD `< 10s` failover + native DDoS dispersion. |
| **Intra-PoP L4 & L7** | Router ECMP -> **Maglev L4 (XDP)** hashing 5-tuple or **QUIC Connection ID** -> L7 Proxy -> **Bounded-Load Consistent Hash** to L1 Cache. |
| **Hot Keys & Storage** | **Count-Min Sketch** promotes viral keys to local Front-End RAM; **2nd-hit Bloom Filter** + **Raw NVMe Log-Structured 4 MB Slabs** (`io_uring`). |
| **Stampede Defense** | Zero-lock local **Request Collapsing** on L1/L2 owner + **Streaming-While-Fetching** + **Stale-While-Revalidate** + **`Hit-for-Pass`** for private URLs. |
| **Sub-Second Purge** | 3-hop gRPC/QUIC fan-out (`< 1s` global) + **O(1) In-RAM `PurgeTable`** timestamp check on Surrogate-Keys (zero NVMe scan) + `seq_id` anti-entropy. |
| **Transport & DDoS** | **eBPF/XDP** drops L3/L4 floods in NIC driver (`>20M PPS/core`); **TLS 1.3 / HTTP/3 QUIC** at edge; persistent HTTP/2+BBR backbone to origin. |
| **Large Files & Security** | **1–4 MB Aligned Slice Caching** for Range video/OS downloads; stateless HMAC **Signed URLs**; canonical cache keys prevent Cache Poisoning. |
