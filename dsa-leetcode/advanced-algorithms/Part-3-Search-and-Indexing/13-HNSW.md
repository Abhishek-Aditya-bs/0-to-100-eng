# HNSW: Hierarchical Navigable Small World Graphs

> **Where this sits.** Thirteenth document in **Advanced-Algorithms**, second
> in **Part 3 (Search and Indexing)**. Doc
> [12](12-Vector-Search-Foundations.md) proved that exact k-NN is a
> bandwidth-bound scan of your whole corpus and reduced every index to four
> levers: fewer candidates, cheaper candidates, fewer dimensions, smaller
> corpus. This doc builds the machine that pulls the **first** lever harder
> than anything else known — a graph you walk instead of a list you scan.
>
> You will get: the small-world phenomenon derived to the point where you
> can say *why* greedy routing terminates in a logarithmic number of hops
> and *when* it does not; the layer structure with its exponentially
> decaying occupancy, drawn and then **measured** over a million nodes; the
> neighbour-selection heuristic that is the single detail separating HNSW
> from every proximity graph that came before it, with a measured ablation
> showing it is worth **12 recall points at identical query cost**; `M`,
> `efConstruction` and `efSearch` on a real 12-point tuning grid; a memory
> formula accurate to **0.1 bytes per vector** against a real index; the
> deletion story with a churn experiment that shows recall rotting from
> 0.997 to 0.936 over ten update rounds on a corpus that never changed
> size; and filtered search, where post-filtering is measured collapsing to
> **recall 0.087**.
>
> **Punchline:** HNSW is a skip list whose "next pointers" are chosen by a
> diversity heuristic instead of by distance. The skip list gives you the
> logarithms; the heuristic gives you the recall; and the fact that neither
> mechanism knows how to *remove* a node is the reason your vector database
> has a compaction thread.

---

## 1. The felt problem: a graph-shaped hole

Doc 12 ended with an uncomfortable arithmetic. One hundred million
1024-dimensional `float32` vectors is 409.6 GB; a single exact query is a
full pass over it. Every index in this Part exists to avoid that pass. The
obvious way to avoid it is to **precompute who is near whom** and then
follow those links at query time instead of scanning.

That instinct produces the **k-NN graph**: one node per vector, an edge
from each node to its `k` nearest neighbours. Search becomes hill
climbing — start somewhere, walk to whichever neighbour is closer to the
query, repeat until no neighbour improves. It is a beautiful idea and it
does not work. Three reasons, and each one is a section of this document.

```
  WHY THE NAIVE k-NN GRAPH FAILS
  ══════════════════════════════════════════════════════

  1. LOCAL MINIMA
     All edges are short. Greedy descent halts in the
     first basin it enters. Recall depends on where you
     started, which is not a property you can tune.

         start                    query
           ●───●───●        ✕      ★
                    ╲
                     ● ← no neighbour is closer.
                       Stop. Answer is 40% wrong.

  2. NO WAY IN
     With N = 10^8 and k = 32, two random nodes are
     ~10^6 hops apart along short edges. The graph is
     connected but not *navigable*.

  3. BUILDING IT COSTS WHAT YOU WERE AVOIDING
     An exact k-NN graph is N exact k-NN queries. You
     have to solve the problem to build the structure
     that solves the problem.
```

> **Key idea.** A graph index needs two contradictory properties at once:
> edges short enough that following them converges on the answer, and edges
> long enough that any node is a few hops from any other. The whole of HNSW
> is a mechanism for holding both at the same time — and the whole of its
> operational pain comes from the fact that this balance is created at
> insert time and nothing maintains it afterwards.

---

## 2. The idea in one picture

```
  HNSW: A SKIP LIST OVER A PROXIMITY GRAPH
  ═══════════════════════════════════════════════════════

  L3   ●──────────────────────────────────●
       │        (12 nodes of 1,000,000)
       ▼   coarse hops, whole-corpus scale
  L2   ●────────────●──────────●──────────●
       │        (3,906 nodes)
       ▼   medium hops, cluster scale
  L1   ●───●────●────●───●────●───●───●───●
       │        (62,249 nodes)
       ▼   short hops, neighbourhood scale
  L0   ●─●─●─●─●─●─●─●─●─●─●─●─●─●─●─●─●─●
                (all 1,000,000 nodes)
                        ▲
                        └── the answer lives here

  Search = descend the layers. At each layer, greedily
  walk until no neighbour is closer, then drop through
  the same node into the layer below and continue.
  Only the bottom layer uses a wide beam.

  (Occupancies are measured, M = 16, N = 10^6 — §4.2.)
```

Read that diagram twice, because it contains the entire algorithm. The top
layers are a **sparse, long-range map** used for coarse navigation; the
bottom layer is a **dense, short-range map** used for the final resolution.
A node's presence in layer `l` is decided by one random draw at insert
time, exactly like the tower height of a skip-list node.

> **Java dev note.** This *is* `java.util.concurrent.ConcurrentSkipListMap`,
> with two substitutions. A skip-list node is promoted with probability 1/2;
> an HNSW node is promoted with probability `1/M` (so 1/16 by default). A
> skip list's "next" pointer follows a total order; HNSW has no total order
> in `ℝ^d`, so "next" is replaced by "one of up to `M` neighbours chosen to
> cover different directions". Everything you know about why a skip list is
> `O(log n)` in expectation transfers directly — including the part where
> the guarantee is probabilistic, not worst-case.

---

## 3. Intuition: why greedy routing works at all

### 3.1 The small-world phenomenon, stated as an algorithm

Milgram's 1967 experiment is usually told as a fact about path *existence*:
any two Americans are about six acquaintances apart. That is the boring
half. The interesting half is that his participants **found** those paths
using only local information — each person forwarded the letter to whoever
of their own acquaintances seemed closest to the target. Nobody had a map.

Watts and Strogatz (Nature, 1998) explained existence: take a ring lattice,
rewire a small fraction of edges at random, and the diameter collapses from
`O(N)` to `O(log N)` while local clustering stays high. But short paths
existing is not the same as short paths being **discoverable** by a greedy
walker.

Kleinberg (STOC 2000) settled the discoverability question, and his result
is the theoretical spine of HNSW. Put nodes on a `d`-dimensional grid. Give
each node its local lattice edges plus one long-range edge, drawn to node
`v` with probability proportional to `‖u − v‖^(−r)`:

```
  P(long edge u → v)  ∝  ‖u − v‖^(−r)

  greedy delivery time:

     r < d   →  N^ε      long links overshoot, no local
                          structure to finish with
     r = d   →  O(log²N)  navigable
     r > d   →  N^ε      links too short, you crawl
```

**Read it as:** a network is greedily navigable only when the probability
of a long link decays at exactly the rate that makes *all distance scales
equally likely*; too flat and you teleport past the target, too steep and
you never leave your neighbourhood.

- `r` — the exponent of the link-length distribution.
- `d` — the dimension of the underlying space.
- `ε` — some positive constant; `N^ε` is polynomial, i.e. hopeless.
- `‖u − v‖` — the lattice (or metric) distance between two nodes.

At `r = d`, the expected number of long links spanning each *distance
octave* (length 1–2, 2–4, 4–8, …) is the same. A greedy walker therefore
halves its remaining distance a constant fraction of the time, and there
are `log N` halvings. That is the whole proof sketch, and it is the reason
the phrase "links separated by their characteristic distance scales"
appears in the HNSW abstract.

> **Key idea.** Navigability is not about having long edges. It is about
> having edges at **every length scale in equal measure**. Any construction
> that produces a scale-free link-length distribution gets logarithmic
> greedy routing; any construction that concentrates edge lengths (a pure
> k-NN graph concentrates them at the short end) does not.

### 3.2 NSW: getting scale-free links for free

Malkov et al. (*Information Systems*, 2014) noticed you can get Kleinberg's
distribution without engineering it. Insert points one at a time; each new
point connects to the `M` closest points **found so far by greedy search in
the graph as it currently exists**.

```
  WHY INSERTION ORDER MANUFACTURES LONG LINKS
  ══════════════════════════════════════════════════════

  insert #1..#20      graph is tiny, "nearest" spans
                      the whole space
                      → these edges are LONG

  ●━━━━━━━━━━━━━━━●   (early edge: whole-corpus scale)
   ╲             ╱
    ●━━━━━━━━━━●      (still coarse)

  insert #10^6        graph is dense, "nearest" is a
                      few micrometres away
                      → these edges are SHORT

                 ●─●
                ●─●─●  (late edges: local scale)

  The early links are never deleted. They survive as
  the graph's long-range highways. The link-length
  distribution ends up approximately scale-free —
  Kleinberg's r = d, obtained by accident of ordering.
```

This is elegant and it is also NSW's weakness. The long links live at
**arbitrary nodes** — whichever ones happened to be inserted first — so a
search must start at a random entry point and may spend many hops just
finding a highway. NSW's measured complexity is polylogarithmic with a bad
constant, and its search must be repeated from several random starts to
control variance.

### 3.3 What HNSW changes in one sentence

HNSW takes NSW's accidental scale separation and makes it **explicit and
addressable**: instead of mixing all link lengths into one graph, put each
length scale in its own layer, and always start at the top. That is the
"H". Everything else — the beam search, the heuristic, the parameters — is
shared with NSW.

---

## 4. The hierarchy: exponentially decaying layers

### 4.1 Layer assignment

Every inserted element draws its top layer once, from a geometric
distribution, and never changes it:

```
  l = ⌊ −ln(U) · mL ⌋            U ~ Uniform(0, 1]

  with     mL = 1 / ln(M)

  which gives   P(top layer ≥ l) = M^(−l)
```

**Read it as:** take a uniform random number, take its negative log (that
is an Exponential(1) draw), scale it by `mL`, and floor it — which is the
continuous way of writing "keep flipping a coin that comes up heads with
probability `1/M`, and count the heads".

- `U` — a uniform random draw in (0, 1].
- `mL` — the level-generation normalisation constant; `1/ln(M)` is the
  value Malkov and Yashunin show minimises expected search cost.
