# Design a Global Low-Latency Typeahead / Search Autocomplete Service

> **Target Context:** Search & Edge Caching (Google, Adobe, Amazon, Walmart, Microsoft)

---

## 1. Problem Overview & Core Architectural Tension

A Global Low-Latency Typeahead (Search Autocomplete) Service predicts and ranks the top-`K` most likely completions for a user's partial query on every keystroke—before the user even finishes typing. At Google, Amazon, Walmart, or Microsoft scale, typeahead is not a secondary UI convenience; it handles **10x to 15x more QPS than the core search engine itself**, shapes up to 40% of query traffic, prevents spelling errors before they reach expensive inverted indexes, and must feel instantaneously responsive (`< 30–50ms` end-to-end p99) across every continent.

Three core architectural tensions make global typeahead uniquely challenging:

1. **Sub-50ms Keystroke Latency vs. Massive Corpus & Ranking Complexity:** Every keystroke has roughly a 10–15ms server-side budget after mobile/edge network RTT. You cannot run disk I/O, heavy ML rerankers, or dynamic `ORDER BY` aggregations on the read path—yet suggestions must still reflect global popularity, typo corrections, user geography, and personal search history.
2. **Read-Heavy Lock-Free Serving vs. Real-Time Freshness & Instant Safety:** A naive mutable Trie updated on every search suffers crippling lock contention, heap fragmentation, and GC pauses. Conversely, rebuilding an immutable index offline every 24 hours makes the system blind to breaking 2026 events (earthquakes, product launches, live scores) and dangerously slow to remove newly discovered PII leaks or legal takedowns.
3. **Aggressive Edge Caching vs. Geo-Localized Personalization:** Short prefixes (`"a"`, `"we"`, `"iph"`) follow a brutal Zipfian distribution—the top 1–3 character prefixes drive **60%+ of all traffic** and are ideal for CDN edge caching. Injecting per-user personal history or fine-grained city geolocation directly into the CDN cache key destroys cache hit ratios and melts origin clusters.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Prefix Autocomplete (`Top-K`):** Given a partial input string (1–50 characters), return the top `K` (typically `5–10`) ranked query completions in `< 50ms` end-to-end.
2. **Freshness & Time-Decay Ranking:** Rank suggestions using recency-weighted popularity (EWMA decay so stale 2024 queries fade naturally) while surfacing sudden breaking 2026 trends within **2–5 minutes**.
3. **Geo-Aware & Personalized Blending:** Tailor completions to user locale/language/region (e.g., `"walmart near me"` or `"cricket"` in India vs. US) and blend in the signed-in user's recent personal searches.
4. **Typo Tolerance (Fuzzy Matching):** Recover cleanly from common 1–2 edit typos (e.g., `"iphnoe 17"` -> `"iphone 17 pro"`, `"amzon"` -> `"amazon prime"`) when exact prefix matches are sparse or low-confidence.
5. **Instant Safety, PII & Legal Filtering:** Scrub profanity, hate speech, self-harm triggers, personally identifiable information (emails, SSNs, phone numbers), and emergency legal takedowns globally within **< 10 seconds**.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **End-to-End Latency** | **< 20ms p99** on Edge CDN hits (1–3 char prefixes); **< 45ms p99** (`< 30ms` p95) on Origin hits globally; **< 10ms p99** internal shard lookup. |
| **Throughput** | **5M+ peak raw keystrokes/sec** globally; **~1M peak origin QPS** after client debouncing and edge CDN absorption. |
| **Availability** | **99.99%** global availability; graceful degradation (drop personalization or typo fallback before failing suggestions; stale-if-error at CDN). |
| **Consistency Model** | **Eventual consistency** for popularity updates (minutes for breaking trends, hours for long-tail decay); **near-real-time (< 10s)** global propagation for emergency safety blocklists. |
| **Memory & Cost Efficiency** | Serving index must live **100% in RAM / `mmap`** with zero runtime disk seeks and zero GC pause spikes. |
| **Privacy & Compliance** | Strict **k-anonymity** (a query never enters global suggestions until searched by >= `N` distinct users/IPs); GDPR right-to-be-forgotten support. |

### Out of Scope
- Full-text inverted-index search result execution and web crawling/indexing (typeahead only suggests query strings, not full web pages).
- Rich instant-answer cards (stock tickers, flight trackers, calculator widgets), though our payload schema leaves an optional `entity_metadata` hook.
- Voice-to-text ASR decoding (we receive UTF-8 text after speech or IME composition).

---

## 3. Back-of-the-Envelope Estimations

Assume a global search/commerce platform at **Google / Amazon / Microsoft** scale: **1.5B DAU**, averaging **6 completed searches/user/day** and **16 characters/query**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Completed Searches / Day** | 1.5B DAU × 6 searches | **9B / day (~104K avg, ~310K peak QPS)** |
| **Raw Keystroke QPS** | 9B × 16 chars = 144B/day (~1.67M avg, 3x peak) | **~5.0M peak keystrokes/sec** |
| **Post-Debounce & Browser Cache** | 80ms debounce + client LRU drops ~45% calls | **~2.75M peak QPS to Edge CDN** |
| **Post-CDN Origin QPS** | 1–3 char prefixes cached at CDN absorb ~65% | **~960K peak Origin QPS** (~120K/region) |
| **Edge Response Bandwidth** | 2.75M QPS × ~400 B compressed JSON | **~1.1 GB/s (~8.8 Gbps) globally** |
| **Raw Query Log Ingestion** | 9B searches/day × 250 B (10% sampled batch) | **~2.25 TB/day raw (~225 GB/day sampled)** |
| **Active Global Phrase Corpus** | Pruned via k-anonymity (>= 50 users) | **~100M phrases / major locale (~500M global)** |
| **Compressed Serving Index RAM** | 100M phrases: 2.2 GB arena + 3.0 GB FST + 5.8 GB Top-15 | **~11 GB per English snapshot (~22 GB w/ blue-green)** |

### Latency Budget Breakdown (`< 45ms` Origin Miss p99)
```text
Stage                                      Budget (p99)
-----------------------------------------  ------------
1. Client -> Edge PoP RTT (HTTP/3 QUIC)     10 - 15 ms  (Edge Hit ends ~18ms)
2. Edge -> Regional Origin Router            3 -  5 ms
3. Parallel Execution:
   - Global FST Shard Lookup (O(L))          1 -  3 ms
   - Personal History KV Fetch (timeout)     4 -  8 ms  (Hard cap: 10ms)
   - Conditional SymSpell Fallback           0 -  5 ms  (Only if exact < K)
4. Merge, Geo-Boost & Blocklist Filter       1 -  2 ms
5. Serialize & Return over Edge              4 -  7 ms
-----------------------------------------  ------------
Total Origin-Miss End-to-End p99            28 - 45 ms
```

