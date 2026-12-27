# Glossary and Papers Index

> **Where this sits.** Twenty-sixth and final document in
> **Advanced-Algorithms**, closing **Part 5 (Structures and Practice)**. Every
> doc before this one argued a single idea from a felt problem to a production
> number. This one argues nothing. It is the **lookup surface** you come back
> to: one alphabetical glossary carrying the time, space and *error*
> characteristic of every structure the suite covers; a **papers index** where
> every citation was checked against the publisher record rather than recalled;
> and a reading order for the books and courses that are worth the calendar
> time.
>
> **This doc owns:** the notation contract (what `n`, `N`, `u`, `m`, `B`, `M`,
> `ε`, `δ` mean, consistently, across twenty-five documents); the **error
> taxonomy** — six genuinely different meanings of "approximate", which is the
> single most misread thing in this literature; the **A–Z glossary** in five
> tables; a symptom-to-structure decision table; the **verified papers index**
> organised by lineage, each entry with citation, one-line contribution and a
> difficulty dial; the ten-paper short list; the book shelf with a reading
> order; the courses; and a 40-minute protocol for reading a systems paper
> without drowning in it.
>
> **Punchline:** you do not need to remember that a Bloom filter costs
> 9.6 bits per element at 1% error. You need to remember *that the number
> exists, what it depends on, and which page it is on*. This is that page.
>
> Suite map: [00 — README and Learning Path](../00-README-and-Learning-Path.md).

---

## 1. The felt problem: the fact you re-derive every six months

You have read the suite. Six weeks later a design review asks: "how big is the
filter?" and you know — with total confidence — that there *is* a closed form,
that it is linear in the number of elements, and that it does not depend on the
element size. You cannot produce it. So you open a tab, find a blog post whose
formula uses `m` for the number of elements instead of the number of bits, and
now you are 8× off and confident.

That failure has a shape. Three things go stale at different rates:

```
  WHAT ROTS, AND HOW FAST
  ══════════════════════════════════════════════════════════

  ┌─ THE CONSTANT ────────────────── rots in weeks ────────┐
  │  "9.6 bits per element", "12 KB for 0.81% error",      │
  │  "1.04/√m", "M=16 costs 128 bytes of graph per vector" │
  └────────────────────────────────────────────────────────┘
  ┌─ THE SHAPE ───────────────────── rots in months ───────┐
  │  "space is O(1/ε), not O(1/ε²)"                        │
  │  "error is relative to N, not to the true value"       │
  │  "it merges" / "it does not merge"                     │
  └────────────────────────────────────────────────────────┘
  ┌─ THE JUDGEMENT ───────────────── does not rot ─────────┐
  │  "a sketch is a Collector whose accumulator is 12 KB"  │
  │  "you cannot intersect two HLLs and keep the bound"    │
  │  "post-filtering an ANN index destroys recall"         │
  └────────────────────────────────────────────────────────┘
```

The judgement is what the twenty-five documents were for. **This document
exists to stop the top two boxes from costing you a tab and a wrong answer.**

> **Key idea.** A reference page earns its keep by being *dimensionally
> honest*. Every row below states what the symbol counts — bits or elements,
> the stream length or the true value, rank error or value error. Nine times
> out of ten, a production sizing mistake is not arithmetic. It is a units
> mistake.

---

## 2. The idea in one picture: three axes, one row per structure

Every structure in this suite is a point in the same three-dimensional space.
The glossary tables are literally this picture, flattened.

```
   THE THREE AXES EVERY ROW CARRIES
   ══════════════════════════════════════════════════════

              WHAT IT ANSWERS
                    ▲
                    │   membership · cardinality · frequency
                    │   quantile · similarity · nearest-neighbour
                    │   substring · rank/select · reachability
                    │   flow · community · importance · order
                    │
                    └────────────────────────►  WHAT IT COSTS
                   ╱                             time per op
                  ╱                              bytes resident
                 ╱                               I/Os per query
                ╱
               ▼
         HOW IT IS WRONG
         exact · one-sided · additive · relative
         rank · recall · numerical
```

Read a glossary row as one sentence: *"a Bloom filter answers membership, in
`k` hash probes and 9.6 bits per element, and it is wrong only by saying yes
when the answer is no."* If you can say that sentence for a structure, you know
it well enough for a design review. If you cannot, you know its name.

> **Java dev note.** This is the same discipline as reading a `java.util`
> Javadoc properly. `HashMap.get` is "O(1) amortised, unless keys collide, in
> which case JDK 8+ treeifies the bucket at `TREEIFY_THRESHOLD = 8` and you
> get O(log n)". Most engineers remember "O(1)" and forget the escape hatch —
> exactly the failure this page is built against. The escape hatch is where
> the incidents live.

---

## 3. The notation contract

Twenty-five documents, one alphabet. Every symbol below means the same thing in
every table in this file.

| Symbol | Counts | Typical scale |
|---|---|---|
| `n` | items currently stored in the structure | 10^6 – 10^10 |
| `N` | items seen in the stream so far (with repeats) | 10^9 – 10^13 |
| `u` | size of the key universe (`u ≥ n`) | 2^32, 2^64 |
| `m` | machine-level slots: bits, registers, counters | 2^10 – 2^20 |
| `σ` (sigma) | alphabet size, for string structures | 4, 256, 10^5 |
| `d` | vector dimension, or sketch depth (rows) | 384, 768, 1536 |
| `B` | block/page size in items, external memory | 512 B – 16 KB |
| `M` | fast-memory size in items, external memory | RAM or L2 |
| `k` | number of hashes, of neighbours, or of results | 4–16, 10, 100 |
| `w` | machine word width in bits | 64 |

And the two error parameters, which are not interchangeable and are the source
of most mis-sizing:

| Symbol | Name | What it bounds |
|---|---|---|
| `ε` (epsilon) | error parameter | how far the answer may drift |
| `δ` (delta) | failure probability | how often the `ε` bound may break |
| `α` (alpha) | relative accuracy (DDSketch), or load factor | context-dependent |
| `ρ` (rho) | LSH exponent, `log(1/p1)/log(1/p2)` | query cost `O(n^ρ)` |
| `γ` (gamma) | DDSketch bucket growth ratio, `(1+α)/(1−α)` | bucket count |
| `θ` (theta) | sampling threshold (Theta sketches) | retained fraction |
| `λ` (lambda) | eigenvalue, or arrival rate | spectral gap, queueing |

> **Key idea.** `ε` is cheap in `δ` and expensive in itself. Almost every
> sketch costs `O(1/ε)` or `O(1/ε²)` in space but only `O(log(1/δ))`. So
> `δ = 10^-9` costs barely more than `δ = 10^-3`, while halving `ε` doubles or
> quadruples your memory. **Tighten `δ` for free; buy `ε` deliberately.**

### 3.1 The error taxonomy — six meanings of "approximate"

This is the part that decides whether your sizing is right or 100× wrong.

```
   HOW A STRUCTURE CAN BE WRONG
   ═══════════════════════════════════════════════════════

   EXACT ──────────── B-tree, Fenwick, suffix array, Tarjan
     │                no error term; cost is the whole story
     │
   ONE-SIDED ──────── Bloom, cuckoo, xor, ribbon filters
     │                may say YES when NO; never NO when YES
     │                → safe as a *pre-filter*, never as truth
     │
   ADDITIVE, vs N ─── Count-Min, Misra-Gries, Space-Saving
     │                |est − true| ≤ ε·N   ← N is the STREAM
     │                → a key with true count 3 in a 10^9
     │                  stream at ε=10^-4 is pure noise
     │
   RELATIVE, vs val ─ HyperLogLog, DDSketch, HdrHistogram
     │                |est − true| ≤ ε·true
     │                → good tails; the p99.9 stays meaningful
     │
   RANK error ─────── Greenwald-Khanna, KLL, t-digest
     │                returns an item whose true RANK is within
     │                ε·N of the requested rank
     │                → NOT the same as being within ε of the
     │                  requested VALUE. Different currency.
     │
   RECALL ─────────── HNSW, IVF-PQ, DiskANN, LSH
                      returns k items; some fraction of the
                      true top-k. Measured, not proven, except
                      for LSH which has a (weak) proof.
```

**Read it as:** "approximate" names five distinct contracts plus exactness, and
a structure that is excellent under one is useless under another.

- **additive vs relative** — the whole reason Count-Min cannot answer "how many
  times did *this rare key* appear" and HyperLogLog can answer "how many
  distinct" at any scale.
- **rank vs value** — the whole reason t-digest and DDSketch coexist. Rank error
  is cheap and uniform; value error is what an SLO is actually written in.
- **recall** — the only one with no theorem behind it in practice. You measure
  it on your data, at your `efSearch`, or you do not know it.

> **Java dev note.** One-sided error is the same licence a
> `ConcurrentHashMap.containsKey` racing against a writer gives you: the answer
> can be stale in exactly one direction if you order the operations correctly.
> Engineers accept that happily in concurrency and panic about it in sketches.
> It is the same trade — a bounded, *directional* lie that lets you skip work.

---

## 4. The glossary

Alphabetical, five tables. Read a row left to right as a sentence. Complexities
are the ones you would quote in a design review, not the tightest known bound;
where a structure has a famous worst case that differs from its practical
behaviour, the worst case is in the Time column and the practical note follows.

Space is given **per element** where the structure is sized by element count,
and **absolute** where it is sized by a parameter you choose.

### 4.1 A – C

