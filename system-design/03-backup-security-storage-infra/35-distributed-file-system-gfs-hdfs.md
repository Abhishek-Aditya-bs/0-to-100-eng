# Design a Network / Distributed File System (GFS / HDFS)

> **Target Context:** Distributed Storage (Google, Salesforce, Rubrik, Databricks, Microsoft)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed File System (DFS) like **Google File System (GFS / Colossus)** or **Hadoop Distributed File System (HDFS)** presents a single, unified hierarchical namespace over tens of thousands of commodity servers with local disks. Rather than optimizing for low-latency random 4 KB overwrites like local POSIX filesystems or OLTP databases, a DFS is engineered for **multi-petabyte to exabyte scale, high sustained sequential throughput, and append-heavy workloads**—backing batch analytics (Spark/MapReduce), ML training datasets and checkpoints, database write-ahead logs, and immutable backup snapshots.

Three core architectural tensions make this system notoriously hard at scale:

1. **Centralized Metadata Simplicity vs. The Single-Master Wall (RAM & Small Files):** Holding the entire directory tree and block-to-node map in a single Master's RAM unlocks sub-5ms metadata lookups and global rack-aware placement decisions. Yet a single Master becomes both a Single Point of Failure (SPOF) and a hard memory/GC ceiling—especially when millions of tiny files explode metadata overhead—requiring High Availability (QJM/ZooKeeper) and **Federated / Sharded Metadata** (HDFS Federation, Colossus on Bigtable).
2. **Sustained Multi-TB/s Throughput vs. Consistency Across Constant Commodity Failures:** Across 30,000 servers and 360,000+ disks, hardware failures (bad sectors, dead NICs, Top-of-Rack switch outages, silent bit-rot) are the **norm, not the exception**. Streaming gigabytes per second without choking the Master requires strictly **decoupling Control Flow from Data Flow**, while preserving replica ordering and detecting stale nodes on concurrent appends.
3. **Storage Efficiency (Cost/PB) vs. Recovery Speed & Write Latency:** Standard 3x replication guarantees fast appends and 1-hop recovery but imposes a **200% storage tax** (300 PB raw for 100 PB logical). **Reed-Solomon Erasure Coding** slashes raw overhead to ~1.33x–1.5x, but amplifies recovery network fan-in, burns CPU parity cycles, and complicates in-place appends—forcing hot-to-cold storage tiering.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Hierarchical Namespace Operations:** Support POSIX-like metadata operations: `create`, `open`, `mkdir`, `ls`, atomic `rename` (within a namespace), `stat`, and `delete` (with lazy trash/reclaim).
2. **Large-File Sequential Streaming (Read & Write):** Split multi-GB to multi-TB files into fixed **64–128 MB chunks/blocks** and stream bytes directly between clients and storage nodes at line rate.
3. **High-Throughput Append Semantics:** Support concurrent multi-writer atomic **`Record Append`** (GFS model) or single-writer append with explicit **`hflush` / `hsync`** durability guarantees (HDFS model).
4. **Automated Replication, Self-Healing & Rebalancing:** Enforce rack-aware replica placement, automatically detect failed nodes/disks via heartbeats, re-replicate under-replicated blocks in priority order, scrub silent corruption, and rebalance newly added storage nodes.
5. **Storage Tiering & Metadata Snapshots:** Support Copy-on-Write (CoW) directory snapshots and background conversion of cold, immutable blocks from 3x replication to **Reed-Solomon Erasure Coding**.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **100 PB -> 1 EB** logical storage across **3,000 -> 30,000+** commodity nodes; **1B+ files/blocks** across federated namespaces. |
| **Throughput (Primary Goal)** | **100 GB/s to 3+ TB/s** aggregate cluster read/write bandwidth; single client saturates 10–25 Gbps NIC on sequential scans. |
| **Latency** | Metadata RPC: `< 5ms` p99 (Master RAM); Read first-byte: `< 20ms` p99; Append ACK: `< 50ms` p99 (bandwidth prioritized over random IOPS). |
| **Durability & Integrity** | **11 nines (`99.999999999%`)** annual durability via rack-aware 3x replication or `RS(10,4)` EC; end-to-end **CRC32C** detection of silent bit-rot. |
| **Availability & Recovery** | **99.99%** cluster availability; **RPO = 0** for committed namespace metadata; **RTO < 30s** for Active->Standby Master failover. |
| **Consistency Model** | **Linearizable** namespace metadata via Quorum Journal (Raft/Paxos); **defined / strong single-writer** (HDFS) or **at-least-once concurrent append** (GFS) with version-number stale-replica fencing. |
| **Security & Multi-Tenancy** | Kerberos / mTLS identity, stateless signed **Block Access Tokens**, POSIX ACLs, directory storage quotas, and KMS envelope encryption (TDE). |

### Out of Scope
- Full strict POSIX random-write byte-range locking and `mmap` coherence for running OLTP relational databases directly on top (that is the domain of CephFS / Lustre / GPFS).
- Query planning, table formats, or shuffle services (Spark, Trino, Iceberg, and Delta Lake layer *above* the DFS).
- Synchronous multi-continent active-active writes (cross-region DR relies on async snapshot/block replication like `DistCp`).

---

## 3. Back-of-the-Envelope Estimations

Assume a hyperscale analytics & backup cluster (**Google / Databricks / Rubrik** scale): **100 PB logical data** per logical cluster (scaling to **1 EB** federated), **128 MB chunk/block size**, and **512 MB** average file size.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Raw Storage (3x Hot)** | `100 PB × 3 replicas` | **300 PB raw** |
| **Raw Storage (EC Cold)** | `100 PB × 1.4` using `RS(10,4)` | **140 PB raw** (saves **160 PB**!) |
| **Storage Nodes (DataNodes)** | `300 PB / 100 TB usable per node` (12 × 10 TB disks) | **3,000 nodes** (**30,000** at 1 EB) |
| **Total Chunks / Blocks** | `100 PB / 128 MB` (`10^17 / 1.34×10^8`) | **~750M–800M blocks** (~2.4B replicas) |
| **Master Metadata RAM (Normal)** | `200M files × 150 B` + `800M blocks × 300 B` (incl. replica ptrs) | **~270 GB RAM** (single NameNode limit!) |
| **Master RAM (Small-Files Wall)** | If avg file = `1 MB`: `100B files × 300 B` | **30 TB RAM** (impossible on 1 Master!) |
| **Heartbeat RPC Rate** | `3,000 nodes / 3s` interval (`30,000 / 3s` at 1 EB) | **1K/s** (**10K/s** at 1 EB) |
| **Full Block Report Burst** | `800K replicas/node × 16 B = 12.8 MB/node × 3,000` | **38.4 GB** burst on cluster reboot |
| **Aggregate Data Bandwidth** | `3,000 nodes × 1 GB/s` sustained disk/NIC I/O | **3 TB/s** aggregate throughput |
| **Master Metadata QPS** | 100K clients × 1 metadata call/s (95% client-cached) | **50K–150K RPC/s** |

