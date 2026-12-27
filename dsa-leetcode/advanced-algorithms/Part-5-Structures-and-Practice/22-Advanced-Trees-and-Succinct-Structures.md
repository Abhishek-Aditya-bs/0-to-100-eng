# Advanced Trees and Succinct Data Structures

> **Where this sits.** Twenty-second document in **Advanced-Algorithms**, and
> the opening of **Part 5 (Structures and Practice)**. Parts 1–4 spent your
> memory budget on *approximation*: a Bloom filter is wrong `ε` of the time, a
> HyperLogLog estimate wobbles, an HNSW graph returns 97% recall. This document
> spends it on *representation* instead. Every structure here is **exact**. The
> saving comes from choosing a layout that matches the machine — a page, a cache
> line, or the information-theoretic minimum number of bits — rather than from
> throwing information away.
>
> **This doc owns:** the **external-memory model** and the node-size-to-page-size
> argument that produced 8 KB and 16 KB as the two page sizes the industry
> actually shipped; **Bε-trees and fractal trees**, which buy write throughput
> with read latency by putting a message buffer inside every node; **skip lists**
> as the balanced structure you can make lock-free because it has no rotations;
> the range-query family — **Fenwick trees** for prefix sums, **segment trees**
> for arbitrary associative folds, **interval trees** for stabbing queries, and
> **sparse tables** for `O(1)` range minimum; **union-find** with the real
> inverse-Ackermann analysis and the matching lower bound; and then the deep end
> — **succinct data structures**: `rank`/`select` on a bit vector in `O(1)` with
> `o(n)` extra bits, **wavelet trees**, and **succinct tries** (LOUDS), which is
> the theory that lets a 2.2 TB pangenome become a 17 GB file you can still
> query.
>
> **Cross-links.** Storage-engine mechanics (WAL, MVCC, buffer pools, page
> layout) live in
> [Database-Internals](../../System-Design/Database-Internals/01-Storage-Engine-Internals.md)
> and the
> [Database Internals book notes](../../Books/Database-Internals-Book/02-B-Tree-Basics.md);
> this doc derives *why the node is a page*, not how the page is formatted.
> The FM-index and BWT that consume `rank`/`select` are in
> [17 Suffix Structures](../Part-4-Strings-and-Graphs/17-Suffix-Structures.md).
> Union-find's role in Kruskal is in
> [19 Advanced Graph Algorithms](../Part-4-Strings-and-Graphs/19-Advanced-Graph-Algorithms.md).
> Interview-shaped segment trees with lazy propagation and Java templates are in
> [Leetcode · Segment Trees](../../Leetcode/Advanced-Hard-Patterns/01-Segment-Trees-and-Lazy-Propagation.md).
> Elias-Fano and Roaring are in
> [16 Inverted Indexes and BM25](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md).
>
> **Punchline:** a balanced BST is optimal for a machine with one flat memory
> and free pointer chasing. You do not own that machine. Every structure in this
> document is a red-black tree that has been bent to fit a real memory
> hierarchy — a 16 KB page, a 64-byte cache line, or 2 bits per node.

---

## 1. The felt problem: six queries a balanced BST answers badly

You know `TreeMap`. It is `O(log n)` for everything, it is in the JDK, and it
is the correct answer roughly never in infrastructure code. Here is the honest
list of why.

```
  SYMPTOM                                    WHAT IS ACTUALLY WRONG
  ═════════════════════════════════════════════════════════════════
  1. The index does not fit in RAM.
     A 40 GB secondary index on a 64 GB box.
     Every TreeMap lookup is ~30 pointer      the node is 1 key, the
     hops; ~30 page faults; 30 × 80 µs        device transfers 4096 B
     = 2.4 ms for one lookup.       → §3

  2. Ingest melts the disk.
     1 M random inserts/s of 128-byte rows.
     Disk shows 16 GB/s of writes for         1 row dirties 1 page:
     128 MB/s of logical data. → §4           write amp = 128×

  3. Two threads, one rotation.
     A concurrent red-black tree needs to
     lock a whole subtree to rotate.          rebalancing is not
     Throughput falls per core added. §5  local, so not CAS-able

  4. "Sum of column X over [t0, t1)".
     Prefix array: O(1) query, O(n) update.
     Recompute on every write. §6, §7       you need log on BOTH
                                             the query and the update

  5. "Which of my 4 M intervals contain t?"
     Linear scan of every interval, or
     a sorted-by-start scan that cannot       a BST on start ignores
     prune. → §8                              the end coordinate

  6. The dictionary is bigger than the data.
     100 M URLs = 6 GB of text, 40 GB as a
     pointer-based trie. The pointers cost    a pointer is log2(n)
     more than the strings. → §11–§13         bits of pure overhead
```

Symptoms 1–3 are about **where the structure lives** — disk, DRAM, or a
contended cache line. Symptoms 4–5 are about **what the structure answers** —
aggregates over ranges rather than single points. Symptom 6 is about **what
the structure costs to exist at all**, and it is the one with the deepest
theory behind it.

> **Key idea.** Big-O is written against a machine with uniform memory access.
> Every structure in this document exists because that machine is fictional. The
> real machine has a 100,000× gap between an L1 hit and an NVMe read, and a
> structure that ignores the gap loses by five orders of magnitude while looking
> asymptotically identical on paper.

---

## 2. The idea in one picture: three axes, one map

```
  ┌──────────────────────────────────────────────────────────┐
  │  AXIS 1 — WHERE IT LIVES (the unit of transfer)          │
  │                                                          │
  │   bit      cache line    page        block               │
  │    1 b        64 B      4–16 KB     64 KB–8 MB           │
  │    │           │           │            │                │
  │  succinct    ART, skip   B+tree     LSM SSTable,         │
  │  (§11–13)    list (§5)   (§3)       Bε-tree (§4)         │
  ├──────────────────────────────────────────────────────────┤
  │  AXIS 2 — WHAT IT ANSWERS                                │
  │                                                          │
  │   point      predecessor   range fold    stabbing        │
  │   get(k)     floor(k)      sum[l,r)      covers(t)       │
  │    │             │             │             │           │
  │   hash        B+tree,      Fenwick §6,   interval        │
  │   table       skip list    segment §7,   tree §8         │
  │                            sparse §9                     │
  ├──────────────────────────────────────────────────────────┤
  │  AXIS 3 — WHO MUTATES IT                                 │
  │                                                          │
  │   static      append-only    incremental    general      │
  │    │              │              │             │         │
  │  succinct,     LSM, Bε       union-find    B+tree,       │
  │  sparse table  (§4)          (§10)         skip list     │
  │  (§9, §11)                                               │
  └──────────────────────────────────────────────────────────┘
```

Read the map as a set of constraints, not a menu. "Static, bit-level, needs
predecessor" has exactly one answer: an Elias-Fano or succinct-trie
representation. "General mutation, page-resident, needs range scans" also has
exactly one answer, and it has been a B+ tree since 1970.

> **Java dev note.** The JDK gives you exactly two of the twelve cells in that
> map: `TreeMap` (general / cache-line / predecessor) and
> `ConcurrentSkipListMap` (the same, lock-free). Everything else you either
> pull in — `fastutil`, `Sux4J`, Guava's `RangeMap`, RoaringBitmap — or you
> write as an `int[]`. That is the whole reason Part 5 exists.

---

## 3. External memory: why the node is exactly one page

### 3.1 The model, stated honestly

The **DAM model** (Disk Access Machine; Aggarwal & Vitter, CACM 1988) throws
away everything except the one cost that dominates:

```
  N — problem size, in items
  M — items that fit in fast memory
  B — items in one block; a transfer moves B items, no more
  cost(algorithm) = number of block transfers
  CPU work inside a block is FREE
```

**Read it as:** count I/Os, ignore instructions. Two algorithms with identical
`O(n log n)` CPU cost can differ by a factor of `B` — a factor of 1000 — in
this model, and on a real device that factor is what you actually measure.

- `B` — block size in *items*, not bytes; a 16 KB page holding 128-byte rows
  has `B = 128`
- `M` — the buffer pool, in the same item units

This section uses the model; it does not develop it. The optimal I/O bounds for
scanning and sorting, external merge sort, and the *cache-oblivious* variant
that hits those bounds without knowing `B` or `M` are owned by
[24 · External Memory and Cache-Oblivious Algorithms](24-External-Memory-and-Cache-Oblivious.md).

Three DAM results are worth memorising:

| Operation | RAM model | DAM model |
|---|---|---|
| Scan `n` items | `O(n)` | `O(n/B)` |
| Sort `n` items | `O(n log n)` | `O((n/B)·log_{M/B}(n/B))` |
| Search a sorted set | `O(log n)` | `O(log_B n)` |

That last row is the entire justification for the B-tree. A binary search tree
costs `log2 n` I/Os because each node is one item; a B-tree costs `log_B n`
because each node is a full block. For `n = 10^9` and `B = 1000`, that is 30
I/Os versus 3.

### 3.2 The fanout derivation, with real bytes

A B+ tree internal node holds keys and child pointers; leaves hold keys and
values (or row pointers) and are chained left-to-right so a range scan is a
sequential walk. Fanout is arithmetic, not magic:

```
  f = (usable bytes in a page) / (bytes per internal entry)

  InnoDB, 16 KB page, BIGINT primary key:
    page total                            16384 B
    − FIL header 38 + page header 56
      + FIL trailer 8 + directory slack     ~200 B
    usable                                ~16180 B

    internal entry = key 8
                   + child page number 4   (FIL_PAGE_OFFSET)
                   + record header 5
                   + directory slot amort. 2
                   = 19 B

    f = 16180 / 19  ≈  850
    with innodb_fill_factor=100 (leaves 1/16 free) ≈ 800
```

**Read it as:** one 16 KB InnoDB internal page routes you to one of ~800
children, so three levels of internal nodes address 800³ ≈ 5×10⁸ leaves.

- `f` — fanout, the branching factor of one node
- `innodb_fill_factor` — the percentage a page is filled during a sorted bulk
  build; 100 still reserves 1/16 of a clustered-index page for growth
  (MySQL 9.7 LTS manual, checked September 2026)

Now the height, for a table of `10^9` rows at 128 bytes each — about 120 rows
per 16 KB leaf, so 8.3 M leaves:

```
  level 3 (root)         1 page
  level 2               13 pages
  level 1           10,400 pages     ← 10,400 × 16 KB = 166 MB
  level 0 (leaf) 8,300,000 pages     ← 133 GB
  ───────────────────────────────────────────────────────
  point lookup = 4 page reads, of which the top 3 levels
  (166 MB) are permanently resident in any sane buffer pool
  ⇒ 1 physical I/O per lookup in steady state
```