- `M` — the target out-degree per node per layer, the main build knob.
- `⌊·⌋` — floor.

Why `mL = 1/ln(M)` and not something else? Two forces oppose each other.
Make layers decay slowly (large `mL`) and you get many layers, each
traversal costing hops. Make them decay fast and each layer holds too many
nodes, so the "zoom" between layers is too coarse and a greedy walk inside
one layer takes many steps. The optimum sets the expected number of nodes
you touch per layer equal to the out-degree `M`, which lands exactly on
`1/ln(M)`.

> **Java dev note.** In `ConcurrentSkipListMap` the equivalent constant is
> hard-coded: `randomSeed` is used to promote with probability 1/4 in the
> OpenJDK implementation (a compromise between pointer memory and search
> depth). HNSW exposes the same trade-off as `M`, because in a vector index
> the pointers are a rounding error next to the vectors — until you quantise
> the vectors, at which point they are not (§7.3).

### 4.2 Measured occupancy

Simulating 1,000,000 draws of the assignment rule (NumPy, seed fixed):

| M | mL | L1 nodes | L2 nodes | top layer |
|---|---|---|---|---|
| 8 | 0.4809 | 124,660 | 15,610 | 6 |
| 16 | 0.3607 | 62,249 | 3,906 | 4 |
| 32 | 0.2885 | 31,017 | 975 | 3 |
| 48 | 0.2583 | 20,779 | 429 | 3 |

Layer 0 always holds all 1,000,000. The full ladder for `M = 16`:

```
  MEASURED LAYER OCCUPANCY, M = 16, N = 10^6
  ══════════════════════════════════════════════════

  L4          12          ratio to layer below
  L3         228          ×19.0
  L2       3,906          ×17.1
  L1      62,249          ×15.9
  L0   1,000,000          ×16.1
                          ────────
                          ≈ M, as predicted

  Total node-slots across all layers: 1,066,395.
  The hierarchy costs 6.6% more link storage than a
  flat graph would. Remember that number for §13.2.
```

Three consequences worth internalising:

- **The top layer is tiny and its size is not tuneable.** With `M = 16` and
  a million vectors you get about a dozen nodes at the top. The entry point
  is whichever node currently holds the maximum level — a single pointer,
  and a single point of contention on insert.
- **Expected top layer is `ln(N)·mL`.** For `N = 10^6, M = 16` that is
  4.98; measured maximum was 4. The number of layers grows like `log N`,
  which is where the logarithm in "logarithmic search" enters.
- **Layer count barely moves with `M`.** Going from `M = 8` to `M = 48`
  changes the tower height from 6 to 3. The hierarchy is cheap and shallow.

### 4.3 Why this gives logarithmic search — the zoom argument

```
  ONE ARGUMENT, THREE LINES
  ══════════════════════════════════════════════════════

  (a) Layer l holds ~N/M^l nodes, uniformly sampled.
      So the typical nearest-neighbour distance at
      layer l is ~M^(l/d) times the layer-0 spacing.
      Layers ARE distance scales.

  (b) Greedy search inside one layer terminates in
      O(1) expected hops, because the layer's own
      nearest neighbour of the query is O(1) hops from
      where you entered (you entered at the winner of
      the layer above, which is already close at the
      *coarser* scale).

  (c) There are O(log N) layers.

      ⇒  total hops = O(1) · O(log N) = O(log N)
      ⇒  distance computations = O(M · log N)
```

**Read it as:** each layer shrinks the search radius by a constant factor
for a constant number of distance computations, and you need `log N`
shrinks to go from "somewhere in the corpus" to "the right handful of
points".

- `N/M^l` — expected node count at layer `l`.
- `M^(l/d)` — how much the typical inter-point spacing inflates per layer,
  in `d` dimensions.

Note where step (b) quietly cheats: it assumes the greedy walk inside a
layer actually converges, which is exactly the property the neighbour
heuristic in §5.3 has to manufacture. Without it, step (b) is false and the
whole chain collapses.

### 4.4 What "logarithmic" does and does not mean (be honest)

The `O(log N)` claim is **empirical, not proven**, and the honest statement
as of September 2026 is narrower than the folklore:

- Prokhorenkova and Shekhovtsov (ICML 2020) prove polylogarithmic search
  for graph-based NNS in the **low-dimensional regime** `d ≪ log n`. Your
  embeddings are not in that regime.
- Indyk and Xu (NeurIPS 2023, arXiv:2310.19126) construct **hard instances
  where HNSW, NSG, and fast-preprocessing DiskANN all need query time
  linear in `N`** to reach reasonable accuracy. They also prove that
  *slow-preprocessing* DiskANN does achieve a constant approximation ratio
  with polylogarithmic query time on data of bounded intrinsic dimension —
  a guarantee HNSW does not have.
- Diwan et al. (NeurIPS 2024) show that in the worst case a navigable graph
  on `n` points may require average degree `Ω(√n)`.

Here is what I measured. Same generator, `d = 128`, 200 Gaussian clusters,
`σ` (sigma, the within-cluster standard deviation) = 0.35, `M = 16`,
`efConstruction = 200`, recall@10 target 0.95:

| N | ef needed for recall ≥ 0.95 | build (s) | vec/s |
|---|---|---|---|
| 25,000 | 16 | 2.6 | 9,486 |
| 50,000 | 24 | 5.2 | 9,631 |
| 100,000 | 32 | 9.3 | 10,767 |
| 200,000 | 48 | 21.2 | 9,412 |
| 400,000 | 96 | 59.5 | 6,722 |
| 800,000 | — | 171.3 | 4,670 |

*(hnswlib 0.8.0, 4-core aarch64 VM, builds on 4 threads, queries on 1.
Measured September 2026.)*

Two readings, both true:

**The hop count is logarithmic.** In a from-scratch Python HNSW where I can
count every distance computation, at a *fixed* `ef = 32` the work per query
went 146 → 165 → 215 → 279 distance computations as `N` went 2,500 →
20,000. Eight times the data, 1.9× the work: solidly logarithmic, roughly
`+44` distance computations per doubling.

**Holding recall fixed is not.** The `ef` needed for 95% recall grew 16 →
96 over a 32× corpus, which is `ef ∝ N^0.65`, not `ef ∝ log N`. The reason
is not that routing got worse; it is that the corpus **densified**. With
the cluster structure fixed, more points means the true top-10 sit closer
together, and a beam of fixed width can no longer separate them.

> **Key idea.** "HNSW is `O(log N)`" is a statement about **navigation**,
> and it holds up. It is not a statement about **resolution**. Any real
> capacity plan must budget `ef` growth as the corpus densifies, and the
> only honest way to get that number is to measure your own recall curve at
> two corpus sizes and extrapolate.

Notice the build column too: 32× the data took 66× the time, but `N log N`
predicts only 43×. The extra 1.5× is memory locality — at 25k vectors the
graph is 16 MB and lives in cache; at 800k it is 528 MB and every hop is a
DRAM random read. **Build cost is `N log N` multiplied by your cache miss
curve.**

---

## 5. Construction

### 5.1 The insert, end to end

```
  INSERT(q, M, efConstruction, mL)
  ══════════════════════════════════════════════════════

  1. l ← ⌊−ln(U)·mL⌋            draw this node's level
     ep ← current entry point
     L  ← current max level

  2. for lc = L down to l+1:     ── COARSE DESCENT ──
        W ← SEARCH-LAYER(q, ep, ef=1, lc)
        ep ← nearest element of W
     (greedy, beam of one, no candidates kept)

  3. for lc = min(L, l) down to 0:   ── LINKING ──
        W  ← SEARCH-LAYER(q, ep, efConstruction, lc)
        nb ← SELECT-NEIGHBOURS(q, W, M)     ← §5.3
        add bidirectional edges q ↔ nb at lc
        for each e in nb:
            if degree(e, lc) > Mmax(lc):
                shrink e's list with SELECT-NEIGHBOURS
        ep ← W          (reuse the whole beam)

  4. if l > L: entry point ← q,  L ← l

  Mmax(lc) = M for lc > 0,  2M for lc = 0.
```

Three details that are easy to skim past and expensive to get wrong:

**Step 2 uses `ef = 1`.** Above the node's own level, HNSW does pure greedy
descent with no candidate list. It is looking for a good *starting point*,
not for neighbours, and paying for a beam there is wasted.

**Layer 0 gets twice the degree.** `Mmax0 = 2M` is not a typo or a tuning
accident. Layer 0 holds every node, so it carries all the "last mile"
routing, and it is the only layer where a low-degree node is unrecoverable.
Every mainstream implementation follows this — and Vespa once shipped a
deletion bug that capped layer 0 at `M` instead of `2M`, producing sparser
graphs and worse recall until it was found.

**Step 3 shrinks the *neighbour's* list, not yours.** When you link `q ↔ e`
and `e` is now over-degree, `e` re-runs the selection heuristic over its
whole neighbour list. This is where existing edges get **deleted** during a
pure insert, and it is the root of every "why did my recall change when I
only added documents?" incident.

### 5.2 SEARCH-LAYER: the beam

```
  SEARCH-LAYER(q, ep, ef, lc)
  ══════════════════════════════════════════════════════

  v ← set(ep)                    visited
  C ← min-heap of ep by d(·,q)   candidates to expand
  W ← max-heap of ep by d(·,q)   current best ef found

  while C not empty:
      c ← extract-min(C)
      f ← peek-max(W)
      if d(c,q) > d(f,q):  break        ← the ONLY
                                          stopping rule
      for e in neighbours(c, lc):
          if e in v: continue
          v.add(e)
          if d(e,q) < d(f,q) or |W| < ef:
              push e onto C and W
              if |W| > ef: pop-max(W)
  return W
```

The loop is a **best-first beam search** with one termination condition:
stop when the closest unexpanded candidate is farther than the worst node
already in your answer set. That single line is why `ef` controls
everything — it sets how bad `f` is allowed to be, and therefore how long
the walk keeps going.