| Term | Answers | Time | Space | Error |
|---|---|---|---|---|
| Aho-Corasick | all matches of `k` patterns in one pass | `O(n + m + z)` | `O(m·σ)` dense, `O(m)` sparse | exact |
| AMS sketch | second frequency moment `F2` | `O(1)` update | `O((1/ε²)·log(1/δ))` | `(1±ε)` w.p. `1−δ` |
| Approximate counting (Morris) | a counter up to `2^64` in a byte | `O(1)` | `O(log log N)` bits | relative |
| ART (adaptive radix tree) | ordered map, cache-resident | `O(k)` in key bytes | ~8–52 B/key | exact |
| B-tree | ordered map on a block device | `O(log_B n)` I/O | `O(n/B)` blocks | exact |
| Bε-tree | ordered map, write-optimised | insert `O((log_B n)/B^(1−ε))` | `O(n/B)` blocks | exact |
| Binary fuse filter | static membership | `O(1)`, 1 cache line | ≈ `1.08·log2(1/ε)` bits | one-sided FP `ε` |
| Bitap (shift-or) | fuzzy match inside a register | `O(n·⌈m/w⌉)` | `O(σ)` masks | exact |
| Block-Max WAND | top-`k` scored retrieval | skips 90–99% of postings | index + block maxima | exact top-`k` |
| Bloom filter | membership | `O(k)` hashes | `1.44·log2(1/ε)` bits/elt | one-sided FP `ε` |
| Boyer-Moore | one pattern in a text | `O(n/m)` best, `O(nm)` worst | `O(σ + m)` | exact |
| BWT | reversible permutation for compression | `O(n)` build | `n` symbols | exact |
| Cache-oblivious B-tree | search without knowing `B` | `O(log_B n)` I/O | `O(n)` | exact |
| CHAMP | persistent hash map, compact | `O(log32 n)` | ~30% less than HAMT | exact |
| Consistent hashing | key → node, minimal churn | `O(log V)` | `O(V · vnodes)` | placement skew |
| Count-Min sketch | frequency of a key | `O(d)` | `(e/ε)·ln(1/δ)` counters | `+ε·N`, one-sided over |
| Count sketch | frequency, unbiased | `O(d)` | `O((1/ε²)·log(1/δ))` | `±ε·‖f‖₂` |
| Counting Bloom | membership with delete | `O(k)` | 4× Bloom | one-sided + overflow |
| Cuckoo filter | membership with delete | `O(1)` amortised | `(log2(1/ε)+3)/α` bits | one-sided FP `ε` |
| Cuckoo hashing | exact map, worst-case `O(1)` read | `O(1)` read, amortised write | `n/α` slots | exact |

### 4.2 D – H

| Term | Answers | Time | Space | Error |
|---|---|---|---|---|
| DDSketch | quantiles with relative value error | `O(1)` | `O(log_γ(max/min))` buckets | `±α` on the *value* |
| Dijkstra | single-source shortest path, `w ≥ 0` | `O(E + V log V)` | `O(V)` | exact |
| Dinic | maximum flow | `O(V²E)`; `O(E√V)` unit caps | `O(V + E)` | exact |
| DiskANN / Vamana | billion-scale ANN from SSD | 5–10 SSD reads/query | ~64 GB RAM per 10^9 vecs | recall, measured |
| Elias-Fano | monotone integer sequence | `O(1)` select, `O(log)` rank | `2 + log2(u/n)` bits/elt | exact |
| Exponential histogram | counts over a sliding window | `O(1)` amortised | `O((1/ε)·log(εN))` | relative `ε` |
| External merge sort | sort data larger than RAM | `Θ((N/B)·log_{M/B}(N/B))` I/O | `O(N/B)` blocks | exact |
| Fenwick tree (BIT) | prefix sums with point update | `O(log n)` | `n` words | exact |
| FM-index | substring count/locate in compressed text | `O(m)` count | `nH_k + o(n)` bits | exact |
| Funnelsort | cache-oblivious sorting | optimal I/O, no tuning | `O(N)` | exact |
| Greenwald-Khanna | quantiles, rank error | `O(log n)` amortised | `O((1/ε)·log(εN))` | rank `±ε·N` |
| HAMT | persistent hash map | `O(log32 n)` ≈ `O(1)` | ~32–96 B/entry | exact |
| HdrHistogram | latency quantiles, fixed cost | `O(1)`, lock-free variants | tens of KB, preallocated | relative, by digits |
| HNSW | approximate nearest neighbour | `O(log n)` hops | `4d + 8M` bytes/vector | recall, measured |
| HyperLogLog | distinct count | `O(1)` | `m` × 6 bits; 12 KB at `m=2^14` | relative `1.04/√m` |
| HyperLogLog++ | distinct count, small-range fixed | `O(1)` | sparse ≪ dense at low `n` | relative, bias-corrected |

### 4.3 I – M

| Term | Answers | Time | Space | Error |
|---|---|---|---|---|
| Interval tree | which intervals cover a point | `O(log n + k)` | `O(n)` | exact |
| Inverted index | documents containing a term | `O(postings touched)` | 15–30% of text, compressed | exact |
| IVF | which cluster to scan | `O(nlist)` centroid scan | centroids + full vectors | recall |
| IVF-PQ | ANN in a fraction of the RAM | `O(nprobe · list)` | 8–64 B/vector | recall + distortion |
| Jump consistent hash | key → bucket, zero state | `O(ln n)` | 0 bytes | uniform, no weights |
| Karger min-cut | global minimum cut | `O(V²)` per trial, `O(V² log V)` trials | `O(V + E)` | Monte Carlo `δ` |
| KLL sketch | quantiles, asymptotically optimal | `O(1)` amortised | `O((1/ε)·log log(1/δ))` | rank `±ε·N` |
| KMP | one pattern, never backtrack | `O(n + m)` | `O(m)` | exact |
| Leiden | communities, guaranteed connected | ~`O(n log n)` in practice | `O(V + E)` | heuristic, no ratio |
| Louvain | communities by modularity | ~`O(n log n)` in practice | `O(V + E)` | may return disconnected |
| LOUDS | succinct trie | `O(1)` navigation | `2n + o(n)` bits | exact |
| LSH | sublinear ANN with a proof | `O(n^ρ)` | `L` tables × `n` pointers | `(c, r)`-approximate |
| LSM-tree | write-heavy ordered store | `O(1)` amortised write | `O(n)` + write amp | exact |
| MaxScore | top-`k` with upper-bound pruning | skips whole terms | index + per-term max | exact top-`k` |
| Merkle tree | which subtrees differ | `O(log n)` proof | `O(n)` hashes | collision-bounded |
| MinHash | Jaccard similarity | `k` hashes/document | `4k` bytes/document | std err `1/√k` |
| Misra-Gries | heavy hitters | `O(1)` amortised | `1/ε` counters | `−ε·N`, one-sided under |

### 4.4 N – S

| Term | Answers | Time | Space | Error |
|---|---|---|---|---|
| NSW | ANN, flat navigable graph | `O(log n)` hops, worse tails | `O(nM)` edges | recall |
| OPQ | PQ after a learned rotation | build only | same as PQ | lower distortion |
| PageRank | steady-state importance | `O(E)` per iteration, 50–100 iters | `O(V)` | numerical tolerance |
| Persistent vector (RRB) | indexed sequence, versioned | `O(log32 n)` | ~1.3× array | exact |
| Product quantization | compress a vector to bytes | `O(m)` LUT probes | `m·log2(k)` bits, e.g. 8 B | distance distortion |
| p-stable LSH | Euclidean ANN | `O(n^ρ)`, `ρ ≈ 1/c` | `L` tables | `(c, r)`-approximate |
| Quotient filter | membership with locality and merge | `O(1)` | `log2(1/ε) + 2.125` bits | one-sided FP `ε` |
| Rabin-Karp | rolling-hash match, many patterns | `O(n + m)` expected | `O(1)` | Monte Carlo, verify |
| Reservoir sampling | uniform sample of a stream | `O(1)`/item (Alg. R) | `k` slots | unbiased |
| Ribbon filter | static membership, near-optimal | `O(1)`, banded solve | ≈ `1.01–1.10 ×` entropy | one-sided FP `ε` |
| Roaring bitmap | compressed integer set, fast AND | `O(1)` per container op | 2 B/int worst, ≪ dense | exact |
| Simhash | cosine similarity | `b` hashes | `b` bits/document | Hamming ≈ angle |
| Skip list | ordered map without rotations | `O(log n)` expected | `1/(1−p)` ptrs/node | exact |
| Space-Saving | top-`k` and frequent items | `O(1)` | `1/ε` counters | `+ε·N`, one-sided over |
| SPANN | disk ANN by clusters, not graph | 1–2 SSD reads/query | posting lists on disk | recall |
| Sparse table | range minimum, `O(1)` query | `O(n log n)` build | `n log n` words | exact |
| Suffix array | all occurrences, sorted suffixes | `O(n)` build, `O(m log n)` search | `4n` or `5n` bytes | exact |
| Suffix automaton | minimal DFA of all substrings | `O(n)` build | `≤ 2n` states | exact |
| Suffix tree | substring queries in `O(m)` | `O(n)` build (Ukkonen) | 10–20 `n` bytes | exact |
| Scalar quantization (int8) | 4× smaller vectors | `O(d)` | `d` bytes + 8 B scale | small distortion |

### 4.5 T – Z

