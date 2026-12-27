# External Memory and Cache-Oblivious Algorithms

> **Where this sits.** Twenty-fourth document in **Advanced-Algorithms**,
> Part 5. Doc 22 ([Advanced Trees and Succinct
> Structures](22-Advanced-Trees-and-Succinct-Structures.md)) *used* the
> external-memory model to justify one number — the B-tree node is one page.
> This document owns the model itself: what it assumes, what it forbids, and
> the three lower bounds you can derive on a whiteboard in ten minutes
> (scan, sort, search). Then it takes the model somewhere doc 22 did not:
> the **cache-oblivious** world, where you hit the same optimal I/O bounds
> **without knowing the block size or the cache size at all**.
>
> **This doc owns:** the DAM model stated honestly, with the Aggarwal–Vitter
> **sorting lower bound derived from a counting argument**; **external merge
> sort** with the full buffer arithmetic and the `M²/B` frontier; the
> `Ω(log_B N)` **search** bound; the **ideal-cache model**, its tall-cache
> assumption and the two lemmas that make obliviousness legal; the **van Emde
> Boas layout** and **funnelsort** with its k-merger sizing; **matrix multiply
> and transpose**, tiled versus oblivious, against Hong–Kung; and the
> practical layer — prefetching, false sharing, **SoA versus AoS** — with the
> `perf`, `cachegrind` and `iostat` recipes that check model against machine.
>
> **Cross-links.** The hardware side — MESI, cache line ownership,
> prefetcher behaviour, `perf c2c` — is
> [OS-Fundamentals · CPU Caches and
> Prefetching](../../System-Design/OS-Fundamentals/01-CPU-Caches-and-Prefetching.md).
> Pages, TLB reach and huge pages are
> [OS-Fundamentals · Memory, TLB and
> Paging](../../System-Design/OS-Fundamentals/02-Memory-TLB-and-Paging.md).
> The device underneath — page cache, writeback, NVMe queues, `fio` — is
> [OS-Fundamentals · Storage, Filesystems and
> IO](../../System-Design/OS-Fundamentals/07-Storage-Filesystems-and-IO.md)
> and [io_uring and Async
> IO](../../System-Design/OS-Fundamentals/09-io_uring-and-Async-IO.md).
> The most famous modern application of exactly this model is
> [FlashAttention](../../LLM-Engineering/05-Systems-GPU/03-flashattention.md),
> which is tiled matrix work against GPU SRAM as `M`. On-disk vector indexes
> that live and die by I/Os per query are
> [15 Billion-Scale and DiskANN](../Part-3-Search-and-Indexing/15-Billion-Scale-and-DiskANN.md).
>
> **Punchline:** big-O counts instructions, and instructions have been free
> since roughly 2003. The only currency that still buys anything is **data
> movement**. Count block transfers instead of operations and a pile of
> apparently unrelated engineering folklore — why the B-tree won, why
> columnar formats won, why your Spark job spills, why the recursive matmul
> in the textbook is 60× slower than OpenBLAS — collapses into one theorem
> and two constants.

---

## 1. The felt problem: six symptoms, one missing model

Every one of these has been diagnosed as "we need a bigger box". Not one of
them is.

```
  SYMPTOM                                WHAT IS ACTUALLY WRONG
  ══════════════════════════════════════════════════════════════
  1. The nightly sort of 2 TB of events
     takes 6 h. You double the RAM.        passes = f(log of the
     It takes 5 h 40 m.        → §5, §6    ratio); doubling M
                                           moved a logarithm

  2. EXPLAIN says "external merge
     Disk: 4.2 GB". Raising work_mem       you crossed the
     8× makes it vanish and the query      one-pass/two-pass
     is 3× faster.             → §6        frontier at M²/B

  3. Two loops, same instruction count,
     8× different wall time. The only      one walks the array
     difference is `i` and `j` swapped.    with stride 1, the
                               → §11       other with stride n

  4. `iostat` reports 40 GB read for a
     1 GB table scan.          → §4, §13   you asked for 400-byte
                                           rows, the device
                                           answered in 4 KB pages

  5. Adding a thread makes the counter
     slower. It is not a lock.  → §12      two hot fields share
                                           one 64-byte line

  6. The textbook cache-oblivious matmul
     you wrote runs at 1% of peak, and     obliviousness buys
     the "naive" MKL call is 60× faster.   asymptotics, not
                               → §11       registers or prefetch
```

Symptoms 1, 2 and 4 are the **external-memory model**: the data does not fit
in the fast level and the cost is traffic between levels. Symptoms 3, 5 and 6
are the **same model one level up**, where "disk" is DRAM and "memory" is L2.
One model, instantiated at every boundary in the machine.

> **Key idea.** A modern server can execute roughly 10^10 instructions per
> core-second and can pull roughly 10^8 cache lines per core-second from
> DRAM. Instructions are 100× cheaper than the data they operate on. An
> algorithmic model whose unit of cost is the instruction is measuring the
> wrong thing by two orders of magnitude — and by five if the level below is
> an SSD.

---

## 2. The idea in one picture: every level plays the same game

The hierarchy is not six different problems. It is one problem — "fast small
thing in front of slow big thing, transfers happen in fixed-size chunks" —
repeated with different constants.

```
   THE SAME (M, B) GAME AT SIX SCALES     (numbers Sept 2026)

   level        M (capacity)   B (transfer)   miss cost
   ─────────────────────────────────────────────────────
   registers    ~1 KB          8 B            1 cyc
   L1d          48 KB          64 B           ~4 cyc
   L2           1–2 MB         64 B           ~14 cyc
   L3 / LLC     32–512 MB      64 B           ~50 cyc
   DRAM         0.5–6 TB       64 B (line)    ~250 cyc
                               4 KB (page)
   NVMe SSD     2–60 TB        4 KB–1 MB      ~75 µs
   object store ~∞             8–16 MB        ~30 ms
   ─────────────────────────────────────────────────────
   each row: "M items fit; one transfer moves B items"
   tuned for exactly ONE row  =  cache-AWARE
   optimal on ALL rows, no constants  =  OBLIVIOUS (§8)
```

Two readings of that table are worth stating out loud.

**Every level has its own `B`, and they differ by five orders of
magnitude** — 64 bytes at L1, 16 megabytes at S3. Code that batches at 64 B
is random access at the S3 level; code that batches at 16 MB is 262,144×
over-fetching at the L1 level. There is no single good constant, which is
exactly why the cache-oblivious idea exists.

**The TLB is a level people forget** — its `B` is one page-table entry and
its `M` is the entry count, so a 4096-entry data TLB with 4 KB pages reaches
only 16 MB before every access risks a page walk
([TLB and paging](../../System-Design/OS-Fundamentals/02-Memory-TLB-and-Paging.md)).
**And miss cost is not the only asymmetry — bandwidth is.** An NVMe read at
75 µs is ~300,000 cycles, but a 3.3 M IOPS device can have hundreds in
flight; latency-bound and bandwidth-bound external algorithms are tuned
differently, and §6 turns that into a buffer-size decision.

> **Java dev note.** You already tune two of these rows without calling them
> that. `-XX:+UseTransparentHugePages` changes the TLB row's `B` from 4 KB
> to 2 MB. Netty's `PooledByteBufAllocator` chunk size (16 MiB default,
> `io.netty.allocator.maxOrder`) and Kafka's `log.segment.bytes` (1 GiB) are
> both somebody choosing `B` for a level of the hierarchy. Every one of
> those knobs is a `B` in this document's algebra.

---

## 3. The model, stated so you could implement a simulator

The **external-memory model**, also called the **I/O model** or the **DAM
model** (Disk Access Machine), is from Aggarwal and Vitter, *The
Input/Output Complexity of Sorting and Related Problems*, CACM 31(9), 1988.
It is deliberately brutal.