> **Key idea.** The reason B-trees still win in 2026 is not the height. It is
> that levels above the leaves are a *tiny fraction* of the index — under
> 0.2% here — so they stay cached for free, and the tree degenerates in
> practice to a hash table with ordered scans attached.

### 3.3 Why the node is a page, and not two pages or half a page

Here is the argument nobody writes down. The cost of one lookup is

```
  T(B) = h(B) · ( L + B / BW )

  h(B) = ceil( log(N_leaves) / log(f(B)) )       f(B) ∝ B
```

**Read it as:** total lookup time is the number of levels times the cost of
fetching one node, where fetching costs a fixed latency plus a transfer time
proportional to node size.

- `L` — device access latency (seek + rotation on HDD; queue + flash read on
  NVMe)
- `BW` — sequential bandwidth of the device
- `h(B)` — tree height; falls *logarithmically* as `B` grows
- `f(B)` — fanout; grows *linearly* as `B` grows

The two terms pull in opposite directions, and the shape of the optimum
depends entirely on `L / BW`:

| Page | Fanout | Levels (8.3M leaves) | Bytes read per lookup |
|---|---|---|---|
| 4 KB | ~205 | 4 | 16 KB |
| 8 KB | ~415 | 3 | 24 KB |
| 16 KB | ~845 | 3 | 48 KB |
| 64 KB | ~3380 | 2 | 128 KB |

```
  1985 HDD:  L = 10 ms, BW = 5 MB/s
    4 KB  → 4 × (10.0 + 0.8) ms = 43.2 ms
    16 KB → 3 × (10.0 + 3.2) ms = 39.6 ms
    64 KB → 2 × (10.0 + 12.8) ms = 45.6 ms      ← optimum near 16 KB
    Latency dominates. Bigger pages are nearly free,
    so buy height reduction with bytes.

  2026 NVMe Gen5 (Micron 9550 class, as of Sept 2026):
    3.3 M random read IOPS, 14 GB/s sequential,
    ~75 µs read latency at queue depth 1
    QD1:   4 KB  → 4 × (75 + 0.3) µs = 301 µs
           16 KB → 3 × (75 + 1.1) µs = 228 µs   ← 16 KB still wins
    QD256: the device is IOPS-limited, not latency-limited.
           3.3 M × 4 KB = 13.2 GB/s ≈ line rate.
           Reading 16 KB per lookup caps you at
           14 GB/s / 16 KB = 875 K lookups/s
           versus 3.3 M with 4 KB pages.         ← 4 KB wins by 3.8×
```

> **Key idea — the page-size argument has flipped once already.** On a
> latency-dominated device, page size is free and you buy height. On an
> IOPS-rich device at depth, page size is the whole budget and you buy
> bandwidth. That is why research engines built for NVMe — LeanStore (VLDB
> 2024) and Umbra — abandoned the fixed 16 KB assumption: LeanStore keeps
> small pages and a virtual-memory-assisted buffer pool, and Umbra uses
> **variable-size** pages in powers of two starting at 64 KiB so a large value
> needs no indirection at all.

The mainstream engines have not moved, and the reason is honest: their
workloads are not QD256 point lookups. As of September 2026 the defaults are
still **InnoDB 16 KB** (`innodb_page_size`, MySQL 8.4 LTS / 9.7 LTS / 26.7
Innovation) and **PostgreSQL 8 KB** (`BLCKSZ`, compile-time; PostgreSQL 18.6
stable, 19 in beta 3 as of August 2026). Both numbers predate NVMe and both
survive because range scans, page-level locking, WAL record size, and
compression block size are all tuned around them. Changing one changes five.

### 3.4 What a B+ tree gives you that a hash index does not

```
  ┌────────────┐   ┌────────────┐   ┌────────────┐
  │ leaf 41    │──▶│ leaf 42    │──▶│ leaf 43    │  sibling chain
  │ 1001..1120 │   │ 1121..1240 │   │ 1241..1360 │
  └────────────┘   └────────────┘   └────────────┘
        ▲                ▲
        └────────┬───────┘
           ┌───────────┐
           │ internal  │  separator keys only, no values
           └───────────┘

  range scan [1050, 1300] = 1 descent + 3 sequential leaf reads
  a hash index = 251 independent random reads
```

The sibling chain is the whole difference between B-tree and B+ tree, and it
is why every relational engine uses B+: values live only in leaves, so leaves
are dense and chainable, and internal nodes hold more separators per page.

> **Java dev note.** The JVM analogue of the buffer pool is not the heap — it
> is the OS page cache plus whatever your engine mmaps. Lucene stopped caching
> index data on the heap years ago and relies on `MMapDirectory` plus the page
> cache, which is why a 64 GB Elasticsearch box is configured with a **31 GB**
> heap (staying under the compressed-oops threshold) and the other 33 GB left
> deliberately free. Your `-Xmx` is not the cache; it is the thing competing
> with the cache.

Page layout, split/merge protocols, latch coupling and WAL are deliberately
out of scope here — they are
[Database-Internals](../../System-Design/Database-Internals/01-Storage-Engine-Internals.md)
and the
[B-Tree Basics](../../Books/Database-Internals-Book/02-B-Tree-Basics.md) /
[B-Tree Variants](../../Books/Database-Internals-Book/06-B-Tree-Variants.md)
notes. What this document owns is the cost model above and what happens when
you change the node's *contents* rather than its size — which is the next
section.

---

## 4. Bε-trees and fractal trees: buying writes with reads

### 4.1 The felt problem, in one number

A B+ tree's insert path is beautiful for reads and catastrophic for random
writes:

```
  INSERT one 128-byte row at a random key, 133 GB index
  ───────────────────────────────────────────────────────
  read  4 pages (3 cached, 1 physical)
  dirty 1 leaf page                      = 16384 bytes
  logical data written                   =   128 bytes
  ───────────────────────────────────────────────────────
  write amplification = 16384 / 128 = 128×
```

At 1 M inserts/s that is 16 GB/s of device writes for 128 MB/s of user data.
No SSD survives that, and the endurance arithmetic is worse than the
bandwidth arithmetic. This is the same three-way amplification trade that
LSM-trees answer; see the storage-engine notes for the LSM half. The
**Bε-tree** answers it inside the B-tree shape.

### 4.2 The idea in one picture

```
       B-TREE NODE                  Bε-TREE NODE
   ┌──────────────────┐        ┌──────────────────────┐
   │ pivots  (all B)  │        │ pivots     (B^ε)     │
   │                  │        ├──────────────────────┤
   │                  │        │ message buffer       │
   │                  │        │ (B − B^ε)            │
   │                  │        │ [ins k=9  v=…]       │
   │                  │        │ [del k=41]           │
   │                  │        │ [upd k=17 +1]        │
   └──────────────────┘        └──────────────────────┘
        fanout B                  fanout B^ε, and a
                                  place to PARK writes

   an insert = append one message to the ROOT buffer.
   when a buffer fills, FLUSH: move the messages destined
   for one child down, in ONE I/O, all together.
```

The trick is amortisation by batching. A single write never travels to a leaf
on its own. It rides down one level at a time, in the company of every other
message headed the same way, and one I/O carries `Θ(B^(1-ε))` of them.

### 4.3 The two bounds

```
  ε ∈ (0, 1]   ("epsilon", the pivot/buffer split knob)

  fanout      = B^ε
  buffer      = B − B^ε ≈ B  messages
  per flush   = B^(1-ε)  messages moved by one I/O

                        log_B N       log B^ε N
  search  =  O( ───────── )  =  O( log_{B^ε} N )
                           ε

                            log_B N
  insert  =  O( ────────────────────────── )
                    ε · B^(1-ε)
```

**Read it as:** searching costs one I/O per level and there are `1/ε` times as
many levels as a B-tree; inserting costs one level-crossing per message, but
each crossing is shared with `B^(1-ε)` siblings, so the per-insert cost is
divided by that factor.

- `ε` (epsilon) — the fraction of a node's space given to pivots rather than
  to buffered messages; `ε = 1` is a plain B-tree
- `B` — node capacity in messages
- `N` — number of keys

| ε | Fanout | Search I/Os | Insert I/Os |
|---|---|---|---|
| 1 | `B` | `log_B N` | `log_B N` |
| 1/2 | `√B` | `2 log_B N` | `2 log_B N / √B` |
| 1/4 | `B^0.25` | `4 log_B N` | `4 log_B N / B^0.75` |
| →0 | 2 | `log2 N` | `log2 N / B` |

### 4.4 Worked micro-example, small honest numbers

Take a 64 KB node holding 64-byte messages, so `B = 1024`, and `N = 10^9`
keys. `log_B N = log2(10^9)/log2(1024) = 29.9/10 ≈ 3`.

```
  ε = 1  (B-tree)
    fanout 1024, height 3
    search = 3 I/Os
    insert = 1 leaf write (the path is cached) → 1 I/O
    write amp = 65536 B / 64 B = 1024×      ← the disaster

  ε = 1/2 (the shipped choice)
    fanout √1024 = 32, height = log_32(10^9) = 29.9/5 ≈ 6
    search = 6 I/Os                        ← 2× worse
    insert = 6 / 32 = 0.19 I/Os            ← 5.3 inserts per I/O
    each message is copied 6 times, 64 B each, and every
    copy rides a full 64 KB flush that carries 1024 of them
    write amp ≈ 6 × 64 / 64 = 6×           ← 170× better

  ε → 0
    fanout 2, height 30
    search = 30 I/Os                       ← unusable
    insert = 30 / 1024 = 0.03 I/Os
```

`ε = 1/2` is not a coincidence. It is the point where the derivative of the
search penalty (`1/ε`, growing) crosses the derivative of the insert benefit
(`B^(1-ε)`, shrinking) for realistic `B`, which is why every shipped
implementation picks it.

> **Key idea.** A Bε-tree is a B-tree that has been told the truth about
> devices: an I/O costs the same whether it moves 64 bytes or 64 KB, so never
> spend one on a single row. The LSM-tree reaches the same conclusion by a
> different route — sort runs and merge them — and pays for it with read
> amplification across levels instead of with tree height.

### 4.5 Who actually shipped this

| System | Structure | Status (Sept 2026) |
|---|---|---|
| TokuDB / TokuMX | Fractal tree | dead: unsupported from Percona Server 8.0.28-19 (May 2022) |
| BetrFS | Bε-tree in-kernel FS | research (FAST 2015, TOS 2015) |
| SplinterDB | STBε-tree | open source, "not for production until 1.0" |
| PerconaFT | Fractal tree | archived with TokuDB |