Two data structures, two heaps, one visited set. In a tight implementation
the visited set is the hot spot, and the 2026 optimisations reflect that:
Faiss v1.14.3 (June 2026) added capacity reservation for `VisitedTableSet`
to avoid rehashing mid-search, and v1.15.0 (August 2026) both **reuses the
visited table across searches instead of reallocating per call** and raises
the threshold at which it switches from a dense table to a hash set from
500k to 10M elements.

> **Java dev note.** `W` is exactly a bounded `PriorityQueue` used as a
> top-k accumulator — the same pattern as Lucene's `HitQueue`, where you
> keep a max-heap of size `k` and compare against `top()` before inserting.
> And the `visited` set is the classic case for a reusable per-thread
> `java.util.BitSet` rather than a `HashSet<Integer>`: Faiss's visited-table
> reuse is the same instinct as Netty's `Recycler` and pooled `ByteBuf`s —
> the allocation, not the algorithm, was the bottleneck.

### 5.3 The neighbour-selection heuristic — the detail that makes it work

Here is the crux of the entire document. When `SEARCH-LAYER` hands you
`efConstruction` candidates and you may keep only `M`, which do you keep?

The obvious answer — **the `M` closest** — produces a bad graph. Not a
slightly worse graph: a graph whose greedy search gets stuck.

```
  WHY "KEEP THE M CLOSEST" FAILS
  ══════════════════════════════════════════════════════

           ·  ·                         the query is
        ·  q  ·  ·  ·        ★          over here
           ·  ·

  q sits inside a dense cluster. Its 8 nearest points
  are all *inside the same cluster*, so all 8 edges
  point into a region q is already in.

     naive:      q →  ●●●●●●●●     (all one direction)
     heuristic:  q →  ●   ●    ●   (three directions,
                                    two of them farther)

  Greedy search entering the cluster from outside can
  never leave it: every edge leads deeper in. The
  cluster becomes an absorbing state — a local minimum
  built out of correct nearest-neighbour information.
```

The fix, Algorithm 4 of the paper, is to prune for **diversity**:

```
  SELECT-NEIGHBOURS-HEURISTIC(q, C, M)
  ══════════════════════════════════════════════════════

  R ← ∅
  for e in C sorted by d(e,q) ascending:
      if |R| = M: break
      keep ← true
      for r in R:
          if d(e, r) < d(e, q):     ← THE TEST
              keep ← false; break
      if keep: R ← R ∪ {e}
  return R
```

**Read it as:** accept a candidate only if it is closer to the query than
it is to anything you have already accepted. If some already-kept
neighbour is nearer to the candidate than the query is, that neighbour
already "covers" this direction and the edge would be redundant.

- `C` — the candidate set returned by `SEARCH-LAYER`, size `efConstruction`.
- `R` — the accepted set, at most `M` elements.
- `d(e, r)` — distance between two *candidates*, not to the query. This is
  what makes the heuristic cost `O(M · |C|)` extra distance computations.

**Why this specific test.** It is the construction rule of the **relative
neighbourhood graph** (Toussaint, 1980). An edge `q–e` is kept only if the
lune-shaped region between them contains no other kept point. The RNG is a
subgraph of the Delaunay triangulation, and the Delaunay graph is exactly
the graph on which greedy descent is *guaranteed* to reach the true nearest
neighbour with no local minima. Computing a real Delaunay triangulation in
`d = 768` is hopeless — its degree is exponential in `d` — so HNSW
approximates it from below: keep the RNG-ish edges, cap the degree at `M`,
accept that the guarantee becomes a strong tendency.

> **Key idea.** The heuristic does not choose *good* neighbours. It chooses
> **non-redundant** ones. It is a diversity sampler, and it is willing to
> keep an edge to a point that is measurably farther away, because that edge
> is the only one covering its direction. Every graph index that works —
> HNSW, NSG, Vamana/DiskANN — has a rule of this shape; they differ only in
> how aggressively they tilt it (Vamana multiplies the test by a slack
> factor `α` (alpha), typically 1.2, keeping more long edges).

The paper's Algorithm 4 also carries two flags that implementations mostly
leave off:

| Flag | What it does | Who uses it |
|---|---|---|
| `extendCandidates` | seed `C` with neighbours-of-neighbours before pruning | off by default; helps only on extremely clustered data |
| `keepPrunedConnections` | backfill `R` to exactly `M` from rejects | on in some builds; guards against under-connected nodes |

### 5.4 Worked micro-example, with honest numbers

Nine points in 2-D. Query `q` at the origin; `M = 3`; the candidate set is
the other eight points. All distances are Euclidean, computed exactly.

```
  THE MAP
  ══════════════════════════════════════════════════════

                     N (0.20, 1.20)
                     ·

                            D ·
    W ·                B ·  A ·  C ·           F ·
  (-1.00,0.10)                                (2.20,0)
  ────────────── q ──────────────────────────────
                (0,0)
                     ·
                     S (0.10, −1.30)

  A=(0.90,0.25) B=(1.00,0.20) C=(1.10,0.10) D=(1.05,0.30)
```

```
  CANDIDATES SORTED BY DISTANCE TO q
  ─────────────────────────────────────────────
  A  0.934      W  1.005      B  1.020
  D  1.092      C  1.105      N  1.217
  S  1.304      F  2.200
```

Naive top-`M`: **{A, W, B}**. Two of the three (A and B) are 0.112 apart —
the same direction, twice.

Heuristic, step by step:

```
  step 1  A (0.934)  R empty            → KEEP   R={A}
  step 2  W (1.005)  d(W,A)=1.906>1.005 → KEEP   R={A,W}
  step 3  B (1.020)  d(B,A)=0.112<1.020 → drop
  step 4  D (1.092)  d(D,A)=0.158<1.092 → drop
  step 5  C (1.105)  d(C,A)=0.250<1.105 → drop
  step 6  N (1.217)  d(N,A)=1.180<1.217 → drop  ← close!
  step 7  S (1.304)  d(S,A)=1.744>1.304
                     d(S,W)=1.780>1.304 → KEEP   R={A,W,S}
```

Result: **{A, W, S}** — east, west, south. The heuristic threw away the
2nd and 3rd nearest points and kept the **7th**, because it was the only
candidate covering the southern direction. `N` lost by 0.037: it was
*almost* diverse enough, and the rule is unforgiving.

That is the whole trick. Three edges, three directions, no absorbing state.

### 5.5 Measured ablation: what the heuristic is actually worth

Talk is cheap, so I built three variants of the same index from a
from-scratch HNSW where every distance computation is counted. 10,000
points, `d = 32`, 50 Gaussian clusters, `M = 8`, `efConstruction = 100`,
300 held-out in-distribution queries, recall@10 against exact k-NN.

| Variant | recall@10 (ef=32) | dist/query | mean deg |
|---|---|---|---|
| heuristic + hierarchy | **0.9900** | 213.7 | 9.69 |
| naive M-closest + hierarchy | 0.8713 | 204.2 | 12.04 |
| heuristic + **flat** (1 layer) | 0.9913 | 274.8 | 9.69 |

Read that table slowly, because three separate lessons are in it.

**The heuristic is worth 12.9 recall points at equal query cost.** 0.8713
versus 0.9900 for 205 versus 214 distance computations. There is no `ef`
setting that buys the naive graph out of this: at `ef = 128` it reaches
only 0.9080 while the heuristic graph is at 0.9997.

**The naive graph has *more* edges and is *worse*.** Mean out-degree 12.04
versus 9.69. It spent 24% more memory on edges that all point the same way.
More connectivity, less navigability — the clearest possible statement that
what matters is edge *diversity*, not edge *count*.

**The naive graph strands nodes.** Following directed edges from the entry
point reaches 9,991 of 10,000 nodes in the heuristic graph, and only 9,658
in the naive one. **342 points are permanently invisible to search** —
present, correct, indexed, and unreachable. That number is a preview of §9.

The heuristic is not free: it cost 528 distance computations per inserted
node versus 324 for naive, a 63% build-time premium. That is the trade —
pay 1.6× at build for 12.9 recall points forever.

**And the hierarchy?** Flat and hierarchical reach the same recall. The
hierarchy's contribution is **22% fewer distance computations** (213.7
versus 274.8) at matched recall. It is a constant-factor accelerator, not a
correctness mechanism. Hold that thought for §13.2.

---

## 6. Parameters: M, efConstruction, efSearch

### 6.1 What each knob actually is

```
  THE THREE KNOBS
  ══════════════════════════════════════════════════════

  M                build-time    graph shape
                   ─────────────────────────────────────
                   out-degree per node per layer
                   (layer 0 gets 2M). Fixes memory,
                   fixes the ceiling on recall, cannot
                   be changed without a rebuild.

  efConstruction   build-time    graph quality
                   ─────────────────────────────────────
                   beam width while inserting. Buys a
                   better candidate pool for the
                   heuristic → better edges. Costs
                   build time only. Zero memory cost.

  efSearch         query-time    per-query effort
                   ─────────────────────────────────────
                   beam width while searching. The only
                   knob you can turn per request. Must
                   be ≥ k or you cannot return k items.
```

The asymmetry is the whole operational story: **two of the three are
permanent**. `efSearch` is a runtime dial you can attach to a request
header; `M` and `efConstruction` are decisions you re-earn with a rebuild.

### 6.2 The measured grid

100,000 vectors, `d = 128`, 200 clusters, `σ = 0.35`, 1,000
in-distribution queries, recall@10 versus exact. hnswlib 0.8.0, builds on
4 threads, queries single-threaded, quiet box, warmed. *(Measured
September 2026.)*

