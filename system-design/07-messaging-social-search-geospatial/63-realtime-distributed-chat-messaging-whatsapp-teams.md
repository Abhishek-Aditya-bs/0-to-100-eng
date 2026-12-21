# Design a Real-Time Distributed Chat & Messaging System (WhatsApp / iMessage / Teams)

> **Target Context:** Real-Time Messaging (Apple, Microsoft, Meta, Google, Amazon)

---

## 1. Problem Overview & Core Architectural Tension

A Real-Time Distributed Chat & Messaging System delivers sub-second 1:1 messages, group conversations, rich media, delivery/read receipts, and live presence across billions of intermittently connected mobile and desktop devices. Unlike stateless request-response web apps, a messaging platform is a **globally distributed, stateful, bidirectional push fabric**: servers must maintain hundreds of millions of long-lived TCP/WebSocket sockets, route messages across regions in milliseconds, sync multi-device history cleanly after days offline, and enforce End-to-End Encryption (E2EE) so the platform itself cannot read user payloads.

Three core architectural tensions make this system notoriously hard at scale:

1. **Stateful Edge Connections vs. Horizontal Elasticity:** Real-time push requires holding 150M+ persistent TCP sockets in RAM on Stateful Edge Gateways. When a gateway node crashes or a regional ISP blips, millions of clients reconnect simultaneously—creating a catastrophic **thundering-herd storm** that can cascade across authentication, session registries, and inbox databases.
2. **Strict Per-Chat Ordering & Multi-Device Consistency vs. High Availability:** Users expect every device (iPhone, iPad, Mac, Web) to display messages in identical causal order with zero duplicates and zero silent drops—even when sending offline on a subway or receiving messages across flaky 4G networks. Yet global distributed locks destroy p99 latency and availability.
3. **Zero-Knowledge End-to-End Encryption vs. Rich Server-Side Features:** True E2EE (Signal Protocol / MLS) guarantees that compromised servers reveal zero plaintext. However, blinding the server immediately breaks server-side full-text search, media transcoding/thumbnailing, link previews, spam content scanning, and trivial cloud-based multi-device history sync—forcing radical client-server architectural redesigns.

---

## 2. Requirements & Scope

### Functional Requirements
1. **1:1 & Group Messaging:** Real-time text and media messaging for 1:1 chats, small E2EE groups (`< 500` members, WhatsApp/iMessage style), and massive enterprise channels (`100K+` members, Microsoft Teams/Slack style).
2. **Multi-Device Sync & Offline Catch-Up:** Seamless delivery across up to 4–8 linked devices per user (phone, desktop, web) with ordered catch-up after offline periods and OS-level push wakeups (APNs / FCM).
3. **Delivery State & Receipts:** Accurate `Sent` (server persisted), `Delivered` (recipient device received), and `Read` (recipient viewed) indicators without melting the backend in large groups.
4. **End-to-End Encryption (E2EE):** Cryptographic confidentiality, Forward Secrecy, and Post-Compromise Security for 1:1 and group chats, including encrypted media attachments.
5. **Presence & Typing Indicators:** Online / last-seen status and live "User is typing..." indicators bounded so auxiliary metadata never starves core message delivery.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **2.5B MAU**, **1.5B DAU**, **120B+ messages/day**, **150M+ concurrent persistent connections**. |
| **Latency (Online 1:1)** | `< 150ms` p50, `< 400ms` p99 intra-region end-to-end delivery; `< 800ms` p99 cross-region. |
| **Availability** | **99.99%** for core message send/receive; graceful degradation (shed typing/presence first under stress). |
| **Ordering & Delivery** | **Strict monotonic per-conversation ordering**; **at-least-once transport + client/server dedup = effectively exactly-once** user experience. |
| **Durability** | Zero silent loss once `Sent` ACK (`✓`) is returned (quorum replicated before ACK). Supports both **ephemeral store-and-forward** (WhatsApp) and **durable cloud history** (Teams/iMessage). |
| **Security & Privacy** | E2EE payloads (server sees ciphertext + minimal routing metadata); TLS 1.3 transport; strict device key verification. |

### Out of Scope
- Real-time VoIP audio/video calling (WebRTC / TURN / SFU media planes are a distinct low-latency UDP architecture).
- Public social discovery feeds, algorithmic timelines, or public channel recommendation engines.
- Enterprise eDiscovery legal-hold compliance exports (noted briefly under E2EE trade-offs for Teams vs. WhatsApp).

---

## 3. Back-of-the-Envelope Estimations

Assume a planetary-scale platform (**WhatsApp / iMessage / Teams** tier): **2.5B MAU**, **1.5B DAU**, **150M concurrent persistent connections** (averaging `1.5` active devices per online user), and **120B messages/day**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Message Write QPS** | 120B / 86,400s (avg); ~3.5x evening / NYE peak | **~1.4M avg / ~5M peak QPS** |
| **Delivery Fan-Out QPS** | 1.4M × 1.8 avg recipients × 1.5 devices/user | **~3.8M avg / ~13.5M peak QPS** |
| **Gateway Fleet (Sockets)** | 150M sockets / 500K safe sockets per tuned node | **~300 active (~500 w/ N+2)** |
| **Session Registry RAM** | 150M active device entries × 128 B (+ 3x overhead) | **~19 GB raw (~60 GB Redis)** |
| **Text Storage (Durable)** | 120B/day × 500 B (Teams/iMessage cloud model) | **~60 TB/day (~22 PB/yr raw)** |
| **Text Storage (Ephemeral)** | WhatsApp model: ~5% offline queue, 1-day avg hold | **~3 TB hot queue storage** |
| **Encrypted Media Storage** | 3B unique media uploads/day × 250 KB avg | **~750 TB/day (~270 PB/yr)** |
| **Media CDN Bandwidth** | 750 TB/day ingress; ~3x download fan-out egress | **~70 Gbps in / ~210 Gbps out** |
| **Heartbeat Traffic** | 150M sockets × 1 keepalive every 30 seconds | **~5M heartbeats/sec** |

