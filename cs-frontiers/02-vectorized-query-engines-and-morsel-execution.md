[← CS Frontiers Index](README.md) · Chapter 02 of 05

# 02. Vectorized Query Engines & Morsel-Driven Execution

> **Analytics performance is a CPU-architecture problem, not an I/O problem.** Classic tuple-at-a-time iterators burn 50–90% of CPU cycles on virtual dispatch, branch mispredictions, and instruction-cache misses. Modern engines reclaim two orders of magnitude by combining cache-resident **vectorized execution** (or Just-In-Time (JIT) pipeline fusion) with **morsel-driven parallelism** to saturate vector units and multi-socket memory bandwidth.

---

## 1. The Engineering Problem

Consider a trivial Structured Query Language (SQL) aggregation over 100 million rows:

```sql
SELECT sum(amount)
FROM orders
WHERE amount > 10;
```

The real work per row is one comparison and an occasional integer addition. A modern 3 GHz core sustaining 4+ Instructions Per Cycle (IPC) can chew through billions of rows per second. Yet classic relational engines built on Goetz Graefe's 1994 **Volcano iterator model** (PostgreSQL, MySQL, Oracle, classic SQL Server) often top out at tens of millions of rows per second per core.

In Volcano, every physical operator exposes one pull method, `next()`, returning a single tuple. The root pulls from its child down to the table scan, bubbling one row up the tree 100 million times.

```text
  Volcano Tuple-at-a-Time (100M rows × 3 ops = 300M calls)

  ┌────────────┐ next() ┌──────────┐ next() ┌──────┐
  │ Aggregate  │ ─────→ │ Filter   │ ─────→ │ Scan │
  │ sum(amt)   │ ←───── │ amt > 10 │ ←───── │ rows │
  └────────────┘ 1 row  └──────────┘ 1 row  └──────┘
  Per hop: indirect call + stack frame + cold L1i cache
```

This composable software pattern destroys modern Central Processing Unit (CPU) microarchitecture for four compounding reasons:

- **Virtual dispatch tax:** `next()` is an indirect call whose target varies per plan node. The compiler cannot inline it, branch target predictors miss, and stack-frame setup burns ~25–35 cycles wrapping ~2 cycles of math.
- **Branch mispredictions:** Modern cores speculate ahead of every `if`. A data-dependent filter (`amount > 10`) with 50% selectivity is a coin flip; each misprediction flushes ~100+ in-flight instructions, costing ~15–20 cycles.
- **L1 cache thrashing:** Stepping one row through an entire operator tree forces every operator's code and state to fight over a 32–48 KB Level-1 instruction and data cache (L1i/L1d). See [OS Fundamentals Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md) for cache-line and coherence mechanics.
- **Zero SIMD utilization:** Single Instruction, Multiple Data (SIMD) units execute one instruction across 4 to 16 contiguous values at once. Materializing one scalar tuple per call leaves 75–94% of every 256- or 512-bit vector register idle.

In the landmark MonetDB/X100 paper (Boncz, Zukowski, Nes, CIDR 2005), profiling MySQL on the Transaction Processing Performance Council analytics benchmark (TPC-H) Query 1 revealed a single arithmetic addition costing **~38 cycles** of interpreter machinery versus **~3 cycles** in a tight compiled loop—over 90% pure control-flow tax.

**Back-of-the-envelope math.** Assume 5 operators, 100M rows, and ~30 cycles of call/branch ceremony per `next()` hop on a 3 GHz core:

```text
  Volcano overhead:
  100M × 5 × 30 cycles = 15 × 10⁹ cycles ≈ 5.0 s

  Batched overhead (2,048 rows per vector):
  (100M ÷ 2,048) × 5 × 30 ≈ 7.3 × 10⁶ cycles ≈ 2.4 ms
```

Batching shrinks the interpretation tax by ~2,048×—from 5 seconds to 2.4 milliseconds—mirroring Kafka's `poll()` batches, Java Database Connectivity (JDBC) `fetchSize`, Redis pipelining, and LMAX Disruptor sequence ranges.