| Term | Answers | Time | Space | Error |
|---|---|---|---|---|
| t-digest | quantiles, accurate at the tails | `O(log n)` amortised | ~`δ` centroids (`δ` = compression) | rank, non-uniform |
| Tarjan SCC | strongly connected components | `O(V + E)`, one DFS | `O(V)` | exact |
| Theta sketch | distinct count with set operations | `O(1)` | `k` retained hashes | relative `1/√k` |
| Timing wheel | fire `n` timers in `O(1)` | `O(1)` insert and expire | `O(wheel + n)` | tick granularity |
| TinyLFU / W-TinyLFU | should I admit this entry? | `O(1)` | Count-Min + doorkeeper | frequency estimate |
| Treap | ordered map, randomised balance | `O(log n)` expected | `O(n)` | exact |
| Union-find | are these in the same set? | `O(α(n))` amortised | `2n` words | exact |
| van Emde Boas layout | static search, cache-oblivious | `O(log_B n)` I/O | `O(n)` | exact |
| WAND | top-`k` with a pivot pointer | skips most postings | index + per-term max | exact top-`k` |
| Wavelet tree | rank/select over an alphabet | `O(log σ)` | `n log σ + o(n log σ)` bits | exact |
| Xor filter | static membership, small and fast | `O(1)`, 3 probes | ≈ `1.23·log2(1/ε)` bits | one-sided FP `ε` |
| Zipf / power law | why any of this works at all | — | — | the skew, not a structure |

> **Java dev note — what is already on your classpath.** Before you implement
> a row above, check whether the JVM ecosystem shipped it: `BitSet` and
> `RoaringBitmap` (Roaring), `ConcurrentSkipListMap` (skip list),
> Caffeine (W-TinyLFU), HdrHistogram, `org.apache.datasketches` (HLL, KLL,
> Theta, CPC, Count-Min), Lucene (inverted index, BM25, Block-Max WAND, HNSW,
> int8 quantization), JCTools (lock-free queues), Netty `HashedWheelTimer`
> (timing wheel), and Guava `BloomFilter`. Roughly two thirds of this glossary
> is a Maven coordinate, not a project.

### 4.6 The sizing formulas worth memorising

Five closed forms cover most design-review questions.

```
  bits/element  =  − log2(ε) / ln 2   ≈  1.44 · log2(1/ε)
```

**Read it as:** an optimally-sized Bloom filter costs about 1.44 bits per
element for every factor-of-two reduction in false-positive rate — and it does
not depend on how big the elements are.

- `ε` — the false-positive rate you accept, e.g. 0.01
- at `ε = 1%` this is 9.585 bits ≈ 1.2 bytes per element, versus ~40+ bytes for
  a `HashSet<Long>` entry on the JVM

```
  relative standard error  ≈  1.04 / √m         (HyperLogLog)
```

**Read it as:** HyperLogLog's error shrinks as the square root of the register
count, so each extra bit of precision `p` (with `m = 2^p`) buys you a factor of
√2 in accuracy at a factor of 2 in memory.

- `m` — number of registers, always a power of two
- at `m = 2^14 = 16384` registers × 6 bits = 12 KB, error ≈ 0.81%

```
  P[ est(x) − f(x)  >  ε·N ]  ≤  δ
  with  w = ⌈e/ε⌉ columns   and   d = ⌈ln(1/δ)⌉ rows
```

**Read it as:** a Count-Min sketch overestimates a key's frequency by more than
`ε` times *the whole stream length* with probability at most `δ`; the width
buys `ε` and the depth buys `δ`.

- `est(x)` — the sketch's answer; `f(x)` — the true count
- `N` — total increments, **not** the number of distinct keys. This is the
  units trap: at `N = 10^9` and `ε = 10^-4`, the slack is 100000.

```
  ρ = log(1/p1) / log(1/p2)        query cost ≈ O(n^ρ) probes
```

**Read it as:** an LSH family is useful exactly when near points collide much
more often than far points; `ρ` is how much of that gap you converted into
sublinear query time.

- `p1` — collision probability for points within radius `r`
- `p2` — collision probability for points beyond `c·r`
- for MinHash on Jaccard, `ρ = log(1/s1)/log(1/s2)`; for `c = 2` Euclidean,
  `ρ ≈ 1/2`, i.e. `√n` work

```
  SORT(N) = Θ( (N/B) · log_{M/B}(N/B) )    block transfers
```

**Read it as:** sorting `N` items in external memory costs the scan cost `N/B`
multiplied by the number of merge passes, and the merge fan-out is `M/B`, not 2
— which is why one pass usually suffices in practice.

- `B` — items per block; `M` — items that fit in RAM
- with `M/B = 10^4` and `N/B = 10^8`, the log term is 2. Two passes.

---

## 5. Symptom → structure: the decision table

The glossary answers "what is it". This answers "what do I reach for".

| Symptom in production | Reach for | Doc |
|---|---|---|
| A `HashSet` of seen IDs is the largest line on the bill | Bloom / ribbon / binary fuse | [02](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md) |
| "How many unique users" across 500 shards, hourly | HyperLogLog, merged | [03](../Part-1-Probabilistic-and-Streaming/03-HyperLogLog.md) |
| Per-key counters do not fit; you only need the top 100 | Count-Min + heap, Space-Saving | [04](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md) |
| Your p99 dashboard and the proxy's p99 disagree | DDSketch or HdrHistogram, not `avg(p99)` | [05](../Part-1-Probabilistic-and-Streaming/05-Quantile-Sketches.md) |
| You need a fair sample of an unbounded stream | reservoir sampling | [06](../Part-1-Probabilistic-and-Streaming/06-Streaming-Algorithms.md) |
| Dedup 15 trillion tokens of crawl before training | MinHash + LSH banding | [07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md) |
| A stranger's crafted keys pin a worker at 100% CPU | keyed hashing, SipHash | [01](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md) |
| Cache hit rate collapsed when you added one node | consistent hashing, rendezvous | [08](../Part-2-Randomised-and-Approximation/08-Randomized-Algorithms.md) |
| One shard at 90% CPU, nine at 30%, hash "uniform" | power of two choices | [11](../Part-2-Randomised-and-Approximation/11-Load-Balancing-Algorithms.md) |
| The scheduler's packing is "good enough" — prove it | FFD, LP rounding, ratio bounds | [09](../Part-2-Randomised-and-Approximation/09-Approximation-Algorithms.md) |
| Rent-or-buy: keep the connection or reopen it | ski rental, competitive ratio | [10](../Part-2-Randomised-and-Approximation/10-Online-Algorithms.md) |
| "Is cosine or dot product right here?" and nobody knows | metric choice, normalisation, the curse of dimensionality | [12](../Part-3-Search-and-Indexing/12-Vector-Search-Foundations.md) |
| RAG recall@10 dropped when you added a filter | filtered ANN, not post-filtering | [13](../Part-3-Search-and-Indexing/13-HNSW.md) |
| The vector index no longer fits in RAM | IVF-PQ, int8, binary + rerank | [14](../Part-3-Search-and-Indexing/14-IVF-and-Quantization.md) |
| A billion vectors, one machine, 64 GB | DiskANN / Vamana, SPANN | [15](../Part-3-Search-and-Indexing/15-Billion-Scale-and-DiskANN.md) |
| Keyword search is slow on a long tail query | Block-Max WAND, MaxScore | [16](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md) |
| Substring search over a corpus bigger than RAM | suffix array → BWT → FM-index | [17](../Part-4-Strings-and-Graphs/17-Suffix-Structures.md) |
| Ten thousand WAF rules, one pass, line rate | Aho-Corasick, then Hyperscan | [18](../Part-4-Strings-and-Graphs/18-String-Matching.md) |
| "Which services form a dependency cycle" | Tarjan SCC | [19](../Part-4-Strings-and-Graphs/19-Advanced-Graph-Algorithms.md) |
| "How many disjoint paths before this partitions" | max flow / min cut, Dinic | [19](../Part-4-Strings-and-Graphs/19-Advanced-Graph-Algorithms.md) |
| Shard a graph so cross-shard edges are rare | multilevel partitioning, METIS | [20](../Part-4-Strings-and-Graphs/20-Graph-Partitioning-and-Community.md) |
| Find the fraud ring, not the fraud account | Louvain → Leiden | [20](../Part-4-Strings-and-Graphs/20-Graph-Partitioning-and-Community.md) |
| Rank entities by "how much does the graph vote" | PageRank, personalised PPR | [21](../Part-4-Strings-and-Graphs/21-Spectral-Methods-and-PageRank.md) |
| 2.2 TB of reference data must fit in 17 GB | succinct: rank/select, wavelet, LOUDS | [22](22-Advanced-Trees-and-Succinct-Structures.md) |
| "Show me this table as of 10:32" without a copy | HAMT, CoW B-tree, MVCC | [23](23-Persistent-Data-Structures.md) |
| Compaction eats 60% of your IOPS | the DAM model, then Bε-trees | [24](24-External-Memory-and-Cache-Oblivious.md) |

---

## 6. The papers index

Every citation below was checked against the publisher or proceedings record in
**September 2026**, not recalled. Where the canonical venue differs from the
version people actually read, both are given.

**The difficulty dial.** Five levels, calibrated for a strong backend engineer
who is not a mathematician:

```
   ◆◇◇◇◇  1  Read it on a phone. Prose and one formula.
   ◆◆◇◇◇  2  One evening. Standard CS background suffices.
   ◆◆◆◇◇  3  A weekend. You will need probability, and to
             re-read the analysis section twice.
   ◆◆◆◆◇  4  Read the prerequisite paper first, or the
             notation will defeat you.
   ◆◆◆◆◆  5  This is a course, not a paper. Read the
             abstract, the pictures, and the results table;
             take the proof on faith the first time.
```