The honest history: **fractal trees** (Bender, Farach-Colton, Kuszmaul et al.;
commercialised as Tokutek) are Bε-trees with a specific flushing schedule and
patented packaging. TokuDB shipped inside MySQL for a decade and lost — not on
the data structure, which was correct, but on the ecosystem. It could not
match InnoDB on crash recovery maturity, tooling, and replication integration,
and it arrived just as RocksDB made LSM the default answer to the same
question with a far larger contributor base.

**SplinterDB** (Conway et al., USENIX ATC 2020) is the live descendant. Its
**STBε-tree** combines Bε-tree message buffers with LSM-style size-tiered
compaction to expose I/O and CPU concurrency, and the paper reports **6–10×**
RocksDB's insertion throughput, **2–2.6×** on point queries, and **2×** less
write amplification. As of September 2026 its own README still says it is not
recommended for production before 1.0 — which is the useful lesson. The
structure was never the hard part.

> **Java dev note.** The Bε-tree buffer is a `BlockingQueue` that happens to
> live inside a tree node, and flushing is `drainTo(list, n)`. You already
> apply this reflex when you batch JDBC statements or set Kafka producer
> `linger.ms` above zero: you deliberately add latency to a single item so that
> the *system* moves a full transfer unit. A Bε-tree does the same thing
> recursively, once per level, and the resulting bound is the formula in §4.3.

---

## 5. Skip lists: balance without rotations

### 5.1 The idea in one picture

```
  L3  HEAD ────────────────────────────────────▶ NIL
  L2  HEAD ──────────▶ 17 ─────────────────────▶ NIL
  L1  HEAD ──▶ 6 ────▶ 17 ─────────▶ 41 ───────▶ NIL
  L0  HEAD ──▶ 6 ▶ 9 ▶ 17 ▶ 23 ▶ 30 ▶ 41 ▶ 55 ─▶ NIL

  search(30): start top-left, go RIGHT while next ≤ target,
              else go DOWN.
              L3: NIL > 30 → down
              L2: 17 ≤ 30 → right; NIL > 30 → down
              L1: 41 > 30 → down
              L0: 23 ≤ 30 → right; 30 found
              4 comparisons, no rotations, no rebalancing
```

Each node is promoted to the next level with probability `p`, independently,
at insert time. There is no global invariant to repair — the shape is a
sample, not a construction — so **nothing ever rotates**. That single property
is why skip lists exist in production code.

### 5.2 The expected cost, derived backwards

Analyse the search path **in reverse**, from the target node upward. At each
step of the reversed path you are at some node at some level; the previous
step was either "came down from the level above" (probability `p`, because
that node was promoted) or "came from the left" (probability `1-p`).

```
  C(k) = expected reversed-path cost to climb k levels
  C(k) = p·(1 + C(k-1))  +  (1-p)·(1 + C(k))
  ⇒ C(k) = 1/p + C(k-1)  ⇒  C(k) = k/p

  expected levels  k = log_{1/p} n
  expected cost    = (1/p) · log_{1/p} n
                   = log2(n) / ( p · log2(1/p) )
  expected forward pointers per node = 1/(1-p)
```

**Read it as:** climbing one level costs `1/p` horizontal steps on average, and
you must climb `log_{1/p} n` levels, so the search is logarithmic with a
constant that depends only on the coin.

- `p` — promotion probability; the only tuning knob
- `1/(1-p)` — the space cost, in pointers per node

| p | Search cost | Pointers/node | Used by |
|---|---|---|---|
| 1/2 | `2·log2 n` | 2.00 | Pugh's original (CACM 1990) |
| 1/4 | `2·log2 n` | 1.33 | Redis, `ConcurrentSkipListMap` |
| 1/8 | `2.67·log2 n` | 1.14 | space-tight variants |

`p = 1/4` is the sweet spot and the arithmetic shows why: it has the *same*
expected search cost as `p = 1/2` while using **33% fewer pointers**. Redis
hard-codes exactly this (`ZSKIPLIST_P 0.25`, `ZSKIPLIST_MAXLEVEL 32` in
`t_zset.c`, checked September 2026); 32 levels covers `4^32 = 1.8×10^19`
elements, so the cap never binds.

### 5.3 Why concurrency engineers love it

```
  RED-BLACK INSERT              SKIP LIST INSERT
  ────────────────              ─────────────────
  insert at leaf                pick level L ~ Geom(p)
  recolour                      for i in 0..L:
  rotate (touches 3 nodes         CAS(prev[i].next[i],
   + parent + grandparent)             succ, newNode)
  may cascade to the root
                                each CAS is INDEPENDENT and
  ⇒ must lock a subtree,        touches ONE pointer. A reader
    or the whole tree           traversing at level i sees
                                either the old or new list,
                                both of which are valid.
```

The structural claim: a skip list mutation is a set of **single-word,
independently-linearizable splices**, so it can be made lock-free with plain
CAS and no descriptor protocol. A balanced tree mutation is a **multi-node
structural rewrite**, so it cannot. That is the entire argument, and it is why
the only lock-free ordered map in the JDK is a skip list.

### 5.4 Where it ships, with the interesting detail

| System | Use | Detail |
|---|---|---|
| Redis / Valkey | ZSET above 128 elements | skiplist + hashtable; `span` per level |
| RocksDB | memtable (default) | `InlineSkipList`, only memtable allowing concurrent writes |
| LevelDB / HBase | memtable / MemStore | HBase used `ConcurrentSkipListMap` directly |
| JDK | `ConcurrentSkipListMap` | Doug Lea, after Fraser's lock-free design |

The Redis detail is worth stealing. Each forward pointer stores a **span** —
how many level-0 nodes it jumps over. Summing spans along the search path
gives `ZRANK` in `O(log n)`, which turns the skip list into an
**order-statistic** structure for free. That is the same job §6's Fenwick tree
does, solved by a different structure, and it is why a Redis leaderboard can
answer "what rank is this player" without a second index.

