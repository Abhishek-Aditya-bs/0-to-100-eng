# Design a Real-Time News Aggregation & Personalization Feed

> **Target Context:** Content Aggregation & Feeds (Google News, Apple News, Meta Feed)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time News Aggregation & Personalization Feed (like Google News) continuously discovers, fetches, cleans, and understands millions of articles from 100K+ global publishers, groups overlapping coverage of the same real-world event into evolving **"Full Coverage" Story Clusters**, and ranks a fresh, personalized, editorially balanced feed for hundreds of millions of readers in milliseconds. Unlike social feeds where users produce short posts directly into our database, a news aggregator operates over an adversarial, noisy external web where articles break without warning, mutate with corrections, and expire within hours.

Three core architectural tensions define this system at global scale:

1. **Extreme Content Churn vs. Cold-Start Item Personalization:** Unlike Netflix movies or YouTube evergreen videos that accumulate collaborative-filtering signals over months, **80% of news clicks happen within 6 hours of publication**. By the time an item-ID collaborative model collects enough clicks on a breaking story, the story is already stale—forcing pure content/entity cold-start scoring paired with real-time online contextual bandits.
2. **Sub-Minute Breaking-News Freshness vs. Publisher Politeness & Clustering Accuracy:** When a major earthquake or market crash happens, breaking coverage must travel from publisher publish-time to user feeds in **`< 60 seconds`**. Doing this across 100K+ global domains without DDoSing small publishers, violating `robots.txt`/copyright snippet rules, or mis-clustering 500 rapidly arriving articles across 15 languages into fragmented or over-merged stories is a streaming systems tightrope.
3. **Hyper-Personalization vs. Filter Bubbles, Credibility & Seen-State Scale:** Optimizing naively for click-through rate (CTR) rewards sensational clickbait, AI-generated SEO farms, and partisan echo chambers—while showing a reader the same story across five daily refreshes destroys trust. Serving feeds in `< 150ms` p99 requires balancing user affinity, publisher authority, editorial diversity, and compact per-user seen-article suppression (while still re-surfacing stories that have genuine breaking updates).

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Modal Publisher Ingestion & Extraction:** Ingest articles via push protocols (WebSub / PubSubHubbub, publisher news sitemaps) and adaptive RSS/HTML crawling; extract clean body text, headlines, entities, language, paywall flags, and copyright directives.
2. **Real-Time Deduplication & Story Clustering ("Full Coverage"):** Collapse verbatim wire syndications (AP/Reuters) and cluster related multi-publisher articles about the same event in real time into a single Story Cluster with a canonical lead card, timeline, and diverse perspectives.
3. **Personalized Multi-Surface Feed:** Render a ranked "For You" feed alongside Top Headlines, Local/Geo News, and Followed Topics/Publishers, adapting to both long-term tastes and real-time in-session clicks.
4. **Breaking-News Detection & Fast-Path Injection:** Automatically detect multi-publisher breaking events from velocity spikes and inject verified clusters into feeds (and optional push alerts) within `< 60s`.
5. **Seen-Article Suppression & User Controls:** Track impressions, clicks, dwell time, hides, and muted publishers so readers never see duplicate stories on refresh—unless a developing story crosses a major-update threshold.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Freshness (End-to-End)** | **`< 60s` p95** publish-to-feed for Tier-1 breaking publishers; **`< 5 min` p95** for long-tail publishers. |
| **Feed Read Latency** | **`< 150ms` p99** (`< 60ms` p50) across retrieval, seen filtering, multi-stage ML ranking, diversity re-ranking, and hydration. |
| **Scale** | **100K+ global publishers**, **5M+ new articles/day**, **150M DAU** (500M MAU). |
| **Availability** | **99.99%** for Feed Read API (graceful fallback to cached topic/geo cohorts); **99.9%** for Ingestion & Clustering pipeline. |
| **Consistency Model** | **Eventual consistency** (`< 5s` for user click/hide/seen-state propagation; `< 60s` for cluster updates and legal takedowns). |
| **Copyright & Compliance** | Strict `robots.txt` / `Crawl-delay`, `max-snippet` limits, canonical publisher link-out, paywall attribution (`isAccessibleForFree`), GDPR/CCPA profile erasure. |

### Out of Scope
- General-purpose archival web search over billions of evergreen web pages.
- Hosting full publisher article bodies (we link out with compliant snippets/thumbnails; no reader-mode paywall circumvention).
- Publisher subscription billing / checkout infrastructure (we integrate read-only entitlement hints for linked subscriptions).

---

## 3. Back-of-the-Envelope Estimations

Assume a global platform at **Google News / Apple News** scale: **100K+ publishers**, **5M+ articles/day**, **150M DAU** (500M MAU).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **New Articles Ingested** | 5M / 86,400s (8–10x surge in morning / breaking waves) | **~58 / sec avg, ~500 / sec peak** |
| **Crawler HTTP Fetches** | RSS/sitemap polls + article fetches + update re-checks (~150M/day) | **~1,750 req/s avg, ~5K req/s peak** |
| **Live 48h Candidate Pool** | 2 days × 5M articles -> ~500K Story Clusters (~50K multi-source) | **500K active clusters, 10M articles** |
| **Feed Read QPS** | 150M DAU × 6 refreshes/scrolls per day / 86,400s (~4x peak) | **~10.4K QPS avg, ~40K QPS peak** |
| **Interaction Telemetry** | 900M feeds × 20 card impressions + clicks/dwell (~18B events/day) | **~208K EPS avg, ~600K EPS peak** |
| **Clean Article & Vector Store** | 5M/day × 10 KB (text, metadata, 768-d FP16 emb) | **50 GB/day (~18 TB/yr, ~90 TB/5yr)** |
| **Raw HTML Archive (30d TTL)** | 5M/day × 40 KB gzipped on S3/GCS (re-parsing & audit) | **200 GB/day (~6 TB rolling)** |
| **Hot Cluster ANN Index RAM** | 500K active clusters × 4 KB (centroid + entities + stats + top docs) | **~2 GB** (fits easily in RAM/replica!) |
| **Per-User Seen-State RAM** | 150M DAU × 4.6 KB (7-day rolling Bloom) / 500M MAU warm SSD | **~690 GB hot RAM (~2.3 TB total)** |
| **User Interest Profiles** | 150M DAU × 4 KB (long-term + session vectors + follows/mutes) | **~600 GB hot RAM (~2 TB total)** |

