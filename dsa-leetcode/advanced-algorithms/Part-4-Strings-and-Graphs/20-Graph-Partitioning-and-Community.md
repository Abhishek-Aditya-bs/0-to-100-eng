# Graph Partitioning and Community Detection

> **Where this sits.** Twentieth document in **Advanced-Algorithms**, in
> **Part 4 (Strings and Graphs)**.
> [19 Advanced Graph Algorithms](19-Advanced-Graph-Algorithms.md) computed
> **exact structural answers** — shortest paths, SCCs, flows, matchings —
> on graphs that fit inside one process. This document starts where that
> assumption dies. The graph does not fit. It lives on 64 machines, or in
> 12 Cassandra token ranges, or as a 900 GB edge log in S3, and **every
> edge you cut becomes an RPC**, a cache miss, a superstep message, or an
> LLM call.
>
> **This doc owns:** what "a good cut" actually means (edge cut vs
> communication volume vs **fanout** vs **replication factor**), why
> balanced partitioning is not merely NP-hard but **inapproximable to any
> finite factor** in its strict form and why a 3% slack rescues it;
> **Kernighan-Lin** and **Fiduccia-Mattheyses** as the two local-refinement
> engines that still sit inside every modern partitioner; **multilevel
> partitioning** (METIS, KaMinPar, Mt-KaHyPar) as the workhorse —
> coarsen, partition, refine; **spectral partitioning** via the **Fiedler
> vector**, derived from the Laplacian quadratic form and bounded by
> Cheeger's inequality; **streaming one-pass** partitioning (LDG, Fennel,
> HDRF, buffered CUTTANA) for graphs too big to load; and then the
> unsupervised cousin — **community detection** via **modularity**,
> **Louvain**, **Leiden**, the **resolution limit**, and **label
> propagation**.
>
> Then it cashes all of that in: sharding a social graph (Facebook's
> Social Hash, with production numbers), minimising cross-partition
> traffic in **Pregel**-style BSP jobs, and **knowledge-graph community
> summarisation** as shipped by GraphRAG — which is community detection
> wearing a retrieval costume. Cross-links:
> [GraphRAG and Structured Retrieval](../../AI-Engineering-in-Production/Part-3-Retrieval/15-GraphRAG-and-Structured-Retrieval.md),
> [Consistent Hashing and Partitioning](../../Distributed-Systems-Theory/Part-3-Replication-and-State/15-Consistent-Hashing-and-Partitioning.md),
> [Decompositions: LU, QR, Cholesky, eigen](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/04-Decompositions-LU-QR-Cholesky-Eigen.md).
>
> **Punchline:** a shard key is a graph partition whether you designed it
> as one or not. `user_id % 64` is a partitioner — a specifically **bad**
> one, and this document shows you the measurement that proves it and the
> four families of algorithm that beat it.

---

## 1. The felt problem: one number behind five incidents

Every one of these is a real shape of production pain, and all five are
the same quantity measured through a different instrument.

```
  ┌────────────────────────────────────────────────────────┐
  │ 1. FEED FANOUT. Users sharded by user_id % 64. One     │
  │    home feed needs ~200 friends' posts; they land on   │
  │    ~63 of 64 shards. p99 = max of 63 tail latencies.   │
  │ 2. THE SUPERSTEP THAT IS ONE WORKER. A Pregel step     │
  │    takes 41 s; worker 7 spends 39 s of it. Not CPU     │
  │    skew — message skew. Worker 7 owns the hubs.        │
  │ 3. THE 2-HOP QUERY. Graph DB on 8 nodes fans out 8×    │
  │    per hop; 3 hops is 512 RPCs for a traversal the     │
  │    single-node prototype answered in 4 ms.             │
  │ 4. THE GRAPHRAG BILL. Indexing 40k documents; the      │
  │    dominant cost line is one LLM call per community,   │
  │    and clustering produced 11,400 of them, not 900.    │
  │ 5. THE GNN SAMPLER. 88% of sampled neighbours live on  │
  │    another host. GPU utilisation: 9%.                  │
  └────────────────────────────────────────────────────────┘
```

**The one number.** In all five, the quantity that hurts is *the fraction
of edges whose endpoints live in different partitions* — or its
query-side twin, *how many partitions a single request must touch*. Call
them **cut ratio** and **fanout**. Neither appears on a default
dashboard. Both are computable in one pass over your edge table, and
computing them is usually the highest-value hour in the whole
investigation.

Here is that hour, run for you. Real graph: **SNAP `ego-Facebook`**
(McAuley & Leskovec, NIPS 2012) — 4,039 vertices, 88,234 undirected
edges, average degree 43.7, max degree 1,045. Split it into 8 shards
five different ways and measure.

| Partitioner (k=8) | Cut % | Imbalance | Fanout |
|---|---|---|---|
| `hash(id) % 8` | 87.7% | 1.01 | 6.95 |
| LDG, 1 pass | 19.8% | 1.00 | 3.04 |
| Fennel, 1 pass | 14.6% | 1.05 | 2.90 |
| Fennel, 5 restreams | 11.9% | 1.05 | 2.46 |
| Louvain + greedy packing | **3.6%** | 1.09 | **1.56** |

*Fanout* here is the average number of distinct shards touched by "fetch
this user and all of their friends". Hash partitioning touches **6.95 of
8 shards** for the average one-hop query. The community-aware assignment
touches **1.56**. That is a 4.5× reduction in RPCs per query, bought with
9% size imbalance instead of 1%.

> **Key idea.** Hash partitioning optimises the *one* metric that is easy
> to see (balance) and destroys the *one* that actually costs money
> (locality). It is the right default only when your access pattern is
> genuinely point lookups. The moment a request follows an edge, you are
> running a graph partitioner — the question is whether you chose it.

> **Java dev note.** You have already shipped a partitioner. A Kafka
> `Partitioner` returning `Utils.toPositive(murmur2(key)) % numPartitions`
> is exactly `hash(id) % k`: perfect balance, zero locality. When you
> later add a `StreamPartitioner` so that related keys co-locate and a
> `KTable` join stops going over the wire, you have hand-rolled a
> single-level Fennel with `alpha = 0`. Same for Cassandra's token-aware
> routing in the DataStax driver: it makes the *lookup* one hop, but it
> does nothing for the *traversal*, because the token ring knows nothing
> about your edges.

---

## 2. The idea in one picture

Every partitioner in this document lives on a two-dial control panel. You
cannot max both dials; the whole field is the study of the trade curve.

```
        CUT (edges crossing) ─── low is good
                    ▲
   natural          │
   communities  ●   │                     ● hash mod k
   (3.6% cut,       │                       (87.7% cut,
    imb 1.09)       │                        imb 1.01)
                    │
                    │   ● multilevel (METIS)
                    │     the useful corner
                    │
                    └──────────────────────────►
                  BALANCE (max load / mean) ── low is good

   ┌──────────────────────────────────────────────────┐
   │ The strict corner (perfect balance, min cut) is  │
   │ not merely hard: it admits NO finite-factor      │
   │ approximation unless P = NP (§4).                │
   │ Allowing 3% slack makes the problem tractable.   │
   │ That 3% is not a rounding error — it is the      │
   │ entire reason METIS exists.                      │
   └──────────────────────────────────────────────────┘
```

On a toy graph the difference is visible by eye: a hash split of two
four-cliques joined by one bridge cuts five edges; the community split
cuts one, because the hash never looked for the bridge. Everything below
is a method for finding that bridge **when the graph has a billion
vertices and the bridge is not one edge but a 40,000-edge seam**.

---

## 3. What "a good cut" means — four objectives, four systems

Before an algorithm, an objective. Picking the wrong one is the most
common way to spend a week partitioning and get no speedup.

### 3.1 The vocabulary, stated once

```
  G = (V, E)          n = |V|,  m = |E|
  P = {P_1 … P_k}     a partition: disjoint, covers V

  balance:   eps = (max_i |P_i|) / (n / k)  −  1
  edge cut:  cut(P) = |{ (u,v) ∈ E : part(u) ≠ part(v) }|
  comm vol:  vol(P) = Σ_v  ( |{ parts adjacent to v }| − 1 )
  fanout:    fan(v) = |{ part(w) : w ∈ N(v) ∪ {v} }|
  repl:      rf = ( Σ_v |{ parts holding a copy of v }| ) / n
```

**Read it as:** balance is how much bigger the fattest shard is than the
average; edge cut counts crossing edges; communication volume counts,
per vertex, how many *other* partitions it must talk to (not how many
edges go there); fanout is how many shards a one-hop query touches;
replication factor is the average number of machines holding a copy of a
vertex under an edge-partitioning scheme.

- `k` — number of partitions (shards, workers, machines)
- `N(v)` — neighbours of `v`
- `eps` (ε) — imbalance; the industry writes the constraint as
  `|P_i| ≤ (1 + ε)·n/k`
- `part(u)` — the partition owning vertex `u`

### 3.2 Which objective predicts which system's pain