Five hardware latencies dictate every design choice that follows (typical 3 GHz x86 server; Dynamic Random-Access Memory (DRAM)):

| Hardware Resource | Typical Cost | Design Implication |
|---|---|---|
| L1 cache hit (32–48 KB) | ~4 cyc (~1.3 ns) | Size active vectors here |
| L2 cache hit (1–2 MB) | ~14 cyc (~5 ns) | Keep pipeline state hot |
| L3 cache hit (shared) | ~40–50 cyc | Avoid cross-core bounces |
| Local socket DRAM | ~80–100 ns (~300 cyc) | Stream sequentially |
| Remote NUMA DRAM | ~130–200 ns | Schedule socket-local |

Ultimately, every scan hits a physical ceiling: `scan_time ≥ bytes_scanned ÷ memory_bandwidth` (hundreds of GB/s per modern server socket). Vectorized engines actually reach this DRAM ceiling; Volcano engines stall 10–100× below it on their own interpreter.

---

## 2. The Mental Model in One Picture

Modern analytical engines split performance into two orthogonal axes: **vectors** make one core run at hardware speed, and **morsels** keep 100+ cores fed without skew or cross-socket memory storms.

```text
  Columnar Table → ~100K-row Morsels (NUMA-tagged)
  ┌────────────────────────────────────────────────────┐
  │ Morsel #17 (Socket 0) │ amount: [3, 14, 7, 22...]  │
  │ (~100,000 rows)       │ region: [EU, US, EU...]    │
  └──────────────────────────┬─────────────────────────┘
                             │ sliced into 2,048-row vecs
                             ▼
  Pinned Worker Core (runs pipeline to completion)
  ┌──────┐ 2K vec ┌────────┐ sel vec ┌──────┐ ┌──────┐
  │ Scan │ ─────→ │ Filter │ ──────→ │Probe │→│ Part │
  └──────┘        └────────┘(no copy)└──────┘ │ Agg  │
   1 call/vector; branchless SIMD loops       └──┬───┘
                                                 ▼
                                       [Pipeline Breaker]
                                       Merge / Final Out

  Socket 0 pulls S0 morsels; steals S1 only when S0 empty
```

Data stays **columnar** in memory so values of one attribute sit contiguously. Workers grab a **morsel** (~100K rows), slice it into L1/L2-sized **vectors** (~1,024–8,192 rows), and push each vector through every non-blocking operator in one pipeline before reaching a **pipeline breaker** (such as a hash-join build or sort).

---

## 3. How It Actually Works

### 3.1 Vectorized Execution: Cache Sizing, Selection Vectors & Encodings

Instead of row objects, operators exchange batches of contiguous column arrays paired with a **validity bitmap** (1 bit per row marking NULLs). Batch size is a cache calculation, not guesswork:

| Engine | Batch Name | Default Rows | Cache Target |
|---|---|---|---|
| DuckDB | `DataChunk` | 2,048 | L1 (8 KB per `int32` col) |
| Velox / Photon | `RowVector` | ~1,024–4,096 | L1 / L2 |
| DataFusion | `RecordBatch` | 8,192 | L2 |
| ClickHouse | `Block` | 65,409 | L2 / L3 + prefetch |

At 2,048 rows, one `int32` column occupies `2,048 × 4 B = 8 KB`. Several input columns, a selection vector, and an output column fit simultaneously inside a 48 KB L1 cache across the entire pipeline.

**Selection vectors (zero-copy filtering).** Filtering `amount > 10` does not allocate or copy surviving rows of every downstream column. Instead, the filter produces a tiny `uint16_t` array of matching indices—a **selection vector**—and downstream primitives read `col[sel[i]]`:

```text
  amount = [ 3, 14,  7, 22,  9, 18,  5, 11]  idx: 0..7
  price  = [10, 20, 30, 40, 50, 60, 70, 80]

  1. Filter(amount > 10) → sel = [1, 3, 5, 7], count = 4
  2. Sum(price, sel)     → price[1]+price[3]+price[5]+
                           price[7] = 20+40+60+80 = 200
```