### Architectural Implications
- **Dedicated Stateful Connection Layer:** At **150M persistent sockets**, standard stateless HTTP load balancers and thread-per-connection servers collapse. We need a dedicated tier of Linux-tuned **Edge Connection Gateways** (`epoll`/`io_uring`, Erlang/BEAM, Rust, or Go) holding 500K–1M connections per node, paired with a tiny **~60 GB in-memory Session Registry** mapping `user_id:device_id -> gateway_node`.
- **Two Divergent Storage Profiles:** Storing **22 PB/yr** of durable cloud history (Teams/iMessage) demands horizontally partitioned LSM-tree storage (**ScyllaDB / Cassandra / HBase**) with time-bucketed cold tiering, whereas WhatsApp's ephemeral store-and-forward deletes messages post-ACK, shrinking active storage to **~3 TB**. Our schema cleanly supports both via configurable retention TTLs.
- **Presence & Heartbeats Will Dwarf Messaging If Unbounded:** **5M heartbeats/sec** alone exceeds average message write QPS by 3.5x. Naive fan-out of online status to every user's 200 contacts would generate **1B+ events/sec**. Presence *must* use bounded leases and lazy viewport subscriptions, completely isolated from the message data plane.
- **Media Must Bypass the Messaging Spine:** Pushing **750 TB/day** of binary images/video through WebSocket gateways and message DBs would instantly saturate NICs and WALs. Clients upload encrypted blobs directly to Object Storage (S3/Blob) via pre-signed URLs and transmit only tiny metadata pointers inside the chat payload.

---

## 4. Core Entities & Data Model

The data model separates **high-write append-only message logs**, **per-device delivery state**, **low-latency routing/presence state**, and **cryptographic key material**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Message History & Per-Device Sync Inbox** | **Cassandra / ScyllaDB** (or HBase / DynamoDB) | LSM-tree write path absorbs **5M+ writes/sec** linearly; compound clustering keys `(conversation_id, seq_id)` deliver single-disk sequential range scans for fast history pagination. |
| **Conversation Metadata, Membership, User Profiles** | **Sharded PostgreSQL / Vitess / Spanner** | Strongly consistent group membership edits (adding/removing members requires exact authorization checks and E2EE key rotation triggers). |
| **Session Registry & Presence Leases** | **Sharded Redis Cluster** (regional, ephemeral) | Sub-millisecond O(1) lookup of `user_id:device_id -> gateway_node` with native TTL expiration for crash recovery; ~60 GB easily fits in RAM. |
| **E2EE Pre-Key Bundles** | **CockroachDB / Sharded Postgres** | One-Time Pre-Keys (OPKs) require atomic **read-and-delete (`DELETE ... RETURNING`)** so two senders never consume the same one-time key. |
| **Encrypted Media Blobs** | **S3 / GCS + Global CDN** | Cheap petabyte-scale blob storage with lifecycle rules (30-day TTL on WhatsApp; Glacier tiering on Teams) and edge caching for viral group forwards. |

### Concrete Schema Outline

```sql
-- 1. Message Log (ScyllaDB / Cassandra)
-- Bucketed by (conversation_id, time_bucket) to bound partition size (<100MB)
CREATE TABLE messages (
  conversation_id   UUID,
  time_bucket       INT,         -- e.g., YYYYMM (prevents unbounded hot chats)
  seq_id            BIGINT,      -- Strictly monotonic per conversation!
  client_msg_id     UUID,        -- Client-generated idempotency key
  sender_id         UUID,
  sender_device_id  SMALLINT,
  msg_type          TINYINT,     -- TEXT|MEDIA_PTR|SYSTEM|KEY_ROTATION|TOMBSTONE
  ciphertext        BLOB,        -- E2EE Signal/MLS payload (opaque to server)
  created_at        TIMESTAMP,
  PRIMARY KEY ((conversation_id, time_bucket), seq_id)
) WITH CLUSTERING ORDER BY (seq_id DESC);

-- 2. Per-Device Offline Inbox / Sync Queue (ScyllaDB / Cassandra)
-- Used for fast multi-device catch-up & WhatsApp ephemeral delivery
CREATE TABLE device_inbox (
  user_id           UUID,
  device_id         SMALLINT,
  inbox_seq         BIGINT,      -- Monotonic per-device sync cursor
  conversation_id   UUID,
  msg_seq_id        BIGINT,      -- Pointer into messages table (or inline blob)
  ciphertext_copy   BLOB,        -- Per-device E2EE ciphertext (for 1:1 / Sesame)
  created_at        TIMESTAMP,
  PRIMARY KEY ((user_id, device_id), inbox_seq)
) WITH CLUSTERING ORDER BY (inbox_seq ASC)
  AND default_time_to_live = 2592000; -- 30-day TTL for offline catch-up

-- 3. Conversation Members & Read Watermarks (Sharded Postgres / Vitess)
-- Sharded by conversation_id for fast membership & receipt updates
CREATE TABLE conversation_members (
  conversation_id   UUID        NOT NULL,
  user_id           UUID        NOT NULL,
  role              VARCHAR(16) NOT NULL, -- OWNER|ADMIN|MEMBER
  joined_seq_id     BIGINT      NOT NULL, -- Cannot read history before join
  delivered_seq_id  BIGINT      NOT NULL DEFAULT 0, -- Watermark!
  read_seq_id       BIGINT      NOT NULL DEFAULT 0, -- Watermark!
  muted_until       TIMESTAMPTZ,
  PRIMARY KEY (conversation_id, user_id)
);

-- 4. Signal Protocol Key Store (Sharded Postgres, sharded by user_id)
CREATE TABLE device_prekeys (
  user_id           UUID        NOT NULL,
  device_id         SMALLINT    NOT NULL,
  identity_pub_key  BYTEA       NOT NULL, -- Long-term Ed25519/X25519 key
  signed_prekey     BYTEA       NOT NULL, -- Rotated weekly
  signed_prekey_sig BYTEA       NOT NULL,
  PRIMARY KEY (user_id, device_id)
);

CREATE TABLE one_time_prekeys (
  user_id           UUID        NOT NULL,
  device_id         SMALLINT    NOT NULL,
  key_id            INT         NOT NULL,
  opk_pub_key       BYTEA       NOT NULL,
  PRIMARY KEY (user_id, device_id, key_id) -- Atomically popped on fetch!
);

-- 5. Session Registry (Redis Cluster, per region)
-- Key:   "sess:{user_id}" (Hash)
-- Field: "{device_id}" -> "{gw_node_id}|{region}|{conn_epoch}|{app_state}"
-- TTL:   90s (refreshed by gateway piggybacked heartbeat)
```

> **Why `time_bucket` is critical on `messages`:** An active Microsoft Teams channel or 500-person family group can accumulate millions of messages over 5 years. Without bucketing `(conversation_id, YYYYMM)`, a single ScyllaDB partition grows to gigabytes, causing massive compaction stalls and tombstone scan timeouts.

---

## 5. API & System Interface Contract