```
  ┌───────────────── the machine ──────────────────┐
  │   CPU  ── free ──►  internal memory: M items   │
  │                     ┌──┬──┬──┬──┬──┬──┐        │
  │                     │  │  │  │  │  │  │  M/B   │
  │                     └──┴──┴──┴──┴──┴──┘ blocks │
  │                 1 I/O    ▲       │   1 I/O     │
  │              (read a     │       ▼  (write a   │
  │               block)  ┌──┴───────────┐ block)  │
  │                       │ external mem │         │
  │                       │  N items     │         │
  │                       └──────────────┘         │
  └────────────────────────────────────────────────┘

    cost(algorithm) = number of block transfers
    everything the CPU does inside memory is FREE
```

The parameters, and the discipline of keeping them in **items**, not bytes:

- `N` — problem size in items (records, keys, elements).
- `M` — items that fit in fast memory. `M/B` is "how many blocks fit", and
  it is the base of every logarithm in this document.
- `B` — items moved by one transfer. A 4 KB page holding 32-byte records has
  `B = 128`. A 64-byte cache line of `long` has `B = 8`.
- `Θ(·)` (Theta) — a tight bound, upper and lower. `Ω(·)` (Omega) — a lower
  bound only. `O(·)` — an upper bound only.

**Two variants, and the difference is the whole second half of this doc:**

| Variant | Who chooses evictions | Knows `B`, `M`? |
|---|---|---|
| Cache-aware (external memory) | the algorithm | yes, explicitly |
| Cache-oblivious (ideal cache) | the hardware / OS | no |

A cache-aware algorithm calls `read(block)`/`write(block)` itself — a
database buffer pool. A cache-oblivious one just touches memory, lets the
replacement policy do what it likes, and must be optimal *anyway* (§8).

**The three canonical bounds.** Everything else in the literature is a
corollary of these:

| Problem | RAM model | I/O model |
|---|---|---|
| Scan / permute-known | `Θ(N)` | `Θ(N/B)` |
| Sort | `Θ(N log N)` | `Θ((N/B)·log_(M/B)(N/B))` |
| Search (comparison) | `Θ(log N)` | `Θ(log_B N)` |
| Search (predecessor, dynamic) | `Θ(log N)` | `Θ(log_B N)` |

Write `sort(N)` for `(N/B)·log_(M/B)(N/B)` — the literature does, and it
keeps later formulas readable.

**Read the sort row as:** sorting costs one scan, multiplied by the number
of times you must reduce the run count by a factor of `M/B`.

- `log_(M/B)(N/B)` — logarithm in base `M/B`, i.e. "how many merge passes".
- The base being `M/B` and **not** `M` is the single most important detail
  in the formula, and §6 shows exactly where it comes from: you need one
  buffer per input stream, so the fanout is blocks-that-fit, not
  items-that-fit.

> **Key idea — the model's honesty clause.** "CPU work is free" was true in
> 1988 and is false in 2026 for anything running on NVMe. §6 works a 1 TB
> sort where the model predicts 286 seconds of I/O and the machine spends
> 540 seconds in the comparison function. The model still tells you the
> *shape* of the algorithm; it stops telling you the runtime the moment your
> device delivers more bytes per second than your core can compare.

---

## 4. Scanning: the trivial bound and the constant that eats you

**The bound.** Reading `N` items laid out contiguously requires touching
`N/B` blocks, and you cannot do better because you must look at every item:
`Θ(N/B)`. Two lines of proof, and it is still the most violated bound in
production.

**The violation is called read amplification.** You want 400-byte rows
scattered across a 1 GB table; the device speaks 4 KB; you read 4096 bytes
per 400 wanted. That is symptom 4 from §1:

```
  bytes_moved            B · (items touched)
  ─────────── =  amp  =  ───────────────────
  bytes_wanted           (bytes actually used)

  random 400 B rows, 4 KB pages:  amp = 4096/400 = 10.2×
  same rows, clustered 10/page:   amp = 4096/4000 = 1.02×
```

**Read it as:** amplification is the ratio of what the device moved to what
your code consumed; clustering related items into the same block is the only
thing that lowers it.

- `amp` — read amplification, dimensionless. Its write-side twin drives LSM
  compaction cost in doc 22.

**The constant inside `Θ(N/B)` is a factor of 100 on real devices.** The
model says a scan is a scan. The device disagrees, because `B` is not one
number but a *request size* you choose:

| Request size | NVMe Gen5 read | Effective rate |
|---|---|---|
| 4 KB random, QD1 | ~75 µs each | ~53 MB/s |
| 4 KB random, QD256 | 3.3 M IOPS | ~13 GB/s |
| 128 KB sequential | pipelined | ~13–14 GB/s |
| 1 MB sequential | pipelined | ~14 GB/s |

(Micron 9550-class Gen5 drive, as of September 2026.)

The lesson that survives to every layer: **`N/B` I/Os only become fast if the
I/Os are issued deep or issued big.** A single-threaded, synchronous, 4 KB
scan on a 14 GB/s device achieves 0.4% of it — a queue-depth problem, not an
algorithms one
([io_uring](../../System-Design/OS-Fundamentals/09-io_uring-and-Async-IO.md)).

> **Java dev note.** `Files.newInputStream` with an 8 KB `BufferedInputStream`
> is a QD1, 8 KB scanner: on the drive above it will read at well under
> 1 GB/s no matter how many cores you have. The fixes, in ascending order of
> effort: a 1–4 MB `ByteBuffer` with `FileChannel.read`; `MemorySegment.map`
> from the FFM API (final since JDK 22, so it is safe to use on JDK 25 LTS
> and JDK 26) to escape the 2 GB `MappedByteBuffer` limit; or real async
> depth via `io_uring` through a native binding. The algorithm's `N/B` did
> not change — the constant did, by 20×.

---

## 5. Sorting: deriving the lower bound with a counting argument

This is the derivation worth being able to reproduce. It is a counting
argument in four steps and it explains why the base of the logarithm is
`M/B`.

**Setup.** The input is `N` items in `N/B` blocks on disk. The algorithm is
comparison-based: the only way it learns about order is by having items
simultaneously in memory and comparing them. Define the algorithm's
knowledge as the set of input permutations still consistent with everything
it has seen. It starts knowing nothing (all `N!` orderings possible) and
must finish knowing everything (one ordering).

**Step 1 — what one input operation can teach you.** An input reads `B`
items into a memory already holding up to `M` items.

```
  new knowledge from one read
  ═══════════════════════════════════════════════
  (a) how the B arriving items interleave with the
      M already resident:   ≤ C(M,B)  ways
  (b) the order WITHIN the arriving block: ≤ B!,
      but ONLY the first time that block is read —
      after that the algorithm wrote it, so it
      already knows the order
```

**Step 2 — the budget inequality.** With `t` input operations total, and
`N/B` first-time reads of original input blocks:

```
   (B!)^(N/B)  ·  C(M,B)^t   ≥   N!
```

**Read it as:** the total number of orderings the algorithm could possibly
distinguish, given `t` I/Os, must be at least the number of orderings it has
to be able to tell apart; otherwise two different inputs produce the same
execution and one of them comes out unsorted.

- `C(M,B)` — binomial coefficient, "M choose B": the number of ways `B` new
  items can interleave into `M` resident ones.
- `t` — the number of input operations; output operations teach nothing, so
  bounding inputs bounds total I/Os within a factor of 2.

**Step 3 — take logarithms and use two standard estimates.**

```
  log2(N!)      ≈  N·log2 N − N·log2 e        (Stirling)
  log2((B!)^(N/B)) ≈ (N/B)·B·log2 B  =  N·log2 B
  log2(C(M,B))  ≤  B·log2(e·M/B)     ≈  B·log2(M/B)
```

Substituting into step 2 and dropping the lower-order `log2 e` terms:

```
   N·log2 B  +  t·B·log2(M/B)   ≥   N·log2 N

   t·B·log2(M/B)  ≥  N·( log2 N − log2 B )  =  N·log2(N/B)

                    N       log2(N/B)         N
   ⇒        t  ≥   ───  ·  ──────────   =    ───·log_(M/B)(N/B)
                    B       log2(M/B)         B
```

**Read it as:** you need at least one scan's worth of I/Os multiplied by the
number of times you can divide `N/B` by `M/B` before reaching 1 — i.e. the
number of merge passes is not an implementation detail, it is a theorem.