Zero row objects are allocated and `price` is never copied. If selectivity drops very low (e.g., <5–10% survivors), the engine dynamically compacts ("gathers") surviving values into a dense vector so later kernels avoid sparse memory jumps.

**Branchless primitives.** Each operator dispatches once per vector into pre-compiled, type-specialized C++ template or Rust generic kernels. To eliminate the 50%-selectivity branch misprediction cliff, selection-vector builders turn control dependencies into arithmetic data dependencies (predication):

```c
// Branchless filter: flat throughput at any selectivity
int filter_gt(const int32_t* col, int n,
              int32_t k, uint16_t* sel) {
    int found = 0;
    for (int i = 0; i < n; i++) {
        sel[found] = (uint16_t)i;  // unconditional write
        found += (col[i] > k);     // +0 or +1, no branch
    }
    return found;
}
```

**Compressed vectors & late materialization.** Real engines avoid decoding compressed columns until absolutely necessary:

- **Constant vectors:** Literals or broadcast join keys store 1 value logically repeated across all 2,048 slots.
- **Dictionary & Run-Length Encoding (RLE) vectors:** Repeated strings stay encoded as compact integer dictionary codes; filters and group-by hashes operate on small integers and defer string materialization to final projection (mirroring on-disk `LowCardinality` columns in [Database Internals Masterclass](../reading-docs/03-database-internals-masterclass.md)).
- **Lazy / unified vectors:** DuckDB's unified vector format lets every kernel accept flat, constant, or dictionary inputs cleanly; Meta Velox uses lazy vectors so columns referenced only after selective filters are never loaded for filtered-out rows.

### 3.2 SIMD Kernels & Apache Arrow Zero-Copy Layout

A SIMD register treats 128 bits (ARM NEON / x86 Streaming SIMD Extensions (SSE)), 256 bits (Advanced Vector Extensions 2 (AVX2)), or 512 bits (AVX-512) as parallel **lanes**. Theoretical lane speedup is `register_bits ÷ element_bits` (8× for `int32` on AVX2, 16× on AVX-512, 4× on NEON; practical gains land at 2–8× after loads, masks, and scalar tails).

```text
  AVX2 256-bit register = 8 lanes of int32

  a: │  3 │ 14 │  7 │ 22 │  9 │ 18 │  5 │ 11 │
  k: │ 10 │ 10 │ 10 │ 10 │ 10 │ 10 │ 10 │ 10 │
     ───────── 1 vector compare (~1 cyc) ─────
  m: │  0 │ -1 │  0 │ -1 │  0 │ -1 │  0 │ -1 │ (mask 0xAA)

  Mask 0xAA drives compressed-store → writes [1, 3, 5, 7]
```

Five SIMD primitives cover nearly all analytical workloads:

| SIMD Verb | Hardware Operation | Engine Use Case |
|---|---|---|
| Arith / Compare | Lanewise `+ × >` → mask | Filters, arithmetic |
| Mask + Blend | Select lane by bitmask | `CASE WHEN`, NULLs |
| Compress / Expand | Pack active lanes densely | Selection vectors |
| Gather | Load N lanes via N indices | `col[sel[i]]`, probes |
| Horizontal Reduce | Collapse lanes to scalar | `SUM`, `MIN`, `MAX` |