### Architectural Implications
- **Client Debouncing + Edge CDN Are Non-Negotiable:** Serving **5.0M raw QPS** directly from origin compute would burn thousands of servers and blow network budgets. Combining client-side debouncing with CDN caching for short prefixes slashes origin load by **>80%** (5.0M -> ~960K QPS) while dropping short-prefix latency under 20ms.
- **Compressed Read-Only FST Beats Pointer Tries by >10x:** A naive pointer-based Trie storing UTF-8 strings and Top-15 arrays at every node exceeds **200 GB** and triggers catastrophic GC stop-the-world pauses. Encoding strings in a contiguous Phrase Arena and storing compact 4-byte IDs inside a compressed **Radix Trie / FST** shrinks an entire 100M-phrase English corpus to **~11 GB**, fitting cleanly into `mmap` RAM with room for atomic **2x blue-green double-buffering**.
- **Two-Speed Ingestion Pipeline:** Recomputing EWMA scores over 9B daily searches in batch (Spark) gives rock-solid long-tail quality, while an unsampled **Flink** streaming path over the `310K EPS` completed-search firehose detects sudden 2026 breaking spikes in minutes without waiting for batch jobs.

---

## 4. Core Entities & Data Model

Unlike transactional FinTech systems, a typeahead system's data model is split across **immutable read-optimized serving artifacts** (FST snapshots), **low-latency KV stores** (personal history and trending overlays), and **analytical log tables** (offline aggregation).

### Storage Engine Selection
| Workload | Engine / Representation | Why |
| :--- | :--- | :--- |
| **Global & Regional Prefix Index** | **Immutable Compressed Radix Trie / FST (`mmap` binary file on local NVMe/RAM)** distributed via Object Store (S3/GCS) | `O(L)` lookup in `< 2ms`, zero heap GC pauses, zero read/write locks via atomic pointer swaps, 10x smaller than pointer tries. |
| **Real-Time Breaking-Trend Overlay** | **In-Memory Small Radix Trie** fed by Kafka + Flink (per serving node) | Holds only top ~100K hot breaking phrases (< 20 MB RAM); updates continuously every 30–60s without triggering full FST rebuilds. |
| **Personal Search History** | **Redis Cluster / DynamoDB (DAX)** keyed by `user_id` | Stores a user's last 50–100 searches (~3 KB/user); `< 5ms` p99 point lookup; TTL-evicted and GDPR-deletable in milliseconds. |
| **Raw & Aggregated Query Logs** | **Kafka + Apache Flink + S3 Iceberg / Spark** | Absorbs 310K EPS peak query stream; supports EWMA historical decay rollups, k-anonymity counts, and offline evaluation replay. |
| **Emergency Safety Blocklist** | **etcd / Control Plane -> In-Memory Aho-Corasick + Hash/Regex Set** on every Edge & Origin node | Pushes global takedowns in `< 10s`; zero external network hop on the hot read path. |

### Concrete Data Layout & Schemas

#### 1. Immutable Serving Snapshot Layout (Binary `mmap` Artifact per Shard)
```text
+------------------------------------------------------------------------+
| Header: magic, version_id, locale, shard_range ["a".."ch"], checksum   |
+------------------------------------------------------------------------+
| Section A: Compact FST / Radix Nodes (Transition Table + Offsets)      |
|   Each node stores: edge_label_slice, child_ptr, top_k_offset          |
+------------------------------------------------------------------------+
| Section B: Pre-Computed Top-(K+M) Table (M=5 safety buffer -> Top-15)  |
|   Fixed-width entries: [ uint32 phrase_id | uint16 quantized_score ]   |
+------------------------------------------------------------------------+
| Section C: Contiguous UTF-8 Phrase Arena (Zero fragmentation)          |
|   phrase_id -> byte_offset -> length-prefixed UTF-8 string + flags     |
+------------------------------------------------------------------------+
| Section D: SymSpell Delete-Key Index (Optional fuzzy fallback table)   |
|   hash(1-edit-deleted prefix) -> compact list of candidate phrase_ids  |
+------------------------------------------------------------------------+
```
> **Why store `Top-(K+M)` (e.g., Top-15 for K=10)?** If a runtime blocklist removes 2–3 unsafe suggestions or deduplication collapses a personal history hit, we still return a full 10 clean suggestions without ever falling back to a costly subtree DFS traversal.

#### 2. Offline Aggregated Phrase Table (Iceberg / Parquet, Partitioned by `locale`)
```sql
-- Compacted daily/hourly query statistics table used by Snapshot Builder
CREATE TABLE query_phrase_stats (
  locale              VARCHAR(16) NOT NULL,  -- e.g., "en-US", "en-IN", "ja-JP"
  region_code         VARCHAR(16) NOT NULL,  -- e.g., "US-CA", "IN-KA", "GLOBAL"
  normalized_query    VARCHAR(128) NOT NULL, -- lowercased, unicode NFKC, trimmed
  display_query       VARCHAR(128) NOT NULL, -- canonical casing/diacritics
  ewma_score          DOUBLE      NOT NULL,  -- time-decayed popularity score
  distinct_users_7d   BIGINT      NOT NULL,  -- HLL count for k-anonymity gate
  safety_flags        INT         NOT NULL,  -- bitmask: adult, medical, legal
  last_seen_at        TIMESTAMP   NOT NULL
);
```

#### 3. Personal Recent History Record (Redis Hash / Compact Protobuf Blob)
```text
Key:   hist:{user_id}:{locale}   (TTL: 90 days)
Value: Compact array of <= 50 recent queries (<= 3 KB total):
       [ { query: "kubernetes gateway api", ts: 1797870000, count: 4 },
         { query: "k9s install mac",        ts: 1797865100, count: 2 }, ... ]
```
At `< 50` entries per user, scanning and prefix-matching a user's personal list in-memory inside the Typeahead Aggregator takes `< 0.1ms`—far simpler and cheaper than maintaining 1.5 billion per-user Tries.

---