RocksDB's default remains the skip list memtable with
`allow_concurrent_memtable_write` on — the hash-based and vector memtables
exist but cannot take concurrent inserts. An April 2026 RocksDB proposal
(issue #14627) goes further and removes the `WriteThread` group-commit
coordination around it entirely, keeping the same concurrent-insert-safe skip
list path.

### 5.5 The honest counter-argument

```
  IN-MEMORY, 10^6 keys, warm:
    skip list search  ≈ 2·log2(10^6) ≈ 40 pointer derefs
                      ≈ 20–40 cache misses (nodes are scattered)
    B+ tree (256-way) ≈ 3 nodes, each 1–4 cache lines
                      ≈ 6–10 cache misses
    ART / radix       ≈ 4–8 node visits, prefix-compressed
```

A skip list is a *pointer* structure and pays a cache miss per level. In-memory
B+ trees and adaptive radix trees beat it by 2–4× on read throughput, because
they amortise one cache line over many keys. The skip list wins when you need
**lock-free
concurrency more than you need throughput**, or when the structure is
write-dominated and short-lived (a memtable), or when you want an
implementation that fits on one page and cannot be got wrong.

> **Java dev note.** `ConcurrentSkipListMap` is the right default whenever you
> need a *concurrent sorted* map, and the wrong default otherwise: for
> single-threaded sorted access `TreeMap` is faster, and for concurrent
> *unsorted* access `ConcurrentHashMap` is 5–10× faster. Also note
> `ConcurrentSkipListMap.size()` is `O(n)` — it walks the bottom list — which
> is a real production surprise when someone puts it in a metrics gauge that
> fires every 10 seconds.

---

## 6. Fenwick trees: prefix sums that update in log time

### 6.1 The problem

```
  ┌──────────────────┬──────────┬──────────┐
  │ representation   │ query    │ update   │
  ├──────────────────┼──────────┼──────────┤
  │ raw array        │ O(n)     │ O(1)     │
  │ prefix sums      │ O(1)     │ O(n)     │
  │ Fenwick tree     │ O(log n) │ O(log n) │
  └──────────────────┴──────────┴──────────┘
```

Neither extreme is usable when reads and writes interleave. The Fenwick tree
(Fenwick, *Software: Practice and Experience* 24(3), 1994) is the balanced
point, and it does it in exactly `n` words of storage with no pointers at all.

### 6.2 The mechanism: one line of bit arithmetic

Index the array from 1. Define `lowbit(i) = i & -i`, the value of the lowest
set bit of `i`. Then:

```
  tree[i] covers the half-open range ( i − lowbit(i),  i ]

  prefix(i):  s = 0
              while i > 0:  s += tree[i];  i -= i & -i
  update(i,d): while i ≤ n: tree[i] += d;  i += i & -i
```

**Read it as:** the cell at index `i` stores the sum of the last `lowbit(i)`
elements ending at `i`; a prefix query peels off one set bit of `i` at a time,
and an update walks the chain of cells whose ranges contain `i`.

- `lowbit(i)` — `i & -i` in two's complement; for `i = 12 = 1100b`, `-i` is
  `...10100b`, so `i & -i = 100b = 4`
- number of loop iterations for `prefix(i)` = `popcount(i)` ≤ `log2 n`

### 6.3 Worked example, traced completely

```
  a[1..8] = [ 3, 1, 4, 1, 5, 9, 2, 6 ]

  i   binary  lowbit  covers        tree[i]
  ──  ──────  ──────  ──────────    ───────
  1    0001     1     (0,1]  a1        3
  2    0010     2     (0,2]  a1+a2     4
  3    0011     1     (2,3]  a3        4
  4    0100     4     (0,4]  a1..a4    9
  5    0101     1     (4,5]  a5        5
  6    0110     2     (4,6]  a5+a6    14
  7    0111     1     (6,7]  a7        2
  8    1000     8     (0,8]  a1..a8   31

  As a picture of coverage:
    1  2  3  4  5  6  7  8
    ┌──┐                        tree[1]
    ┌─────┐                     tree[2]
          ┌──┐                  tree[3]
    ┌───────────┐               tree[4]
                ┌──┐            tree[5]
                ┌─────┐         tree[6]
                      ┌──┐      tree[7]
    ┌───────────────────────┐   tree[8]

  QUERY prefix(7):
    i=7 (0111): s = tree[7] = 2      ; 7 − 1 = 6
    i=6 (0110): s = 2 + tree[6] = 16 ; 6 − 2 = 4
    i=4 (0100): s = 16 + tree[4] = 25; 4 − 4 = 0
    3 probes = popcount(7) = 3
    check: a1..a7 = 31 − 6 = 25   ✓

  UPDATE a[3] += 2:
    i=3: tree[3] = 4→6 ; 3 + 1 = 4
    i=4: tree[4] = 9→11; 4 + 4 = 8
    i=8: tree[8] = 31→33; 8 + 8 = 16 > 8, stop
    3 writes; prefix(7) now 2 + 14 + 11 = 27 = 25 + 2  ✓

  BUILD in O(n) — not O(n log n):
    copy a into tree, then
    for i = 1..n:  j = i + (i & -i);  if j ≤ n: tree[j] += tree[i]
```

### 6.4 The operation nobody teaches: Fenwick `select`

The reason Fenwick invented this was **adaptive arithmetic coding**, and the
coder needs the *inverse* of `prefix`: given a cumulative count `t`, find the
smallest `i` with `prefix(i) ≥ t`. A Fenwick tree does it by binary lifting
over the same array, in `O(log n)` with no extra structure:

```
  select(t): pos = 0
             for k = highest power of two ≤ n, halving:
               if pos + k ≤ n and tree[pos+k] < t:
                 pos += k;  t -= tree[pos]
             return pos + 1
```

**Read it as:** walk down the implicit binary tree from the top bit, taking the
right branch whenever the left subtree's total is still below the target.

That single operation is why the structure has survived 30 years: it makes a
Fenwick tree a **dynamic order-statistic index**. Sample a symbol from an
adaptive frequency table, find the k-th smallest live key, pick a weighted
random shard — all the same call. Brent Yorgey's ICFP 2025 paper *"You Could
Have Invented Fenwick Trees!"* derives the whole structure from the segment
tree by exactly this route, and is the clearest modern write-up.

> **Java dev note.** `long[] tree = new long[n + 1]` and nothing else. For
> `n = 10^6` that is 8 MB, contiguous, and each of the ~20 probes touches one
> cache line; `i & -i` compiles to `neg` + `and`, two instructions with no
> branch. Use `long`, not `int` — the classic production bug is a Fenwick tree
> of request counts that silently wraps after 2.1 billion. Compare a segment
> tree at `4n` or `2n` words and a `TreeMap<Integer,Long>` at ~48 bytes per
> entry plus a pointer chase per level.

---

## 7. Segment trees: any associative fold over any range

### 7.1 What Fenwick cannot do

A Fenwick tree exploits **invertibility**: `sum[l,r) = prefix(r) − prefix(l)`.
Take that away — you want `min`, `max`, `gcd`, "leftmost zero", or a matrix
product — and prefix subtraction is meaningless. The segment tree drops the
requirement and keeps only **associativity**.

```
                    [0,8) 31
             ┌────────────┴────────────┐
         [0,4) 9                    [4,8) 22
      ┌──────┴──────┐            ┌──────┴──────┐
   [0,2) 4       [2,4) 5      [4,6) 14      [6,8) 8
    ┌──┴──┐       ┌──┴──┐      ┌──┴──┐       ┌──┴──┐
    3     1       4     1      5     9       2     6

  Any range decomposes into ≤ 2·ceil(log2 n) canonical nodes:
  at each level, at most one node is taken from the left
  frontier and at most one from the right frontier.
```

### 7.2 The iterative layout, which is the one to ship

Store the tree in an array of size `2n`: leaves at `[n, 2n)`, and
`t[i] = op(t[2i], t[2i+1])`. No recursion, no `4n` allocation, no pointers.

```
  build:   for i = n−1 down to 1: t[i] = op(t[2i], t[2i+1])
  update(i,v): i += n; t[i] = v
               while i > 1: i >>= 1; t[i] = op(t[2i], t[2i+1])
  query(l,r):  res = identity; l += n; r += n
               while l < r:
                 if l & 1: res = op(res, t[l++])
                 if r & 1: res = op(res, t[--r])
                 l >>= 1;  r >>= 1
               return res
```

### 7.3 Worked example, traced

Same array, zero-indexed, `n = 8`, sum query over `[2, 7)`:

```
  t[8..15] = 3 1 4 1 5 9 2 6
  t[7]=t[14]+t[15]= 8    t[6]=t[12]+t[13]=14
  t[5]=t[10]+t[11]= 5    t[4]=t[8] +t[9] = 4
  t[3]=t[6] +t[7] =22    t[2]=t[4] +t[5] = 9
  t[1]=t[2] +t[3] =31

  query(2,7):  l = 10, r = 15, res = 0
   iter 1: l=10 even → skip
           r=15 odd  → r=14, res += t[14]=2  → res=2
           l=5, r=7
   iter 2: l=5 odd   → res += t[5]=5 → res=7, l=6
           r=7 odd   → r=6, res += t[6]=14 → res=21
           l=3, r=3  → loop ends
   answer 21
   check: a[2..6] = 4+1+5+9+2 = 21   ✓
   3 canonical nodes touched: t[14], t[5], t[6]
```

### 7.4 Segment tree or Fenwick? A decision table

| Need | Fenwick | Segment tree |
|---|---|---|
| Invertible op (sum, xor) | yes, `n` words | yes, `2n` words |
| min / max / gcd | no | yes |
| Range update + range query | 2 trees, sum only | lazy propagation |
| Constant factor | ~1 cache line/probe | 2–3× slower |
| Lines of code | 6 | 25–200 |

Lazy propagation, dynamic/implicit segment trees over `10^9` coordinates, and
production Java templates are owned by
[Leetcode · Segment Trees and Lazy Propagation](../../Leetcode/Advanced-Hard-Patterns/01-Segment-Trees-and-Lazy-Propagation.md);
this document does not repeat them.

### 7.5 The infrastructure version you have already deployed

Explicit segment trees are rare in backend code, and the reason is interesting:
**analytical systems build a one-level segment tree and stop.** A ClickHouse
`MergeTree` part is split into granules of 8192 rows; the sparse primary index
plus a `minmax` skip index stores the min and max of each granule. A query with
`WHERE ts BETWEEN …` compares against those aggregates and skips whole
granules. That is precisely the internal-node aggregate of a segment tree,
flattened to one level because the data is immutable and the fanout is 8192, so
one level already prunes 99.99% of the rows.

> **Key idea.** When data is append-only and blocks are large, a *flat* array of
> per-block aggregates beats a tree — the tree's height was only ever there to
> support updates. Recognising a segment tree that has been flattened into a
> zone map is worth more in a design review than being able to code one from
> memory.

---

## 8. Interval trees: which intervals cover this point?

### 8.1 Why a BST on start fails

```
  Query: which intervals contain t = 14?
  Sorted by start:
    [1, 30]   ██████████████████████████████
    [2,  6]   ████
    [8, 12]         ████
    [10,20]           ██████████
    [16,25]                 █████████
                            ▲ t = 14

  A BST on the START key cannot prune the right subtree:
  everything with start ≤ 14 is a candidate, and that is
  most of the tree. The END key is invisible to the BST.
```

### 8.2 The augmentation, and the pruning proof

Store intervals in a balanced BST keyed by `low`. Augment each node `x` with
`x.max` = the maximum `high` in `x`'s entire subtree. Search for an interval
overlapping the query `q`:

```
  search(x, q):
    if x = NIL:                      return NIL
    if overlap(x.interval, q):       return x
    if x.left ≠ NIL and x.left.max ≥ q.low:
                                     return search(x.left, q)
    else                             return search(x.right, q)
```

**Read it as:** go left only if the left subtree contains at least one interval
that ends at or after the query starts; otherwise the entire left subtree is
provably useless.

The proof of the `else` branch is two lines and worth knowing, because it is
the only non-obvious step. If we go right, either `x.left = NIL` (trivial), or
`x.left.max < q.low`. In the second case, every interval `i` in the left
subtree has `i.high ≤ x.left.max < q.low`, so `i` ends strictly before `q`
starts, so no interval in the left subtree can overlap `q`. Correct pruning,
`O(log n)` to find one overlap.

### 8.3 The complexity nuance people get wrong

| Query | Augmented BST | Centered interval tree |
|---|---|---|
| Find *one* overlap | `O(log n)` | `O(log n)` |
| Report *all* `k` overlaps | `O(k log n)` | `O(log n + k)` |
| Insert / delete | `O(log n)` | rebuild, or amortised |
| Space | `O(n)` | `O(n)` |

The CLRS augmented red-black tree is dynamic and reports one overlap in
`O(log n)`; enumerating all `k` costs `O(k log n)`. The **centered** interval
tree (de Berg et al.) achieves the output-sensitive `O(log n + k)` by storing,
at each node, the intervals crossing a centre point sorted twice — once by
left endpoint and once by right — but it is far more awkward to update. Say
which one you mean in a design review.

### 8.4 Worked example

```
  Intervals, keyed by low:            max = subtree max high
                 [10,20] max=30
              ┌────────┴────────┐
        [2,6] max=30        [16,25] max=25
       ┌────┴────┐
   [1,30] max=30  [8,12] max=12

  Query q = [14,14]  ("which intervals contain 14?")

  at [10,20]: overlap? 10 ≤ 14 ≤ 20 → YES, report [10,20]
  keep enumerating (report-all traversal):
  left child [2,6]: max=30 ≥ 14 → descend
    at [2,6]: 6 < 14 → no overlap
    left [1,30]: max=30 ≥ 14 → descend
      at [1,30]: 1 ≤ 14 ≤ 30 → YES, report [1,30]
    right [8,12]: max=12 < 14 → PRUNE, subtree skipped
  right child [16,25]: 16 > 14 → no overlap; its
    left subtree is empty → done

  answer: [10,20], [1,30]
  nodes visited: 4 of 5; one subtree pruned on max
```

### 8.5 The two real deployments

**Linux kernel.** `lib/interval_tree.c` and the
`INTERVAL_TREE_DEFINE` template build interval trees on top of the **augmented
rbtree** API (`include/linux/rbtree_augmented.h`). Michel Lespinasse introduced
them in v3.7 (2012) to replace the old `prio_tree`. The two headline users are
`vma_interval_tree` over `mapping->i_mmap` — "which VMAs map this file range?",
which every `truncate` and every page-reclaim reverse-mapping walk needs — and
`anon_vma_interval_tree` for anonymous rmap. DRM, RDMA and MMU notifiers use
the same generic template. This is the single most-executed interval tree on
Earth, and it is 300 lines of C.

**Genomics.** Heng Li's `cgranges` / `bedtk` (*Bioinformatics* 37(9):1315,
2021) replaces the pointer tree with an **implicit interval tree**: sort the
intervals by start into a flat array, treat the array as an implicit complete
binary tree (like a heap), and store in each position the max end of its
implicit subtree. Traversal is index arithmetic, not pointer chasing. The paper
reports bedtk "several to tens of times faster" than BEDTools with less memory,
and notes honestly that CITree, IAITree, NCList and AIList are all *broadly
comparable* once implemented carefully — the win came from the memory layout,
not the asymptotics.