**Step 4 — the bound is tight.** §6's external merge sort achieves exactly
this, so sorting in the I/O model is `Θ((N/B)·log_(M/B)(N/B))`. Aggarwal and
Vitter proved both halves in the 1988 paper; the permutation problem has the
same bound except in the degenerate regime where `N/B` I/Os of pure moving
is cheaper, which is why "permuting is as hard as sorting" in external
memory but not in RAM.

### 5.1 The number that makes this practical, not theoretical

Plug in real values and the logarithm nearly vanishes:

```
  N = 10^10 records (1 TB of 100-byte rows)
  M = 8 GB / 100 B  = 8·10^7 records
  B = 1 MB  / 100 B = 10^4 records

  N/B   = 10^6           M/B = 8000
  log_(M/B)(N/B) = log(10^6)/log(8000) = 13.8/9.0 = 1.54
                                          → ceil = 2 passes
```

**Read it as:** for a terabyte on a mid-size box, the "log factor" in the
sort bound is the integer 2. Sorting is scanning, twice.

> **Key idea.** In external memory the sorting logarithm is a small integer,
> almost always 1, 2 or 3. That is why external algorithm design is not
> "avoid sorting" but "**get to two passes and stop**". Every trick in §6 —
> bigger runs, higher fanout, compression — exists to keep that integer from
> becoming 3.

The frontier where the integer flips from 1 to 2 is worth memorising:

```
  one merge pass suffices  ⇔  N  ≤  M · (M/B)  ≈  M² / B

  M = 8 GB,  B = 1 MB   →   M²/B = 64 TB
  M = 512 MB, B = 1 MB  →   M²/B = 256 GB
  M = 512 MB, B = 8 MB  →   M²/B = 32 GB
```

**Read it as:** 8 GB of sort memory with 1 MB buffers sorts anything up to
64 TB in exactly two passes. Raising `B` for device throughput *lowers* that
ceiling — the trade §6.3 makes explicit.

---

## 6. External merge sort, with the buffer arithmetic

Every external sorter shipped since 1955 is this algorithm. What separates a
good one from a bad one is entirely the arithmetic in §6.2 and §6.3.

### 6.1 The two phases

```
  PHASE 1 — RUN FORMATION   (repeat N/M times)
  ═══════════════════════════════════════════════
     disk:  [ unsorted 1 TB ]
              │  read 8 GB     ▲ write 8 GB
              ▼                │
            memory: sort (quicksort / radix)
                               │
     disk:  run_0 run_1 ... run_124   (125 runs)

  PHASE 2 — MULTI-WAY MERGE
  ═══════════════════════════════════════════════
   d input buffers, 1 output buffer, one heap

     run_0 ─►┌──────┐ B items ─┐
     run_1 ─►│buffer│──────────┤
     run_2 ─►│buffer│──────────┤   ┌─────────┐
       ...   │ ...  │          ├──►│ loser   │──► out
     run_d ─►│buffer│──────────┘   │ tree /  │    buffer
             └──────┘              │ min-heap│      │
                                   └─────────┘      ▼
                                              sorted output
```

The merge is driven by a **loser tree** (a tournament tree, the practical
form of a `d`-way min-heap): `log2 d` comparisons per output item, and
unlike a binary heap it does one comparison per level instead of two.

### 6.2 The pass count, exactly

```
  runs after phase 1        r  = ceil(N / M)
  merge fanout              d  = floor(M/B) − 1
  merge passes              p  = ceil( log_d r )
  total I/Os                = 2·(N/B)·(1 + p)
```

**Read it as:** every pass reads the whole dataset once and writes it once,
so total device traffic is `2·(1+p)` times the data size; the fanout `d` is
"how many blocks fit in memory, minus one for the output buffer".

- `d` — merge fanout, the number of runs consumed simultaneously.
- `r` — run count. `1 + p` is passes including run formation.
- The `−1` is the output buffer. With **double buffering** (one buffer being
  filled by the device while the other is drained by the merge) it becomes
  `d = floor(M/(2B)) − 2`, and that halving is real, not pedantic.

**Worked example — 1 TB, 8 GB of sort memory, 100-byte rows.**

```
  N = 10^10 rows        M = 8·10^7 rows      B = 10^4 rows (1 MB)

  r = 10^10 / 8·10^7            = 125 runs
  d = (8 GB / 1 MB)/2 − 2       = 4094  (double buffered)
  p = ceil( log_4094 125 )      = 1 merge pass
  total I/O = 2·(10^10/10^4)·2  = 4·10^6 block transfers
            = 4 TB of device traffic for a 1 TB sort

  time at 14 GB/s sequential    = 286 s   (I/O side)
  ─────────────────────────────────────────────────────
  and now the honest part:
  in-memory sort of one run: 8·10^7 rows,
    ~27 comparisons each, ~2 ns per comparison
    ≈ 4.3 s per run × 125 runs      = 540 s  (1 core)
  merge: 10^10 outputs × log2(125) ≈ 7 comparisons
    ≈ 1.4·10^11 comparisons          = 280 s+ (1 core)
```

**The model's prediction is a floor, not an estimate.** 286 s of I/O against
820 s of CPU on one core: this sort is **CPU-bound**, and the fix is threads
and a cheaper comparison, not a faster disk. Run formation parallelises
perfectly; the merge needs a partitioned merge.

**Which is why modern engines abandoned comparison sorts for run formation.**
DuckDB's rewritten sorter (**DuckDB 1.4.0, September 2025**) uses
**Vergesort** to detect existing runs, **Ska Sort** — adaptive MSD radix sort
on the first 64 bits of the key — as the workhorse, and pattern-defeating
quicksort only for small partitions: radix sorting a normalised key is `O(N)`
byte passes, not `O(N log N)` comparisons.

### 6.3 Choosing `B`: the trade nobody writes down

`B` is not given by the hardware. You choose the read-buffer size, and it
pulls three ways at once:

| Buffer `B` | Fanout at M = 8 GB | Device efficiency | 1 TB passes |
|---|---|---|---|
| 64 KB | 65,534 | poor (QD1 ≈ 800 MB/s) | 1 |
| 256 KB | 16,382 | good | 1 |
| 1 MB | 4,094 | full rate | 1 |
| 8 MB | 510 | full rate | 1 |
| 64 MB | 62 | full rate | 2 (r=125 > 62) |

```
   cost(B)  ≈  passes(B) · 2·(N/B_bytes) · ( L + B_bytes/BW )
                └── jumps by integers ──┘   └─ smooth in B ─┘
```

**Read it as:** the pass count is a step function of the buffer size, and
the per-I/O cost is a smooth function; the optimum is the largest buffer
that does not push you over a pass boundary.

- `L` — per-I/O latency (~75 µs on NVMe at QD1, ~10 ms on a spinning disk,
  ~30 ms first-byte on S3).
- `BW` — sequential bandwidth of the device.

This is why the answer differs so sharply by storage:

- **S3 / object storage.** `L ≈ 30 ms`, and AWS's own guidance is byte-range
  GETs of **8–16 MB**, one concurrent request per 85–90 MB/s of desired
  throughput (S3 performance guidelines, as of September 2026). Fanout
  collapses: 32 GB of sort memory still buys a ~2000-way merge, but a 4 GB
  executor gets 250-way and a second pass appears at 1 TB.
- **Local NVMe.** `L ≈ 75 µs`, hideable with queue depth → 256 KB–1 MB with
  double buffering.
- **DRAM (an in-RAM merge).** `B` is a 64 B line and fanout is bounded by the
  loser tree fitting in L2, not by memory size.

### 6.4 The parts of a real implementation the model hides

| Technique | What it buys | Where you have seen it |
|---|---|---|
| Normalised keys | memcmp instead of a comparator | DuckDB, Postgres abbrev. keys |
| Pointer-then-payload | sort 16 B, move rows once | every column store |
| Double buffering | overlap I/O with merge | any sorter with a thread |
| Run detection | near-sorted input → 1 pass | Vergesort, TimSort |
| Compression | more items per `B` | Spark shuffle, RocksDB |
| Partitioned merge | parallel final pass | DuckDB Merge Path |

