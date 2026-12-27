# Vector Search Foundations

> **Where this sits.** Twelfth document in **Advanced-Algorithms**, and the
> opening of **Part 3 (Search and Indexing)**. Everything in Parts 1 and 2
> answered a question about a *key*: is it present
> ([02](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md)),
> how many distinct
> ([03](../Part-1-Probabilistic-and-Streaming/03-HyperLogLog.md)), how often
> ([04](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md)), which
> shard
> ([08](../Part-2-Randomised-and-Approximation/08-Randomized-Algorithms.md)).
> Doc [07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
> was the hinge: it made *collisions encode similarity* and turned an
> all-pairs problem into a shuffle. But LSH works on **sets** and on
> **hyperplane signs**. This doc works on the thing your models actually
> emit: a dense float vector in a few hundred to a few thousand dimensions,
> where the answer is a **ranking**, not a bucket.
>
> You will get: the k-NN problem stated so precisely that "approximate" has
> a definition rather than a vibe; the four distance functions and the exact
> algebra that makes three of them the same and one of them dangerous; why
> maximum inner product search is **not a metric space** and which index
> proofs that quietly invalidates, with a simulation showing 100,000
> documents collapse to about 1,000 possible answers; the curse of
> dimensionality derived and then *measured*, including why it does not
> actually stop you; brute-force search costed against real memory
> bandwidth, which is far faster than the folklore says; the exact reason a
> k-d tree examines **99.5% of your data at d = 16**; the recall–latency–
> memory triangle as the frame for every index in the next four documents;
> and a benchmarking protocol with the twelve ways published ANN numbers
> lie.
>
> **Punchline:** every index in Part 3 is a machine for **not computing
> distances**. Before you can evaluate one, you have to know exactly what a
> distance costs, what it means, and how much of it you are allowed to get
> wrong — and the honest answer to "how much can I skip?" starts with the
> honest answer to "how fast is skipping nothing?"

---

## 1. The felt problem: retrieval became a floating-point kernel

Here is the shape of every retrieval system shipped since 2023. An encoder
turns a chunk of text, an image, a user or a product into a fixed-length
array of floats, and retrieval is one line of linear algebra:

> Given a query vector `q`, return the `k` database vectors closest to it.

That is the whole interface. It is also, executed naively, the most
expensive line in your service. Numbers current *as of September 2026*:

```
  TYPICAL 2026 EMBEDDING SHAPES
  ═══════════════════════════════════════════════════
  gemini-embedding-001      3072 dims (MRL → 768)
  voyage-3-large            3072 dims (MRL + int8)
  text-embedding-3-large    3072 dims (MRL → 256)
  Cohere embed v4           1536 dims (MRL, int8/bin)
  Qwen3-Embedding-8B        4096 dims (MRL → 1024)
  BGE-M3 / E5-large         1024 dims
  ───────────────────────────────────────────────────
  a "small" corpus today   = 10⁶  vectors
  a normal one             = 10⁸  vectors
  a large one              = 10¹⁰ vectors
```

Multiply it out. One query against 100 million 1024-dimensional `float32`
vectors touches:

```
  bytes read  = 10⁸ × 1024 × 4 B      = 409.6 GB
  mult-adds   = 10⁸ × 1024            = 1.024 × 10¹¹
```

**Read it as:** a single nearest-neighbour query, done exactly, reads four
hundred gigabytes and does a hundred billion fused multiply-adds.

- `d` — the **dimension** of the embedding; 1024 here.
- `N` — the number of database vectors; 10⁸ here.
- `4 B` is `sizeof(float32)`; halve it for `float16`, quarter for `int8`.

That is not a slow function; it is a function that cannot exist. A 2026
server socket — an AWS Graviton4, 96 Neoverse V2 cores, 12 channels of
DDR5-5600 — has a theoretical **537 GB/s** of memory bandwidth *(AWS
specifications, as of September 2026)*. Reading 409.6 GB once costs about
**0.76 seconds at 100% of theoretical bandwidth**, using every core on the
socket, to answer **one** query.

> **Key idea.** Exact nearest-neighbour search is not compute-bound and it
> is not algorithmically clever. It is a **streaming read of your entire
> corpus** with a tiny amount of arithmetic per byte. Its cost is therefore
> almost exactly `corpus_bytes / memory_bandwidth`, and every index in Part
> 3 exists to shrink the numerator, not to speed up the arithmetic.

**The four failure modes this produces.** You will meet all of them, and
each one is a section of this document:

```
  SYMPTOM                              → ROOT CAUSE       → §
  ──────────────────────────────────────────────────────────
  p99 is 800 ms and the CPU graph
  is flat at 100%                        full scan          6
  Switched cosine → dot product and
  the same 40 docs win every query       MIPS ≠ metric      4
  Recall was 0.97 offline and 0.71
  in prod on the same index              OOD queries        9
  Tried a k-d tree "because it is
  O(log n)" and it got slower            concentration      7
```

---

## 2. Stating the problem so that "approximate" means something

Sloppy statement: "find the closest vectors." Precise statement, because
every guarantee in Part 3 is measured against it:

```
  Given:
    a set  S = {x₁ … x_N},  each xᵢ ∈ ℝ^d
    a distance  dist : ℝ^d × ℝ^d → ℝ
    a query  q ∈ ℝ^d,  an integer k

  Exact k-NN:
    return  T ⊆ S,  |T| = k,  such that
      ∀ y ∈ T,  ∀ z ∈ S \ T :   dist(q,y) ≤ dist(q,z)
```

**Read it as:** return `k` items such that nothing you left out is strictly
closer than anything you returned.

- `S` — the **base set** (the corpus you index).
- `d` — dimension; `N` — corpus size; `k` — how many results you want.
- `T` — the returned set, the **ground truth** when computed exactly.

The exact problem has a provably bad structure in high dimension (§5), so
in practice we solve a relaxation. There are two relaxations in the
literature and **they are not the same thing**, which is the first place
benchmark claims go wrong.

**Relaxation A — `c`-approximate nearest neighbour (the theory version).**

```
  Return any y ∈ S with
      dist(q, y)  ≤  c · dist(q, x*)
  where x* is the true nearest neighbour and c > 1.
```

**Read it as:** you may return something up to `c` times farther away than
the true winner.

- `c` — the **approximation factor**; `c = 1` is exact.
- `x*` — the true nearest neighbour.

This is what LSH papers prove (doc 07's `ρ = 1/c²` bound is exactly this).
It is a **distance** guarantee. Nobody measures it in production.

**Relaxation B — recall@k (the engineering version).**

```
                     | A(q) ∩ T(q) |
  recall@k(q)  =  ─────────────────────
                            k
```

**Read it as:** of the `k` true nearest neighbours, what fraction did the
index actually return.

- `A(q)` — the `k` items your index **a**ctually returned.
- `T(q)` — the true top-`k`, computed by brute force.

This is a **set-overlap** guarantee with no distance content at all. The
two can disagree violently: an index can have recall@10 = 0.0 while every
returned item is within 1.0001× the true distance (a tight cluster of
near-ties), or recall@10 = 0.9 while the one item it missed was the only
one that mattered.

> **Key idea.** Recall@k is what you measure; `c`-approximation is what the
> paper proved; **relevance** is what your user experiences. Section 10 is
> about the gap between the first two. The gap between recall and relevance
> is an information-retrieval problem, not an algorithms problem, and it is
> the reason "recall@10 = 0.95" is a necessary but wildly insufficient
> statement about a retrieval system.

> **Java dev note.** `dist` here plays the role of `Comparator<T>`, and the
> analogy is load-bearing rather than cute. `Comparator` has a documented
> contract — antisymmetry, transitivity, consistency with `equals` — and
> when you violate it, `TimSort` does not return wrong answers politely; it
> throws `IllegalArgumentException: Comparison method violates its general
> contract!` from deep inside `java.util.TimSort`. Section 4 is the story
> of a distance function that violates its general contract, and of index
> structures that, unlike `TimSort`, fail **silently**.

---

## 3. The idea in one picture: three resources, pick two-and-a-half

Everything in Part 3 lives inside this triangle. Every index in docs 13–17
is a named point inside it.

```
                        RECALL
                    (fraction of true
                     top-k returned)
                          ▲
                          │
                  ┌───────┴───────┐
             brute force      HNSW, high ef
             recall = 1.0     recall ≈ 0.99
             slow, cheap      fast, RAM-hungry
                  │   ┌───────┐   │
                  └───┤ pick  ├───┘
                  ┌───┤  two  ├───┐
                  │   └───────┘   │
             IVF-PQ, nprobe=8   DiskANN
             fast, tiny RAM     big corpus,
             recall ≈ 0.80      SSD-resident
                  │               │
                  ▼               ▼
              LATENCY          MEMORY
          (ms per query,   (bytes resident
           at your QPS)     per vector)
```

The triangle has three axes people forget, and forgetting them is how
index choices go wrong in month three rather than week one:

| Hidden axis | Why it bites |
|---|---|
| Build time | HNSW on 100M vectors is CPU-hours, not minutes |
| Update cost | Graph indexes degrade under delete-heavy churn |
| Filtered recall | Recall@10 behind a 1% filter is a *different number* |

**The frame in one sentence.** An ANN index converts **memory spent at
build time** and **precision given up at query time** into **distance
computations not performed**. Judge every index by that exchange rate and
by nothing else.

---

## 4. Distance metrics: three that are the same, one that is trouble

### 4.1 The four functions

```
  Euclidean (L2)   dist(a,b) = √( Σ_i (a_i − b_i)² )
  Squared L2       dist(a,b) =    Σ_i (a_i − b_i)²
  Inner product    sim (a,b) =    Σ_i  a_i · b_i        (a · b)
  Cosine           sim (a,b) = (a · b) / ( ‖a‖ · ‖b‖ )
```

**Read it as:** L2 is the straight-line gap; inner product is the raw
projection of one vector onto the other; cosine is that projection with
both lengths divided out, so only the angle survives.

- `a_i` — the `i`-th coordinate of vector `a`.
- `‖a‖` — the **L2 norm** (length) of `a`, equal to `√(a · a)`.
- `Σ_i` — sum over `i = 1 … d`.

Two of these are *distances* (smaller is better); two are *similarities*
(larger is better). Mixing up the sign convention is the single most
common one-character bug in vector-search code, and pgvector's operator
names exist to stop you: `<->` is L2 distance, `<=>` is cosine **distance**
(that is `1 − cosine similarity`), and `<#>` is **negative** inner product,
deliberately negated so that "smaller is better" holds everywhere and index
scans can share one comparison path.

### 4.2 The identity that collapses three into one

This is the most useful piece of algebra in the whole field:

```
  ‖a − b‖²  =  ‖a‖²  +  ‖b‖²  −  2 · (a · b)
```

**Read it as:** squared Euclidean distance is the two squared lengths minus
twice the inner product — so if the lengths are fixed, ranking by distance
and ranking by inner product are the *same ranking, reversed*.

Now specialise. If every vector is **unit-normalised** (`‖a‖ = ‖b‖ = 1`):

```
  ‖a − b‖²  =  1 + 1 − 2(a · b)  =  2 − 2 · cos(a,b)

           ⇒  ‖a − b‖ = √( 2 − 2·cos )
```

**Read it as:** on the unit sphere, Euclidean distance is a fixed,
monotonically decreasing function of cosine similarity.

Because `√(2 − 2c)` is strictly decreasing in `c`, sorting by L2 ascending
and sorting by cosine descending produce **byte-identical orderings**. This
gives you the single most important operational rule in vector search:

> **Key idea.** **Normalise at write time, then use inner product.** If
> every stored vector and every query has `‖v‖ = 1`, then cosine, L2 and
> inner product all induce the same ranking, and inner product is the
> cheapest of the three to compute — `d` fused multiply-adds and no square
> root, no per-query norm division, no `‖b‖` lookup in the hot loop.

The saving is not rounding error. A cosine kernel that recomputes `‖b‖`
per candidate costs an extra `d` multiply-adds plus a reciprocal square
root; normalising once at ingest removes roughly **a third of the flops**
and, more importantly, removes a serialising `rsqrt` from the innermost
loop where it stalls the FMA pipeline.

### 4.3 The three rankings really do differ — a worked micro-example

Six documents, four dimensions, one query. Small enough to check by hand;
every number below was computed and verified.

```
  q  = [1, 0, 1, 0]          ‖q‖ = √2 = 1.4142

  d1 = [1, 0, 1, 0]   same direction, same length
  d2 = [2, 0, 2, 0]   same direction, 2× length
  d3 = [1, 1, 1, 0]   one extra unit off-axis
  d4 = [0, 1, 0, 1]   orthogonal to q
  d5 = [3, 1, 3, 1]   near direction, 3.2× length
  d6 = [1, 0, 0, 0]   half of q's support
```

| doc | ‖d‖ | q · d | ‖q − d‖ | cos |
|---|---|---|---|---|
| d1 | 1.414 | 2.00 | 0.0000 | 1.0000 |
| d2 | 2.828 | 4.00 | 1.4142 | 1.0000 |
| d3 | 1.732 | 2.00 | 1.0000 | 0.8165 |
| d4 | 1.414 | 0.00 | 2.0000 | 0.0000 |
| d5 | 4.472 | 6.00 | 3.1623 | 0.9487 |
| d6 | 1.000 | 1.00 | 1.0000 | 0.7071 |

Now read off the three top-3 lists:

```
  by L2 ascending   :  d1 , {d3, d6} tie , d2 , d4 , d5
  by cosine desc.   :  {d1, d2} tie , d5 , d3 , d6 , d4
  by inner prod desc:  d5 , d2 , {d1, d3} tie , d6 , d4
```

Three metrics, three different podiums, on six vectors. **`d5` is last by
L2 and first by inner product** — not an adversarial construction, just a
*long* vector, and inner product rewards length.

**Now normalise and watch two of them merge.** The identity
`‖â − b̂‖² = 2 − 2·cos` predicts the squared distances exactly:

| doc | cos | 2 − 2·cos | ‖q̂ − d̂‖² | ‖q̂ − d̂‖ |
|---|---|---|---|---|
| d1 | 1.0000 | 0.0000 | 0.0000 | 0.0000 |
| d2 | 1.0000 | 0.0000 | 0.0000 | 0.0000 |
| d5 | 0.9487 | 0.1026 | 0.1026 | 0.3204 |
| d3 | 0.8165 | 0.3670 | 0.3670 | 0.6058 |
| d6 | 0.7071 | 0.5858 | 0.5858 | 0.7654 |

Predicted and actual agree to every printed digit, `d1` and `d2` have
merged into a genuine tie, and the L2 order is now exactly the cosine
order. That is the whole normalisation argument, on numbers you can check
with a pocket calculator.

### 4.4 Why maximum inner product search is not a metric space

Everything you know about pruning a search space — k-d trees, ball trees,
VP-trees, the triangle-inequality bounds inside FAISS's `IndexIVF`, the
convergence argument for greedy graph descent — assumes the distance is a
**metric**. A metric has four properties:

| Property | Statement | Inner product? |
|---|---|---|
| Non-negativity | `dist(a,b) ≥ 0` | **no** — `a·b` can be negative |
| Identity | `dist(a,a) = 0`, only then | **no** |
| Symmetry | `dist(a,b) = dist(b,a)` | yes |
| Triangle ineq. | `d(a,c) ≤ d(a,b) + d(b,c)` | **no** |

The identity failure is the one that actually breaks code, and §4.3
already contains it:

```
  q · q  = 2        (q's "similarity to itself")
  q · d5 = 6        (a different vector scores 3× higher)
```

**Read it as:** under inner product a point is **not** its own nearest
neighbour — `q` is more similar to `d5` than to itself.

| What breaks | Why |
|---|---|
| Greedy graph descent | The proof assumes stepping to the closer neighbour moves you toward `q`. The max-norm node is closest to *everything*, so descent converges to it regardless of direction. |
| k-d / ball / VP pruning | The bound lower-bounds a whole region by one representative, which needs the triangle inequality. No inequality → no bound → no pruning → a full scan *with* pointer chasing. |
| Symmetric LSH | Shrivastava & Li (NIPS 2014) proved no symmetric LSH family exists for unbounded-norm MIPS; the reduction needs an *asymmetric* transform. |
| `1 − sim` as a distance | Can be negative. Any code assuming `dist ≥ 0` — radius search, epsilon-graphs, DBSCAN-style clustering — is silently wrong. |

### 4.5 The norm-dominance failure mode, measured

"Inner product rewards long vectors" understates the damage. I ran it.
Setup: `N = 100,000` documents with directions uniform on the unit sphere
and **norms lognormal with a log-standard-deviation of only 0.25** — a
mild spread, roughly what an encoder that was never explicitly normalised
produces. 2,000 unit queries, exact MIPS, no index, no approximation.

```
  MIPS NORM DOMINANCE  (measured, N = 100,000)
  ═══════════════════════════════════════════════════════
                                     d = 128   d = 768
  distinct documents that ever
    won top-1 across 2,000 queries      1,032     1,108
  share of queries won by the single
    hottest document                     1.95%     2.00%
  share of winners in the top 1%
    of the corpus by norm                76.4%     72.7%
```

**Read it as:** a corpus of 100,000 documents behaves like a corpus of
about 1,000, and three-quarters of all answers come from the 1,000 longest
vectors. The other 99,000 documents are effectively unreachable.

This is not an index bug — this is *exact* search. No index can fix it,
because the objective itself is broken. In a recommender it shows up as
the same popular items in every slate; in RAG, as one long rambling chunk
in every context window.

**The three fixes, in order of preference.**

1. **Normalise.** If the ranking you want is angular, normalise at ingest
   and the problem disappears by construction. Covers >90% of RAG.
2. **Reduce MIPS to L2 with an asymmetric transform** if you genuinely
   need norms (recommenders, where norm encodes popularity). The classic
   construction pads documents to equal length:

```
  pick U ≥ max ‖xᵢ‖ ,  set  x'ᵢ = xᵢ / U
  P(x') = [ x' ; √(1 − ‖x'‖²) ]      (document transform)
  Q(q)  = [ q  ; 0            ]      (query transform)

  ⇒ ‖P(x') − Q(q)‖² = ‖q‖² + 1 − 2 (q · x')
```

**Read it as:** pad each document with one extra coordinate that makes all
documents the same length, pad the query with a zero, and L2 distance in
the padded space ranks documents exactly as inner product did in the
original space.

- `U` — any upper bound on document norms; scaling keeps `‖x'‖ ≤ 1` so the
  square root is real.
- The padded space is `d + 1`; the query's extra coordinate is 0, so it
  contributes nothing to the inner product and everything to the norms.

   This is Bachrach et al. (RecSys 2014), used in the Xbox recommender,
   and the same trick underlies Shrivastava & Li's ALSH. Neyshabur &
   Srebro (ICML 2015) later showed a simpler asymmetric transform
   dominates it, and that on normalised data plain symmetric LSH is fine —
   another argument for fix 1.
3. **Use a graph index anyway and accept it is empirical.** Morozov &
   Babenko (NeurIPS 2018) showed that building the graph with inner
   product as the closeness rule — *ip-NSW* — works well in practice with
   no correctness proof. That is what FAISS's `METRIC_INNER_PRODUCT` HNSW
   and pgvector's `vector_ip_ops` do. It works; it has no guarantee. Know
   which of the two you are relying on when you write the design doc.

> **Key idea.** MIPS is solved in production by **changing the problem**
> (normalise) or **changing the space** (pad, use L2), not by finding a
> cleverer index. If a vendor claims their index "supports dot product"
> with the same recall curve as cosine, ask on which dataset — the answer
> is almost always one whose norms were already uniform.

> **Java dev note.** `Comparator` again. A MIPS "distance" is a comparator
> that is not reflexive. `TreeMap` and `TimSort` detect contract violations
> and throw; a `PriorityQueue` does **not** — it just gives you a wrong
> heap, quietly, forever. Every ANN index is structurally a
> `PriorityQueue`, which is exactly why MIPS degrades silently instead of
> crashing. Switching a pgvector column from `vector_cosine_ops` to
> `vector_ip_ops` swaps in the non-throwing comparator.

---

## 5. The curse of dimensionality, derived and then measured

### 5.1 The derivation

Take two points `x, y` drawn independently with i.i.d. coordinates having
mean `μ` (mu, the per-coordinate mean) and variance `σ²` (sigma squared,
the per-coordinate variance). The squared distance is a sum of `d`
independent terms:

```
  ‖x − y‖²  =  Σ_i (x_i − y_i)²

  E[ ‖x − y‖² ]   =  d · 2σ²
  Var[ ‖x − y‖² ] =  d · Var[ (x_i − y_i)² ]
```

**Read it as:** both the mean and the variance of the squared distance grow
*linearly* in `d`, so the mean grows like `d` while the standard deviation
grows only like `√d`.

- `E[·]` — expectation; `Var[·]` — variance.
- The sum's independence across `i` is what makes the variances add.

Therefore the **relative spread** of the distance shrinks:

```
   sd( ‖x − y‖ )            1
  ───────────────   ∝    ─────
   E [ ‖x − y‖ ]           √d
```

**Read it as:** as dimension grows, every pairwise distance converges to
the same value, at a rate of one over root-d.

For the uniform cube `[0,1]^d` the constant is computable exactly.
With `u = x_i − y_i` triangular on `[−1,1]`: `E[u²] = 1/6`, `E[u⁴] = 1/15`,
so `Var[u²] = 7/180`, giving:

```
   sd(D)        1        7 · 180                0.5916
  ───────  ≈  ─── · √( ──────── )  · 6  ≈     ────────
   E[D]        2 √d      36 · 180                 √d
```

**Read it as:** in the unit cube, the relative standard deviation of a
random pairwise distance is about `0.59 / √d`. At `d = 768` that is 2.1%.

This is the Beyer, Goldstein, Ramakrishnan and Shaft result (ICDT 1999):
under broad conditions, `(D_max − D_min) / D_min → 0` as `d → ∞`, and the
nearest neighbour stops being meaningfully nearer than the farthest.

### 5.2 The measurement

Derivations are easy to nod along to. Here is the same claim as
measured numbers: 20,000 uniform points in `[0,1]^d`, 200 queries, exact
distances, no approximation anywhere.

| d | sd(D)/E[D] | D_min/E[D] | E[D]/D_min |
|---|---|---|---|
| 2 | 0.4426 | 0.0071 | 217.8 |
| 8 | 0.2028 | 0.2232 | 4.62 |
| 32 | 0.0980 | 0.5850 | 1.72 |
| 128 | 0.0486 | 0.8005 | 1.25 |
| 768 | 0.0198 | 0.9185 | 1.089 |
| 1536 | 0.0140 | 0.9433 | 1.060 |

Read the last column as **relative contrast**: how much closer the nearest
neighbour is than an average point. At `d = 2` it is 218× closer — the
nearest neighbour is obviously special. At `d = 768` it is **8.9% closer
than average**. The measured `sd(D)/E[D]` at `d = 768` is 0.0198 against a
predicted `0.5916/√768 = 0.0213`; the derivation is right.

```
  WHY THIS KILLS PARTITIONING           (uniform data)
  ══════════════════════════════════════════════════════
  d = 2      │████████████████████████│  contrast 218×
  d = 8      │████                    │  contrast 4.6×
  d = 32     │█                       │  contrast 1.7×
  d = 128    │▏                       │  contrast 1.25×
  d = 768    │▏                       │  contrast 1.09×
             └────────────────────────┘
   Any pruning rule of the form "skip this region, its
   closest possible point is farther than my current
   best" needs contrast. At 9% contrast, essentially
   no region can be excluded.
```

### 5.3 Why 2D intuition is not merely imprecise — it is inverted

Three facts that are true in high dimension and false in your head:

**Volume flees to the shell.** The fraction of a `d`-ball's volume within
the outer `ε` (epsilon, a small fraction) of its radius is
`1 − (1 − ε)^d`. At `d = 768` and `ε = 0.01`, that is `1 − 0.99^768 =
99.96%`. Essentially all of a ball's volume lies in a paper-thin skin. A
"neighbourhood" is not a blob; it is a shell.

**Volume flees to the corners.** The unit ball inscribed in the unit cube
occupies a vanishing fraction of it — `0.785` at `d = 2`, `2.5 × 10⁻⁸` at
`d = 20`, roughly `10⁻⁷⁰` at `d = 100`. In 100 dimensions a bounding box
around a sphere is a `10⁷⁰`-times overestimate of the region you care
about, and **every axis-aligned index bounds regions with boxes**: k-d
trees, R-trees, and the min/max column statistics your columnar store
prunes with.

**Random vectors are orthogonal.** Two independent random unit vectors in
`ℝ^d` have expected cosine 0 and standard deviation `1/√d`. At `d = 768`
that is 0.036, so an *unrelated* document scores in roughly `[−0.11,
+0.11]` at three sigma. "Cosine > 0.8 means relevant" is therefore a
threshold with no meaning until you have measured the null distribution of
*your* encoder — and encoders with a strong mean direction (most of them)
shift that null far from zero.

### 5.4 And yet ANN works — because your data is not uniform

If §5.2 were the whole story, no vector index could ever beat a linear
scan and Part 3 would be one page long. It works because **real embeddings
are not uniformly distributed**. They live on a low-dimensional manifold
inside the ambient space, they cluster, and the *intrinsic* dimension is
far below `d`.

Same experiment, but with 100 Gaussian clusters (within-cluster sigma =
0.05) embedded in the same ambient dimension:

| d | sd(D)/E[D] uniform | E[D]/D_min uniform | E[D]/D_min clustered |
|---|---|---|---|
| 8 | 0.2028 | 4.62 | 13.9 |
| 32 | 0.0980 | 1.72 | 8.29 |
| 128 | 0.0486 | 1.25 | 6.77 |
| 768 | 0.0198 | 1.089 | **6.22** |
| 1536 | 0.0140 | 1.060 | **6.07** |

**Read it as:** raise the ambient dimension from 128 to 1536 on clustered
data and the contrast barely moves — 6.77 → 6.07 — while on uniform data
it collapses to nothing. Contrast tracks *intrinsic* dimension, not `d`.

> **Key idea.** The curse of dimensionality is a statement about **uniform**
> data. Approximate nearest-neighbour indexes work on real data because
> real data has structure. This is also why **synthetic random vectors are
> the single most misleading ANN benchmark** (§10.3): they are the exact
> distribution on which no index can work, so they measure nothing except
> your distance kernel.

The operational form of this is **local intrinsic dimensionality** (LID),
the exponent in how fast the number of neighbours grows with radius. A
dataset's LID predicts ANN difficulty far better than `d` does; SIFT1M
(`d = 128`) has LID around 10 and is easy, while GIST1M (`d = 960`) has LID
in the high 20s and is notoriously hard — which is why every honest
benchmark reports both.

### 5.5 Hubness: the curse's operational form

Concentration has a nastier cousin. As dimension grows, the distribution
of **k-occurrence** — how many other points list `x` among their `k`
nearest neighbours — becomes badly skewed. A few points become **hubs**
that sit in everybody's neighbour list; many become **antihubs** in
nobody's. This is Radovanović, Nanopoulos and Ivanović (JMLR 2010).

I measured it on embedding-like data: 20,000 points, a power-law
covariance spectrum plus a common mean direction (both properties real
encoders have), unit-normalised, cosine, `k = 10`. Mean `N₁₀` is 10 by
construction.

| d | max N₁₀ | skew(N₁₀) | % points never a neighbour |
|---|---|---|---|
| 32 | 80 | 1.73 | 5.0% |
| 128 | 106 | 2.14 | 8.0% |
| 768 | 135 | 2.31 | 9.6% |

**Read it as:** at `d = 768` one document sits in 135 different top-10
lists (13.5× its fair share), and **9.6% of the corpus is in nobody's
top-10 at all**.

- **Antihubs are unreachable by graph indexes.** A point that is nobody's
  neighbour has few incoming edges in a k-NN graph. HNSW's pruned-neighbour
  heuristic and bidirectional edge insertion exist partly to repair this,
  as does DiskANN's `alpha > 1` rule. Graph recall loss concentrates on
  antihub queries — which is why **mean recall hides it** and p1 recall
  exposes it (§9.3).
- **Hubs pollute results.** The same chunk in every RAG context. Teams
  patch this with an MMR diversity re-rank without ever diagnosing that it
  is a geometry problem in the embedding space.

---

## 6. Exact search, and why it is much faster than you think

### 6.1 The kernel and its arithmetic intensity

A flat (brute-force) search is one loop:

```
  for each xᵢ in S:                     # N iterations
      acc = 0
      for j in 0 … d-1:                 # d iterations
          acc += q[j] * xᵢ[j]           # 1 FMA
      maybe_push(heap, acc, i)          # rarely taken
```

Count the traffic. Per database vector you read `d · sizeof(T)` bytes and
perform `d` fused multiply-adds (2 flops each counted the usual way):

```
                     2 · d  flops           2
  intensity  =  ──────────────────── =  ──────────  flops/byte
                 d · sizeof(T) bytes      sizeof(T)
```

**Read it as:** arithmetic intensity is a constant that depends only on the
element type — 0.5 flops per byte for `float32`, 2.0 for `int8`.

- `sizeof(T)` — 4 for fp32, 2 for fp16/bf16, 1 for int8.
- Intensity is the x-axis of a roofline plot; anything below roughly 10
  flops/byte on a modern server core is **memory-bandwidth-bound**.

A modern socket does tens of flops per byte of DRAM bandwidth. At 0.5
flops/byte, a flat scan is nowhere near the compute roof. **Flat search is
a `memcpy` with some arithmetic hidden in it.**

> **Key idea.** The cost model for exact search is one division:
> `latency ≈ (N · d · sizeof(T)) / effective_bandwidth`. Everything else —
> AVX-512 versus AVX2, FMA versus mul+add, your language — is second-order
> until you have changed `sizeof(T)`.

### 6.2 The numbers, on 2026 hardware

Take a Graviton4 socket: 96 Neoverse V2 cores, 12× DDR5-5600, **537 GB/s
theoretical**, and assume a realistic 70% streaming efficiency = **375
GB/s** *(hardware specs as of September 2026; efficiency is a rule of
thumb, measure yours)*. For `d = 768`:

| dtype | bytes/vec | vectors/s scanned | 1M-corpus scan |
|---|---|---|---|
| fp32 | 3072 | 122 M | 8.2 ms |
| fp16 | 1536 | 244 M | 4.1 ms |
| int8 | 768 | 488 M | 2.0 ms |
| int4 | 384 | 977 M | 1.0 ms |
| binary | 96 | 3.9 G | 0.26 ms |

That last row is why binary quantisation is everywhere in 2026: a 1-bit
representation makes the scan **32× cheaper** than fp32 and turns the
distance kernel into `popcount(a XOR b)`, which every ISA does at one
instruction per 64 bits.

**Batching changes the regime entirely.** The table assumes one query per
pass. Batch `B` queries and you read the corpus once while reusing each
cache line `B` times: the problem becomes a matrix multiply
`Q (B×d) · Xᵀ (d×N)` and moves from bandwidth-bound to compute-bound.

```
   memory ceiling  (B = 1)  :  122 M pairs/s
   compute ceiling          :  ~7 G pairs/s
     (96 cores × 3 GHz × 64 flop/cycle × 60% eff.
      ÷ 1536 flop per (query,doc) pair at d=768)

   ⇒ batching ~60 queries saturates the FMA units.
     Below that you are wasting bandwidth you paid for.
```

**Read it as:** a single-query flat search wastes about 98% of your
compute; batch 64 queries and the same hardware does roughly 60× the work
in the same wall time.

Hence the most under-used optimisation in retrieval services:
**micro-batch your query traffic**. Ten milliseconds of queueing to
accumulate 64 queries can be a 50× throughput win — the same trade as GPU
inference batching, and as a bounded queue in front of a JDBC batch
insert.

### 6.3 Real published numbers

Nobody should take my arithmetic on faith. Three real measurements:

```
  VESPA, SPACEV-1B (Microsoft Bing), d=100, int8
  ═══════════════════════════════════════════════════════
  corpus              1,000,000,000 vectors ≈ 100 GB
  exact, 1 thread     ~15 s per query   → 6.7 GB/s/thread
  exact, 32 threads   sub-second        → ~110 GB/s
  HNSW M=16, ef=96    4 ms  @ recall@10 = 0.90
  speedup             ~3750×
```

6.7 GB/s is an ordinary streaming rate for one core and ~110 GB/s is an
ordinary fraction of a socket: §6.1's cost model predicts both without
knowing anything about Vespa.

```
  SCYLLADB VECTOR SEARCH, 10M × 768 (Cohere), cosine
  ═══════════════════════════════════════════════════════
  hardware      2 × r7g.2xlarge (8 vCPU, 64 GB) search
  no quantisation (f32)
  k = 10 :  12,840 QPS @ concurrency 100, p99 5.5 ms,
            recall 0.920
  k = 10 :   2,324 QPS, p99 14.6 ms, recall 0.992
  k = 100:   ~3,025 QPS, p99 7.8 ms,  recall 0.879
  index RAM (M=64) ≈ 49 GB
     (published May 2026)
```

Two things to notice. **Pushing recall 0.920 → 0.992 cost 5.5× the
throughput** — the recall–latency trade with a real exchange rate attached.
And `k = 10 → k = 100` cost 4× the throughput at *lower* recall: large `k`
is expensive and gets worse, which teams under-budget the moment they add
a re-ranker that wants 100 candidates.

```
  OPENSEARCH, Intel AVX-512 vs AVX2 (r7i, Sapphire Rapids)
  ═══════════════════════════════════════════════════════
  indexing throughput      up to +15%
  search throughput        up to +13%
  latency                  ~10% lower on average
  COHERE-1M fp32           +9% index, +7% QPS, −6% latency
  COHERE-1M SQfp16         +11% index, +10% QPS/latency
  ZMM registers process 16 floats/loop vs 8 for AVX2
```

**The most important number here is small on purpose.** Doubling SIMD
width from 256 to 512 bits bought **7–13%**, not 2×, because the kernel is
bandwidth-bound (§6.1) and widening the ALU does not widen DRAM. Anyone
promising a 2× speedup from wider vectors has not looked at a roofline.

### 6.4 When brute force is simply the right answer

The folklore says "over a million vectors you need an index." The honest
threshold depends on QPS and freshness, not just `N`:

| Condition | Verdict |
|---|---|
| N · d · sizeof(T) < L3 cache | brute force, always |
| N ≤ 10⁶, QPS ≤ 100, fp32 | brute force is fine |
| N ≤ 10⁷ with int8 + batching | brute force is often fine |
| Filter selectivity < 1% | brute force the filtered set |
| Writes ≫ reads (log ingest) | brute force; index build dominates |
| N ≥ 10⁸ or QPS ≥ 1000 | you need an index |

The filter row is the most common real mistake. For `WHERE tenant_id = 42
AND embedding <=> q` where tenant 42 has 8,000 rows, the exact scan is
8,000 × 768 × 4 B = 24 MB — **under a millisecond, L3-resident, zero recall
loss**. Running that through an HNSW graph built over 100 million rows is
slower *and* less accurate, because the traversal wanders through 99.99% of
nodes that fail the filter. That is the pathology pgvector 0.8.0's
`hnsw.iterative_scan` mitigates, and why every serious vector store now has
a **pre-filter cost model** that falls back to brute force below a
cardinality threshold.

> **Key idea.** "Do I need an ANN index?" is the wrong first question. The
> right one is: **what is the smallest set of vectors I am obliged to
> score?** Metadata filters, partition pruning, and tenant isolation often
> shrink that set below the point where any index earns its complexity.

### 6.5 Top-k selection is not free

The scan produces `N` scores; you need the best `k`. Naive approaches
dominate the profile at large `N`:

```
  BAD   PriorityQueue<float[]>, boxed
        → allocation per candidate, GC pressure,
          pointer chase per comparison

  OK    fixed float[k] max-heap, sift-down on beat
        → expected updates = k · H_N ≈ k · ln N
          for k=10, N=10⁶ : ≈ 138 heap operations
          out of 1,000,000 candidates

  BEST  broadcast the current k-th best into a SIMD
        register, compare 16 lanes at once, branch
        only when the movemask is non-zero
        → ~138 taken branches in 10⁶ iterations,
          i.e. the branch predictor is always right
```

**Read it as:** if you scan candidates in random order, the running top-`k`
threshold improves only about `k · ln(N)` times, so the selection logic
should be a *predictably-not-taken branch*, not a data structure.

- `H_N` — the `N`-th harmonic number, `≈ ln N`; the expected number of
  times a running maximum is updated over `N` random values.

At `k = 100` and above, heap maintenance starts to matter and a two-pass
approach (scan with a threshold, collect survivors, sort) wins. That is
part of why the ScyllaDB `k=100` numbers in §6.3 are 4× worse than `k=10`.

> **Java dev note.** The JVM story here is better than its reputation, and
> current *as of September 2026*: the Vector API is at its **eleventh
> incubation in JDK 26** (JEP 529, released March 2026) with a twelfth
> queued (JEP 537), and it stays in incubation until Project Valhalla value
> classes reach preview — realistically JDK 27 or 28. Lucene ships a
> `VectorizationProvider` that uses `jdk.incubator.vector` when the module
> is present at runtime and falls back to scalar otherwise; that is the
> pattern to copy. Practical rules: use `float[]`, never `Float[]` or
> `List<Float>`; keep vectors in one flat `float[]` of length `N·d` rather
> than `float[N][d]` so the scan is one sequential stream instead of `N`
> pointer dereferences; prefer `Math.fma` where it intrinsifies; use
> `MemorySegment` (finalised FFM API) for off-heap corpora so a 40 GB index
> does not live in the GC-managed heap. If you benchmark this, use JMH with
> a `Blackhole` — a naive loop over a dot product is the single most
> commonly dead-code-eliminated microbenchmark in the ecosystem.

---

## 7. Space partitioning, and the exact reason it dies

### 7.1 The k-d tree, and the one-line refutation

A k-d tree splits on one axis at each level, recursing to depth
`log₂(N/L)` for leaf size `L`. Search descends to the leaf containing `q`,
then **backtracks**: it revisits a sibling subtree only if the hypersphere
of radius "current best distance" crosses the splitting hyperplane.

```
      2D: the pruning test works
      ┌───────────┬───────────┐
      │           │           │
      │     ·     │  ·        │
      │        ┌──┼───┐       │
      │      · │ q│(r)│  ·    │   ball stays inside
      │        └──┼───┘       │   one cell → sibling
      ├───────────┼───────────┤   subtrees pruned
      │   ·       │      ·    │
      │           │  ·        │
      └───────────┴───────────┘
```

Now the refutation, which is arithmetic, not intuition:

```
  A root-to-leaf path has depth   log₂(N / L)

  N = 10⁶ , L = 32  →  depth ≈ 15
  the tree therefore tests at most 15 coordinates
  on any path.

  d = 768  ⇒  753 of your 768 dimensions are NEVER
              SPLIT on that path.
```

**Read it as:** a k-d tree over a million points can only make about
fifteen decisions before it runs out of tree, so it partitions a
15-dimensional shadow of your 768-dimensional data and is structurally
blind to the rest.

Two points that differ hugely in dimensions 16–768 but agree on the fifteen
split dimensions land in the same leaf; two near-identical points that
straddle one boundary land in different leaves. Both errors force
backtracking, and backtracking is unbounded.

### 7.2 Measured: the fraction of the corpus a k-d tree examines

I implemented a plain median-split k-d tree (leaf size 32, split on the
widest-spread dimension — the standard, and better than round-robin),
20,000 uniform points, exact 1-NN with correct backtracking, 60 queries.
Counting points actually examined:

| d | points examined/query | as % of N |
|---|---|---|
| 2 | 28 | 0.1% |
| 4 | 106 | 0.5% |
| 8 | 1,242 | 6.2% |
| 16 | 19,893 | **99.5%** |
| 32 | 20,000 | 100.0% |
| 128 | 20,000 | 100.0% |
| 256 | 20,000 | 100.0% |

**At sixteen dimensions the k-d tree has already given up.** Not at 768,
not at 128 — at **16**. And when it examines 100% of the points it is not
merely equal to brute force, it is **five to ten times worse**, because it
reaches them through a recursive traversal with unpredictable branches and
random memory access instead of a linear SIMD stream.

```
  WHY 100% VISITED IS WORSE THAN A FLAT SCAN
  ═══════════════════════════════════════════════════════
   flat scan       │ sequential, prefetcher wins,
                   │ 16 lanes/instruction, no branches
                   │        ~6.7 GB/s per core
                   │
   kd-tree at 100% │ recursion, stack frames,
                   │ mispredicted branch per node,
                   │ cache miss per leaf
                   │        ~0.7–1.5 GB/s per core
```

This is Weber, Schek and Blott (VLDB 1998): above roughly ten dimensions
**every** partitioning scheme degenerates to a sequential scan, so you may
as well do the sequential scan well. That was their VA-file proposal, and
thirty years later it is exactly the argument for quantised flat scans.

### 7.3 Ball trees, VP-trees, and the metric-pruning bound

Metric trees do not split on axes; they bound regions by balls and prune
with the triangle inequality:

```
  If  dist(q, c) − r  >  τ   then no point in the ball
  can beat the current best.

    c — the ball's centre
    r — the ball's radius
    τ — (tau) the current k-th best distance so far
```

**Read it as:** if the closest that any point in this ball could possibly
be is still worse than what you already have, skip the whole ball.

A better bound than the k-d tree's — it is what VP-trees and FAISS's
coarse-quantiser bounds use. Concentration kills it anyway:

```
  From §5.2, at d = 768 on uniform data:
       D_min / E[D]  =  0.9185
  So τ ≈ 0.92 · E[D], and for the bound to fire:

       dist(q,c) − r  >  0.92 · E[D]

  But dist(q,c) ≈ E[D] for essentially every centre,
  so the ball is prunable only if

       r  <  0.08 · E[D]

  — a ball tight enough to contain almost nothing.
```

**Read it as:** with 8% contrast, only balls whose radius is under 8% of a
typical distance can ever be pruned — and in high dimension a ball holding
a meaningful number of points is never that tight. The bound is correct;
it just never fires. That is metric indexing in high dimension in one
line: **not wrong, merely useless**.

### 7.4 What survives, and why it is in doc 13

Partitioning is not dead — it is demoted from *exact* pruning to
*approximate* candidate generation. IVF (inverted file) does exactly this:
run k-means to get `nlist` centroids, assign every vector to its nearest,
and at query time visit only the `nprobe` nearest centroids' lists.

```
   k-d tree                     IVF
   ─────────                    ───
   partition to prune           partition to *guess*
   exact, with backtracking     approximate, no backtrack
   bound must be provable       bound may be wrong
   fails at d ≈ 16              works at d = 1536
   visits 100% of points        visits nprobe/nlist
```

IVF **abandons correctness on purpose** and buys a tunable knob (`nprobe`)
in exchange — the same bargain as every sketch in Part 1: give up exactness
by a controllable amount, get back a resource you could not otherwise buy.
Doc 13 takes it from here.

---

## 8. The recall–latency–memory budget, made quantitative

### 8.1 The universal cost identity

Every ANN index obeys one identity, and it is worth memorising:

```
   query_time  ≈   candidates_scored  ×  cost_per_score
                 + traversal_overhead
                 + selection_overhead

   recall      =   monotone_increasing( candidates_scored )
```

**Read it as:** an index's job is to make `candidates_scored` small while
keeping the true top-`k` inside that candidate set, and every tuning knob
you will ever touch (`ef_search`, `nprobe`, `search_list_size`, `L`) is a
direct dial on `candidates_scored`.

- `cost_per_score` — set by `d` and `sizeof(T)`; quantisation attacks this.
- `candidates_scored` — set by the index structure; graphs and IVF attack
  this.
- The two are **independent axes**, which is why IVF-**PQ** (attack both)
  beats either alone.

### 8.2 The memory column, per vector

Budget planning is arithmetic. Here is what one vector costs, resident, at
`d = 1024` *(as of September 2026)*:

| representation | bytes/vec | 100M corpus | typical recall@10 |
|---|---|---|---|
| fp32 flat | 4,096 | 410 GB | 1.000 (exact) |
| fp16 flat | 2,048 | 205 GB | ~0.999 |
| int8 SQ flat | 1,024 | 102 GB | 0.98–0.99 |
| 4-bit SQ | 512 | 51 GB | 0.90–0.97 |
| 1-bit + rerank | 128 | 13 GB | 0.90–0.98 |

Add the index overhead on top of the vector bytes:

| index | extra bytes/vec | note |
|---|---|---|
| flat | 0 | nothing to store |
| IVF | ~8 | one list-id + offset |
| HNSW, M=16 | ~128–160 | `M·2` edges at layer 0 |
| HNSW, M=64 | ~520–620 | ScyllaDB's 49 GB for 10M×768 |
| DiskANN | ~0 RAM | graph on SSD, PQ codes in RAM |

**The worked budget.** 100M vectors at `d = 1024`, target recall@10 ≥ 0.95,
p99 ≤ 20 ms, one machine:

```
  Option A  fp32 flat, HNSW M=32
    vectors 410 GB + graph 26 GB   = 436 GB   ✗
    needs an x2iedn-class box; ~7× the cost

  Option B  int8 SQ, HNSW M=32
    vectors 102 GB + graph 26 GB   = 128 GB   ✓
    fits r8g.4xlarge-ish; recall ~0.97

  Option C  1-bit + int8 rerank, HNSW M=16
    binary 13 GB + graph 13 GB     =  26 GB
    + int8 rerank set on SSD
    recall ~0.95, cheapest, most tuning

  Option D  DiskANN, PQ 64 B in RAM
    RAM 6.4 GB + graph/full vecs on NVMe
    recall ~0.95, latency dominated by
    SSD random reads (~4–8 per query)
```

**Read it as:** one recall target, reachable at 436 GB, 128 GB, 26 GB or
6.4 GB of RAM — the difference is entirely how much precision you spend per
vector and how many SSD round-trips you accept. Docs 13 and 14 populate
these rows.

### 8.3 The frame in one diagram

```
  ┌──────────────────────────────────────────────────┐
  │  THE ONLY FOUR LEVERS                            │
  ├──────────────────────────────────────────────────┤
  │                                                  │
  │  1. fewer candidates    ← index structure        │
  │     IVF nprobe, HNSW ef, DiskANN L               │
  │     ↓ latency   ↓ recall   ─ memory              │
  │                                                  │
  │  2. cheaper candidates  ← quantisation           │
  │     fp16, int8 SQ, PQ, binary                    │
  │     ↓ latency   ↓ recall   ↓ memory              │
  │                                                  │
  │  3. fewer dimensions    ← MRL truncation, PCA    │
  │     3072 → 768, OPQ rotation                     │
  │     ↓ latency   ↓ recall   ↓ memory              │
  │                                                  │
  │  4. smaller corpus      ← filters, partitions,   │
  │     tenant sharding, time windows                │
  │     ↓ latency   ─ recall   ─ memory   ← FREE     │
  │                                                  │
  └──────────────────────────────────────────────────┘
    Lever 4 is free and is the one teams skip.
```

---

## 9. Benchmarking ANN honestly

This is the section that will save you the most money, because almost every
published ANN number — vendor blog, arXiv paper, your own notebook — is
measured under conditions that do not hold in your service.

### 9.1 Ground truth is a thing you compute, not a thing you have

Recall is defined against `T(q)`, the true top-`k`. There is exactly one
way to get it: **exhaustive scan of the same base set with the same
distance function**. Four rules, all of which get broken:

```
  1. SAME BASE SET. Delete 3% of rows after computing
     ground truth and your recall ceiling is no longer
     1.0 — you will chase a phantom bug for a week.

  2. SAME METRIC AND NORMALISATION. Ground truth in
     cosine, index in inner product, un-normalised
     vectors → you are measuring §4.5, not your index.

  3. HIGHER PRECISION THAN THE INDEX. fp32 (or fp64)
     ground truth even for an int8 index; otherwise you
     measure agreement between two lossy things.

  4. STORE DISTANCES, NOT JUST IDS. You need them for
     ties (below) and for distance-ratio metrics.
```

**The tie problem.** If positions `k` and `k+1` differ in the 7th decimal —
extremely common with normalised embeddings and duplicated documents — then
"the" ground truth is arbitrary, and an index returning the *other*
equally-good item is scored as a miss. Score against the distance, not the
identity:

```
                      | { y ∈ A(q) : dist(q,y) ≤ dist(q, x_k) + ε } |
  tie-aware recall = ────────────────────────────────────────────────
                                          k
```

**Read it as:** count a returned item as correct if it is at least as close
as the true `k`-th neighbour, up to a tolerance, rather than requiring its
id to appear in the ground-truth list.

- `x_k` — the true `k`-th nearest neighbour.
- `ε` — a tolerance; `1e-6` on normalised fp32 data is a sane default.

On corpora with exact duplicates — every real web corpus, see doc
[07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md) —
id-based recall under-reports by several points. A benchmark bug, not an
index defect.

### 9.2 A worked recall computation, with the traps in it

Ten documents, `k = 5`. Ground truth from an exhaustive fp32 scan:

| rank | id | dist |
|---|---|---|
| 1 | D7 | 0.1120 |
| 2 | D2 | 0.2400 |
| 3 | D9 | 0.3105 |
| 4 | D4 | 0.3106 |
| 5 | D1 | 0.4400 |

The index (HNSW, `ef_search = 8`) returns `{ D7, D2, D4, D5, D1 }` with
`dist(D5) = 0.4401`.

```
  id-based recall@5
    A ∩ T = {D7, D2, D4, D1}    →  4 / 5 = 0.80

  tie-aware recall@5  (ε = 1e-3, threshold 0.4400)
    D7 0.1120 ✓   D2 0.2400 ✓   D4 0.3106 ✓
    D5 0.4401 ✓ (inside ε)      D1 0.4400 ✓
                                →  5 / 5 = 1.00
```

**Read it as:** the index missed `D9` and returned `D5`, but `D9` and `D4`
differ by 0.0001 and so do `D5` and `D1`. The "20% recall loss" is entirely
floating-point noise on near-ties, and a user could not tell the two result
sets apart.

Both numbers are defensible. **Report both, or report the one you chose and
say which** — a benchmark reporting 0.80 and a vendor reporting 1.00 can be
describing the identical index.

### 9.3 The twelve ways ANN benchmarks mislead

| # | The practice | What it hides |
|---|---|---|
| 1 | Uniform random vectors | §5.4 — no index can work; measures your kernel only |
| 2 | Queries sampled from the base set | Query is *in* the index; recall is inflated |
| 3 | N = 1M as a proxy for N = 100M | Recall degrades with `N` at fixed `ef` |
| 4 | No metadata filters | The 1%-selectivity cliff (§6.4) |
| 5 | Single-thread QPS reported as capacity | Ignores memory-bandwidth contention |
| 6 | Client is the bottleneck | Measures your Python loop, not the server |
| 7 | Batched queries, per-query latency quoted | §6.2 — 60× gap between the regimes |
| 8 | Build time and RAM omitted | The two costs you actually pay monthly |
| 9 | Static corpus, no deletes | Graph degradation under churn |
| 10 | `ef_search` set below `k` | Structurally cannot reach recall 1.0 |
| 11 | Mean recall only | Hides antihub queries at p1 (§5.5) |
| 12 | Warm page cache after 3 warmup runs | Cold-start p99 on an SSD-backed index |

Four of these deserve expansion because they are the expensive ones.

**#2, in-distribution versus out-of-distribution queries.** The default
`ann-benchmarks` protocol holds out queries from the same corpus, encoded
by the same model. Production is not like that: in RAG, the corpus is
*passages* and the query is a *question*, often through an asymmetric
encoder with different query and document prefixes. Those query vectors
land in a different region of the sphere than any document vector. This is
"OOD" and it is hard enough that the NeurIPS'23 Big-ANN challenge made it
a dedicated track alongside sparse, filtered and streaming — the first
Big-ANN competition to move away from pure billion-scale scaling *(results
published in the NeurIPS 2025 Datasets and Benchmarks track)*.

```
  RECALL COLLAPSE PATTERN  (the shape, not one dataset)
  ═══════════════════════════════════════════════════════
  held-out queries, same encoder      recall@10 ≈ 0.97
  + real questions (asymmetric)       recall@10 ≈ 0.90
  + 1% selectivity tenant filter      recall@10 ≈ 0.79
  + 100M instead of 1M, same ef       recall@10 ≈ 0.71
  ───────────────────────────────────────────────────────
  Every step is real; none of them is the index's fault.
  All four were absent from the benchmark.
```

**#6, the client is the bottleneck.** A published investigation of
`ann-benchmarks` DBMS results found that after fixing methodological
issues, pgvector's reported QPS improved by roughly **20×** — the harness,
not the database, had been the limiter. Rule: **prove your client can
saturate a trivial endpoint at 10× your target QPS** before you trust any
server number.

**#10, `ef_search < k`.** HNSW's candidate list has size `ef`; with
`ef = k` the search has no slack to explore and recall saturates below 1.0
however good the graph is. Use `ef_search ≥ 2k`, often `4k–10k` for high
recall. "Graph indexes cap out at 0.93" is a config, not a finding.

**#11, the recall distribution.** Report p1 and p10 of the per-query recall
distribution, not just the mean. Section 5.5 measured that ~9.6% of an
embedding-like corpus is in nobody's top-10, and antihub queries are
precisely the ones a graph index fails.

```
  MEAN RECALL 0.95 CAN MEAN EITHER OF THESE
  ═══════════════════════════════════════════════════════
   A) every query returns 9.5 of 10          ← benign
   B) 95% of queries perfect, 5% return 0    ← a bug
   Antihubs, OOD queries and filter interactions all
   produce B. Only B has angry users. A mean hides it.
```

### 9.4 The protocol you should actually run

```
  ┌─ 0. FREEZE ────────────────────────────────────────┐
  │  base set (ids + hash), query set, encoder version │
  │  normalisation, metric — all pinned and recorded   │
  └──────────────────────┬─────────────────────────────┘
  ┌─ 1. GROUND TRUTH ────▼─────────────────────────────┐
  │  exhaustive fp32 scan; store ids AND distances     │
  │  for the largest k you will test. Cost it with §6. │
  └──────────────────────┬─────────────────────────────┘
  ┌─ 2. SWEEP ───────────▼─────────────────────────────┐
  │  vary ONE knob (ef_search / nprobe) across         │
  │  recall 0.70 → 0.999; at each point record recall  │
  │  mean/p10/p1, QPS, p50/p99, RSS, cache-hit rate    │
  └──────────────────────┬─────────────────────────────┘
  ┌─ 3. REALISM PASSES ──▼─────────────────────────────┐
  │  repeat with (a) production query distribution,    │
  │  (b) production filter selectivity, (c) real       │
  │  concurrency, (d) after churning 10% of rows       │
  └──────────────────────┬─────────────────────────────┘
  ┌─ 4. REPORT ──────────▼─────────────────────────────┐
  │  a recall-vs-QPS CURVE + build time + peak/steady  │
  │  RAM. Never a single point.                        │
  └────────────────────────────────────────────────────┘
```

> **Key idea.** A single (recall, QPS) pair is not a result — it is one
> point on a curve, chosen by whoever is selling you something. **Always
> demand the curve.** Two indexes routinely cross: A beats B below recall
> 0.9 and loses above it, so "which is faster" has no answer until you fix
> the recall you need.

### 9.5 Debugging recipe: "recall dropped, what do I check?"

```
  recall regressed
        │
        ├─ did the corpus change?
        │     └─ yes → recompute ground truth. Stale GT
        │              is the #1 cause. STOP.
        │
        ├─ is it uniform across queries, or a tail?
        │     ├─ uniform  → a knob moved (ef, nprobe,
        │     │             quantisation level) or the
        │     │             build params changed
        │     └─ tail only → filters, OOD queries, or
        │                    antihubs (§5.5). Bucket the
        │                    failing queries and look at
        │                    their ground-truth distances
        │
        ├─ is the metric still the same?
        │     └─ check normalisation at ingest. A model
        │        swap that stops emitting unit vectors
        │        turns cosine into MIPS silently (§4.5).
        │        Symptom: a few doc ids dominate results.
        │
        ├─ did k or ef change relative to each other?
        │     └─ ef_search < 2k caps recall structurally
        │
        └─ is the index actually being used?
              └─ EXPLAIN the query. A filter, an ORDER BY
                 on a different expression, or a type cast
                 silently disables the index scan and you
                 get exact-but-slow, or worse, a plan that
                 LIMITs before it ranks.
```

**The one-command sanity check.** Before debugging an index, query with a
vector that *is* in the corpus. Top-1 must be that vector at distance 0
(similarity 1.0). If it is not, stop — you have a normalisation, metric or
ingest bug and no amount of `ef_search` will fix it. Under inner product
this check fails *by design* (§4.4), which is itself a useful way to detect
that you are on `vector_ip_ops` when you thought you were on cosine.

### 9.6 Datasets worth using, as of September 2026

| dataset | N × d | why it is interesting |
|---|---|---|
| SIFT1M | 1M × 128 | easy, low LID; a sanity floor |
| GIST1M | 1M × 960 | hard, high LID; separates indexes |
| GloVe-100 | 1.2M × 100 | angular, heavy hubness |
| Deep1B / SPACEV1B | 1B × 96/100 | real billion-scale, int8 |
| Cohere Wikipedia | 35M × 768 | modern encoder, realistic |
| MS MARCO + real queries | 8.8M × 768 | the only OOD-honest option |

Never benchmark on one. SIFT1M flatters everything; GIST1M and an OOD set
are where index families actually separate.

> **Java dev note.** This is JMH discipline transplanted. Warm up until C2
> has compiled the hot loop and Lucene's `VectorizationProvider` has
> resolved `jdk.incubator.vector`; use a `Blackhole` so the dot product is
> not eliminated; run with `-XX:+AlwaysPreTouch` so you are not measuring
> page faults. And watch GC: a 40 GB on-heap `float[][]` produces 200 ms
> G1 pauses that masquerade as an ANN "p99 recall problem" until a JFR
> recording shows they are collections. Move the corpus off-heap with
> `MemorySegment` and the mystery evaporates.

---

## 10. In the real world

### 10.1 What ships, and at which version

*(all versions verified September 2026)*

| system | version | vector-relevant state |
|---|---|---|
| FAISS | 1.14.3 (Jun 2026) | AVX-512 + ARM SVE + RISC-V RVV kernels; RaBitQ; Metal backend |
| pgvector | 0.8.6 (Jul 2026) | 4 types (`vector`, `halfvec`, `bit`, `sparsevec`); iterative scans |
| Lucene | 10.5.1 (Aug 2026) | `Lucene104ScalarQuantized*` formats at 1/2/4/7/8 bits |
| Vespa | current | HNSW + exact fallback; SPACEV-1B published |
| ScyllaDB | 2026.x | 10M×768 benchmark published May 2026 |

Two rows encode this document's whole argument. **Lucene 10.4.0 (Feb
2026)** shipped a quantised vector format at 1/2/4/7/8 bits and reported
that 2-bit quantisation now beats the *older* format's 4-bit recall — lever
2 from §8.3, moving the recall-versus-bytes curve rather than moving along
it. **pgvector 0.8.0's iterative scans** are lever 4: when a filter throws
away too many candidates, keep pulling from the index instead of returning
a short list — the fix for §6.4's over-filtering cliff.

### 10.2 Default metrics, and what they assume

| system | default op / metric | assumes |
|---|---|---|
| pgvector | `<->` L2 | you chose deliberately |
| Lucene / ES | `DOT_PRODUCT` | **vectors are unit length** |
| FAISS | `METRIC_L2` | you chose deliberately |
| Qdrant | `Cosine` | normalises on ingest for you |
| Milvus | `COSINE`/`IP` | `IP` assumes normalised |

Lucene's `DOT_PRODUCT` historically **required** unit-length vectors and
rejected others, precisely because its maintainers understood §4.5; Qdrant
normalises for you when you declare `Cosine`. The systems that silently
accept unnormalised vectors under an inner-product metric are the ones
where the norm-dominance bug ships to production.

### 10.3 A config that reflects everything above

```
  -- pgvector 0.8.6, 20M rows, d = 1024, RAG workload
  CREATE TABLE chunk (
    id        bigint primary key,
    tenant_id int not null,
    embedding halfvec(1024) not null   -- lever 2: fp16
  );

  -- normalise at INGEST, not at query time (§4.2)
  -- then cosine and L2 and IP all agree, and we use
  -- the cheapest operator class available.

  CREATE INDEX ON chunk
    USING hnsw (embedding halfvec_cosine_ops)
    WITH (m = 16, ef_construction = 128);

  -- lever 4: partition by tenant so most queries never
  -- see the other 19.9M rows at all.

  SET hnsw.ef_search = 80;         -- ≥ 2k for k = 10..40
  SET hnsw.iterative_scan = relaxed_order;
  SET hnsw.max_scan_tuples = 40000;
```

Three deliberate choices: `halfvec` halves the bytes for a recall cost
under 0.1%; `ef_search = 80` respects §9.3's `≥ 2k` rule; `iterative_scan`
handles the filtered-recall cliff instead of pretending it does not exist.

---

## 11. Why not the alternatives

### 11.1 "Just reduce the dimensionality first"

The Johnson–Lindenstrauss lemma says a random linear map into `k`
dimensions preserves all pairwise distances among `n` points within a
factor `(1 ± ε)` provided:

```
              c · ln n
      k   ≥   ────────           (c ≈ 8 for the usual proof)
                 ε²
```

**Read it as:** the target dimension you need depends on the *logarithm of
the number of points* and the *square of the accuracy you want* — and not
at all on the dimension you started from.

- `n` — number of points; `ε` — the distortion you will tolerate.

Now put numbers in it, for `n = 10⁶`:

| ε | required k | verdict for d = 768 |
|---|---|---|
| 0.05 | 44,200 | far worse than the original |
| 0.10 | 11,050 | worse than the original |
| 0.25 | 1,767 | still worse |
| 0.50 | 442 | helps, but ±50% distortion |

**JL is a worst-case, data-oblivious bound, and at realistic accuracies it
asks for more dimensions than you had.** A beautiful theorem; a bad product
decision on its own.

What works is **data-dependent** reduction — PCA, OPQ's learned rotation,
or Matryoshka truncation where the model was trained so the first `m`
coordinates are themselves a valid embedding. These exploit exactly the
structure §5.4 measured: low intrinsic dimension. Truncating a 3072-dim MRL
embedding to 768 typically costs 1–3 points of retrieval quality for a 4×
saving; truncating a *non*-MRL embedding to 768 destroys it. The difference
is training, not geometry.

### 11.2 "Use LSH, like doc 07"

LSH has the guarantee — `ρ = 1/c²` for angular distance, provable
sublinear query time. Graph indexes have none. Graph indexes win anyway,
by a wide margin, at every recall level people actually operate at.

| | LSH | Graph (HNSW/Vamana) |
|---|---|---|
| Guarantee | provable `c`-ANN | none |
| Recall 0.95 cost | many tables, huge RAM | `ef ≈ 100`, modest RAM |
| Data-adaptive | no — oblivious hashes | yes — learns the manifold |
| Streaming inserts | trivial | needs care |
| Where it still wins | dedup, set similarity, sketching | dense k-NN |

The reason is §5.4 again: LSH's guarantee is worst-case over *all* inputs
and must therefore be pessimistic, while a graph built from the data adapts
to the manifold and beats the worst case by orders of magnitude. LSH stays
the right tool where doc 07 uses it — near-duplicate detection over sets,
where the operation is a shuffle-join, not a top-k ranking.

### 11.3 "Put it on a GPU and brute-force everything"

Sometimes correct. A 2026-class accelerator has 3–8 TB/s of HBM bandwidth,
an order of magnitude above a CPU socket, so §6.1's model puts a GPU flat
scan at 10–20× a CPU flat scan. A 10M × 768 int8 corpus is 7.7 GB, fits in
HBM, and is a genuinely viable **exact** system at high QPS — recall 1.0,
nothing to build, tune, or rebuild.

It collapses the moment the corpus exceeds HBM, because you are then
streaming over PCIe at ~60 GB/s and are worse off than the CPU. **GPU
brute force is excellent while the corpus fits in HBM and terrible one
byte later** — the cliff, not the throughput, is what makes it a niche.

### 11.4 "Our relational database can do this with a filter"

It can, and §6.4 says that is often right. The failure mode is the mirror
image: an HNSW index on a table where 99% of queries are tightly filtered,
where the planner either ignores the index (exact, slow, correct) or uses
it and over-filters (fast, wrong). That decision is a cardinality
estimate, which is what a planner is for — give it good statistics on the
filter columns rather than hinting the vector index into every plan.

---

## 12. Summary: what you should now be able to explain

- [ ] Why exact k-NN cost is `N·d·sizeof(T) / bandwidth` and not a
      function of your algorithm.
- [ ] Why `‖a−b‖² = ‖a‖² + ‖b‖² − 2a·b` makes cosine, L2 and inner product
      the same ranking **on normalised vectors** — so you normalise at
      ingest and use inner product.
- [ ] Which metric axioms inner product violates, and the concrete
      consequence: `q·q` is not maximal, so a point is not its own nearest
      neighbour, so greedy descent and triangle-inequality pruning lose
      their proofs.
- [ ] The measured consequence: a 0.25 log-norm spread turns 100,000
      documents into ~1,050 distinct MIPS winners, 73% of them from the
      top 1% by norm.
- [ ] Why concentration is `sd/mean ∝ 1/√d`, giving 8.9% contrast at
      `d = 768` on uniform data — and why clustered data holds 6.2×
      contrast at `d = 1536`, which is why ANN works at all.
- [ ] Why a k-d tree examines 99.5% of the corpus at `d = 16`: a
      root-to-leaf path is only `log₂(N/L)` splits long, so it tests
      fifteen of your seven hundred dimensions.
- [ ] Why AVX-512 buys 7–13% over AVX2 on a distance scan, not 2×, and why
      batching 64 queries can be a 50× throughput win.
- [ ] The four levers — fewer candidates, cheaper candidates, fewer
      dimensions, smaller corpus — and that the fourth is free.
- [ ] Twelve ways an ANN benchmark misleads; id-based versus tie-aware
      recall@k; and why you demand a recall-versus-QPS *curve*, never a
      point.

**Next:** [Approximate Nearest Neighbour Indexes](13-Approximate-Nearest-Neighbour-Indexes.md)
takes the four levers and builds the machines — IVF's coarse quantiser,
HNSW's navigable small world, Vamana/DiskANN's `alpha` pruning — and shows
which region of §3's triangle each occupies, with the same insistence on
measured numbers.

Sideways: doc
[07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
for the set-similarity half of this problem, and doc
[15](15-Inverted-Indexes-and-Top-k.md) for the lexical half — hybrid
retrieval is the two fused, and it inherits every trade-off in §8.

---

## References

**Foundational**

- Beyer, Goldstein, Ramakrishnan, Shaft. *When is "nearest neighbor"
  meaningful?* ICDT 1999. The concentration result behind §5.
- Weber, Schek, Blott. *A quantitative analysis and performance study for
  similarity-search methods in high-dimensional spaces.* VLDB 1998. The
  VA-file, and the proof that partitioning degenerates past ~10 dims.
- Aggarwal, Hinneburg, Keim. *On the surprising behavior of distance
  metrics in high dimensional space.* ICDT 2001.
- Bentley. *Multidimensional binary search trees.* CACM 1975. The k-d tree.
- Johnson, Lindenstrauss. *Extensions of Lipschitz mappings into a Hilbert
  space.* 1984. The `k ≥ c·ln(n)/ε²` bound in §11.1.
- Indyk, Motwani. *Approximate nearest neighbors: towards removing the
  curse of dimensionality.* STOC 1998.
- Radovanović, Nanopoulos, Ivanović. *Hubs in space.* JMLR 11 (2010).
- Amsaleg et al. *Estimating local intrinsic dimensionality.* KDD 2015.

**Inner product / MIPS**

- Shrivastava, Li. *Asymmetric LSH (ALSH) for sublinear time MIPS.* NIPS
  2014. arXiv:1405.5869.
- Neyshabur, Srebro. *On symmetric and asymmetric LSHs for inner product
  search.* ICML 2015.
- Bachrach et al. *Speeding up the Xbox recommender system using a
  Euclidean transformation for inner-product spaces.* RecSys 2014.
- Morozov, Babenko. *Non-metric similarity graphs for MIPS.* NeurIPS 2018.
  The ip-NSW graph FAISS and pgvector effectively rely on.
- Chen et al. *Maximum inner product is query-scaled nearest neighbor.*
  PVLDB vol. 18 (2025).

**Benchmarks and systems** *(verified September 2026)*

- Aumüller, Bernhardsson, Faithfull. *ANN-Benchmarks.* Information Systems
  2020 — the harness everyone quotes, with §9.3's caveats.
- Simhadri et al. *Results of the Big ANN: NeurIPS'23 competition.*
  NeurIPS 2025 Datasets and Benchmarks track. Sparse, filtered,
  out-of-distribution and streaming tracks at 10M scale.
- FAISS 1.14.3 (June 2026) changelog — AVX-512, ARM SVE and RISC-V RVV
  distance kernels, RaBitQ FastScan, Metal backend.
- pgvector 0.8.6 (July 2026) changelog; iterative scans landed in 0.8.0.
- Apache Lucene 10.4.0 (Feb 2026) and 10.5.1 (Aug 2026) release notes —
  `Lucene104ScalarQuantizedVectorsFormat` at 1/2/4/7/8 bits.
- Vespa. *Billion-scale vector search — part two.* SPACEV-1B, 1B × 100
  int8: exact ≈ 15 s single-thread; HNSW `M=16, ef=96` at 4 ms, recall 0.90.
- ScyllaDB. *Vector search benchmark: 10M vectors.* May 2026. 10M × 768
  Cohere, cosine, 12,840 QPS at recall 0.920.
- OpenSearch. *Boost vector search performance with Intel AVX-512.* Up to
  +13% search throughput over AVX2 on r7i.
- AWS Graviton4 (96 Neoverse V2, 12× DDR5-5600, ~537 GB/s); Graviton5
  R9g/M9g (DDR5-8800, up to 192 vCPU), GA August 2026.
- OpenJDK JEP 529 *Vector API (Eleventh Incubator)*, JDK 26 (March 2026);
  JEP 537, twelfth incubator.

**Measured in this document.** Every simulation in §4.5, §5.2, §5.4, §5.5
and §7.2 was computed directly (NumPy, 20k–100k points, exact distances)
rather than quoted, so the constants reproduce: relative spread `0.5916/√d`
on the unit cube; contrast 1.089 at `d = 768` uniform versus 6.22
clustered; a k-d tree visiting 99.5% of points at `d = 16`; and 1,032
distinct MIPS winners out of 100,000 documents at `d = 128`.