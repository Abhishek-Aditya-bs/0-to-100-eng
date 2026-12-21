# Design a Photo & Short-Video Sharing Platform (like Instagram / Reels)

> **Target Context:** Consumer Media & Social (Meta, Intuit, Google, Apple)

---

## 1. Problem Overview & Core Architectural Tension

A Photo & Short-Video Sharing Platform (like Instagram and Reels) combines two fundamentally different consumer media products inside one mobile app: a **social-graph-driven sharing network** (Following Home Feed and ephemeral 24-hour Stories from friends and creators you follow) and an **interest-graph-driven short-video discovery engine** (Reels, serving an infinite, full-screen, swipeable stream of unconnected videos). Every day, hundreds of millions of creators upload high-resolution photos and vertical videos that must be moderated, transcoded into adaptive bitrates, cached at the global edge, ranked in milliseconds, and played instantaneously on flaky cellular networks.

Three core architectural tensions make this platform extraordinarily hard at 2B+ MAU scale:

1. **Social Fan-Out Skew vs. Real-Time Freshness:** A normal user with 400 followers expects their new photo to appear in friends' feeds within seconds. A celebrity with 200M followers cannot fan out 200M cache writes on publish without melting the storage fleet—yet their posts still must show up promptly and absorb millions of likes per minute without locking a single database row.
2. **Zero-Latency Video Start vs. Global CDN Egress Cost:** Reels live or die on a `< 200ms` swipe-to-first-frame experience. Aggressively prefetching full HD videos for upcoming swipes guarantees instant playback, but if a user swipes past after 1.5 seconds, naive prefetching doubles already massive (~75 Tbps peak) global CDN egress bills.
3. **Instant Publishing & Viral Discovery vs. Trust & Safety Enforcement:** Creators expect uploads to go live in seconds and viral Reels to hit millions of viewers within minutes. Running heavy multimodal safety models synchronously blocks publishing; skipping inline checks lets CSAM, gore, or spam go viral across CDN edges before moderators can react.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Media Upload & Publishing:** Upload photos, multi-photo carousels, ephemeral 24-hour Stories, and short vertical videos (Reels, 3–90s) with captions, audio tracks, and hashtags; support resumable uploads on unstable mobile networks.
2. **Dual-Feed Consumption:**
   - **Following Home Feed:** Ranked stream of posts from accounts the user follows, blending freshness and affinity.
   - **Discovery Reels Feed:** Infinite vertical-swipe stream of largely unconnected short videos personalized to real-time in-session behavior.
3. **Ephemeral 24-Hour Stories:** Publish photo/video Stories that auto-expire after 24 hours, render a top "Story Tray" ordered by closeness with seen/unseen ring indicators, and display the deduplicated **Story Viewer List** to the author.
4. **Social Graph & Viral Engagement:** Follow/unfollow accounts, like/unlike posts and Reels, comment, share, and track real-time play/view counts even under extreme celebrity traffic spikes.
5. **Inline & Async Content Moderation:** Automatically block known harmful media (CSAM/terrorism) before publication and classify policy violations across image, video, audio, and text before viral distribution.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **2B+ MAU**, **1B DAU**, **100M+ uploads/day**, **100B+ Reels plays/day**. |
| **Availability** | **99.99%** for Feed/Reels/Stories read & playback; **99.95%** for Media Upload & Engagement writes (AP-leaning for feeds, degraded fallback on ranking timeouts). |
| **Latency** | Home Feed API: `< 200ms` p99; Reels swipe-to-first-frame: `< 200ms` p95 (prefetch hit); Like/Follow ACK: `< 150ms` p99; Photo publish: `< 3s`, Reel playable: `< 15s` p95. |
| **Consistency Model** | **Read-your-own-writes** for a user's own uploads, likes, and follows; **eventual consistency (1–5s)** for fan-out feeds, global like/view counts, and follower totals. |
| **Durability & Lifecycle** | **99.999999999% (11 nines)** durability for published media blobs; strict **24h TTL expiry** for public Stories (retained only in private author archive). |
| **Trust & Compliance** | Zero tolerance for serving known CSAM hashes; GDPR/CCPA right-to-delete across object storage and CDN edge caches; regional data residency & copyright audio licensing. |

### Out of Scope
- Direct Messaging (1:1 and group E2EE chat) and live video streaming (RTMP/WebRTC live broadcasts).
- Ad auction real-time bidding (RTB) engine and creator monetization payouts (we expose sponsored-slot injection hooks in the ranker).
- In-app client video editing suite (filters, AR face meshes, timeline trimming happen on-device prior to upload).

---

## 3. Back-of-the-Envelope Estimations

Assume **Instagram / Reels** global scale: **2B MAU**, **1B DAU**, **100M media uploads/day**, and **100B Reels plays/day**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Media Uploads** | 100M/day (60M photos, 25M Stories, 15M Reels) / 86,400 | **~1,160/s avg, ~3,500/s peak** |
| **Home Feed & Stories API** | 1B DAU x 20 refreshes/day / 86,400 | **~230K QPS avg, ~700K peak** |
| **Reels Video Plays** | 100B plays/day (100/DAU) / 86,400 | **~1.16M/s avg, ~3.5M/s peak** |
| **Reels Ranking API** | 100B plays / 10 candidates per page / 86,400 | **~116K QPS avg, ~350K peak** |
| **Likes & Comments Writes** | 5B likes + 500M comments / day / 86,400 | **~64K/s avg, ~200K/s peak** |
| **Play/Watch Telemetry** | 100B plays x 2 events (start + heartbeat) / 86,400 | **~2.3M/s avg, ~7M/s peak** |
| **Daily Media Storage** | 60M photos(3MB) + 25M Stories(8MB) + 15M Reels(15MB) | **~605 TB/day (~220 PB/yr)** |
| **5-Year Media Storage** | 220 PB/yr x 5 (less expired Stories & cold tiers) | **~1.0 EB (Exabyte scale)** |
| **CDN Egress Bandwidth** | 100B plays x 2.5 MB watched + 50B images x 300 KB | **~25 Tbps avg, ~75 Tbps peak** |
| **Hot Feed & Story RAM** | 1B DAU x 500 feed IDs(16B) + Story trays/watermarks | **~12–15 TB distributed RAM** |