| M | efC | build (s) | B/vec | recall@ef=40 |
|---|---|---|---|---|
| 8 | 40 | 2.8 | 597 | 0.7054 |
| 8 | 100 | 4.8 | 597 | 0.8553 |
| 8 | 400 | 14.4 | 597 | 0.9313 |
| 16 | 40 | 3.1 | 660 | 0.8973 |
| 16 | 100 | 5.3 | 660 | 0.9715 |
| 16 | 400 | 20.1 | 660 | 0.9838 |
| 32 | 40 | 3.2 | 788 | 0.9425 |
| 32 | 100 | 5.5 | 788 | 0.9915 |
| 32 | 400 | 25.0 | 788 | 0.9932 |
| 48 | 40 | 3.7 | 916 | 0.9787 |
| 48 | 100 | 5.8 | 916 | 0.9910 |
| 48 | 400 | 27.5 | 916 | 0.9939 |

And the query-side latency at the same points, µs per query:

| M | efC | µs@ef=20 | µs@ef=40 | µs@ef=160 |
|---|---|---|---|---|
| 8 | 100 | 69.2 | 106.2 | 202.8 |
| 16 | 100 | 98.3 | 136.5 | 211.9 |
| 32 | 100 | 113.4 | 148.7 | 224.3 |
| 48 | 100 | 126.0 | 160.8 | 240.5 |

Five things fall out of these two tables, and they generalise:

1. **`M = 8` cannot be rescued.** At `efC = 400` and `ef = 40` it reaches
   0.9313 while `M = 16` at `efC = 100` reaches 0.9715 for a third of the
   build time. Under-degree is a hard ceiling; `efConstruction` cannot buy
   you out of it.
2. **`efConstruction` has a knee and then a cliff of diminishing returns.**
   At `M = 32`, going 40 → 100 buys 0.9425 → 0.9915 for 2.3 extra seconds.
   Going 100 → 400 buys 0.0017 more recall for 19.5 extra seconds. That is
   a 4.5× build cost for a rounding error.
3. **`efConstruction` is free at query time.** Same bytes per vector, same
   latency (136.5 versus 138.1 µs at `M = 16`). If you have a build window,
   spend it here before anywhere else.
4. **`M` costs memory linearly and latency sub-linearly.** `M` 16 → 48
   triples the edge budget (+39% bytes/vector at `d = 128`) for +18%
   latency. It is a memory decision far more than a speed decision.
5. **Bigger `M` reaches high recall at lower `ef`.** `M = 48, ef = 20`
   gives 0.9431 in 126 µs; `M = 16, ef = 40` gives 0.9715 in 136.5 µs.
   Larger `M` shifts the whole recall-latency curve left. Whether that is
   worth the RAM depends entirely on §7.3.

The `efSearch` sweep alone, at `M = 16, efC = 100`:

```
  ef      recall@10     µs/query    marginal cost
  ─────────────────────────────────────────────────
  20        0.8794         98.3     —
  40        0.9715        136.5     +38 µs / +9.2 pts
  80        0.9971        174.5     +38 µs / +2.6 pts
  160       0.9999        211.9     +37 µs / +0.3 pts
  ─────────────────────────────────────────────────
  Latency is LINEAR in ef. Recall is logarithmic.
  Every doubling costs the same and buys a quarter
  as much. This is the shape of every ANN curve.
```

### 6.3 The tuning table you can actually use

| Workload | M | efConstruction | efSearch |
|---|---|---|---|
| RAG chunks, recall 0.95, RAM tight | 16 | 100–200 | 2–4 × k |
| Recommendations, latency-first | 12–16 | 100 | k … 2k |
| Legal / medical, recall 0.99+ | 32–48 | 200–400 | 8–16 × k |
| Quantised vectors (int8/binary) | 24–32 | 200 | 4–8 × k, + rerank |
| Very high intrinsic dim (images) | 32–64 | 200–500 | 4–8 × k |
| Small corpus (< 10k) | — | — | don't index; scan |

Rules that survive contact with production:

- **Start at `M = 16`, `efConstruction = 200`.** These are pgvector's and
  Lucene's defaults for good reason (`m = 16`; pgvector's
  `ef_construction` default is 64, Lucene's `beamWidth` is 100, Qdrant's
  `ef_construct` is 100 — raise it, the default is tuned for build time).
- **`efSearch ≥ k` is a hard requirement, `efSearch ≥ 2k` is a floor.** The
  beam *is* the result set. Asking for `k = 100` with `ef = 40` cannot
  return 100 results, and several engines will silently return fewer.
- **`M` tracks intrinsic dimension, not embedding dimension.** A 3072-dim
  Matryoshka embedding truncated to 768 has the same intrinsic dimension
  and wants the same `M`. Text at `d = 1024` is usually happy at 16; image
  and multimodal embeddings, which have far higher local intrinsic
  dimensionality, often want 32–64.
- **Tune `efSearch` per request, not per index.** Attach it to the query
  path: a "quick" autocomplete at `ef = k`, a "thorough" report at
  `ef = 16k`. It is the one knob that is free to change.

### 6.4 How to know `efConstruction` is high enough

The original paper gives a self-test that costs nothing and almost nobody
runs. Build the index, then **query it with `efSearch = efConstruction`**
and measure recall@k against brute force on a sample.

```
  recall(ef = efConstruction) ≈ 1.0   → the graph is as
                                        good as this M
                                        allows. Raising
                                        efC further is
                                        wasted build time.

  recall(ef = efConstruction) < 0.95  → the graph itself
                                        is the limit.
                                        Raise efC (or M)
                                        and rebuild.
```

Validate against my grid: `M = 32, efC = 100` at `ef = 160` hits 0.9999 —
saturated, and indeed `efC = 400` bought 0.0017. `M = 8, efC = 100` at
`ef = 160` reaches only 0.9895 and never recovers — the graph, not the
beam, is the bottleneck. The test works.

---

## 7. Memory footprint, computed exactly

### 7.1 The formula

For hnswlib's layout — which Faiss, pgvector and Lucene differ from only in
bookkeeping — the per-vector cost is:

```
  bytes/vector

   =  4·d                     the vector, float32
   +  8                       external label (size_t)
   +  (8·M + 4)               layer-0 links: 2M ids × 4B
                              plus a 4B degree counter
   +  4                       upper-list size field
   +  (4·M + 4)/(M − 1)       expected upper-layer lists
```

**Read it as:** the vector, its id, one fat neighbour list for layer 0, and
a small expected contribution from the layers above.

- `d` — embedding dimension.
- `M` — links per node per layer; layer 0 holds `2M`.
- the `(4M+4)/(M−1)` term is `Σ_{l ≥ 1} M^(−l) · (4M + 4)`, i.e. the
  per-layer list size times the expected number of upper layers a node
  occupies, `1/(M−1)`.

Predicted against measured, `d = 128`, index serialised to disk:

| M | predicted B/vec | measured B/vec | error |
|---|---|---|---|
| 8 | 597.1 | 597.1 | 0.0 |
| 16 | 660.5 | 660.4 | 0.1 |
| 32 | 788.3 | 788.2 | 0.1 |
| 48 | 916.2 | 916.2 | 0.0 |

Accurate to a tenth of a byte. You can capacity-plan with this.

### 7.2 A real corpus

Take a concrete, unremarkable 2026 system: **50 million document chunks**,
embedded at `d = 1024` (the BGE-M3 / E5-large / Cohere-v4 class), `M = 32`
because retrieval quality is the product.

```
  50,000,000 CHUNKS × 1024 DIMS, M = 32
  ══════════════════════════════════════════════════════

  vector (fp32)          4096 B
  label                     8 B
  layer-0 links           260 B     (64 ids + counter)
  upper-layer overhead      8.3 B
  ───────────────────────────────
  per vector             4372.3 B

  × 50e6  =  218.6 GB  resident, in RAM, per replica

  Not "index size on disk". Not "plus the data".
  This is the working set that must stay hot or your
  p99 becomes a page-fault histogram.
```

That number decides your architecture. 218.6 GB does not fit on a
commodity node with headroom; it fits on one `r7i.8xlarge`-class machine
(256 GB) with nothing to spare, or comfortably on two shards. Three
replicas for availability is 656 GB of RAM. At roughly USD 0.20 per GB-hour
of memory-optimised instance in 2026 terms, that is the line item that gets
your design reviewed.

### 7.3 The quantisation inversion — the 2026-specific point

Now quantise the vectors, as everyone does in 2026, and watch the graph go
from a rounding error to the dominant cost:

| Vector format | B/vec (M=32) | total (50M) | graph share |
|---|---|---|---|
| fp32 | 4372 | 218.6 GB | 6.1% |
| fp16 | 2324 | 116.2 GB | 11.5% |
| int8 + scale | 1308 | 65.4 GB | 20.5% |
| 1-bit (RaBitQ/BBQ) | 412 | 20.6 GB | **65.1%** |

```
  WHERE THE MEMORY GOES, d = 1024
  ══════════════════════════════════════════════════════

  fp32     ████████████████████████████████████████░░  6%
  fp16     ██████████████████████████████████░░░░░░░░ 12%
  int8     ████████████████████████████░░░░░░░░░░░░░░ 21%
  1-bit    ██████████████░░░░░░░░░░░░░░░░░░░░░░░░░░░░ 65%
           ▲                             ▲
           vectors                       HNSW edges
```

> **Key idea.** With `float32` vectors, `M` is nearly free — going 16 → 48
> at `d = 1024` costs 6% more RAM. Once you binarise, `M` 16 → 48 costs
> **90%** more RAM (284 → 540 bytes per vector), because the graph is now
> the majority of the index. Quantisation does not just shrink vectors; it
> **changes which parameter you are allowed to be generous with**. If your
> 2023-era instinct is "just set `M = 48`, it's cheap", that instinct is
> now wrong on a binary-quantised index.

Compare Qdrant's published capacity rule of thumb, `N × d × 4 × 1.5`: the
1.5× covers the graph *and* payload, versions, and transient optimiser
segments. My exact formula says the **graph alone** is 1.06× at fp32. The
difference is system overhead, and you should budget both.

### 7.4 Build memory, which is a separate disaster

Building needs the graph resident. In pgvector this is explicit and
brutal: if the graph exceeds `maintenance_work_mem`, Postgres emits