### Architectural Implications
- **Strict Control Plane vs. Data Plane Split:** **3 TB/s** of payload traffic would instantly melt the Master if proxied. Clients contact the Master *only* for metadata, cache `(file_id, chunk_index) -> [chunk_handle, locations]` for minutes, and stream 128 MB blocks directly from ChunkServers.
- **Why 64–128 MB Chunks (Instead of 4 KB OS Pages):** Increasing block size from 4 KB to 128 MB shrinks the Master's block table by **32,768×**, amortizes TCP connection setup over long sequential transfers, and cuts Master RPC volume by orders of magnitude.
- **Single-Master Memory Ceiling Forces Federation:** Even at healthy 512 MB average files, **270 GB** of metadata already pushes a single JVM NameNode into multi-second GC pauses; under a small-files workload (30 TB metadata), a single Master collapses outright. Scaling toward 1 EB demands **Federated Metadata Sharding** (HDFS Federation / Colossus Bigtable-backed metadata) plus small-file compaction.

---

## 4. Core Entities & Data Model

A Distributed File System maintains a strict boundary between **persistent namespace truth** (Master), **ephemeral physical block locations** (Master RAM rebuilt from ChunkServers), and **raw payload + checksums** (ChunkServer local disks).

### Storage Engine Selection
| Plane / Workload | Storage Engine | Why |
| :--- | :--- | :--- |
| **Namespace Tree & File-to-Chunk Map** | **In-Memory Radix/B-Tree** + **`EditLog` (WAL) on QJM / Paxos** + **`FsImage` Checkpoints** | Sub-millisecond path traversal (`O(depth)`), atomic `rename`, and linearizable `RPO = 0` durability across majority quorum JournalNodes. |
| **Exabyte / Sharded Metadata (Colossus)** | **Distributed Ordered KV Store (Bigtable / RocksDB-Raft)** | Eliminates single-node RAM ceiling by range-partitioning directory prefixes across stateless metadata Curators. |
| **Chunk-to-Replica Location Map** | **Ephemeral In-Memory Map Only (NOT persisted to EditLog)** | ChunkServers are the ground truth of what survives on their disks; rebuilding locations via Block Reports eliminates Master/disk state divergence. |
| **Data Plane Chunks & Checksums** | **Local OS Filesystem (XFS / Ext4) or Raw Block Store** | Stores each 128 MB chunk as a contiguous file (`blk_<id>`) alongside a compact CRC32C sidecar (`blk_<id>_<ver>.meta`), leveraging OS page cache & proven disk allocators. |
| **HA Leader Election & Fencing** | **ZooKeeper / Raft (QJM Epochs)** | Guarantees single-Active NameNode election and monotonic fencing epochs to eliminate split-brain. |

### Concrete Metadata & On-Disk Layout

```text
CONTROL PLANE (Master / NameNode)
--------------------------------------------------------------------------
1. Persisted in FsImage + EditLog (Quorum Journal):
   INode {
     inode_id:      uint64        // Unique file/dir identifier
     parent_id:     uint64        // Parent directory inode
     name:          string        // Basename (atomic rename updates ptr)
     type:          FILE | DIR | SYMLINK
     permissions:   uint16 + owner + group + acl_id
     repl_factor:   uint8         // e.g., 3 (or EC policy_id: RS_10_4)
     chunk_size:    uint32        // 134,217,728 (128 MB)
     chunk_handles: [uint64]      // Ordered list of immutable 64-bit IDs
     chunk_meta:    { handle -> (chunk_version: uint64, length: uint64) }
     snapshot_id:   uint32        // Copy-on-Write diff reference
   }

2. Ephemeral in Master RAM Only (Rebuilt via ChunkServer Block Reports):
   ChunkLocations {
     chunk_handle:   uint64       // Key
     replicas:       [NodeID]     // Live ChunkServers holding valid version
     primary_lease:  (NodeID, lease_expiry_ts, lease_epoch)
     corrupt_nodes:  [NodeID]     // Flagged for invalidation & re-repl
   }

DATA PLANE (ChunkServer / DataNode Local XFS/Ext4 Disk)
--------------------------------------------------------------------------
  /data/disk01/current/BP-<pool_id>/finalized/
    blk_1073741825                // Raw payload (up to 128 MB)
    blk_1073741825_1004.meta      // Header (ver=1004) + 2,048 x 4B CRC32C
                                  // (1 CRC32C per 64 KB slice = 8 KB file)
```

> **Why `ChunkLocations` is never persisted in `EditLog`:** Disks die, nodes reboot, and racks move constantly. Persisting replica locations in the Master's WAL would double EditLog write amplification and still be stale after a crash. Letting ChunkServers authoritatively report what they physically hold on disk keeps recovery simple and self-correcting.

---

## 5. API & System Interface Contract

Applications interact through a thick **Client Library (`DFSClient`)** over gRPC / Protobuf RPCs. The client library transparently translates byte offsets into chunk indexes (`chunk_idx = byte_offset / 128MB`), caches metadata, manages write pipelines, and verifies checksums.

### 1. Open / Locate Chunks (Control Plane — Batched Prefetch)
```protobuf
rpc GetChunkLocations(GetChunkLocationsRequest) returns (GetChunkLocationsResponse);
```
**Request:**
```json
{
  "path": "/warehouse/events/2026-12-20/part-00042.parquet",
  "start_chunk_index": 0,
  "batch_count": 16,
  "client_rack": "/dc1/rack04"
}
```
**Response (`< 5ms` p99, cached by client for 5 min):**
```json
{
  "file_length": 2147483648,
  "chunks": [
    {
      "chunk_index": 0,
      "chunk_handle": "chk_98123001",
      "chunk_version": 12,
      "replicas_sorted_by_distance": [
        "dn-r04-n11:50010",
        "dn-r04-n19:50010",
        "dn-r12-n03:50010"
      ],
      "block_access_token": "hmac_v2_eyJleHAiOjE3OTc3NDk..."
    }
  ]
}
```