### Architectural Implications
- **Edge-First Media Delivery & Smart Prefetching:** Serving **75 Tbps** of peak media egress from central cloud storage is physically and financially impossible. Multi-tier CDN edge caching, modern codecs (HEVC/AV1 + WebP/HEIC), and strict **initial-chunk-only** client prefetching are mandatory.
- **Separate Graph/Feed Storage from Heavy Media Blobs:** Media blobs hit **~605 TB/day** (~1 EB in 5 years) and belong exclusively in geo-replicated Object Storage behind a CDN. Metadata and social graph edges stay tiny and live in sharded OLTP + distributed memory caches.
- **Write-Behind Buffering for Viral Skew:** **200K peak likes/sec** looks modest across 1,000 shards—until a single celebrity post absorbs 50K likes/sec on one `media_id`. Direct SQL `UPDATE posts SET like_count = like_count + 1` will instantly deadlock on row locks; we need sharded in-memory/Kafka counter aggregation.

---

## 4. Core Entities & Data Model

The data plane splits cleanly into five domain ownership boundaries: **Media & Post Metadata**, **Social Graph**, **Ephemeral Stories**, **Engagement Edges & Counters**, and **Video Embeddings/Features** for Reels discovery.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Media & Post Metadata, Users, Comments** | **Sharded MySQL / PostgreSQL** (sharded by `author_id` or `media_id`) | Strong consistency for author uploads, edits, deletes, and comment trees; mature replication and backup tooling. |
| **Social Graph & Like Edges** | **Distributed Graph Store (Meta TAO / Sharded MySQL + Write-Through Cache)** | Optimized for high-fan-out adjacency lookups (`follows`, `followed_by`, `user_liked_media`) with `< 5ms` p99 cached reads. |
| **Following Feed Inboxes & Story Trays** | **Redis Cluster / Valkey** (Sorted Sets & Hashes, backed by Cassandra/ScyllaDB) | Sub-5ms `ZREVRANGE` reads for pre-materialized user timelines; native TTL expiry for 24-hour Stories and Story viewer sets. |
| **Media Blobs & ABR Segments** | **Object Storage (S3 / GCS / Haystack)** + **Multi-Tier CDN** | 11-nines durability, lifecycle tiering (hot SSD -> warm HDD -> cold archive), immutable content-addressed segment caching. |
| **Reels Discovery Vectors & Features** | **Distributed ANN Index (FAISS / HNSW)** + **Online Feature Store (Redis/RocksDB)** | Sub-30ms top-K nearest-neighbor search over 100M+ active Reels embeddings; millisecond user-session feature retrieval. |
| **Watch Telemetry & Counter Aggregation** | **Kafka + Apache Flink + ClickHouse** | Absorbs 7M events/sec for real-time session features, trending signals, creator analytics, and deduplicated view counts. |

### Concrete Schema Outline

```sql
-- 1. Media Posts & Reels Metadata (Sharded by author_id for profile grids,
--    with secondary lookup table / Snowflake ID encoding shard for media_id)
CREATE TABLE media_items (
  media_id          BIGINT      PRIMARY KEY, -- Time-sortable Snowflake ID
  author_id         BIGINT      NOT NULL,
  media_type        SMALLINT    NOT NULL,    -- 1=PHOTO, 2=CAROUSEL, 3=REEL, 4=STORY
  status            SMALLINT    NOT NULL,    -- 0=UPLOADING, 1=PROCESSING, 2=PUBLISHED, 3=BLOCKED
  caption           TEXT,
  audio_track_id    BIGINT,                  -- Linked Reel audio / remix graph
  manifest_url      VARCHAR(512),            -- HLS/DASH master.m3u8 or WebP srcset JSON
  duration_ms       INT,                     -- Video duration (Reels/Stories)
  aspect_ratio      SMALLINT,                -- e.g., 916 for 9:16 vertical
  safety_state      SMALLINT    NOT NULL,    -- 0=PENDING, 1=SAFE, 2=DEMOTED, 3=REMOVED
  expires_at        TIMESTAMPTZ,             -- NULL for posts/Reels; +24h for Stories
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_author_created ON media_items (author_id, created_at DESC)
  WHERE status = 2;

-- 2. Social Graph Edges (TAO-style dual-indexed adjacency store)
-- Partitioned by user_id (outbound) and target_id (inbound)
CREATE TABLE follow_edges (
  follower_id       BIGINT      NOT NULL,
  followee_id       BIGINT      NOT NULL,
  is_close_friend   BOOLEAN     DEFAULT FALSE,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (follower_id, followee_id)
);

-- 3. Idempotent User-Like Edge Store (Sharded by user_id for fast feed hydration)
-- Answers "Did viewer_id like these 20 media_ids?" in one multi-key lookup.
CREATE TABLE user_likes (
  user_id           BIGINT      NOT NULL,
  media_id          BIGINT      NOT NULL,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, media_id)
);

-- 4. Sharded Engagement Counters (Prevents single-row DB lockups on viral posts)
CREATE TABLE media_counter_shards (
  media_id          BIGINT      NOT NULL,
  shard_slot        SMALLINT    NOT NULL,    -- 0..63 for viral posts, 0 for normal
  like_count        BIGINT      NOT NULL DEFAULT 0,
  view_count        BIGINT      NOT NULL DEFAULT 0,
  comment_count     BIGINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (media_id, shard_slot)
);
```

```text
-- 5. Redis Key Layout (Ephemeral Stories & Following Inbox)
home_inbox:{uid}       -> ZSET [score=epoch_ms, member=media_id] (cap 800)
story_items:{aid}      -> ZSET [score=epoch_ms, member=story_id] (TTL 24h)
story_seen:{vid}       -> HASH [author_id -> last_seen_ts]       (TTL 48h)
story_viewers:{sid}    -> ZSET [score=view_ts,  member=vid]      (TTL 24h)
reel_seen:{uid}        -> Bloom / Cuckoo Filter (last 10K watched Reels)
```

> **Why Snowflake `media_id` matters:** Encoding `(41-bit timestamp | 13-bit shard_id | 10-bit sequence)` into `media_id` makes IDs naturally time-ordered (ideal for cursor pagination and B-Tree locality) and allows any service to route `media_id` directly to its owning shard without a central lookup table.

---

## 5. API & System Interface Contract

All clients authenticate via `Authorization: Bearer <JWT>` and pass device capability headers (`X-Device-Codec: av1,hevc,h264`, `X-Net-Quality: 4g_good`). Mutating endpoints require an `Idempotency-Key` header to prevent duplicate posts or double-likes on flaky mobile retries.

