# Design a Web-Scale Search Engine (Distributed Web Crawler, Inverted Index & Ranking)

> **Target Context:** Search Infrastructure (Google, Microsoft Bing, Amazon Search)

---

## 1. Problem Overview & Core Architectural Tension

A Web-Scale Search Engine continuously discovers, fetches, renders, deduplicates, and indexes the living public web—over **100 billion pages**—and answers arbitrary free-text user queries in **under 200ms at p99** with high semantic relevance and breaking-news freshness. Unlike an enterprise database where schemas are clean and writes are trusted, a web search engine operates over an adversarial, noisy, infinitely large graph of untrusted HTML, dynamic JavaScript, duplicate mirrors, and SEO spam.

Three core architectural tensions make this system notoriously hard at scale:

1. **Web-Scale Throughput & Freshness vs. Politeness & Crawl Budget:** The crawler must ingest billions of pages per day and capture breaking news within seconds, yet it must never DDoS origin servers, fall into infinite dynamic spider traps, or burn massive headless-browser compute on low-value spam.
2. **Petabyte-Scale Fan-Out vs. Sub-200ms Tail Latency:** Searching 100B+ documents requires partitioning the index across ~1,000 shards. Fanning out every query to 1,000 nodes creates severe **tail-latency amplification**: even if every shard responds in 30ms at p99, the probability that *at least one* of 1,000 shards hits a slow tail is `1 - 0.99^1000 = 99.996%`.
3. **Continuous Index Mutations vs. Read-Optimized Bit-Packed Compression:** Serving 100K+ QPS requires tightly bit-packed, immutable inverted index posting lists laid out sequentially on NVMe/RAM for SIMD scanning. Mutating compressed posting lists in place on every crawled update would shatter read performance and lock contention.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Distributed Polite Web Crawling:** Continuously discover, prioritize, fetch, and selectively render (JS/DOM) web pages while strictly honoring `robots.txt`, crawl-delay directives, and per-host politeness limits.
2. **Content Extraction & Deduplication:** Parse untrusted HTML, extract body text, titles, structured metadata, and anchor text, resolve canonical URLs, detect spider traps, and eliminate exact and near-duplicate pages.
3. **Distributed Inverted Indexing & Tiered Freshness:** Build and continuously update compressed inverted indexes, link graphs, and forward document stores—supporting both full-corpus rebuilds and sub-minute breaking-news ingestion.
4. **Low-Latency Query Serving & Multi-Stage Ranking:** Execute multi-term, phrase, and semantic queries across the corpus, rank candidates using lexical relevance (BM25), link authority (PageRank), and neural semantic reranking, and return top-K results with query-biased snippets.
5. **Urgent Removals & Policy Enforcement:** Support immediate de-indexing for legal takedowns (DMCA/GDPR), 404/noindex signals, and adversarial spam demotion without waiting for batch index rebuilds.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Corpus Scale** | **100B+ indexed web pages** (~500B+ discovered URLs tracked in CrawlDB). |
| **Query Throughput** | **100K QPS average**, **300K QPS peak** globally across regional data centers. |
| **Query Latency** | `< 80ms` p50, **`< 200ms` p99** end-to-end (including network, scatter-gather, reranking, and snippet generation). |
| **Availability** | **99.99%** for Query Serving (AP-leaning: prefer graceful partial results over `5xx` errors); durable async pipelines for Crawling & Indexing. |
| **Freshness & Consistency** | Eventual consistency; **Tier-0 Breaking News indexed in `< 10–60s`**; Tier-1 high-authority pages refreshed hourly–daily; Tier-2 long-tail refreshed weekly–monthly. |
| **Crawl Throughput** | **~5B pages/day** (~58K pages/sec sustained, ~100K pages/sec peak). |
| **Safety & Isolation** | Strict `robots.txt` compliance, sandboxed HTML/JS execution (prevent RCE/zip-bombs), and instant `< 5s` global takedown propagation. |

### Out of Scope
- Sponsored search / real-time ad auction bidding (parallel service merged at the SERP composer).
- Multimodal binary image/video pixel search, Maps/Local geospatial stack, and generative LLM answer summaries (downstream RAG layer over top-K organic hits).
- Query autocomplete / prefix typeahead service (separate trie-based serving tier).

---

## 3. Back-of-the-Envelope Estimations

Assume a global search engine at **Google / Bing** scale: **100B indexed web pages**, **5B pages crawled/day**, and **100K avg / 300K peak QPS**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Raw HTML Corpus** | 100B pages × 50 KB avg raw HTML | **5 PB raw (~1.5 PB Zstd)** |
| **Forward Doc Store (Text/Meta)** | 100B pages × 10 KB parsed text + metadata | **1 PB raw (~300 TB compressed)** |
| **Total Inverted Postings** | 100B docs × 500 unique terms/doc | **50 Trillion (`5×10^13`) postings** |
| **Compressed Inverted Index** | 50T postings × ~4 B avg (delta docID + TF + pos + skip) | **~200 TB total index** |
| **Tiered Index Footprint** | Tier-0 (1B breaking): ~2 TB RAM; Tier-1 (top 15B): ~30 TB; Tier-2 (85B): ~170 TB | **2 TB RAM + 30 TB Hot + 170 TB Cold** |
| **Link Graph (PageRank)** | 100B nodes × 15 avg outlinks = 1.5T edges × 8 B | **~12 TB raw (~4 TB compressed)** |
| **Crawl Rate & Ingress BW** | 5B pages/day ≈ 58K pages/sec × 50 KB | **~2.9 GB/s (~23 Gbps avg, 40 Gbps peak)** |
| **Index Shard Count** | 200 TB / ~200 GB per NVMe+RAM leaf node | **~1,000 leaf shards/replica** (Tier-1: ~150) |
| **Query Serving (Post-Cache)** | 300K peak QPS × 50% cache miss rate | **~150K QPS hitting index tiers** |