### 2. Allocate Chunk / Acquire Primary Lease (Control Plane — Idempotent)
```protobuf
rpc AllocateChunk(AllocateChunkRequest) returns (AllocateChunkResponse);
```
**Request:**
```json
{
  "path": "/logs/ingestion/stream-09.wal",
  "client_id": "client_spark_exec_44",
  "idempotency_key": "alloc:stream-09:idx_14:attempt_1",
  "previous_chunk_handle": "chk_98123013",
  "excluded_nodes": ["dn-r08-n02:50010"]
}
```
*If the client retries after an RPC timeout, `idempotency_key` ensures the Master returns the already-allocated `chunk_handle` instead of leaking an orphan chunk. `excluded_nodes` lets the client avoid a dead DataNode during pipeline recovery.*

### 3. Direct Data Plane Streaming (`ReadChunk` / `PushDataPacket` / `RecordAppend`)
```protobuf
rpc ReadChunk(ReadChunkRequest) returns (stream DataPacket);
rpc PushDataPacket(stream DataPacket) returns (PushAck);     // Data Flow
rpc CommitWrite(CommitWriteRequest) returns (CommitWriteResponse); // Control
rpc RecordAppend(RecordAppendRequest) returns (RecordAppendResponse);
```
- Every `DataPacket` carries a **64 KB payload**, `seq_no`, `chunk_handle`, `chunk_version`, `block_access_token`, and client-computed `crc32c`.
- `RecordAppend` returns `{ "assigned_offset": 67108864, "status": "OK" }` (or `RETRY_NEXT_CHUNK` if the record would cross the 128 MB boundary).

### 4. ChunkServer Control Loop (`Heartbeat` & `BlockReport`)
```protobuf
rpc SendHeartbeat(HeartbeatRequest) returns (HeartbeatResponse);
rpc IncrementalBlockReport(IBRRequest) returns (IBRAck);
```
- **Heartbeat (every 3s):** Reports free disk capacity, active xceiver threads, volume health, and active Primary lease renewals. Master piggybacks **asynchronous commands** (`REPLICATE_CHUNK`, `DELETE_CHUNK`, `RECOVER_LEASE`) in the response—Master *never* initiates blocking outbound RPCs to ChunkServers!

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline architecture isolates the **Metadata Control Plane** (Active/Standby Masters synchronized over a Quorum Journal) from the **High-Bandwidth Data Plane** (thousands of rack-aware ChunkServers streaming directly to clients).

```text
                   +-----------------------------------+
                   |     DFSClient (App / Spark)       |
                   |  [Local Chunk Location Cache]     |
                   +--------+-----------------+--------+
                            |                 |
         (1) Metadata RPCs  |                 | (2) Direct 128 MB TCP
         (GetLoc/Alloc)     |                 |     Data Streaming
                            v                 |     (Never via Master!)
  +-------------------------+---------------+ |
  |       CONTROL PLANE (HA Metadata)       | |
  |                                         | |
  |  +---------------+    +---------------+ | |
  |  | Active Master |    |Standby Master | | |
  |  | (NameNode)    |    | (Hot Standby) | | |
  |  | RAM: Inodes + |    | Tails QJM +   | | |
  |  | ChunkLoc Map  |    | Checkpoints   | | |
  |  +-------+-------+    +-------+-------+ | |
  |          |  Sync WAL          ^         | |
  |          v  (Epoch Fenced)    |         | |
  |  +-------+--------------------+-------+ | |
  |  |  Quorum Journal Manager (3-5 QJs)  | | |
  |  |  + ZooKeeper Failover Controller   | | |
  |  +------------------------------------+ | |
  +--------------------+--------------------+ |
                       ^                      |
   (3) Heartbeats (3s) |  & Block Reports     |
       (Piggybacked    |  Replicate/Delete    |
        Commands)      |  Instructions)       |
  +--------------------+----------------------+-------------------+
  |                    DATA PLANE (Commodity Racks)               |
  |                                                               |
  |   +--- Rack 1 ---+    +--- Rack 2 ---+    +--- Rack 3 ---+    |
  |   | [ChunkSrv A] |    | [ChunkSrv C] |    | [ChunkSrv E] |    |
  |   |  chk_1 (v12) |<==>|  chk_1 (v12) |    |  chk_2 (v4)  |    |
  |   | [ChunkSrv B] |    | [ChunkSrv D] |    | [ChunkSrv F] |    |
  |   |  chk_2 (v4)  |    |  chk_1 (v12) |    |  chk_2 (v4)  |    |
  |   +--------------+    +--------------+    +--------------+    |
  +---------------------------------------------------------------+
```

### Read Path Walkthrough (Sequential Large-File Read)
1. **Offset-to-Chunk Math:** The application requests bytes `[268435456, 402653184)` of `/warehouse/data.parquet`. `DFSClient` computes `chunk_index = 268435456 / 128MB = 2`.
2. **Metadata Lookup (Cache-First):** `DFSClient` checks its local metadata cache. On a cache miss, it sends a batched `GetChunkLocations(path, start_idx=2, batch=16)` RPC to the **Active Master**.
3. **Topology-Sorted Replicas:** The Master validates ACLs, signs a short-lived `block_access_token`, and returns the `chunk_handle`, `chunk_version`, and replica list **sorted by network distance** (same node -> same rack -> different rack).
4. **Direct Streaming & Checksum Verification:** `DFSClient` opens a persistent TCP connection to the closest ChunkServer (or reads the local file directly via **Short-Circuit Local Read** if co-located!). The ChunkServer streams 64 KB packets alongside their CRC32C checksums.
5. **Transparent Failover on Error:** If a ChunkServer times out or a 64 KB slice fails CRC32C verification, `DFSClient` silently fails over to the second replica in the list and reports the bad replica to the Master.

