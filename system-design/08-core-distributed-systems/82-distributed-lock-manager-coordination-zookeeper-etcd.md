# Design a Distributed Lock Manager & Coordination Service (like ZooKeeper / etcd)

> **Target Context:** Distributed Consensus (Rubrik, Databricks, Google, Amazon, Salesforce)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Lock Manager & Coordination Service (such as **etcd**, **Apache ZooKeeper**, or **Google Chubby**) acts as the strongly consistent "brain" for large-scale distributed infrastructure. Rather than storing terabytes of application payloads, it stores small, mission-critical control-plane metadata—cluster membership, leader election state, distributed locks, shard assignments, and dynamic configuration—powering systems like Kubernetes, Kafka/KRaft, HBase, Databricks Spark clusters, and Rubrik's distributed storage control plane.

Three core architectural tensions make coordination services notoriously difficult to engineer cleanly:

1. **Linearizable Consensus vs. Write Latency & Cluster Size:** Every mutating operation must survive minority node crashes without split-brain, forcing quorum replication and durable disk `fsync` before acknowledging the client. Adding more nodes improves fault tolerance, yet paradoxically *degrades* write throughput and tail latency because the leader must replicate to a larger quorum.
2. **Exclusive Lock Safety vs. Unbounded Process Pauses & Clock Drift:** In an asynchronous distributed system, any client can freeze for 15 seconds during a JVM stop-the-world GC pause, hypervisor migration, or packet delay. Relying on time-based leases or locks alone **cannot guarantee mutual exclusion**; true correctness requires monotonic **Fencing Tokens** enforced end-to-end by downstream storage servers.
3. **High-Fanout Watch Notifications vs. Control-Plane Stability:** Thousands of worker nodes need sub-second notification when a leader dies or a lock releases. Broadcasting every change to 10,000 waiting clients triggers catastrophic **thundering herds** and memory exhaustion from slow consumers unless lock recipes and watch streams are designed for bounded fan-out and MVCC compaction.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Strongly Consistent Key-Value / Namespace CRUD + Atomic Transactions:** Support `Put`, `Get`, `Delete`, range/prefix scans, and atomic Compare-And-Swap (`Txn`: `If / Then / Else`) primitives.
2. **Leases & Ephemeral Sessions:** Bind keys to time-bounded leases kept alive by client heartbeats; automatically delete all attached keys if a client crashes or partitions away.
3. **Distributed Lock & Leader Election Primitives:** Enable exclusive locks, shared/read-write locks, and fair FIFO leader election without thundering-herd wakeups.
4. **Ordered, Resumable Watch Streams:** Allow clients to subscribe to a key or prefix from a specific historical revision and receive every mutation strictly in consensus order without missing updates.
5. **Monotonic Fencing Token Generation:** Return a strictly increasing cluster-wide sequence number (`revision` / `zxid`) on every lock acquisition so downstream data stores can reject zombie writers.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Consistency Model** | **Linearizable (Strict Serializability)** for all writes and default reads (**CP** under CAP); optional **Serializable** follower reads for high-throughput, staleness-tolerant lookups. |
| **Availability & Fault Tolerance** | **99.99%** cluster availability across 3+ Availability Zones; tolerates `f` node failures in a `2f + 1` consensus group (`f = 1` for 3 nodes, `f = 2` for 5 nodes). |
| **Latency** | Linearizable reads: `< 5ms` p99 (intra-region); Quorum writes: `< 15–25ms` p99 on dedicated NVMe SSDs; Watch notification delivery: `< 50ms` p99. |
| **Durability** | **Zero committed data loss (RPO = 0)** via quorum Write-Ahead Log (WAL) `fsync` before ACK; automated point-in-time snapshots to object storage. |
| **Scale & Payload Limits** | Control-plane scale: `2–8 GB` total keyspace (values capped at `1.5 MB`), `10K–25K` write TPS, `100K+` linearizable read QPS, `50K–100K` concurrent watch streams. |
| **Security & Multi-Tenancy** | Mandatory **mTLS** for both client-to-server and peer-to-peer Raft traffic; prefix-scoped RBAC; encryption at rest for WAL and snapshots. |

### Out of Scope
- **General-purpose data plane storage:** Storing multi-terabyte user tables, blobs, or high-volume message queues (clients store metadata pointers here and bulk bytes in S3/Postgres/Kafka).
- **Cross-region active-active low-latency writes:** Wide-area RTT (`80–150ms`) makes global quorum writes too slow for interactive locks; multi-region deployments run independent regional cells or async read-only learners.
- **Cross-cell distributed transactions:** Atomic transactions are scoped to a single consensus group (single Raft/ZAB cluster).

---

## 3. Back-of-the-Envelope Estimations

Unlike stateless web tiers, consensus systems **do not scale writes by adding nodes**. Every sizing decision starts with quorum math, NVMe `fsync` ceilings, and watch fan-out.

### Consensus Quorum Sizing: Why 3, 5, or 7 Nodes (and Never 9+)

For a consensus cluster of `N` voting members, a quorum requires `Q = floor(N/2) + 1` nodes, tolerating `f = N - Q` simultaneous failures:

| Cluster Size (`N`) | Quorum (`Q`) | Failures Tolerated (`f`) | Peer Fan-Out (`N - 1`) | Operational Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **1 Node** | 1 | 0 | 0 | Dev/test only; zero fault tolerance. |
| **3 Nodes** | 2 | 1 | 2 | **Standard baseline:** Survives 1 node crash or rolling upgrade; lowest write latency. |
| **5 Nodes** | 3 | 2 | 4 | **Production sweet spot:** Survives 1 planned maintenance + 1 unexpected failure simultaneously. |
| **7 Nodes** | 4 | 3 | 6 | Extreme resilience (rare); noticeably higher leader CPU, network chatter, and election latency. |
| **9 Nodes** | 5 | 4 | 8 | **Anti-pattern:** Leader duplicates every write 8x, waits for 4 remote `fsync`s + RTTs, heartbeat traffic doubles, and split-vote election storms increase tail latency without realistic reliability gains. |