```
  NOTICE: hnsw graph no longer fits into
          maintenance_work_mem after 132000 tuples
  DETAIL: Building will take significantly more time.
  HINT:   Increase maintenance_work_mem to speed up
          builds.
```

and switches to a disk-based build that is **10–50× slower**. The fix is
`SET maintenance_work_mem = '8GB'` plus
`SET max_parallel_maintenance_workers = 7` before `CREATE INDEX`, and if
you are in a container, `--shm-size` at least as large or the parallel
build errors out.

> **Java dev note.** This is the same failure mode as an under-sized JVM
> heap on a batch job: it does not fail, it *degrades*, silently swapping
> the algorithm for a worse one. The pgvector `NOTICE` is the equivalent of
> watching your GC logs and finding you have been in a back-to-back full-GC
> loop for twenty minutes. Alert on the notice, don't read it in a
> post-mortem.

---

## 8. Updates and incremental insertion

HNSW's genuine advantage over IVF and over any clustering-based index is
that **insertion is the build algorithm**. There is no train step, no
centroid fit, no "rebuild when the distribution drifts". You insert one
vector with exactly the procedure of §5.1 and the index is correct.

```
  INSERT COST, MEASURED (M=16, efC=200, d=128, 4 cores)
  ═══════════════════════════════════════════════════════

  N =  25,000    9,486 vec/s     graph 16 MB   in cache
  N = 100,000   10,767 vec/s     graph 66 MB
  N = 400,000    6,722 vec/s     graph 264 MB
  N = 800,000    4,670 vec/s     graph 528 MB  DRAM-bound
                 ──────────
                 throughput HALVES over 32× the corpus

  Per-insert work is O(M · efC · log N) distance
  computations. The measured slowdown is bigger than
  log N predicts, and the extra factor is cache misses.
```

Four operational facts about incremental insertion:

**Concurrency is coarse.** hnswlib's contract is blunt: `add_items` is
thread-safe with other `add_items` but **not** with `knn_query`, and
`resize_index` is safe with neither. Real concurrent-insert implementations
take a per-node lock while rewiring, plus a global lock on the entry
point — which every insert that draws a new maximum level must take. Faiss
v1.14.2 (May 2026) added optional **persistent locks for incremental adds**
and narrowed the critical section around `add`, plus a `prune_headroom`
parameter specifically to stop the neighbour-shrink step from degenerating
into `O(n²)` work on adversarial insert patterns.

**Insertion order matters more than you think.** Elliott and Clark
(arXiv:2405.17813) measured that ordering the inserts by pointwise Local
Intrinsic Dimensionality, or by known category, **shifts recall by up to 12
percentage points** on identical data with identical parameters. They also
found that benchmarking models through HNSW instead of exact k-NN can
reorder a leaderboard by up to three positions. If you shard by ingest time
and one shard happens to be topically homogeneous, its graph is a different
quality from its neighbours'.

> **Java dev note.** This is the vector-index version of a `TreeMap` built
> from pre-sorted input before anyone invented red-black balancing: the
> structure is correct, the invariants hold, and the performance is a
> function of arrival order. HNSW has no rebalancing step. There is no
> `treeify()` that fixes a badly-ordered graph — only a rebuild.

**There is no `update` primitive.** Changing a vector is delete plus
insert, and §9 explains why that is the expensive path.

**Segmented engines amortise differently.** Lucene, Elasticsearch,
OpenSearch and Milvus never insert into a large live graph. They build
small per-segment graphs and merge. That turns insertion into a background
merge cost with a write amplification Elastic quantifies as roughly

```
  writes per vector ≈ 1 + (9/10)·log₁₀(n / n₀)
```

**Read it as:** every vector is inserted into an HNSW graph about once,
plus another 0.9 times for each order of magnitude the index grows past the
initial segment size.

- `n` — final index size in vectors.
- `n₀` — the size at which segments are first flushed.

For `n = 50M` and `n₀ = 10k`, that is 1 + 0.9 × 3.7 ≈ **4.3 insertions per
vector** over the index's life. Lucene mitigates it with
`IncrementalHnswGraphMerger`, which loads the largest delete-free segment's
graph and inserts the others into it rather than rebuilding; Elastic's
join-set refinement (Lucene 10.2, April 2025) reported 1.28–1.33× faster
indexing and 1.34–1.72× faster force-merges.

> **Java dev note.** That write-amplification formula is the same shape as
> an LSM tree's — see doc
> [17](17-LSM-Trees-and-B-Trees.md). A Lucene HNSW segment merge *is* a
> compaction: same amplification arithmetic, same tiering knobs, same
> "why is my p99 spiky at 03:00" story.

---

## 9. Deletion: the known weakness

### 9.1 Why you cannot just remove a node

Deleting node `x` from an HNSW graph requires, to do it properly:

```
  PROPER DELETION NEEDS ALL FOUR
  ══════════════════════════════════════════════════════

  1. Find every node with an edge INTO x.
     The graph stores out-edges only. Finding in-edges
     is a scan of the whole layer — unless you keep a
     reverse index, doubling edge memory.

  2. For each such node, re-run the selection
     heuristic over its remaining neighbours plus
     x's neighbours, so the hole is patched.
     That is a mini-rebuild per in-edge.

  3. If x was the entry point, promote a new one and
     hope the top layer is not now empty.

  4. Reclaim x's slot without invalidating the integer
     ids that every other node's edge list uses.
     Compaction means rewriting every neighbour list.
```

No mainstream implementation does all four synchronously. They tombstone,
and defer.

### 9.2 Tombstones: measure what they actually cost

Folklore says "deletes destroy recall". I measured it: 100,000 vectors,
`M = 16`, `efC = 200`; mark a fraction deleted with `mark_deleted`; recall
computed against exact k-NN **over the surviving set**.

| Deleted | recall@ef=64 | µs@ef=64 | µs@ef=256 |
|---|---|---|---|
| 0% | 0.9969 | 424 | 648 |
| 20% | 0.9986 | 499 | 687 |
| 40% | 0.9993 | 745 | 1,191 |
| 60% | 0.9996 | 571 | 2,173 |
| 80% | 0.9996 | 990 | 4,416 |

**Recall does not degrade. Latency degrades by 6.8×.**

The folklore is wrong about the mechanism, and the truth is more useful.
hnswlib's search still *traverses* deleted nodes — it just refuses to put
them in the result set. So the graph keeps its full connectivity and
routing quality; you simply have to visit far more nodes before your beam
of size `ef` contains `ef` **live** ones. Tombstones are a **latency and
memory** tax, not a recall tax.

The memory side is worse than the latency side. At 80% deleted you are
still paying 660 bytes per slot for 20,000 live vectors: **3,300 bytes per
live vector**, a 5× inflation. And the rebuilt comparison is stark — the
same live set (40,000 vectors at 60% deleted) rebuilt from scratch:

```
  60% TOMBSTONED  vs  REBUILT ON SURVIVORS
  ══════════════════════════════════════════════════════
                    tombstoned    rebuilt      gain
  recall @ ef=64      0.9996      0.9997         —
  µs/query @ ef=64       571         302       1.9×
  µs/query @ ef=256    2,173       1,013       2.1×
  index bytes         66.0 MB     26.4 MB      2.5×
  rebuild cost            —        17.0 s
```

Seventeen seconds of CPU bought a 2× latency win and 40 MB. That is the
compaction trade, and it is why every production engine has a threshold.

> **Java dev note.** Tombstoned HNSW is a heap you never compact. Recall is
> your correctness (unaffected — the objects are still reachable and still
> valid), latency is your allocation path getting longer, and memory is
> fragmentation. Lucene's `liveDocs` bitset and soft-deletes are the exact
> same design, and `forceMerge(1)` is the exact same escape hatch, with the
> exact same "please do not run this during peak" caveat.

### 9.3 Churn: the failure mode that *does* eat recall

Steady-state tombstones are benign. **Delete-and-reinsert is not.** I ran
ten rounds of "delete a random 10%, insert 10% fresh vectors using
hnswlib's `replace_deleted`" on a 100,000-vector index whose live size
never changed, measuring recall against exact k-NN on the live set each
round:

```
  GRAPH ROT UNDER CHURN (100k live throughout)
  ══════════════════════════════════════════════════════

  round   recall@ef=64   recall@ef=128
  ─────────────────────────────────────
    0        0.9968         0.9998
    1        0.9846         1.0000
    2        0.9728         0.9914
    4        0.9676         0.9838
    6        0.9534         0.9786
    8        0.9454         0.9676
   10        0.9358         0.9558
  ─────────────────────────────────────
  REBUILD    0.9968         0.9998
  of the identical live set, 100% recovered

  1.0 ┤●
      │ ●·
  .98 ┤   ·●··
      │       ·●···
  .96 ┤            ··●···
      │                  ··●···
  .94 ┤                        ··●
      └┬───┬───┬───┬───┬───┬───┬───
       0   2   4   6   8  10  rounds
```

Six recall points lost on a corpus that never grew, purely from graph
degradation — and a rebuild of the *identical data* restores every point.
This is the number to take to a design review.

### 9.4 Why churn rots the graph: unreachable points

The mechanism is documented and named. Xiao et al.
(arXiv:2407.07871, 2024) define an **unreachable point** as one that "has
outgoing edges but lacks incoming edges in all layers".

```
  HOW A POINT BECOMES INVISIBLE
  ══════════════════════════════════════════════════════

  before          A ──→ P ──→ C          P is reachable
                  B ──→ ┘                via A and B

  delete A, insert A' into A's slot.
  A' re-runs the heuristic over its candidates and
  picks different, more diverse neighbours.

  after           A' ──→ Q
                  B ──→ D                B also rewired
                        P                  during shrink

                  P still has out-edges. Nothing points
                  AT it. It can never be returned.
```