### Write Path Walkthrough (Create & Streaming Append)
1. **Namespace & Chunk Allocation:** `DFSClient` calls `CreateFile` and `AllocateChunk` on the **Active Master**. The Master logs the inode/chunk creation synchronously to the **Quorum Journal Manager (QJM)**, selects 3 rack-aware ChunkServers, assigns one as the **Primary** with a 60-second **Lease**, increments `chunk_version`, and returns the pipeline `[Primary, Secondary 1, Secondary 2]`.
2. **Data Push (Daisy-Chain Pipeline):** `DFSClient` streams 64 KB data packets **only to the nearest replica**, which simultaneously forwards each packet to the next replica in a TCP daisy chain, buffering bytes in LRU memory until committed.
3. **Serialized Control Commit:** Once all replicas acknowledge receipt of the buffered data, `DFSClient` sends a `CommitWrite` command to the **Primary**. The Primary assigns a deterministic serial order, flushes locally, and forwards the order to both Secondaries.
4. **Commit & Finalize:** Once both Secondaries acknowledge, the Primary replies `OK` to the client. When the 128 MB chunk fills (or the file closes), ChunkServers emit an **Incremental Block Report** to the Master and the Master finalizes the chunk length in the EditLog.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks deceptively clean. In production at Google, Databricks, and Rubrik scale, five brutal engineering walls break naive implementations. Let's engineer through each one.

---

### Deep Dive 1: Decoupled Control-Flow vs. Data-Flow Write Pipeline, Primary Leases & Atomic Record Append

#### The Bottleneck & Failure Scenario
Suppose a client needs to write a 128 MB chunk to 3 replicas. If the client sends 3 copies itself (star topology), it wastes 3× its outbound NIC bandwidth and hits cross-rack switches twice. If the Master mediates writes, the Master collapses under GB/s traffic. Worse, what if **50 MapReduce/Spark workers append log records concurrently** to the same file, or a Secondary crashes mid-write and reboots 2 hours later with half-written stale data?

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Master-Proxied Replication** | Trivial ordering; single point of coordination. | Master NIC instantly saturates; zero horizontal write scaling. | Never in a DFS. |
| **B. Client Star-Fanout (3 Parallel Streams)** | Simple client logic; lower single-hop latency. | 3× client egress NIC consumption; poor cross-rack bandwidth utilization; inconsistent replica ordering under concurrent writers. | Small metadata/KV writes (Dynamo/Cassandra), not 128 MB bulk streams. |
| **C. Decoupled Data-Flow Daisy-Chain + Primary Lease Control Flow** | Saturates every machine's full-duplex NIC; cuts client egress to 1×; Primary serializes concurrent mutations without Master involvement. | Slightly higher pipeline RTT; requires lease fencing and chunk version numbers for failure recovery. | **Chosen Approach** (GFS & HDFS core innovation). |