**Normalised (binary-comparable) keys** are the single biggest
constant-factor win: encode the key so byte-wise `memcmp` order equals
logical order (flip the sign bit of signed ints, complement descending
columns, fold NULL ordering into a prefix byte). Comparison stops being a
virtual call and becomes a SIMD `memcmp` — and radix sort becomes legal.

**Replacement selection is dead**, and knowing why is the test of whether you
believe the arithmetic: it generated runs of average length `2M` via a heap,
which mattered when memory was 1 MB and the tape was the bottleneck. Today it
is a random-access heap over all of memory (terrible locality), and with
`M/B` in the thousands, halving `r` usually does not change `ceil(log_d r)`
at all. Postgres removed it; DuckDB never had it.

> **Java dev note — you have three external sorts in your stack already.**
> (1) **Spark**: `ExternalSorter` spills when the execution memory pool is
> exhausted, writes sorted spill files, then merges them — the buffer for
> each spill stream is `spark.shuffle.file.buffer` (default 32 KB), which is
> literally `B` in this section's algebra, and raising it to 1 MB is the
> single most common shuffle tuning win. (2) **PostgreSQL**: `tuplesort`
> quicksorts a `work_mem`-sized run, spills it to a logical tape, and merges
> with a **balanced k-way merge** (polyphase merge was removed in 2021, PG
> 14). `EXPLAIN ANALYZE` printing `external merge Disk: 4200kB` is phase 1
> telling you `M` was too small. (3) **Lucene**: segment merging is an
> external merge sort over postings, and `TieredMergePolicy` is a pass-count
> heuristic. Same theorem, three vocabularies.

### 6.5 The distributed version, and the record that still stands

Distributed sort is the same algorithm with the network as one more level:
range-partition on a sampled histogram, sort each partition locally, and the
concatenation is globally sorted. The interesting cost moves to the shuffle.

The **Sort Benchmark** GraySort records are still the 2016 Tencent entries —
100 TB in 98.8 s (Indy) and 134 s (Daytona) on 512 nodes of 2× 10-core
POWER8, 512 GB RAM, 4× NVMe and 100 Gb Mellanox; no newer entry has been
posted as of September 2026. At 512 GB per node the cluster-wide `N/M ≈ 400`
means the data essentially sorts in **one pass per node**, and the winning
design spent its engineering on the shuffle, not the sort. (Databricks' 2014
win — 100 TB in 23 minutes on 206 EC2 nodes — is 10× slower on 40% of the
nodes: one decade of hardware.)

---

## 7. Searching: why `log_B N` is the floor

**The bound.** In the comparison-based I/O model, answering a predecessor
query on `N` sorted items costs `Ω(log_B N)` I/Os. The argument is an
information one: one block transfer brings in `B` items, and comparing
against `B` items can narrow the candidate range by at most a factor of
`B+1`, so after `t` I/Os you have distinguished at most `(B+1)^t`
possibilities, and you need `N`.

```
   (B+1)^t  ≥  N     ⇒     t  ≥  log_(B+1) N   =  Θ(log_B N)
```

**Read it as:** each I/O buys you `log2(B+1)` bits of position information,
so the number of I/Os is the total bits `log2 N` divided by that.

**The B-tree meets it exactly** (doc 22 §3: node = block, fanout ≈ `B`,
height = `log_B N`). What the bound makes crisp is the comparison:

| Structure | I/Os per search | Why |
|---|---|---|
| Sorted array + binary search | `log2 N − log2 B` | last few probes land in one block |
| Balanced BST (pointer chasing) | `log2 N` | one useful item per block |
| B-tree | `log_B N` | `B` useful items per block |
| Hash table | `Θ(1)` expected | but no predecessor, no range |

At `N = 2^32` keys and `B = 512` keys per block (a 4 KB page of 8-byte
keys): binary search is 23 I/Os, a red-black tree is 32, a B-tree is 4. The
B-tree is not "a bit better"; it is `log2 B = 9×` better, and that factor is
the block size showing up as an exponent.

> **Key idea.** The B-tree is the answer to a *lower bound*, not a data
> structure someone happened to invent. Any structure that reads whole
> blocks and stores keys in them can be at best `log_B N`; the B-tree just
> stops at the floor. This is why every on-disk index since 1972 has the
> same shape, and why the interesting research (doc 22's Bε-trees, LSM
> trees) is about the *write* path, where the lower bound is different.

---

## 8. The cache-oblivious model: optimal without knowing `B` or `M`

### 8.1 The felt problem, again, one level up

You tuned a B-tree for `B = 4096` bytes. Now the same binary runs on: a Zen 5
core (48 KB L1, 64 B line, 1 MB L2, 32 MB L3 per CCD), an Intel Granite
Rapids core (2 MB private L2, ~3 MB L3 share), an Apple M-series machine
with **128-byte** cache lines, a container with 2 MB huge pages, and an
object store where the useful block is 8 MB. Which `B` did you tune for?

