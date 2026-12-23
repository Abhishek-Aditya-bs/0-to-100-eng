# Design a Distributed Social Graph & Degree-of-Separation Traversal Service (like LinkedIn)

> **Target Context:** Graph Systems (Microsoft, Rubrik, Meta, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Social Graph & Degree-of-Separation Service stores the relationships between hundreds of millions of people and answers multi-hop graph queries in real time: *"Are Alice and Bob 1st, 2nd, or 3rd-degree connections?"*, *"Who are their mutual connections?"*, and *"Given 25 search results on a recruiter's screen, annotate every candidate's degree badge in under 20 milliseconds."* At LinkedIn scale—over **1 billion members** and **100 billion undirected connections**—this service sits directly on the critical rendering path of Profiles, People Search, Feeds, Messaging, and "People You May Know" (PYMK).

Three core architectural tensions make multi-hop graph traversal notoriously hard at web scale:

1. **Exponential Fan-Out vs. Sub-20ms Tail Latency:** Even with a modest average degree, power users connect to thousands of peers. A naive 3-hop traversal expands `1,000 -> 1,000,000 -> 1,000,000,000` edge inspections—annihilating disk-backed relational databases and causing massive network scatter-gather stalls.
2. **Graph Topology Memory Footprint vs. Live Mutation Agility:** Keeping 200 billion directed adjacency entries in RAM requires compact, cache-friendly contiguous arrays (CSR / sorted integer arrays / Roaring Bitmaps) rather than pointer-heavy objects. Yet compact arrays are expensive to mutate in place when thousands of members accept invitations, unfriend, or block users every second.
3. **Graph Locality vs. Supernode Skew & Instant Privacy:** Partitioning a social graph across machines inevitably cuts edges, turning a single 3-hop query into dozens of cross-shard RPCs. Worse, high-degree "supernodes" (recruiters, executives, influencers) distort both fan-out and shard load—while security demands that a newly created **Block** immediately sever all shortest paths passing through the blocked user.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Degree-of-Separation Query (1st, 2nd, 3rd, Out-of-Network):** Given a viewer `u` and target `v`, return exact shortest-path distance capped at 3 (`1`, `2`, `3`, or `OUT_OF_NETWORK`).
2. **Mutual Connections & Bridge Discovery:** Return the exact count and paginated list of mutual 1st-degree connections (`N1(u) ∩ N1(v)`), plus optional 1-2 representative introducer paths for 2nd/3rd-degree targets.
3. **Batch Degree Annotation:** Given one viewer `u` and up to 50 candidate targets `[v1..v50]` (for Search/Feed ranking), return degree badges and mutual counts in a single RPC.
4. **Connection Lifecycle Mutations:** Support bidirectional connection creation (`INVITE -> ACCEPT`), removal (`DISCONNECT`), and asymmetric `FOLLOW` edges independently.
5. **Instant Block & Privacy Enforcement:** When `u` blocks `v` (or hides their connection list), immediately exclude `v` from all degree lookups, mutual counts, and intermediate traversal bridges.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **1B+ members** (`|V|`), **100B+ undirected connections** (`|E|`, 200B directed adjacency entries), **5M+ pairwise degree checks/sec** at peak. |
| **Latency (p50 / p99)** | 1st-degree: `< 2ms` p99; 2nd-degree + Mutuals: `< 10ms` p99; 3rd-degree & Batch-25 scoring: `< 20ms` p99. |
| **Availability** | **99.99%** for Graph Read / Traversal APIs; **99.95%** for Connection Mutation APIs. |
| **Consistency Model** | **Eventual consistency (`< 500ms` p99)** for global graph replicas; **Read-Your-Own-Writes (RYOW)** for mutating user; **Immediate (`< 50ms`) / Fail-Closed** for Blocks and Privacy visibility. |
| **Durability** | **Zero edge loss** (`RPO = 0`) on the persistent Graph Store of Record; in-memory graph shards rebuild rapidly from snapshots + Kafka WAL. |
| **Security & Anti-Scraping** | Strict visibility ACLs (respect "Hide my connections"), per-viewer rate limits, and bot-enumeration protection to prevent graph harvesting. |

### Out of Scope
- Full offline ML ranking pipeline for "People You May Know" (PYMK) feature generation (we serve real-time graph neighborhoods to it, but offline Spark/GNN training is separate).
- Deep arbitrary-hop pathfinding (`k > 3` / full shortest path across 6 degrees) or global PageRank analytics (handled by offline Giraph/GraphX batch clusters).
- Rich member profile storage (names, headlines, avatars live in a separate Profile Store hydrated after graph IDs are returned).

---

## 3. Back-of-the-Envelope Estimations

Assume LinkedIn-scale production metrics: **1B members**, **100B undirected connections** (avg degree = `200`, median = `~60`, power users = `2K–5K`, hard cap = `30K`), and **150M DAU**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Directed Edge Entries** | 100B undirected edges × 2 directions | **200B entries** |
| **Raw In-Memory Topology** | 200B × 4B (`uint32` member ID) + 1B × 8B offsets | **~808 GB raw RAM** |
| **Full In-Memory Working Set** | Raw CSR + Roaring Bitmaps + Delta Buffers + 40% headroom | **~1.2 TB – 1.6 TB RAM** |
| **Pairwise Degree Checks** | 150M DAU × 40 views × 25 badges / 86,400s (3x peak) | **1.74M avg, ~5.2M peak /s** |
| **Traversal RPC Rate** | Batched (~10 targets/RPC avg) + 1:1 profile lookups | **~250K avg, ~750K peak QPS** |
| **Connection Mutations** | 100M accepts/removes/blocks/day (4x peak) | **~1.15K avg, ~5K peak WPS** |
| **Persistent Edge Store** | 200B rows × 64 B (w/ timestamps, status, indexes, 3x rep) | **~13 TB raw (~39 TB total)** |
| **Cluster Sizing (per Region)** | 1.6 TB sharded across 16 shards (100 GB/shard) × 3 replicas | **48 graph nodes (256 GB RAM)** |

### Architectural Implications
- **The Entire Social Graph Fits in RAM on a Tiny Cluster:** By stripping profile text and encoding member IDs as compact `uint32` integers (`4 bytes`, supporting up to 4.29B members), 100B edges compress into **~800 GB raw (~1.2–1.6 TB with operational overhead)**. Keeping topology 100% RAM-resident eliminates disk seeks entirely—the single requirement that makes `< 20ms` p99 3-hop traversals feasible.
- **Extreme 500:1 Read-to-Write Ratio Dictates CQRS:** With **5M+ edge lookups/sec** vs. only **5K writes/sec**, optimizing the same storage engine for both ACID durability and microsecond set intersections is a losing battle. We split cleanly into a durable **Graph Store of Record** (write path) and **In-Memory Traversal Replicas** (read path) synchronized via Kafka CDC.
- **Batching is Non-Negotiable:** A single People Search page queries 25 candidates against the *same* viewer `u`. Resolving `Adj(u)` once per batch instead of 25 separate RPCs cuts network overhead and shard CPU by an order of magnitude.

---

## 4. Core Entities & Data Model

The most consequential modeling mistake candidates make is storing profile metadata inside the graph traversal engine. We strictly separate **Graph Topology** (pure IDs and edges, stored in RAM for microsecond math) from **Edge Metadata & Durable State** (timestamps, invitation messages, audit history, stored on SSD).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Graph Store of Record (Source of Truth)** | **Sharded MySQL / LinkedIn Espresso** (or Meta TAO-backed MySQL) | Durable ACID edge creation, strict uniqueness constraints (`(src, dst)`), transactional outbox/CDC binlog streaming, easy backup & compliance audits. |
| **In-Memory Traversal Engine** | **Custom C++/Rust Distributed Graph Service** (LinkedIn Economic Graph / Liquid style) | Compact CSR + Sorted `uint32` Arrays + Roaring Bitmaps; SIMD set intersection; zero GC pauses; 10x smaller memory footprint than JVM graph DBs (Neo4j/JanusGraph). |
| **Blocklist & Privacy ACL Cache** | **Distributed Redis / RocksDB-backed KV** (replicated locally per region) | Sub-millisecond synchronous lookup for tiny per-user block sets (`avg < 5` entries) and privacy flags; decoupled from CDC lag. |
| **Asymmetric Follower Graph** | **Dedicated Follower Service** (Sharded KV + TAO Cache) | Isolates 100M-follower celebrities from the symmetric connection graph so unbounded fan-in never destabilizes shortest-path traversals. |

### Persistent Schema Outline (Sharded MySQL / Espresso, Sharded by `src_id`)

Every undirected connection `(A, B)` is stored as **two directed rows** (`A -> B` on `shard(A)` and `B -> A` on `shard(B)`) so fetching a member's full adjacency list is always a single-shard sequential range scan.

```sql
-- 1. Member ID Mapping (External 64-bit Member URN -> Dense 32-bit Graph ID)
CREATE TABLE member_id_map (
  external_member_id  BIGINT      PRIMARY KEY, -- e.g., Snowflake/URN ID
  graph_id            INT UNSIGNED NOT NULL UNIQUE, -- Dense 0..4.29B
  shard_hint          SMALLINT    NOT NULL,    -- Community/geo shard assignment
  created_at          TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Bidirectional Connection Edges (Sharded by src_graph_id)
CREATE TABLE graph_edges (
  src_graph_id    INT UNSIGNED NOT NULL,       -- Partition / Shard Key
  dst_graph_id    INT UNSIGNED NOT NULL,       -- Clustered Sort Key
  edge_type       TINYINT      NOT NULL,       -- 1=CONNECTED, 2=PENDING_OUT
  state           TINYINT      NOT NULL,       -- 1=ACTIVE, 0=TOMBSTONE
  version         BIGINT       NOT NULL,       -- Monotonic mutation LSN
  updated_at      TIMESTAMP    NOT NULL,
  PRIMARY KEY (src_graph_id, edge_type, dst_graph_id)
);

-- 3. Privacy & Block Overrides (Strongly consistent, replicated to Edge KV)
CREATE TABLE member_blocks (
  blocker_id      INT UNSIGNED NOT NULL,       -- Partition Key
  blocked_id      INT UNSIGNED NOT NULL,
  created_at      TIMESTAMP    NOT NULL,
  PRIMARY KEY (blocker_id, blocked_id)
);
```

### In-Memory Graph Shard Layout (Compact CSR + Roaring + Delta)
Inside each C++/Rust Graph Shard, vertices are packed into an immutable **Compressed Sparse Row (CSR)** base snapshot plus a lock-free **Delta Buffer** for live mutations:

```text
+-------------------------------------------------------------------------+
| Vertex Directory (Indexed by local dense slot, ~8B/vertex)              |
|  [v=101: offset=0, len=420, mode=SORTED_U32]                            |
|  [v=102: offset=420, len=18400, mode=ROARING_BITMAP]  <-- High-degree   |
+-------------------------------------------------------------------------+
| Base CSR Edge Array (Contiguous uint32[], sorted ascending, 4B/edge)    |
|  [ 14, 89, 204, 512, ... | <Roaring Container Ptr> | ... ]              |
+-------------------------------------------------------------------------+
| Live RCU Delta Map (Only recently mutated vertices, compacted every 5m) |
|  v=101 -> { adds: [905, 1420], dels: [89], seq: 998412 }                |
+-------------------------------------------------------------------------+
```

---

## 5. API & System Interface Contract

External clients call REST/GraphQL endpoints through the API Gateway (which resolves OAuth identity and translates `external_member_id` -> `graph_id`). Internal services (Search, Feed, Profile) call low-latency **gRPC** endpoints directly.

### 1. Pairwise Degree & Mutuals Query (Profile View)
```http
GET /internal/v1/graph/distance?viewer_id=101&target_id=8842&max_degree=3&mutual_limit=10
```
**Response (`200 OK`, `< 15ms` p99):**
```json
{
  "viewer_id": 101,
  "target_id": 8842,
  "degree": 2,
  "mutual_count": 14,
  "sample_mutual_ids": [402, 771, 1903, 2241],
  "bridge_path": [101, 402, 8842],
  "evaluated_at_seq": 998412
}
```

### 2. Batch Degree Scoring (People Search / Feed Annotation)
```http
POST /internal/v1/graph/distance:batch
```
**Request:**
```json
{
  "viewer_id": 101,
  "target_ids": [8842, 9102, 44310, 77219],
  "max_degree": 3,
  "include_mutual_count": true
}
```
**Response (`200 OK`, `< 20ms` p99 for up to 50 targets):**
```json
{
  "viewer_id": 101,
  "results": [
    { "target_id": 8842,  "degree": 2, "mutual_count": 14 },
    { "target_id": 9102,  "degree": 1, "mutual_count": 48 },
    { "target_id": 44310, "degree": 3, "mutual_count": 0  },
    { "target_id": 77219, "degree": 0, "mutual_count": 0  }
  ]
}
```
*(Note: `degree: 0` represents `OUT_OF_NETWORK` (`> 3` hops or blocked).)*

### 3. Accept Connection (Write Path, Idempotent)
```http
POST /v1/connections/accept
Idempotency-Key: conn_accept_inv_773192
Authorization: Bearer <JWT for viewer 101>
```
**Request:**
```json
{
  "invitation_id": "inv_773192",
  "requester_id": 8842
}
```
**Response (`200 OK`):**
```json
{
  "edge_state": "CONNECTED",
  "mutation_seq": 998415,
  "ryow_token": "s1:998415"
}
```

### 4. Block Member (Immediate Privacy Enforcement)
```http
POST /v1/privacy/blocks
Idempotency-Key: block_101_8842_1797745500
```
**Request:**
```json
{
  "target_id": 8842,
  "reason": "USER_INITIATED"
}
```
*Synchronously writes to `member_blocks` DB + updates regional **Block/Privacy KV** before returning `200 OK`, and asynchronously triggers edge severance (`DISCONNECT`) if a connection existed.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture strictly separates durable graph writes from ultra-fast, RAM-resident multi-hop reads, joined by an ordered CDC stream and guarded by a synchronous Privacy/Block sidecar.

```text
                +----------------------------------------+
                |   Clients: Profile / Search / Feed     |
                +-------------------+--------------------+
                                    |
                   +----------------+----------------+
                   | (Writes)                        | (Reads: gRPC)
                   v                                 v
        +----------+-----------+          +----------+-----------+
        | Connection Mutation  |          | Graph Query Router   |
        | Service (Idempotent) |          | (Batch, Hedge, RYOW) |
        +----+------------+----+          +---+-------+------+---+
             |            |                   |       |      |
    (Sync    |            | (Write Dual       |       |      | (Lookup
     Block)  |            |  Edges + Outbox)  |       |      |  Blocks)
             v            v                   |       |      v
   +---------+----+  +----+-------------+     |       |  +---+----------+
   | Block/Privacy|  | Sharded Edge DB  |     |       |  | Block/Privacy|
   | KV (Redis)   |  | (MySQL/Espresso) |     |       |  | KV (Redis)   |
   +--------------+  +--------+---------+     |       |  +--------------+
                              |               |       |
                       (Binlog / CDC)         | (Bidirectional BFS &
                              v               |  Set Intersection)
                     +--------+---------+     |       |
                     | Kafka Event Bus  |     |       |
                     | (Shard-Keyed)    |     |       |
                     +--------+---------+     |       |
                              |               |       |
          +-------------------+---------------+-------+---------+
          |                   |                                 |
          v                   v                                 v
   +------+---------+  +------+---------+                +------+---------+
   | Graph Shard 0  |  | Graph Shard 1  |     ...        | Graph Shard 15 |
   | (100 GB RAM:   |  | (100 GB RAM:   |                | (100 GB RAM:   |
   |  CSR + Roaring |  |  CSR + Roaring |                |  CSR + Roaring |
   |  + RCU Delta)  |  |  + RCU Delta)  |                |  + RCU Delta)  |
   +----------------+  +----------------+                +----------------+
```

### Write Path Walkthrough (Accepting a Connection)
1. **Validation & Cap Check:** The **Connection Mutation Service** authenticates `viewer_id`, verifies the pending invitation, checks that neither user has blocked the other, and enforces the **30,000 connection cap** on both members.
2. **Ordered Dual-Edge Commit:** To prevent deadlocks when two users accept or disconnect concurrently, the service orders writes canonically (`min(u, v)` then `max(u, v)`), inserts/updates both directed rows in the **Sharded Edge DB** (using a lightweight saga / outbox when `u` and `v` live on different DB shards), and writes a mutation record into the CDC outbox.
3. **RYOW Stamp:** The service writes a short-lived (30s TTL) edge delta into the regional **RYOW Overlay Cache** keyed by `u` and `v`, returning `ryow_token` so the user's browser sees `1st` immediately on reload.
4. **Async Graph Replication:** **Kafka CDC** streams `(u -> v, ADD)` to `Shard(u)`'s topic partition and `(v -> u, ADD)` to `Shard(v)`'s partition. Every in-memory replica of those shards appends the edge into its lock-free **RCU Delta Map** within `< 500ms`.

### Read Path Walkthrough (Degree & Mutuals Traversal)
1. **Ingress & Block Pre-Check:** The **Graph Query Router** receives `GetDistance(u, v)` (or batch `[v1..v50]`). First, it fetches `BlockSet(u)` and `BlockSet(v)` from the low-latency **Block/Privacy KV** (`< 1ms`). If `u` and `v` mutually block each other, it immediately short-circuits and returns `OUT_OF_NETWORK`.
2. **Shard Lookup (1-Hop Fetch):** The Router resolves `Shard(u)` and `Shard(v)` via the partition map (overlaying any active RYOW deltas). It inspects `Adj(u)` and `Adj(v)`—both already pruned against `BlockSet`.
3. **Progressive Hop Resolution:**
   - **Check 1st-degree:** Binary search for `v` in `Adj(u)` (or `u` in `Adj(v)`, whichever is smaller). If found -> return `degree = 1` (and optionally intersect `Adj(u) ∩ Adj(v)` if mutual count is requested).
   - **Check 2nd-degree:** Intersect sorted arrays `Adj(u) ∩ Adj(v)`. If non-empty -> return `degree = 2`, exact `mutual_count`, and top sample mutuals (filtering out any blocked bridge nodes).
   - **Check 3rd-degree:** If `Adj(u) ∩ Adj(v)` is empty, trigger **Bidirectional BFS** expanding strictly from the smaller frontier (`min(|Adj(u)|, |Adj(v)|)`), scattering compact neighbor lookups across the owning shards and intersecting against the opposite 1-hop set. Return `degree = 3` on the first valid non-blocked match, or `OUT_OF_NETWORK` if exhausted.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on a whiteboard, but five brutal engineering realities decide whether p99 stays at `15ms` or explodes to `4,000ms` in production.

---

### Deep Dive 1: Why Relational JOINs Die at 3 Hops & Compact In-Memory Graph Storage

#### The Bottleneck & Failure Scenario
Why can't we just run a 3-way SQL `SELF JOIN` on an indexed `edges(src_id, dst_id)` table in PostgreSQL or MySQL? Do the math for two active professionals with `1,000` connections each:
- **1-hop (`Adj(u)`):** `1,000` rows (~1 B-tree leaf page, `< 1ms`).
- **2-hop (`Adj(u) JOIN Adj(x)`):** `1,000 × 1,000 = 1,000,000` rows (~1,000 random B-tree probes across pages -> `50–200ms`).
- **3-hop (`... JOIN Adj(y)`):** `1,000 × 1,000 × 1,000 = 1,000,000,000` (1 Billion!) intermediate edge rows. Even with covering indexes, B-tree page traversal triggers millions of random I/Os and buffer pool thrashing—taking **tens of seconds** per query and melting the DB under 50 QPS, let alone 750K QPS.

Equally fatal is reaching blindly for a generic JVM property graph database (like Neo4j) for 100B edges: pointer-chasing Java objects (`~48–64 bytes` per edge + GC pauses) inflates 200B directed entries from `800 GB` to **10–13 TB of RAM** and destroys CPU L1/L2 cache locality.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Relational DB (`SELF JOIN`)** | ACID transactions; zero extra infra; easy SQL queries. | Catastrophic `1000^3 = 1B` row explosion at 3 hops; random B-tree I/O kills latency. | Store of Record only (never 3-hop online reads). |
| **B. General-Purpose Graph DB (Neo4j / JanusGraph)** | Rich Cypher/Gremlin query language; flexible multi-hop schemas. | Heavy object/pointer overhead (10+ TB RAM); JVM GC stop-the-world spikes; weak cross-shard 3-hop p99. | Enterprise knowledge graphs (<1B edges), fraud analytics. |
| **C. Pure Adjacency Hash Sets in RAM (`unordered_set`)** | `O(1)` membership test; easy single-edge insert/delete. | 4–8x RAM overhead (pointers + load factor); terrible CPU cache locality during set intersections. | Small mutable overlays only. |
| **D. Compact CSR (Sorted `uint32[]`) + Roaring Bitmaps + RCU Delta** | **~4 bytes/edge** (~800 GB raw); sequential cache-line prefetching; SIMD intersections; zero GC pauses. | Immutable CSR requires delta-buffer + periodic compaction; dense `uint32` ID mapping needed. | **Chosen Approach** (LinkedIn Economic Graph / Meta TAO style). |

#### Concrete Mechanics
1. **Dense `uint32` Internal IDs:** External 64-bit Snowflake IDs waste 50% of RAM and memory bandwidth. Mapping members to dense `uint32` graph IDs cuts 200B directed entries to exactly **800 GB** (`200B × 4B`).
2. **Adaptive Per-Vertex Encoding:**
   - **Standard Vertices (`degree <= 4,096`):** Stored as a **sorted contiguous `uint32[]`** slice inside the shard's CSR array. Average vertex (200 edges) occupies just **800 bytes**—fitting inside **13 CPU cache lines (64B each)**!
   - **High-Degree Vertices (`degree > 4,096` up to `30,000`):** Stored as a **Roaring Bitmap** (partitioning the 32-bit ID space by upper 16 bits into compact sorted `uint16[]` array containers for sparse chunks and 8 KB bitsets for dense chunks). Roaring Bitmaps compress clustered community neighborhoods to `~1.5–2.5 bytes/edge` and support ultra-fast bitwise `AND` intersections.
3. **Lock-Free Mutations via RCU Delta + Background Compaction:** Never shift 800 GB of CSR bytes on an edge insert! Each shard keeps a lightweight hash map of recent mutations (`vertex_id -> {sorted_adds[], sorted_dels[]}`). Readers merge `CSR(v) + adds - dels` on the fly with zero write locks. Every 5–10 minutes, a background thread builds a compacted CSR partition in spare RAM and atomically swaps the immutable pointer (Read-Copy-Update / RCU) once active reader epochs drain.

```text
Read Merge (Zero Locks, Epoch-Protected):
  Base CSR(v):  [ 14,  89, 204, 512, 880 ]  (Immutable, 4B/entry)
  Delta Adds:   [ 310, 905 ]                (Tiny sorted vector)
  Delta Dels:   [  89 ]                     (Tombstone set)
  --------------------------------------------------------------
  Effective:    [ 14, 204, 310, 512, 880, 905 ]  (Streamed on fly)
```

---

### Deep Dive 2: Bidirectional BFS & SIMD Set-Intersection Mechanics

#### The Bottleneck & Failure Scenario
Even with all 100B edges sitting in RAM, a naive unidirectional 3-hop BFS from `A` (`degree = 1,000`) touches `1,000` nodes at depth 1, `1,000,000` nodes at depth 2, and evaluates `1,000,000,000` edges at depth 3. Executing `10^9` operations in memory still takes hundreds of milliseconds—violating our `< 20ms` p99 SLO by 20x.

#### Trade-Off Matrix
| Approach | Operations (`b = 1,000`) | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Unidirectional 3-Hop BFS** | `O(b^3) = 10^9` | Simplest code path. | 1,000x too slow; blows CPU and network budgets. | Never at web scale. |
| **B. Precompute All 2nd/3rd-Degree Pairs Offline** | `O(1)` lookup | Instant reads. | `1B × 10^6 = 10^15` pairs (~petabytes of RAM!); instantly stale on every connection or block. | Only for tiny graphs or top-K PYMK recommendations. |
| **C. Progressive Bidirectional BFS (Smaller-Frontier Expansion) + SIMD Intersection** | `O(b^2) = ~10^6` (1,000x less!) | Exact live answers; `< 20ms` p99; zero petabyte precomputation; naturally respects live blocks. | Requires careful frontier-size gating & batch fan-out control. | **Chosen Approach**. |

#### Concrete Mechanics
We escalate work strictly on demand across four fast stages:

```text
Unidirectional 3-Hop (DEAD):
  A --(1K)--> N1 --(1M)--> N2 --(1B)--> B    [1,000^3 = 10^9 ops!]

Bidirectional 3-Hop (CHOSEN):
  A -(1K)-> N1(A) --(expand smaller)--> [X] <--(intersect)-- N1(B) <-(1K)- B
  Ops = |N1(smaller)| * avg_deg ~= 10^3 * 10^3 = ~10^6 ops (1,000x cut!)
```

1. **Stage 1 — 1st-Degree (`< 0.1ms`):** Binary search (or Roaring probe) for `v` in `Adj(u)` (or `u` in `Adj(v)`, whichever has smaller `len`). Cost: `O(log(min(d_u, d_v))) <= 15` comparisons.
2. **Stage 2 — 2nd-Degree & Mutual Connections (`< 1ms`):** Intersect sorted arrays `Adj(u)` and `Adj(v)`:
   - When `|Adj(u)|` and `|Adj(v)|` are similar in size, run a **SIMD-vectorized sorted merge** (AVX2/AVX-512 compares 8–16 `uint32` integers per CPU instruction!). Intersecting two 2,000-element arrays completes in **~5 microseconds**.
   - When skewed (e.g., `|Adj(u)| = 50`, `|Adj(v)| = 20,000`), switch to **Galloping (Exponential) Binary Search**—probing each of the 50 elements into the large array in `O(50 * log(20000))` instead of scanning 20,000 elements.
   - If `count > 0`, we immediately have `degree = 2`, exact `mutual_count`, and the exact mutual bridge IDs!
3. **Stage 3 — 3rd-Degree via Smaller-Frontier Bidirectional BFS (`< 15ms`):**
   - Suppose `|Adj(u)| = 300` and `|Adj(v)| = 4,000`. Always expand the **smaller side (`u`)**!
   - Build a tiny **Hash Set / Roaring Bitmap** of the larger side's 1-hop neighborhood: `TargetSet = Roaring(Adj(v))` (`4,000` IDs = `~8 KB`, fits completely in L1 CPU cache!).
   - Group `u`'s `300` neighbors by their owning Graph Shard (e.g., 16 shards -> ~18 neighbors per shard, or even fewer with community partitioning) and send **1 batched RPC per shard** carrying `(neighbor_ids[], TargetSet_bitmap)`.
   - Each Graph Shard loops over its local neighbors `w ∈ Adj(u)` and computes `exists(Adj(w) ∩ TargetSet)` using SIMD bitwise `AND` / galloping probes.
   - **Early Exit:** The instant *any* shard finds a non-blocked bridge `w` whose `Adj(w)` hits `TargetSet` (a path `u -> w -> x -> v`), it returns `FOUND (w, x)` and the Router cancels in-flight RPCs on remaining shards!
4. **Stage 4 — Batch Search Scoring Optimization (1 Viewer vs. 25 Targets):**
   - For People Search (`GetDistanceBatch(u, [v1..v25])`), fetch `Adj(u)` **once**, build `Roaring(Adj(u))` once, and optionally materialize `u`'s 2-hop Bloom Filter / compact Roaring set on the viewer's coordinator cache (TTL 60s) so all 25 targets are scored in parallel with zero redundant fetches of `u`.

---

### Deep Dive 3: Supernode / Celebrity Mitigation

#### The Bottleneck & Failure Scenario
Real social graphs follow a heavy-tailed power law. While the median member has ~60 connections, technical recruiters, VC partners, and public figures accumulate tens of thousands—or millions—of relationships. Without explicit supernode defenses:
- A single 3rd-degree query between two 30K-connection recruiters (`|Adj(u)| = 30,000`, `|Adj(v)| = 30,000`) could try to ship 30K neighbor IDs (`120 KB`) and intersect 30K secondary adjacency lists—spiking CPU for hundreds of milliseconds and starving neighbor tenants on the same shard.
- Worse, if a celebrity like Bill Gates has 35 million followers stored in the *same* edge table, a single traversal touching him explodes memory and triggers hot-key shard meltdowns.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Unbounded Connections in One Graph** | Pure unified data model. | 35M-edge vertices destroy RAM locality, shard balance, and 3-hop latency. | Never at LinkedIn/Meta scale. |
| **B. Drop Supernodes from Traversal Completely** | Protects p99 latency. | Wrong product answers! Users miss real 2nd/3rd-degree paths via mutual recruiters. | Only as emergency load-shedding degradation. |
| **C. Product 30K Connection Cap + Separate Follower Graph + Roaring/Pre-Materialized Degree Bitmaps** | Bounds worst-case `Adj(u)` to `<= 120 KB`; isolates 100M-follower celebrities; preserves exact 1st/2nd/3rd answers in `< 20ms`. | Slight storage overhead for precomputed supernode bitmaps; dual product semantics (Connect vs. Follow). | **Chosen Approach** (LinkedIn's real-world production design). |

#### Concrete Mechanics
1. **Hard 30,000 Symmetric Connection Cap:** Enforced synchronously in the Connection Mutation Service. This single product-engineering invariant guarantees that *no vertex in the traversal graph* ever exceeds `30,000 × 4B = 120 KB` in CSR (or `~60 KB` as a Roaring Bitmap).
2. **Graph Split (Symmetric Connections vs. Asymmetric Followers):** Influencers switch to "Follow-first" mode. `FOLLOW` edges live in a completely separate sharded KV / fan-out store (Meta TAO style) and **never enter** the degree-of-separation traversal graph.
3. **Supernode Tiering (`degree > 5,000`):** Approximately `< 0.5%` of members (`~5M` accounts) exceed 5,000 connections. For this tier:
   - **Roaring Bitmap Representation:** Always stored as a Roaring Bitmap in RAM for `O(1)` SIMD intersections and compact shipping over gRPC.
   - **Pre-Materialized 2nd-Degree Bloom Filter (Short-Circuit Negatives):** For the top `~1M` super-connectors (`degree > 15,000`), an async background worker maintains a compact **2-hop Bloom Filter** (`~1–2 MB` per super-connector, ~1–2% false positive rate, zero false negatives, refreshed asynchronously via CDC batches).
   - **How it slashes latency:** When checking 3rd-degree between two supernodes `u` and `v`, we first probe `Adj(v)` against `Bloom2Hop(u)` (or check whether `u` and `v` share any pre-indexed top-hub bucket). If `Bloom2Hop(u)` returns `NO` for all `x ∈ Adj(v)`, we prove `OUT_OF_NETWORK` in `< 1ms` with zero cross-shard expansion! If a match is indicated, we verify only the candidate hits to eliminate Bloom false positives.
   - **Adaptive Compute Budget (Time-Sliced Scatter):** Every 3rd-degree RPC carries a strict `12ms` deadline and `max_edges_scanned` budget; if a rare supernode-to-supernode query still approaches budget, we prioritize high-affinity/same-geo neighbors first (maximizing hit probability) and gracefully return `OUT_OF_NETWORK` rather than causing a cascading timeout.

```text
Incoming Query: GetDistance(u, v) where u is Supernode (deg = 25,000)
  |
  +--> [1] Follower Graph?  --> Isolated in separate TAO/KV store (ignored)
  |
  +--> [2] 1st/2nd Check    --> Roaring Bitmap SIMD AND (u & v) (< 0.5ms)
  |
  +--> [3] 3rd-Degree Gate  --> Probe Adj(v) against Bloom2Hop(u) (< 1ms)
            |
            +-- 0 hits  --> GUARANTEED OUT_OF_NETWORK (0 shard RPCs!)
            +-- >=1 hit --> Verify ONLY matching candidates (<= 12ms cap)
```

---

### Deep Dive 4: Graph Partitioning, Locality & Cross-Shard Scatter-Gather

#### The Bottleneck & Failure Scenario
Our compact topology is `~1.2–1.6 TB` of RAM (and grows to `~8–12 TB` once we extend to LinkedIn's full Economic Graph—members, companies, schools, jobs, skills). Suppose we shard vertices across **16 Graph Shards** (`~100 GB RAM` each). If we assign vertices by naive random hashing (`hash(graph_id) % 16`), then **93.75% (`15/16`) of every user's edges cross shard boundaries**. A 3rd-degree traversal must fan out to all 16 shards, and by basic tail-latency probability:
- If a single shard has `p99 = 10ms` (1% chance of slowness), waiting for all 16 shards gives `1 - 0.99^16 = 14.9%` chance of hitting a straggler on *every* 3rd-degree query!

#### Trade-Off Matrix
| Approach | Cross-Shard Edge Cut | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Full-Graph Single-Box Replica (2 TB RAM Hosts)** | **0%** (Zero cross-shard RPCs!) | Fastest possible `< 5ms` 3-hop latency; linear read scaling via replicas. | Expensive 2 TB NUMA boxes; hits a hard vertical RAM ceiling as graph grows to 10 TB (Economic Graph). | Pure member-only graph (`<= 1.6 TB` RAM) if hardware budget allows. |
| **B. Random Hash Sharding (16 Shards)** | **~94%** | Uniform shard balance; zero rebalancing logic; simple routing (`id % 16`). | Every 3-hop query fans out to all 16 shards; severe tail-latency amplification and network chatter. | Write-heavy KV stores, not multi-hop graphs. |
| **C. Community & Geo-Aware Partitioning (Balanced Label Propagation / LDG) + 1-Hop Hub Ghosting** | **~15–25%** (75–85% local!) | Cuts cross-shard RPC fan-out by 4–5x; scales horizontally past 10+ TB; standard 256 GB RAM hosts. | Requires periodic offline/streaming partition assignment and a compact `graph_id -> shard_id` directory (`4 GB` RAM). | **Chosen Approach** (Horizontally scalable default). |

*(Interview Pro Tip: Explicitly mention **Option A** as a pragmatic shortcut—if the scope is strictly member-to-member connections fitting in `~1.2 TB` RAM, deploying 2 TB RAM full-graph replicas eliminates cross-shard RPCs entirely! Choose **Option C** for unbounded horizontal scale across the full multi-entity Economic Graph.)*

#### Concrete Mechanics
1. **Community + Geo-Aware Placement:** Professional networks have strong geographic and organizational clustering (engineers in Bengaluru or employees at Microsoft connect densely with each other). New members are placed initially via **Linear Deterministic Greedy (LDG)** using `(geo_region, employer_id, school_id)`—choosing the shard containing the most of their initial connections, penalized by shard fullness (`capacity_weight`) to prevent hotspots.
2. **Periodic Offline Rebalancing (Balanced Label Propagation):** Weekly, an offline Spark job computes balanced community assignments across the 16 shards, migrating only vertices whose locality improves significantly (>20% cut reduction) via dual-write shadowing and atomic pointer flips in the `Routing Directory`.
3. **Compact Routing Directory (4 GB RAM on Every Router/Shard):** Because shards are no longer `id % 16`, every Router and Graph Shard caches an in-memory flat array `uint8 shard_of[1_000_000_000]` (only **1 GB** for 1B members, up to 256 shards!). Lookup is a single `O(1)` array index (`shard_of[graph_id]`) with zero network hops.
4. **Ghost-Node Replication for Cross-Shard Hubs:** High-degree boundary hubs (`degree > 5,000`) whose edges span multiple shards have their compact Roaring Bitmap (`~60 KB`) replicated onto peer shards asynchronously, avoiding hot-shard RPC storms during fan-out.

```text
Random Hash Sharding (16 Shards):        Community-Aware Sharding (16 Shards):
  u (Shard 2)                              u (Shard 2: Bengaluru Tech Cluster)
   |-- 15/16 edges cross shards!            |-- 82% of N1(u) live on Shard 2!
   +-> Scatter to ALL 16 shards             +-> Local RAM scan on Shard 2
   +-> Tail latency = max(16 RPCs)              + only 2-3 remote shard RPCs
```

---

### Deep Dive 5: Real-Time Mutation Sync, RYOW & Instant Block/Privacy Filtering

#### The Bottleneck & Failure Scenario
Two consistency bugs destroy user trust immediately:
1. **Stale Self-Action (Broken RYOW):** Alice accepts Bob's invitation, refreshes Bob's profile 200ms later, and still sees `2nd` + "Connect" button because Kafka CDC hasn't reached the specific graph replica serving her next read.
2. **Privacy / Block Leak (Security P0):** Alice blocks Bob (a harasser), or Carol sets "Hide my connections list." If a 3rd-degree query still uses Bob as an intermediate bridge (`Alice -> Bob -> Dave`) or shows Carol in mutual connections during a 5-second CDC lag—or leaks a hidden connection through mutual-count inference—we violate hard trust and compliance guarantees.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous 2PC Across DB + All 48 Graph Replicas** | Globally linearizable reads. | One slow replica stalls every connection accept; 99.95% write availability collapses. | Never in distributed read-replica graphs. |
| **B. Pure Async Kafka CDC Only** | High write throughput; decoupled replicas. | Breaks RYOW; unacceptable 500ms–5s window where blocked users still appear in results. | Non-sensitive analytics/feeds only. |
| **C. Async Kafka CDC (RCU Deltas) + 30s RYOW Session Overlay + Synchronous Block/Privacy Sidecar** | Preserves high throughput & fast writes; instant RYOW; **0ms fail-closed Block enforcement** at every traversal hop. | Adds `< 1ms` Block KV lookup per query and tiny RYOW merge logic on Router. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Ordered CDC Delivery & Idempotent RCU Deltas:**
   - Every edge write increments a per-shard monotonic `version` (LSN). Debezium/Espresso CDC publishes `(src_id, dst_id, op=ADD|DEL, version)` to Kafka partitioned strictly by `shard_of[src_id]`.
   - Graph Shard consumers apply updates into the lock-free **RCU Delta Map** idempotently (ignoring any event with `event.version <= vertex.last_applied_version`), guaranteeing convergence even across Kafka retries or consumer rebalances.
2. **Read-Your-Own-Writes (RYOW) Overlay:**
   - When `u` accepts or removes `v`, the Mutation Service writes `(u, +v / -v, seq)` to a tiny regional Redis cache (`TTL = 30s`) and returns `ryow_token` to the client.
   - If a Graph Query Router receives a request carrying `ryow_token` (or finds an active key for `u` in the RYOW cache) and the target Graph Shard's `applied_seq < ryow_token`, the Router patches `Adj(u)` with the 1–2 delta edges in memory before running set intersection.
3. **Instant Block & Privacy Enforcement (Zero-Bridge Guarantee):**
   - **Rule 1 (Direct Block):** On `GetDistance(u, v)`, check `BlockKV(u)` and `BlockKV(v)` synchronously before traversal. If either blocks the other -> return `OUT_OF_NETWORK` immediately.
   - **Rule 2 (Intermediate Bridge Pruning):** Pass `exclude_set = BlockSet(u) ∪ BlockSet(v)` (typically 0–20 integers, `< 100 bytes`) inside the internal traversal RPC! Every Graph Shard masks out `exclude_set` from `Adj(u)`, `Adj(v)`, and intermediate bridges *before* computing intersections, guaranteeing a blocked person can never act as a 2nd/3rd-degree bridge or appear in `sample_mutual_ids`.
   - **Rule 3 ("Hide Connections" Privacy):** If member `w` enables `hide_connections = true`, `w` still contributes to 1st-degree (`u <-> w`), and per LinkedIn's visibility policy, mutual connections are still evaluated safely without exposing `w`'s non-mutual edge list to unauthorized viewers.

```text
Write: u Blocks x (or Accepts v)
  |
  +--(Sync, < 5ms)---> [Block/Privacy KV]  <-- Checked FIRST on EVERY read!
  +--(Sync, < 5ms)---> [RYOW Overlay (30s TTL)] <-- Shields mutating user
  +--(ACID Commit)---> [Sharded Edge DB]
                              |
                       (Binlog / Kafka CDC, < 500ms)
                              v
                       [Graph Shards: RCU Delta Map]
                              |
                       (Background Compaction every 5-10m)
                              v
                       [Fresh Immutable CSR + Roaring Snapshot]
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Graph Shard Crash / Host Reboot** | 1/16th of graph loses 1 replica; rebuilding 100 GB from MySQL would take 4–6 hours! | Each shard runs **3x replicas across AZs** (instant failover via Router health checks). Failed host boots from **hourly serialized CSR + Roaring snapshots on local NVMe / S3** (`mmap` load of 100 GB takes **< 90 seconds** at 1.5 GB/s!), then replays only the last `< 1 hr` of Kafka CDC offsets to catch up cleanly. |
| **Kafka CDC Lag Spike (> 5s)** | Newly accepted connections lag globally; stale degree badges. | RYOW Overlay shields mutating users; **Block/Privacy KV** operates completely out-of-band so blocks remain instant. Auto-scale CDC consumer lag alerts page on-call if lag exceeds `2s` p99. |
| **Single Shard GC / Straggler Tail Latency** | Cross-shard 3rd-degree scatter-gather p99 spikes from 15ms to 200ms. | Write Graph Shards in **C++/Rust** (zero GC pauses) + enable **Hedged Requests** on the Router: if Shard `k` replica A hasn't responded in `6ms`, fire a duplicate read to replica B and take the first answer (capped at 5% hedge budget to prevent retry storms). |
| **Block/Privacy KV Outage** | Risk of exposing blocked harassers in mutuals or paths! | **Fail-Closed for Privacy:** Never silently skip block checks. Maintain a local in-process LRU + async fallback replica of `BlockKV`; if completely unreachable, degrade to 1st-degree-only checks or reject sensitive mutual listings rather than leaking blocked connections. |
| **Region-Wide Outage** | Local traffic loses graph traversal availability. | **Active-Active Multi-Region Deployment:** Every region (US-West, US-East, EU, APAC) hosts a complete 16-shard in-memory graph cluster fed via cross-region Kafka MirrorMaker / Espresso geo-replication. DNS/GSLB shifts traffic in `< 30s`. |

### Resiliency & Graceful Degradation Ladder
Under extreme traffic spikes (e.g., viral news event or bot scraping attack), the Graph Query Router automatically steps down through a **3-tier Graceful Degradation Ladder** instead of collapsing:
1. **Level 0 (Normal):** Full 1st, 2nd, 3rd-degree + exact mutual counts + bridge paths (`< 20ms`).
2. **Level 1 (High CPU > 80%):** Skip 3rd-degree scatter-gather for non-critical surfaces (Feed/Comment badges) and return `1st / 2nd / 3rd+`; preserve full 3rd-degree only for Profile Views and paid Recruiter Search.
3. **Level 2 (Severe Overload):** Serve 1st-degree and cached 2nd-degree only; shed batch scoring and sample-mutual hydration to keep core platform up at `99.99%`.

### Observability & Security
- **Golden SLIs / Dashboards:**
  - *Latency by Hop Depth:* Separate p50/p95/p99 histograms for `1st`, `2nd`, `3rd`, and `Batch-25` (blending them hides 3rd-degree regressions!).
  - *Graph Health:* CDC replication lag (`ms`), cross-shard edge-cut ratio (`%`), RCU delta-map size & compaction pause time, hedged-request rate, and Bloom filter false-positive rate.
  - *Correctness Audits:* Nightly **Graph Parity Verifier** samples 100K random vertices and checksums (`XOR` / `CRC64` of sorted `Adj(v)`) between the MySQL Store of Record and all in-memory Graph Shard replicas to catch silent CDC drift.
- **Anti-Scraping & Security:** Attackers routinely probe `GetDistance` to infer private relationships via triangulation. Enforce strict **per-viewer sliding-window rate limits**, require authenticated session context, cap returned `sample_mutual_ids` per call, and anomaly-score accounts issuing automated sequential `target_id` sweeps.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you efficiently compute degree badges for 1,000 Search results (not just 25) during search ranking?**
> Never run 1,000 independent 3-hop queries during search scoring. Instead, **invert the pattern**: pre-fetch the viewer's `N1(u)` (1st-degree Roaring Bitmap, ~1 KB) and `N2(u)` (2nd-degree compressed bitmap or Bloom Filter, cached for 60s on the Search/Graph Router) *once* at query start. For all 1,000 search candidates, `1st` and `2nd`-degree scoring become pure local `O(1)` bitmap probes (`< 1ms` total!). Only the top ~25–50 ranked candidates displayed on Page 1 invoke exact 3rd-degree verification and mutual-name hydration.

**Q2: What if the product team asks for the actual introducer chain (`Alice -> Bob -> Carol -> Dave`) for 3rd-degree connections, ranked by strongest relationship?**
> Our Bidirectional BFS already discovers bridge pairs `(w, x)` where `u -> w -> x -> v`. To rank the *best* introducer rather than stopping at the first arbitrary match, continue scanning up to a small cap (e.g., first 20 candidate bridges or `8ms` budget), attach an offline-computed **edge affinity weight** (`uint8` packed alongside or in a parallel 1-byte CSR weight array—adding only 200 GB RAM), and return the bridge maximizing `affinity(u, w) + affinity(x, v)`.

**Q3: How do you extend this design from a pure Member Graph to LinkedIn's full "Economic Graph" (Members + Companies + Schools + Jobs + Skills)?**
> Partition the 32-bit (or 40-bit) internal ID space by **Entity Type prefix** (or add a 4-bit `edge_type` CSR index per vertex: `CONNECTED`, `WORKS_AT`, `ATTENDED`, `HAS_SKILL`). Now queries like *"Find 2nd-degree connections who currently work at Rubrik and know Rust"* execute as the exact same **SIMD Roaring Bitmap intersection**: `N2(viewer) ∩ InEdges(Company:Rubrik) ∩ InEdges(Skill:Rust)`. Because heterogeneous entity graphs exceed single-box RAM (5–15 TB), our **Community-Aware Sharded Architecture** scales seamlessly by adding shards.

**Q4: How do you handle active-active multi-region conflicts—e.g., Alice accepts Bob in US-East at the exact same millisecond Bob blocks Alice in EU-West?**
> Assign deterministic **Operation Precedence + Lamport/HLC Timestamps**: `BLOCK` always strictly dominates `CONNECT` regardless of clock skew. When cross-region CDC merges `ADD(A, B)` and `BLOCK(B, A)`, conflict resolution inspects `member_blocks` (or an explicit `BLOCKED` tombstone state in the CRDT state machine `NONE -> PENDING -> CONNECTED -> REMOVED -> BLOCKED`) so a stale `ACCEPT` event arriving late over WAN can never resurrect a blocked relationship.

**Q5: How do you bootstrap a brand-new region or recover from a catastrophic corruption of all in-memory graph shards?**
> Never query live production MySQL shards with `SELECT *` during peak traffic (it will saturate IOPS). Every 6 hours, an offline **Snapshot Builder** reads from dedicated async MySQL backup replicas (or Hive/Iceberg dumps), builds pre-sorted CSR + Roaring binary files tagged with an exact Kafka CDC high-watermark offset, and uploads them to multi-region object storage (S3/GCS). New graph nodes download their shard's `~100 GB` binary file in parallel (`~60–90s`), `mmap` it directly into RAM, and stream Kafka CDC from the embedded watermark offset to reach live parity in `< 2 minutes`.

**Q6: Why not just use GraphQL + Redis Sets (`SINTER`) for 1st/2nd-degree mutuals?**
> Redis `SET`s use hash tables with `~64–80 bytes` per element (16–20x larger than `uint32` CSR!), turning 800 GB into **13–16 TB of RAM**. Worse, `SINTER` on a single-threaded Redis shard blocks the event loop for milliseconds on supernodes (`30K` elements), and Redis cannot run cross-shard 3rd-degree Bidirectional BFS without pulling full sets over the network to the client. Custom C++/Rust CSR + Roaring shards cut RAM cost by 10x and latency by 5–10x.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Memory Math** | **1B members, 100B undirected edges (200B directed)** -> `uint32` IDs = **~800 GB raw (~1.2–1.6 TB w/ overhead)** -> fits 100% in RAM across **16 shards** (~100 GB/shard). |
| **Why Not SQL / Neo4j?** | SQL 3-hop `SELF JOIN` explodes to `1000^3 = 1B` rows + random disk I/O; JVM graph DBs bloat RAM 10x with pointer chasing & GC pauses. |
| **In-Memory Data Layout** | Immutable **CSR (sorted `uint32[]`)** for normal nodes (`<= 4K`) + **Roaring Bitmaps** for high-degree nodes (`> 4K`) + lock-free **RCU Delta Map** compacted periodically. |
| **Traversal Algorithm** | **1st:** Binary search (`< 0.1ms`); **2nd & Mutuals:** SIMD sorted merge / galloping search (`< 1ms`); **3rd:** **Bidirectional BFS expanding smaller frontier** (`10^9 -> ~10^6` ops, `< 20ms` p99). |
| **Supernode Defense** | Hard **30,000 symmetric connection cap** (`<= 120 KB`/node) + separate **Follower Graph** + Roaring Bitmaps & pre-materialized **2-hop Bloom Filters** for super-connectors. |
| **Partitioning Strategy** | **Community/Geo-Aware Sharding** (LDG + Balanced Label Propagation) cuts cross-shard edges from 94% to ~15–25% + `1 GB` in-memory `shard_of[]` routing array + hub ghosting. |
| **Sync & Privacy** | Sharded MySQL/Espresso Store of Record -> **Kafka CDC** (`< 500ms`) + **30s RYOW Overlay** + **Synchronous Block/Privacy KV** (fail-closed, prunes blocked bridges at every hop). |
| **Recovery & Resiliency** | 3x AZ replicas + `6ms` hedged reads + **NVMe/S3 CSR snapshot `mmap` bootstrap (`< 2 min`)** + 3-tier graceful degradation ladder (shed 3rd-degree on Feed before Profile/Search). |