### Architectural Implications
- **Hot Candidate Corpus Fits in RAM:** Even with 5M articles/day, news decays fast—the active 48-hour Story Cluster working set is only **~2 GB** (or ~5 GB including top lead articles). We can replicate the entire live hybrid index (HNSW vector + inverted entity/geo index) in RAM across stateless serving shards for `< 20ms` candidate retrieval at **40K QPS**.
- **Push-First + Adaptive Tiered Crawling is Mandatory:** Polling 100K publishers uniformly every 60s wastes bandwidth on sleepy blogs while still lagging behind Reuters/AP. Combining WebSub push with adaptive change-rate polling meets the `< 60s` breaking SLA within ~5K peak fetches/sec.
- **Compact Probabilistic Seen-State & Streaming Feature Updates:** At **600K interaction events/sec**, updating relational tables per impression is impossible. Telemetry must stream through Kafka + Flink into low-latency KV/Redis stores, and seen history must use rolling fixed-size **Bloom filters / Roaring Bitmaps** (`~4.6 KB/user`) instead of unbounded ID arrays.

---

## 4. Core Entities & Data Model

News aggregation separates **mutable low-volume control metadata** (publisher trust, crawl policies) from **high-churn ephemeral content** (articles and story clusters with 48h hot windows) and **ultra-low-latency serving state** (user interest vectors and seen filters).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Publisher Registry & Editorial Policies** | **PostgreSQL** (Primary + Read Replicas) | Small (~100K rows), strong consistency for trust scores, ownership groups, `robots.txt` overrides, and legal takedown blocks. |
| **Article & Story Cluster Store** | **Sharded DynamoDB / Cassandra / Spanner** | High write throughput (500+ updates/s), predictable single-digit-ms hydration by `article_id`/`cluster_id`, native TTL archival. |
| **Live Hybrid Retrieval Index** | **Vespa / In-Memory HNSW (ScaNN) + Inverted Index** | Real-time streaming updates (`< 1s` visibility) combining dense semantic ANN search with exact filters (`lang`, `geo`, `entity_id`, `published_at`). |
| **Online Feature Store & Seen Filters** | **Redis Cluster / Aerospike (Hybrid RAM+NVMe)** | Sub-5ms batch reads at 40K QPS for 600 GB–2 TB of user vectors, rolling 7-day Bloom/Roaring seen state, and live cluster velocity counters. |
| **Raw HTML & ML Training Data** | **Object Store (S3/GCS) + Iceberg/Parquet** | Cheap 30-day raw HTML re-parse buffer and long-term impression/click logs for offline neural ranker training. |
| **Event Backbone & Real-Time Features** | **Kafka + Apache Flink** | Decouples crawling, clustering, breaking-news velocity windows, and sub-5s session vector updates. |

### Concrete Schema Outline

```sql
-- 1. Publisher Registry (PostgreSQL - ~100K rows)
CREATE TABLE publishers (
  publisher_id      UUID         PRIMARY KEY,
  domain            VARCHAR(255) UNIQUE NOT NULL, -- e.g., "reuters.com"
  ownership_group   VARCHAR(128) NOT NULL,        -- Collapses conglomerate syndicates
  tier              SMALLINT     NOT NULL,        -- 1=Wire/Global, 2=Regional, 3=Long-Tail
  authority_score   REAL         NOT NULL,        -- 0.0..1.0 (PageRank + editorial quality)
  websub_hub_url    TEXT,                         -- Push hub if supported
  crawl_interval_s  INT          NOT NULL,        -- Adaptive target (15s .. 3600s)
  paywall_model     VARCHAR(24)  NOT NULL,        -- FREE | METERED | HARD_PAYWALL
  status            VARCHAR(16)  NOT NULL         -- ACTIVE | DEMOTED | BLOCKED
);
```

```json
// 2. Article Document (Sharded NoSQL keyed by article_id, 30d hot TTL)
{
  "article_id": "art_98f2a1",
  "canonical_url_hash": "sha256:8a4c...",     // Dedup key
  "publisher_id": "pub_reuters_01",
  "cluster_id": "cls_20261221_771",
  "cluster_role": "LEAD",                     // LEAD|LOCAL|OPINION|FACT_CHECK|SYNDICATE
  "title": "7.2 Quake Strikes Off Honshu Coast; Tsunami Advisory Issued",
  "snippet": "Japan Meteorological Agency reported...", // Capped by max-snippet
  "lang": "en",
  "geo_entities": ["JP", "JP-13"],            // ISO country / region
  "named_entities": ["ent:jma", "ent:honshu", "ent:tsunami"],
  "simhash_64": "0x4e9b2f10a77c3d11",         // Near-duplicate fingerprint
  "embedding_fp16": "<768-dim vector>",       // Multilingual semantic vector
  "is_accessible_for_free": true,
  "max_snippet_chars": 160,
  "published_at": 1797872400,
  "ingested_at": 1797872419                   // 19s latency!
}

// 3. Story Cluster State (Sharded NoSQL + In-Memory Hybrid Index)
{
  "cluster_id": "cls_20261221_771",
  "major_update_epoch": 2,                    // Increments on material breaking turn
  "centroid_emb_fp16": "<768-dim running mean>",
  "top_entities": ["ent:honshu", "ent:tsunami", "ent:jma"],
  "primary_topic": "WORLD_DISASTER",
  "geo_scope": ["GLOBAL", "JP"],
  "distinct_ownership_groups": 42,            // Anti-syndication velocity signal
  "authority_weighted_velocity": 18.7,        // Breaking detector score
  "is_breaking": true,
  "lead_candidates": ["art_98f2a1", "art_98f3c9", "art_98f4d2"],
  "created_at": 1797872419,
  "last_major_update_at": 1797876100
}

// 4. Online User State (Redis / Aerospike keyed by user_id)
//   u:prof:{user_id} -> { long_term_emb[128], session_emb[128],
//                         followed_topics[], muted_publishers[],
//                         subscribed_publishers[], home_geo }
//   u:seen:{user_id}:{yyyy-mm-dd} -> 660B Bloom filter (7 daily keys)
```

---

## 5. API & System Interface Contract

All public endpoints sit behind TLS + Edge Auth (OAuth2 JWT or anonymous device token for logged-out cold-start users).

### 1. Fetch Personalized / Topic / Geo Feed
```http
GET /v1/feed?surface=FOR_YOU&geo=US-CA&lang=en&limit=20&cursor=opaque_b64
Authorization: Bearer <JWT>
X-Client-Capabilities: webp,dark_mode
```
**Response (`200 OK`, `< 150ms` p99):**
```json
{
  "request_id": "req_7c19ab",
  "next_cursor": "eyJvZmZzZXQiOjIwLCJzZWVkIjo4ODEyfQ==",
  "items": [
    {
      "cluster_id": "cls_20261221_771",
      "major_update_epoch": 2,
      "badge": "BREAKING_UPDATED",
      "lead_article": {
        "article_id": "art_98f2a1",
        "publisher_name": "Reuters",
        "title": "7.2 Quake Strikes Off Honshu Coast; Tsunami Advisory Issued",
        "snippet": "Japan Meteorological Agency reported...",
        "canonical_url": "https://www.reuters.com/world/...",
        "is_paywalled": false,
        "published_at": "2026-12-21T16:40:00Z"
      },
      "related_preview": [
        { "article_id": "art_98f3c9", "publisher_name": "NHK World", "role": "LOCAL" }
      ],
      "full_coverage_count": 148
    }
  ]
}
```