> **How to use this.** Almost nobody should read a level-4 paper cover to
> cover. Read section 1, the figure that carries the idea, and the experimental
> section. Come back for the proof only when you need to *change* the
> algorithm, not to *use* it.

### 6.1 The membership family

```
   LINEAGE: MEMBERSHIP FILTERS
   ═══════════════════════════════════════════════════
     Bloom 1970  ── 1.44·log2(1/ε) bits, no deletes
        │
        ├─► Counting Bloom (Fan 2000)  deletes, 4× space
        │
        ├─► Cuckoo filter 2014  deletes + better space
        │
        └─► static, near-optimal branch
              Xor 2020 ──► Binary fuse 2022
              Ribbon 2021 (tunable, RocksDB default-able)
```

**Bloom, B. H. (1970).** *Space/Time Trade-offs in Hash Coding with Allowable
Errors.* Communications of the ACM 13(7):422–426.
DOI 10.1145/362686.362692.
**Contribution:** the first structure to trade a bounded, *one-sided* error for
an order-of-magnitude space reduction — and the template for every sketch that
followed. Note what the paper actually optimises: it is framed as a
hyphenation-dictionary problem where "reject time" (the cost of a wrong yes) is
an explicit budget line, which is a more honest framing than most modern
retellings. **Difficulty ◆◇◇◇◇.** Six pages, no measure theory, still the
clearest statement of the trade. Read it — it takes twenty minutes and it is
the intellectual root of Part 1.

**Fan, Andersen, Kaminsky, Mitzenmacher (2014).** *Cuckoo Filter: Practically
Better Than Bloom.* CoNEXT 2014, pp. 75–88. DOI 10.1145/2674005.2674994.
**Contribution:** fingerprints in a cuckoo hash table give you deletion and,
below roughly `ε < 3%`, less space than a space-optimised Bloom filter, with
better cache behaviour because a lookup touches two buckets rather than `k`
random bits. **Difficulty ◆◆◇◇◇.** The partial-key cuckoo trick (relocating an
item knowing only its fingerprint) is the one idea to take away.

**Graf & Lemire (2020).** *Xor Filters: Faster and Smaller Than Bloom and
Cuckoo Filters.* ACM Journal of Experimental Algorithmics 25.
DOI 10.1145/3376122. Successor: **Binary Fuse Filters**, same venue, 2022,
DOI 10.1145/3510449. **Contribution:** for a *static* set, peeling a random
3-hypergraph gives ~1.23× the information-theoretic minimum (xor) and ~1.08×
(binary fuse), with three cache-line probes. **Difficulty ◆◆◆◇◇.** The peeling
argument is the part worth the effort; it recurs in ribbon filters and in LDPC
coding.

### 6.2 Cardinality

**Flajolet & Martin (1985).** *Probabilistic Counting Algorithms for Data Base
Applications.* Journal of Computer and System Sciences 31(2):182–209.
DOI 10.1016/0022-0000(85)90041-8.
**Contribution:** the founding observation — the position of the first 1-bit in
a hash is a geometric random variable, so the *maximum* over a stream estimates
`log2` of the cardinality, and duplicates cost nothing because max is
idempotent. **Difficulty ◆◆◆◇◇.** The analysis uses Mellin transforms; skip
them. Sections 1–2 carry the idea.

**Flajolet, Fusy, Gandouet, Meunier (2007).** *HyperLogLog: the analysis of a
near-optimal cardinality estimation algorithm.* AofA 2007, DMTCS Proceedings
vol. AH, pp. 127–146. DOI 10.46298/dmtcs.3545.
**Contribution:** stochastic averaging plus the **harmonic** mean of `2^ρ`
across registers, which is what tames the variance that the arithmetic mean of
LogLog could not. Gets `1.04/√m` from 5–6 bits per register.
**Difficulty ◆◆◆◆◇.** Read section 2 (the algorithm), section 4's constant
`α_m`, and the table. The complex-analytic core is genuinely a course.

**Heule, Nunkesser, Hall (2013).** *HyperLogLog in Practice: Algorithmic
Engineering of a State of the Art Cardinality Estimation Algorithm.* EDBT 2013,
pp. 683–692. DOI 10.1145/2452376.2452456.
**Contribution:** the engineering paper that made HLL shippable — 64-bit
hashing (removing the `2^32` ceiling), an empirical bias correction replacing
the awkward linear-counting handoff, and a **sparse representation** so a
sketch of 100 items costs bytes, not 12 KB. This is the version in BigQuery,
Redis and most libraries. **Difficulty ◆◆◇◇◇.** The most useful-per-page paper
in Part 1, and a model of how to write up "we made the theory survive
production".

**Ertl (2024).** *UltraLogLog: A Practical and More Space-Efficient Alternative
to HyperLogLog for Approximate Distinct Counting.* PVLDB 17(9).
DOI 10.14778/3654621.3654632. And *ExaLogLog*, arXiv:2402.13726 (2024,
revised 2025). **Contribution:** the same interface — mergeable, idempotent,
constant-time insert — at 24–28% less space for the same error (UltraLogLog),
and 43% less for ExaLogLog. **Difficulty ◆◆◆◆◇.** Worth knowing the numbers
exist, as of September 2026; worth adopting only if cardinality memory is a
top-three line item.

### 6.3 Frequency and quantiles

```
   TWO CURRENCIES OF QUANTILE ERROR
   ══════════════════════════════════════════════════
                RANK ERROR                VALUE ERROR
                (±ε·N in rank)            (±α relative)
                     │                          │
        GK 2001 ─────┤                          │
        t-digest ────┤ (non-uniform, tails)     │
        KLL 2016 ────┘ (optimal space)          │
                                    DDSketch ───┤
                                    HdrHist ────┘
   Pick by the question:
     "the 99th percentile request"  → rank error
     "no answer off by >2%"         → value error
```

**Cormode & Muthukrishnan (2005).** *An improved data stream summary: the
count-min sketch and its applications.* Journal of Algorithms 55(1):58–75
(LATIN 2004). DOI 10.1016/j.jalgor.2003.12.001.
**Contribution:** `d` rows × `w` counters, hash each key once per row, answer
with the **minimum**. Space `O((1/ε)·log(1/δ))` — linear in `1/ε`, not
quadratic, which is what made it the default. **Difficulty ◆◆◇◇◇.** The
Markov-inequality proof of the error bound is four lines and worth doing on a
whiteboard once; it is the cleanest example in the suite of how a sketch bound
is actually built.

**Misra & Gries (1982)**, *Finding repeated elements*, Science of Computer
Programming 2(2):143–152; and **Metwally, Agrawal, El Abbadi (2005)**,
*Efficient Computation of Frequent and Top-k Elements in Data Streams*,
ICDT 2005, LNCS 3363, pp. 398–412. **Contribution:** deterministic
counter-based heavy hitters. Misra-Gries under-counts; Space-Saving over-counts
and additionally reports which items it is confident about.
**Difficulty ◆◆◇◇◇.** Read Space-Saving; it is what Redis `TOPK` implements.

**Greenwald & Khanna (2001).** *Space-Efficient Online Computation of Quantile
Summaries.* SIGMOD 2001, pp. 58–66. DOI 10.1145/375663.375670.
**Contribution:** `O((1/ε)·log(εN))` space with a *worst-case, deterministic*
rank guarantee, by keeping tuples with explicit min/max rank bounds and merging
them adaptively. **Difficulty ◆◆◆◆◇.** The invariant is fiddly. Read it for the
idea that a summary can carry its own error interval.

**Karnin, Lang, Liberty (2016).** *Optimal Quantile Approximation in Streams.*
FOCS 2016, pp. 71–78. arXiv:1603.05346.
**Contribution:** KLL — `O((1/ε)·log log(1/δ))` space, which closed the problem.
Compactors of geometrically growing size, with randomised promotion.
**Difficulty ◆◆◆◆◇.** The construction is elegant and the paper is short; the
optimality proof is not. This is what Apache DataSketches ships as `KllSketch`.

**Dunning & Ertl (2019).** *Computing Extremely Accurate Quantiles Using
t-Digests.* arXiv:1902.04023. (Also Dunning, *The t-digest: efficient estimates
of distributions*, Software Impacts 7, 2021.)
**Contribution:** cluster the sorted stream into centroids whose permitted size
follows a **scale function** that shrinks near `q = 0` and `q = 1`, so tail
quantiles get many small clusters and the median gets few large ones.
**Difficulty ◆◆◇◇◇.** Note honestly what it does *not* give: a uniform
worst-case bound. It is an excellent heuristic with pathological inputs, and
the paper says so.

**Masson, Rim, Lee (2019).** *DDSketch: A Fast and Fully-Mergeable Quantile
Sketch with Relative-Error Guarantees.* PVLDB 12(12):2195–2205.
DOI 10.14778/3352063.3352135.
**Contribution:** logarithmic bucketing — bucket `i` covers
`[γ^i, γ^(i+1))` with `γ = (1+α)/(1−α)` — which is the *only* shape that can
give relative error on the value, and it merges by adding bucket counts.
**Difficulty ◆◆◇◇◇.** The single most directly useful paper in the suite for
anyone who owns an SLO dashboard. Two hours, high return.

### 6.4 Similarity and locality-sensitive hashing