### Architectural Implications
- **Tiered Indexing Cuts Fan-Out by 6.5x:** Scanning all 1,000 shards for every query is prohibitively expensive and destroys p99 latency. Because **85%+ of queries** are fully satisfied by the top 15% highest-authority pages plus breaking news, serving `Tier-0 (RAM) + Tier-1 (~150 shards)` first and cascading to `Tier-2 (~850 shards)` only on low-confidence misses slashes compute cost and tail latency.
- **Bit-Packed Compression + Early Termination Are Mandatory:** Uncompressed, 50 trillion postings would exceed 400–600 TB and saturate NVMe bandwidth at 150K QPS. Assigning DocIDs by authority, compressing postings with **Delta + PForDelta**, and skipping 95%+ of blocks via **Block-Max WAND** keeps leaf execution under `20–30ms`.
- **Selective Headless JS Rendering:** Fetching static HTML at 58K pages/sec is I/O-bound and cheap; executing headless Chromium on every page would require 100K+ CPU cores. Rendering must be split into a cheap static fetch wave and a strictly budgeted JS rendering wave.

---

## 4. Core Entities & Data Model

A web search engine separates **crawl metadata**, **immutable document payloads**, **bit-packed inverted index segments**, and **offline graph authority**. General-purpose relational databases cannot serve sub-20ms multi-term intersections over 50 trillion postings; each workload uses a purpose-built storage engine.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **URL CrawlDB & Host Metadata** | **Bigtable / ScyllaDB / HBase** (Wide-Column KV) | Handles 500B+ rows at 100K+ writes/sec; keying by **reversed host** (`com.example.www/path`) co-locates all URLs of a domain for fast host-level policy scans and `robots.txt` joins. |
| **URL Frontier Queues** | **Partitioned RocksDB + In-Memory Heap** (per crawler shard) | Durable disk-backed FIFO back queues with sub-millisecond in-memory politeness scheduling. |
| **Raw HTML & Link Graph** | **Distributed File System (Colossus / HDFS / S3)** | Petabyte-scale sequential throughput for batch MapReduce/Spark PageRank and index rebuilds at minimal $/TB. |
| **Forward Document Store** | **Sharded NVMe KV Store (RocksDB / Bigtable)** | Fast random point-reads by `doc_id` (`< 5ms`) to fetch titles, URLs, and text chunks for snippet generation on only the final top 10–50 hits. |
| **Inverted Index Segments** | **Custom Immutable Binary Segments (`mmap` / Direct I/O)** | SIMD-aligned PForDelta blocks, skip pointers, and Block-Max WAND upper-bound metadata cannot be expressed efficiently in generic B-Trees. |
| **Query Result & DNS Caches** | **Redis / Memcached Cluster** + **Local Unbound DNS** | Absorbs 40–60% of Zipfian query traffic and eliminates repeated external DNS RTTs during crawling. |

### Concrete Schema & Binary Layout Outline

```sql
-- 1. URL CrawlDB (Wide-Column Store, Row Key = reversed_host + "#" + url_hash)
-- Example row key: "com.nytimes.www#8f91a3c2..."
CREATE TABLE url_crawl_db (
  row_key          VARCHAR(128) PRIMARY KEY, -- Domain-locality prefix!
  canonical_url    TEXT         NOT NULL,
  doc_id           BIGINT,                   -- Assigned after dedup/ranking
  http_status      SMALLINT     NOT NULL,
  content_simhash  BIGINT       NOT NULL,    -- 64-bit near-duplicate fingerprint
  pagerank_score   FLOAT        NOT NULL,    -- Offline authority prior [0..1]
  change_freq_hrs  INT          NOT NULL,    -- Adaptive recrawl interval
  render_mode      VARCHAR(16)  NOT NULL,    -- STATIC_HTML | HEADLESS_JS
  last_crawled_at  TIMESTAMP    NOT NULL,
  next_crawl_at    TIMESTAMP    NOT NULL,
  etag_header      VARCHAR(128)
);

-- 2. Forward Document Store (Sharded by doc_id, NVMe KV)
CREATE TABLE doc_forward_store (
  doc_id           BIGINT       PRIMARY KEY, -- Ordered by descending PageRank!
  url              TEXT         NOT NULL,
  host_hash        BIGINT       NOT NULL,    -- Used for SERP domain diversity
  title            TEXT         NOT NULL,
  clean_text_zstd  BYTEA        NOT NULL,    -- Compressed text for snippet gen
  static_rank      FLOAT        NOT NULL,    -- PageRank + TrustRank + Spam score
  embedding_int8   BYTEA,                    -- Quantized dense vector (768d)
  published_at     TIMESTAMP,
  indexed_at       TIMESTAMP    NOT NULL
);
```

```text
3. Custom Inverted Index Segment Layout (Immutable, Per-Shard Binary File)

[Term Dict: FST in RAM] --> term="coffee" -> offset 0x4A10, df=84,210,192
                                                    |
                                                    v
+-------------------------------------------------------------------------+
| Skip Table (1 entry per 128 docs):                                      |
|  [Blk 0: maxDoc=412, maxScore=4.82, off=0]                              |
|  [Blk 1: maxDoc=980, maxScore=3.15, off=312] ...                        |
+-------------------------------------------------------------------------+
| Posting Block 0 (128 docs, SIMD PForDelta):                             |
|  DocID Deltas : [12, 3, 1, 7, 2, ...]   (bit-packed, outliers patched)  |
|  Term Freqs   : [4, 1, 2, 1, 6, ...]    (delta/VarByte compressed)      |
|  Pos Offsets  : ptr -> Separate Position Stream (loaded lazily!)        |
+-------------------------------------------------------------------------+
```

> **Why `doc_id` is ordered by descending PageRank:** Assigning lower integer DocIDs (`0, 1, 2...`) to the highest-authority pages packs the web's most important documents into the earliest blocks of every posting list. This simultaneously improves delta compression locality and lets Block-Max WAND establish a high top-K score threshold almost immediately.