One binary, six values of `B` spanning 64 B to 16 MB (§2's table): a
cache-aware program picks one row and is asymptotically wrong on the other
five.

**The question Frigo, Leiserson, Prokop and Ramachandran asked in FOCS
1999**: can an algorithm be I/O-optimal for *every* `(B, M)` simultaneously,
without ever mentioning them? Astonishingly, yes — for scanning, sorting,
searching, matrix multiply, transpose and FFT.

### 8.2 The ideal-cache model

```
  ┌──────────────────────────────────────────────┐
  │  IDEAL CACHE:  M items,  B per line,         │
  │                fully associative,            │
  │                OPTIMAL (clairvoyant) eviction│
  │                                              │
  │   the algorithm NEVER names B or M           │
  │   the algorithm issues plain memory accesses │
  │   the cache does the transfers               │
  └──────────────────────────────────────────────┘
        assumption:   M  ≥  B²      ("tall cache")
```

Three assumptions, and each one has an escape hatch that makes the model
respectable rather than a cheat:

**(1) Optimal replacement is free.** Real caches use LRU, not clairvoyance.
The escape is Sleator and Tarjan (1985): **LRU with a cache of size `2M`
incurs at most twice the misses optimal replacement incurs with size `M`.**
Every bound here is *regular* — halving `M` changes it by a constant — so
doubling the constant is harmless, and "optimal under ideal replacement"
implies "optimal within a constant under LRU".

**(2) Full associativity is free.** Simulated by hashing in the proofs; in
practice this is where oblivious code loses points, since real caches are
8–16 way and a recursive layout can still take conflict misses.

**(3) Two levels suffice.** This is the beautiful one:

> **Key idea — the telescoping lemma.** If an algorithm is optimal on an
> ideal cache for **arbitrary** `B` and `M`, then it is optimal on **every
> adjacent pair of levels** of a multi-level hierarchy at once — because it
> never referred to any particular `B` or `M`, the same proof applies with
> the constants of L1/L2, then L2/L3, then L3/DRAM, then DRAM/SSD. One piece
> of code, five optimality proofs. A cache-aware algorithm has to be
> re-blocked for each pair, which is exactly what tuned BLAS does with its
> five nested loops.

### 8.3 The tall-cache assumption is load-bearing

`M ≥ B²` — the cache holds at least `B` lines-worth of lines. Equivalent
phrasings: `M/B ≥ B`, "the cache is taller than it is wide".

| Level (as of Sept 2026) | `M` | `B` | `M/B` vs `B` |
|---|---|---|---|
| L1d 48 KB, 64 B line | 768 lines | 64 B | 768 ≥ 64 ✓ |
| L2 1 MB, 64 B line | 16,384 | 64 B | ✓ comfortably |
| DRAM 8 GB, 4 KB page | 2·10^6 | 4 KB | ✓ |
| TLB 3072 entries, 4 KB | 3072 | 1 entry | ✓ (different units) |
| RAM 8 GB vs S3 16 MB obj | 512 objects | 16 MB | 512 ≥ ... ✗ marginal |

Mostly true, and false exactly where you would fear: when the "block" is
enormous relative to memory, as with big object-store reads on a small
executor.

**And it cannot be dropped.** Brodal and Fagerberg, *On the Limits of
Cache-Obliviousness* (STOC 2003), proved that **cache-oblivious sorting is
impossible without a tall cache** — no oblivious algorithm can match
`sort(N)` for all `(B, M)` when `M = O(B)`. Scanning and searching survive
without it; sorting does not. That is a rare, crisp separation between the
aware and oblivious worlds, and it is the honest answer to "is obliviousness
free?" — no, it costs you an assumption about the machine.

### 8.4 The two primitives obliviousness is built from

Almost every cache-oblivious algorithm is one of these two moves:

```
  MOVE 1 — SCAN.  Touch memory in linear order.
     cost: N/B  I/Os for ANY B, without knowing B.
     (a scan is already oblivious: the hardware's
      line fill and stride prefetcher do the work)

  MOVE 2 — DIVIDE AND CONQUER until it fits.
     T(n) splits into subproblems of size n/2 (or n/4…)
     Somewhere down the recursion, WITHOUT BEING TOLD,
     a subproblem's working set becomes ≤ M.
     Below that line every access is a cache hit.

          n            ┐
        n/2  n/2       │ misses counted here
      n/4 …    …       │
     ─────────────────  ◄── the "cutoff level":
      ≤M   ≤M   ≤M     ┘    subproblem fits in cache
       ▼    ▼    ▼          (the algorithm does not
      free free free         know where this line is)
```

The recursion **passes through** the right block size and the right memory
size on its way down, so it is automatically blocked for every level. The
cost of not knowing where the line is: you keep recursing below it, paying
call overhead for nothing — the entire practical story of §11.

> **Java dev note.** You have written a cache-oblivious algorithm without
> noticing: `Arrays.parallelSort` uses a divide-and-conquer merge sort with
> a `MIN_ARRAY_SORT_GRAN` cutoff (8192), and `Arrays.sort` on primitives
> falls back to insertion sort below 47 elements. Those cutoffs are exactly
> the "stop recursing when the overhead exceeds the locality win" hack that
> every real cache-oblivious implementation needs. The theory says recurse
> to size 1; the JIT says stop at 47.

---

## 9. The van Emde Boas layout: a search tree that fits every `B`

### 9.1 The problem with the obvious layouts

Put a static, balanced binary search tree in an array. There are three
natural orders, and they are not equally good.

```
  N = 15 keys, height 4.  Which array slot per node?

   SORTED (in-order)        BFS (Eytzinger, heap)
   ┌──────────────┐         ┌──────────────────┐
   │1 2 3 4 5 … 15│         │8 4 12 2 6 10 14 …│
   └──────────────┘         └──────────────────┘
   early probes far apart   root+2 levels share a
   → 1 miss each; last 3    line; deep levels are
   probes share one line    far apart

   VAN EMDE BOAS (recursive halving)
   ┌────────────────────────────────────────┐
   │ TOP half of the tree, then each BOTTOM │
   │ subtree, laid out by the same rule,    │
   │ recursively, down to size 1            │
   └────────────────────────────────────────┘
```

### 9.2 The construction

Take a complete binary tree of height `h`. Cut it horizontally at height
`h/2`:

```
            ┌───────────┐
            │  TOP tree │   height h/2, √N nodes
            │           │
            └─┬───┬───┬─┘
              │   │   │        √N subtrees
        ┌─────┴┐┌─┴──┐┌┴─────┐
        │ B_1  ││B_2 ││ B_√N │  each height h/2,
        └──────┘└────┘└──────┘  each √N nodes

   LAYOUT:  [ TOP ][ B_1 ][ B_2 ] … [ B_√N ]
   and each of those pieces is laid out
   by the same rule, recursively, down to size 1
```

The layout is defined without reference to `B` or `M` — it is pure recursive
structure. That is the whole trick.

### 9.3 Why it costs `O(log_B N)` I/Os

The analysis is the "cutoff level" argument from §8.4, made precise:

```
  Consider the level of the recursion where subtrees
  have size between √B and B:

    size ≤ B  and contiguous  ⇒ spans ≤ 2 blocks
    size ≥ √B ⇒ height ≥ (1/2)·log2 B

  A root-to-leaf path has height log2 N, so it crosses

      log2 N            2·log2 N
    ──────────────  =  ──────────  =  2·log_B N   subtrees
    (1/2)·log2 B        log2 B

  each costing ≤ 2 blocks:

      I/Os  ≤  4 · log_B N
```

**Read it as:** because the layout is recursive, *some* level of it always
has pieces just under one block, and a search path touches only a couple of
them per block-sized chunk of height — B-tree-shaped cost from a binary tree
that never heard of `B`. The 4 is 2 blocks per subtree × 2 from the height
window.

### 9.4 The honest numbers, and why practice disagrees

The constant 4 is not free. Compare, for 8-byte keys:

| N | B | binary search | vEB (≤4 log_B N) | B-tree |
|---|---|---|---|---|
| 2^20 | 8 keys (64 B line) | 17 misses | ≤ 26 | ~7 |
| 2^32 | 8 keys (64 B line) | 29 misses | ≤ 43 | ~11 |
| 2^32 | 512 keys (4 KB) | 23 I/Os | ≤ 14 | 4 |
| 2^32 | 2048 keys (16 KB) | 21 I/Os | ≤ 12 | 3 |

Read the table honestly: **at cache-line granularity the vEB layout's
worst-case bound is worse than plain binary search**, and it only wins where
`B` is large (pages, not lines). Its selling point is not beating a B-tree
at one level — it never does — it is being within a constant of optimal at
*all* levels with one array and no tuning.

And then measurement had the last word. **Khuong and Morin, "Array Layouts
for Comparison-Based Searching" (ACM JEA 22, 2017)** implemented sorted,
Eytzinger (BFS), implicit B-tree and vEB layouts, tuned each with
branch-free conditional moves and software prefetch, and found: for small
`N`, sorted order plus a good branch-free binary search wins; for large `N`,
**the Eytzinger layout is usually fastest** — reversing the earlier
conclusion of Brodal, Fagerberg and Jacob (SODA 2003) that vEB and B-tree
layouts beat Eytzinger.

Why Eytzinger wins: its child indices are `2i` and `2i+1`, so the *next
four* candidates are computable before the comparison resolves, making
`__builtin_prefetch(a + 16*i)` trivially correct and hiding the miss
latency. vEB's address arithmetic is irregular, so you cannot prefetch it
cheaply — and latency, not miss count, is what starves an out-of-order core.
§11 reaches the same conclusion from the matrix-multiply direction.

> **Key idea.** Cache-oblivious layouts minimise **the number of misses**.
> Modern hardware punishes **unhidden latency**. When a layout with more
> misses lets you prefetch and a layout with fewer misses does not, the
> first one wins. Asymptotics chose the wrong objective function.

> **Java dev note.** The Eytzinger trick ports cleanly to a `long[]` and is
> a genuinely good replacement for `Arrays.binarySearch` on a hot,
> read-mostly array: the loop `i = 2*i + (a[i] < key ? 1 : 0)` is
> branch-free enough that C2 emits a `cmov`, and you can verify it with
> `-prof perfasm`. What does not port is the prefetch: the JVM exposes no
> `prefetch` intrinsic (`Unsafe` has none that reaches user code), so you
> capture the branch-prediction win but not the latency-hiding win. If you
> need both, the array lives off-heap in a `MemorySegment` and the search
> lives in native code behind the FFM API.

---

## 10. Funnelsort: cache-oblivious sorting, and the k-merger

Sorting is where obliviousness stops being cute. §6's merge sort needs to
know `M/B` to choose its fanout. Funnelsort (Frigo–Leiserson–Prokop–
Ramachandran, FOCS 1999) gets the same `Θ(sort(N))` bound with no
parameters.

### 10.1 The shape

```
  FUNNELSORT(A of size N):
    1. split A into  N^(1/3)  segments of size N^(2/3)
    2. sort each segment recursively
    3. merge them with an  N^(1/3)-MERGER

  The merger — a "funnel" — is a binary merge tree
  whose EDGES hold buffers:

                       ┌──────┐
                       │output│  ──► k³ items
                       └──▲───┘
                    ┌─────┴─────┐
                 ┌──┴──┐     ┌──┴──┐   buffers of
                 │ buf │     │ buf │   size ~k^(3/2)
                 └──▲──┘     └──▲──┘
              ┌─────┴───┐   ┌───┴─────┐
            ┌─┴─┐    ┌──┴┐ ┌┴──┐   ┌──┴─┐
            │buf│    │buf│ │buf│   │buf │  smaller
            └─▲─┘    └─▲─┘ └─▲─┘   └──▲─┘  buffers
              │        │     │        │
             in       in    in       in    k inputs
```

A **k-merger** merges `k` sorted input streams and, once invoked, produces
`k³` items of output. It is built recursively from `√k`-mergers: `√k`
"lower" mergers, each with `√k` inputs, feeding buffers, feeding one "upper"
`√k`-merger.

```
  space:      S(k) = (√k + 1)·S(√k) + k^(3/2)·√k  = Θ(k²)
  output:     one invocation emits k³ items
  layout:     the whole merger — nodes AND buffers —
              is stored contiguously in van Emde Boas
              order (§9), so subtrees are contiguous
```

**Read it as:** a k-merger occupies about `k²` space and does about `k³`
items of work per invocation, so the work-to-space ratio is `k` — that gap
is what pays for the buffer refills.

### 10.2 Why the bound comes out right

The argument, compressed to its two moves:

**Move 1 — the base case finds itself.** A k-merger occupies `Θ(k²)` space,
so somewhere in the recursion `k² ≤ αM` for a constant `α` (alpha — a fitting
constant), i.e. `k ≈ √M`. Below that point the whole merger, buffers
included, is resident and streaming through it costs only `k³/B` I/Os. The
algorithm never computes `√M`; the recursion walks past it.

**Move 2 — the fanout is `√M`, and that is enough.** A `√M`-way merge gives
`log_(√M)(N) = 2·log_M N` levels, and with a tall cache `M ≥ B²` we have
`log_M(N) = Θ(log_(M/B)(N/B))`. So:

```
  Q(N)  =  O( (N/B) · log_(M/B)(N/B) )     =  O( sort(N) )
```

**Read it as:** funnelsort matches the Aggarwal–Vitter optimum, with no
knowledge of `M` or `B`, provided the cache is tall.

- `Q(N)` — the standard notation for the I/O (cache-miss) count of an
  algorithm on input size `N`.

The buffer sizes are where the magic hides: buffers big enough (`k^(3/2)`)
that a merger, once resident, does enough work to amortise having been
loaded; small enough (`Θ(k²)` total) that it fits at the right level.

### 10.3 Lazy funnelsort, which is the one people implement

Brodal and Fagerberg (ESA 2002) simplified it: a k-merger is a plain perfect
binary tree of `k−1` binary mergers with a buffer on every edge; a merger is
invoked **lazily**, only when its output buffer runs dry, and it then fills
that buffer completely. Same asymptotics, far simpler code, and the
recursion "just happens" because the buffers get smaller toward the leaves.

**The measured verdict** — Brodal, Fagerberg and Vinther, *Engineering a
Cache-Oblivious Sorting Algorithm* (ACM JEA 12, art. 2.2, 2007/2008), the
only serious head-to-head:

| Setting | Lazy funnelsort vs. baseline |
|---|---|
| In RAM, vs tuned quicksort | can be **faster** at large N in RAM |
| In RAM, vs cache-aware sorts | at least as fast |
| On disk, vs quicksort | much faster |
| On disk, vs TPIE multiway merge | **slower** than a careful cache-aware sort |

That last row is the summary of the whole cache-oblivious research
programme: **oblivious beats naive by a lot and loses to hand-tuned by a
little.** Which of those two you are replacing decides whether it is worth
it.

> **Java dev note.** The lazy funnel is a `BlockingQueue` topology you would
> recognise: a tree of two-input merge stages, each with a bounded output
> buffer, each pulling only when its consumer drains it — pull-based
> backpressure, the same discipline as Reactor's `request(n)` or a Flink
> operator chain. Funnelsort's contribution is the *sizing rule* (`k^(3/2)`
> at a subtree of size `k`), chosen so each stage does enough work per
> activation to pay for its own cache footprint. That is the quantity you are
> guessing at when you pick a queue depth by feel.

