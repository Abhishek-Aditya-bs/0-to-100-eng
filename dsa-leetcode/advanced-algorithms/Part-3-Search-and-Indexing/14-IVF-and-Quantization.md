# IVF, Product Quantization and Compression

> **Where this sits.** Fourteenth document in **Advanced-Algorithms**, third
> in **Part 3**. Doc
> [12](12-Vector-Search-Foundations.md) established the budget: a query
> costs `candidates_scored × cost_per_score`, and those are **independent
> axes**. Doc
> [13](13-Approximate-Nearest-Neighbour-Indexes.md) spent the whole
> document on the first axis — HNSW, Vamana, the coarse quantiser — making
> `candidates_scored` small. Every one of those structures still stores
> your vectors as `float32` and still pays `4·d` bytes per vector, and on a
> billion vectors that is **four terabytes** before you have built a single
> edge.
>
> This document is the second axis. It is about making each candidate
> **cheap** rather than making candidates **few**: k-means partitioning as
> the container (IVF), product quantization derived from the rate–distortion
> problem it actually solves, the asymmetric lookup-table trick that makes
> it fast, optimised and residual variants, scalar `int8`, the binary +
> rescore cascade that has become the pragmatic default, and Matryoshka
> truncation attacking the one axis quantization cannot touch — the
> dimension itself.
>
> **Punchline:** an ANN graph buys you latency and charges you memory. A
> quantizer buys you memory *and* latency and charges you **recall you can
> buy back for almost nothing**, because a second pass over 200
> full-precision vectors costs less than 0.1% of what the first pass over
> a billion compressed ones cost. Every serious 2026 vector stack is a
> **two-stage funnel**, and this document is how you size it.

---

## 1. The felt problem: RAM is the only resource you cannot overcommit

You have a corpus. It grew. Here is exactly what happens, in the order it
happens, and none of it is a latency problem.

```
  A CORPUS TIMELINE NOBODY PLANS FOR
  ═══════════════════════════════════════════════════
  month 1   2 M chunks   d=1024 fp32   →   8.2 GB
            "just put it in Postgres"        fine
  month 4  20 M chunks                 →    82 GB
            HNSW graph M=32 adds             + 5 GB
            still one r7g.4xlarge (128 GB)   tight
  month 9 120 M chunks                 →   492 GB
            page cache thrashing, p99
            goes 12 ms → 900 ms, CPU flat    ✗
  month 11 shard across 6 nodes for
            MEMORY, not for QPS              6× bill
  month 14 400 M chunks                → 1.64 TB
            the vector bill is now the
            single largest infra line        ✗✗
```

Notice what never appears in that timeline: a CPU bottleneck. Doc 12 §6
measured it — a distance scan is a **streaming read**, arithmetic intensity
around 0.5 flops per byte, so its cost is `bytes / bandwidth` and nothing
else. When the working set stops fitting in RAM, you do not get a gentle
2× slowdown; you fall off a cliff whose height is the ratio of DRAM
latency to NVMe latency, roughly **80 ns versus 80 µs — a factor of 1000**.

> **Key idea.** Compute you can overcommit: threads queue, latency degrades
> smoothly, autoscaling absorbs the spike. Memory you cannot. A vector
> index either fits or it does not, and the transition is discontinuous.
> That is why compression is not an optimisation in this field — it is the
> thing that decides which machine you are allowed to buy.

**The scaling arithmetic, stated once.** Sharding for QPS is linear and
cheap: double the replicas, double the throughput, the corpus per node is
unchanged. Sharding for **memory** is different — each new shard needs its
own copy of the runtime, its own graph overhead, its own coordinator hop,
and every query must now fan out to *all* shards and merge, because the
top-`k` could be anywhere.

```
   scale for QPS         scale for RAM
   ─────────────         ─────────────
   replicas: N           shards: S
   query hits 1 node     query hits S nodes
   p99 = node p99        p99 = max of S node p99s
   recall unchanged      recall unchanged, tail worse
   cost ∝ QPS            cost ∝ corpus  ← the bad one
```

**Read it as:** replicating for throughput leaves your tail latency alone;
sharding for capacity makes every query wait on the slowest of `S` nodes,
so your p99 degrades as you grow even when nothing is overloaded.

- `S` — number of memory shards; `p99` of a fan-out is the **max** order
  statistic of `S` independent draws, which is much worse than the mean.

Halving bytes per vector therefore does something replication cannot: it
halves `S`, which improves latency, cost, and operational surface at once.

> **Java dev note.** You have felt this exact discontinuity as a JVM heap
> problem. A service at 60% heap occupancy runs G1 young collections in 3 ms
> and nobody notices. At 92% occupancy the same service enters back-to-back
> mixed collections and the p99 goes to seconds. The vector-index version
> is the page cache instead of the heap and NVMe instead of a GC pause, but
> the shape is identical: a **capacity threshold that converts a linear
> resource into a cliff**. And the fix is the same one you already reach
> for — shrink the objects, do not buy a bigger heap.

### 1.1 The four terabytes, spelled out

The number that motivates everything below:

```
  ONE BILLION VECTORS, d = 1024, float32

  per vector      = 1024 × 4 B            =   4,096 B
  corpus          = 10⁹ × 4,096 B         =   4.096 TB
  + HNSW M = 32   = 10⁹ × ~256 B          =   0.256 TB
  ───────────────────────────────────────────────────
  resident total                          ≈   4.35 TB
```

**Read it as:** storing a billion 1024-dimensional embeddings at full
precision, with a graph index on top, needs four and a third terabytes of
RAM — more than any single mainstream server socket addresses without
moving to a special high-memory instance family.

- `10⁹` — one billion vectors; a large-but-real corpus in 2026 (product
  catalogues, web-scale chunk stores, image libraries).
- the `~256 B` graph overhead is `M·2` neighbour ids at layer 0, 4 bytes
  each, from doc 12 §8.2.

By the end of this document that same corpus, at recall@10 ≈ 0.95, will fit
in **under 40 GB** — a 100× reduction — and you will be able to derive
every byte of it rather than trusting a vendor table.

---

## 2. The idea in one picture: two knobs, multiplied

```
                    cost_per_score  (bytes touched)
       4096 B      1024 B      128 B       64 B      32 B
        fp32        int8     PQ/binary    IVF-PQ   1-bit
   ┌──────────┬──────────┬──────────┬──────────┬──────────┐
100%│  FLAT    │  SQ8     │  PQ      │          │          │  ▲
   │  exact   │  flat    │  flat    │          │          │  │
   │  4.1 TB  │  1.0 TB  │  128 GB  │          │          │  │
   ├──────────┼──────────┼──────────┼──────────┼──────────┤  │
 10%│          │ IVF-SQ8  │          │          │          │ cands
   │          │  np=32   │          │          │          │ scored
   ├──────────┼──────────┼──────────┼──────────┼──────────┤  │
  1%│  HNSW    │ HNSW-SQ8 │ IVF-PQ   │  IVF-PQ  │  BQ +    │  │
   │  fp32    │  ← 2026  │  np=16   │  np=8    │  rescore │  │
   │  4.4 TB  │  1.1 TB  │  73 GB   │  41 GB   │  36 GB   │  │
   ├──────────┼──────────┼──────────┼──────────┼──────────┤  │
0.1%│          │ DiskANN  │ DiskANN  │  Disk    │ DiskBBQ  │  ▼
   │          │  + SSD   │ PQ-in-RAM│  BBQ     │  ← 2026  │
   └──────────┴──────────┴──────────┴──────────┴──────────┘
        ← doc 13 moved you DOWN this axis
        ← doc 14 moves you LEFT along this one
   (memory figures are for 10⁹ vectors at d = 1024)
```

Doc 13 was a tour of the vertical axis: how do I look at 1% of the corpus
instead of 100%? This document is the horizontal axis: **given that I am
going to look at some candidates, how few bytes can each one be?** The two
compose multiplicatively, which is the entire reason IVF-PQ exists as a
named thing rather than as two separate ideas.

| Axis | Mechanism | Costs you | Doc |
|---|---|---|---|
| candidates | partition / graph | build time, updates | 13 |
| bytes/cand | quantization | precision, a rerank | **14** |
| dimensions | MRL, PCA | tail semantics | **14 §11** |
| corpus | filters, tenancy | nothing — do it | 12 §8.3 |

The rest of the document walks left across that grid, one column at a time,
and every column ends with the same question: **how much recall did that
cost, and how cheaply can I buy it back?**

---

## 3. IVF: the inverted file, and what it does and does not buy

### 3.1 The construction

An **inverted file index** (IVF) borrows its name and its shape from the
lexical inverted index you will meet in doc
[15](15-Inverted-Indexes-and-Top-k.md): a dictionary of terms, each
pointing at a posting list of documents. Swap "term" for "region of vector
space" and you have IVF.

```
  BUILD (offline)
  ═══════════════════════════════════════════════════
  1. sample n_train vectors from the corpus
  2. run k-means with nlist centroids  →  c_1 … c_nlist
  3. for every vector x in the corpus:
        assign x to argmin_i ‖x − c_i‖
  4. store nlist posting lists of vector ids

  QUERY (online)
  ═══════════════════════════════════════════════════
  1. score q against all nlist centroids     (cheap)
  2. take the nprobe closest centroids
  3. scan ONLY those nprobe posting lists
  4. keep the global top-k
```

The centroids induce a **Voronoi tessellation**: cell `i` is the set of
points closer to `c_i` than to any other centroid. Every cell boundary is a
hyperplane (the perpendicular bisector between two centroids), so the cells
are convex polytopes.

```
   VORONOI CELLS AND THE QUERY THAT STRADDLES ONE
   ══════════════════════════════════════════════
        ·   ·        │        ·    ·
      ·   c₁  ·      │    ·  c₂   ·
        · ·  ·   ·   │  ·    ·  ·
   ─────────────────┬┴┬─────────────────
        ·    ·      │q│   ●←true NN
      ·   c₃   ·    └┬┘ ·  c₄    ·
        ·  ·   ·     │      ·   ·
                     │
   q lands in cell c₃. Its true nearest neighbour
   sits in c₄, three millimetres past the wall.
   nprobe = 1  →  you miss it.
   nprobe = 2  →  you find it.
```

That picture is the whole of IVF's error model. **The only way IVF is
wrong is when a true neighbour lives in a cell you did not probe**, and
that happens overwhelmingly near cell boundaries. There is no other failure
mode; the scan inside a probed list is exact.

> **Java dev note.** IVF is a `HashMap<Integer, List<VectorId>>` where the
> hash function is `argmin` over centroid distances rather than a bit mix,
> and where you deliberately read several buckets because the hash is
> *approximately* locality-preserving instead of uniformly scattering. If
> you have ever built a `ConcurrentHashMap` keyed by shard-id and then had
> to read neighbouring shards because a range straddled a boundary, you
> have written `nprobe = 2` by hand.

### 3.2 nprobe is the recall knob, and it is the only one

Once the index is built, one integer controls everything at query time:

```
   scanned ≈ N × (nprobe / nlist) × IF

   query_cost ≈ nlist × d          (centroid scan)
              + scanned × cost_per_score
```

**Read it as:** you touch roughly the fraction `nprobe / nlist` of the
corpus, inflated by an imbalance factor, and you always pay a fixed toll of
`nlist` centroid distances first.

- `nlist` — number of k-means cells built offline. Fixed at build time.
- `nprobe` — number of cells visited per query. **Changeable per query.**
- `IF` — the *imbalance factor* (§3.4); `1.0` for perfectly equal cells,
  larger when k-means produces a few enormous cells.
- `N` — corpus size.

Two properties make `nprobe` unusually pleasant to operate:

1. **It is monotone.** Recall is non-decreasing in `nprobe`, because the
   candidate set is a superset. There is no tuning cliff, no local optimum,
   no interaction with build parameters. Compare `ef_search` in HNSW, which
   is also monotone but interacts with `M` and with graph-construction
   randomness.
2. **It is per-query.** You can set `nprobe = 8` for the interactive path
   and `nprobe = 64` for the offline evaluation job **against the same
   index**, which means a single build serves both a latency SLO and a
   quality benchmark. Graph indexes give you this too, but IVF gives you a
   knob whose meaning ("I looked at 1.5% of the corpus") is directly
   interpretable in bytes.

> **Key idea.** `nprobe` converts recall into a **linear, predictable read
> amplification**. That linearity is why IVF is the index of choice
> whenever the storage medium punishes unpredictable access: object
> storage, NVMe, or a cold page cache. A graph traversal issues `log`-many
> *dependent random* reads; an IVF probe issues `nprobe` *independent
> sequential* reads that you can prefetch, batch and parallelise.