Real-time messaging splits traffic across two protocols: a **persistent binary WebSocket / QUIC stream** (Protobuf-framed for low cellular overhead) for interactive chat, and **HTTP/2 REST** for bootstrap, delta sync, pre-key exchange, and media uploads.

### 1. Persistent WebSocket Frame Contract (Protobuf Logical Envelope)
All messages share a multiplexed persistent socket over TLS 1.3 (`wss://edge.chat.io/v1/ws`), authenticated via short-lived JWT + Device Certificate.

```json
// Client -> Server: Send Message (Idempotent via client_msg_id)
{
  "frame_type": "MSG_SEND",
  "client_msg_id": "cmsg_0194f8a2-7b1e",
  "conversation_id": "conv_8841",
  "sender_device_id": 2,
  "e2ee_protocol": "SIGNAL_DOUBLE_RATCHET_V3",
  "recipient_envelopes": [
    { "user_id": "u_bob", "device_id": 1, "ciphertext_b64": "Awk9x..." },
    { "user_id": "u_bob", "device_id": 2, "ciphertext_b64": "B2mQp..." },
    { "user_id": "u_alice", "device_id": 1, "ciphertext_b64": "C7rTv..." }
  ]
}

// Server -> Sender: Durable Persist ACK (Triggers single gray checkmark)
{
  "frame_type": "MSG_ACK",
  "client_msg_id": "cmsg_0194f8a2-7b1e",
  "conversation_id": "conv_8841",
  "seq_id": 49102,
  "server_ts_ms": 1797872993104
}

// Recipient -> Server: Batched Receipt Watermark (Delivered / Read)
{
  "frame_type": "RECEIPT_WATERMARK",
  "conversation_id": "conv_8841",
  "delivered_upto_seq": 49102,
  "read_upto_seq": 49100
}
```

### 2. Multi-Device Catch-Up / Delta Sync (HTTP/2 REST)
Called on reconnect or app foregrounding to pull missed events cleanly without flooding the WebSocket.
```http
GET /v1/sync/inbox?device_id=2&after_inbox_seq=881040&limit=200
Authorization: Bearer <jwt>
```
**Response (`200 OK`):**
```json
{
  "items": [ { "inbox_seq": 881041, "conversation_id": "conv_8841", "seq_id": 49102, "ciphertext_b64": "..." } ],
  "next_cursor": 881240,
  "has_more": true
}
```

### 3. Pre-Signed Encrypted Media Upload (HTTP/2 REST)
```http
POST /v1/media/upload-url
Idempotency-Key: med_req_991a
```
**Request:** `{ "content_length": 412800, "sha256_ciphertext": "9f86d08..." }`
**Response:** `{ "media_id": "med_771", "put_url": "https://s3.../med_771?sig=...", "cdn_url": "https://cdn.chat.io/m/med_771" }`
*(The client encrypts the image locally with a random AES-256-GCM key, uploads ciphertext to `put_url`, and embeds `{cdn_url, aes_key, iv, hmac}` inside the E2EE `MSG_SEND` payload.)*

### 4. Fetch E2EE Pre-Key Bundle (Session Initiation)
```http
GET /v1/keys/bundle/{target_user_id}
```
Returns the Identity Key, Signed Pre-Key, and **atomically pops one One-Time Pre-Key** per registered device of `target_user_id`.

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture decouples **stateful socket management** at the edge from **stateless routing/sequencer services** and **durable storage**, while pushing presence and media onto isolated planes.

```text
  [Mobile / Desktop Clients] (Persistent TLS WebSocket + HTTP/2 Sync/Media)
       |                           |                         |
       v (WSS / QUIC)              v (HTTPS REST)            v (Pre-signed)
+------+-----------------+  +------+--------------+   +------+------------+
| Stateful Edge Gateways |  | Stateless API Tier  |   | Object Store +CDN |
| (500K sockets/node,    |  | (Sync, Auth, Keys,  |   | (Encrypted Media) |
|  Heartbeat, RateLimit) |  |  Groups, Media URL) |   +-------------------+
+------+--------+--------+  +----------+----------+
       |        |                      |
       | gRPC   | (Presence/Typing)    |
       v        +-------------------+  |
+------+------------------+         |  |
| Chat Router & Sequencer |         v  |
| (Consistent-Hashed by   |   +-----+--+----------+
|  conversation_id ->     |   | Presence & Typing |
|  assigns monotonic seq) |   | Service (Redis    |
+---+------+------+-------+   | Leases + PubSub)  |
    |      |      |           +-------------------+
    |      |      +--------------------------------+
    v      v                                       v
+---+------+--------+  +--------------------+  +---+------------------+
| ScyllaDB Cluster  |  | Session Registry   |  | Kafka: Delivery &    |
| (messages &       |  | (Redis Cluster:    |  | Fan-Out Event Bus    |
|  device_inbox)    |  |  uid:did -> gw_id) |  +---+---------+--------+
+-------------------+  +--------------------+      |         |
                                                   v         v
                                      +------------+--+  +---+------------+
                                      | Fan-Out &     |  | Push Gateway   |
                                      | Push Router   |  | (APNs / FCM    |
                                      | (gRPC -> GW)  |  |  Silent Wake)  |
                                      +---------------+  +----------------+
```

### Write Path Walkthrough (1:1 & Multi-Device Message Send)
1. **Ingress & Dedup:** Alice (Device 2) encrypts her message for Bob's devices (1, 2) and her own companion device (1) and sends a `MSG_SEND` frame over her persistent WebSocket to **Edge Gateway A**.
2. **Sequencing:** Gateway A hashes `conversation_id` via consistent hashing and forwards the frame via internal gRPC to the authoritative **Chat Sequencer** node owning `conv_8841`. The Sequencer checks a short-lived dedup cache (`client_msg_id`), allocates the next strictly monotonic `seq_id = 49102`, and writes to **ScyllaDB** (`messages` + recipient `device_inbox` partitions) with `LOCAL_QUORUM`.
3. **Sender ACK:** Immediately after durable persistence, the Sequencer returns `MSG_ACK (seq_id=49102)` back through Gateway A to Alice's client (UI renders single check `✓`).
4. **Online Routing vs. Offline Push:** The **Fan-Out Router** queries the **Session Registry** (`HGETALL sess:u_bob` and `sess:u_alice`):
   - **Bob Device 1 (Online on Gateway B):** Router sends an internal gRPC push to Gateway B, which streams the frame down Bob's live socket in `< 10ms`.
   - **Bob Device 2 (Offline / Backgrounded):** No active session in Redis -> Router enqueues a push event to the **Push Gateway**, which dispatches an encrypted/silent **APNs/FCM** notification to wake Bob's OS.
   - **Alice Device 1 (Online on Gateway C):** Receives the self-sync copy so Alice's laptop reflects the sent message immediately.