---

## 5. API & System Interface Contract

### 1. Public Search Query API (External REST / HTTP2)
```http
GET /v1/search?q=distributed+consensus+raft&lang=en&region=US&page_size=10
X-Request-Id: req_9a81f02c
```
**Response (`200 OK`, `< 200ms` p99):**
```json
{
  "query_id": "qry_7721a8",
  "normalized_query": "distributed consensus raft",
  "total_estimated_hits": 1482000,
  "partial_results": false,
  "results": [
    {
      "doc_id": 491820,
      "url": "https://raft.github.io/raft.pdf",
      "title": "In Search of an Understandable Consensus Algorithm",
      "snippet": "...Raft is a <b>consensus</b> algorithm designed to be easy...",
      "published_at": "2014-05-20T00:00:00Z"
    }
  ],
  "next_cursor": "eyJvZmZzZXQiOjEwfQ==",
  "served_tiers": ["tier0", "tier1"],
  "latency_ms": 64
}
```

### 2. Internal Scatter-Gather Leaf RPC (gRPC)
```protobuf
rpc SearchShard(ShardQueryRequest) returns (ShardQueryResponse);

message ShardQueryRequest {
  string query_id      = 1;
  QueryAST parsed_ast  = 2;    // Terms, phrases, filters, synonym weights
  bytes query_vec_int8 = 3;    // Quantized Bi-Encoder query embedding
  uint32 top_k         = 4;    // e.g., 100 candidates per shard
  uint32 deadline_ms   = 5;    // Strict leaf budget (e.g., 45ms)
  bool partial_ok      = 6;    // Return best top-K found if deadline hits
}
```

### 3. Real-Time Breaking-News / Publisher Push API (Tier-0 Ingest)
```http
POST /v1/indexing/push
Idempotency-Key: push_reuters_20261221_9912
Authorization: Bearer <publisher_token>
```
```json
{
  "url": "https://www.reuters.com/world/breaking-update-123",
  "action": "UPSERT",
  "priority": "BREAKING_NEWS",
  "published_at": "2026-12-21T17:05:00Z"
}
```
*Returns `202 Accepted`; bypasses normal crawl queues into a fast-track high-priority crawler lane and streams straight into Tier-0 RAM segments.*

### 4. Urgent Legal / Policy De-Indexing API (Global Tombstone)
```http
POST /v1/admin/takedown
Idempotency-Key: dmca_case_88412
```
```json
{
  "target_urls": ["https://example.com/leaked-doc"],
  "reason": "DMCA_LEGAL",
  "effective_immediately": true
}
```
*Writes to the **Global Tombstone Log** and broadcasts `doc_id`/`url_hash` to every regional Query Root and Leaf Shard within `< 5 seconds`.*

---

## 6. High-Level Design (HLD) — Working Baseline

The system is cleanly split into two decoupled halves: an **Asynchronous Ingestion & Indexing Plane** (Crawl -> Render -> Dedup -> Graph/Index Build) and a **Low-Latency Online Serving Plane** (Query Rewrite -> Cache -> Scatter-Gather -> Multi-Stage Ranking -> Snippets).

```text
==================== INGESTION & INDEXING PLANE (ASYNC) ===================
+--------------+   +---------------+   +--------------+   +---------------+
| URL Frontier |-->| Fetcher & JS  |-->| HTML Parser  |-->| Link Extract  |
| (Mercator)   |   | Render Fleet  |   | & SimHash    |   | -> CrawlDB    |
+------+-------+   +---------------+   +------+-------+   +-------+-------+
       ^                                      |                   |
       +---------(New / Recrawl URLs)---------+                   v
                                              |          +----------------+
              +-------------------------------+          | Offline Graph  |
              | (Clean Docs + Breaking Stream)           | (PageRank/Spam)|
              v                                          +--------+-------+
    +---------+----------+   +--------------------+               |
    | Tier-0 Real-Time   |   | Batch Indexer      |<--------------+
    | Stream Indexer     |   | (MapReduce/Spark)  |
    +---------+----------+   +---------+----------+
              | (RAM segs)             | (Immutable SSD segs: T1 & T2)
==============|========================|===================================
              v                        v
================ ONLINE QUERY SERVING PLANE (< 200ms p99) =================
+--------+   +---------------+   +--------------+   +---------------------+
| User / |-->| Query Rewriter|-->| Query Result |   | Global Tombstone    |
| Edge   |   | (Spell/Intent)|   | Cache (Redis)|   | Filter (DMCA/404)   |
+--------+   +-------+-------+   +------+-------+   +----------+----------+
                     | (Cache Miss)     | (Hit: 50%)           |
                     v                  +--------------------->|
            +--------+--------+                                v
            | Root Aggregator |---> [Tier-0 RAM]  (Breaking)   |
            | & Tree Mergers  |---> [Tier-1 SSD]  (Top 15B)    |
            +--------+--------+---> [Tier-2 SSD]  (Fallback)   |
                     | (Top ~10K merged candidates)            |
                     v                                         |
            +--------+--------+   +--------------------+       |
            | L2 GBDT + L3    |-->| Snippet Engine &   |------>+--> SERP
            | Neural Reranker |   | Forward Doc Store  |
            +-----------------+   +--------------------+
```