### 2. "Full Coverage" Story Drill-Down
```http
GET /v1/stories/{cluster_id}/coverage?lang=en&geo=US-CA
```
*Returns structured coverage sections for one Story Cluster: `lead`, `local_reporting`, `diverse_perspectives`, `fact_checks`, and `chronological_timeline` milestones.*

### 3. Batch Interaction Telemetry (Impressions, Clicks, Dwell, Mute)
```http
POST /v1/events/interactions:batch
Authorization: Bearer <JWT>
```
**Request:**
```json
{
  "events": [
    {
      "event_id": "evt_01JFX99A",          // Idempotency / dedup key
      "request_id": "req_7c19ab",
      "type": "CLICK_OUT",                 // IMPRESSION|CLICK_OUT|DWELL|HIDE|MUTE_PUB
      "cluster_id": "cls_20261221_771",
      "major_update_epoch": 2,
      "article_id": "art_98f2a1",
      "dwell_ms": 48200,
      "timestamp": "2026-12-21T16:45:12Z"
    }
  ]
}
```
*Returns `202 Accepted` after Kafka durable write. `IMPRESSION` and `CLICK_OUT` update both the user's rolling seen filter and real-time session vector within `< 5s`.*

### 4. Publisher Push Ingress (WebSub / PubSubHubbub)
```http
POST /v1/ingest/websub/{publisher_id}
X-Hub-Signature-256: sha256=9f8e1a...
Content-Type: application/atom+xml
```
*Validates HMAC signature against publisher secret, parses newly published `<entry>` URLs, enqueues them onto the Tier-0 priority fetch lane, and responds `202 Accepted` in `< 50ms`.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into two decoupled planes connected by an in-memory **Live Hybrid Index** and a **Real-Time Feature/Feedback Loop**: (1) the **Ingestion & Story Understanding Plane** (write path), and (2) the **Personalization & Feed Serving Plane** (read path).

```text
+----------------------------------------------------------------------------+
|               INGESTION & STORY UNDERSTANDING PLANE (WRITE)                |
+----------------------------------------------------------------------------+
  [100K+ Publishers]
     |           ^
     | WebSub    | Adaptive Poll (ETag/robots.txt)
     v           |
+----+-----------+----+    +-------------------+    +-----------------------+
| WebSub Receiver &   +--->| Politeness Fetch  +--->| Content Extractor     |
| Adaptive Frontier   |    | (Per-Domain TB)   |    | (DOM, Paywall, JSONLD)|
+---------------------+    +-------------------+    +-----------+-----------+
                                                                |
                                                     Kafka: articles.parsed
                                                                v
+---------------------+    +-------------------+    +-----------+-----------+
| Breaking Detector   |<---+ Streaming Online  |<---+ Dedup & NLP Enricher  |
| (Flink Velocity Z)  |    | Story Clusterer   |    | (SimHash, Emb, NER)   |
+----------+----------+    +---------+---------+    +-----------------------+
           |                         |
           | Breaking Push           | Upsert Cluster + Centroid (< 1s)
           v                         v
+----------+-------------------------+---------------------------------------+
|  [Breaking Cache]   [Live Hybrid Index (HNSW+Inv)]   [Article/Cluster DB]  |
+----------+-------------------------+------------------------+--------------+
           |                         |                        |
+----------|-------------------------|------------------------|--------------+
|          v        PERSONALIZATION & FEED SERVING (READ)     v              |
+----------|-------------------------|------------------------|--------------+
  [Client] |                         v                        |
     |     |              +----------+----------+             |
     v     |              | Multi-Source        |             |
+----+-----+----+         | Candidate Retrieval |             |
| API Gateway   +-------->| (ANN, Topic, Geo,   |             |
| (Auth, Cache) |         |  Breaking, Explore) |             |
+----+----------+         +----------+----------+             |
     |                               | (~1,000 clusters)      |
     | Telemetry                     v                        |
     | (Kafka:            +----------+----------+             |
     |  user.events)      | Seen-Filter & Policy|             |
     |      |             | (7d Bloom + Mutes)  |             |
     |      v             +----------+----------+             |
     |  +---+-----------+            | (~500 unseen)          |
     |  | Flink Feature |            v                        |
     |  | Updater (<5s) | +----------+----------+    +--------+------------+
     |  +---+-----------+ | Multi-Stage Ranker  +--->| Hydrator & Snippet  |
     |      |             | (Light->Heavy->MMR/ |    | Compliance Formatter|
     |      v             |  Bandit/Diversity)  |    +--------+------------+
     |  [Online Feature   +----------+----------+             |
     |   Store: Redis/               ^                        |
     |   Aerospike]------------------+                        |
     +----------------------[Final Ranked Feed (< 150ms)]<----+
```

### Write Path Walkthrough (Publish-to-Feed in `< 60s`)
1. **Discovery (`T+0–5s`):** A Tier-1 publisher publishes a breaking article and pushes an Atom ping via **WebSub** (or our **Adaptive Frontier** polls its News Sitemap / RSS feed on a 15s cadence with `If-Modified-Since`).
2. **Polite Fetch & Clean Extraction (`T+5–15s`):** The **Politeness Fetcher** enforces per-domain rate limits and `robots.txt`, downloads the HTML, archives raw gzipped HTML to S3, and runs the **Content Extractor** to strip ads/nav boilerplate, parse Schema.org `NewsArticle` JSON-LD (`isAccessibleForFree`, `datePublished`), and enforce `max-snippet` caps.
3. **Deduplication & Enrichment (`T+15–25s`):** Consuming from `articles.parsed`, the **NLP Enricher** computes a 64-bit **SimHash** (collapsing verbatim wire reprints), extracts canonical **Named Entities** (`Honshu`, `JMA`), detects language/geo, computes clickbait/safety scores, and generates a 768-dim multilingual dense embedding.
4. **Online Story Clustering (`T+25–35s`):** The **Streaming Clusterer** queries the live 48h cluster index for top-K similar clusters. If composite semantic + entity + time-decay similarity exceeds threshold, it attaches the article to the existing **Story Cluster** and updates its centroid and `distinct_ownership_groups` count; otherwise, it mints a new cluster.
5. **Indexing & Breaking Fast-Path (`T+35–45s`):** The updated cluster is upserted into the **Live Hybrid Index** and **Article/Cluster DB**. Simultaneously, the **Flink Breaking Detector** detects an authority-weighted velocity spike and broadcasts the cluster to the regional **Breaking Cache**.