### Read / Catch-Up Path Walkthrough (Offline Reconnect)
1. Bob's tablet wakes up after 12 hours on a flight and establishes a WebSocket to **Edge Gateway D**, registering `u_bob:dev_2 -> gw_D` in the Session Registry.
2. Rather than blasting 1,500 queued messages blindly down the fresh WebSocket, the client reads its locally persisted `last_inbox_seq = 881040` and calls `GET /v1/sync/inbox?after_inbox_seq=881040&limit=200` in paginated batches.
3. Once caught up to the live tail, the client switches seamlessly to real-time WebSocket frames, deduplicating any overlap between the REST sync tail and live push using `(conversation_id, seq_id)`.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline design handles steady-state 1:1 messaging cleanly. At **150M concurrent connections and 120B messages/day**, five brutal failure modes emerge. Let's engineer around each one.

---

### Deep Dive 1: Stateful Edge Connection Gateways, Session Registry & Thundering-Herd Reconnect Storms

#### The Bottleneck & Failure Scenario
Holding 150M persistent TLS/WebSocket sockets requires **~300–500 stateful gateway nodes** (~500K sockets/node). Two disasters strike regularly in production:
1. **Kernel & Memory Exhaustion:** Naive servers hit Linux `ulimit` file descriptor caps, ephemeral port exhaustion, TCP buffer bloat (64 KB × 500K sockets = 32 GB wasted in kernel socket buffers alone!), and GC stop-the-world pauses that falsely drop heartbeats.
2. **Thundering-Herd Reconnect Storm:** If a regional PoP loses power or a bad config pushes a restart across 20 gateways, **10 million mobile devices** detect TCP FIN/RST at the exact same millisecond. All 10M simultaneously attempt TLS 1.3 handshakes (burning 100% CPU), hammer Auth/JWT verification, flood Redis Session Registry writes, and fire `GET /v1/sync/inbox` queries—turning a minor 30-second blip into a 45-minute cascading blackout.

#### Trade-Off Matrix (Gateway Routing & State)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Stateless HTTP Long-Polling** | Standard L7 load balancing; easy deploys. | Massive header/TLS overhead; poor battery life; high p99 push latency. | Legacy fallback only. |
| **B. Gateway-to-Gateway Gossip Mesh** | No central registry. | O(N) gossip bandwidth explodes with 150M volatile mobile sessions; stale routing loops. | Small clusters (<1M sockets). |
| **C. Stateful Edge Gateways + Regional Sharded Session Registry (Redis)** | O(1) direct gRPC hop to target gateway; sub-10ms push; easy horizontal scaling by adding gateway nodes. | Requires lease heartbeats, graceful draining, and reconnect storm protection. | **Chosen Approach** (WhatsApp / Slack / Teams). |

#### Concrete Mechanics
1. **500K–1M Sockets Per Node Tuning:** Run non-blocking event-loop runtimes (Erlang/BEAM as at WhatsApp, Rust/Tokio, or Go with `epoll`/`io_uring`). Tune Linux `fs.file-max`, `net.core.somaxconn`, and shrink initial TCP `rmem`/`wmem` buffers (`4 KB` idle, auto-tuned upward only on active bursts) so 500K idle sockets consume `< 8 GB` RAM. Terminate TLS 1.3 (or **QUIC / HTTP/3** for 0-RTT mobile Wi-Fi-to-5G handoffs) with session ticket resumption to slash reconnect CPU by 70%.
2. **Session Registry & Stale-Write Fencing:** Each entry maps `user_id:device_id -> {gw_id, region, conn_epoch}` with a `90s` TTL. When a user moves from Gateway A to Gateway B during a network blip, Gateway B writes `conn_epoch = T2`. If Gateway A's delayed disconnect callback runs later with `T1 < T2`, a Redis Lua CAS script rejects the stale `HDEL` so Gateway A never accidentally deletes the new live session!
3. **Defeating Reconnect Storms (3-Layer Defense):**
   - **Client Truncated Exponential Backoff + Full Jitter:** On disconnect, clients wait `random(0, min(60s, 1s * 2^attempt))`, spreading 10M reconnects smoothly over 60+ seconds.
   - **Graceful Rolling Drain:** During deploys, gateways send a custom `RECONNECT_PLEASE (jitter_window_s=120)` control frame before closing sockets so clients migrate smoothly without tripping alarm spikes.
   - **Socket-First, Lazy-Sync Admission:** Under high gateway CPU/load, edge proxies admit lightweight WebSocket reconnects first (using TLS session tickets) while returning a `sync_delay_ms` hint that staggers heavy `GET /v1/sync/inbox` DB reads—protecting ScyllaDB from read stampedes.

```text
  [10M Disconnected Clients] --(Full Jitter: 0..60s + TLS 0-RTT)-->
                                                                  |
  +--------------------------+      (1) Admit Socket              v
  | Edge Gateway Pool        | <--- (Load Shedding / Priority Queue)
  | (epoll / 500K conns/box) |
  +------------+-------------+
               | (2) Lua CAS Register: SET IF epoch > old_epoch
               v
  +------------+-------------+      (3) Staggered Inbox Catch-Up
  | Regional Redis Registry  |      Client waits sync_delay_ms ->
  | uid:did -> gw_id, epoch  |      paginated GET /v1/sync/inbox
  +--------------------------+
```

---

### Deep Dive 2: Guaranteed Ordering, Exactly-Once Delivery & Multi-Device Sync

#### The Bottleneck & Failure Scenario
Ordering in distributed chat is deceptively subtle. If Alice and Bob send messages concurrently from New York and London, relying on client timestamps breaks immediately due to skewed device clocks. Even server-side **Snowflake IDs** (timestamp + worker ID + sequence) are **not strictly contiguous or gap-free** per conversation: two stateless API servers with 5ms NTP clock skew can assign Bob's reply an earlier Snowflake ID than Alice's question, and clients cannot tell whether a gap between ID `10040` and `10095` means *zero missed messages* or *a dropped packet*. Meanwhile, naively fanning out `Delivered` and `Read` receipts in a 500-person group triggers `500 × 500 = 250,000` receipt events per single message!