## 5. API & System Interface Contract

### 1. Public Autocomplete Suggest API (Edge-Cached HTTP/3 REST)
```http
GET /v1/suggest?q=iph&locale=en-US&geo=US-CA&k=8&seq=14
Accept-Encoding: br, gzip
```
*Note: For 1–3 char prefixes, the client sends **no `Authorization` or user cookie** on this request (or the CDN strips cookies before cache lookup) so the response is 100% cacheable at Edge PoPs (`Cache-Control: public, max-age=300, stale-while-revalidate=600, stale-if-error=3600`). Signed-in clients fetch personal history once per session or on a parallel lightweight call.*

**Response (`200 OK`, `< 20ms` edge hit / `< 45ms` origin hit):**
```json
{
  "query": "iph",
  "seq": 14,
  "suggestions": [
    { "text": "iphone 17 pro",       "score": 9840, "type": "TRENDING" },
    { "text": "iphone 17 release",   "score": 9120, "type": "GLOBAL"   },
    { "text": "iphone trade in",     "score": 8410, "type": "GEO"      }
  ],
  "snapshot_ver": "en-US-20261221-1600"
}
```
> **Why `seq` (Monotonic Sequence Number)?** Keystroke network responses can arrive out of order (response for `"ip"` arrives *after* `"iph"`). The client echoes `seq` (and uses `AbortController`) to discard any response with `seq < latest_rendered_seq`, eliminating UI flicker.

### 2. Completed Search Query Log Event (Async Fire-and-Forget Telemetry)
```http
POST /v1/events/search-submit   (Batched by Search Frontend -> Kafka)
```
```json
{
  "event_id": "evt_9a81f2",
  "query": "iphone 17 pro battery test",
  "locale": "en-US",
  "geo_region": "US-CA",
  "user_hash": "sha256_salted_anon_id",
  "accepted_suggestion": true,
  "timestamp_ms": 1797873012400
}
```
*Only **completed/submitted** queries (Enter key or suggestion click) feed the aggregation pipeline—never raw partial keystrokes—preventing half-typed garbage (`"ipho"`, `"weath"`) from polluting the dictionary.*

### 3. Internal Prefix Shard Lookup (gRPC / Protobuf)
```protobuf
service PrefixShardService {
  rpc LookupPrefix (PrefixLookupReq) returns (PrefixLookupResp);
}
// PrefixLookupReq:  { string prefix = 1; string locale = 2;
//                     string geo_region = 3; uint32 limit = 4;
//                     bool allow_fuzzy = 5; }
// PrefixLookupResp: { repeated Candidate items = 1; bool fuzzy_used = 2; }
```

### 4. Emergency Safety Blocklist Push API (Internal Trust & Safety Control Plane)
```http
POST /internal/v1/safety/blocklist
Idempotency-Key: takedown_2026_88412
Authorization: Bearer <mTLS-TrustSafety-Token>
```
```json
{
  "rule_id": "blk_88412",
  "match_type": "SUBSTRING_OR_PREFIX",
  "pattern": "leaked_ceo_ssn_pattern",
  "locales": ["*"],
  "reason": "PII_EMERGENCY_TAKEDOWN",
  "expires_at": null
}
```
*Writes to etcd/Spanner and broadcasts via pub/sub to every CDN Edge Worker and Origin Aggregator within **< 10 seconds**.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into three decoupled planes: the **Edge & Serving Read Plane** (latency-critical, 100% read-only memory), the **Dual-Speed Ingestion & Build Plane** (offline EWMA batch + Flink breaking-trend stream), and the **Real-Time Safety Control Plane** (instant blocklist push).

```text
+-------------------------------------------------------------------------+
| Client (Web / Mobile): 80ms Debounce + Local LRU + Personal History Buf |
+------------------------------------+------------------------------------+
                                     | HTTP/3 (QUIC), Anonymous 1-3 chars
                                     v
+-------------------------------------------------------------------------+
| Global Edge CDN PoPs (Cloudflare / Fastly / Akamai)                     |
| - Caches 1-3 char prefixes (~65% hit rate) + Edge Blocklist Filter      |
+------------------------------------+------------------------------------+
                                     | Origin Miss (~960K QPS global)
                                     v
+-------------------------------------------------------------------------+
| Regional Typeahead Aggregator (Stateless, 8+ Global Regions)            |
| - Prefix Router -> Parallel: [Prefix Shard] + [Personal KV]             |
| - Score Blending + Geo Boost + Aho-Corasick/PII Blocklist Filter        |
+-------+-------------------------+-------------------------+-------------+
        |                         |                         |
        v                         v                         v
+-------+-------------+  +--------+------------+  +---------+-------------+
| Prefix Shard Fleet  |  | Personal History KV |  | Safety Control Plane  |
| (Sharded by Range)  |  | (Redis / DynamoDB)  |  | (etcd -> PubSub Push) |
| - mmap FST (A/B)    |  | - Last 50 queries   |  | - < 10s Blocklist     |
| - Trend Overlay     |  +---------------------+  +-----------------------+
| - SymSpell Index    |
+-------+-------------+
        ^ (Atomic Blue-Green Swap from S3/GCS + Kafka Trend Stream)
        |
+-------+-----------------------+    +------------------------------------+
| Snapshot Builder (Hourly)     |    | Flink Breaking-Trend Detector      |
| - Spark EWMA Time-Decay       |    | - 5-min Sliding Window Z-Score     |
| - k-Anonymity & Safety Scrub  |    | - Emits Viral 2026 Events (< 2min) |
| - Compiles Compact FST + Hash |    +-----------------+------------------+
+-------+-----------------------+                      ^
        ^                                              | (100% Stream)
        | (10% Sampled Logs)                           |
+-------+----------------------------------------------+------------------+
| Kafka: completed.queries (310K peak EPS) <-- Search Engine Frontend     |
+-------------------------------------------------------------------------+
```