> **Why never even numbers (4 or 6)?** A 4-node cluster has `Q = 3`, so it still tolerates only `f = 1` failure—identical fault tolerance to 3 nodes, but with *worse* write latency and a higher probability of 2-vs-2 split-brain partitions that halt the entire cluster.

### Workload, Disk & Watch-Fanout Estimations

Assume a large Kubernetes / storage control plane managing **50,000 active cluster nodes/clients** and **1M metadata keys**:

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Keyspace Working Set** | 1M active keys × 2 KB (key + value + MVCC header) | **~2 GB** (fits entirely in RAM / `mmap`) |
| **Peak Write Throughput** | Leader WAL group-commit: `1.5ms` NVMe `fsync` × 40 ops/batch | **~10K avg, ~25K peak write TPS** |
| **Linearizable Read QPS** | `ReadIndex` / Lease reads (zero disk `fsync`, memory lookup) | **~100K QPS** (250K+ if serializable) |
| **Lease Keepalive Rate** | 50,000 clients × 1 heartbeat / 3 sec | **~16.7K keepalives/sec** (in-memory!) |
| **Naive Watch Fan-Out** | 10K waiters on 1 lock × 10 unlocks/sec × 500 B | **100K events/sec (~50 MB/s) + 100K Txn storm** |
| **Herd-Free Watch Fan-Out** | Only predecessor `N-1` watched: 1 event × 10 unlocks/sec | **10 events/sec (~5 KB/s) — 10,000x less!** |
| **WAL Write Bandwidth** | 25K writes/sec × 2 KB × 1 leader + 4 followers | **~50 MB/s per node (~200 MB/s leader TX)** |

### Architectural Implications
- **Dedicated Local NVMe for WAL is Mandatory:** Because every committed write batch blocks on `fsync()`, sharing a noisy network-attached EBS disk with other workloads pushes `fsync` p99 from `2ms` to `200ms+`, causing followers to miss heartbeats and trigger cascading leader elections.
- **Lease Heartbeats Must Stay Off the Consensus Log:** Writing 16.7K keepalives/sec through Raft would consume 65% of our entire write budget. Only `LeaseGrant`, `LeaseRevoke`, and `LeaseExpire` go through Raft; ongoing `LeaseKeepAlive` refreshes stay purely in leader RAM.
- **Herd-Free Lock Recipes Are Non-Negotiable:** The watch-fanout math proves that watching a single lock key collapses the leader under a 100K-write storm at just 10K clients. Predecessor-only watching reduces notification traffic by **4 orders of magnitude**.

---

## 4. Core Entities & Data Model

The system exposes a flat key-value byte space (etcd) or hierarchical path tree (ZooKeeper) backed by a **strictly monotonic global logical clock** (`revision` in etcd, `zxid` in ZooKeeper). Every single write that commits through consensus increments this global revision by `1`—making it the bedrock for both MVCC history and Fencing Tokens.

### Storage Engine Selection: etcd (MVCC + BoltDB) vs. ZooKeeper (In-Memory ZNode Tree)