#### Trade-Off Matrix (Message Ordering & ID Generation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Client Timestamps** | Zero server coordination. | Wild clock skew, replay attacks, broken causal order. | Never. |
| **B. Distributed Snowflake IDs** | Fully stateless, unlimited horizontal write scale. | NTP skew causes out-of-order chats; sparse IDs make **gap detection** impossible during client sync. | Unordered logs, analytics, or global unique `msg_id`s. |
| **C. Per-Conversation Monotonic `seq_id` (Partitioned Sequencer)** | Strictly contiguous (`1, 2, 3...`); instant client **gap detection**; identical order across all devices. | Requires single-writer affinity per `conversation_id` (and fast failover on leader crash). | **Chosen Approach** (iMessage / Teams / Slack / Discord). |

#### Concrete Mechanics
1. **Partitioned Chat Sequencer:** Route every write for a `conversation_id` via consistent hashing (backed by Raft/Etcd lease ownership) to a single **Sequencer Shard Leader**. The leader holds the hot `current_seq_id` in RAM (initialized from ScyllaDB `MAX(seq_id)` on partition load) and increments it atomically (`49101 -> 49102`).
   - **Gap Detection for Free:** If Bob's phone holds `seq_id = 49100` and receives `49102` via WebSocket, it *instantly knows* `49101` was dropped in transit and issues a targeted range fetch `GET /v1/conversations/conv_8841/messages?from=49101&to=49101`.
   - **Idempotency (Exactly-Once Effect):** Each sequencer maintains a short-lived LRU/RocksDB map of `(conversation_id, client_msg_id) -> assigned_seq_id`. If Alice's phone times out waiting for `MSG_ACK` and retries the same `client_msg_id`, the sequencer returns the already-assigned `49102` without writing a duplicate.
2. **Per-Device Sync Cursor (`inbox_seq`):** Every linked device has its own independent `device_inbox` stream with monotonic `inbox_seq`. Marking a message read on Alice's iPhone emits a lightweight `READ_SYNC` control event into Alice's iPad/Mac inboxes so unread badges clear instantaneously across all devices.
3. **Scaling Receipts Without Quadratic Explosion:**
   - **Watermark Compression (Not Per-Message ACKs):** Instead of sending 50 individual `READ` frames when Bob opens a chat with 50 unread messages, Bob's client sends **one** watermark frame: `READ_UPTO(conv_8841, seq_id=49102)`. The server updates `conversation_members.read_seq_id = GREATEST(read_seq_id, 49102)` and emits one coalesced watermark update.
   - **Group Size Cutoff:** For 1:1 and small groups (`<= 50` members), push real-time read watermarks. For medium groups (`51–500`), compute "Read by N" lazily on-demand only when a user long-presses "Message Info". For massive channels (`> 500`), **disable per-user read receipts completely** (only track sender `Sent ✓` and aggregate unread counts).

```text
Alice (Dev 2)               Sequencer (conv_8841)          Bob (Dev 1)
     |                               |                          |
     |-- MSG_SEND (cmsg_99) -------->|                          |
     |                               | 1. Dedup cmsg_99         |
     |                               | 2. seq_id = 49102        |
     |                               | 3. Write Scylla (QUORUM) |
     |<-- MSG_ACK (seq=49102) -------|                          |
     |    [UI: Sent ✓]               |-- Push (seq=49102) ----->|
     |                               |                          |
     |                               |<-- WATERMARK (deliv=49102)
     |<-- Receipt (deliv=49102) -----|    (Batched every 2s)    |
     |    [UI: Delivered ✓✓]         |                          |
     |                               |<-- WATERMARK (read=49102)|
     |<-- Receipt (read=49102) ------|    [UI: Read ✓✓ Blue]    |
```

---

### Deep Dive 3: Group Chat Scaling (Small E2EE Groups `< 500` vs. Massive Teams Channels `100K+`)

#### The Bottleneck & Failure Scenario
Group messaging spans two wildly different worlds:
- **Small Groups (`< 500` members — WhatsApp / iMessage):** High intimacy, E2EE required, every member expects instant push notifications and offline catch-up.
- **Massive Enterprise Channels (`100K+` members — Microsoft Teams Town Halls / Org-Wide Slack `#announcements`):** If the CEO posts a message in a 100,000-person channel and the backend performs naive write-time fan-out to 150,000 `device_inbox` rows + 150,000 gRPC calls + 150,000 APNs pushes, a **single message** triggers a 150K write amplification storm—causing multi-minute lag and saturating ScyllaDB shards.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Fan-Out on Write (Inbox Push)** | Ultra-fast reads; trivial unified per-device sync; supports per-device E2EE. | Catastrophic write amplification (`O(N * D)`) for channels `> 1,000` members. | Small groups (`< 500`), WhatsApp/iMessage. |
| **B. Pure Fan-Out on Read (Channel Pull)** | O(1) write cost regardless of channel size (`100K+`). | Poor mobile push latency; clients must poll hundreds of channels; hard for offline badges. | Massive read-heavy feeds / forums. |
| **C. Hybrid Tiered Architecture (Write Fan-Out `< 500` + Gateway-Aggregated Pub-Sub `>= 500`)** | Keeps `< 200ms` E2EE delivery for 99.9% of chats AND handles `100K+` org channels with O(Gateways) internal hops. | Two delivery code paths; client tracks per-channel cursors for massive channels. | **Chosen Approach** (Teams + WhatsApp Communities). |

#### Concrete Mechanics
1. **Tier 1 — Small Groups (`< 500` members):**
   - Persist **one** canonical message row in `messages (conv_id, seq_id)` (avoiding 500x payload duplication in storage when using Sender Keys / MLS).
   - Fan out lightweight **pointer entries** `(conv_id, seq_id)` to each member's `device_inbox` asynchronously via Kafka (`group.fanout`) and route live pushes via the Session Registry.
2. **Tier 2 — Massive Channels (`500` to `100K+` members):**
   - **Zero Per-Device Inbox Writes:** Persist the message *once* in the `messages` table partitioned by `channel_id`. Never write 100K `device_inbox` rows!
   - **Gateway-Aggregated Pub-Sub (The Secret Weapon):** Suppose 40,000 online employees in `#company-all` are connected across 200 Edge Gateways (~200 employees per gateway). Instead of looking up 40,000 Redis entries and making 40,000 gRPC calls, each Edge Gateway maintains a local in-memory map `channel_id -> [local_socket_fds]` and subscribes **once** to the **Channel Pub-Sub Broker** (Redis Pub-Sub / NATS / Kafka consumer per gateway).
   - When the CEO posts, the backend publishes **1 event** -> **200 gateway deliveries** (a **200x network reduction**), and each gateway fans out locally in RAM over its local sockets in `< 5ms`!
   - **Catch-Up & Push Suppression:** Offline members pull missed messages directly from `messages (channel_id, seq_id > last_read)` when they open the channel (with a lightweight `channel_latest_seq` vector synced on app open to render unread dots). Default push notifications for channels `> 500` are muted unless `@mentioned`.