### 1. Resumable Media Upload (Init + Direct Chunk Upload + Finalize)
```http
POST /v1/media/uploads:init
Idempotency-Key: upl_u4812_99a8c1
```
**Request:**
```json
{
  "media_type": "REEL",
  "content_type": "video/mp4",
  "file_size_bytes": 24500000,
  "sha256_checksum": "e3b0c44298fc1c14...",
  "client_perceptual_hash": "pdq_0a8f91c2..."
}
```
**Response (`201 Created`):**
```json
{
  "upload_id": "upl_78123901",
  "media_id": "182938471029384",
  "upload_urls": [
    { "part": 1, "url": "https://upload-edge.cdn.example/s3-presigned-p1" },
    { "part": 2, "url": "https://upload-edge.cdn.example/s3-presigned-p2" }
  ],
  "chunk_size_bytes": 5242880,
  "expires_in_sec": 3600
}
```
*(After direct chunk uploads finish, client calls `POST /v1/media/{media_id}:publish` with caption, audio ID, and `Idempotency-Key` to trigger safety gating, transcoding, and fan-out.)*

### 2. Following Home Feed (Cursor-Paginated + Story Tray)
```http
GET /v1/feed/home?cursor=eyJ0cyI6MTc5Nzc1MDAwMH0&limit=20&include_stories=true
```
**Response (`200 OK`):**
```json
{
  "story_tray": [
    { "author_id": "9012", "latest_ts": 1797751200, "has_unseen": true }
  ],
  "items": [
    {
      "media_id": "182938471029384",
      "author": { "id": "9012", "handle": "alex_shoots" },
      "media_type": "PHOTO",
      "image_variants": { "w640": "https://cdn.../640.webp", "w1080": "https://cdn.../1080.webp" },
      "viewer_has_liked": true,
      "counts": { "likes": 14820, "comments": 312 }
    }
  ],
  "next_cursor": "eyJ0cyI6MTc5Nzc0MjAwMH0"
}
```

### 3. Discovery Reels Feed (Session-Aware + Zero-Latency Prefetch Manifest)
```http
POST /v1/reels/feed
```
**Request (carries real-time in-session micro-signals from the last 5 swipes):**
```json
{
  "session_id": "sess_9f2a11",
  "page_size": 10,
  "recent_signals": [
    { "media_id": "182938471020011", "watch_ms": 18200, "duration_ms": 19000, "liked": true, "rewatches": 1 },
    { "media_id": "182938471020012", "watch_ms": 900,   "duration_ms": 24000, "skipped": true }
  ],
  "device_caps": { "codecs": ["av1", "hevc", "h264"], "est_bandwidth_kbps": 6500 }
}
```
**Response (`200 OK`):**
```json
{
  "reels": [
    {
      "media_id": "182938471029999",
      "hls_master_url": "https://cdn.../182938471029999/master.m3u8",
      "prefetch_hint": {
        "init_segment_url": "https://cdn.../182938471029999/av1_720p/init.mp4",
        "first_chunk_url": "https://cdn.../182938471029999/av1_720p/seg_000.m4s",
        "prefetch_bytes": 620000
      },
      "poster_webp_url": "https://cdn.../182938471029999/frame0.webp",
      "viewer_has_liked": false,
      "counts": { "likes": 291400, "views": 4120000 }
    }
  ]
}
```