### Write Path Walkthrough (Crawl-to-Index Pipeline)
1. **Frontier Scheduling:** Domain-sharded crawlers pop eligible URLs from the **Mercator URL Frontier**, prioritizing high-PageRank and fast-changing pages while enforcing per-host politeness timers.
2. **Fetch & Selective Render:** Workers resolve DNS locally, verify cached `robots.txt`, fetch raw HTML, and route SPA/JS-heavy pages to a budgeted Headless Chromium pool.
3. **Parse, Dedup & Link Extraction:** Sandboxed parsers extract clean text, anchor text, and outbound links. A **64-bit SimHash** check drops near-duplicate pages; newly discovered URLs are normalized, spider-trap filtered, and fed back into `CrawlDB` and the Frontier.
4. **Offline Authority & Indexing:** Periodic batch jobs compute **PageRank** and **TrustRank** over the 1.5T-edge link graph and build sorted, compressed **Tier-1 / Tier-2 index segments** (plus dense embeddings) pushed atomically to regional leaf shards. In parallel, breaking-news pages stream directly via Kafka into **Tier-0 RAM segments** within seconds.

### Read Path Walkthrough (Query-to-SERP Pipeline)
1. **Query Understanding:** The **Query Rewriter** normalizes text, fixes spelling, detects language/geo, computes a query embedding, and classifies intent (e.g., *Query Deserves Freshness* for breaking news).
2. **Query Result Cache:** For non-breaking head queries, the **Query Cache** returns precomputed SERPs in `< 15ms` (~40–60% hit rate).
3. **Tiered Scatter-Gather:** On cache miss, the **Root Aggregator** fans out via mid-tier mergers to **Tier-0 (RAM)** and **Tier-1 (~150 shards)** in parallel. Each leaf evaluates BM25 (via Block-Max WAND) + ANN vector retrieval + static PageRank to return its top ~100 candidates. Only if confidence is low does the Root cascade to **Tier-2 (~850 shards)**.
4. **Multi-Stage Ranking & Snippets:** The merged top ~10K candidates pass through **L2 GBDT (10K -> 100)** and **L3 Neural Cross-Encoder (100 -> 10)** on GPUs. The **Snippet Engine** fetches compressed text for the final 10–20 DocIDs from the Forward Store, strips any URLs in the **Global Tombstone Filter**, applies domain diversity, and returns the SERP.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram hides five brutal engineering walls that break naive search engines at 100B-page scale. Let's solve each one systematically.

---

### Deep Dive 1: Distributed Polite Web Crawler (Mercator Frontier, DNS, JS Budget & SimHash)

#### The Bottleneck & Failure Scenario
A naive distributed crawler collapses under four real-world failures:
1. **Politeness vs. Priority Clash:** If you use a single priority queue ordered by PageRank, 500 workers simultaneously pull 500 URLs from `nytimes.com`, DDoSing the site and getting our crawler IPs banned.
2. **DNS & `robots.txt` Bottleneck:** Resolving 58K DNS lookups/sec against external resolvers saturates network latency (50–200ms per uncached lookup).
3. **Spider Traps & JS Compute Explosion:** Malicious or buggy sites generate infinite URLs (`/calendar/2099/01/01?sort=asc&ref=...`), while running headless Chromium on every page burns 100x more CPU than static HTTP fetches.
4. **Web Duplication (~30% of the Web):** Syndicated news articles, mirrors, and session-ID URLs waste 30% of crawl bandwidth and pollute top-10 search results with identical copies.

#### Trade-Off Matrix (URL Frontier Scheduling)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Naive FIFO URL Queue (Kafka/BFS)** | Simple, high throughput. | Ignores PageRank/freshness; hammers single hosts concurrently (violates politeness). | Small single-site scrapers. |
| **B. Single Global Priority Queue** | Always crawls highest-value URLs first. | Severe lock contention; bursts hit one domain repeatedly, causing HTTP `429`/`503` bans. | Never for multi-host web crawling. |
| **C. Mercator Two-Stage Frontier (Front Priority Queues + Back Per-Host Queues)** | Decouples **what** to crawl (priority/freshness) from **when** to crawl (per-host politeness); scales horizontally by host hash. | Extra routing table & min-heap state to persist across restarts. | **Chosen Approach** (Google/Bing/CommonCrawl standard). |

#### Concrete Mechanics
1. **Domain-Sharded Crawler Fleet + Local DNS Cache:** Partition URLs across crawler nodes by `consistent_hash(host)`. Because one crawler shard owns all URLs for `example.com`, it needs **zero distributed locks** for politeness, achieves >99% hit rates on its local `robots.txt` and **non-blocking async DNS cache**, and keeps persistent HTTP/2 connections warm.
2. **Mercator Two-Stage Frontier:**
   - **Front Queues (`F` queues, e.g., 16 priority buckets):** Incoming URLs are scored by `PageRank + adaptive change_freq` and placed in a priority bucket.
   - **Back Queues (`B` queues, e.g., 3x worker threads):** Each non-empty back queue holds URLs for **strictly one host** (enforced via a `Host -> BackQueue` routing table). When a back queue empties, a biased selector refills it from the Front Queues (favoring high-priority queues without starving low ones).
   - **Politeness Min-Heap:** Tracks `(next_allowed_fetch_time, back_queue_id)`. After finishing a fetch taking `t` ms, the worker re-inserts the queue at `now + max(robots_crawl_delay, 10 * t)`—automatically backing off slow servers.

```text
[Incoming URLs] --> [Prioritizer (PageRank + Freshness)]
                             |
              +--------------+--------------+
              v              v              v
          [Front Q1]    [Front Q2] ...  [Front Q16]   (Priority Tiers)
              +--------------+--------------+
                             | (Biased Selector)
                             v
             [Back-Queue Router + Host-to-Queue Map]
              |              |              |
              v              v              v
        [BQ 1: cnn]    [BQ 2: bbc]    [BQ 3: mit]     (1 Host per Queue!)
              +--------------+--------------+
                             |
                             v
         [Min-Heap ordered by next_allowed_fetch_ts]  (Politeness Gate)
                             |
                             v
                    [Async Fetch Workers]
```