### 3.3 Choosing nlist: the √N rule, derived

Where does the folklore `nlist ≈ √N` come from? Minimise total query work
at a fixed `nprobe`. You pay a coarse scan proportional to `nlist`, and a
fine scan proportional to the fraction of the corpus in `nprobe` cells:

```
   work(nlist) = nlist · d  +  (nprobe / nlist) · N · d

   d work / d nlist = d − nprobe·N·d / nlist²  =  0
   ⇒  nlist  =  √( nprobe · N )
```

**Read it as:** the coarse scan grows with `nlist` and the fine scan shrinks
with it; setting the derivative to zero balances the two, and the optimum
is the geometric mean of the corpus size and the probe count.

- `d work / d nlist` — the derivative of total work with respect to the
  number of cells; a straightforward calculus optimum of `a·x + b/x`.

At `nprobe = 1` this is exactly `√N`. At `nprobe = 16` and `N = 10⁹` it is
`√(16 × 10⁹) = 126,491`, which is why real billion-scale IVF builds use
`nlist` between `2^16` and `2^20` rather than `√10⁹ ≈ 31,623`.

| N | √N | FAISS practice | pgvector `lists` |
|---|---|---|---|
| 10⁶ | 1,000 | 4,096 (`IVF4096`) | `rows/1000` = 1,000 |
| 10⁷ | 3,162 | 16,384 | `√rows` = 3,162 |
| 10⁸ | 10,000 | 65,536 | `√rows` = 10,000 |
| 10⁹ | 31,623 | 262,144 – 1,048,576 | n/a |

*(pgvector's own guidance, as of version 0.8.x: `rows/1000` up to one
million rows, `√rows` above it, and `probes ≈ √lists` as a starting point.
FAISS's `index_factory` convention writes these as `IVF4096,Flat`.)*

**The build cost you must budget for.** k-means on `nlist` centroids over
`n_train` samples costs `O(iters · n_train · nlist · d)`. FAISS's default
is 25 iterations and a training-set size of `39 × nlist` points (it warns
below that). At `nlist = 262,144`, that is 10.2 M training vectors and,
at `d = 1024`, about `25 × 10.2e6 × 262144 × 1024` multiply-adds — that is
`6.9 × 10¹⁶` flops, or several GPU-hours. This is the real reason
billion-scale IVF builds use **hierarchical or sampled k-means**
(`IVF262144_HNSW32` in FAISS index-factory notation puts an HNSW index over
the centroids so the coarse assignment itself is approximate).

### 3.4 Clustering quality is a first-class operational concern

k-means on real embeddings does **not** produce equal-sized cells, and the
imbalance costs you directly, twice: once in latency variance (a query that
probes a fat cell scans more) and once in recall (a fat cell means a coarse
region where the centroid is a poor summary).

```
   imbalance factor
                    Σ_i  n_i²  ·  nlist
            IF  =  ─────────────────────
                        ( Σ_i n_i )²
```

**Read it as:** the expected size of the cell that a *randomly chosen
vector* lands in, divided by the average cell size. `IF = 1` means every
cell is the same size; `IF = 2` means the average query scans twice as much
as the naive `N·nprobe/nlist` estimate predicts.

- `n_i` — number of vectors assigned to cell `i`.
- `Σ_i n_i = N`. This is FAISS's `imbalance_factor()`, and it is the number
  to log after every index build.

Three things wreck clustering quality in production, and all three are
things you can detect:

| Symptom | Cause | Fix |
|---|---|---|
| `IF > 2.0` | duplicate/near-dup vectors | dedup before training |
| many empty cells | `nlist` too large for `N` | `nlist ≤ N/39` |
| recall drifts down | corpus distribution moved | retrain centroids |

The third one is the one that bites in month nine. IVF centroids are
**trained once on a sample** and then frozen. If your corpus is a document
store and your product launches in a new language, the new vectors all pile
into whichever three cells happen to be nearest, `IF` climbs, those cells
become scan-heavy, and recall for the new content is poor because a single
centroid now summarises a region it was never fit to. Graph indexes do not
have this failure mode — they adapt structurally as you insert. **This is
the single biggest operational difference between IVF and HNSW, and it is
almost never in the comparison tables.**

> **Java dev note.** This is consistent-hashing ring imbalance, exactly.
> When you added a new tenant whose keys all hashed into one virtual-node
> range and that shard's p99 tripled, you fixed it by adding virtual nodes
> or rebalancing. `nlist` is the number of virtual nodes; the imbalance
> factor is the max-load-over-mean ratio you already graph; and "retrain
> the centroids" is "rebalance the ring". Doc
> [08](../Part-2-Randomised-and-Approximation/08-Randomized-Algorithms.md)
> did the balls-in-bins maths for that.

### 3.5 The boundary problem, and SOAR

Because IVF's only error is the boundary miss, the natural fix is to store
a vector in **more than one cell**. Naively assigning each vector to its
two nearest centroids doubles the index size and helps less than you would
hope, because the second-nearest centroid is usually pointing in nearly the
same direction as the first — the two copies are redundant.

Google's **SOAR** (Spilling with Orthogonality-Amplified Residuals, in
ScaNN) fixes exactly that redundancy. When choosing a vector's *secondary*
cell, it penalises centroids whose residual is parallel to the primary
residual, preferring one that covers the directions the primary assignment
covers badly:

```
   primary:    c* = argmin_i ‖x − c_i‖
   residual:   r  = x − c*
   secondary:  c° = argmin_i  ‖x − c_i‖²
                     + λ · ( (x − c_i) · r̂ )²
                     where r̂ = r / ‖r‖
```

**Read it as:** pick the backup cell that is close to `x` *and* whose own
error points in a different direction from the primary cell's error, so the
two assignments fail on different queries rather than on the same ones.

- `λ` (lambda) — the spilling penalty weight; larger values push harder
  toward orthogonality. ScaNN's published default is around `1.5`.
- `r̂` — the unit vector along the primary residual.
- `c°` — the secondary centroid the vector is *also* stored under.

The result is a genuinely better recall-per-byte curve than either plain
IVF or naive duplication, at the cost of roughly 2× the posting-list
entries (the vector *codes* are duplicated, not the full vectors). This is
the mechanism behind Vertex AI Vector Search's index quality, and it is a
good example of the general principle: **when your error is concentrated at
a boundary, spend your redundancy budget specifically on the boundary.**

### 3.6 The thing to internalise: IVF saves no memory at all

Read the build procedure again. Nothing in it makes a vector smaller. An
`IVF4096,Flat` index over 10⁹ × 1024 float32 vectors stores **4.096 TB of
vectors**, plus 4 GB of ids, plus 16 MB of centroids. IVF made the *scan*
100× cheaper and the *footprint* 0.1% larger.

```
   WHAT EACH LEVER ACTUALLY MOVES
   ══════════════════════════════════════════════
                       scan      RAM      recall
   IVF (nprobe)        ↓↓↓        ─        ↓
   HNSW (ef)           ↓↓↓        ↑↑       ↓
   PQ / SQ / BQ        ↓↓         ↓↓↓      ↓↓
   rerank pass         ↑          ─        ↑↑↑
   ══════════════════════════════════════════════
   Only row three moves the column that decides
   which machine you can afford.
```

That is why this document does not stop at IVF. IVF is the **container**;
quantization is the **payload**; and the reason `IVF-PQ` is one word in
every vector database's index list is that the container is what makes the
payload's error tolerable — as §7 shows, you quantise the *residual* from
the cell centroid, not the vector, and the residual is a much smaller,
much better-conditioned thing to compress.

---

## 4. Quantization, stated properly before we specialise it

### 4.1 The object

A **vector quantizer** is a function that replaces a vector with the index
of the nearest entry in a finite codebook.

```
   q : ℝ^d → C ,   C = { c_1 , … , c_K } ⊂ ℝ^d

   q(x) = c_{i(x)} ,   i(x) = argmin_i ‖x − c_i‖

   rate       R  =  log₂ K     bits per vector
   distortion ξ  =  E[ ‖x − q(x)‖² ]
```

**Read it as:** a quantizer stores an integer instead of a vector; the
integer costs `log₂ K` bits, and the price you pay is the mean squared
distance from each vector to the codeword that replaced it.

- `C` — the **codebook**, `K` vectors in `ℝ^d` learned from data.
- `i(x)` — the **code**: the only thing actually stored per vector.
- `ξ` (xi) — the **distortion**, mean squared reconstruction error. This is
  the quantity every variant in §8 is trying to reduce at fixed rate.
- `K` — codebook size; `R = log₂ K` is the *rate* in bits.

Lloyd's two optimality conditions — assign each point to its nearest
centroid, then set each centroid to the mean of its assigned points — are
exactly k-means. So "train a quantizer" means "run k-means", and everything
you know about k-means (sensitivity to initialisation, empty clusters, the
need for enough training data) transfers directly.

### 4.2 Why you cannot just use a bigger k-means

You want 64 bits per vector, because 8 bytes per vector is what makes a
billion vectors fit in 8 GB. Set `K = 2^64`:

```
   codebook memory  = 2^64 × 1024 × 4 B  =  7.6 × 10²² B
   training data     ≥ 39 × 2^64 vectors
   encode cost/vec   = 2^64 × 1024 flops
```

**Read it as:** a flat quantizer at a useful rate is impossible by roughly
twenty orders of magnitude in every dimension — storage, data, and time.

The rate you can actually reach with a flat codebook is about 16–20 bits
(`K = 65,536` centroids is a large but routine k-means). Anything beyond
that needs **structure in the codebook** — a way to express `2^64`
codewords without storing `2^64` vectors. There are exactly three families,
and every named method in this document is one of them:

| Family | Codeword is | `K_eff` | Example |
|---|---|---|---|
| **Product** | concat of `m` parts | `(K*)^m` | PQ, OPQ |
| **Residual** | sum of `M` stages | `(K*)^M` | RQ, RVQ, QINCo |
| **Additive** | sum, no partition | `(K*)^M` | AQ, LSQ |

```
   PRODUCT               RESIDUAL              ADDITIVE
   ───────               ────────              ────────
   x = [ a | b | c ]     x ≈ c₁                x ≈ c₁+c₂+c₃
       ↓   ↓   ↓             + (x−c₁ → c₂)     all codebooks
     cbA cbB cbC             + (r₂   → c₃)     span full ℝ^d
   disjoint dims         same dims, shrinking  no structure
   parallel encode       sequential encode     NP-hard encode
   fast                  medium                slow, accurate
```

Product quantization won the ecosystem because its encode step is `m`
independent tiny k-means assignments — embarrassingly parallel, trivially
SIMD-able, and its distance computation collapses into a table lookup. The
other two are more accurate per bit and are covered in §8.