Engines obtain SIMD through four paths: (1) **auto-vectorization** of clean branchless loops (DuckDB's default for x86/ARM portability), (2) **hand-written intrinsics** where compilers fall short—string search, hash probing, compression (ClickHouse ships NEON Zstandard (ZSTD) decompression ~2.3× faster, SIMD substring ~1.5× faster, and delta decoding 1.5–5× faster), (3) **portable SIMD libraries** like Google Highway with runtime CPU dispatch, and (4) Java's incubating **Vector API** (`jdk.incubator.vector`, still waiting on Project Valhalla value types). On modern hardware, historical Skylake AVX-512 frequency throttling is gone: Intel Ice Lake+, AMD Zen 4/5 (native 512-bit datapath on Zen 5), Intel AVX10, and ARM Scalable Vector Extension 2 (SVE2) on AWS Graviton4 make wide SIMD mainstream across both x86 and ARM.

**Apache Arrow zero-copy memory layout.** The modern ecosystem standardized on Apache Arrow as its shared columnar wire and in-memory format so C++, Rust, Python, Go, and Java exchange batches with zero serialization:

```text
  Arrow String Column: ["EU", NULL, "US"] (64B aligned)

  Validity Bitmap : [ 1, 0, 1 ]          (1 bit / row)
  Offsets Buffer  : [ 0, 2, 2, 4 ]       (int32 byte idx)
  Values Buffer   : [ 'E','U','U','S' ]  (flat UTF-8)
```

Because buffers are 64-byte aligned and flat, SIMD kernels consume Arrow arrays straight out of shared memory, across Foreign Function Interface (FFI) boundaries, or over the network via **Arrow Flight** (columnar Remote Procedure Call (RPC)) and **Arrow Database Connectivity (ADBC)**.

### 3.3 Push Pipelines vs Data-Centric LLVM JIT Compilation

Classic Volcano *pulls* from the root. Most modern vectorized engines—DuckDB, ClickHouse's processors Directed Acyclic Graph (DAG), and Velox drivers—instead **push** vectors source-to-sink through a **pipeline** until hitting a **pipeline breaker** (an operator that must consume all input before emitting any output: hash-join build, sort, or final aggregation). Push execution centralizes scheduling for morsel dispatch and asynchronous I/O. (Apache DataFusion is a notable pull exception, composing Rust async streams on Tokio.)

```text
  SELECT r.name, sum(o.amount) FROM orders o
  JOIN regions r ON o.rid = r.id WHERE o.amount > 10
  GROUP BY r.name

  P1: Scan regions ──→ Build Hash Table  ← Breaker ends P1
  P2: Scan orders ──→ Filter ──→ Probe HT
                  ──→ Partial Aggregate  ← Breaker ends P2
  P3: Merge Partial Aggregates ──→ Output
```

**The rival paradigm: Data-Centric Query Compilation.** Rather than amortizing interpretation overhead, Thomas Neumann's **HyPer** (VLDB 2011) abolished it. HyPer walks each pipeline and emits **LLVM Intermediate Representation (IR)** fusing every non-breaking operator into one loop so each tuple stays in CPU registers from scan to pipeline breaker without materializing intermediate vectors:

```text
  HyPer / Umbra generated loop for P2 (lives in registers)

  for i in 0..morsel_len:
      a = orders.amount[i]
      if a > 10:                    // inlined filter
          h = hash(orders.rid[i])   // inlined hash probe
          e = HT.lookup(h)
          if e != null:
              e.group.sum += a      // inlined aggregate
```

Pure compilation hits two snags: LLVM optimization can take hundreds of milliseconds on complex queries (disastrous for 20 ms dashboards), and crashes inside anonymous machine code are brutal to debug. Neumann's successor **Umbra** (commercialized as **CedarDB**) solved compile latency with **adaptive tiered execution**: start immediately via a bytecode interpreter or microsecond "Flying Start" baseline code generator, and promote only long-running pipelines to LLVM-optimized code in the background.

**The VLDB 2018 verdict & modern hybridization.** Kersten, Leis, Neumann et al. built both models in one engine and proved they land **within ~2× of each other** across most workloads:

| Dimension | Vectorized (Interpret) | Compiled (LLVM JIT) |
|---|---|---|
| Startup latency | Zero (immediate) | ms–100s ms (or tiered) |
| Tight math chains | Good (L1 round-trips) | Best (register fusion) |
| Cache-miss joins | Best (batch MLP loads) | Good (needs prefetch) |
| Adaptivity / debug | Per-batch, normal stacks | Frozen code, harder |

Why does vectorization win on memory-bound hash joins? A hash probe misses cache on nearly every tuple; a vectorized probe issues a batch of independent loads, letting the out-of-order CPU overlap dozens of DRAM stalls via **Memory-Level Parallelism (MLP)**. Compiled loops stall on one tuple's dependency chain unless they inject software prefetching. Consequently, modern engines **hybridize**: vectorized leaders like ClickHouse selectively JIT-compile hot arithmetic expressions (`compile_expressions`) and regular expressions via LLVM while keeping 95% of the engine vectorized.

### 3.4 Morsel-Driven Parallelism & NUMA-Aware Work Stealing

Volcano-era engines parallelized queries via plan-time **Exchange operators**—cloning the plan into `N` static partitions with shuffle queues between them. On modern servers with 96–192 cores per socket (AWS Graviton4, AMD EPYC) across multiple Non-Uniform Memory Access (NUMA) sockets—and even single-socket chiplet Sub-NUMA Clustering across Core Complex Dies (CCDs)—static plans fail in three ways:

1. **Fixed Degree of Parallelism (DOP):** `N` is frozen at start; arriving high-priority queries cannot reclaim cores mid-flight.
2. **Skew causes stragglers:** Splitting 100M rows into 32 static chunks of 3.125M rows means one hot join key leaves 31 cores idle waiting on one straggler.
3. **NUMA-blind traffic:** Remote DRAM reads cost 1.5–2× local latency and saturate inter-socket links (Intel Ultra Path Interconnect (UPI) / AMD Infinity Fabric).

Leis, Boncz, Kemper, and Neumann (SIGMOD 2014) replaced static exchange with **morsel-driven parallelism** in five moves:

1. **Pinned thread-per-core pool:** Spawn one worker thread per hardware core at startup; queries never create or destroy threads.
2. **Two granularities:** Split input into **morsels** (~100K rows) for *scheduling*, and slice each morsel into **vectors** (~2K rows) for *execution*.
3. **Run-to-completion:** A worker drives one morsel through the entire pipeline into thread-local state—zero cross-thread handoffs, hot L1/L2 caches.
4. **NUMA-local preference + work stealing:** Tag every morsel with the socket holding its memory pages. Workers pull local morsels first and **steal** remote morsels only when their socket's queue runs dry.
5. **Per-morsel elasticity:** Schedulers adjust query concurrency or cancel queries between morsel grabs instantaneously.

```text
           Shared Pipeline P2 Morsel Queue
  ┌────┬────┬────┬────┬────┬────┬────┬────┐
  │ m1 │ m2 │ m3 │ m4 │ m5 │ m6 │ m7 │ .. │ (socket tag)
  │ S0 │ S0 │ S1 │ S0 │ S1 │ S1 │ S0 │    │
  └────┴────┴────┴────┴────┴────┴────┴────┘

  Socket 0 Cores               Socket 1 Cores
  ┌──────────────────┐         ┌──────────────────┐
  │ Pull S0 first;   │ ←─UPI─→ │ Pull S1 first;   │
  │ steal S1 if idle │  links  │ steal S0 if idle │
  └────────┬─────────┘         └────────┬─────────┘
     Local DRAM (~90ns)           Local DRAM (~90ns)
```

**Worked skew math.** On 100M rows across 32 cores, static partitioning creates 32 partitions of 3.125M rows. Morsels of 100K rows create **1,000 morsels** (~31 per core). If one region of data runs slow, idle neighbors drain the remaining queue; worst-case straggler imbalance drops from 3.125M rows to 100K rows—a **~30× tighter tail bound** from work granularity alone.

---

## 4. In Production & Live Inspection

The defining architectural shift of the mid-2020s is **composable execution**: Arrow provides the memory contract, Substrait serializes plans, and reusable native C++/Rust vectorized libraries sit beneath JVM-era coordinators.

```text
  Coordinators:  Spark SQL      Presto / Trino   Apps/BI
                     │                 │            │
                     ▼                 ▼            ▼
  ┌────────────────────────────────────────────────────┐
  │  Apache Arrow Zero-Copy Columnar Memory & Flight   │
  └──────┬──────────────────┬──────────────────┬───────┘
         ▼                  ▼                  ▼
    Meta Velox         DataFusion       Photon (C++) /
    (C++ lib)          (Rust + Arrow)   DuckDB /
    → Presto C++       → InfluxDB 3     ClickHouse
    → Apache Gluten    → Apache Comet   (native formats,
    → NVIDIA cuDF      → dbt Fusion      Arrow at edges)
```

- **DuckDB:** In-process Online Analytical Processing (OLAP) with a push-based vectorized executor (2,048-row `DataChunk`), 122,880-row storage groups (= 60 vectors) acting as morsels, and asynchronous I/O.
- **ClickHouse:** SIMD-heavy vectorized interpreter (65,409-row blocks, 8,192-row granule ranges scheduled on a processors DAG) paired with selective LLVM JIT for expression fusion and regexes; see [Database Internals Masterclass](../reading-docs/03-database-internals-masterclass.md) for its `MergeTree` storage layout.
- **Meta Velox:** Reusable C++ vectorized execution library (lazy vectors, adaptive filter reordering, dictionary preservation) accelerating Meta's Presto C++ ("Prestissimo"), Spark via **Apache Gluten** (~3× geometric-mean TPC-H/TPC-DS gains over JVM Spark), and GPU execution via NVIDIA cuDF.
- **Apache DataFusion:** Extensible Rust + Arrow query engine (8,192-row `RecordBatch`, Tokio work-stealing streams, dynamic filters) powering InfluxDB 3, dbt's Fusion engine lineage, and Spark via **Apache Comet**.
- **Databricks Photon, Snowflake & Compiled Engines:** Databricks Photon (C++ vectorized inside JVM Spark tasks over Java Native Interface (JNI)) chose interpreted vectors over codegen for fleet observability and per-batch ASCII/no-NULL adaptivity (2–8× speedups). Snowflake runs vectorized columnar micro-partition pipelines; Polars ships a morsel-driven Rust streaming engine; Tableau's Hyper and CedarDB lead the compiled-query camp.

**Live Inspection 1 — DuckDB `EXPLAIN ANALYZE` (pipelines & timings):**

```sql
PRAGMA enable_profiling = 'query_tree';
EXPLAIN ANALYZE
SELECT r.name, sum(o.amount)
FROM orders o JOIN regions r ON o.rid = r.id
WHERE o.amount > 10
GROUP BY r.name;
-- Inspect: Operator timings, actual row counts per vector
-- stage, and HASH_JOIN build vs probe pipeline breaks.
```

**Live Inspection 2 — Linux `perf stat` (diagnose CPU vs memory bound):**

```bash
# Measure IPC, branch mispredicts, L1i & NUMA misses
perf stat -e cycles,instructions,branches,branch-misses,\
L1-icache-load-misses,LLC-load-misses,node-load-misses \
  duckdb -c "SELECT sum(amount) FROM 'orders.parquet' \
             WHERE amount > 10;"
```

Healthy vectorized scans show **IPC > 2.0**, **branch-miss rate < 1%**, and negligible `L1-icache-load-misses` (confirming tight hot loops). High `branch-misses` points to an unpredicated filter; high `node-load-misses` reveals cross-socket NUMA thrashing.

**Live Inspection 3 — ClickHouse pipeline parallelism & JIT checks:**

```sql
EXPLAIN PIPELINE
SELECT region, sum(amount) FROM orders
WHERE amount > 10 GROUP BY region;
-- Shows MergeTreeReadTask streams → Filter → Aggregating

-- Verify LLVM expression JIT & SIMD granule throughput
SELECT query_duration_ms, read_rows,
       ProfileEvents['CompileExpressionsCount'] AS jit_cnt
FROM system.query_log
WHERE type = 'QueryFinish'
ORDER BY event_time DESC LIMIT 5;
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Why JVM-only execution hit a ceiling.** Spark's Project Tungsten (off-heap binary memory) and whole-stage codegen (compiling pipelines to Java via Janino) pushed the Java Virtual Machine (JVM) far, but ran into four walls: (1) HotSpot refuses to JIT-compile huge generated methods (bytecode limits trigger fallbacks on wide queries), (2) megamorphic virtual dispatch resists inlining, (3) object headers and Garbage Collection (GC) pauses add overhead native columnar buffers avoid, and (4) explicit SIMD remains incubating. Keeping JVM engines as coordinators while delegating execution to native C++/Rust (Photon, Gluten, Comet, Presto C++) became the industry consensus.

**When NOT to use vectorized columnar execution:**

- **Point-lookup Online Transaction Processing (OLTP):** Queries like `SELECT * FROM users WHERE id = 42` want a row-oriented B-tree page fetch. Reading 2,048-row vectors or decompressing 64K-row column blocks wastes 100× the I/O and CPU.
- **Ultra-wide row projections (`SELECT *` on 200+ columns):** Stitching hundreds of separate column vectors back into wide output rows erodes columnar locality.
- **Sub-millisecond queries under eager JIT:** Paying 80 ms of LLVM optimization to speed up a 5 ms scan is a net loss unless you use tiered compilation or pure vectorized interpretation.
- **Blind GPU offloading:** Graphics Processing Units (GPUs) offer ~10× DRAM bandwidth, but shipping cold data across the PCI Express (PCIe) bus often costs more than running the scan on CPU. GPUs shine when hot datasets stay resident on-device or per-byte compute is heavy.
- **Premature scale-out:** Distributed shuffles and consensus carry steep network and coordination overhead. Saturate a single 96–192 core box's memory bandwidth before adding a cluster.

**Production Triage Matrix:**

| Symptom | Root Cause | Remediation |
|---|---|---|
| IPC < 1.0 on 50% filter | Branched `if` thrashing predictor | Branchless predication / SIMD mask |
| 63 idle cores, 1 busy | Static partition or hot join key | Smaller morsels + skew salting |
| 40% slower on 2 sockets | Remote NUMA DRAM flooding UPI | Pin threads; NUMA-local morsels |
| OOM on huge `GROUP BY` | Thread-local HT × 128 cores | Radix-partitioned / spilling agg |

---

## 6. 60-Second Cheat Sheet

- **Volcano's fatal flaw:** Tuple-at-a-time `next()` burns 50–90% of CPU cycles on indirect calls, branch mispredicts, L1i misses, and scalar execution (MonetDB/X100: ~38 vs ~3 cycles/add).
- **Vectorization amortizes dispatch ~2,000×:** Passing 1,024–8,192 contiguous column values per call fits active working sets in L1/L2 cache and unlocks 4–16× SIMD lane parallelism (AVX2, AVX-512, NEON, SVE2).
- **Selection vectors + branchless loops eliminate copy & branch cliffs:** Filters output matching index arrays without copying downstream columns; predicated `found += (col[i] > k)` removes 50%-selectivity mispredict spikes.
- **Late materialization keeps data compressed:** Constant, dictionary, and RLE vectors let predicates and hashes operate on compact integer codes before decoding strings.
- **Vectorized vs LLVM JIT land within ~2× (VLDB 2018):** Compiled fusion wins register-bound arithmetic; vectorized batches win memory-bound joins via overlapping DRAM loads (MLP). Modern engines hybridize both.
- **Morsels solve many-core NUMA scheduling (SIGMOD 2014):** Pinned workers pull ~100K-row NUMA-local morsels, run entire pipelines to completion, and work-steal remotely only when idle—cutting straggler skew by ~30× over static exchange.
- **Arrow unifies the modern stack:** Zero-copy 64-byte-aligned columnar buffers connect JVM coordinators (Spark, Presto) to native vectorized engines (Velox/Gluten, DataFusion/Comet, Photon) alongside standalone leaders (DuckDB, ClickHouse, CedarDB).

---

**Previous:** [01. Modern Consensus: Calvin & Flexible Paxos](01-modern-consensus-calvin-and-flexible-paxos.md) | **Index:** [CS Frontiers](README.md) | **Next:** [03. Virtual Actors: Microsoft Orleans & Ray](03-virtual-actors-orleans-and-ray.md)