Their measurement on SIFT: after 3,000 delete-reinsert cycles, **3–4% of
the dataset became unreachable**, with recall down about 3%. Their fix
(MN-RU: only consider mutual neighbours when rewiring) is 2–4× faster at
updates and suppresses the growth. My own from-scratch build (§5.5)
measured the static version of the same thing: 342 of 10,000 points
unreachable when the heuristic was replaced with naive pruning.

**The diagnostic you can run today.** Reachability is computable: BFS from
the entry point following out-edges at layer 0 and count. If reachable
< 0.99 · live, your graph has rotted and no `efSearch` will fix it.

### 9.5 Tombstones are also a privacy problem

A June 2026 result deserves a callout because it converts an efficiency
concern into a compliance one. Chakraborttii et al.
(arXiv:2606.18497, *Ghost Vectors*) show that soft-deleted embeddings
remain **reconstructible** from HNSW structure — the deleted node's
position is still encoded in its surviving neighbour relationships. They
report reconstruction similarity in the 0.7–0.95 range and success rates
above 80% for recently deleted vectors, tested against Faiss, Weaviate,
Pinecone, ChromaDB and custom implementations.

> **Key idea.** If your compliance story is "the user pressed delete and we
> called `mark_deleted`", you have not deleted anything. Under GDPR Article
> 17 the erasure has to be real. A tombstone is a filter on the read path,
> not an erasure, and the 2026 literature says an adversary with a snapshot
> can tell the difference. Erasure requires compaction or rebuild, on a
> deadline you can defend.

### 9.6 How each engine actually reclaims

| Engine | Delete mechanism | Reclaim trigger |
|---|---|---|
| hnswlib | `mark_deleted`, optional `replace_deleted` | manual; slot reuse only |
| Lucene / ES | `liveDocs` bitset per segment | segment merge / force-merge |
| pgvector | index tuple marked, `VACUUM` repairs | autovacuum; `REINDEX` for real |
| Weaviate | tombstone + async cleanup | `cleanupIntervalSeconds` |
| Qdrant | deleted flag per segment | `deleted_threshold`, `vacuum_min_vector_number` |
| Milvus | delta log (L0 segment) | compaction at ~20% deleted |
| Vespa | **true removal with neighbour re-linking** | synchronous |

Vespa is the outlier worth studying: it actually removes the node and
re-links the orphaned neighbours, paying the cost inline rather than
deferring it. That is why Vespa's HNSW does not need a compaction thread —
and why its delete path is more expensive per operation.

**Rebuild strategies, in increasing order of sophistication:**

1. **Blue/green rebuild.** Build a fresh index offline, swap the pointer.
   Costs 2× RAM for the duration and is by far the most common answer.
   From §7.2, a 50M × 1024 index at 10k vec/s is ~83 minutes on 4 cores;
   parallelise across 32 and it is a coffee break.
2. **Segment rebuild.** Only merge segments past a delete threshold —
   Lucene, Milvus, Qdrant. Amortises but never fully converges.
3. **Graph merge.** Ponomarenko (arXiv:2505.16064, 2025) gives three
   algorithms for merging two HNSW graphs; the intra-graph traversal merge
   needs **up to 70% fewer distance computations** than naive reinsertion
   at comparable accuracy. This is what Lucene's incremental merger is
   reaching toward.
4. **Repair in place.** MN-RU-style mutual-neighbour rewiring, or Vespa's
   inline relinking. Best steady-state behaviour, most complex code.

> **Debug recipe.** Track three numbers per index and alert on all three:
> `live / slots` (memory waste), `reachable / live` (graph rot), and
> `recall@10 on a frozen probe set` (the ground truth). A weekly job that
> brute-forces 1,000 held-out queries costs seconds and is the only signal
> that catches §9.3 before your users do.

---

## 10. Filtered search, and why post-filtering destroys recall

### 10.1 The three strategies

Almost no production query is "nearest neighbours of `q`". It is "nearest
neighbours of `q` **where** `tenant_id = 42 AND created_at > X AND
status = 'published'`". You have three options and they fail differently:

```
  POST-FILTER          search HNSW for k' > k, then
                       discard non-matching results
                       ✗ recall collapses with selectivity
                       ✓ zero index changes

  PRE-FILTER (exact)   evaluate the predicate first,
                       brute-force the matching subset
                       ✓ recall 1.0 by construction
                       ✗ cost ∝ number of matches

  INLINE FILTER        walk the graph, but only admit
                       matching nodes to the result set
                       ✓ recall stays high
                       ✗ traversal explodes: you walk
                         through non-matching regions
```

> **Java dev note.** Post-filtering is
> `stream().sorted(byDistance).limit(10).filter(pred)` when you meant
> `stream().filter(pred).sorted(byDistance).limit(10)`. Everyone knows the
> second is correct in a `Stream` pipeline. In a vector database the first
> is what you get by default, because the index cannot see your predicate.

### 10.2 Post-filtering, measured collapsing

100,000 vectors, `M = 16`, random boolean tag at four selectivities,
recall@10 against exact k-NN **over the matching subset**. "Over-fetch"
is the multiple of `k` retrieved before filtering.

| Selectivity | matches | over ×1 | over ×10 | over ×100 |
|---|---|---|---|---|
| 50% | 50,059 | 0.5034 | 0.9998 | 1.0000 |
| 10% | 9,742 | 0.0976 | 0.8662 | 1.0000 |
| 1% | 1,019 | 0.0110 | 0.1026 | 0.8838 |
| 0.1% | 93 | 0.0010 | 0.0080 | **0.0872** |

```
  POST-FILTER RECALL vs SELECTIVITY (over-fetch ×10)
  ══════════════════════════════════════════════════════

  1.0 ┤ ●                    50% selectivity
      │  ╲
  0.8 ┤   ●                  10%
      │    ╲
  0.6 ┤     ╲
      │      ╲
  0.4 ┤       ╲
      │        ╲
  0.2 ┤         ●            1%
      │          ╲
  0.0 ┤           ●          0.1%
      └┬────┬────┬────┬───
      50%  10%   1%  0.1%

  At 0.1% selectivity, fetching 1,000 candidates to
  return 10 still yields recall 0.087. There are only
  93 matching documents in the entire corpus and the
  index cannot find them, because the 1,000 globally
  nearest neighbours contain almost none of them.
```

**The arithmetic of why.** If a fraction `s` of the corpus matches and the
filter is independent of the vector, then of your `k'` retrieved candidates
about `s·k'` match. To get `k = 10` matches you need `k' ≈ k/s`. At
`s = 0.001` that is `k' = 10,000` — and an HNSW search with `ef = 10,000`
costs more than brute-forcing the 93 matching documents by three orders of
magnitude.

### 10.3 Inline filtering, and why it is not free either

Same index, filter evaluated *during* traversal (hnswlib's `filter`
callback):

| Selectivity | recall@ef=64 | relative latency |
|---|---|---|
| 50% | 0.9998 | 1× |
| 10% | 1.0000 | 4.5× |
| 1% | 0.9996 | 39× |

*(Absolute microseconds are inflated by a Python callback per candidate;
read the ratios, not the constants.)*

Recall is saved. Cost is not. The graph's edges were built to connect
*near* points, not *matching* points, so once most neighbours fail the
predicate the beam starves and the walk expands and expands. Qdrant
quantifies the geometry beautifully (August 2026): with the default
`m = 16` a one-million-point collection averaged **21 links per node at
layer 0**; filter away 96% of points and **fewer than one link per node
survives**. The graph disconnects. You are not traversing an index any
more; you are doing a random walk over rubble.

### 10.4 What the engines do about it, with real numbers

**ACORN-1** (Patel et al., *SIGMOD / PACMMOD*, 2024) is the search-time
fix: when a node's direct neighbours fail the filter, examine
**neighbours-of-neighbours**, filtering before computing distances. It is
predicate-agnostic — no index changes, no knowledge of the predicate set at
build time.

Adoption as of September 2026 is broad and recent:

- **Lucene** implements ACORN-1, landed in 10.2 and exposed through the
  experimental `KnnSearchStrategy` interface; Elastic reports **up to 5×
  faster filtered search** with little recall loss, engaged only when
  ≥ 40% of documents are filtered out, extending neighbourhoods when
  > 10% of a node's immediate neighbours fail. Apache Solr 10 exposes it
  too (March 2026).
- **Vespa** ships it behind `filter-first-threshold` and
  `filter-first-exploration` (default 0.30), reporting roughly **4× QPS**
  around the 95% recall mark on 1M Wikipedia 768-dim vectors, disabled by
  default as of the announcement.
- **Qdrant** implements both ACORN-1 *and* the build-time fix.

**Filterable HNSW** (Qdrant's build-time approach) adds extra edges between
points sharing an indexed payload value, so the filtered subgraph stays
connected. Qdrant's own August 2026 benchmark, 1M deep-image-96 vectors at
`hnsw_ef = 64`:

| Filter selectivity | plain graph | plain + ACORN | filterable |
|---|---|---|---|
| 20% | 62.9% @ 1.6ms | 98.9% @ 4.4ms | 94.8% @ 1.2ms |
| 10% | 20.6% @ 1.7ms | 98.1% @ 4.3ms | 99.0% @ 1.1ms |
| 1% | 0.1% @ 1.6ms | 67.7% @ 4.7ms | 99.8% @ 1.0ms |

Read the first column again: **recall 0.1% at 1% selectivity** on a plain
graph with inline filtering. The build-time fix costs 4.4–5.6× the build
time (116 s → 507–652 s on that collection) and has a documented hole —
extra edges are built per *field*, never per *combination*, and values
matching more than a size cap get no edges at all. On AND-combinations both
repairs degrade, and below about 0.01% selectivity Qdrant's planner
abandons the graph entirely for a payload-index scan, which is fastest.

RACORN-1 (Kim and Choe, arXiv:2607.00768, July 2026) targets exactly the
hole ACORN leaves: connectivity instability below 5% selectivity and recall
collapse below 1%. They report recovering recall from 0.45–0.72 to
0.70–0.96 at 1% selectivity with 9–26× latency reduction over plain HNSW.

**pgvector's answer** is `hnsw.iterative_scan`, added in 0.8.0 (October
2024): keep scanning the index and refilling candidates until enough rows
pass the filter, bounded by `hnsw.max_scan_tuples` (default 20,000) and
`hnsw.scan_mem_multiplier`.