| Dimension | etcd v3 (`MVCC + BoltDB B+Tree + WAL`) | ZooKeeper (`In-Memory DataTree + TxnLog`) |
| :--- | :--- | :--- |
| **Data Model** | Flat ordered byte keys (`[]byte`) supporting range/prefix queries (`/locks/a` to `/locks/z`). | Hierarchical filesystem-like tree of `ZNode`s (Persistent, Ephemeral, Sequential). |
| **Primary Storage** | On-disk copy-on-write B+Tree (**BoltDB**, `mmap`'d into RAM) keyed by `(main_rev, sub_rev)` + in-memory B-Tree `KeyIndex` mapping `key -> [revisions]`. | Entire `DataTree` lives in JVM Heap RAM, backed by sequential `TxnLog` on disk + periodic fuzzy snapshots. |
| **Historical Reads & Watches** | **Native MVCC:** Retains historical revisions until compacted; watches never miss intermediate updates. | **Current state only:** One-shot watches fire once and drop; intermediate updates before re-watch are missed. |
| **Operational Trade-Off** | Requires periodic **compaction & defragmentation**; strict `2–8 GB` quota to prevent `mmap` page-fault stalls. | Fast reads, but vulnerable to **JVM GC stop-the-world pauses** and hard capped by node RAM. |

For our design, we adopt the **etcd v3 MVCC + BoltDB + Raft** architecture (contrasting ZooKeeper's ZAB/ZNode mechanics where relevant) because MVCC eliminates missed watch events and provides clean historical snapshots for control planes.

### Concrete Internal Data Structures

```text
+-------------------------------------------------------------------------+
| 1. KeyValue Record (Stored in BoltDB keyed by 17-byte Revision)         |
+-------------------------------------------------------------------------+
| key             : bytes       # e.g., "/locks/compaction/694d82a1"      |
| value           : bytes       # Opaque payload (max 1.5 MB)             |
| create_revision : int64       # Global rev when key was created         |
|                               # -> Doubles as Monotonic FENCING TOKEN!  |
| mod_revision    : int64       # Global rev of last modification         |
| version         : int64       # Key-local version (0 on delete)         |
| lease_id        : int64       # 0 = persistent; >0 = ephemeral lease    |
+-------------------------------------------------------------------------+

+-------------------------------------------------------------------------+
| 2. In-Memory KeyIndex (Google B-Tree: key -> generations of revisions)  |
+-------------------------------------------------------------------------+
| "/locks/job/a1" -> [ gen0: {created: 101, revs: [101, 108(tombstone)]}  |
|                      gen1: {created: 205, revs: [205]} ]                |
| * Enables O(log K) point-in-time lookups at any uncompacted revision R. |
+-------------------------------------------------------------------------+

+-------------------------------------------------------------------------+
| 3. Lease Entry (Replicated creation/expiry; TTL countdown in Leader RAM)|
+-------------------------------------------------------------------------+
| lease_id        : int64       # Unique 64-bit ID                        |
| granted_ttl_sec : int64       # Configured TTL (e.g., 10s)              |
| expiry_mono_ns  : int64       # Monotonic clock deadline (never wall!)  |
| attached_keys   : Set<bytes>  # Keys atomically deleted on expiration   |
+-------------------------------------------------------------------------+
```

> **Why `expiry_mono_ns` uses a monotonic clock:** Never use wall-clock timestamps (`CLOCK_REALTIME`) for lease expiration. An NTP step backward freezes leases forever; an NTP step forward prematurely evicts every healthy lock holder in the cluster simultaneously. Always use `CLOCK_MONOTONIC` (`time.Now()` monotonic reading in Go / `System.nanoTime()` in Java).

---

## 5. API & System Interface Contract

All client communication runs over **gRPC (HTTP/2)** with TLS, enabling multiplexed unary RPCs and long-lived bidirectional streams over a single TCP connection per client.

### 1. Atomic Compare-And-Swap Transaction (`Txn`) — Lock & CAS Primitive
```protobuf
// POST /v3/kv/txn (gRPC: KV.Txn)
message TxnRequest {
  repeated Compare compare = 1; // e.g., create_revision("/locks/x") == 0
  repeated RequestOp success = 2; // Put("/locks/x", "node-7", lease=991)
  repeated RequestOp failure = 3; // Get("/locks/x") to inspect owner
}

message TxnResponse {
  ResponseHeader header = 1; // Contains cluster_id, term, global revision
  bool succeeded = 2;        // True if all Compare predicates passed
  repeated ResponseOp responses = 3;
}
```
*Retry safety / Idempotency:* Because a lock acquisition uses `If create_revision(my_unique_key) == 0 Then Put(my_unique_key, lease=L)`, retrying an ambiguous network timeout with the same `lease_id` and deterministic key `/locks/job/{lease_id}` is completely idempotent—if the first attempt already committed, the `failure` branch simply returns the existing key and its `create_revision` (fencing token).

### 2. Range / Prefix Read (`Range`)
```protobuf
message RangeRequest {
  bytes key = 1;          // Start key, e.g., "/locks/job/"
  bytes range_end = 2;    // Prefix upper bound, e.g., "/locks/job0"
  int64 revision = 3;     // 0 = latest; >0 = MVCC historical snapshot read
  bool serializable = 4;  // false = Linearizable (default); true = local
  SortTarget sort_target = 5; // CREATE_REVISION (critical for FIFO locks!)
}
```

### 3. Lease Management (`LeaseGrant` + Bidirectional `LeaseKeepAlive`)
```protobuf
rpc LeaseGrant(LeaseGrantRequest { int64 TTL; })
    returns (LeaseGrantResponse { int64 ID; int64 TTL; });

// Single long-lived bidirectional stream multiplexing all client leases
rpc LeaseKeepAlive(stream LeaseKeepAliveRequest { int64 ID; })
    returns (stream LeaseKeepAliveResponse { int64 ID; int64 TTL; });
```

### 4. Ordered, Resumable Watch Stream (`Watch`)
```protobuf
rpc Watch(stream WatchRequest) returns (stream WatchResponse);

message WatchCreateRequest {
  bytes key = 1;
  bytes range_end = 2;       // Single key or prefix range
  int64 start_revision = 3;  // Resume from exact revision without gaps
  bool prev_kv = 4;          // Include previous value on update/delete
}
// If start_revision < compacted_revision, WatchResponse sets:
//   canceled = true, compact_revision = <current_compacted_rev>
```

---

## 6. High-Level Design (HLD) — Working Baseline

The cluster consists of `2f + 1` (typically **5**) symmetric nodes deployed across **3+ Availability Zones**. One node is elected **Leader**; the remaining `2f` nodes act as **Followers** (and transparently forward client writes to the Leader if a client connects to a Follower).

```text
                       +----------------------------+
                       | Clients (K8s, Spark, Apps) |
                       | (gRPC SDK + Lock Recipes)  |
                       +------+--------------+------+
                              |              |
             (1. Acquire Lock |              | (5. Write Data +
              + Fencing Token)|              |  Fencing Token=34)
                              v              v
+-----------------------------+----+   +-----+----------------------------+
|   COORDINATION LEADER (AZ-1)     |   | Downstream Storage Service       |
| +------------------------------+ |   | (Rejects token < max_seen_token) |
| | gRPC API | Auth/RBAC | Quota | |   +----------------------------------+
| +-------+----------+-----------+ |
|         |          |             |
|   +-----v----+ +---v---------+   |
|   | Lease    | | Watch Hub   |   |    Peer Raft Transport (mTLS)
|   | Manager  | | (Synced /   |   |   +--------------------------+
|   | (RAM TTL)| |  Unsynced)  |   |   |                          |
|   +-----+----+ +---^---------+   |   |   +------------------+   |
|         |          | Notify      |   +-->| Follower 1 (AZ-2)|   |
|   +-----v----------+-+           |   |   | Raft + WAL +     |   |
|   | MVCC + KeyIndex  |           |   |   | MVCC/BoltDB      |   |
|   | BoltDB (B+Tree)  |           |   |   +------------------+   |
|   +--------^---------+           |   |                          |
|            | Apply Committed     |   |   +------------------+   |
|   +--------+---------+           |   +-->| Follower 2 (AZ-3)|   |
|   | Raft Consensus   +-----------+   |   | Raft + WAL +     |   |
|   | Engine           | AppendEntries |   | MVCC/BoltDB      |   |
|   +--------+---------+ (Quorum Ack)  |   +------------------+   |
|            | fsync()             |   |                          |
|   +--------v---------+           |   +-->[Followers 3 & 4 ...]  |
|   | Local NVMe WAL   |           |       (5-Node Quorum = 3)    |
+---+------------------+-----------+
```

### Write Path Walkthrough (Quorum-Replicated Mutation)
1. **Ingress & Validation:** Client sends a `Txn` or `Put` RPC over gRPC. If received by a Follower, the Follower forwards it over the internal Raft transport to the current Leader. The Leader checks RBAC, DB space quota (no `NOSPACE` alarm), and payload size (`<= 1.5 MB`).
2. **Raft Proposal & Group-Commit WAL:** The Leader assigns the next Raft log `(term, index)` and batches concurrent proposals arriving within a sub-millisecond window. In parallel, it **appends + `fsync()`s** the batch to its own local NVMe WAL and sends `AppendEntries` RPCs to all Followers.
3. **Follower Replication & Quorum Commit:** Each Follower validates `(prevLogIndex, prevLogTerm)`, appends the entries to its own NVMe WAL, calls `fsync()`, and replies `Success`. Once `Q = floor(N/2) + 1` nodes (Leader + `f` Followers) acknowledge durability, the Leader advances `commitIndex`.
4. **Deterministic State Machine Apply:** The Leader's Apply Loop executes the committed entry against the **MVCC Store** (evaluating `Txn` predicates deterministically, bumping global `revision`, updating the in-memory `KeyIndex`, and buffering writes into BoltDB's periodic commit transaction).
5. **Watch Broadcast & Client ACK:** The Apply Loop publishes the committed key event to the **Watch Hub** (waking subscribed clients) and returns the response—including the new `revision` (fencing token)—to the caller.

### Read Path Walkthrough (Linearizable vs. Serializable)
1. **Default Linearizable Read (`serializable = false`):** Client hits any node (or Leader directly). Instead of writing a no-op entry to the Raft log (which would require slow disk `fsync`s!), the Leader executes **`ReadIndex`**: it records its current `commitIndex`, confirms with a quorum of Followers via lightweight heartbeats that it is still the valid Leader, waits until its local `appliedIndex >= readIndex`, and serves the read directly from RAM/`mmap`'d BoltDB.
2. **Optional Serializable Read (`serializable = true`):** For staleness-tolerant clients (e.g., reading static service discovery configs), any Follower serves the `Range` query immediately from its own local BoltDB with zero cross-node RTT—trading linearizability for `250K+` QPS read scale.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline design satisfies basic coordination, but production distributed systems fail in subtle, brutal ways: slow disks trigger election storms, JVM GC pauses silently corrupt storage behind valid locks, 10,000 waiters melt the leader on unlock, slow watchers OOM the server, and asymmetric partitions cause term-inflation outages. Let's solve all five.

---

### Deep Dive 1: Consensus Core — Raft (etcd) vs. ZAB (ZooKeeper), WAL `fsync` & Linearizable Reads

#### The Bottleneck & Failure Scenario
Two core performance walls hit every consensus store:
1. **The `fsync` Write Ceiling:** Consensus safety requires durable disk persistence before acknowledging a Raft `AppendEntries`. Every unbatched write paying a `2ms` NVMe `fsync` caps the entire cluster at `500 TPS`—far below our `25K TPS` goal.
2. **Linearizable Read Overhead:** If a deposed Leader (unaware it lost leadership during a brief partition) serves reads from local memory, it returns **stale data**, violating linearizability. Conversely, running every `Get` through the Raft WAL destroys read latency and wears out SSDs.

#### Trade-Off Matrix: Consensus Protocols & Read Linearizability
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **Raft (etcd)** | Strong leader, clean log-order replication, explicit `PreVote`/`ReadIndex`, easy to reason about & implement. | Slightly more rigid membership change rules (one node at a time or joint consensus). | **Chosen Core Protocol** (Modern cloud-native control planes). |
| **ZAB (ZooKeeper)** | Primary-backup atomic broadcast; fast leader election via highest `zxid`; battle-tested in Hadoop/Kafka ecosystems. | Reads default to **sequential** (stale follower reads unless `sync()` called); recovery phase complexity. | Legacy JVM/Hadoop ecosystems needing hierarchical ZNodes. |
| **Linearizable Read via Raft Log Append** | Trivial to prove linearizable. | Pays full disk `fsync` + replication cost on every read; kills read QPS. | Never in production. |
| **Linearizable Read via Leader Leases** | **Zero network RTT** and zero disk I/O during lease window (`< 1ms` reads). | Relies on bounded clock drift across nodes; VM live migration or CPU starvation breaks safety! | Controlled bare-metal environments with hardware clock bounds (Spanner TrueTime / carefully tuned CockroachDB). |
| **Linearizable Read via `ReadIndex`** | **Zero disk writes**, zero clock-drift assumptions, strictly linearizable; batches 100s of concurrent reads into 1 heartbeat round. | Costs 1 lightweight network RTT (~0.5ms intra-region) to confirm quorum leadership. | **Chosen Read Path** (etcd default). |

#### Concrete Mechanics
1. **Conquering the WAL `fsync` Bottleneck:**
   - **Group Commit Batching:** While one WAL `fsync` is in flight, Raft accumulates all newly arriving client proposals into the next batch, amortizing 1 `fsync` across 50–200 operations (`500 fsync/s × 50 ops = 25,000 TPS`).
   - **Pipelined Replication + Disk Isolation:** The Leader pipelines `AppendEntries` to Followers concurrently with its own local WAL `fsync` (hiding network RTT behind disk latency). Place the sequential **WAL** on a dedicated NVMe separate from random-I/O **BoltDB** page flushes so background BoltDB commits never stall Raft heartbeats.
2. **Linearizable Reads via `ReadIndex` (Zero Disk Writes):**

```text
Client            Leader (commitIdx=50)          Followers (Quorum)
  |                         |                            |
  |-- Range(linearizable) ->|                            |
  |                         |-- 1. Record readIdx = 50   |
  |                         |-- 2. Heartbeat(ctx) ------>| (Zero disk I/O!
  |                         |      (batches 100s reads)  |  Proves I'm still
  |                         |<-- Quorum ACK -------------|  the valid leader)
  |                         |-- 3. Wait until            |
  |                         |      appliedIdx >= 50      |
  |                         |-- 4. Read local BoltDB     |
  |<-- Value @ rev=50 ------|      (RAM / mmap lookup)   |
```
*(Note: A newly elected Leader must commit one empty `no-op` entry in its current term before serving `ReadIndex`, guaranteeing its `commitIndex` reflects all entries committed by prior leaders.)*

---

### Deep Dive 2: The Martin Kleppmann / Redlock Proof — Why Locks Alone Are UNSAFE Without Fencing Tokens

#### The Bottleneck & Failure Scenario
This is the single most important distributed systems insight interviewers test. Even if your lock service runs rock-solid Raft/ZAB consensus (let alone Redis Redlock), **a distributed lock with a lease timeout CANNOT guarantee mutual exclusion on its own**:

1. Client A acquires lock `/locks/file-42` with a 10-second lease.
2. Client A enters a **15-second stop-the-world JVM GC pause** (or Linux memory-swap stall, or TCP retransmit delay) right before issuing its storage write.
3. At `t = 10s`, Client A's lease expires. The Lock Service safely grants `/locks/file-42` to **Client B**.
4. Client B reads the file, modifies it, and writes version 2 to the Storage Service.
5. At `t = 15s`, Client A wakes up from GC. Its local thread has no idea 15 seconds elapsed—it believes it still holds the lock! Client A sends its stale write to the Storage Service and **silently overwrites and corrupts Client B's data**.

**Why Redlock Fails Twice Over:** Martin Kleppmann's famous critique showed that Redlock (acquiring locks across 5 independent Redis masters using wall-clock timeouts) fails *both* ways: (a) it relies on dangerous timing assumptions (an NTP clock jump on one Redis node expires a lock early, allowing two clients to hold the lock *simultaneously*), and (b) independent Redis nodes cannot produce a cluster-wide monotonic **Fencing Token**.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Redis `SET NX PX` / Redlock** | Sub-millisecond latency; simple deployment. | **Unsafe for correctness:** Vulnerable to async failover loss, NTP jumps, GC pauses, and lacks monotonic fencing tokens. | **Efficiency locks only** (avoiding duplicate cache rebuilds where occasional overlap is harmless). |
| **B. Consensus Lock (etcd/ZK) Without Fencing** | Eliminates lock-server split-brain and clock-jump dual-grants. | **Still UNSAFE for correctness:** Does nothing to stop a paused zombie client from corrupting downstream storage! | Only when client and storage share the same consensus state machine. |
| **C. Consensus Lock + Monotonic Fencing Token Enforced by Storage** | **Mathematically safe under arbitrary GC pauses, network delays, and clock skew.** | Downstream storage layer must store and validate the monotonic token atomically. | **Chosen Approach** for all correctness-critical locking (financial writes, storage leases, leader state). |

#### Concrete Mechanics: End-to-End Fencing Token Flow
Every time a client acquires a lock in etcd/ZooKeeper, the consensus service returns the key's strictly increasing **`create_revision`** (etcd) or **`zxid`** (ZooKeeper) as a **Fencing Token**. Because Raft/ZAB guarantees linearizable monotonic revisions across all leaders and terms, Client B's token (`34`) is guaranteed to be strictly greater than Client A's token (`33`).

```text
Time Client A         Lock Service (Raft)     Client B       Storage Server
 |      |                     |                  |                 |
t=0     |-- Acquire Lock ---->|                  |                 |
 |      |<- OK (token=33) ----|                  |                 |
t=2    [## 15s GC PAUSE ##]   |                  |                 |
 |     [  Thread Frozen   ]   |                  |                 |
t=10   [                  ] (Lease A Expires!)   |                 |
t=11   [                  ]   |<-- Acquire Lock -|                 |
 |     [                  ]   |--- OK (tok=34)-->|                 |
t=12   [                  ]   |                  |-- Write(t=34)-->|
 |     [                  ]   |                  |                 |(Stores
 |     [                  ]   |                  |<- 200 OK -------| max=34)
t=17   [ Wakes Up! Thinks ]   |                  |                 |
 |     [ it holds lock!   ]   |                  |                 |
 |      |==================== Write(data, token=33) ==============>|
 |      |                                                          | 33 < 34
 |      |<=================== 409 REJECT: STALE_FENCING_TOKEN =====| REJECT!
```

**Storage Server Enforcement (Atomic Conditional Check):**
- **SQL / Relational DB:** `UPDATE resources SET data = $1, fencing_token = $2 WHERE id = $3 AND fencing_token < $2;` (0 rows updated -> abort and force client to re-acquire lock).
- **Object Store / Block Storage (Rubrik / S3):** Include token as an epoch header verified by the chunk server / metadata store (`If-Match` / conditional CAS on epoch).
- **Key Takeaway:** The Lock Service *generates* the fencing token, but **safety is enforced at the Storage Server**.

---

### Deep Dive 3: Herd-Effect-Free Lock Recipes & Fair Leader Election

#### The Bottleneck & Failure Scenario
Imagine 10,000 Spark executors or Rubrik backup workers competing for a single exclusive lock `/locks/catalog-compaction`. If every waiter calls `Watch("/locks/catalog-compaction")`, the moment the lock holder unlocks:
1. The Leader blasts **10,000 simultaneous Watch notifications** (`50 MB/s` burst).
2. All 10,000 clients immediately fire `Txn(Put)` lock requests at the Leader.
3. **9,999 requests fail**, waste Raft WAL `fsync` capacity, spike cluster latency, and loop right back into watching—a classic **Thundering Herd** meltdown. Moreover, fast-network clients repeatedly jump the queue, causing indefinite starvation for distant nodes.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Polling with Exponential Backoff** | Zero server-side watch state. | High lock handoff latency (seconds wasted idle) and continuous wasted read QPS. | Low-contention background cron jobs. |
| **B. Single-Key Watch Broadcast** | Simple client code (5 lines). | Catastrophic `O(N^2)` thundering herd on unlock; unfair starvation. | Small clusters (<20 waiters). |
| **C. Ephemeral Sequential / Lease + Prefix `CreateRevision` Watching ONLY Predecessor `N-1`** | **`O(1)` wakeup per unlock**, zero thundering herd, strict FIFO fairness, self-healing on waiter crashes. | Slightly richer client SDK recipe (standard in `etcd/concurrency` and Apache Curator). | **Chosen Approach** (All production locks & leader elections). |

#### Concrete Mechanics (FIFO Predecessor-Chain Lock & Leader Election)
This exact recipe powers both **etcd `concurrency.Mutex` / `Election`** and **ZooKeeper Ephemeral Sequential ZNodes**:

1. **Create Lease-Bound Unique Entry:** Client creates a lease `L` and executes an idempotent `Txn`: create `/locks/compaction/{lease_id}` (or ZooKeeper ephemeral sequential `/locks/compaction/lock-0000000042`). This assigns a unique, strictly ordered **`my_rev = create_revision`**.
2. **Determine Queue Position:** Client runs `Range(prefix="/locks/compaction/", sort=CREATE_REVISION_ASC)`.
3. **Check Ownership:**
   - If `my_rev` is the **smallest** `create_revision` in the prefix -> **Lock Acquired!** (And `my_rev` is your Fencing Token!)
   - Otherwise, find the single key with the **largest `create_revision` strictly smaller than `my_rev`** (your immediate predecessor `N-1`).
4. **Watch ONLY Predecessor `N-1`:** Open a `Watch` solely on key `N-1` for a `DELETE` event.
5. **Graceful Handoff & Mid-Queue Crash Healing:**
   - When the holder releases (or crashes and its lease expires), **only Client 2** receives a 1-event notification, verifies it is now the minimum revision, and acquires the lock.
   - If Client 3 in the middle of the queue crashes, its lease expires, deleting `N-1` for Client 4. Client 4 wakes up, sees Client 2 is still ahead, and silently re-watches Client 2—zero disruption to the active lock holder!

```text
/locks/compaction/ (Ordered by create_revision)

  [Rev 101: Client A]  <-- WATCHED BY --  [Rev 104: Client B]
     (LOCK HOLDER)                           (Waiting)
     Token = 101                                 ^
                                                 | WATCHED BY
                                          [Rev 109: Client C]
                                             (Waiting)
                                                 ^
  * If Client A unlocks -> ONLY Client B wakes up! (O(1) fan-out)
  * If Client B crashes -> Rev 104 auto-deletes -> ONLY Client C wakes up,
                           re-lists, and switches watch to Rev 101!
```

**Extension to Shared/Exclusive (Read-Write) Locks:** Prefix keys with `/locks/x/read-{rev}` and `/locks/x/write-{rev}`. A **Writer** watches the single immediate predecessor of *any* type; a **Reader** watches only the nearest preceding **Writer** (if none exists, all leading readers acquire the shared lock concurrently!).

---

### Deep Dive 4: Watch Streams, MVCC Compaction & Slow Watchers

#### The Bottleneck & Failure Scenario
At 50,000–100,000 concurrent gRPC watch streams (e.g., thousands of Kubernetes kubelets and controllers watching pods/endpoints), two failure modes routinely bring down production clusters:
1. **Slow Consumer OOM / Head-of-Line Blocking:** A single client on a congested link stops reading its gRPC stream. If the Leader's Apply Loop blocks waiting to push to that client, **every write in the cluster freezes**. If it buffers events infinitely in RAM, the Leader OOM-kills.
2. **Unbounded MVCC Disk Bloat (`NOSPACE` Lockout):** Because etcd retains every historical key revision in BoltDB to serve historical watches, 10K writes/sec × 2 KB = **20 MB/s = 1.2 GB/min** of history! Within 6 minutes, BoltDB slams into its `8 GB` quota and trips the cluster-wide `NOSPACE` alarm, putting the entire control plane into read-only mode.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. ZooKeeper One-Shot Watches** | Tiny server RAM; no MVCC history needed. | Clients miss intermediate mutations between event delivery and re-registering watch; no historical resume. | Simple state-trigger notifications where intermediate states don't matter. |
| **B. Unbounded In-Memory Ring Buffer** | Fast catch-up for briefly disconnected clients. | Memory explodes under write bursts or slow consumers; lost on node restart. | Small non-critical pub/sub brokers. |
| **C. Dual-Group Watch Hub (Synced vs. Unsynced) + Periodic MVCC Compaction** | Zero Apply-Loop blocking; bounded RAM; exact-order resumable watches; controlled disk footprint. | Clients lagging past compaction window must handle `ErrCompacted` via full List-Watch resync. | **Chosen Approach** (etcd v3 & Kubernetes Informer model). |

#### Concrete Mechanics
1. **Synced vs. Unsynced Watcher Isolation:**
   - **Synced Watchers** are caught up to `current_revision` and indexed in an in-memory interval/prefix tree. On each Raft commit, the Apply Loop performs a **non-blocking push** into each watcher's small bounded channel (e.g., 128 events).
   - **Slow Watcher Demotion:** If a watcher's channel is full (slow TCP drain), the Apply Loop **never blocks**—it drops the pending buffer and demotes that watcher to the **Unsynced** set, recording its `last_sent_revision`.
   - **Background Catch-Up:** A dedicated background worker periodically scans BoltDB from `last_sent_revision + 1` in throttled batches for Unsynced watchers, streaming events until they catch up to `current_revision` and promote back to Synced.

```text
  [Raft Apply Loop] --(Non-blocking O(1) push)--> [Synced Watchers (RAM)]
                                                       |
                                      (Channel Full /  |  ^ (Caught Up to
                                       Reconnect w/    |  |  current_rev)
                                       old start_rev)  v  |
                                              [Unsynced Watchers]
                                                       ^
                                      (Batched read)   |
                                              [BoltDB MVCC Store]
```

2. **MVCC Compaction, Defrag & The List-Watch Resync Protocol:**
   - **Auto-Compaction:** A background compactor runs every 5–15 minutes (e.g., `auto-compaction-retention=5m` or revision-based), deleting historical BoltDB entries older than `compact_revision` (while keeping the latest live value of every key).
   - **Online Defragmentation:** Compaction frees internal BoltDB pages for reuse but does *not* shrink the file size on disk. Periodically run rolling `defrag` on one Follower at a time (never all nodes at once, since `defrag` blocks writes on that node!), transferring leadership last.
   - **Handling `ErrCompacted`:** If a client disconnects for 20 minutes and tries to resume `Watch(start_rev=1000)` after compaction reached `compact_rev=5000`, the server cancels the watch with `ErrCompacted(5000)`. The client executes the **List-Watch Pattern**: call `Range(prefix)` to get a consistent snapshot at `rev = 5042`, rebuild local cache, and open a new `Watch(start_rev=5043)`.

---

### Deep Dive 5: Split-Brain Partitions, Asymmetric Faults & Pre-Vote Safety

#### The Bottleneck & Failure Scenario
Network partitions in real data centers are rarely clean halves. Two subtle partition bugs cripple naive Raft implementations:
1. **Stale Minority Leader:** A 5-node cluster partitions into `[A(Leader), B]` and `[C, D, E]`. The majority `[C, D, E]` elects `C` as the new Leader in `term 8`. Meanwhile, isolated Leader `A` still thinks it is Leader in `term 7` and could serve stale reads if not fenced.
2. **The Disruptive Partitioned Node (Term-Inflation Outage):** Suppose Node `E` suffers an **asymmetric network fault**: it cannot receive heartbeats from Leader `A`, so its election timer fires repeatedly, incrementing its `term` to `9, 10, 11... 500`. When the partition heals (or if `E`'s outbound packets still reach `A`), `E` broadcasts `RequestVote(term=500)`. Under basic Raft, seeing a higher `term` immediately forces healthy Leader `A` to step down, halting all cluster writes while a needless election runs—even though `E`'s log is stale and `E` can never win!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Vanilla Raft (2014 Paper Base)** | Minimal protocol state machine. | Vulnerable to term-inflation disruptions on asymmetric partitions and stale minority reads without quorum check. | Academic / toy implementations. |
| **B. Asymmetric Timeout Tuning Only** | No protocol changes. | Only delays disruption; does not prevent partitioned nodes from bumping terms. | Insufficient for 99.99% SLAs. |
| **C. Raft + `PreVote` + `CheckQuorum` + `Learner` Nodes** | Zero disruption from partitioned nodes; stale minority leaders auto-abdicate; safe zero-downtime membership changes. | Minor extra RTT on genuine elections (negligible vs. availability gain). | **Chosen Approach** (Standard in etcd, TiKV, CockroachDB). |

#### Concrete Mechanics
1. **`CheckQuorum` (Eliminating Stale Minority Leaders):** The Leader monitors whether it received heartbeat responses from a quorum of peers within every `election_timeout`. If not (like Node `A` in `[A, B]`), it **voluntarily steps down to Follower** and aborts all in-flight writes and `ReadIndex` calls.
2. **`PreVote` Two-Phase Election (Stopping Term Inflation):** When Follower `E`'s election timer expires, it does **not** increment its real `term`. Instead, it sends `PreVote(nextTerm = term + 1, lastLogIndex, lastLogTerm)`. Peers grant `PreVote` *only if* (a) `E`'s log is at least as up-to-date as theirs **and** (b) they have not heard from a healthy Leader within their own election timeout. Because `[A, B, C, D]` hear Leader `A`, they reject `E`'s `PreVote`, and `E` never disrupts the cluster!

```text
        Minority Partition [Term 7]          Majority Partition [Term 8]
     +-------------------------------+    +-------------------------------+
     | Node A (Old Leader)           |    | Node C (New Leader, Term 8)   |
     |  - CheckQuorum FAILS ->       |    |  - Heartbeats D, E every 100ms|
     |    Steps down to Follower!    |    |  - Commits writes & ReadIndex |
     |  - Rejects writes & reads     |    |                               |
     |                               |    | Node D, Node E (Followers)    |
     | Node B (Follower)             |    |  - Reject PreVote from A/B    |
     |  - PreVote blocked by split   |    |    while Leader C is healthy  |
     +-------------------------------+    +-------------------------------+
               X --- Network Partition --- X
```

3. **Non-Voting `Learner` Nodes for Safe Scaling & Replacement:** When replacing a dead node in a 3-node cluster, adding a fresh voter directly risks losing quorum while it downloads a multi-GB snapshot. Adding the node as a **non-voting `Learner`** streams snapshots and logs asynchronously without changing quorum size `Q`; only once caught up is it promoted atomically to `Voter`.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Leader Crash / Full AZ Outage** | Writes pause during election; risk of mass lease expiration if clocks skew. | Remaining `2f` nodes elect new Leader in `< 1–2s` (`election_timeout = 1000ms`). New Leader **resets all active lease countdown timers** from `0` upon taking office so healthy clients aren't mass-evicted during failover. |
| **Disk `fsync` Spike (Noisy EBS / Slow SSD)** | Missed heartbeats trigger endless leader elections; cluster thrashing. | Provision dedicated local NVMe SSDs (`i3en` / `c6id`) with `ionice` real-time I/O priority for WAL; separate WAL and BoltDB mounts; tune `heartbeat=100ms`, `election=1000ms`. |
| **BoltDB `NOSPACE` Quota Exhaustion** | Cluster flips read-only; all lock renewals and Kubernetes scheduling halt! | Alert loudly at **70% quota usage**; enforce automated periodic compaction + rolling Follower `defrag`; emergency runbook: `compact -> defrag -> alarm disarm`. |
| **Permanent Quorum Loss (e.g., 2 of 3 Nodes Destroyed)** | Cluster permanently halts writes to preserve linearizability (CP guarantee). | **Never auto-shrink quorum** (causes instant split-brain!). Operator verifies dead nodes are permanently fenced, restores latest S3 snapshot (taken every 30 min), and bootstraps a clean cluster with `--force-new-cluster`. |
| **Client Heartbeat Starvation / Transient Jitter** | Healthy lock holder loses lease prematurely and crashes. | Client SDK multiplexes all leases over 1 gRPC stream, sends keepalives at `TTL / 3` intervals (allowing 2 missed ticks before expiry), and immediately aborts local critical work if keepalive stream disconnects. |

### Resiliency & Capacity Guardrails
- **Strict Control-Plane Quotas:** Enforce hard limits on value size (`<= 1.5 MB`), total DB size (`<= 8 GB`), max keys per `Txn`, and max concurrent gRPC streams per client identity to prevent a single misbehaving tenant from choking the Raft log.
- **AZ-Aware Topology & Witness Placement:** Spread a 3-node or 5-node cluster evenly across **3 Availability Zones** (`2-2-1` for 5 nodes). Never put `3` nodes of a 5-node cluster in one AZ—losing that single AZ would kill quorum!
- **Automated Disaster Recovery (Snapshots):** Run a scheduled sidecar taking consistent BoltDB snapshots (`etcdctl snapshot save`) every 15–30 minutes to cross-region S3, plus automated weekly restore drills to verify RPO/RTO.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Disk Health (Top Predictor of Outages):* `wal_fsync_duration_seconds` p99 (`> 25ms` warn, `> 100ms` P0 page) and `backend_commit_duration_seconds` p99.
  - *Consensus Stability:* `leader_changes_seen_total` (should be `0` per hour in steady state), `has_leader` (`0` = P0 page!), `raft_proposals_failed_total`, and `network_peer_round_trip_time_seconds`.
  - *Storage & Watches:* `mvcc_db_total_size_in_use_bytes / quota`, `watch_stream_unsynced_count`, and active lease count.
- **Security & Secret Hygiene:** Enforce **mTLS** with automatic short-lived cert rotation (SPIFFE/SPIRE or cert-manager) for both client and peer ports; isolate multi-tenant apps via prefix-based **RBAC** (`/tenants/team-a/*`); enable envelope encryption (KMS-backed AES-256-GCM) for sensitive values (e.g., Kubernetes Secrets) before they hit WAL or snapshots.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why shouldn't we use etcd or ZooKeeper as a general-purpose KV store or high-throughput message queue?**
> Every write is replicated to a quorum, `fsync`'d to a sequential WAL, and applied single-threaded to maintain linearizability—capping throughput at ~10K–25K TPS and working set at `2–8 GB` (RAM/`mmap` bound). Using it as a queue causes massive write amplification, BoltDB fragmentation, and MVCC compaction pressure that destabilizes leader heartbeats for the entire infrastructure control plane.

**Q2: Adding nodes does NOT scale write throughput. How do Google Chubby, TiKV, or CockroachDB scale coordination past one Raft group's 25K TPS limit?**
> You shard the keyspace into **independent consensus groups** (**Multi-Raft** or independent **Chubby Cells**). For example, partition lock namespaces by tenant or shard ID across `K` independent 3- or 5-node Raft groups (each with its own leader and WAL). Cross-group transactions are avoided (or coordinated via 2PC/Percolator where needed), letting write throughput scale linearly with the number of Raft groups while preserving strict linearizability inside each group.

**Q3: What if a client holds a lock, gets a Fencing Token, and needs to write to a legacy downstream system (e.g., NFS or an older third-party API) that cannot validate Fencing Tokens?**
> You have two practical patterns: (1) Place a lightweight **Fencing Proxy / Sidecar** in front of the downstream resource that tracks `max_seen_token` per resource ID and drops stale requests before forwarding, or (2) map the fencing token onto existing conditional-write primitives—such as S3 conditional PUTs (`If-Match` / ETag), DynamoDB `ConditionExpression`, or writing immutable epoch-named files (`output_epoch_34.parquet`) and atomically flipping a single pointer inside the consensus store itself.

**Q4: What happens to active client leases immediately after a Raft leader crashes and a new leader is elected?**
> In a naive design, the new leader might immediately compare old timestamps and expire thousands of active leases during the 1–2 second election outage, causing a catastrophic cluster-wide lock/pod eviction storm! Instead, etcd and ZooKeeper **do not replicate lease countdown ticks**; upon election, the new leader restarts every existing lease's countdown timer from its full `granted_ttl` (using its own local monotonic clock), giving every healthy client a full TTL window to reconnect its `LeaseKeepAlive` stream.

**Q5: What is the classic ZooKeeper stale-read trap compared to etcd's default read semantics?**
> By default, ZooKeeper serves reads locally from whichever Follower a client is connected to—providing **sequential consistency** (your own writes + monotonic order), *not* **linearizability**! If Client A writes a new config to the Leader and tells Client B over RPC to read it, Client B hitting a lagging Follower can read stale data. ZooKeeper requires calling asynchronous `sync()` before `getData()` (and even that had edge cases during leader transitions), whereas etcd defaults to strictly linearizable reads via **`ReadIndex`**.

**Q6: How do you safely grow a live 3-node production cluster to 5 nodes without risking quorum loss?**
> Add new nodes **strictly one at a time** as non-voting **`Learner`** members: `3 -> (3 + 1 Learner) -> promote to 4 -> (4 + 1 Learner) -> promote to 5`. Never add two voting nodes simultaneously (`3 -> 5`): doing so instantly raises quorum from `2` to `3`, so if a single existing node hiccups before the two blank new nodes finish downloading snapshots, the entire cluster immediately loses quorum and halts!

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | `2f + 1` symmetric **Raft** (or ZAB) cluster across 3+ AZs (`5` nodes = production sweet spot; never `9+` due to fan-out & tail latency). |
| **Storage Engine** | **etcd:** Sequential NVMe WAL + **MVCC Revision Log + BoltDB B+Tree** + RAM `KeyIndex` (`2–8 GB` cap). **ZK:** RAM `DataTree` + `TxnLog`. |
| **Write & Read Paths** | Writes: Leader group-commit WAL `fsync` + parallel `AppendEntries` quorum ACK. Reads: Linearizable **`ReadIndex`** (zero disk I/O, 1 heartbeat RTT). |
| **Lock Correctness (Kleppmann)** | Leases alone are **UNSAFE** under GC pauses/clock skew; return monotonic **`create_revision` / `zxid` Fencing Token**, validated atomically by Storage Server! |
| **Herd-Free Locks & Elections** | Ephemeral Sequential / Lease + Prefix `CreateRevision`: watch **ONLY predecessor `N-1`** -> `O(1)` wakeups, strict FIFO fairness, self-healing. |
| **Watch Streams & Compaction** | **Synced vs. Unsynced** Watch Hub prevents Apply-Loop stalls; periodic MVCC compaction + rolling `defrag`; clients recover `ErrCompacted` via **List-Watch**. |
| **Partition Safety** | **`CheckQuorum`** forces minority leaders to step down; **`PreVote`** prevents partitioned nodes from inflating terms; **`Learner`** nodes make scaling safe. |
| **#1 Ops Metric** | `wal_fsync_duration_seconds` p99 (`< 10ms` on dedicated NVMe) + `mvcc_db_total_size` quota alerts + reset lease timers on leader failover. |