3. **Two-Wave JS Rendering & Spider-Trap Defense:** Wave 1 executes cheap static HTTP fetches. Only pages matching SPA heuristics (empty DOM shell, `noscript` warnings, high-PageRank domains) are queued into Wave 2's sandboxed **Headless Chromium Pool** capped by per-domain render budgets. Spider traps are blocked by URL path-depth limits (`<= 12`), repeating path-segment detection (`/a/b/a/b`), query-parameter stripping, and strict per-host crawl caps.
4. **SimHash Near-Duplicate Elimination (64-bit + Pigeonhole Index):** Compute a 64-bit **SimHash** over weighted document shingles. Two pages are near-duplicates if their Hamming distance `<= 3`. Checking 100B hashes linearly is impossible; by the **Pigeonhole Principle**, split the 64-bit hash into **4 × 16-bit bands** across 4 in-memory/KV lookup tables. Any two hashes within Hamming distance 3 *must* share at least one exact 16-bit band, reducing lookup from `O(N)` to `O(1)` bucket probes.

---

### Deep Dive 2: Distributed Inverted Index Sharding, Compression & Block-Max WAND

#### The Bottleneck & Failure Scenario
Once we have 100B clean pages and 50 trillion postings (~200 TB compressed), two decisions make or break serving latency:
1. How do we shard the 200 TB index across 1,000 leaf servers?
2. For a common multi-word query like `"best coffee near me"`, each term matches **billions of documents**. Decompressing and intersecting billions of postings on every query would melt CPU and blow our 200ms budget by 100x.

#### Trade-Off Matrix (Index Sharding Strategy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Term-Partitioned (Global Index sharded by `hash(term)`)** | Only contacts `k` shards for a `k`-term query (low fan-out). | **Fatal flaws at web scale:** Hot terms (`"news"`, `"weather"`) create massive hotspots; multi-term intersection must ship gigabytes of posting lists across the network; losing 1 shard kills all queries containing its terms. | Small static single-term lookup corpora. |
| **B. Document-Partitioned (Local Index sharded by `hash(doc_id)`)** | Zero cross-shard posting transfers (intersections run 100% locally in RAM/NVMe); uniform load balance; losing 1 shard only drops 0.1% of docs (graceful degradation). | Requires scatter-gather across shards (solved via Tiered Indexing + Tree Mergers + Hedging). | **Chosen Approach** (Universal across Google, Bing, Lucene/Elasticsearch). |

#### Concrete Mechanics
1. **Posting-List Compression (Delta + PForDelta + Skip Pointers):**
   - Within each shard, posting lists are sorted by ascending `doc_id` (where lower DocIDs have higher PageRank).
   - **Delta Encoding** turns large 64-bit IDs (`[100040, 100045, 100051]`) into tiny gaps (`[100040, 5, 6]`).
   - **PForDelta (Patched Frame-of-Reference)** groups deltas into **128-integer blocks**: choose bit-width `b` so 90%+ of deltas fit in `b` bits (unpackable in nanoseconds using AVX2/NEON SIMD), and store the rare >`2^b` outliers in a compact exception patch list at the end of the block.
   - **Skip Pointers** sit above every 128-doc block so `AND` intersections leap directly to `advance(target_doc_id)` without decompressing intermediate blocks.
2. **Block-Max WAND (BMW) Early Termination:**
   - Standard WAND stores one global `max_score(term)` per term—which is skewed by a single spammy high-TF document.
   - **Block-Max WAND** stores each 128-doc block's local upper bound (`block_max_score`) inside the skip table.
   - While evaluating a query for top `K = 100`, the shard maintains a min-heap whose smallest entry is threshold `theta`. Before decompressing any block containing candidate `doc_id`, it checks:
     `SUM(block_max_score for aligned query terms) <= theta`
   - If true, **none of the 128 documents in that block can mathematically enter the top K**—so the engine jumps straight past the entire block without decompressing a single byte! Combined with PageRank-ordered DocIDs (which push `theta` high immediately), BMW skips **90–98% of postings** while remaining **100% rank-safe (exact)** for additive scoring.

```text
Query: "distributed" + "consensus"  |  Current Top-100 Threshold: theta = 7.4

Term "distributed": [Blk 0: max=4.2] [Blk 1: max=2.1] [Blk 2: max=5.0]
Term "consensus"  : [Blk 0: max=4.5] [Blk 1: max=1.9] [Blk 2: max=4.8]
                         |                |                |
Upper Bound Sum   :     8.7              4.0              9.8
Action            :  DECOMPRESS       SKIP BLOCK!      DECOMPRESS
                    (8.7 > 7.4)      (4.0 <= 7.4)     (9.8 > 7.4)
```

---

### Deep Dive 3: Tiered Freshness Indexing (Instant RAM -> Tier-1 SSD -> Tier-2 Long-Tail)

#### The Bottleneck & Failure Scenario
When an earthquake strikes or a championship game ends, users search for it within 30 seconds. A batch MapReduce/Spark pipeline that rebuilds a 200 TB inverted index takes 6–12 hours—making the engine blind to breaking news. Yet indexing all 100B pages into mutable real-time B-Trees or live LSM buffers fragments memory, ruins PForDelta compression, and causes GC/compaction pauses that wreck `< 200ms` p99 latency.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Monolithic Batch Index Rebuild** | Optimal compression, zero write interference on readers. | Hours-long freshness lag; useless for breaking news or urgent removals. | Offline archives (Wayback Machine). |
| **B. Fully Mutable Real-Time Index (All 100B Docs)** | Sub-minute freshness for everything. | Massive write amplification, compaction stalls, 3–5x higher RAM/NVMe cost. | Small/medium SaaS search (<1B docs). |
| **C. 3-Tier Hybrid Index (Tier-0 RAM + Tier-1 Hot SSD + Tier-2 Cold SSD)** | `< 10s` breaking-news freshness, 85%+ queries served from compact Tier-1 (low fan-out), batch compression efficiency on 99% of corpus. | Requires cross-tier deduplication (tombstone bitsets) and cascade threshold tuning. | **Chosen Approach** (Google Caffeine/Percolator-inspired). |