### Read Path Walkthrough (User Types `"iph"` -> `"iphone 17"`)
1. **Client Debounce & Local Check:** As the user types, the client waits `80ms` (adaptive debounce), checks its local in-memory prefix cache, and cancels any older in-flight HTTP request via `AbortController`.
2. **Edge CDN Shield:** The request hits the nearest Anycast CDN PoP over HTTP/3. For `"i"`, `"ip"`, and `"iph"`, the PoP serves a cached regional Top-15 list in **< 18ms** (running a lightweight edge safety filter) without ever touching origin servers.
3. **Shard Routing & Parallel Fetch (Origin Miss):** On longer prefixes (`"iphone 17"`), the request routes to the nearest **Regional Typeahead Aggregator**. The Aggregator consults its in-memory **Shard Map** to pick the prefix shard owning `["io" .. "iz"]`, and fires two parallel RPCs:
   - `PrefixShard.LookupPrefix("iphone 17", locale, geo)` (exact FST + Trend Overlay + conditional SymSpell).
   - `PersonalHistoryKV.Get(user_id)` (bounded by a strict `10ms` timeout; dropped gracefully if slow).
4. **Blend, Filter & Return:** The Aggregator merges Global FST candidates, Breaking-Trend overlay candidates, and prefix-matched Personal History items, applies the in-memory **Emergency Blocklist**, deduplicates, trims to `K=8`, and returns compressed JSON.

### Write / Index-Build Path Walkthrough (Search Logs -> Live Serving)
1. **Completed Query Capture:** When a user hits Enter on `"earthquake tokyo 2026"`, the Search Frontend publishes a single event to Kafka (`completed.queries`).
2. **Fast Path (Breaking Trends, `< 2 min`):** **Apache Flink** consumes 100% of the stream, computes rolling 5-minute unique-user counts vs. historical baselines, detects a viral spike, scrubs it against PII/profanity filters, and streams the boosted phrase to every Shard's **In-Memory Trend Overlay Trie**.
3. **Slow Path (Core EWMA Corpus, Hourly/Daily):** **Spark** ingests 10% sampled query logs, applies **EWMA time-decay** to prior scores, enforces **k-anonymity** (`distinct_users_7d >= 50`), strips unsafe phrases, partitions phrases by balanced prefix ranges, compiles immutable binary **FST + Top-15 + SymSpell** snapshots, and uploads them to S3/GCS.
4. **Atomic Rollout:** Prefix Shards download the new snapshot in the background, `mmap` it into memory, run canary smoke queries, and flip an atomic pointer from `Slot A` to `Slot B` with zero downtime and zero locks.

---

## 7. Deep Dives & Architectural Trade-Offs

The working baseline looks tidy on paper, but five hard walls will shatter latency, memory, relevance, or safety at 5M+ QPS. Let's dissect each bottleneck and engineer the production solution.

---

### Deep Dive 1: Serving Data Structure, Memory Compression & Lock-Free Immutable Swaps

#### The Bottleneck & Failure Scenario
A textbook Trie with a `HashMap<char, Node>` per node and dynamic subtree DFS at query time fails catastrophically at 100M phrases:
1. **Tail-Latency Explosion:** Querying `"a"` requires traversing millions of descendant nodes to find the top 10 completions—blowing the 10ms budget by 100x.
2. **Memory & GC Collapse:** 100M phrases create ~1B object-graph nodes in Java/Go (>200 GB RAM), causing multi-second stop-the-world GC pauses that destroy p99 latency.
3. **Read/Write Lock Contention:** Mutating trie weights in-place while serving 120K QPS per region forces read-write locks (`RWLock`), causing writer starvation or massive reader queuing stalls.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Mutable Standard Trie + Live DFS** | Instant in-place updates; simple to code. | Unbounded traversal latency for short prefixes; massive RAM overhead; lock/GC storms. | Toy interviews / < 100K phrases. |
| **B. Redis Sorted Sets (`ZSET` per Prefix)** | Easy ops; horizontal scaling via Redis Cluster. | Huge memory bloat (duplicating strings across every prefix length); network hop per lookup; poor typo support. | Small-to-medium apps (< 5M phrases). |
| **C. Compressed Radix Trie / FST + Pre-Computed Top-(K+M) + Atomic `mmap` Swap** | **`O(L)`** lookup (< 2ms regardless of corpus size); **10x–15x RAM compression**; zero GC pauses; **zero locks** during updates. | Offline build step required; needs small overlay trie for sub-minute trends. | **Chosen Approach** (Google / Amazon / Lucene FST standard). |