> **Java dev note.** The JDK has no interval tree, and most of the time you do
> not need one. If your intervals are **disjoint** — a time-based partition
> map, an IP allocation table, a rate-limit window map — the right structure is
> `TreeMap<Long, V>` plus `floorEntry(t)`, which is `O(log n)` and already in
> the JDK. Guava's `TreeRangeMap` is that pattern with the boundary handling
> written for you, and `ImmutableRangeMap` is a binary search over a sorted
> array. Reach for a real interval tree only when intervals genuinely **overlap
> each other**, which is rarer than it feels.

---

## 9. Range minimum query and sparse tables

### 9.1 The idempotence trick

For `min` (or `max`, `gcd`, `and`, `or`) overlapping is harmless:
`min(A, B) = min(A, B ∪ A)`. That one property buys `O(1)` queries.

```
  sp[k][i] = min over a[ i , i + 2^k )

  sp[0][i] = a[i]
  sp[k][i] = min( sp[k-1][i], sp[k-1][i + 2^(k-1)] )

  query(l, r):  k = floor( log2(r - l) )
                return min( sp[k][l], sp[k][r - 2^k] )
```

**Read it as:** precompute the minimum of every power-of-two-length window, then
cover any range with **two** such windows that overlap in the middle; because
`min` is idempotent, the double-counted middle costs nothing.

- `k` — `31 - Integer.numberOfLeadingZeros(r - l)` on the JVM, one instruction
- build: `O(n log n)` time and space; query: `O(1)`, two array reads

### 9.2 Worked example

```
  a = [ 3, 1, 4, 1, 5, 9, 2, 6 ]      (0-indexed, n = 8)

  k=0  3  1  4  1  5  9  2  6
  k=1  1  1  1  1  5  2  2
  k=2  1  1  1  1  2
  k=3  1

  query [2, 7)  → length 5, k = floor(log2 5) = 2
    min( sp[2][2], sp[2][7 - 4] ) = min( sp[2][2], sp[2][3] )
                                  = min( 1, 1 ) = 1
    windows used: a[2..5] and a[3..6]; a[3] and a[4]
    are counted twice and it does not matter
  check: min(4,1,5,9,2) = 1   ✓
```

### 9.3 The three tiers, and when each is right

| Structure | Build | Query | Space | Dynamic |
|---|---|---|---|---|
| Sparse table | `O(n log n)` | `O(1)` | `n log n` words | no |
| Segment tree | `O(n)` | `O(log n)` | `2n` words | yes |
| Fischer-Heun | `O(n)` | `O(1)` | `2n + o(n)` **bits** | no |

The third row is the succinct one and it is remarkable. Fischer & Heun (*SIAM
J. Comput.* 40(2):465–492, 2011) show that RMQ needs no access to the array at
all: build the **Cartesian tree** of `a`, encode it in `2n + o(n)` bits as a
balanced-parenthesis sequence, and answer RMQ as an LCA query on that
encoding. For `n = 10^6` that is 250 KB versus the sparse table's 80 MB — a
320× difference for the same `O(1)` query. `sdsl-lite`'s `rmq_succinct_sct`
is the shipped implementation.

The equivalences behind that are worth memorising, because they turn one
solved problem into four:

```
  RMQ on an array  ⇔  LCA on its Cartesian tree
  LCA on a tree    ⇔  ±1 RMQ on its Euler tour
  LCE on a string  ⇔  RMQ on its LCP array   (see doc 17)
```

> **Java dev note.** `int[][] sp = new int[logn][n]` for `n = 10^6` is 20 rows
> × 4 MB = **80 MB** and it is the reason people quietly abandon sparse tables
> in JVM services. Two escapes: flatten to a single `int[]` with manual
> striding to kill the 20 array headers and the pointer indirection, or drop to
> a two-level "sparse table over block minima" that costs `O(n)` space and one
> extra scan of ≤ 64 elements per query. Measure before you assume the
> `O(1)` matters — a segment tree's `log n` is 20 cache-friendly reads.

---

## 10. Union-find, and where the inverse Ackermann actually comes from

### 10.1 The structure in five lines

```
  parent[x] : int    — parent, or self if root
  rank[x]   : byte   — an UPPER BOUND on subtree height

  find(x)      : follow parents to the root
  union(x,y)   : link the smaller-rank root under the larger

  HEURISTIC 1  union by rank — bounds height at log2 n
  HEURISTIC 2  path compression — flattens what you walked
```

### 10.2 Worked example, traced

```
  make 0..7 ; union(0,1) union(2,3) union(0,2)
              union(4,5) union(6,7) union(4,6) union(0,4)

  0 (rank 3)
  ├── 1
  ├── 2 (rank 1) ── 3
  └── 4 (rank 2)
      ├── 5
      └── 6 (rank 1) ── 7

  find(7) with PATH HALVING:
    x=7: parent[7]=6 → parent[7] = parent[6] = 4 ; x = 4
    x=4: parent[4]=0 → parent[4] = parent[0] = 0 ; x = 0
    x=0: root. 2 iterations, 2 extra stores.

  0 (rank 3)                  ranks NEVER decrease, so rank
  ├── 1                       is only a bound after
  ├── 2 ── 3                  compression, not the height
  ├── 4 ── 5
  │   └── 6 ── 7   (7 now also a direct child of 4)
  └── (7 → 4 → 0)

  find(7) again: 1 iteration. The path paid for itself.
```

### 10.3 The bounds, in order of honesty

| Heuristics | Amortised cost per op |
|---|---|
| Neither | `O(n)` |
| Path compression only | `O(log_{1+m/n} n)` (Tarjan–van Leeuwen 1984) |
| Union by rank only | `O(log n)` |
| Both | `O(α(m,n))` (Tarjan 1975) |
| Lower bound, any structure | `Ω(α(m,n))` (Fredman–Saks 1989) |

The last row is the one people miss. Fredman and Saks proved an
`Ω(α(m,n))` **amortised lower bound in the cell-probe model**, so Tarjan's
upper bound is not merely the best known — it is optimal. There is no `O(1)`
union-find, and if someone claims one, they have changed the model.

### 10.4 Where `α` comes from — the `log*` derivation, done properly

The full Ackermann analysis is long, but the `log*` version is short, honest,
and shows exactly where the inverse function is born. Three rank facts:

```
  F1  rank(x) changes only while x is a ROOT; once x acquires
      a parent, rank(x) is frozen forever.
  F2  a node of rank r had ≥ 2^r nodes in its subtree at the
      moment it reached rank r  ⇒  #{x : rank(x) = r} ≤ n/2^r
  F3  ranks STRICTLY INCREASE along any path to the root.
```

Now bucket the ranks by the **tower function** `T(0)=1, T(j)=2^T(j-1)`:

```
  bucket B_j = { r : T(j-1) < r ≤ T(j) }
  since rank ≤ log2 n, the number of buckets is log* n
    B_0={0,1} B_1={2} B_2={3,4} B_3={5..16}
    B_4={17..65536} B_5={65537..2^65536}
```

Charge each parent-pointer step of a `find` to one of two accounts:

```
  ACCOUNT A (the find itself)
    the step crosses a bucket boundary, or lands on the root.
    By F3 ranks increase along the path, so this happens at
    most (log* n) + 2 times per find.

  ACCOUNT B (the node u)
    u and its parent are in the SAME bucket B_j. Path
    compression now reattaches u to a strictly higher-ranked
    node (F3), so u can be charged at most |B_j| ≤ T(j) times
    before its parent's rank escapes bucket j forever.

  Total account-B charges over the whole run:
    Σ_j  T(j) · #{ x : rank(x) ∈ B_j }
      ≤  Σ_j  T(j) · Σ_{r > T(j-1)} n / 2^r        (by F2)
      ≤  Σ_j  T(j) · n / 2^T(j-1)
      =  Σ_j  T(j) · n / T(j)      (since 2^T(j-1) = T(j))
      =  n  per bucket  =  n · log* n  total
```

**Read it as:** each `find` pays `log* n` directly, and every other step is
paid for by a node whose parent's rank is about to jump out of its bucket —
and a node can only be squeezed out of `log* n` buckets in its life.

Total: `O((m + n) log* n)`, i.e. `O(log* n)` amortised. Tarjan's `α` bound is
this same argument with the tower buckets replaced by **Ackermann-level**
buckets, which are the coarsest bucketing for which the two accounts still
balance. That is the whole role of Ackermann's function here: it is not
mystical, it is the exact rate at which you are allowed to widen the buckets.

```
  A_0(x) = x + 1
  A_k(x) = A_{k-1} applied (x+1) times to x
  α(n)   = min { k : A_k(1) ≥ n }

  A_1(1)=3   A_2(1)=7   A_3(1)=2047
  A_4(1) = a tower of 2s of height 2049
  ⇒ α(n) ≤ 4 for every n you will ever allocate
```

- `α` (alpha) — the inverse Ackermann function; grows slower than `log* `,
  slower than `log** `, slower than any fixed iterate of `log`

### 10.5 In practice

```java
  int find(int x) {                    // path halving
    while (parent[x] != x) {
      parent[x] = parent[parent[x]];   // one extra store
      x = parent[x];
    }
    return x;
  }
```

Path **halving** matches full two-pass compression asymptotically, needs no
recursion and no second pass, and touches one cache line per iteration. With
union by size (an `int[]`, easier to reason about than rank and equally good)
it is the version to ship.

Real deployments, past the textbook Kruskal use in
[19 Advanced Graph Algorithms](../Part-4-Strings-and-Graphs/19-Advanced-Graph-Algorithms.md):

| Where | What it merges |
|---|---|
| `rustc` (`ena` crate) | type variables during Hindley-Milner unification |
| Cranelift `aegraph` | e-classes in the e-graph mid-end (since 2022) |
| Image segmentation | pixel regions (Felzenszwalb-Huttenlocher) |
| Parallel CC (Jayanti-Tarjan) | fastest connected components on CPU **and** GPU |

**Unification is union-find.** Every time a compiler decides that `?T0` and
`?T1` are the same type, it is a `union`; every time it resolves a variable to
a concrete type, it is a `find`. `rustc` extracted its implementation as the
`ena` crate precisely because it is the same object.

The concurrent story matured recently: the **Jayanti-Tarjan** randomised
CAS-only concurrent DSU (PODC 2016; *Distributed Computing*, 2021) has the
same expected work bound even against an adversarial scheduler, was
machine-verified strongly linearizable at POPL 2024, and is reported as the
fastest connected-components engine on both CPUs and GPUs (HOPC 2024).

> **Java dev note.** `int[] parent` and `int[] size`, never
> `Map<String, Node>`. Ten million elements is 80 MB of two flat arrays with
> every `find` hitting L2, versus 400+ MB of objects with a random cache miss
> per hop at 80–100 ns. Interning your keys to dense `int` ids once at build
> time is the highest-leverage change in JVM graph code — it beats every
> micro-optimisation inside the algorithm, and `fastutil`'s
> `Object2IntOpenHashMap` is the interning table you want.