| Objective | Minimises | Right when |
|---|---|---|
| Edge cut | crossing edges | messages are per-edge (BSP) |
| Comm. volume | vertex-to-partition pairs | messages are combined per vertex |
| Fanout | shards per query | request/response DB traversals |
| Replication factor | vertex copies | vertex-cut engines, GNN feature pull |

**The classic mistake.** Optimising edge cut when your engine has
**combiners**. In Pregel with a combiner, a vertex with 300 edges into
partition 3 sends **one** combined message, not 300. Edge cut counts 300;
your network counts 1. The objective that matches is communication
volume — which is why METIS ships `-objtype=vol` alongside
`-objtype=cut`, and why the hypergraph formulation (below) exists.

> **Key idea.** Edge cut is the objective everyone reports because it is
> the easiest to compute. Communication volume and fanout are the
> objectives that correlate with wall-clock time. When you see a paper
> improve edge cut by 20% and runtime by 2%, you are looking at an
> objective mismatch, not a bad algorithm.

### 3.3 Edge cut vs vertex cut, and the power-law problem

Two ways to split a graph. They fail differently.

```
  EDGE CUT (partition the vertices): each vertex on
  exactly one machine; some EDGES span machines, and
  those edges cost messages.

        P0 │ P1
      a──b │ d──e        cut = 1 (b—d)
         ╲ │ ╱           every vertex stored once
          c─┘

  VERTEX CUT (partition the edges): each edge on
  exactly one machine; some VERTICES are REPLICATED,
  and the replicas need syncing.

        P0        P1
      a──b      d──e     c is a mirror: it exists on
       ╲ ╲       ╱       both, one copy is the master
        c(1)   c(2)
```

**Why vertex cuts exist at all.** Real graphs are power-law. A vertex
with 1.4 million followers cannot live on one machine without that
machine becoming the job. PowerGraph (Gonzalez et al., OSDI 2012) made
the case: cut the *hubs*, not the graph. GraphX inherited this; so did
most GNN training stacks.

**The cost of a random vertex cut, derived.** Assign each edge to one of
`p` machines uniformly at random. A vertex `v` of degree `d` appears on a
machine only if at least one of its `d` edges landed there:

```
  E[ replicas of v ] = p · ( 1 − (1 − 1/p)^d )
```

**Read it as:** for each of the `p` machines, the chance that *none* of
`v`'s `d` edges landed on it is `(1 − 1/p)^d`; one minus that is the
chance it holds a replica; sum over machines.

- `p` — number of machines (partitions of the edge set)
- `d` — degree of vertex `v`

**Checked against reality.** On `ego-Facebook` with `p = 8`, this formula
predicts an average replication factor of **6.77**; hashing the actual
88,234 edges gives **6.80**. The formula is not a bound, it is the
answer. And 6.8 means the average vertex is stored on 6.8 of 8 machines
— random vertex cuts are *catastrophic* on dense graphs and only sane on
very sparse ones, which is why HDRF and grid schemes (§9.5) exist.

> **Java dev note.** Replication factor is memory amplification, and on
> the JVM it is worse than the number suggests. A replicated vertex is
> not `sizeof(long)` — it is a `HashMap.Node`, a mirror-state object, and
> a place in a `ConcurrentHashMap` on every host holding it. An `rf` of
> 6.8 on a 200-byte vertex payload turns 800 MB of vertex state into 5.4
> GB spread across the cluster, and every one of those bytes is a live
> object your G1 mixed collections must trace. This is the single most
> common reason a "graph fits in 8 × 64 GB" plan turns out not to.

---

## 4. Why it is hard: NP-hardness, and the specific shape of it

"NP-hard, use a heuristic" is the useless version of this section. The
useful version is: *hardness has a shape, and the shape tells you which
knob to loosen*.

### 4.1 The four hardness facts that matter

| Problem | Status | Source |
|---|---|---|
| Minimum bisection (exact halves) | NP-hard | Garey–Johnson–Stockmeyer 1976 |
| (k,1)-balanced partitioning | no finite-factor approx | Andreev–Räcke 2006 |
| (k,1+ε) bicriteria, ε > 1 | `O(log n)` approx | Andreev–Räcke 2006 |
| Modularity maximisation | NP-hard, APX-hard | Brandes et al., TKDE 2008 |

**Row 1** is standard: minimum bisection — split `V` into two *exactly*
equal halves minimising crossing edges — is NP-hard (Garey, Johnson &
Stockmeyer, *Theoretical Computer Science* 1(3), 1976).

**Row 2 is the interesting one.** Andreev & Räcke (*Theory of Computing
Systems* 39(6), 2006) proved the **perfectly balanced** `k`-way version
admits **no polynomial-time approximation with any finite factor** unless
P = NP. Not "no PTAS" — no constant, no `log n`, nothing. The reduction
is from 3-PARTITION: deciding whether a *zero-cut* perfectly balanced
partition exists is already NP-complete, and any finite-ratio
approximation would have to decide that question, because any multiple of
zero is zero.

**Row 3 is the escape hatch, and it is the whole engineering story.**
Relax "exactly `n/k`" to "at most `(1 + ε)·n/k`" and the problem becomes
approximable — `O(log² n)` for `ε ∈ (0,1]`, `O(log n)` for larger `ε`.
Allowing slack does not soften the hardness barrier; it changes its
category.

```
  ε = 0          ε = 0.03           ε = 1.0
  ──────         ────────           ───────
  NO finite      METIS default      bicriteria
  approximation  (ufactor=30) and   O(log n)
  exists at all  every shipping     approximation
                 partitioner        exists

  The whole practical field lives in the gap between
  "provably impossible" and "3% of shards are fat".
```

> **Key idea.** When someone asks why METIS defaults to a 3% imbalance
> tolerance rather than 0%, the answer is not "because it is easier". The
> answer is that at exactly 0% there is provably no approximation
> algorithm at all, and at 3% there is a heuristic that runs in near
> linear time and lands within a few percent of the best known cut. The
> slack is not a compromise on the solution; it is the precondition for
> having one.

