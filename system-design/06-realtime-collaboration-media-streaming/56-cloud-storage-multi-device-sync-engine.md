# Design a Cloud Storage & Multi-Device Sync Engine with Conflict Resolution

> **Target Context:** Cloud Storage & Device Sync (Apple iCloud, Google Drive, Adobe Creative Cloud, Microsoft OneDrive, Amazon Drive)

---

## 1. Problem Overview & Core Architectural Tension

A Cloud Storage & Multi-Device Sync Engine continuously mirrors a hierarchical filesystem across billions of laptops, phones, tablets, and web browsers—supporting instant offline edits, resumable multi-gigabyte uploads, selective on-demand hydration, shared team folders, and lossless multi-device convergence. Unlike a simple web file-upload portal, a sync engine must behave like a **distributed, offline-capable filesystem** running atop unreliable mobile networks, diverse OS kernels (macOS, Windows, iOS, Android), and exabyte-scale object storage.

Three core architectural tensions make this system notoriously hard at scale:

1. **Bandwidth & Storage Efficiency vs. Metadata Complexity (Chunking & Dedup):** Editing 10 KB inside a 2 GB Premiere Pro project or Keynote deck cannot trigger a 2 GB re-upload—nor can we store 50 million identical copies of the same viral PDF across 1.5B users. Yet slicing files into content-defined blocks multiplies metadata pointers, creates nasty garbage-collection races, and collides head-on with zero-knowledge encryption.
2. **Offline-First Local Speed vs. Global Tree Consistency (Conflicts & Cycles):** Users edit files on airplanes and reorganize folders simultaneously across devices. Local saves must feel instantaneous (`0 ms`), yet reconciling concurrent edits and concurrent directory moves (`Move(A -> B)` vs. `Move(B -> A)`) risks silent overwrites, orphaned subtrees, or cyclic directory graphs that crash OS filesystems.
3. **Real-Time Multi-Device Freshness vs. Battery & Thundering Herds:** Saving a file on a MacBook should appear on an iPhone and across a 500-person shared drive within `< 2s`. Maintaining live push channels for 300M concurrent devices—without draining mobile batteries or causing sync storms when a mega-folder updates—requires cleanly separating lightweight invalidation pings from cursor-based delta pulls.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Hierarchical Namespace & File Lifecycle:** Create, edit, rename, move, delete, and restore files/folders across arbitrary directory depths with 30-day version history and trash recovery.
2. **Delta Sync & Resumable Transfers:** Upload and download only modified file blocks across flaky Wi-Fi/5G connections, with full offline edit queueing and automatic catch-up on reconnect.
3. **Real-Time Multi-Device Sync & On-Demand Placeholders:** Propagate changes across all linked devices within seconds; support "Files On-Demand" / "Optimize Storage" sparse stubs that hydrate chunks transparently on read.
4. **Shared Folders & Collaborative Drives:** Share folders with granular ACLs (`OWNER`, `EDITOR`, `VIEWER`) that mount cleanly inside each collaborator's filesystem and stay in sync.
5. **Deterministic Conflict Resolution & Tree Integrity:** Guarantee zero silent data loss on concurrent edits and guarantee a strictly cycle-free directory tree under concurrent moves.
6. **Optional End-to-End Encryption (E2EE / Zero-Knowledge):** Support opt-in client-held encryption keys (like Apple iCloud Advanced Data Protection) where servers cannot read file contents or filenames.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Durability (Top Priority)** | **99.999999999% (11 nines)** on committed file blocks via erasure coding + geo-replication; **RPO = 0** on committed metadata. |
| **Consistency Model** | **Strong linearizability** per namespace/drive for metadata commits and tree invariants; **eventual consistency (`< 2s` p99)** across online devices. |
| **Scale** | **1.5B total users**, **500M DAU**, **~150M–300M concurrently online devices**, **Exabyte-scale (EB)** object storage. |
| **Availability** | **99.99%** for metadata reads & chunk downloads; **99.95%** for sync commits; offline local reads/writes work at **100%** availability. |
| **Latency** | Metadata commit: `< 150ms` p99; delta notification wakeup: `< 2s` p99; first-byte chunk download: `< 100ms` via edge CDN. |
| **Security & Privacy** | TLS 1.3 in transit; AES-256-GCM envelope encryption at rest; short-lived signed blob URLs; optional zero-knowledge E2EE mode. |

### Out of Scope
- Real-time character-level collaborative text editing (Google Docs OT/CRDT—we sync filesystem trees and binary/opaque files).
- Full server-side media transcoding pipelines (4K adaptive HLS streaming).
- Enterprise eDiscovery/DLP content scanning workflows (noted only where E2EE creates trade-offs).

---

## 3. Back-of-the-Envelope Estimations

Assume **iCloud / Google Drive / OneDrive** scale: **1.5B total users**, **500M DAU**, averaging **3 linked devices/DAU** (**150M avg / 300M peak** concurrent online devices).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Metadata Write QPS** | 500M DAU × 20 sync commits/day = 10B/day | **~115K avg, ~350K peak QPS** |
| **Metadata Read / Delta QPS** | 500M DAU × 80 delta/listing reads/day = 40B/day | **~460K avg, ~1.4M peak QPS** |
| **Daily Raw Block Writes** | 500M DAU × 50 MB raw edits/day | **~25 PB/day raw** |
| **Daily Net Stored Blocks** | ~60% savings from FastCDC delta + dedup (40% net) | **~10 PB/day net** |
| **5-Year Net Storage** | 10 PB/day × 365 × 5 = 18.25 EB; `12+4` EC (1.33x) | **~18.3 EB net (~24.3 EB raw)** |
| **Metadata DB Footprint** | 1.5B users × 2,000 nodes × 500 B + revision logs | **~3 PB metadata** |
| **Block Bandwidth** | 10 PB/d ingress; 3:1 multi-device read fan-out | **~2.8 Tbps in / ~8.4 Tbps out** |
| **Live Push Connections** | 300M peak devices (200M mobile APNs/FCM + 100M WS) | **~1,000 WS gateways (100K/node)** |

