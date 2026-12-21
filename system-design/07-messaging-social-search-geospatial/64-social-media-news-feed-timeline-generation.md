# Design a Social Media News Feed & Timeline Generation System (like X / Twitter / Facebook)

> **Target Context:** Social Graph & Fan-Out (Meta, Goldman Sachs, Google, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Social Media News Feed & Timeline Generation System ingests hundreds of millions of posts per day, tracks a massive directed/undirected social graph, and assembles a fresh, personalized, safety-filtered feed for every active user in under 200 milliseconds. Unlike a static content catalog, a social feed is a **living intersection of every user's unique follow graph, real-time global virality, and deep machine-learning relevance**—meaning no two users ever see the exact same page.

Three core architectural tensions make this system notoriously hard at scale:

1. **Read-Heavy Latency vs. Extreme Fan-Out Asymmetry (The Celebrity Problem):** Feed reads outnumber post writes by roughly **100:1** (500K+ avg read QPS vs. ~5.8K avg write QPS). Pre-computing every follower's feed at write time makes reads blindingly fast—until a celebrity with **100 million followers** posts, turning a single HTTP write into a 100M-write tsunami that melts caches and stalls queues.
2. **Sub-200ms Read Budgets vs. Multi-Stage ML Ranking:** Pure reverse-chronological feeds fail modern engagement and discovery goals, yet scoring millions of candidate posts with deep neural networks takes seconds. The system must progressively narrow billions of posts down to 20 ranked items across strict millisecond stage budgets.
3. **Instant Safety & Privacy Enforcement vs. Massive Denormalized Caching:** When a celebrity deletes a post, an author flips their account to Private, or a user blocks a harasser, that post may already sit inside **50 million cached home timelines**. Mutating 50M Redis lists synchronously is impossible, yet serving a deleted or blocked post even minutes later is a severe trust, privacy, and legal failure.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Post Lifecycle:** Users can publish text/media posts, replies, reposts, and quote-posts, edit posts (within an edit window), and delete posts immediately.
2. **Social Graph Management:** Users can follow/unfollow accounts, set accounts to Private (approved followers only), and **mute or block** other accounts.
3. **Personalized Home Feed Generation:** Serve both an algorithmic **"For You"** feed (blending In-Network followed posts + Out-of-Network discovery) and a chronological **"Following"** feed with seamless infinite scrolling (no duplicates or drift when new posts arrive).
4. **Real-Time Engagement Signals:** Support high-volume likes, reposts, replies, and views that feed back into ranking freshness and display near-real-time counters.
5. **Instant Visibility & Safety Filtering:** Deleted posts, muted/blocked authors, and Trust & Safety takedowns must disappear from all feeds immediately upon action.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **500M+ DAU** (1.5B total registered accounts); **500K avg / 1.5M peak Read QPS**; **5.8K avg / 25K peak Write QPS**. |
| **Latency** | Home Feed read: `< 200ms` p99 (`< 100ms` p50); Post publish: `< 300ms` p99; Regular-author fan-out propagation: `< 5s` p99. |
| **Availability** | **99.99%** for Home Feed reads (favor availability + graceful degradation over hard errors); **99.95%** for post writes and graph mutations. |
| **Consistency Model** | **Eventual consistency (`< 5s`)** for standard feed propagation; **Read-Your-Own-Writes** for an author's own post/edits/likes; **Near-Immediate (`< 1s`) effective consistency** for deletes, blocks, mutes, and privacy flips. |
| **Durability** | **Zero lost published posts** once `201 Created` is returned (replicated across AZs); cached timelines are rebuildable ephemeral state. |
| **Trust & Privacy** | Strict enforcement of Private-account visibility, block/mute boundaries, and policy takedowns with zero leakage through reposts or caches. |

### Out of Scope
- Video transcoding, adaptive bitrate (HLS/DASH) packaging, and raw media upload pipelines (assumed handled by an external Media Service + CDN returning opaque `media_id`s).
- Full-text keyword search indexing and trending-hashtag stream analytics.
- Ad auction bidding, pacing, and advertiser billing backend (our Feed Mixer simply reserves and fills ad slots via an external Ad Server RPC).

---

## 3. Back-of-the-Envelope Estimations

Assume **X / Twitter / Facebook** scale: **500M DAU**, **1.5B total registered accounts**, average **300 followees per user**, and **~500M new posts/day**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Post Write QPS** | 500M posts/day / 86,400s (~4x peak during live events) | **~5.8K avg, ~25K peak QPS** |
| **Home Feed Read QPS** | 500M DAU × ~86 feed loads/scrolls per day / 86,400s | **~500K avg, ~1.5M peak QPS** |
| **Read : Write Ratio** | 500K read QPS / 5.8K write QPS | **~86 : 1 (heavily read-biased)** |
| **Celebrity Fan-Out Math** | 1 post × 100M followers -> 100M writes (10 celebs = 1B writes!) | **1,000+ shard-sec per post** |
| **Post Metadata Storage** | 500M posts/day × 1 KB × 365d × 5 yrs | **~500 GB/day (~912 TB / 5 yr)** |
| **Social Graph Edges** | 1.5B users × 300 avg follows × 32 B/edge (bi-directional) | **~14.4 TB (hot subset ~2 TB)** |
| **Naive Timeline RAM** | 1.5B users × 800 entries × 32 B/entry (ID + author + overhead) | **~38.4 TB Redis RAM** |
| **Pruned Active RAM** | Skip 70% inactive (>14d offline) -> 450M active × 25.6 KB | **~11.5 TB Redis RAM (-70%!)** |

### Architectural Implications
- **Pure Push Collapses Under Celebrity Math:** If a single Redis shard sustains ~100K `ZADD` ops/sec, fanning out **one 100M-follower celebrity tweet** consumes **1,000 full shard-seconds**—and during a World Cup goal when 10 celebrities post in the same minute, **1 billion fan-out writes** overwhelm the entire cluster and cause multi-minute delivery lag. We *must* use a **Hybrid Fan-Out** model (Push for regular users, Pull-on-Read for mega-celebrities).
- **14-Day Activity Pruning Saves ~27 TB of RAM:** Roughly 70% of registered accounts have not opened the app in the last 14 days. Maintaining pre-computed Redis timelines for dormant accounts wastes tens of terabytes of DRAM and billions of wasted fan-out writes daily. Skipping inactive users cuts Redis RAM by **~70%** (~38.4 TB -> ~11.5 TB, easily served by ~180 high-memory Redis nodes).
- **Thin Pointer Timelines Are Non-Negotiable:** Storing full 1 KB hydrated post payloads inside 450M Redis timelines would require **~360 TB of RAM** and make edits/deletes impossible. Instead, Redis timelines store only compact **24–32 byte pointers** (`post_id`, `author_id`, `flags`), deferring content hydration and safety filtering to read time.

---

## 4. Core Entities & Data Model

Feed generation spans four distinct access patterns—point lookups by ID, reverse-chronological user scans, low-latency graph traversals, and bounded in-memory timelines—so no single database fits all workloads.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Canonical Posts & User Timelines** | **Sharded Cassandra / ScyllaDB** (or **MyRocks / Vitess MySQL**) | Horizontal write scalability (25K+ peak QPS), predictable O(1) point reads for hydration (`post_id`), and fast clustered range scans `(author_id, post_id DESC)` for celebrity pulls and profile pages. |
| **Social Graph (Follows, Blocks, Mutes)** | **TAO-Style Write-Through Graph Cache** over **Sharded MySQL** | Graph reads outnumber writes 500:1 (`get_following`, `get_blocks`, `is_following`). TAO caches both positive association lists and negative lookups at `< 2ms` p99. |
| **Pre-Computed Home Timelines** | **Redis Cluster** (Sorted Sets / Fixed Ring Buffers) | Sub-millisecond reads for 500K–1.5M QPS; holds the ~11.5 TB active-user working set of thin `(post_id, author_id, flags)` pointers capped at 800 entries/user. |
| **Out-of-Network Index & Feature Store** | **ANN Vector Index (Faiss/ScaNN)** + **Online Feature Store (Redis/RocksDB)** | Sub-20ms embedding retrieval for interest-based discovery and batched user/author/post ML feature lookup for ranking. |
| **Media Blobs** | **Object Store (S3/GCS) + Global CDN** | Offloads multi-terabyte daily image/video bytes from core API servers. |

### Concrete Schema Outline

Every post receives a **64-bit Snowflake ID** (`41 bits timestamp_ms | 10 bits machine_id | 12 bits sequence`), making `post_id` globally unique, roughly time-ordered, and ideal as both a sort key and a drift-free pagination cursor.

```sql
-- 1. Canonical Post Store (Cassandra/Vitess, Partition Key: post_id)
CREATE TABLE posts_by_id (
  post_id          BIGINT      PRIMARY KEY, -- 64-bit Snowflake ID
  author_id        BIGINT      NOT NULL,
  body_text        TEXT,
  media_ids        LIST<TEXT>,
  repost_of_id     BIGINT,                  -- Non-null if pure repost
  quote_of_id      BIGINT,                  -- Non-null if quote-post
  reply_to_id      BIGINT,
  visibility       SMALLINT    NOT NULL,    -- 0=PUBLIC, 1=FOLLOWERS_ONLY
  edit_version     SMALLINT    DEFAULT 0,
  is_deleted       BOOLEAN     DEFAULT FALSE, -- Tombstone flag!
  created_at       TIMESTAMP   NOT NULL
);

-- 2. Author Timeline Index (Cassandra, Partition: author_id, Cluster: post_id DESC)
-- Used for Profile Pages AND Pull-on-Read for Mega-Celebrities!
CREATE TABLE user_timeline (
  author_id        BIGINT,
  post_id          BIGINT,
  repost_of_id     BIGINT,
  PRIMARY KEY ((author_id), post_id)
) WITH CLUSTERING ORDER BY (post_id DESC);

-- 3. TAO-Style Social Graph Associations (Sharded MySQL by id1)
-- Supports FORWARD (id1 follows/blocks/mutes id2) & INVERSE (followers of id2)
CREATE TABLE graph_associations (
  id1              BIGINT      NOT NULL,    -- Shard Key (source user)
  atype            SMALLINT    NOT NULL,    -- 1=FOLLOWS, 2=FOLLOWED_BY, 3=BLOCKS, 4=MUTES
  id2              BIGINT      NOT NULL,    -- Target user
  created_at       BIGINT      NOT NULL,
  metadata         VARBINARY(64),           -- e.g., is_celebrity_hint, affinity_tier
  PRIMARY KEY (id1, atype, id2),
  INDEX idx_id1_type_time (id1, atype, created_at DESC)
);

-- 4. User Activity & Celebrity Metadata (Sharded KV / Redis Hash)
-- key: user_meta:{user_id} -> {follower_count, is_celebrity, is_private, last_active_ts}
```

**Redis Home Timeline Entry Format (Thin Pointers Only):**
```text
Key:    tl:home:{user_id}          (Redis ZSET, capped at 800 entries)
Score:  timestamp_ms               (or Snowflake post_id)
Member: "{post_id}:{author_id}:{flags}"   (~24 bytes compact binary)
```
> **Why embed `author_id` inside the Redis member?** Including `author_id` alongside `post_id` lets the Feed Mixer drop posts from **muted or blocked authors** *before* paying the RPC cost of Post Hydration or ML Feature lookup!

---

## 5. API & System Interface Contract

All external endpoints authenticate via `Authorization: Bearer <JWT>` (extracting `viewer_id`). Mutating endpoints require an `Idempotency-Key` header (24h dedup window in Redis) so flaky mobile retries never publish duplicate posts.

### 1. Publish a Post
```http
POST /v1/posts
Idempotency-Key: post_u8812_9d4e21a
```
**Request:**
```json
{
  "text": "Excited to launch our new distributed graph engine today!",
  "media_ids": ["med_9912a"],
  "quote_of_id": null,
  "reply_to_id": null,
  "visibility": "PUBLIC"
}
```
**Response (`201 Created`):**
```json
{
  "post_id": "1870429182736451584",
  "author_id": "8812",
  "created_at": "2026-12-21T17:00:00Z",
  "edit_version": 0
}
```

### 2. Fetch Personalized Home Feed (Cursor-Based Pagination)
```http
GET /v1/feed/home?mode=FOR_YOU&limit=20&cursor=eyJzZXNzIjoiOTFhYiIsIm9mZiI6MjB9
```
**Response (`200 OK`, `< 200ms` p99):**
```json
{
  "items": [
    {
      "post_id": "1870429182736451584",
      "author": { "id": "8812", "handle": "@eng_lead", "verified": true },
      "text": "Excited to launch our new distributed graph engine today!",
      "counts": { "likes": 4210, "reposts": 612, "replies": 148 },
      "viewer_state": { "liked": false, "reposted": false },
      "source": "IN_NETWORK",
      "edit_version": 0
    }
  ],
  "next_cursor": "eyJzZXNzIjoiOTFhYiIsIm9mZiI6NDB9",
  "has_more": true
}
```
*(For `mode=FOLLOWING`, `cursor` encodes `last_post_id` for pure Snowflake keyset pagination; for `mode=FOR_YOU`, `cursor` encodes `(session_id, offset)` pointing to a short-lived ranked snapshot so infinite scroll never drifts or duplicates.)*

### 3. Delete or Edit a Post
```http
DELETE /v1/posts/{post_id}
PATCH  /v1/posts/{post_id}   # {"text": "Updated post text...", "expected_version": 0}
```
*Returns `200 OK` after writing the canonical tombstone (`is_deleted = true`) or incremented `edit_version` into `posts_by_id` and updating the write-through Post Cache.*

### 4. Social Graph Mutation (Follow / Unfollow / Mute / Block)
```http
PUT /v1/graph/relationships/{target_user_id}
```
**Request:**
```json
{
  "action": "BLOCK",
  "remove_follow_edges": true
}
```
*Writes synchronously through TAO to Sharded MySQL, immediately updating `viewer`'s cached `blocked_ids` set so the target vanishes on the very next feed refresh.*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture decouples the **Asynchronous Write & Hybrid Fan-Out Plane** from the **Multi-Stage Read & ML Ranking Plane**, anchored by a shared **TAO Social Graph** and **Canonical Post Store**.

```text
                       +----------------------------+
                       |   Edge / API Gateway       |
                       | (Auth, Rate Limit, GeoDNS) |
                       +-----+----------------+-----+
                             |                |
                (Write Path) |                | (Read Path: 500K-1.5M QPS)
                             v                v
                   +---------+--------+   +---+--------------------+
                   |   Post Service   |   |  Home Feed Mixer       |
                   | (Snowflake ID,   |   |  (Orchestrator &       |
                   |  Media, Tombst.) |   |   Session Pagination)  |
                   +---+----------+---+   +-+----------+---------+-+
                       |          |         |          |         |
       +---------------+          |         | (1) Cand |         | (2) Hydrate
       v                          v         v          v         v
+------+-----------+    +---------+---+ +---+------+ +-+-------+ +----------+
| Post Store +     |    | Kafka Bus:  | | In-Net:  | | OON:    | | Post     |
| Write-Thru Cache |    | post.events | | Redis    | | Vector  | | Hydrator |
| (posts_by_id &   |    +------+------+ | Home TL  | | ANN /   | | & Safety |
|  user_timeline)  |           |        | + Celeb  | | SimClus | | Tombst.  |
+------------------+           |        |   Pull   | +---------+ | Filter   |
                               v        +----+-----+             +----+-----+
                    +----------+---------+   ^                        |
                    | Hybrid Fan-Out     |   | (Push if Regular       |
                    | Workers            |---+  & Follower Active     |
                    | (Skip Celebs &     |      in Last 14 Days)      |
                    |  >14d Inactive)    |                            v
                    +----------+---------+             +--------------+-----+
                               |                       | Feature Store +    |
                               v                       | Heavy ML Ranker    |
                    +----------+---------+             | (GPU Multi-Task)   |
                    | TAO Graph Cache +  |             +--------------+-----+
                    | Sharded Graph MySQL|<---------------------------+
                    | (Follow/Mute/Block)|                            |
                    +--------------------+             +--------------+-----+
                                                       | Post-Ranker Mixer  |
                                                       | (Diversity, Dedup, |
                                                       |  Visibility, Ads)  |
                                                       +--------------------+
```

### Write Path Walkthrough (Publishing a Post)
1. **Validate & Persist:** The client sends `POST /v1/posts` with an `Idempotency-Key`. The **Post Service** generates a 64-bit Snowflake `post_id`, writes the canonical post to `posts_by_id` and `user_timeline` (updating the write-through Post Cache), and synchronously prepends the pointer to the **author's own** Redis timeline (guaranteeing Read-Your-Own-Writes).
2. **Event Emission:** Post Service emits `post.created` (`post_id`, `author_id`, `follower_count`, `is_celebrity`, `visibility`) to Kafka (`post.events`) and immediately returns `201 Created` (`< 300ms` p99).
3. **Hybrid Fan-Out Routing:**
   - **Regular User (`follower_count < threshold`):** **Hybrid Fan-Out Workers** read the author's follower list from **TAO Graph Cache**, filter out followers whose `last_active_ts` is older than **14 days**, and pipeline `ZADD` of `{post_id}:{author_id}:{flags}` into active followers' Redis Home Timelines (trimming each list to 800 entries).
   - **Mega-Celebrity (`follower_count >= threshold`):** Workers **skip fan-out-on-write completely**! The post is already indexed in `user_timeline` (and cached in a replicated Celebrity Post Cache) for on-the-fly merge at read time.
4. **Out-of-Network Indexing:** In parallel, an async stream consumer embeds the post and updates the **Out-of-Network ANN / SimClusters Index** if the post is `PUBLIC`.

### Read Path Walkthrough (Serving a Home Feed Request)
1. **Candidate Sourcing (Parallel, ~25ms budget):** The **Home Feed Mixer** fans out three parallel requests:
   - *In-Network Regular:* Fetch recent pointers from the viewer's Redis Home Timeline (`tl:home:{viewer_id}`).
   - *In-Network Celebrities:* Fetch the viewer's followed mega-celebrities from TAO (`following_celebrities`, typically `< 50` IDs) and pull their recent `post_id`s from replicated Celebrity Timeline Caches.
   - *Out-of-Network Discovery (For You mode):* Query the **OON Candidate Service** (SimClusters / Two-Tower ANN + viral posts liked by followees) for ~750 discovery candidates.
2. **Pre-Hydration Graph Filter:** Drop any candidate whose `author_id` is in the viewer's `blocked_ids` or `muted_ids` (fetched from TAO) or already in the viewer's `seen_posts` filter.
3. **Hydration & Tombstone Enforcement (~30ms budget):** The **Post Hydrator** batch-fetches canonical post objects from Post Cache/DB. Any tombstoned (`is_deleted = true`), policy-removed, or unauthorized Private-account post is **dropped immediately**.
4. **Feature Enrichment & Heavy ML Ranking (~80ms budget):** Enrich the surviving ~300–500 candidates from the **Online Feature Store** and score them in one batched GPU RPC to the **Heavy ML Ranker**.
5. **Post-Ranking Heuristics & Ad Mixing (~20ms budget):** Apply author-fatigue caps, conversation folding, final visibility filters, and **Ad-Mixer** slot insertion. Cache the top ~200 ordered `post_id`s in a 10-minute **Feed Session Cache**, and return the first 20 hydrated items + opaque `next_cursor`.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles steady traffic cleanly, but five extreme scale challenges make or break a real-world social feed. Let's engineer each one rigorously.

---

### Deep Dive 1: The Hybrid Fan-Out Engine (Push vs. Pull, Celebrity Threshold & 14-Day Pruning)

#### The Bottleneck & Failure Scenario
Follower counts follow an extreme power-law distribution: 99.9% of users have `< 5,000` followers, while the top 0.01% (celebrities, politicians, sports leagues) have **10M to 100M+ followers**. Pushing a single 100M-follower post writes **100M Redis entries**, saturating network NICs and backing up Kafka fan-out lag by 10+ minutes for *everyone*. Conversely, pulling from 1,000 followees at read time across 1.5M peak QPS generates **1.5 Billion backend lookups/sec**, blowing past our 200ms SLA. On top of that, pushing to all 1.5B registered users burns **~38.4 TB of Redis RAM**, 70% of which belongs to dormant accounts who won't open the app this month.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Fan-Out-on-Write (Push)** | Blazing fast `< 20ms` reads (single Redis lookup). | 100M-follower celebrity posts cause catastrophic write storms & queue lag; massive wasted writes to inactive users. | Small networks with hard friend caps (e.g., Facebook Friends <= 5,000). |
| **B. Pure Fan-Out-on-Read (Pull)** | Zero write amplification; zero wasted RAM for inactive users. | Reads fan out to 300–2,000 followees per request; impossible to meet `< 200ms` p99 at 1.5M QPS without extreme DB spend. | Niche forums or ultra-low-read feeds. |
| **C. Hybrid Fan-Out + Dynamic Celebrity Threshold + 14-Day Activity Gate** | Bounds worst-case write fan-out to `< 50K–100K` writes/post; caps read-time celebrity merges to `< 50` hot cached keys; cuts Redis RAM by **70%**. | Adds merge logic on read path and cold-start backfill for returning dormant users. | **Chosen Approach** (X / Twitter, Instagram, Threads). |

#### Concrete Mechanics
1. **Dynamic Celebrity Classification (Not Just Follower Count):** Flag an account as `is_celebrity = true` when `follower_count >= 50,000` (with hysteresis: promote at 50K, demote only below 40K to prevent flapping) **OR** when an account's active fan-out rate (`active_followers * posts_per_hour`) exceeds a cost budget.
2. **14-Day Active-User Pruning (-70% Redis RAM & Fan-Out CPU):** Maintain a lightweight sharded **Activity Store** (updated asynchronously on login/feed load via a sampled Kafka stream, never blocking reads). When Fan-Out Workers iterate a regular author's followers from TAO, they batch-check `last_active_ts >= NOW() - 14d` (via compact Redis bitmaps or follower-list partitioning into `active_followers` vs. `inactive_followers`). Inactive followers are skipped completely—cutting Redis RAM from **~38.4 TB down to ~11.5 TB** and cutting write bandwidth by 70%!
3. **Returning Inactive User Backfill:** When a user who has been offline for 30 days logs back in, their `tl:home:{user_id}` key misses in Redis. The Feed Mixer immediately invokes a **Cold-Start Backfill** path: pull the last 24–72h of posts from their top-50 highest-affinity followees + Out-of-Network trending candidates to render page 1 in `< 200ms`, while asynchronously rebuilding their Redis Home Timeline in the background.

```text
WRITE PATH: Post(author=A, post_id=P)
                  |
        +---------+---------+
        | follower_count    |
        |   >= 50,000 ?     |
        +----+---------+----+
         YES |         | NO (Regular Author)
             v         v
   [Skip Push!]    [Fetch Followers from TAO]
   [Write only to       |
    user_timeline       v
    & Celeb Cache] [Check Activity Bitmap: active <= 14d?]
                        |
              +---------+---------+
          NO (70%)            YES (30%)
              v                   v
        [Skip Write!]     [Pipeline ZADD P into
        (-70% RAM/CPU)     tl:home:{follower_id}]

READ PATH: Viewer V opens Home Feed
   +--------------------------+      +----------------------------+
   | 1. Redis tl:home:{V}     |      | 2. TAO: following_celebs(V)|
   |    (Pre-pushed Regulars) |      |    -> Pull Celeb Caches    |
   +------------+-------------+      +-------------+--------------+
                |                                  |
                +----------------+-----------------+
                                 v
                  [In-Memory Merge & Deduplicate]
```

---

### Deep Dive 2: Multi-Stage Algorithmic Ranking Funnel

#### The Bottleneck & Failure Scenario
In "For You" mode, a user should discover breaking news and high-signal creators they don't even follow yet, while still seeing the most engaging posts from close friends. There are **500 million new posts every day**. Running a heavy deep neural network (500+ features, multi-task transformers) over even 50,000 posts per request would require millions of GPUs and take 10+ seconds—blowing our **150ms–200ms total read budget** by 50x.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Reverse-Chronological Only** | `< 20ms` latency; deterministic; zero GPU cost. | Low discovery; noisy high-frequency posters drown out close friends; misses Out-of-Network viral content. | Optional "Following" tab only. |
| **B. Single-Stage Heavy ML Over Large Pool** | Highest theoretical accuracy. | Impossible latency (`> 5s`) and prohibitive GPU cost at 1.5M QPS. | Offline batch training only. |
| **C. Multi-Stage Ranking Funnel (Sourcing -> Light Filter -> Hydration/Features -> Heavy ML -> Mixer)** | Keeps GPU inference bounded to ~300–500 items (`< 80ms`); blends In-Network + Out-of-Network cleanly; gracefully degradable per stage. | Complex multi-service pipeline; requires online/offline feature parity to avoid training-serving skew. | **Chosen Approach** (Meta Feed, X For You, TikTok). |

#### Concrete Mechanics
Every feed read executes a strict, latency-budgeted **5-Stage Funnel** that shrinks 500M daily posts down to 20 ranked items in `< 160ms`:

```text
  [500M Daily Posts Across Platform]
                  |
  Stage 1: Candidate Sourcing (Parallel, Budget: 25ms)     --> ~1,500 IDs
     |-- In-Network (~750): Redis tl:home + Celebrity Pull
     |-- Out-of-Network (~750): Two-Tower ANN Embeddings +
     |    SimClusters + GraphJet (liked by followees)
                  |
  Stage 2: Pre-Filter & Light Ranker (Budget: 15ms)        --> ~400 IDs
     |-- Drop blocked/muted authors, seen posts, expired posts
     |-- Lightweight dot-product / logistic model trims 1,500 -> 400
                  |
  Stage 3: Batch Hydration & Feature Store (Budget: 30ms)  --> ~350 Posts
     |-- Batch read canonical posts + DROP tombstoned/private posts
     |-- Fetch User, Author, Post & Cross-Interaction features
                  |
  Stage 4: Heavy Multi-Task ML Ranker (GPU, Budget: 70ms)  --> Scored 350
     |-- Single batched GPU inference predicts probabilities:
     |    Score = w1*P(like) + w2*P(reply) + w3*P(repost)
     |          + w4*P(dwell>10s) - w5*P(not_interested) - w6*P(report)
                  |
  Stage 5: Post-Ranking Heuristics & Mixer (Budget: 20ms)  --> Top 20 Served
     |-- Author Fatigue (max 2 posts per author per page; decay score)
     |-- Content Diversity (balance text/video, In-Net vs OON 50/50)
     |-- Visibility Filtering (NSFW / Trust & Safety policy labels)
     |-- Conversation Folding (group reply threads) + Ad-Mixer Slots
```

**Why Positive + Negative Multi-Task Scoring Matters:** Optimizing solely for clicks or replies rewards rage-bait. Including explicit negative heads (`-w5 * P(not_interested) - w6 * P(report) - w7 * P(block_author)`) aligned with Trust & Safety labels prevents toxic engagement loops while keeping the ranking model modular—product teams can tune weights `w1..w7` via A/B tests without retraining the underlying neural network.

---

### Deep Dive 3: Social Graph & Post Storage (TAO Cache + Drift-Free Cursor Pagination)

#### The Bottleneck & Failure Scenario
Two subtle storage problems wreck feed reliability under real traffic:
1. **Social Graph Read Amplification:** Every feed request needs `following_celebrities`, `blocked_ids`, `muted_ids`, and `is_following` privacy checks—easily generating **5M–10M graph lookups/sec** with extreme hot-key skew on popular accounts. Querying sharded MySQL directly or relying on a monolithic graph DB falls over instantly.
2. **Pagination Drift & Duplicates:** Classic SQL `OFFSET 20 LIMIT 20` fails catastrophically on live feeds: if 5 new posts arrive while the user reads page 1, `OFFSET 20` returns 5 **duplicate posts** the user just saw! Even worse, in an algorithmic "For You" feed, rankings shift every second as posts accrue likes—so re-running the ML ranker on page 2 causes posts to jump pages, duplicate, or vanish.

#### Trade-Off Matrix (Social Graph & Pagination)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Native Graph DB (Neo4j / Neptune) + `OFFSET`** | Expressive Cypher traversals. | Hard to shard horizontally to 10M+ QPS; `OFFSET` produces duplicates & O(N) scans. | Internal enterprise analytics (<10K QPS). |
| **B. Pure Look-Aside Redis + Timestamp Cursor** | Simple key-value caching. | Cache stampedes on miss; raw millisecond timestamps collide across concurrent posts; breaks on ML re-ranking. | Simple chronological blogs. |
| **C. TAO Two-Tier Write-Through Graph Cache + Dual Cursor Strategy (Snowflake Keyset + Session Snapshot)** | Absorbs 10M+ QPS with `< 2ms` p99; leader tier prevents DB thundering herds; **zero duplicates/drift** for both Chronological & ML feeds. | Requires leader/follower cache topology and short-lived session storage (~10 min TTL). | **Chosen Approach** (Meta TAO + Modern Feeds). |

#### Concrete Mechanics
1. **TAO-Style Two-Tier Write-Through Graph Cache:**
   - **Data Model:** Every graph edge is an Association `(id1, atype, id2, time, data)` sharded by `id1` across MySQL shards.
   - **Two-Tier Cache Topology:** Stateless web/feed servers query local **Follower Cache** tiers (`< 1ms` hit). On cache miss or write, Followers route through a single **Leader Cache** per shard before hitting MySQL. The Leader serializes mutations, writes synchronously to MySQL, updates its own cache, and broadcasts async **invalidation/refill messages** to Followers—preventing thundering herds and ensuring consistent ordering of edge updates (e.g., rapid Follow -> Unfollow).
   - **Negative Caching:** TAO explicitly caches *absence* of an edge (`blocks(viewer, author) = EMPTY`) so high-QPS safety checks never fall through to MySQL.
2. **Dual Drift-Free Cursor Pagination:**
   - **Chronological `Following` Feed (Snowflake Keyset Cursor):** Encode `cursor = base64(last_post_id)`. Page 2 queries strictly `post_id < last_post_id`. Because Snowflake IDs are strictly monotonic and unique, **100 new posts arriving at the top never shift, duplicate, or skip items below the cursor**.
   - **Algorithmic `For You` Feed (Pinned Session Snapshot + Seen Filter):** On page 1 (`cursor == null`), the Heavy ML Ranker scores ~350 candidates and writes the top **200 ranked `post_id`s** into a lightweight **Feed Session Cache** (Redis, ~2 KB, TTL 10 min) keyed by `session_id`. Page 2 passes `cursor = base64(session_id, offset=20)`: the Feed Mixer reads slice `[20..39]` from the frozen session, **re-runs Hydration & Tombstone/Block Filtering** (so fresh deletes still disappear!), and returns zero duplicates. When the user pulls-to-refresh (new session), a compact **Seen-Post Bloom Filter / Ring Buffer** (last ~2,000 impressed `post_id`s per user over 48h) prevents re-showing posts they already scrolled past.

---

### Deep Dive 4: Real-Time Deletion, Edit, Mute & Block Propagation

#### The Bottleneck & Failure Scenario
A celebrity with 50M followers accidentally posts sensitive PII and hits **Delete** 10 seconds later. Or a user **Blocks** an abusive account whose posts and reposts are sitting across cached timelines and session snapshots. If our timelines stored denormalized JSON blobs, deleting that single post would require locating and mutating **50 million Redis keys**—a storm taking minutes to hours during which millions of users screenshot the deleted post or continue seeing their harasser.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Eager Fan-Out Delete (Scrub All 50M Redis Keys)** | Keeps Redis timelines 100% clean. | Same catastrophic write storm as celebrity push; takes minutes/hours; misses in-flight session caches. | Never at 10M+ follower scale. |
| **B. Passive TTL Expiration Only** | Zero delete overhead. | Deleted/blocked content stays visible until TTL expires (unacceptable privacy/legal violation). | Non-sensitive recommendations only. |
| **C. Thin ID-Only Timelines + Hydration-Time Tombstone & Graph Filtering + Lazy Scrub** | **Instant (`< 1s`) global disappearance** across 50M+ timelines with **O(1) write cost**; edits propagate instantly; handles reposts & private-account flips cleanly. | Small wasted slots in Redis (over-fetch ~10% buffer before hydration) until FIFO ring eviction cleans them. | **Chosen Approach** (Industry Gold Standard). |

#### Concrete Mechanics
Because Redis Home Timelines and Feed Session Caches store **thin pointers `(post_id, author_id, flags)`** and *never* rendered content, truth lives in exactly two places: the **Post Cache/Store** and **TAO Graph Cache**.

```text
Action: Author deletes Post P   OR   Viewer V blocks Author B
            |                                   |
            v                                   v
  [Update 1 Row: posts_by_id]        [Write-Thru TAO Graph Cache]
  [is_deleted = TRUE, inv. cache]    [Add B to V's blocked_ids]
            |                                   |
     (Zero mutations to 50M                     |
      Redis Home Timelines!)                    |
            |                                   |
            +-----------------+-----------------+
                              |
                              v
  Viewer V loads/scrolls Feed (50ms later):
    1. Fetch 25 thin pointers (over-fetch buffer) from Redis / Session
    2. Pre-Filter: Drop any pointer where author_id in V.blocked/muted
    3. Batch Hydrate surviving post_ids from Post Cache:
         - post.is_deleted == TRUE?          --> DROP IMMEDIATELY
         - repost_of_id / quote_of_id deleted
           or original author blocked?       --> DROP / TOMBSTONE EMBED
         - author.is_private AND
           !TAO.is_following(V, author)?     --> DROP IMMEDIATELY
         - post.edit_version updated?        --> SERVE LATEST TEXT
    4. Return clean Top 20 items to client!
```

- **Why Over-Fetching Matters:** If a page requires 20 posts, the Mixer hydrates ~25–30 candidate pointers so that even if 3–5 entries are dropped as tombstones or muted authors, the client still receives a full 20-item page in a single round-trip.
- **Edit Propagation:** An edit updates the single canonical row in `posts_by_id` (`body_text`, `edit_version++`) and updates `post:{post_id}` in the write-through Post Cache. All 50M readers see the edited post immediately on their next hydration without touching a single Redis timeline.
- **Lazy Async Cleanup:** For regular authors (`< 50K` followers) or Trust & Safety mass-takedowns, a low-priority background job can optionally issue `ZREM` from active timelines, while natural FIFO cap enforcement (`ZREMRANGEBYRANK 0 -801`) continuously flushes old dead IDs automatically.

---

### Deep Dive 5: Hot Keys, Celebrity Read Storms & Engagement Counter Scaling

#### The Bottleneck & Failure Scenario
Even with Hybrid Fan-Out eliminating celebrity *write* storms, mega-celebrities create brutal **read and engagement hot keys**:
1. **Read Hot Key:** One minute after a 100M-follower celebrity posts, **5 million users** simultaneously open the app and pull that celebrity's `user_timeline` and hydrate that exact `post_id`—hammering a single Redis shard with 500K+ QPS on one key until its CPU hits 100%.
2. **Write Hot Key (Engagement Storm):** Simultaneously, **50,000 users/sec** tap "Like" on that exact `post_id`. Running `UPDATE posts SET like_count = like_count + 1` in SQL causes catastrophic row-lock contention, and even a single Redis `INCR` key saturates its shard.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Redis Shard + Direct DB `UPDATE`** | Strongly consistent counts. | Instant CPU meltdown & lock contention on viral posts. | Low-traffic apps (<1K QPS). |
| **B. Replicated L1/L2 Read Caches + Streaming Micro-Batched Counters** | Handles 1M+ QPS on a single viral post; zero DB row locks; preserves Read-Your-Own-Writes for the viewer's own Like. | Displayed public counters are eventually consistent by ~1–2 seconds (completely acceptable UX). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Defeating Viral Read Hot Keys (Two-Layer Fan-Out on Cache):**
   - **Key Replication in Redis:** For flagged celebrity accounts and viral posts (detected via heavy-hitter Count-Min Sketch), replicate the cached object across `K` Redis keys (`post:{id}:r0 .. r15` and `celeb_tl:{author_id}:r0 .. r15`) mapped to different shards; readers pick a random replica `rand(0, K-1)`.
   - **In-Process L1 Micro-Cache:** Hydration and Feed Mixer servers keep a small in-memory LRU cache (TTL **2–5 seconds**) for ultra-hot posts and celebrity timelines. Because 5,000 feed servers absorb 99% of repeated reads inside local RAM, Redis traffic drops by 100x.
2. **Defeating Engagement Write Storms (Buffered Streaming Rollup):**
   - When Viewer V clicks Like on Post P: (a) write the edge `(V, LIKES, P)` asynchronously/write-through to TAO so V immediately sees `viewer_state.liked = true` (Read-Your-Own-Writes), and (b) emit a `post.liked` event to Kafka partitioned by `(post_id, salt_0..N)` for viral posts.
   - **Flink / Counter Aggregator** rolls up counts over 1-second tumbling windows and flushes a single batched delta (`like_count += 4,812`) to the Counter Store / Post Cache—turning 50,000 random writes/sec into **1 write/sec per viral post**.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Heavy ML Ranker / GPU Cluster Outage** | Home Feed reads time out (`504`) globally; 100% outage. | **Graceful Degradation Ladder:** Circuit breaker trips at `> 80ms` timeout or `> 5%` error rate -> automatically fall back to **Light Ranker** (CPU-only) -> if that fails, fall back to **Reverse-Chronological Redis Home Timeline**. Users still get a fresh feed in `< 60ms`! |
| **Redis Home Timeline Shard Failure** | 1/N of active users see empty feeds. | Each Redis shard runs Multi-AZ primary + read replicas (automatic failover `< 15s`). If an entire shard loses RAM (cold restart), Feed Mixer detects cache miss and seamlessly triggers **On-the-Fly Pull Backfill** from top-50 followees in Cassandra + OON candidates, rate-limited per user. |
| **Kafka Fan-Out Lag Spike (Breaking News)** | Regular posts take minutes to appear in followers' feeds. | **Priority Lanes & Auto-Demotion:** Separate Kafka topics by author tier (`< 5K`, `5K–50K`). If lag exceeds 10s, dynamically lower the celebrity threshold (e.g., `50K -> 10K`) to shed push load onto pull-on-read until lag recovers. |
| **TAO Graph Cache Cold Miss / Stampede** | Sudden burst of queries crashes backing Sharded MySQL. | **Request Coalescing (Singleflight)** at TAO Leader tier collapses 10,000 concurrent misses for the same `author_id` into **1 SQL query**; serve stale-while-revalidate on DB timeout for non-safety edges (never bypass block/delete safety checks!). |
| **Out-of-Network Vector Index Degradation** | Discovery candidates time out, delaying entire feed response. | Strict **25ms hedged timeout** on OON RPC; if OON times out, Feed Mixer proceeds immediately with **100% In-Network candidates**—zero user-visible failure. |

### Resiliency & Safety Guardrails
- **Strict Per-Stage Latency Budgets:** Every Feed Mixer request carries a propagating gRPC deadline (`180ms` total): Candidate Sourcing (`25ms`) -> Light Filter (`15ms`) -> Hydration & Features (`30ms`) -> Heavy ML (`70ms`) -> Mixer (`20ms`) + `20ms` network overhead. Slow non-critical stages (OON, Ads, Heavy ML) abort cleanly and degrade rather than blowing the global budget.
- **Load Shedding by Request Priority:** Under extreme regional traffic spikes (e.g., New Year's Eve), shed expensive background prefetches and OON expansion first, preserving Tier-0 live page-1 feed loads and post writes.
- **Safety Fail-Closed Rule:** While ranking and OON *fail open* (degrade to simpler feeds), **Visibility, Delete Tombstone, and Block filters must fail closed**—if a candidate's privacy/tombstone status cannot be verified, drop that candidate rather than risking a privacy leak.

### Observability & Day-2 Operations
- **Golden SLIs & Alerts:**
  - *Feed Health:* Home Feed `p50`/`p99` latency, **Empty-Feed Rate** (P0 alert if `> 0.1%`), **ML Fallback Rate** (% served by Light/Chrono fallback), and Duplicate-Post Impression Rate (`< 0.5%`).
  - *Write/Fan-Out Health:* Post publish `p99`, Fan-out E2E delivery lag (`p99 < 5s`), Redis memory utilization & eviction rate, and Celebrity Pull hot-key QPS skew.
  - *Trust & Safety (P0 Page):* **Tombstone Leak Count** (deleted or blocked `post_id` returned in API response — must be strictly `0` via synthetic canary probes).
- **Distributed Tracing & Feed Debugger:** Attach a `feed_trace_id` to every feed response (for internal/sampled debug traffic) logging which candidates entered at Stage 1, why specific posts were filtered (tombstone, block, author fatigue), and exact ML sub-scores—indispensable for debugging *"Why did User X see (or not see) Post Y?"*

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What if a regular user with 1,000 followers posts something that goes viral and they gain 500,000 followers in two hours—how do you prevent a fan-out melt?**
> We track live `follower_count` increments in TAO/Metadata and apply **dynamic hysteresis promotion**: the moment an account crosses the 50K threshold, `is_celebrity` flips to `true` for all future posts. For any fan-out job *already in flight*, Fan-Out Workers enforce a **per-post fan-out cap** (e.g., max 50K writes): if a mid-flight job exceeds the budget, it aborts pushing, marks the author as a celebrity in cache, and lets remaining followers pick up the post via Pull-on-Read.

**Q2: Since fan-out is asynchronous, how do you guarantee a user immediately sees their own new post when they refresh their feed 100ms after publishing?**
> Two complementary guarantees deliver **Read-Your-Own-Writes**: (1) the Post Service synchronously prepends the new `post_id` into the **author's own** Redis Home Timeline (a single `< 2ms` local write) before returning `201 Created`, and (2) the Feed Mixer always merges the viewer's own recent posts from `user_timeline` (last 5 minutes) alongside the client's optimistic UI insert.

**Q3: How do you stop a user who refreshes their "For You" feed 5 times in 2 minutes from seeing the exact same top 20 ML-ranked posts every time?**
> We maintain a compact **Seen-Post Store** per active user (e.g., a rolling 48-hour Redis Bloom Filter or ring buffer of the last ~2,000 impressed `post_id`s, updated via client viewport-impression telemetry). On every new feed session, Stage 2 filters out already-seen `post_id`s (or applies a strong **impression-decay penalty** in Stage 5) so pull-to-refresh always surfaces fresh unseen content while keeping unread high-value posts eligible if the user closed the app before scrolling to them.

**Q4: What happens to Reposts and Quote-Posts when the *original* author deletes the post or blocks the viewer?**
> During Stage 3 (**Batch Hydration**), the Post Hydrator inspects `repost_of_id` and `quote_of_id` and batch-fetches the referenced inner post in the same round-trip (single hop). If the inner post is tombstoned, private to non-followers, or authored by someone the viewer blocked (or who blocked the viewer): for a **pure repost**, we drop the entire feed card cleanly; for a **quote-post**, we retain the outer commentary card and replace the inner embed with a tombstoned placeholder (`"This post is unavailable"`).

**Q5: How do you deploy this system globally across US, EU, and APAC while maintaining `< 200ms` p99 latency?**
> Run an **Active-Active Multi-Region** architecture where every user is assigned a **Home Region** closest to them, and every region hosts its own local Redis Home Timelines, local TAO Follower Caches, local Post Read Replicas, and local GPU ML Rankers. When a user in Tokyo publishes a post, the write commits locally, replicates asynchronously across regions via Kafka MirrorMaker / Cassandra multi-DC replication, and **each region's local Fan-Out Workers** fan out only to active followers homed in *that* region—avoiding slow cross-ocean Redis writes while serving all reads locally in `< 200ms`.

**Q6: How does a 14-day inactive pruning threshold handle a user who only logs in every 16 days—won't their feed feel slow every time they return?**
> Two refinements prevent sluggishness: first, we can tune the activity cutoff adaptively by user cohort (e.g., 14 days for zero-engagement accounts, 21–30 days for periodic readers) and trigger **proactive pre-warming** whenever a user opens a push notification or email digest (before the app even finishes launching!). Second, even on a true cold miss, the **Cold-Start Backfill** queries only the user's top-50 affinity followees in parallel (`< 40ms`) + OON candidates, keeping page 1 well inside the `< 200ms` SLA.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Bottleneck** | **500M+ DAU**, **500K avg / 1.5M peak Read QPS**, ~86:1 read/write ratio; 100M-follower celebrity post = 100M writes if pushed naively. |
| **Hybrid Fan-Out** | **Push (Fan-out-on-Write)** into Redis Home Timelines for regular users (`< 50K` followers); **Pull (Fan-out-on-Read)** merge at read time for mega-celebrities. |
| **Memory Optimization** | Store **thin pointers only** (`post_id:author_id:flags`, ~24B, capped at 800/user) + **skip >14d inactive users** -> cuts Redis RAM **~70%** (`38.4 TB -> 11.5 TB`). |
| **Ranking Funnel** | 5 stages in `< 160ms`: **In-Net + OON Sourcing (~1,500)** -> **Light Filter (~400)** -> **Hydration + Feature Store** -> **Heavy Multi-Task GPU ML** -> **Diversity/Fatigue/Ads (Top 20)**. |
| **Social Graph & Posts** | **TAO two-tier write-through cache** (Leader + Follower + negative caching) over Sharded MySQL; **Sharded Cassandra/Vitess** with 64-bit Snowflake `post_id` (`posts_by_id` + `user_timeline`). |
| **Drift-Free Pagination** | Chronological (`Following`): Snowflake keyset cursor (`post_id < cursor`). Algorithmic (`For You`): 10-min **Feed Session Snapshot** + **Seen-Post Bloom Filter**. |
| **Instant Delete/Block** | **O(1) write to Post Tombstone / TAO Block Set** -> enforced immediately at **Hydration & Pre-Filter time** across 50M+ timelines with zero Redis timeline scans. |
| **Hot Keys & Resiliency** | L1 in-process micro-cache + replicated Redis keys for viral reads; Flink micro-batched engagement counters; **Graceful Degradation Ladder** (`Heavy ML -> Light -> Chrono`) with fail-closed safety filters. |