```text
Small Group (< 500)                 Massive Channel (100K+ Members)
[Sequencer] -> [Kafka Fan-Out]      [Sequencer] -> Write 1x to messages
                   |                                     |
     +-------------+-------------+           (1 Pub-Sub Event per Channel)
     v                           v                       v
[Write N device_inbox]    [Lookup N Redis]     [Channel Pub-Sub Bus]
     |                    [N gRPC pushes ]               |
     v                           v          +------------+------------+
[Offline APNs/FCM]        [Target Gateways] v (1 hop!)                v
                                        [Gateway 1]               [Gateway 2]
                                        (Local RAM fan-out        (Local RAM
                                         to 200 sockets)           to 200)
```

---

### Deep Dive 4: End-to-End Encryption (Signal Protocol & MLS) & Its Architectural Impact

#### The Bottleneck & Failure Scenario
Adding E2EE is not "just encrypt the JSON string." If a platform stores decryption keys or encrypts with a static shared secret, a single compromised phone or server exposes years of past and future messages. Worse, true E2EE breaks half of a standard SaaS messaging architecture—search, media thumbnails, spam filtering, and multi-device history sync.

#### Trade-Off Matrix (Group E2EE Key Management)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pairwise Signal (Client Fan-Out)** | Strongest Forward Secrecy & Post-Compromise Security (PCS). | `O(N)` encryption & upload bandwidth per message—unusable beyond ~10–20 devices. | 1:1 chats + user's own linked devices (Sesame). |
| **B. Signal Sender Keys** | `O(1)` message send (encrypt once with symmetric Sender Key, server fans out ciphertext). | Removing 1 member forces `O(N)` pairwise re-keying; weak PCS until re-keyed. | **Chosen for Groups `<= 500`** (WhatsApp Groups). |
| **C. IETF MLS (TreeKEM)** | `O(log N)` key updates on member join/leave; strong async PCS at massive scale. | Complex tree-state synchronization across concurrent group edits (requires Delivery Service ordering). | **Chosen for Large E2EE Groups `500–50K`** (Teams / Webex / Apple MLS roadmap). |

#### Concrete Mechanics
1. **1:1 E2EE — Signal Protocol (X3DH + Double Ratchet):**
   - **Asynchronous Handshake (X3DH):** Even when Bob is offline, Alice fetches Bob's public **Pre-Key Bundle** (`Identity Key`, `Signed Pre-Key`, and a single-use `One-Time Pre-Key`) from the Key Server, performs 4 Diffie-Hellman exchanges locally, derives a shared `Root Key`, and sends her first encrypted message immediately.
   - **Double Ratchet:** Every single message advances a symmetric KDF chain (providing **Forward Secrecy**: stealing today's key cannot decrypt yesterday's messages). Every time conversation direction switches, clients mix in fresh ephemeral DH keys (providing **Post-Compromise Security**: even if an attacker steals device state today, future exchanges heal security automatically).
2. **Group E2EE (Sender Keys -> MLS TreeKEM):**
   - In groups `<= 500`, Alice generates a random symmetric **Sender Key** and distributes it once to every member via their existing 1:1 Signal sessions. Subsequent messages are encrypted **once** (`O(1)` upload) and ratcheted forward per message. When a member leaves, all remaining members rotate and redistribute fresh Sender Keys.
   - For enterprise E2EE groups (`> 500` up to `50K`, e.g., Teams E2EE meetings/channels), **MLS (RFC 9420) TreeKEM** arranges members as leaves of a binary ratchet tree, cutting membership-change key rotation from `O(N)` to `O(log N)` (~16 operations for 50,000 members!), using our existing Chat Sequencer to serialize `Commit` frames so every member agrees on the exact tree epoch.

```text
  Alice Client                       Server (Blind!)               Bob Client
       |                                    |                           |
       |-- 1. GET /keys/bundle/bob -------->| (Pop 1 OPK atomically)    |
       |<-- {IK_b, SPK_b, OPK_b} -----------|                           |
       |                                    |                           |
       | 2. Local X3DH -> RootKey           |                           |
       | 3. Encrypt media w/ rand AES_Key   |                           |
       |-- 4. PUT Ciphertext Blob --------->| [S3 / CDN]                |
       |                                    |                           |
       | 5. E2EE Msg = Ratchet({text,       |                           |
       |      cdn_url, AES_Key, sha256})    |                           |
       |-- 6. MSG_SEND (Opaque Ciphertext)->|--- Route Ciphertext ----->|
       |                                    |             7. X3DH + Decrypt
       |                                    |             8. Fetch S3 Blob
       |                                    |             9. Verify SHA256
```

3. **Four Architectural Ripple Effects of True E2EE:**
   - **Server-Side Search Is Dead:** Because the server only sees random ciphertext, Elasticsearch cannot index chat text. **Solution:** Maintain an encrypted **on-device SQLite FTS5** full-text search index synced incrementally as messages arrive. *(Note: Enterprise Microsoft Teams defaults to TLS + encryption-at-rest with customer-managed keys in non-E2EE channels specifically to preserve cloud search, compliance eDiscovery, and AI Copilot summaries, offering opt-in E2EE for sensitive calls/chats.)*
   - **Zero Server-Side Media Processing:** Servers cannot resize photos, transcode video, or fetch OpenGraph link previews. **Solution:** The sender's device compresses the video, generates a tiny blurred thumbnail, encrypts the blob with a random `AES-256-GCM` key, uploads ciphertext to S3/CDN, and passes `{cdn_url, aes_key, sha256_hash, encrypted_thumb}` inside the E2EE message envelope. Link previews are generated on the sender's device before encryption.
   - **Multi-Device History Sync (WhatsApp Multi-Device / iMessage):** Each linked device owns its own Signal identity keypair. For **live messages**, Alice's phone encrypts pairwise to all of Bob's devices *and* her own companion devices. For **historical messages** when linking a brand-new laptop, Alice's primary phone bundles recent history into an encrypted archive, uploads it ephemerally to S3, and passes the one-time decryption key to the laptop via a local QR-code authenticated E2EE channel—then the server deletes the blob. (For cloud backups, clients encrypt backups with a key derived from a user passphrase or hardware security module recovery vault.)
   - **Safety Numbers / Key Transparency:** To stop a compromised Key Server from silently swapping Bob's public key (MITM attack), clients verify **Safety Number fingerprints** and audit an append-only **Key Transparency Merkle Log** (like Apple iMessage Contact Key Verification / WhatsApp Auditable Key Directory).