#### Concrete Mechanics
1. **Tier-0 (Instant Real-Time RAM Index):** Consumes breaking news, high-velocity feeds, and publisher `/v1/indexing/push` updates from Kafka. Writes lock-free into small in-memory LSM segments flushed every `1–5s` and merged hourly. Holds only the latest ~1–2B fresh/mutated docs (~2 TB RAM across ~20 shards) — searchable in **`< 10 seconds`**.
2. **Tier-1 (High-Authority Base Index, ~150 Shards):** Holds the top ~15B pages by PageRank/click-authority (~30 TB on NVMe + OS page cache). Rebuilt incrementally every few hours via atomic segment swaps (zero read locks).
3. **Tier-2 (Long-Tail Full Corpus, ~850 Shards):** Holds the remaining ~85B obscure/deep-tail pages (~170 TB on dense NVMe). Rebuilt daily/weekly.
4. **Query Cascade & Cross-Tier Dedup:** Every query fans out to `Tier-0 + Tier-1` in parallel. If Tier-1 yields strong top-K scores (85%+ of queries), **Tier-2 is never even contacted**. Only low-recall/obscure queries (e.g., an exact compiler hex error) fall through to Tier-2. When a URL is updated in Tier-0 or legally deleted, its old `doc_id` is marked in a fast **Bitset Deletion Vector** so Tier-1/Tier-2 never surface stale duplicates.

```text
[Breaking Crawl / Push] --(Kafka, <10s)--> [Tier-0: Instant RAM (~20 sh)]
[Batch Indexer (Hours)] --(Atomic Swap)--> [Tier-1: Top 15B SSD (~150 sh)]
[Batch Indexer (Daily)] --(Atomic Swap)--> [Tier-2: Tail 85B SSD (~850 sh)]

Query Flow:
  Root ---> Tier-0 + Tier-1 (Parallel) ---> High confidence? (85%) -> DONE!
                                       ---> Low recall?      (15%) -> Tier-2
```

---

### Deep Dive 4: Scatter-Gather Query Serving, Tail Latency & Caching

#### The Bottleneck & Failure Scenario
Even a Tier-1 query hits ~150 leaf shards (and Tier-2 fallback hits 1,000 shards). At web scale, individual servers constantly suffer micro-stalls (Linux page-cache misses, SSD garbage collection, background segment swaps, noisy neighbors). If a single shard has `p99 = 150ms`, the odds of a 150-shard scatter-gather hitting at least one slow shard are `1 - 0.99^150 = 78%`! Worse, having 1,000 leaf responses hit a single Root Aggregator simultaneously triggers **TCP incast collapse**.

#### Trade-Off Matrix (Tail-Latency Mitigation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Flat Wait-for-All Scatter-Gather** | Exact 100% corpus recall. | Catastrophic p99 (`> 500ms`) and TCP incast; one sick node stalls global search. | Never at >10 shards. |
| **B. Aggressive Timeout Cutoff Only** | Caps p99 latency cleanly. | Drops 1–5% of shards frequently under minor jitter, slightly degrading recall on rare queries. | Partial safeguard, insufficient alone. |
| **C. Tree Mergers + Hedged Requests + Strict Budgets + Multi-Layer Caching** | Eliminates TCP incast, cuts p99 by 3–5x for `< 5%` extra QPS, absorbs 50% load via cache, gracefully tolerates sick shards. | Requires replica routing awareness and hedge-budget circuit breakers to avoid retry storms. | **Chosen Approach** (Dean & Barroso "Tail at Scale"). |

#### Concrete Mechanics
1. **Multi-Layer Caching (Zipfian Exploitation):** Search queries follow a steep power law.
   - *Layer 1 — Query Result Cache (Redis):* Keyed by `(normalized_query, region, lang, device_class)` with short TTL (5–15 min) and **QDF bypass** for breaking news. Absorbs 40–60% of global QPS in `< 15ms`.
   - *Layer 2 — Leaf Posting-List Cache:* Hot single-term and common bigram blocks pinned in leaf RAM.
   - *Layer 3 — Forward Doc / Snippet Cache:* Top 1% most-clicked URLs cached in Memcached so snippet generation avoids NVMe reads.
2. **Tree-Structured Aggregation:** Root -> ~15 Mid-Tier Mergers -> ~10–60 Leaf Shards each. Each merger aggregates and prunes to top-K locally, capping fan-in per node and preventing TCP incast.
3. **Hedged Requests (Cross-Replica Racing):** Each leaf shard runs `R >= 3` stateless replicas. If a leaf replica does not reply within the shard's **p95 latency** (e.g., `15ms`), the merger fires a **hedged duplicate request** to a second replica and cancels the loser on first arrival. Because only the slowest 5% of sub-requests hedge, cluster load rises `< 5%` while p99 latency drops dramatically. (A global **hedge token bucket** disables hedging if cluster error rates spike, preventing cascading overload.)
4. **Hard Deadline Budgets & Graceful Partial Results:** Every stage carries a propagated gRPC deadline. If 98%+ of shards respond before `50ms`, the merger proceeds immediately and flags `partial_results: true` in telemetry rather than stalling the user.

```text
End-to-End Query Latency Budget (Target: < 200ms p99)
0ms       15ms             65ms           100ms          155ms    185ms
|---------|----------------|--------------|--------------|---------|-->
  Rewrite   Scatter-Gather    L2 GBDT        L3 Neural      Snippet
  & Cache   (T0+T1 + Hedge)  (10K -> 100)  (100 -> 10)     & Filter
  (15ms)        (50ms)          (35ms)        (55ms)        (30ms)
```

---

### Deep Dive 5: Multi-Stage Ranking Funnel (BM25 + PageRank + Neural Reranking)

