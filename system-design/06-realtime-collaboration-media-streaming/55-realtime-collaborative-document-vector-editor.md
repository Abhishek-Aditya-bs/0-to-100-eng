# Design a Real-Time Collaborative Document or Vector Editor

> **Target Context:** Real-Time Collaboration (OT/CRDT) (Adobe, Google, Microsoft, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Collaborative Document or Vector Editor (like Google Docs, Figma, or Adobe Express) lets hundreds of distributed users simultaneously author shared rich-text documents or hierarchical 2D vector canvases with zero perceived local latency and automatic conflict resolution. Unlike traditional CRUD web apps where a "Save" button overwrites a row in a database, collaborative editors maintain **live, continuously mutating in-memory replicas** across every connected browser tab, converging concurrent edits on overlapping text ranges or shared canvas objects in milliseconds—even across flaky networks and hours of offline work.

Three core architectural tensions make this system uniquely challenging at scale:

1. **Zero-Latency Local Optimism vs. Global Convergence:** Typing a character or dragging a vector frame must render locally in `< 16ms` (60 FPS) without waiting for a server round-trip. Yet when 500 editors mutate the same paragraph or layer hierarchy concurrently, every replica must deterministically converge to the **exact same final state** while preserving human intent (no garbled words, dropped strokes, or cyclic parent-child trees).
2. **Stateful Sticky Locality vs. Elastic Failover:** Synchronizing 500 editors in `< 50ms` requires routing every editor of `doc_X` to the same stateful collaboration server (eliminating cross-node consensus per keystroke). However, sticky in-memory state turns single-node crashes, deployments, and viral documents into dangerous availability and durability hazards.
3. **Ephemeral 60Hz Presence vs. Durable Ordered Mutations:** A multiplayer canvas broadcasts relentless mouse-cursor streams, selection highlights, and drag ghosts alongside mission-critical document operations. Coupling high-frequency ephemeral presence with durable WAL-backed mutations causes head-of-line blocking, write amplification, and storage explosions.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Real-Time Multi-User Editing (Rich Text & Vector Scene Graphs):** Support concurrent character insert/delete/formatting (rich text) and node create/delete/property edits/re-parenting/z-ordering (vector canvases) with instant optimistic local rendering.
2. **Multiplayer Presence & Awareness:** Display real-time remote cursors, text selections, active bounding-box drags, and collaborator avatar rosters without degrading edit responsiveness.
3. **Offline Editing & Seamless Reconnect Convergence:** Allow users to keep editing offline (persisted locally in IndexedDB) and cleanly merge queued local operations upon reconnecting without clobbering teammates' work.
4. **Collaborative Undo/Redo, Version History & Branching:** Support per-user Undo/Redo (reverting *only* your own edits without undoing others'), continuous point-in-time Version History, and lightweight Design Branching & Merging.
5. **Fine-Grained ACLs & Mid-Session Access Revocation:** Enforce Owner, Editor, Commenter, and Viewer roles; revoking or downgrading a user mid-session must take effect immediately on active WebSocket connections.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **100M+ DAU**, up to **500 concurrent editors** per active document/canvas (plus up to **5,000 passive viewers** on viral shared docs). |
| **Latency** | Local edit render: `< 16ms` (60 FPS); Keystroke/op fan-out: `< 50ms` p50 / `< 150ms` p99 (intra-region); Presence fan-out: `< 80ms` p99; Cold doc open: `< 400ms` p99. |
| **Consistency Model** | **Strong Eventual Consistency (SEC)** for document state (same op set -> identical converged state, causal order preserved); **Strong Consistency** for ACLs, ownership, and branch heads. |
| **Availability** | **99.99%** for active collaboration sessions and document opens; seamless sub-2s automatic session failover on node crash. |
| **Durability** | **Zero loss of server-acknowledged edits** (`RPO = 0` via replicated WAL/Raft); 11-nines durability for compacted snapshots and version history in object storage. |
| **Security & Isolation** | WSS/TLS 1.3 in transit, per-tenant KMS encryption at rest, server-side schema & ACL validation on every op, instant mid-session revocation (`< 500ms`). |

### Out of Scope
- Real-time audio/video conferencing or screen-sharing SFU infrastructure (WebRTC media).
- Client-side WebGL/Canvas/Skia GPU rasterization shaders and font-shaping engines (we design the synchronized state graph, not the 2D renderer).
- Full cross-workspace enterprise search indexing (handled asynchronously by consuming compacted snapshots).

---

## 3. Back-of-the-Envelope Estimations

Assume a global platform at **Google Docs / Figma / Adobe Express** scale: **100M DAU**, averaging 20 minutes of active session time per day, with hot documents hitting **500 concurrent editors**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Concurrent Editors (Avg / Peak)** | 100M × (20 min / 1,440 min) = 1.4M avg; ~3.5x peak | **~1.4M avg / ~5M peak** |
| **Global Inbound Op Rate** | 1.4M avg × 2 ops/sec (batched); 5M peak × 2 ops/sec | **~2.8M avg / ~10M peak ops/s** |
| **Hot-Doc Outbound Fan-Out** | 500 editors (50 typing × 5 ops/s = 250 in) × 499 peers | **~125K outbound msgs/s (1 doc)** |
| **Hot-Doc Bandwidth (Ops)** | 125K msgs/s × 150 B binary Protobuf/Kiwi payload | **~18.75 MB/s (1 doc)** |
| **Hot-Doc Raw Presence Load** | 500 cursors × 15 Hz × 499 peers (if uncoalesced!) | **~3.74M msgs/s (unbounded!)** |
| **Raw Daily Operation Log** | 100M DAU × 2,000 ops/day × 100 B compressed | **~20 TB/day (~7.3 PB/yr raw)** |
| **Compacted Snapshot Storage** | 20x reduction via periodic compaction + deltas | **~1 TB/day (~365 TB/yr)** |
| **Active In-Memory Working Set** | 1.5M open docs × 500 KB avg state + op ring buffer | **~750 GB RAM globally** |

### Architectural Implications
- **Sticky Document Sharding Fits Comfortably in RAM:** The entire global active working set (**750 GB RAM**) fits across ~60–100 stateful Collaboration Server nodes (32 GB RAM each, leaving ample headroom). Routing all 500 editors of `doc_X` to the same server keeps fan-out purely in-memory (`< 5ms` server overhead) and enables single-writer serialization without distributed locks.
- **Presence MUST Be Coalesced and Separated:** Naive 1-to-N cursor forwarding on a 500-editor doc generates **3.74M messages/sec** for a single document—30x larger than the actual document edits! Presence must bypass the durable WAL completely and be server-side **coalesced into fixed 100ms frame batches** (500 editors × 10 batches/s = 5,000 outbound frames/s—a **750x reduction**).
- **Periodic Compaction Is Non-Negotiable:** Storing 20 TB/day of raw keystrokes forever explodes storage to 7.3 PB/yr and forces cold opens to replay millions of ops. Every active doc must periodically flush a **Compacted Binary Snapshot to S3** and truncate its hot WAL, cutting cold-open time to `< 400ms` and slashing storage 20x.

---

## 4. Core Entities & Data Model

Collaborative editors split cleanly into **two distinct data models** depending on the editing surface:
- **Rich-Text Documents (Google Docs):** A linear character sequence annotated with formatting spans, tables, and comment anchors—sensitive to positional shifts under concurrent inserts/deletes.
- **Vector Scene Graphs (Figma / Adobe Express):** A hierarchical tree of typed nodes (`Frame -> Group -> Rect / VectorPath / Text`) where each node is a map of independent properties (`x, y, width, fill, opacity, parent_id, sort_key`).

A modern hybrid platform (like Figma or Adobe Express, which embeds rich text *inside* vector frames) unifies both by storing a **scene graph of objects** where leaf rich-text properties themselves use sequence OT/CRDT synchronization.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Doc Metadata, ACLs, Versions, Branches** | **Sharded PostgreSQL / Spanner** | Strict ACID consistency for permissions, ownership transfers, share links, and named version/branch pointers. |
| **Hot Session State & Fast Failover WAL** | **In-Memory Collab Server + Raft / Sync Redis Streams** | Sub-millisecond ordered appends (`doc_id, server_seq`) with multi-AZ quorum replication (`RPO = 0`) for `< 2s` failover. |
| **Durable Op History (Tail & Audit)** | **Cassandra / DynamoDB / Bigtable** | High write throughput (10M ops/sec), partitioned by `(doc_id, seq_bucket)` for sequential range scans during replay or time-travel. |
| **Compacted Snapshots & Media Blobs** | **Object Storage (S3 / GCS) + CDN** | Cheap, immutable, content-addressed binary snapshots (Yjs/Kiwi blobs) and large embedded images/fonts fetched via signed URLs. |
| **Shard Routing & Lease Coordination** | **etcd / ZooKeeper** | Strongly consistent shard-to-node ownership map with monotonic fencing epochs (`lease_epoch`) to prevent split-brain leaders. |

### Concrete Schema Outline

```sql
-- 1. Strongly Consistent Metadata & ACLs (Sharded PostgreSQL / Spanner)
CREATE TABLE documents (
  doc_id             UUID         PRIMARY KEY,
  org_id             UUID         NOT NULL,
  doc_type           VARCHAR(16)  NOT NULL, -- RICH_TEXT | VECTOR_CANVAS
  latest_snapshot_seq BIGINT      NOT NULL DEFAULT 0,
  latest_snapshot_uri TEXT        NOT NULL, -- s3://snapshots/{doc_id}/v{seq}.bin
  acl_epoch          BIGINT       NOT NULL DEFAULT 1, -- Increments on revocation
  home_region        VARCHAR(16)  NOT NULL, -- e.g., us-east-1, eu-west-1
  updated_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE document_permissions (
  doc_id             UUID         NOT NULL,
  principal_id       UUID         NOT NULL, -- User or Group ID
  role               VARCHAR(16)  NOT NULL, -- OWNER | EDITOR | COMMENTER | VIEWER
  granted_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (doc_id, principal_id)
);

CREATE TABLE document_versions (
  doc_id             UUID         NOT NULL,
  version_id         UUID         NOT NULL,
  server_seq         BIGINT       NOT NULL, -- Exact op sequence pinned
  snapshot_uri       TEXT         NOT NULL, -- Pinned immutable S3 snapshot
  label              VARCHAR(128),          -- e.g., "Q4 Launch Final"
  created_by         UUID         NOT NULL,
  created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (doc_id, server_seq)
);

CREATE TABLE document_branches (
  branch_id          UUID         PRIMARY KEY,
  parent_doc_id      UUID         NOT NULL, -- Original main document
  branch_doc_id      UUID         NOT NULL, -- Isolated CoW document stream
  base_server_seq    BIGINT       NOT NULL, -- Fork point on parent_doc_id
  status             VARCHAR(16)  NOT NULL, -- OPEN | MERGED | ARCHIVED
  created_by         UUID         NOT NULL
);
```

```sql
-- 2. Durable Operation History (Wide-Column: Cassandra / Bigtable)
-- Partitioned into 10,000-op buckets to avoid unbounded wide partitions
CREATE TABLE document_ops (
  doc_id             UUID,
  seq_bucket         INT,         -- server_seq / 10000
  server_seq         BIGINT,      -- Strictly monotonic per doc_id
  client_id          BIGINT,
  client_op_id       BIGINT,      -- Idempotency key per client
  lamport_clock      BIGINT,      -- Logical clock for CRDT/LWW merges
  actor_user_id      UUID,
  op_payload         BLOB,        -- Compact binary Protobuf / Kiwi encoding
  created_at         TIMESTAMP,
  PRIMARY KEY ((doc_id, seq_bucket), server_seq)
) WITH CLUSTERING ORDER BY (server_seq ASC);
```

---

## 5. API & System Interface Contract

Control-plane APIs use HTTPS REST/gRPC with JWT auth; real-time sync uses a **binary Protobuf/Kiwi WebSocket protocol** to minimize framing overhead and JSON parsing GC pauses.

### 1. Document Bootstrap & Sticky Session Ticket (REST)
```http
GET /v1/documents/{doc_id}/bootstrap
Authorization: Bearer <JWT>
```
**Response (`200 OK`):**
```json
{
  "doc_id": "doc_8841a",
  "role": "EDITOR",
  "acl_epoch": 14,
  "snapshot_seq": 42000,
  "snapshot_url": "https://cdn.example.com/snap/doc_8841a/42000.bin?sig=...",
  "ws_endpoint": "wss://collab-us-east-shard17.example.com/v1/rt/doc_8841a",
  "session_ticket": "eyJhbGciOiJFUzI1NiJ9..."
}
```
*(The client downloads the immutable S3/CDN snapshot in parallel while opening the sticky WebSocket with `last_seq=42000` to stream tail ops `42001..HEAD`.)*

### 2. Real-Time Duplex Sync Protocol (Binary Frames over WSS)
```text
Client -> Server (OP_SUBMIT):
  { type: "OP_SUBMIT", doc_id, client_id: 91, client_op_id: 405,
    base_seq: 42018, lamport_ts: 8821,
    mutations: [ { obj_id: "node_7", prop: "x", val: 342.5 } ] }

Server -> Sender (OP_ACK):
  { type: "OP_ACK", client_op_id: 405, server_seq: 42019 }

Server -> Other 499 Peers (OP_BROADCAST):
  { type: "OP_BROADCAST", server_seq: 42019, client_id: 91,
    lamport_ts: 8821, mutations: [ ... ] }

Client -> Server (PRESENCE_UPDATE — Ephemeral, Unacked, Throttled 15Hz):
  { type: "PRESENCE", cursor: { x: 342, y: 190 }, selection: ["node_7"] }
```
*Idempotency:* `(client_id, client_op_id)` is tracked in a rolling deduplication map on the Collaboration Server. If a flaky mobile connection retransmits `client_op_id: 405`, the server returns the original `OP_ACK(server_seq: 42019)` without double-applying the edit.

### 3. Named Version Checkpoint & Point-in-Time Restore
```http
POST /v1/documents/{doc_id}/versions
Idempotency-Key: ver_doc8841a_q4launch
```
```json
{ "label": "Q4 Launch Hero Banner", "server_seq": 42019 }
```

### 4. Branch Creation & Semantic Merge
```http
POST /v1/documents/{doc_id}/branches/{branch_id}/merge
Idempotency-Key: merge_br99_to_main_v2
```
```json
{
  "resolution_overrides": [
    { "obj_id": "node_7", "prop": "fill", "winner": "BRANCH" }
  ]
}
```

### 5. Mid-Session Access Revocation
```http
DELETE /v1/documents/{doc_id}/permissions/{user_id}
```
*Atomically deletes the permission row, increments `acl_epoch`, and emits a high-priority `ACL_REVOKED` control message to the sticky Collaboration Server owning `doc_id`.*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture isolates **Control Plane metadata/ACLs** from the **Stateful Real-Time Sync Plane**, separating durable operation commits from ephemeral presence fan-out and offloading heavy binary compaction to background workers.

```text
+---------------------------+       +---------------------------+
| Editor A (Browser/Desktop)|       | Editor B..N (Up to 500)   |
| Local OT/CRDT + IndexedDB |       | Local OT/CRDT + IndexedDB |
+-------------+-------------+       +-------------+-------------+
              | WSS / WebTransport                | WSS / WebTransport
              +-----------------+-----------------+
                                v
              +-----------------+-----------------+
              | Edge WS Gateway + Shard Router    |<----+ etcd / Consul
              | (Consistent Hash: doc_id -> Node) |     | (Shard Ring +
              +-----------------+-----------------+     |  Lease Epochs)
                                | (All editors of doc_X land on 1 owner)
                                v
+-------------------------------+-------------------------------+
| Stateful Collaboration Server (Shard Owner for doc_X)         |
| +---------------------------+   +---------------------------+ |
| | Durable Op Actor (doc_X)  |   | Ephemeral Presence Hub    | |
| | - ACL Check & Schema Val  |   | - Coalesced 100ms Batches | |
| | - OT Transform / CRDT App |   | - Drop-Oldest Backpressure| |
| | - Assign server_seq       |   | - NEVER touches WAL/Disk  | |
| +-------------+-------------+   +---------------------------+ |
+---------------+-----------------------------------------------+
                | (1) Sync WAL Append (<3ms)     ^
                v                                | (ACL_REVOKED Push)
+---------------+-------------+      +-----------+--------------+
| Replicated WAL / Raft Group |      | Control Plane (API + DB) |
| (Redis Streams Sync / Raft) |      | Sharded PG / Spanner     |
+-------+-------------+-------+      | (Docs, ACLs, Branches)   |
        | (2) Async   | (3) Every N  +--------------------------+
        |     Flush   |     Ops / 60s
        v             v
+-------+-------+  +--+----------------------+  +---------------+
| Durable Op DB |  | Async Compaction Worker |->| S3 / GCS      |
| (Cassandra /  |  | (Prune Tombstones +     |  | Snapshots +   |
|  Bigtable)    |  |  Build Binary Snapshot) |  | Media Blobs   |
+---------------+  +-------------------------+  +---------------+
```

### Write Path Walkthrough (Live Keystroke / Vector Drag)
1. **Local Optimistic Apply (`< 16ms`):** Editor A types `"a"` or drags `Rect_7` to `x=342`. The local engine mutates the in-memory model immediately so the UI paints at 60 FPS, appends the op to the local IndexedDB unacked queue, and transmits `OP_SUBMIT` over the sticky WebSocket.
2. **Sticky Routing & Validation:** The **Edge WS Gateway** routes the frame directly to the single **Collaboration Server** owning `doc_X`'s hash shard. The server verifies Editor A's in-memory `EDITOR` role, checks `(client_id, client_op_id)` for idempotency, and validates op structure/bounds.
3. **Transform / Merge & Sequence Assignment:** The single-threaded **Durable Op Actor** for `doc_X` either transforms the op against concurrent ops since `base_seq` (OT mode) or merges it into the in-memory scene graph using Lamport clocks (CRDT mode), assigning the next strictly monotonic `server_seq`.
4. **Synchronous WAL Commit (`< 3ms`):** The server appends the ordered op to a **Replicated WAL** (3-node intra-AZ Raft group or sync-replicated Redis Streams) before acknowledging.
5. **ACK & In-Memory Fan-Out (`< 50ms` total):** Once WAL-committed, the server sends `OP_ACK` to Editor A and fans out `OP_BROADCAST` over open WebSockets to all other connected editors (and any Viewer Relays). Asynchronously, the WAL drains to **Cassandra/Bigtable**, and every `N` ops the **Compaction Worker** writes a fresh binary snapshot to **S3**.

### Read / Document Open Path Walkthrough (`< 400ms` Cold Open)
1. Client calls `GET /v1/documents/{doc_id}/bootstrap`. The Control Plane authenticates the JWT, checks `document_permissions` in Postgres/Spanner, and returns a CDN pre-signed URL for `latest_snapshot_uri` (`snapshot_seq = 42000`), plus the sticky `ws_endpoint` and short-lived `session_ticket`.
2. Client fetches the compacted binary snapshot from CDN (`~100ms`, parallelized with WebSocket handshake) and loads it into local RAM.
3. Client connects to the sticky Collaboration Server passing `from_seq = 42000`. The server replays only the small tail delta (`42001..42019`) from its in-memory ring buffer (or Cassandra on cold cache load), marks the client live, and begins streaming real-time ops + presence frames.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture looks clean on a whiteboard, yet five subtle distributed-systems traps will shatter it under real collaborative load. Let's solve each one rigorously.

---

### Deep Dive 1: OT (Jupiter) vs. CRDT (RGA / Yjs + Figma LWW-Property Scene Graph)

#### The Bottleneck & Failure Scenario
Alice and Bob start from the exact same string `"CAT"` (indices `0, 1, 2`). Simultaneously, before either hears from the other:
- Alice inserts `'S'` at index `0` -> expects `"SCAT"`.
- Bob deletes index `2` (`'T'`) -> expects `"CA"`.
If both broadcast raw index operations without conflict resolution, Alice applies `Delete(2)` to `"SCAT"` and deletes `'A'` -> **`"SCT"`**, while Bob applies `Insert('S', 0)` to `"CA"` -> **`"SCA"`**. The replicas **permanently diverge**!

In a **vector editor (Figma/Adobe Express)**, the conflicts are structural: Alice moves `Frame_A` inside `Frame_B` while Bob simultaneously moves `Frame_B` inside `Frame_A` (creating an **infinite cycle** that crashes the renderer!), or both insert a new layer between z-index `1` and `2`.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Peer-to-Peer OT (Decentralized)** | No central server needed. | Requires **TP2** (Transformation Property 2)—notoriously bug-prone and mathematically broken for complex rich text. | Almost never in production. |
| **B. Centralized Server OT (Google Docs Jupiter)** | Only requires simpler **TP1**; tiny memory footprint (no per-char tombstones); server enforces clean linear history & rich-text invariants. | Requires central server to serialize; painful long offline merges (must transform against thousands of ops); complex transform matrix for N×N op types. | **Rich-Text Documents** (Google Docs, Microsoft Word Online). |
| **C. Sequence CRDTs (RGA / Yjs / Fugue)** | Mathematically guaranteed Strong Eventual Consistency (commutative, associative, idempotent); effortless offline & P2P merges. | Tombstone memory overhead (every deleted char needs an ID marker); interleaving edge cases (solved by Fugue/Yjs). | **Offline-First Text, Notes & Hybrid Rich Text** (Notion, Linear, Yjs apps). |
| **D. Hybrid Server-Authoritative Scene Graph CRDT (LWW-Map + Fractional Indexing)** | Property-level LWW merges concurrent Move + Recolor cleanly; simple flat object table; server breaks reparenting cycles & compacts tombstones cleanly. | Not strictly P2P (leverages server for sequence, cycle checks & undo coordination); fractional keys can grow if unbalanced. | **Vector / Canvas Editors** (**Figma, Adobe Express, Miro** — Chosen for Vector). |

#### Concrete Mechanics
1. **How Google Docs Jupiter OT Converges `"CAT"`:**
   - Every client maintains a strict **2-state client/server buffer**: at most **one** unacknowledged op batch in flight to the server (additional local keystrokes are composed locally into a `pending_buffer` while waiting for `OP_ACK`).
   - When the server receives Alice's `Insert('S', 0)` at `seq=1`, it broadcasts it and advances to `seq=1`.
   - When Bob's `Delete(2)` arrives claiming `base_seq=0`, the server sees `base_seq < current_seq` and transforms Bob's op against `seq=1`: `T(Delete(2), Insert('S', 0)) = Delete(3)`.
   - The server applies `Delete(3)` (`"SCAT" -> "SCA"`) at `seq=2`. Meanwhile, Bob receives `Insert('S', 0)` before his own ACK, transforms his local view, and both converge cleanly to **`"SCA"`**!

```text
  Alice ("CAT")               Server ("CAT", seq=0)           Bob ("CAT")
       |                               |                           |
  ins('S',0) -> "SCAT"                 |                      del(2) -> "CA"
       +--- ins('S',0), base=0 ------->|                           |
       |                         seq=1: "SCAT"                     |
       |<-- ACK(seq=1) ----------------+--- ins('S',0), seq=1 ---->|
       |                               |                     T(ins, del):
       |                               |<-- del(2), base=0 --------+ "SCA"
       |                         T(del(2), ins('S',0))             |
       |                           => del(3)                       |
       |                         seq=2: "SCA"                      |
       |<-- del(3), seq=2 -------------+--- ACK(seq=2) ----------->|
  "SCAT" -> "SCA" (CONVERGED)          |                   "SCA" (CONVERGED)
```

2. **How Yjs / RGA Sequence CRDT Converges Without a Transform Matrix:**
   - Every character gets a globally immutable ID `(client_id, clock)` and stores pointers to its `left_origin` and `right_origin` characters at insertion time.
   - Concurrent inserts at the same position are ordered deterministically by comparing origins + `client_id` tie-breaking (YATA/Fugue algorithm prevents character interleaving when two users type full words at the exact same cursor position!).
   - Deletes simply flip a `deleted = true` tombstone bit—making delete idempotent and safe even if delivered out of order.
3. **How Figma / Adobe Express Vector Scene Graph CRDT Works:**
   - **Flat Object Property Map:** Instead of nested JSON blobs (where replacing an object clobbers a teammate's edit), the entire canvas is a flat map: `Map<ObjectID, Map<PropertyName, {value, lamport_ts, client_id}>>`.
     - If Alice edits `(Rect_7, x = 300)` and Bob edits `(Rect_7, fill = "#FF0000")`, they touch disjoint keys—zero conflict!
     - If both edit `(Rect_7, fill)` concurrently, **Last-Write-Wins (LWW)** resolves deterministically by `(max(lamport_ts), max(client_id))`.
   - **Fractional Indexing for Layer Z-Order:** Every child node stores a lexicographic `sort_key` string (e.g., `"a0"`, `"a1"`). Inserting a layer between `"a0"` and `"a1"` assigns `"a0V"`—a single property update with zero array index shifting!
   - **Cycle Prevention on Concurrent Reparenting:** If Alice sets `Frame_A.parent = Frame_B` while Bob sets `Frame_B.parent = Frame_A`, the authoritative Collaboration Server detects the ancestor cycle before committing the second op and **rejects or rolls back** the cycle-forming reparent op, broadcasting a corrective state patch so no client renderer ever enters an infinite loop.

> **Architecture Verdict:** Use a **Hybrid Engine**: **LWW-Property Scene Graph + Fractional Indexing** for vector layers/frames/styles, and **Yjs/Fugue CRDT** (or **Jupiter OT** if pure rich-text Google Docs mode with zero offline CRDT metadata overhead) for text leaf nodes.

---

### Deep Dive 2: Sticky Document Routing, Stateful Collaboration Servers & Zero-Loss Failover

#### The Bottleneck & Failure Scenario
Routing all 500 editors of `doc_X` to one Collaboration Server unlocks `< 50ms` fan-out and lock-free sequencing—but creates three severe failure cliffs:
1. **Node Crash = Data Loss & Disconnect Storm:** If Server 17 dies holding 4,000 open docs in RAM, unpersisted ops vanish and 50,000 clients simultaneously slam the control plane trying to reconnect.
2. **Zombie Leader (Split-Brain):** Server 17 suffers a 10-second GC pause; etcd declares it dead and promotes Server 18 for `doc_X`. Server 17 wakes up and continues accepting ops from stale WebSockets, forking the document history!
3. **Viral Read-Only Document:** A company-wide Google Doc or Figma launch file gets 50 editors and **5,000 live viewers**, saturating Server 17's NIC and event loop.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Stateless WS Nodes + Redis Pub/Sub per Keystroke** | Easy node replacement; no sticky routing. | Every op still needs a centralized lock/sequencer DB round-trip (`+20-40ms`), doubling network hops and failing under 250 ops/s hot-doc contention. | Low-frequency chat/notifications, not 500-editor OT/CRDT. |
| **B. Pure P2P WebRTC Mesh** | Zero server compute cost. | `O(N^2)` connections collapses past ~15 editors; impossible to enforce instant ACL revocation or durable server-side version history. | Small local-first whiteboards (<15 users). |
| **C. Sticky Consistent-Hash Owners + Replicated WAL + Fencing Epochs + Viewer Relays** | `< 50ms` in-memory fan-out; single-writer serialization; `RPO = 0` `< 2s` failover; scales to 5,000+ viewers. | Requires etcd lease management, fencing tokens, and graceful shard handoff during deploys. | **Chosen Approach** (Google Docs / Figma multiplayer engine). |

#### Concrete Mechanics
1. **Virtual Shard Ring + Fencing Epochs:** Hash `doc_id` into **4,096 virtual shards** mapped onto Collaboration Servers via **etcd**. Every shard lease carries a strictly monotonic `lease_epoch` (e.g., `epoch = 42`). Every WAL append and S3 snapshot write includes `lease_epoch`; the WAL rejects any write with `epoch < current_epoch`, mathematically neutralizing split-brain zombie leaders.
2. **Synchronous WAL Replication for `< 2s` Failover:**
   - Each Collaboration Server runs a **3-node intra-AZ Raft group** (or writes synchronously to a multi-AZ replicated **Redis Streams / BookKeeper** WAL) before emitting `OP_ACK`. Append latency is `~2–4ms`.
   - When Server 17 dies, etcd detects missed heartbeats (`~1.5s`), promotes the warm standby (which already tails the shard WAL), increments `lease_epoch = 43`, and updates the Edge WS Router.
   - Clients reconnect with jittered backoff (`200ms–1.5s`), send their `last_acked_seq`, and receive only the missed ops—never noticing the node crash!
3. **Periodic Compaction Snapshots to S3:**
   - Every `1,000 ops` or `60 seconds` of active edits (or on last editor disconnect), an **Async Compaction Worker** reads the previous snapshot + WAL delta, builds a clean binary snapshot (stripping safe tombstones and redundant property overwrites), uploads it atomically to S3, updates `documents.latest_snapshot_seq`, and trims the hot WAL.
4. **Decoupled Viewer Fan-Out Relays:**
   - Read-only `VIEWER` sockets never connect directly to the authoritative **Editor Shard Owner**. Instead, they connect to stateless **Fan-Out Relay** pods that open a *single* upstream subscription per active doc to the Shard Owner—protecting the 500 active editors from 5,000 passive spectators.

```text
  500 Active Editors                   5,000 Read-Only Viewers
         |                                        |
         v                                        v
  [Edge WS Router]                       [Viewer Fan-Out Relays]
         | (Sticky: hash(doc_id))                 ^
         v                                        | (1 Stream per Doc)
  [Shard Owner: Collab Server 17]-----------------+
  (lease_epoch=42, In-Memory Doc)
         |
         +--- Sync Quorum Append (<3ms) ---> [WAL / Raft Standby (AZ-2)]
         |                                          | (Promotes on crash
         +--- Async Snapshot (1K ops) -----> [S3]   |  w/ lease_epoch=43)
```

---

### Deep Dive 3: Offline Editing, Reconnect Convergence & Tombstone Safety

#### The Bottleneck & Failure Scenario
Priya opens a 200-node Figma file or 30-page spec on a plane, loses Wi-Fi for 4 hours, and makes 600 edits. Meanwhile, 10 teammates make 4,000 edits online, delete one of the frames Priya edited, and the Compaction Worker runs 15 times—pruning old WAL entries and tombstones. When Priya lands and reconnects:
1. How do we prevent losing her 600 offline ops or clobbering her teammates' 4,000 ops?
2. What happens if she edited a property on a vector node that someone else deleted 2 hours ago?
3. What if her offline gap is so old that the server compacted away tombstones her CRDT operations depend on?

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Lock Document Read-Only Offline** | Zero merge complexity. | Fails core productivity UX (commutes, flights, flaky hotel Wi-Fi). | Live financial trading screens, not editors. |
| **B. Full-Doc LWW / Conflict Copy (Dropbox Style)** | Trivial backend. | Forces humans to manually reconcile two huge diverging files; terrible collaborative UX. | Binary non-structured files (ZIP, PSD). |
| **C. Local IndexedDB Op Queue + State-Vector Delta Sync (CRDT) / Rebase-on-Reconnect (OT)** | Seamless invisible convergence; preserves all non-conflicting work; bounded reconnect bandwidth. | Requires careful deleted-parent handling and a Tombstone GC retention horizon. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Local Durability (`IndexedDB`):** The client persists `(base_snapshot_bin, last_acked_seq, unacked_local_ops[])` in IndexedDB on every edit batch (debounced 200ms). Even if the browser tab crashes or the laptop reboots offline, zero keystrokes are lost.
2. **Reconnect Handshake & Delta Sync:**
   - On reconnect, the client sends `SYNC_RESUME { last_acked_seq: 42000, state_vector: {...}, pending_op_count: 600 }`.
   - **Small Gap (within hot op retention, e.g., `< 50K ops`):** Server streams missing server ops (`42001..46000`). In **OT mode**, the client transforms its 600 pending ops through the 4,000 server ops locally (rebasing), then submits the transformed batch. In **CRDT mode**, the client merges the 4,000 ops locally using Lamport/origin rules, then sends its 600 ops (stamped with updated `lamport_ts = max(local, server) + 1` where appropriate for intentional local-wins or preserving original HLC).
   - **Deleted-Parent Handling (Vector Scene Graph):** If Priya changed `Rect_7.fill = blue` while offline, and Bob deleted `Rect_7` online, the node's `deleted` tombstone wins (a "Delete-Wins" policy prevents zombie rectangles from popping back onto the canvas unexpectedly), OR if Priya added a brand-new child inside deleted `Frame_2`, the server resurrects or moves the orphaned child to a recovered frame depending on product policy (Figma preserves deleted nodes as tombstones in the flat map so undo works cleanly while keeping them detached from the visible root).
3. **Tombstone Garbage Collection Horizon:**
   - Compaction **never** strips CRDT tombstones newer than a **30-day GC horizon** (only compacts redundant LWW property overwrites, e.g., 500 intermediate drag positions `(x=10..510)` collapse into just `x=510`).
   - If a laptop stays offline for **> 30 days** (past the GC horizon), the server returns `409 SNAPSHOT_REBASE_REQUIRED`: the client downloads the fresh S3 snapshot, runs a 3-way semantic diff against its local IndexedDB snapshot, or saves its stale offline work cleanly as a **new Design Branch** so nothing is silently corrupted or lost.

---

### Deep Dive 4: Ephemeral Presence/Cursors vs. Durable Ops & Collaborative Undo/Redo

#### The Bottleneck & Failure Scenario
Two silent UX killers destroy collaborative tools in production:
1. **Presence Flooding & Head-of-Line (HoL) Blocking:** In a 500-editor session, mouse movements fire at 60Hz. Sending them over the same ordered pipeline as durable keystrokes clogs TCP buffers and causes 2-second typing stalls whenever a user's Wi-Fi drops a single packet.
2. **Broken Global Undo (`Ctrl+Z`):** Alice writes a headline, Bob edits a footer 2 seconds later, and Alice presses `Ctrl+Z`. A naive global undo stack reverts **Bob's footer** instead of Alice's headline! Worse, in a text doc, if Alice inserted `"Hello "` at index `0` and Bob inserted `"World"` at index `6`, simply reversing Alice's old index without transforming can corrupt Bob's text.

#### Trade-Off Matrix (Presence & Awareness Pipeline)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Unified WSS Stream + WAL Persisted** | One code path. | Destroys WAL IOPS; 3.7M cursor msgs/s melts 500-editor docs; TCP HoL blocking stalls typing. | Never. |
| **B. Separate In-Memory Presence Lane over WSS (Coalesced 100ms Frames)** | Works through every corporate firewall (port 443); 750x message reduction; zero WAL writes; drops stale frames under congestion. | Still shares underlying TCP connection unless split onto second socket/stream. | **Baseline Production Choice** (Universal compatibility). |
| **C. WebTransport (HTTP/3 QUIC Unreliable Datagrams) for Presence + WSS for Durable Ops** | True zero HoL blocking (lost cursor packet is dropped, never retransmitted); sub-30ms feel on lossy mobile networks. | Fallback to Option B required for legacy corporate proxies blocking UDP/QUIC. | **Chosen Progressive Upgrade** (WebTransport + WSS fallback). |

#### Concrete Mechanics
1. **Priority Separation & Server-Side Frame Coalescing:**
   - **Client Throttling:** Clients throttle cursor updates to `15–20 Hz` (every 50–66ms) and send deltas only when `(dx, dy)` exceeds 2px, using client-side linear interpolation (lerp) to render silky 60 FPS remote cursors.
   - **Server Coalescing Ring:** The Collaboration Server's **Ephemeral Presence Hub** keeps an in-memory `Map<user_id, LatestPresence>` per document (no history, overwrite-in-place). Every `100ms`, a timer packs only the changed cursors into **one** compact binary `PRESENCE_BATCH` frame and broadcasts it. Under CPU/socket backpressure (e.g., slow consumer buffer > 64 KB), presence frames are **immediately dropped**—durable `OP_BROADCAST` frames always take strict priority!
2. **Collaborative Per-User Undo/Redo (Local Inverse Operations):**
   - Undo is **strictly per-user**, stored in each client's local session `undo_stack` and `redo_stack` (never a shared server stack).
   - **In OT (Google Docs):** When Alice types `op_A = Insert("Hi", 0)`, she stores its inverse `inv_A = Delete(0, 2)` on her local `undo_stack`. Every time a remote op `op_B` arrives from Bob (e.g., `Insert("!", 0)`), Alice transforms every pending inverse on her `undo_stack` against `op_B` (`inv_A` shifts to `Delete(1, 2)`). When Alice hits `Ctrl+Z`, she submits `Delete(1, 2)` as a **brand-new forward operation**—leaving Bob's `"!"` completely untouched!
   - **In CRDT / Vector Scene Graph (Yjs & Figma):**
     - *Text (Yjs `UndoManager`):* Groups Alice's typing within a 500ms capture window into a single undo item recording the exact unique CRDT item IDs `(client_id, clock_range)` Alice inserted or deleted. Pressing `Ctrl+Z` tombstones *only* Alice's inserted IDs (or resurrects Alice's deleted IDs), regardless of how many characters Bob inserted around them.
     - *Vector Properties (Figma):* Alice's undo entry stores `(obj_id, prop: "x", before: 100, after: 340)`. Pressing `Ctrl+Z` emits a **new forward LWW op** setting `(obj_id, prop: "x", val: 100)` with a **fresh higher `lamport_ts`** (only skipping properties that another collaborator explicitly overwrote after Alice, or alerting/applying cleanly per Figma's "undo only your last value" semantics).

```text
  [Editor A Client]
     |-- Durable Ops (Reliable Stream) ---> [Durable Op Actor] -> WAL
     |-- Presence (15Hz, UDP Datagram) ---> [Presence Hub] (Drop-Oldest)
     |                                           | (100ms Coalesced Batch)
     v                                           v
  Local Undo Stack (Only Alice's Ops!):  [Single Batch Frame -> 499 Peers]
   1. Record inverse / item_ids / before_val
   2. On Ctrl+Z -> Emit NEW forward op (new server_seq / lamport_ts)
   3. Never reverts Bob's concurrent edits!
```

---

### Deep Dive 5: Version History, Branching & Instant Mid-Session Access Revocation

#### The Bottleneck & Failure Scenario
Two enterprise requirements separate consumer demos from Adobe/Google/Figma production systems:
1. **Non-Blocking Version History & Design Branching:** Teams need to scrub backward through 6 months of edit history ("Restore Tuesday 2:15 PM") and spin up parallel Design Branches (like Git for Figma) without duplicating 500 MB of embedded images or locking `main` while reviewing.
2. **The "Fired Employee" Mid-Session Revocation Hole:** An admin revokes Mallory's Edit access at 10:00:00 AM. Mallory already passed the HTTP bootstrap check at 9:00 AM and holds an open WebSocket directly to Collaboration Server 17. If permissions are only verified at handshake or via a 15-minute JWT expiry, Mallory has 15 full minutes to delete the entire document or scrape live updates!

#### Trade-Off Matrix (Mid-Session Access Revocation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Short-Lived JWTs (5–15 min Re-Auth)** | Stateless; zero control-plane push infra. | Leaves a 5–15 min security exposure window; fails enterprise SOC2/ISO audits. | Consumer apps with low security bar. |
| **B. Query Postgres ACL DB on Every Op** | Always 100% strongly consistent. | Adds 5–15ms latency per keystroke and hammers Postgres with 10M QPS! | Unusable at scale. |
| **C. In-Memory Session ACL Map + Event-Driven Control Push (`ACL_REVOKED`) + Epoch Fencing** | Sub-ms op validation (0 DB hits on hot path); revokes active sockets in `< 200ms`; handles downgrades (`Editor -> Viewer`) cleanly. | Requires reliable control bus + fallback periodic epoch heartbeat (`30s`) in case a push message drops. | **Chosen Approach** (Enterprise SaaS standard). |

#### Concrete Mechanics
1. **Continuous Version History (Time-Travel Without Bloat):**
   - Every periodic S3 Compaction Snapshot (`seq = 1000, 2000, ...`) is immutable and kept on a tiered retention schedule (e.g., hourly for 7 days, daily for 90 days, forever for explicitly **Named Versions**).
   - To preview `doc_X` at `server_seq = 42350`, a stateless **History Replay Service** fetches the nearest prior snapshot (`seq = 42000`) from S3 and replays only 350 ops (`42001..42350`) from Cassandra in `< 50ms`.
   - Clicking **"Restore Version 42350"** never rewrites or truncates history (which would break all connected clients' state vectors!). Instead, it computes the **forward delta** transforming `HEAD -> State(42350)` and commits it as a normal forward op at `seq = HEAD + 1`—so restoration itself is real-time, undoable, and non-destructive!
2. **Lightweight Copy-on-Write Design Branching:**
   - Creating a branch inserts a single row in `document_branches` pointing to `(parent_doc_id, base_server_seq = 42000)` and initializes a new `branch_doc_id` starting from the immutable S3 snapshot at `42000` (zero asset copying—media blobs are SHA-256 content-addressed).
   - **3-Way Semantic Merge:** When merging `Branch` back into `Main`, the Merge Engine loads three states: `Base (seq 42000)`, `Main (HEAD)`, and `Branch (HEAD)`. For every `ObjectID` and `Property`:
     - Changed only in `Branch` -> Auto-apply to `Main`.
     - Changed only in `Main` -> Keep `Main`.
     - Changed in **both** with different values -> Surface visual side-by-side Conflict Picker to the designer.
   - Once resolved, the server emits one atomic merge op batch onto `Main` so live editors see the merged components appear smoothly.
3. **Instant Mid-Session Revocation Flow (`< 200ms`):**

```text
  Admin -> DELETE /permissions/mallory
               |
               v
  [Control Plane: Postgres TX]
   1. Delete permission row
   2. Increment doc.acl_epoch (14 -> 15)
   3. Insert Outbox: ACL_CHANGED(doc_X, mallory, NONE, epoch=15)
               |
               v (Low-Latency Pub/Sub Control Bus -> Shard Owner 17)
  [Collab Server 17 (In-Memory ACL Map)]
   1. Update acl_epoch=15; remove mallory from active_editors
   2. Drop any unacked ops in queue from mallory
   3. Send WS Close(4403: ACCESS_REVOKED) + terminate TCP socket
   (Fallback: 30s lightweight acl_epoch heartbeat catches dropped pushes)
```
If Mallory is downgraded from `EDITOR` to `VIEWER` rather than fully revoked, Server 17 flips her socket capability flag in-memory—she stops being able to submit `OP_SUBMIT` frames immediately while her read stream continues uninterrupted.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Collab Server Crash / OOM** | Active editors lose unpersisted ops; reconnect storm hits DB. | Sync WAL/Raft ensures `RPO = 0` for ACKed ops; etcd promotes standby in `< 2s` with `lease_epoch + 1`; clients reconnect with **exponential backoff + jitter** and resend IndexedDB unacked ops (idempotently deduplicated). |
| **Split-Brain Network Partition** | Two servers accept ops for `doc_X`, permanently forking document state. | **Strict Fencing Epochs** (`lease_epoch`) enforced on every WAL append and S3 snapshot write; partitioned old leader fails its next WAL append (`EPOCH_STALE`), immediately closes all client sockets, and yields. |
| **Silent Client/Server Divergence Bug** | One client sees garbled text or ghost shapes while teammates see another state. | **Periodic State Checksum Verification:** Every 50 ops (or 30s), server piggybacks a lightweight deterministic hash (CRC32/xxHash of canonical doc state). On mismatch, client emits a P1 telemetry dump and transparently reloads the authoritative snapshot. |
| **Viral Hot Document (500 Editors + 5K Viewers)** | Single Collaboration Server CPU/NIC hits 100%, starving co-located docs on the same shard. | **Dynamic Hot-Doc Split & Isolation:** Shard coordinator detects high CPU/msg rate on `doc_X` and live-migrates `doc_X` to a dedicated single-tenant Collab Pod; all `VIEWER` sockets offload to stateless **Viewer Fan-Out Relays**. |
| **Poison-Pill / Malicious Oversized Op** | A malformed op crashes the server actor or freezes all 500 client tabs. | Server enforces strict **op schema validation**, payload size caps (e.g., max 1 MB/op), max node/character limits per doc, and per-client token-bucket op rate limits before WAL commit. |

### Resiliency & Safety Controls
- **Graceful Degradation (Presence Load Shedding):** Under cluster saturation or hot-doc bursts, the Collaboration Server progressively degrades non-essential lanes first: (1) reduce presence broadcast rate from `10 Hz -> 2 Hz`, (2) drop cursor updates completely while keeping selections, (3) batch `OP_BROADCAST` frames into `50ms` coalesced windows—preserving edit durability and convergence above all else.
- **Zero-Downtime Rolling Deploys (Graceful Shard Handoff):** Before draining a Collaboration Server for a deploy, the server flushes a clean compaction snapshot, hands off the shard lease to a warm replacement pod, and sends a `WS_MIGRATE(new_endpoint)` hint so clients seamlessly open a parallel socket to the new owner before closing the old one (`0ms` perceived downtime).
- **Bulkheads:** Isolate high-compute background jobs (**Compaction Workers**, **PDF/PNG Export**, **History Replay**, **Branch Merge**) into separate worker pools so exporting a 4K Figma artboard never competes for CPU with live `< 50ms` keystroke fan-out.

### Observability & Security
- **Golden SLIs & P0 Alerts:**
  - *Correctness (P0):* `state_checksum_mismatch_rate` (must be `~0`), `wal_sequence_gap_count` (`0`), `cycle_detection_reject_count`, `acl_revocation_e2e_latency_p99` (`< 500ms`).
  - *Latency & Health:* `op_ack_latency_p99` (`< 50ms`), `op_fanout_e2e_p99` (`< 150ms`), `cold_doc_open_p99` (`< 400ms`), `wal_commit_p99` (`< 5ms`), `presence_drop_rate`, and per-shard RAM utilization.
- **Security & Compliance:** Encrypt all S3 snapshots and Cassandra op payloads using **envelope encryption** (per-organization KMS Customer-Managed Keys / BYOK for enterprise tenants). Never log raw document text or vector strings in application traces—log only `(doc_id, server_seq, client_id, op_type, byte_size)`.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why can't we use wall-clock timestamps (`Date.now()`) for LWW conflict resolution in a Figma-style vector editor?**
> Client device clocks suffer from severe skew (minutes or hours off, NTP step-backs, manual tampering). A user whose laptop clock is 10 minutes fast would silently win *every* LWW conflict and overwrite teammates' fresh edits for 10 minutes! Instead, use **Lamport Clocks** (or **Hybrid Logical Clocks — HLC**): on every received op, update `local_clock = max(local_clock, remote_clock) + 1`, breaking exact ties deterministically by `client_id`. This guarantees causal monotonicity regardless of wall-clock drift.

**Q2: How do you handle massive bulk operations like "Find & Replace All" (50,000 replacements) or pasting a 10,000-node vector artboard without freezing all 500 collaborators?**
> Never emit 50,000 individual WebSocket frames! Encode bulk edits as a single **compressed atomic transaction envelope** (using run-length encoding / structural sub-tree binary blobs) with a single `server_seq` range. On the server, apply the transaction atomically (enforcing max transaction size limits); on receiving clients, yield to the browser main thread across `requestAnimationFrame` chunks (or apply inside a **Web Worker / WASM** sync engine) so the 60 FPS UI never freezes.

**Q3: How do you support global multi-region editing (e.g., Tokyo and San Francisco editing the exact same doc) without ruining typing feel?**
> First, **local optimistic rendering** completely hides the ~120ms trans-Pacific RTT from the typist—local keystrokes still appear in `< 16ms`. Second, keep a **single authoritative home region per document** (avoiding multi-master cross-region OT, which introduces complex split-brain latency), placing the doc in the region nearest its active editors' "gravity center" and routing remote users over private cloud backbone edge POPs (Anycast -> nearest edge -> persistent backbone tunnel to home region). When a follow-the-sun team shifts (San Francisco goes offline, Tokyo takes over), the coordinator migrates the doc's home shard cleanly during idle handoff.

**Q4: How do you prevent Fractional Indexing strings (`"a0V..."`) from growing megabytes long when users repeatedly drag or insert layers between the same two siblings?**
> Use a high-radix alphabet (Base-62 or Base-95) and apply slight random jitter when picking midpoints so concurrent inserts rarely collide on identical keys. Track max key length per parent container: if any sibling's `sort_key` exceeds a threshold (e.g., 32 bytes), the authoritative Collaboration Server triggers a single lightweight **Rebalance Op** (during idle/compaction) that reassigns clean 2-byte keys (`"a0", "a1", "a2"...`) to all children of that parent atomically.

**Q5: How do you sync heavy binary media (4K PNGs, custom fonts, videos) dropped onto a collaborative canvas without choking the real-time op pipeline?**
> Enforce strict **Metadata-vs-Blob separation**. When Alice drags a 25 MB PNG onto the canvas, the client immediately hashes it (SHA-256), renders the local blob URL optimistically, uploads the binary directly to **S3 via a pre-signed URL** (deduplicated by content hash), and sends only a tiny **100-byte CRDT op** containing `{ type: "IMAGE", asset_hash: "sha256:9f8a...", width: 3840, height: 2160 }`. Teammates receive the op in `< 50ms`, render a low-res blurhash placeholder immediately, and stream the full image from the nearest **CDN edge**.

**Q6: What if a user has two tabs open to the same document on the same laptop and edits offline in both?**
> Never tie `client_id` to `user_id`! Assign a globally unique, monotonic `client_id` per **tab / local replica session** (or coordinate multiple same-origin tabs through a single browser **`SharedWorker` / BroadcastChannel** backed by one shared IndexedDB + WebSocket connection). Using unique `client_id`s per replica guarantees CRDT item IDs `(client_id, clock)` and OT idempotency keys `(client_id, client_op_id)` never collide even when the same human edits across laptop, iPad, and two browser tabs simultaneously.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Sync Engine** | **Hybrid:** **Jupiter OT** (pure rich text, zero tombstones, TP1) vs. **Yjs/Fugue CRDT** (offline-first text) + **LWW-Property Flat Map & Fractional Indexing** (Figma/Adobe vector scene graphs + server cycle prevention). |
| **Routing & State** | **Sticky Consistent Hashing** (`doc_id -> 1 of 4,096 virtual shards` via etcd) puts all 500 editors on 1 stateful Collab Server (`< 50ms` in-memory fan-out); offload 5,000+ viewers to **Viewer Fan-Out Relays**. |
| **Durability & Failover** | **Sync Replicated WAL / Intra-AZ Raft** (`< 3ms`, `RPO = 0`) + monotonic **`lease_epoch` fencing** (kills zombie leaders); warm standby promotes in `< 2s`. |
| **Storage & Compaction** | **Postgres/Spanner** (ACID Metadata/ACLs/Branches) + **Cassandra/Bigtable** (partitioned op log) + **S3 Compaction Snapshots** (every 1K ops/60s -> `< 400ms` cold opens, 20x storage savings). |
| **Presence vs. Durable** | Strict lane separation: durable ops on reliable ordered WSS + WAL; cursors throttled `15Hz`, sent via **WebTransport UDP / unpersisted WSS**, **coalesced into 100ms batches**, drop-oldest under load. |
| **Offline & Reconnect** | Local **IndexedDB** op queue; reconnect sends `last_acked_seq` / State Vector for delta merge; **30-day Tombstone GC horizon** (older clients rebase cleanly or branch). |
| **Collaborative Undo** | Strictly **per-user local undo stack** emitting **new forward inverse ops** (transformed in OT; item-ID toggled in Yjs; new higher Lamport clock in LWW)—never reverts teammates' edits. |
| **History, Branch & ACL** | **Versions:** immutable S3 snapshot + op replay (restore = forward delta). **Branches:** CoW pointers + 3-way property merge. **Revocation:** Postgres Outbox -> Push `ACL_REVOKED` -> `< 200ms` WS kill. |