### Architectural Implications
- **Strict Control Plane vs. Data Plane Separation:** Proxying **11+ Tbps** of file bytes through metadata application servers would melt CPU and network NICs. Clients must upload and download encrypted chunks **directly** to/from the Object Store and Edge CDN via short-lived **Pre-Signed URLs**; the Control Plane handles only tiny KB-sized hashes and tree pointers.
- **Namespace-Sharded Metadata (Not File-Sharded):** At **3 PB** and **350K write QPS**, metadata must be sharded. Sharding by `node_id` would make folder moves and per-drive revision logs distributed 2PC nightmares. Sharding by **`namespace_id`** (one personal drive or one mountable shared folder) keeps every tree move, cycle check, and journal append inside a **single-shard ACID transaction**.
- **Erasure Coding + Chunk Dedup is Existential:** Storing 18.3 EB with naive 3x replication requires **55 EB** of raw disk—wasting hundreds of millions of dollars per year. Reed-Solomon **`12+4` erasure coding** (1.33x overhead) plus **content-defined chunking** cuts physical storage by >60% while delivering 11 nines of durability.

---

## 4. Core Entities & Data Model

The core design insight is decoupling **Tree Topology** (`nodes`), **Immutable File Content** (`file_revisions` -> ordered `chunk_hashes`), and **Sync Ordering** (`namespace_journal` -> monotonically increasing `seq_id` per namespace).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Namespace Tree, Revisions, ACLs, Sync Journal** | **Sharded MySQL/Postgres (Vitess/Citus) or Spanner** (sharded by `namespace_id`) | Single-shard ACID transactions for atomic commits, unique `(parent_id, name)` constraints, cycle checks, and gap-free monotonic `seq_id` cursors. |
| **Immutable File Chunks (1–8 MB)** | **Erasure-Coded Object Store** (S3 / Colossus / CloudKit) + **Edge CDN** | Exabyte-scale durability (11 nines), cheap `12+4` storage overhead, direct client pre-signed PUT/GET offloads app servers. |
| **Chunk Dedup & GC Index** | **Distributed KV Store** (FoundationDB / Spanner / RocksDB) | High-QPS point lookups by `(dedup_scope, sha256_hash)` during `chunks:prepare` and background mark-and-sweep GC. |
| **Live Notification Routing** | **Redis Cluster / Gateway Registry** | Ephemeral mapping of `namespace_id -> subscribed WS gateways & APNs/FCM tokens`; rebuilt automatically on reconnect. |
| **Local Client Index** | **Embedded SQLite (WAL mode)** | Crash-safe ACID local state on desktop/mobile tracking local inode, synced `rev_id`, `delta_cursor`, and pending upload chunks. |

### Concrete Schema Outline (Sharded by `namespace_id`)

```sql
-- 1. Namespace Tree Nodes (Mutable topology; unique sibling names)
CREATE TABLE nodes (
  namespace_id   UUID         NOT NULL, -- Shard Key (drive or shared folder)
  node_id        UUID         NOT NULL, -- Immutable across renames & moves!
  parent_id      UUID,                  -- NULL for namespace root
  name           VARCHAR(255) NOT NULL, -- Plaintext or encrypted blob in E2EE
  node_type      SMALLINT     NOT NULL, -- 1=FILE, 2=FOLDER, 3=MOUNT_POINT
  current_rev_id UUID,                  -- Points to head file_revisions row
  mount_ns_id    UUID,                  -- Target namespace_id if MOUNT_POINT
  is_deleted     BOOLEAN      NOT NULL DEFAULT FALSE,
  tree_epoch     BIGINT       NOT NULL DEFAULT 1, -- Bumped on folder moves
  updated_seq    BIGINT       NOT NULL, -- Latest namespace_journal.seq_id
  PRIMARY KEY (namespace_id, node_id)
);
CREATE UNIQUE INDEX idx_unique_active_name
  ON nodes (namespace_id, parent_id, name) WHERE is_deleted = FALSE;

-- 2. File Revisions (Append-only content snapshots; powers 30-day history)
CREATE TABLE file_revisions (
  namespace_id     UUID        NOT NULL,
  node_id          UUID        NOT NULL,
  rev_id           UUID        NOT NULL,
  parent_rev_id    UUID,                 -- Previous rev (conflict lineage!)
  version_vector   JSONB       NOT NULL, -- {"dev_mac": 4, "dev_ipad": 2}
  size_bytes       BIGINT      NOT NULL,
  content_hash     BYTEA       NOT NULL, -- Merkle root of ordered chunk hashes
  chunk_manifest   BYTEA       NOT NULL, -- Compressed ordered [sha256_1..N]
  enc_dek_wrapped  BYTEA       NOT NULL, -- File DEK wrapped by KMS or User Key
  created_by_dev   UUID        NOT NULL,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (namespace_id, node_id, rev_id)
);

-- 3. Monotonic Sync Journal (Drives O(delta) cursor sync across all devices)
CREATE TABLE namespace_journal (
  namespace_id   UUID        NOT NULL,
  seq_id         BIGINT      NOT NULL, -- Strictly monotonic per namespace_id
  node_id        UUID        NOT NULL,
  op_type        SMALLINT    NOT NULL, -- 1=CREATE, 2=EDIT, 3=MOVE, 4=DELETE
  rev_id         UUID,                 -- Snapshot at this event
  actor_dev_id   UUID        NOT NULL,
  client_op_id   UUID        NOT NULL, -- Idempotency key for safe retries
  created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (namespace_id, seq_id),
  UNIQUE (namespace_id, client_op_id)  -- Prevents duplicate journal commits!
);

-- 4. Chunk Index (Distributed KV; keyed by dedup_scope + sha256)
-- Key:   (dedup_scope_id, chunk_sha256)
-- Value: { object_key, size_bytes, state: COMMITTED|PENDING,
--          lease_expires_at, last_referenced_epoch }
```

> **Why `node_id` is immutable across renames and moves:** Identifying files by path (`/Docs/report.pdf`) causes catastrophic sync bugs when one device renames a folder while another edits a file inside it. Keying everything by immutable `node_id` lets both operations merge cleanly without re-uploading a single byte.

---

## 5. API & System Interface Contract

All APIs authenticate via short-lived OAuth/JWT tokens carrying `(user_id, device_id)`. Every mutating endpoint enforces retry safety via `Idempotency-Key` (`client_op_id`).