#### The Bottleneck & Failure Scenario
Relevance requires solving two opposite problems simultaneously:
- **Lexical Precision vs. Semantic Recall:** BM25 is blazing fast (`< 1µs/doc`) and excels at exact rare identifiers (`"ERR_CONNECTION_RESET"`), but misses conceptual synonyms (`"how to fix flat bike tire"` vs. `"bicycle inner tube puncture repair"`).
- **Compute Cost of Deep Semantics:** A Transformer Cross-Encoder jointly attending over `(query, document)` yields huge NDCG gains, but costs `~10–30ms` per pair on GPU. Running it over even 10,000 candidates per query would require tens of millions of GPUs.

#### Trade-Off Matrix (Retrieval & Ranking Architecture)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Lexical BM25 + PageRank** | Ultra-cheap CPU serving, exact keyword/entity matching. | Weak on conversational/semantic queries and vocabulary mismatch. | Log search / code search. |
| **B. Pure Dense Vector Search (ANN)** | Strong semantic recall across paraphrases. | High RAM cost at 100B vectors; struggles with exact rare tokens, product SKUs, and phrase constraints. | Small-scale semantic RAG. |
| **C. Hybrid Multi-Stage Funnel (BM25+ANN -> GBDT -> Neural Cross-Encoder)** | Best of all worlds: exact lexical precision, semantic recall, rich behavioral/authority signals, and Transformer quality within `< 200ms`. | Complex multi-tier ML infrastructure (feature parity, GPU inference fleet, offline/online NDCG evals). | **Chosen Approach** (Modern Google/Bing/Amazon). |

#### Concrete Mechanics
1. **Offline Signals (Precomputed at Index Time):**
   - **PageRank & TrustRank:** Computed iteratively (`PR(u) = (1-d)/N + d * SUM(PR(v)/outdeg(v))`, `d = 0.85`) over the 1.5T-edge link graph using bulk-synchronous graph processing, seeded with trusted authorities to dampen link-farm spam.
   - **Bi-Encoder Document Embeddings:** Distilled dual-encoder encodes every Tier-1 document into a compact `int8`/PQ-quantized vector stored in shard-local ANN indexes (HNSW / IVF-PQ / ScaNN).
2. **Stage 1 — L1 Hybrid Retrieval (`100B -> ~10K` candidates, `<= 50ms`):** On each leaf shard, **BM25F** (weighted across Title, H1, Anchor Text, and Body, accelerated by Block-Max WAND) runs in parallel with **ANN vector retrieval** + static `PageRank` boost. Each shard returns its top ~100 candidates (~10K merged across Tier-1).
3. **Stage 2 — L2 Learning-to-Rank GBDT (`10K -> 100` docs, `<= 35ms`):** A CPU-optimized **LambdaMART / XGBoost** model scores the 10K merged candidates across ~150+ features: per-field BM25, term proximity, PageRank, URL depth, freshness (QDF), mobile-friendliness, and historical click/dwell-time priors.
4. **Stage 3 — L3 Neural Cross-Encoder Reranking (`100 -> Top 10`, `<= 55ms`):** A distilled **BERT/Transformer Cross-Encoder** on GPU/TPU pods evaluates `(query, title + best_passage)` for only the top 50–100 candidates in a single parallel batch, followed by **Host Diversity Deduplication** (max 2 hits per domain) and **Query-Biased Snippet Generation**.