```sql
SET hnsw.ef_search = 80;                  -- ≥ 2k
SET hnsw.iterative_scan = relaxed_order;  -- or strict_order
SET hnsw.max_scan_tuples = 40000;
```

`strict_order` preserves exact distance ordering; `relaxed_order` gives
better recall for the same work. For a small number of distinct filter
values, pgvector's documentation recommends **partial indexes** per value;
for many values, **partitioning**. Both are the same idea: make the
predicate a property of which index you search, not a filter on its output.

### 10.5 The decision table

| Selectivity | Strategy | Why |
|---|---|---|
| > 40% | plain HNSW + inline filter | graph stays connected |
| 5–40% | ACORN-1 / filterable HNSW | 2-hop expansion is enough |
| 0.5–5% | filterable HNSW or partial index | search-time repair is failing |
| < 0.5% | **brute force the matches** | 5,000 vectors scan in ~1 ms |
| any, few values | partial index / partition per value | turns filter into routing |

> **Key idea.** The single most valuable thing a filtered vector query
> needs is an accurate **cardinality estimate** of the predicate. Every
> strategy above is right in some regime and catastrophic in another, and
> the only way to choose is to know how many rows match *before* you pick.
> This is what a relational query planner has done for forty years, and it
> is precisely the capability bolt-on vector stores lack.

---

## 11. In the real world: the implementations differ more than you expect

| Implementation | Graph model | Deletes | Notable 2026 state |
|---|---|---|---|
| **hnswlib** | one in-RAM graph | mark + optional slot reuse | v0.9.0 (Mar 2026); reference impl |
| **Faiss** | `IndexHNSW*`, composable | none built in | v1.15.0 (Aug 2026); visited-table reuse |
| **Lucene** | one graph **per segment** | `liveDocs` + merge | 10.5.1 (Aug 2026); ACORN-1 since 10.2 |
| **pgvector** | graph in 8 KB heap pages | tuple mark + `VACUUM` | 0.8.6 (Jul 2026); iterative scans |
| **Qdrant** | per-segment + payload edges | threshold-driven vacuum | filterable HNSW + ACORN-1 |

**hnswlib** is the reference implementation and the thing every benchmark
quotes. Header-only C++, a thin Python wrapper, `M`, `ef_construction`,
`ef`, `mark_deleted`, `replace_deleted`. Its virtue is that it does exactly
what the paper says, which makes it the right thing to measure against.
Its limits are the ones §8 listed: fixed `max_elements` (a `resize_index`
that is thread-safe with nothing), no persistence beyond a file blob, and
no filtering beyond a per-candidate callback.

**Faiss** treats HNSW as a *composable* layer. `IndexHNSWFlat` is the plain
version; `IndexHNSWSQ` and `IndexHNSWPQ` put a quantiser underneath;
`IndexHNSWFlat` is also the standard coarse quantiser for a big IVF index,
which is the trick that makes billion-scale IVF practical. The 2026
release notes read like a profile of where time actually goes: visited
table reuse and reservation, devirtualised `VisitedTable` access,
`prune_headroom` against `O(n²)` pruning, persistent locks for incremental
adds. Faiss has **no delete API** for HNSW; you rebuild.

**Lucene** (and therefore Elasticsearch and OpenSearch) makes the one
structural change that matters: **one HNSW graph per segment**. A search
runs the graph on every segment and merges the per-segment top-k. This
means (a) deletes are free at write time and paid at merge, (b) query cost
scales with segment count, (c) recall is comparable to or slightly better
than a single merged graph, because you effectively run `S` independent
beams. Defaults are `maxConn = 16` and `beamWidth = 100`. In Elastic Stack
9.x, float `dense_vector` fields are indexed as `int8_hnsw` by default —
per §7.3, that means the graph is already ~20% of your index.

**pgvector** stores the graph *in Postgres pages*. A meta page holds the
entry point; element tuples and neighbour tuples live in 8 KB heap pages,
packed together where possible. Consequences: the graph is crash-safe, WAL
logged, replicated and vacuumable for free — and every hop is potentially
a buffer-cache miss and an 8 KB random read. Defaults `m = 16`,
`ef_construction = 64`, `hnsw.ef_search = 40`. Raise all three. Recent
releases (0.8.3, 0.8.4, June 2026) are notably about **fixing HNSW vacuum
corruption and concurrent-modification failures**, which tells you where
the hard parts are.

> **Java dev note.** pgvector's page-resident graph is a B-tree buffer-pool
> story wearing a different hat: the index is only fast while it is in
> `shared_buffers`, and the cliff when it is not is the same cliff as a
> JVM whose working set exceeds the page cache. If `pg_statio_user_indexes`
> shows a poor `idx_blks_hit` ratio on your HNSW index, no `ef_search`
> tuning will save you — you need RAM or a smaller index.

**Everything else in one line each.** Weaviate: tombstones plus an async
cleanup that rebuilds affected regions, tuned by `cleanupIntervalSeconds`
and `TOMBSTONE_DELETION_{MIN,MAX}_PER_CYCLE`. Milvus: growing/sealed
segments, deletes in a delta log, compaction at ~20% deleted. Qdrant: the
richest filtering story (payload subgraphs plus ACORN-1 plus a planner that
knows when to give up on the graph). Vespa: the only mainstream engine
doing true deletion with re-linking, plus adaptive beam search via
`exploration-slack`.

**A real deployment number to anchor on.** Vespa's published SPACEV-1B
result: 1 billion 100-dim int8 vectors, exact search ≈ 15 s single-thread;
HNSW at `M = 16, ef = 96` answers in **4 ms at recall 0.90**. That is the
value proposition in one line — 3,750× faster for a tenth of your results
being imperfect.

---

## 12. Debugging recipes

```
  SYMPTOM → CAUSE → FIX
  ══════════════════════════════════════════════════════

  Recall good offline, bad in production
    → queries are out-of-distribution
    → measured below; raise ef, or fix the encoder

  Recall fell over months, corpus size flat
    → churn rot (§9.3). Check reachable/live.
    → rebuild; then schedule rebuilds

  p99 climbing, p50 flat
    → tombstone accumulation (§9.2) or segment count
    → compact / force-merge / vacuum

  Filtered queries return too few or wrong results
    → post-filtering (§10.2)
    → inline filter, ACORN, or partial index

  Recall stuck below 0.9 whatever ef you set
    → M too small; graph is the ceiling (§6.4)
    → rebuild with larger M

  Build takes hours and CPU is idle
    → maintenance_work_mem / disk-based build (§7.4)

  One shard much worse than the others
    → insertion-order effect (§8), up to 12 points
```

The out-of-distribution case deserves its own numbers because it is the
most common "the benchmark lied" incident. Same 100,000-vector index, three
query sets:

| Query distribution | recall@ef=64 | recall@ef=512 |
|---|---|---|
| in-distribution | 0.9966 | 1.0000 |
| different cluster centres | 0.6294 | 0.9636 |
| pure Gaussian noise | 0.6370 | 0.9686 |

A query drawn from outside the corpus's cluster structure loses **37 recall
points at the same `ef`**, and needs 8× the beam to recover. The index did
not change. Nothing is broken. The graph's edges encode the *corpus*
geometry, and a query that lands in a void has no dense neighbourhood to
descend into. If your production queries are short and your indexed
documents are long, you are in this regime — and the fix is an encoder that
maps queries and documents into the same region, not a bigger `ef`.

---

## 13. Why not the alternatives

### 13.1 Brute force

Still correct below roughly 10,000–100,000 vectors, and always correct as
the fallback for a highly selective filter (§10.5). Qdrant's
`full_scan_threshold` (default 10,000 KB) exists precisely to make this
switch automatic. Doc 12 §6 costs it exactly; do not index a corpus that a
`memcpy` could answer.

### 13.2 Flat NSW — the "H" may not be earning its keep

The most interesting recent challenge to HNSW is that the hierarchy might
be unnecessary. Munyampirwa, Lakshman and Coleman
(arXiv:2412.01940, *Down with the Hierarchy: The 'H' in HNSW Stands for
"Hubs"*) show that on **high-dimensional** datasets a flat navigable small
world graph matches HNSW's latency and recall with less memory. Their
explanation — the **Hub Highway Hypothesis** — is that in high dimensions
hubness (a few points appearing in a disproportionate number of neighbour
lists, see doc 12) spontaneously creates a well-connected set of hub nodes
that performs the hierarchy's job for free. Their implementation is
FlatNav.

My §5.5 ablation reproduces the shape of this at small scale: flat and
hierarchical reach identical recall (0.9913 versus 0.9900); the hierarchy
buys 22% fewer distance computations. At `d = 32` with 10,000 points the
hierarchy still pays for itself; at `d = 768` with 10^8 points, the
published result says it largely does not, and it costs the 6.6% extra
link storage measured in §4.2.

**What to do with this.** Not "rip out the hierarchy" — every engine you
would deploy has it, and the constant factor is real at moderate dimension.
But it does mean the hierarchy is not where the magic lives. **The
neighbour-selection heuristic is.** If you remember one thing from this
document, that is it.

### 13.3 IVF and IVF-PQ

Partition the space with k-means, probe `nprobe` cells. Far cheaper to
build, far cheaper in memory, trivially supports deletion (remove from a
posting list), and degrades gracefully with filters because you can
intersect posting lists. It loses on the recall-latency curve at high
recall, and it needs a training step that goes stale under drift. Doc
[14](14-IVF-PQ-and-DiskANN.md) covers it properly.

### 13.4 DiskANN / Vamana

