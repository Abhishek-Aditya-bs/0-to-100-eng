[← Reading Docs Index](README.md) · Masterclass 03 · Late-2026 Edition

# Database Internals Masterclass: Storage Engines to Polyglot Selection

> **Every production database failure—VACUUM wraparound, InnoDB page splits, Redis `fork()` memory spikes, ClickHouse "too many parts", or Cassandra tombstone storms—comes straight from the data structures on disk.** Master B+Trees, LSM-Trees, WAL, MVCC, and the internals of PostgreSQL 18/19, MySQL 8.4/9.7, Redis 8/Valkey 9.2, ClickHouse 26.10, TimescaleDB Hypercore, and distributed engines in one cohesive reference.

## Table of Contents

- [Module 1: Storage Engine Core — B+Trees, LSM-Trees, WAL & MVCC](#module-1-storage-engine-core-btrees-lsm-trees-wal-mvcc)
- [Module 2: PostgreSQL Internals](#module-2-postgresql-internals)
- [Module 3: MySQL / InnoDB Internals](#module-3-mysql-innodb-internals)
- [Module 4: Redis & Valkey Internals](#module-4-redis-valkey-internals)
- [Module 5: ClickHouse & Columnar OLAP Internals](#module-5-clickhouse-columnar-olap-internals)
- [Module 6: TimescaleDB & Time-Series Internals](#module-6-timescaledb-time-series-internals)
- [Module 7: Distributed & Specialized Engines](#module-7-distributed-specialized-engines)
- [Module 8: Selection Matrix, Triage & 60-Second Cheat Sheet](#module-8-selection-matrix-triage-60-second-cheat-sheet)

---

# Module 1: Storage Engine Core — B+Trees, LSM-Trees, WAL & MVCC

A storage engine bridges a transactional key/range API and a block device that loses RAM on crash, enforces no multi-sector atomicity, and imposes a ~1,000× latency cliff between DRAM (~100 ns) and enterprise Non-Volatile Memory Express (NVMe) SSDs (~20–100 µs for a 4 KB random read or power-loss-protected `fsync`; 1–10 ms on consumer drives). Think of every OLTP (Online Transaction Processing) engine as an inward-facing Kafka: the Write-Ahead Log (WAL) is the durable commit log, the buffer pool is the page cache, and checkpoints are log-compaction deadlines.

## 1.1 Fixed-Size Slotted Pages & Table Organization

Block devices read/write in sectors (512 B–4 KB), so engines organize files into fixed-size **pages** (8 KiB in PostgreSQL, 16 KiB in InnoDB, 4 KiB blocks in RocksDB) for O(1) offset addressing (`page_no × page_size`) and uniform cache frames. Every page header embeds a **checksum** (CRC32 in InnoDB; 16-bit in PostgreSQL, enabled by default since PG 18) to detect silent bit rot before bad bytes poison backups.

To store variable-length rows while allowing intra-page compaction without invalidating external pointers, engines use a **slotted page**:

```text
+--------------------------------------------------+
| Page Header (LSN, free ptrs, checksum)     ~24 B |
+--------------------------------------------------+
| Slot Array: [s1][s2][s3]  --> grows down         |
|   each slot = (byte_offset, length)              |
|                 ... free space ...               |
| [tuple 3]  (gap)  [tuple 1] <-- grows up         |
+--------------------------------------------------+
```

External indexes reference a **Tuple Identifier (TID)** `(page, slot)`, never a raw byte offset. Compacting deleted holes rewrites only slot offsets. Oversized columns spill to overflow pages (PostgreSQL TOAST, InnoDB `DYNAMIC` 20 B pointers), which is why `SELECT *` over wide blobs triggers hidden random I/O.

Tables follow one of two layouts:
- **Heap file (PostgreSQL):** Unordered pages; inserts append anywhere via a Free Space Map (FSM); every index (including Primary Key) points to a physical TID.
- **Clustered / Index-Organized Table (InnoDB):** Rows live directly inside the Primary Key (PK) B+Tree leaves in key order; secondary indexes store the logical PK value instead of a physical pointer.

## 1.2 B+Trees vs. LSM-Trees & The RUM Conjecture

A **B+Tree** is a short, fat, page-shaped search tree: internal pages store only routing separator keys and child pointers, while leaves hold entries and form a linked sibling chain for range scans:

```text
                +---------------+
      root      |  100  :  500  |   routing only
                +--┬────┬────┬--+
            ┌──────┘    │    └──────┐
  internal [30:60]  [200:350]  [700:900]
            ↓  ↓      ↓   ↓      ↓   ↓
  leaves  [k→TID]──→[k→TID]──→[k→TID]──→ ...
          sibling pointers for O(scan) ranges
```

For an 8 KiB page with `BIGINT` keys (~40 B/entry with overhead), fanout `f ≈ 200` gives height `h = ⌈log_200(N)⌉`: 4 levels cover **~1.6 billion keys**. Because root and internal levels (~320 MB) stay pinned in RAM, any point lookup costs **~1 disk read**.

- **Splits & fill factor:** Random inserts oscillate between 50% and 100%, settling at `ln(2) ≈ 69.3%` utilization (~1.45× space overhead). Monotonic keys (`AUTO_INCREMENT`, timestamps) hit the rightmost leaf; engines use uneven rightmost splits (~90/10) to avoid leaving pages 50% full, trading space efficiency for **hot right-edge latch contention**.
- **Latching vs. locking:** *Locks* protect logical rows for a transaction's lifetime; *latches* protect physical page bytes for microseconds. PostgreSQL uses **Lehman–Yao B-link trees** (right-sibling pointers + high keys), letting readers chase concurrent splits holding one latch at a time without root-to-leaf latch coupling.
- **Composite indexes `(a, b, c)`:** Ordered by `a`, then `b`, then `c`. Usable for any leftmost equality prefix plus one trailing range predicate; skip scans (MySQL, PG 18) loosen this only when leading cardinality is low.

A **Log-Structured Merge-Tree (LSM-Tree)** inverts B+Tree random page writes into pure sequential appends (used by RocksDB inside Kafka Streams/Flink, CockroachDB Pebble, MyRocks, Cassandra/ScyllaDB, and ClickHouse's memtable-free MergeTree):

```text
WRITE put(k,v)                    READ get(k)
  |-> WAL append (crash safety)     1. MemTable (RAM)
  v                                 2. Imm. MemTable
MemTable (skiplist in RAM)          3. L0 SSTables (all!)
  | full                            4. L1..Ln (1 file/lvl)
  v                                 * Bloom filter skips
Imm. MemTable --flush--> L0 SSTable   ~99% absent files
  | background compaction (merge-sort)
  v
L1 (10x) -> L2 (100x) -> L3 (1000x) [non-overlapping]
```

Deletes cannot erase immutable **Sorted String Tables (SSTables)**; they append **tombstones** that shadow older keys until compaction reaches the bottom level ("deletes are writes"). **Bloom filters** make multi-level reads viable: at RocksDB's default 10 bits/key with optimal `k = (m÷n)×ln(2) ≈ 7` hashes, false positives stay `< 1%` (Bloom filters do not help range scans, which must merge iterators across levels).

Every storage structure navigates the **RUM Conjecture** — you cannot simultaneously minimize **Write Amplification (WA)** (`disk_written ÷ logical_written`), **Read Amplification (RA)** (`disk_read ÷ logical_read`), and **Space Amplification (SA)** (`disk_used ÷ live_data`):

| Structure | WA | RA | SA |
|---|---|---|---|
| B+Tree (in-place) | High (page rewrite) | ~1 leaf I/O | ~1.45× (69% fill) |
| LSM Leveled (RocksDB) | `≈ T×L` (10–30×) | `≈ L` (1/level) | `≈ 1 + 1/T` (~1.1×) |
| LSM Tiered (STCS) | `≈ L` (lowest) | `≈ T×L` (worst) | Up to ~2× |

Here `T ≈ 10` is the level size ratio and `L ≈ 4–7` is level count. When ingest outruns background merges, **compaction debt** piles up L0 files until the engine triggers **write stalls** — identical in shape to JVM Garbage Collection (GC) pauses. Immutability also yields a huge **compression dividend**: SSTables are written once, enabling LZ4 on hot upper levels and ZSTD on cold bottom levels (cutting MyRocks disk footprint ~50% vs. InnoDB), while columnar codecs push analytics compression past 10×.

## 1.3 Write-Ahead Logging (WAL) & ARIES Crash Recovery

A single `UPDATE` dirties heap, index, and metadata pages, and a 8–16 KiB page write on a 4 KiB-atomic disk can leave a **torn page**. Engines solve this via **WAL**: append a small **physiological** log record (physical to a page, logical slot within it, tagged with a monotonic **Log Sequence Number (LSN)** and per-transaction `prevLSN` back-pointer), `fsync` the log at commit, and flush dirty data pages lazily.

- **Two invariants:** (1) *WAL rule* — never flush a dirty page before its WAL records are durable; (2) *Commit rule* — never ack `COMMIT` before the commit record is durable. **Group commit** amortizes `fsync`: one 50 µs NVMe flush caps a lone writer at 20k commits/s, but batching 32 queued commits hits **640k commits/s**.
- **fsyncgate rule:** Because Linux can mark failed dirty pages clean after a background writeback error, modern engines treat any `fsync` failure as a fatal `PANIC` and recover from WAL rather than retrying.

Production engines choose **STEAL** (buffer pool may evict uncommitted dirty pages) + **NO-FORCE** (commit never waits for data-page flushes), requiring **ARIES** (Algorithms for Recovery and Isolation Exploiting Semantics) to recover both REDO and UNDO from a **fuzzy checkpoint** (recording Dirty Page Table `recLSN` + Active Transaction Table without stopping the world):

```text
WAL ---[CKPT]---[A]---[B]---[C]---[CRASH]
         |
1.ANALYZE|--------------------------> rebuild DPT + ATT
2.REDO   |--------------------------> from min(recLSN)
  "repeat history" (skip if pageLSN >= record LSN)
3.UNDO                 <------------| roll back losers
  walk prevLSN back, write CLRs (restart-safe undo)
```

*Worked trace:* `T1` dirties page `P2` at LSN 90 (before checkpoint at LSN 100 recording `P2@90`) and commits at LSN 120; `T2` dirties `P1` (110) and `P2` (130), then crashes before commit. Analysis marks `T1` winner, `T2` loser; Redo replays from LSN 90 (not 100!); Undo rolls back `T2` (130 → 110) with Compensation Log Records (CLRs).

Checkpoint interval directly sets your crash-recovery SLA (`recovery_time ≈ WAL_since_ckpt ÷ replay_rate`). Torn pages are defeated either by PostgreSQL's **Full-Page Writes** (logging the full 8 KiB image on a page's first post-checkpoint mutation) or InnoDB's **Doublewrite Buffer** (sequential scratch copy before random write) — both unnecessary on hardware guaranteeing 16 KiB atomic writes (e.g., AWS Nitro Torn Write Prevention).

## 1.4 Buffer Pool Management & Avoiding `mmap`

The buffer pool is an array of page frames with pin counts (pinned pages cannot be evicted), page latches, and dirty tracking. Why not `mmap` data files and let the OS manage RAM? (MongoDB retired MMAPv1 for WiredTiger for these exact reasons; only copy-on-write engines like LMDB sidestep them):
1. **Breaks the WAL rule:** The kernel flushes dirty pages under memory pressure before WAL is durable.
2. **Eviction blindness & hazards:** OS lacks query semantics, I/O errors raise uncatchable `SIGBUS`, and page-table evictions trigger cross-core TLB shootdowns.

Plain LRU fails on **scan pollution** (one full table scan evicts the hot working set). Engines counter with **Clock-sweep + private ring buffers** (PostgreSQL), **Midpoint Insertion LRU** probation (InnoDB), or frequency-admitted **W-TinyLFU** (Caffeine) / **LRU-K**. InnoDB uses `O_DIRECT` to bypass the OS page cache and claim 50–75% of RAM directly, while PostgreSQL cooperates with the OS cache (`shared_buffers ≈ 25%`) — see [OS Fundamentals Ch 10](../os-fundamentals/03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md) for page cache writeback, `O_DIRECT`, and NVMe queue mechanics. Under the **Five-Minute Rule**, hot data lives in RAM, warm on NVMe, and cold in object storage based on re-access break-even cost.

## 1.5 MVCC Designs, Secondary Index Tax & End-to-End `UPDATE`

**Multi-Version Concurrency Control (MVCC)** lets readers inspect a consistent snapshot without blocking writers. Engines split on where old row versions live:

| Dimension | Append-Heap (PostgreSQL) | In-Place + Undo (InnoDB) |
|---|---|---|
| `UPDATE` | New tuple + all idx (no HOT) | In-place + undo record |
| `ROLLBACK` | O(1) (mark aborted in clog) | Slow (apply undo backward) |
| Cleanup | `VACUUM` scans heap + idx | Purge trims undo logs |
| Failure mode | Table/index bloat | Undo bloat + long chains |

Secondary indexes amplify writes by `1 + N_idx`. Tracing `UPDATE accounts SET bal=900 WHERE id=7` reveals the exact fork between both engines:

```text
PostgreSQL (Heap + Append MVCC)
 1. PK B-tree -> TID (41,7) -> heap page 41 visibility chk
 2. Row lock -> write NEW tuple + stamp old xmax=my_xid
 3. If HOT (no idx col changed & fits page): 0 idx writes
    else: insert new TID into EVERY index on table
 4. WAL (+ full-page image if 1st post-ckpt) -> fsync
 5. Later: checkpointer flushes; VACUUM reclaims old tuple

MySQL / InnoDB (Clustered + Undo MVCC)
 1. Clustered PK B+tree straight to row (no heap hop)
 2. Exclusive record lock -> write old image to Undo page
 3. Overwrite row IN PLACE, stamp DB_TRX_ID + DB_ROLL_PTR
    (touch secondaries ONLY if their columns changed)
 4. Redo log + Binlog internal 2PC -> group-commit fsync
 5. Later: doublewrite + .ibd flush; purge trims undo
```

---

# Module 2: PostgreSQL Internals

PostgreSQL is an unordered heap of append-only row versions paired with a garbage collector (`VACUUM`). Nearly every 3 a.m. Postgres outage — connection exhaustion, bloat, replica lag, wraparound halt — falls directly out of that single architecture:

```text
          +------------+  fork() per client (:5432)
          | postmaster |
          +-----+------+
     ┌──────────┼──────────┐
     v          v          v
[backend 1] [backend 2] [backend N]  (1 OS proc / conn)
     └──────────┼──────────┘
                v
+----------------------------------------------------+
| shared_buffers (8 KiB pages) + WAL buf + lock tbl  |
+---------┬──────────────────────────────┬-----------+
          v dirty pages                  v WAL records
 [checkpointer / bgwriter]          [walwriter]
 [autovacuum workers]                    |
          v                              v
   data files (heap+idx)       pg_wal/ (16 MiB segs)
```

## 2.1 Process-Per-Connection & Mandatory Pooling

The `postmaster` forks one dedicated OS process ("backend") per client connection (still process-based in PG 19). Each backend consumes ~2 MB base RAM plus catalog caches and multiple `work_mem` allocations (default 4 MB per sort/hash node) — easily 5–20 MB per idle connection (`500 conns ≈ 5 GB` before a single query). Worse, every MVCC snapshot walks the process array sized by `max_connections`.

- **Production rule:** Keep active backends near CPU core count, cap `max_connections` in the low hundreds, and front Postgres with **PgBouncer**, **Odyssey**, or **Supavisor** in **transaction pooling mode** (a backend is leased per transaction, multiplexing thousands of Spring Boot/HikariCP connections onto dozens of backends).
- **Transaction-mode caveats:** Breaks session-scoped state (`SET` GUCs, temp tables, session advisory locks, `LISTEN/NOTIFY`). Protocol-level prepared statements (JDBC auto-prepare) now work cleanly across swaps via PgBouncer `max_prepared_statements` (≥ 1.21).

## 2.2 Heap Pages, Tuple Headers, TOAST & Sidecar Maps

Every 8 KiB heap page carries a 24 B header, 4 B line pointers (`ItemId`), and tuples carrying a **24-byte MVCC header**: `t_xmin` (4 B creator XID), `t_xmax` (4 B deleter/updater XID), `t_cid` (4 B), `t_ctid` (6 B pointer to newer version or self), and `infomask` flags.

- **Header tax math:** A skinny 24 B row `(id, bal, updated_at)` costs `24 + 24 + 4 (slot) = 52 B` → `8168 ÷ 52 ≈ 157 rows/page` (100%+ metadata overhead). Order widest-alignment columns (`bigint`, `timestamptz`) first to eliminate alignment padding.
- **Hint bits (reads that write!):** To avoid querying the `pg_xact` commit-status log on every row, the *first reader* caches committed/aborted status into the tuple's infomask, dirtying the page (and emitting WAL when checksums are on). Run `VACUUM (ANALYZE)` after bulk `COPY` loads to pay this once.
- **TOAST (The Oversized-Attribute Storage Technique):** Values > ~2 KiB are compressed (`lz4`/`pglz`) and sliced into ~2 KiB chunks in a hidden side table with an 18 B pointer (max ~1 GiB). Updating a row with a large `jsonb` rewrites TOAST chunks; split hot scalars from cold blobs.
- **FSM & Visibility Map (VM):** The FSM locates free space for inserts. The VM stores 2 bits/page: `all-visible` (lets **Index-Only Scans** skip heap fetches) and `all-frozen` (lets `VACUUM` skip clean pages). Unvacuumed tables silently degrade Index-Only Scans back to random heap I/O.

## 2.3 MVCC, Snapshots & Heap-Only Tuples (HOT)

An `UPDATE` is physically `DELETE` (stamp `t_xmax`) + `INSERT` (write new full tuple, link old `t_ctid → new`). `ROLLBACK` is O(1): flip 2 bits in `pg_xact` to aborted:

```text
-- XID 748 runs: UPDATE accounts SET bal=400 WHERE id=1;
Before: (0,1) xmin=612 xmax=0   bal=500  (live)
After:  (0,1) xmin=612 xmax=748 bal=500  ctid->(0,2)
        (0,2) xmin=748 xmax=0   bal=400  (new version)
```

Each snapshot captures `(xmin, xmax, xip[])`; a tuple is visible iff `t_xmin` committed before the snapshot and `t_xmax` is 0, aborted, or after it.

- **Isolation:** Read Committed takes a snapshot per statement; Repeatable Read takes one per transaction; **Serializable** adds **Serializable Snapshot Isolation (SSI)** — optimistic predicate-lock cycle detection that aborts anomalies with SQLSTATE `40001` without read locks.
- **Long-transaction poison:** One forgotten `idle in transaction` session pins the global oldest snapshot, blocking `VACUUM` across *every* table. Always enforce `idle_in_transaction_session_timeout`.

Because every index points to a physical `ctid`, a normal `UPDATE` must insert into **every index** on the table (the write amplification behind Uber's 2016 migration). **HOT (Heap-Only Tuples)** eliminates this when (1) **no indexed column changes** and (2) the new tuple **fits on the same 8 KiB page**:

```text
Index leaf --> LinePtr (7,2) [redirect -> slot 5]
Page 7: [t2 dead] --> [t3 dead] --> [t5 live]
        <--- in-page HOT chain; 0 index writes --->
```

Ordinary reads opportunistically prune dead HOT chains without waiting for `VACUUM`. Unlock HOT on write-heavy tables by setting per-table `fillfactor = 70..90` (leaving same-page headroom) and avoiding indexes on churning columns like `updated_at`.

## 2.4 VACUUM, Autovacuum & XID Wraparound

Plain `VACUUM` scans VM-dirty heap pages, removes dead TIDs from every index (PG 17 replaced the 1 GiB flat array with a radix-tree **TidStore**, cutting memory ~20× and eliminating multi-pass index scans), compacts pages in-place, updates FSM/VM, and **freezes** old XIDs. It reclaims *internal* reuse space without shrinking OS files. `VACUUM FULL` rewrites the table under an exclusive lock (production outage); use `pg_repack` or PG 19's core **`REPACK CONCURRENTLY`** for online compaction.

**Autovacuum trigger:** `dead_tuples > 50 + 0.2 × reltuples`. On a 1B-row table, defaults wait for **200M dead rows**! On large hot tables, override per-table:
- `autovacuum_vacuum_scale_factor = 0.01` (PG 18 also caps wait via `autovacuum_vacuum_max_threshold`, default 100M, plus eager freezing).
- Raise `autovacuum_vacuum_cost_limit = 1000+` and `autovacuum_max_workers = 5–10`; PG 19 adds **parallel autovacuum** across indexes.

**Transaction ID (XID) Wraparound:** XIDs are 32-bit modulo counters giving a **~2.1B transaction horizon** (`2^31`). If an unfrozen tuple laps 2B XIDs, its `xmin` appears in the future and committed data vanishes! `VACUUM` stamps tuples older than `vacuum_freeze_min_age` (50M) as permanently frozen:

| Table `age(relfrozenxid)` | Enforcement Action |
|---|---|
| > 200M (`freeze_max_age`) | Forced aggressive anti-wraparound vacuum |
| > 1.6B (`failsafe_age`) | Drops I/O throttling, skips index cleanup |
| ~40M runway left | Urgent warnings in server log |
| ~3M runway left | **Read-only halt** (refuses new XIDs) |

## 2.5 WAL, Full-Page Writes, Checkpoints & Replication

WAL streams into 16 MiB segments in `pg_wal/` addressed by 64-bit LSNs. `synchronous_commit` is tunable per transaction: `off` (async, lose ≤0.6 s acked tail, zero corruption), `on` (local fsync), or `remote_write`/`remote_apply` (quorum standby via `ANY 1 (a, b)`).

With `full_page_writes = on`, the first mutation to any page after a checkpoint logs the **entire 8 KiB page** (~8.2 KB vs. ~150 B delta). Frequent checkpoints trigger WAL storms and I/O stalls: raise `max_wal_size`, keep `checkpoint_completion_target = 0.9`, and enable `wal_compression = lz4`.

- **Physical streaming replication:** `walsender → walreceiver` replays WAL byte-for-byte. Replay is still mostly single-process (bulk backfills spike replica lag). Use **Patroni** (etcd) for automated HA failover. Enabling `hot_standby_feedback = on` prevents replica query cancellation (`conflict with recovery`), but lets a slow replica query pin primary `VACUUM` and bloat the primary!
- **Replication slots & Logical Decoding:** Slots act like durable Kafka offsets — except an abandoned slot pins `pg_wal/` until the primary's disk fills! Always configure `max_slot_wal_keep_size` and PG 18's `idle_replication_slot_timeout`. **Logical decoding** (`pgoutput`) parses WAL into row-level CDC streams for Debezium/Kafka (`REPLICA IDENTITY FULL` or key required); PG 17 added **failover slots** so CDC survives primary failover.

## 2.6 Index Zoo, Planner, Partitioning & PG 18–19 Era

| Index | Mechanism | Best For / Caveat |
|---|---|---|
| **B-Tree** | B-link ordered tree | 95% of queries; PG 13 dedup, PG 18 **skip scan** |
| **GIN** | Inverted term→TIDs | `jsonb`, FTS, arrays; 4 MB pending-list write spikes |
| **GiST** | Balanced search frame | PostGIS geometry, ranges, booking exclusion, kNN |
| **BRIN** | Min/max per 128 pages | Append-only timestamps (1000× smaller; fails unsorted) |

Hash indexes (equality-only, WAL-safe) rarely beat deduplicated B-Trees; **pgvector** adds HNSW/IVFFlat vector indexes (v0.8 iterative scans fix filtered vector queries).

The **cost-based planner** uses `ANALYZE` MCVs, histograms, and heap correlation — drop `random_page_cost` from 4.0 to `~1.1` on NVMe. Because columns are assumed independent, `status='shipped' AND region='EU'` can badly misestimate rows and pick a nested loop over a hash join; fix with `CREATE STATISTICS s (dependencies, mcv) ON status, region FROM orders`. Declarative **partitioning** (`RANGE`/`LIST`/`HASH`) gives O(1) retention (`DROP`/`DETACH CONCURRENTLY`) and isolated per-partition vacuums, though unique keys must include the partition key.

**PG 18 (Sep 2025) & PG 19 (Nov 2026) highlights:**
- **PG 18:** Native **Async I/O** (`io_uring` or I/O worker pool for seq/bitmap scans & vacuum), **B-Tree skip scans**, native time-ordered **`uuidv7()`**, **virtual generated columns**, data checksums on by default, optimizer stats surviving `pg_upgrade`.
- **PG 19:** **`REPACK CONCURRENTLY`** online bloat removal, **parallel autovacuum**, **SQL/PGQ** property graph queries, sequence replication + `WAIT FOR` LSN read-your-writes, `MERGE/SPLIT PARTITIONS`, `pg_plan_advice`, and LLVM JIT flipped off by default.
- **OrioleDB (tableam future):** Pluggable table access method replacing heap+VACUUM with an InnoDB-style index-organized B+Tree, undo log, and 64-bit XIDs (no wraparound).

```sql
-- Check bloat, HOT ratio, and XID wraparound age
SELECT relname, n_dead_tup, n_tup_hot_upd,
       age(relfrozenxid) AS xid_age
FROM pg_stat_user_tables JOIN pg_class ON relid = oid
ORDER BY xid_age DESC LIMIT 10;

-- Inspect true cache hits, heap fetches & buffer I/O
EXPLAIN (ANALYZE, BUFFERS)
SELECT id FROM orders WHERE status = 'pending';
```

---

# Module 3: MySQL / InnoDB Internals

MySQL splits cleanly into a **Server Layer** (SQL parser, optimizer, **Binary Log / binlog**, replication) and a pluggable storage engine via the Handler API — effectively always **InnoDB** (though Meta runs LSM-based MyRocks underneath). InnoDB makes the mirror-image architectural bet to PostgreSQL: a **clustered B+Tree** backed by **two logs** (redo + undo) plus the server's binlog.

## 3.1 Clustered Primary Index & Secondary Double Lookup

In InnoDB there is no separate heap file: the table **is** a 16 KiB-page B+Tree keyed on the Primary Key (PK), with full rows stored in the leaves. Inside each page, records sit in insertion order linked by key-order pointers, searched via binary search over a sparse **page directory** (every 4–8 records). With 8 B `BIGINT` PKs and ~140 B rows, internal fanout `f ≈ 600` and ~100 rows/leaf give height 3 = **36M rows** and height 4 = **21.6B rows** (~1–2 disk reads with upper levels cached).

- **PK choice is physical layout:** Sequential keys (`AUTO_INCREMENT` `BIGINT` or time-ordered **`UUIDv7` as `BINARY(16)`**) append to the rightmost leaf (~15/16 full, tiny hot working set). Random **`UUIDv4`** inserts scatter across every leaf, causing constant cache misses, ~50% page splits, and ~1.5× table bloat. Omitting a PK forces a hidden 6 B `row_id` from a *global* mutex-contended counter (always define an explicit PK).
- **Secondary index double lookup:** Every secondary index leaf stores `(indexed_cols, PK_value)` — never a physical page address:

```text
SELECT * FROM users WHERE email = 'a@x.com';

  Secondary Index (email)      Clustered Index (PK=id)
  [root -> internal -> leaf]   [root -> internal -> leaf]
  leaf: 'a@x.com' -> id=42 --> leaf: id=42 -> FULL ROW
     (Walk 1: ~3 pages)           (Walk 2: ~3 pages)
```

Moving a row during a clustered page split touches zero secondary indexes, and updating a non-indexed column modifies **one** row in place. The taxes: (1) non-covering secondary lookups do **two** B+Tree walks (`EXPLAIN` showing `Using index` confirms a covering single walk); (2) a fat PK (36 B UUID string) is duplicated inside every leaf of every secondary index.

## 3.2 Buffer Pool, Change Buffer & Doublewrite Buffer

InnoDB caches 16 KiB data, index, and undo pages in a dedicated **Buffer Pool** (sized to 50–75% of RAM on dedicated nodes, bypassing OS page cache via `innodb_flush_method=O_DIRECT` — default since MySQL 8.4). Monitor hit rate `1 − Innodb_buffer_pool_reads ÷ read_requests` (target ≥ 0.99; dropping from 99.9% to 99% multiplies average page latency ~10×).

To stop `mysqldump` or full scans from evicting hot OLTP pages, InnoDB uses **Midpoint Insertion LRU**:

```text
  young sublist (~5/8)        old sublist (~3/8)
 [ hot working set       |  newly read pages     ]
 MRU <-- promote if re-touched > 1000ms     evict -->
                         ^
             new reads enter HERE (midpoint)
```

Scan pages are read across rows within milliseconds and never re-touched after `innodb_old_blocks_time` (1000 ms), so they age out of the old sublist untouched. Shutdown dumps hot page IDs for instant restart warmup.

- **Change Buffer (obsoleted by NVMe):** Historically buffered writes to uncached non-unique secondary index pages in a system B+Tree for lazy merge, avoiding random HDD reads. **MySQL 8.4 flipped `innodb_change_buffering` to `none` by default** because NVMe random reads cost microseconds while change-buffer recovery added complexity and corruption bugs.
- **Adaptive Hash Index (AHI):** Automatically builds an in-memory L1 hash map over frequently probed B+Tree pages; disable (`OFF`) if high concurrency causes AHI latch contention.
- **Doublewrite Buffer:** Prevents 16 KiB torn pages on 4 KiB-atomic storage by writing batched dirty pages sequentially to `.dwr` files (`fsync`) *before* writing them to their final `.ibd` locations. On crash, any checksum-mismatched `.ibd` page is restored from `.dwr` before redo replay. Disable only on storage guaranteeing 16 KiB atomic writes.

## 3.3 Redo Log, Undo Log, MVCC Read Views & Purge

**Redo replays the future; Undo rewinds the past.** Updates execute inside atomic **mini-transactions (`mtr`)**: InnoDB writes the row's before-image into an **undo page** (which is itself redo-logged!), overwrites the clustered row in place, stamps hidden columns `DB_TRX_ID` (48-bit → 2.8×10¹⁴ IDs, **no XID wraparound**) and `DB_ROLL_PTR` pointing to the undo record, and appends redo to `#ib_redo`.

The redo log is a fixed circular ring (`innodb_redo_log_capacity`, production 8–32 GB):

```text
  +---------+-----------------------+-----------+
  |  free   |    checkpoint_age     |   free    |
  +---------+-----------------------+-----------+
            ^ checkpoint_LSN        ^ LSN_head
```

Fuzzy checkpointing + adaptive flushing advance the checkpoint LSN continuously (`innodb_io_capacity` jumped from 200 to `10,000` in 8.4). If `checkpoint_age` hits ring capacity, InnoDB forces synchronous flushing and **stalls all user writes**.

**MVCC Read Views** consist of 4 values `(active_set, min_active, next_id, creator)`: a version with `trx_id = T` is visible if `T == creator`, `T < min_active`, or `(T < next_id AND T ∉ active_set)`; otherwise walk `DB_ROLL_PTR` backward through the undo chain until a visible version is reconstructed:

```text
Clustered Leaf (newest)       Undo Tablespace
+---------------------+       +----------------------+
| id=42  bal=900      |------>| bal=1000  trx_id=99  |
| trx=104  roll_ptr   |       | roll_ptr -> older... |
+---------------------+       +----------------------+
```

**Repeatable Read (RR, default)** builds one Read View per transaction; **Read Committed (RC)** builds a fresh Read View per statement.

- **Purge & History List Length:** InnoDB needs no `VACUUM`, but background **purge threads** cannot remove undo records or finalize delete-marked rows newer than the oldest open Read View. One forgotten transaction pins `min_active`, causing **History List Length** and undo tablespaces to balloon while slowing every reader's version-chain walks. Once freed, InnoDB automatically truncates oversized undo tablespaces across ≥2 rotating files (`innodb_undo_log_truncate=ON`).

## 3.4 Locks, Gap-Lock Deadlocks & `SKIP LOCKED`

Writes and locking reads (`FOR UPDATE`/`FOR SHARE`) attach locks strictly to **index records** — an unindexed `UPDATE` scans the clustered index and X-locks **every row in the table**.

| Lock Type | Scope | Purpose |
|---|---|---|
| Record (S/X) | Single index record | Serialize concurrent row writes |
| Gap | Open range `(a, b)` | Block inserts into range (RR only) |
| Next-Key | Record + prior gap | Default RR scan lock; kills phantoms |
| Insert Intention | Point inside a gap | Conflicts with Gap, not other inserts |

Because Gap locks are **mutually compatible**, check-then-insert under RR triggers the classic **Gap-Lock Deadlock**:

```text
Index keys: ... 5, 10 ...
T1: SELECT * WHERE k=7 FOR UPDATE -> Gap lock (5,10)
T2: SELECT * WHERE k=8 FOR UPDATE -> Gap lock (5,10) [OK!]
T1: INSERT (k=7) -> needs Insert Intention -> waits on T2
T2: INSERT (k=8) -> needs Insert Intention -> DEADLOCK!
```

Deadlock detector instantly rolls back one victim. Mitigate by switching to **RC** (drops gap locks), using `INSERT ... ON DUPLICATE KEY UPDATE`, retrying idempotently, and using `SELECT ... FOR UPDATE SKIP LOCKED` for lock-free parallel SQL job queues. Watch out for **Metadata Lock (MDL) pileups**: an `ALTER TABLE` waiting on one slow `SELECT` queues every subsequent `SELECT` behind it.

## 3.5 Internal 2PC (Redo ↔ Binlog), Replication, Vitess & LTS

MySQL maintains two durable logs — InnoDB's physical **redo log** and the server's logical **`ROW`-format binlog** (used for replication and Debezium CDC; enable `binlog_transaction_compression=ON` zstd). Keeping both atomic requires **Internal Two-Phase Commit (XA)**:

```text
1. InnoDB PREPARE : flush + fsync redo (marked PREPARED)
2. Binlog Write   : write ROW event + fsync <-- COMMIT PT!
3. InnoDB COMMIT  : mark committed (lazy redo flush)
* Crash: XID in binlog -> roll forward; absent -> rollback
```

"Dual-1" durability (`innodb_flush_log_at_trx_commit=1` + `sync_binlog=1`) stays fast via **3-stage Binlog Group Commit** (flush → sync → commit): one 0.5 ms NVMe fsync (2k/s serial) covering 20 queued transactions sustains **40k commits/s**, while hashing touched keys into **write-set dependencies** so replicas apply non-conflicting transactions in parallel. (Warning: one giant 10M-row `UPDATE` still single-files replica apply — chunk batches to 5–10k rows.)

- **Replication modes (`SOURCE`/`REPLICA` syntax, GTID `uuid:seq`):** *Async* (default, loses unshipped tail on crash); *Semi-Sync `AFTER_SYNC`* (waits for ≥1 replica receipt ACK, silently degrades to async on timeout); *Group Replication / InnoDB Cluster* (3–9 nodes over **XCom Paxos**, total-order write-set **certification**, requires PK, automatic fencing & failover). Use `WAIT_FOR_EXECUTED_GTID_SET` for read-your-writes off replicas, and `CLONE` or **Percona XtraBackup** for hot physical provisioning.
- **Vitess horizontal sharding:** Stateless `VTGate` routes SQL via pluggable **vindexes** (`xxhash`, lookup tables) to `VTTablet` + stock InnoDB shards; **VReplication** enables zero-downtime online `Reshard` with reverse rollback streams:

```text
  App (MySQL wire) -> VTGate (router/planner + etcd map)
                         |                  |
                         v                  v
              [VTTablet + mysqld]  [VTTablet + mysqld]
                 shard -80            shard 80-
```

- **MySQL 8.4 LTS & 9.7 LTS (2026):** MySQL 8.0 is EOL. Both LTS lines default to `caching_sha2_password` (`mysql_native_password` removed in 9.0), `SOURCE`/`REPLICA` commands, and NVMe-era InnoDB defaults; 9.x adds native **`VECTOR`** columns, Enterprise **JavaScript stored programs**, and auto-tuned redo writer threads.

```sql
-- History list length, buffer hit rate & latest deadlock
SHOW ENGINE INNODB STATUS\G
SELECT * FROM performance_schema.data_locks;
SELECT trx_id, trx_started, trx_rows_locked
FROM information_schema.innodb_trx ORDER BY trx_started;
```

---

# Module 4: Redis & Valkey Internals

Redis and Valkey invert the disk-database stack: keep the entire dataset in RAM, give **one thread** exclusive ownership of the keyspace, delete locks/latches/buffer pools entirely, and spend the saved complexity on cache-line-packed data structures so latency (~100–500 µs) is dominated by network RTT rather than server CPU.

## 4.1 Single-Threaded Event Loop, I/O Threads & Atomicity

The core `ae` event loop multiplexes thousands of sockets via Linux `epoll` / BSD `kqueue`:

```text
epoll_wait() -> ready sockets
  -> I/O Threads (N): read() + parse RESP in parallel
  -> Event Loop  (1): execute cmds lock-free & atomic
  -> I/O Threads (N): write() replies in parallel -> loop
```

Saying "Redis is single-threaded" is incomplete: **command execution** is single-threaded (zero locks, flat P99, natural atomicity like a single Kafka partition), while **I/O** (`io-threads`; Redis 8's reworked model adds up to +112% throughput at 8 threads) and **housekeeping** (AOF `fsync`, `UNLINK` lazy free, vector search) run on background threads.

- **Pipelining math:** At 0.5 ms same-AZ RTT + 5 µs server work, 100k sequential commands take **50.5 s**; pipelining in batches of 100 drops wall time to **1.0 s** (50× speedup).
- **Head-of-line blocking:** One O(N) command (`KEYS *`, `SMEMBERS` on 10M items, huge `DEL`, slow Lua) freezes *every* client. Always ban `KEYS` via ACLs; use cursor-based `SCAN`, non-blocking `UNLINK`/`lazyfree`, `SLOWLOG GET`, `redis-cli --bigkeys`, and `HOTKEYS`.
- **Atomicity toolkit:** `MULTI`/`EXEC` is an **interleaving-free batch with NO rollback** (a mid-batch runtime error does not undo prior commands); `WATCH` + `MULTI` provides optimistic compare-and-swap (aborts `EXEC` if watched key mutated); **Lua (`EVALSHA`) / Functions** run atomically in one RTT (keep scripts O(small)).

## 4.2 Internal Encodings, Progressive Rehashing & Fragmentation

Every value starts with a 16-byte `redisObject` (`type`, `encoding`, 24-bit `lru`, `refcount`, `ptr`). Keys auto-upgrade one-way from compact contiguous layouts to pointer-rich structures once thresholds trip (`OBJECT ENCODING key`):

| Type | Compact Encoding (Caps) | Large Encoding |
|---|---|---|
| String | `int` / `embstr` (≤ 44 B) | `raw` SDS |
| List | `listpack` | `quicklist` (of listpacks) |
| Hash | `listpack` (≤128, ≤64 B) | `hashtable` (compact in 8.10) |
| Set | `intset` (≤512 ints) / `listpack` | `hashtable` |
| ZSET | `listpack` (≤128, ≤64 B) | `skiplist` + `hashtable` |

- **SDS & `embstr` 44 B trick:** Simple Dynamic Strings prepend `(len, alloc, flags)` before the buffer for O(1) `strlen` and binary safety. Strings ≤ 44 B pack `16 B robj + 3 B SDS hdr + 44 B data + 1 B NUL = 64 B` into a single jemalloc size-class bin (1 allocation, 1 cache line pair).
- **`listpack` & `intset`:** `listpack` stores each element's own `backlen`, killing legacy `ziplist`'s O(N²) cascade-update bug/CVEs. `intset` stores sorted 16/32/64-bit ints (binary search, O(N) insert).
- **ZSET = Skiplist + Hash Table:** Hash table gives O(1) `ZSCORE`; probabilistic **skiplist** (`p = 0.25`, max 32 levels) gives O(log N) range/rank with only `1 ÷ (1 − 0.25) = 1.33` forward pointers/node (vs. ≥3 in balanced trees) and effortless level-1 range walks.
- **Memory economics:** A 100-field hash (10 B k/v) takes **~2.4 KB** as `listpack` vs. **~7.4 KB** as a classic `dict` (~3×); 1M small ints take **2 MB** as `intset` vs. **56 MB** as a `hashtable` (**28×**).
- **Progressive incremental rehashing:** The keyspace `dict` uses SipHash (stopping hash-flood DoS). To resize without stalling the event loop, it allocates `ht[1]` alongside `ht[0]`, migrating 1 bucket per command + 1 ms/cron tick; lookups probe both tables until `ht[0]` empties.
- **Fragmentation:** Watch `mem_fragmentation_ratio = RSS ÷ used_memory`. Healthy is `1.0–1.5`; `> 1.5` indicates jemalloc bin fragmentation (enable throttled `activedefrag yes`); **`< 1.0` means OS swapping** (critical latency emergency!). Remember `maxmemory` caps `used_memory`, not RSS.

## 4.3 Expiration & Approximated Eviction

TTLs live in a separate dict and expire two ways: (1) **Lazy** (checked and deleted on read); (2) **Active** (~10 Hz `hz` cron samples 20 TTL keys, deletes expired ones, and repeats immediately while >25% were expired, capped at 25% CPU). Always **jitter TTLs** (`+0–10%`) to avoid synchronized expiry stalls. Replicas hide expired keys on reads but never expire them autonomously — the master propagates `DEL`/`UNLINK`.

At `maxmemory`, writes trigger eviction (`noeviction` errors; `allkeys-*` vs. `volatile-*` with `lru`/`lfu`/`lrm`/`random`/`ttl`):
- **Approximated LRU:** Avoids a global doubly linked list by sampling `maxmemory-samples` (default 5) keys into a 16-slot candidate pool using the 24-bit clock in `redisObject`.
- **Approximated LFU (Morris Counter):** Splits the 24-bit field into a 16-bit minute decay timestamp + an **8-bit logarithmic counter** (0–255, starts at 5). Increment probability is `p = 1 ÷ ((c − 5) × lfu_log_factor + 1)` — at default factor 10, climbing `5 → 6` takes ~1 hit, `50 → 51` takes ~451 hits, and saturating `5 → 255` takes **~311,500 hits**, making `allkeys-lfu` scan-resistant for pure caches.

## 4.4 Persistence: RDB `fork()` COW vs. AOF

```text
RDB BGSAVE (traditional fork)     AOF (command log)
main --fork()--> child serializes write cmd -> AOF buf
  | (page-table   frozen COW view   |
  |  copy stall)  -> dump.rdb       v (bg thread)
  | serves traffic; dirty pages   appendfsync:
  | trigger COW 4KB page copies     always   (slowest)
  | (up to 2x RAM spike!)           everysec (<=1-2s loss)
  v                                 no       (OS ~30s)
```

- **RDB `fork()` cost:** Copying Linux page tables (`~0.2%` of heap → ~100 MB on a 50 GB instance) stalls the main event loop (`latest_fork_usec`), and writes during snapshot duplicate 4 KB pages via Copy-on-Write (COW) up to **2× RAM** — size classic Redis instances to ≤ 50–60% of host RAM. See [OS Fundamentals Ch 05](../os-fundamentals/02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md) for Linux `fork()`, page-table copy, and COW fault mechanics.
- **Multi-Part AOF:** Modern AOF splits into a compact RDB base preamble plus incremental RESP files, eliminating the pre-7.0 rewrite memory buffer spike. Still, **never treat vanilla Redis as a durable system of record**: async replication loses acknowledged writes on failover regardless of `appendfsync always`.

## 4.5 Replication, Sentinel, Cluster & Messaging

Replicas connect via `PSYNC <replid> <offset>`. If the offset remains inside the master's ring buffer (`repl-backlog-size ≥ write_Bps × outage_sec`, e.g., `20 MB/s × 60 s = 1.2 GB`), it does a fast **partial resync**; otherwise it triggers a full RDB resync (modern **dual-channel / two-stream replication** ships the RDB and live write stream in parallel to shrink primary buffering). `WAIT`/`WAITAOF` reduces loss windows but is **not** consensus.

- **Sentinel (unsharded HA):** ≥3 odd watchdog processes promote a master from `SDOWN` → quorum `ODOWN`, elect a Sentinel leader, promote the highest-offset replica, and notify smart clients (`+switch-master`). Split-brain writes to an isolated old master are dropped when it rejoins.
- **Cluster (sharded HA):** Splits keyspace into **16,384 hash slots** (`CRC16(key) mod 16384`; 2 KB gossip bitmap targeting ≤ ~1,000 masters). Use `{hash_tags}` (`user:{42}:cart`) to co-locate keys for multi-key ops:

```text
key "user:{42}:cart" -> CRC16("42") % 16384 -> slot 8000
  Master A (0-5460) | Master B (5461-10922) | Master C
  Wrong node?     <- MOVED 8000 host:6379 (update map)
  Mid-migration?  <- ASK   8000 host:6379 (1-shot ASKING)
```

Smart clients cache the slot map (atomic slot migration shipped in Valkey 9.0 / Redis 8.4). Gossip marks a master `FAIL` on majority agreement; minority partitions halt writes, though brief partition windows still carry async split-brain loss.
- **Messaging & Near-Caching:** **Pub/Sub** (and Keyspace Notifications) are inline O(subscribers) fire-and-forget — slow subscribers get disconnected; use sharded `SPUBLISH` in Cluster. **Streams** store entries in a `rax` radix tree of delta-compressed listpacks with consumer groups, Pending Entries List (`PEL`), `XCLAIM`, and idempotent `XADD IDMP` — ideal for low-latency RAM-bounded queues, not Kafka's disk-backed system of record. **Client-Side Caching** (`RESP3` + `CLIENT TRACKING` / `BCAST`) pushes server invalidations to JVM Caffeine near-caches.

## 4.6 Redis 8 vs. Valkey 9.2 (2026 Divergence)

Following Redis's 2024 license shift (RSALv2/SSPLv1), the Linux Foundation forked **Valkey** (BSD-3, backed by AWS/GCP/Oracle). Both remain wire-compatible on core RESP commands while diverging sharply on internals:

| Dimension | Redis 8 (2025–2026) | Valkey 8.0 → 9.2 (2026) |
|---|---|---|
| License | **AGPLv3** (+ RSAL/SSPL) | **BSD-3** (Linux Foundation) |
| Snapshots | `fork()` + COW RDB/AOF | **9.2 forkless snapshots/sync** |
| Memory | Compact hashes, shrink | Open-addr dict, **B+tree ZSET** |
| Extras | Stack in core + **Vector Sets** | LZ4/Zstd RDB, Path Hash, hot-key |

- **Redis 8 highlights:** Returned to OSI-approved **AGPLv3** ("Redis Open Source"), folded Stack modules (JSON, Search/Query Engine, TimeSeries, Bloom/CMS/t-digest) into core, and added native **Vector Sets** (`VADD`/`VSIM`, HNSW with int8/binary quantization running search on background threads) plus `HOTKEYS` and compact hashes.
- **Valkey 9.2 highlights:** **Forkless snapshots & full syncs** eliminate the decades-old `fork()` stall and 2× COW memory spike; **B+tree sorted sets** cut ZSET memory by **~43%**; per-slot open-addressing dictionaries + **Path Hash** slash key overhead; plus native **LZ4/Zstd RDB compression** and built-in **hot-key detection**. Pick Redis 8 when you want the all-in-one query/vector platform; pick Valkey 9.2 for BSD governance, cheaper AWS/GCP managed tiers, or forkless high-density memory workloads.

```bash
# Live Redis / Valkey health & memory triage
redis-cli INFO memory | grep -E "used_memory:|ratio"
redis-cli INFO stats  | grep latest_fork_usec
redis-cli OBJECT ENCODING user:42
redis-cli SLOWLOG GET 5
```

---

# Module 5: ClickHouse & Columnar OLAP Internals

Online Analytical Processing (OLAP) queries scan few columns across billions of rows, whereas Online Transaction Processing (OLTP) fetches full rows for a few keys. ClickHouse commits 100% to OLAP: every column is stored in its own sorted, immutable file, indexed by a tiny in-RAM sparse table of contents, and executed in tight vectorized loops.

## 5.1 Why Row Stores Collapse on Analytics

Take a Stripe-scale payments table with 500M rows and 40 columns (~200 B/row ≈ 100 GB of heap pages). Aggregating `amount` (8 B), `ts` (8 B), and `category` (2 B) needs only 18 B/row (9 GB raw).

A row store drags all 100 GB through disk, OS page cache, and CPU cache lines (see [OS Fundamentals Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)), paying an 11× I/O tax plus 23 B/row of Multi-Version Concurrency Control (MVCC) headers and poor compression because adjacent bytes come from unrelated columns. Storing each column independently drops reads to 9 GB raw and **~0.9 GB after 10× columnar compression** — a ~100× I/O reduction before a single addition executes.

## 5.2 MergeTree Anatomy, Granules, Marks & Sparse Index

`MergeTree` is ClickHouse's core storage engine. Every `INSERT` sorts incoming rows by `ORDER BY`, compresses each column into independent 64 KiB–1 MiB blocks, and writes an immutable directory called a **part** (e.g., `202612_1_5_2` = partition `202612`, blocks 1–5, merge level 2). Parts under ~10 MiB use **compact** format (one interleaved `data.bin`); larger parts flip to **wide** format (separate `.bin` data and `.mrk3`/`.cmrk3` mark files per column).

```text
Part dir: orders/202612_1_5_2/  (immutable, sorted)
  columns.txt   count.txt (O(1) count)   primary.idx
  amount.bin + amount.mrk3   ts.bin + ts.mrk3 ...

Granules (index_granularity = 8,192 rows, ~10 MiB cap):
  G0: 0..8191        G1: 8192..16383    G2: 16384..
 +------------------+------------------+-------------+
 | merch 1..17      | merch 17..42     | merch 42..  |
 +------------------+------------------+-------------+
   ^                  ^                  ^
 primary.idx (RAM): (1,t0)    (17,t1)    (42,t2)

Lookup: WHERE merchant_id = 42
  1. Binary search primary.idx -> granules G1..G2
  2. Read amount.mrk3[G1]: (blk_off=91400, in_blk=3072)
  3. Decompress ONE block in amount.bin, read 8,192 vals
```

- **Worked math:** 8,192,000 rows ÷ 8,192 = **1,000 granules**. For `ORDER BY (merchant_id UInt64, ts DateTime)`, `primary.idx` takes `1,000 × 12 B = 12 KB` in RAM (vs hundreds of MB for a B-tree). Filtering `merchant_id = 4242` reads ~2 granules (16,384 rows): `2 × 8,192 × 16 B ≈ 262 KB` decompressed vs 131 MB full scan (~500× less I/O).
- **Schema rule:** `PARTITION BY` (month/day, never high-cardinality `user_id`) controls Time To Live (TTL) drops and coarse pruning; **`ORDER BY` is the real index**. Because `primary.idx` prunes leftmost prefixes only, put low-cardinality equality columns first and range columns (`ts`) last — changing `ORDER BY` later requires rewriting the table.
- **Layered pruning stack:** (1) Partition `minmax` skips whole parts → (2) `primary.idx` prunes granules → (3) **Skip indexes** (`minmax`, `set(N)`, `bloom_filter`, `ngrambf_v1`, text/vector) exclude blocks of N granules → (4) **`PREWHERE`** reads cheap filter columns first to build a row mask, fetching fat columns only for surviving rows (cached via the query condition cache).

## 5.3 Background Merges, Codecs & Vectorized SIMD Execution

Unlike a classic Log-Structured Merge-tree (LSM), default `MergeTree` has **no memtable or Write-Ahead Log (WAL)**: every insert immediately writes a sorted part to disk, delegating durability to replication (`fsync_after_insert` is off by default). Background threads continuously k-way merge adjacent parts (size-tiered up to ~150 GB).

- **Why single-row inserts kill ClickHouse:** 1,000 1-row inserts/sec create 1,000 parts/sec. The merge scheduler falls behind, inserts delay at ~1,000 active parts/partition, and fail with **`TOO_MANY_PARTS`** at ~3,000. Fix: batch 10k–100k rows per insert (e.g., Kafka consumers) or enable server-side **`async_insert = 1`**.

| Codec / Wrapper | Target Data | Mechanism & Gain |
|---|---|---|
| `DoubleDelta` | Regular timestamps | Delta-of-deltas ≈ 0 → ~1–2 bits/val |
| `Delta` / `T64` | Monotonic / small ints | Differences or shared high-bit strip |
| `Gorilla` / `FPC` | Drifting floats | XOR with previous value |
| `LowCardinality` | ≤10k distinct strings | Dict-encodes to int keys for GROUP BY |

- **Worked `DoubleDelta` math:** 60 s pings `0, 60, 120, 180, 241, 300` → deltas `60, 60, 60, 61, 59` → delta-of-deltas `0, 0, 1, −2`. Each zero DoD costs **1 bit**, shrinking regular timestamps 20–30× *before* chaining `LZ4` (fast) or `ZSTD` (tight).
- **Vectorized execution:** Operators loop over contiguous ~65,409-row blocks (`max_block_size`) instead of row-by-row iterators, saturating CPU Single Instruction, Multiple Data (SIMD) units plus LLVM Just-In-Time (JIT) compilation at 1B+ rows/sec/node. **Lazy materialization** sorts and applies `LIMIT` on ordering columns first, fetching fat `SELECT` columns only for winners (benchmark: 150M-row Top-3 dropped from 219 s / 71 GB to 0.139 s / 1.81 GB — **1,576×**).

## 5.4 Materialized Views, Merge Engines & Replication

A ClickHouse **Materialized View (MV)** is an **insert-time trigger** running strictly over each newly inserted block — never over table history. Because naive averages of block averages are wrong (`avg(20, 50) = 35 ≠ true avg 32` across `[10,20,30]` and `[40,60]`), MVs write mergeable binary states (`avgState`, `uniqState`) into `AggregatingMergeTree` and query via `avgMerge`.

```text
  INSERT block into events (raw MergeTree)
       |
       +--> MV runs avgState(amount) on THIS BLOCK ONLY
               |
               v
       daily_stats (AggregatingMergeTree)
         [merges partial (sum, count) states in bg]
               |
               v
       SELECT day, avgMerge(st) FROM daily_stats
```

| MergeTree Variant | Merge-Time Collision Rule | Operational Caveat |
|---|---|---|
| `ReplacingMergeTree` | Keeps latest / max version | Eventual; query with `FINAL` / `argMax` |
| `AggregatingMergeTree` | Folds `-State` blobs | Powers chained MVs (raw → min → hr) |
| `SummingMergeTree` | Sums numeric columns | Lighter than `-State` for additive sums |
| `CollapsingMergeTree` | Cancels `+1`/`−1` pairs | Needs order (`Versioned` for CDC) |

- **`ReplicatedMergeTree` + Keeper:** ClickHouse Keeper (C++ Raft replacement for Apache ZooKeeper) stores a per-table part log (`GET_PART`, `MERGE_PARTS`) and recent insert block hashes (idempotent retries). Replicas fetch newly inserted parts over HTTP and run deterministic merges locally — multi-leader writes with tunable `insert_quorum`. In ClickHouse Cloud, **`SharedMergeTree`** keeps one copy of parts in S3 behind stateless compute caches.

```text
Keeper (Raft quorum): /tables/{uuid}/{shard}/
  log/ (GET_PART, MERGE_PARTS)   blocks/ (dedup hashes)
    1. Client INSERT -> r1 writes local part
    2. r1 appends GET_PART to Keeper log
    3. r2 fetches part bytes from r1 over HTTP
    4. Merges run deterministically on each replica

Distributed Query (shuffle-less scatter-gather):
  Initiator -> [Shard 1]  [Shard 2]  [Shard 3]
  Partial:     {BLR:3}    {BLR:2}    {SFO:5}   (-State)
  Initiator merges states -> {BLR:5, SFO:5} (0 row move)
```

- **Distributed joins:** Because ClickHouse avoids network shuffles, distributed joins require colocated shard keys, `GLOBAL JOIN` (broadcast small right side), or ingest-time denormalization.

## 5.5 Late-2026 Engine Upgrades & Honest Limits

In **ClickHouse 26.x (26.10)**, the legacy pre-analyzer is completely removed (making the modern Analyzer universal), **lightweight updates are GA** (writing tiny **patch parts** applied on read and folded at merge, joining `_row_exists` lightweight deletes for ≤10% edits), **query-aware workload scheduling** isolates concurrent dashboards, and **`IN` subqueries spill to disk** instead of OOM-ing.

```text
Native JSON Type: payload JSON(user_id UInt64)
  +----------------------------------------------------+
  | Typed path:   payload.user_id -> true UInt64 col   |
  | Dynamic path: per-part subcolumns (<= 1,024 keys)  |
  | Overflow:     rare paths -> shared bucketed Map    |
  +----------------------------------------------------+
```

- **Lakehouse & search:** Native **Apache Iceberg** catalogs let one SQL query span hot `MergeTree` parts and cold S3 lakehouse history, while position-aware text indexes and quantized vector indexes expand log and Retrieval-Augmented Generation (RAG) workloads.
- **What ClickHouse is bad at:** High-QPS point lookups (every seek reads ≥8,192 rows), multi-row ACID transactions, frequent per-row updates (mutations rewrite whole parts), and deeply normalized joins. Feed ClickHouse from OLTP via Change Data Capture (CDC) or Kafka (Cloudflare, Uber logs, Tesla telemetry ingest tens of millions of rows/sec this way).

---

# Module 6: TimescaleDB & Time-Series Internals

TimescaleDB (by TigerData, **v2.27–2.32** supporting PostgreSQL 16–18) is a PostgreSQL extension — not a fork — that solves time-series data lifecycle inside stock Postgres. You keep full ACID SQL, relational joins, backups, and the Postgres ecosystem while adding auto-partitioning, 90%+ columnar compression, and incremental rollups.

## 6.1 Why Vanilla Postgres Chokes on Time-Series

Time-series streams (metrics, IoT sensors, financial ticks) append continuously at "now", query narrow recent windows, and expire in bulk. On a single Postgres table: (1) the B-tree on `(device_id, time)` outgrows RAM, dropping ingest off a random-I/O cliff; (2) `DELETE WHERE time < now() - '90 days'` leaves MVCC dead tuples, floods the WAL, and triggers hours-long `VACUUM` storms; (3) recent queries walk cold multi-year index levels; (4) uncompressed heap pages plus 23 B tuple headers bloat storage 10–20×.

## 6.2 Hypertables, Chunks & Working-Set Math

`create_hypertable('metrics', by_range('time', INTERVAL '4 hours'))` creates a virtual table backed by physical child tables (**chunks**, e.g. `_hyper_1_42_chunk`) attached via Postgres table inheritance. Chunks are minted lazily inside the inserting transaction — no partition-creation cron to break.

```text
SELECT avg(temp) FROM metrics WHERE time > now()-'1d'
                         |
            [Custom Scan: ChunkAppend]
         (361 chunks excluded at startup)
        /          |          |          \
   [Aug 22]    [Aug 23]   [Aug 24]    [Aug 25]
   S3 tier     Hypercore  Hypercore   Rowstore
   (Parquet)   (colstore) (colstore)  (hot heap)
   skipped     skipped    Decompress  Local B-tree
```

- **Local indexes stay warm:** Each chunk owns local B-trees covering hours/days instead of years, keeping ingest cache-resident forever.
- **3-layer exclusion:** Plan-time `CHECK` constraints → execution-time **`ChunkAppend`** (prunes runtime predicates like `now()` and enables ordered append for `ORDER BY time DESC LIMIT N`) → DML chunk exclusion for `UPDATE`/`DELETE` plus per-batch min/max and bloom filters on compressed chunks.
- **Worked sizing math (25% RAM budget):** 10,000 trucks × 1 msg/s = 864M rows/day. At 52 B payload + 23 B header ≈ 80 B/row → 69 GB/day heap + ~24 GB/day `(device, time)` index ≈ **93 GB/day**. On a 64 GB server, 25% RAM = 16 GB → `16 ÷ 93` day ≈ **4-hour chunks** (the 7-day default would build 650 GB chunks and destroy ingest). Multi-node TimescaleDB was removed in v2.14; scaling is single-node (up to 64 TB / 80k IOPS managed) + streaming replicas + tiering.

## 6.3 Hypercore: Hybrid Row + Columnar Engine

**Hypercore** keeps write-hot chunks in standard rowstore heap pages, then converts aging chunks (`add_columnstore_policy`) into compressed columnar arrays grouped by `segmentby` and sorted by `orderby`.

```text
Hot Rowstore Chunk (1,000 rows for device=42)
  (09:00, 42, 71.3), (09:01, 42, 71.4), ...
             |
             | segmentby = device, orderby = time DESC
             v
Columnstore Batch (ONE physical Postgres heap row)
  +----------------------------------------------------+
  | device = 42                 (stored plain, filter) |
  | time: [1000 vals, DoubleDelta + Simple-8b RLE]     |
  | temp: [1000 vals, Gorilla XOR, reverse-readable]   |
  | _ts_meta_min/max_time + optional bloom filter      |
  +----------------------------------------------------+
```

- **ACID by construction:** Storing each 1,000-row batch as **one real heap row** (TOASTed arrays) cuts a 144M-row chunk to ~150k physical rows — reducing MVCC/visibility overhead 1,000× while preserving WAL, MVCC snapshots, streaming replication, and `pg_basebackup`.
- **Codecs & compression:** `DoubleDelta + Simple-8b RLE` shrinks regular timestamps ~64× (64 bits → ~1 bit); **Gorilla XOR** packs drifting floats; dictionary + RLE compresses strings (all reverse-decompressible for `ORDER BY time DESC`), cutting storage **90–95%+**.
- **`segmentby` rule:** Plain `segmentby` values skip whole batches with zero decompression, but need ≥100 rows per value per chunk. Segmenting on a near-unique `request_id` creates tiny batches and ruins compression.
- **Compressed reads & DML:** Custom scan nodes execute projection pushdown and vectorized SIMD filters/aggregates (with metadata-only `first()`/`last()`). Late inserts land in a staging area (tidied by `compact_chunk()`); `UPDATE`/`DELETE` use min/max + bloom filters to decompress only affected batches transactionally.

## 6.4 Continuous Aggregates, Lifecycle & Comparisons

**Continuous Aggregates (caggs)** store `time_bucket()` rollups in a real materialization hypertable. Writes above an **invalidation threshold** watermark cost zero bookkeeping; late backfills below it log their min/max timestamps into an **invalidation log** (one transaction touching 10:00 and 15:00 dirties `[10:00, 15:00]`). Background jobs refresh only dirty buckets in incremental batched transactions.

```text
Continuous Aggregate Incremental Refresh
  Raw writes > threshold  -> zero bookkeeping
  Late writes < threshold -> append [min,max] to inval log
        |
        v  (background policy every 30 min)
  1. Drain invalidation log + fresh window
  2. Recompute ONLY dirty time_bucket() rows in batches
  3. Upsert into materialization hypertable

Data Lifecycle Policy (internal bgworker scheduler)
  [0d: Rowstore] -> [7d: Hypercore] -> [90d: S3 Parquet]
   fast writes       90%+ smaller       cold read-only
   local B-tree      SIMD scans         -> [2y: DROP]
```

- **Real-time aggregation:** `materialized(bucket < watermark) ∪ aggregate_raw(bucket ≥ watermark)`. Off by default since v2.13 (`materialized_only = true`) so dashboards don't hammer the hot chunk; enable per view when sub-minute freshness matters. Hierarchical caggs chain `1s → 1m → 1h → 1d`.
- **Retention & vanilla Postgres boundary:** `add_retention_policy` drops whole chunks (`DROP TABLE`, `O(chunks)`, zero `VACUUM`/WAL). When total volume is under a few hundred GB, vanilla Postgres declarative `PARTITION BY RANGE` + `pg_partman` + `pg_cron` + Block Range Index (`BRIN`) is often enough — and runs on AWS RDS/Aurora (which cannot ship TimescaleDB's Timescale License, TSL, features).

| Capability | Vanilla PG + `partman` | TimescaleDB |
|---|---|---|
| Partition creation | Pre-created on cron | Lazy at insert |
| 10–20× compression | No (TOAST only) | Hypercore columnstore |
| Incremental rollups | No (full refresh) | Continuous aggregates |
| Managed AWS RDS | Native support | Blocked by TSL license |

| Dimension | TimescaleDB | ClickHouse | InfluxDB 3 |
|---|---|---|---|
| Engine | PG ext (Hypercore) | Columnar MergeTree | Rust/Arrow/Parquet |
| Transactions | Full ACID + joins | Async/patch edits | Append-oriented |
| Raw OLAP scan | Good (batch SIMD) | 10×+ faster OLAP | Good (object store) |
| Ops & ceiling | 1 PG writer + S3 | Clustered, PB-scale | Core 1-node / Ent HA |

---

# Module 7: Distributed & Specialized Engines

Every engine is defined by three frozen commitments: **storage structure**, **partitioning**, and **consistency contract**. Anchor the consistency spectrum before picking: **Linearizable** (atomic real-time order: single-node Postgres, Spanner) → **Sequential** → **Causal** (MongoDB sessions) → **Read-your-writes** → **Eventual** (async replicas, DNS). Under **PACELC**, even without a partition (P→A/C), you trade steady-state Latency vs Consistency (E→L/C).

## 7.1 Cassandra & ScyllaDB (Leaderless Wide-Column LSM)

Pure LSM storage (commitlog WAL + memtable + immutable SSTables + Bloom filters) on a leaderless Murmur3 consistent hash ring split into virtual nodes (vnodes). A **partition key** hashes to replica nodes; a **clustering key** sorts rows inside each partition for cheap range scans.

```text
hash(channel_id) -> token -> RF=3 nodes on hash ring
Partition channel_id=42 (sorted by msg_time DESC):
  (T9) "latest msg" -> (T7) "older" -> (T3) "oldest"
```

- **Quorum math:** `W + R > RF`. With `RF = 3`, `QUORUM` writes (`W = 2`) + reads (`R = 2`) satisfy `2 + 2 > 3` so read/write sets overlap. **Catch:** quorum ≠ linearizability — concurrent writes resolve Last-Write-Wins (LWW) per column; compare-and-set requires Paxos Lightweight Transactions (LWT, ~4 RTTs; leaderless Accord remains pre-release beyond Cassandra 5.0's Storage-Attached Indexes, SAI).
- **Tombstone trap:** Deletes write tombstone markers purged only after compaction plus `gc_grace_seconds` (10 days), requiring scheduled Merkle-tree anti-entropy repair or deleted data resurrects. Never use Cassandra as a queue; use TTL + Time-Window Compaction.
- **ScyllaDB:** C++/Seastar **shard-per-core** rewrite (dedicated core memory/I/O, zero locks, zero JVM GC pauses — Discord shrank 177 Cassandra nodes to 72 ScyllaDB nodes). Replaces vnodes with Raft-managed ~5 GB **tablets** that rebalance in minutes (source-available license vs Apache Cassandra).

## 7.2 DynamoDB (Managed Hash/Range Key Space)

AWS's managed KV/wide-column store routes through stateless routers to 3-AZ Multi-Paxos storage groups. Design around hard **per-partition limits**: **3,000 Read Capacity Units (RCU, 4 KB strong)**, **1,000 Write Capacity Units (WCU, 1 KB)**, and **10 GB**.

```text
Hot-Key Wall (adaptive split-for-heat cannot split 1 key)
  12,000 WCU total, 30% to celeb_key = 3,600 WCU
    -> Single partition caps at 1,000 WCU -> THROTTLED!
  Fix: write-shard keys (celeb#0..9) + scatter-gather read
```

- **Single-table design & MRSC:** Overload `PK`/`SK` (`USER#42 / ORDER#2026-12-01`) to avoid joins; Global Secondary Indexes (GSIs) act as async materialized views; Streams emit CDC; DAX caches hot reads. **Multi-Region Strong Consistency (MRSC)** spans 3 Regions (or 2 + a log-only witness) for synchronous zero-RPO failover (higher write RTT; no TTL/LSIs/txns). Proven to 146M req/s (Prime Day); on-demand pricing (~$0.625/M WRU, ~$0.125/M RRU) bills 200 writes/s at ~$11/day before GSI fan-out.

## 7.3 MongoDB / WiredTiger (Copy-on-Write B-Tree)

MongoDB stores Binary JSON (BSON, 16 MB doc cap) on **WiredTiger**, a copy-on-write B-tree engine with document-level MVCC, 60 s consistent checkpoints, and a ~100 ms group-committed WAL journal.

```text
Write -> WiredTiger Cache (B-tree + doc-level MVCC)
           |-- WAL journal (~100 ms group commit)
           +-- Copy-on-write checkpoint (every 60 s)
```

- **Replication & modeling:** Primary appends idempotent ops to the **oplog**; secondaries pull it; Raft-like elections fail over. Always use **`w:majority`** so acknowledged writes never roll back on failover. Avoid monotonic shard keys (timestamps/`ObjectId`) that hot-spot one shard (online resharding exists). Model each transactional aggregate (order + items) as one document; if arrays approach 16 MB or queries rely on `$lookup`, move to SQL.

## 7.4 Elasticsearch / Lucene (Inverted Index Segments)

Built on Apache Lucene (v10 in Elasticsearch 9.x), each shard holds immutable **segments** pairing an **inverted index** (Finite State Transducer, FST, term dictionary → sorted postings lists ranked by Best Match 25, BM25) with columnar **doc values** for aggregations.

```text
Write doc -> translog (WAL, fsync) + in-RAM index buffer
                  |
                  v  (refresh every 1 s -> near-real-time)
  Immutable Segment:
    FST term dict -> "wine" -> [doc2, doc3] (postings)
    Doc values    -> columnar per-field arrays (aggs)
    Live-docs bit -> delete marks bit; update = del + add
```

- **Role:** No multi-doc transactions; fixed primary shards (use Data Streams + Index Lifecycle Management, ILM). Heavy updates cause dead-doc merge storms, so run Elasticsearch strictly as a **CDC-fed, rebuildable projection** — ideal for text relevance, logs, and hybrid BM25 + Better Binary Quantization (BBQ, ~32×) vector search.

## 7.5 Neo4j (Index-Free Adjacency Graph)

Relational joins pay `O(log |edges|)` index seeks per hop against total edge count. Neo4j stores fixed-size node (15 B) and doubly linked relationship (34 B) records containing physical pointers (**index-free adjacency**): each hop is an `O(1)` pointer chase whose cost scales only with the visited subgraph.

```text
Index-Free Adjacency (fixed-size record address = id*sz)
  node[42] --ptr--> rel#907 (KNOWS) --ptr--> node[77]
           --ptr--> rel#911 (BOUGHT) -ptr--> prod[12]
  Hop cost = O(1) deref (independent of total graph size)
```

- **Boundaries:** Queried via Cypher / ISO Graph Query Language (GQL). Writes scale up via a Raft primary group + read replicas because graph sharding is min-cut hard (cuts turn hops into RPCs). Per-type relationship chains isolate super-nodes. Use for 3–6 hop online traversals (fraud rings, Zanzibar auth, GraphRAG); skip for 1–2 hops (use Postgres).

## 7.6 Kafka as Storage (Append-Only Segmented Log)

A Kafka partition is a directory of append-only segment files with sparse offset indexes, serving reads from the OS page cache via zero-copy `sendfile()`. Under KRaft (ZooKeeper removed in Kafka 4.0) with `acks=all` and `min.insync.replicas=2`, the log serves as a durable system of record.

```text
Topic "orders", Partition 3 (segmented log on disk)
  [000000.log sealed -> S3] [050000.log] [100000.log act]
                                ^               ^
                        consumer A:71k   consumer B:104k
```

- **Storage primitives:** **Tiered storage** offloads sealed segments to S3 for unbounded cheap retention; **log compaction** retains the latest record per key (stream-table duality backing Kafka Streams' RocksDB stores); idempotent producers + transactions deliver Exactly-Once Semantics (EOS) *inside* Kafka (external sinks still need idempotency). Zero random access means downstream projections always serve reads.

## 7.7 Object Storage as Substrate & Vector Retrieval

Strong read-after-write consistency plus **S3 conditional-write Compare-And-Swap (CAS)** (`If-None-Match` / `If-Match`) enabled leaderless commits on object storage (~$0.023/GB-mo). Replicating 2 GB/s of classic Kafka across AZs costs `2 GB/s × 2 dirs × $0.01/GB × 86,400 s ≈ $3,456/day` (~$1.3M/yr) in network fees alone — driving zero-disk S3 engines (WarpStream, SlateDB, Turbopuffer, Neon, Snowflake, Aurora, ClickHouse `SharedMergeTree`).

```text
Apache Iceberg Commit (file-level MVCC on S3)
  Catalog pointer (CAS v41 -> v42)  [only mutable bit]
         |
         v
  metadata.json -> manifest list -> manifests (min/max)
                                         |
                                         v
                                 Immutable Parquet
```

- **Iceberg & Vectors:** Iceberg v3 adds deletion vectors (bitmap deletes) and AWS S3 Tables automates compaction (OLAP lakehouse substrate, not OLTP). For AI retrieval, 100M × 1,536-dim float32 vectors take **614 GB** raw (`1.5 × 10¹¹` ops for exact k-NN). Hierarchical Navigable Small World (HNSW) graphs + **quantize-then-rescore** (int8 = 154 GB; binary 1-bit = 19 GB → top-100 → exact re-rank) solve it. Start with **pgvector** alongside OLTP rows (no dual-write drift); graduate to Qdrant, Milvus, or S3 Vectors/Turbopuffer at ~100M+ vectors.

## 7.8 NewSQL & Cross-Engine Stress Matrix

**NewSQL (Spanner, CockroachDB, TiDB, Aurora DSQL)** range-partitions SQL tables into Raft/Paxos groups over LSM/MVCC storage (RocksDB/Pebble). Google Spanner uses **TrueTime** (GPS + atomic clocks bounding skew `ε`, waiting out `2ε` before commit release for external consistency); CockroachDB/TiDB use **Hybrid Logical Clocks (HLC)** or timestamp oracles. You buy global serializable SQL + RPO=0 at the cost of a consensus RTT per commit.

```text
Distributed SQL (Spanner / CockroachDB / TiDB)
  Range [A..M] -> Raft Group 1 (3 AZ/Reg) -> LSM + MVCC
  Range [N..Z] -> Raft Group 2 (3 AZ/Reg) -> LSM + MVCC
  Global ordering: TrueTime commit-wait (2e) or HLC
```

| Stress | Cassandra / Scylla | DynamoDB | Kafka / Iceberg |
|---|---|---|---|
| **Hot key** | Scylla tablets split | 1K WCU wall; salt key | Partition lag; salt key |
| **Resharding** | Vnodes hrs / tablets min | Automatic split | Kafka breaks key order |
| **Deletes** | Tombstones + 10d grace | Real / lazy TTL | Compaction / snap expire |
| **Multi-region** | Active-active LWW | MREC or 3-reg MRSC | Async MirrorMaker |

---

# Module 8: Selection Matrix, Triage & 60-Second Cheat Sheet

## 8.1 Workload Flowchart & The Polyglot Spine

```text
Dominant Workload Shape?
  |-- Entity CRUD + ACID -> fits 1 writer (~10k w/s)?
  |     |-- Yes -> Postgres 18 / MySQL 8.4 + replicas
  |     +-- No  -> Vitess/Citus | NewSQL | DynamoDB
  |-- Billions-row scans -> ClickHouse / Iceberg
  |-- Metrics + SQL join -> TimescaleDB (Hypercore)
  |-- Write flood + keys -> ScyllaDB / Cassandra
  |-- Text / log search  -> Elasticsearch (via CDC)
  |-- >=3-hop traversals -> Neo4j (<=2 hops: SQL)
  |-- Sub-ms cache/state -> Valkey / Redis
  +-- Replayable events  -> Kafka (tiered to S3)
```

```text
The Polyglot Spine (1 truth + disposable projections)
  [App Services] --> [Postgres / OLTP]  (source of truth)
       |                    | CDC (Debezium / Outbox)
       v                    v
  [Valkey Cache]     [Kafka Event Log]  (tiered to S3)
                       /      |      \
                      v       v       v
             [Elasticsearch] [ClickHouse] [Iceberg Lake]
```

## 8.2 Engine Selection Matrix & Amplification Math

Under the RUM conjecture (Read-Update-Memory), every structure trades Write Amplification (WA), Read Amplification (RA), and Space Amplification (SA). Updating one cold 100 B row in Postgres writes an 8 KB page + 8 KB full-page WAL image + 200 B WAL ≈ **166× WA** (amortized to 4–6× on hot pages). A leveled LSM (`f = 10`, `L = 4`) pays `WA ≈ 1 + f × (L − 1) ≈ 31×` as sequential background I/O. Batched ClickHouse pays ~2–4× WA and **0.03–0.1× SA** (10–30× smaller than raw).

| Engine | Storage & Model | Consistency / Scale | Top Sharp Edge |
|---|---|---|---|
| Postgres 18 | Heap + B-tree MVCC | Async/sync; 1 writer | Vacuum bloat, scan eviction |
| MySQL InnoDB | Clustered PK B-tree | Async/semi-sync; Vitess | UUIDv4 random-write splits |
| Valkey / Redis | In-RAM structures | Async; RAM ceiling | Failover drops acked writes |
| ClickHouse 26 | Columnar MergeTree | Keeper Raft; PB shards | Tiny inserts (`TOO_MANY_PARTS`) |
| TimescaleDB | PG Hypercore chunks | PG replicas + S3 tier | 1 writer; bad `segmentby` |
| Cassandra/Scylla | LSM hash ring | Tunable `W+R>RF`; PB | Tombstones; LWW conflicts |
| DynamoDB | Managed Multi-Paxos | Strong 1-reg / MRSC | 1K WCU/key hot-key throttle |
| Elasticsearch | Lucene inv. segments | Async; NRT 1s refresh | Merge storms; not truth |

## 8.3 Head-to-Head, Cloud Mapping, Cost & Traps

| Head-to-Head | Option A Wins When | Option B Wins When |
|---|---|---|
| **Postgres vs MySQL** | Rich SQL, JSONB, extensions (`pgvector`, Timescale) | Heavy indexed-row churn (undo > heap bloat), Vitess |
| **B-Tree vs LSM** | Predictable point reads, hot locality, OLTP | Random write floods (sequential flushes) |
| **Redis 8 vs Valkey 9** | Bundled Redis modules; AGPLv3 acceptable | Permissive BSD fork (ElastiCache default) |
| **ClickHouse vs Timescale** | Multi-billion-row OLAP firehose, PB scale | Time-series joined to OLTP under 1 ACID roof |

| Engine | Default Contract | Strongest Mode | Failover RPO |
|---|---|---|---|
| Postgres / MySQL | Async replica | Sync quorum commit | Secs (async) → 0 |
| Valkey / Redis | Async + 1s AOF | `WAIT` (still unsafe) | Secs / dropped acks |
| Cassandra / Scylla | Tunable per query | `W+R>RF` / LWT | 0 in quorum |
| DynamoDB | Managed quorum | Strong / MRSC 3-reg | ~0 (managed) |
| MongoDB 8 | `w:majority` | Causal / linearizable | ~0 with majority |
| Spanner / Cockroach | Serializable Raft | External consistency | 0 by construction |

- **Latency & scale anchors (warm p50 / p99):** Valkey `0.2 / 1 ms`; Postgres/MySQL `1 / 15 ms` (OpenAI ran single-writer PG + dozens of replicas past 100M users; Notion hit 480 shards); DynamoDB `3 / 15 ms` (146M req/s peak); Cassandra/Scylla `3 / 40 ms` (Discord trillions of msgs); ClickHouse `0.2–2 s` (Cloudflare/Tesla tens of millions rows/s).
- **Cloud-to-engine map:** Aurora (shared-storage redo log, 4-of-6 quorum across 3 AZs), Bigtable (wide-column LSM, no secondary indexes), Cosmos DB (5 consistency tiers), MemoryDB (Redis + durable log), Snowflake/BigQuery (columnar OLAP on object storage).
- **Cost shapes:** Bills scale by node-hour (RDS/ElastiCache), per-request (DynamoDB), or per-TB scanned (Athena/BigQuery). A 5k read/s + 500 write/s DynamoDB table costs ~$2,500/mo (~$1,625 reads); putting Valkey in front at 90% hit rate drops total spend to ~$1,100/mo — **cache placement beats engine swaps**.
- **Classic traps:** Never use Redis as primary (async failover + `everysec` AOF loses acked writes even with `WAIT`), Cassandra counters (non-idempotent on retry — emit events to Kafka), read replicas for write scaling (1 WAL ceiling), or `UUIDv4` PKs in InnoDB (use `UUIDv7`).
- **5-step selection script:** (1) Name workload shapes → (2) Size peak writes/s × item size (≤10k OLTP w/s fits 1 primary) → (3) State consistency per shape → (4) Pick system of record + CDC/Kafka spine + rebuildable views → (5) State accepted failure mode and scale exit metric (e.g., primary WAL throughput).

## 8.4 Production Triage Commands & Queries

```sql
-- Postgres: waits, dead tuples, XID wraparound
SELECT pid, state, wait_event, left(query,40)
FROM pg_stat_activity WHERE state != 'idle';
SELECT relname, n_dead_tup, age(relfrozenxid)
FROM pg_stat_user_tables ORDER BY n_dead_tup DESC;
EXPLAIN (ANALYZE, BUFFERS) SELECT ...;

-- MySQL InnoDB: locks, purge lag, active txns
SHOW ENGINE INNODB STATUS\G
SELECT * FROM information_schema.innodb_trx;

-- ClickHouse: active parts & compression ratio
SELECT partition, count() AS parts FROM system.parts
WHERE active GROUP BY partition ORDER BY parts DESC;
SELECT name, data_compressed_bytes AS c,
  data_uncompressed_bytes AS u FROM system.columns
WHERE table = 'events' ORDER BY c DESC LIMIT 10;

-- TimescaleDB: Hypercore stats & background jobs
SELECT chunk_name, before_compression_total_bytes,
  after_compression_total_bytes
FROM chunk_compression_stats('metrics');
SELECT job_id, proc_name, last_run_status
FROM timescaledb_information.jobs;
```

```bash
# Valkey / Redis: big keys, slow commands, fragmentation
redis-cli --bigkeys && redis-cli SLOWLOG GET 10
redis-cli INFO memory | grep -E 'used_memory|frag'

# Cassandra tombstones & Kafka consumer lag
nodetool tablestats ks.tbl | grep -i tombstone
kafka-consumer-groups.sh --bootstrap-server b:9092 \
  --group svc --describe
```

## 8.5 60-Second Mastery Cheat Sheet (Modules 1–8)

1. **Storage Physics (M1):** B-trees optimize point reads (pay write amp on page splits/FPWs); LSM-trees optimize writes via sequential memtable→SSTable flushes (pay read amp + compaction); WAL + `fsync` buys crash durability.
2. **PostgreSQL (M2):** Heap + MVCC stores old tuple versions inline (HOT skips index writes when page space exists), requiring tuned `autovacuum` against bloat and XID wraparound; PG 18 adds async I/O and `uuidv7()`.
3. **MySQL / InnoDB (M3):** Table is clustered on PK (single-tree lookup; secondary indexes hold PK → double lookup); MVCC lives in undo logs with gap/next-key locks preventing phantoms under Repeatable Read.
4. **Redis / Valkey (M4):** Single-threaded event loop over in-RAM structures (SDS, listpacks, skiplists) yields sub-ms p99; RDB forks risk Copy-on-Write spikes; cache-grade durability only — guard DBs with single-flight + TTL jitter.
5. **ClickHouse (M5):** Columnar `MergeTree` parts + 8,192-row granules + RAM-resident `primary.idx` + SIMD/lazy materialization cut OLAP I/O 100–1,000×; batch inserts (avoid `TOO_MANY_PARTS`); MVs require `-State`/`-Merge`.
6. **TimescaleDB (M6):** Lazy time-partitioned hypertables keep hot B-trees in RAM; Hypercore packs 1,000 rows into 1 ACID compressed heap row (90%+ smaller); caggs refresh incrementally; retention is `O(chunks)` `DROP TABLE`.
7. **Distributed Engines (M7):** Cassandra/ScyllaDB (LSM + `W+R>RF` + tombstones), DynamoDB (3K RCU / 1K WCU / 10 GB caps + key salting), MongoDB (`w:majority` + WiredTiger CoW), ES (1s refresh projection), Neo4j (O(1) hops), Kafka (tiered log), S3+Iceberg (CAS metadata MVCC), NewSQL (Raft + TrueTime/HLC).
8. **Selection Script (M8):** Decompose workload shapes → default to Postgres for OLTP → stream CDC via Kafka → build rebuildable projections (cache, search, OLAP, vectors) → name the exact accepted failure mode and scale exit.

---

**Index:** [Reading Docs](README.md) | **Related:** [OS Fundamentals Ch 10 (Storage & NVMe)](../os-fundamentals/03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md) · [Networking Masterclass](04-networking-engineering-masterclass.md)