---

## 11. Matrix multiply and transpose: tiled versus oblivious

Dense linear algebra is the standard proving ground, because the I/O count
can be derived exactly and there is a matching lower bound.

### 11.1 Transpose: the smallest honest example

Transposing an `n × n` matrix stored row-major reads rows (stride 1) and
writes columns (stride `n`). If `n·B > M`, every write is a miss:

```
   NAIVE                        RECURSIVE (oblivious)
   for i: for j:                T(A, B):
     B[j][i] = A[i][j]            if small: do it directly
                                  else: split the LONGER
   reads:  n²/B  (good)                 dimension in half,
   writes: n²    (one line                recurse on both
            per element!)
   total:  Θ(n²)                 total: Θ(n²/B)
```

**Read it as:** the naive transpose moves `B` bytes to store 1 useful byte
on the write side; the recursive one keeps splitting until a submatrix's
rows *and* columns fit in cache, at which point every line it touches is
fully used.

Concretely, `n = 4096` doubles, `B = 8` doubles per 64-byte line:

```
  naive:      n²/B + n²   = 2.1·10^6 + 1.68·10^7 = 1.89·10^7 misses
  recursive:  ~2·n²/B     = 4.2·10^6 misses
  ratio                    ≈ 4.5×   (and ~8× at the write side)
```

The tiled/cache-aware version does the same thing with an explicit tile size
`s` chosen so `2s² ≤ M`. Identical asymptotics; the oblivious one needs no
`s`.

### 11.2 Matrix multiply: three costs and a lower bound

For `C = A·B` with `n × n` matrices, `n² > M` (nothing fits):

```
  (1) NAIVE ijk, row-major, no blocking
      inner k loop: A row is stride 1  → n/B misses
                    B column is stride n → n misses
      total  ≈  n³/B + n³   =   Θ(n³)

  (2) TILED, tile s with 3s² ≤ M
      (n/s)³ tile-triples × 3s²/B misses each
      total  =  3n³/(s·B)
      choose s = √(M/3):
      total  =  Θ( n³ / (B·√M) )

  (3) CACHE-OBLIVIOUS, split all 3 dims in half,
      8 subproblems, recurse
      Q(n) = 8·Q(n/2) + O(n²/B),  base when 3n² ≤ M
      total  =  Θ( n³ / (B·√M) )     ← same bound,
                                        no s
```

**Read it as:** blocking turns the `n³` term into `n³/(B√M)`; the bigger the
cache, the more arithmetic you extract per byte loaded, and the win grows as
the square root of cache size.

- `s` — tile edge length; `3s²` because three tiles (one of A, B, C) must be
  resident at once.

**And the bound is tight.** Hong and Kung (STOC 1981), via the red-blue
pebble game, proved `Ω(n³/(B√M))` for any schedule of the standard `n³`
multiply-adds. The intuition is a discrete Loomis–Whitney inequality: with
`M` values resident you can do at most `O(M^(3/2))` useful multiply-adds
before needing new data, so loads are at least `n³/√M` items.

**Numbers, `n = 4096` doubles, `M` = 1 MB L2, `B` = 8 doubles:**

```
  naive ijk:     ~6.9·10^10 misses  → at 80 ns ≈ 5500 s
  tiled s=209:   ~1.2·10^8  misses  → 7.9 GB moved
  flops:         2n³ = 1.37·10^11
  arithmetic intensity = 1.37e11 / 7.9e9 B = 17 flops/byte
```

A 2026 server core sustains roughly 5–10 flops per byte of DRAM bandwidth,
so at 17 flops/byte the tiled version is **compute-bound** — which is the
definition of "the memory problem is solved, go optimise the kernel". The
naive version is 570× worse on misses and is not in the same universe.

### 11.3 The reality check that keeps you honest

Cache-oblivious matmul is asymptotically optimal and **loses badly in
practice** to tuned cache-aware code. The definitive measurement is Yotov,
Roeder, Pingali, Gunnels and Gustavson, *An Experimental Comparison of
Cache-Oblivious and Cache-Conscious Programs* (SPAA 2007), on Power 5,
UltraSPARC IIIi and Itanium 2:

| Version | Performance |
|---|---|
| Naive recursive (oblivious), all dims | ~1% of machine peak |
| Naive iterative triple loop | ~1% of peak |
| Best tuned oblivious + microkernel | ~63% of peak (Itanium 2) |
| Vendor BLAS (cache-conscious) | near peak |

The paper's three causes, all still true in 2026:

- **Recursion overhead**: ~100 cycles per fused multiply-add on Itanium 2,
  ~360 on UltraSPARC — every division step is a procedure call. Fixable with
  a coarse base case, which quietly reintroduces a machine constant.
- **No register blocking across a call boundary**: compilers do not track
  register contents through recursion, so the innermost loop is never
  unrolled and scheduled the way a tuned kernel is.
- **Latency, not just bandwidth**: oblivious blocking is *approximate*, so
  it cuts bandwidth demand but leaves misses unhidden, while cache-aware
  code prefetches on a known stride — §9.4's conclusion again.

This is why every production BLAS — OpenBLAS, BLIS, MKL, Arm Performance
Libraries — is a five-loop cache-aware structure with tile sizes per
microarchitecture (register tile, L1 tile, L2 tile, L3 tile), not a
recursion.

> **Key idea.** Cache-oblivious algorithms win when you cannot know the
> machine (portable libraries, JITs, multi-level hierarchies, unknown
> tenants) or when the alternative is *no* blocking at all. They lose when
> you can afford to autotune one kernel for one chip. The asymptotics are a
> floor on data movement, not a promise about wall-clock time.

**The 2026 version of this argument is on the GPU.** FlashAttention is
exactly the tiled, cache-aware design: choose tile sizes so the query, key
and value tiles plus the score tile fit in an SM's on-chip SRAM, and never
materialise the `T × T` score matrix in HBM. It reduces HBM traffic from
`Θ(T²)` to `Θ(T²d²/M)` and it hard-codes `M`, per GPU generation, in the
kernel — see
[FlashAttention](../../LLM-Engineering/05-Systems-GPU/03-flashattention.md).
Nobody shipped a cache-oblivious attention kernel, for the reasons in the
table above.

---

## 12. The practical layer: locality, prefetch, false sharing, layout

The four levers you actually pull in application code, in the order they pay
off.

### 12.1 Locality: the two kinds, and the loop transforms

```
  TEMPORAL — reuse an item soon     (keep it in M)
  SPATIAL  — use its neighbours     (use all of B)

  loop interchange  j,i → i,j            spatial
  loop fusion       two passes → one     temporal
  loop tiling       → ii,jj,kk,i,j,k     both  (§11)
  array padding     stride 4096 → 4104   fewer conflict
                                         misses
```

Symptom 3 in §1 is one loop interchange: row-major `for i: for j: a[i][j]`
costs `n²/B` misses, `for j: for i:` costs `n²`. Same instructions, `B`× the
data movement — 8× for doubles, 16× for ints.

### 12.2 Prefetching: the model's blind spot

The I/O model counts misses; hardware hides misses. A stride prefetcher
turns a predictable miss into no stall at all, so **an algorithm with 2×
the misses but a predictable access pattern can win**. The distance to
prefetch:

```
   prefetch_distance  ≈  miss_latency / cycles_per_iteration

   DRAM ~250 cyc, loop body ~12 cyc  →  ~21 iterations ahead
```

**Read it as:** issue the prefetch far enough ahead that the line arrives
just as you need it; too close and you still stall, too far and you evict it
before use.

What defeats prefetchers: pointer chasing (each address depends on the
previous load), indirect indexing (`a[idx[i]]`), random hashing, and crossing
a 4 KB page boundary. That is the mechanical reason a linked list loses to an
array by 10×, and `TreeMap` loses to a sorted array by more.

### 12.3 False sharing: the bug that looks like a lock

Two threads writing different variables **in the same cache line** serialise
on the coherence protocol: each write invalidates the other core's copy.

```
   ONE 64-BYTE LINE
   ┌────────┬────────┬───────────────────────────┐
   │ head   │ tail   │  (unused 48 bytes)        │
   └────────┴────────┴───────────────────────────┘
      ▲producer          ▲consumer
      every write invalidates the other core:
      ~100–200 cycles instead of ~4
```

Fix by padding to a line — 64 B on x86-64, **128 B on Apple silicon** (a real
portability bug if you develop on a Mac). MESI mechanics and the `perf c2c`
diagnosis: [OS-Fundamentals · CPU
Caches](../../System-Design/OS-Fundamentals/01-CPU-Caches-and-Prefetching.md).

### 12.4 Array-of-structures versus structure-of-arrays

The single most valuable layout decision in data-intensive code, and it is
pure `B` arithmetic:

```
  AoS: [id,ts,price,qty][id,ts,price,qty]…
       "sum(price)" touches 8 useful bytes per
       32-byte record → 4× over-fetch

  SoA: [id id id …][ts ts ts …][price price …]
       "sum(price)" touches 64/64 useful bytes
       → 1× over-fetch, and it SIMD-vectorises
```

| Access pattern | AoS bytes/item | SoA bytes/item |
|---|---|---|
| One field of many | whole record | field width |
| All fields of one item | 1 line | k lines (k fields) |
| Vectorised scan of a field | poor | ideal |
| Random point lookup | ideal | poor |

**Read it as:** SoA wins whenever you touch few fields of many items — which
is the definition of analytics — and AoS wins for point access to whole
records, which is the definition of OLTP. Parquet, Arrow, ClickHouse and
DuckDB are SoA at rest; a row-store like InnoDB is AoS.

> **Java dev note — the JVM's structural handicap, and its 2026 fix.** An
> `Order[]` is an array of *references* pointing at objects with a 12–16 byte
> header, allocated wherever the TLAB happened to be. Scanning one field of
> 10 M orders is 10 M dependent loads, not a stride-1 scan — you cannot
> express even flattened AoS, let alone SoA. Workarounds today: parallel
> primitive arrays (`long[] ids; double[] prices;` — what every Java column
> store does), off-heap `MemorySegment` layouts (FFM API, final since JDK 22),
> or `fastutil` / Arrow Java / Chronicle. The structural fix is **Project
> Valhalla**: `JEP 401: Value Classes and Objects` is integrated into
> mainline targeting **JDK 28 (March 2027)** as a preview, with early-access
> builds available now (as of August 2026). Dropping object identity is
> exactly what lets the JVM flatten small immutable objects into arrays, at
> which point `Order[]` becomes a real AoS block and this note is history.

---

## 13. Measuring: does the machine agree with your model?

The discipline is always the same three steps: **predict I/Os per item from
the model, measure the real counter, divide.** If the ratio is near 1, your
model of the layout is right. If it is 8, you found the bug.

### 13.1 The counters, at the cache level

```
  # 1. is it even a memory problem?
  perf stat --topdown -a sleep 5        # Intel TMA level 1
  perf stat -M PipelineL1 ./bench       # AMD Zen 4/5 metrics

  # 2. the breakdown, plus the number that matters
  perf stat -e cycles,instructions,\
L1-dcache-loads,L1-dcache-load-misses,\
LLC-loads,LLC-load-misses,\
dTLB-load-misses,page-faults ./bench

  # derived, and the ONLY one to trust across machines:
  #   misses_per_item = LLC-load-misses / items_processed
  #   compare to the model:  N/B per pass
```

For a scan of 10^8 8-byte items with `B = 8` items/line the model says
`1.25·10^7` misses. Measure `2.5·10^7` and your stride is two lines —
a 16-byte record you thought was 8, or padding you forgot.

### 13.2 Simulating `(M, B)` you do not own: cachegrind

This is the tool that makes cache-oblivious claims testable: it lets you
*vary `B` and `M`* on one machine and check that the miss count really is
flat across the parameter space.