### 1. Prepare Chunk Upload (Deduplication Check + Pre-Signed URLs)
```http
POST /v1/namespaces/{ns_id}/chunks:prepare
Authorization: Bearer <jwt>
```
**Request:**
```json
{
  "chunks": [
    {"sha256": "9f86d0...a1", "size_bytes": 4194304},
    {"sha256": "4b2277...c9", "size_bytes": 3145728}
  ]
}
```
**Response (`200 OK`):**
```json
{
  "existing_hashes": ["9f86d0...a1"],
  "upload_targets": [
    {
      "sha256": "4b2277...c9",
      "put_url": "https://blob-edge.cloud/chunks/4b2277...?sig=...&exp=900",
      "required_headers": {"x-amz-checksum-sha256": "4b2277...c9"}
    }
  ]
}
```
*(Client skips uploading `9f86d0...a1` entirely and PUTs only `4b2277...c9` directly to the Object Store.)*

### 2. Atomic File Metadata Commit (Optimistic Concurrency Control)
```http
POST /v1/namespaces/{ns_id}/nodes/{node_id}:commit
Idempotency-Key: op_dev_mac_88219a
```
**Request:**
```json
{
  "base_rev_id": "rev_0010",
  "chunk_hashes": ["9f86d0...a1", "4b2277...c9"],
  "size_bytes": 7340032,
  "enc_dek_wrapped": "base64(...)",
  "version_vector": {"dev_mac": 5, "dev_ipad": 2}
}
```
**Response (`200 OK`):** `{"rev_id": "rev_0011", "seq_id": 98413}`
**Conflict Response (`409 Conflict`):** `{"error": "REV_MISMATCH", "head_rev_id": "rev_0012", "head_seq_id": 98412}` *(Client never overwrites blindly; it invokes deterministic conflict resolution.)*

### 3. Atomic Folder Move / Rename (Cycle-Checked)
```http
POST /v1/namespaces/{ns_id}/nodes/{node_id}:move
Idempotency-Key: op_dev_mac_88220b
```
**Request:** `{"new_parent_id": "node_folder_b", "new_name": "Design", "expected_tree_epoch": 17}`
*(Server checks ancestor lineage under a namespace move lock; returns `409 TREE_CYCLE_CONFLICT` if moving `node_id` under its own descendant.)*

### 4. Cursor-Based Delta Sync (Stateless Pull)
```http
GET /v1/namespaces/{ns_id}/delta?cursor=98400&limit=500
```
**Response (`200 OK`):**
```json
{
  "entries": [
    {"seq_id": 98413, "op": "EDIT", "node_id": "n_91", "rev_id": "rev_0011",
     "parent_id": "n_10", "name": "budget.xlsx", "chunk_hashes": ["9f86..."]}
  ],
  "next_cursor": 98413,
  "has_more": false
}
```