**Broder, A. Z. (1997).** *On the Resemblance and Containment of Documents.*
Compression and Complexity of Sequences (SEQUENCES) 1997, pp. 21–29.
DOI 10.1109/SEQUEN.1997.666900. Extended in Broder, Charikar, Frieze,
Mitzenmacher, *Min-wise independent permutations*, STOC 1998 / JCSS 60(3), 2000.
**Contribution:** MinHash. `P[min h(A) = min h(B)] = J(A,B)` exactly — so `k`
independent hashes give an unbiased Jaccard estimate with standard error
`1/√k`, at `4k` bytes per document regardless of document size.
**Difficulty ◆◆◇◇◇.** The one-line proof (the minimum is equally likely to come
from any element of the union) is the best "aha" in Part 1.

**Indyk & Motwani (1998).** *Approximate Nearest Neighbors: Towards Removing the
Curse of Dimensionality.* STOC 1998, pp. 604–613. DOI 10.1145/276698.276876.
(Journal version: Har-Peled, Indyk, Motwani, *Theory of Computing* 8, 2012.)
**Contribution:** the LSH framework itself — the `(r, cr, p1, p2)`-sensitive
family, the amplification by AND/OR composition, and the `O(n^ρ)` query bound.
Everything called "LSH" since is an instance. **Difficulty ◆◆◆◆◇.** Read the
definition and the amplification lemma; skip the ball-cover machinery.

**Charikar, M. (2002).** *Similarity Estimation Techniques from Rounding
Algorithms.* STOC 2002, pp. 380–388. DOI 10.1145/509907.509965.
**Contribution:** SimHash — random hyperplanes give
`P[collision] = 1 − θ/π`, turning cosine similarity into Hamming distance over
a 64-bit signature. Also the sketch for earth-mover distance.
**Difficulty ◆◆◆◇◇.** The framing — an LSH family falls out of the *rounding
step* of an approximation algorithm — is the deep idea, and it connects Part 1
to [09](../Part-2-Randomised-and-Approximation/09-Approximation-Algorithms.md).

**Datar, Immorlica, Indyk, Mirrokni (2004).** *Locality-sensitive hashing scheme
based on p-stable distributions.* SoCG 2004, pp. 253–262.
DOI 10.1145/997817.997857. **Contribution:** LSH for Euclidean distance
directly, without embedding into Hamming space; `ρ ≈ 1/c`.
**Difficulty ◆◆◆◆◇.** Skim unless you are implementing.

### 6.5 Vector search

```
   LINEAGE: APPROXIMATE NEAREST NEIGHBOUR
   ═════════════════════════════════════════════════════
     LSH 1998 ──────── proof, but constants hurt
        │
     PQ 2011 ───────── compress the vector, not the index
        │                    │
     NSW 2014 ──► HNSW 2016/2020   IVF-PQ (FAISS)
        │                    │           │
        └────────────► DiskANN/Vamana 2019 ◄─── SSD budget
                             │
                        SPANN 2021  (clusters, not a graph)
```

**Jégou, Douze, Schmid (2011).** *Product Quantization for Nearest Neighbor
Search.* IEEE TPAMI 33(1):117–128. DOI 10.1109/TPAMI.2010.57.
**Contribution:** split a `d`-dimensional vector into `m` subvectors, k-means
each subspace to 256 centroids, store `m` bytes. Then **asymmetric distance
computation**: keep the *query* in full precision and look distances up in a
precomputed table, which is both faster and more accurate than quantising both
sides. **Difficulty ◆◆◆◇◇.** The ADC trick is the whole paper; a 768-dim float
vector at 3072 bytes becomes 8–64 bytes. This is why billion-scale vector
search exists at all.

**Malkov & Yashunin (2020).** *Efficient and Robust Approximate Nearest Neighbor
Search Using Hierarchical Navigable Small World Graphs.* IEEE TPAMI
42(4):824–836. DOI 10.1109/TPAMI.2018.2889473. (arXiv:1603.09320, 2016;
predecessor: Malkov, Ponomarenko, Logvinov, Krylov, *Approximate nearest
neighbor algorithm based on navigable small world graphs*, Information Systems
45:61–68, 2014.) **Contribution:** a hierarchy of proximity graphs with
exponentially decaying density, plus a **heuristic neighbour selection** that
keeps long-range links instead of the `M` nearest — which is what actually
prevents the graph from fragmenting into clusters.
**Difficulty ◆◆◇◇◇.** Unusually readable for a TPAMI paper. Algorithms 1–5 are
implementable directly. The `M` / `efConstruction` / `efSearch` discussion is
the most-quoted section in production tuning.

**Jayaram Subramanya, Devvrit, Kadekodi, Krishnaswamy, Simhadri (2019).**
*DiskANN: Fast Accurate Billion-point Nearest Neighbor Search on a Single Node.*
NeurIPS 2019. (The NeurIPS record still carries the working title "Rand-NSG";
the algorithm is **Vamana**.) **Contribution:** a *flat* graph built with a
pruning rule (`α`-RNG) that keeps the diameter low, so a query needs a few
hundred hops → a few SSD reads, and the index for 10^9 points fits one box with
64 GB RAM plus an SSD. PQ codes stay in RAM for routing; full vectors live on
disk for reranking. **Difficulty ◆◆◆◇◇.** Read it with
[15](../Part-3-Search-and-Indexing/15-Billion-Scale-and-DiskANN.md) open; the
paper is thin on the I/O cost model that makes the design inevitable.

### 6.6 Inverted indexes and ranking

**Robertson & Zaragoza (2009).** *The Probabilistic Relevance Framework: BM25
and Beyond.* Foundations and Trends in Information Retrieval 3(4):333–389.
DOI 10.1561/1500000019. (Original: Robertson, Walker, Jones, Hancock-Beaulieu,
Gatford, *Okapi at TREC-3*, 1994.)
**Contribution:** the derivation of BM25 from the probabilistic relevance
model, rather than as a folk formula. The saturation and length-normalisation
terms stop being magic once you see them fall out of a 2-Poisson eliteness
model. **Difficulty ◆◆◆◇◇.** Read the survey, not TREC-3. Sections 3 and 4
justify the two knobs you will actually tune:

```
                                  f(t,d) · (k1 + 1)
  score(d,q) = Σ_t IDF(t) · ─────────────────────────────────
                             f(t,d) + k1·(1 − b + b·|d|/avgdl)
```

**Read it as:** each query term contributes its rarity (`IDF`) times a term
frequency that *saturates* — the tenth occurrence adds far less than the second
— and that saturation point is shifted by how long the document is relative to
average.

- `f(t,d)` — raw count of term `t` in document `d`
- `k1` — saturation rate; Lucene default 1.2. Higher = counts matter longer.
- `b` — length-normalisation strength in `[0,1]`; Lucene default 0.75.
  `b = 0` ignores length entirely.
- `avgdl` — mean document length in the collection, in tokens

**Broder, Carmel, Herscovici, Soffer, Zien (2003).** *Efficient query evaluation
using a two-level retrieval process.* CIKM 2003, pp. 426–434.
DOI 10.1145/956863.956944. **Contribution:** WAND — keep a per-term upper bound
on its contribution, sort cursors by document ID, and pivot past any document
whose *maximum possible* score cannot displace the current `k`-th best. Exact
top-`k`, most of the postings skipped. **Difficulty ◆◆◇◇◇.**

**Ding & Suel (2011).** *Faster top-k document retrieval using block-max
indexes.* SIGIR 2011, pp. 993–1002. DOI 10.1145/2009916.2010048.
**Contribution:** WAND's global per-term bound is far too loose; store a maximum
per *block* of the posting list, and whole blocks become skippable. This is the
single biggest constant-factor win in modern keyword search and is what Lucene
implements. **Difficulty ◆◆◇◇◇.** Read it immediately after WAND; the delta is
one idea and the payoff is 3–5×.

**Vigna, S. (2013).** *Quasi-Succinct Indices.* WSDM 2013, pp. 83–92.
DOI 10.1145/2433396.2433409. **Contribution:** Elias-Fano encoding of posting
lists — `2 + log2(u/n)` bits per element with `O(1)` `select`, so you get
compression *and* random access, which run-length codes cannot give you.
**Difficulty ◆◆◆◇◇.**

### 6.7 Strings

**Ukkonen, E. (1995).** *On-line construction of suffix trees.* Algorithmica
14(3):249–260. DOI 10.1007/BF01206331.
**Contribution:** linear-time suffix tree construction that processes the text
**left to right, one symbol at a time**, using suffix links, open-ended edges
and the "active point". Weiner (1973) and McCreight (1976) got there first but
built right-to-left or off-line; Ukkonen's is the one people implement because
online is what a real pipeline needs. **Difficulty ◆◆◆◆◇.** Famously hard to
read cold. The honest route: read Gusfield's chapter 6 first, then Ukkonen for
the details. Budget a weekend, and expect the three implicit-tree "rules" to
click only after you trace `banana` by hand.