#### Concrete Mechanics
1. **Rack-Aware Daisy-Chain Data Flow (Linear Pipeline):** To avoid network bottlenecks, data flows linearly along the shortest IP-topology path (`Client -> Closest Replica -> Next Closest -> Last`) rather than in Primary-first order. Each ChunkServer forwards incoming 64 KB packets **as soon as it starts receiving them** (cut-through pipelining over full-duplex switched Ethernet), so total transfer time for `B` bytes across `R` replicas at bandwidth `T` is `B/T + R × L` (nearly identical to writing 1 copy!).
2. **Primary Lease Control Flow (Master Out of Data Path):** The Master grants a **60-second Primary Lease** to one replica (extended via piggybacked Heartbeats as long as writes continue). Only the **Primary** decides the serial mutation order for all concurrent clients writing to that chunk—ensuring every replica applies mutations in the exact same order without asking the Master per write.
3. **GFS Atomic `Record Append` Semantics:** When multiple writers append concurrently without distributed locks, clients send payload only (no byte offset). The Primary checks whether `current_offset + record_size > 128 MB`:
   - If it would overflow, the Primary **pads the chunk to 128 MB**, instructs Secondaries to pad, and tells the client to retry on the next chunk.
   - Otherwise, the Primary appends at its current offset and pushes the exact offset to Secondaries. If *any* Secondary fails, the client retries—meaning a chunk may contain **duplicate records or padding** (GFS's famous **at-least-once, defined-but-inconsistent** model). Readers handle this trivially via embedded record checksums and unique record IDs. *(By contrast, **HDFS** enforces a **Single-Writer Lease** per file, sacrificing multi-writer append for clean, deterministic byte-exact replicas.)*
4. **Stale Replica Detection via Chunk Version Numbers:** Whenever the Master grants a new lease (or recovers a broken pipeline after a replica crashes), it **increments `chunk_version`**, persists it in the EditLog, and updates all currently live replicas. If a crashed or network-partitioned ChunkServer later rejoins holding `v11` while the Master expects `v12`, the Master detects the version mismatch during the Block Report, never returns the stale replica to readers, and schedules it for garbage collection.

```text
  DATA FLOW (Pipelined 64KB TCP)        CONTROL FLOW (Primary Serialized)
  ==============================        =================================
  [Client]                              [Client]
     | (1) Push bytes to nearest           | (2) Write/Append Request
     v                                     v
  [Replica A (Secondary)]               [Replica B (PRIMARY - Lease)]
     | (1a) Forward immediately            | - Assigns serial order/offset
     v                                     | - Applies locally
  [Replica B (PRIMARY)]                    +---(3) Order+Offset---+
     | (1b) Forward immediately            |                      |
     v                                     v                      v
  [Replica C (Secondary)]               [Replica A]          [Replica C]
  (All buffer bytes in LRU RAM)            | (4) Ack              | (4) Ack
                                           +---------->+<---------+
                                                       |
                                        [Primary B] --(5) OK--> [Client]
```

---

### Deep Dive 2: Master High Availability (QJM/ZooKeeper) & Federated Metadata Sharding (Solving the RAM & Small-Files Wall)

#### The Bottleneck & Failure Scenario
Original GFS and HDFS 1.x had a single Master/NameNode. Two catastrophic failures hit at scale:
1. **SPOF & Cold Restart Paralysis:** If the NameNode died, the entire cluster halted. Replaying a 10 GB EditLog and waiting for 30,000 DataNodes to send Block Reports took **30–60 minutes**. Worse, if a network partition or a 45-second JVM Stop-the-World GC pause tricked a Standby into taking over while the old Active was still alive (**Split-Brain**), two Masters would issue conflicting block deletes and corrupt the entire filesystem.
2. **The Single-Master RAM & Small-Files Cliff:** As shown in Section 3, 100 PB of 512 MB files already consumes **~270 GB of NameNode RAM**. If an ML team or IoT pipeline dumps 100M tiny 50 KB images, metadata explodes past a single server's RAM and RPC lock throughput caps out around ~100K ops/sec.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single NameNode + Secondary Checkpoint Node** | Simple architecture. | Not HA! Manual failover, minutes/hours of downtime, potential metadata loss. | Deprecated (HDFS 1.x). |
| **B. Active/Standby HA with Quorum Journal Manager (QJM)** | `RPO = 0`, `< 30s` automatic failover, strict epoch fencing against split-brain. | Still bounded by single-JVM RAM (~500M–1B objects max per namespace). | Standard single-cluster HDFS (10–200 PB). |
| **C. Federated Namespaces (HDFS Federation / Router-Based) + KV-Backed Metadata (Colossus)** | Horizontally scales RAM and metadata QPS to **1+ EB and 100B+ files**; isolates blast radius per tenant/namespace. | Cross-namespace `rename()` is no longer atomic; higher operational complexity (distributed KV or mount table). | **Chosen for Exabyte Scale** (Google Colossus, LinkedIn/Meta HDFS). |

#### Concrete Mechanics
1. **Active/Standby HA & Storage-Level Fencing (QJM):**
   - Instead of shared NFS (which fails silently under stale locks), Active Master writes every EditLog transaction synchronously to a majority quorum (`2f+1`, e.g., 3 of 5) of lightweight **JournalNodes (QJM)** using a Paxos-like protocol stamped with a monotonically increasing **epoch number**.
   - The **Standby Master** continuously tails the QJM EditLog *and* receives duplicate Heartbeats/Block Reports from all ChunkServers—keeping its in-memory inode tree and block map 100% hot (`failover < 30s`).
   - **Checkpointing:** The Standby periodically merges its in-memory state into a fresh `FsImage` checkpoint and uploads it back to the Active, preventing unbounded EditLog growth without stalling Active RPCs.
   - **Split-Brain Prevention (Epoch Fencing):** ZooKeeper Failover Controller (ZKFC) detects an Active crash/GC freeze and promotes Standby with `epoch = N + 1`. When the Standby runs `startLogSegment(epoch = N + 1)` on QJM, a majority of JournalNodes permanently **reject any subsequent write with `epoch <= N`**. Even if the zombie old Active wakes up from a 60s GC pause, it cannot commit a single mutation and immediately self-terminates!
2. **Metadata Federation & Colossus Sharding:**
   - **HDFS Router-Based Federation:** Run `K` independent Active/Standby NameNode pairs (e.g., `NN-1` owns `/warehouse`, `NN-2` owns `/ml-datasets`, `NN-3` owns `/backups`) sharing the exact same pool of 30,000 DataNodes (DataNodes register with all NameNodes using isolated **Block Pools**). Stateless **Metadata Routers** route client RPCs by path prefix.
   - **Colossus (GFS v2) Architecture:** Go one step further—decouple metadata storage from memory altogether by storing the namespace in a **distributed ordered KV store (Bigtable / Spanner / RocksDB-Raft)** range-partitioned by `(parent_dir_id, name)`, served by hundreds of stateless **Curator** processes. This scales metadata linearly to **100B+ files** while keeping hot directories cached in RAM.
3. **Small-Files Mitigation:** Enforce ingestion-side **compaction** into columnar/archive containers (Parquet, ORC, SequenceFile, HAR) or pack tiny files into shared 128 MB immutable container blobs (index maps `small_file_id -> (container_chunk_id, offset, length)`, similar to Facebook Haystack / Apache Ozone).

```text
                      +----------------------------+
                      |  Stateless Metadata Router |
                      |   (Path Prefix / Hash Map) |
                      +------+--------------+------+
                             |              |
         /warehouse/*        v              v        /ml-data/*
      +-----------------------+          +-----------------------+
      | Namespace Shard 1 HA  |          | Namespace Shard 2 HA  |
      | Active <-> Standby    |          | Active <-> Standby    |
      |   | (Epoch N+1) |     |          |   | (Epoch M+1) |     |
      |   v             v     |          |   v             v     |
      | [ QJM Quorum (3/5) ]  |          | [ QJM Quorum (3/5) ]  |
      +-----------+-----------+          +-----------+-----------+
                  | (Block Pool 1)                   | (Block Pool 2)
                  +----------------+-----------------+
                                   v
            +---------------------------------------------+
            |  Shared Pool of 30,000 DataNodes (Racks)    |
            +---------------------------------------------+
```

---

### Deep Dive 3: Rack-Aware Placement, Under-Replicated Healing & Storage Tiering (3x Replication vs. Erasure Coding)

#### The Bottleneck & Failure Scenario
Hardware fails at two granularities: individual disks/servers die daily, and **entire racks** go offline when a Top-of-Rack (ToR) switch or power PDU fails. Placing all 3 replicas in one rack causes total data loss on a ToR outage; placing them across 3 distinct racks doubles cross-rack core-switch traffic on every write. Simultaneously, storing 100 PB of cold Rubrik backups or 2-year-old Databricks Parquet tables with 3x replication burns **200 PB of wasted disk capacity**.

#### Trade-Off Matrix
| Approach | Storage Overhead | Fault Tolerance | Write / Recovery Profile | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. 3x Rack-Aware Replication** | **3.0x** (200% tax) | Survives 2 nodes or 1 rack + 1 node. | Fast streaming appends; **1-to-1** single-block network repair; zero CPU parity math. | **Hot / Active & Appendable Data**. |
| **B. Reed-Solomon `RS(6,3)` or `RS(10,4)`** | **1.5x** (`6,3`) or **1.4x** (`10,4`) | Survives **3** or **4** simultaneous rack/node failures! | No cheap in-place appends; rebuilding 1 lost block requires reading **`k` (6 or 10)** healthy blocks across the network (**reconstruction amplification**). | **Cold Immutable Data** (backups, aged analytics). |
| **C. Locally Repairable Codes (LRC, e.g., Azure `LRC(12,2,2)`)** | **1.33x–1.42x** | Survives 3–4 failures (higher durability than 3x!). | Adds local parity groups covering `k/2` blocks, slashing degraded-read / single-failure repair network traffic by **50%**. | **Hyperscale Cold Tier** (Azure/Colossus/Meta). |

#### Concrete Mechanics
1. **Rack-Aware 3x Placement Policy (The Classic 1 + 2 Split):**
   - **Replica 1:** Placed on the writer's local node (if the client runs inside the cluster) or a random under-utilized rack.
   - **Replica 2:** Placed on a **different rack** (guarantees survival across a full ToR switch / rack power failure).
   - **Replica 3:** Placed on a **different node in the SAME remote rack as Replica 2**.
   - *Why this is brilliant:* A write pipeline only crosses the expensive datacenter spine/core switch **once** (Rack 1 -> Rack 2), instead of twice, while still tolerating a full rack outage AND a simultaneous node failure!
2. **Priority Under-Replicated Queue & Throttled Self-Healing:**
   - When a ChunkServer stops sending Heartbeats for **10 minutes** (configurable dead threshold), the Master marks it dead and queues its chunks into a **Priority Replication Queue**:
     - `P0 (Critical)`: Only **1 valid replica** remains (1 disk away from permanent data loss!).
     - `P1 (High)`: Only 2 replicas remain AND both are on the same rack.
     - `P2 (Normal)`: 2 replicas remain across 2 racks.
   - Master piggybacks `REPLICATE_CHUNK(handle, target_node)` on Heartbeats to healthy holders, strictly throttled by per-DataNode recovery bandwidth caps (e.g., 100 MB/s per node) so a rack failure doesn't starve production jobs.
3. **Hot-to-Cold Erasure Coding Pipeline:**
   - New data lands on **3x Rack-Aware Replicas** for fast appends and low-latency reads.
   - Once a file closes and ages past a policy threshold (e.g., 7 days), an asynchronous **EC Compactor** reads 10 data chunks (or stripes 1 MB cells across 10 data blocks), computes 4 Reed-Solomon parity blocks via SIMD/ISA-L (`RS(10,4)`), places all **14 blocks across 14 distinct racks**, atomically swaps the inode's block pointers in the Master, and schedules the old 3x replicas for lazy deletion—cutting storage cost by **53%** while *increasing* fault tolerance from 2 failures to **4 simultaneous rack failures**.

```text
  HOT TIER: 3x Rack-Aware (1 Spine Hop)     COLD TIER: RS(6,3) Striped (1.5x)
  =====================================     =================================
  [Client @ Rack 1]                         6 Data + 3 Parity across 9 Racks:
     | (local)
     v                                      R1:[D1]  R2:[D2]  R3:[D3]
  Rack 1: [Node A: R1]                      R4:[D4]  R5:[D5]  R6:[D6]
     |                                      R7:[P1]  R8:[P2]  R9:[P3]
     +--- 1 Spine Hop ---> Rack 2: [Node B: R2]
                              | (intra-rack)  * Any 3 racks can die!
                              v               * Reconstruct missing D2 via
                           Rack 2: [Node C: R3] 6 surviving blocks + RS math
```

---

### Deep Dive 4: Silent Data Corruption (Bit-Rot), Checksumming & Lazy Garbage Collection

#### The Bottleneck & Failure Scenario
Modern enterprise HDDs quote an Uncorrectable Read Error (URE) rate of `10^-14` to `10^-15` bits—meaning across a 300 PB cluster (`2.4 × 10^18` bits), silent bit flips, controller firmware bugs, and misdirected writes occur **every single day**. Worse, cold backup blocks may sit unread for months until *all* replicas quietly rot. Separately, if an engineer runs `rm -rf /warehouse/prod`, immediate synchronous disk deletion across 3,000 DataNodes causes both irreversible human catastrophe and Master RPC lock storms.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Rely on Disk Hardware ECC / RAID** | Zero application complexity. | Fails to catch cable/RAM/controller/firmware corruption ("phantom writes"); RAID rebuilds stall multi-TB drives. | Never sufficient at PB scale. |
| **B. Single Whole-Chunk SHA-256 Checksum** | Minimal metadata (32 B per 128 MB). | Any random 4 KB read forces reading the entire 128 MB chunk to verify integrity; breaks streaming appends. | Immutable object archives only. |
| **C. Per-64 KB CRC32C Sidecar + Background Block Scanner + Lazy Trash GC** | Verifies small range reads with zero read amplification; catches silent rot before data loss; protects against accidental `rm -rf`. | 0.006% checksum metadata overhead (8 KB per 128 MB chunk) and low-priority background disk I/O. | **Chosen Approach** (GFS & HDFS standard). |

#### Concrete Mechanics
1. **Per-64 KB Block CRC32C Verification:**
   - Every 128 MB chunk is logically divided into **2,048 × 64 KB blocks**, each paired with a 4-byte hardware-accelerated (`SSE4.2 / ARM CRC32`) checksum stored in `blk_<id>_<ver>.meta` (only **8 KB** per chunk).
   - **On Write:** Client computes CRC32C per 64 KB packet; the final ChunkServer in the pipeline validates checksums before committing and persisting `.meta` alongside the data.
   - **On Read:** ChunkServer reads only the 64 KB slices overlapping the client's byte range, verifies each CRC32C **before returning bytes**, and aborts with `CORRUPT_BLOCK` on mismatch. The client transparently retries Replica 2, while the Master marks the corrupted replica invalid and triggers re-replication from a verified copy.
2. **Proactive Background Block Scanner (Data Scrubber):**
   - To stop silent corruption from killing *all* replicas of cold data before anyone reads it, every ChunkServer runs a throttled background **VolumeScanner** (e.g., 10 MB/s cap per disk) that scans every stored chunk every **14–21 days**, recomputing CRC32C checksums and proactively reporting corrupted blocks to the Master for healing.
3. **Two-Phase Lazy Garbage Collection (Zero-Blocking Deletes):**
   - When a client calls `delete("/warehouse/old")`, the Master does **not** issue synchronous RPCs to delete chunks. Instead, it logs an atomic rename to a hidden trash path (`/.trash/old.<timestamp>`).
   - During the retention window (e.g., 24–72 hours), accidental deletions can be restored instantly via `rename`.
   - Once expired, a background Master namespace scan deletes the hidden metadata, leaving the underlying `chunk_handle`s orphaned. When ChunkServers next send Heartbeats/Block Reports referencing orphaned handles, the Master simply replies with `DELETE_CHUNK` commands—turning deletion into an eventually consistent, self-cleaning background sweep.

```text
[Client] --Read(offset, len)--> [ChunkSrv A]
                                   | Reads 64KB slices + .meta CRC32C
                                   +--> CRC Match? -> Stream 64KB packets
                                   +--> CRC Mismatch!
                                          | Return CORRUPT_BLOCK
[Client] <---(Transparent Failover)-------+
   |
   +--> Read from [ChunkSrv B] (Healthy) & report corrupt A to [Master]
                                                                  |
        [Master] marks A invalid -> schedules re-replication <----+
```

---

### Deep Dive 5: Cluster Meltdowns — Block Report Storms, Hot Chunks & Skew Mitigation

#### The Bottleneck & Failure Scenario
Two operational storms regularly take down real HDFS/GFS clusters:
1. **Block Report Thundering Herd (Post-Restart Meltdown):** After a Master failover or datacenter power event, 30,000 DataNodes reconnect simultaneously and blast **384 GB** of full Block Reports into the Master. The Master's write lock stays saturated for minutes; heartbeats time out; the Master thinks healthy nodes are dead and launches a massive, self-inflicted **re-replication storm** that collapses the network!
2. **Hot Chunk Saturation:** A 10,000-node Spark or PyTorch job reads a single shared 128 MB configuration/embedding file simultaneously. All 10,000 workers hammer the exact **3 ChunkServers** holding that chunk, saturating their 25 Gbps NICs and causing cascading p99 timeouts.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Unthrottled Full Block Reports + Static 3x Replication** | Simplest protocol. | Guaranteed Master lockup after cluster restart; hot chunks cripple distributed ML/Spark jobs. | Small dev clusters (<50 nodes). |
| **B. Safe Mode + Lease-Gated Block Reports + Dynamic Hot-Chunk Fanout & Local Caching** | Smooth restart recovery with zero false re-replications; absorbs 10,000-way read storms cleanly. | Adds Safe Mode startup state machine and telemetry-driven replica scaling. | **Chosen Approach** (Production hyperscale DFS). |

#### Concrete Mechanics
1. **Safe Mode & Lease-Gated Block Reports:**
   - On startup, the Master enters read-only **Safe Mode** (rejecting mutations and suppressing all re-replication/deletion commands) until `>= 99.9%` of known blocks report at least `min_replication = 1` replica, plus a 30-second stabilization extension.
   - During normal operation, ChunkServers send tiny **Incremental Block Reports (IBRs)** only for newly finalized or deleted blocks.
   - Full Block Reports (sent every 6 hours with random jitter) require acquiring a **Block Report Lease** from the Master—capping concurrent full reports to e.g. **16 DataNodes at a time** so Master RPC latency stays `< 5ms`.
2. **Dynamic Hot-Chunk Replication & Local Read Caching:**
   - ChunkServers piggyback top-K hot chunk read rates in Heartbeats. When a chunk exceeds bandwidth thresholds (e.g., shared ML checkpoint or Spark broadcast jar), the Master automatically bumps its replication factor temporarily (`3 -> 20–50`) or clients read via a **Node-Local NVMe Read Cache** (like Databricks Disk Cache / HDFS Centralized Cache Management in `mlock()`ed RAM) to absorb massive read fan-out.
3. **Throttled Cluster Rebalancer:**
   - When adding 500 empty servers to an 85%-full cluster, new writes skew heavily onto the empty nodes (hotspots). A background **Rebalancer** migrates cold chunks from overloaded nodes to empty nodes while preserving rack-awareness invariants and capping cross-rack migration bandwidth.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Active Master Crash / Long GC Pause** | Cluster metadata stalls; Split-Brain risks double-allocating/deleting blocks. | ZKFC triggers automatic failover to hot **Standby Master** (`RTO < 30s`, `RPO = 0`). QJM **epoch fencing** permanently blocks the zombie old Active from committing any EditLog entries. |
| **Top-of-Rack (ToR) Switch Failure** | ~40 nodes offline simultaneously; potential data loss or re-replication network DDoS. | Rack-aware 3x placement (or `RS(10,4)` across 14 racks) guarantees zero data loss. Master delays marking nodes dead for 10 min (avoiding churn on brief switch reboots), then heals P0 blocks first under strict bandwidth caps. |
| **Secondary ChunkServer Dies Mid-Write** | Client write pipeline stalls or leaves diverged replicas with unequal lengths. | Client closes the broken pipeline, excludes the dead node, requests a **new `chunk_version` (Generation Stamp)** from Master, truncates surviving replicas to minimum acknowledged length, and resumes streaming to the 2 healthy replicas (Master asynchronously restores 3rd replica later). |
| **Gray Failure ("Limping" Dying Disk)** | Disk responds to heartbeats but takes 3+ seconds per I/O, destroying tail latency for all readers. | Clients enable **Hedged Reads** (if Replica 1 doesn't respond in e.g. 50ms, speculatively read Replica 2 in parallel). ChunkServer monitors per-disk p99 I/O latency and automatically marks limping volumes offline (`failed_volumes_tolerated`) without crashing the whole node. |
| **Accidental `rm -rf` of Critical Directory** | Instant permanent data loss across petabytes. | **Lazy Trash GC** moves deleted paths to `/.trash` for 24–72 hours + immutable **CoW Snapshots** prevent unlinking of referenced blocks until snapshots expire. |

### Resiliency & Safety Patterns
- **Short-Circuit Local Reads:** When a compute worker (Spark/MapReduce) runs on the exact same physical host as a replica, the ChunkServer passes an open Linux file descriptor over a Unix domain socket so the client reads straight from OS page cache—bypassing TCP loopback completely.
- **Graceful Node Decommissioning:** Before hardware maintenance, operators put a rack/node in `DECOMMISSIONING` state. Master stops placing new writes there and drains all under-replicated blocks cleanly before signaling `DECOMMISSIONED` (safe to power off).
- **Client Backpressure & Retry Budgeting:** Clients apply exponential backoff + jitter on Master `RetriableException` (Safe Mode / failover transition) and maintain a local blacklist of recently failed ChunkServers for 5 minutes.

### Observability, Security & Compliance
- **Golden SLIs / P0 Alerts:**
  - *Durability (Immediate P0 Page):* `MissingBlocks > 0`, `CorruptBlocks > 0`, `UnderReplicatedBlocks (P0: 1 replica left) > 0`.
  - *Control Plane Health:* Master RPC queue/processing p99 latency (`< 5ms`), QJM EditLog sync p99 (`< 10ms`), JVM/heap utilization & GC pause duration, Standby checkpoint lag (`LastCheckpointTime`).
  - *Data Plane Health:* Disk volume failure rate, hedged-read trigger rate (early warning of limping disks!), pipeline recovery count, and cross-rack re-replication throughput.
- **Zero-Trust Security Without Bottlenecking the Master:**
  - Clients authenticate via **Kerberos / mTLS** to obtain a **Delegation Token** from the Master.
  - On `GetChunkLocations` / `AllocateChunk`, the Master checks POSIX ACLs and mints a short-lived HMAC-signed **Block Access Token** (`chunk_handle, permissions, expiry`). ChunkServers verify this token **statelessly** using a shared rotating secret key—zero extra RPCs to the Master on data transfers!
  - **Transparent Data Encryption (TDE):** Each file receives a unique Data Encryption Key (DEK) wrapped by a Key Management Service (KMS) Master Key. The encrypted DEK is stored in the file's extended metadata; **clients** encrypt/decrypt streams end-to-end so neither the Master nor ChunkServers ever see plaintext keys or data.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why did Google evolve from GFS (single Master) to Colossus, and what actually changed?**
> GFS hit two hard walls as Google scaled: (1) a single Master's RAM capped total file count (crippling latency-sensitive services like Gmail/Bigtable/YouTube that created billions of smaller files), and (2) 3x replication at Exabyte scale was financially unsustainable. **Colossus** replaced the single Master with **stateless Curators backed by a distributed Bigtable metadata layer** (eliminating the RAM ceiling and enabling sub-second failover), shrank default chunk sizes to 1 MB–64 MB dynamically, and pushed **Reed-Solomon Erasure Coding** directly into the client/storage layer to cut raw disk overhead from 3.0x to ~1.5x.

**Q2: Why does GFS allow duplicate records and padding on `Record Append`, while HDFS chose single-writer append?**
> GFS prioritized **maximum concurrent append throughput** for massive multi-worker crawlers and MapReduce outputs without expensive distributed locks or 2PC across replicas. Allowing at-least-once append with padding/duplicates pushes trivial deduplication (sequence ID + CRC) to the reader while keeping the storage pipeline blazingly fast. HDFS prioritized **simpler POSIX-like deterministic semantics** for Hadoop analytics—enforcing a strict **Single-Writer Lease** per file so every byte offset is identical across all replicas, trading away multi-writer concurrency for simpler client recovery.

**Q3: How do you solve the "Small Files Problem" when an upstream pipeline writes 50 million 100 KB files per day?**
> Never let 50M tiny files hit the DFS Namespace raw—each file burns ~300 B of Master RAM and turns sequential reads into random disk seeks. Solve it at three layers: (1) **Streaming Compaction at Ingest** (Flink/Kafka Connect buffers small records and flushes 128–512 MB Parquet/ORC files), (2) **Container Packing** (pack small immutable blobs into shared 128 MB container chunks like Facebook Haystack / Apache Ozone, moving the tiny-file index into a RocksDB/KV store), and (3) **Metadata Sharding** (Colossus / HDFS Federation) when namespace scale still exceeds one Master.

**Q4: How do you guarantee a zombie Active NameNode waking up from a 60-second GC pause cannot corrupt the filesystem?**
> Never rely solely on ZooKeeper session timeouts (a paused process doesn't know its lock expired until *after* it wakes up and fires an in-flight RPC!). Enforce **Storage-Level Epoch Fencing** inside the Quorum Journal Manager (QJM): when the Standby promotes, it claims `epoch = N + 1` across a majority of JournalNodes. Any delayed EditLog write from the old Active carrying `epoch = N` is deterministically rejected by the JournalNodes, forcing the old Active to abort immediately. Pair this with **generation-stamped Block Access Tokens** and fencing on DataNodes if needed.

**Q5: In modern cloud architectures (AWS/GCP/Azure), when should you use a DFS (HDFS/GFS) vs. an Object Store (S3/GCS)?**
> Modern cloud lakehouses (Databricks, Snowflake) overwhelmingly default to **Object Stores (S3/GCS)** for cold/warm analytical storage because they decouple compute from storage, offer elastic infinite capacity, and eliminate DataNode ops—trading away atomic directory `rename()` (S3 `rename` is `O(N)` copy+delete, solved via Iceberg/Delta Lake metadata catalogs) and low-latency append (`hsync`). You still build or run a **true DFS** underneath the cloud provider itself (S3/GCS/Azure Blob literally run on DFS engines like Colossus/Tectonic/Windows Azure Storage!), or in on-prem/bare-metal environments requiring **data-locality compute, sub-50ms WAL `hsync` appends, or atomic directory renames**.

**Q6: How do you handle a "gray failure" where a ChunkServer's disk is dying slowly (2-second I/O stalls) without failing Heartbeats?**
> Heartbeats run in memory and often stay green even while one spinning disk on the host is thrashing on bad sectors. Defend on both sides: (1) on the **Client**, enable **Hedged Reads** (if Replica 1 exceeds a 50ms latency threshold, fire a parallel read to Replica 2 and take whichever returns first) and pipeline-write timeouts that evict slow DataNodes; (2) on the **ChunkServer**, run an internal **Slow-Disk Detector** tracking rolling p99 disk I/O latency per mount—when a volume crosses the outlier threshold relative to peer disks, proactively fail that single volume out and report lost blocks to the Master for clean re-replication.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Separation** | **Control Plane** (Master RAM: Inodes + Ephemeral Chunk Map) strictly decoupled from **Data Plane** (Direct 128 MB client<->ChunkServer streaming). |
| **Chunk Size & Math** | **64–128 MB chunks** shrink metadata 32,768× vs. 4 KB pages; 100 PB = ~800M blocks (~270 GB Master RAM); 1 MB small files explode to 30 TB RAM. |
| **Metadata HA & Scale** | Active/Standby Master + **Quorum Journal Manager (QJM)** (`RPO = 0`, `RTO < 30s`, epoch fencing against split-brain) + **Federation / Colossus KV Sharding**. |
| **Write Pipeline** | **Decoupled Data Flow** (rack-aware TCP daisy chain, 1× client NIC egress) vs. **Control Flow** (60s **Primary Lease** serializing mutations across replicas). |
| **Consistency & Stale Data** | Linearizable metadata via QJM; **Chunk Version Numbers / Generation Stamps** fence partitioned/stale replicas on recovery; GFS `Record Append` = at-least-once. |
| **Durability & Cost** | **Hot Tier:** 3x Rack-Aware (`R1 local`, `R2+R3 remote rack` = 1 spine hop). **Cold Tier:** `RS(10,4)` / `LRC` Erasure Coding (**1.4x** overhead, 4-rack tolerance). |
| **Data Integrity & GC** | **Per-64 KB CRC32C** sidecar checksums + background **Block Scanner** (catches silent bit-rot) + **Lazy Trash GC** (non-blocking orphan cleanup). |
| **Cluster Stability** | **Safe Mode** + **Lease-Gated Block Reports** (stops restart storms), **Hedged Reads** (beats limping disks), **Priority Re-Replication** (`P0` 1-replica first). |