### 5. Lightweight Change Invalidation Push (WebSocket / Long-Poll / APNs)
```json
{"type": "NS_INVALIDATE", "ns_id": "ns_42", "latest_seq": 98413}
```
*(Carries zero file metadata—just a 64-byte signal telling online devices that their local `delta_cursor` is behind.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline design splits cleanly into the **Local Client Engine**, the **Metadata Control Plane** (sharded ACID tree + monotonic journal + lightweight notification push), and the **Blob Data Plane** (direct pre-signed chunk transfers + erasure-coded object storage + CDN).

```text
+---------------------------------------------------------------------------+
|                         CLIENT SYNC ENGINE                                |
| [OS Watcher: FSEvents/inotify] -> [FastCDC Chunker] -> [Local SQLite DB]  |
+------------------+-------------------------------------+------------------+
                   | (1) Control Plane (KB JSON/gRPC)    | (2) Data Plane
                   v                                     |     (MB Chunks)
+------------------+------------------+                  |
|      API Gateway / Auth / Quota     |                  |
+--------+---------------------+------+                  |
         |                     |                         v
         v                     v               +---------+------------------+
+--------+---------+  +--------+----------+    |   Edge CDN / Pre-Signed    |
| Metadata & Sync  |  | Notification GW   |    |   Blob Upload/Download     |
| Service          |  | (WS / Long-Poll / |    +---------+------------------+
+---+----------+---+  |  APNs / FCM Push) |              |
    |          |      +--------+----------+              v
    |          |               ^               +---------+------------------+
    v          |               | (Invalidation)|  Erasure-Coded Object      |
+---+--------+ |      +--------+----------+    |  Store (12+4 RS, 11 9s)    |
| Chunk Dedup| |      | Kafka Change Bus  |    +---------+------------------+
| KV Index   | |      +--------+----------+              ^
+------------+ |               ^                         |
               v               | (Transactional Outbox)  |
        +------+---------------+------+        +---------+------------------+
        | Sharded Metadata DB         |        | Async Mark-and-Sweep GC    |
        | (nodes, revisions, journal) |------->| & Bit-Rot Integrity Scrubber
        | Sharded by namespace_id     |        +----------------------------+
        +-----------------------------+
```

### Write Path Walkthrough (Delta Upload & Atomic Commit)
1. **Local Change Detection:** User saves `budget.xlsx`. The OS filesystem watcher (`FSEvents` on macOS, `ReadDirectoryChangesW` on Windows, `inotify` on Linux) notifies the local sync daemon, which debounces rapid editor writes (e.g., 300ms settle window).
2. **Content-Defined Chunking:** The client runs **FastCDC** over the file, computes SHA-256 hashes of every 1–8 MB chunk, diffs against the file's previous chunk manifest in **Local SQLite**, and isolates only the changed chunks.
3. **Dedup Check & Direct Data-Plane Upload:** Client calls `chunks:prepare` with the changed hashes. The Metadata Service checks the **Chunk Dedup KV Index** and returns pre-signed `PUT` URLs strictly for missing chunks. The client encrypts and uploads those missing chunks in parallel directly to the **Erasure-Coded Object Store** (verifying `x-amz-checksum-sha256`).
4. **Atomic Control-Plane Commit:** Once all chunks succeed, the client calls `nodes/{id}:commit` with `base_rev_id` and the complete ordered `chunk_hashes`. Inside one shard-local ACID transaction, the Metadata Service verifies `current_rev_id == base_rev_id`, inserts `file_revisions`, updates `nodes.current_rev_id`, appends a monotonic `seq_id` to `namespace_journal`, and writes an outbox event to **Kafka**.
5. **Lightweight Fan-Out:** Notification workers consume Kafka, coalesce bursts, and emit `{ns_id, latest_seq}` to all online devices subscribed to `ns_id` via WebSocket, long-poll, or APNs/FCM silent push.

### Read Path Walkthrough (Multi-Device Delta Pull & Hydration)
1. **Wake-Up & Cursor Pull:** Device B receives `{ns_id, latest_seq: 98413}`. Seeing its SQLite `delta_cursor` is `98400`, it calls `GET /delta?cursor=98400`.
2. **Delta Block Diff:** Device B receives the new `chunk_hashes` for `budget.xlsx`, diffs them against chunks it already holds locally on disk, and requests pre-signed `GET` URLs **only for missing blocks**.
3. **Verify & Atomic Swap:** Device B downloads missing blocks from the nearest **Edge CDN**, verifies every SHA-256 hash, reassembles the file in a hidden `.sync_tmp` file alongside the destination, and executes an atomic POSIX `rename()` (or Windows `ReplaceFile`) so no local app ever reads a half-written file.
4. **Checkpoint:** Device B updates its Local SQLite `Synced Snapshot` table and advances `delta_cursor = 98413`.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles clean single-device uploads effortlessly. Production sync engines break under five brutal real-world realities: shifting byte boundaries, deduplication/GC races, multi-device thundering herds, concurrent tree move cycles, and zero-knowledge encryption. Let's engineer through each wall.

---

### Deep Dive 1: Local Client Sync Engine, FastCDC Chunking & Resumable Sync

#### The Bottleneck & Failure Scenario
Naive cloud sync clients split files into fixed 4 MB slices (`[0..4MB], [4..8MB], ...`). That collapses immediately on real workloads: if a user inserts **1 single byte** at the start of a 2 GB video or SQLite database, every 4 MB boundary shifts by 1 byte—changing 100% of chunk hashes and forcing a full 2 GB re-upload! Meanwhile, OS file watchers (`inotify`, `FSEvents`) silently drop events during massive bursts (like `git checkout`), fire dozens of spurious events while Microsoft Word writes temporary `.tmp` swap files, and laptops slam shut mid-upload.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fixed-Size 4 MB Chunking** | Trivial code; fast hashing. | **Boundary-shift problem:** 1-byte prepend invalidates 100% of downstream chunks. | Append-only logs only. |
| **B. Classic Rabin Fingerprint CDC** | Content-defined boundaries survive insertions/deletions. | High CPU overhead (polynomial division per byte); wide chunk-size variance hurts metadata size. | Older backup tools (rsync/LBFS). |
| **C. Whole-File Binary Diff (`xdelta`)** | Smallest wire diff between two exact revisions. | Creates fragile delta chains on server; breaks cross-file dedup and CDN caching. | Software patch distribution. |
| **D. FastCDC (Gear Rolling Hash + Normalized Chunking)** | **5–10x faster** than Rabin (bit-shift + lookup table); skips min-chunk region; tight 1–8 MB size distribution; independent cacheable blocks. | Slightly more complex chunker (~150 LOC) and local manifest tracking. | **Chosen Approach** (Modern sync engines). |

#### Concrete Mechanics
1. **How FastCDC Works:** Instead of cutting every 4 MB, FastCDC slides a lightweight Gear rolling hash across the byte stream. It skips the first `MinSize` (1 MB) without hashing (instant 25% CPU win), then cuts a chunk boundary whenever `(rolling_hash & mask) == 0`—using a stricter mask below 4 MB and a looser mask above 4 MB (**normalized chunking**) up to `MaxSize` (8 MB). Inserting 1 byte at offset 0 only alters **Chunk 1**; Chunk 2 immediately re-synchronizes on the exact same content boundary!
2. **The Client's 3-Tree Reconciliation Model:** A rock-solid desktop client never trusts raw OS watcher events blindly. It maintains **three trees** inside local SQLite:
   - **Tree 1 (Local Disk):** Observed via OS watcher + periodic low-priority background reconciliation scan (catches dropped kernel events).
   - **Tree 2 (Synced Baseline):** Last known clean state (`inode`, `size`, `mtime`, `node_id`, `rev_id`, `chunk_hashes`).
   - **Tree 3 (Remote State):** Applied sequentially from `/delta?cursor=...`.
   Comparing `Local vs. Baseline` detects true local edits/moves (identifying local renames via matching OS `inode`/`file_id` so renames never re-upload!). Comparing `Remote vs. Baseline` detects remote changes. If **both** differ from Baseline on the same `node_id`, the client knows a conflict occurred *before* touching the disk.
3. **Resumable Uploads & Placeholder Hydration:** Because every chunk is immutable and addressed by SHA-256, the client checkpoints each completed chunk in SQLite. If Wi-Fi drops at 74% of a 20 GB upload, reconnect simply resumes from the remaining un-ACKed chunk hashes. For **Files On-Demand**, OS kernel extensions (macOS `FileProvider`, Windows `Cloud Filter API`) register zero-byte sparse stubs; any `read(offset, len)` syscall maps directly to `chunk_hashes[k]` and hydrates just those 4 MB blocks on demand.

```text
+---------------+    +-----------------+    +-----------------+
| OS FS Watcher |--->| Debounce (300ms)|--->| FastCDC Chunker |
| (FSEvents /   |    | + Temp Filter   |    | (1-8MB Gear Hash|
|  inotify)     |    | (.swp/.tmp skip)|    |  + SHA-256)     |
+---------------+    +-----------------+    +--------+--------+
                                                     |
+---------------+    +-----------------+    +--------v--------+
| Atomic Commit |<---| Parallel Chunk  |<---| Local SQLite    |
| (:commit RPC) |    | Uploader (4-8x) |    | 3-Tree Diff &   |
+---------------+    | Direct to Blob  |    | Resume Journal  |
                     +-----------------+    +-----------------+
```

---

### Deep Dive 2: Control Plane vs. Data Plane, Deduplication & Safe Garbage Collection

#### The Bottleneck & Failure Scenario
Content-addressed deduplication saves exabytes of storage, but introduces two notoriously subtle production landmines:
1. **The Refcount / GC Race Condition:** Suppose User A owns `chunk_X` (`ref_count = 1`). At `T=0`, User B calls `chunks:prepare` for `chunk_X`; the server sees `chunk_X` exists and replies "Skip upload!" At `T=1` (before User B calls `:commit`), User A permanently deletes their file—decrementing `ref_count` to `0` and triggering GC deletion of `chunk_X` from Object Storage. At `T=2`, User B commits a valid revision pointing to a **deleted, dangling chunk** -> permanent data loss!
2. **Cross-User Deduplication Side-Channel Leak:** If deduplication is global across all users, an attacker can test whether a victim uploaded a leaked contract by hashing it and calling `chunks:prepare`. If the server skips the upload, the attacker **proves someone else owns that exact file**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Zero Deduplication** | Zero privacy leak; trivial deletion (delete file -> delete blobs). | **2–3x higher EB storage cost**; wastes bandwidth on duplicate uploads & version history. | Small systems only. |
| **B. Global Cross-User Dedup + Sync Refcounts** | Maximum storage savings across entire user base. | Refcount races cause data loss; severe cross-user side-channel privacy leak; incompatible with E2EE. | Legacy consumer storage (deprecated). |
| **C. Per-Tenant / Per-Account Dedup + Proof-of-Ownership (Optional) + Delayed Mark-and-Sweep GC** | Eliminates cross-user privacy leaks; keeps 100% of delta/version/intra-org dedup; **zero GC-vs-upload races**. | ~15–20% less savings than global dedup; delayed space reclamation (7-day quarantine). | **Chosen Approach** (Modern Enterprise & Cloud). |

#### Concrete Mechanics
1. **Scoped Deduplication + Proof-of-Ownership (PoW):** Scope `chunk_index` keys by `(org_tenant_id, sha256)` for enterprise accounts and `(account_id, sha256)` for consumer accounts. This preserves massive savings across file revisions, copies, shared team drives, and multi-device backups with **zero cross-tenant leakage**. *(If a non-E2EE consumer tier ever enables global dedup on public/common blocks, the server must require a randomized **Proof-of-Ownership** challenge—asking the client for `HMAC(server_nonce, chunk_bytes)`—before skipping upload.)*
2. **Upload Lease + Delayed Mark-and-Sweep GC (Killing the Race):** Never delete a blob synchronously on `ref_count == 0`! Instead:
   - When `chunks:prepare` skips an existing chunk (or issues a PUT URL), it stamps `lease_expires_at = NOW() + 24h` on the `chunk_index` entry.
   - An asynchronous **Mark-and-Sweep GC** runs periodically in epochs (e.g., weekly):
     - **Mark Phase:** Scans live `file_revisions` (within 30-day retention) across all metadata shards and updates `last_referenced_epoch = current_epoch` for every referenced chunk.
     - **Quarantine & Sweep Phase:** Any chunk whose `last_referenced_epoch < current_epoch - 1` **AND** `lease_expires_at < NOW() - 7 days` moves to a 7-day soft-delete quarantine before physical erasure.

```text
T0: Client B calls prepare(chunk_X) -> Server stamps lease_expires = T0+24h
T1: Client A deletes file -> Metadata marks node deleted (Blob untouched!)
T2: Client B calls :commit(chunk_X) -> Metadata records live rev -> SAFE!
...
T+7d: Async GC Sweep checks chunk_X:
      IF (referenced_in_live_revs == FALSE) AND (lease_expired > 7d):
          Physical Delete from Object Store
```

---

### Deep Dive 3: Real-Time Multi-Device Propagation Without Thundering Herds

#### The Bottleneck & Failure Scenario
Imagine a shared engineering drive mounted by **5,000 employees**, and one engineer runs `npm install` or unzips a 10,000-file asset pack inside it. Two disasters strike simultaneously:
1. **Fan-Out Explosion:** Pushing 10,000 metadata payloads to 5,000 devices = **50,000,000 push messages** in 3 seconds, saturating gateway NICs and killing iOS/Android phone batteries (and getting throttled by Apple APNs / Google FCM).
2. **Sync Thundering Herd:** Even if you send 1 invalidation ping to 5,000 devices, all 5,000 wake up in the exact same millisecond and hammer the single metadata shard holding that `namespace_id` with 5,000 concurrent `/delta` queries and CDN downloads.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Client Polling (Every 15s)** | Simple stateless servers. | 300M devices / 15s = **20M wasted QPS**; terrible 15s latency; drains phone batteries. | Never at consumer scale. |
| **B. Full-Payload WebSocket Push + Per-Device Server Queues** | Lowest theoretical latency. | Massive server memory/state per device; blows up on 10K-file bursts; complex offline queue eviction. | Small chat apps, not EB file sync. |
| **C. Coalesced Signal-Only Push (WS/Long-Poll + APNs/FCM) + Stateless Cursor Pull (`/delta`)** | **Zero per-device server state**; turns 10K bursts into 1 ping; mobile battery-friendly; automatic catch-up after offline gaps. | Adds 1 extra RTT (`~50ms`) to pull `/delta` after ping. | **Chosen Approach** (iCloud / Drive / Dropbox). |

#### Concrete Mechanics
1. **Signal-Only Invalidation & Debounce Coalescing:** Notification workers partition Kafka events by `namespace_id` and maintain a lightweight **250–500 ms coalescing timer** per active namespace. If 10,000 commits land in 1 second on `ns_42`, workers emit **at most 2 pings** carrying only `{"ns_id": "ns_42", "latest_seq": 108412}`.
2. **Platform-Aware Push Channels:**
   - **Desktop / Active Web:** Maintain persistent HTTP/2 long-poll or WebSocket connections to stateless **Notification Gateways** (each holding ~100K idle TLS sockets via `epoll`, subscribed via Redis Pub/Sub / consistent-hashed fan-out routers).
   - **Mobile (iOS / Android):** Never hold background sockets open! Send coalesced **APNs silent push** (`apns-collapse-id: ns_42`, `content-available: 1`) or **FCM collapsible data messages**. The OS coalesces notifications while the phone sleeps and schedules background delta syncs when on Wi-Fi/charging.
3. **Anti-Thundering-Herd Jitter & Read Replicas:** The invalidation ping includes a `fanout_hint` (or `jitter_max_ms`) proportional to active namespace subscribers (`min(30_000, sqrt(subscribers) * 100)`). Clients sleep a random jitter inside `[0, jitter_max_ms]` before calling `/delta`, spreading the 5,000-device spike smoothly over seconds. Furthermore, `/delta` queries on hot shared drives are served from **read replicas / Redis journal tail caches** (caching the latest 1,000 journal entries per hot `ns_id` in RAM!) so the primary shard stays untouched.

```text
[10,000 Edits on ns_42] -> [Kafka] -> [Coalescer (500ms window)]
                                             |
                    (Single 64B Ping: {ns_42, seq=108412, jitter=5s})
                                             |
              +------------------------------+----------------------+
              v                                                     v
   [Desktop WS Gateways]                                 [APNs / FCM Push]
    (Instant ping + random                                (collapse-id
     0..5s pull jitter)                                    wakes mobile)
              |                                                     |
              +---------------> GET /delta?cursor=98412 <-----------+
                                (Redis Journal Tail / Read Replica)
```

---

### Deep Dive 4: Conflict Resolution & Tree Move Cycles (`A -> B` and `B -> A`)

#### The Bottleneck & Failure Scenario
Offline editing breaks two foundational invariants that naive sync systems overlook:
1. **Concurrent File Edits:** Alice edits `Q4_Plan.xlsx` on her offline MacBook (`rev_10 -> local_A`) while Bob edits the same file on his iPad (`rev_10 -> local_B`). If the server applies Last-Write-Wins (LWW) by wall-clock timestamp, one person's hours of work vanish silently—unacceptable for cloud storage.
2. **Concurrent Directory Move Cycles (The Classic Staff-Level Trap!):**
   Start with `Root -> Folder A` and `Root -> Folder B`.
   - Offline Device 1 moves `A` inside `B`: `Move(node=A, new_parent=B)`.
   - Offline Device 2 moves `B` inside `A`: `Move(node=B, new_parent=A)`.
   Both operations are 100% valid locally on their respective devices! Yet if the server blindly commits both parent updates, we get `A.parent = B` and `B.parent = A`—an **isolated cycle detached from `Root`**! Both folders vanish from the drive, and recursive local tree traversals infinite-loop and crash Finder/Explorer.

#### Trade-Off Matrix (File & Tree Conflicts)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Last-Write-Wins (Wall Clock)** | Trivial server logic; no duplicate files. | **Silent data loss**; vulnerable to skewed device clocks. | Ephemeral caches only (NEVER file storage). |
| **B. Server-Side 3-Way Auto-Merge** | Seamless UX for plain text/JSON. | Impossible for binary formats (`.psd`, `.xlsx`, `.pdf`, E2EE ciphertext); server must inspect plaintext. | Git / structured code repos. |
| **C. Optimistic CAS (`base_rev_id`) + Deterministic Conflicted Copy + Ancestor-Walk Cycle Lock** | **Zero silent data loss**; works on opaque/E2EE blobs; strictly guarantees a cycle-free tree via single-shard ACID lock. | Users occasionally see a `(conflicted copy)` file to reconcile manually. | **Chosen Approach** (iCloud / Drive / Dropbox). |
| **D. Kleppmann's Undo-Redo Move CRDT** | Converges without central coordinator (multi-master / P2P). | Complex operation log replay; requires global Lamport ordering across peers. | Decentralized / multi-region active-active sync. |

#### Concrete Mechanics
1. **File Edit Conflict Resolution (Zero Silent Loss):**
   - Every `:commit` passes `base_rev_id`. Device 1 arrives first: `current_rev_id (rev_10) == base_rev_id (rev_10)` -> **Accepted (`rev_11`)**.
   - Device 2 arrives second with `base_rev_id = rev_10`, but server head is `rev_11` -> Server rejects with **`409 REV_MISMATCH`** (returning `head_rev_id = rev_11` and `version_vector`).
   - Device 2 pulls `rev_11` into `Q4_Plan.xlsx` and deterministically forks its own local edits into a new sibling node: **`Q4_Plan (Bob's iPad conflicted copy 2026-12-21).xlsx`** (preserving `parent_rev_id = rev_10` in lineage metadata so smart apps like Pages/Numbers/Office can optionally offer an in-app merge UI).
   - **Concurrent Same-Name Creation:** If both devices create a brand-new `notes.txt` offline, the DB's `UNIQUE(namespace_id, parent_id, name)` rejects the second creation with `409 NAME_EXISTS`, triggering an identical deterministic rename (`notes (2).txt`).
2. **Preventing Tree Move Cycles (Single-Shard Ancestor Walk):**
   - Because every node in a `namespace_id` resides on the **exact same DB shard**, `:move(node_id, new_parent_id)` executes inside a single-shard ACID transaction:
     1. Acquire a **namespace-scoped move lock** (`SELECT tree_epoch FROM nodes WHERE namespace_id = $1 AND parent_id IS NULL FOR UPDATE` — locking the namespace root row serializes *only* directory moves, never file content uploads!).
     2. Walk the ancestor chain upward from `new_parent_id` to `Root` (directory trees rarely exceed depth 30; an indexed loop or recursive CTE takes `< 1 ms`).
     3. **Invariant Check:** If `node_id` is encountered anywhere on the path `new_parent_id -> ... -> Root`, applying this move would create a cycle! Abort immediately and return **`409 TREE_CYCLE_CONFLICT`**.
     4. Otherwise, update `nodes.parent_id = new_parent_id`, bump `tree_epoch`, append a `MOVE` entry to `namespace_journal`, and commit.
   - When Device 2 receives `409 TREE_CYCLE_CONFLICT`, it pulls `/delta` (seeing `A` is now inside `B`), rolls back its local pending `Move(B -> A)`, and preserves both folders intact under `Root -> B -> A`!

```text
Initial:   Root ---> A          Device 1 (Offline): Move(A -> under B)
            |------> B          Device 2 (Offline): Move(B -> under A)

Server (Single-Shard ACID Move Lock on Root):
  1. Dev 1 arrives: Walk ancestors(B) = [B, Root]. Does NOT contain A!
                    -> COMMIT! Tree is now: Root -> B -> A.
  2. Dev 2 arrives: Walk ancestors(A) = [A, B, Root]. CONTAINS B! (CYCLE!)
                    -> REJECT 409 TREE_CYCLE_CONFLICT!
  3. Dev 2 pulls /delta -> Converges cleanly to Root -> B -> A (Zero orphans!)
```

---

### Deep Dive 5: End-to-End Encryption (E2EE / Zero-Knowledge Sync like iCloud ADP)

#### The Bottleneck & Failure Scenario
Standard cloud storage uses **Server-Side Envelope Encryption (SSE-KMS)**: the cloud provider holds KMS keys, enabling cross-user deduplication, server-side PDF/photo thumbnails, web preview, and full-text search. However, privacy-focused users and regulated enterprises increasingly require **Zero-Knowledge E2EE** (e.g., Apple iCloud Advanced Data Protection), where even a compromised cloud server or government subpoena yields only unintelligible ciphertext. Turning on E2EE shatters three core assumptions of cloud sync: **deduplication**, **server-side search/previews**, and **shared folder revocation**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Server-Side Envelope Encryption (SSE-KMS)** | Full dedup, instant web previews, server-side full-text search, easy password recovery. | Cloud provider (or compromised admin) can technically decrypt user files. | Default consumer & standard SaaS tier. |
| **B. Convergent / Message-Locked Encryption (MLE)** | Encrypts client-side with `key = H(plaintext)`, preserving cross-user dedup. | Vulnerable to **confirmation-of-a-file** and dictionary brute-force attacks against low-entropy files. | Rarely accepted by strict security audits. |
| **C. Strict Zero-Knowledge E2EE (Random Per-File DEK wrapped by Device-Held Root Key)** | True zero-knowledge privacy; server cannot read bytes or filenames; resistant to brute-force probing. | **0% cross-user dedup**; no server-side search/OCR/thumbnails; user permanently loses data if all devices + recovery key are lost. | **Chosen for Opt-In E2EE Tier** (iCloud ADP model). |

#### Concrete Mechanics
1. **Zero-Knowledge Key Hierarchy:**
   - Each user generates a 256-bit **Account Root Key (`ARK`)** inside device hardware (Secure Enclave / TPM), synced only peer-to-peer between trusted devices or escrowed behind a user-held **28-character Recovery Key / Recovery Contact**—never sent in plaintext to cloud KMS.
   - Each namespace/folder has a **Folder Key (`FK`)** wrapped by `ARK`; each file has a random **Data Encryption Key (`DEK`)** wrapped by `FK`.
   - Before uploading, the client encrypts both the **filename/metadata blob** (using `FK`) and each **FastCDC chunk** (using `DEK` + AES-256-GCM). The server only sees opaque `node_id`, `parent_id`, `size_bytes`, and ciphertext hashes!
2. **Preserving Delta Sync Under E2EE (The Clever Trick):**
   - Cross-user dedup drops to **0%** (an intentional privacy trade-off).
   - However, **intra-file delta sync still works at 100% efficiency!** For all revisions of the same file, the client keeps the file's `DEK` and derives each chunk's encryption nonce deterministically via `nonce = HKDF(DEK, plaintext_chunk_sha256)`. Unchanged FastCDC chunks produce the **exact same ciphertext and ciphertext SHA-256** across revisions—so editing 10 KB of a 2 GB E2EE file still uploads only 1 chunk!
3. **Handling Search, Thumbnails & Shared Folder Revocation:**
   - *Thumbnails & Search:* The uploading device generates encrypted thumbnails locally and attaches them as a sidecar chunk. Full-text search runs via an **on-device local index** (e.g., macOS Spotlight / encrypted SQLite FTS5 delta blobs synced like any other opaque file).
   - *Shared Folder Revocation:* When Alice removes Bob from an E2EE shared folder, Alice's client generates `FK_v2`, wraps it for remaining collaborators' public keys, and publishes it. Future writes use `FK_v2` (**lazy key rotation**). Note the honest cryptographic reality: Bob could already have cached plaintext he previously read, so revocation prevents *future* access without forcing an immediate multi-terabyte re-encryption storm.

```text
[Device Secure Enclave: Account Root Key (ARK)] (Never sent to cloud KMS)
       |
       +--(wraps)--> [Folder Key (FK_v1 / FK_v2)] (Shared via Public Keys)
                            |
                            +--(wraps)--> [Random File DEK]
                                                |
                 +------------------------------+------------------------+
                 v                                                       v
  [Encrypted Name/Meta Blob]                   [FastCDC Chunk Ciphertext]
   AES-256-GCM(FK, meta)                        nonce = HKDF(DEK, hash)
                                                (Keeps intra-file delta!)
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Metadata Shard Primary Crash** | Sync commits stall for `1/N` namespaces. | Multi-AZ **synchronous standby replica** (`RPO = 0`, failover `< 30s`); clients retry idempotently via `client_op_id`; offline local files remain 100% readable/editable. |
| **Silent Bit-Rot / Object Store Disk Failure** | Corrupted file chunk downloaded to all devices. | `12+4` Reed-Solomon erasure coding tolerates up to 4 simultaneous disk/rack failures; background **Integrity Scrubbers** continuously verify chunk SHA-256 checksums and auto-heal from parity shards; clients verify SHA-256 on every download. |
| **Notification Gateway / APNs Outage** | Multi-device sync pauses silently. | Clients detect WS heartbeat loss or stale push epoch and degrade gracefully to **jittered exponential-backoff polling** on `/delta?cursor=...`. Because `namespace_journal` is durable, zero changes are ever lost. |
| **Client SQLite DB Corruption** | Client thinks all local files are deleted and wipes the user's cloud drive! | Never treat an empty/corrupted local index as deletions! Client validates SQLite checksum on startup; on mismatch, it enters **Safe Re-Index Mode** (re-hashes local files against remote `/delta` snapshot, adopting matches and forking only true diffs). |
| **Buggy Client Causing Infinite Sync / Conflict Loop** | Millions of conflicted copies flood storage & metadata shards. | Server enforces **per-device mutation rate limits** + anomaly detection on conflicted-copy ratio; global **Kill Switch / Min-Version Gate** (`426 Upgrade Required`) pauses sync for buggy client builds immediately. |

### Resiliency & Safety Guardrails
- **Adaptive Client Bandwidth & Battery Throttling:** Desktop clients dynamically throttle background chunk uploads when foreground network latency rises (LED-BAT / BBR congestion control); mobile clients defer non-urgent large uploads (`> 50 MB`) until on Wi-Fi + charging unless user overrides.
- **Soft Quota Grace & Atomic Accounting:** Quota checks run during `chunks:prepare` with a small soft-overflow buffer (e.g., `+5%`) so an in-progress sync doesn't corrupt half-saved work, followed by hard read-only enforcement until space is freed.
- **Multi-Region Disaster Recovery:** Metadata shards stream asynchronous WAL replication to a standby region; Object Store replicates erasure-coded parity across availability zones (and across regions for high-tier vaults).

### Observability & Security
- **Golden SLIs / P0 Alerts:**
  - *Correctness (P0 Page):* End-to-end checksum verification failure (`must == 0`), dangling chunk pointer rate (`must == 0`), tree cycle audit count (`must == 0`), and conflict-rate spike (>3σ above baseline—early indicator of a bad client release).
  - *Latency & Health:* Sync convergence lag (`commit_ts` on Device A -> `applied_ts` on Device B, target `< 2s` p99), `/delta` tail latency, GC reclaimed bytes vs. orphan ratio, and APNs/WS fan-out delivery latency.
- **Zero-Trust Blob Security:** Pre-signed URLs expire in `<= 15 minutes`, are bound to the exact `chunk_sha256` and `content-length` header, and never expose internal bucket layouts or sibling user keys.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you sync a single 50 GB file (e.g., 4K ProRes video or VM image) over flaky hotel Wi-Fi without restarting from zero on every disconnect?**
> FastCDC slices the 50 GB file into ~12,500 independent 4 MB chunks. The client uploads 4–8 chunks concurrently and records each ACKed `chunk_sha256` in its local SQLite resume journal. If Wi-Fi drops at chunk 9,100, reconnect simply calls `chunks:prepare` for the remaining 3,400 hashes, fetches fresh pre-signed URLs, and finishes seamlessly before issuing the single atomic `:commit`.

**Q2: What happens if a developer drops a folder containing 500,000 tiny files (`node_modules`) into their synced Drive?**
> Individual HTTP PUTs + SQL transactions per 2 KB file would crush both the client and metadata shards. First, the client coalesces small files (`< 64 KB`) into **packed multi-object bundle blobs** (reducing 500K object-store PUTs to ~1,000 packed uploads, each indexed by `(bundle_key, byte_offset, len)`). Second, metadata commits use a **batch RPC** (`:commit_batch`, up to 500 nodes per transaction) paced by a per-namespace token bucket so one user never starves neighbors on the same shard.

**Q3: How do "Files On-Demand" / iCloud "Optimize Storage" stubs let a 256 GB MacBook browse a 2 TB cloud drive seamlessly?**
> The client registers a virtual filesystem provider with the OS kernel (macOS `FileProvider`, Windows `Cloud Filter API`). Unhydrated files appear in Finder/Explorer as zero-byte sparse placeholders backed by `node_id` and `size_bytes`. When an app issues `open()`/`read(offset, len)`, the kernel intercepts the page fault, pauses the thread briefly while the sync daemon fetches only the needed 4 MB chunk(s) from the CDN, hydrates them to disk, and resumes the read; a background LRU daemon evicts cold chunks back to stubs when local disk drops below 15% free.

**Q4: How do you support shared folders with 10,000 collaborators when each user's personal drive lives on a different database shard?**
> Model every shared folder as its own independent **Mountable Namespace (`shared_ns_id`)** with its own shard assignment, `nodes` table, and monotonic `namespace_journal`. Each collaborator's personal drive simply stores a lightweight `MOUNT_POINT` node referencing `shared_ns_id`. Clients subscribe to and maintain a separate `delta_cursor` per mounted namespace—meaning edits and folder moves inside the 10,000-person shared drive remain **100% single-shard ACID** with zero cross-shard 2PC!

**Q5: A user's laptop gets hit by ransomware that encrypts 20,000 files and syncs them to the cloud. How do you enable instant 1-click rollback?**
> Because `file_revisions` and `chunk_hashes` are strictly **immutable** for the 30-day retention window, the ransomware did not overwrite a single historical chunk—it only appended 20,000 new revisions to `namespace_journal`. Our **Point-in-Time Rewind** job queries `namespace_journal` for all nodes modified after `attack_start_seq`, restores each `nodes.current_rev_id` to its prior clean `parent_rev_id` in batched metadata transactions, and emits one coalesced invalidation ping—restoring terabytes of files in seconds with zero server-side byte copying!

**Q6: How do you safely migrate a "whale" enterprise shared drive (100M files, 50K QPS) off a hot metadata shard without downtime?**
> Use **online namespace live-migration** (Vitess VReplication / logical CDC pattern): spin up a destination shard, stream a consistent snapshot + live tail of `nodes`, `file_revisions`, and `namespace_journal` for that `namespace_id`, briefly pause commits on `namespace_id` (`< 200ms` cutover window—clients transparently retry on `503 Retry-After`), atomically flip the **Namespace Routing Directory** (`ns_id -> new_shard`), and drain the old shard.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Control Plane** (ACID Metadata + Journal + Signal-Only Push) from **Data Plane** (Direct Pre-Signed Blob PUT/GET + CDN). |
| **Sharding & Shared Drives** | Shard Metadata DB by **`namespace_id`**; model shared folders as independent **Mountable Namespaces** so moves/commits stay single-shard ACID. |
| **Chunking & Bandwidth** | **FastCDC** (Gear rolling hash, 1–8 MB normalized chunks) solves fixed-block boundary shift; local SQLite 3-Tree diff + resumable chunk journal. |
| **Dedup & Safe GC** | **Per-Tenant/Per-Account Dedup** (blocks cross-user side-channel leaks) + **24h Upload Lease + Delayed Mark-and-Sweep GC** (eliminates refcount races). |
| **Real-Time Propagation** | **500ms Coalesced Signal-Only Push** (WS desktop / APNs-FCM mobile) + jittered stateless **`/delta?cursor=seq_id`** pull from read replicas/Redis tail. |
| **Conflicts & Move Cycles** | Optimistic `base_rev_id` CAS -> `409` forks deterministic **Conflicted Copy** (zero loss); **Root Move Lock + Ancestor Walk** blocks `A->B / B->A` cycles. |
| **Zero-Knowledge E2EE** | Client-held `ARK -> FK -> DEK`; deterministic chunk nonces (`HKDF(DEK, hash)`) keep intra-file delta sync while sacrificing cross-user dedup & server search. |
| **Durability & Recovery** | **`12+4` Reed-Solomon Erasure Coding** (11 nines, 1.33x overhead) + continuous SHA-256 scrubbers + instant **Journal Rewind** for ransomware rollback. |