**Aho & Corasick (1975).** *Efficient string matching: an aid to bibliographic
search.* Communications of the ACM 18(6):333–340. DOI 10.1145/360825.360855.
**Contribution:** a trie of all patterns plus **failure links** (the exact
multi-pattern generalisation of KMP's failure function) gives you every match of
every pattern in `O(n + m + z)` — independent of how many patterns there are.
**Difficulty ◆◆◇◇◇.** Fifty years old and it still runs in Snort, Suricata,
ClamAV and every WAF. Read it, then read
[18](../Part-4-Strings-and-Graphs/18-String-Matching.md) for why Hyperscan beats
it 8× on real traffic despite worse asymptotics — the goto table blows the
L2 cache.

**Ferragina & Manzini (2000).** *Opportunistic Data Structures with
Applications.* FOCS 2000, pp. 390–398. DOI 10.1109/SFCS.2000.892127.
**Contribution:** the FM-index — count occurrences of a pattern by
backward-searching the Burrows-Wheeler transform with rank queries, in space
`nH_k + o(n)` bits, i.e. *smaller than the text* while still being an index.
**Difficulty ◆◆◆◆◇.** The LF-mapping is the idea; the entropy analysis is not
needed to implement it. Prerequisite: Burrows & Wheeler, *A Block-sorting
Lossless Data Compression Algorithm*, DEC SRC Research Report 124, 1994 —
which is a genuinely delightful read at ◆◆◇◇◇.

### 6.8 Graphs

**Tarjan, R. E. (1972).** *Depth-First Search and Linear Graph Algorithms.*
SIAM Journal on Computing 1(2):146–160. DOI 10.1137/0201010.
**Contribution:** the paper that made DFS a *technique* rather than a traversal.
Strongly connected components and biconnected components in one pass, using
discovery indices and low-links. **Difficulty ◆◆◇◇◇.** Short, clear, and the
low-link invariant is worth deriving yourself. Essentially every "find the
dependency cycle" tool descends from this.

**Dinitz, E. A. (1970).** *Algorithm for solution of a problem of maximum flow
in networks with power estimation.* Soviet Mathematics Doklady 11:1277–1280
(translated from Doklady Akademii Nauk SSSR 194(4), 1970).
**Contribution:** level graphs plus blocking flows give `O(V²E)` in general and
`O(E√V)` on unit capacities — the first strongly polynomial max-flow bound, and
still the practical default. The history is worth knowing: Dinitz derived it in
a 1969 class exercise set by Adel'son-Vel'skii, unaware of Ford-Fulkerson's
complexity issue. See Dinitz's own retrospective, *Dinitz' Algorithm: The
Original Version and Even's Version*, LNCS 3895, 2006.
**Difficulty ◆◆◆◇◇** for the retrospective; the 1970 note is four pages of
terse translation. Read the retrospective.

**Blondel, Guillaume, Lambiotte, Lefebvre (2008).** *Fast unfolding of
communities in large networks.* Journal of Statistical Mechanics: Theory and
Experiment, 2008(10):P10008. DOI 10.1088/1742-5468/2008/10/P10008.
**Contribution:** Louvain — greedily move nodes to the neighbouring community
that most increases modularity, then contract each community to a supernode and
repeat. Near-linear in practice on graphs with 10^8 edges.
**Difficulty ◆◆◇◇◇.** Six pages. The modularity objective it maximises:

```
  Q = (1/2m) · Σ_{i,j} [ A_ij − (k_i·k_j)/(2m) ] · δ(c_i, c_j)
```

**Read it as:** modularity is the fraction of edges that fall inside
communities, minus the fraction you would expect if the same nodes had rewired
at random keeping their degrees.

- `A_ij` — 1 if there is an edge `i–j` (or its weight), else 0
- `k_i` — degree of node `i`; `m` — total number of edges
- `δ(c_i, c_j)` — 1 when `i` and `j` are in the same community, else 0
- the subtracted term is the **null model**: this is why modularity has a
  resolution limit and cannot see communities smaller than `√(2m)` edges

**Traag, Waltman, van Eck (2019).** *From Louvain to Leiden: guaranteeing
well-connected communities.* Scientific Reports 9:5233.
DOI 10.1038/s41598-019-41695-z. (arXiv:1810.08473.)
**Contribution:** the paper that showed Louvain's output can be *internally
disconnected* — up to 25% badly connected and 16% outright disconnected
communities in their experiments — and fixed it with a refinement phase. Leiden
also runs faster. **Difficulty ◆◆◇◇◇.** Read both together; the pair is a
short, excellent case study in how a beloved heuristic hides a correctness bug
for eleven years.

**Page, Brin, Motwani, Winograd (1999).** *The PageRank Citation Ranking:
Bringing Order to the Web.* Stanford InfoLab Technical Report 1999-66
(previously SIDL-WP-1999-0120). See also Brin & Page, *The anatomy of a
large-scale hypertextual Web search engine*, WWW7 / Computer Networks
30(1–7):107–117, 1998. **Contribution:** rank a node by the stationary
distribution of a random walk with restart, which is both a linear-algebra
object and a story about a bored surfer.

```
  PR(v) = (1 − d)/N  +  d · Σ_{u ∈ In(v)} PR(u) / outdeg(u)
```

**Read it as:** a page's score is a small baseline everyone gets, plus a share
of every page that links to it, split evenly among that page's outgoing links.

- `d` — damping factor, the probability the surfer follows a link rather than
  teleporting; 0.85 in the original paper
- `N` — number of nodes; `In(v)` — pages linking to `v`
- `outdeg(u)` — number of outgoing links from `u`; dangling nodes
  (`outdeg = 0`) need explicit handling or mass leaks out of the system

**Difficulty ◆◆◇◇◇.** The tech report is informal and readable. The thing to
take away is not the formula but that **the damping factor is the convergence
rate**: the error contracts by `d` per iteration, so `d = 0.85` needs ~50–100
iterations for six digits and `d = 0.99` needs thousands.

### 6.9 Structures, persistence and memory

**Bagwell, P. (2001).** *Ideal Hash Trees.* EPFL technical report,
Infoscience record 64398 (`lampwww.epfl.ch/papers/idealhashtrees.pdf`).
**Contribution:** HAMT — a trie over the *hash* of the key, where each node
stores a 32-bit bitmap plus a densely packed array of only the children that
exist, so `popcount(bitmap & (bit − 1))` gives the child's index. Depth
`log32 n` ≤ 7 for any realistic `n`. **Difficulty ◆◆◇◇◇.** The paper is a
technical report and reads like one, but the bitmap+popcount idea is fifteen
minutes of reading and it backs Clojure's `PersistentHashMap`, Scala's
`immutable.HashMap`, Kotlin's `persistentHashMapOf` and immutable.js.

**Steindorfer & Vinju (2015).** *Optimizing Hash-Array Mapped Tries for Fast and
Lean Immutable JVM Collections.* OOPSLA 2015, SIGPLAN Notices 50(10):783–800.
DOI 10.1145/2814270.2814312. **Contribution:** CHAMP — separate the bitmaps for
inline entries and sub-nodes, keep sub-nodes at the *end* of the array, and
canonicalise on delete. Result: ~30% less memory and an order of magnitude
faster iteration and equality checking on the JVM.
**Difficulty ◆◆◇◇◇.** Written by JVM people for JVM people, with real
allocation numbers. If you read one paper from Part 5 as a Java engineer,
read this one.

**Driscoll, Sarnak, Sleator, Tarjan (1989).** *Making Data Structures
Persistent.* Journal of Computer and System Sciences 38(1):86–124
(STOC 1986 preliminary). DOI 10.1016/0022-0000(89)90034-2.
**Contribution:** the general theorems — path copying, fat nodes, and node
copying, giving `O(1)` amortised space overhead per update for any
bounded-in-degree linked structure. **Difficulty ◆◆◆◆◇.** Read section 1 and the
path-copying analysis; the node-copying proof is a level-5 slog for a result
you will use as a black box.

**Jacobson, G. (1989).** *Space-efficient static trees and graphs.* FOCS 1989,
pp. 549–554. DOI 10.1109/SFCS.1989.63533.
**Contribution:** founded succinct data structures — `rank` and `select` on a
bit vector in `O(1)` with `o(n)` extra bits, and the LOUDS tree encoding at
`2n + o(n)` bits, which is information-theoretically optimal.
**Difficulty ◆◆◆◆◇.** Six pages, dense. The two-level directory idea (superblock
counts + block counts + a lookup table) is the whole trick and generalises far
beyond bit vectors.

**Aggarwal & Vitter (1988).** *The Input/Output Complexity of Sorting and
Related Problems.* Communications of the ACM 31(9):1116–1127.
DOI 10.1145/48529.48535.
**Contribution:** the DAM (external memory) model and its three lower bounds —
scanning, sorting and permuting. Everything about why a B-tree node is one page
and why compaction costs what it costs starts here.
**Difficulty ◆◆◆◇◇.** The counting argument for the sort bound is derivable on
a whiteboard in ten minutes once you have seen it; see
[24](24-External-Memory-and-Cache-Oblivious.md) §5.

**Frigo, Leiserson, Prokop, Ramachandran (1999).** *Cache-Oblivious Algorithms.*
FOCS 1999, pp. 285–298. Journal version: ACM Transactions on Algorithms
8(1):4, 2012. DOI 10.1145/2071379.2071383. Companion: Prokop, *Cache-Oblivious
Algorithms*, MIT MEng thesis, 1999.
**Contribution:** the ideal-cache model, and the astonishing result that you can
hit the *optimal* I/O bound without knowing `B` or `M` at all — via recursive
divide-and-conquer that eventually produces subproblems of every size, one of
which fits. Introduces the van Emde Boas layout and funnelsort.
**Difficulty ◆◆◆◆◇.** The two justification lemmas (optimal replacement,
tall-cache) are the load-bearing part; the FFT section can wait. Follow-ups
worth knowing: Brodal & Fagerberg's lazy funnelsort (ESA 2002) and their proof
that the tall-cache assumption is *necessary* (STOC 2003).

### 6.10 Adjacent canon — one line each

These are not in the brief's list but appear repeatedly in the suite; the
citations are verified and the difficulty is honest.

| Paper | Year / venue | Contribution | Diff |
|---|---|---|---|
| Alon, Matias, Szegedy | STOC 1996, pp. 20–29 | founded streaming; `F2` in `O(log n)`; Gödel Prize 2005 | ◆◆◆◆◇ |
| Vitter, *Random Sampling with a Reservoir* | ACM TOMS 11(1):37–57, 1985 | uniform sample of an unbounded stream, Algorithm Z | ◆◆◇◇◇ |
| Karger et al., *Consistent hashing and random trees* | STOC 1997, pp. 654–663 | key→node with `O(1/V)` churn on membership change | ◆◆◆◇◇ |
| Pugh, *Skip lists* | CACM 33(6):668–676, 1990 | balance by coin flip; no rotations, so lock-free is possible | ◆◇◇◇◇ |
| Chambi, Lemire, Kaser, Godin, *Roaring* | Softw. Pract. Exper. 46(5):709–719, 2016 | hybrid containers per 2^16 chunk; up to 900× faster intersections | ◆◆◇◇◇ |
| Mitzenmacher, *The power of two choices* | IEEE TPDS 12(10):1094–1104, 2001 | two random probes drop max load from `log n/log log n` to `log log n` | ◆◆◆◇◇ |
| Sleator & Tarjan, *Amortized efficiency of list update and paging rules* | CACM 28(2):202–208, 1985 | competitive analysis; LRU is `k`-competitive | ◆◆◆◇◇ |
| Myers, *An O(ND) difference algorithm* | Algorithmica 1(2):251–266, 1986 | the diff in `git` | ◆◆◆◇◇ |
| Brodal & Fagerberg, *Lower bounds for external memory dictionaries* | SODA 2003 | the Bε-tree trade-off curve between reads and writes | ◆◆◆◆◇ |
| Dean & Barroso, *The Tail at Scale* | CACM 56(2):74–80, 2013 | why p99 is a systems problem, not a statistics problem | ◆◇◇◇◇ |

---

## 7. The ten papers, if you only read ten

Ranked by *return per hour* for a backend engineer moving toward staff, not by
citation count.

```
   THE SHORT LIST                              hrs   diff
   ══════════════════════════════════════════════════════
    1  Bloom 1970                              0.5   ◆◇◇◇◇
    2  DDSketch, VLDB 2019                     2     ◆◆◇◇◇
    3  HyperLogLog in Practice, EDBT 2013      2     ◆◆◇◇◇
    4  Count-Min, J. Algorithms 2005           2     ◆◆◇◇◇
    5  Broder, MinHash, SEQUENCES 1997         1.5   ◆◆◇◇◇
    6  HNSW, TPAMI 2020                        3     ◆◆◇◇◇
    7  Block-Max WAND, SIGIR 2011              2     ◆◆◇◇◇
    8  Aho-Corasick, CACM 1975                 1.5   ◆◆◇◇◇
    9  CHAMP, OOPSLA 2015                      2.5   ◆◆◇◇◇
   10  Aggarwal & Vitter, CACM 1988            3     ◆◆◆◇◇
   ──────────────────────────────────────────────────────
      total ≈ 20 hours. Two weekends.
```

**Why these ten and not the famous ten.** Every one of them changes a decision
you will actually make: how big to make a filter, which quantile sketch to put
behind an SLO, whether to intersect two cardinality estimates, how to size an
ANN index, why your search is slow, why your immutable map is slow on the JVM,
and why your compaction costs what it costs. The papers that are *more* famous
— Indyk-Motwani, Frigo et al., Driscoll et al. — are more beautiful and change
fewer Tuesdays.

---

## 8. Books worth the time

Not a bibliography. Eight books, each with the specific reason it beats the
alternatives, and what to skip.

| Book | Year / ed. | Read it for | Skip |
|---|---|---|---|
| Medjedovic, Tahirovic, Dedovic, *Algorithms and Data Structures for Massive Datasets* | Manning, 2022 | the only book that covers this suite's exact territory at practitioner depth | nothing; it is 304 pages |
| Kleppmann & Riccomini, *Designing Data-Intensive Applications* | O'Reilly, 2nd ed., March 2026 | where these structures sit in a system; the best systems book of the decade | ch. 1 if you are senior |
| Leskovec, Rajaraman, Ullman, *Mining of Massive Datasets* | Cambridge, 3rd ed., 2020 | ch. 3 (LSH) and ch. 4 (streams) are the best written treatments anywhere; free PDF at mmds.org | the ML chapters |
| Mitzenmacher & Upfal, *Probability and Computing* | Cambridge, 2nd ed., 2017 | the concentration bounds every sketch proof uses; ch. 5 balls-in-bins is Part 2 | the martingale chapters, first pass |
| Petrov, *Database Internals* | O'Reilly, 2019 | B-trees, LSM-trees and write amplification with real engine numbers | part II if you know consensus |
| Navarro, *Compact Data Structures* | Cambridge, 2016 | the definitive succinct-structures text: rank/select, wavelet trees, FM-index | read as reference, not cover to cover |
| Cormen, Leiserson, Rivest, Stein, *Introduction to Algorithms* | MIT Press, 4th ed., 2022 | the backstop when a proof technique is unfamiliar; 4th ed. adds online algorithms and bipartite matching | do not read linearly |
| Gusfield, *Algorithms on Strings, Trees and Sequences* | Cambridge, 1997 | ch. 5–7: the only humane explanation of Ukkonen | the biology half unless you need it |

### 8.1 The reading order

The order matters more than the list. Three of these are prerequisites for the
others, and reading them out of order wastes weeks.

```
   READING ORDER — ~6 MONTHS AT 4 HRS/WEEK
   ═══════════════════════════════════════════════════════

   MONTH 1–2   ┌──────────────────────────────────────┐
   orientation │ DDIA 2nd ed. (2026)                  │
               │  → gives you the systems vocabulary  │
               │    that makes everything else land   │
               └───────────────┬──────────────────────┘
                               ▼
   MONTH 2–3   ┌──────────────────────────────────────┐
   the core    │ Medjedovic et al., Massive Datasets  │
               │  + this suite, Parts 1–2 in parallel │
               │  → sketches, filters, streaming      │
               └───────────────┬──────────────────────┘
                               ▼
              ┌────────────────┴─────────────────┐
              ▼                                  ▼
   MONTH 3–4  ┌──────────────────┐   ┌──────────────────────┐
   pick a lane│ MMDS ch. 3–4     │   │ Petrov, DB Internals │
              │ (LSH, streams)   │   │ (storage engines)    │
              │ → retrieval lane │   │ → storage lane       │
              └────────┬─────────┘   └──────────┬───────────┘
                       ▼                        ▼
   MONTH 5    ┌──────────────────────────────────────┐
   the math   │ Mitzenmacher & Upfal ch. 1–5, 12–13  │
   backfill   │  → read AFTER you have felt the need │
               └───────────────┬──────────────────────┘
                               ▼
   MONTH 6    ┌──────────────────────────────────────┐
   depth      │ Navarro (succinct) OR Gusfield       │
               │ (strings) — as reference, on demand  │
               └──────────────────────────────────────┘

   CLRS 4th ed. sits beside all of this as a lookup, never
   as a linear read. Reading it front to back is a
   well-known way to spend six months and learn nothing you
   can deploy.
```

> **The counter-intuitive one.** Read the probability book **fifth**, not
> first. Mitzenmacher & Upfal is excellent and will bore you into quitting if
> you read it before you have watched a Count-Min sketch overcount in
> production. Chernoff bounds are memorable exactly once you have needed one.
> This is the same argument the suite makes for putting hashing (doc 01) where
> it sits — motivation before machinery.

> **Java dev note.** Two books on this shelf are unusually JVM-friendly.
> Petrov's *Database Internals* uses Cassandra and other JVM engines as its
> worked examples throughout, so the buffer-pool and compaction chapters map
> directly onto heap-versus-off-heap decisions you have already made. And the
> CHAMP paper (§6.9) is effectively a short book chapter on JVM object layout —
> object headers, array-of-object indirection, and why an `Object[]` of boxed
> `Integer` costs what it costs. Together they are the best available bridge
> between "algorithms" and "why does this JVM service use 14 GB".

---

## 9. Courses worth the calendar time

Verified as available, September 2026. All free unless noted.

| Course | Who / where | Why this one |
|---|---|---|
| Sketching Algorithms for Big Data | Nelson (Berkeley) & Woodruff; `sketchingbigdata.org` | the canonical lecture series for Part 1; full notes and video |
| 15-859: Algorithms for Big Data | Woodruff, CMU | the deepest treatment of sketching-as-linear-algebra; notes public |
| 6.851 Advanced Data Structures | Demaine, MIT | succinct, persistent, cache-oblivious — the exact Part 5 syllabus; last offered Spring 2021, materials still the best available |
| CS168: The Modern Algorithmic Toolbox | Stanford | the gentlest on-ramp: LSH, sketching, SVD, with programming assignments |
| CS276 / Introduction to Information Retrieval | Manning et al., Stanford | inverted indexes, BM25, evaluation; pairs with the free IR book |

```
   COURSE → SUITE MAPPING
   ═══════════════════════════════════════════════
   sketchingbigdata.org ──► docs 01–07  (Part 1)
   CS168                ──► docs 01–07, 12–14
   15-859 (CMU)         ──► docs 04, 06, 07
   6.851 (MIT)          ──► docs 22, 23, 24
   CS276 (Stanford)     ──► doc 16
```

**On MOOCs generally.** The algorithms-course market is saturated with material
that stops at "here is a red-black tree". The five above are the ones that go
past the interview boundary into the territory this suite occupies. If you have
limited time, watch the sketching lectures and do CS168's problem sets; the
rest is reference.

---

## 10. How to read a systems paper in 40 minutes

A protocol, because "read the paper" is not actionable advice and most of these
papers are not meant to be read linearly. This is the version tuned for the
papers above, where the goal is *decide and implement*, not *review*.

```
   THE 40-MINUTE PASS
   ═══════════════════════════════════════════════════════

   00:00 ─► ABSTRACT + CONCLUSION
   05:00    Two questions only:
            · what resource does this buy back?
            · what does it give up to get it?
              │
   05:00 ─► THE PICTURE
   12:00    Find the one figure that IS the idea (Fig. 1 or
            2, usually). Redraw it by hand. If you cannot
            redraw it, you have not understood it.
              │
   12:00 ─► THE ALGORITHM BOX
   25:00    Skip the proofs. Read the pseudocode. Trace it
            on five elements. Write down every parameter and
            what happens as it → 0 and → ∞.
              │
   25:00 ─► THE RESULTS TABLE
   35:00    What is the baseline? Is it a fair one? What is
            the axis they did NOT plot? (Almost always:
            build time, memory at build, or update cost.)
              │
   35:00 ─► THE THREAT
   40:00    One sentence: "this fails when ______."
            If you cannot fill the blank, you have read
            marketing, not a paper.
```

**Applied to three of the papers above, to show it works:**

| Paper | Buys back | Gives up | Fails when |
|---|---|---|---|
| Bloom 1970 | 30–40× memory vs a hash set | certainty, and deletion | you cannot tolerate a false yes, or `n` is unknown at build |
| HNSW 2020 | `O(log n)` search vs `O(n)` | RAM (`8M` bytes/vector of graph) and exact recall | deletes are frequent, or a filter cuts the graph into islands |
| DiskANN 2019 | 10× density per node | build time (hours) and update freshness | the workload is write-heavy rather than read-heavy |

> **Java dev note.** This is the same discipline as reading a JEP. You do not
> read JEP 444 to learn virtual threads; you read the "Motivation" and
> "Alternatives" sections, then the one paragraph about pinning — because that
> is where the failure mode lives. "Where does it fail" is the highest-value
> question you can ask of any engineering document, and papers hide the answer
> in the same place JEPs do: the section right before the references.

---

## 11. The failure-mode index

The other reason to return to this page: something is wrong in production and
you need the knob, fast.

| Observed | Likely cause | Where |
|---|---|---|
| Filter false-positive rate is 8%, configured 1% | filter sized for `n`, actual inserts ≫ `n` | [02](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md) |
| Distinct count is exactly 0.7× truth, consistently | merging HLLs of different precision `p`, or intersecting them | [03](../Part-1-Probabilistic-and-Streaming/03-HyperLogLog.md) |
| Rare-key frequencies are pure noise | additive `ε·N` error; the key is below the noise floor | [04](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md) |
| Dashboard p99 is lower than any real request | someone averaged percentiles across shards | [05](../Part-1-Probabilistic-and-Streaming/05-Quantile-Sketches.md) |
| p99.9 is a step function with three values | histogram buckets too coarse in the tail | [05](../Part-1-Probabilistic-and-Streaming/05-Quantile-Sketches.md) |
| One tenant's traffic pins one CPU at 100% | shared hash seed across tenants, or regex backtracking | [01](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md), [18](../Part-4-Strings-and-Graphs/18-String-Matching.md) |
| Hit rate collapses for 40 min after scale-out | ring rehash without bounded loads or vnodes | [08](../Part-2-Randomised-and-Approximation/08-Randomized-Algorithms.md) |
| Recall@10 falls 0.94 → 0.71 when a filter is added | post-filtering an ANN result set | [13](../Part-3-Search-and-Indexing/13-HNSW.md) |
| ANN recall degrades slowly over weeks | tombstoned deletes never compacted; graph fragmenting | [13](../Part-3-Search-and-Indexing/13-HNSW.md) |
| Search p99 spikes only on 1-term queries | no pruning possible; the whole posting list is scanned | [16](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md) |
| Community detection returns disconnected "communities" | Louvain's known defect; switch to Leiden | [20](../Part-4-Strings-and-Graphs/20-Graph-Partitioning-and-Community.md) |
| PageRank hasn't converged after 200 iterations | dangling-node mass leaking, or `d` too close to 1 | [21](../Part-4-Strings-and-Graphs/21-Spectral-Methods-and-PageRank.md) |
| Immutable map is 4× the memory you expected | HAMT not CHAMP; boxed keys; no transients on bulk build | [23](23-Persistent-Data-Structures.md) |
| Throughput drops 3× when you add threads | false sharing on adjacent counters, one cache line | [24](24-External-Memory-and-Cache-Oblivious.md) |
| Scan is 10× slower than `N/B` predicts | random access disguised as sequential; check `iostat -x` | [24](24-External-Memory-and-Cache-Oblivious.md) |

---

## 12. Where this ships, as of September 2026

The version numbers below date; the *fact that these are commodity* does not.
Verified September 2026.

| Structure | Ships in | Note |
|---|---|---|
| Bloom / cuckoo / Count-Min / Top-K / t-digest | Redis Open Source 8 | promoted from the RedisBloom module into core; standard ACL categories |
| HLL, KLL, Theta, CPC, Count-Min | Apache DataSketches (Java, C++, Python) | Druid and Pinot consume it; the Java build targets 21+ and uses the FFM API |
| BM25, Block-Max WAND, HNSW, int8 quantization | Apache Lucene 10.5.1 | latest stable line as of September 2026; int8 HNSW cuts vector RAM ~4× |
| HNSW, halfvec, iterative index scans | pgvector 0.8.x on PostgreSQL | HNSW dimension cap 2000 for `vector`, 4000 for `halfvec` |
| DiskANN / Vamana | pgvectorscale, Azure Cosmos DB, Milvus | self-managed on Postgres; not on RDS as of mid-2026 |
| W-TinyLFU (Count-Min + doorkeeper) | Caffeine | the default cache on the JVM; a frequency sketch with eviction bolted on |
| Roaring bitmaps | Lucene, Spark, Druid, Pinot, ClickHouse | `RoaringBitmap` on Maven Central |
| Bloom / ribbon filters | RocksDB, Cassandra, HBase | ribbon trades CPU for ~30% less space at the same `ε` |
| Aho-Corasick | Snort, Suricata, ClamAV, most WAFs | superseded at line rate by Hyperscan's SIMD literal matchers |
| HAMT / CHAMP | Clojure, Scala, Kotlin immutable collections, immutable.js | CHAMP layout in the modern implementations |

> **Java dev note — the SIMD footnote.** Several of these (PQ distance tables,
> posting-list intersection, Roaring container ops) are 2–8× faster with
> explicit vector instructions. On the JVM the Vector API is still an
> **incubator** module: JEP 529 in JDK 26 (March 2026) was the eleventh
> incubation, and JEP 537 proposes a twelfth for JDK 27 (September 2026). It
> stays incubating until Project Valhalla's value types land. So as of
> September 2026: use it behind a flag, do not put `--add-modules
> jdk.incubator.vector` in a production start script you cannot change, and
> lean on the JIT's auto-vectorisation of simple `float[]` loops instead — it
> handles the dot product well and the gather-heavy PQ lookup badly.

---

## 13. Summary: what this page is for

You should now be able to do the following **without opening a browser**:

- [ ] State the three axes of any structure — what it answers, how it is
      wrong, what it costs — as one sentence (§2).
- [ ] Distinguish the six error contracts, and specifically say why an
      additive-vs-`N` bound makes rare-key frequency meaningless and a
      relative bound does not (§3.1).
- [ ] Recall that `ε` is expensive and `δ` is nearly free, and size a filter
      or sketch from the five formulas in §4.6 without a reference.
- [ ] Go from a production symptom to a candidate structure and the doc that
      derives it, in one table lookup (§5, §11).
- [ ] Name the paper behind any structure in the glossary, its venue and
      decade, and whether it is worth your evening (§6).
- [ ] Give a reading order for the books that does not waste two months
      (§8.1) — and say why the probability text comes fifth.
- [ ] Run the 40-minute paper protocol and finish with the sentence "this
      fails when ______" (§10).

**Where to go next.** Back to the top:
[00 — README and Learning Path](../00-README-and-Learning-Path.md) has the
dependency graph and the tracks. If you want the material to stick, the honest
answer is that reading this suite twice is worth less than implementing four of
its structures once — a Bloom filter with a measured false-positive rate, a
Count-Min sketch you can make overcount on purpose, an HNSW index you can push
to 0.7 recall by mis-setting `efSearch`, and a Fenwick tree. Each is under 200
lines of Java. The formulas in §4.6 stop being trivia the first time you
predict a number, measure it, and find you were right.

**A closing note on this page's honesty.** Every citation above was checked
against the publisher, proceedings or arXiv record in September 2026 rather
than recalled, because a wrong page number in a reference table is worse than
no reference table — it is confidently wrong, and it propagates. The volatile
numbers (§12, and the tool versions throughout) are tagged with the month they
were true. Re-check them when the year changes; the structures will not have
moved, and the version numbers will have.