---

### Deep Dive 5: Presence & Typing Indicators Without Melting the Cluster

#### The Bottleneck & Failure Scenario
Presence ("Online", "Last seen 2m ago") and Typing Indicators ("Bob is typing...") look trivial—until you run the math. With **150M concurrent connections** and an average of **200 contacts per user**, if mobile devices flap between 4G/5G and Wi-Fi every 2 minutes, broadcasting every online/offline edge transition to all 200 contacts generates **hundreds of millions of presence events per second**—easily consuming **70–80% of total cluster CPU and egress bandwidth** for a secondary UX feature!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Global Contact-List Push Fan-Out** | Instant status updates everywhere. | Quadratic `O(N * F)` storm; celebrity/org users melt gateways; constant cellular radio wakeups drain battery. | Tiny apps (<100K users). |
| **B. Pure Client Polling (Every 10s)** | Simple stateless API. | Stale status; 15M unnecessary QPS even when nobody changes state. | Low-frequency enterprise status. |
| **C. Bounded Lease TTL + Hysteresis + Lazy Viewport Subscription** | Drops presence traffic by **> 95%**; zero DB writes; isolated bulkhead can shed load instantly. | Slight 100–300ms fetch delay when first opening a chat thread. | **Chosen Approach** (WhatsApp / Teams / Slack). |

#### Concrete Mechanics
1. **Bounded Lease TTL + Flapping Hysteresis (Write Path):**
   - Clients do **not** send separate presence heartbeats; they piggyback a 2-byte ping on the existing WebSocket keepalive every **30 seconds**.
   - Gateways refresh a lightweight regional Redis key `pres:{user_id} -> {status, last_active_ts}` with a **90-second TTL** (only writing to Redis on state change or every 45s to halve Redis write QPS).
   - **Disconnect Hysteresis (Anti-Flapping):** When a mobile socket drops on a tunnel/elevator handoff, do **not** broadcast `OFFLINE` immediately. Wait a **15–20s grace window**; if the user reconnects within 20s, zero `OFFLINE -> ONLINE` churn is emitted!
2. **Lazy On-Demand Subscription Fan-Out (Read Path):**
   - Never push presence for all 200 contacts or 50,000 org colleagues.
   - When Alice opens her chat list or clicks into Bob's thread, her client sends a lightweight `PRES_SUB([u_bob, u_carol, ...])` capped strictly at the **~20–50 users currently visible in her viewport** (with a short 5-minute subscription TTL).
   - The Presence Service returns a single batched `MGET` snapshot from Redis and registers Alice's gateway on a lightweight in-memory Pub-Sub channel for *only* those subscribed IDs. When Alice backgrounds the app, subscriptions expire automatically.
3. **Ephemeral Fire-and-Forget Typing Indicators:**
   - **Client-Side Debounce:** While Alice types, her client sends at most one `TYPING_START` frame every **3–5 seconds** (not per keystroke!). Bob's client auto-clears the "typing..." animation after 6 seconds of silence.
   - **Zero Persistence & Strict Load Shedding:** Typing frames bypass ScyllaDB and Kafka entirely—routed directly Gateway -> Session Registry -> Target Gateway (and disabled in groups `> 50` members). If gateway CPU crosses 75%, typing frames are the **very first traffic dropped**.