### 4. Engagement Mutation (Idempotent Like / Story View Receipt)
```http
POST /v1/media/{media_id}/likes
Idempotency-Key: like_u4812_182938471029999_1
```
*(Returns `200 OK` immediately after durable edge write + Kafka counter delta publish. Story view receipts batch via `POST /v1/stories/views:batch` to save client battery and radio wakeups.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture decouples **Media Ingestion & Transcoding**, **Dual-Feed Serving** (Home vs. Reels), **Ephemeral Stories**, and **Async Engagement/Moderation** so heavy video processing or viral engagement storms never degrade feed reads.

```text
                       +----------------------------+
                       | Mobile / Web Clients       |
                       | (ABR Player + Prefetcher)  |
                       +------+--------------+------+
                              |              |
              Media Blobs     |              | API Calls (HTTPS/gRPC)
              (HLS/WebP)      v              v
                  +-----------+---+    +-----+--------------------+
                  | Multi-Tier    |    | API Gateway / Edge LB    |
                  | Global CDN    |    | (Auth, Rate Limit, Geo)  |
                  +-------+-------+    +--+--------+-----------+--+
                          ^               |        |           |
                          | Origin Pull   |        |           |
                          |               v        v           v
              +-----------+-----+  +------+----+ +-+--------+ ++-----------+
              | Object Storage  |<-+ Upload &  | | Dual-Feed| | Engagement |
              | (Raw + Transcod)|  | Media Svc | | Gateway  | | & Story Svc|
              +--------+--------+  +-----+-----+ ++----+----+ +-----+------+
                       ^                 |        |    |            |
                       |                 v        |    |            |
              +--------+--------+  +-----+-----+  |    |            |
              | Async Transcode |<-+ Inline T&S|  |    |            |
              | & Multimodal T&S|  | (PDQ Hash)|  |    |            |
              | DAG Workers     |  +-----+-----+  |    |            |
              +--------+--------+        |        |    |            |
                       |                 v        |    |            |
                       +---------->+-----+-----+  |    |            |
                                   | Kafka Bus |<-+----+------------+
                                   ++----+----++       |
                     +--------------+    |    +--------+---------+
                     v                   v             |         v
            +--------+--------+  +-------+--------+    |  +------+--------+
            | Fan-Out Service |  | Flink Streams  |    |  | Reels Discov. |
            | (Hybrid Push/   |  | (Counters,     |    |  | (2-Tower ANN  |
            |  Pull Celebr.)  |  |  Session Feats)|    |  |  + ML Ranker) |
            +--------+--------+  +-------+--------+    |  +------+--------+
                     |                   |             |         |
                     v                   v             v         v
            +--------+-------------------+-------------+---------+--------+
            | Data Layer: Sharded MySQL/PG | TAO Graph | Redis Cluster    |
            |             ANN Vector Index | Online Feature Store         |
            +-------------------------------------------------------------+
```

### Write Path Walkthrough (Uploading a Photo, Story, or Reel)
1. **Direct Chunked Upload:** Client calls `/v1/media/uploads:init`, receives pre-signed edge upload URLs, and streams chunks directly to **Object Storage** (bypassing API servers completely).
2. **Inline Perceptual Hash Gate:** On `:publish`, the **Upload & Media Service** runs synchronous **PDQ / PhotoDNA** perceptual hash checks on the image or extracted keyframes against the known-harmful blocklist. Known CSAM/banned media is blocked immediately (`status = BLOCKED`) before ever touching feeds or CDNs.
3. **Async Transcoding & Multimodal Safety:** Clean uploads emit `media.uploaded` to Kafka. **Transcode DAG Workers** generate multi-res WebP/HEIC pyramids (photos) or parallel GOP-chunked HLS/DASH renditions (Reels/Stories) while **Multimodal T&S Workers** score visual frames, OCR text, and ASR audio transcripts.
4. **Publish & Dual Distribution:** Once the first playable rendition (`360p`/`720p` + poster) lands in Object Storage, `media.published` fires:
   - **Normal user (`<= 100K` followers):** **Fan-Out Service** pushes `media_id` into followers' `home_inbox:{uid}` Redis Sorted Sets (or `story_items:{author_id}` for 24h Stories).
   - **Celebrity (`> 100K` followers):** No inbox fan-out; post stays in `author_posts` cache for merge-on-read.
   - **Public Reel:** Indexed immediately into the **Reels ANN Vector Index** (with initial content/audio/creator embeddings) so discovery cold-start traffic can test engagement.

### Read Path Walkthrough (Home Feed, Stories & Reels)
1. **Following Home Feed + Story Tray:** **Dual-Feed Gateway** fetches the viewer's pre-materialized `home_inbox:{uid}` from Redis, merges recent posts from any **celebrities** the viewer follows (Fan-out-on-Read), filters muted/blocked accounts, scores the top ~200 candidates via the **Home ML Ranker**, and hydrates metadata + `viewer_has_liked` + sharded counts in parallel. Simultaneously, it queries active 24h `story_items` for followed accounts and diffs timestamps against `story_seen:{viewer_id}` to light up unseen Story rings.
2. **Discovery Reels Feed:** Client sends `/v1/reels/feed` with its last 5 swipe signals. The **Reels Discovery Service** retrieves ~1,000 unconnected candidates via Two-Tower ANN + trending/audio pools, filters out already-watched IDs via `reel_seen:{user_id}` Bloom filter, runs a multi-stage **ML Ranker** conditioned on real-time session features, and returns 10 Reels with exact `init_segment_url` and `first_chunk_url` prefetch hints.
3. **Zero-Latency Playback:** While the user watches Reel `N`, the mobile client's **Prefetcher** pulls the first 2 seconds of Reels `N+1` and `N+2` from the nearest **CDN Edge PoP** into memory. When the user swipes up, Reel `N+1` starts decoding in `< 100ms` with zero spinner.

---

## 7. Deep Dives & Architectural Trade-Offs

Our baseline works cleanly on paper, but five production walls will break it under real Instagram/Reels traffic. Let's solve each one systematically.

---

### Deep Dive 1: Following Home Feed — Hybrid Fan-Out & Celebrity Hotspots

#### The Bottleneck & Failure Scenario
The social graph obeys a brutal power law: 99.5% of users have `< 5,000` followers, while top celebrities have **100M–600M followers**. If a celebrity posts a photo and we execute **Fan-out-on-Write** (push), writing 200M Redis entries takes minutes, saturates Redis network I/O, triggers massive cache evictions, and creates a "celebrity lag" where early followers see the post 10 minutes before late followers. Conversely, if we use pure **Fan-out-on-Read** (pull) for everyone, a user following 1,500 friends triggers 1,500 scatter-gather queries on every refresh—blowing our `< 200ms` p99 latency SLO.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Fan-Out-on-Write (Push)** | Ultra-fast reads (`O(1)` Redis `ZREVRANGE`); simple read path. | Disastrous write amplification for celebrities (200M writes/post); wasted writes to inactive/churned followers. | Small social networks (<10K max followers). |
| **B. Pure Fan-Out-on-Read (Pull)** | Zero write amplification; instant publish for celebrities. | Slow reads (`O(K)` for K followed accounts); heavy read DB/cache fan-in at 700K QPS. | Low-QPS feeds or pure interest graphs. |
| **C. Hybrid Push/Pull (Threshold = 100K Followers) + Active-User Pruning + ML Ranking** | Sub-50ms candidate retrieval; eliminates celebrity write storms; skips pushing to dormant accounts. | Slightly more complex read path (merge inbox + followed celebrities); requires tier-transition handling. | **Chosen Approach** (Instagram / X / Meta standard). |

#### Concrete Mechanics
1. **Tiered Author Classification:** Every author carries a `fanout_tier` flag updated asynchronously when follower count crosses `100K` (with hysteresis: promote at 100K, demote at 80K to prevent flapping).
   - **Normal (`<= 100K`):** Async Fan-Out Workers push `(epoch_ms, media_id)` into `home_inbox:{follower_id}` **only for active followers** (e.g., active within the last 14 days). Dormant users who return after 30 days fall back to a one-time pull backfill.
   - **Celebrity (`> 100K`):** Zero follower inbox pushes. Write once to `celebrity_posts:{author_id}` (replicated across regional read caches to avoid hot-key overload).
2. **Read-Time Merge & Two-Stage Home Ranking:**
   - Fetch top ~400 IDs from `home_inbox:{viewer_id}`.
   - Look up the viewer's small subset of followed celebrities (`followed_celebs:{viewer_id}`, typically 10–50 accounts) and multi-get their recent posts from regional `celebrity_posts` caches.
   - Merge, deduplicate, and score ~500 candidates in a lightweight **Home Ranker** predicting `P(like)`, `P(comment)`, `P(dwell > 10s)`, and `P(author_affinity)` so high-signal posts surface even if posted 6 hours ago.

```text
[Author Publishes Post]
          |
          +---(<= 100K followers)---> [Kafka: fanout.push]
          |                                   |
          |                        (Filter Active 14d Users)
          |                                   v
          |                        [Redis: home_inbox:{uid}]
          |                                   |
          +---(> 100K Celebrity)----> [Regional Cache: celeb_posts:{aid}]
                                              |
[Viewer Refreshes Home]                       |
          |                                   v
          +----------> [Merge Inbox + Followed Celebs (~500 IDs)]
                                              |
                                              v
                       [ML Home Ranker -> Top 20 -> Hydrate]
```

---

### Deep Dive 2: Discovery Reels Feed — Two-Tower ANN, Session Re-Ranking & Zero-Latency Swipe Prefetching

#### The Bottleneck & Failure Scenario
Unlike the Home Feed (bounded to ~1,000 followed accounts), **Reels Discovery** must pick the single most engaging 15-second video out of **100M+ active unconnected videos** in `< 150ms`—and adapt *within 2 swipes* if a user who normally watches cooking videos suddenly watches two street-photography Reels to completion. Then, once ranked, the mobile client must start playing the next Reel in `< 200ms` upon swipe without burning gigabytes of unused mobile data or exploding CDN egress costs.

#### Trade-Off Matrix (Candidate Retrieval & Prefetching)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Full-Corpus Heavy Neural Scoring** | Highest theoretical accuracy. | Impossible at 100M items x 350K QPS (needs millions of GPUs). | Offline benchmarks only. |
| **B. Static Pre-Computed Hourly Recommendations** | Cheap serving; simple cache lookup. | Blind to live in-session intent (takes hours to react to a topic shift or fast-skips). | Email digests / Explore tiles. |
| **C. Multi-Stage Funnel: Two-Tower ANN + Real-Time Session Re-Ranker + Initial-Chunk Prefetching** | Sub-120ms end-to-end ranking over 100M+ Reels; adapts within 1–2 swipes; `< 150ms` swipe playback with bounded CDN overhead. | Complex ML serving infrastructure (ANN sharding, Flink session state, client ABR buffer coordinator). | **Chosen Approach** (Instagram Reels / TikTok / YouTube Shorts). |

#### Concrete Mechanics
1. **4-Stage Reels Ranking Funnel (`< 120ms` server budget):**
   - **Stage 1 — Multi-Source Candidate Generation (`~100M -> ~1,500`, `25ms`):** Run parallel retrievers: (a) **Two-Tower Neural Network**—an Item Tower pre-computes 128-dim video embeddings (visual + audio + caption + creator) stored in sharded **FAISS / HNSW IVF-PQ** indexes; at request time, the User Tower computes a live user embedding from long-term history + `recent_signals` and runs Approximate Nearest Neighbor (ANN) dot-product search; (b) **Trending/Geo Pool**; (c) **Audio/Hashtag Affinity Pool**; (d) **Fresh Exploration Pool** (5–10% slots giving newly uploaded Reels a 200-view cold-start test batch to escape popularity bias).
   - **Stage 2 — Seen-Filtering & Safety Gate (`~1,500 -> ~800`, `5ms`):** Drop already-watched Reels using a per-user **Cuckoo/Bloom Filter** (`reel_seen:{user_id}`) and strip `DEMOTED`/`REMOVED` safety flags.
   - **Stage 3 — Heavy Multi-Task Ranking (`~800 -> ~50`, `55ms`):** A Deep & Cross Network (DCN) / Transformer ranker predicts multiple engagement heads (`E[watch_time]`, `P(complete)`, `P(rewatch)`, `P(share)`, `P(like)`, `P(fast_skip)`), ingesting real-time **Flink session features** (last 20 swipes' topics, skip streak, current time of day).
   - **Stage 4 — Session Re-Ranking & Diversity (`~50 -> 10`, `10ms`):** Apply Maximal Marginal Relevance (MMR) to prevent 3 consecutive videos from the same creator or audio track, enforce creator freshness caps, and inject ad/sponsored slots.
2. **Client-Side Zero-Latency Swipe Prefetching (The Secret to Instant Reels):**
   - Naive prefetching downloads entire 15 MB videos for `N+1..N+5`, wasting 60%+ CDN bandwidth when users swipe rapidly.
   - Instead, the server embeds a **`prefetch_hint`** (exact `init.mp4` moov atom + `seg_000.m4s`, ~2–3 seconds of video at ~500–800 KB) directly inside the `/v1/reels/feed` response—saving an extra HLS manifest round-trip!
   - The mobile **Prefetch Scheduler** uses a strict **bandwidth-aware sliding window**:
     - Currently playing Reel `N`: full ABR streaming (upgrades to `1080p` if user watches >3s).
     - Reel `N+1`: prefetch `init + first 3s` (`~600 KB`) + pre-initialize hardware video decoder surface.
     - Reel `N+2`: prefetch `init + first 2s` (`~400 KB`) + `poster.webp`.
     - Reel `N+3`: prefetch `poster.webp` only (`~40 KB`).
   - If the user enters a rapid-swipe burst (`< 1s` dwell on 3 Reels in a row), the client dynamically downgrades prefetch bitrate (`720p -> 360p`) and shrinks the window to `N+1` only to protect battery, cellular data, and CDN cost.

```text
[100M Active Reels]
        |
   (1) Two-Tower ANN + Trending + Exploration (25ms) ---> ~1,500 candidates
        |
   (2) Bloom Filter (Seen) + Safety Filter (5ms) -------> ~800 candidates
        |
   (3) Multi-Task ML Ranker + Flink Session Feats (55ms)-> ~50 candidates
        |
   (4) Diversity Re-Ranker + Prefetch Hints (10ms) ------> 10 Reels to Client
        |
[Mobile Client Sliding Prefetch Window]
  Reel N   (Playing)  : [====== ABR Stream (720p/1080p) ======]
  Reel N+1 (Next)     : [init + 3s chunk] + Decoder Warmed  -> <100ms start!
  Reel N+2 (Queued)   : [init + 2s chunk] + Poster WebP
  Reel N+3 (Standby)  : [Poster WebP only]
```

---

### Deep Dive 3: Media Upload, Async Transcoding, CDN Tiering & Ephemeral 24h Stories

#### The Bottleneck & Failure Scenario
Three distinct media challenges collide here:
1. **Slow Video Publish Latency:** A 60-second 4K iPhone Reel (~120 MB) transcoded serially into 4 resolutions x 3 codecs (`H.264`, `HEVC`, `AV1`) takes 3–5 minutes on a single CPU—unacceptable when creators expect to see their Reel live within 15 seconds.
2. **CDN Origin Storms:** When a Reel goes viral, millions of edge PoPs miss cache simultaneously and hammer Origin Object Storage.
3. **Ephemeral 24h Stories & Viewer Lists:** 25M Stories/day must vanish globally at the 24-hour mark, yet while alive, a celebrity's Story collects **10M+ unique viewers** whose deduplicated list the author can scroll—plus 1B users need instant "unseen colorful ring" state in the Story Tray.

#### Trade-Off Matrix (Video Transcoding Pipeline)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Serial Monolithic FFmpeg Worker** | Simple code; single container per video. | Minutes of publish latency for 60s HD video; poor CPU utilization. | Low-volume UGC tools. |
| **B. On-the-Fly Edge Transcoding Only** | Saves storage for zero-view videos. | Massive latency spikes & compute cost on viral Reels; complex edge state. | Long-tail image resizing (WebP/HEIC). |
| **C. Parallel GOP-Chunked DAG + Priority Ladder + Tiered Lazy Codec Encoding** | Playable in `< 10s`; saves 60% compute by reserving expensive AV1 encodes for popular Reels; optimal CDN cache hit rate. | Requires GOP-aligned splitter/stitcher and popularity trigger for AV1 upgrades. | **Chosen Approach** (Meta / YouTube / Netflix standard). |

#### Concrete Mechanics
1. **Parallel GOP-Chunked Transcoding & Lazy AV1:**
   - **Photos:** Generate standard WebP/HEIC/AVIF width breakpoints (`320w`, `640w`, `1080w`, `1440w`) in `< 1s` using libvips/SIMD workers and strip EXIF GPS metadata for user privacy.
   - **Reels & Video Stories:** Split the uploaded video along **GOP (Group of Pictures) keyframe boundaries** into 2-second chunks and fan out across a stateless transcoding pool. Produce **fast H.264 (`360p`, `720p`) first** (~5–8s end-to-end) and mark the Reel `PUBLISHED` immediately!
   - **Cost-Aware Codec Ladder:** `AV1` saves ~30–40% CDN bandwidth over H.264 (huge at 75 Tbps!) but costs ~10x more CPU to encode. Because 80% of Reels get `< 500` views, we only trigger `HEVC`/`AV1` (`1080p`) encoding asynchronously once a Reel crosses a **popularity threshold** (e.g., `> 1,000` views/hour or uploaded by a verified/high-reach creator).
2. **Multi-Tier CDN & Origin Shield:**
   - Media segments are immutable and content-addressed (`/{media_id}/{codec}_{res}/seg_003.m4s`, `Cache-Control: public, max-age=31536000, immutable`).
   - Route Edge PoP cache misses through a regional **Origin Shield** layer (request coalescing ensures 10,000 simultaneous edge misses trigger only **1** fetch from Object Storage). Proactively push viral Reels' `init + seg_000` to Tier-1 Edge PoPs.
3. **Ephemeral 24h Stories & High-Scale Viewer Lists:**
   - **Auto-Expiry:** Store active Story IDs in `story_items:{author_id}` (Redis ZSET) with `score = publish_ts` and expire entries `> 24h` on read (`ZREMRANGEBYSCORE`) plus native key TTL. Object blobs move to private author-only archive buckets; CDN signed URLs carry `exp = publish_ts + 24h` so even cached CDN links become unreachable at hour 24.
   - **Unseen Ring Calculation:** Never store a `(viewer_id, story_id)` row for every Story. Store a compact `story_seen:{viewer_id}` hash mapping `author_id -> last_seen_story_ts`. On Home load, compare `author.latest_story_ts > viewer.last_seen_story_ts` in `O(1)` per followed author!
   - **Story Viewer List:** Write viewer receipts to Kafka -> Flink/Batcher -> `story_viewers:{story_id}` (Redis ZSET with 24h TTL, keyed by `viewer_id` for automatic deduplication and sorted by `view_ts`). For celebrity Stories exceeding 100K viewers, cap the hot Redis ZSET to the most recent 10K viewers + exact HyperLogLog total viewer count, spilling full lists to Cassandra/ScyllaDB with native `TTL = 86400s`.

---

### Deep Dive 4: Viral Engagement Counters (Likes, Views & Comments) Without Hot-Row Lockups

#### The Bottleneck & Failure Scenario
Suppose a global superstar posts a Reel and receives **100,000 likes and 2,000,000 views in the first 60 seconds**.
- If every `POST /likes` runs `UPDATE media_items SET like_count = like_count + 1 WHERE media_id = X`, Postgres/MySQL serializes all 100K transactions on a single B-Tree row lock -> lock wait timeouts, connection pool exhaustion, and cascading outage across the shard.
- Worse, two consistency expectations conflict:
  1. **Total count (`1,420,391 likes`)** can safely lag by 2–5 seconds (eventual consistency).
  2. **Personal like state ("Is the heart icon red for ME?")** MUST be strongly consistent (read-your-own-writes), and retrying a network timeout must never double-increment the count!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct SQL Row `UPDATE` Counter** | Always exact; zero extra infra. | Immediate row-lock meltdown on viral posts (>500 writes/s per row). | Low-traffic internal apps. |
| **B. Pure Redis `INCR` Without Deduplication** | Very fast (`100K+ ops/s`). | Retries double-count likes; Redis failover can lose counts; still hits single-key Redis CPU ceiling at >100K ops/s. | Ephemeral non-critical metrics. |
| **C. Idempotent Edge Store + Kafka/Flink Windowed Aggregation + Striped Counter Shards** | Zero DB row lockups; strictly deduplicated likes; exact read-your-own-writes heart state; scales to millions of likes/min per post. | Eventual consistency (1–3s) on total count; requires background reconciliation for rare edge drift. | **Chosen Approach** (Meta / YouTube / Instagram scale). |

#### Concrete Mechanics
1. **Idempotent User-Like Deduplication (`user_likes` sharded by `user_id`):**
   - Because `user_likes` is sharded by **`user_id`** (not `media_id`!), 100,000 different users liking the same celebrity post scatter evenly across **all 1,000 database shards**—zero hot-shard contention!
   - Execute `INSERT INTO user_likes (user_id, media_id) VALUES ($u, $m) ON CONFLICT DO NOTHING`.
   - **Crucial Gate:** Emit a `+1` delta event to Kafka (`engagement.deltas`) **only if `rows_affected == 1`**. Duplicate mobile retries return `rows_affected == 0` and emit nothing—guaranteeing idempotent counter math. Similarly, `DELETE` emits `-1` only if `rows_affected == 1`.
   - Update the user's write-through edge cache (`TAO` / Redis) immediately so refreshing the feed shows their red heart instantly (read-your-own-writes).
2. **Sharded Write-Behind Counter Aggregation:**
   - Kafka (`engagement.deltas`) is partitioned by **`hash(media_id, random_salt_0_to_63)`** so even a mega-viral `media_id` never creates a hot Kafka partition!
   - **Flink** aggregates deltas in **1-second tumbling windows** per `(media_id, salt)`—collapsing 50,000 individual `+1` events into a **single** `+780` update per shard slot!
   - Flink flushes compacted deltas to `media_counter_shards (media_id, shard_slot)` and updates a cached rollup key `counts:{media_id}` in Redis (replicated across read replicas to absorb 700K QPS reads).
3. **Deduplicated View Counts:** A Reel view counts only after `>= 3 seconds` of continuous playback (client heartbeat). Flink deduplicates `(user_id, media_id)` over a rolling 30-minute RocksDB/HyperLogLog window before rolling up `view_count`, preventing bot refresh farms from inflating play counts.

```text
[100K Users Like Celebrity Post M]
         |
         v (Sharded by user_id -> spreads across ALL 1,000 shards!)
[INSERT user_likes (uid, M) ON CONFLICT DO NOTHING]
         |
   (Only if inserted == 1 -> Idempotent!)
         |
         v (Partitioned by hash(M, salt 0..63) -> no hot Kafka partition!)
[Kafka: engagement.deltas]
         |
         v (1-sec tumbling window collapses 50K events -> 64 batch sums)
[Flink Counter Aggregator]
         |
         +---> [DB: media_counter_shards (M, slot 0..63)]
         +---> [Redis Replicas: counts:{M}] (served at <2ms on Feed reads)
```

---

### Deep Dive 5: Trust & Safety — Inline Perceptual Hash Blocking & Async Multimodal Moderation

#### The Bottleneck & Failure Scenario
At **100M uploads/day**, manual human review is mathematically impossible before publication. Yet letting harmful content slip through causes catastrophic harm:
- **Zero-tolerance content (CSAM, known terrorist footage):** Must **never** be stored publicly, fanned out, or cached on any CDN edge. Even simple image crops, brightness shifts, or re-encodings defeat cryptographic SHA-256 hashes.
- **Novel policy violations (graphic violence, hate speech, scams, audio-hidden slurs):** Cannot be caught by hash blocklists alone; they require expensive GPU multimodal models (vision + OCR + Whisper-style ASR + text) that take 5–30 seconds and cannot sit synchronously on the publish path without destroying upload UX.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Post-Publish User Reporting** | Zero upload latency; low GPU cost. | Catastrophic exposure of CSAM and viral misinformation before takedown. | Unacceptable legally & ethically. |
| **B. Full Multimodal ML Synchronously on Upload** | Catches novel abuse pre-publish. | 10–30s upload latency; huge GPU fleet sized for peak upload spikes; breaks live Story UX. | High-risk ad creative approval. |
| **C. Two-Tier Pipeline: Inline Perceptual Hash Block + Async Multimodal ML + Velocity-Gated Viral Review** | `< 50ms` inline blocking of known harmful media (crop/filter resistant); fast publish UX; stops novel abuse *before* viral explosion. | Requires CDN purge orchestration and shadow-demotion state in Reels ranker. | **Chosen Approach** (Meta / Google / Apple standard). |

#### Concrete Mechanics
1. **Tier 1 — Inline Synchronous Perceptual Hash Blocking (`< 50ms`):**
   - At `:publish`, compute perceptual hashes—**Meta PDQ** (256-bit DCT hash for images), **Microsoft PhotoDNA** (NCMEC CSAM database), and **TMK+PDQF** (temporal video fingerprints over extracted keyframes)—and query an in-memory Hamming-distance index (`MIH` / `FAISS Binary`).
   - Unlike SHA-256, perceptual hashes match within a small Hamming radius even if an attacker crops, rotates, resizes, or adds a color filter.
   - **Action on match:** Hard-block immediately (`status = BLOCKED`), quarantine raw blob for legal reporting, emit **zero** fan-out or discovery events.
2. **Tier 2 — Async Multimodal ML Classifiers (`3–15s` parallel with transcoding):**
   - Extract keyframes, run **Vision Transformer** (nudity/gore/weapons), **OCR** (text overlaid on memes/videos), **ASR** (speech-to-text on Reel audio track), and **Caption LLM Classifier**, fusing outputs into a calibrated risk score `P(violation)`.
   - **Tiered Enforcement Matrix:**
     - `P >= 0.95` (High Confidence): Auto-takedown -> mark `safety_state = REMOVED`, issue **immediate CDN Edge Purge** (`Fastly/Cloudflare surrogate-key purge < 5s`), tombstoning the post in feed hydrators.
     - `0.50 <= P < 0.95` (Borderline): Immediately set `safety_state = DEMOTED` (strictly excluded from **Reels Discovery** unconnected recommendations, stopping virality cold while allowing review) and enqueue to human moderators prioritized by `view_velocity x risk_score`.
     - **Viral Velocity Circuit Breaker:** Any newly published Reel crossing `10K views in 10 min` automatically triggers a high-priority re-check with heavier multimodal models before entering Tier-1 global discovery pools.

```text
[Upload Complete]
       |
       v (<50ms Synchronous Gate)
[PDQ / PhotoDNA / TMK Perceptual Hash Lookup]
       |
       +-- Match? ---> [HARD BLOCK + Quarantine] (Never hits CDN/Feeds!)
       |
       +-- Clean ----> [Publish + Parallel Async Pipeline]
                              |
              +---------------+---------------+
              v                               v
     [Transcode DAG]             [Multimodal ML Classifiers]
     (WebP / HLS ABR)            (Vision + OCR + ASR + Text)
                                              |
             +--------------------------------+-----------------------+
             v                                v                       v
     [P < 0.50: SAFE]                [0.50..0.95: DEMOTE]     [P >= 0.95: DEL]
     (Full Reels Recs)               (No Discovery+Queue)     (DB + CDN Purge)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Reels ML Ranker / GPU Fleet Timeout** | Blank Reels tab; 100% failure on core engagement surface. | **Tiered Graceful Degradation:** Strict `120ms` RPC deadline -> fall back to lightweight CPU linear ranker -> fall back to regional **Pre-Computed Trending Reels Pool** cached in Redis (app never shows an empty screen). |
| **Redis Home Inbox Cluster Node Failure** | Affected users see empty Home Feeds. | Primary-replica failover per shard (`< 10s`); on cold cache miss, **Home Feed Service** degrades cleanly to bounded Fan-out-on-Read (fetching top 50 closest followed accounts from TAO/MySQL). |
| **CDN Provider Regional Outage** | Video playback stalls and buffering spikes in an entire geography. | **Multi-CDN Steering** (e.g., internal PoPs + Fastly + Akamai/CloudFront) controlled via DNS/client-manifest dynamic weighting using real-time client QoE telemetry (TTFF and rebuffer ratio). |
| **Transcoding Queue Backlog (New Year's Eve 5x Upload Spike)** | Reels stuck in `PROCESSING` for 20+ minutes. | **Priority Bulkheads & Adaptive Ladder:** Shed expensive `1080p`/`AV1` jobs temporarily; prioritize fast `360p/540p H.264` + Story transcodes so publish SLA holds, then backfill high bitrates off-peak. |
| **Takedown / Deletion Race Against CDN Cache** | Deleted or illegal post stays viewable via cached CDN URLs. | Media URLs use short-lived signed tokens for private/Story content; hard takedowns broadcast **Surrogate-Key Edge Purges** to all CDNs and return `403/410` from Origin + feed hydration tombstones. |

### Resiliency & Cost-Safety Patterns
- **Adaptive Client QoE & Prefetch Circuit Breaker:** If global CDN egress approaches capacity or a user is on 3G/Low-Data Mode, server-driven config flags instantly disable `N+2` prefetching and cap startup resolution at `480p` without requiring an app store release.
- **Shadow-Load Shedding on Engagement Writes:** During extreme global events (World Cup final), non-critical writes (Story view timestamps, play heartbeats) are sampled or shed at the edge while preserving uploads, feed reads, and likes.
- **Dead-Letter Queues (DLQs) for Poison Media:** Corrupted video containers that crash FFmpeg workers isolate inside sandboxed micro-VMs (Firecracker/gVisor to prevent FFmpeg codec CVEs!) and route to a DLQ after 2 retries with a clean user error notification.

### Observability, Privacy & Security
- **Golden SLIs & Dashboards:**
  - *Playback QoE (North Star):* Video Time-to-First-Frame (`TTFF p50 < 120ms, p95 < 200ms`), **Rebuffer Ratio** (`rebuffer_sec / watch_sec < 0.2%`), Prefetch Hit Rate (`> 85%`), and Wasted Prefetch Byte Ratio (`< 25%`).
  - *Platform Health:* Publish-to-Playable latency (`p95 < 15s`), Home Feed fan-out lag (`< 5s`), CDN Edge Cache Hit Ratio (`> 95%`), and Counter Flink lag (`< 3s`).
  - *Trust & Safety:* Perceptual hash gate latency (`p99 < 50ms`) and **Prevalence of Violating Views** (views served before takedown, target `< 0.03%`).
- **Privacy & Compliance:** Strip EXIF location/camera metadata at upload; enforce **Private Account** ACL checks inside the Feed Hydrator and CDN signed-token issuer (so leaked private photo URLs expire); support GDPR deletion via async tombstoning across Object Storage, MySQL, ANN vector indexes, and CDN purges.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A user follows a normal creator (99,999 followers) who suddenly goes viral and jumps to 500,000 followers in an hour. How does the hybrid fan-out handle the transition cleanly?**
> Maintain hysteresis thresholds (promote to Celebrity pull-tier at `100K`, demote at `80K`). Once promoted, stop pushing new posts to follower inboxes and add the creator's `author_id` to a globally cached `celebrity_set`. During Home Feed assembly, the read service intersects the viewer's `following_list` with `celebrity_set` (a fast in-memory hash/bitset check) so newly minted celebrities immediately participate in Fan-out-on-Read without migrating 500K follower rows synchronously.

**Q2: How do you solve the "Cold-Start Problem" for a brand-new Reel from an unknown creator with 0 followers?**
> Collaborative filtering fails with zero engagement, so we combine **content-based embeddings** (Two-Tower Item Tower encodes raw video frames, audio track ID, OCR, and caption immediately on publish) with an explicit **Exploration Budget** (5–10% of Reels feed slots). Every clean new Reel receives an initial **200–500 impression test batch** targeted to users whose interest vectors match the video's content embedding. If completion rate and rewatch signals beat the cohort baseline, it graduates automatically into wider candidate pools (10K -> 100K -> global viral).

**Q3: What if a user posts a Reel using a copyrighted audio track that is licensed in the US but blocked in Germany?**
> Never bake geo-blocks into static video files. Attach `audio_track_id` to `media_items` and store a compact regional rights table (`audio_rights:{track_id} -> blocked_countries_bitset`) in regional cache. Filter ineligible Reels during **Stage 2 (Retrieval/Filtering)** based on the viewer's GeoIP country—and for direct shared links, return a muted playback manifest or localized "Audio unavailable in your region" overlay.

**Q4: How do you prevent a maliciously crafted MP4 upload from exploiting an FFmpeg memory vulnerability and compromising your transcoding fleet?**
> Treat all user-uploaded binary media as untrusted adversarial input. Run every FFmpeg/libvips transcoding task inside ephemeral, network-isolated **micro-VMs or gVisor sandboxes** with strict cgroup CPU/RAM/time limits, read-only root filesystems, and zero internal VPC credentials (the orchestrator fetches/uploads blobs outside the sandbox).

**Q5: If a user edits a post's caption or deletes a photo, how do you guarantee it disappears from millions of pre-materialized `home_inbox` Redis caches without scanning 1B keys?**
> Never store post bodies or captions inside `home_inbox:{user_id}`—store **only `media_id` pointers**. On delete, mark `status = DELETED` in `media_items` (and invalidate the `media_meta:{media_id}` cache + purge CDN). When any follower loads their Home Feed and hydrates IDs from `home_inbox`, missing/deleted `media_id`s are simply skipped in `O(1)`—lazy tombstone filtering with zero O(N) fan-out delete storms.

**Q6: How do you keep Home Feed & Reels hydration fast when a single feed page needs metadata, author profile, like counts, comment preview, and `viewer_has_liked` for 20 posts?**
> Use **batched, parallel multi-get hydration** with strict per-dependency timeouts (e.g., `40ms`). Batch all 20 `media_id`s into one `user_likes` lookup on the **viewer's single shard** (`WHERE user_id = $me AND media_id IN (...)`), batch `media_meta` + `author_profile` via TAO/Redis `MGET`, and fetch cached rollup counts from `counts:{media_id}` replicas. If non-critical enrichments (like top-comment preview) time out, omit them cleanly rather than failing the feed.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale Headline** | 2B+ MAU, 1B DAU, 100M uploads/day (~605 TB/day), 100B Reels plays/day (~75 Tbps peak CDN egress). |
| **Following Home Feed** | **Hybrid Fan-Out:** Push to active followers' Redis `home_inbox` (`<= 100K` followers) + Pull-merge `celebrity_posts` (`> 100K`) + ML Ranking. |
| **Discovery Reels Feed** | **4-Stage Funnel:** Two-Tower ANN (FAISS/HNSW) -> Bloom seen-filter -> Multi-Task ML Ranker w/ Flink session signals -> Diversity MMR. |
| **Instant Reels Swipe** | Server returns `init + seg_000` prefetch hints; client prefetches first 2–3s of `N+1`/`N+2` + warms hardware decoder (`< 200ms` TTFF). |
| **Media & Stories** | Direct S3 chunked upload -> parallel GOP-chunked HLS/DASH (fast H.264 first, lazy AV1 for viral Reels) -> Origin Shield + Multi-CDN; Stories use Redis/Cassandra 24h TTL + `last_seen_ts` watermark. |
| **Viral Counters** | `user_likes` sharded by `user_id` (`ON CONFLICT DO NOTHING` -> idempotent delta) -> salted Kafka -> Flink 1s rollup -> `media_counter_shards`. |
| **Trust & Safety** | `< 50ms` inline **PDQ / PhotoDNA / TMK** perceptual hash block -> async Vision/OCR/ASR classifiers -> auto-demote in Reels or CDN edge purge. |
| **Core Resilience** | Sandboxed FFmpeg micro-VMs; multi-CDN QoE steering; ranker fallback to cached trending Reels; pointer-only inboxes for `O(1)` lazy deletes. |