### Read Path Walkthrough (Serving a Personalized Feed in `< 150ms`)
1. **Profile Lookup (`0–10ms`):** The **Feed Orchestrator** fetches the user's long-term + session interest vectors, followed topics, muted publishers, and 7-day rolling seen filter in one pipelined batch call to **Redis/Aerospike**.
2. **Multi-Source Retrieval (`10–30ms`):** Fan out in parallel across four candidate generators against the in-memory **Live Hybrid Index** + **Breaking Cache** (ANN semantic match, Followed Topic/Entity/Publisher, Geo/Breaking headlines, Exploration pool) to retrieve ~1,000 candidate Story Clusters.
3. **Seen & Policy Filtering (`30–40ms`):** Filter out muted publishers, blocked domains, paywall-ineligible hard blocks (if configured), and already-seen `(cluster_id, major_update_epoch)` tuples using the user's rolling Bloom/Roaring filter, leaving ~500 fresh candidates.
4. **Multi-Stage Ranking & Diversity Re-Ranking (`40–125ms`):** A lightweight first-stage scorer trims 500 -> 100 clusters (`25ms`). A heavy neural cross-feature ranker + contextual bandit scores the top 100 (`45ms`). Finally, a greedy **MMR Diversity & Editorial Re-Ranker** enforces topic/source caps, credibility floors, and breaking-slot pinning (`15ms`).
5. **Hydration (`125–140ms`):** Fetch canonical display metadata for the final 20 clusters (picking the best lead article per cluster for this user's language and subscriptions) from the Article DB/Cache and return.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles steady traffic cleanly, but real-world news platforms break under five domain-specific stress scenarios. Let's engineer each one rigorously.

---

### Deep Dive 1: Adaptive Freshness Crawling, WebSub Push & Content Extraction

#### The Bottleneck & Failure Scenario
We crawl **100K+ independent domains** with wildly different publishing rhythms: Reuters publishes every 20 seconds; a local county newspaper publishes 5 stories every Tuesday morning. Polling all 100K domains every 30 seconds wastes 98% of crawler bandwidth on unchanged pages and triggers `HTTP 429` / WAF IP bans on fragile publisher servers. Meanwhile, modern news HTML is loaded with sticky ads, "Recommended for You" sidebars (whose headlines poison our NLP extractor if not stripped!), paywall modals, and legally binding `robots` snippet caps.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Uniform Cron Polling (Every 60s)** | Trivial scheduler. | Hammers small publishers (IP bans); misses breaking Tier-1 wire alerts; burns massive egress bandwidth. | Toy prototypes (<500 sites). |
| **B. Push-Only (WebSub / Publisher API)** | Near-zero latency (`< 5s`) and minimal wasted fetches. | <20% of global publishers reliably run WebSub hubs; silent drops when a publisher hub breaks. | Fast lane only, never standalone. |
| **C. Headless Browser Rendering Everywhere** | Executes all client-side JS frameworks. | 20x–50x higher CPU/RAM cost; breaks `< 60s` SLA at 5K req/s. | Selective fallback for JS-only sites. |
| **D. Hybrid Push-First (WebSub) + Adaptive Priority Frontier + Static DOM Extraction** | `< 15s` discovery for breaking news; polite backoff for quiet sites; 70% bandwidth savings via conditional GETs. | Stateful per-domain scheduler + extractor drift monitoring required. | **Chosen Approach** (Google News scale). |

#### Concrete Mechanics
1. **Adaptive Polling via EWMA Arrival Estimator:** For publishers without WebSub, track each feed's empirical publish rate `lambda_pub` (exponentially weighted moving average of new URLs per hour, modulated by local time-of-day since newsrooms surge 06:00–18:00 local time). Set next poll interval `T_next = clamp(1 / (k * lambda_pub), T_min, T_max)` where `T_min = 15s` for Tier-1 wires and `T_max = 3600s` for dormant blogs. Always send `If-Modified-Since` and `ETag` headers so unchanged feeds return `304 Not Modified` in bytes.
2. **Per-Domain Politeness Queue (Mercator Architecture):** Separate **priority queues** (Tier-0 WebSub/Breaking -> Tier-1 Wire -> Tier-3 Long-Tail) from **back-end host queues** keyed by `hash(domain)`. Each host queue has a dedicated Token Bucket honoring `robots.txt` `Crawl-delay` and dynamic latency-based backoff (if a publisher's response time doubles or returns `429/503`, double its inter-request gap immediately).
3. **Boilerplate Stripping & Copyright Compliance:** Run a fast static DOM text-density / link-density readability extractor (falling back to headless rendering only for flagged SPA domains). Parse structured `application/ld+json` (`NewsArticle`) and meta tags first to extract trustworthy `datePublished`, `dateModified`, `canonical` URL, `isAccessibleForFree` (paywall flag), and `robots` directives (`noarchive`, `max-snippet:160`, `max-image-preview:standard`). Never exceed `max-snippet` at serving time.

```text
  [WebSub Ping] ---------> (Tier-0 Fast Lane) -----+
                                                   v
  [Adaptive Scheduler] --> (Tier-1..3 Lanes) --> [Host Router by domain_hash]
    ^ (Update EWMA                                 |
    |  on 200 vs 304)             +----------------+----------------+
    |                             v                v                v
    |                       [Host Q: reuters] [Host Q: bbc]   [Host Q: local]
    |                       (TB: 10 req/s)    (TB: 5 req/s)   (TB: 0.2 req/s)
    |                             |                |                |
    +-----------------------------+----------------+----------------+
                                                   v
                                    [Fetcher -> Static DOM + JSON-LD Parser]
```

---

### Deep Dive 2: Real-Time Near-Duplicate Removal & Streaming Story Clustering

#### The Bottleneck & Failure Scenario
Minutes after a 7.2 earthquake strikes Japan, Reuters and AP publish wire reports that 250 local news sites republish word-for-word (with different local ads and minor headline edits), while 250 more outlets publish original follow-ups (tsunami warnings, rail shutdowns, Nikkei drop) across English, Japanese, and Spanish. If we fail to cluster them in real time, a reader's feed fills up with 15 near-identical earthquake cards. Conversely, naive clustering suffers two fatal failure modes:
- **Over-Clustering ("Snowballing"):** A cluster's centroid drifts as tangentially related articles attach, merging *"Japan Earthquake"* with *"Japan Central Bank Rate Hike"* into one incoherent blob.
- **Under-Clustering (Fragmentation):** Different phrasing (*"7.2 Tremor Rocks Honshu"* vs. *"Tsunami Sirens Blare After Pacific Quake"*) splits one story into 6 competing clusters.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Periodic Batch Clustering (HDBSCAN / K-Means every 15 min)** | High cluster purity; global optimization. | Violates `< 60s` breaking SLA; unstable cluster IDs across batch runs break seen-state & links! | Offline analytics / nightly re-eval. |
| **B. Lexical Shingling / MinHash Only** | Ultra-fast (`< 2ms`); catches exact wire reprints. | Completely misses paraphrases and cross-lingual reporting of the same event. | Stage-1 wire syndication dedup only. |
| **C. Dense Vector ANN Only** | Captures semantics and cross-lingual paraphrases. | High false merges on similar recurring events (e.g., two different Fed speeches or two earthquakes in different countries!). | Coarse candidate retrieval only. |
| **D. Two-Stage: SimHash/MinHash Syndication Dedup + Streaming Semantic-Entity Clustering + Micro-Batch Reconciler** | Sub-second incremental assignment; stable `cluster_id`s; cross-lingual grouping; prevents entity/time snowballing. | Requires careful similarity weights and periodic split/merge hygiene. | **Chosen Approach** (Google News "Full Coverage"). |

#### Concrete Mechanics
1. **Stage 1 — Fast Syndication Collapse (`< 5ms`):** Compute a 64-bit **SimHash** (over weighted 5-word shingles of clean body text) and lookup within Hamming distance `<= 3` across the last 24h via band-partitioned hash tables. Matching articles are marked `SYNDICATE` under the earliest-published wire origin—saving downstream GPU embedding cost and preventing 250 wire reprints from inflating breaking velocity.
2. **Stage 2 — Single-Pass Streaming Semantic-Entity Clustering (`< 20ms`):**
   - Encode title + lead 256 tokens with a multilingual bi-encoder (e.g., distilled E5 / LaBSE) into a normalized 768-d embedding `e_a` and extract Wikidata-linked entities `E_a` (so Japanese `本州` and English `Honshu` map to the exact same canonical ID `Q13989`).
   - Query the rolling 48h HNSW cluster centroid index for top-20 nearest active clusters.
   - Evaluate a **composite similarity score** combining semantics, canonical entity overlap, and exponential time decay:

```text
  S(a, C) = ( 0.55 * cos(e_a, centroid_C)
            + 0.35 * WeightedJaccard(E_a, E_C)
            + 0.10 * GeoOverlap(G_a, G_C) ) * exp(-lambda * delta_hours)
```

   - **Merge Rule:** If `max S(a, C) >= tau_merge` (e.g., `0.78`) AND at least one core named entity or geo matches (guarding against cross-event semantic collisions), attach `a` to `C`. To prevent **centroid snowballing**, anchor the cluster centroid with a dampened update (`centroid_new = normalize(0.95 * centroid_old + 0.05 * e_a)` capped to the top-authority articles, not every noisy blog).
   - **Micro-Batch Split/Merge Reconciler (Every 5 min):** Runs asynchronously over fast-growing clusters (`> 50` articles). If bimodal cohesion drops (two sub-events diverge, e.g., *"Earthquake"* vs. *"Nikkei Market Crash"*), it cleanly spawns a child cluster and links them as related stories; if two small early clusters converge, it merges the smaller ID into the canonical primary ID with a redirect pointer.

```text
  [Clean Article] -> [64-bit SimHash (Hamming<=3)] --Match--> [Fold Syndicate]
                            | (Original / Novel)
                            v
              [Multilingual Emb + Wikidata NER]
                            |
                            v
              [HNSW Top-20 Active Clusters (48h)]
                            |
                 +----------+----------+
                 | S(a,C) >= 0.78      | S(a,C) < 0.78
                 v                     v
      [Attach & Dampened        [Mint New Cluster ID]
       Centroid Update]                |
                 |                     |
                 +----------+----------+
                            v
          [5-min Async Split/Merge Reconciler + Lead Selector]
```

---

### Deep Dive 3: Cold-Start Item Personalization, Multi-Stage Ranking & Contextual Bandits

#### The Bottleneck & Failure Scenario
In news, **every major item is a cold-start item**. An article published 12 minutes ago has zero collaborative-filtering click history, yet it may be the single most relevant story of the day for a user interested in semiconductor supply chains. If we wait for clicks to warm up item embeddings, our feed feels 4 hours stale. If we show unverified cold-start items blindly to everyone, quality tanks; and if we optimize a neural ranker purely on `P(click)`, clickbait headlines and partisan outrage dominate every user's viewport.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Matrix Factorization / Item-ID Collaborative Filtering** | Great for evergreen catalogs (movies, music). | Completely blind to brand-new articles with 0 clicks; suffers severe news decay. | Auxiliary signal only for slow-burn features. |
| **B. Single Monolithic Heavy Neural Ranker over All Clusters** | Maximizes feature interaction accuracy. | Impossible at 40K QPS × 500K clusters (would need seconds of GPU inference). | Offline rerank benchmarks only. |
| **C. Pure `P(click)` Optimization** | Short-term CTR boost. | Destroys long-term retention via clickbait, polarization, and repetitive echo chambers. | Never in a trustworthy news product. |
| **D. 4-Stage Funnel: Multi-Source Retrieval -> Cold-Start Content/Entity Ranker -> Contextual Bandit -> Editorial Diversity Re-Ranker** | Handles 0-click breaking items immediately; `< 110ms` total rank budget; balances relevance, authority, exploration, and diversity. | Multi-team complexity (retrieval, ML modeling, bandit logging, editorial tuning). | **Chosen Approach** (Google/Apple/Meta Feeds). |

#### Concrete Mechanics
1. **Dual-Timescale User Profiles + Zero-Click Item Features:**
   - **User Representation:** Combine a **Long-Term Vector** (30-day exponentially decayed clicks, high-dwell reads `> 45s`, explicit topic/source follows) with a **Real-Time Session Vector** (last 10 interactions updated in Flink in `< 5s`). If a user reads two articles about *"Formula 1"*, their very next scroll reflects it without permanently overwriting their core profile.
   - **Zero-Click Item Representation:** Score brand-new clusters exclusively on **content & context features** that exist at `T+0`: multilingual semantic embedding, Wikidata entity overlap with user's entity graph, publisher authority score, cluster velocity (`distinct_ownership_groups / min`), geo distance to user's home/current location, and freshness decay `exp(-alpha * age_hrs)`. Once clicks arrive (`> 100` impressions), blend in live smoothed empirical engagement (dwell-weighted CTR, not raw clickbait CTR!).
2. **Contextual Bandits for Fresh-Item Exploration (LinUCB / Thompson Sampling):**
   - For high-authority clusters with `< 500` impressions, the heavy ranker predicts both expected utility `mu(u, c)` (weighted sum of `P(click)`, `P(long_dwell > 45s)`, and `-P(hide)`) AND epistemic uncertainty `sigma(u, c)` (via lightweight Bayesian last-layer / LinUCB covariance matrix).
   - Rank exploration candidates by `Score = mu(u, c) + beta * sigma(u, c)` (throttled to <= 15% of feed slots) and log the exact **propensity score `p(c | u)`** alongside every impression so offline models train unbiased via **Inverse Propensity Scoring (IPS)**.
3. **Final Editorial Diversity & Credibility Re-Ranker (MMR + Hard Constraints):**
   - Over the top-100 scored clusters, greedily pick 20 cards using **Maximal Marginal Relevance (MMR)**: penalize each next candidate by its maximum cosine similarity to already-selected cards in the viewport.
   - Enforce hard policy guardrails:
     - **Publisher Cap:** Max 2 lead articles from the same publisher per 20-card page.
     - **Topic / Entity Diversity:** Max 3 cards from any single narrow sub-topic (e.g., don't show 8 sports articles in a row unless the user is on the Sports tab).
     - **Credibility Floor & Civic Slot:** Demote domains with high bounce/clickbait ratio (`dwell < 10s`); reserve Slot #1–#2 for verified Breaking / Civic headlines when `is_breaking == true` so hyper-personalization never hides major world events.

```text
  [500K Active Clusters]
            |
            v  Stage 1: Parallel Multi-Source Retrieval (< 20ms)
  +---------+-----------+---------------+------------------+
  | ANN User  | Followed  | Breaking/Geo  | Bandit Explore   | -> ~1,000 cands
  | Two-Tower | Entities  | Velocity TopK | Fresh Pool       |
  +---------+-----------+---------------+------------------+
            |
            v  Stage 2: Seen-Filter + Policy + Light Scorer (< 25ms)
  [7-Day Rolling Bloom + Mutes + Fast GBDT/Dot-Product]      -> ~100 cands
            |
            v  Stage 3: Heavy Neural Ranker + Bandit Bonus (< 50ms)
  [Dwell-Weighted Multi-Task NN + LinUCB Exploration Bonus]  -> ~100 scored
            |
            v  Stage 4: Editorial Diversity & MMR Re-Rank (< 15ms)
  [MMR Similarity Penalty + Source/Topic Caps + Civic Slot]  -> 20 Feed Cards
```

---

### Deep Dive 4: Compact Per-User Seen-Article & Developing-Story Deduplication

#### The Bottleneck & Failure Scenario
Engaged readers open Google News 6–15 times a day. Storing an exact list of every seen `article_id` and `cluster_id` for 500M MAU in Redis explodes RAM (e.g., 5,000 UUIDs × 16 B = 80 KB/user -> **40 TB RAM!**). Yet a naive single Bloom filter breaks in two subtle ways:
1. **Bit-Array Saturation:** Bloom filters cannot delete old items; after weeks of impressions, false-positive rates skyrocket and the filter silently hides brand-new unread news!
2. **The "Developing Story" Trap:** At 8:00 AM, a user reads a cluster about *"Hurricane approaching coast"* (`cluster_id = C_42`). At 2:00 PM, the storm makes catastrophic landfall and 40 Tier-1 outlets publish major updates into `C_42`. If we blindly suppress `C_42` because the user saw it at 8:00 AM, we hide the biggest breaking update of the day!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Unbounded Redis Set (`SADD`) per User** | 0% false positives; exact lookups. | 20–40 TB RAM at 500M MAU; slow network transfer of large sets to rankers. | Small apps (<1M users). |
| **B. Single Infinite Bloom Filter** | Tiny fixed memory. | Saturates over time; impossible to expire old news cleanly. | Never for long-lived users. |
| **C. Client-Side Local Storage Dedup Only** | Zero server RAM. | Breaks across devices (phone vs. desktop); doesn't stop server from wasting top-20 slots on seen items! | Supplementary UX safeguard only. |
| **D. Time-Partitioned 7-Day Rolling Bloom / Roaring Filters + Cluster Update Epoch** | Fixed `~4.6 KB/user` RAM (`~690 GB` hot DAU); O(1) daily expiry; cleanly re-surfaces breaking updates via epoch bump. | Tiny 0.5% FPR (with Bloom) or requires compact integer ID mapping (with Roaring). | **Chosen Approach** (Scale-proven). |

#### Concrete Mechanics
1. **7-Day Rolling Daily Filter Slots:** News older than 7 days has already aged out of the 48h active candidate pool anyway. Store 7 tiny daily slices per user (`u:seen:{user_id}:{YYYY-MM-DD}` with 7-day TTL). Sizing each daily Bloom filter for `n = 500` items/day at `p = 0.005` (0.5% FPR) requires `m = -n ln(p) / (ln 2)^2 ≈ 5,512 bits` (**690 bytes/day**, or **~4.8 KB/user** across 7 days; **~720 GB** total RAM for 150M DAU). *(Variant: if articles/clusters are assigned sequential daily 32-bit integer IDs, a compressed **Roaring Bitmap** achieves ~2–4 KB/user with **0% false positives**!)*
2. **Cluster `major_update_epoch` for Breaking Re-Surfacing:** Instead of inserting bare `cluster_id`, insert `"{cluster_id}:v{major_update_epoch}"`. The Streaming Clusterer increments `major_update_epoch` (at most once every 3 hours, avoiding spam) **only** when a cluster undergoes a material development: e.g., new Tier-1 headline embeddings shift > `delta_novelty` from the prior epoch's summary AND >= 3 distinct Tier-1 ownership groups confirm it. When `C_42` bumps from `v1 -> v2`, the key `C_42:v2` misses the user's seen filter and re-enters the feed with an `"Updated"` badge!
3. **Soft Impression Demotion vs. Hard Click/Hide Suppression:** Maintain two distinct actions:
   - **Clicked or Explicitly Hidden (`CLICK_OUT` / `HIDE`):** Written immediately to the hard seen filter -> 100% suppressed until an epoch bump (or permanently if `HIDE`).
   - **Impressed-Only (Scrolled Past Without Click):** Tracked in a lightweight **4-bit Counting Bloom Filter / Count-Min Sketch** per user (`imp_count`). Apply a gentle multiplicative rank penalty (`0.85^imp_count`) for impressions 1–2 and hard-suppress only after 3 unclicked impressions—avoiding permanently hiding a great story the user flicked past on a bumpy train ride.

```text
  User Seen State (Redis / Aerospike: ~4.8 KB per active user)
  +---------+---------+---------+---------+---------+---------+---------+
  | Day T-6 | Day T-5 | Day T-4 | Day T-3 | Day T-2 | Day T-1 |  Today  |
  | (690 B) | (690 B) | (690 B) | (690 B) | (690 B) | (690 B) | (690 B) |
  +---------+---------+---------+---------+---------+---------+---------+
   ^-- Auto-expired via TTL (zero saturation!)

  Developing Story Re-Surface Check:
  08:00 AM User reads C_42 (v1) -> Insert hash("C_42:v1") into Today slot
  10:00 AM User refreshes feed  -> Check("C_42:v1") == HIT  -> SUPPRESS
  02:00 PM Landfall! Clusterer bumps C_42 to v2 (3+ Tier-1 novel shift)
  02:05 PM User refreshes feed  -> Check("C_42:v2") == MISS -> SHOW [UPD]
```

---

### Deep Dive 5: Real-Time Breaking News Detection & Alert-Stampede Resilience

#### The Bottleneck & Failure Scenario
Two opposing disasters happen around breaking news:
1. **False-Positive Breaking Alerts:** A coordinated AI-content spam ring publishes 80 articles in 2 minutes about a fake celebrity death, or 100 local TV stations owned by one conglomerate simultaneously syndicate a routine press release. Triggering a breaking badge or push alert on raw article volume destroys user trust.
2. **Push-Alert Thundering Herd:** When a genuine breaking event fires a push notification to 25M users in the US, 5M users tap the alert within 30 seconds (**> 160K QPS**, 4x–8x normal peak). Every request tries to run GPU neural ranking + Redis feature lookups simultaneously, causing cascading timeouts and full outage right when users need news most!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Manual Newsroom Curation Only** | High editorial accuracy. | Slow (5–20 min lag); cannot scale across 100+ local regions and languages 24/7. | High-stakes global push confirmation only. |
| **B. Raw Article Count Threshold** | Simple Flink counter. | Easily gamed by syndication reprints, conglomerates, and SEO spam farms. | Never in production. |
| **C. Authority-Weighted Distinct-Ownership Velocity + Tiered Degradation Serving** | Catches genuine breaking stories in `< 45s`; immune to syndication/spam inflation; survives 10x push-alert stampedes cleanly. | Requires maintained publisher ownership graph + graceful fallback tiers. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Syndication-Proof Velocity Z-Score (Flink Sliding Windows):** For every active Story Cluster over 1-minute sliding windows (emitted every 15s), aggregate **only the max authority score per distinct `ownership_group`** (so 100 Sinclair/Gannett sister stations or 200 AP reprints count as **1** independent confirmation, not 200):
   `V(C, t) = SUM_{g in distinct_groups(C, t)} authority_score(g)`
   Compute a normalized anomaly score `Z = (V(C, t) - mu_topic_hour) / sigma_topic_hour`. Promote to **Breaking Fast-Path** only when `distinct_tier1_groups >= 3` AND `Z > 4.0` (with optional human-in-the-loop 30s approval gate for mass mobile push notifications, while feed slot injection is fully automated).
2. **Stampede-Proof Serving via Push Pacing + Degradation Ladder:**
   - **Staggered Push Fan-Out:** Pace mobile push notifications over 2–5 minutes (e.g., 100K/sec waves randomized by user bucket) rather than blasting 25M devices in 1 second.
   - **Pre-Warmed Breaking Landing Card:** Cache the breaking cluster's hydrated `"Full Coverage"` payload at the **CDN / Edge** (5-second TTL) so users tapping the push notification directly hit the CDN (`< 20ms`), bypassing the personalization ranker entirely.
   - **Automatic Ranking Degradation Ladder:** If Feed Serving p99 exceeds `120ms` or GPU inference queues saturate during a surge:
     - *Level 0 (Normal):* Full Heavy Neural + Bandit + MMR Ranker (`< 150ms`).
     - *Level 1 (Mild Load):* Skip Heavy Neural Ranker -> serve Fast GBDT/Two-Tower dot-product + Seen Filter (`< 60ms`).
     - *Level 2 (Extreme Surge):* Serve pre-computed **Geo + Top-Topic Cohort Cached Feeds** from Redis/Edge + client-side seen filtering (`< 15ms`, 99.99% survival).

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Heavy Neural Ranker / GPU Inference Stall** | Feed API times out across all users; cascading retries kill gateway. | Strict `50ms` per-stage **hedged deadline** + **Circuit Breaker** that auto-drops to Level 1 (CPU Light Ranker) or Level 2 (Cohort Cache) with zero user-visible errors. |
| **Publisher HTML Layout Redesign** | Extractor silently pulls empty text or sidebar junk for a major outlet (e.g., NYT), breaking clustering. | Automated **Extraction Quality Watchdog** alerts when per-domain mean word count, parse success rate, or JSON-LD match drops >30% over 15 min; auto-routes domain to fallback DOM/headless parser. |
| **Clustering Drift / Over-Merge Bug** | Bad embedding model deploy merges 10 unrelated stories into one massive cluster. | **Cluster Cohesion Guardrail** caps max cluster diameter and entity entropy; shadow-eval new embedding models on a golden labeled corpus before cutover; rollback via 30-day S3 raw HTML replay. |
| **Kafka / Flink Feature Lag (Backpressure)** | Real-time session vectors and seen-state fall minutes behind; users see recently clicked stories repeat. | Isolate Kafka topics by priority (`articles.tier1` vs `articles.longtail`; `events.clicks` vs `events.impressions`). Client SDK maintains a local 5-minute **in-memory seen-ID ring buffer** sent/applied on immediate refreshes to mask backend propagation lag! |
| **Single Region Outage** | 30–40% of global readers lose feed access. | **Active-Active Multi-Region** serving (each region holds a full replica of the tiny ~2 GB Live Cluster Index and local Redis user-profile caches with async cross-region replication). |

### Resiliency & Safety Guardrails
- **Bulkheads Across Ingestion Tiers:** Dedicated crawler worker pools, Kafka partitions, and NLP GPU queues for `Tier-1 Breaking` vs. `Tier-3 Long-Tail` ensure a flood of 500K noisy blog posts can never delay a Reuters breaking alert past 60 seconds.
- **Dead-Letter Queues (DLQs) & Poison-Pill Isolation:** Malformed UTF-8, zip-bomb HTML responses (`> 5 MB` cap), or corrupt RSS XML route to a DLQ after bounded retries without stalling partition progress.
- **Online Evaluation & Interleaving:** Before promoting any new ranking model, run **Team-Draft Interleaving** (mixing Model A and Model B cards in the same feed) followed by long-term A/B holdouts measuring **7-day retention, long-dwell reads (`> 45s`), hide rate, and topic diversity**—never shipping on short-term CTR alone.

### Observability, Copyright & Privacy
- **Golden SLIs / Alerts:**
  - *Freshness:* `ingested_to_indexed_latency` p95 (`< 45s` Tier-1), WebSub drop rate, adaptive poll staleness.
  - *Clustering Quality:* Offline daily **Cluster Purity / B-Cubed F1** on human-audited breaking events; live anomaly alerts on single-cluster size spikes or sudden singleton-cluster surges.
  - *Serving & Fairness:* Feed API p99 (`< 150ms`), degradation-level activation %, zero-result/empty-feed rate (`0%`), publisher concentration Gini coefficient, and clickbait bounce rate (`dwell < 10s`).
- **Copyright & GDPR Operations:** Honor publisher `robots.txt` / `noindex` / DMCA takedowns via a real-time **Tombstone Broadcast Topic** that purges an article from the Live Hybrid Index and Article DB in `< 60s`. User deletion requests (GDPR/CCPA) erase `u:prof:{user_id}` and all 7 `u:seen:*` keys synchronously and emit a tombstoned key to offline Parquet compaction jobs.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle paywalled publishers (NYT, WSJ, FT) without frustrating free users while still valuing high-authority journalism?**
> Never hide paywalled reporting completely (it often breaks major investigative stories), and never bypass paywalls. Store each article's `paywall_model` (`FREE | METERED | HARD_PAYWALL`) and the user's optional linked subscriptions (`subscribed_publishers[]`). Inside the **Cluster Lead Selector**, prefer an accessible or user-subscribed outlet as the primary lead card while keeping paywalled outlets clearly badged inside `"Full Coverage"`—and personalize paywall tolerance using each user's historical bounce/click behavior on paywalled domains.

**Q2: How do you cluster breaking news reported in Japanese, Spanish, and English into one global event while serving users in their native language?**
> Run a **multilingual shared-space bi-encoder** (e.g., LaBSE / multilingual E5) paired with **language-agnostic Wikidata entity IDs** so articles in any language project into the exact same cluster centroid space. Inside each `StoryCluster`, partition `lead_candidates` by `lang` (and `geo`), ensuring an English reader sees English reporting as the lead card while still benefiting from Japanese/local velocity signals that flagged the earthquake 3 minutes before Western outlets published!

**Q3: How do you stop AI-generated content farms and clickbait sites from hijacking breaking clusters or gaming your CTR bandits?**
> Enforce four layers of defense: (1) **Domain Authority & Provenance Gate**—new or low-trust domains cannot increment breaking velocity or win the Lead Card slot regardless of speed; (2) **Dwell-Time & Satisfaction Target**—train rankers and bandits on **long-dwell clicks (`> 45s`) minus bounce/hide penalties**, not raw clicks, so misleading headlines self-demote within minutes; (3) **Ownership-Group Collapsing** prevents 50 sister spam domains from faking consensus; and (4) **Originality Scoring** prioritizes the earliest canonical source over re-spun LLM rewrites.

**Q4: What happens if a publisher retracts a defamatory article or adds `noindex` after we already clustered and cached it?**
> Subscribe to publisher deletion pings (RSS/Sitemap removals + Publisher Portal instant takedown API) and run periodic lightweight `HEAD`/`GET` re-checks on top-ranked active articles. On `404`/`410`/`noindex` or legal takedown, publish an `article.tombstone` event on a high-priority Kafka broadcast topic consumed by every Live Index shard, Article Cache, and Cluster Lead Selector—evicting the article and promoting the next-highest-authority lead article in `< 60 seconds`.

**Q5: Product wants +5% CTR while Editorial demands breaking the "filter bubble." How do you balance these quantitatively?**
> Formulate re-ranking as a **constrained multi-objective optimization** problem rather than an ad-hoc debate: maximize predicted long-term user satisfaction (dwell + return visits) subject to measurable editorial guardrails—e.g., minimum **Topic Shannon Entropy** per session, minimum **Publisher Authority Floor**, mandatory **Civic/Breaking Slots**, and a calibrated **Contextual Bandit Exploration Budget (10–15%)**. Measure success via **30-day retention & satisfaction surveys**, where overly narrow clickbait feeds consistently lose to balanced feeds.

**Q6: How do you personalize the very first feed for a brand-new or logged-out user with zero interaction history?**
> Fall back gracefully through a **Cold-Start Context Cascade**: use coarse geo (IP/locale -> local news + national edition), device language, time-of-day, and any onboarding topic picks to query pre-computed **Geo/Topic Popularity + High-Authority Editorial Cohorts**. Reserve 2–3 exploratory topic cards on Page 1; the moment the user clicks or dwells on even **one** card, the Flink real-time session vector activates within `< 5s`, transforming Page 2 (infinite scroll) into a genuinely personalized feed.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Ingestion & Story Understanding Plane** (`< 60s` freshness) from **Personalization Serving Plane** (`< 150ms` p99), bridged by an in-memory **Live Hybrid Index**. |
| **Ingestion & Politeness** | **WebSub/PubSubHubbub push** (Tier-0) + **EWMA Adaptive Priority Frontier** (`ETag`/`304`) + per-domain Token Bucket (`robots.txt`) + JSON-LD paywall/`max-snippet` parser. |
| **Story Clustering** | **2-Stage:** 64-bit **SimHash** collapses verbatim wire reprints -> **Streaming Single-Pass Clustering** (Multilingual Emb + Wikidata Entities + Time Decay) + 5-min Split/Merge Reconciler. |
| **Hot Index & Storage** | Active 48h corpus (~500K clusters, **~2 GB**) replicated in RAM (**HNSW + Inverted Index**); Articles/Clusters in sharded NoSQL; User state in **Redis/Aerospike**. |
| **Cold-Start Ranking** | **4-Stage Funnel:** Multi-Source Retrieval -> Seen Filter + Light Scorer -> Heavy Multi-Task NN (Long-Term + `< 5s` Session Vec, Dwell-weighted) + **LinUCB Bandit** -> **MMR Diversity & Credibility Re-Ranker**. |
| **Seen Deduplication** | **7-Day Rolling Daily Bloom / Roaring Filters** (`~4.8 KB/user`, O(1) TTL expiry) keyed by `cluster_id:v{major_update_epoch}` so breaking updates re-surface cleanly. |
| **Breaking Detection** | Flink sliding windows computing **Authority-Weighted Distinct-Ownership Velocity Z-score** (immune to syndication/spam) -> regional Breaking Cache. |
| **Surge & Resiliency** | CDN-cached Full Coverage + paced pushes + **3-Tier Degradation Ladder** (Heavy NN -> Light CPU Ranker -> Geo/Topic Cohort Cache) for 99.99% availability. |