A single flat graph built with `RobustPrune`, which is the §5.3 heuristic
with a slack factor `α` (typically 1.2) that keeps more long edges,
designed so the graph is searchable from SSD with a small in-RAM
compressed-vector cache. It is the right answer when your index does not
fit in RAM — and per Indyk and Xu it is the only member of this family with
a proven query-time bound (slow-preprocessing variant, bounded intrinsic
dimension). FreshDiskANN adds proper streaming updates and deletion.

### 13.5 LSH

Doc [07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
covers it. It has the guarantees graph methods lack and loses on measured
recall-per-microsecond by an order of magnitude on dense vectors. It
remains the right tool for set similarity and for near-duplicate detection
at trillion scale, where the guarantee and the shuffle-friendliness matter
more than the constant.

```
  THE CHOICE, IN ONE PICTURE
  ══════════════════════════════════════════════════════

  fits in RAM?  ──no──→  DiskANN / IVF-PQ on SSD
       │yes
       ▼
  N < 10^5?     ──yes─→  brute force. Stop.
       │no
       ▼
  heavy deletes / churn?  ──yes─→  IVF, or HNSW with a
       │no                          scheduled rebuild
       ▼
  tight filters (<5%)?    ──yes─→  filterable HNSW,
       │no                          partial indexes,
       ▼                            or planner fallback
  HNSW, M=16..32, efC=200
```

---

## 14. Summary: what you should now be able to explain

- [ ] Why a pure k-NN graph fails: all edges short, greedy descent sticks
      in local minima, and the graph is connected but not navigable.
- [ ] Kleinberg's condition — long-link probability `∝ r^(−d)` — and why
      "edges at every distance scale in equal measure" is the actual
      requirement for greedy routing in `O(log²N)`.
- [ ] How NSW gets that distribution for free from insertion order, and why
      HNSW's layers are that same scale separation made addressable.
- [ ] Layer assignment `l = ⌊−ln(U)·mL⌋` with `mL = 1/ln(M)`, and the
      measured 1/M decay: 10^6 → 62,249 → 3,906 → 228 → 12 at `M = 16`.
- [ ] The zoom argument for logarithmic search, *and* its honest limits:
      no proof for HNSW, hard instances from Indyk–Xu, and a measured
      `ef ∝ N^0.65` when you hold recall fixed instead of holding `ef`
      fixed.
- [ ] The neighbour-selection heuristic — keep `e` only if
      `d(e,r) ≥ d(e,q)` for every already-kept `r` — as an approximate
      relative-neighbourhood graph, and the measured 12.9-point recall
      difference it makes at equal query cost.
- [ ] Why the naive graph has *more* edges (12.04 versus 9.69 mean degree)
      and *worse* recall, and strands 342 of 10,000 nodes.
- [ ] `M` versus `efConstruction` versus `efSearch`: which are permanent,
      which is per-request, and the self-test that tells you when
      `efConstruction` is high enough.
- [ ] The exact memory formula, validated to 0.1 B/vector, and the
      inversion it reveals: the graph is 6% of a fp32 index and **65% of a
      binary-quantised one**.
- [ ] Why tombstones cost latency (6.8×) and memory (5×) but *not* recall,
      and why churn costs recall (0.997 → 0.936 over ten rounds) that only
      a rebuild recovers.
- [ ] Unreachable points: out-edges but no in-edges, 3–4% after 3,000
      cycles, and the BFS-from-entry-point check that detects it.
- [ ] Why a soft delete is not an erasure, and what *Ghost Vectors* means
      for your GDPR story.
- [ ] Why post-filtering yields recall 0.087 at 0.1% selectivity no matter
      how much you over-fetch, what ACORN-1 does about it, and why below
      ~0.5% selectivity the right answer is a brute-force scan.
- [ ] What actually differs between hnswlib, Faiss, Lucene and pgvector —
      one graph versus per-segment graphs versus a graph in 8 KB pages —
      and how that changes deletes, filters and failure modes.

**Next:** [IVF, Product Quantisation and DiskANN](14-IVF-PQ-and-DiskANN.md)
takes the other three levers from doc 12 — cheaper candidates, fewer
dimensions, smaller corpus — and shows why the index that beats HNSW on
memory loses to it on the recall curve, and what you build when the corpus
does not fit in RAM at all.

Sideways: doc [15](15-Inverted-Indexes-and-Top-k.md) for the lexical half
of retrieval (hybrid search is these two fused, and inherits every
filtering trade-off in §10); doc
[08](../Part-2-Randomised-and-Approximation/08-Randomized-Algorithms.md)
for why a randomised level assignment gives concentration bounds you can
actually trust.

---

## References

**Foundational**

- Malkov, Yashunin. *Efficient and robust approximate nearest neighbor
  search using Hierarchical Navigable Small World graphs.* IEEE TPAMI
  42(4), 2020. arXiv:1603.09320. The source of every algorithm here.
- Malkov, Ponomarenko, Logvinov, Krylov. *Approximate nearest neighbor
  algorithm based on navigable small world graphs.* Information Systems 45
  (2014). NSW, the flat predecessor.
- Kleinberg. *The small-world phenomenon: an algorithmic perspective.*
  STOC 2000. The `r = d` navigability condition in §3.1.
- Watts, Strogatz. *Collective dynamics of 'small-world' networks.* Nature
  393 (1998).
- Toussaint. *The relative neighbourhood graph of a finite planar set.*
  Pattern Recognition 12 (1980). The lune test behind §5.3.

**Theory and limits**

- Indyk, Xu. *Worst-case performance of popular approximate nearest
  neighbor search implementations: guarantees and limitations.* NeurIPS
  2023. arXiv:2310.19126.
- Prokhorenkova, Shekhovtsov. *Graph-based nearest neighbor search: from
  practice to theory.* ICML 2020.
- Diwan et al. *Navigable graphs for high-dimensional nearest neighbor
  search: constructions and limits.* NeurIPS 2024.
- Munyampirwa, Lakshman, Coleman. *Down with the hierarchy: the 'H' in
  HNSW stands for "hubs".* arXiv:2412.01940. FlatNav.

**Updates, deletion, maintenance**

- Xiao, Zhan, Xi, Hou, Liao. *Enhancing HNSW index for real-time updates:
  addressing unreachable points and performance degradation.*
  arXiv:2407.07871 (2024). MN-RU; the 3–4% unreachable measurement.
- Chakraborttii, García Alvarado, Abdulofizova, Dwivedi. *Ghost vectors:
  soft-deleted embeddings remain reconstructible in HNSW vector
  databases.* arXiv:2606.18497 (June 2026).
- Ponomarenko. *Three algorithms for merging hierarchical navigable small
  world graphs.* arXiv:2505.16064 (2025).
- Elliott, Clark. *The impacts of data, ordering, and intrinsic
  dimensionality on recall in hierarchical navigable small worlds.*
  arXiv:2405.17813 (2024). The 12-point insertion-order result.

**Filtered search**

- Patel, Kraft, Guestrin, Zaharia. *ACORN: performant and
  predicate-agnostic search over vector embeddings and structured data.*
  PACMMOD / SIGMOD 2024. arXiv:2403.04871.
- Kim, Choe. *RACORN-1: adaptive recall-preserving speedup for
  low-selectivity filtered vector search.* arXiv:2607.00768 (July 2026).
- Gollapudi et al. *Filtered-DiskANN: graph algorithms for approximate
  nearest neighbor search with filters.* WWW 2023.
- Qdrant. *Filtered vector search: what ACORN fixes, and what fixes
  ACORN.* 7 August 2026. The selectivity tables in §10.4.
- Elastic. *Filtered HNSW and kNN search in Lucene and Elasticsearch.*
  The ACORN-1 adaptation and its 40% / 10% thresholds.
- Vespa. *Additions to HNSW: ACORN-1 and adaptive beam search.*
  `filter-first-threshold`, `exploration-slack`.

**Implementations, verified September 2026**

- hnswlib v0.9.0 (March 2026) — reference implementation, `mark_deleted`,
  `replace_deleted`, documented thread-safety contract.
- Faiss v1.15.0 (August 2026) and v1.14.2–1.14.3 — visited-table reuse,
  hash-set threshold 500k → 10M, `prune_headroom`, persistent add locks.
- Apache Lucene 10.5.1 (August 2026); ACORN-1 since 10.2;
  `IncrementalHnswGraphMerger`; defaults `maxConn = 16`,
  `beamWidth = 100`. Apache Solr 10 exposes ACORN (March 2026).
- pgvector 0.8.6 (July 2026); defaults `m = 16`, `ef_construction = 64`,
  `hnsw.ef_search = 40`; iterative scans since 0.8.0; HNSW vacuum
  corruption fixes in 0.8.3 / 0.8.4 (June 2026).
- Qdrant — `m = 16`, `ef_construct = 100`, `full_scan_threshold` 10,000 KB,
  filterable HNSW via `payload_m`, `deleted_threshold` /
  `vacuum_min_vector_number`.
- Elastic. *HNSW graphs: speeding up merging* (April 2025) — the write
  amplification formula `1 + (9/10)·log₁₀(n/n₀)`.
- Vespa. *Billion-scale vector search, part two* — SPACEV-1B, `M = 16`,
  `ef = 96`, 4 ms at recall 0.90 versus ~15 s exact.

**Measured in this document.** Every number tagged "measured" was produced
on a 4-core aarch64 VM in September 2026 and is reproducible: hnswlib 0.8.0
on 100,000–800,000 synthetic clustered vectors at `d = 128` (200 Gaussian
clusters, `σ = 0.35`, in-distribution held-out queries, recall@10 against
exact NumPy k-NN) for §4.4, §6.2, §7.1, §9.2, §9.3, §10.2, §10.3 and §12;
a from-scratch instrumented Python HNSW on 10,000 points at `d = 32`,
`M = 8`, `efConstruction = 100` for the §5.5 ablation and the §5.4 micro
example; and a 10^6-draw simulation of the level assignment for §4.2. The
memory formula in §7.1 was derived from the layout and then checked against
serialised index sizes at four values of `M`, matching to 0.1 bytes per
vector.
