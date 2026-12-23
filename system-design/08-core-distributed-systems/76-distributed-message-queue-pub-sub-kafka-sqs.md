# Design a Distributed Message Queue / Pub-Sub Broker (Kafka / SQS)

> **Target Context:** Messaging Infrastructure (Rubrik, Amazon, Salesforce, Goldman Sachs, Microsoft, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Message Queue / Pub-Sub Broker is the central nervous system of modern cloud infrastructure. It decouples high-velocity event producers from heterogeneous downstream consumers—powering everything from Goldman Sachs trade-capture pipelines and Amazon order fulfillment workflows to Salesforce tenant audit streams and Rubrik backup job orchestration. Rather than forcing upstream services to know about every downstream caller or absorb traffic spikes synchronously, the broker provides a durable, horizontally scalable shock absorber with configurable ordering, delivery, and replay guarantees.

Three fundamental architectural tensions make building this system at 10M+ messages/sec notoriously difficult:

1. **Ordered Replayable Event Log (Kafka) vs. Competing-Consumer Work Queue (SQS):** Streaming analytics and CDC demand strictly ordered, append-only logs that multiple independent subscriber groups can replay from any historical offset. Background job processing demands per-message acknowledgment, visibility timeouts, and elastic scaling beyond partition counts—without one slow or poisoned message blocking the entire partition.
2. **10M+ msg/sec Zero-Copy Throughput vs. Synchronous Multi-AZ Durability (RPO = 0):** Hitting tens of gigabytes per second requires avoiding random disk seeks, JVM garbage collection pauses, and redundant kernel-to-user-space memory copies. Yet financial and enterprise workloads refuse to lose a single acknowledged message even if an entire Availability Zone catches fire.
3. **Coupled Compute & Local Storage vs. Elastic Scaling & Long Retention:** Storing petabytes of multi-week retention on broker-attached NVMe drives forces over-provisioning hundreds of extra brokers solely for disk space—and turns every broker replacement or partition rebalance into a multi-terabyte network storm.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Topic & Queue Lifecycle:** Create, configure, and manage multi-tenant topics/queues with tunable partition counts, retention policies (time, size, or log compaction), and replication factors.
2. **Durable High-Throughput Publish:** Ingest batched messages with optional partition keys (for ordering), compression, and configurable durability (`acks=0|1|all`) plus idempotent/transactional writes.
3. **Dual Consumption Models:**
   - **Pub-Sub Streaming (Consumer Groups):** Multiple independent consumer groups read the same immutable stream at their own pace with ordered, replayable offset checkpoints.
   - **Competing-Consumer Queuing (SQS / Share Groups):** Workers dynamically pull individual messages with lease-based visibility timeouts, per-message `ACK`/`NACK`, and automatic redelivery or Dead-Letter Queue (DLQ) routing.
4. **Time-Travel Replay & Log Compaction:** Seek consumers by offset or timestamp to reprocess historical data, and support key-based compaction for state-changelog topics.
5. **Exactly-Once Semantics (EOS) & Multi-Tenant Isolation:** Prevent duplicate writes across retries, support atomic consume-transform-produce transactions, and enforce per-tenant throughput quotas.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **10M msg/sec sustained (~10 GB/s ingress)**; **25M msg/sec peak (~25 GB/s)** with horizontal linear scaling. |
| **Latency** | Produce `acks=all`: `< 15ms` p99 (cross-AZ); End-to-end delivery (tailing consumer): `< 20ms` p99. |
| **Availability** | **99.99%** cluster availability across 3 AZs; zero manual intervention on single-broker or single-AZ failure. |
| **Durability & RPO/RTO** | **Zero data loss (RPO = 0)** for committed messages under single-broker/AZ failure; automated leader failover **RTO < 10s**. |
| **Ordering & Delivery** | Strict FIFO ordering **within a partition** (or FIFO Message Group); At-Least-Once default, **Exactly-Once (EOS)** opt-in. |
| **Retention** | Configurable from hours to **30+ days** (up to 5 years for compliance archives) without degrading live tail latency. |
| **Security & Multi-Tenancy** | mTLS in transit, SASL/OAuthBearer auth, fine-grained topic/group ACLs, KMS encryption at rest, noisy-neighbor quotas. |

### Out of Scope
- Complex stateful stream processing (windowed SQL joins, CEP—delegated to Apache Flink / Kafka Streams).
- Schema Registry UI, CI/CD schema evolution governance, and data lineage catalogs.
- Edge IoT protocol adapters (MQTT, AMQP 0-9-1, STOMP—handled by stateless edge gateways).

---

## 3. Back-of-the-Envelope Estimations

Assume a global multi-tenant enterprise messaging cluster (Amazon / Microsoft / Salesforce scale) handling **10M messages/sec average** with **1 KB average payload** (uncompressed), **2.5x peak bursts**, **Replication Factor (RF) = 3**, and an average **3x consumer fan-out**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Ingress Rate (Avg / Peak)** | 10M msg/s × 1 KB (2.5x peak) | **10 GB/s avg / 25 GB/s peak** |
| **Replication Bandwidth** | 2 followers × ingress (RF = 3) | **20 GB/s avg / 50 GB/s peak** |
| **Consumer Egress (3x Fan-Out)** | 3 subscriber groups × ingress | **30 GB/s avg / 75 GB/s peak** |
| **Total Cluster Network I/O** | Ingress + Replication + Egress | **60 GB/s avg / 150 GB/s peak** |
| **Daily Raw Ingress Volume** | 10 GB/s × 86,400 s | **864 TB/day raw** |
| **Daily Storage (3x LZ4 + RF=3)** | (864 TB / 3 compression) × 3 RF | **~864 TB/day on local NVMe** |
| **Hot Local Tier (24h Compressed)** | 1 day local NVMe across cluster | **~864 TB NVMe (~1.2 PB raw cap)** |
| **Cold Tiered Storage (30d S3)** | 288 TB/day compressed × 30d (RF=1 on S3) | **~8.6 PB on Object Storage** |
| **Broker Fleet Sizing** | 150 GB/s peak / (2.5 GB/s usable NIC × 50%) | **~120 brokers (40 per AZ × 3 AZs)** |
| **Cluster OS Page Cache RAM** | 120 brokers × 220 GB page cache | **~26.4 TB hot tail RAM (~44 min)** |

### Architectural Implications
- **Network + Disk I/O Dictate Zero-Copy & Page Cache:** Moving **150 GB/s** across 120 brokers (~1.25 GB/s per broker) will crush any broker that deserializes records on the JVM heap or executes random B-tree writes. Brokers must stream opaque compressed batches sequentially into the **OS Page Cache** and serve tailing consumers directly from RAM via Linux **`sendfile()`** zero-copy.
- **Tiered Storage is Non-Negotiable for Long Retention:** Storing 30 days on local NVMe with RF=3 would demand **~26 PB of local SSD**—requiring **1,000+ brokers** just for disk slots! Offloading closed immutable segments to S3/GCS (which provides 11-nines durability natively without 3x broker replication) shrinks the fleet by **8x** and cuts broker replacement time from hours to minutes.
- **Control Plane vs. Data Plane Separation:** Managing 500K+ partitions across 120+ brokers with sub-10s failover requires an isolated, Raft-backed **KRaft Controller Quorum** so metadata consensus never contends with 150 GB/s of data-plane I/O.

---

## 4. Core Entities, Storage Layout & Unified Data Model

Unlike an OLTP database where rows are mutated in place, a messaging broker models data as **immutable, append-only partitioned commit logs** paired with lightweight mutable coordination state.

### Core Domain Entities
- **Topic & Partition:** A logical stream sharded into $P$ ordered, immutable **Partitions**. Each partition has a single **Leader** broker (serving all writes and default reads) and $RF - 1$ **Follower** replicas across distinct AZs.
- **Record Batch:** The atomic unit of network transfer, compression, CRC32C checksum, and disk append—amortizing syscall and header overhead across dozens or hundreds of messages.
- **Segment Files (`.log`, `.index`, `.timeindex`):** Each partition is rolled into fixed-size immutable files (e.g., 1 GB) so old data can be deleted, compacted, or uploaded to S3 in $O(1)$ without rewriting active logs.
- **Coordination State (Internal Compacted Topics):**
  - `@metadata` (KRaft): Cluster topology, broker registrations, partition leader/ISR epochs, and ACLs.
  - `__consumer_offsets`: Pub-Sub consumer group committed offsets keyed by `(group_id, topic, partition)`.
  - `__share_group_state`: Competing-consumer queue state (SPSO, in-flight acquired ranges, delivery counts).
  - `__transaction_state`: 2PC coordinator state for Exactly-Once multi-partition transactions.

### Storage Engine Selection
| Layer / Workload | Engine | Why |
| :--- | :--- | :--- |
| **Control Plane Metadata** | **KRaft (Raft Consensus Log)** | Strongly consistent linearizable metadata (`@metadata`), eliminates external ZooKeeper split-brain, scales to millions of partitions. |
| **Hot Partition Data Plane** | **Custom Segmented Append-Only Log on Local NVMe + OS Page Cache** | Sequential disk I/O saturates NVMe bandwidth (~3 GB/s); zero-copy `sendfile()` bypasses user-space buffers and GC pauses. |
| **Warm / Cold Historical Data** | **Object Storage (S3 / GCS) Tiered Segments** | 10x cheaper per TB than replicated NVMe; decouples retention from broker compute; isolates cold catch-up reads from live tail I/O. |

### On-Disk Partition Segment & Sparse Index Layout

```text
Partition Dir: orders-04/
+-------------------------------------------------------------------------+
| 00000000000010000000.log        (Closed Segment -> Offloaded to S3)     |
| 00000000000020485120.log        (Active Local NVMe Segment, up to 1 GB) |
| 00000000000020485120.index      (Sparse Offset -> Byte Pos, per 4 KB)   |
| 00000000000020485120.timeindex  (Sparse Timestamp -> Offset)            |
| leader-epoch-checkpoint         (Epoch -> Start Offset for truncation)  |
+-------------------------------------------------------------------------+

Active .log File (Append-Only Record Batches):
+-------------------------------------------------------------------+
| Batch Header: baseOffset | len | crc32c | attr | PID | epoch |seq |
| Records (LZ4/Zstd compressed): [rec_0, rec_1, ..., rec_k]         |
+-------------------------------------------------------------------+

Sparse .index (Memory-Mapped mmap; Binary Search -> Short Linear Scan):
+-------------------+-------------------+
| Rel Offset (4 B)  | File Byte Pos (4B)|  <-- 8 bytes/entry!
| 0                 | 0                 |      Lookup offset 20485305:
| 142               | 4,120             |      1. Binary search .index -> 142
| 289               | 8,312             |      2. Seek .log to byte 4,120
+-------------------+-------------------+      3. Scan <= 4 KB to exact offset
```

---

## 5. API & Wire Protocol Contract

Production brokers expose a compact **binary TCP/gRPC framing protocol** (with pipelining and zero-copy framing) alongside an optional HTTP/gRPC proxy for serverless SQS-style callers. Every mutating RPC carries tenant auth context (mTLS/SASL principal) and deterministic idempotency metadata.

### 1. Produce Record Batch (Pub-Sub & Queue Ingress)
```text
RPC ProduceBatch (Client -> Partition Leader)
Headers: { tenant_id, correlation_id, auth_token }
Payload: {
  topic: "payments.events", partition: 4,
  acks: "ALL",              // 0 | 1 | ALL (-1)
  producer_id: 98102,       // Assigned by broker for EOS/Idempotency
  producer_epoch: 3,        // Fences zombie producers
  base_sequence: 44100,     // Monotonic per (PID, partition)
  compression: "ZSTD",
  records: [ { key: "acct_99", value: <bytes>, headers: {...} }, ... ]
}
Response: { error_code: OK, base_offset: 20485305, throttle_ms: 0 }
```

### 2. Fetch Log Batch (Pub-Sub Consumer Group Pull)
```text
RPC FetchLog (Consumer -> Partition Leader / Closest Rack Follower)
Payload: {
  topic: "payments.events", partition: 4,
  fetch_offset: 20485305,
  max_bytes: 1048576,       // 1 MB batch pull
  max_wait_ms: 200,         // Long-poll to avoid busy-spin
  isolation_level: "READ_COMMITTED"  // Respects LSO for EOS
}
Response: {
  high_watermark: 20489000, lso: 20488950, batch_bytes: <zero-copy>
}
```

### 3. Commit Consumer Group Offset
```text
RPC CommitOffset (Consumer -> Group Coordinator)
Payload: {
  group_id: "fraud-scorer-v2", generation_id: 14, member_id: "pod-7a",
  offsets: [ { topic: "payments.events", partition: 4, offset: 20485400 } ]
}
Response: { error_code: OK }
```

### 4. Competing-Consumer Queue Operations (SQS / KIP-932 Share Group Mode)
```text
RPC ShareFetch (Worker -> Share-Partition Leader)
Payload: {
  group_id: "pdf-invoice-workers", max_records: 10,
  visibility_timeout_ms: 30000       // Per-message lease duration
}
Response: {
  acquired_records: [ { offset: 5102, delivery_count: 1, value: <bytes> } ]
}

RPC ShareAcknowledge (Worker -> Share-Partition Leader)
Payload: {
  group_id: "pdf-invoice-workers", partition: 4,
  acks: [
    { offset: 5102, type: "ACCEPT" },  // Done; delete/advance SPSO
    { offset: 5103, type: "RELEASE" }, // Transient fail; retry now
    { offset: 5104, type: "REJECT" }   // Poison pill -> archive/DLQ
  ]
}
```

### 5. Transactional Coordination (EOS)
```text
RPC InitProducerId(transactional_id) -> { producer_id, producer_epoch }
RPC AddPartitionsToTxn(txn_id, partitions[]) -> { OK }
RPC EndTxn(txn_id, producer_id, epoch, result: "COMMIT" | "ABORT") -> { OK }
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture strictly isolates the **Control Plane** (KRaft Quorum) from the **Data Plane** (Multi-AZ Broker Fleet + Tiered S3 Storage), enabling clients to talk directly to partition leaders without an intermediate routing bottleneck.

```text
+-----------------------------------------------------------------------+
|                    CONTROL PLANE (KRaft Quorum)                       |
|  [Controller 1 (Active)] <--Raft--> [Controller 2] <--Raft--> [C3]    |
|  Stores @metadata log: Topics, Leaders, ISR, Epochs, ACLs, Quotas     |
+-----------------------------------+-----------------------------------+
                                    | Metadata Heartbeats & Push Diffs
                                    v
+-----------+   Direct Produce/Fetch (Cached Metadata)    +-------------+
| Producers +--------------------+----------------------->|  Consumers  |
| (Batch,   |                    |                        | - Pub-Sub   |
|  PID+Seq) |                    v                        | - Share/SQS |
+-----------+   +------------------------------------+    +------+------+
                |      DATA PLANE (3-AZ Cluster)     |           ^
                |                                    |           |
                |  [AZ-1: Broker A]   [AZ-2: Bkr B]  |   Zero-Copy
                |  +--------------+   +-----------+  |   sendfile()
                |  | P0 Leader    +-->| P0 Follow |  |   from Page
                |  | (Page Cache) |   | (ISR)     |  |   Cache (Hot)
                |  +------+-------+   +-----------+  |           |
                |         |                          |           |
                |  [AZ-3: Broker C]   [Coordinators] |           |
                |  +--------------+   +-----------+  |           |
                |  | P0 Follower  |   | Group /   |  |           |
                |  | (ISR)        |   | Share /   |  |           |
                |  +--------------+   | Txn State |  |           |
                |         |           +-----------+  |           |
                +---------+--------------------------+           |
                          | Async Offload (Closed Segments)      |
                          v                                      |
                +------------------------------------+           |
                |  Tiered Object Storage (S3 / GCS)  +-----------+
                |  Immutable Historical Segments     | Cold Replay
                +------------------------------------+
```

### Write Path Walkthrough (Durable Produce)
1. **Metadata Discovery & Routing:** The Producer bootstraps once against any broker to cache the cluster metadata map (`topic-partition -> leader broker`). It hashes the message `key` (`murmur2(key) % num_partitions`)—or uses sticky batching if unkeyed—to pick the target partition.
2. **Client Batching & Compression:** The Producer accumulates messages into an in-memory per-partition buffer (up to `batch.size=64KB` or `linger.ms=5ms`), compresses the batch with LZ4/Zstd, attaches `(PID, epoch, base_sequence)`, and transmits a single `ProduceBatch` RPC directly to the **Partition Leader**.
3. **Validation & Sequential Append:** The Leader validates ACLs, quota budget, CRC32C checksum, and sequence continuity, assigns consecutive offsets, and performs an $O(1)$ sequential append to the active `.log` file in the **OS Page Cache** (updating its **Log End Offset, LEO**).
4. **In-Sync Replication:** Follower brokers in AZ-2 and AZ-3 continuously pull new batches from the Leader via `Fetch` RPCs and append them to their local OS Page Caches.
5. **High Watermark & ACK:** Once all replicas in the **In-Sync Replica (ISR)** set confirm receipt up to offset $N$ (with `acks=all` and `ISR >= min.insync.replicas`), the Leader advances the **High Watermark (HW)** to $N$ and returns `OK` to the Producer.

### Read Path Walkthrough (Pub-Sub Tail & Competing-Consumer Queue)
1. **Pub-Sub Hot Tail Read:** A Consumer Group member sends `FetchLog(offset=N)` to the Partition Leader (or its local-AZ Follower via Rack-Aware Follower Fetching to save cross-AZ egress fees). Because offset $N$ is below the **High Watermark** (and **LSO** for `read_committed`) and resides in the **OS Page Cache**, the broker invokes `sendfile()` to stream compressed bytes directly from Page Cache to the NIC without touching user-space memory.
2. **Cold Catch-Up Read:** If a consumer seeks back 14 days to a closed segment already evicted from local NVMe, the broker checks the Remote Segment Index, streams the segment range from **S3 Tiered Storage**, and serves it without polluting the live hot Page Cache.
3. **Competing-Consumer Queue Read (SQS / Share Group):** A worker calls `ShareFetch`. The Share-Partition Leader marks $K$ unacquired offsets as `ACQUIRED` with a 30s visibility lease and returns them. When the worker finishes, `ShareAcknowledge(ACCEPT)` commits the state; if the worker crashes, the lease expires and another worker automatically acquires those exact offsets.

---

## 7. Deep Dives & Architectural Trade-Offs

Our baseline works cleanly at steady state, but five hard distributed systems walls appear at 10M+ msg/sec production scale. Let's solve each one concretely.

---

### Deep Dive 1: Unifying Pub-Sub Logs (Kafka) & Competing-Consumer Queues (SQS / KIP-932 / Pulsar)

#### The Bottleneck & Failure Scenario
Classic Kafka enforces a strict rule: **at most one consumer per partition within a consumer group**. That works brilliantly for fast streaming transformations, but breaks down for variable-latency work queues (e.g., Rubrik backup snapshots or AI document processing taking 100ms to 30s per message):
1. **Parallelism Cap:** If a topic has 16 partitions and traffic spikes 10x, spinning up 100 worker pods leaves 84 pods completely idle unless you over-partition upfront (hurting metadata and leader election latency).
2. **Head-of-Line (HoL) Blocking:** Because Pub-Sub commits a single linear cursor (`offset = 500`), if message `501` fails repeatedly (poison pill) or takes 60 seconds, messages `502..999` cannot be committed independently.
Conversely, pure **AWS SQS** scales workers elastically via per-message visibility timeouts, but deletes messages upon acknowledgment—making multi-subscriber fan-out and historical time-travel replay impossible.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure Partitioned Log (Classic Kafka)** | Maximum sequential throughput; strict per-partition ordering; effortless multi-group replay. | Consumers capped at partition count; HoL blocking on slow/poison items. | Event streaming, CDC, telemetry, ledger logs. |
| **B. Pure Point-to-Point Queue (AWS SQS)** | Unlimited worker fan-out; per-message visibility lease & DLQ; zero partition management. | Destructive reads (no replay); no native multi-group pub-sub; Standard SQS is unordered. | Stateless background job/task queues. |
| **C. Unified Log + Share Groups / Shared Subscriptions (Kafka KIP-932 / Apache Pulsar)** | Single durable storage engine serves **both** ordered pub-sub groups AND competing-consumer queues on the same topic; full replay + per-message ACK. | Extra in-memory lock window and state persistence (`__share_group_state`); relaxes strict ordering within a Share Group. | **Chosen Unified Architecture** (Enterprise Messaging Platform). |

#### Concrete Mechanics
Keep the immutable partitioned append-only log as the universal storage primitive, and layer a **Share-Partition State Machine** (modeled after Kafka KIP-932 / Pulsar Shared Subscriptions) on the Partition Leader for queue-mode consumer groups:
1. **Sliding In-Flight Window (`SPSO`):** Instead of one committed offset, the leader tracks a **Share-Partition Start Offset (SPSO)**—the oldest non-terminal offset—plus a bounded in-memory map of offsets `[SPSO .. SPSO + W]` (e.g., $W = 2000$ in-flight records).
2. **Per-Record Lifecycle & Lease:** Multiple workers in the same Share Group fetch disjoint subsets of records from the **same** partition. Each record transitions through explicit states persisted as compact deltas to `__share_group_state`:

```text
                  +-----------+
                  | AVAILABLE |<--------------------+
                  +-----+-----+                     |
                        | ShareFetch                | Visibility Lease
                        | (lock + timer)            | Expires OR
                        v                           | ShareAck(RELEASE)
                  +-----+-----+                     | (delivery_count < max)
        +---------+ ACQUIRED  +---------------------+
        |         +-----+-----+
        |               | ShareAck(REJECT) OR
        |               | delivery_count >= max_deliveries
        | ShareAck      v
        | (ACCEPT) +----+-----+
        v          | ARCHIVED |---> (Optional DLQ Topic Routing)
  +-----+------+   +----+-----+
  |ACKNOWLEDGED|        |
  +-----+------+        | (Both terminal states allow SPSO to slide forward)
        +-------+-------+
                v
         [Advance SPSO]
```
3. **Result:** A streaming analytics team reads `orders` via a standard Consumer Group (ordered, replayable), while a fleet of 200 elastic worker pods simultaneously processes `orders` via a Share Group on just 16 partitions—with zero head-of-line blocking and automatic poison-pill isolation.

---

### Deep Dive 2: Storage Engine, OS Page Cache, Zero-Copy (`sendfile`) & Tiered Storage

#### The Bottleneck & Failure Scenario
At **60–150 GB/s** total cluster I/O, two performance cliffs destroy naive brokers:
1. **CPU & Memory Copy Wall:** A classic application reading from disk into JVM heap (`read()`) and writing to a socket (`write()`) performs **4 context switches** and **4 data copies** per packet—burning CPU cores and triggering multi-second Stop-the-World GC pauses on 200 GB heaps.
2. **Storage-Compute Coupling Wall:** Storing 30 days of data on local NVMe (26 PB with RF=3) requires 1,000+ brokers. Worse, when a single broker fails, replacing it means streaming 20+ TB of historical segments across the network, saturating NICs and degrading live p99 latency for hours.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. LSM / B-Tree Storage Engine (RocksDB / InnoDB)** | Supports random key updates and point lookups. | Write amplification from compaction; random I/O; breaks zero-copy streaming. | OLTP databases, KV stores. |
| **B. Local Append-Only Log Only (Legacy Kafka)** | Ultra-fast sequential I/O + zero-copy. | Retention couples directly to broker count; slow terabyte-scale rebalances. | Short retention (<24h) clusters. |
| **C. Append-Only Log + OS Page Cache + `sendfile()` + Tiered Storage (S3)** | Saturates NVMe & NIC at minimal CPU; tiny JVM heap (<32 GB); instant broker recovery; 10x cheaper long retention. | Slight extra latency (~50–150ms) on cold historical reads from S3; needs RemoteLogMetadata index. | **Chosen Approach** (Modern Kafka / WarpStream / Pulsar). |

#### Concrete Mechanics
1. **OS Page Cache Over Application Heap:** Brokers intentionally keep a small heap (e.g., 16–32 GB) and leave **~85% of RAM (220 GB/broker)** to the Linux **OS Page Cache**. Producers append sequential compressed bytes into the Page Cache; the OS flushes dirty pages asynchronously to NVMe in large coalesced blocks. Tailing consumers read directly from Page Cache RAM—achieving near-zero disk reads at steady state!
2. **Linux `sendfile()` Zero-Copy Path:** Instead of pulling bytes into user space, the broker invokes `sendfile(socket_fd, file_fd, offset, len)`. Note: when TLS is enabled, brokers use **Kernel TLS (`kTLS`)** so encryption happens in-kernel without losing zero-copy.

```text
Standard Read/Write (4 Context Switches, 4 Copies -> CPU Bottleneck):
[NVMe] --DMA--> [Kernel Page Cache] --CPU--> [User Heap]
                                                  |
[NIC]  <--DMA-- [Kernel Socket Buf] <--CPU--------+

Zero-Copy sendfile() + Scatter-Gather DMA (2 Switches, 2 Copies):
[NVMe] --DMA--> [Kernel Page Cache] --(Descriptor Only)--> [Kernel Socket Buf]
                         |                                         |
                         +--------------Direct DMA---------------->+--> [NIC]
```

3. **Log Compaction (For State Topics):** For changelog topics (like `__consumer_offsets` or entity snapshots), background Cleaner threads scan closed segments in two passes: build an in-memory offset map of `(hash(key) -> latest_offset)` on the dirty tail, then rewrite segments keeping only the latest record per key and dropping expired **tombstone (`value=null`)** records after `delete.retention.ms`.
4. **Tiered Storage (KIP-405):** As soon as an active 1 GB segment rolls over and becomes immutable (and below the High Watermark), an async **Remote Log Manager** uploads `(segment.log, .index, .timeindex)` to S3/GCS and writes a pointer to `__remote_log_metadata`. Local NVMe retains only the last 12–24 hours. When a broker crashes and a new node joins, it only copies the tiny active hot tail (~20 GB) instead of 20 TB—slashing recovery RTO by 100x.

---

### Deep Dive 3: Replication, ISR, High Watermark, Leader Epoch Truncation & KRaft Consensus

#### The Bottleneck & Failure Scenario
Replicating 10M msg/sec across 3 AZs faces three classic distributed-consensus hazards:
1. **Silent Data Loss vs. Availability Stall:** If `acks=1`, the leader acknowledges before followers copy the batch—if the leader's AZ dies 1ms later, committed data vanishes. Conversely, strict synchronous replication to *all* 3 replicas stalls the entire partition whenever 1 follower pauses for GC or disk hiccup.
2. **The High Watermark Divergence Bug:** In early Kafka, followers truncated their logs to their local **High Watermark (HW)** on restart. Because HW updates arrive one fetch round-trip *after* data, a leader crash followed by a simultaneous follower crash could cause the new leader to truncate committed data—or leave two replicas with completely different messages at the same offset!
3. **ZooKeeper Split-Brain & Partition Ceiling:** Keeping cluster metadata in an external ZooKeeper ensemble created two sources of truth (ZK vs. Controller memory), causing slow multi-minute controller failovers and capping clusters around ~200K partitions.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Async Primary-Backup Replication** | Lowest produce latency (single-AZ write). | Data loss (RPO > 0) on every unclean leader crash. | Non-critical clickstream/metrics. |
| **B. Full Per-Partition Raft (Redpanda / BookKeeper)** | Clean majority quorum (`2 of 3`) per partition; no separate ISR management. | Higher Raft heartbeat/election overhead across 500K+ partitions; fixed majority quorum size. | Medium partition counts or shared-nothing C++ engines. |
| **C. ISR-Based Replication + Leader Epochs + KRaft Control Plane** | Dynamic quorum tolerates $f$ failures (with RF=3, survives 1 dead AZ with zero stall); scales to 1M+ partitions via centralized KRaft metadata log. | Requires careful ISR shrink/expand tuning and Leader Epoch fencing. | **Chosen Approach** (Kafka 3.5+/4.0 Standard). |

#### Concrete Mechanics
1. **Zero Data Loss Configuration (`RPO = 0`):** Combine four invariants:
   - `replication.factor = 3` (spread across 3 distinct AZs via `broker.rack`).
   - `acks = all` (leader waits for every replica currently in the **ISR**).
   - `min.insync.replicas = 2` (if ISR drops below 2, writes fail fast with `NotEnoughReplicasException` rather than accepting un-replicated single-AZ writes).
   - `unclean.leader.election.enable = false` (only an up-to-date ISR member can become leader; never promote a stale out-of-sync replica).
2. **LEO, High Watermark & Leader Epoch Truncation (KIP-101):**
   Each replica tracks its **LEO (Log End Offset)** and writes `(leader_epoch, start_offset)` to `leader-epoch-checkpoint` on every leadership change. When a crashed follower rejoins, it does **not** blindly truncate to its stale local HW; instead it sends an `OffsetsForLeaderEpoch(my_epoch)` RPC to the current leader to find the exact divergence point and truncates *only* uncommitted tail records beyond that epoch boundary.

```text
Leader (AZ-1, Epoch 2):  [0][1][2][3][4][5]   LEO = 6, HW = 5
Follower A (AZ-2, ISR):  [0][1][2][3][4]      LEO = 5  (In-Sync!)
Follower B (AZ-3, Out):  [0][1][2]            LEO = 3  (Lag > 30s -> Dropped)
                                     ^
                   High Watermark = 5 (Min LEO across ISR = {L, A})
                   Consumers can ONLY read offsets < HW (0..4).

On Follower B Recovery:
  B -> Leader: OffsetsForLeaderEpoch(epoch=1)
  Leader -> B: { epoch: 1, end_offset: 3 } -> B truncates > 3, fetches 3..5
```

3. **KRaft Metadata Quorum (Replacing ZooKeeper):** A dedicated 3- or 5-node **KRaft Controller Quorum** runs an event-driven Raft consensus protocol over a single replicated `@metadata` log. Every topic creation, ISR change, or leader election is an immutable Raft record. Standby controllers continuously tail `@metadata` into memory, making controller failover instantaneous (**< 1s**) with zero split-brain and supporting **millions of partitions** per cluster.

---

### Deep Dive 4: Exactly-Once Semantics (EOS) — Idempotent Producers & 2PC Transactions

#### The Bottleneck & Failure Scenario
In distributed messaging, **"exactly-once delivery" over an unreliable network is mathematically impossible**—you must instead engineer **exactly-once processing effect**. Two failure modes break naive pipelines:
1. **Producer Retry Duplicates:** Producer sends batch `seq=42`, Leader commits it to ISR, then TCP drops before the ACK returns. Producer retries `seq=42` -> duplicate message in log!
2. **Zombie Producer & Partial Multi-Partition Writes:** A stream processor reads order `offset=100`, writes to `payments` (Partition 2) and `ledger` (Partition 7), and commits `offset=101` to `__consumer_offsets`. If it crashes after writing `payments`—or gets GC-paused while a replacement pod takes over (a **zombie**) and then wakes up—downstream consumers see half-written corrupt state.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. At-Most-Once (`acks=0`, commit before process)** | Fastest, zero duplicates. | Silent message loss on crash. | Lossy IoT telemetry / logs. |
| **B. At-Least-Once + Downstream DB Idempotency** | Simple broker; low overhead; works with any external sink DB. | Burden pushed to every consumer; doesn't solve atomic multi-topic broker writes. | External side effects (HTTP APIs, SQL writes). |
| **C. Idempotent Producer (`PID+Seq`) + 2PC Transaction Coordinator (`read_committed`)** | True atomic Consume-Transform-Produce across topics + offset commits; fences zombies; only ~5–10% throughput tax with batching. | Slight extra latency (LSO waits for txn commit); limited to broker-to-broker boundaries. | **Chosen Approach** (EOS Streaming & Financial Pipelines). |

#### Concrete Mechanics
1. **Idempotent Producer (`PID + Epoch + Seq`):** Each producer obtains a unique `PID` and monotonic `epoch`. For every partition, it stamps batches with incrementing `base_sequence`. The Partition Leader maintains an in-memory map of the last **5 sequence numbers per PID** (snapshotted on segment roll).
   - If `incoming_seq` is already in the 5-entry window -> **Deduplicate** (return `OK` without appending!).
   - If `incoming_seq > expected_seq` -> reject with `OutOfOrderSequence` (preserving strict order even with `max.in.flight.requests = 5`).
   - If `incoming_epoch < current_epoch` -> reject with `ProducerFencedException` (kills zombies instantly!).
2. **2PC Transactions & Last Stable Offset (LSO):** A **Transaction Coordinator** (mapped via `hash(transactional_id) % 50` on `__transaction_state`) orchestrates atomic writes across arbitrary data partitions and `__consumer_offsets`:

```text
Producer                  Txn Coordinator           Partition Leaders (P1, P2)
   |--- 1. InitProducerId ------->| (Bumps Epoch -> fences any zombie!)
   |--- 2. AddPartitions(P1,P2)-->| (Logs ONGOING to __transaction_state)
   |--- 3. ProduceBatch(PID,Seq)----------------------------->| (Appended,
   |--- 4. AddOffsetsToTxn ------>|                            |  uncommitted)
   |--- 5. EndTxn(COMMIT) ------->|                            |
   |                              | (Phase 1: Write PREPARE_COMMIT to txn log)
   |<-- 6. COMMIT ACK ------------|  <-- Decision is now durable!
   |                              |--- 7. WriteTxnMarker(COMMIT) -->|
   |                              | (Phase 2: Appends COMMIT control record;
   |                              |  advances LSO; logs COMPLETE_COMMIT)
```
3. **`read_committed` Isolation:** Consumers configured with `isolation.level = read_committed` can only fetch up to the **Last Stable Offset (LSO)**—the offset of the oldest open (undecided) transaction. Once `COMMIT`/`ABORT` markers arrive, the broker returns an `aborted_transactions` index list so the consumer silently skips aborted records while preserving zero-copy `sendfile()` on the broker!

---

### Deep Dive 5: Consumer Group Cooperative Sticky Rebalancing & Partition Hot-Spotting

#### The Bottleneck & Failure Scenario
Two operational nightmares plague high-scale production clusters daily:
1. **Stop-the-World Rebalance Storms:** During a Kubernetes rolling deploy of 200 consumer pods, classic **Eager Rebalancing** forces *all* 200 pods to revoke *all* partitions, pause consumption, wait for every pod to rejoin, and reassign—causing massive consumer lag spikes and duplicate processing on every single deploy.
2. **Partition Hot-Spotting (Skew):** Suppose `payments` is partitioned by `merchant_id`, and Amazon accounts for 35% of volume. Partition 17 receives 3.5M msg/sec while 99 other partitions sit at 65K msg/sec—saturating Broker 17's NIC, exhausting its Page Cache, and causing cascading lag across unrelated tenants sharing that broker.

#### Trade-Off Matrix (Consumer Group Rebalancing)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Eager Rebalance (Legacy)** | Simple single-round protocol. | Full stop-the-world pause on every pod restart/autoscale. | Legacy tiny groups (<5 pods). |
| **B. Static Group Membership Only (`group.instance.id`)** | Avoids rebalance during brief restarts within `session.timeout.ms`. | Still stops the world when scaling out/in or replacing nodes permanently. | Complement to C (stateful pods). |
| **C. Incremental Cooperative Sticky + Server-Side Protocol (KIP-429 / KIP-848)** | Only moved partitions briefly pause; unaffected 99% keep streaming continuously; server-driven heartbeat eliminates client-side leader bottleneck. | Slightly more complex two-phase revocation state machine on coordinator. | **Chosen Approach** (Modern Production Standard). |

#### Concrete Mechanics
1. **Cooperative Sticky & KIP-848 Server-Side Rebalancing:**
   - Instead of revoking everything upfront, the **Group Coordinator** computes a sticky target assignment minimizing partition movement and sends each consumer only its incremental diff via regular heartbeats.
   - Consumers revoke *only* the 1–2 partitions being transferred away, commit their offsets, and acknowledge; the coordinator then assigns those exact partitions to the new pod. The remaining 98% of partitions **never stop processing**!
   - Pair with **Static Membership** (`group.instance.id`) for stateful stream processors so brief pod restarts skip rebalancing altogether.
2. **Defeating Partition Hot-Spotting & Noisy Neighbors:**
   - **Key Salting (`merchant_id#0..N`):** For mega-tenants where strict global ordering across *all* merchant events isn't required (e.g., per-order ordering suffices, or downstream Flink merges salted shards), append a bounded salt suffix to spread the whale across $N$ partitions.
   - **Share Groups for Non-Ordered Work:** For task queues, Share Groups bypass the 1-consumer-per-partition bottleneck entirely.
   - **Automated Cluster Rebalancing (Cruise Control):** Continuously monitors broker CPU, NIC bytes/sec, and partition leadership skew; proactively moves hot partition leaders/replicas to cooler brokers (fast when Tiered Storage is enabled because only the hot tail moves!).
   - **Per-Tenant Client Quotas:** Brokers track token-bucket byte-rates per `(tenant_id, client_id)`. When a noisy tenant exceeds its quota, the broker delays responses (`throttle_ms`)—applying natural TCP backpressure without dropping connections or starving neighbors.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy (RPO / RTO) |
| :--- | :--- | :--- |
| **Broker Crash or Full AZ Outage** | Writes to partitions led by dead AZ fail; under-replicated partitions risk data loss. | **RPO = 0, RTO < 10s.** KRaft detects missed broker heartbeats, promotes an ISR follower in a surviving AZ, bumps Leader Epoch, and pushes metadata diffs to clients. Rack-aware placement ensures every partition has replicas in all 3 AZs. |
| **Gray Failure / Slow Follower (Failing Disk)** | With `acks=all`, one slow disk drags cluster p99 latency from 10ms to 10s! | Leader monitors follower fetch lag; if a follower falls behind `replica.lag.time.max.ms` (e.g., 15–30s), Leader requests KRaft to **shrink ISR**—immediately ejecting the slow broker from the synchronous ACK path while preserving `min.insync.replicas=2`. |
| **Silent Disk Corruption (Bit-Rot)** | Corrupt record batch crashes all downstream consumers repeatedly. | End-to-end **CRC32C** verification on produce, replication, and fetch. Corrupt local segment is quarantined and auto-healed by re-fetching cleanly from an ISR peer or S3 Tiered Storage. |
| **Poison Pill Message (Bad Schema/Payload)** | Consumer crashes in an infinite retry loop, stalling partition progress forever. | In **Share Groups**, `delivery_count >= max` auto-archives/routes to DLQ. In **Pub-Sub**, consumer SDK catches non-retriable deserialization/domain errors, publishes payload + stack trace + original offset headers to `<topic>.dlq`, and advances offset. |
| **Full Region Disaster** | Complete loss of regional messaging cluster. | **Active-Passive / Active-Active Cross-Region Replication** (MirrorMaker 2 / Cluster Linking) asynchronously mirrors topics + translated consumer offsets (`RPO = seconds`, `RTO < 5 min`). |

### Resiliency Patterns
- **Rack-Aware Replica Placement & Follower Fetching:** Configure `broker.rack = az-1|2|3` so the KRaft controller never places two replicas of the same partition in the same AZ. Allow consumers to fetch from their **same-AZ follower** (`client.rack`) to cut cross-AZ cloud data transfer costs by up to 66% (at the cost of a few milliseconds of replication lag).
- **Producer Backpressure & Bounded Retries:** Producers cap memory (`buffer.memory`), enable `enable.idempotence=true`, set `delivery.timeout.ms=120s`, and apply exponential backoff + jitter on retriable leader-election errors (`NOT_LEADER_OR_FOLLOWER`) so transient failovers are invisible to application code.
- **Bulkheads (Multi-Cluster Tiering):** Isolate Tier-0 transactional financial/control topics onto dedicated clusters separate from high-volume Tier-2 debug logs/analytics to eliminate blast-radius coupling.

### Observability, Security & Compliance
- **Golden SLIs / P0 Alerts:**
  - *Durability & Consensus (P0):* `OfflinePartitionsCount > 0`, `UnderReplicatedPartitions > 0` (sustained > 2m), `ActiveControllerCount != 1`, ISR shrink/expand thrashing rate.
  - *Throughput & Health:* Produce/Fetch p99 latency, **Consumer Lag** (tracked in both *offset count* AND *wall-clock seconds* via timestamp interpolation), `RequestHandlerAvgIdlePercent < 30%`, OS Page Cache hit ratio (`> 95%` for hot tails), and S3 tiered upload lag.
- **Security & Compliance:** Enforce **TLS 1.3 (mTLS)** for all client-broker and inter-broker traffic; authenticate via **SASL/OAuthBearer (OIDC)**; authorize via topic/prefix/group **ACLs** stored in `@metadata`; encrypt local NVMe volumes and S3 tiered segments via **KMS envelope encryption** with per-tenant keys (enabling crypto-shredding for GDPR).

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why not just use PostgreSQL (`SKIP LOCKED`) or Redis Streams instead of building a distributed log broker?**
> PostgreSQL excels at ACID low-volume transactional outboxes (<10K TPS), but at **10M msg/sec (10 GB/s)**, MVCC tuple bloat, B-tree index updates, and autovacuum collapse throughput. Redis Streams keeps everything in RAM—storing 24 hours of 864 TB would cost millions in DRAM and lacks multi-AZ zero-data-loss consensus without heavy performance degradation. A segmented append-only disk log + OS Page Cache + Tiered S3 hits memory-like speeds at disk/object-store economics.

**Q2: Why do Kafka-style brokers default to NOT calling `fsync()` on every message, and when would you turn it on?**
> Calling `fsync()` per message limits throughput to disk IOPS latency (~1–2ms per flush) and destroys batching efficiency. Instead, brokers achieve durability via **in-memory synchronous replication across 3 independent AZs** (`acks=all`, `min.insync.replicas=2`): losing a message requires *simultaneous* power/kernel failure across multiple separate availability zones before the OS flushes dirty pages (~seconds). You only enable strict `fsync()` (or NVMe battery-backed write caches) in single-AZ deployments or ultra-strict regulatory financial ledgers (e.g., Goldman Sachs core clearing) willing to pay the latency/hardware cost.

**Q3: How do you guarantee End-to-End Exactly-Once when a consumer writes to an external database (like Postgres) instead of another topic?**
> Broker EOS (`read_committed` + 2PC) only covers broker-to-broker boundaries; it cannot run 2PC across an external SQL DB. To get end-to-end exactly-once with Postgres, disable auto-commit and **store the consumed `(topic, partition, offset)` inside the exact same Postgres ACID transaction** as your business row update (alongside an idempotency unique key). On consumer restart, seek to the offset persisted in Postgres rather than `__consumer_offsets`.

**Q4: What happens when a consumer group pauses for 3 days and resumes—how do you prevent a "Cold Catch-Up Storm" from killing live p99 latency?**
> Without Tiered Storage, reading 3 days of old segments forces random NVMe reads that evict the hot tail from OS Page Cache, causing live tailing consumers to miss cache and spike p99 latency across the entire broker. With **Tiered Storage (S3)**, cold catch-up reads stream directly from S3 through a bounded, rate-limited remote-fetch thread pool (`O_DIRECT` / isolated read buffers) without touching local NVMe or polluting the hot Page Cache.

**Q5: How do you safely increase the partition count of a keyed topic without corrupting message ordering?**
> Because producers route via `hash(key) % num_partitions`, expanding from 16 to 32 partitions immediately maps existing keys to new partitions—meaning a consumer reading Partition 20 could process `event_2` *before* another consumer finishes reading `event_1` from Partition 4! Safe strategies: (1) Over-provision partitions modestly upfront, (2) Use **versioned topic cutover** (`orders.v2`) with dual-read/drain migration, or (3) Use **consistent-hash parent-child partition splitting** (like AWS Kinesis / Pulsar) where child shards block consumption until their parent shard reaches EOF.

**Q6: How does AWS SQS FIFO guarantee ordering and deduplication without exposing partitions to users?**
> SQS FIFO partitions work internally by a user-supplied **`MessageGroupId`** (analogous to a partition key) while hiding shards behind a managed control plane. It enforces strict in-flight locking per `MessageGroupId` (a second message in Group A is invisible until the previous one is deleted/ACKed) and maintains a **5-minute sliding deduplication cache** keyed by `MessageDeduplicationId` (or SHA-256 content hash)—giving users serverless FIFO queuing without manual partition rebalancing.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Control Plane** (KRaft Raft Quorum `@metadata`) from **Data Plane** (3-AZ Broker Fleet + Tiered S3 Storage). |
| **Unified Messaging** | Immutable partitioned log serves **Pub-Sub Consumer Groups** (ordered, replayable) AND **SQS-style Share Groups (KIP-932)** (per-msg ACK + visibility lease + SPSO window). |
| **Storage & Zero-Copy** | Append-only 1 GB `.log` + mmap sparse `.index`/`.timeindex`; **OS Page Cache** (85% RAM) + Linux **`sendfile()`** zero-copy (2 copies, 2 switches). |
| **Tiered Storage** | Offload closed immutable segments to **S3/GCS**; cuts broker count 8x, isolates cold catch-up reads, makes broker recovery minutes instead of hours. |
| **Durability & Consensus** | `RF=3` across 3 AZs + `acks=all` + `min.insync.replicas=2` + `unclean.leader.election=false` + **Leader Epoch Truncation** (`RPO=0`, `RTO < 10s`). |
| **Exactly-Once (EOS)** | **Idempotent Producer** (`PID + Epoch + Seq` 5-entry dedup + zombie fencing) + **2PC Transaction Coordinator** + `read_committed` (**LSO**). |
| **Consumer Scaling** | **Incremental Cooperative Sticky / KIP-848** server-side rebalancing (no stop-the-world pauses) + Static Membership for stateful pods. |
| **Hot-Spot & Multi-Tenancy** | Key salting (`key#0..N`), Share Groups for skewed tasks, Cruise Control automated balancing, per-tenant token-bucket byte quotas (`throttle_ms`). |