> **Java dev note.** The product decomposition is the same trick as a
> composite database key: instead of one index over `(tenant, region,
> bucket)` with `|T|·|R|·|B|` distinct entries, you keep three small
> dictionaries and store three small integers. The Cartesian product is
> implicit and free; you only ever materialise the factors. Protobuf field
> numbering, Avro schema resolution and columnar dictionary encoding
> (Parquet's `RLE_DICTIONARY`) all rest on the same observation.

---

## 5. Product quantization, derived

### 5.1 The split

Take `x ∈ ℝ^d` and cut it into `m` contiguous subvectors of dimension
`d* = d / m`:

```
   x  =  [ u₁ | u₂ | … | u_m ] ,   u_j ∈ ℝ^(d*)

   each subspace j gets its own codebook
      C_j = { c_{j,1} , … , c_{j,K*} } ⊂ ℝ^(d*)

   code(x) = ( i₁(u₁) , i₂(u₂) , … , i_m(u_m) )
   stored in  m · log₂(K*)  bits
```

**Read it as:** slice the vector into `m` pieces, run a separate small
k-means on each slice, and store one small integer per slice.

- `m` — number of subspaces (FAISS calls it `M`; must divide `d`).
- `d*` — subspace dimension, `d/m`.
- `K*` — per-subspace codebook size, almost always `256` so a code is one
  byte; FAISS calls the bit count `nbits`.

The implied global codebook has `K_eff = (K*)^m` entries. At `m = 64` and
`K* = 256` that is `256^64 = 2^512` codewords, expressed by storing
`64 × 256 = 16,384` little 16-dimensional centroids.

```
   codebook memory =  m · K* · d* · 4 B
                   =  K* · d · 4 B        ← m cancels!
```

**Read it as:** the total codebook size depends only on `K*` and `d`, not
on how many subspaces you chose — splitting more finely costs nothing in
codebook memory, only in accuracy.

- At `K* = 256`, `d = 1024`: `256 × 1024 × 4 B = 1 MiB`. A megabyte of
  codebook serves an entire billion-vector index. This is why PQ codebooks
  are never the memory problem and never worth compressing.

### 5.2 The compression ratio, computed for a real configuration

```
   CONFIGURATION:  d = 1024 float32, m = 64, K* = 256

   original    = 1024 × 4 B                  = 4096 B
   code        = 64 × 8 bits                 =   64 B
   ratio       = 4096 / 64                   =   64 ×
   codebook    = 256 × 1024 × 4 B            = 1 MiB (once)

   at N = 10⁹:
     float32   = 4.096 TB
     PQ codes  =    64 GB
     saved     = 4.032 TB   (98.4%)
```

**Read it as:** sixty-four bytes per vector, a fixed megabyte of codebook,
and a billion vectors that now fit in a single large-memory instance
instead of a rack.

The knob is `m`. Bytes per vector is `m` (at `K* = 256`), so `m` *is* your
memory budget in bytes, and every table below is really a table of "recall
at `m` bytes".

### 5.3 Symmetric versus asymmetric distance — the important derivation

You have a full-precision query `q` and a database vector stored only as a
code. There are two ways to estimate `‖q − x‖²`, and the difference between
them is one of the load-bearing results in this field.

```
   SDC (symmetric)     quantise q too, compare codewords
        d̂_S(q,x)² = ‖ q(q) − q(x) ‖²
        → K* × K* table per subspace, precomputed once

   ADC (asymmetric)    keep q exact, compare to codeword
        d̂_A(q,x)² = ‖ q − q(x) ‖²
        → m × K* table per QUERY
```

**Read it as:** symmetric distance rounds both sides before comparing;
asymmetric distance rounds only the stored side, which is the only side you
were forced to round.

Now the error analysis. Write the quantization error `e = x − q(x)`.

```
   ‖q − x‖²  =  ‖ (q − q(x)) − e ‖²

             =  ‖q − q(x)‖²  −  2·(q − q(x))·e  +  ‖e‖²
```

Take expectations over the vectors in a cell. Because `q(x)` is the
**centroid** of its cell, `E[e] = 0` within the cell, and `e` is
approximately uncorrelated with the query-to-centroid offset. The cross
term vanishes and:

```
   E[ ‖q − x‖² ]  ≈  d̂_A(q,x)²  +  ξ

   ⇒  ADC underestimates the true squared distance by
      approximately the constant  ξ  =  E‖e‖² ,
      the same constant for every database vector.
```

**Read it as:** ADC is a *biased* estimator, but the bias is a constant
offset shared by every candidate — and a constant added to every score
**cannot change a ranking**. That is why an estimator with visible absolute
error still produces near-perfect top-`k` ordering.

- `ξ` — the distortion from §4.1. For SIFT1M at `m = 16` it is a
  substantial fraction of the typical squared distance, and recall is still
  high, precisely because of this cancellation.

For SDC the same expansion runs twice, once for each side:

```
   E[ ‖q − x‖² ]  ≈  d̂_S(q,x)²  +  ξ_q  +  ξ_x
```

**Read it as:** symmetric distance carries *two* error terms and, more
importantly, `ξ_q` is not constant across candidates in the way that
matters — quantising the query throws away the query's position inside its
own cell, so all queries landing in the same cell get identical rankings.

That last sentence is the operational consequence: **SDC gives every query
in a cell the same answer.** ADC keeps the query's exact position and
therefore resolves queries that SDC collapses. The measured gap in §6.2 is
consistent with the original paper's finding, and it is why every
production implementation uses ADC. SDC survives only where the query is
itself a stored vector (deduplication, all-pairs joins), because then the
`K*×K*` table is precomputed once and the per-query LUT build disappears.

### 5.4 The lookup-table algorithm

```
   PER QUERY (once):
     for j in 0..m-1:
       for c in 0..K*-1:
         LUT[j][c] = ‖ q[j·d* : (j+1)·d*] − C_j[c] ‖²
     cost:  m · K* · d*  =  K* · d  flops   (1024×256 = 262k)

   PER CANDIDATE:
     dist = 0
     for j in 0..m-1:
       dist += LUT[j][ code[i][j] ]
     cost:  m table lookups + m adds        (m = 64)
```

**Read it as:** pay a fixed quarter-million flops once per query to build
the table, then answer each candidate with `m` byte-indexed loads and `m`
additions instead of `d` multiply-adds.

The arithmetic that matters:

| | fp32 scan | PQ ADC, m=64 |
|---|---|---|
| bytes read / cand | 4,096 | 64 |
| ops / cand | 1,024 FMA | 64 load + 64 add |
| LUT build | — | 262k flops once |
| break-even | — | ~4,000 candidates |

The break-even row is worth internalising: the LUT costs the same as about
64 full-precision distance computations, so **PQ is a loss below a few
hundred candidates and a huge win above a few thousand**. This is exactly
why PQ appears inside IVF (which scans thousands of candidates per probe)
and inside DiskANN's in-memory candidate filter, and why it does *not*
appear in the final rerank stage of anything.

### 5.5 FastScan: why 4-bit PQ is faster than 8-bit PQ

With `K* = 256` the LUT for one subspace is 256 floats — 1 KiB — so `m`
tables are `m` KiB and live in L1/L2. The gather is a real memory access.

With `K* = 16` (`nbits = 4`) the LUT for one subspace is **16 bytes**,
which is exactly one 128-bit SIMD register. `VPSHUFB` on x86 and `TBL` on
ARM NEON perform sixteen parallel byte-lookups in a single instruction.

```
   PQ8 (K*=256)          PQ4 FastScan (K*=16)
   ────────────          ────────────────────
   LUT in L1 cache       LUT in a register
   1 gather/subspace     16 lookups/instruction
   float accumulate      uint8 accumulate, saturating
   ~m loads per cand     ~m/16 instructions per
                          16 candidates
   codes stored          codes stored INTERLEAVED
   row-major              in blocks of 32 vectors
```

The block-interleaved layout is the part people miss: FastScan stores the
`j`-th code byte of 32 consecutive vectors contiguously, so one SIMD load
brings in one subspace's codes for 32 candidates at once. FAISS exposes
this as `IVF…,PQ<m>x4fs` (and `PQ<m>x4fsr` for the reranked variant); it is
typically **5–8× faster than `PQ<m>x8`** on the same hardware, at a lower
recall per byte that you buy back by using more subspaces or by reranking.

*(As of September 2026, FAISS 1.15.0 — released 31 July 2026 — continues to
extend this machinery, including RaBitQ FastScan query-setup optimisations
reported at roughly +80% QPS in the changelog. The FastScan kernel is the
single most optimised code path in the library.)*

> **Java dev note.** The uint8 saturating accumulate in FastScan is the
> same trick as `Math.addExact` avoidance in hot loops: you accept a
> narrower type with defined overflow behaviour because the wide type costs
> you the vector width. If you want to write this on the JVM, the Vector
> API (`jdk.incubator.vector`, JEP 529 in JDK 26, March 2026) exposes
> `ByteVector.rearrange` — the direct analogue of `VPSHUFB` — and Lucene's
> quantised vector scorers are built on precisely that.

---

## 6. A worked micro-example you can check by hand

Eight database vectors in `ℝ^8`, `m = 2` subspaces of `d* = 4`, and
`K* = 4` centroids per subspace (so a code is `2 × 2 = 4 bits`). Every
number below was computed, not invented.

### 6.1 The corpus and the two codebooks

```
   id   u₁ (dims 0-3)        u₂ (dims 4-7)
   ──   ─────────────────    ─────────────────
   v0   0.9 0.1 0.2 0.8      0.1 0.9 0.7 0.2
   v1   0.8 0.2 0.1 0.9      0.2 0.8 0.6 0.3
   v2   1.0 0.0 0.3 0.7      0.0 1.0 0.8 0.1
   v3   0.1 0.9 0.8 0.2      0.9 0.1 0.2 0.8
   v4   0.2 0.8 0.9 0.1      0.8 0.2 0.3 0.7
   v5   0.0 1.0 0.7 0.3      1.0 0.0 0.1 0.9
   v6   0.5 0.5 0.5 0.5      0.5 0.5 0.5 0.5
   v7   0.6 0.4 0.4 0.6      0.4 0.6 0.6 0.4

   k-means (K*=4) on each half gives:

   C₁                        C₂
   0: 0.00 1.00 0.70 0.30    0: 0.00 1.00 0.80 0.10
   1: 0.15 0.85 0.85 0.15    1: 0.90 0.10 0.20 0.80
   2: 0.55 0.45 0.45 0.55    2: 0.15 0.85 0.65 0.25
   3: 0.90 0.10 0.20 0.80    3: 0.45 0.55 0.55 0.45

   codes:  v0=(3,2)  v1=(3,2)  v2=(3,0)  v3=(1,1)
           v4=(1,1)  v5=(0,1)  v6=(2,3)  v7=(2,3)
```

Note immediately: **v0 and v1 share a code, and so do v3/v4 and v6/v7.**
Three pairs of distinct vectors are now literally indistinguishable to the
index. That is not a bug, it is the compression: `K_eff = 4² = 16` possible
codes for 8 vectors, so collisions are expected. Hold that thought until
§12, because collisions are the exact reason a rerank stage exists.

### 6.2 One query, both estimators

```
   q = [ 0.82 0.18 0.28 0.72 | 0.12 0.92 0.62 0.28 ]

   LUT₁[c] = ‖q₁ − C₁[c]‖²  = [1.698, 1.548, 0.204, 0.026]
   LUT₂[c] = ‖q₂ − C₂[c]‖²  = [0.086, 1.728, 0.008, 0.280]

   id  code   ADC = LUT₁+LUT₂   exact ‖q−x‖²    error
   ──  ─────  ───────────────   ───────────    ───────
   v0  (3,2)      0.0332           0.0392      −0.0060
   v1  (3,2)      0.0332           0.0872      −0.0540
   v2  (3,0)      0.1112           0.1512      −0.0400
   v3  (1,1)      3.2752           3.3052      −0.0300
   v4  (1,1)      3.2752           2.7972      +0.4780
   v5  (0,1)      3.4252           3.9732      −0.5480
   v6  (2,3)      0.4832           0.6852      −0.2020
   v7  (2,3)      0.4832           0.3212      +0.1620

   exact ranking : v0 v1 v2 v7 v6 v4 v3 v5
   ADC   ranking : v0 v1 v2 v6 v7 v3 v4 v5
                              ^^^^^     ^^^^^
                              tied      tied
```

Two things to take from that table, and they are the two things that
generalise to a billion vectors:

**1. The top-3 is exactly right.** ADC's absolute errors reach `0.55` on a
scale where distances run to `4.0` — a 14% error — and the ranking that
matters is still perfect. Absolute distance accuracy is not the metric;
*order preservation among the near neighbours* is.

**2. The bias is exactly the distortion.** Compute it:

```
   ξ  = mean ‖x − q(x)‖²  over the 8 vectors  =  0.0300
   mean( ADC − exact )                        = −0.0300
```

**Read it as:** the derivation in §5.3 is not asymptotic hand-waving — on
eight vectors, by hand, the average ADC error equals minus the distortion
to four decimal places, because the cross term really does cancel.

For comparison, the symmetric estimator on the same query quantises `q` to
`(3, 2)` and produces `[0, 0, 0.09, 3.60, 3.60, 3.75, 0.60, 0.60]`:

```
   mean |ADC − exact|  =  0.190
   mean |SDC − exact|  =  0.234     ← 23% worse
```

and, worse, SDC assigns v0 and v1 a distance of **exactly zero** — the
query has been snapped onto the same codeword, so all information about
where `q` sits inside its cell is gone.

### 6.3 The honest accounting, at this toy scale

```
   raw vectors   8 × 8 × 4 B                 = 256 B
   PQ codes      8 × 4 bits                  =   4 B
   codebooks     2 × 4 × 4 × 4 B             = 128 B
   ───────────────────────────────────────────────────
   PQ total                                  = 132 B   (1.9×)
```

At eight vectors the codebook dominates and PQ is barely a win. At a
million vectors the codes are 500 KB and the codebook is still 128 bytes.
**The codebook is a fixed cost; the compression ratio approaches `4d/m`
asymptotically and gets there fast.** Any benchmark that reports PQ
compression on a small corpus without counting the codebook is reporting a
number you cannot reproduce.

---

## 7. IVF-PQ: the two axes multiplied

### 7.1 Why you quantise the residual, not the vector

Here is the idea that makes IVF-PQ better than the sum of its parts. Once a
vector is assigned to cell `c_i`, you already know `c_i` — it is implied by
the posting list the code sits in, and costs zero extra bits. So do not
spend your 64 bytes encoding `x`; spend them encoding what the cell does
*not* already tell you:

```
   plain PQ      code ← PQ( x )
   IVF-PQ        code ← PQ( x − c_i )      ← the residual
   reconstruct   x̂ = c_i + PQ⁻¹(code)
```

**Read it as:** the coarse quantizer supplies the vector's approximate
location for free, and the product quantizer only has to describe the small
offset from that location.

- `c_i` — the IVF centroid for the cell holding `x`; recoverable from the
  posting list, so it costs no per-vector storage.
- the residual `r = x − c_i` has much smaller norm and — crucially —
  **much smaller variance** than `x`, so the same 64 bytes resolve it far
  more finely.

```
   VARIANCE BUDGET
   ═══════════════════════════════════════════
   Var(x)  =  Var(between cells) + Var(within)
              ↑                     ↑
              captured by IVF       what PQ
              for free              must encode

   more cells  ⇒  smaller residuals
               ⇒  lower PQ distortion at the same rate
```

This is exactly the residual-quantization idea from §4.2 with `M = 2`
stages, where stage one is a big flat codebook (the IVF centroids) and
stage two is a product quantizer. FAISS calls the combination `IVFPQ` and
sets `by_residual = true` by default.

The distance computation needs one adjustment. With residual coding, the
query must also be expressed relative to the cell:

```
   ‖q − x‖²  ≈  ‖ (q − c_i) − PQ⁻¹(code) ‖²
```

**Read it as:** for each probed cell, subtract that cell's centroid from
the query, then run ordinary ADC against the residual codes.

The cost: you must **rebuild the LUT once per probed cell**, not once per
query. That is `nprobe × K* × d` flops instead of `K* × d`. At
`nprobe = 32`, `K* = 256`, `d = 1024` that is 8.4 M flops per query — real
but small next to scanning 100,000 candidates, and it is the reason IVF-PQ
prefers *fewer, larger* probes than IVF-Flat does.

### 7.2 The full query path

```
   ┌────────────────────────────────────────────────┐
   │ q (fp32, d=1024)                               │
   └───────────────┬────────────────────────────────┘
                   ▼
   ┌────────────────────────────────────────────────┐
   │ 1. coarse scan: ‖q − c_i‖ for all nlist        │
   │    262,144 × 1024 flops  ≈ 0.27 GFLOP          │
   │    (or HNSW over the centroids: ~2,000 flops)  │
   └───────────────┬────────────────────────────────┘
                   ▼ nprobe cell ids
   ┌────────────────────────────────────────────────┐
   │ 2. for each probed cell i:                     │
   │      q_r = q − c_i                             │
   │      build LUT[m][K*] from q_r    (262k flops) │
   │      for each code in list i:                  │
   │         d̂ = Σ_j LUT[j][code[j]]   (m adds)     │
   └───────────────┬────────────────────────────────┘
                   ▼ ~nprobe·(N/nlist) candidates
   ┌────────────────────────────────────────────────┐
   │ 3. keep top-R by d̂        (R = k · oversample) │
   └───────────────┬────────────────────────────────┘
                   ▼ R ids, R ≈ 100–1000
   ┌────────────────────────────────────────────────┐
   │ 4. RERANK: fetch full-precision vectors for    │
   │    those R ids (RAM, SSD or object store) and  │
   │    compute exact distances → final top-k       │
   └────────────────────────────────────────────────┘
```

Stage 4 is optional in the classic formulation and **mandatory in every
2026 production system**. §12 is entirely about sizing it.

### 7.3 The billion-vector memory arithmetic

This is the calculation to have at your fingertips. Corpus: `N = 10⁹`,
`d = 1024`, `float32` source vectors.

```
   IVF-PQ CONFIGURATION
     nlist = 262,144 (2^18)     m = 64      K* = 256
   ═══════════════════════════════════════════════════
   PQ codes        10⁹ × 64 B            =  64.0  GB
   vector ids      10⁹ × 4 B (int32)     =   4.0  GB
   list offsets    262,144 × 8 B         =   0.002 GB
   coarse cents    262,144 × 1024 × 4 B  =   1.07 GB
   PQ codebook     256 × 1024 × 4 B      =   0.001 GB
   ───────────────────────────────────────────────────
   RESIDENT TOTAL                        ≈  69.1  GB
   ═══════════════════════════════════════════════════
   versus float32 flat                   = 4096   GB
   compression                           =   59 ×
```

**Read it as:** a billion 1024-dimensional embeddings, searchable at
roughly 1% scan, in about 69 GB — one `r8g.4xlarge`-class machine instead
of a high-memory rack.

- the `4 B` id assumes `N < 2^32`; use 8 B (`int64`) above that and add
  4 GB. FAISS uses `int64` by default, so budget 73 GB unless you remap.
- the coarse centroids are the second-largest line and are easy to forget.
  At `nlist = 2^20` they alone are 4.3 GB.

Now the same corpus at every rung of the ladder, so you can see where the
money goes:

| representation | bytes/vec | 10⁹ total | typical R@10 |
|---|---|---|---|
| fp32 flat | 4,096 | 4,096 GB | 1.00 |
| fp16 flat | 2,048 | 2,048 GB | ~0.999 |
| int8 SQ | 1,024 | 1,024 GB | 0.97–0.99 |
| PQ m=128 | 128 | 128 GB | 0.85–0.95 ⁽¹⁾ |
| IVF-PQ m=64 | 64 (+9) | 69 GB | 0.80–0.92 ⁽¹⁾ |
| IVF-PQ m=32 | 32 (+9) | 37 GB | 0.65–0.85 ⁽¹⁾ |
| 1-bit + rerank | 128 | 133 GB | 0.95+ ⁽¹⁾ |
| MRL 256 + int8 | 256 | 256 GB | 0.95–0.98 |
| MRL 256 + 1-bit | 32 | 37 GB | 0.90+ ⁽¹⁾ |

⁽¹⁾ **assumes a rerank pass** against full-precision vectors held in RAM,
on SSD or on object storage. Without one, every compressed row is far
worse — §13.3 measures IVF-PQ at 16 bytes plateauing at recall **0.53**
raw and reaching **0.96** with the identical index once a rescore of the
top 100 is added. Quote no PQ recall number without stating its rerank
depth.

The last row is the punchline of the modern stack and §11 derives it:
truncate 1024 dims to 256 with a Matryoshka model, binarise those 256 dims
to 32 bytes, keep the full-precision vectors on cheap storage, and rerank
the top few hundred. **A billion vectors, 37 GB of RAM, recall above 0.90.**

### 7.4 The knobs, and which direction each one moves recall

| knob | ↑ gives | costs | when to move it |
|---|---|---|---|
| `nprobe` | recall | latency ∝ | first, always |
| `m` (bytes) | recall | RAM ∝ | when rerank is off |
| `nlist` | speed | build time | at build only |
| rerank `R` | recall | I/O | cheapest recall |
| `K*` (nbits) | recall | LUT, speed | rarely; 8 or 4 |

The ordering matters. Faced with "recall is 0.82 and I need 0.95", the
first move is **always** `nprobe`, because it costs no rebuild and no RAM.
The second is the rerank depth `R`, for the same reason. Only if both are
exhausted do you rebuild with a larger `m`, and that is a hard decision
because `m` is your entire memory budget.

---

## 8. Making PQ better: the assumption it makes, and how to fix it

### 8.1 The assumption

PQ slices dimensions `0..d*-1` into subspace 1, `d*..2d*-1` into subspace 2,
and so on. Total distortion is the sum of per-subspace distortions:

```
   ξ_total  =  Σ_j  ξ_j     (j = 1 … m)
```

**Read it as:** the error of a product quantizer is just the sum of the
errors of its independent pieces — which is only a *good deal* when those
pieces are equally hard to encode and carry no information about each other.

Two things go wrong on real embeddings:

```
   PROBLEM 1: UNBALANCED VARIANCE
     subspace 1 carries 60% of the variance,
     subspace 8 carries 2%.
     Both get 256 centroids. Subspace 1 is
     starved; subspace 8's codebook is wasted.

   PROBLEM 2: CROSS-SUBSPACE CORRELATION
     if dims 3 and 40 are strongly correlated,
     encoding them in different subspaces spends
     bits twice on the same information.
```

Transformer embeddings have **both**, badly. Their covariance spectrum is
close to a power law — a handful of directions carry most of the energy
(this is exactly why Matryoshka truncation in §11 works at all) — and
adjacent coordinates in the raw basis carry no particular relationship,
because nothing in the training objective made the coordinate axes mean
anything.

### 8.2 OPQ: rotate first

**Optimized Product Quantization** (Ge, He, Ke, Sun, CVPR 2013) inserts a
learned orthogonal matrix before the split:

```
   encode:   code = PQ( R · x )
   decode:   x̂    = Rᵀ · PQ⁻¹(code)

   minimise over R and the codebooks:
       Σ_x ‖ R·x − PQ(R·x) ‖²    subject to  Rᵀ·R = I
```

**Read it as:** find the rotation of the coordinate system in which the
product decomposition is least lossy, then quantise in that rotated basis.

- `R` — a `d × d` orthogonal matrix, learned by alternating between fixing
  `R` and refitting codebooks (Procrustes) and vice versa. Orthogonality
  matters: it preserves Euclidean distances, so the rotation costs no
  accuracy of its own.
- Query cost: one extra `d × d` matrix–vector product per query, about
  1 M flops at `d = 1024`. Negligible; done once, not per candidate.
- Storage cost: `d² × 4 B` = 4 MB at `d = 1024`. Also negligible.

There are two versions, and knowing which one you are using matters:
**OPQ-parametric** assumes Gaussian data and solves in closed form via PCA
plus a *balanced* assignment of eigen-directions to subspaces;
**OPQ-non-parametric** runs the alternating optimisation. FAISS's
`OPQ64_1024,IVF262144,PQ64` factory string runs the non-parametric version
and warm-starts it from the parametric one.

**Measured, on synthetic data with a realistic power-law spectrum**
(`d = 32`, `m = 4`, `K* = 16`, 20,000 points, eigenvalues `∝ i^-1.5`,
total variance 2.254 — computed for this document):

| basis | PQ distortion `ξ` | vs raw |
|---|---|---|
| raw (correlated) axes | 0.761 | — |
| random rotation | 0.812 | +7% worse |
| PCA, no balancing | 0.861 | +13% worse |
| **PCA + balanced perm** | **0.462** | **−39%** |

Read that table carefully, because it contains the counter-intuitive fact
that makes OPQ worth understanding rather than just enabling:

> **Key idea.** A **random** rotation makes PQ *worse*, and PCA alone makes
> it *much* worse. PCA concentrates all the variance into the first few
> dimensions, which land in subspace 1 — so subspace 1 becomes impossible
> and the rest become trivial, and the sum of distortions goes up. The win
> comes only from PCA **plus** a permutation that deals the
> high-variance directions round-robin across subspaces so every subspace
> gets an equal share of the energy. OPQ's rotation is doing decorrelation
> and load balancing at the same time; drop either half and it backfires.

That is also the debugging rule: if you enabled OPQ and recall got worse,
you almost certainly have a PCA-like rotation without the balancing step,
or you trained the rotation on a sample that does not match the corpus.

### 8.3 Residual and additive quantization, and where they are now

Product quantization is not the most accurate way to spend `B` bytes; it is
the fastest. The accurate ones re-enter the picture whenever a rerank stage
means you can afford a slower decoder.

| method | idea | encode | decode |
|---|---|---|---|
| PQ / OPQ | disjoint subspaces | O(K*·d) | table |
| RQ / RVQ | stagewise residuals | greedy/beam | sum |
| AQ / LSQ | free additive terms | NP-hard | sum |
| QINCo2 | RQ + neural codebooks | beam + NN | NN |

**Residual quantization (RQ)** encodes `x` with `c⁽¹⁾`, then encodes the
residual `x − c⁽¹⁾` with a second codebook, and so on. Each stage is a
small k-means; `M` stages of 8 bits give `M` bytes. It beats PQ at equal
rate because later stages adapt to what earlier stages missed — but the
codebooks are stage-dependent, so distance computation cannot collapse into
one flat table.

**QINCo / QINCo2** (Meta AI; QINCo at ICML 2024, QINCo2 at ICLR 2025) is the
current accuracy frontier: a small neural network *generates* each stage's
codebook conditioned on the partial reconstruction so far, so the codebook
for stage 3 differs for every vector rather than being shared. The
published result worth quoting: on BigANN at **8-byte codes**, QINCo2 lifts
billion-scale search accuracy from **under 40% to over 70%**, and reduces
MSE by 34% at 16-byte compression *(as of the ICLR 2025 paper; implemented
in FAISS)*. If your constraint is genuinely "8 bytes per vector", this is
the state of the art and it is worth the decoder complexity.

**Anisotropic quantization (ScaNN)** solves a different problem: if your
metric is **inner product** rather than L2, minimising reconstruction MSE
is the wrong objective. What matters for MIPS is the error component
*parallel* to the query direction, because that is what shifts the score;
the perpendicular component mostly does not. ScaNN's loss weights parallel
error more heavily than perpendicular error, which produces codebooks that
are deliberately worse at reconstruction and better at ranking. This is
doc [12](12-Vector-Search-Foundations.md) §4.4's point — MIPS is not a
metric space — showing up as a *training objective*, and it is why Google's
ScaNN and Vertex AI Vector Search hold their recall at aggressive
compression on inner-product workloads.

```
   WHY PARALLEL ERROR IS THE ONLY ERROR THAT MATTERS
   ═════════════════════════════════════════════════
                       x
                       ●
              e_par   ╱│
             ←────── ╱ │ e_perp
                    x̂  │
        q ─────────────┴──────────→
          q·x̂ − q·x  =  q · (x̂ − x)
                     =  ‖q‖ · e_par        (only!)
   the perpendicular part is invisible to the score
```

**Read it as:** for inner-product scoring, only the piece of the
quantization error that lies along the query direction changes the score,
so a quantizer that is allowed to be sloppy perpendicular to the data
direction can be much sharper along it, for the same number of bits.

---

## 9. Scalar quantization: the boring one that usually wins

### 9.1 The construction

Scalar quantization (SQ) does not learn a codebook at all. It maps each
coordinate independently onto a uniform grid of `2^b` levels:

```
                    ⌊ (x_i − lo_i) · (L − 1) ⌋
      code_i  =  round ─────────────────────────  ,  L = 2^b
                          (hi_i − lo_i)

      x̂_i     =  lo_i  +  code_i · (hi_i − lo_i)/(L − 1)
```

**Read it as:** for each dimension, find the range the data occupies, chop
it into `2^b` equal steps, and store which step each value fell into.

- `lo_i, hi_i` — the calibration bounds for dimension `i`, learned from a
  sample. Storing them costs `2·d` floats **for the whole index**.
- `Δ` (delta) — the resulting step size, `(hi − lo)/(L − 1)`; the width of
  one quantization bucket, and the only thing the error depends on.
- `L` — number of levels; `b = 8` gives 256, `b = 4` gives 16.
- The reconstruction is the step's midpoint; error is bounded by half a
  step.

**The error, derived.** A value uniformly distributed inside one step of
width `Δ` has reconstruction error uniform on `[−Δ/2, +Δ/2]`, whose
variance is the classic result:

```
      Δ  =  (hi − lo) / (L − 1)

      E[ e² ]  =  Δ² / 12
```

**Read it as:** uniform quantization error has variance one-twelfth of the
step size squared — the standard result for a uniform random variable on an
interval of width `Δ`.

- Each extra bit halves `Δ` and therefore divides the error variance by 4:
  **6 dB per bit**, the same rule signal-processing people quote for ADCs.
- Total squared error over the vector is `d · Δ²/12` when all dimensions
  share a range, so the *relative* error shrinks as `√d` grows the signal
  faster than it grows the noise — high dimensions are, for once, an ally.

### 9.2 Calibration is the whole game

`min` and `max` over the training sample is the naive choice and it is
fragile: one outlier coordinate stretches the range for every vector, and
every other value crowds into a handful of levels.

```
   naive min/max            quantile calibration
   ─────────────            ────────────────────
   lo = min over sample     lo = quantile(q)
   hi = max over sample     hi = quantile(1−q)
   one outlier ruins        clip the tails,
   the whole dimension      spend levels on the bulk
   ✗                        ✓ + store the clip
```

Lucene's `Lucene104ScalarQuantizedVectorsFormat` picks the interval by
optimising a **confidence interval** rather than taking extremes, with a
default derived from the dimension (`1 − 1/(d+1)`), and — importantly — it
optimises the interval **per vector** for the multi-bit modes rather than
globally, storing a small per-vector correction. That per-vector
optimisation is exactly why Lucene reported its 2-bit format beating the
older format's 4-bit recall: same bits, better placement of them.

Three calibration scopes, and the trade:

| scope | extra bytes | robustness | used by |
|---|---|---|---|
| global (1 pair) | 8 total | poor | toy code |
| per-dimension | `8·d` total | good | pgvector, FAISS |
| per-vector | 4–8 per vec | best | Lucene, BBQ |

Per-vector calibration costs real bytes — at `b = 8`, `d = 1024`, adding an
8-byte header to a 1024-byte code is +0.8%, which is nothing; at `b = 1`,
`d = 256`, adding 8 bytes to a 32-byte code is **+25%**, which is a lot.
That tension is why binary formats (§10) work hard to encode their
corrections in as few bits as possible.

### 9.3 Why int8 is fast, and why int7 exists

The reason SQ dominates in practice is not the memory — it is that integer
dot products have dedicated silicon.

```
   AVX-512 VNNI     VPDPBUSD:  32 × (u8 × s8) → s32
                    4 int8 MACs per lane per cycle
   ARM NEON/SVE     SDOT / UDOT: 4 × int8 → int32
   ⇒ int8 distance kernels run ~3–4× the fp32 rate
     AND read 4× fewer bytes ⇒ ~4× end-to-end
```

The `int7` mode that keeps appearing in Lucene and OpenSearch exists for a
narrow, very practical reason: with 7-bit values the accumulator provably
cannot overflow `int32` for realistic `d`, so the kernel can skip
saturation handling and use the widest possible SIMD path. The measured
recall difference against int8 is essentially zero, which makes int7 a free
win — a rare thing.

> **Java dev note.** This is the same reasoning as choosing `int` over
> `long` for a loop counter that provably fits, so the JIT can keep it in a
> register and use 32-bit forms. On the JVM, `jdk.incubator.vector`'s
> `ByteVector.mul` widening into `IntVector` gives you the `VPDPBUSD` path
> when the shapes line up; Lucene ships hand-tuned scorers plus a
> Panama-based fallback for exactly this. If you are writing a distance
> kernel in Java and it is not vectorising, check the accumulator width
> first — that is usually what blocks it.

---

## 10. Binary quantization and rescoring: the pragmatic 2026 default

### 10.1 One bit per dimension

```
   b_i  =  1  if  x_i > t_i   else  0

   d = 1024  →  1024 bits  =  128 B     (32× smaller)

   distance:  Hamming(a, b) = popcount(a XOR b)
              8 words of XOR + POPCNT for d = 512
```

**Read it as:** keep only the sign of each coordinate relative to a
threshold, and compare two vectors with bitwise XOR and a population count
— on modern cores, roughly one cycle per 64 dimensions.

- `t_i` — the threshold for dimension `i`. Using `0` is common and wrong
  for embeddings that are not zero-centred; use the **corpus mean** (or the
  IVF cell centroid, which is strictly better).

The speed is absurd. A 1024-dimensional Hamming distance is 16 `XOR` plus
16 `POPCNT` instructions against 1024 fp32 multiply-adds — a ratio of
about 30:1 in instruction count and 32:1 in bytes read, so **hundreds of
millions of comparisons per second per core**.

### 10.2 Why naive binary quantization disappoints, and the fix

Doc [07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
established the result that makes binarisation plausible at all. For random
hyperplane LSH (SimHash), with `r` drawn from a rotationally symmetric
distribution:

```
      P[ sign(u·r) ≠ sign(v·r) ]  =  θ(u, v) / π
```

**Read it as:** the probability that a random hyperplane separates two
vectors is exactly the angle between them divided by `π`, so counting
disagreements over many random hyperplanes estimates the angle.

- `θ` (theta) — the angle between `u` and `v`, in radians.

Naive binary quantization is SimHash **with the coordinate axes used as the
hyperplanes**. And the coordinate axes are not random — they are the basis
your model happened to emit, in which variance is wildly unequal and
correlations are strong. Every bit you take from a low-variance,
highly-correlated coordinate is close to worthless.

> **Key idea.** Apply a **random orthogonal rotation first**. Rotation
> preserves all distances exactly (so nothing is lost), but it makes the
> coordinate axes behave like `d` independent random hyperplanes — which is
> the regime where the SimHash bound actually applies. It costs one matrix
> multiply per vector at index time and one per query.

Be precise about what the rotation buys, though, because it is easy to
oversell. Sign-thresholding is already **scale-invariant per dimension**, so
unequal variance across coordinates does not hurt it; only *correlation*
between coordinates does. On a corpus whose coordinates are already
decorrelated — anything that came out of a PCA or SVD — rotation is close to
a no-op, and §13.4 measures exactly that. Its unconditional value is
different and more important: rotation is what makes the error **bound**
below hold for adversarial data, rather than making the average case
prettier.

### 10.3 RaBitQ: the version with a proof

**RaBitQ** (Gao and Long, SIGMOD 2024, arXiv:2405.12497) turns that
observation into a quantizer with a theoretical error bound rather than a
heuristic. The construction:

```
   1. residual + normalise:  o = (x − c) / ‖x − c‖
   2. random rotation P:     õ = P·o
   3. code:  ō = sign(õ) / √d      (a cube vertex on
                                    the unit sphere)
   4. store per vector:  the d-bit sign pattern,
                         ‖x − c‖,  and  ⟨ō, õ⟩
   5. estimate:   ⟨q̃, õ⟩  ≈  ⟨q̃, ō⟩ / ⟨ō, õ⟩
```

**Read it as:** snap the rotated unit vector to the nearest corner of the
hypercube, remember how badly that snapping distorted it (one scalar), and
divide it back out at query time to get an *unbiased* estimate of the inner
product.

- `õ` (o-tilde) — the rotated, normalised residual.
- `ō` (o-bar) — its 1-bit code, rescaled to unit norm.
- `⟨ō, õ⟩` — the cosine between the vector and its own code; the
  per-vector correction factor, stored in a few bytes.
- `δ` (delta) — the failure probability of the bound; you choose it, and
  the error term grows only as `√log(1/δ)`, so demanding 1-in-10⁶
  confidence instead of 1-in-100 costs a factor of about 1.8.
- The estimator is **unbiased**, and its error concentrates: the deviation
  is `O( √(log(1/δ) / d) )` with probability `1 − δ`. Higher dimension
  makes binary quantization *more* reliable, not less.

Two consequences that matter operationally:

1. **You get an error bar per candidate, not just a score.** Because the
   bound is explicit, an implementation can decide *at query time* whether
   a candidate's estimated distance could possibly beat the current
   `k`-th best, and skip the rescore if not. This is what turns rescoring
   from "always rerank 10× more" into an adaptive cost.
2. **Extended RaBitQ** (SIGMOD 2025) generalises the same construction to
   `B` bits per dimension and attains the asymptotically optimal
   space–accuracy trade-off (matching the Alon–Klartag lower bound). So the
   1/2/3/4-bit ladder is one algorithm with a parameter, not four
   heuristics.

FAISS ships this as `IndexIVFRaBitQ` and `IndexIVFRaBitQFastScan`, with
multi-bit support (`nb_bits` 2–9) added in the 1.13.x line and query-setup
optimisations reported at roughly +80% QPS in **1.15.0 (31 July 2026)**.
Milvus ships `IVF_RABITQ`. Elastic's **BBQ** (Better Binary Quantization) is
the same family, and Elasticsearch **9.2** made `bbq_disk` the default
`dense_vector` index type where licensing allows — a fair marker of how
completely this approach has won *(as of September 2026)*.

### 10.4 Asymmetry, again

The §5.3 lesson repeats exactly: **do not quantise the query**.

```
   symmetric      1-bit query vs 1-bit doc
                  → Hamming, fastest, worst recall

   asymmetric     fp32 (or int4) query vs 1-bit doc
                  → dot product of a float vector with
                    a ±1 pattern: still just adds and
                    subtracts, no multiplies
                  → materially better recall
```

The asymmetric form costs almost nothing extra: multiplying by `±1` is a
sign flip, so the kernel is `d` conditional adds, or — the trick real
implementations use — quantise the *query* to 4 bits and the *document* to
1 bit, so the whole thing becomes integer SIMD. That is precisely what
Elastic's BBQ does, and it is why BBQ's recall is far above what "binary
quantization" implies to anyone who last measured naive Hamming.

### 10.5 The two-stage funnel, and its arithmetic

Binary quantization alone does not reach production recall. Binary
quantization **plus a rescoring pass** does, and the reason is a cost
asymmetry worth stating precisely:

```
   stage 1   scan  N  candidates at 1 bit/dim
   stage 2   rescore  R  candidates at 32 bits/dim

   ratio of stage-2 to stage-1 work
        =  (R × 32) / (N × 1)
        =  32R / N

   at N = 10⁹ and R = 1000:   32,000 / 10⁹
                            =  0.0032 %
```

**Read it as:** reranking a thousand candidates at full precision costs
three thousandths of one percent of what the binary scan cost — the second
stage is free, so the only question is whether the first stage put the
right thousand candidates in front of it.

- `R` — the **oversampling depth**; the number of stage-1 survivors handed
  to the exact scorer. Qdrant, Elasticsearch and Milvus all express this as
  an oversampling multiple of `k` (typically 3× to 10×).

This reframes the entire design problem. You are not asking "is this
quantizer accurate?" You are asking "**does the top-`R` of this quantizer
contain the true top-`k`?**" — a recall-at-`R` question, which is a much
weaker requirement than a ranking-accuracy question, and which improves
very fast in `R`.

---

## 11. Matryoshka embeddings: compressing the axis quantization cannot touch

Every technique so far shrinks the **bytes per dimension**. None of them
shrinks `d`. Matryoshka Representation Learning (MRL — Kusupati et al.,
NeurIPS 2022) attacks that last axis by changing the *training* objective
so that prefixes of the embedding are themselves valid embeddings.

```
   ORDINARY EMBEDDING          MATRYOSHKA EMBEDDING
   ──────────────────          ────────────────────
   [============ 1024 ]        [==== 256 ][== 512 ][ 1024 ]
   truncating destroys it       ↑ each prefix is a
   (dims carry no order)          usable embedding

   loss = L(full)              loss = Σ_k w_k · L(first k dims)
                               k ∈ {64,128,256,512,1024}
```

**Read it as:** train the model on the retrieval loss evaluated at several
nested prefix lengths at once, so gradient descent is forced to put the
most important information in the earliest coordinates.

- `w_k` — per-granularity loss weights; uniform in the original paper.
- The result is an embedding whose coordinates are ordered by importance,
  like PCA components but learned end-to-end for the retrieval task rather
  than for variance.

**Why this matters more than it looks.** Truncation is the only compression
that reduces work *everywhere at once*: fewer bytes stored, fewer bytes
read, fewer multiply-adds per distance, smaller LUTs, smaller graphs.
Quantization reduces bytes but the loop still runs `d` times. Truncating
1024 → 256 is a 4× reduction that then **composes multiplicatively** with a
32× binary quantization for 128× total.

Who ships it *(as of September 2026)*:

| model | native `d` | usable truncations |
|---|---|---|
| `text-embedding-3-large` | 3072 | 256, 1024 |
| `gemini-embedding-001` | 3072 | 768, 1536 |
| Cohere `embed v4` | 1536 | 256, 512, 1024 |
| `voyage-3-large` | 3072 | 256, 512, 1024 |
| Qwen3-Embedding-8B | 4096 | 1024, 2048 |

The canonical demonstration remains OpenAI's: `text-embedding-3-large`
truncated to **256 dimensions** still outscores the older
`text-embedding-ada-002` at its full **1536** on MTEB. Twelve times fewer
bytes and better retrieval, from a training-objective change alone.

### 11.1 The 2026 caveat you should know before you build on it

A 2026 result complicates the story usefully: *To MRL or not to MRL*
(arXiv:2605.16608) finds that for many modern text encoders, **randomly
truncating a non-MRL embedding is competitive with — sometimes better than
— an MRL-trained model**, right up until you cut more than roughly 70–80%
of the dimensions, at which point MRL's advantage becomes decisive.

The explanation is the same spectrum fact from §8.1: transformer embeddings
already have a heavily skewed covariance spectrum, so most coordinates are
near-redundant whether or not you trained for it. MRL's real contribution
is at **heavy** truncation, which is precisely the regime you care about
when you are trying to fit a billion vectors in RAM.

The practical rules that fall out:

```
  ├─ truncating ≤ 50%?  measure first; you may not
  │    need an MRL model at all
  ├─ truncating ≥ 75%?  use a real MRL model; the
  │    gap is large and real
  ├─ ALWAYS re-normalise after truncating — the
  │    prefix is not unit-length even if the full
  │    vector was, and cosine will silently lie
  └─ ALWAYS rerank with the FULL vector if you can
       afford to store it on cold storage
```

That last rule is the whole trick: **truncate for the index, keep full
precision for the rerank.** The truncated dimension only has to be good
enough to get the right candidates into the top-`R`.

---

## 12. The funnel calculus: how to size a rerank stage

### 12.1 The one property that governs everything

```
   final_recall@k  =  P[ true top-k  ⊆  stage-1 top-R ]
```

**Read it as:** if stage 2 scores exactly, the pipeline's recall is
**exactly** stage 1's recall-at-`R` — no better, no worse.

- A rerank stage can only **reorder** what it is given. It cannot recover a
  document the compressed stage never surfaced.
- So the compressed representation's job is not accuracy. Its job is
  **not losing the answer from a set of size `R`**, and `R` is yours to
  choose.

This single identity is why "binary quantization has 70% recall" is a
meaningless statement without an `R`, and why every serious system reports
a curve.

```
   THE CASCADE
   ═══════════════════════════════════════════════
   N = 10⁹  ─── binary, 1 bit/dim ────► R₁ = 10,000
                32 B/vec (MRL-256)      0.003% of N
                                            │
                                  int8 rescore, 256 B
                                            ▼
                                        R₂ = 200
                                            │
                                  fp32 rescore, 4 KB
                                     (from NVMe/S3)
                                            ▼
                                      final top-10

   bytes touched:
     stage 1  10⁹ × 32 B     = 32 GB   (sequential)
     stage 2  10⁴ × 256 B    = 2.6 MB
     stage 3  200 × 4 KB     = 800 KB  (random I/O)
```

Stage 3 is 800 kilobytes of random reads. On NVMe that is roughly 200
random 4 KB reads — about **0.8 ms** at a queue depth that any SSD absorbs.
On S3-class object storage it is 200 GETs unless you co-locate them, which
is why systems that rerank from object storage (turbopuffer, DiskBBQ,
Milvus 2.6's tiered storage) **cluster the full vectors by index cell** so
the rerank set lands in a handful of contiguous ranges.

> **Java dev note.** This is a materialised-view cascade, and you have
> built it: a Redis lookup that narrows to a hundred candidate ids, then a
> single `WHERE id IN (…)` against Postgres for the authoritative rows. You
> would never serve the whole result from Redis, and you would never scan
> Postgres for the whole corpus. Stage 1 is the cache with approximate
> semantics; stage 3 is the system of record. The only new part is that
> stage 1's error is *statistical* rather than *staleness*.

### 12.2 Picking R without guessing

Do not tune `R` by trying values against your end-to-end recall metric.
Measure the stage-1 **recall-at-R curve** once, offline, and read `R` off
it. The procedure:

```
  1. take 1,000 held-out queries
  2. compute exact top-k (brute force, once)
  3. run stage 1 only, keep its top-2000 per query
  4. for R in [k, 2k, 5k, 10k, 20k, 50k, 100k]:
       recall@R = |exact top-k ∩ stage1 top-R| / k
  5. pick the smallest R at (target + 0.02) margin
  6. re-measure monthly: the curve moves when the
     corpus distribution moves
```

The curve is concave and saturating, which is what makes this cheap: the
first few multiples of `k` buy a great deal of recall and the last ones buy
very little. In the measurements in §13 the interesting region is always
`R` between `5k` and `50k`, and beyond that you are paying I/O for nothing.

### 12.3 The cost identity, completed

Doc [12](12-Vector-Search-Foundations.md) §8.1 gave the single-stage cost.
Here is the two-stage version, which is the one you actually operate:

```
   T  =  N · f · c₁      ← stage 1: f = scanned fraction
      +  R · c₂          ← stage 2: rescore compute
      +  R · io          ← stage 2: fetch full vectors
      +  sel(R)          ← top-k selection over R
```

**Read it as:** total query time is the compressed scan, plus the rescore
compute, plus the I/O to fetch what you rescore, plus the selection.

- `f` — fraction of the corpus stage 1 touches (`nprobe/nlist · IF` for
  IVF, or the graph's visited-node ratio).
- `c₁, c₂` — per-candidate cost at each precision; `c₂ / c₁ ≈ 32` for
  fp32-over-binary.
- `io` — per-candidate fetch cost; ~0 if full vectors are in RAM,
  ~4 µs on NVMe, ~5–20 ms *per batch* on object storage.
- `sel(R)` — heap or partial-sort cost, `O(R log k)`; genuinely visible
  when `R` reaches 10⁵ (doc 12 §6.5).

The term that surprises people is `R · io`. If you set `R = 100,000`
because "reranking is free", and your full vectors are on NVMe, you have
just issued a hundred thousand random reads and your p99 is now a storage
metric, not a search metric.

---

## 13. Measured: what all of this actually costs

Everything below was computed for this document, not quoted. Two corpora,
chosen because they fail in different ways:

```
  SIFT1M    1,000,000 × 128 SIFT descriptors, L2,
            official 10k query set + exact ground
            truth; codebooks trained on the shipped
            100k learn set. The canonical PQ dataset.
  NYTimes   290,000 × 256, angular/cosine, from the
            ANN-Benchmarks distribution. Already a
            dimensionality-reduced text representation,
            which matters in §13.5.
  Protocol  first 500 queries, recall@10 against the
            shipped exact ground truth, NumPy, no
            SIMD tricks — the RATIOS are the point,
            not the absolute throughput.
```

### 13.1 IVF alone: recall against the fraction you read

| nlist | nprobe | scanned | recall@10 |
|---|---|---|---|
| 1024 | 1 | 0.11% | 0.360 |
| 1024 | 8 | 0.87% | 0.805 |
| 1024 | 32 | 3.36% | 0.971 |
| 1024 | 64 | 6.54% | 0.995 |
| 4096 | 8 | 0.26% | 0.678 |
| 4096 | 32 | 0.99% | 0.903 |
| 4096 | 64 | 1.93% | 0.962 |

Read the two `nlist` blocks against each other and the design trade appears
immediately: at a **fixed scan budget of about 1%**, `nlist = 1024` with
`nprobe = 8` gives 0.805 while `nlist = 4096` with `nprobe = 32` gives
0.903. Finer cells localise better, so for the same bytes read you get
ten points more recall — and you pay for it in the coarse scan (4096
centroid distances instead of 1024) and in build time (110 s versus 27 s
here, and the gap widens with `N`).

**The imbalance is the part you must log.**

```
   nlist = 1024   mean cell 977   max 4544   IF = 1.19
                  p99 cell 2433
   nlist = 4096   mean cell 244   max 1701   IF = 1.41
                  p99 cell  758   min cell 0  ← empty!
```

The mean is a lie in both cases. At `nlist = 4096` the largest cell holds
**seven times** the mean, and some cells are empty — on real SIFT data,
with a well-behaved k-means, at a completely ordinary `nlist`. A query that
probes the fat cell reads seven times the average. That is your p99, and no
amount of averaging in a dashboard will show it to you. Log the **size of
the largest probed list**, not the mean.

### 13.2 PQ alone on SIFT1M: the rerank curve *is* the product

Exhaustive ADC over all one million codes, no IVF, so this isolates the
quantizer:

| config | bytes | ratio | R@10 raw |
|---|---|---|---|
| PQ m=8 | 8 | 64× | 0.295 |
| PQ m=16 | 16 | 32× | 0.528 |
| PQ m=32 | 32 | 16× | 0.695 |

Those raw numbers look like a failed technique. Now add the rescore stage,
same indexes, no rebuild:

| rescore depth R | m=8 | m=16 | m=32 |
|---|---|---|---|
| 10 (none) | 0.295 | 0.528 | 0.695 |
| 20 | 0.417 | 0.710 | 0.895 |
| 50 | 0.611 | 0.891 | 0.985 |
| 100 | 0.752 | 0.961 | 0.997 |
| 500 | 0.956 | 0.999 | — |

> **Key idea.** At 16 bytes per vector — a **32× compression** — recall@10
> goes from 0.528 to **0.961** by reranking 100 candidates, which costs
> `100 × 512 B = 51 KB` of full-precision reads against a scan that just
> touched 16 MB of codes. A 0.3% cost increase bought 43 points of recall.
> This is the most lopsided trade in the whole of Part 3, and it is why
> §12's funnel is not an optimisation but the default architecture.

The distortion figures behind those rows, for the record: MSE 23,802 at
`m=8`, 10,731 at `m=16`, 4,091 at `m=32`, against a measured mean squared
distance of **40,642** to the true nearest neighbour and **53,382** to the
tenth. So at `m=16` the average reconstruction error is a fifth of the
distance you are trying to resolve, and recall is still 0.96 after a
shallow rescore. The relative
error in the *estimated distance to the true top-10* is 8.9%, 5.4% and
3.1% respectively — and 3.1% distance error yields 0.695 raw ranking
recall, which is the §6.2 lesson at scale: **absolute distance accuracy and
ranking accuracy are different quantities.**

### 13.3 IVF-PQ, and the ceiling you cannot probe your way out of

`nlist = 4096`, residual PQ with `m = 16` (16 bytes per vector), SIFT1M:

| nprobe | scanned | R@10 raw | R@10 + rescore 100 |
|---|---|---|---|
| 8 | 0.26% | 0.458 | 0.675 |
| 16 | 0.51% | 0.499 | 0.804 |
| 32 | 0.99% | 0.519 | 0.889 |
| 64 | 1.93% | 0.528 | 0.941 |
| 128 | 3.73% | 0.532 | 0.965 |

Look at the third column. From `nprobe = 32` to `nprobe = 128` the scan
quadruples and recall moves from 0.519 to 0.532 — **thirteen thousandths of
a point for four times the work.** The partition is no longer the
bottleneck; the codes are. This is §15.5's recall ceiling, measured.

Now look at the fourth column against §13.1's IVF-Flat numbers at the same
`nprobe`:

```
   nprobe   IVF-Flat (512 B/vec)   IVF-PQ 16 B + rescore
   ──────   ────────────────────   ─────────────────────
      8            0.678                   0.675
     16            0.809                   0.804
     32            0.903                   0.889
     64            0.962                   0.941
```

**Read it as:** with a rescore stage, sixteen bytes per vector performs
within one to two points of the uncompressed index at every probe setting —
at **1/32 of the memory**. Without the rescore stage, the same index is
stuck at 0.53. The compressed representation was never the problem; running
it without a second stage was.

### 13.4 Scalar and binary quantization on text vectors (NYTimes-256)

Per-dimension min/max calibration, cosine, `d = 256` so fp32 is 1024 B:

| bits | bytes | R@10 raw | R@10 rescore 100 |
|---|---|---|---|
| 8 | 256 | 0.980 | 0.988 |
| 7 | 224 | 0.973 | 0.991 |
| 4 | 128 | 0.873 | 0.989 |
| 2 | 64 | 0.590 | 0.899 |

Two things to take from this. First, **int8 is nearly free**: 4×
compression for two points of recall, recovered entirely by a shallow
rescore — this is why "just switch to int8" is the correct first move in
almost every system, and why Lucene, pgvector (`halfvec`), FAISS and
Qdrant all default toward it. Second, **int4 with a rescore is as good as
int8** (0.989 vs 0.988) at half the bytes. The bit count matters far less
than whether a second stage exists.

Binary, same corpus, `d = 256` → 32 bytes per vector (32×):

| variant | raw | +100 | +500 | +2000 |
|---|---|---|---|---|
| sign, Hamming | 0.463 | 0.743 | 0.841 | 0.912 |
| sign, float query | 0.589 | 0.883 | 0.956 | 0.981 |
| rotated, Hamming | 0.453 | 0.740 | 0.848 | 0.916 |
| rotated, float query | 0.590 | 0.893 | 0.958 | 0.983 |

**Asymmetry is worth more than rotation on this corpus.** Keeping the query
in full precision instead of binarising it moves recall@10 from 0.463 to
0.589 raw, and from 0.743 to 0.883 at rescore-100 — fourteen points, for a
kernel that is still just conditional adds. The random rotation, by
contrast, buys essentially nothing here (0.883 → 0.893), and §13.5 explains
why: this corpus is *already* an orthogonal projection of tf-idf, so its
coordinates are decorrelated before you start, and sign-thresholding is
scale-invariant per dimension anyway. Rotation earns its keep on raw
transformer embeddings, where cross-coordinate correlation is real — and it
earns it unconditionally in RaBitQ, where it is what makes the error
*bound* valid rather than what makes the average case better.

### 13.5 Truncation, measured honestly

PCA-ordered truncation on NYTimes-256, as a stand-in for MRL (the corpus
has no Matryoshka training):

| dims kept | variance | R@10 | R@10 +100 |
|---|---|---|---|
| 256 | 100% | 0.909 | 0.989 |
| 128 | 59.3% | 0.569 | 0.866 |
| 64 | 34.0% | 0.339 | 0.635 |
| 32 | 19.3% | 0.144 | 0.347 |

Three honest caveats, because this table is easy to over-read:

1. The 256-dim row is 0.909 rather than 1.000 because the PCA basis is
   computed on mean-centred data while the ground truth is uncentred
   cosine; treat 0.909 as this experiment's ceiling and read the rest
   relative to it.
2. **NYTimes-256 is already compressed.** It is a low-rank projection of a
   bag-of-words matrix, so every one of its 256 dimensions carries real,
   non-redundant signal. Truncating it is like truncating a JPEG's DCT
   coefficients twice.
3. That is exactly the contrast that makes §11's claim precise. Truncation
   works on **over-parameterised** transformer embeddings, whose spectra
   are steeply skewed and whose tail dimensions are close to noise. It does
   **not** work on a representation that has already had its redundancy
   removed. Before you truncate anything, plot the eigenvalue spectrum of
   your own embeddings — if 50% of the variance needs 40% of the
   dimensions, as here, truncation is not your lever.

### 13.6 The five sentences

```
  1. Rescoring is the highest-leverage knob in the
     system: 32× compression at 0.96 recall (§13.2).
  2. Raw compressed recall is a diagnostic, not a
     product metric. Never ship the raw number.
  3. Past a point, nprobe buys nothing — the loss
     moved into the codes (§13.3).
  4. int8 costs ~2 points and int4-with-rescore
     costs ~0. Start there, always.
  5. Do not quantise the query. Asymmetry was worth
     14 points of recall for free (§13.4).
```

---

## 14. In the real world

### 14.1 What ships, and at which version

*(all versions verified September 2026)*

| system | version | compression state |
|---|---|---|
| FAISS | 1.15.0 (31 Jul 2026) | PQ/OPQ/SQ/RaBitQ + FastScan; QINCo |
| Elasticsearch | 9.2 | `bbq_disk` is the **default** dense_vector type |
| Lucene | 10.5.x | `Lucene104ScalarQuantized*` at 1/2/4/7/8 bits |
| Milvus | 2.6.x | `IVF_RABITQ` (1-bit) + SQ8 refine |
| Qdrant | current | scalar / product / binary, rescore on by default |
| pgvector | 0.8.x | `halfvec`, `bit` + `binary_quantize()`, `sparsevec` |

Three of those rows are the same story told three times. Elastic's BBQ went
from technical preview in 8.16, to GA in 9.0, to **the default index type in
9.2**, with the 9.1-era algorithm update reported at up to 20% higher recall
and 8×–30× faster throughput with SIMD. Milvus 2.6 reports `IVF_RABITQ` at
1/32 the main-index size, and ~95% recall on a 1M × 768 VectorDBBench run at
about a 72% memory reduction with roughly 4× the throughput. FAISS keeps
optimising the same kernel release over release.

> **Key idea.** In 2023 the default advice was "HNSW with fp32, quantise if
> you must". As of 2026 the default in shipped systems is **1-bit codes plus
> rescoring**, with fp32 kept only as the rerank source of truth. If your
> vector config still stores fp32 in the search path, you are one
> configuration change away from a 4×–32× memory reduction that costs you
> almost nothing.

### 14.2 Configurations that encode this document

```
  # FAISS index_factory strings, decoded
  #
  "Flat"                     exact; the baseline you
                             benchmark against
  "IVF4096,Flat"             1M vectors, no compression
  "IVF65536_HNSW32,PQ64x4fs" 100M: HNSW over centroids,
                             4-bit PQ FastScan
  "OPQ64_1024,IVF262144_HNSW32,PQ64x4fsr"
                             1B: learned rotation, 64 B
                             codes, FastScan + rerank
  "IVF4096,RaBitQ"           1-bit codes, error-bounded
  #
  # the trailing "r" in x4fsr = re-rank with a second,
  # more accurate code. Use it.
```

```
  -- pgvector 0.8.x: binary index, exact rescore
  CREATE INDEX ON chunk USING hnsw
    ((binary_quantize(embedding)::bit(1024)) bit_hamming_ops);

  -- retrieve 200 by Hamming, rerank 10 by cosine
  SELECT id FROM (
    SELECT id, embedding FROM chunk
    ORDER BY binary_quantize(embedding)::bit(1024)
             <~> binary_quantize(:qvec)::bit(1024)
    LIMIT 200
  ) s ORDER BY s.embedding <=> :qvec LIMIT 10;
```

```
  // Qdrant: binary codes in RAM, originals on disk
  "quantization_config": {
    "binary": { "always_ram": true }
  },
  "search_params": {
    "quantization": { "rescore": true, "oversampling": 3.0 }
  }
  // oversampling 3.0 with limit 10 → rescore 30.
  // Qdrant rescores binary by default and does NOT
  // rescore product quantization by default. Check.
```

```
  // Elasticsearch 9.2: nothing to configure
  "embedding": {
    "type": "dense_vector", "dims": 1024,
    "index_options": { "type": "bbq_disk" }
  }
  // then per query:
  "rescore_vector": { "oversample": 3.0 }
```

### 14.3 The money, with real numbers

```
   1 BILLION VECTORS, d = 1024 — WHERE IT LIVES
   ═══════════════════════════════════════════════
   fp32 in RAM      4.1 TB   high-memory instance
                             family; the whole box
                             exists for this index
   int8 in RAM      1.0 TB   still a special machine
   IVF-PQ 64 B       69 GB   one ordinary 128 GB box
   MRL256+1bit       37 GB   one ordinary 64 GB box
   codes in RAM,
   fp32 on S3        37 GB   + 4.1 TB object storage
                             at ~0.02 USD/GB-month
                             ≈ 82 USD/month of storage
```

Two published anchors for the last row *(as of September 2026)*.
turbopuffer's object-storage-first architecture launched on the claim of
roughly **1 USD per million vectors**, against roughly 100 USD per million
for in-memory incumbents, and cut its queried-data rate from 5 to 1 USD per
petabyte in February 2026. Cohere's own worked example: English Wikipedia
at **42 M embeddings** needs 160 GB as float32 and **5 GB as binary** — a
36× reduction — which is the difference between a fleet and a laptop.

The architectural lesson is not "use object storage". It is that once your
searchable representation is 32 bytes instead of 4096, **the full-precision
vectors stop being an index and become a blob store**, and blob storage is
two orders of magnitude cheaper than RAM. Compression does not just shrink
the bill; it changes which storage tier the data belongs in.

---

## 15. Failure modes, and the recipes that diagnose them

```
   SYMPTOM                          → CHECK THIS FIRST
   ══════════════════════════════════════════════════
   recall fine offline, poor in
   prod on the same index           → §15.1 drift
   recall collapses for one tenant
   or one language                  → §15.2 imbalance
   p99 doubled, recall unchanged,
   CPU flat                         → §15.3 fat cells
   binary quantization "does not
   work", recall ~0.3               → §15.4 no rescore
   enabled OPQ, recall got worse    → §8.2 balancing
   IVF recall stuck at 0.85 no
   matter how high nprobe goes      → §15.5 the ceiling
```

**15.1 Centroid drift.** IVF centroids are frozen at build time. Log the
imbalance factor and the mean distance from vectors to their centroid on
every ingest batch; when the latter climbs more than ~10% above its
build-time value, retrain. The measurement costs one distance per inserted
vector, which you already computed to assign the vector.

**15.2 Per-cohort recall.** Aggregate recall hides cohort failure. If a new
language, modality or tenant arrives after the centroids were trained, its
vectors pile into a few cells and its recall is far below the average.
Report recall **partitioned by the same key you would partition the corpus
by**, and lever 4 from doc 12 §8.3 — actually sharding by that key — is
usually the better fix than retraining.

**15.3 Fat cells.** `scanned ≈ N · nprobe/nlist · IF` is a mean. Latency is
governed by the tail: log the *size of the largest probed list per query*
at p99. Near-duplicate documents are the usual culprit; they collapse into a
single cell and every query that probes it pays.

**15.4 The rescore that was never on.** The single most common production
mistake with binary or product quantization is running stage 1 alone.
Qdrant rescores binary by default but **not** product quantization; FAISS
reranks only with the `…fsr` variants or an explicit `IndexRefine`. Check
that a rerank is configured before concluding a quantizer is bad.

**15.5 The recall ceiling.** If recall saturates below your target as
`nprobe → nlist`, the loss is **not** in the partitioning — you are
scanning everything and still missing. The loss is in the codes. Raising
`nprobe` cannot fix a quantization error; only more bytes per vector or a
rerank stage can. Distinguishing these two takes one experiment: run with
`nprobe = nlist` (a full scan of the *compressed* codes). Whatever recall
you get there is your quantizer's ceiling.

```
   THE DIAGNOSTIC THAT SPLITS THE PROBLEM IN TWO
   ═════════════════════════════════════════════
   recall(nprobe = nlist, no rerank)
        = the QUANTIZER's ceiling
   recall(nprobe = your setting, exact scoring)
        = the PARTITION's ceiling
   your observed recall ≤ min(the two)
   ── fix whichever is lower. Never both at once.
```

---

## 16. Why not the alternatives

**"Just use HNSW with fp32 and buy more RAM."** Defensible up to roughly
10–50 M vectors, where the whole index is tens of gigabytes and engineering
time costs more than memory. Past that the arithmetic in §1 takes over: RAM
is the one resource that does not degrade gracefully, and the compressed
index is not merely cheaper, it is *lower latency*, because a 32× smaller
scan is a 32× smaller memory read and this workload is bandwidth-bound.

**"PCA instead of quantization."** PCA reduces `d` and is genuinely useful
(§11 is its learned cousin), but it is not a substitute: it cannot get you
below `4 · d_reduced` bytes and it destroys the tail directions that
separate near-duplicates. Use it *with* quantization, not instead. Doc
[12](12-Vector-Search-Foundations.md) §11.1 has the Johnson–Lindenstrauss
arithmetic showing why random projection alone needs more dimensions than
you expect.

**"LSH, from doc 07."** Binary quantization *is* LSH — SimHash with a
learned or rotated basis — but with two changes that matter: the codes are
scored by an unbiased estimator rather than used as bucket keys, and there
is a rescore stage. Classical multi-table LSH spends its memory on
*replication across tables* rather than on *precision per vector*, which is
the worse trade at these dimensions.

**"Store everything on SSD and skip compression."** DiskANN-style designs do
exactly this — except they still keep PQ codes in RAM as the filter, because
without a compressed in-memory representation each query becomes thousands
of random reads instead of a few hundred. Disk-resident designs need
compression *more*, not less.

**"Fine-tune a smaller embedding model instead."** Often the right call, and
underrated: a 256-dimensional domain-tuned model can beat a truncated
3072-dimensional general one on your data. But it is a months-long project
with an evaluation burden, and it composes with everything here anyway.
Compress first, retrain later.

### 16.1 The decision table

Read down the first column that matches your constraint.

| corpus | RAM budget | recall target | build this |
|---|---|---|---|
| < 1 M | anything | any | `Flat` — exact, done |
| 1–10 M | generous | ≥ 0.99 | HNSW + fp32 or fp16 |
| 1–10 M | tight | ≥ 0.95 | HNSW + int8 SQ |
| 10–100 M | generous | ≥ 0.98 | HNSW + int8, rerank fp32 |
| 10–100 M | tight | ≥ 0.95 | HNSW/IVF + BQ + rescore |
| 100 M–1 B | any | ≥ 0.95 | IVF-PQ or BBQ + rescore |
| 100 M–1 B | minimal | ≥ 0.90 | MRL-truncate + BQ + rescore |
| > 1 B | any | ≥ 0.90 | IVF-PQ sharded, or DiskANN |
| > 1 B | cost-first | ≥ 0.85 | codes in RAM, fp32 on S3 |

Four decision rules that the table encodes:

```
  1. Under a million vectors, exact search is the
     right answer. Index nothing. (doc 12 §6.4)
  2. If you can afford to store full-precision
     vectors ANYWHERE readable in a few ms, always
     add a rescore stage. It is the cheapest recall
     you will ever buy.
  3. Choose IVF over a graph when the medium
     punishes random access (SSD, object storage)
     or when you need per-query cost predictability.
     Choose a graph when everything is in RAM and
     you want the best recall-per-millisecond.
  4. Quantise the DOCUMENTS aggressively and the
     QUERY barely at all. Asymmetry is free recall.
```

---

## 17. Summary: what you should now be able to explain

- [ ] Why memory, not compute, is the resource that decides your index —
      and why the failure is a cliff rather than a slope.
- [ ] IVF as k-means Voronoi cells; that its only error is the boundary
      miss; and that `nprobe` is monotone, per-query and interpretable.
- [ ] Why `nlist = √(nprobe · N)` falls out of balancing coarse scan against
      fine scan, and why real billion-scale builds use `2^18`–`2^20`.
- [ ] The imbalance factor, why it drifts, and why centroid staleness is
      IVF's defining operational weakness versus a graph index.
- [ ] That IVF saves **zero** memory, and why it is nonetheless the right
      container for a quantizer.
- [ ] Why a flat quantizer at 64 bits is impossible, and the three
      structured families — product, residual, additive — that replace it.
- [ ] PQ derived: `m` subspaces, `K*` centroids each, `K_eff = (K*)^m`,
      codebook memory `K*·d·4 B` independent of `m`.
- [ ] Why ADC beats SDC, and that ADC's bias is exactly the distortion `ξ`
      — a constant shift that cannot change a ranking (verified by hand
      in §6.2 to four decimals).
- [ ] Why FastScan's 4-bit codes are faster than 8-bit ones: the LUT fits
      in a SIMD register and `VPSHUFB`/`TBL` does 16 lookups per
      instruction.
- [ ] Why IVF-PQ encodes the **residual**, and how that splits the variance
      budget between the two stages.
- [ ] The billion-vector arithmetic cold: 4.096 TB → 69 GB with IVF-PQ,
      → 37 GB with MRL truncation plus binary codes.
- [ ] Why OPQ's win comes from balancing variance across subspaces, and why
      PCA *without* balancing makes PQ worse.
- [ ] Scalar quantization's `Δ²/12` error law, 6 dB per bit, and why
      calibration scope matters more than bit count at low bit counts.
- [ ] Why binary quantization needs a random rotation to be SimHash rather
      than an accident, and what RaBitQ's per-vector correction buys.
- [ ] That final recall equals stage-1 recall@R exactly, so a rerank stage
      cannot create candidates — and how to read `R` off a curve instead of
      guessing it.
- [ ] Matryoshka truncation as the only lever that shrinks every cost at
      once, and the 2026 caveat about light truncation.
- [ ] The two-experiment diagnostic that separates a partitioning failure
      from a quantization ceiling.

**Next:** [Inverted Indexes and Top-k](15-Inverted-Indexes-and-Top-k.md)
returns to the other half of retrieval — the lexical posting list — and the
dynamic-pruning algorithms (WAND, block-max MAXSCORE) that skip 99% of it.
The connection is closer than it looks: this document's `nprobe` and that
document's block-max upper bounds are the same idea, an approximate score
bound used to avoid reading data, and hybrid retrieval fuses the two.

Sideways: doc
[16](16-Compressed-Bitmaps-and-Integer-Codecs.md) for how those posting
lists are themselves compressed, which is this document's problem with
integers instead of floats and exactness instead of recall.

---

## References

**Foundational**

- Jégou, Douze, Schmid. *Product quantization for nearest neighbor search.*
  IEEE TPAMI 33(1), 2011. The origin of PQ, ADC/SDC and IVFADC.
- Jégou, Tavenard, Douze, Amsaleg. *Searching in one billion vectors:
  re-rank with source coding.* ICASSP 2011. The BIGANN dataset and the
  rerank idea in §12.
- Ge, He, Ke, Sun. *Optimized product quantization.* CVPR 2013 / TPAMI
  2014. The learned rotation in §8.2.
- Babenko, Lempitsky. *Additive quantization for extreme vector
  compression.* CVPR 2014.
- Kalantidis, Avrithis. *Locally optimized product quantization.* CVPR 2014.
- Guo, Sun, Lindgren, Geng, Simcha, Chern, Kumar. *Accelerating large-scale
  inference with anisotropic vector quantization.* ICML 2020. ScaNN.
- Sun, Simcha, Holtmann-Rice, Wei, Kumar. *SOAR: improved indexing for
  approximate nearest neighbor search.* NeurIPS 2023.
- Kusupati et al. *Matryoshka representation learning.* NeurIPS 2022.
- Charikar. *Similarity estimation techniques from rounding algorithms.*
  STOC 2002. The `θ/π` SimHash bound used in §10.2.

**Modern quantization**

- Gao, Long. *RaBitQ: quantizing high-dimensional vectors with a
  theoretical error bound for approximate nearest neighbor search.* SIGMOD
  2024, arXiv:2405.12497.
- Gao, Long. *Practicing stronger quantization: extended RaBitQ.* SIGMOD
  2025. Multi-bit, asymptotically optimal against the Alon–Klartag bound.
- Huijben, Douze, Muckley, van Sloun, Verbeek. *Residual quantization with
  implicit neural codebooks (QINCo).* ICML 2024.
- Vallaeys, Douze, Verbeek et al. *QINCo2: vector compression and search
  with improved implicit neural codebooks.* ICLR 2025, arXiv:2501.03078.
  8-byte billion-scale accuracy from <40% to >70%.
- *To MRL or not to MRL: text embeddings are robust to truncation without
  Matryoshka learning, except in heavy truncation scenarios.*
  arXiv:2605.16608 (2026). The §11.1 caveat.
- André, Kermarrec, Le Scouarnec. *Cache locality is not enough:
  high-performance nearest neighbor search with product quantization fast
  scan.* VLDB 2015. The FastScan layout in §5.5.

**Systems and numbers** *(verified September 2026)*

- FAISS 1.15.0 (31 July 2026) and 1.14.3 (12 June 2026) changelogs —
  `IndexIVFRaBitQFastScan`, multi-bit RaBitQ (`nb_bits` 2–9), FastScan
  query-setup optimisation reported at ~+80% QPS.
- Elastic. *Better Binary Quantization in Lucene and Elasticsearch*; ES 9.0
  BBQ GA; ES 9.1 BBQ-by-default and ACORN; ES 9.2 `bbq_disk` as the default
  `dense_vector` index type.
- Apache Lucene 10.x `Lucene104ScalarQuantizedVectorsFormat` — 1/2/4/7/8
  bits, with 2-bit recall exceeding the older format's 4-bit.
- Milvus 2.6 — `IVF_RABITQ` at 1/32 index size; ~95% recall with SQ8 refine
  at ~1/4 the memory; VectorDBBench 1M × 768: −72% memory, ~4× throughput.
- Qdrant. *Binary quantization* and *Accuracy recovery with rescoring* —
  32× compression; with rescoring, `text-embedding-3-large` at 3072 dims
  goes from ~0.76 without rescore to 0.97–0.99 with it.
- Cohere. *int8 and binary embeddings* — 4× and 32× memory reduction;
  English Wikipedia 42 M embeddings: 160 GB fp32 → 5 GB binary.
- turbopuffer. *Fast search on object storage* — ~1 USD per million
  vectors; queried-data rate cut 5 → 1 USD/PB in February 2026.
- pgvector 0.8.x — `halfvec`, `bit` with `binary_quantize()`,
  `sparsevec`; `lists = rows/1000` up to 1 M rows and `√rows` above,
  `probes ≈ √lists`.

**Measured in this document.** The `d = 8`, `m = 2`, `K* = 4` example in §6
(including the exact `ξ = 0.0300` bias match), the OPQ basis comparison in
§8.2, and every table in §13 were computed directly for this document with
NumPy on SIFT1M and NYTimes-256, not quoted from a paper.