**Row 4** covers community detection: maximising modularity is NP-hard
(Brandes, Delling, Gaertler, Görke, Hoefer, Nikoloski & Wagner, "On
Modularity Clustering", *IEEE TKDE* 20(2), 2008) and APX-hard. Louvain
and Leiden are greedy heuristics with no approximation guarantee, and
their outputs on the same graph with different seeds genuinely differ.

**For completeness on the "sparsest cut" side:** the ratio-cut relative
Sparsest Cut has an `O(√log n)` approximation via semidefinite
programming (Arora, Rao & Vazirani, JACM 56(2), 2009). It is beautiful
and nobody runs it on a billion edges — the SDP is the obstacle.

### 4.2 So what practitioners actually do

Loosen balance to `ε ∈ [0.01, 0.10]`; give up on optimality and target
"5× better than hash", which is easy and is enough; use local search
(KL/FM) despite its lack of guarantees; make that local search global by
running it at every resolution (multilevel); and if the graph will not
fit, take one pass and accept a 2–4× worse cut. Those are §5–§7 and §9,
in order. Local search first.

---

## 5. Kernighan-Lin: the swap that is allowed to lose

Kernighan & Lin, "An Efficient Heuristic Procedure for Partitioning
Graphs", *Bell System Technical Journal* 49(2):291–307, **1970**. It is
older than Unix and it is still, in modified form, inside METIS.

### 5.1 The setup and the gain formula, derived

Start with **any** balanced bisection `(A, B)`. Improve it by swapping a
vertex `a ∈ A` with a vertex `b ∈ B` — swapping keeps sizes equal for
free, which is why KL swaps pairs instead of moving singletons.

For a vertex `v`, define its external and internal costs:

```
  E_v = # edges from v to the OTHER side
  I_v = # edges from v to its OWN side
  D_v = E_v − I_v          (the "urge to leave")
```

**Read it as:** `D_v` is how much the cut would shrink if `v` teleported
to the other side and nothing else moved.

- `E_v` — v's edges crossing the current cut
- `I_v` — v's edges staying inside its own part
- `D_v` — v's *net* benefit from switching sides

Now swap `a` and `b` together. Move `a`: cut changes by `−D_a`. Move `b`:
cut changes by `−D_b`. But if the edge `(a,b)` exists, we double-counted
it — it was a cut edge that both moves credited themselves for removing,
and after the swap it is *still* a cut edge. Correct by `2·c(a,b)`:

```
  gain(a, b) = D_a + D_b − 2·c(a, b)

  where c(a,b) = 1 if edge (a,b) exists, else 0
                 (or the edge weight w(a,b))
```

**Read it as:** the number of cut edges you remove by swapping `a` and
`b`, after fixing the double count on the edge between them.

- `gain` — reduction in cut; positive is an improvement
- `c(a,b)` — weight of the direct edge between the swapped pair

### 5.2 The pass: why KL is allowed to make things worse

A greedy "swap while some gain is positive" gets stuck instantly. KL's
actual contribution is the **pass structure**:

```
  ONE KL PASS
  ═══════════
  1. Compute D_v for all v.
  2. Repeat n/2 times:
       pick the unlocked pair (a,b) with max gain
         — EVEN IF THAT GAIN IS NEGATIVE
       tentatively swap; LOCK a and b
       record g_1, g_2, … and update D of neighbours
  3. Let  G_i = g_1 + g_2 + … + g_i   (prefix sums)
     Find i* = argmax_i G_i.
  4. If G_{i*} > 0: keep the FIRST i* swaps, undo
     the rest. Unlock everything. Run another pass.
     Else: stop — this is a local optimum.
```

**Read it as:** simulate a whole sequence of forced swaps, then keep only
the best *prefix* of it. The forced-move rule lets the search walk
downhill through a barrier and cash in a bigger win on the far side.

### 5.3 Worked micro-example, with honest numbers

Eight vertices, thirteen edges. Verified by direct computation, not
sketched.

```
  V = {0..7}
  E = (0,1) (0,2) (0,3) (0,7) (1,3) (1,4) (2,3)
      (2,5) (3,4) (3,6) (4,5) (4,6) (5,7)

  Start:  A = {0,1,2,3}   B = {4,5,6,7}
  Cut edges: (0,7) (1,4) (2,5) (3,4) (3,6)  →  cut = 5

  D values on this partition
  ┌─────┬────┬────┬────┬─────┐
  │  v  │ dg │ E_v│ I_v│ D_v │
  ├─────┼────┼────┼────┼─────┤
  │  0  │  4 │  1 │  3 │ −2  │
  │  1  │  3 │  1 │  2 │ −1  │
  │  2  │  3 │  1 │  2 │ −1  │
  │  3  │  5 │  2 │  3 │ −1  │
  │  4  │  4 │  2 │  2 │  0  │
  │  5  │  3 │  1 │  2 │ −1  │
  │  6  │  2 │  1 │  1 │  0  │
  │  7  │  2 │  1 │  1 │  0  │
  └─────┴────┴────┴────┴─────┘

  ALL 16 initial gains g(a,b) = D_a + D_b − 2c(a,b):
        b=4   b=5   b=6   b=7
  a=0   −2    −3    −2    −4
  a=1   −3    −2    −1    −1
  a=2   −1    −4    −1    −1
  a=3   −3    −2    −3    −1
```

**Every single swap makes the cut worse.** A hill-climber stops here at
cut = 5. KL does not stop; it takes the least-bad move and keeps going:

```
  step  swap      gain   cumulative   cut after
  ────  ────────  ────   ──────────   ─────────
   1    3 ↔ 7      −1        −1           6
   2    1 ↔ 5      +2        +1           4   ◄ best prefix
   3    0 ↔ 6      −2        −1           6
   4    2 ↔ 4      +1         0           5

  argmax cumulative = step 2 (+1) → keep swaps 1 and 2,
  undo 3 and 4.  Final: A = {0,2,5,7}, B = {1,3,4,6}
  cut = 4, which is the OPTIMAL balanced bisection
  (verified by brute force over all 70 balanced splits).
```

That is the whole algorithm in one screen: it went **up** to 6 before
coming down to the optimum 4, and a greedy method could not have.

### 5.4 Cost, and the reason KL alone is not enough

| Property | KL |
|---|---|
| Time per pass | `O(n² log n)` (`O(n³)` naive) |
| Passes to converge | typically 2–6 |
| Partitions | 2 only (bisection) |
| Balance | exact, by construction |
| Quality | good on small/structured graphs |

Three limitations killed KL as a standalone method. It is **quadratic
per pass** — every step scans all `|A|·|B|` pairs, which at `n = 10^6` is
`2.5 × 10^11` evaluations per step. It does **bisection only**, so `k`-way
needs recursive bisection, which is greedy across levels and loses 5–15%
quality versus direct `k`-way. And it is **local**: KL's moves are
single-vertex-scale, so a cut that is wrong at the scale of ten thousand
vertices is invisible to it. Multilevel partitioning (§7) exists to fill
that third hole; Fiduccia-Mattheyses fixes the first.

---

## 6. Fiduccia-Mattheyses: the same idea in linear time

Fiduccia & Mattheyses, "A Linear-Time Heuristic for Improving Network
Partitions", *19th Design Automation Conference*, **1982**. Born in VLSI
placement, now the refinement kernel of essentially every serious
partitioner. Three changes to KL, each load-bearing.

### 6.1 The three changes

| Change | KL | FM |
|---|---|---|
| Unit of work | swap a pair | move **one** vertex |
| Balance | automatic | explicit constraint, checked |
| Gain lookup | scan all pairs | **bucket array**, `O(1)` |

**Single moves** decouple the move from a partner, which is what makes
`k`-way FM possible at all — with `k = 32` there is no meaningful notion
of "the pair to swap". The price is that balance is no longer free, so
FM carries the constraint explicitly: a move is *legal* only if the
destination stays under `(1 + ε)·n/k`.

### 6.2 The gain bucket structure

This is the data structure that turns `O(n²)` into `O(m)`. For unweighted
graphs a vertex's gain is bounded by its degree, so gains live in
`[−maxdeg, +maxdeg]` — a small integer range. Index an array by gain.

```
   GAIN BUCKETS for side A  (maxdeg = 5)

   gain  +3 │ [ v17 ] ⇄ [ v92 ]          ◄── max pointer
         +2 │ [ v3  ]
         +1 │ [ v44 ] ⇄ [ v8 ] ⇄ [ v61 ]
          0 │ [ v12 ]
         −1 │ [ v55 ]         (range: −maxdeg … +maxdeg)

   Each bucket: a doubly-linked list of vertices.
   Each vertex: a pointer to its own list node.

   pick best legal move : follow the max pointer   O(1)
   move v, update gains : per neighbour w, unlink and
        relink one or two buckets away         O(deg w)
   whole pass           : Σ_v O(deg v) = O(m)
```

**Why the gain of a neighbour changes by a bounded amount.** Moving `v`
from `A` to `B` changes, for each neighbour `w`, whether the edge `(v,w)`
is internal or cut — a swing of exactly one edge, so `w`'s gain moves by
at most `2·w(v,w)`. Constant-size bucket hops, never a re-sort.

> **Java dev note.** This is a **bucket queue**: a priority queue whose
> keys are small bounded integers, so you replace `O(log n)` heap
> operations with `O(1)` array indexing plus a linked-list splice. You
> have met the pattern before — Netty's `HashedWheelTimer` buckets
> timeouts by tick, and the Linux CFS runqueue buckets by priority level.
> The rule generalises: **when your priority key is a bounded small
> integer, a `PriorityQueue<Integer>` is the wrong data structure.** In
> Java, express the buckets as `int[] bucketHead` plus `int[] next` /
> `int[] prev` arrays indexed by vertex id — not `LinkedList<Vertex>` —
> or the pointer chasing and per-node allocation will eat the entire win.

### 6.3 The pass, and what modern implementations add

FM's pass is KL's: move every vertex once (locked after moving), even
through negative gains, then roll back to the best prefix. Complexity is
`O(m)` per pass, and **2–4 passes** is standard.

Three refinements separate a toy FM from a shipping one. **Boundary FM**
initialises the buckets with cut vertices only — nothing else can have
positive gain — and adds vertices as they become boundary. **Tie-breaking
matters more than it should**: with many equal gains (universal on
unweighted graphs), break ties towards the *larger* partition to buy
balance headroom and randomise the rest; published results differ by
several percent on this alone. And **flow-based refinement**, the 2020s
state of the art in KaHyPar and Mt-KaHyPar, replaces some FM passes with
an exact **max-flow/min-cut** on a corridor around the boundary — the
machinery from
[19 Advanced Graph Algorithms](19-Advanced-Graph-Algorithms.md) — costing
more per round and buying another 3–10% cut.

---

## 7. Multilevel partitioning: the actual workhorse

KL and FM see one vertex at a time. Real graphs are wrong at scale. The
multilevel scheme — Hendrickson & Leland, then Karypis & Kumar's **METIS**
(*SIAM J. Sci. Comput.* 20(1):359–392, 1998) — fixes this with one idea:
**shrink the graph until a local move is a global move.**

### 7.1 The V-cycle

```
  n = 12,000,000
  ┌────────────────────────────────────┐
  │ G0  ●●●●●●●●●●●●●●●●●●●●●●●●●●●●●  │   n
  └────────────────┬───────────────────┘
       COARSEN     │  match heavy edges + collapse
  ┌────────────────▼───────────────────┐
  │ G1  ●●●●●●●●●●●●●●                 │   ~n/2
  └────────────────┬───────────────────┘
                  ⋮   (≈ 20–25 levels)
  ┌────────────────▼───────────────────┐
  │ Gk  ●●●●   ~20·k vertices          │
  │     ► INITIAL PARTITION here: it   │
  │       is cheap enough to try 4–10  │
  │       times and keep the best      │
  └────────────────┬───────────────────┘
       UNCOARSEN   │  project labels down,
                   │  then boundary-FM refine
  ┌────────────────▼───────────────────┐
  │ G0  final partition                │
  └────────────────────────────────────┘
```

**Why it works, stated precisely.** Contract vertices `u` and `v` into a
supervertex `uv` with weight `w(u)+w(v)` and merged incidence. Then
**every partition of the coarse graph maps to a partition of the fine
graph with exactly the same cut weight** (the contracted edge is never
cut, by construction), and the balance constraint is preserved because
weights add. So the coarse problem is a *restriction* of the fine
problem, not an approximation of it — and one FM move at level 12 is a
coordinated relocation of ~4,000 original vertices. That is how a local
search escapes a large-scale local optimum.

### 7.2 The three phases, concretely

**Coarsening — heavy-edge matching (HEM).** Visit vertices in random
order; match each unmatched `v` to its unmatched neighbour across the
*heaviest* incident edge, then collapse all matched pairs. Heaviest-first
hides the most weight inside supervertices, leaving less weight available
to be cut. Typical reduction is ~0.5× per level; stop at `|V| ≤ 20·k`.
Cost is `O(m)` per level, so the geometric series makes coarsening `O(m)`
overall. Degenerate case worth knowing: **hubs match badly** — a star
matches one leaf per level, so coarsening stalls. Production partitioners
add **2-hop matching** (match two leaves of the same hub to each other)
for exactly this, and it matters far more on social graphs than on
meshes.

**Initial partitioning.** On a few hundred vertices anything works:
greedy graph-growing from a random seed, recursive spectral bisection, or
BFS regions. METIS runs it `ncuts` times and keeps the best. This is the
main entry point for randomness, and why two METIS runs with different
seeds differ by a few percent.

**Uncoarsening + refinement.** Project labels from `G_{i+1}` to `G_i`
(each supervertex hands its label to its constituents), then run boundary
FM for `-niter` passes (default 10 for `k`-way in METIS 5). The cut can
only improve, because the projected partition is a feasible start with
identical cut.

### 7.3 Running METIS for real

As of **September 2026**, `KarypisLab/METIS` **5.2.1** is the current
serial release (it needs `GKlib` built separately — the most common
build failure), `ParMETIS` **4.0.3** is the MPI version, and the
research frontier has moved to shared-memory parallel partitioners.

```
  gpmetis graph.metis 32 \
      -ptype=kway        # direct k-way (default), not rb
      -objtype=cut       # or: vol  ◄─ use with combiners
      -ufactor=30        # imbalance = 1 + 30/1000 = 1.03
      -ncuts=4           # 4 initial partitions, keep best
      -niter=10          # FM passes per uncoarsening level
      -contig            # force contiguous partitions
      -seed=42           # reproducibility; do set this

  Input format, line 1:  <n> <m> [fmt] [ncon]
  then one line per vertex listing its neighbours,
  1-indexed. fmt=011 means vertex weights AND edge
  weights are present.
```

The knobs that actually change outcomes, in order: `ufactor` (loosening
1.03 → 1.10 typically buys 10–25% cut), `objtype`, `ptype`, then
everything else.

### 7.4 Real numbers, as of September 2026

| Tool | Scale / result | Note |
|---|---|---|
| METIS 5.2.1 | 10–50% better cut than spectral | Karypis–Kumar 1998 |
| METIS 5.2.1 | 1–2 orders faster than spectral | same |
| KaMinPar | 2·10⁹ edges, 16 cores, **53 s** | Gottesbüren et al. 2021 |
| KaMinPar + sparsify | geo-mean 0.48 s → **0.37 s** | arXiv 2504.17615, 2025 |
| Mt-KaHyPar | hypergraphs, k > 1024, deterministic mode | shared-memory |

The 2025 sparsification result (Linear-Time Multilevel Graph Partitioning
via Edge Sparsification) is worth internalising: dropping a principled
subset of edges *before* coarsening cost 1% cut on average and cut
runtime ~23%, and beat Cuttana's cuts by 66% on their benchmark set.
Sparsify-then-partition is the current direction of travel.

> **Java dev note.** No JVM partitioner is competitive with METIS or
> KaMinPar, and you should not write one. The shipping pattern is: export
> the graph to CSR (`int[] rowPtr`, `int[] colIdx`), shell out or JNI into
> the C partitioner, read back an `int[] part` of length `n`, and keep it
> as your routing table. The V-cycle shape itself, though, is one you
> already run: it is **tiered compaction** — do the expensive global
> decision on a small summary, then push refinements down the levels. If
> that framing helps you remember `coarsen → solve → project → refine`,
> it has earned its place.

---

## 8. Spectral partitioning and the Fiedler vector

This is where the graph turns into a matrix and
[linear algebra](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/04-Decompositions-LU-QR-Cholesky-Eigen.md)
does the work. It is no longer the fastest method, but it is the one that
tells you *whether your graph is partitionable at all*. For the other
half of the spectral story — PageRank, stationary distributions and
power iteration — see
[21 Spectral Methods and PageRank](21-Spectral-Methods-and-PageRank.md).

### 8.1 The Laplacian and its quadratic form

```
  L = D − A

  D = diag(deg(v))        A = adjacency matrix
  L is n×n, symmetric, positive semidefinite
```

The single fact everything rests on:

```
  xᵀ L x  =  Σ over edges (u,v) ∈ E  of  ( x_u − x_v )²
```

**Read it as:** the Laplacian quadratic form of a vector is the total
squared disagreement across edges. Smooth-along-edges vectors have small
value; vectors that flip sign across many edges have large value.

- `x` — any vector in `ℝ^n`, one number per vertex
- `x_u` — the entry of `x` at vertex `u`
- `L` — the graph Laplacian, shape `(n × n)`

**Now encode a bisection.** Let `x_u = +1` for `u ∈ A` and `x_u = −1` for
`u ∈ B`. Internal edges contribute `0`; each cut edge contributes
`(+1 − (−1))² = 4`. So minimum bisection is exactly:

```
  cut(A, B) = ( xᵀ L x ) / 4        with x ∈ {−1, +1}^n
  balance   ⇔  Σ_u x_u = 0   ⇔   x ⟂ 1
```

**Read it as:** minimise a quadratic form over the `{−1,+1}` cube subject
to being orthogonal to the all-ones vector.

- `1` — the all-ones vector; `x ⟂ 1` means equal numbers on each side

The discrete constraint is what makes it NP-hard, so **relax it**: allow
`x ∈ ℝ^n` with `‖x‖ = √n`. Courant-Fischer then says the minimiser of
`xᵀLx` subject to `x ⟂ 1` is the eigenvector of the second-smallest
eigenvalue:

```
  λ_1 = 0 always,  eigenvector = 1
  λ_2 = min over x ⟂ 1 of  ( xᵀ L x ) / ( xᵀ x )
       = the ALGEBRAIC CONNECTIVITY  (Fiedler, 1973)
  the argmin is the FIEDLER VECTOR
```

**Read it as:** among all balanced real-valued labellings, the Fiedler
vector is the smoothest — it disagrees least across edges — and `λ_2`
measures how much disagreement is unavoidable.

- `λ` (lambda) — an eigenvalue of `L`
- `λ_2` — zero exactly when the graph is disconnected, small when it is
  *nearly* disconnected

### 8.2 Rounding: sign, median, or sweep

The relaxation gives real numbers; you need a partition. Three roundings,
and the choice is not cosmetic:

| Rounding | Rule | Gives |
|---|---|---|
| Sign | `x_v < 0` → A | best cut, no balance |
| Median | `x_v ≤ median` → A | exact balance, worse cut |
| Sweep | sort by `x_v`, try all prefixes | best conductance |

**Measured on `ego-Facebook`** (n=4,039, m=88,234), computed with
shift-invert Lanczos:

```
  λ_2 (combinatorial L) = 0.01815

  sign split   : 754 / 3285 vertices,   40 cut edges (0.05%)
  median split : 2020 / 2019 vertices, 606 cut edges (0.69%)
  random split : 2020 / 2019 vertices, ~44,000 (49.8%)
```

Read that table twice. The sign split finds a 40-edge seam in an 88,234
edge graph — a genuinely near-disconnected lump of 754 people — but
gives you a 19%/81% split, useless as a shard plan. Forcing balance
costs 15× more cut edges, and is *still* 70× better than random.

### 8.3 Cheeger's inequality: what λ₂ actually promises

Using the **normalized** Laplacian `L_norm = I − D^(−1/2) A D^(−1/2)` and
conductance `h(G) = min over S of cut(S) / min(vol S, vol S̄)`:

```
  λ_2 / 2   ≤   h(G)   ≤   √( 2 · λ_2 )
```

**Read it as:** the spectral gap brackets the true best conductance from
both sides — so a small `λ_2` *proves* a good cut exists, and a large
`λ_2` *proves* none does. And the sweep cut over the Fiedler vector
achieves the right-hand bound, so the algorithm is as good as the theory.

- `h(G)` — conductance; the "bottleneck ratio" of the graph
- `vol(S)` — sum of degrees in `S`
- `S̄` — the complement of `S`

**Checked on the same graph:** normalized `λ_2 = 0.00084`, so Cheeger
brackets `h(G)` into `[0.00042, 0.0409]`. The sweep cut found
`h = 0.0027` — inside the window, 6× better than the lower bound, 15×
better than the upper. Both bounds are loose and both are true; this is
the normal experience.

> **Key idea.** `λ_2` is the number to compute *before* you invest in a
> partitioning pipeline. If normalized `λ_2` is large (say > 0.1), the
> Cheeger upper bound says no good cut exists, your graph is an expander,
> and no partitioner — METIS, Leiden, or a research prototype — will
> save you. Replicate or redesign the access pattern instead. This
> single scalar has cancelled more doomed projects than any benchmark.

### 8.4 Cost, and why multilevel won

You never form `L` densely: run **Lanczos** or **LOBPCG** with sparse
mat-vecs, each `O(m)`. The trouble is that `λ_2` sits at the *bottom* of
the spectrum where convergence is slow, so people reach for shift-invert
— which needs a sparse factorisation of `L` and blows up in memory. My
4,039-vertex run took 0.34 s; the same code on 100M edges does not
finish.

| Method | Time on 10⁶–10⁹ edges | Quality |
|---|---|---|
| Spectral (Lanczos) | minutes to hours | good |
| Multilevel (METIS) | seconds to minutes | 10–50% better cut |

Karypis & Kumar's 1998 result — better cuts *and* one to two orders of
magnitude faster — ended spectral partitioning as a production
partitioner. What survives: **spectral clustering** (`k` eigenvectors
then k-means; Shi & Malik's normalized cut, still the reference in image
segmentation); **`λ_2` as a diagnostic** (§8.3), cheap and decisive;
**initial partitioning inside multilevel**, on the tiny coarsest graph
where a global view is exactly what you want; and **spectral
embeddings**, the same low-rank object as in
[SVD and PCA](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/05-SVD-and-PCA.md).

> **Java dev note.** If you ever do run Lanczos on the JVM, the inner
> loop is one sparse mat-vec: `for (i) for (j = rowPtr[i]; j <
> rowPtr[i+1]; j++) y[i] += val[j] * x[colIdx[j]];` — CSR in primitive
> arrays, no boxing. This is byte-for-byte the same kernel as a PageRank
> iteration (see
> [Markov Chains](../../Mathematics-and-Statistics/Part-3-Probability/19-Markov-Chains-and-Stochastic-Processes.md)),
> and it is memory-bandwidth-bound, not compute-bound: the `x[colIdx[j]]`
> gather misses cache on every access. Reordering vertices so that
> neighbours have nearby ids — which is *itself* a partitioning problem —
> is worth 2–4× on this loop, and is why "bandwidth-reducing ordering"
> (METIS's `ndmetis`, Cuthill-McKee) exists in the same library.

---

## 9. Streaming and one-pass partitioning

METIS needs the graph in memory in CSR form. At 10¹⁰ edges that is
hundreds of gigabytes, and often the graph does not exist as a file at
all — it exists as a Kafka topic or an append-only edge log. You get
**one pass, bounded memory, and an immediate decision per vertex**.

### 9.1 The model

```
  for each vertex v arriving (with its edges to
  ALREADY-SEEN vertices):
        choose part(v) ∈ {1..k}   ── irrevocably
        state you may keep: an int[] of assignments
                            and k partition sizes
        state you may NOT keep: the graph
```

Memory is `O(n + k)` — one `int` per vertex — which for 10⁹ vertices is
4 GB, fits one machine, and is a wildly different budget from holding
10¹⁰ edges. This is an **online algorithm** in the sense of
[10 Online Algorithms](../Part-2-Randomised-and-Approximation/10-Online-Algorithms.md):
decisions are irrevocable and you are measured against the offline
optimum.

### 9.2 LDG and Fennel

**LDG** (Linear Deterministic Greedy; Stanton & Kliot, KDD 2012) —
"join your friends, unless that shard is full":

```
  score_LDG(v, i) = |N(v) ∩ P_i| · ( 1 − |P_i| / C )
  assign v to argmax_i score
```

**Read it as:** count how many of `v`'s already-placed neighbours sit in
partition `i`, then multiply by a penalty that fades linearly to zero as
that partition fills.

- `C` — capacity, usually `n/k` (or `(1+ε)n/k`)
- `|N(v) ∩ P_i|` — placed neighbours of `v` in partition `i`

**Fennel** (Tsourakakis, Gkantsidis, Radunovic & Vojnovic, WSDM 2014)
replaces the multiplicative penalty with an **additive, convex** one,
which is the better-behaved formulation:

```
                                        γ           γ−1
  score_F(v, i) = |N(v) ∩ P_i|  −  α · ───  · |P_i|
                                        2

  with   γ = 1.5   and   α = m · √k / n^1.5
```

**Read it as:** gain one point per neighbour you join, and pay a price
that grows superlinearly with how big that partition already is; `α`
sets the exchange rate between "one more local edge" and "one more
vertex of imbalance".

- `γ` (gamma) — convexity exponent; `γ = 1` is no balance pressure,
  `γ = 2` is a plain linear penalty, `γ = 1.5` is the published sweet
  spot
- `α` (alpha) — scaling constant chosen so the two terms are comparable
  at typical partition sizes
- `m`, `n`, `k` — edges, vertices, partitions

The convexity is the point: with `γ > 1` the marginal cost of adding to a
big partition keeps rising, so balance is self-correcting rather than a
cliff at capacity.

### 9.3 Measured, on the same real graph

`ego-Facebook`, `k = 8`, `α = 0.0632` from the formula above, hard cap at
1.05·n/k:

| Method | Cut % | Imbalance | Fanout |
|---|---|---|---|
| Hash | 87.7% | 1.01 | 6.95 |
| LDG, random order | 19.8% | 1.00 | 3.04 |
| Fennel, random order | **14.6%** | 1.05 | 2.90 |
| Fennel, BFS order | 38.0% | 1.05 | 3.56 |
| Fennel, 5 restreams | 11.9% | 1.05 | 2.46 |

Three things to take from this table.

**One pass is worth 6× over hashing** — 87.7% → 14.6% for one integer of
state per vertex and no extra I/O. If you hash-shard a graph today, this
is the cheapest large win available.

**Vertex order matters, and not in the folklore direction.** The
literature often reports BFS order helping; here BFS from the
highest-degree hub was **2.6× worse** than random, because it poured one
dense community into a partition, hit the cap, then scattered the rest of
that community over the other seven. Measure it on *your* graph rather
than inheriting the claim.

**Restreaming closes most of the offline gap.** Re-run the stream with
the previous assignment visible for all neighbours (Nishimura & Ugander,
KDD 2013): five passes took 14.6% → 11.9%, each an `O(m)` scan.

### 9.4 Buffered streaming: the 2024–2026 state of the art

Pure one-pass partitioners make their worst decisions **early**, when
almost nothing has been placed. **CUTTANA** (Hajidehi, Sridhar & Seltzer,
*PVLDB* 18(1):14–27, 2024) buffers vertices instead of assigning them
immediately, then coarsens and refines over the buffer to recover a
partial global view. Reported: partition quality **6% to 59%** better
than streaming baselines (HDRF, Fennel, Ginger, HeiStream) — up to 19%
better than HeiStream on Twitter, 93% on UK07 — analytics runtime up to
**59%** faster, and graph-database query throughput up to **23%** higher
**without** hurting tail latency. That last clause matters
operationally: many partitioning wins quietly trade p99 for throughput.
The 2025 sibling, **Triparts** (*PVLDB* vol 18), targets preserving
community structure rather than raw cut — the right objective when the
consumer is a clustering or GraphRAG pipeline, not a BSP job.

### 9.5 Streaming vertex cuts: HDRF and the grid

If your engine is edge-partitioned (§3.3), stream **edges** and place
each on the machine that minimises expected replication.

- **HDRF** (Petroni et al., CIKM 2015) — *High Degree Replicated First*.
  Track a running degree estimate per vertex; when placing `(u,v)`,
  prefer a machine already holding the **lower-degree** endpoint, i.e.
  deliberately replicate hubs. A hub will be replicated everywhere
  regardless, so spend the locality budget on the tail.
- **Grid / 2D hashing** — arrange the `p` machines in a `√p × √p` grid;
  `u` may use only machines in row `hash(u)`, `v` only column `hash(v)`,
  and the edge goes at the intersection. Replication is then bounded by
  `2√p − 1` at any degree, with zero coordination: for `p = 64` a hard
  ceiling of 15, versus the 6.8 *average* of random placement.

> **Java dev note.** Fennel is implementable as a Kafka `Partitioner` and
> people do it, but be honest about the state: you need `part(w)` for all
> already-seen neighbours `w`, which is an `int[]` of size `n` living in
> the producer. At 10⁸ vertices that is a 400 MB primitive array — fine
> off-heap in a `MappedByteBuffer` or a Chronicle Map, catastrophic as a
> `HashMap<Long,Integer>` (roughly 48+ bytes per entry, and a heap your
> GC will not enjoy). The other trap: the partitioner runs on the
> producer's send path, so its p99 is your publish p99. Precompute
> assignments in a batch job and have the partitioner do an array lookup;
> do not compute Fennel scores inline.

---

## 10. Community detection: the same graph, a different question

Partitioning asks: *given `k` and a balance budget, minimise the cut.*
Community detection asks: *what groups are actually there?* — no `k`, no
balance constraint, wildly unequal sizes by design. On `ego-Facebook`,
Louvain returns **15 communities** of 19 to 548 vertices with a 3.6% cut.
No balanced partitioner would produce that, and for sharding you must
post-process it (§11.1). For *summarisation* — the GraphRAG case — the
unequal sizes are the answer, not a defect.

### 10.1 Modularity, derived from its null model

"Is this group a real community?" needs a baseline. Use the
**configuration model**: rewire the graph at random, keeping every
degree. In that ensemble the expected edge count between `i` and `j` is:

```
  E[ A_ij ]  =  ( k_i · k_j ) / ( 2m )
```

**Read it as:** `i` has `k_i` edge-endpoints to place; each lands on any
of the `2m` endpoints in the graph; `k_j` of them belong to `j`.

- `k_i` — degree of vertex `i`
- `m` — total edges; `2m` — total edge endpoints
- `A_ij` — 1 if edge `(i,j)` exists, else 0

Modularity sums the *excess* over that baseline, inside communities only:

```
           1                 k_i · k_j
  Q  =  ─────  Σ   [ A_ij − γ·─────────  ] · δ(c_i, c_j)
          2m   i,j                2m
```

**Read it as:** for every pair of vertices in the same community, add how
much more connected they are than chance predicts, normalised so `Q`
lands in roughly `[−0.5, 1]`.

- `δ(c_i, c_j)` (delta) — 1 when `i` and `j` share a community, else 0
- `γ` (gamma) — the **resolution**; `γ = 1` is classical modularity,
  higher `γ` penalises the null term harder and yields smaller groups
- `Q` — modularity; 0.3–0.7 empirically means real structure. Measured
  `Q = 0.835` on `ego-Facebook`, unusually high because ego networks are
  literally built out of communities.

**The move gain, which is what the algorithms compute.** Moving an
isolated vertex `i` into community `C`:

```
                k_i,in       Σ_tot · k_i
  ΔQ   =      ───────    −   ───────────
                  m              2 m²
```

**Read it as:** your edges into `C`, minus what a random vertex of your
degree would have had into a community of that total degree.

- `k_i,in` — edges from `i` into `C`
- `Σ_tot` — summed degree of the vertices already in `C`

*Verified:* on Zachary's karate club (`m = 78`), moving vertex 0
(`k_i = 16`, `k_i,in = 4`) into `C = {2,3,7,13}` (`Σ_tot = 25`) gives
`4/78 − (25·16)/(2·78²) = 0.018409`, matching a full recomputation of `Q`
to six decimals — `O(1)` per candidate move, no global rescan, which is
why Louvain is fast.

### 10.2 Louvain

Blondel, Guillaume, Lambiotte & Lefebvre (2008). Two phases, repeated.

```
  PHASE 1 — local moving
    every vertex starts in its own community
    repeat until no move improves Q:
      for each vertex i:
        remove i from its community, then place it in
        the neighbouring community with the best ΔQ
        (its own, if none is positive)

  PHASE 2 — aggregation
    build a NEW graph: one vertex per community, edge
    weights = summed weights between communities, and
    SELF-LOOPS = summed internal weights  ◄── essential
    then run phase 1 again on this smaller graph

  level 0  ● ● ● ● ● ● ● ● ● ● ● ●        n vertices
  level 1     ●⟲   ●⟲   ●⟲   ●⟲
  level 2         ●⟲         ●⟲
  level 3               ●⟲
      every level is a valid, coarser clustering
```

The self-loops are not bookkeeping trivia: they carry internal edge
counts upward so that `Q` on the aggregated graph equals `Q` on the
original. This is **the same coarsening move as multilevel partitioning**
(§7) — collapse, solve, repeat — with modularity instead of cut as the
objective, and with **no projection-and-refine on the way back down**.
That missing refine step is precisely the bug Leiden fixes.

Cost is near-linear in practice: `O(m)` per level, 3–6 levels. Measured
1.1 s for 88k edges in pure-Python NetworkX; C++ implementations handle
10⁸-edge graphs in minutes.

### 10.3 Leiden: what Louvain gets wrong

Traag, Waltman & van Eck, "From Louvain to Leiden: guaranteeing
well-connected communities", *Scientific Reports* 9:5233, 2019
(arXiv 1810.08473).

**The defect.** Louvain can emit a "community" that is **internally
disconnected**. The mechanism: a vertex `v` is the only bridge holding
community `C` together; later `v` finds a better `ΔQ` elsewhere and
leaves; nothing re-examines whether `C` is still connected; and after
aggregation `C` is one supervertex that can never be split again. The
paper's empirical finding is not marginal — **up to 25% of communities
badly connected and up to 16% disconnected**, worse when Louvain is run
iteratively.

```
  BEFORE                    AFTER v moves out
   a───b                     a───b
    ╲ ╱                       ╲ ╱
     v ◄── the only bridge      (v gone)
    ╱ ╲                       ╱ ╲
   c───d                     c───d
   community C               C is now TWO disconnected
                             pieces, still labelled "C",
                             and about to be collapsed
                             into one supervertex
```

I looked for this empirically — 156 Louvain communities on
`ego-Facebook` across 10 seeds, and 1,999 communities across 40
stochastic-block-model graphs — and found **zero** disconnected
communities. That is the honest picture: the failure is real, documented
at 16% on the paper's harder networks, and rare on clean ones. You cannot
tell which kind you have without checking, and checking is three lines
(§13.3).

**Leiden's fix — a refinement phase between local-moving and
aggregation:**

```
  1. LOCAL MOVING — a queue of "dirty" vertices rather
     than a full sweep. This alone makes Leiden FASTER
     than Louvain.
  2. REFINEMENT   ◄── the new phase
     inside each community, re-cluster from singletons,
     merging only into well-connected subsets, with
     randomised rather than greedy merge choice.
  3. AGGREGATE the REFINED partition, but seed the next
     level's local moving with the UNREFINED one.
```

Aggregating the refined partition is what makes the guarantee possible:
communities can now be **split** between levels, which Louvain could
never do. Guarantees, in increasing strength: all communities are
**connected**; after enough iterations all are **subpartition γ-dense**;
at convergence the partition is **subset-optimal** — no subset of any
community would rather be elsewhere.

Leiden is also *faster* than Louvain, the rare case where the correct
algorithm is free. As of September 2026 it is the default in Neo4j GDS,
`igraph`/`leidenalg`, cuGraph and Microsoft GraphRAG. NetworkX added
`leiden_communities` (3.6, stable in 2026) as a **dispatch-only**
function: there is no pure-Python implementation, so it requires a
backend such as `nx-cugraph`, while `louvain_communities` stays native.

### 10.4 The resolution limit — with numbers

Fortunato & Barthélemy, "Resolution limit in community detection", *PNAS*
104(1):36–41, **2007**. Modularity **cannot see communities below a scale
set by the size of the whole graph** — a global objective imposing a
global length scale on a local question.

The canonical construction: a ring of `n_c` cliques, each `K_4`,
neighbours joined by a single edge. The right answer is obviously "one
community per clique". What modularity actually prefers:

| n_c cliques | m | Q(per clique) | Q(merged pairs) |
|---|---|---|---|
| 10 | 70 | **0.7571** | 0.7286 |
| 12 | 84 | **0.7738** | 0.7619 |
| 14 | 98 | 0.7857 | 0.7857 (tie) |
| 16 | 112 | 0.7946 | **0.8036** |
| 20 | 140 | 0.8071 | **0.8286** |

The crossover is at `n_c = 14`, where `√(2m) = √196 = 14.0` **exactly**.
Past it, modularity scores "merge two obviously separate cliques" above
"keep them apart" — and Louvain and Leiden, being modularity maximisers,
merge them.

```
  communities whose internal edge count is below about
  √(2m) can be invisible to modularity, however densely
  connected they are:

     m = 10⁶  →  blind below ~1,400 internal edges
     m = 10⁹  →  blind below ~45,000 internal edges
```

**Two fixes.** Raising **`γ`** shrinks communities — cheap, universally
available, and not a real fix: it moves the scale rather than removing
it, and you still get one scale for the whole graph. The principled
option is **CPM, the Constant Potts Model** (Traag, Van Dooren &
Nesterov, 2011), which replaces the degree-based null term with a
constant:

```
  Q_CPM  =  Σ_c  [  e_c  −  γ · ( n_c choose 2 ) ]
```

**Read it as:** each community earns its internal edges and is charged
`γ` for every *possible* internal pair — so `γ` becomes a literal
internal-density threshold with no reference to `m`.

- `e_c` — edges inside community `c`
- `n_c` — vertices in community `c`

Because the penalty is local, CPM is provably **resolution-limit-free**:
whether to merge or split two communities does not depend on anything
happening elsewhere in the graph. It is available as an objective in
`leidenalg`, and it is the right choice when the graph is huge and small
communities matter. The cost: `γ` is now a density you must choose
(0.01–0.1 is a common sweep) rather than a dimensionless dial.

### 10.5 Label propagation: the cheap one

Raghavan, Albert & Kumara (2007). No objective function at all.

```
  initialise: label(v) = v
  repeat until stable (or a max iteration count):
    for each v in RANDOM order:
      label(v) = most frequent label among N(v)
                 (ties broken uniformly at random)
```

`O(m)` per iteration, ~5 iterations, trivially parallel in a
vertex-centric engine — which is why it is the community algorithm that
ships *inside* Pregel-style systems and inside partitioners like Spinner.

| Property | Label propagation |
|---|---|
| Cost | `O(m)` per round, ~5 rounds |
| Quality | below Louvain/Leiden |
| Determinism | none — reruns differ materially |
| Failure mode | **one monster community** |

The monster is the failure to watch: on hub-heavy graphs a single label
floods the network and you get one community holding 90% of vertices.
Mitigations are all damping — cap community size, use semi-synchronous
updates (colour the graph, update one colour class per round) to kill the
two-cycle oscillation on bipartite structure, or seed from a cheap
pre-clustering. Use LPA when you need `O(m)` and approximate structure;
use Leiden when you need the answer.

### 10.6 Choosing

| Algorithm | Objective | Use when |
|---|---|---|
| Leiden | modularity or CPM | default; you want guarantees |
| Louvain | modularity | legacy; port to Leiden |
| CPM + Leiden | constant density | small groups in a huge graph |
| Label propagation | none | `O(m)`, in-engine, approximate |
| Spectral clustering | normalized cut | small `n`, `k` fixed |

---

## 11. Where this ships

### 11.1 Sharding a social graph: Facebook's Social Hash

The canonical production deployment, and it is two papers.

**Social Hash** (Shalita et al., *NSDI '16*) is the framework. Its key
architectural idea is a **two-level split**: a slow, expensive optimiser
(graph partitioning, run offline on a cadence of days) produces a static
assignment, and a fast, cheap dynamic layer absorbs churn between runs.
Production results from the paper: assigning HTTP requests to compute
clusters cut the **cache miss rate by 25%**; assigning data records to
storage subsystems to minimise multiget fanout **halved average response
time** on one of Facebook's storage systems.

**Social Hash Partitioner** (Kabiljo, Karrer, Pupyrev et al., *PVLDB*
10(11), 2017) is the engine. The crucial modelling choice: the objective
is **not** edge cut, it is **fanout**, expressed as a **hypergraph**
problem — each query is a hyperedge over the records it touches, and its
cost is the number of distinct partitions it spans (the `(k−1)`-cut
metric). Reported: billions of vertices and hyperedges in a few hours,
and CPU consumption for the sharded service **halved**.

```
  WHY HYPERGRAPH, NOT GRAPH
  ─────────────────────────
  query Q needs records {r1, r2, r3, r4}

  as a graph: 6 pairwise edges. Cutting 1 of them
      scores 1 — but the QUERY cost is identical
      whether you cut 1 of them or all 6. It is
      "2 shards instead of 1", either way.

  as a hyperedge: one object spanning 4 records,
      cost = (#distinct shards) − 1.
      Now the objective IS the RPC count.
```

The pipeline that actually runs: sample the query log into hyperedges →
partition offline (SHP, Mt-KaHyPar) → emit `vertex_id → shard` → publish
it as a routing table the online path *looks up* and never computes →
place new vertices by hash or by Fennel against the current table →
re-partition every few days or weeks, **with a migration-cost term in the
objective**. That last clause is the one teams forget: a partition that
is 4% better but relocates 60% of the data is a net loss — migration
storm, cold caches, a long window of double writes. Add
`μ · (vertices moved)` to the objective, or warm-start from the current
assignment, which is what restreaming (§9.3) does for free.

> **Java dev note.** The output of every one of these systems is an
> `int[] shardOf` — a routing table, not a service. Load it into your
> Spring `@Configuration` as an immutable off-heap array or a broadcast
> `KTable`, version it, and keep routing a pure array lookup. When the
> table changes, treat it exactly like a Kafka consumer-group rebalance:
> stop-the-world is unacceptable, so migrate range by range, dual-read
> during the window, and cut over per range. Anyone who has debugged a
> rebalance storm already understands why the migration term exists — see
> [Metastable Failures](../../Distributed-Systems-Theory/Part-4-Coordination-and-Practice/20-Metastable-Failures.md)
> for how a repartition becomes the load spike that triggers the next
> repartition.

### 11.2 Pregel, BSP, and where the cut becomes wall-clock

Pregel (Malewicz et al., *SIGMOD 2010*) is think-like-a-vertex, bulk
synchronous: supersteps separated by global barriers, messages delivered
between them, the job ending when every vertex has voted to halt.

```
  SUPERSTEP s                          SUPERSTEP s+1
  ┌────────┬────────┬────────┐         ┌────────┬───
  │worker0 │worker1 │worker2 │         │        │
  │ compute│ compute│ compute│         │        │
  │  8 ms  │  9 ms  │  38 ms │ ◄── the │        │
  ├────────┴────────┴────────┤  step   ├────────┴───
  │  ══ BARRIER: 38 ms ══    │  costs  │
  └──────────────────────────┘  the MAX, not the mean
```

**The partition is the message plan.** Cross-partition edges become
network messages; local edges become memory writes. A 40% cut on 10⁹
edges is 4·10⁸ messages *per superstep*. Two consequences:

- **Combiners change your objective.** With a combiner, a vertex's 300
  messages to worker 3 collapse into one, so the metric that predicts
  network bytes is **communication volume**, not edge cut — run METIS
  with `-objtype=vol` (§3.2).
- **Balance must be weighted by degree, not vertex count.** Equal vertex
  counts with unequal degree sums produce exactly the picture above:
  worker 2 owns the hubs and everyone waits at the barrier. Give METIS
  vertex weights of `deg(v)`, or `deg(v) + c` for a fixed per-vertex cost.

**The 2026 landscape, tagged.** Apache Giraph — the open-source Pregel —
was retired in September 2023 and moved to the Attic in February 2024; do
not start there. Spark's **GraphX** still ships in Spark 4.x but remains
an alpha component with no Python API. **GraphFrames** (0.11.0, April
2026) is the live option and is DataFrame-native, so it inherits Catalyst
and PySpark. On GPUs, **RAPIDS cuGraph** (CalVer, 26.06 stable as of
mid-2026) has Louvain, Leiden and PageRank, with `nx-cugraph` as a
zero-code-change NetworkX backend reporting 50–500× over single-node
NetworkX, and the 2026 `gLeiden` work pushing GPU Leiden further. The
honest 2026 default for most teams: GraphFrames if you are already a
Spark shop, cuGraph if the graph fits in GPU memory, and one fat machine
with a C++ library if it fits at all — which, at 10⁹ edges in CSR, it
usually does.

Same problem in a third costume: **distributed GNN training**. Neighbour
sampling pulls 128–1024-float feature vectors, so a cut edge is a
*feature fetch*, not a message; DGL and PyG both ship METIS-based
partitioning for exactly this, and at 88% cross-host neighbours you get
single-digit GPU utilisation with no lever but partitioning.

### 11.3 GraphRAG: community detection as a summarisation index

Community detection's most visible 2024–2026 deployment is not sharding.
GraphRAG (Microsoft Research) builds a knowledge graph from a corpus,
runs **hierarchical Leiden**, and has an LLM write a **report** for every
community at every level; global queries then map-reduce over reports
instead of over documents.

```
  corpus ─► entities + relations ─► graph ─► LEIDEN
                                               │
                       ┌───────────────────────┘
                       ▼
     level C0   [ 3 broad communities  ] ── coarse, cheap
     level C1   [ 18 communities       ]
     level C2   [ 94 communities       ]
     level C3   [ 640 leaf communities ] ── fine, costly

     cost of a global query ≈ (#reports at the level)
                              × tokens per report
```

The partitioning content is load-bearing here in ways that surprise
people:

- **`γ` is a cost dial.** Higher resolution → more, smaller communities →
  more LLM calls at index time *and* more map calls per global query.
  Community count is close to linear in the invoice.
- **The resolution limit is a product bug.** On a large knowledge graph
  `√(2m)` can exceed the size of the entity clusters you care about, so
  modularity merges "our 2023 pricing incidents" into "everything about
  pricing" and the report goes too generic to answer anything. CPM
  (§10.4) is the principled fix; a `γ` sweep is the practical one.
- **Leiden's connectivity guarantee matters more here than in sharding.**
  A disconnected community yields a report that summarises two unrelated
  things as one topic — a hallucination manufactured by your clustering
  step, not by the model.
- **Hubs wreck it.** One over-merged entity ("Company") becomes a hub
  that drags the whole graph into a single community. Degree
  distribution is the diagnostic.

Cost work as of 2026: **LazyGraphRAG** defers graph extraction to query
time at a reported ~0.1% of full GraphRAG indexing cost, and **dynamic
community selection** prunes the map stage by walking the hierarchy
instead of scanning a level, reported at ~77% average token reduction.
The full treatment is in
[GraphRAG and Structured Retrieval](../../AI-Engineering-in-Production/Part-3-Retrieval/15-GraphRAG-and-Structured-Retrieval.md)
— read this section as the algorithmic underside of that one.

---

## 12. Why not the alternatives

| Approach | Cost | Wins when |
|---|---|---|
| `hash(id) % k` | 87.7% cut (measured) | pure point lookups |
| Consistent hashing | same cut, stable moves | churn dominates |
| Range / locality key | good if key ≈ community | you own the key space |
| Random vertex cut | rf 6.8 of 8 (measured) | very sparse, edge-parallel |
| Replicate everything | k× storage | graph under ~10 GB |

**Consistent hashing** deserves the direct comparison, because it is what
most teams reach for. It solves a *different* problem — minimal data
movement when `k` changes — and solves it well; see
[Consistent Hashing and Partitioning](../../Distributed-Systems-Theory/Part-3-Replication-and-State/15-Consistent-Hashing-and-Partitioning.md).
It does nothing for locality, because the ring is oblivious to edges. The
mature design uses **both**: a graph partitioner assigns vertices to a few
thousand *virtual shards*, and consistent hashing maps virtual shards to
physical hosts. Locality from the partitioner, elasticity from the ring,
and adding a host never disturbs the partition.

**Replicating everything** is the alternative nobody wants to name and is
frequently correct. A 10 GB graph replicated to 8 hosts has zero cut,
zero fanout, and costs 80 GB of RAM — cheaper than a quarter of
engineering time. Compute `λ_2` (§8.3) and the total graph size *before*
building a pipeline; if the graph is an expander, or small, stop.

**Learned / GNN partitioners** appear yearly and, as of September 2026,
do not beat multilevel partitioners on quality-per-second on general
graphs — except when the partition must respect learned or geometric
semantics rather than pure topology.

---

## 13. Running it: metrics, thresholds, debugging

### 13.1 The five numbers to export

```
  1. cut_ratio        cross-partition edges / all edges
  2. imbalance        max shard size / mean shard size
  3. fanout_p50/p99   distinct shards per real query
                      ◄── from the QUERY LOG, not the graph
  4. replication      only for edge-partitioned engines
  5. migration_rate   vertices moved per repartition
```

Metric 3 is the one that pays. Compute it from a **sampled query log**,
not from the degree distribution: your users do not traverse uniformly,
and a partition tuned to real access patterns beats one tuned to
topology every time. That is the whole insight behind modelling queries
as hyperedges (§11.1).

### 13.2 A triage flowchart

```
  Cross-shard traffic is too high
             │
             ▼
  Is normalized λ_2 > 0.1 ?
   ├─ yes ─► the graph is an expander. No partitioner
   │         will help. Replicate, denormalise, or
   │         change the access pattern. STOP.
   └─ no ──► a good cut exists. Continue.
             │
             ▼
  Does the graph fit in RAM as CSR ?
   ├─ yes ─► METIS / KaMinPar, k = #shards,
   │         ufactor 30–100, vertex weight = degree.
   └─ no ──► Fennel one pass, then restream 3–5×.
             │
             ▼
  One shard hot despite good balance ?
   ├─ yes ─► you balanced VERTEX COUNT, not LOAD.
   │         Re-weight by degree, query frequency or
   │         bytes, and re-run.
   └─ no ──► Cut is good but latency unchanged ?
             └─ yes ─► objective mismatch: you
                       minimised edge cut, your system
                       pays for FANOUT or VOLUME. §3.2.
```

### 13.3 Two recipes you can run today

**Is my clustering lying to me?** Three lines, and it catches the Louvain
defect (§10.3), a broken import, and a mis-set resolution at once:

```
  for c in communities:
      assert nx.is_connected(G.subgraph(c)), f"{len(c)} split!"
  sizes = sorted(len(c) for c in communities)
  # print len(communities), sizes[:5], sizes[-5:]
```

If the largest community holds more than ~40% of vertices you have a hub
problem or an LPA monster, not a community. Thousands of size-1
communities mean the resolution is too high, or the graph is too sparse
to cluster at all.

**Is my partition actually better than hashing?** Always compute the hash
baseline — ten lines, and it is what your improvement is measured
against. Sometimes the honest answer is "barely": on a synthetic
`powerlaw_cluster_graph` (n=50k, m=250k) the pipeline that reached 3.6%
on `ego-Facebook` only got to 58.3% against hashing's 87.4%, because that
generator produces weak communities. Different graph, different ceiling.

### 13.4 Failure modes catalogue

| Symptom | Likely cause | Fix |
|---|---|---|
| Great cut, no speedup | wrong objective | `-objtype=vol`, or fanout |
| Balanced, one hot shard | unweighted vertices | weight by degree/QPS |
| Repartition tanks p99 | migration storm | migration-cost term |
| One giant community | hub, or LPA monster | raise `γ`, cap size, CPM |
| Communities too coarse | resolution limit | CPM, or raise `γ` |
| Coarsening stalls | power-law hubs | 2-hop matching |
| Cut degrades weekly | the graph drifted | scheduled repartition |

---

## 14. Summary: what you should now be able to explain

- Why `user_id % k` **is** a partitioner, and the two numbers that prove
  it is a bad one — 87.7% cut, 6.95-of-8 fanout on a real 4,039-vertex
  graph, against 3.6% and 1.56 for a community-aware split
- The four objectives — edge cut, communication volume, fanout,
  replication factor — which system's pain each predicts, and why a
  random vertex cut replicates a degree-`d` vertex onto
  `p·(1 − (1 − 1/p)^d)` machines: 6.8 of 8, predicted and measured
- That perfectly balanced partitioning admits **no finite-factor
  approximation** unless P = NP, that a `(1+ε)` bicriteria relaxation
  restores `O(log n)` approximability, and that METIS's `ufactor=30` is
  that theorem showing up as a command-line flag
- Kernighan-Lin's gain `D_a + D_b − 2c(a,b)`, why the `2c` term exists,
  and why keeping the best *prefix* of a forced move sequence climbs out
  of a local optimum — shown on 8 vertices going 5 → 6 → **4** = optimal
- Fiduccia-Mattheyses as KL in `O(m)`: single moves, an explicit balance
  constraint, and a bucket queue over bounded integer gains
- The multilevel V-cycle, why contraction preserves cut weight exactly,
  why one FM move at level 12 relocates thousands of original vertices,
  and where the tools land (KaMinPar: 2·10⁹ edges, 16 cores, 53 s)
- The identity `xᵀLx = Σ (x_u − x_v)²`, the `{−1,+1}` → `ℝ^n` relaxation
  that produces the Fiedler vector, Cheeger's `λ_2/2 ≤ h(G) ≤ √(2·λ_2)`
  checked against a measured `h = 0.0027`, and why `λ_2` is the cheapest
  go/no-go decision in this document
- Fennel's `|N(v) ∩ P_i| − α(γ/2)|P_i|^(γ−1)`, why convexity (`γ = 1.5`)
  makes balance self-correcting, why restreaming closes most of the
  offline gap, and that vertex ordering can hurt as easily as help
- Modularity from the configuration model, the `ΔQ` closed form that
  makes Louvain fast, and the disconnected-community defect Leiden's
  refinement phase provably removes (25% badly connected, 16%
  disconnected in the paper's experiments)
- The resolution limit as a concrete crossover — a ring of `K_4`s flips
  at `n_c = 14`, exactly where `√(2m) = 14` — and CPM as the
  resolution-limit-free alternative
- How it cashes out: Social Hash's 25% cache-miss reduction and halved
  response time, the BSP barrier that turns the cut into wall-clock, and
  GraphRAG's community hierarchy where the resolution parameter is
  literally a line item on an invoice

**Next up in this part** is the string side of Part 4. If you came here
from the AI side, continue with
[GraphRAG and Structured Retrieval](../../AI-Engineering-in-Production/Part-3-Retrieval/15-GraphRAG-and-Structured-Retrieval.md),
which builds a retrieval system on top of §10 and §11.3. If you came from
systems, pair §11.1 with
[Consistent Hashing and Partitioning](../../Distributed-Systems-Theory/Part-3-Replication-and-State/15-Consistent-Hashing-and-Partitioning.md):
the partitioner decides *where* data goes, the ring keeps that decision
stable while the cluster changes underneath it. Suite index:
[00-README-and-Learning-Path](../00-README-and-Learning-Path.md).