#### Concrete Mechanics
1. **Path Compression + Suffix Sharing (Radix Trie -> FST):**
   - A **Radix Trie** collapses single-child chains (`"i"->"p"->"h"->"o"->"n"->"e"` becomes one edge `"iphone"`).
   - A **Finite State Transducer (FST)** goes further by sharing identical suffixes across branches (turning a tree into a minimal Directed Acyclic Graph, like Lucene's FST), shrinking node count by another 3x–5x.
2. **Pre-Computed `Top-(K+M)` with Integer Phrase IDs:**
   - Every prefix node up to depth 20 stores an offset into a flat array of `Top-15` fixed-width `(uint32 phrase_id, uint16 score)` pairs (`90 bytes` total).
   - Lookup cost is strictly **`O(L)`** (traverse `L` bytes of input prefix, read 15 contiguous IDs, dereference strings from the Phrase Arena)—completely independent of whether the corpus has 1M or 1B phrases!
   - For deep tail chains (depth > 20 with <= 15 descendants), we skip caching and walk the tiny tail, saving ~40% of Top-K table RAM.
3. **Lock-Free Atomic Blue-Green Immutable Swaps:**
   - Serving nodes store snapshots off-heap via read-only `mmap` (zero JVM/Go GC scanning).
   - Two slots exist (`Slot A` active, `Slot B` standby). When a new hourly snapshot arrives from S3, a background loader downloads, verifies SHA-256 checksum, `mmap`s `Slot B`, warms OS page cache (`MAP_POPULATE` / replay 1,000 hot queries), and executes a single atomic pointer swap (`std::atomic::store` / `AtomicReference.set`).
   - In-flight readers finish cleanly on `Slot A` (tracked via epoch/RCU ref-count), after which `Slot A` is unmapped safely.

```text
  Active Reader Threads (120K QPS, ZERO LOCKS)
            |
            v
   [ atomic_ptr *active_fst ] --------+ (Step 3: Atomic Swap in < 1ns)
            |                         |
            v                         v
   +------------------+      +------------------+
   | Slot A (v104)    |      | Slot B (v105)    | <-- Step 1: Download + mmap
   | mmap Read-Only   |      | mmap Read-Only   | <-- Step 2: Pre-warm pages
   | (Drain & Unmap)  |      | (Now Serving!)   |
   +------------------+      +------------------+
```

---

### Deep Dive 2: Prefix-Range Sharding, Hot-Prefix Skew & Multi-Tier Edge Caching

#### The Bottleneck & Failure Scenario
Once we support 500M+ global phrases across dozens of locales, a single shard cannot hold all regional indexes or handle 960K origin QPS. If you shard naively by **first letter (`a`..`z`, 26 shards)**, two disasters hit immediately:
1. **Severe Data & Traffic Skew:** English queries starting with `'s'`, `'c'`, `'p'`, and `'a'` receive **30x to 50x more traffic** and contain **20x more phrases** than `'x'`, `'q'`, or `'z'`. The `'s'` shard melts while `'z'` sits 98% idle.
2. **Breaking-Event Hotspots:** When an Apple Keynote starts, prefixes `"a"`, `"ap"`, `"app"`, `"appl"`, `"apple"` suddenly absorb 15% of global traffic—crushing whichever shard owns `"ap*"`.

#### Trade-Off Matrix (Sharding Strategy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Uniform Alphabetical (`a`, `b`, ..., `z`)** | Zero routing state; trivial math. | Extreme load & storage skew (`'s'` vs. `'z'`); cannot split hot prefixes. | Never in production. |
| **B. Consistent Hashing by Full Prefix** | Even distribution across nodes. | Breaks prefix-tree locality! You cannot store a Trie/FST; forces KV duplication of every prefix of every phrase (15x memory explosion). | Small KV-based systems only. |
| **C. Frequency-Weighted Prefix-Range Sharding + Edge CDN Absorption** | Preserves contiguous FST structure per shard; balances *both* QPS and RAM evenly; hot prefixes absorbable by CDN + shard replicas. | Requires a lightweight dynamic Shard Map pushed via etcd/ZooKeeper. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Multi-Tier Traffic Shedding (Client -> Edge -> Origin):**
   - **Tier 1 — Client Debounce + Local Cache (~45% reduction):** Wait `80ms` between keystrokes before firing a request (fast typists skip intermediate characters). Cache recent responses in browser memory so backspacing (`"iphone"` -> `"iphon"` -> `"ipho"`) triggers **zero** network calls.
   - **Tier 2 — Edge CDN for 1–3 Char Prefixes (~65% of remaining QPS):** There are only `26` 1-char, `676` 2-char, and `17,576` 3-char ASCII prefixes—tiny enough to fit comfortably in every CDN PoP's RAM! Serving 1–3 char prefixes directly from CDN with `max-age=300, stale-while-revalidate=600` absorbs **>65% of post-debounce traffic** and shields origin shards from viral head-prefix storms.
2. **Frequency-Weighted Prefix-Range Partitioning:**
   - During the weekly/daily Snapshot Build, Spark computes a cumulative histogram of `(QPS_weight + memory_weight)` sorted lexicographically by prefix and slices the namespace into `N` balanced contiguous ranges:
     - Shard 1: `["0" .. "am"]`, Shard 2: `["an" .. "bi"]`, ..., Shard 16: `["v" .. "z"]`.
   - The resulting **Shard Routing Map** (only ~2 KB!) is pushed to every Regional Aggregator, which routes requests via `O(log N)` binary search in nanoseconds.
3. **Dynamic Hot-Prefix Isolation:**
   - Because each shard serves an immutable read-only snapshot, scaling a hot shard (`["ap".."az"]` during an Apple launch) requires **zero data resharding**—simply spin up extra stateless read replicas pointing to the same S3 snapshot, or pin the hot 4-char prefix into an in-memory L1 cache inside the Regional Aggregators (with request coalescing / singleflight to prevent cache stampedes).

```text
5.0M Raw Keystrokes/s
   |
   +--[45% shed]--> Client 80ms Debounce + Backspace LRU Cache
   |
2.75M QPS to Edge CDN
   |
   +--[65% hit ]--> Edge CDN PoP (1-3 char prefixes: "a".."zzz", < 18ms!)
   |
960K QPS to Regional Origin (8 Regions -> ~120K QPS/region)
   |
   v
[Aggregator Shard Map] --> Binary Search -> Balanced Range Shards:
   Shard 0: ["0".."am"]   Shard 1: ["an".."bi"]  ...  Shard 15: ["v".."z"]
```

---

### Deep Dive 3: Dual-Speed Data Pipeline — EWMA Time-Decay & Real-Time Breaking-Trend Boosting

#### The Bottleneck & Failure Scenario
Static lifetime query counts produce terrible autocomplete quality in two opposite directions:
1. **Stale Past Dominance (The "2024 Hangover"):** `"iphone 15"` or `"euro 2024"` accumulated hundreds of millions of searches over two years. If you use raw cumulative counts, typing `"iphone"` in late 2026 still ranks `"iphone 15"` above `"iphone 17"` for months.
2. **Breaking-Event Blindness (The "2026 Breaking News" Problem):** If an earthquake hits Tokyo or a surprise trade happens in the NBA at 14:00 UTC, users begin typing `"earthq"` or `"lakers tr"` within 60 seconds. Waiting 6 hours for a Spark batch job + FST rebuild makes the search bar feel broken and stale.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Daily Batch Spark Rebuild Only** | Simple ops; accurate global EWMA decay. | Blind to breaking news for hours. | Low-velocity enterprise catalogs (e.g., internal docs). |
| **B. Pure Real-Time Streaming Mutable Trie** | Instant updates. | Lock contention, heap fragmentation, vulnerable to spam/bot poisoning without k-anonymity windowing. | Never at 5M QPS. |
| **C. Lambda / Dual-Speed: Hourly EWMA FST + Real-Time Flink Trend Overlay Trie** | Stale 2024 queries decay smoothly; sudden 2026 events surface in **< 2 minutes**; core FST stays 100% immutable and lock-free. | Two-source merge at read time (trivial: merge 2 small sorted Top-15 lists). | **Chosen Approach** (Google / Bing / Amazon). |

#### Concrete Mechanics
1. **Batch Path — Sampled Logs + EWMA Time-Decay:**
   - Sample 10% of completed queries (deterministic hash on `query` or stratified sampling so rare emerging queries aren't dropped disproportionately) into S3 Iceberg.
   - On each decay interval `t` (daily/hourly), update each phrase's score using an **Exponentially Weighted Moving Average (EWMA)**:
```text
   EWMA_new(q) = alpha * Count_window(q) + (1 - alpha) * EWMA_prev(q)

   Where decay factor (1 - alpha) = exp(-ln(2) * dt / half_life)
   Example (half_life = 14 days):
     - A 2024 query with 0 recent hits decays by 50% every 14 days
       -> drops by >99.9% within 5 months, clearing room for 2026 queries!
```
   - Enforce a **k-anonymity privacy gate** using HyperLogLog (`distinct_users_7d >= 50` across distinct IP/account buckets) before any query enters the global FST, preventing single-user typos or private secrets from leaking globally.
2. **Real-Time Path — Flink Breaking-Trend Booster (`< 2 min`):**
   - **Apache Flink** consumes 100% of `completed.queries` (`310K peak EPS`), tracks rolling 5-minute tumbling/sliding counts (`C_5m`) and HyperLogLog unique users per `(locale, query)`, and compares against the phrase's expected baseline (`mu_5m`, `sigma_5m` from the last 7 days):
```text
   Burst_ZScore(q) = (C_5m(q) - mu_5m(q)) / MAX(sigma_5m(q), floor_sigma)

   Trigger Rule: Burst_ZScore >= 5.0 AND distinct_users_5m >= 100
                 AND passes automated safety/PII classifier
```
   - Qualifying breaking phrases emit onto Kafka (`trends.boost`) and update a tiny **In-Memory Trend Overlay Radix Trie** (`< 100K` phrases, `< 20 MB`, double-buffered every 30s) on every Prefix Shard.
   - At read time, each shard queries `Core_FST(prefix)` AND `Trend_Overlay(prefix)` (taking `< 0.2ms` extra), applies a bounded freshness boost (`score_final = base_ewma + boost_weight * log(1 + Burst_ZScore)`), and returns the merged Top-15.
   - To ensure breaking trends bypass stale CDN entries for 1–3 char prefixes, Flink also publishes a targeted **CDN Surrogate-Key Purge** for the top affected 2–3 char prefixes (rate-limited to avoid purge storms).

---

### Deep Dive 4: Geo-Aware & Personalized Blending Without Breaking Edge Caching

#### The Bottleneck & Failure Scenario
Global autocomplete is meaningless without context: typing `"tar"` in Seattle means `"target store hours"`, while in Bengaluru it might mean `"tata power share price"`; typing `"k"` for a DevOps engineer should immediately surface their own recent search `"kubectl rollout restart"`.
However, if you include `user_id` or exact GPS coordinates in the `/v1/suggest` CDN cache key, CDN cache hit ratio collapses from **65% to 0%**, sending 2.75M QPS straight to origin!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fully Personalized Origin Requests (No CDN)** | Maximum personalization accuracy. | Destroys edge caching; 3x–5x origin server cost; higher mobile latency. | Low-QPS internal enterprise apps. |
| **B. Coarsely Bucketed Edge Geo + Client/Parallel Personal Merge** | Preserves **65%+ CDN hit rate** for global/regional prefixes; `< 20ms` perceived latency; clean privacy isolation for personal history. | Slight client/aggregator blending logic; personal history capped to recent N queries. | **Chosen Approach** (Google / Amazon / Walmart). |

#### Concrete Mechanics
1. **Hierarchical Geo-Bucketing at the Edge:**
   - Never cache by raw IP or lat/lon. Instead, the Edge PoP maps client IP (via MaxMind / Anycast PoP identity) to a coarse **Geo-Locale Bucket** (`en-US-WEST`, `en-US-EAST`, `en-IN`, `de-DE` — ~30–50 global buckets total).
   - The CDN cache key is strictly `(locale_geo_bucket, normalized_prefix)` — completely **cookie-less and anonymous**.
   - Inside the origin, each regional cluster loads a **Geo-Blended FST** where local queries receive a regional weight multiplier (`score = 0.7 * local_region_ewma + 0.3 * global_locale_ewma`), keeping regional queries prominent while retaining global head coverage.
2. **Decoupled Personalization (Zero Impact on CDN Cache):**
   - **For Web/Mobile Apps (Session Prefetch — Best Latency):** When the user opens the search bar (focus event), the client fetches their compact Personal History blob (`<= 50` recent queries, `< 3 KB`) once from `GET /v1/history/recent` (cached in client RAM for the session). On every keystroke, the client merges local personal prefix matches with the Edge-cached global suggestions in **`< 0.5ms`**!
   - **For Stateless API / Server-Side Blending (Origin Misses):** When server-side personalization is required (e.g., Amazon's personalized product affinity), the Regional Aggregator queries `PrefixShard` and `PersonalHistoryKV` **in parallel** with a strict **10ms timeout** on personalization.
3. **Deterministic Score Blending & Deduplication:**
   - Normalize scores to `[0, 1]` via min-max or Reciprocal Rank Fusion (RRF), reserve at most **2–3 top slots** for high-recency personal history matches (marked with a "clock" icon so users recognize their own history), deduplicate case-insensitively, and fill remaining slots with Geo + Global + Trending completions.

```text
User focuses search box:
  [Client] --(1x session prefetch)--> [Personal History KV] (50 items, 3 KB)

User types "wea":
  [Client] --(Anonymous HTTP/3)--> [Edge CDN PoP (geo=en-US-WEST)]
     |                                   | (65% HIT, < 18ms)
     | <--- Global + Regional Top-10 ----+
     v
  [Client / Aggregator Blender (< 0.5ms)]:
     1. Match local personal history prefix ("weather seattle") -> Pin top 2
     2. Deduplicate against Edge Global/Regional Top-10
     3. Render final Top-8 cleanly (CDN hit rate stays 65%+!)
```

---

### Deep Dive 5: Sub-10ms Typo Tolerance & Instant Safety / PII Blocklist Filtering

#### The Bottleneck & Failure Scenario
Two real-world edge cases separate production search bars from naive demos:
1. **The Typo Cliff:** Mobile users mistype 15–20% of queries (`"amzon"`, `"iphnoe"`, `"walmrt"`). An exact Radix Trie / FST returns **0 results** the moment a user transposes two letters. Running classic Levenshtein edit distance against 100M phrases takes seconds; even running a Levenshtein automaton on every keystroke wastes CPU when 85% of prefixes are spelled correctly.
2. **The PR & Legal Nightmare (Instant Safety / PII Takedowns):** Imagine a viral coordinated campaign injecting a defamatory completion next to a public figure's name, an accidental PII leak (someone's leaked SSN/phone number trending), or a court-ordered takedown. Waiting 60 minutes for the next hourly FST rebuild—or 10 minutes for CDN TTL expiration—causes massive legal and brand damage.

#### Trade-Off Matrix (Typo Tolerance)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Brute-Force Edit Distance / BK-Tree** | Exact edit distance. | Far too slow (`O(N)` / hundreds of ms) at 100M phrases. | Small dictionaries (< 50K words). |
| **B. Unconditional Levenshtein Automaton on FST** | Handles arbitrary edits over FST. | High CPU branching factor on short prefixes (edit distance 1 on 2-char prefix explodes!). | Secondary fallback for length >= 4. |
| **C. Conditional SymSpell (Symmetric Delete) + Keyboard-Weighted Rerank** | **`O(1)` hash lookups** (< 3ms); tiny index for top 2M head prefixes; only invoked when exact lookup returns `< K` hits. | Requires precomputed delete-key table in snapshot; best limited to edit distance 1 (length 4–6) and distance 2 (length >= 7). | **Chosen Approach** (Sub-10ms fuzzy recovery). |

#### Concrete Mechanics
1. **Conditional Typo Tolerance via SymSpell (Symmetric Delete):**
   - **Never run fuzzy search if exact match succeeds!** Trigger fuzzy lookup *only* when `prefix.length >= 4` AND exact FST lookup returns fewer than `K` results (or top score falls below confidence threshold).
   - **How SymSpell achieves `< 3ms`:** Instead of generating all insertions/substitutions/transpositions at query time (thousands of variants), precompute **deletes only** (edit distance 1) for the top 2M canonical prefix tokens during the offline Snapshot Build and store them in Section D of the `mmap` snapshot (`delete_key -> [candidate_phrase_ids]`).
   - At query time for `"iphnoe"`, generate its 1-character deletes (`"phnoe"`, `"ihnoe"`, `"ipnoe"`, `"iphoe"`, `"iphne"`, `"iphno"`) — only `L` hashes! Look them up in `O(1)` against the delete table; `"iphoe"` collides immediately with the precomputed delete of `"iphone"`!
   - Rank fuzzy candidates by combining `phrase_ewma_score` with **QWERTY keyboard-proximity penalty** (e.g., `'o'` <-> `'p'` adjacent slip costs `0.4`, whereas `'o'` <-> `'z'` costs `1.0`).
2. **Dual-Layer Safety, PII & Emergency Blocklist (`< 10s` Global Kill-Switch):**
   - **Layer 1 — Offline Scrubbing (Build Time):** During Spark build and Flink trend ingestion, run regex/checksum PII detectors (Luhn credit cards, SSNs, email/phone patterns), profanity/slur dictionaries, and ML safety classifiers so toxic phrases never enter the FST.
   - **Layer 2 — Runtime Push Blocklist (`< 10s` Global Propagation):** Every Edge PoP (via Edge KV/Worker config) and Regional Aggregator maintains an in-memory compiled **Aho-Corasick multi-pattern automaton** + exact normalized phrase hash set pushed over pub/sub from the Safety Control Plane.
   - Because each FST node pre-caches **`Top-(K+M)` (Top-15 for K=8–10)**, filtering out 2–3 newly blocklisted items at runtime still yields a full, clean suggestion list with zero extra shard calls and `< 0.2ms` overhead.
   - **Sensitive-Intent Overrides:** For self-harm/crisis triggers (e.g., `"how to end..."`), the blocklist suppresses normal completions completely and returns a curated helpline/empty payload.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Corrupt / Truncated FST Snapshot Published** | Shards crash-loop on swap, causing global outage. | **Multi-Stage Canary Rollout + Checksum Gate:** Verify SHA-256, verify phrase count within `±15%` of previous snapshot, replay 5,000 golden queries on a 1% canary shard before rolling out globally; retain previous `Slot A` on disk for instant `< 1s` rollback. |
| **Personal History KV (Redis/Dynamo) Slowdown or Outage** | Adds 200ms+ tail latency to every keystroke, breaching 50ms SLO. | **Strict 10ms Timeout + Circuit Breaker:** Aggregator trips circuit breaker after error/timeout spike and immediately serves pure Global/Regional suggestions—users barely notice a brief loss of personal history. |
| **Botnet / Adversarial Autocomplete Bombing** | Bots spam 500K fake searches for `"brand_x scam"` to hijack Flink Trending Overlay. | **Anti-Abuse Guardrails in Flink:** Count **HyperLogLog unique authenticated users + `/24` IP subnets + ASN diversity** (never raw request count); require signed-in reputation weight for breaking-trend triggers; cap single-ASN contribution. |
| **Prefix Shard Replica Hang / GC / Node Crash** | Requests to `["an".."bi"]` time out at p99. | **Hedged Requests (Tail-Latency Mitigation):** If primary replica for a shard hasn't responded in `6ms`, Aggregator fires a speculative hedged read to a secondary replica in the same region and takes the first response (bounded to `< 5%` extra QPS via token budget). |
| **Entire Regional Origin Outage** | Users in US-West get 5xx on origin misses. | **CDN `stale-if-error=3600`** continues serving cached 1–3 char prefixes indefinitely while Anycast/DNS fails origin misses over to the next nearest healthy region (US-Central) with only `+20ms` RTT penalty. |

### Resiliency Patterns
- **Graceful Feature Shedding (Load-Shedding Ladder):** Under extreme load (e.g., World Cup Final + origin degradation), Aggregators automatically shed features in order before dropping traffic:
  1. Disable SymSpell fuzzy fallback -> 2. Bypass Personal History KV -> 3. Disable Trend Overlay merge -> 4. Serve pure cached/Core FST Top-K.
- **Zero-Allocation Hot Path:** Write Prefix Shard servers in Rust or C++ (or off-heap Java/Go with pre-allocated byte buffers) over `mmap` snapshots to eliminate GC tail-latency spikes at 120K QPS/region.
- **Request Coalescing (Singleflight):** On Edge CDN (Origin Shield) and Regional Aggregators, coalesce identical concurrent cache-miss prefix lookups (`"earthquake tokyo"`) into a single shard RPC, preventing thundering herds during breaking news.

### Observability, Privacy & Security
- **Golden SLIs & Dashboards:**
  - *Latency:* End-to-end RUM (Real User Monitoring) keystroke-to-paint p50/p95/p99, Edge CDN cache hit ratio (alert if `< 55%`), Shard lookup p99 (`< 5ms`), Hedged request rate.
  - *Quality & Freshness:* **Suggestion Acceptance Rate (CTR)**, Mean Reciprocal Rank (MRR) of clicked suggestion, **Zero-Result Rate** (tracks fuzzy fallback effectiveness), Snapshot age (`NOW() - snapshot_ts`), and Flink trend-detection lag (`< 2 min`).
  - *Safety (P0 Page):* Blocklist propagation lag across all PoPs (`< 10s`), PII detector trigger rate, anomalous trend-spike velocity alerts.
- **Privacy Compliance:** Raw query logs scrub IP/user IDs into rotating salted hashes before entering Spark/Flink; global corpus enforces strict `k-anonymity >= 50`; user-initiated "Clear Search History" or GDPR delete calls issue immediate `DEL hist:{user_id}:*` + tombstone propagation across regional replicas.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle non-English, CJK (Chinese/Japanese/Korean), and RTL (Arabic/Hebrew) languages where users compose characters via IME?**
> Normalize all keys to UTF-8 Unicode **NFKC** (preserving case-folded display strings separately). For CJK languages, users type phonetic Latin/Pinyin (`"beij"` -> `"北京"` / `"beijing"`) or Kana before committing Kanji; therefore, index **both** raw native scripts and romanized/Pinyin prefix edges inside locale-specific FSTs (`zh-CN`, `ja-JP`). Crucially, the client hooks browser `compositionstart` / `compositionend` events so intermediate broken IME states don't spam invalid requests.

**Q2: Amazon and Walmart need *infix / multi-word* matching (typing `"pro max"` should match `"apple iphone 17 pro max"`, not just prefixes). How do you adapt the Trie?**
> A pure prefix Trie only matches from index 0. To support word-boundary infix matching cleanly without exploding RAM, index **word-level suffixes** (shifted phrases starting at each significant word boundary, e.g., `"iphone 17 pro max"` and `"pro max"` pointing back to the canonical `phrase_id` `"apple iphone 17 pro max"`, excluding stop words like `"the"`, `"of"`). Because our Phrase Arena stores strings once and nodes only store 4-byte `phrase_id`s, word-suffix indexing adds only ~2x–2.5x FST node size while preserving `O(L)` lookup speed!

**Q3: How do you handle "cold-start" items in E-Commerce (e.g., Amazon or Adobe launching a brand-new product SKU with zero search history)?**
> Relying purely on historical query logs leaves brand-new products unsearchable via typeahead until thousands of people manually type them. Add a **Catalog Seed Feed** into the Snapshot Builder (and Flink Overlay for instant launches) that injects curated titles, SKUs, and brand names with a synthetic prior score (`catalog_boost_score`) that decays smoothly as real user search volume takes over.

**Q4: What if a user types a super-long tail query (e.g., 8 words: `"best noise cancelling headphones under 200"`) that isn't in the Trie?**
> Don't return an empty dropdown! Apply **Last-Token Suffix Completion**: keep the first `N-1` words fixed as context (`"best noise cancelling headphones under "`) and run prefix lookup on the trailing 1–2 tokens (`"under 200"` or `"200"`), optionally scoped by a lightweight bigram/category language model, then stitch the completed suffix back onto the user's prefix.

**Q5: How do you safely A/B test a new ranking formula (e.g., changing EWMA half-life or trend boost weight) without blowing up CDN cache hit rates or RAM?**
> Never split the Edge CDN cache into 50 experiment buckets! For **offline ranking experiments** (EWMA weights), route a small traffic slice (`1–5%`) of origin-eligible users to a dedicated **Shadow/Experiment Shard Fleet** loaded with the candidate FST snapshot, or pass `Top-20` raw feature scores `(ewma, trend, geo)` from the shard to the Aggregator so online re-weighting experiments can be evaluated dynamically in the Aggregator with zero extra FST memory. Measure success via **Suggestion CTR**, **Keystrokes Saved**, and **Zero-Reformulation Rate** (whether the user immediately re-typed after clicking).

**Q6: How do you handle GDPR "Right to be Forgotten" if a user demands all their search data be deleted?**
> Personal history is trivial: issue an immediate `DELETE` on `hist:{user_id}:*` in the Personal History KV store (and invalidate client local storage on next sync). For the global FST, because global phrases require **k-anonymity (`>= 50` distinct users)** and store only aggregated anonymized counters (never user IDs), individual deletion does not require mutating the global FST. If the request involves personal PII/doxxing (e.g., a person's name + home address), push it immediately to the **< 10s Emergency Safety Blocklist** and add a permanent suppression rule to the Spark Snapshot Builder.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Traffic Funnel** | **5M+ peak raw keystrokes/s** -> Client 80ms debounce + LRU (`-45%`) -> **CDN 1–3 char cache (`-65%`)** -> ~960K Origin QPS globally. |
| **Serving Data Structure** | **Compressed Radix Trie / FST** + contiguous UTF-8 Phrase Arena + **pre-computed `Top-(K+M)` (`Top-15`)** of 4-byte IDs at every node -> **`O(L)`** lookup (`< 2ms`), ~11 GB/locale. |
| **Lock-Free Updates** | Immutable read-only **`mmap` snapshots** swapped via **atomic blue-green pointer flip** (zero RW locks, zero GC pauses). |
| **Sharding & Skew** | **Frequency-weighted prefix-range sharding** (never uniform `a–z`) via etcd Shard Map + stateless read replicas + CDN absorption for hot prefixes. |
| **Freshness & Decay** | **Dual-Speed Pipeline:** Hourly Spark batch with **EWMA half-life decay** (fades 2024 queries) + **Flink 5-min Z-score Trend Overlay** (surfaces 2026 breaking events in `< 2 min`). |
| **Geo & Personalization** | Anonymous coarse **Geo-Locale CDN cache keys** + session-prefetched (or parallel 10ms-capped) **Personal History KV** (last 50 queries) blended at client/aggregator. |
| **Typo Tolerance** | **Conditional SymSpell** (1-edit delete table in snapshot) + QWERTY proximity penalty; triggered *only* when exact FST returns `< K` hits (`length >= 4`). |
| **Safety & Privacy** | Build-time PII/profanity scrubbing + **k-anonymity (`>= 50` users)** + **`< 10s` push-based Aho-Corasick Blocklist** backed by `Top-(K+M)` over-fetch buffer. |
