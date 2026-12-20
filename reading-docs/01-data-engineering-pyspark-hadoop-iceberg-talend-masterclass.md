# Distributed Data Engineering, PySpark, Hadoop, Iceberg & Talend Migrations

> **Target Audience:** Senior Java / Full-Stack Backend Engineers transitioning into Enterprise Distributed Data Engineering (Visa / JPMorgan Chase / Tier-1 FinTech context)

---

## Table of Contents

- [The Mental Model Shift (OLTP Java -> OLAP Batch Engineering)](#the-mental-model-shift-oltp-java---olap-batch-engineering)
- [Module 1: The On-Prem Hadoop Ecosystem (HDFS, YARN, Spark & On-Prem vs. Cloud)](#module-1-the-on-prem-hadoop-ecosystem-hdfs-yarn-spark-and-why-visa-runs-on-prem)
- [Module 2: File Formats, Apache Hive & Apache Iceberg (Why Iceberg for Archival)](#module-2-file-formats-apache-hive-and-why-visa-is-moving-to-apache-iceberg)
- [Module 3: PySpark Internals — Under the Hood for a Java Engineer](#module-3-pyspark-internals--under-the-hood-for-a-java-engineer)
- [Module 4: Writing Production PySpark Batch Jobs & Tuning Like a Staff Engineer](#module-4-writing-production-pyspark-batch-jobs--tuning-like-a-staff-engineer)
- [Module 5: The Legacy Talend -> PySpark Migration Playbook](#module-5-the-legacy-talend--pyspark-migration-playbook-visa-reality)
- [Module 6: The 2025–2026 Data Engineering & ETL Industry Landscape](#module-6-the-20252026-data-engineering--etl-industry-landscape)
- [Module 7: 30-Day Ramp-Up Playbook & Staff-Engineer Cheat Sheet](#module-7-your-30-day-ramp-up-playbook--staff-engineer-conversation-cheat-sheet)

---

## The Mental Model Shift (OLTP Java -> OLAP Batch Engineering)

In Java microservices (OLTP), you optimize for **low latency on tiny payloads** (10ms to read/write 1 row, high concurrency, row-oriented indexes, ACID locks).

In distributed batch ETL (OLAP), you flip almost every assumption:

* **Throughput > Latency:** Reading 2 billion card transactions takes minutes, not milliseconds. You want sequential disk/network scans at GB/sec, not B-tree index seeks.
* **Immutability > In-Place Mutation:** Distributed file systems hate random writes. Instead of `UPDATE row`, you read immutable files, compute a new state, and atomically swap pointers to new files.
* **Network Shuffle is the Enemy:** In a JVM app, L3 cache misses and GC pauses hurt. In Spark, **moving data across the network between nodes (a Shuffle)** is the #1 performance killer. Almost every optimization in Spark exists to minimize or eliminate network shuffles.
* **Declarative Plans > Imperative Loops:** You don't tell Spark *how* to iterate over rows; you build a logical execution graph (DAG), and Spark's query compiler optimizes and compiles it into tight JVM bytecode.

---

# Module 1: The On-Prem Hadoop Ecosystem (HDFS, YARN, Spark, and Why Visa Runs On-Prem)

## 1.1 What "Hadoop" Actually Means Today

When someone at Visa says "our Hadoop cluster," they almost certainly mean an enterprise distribution—typically **Cloudera Data Platform (CDP)** (the merged successor to Cloudera CDH and Hortonworks HDP)—running on bare-metal Linux servers or private cloud VMs.

Historically (2006–2014), Hadoop meant three things:
1. **HDFS** (Hadoop Distributed File System) — Storage layer.
2. **YARN** (Yet Another Resource Negotiator) — Cluster resource scheduler (think: the pre-Kubernetes container orchestrator for big data).
3. **MapReduce** — Compute engine (Java disk-heavy batch processing).

**Crucial update:** **MapReduce is effectively dead** for new workloads. **Apache Spark** completely replaced MapReduce as the compute engine because Spark keeps intermediate data in RAM (spilling to disk only when needed) instead of writing every intermediate map/reduce step back to HDFS. Today, "running on Hadoop" means **Spark (compute) + YARN (resource manager) + HDFS/Ozone (storage) + Hive Metastore/Iceberg (table metadata) + Kerberos/Ranger (security/governance)**.

```
+-------------------------------------------------------------------------+
|                    ENTERPRISE ON-PREM HADOOP STACK                      |
+-------------------------------------------------------------------------+
| Security & Gov:  Kerberos (AuthN) | Apache Ranger (AuthZ & Audit)       |
|                  Apache Atlas / OpenLineage (Metadata & Lineage)        |
+-------------------------------------------------------------------------+
| Orchestration:   AutoSys / Control-M / Apache Airflow                   |
+-------------------------------------------------------------------------+
| Compute Engines: Apache Spark (PySpark/Scala) | Hive | Impala | Trino   |
+-------------------------------------------------------------------------+
| Table Format:    Apache Iceberg  <-- (migrating from) -->  Hive HMS     |
+-------------------------------------------------------------------------+
| Resource Mgr:    Apache YARN (ResourceManager + NodeManagers)           |
+-------------------------------------------------------------------------+
| Storage Layer:   HDFS (NameNode + DataNodes) / Apache Ozone (ObjStore)  |
+-------------------------------------------------------------------------+
```

## 1.2 HDFS Internals (Storage Layer)

HDFS is a **write-once, append-mostly** distributed filesystem designed for massive streaming reads across commodity disks. It splits large files into huge blocks—default **128 MB** (sometimes 256 MB)—and replicates each block **3x** across different servers and racks.

```
                   +-----------------------------------+
                   |       NameNode (Active)           | <-- Standby NN (HA)
                   |  [In-Memory Metadata Tree]        |     via JournalNodes
                   |  /visa/tx/part-0.parquet ->       |
                   |     Blk_1: [DN1, DN4, DN7]        |
                   |     Blk_2: [DN2, DN5, DN8]        |
                   +--------+-----------------+--------+
                            | Heartbeats &    | Block Locations
                            | Block Reports   | (Metadata only; data
                            v                 |  NEVER flows thru NN)
        +-------------------+-----------------+-------------------+
        |                   |                                     |
    [Rack 1]            [Rack 2]                              [Rack 2]
+--------------+    +--------------+                      +--------------+
| DataNode 1   |    | DataNode 4   |                      | DataNode 7   |
| [Blk_1]      |--->| [Blk_1]      |--------------------->| [Blk_1]      |
| (local disk) |TCP | (local disk) |         TCP          | (local disk) |
+--------------+    +--------------+                      +--------------+
  (Replication Pipeline: Client -> DN1 -> pipelines to DN4 -> DN7)
```

**Three HDFS internals you MUST know for senior conversations:**

1. **The NameNode Memory Bottleneck & The "Small Files Problem":**
   The NameNode keeps the *entire filesystem namespace* (every file, directory, and block mapping) in **JVM Heap RAM** (roughly ~150 bytes per file/block object). A 1 GB file takes ~8 blocks (~1.2 KB of NameNode RAM). One million 1 KB files take 1 million files + 1 million blocks (~300 MB of NameNode RAM) and trigger millions of RPCs. **If your PySpark job accidentally writes 50,000 tiny 200 KB files per day, the Hadoop platform team will hunt you down.** (This is also why Cloudera introduced **Apache Ozone**, an S3-compatible on-prem object store that scales to billions of objects without NameNode heap limits.)
2. **Rack Awareness:**
   For replication factor 3: Replica 1 goes on the local rack, Replica 2 goes on a *different* rack, and Replica 3 goes on another node in that *same* remote rack. This survives both a node crash and an entire top-of-rack switch failure while minimizing cross-rack bandwidth during writes.
3. **Data Locality:**
   Because HDFS DataNodes and YARN NodeManagers usually run on the **exact same physical hosts**, YARN tries to schedule Spark tasks on the exact server that already holds the HDFS block on its local disk (`NODE_LOCAL` -> `RACK_LOCAL` -> `ANY`), avoiding network reads.

## 1.3 YARN Internals & How Spark Runs on It

YARN decouples cluster resource management from the compute framework. Think of it as an older, JVM-ecosystem Kubernetes specifically built for batch/data jobs.

* **ResourceManager (RM):** Global master. Has two components:
  * *Scheduler:* Pure capacity allocator (typically **CapacityScheduler** in banks—carves the cluster into named **Queues** like `root.risk`, `root.clearing`, `root.analytics` with guaranteed min/max CPU & RAM quotas and preemption rules).
  * *ApplicationsManager:* Accepts job submissions, negotiates the first container to launch the **ApplicationMaster**, and restarts it on failure.
* **NodeManager (NM):** Per-worker-machine daemon. Monitors host CPU (`vcores`) and RAM, launches isolated OS processes (**Containers** via Linux cgroups), and kills any container that exceeds its allocated memory limit (**SIGKILL / Exit Code 137 or 143**).
* **ApplicationMaster (AM):** Per-job coordinator. Requests containers from the RM, talks to NMs to launch tasks, and tracks job progress.

### How a PySpark Job Launches on YARN (`cluster` vs `client` Deploy Mode)

When you run `spark-submit --master yarn --deploy-mode cluster ...`:

```
Edge Node (Gateway)              YARN Cluster
+------------------+   1. Submit   +------------------------+
| spark-submit     |-------------->|    ResourceManager     |
| (Kerberos keytab)|               +-----------+------------+
+------------------+                           | 2. Allocate 1st Container
                                               v
                                   +------------------------+
                                   | NodeManager A          |
                                   | +--------------------+ |
                                   | | ApplicationMaster  | | <- Spark DRIVER
                                   | |  [Spark Driver]    | |    runs INSIDE
                                   | +---------+----------+ |    this AM!
                                   +-----------|------------+
                                               | 3. Request Executor Conts.
                  +----------------------------+--------------------------+
                  v                                                       v
    +---------------------------+           +---------------------------+
    | NodeManager B             |           | NodeManager C             |
    | +-----------------------+ |           | +-----------------------+ |
    | | Container (Executor 1)| |<==TCP====>| | Container (Executor 2)| |
    | | [JVM + Python Workers]| | 4.Shuffle | | [JVM + Python Workers]| |
    | +-----------------------+ |           | +-----------------------+ |
    +---------------------------+           +---------------------------+
```

* **`--deploy-mode cluster` (Production Standard):** The Spark **Driver** runs inside the YARN **ApplicationMaster** on a cluster worker node. If you submit from an Edge Node (or AutoSys/Airflow) and close your SSH session, the job keeps running. Edge node RAM is protected.
* **`--deploy-mode client` (Interactive / Debugging Only):** The Spark **Driver** runs locally on the **Edge Node** where you typed `spark-submit` (or inside your Jupyter notebook). If your SSH drops, the job dies. If 20 devs run `client` mode with 16 GB drivers on a shared Edge Node, the Edge Node OOMs. **Never deploy scheduled batch jobs in `client` mode.**

*(Note: **Spark Standalone** has its own Master/Worker daemons without YARN; **Spark on Kubernetes** replaces YARN with K8s Pods where the Driver pod creates Executor pods via the K8s API. On Visa's Hadoop cluster, "Spark workers" are **Spark Executors** running inside YARN containers managed by NodeManagers.)*

## 1.4 On-Prem Hadoop vs. Public Cloud — Why Is Visa Still On-Prem?

In the broader tech industry, greenfield companies almost never build on-prem Hadoop clusters anymore; they run Spark on **cloud object storage (S3/GCS/ADLS)** with ephemeral compute (**Databricks, AWS EMR, AWS Glue, GCP Dataproc**), decoupling storage from compute so clusters scale to zero when idle.

So why do **Visa, JPMC, Mastercard, and tier-1 global banks** still operate massive multi-petabyte on-prem Hadoop/CDP clusters (often alongside hybrid cloud)?

1. **PCI-DSS, Data Sovereignty & Regulatory Boundaries:** Cardholder PAN data, clearing/settlement ledgers, and country-specific data residency mandates (e.g., RBI in India, EU GDPR, regional central banks) often forbid moving raw payment network data into public multi-tenant clouds—or require extreme HSM/tokenization boundaries.
2. **Predictable Economics at Massive Steady-State Scale:** Cloud egress fees and 24/7 petabyte-scale compute bills become astronomical for steady-state, predictable nightly batch clearing workloads. When your cluster runs at 70–85% utilization around the clock, amortized on-prem bare metal is dramatically cheaper than cloud VMs + managed platform markups.
3. **Gravity to Core Systems:** Core authorization switches, IBM mainframes, and settlement engines sit in private Visa data centers with dedicated fiber. Processing batch clearing right next to those systems avoids massive cross-network ingestion bottlenecks.

---

# Module 2: File Formats, Apache Hive, and Why Visa Is Moving to Apache Iceberg

## 2.1 Storage File Formats: Why Parquet Rules Analytical ETL

Never store big analytical tables in CSV or JSON. They are row-oriented, untyped (everything is strings), uncompressed or poorly compressed, and force Spark to read every single column of every single row even if your query only needs `SELECT SUM(amount)`.

**Apache Parquet** (and **Apache ORC**, historically popular in Hive) are **columnar, self-describing binary file formats**:

```
+=========================================================================+
|                       PARQUET FILE (~128-512 MB)                        |
+=========================================================================+
| [Magic Bytes: PAR1]                                                     |
| +---------------------------------------------------------------------+ |
| | Row Group 1 (e.g., 1,000,000 rows, ~128 MB)                         | |
| |  +-------------------+ +-------------------+ +--------------------+ | |
| |  | Col Chunk: tx_id  | | Col Chunk: merch  | | Col Chunk: amt     | | |
| |  | [Page 1][Page 2]  | | [Dict+RLE Encoded]| | [Delta Encoded]    | | |
| |  +-------------------+ +-------------------+ +--------------------+ | |
| +---------------------------------------------------------------------+ |
| | Row Group 2 ...                                                     | |
| +---------------------------------------------------------------------+ |
| | FOOTER (Metadata — read FIRST by Spark!):                           | |
| |  * Exact Schema (tx_id: BIGINT, merch: STRING, amt: DECIMAL(18,4))  | |
| |  * Per Row Group, Per Column Stats:                                 | |
| |      RG1: tx_date [min=2026-12-01, max=2026-12-01], null_count=0    | |
| |      RG2: tx_date [min=2026-12-02, max=2026-12-02], null_count=0    | |
| +---------------------------------------------------------------------+ |
| [Footer Length] [Magic Bytes: PAR1]                                     |
+=========================================================================+
```

**Why Parquet is 10x–50x faster & smaller than CSV:**
1. **Projection Pruning (Column Pruning):** If a table has 200 columns and your query reads 3, Spark only seeks to and reads those 3 column chunks.
2. **Predicate Pushdown (Row Group Skipping):** Spark reads the Parquet Footer first. If your query has `WHERE tx_date = '2026-12-02'`, Spark sees Row Group 1's `[min, max]` doesn't overlap and **completely skips reading Row Group 1 from disk**.
3. **Columnar Compression:** Because values in a single column have the same data type and high repetition (e.g., `currency_code = 'USD'` repeated 500,000 times), **Dictionary Encoding + Run-Length Encoding (RLE) + Snappy/Zstd** compress data 5x–10x better than gzipping rows.

*(Avro is row-oriented binary with a compact schema header—great for Kafka streaming messages and write-heavy ingestion, poor for analytical queries.)*

## 2.2 What Apache Hive Actually Is (and Why It Breaks at Scale)

People often confuse Hive's two halves:
1. **Hive the Query Engine (HiveServer2):** Translates SQL (`HiveQL`) into distributed jobs (originally MapReduce, later Apache Tez). Largely superseded by Spark SQL / Trino / Impala.
2. **Hive Metastore (HMS):** **This is the part still everywhere.** HMS is simply a relational database (PostgreSQL / MySQL / Oracle) + Thrift service that maps logical SQL tables (`clearing_db.transactions`) to physical HDFS directories (`/warehouse/clearing_db/transactions/tx_date=2026-12-19/`), storing column names, types, SerDe (serializer/deserializer), and partition directory locations.

Hive is **schema-on-read** and **directory-based**:

```
/warehouse/clearing_db/transactions/
├── tx_date=2026-12-17/
│   ├── part-00000.parquet
│   └── part-00001.parquet
├── tx_date=2026-12-18/
│   └── part-00000.parquet
└── tx_date=2026-12-19/
    └── part-00000.parquet
```

### The Architectural Pain Points of Hive Tables
* **No Real Multi-File ACID Transactions:** Writing a Hive partition means writing files into a staging folder and issuing HDFS directory renames. If a Spark job crashes halfway through overwriting 5 partitions, readers see half-old, half-new corrupt data! (Hive ACID exists, only works with ORC, has painful compaction, and other engines like Spark/Trino don't interoperate cleanly with it.)
* **Expensive Directory Listing (`LIST`):** To plan a query over a 7-year archival table (2,555 daily partitions x 50 sub-partitions = 127,000 directories), Spark has to hit HMS and recursively `LIST` every directory on HDFS/S3 to discover which Parquet files exist. Query *planning* alone can take minutes.
* **Brittle Partitioning:** Users *must* know the physical partition column (`tx_date`). If an analyst writes `WHERE tx_timestamp >= '2026-12-01 00:00:00'` instead of adding `AND tx_date >= '2026-12-01'`, Hive scans **all 7 years of data** (a full table scan).
* **Schema & Partition Evolution Nightmares:** Changing partitioning from `day` to `month` or `hour` requires creating a brand-new table and rewriting petabytes of data. Renaming or dropping a column breaks old Parquet files mapped by position/name.
* **No Easy Row-Level Deletes/Updates:** Need to delete 14 European cardholder rows for a GDPR Right-to-Erasure request across a 500 TB Hive archive? You have to read, filter, and rewrite entire multi-gigabyte partitions manually.

## 2.3 Apache Iceberg Deep Dive — Why Visa Is Considering It for Archival

**Apache Iceberg** (originally created at Netflix, now an Apache top-level standard adopted by Cloudera, Snowflake, Databricks, AWS S3 Tables, BigQuery, Goldman Sachs, etc.) is an **Open Table Format**—a metadata layer sitting *between* your compute engine (Spark, Trino, Impala, Flink, Hive) and your immutable data files (Parquet/ORC/Avro).

Think of **Iceberg as Git + PostgreSQL MVCC for petabyte-scale Parquet files.**

### Iceberg's 4-Layer Immutable Metadata Architecture

Iceberg completely abandons "directories = table state." Instead, a table's exact state at any point in time is a **snapshot** tracked via an immutable tree of metadata files:

```
+-------------------------------------------------------------------------+
| 1. CATALOG (Hive Metastore / Nessie / JDBC / Iceberg REST / Polaris)    |
|    Stores ONE atomic pointer per table:                                 |
|    "visa.tx_archive" ---> current_metadata = .../v42.metadata.json      |
+------------------------------------+------------------------------------+
                                     | Atomic Compare-And-Swap (CAS)
                                     v
+-------------------------------------------------------------------------+
| 2. METADATA FILE (v42.metadata.json)                                    |
|    - Table schema (each column has a permanent unique integer Field ID) |
|    - Partition specs (supports multiple specs across time!)             |
|    - Snapshot log: [S40, S41, S42 (current)]                            |
+------------------------------------+------------------------------------+
                                     | points to current Manifest List
                                     v
+-------------------------------------------------------------------------+
| 3. MANIFEST LIST (snap-42-manifest-list.avro)                           |
|    Lists Manifest Files + partition-level min/max bounds for pruning    |
|    - manifest_A.avro  (tx_date: 2020-01-01 .. 2023-12-31)  <-- SKIP!    |
|    - manifest_B.avro  (tx_date: 2024-01-01 .. 2026-12-19)  <-- READ     |
+------------------------------------+------------------------------------+
                                     |
                                     v
+-------------------------------------------------------------------------+
| 4. MANIFEST FILES (manifest_B.avro)                                     |
|    Lists individual DATA FILES + per-file column-level stats!           |
|    - file_901.parquet: rows=1.2M, amt=[0.01..9500], merch=[10..500]     |
|    - file_902.parquet: rows=1.1M, amt=[0.05..2000], merch=[501..999]    |
+------------------------------------+------------------------------------+
                                     |
                                     v
       [file_901.parquet]     [file_902.parquet]    (Immutable Data Files)
```

### Why This Architecture Solves Archival & Enterprise Banking Problems

1. **Zero Directory Listing & Instant Pruning:**
   Spark never runs `hdfs ls` on thousands of directories. It reads `v42.metadata.json` -> prunes entire Manifest Files using partition ranges -> prunes individual Parquet files using column-level min/max bounds stored inside the Manifest File. Query planning drops from minutes to milliseconds—massive win on 7-to-10-year regulatory archives (and on object stores like Apache Ozone or S3).
2. **True ACID & Snapshot Isolation (MVCC):**
   When a PySpark job appends or updates data, it writes brand-new Parquet files, a new Manifest File, a new Manifest List, and `v43.metadata.json`. Readers still reading `v42` see a 100% consistent snapshot with zero locks. Finally, the writer performs an **atomic Compare-And-Swap (CAS)** in the Catalog (`v42 -> v43`). If the job crashes before the CAS, zero partial files are ever visible! If two writers commit concurrently, optimistic concurrency control retries or cleanly detects conflicts.
3. **Time Travel & Regulatory Auditability (HUGE for Visa Archival):**
   Because old snapshots remain intact until expired, auditors or regulators can run exact reproducible historical queries:
   ```sql
   SELECT COUNT(*), SUM(amount)
   FROM catalog.clearing.tx_archive
   TIMESTAMP AS OF '2026-06-30 23:59:59';
   ```
   You can also **rollback** a bad batch release instantly (`CALL catalog.system.rollback_to_snapshot(...)`) without restoring from tape backups.
4. **Hidden Partitioning & Partition Evolution:**
   You define `PARTITIONED BY (days(tx_timestamp))`. Iceberg computes the partition value automatically on write and automatically translates `WHERE tx_timestamp >= '2026-12-01 00:00:00'` into partition pruning—users can't accidentally trigger full table scans. Even better: for an archival table, you can keep 2020–2024 partitioned by `month(tx_timestamp)` (fewer, larger archival files!) and evolve 2025+ to `day(tx_timestamp)` via a **metadata-only `ALTER TABLE`**, zero data rewrite!
5. **Safe Schema Evolution (Column IDs, Not Names):**
   Every column gets an immutable internal `field_id` (like Protobuf tags!). Renaming `cust_id` to `cardholder_id`, dropping a column, or adding a new column never corrupts or misreads 7-year-old archived Parquet files.
6. **Row-Level Deletes & Updates (GDPR / PCI Retention / Archival Purges) + Iceberg V3 Spec (2025–2026):**
   * **Copy-on-Write (CoW):** Rewrites affected Parquet files (great for read-heavy cold archives).
   * **Merge-on-Read (MoR):** Writes tiny delete files alongside immutable data files (fast writes/deletes; merged at read time).
   * **Latest — Iceberg V3 Spec (ratified 2025–2026):** Replaces V2's verbose positional delete files with **Deletion Vectors (DVs)** (compact Roaring Bitmaps stored as file-local blobs, dramatically cutting read-amplification), adds native **`VARIANT`** semi-structured JSON type, nanosecond timestamps, default column values, **Row Lineage tracking** (huge for financial auditability), and table-level encryption keys.
7. **Zero-Copy Migration from Hive:**
   On Cloudera / Spark, you don't even have to rewrite petabytes of existing Parquet Hive archives! Iceberg supports **in-place metadata migration** (`CALL spark_catalog.system.migrate('db.hive_table')` or Cloudera's `ALTER TABLE ... CONVERT TO ICEBERG`), which scans the existing Hive Parquet files once and generates Iceberg manifests pointing right at them.

**Operational Catch (What Seniors Always Mention):**
Iceberg tables require scheduled **table maintenance jobs** (just like PostgreSQL `VACUUM`):
* `rewrite_data_files` (Compaction — merges small files into optimal 256–512 MB files & applies pending delete files).
* `expire_snapshots` (Drops old snapshot metadata past your retention window, e.g., 7–30 days, allowing storage reclamation).
* `remove_orphan_files` (Garbage-collects uncommitted Parquet files left behind by crashed Spark jobs).

### Table Formats Compared: Iceberg vs. Delta Lake vs. Apache Hudi (2026 Reality)

| Feature | Apache Iceberg | Delta Lake | Apache Hudi |
| :--- | :--- | :--- | :--- |
| **Origin / Backing** | Netflix -> Apache (Vendor-neutral) | Databricks (Linux Foundation) | Uber -> Apache |
| **Metadata Format** | JSON + Avro Manifest Tree | JSON Commit Log (`_delta_log`) + Parquet Checkpoints | Timeline metadata + Hoodie files |
| **Strength** | Multi-engine neutrality, Partition/Schema evolution, Enterprise archival & Lakehouses | Deep Databricks optimization, Photon, Liquid Clustering | Streaming upserts, CDC ingestion, record-level indexing |
| **2025–2026 Verdict** | **De facto open industry standard** (Cloudera, Snowflake, AWS S3 Tables, BigQuery, Trino, Spark, Flink; Databricks reads/writes via UniForm) | Dominant inside Databricks ecosystems (now interoperates with Iceberg via UniForm) | Strong niche in CDC/streaming ingestion lakes (e.g., Uber, Amazon internal) |

---

# Module 3: PySpark Internals — Under the Hood for a Java Engineer

If you understand this module, you will immediately understand *why* 90% of slow or crashing PySpark jobs fail—and you will out-diagnose many mid-level data engineers on day one.

## 3.1 The "Aha!" Moment: PySpark Is a Python API Controlling a JVM Engine

Spark itself is written in **Scala (running on the JVM)**. When you write PySpark, **your data does NOT flow through Python**—unless you force it to (via Python UDFs or `.collect()`).

```
+=========================================================================+
|                        DRIVER CONTAINER (YARN AM)                       |
|  +---------------------------+     Py4J     +-------------------------+ |
|  | Python Process (your.py)  |<============>| JVM Process             | |
|  | df = spark.read.parquet() | Local Socket | SparkSession            | |
|  | df2 = df.filter(...).join | RPC Commands | Catalyst Optimizer      | |
|  +---------------------------+ (NO data!)   | DAGScheduler            | |
|                                             | TaskScheduler           | |
|                                             +------------+------------+ |
+==========================================================|==============+
                                                           | Serialized Tasks
                                                           | (Java Bytecode)
                                                           v
+=========================================================================+
|                     EXECUTOR CONTAINER (1..N on Nodes)                  |
|  +-------------------------------------------------------------------+  |
|  | Executor JVM (Tungsten Whole-Stage Codegen executes natively!)    |  |
|  |   [Thread 1: Task 0]   [Thread 2: Task 1]   [Thread 3: Task 2]    |  |
|  |   (Reads Parquet -> Filters -> Joins -> Aggregates -> Writes)     |  |
|  +--------------------+----------------------------------------------+  |
|                       | ONLY invoked if you use Python UDFs / RDDs!     |
|                       | (Pickle = slow row-by-row; Arrow = columnar)    |
|                       v                                                 |
|  +--------------------+----------------------------------------------+  |
|  | Sidecar Python Worker Processes (per core, outside JVM Heap)      |  |
|  |   [python3 worker]   [python3 worker]   [python3 worker]          |  |
|  +-------------------------------------------------------------------+  |
+=========================================================================+
```

**Why this matters massively for performance:**
* **Native DataFrame / Spark SQL API (`F.col`, `F.when`, `F.regexp_replace`, `F.sum`, `df.join`):** Your Python code merely sends lightweight metadata instructions over **Py4J** to the Driver JVM to construct a Logical Plan. At runtime on the Executors, **Python is NEVER even started!** Everything runs at pure compiled JVM/Tungsten speed. PySpark is literally as fast as Scala Spark!
* **Standard Python UDF (`@F.udf`):** Forces Spark to spawn Python worker processes on every Executor, serialize EVERY row out of Tungsten binary memory -> Pickle over a Unix socket -> deserialize into Python objects -> run your Python function -> re-serialize -> send back to the JVM. Worse: Catalyst treats a Python UDF as an **opaque black box** (cannot push predicates through it!). Result: **10x–100x slower + high off-heap memory usage.**
* **Pandas UDF / Arrow-Optimized UDF (`@F.pandas_udf` / Spark 4.x `@F.udf(useArrow=True)`):** If you *genuinely* need Python libraries (NumPy, SciPy, custom ML/crypto), use Apache Arrow-backed UDFs. Instead of row-by-row Pickling, Spark transfers large columnar memory buffers zero-copy via **Apache Arrow** into vectorized Pandas/PyArrow batches. Still slower than native Spark SQL, but **10x–50x faster than standard Python UDFs**.

## 3.2 Lazy Evaluation, DAGs, Narrow vs. Wide Transformations, Stages & Tasks

Spark does **nothing** when you call transformations (`read`, `filter`, `withColumn`, `join`, `groupBy`). It only builds an immutable lineage graph (DAG). Execution only triggers when you call an **Action** (`write`, `count`, `show`, `collect`, `foreach`).

Why? Because waiting until the Action lets Catalyst inspect the *entire* pipeline globally—pushing filters from line 200 all the way down into the Parquet scan at line 10!

### Narrow vs. Wide Transformations (The Shuffle Boundary)

* **Narrow Transformation** (`filter`, `select`, `withColumn`, `map`, `coalesce`, `union`): Each output partition depends on **at most 1** input partition. Zero network movement. Spark **pipelines** consecutive narrow operations into a single in-memory pass (one Task, one loop!).
* **Wide Transformation** (`groupBy`, `join` [non-broadcast], `distinct`, `repartition`, `orderBy`, `window` with `partitionBy`): Each output partition depends on **multiple** input partitions. Requires a **Shuffle** (all-to-all data redistribution across the network).

### How DAGScheduler Splits Your Job into Stages & Tasks

```
Job (triggered by 1 Action, e.g., df.write.parquet(...))
 |
 +-- Stage 0 (ShuffleMapStage) -- Narrow ops pipelined together
 |    +-- Read Parquet (Partition 0..99) -> Filter -> WithColumn
 |    +-- SHUFFLE WRITE: Hash(join_key) % N -> Write local shuffle files
 |                       ||
 |          === SHUFFLE BOUNDARY (Network All-to-All Exchange) ===
 |                       ||
 +-- Stage 1 (ResultStage) -- Cannot start until Stage 0 completes!
      +-- SHUFFLE READ: Fetch matching hash buckets over TCP from Stage 0
      +-- GroupBy Aggregation -> Final Projection
      +-- Write Output Parquet (1 output file per Task/Partition!)
```

**Core hierarchy to memorize:**
* **Application** = Your `SparkSession` (1 YARN app).
* **Job** = Triggered by 1 Action (`write`, `count`, etc.).
* **Stage** = A set of parallel tasks separated by **Shuffle boundaries**.
* **Task** = The smallest unit of execution: **1 Task processes 1 Partition on 1 CPU core at a time.**
  * *Math check:* If you have 50 Executor cores total, and a Stage has 200 Partitions, Spark runs 50 tasks concurrently across 4 waves. If a Stage has only **4 Partitions** on a 50-core cluster, **46 cores sit completely idle!**

## 3.3 The Catalyst Optimizer (How Spark Compiles Your Query)

Every DataFrame API call and every Spark SQL query goes through the exact same **Catalyst Optimizer**:

```
DataFrame / SQL
      |
      v
[1. Unresolved Logical Plan]   (Syntax parsed; cols/tables not verified)
      |  <-- Catalog lookup (Hive Metastore / Iceberg Catalog)
      v
[2. Analyzed Logical Plan]     (Columns, types, schemas resolved)
      |  <-- Rule-Based Optimizations:
      |      * Predicate Pushdown (move WHERE into Parquet/JDBC scan)
      |      * Projection Pruning (drop unused columns early)
      |      * Constant Folding (100 * 1.05 -> 105.0 at compile time)
      |      * Boolean Simplification & Null Propagation
      v
[3. Optimized Logical Plan]
      |  <-- Physical Planning + Cost-Based Optimizer (CBO):
      |      Generates strategies (BroadcastHashJoin vs SortMergeJoin)
      |      Picks lowest-cost physical plan
      v
[4. Selected Physical Plan]
      |  <-- Tungsten Whole-Stage Code Generation
      v
[5. Executable RDDs of Compiled JVM Bytecode]
```

**Pro tip:** Always inspect your query plans with `df.explain("formatted")` (cleanest view) or `df.explain("extended")`. Look for:
* `PushedFilters: [IsNotNull(tx_date), GreaterThan(tx_date, ...)]` (proves Parquet/Iceberg/JDBC pushdown is working!)
* `Exchange hashpartitioning(...)` (every `Exchange` node = a **Network Shuffle**!)
* `BroadcastHashJoin` vs `SortMergeJoin` vs dreaded `BroadcastNestedLoopJoin` (O(N x M)!)

## 3.4 Tungsten Execution Engine (Why Java Engineers Love Spark's Internals)

In classic JVM apps, storing a row of 10 fields as a Java POJO incurs massive overhead: a 12–16 byte object header per object, 8-byte pointers for every `String` or boxed `Integer`, pointer-chasing cache misses, and brutal Stop-The-World G1GC pauses on 32 GB+ heaps.

**Project Tungsten** bypassed Java's object model inside Spark:
1. **Off-Heap / Binary `UnsafeRow` Format:** Rows are packed into raw contiguous byte arrays using `sun.misc.Unsafe` (fixed-width 8-byte words + variable-length tail + null bitset). Zero JVM object headers, 3x–5x smaller footprint, **invisible to Java GC!**
2. **Cache-Aware Algorithms:** Sorting operates on 16-byte `(prefix_key, pointer)` records packed sequentially in L1/L2 CPU cache instead of chasing heap pointers.
3. **Whole-Stage Code Generation (WSCG):** Traditional database engines use the Volcano Iterator Model (`next()` virtual function calls for every single row at every single operator—billions of vtable dispatches). Tungsten fuses an entire pipeline stage (`Scan -> Filter -> Project -> HashAggregate`) and uses the **Janino compiler** to dynamically emit and compile a **single flat Java `while` loop** into JVM bytecode at runtime, keeping intermediate values in CPU registers! (In `df.explain()`, you'll see `*(1)` prefixes—that asterisk means Whole-Stage Codegen fused those operators!)

## 3.5 Adaptive Query Execution (AQE — Enabled by Default in Spark 3.2+ & 4.x)

Historically, Spark committed to a static physical plan *before* running the job—meaning if table statistics were stale or nonexistent, Spark guessed wrong (e.g., creating 200 tiny shuffle partitions, or picking a slow Sort-Merge Join when a filtered table shrank to 5 MB).

**AQE** re-optimizes the query plan **mid-flight at every Shuffle boundary** using real runtime metrics (actual byte sizes and row counts written by the completed Stage):
1. **Dynamic Coalescing of Shuffle Partitions:** By default `spark.sql.shuffle.partitions = 200`. If a shuffle only outputs 15 MB total, AQE automatically merges those 200 tiny partitions down into 1 or 2 right-sized partitions—eliminating task scheduling overhead and small output files!
2. **Dynamic Join Switching (SMJ -> BHJ):** Suppose you join a 500 GB Transactions table with a 20 GB Merchants table, filtered by `WHERE country = 'SG'` (which shrinks Merchants to 4 MB). Before execution, Spark didn't know how selective `'SG'` was, so it planned a `SortMergeJoin`. After Stage 0 runs, AQE sees Merchants is only 4 MB (< `10MB` threshold) and **dynamically switches the join to a `BroadcastHashJoin`!**
3. **Automatic Skew Join Optimization:** If Partition #17 of a Sort-Merge Join is 8 GB while the other 199 partitions are 50 MB each, AQE automatically splits Partition #17 into smaller sub-partitions and duplicates the matching smaller-side partition so multiple cores process the hot key in parallel.

## 3.6 Join Internals (Know These Cold!)

1. **Broadcast Hash Join (BHJ) — Fastest (No Shuffle on the Big Table!):**
   * **How it works:** Driver collects the *entire* small table (`<= spark.sql.autoBroadcastJoinThreshold`, default 10 MB; often safely raised to 50–100 MB if Driver/Executor RAM allows), builds an in-memory HashMap, and broadcasts it via BitTorrent-like protocol to every Executor. Each Executor streams its partitions of the massive table locally and probes the HashMap in O(1). **Zero shuffle of the massive table!**
   * **Watch out:** Never broadcast a 2 GB table—it will OOM the Driver and every Executor.
2. **Sort-Merge Join (SMJ) — Default for Large-to-Large Joins:**
   * **How it works:** Both tables are **shuffled** by `hash(join_key)` so identical keys land on the same Executor partition -> Both sides are **sorted** by `join_key` (spilling to disk cleanly if needed) -> Single linear merge scan walks both sorted iterators.
   * **Why Spark prefers it over Hash Join for big data:** Scales smoothly to terabytes with bounded memory (can spill sorted runs to disk gracefully).
3. **Shuffle Hash Join (SHJ):**
   * Shuffles both sides, builds a HashMap on the smaller partition without sorting. Faster than SMJ *only* if the smaller partition fits completely in Executor memory; otherwise OOMs.
4. **Broadcast Nested Loop Join (BNLJ) / Cartesian Product — Performance Cliff:**
   * Triggered by **non-equi joins** (e.g., `a.tx_ts BETWEEN b.start_ts AND b.end_ts` without an equality key) or `CROSS JOIN`. O(N x M). If you see `BroadcastNestedLoopJoin` in `df.explain()` on big tables, stop and rethink the join (e.g., bucket timestamps into day/hour equality keys first!).

## 3.7 Executor Memory Architecture & Debugging OOMs

This is where your Java background becomes a superpower. On YARN, the **Total YARN Container Memory** requested per Executor is:

```
YARN Container Limit = spark.executor.memory + spark.executor.memoryOverhead
                       (e.g., 16 GB          + max(384MB, 10%=1.6GB) = 17.6GB)

+===========================================================================+
|              YARN EXECUTOR CONTAINER (Monitored by NM cgroup)             |
+===========================================================================+
| [A] JVM HEAP (spark.executor.memory = 16 GB, i.e., -Xmx16g)               |
| +-----------------------------------------------------------------------+ |
| | Reserved Memory: 300 MB (hardcoded for Spark internal objects)        | |
| +-----------------------------------------------------------------------+ |
| | User Memory: 40% of usable (~6.28 GB)                                 | |
| |   (Java/Scala objects, internal metadata, broadcast hash maps)        | |
| +-----------------------------------------------------------------------+ |
| | Unified Memory Region: 60% of usable (~9.42 GB) [spark.memory.frac]   | |
| | +-------------------------------+-----------------------------------+ | |
| | | Execution Memory              | Storage Memory                    | | |
| | | (Shuffles, Sorts, Joins,      | (Cached/Persisted DataFrames,     | | |
| | |  Hash Aggregations)           |  Broadcast variables)             | | |
| | |     <== Dynamic Boundary (Execution can EVICT Storage!) ==>       | | |
| | +-------------------------------+-----------------------------------+ | |
| +-----------------------------------------------------------------------+ |
+---------------------------------------------------------------------------+
| [B] OFF-HEAP / OVERHEAD (spark.executor.memoryOverhead, default 10%)      |
|     * Sidecar Python Worker processes (CRITICAL for PySpark UDFs!)        |
|     * Tungsten off-heap buffers & Netty direct byte buffers (shuffle I/O) |
|     * JVM metaspace, thread stacks, JNI/native compression libs (Zstd)    |
+===========================================================================+
```

**Three Critical Memory Insights:**
1. **Execution vs. Storage Borrowing:** Execution memory (shuffles/sorts) can dynamically borrow unused Storage memory and **evict cached DataFrames** back to disk if needed. Storage memory *cannot* evict active Execution memory. If Execution runs out of space, Spark **spills to local disk** (slow, visible in Spark UI as `Spill (Memory)` and `Spill (Disk)`).
2. **JVM `OutOfMemoryError` vs. YARN Container Killed (`Exit Code 137 / 143`):**
   * `java.lang.OutOfMemoryError: Java heap space` or `GC overhead limit exceeded` -> You blew `[A] JVM Heap` (often caused by massive partitions, huge skew, broadcasting too much, or too many concurrent cores sharing a small heap).
   * `Container killed by YARN for exceeding memory limits. 18.2 GB of 17.6 GB physical memory used` -> You blew `[B] Off-Heap Overhead`! In PySpark, this is *classic* when Python workers (Pandas/Arrow UDFs) or Netty shuffle buffers exceed the default 10% `memoryOverhead`. Fix: increase `spark.executor.memoryOverhead` (e.g., to `4g`) or `spark.executor.pyspark.memory`.
3. **The Golden Core-to-Executor Sizing Rule on YARN:**
   * **Never allocate > 5 cores per Executor** (`--executor-cores 4` or `5`). Why? HDFS client throughput degrades above ~5 concurrent threads per JVM, and massive executors (e.g., 16 cores / 128 GB RAM) cause brutal JVM GC pauses.
   * **Never allocate 1 core per Executor** either—you lose broadcast sharing across threads (each executor needs its own copy of broadcast tables!).
   * **Sweet spot in production Hadoop:** `4–5 cores` and `16–32 GB RAM` per executor, then scale horizontally via `--num-executors` (or **Dynamic Allocation** `spark.dynamicAllocation.enabled=true`).

## 3.8 Latest in Apache Spark 4.0 & 4.1 (2025–2026)

Even if Visa's on-prem Cloudera cluster is currently running **Spark 3.3 / 3.5** (very typical in enterprise banking due to Cloudera LTS certification cycles), knowing what landed in **Spark 4.0 and 4.1 (2025–2026)** keeps you ahead of the curve:
* **Spark Connect (Thin Client Architecture):** Completely decouples the Python client (`pyspark-client`, ~1.5 MB!) from the Spark Driver via gRPC. Developers can run/debug PySpark directly from VS Code / IntelliJ on their laptop against a remote cluster without JVM dependencies locally.
* **Native Python Data Source API (`pyspark.sql.datasource`):** Build custom readers/writers (e.g., proprietary APIs or internal formats) purely in Python—with filter pushdown in 4.1—without touching Scala/Java.
* **`VARIANT` Data Type:** Native high-performance semi-structured JSON type (matching Snowflake/Iceberg V3) with shredding optimizations in 4.1—goodbye painful deeply nested `StructType` boilerplate.
* **Polymorphic Python UDTFs (`@udtf`) & Arrow-Optimized UDFs:** First-class 1-to-N table functions in Python and Arrow-native execution slashing JVM<->Python overhead.
* **ANSI SQL Mode On by Default (Spark 4.0):** Silent `NULL` returns on invalid casts (`CAST('abc' AS INT)`) or integer overflow now throw explicit runtime errors—huge for financial correctness (watch out during 3.x -> 4.x upgrades!).
* **Spark Declarative Pipelines (SDP, Spark 4.1):** Open-source declarative pipeline orchestration natively in Spark (inspired by Databricks Delta Live Tables), plus **Real-Time Mode** in Structured Streaming for sub-second latency.

---

# Module 4: Writing Production PySpark Batch Jobs & Tuning Like a Staff Engineer

## 4.1 Production Project Structure & Packaging on YARN

Don't write 1,500-line monolithic `.py` scripts. Treat PySpark jobs with the exact same software engineering rigor as Spring Boot microservices:

```
visa-clearing-etl/
├── pyproject.toml              # Dependencies & build (.whl / venv tarball)
├── config/
│   ├── dev.yaml                # Table names, HDFS paths, thresholds
│   └── prod.yaml
├── src/
│   └── clearing_etl/
│       ├── main.py             # Entrypoint: parses args, builds SparkSession
│       ├── io/                 # Readers/Writers (Iceberg, Hive, JDBC)
│       ├── transforms/         # Pure DataFrame -> DataFrame (unit-testable!)
│       │   ├── cleansing.py
│       │   ├── enrichment.py
│       │   └── aggregation.py
│       └── quality/            # DQ assertions, recon & quarantine routing
└── tests/
    ├── conftest.py             # Session-scoped local SparkSession fixture
    └── test_enrichment.py      # pytest unit tests with synthetic DataFrames
```

### Submitting to a Kerberized On-Prem Hadoop YARN Cluster

In Visa/JPMC Hadoop clusters, **Kerberos** authenticates every user/service via tickets/keytabs. Never hardcode passwords. A production `spark-submit` (usually triggered by AutoSys, Control-M, or Airflow) looks like this:

```bash
spark-submit \
  --master yarn \
  --deploy-mode cluster \
  --queue root.clearing.batch \
  --name "clearing_daily_settlement_20261219" \
  --principal svc_clearing_etl@VISA.CORP \
  --keytab /etc/security/keytabs/svc_clearing_etl.keytab \
  --driver-memory 8g \
  --driver-cores 2 \
  --executor-memory 24g \
  --executor-cores 4 \
  --conf spark.executor.memoryOverhead=4g \
  --conf spark.dynamicAllocation.enabled=true \
  --conf spark.dynamicAllocation.minExecutors=10 \
  --conf spark.dynamicAllocation.maxExecutors=80 \
  --conf spark.sql.adaptive.enabled=true \
  --conf spark.sql.shuffle.partitions=400 \
  --conf spark.serializer=org.apache.spark.serializer.KryoSerializer \
  --archives hdfs:///apps/clearing/venvs/clearing_env.tar.gz#venv \
  --conf spark.yarn.appMasterEnv.PYSPARK_PYTHON=./venv/bin/python \
  --conf spark.executorEnv.PYSPARK_PYTHON=./venv/bin/python \
  --py-files hdfs:///apps/clearing/releases/clearing_etl-1.4.2-py3-none-any.whl \
  hdfs:///apps/clearing/releases/main.py \
  --business-date 2026-12-19 \
  --env prod
```

*(Notice `--archives ...#venv`: On-prem Hadoop nodes often have ancient system Python 3.6/3.8. Packing a relocatable virtual environment via `conda-pack` or `venv-pack` into a `.tar.gz` ships the exact Python runtime + dependencies to every YARN container automatically!)*

## 4.2 Idiomatic Production PySpark Example (Financial Clearing Pattern)

Study every single pattern in this snippet—it captures the core idioms you'll use daily at Visa:

```python
from pyspark.sql import DataFrame, SparkSession, Window
from pyspark.sql import functions as F
from pyspark.sql import types as T


# 1. Always enforce EXPLICIT schemas for raw files (avoid slow, fragile inferSchema)
#    CRITICAL FOR BANKING: ALWAYS use DecimalType for money — NEVER DoubleType/FloatType!
RAW_TX_SCHEMA = T.StructType([
    T.StructField("tx_id", T.StringType(), nullable=False),
    T.StructField("merchant_id", T.StringType(), nullable=False),
    T.StructField("card_token", T.StringType(), nullable=False),
    T.StructField("amount", T.DecimalType(18, 4), nullable=False),
    T.StructField("currency", T.StringType(), nullable=False),
    T.StructField("tx_ts", T.TimestampType(), nullable=False),
    T.StructField("status", T.StringType(), nullable=True),
])


def deduplicate_transactions(df: DataFrame) -> DataFrame:
    """
    Replaces Talend tUniqRow / tSortRow:
    Keep only the latest event per tx_id deterministically using a Window function.
    """
    w = Window.partitionBy("tx_id").orderBy(
        F.col("tx_ts").desc(), F.col("status").desc_nulls_last()
    )
    return (
        df.withColumn("_rn", F.row_number().over(w))
          .filter(F.col("_rn") == 1)
          .drop("_rn")
    )


def split_valid_and_quarantine(df: DataFrame) -> tuple[DataFrame, DataFrame]:
    """
    Replaces Talend tMap reject links:
    Never silently drop bad financial records; route them with explicit reason codes!
    """
    rejection_reason = (
        F.when(F.col("tx_id").isNull(), F.lit("NULL_TX_ID"))
         .when(F.col("amount") <= F.lit(0), F.lit("NON_POSITIVE_AMOUNT"))
         .when(~F.col("currency").isin("USD", "EUR", "INR", "GBP", "SGD"), F.lit("UNSUPPORTED_CCY"))
         .otherwise(F.lit(None))
    )
    flagged = df.withColumn("reject_reason", rejection_reason)
    # Persist ONLY if the DataFrame is expensive and branched multiple times!
    valid_df = flagged.filter(F.col("reject_reason").isNull()).drop("reject_reason")
    reject_df = flagged.filter(F.col("reject_reason").isNotNull())
    return valid_df, reject_df


def enrich_and_convert_fx(
    tx_df: DataFrame,
    merchant_dim_df: DataFrame,   # Small lookup (~50 MB)
    fx_rates_df: DataFrame,       # Tiny lookup (~100 KB)
    business_date: str,
    job_run_id: str,
) -> DataFrame:
    """
    Replaces Talend tMap multi-lookup + expression builder:
    - Uses explicit F.broadcast() on small reference tables to avoid shuffling billions of tx rows.
    - Pure native Catalyst expressions (0 Python UDFs -> 100% Tungsten JVM speed).
    """
    return (
        tx_df.alias("t")
        .join(
            F.broadcast(merchant_dim_df.select("merchant_id", "mcc_code", "merchant_country")).alias("m"),
            on="merchant_id",
            how="left",
        )
        .join(
            F.broadcast(fx_rates_df.select("currency", "usd_rate")).alias("fx"),
            on="currency",
            how="left",
        )
        .withColumn(
            "amount_usd",
            F.round(F.col("t.amount") * F.col("fx.usd_rate"), 4).cast(T.DecimalType(18, 4)),
        )
        .withColumn("is_cross_border", F.col("m.merchant_country") != F.lit("US"))
        # Standard enterprise audit / lineage columns
        .withColumn("business_date", F.to_date(F.lit(business_date)))
        .withColumn("etl_job_run_id", F.lit(job_run_id))
        .withColumn("etl_loaded_ts", F.current_timestamp())
    )


def write_idempotent_iceberg(
    spark: SparkSession, df: DataFrame, target_table: str, business_date: str
) -> None:
    """
    IDEMPOTENCY RULE #1: Re-running a batch job for 2026-12-19 MUST produce the exact same
    table state — never duplicate rows!
    Iceberg's overwritePartitions() or overwrite() commits atomically via a single snapshot.
    """
    (
        df.writeTo(target_table)
          .overwrite(F.col("business_date") == F.to_date(F.lit(business_date)))
    )
```

*(Note on **Hive** idempotency if you aren't on Iceberg yet: set `spark.conf.set("spark.sql.sources.partitionOverwriteMode", "dynamic")` and use `df.write.mode("overwrite").insertInto(target_table)`. Without `dynamic`, `overwrite` wipes the **ENTIRE** multi-year Hive table instead of just that day's partition! A classic rookie disaster.)*

## 4.3 Partitioning, File Sizing, Caching & Solving Data Skew

### `repartition()` vs. `coalesce()`
* **`df.repartition(N)` or `df.repartition("business_date")`:** Triggers a **Full Shuffle**. Can increase *or* decrease partitions, and evenly distributes data across them.
* **`df.coalesce(N)`:** **Narrow transformation (Zero Shuffle!)**—only merges existing partitions locally on the same executor. Can ONLY decrease partitions. Warning: calling `coalesce(1)` before a heavy transformation pushes all processing onto 1 single core! Only use `coalesce(N)` right before writing out small results.
* **Target Output File Size:** Aim for **128 MB – 512 MB per Parquet file**. Too small -> HDFS NameNode death + slow downstream reads. Too large (>1–2 GB) -> poor parallelism downstream.

### Caching (`cache()` / `persist()`) — The #1 Misused Feature
* Only cache a DataFrame if **both** are true: (1) it is expensive to compute, AND (2) it is consumed by **2+ downstream actions** (e.g., splitting into valid/quarantine tables AND computing reconciliation metrics).
* Prefer `df.persist(StorageLevel.MEMORY_AND_DISK)` (the default for DataFrames). Always call `df.unpersist()` once downstream actions finish so you free Unified Memory for later shuffles.
* Caching a huge DataFrame used only once **slows the job down** (serialization + memory pressure + GC).

### Data Skew (When 199 Tasks Finish in 10s and 1 Task Runs for 45 Minutes)
In payments data, skew is everywhere: `merchant_id = 'AMAZON'` or `card_token = NULL` or `'UNKNOWN'` can represent 30% of all rows! When you `join` or `groupBy("merchant_id")`, all 30% hash to **one single Task on one single Executor core**, causing disk spill or OOM.

**How to fix Data Skew:**
1. **Filter or handle NULL/sentinel keys before joining:** Split `NULL` keys out, process separately, and `unionByName` back.
2. **Let AQE handle Join Skew automatically:** Ensure `spark.sql.adaptive.skewJoin.enabled = true`.
3. **Manual Key Salting (for Skewed `groupBy` or older Spark joins):**
   Append a random salt `0..19` to the skewed key -> do a **partial aggregation** on `(merchant_id, salt)` across 20 tasks in parallel -> drop the salt -> do the **final aggregation** on `merchant_id` (now only 20 rows per merchant!).

```python
# Two-stage Salted Aggregation for heavily skewed groupBy("merchant_id")
SALT_BUCKETS = 20
salted = (
    tx_df.withColumn("salt", F.floor(F.rand() * SALT_BUCKETS))
         .groupBy("merchant_id", "salt")
         .agg(F.sum("amount").alias("partial_sum"), F.count("*").alias("partial_cnt"))
)
final_agg = (
    salted.groupBy("merchant_id")
          .agg(F.sum("partial_sum").alias("total_amount"), F.sum("partial_cnt").alias("tx_count"))
)
```

## 4.4 Reading the Spark UI (Your Real-World Debugging Superpower)

Every YARN Spark job exposes the **Spark UI** (live via YARN ResourceManager Tracking URL, and post-mortem via **Spark History Server**). Check these 5 tabs in exact order when a job is slow or crashes:

1. **SQL / DataFrame Tab:** Click the query -> inspect the visual DAG. Spot `Exchange` (shuffles), row counts exploding unexpectedly (accidental many-to-many join!), or missing `BroadcastHashJoin`.
2. **Stages Tab -> Summary Metrics (Min / 25th / Median / 75th / Max):**
   * Median task = 8s, Max task = 22 min? **Classic Data Skew!**
   * `Spill (Memory)` / `Spill (Disk)` > 0? Executor ran out of Execution RAM during sort/aggregation -> increase partitions (`spark.sql.shuffle.partitions`) or executor memory.
   * `Shuffle Read` is 500 GB for a 20 GB input? You probably have a join fan-out (duplicate keys on both sides!).
3. **Stages Tab -> GC Time:** If JVM GC Time is **> 10%** of total task duration, you have heap pressure (too many rows per partition, large cached objects, or Python UDFs/bad serialization).
4. **Executors Tab:** Look for `Dead` executors and read their `stderr` logs (`Exit code 137/143` = YARN killed for exceeding container memory overhead; `OOM` = JVM heap).
5. **Storage Tab:** Check if cached DataFrames are spilling heavily to disk (wasting I/O).

## 4.5 Unit Testing PySpark Like a Senior Java Engineer

Never test Spark logic by pushing to Hadoop and waiting 15 minutes for YARN! Keep your `transforms/` as pure `DataFrame -> DataFrame` functions and test locally with `pytest`:

```python
# tests/conftest.py
import pytest
from pyspark.sql import SparkSession

@pytest.fixture(scope="session")
def spark():
    session = (
        SparkSession.builder
        .master("local[2]")
        .appName("unit-tests")
        .config("spark.sql.shuffle.partitions", "2")  # Fast local tests!
        .config("spark.ui.enabled", "false")
        .getOrCreate()
    )
    yield session
    session.stop()
```

Use Spark 3.5+'s built-in `pyspark.testing.assertDataFrameEqual(actual_df, expected_df)` (or the `chispa` library) to assert exact schema + row equality in CI/CD in seconds.

---

# Module 5: The Legacy Talend -> PySpark Migration Playbook (Visa Reality)

## 5.1 What Talend Actually Is Under the Hood

**Talend** (acquired by **Qlik** in 2023; now branded Qlik Talend) is a visual, drag-and-drop GUI ETL studio. Developers wire together components (`tOracleInput -> tMap -> tAggregateRow -> tHDFSOutput`) on a canvas. Under the hood:
* The canvas is saved as massive, unreadable **XML `.item` files** (terrible for Git diffs and code reviews!).
* When compiled, Talend **code-generates verbose single-JVM Java classes** (often 10,000+ lines per job!) and executes them on centralized **Talend JobServers** orchestrated by **Talend Administration Center (TAC)** or AutoSys/Control-M.

**Why Visa and Fortune 500 banks are aggressively migrating off Talend to PySpark:**
1. **Scale Ceiling:** Standard Talend DI jobs run in a **single JVM** (vertical scaling only). When daily card volume triples, a Talend `tMap` lookup crashes with `OutOfMemoryError` or misses the 6 AM SLA window.
2. **Licensing & Vendor Lock-In:** Qlik Talend licensing is expensive, proprietary, and hard to CI/CD automate.
3. **Engineering Velocity:** Impossible to do clean PR reviews on XML diffs, hard to unit test, and modern engineers want Git + Python + Spark + Iceberg.

## 5.2 The Talend -> PySpark Translation Matrix

Keep this table bookmarked when you get your first migration ticket:

| Legacy Talend Component | What It Does in Talend | Idiomatic PySpark Equivalent |
| :--- | :--- | :--- |
| `tOracleInput` / `tDB2Input` | Pulls SQL query from RDBMS (single-threaded) | `spark.read.format("jdbc")` **with parallel partitioning** (`partitionColumn`, `lowerBound`, `upperBound`, `numPartitions`) |
| `tFileInputDelimited` | Reads CSV/fixed-width file | `spark.read.schema(EXPLICIT_SCHEMA).csv(...)` or `.text()` + `F.substring()` for mainframe fixed-width/EBCDIC |
| `tMap` (Joins + Lookups) | Joins main flow with 1+ lookup flows + expressions | `df.join(F.broadcast(lookup_df), on=..., how="left")` + `.withColumn(...)` |
| `tMap` (Filter / Rejects) | Routes bad rows to a Reject output branch | Compute a `reject_reason` column with `F.when(...)`, split into `valid_df` & `quarantine_df` |
| `tFilterRow` | Drops rows not matching predicates | `df.filter(...)` / `df.where(...)` |
| `tAggregateRow` | Group by + Sum/Count/Max | `df.groupBy(...).agg(F.sum(...), F.count(...))` |
| `tUniqRow` | Deduplicates rows (first/last) | `Window.partitionBy(...).orderBy(...)` + `F.row_number() == 1` (or `dropDuplicates` if order doesn't matter) |
| `tSortRow` | Sorts entire dataset | Usually **eliminate** unless writing ordered output or inside a `Window` (global `orderBy` is an expensive full shuffle!) |
| `tNormalize` / `tDenormalize` | Splits delimited string into rows / concatenates | `F.explode(F.split(...))` / `F.groupBy().agg(F.collect_list(...))` |
| `tReplace` / `tJavaRow` | Row-level string/Java business logic | Native `F.regexp_replace`, `F.when`, `F.expr` (**avoid Python UDFs!**) |
| `tFlowToIterate` / `tLoop` | Iterates row-by-row executing subjobs | **RETHINK!** Convert into a set-based `join`, `groupBy`, or dynamic partition write! |
| `tOracleSCD` / SCD Type 2 | Tracks historical dimension changes | **Iceberg `MERGE INTO`** (or Spark left-anti/union pattern for Hive) |
| `tRunJob` (Parent/Child) | Orchestrates sub-jobs | Separate modular Python functions (if same Spark app) OR separate DAG tasks in **Airflow / AutoSys / Control-M** |
| `Context Variables` | Env-specific parameters (`context.db_url`) | CLI args (`argparse`) + YAML configs + Kerberos/Vault secrets |
| `tDie` / `tWarn` / `tLogCatcher` | Error handling & job alerting | Structured Python logging + custom `DataQualityException` failing the YARN app with non-zero exit code |

## 5.3 The 5 Deadly Traps in Talend -> PySpark Migrations

1. **Trap 1: Translating `tFlowToIterate` into Python Loops / `.collect()`**
   Talend encourages imperative row-by-row thinking. If you see a Talend job iterating over 10,000 accounts and running a query per account, **do NOT write `for row in df.collect():` in PySpark!** `.collect()` pulls everything into Driver RAM and executes sequentially. Rewrite it declaratively as a single distributed `join` or `groupBy`.
2. **Trap 2: Turning Talend `tJavaRow` into Python UDFs**
   Because Talend generates Java, you'll see lots of custom Java snippets (`StringHandling.TRIM`, `TalendDate.parseDate`, custom `BigDecimal` math). Almost 95% of these translate 1-to-1 into native `pyspark.sql.functions` (`F.trim`, `F.to_timestamp`, `DecimalType` arithmetic). Reach for Python UDFs *only* as an absolute last resort.
3. **Trap 3: Subtle Financial & SQL Semantics Drift**
   * **Money Precision:** Talend uses Java `BigDecimal`. If you accidentally cast to `DoubleType` in Spark, `0.1 + 0.2 = 0.30000000000000004` will fail financial tie-outs to the penny! Always enforce `DecimalType(p, s)` and check Spark's decimal division precision rules (`spark.sql.decimalOperations.allowPrecisionLoss`).
   * **NULL Comparisons:** In Java/Talend, `Objects.equals(null, null)` is `true`. In Spark SQL, `NULL = NULL` evaluates to `NULL` (falsy)! Use **null-safe equality** (`colA.eqNullSafe(colB)` or `<=>` in SQL) whenever matching nullable keys.
   * **Timezone Shifts:** Talend JVM local timezone (e.g., `America/Los_Angeles` or `UTC`) vs Spark's `spark.sql.session.timeZone`. Lock Spark explicitly to `UTC` (or the legacy job's exact timezone) in `SparkSession` config.
4. **Trap 4: DDoS-ing Source OLTP Databases with Spark JDBC**
   By default, `spark.read.jdbc(...)` uses **1 single connection** (slow, pulls everything into 1 partition). If you enable parallel JDBC reads (`numPartitions=100`), Spark opens **100 concurrent heavy queries against a production Oracle/DB2 database** and pages the DBA! Tune `numPartitions` conservatively (e.g., `4–16`), set `fetchsize=10000`, push down `WHERE` predicates into the JDBC subquery, and query read-replicas whenever possible.
5. **Trap 5: Blindly Translating Dead Logic**
   Legacy 8-year-old Talend jobs accumulate zombie lookups, redundant sorts, and staging tables written to disk solely because Talend ran out of RAM. Before translating line-by-line, inspect the generated Java/XML + talk to business owners to confirm what downstream consumers actually still use.

## 5.4 How Enterprises Safely Cut Over (Shadow Run & Reconciliation)

In payments/banking, you never just flip a switch and pray:

```
Source Systems (Oracle / Mainframe / Kafka / HDFS)
       |
       +----------------------------+
       v                            v
[Legacy Talend Job]        [New PySpark Job (Shadow Mode)]
       |                            |
       v                            v
[Prod Target Table]        [Shadow Target Table]
       |                            |
       +-------------+--------------+
                     v
      [Automated PySpark Reconciliation Job]
      1. Exact Row Count match (0 diff)
      2. Schema & Null-count parity per column
      3. Financial Tie-Outs: SUM(amount), MIN/MAX(tx_ts) by ccy/region
      4. Row-Level Checksum Diff:
         sha2(concat_ws('|', *sorted_cols), 256) -> LEFT ANTI JOIN!
                     |
                     v
      Zero diffs across N consecutive cycles (e.g., 14d + Month-End)
                     |
                     v
      Cutover Orchestrator -> Keep Talend paused -> Decommission!
```

---

# Module 6: The 2025–2026 Data Engineering & ETL Industry Landscape

Now let's zoom out from Visa's Hadoop cluster to the entire modern data engineering industry so you know every platform, buzzword, and architectural trade-off cold.

## 6.1 The Big Trio Decoded: PySpark vs. Databricks vs. Snowflake

People constantly lump these three together, which causes huge confusion because they sit at **different layers of the stack**:

* **Apache Spark / PySpark** is an **open-source distributed compute engine** (just the engine—like PostgreSQL or Tomcat). You can run it anywhere: on-prem Hadoop YARN (Visa), Kubernetes, AWS EMR, AWS Glue, GCP Dataproc, or Databricks.
* **Databricks** is a **managed Cloud Lakehouse Platform** founded by the original creators of Apache Spark. You *don't* own or manage YARN/HDFS; your data sits in **your own cloud object storage (S3 / ADLS / GCS)** in **Delta Lake** or **Apache Iceberg** format, and Databricks spins up managed clusters running an optimized runtime (**Photon** — a proprietary **C++ vectorized query engine** that replaces Spark's JVM Tungsten layer for 2x–8x faster SQL/DataFrame execution!).
* **Snowflake** is a **fully managed Cloud Data Warehouse / AI Data Cloud (SaaS)**. Historically proprietary storage + instant-on, auto-scaling **Virtual Warehouses** (T-shirt sizes `XS` to `6XL`) completely separated from storage, with zero cluster tuning.

### The Massive 2025–2026 Convergence (Latest Trends!)

Five years ago, Databricks was "for data engineers & ML on data lakes" and Snowflake was "for SQL analysts on structured data warehouses." By **2025–2026**, they have converged heavily into full "Data & AI Platforms," with **Apache Iceberg** acting as the neutral bridge:

```
+-----------------------------------+  +-----------------------------------+
|      DATABRICKS (Lakehouse)       |  |     SNOWFLAKE (AI Data Cloud)     |
+-----------------------------------+  +-----------------------------------+
| Dev: PySpark, SQL, Notebooks,     |  | Dev: SQL, Snowpark (Python/Java), |
|      Mosaic AI / MLflow           |  |      Snowpark Container Svcs      |
+-----------------------------------+  +-----------------------------------+
| Gov: Unity Catalog (OSS)          |  | Gov: Horizon + Apache Polaris     |
|      (Tables, ML, AI Agents)      |  |      (OSS Iceberg REST Catalog)   |
+-----------------------------------+  +-----------------------------------+
| Compute: Spark + C++ Photon       |  | Compute: Elastic Virtual WHs      |
|          Serverless SQL & Jobs    |  |          (Gen2, instant scale)    |
+-----------------------------------+  +-----------------------------------+
| Storage: Customer S3 / ADLS / GCS |  | Storage: Managed Micro-Partitions |
|          Delta Lake + Iceberg     |  |          OR Native External       |
|          (via Delta UniForm)      |  |          Iceberg on Customer S3   |
+-----------------------------------+  +-----------------------------------+
```

| Dimension | Open-Source PySpark (On-Prem / EMR) | Databricks | Snowflake |
| :--- | :--- | :--- | :--- |
| **What It Is** | Open-source compute engine | Managed Cloud Lakehouse | Managed Cloud Data Warehouse / SaaS |
| **Ops Overhead** | High (YARN, tuning, upgrades, Kerberos) | Low–Medium (Serverless Jobs/SQL available) | Ultra-Low (Zero infra/file/vacuum tuning) |
| **Compute Engine** | JVM + Tungsten (Apache Spark) | Spark + **C++ Vectorized Photon** | Proprietary C++ Elastic Virtual Warehouses |
| **Python Support** | Native PySpark | First-class PySpark + ML/DL GPUs | **Snowpark** (pushes Python to SQL/sandboxes) + **SPCS** (containers) |
| **Open Table Format** | Iceberg / Delta / Hudi | Delta Lake + **Iceberg (UniForm)** | Native Managed + **Native Apache Iceberg** |
| **Catalog** | Hive Metastore / Nessie / Polaris | **Unity Catalog** | Horizon + **Apache Polaris** |
| **Pricing** | Hardware CAPEX (on-prem) or Cloud VMs | DBUs (Databricks Units) + Cloud VMs | All-inclusive per-second Credits |
| **Sweet Spot** | On-prem banks, massive custom ETL, full control | Heavy ETL, unstructured data, streaming, ML/AI, engineering-first orgs | Enterprise BI/SQL analytics, instant concurrency, secure Data Sharing, low-ops teams |

## 6.2 Clearing Up "Apache AirSpark" & The Orchestration Layer

First, a quick clarification: **there is no official Apache project named "Apache AirSpark."** Whenever people say "AirSpark" in conversation or blog posts, they are blending **Apache Airflow + Apache Spark**—because they are the single most common pairing in data engineering!

**Crucial distinction:**
* **Spark does NOT schedule itself.** It just runs a single job when invoked.
* **Orchestrators** decide *when* jobs run, manage DAG dependencies (`Ingest -> Clean -> Enrich -> DQ Check -> Publish`), handle retries, SLAs, alerts, and backfills.

### Orchestration Landscape (2025–2026)

1. **Apache Airflow (Industry Giant — Airflow 3.0 launched in 2025!):**
   * Pipelines are defined as Python DAGs (`DAG()`). Airflow **never processes heavy data itself**—it acts as the conductor calling `SparkSubmitOperator`, `DatabricksRunNowOperator`, `KubernetesPodOperator`, or `BashOperator`.
   * **What's new in Airflow 3.0 (2025–2026):** Massive architectural rewrite! Moved to a **Service-Oriented Architecture (SOA)** with a dedicated **Task Execution API** (tasks run securely on remote environments without direct access to Airflow's metadata DB), native **DAG Versioning** (deploying new code no longer breaks in-flight runs!), and first-class **Asset-Driven Scheduling** (trigger downstream DAGs automatically when an Iceberg table/dataset updates, not just on cron timers).
2. **Dagster (Fast-Growing Modern Challenger):**
   * Flips Airflow's *task-centric* model ("run step A, then step B") into an **asset-centric** model ("declare `@asset def silver_transactions(): ...`"). Native data lineage, freshness SLAs, and built-in data quality checks. Loved by software-engineer-heavy data teams.
3. **Prefect:** Developer-friendly Python workflow orchestrator popular in mid-market / ML pipelines.
4. **Enterprise On-Prem Schedulers (What Banks Actually Run!):**
   * **Broadcom AutoSys** and **BMC Control-M:** You have almost certainly seen these at JPMC and Visa! Enterprises run thousands of legacy mainframe, Java, Talend, and now PySpark batch jobs on AutoSys/Control-M because they integrate across the entire bank (mainframes + SAP + Hadoop + email/ServiceNow incident creation).
   * **Apache Oozie:** Legacy XML-based Hadoop scheduler (largely deprecated in favor of Airflow).

## 6.3 The ETL -> ELT Shift, `dbt` (and dbt Fusion), & Medallion Architecture

Historically, we did **ETL** (**E**xtract -> **T**ransform in Talend/Spark -> **L**oad into expensive, capacity-constrained Data Warehouse like Teradata/Exadata).

With cheap cloud storage + massively scalable warehouses/lakehouses (Snowflake, BigQuery, Databricks, Iceberg), much of the industry shifted to **ELT** (**E**xtract -> **L**oad raw data cheaply first -> **T**ransform *inside* the warehouse/lakehouse using SQL):

* **Ingestion (EL):** Tools like **Fivetran**, **Airbyte**, **Debezium / Qlik Replicate (CDC)**, or **Kafka Connect** dump raw database tables/APIs straight into the **Bronze** layer.
* **Transformation (T) — `dbt` (Data Build Tool):**
  * Think of `dbt` as **software engineering for SQL** (Git version control, modular Jinja/SQL `SELECT` models, automatic DAG dependency resolution via `{{ ref('upstream_model') }}`, automated unit & data quality tests like `not_null` / `unique`, and auto-generated lineage docs).
  * `dbt` has **no compute engine of its own**—it compiles your SQL and pushes it down to run on Snowflake, BigQuery, Databricks, Spark, or Trino.
  * **Latest (2025–2026) — dbt Fusion (dbt v2):** Rewrote dbt's core parsing/compilation engine from Python into **Rust**, delivering instant SQL compilation, native SQL dialect awareness in VS Code, column-level lineage, and state-aware execution (skipping unchanged models).
* **Do you use PySpark OR dbt?** Usually **both!** PySpark handles complex ingestion, unstructured/binary/mainframe parsing, massive multi-TB shuffles, ML features, and custom Python logic (**Raw -> Bronze -> Silver**). `dbt` handles SQL-heavy business aggregations, dimensional modeling, and analyst-owned reporting marts (**Silver -> Gold**).

### The Medallion Architecture (Universal Lakehouse Pattern)

```
[Sources] --> [BRONZE (Raw)] --------> [SILVER (Conformed)] -----> [GOLD]
              * Exact copy of source   * Deduplicated, typed       * Star/Aggs
              * Append-only immutable  * PII tokenized/masked      * Fraud/Reg
              * Replayable on bugs     * Joined & DQ-validated     * BI & ML
```

## 6.4 Batch vs. Streaming: Kafka, Flink & Spark Structured Streaming

Batch ETL runs on schedules (hourly/nightly). When Visa needs to detect card fraud in **< 50 milliseconds** or track real-time authorization volume:

1. **Apache Kafka (The Event Backbone):** Distributed, replicated commit log. Decouples producers (payment switches, microservices) from consumers (fraud models, data lakes). Every bank (Visa, JPMC, GS) runs massive Kafka estates.
2. **Apache Flink (King of True Real-Time Streaming):** Processes **event-at-a-time** with sub-10ms latency, ultra-strong stateful stream processing (sliding/session windows, event-time watermarks, exactly-once RocksDB state checkpoints), and Flink CDC. The gold standard for real-time financial risk, trading, and fraud engines.
3. **Spark Structured Streaming:** Uses the exact same DataFrame API as batch PySpark! Historically ran in **micro-batch** mode (processing chunks every 100ms–10s), making it fantastic for near-real-time lakehouse ingestion (Kafka -> Iceberg/Delta every 1 minute) with unified batch+stream code—and Spark 4.1 introduced **Real-Time Mode** to narrow the sub-second latency gap with Flink.

## 6.5 Cloud ETL Terminology Decoder (AWS, GCP, Azure)

Whenever you read architecture docs or interview/collaborate across cloud teams, use this Rosetta Stone:

| Architectural Role | On-Prem Hadoop (Visa / CDP) | AWS | Google Cloud (GCP) | Microsoft Azure |
| :--- | :--- | :--- | :--- | :--- |
| **Raw Object / File Storage** | HDFS / Apache Ozone | **Amazon S3** | **Cloud Storage (GCS)** | **ADLS Gen2 / OneLake** |
| **Managed Open Table (Iceberg)** | Iceberg on HDFS/Ozone | **Amazon S3 Tables** (Native Iceberg!) | **BigLake Iceberg Tables** | **OneLake (Delta/Iceberg)** |
| **Managed Hadoop / Spark** | Cloudera CDP (YARN) | **Amazon EMR** (EC2/EKS/Serverless) | **Cloud Dataproc** | **Azure Databricks / Fabric Spark** |
| **Serverless Spark ETL** | — | **AWS Glue** (Serverless PySpark + Catalog) | **Dataproc Serverless** | **Microsoft Fabric Data Eng.** |
| **Stream Processing** | Kafka + Flink / Spark | **Amazon MSK** (Kafka) + **Managed Flink** + **Kinesis** | **Pub/Sub** + **Cloud Dataflow** (Apache Beam) | **Event Hubs** + **Stream Analytics / Fabric** |
| **Cloud Data Warehouse** | Impala / Teradata / Exadata | **Amazon Redshift** | **BigQuery** (Serverless SQL) | **Fabric Warehouse / Synapse** |
| **Interactive Lake SQL** | Trino / Impala | **Amazon Athena** (Serverless Trino) | **BigQuery / BigLake** | **Fabric SQL Endpoint** |
| **Orchestration** | AutoSys / Control-M / Airflow | **MWAA** (Managed Airflow) + **Step Functions** | **Cloud Composer** (Airflow) | **Azure Data Factory (ADF) / Fabric Pipelines** |
| **Catalog & Governance** | Hive HMS + Apache Ranger + Atlas | **AWS Glue Data Catalog** + **Lake Formation** | **Dataplex** | **Microsoft Purview** |

*(Note: **AWS Glue** is one of the most overloaded terms in AWS—it refers to BOTH the **Glue Data Catalog** [AWS's serverless Hive Metastore replacement] AND **Glue ETL Jobs** [serverless managed PySpark]. And **Amazon S3 Tables**, rolled out recently, is a huge AWS milestone: S3 buckets natively optimized for Apache Iceberg with automatic background compaction and snapshot expiration!)*

## 6.6 What Goldman Sachs, JPMC, Visa & Fortune 500 Actually Run (2025–2026)

Tier-1 financial institutions and Fortune 500 enterprises rarely rely on one single shiny startup tool; they run **hybrid, deeply governed multi-engine platforms**:

* **Goldman Sachs (GS):**
  * **Iceberg-First Lakehouse:** Aggressively standardized on **Apache Iceberg** so multiple engines can share petabytes with zero copies and zero vendor lock-in.
  * **Legend (Open-Sourced by GS):** Goldman pioneered **FINOS Legend**, a model-driven data governance & semantic modeling platform defining canonical financial data models across the firm.
  * **Snowflake + Spark + Kafka/Flink:** Heavy Snowflake adoption for cloud analytics and secure internal/external data marketplaces (e.g., ESG data platforms), **Apache Spark** for large-scale batch/migrations, and **Kafka + Flink** (plus Amazon MSK in cloud divisions) for trading/asset-management real-time event streams.
* **JPMorgan Chase (JPMC):**
  * **Exabyte-Scale Hybrid Estate:** Massive private data centers + multi-cloud (heavily AWS).
  * **Core Stack:** **PySpark / Spark** + SQL for batch risk, fraud, and analytics; **Kafka** as the central nervous system for real-time payment rails and ML feature feeds; rapid enterprise shift toward **Apache Iceberg** and modern cloud lakehouses, increasingly layered with internal LLM/agentic tooling for legacy code refactoring and data governance.
* **Visa:**
  * **High-Throughput Clearing + Ultra-Low-Latency Fraud:** Heavy on-prem **Hadoop/CDP + Spark/PySpark** for massive batch clearing, settlement, and archival (actively retiring legacy **Talend** and Hive table patterns in favor of **PySpark + Iceberg**), paired with **Kafka**, Python/Java microservices, and Kubernetes for real-time transaction pipelines and fraud scoring.
* **Enterprise-Wide Supporting Staples Across Fortune 500:**
  * **Trino (Starburst):** Distributed SQL query engine for fast interactive BI queries directly over Iceberg/Hive/S3 without spinning up Spark clusters.
  * **Data Quality:** **Great Expectations**, **Soda**, **PyDeequ** (AWS's Spark DQ library), or **dbt tests**.
  * **Data Lineage & Discovery:** **OpenLineage** (open standard emitting Spark/Airflow lineage events), **DataHub** (originally LinkedIn), **Collibra**, or **Alation**.
  * **Legacy Tools Still Being Migrated Away From:** Talend, Informatica PowerCenter (migrating to IDMC or Spark/dbt), Ab Initio (still entrenched in ultra-high-throughput banking mainframes/clearing!), IBM DataStage, SSIS.

---

# Module 7: Your 30-Day Ramp-Up Playbook & Staff-Engineer Conversation Cheat Sheet

## How to Crush Your First Talend -> PySpark Migration Ticket at Visa

1. **Map the Cluster Environment First:** Find out your exact Spark version (`spark-submit --version`, likely 3.3 or 3.5), Iceberg catalog name/config, YARN queue names, Kerberos keytab conventions, and how your team packages Python dependencies (wheels + `venv-pack` tarball on HDFS).
2. **Deconstruct the Talend Job Before Writing Code:** Export/read the Talend job's `.item` XML or generated Java—list all inputs, outputs, `tMap` lookup sizes (broadcast candidates!), filter/reject rules, precision (`BigDecimal`), and downstream consumers.
3. **Write Pure, Modular PySpark + Local `pytest` Suite:** Separate I/O from business logic; use zero Python UDFs unless mathematically unavoidable; use `DecimalType` for every monetary column; build explicit quarantine output for rejects.
4. **Profile on Real Volume in QA via Spark UI:** Check `df.explain("formatted")` for unintended shuffles/BNLJs; inspect Spark UI Stages for skew, disk spill, GC > 10%, and output file sizes (aim for 128–512 MB files, never thousands of KB files).
5. **Prove Equivalence with Automated Reconciliation:** Run Shadow Mode against Talend and show stakeholders a clean reconciliation report (0 row diff, exact `SUM(amount)` parity, checksum match).

## 8 Questions That Instantly Signal Deep Mastery in Design Reviews

* *"Are we using Iceberg's `overwritePartitions` / `replaceWhere` for idempotency so a midnight rerun doesn't duplicate settlement records?"*
* *"What's the cardinality and size of that lookup table—can we explicitly `F.broadcast()` it to eliminate shuffling the 400 GB fact table?"*
* *"I noticed a Python UDF in the PR for currency formatting—if we swap it to native `F.when`/`F.regexp_replace`, we avoid the Py4J/Pickle JVM-to-Python boundary and get Tungsten Whole-Stage Codegen."*
* *"How are we handling Iceberg table maintenance—do we have scheduled `rewrite_data_files` compaction and `expire_snapshots` jobs so archival metadata doesn't bloat?"*
* *"Let's check the Parquet output file count—if this writes 2,000 tiny files per day on HDFS, we'll put pressure on the NameNode heap."*
* *"Is `spark.executor.memoryOverhead` sized for our off-heap/Python memory footprint so NodeManager doesn't SIGKILL containers with Exit Code 137?"*
* *"For that JDBC read from Oracle, let's bound `numPartitions` and push the `business_date` predicate down so we don't saturate OLTP connection pools."*
* *"Are all monetary calculations locked to `DecimalType(18, 4)` with null-safe joins (`eqNullSafe`) to match Talend's Java `BigDecimal` semantics?"*