---

## 11. Succinct structures: paying the information-theoretic price and no more

### 11.1 The three-way definition

Let `Z` be the information-theoretic minimum — `log2` of the number of
distinct objects of this kind and size.

```
  implicit   Z + O(1) bits      e.g. a binary heap in an array
  succinct   Z + o(Z) bits      the subject of this section
  compact    O(Z) bits          e.g. 2Z; "constant factor" wins

  and the requirement that makes it hard:
  the structure must answer its queries WITHOUT decompression.
```

**Read it as:** succinct means the overhead is asymptotically negligible
relative to the content, and the structure stays *queryable in place*.

- `Z` — the entropy floor; for `n`-node ordinal trees, `Z = 2n − Θ(log n)`
  bits, because there are `Catalan(n) ≈ 4^n / (n^1.5 √π)` of them
- `o(Z)` — overhead that vanishes as a fraction; in practice 3–4%, not 0%

A pointer-based structure fails this test badly: a trie node with a
`Map<Character, Node>` spends 8 bytes per child pointer plus object headers to
store what is, informationally, about **2 bits**. A 30× overhead is normal.

### 11.2 The two primitives everything is built from

```
  rank1(B, i)  = number of 1s in B[0 .. i]        (inclusive)
  select1(B,j) = position of the j-th 1  (j is 1-based)

  B = 1 0 1 1 0 0 1 0 ...
      0 1 2 3 4 5 6 7

  rank1(B,3) = 3        select1(B,3) = 3
  invariants:  rank1(B, select1(B,j)) = j
               select1(B, rank1(B,i)) ≤ i
```

Jacobson's 1989 theorem is the foundation of the whole field: **`rank` in
`O(1)` time with `o(n)` extra bits**. Here is the actual derivation, which is
three nested levels and a lookup table.

```
  n bits. Set  s = (log2 n)^2   superblock size
               b = (log2 n)/2   block size

  LEVEL 1  absolute rank at each superblock boundary
           (n/s) · log2 n  =  n·log2 n / (log2 n)^2
                           =  n / log2 n            = o(n)

  LEVEL 2  rank within the superblock at each block
           boundary; each value < s, so log2(s) bits
           (n/b) · 2·log2 log2 n
                 = O( n·log log n / log n )         = o(n)

  LEVEL 3  in-block: a table over ALL 2^b possible blocks
           2^((log2 n)/2) = √n rows, b columns, log2 b bits
           = O( √n · log n · log log n )            = o(n)

  rank1(i) = L1[i/s] + L2[i/b] + TABLE[block][i mod b]
           = three array reads, no loop         ⇒ O(1)
  total    = n + o(n) bits
```

**Read it as:** store a coarse checkpoint every `(log n)^2` bits, a fine
checkpoint every half-word, and precompute every possible half-word; then any
`rank` is checkpoint plus checkpoint plus table lookup, and all three tables
together are asymptotically free.

- `s`, `b` — superblock and block sizes, both chosen so that the number of
  checkpoints times the bits per checkpoint is `o(n)`
- the `√n`-row table is the "Four Russians" trick: precompute answers for
  every possible short input

For `n = 10^9`: `log2 n ≈ 30`, so `s = 900` bits and `b = 15` bits, and the
overhead terms are ~4% + ~1% + negligible.

### 11.3 Worked example: rank and select by hand

```
  B (24 bits), blocks of 4, superblocks of 12:

  pos  0123 4567 89AB | CDEF GHIJ KLMN     (hex-ish labels)
  B    1011 0010 1101 | 0001 1110 0100
  ones   3    1    3  |   1    3    1

  L1 (absolute, per 12 bits):  L1[0]=0   L1[1]=7
  L2 (relative, per 4 bits):   0,3,4     0,1,4

  rank1(17):
    superblock 17/12 = 1  → L1[1] = 7
    block      17/4  = 4  → L2[4] = 1
    in-block   17%4  = 1  → bits at 16,17 = 1,1 → 2
                            (popcount of the masked word)
    rank = 7 + 1 + 2 = 10

  check by hand: ones at 0,2,3,6,8,9,11,15,16,17 → 10   ✓

  select1(9):
    cumulative ones: 3, 4, 7, 8, 11, 12
    binary search L1 → superblock 1 (7 < 9)
    scan L2 in that superblock → block 4 (8 < 9 ≤ 11)
    need the (9 − 8) = 1st one inside bits 16..19 = 1110
    → position 16
  check: 9th one is at position 16   ✓
```

Notice the asymmetry. `rank` is *three indexed reads*. `select` is *two
searches* — you are inverting a monotone function rather than evaluating it —
and no CPU has a "select" instruction. That asymmetry survives all the way into
the engineering.

### 11.4 What is actually shipped, with 2024–2026 numbers

Nobody uses `(log n)^2`. Real implementations use 64-bit words, hardware
`POPCNT`, and 512-bit blocks so that a block is exactly one cache line.

| Structure | Extra space | rank (ns) | select (ns) |
|---|---|---|---|
| `vigna-rank` (rank9, 2008) | 25.0% | 40.69 | — |
| `pasta-flat-fs` (2022) | 3.58% | 50.20 | 207.47 |
| SPIDER, non-interleaved | 3.62% | 36.98 | 138.61 |
| **SPIDER** (SEA 2024) | **3.83%** | **33.56** | **126.96** |

*(8-billion-bit Wikipedia bit vector; Laws et al., SEA 2024. Verified
September 2026.)*

The lesson in that table is a systems lesson, not an algorithms one. SPIDER
and `pasta-flat` are **the same algorithm for rank**. SPIDER wins 33% by
**interleaving the metadata with the bit vector** so that the checkpoint and
the bits it describes land on the same cache line — one miss instead of two.
For select it adds a *prediction* step that estimates where the j-th one is and
almost eliminates the linear scan, borrowing the "learned index" idea. Same
asymptotics, same space class, 22% faster rank and 41% faster select than
anything else under 5% overhead.

Two variants you should know by name:

- **RRR** (Raman, Raman & Rao, SODA 2002) — compresses the bit vector itself to
  `n·H_0 + o(n)` bits while keeping `O(1)` rank. Use it when the vector is
  skewed; `sdsl`'s `rrr_vector<>`.
- **Elias-Fano** — for a *sparse* vector with `m` ones out of `n`:
  `m·(2 + ceil(log2(n/m)))` bits, `O(1)` select, `O(log(n/m))` rank. This is
  the codec behind
  [16 Inverted Indexes and BM25](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md)
  and behind Meta's `folly::compression::EliasFanoCoding`.

The field is still moving: SEA 2025 published *Elias-Fano Compression for
Space-Efficient Rank and Select Structures*, and arXiv:2510.19175 (October
2025) gives dynamic rank/select that bypasses the tree-structure bottleneck —
so the "succinct means static" assumption is weakening.

> **Java dev note.** Succinct structures on the JVM are real but niche:
> **Sux4J** (`it.unimi.dsi:sux4j`, 5.4.x as of September 2026, by the same
> Sebastiano Vigna behind `fastutil`) ships `Rank9`, `Select9`,
> `EliasFanoMonotoneLongBigList` and minimal perfect hash functions, all over
> `long[]`. The catch: the JVM only got `Long.bitCount` → `POPCNT` intrinsics
> reliably, not `PDEP`, so select-heavy Java code is slower than C++ by more
> than the usual factor. If you are select-bound, that is a genuine reason to
> put the index behind a native call or in a sidecar.

---

## 12. Wavelet trees: rank and select over an alphabet, not a bit

### 12.1 The construction

A bit vector answers `rank`/`select` for one symbol. A **wavelet tree** (Grossi,
Gupta & Vitter, SODA 2003) lifts that to any alphabet by binary-splitting the
alphabet and storing one bit vector per node.

```
  S = a b r a c a d a b r a       Σ = {a,b,c,d,r} → 0..4

  root, split {a,b,c} | {d,r}
    B = 0 0 1 0 0 0 1 0 0 1 0
        a b r a c a d a b r a
    left  = a b a c a a b a
    right = r d r

  left node, split {a,b} | {c}          right, {d} | {r}
    B = 0 0 0 1 0 0 0 0                   B = 1 0 1
    LL = a b a a a b a   LR = c           d       r

  LL node, split {a} | {b}
    B = 0 1 0 0 0 1 0

  space: n·log2(σ) bits + o(n log σ) for the rank support
  time : access / rank / select = O(log σ) bit-vector ops
```

- `σ` (sigma) — alphabet size; the tree has `ceil(log2 σ)` levels
- the **wavelet matrix** (Claude & Navarro, 2012) stores one concatenated bit
  vector per *level* instead of per node, removing all node pointers; it is
  strictly better for large `σ` and is what modern libraries ship

### 12.2 Worked example: `rank_a(S, 8)`

How many `a` in the first 8 characters of `abracadabra`?

```
  root: 'a' is in the LEFT half → follow the ZEROS
        B_root[0..8) = 0 0 1 0 0 0 1 0 → zeros = 6   i = 6
  left: 'a' is in {a,b}, the LEFT half → follow zeros
        B_left[0..6)  = 0 0 0 1 0 0    → zeros = 5   i = 5
  LL:   'a' is the LEFT symbol → follow zeros
        B_LL[0..5)    = 0 1 0 0 0      → zeros = 4   i = 4
  leaf → answer 4

  check: S[0..7] = a b r a c a d a → a at 0,3,5,7 → 4   ✓
  cost: 3 = ceil(log2 5) bit-vector rank calls
```

### 12.3 What it buys beyond `rank`

The reason to care is not `rank` — a per-symbol bit vector does that in `σ·n`
bits. It is the queries that only a wavelet tree answers in `O(log σ)`:

| Query | Meaning |
|---|---|
| `access(i)` | the symbol at `i`, without storing `S` |
| `rangeCount(l,r,x,y)` | how many symbols in `[x,y]` occur in `S[l,r)` |
| `quantile(l,r,k)` | the k-th smallest symbol in `S[l,r)` |
| `rangeNextValue` | successor of `x` within `S[l,r)` |