```text
[100B Web Corpus]
       |  L1: Hybrid Retrieval (BM25F + Block-Max WAND + ANN + PageRank)
       v  (~150 shards, CPU/NVMe, <= 50ms)
[~10,000 Candidates]
       |  L2: Learning-to-Rank GBDT (LambdaMART, 150+ features)
       v  (CPU Fleet, <= 35ms)
[   100 Candidates  ]
       |  L3: Distilled Neural Cross-Encoder + Diversity + Snippets
       v  (GPU/TPU Batch Inference, <= 55ms)
[ Top 10 Ranked SERP ]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Leaf Shard / Rack Power Loss** | Queries stall or fail with `503`. | Every shard runs `R >= 3` replicas across failure domains; mergers route around unhealthy replicas via health-checked service discovery. If all replicas of 1–2 shards die, **partial-result degradation** returns 99.8% of the corpus within budget. |
| **Corrupt Batch Index Push** | Blank SERPs or catastrophic ranking regression across regions. | Roll out new Tier-1/Tier-2 segments to **canary shards** first; gate global promotion on automated **golden query-set NDCG@10** and zero-result-rate assertions. Because segments are immutable, rollback is an instant atomic pointer swap. |
| **GPU Inference Fleet Saturation (L3 Overload)** | Latency spikes past 200ms, cascading into root timeouts. | **Graceful Quality Shedding (Brownout):** Circuit breaker dynamically reduces L3 batch size (100 -> 30) or bypasses L3 entirely, serving L2 GBDT rankings directly. Preserves 99.99% availability with only a modest NDCG dip. |
| **Breaking-News Cache Stampede** | 50K concurrent identical queries miss cache and hammer Tier-0/Tier-1 simultaneously. | **Request Coalescing (Singleflight)** at Edge/Query Cache collapses duplicate in-flight misses into one backend search; short 15–30s micro-TTL absorbs viral spikes while preserving freshness. |
| **Crawler Politeness Bug / Accidental DDoS** | Origin webmasters block our ASN; legal/abuse escalations. | Independent **egress proxy hard rate-limiter** per destination IP/subnet; automatic exponential backoff on HTTP `429`/`503`; instant global domain kill-switch config. |
| **Malicious HTML / JS Zip-Bomb or RCE** | Compromises parser fleet or OOM-kills renderers. | Execute all untrusted parsing and Headless Chromium inside ephemeral **gVisor / Firecracker microVMs** with strict max response size (10 MB), decompression ratio cap, and 5s CPU wall-clock kill. |

### Resiliency & Day-2 Operations
- **Golden SLIs & Alerts:**
  - *Serving:* End-to-end p50/p99 latency, partial-result rate (`< 0.5%`), zero-result rate, L3 shed rate, and Query Cache hit ratio.
  - *Quality:* Online interleaving / A-B click-through & abandonment rates + offline **NDCG@10** / MRR on human-rated golden sets.
  - *Freshness & Crawl:* Tier-0 ingest-to-searchable lag (`p99 < 60s`), crawl `429`/`503` politeness error rate, JS render queue depth, and SimHash dedup ratio.
- **Distributed Tracing:** Propagate `query_id` across Query Rewriter -> Mergers -> Leaf Shards -> L2/L3 Rankers so engineers can pinpoint the exact straggler shard or slow reranker batch on any p99 outlier.
- **Compliance & Security:** Audit every DMCA/GDPR takedown write in an immutable log; propagate tombstone updates globally in `< 5s` and physically purge deleted URLs from forward stores and index segments during the next compaction cycle.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle exact phrase queries (e.g., `"to be or not to be"`) without blowing up index size or latency?**
> Store delta-encoded word positions in a **separate Position Stream** per term, loaded lazily *only* for DocIDs that already survive the DocID intersection. For ultra-high-frequency stop-word phrases (`"to be"`), add a selective **Next-Word / Common-Bigram Index** (indexing `"to_be"` as a single virtual term) so common phrase queries skip millions of false-positive intersections.

**Q2: Why order DocIDs by descending PageRank, and how do you handle DocID re-assignment as PageRank changes over time?**
> Ordering DocIDs by PageRank places high-authority pages at the start of every posting list, causing Block-Max WAND's top-K threshold `theta` to climb immediately and skip 90%+ of tail blocks. Because Tier-1/Tier-2 segments are immutable, we never mutate DocIDs in place: the offline batch indexer computes a fresh global DocID mapping during periodic rebuilds and atomically swaps segment generations (while Tier-0 uses a high reserved DocID range with tombstone overrides).

**Q3: How does the engine detect that a query needs breaking news ("Query Deserves Freshness") instead of returning stale evergreen pages?**
> A real-time streaming velocity detector compares each query's 5-minute request rate against its 30-day rolling baseline and correlates it against Tier-0 news publication spikes. When a query spikes abnormally (e.g., `"tokyo earthquake"`), the Query Rewriter flags `QDF = HIGH`, bypasses the Query Result Cache (or drops TTL to 15s), boosts Tier-0 candidates, and increases freshness feature weights in the L2/L3 rankers.

**Q4: How do you defend against adversarial SEO spam, link farms, and cloaking (returning clean HTML to our crawler but spam to real browsers)?**
> For link farms, replace raw PageRank with **TrustRank** (propagating authority from manually vetted seed domains) and penalize unnatural link-velocity bursts. For cloaking, run periodic **stealth verification crawls** using standard browser User-Agents from randomized/residential egress pools and compare their DOM **SimHash** against our standard crawler's snapshot; large divergences trigger automated spam demotion.

**Q5: A court orders immediate removal of a URL under GDPR "Right to be Forgotten" or DMCA. How do you guarantee it vanishes in seconds across 100B pages?**
> Never wait for batch re-indexing. Write the canonical `url_hash` and `doc_id` to an audited **Global Tombstone Store** and fan it out via pub/sub to an in-memory Bloom/Hash filter on every regional Query Root and Leaf Shard within `< 5 seconds`. Serving nodes strip tombstoned hits synchronously before returning the SERP, while the next compaction physically erases the bytes from Forward Stores and segments.

**Q6: How do you handle global multi-region serving and geo-localized relevance (e.g., `"football"` in London vs. Dallas)?**
> Replicate immutable Tier-0/Tier-1/Tier-2 index bundles across regional data centers via async delta distribution so users hit local PoPs (`< 20ms` RTT). Include coarse `geo_cell` and `lang` in both the Query Result Cache key and L2/L3 ranking features (boosting country ccTLDs and regionally clicked domains), and operate geo-distributed crawler egress nodes to capture region-localized content accurately.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & SLOs** | **100B+ pages**, **5 PB raw HTML**, **200 TB compressed index**, **100K avg / 300K peak QPS**, **`< 200ms` p99**, **99.99% serving availability**. |
| **Polite Web Crawler** | Domain-sharded crawlers (`hash(host)`) + **Mercator Frontier** (Front Priority Queues + Back 1-Host Queues + Politeness Min-Heap) + local async DNS + **Two-Wave JS Rendering** + **64-bit SimHash** (4×16-bit Pigeonhole bands). |
| **Index Sharding** | **Document-Partitioned** (~1,000 shards) — zero cross-shard posting transfers, balanced load, graceful partial-result degradation. |
| **Compression & Retrieval** | PageRank-ordered DocIDs + **Delta + SIMD PForDelta** + **Skip Pointers** + **Block-Max WAND** (skips 90–98% of posting blocks safely). |
| **Tiered Freshness** | **Tier-0 Instant RAM** (`< 10s` breaking news) -> **Tier-1 Top 15B SSD** (~150 shards, answers 85%+ queries) -> **Tier-2 Tail 85B SSD** (fallback) + Bitset Tombstones. |
| **Tail-Latency Defense** | **Query Result Cache** (40–60% hits) + **Tree Mergers** (anti-incast) + **Hedged Requests** at p95 (`< 5%` load) + **Strict Budgets & Partial Results**. |
| **Multi-Stage Ranking** | **L1 Hybrid** (BM25F + ANN + PageRank: `100B -> 10K`) -> **L2 GBDT** (`10K -> 100`) -> **L3 Neural Cross-Encoder** (`100 -> 10`) + Host Diversity & Snippets. |
| **Safety & Removals** | Sandboxed gVisor/Firecracker parsers; L3 GPU brownout fallback to L2; **`< 5s` Global Tombstone Filter** for DMCA/GDPR takedowns. |