```text
Alice opens Bob's chat              Presence Svc (Isolated Pool)
         |                                      |
         |-- 1. PRES_SUB([u_bob], ttl=5m) ----->|-> Redis MGET pres:u_bob
         |<-- Snapshot: {u_bob: ONLINE} --------|
         |                                      |
         |   (Bob's 4G drops in elevator)       |<- GW_B: socket closed
         |   (15s hysteresis timer suppresses   |   Wait 15s grace...
         |    flapping if Bob reconnects!)      |   If still gone:
         |<-- Push: {u_bob: OFFLINE, ts} -------|   publish to active subs
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Edge Gateway Crash (500K sockets dropped)** | 500K users lose live push; reconnect storm hammers Auth & ScyllaDB. | Clients reconnect via **exponential backoff + full jitter** using TLS 0-RTT tickets to healthy gateways; Session Registry entries auto-expire in 90s (or are overwritten atomically via `conn_epoch` CAS). |
| **Chat Sequencer Leader Crash** | Affected `conversation_id` shard stalls writes; risk of duplicate or out-of-order `seq_id`. | Raft/Etcd lease expires in `< 5s`; standby promotes with a higher **fencing epoch**, reads `MAX(seq_id)` from ScyllaDB `LOCAL_QUORUM`, and resumes monotonic allocation cleanly. |
| **Regional Redis Session Registry Outage** | Routers cannot locate online sockets; live push drops. | **Graceful Fail-Open to Push / Fallback:** Messages still persist durably in ScyllaDB (`MSG_ACK` stays green!); routers fall back to APNs/FCM silent wakeups while gateways repopulate a warm standby Redis shard over 30–60s via heartbeats. |
| **APNs / FCM Throttling or Outage** | Offline mobile users miss wakeups; push worker queues back up. | Separate Kafka topic (`push.apns`, `push.fcm`) with per-provider circuit breakers and coalescing ("3 new messages" instead of 3 separate pushes); messages remain safely in `device_inbox` for sync whenever the user opens the app. |
| **Full Region Outage (e.g., `us-east-1` down)** | Regional users disconnected; cross-region chats stall. | Anycast DNS / Geo-LB shifts WebSocket connections to nearest healthy region (`us-west-2`); ScyllaDB multi-region async replication (or Spanner/CockroachDB quorum for metadata) preserves durability (`RPO < 1s`, `RTO < 60s`). |

### Resiliency, Load Shedding & Backpressure
During global spikes (New Year's Eve midnight hits **10M+ msgs/sec** across time zones), we enforce a **4-Tier Priority Load-Shedding Ladder** at the Edge Gateways:
1. **Tier 3 (Shed First at 70% CPU):** Typing indicators, link preview fetches, online presence broadcasts.
2. **Tier 2 (Shed at 80% CPU):** Read/Delivered receipt pushes, large channel (`> 500`) non-mention pushes.
3. **Tier 1 (Throttle at 90% CPU):** Media upload pre-signing, historical scroll-back pagination (`GET /sync`).
4. **Tier 0 (Never Shed):** 1:1 & small-group `MSG_SEND` persistence and live delivery.

### Observability, Privacy & Day-2 Security
- **Golden SLIs / Alerts:**
  - *Delivery Correctness (P0):* Out-of-order `seq_id` anomaly count (`0`), duplicate delivery rate post-dedup, silent message loss rate (end-to-end synthetic canary bots sending 1:1 and group pings every 5s across every region pair).
  - *Latency & Health:* E2E online delivery latency (`p50/p99`), gateway socket count + TCP retransmit rate, sequencer lock contention, Kafka fan-out consumer lag, and APNs/FCM push latency.
- **Metadata Minimization & Zero-PII Logging:** Under E2EE, never log plaintext (impossible anyway), IP-to-recipient correlation graphs, or decryption failure details tied to user IDs. Trace delivery hops with ephemeral randomized `trace_id`s scrubbed after 7 days.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you implement Message Edits, "Delete for Everyone," and Disappearing Messages in an E2EE system?**
> Never mutate or trust an in-place DB update alone—offline devices need the mutation too! Model edits and deletes as **new ordered control messages** (`seq_id = 49105, msg_type = EDIT|TOMBSTONE, target_seq_id = 49102`) encrypted end-to-end just like normal chat messages. Recipients' devices apply the edit or purge local SQLite rows upon decrypting the tombstone, while the server overwrites the original ciphertext blob with empty bytes (or expires it via ScyllaDB row TTL for disappearing messages).

**Q2: Mobile cellular carriers silently drop idle NAT mappings without sending a TCP FIN/RST ("zombie connections"). How do you detect and prevent black-holed messages?**
> TCP keepalives alone are too coarse and often ignored by mobile NATs. Enforce **application-level WebSocket heartbeats** (PING/PONG every 30s) plus **per-message delivery ACKs** (`MSG_DELIVERED`) with a tight `3–5s` timeout. If Gateway B pushes a frame to Bob's socket and gets no application ACK within 5s, it immediately tears down the zombie socket, removes the Redis session, and triggers an APNs/FCM push wakeup so the message is never silently stranded.

**Q3: How do you support Spam & Abuse Moderation (CSAM, phishing, mass-scam bots) when the server cannot read E2EE message content?**
> Combine three privacy-preserving layers: (1) **User-Initiated Franking Reports**—when Bob clicks "Report Spam," his client decrypts and forwards the last 5 messages *plus* cryptographic HMAC proofs ("Message Franking") proving Alice actually sent them; (2) **Behavioral Metadata ML**—flag accounts exhibiting bot graphs (messaging 500 non-contacts/hour, high block rates, freshly registered SIMs, identical payload byte-lengths blasted at high velocity); and (3) **Forwarding Limits**—cap viral forwards (e.g., WhatsApp's "Forwarded many times" limit of 1 chat at a time) using a server-tracked forward counter.

**Q4: How do you handle Message Reactions (`❤️`, `👍`) and Threaded Replies without bloating message history or triggering receipt storms?**
> Model a reaction as a lightweight append-only event referencing `target_seq_id` (`REACTION_ADD|REMOVE`), but maintain a materialized **reaction summary aggregate** (`{emoji: count}` + last N reactors) per message in a compact `message_reactions` table (or CRDT/LWW-Element-Set per `(msg_id, user_id, emoji)`). In massive Teams channels (`100K+`), coalesce reaction count deltas over 1–2 second windows on the Pub-Sub broker so 5,000 simultaneous `🎉` clicks broadcast as **1 aggregated counter update** instead of 5,000 WebSocket frames.

**Q5: What happens if a user sends 5 messages while offline on an airplane, and other group members send 20 messages before the plane lands?**
> Offline drafts sit in the client's local SQLite outbox with provisional local timestamps and stable `client_msg_id`s. Upon landing, the client first runs `GET /v1/sync/inbox` (fetching the 20 server-ordered messages `seq 101..120`) and then flushes its 5 queued outbox messages sequentially. The Chat Sequencer assigns them `seq 121..125`—preserving **causal truth** (the sender didn't see `101..120` until landing, and nobody's history rewrites backward in time).

**Q6: How do you route cross-region conversations (e.g., Alice in London, Bob in Tokyo) with minimal latency and strict ordering?**
> Pin each `conversation_id` to a single **Home Region** (typically the creator's region, or dynamically migrated if all participants relocate) where its authoritative Chat Sequencer lives. Alice's WebSocket terminates locally at the **London Edge Gateway** (eliminating cross-ocean TCP/TLS handshake RTTs), which tunnels the `MSG_SEND` over persistent, pre-warmed private backbone gRPC connections (AWS Global Accelerator / Meta Express Backbone) to the Tokyo Home Sequencer, then streams directly back to Bob's Tokyo Edge Gateway in one clean backbone hop.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Connection Layer** | **Stateful Edge Gateways** (`epoll`/`io_uring`, 500K sockets/node, TLS 1.3 / QUIC 0-RTT) + **Regional Redis Session Registry** (`uid:did -> gw_id, epoch`) w/ Lua CAS fencing. |
| **Reconnect Storms** | Client **exponential backoff + full jitter** + graceful drain hints + **socket-first, staggered lazy inbox sync** admission control. |
| **Ordering & Sync** | **Per-conversation monotonic `seq_id`** (partitioned Sequencer Leader) for strict order + instant gap detection; `client_msg_id` dedup; per-device `device_inbox` cursor catch-up. |
| **Storage & Sharding** | **ScyllaDB/Cassandra** partitioned by `(conversation_id, YYYYMM)` for messages & `(user_id, device_id)` for inbox; **Sharded Postgres** for groups & atomic OPKs; **S3+CDN** for encrypted media. |
| **Receipts Scaling** | **Monotonic Watermarks** (`delivered_upto_seq`, `read_upto_seq`), batched updates; disable per-member read receipts above ~50–100 group members. |
| **Group Scaling** | **Hybrid Fan-Out:** Write-time fan-out for small E2EE groups (`< 500`); **Channel-Centric Pull + Gateway-Aggregated Pub-Sub** (`O(Gateways)` hops) for `100K+` Teams channels. |
| **E2EE Architecture** | **Signal X3DH + Double Ratchet** (1:1); **Sender Keys** (`<= 500`) / **MLS TreeKEM** (`O(log N)` for large groups). Breaks server search -> on-device FTS5; client-encrypted media blobs. |
| **Presence & Typing** | Piggybacked 30s heartbeats -> **90s Redis lease** + **15s disconnect hysteresis** + **lazy viewport subscriptions** (<= 50 contacts); fire-and-forget debounced typing (shed first under load). |