`rangeCount` is a **2D dominance query** — the wavelet tree is secretly a
succinct representation of a point grid — which is why it shows up in
document-listing, top-k-in-a-range, and geospatial work. And in the FM-index it
is the general-alphabet answer to "make `rank` on the BWT fast": for DNA with
`σ = 4` you use bucketed occurrence counts, but for natural language with
`σ ≈ 200` you use a Huffman-shaped wavelet tree (`sdsl`'s `wt_huff`). That is
the seam with
[17 Suffix Structures](../Part-4-Strings-and-Graphs/17-Suffix-Structures.md),
which owns backward search and the BWT itself.

---

## 13. Succinct tries: 2 bits per node, and why that is optimal

### 13.1 The counting argument

```
  #ordinal trees on n nodes = Catalan(n) ≈ 4^n / (n^1.5·√π)
  Z = log2 Catalan(n) = 2n − Θ(log n) bits

  ⇒ 2 bits per node is the FLOOR. A pointer-based trie
    node with 2 child references spends 16 bytes = 128 bits
    to encode the same 2 bits. Overhead: 64×.
```

**Read it as:** the shape of a tree is worth two bits per node and no more, so
any representation using pointers is paying a `log2 n`-bit tax per edge for
information the structure's *position* already encodes.

### 13.2 LOUDS, and the navigation formulas

**LOUDS** (Level-Order Unary Degree Sequence, Jacobson 1989): visit nodes in
level order; for a node with `d` children emit `d` ones then a zero. Prepend
`10` for a virtual super-root.

```
  Tree:        A            level order: A ; B C ; D E F
             ┌─┴─┐          degrees:     2 ; 2 1 ; 0 0 0
             B   C
           ┌─┴─┐ │
           D   E F

  LOUDS = 10 | 110 | 110 | 10 | 0 | 0 | 0
  pos     0123456789…
  B     = 1 0 1 1 0 1 1 0 1 0 0 0 0        13 bits = 2n+1

  A node IS the position of the 1 that names it as a child:
    A=0  B=2  C=3  D=5  E=6  F=8

  first_child(v) = select_0( rank_1(v) ) + 1
  next_sibling(v)= v + 1        (valid iff B[v+1] = 1)
  parent(v)      = select_1( rank_0(v) )
  is_leaf(v)     : B[ first_child(v) ] = 0
```

**Read it as:** a node's children begin just past the zero that terminates the
child-list of the node before it, siblings are literally adjacent bits, and a
node's parent is found by counting how many child-lists have already closed.

- `rank_1(i)` here counts ones in `B[0..i]` **inclusive**; `select` is 1-based
- zeros in `B` are at positions 1, 4, 7, 9, 10, 11, 12

```
  VERIFY first_child(B):  B is at position 2
    rank_1(2) = ones in B[0..2] = {0,2} = 2
    select_0(2) = the 2nd zero = position 4
    +1 = 5 = D      ✓

  VERIFY parent(F):  F is at position 8
    rank_0(8) = zeros in B[0..8] = {1,4,7} = 3
    select_1(3) = the 3rd one = position 3 = C   ✓

  VERIFY leaf(D):  D at 5
    rank_1(5) = {0,2,3,5} = 4 ; select_0(4) = 9 ; +1 = 10
    B[10] = 0 → D has no children   ✓
```

Every navigation step is one `rank` plus one `select`. Add an array of edge
labels in the same level order and you have a **trie in `2n` bits of shape plus
`n` bytes of labels** — which for a URL dictionary is a 20–40× saving over a
pointer trie.

The alternatives are **BP** (balanced parentheses; better for subtree-size and
depth queries) and **DFUDS** (depth-first unary degree sequence; gives `O(1)`
child-by-rank). LOUDS wins when you only walk downward, which is exactly what a
lookup does.

### 13.3 What ships

| System | Structure | Number |
|---|---|---|
| Mozc (Japanese IME) | LOUDS trie | 1,345,900 words in 13.3 MB (10.4 B/word) vs 59.1 MB plain |
| marisa-trie | recursive LOUDS Patricia | 9.8 M Wikipedia titles → 50.7 MB vs 376.6 MB (darts-clone) |
| SuRF (FST) | LOUDS-Dense + LOUDS-Sparse | ~10 bits per trie node |
| Chrome | Huffman-coded trie | the HSTS preload list, in every binary |

**SuRF** (Zhang et al., SIGMOD 2018) is the one to argue about in a design
review. It is a **range** filter: unlike a Bloom filter it answers
`[lo, hi]` emptiness, not just point membership. Swapping RocksDB's Bloom
filters for size-matched SuRFs sped open-seek by up to **1.5×** and closed-seek
by up to **5×** on a 100 GB dataset, at a modestly worse point-query false
positive rate. It has not been merged upstream into RocksDB as of September
2026 — a useful reminder that "better in the paper" and "worth the maintenance"
are different questions. Compare against ribbon and binary-fuse filters in
[02 Bloom Filters and Variants](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md).

**Chrome's HSTS preload list** is the most-deployed compressed trie on Earth,
and it is not academic: hostnames are canonicalised, stored in a trie, and the
characters Huffman-coded, all inside
`net::TransportSecurityStateSource::preloaded_data`, decoded by
`net/extras/preload_data/decoder.cc`. It is not formally succinct — Huffman
plus a trie, not `rank`/`select` — but it is the same engineering bet: ship a
queryable compressed dictionary inside the binary rather than a hash table you
have to build at startup.

> **Java dev note.** Lucene's term dictionary is the JVM's answer to the same
> problem and it took a different road: an **FST** (finite state transducer) in
> the `.tip` file maps a term prefix to the on-disk block in `.tim` that holds
> those terms. An FST is a minimal DFA with outputs — it exploits *suffix*
> sharing as well as prefix sharing, which a trie cannot, so it is often
> smaller than a LOUDS trie on natural-language vocabularies. It is not
> succinct in the formal sense (still pointer-ish, byte-aligned arcs) but it
> occupies the same niche, and `org.apache.lucene.util.fst.FST` is a readable
> 2,000 lines if you want to see the idea in Java.

---

## 14. In the real world

### 14.1 Search engines

```
  A Lucene segment, bottom to top:
  ┌──────────────────────────────────────────────────┐
  │ .tip   FST per field: term prefix → block offset │ ← §13
  │ .tim   block-tree term dictionary, 25–48 terms   │
  │ .doc   postings; Elias-Fano / PFor / Roaring     │ ← §11.4
  │ .dvd   doc values: columnar, block min/max       │ ← §7.5
  └──────────────────────────────────────────────────┘
```

Vigna's *Quasi-Succinct Indices* (WSDM 2013) made the case that Elias-Fano is
within half a bit of the entropy bound for a monotone sequence while supporting
`O(1)` random access and skipping — exactly the two operations a WAND/MAXSCORE
top-k traversal needs. Meta's `folly::compression::EliasFanoCoding` is the
production C++ implementation; PISA is the research one. Partitioned Elias-Fano
(Ottaviano & Venturini, SIGIR 2014) improves it further by splitting a posting
list into variable-length chunks and choosing an encoding per chunk. See
[16 Inverted Indexes and BM25](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md).

### 14.2 Bioinformatics: the field that actually deployed succinctness

This is where the theory pays rent, because genomic data is enormous, highly
repetitive, and read far more often than written.

```
  GBZ, the pangenome format (Sirén et al.,
  Bioinformatics 38(22):5012, 2022) — verified Sept 2026

  1000 Genomes graph, 5,008 haplotypes
    gzip-compressed GFA text ......... 2,231.3 GiB
    GBZ .............................     16.84 GiB   ← 132×
  Cactus graph, 90 haplotypes
    gzipped GFA ......................    11.1 GiB
    GBZ ..............................     3.11 GiB   ← 3.6×

  in-memory, fully queryable, on a laptop:
    C++ (sdsl, vgteam fork) ..... 9.4 – 27.2 GiB RSS
    Rust (simple-sds) ........... 5.9 – 13.1 GiB RSS

  built from: Elias-Fano sparse bitvectors, plain bitvectors
  with rank/select support, and a run-length-encoded FM-index
  (the GBWT) over the haplotype paths
```

The 132× number is not compression alone — gzipped GFA is *also* compressed.
It is compression **plus** the fact that GBZ never stores the same haplotype
substring twice and remains queryable in place. That is the succinct promise
delivered end-to-end. `vg giraffe` does seed extension by running `rank`
queries directly on the GBWT. See
[17 Suffix Structures](../Part-4-Strings-and-Graphs/17-Suffix-Structures.md)
for `ropebwt3`, Movi and the r-index.

### 14.3 Databases and kernels, as of September 2026

| System | Structure | Config that matters |
|---|---|---|
| InnoDB (8.4 / 9.7 LTS, 26.7) | B+ tree | `innodb_page_size` 16 KB; `MERGE_THRESHOLD` 50% |
| PostgreSQL 18.6 (19 in beta) | nbtree | 8 KB `BLCKSZ`; dedup posting lists; skip scan |
| RocksDB | skip list + LSM | `write_buffer_size` 64 MB, 2 memtables |
| Redis / Valkey | skip list + hash | `zset-max-listpack-entries` 128 |
| Linux ≥ 3.7 | augmented rbtree | `vma_interval_tree`, `anon_vma_interval_tree` |

---

## 15. Failure modes and a debugging recipe

```
  1. INDEX BLOAT FROM RANDOM PRIMARY KEYS
     Symptom: index 2× the expected size; write throughput
              falls over weeks; buffer pool hit rate drops.
     Cause  : UUIDv4 PKs insert at random leaves. Every leaf
              splits at ~50% fill instead of appending at
              ~100%, so the tree is half air.
     Check  : Postgres  SELECT * FROM pgstattuple_approx(...)
              MySQL     information_schema.INNODB_TABLESTATS
     Fix    : UUIDv7 (RFC 9562, May 2024) — 48-bit ms
              timestamp prefix restores insert locality.
              Postgres 18 ships uuidv7() natively. One
              published 50 M-row benchmark: bulk insert
              ~1.8 min (v7) vs ~20 min (v4), index ~25%
              smaller, range scans ~3× faster.

  2. PDEP IS SLOW ON THE WRONG AMD
     Symptom: select-heavy succinct code 15–20× slower on
              one fleet than another, same binary.
     Cause  : _pdep_u64 is the standard in-word select
              trick; AMD Zen 1 and Zen 2 microcoded it
              (~300 cycles vs 3). Fixed from Zen 3.
     Check  : lscpu | grep bmi2 tells you it EXISTS, not
              that it is fast. Microbenchmark it at startup.
     Fix    : runtime dispatch to a broadword fallback.

  3. FENWICK OVERFLOW
     Symptom: a monotonically increasing counter goes
              negative under load, only in production.
     Cause  : int[] tree of request counts, > 2^31.
     Fix    : long[]. Always. The 8 MB is not your problem.

  4. SPARSE TABLE MEMORY
     Symptom: OOM on a service that "only" indexes 10^7
              items. int[24][10^7] = 960 MB.
     Fix    : block decomposition, or Fischer-Heun
              (2n + o(n) BITS), or accept a segment tree.

  5. SUCCINCT BUT SLOW
     Symptom: you shipped a wavelet tree and QPS fell 8×.
     Cause  : log(σ) rank calls = log(σ) dependent cache
              misses, serialised. Space went down, latency
              went up. That trade is the POINT — you must
              have wanted it.
     Check  : perf stat -e cache-misses,LLC-load-misses
              Expect ~1 miss per level. If it is 3, your
              rank metadata is not interleaved (see §11.4).

  6. UNION-FIND WITH NEITHER HEURISTIC
     Symptom: an import job that is O(n) per find.
     Check  : instrument max path length; it should stay
              under ~4 for any n. If it grows, you are
              linking the taller tree under the shorter.

  7. THE CONCURRENT SKIP LIST size() TRAP
     Symptom: a metrics gauge on ConcurrentSkipListMap
              burns a core. size() is O(n) and unsynchronised.
     Fix    : maintain a LongAdder alongside.
```

**The universal recipe for any structure in this document:** keep a naïve
reference implementation in the test source set and fuzz them against each
other.

```java
  @Test void rankSelectAgree() {
    var rnd = new Random(42);
    for (int trial = 0; trial < 10_000; trial++) {
      var bits = randomBitSet(rnd, 1 + rnd.nextInt(4096));
      var fast = new SuccinctBitVector(bits);
      int i = rnd.nextInt(bits.length());
      assertEquals(naiveRank(bits, i), fast.rank1(i));
      int ones = naiveRank(bits, bits.length() - 1);
      if (ones > 0) {
        int j = 1 + rnd.nextInt(ones);
        assertEquals(naiveSelect(bits, j), fast.select1(j));
        // the two structural invariants
        assertEquals(j, fast.rank1(fast.select1(j)));
      }
    }
  }
```

The invariants `rank(select(j)) = j` and `select(rank(i)) ≤ i` catch almost
every off-by-one in a `rank`/`select` implementation, and off-by-one is the
only bug these structures actually have.

---

## 16. Why not the alternatives

| Instead of | Use it when | It loses when |
|---|---|---|
| B+ tree | reads dominate; range scans; mature ops | random-write-heavy: 128× write amp (§4.1) |
| Bε-tree | writes dominate, reads must stay exact | ecosystem: nobody has shipped one to GA |
| LSM-tree | writes dominate, tolerable read amp | range scans across levels; compaction debt |
| Skip list | you need lock-free ordered access | single-threaded reads: ART/B+ is 2–4× faster |
| Hash index | point lookups only | no order, no ranges, no predecessor |
| Succinct | space is the binding constraint | latency is: every query is `log σ` misses |

The three sentences to have ready in a design review:

1. **B-tree vs LSM vs Bε** is one three-way trade — read, write and space
   amplification — and you pick two. Nothing else about the choice matters as
   much as which two.
2. **Segment tree vs Fenwick** is decided by one question: is your operator
   invertible? If yes, use the `n`-word structure with six lines of code.
3. **Succinct vs compressed** is decided by whether you must query without
   decompressing. If you can afford to decompress a block, zstd beats every
   succinct structure on ratio and is a library call.

---

## 17. Summary: what you should now be able to explain

- [ ] The DAM model, and why `O(log_B n)` search plus `O(n/B)` scan is the
      whole reason B+ trees exist.
- [ ] The fanout arithmetic for a 16 KB InnoDB page (~800), and the height
      table for `10^9` rows — including why the top levels are 0.2% of the
      index and therefore always cached.
- [ ] `T(B) = h(B)·(L + B/BW)`: why 16 KB won on HDDs, why 4 KB wins on an
      IOPS-saturated NVMe at depth, and why nobody changed the default anyway.
- [ ] The Bε-tree bounds `log_B N / ε` and `log_B N / (ε·B^(1-ε))`, the
      `ε = 1/2` worked example (search 2× worse, write amp 170× better), and
      why TokuDB still lost.
- [ ] The skip list backward analysis `C(k) = k/p`, why `p = 1/4` has the same
      search cost as `p = 1/2` with 33% fewer pointers, and the
      no-rotations ⇒ CAS-able argument.
- [ ] Fenwick: `tree[i]` covers `(i − lowbit(i), i]`; `prefix(7)` in three
      probes; the `O(n)` build; and `select` as the dynamic order-statistic
      operation that arithmetic coding was built on.
- [ ] Segment tree: the ≤ `2·log2 n` canonical-node decomposition, the
      iterative `2n` layout, the `[2,7)` trace, and the fact that a ClickHouse
      granule min/max index is a segment tree flattened to one level.
- [ ] Interval tree: the `max`-augmentation, the two-line pruning proof, the
      `O(k log n)` vs `O(log n + k)` distinction, and `vma_interval_tree`.
- [ ] Sparse table: why idempotence permits overlap, and the
      RMQ ⇔ LCA ⇔ LCE equivalence chain.
- [ ] Union-find: the `log*` bucketing derivation in full, `α` as the coarsest
      bucketing that still balances, `α(n) ≤ 4`, and Fredman-Saks proving there
      is no `O(1)` algorithm.
- [ ] Jacobson's `rank` derivation: superblocks `(log n)^2`, blocks
      `(log n)/2`, an in-block table of `√n` rows — each level `o(n)`.
- [ ] Why `select` is harder than `rank`, and the SPIDER numbers (3.83% space,
      33.56 ns rank, 126.96 ns select on 8 Gbit) plus the interleaving trick
      that produced them.
- [ ] Wavelet trees: `n log σ` bits, `O(log σ)` per op, the `rank_a` trace on
      `abracadabra`, and `rangeCount` as a 2D dominance query.
- [ ] LOUDS: why `2n` bits is the Catalan floor, the three navigation formulas,
      and a verified trace of `first_child`, `parent` and `is_leaf`.
- [ ] Three real numbers: GBZ at 16.84 GiB for 5,008 haplotypes versus 2,231
      GiB of gzipped GFA; Mozc at 10.4 bytes per dictionary word; SuRF giving
      RocksDB up to 5× faster closed-seek.

**Next:**
[23 · Persistent and Functional Data Structures](23-Persistent-Data-Structures.md)
— path copying, structural sharing, HAMTs, copy-on-write B-trees and Merkle
trees. This document made structures small; that one makes them **immutable**,
so that every past version stays queryable for the cost of the edit — which is
the trick underneath git, LMDB, MVCC snapshots and Cassandra's anti-entropy.
Then [24 · External Memory and Cache-Oblivious Algorithms](24-External-Memory-and-Cache-Oblivious.md)
returns to §3's I/O model and asks the harder question: can you be optimal in
`B` and `M` **without knowing either** — the van Emde Boas layout and funnel
sort.

---

## References

**External memory and B-trees**

- Aggarwal, Vitter. *The I/O complexity of sorting and related problems.* CACM
  31(9):1116–1127, 1988. Bayer, McCreight, Acta Informatica 1(3), 1972.
- Leis et al. *LeanStore: A High-Performance Storage Engine for NVMe SSDs.*
  PVLDB 17(13):4536–4545, 2024. Neumann, Freitag, *Umbra*, CIDR 2020.
- MySQL 9.7 / 26.7 Reference Manual §17.6.2.2; PostgreSQL 18 docs §65.1.
  Both checked September 2026.

**Write optimisation**

- Brodal, Fagerberg, SODA 2003. Bender et al. *An Introduction to Bε-trees and
  Write-Optimization*, USENIX ;login: 40(5), 2015.
- Jannen et al. *BetrFS.* FAST 2015; TOS 11(4), 2015. Conway et al.
  *SplinterDB*, USENIX ATC 2020. Percona Server 8.0.28-19 (May 2022) ended
  TokuDB support.

**Randomised and range structures**

- Pugh. *Skip lists.* CACM 33(6):668–676, 1990. Redis `src/t_zset.c`
  (`ZSKIPLIST_P 0.25`, `ZSKIPLIST_MAXLEVEL 32`).
- Fenwick. *A new data structure for cumulative frequency tables.* SPE
  24(3):327–336, 1994. Yorgey, *You Could Have Invented Fenwick Trees!*, ICFP
  2025.
- Fischer, Heun. SIAM J. Comput. 40(2):465–492, 2011 (2n+o(n)-bit RMQ).
- Li. *Bedtk.* Bioinformatics 37(9):1315–1316, 2021. Linux
  `lib/interval_tree.c`, `include/linux/rbtree_augmented.h`.

**Union-find**

- Tarjan. JACM 22(2):215–225, 1975. Tarjan, van Leeuwen, JACM 31(2), 1984.
- Fredman, Saks. *The cell probe complexity of dynamic data structures.* STOC
  1989 — the `Ω(α)` lower bound.
- Jayanti, Tarjan. *Concurrent disjoint set union.* Distributed Computing 34,
  2021 (PODC 2016); machine-verified linearizability, POPL 2024.

**Succinct structures**

- Jacobson. *Space-efficient static trees and graphs.* FOCS 1989. Raman,
  Raman, Rao, SODA 2002 (RRR).
- Grossi, Gupta, Vitter, SODA 2003 (wavelet trees). Claude, Navarro, *The
  wavelet matrix*, SPIRE 2012.
- Vigna. *Broadword implementation of rank/select queries*, WEA 2008 (rank9);
  *Quasi-succinct indices*, WSDM 2013. Zhou, Andersen, Kaminsky, SEA 2013
  (poppy). Ottaviano, Venturini, SIGIR 2014 (partitioned Elias-Fano).
- Laws et al. *SPIDER.* SEA 2024, arXiv:2405.05214 — 3.83% space, 33.56 ns
  rank, 126.96 ns select on 8 Gbit. *Elias-Fano Compression for Rank and
  Select*, SEA 2025; arXiv:2510.19175, Oct 2025 (dynamic rank/select).
- Zhang et al. *SuRF.* SIGMOD 2018; CACM 63(1), 2020. Sirén et al. *GBZ file
  format for pangenome graphs*, Bioinformatics 38(22):5012–5018, 2022.
- Navarro. *Compact Data Structures: A Practical Approach.* Cambridge, 2016 —
  the single best book on §11–§13.

**Libraries** *(versions checked September 2026)*

- `simongog/sdsl-lite` 2.x and the `vgteam/sdsl-lite` fork (the one genomics
  uses); `vgteam/simple-sds` in Rust.
- `it.unimi.dsi:sux4j` 5.4.x — `Rank9`, `Select9`, Elias-Fano, MPHF on the JVM.
- `s-yata/marisa-trie`; `efficient/SuRF`; `lh3/cgranges`; `facebook/folly`
  `folly/compression/EliasFanoCoding.h`; Chromium
  `net/tools/transport_security_state_generator/`.