```
  # NOTE: --cache-sim=no has been the DEFAULT since
  # Valgrind 3.23 (current stable 3.27.0, April 2026),
  # so you MUST opt back in:

  valgrind --tool=cachegrind --cache-sim=yes \
     --D1=32768,8,64 --LL=8388608,16,64 ./bench
  cg_annotate cachegrind.out.<pid>

  # then sweep: --D1=32768,8,128  (Apple-style line)
  #             --LL=1048576,16,64 (small LLC)
  # a cache-OBLIVIOUS algorithm's miss count should
  # track M and B smoothly; a cache-AWARE one tuned
  # for the wrong constants will show a cliff
```

`cg_annotate`, `cg_diff` and `cg_merge` were rewritten in Python and
`cg_annotate` now does diffing and merging itself (`cg_diff`/`cg_merge` are
deprecated), so the workflow is: one run per simulated machine, then
`cg_annotate --diff`.

### 13.3 The cache curve: read your hierarchy off a graph

Ten lines of code and you can see `M` at every level: time a pointer-chase
or strided read over a working set that doubles each iteration, and plot
ns/access.

```
   ns per access
    100 │                              ┌──────  DRAM
        │                          ┌───┘
     20 │                  ┌───────┘            L3
        │            ┌─────┘
      4 │────────────┘                          L1/L2
        └────┬────┬─────┬──────┬──────┬────►
            32K  1M    32M    1G   working set

   the KNEES are M for each level; the step height
   is the miss cost. Repeat with stride = 1, 8, 64,
   4096 to see B and the page/TLB effect.
```

### 13.4 At the storage level

```
  # what the process ASKED for vs what the DEVICE moved
  cat /proc/<pid>/io
     rchar       ← bytes requested by read()
     read_bytes  ← bytes actually fetched from the device
  # read_bytes / rchar  ≈  1  → page cache is cold, sizing real
  # read_bytes / rchar  << 1  → you are measuring the page cache

  iostat -x 1        # rareq-sz = the REAL B, in KB
                     # aqu-sz   = effective queue depth
                     # r_await  = per-I/O latency

  # per-I/O distribution, no guessing:
  biolatency-bpfcc 10 1
  biosnoop-bpfcc | head -50
```

`rareq-sz` is the field that ends arguments: the average request size the
block layer actually issued, i.e. your real `B`. Configure 1 MB buffers, see
128 KB, and something between you and the device (`max_sectors_kb`, the
filesystem, readahead) is splitting your I/Os — your fanout arithmetic is
already wrong.

### 13.5 On the JVM

```
  # cache misses PER BENCHMARK OPERATION - the number
  # to drive down when tuning a Java data structure
  java -jar benchmarks.jar MyBench -prof perfnorm

  # is the hot loop actually branch-free / vectorised?
  java -jar benchmarks.jar MyBench -prof perfasm

  # exact field offsets, padding, and whether your
  # @Contended annotation did anything
  java -cp jol-cli.jar org.openjdk.jol.Main internals \
       -cp app.jar com.acme.Order
```

`-prof perfnorm` reporting `L1-dcache-load-misses: 3.2` means 3.2 misses per
operation. Compute what your layout *should* cost — for a binary search over
`2^20` longs, 17 — and if you measure 30, your "array" is an `Integer[]`.

---

## 14. Why not the alternatives

| Alternative | When it is right | Why it is not enough |
|---|---|---|
| "Buy more RAM" | `N` within 2× of `M` | passes fall as a *log*; 8× RAM removed one pass in §1 symptom 1 |
| `mmap` the file, let the OS page it | read-mostly, random, fits mostly in page cache | you lose control of `B` (readahead guesses), of eviction order, and of when a load can block for 75 µs — see the "Are You Sure You Want to Use mmap in Your DBMS?" (CIDR 2022) argument |
| Hash instead of sort | point lookups only | hashing gives `Θ(1)` search but destroys order: no range scans, no merge join, and `Θ(N)` random I/Os to rebuild |
| Compress everything | I/O-bound, CPU spare | raises effective `B` (more items per block) at 1–3 GB/s/core of decompression; useless once you are CPU-bound, as §6.2 shows most NVMe sorts now are |
| Cache-oblivious everywhere | portable libraries, unknown hierarchy, JIT-compiled code | constant factors: 100 cycles/FMA recursion overhead, no register blocking, no prefetch (§11.3) |
| Distributed shuffle | `N` beyond one node's disks | the network becomes the slow level with its own `B` (packet/RPC size); §6.5's record spends its budget there |
| CXL memory / NVMe-as-memory | huge working sets, latency-tolerant | it adds a level (~250–500 ns) rather than removing one — the model applies unchanged, with new constants |

---

## 15. Summary: what you should now be able to explain

```
  THE ONE-PAGE VERSION
  ══════════════════════════════════════════════════════
  model      count block transfers, not instructions
             parameters: N items, M fit, B per transfer

  scan       Θ(N/B)          — and watch read amplification
  sort       Θ((N/B)·log_(M/B)(N/B))   — the log is 1, 2 or 3
  search     Θ(log_B N)      — this is why B-trees exist
  matmul     Θ(n³/(B·√M))    — Hong–Kung, tight

  one pass   N ≤ M    two passes  N ≤ M²/B  (64 TB at
             M = 8 GB, B = 1 MB)

  oblivious  same bounds, no knowledge of B or M
             needs: tall cache M ≥ B², LRU ≈ optimal,
                    telescoping across levels
             gives: vEB layout, funnelsort, recursive
                    matmul/transpose
             costs: 1.5–3× constants, no register
                    blocking, no prefetch
```

**The checklist — you should be able to, out loud:**

- [ ] State the I/O model in three parameters, say why CPU work is declared
      free, and when that lie stops being harmless (§3, §6.2).
- [ ] Derive the sorting lower bound by counting, including why the base of
      the logarithm is `M/B` and not `M` (§5).
- [ ] Size an external merge sort — runs, fanout, passes, bytes moved — and
      compute `M²/B` for your production box (§6.2, §6.3).
- [ ] Show why `log_B N` is a search lower bound and why the B-tree hits it
      exactly (§7).
- [ ] Define the ideal-cache model and defend all three assumptions,
      including why sorting cannot drop the tall cache (§8.3).
- [ ] Draw the vEB layout, derive `4·log_B N`, then explain why
      Eytzinger-plus-prefetch beats it in practice (§9).
- [ ] Sketch a k-merger — space `Θ(k²)`, output `k³` — and explain how the
      recursion finds `k ≈ √M` on its own (§10).
- [ ] Give the three matmul I/O counts and Hong–Kung, then explain why tuned
      BLAS still beats the optimal-on-paper recursion (§11).
- [ ] Diagnose false sharing, pick AoS or SoA from an access pattern, say
      what Valhalla changes, and run the measurement loop: predict misses per
      item, measure, simulate other `(M, B)`, read real `B` off `iostat -x`
      (§12, §13).

**Where to go next.** Doc 25,
[Persistent and Versioned Structures](25-Persistent-and-Versioned-Structures.md),
takes the same layout thinking into time: copy-on-write B-trees, HAMTs and
MVCC, where the question changes from "which block do I read" to "which
version of the block do I read". The concurrency side of the cache line —
lock-free queues, memory reclamation, ART — is doc 23,
[Concurrent and Cache-Conscious Structures](23-Concurrent-and-Cache-Conscious.md).

**Primary sources, if you want the originals.**

| Result | Source |
|---|---|
| I/O model, sort/permute bounds | Aggarwal & Vitter, CACM 31(9), 1988 |
| Matmul I/O lower bound | Hong & Kung, STOC 1981 |
| Ideal cache, vEB, funnelsort | Frigo, Leiserson, Prokop, Ramachandran, FOCS 1999 |
| LRU vs optimal replacement | Sleator & Tarjan, CACM 1985 |
| Lazy funnelsort | Brodal & Fagerberg, ESA 2002 |
| Tall cache is necessary | Brodal & Fagerberg, STOC 2003 |
| Funnelsort, measured | Brodal, Fagerberg & Vinther, ACM JEA 12, 2007 |
| Oblivious vs conscious, measured | Yotov et al., SPAA 2007 |
| Search layouts, measured | Khuong & Morin, ACM JEA 22, 2017 |
