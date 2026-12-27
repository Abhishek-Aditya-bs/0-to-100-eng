# Advanced Graph Algorithms

> **Where this sits.** Nineteenth document in **Advanced-Algorithms**, in
> **Part 4 (Strings and Graphs)**. Parts 1–3 treated data as *sets*,
> *streams* and *vectors*: sketch it, sample it, index it, retrieve it.
> That worldview has a blind spot. A dependency graph is not a set of
> modules; a road network is not a bag of intersections; a capacity plan
> is not a list of brokers. The information lives in the **edges**, and
> almost every hard infrastructure question — *what breaks if this node
> dies, is this configuration even satisfiable, which constraint is the
> binding one, what is the cheapest assignment* — is a graph question
> wearing a business costume.
>
> **This doc owns:** shortest paths past Dijkstra — **Bellman-Ford** and
> negative cycles, **Johnson** and the potential trick, **A\*** with
> admissible and consistent heuristics, **bidirectional** search and its
> famous stopping bug, **contraction hierarchies** and **CRP/MLD** as
> shipped by real routing engines; **strongly connected components**
> (Kosaraju, Tarjan) and the condensation DAG that turns a tangled
> dependency graph into a plan; **topological order** and cycle
> reporting at build-system scale; **maximum flow** — Ford-Fulkerson,
> Edmonds-Karp, Dinic, push-relabel — with **max-flow min-cut** and the
> reason the cut is more useful than the flow; **matching** —
> Hopcroft-Karp, Hungarian/Jonker-Volgenant, a word on blossoms — with
> assignment problems that run in production every second; **minimum
> spanning trees** and their exact equivalence to single-linkage
> clustering; and **articulation points and bridges** as a single-point
> -of-failure detector you can point at a service graph.
>
> Adjacent reading in this suite:
> [09 Approximation Algorithms](../Part-2-Randomised-and-Approximation/09-Approximation-Algorithms.md)
> for when the graph problem turns out to be NP-hard,
> [11 Load Balancing](../Part-2-Randomised-and-Approximation/11-Load-Balancing-Algorithms.md)
> for the online version of assignment, and
> [13 HNSW](../Part-3-Search-and-Indexing/13-HNSW.md) for a search
> structure that *is* a graph.
>
> **Punchline:** Dijkstra answers "how far". The algorithms in this
> document answer "**is it possible**", "**where is the bottleneck**",
> "**who is irreplaceable**" and "**what is the cheapest way to pair
> these two sets**" — and the last four are the questions that show up
> in postmortems.

---

## 1. The felt problem: five incidents, one shape

None of these are puzzles. All five are things that happen to backend
teams, and all five are the same three or four algorithms.

```
  ┌───────────────────────────────────────────────────────┐
  │ 1. The build that will not order itself               │
  │    Gradle: "Circular dependency between tasks."       │
  │    It names two tasks. The real cycle is 11 long      │
  │    and crosses four teams. You need the cycle, not    │
  │    the detection.                     → SCC + BFS     │
  ├───────────────────────────────────────────────────────┤
  │ 2. The billing loop                                   │
  │    Cross-currency transfer costs are modelled as      │
  │    edge weights. A partner rebate makes one edge      │
  │    negative. A 4-hop loop now has total cost −0.02.   │
  │    Ledger reconciliation runs forever.                │
  │                                → Bellman-Ford         │
  ├───────────────────────────────────────────────────────┤
  │ 3. The reassignment that "can't be done"              │
  │    Kafka: 240 partitions, 3 replicas, 18 brokers,     │
  │    3 racks, per-broker disk caps. The planner says    │
  │    infeasible. Which constraint is binding — racks    │
  │    or disk?                       → max-flow min-cut  │
  ├───────────────────────────────────────────────────────┤
  │ 4. The dispatch that got slower under load            │
  │    Greedy nearest-driver matching. p50 wait rises     │
  │    18% during surge because greedy locks in bad       │
  │    pairs early.               → Hungarian / JV        │
  ├───────────────────────────────────────────────────────┤
  │ 5. The region that went dark                          │
  │    One config service, not on anyone's tier-1 list,   │
  │    sat on the only path between two halves of the     │
  │    call graph.            → articulation points       │
  └───────────────────────────────────────────────────────┘
```

> **Key idea.** Incidents 1, 3 and 5 have something in common that is
> easy to miss: the *useful output is not the answer, it is the
> certificate*. "No topological order exists" is useless; the cycle is
> actionable. "Infeasible" is useless; the min cut names the binding
> constraint. "The system is fragile" is useless; the bridge names the
> service. Every algorithm below is chosen partly for the certificate
> it hands you on the way out.

**The naive move fails on scale, not on correctness.** You can find a
cycle with a hand-rolled DFS and you can test feasibility by trying
random assignments. At 50 nodes both work. At 500 000 nodes — a real
monorepo target graph, a real road network, a real ad inventory —
`O(V·E)` and `O(V³)` are the difference between a check in CI and a
check nobody runs.

---

## 2. The idea in one picture: the map of the territory

Six problem families. Everything in this document is one of them, and
the reductions between them are more useful than the algorithms.

```
                     ┌──────────────────┐
                     │  A GRAPH G(V,E)  │
                     └────────┬─────────┘
                              │
     ┌──────────┬─────────────┼─────────────┬──────────┐
     ▼          ▼             ▼             ▼          ▼
  DISTANCE  REACHABILITY   CAPACITY     PAIRING   STRUCTURE
     │          │             │             │          │
  Dijkstra   SCC           max flow     bipartite   MST
  Bellman-   topo sort     min cut      matching    bridges
   Ford      condensation  Dinic        Hopcroft-   artic.
  Johnson    cycle report  push-relabel  Karp       points
  A* / ALT      │             │         Hungarian     │
  bidirect.     │             │             │         │
  CH / CRP      │             │             │         │
     │          │             │             │         │
     ▼          ▼             ▼             ▼         ▼
  routing    build order   feasibility   dispatch  reliability
  latency    deadlock      provisioning  sharding  clustering
  planning   deps          segmentation  ads       topology

  ═══════════ THE REDUCTIONS THAT MATTER ═══════════════
   bipartite matching  ──is──▶ max flow, unit capacity
   assignment (costs)  ──is──▶ min-cost flow
   project selection   ──is──▶ min cut on a closure net
   image segmentation  ──is──▶ min cut on a grid graph
   single-linkage      ──is──▶ MST, cut the k−1 big edges
   A* with consistent h──is──▶ Dijkstra on reweighted G
   Johnson potentials  ──is──▶ the same reweighting
```

Two of those reductions carry most of the practical value. First,
**anything that pairs two sets under constraints is a flow problem**,
which means you get an optimality proof and a diagnosis for free.
Second, **A\* and Johnson are the same trick** — a potential function
that shifts edge weights without changing which path is shortest. Learn
it once, use it twice.

---

## 3. Shortest paths revisited

### 3.1 Where Dijkstra actually breaks

Dijkstra's correctness rests on one assumption stated as an invariant:

```
  When a node u is popped from the priority queue, dist[u] is
  final, because every unexplored path to u must leave the
  settled set through some frontier node v with
  key(v) ≥ key(u), and can only get longer from there.
```

**Read it as:** a node is finished the moment it is cheapest, because
extending any path can only add cost.

- `dist[u]` — best known distance from the source to `u`
- `key(v)` — the priority-queue key, the tentative distance

"Can only add cost" is the whole assumption: **`w(e) ≥ 0`**. Break it
and the invariant dies. Three ways real systems break it:

| Where negative weights come from | Example |
|---|---|
| Rebates, credits, subsidies | partner discount on an FX leg |
| Profit modelled as negative cost | a route that earns backhaul |
| Log-transformed multipliers | `−log(rate)` in arbitrage detection |
| Differences of potentials | any A\*/Johnson reweighting done wrong |

The log transform is the one that surprises people. If you want the
most profitable chain of conversions, you maximise a **product** of
rates; taking `−log` turns it into minimising a **sum**, and any chain
with product > 1 becomes a **negative cycle**. Arbitrage detection is
literally negative-cycle detection.

```
   REAL RATES                      −log(rate) WEIGHTS
   USD →EUR  0.92                  USD →EUR  +0.0834
   EUR →GBP  0.86                  EUR →GBP  +0.1508
   GBP →USD  1.27                  GBP →USD  −0.2390
                                   ─────────────────
   product = 1.00466 > 1           sum = −0.0048 < 0
   (0.47% profit per cycle)        (a negative cycle)
```

### 3.2 Bellman-Ford: dynamic programming over path length

Forget "relax every edge V−1 times" as a ritual and derive it. Define:

```
  D[k][v] = cost of the cheapest walk s → v using ≤ k edges

  D[0][s] = 0,   D[0][v] = +∞ for v ≠ s

  D[k][v] = min( D[k−1][v],
                 min over edges (u,v):  D[k−1][u] + w(u,v) )
```

**Read it as:** the best walk to `v` with at most `k` edges either
already used at most `k−1` edges, or it takes some edge `(u,v)` as its
last step after a best `(k−1)`-edge walk to `u`.

- `D[k][v]` — the DP table, a 2-D array of costs
- `w(u,v)` — the weight of the directed edge from `u` to `v`
- `+∞` — in code, use a sentinel below `Integer.MAX_VALUE/2` so that
  `∞ + w` does not overflow into a negative number. This is the single
  most common Bellman-Ford bug in Java.

**Why V−1 rounds.** A simple path visits each vertex at most once, so
it has at most `V−1` edges. If no negative cycle exists, some shortest
walk is simple, so `D[V−1]` is final. The classic implementation drops
the `k` dimension and relaxes in place, which only ever converges
*faster*.

**The extra round is the certificate.** Run one more pass. If any edge
still relaxes, a negative cycle is reachable from `s`. To *report* it
— which is what your incident needs — walk predecessors:

```
  // v = any vertex that still relaxed on round V
  for (int i = 0; i < V; i++) v = pred[v];  // land in cycle
  int start = v;
  List<Integer> cycle = new ArrayList<>();
  do { cycle.add(v); v = pred[v]; } while (v != start);
  Collections.reverse(cycle);
```

Walking `V` predecessor steps guarantees you are *inside* the cycle
(each step can leave at most one non-cycle vertex behind), then one
loop reads it off. That list of currency pairs, or of billing rules, is
the artefact you paste into the ticket.

**Complexity and the honest constants.**

| Variant | Time | Notes |
|---|---|---|
| Textbook Bellman-Ford | `O(V·E)` | 2 passes over `E` per round |
| Early-exit | `O(V·E)` worst | stops when a round is clean |
| Yen's 1970 ordering | `~O(V·E/2)` | split edges by index direction |
| SPFA (queue-based) | `O(V·E)` worst | fast typically, hostile worst case |
| BNW 2022 | `O(m·log⁸n·logW)` | theory; see below |

**SPFA deserves a warning.** The "shortest path faster algorithm" is
Bellman-Ford with a work queue: only re-relax nodes whose distance
changed. On random graphs it is often 10–50× faster than the plain
loop. It is also **adversarially fragile** — grid-shaped graphs push it
to full `O(V·E)`, and competitive-programming sites have a decade of
successful hacks against it. Ship it only with a round counter that
falls back to a bound: if any node is dequeued more than `V` times, you
have a negative cycle (or a pathological instance) and should bail.

> **Java dev note.** SPFA is a work queue with de-duplication — an
> `ArrayDeque<Integer>` plus a `boolean[] inQueue`. That is exactly the
> shape of a Spring `@Async` task queue guarded by an idempotency set,
> and it fails the same way: without the `inQueue` flag you enqueue the
> same node thousands of times and the queue becomes the bottleneck.
> The SLF4J-visible symptom is identical too — throughput collapses
> while CPU stays pinned.

**Bellman-Ford is a distributed algorithm, and that is where you have
met it.** Distance-vector routing is Bellman-Ford with each router
holding one row of the table and gossiping it to neighbours. RIPv2
([RFC 2453](https://www.rfc-editor.org/rfc/rfc2453)) does exactly this,
and it hard-codes **16 = infinity** with a 15-hop diameter limit purely
to bound the *count-to-infinity* pathology: when a link dies, routers
can bounce stale distances off each other, each increment looking like
legitimate progress. Split horizon, poison reverse and triggered
updates are all patches on the same convergence hole. BGP-4
([RFC 4271](https://www.rfc-editor.org/rfc/rfc4271)) fixes it
structurally by carrying the whole AS-path in the advertisement — a
*path*-vector protocol — so a router can detect a loop by seeing its
own AS number and drop the route. That is Bellman-Ford with the
predecessor chain shipped inline, for exactly the reason you needed
`pred[]` above.

### 3.3 Johnson's algorithm: buy non-negativity with potentials

All-pairs shortest paths on a graph that has negative edges. You have
two options and the choice is entirely about density.

```
  Floyd-Warshall :  O(V³) time, O(V²) space, trivial code,
                    beautiful cache behaviour, no heap
  Johnson        :  O(V·E + V·(E + V log V))
                    = O(V·E + V² log V)
```

At `V = 5 000` and `E = 25 000` (a sparse service graph, average degree
5), Floyd-Warshall is 1.25 × 10¹¹ operations and Johnson is about
2 × 10⁸. Three orders of magnitude. At `E ≈ V²` they converge and
Floyd-Warshall's tight triple loop wins on constants.

**The trick.** Assign every vertex a number `h(v)` — a *potential* —
and reweight:

```
  w'(u,v) = w(u,v) + h(u) − h(v)
```

**Read it as:** every edge pays a toll for leaving `u` and gets a
refund for arriving at `v`.

- `h(v)` — the potential (height) of vertex `v`, any real number

**Why paths are preserved.** Sum `w'` along a path `v₀ → v₁ → … → v_k`:

```
  Σ w'(v_i, v_{i+1})
      = Σ [ w(v_i,v_{i+1}) + h(v_i) − h(v_{i+1}) ]
      = Σ w(v_i,v_{i+1})  +  h(v₀) − h(v_k)
        └── original cost ──┘  └─ telescopes ─┘
```

**Read it as:** all the intermediate potentials cancel; every path from
`v₀` to `v_k` changes by exactly the same constant, so the *ranking* of
paths between a fixed pair is untouched.

That is the whole idea, and it is worth internalising because A\* is
the same statement read right to left.

**How to get a valid `h`.** We need `w' ≥ 0`, i.e.
`h(v) ≤ h(u) + w(u,v)` for every edge — which is precisely the
condition satisfied by *shortest-path distances*. So:

1. Add a virtual source `q` with a 0-weight edge to every vertex.
2. Run **Bellman-Ford** from `q`. Set `h(v) = dist(q, v)`.
   (If it reports a negative cycle, stop — APSP is undefined.)
3. Reweight all edges with `w'`. Now every `w' ≥ 0`.
4. Run **Dijkstra** from every vertex on `G'`.
5. Undo: `d(u,v) = d'(u,v) − h(u) + h(v)`.

The virtual source makes every vertex reachable, so no `h(v)` is `+∞`.
Step 2 is `O(V·E)` once; step 4 is the `V` Dijkstras that dominate.

```
  JOHNSON, ONE PICTURE

   original          h from B-F       reweighted
   a --(-3)--> b     h(a)= 0          w' = −3 + 0 − (−3)
   b --( 2)--> c     h(b)=−3               = 0        ✓
   a --( 4)--> c     h(c)=−1          w' =  2 −3 −(−1)
                                           = 0        ✓
                                      w' =  4 + 0 −(−1)
                                           = 5        ✓
   shortest a→c = −1 (via b)
   after:  d'(a,c) = 0, and −1 = 0 − h(a) + h(c) = 0−0+(−1) ✓
```

> **Java dev note.** The potential is a *bias term you add on write and
> subtract on read* so that an intermediate layer can use a simpler
> algorithm. That is the same pattern as storing `expiresAt` as an
> absolute epoch millis instead of a TTL so your cache can use a plain
> ordered comparison, or as offset-encoding signed values into an
> unsigned index so RocksDB's byte-wise comparator does the right
> thing. Reweighting is normalisation for algorithms.

### 3.4 A\*: the potential trick, aimed at a target

Dijkstra explores in a circle around the source. If you know *where you
are going*, that circle is mostly waste — on a continental road network
a Dijkstra query from Mumbai to Pune settles millions of nodes in
Gujarat that no sane route touches.

```
   DIJKSTRA                     A* WITH A GOOD h
   settled region               settled region
        ╭─────────╮                  ╭───╮
      ╭─┤  s   ●  ├─╮              ╭─┤ s │
      │ │    ●    │ │              │ ╰─┬─╯
      ╰─┤  ●   ●  ├─╯              ╰──╮│╭──╮
        ╰────┬────╯                   ╰┼╯  │
             ▼  ... reaches t          ╰───┴──▶ t
     ~π·r² nodes                  ~elliptical, r·ε nodes
```

A\* orders the queue by `f(v) = g(v) + h(v)` instead of `g(v)`:

- `g(v)` — cost from source to `v` found so far
- `h(v)` — a *heuristic* estimate of the remaining cost `v → t`

**Two properties, and the difference matters in production.**

```
  Admissible :  h(v) ≤ d(v, t)        for all v
                (never overestimates)

  Consistent :  h(u) ≤ w(u,v) + h(v)  for every edge (u,v)
                and  h(t) = 0         (a triangle inequality)
```

**Read it as:** *admissible* means the heuristic is optimistic;
*consistent* means it is optimistic in a locally coherent way — one
step of real travel never buys you more than one step of estimated
progress.

- `d(v,t)` — the true shortest distance from `v` to the target `t`

Consistency implies admissibility, and it buys the property you
actually want: **with a consistent `h`, no node is ever re-expanded**,
so A\* is Dijkstra with a closed set and no reopening. With merely
admissible `h`, A\* is still *optimal* but may reopen closed nodes, and
in the worst case exponentially many times.

**The unification.** Rearrange the consistency condition:

```
  w(u,v) − h(u) + h(v)  ≥  0
```

That is `w'` from Johnson with `h` negated. **A\* with a consistent
heuristic is exactly Dijkstra run on the graph reweighted by the
potential `h`.** The priority `f(v) = g(v) + h(v)` equals the
reweighted distance up to the constant `h(s)`. One trick, two names.

**Heuristics that are actually admissible on real data.**

| Domain | Heuristic | Admissibility argument |
|---|---|---|
| Road, distance metric | great-circle `v→t` | straight line ≤ any road |
| Road, *time* metric | `dist / v_max` | you cannot exceed `v_max` |
| Grid / game map | octile or Manhattan | matches the move set exactly |
| Any weighted graph | ALT landmarks | triangle inequality (below) |

The road-time row is where teams ship bugs. If your weights are travel
**times** and your heuristic is a **distance in metres**, the units do
not even match; you must divide by the network's true maximum speed. If
one motorway segment is tagged 130 km/h and you divided by 110, the
heuristic overestimates on that corridor and A\* silently returns
non-optimal routes — usually 1–3% too long, which no dashboard catches.

**ALT: A\*, Landmarks and the Triangle inequality.** Pick `k` landmark
vertices, precompute `d(L, v)` and `d(v, L)` for all `v` and all
landmarks `L`. Then for any target `t`:

```
  h(v) = max over landmarks L of
             max( d(v,L) − d(t,L),        [L "behind" t]
                  d(L,t) − d(L,v) )       [L "behind" v]
```

**Read it as:** if getting to a landmark from `v` is much further than
getting to it from `t`, then `v` must be at least that much further
from `t` — a lower bound straight out of the triangle inequality.

- `L` — a landmark vertex, one of `k` precomputed anchors

Every term is a valid lower bound, so their max is too, and the whole
thing is consistent. Typical production settings (as of 2026):
**16–64 landmarks**, chosen by *avoid* or *maxCover* rather than at
random; memory cost is `2 · k · V` distance values, so 48 landmarks on
a 20 M-node graph at 4 bytes is about **7.7 GB** — which is exactly why
GraphHopper treats landmarks as an optional layer you enable per
profile rather than a default.

### 3.5 Bidirectional search and the bug everyone ships

Search forward from `s` and backward from `t` (on the reverse graph)
and stop when they meet. If the search frontier grows like `b^d`, two
searches of depth `d/2` cost `2·b^(d/2)` instead of `b^d` — on a road
network the practical win is a **factor of 2 to 4**, not the dramatic
theoretical square root, because road networks are nearly planar and
the frontier grows quadratically, not exponentially.

> **The bug.** "Stop as soon as a node has been settled by both
> searches." That is **wrong**, and it produces routes that are a few
> percent too long — the hardest kind of wrong to notice.

```
   WHY MEETING ≠ OPTIMAL

   s ──1── a ──1── t          forward settles s, then a (2)
   s ──────5────── t          backward settles t, then a (1)
                              a is settled by both → stop?
   The meeting path is s-a-t = 2, which happens to be right
   here, but shift the weights:

   s ──3── a ──3── t   and   s ──2── b ──2── t
   Forward may settle a (3) before b (2) is *settled* by
   both, and a naive stop returns 6 instead of 4.
```

**The correct criterion.** Maintain `μ` (mu) — the best complete
`s → t` path cost found so far, updated every time a relaxation
touches a node the other side has already settled. Stop when:

```
  topKey(forwardQueue) + topKey(backwardQueue)  ≥  μ
```

**Read it as:** any path still under construction must cost at least
the sum of the two frontier keys, so once that sum reaches the best
known complete path, nothing better can remain.

- `μ` (mu) — the incumbent best `s→t` distance, initialised `+∞`
- `topKey(Q)` — the minimum key currently in queue `Q`

Bidirectional A\* is harder still: the two heuristics must be
*balanced* (the forward and backward potentials must be consistent with
each other) or the stopping criterion breaks again. The standard fix is
the **average potential**, `p_f(v) = (h_f(v) − h_b(v))/2`. If you are
implementing bidirectional A\* from scratch, this is the paragraph to
re-read; it is where correctness goes to die.

### 3.6 Contraction hierarchies: preprocessing as a product decision

A continental road graph is roughly **20–60 M nodes** and **40–130 M
edges**. Plain Dijkstra on it costs **hundreds of milliseconds to
seconds** per query. Route APIs answer in single-digit milliseconds
including HTTP. The gap is closed by preprocessing.

**The observation.** Long routes have a shape: local road → arterial →
motorway → arterial → local road. Formally, there is a small set of
"important" nodes that almost every long shortest path uses. CH turns
that observation into an exact algorithm — no approximation, no
heuristic — via **node contraction**.

```
  CONTRACTING NODE v

  before                     after (v removed)
      u                          u
      │ 3                        │
      ▼                          │ 3+4 = 7  (SHORTCUT)
      v            ────▶         │  only added if the
      │ 4                        │  witness search finds
      ▼                          ▼  no u→w path ≤ 7
      w                          w  avoiding v
```

**The algorithm.**

1. Order all nodes by an *importance* heuristic.
2. Repeatedly remove the least important node `v`. For every pair of
   remaining neighbours `(u, w)` with `u → v → w`, run a **witness
   search** — a local Dijkstra from `u`, hop-limited and
   distance-limited by `w(u,v)+w(v,w)`, that ignores `v`. If it finds
   no alternative that short, add a **shortcut** edge `u → w` with
   that weight.
3. The result is the original graph plus shortcuts, with every node
   carrying a rank.

**The query.** Bidirectional Dijkstra where the forward search only
relaxes edges to **higher**-ranked nodes and the backward search does
the same. Both searches go "upward" in the hierarchy and meet near the
top. The correctness theorem is that for every `s,t` there exists a
shortest path in the augmented graph that is **up-then-down** in rank.

```
   CH QUERY SHAPE

   rank
    ▲          ╭─ meet ─╮
    │        ╱            ╲
    │      ╱                ╲
    │    ╱                    ╲
    │  ╱                        ╲
    └─ s ────────────────────── t ──▶ space
       forward (up only)   backward (up only)
```

**Node ordering is the whole game.** The standard importance function
is a weighted sum, recomputed lazily as neighbours get contracted:

```
  importance(v) = a·edgeDifference(v)
                + b·contractedNeighbours(v)
                + c·searchSpaceDepth(v)

  edgeDifference = shortcutsAdded − edgesRemoved
```

**Read it as:** contract the node that adds the fewest shortcuts, and
spread the contraction over the graph rather than eating one region.

- `edgeDifference` — net edge count change from contracting `v`
- `contractedNeighbours` — uniformity term, keeps contraction spread

The implementation detail that matters: keep the priority queue **lazy**
— pop the top node, recompute its importance, and if it is no longer
the minimum, push it back. Recomputing every affected node eagerly is
where naive CH builds spend 90% of their time.

**Real numbers (as of 2026).**

| System | Preprocess | Query | Note |
|---|---|---|---|
| Dijkstra, continental | none | 0.5–3 s | the baseline |
| OSRM CH | ~10–60 min | **~0.1–1 ms** | 1000×+ speedup |
| OSRM MLD/CRP | minutes | 2–3× CH | customisable |
| ALT (A\*+landmarks) | minutes | ~10–50 ms | ~10–30× |
| Bidirectional only | none | ~0.2–1 s | ~2–4× |

A 2025 parallel-CH study reports OSRM at **307 s preprocessing and
163 μs query time** on the North America road network — a useful,
citable data point for what a modern many-core box does
([arXiv 2412.18008](https://arxiv.org/html/2412.18008)).

**The flaw that created CRP.** CH bakes the metric into the shortcuts.
Change the weights — live traffic, a truck profile, a toll-avoidance
preference — and every shortcut is stale. Rebuilding takes minutes;
traffic updates arrive every 1–5 minutes. **Customizable Route
Planning** (Delling, Goldberg, Pajor, Werneck, Microsoft Research)
splits preprocessing in two:

```
  METRIC-INDEPENDENT (slow, done once)
    partition the graph into nested cells
    (PUNCH / inertial flow / KaHIP)
    build an overlay graph of boundary vertices

  CUSTOMIZATION (fast, per metric)
    recompute the clique of distances *inside* each cell
    seconds, and embarrassingly parallel

  QUERY
    multi-level Dijkstra: descend into the source and
    target cells, cross the country on the overlay
```

OSRM ships this as its **MLD** pipeline: continental partitioning takes
minutes, and a full weight update — the thing you do when new traffic
lands — takes **under a minute**, at the cost of queries roughly **2–3×
slower** than pure CH. That trade is the entire reason a routing team
picks MLD: you cannot serve live traffic on a structure that takes 40
minutes to rebuild.

> **Java dev note.** CH versus CRP is precisely the argument you have
> already had about **materialized views**. CH is a fully denormalised
> view: unbeatable read latency, and any write invalidates it. CRP is a
> two-tier view — a stable structural layer plus a cheap, recomputable
> value layer — which is the same instinct behind separating a Lucene
> segment's immutable postings from its live-docs bitset, or behind
> keeping a Spring `@Cacheable` keyspace stable while only the values
> churn. When someone proposes precomputing something in your service,
> the first question is not "how fast is the read" but "what
> invalidates it, and how long is the rebuild".

### 3.7 The theory frontier, and whether you should care

Two results from the last four years genuinely moved the needle.

| Result | Bound | Status 2026 |
|---|---|---|
| BNW 2022, negative SSSP | `O(m log⁸n log W)` | asymptotically beats B-F |
| Duan et al. STOC 2025 | `O(m log^(2/3) n)` | beats Dijkstra, sparse |
| Chen et al. FOCS 2022 | `m^(1+o(1))` max flow | almost-linear flow |

**Negative-weight SSSP in near-linear time** (Bernstein, Nanongkai,
Wulff-Nilsen, FOCS 2022;
[arXiv 2203.03456](https://arxiv.org/abs/2203.03456)) is the first
combinatorial algorithm to break the three-decade-old bound for
negative weights, later simplified by Bringmann, Cassis and Fischer
(2023). **Breaking the sorting barrier** (Duan, Mao, Mao, Shu, Yin,
STOC 2025; [arXiv 2504.17033](https://arxiv.org/abs/2504.17033)) is the
first deterministic algorithm to beat Dijkstra's `O(m + n log n)` on
sparse directed graphs with real non-negative weights — it proves
Dijkstra is **not optimal**, which had been a widely held assumption.
Early independent implementations exist; they are slower than a tuned
Dijkstra at every size anyone runs.

> **Key idea.** Ship Dijkstra with a d-ary or pairing heap. Ship
> Bellman-Ford with early exit. These results change what is *true*,
> not what you should deploy — but they are worth knowing about because
> the next generation of routing libraries will absorb the techniques,
> and because "Dijkstra is optimal" is now a thing you should stop
> saying in interviews.

### 3.8 Worked micro-example: one graph, four algorithms

Six nodes, one negative edge. Small enough to check by hand.

```
   GRAPH G           weights
   ─────────         s→a  4      a→c  1
    s → a → c        s→b  2      b→a  1
    ↓   ↘   ↓        b→d  7      c→t  3
    b → d → t        d→t  1      c→d −2

   step 1: BELLMAN-FORD from s  (V=6, so ≤5 rounds)
   round 0:  s=0  a=∞  b=∞  c=∞  d=∞  t=∞
   round 1:  s=0  a=4  b=2  c=5  d=9  t=8
   round 2:  s=0  a=3  b=2  c=5  d=3  t=4
   round 3:  s=0  a=3  b=2  c=4  d=3  t=4
   round 4:  s=0  a=3  b=2  c=4  d=2  t=3
   round 5:  no change  →  converged, no negative cycle
   answer: d(s,t) = 3   via  s→b→a→c→d→t
```

Note round 1 already had `t = 8` and it was wrong three times over. A
`while (changed)` loop that exits on the first clean round is correct;
one that exits when `t` stops changing is not.

```
   step 2: JOHNSON POTENTIALS (h = dist from virtual q)
   h(s)=0 h(a)=0 h(b)=0 h(c)=0 h(d)=−2 h(t)=−1
   (q has a 0-edge to everything, so h ≤ 0 everywhere)

   reweight w' = w + h(u) − h(v):
     s→a  4+0−0  = 4      c→d  −2+0−(−2) = 0   ← now ≥ 0
     s→b  2+0−0  = 2      c→t   3+0−(−1) = 4
     b→a  1+0−0  = 1      d→t   1+(−2)−(−1) = 0
     a→c  1+0−0  = 1      b→d   7+0−(−2) = 9
   every w' ≥ 0  →  Dijkstra is now legal

   step 3: DIJKSTRA on G' from s
     d'(s,t) = 0+2+1+1+0+0 = 4
   step 4: undo:  d(s,t) = d' − h(s) + h(t) = 4 − 0 + (−1) = 3 ✓
```

```
   step 4: A* toward t with h(v) = a lower bound on d(v,t)
   suppose a straight-line oracle gives
     h(s)=3 h(a)=2 h(b)=3 h(c)=1 h(d)=1 h(t)=0

   check consistency on c→d:  h(c) ≤ w(c,d) + h(d)
                              1  ≤  −2 + 1 = −1   ✗ FAILS

   A* is NOT safe here — and this is the general rule:
   a negative edge breaks consistency for any nonzero h.
   A* requires non-negative weights, same as Dijkstra.
   Run Johnson first, then A* on G'.
```

That last box is the practical takeaway of the entire section: **the
potential trick composes**. Reweight once with Bellman-Ford, and every
non-negative-weight algorithm in your toolbox — Dijkstra, A\*,
bidirectional, CH — becomes legal on a graph that had negative edges.

---

## 4. Strongly connected components

### 4.1 The definition, and why it is a compiler for your dependency graph

A **strongly connected component** is a maximal set of vertices where
every vertex can reach every other. In a dependency graph, an SCC with
more than one node is a **cycle you cannot break by reordering** — the
modules in it must be built, deployed or reasoned about together.

The payoff is the **condensation**: collapse each SCC to a single
super-node and the result is *always* a DAG.

```
   ORIGINAL (tangled)          CONDENSATION (always a DAG)

    api ──▶ auth                 ┌──────────────┐
     ▲       │                   │ {auth, user, │
     │       ▼                   │  session}    │  ← the cycle
    core   user ──▶ session      └──────┬───────┘
     ▲       ▲         │                │
     │       └─────────┘                ▼
    util ◀───────────────           {api} {core} {util}

   3 SCCs → a DAG on 4 nodes → topological order exists
   → "fix this one cycle and your build graph is a tree"
```

> **Key idea.** SCC is not a cycle *detector*. It is a cycle
> *decomposition*: it partitions the graph into "the parts that are
> already fine" and "the exact groups that are knotted", in one linear
> pass. A DFS-based cycle detector tells you a cycle exists and hands
> you one arbitrary back-edge. Tarjan hands you every knot, grouped.

### 4.2 Kosaraju: two passes and a transpose

The simplest correct algorithm, and the easiest to explain at a
whiteboard.

```
  1. DFS over G, push each vertex onto a stack when it
     FINISHES (post-order).
  2. Build Gᵀ, the graph with every edge reversed.
  3. Pop vertices off the stack; for each unvisited one,
     DFS in Gᵀ. Each tree of that forest is one SCC.
```

**Why it works, in one sentence.** Finishing times in step 1 give a
reverse topological order *of the condensation*, so the first vertex
popped lies in a **source** SCC of the condensation; in `Gᵀ` that same
SCC is a **sink**, so a DFS from it cannot escape.

- Cost: two full DFS traversals plus building `Gᵀ`.
- Memory: you must materialise the transpose — for a 100 M-edge graph
  in CSR form that is a second `int[]` of 400 MB. This is the reason
  large systems do not use Kosaraju.

### 4.3 Tarjan: one pass, one stack, one clever number

Tarjan (1972) does it in a single DFS by tracking, for each vertex, the
smallest discovery index reachable from its subtree via at most one
back-edge.

```
  index[v]   — DFS discovery order, assigned once
  low[v]     — min index reachable from v's subtree using
               tree edges plus at most one back/cross edge
               INTO a vertex still on the stack
  onStack[v] — is v in the current, not-yet-emitted region
```

```
  strongconnect(v):
    index[v] = low[v] = counter++
    stack.push(v); onStack[v] = true

    for (w : adj[v]):
      if (index[w] == UNSET):          // tree edge
        strongconnect(w)
        low[v] = min(low[v], low[w])
      else if (onStack[w])             // back or cross
        low[v] = min(low[v], index[w])
                          ^^^^^ index, NOT low — see below

    if (low[v] == index[v]):           // v is a ROOT
      pop the stack down to and including v → one SCC
```

**The two bugs that live in this function.**

1. `low[v] = min(low[v], low[w])` in the *else* branch. Using `low[w]`
   for a non-tree edge can propagate a value across an already-closed
   component and merge two distinct SCCs. Use `index[w]`.
2. Omitting the `onStack[w]` guard. A cross edge into a *finished* SCC
   must be ignored entirely; without the guard you again merge
   components that are not mutually reachable.

Both produce output that is *plausible* — fewer, larger components —
so a unit test with a 5-node graph will not catch them. Test against a
Kosaraju implementation on random graphs; that is a 20-line property
test that has caught this bug in every codebase I have seen it in.

**Trace on the tangled example.**

```
  edges: api→auth, auth→user, user→session,
         session→user, user→auth, core→api, util→core,
         core→util

  visit api      index=0 low=0   stack [api]
   visit auth    index=1 low=1   stack [api,auth]
    visit user   index=2 low=2   stack [api,auth,user]
     visit sess  index=3 low=3   stack [...,sess]
      sess→user: user on stack → low[sess]=min(3,2)=2
     return: low[user]=min(2,2)=2
     user→auth: auth on stack → low[user]=min(2,1)=1
    return: low[auth]=min(1,1)=1
    low[auth]==index[auth]=1 → POP auth,user,sess = SCC#1
   return: low[api]=0 == index[api] → POP api = SCC#2
  visit util → core → api(done, not on stack, ignored)
   core→util: util on stack → low[core]=min(.,4)=4
   low[util]==index[util] → POP core,util = SCC#3
```

Note how the cross edge `core→api` was ignored because `api` had
already been emitted. That is guard 2 doing its job.

**Kosaraju vs Tarjan vs Gabow.**

| Algorithm | Passes | Extra memory | When to use |
|---|---|---|---|
| Kosaraju | 2 DFS + `Gᵀ` | full transpose | teaching, cross-check |
| Tarjan | 1 DFS | 3 int arrays + stack | default |
| Gabow (path-based) | 1 DFS | 2 stacks, no `low` | when you dislike lowlink |

Gabow's path-based algorithm is genuinely simpler to get right — it
replaces the `low` arithmetic with a second stack of "candidate roots"
and a single `while (index[top] > index[w]) pop` loop. If your team has
been bitten by bug 1 above, it is a reasonable switch.

### 4.4 The recursion problem, and the iterative rewrite

All of these are DFS, and DFS on a real graph is deep.

> **Java dev note.** HotSpot's default thread stack on 64-bit Linux is
> **1 MB** (`-Xss1m`). A DFS frame with a few locals and an iterator
> costs on the order of 80–150 bytes, so you get roughly **7 000 to
> 12 000 frames** before `StackOverflowError` — and a monorepo target
> graph or a Maven reactor with deep transitive chains will exceed that
> without being remotely unusual. Worse, `StackOverflowError` in a
> Spring MVC worker thread does not merely fail the request: the stack
> unwinds through your `@Transactional` proxies and connection
> handling, and the recovery path is not always clean. Two fixes: run
> the traversal on a dedicated `new Thread(group, runnable, name,
> 64L*1024*1024)` with an explicit large stack size, or — better —
> write the iterative version.

The iterative Tarjan keeps an explicit frame stack holding the vertex
and *the index of the next neighbour to examine*:

```
  record Frame(int v, int nextEdge) {}

  Deque<Frame> call = new ArrayDeque<>();
  call.push(new Frame(root, 0));
  init(root);
  while (!call.isEmpty()) {
    Frame f = call.peek();
    if (f.nextEdge < deg(f.v)) {
      int w = target(f.v, f.nextEdge);
      f.nextEdge++;                    // mutable field
      if (index[w] == UNSET) { init(w); call.push(new Frame(w,0)); }
      else if (onStack[w]) low[f.v] = min(low[f.v], index[w]);
    } else {
      call.pop();
      if (!call.isEmpty()) {
        int p = call.peek().v;
        low[p] = Math.min(low[p], low[f.v]);   // the post-step
      }
      if (low[f.v] == index[f.v]) popComponent(f.v);
    }
  }
```

The subtle part is that `low[parent] = min(low[parent], low[child])`
must happen **on the way back up**, in the `else` branch, and it is
easy to forget when translating from recursion. With a CSR layout
(`int[] offset`, `int[] target`) and an `int[]` frame stack instead of
objects, this runs at roughly **20–40 M edges/second** on a single
modern core, and it cannot overflow.

### 4.5 What SCC is actually for

| Application | Graph | What an SCC means |
|---|---|---|
| Build / package deps | module → module | a cycle to break together |
| Microservice topology | caller → callee | a call cycle, retry-storm risk |
| Deadlock detection | txn → txn it waits on | a deadlock, pick a victim |
| Data lineage | table → table | a circular refresh |
| 2-SAT | implication graph | `x` and `¬x` in one SCC ⇒ UNSAT |

The microservice row deserves expansion because it is the one people
under-use. Build the call graph from your traces — every
OpenTelemetry span with a parent in a different `service.name` is an
edge — over a 24-hour window. Run Tarjan. Any SCC of size ≥ 2 is a set
of services that call each other in a cycle. That is not automatically
a bug, but it *is* automatically a place where a retry policy can
amplify: a request that loops A→B→C→A with 3 retries at each hop has a
fan-out of 27 before any circuit breaker notices. Every cyclic SCC in
a call graph should have a documented hop-count guard.

2-SAT is worth one more line because it is the reason SCC shows up in
config validation: a constraint set of the form "if feature X then not
feature Y" is a set of implications, and it is satisfiable exactly when
no variable shares an SCC with its own negation. The whole check is
linear. Feature-flag systems with mutual-exclusion rules can validate a
proposed flag state in microseconds this way instead of running a
solver.

---

## 5. Topological order and cycle reporting at scale

### 5.1 Two algorithms, one difference that matters

```
   KAHN (BFS-flavoured)         DFS POST-ORDER

   compute indeg[] for all v    dfs(v):
   Q ← all v with indeg 0         mark v GREY
   while Q not empty:             for w in adj(v):
     v ← Q.poll()                   if w GREY  → CYCLE
     output v                       if w WHITE → dfs(w)
     for w in adj(v):             mark v BLACK
       if (--indeg[w] == 0)       push v onto out-stack
         Q.add(w)
   if output.size < V:          reverse(out-stack)
     → a cycle exists             = a topological order
```

Both are `O(V + E)`. The practical differences:

| Property | Kahn | DFS post-order |
|---|---|---|
| Detects cycle | yes, by leftovers | yes, by grey edge |
| Names the cycle | no, leaves a soup | yes, the grey path |
| Order controllable | yes (swap the queue) | no, DFS-determined |
| Recursion depth | none | `O(V)` — see 4.4 |
| Natural parallelism | yes, level by level | no |

**Kahn wins in production** for two reasons. First, swapping the
`ArrayDeque` for a `PriorityQueue` gives you the **lexicographically
smallest** topological order — which means a *deterministic* order,
which means your build cache keys are stable across machines. Second,
everything in the queue at a given moment is by definition
dependency-free, so the queue is a ready-to-run parallel work set.

> **Java dev note.** Kahn's algorithm is a `Semaphore`-per-node
> scheduler: `indeg[w]` is a countdown latch, `--indeg[w] == 0` is
> `latch.countDown()` reaching zero, and the queue is your executor's
> work queue. Gradle, Bazel and Airflow all implement essentially this
> loop with a bounded pool on the other end. If you have ever written
> a `CompletableFuture.allOf(deps).thenRunAsync(task, pool)` graph, you
> have written a topological sort — with the difference that
> `CompletableFuture` will deadlock silently on a cycle whereas Kahn
> reports it.

### 5.2 Reporting the cycle, not just detecting it

Kahn's leftovers are the set of nodes that are on a cycle **or
downstream of one**, which for a real dependency graph can be thousands
of nodes. Nobody can act on that. The recipe that produces a usable
error message:

```
  1. Kahn → if output.size() < V, take the leftover set L.
  2. Run Tarjan on the subgraph induced by L.
  3. Keep SCCs with size ≥ 2 (or a self-loop). These are
     the actual knots; everything else in L is innocent
     and merely downstream.
  4. For each knot C, pick any v ∈ C and BFS *inside C*
     from v back to v. The BFS tree gives the SHORTEST
     cycle through v — usually 2 to 5 edges even when the
     SCC has hundreds of nodes.
  5. Print that path with the file and line of each edge.
```

Step 4 is the one that turns a screen of noise into `auth → user →
session → auth`. Storing the *reason* for each edge (which build file
declared it) costs one extra `String[]` and is the difference between
an error a developer fixes in five minutes and one they escalate.

```
   WHAT THE THREE OUTPUTS LOOK LIKE

   raw detector : "cycle detected"              ← useless
   Kahn leftover: 1 843 targets listed          ← noise
   SCC + BFS    : //auth:lib → //user:lib
                  → //session:lib → //auth:lib
                  (edge declared at user/BUILD:14)
                                                ← fixable
```

### 5.3 Incremental order: the build-system problem

A build graph is not sorted once. It is *edited* — a developer adds a
dependency, and the tool must decide whether the graph is still acyclic
and what the new order is, in milliseconds, without a full `O(V+E)`
re-sort of a 10-million-node graph.

The standard answer is **Pearce–Kelly (2007)**, an algorithm for
maintaining a topological order under edge insertion. Keep an explicit
order array `ord[v]`. On inserting `u → v`:

```
  if (ord[u] < ord[v])  →  nothing to do, order still valid
  else
     δF = nodes reachable forward from v with ord < ord[u]
     δB = nodes reaching u backward with ord > ord[v]
     if v is found while exploring δF from u → CYCLE
     otherwise, reorder only δF ∪ δB among themselves
```

**Read it as:** an insertion only invalidates the order for nodes that
lie strictly *between* the two endpoints in the current order, so
repair only that window.

- `ord[v]` — the integer position of `v` in the current order
- `δF`, `δB` — the forward and backward affected regions

The cost is `O(δ log δ)` where `δ` is the affected region, which for a
typical dependency edit is a handful of nodes rather than millions.
This is the shape of what incremental build engines do: Bazel's
**Skyframe** evaluates a parallel incremental graph of nodes and
detects cycles during evaluation rather than in a separate pass, and
Buck2 is explicitly built around a *single incremental dependency
graph* with no separate phases
([Meta engineering, 2023](https://engineering.fb.com/2023/04/06/open-source/buck2-open-source-large-scale-build-system/)).

### 5.4 The critical path is a one-line DP, and you should be printing it

Once you have a topological order, the **longest path** in the DAG —
which is impossible to compute efficiently in a general graph — becomes
a trivial DP:

```
  for v in topological order:
     finish[v] = duration[v]
               + max over predecessors u of finish[u]
               (0 if v has no predecessors)

  makespan = max over v of finish[v]
```

**Read it as:** with infinite parallelism, a task starts the instant
its slowest prerequisite finishes, so the total time is the heaviest
chain through the graph.

- `duration[v]` — measured wall-clock cost of the task
- `finish[v]` — earliest possible completion time of `v`

Follow the `argmax` back and you have the **critical path** — the
ordered list of tasks where a one-second improvement is a one-second
build-time improvement, and where everything *not* on it is a waste of
optimisation effort. Bazel prints exactly this under `Critical Path`
at the end of a build for exactly this reason. If your CI pipeline is
a DAG and you are not computing its critical path, you are optimising
by folklore.

```
   CRITICAL PATH, TINY EXAMPLE  (durations in seconds)

   compile-a (30) ─┐
                   ├─▶ link (10) ─▶ test-int (120) ─▶ pkg (5)
   compile-b (45) ─┘        ▲
                            │
   compile-c (12) ──────────┘

   finish: a=30 b=45 c=12
           link = 10 + max(30,45,12) = 55
           test-int = 120 + 55 = 175
           pkg = 5 + 175 = 180        ← makespan
   critical path: compile-b → link → test-int → pkg
   ⇒ making compile-a 10× faster saves EXACTLY ZERO seconds
```

That last line is the whole reason to compute it.

---

## 6. Maximum flow, and why the cut is the useful half

### 6.1 The model, and the residual graph that makes it work

A **flow network** is a directed graph with a source `s`, a sink `t`,
and a capacity `c(u,v) ≥ 0` on every edge. A flow `f` assigns each edge
a value with two constraints:

```
  capacity :  0 ≤ f(u,v) ≤ c(u,v)          for every edge
  conservation :  Σ f(·,v) = Σ f(v,·)      for every v ≠ s,t

  |f| = Σ f(s,·) − Σ f(·,s)   ← the value of the flow
```

**Read it as:** no pipe carries more than it can hold, nothing is
created or destroyed at an intermediate node, and the value of the flow
is what leaves the source.

- `c(u,v)` — capacity of edge `u → v`
- `f(u,v)` — flow currently pushed along `u → v`
- `|f|` — total value, the number we are maximising

**The residual graph is the entire idea.** Given a flow `f`, define:

```
  residual capacity  c_f(u,v) = c(u,v) − f(u,v)      forward
                     c_f(v,u) = f(u,v)               BACKWARD
```

The backward edge is the part people skip and then wonder why their
implementation returns a value that is too small. It encodes "you may
*undo* up to `f(u,v)` units of this decision". Without it, greedy
routing gets stuck in local optima that it cannot escape.

```
   WHY THE BACKWARD EDGE EXISTS

   s ──10──▶ a ──1──▶ b ──10──▶ t
   │                  ▲
   └────10────▶ c ────┘         (all other caps 10)

   greedy step 1: push 1 along s→a→b→t         (|f| = 1)
   greedy step 2: push 9 along s→c→b→t? b→t has 9 left ✓
   ... but suppose instead step 1 chose s→a→b→t using the
   only unit of a→b. Now s→c→b→t is capped by b→t.
   The backward edge b→a lets a later augmenting path
   REROUTE that unit:  s→c→b→a→? — undo, then re-push.
   Max flow here is 11; greedy without undo can return 10.
```

> **Key idea.** An augmenting path in the residual graph is a *plan
> that includes retractions*. This is why max flow beats greedy: it is
> greedy with a legal undo, and the undo is what makes local decisions
> globally correct.

### 6.2 Ford-Fulkerson: the method, and its two failure modes

```
  while (an s→t path P exists in the residual graph):
     b = min residual capacity along P     // bottleneck
     push b along P, updating forward and backward edges
  return |f|
```

That is a **method**, not an algorithm — it does not say how to pick
`P`, and the choice is everything.

**Failure mode 1: exponential in the numbers.** With DFS path
selection on this four-node graph:

```
   s ──1000000──▶ a
   │              │
   1000000        1        (a→b capacity 1)
   ▼              ▼
   b ──1000000──▶ t   and a→b, b→a both capacity 1

   A DFS that keeps choosing s→a→b→t then s→b→a→t
   augments by 1 each time: 2 000 000 iterations
   to find a flow that BFS finds in 2.
```

Complexity is `O(E · |f|)` — *pseudo-polynomial*, dependent on the
capacity values, not just the graph size. If your capacities are bytes
per second, `|f|` can be 10¹⁰.

**Failure mode 2: it may not terminate at all.** With irrational
capacities, there are networks where Ford-Fulkerson runs forever and
the flow value converges to a number *strictly less* than the maximum.
This is not a curiosity for you — it is the reason the rule is:

> **Never run a flow algorithm on floating-point capacities.** Scale to
> integers (multiply by 1000, or by the number of bytes) and round.
> Floats give you the irrational-capacity pathology with extra
> accumulation error on top, and the symptom is a job that spins at
> 100% CPU without converging.

### 6.3 Edmonds-Karp: pick the shortest path, get a bound

Choose `P` by **BFS** — fewest edges, ignoring capacity. That single
change makes the running time independent of the capacities:

```
  Edmonds-Karp:  O(V · E²)
```

**Why it terminates fast (the proof in three steps).**

1. Let `δ_f(v)` be the BFS distance from `s` to `v` in the residual
   graph. Claim: `δ_f(v)` never **decreases** as augmentations proceed.
   (An augmentation only adds backward edges, which point from farther
   to nearer, so no shortcut is created.)
2. Call an edge `(u,v)` **critical** on an augmentation if it is the
   bottleneck. When it is critical, `δ(v) = δ(u) + 1`. It then
   disappears from the residual graph, and can only reappear when flow
   is pushed on `(v,u)` — at which point `δ(u) = δ(v) + 1`, so `δ(u)`
   has grown by at least 2.
3. `δ(u) ≤ V`, so each edge is critical at most `V/2` times. With `E`
   edges, that is `O(V·E)` augmentations, each costing `O(E)` for the
   BFS. Total `O(V·E²)`.

**Read it as:** every augmentation permanently pushes some edge further
from the source, and there is only so much "further" available.

### 6.4 Dinic: BFS once, then drain the level graph

Edmonds-Karp throws away the BFS after one augmenting path. Dinic's
algorithm (1970) keeps it.

```
   PHASE = one BFS + one blocking flow

   1. BFS from s on the residual graph, computing level[v].
      If t is unreachable → done, flow is maximum.
   2. LEVEL GRAPH: keep only edges (u,v) with
      level[v] == level[u] + 1.
   3. BLOCKING FLOW: repeatedly DFS s→t in the level graph,
      saturating paths, until no s→t path remains.
   4. Repeat. Each phase strictly increases level[t].
```

```
   LEVEL GRAPH, PICTURED

   level:  0        1        2        3
           s ──▶ a ──▶ c ──▶ t
           │  ╲     ╱   ╲    ▲
           │   ╲   ╱     ╲   │
           └──▶ b ──────▶ d ─┘

   edges that go sideways (a→b) or backward (c→a) are
   DELETED for this phase. That is what makes the DFS
   cheap: it can never revisit a level.
```

**The current-arc optimisation is not optional.** In the blocking-flow
DFS, keep a per-node pointer `iter[v]` into its adjacency list, and
never rewind it within a phase. When a DFS from `v` fails to reach `t`
through edge `i`, that edge is dead for the rest of the phase, so
advance the pointer. Without this, the blocking flow is `O(V·E)` per
phase instead of `O(V·E)` total-ish, and Dinic degenerates to something
worse than Edmonds-Karp. This is the most common reason a "Dinic"
implementation benchmarks badly.

**The complexity table is where Dinic earns its place.**

| Network shape | Dinic bound | Why it matters |
|---|---|---|
| General | `O(V²·E)` | phases ≤ `V`, blocking flow `O(V·E)` |
| Unit capacities | `O(E·√E)` | phases ≤ `O(√E)` |
| Unit-capacity bipartite | `O(E·√V)` | **this is Hopcroft-Karp** |
| Planar | `O(V log V)` | with the right variant |

That third row is a genuinely important fact: **Hopcroft-Karp is Dinic
specialised to a unit-capacity bipartite network.** If you already have
a good Dinic, you already have the fastest practical bipartite matcher,
and you should not write a second implementation.

### 6.5 Push-relabel: give up on paths entirely

Dinic thinks in paths. **Push-relabel** (Goldberg and Tarjan, 1988)
thinks in *pressure*.

```
  PREFLOW: relax conservation. A node may have
           excess[v] = inflow − outflow  >  0.

  HEIGHT:  every node has a label h(v), with
           h(s) = V,  h(t) = 0,  and the validity condition
           h(u) ≤ h(v) + 1  for every residual edge (u,v).

  PUSH(u,v):  allowed only if excess[u] > 0 and
              h(u) == h(v) + 1  (strictly downhill)
              amount = min(excess[u], c_f(u,v))

  RELABEL(u): if excess[u] > 0 but no admissible edge,
              h(u) = 1 + min over residual (u,v) of h(v)
```

**Read it as:** flood the network from the source, then let the excess
find its way downhill; when a node is stuck, raise it until something
becomes downhill; the source is at height `V` so nothing can flow back
past it, and everything that cannot reach `t` eventually gets pushed
back up above `V` and returns to `s`.

- `excess[v]` — flow currently stuck at `v`
- `h(v)` — the height label, a lower bound on distance to `t` (or to
  `s` once `h(v) ≥ V`)

**Why it is fast in practice.** It is *local*: a discharge touches one
node and its neighbours, which means it parallelises and it has far
better cache behaviour than repeatedly walking global paths.

| Variant | Bound | Comment |
|---|---|---|
| Generic | `O(V²·E)` | never implement this |
| FIFO discharge | `O(V³)` | simple, decent |
| Highest-label | `O(V²·√E)` | the usual choice |
| + gap + global relabel | same bound | **10–100× faster in practice** |

**The two heuristics are mandatory, not optional.**

```
  GAP HEURISTIC
    If no node has height exactly k (a "gap" in the height
    histogram), then every node with k < h(v) < V can never
    reach t. Lift them all to V+1 immediately.
    Implementation: an int[] count of nodes per height.

  GLOBAL RELABELING
    Every ~E relabel operations, recompute exact heights by
    a reverse BFS from t (and from s for the second phase).
    Costs O(E); saves orders of magnitude of local flailing.
```

Published comparisons and every practitioner report agree: a
push-relabel without these two heuristics is often **an order of
magnitude or two** slower than one with them, which means a benchmark
that "proves Dinic beats push-relabel" is usually a benchmark against
a crippled push-relabel.

### 6.6 Max-flow min-cut, and why the cut is the deliverable

An **s-t cut** is a partition `(S, T)` of the vertices with `s ∈ S`,
`t ∈ T`. Its capacity is the sum of capacities of edges **crossing from
S to T** (backward-crossing edges are free).

```
  MAX-FLOW MIN-CUT THEOREM

  max over flows f of |f|  =  min over cuts (S,T) of c(S,T)
```

**Read it as:** the most you can ship equals the cheapest way to sever
the network. The bottleneck is not a metaphor; it is a specific set of
edges.

**The proof is three equivalences, and it is short enough to hold in
your head.** For a flow `f`, these are equivalent:

```
  (1) f is a maximum flow
  (2) the residual graph has no s→t path
  (3) |f| = c(S,T) for some cut (S,T)

  (1)⇒(2): an s→t residual path would let you augment.
  (2)⇒(3): let S = {v : reachable from s in G_f}.
           t ∉ S by (2). Every edge S→T is saturated
           (else its residual would extend S); every edge
           T→S carries zero flow (else a backward residual
           edge would extend S). So |f| = c(S,T) exactly.
  (3)⇒(1): |f| ≤ c(S,T) for ANY cut (weak duality), so a
           flow that meets a cut's capacity cannot be beaten.
```

**And step (2)⇒(3) is your extraction recipe.** After the flow
algorithm finishes, run one BFS from `s` in the residual graph. The
reachable set is `S`. The edges from `S` to `T` are the min cut. That
BFS costs `O(E)` and it is the output your incident actually wanted.

```
  // after maxflow() returns
  boolean[] inS = bfsResidual(s);
  for (Edge e : edges)
      if (inS[e.from] && !inS[e.to])
          System.out.println("BINDING: " + e.label
                             + " cap=" + e.cap);
```

> **Key idea.** The flow value tells you *how much*. The min cut tells
> you *which constraints to buy your way out of*. In a capacity plan,
> "max flow = 217 partitions placed, needed 240" is a rejection. "The
> min cut consists of the rack-C capacity edge (cap 60) and broker-14's
> disk edge (cap 12)" is a purchase order.

### 6.7 Application 1: feasibility of a constrained placement

This is the Kafka incident from section 1, done properly. You have
`P` partitions each needing `r` replicas, `B` brokers with disk
capacities, and a rack-diversity rule.

```
   FLOW NETWORK FOR REPLICA PLACEMENT

              ┌──── cap = r ────┐
        ┌─▶ partition_1 ─┐      │
        │                ▼      │
   s ───┼─▶ partition_2 ─┼─▶ rack_A ──cap=racklimit──┐
        │                │                           │
        └─▶ partition_P ─┴─▶ rack_B                  ▼
                                 │              broker_j ──▶ t
             s→partition_i : cap r     └──▶ ...    cap = disk_j

   feasible  ⇔  max flow == P · r
```

Each `partition → rack` edge exists only if that placement is allowed,
capacity 1 (one replica of a partition per rack). Each `rack → broker`
edge has capacity equal to how many replicas that broker may hold.
Solve it with Dinic; it is a unit-ish capacity network so it is fast.

- If `maxflow == P·r`, the flow *is* the assignment: read off which
  partition-to-broker edges carry flow.
- If it is short by 23, the min cut names the binding constraint, and
  the size of the shortfall tells you how much capacity to add.

This is the pattern for **every** "can we fit X into Y under
constraints" question: shard-to-node, pod-to-zone, job-to-GPU,
ticket-to-agent. The value of doing it as flow rather than as a
constraint solver is that flow is `O(E·√V)`-ish and deterministic,
whereas a general MIP is neither.

### 6.8 Application 2: project selection is a min cut

You have a set of projects with profits (some negative, i.e. costs) and
a prerequisite relation: project `A` requires `B`. Choose a subset with
maximum total profit such that every prerequisite of a chosen project
is also chosen. This is the **maximum closure** problem, and Picard
(1976) showed it is a min cut.

```
   CONSTRUCTION

   for each project i with profit p_i:
       p_i > 0 :  s ──cap p_i──▶ i
       p_i < 0 :  i ──cap −p_i──▶ t
   for each prerequisite  i requires j:
       i ──cap ∞──▶ j        (infinite = never cut)

   answer = (Σ of all positive p_i) − mincut(s,t)
   chosen set = the S side of the cut
```

**Read it as:** you start by optimistically banking every profit, then
the min cut charges you the cheapest consistent combination of
forgone profits and unavoidable costs; the infinite edges make it
impossible to select a project without its prerequisites.

- `p_i` — profit (positive) or cost (negative) of project `i`
- `∞` — in code, a value larger than the sum of all capacities

The real-world instance that pays for this whole construction is
**open-pit mine planning**: each block of ore has a value, and you
cannot mine a block without mining the blocks above it. The
Lerchs-Grossmann algorithm (1965) that the mining industry has used
for six decades is exactly maximum closure. The infrastructure version
is identical in shape: choose which migrations to fund when each
requires shared platform work, or which ad campaigns to run when each
requires a creative asset with a fixed production cost.

### 6.9 Application 3: image segmentation, and what it teaches

Binary foreground/background segmentation. Every pixel is a node; add
`s` (foreground) and `t` (background).

```
   ENERGY TO MINIMISE

   E(labels) = Σ_i  D_i(label_i)         [data term]
             + Σ_(i,j) neighbours
                  V_ij · [label_i ≠ label_j]   [smoothness]
```

**Read it as:** pay for disagreeing with the pixel's own appearance
model, and pay again for every boundary you draw between neighbouring
pixels; the best segmentation is the cheapest total.

- `D_i(l)` — cost of assigning label `l` to pixel `i` (from a colour
  model, `−log` likelihood)
- `V_ij` — penalty for a boundary between `i` and `j`, usually small
  where the image gradient is large

Map `D_i(background)` to the capacity of `s → i`, `D_i(foreground)` to
`i → t`, and `V_ij` to the capacity of both `i ↔ j` edges. Then **the
min cut is exactly the minimum-energy labelling** — the cut edges are
the segmentation boundary. This works because the pairwise term is
*submodular*; for non-submodular energies the equivalence breaks and
you are back to approximation.

Boykov and Kolmogorov's specialised max-flow algorithm (2004) grows
search trees from both `s` and `t` and reuses them across
augmentations; it remains the **most memory-efficient** option on grid
graphs, though **IBFS** (incremental breadth-first search) has since
overtaken it on speed for many vision instances
([survey, arXiv 2202.00418](https://arxiv.org/pdf/2202.00418)). As of
2026, deep models own general segmentation, but graph cuts remain
standard for **interactive** segmentation — rotoscoping in VFX, medical
contouring — because a user scribble is a hard constraint (set that
pixel's capacity to infinity) and the optimum is then *exact*, not
sampled.

> **Java dev note.** The lesson to carry back to backend work is the
> *construction*, not the vision. Any problem of the form "assign each
> item one of two labels, with a per-item preference and a per-pair
> agreement bonus" is an s-t min cut. Examples that show up in
> platform work: deciding which of 400 services move to a new cluster
> when co-located pairs have a chatty-traffic penalty; splitting a
> monolith's classes into two modules while minimising cross-module
> calls. Both are min cut, both are exact, and both are usually solved
> by a spreadsheet and an argument instead.

### 6.10 Choosing a flow algorithm, honestly

| Situation | Use | Reason |
|---|---|---|
| Bipartite / unit caps | Dinic | `O(E√V)`, simple, fast |
| General small (V<10⁴) | Dinic | good constants, easy to debug |
| Dense, large capacities | push-relabel + heuristics | locality |
| Grid graphs (vision) | BK or IBFS | tuned for that structure |
| Min-**cost** flow | SSP w/ potentials, or a library | Johnson again |
| You need a guarantee | OR-Tools / library | do not hand-roll |

Two closing notes on this section. First, **min-cost flow reuses the
potential trick from 3.3**: successive shortest paths with reduced
costs `w'(u,v) = w(u,v) + h(u) − h(v)` keeps every residual cost
non-negative so you can run Dijkstra instead of Bellman-Ford on every
iteration. Same idea, third appearance.

Second, the theory: Chen, Kyng, Liu, Peng, Probst Gutenberg and
Sachdeva showed in FOCS 2022 that max flow and min-cost flow are
solvable in `m^(1+o(1))` time — **almost linear**
([arXiv 2203.00671](https://arxiv.org/abs/2203.00671), CACM 2023) — by
building the flow through `m^(1+o(1))` approximate minimum-ratio
cycles. A deterministic almost-linear min-cost flow followed in 2023.
As of 2026 there is still no implementation competitive with Dinic or
pseudoflow on real instances; the `o(1)` hides enormous constants. Know
it exists; ship Dinic.

---

## 7. Matching: pairing two sets, optimally

### 7.1 Unweighted bipartite: augmenting paths

A **matching** is a set of edges with no shared endpoint. Berge's
theorem gives the whole algorithm:

```
  A matching M is maximum  ⇔  no augmenting path exists

  augmenting path = a path that alternates unmatched /
  matched edges and starts AND ends at unmatched vertices
```

**Read it as:** if you can find a zig-zag from a free left vertex to a
free right vertex, flipping every edge on it along the way increases
the matching by exactly one.

The proof of the ⇐ direction is the symmetric-difference argument you
will use again in a moment: if `M` is not maximum and `M*` is, then
`M ⊕ M*` (the edges in exactly one of them) is a union of simple paths
and even cycles, and since `|M*| > |M|` at least one of those paths has
more `M*` edges than `M` edges — that path is augmenting for `M`.

```
   AUGMENTING, PICTURED  (═ matched, ─ free)

   before:  a1 ─── b1        after flipping a2-b1-a1-b2:
            a2 ═══ b2                 a1 ═══ b1
                                      a2 ═══ b2
   path: a1 ─ b1 ... wait, b1 free? then |M| grows by 1
   the zig-zag turns k matched edges into k+1 matched edges
```

**Kuhn's algorithm** is one DFS per left vertex: `O(V·E)`. It is 25
lines and it is the right answer up to a few thousand vertices.

**Hopcroft-Karp** batches. Each **phase** does a BFS to find the length
`ℓ` of the shortest augmenting path, then a DFS that greedily extracts
a *maximal set of vertex-disjoint* augmenting paths of exactly that
length, and augments along all of them at once.

```
  Hopcroft-Karp:  O(E · √V)
```

**Why `√V` phases suffice.** The shortest augmenting-path length
strictly increases each phase. After `√V` phases it exceeds `√V`. Any
remaining augmenting paths are vertex-disjoint (again by the symmetric
difference `M ⊕ M*`), each uses more than `√V` vertices, and there are
only `V` vertices — so at most `√V` augmentations remain. Total phases
`≤ 2√V`, each `O(E)`.

- `ℓ` — current shortest augmenting path length
- `M ⊕ M*` — symmetric difference of current and optimal matchings

As established in 6.4, this is Dinic on a unit-capacity bipartite
network. The measured win over Kuhn shows up above roughly 10⁴
vertices; below that the constant factors dominate and Kuhn is fine.

> **Verify your graph is bipartite.** Hopcroft-Karp on a non-bipartite
> graph silently returns garbage rather than failing. A 2-colouring BFS
> is `O(V+E)` and should be an assertion in your builder, not an
> assumption in your head. Odd cycles are the failure: a triangle has
> no valid 2-colouring, and matching on odd cycles is exactly what
> Edmonds' blossom algorithm was invented for (7.4).

### 7.2 Weighted assignment: the Hungarian algorithm as duality

Now every pair has a **cost** `C[i][j]` and you want a perfect matching
of minimum total cost. Greedy is not just suboptimal, it is
*arbitrarily* suboptimal.

```
   WHY GREEDY LOSES

   cost matrix        greedy (row by row)   optimal
        j1  j2             i1→j1 = 1          i1→j2 = 4
   i1 [  1   4 ]           i2→j2 = 9          i2→j1 = 3
   i2 [  3   9 ]           total = 10         total = 7
```

The Hungarian algorithm (Kuhn 1955, Munkres 1957) maintains **dual
potentials** — a number `u[i]` per row and `v[j]` per column — with:

```
   feasibility :  u[i] + v[j]  ≤  C[i][j]     for all i,j
   tight edge  :  u[i] + v[j]  ==  C[i][j]

   LP duality:  Σ u[i] + Σ v[j]  ≤  optimal cost
   and equality holds when a perfect matching exists
   using only tight edges.
```

**Read it as:** the potentials are a *lower bound certificate*. Raise
them as high as you can; when the tight edges alone admit a perfect
matching, the bound is met and you have proved optimality.

- `u[i]` — potential (dual variable) of row `i`
- `v[j]` — potential of column `j`
- *tight* — an edge where the dual constraint holds with equality

The algorithm alternates: search for an augmenting path in the tight
subgraph; if none exists, compute the minimum slack
`δ = min(C[i][j] − u[i] − v[j])` over the frontier and shift potentials
by `δ` to make at least one new edge tight. Each of the `n` phases
costs `O(n²)`, giving **`O(n³)`**.

Notice what those potentials are. They satisfy `C[i][j] − u[i] − v[j] ≥
0` — the same reduced-cost condition as Johnson and A\*. **Fourth
appearance of the potential trick**, and this time it is literally the
dual of a linear program. If you only take one idea from this document,
take that one.

```
   3×3 WORKED EXAMPLE  (agents × tickets, cost = minutes)

          t1   t2   t3
    a1 [  9    2    7  ]
    a2 [  6    4    3  ]
    a3 [  5    8    1  ]

  step 1 row reduce (subtract row min):
    a1 [ 7  0  5 ]   u = [2, 3, 1]
    a2 [ 3  1  0 ]
    a3 [ 4  7  0 ]
  step 2 col reduce (subtract col min):
    a1 [ 4  0  5 ]   v = [3, 0, 0]
    a2 [ 0  1  0 ]
    a3 [ 1  7  0 ]
  step 3 zeros form a perfect matching?
    a1→t2, a2→t1, a3→t3   ✓ all distinct
  cost = 2 + 6 + 1 = 9
  certificate: Σu + Σv = (2+3+1) + (3+0+0) = 9  ✓ EQUAL
```

The last line is why this beats a heuristic: `9` is not "the best we
found", it is *provably* the minimum, and the proof is six numbers.

**What to actually call.** Nobody hand-writes Hungarian in 2026.

| Library | Entry point | Under the hood |
|---|---|---|
| SciPy | `linear_sum_assignment` | modified Jonker-Volgenant |
| OR-Tools | `LinearSumAssignment` | cost-scaling push-relabel |
| JGraphT | `KuhnMunkresMinimalWeight…` | Hungarian, JDK 21+ |
| NetworkX | `min_weight_full_matching` | SciPy underneath |

**Jonker-Volgenant (1987)** is the variant worth knowing by name: same
optimum as Hungarian, but a shortest-augmenting-path formulation with
much better constants, especially on sparse cost matrices. SciPy's
`linear_sum_assignment` has used a modified JV (Crouse 2016) since
1.4. The shape to remember is `n³`: doubling the batch size multiplies
the solve time by roughly eight.

### 7.3 Assignment in production: three real systems

**Ride dispatch.** Greedy nearest-driver is the naive design and it
degrades exactly when it matters — under surge, greedy locks a driver
to a nearby rider while a slightly-further rider with no alternative
goes unserved. Batching requests over a short window (typically
2–10 seconds) and solving the assignment globally is the standard fix.
The reported production shape (as of 2026): Hungarian/JV is
comfortable at `n ≈ 50–200` per zone-batch, and platforms fall back to
a demand-pressure-aware greedy above a few hundred because the cubic
term stops fitting in the dispatch window. DiDi's published work goes a
step further and *learns when to match* — holding a request for a
better future pairing — rather than only learning *what* to match.

**Switch scheduling.** An input-queued crossbar switch must, every time
slot, choose a matching between input ports and output ports. This is
bipartite matching at nanosecond scale, and the answer is iterative
approximations — PIM and **iSLIP** (round-robin pointers, request /
grant / accept) — because an exact maximum matching is unaffordable in
a few nanoseconds. Real switch ASICs run iSLIP-family schedulers.

**Ad and inventory allocation.** Impressions to campaigns with budget
caps is a `b`-matching, solved as min-cost flow, usually online (you
see impressions one at a time). The offline optimum computed on
yesterday's log is the benchmark that tells you how much your online
policy is leaving on the table — see
[10 Online Algorithms](../Part-2-Randomised-and-Approximation/10-Online-Algorithms.md)
for why `1 − 1/e` is the number to beat.

> **Java dev note.** The batching trade-off is a familiar one: you are
> choosing between a per-request greedy decision (low latency, poor
> global quality) and a windowed batch decision (better quality, one
> window of added latency). It is the same decision as Kafka's
> `linger.ms`, as JDBC batch size, and as micro-batching in Spark
> Structured Streaming. The graph-theory content is real, but the
> engineering decision is one you have already made three times.

### 7.4 General graphs: blossoms, briefly

Bipartite matching is easy because a graph with no odd cycles has no
place for an augmenting-path search to get confused. Drop bipartiteness
and a DFS can enter an odd cycle and emerge with a false conclusion.

```
   THE BLOSSOM

   an odd alternating cycle reachable from a free vertex

      ┌── b ═══ c ──┐        contract {b,c,d,e,f} into ONE
      │             │        pseudo-vertex, recurse, then
   a ─┤             ├─ f     lift the answer back out
      │             │
      └── d ═══ e ──┘
```

Edmonds (1965) showed you can **contract** each blossom to a single
vertex, find an augmenting path in the contracted graph, and lift it
back — and that this terminates in `O(V³)`. Micali-Vazirani improved
it to `O(E√V)`. Both are hard to implement correctly; use a library
(JGraphT's `SparseEdmondsMaximumCardinalityMatching`, or Blossom V for
the weighted case). Real uses: kidney-exchange cycle finding, VLSI
routing, and pairing tests to workers where any pair is legal.

**And a different problem that looks the same.** *Stable* matching
(Gale-Shapley) is not about total cost at all — it asks that no pair
mutually prefer each other to their assigned partners. It runs in
`O(n²)`, always terminates, and is what the US medical residency match
(NRMP) uses. If your requirement is "no two participants want to defect
from the assignment", you want stability. If it is "minimise total
cost", you want Hungarian. They usually disagree.

---

## 8. Minimum spanning trees, and clustering in disguise

### 8.1 Two properties that make every MST algorithm obvious

```
  CUT PROPERTY
  For any partition of V into (S, V−S), the minimum-weight
  edge crossing the cut is in SOME MST.
  Proof: take an MST without it, add it → creates a cycle,
  which must cross the cut again at a heavier edge; swap.

  CYCLE PROPERTY
  For any cycle, the strictly heaviest edge is in NO MST.
  Proof: remove it from a hypothetical MST → two components
  → the rest of the cycle reconnects them more cheaply.
```

**Read it as:** always safe to take the lightest edge leaving a group;
never take the heaviest edge of a loop. Kruskal, Prim and Borůvka are
three schedules for applying the same two facts.

| Algorithm | Cost | Shape | Best when |
|---|---|---|---|
| Kruskal | `O(E log E)` | sort + union-find | edges pre-sorted |
| Prim (binary heap) | `O(E log V)` | grow one tree | dense graphs |
| Prim (Fibonacci) | `O(E + V log V)` | same | theory, rarely faster |
| Borůvka | `O(E log V)` | all components at once | **parallel / GPU** |

Borůvka (1926, the oldest of the three) is the one that matters today
and the one nobody teaches: every component simultaneously picks its
own cheapest outgoing edge, then all chosen edges are added and
components merge. Each round at least halves the component count, so
there are `≤ log V` rounds, and **every round is data-parallel**. That
is why distributed and GPU MST implementations are Borůvka-based.

### 8.2 Union-find, and the constant you should not pay

Kruskal is a sort plus a **disjoint-set union** structure. Two
optimisations, both one line, together giving amortised `O(α(n))`:

```
  union by size/rank : attach the smaller tree under the
                       larger → depth stays O(log n)
  path compression   : during find, point every visited
                       node straight at the root

  together: O(α(n)) amortised (Tarjan 1975)
```

- `α(n)` (alpha) — the inverse Ackermann function; `α(n) ≤ 4` for
  every `n` below 2^65536, so it is a constant in every universe you
  will index

```java
  int find(int x) {                    // path halving
    while (parent[x] != x) {
      parent[x] = parent[parent[x]];   // one extra store
      x = parent[x];
    }
    return x;
  }
```

Path *halving* (above) is usually faster than full two-pass
compression: same asymptotics, no recursion, better cache behaviour,
one store per iteration. With union by size it is the version to ship.

> **Java dev note.** `int[] parent` and `int[] size`, not
> `Map<String, Node>`. A 10-million-element union-find is 80 MB of two
> flat `int[]`s and every `find` is a handful of L2-resident loads;
> the object-graph version is 400+ MB, allocates, and every step is a
> pointer chase into a random cache line at ~80–100 ns. Interning your
> node keys into dense integer ids once, at graph build time, is the
> single highest-leverage optimisation in JVM graph code — it is worth
> more than every micro-optimisation inside the algorithm.

### 8.3 MST *is* single-linkage clustering

This is an exact equivalence, not an analogy.

```
   Build the MST of the complete graph on your points
   (edge weight = distance). Sort MST edges ascending.
   Adding them one at a time IS agglomerative single-linkage
   clustering: each addition merges the two clusters whose
   closest pair is nearest.

   ⇒ To get k clusters: DELETE the k−1 heaviest MST edges.
```

```
   5 POINTS ON A LINE  (positions 0, 1, 2, 9, 10)

   MST edges: (0,1)=1  (1,2)=1  (2,9)=7  (9,10)=1
   sorted:    1, 1, 1, 7
   cut the heaviest 1 edge (k=2):  {0,1,2} | {9,10}   ✓
   cut the heaviest 2 edges (k=3): the 7 and one 1 →
       {0,1} {2} {9,10}   ← note the tie makes k=3 unstable
```

That tie is the honest caveat: single linkage suffers from
**chaining** — one bridging point merges two genuinely separate
clusters — which is exactly what the `7` edge would do if a single
point sat at position 5.

**HDBSCAN fixes chaining without abandoning the MST.** It replaces raw
distance with **mutual reachability distance**:

```
  d_mreach(a,b) = max( core_k(a), core_k(b), d(a,b) )

  core_k(x) = distance from x to its k-th nearest neighbour
```

**Read it as:** points in sparse regions are pushed apart from
everything, so a lone bridging point can no longer cheaply connect two
dense clusters.

- `core_k(x)` — local density estimate, small in dense regions
- `k` — `min_samples`, the density smoothing parameter

Then it builds the MST **of the mutual-reachability graph**, and
extracts clusters from the resulting hierarchy by persistence rather
than by a single global cut. The implementation detail worth knowing:
both `hdbscan` and `sklearn.cluster.HDBSCAN` build that MST with
**dual-tree Borůvka** over a kd-tree or ball-tree (`algorithm=
"boruvka_kdtree"` / `"prims_kdtree"`), because the complete graph has
`O(n²)` edges and you cannot afford to materialise it. Borůvka's
"every component finds its nearest outside neighbour" step maps
perfectly onto a spatial-index query, which is why it is the algorithm
of choice here and not Kruskal.

**Where this lands in backend work.** Near-duplicate clustering of
documents or embeddings: build a `k`-NN graph (from
[HNSW](../Part-3-Search-and-Indexing/13-HNSW.md) or from
[MinHash/LSH](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
candidates), run MST on it, cut at a distance threshold. That gives
you dedup groups in `O(E log E)` without ever computing the `n²`
distance matrix — and unlike k-means it needs no `k` and produces no
spherical bias.

> **One nuance to keep you honest.** Spanning Tree Protocol
> (802.1D/RSTP) is *not* an MST algorithm. It builds a tree of
> lowest-cost paths **to the root bridge** — a shortest-path tree.
> Those are different objects: an MST minimises total edge weight, a
> shortest-path tree minimises each node's distance to one root, and
> neither is generally the other. Saying "STP computes a minimum
> spanning tree" in a network design review is a small, common,
> avoidable error.

---

## 9. Articulation points and bridges: naming the single points of failure

### 9.1 The lowpoint derivation

Run a DFS. For each vertex track:

```
  disc[v] — DFS discovery time
  low[v]  — min disc reachable from v's subtree using tree
            edges and AT MOST ONE back edge

  low[v] = min( disc[v],
                min over back edges (v,w) of disc[w],
                min over tree children c of low[c] )
```

**Read it as:** `low[v]` is the highest point in the DFS tree that
`v`'s subtree can reach without going through `v`'s parent.

Then the two tests fall out:

```
  ARTICULATION POINT u  (removing u disconnects the graph)
    u is the root      → it has ≥ 2 DFS children
    u is not the root  → it has a child c with
                         low[c] ≥ disc[u]

  BRIDGE (u,c)   (removing the EDGE disconnects the graph)
    tree edge with  low[c] > disc[u]      ← strict
```

The difference between `≥` and `>` is the whole distinction: `low[c] ==
disc[u]` means the subtree can climb back to `u` but no higher, so `u`
itself is critical while the edge is not.

```
   WORKED, 6 VERTICES

   1 ── 2 ── 3 ── 4 ── 5
        │         │
        └────6────┘

   DFS from 1: disc = 1:1  2:2  3:3  4:4  5:5  6:6
   low[5] = 5   (leaf, no back edge)
   low[4] = 4   (via 6→2? that is under 4's subtree: 6
                 has back edge to 2, disc 2)  → low[4]=2
   low[6] = 2, low[3] = 2, low[2] = 2, low[1] = 1

   articulation: 2 (child 3 has low 2 ≥ disc[2]=2) ✓
                 4 (child 5 has low 5 ≥ disc[4]=4) ✓
   bridges:      (4,5)  low[5]=5 > disc[4]=4       ✓
                 (1,2)  low[2]=2 > disc[1]=1       ✓
   NOT bridges:  2-3, 3-4, 4-6, 6-2 — the cycle protects them
```

The picture that comes out is the right mental model: **cycles are
redundancy**. Every edge on a cycle has an alternative; every edge not
on any cycle is a bridge. `2-edge-connected` means "no bridges" means
"survives any single link failure".

### 9.2 Pointing it at a real system

Build the graph from telemetry rather than from an architecture
diagram, because the diagram is wrong.

```
  RECIPE: SPOF DETECTION FROM TRACES

  1. Query 7 days of spans. Emit one edge per distinct
     (parent service.name → child service.name) pair,
     weighted by call count. Drop edges under a floor
     (say <0.01% of the caller's traffic) — one debug
     call from a script should not create redundancy.
  2. Treat the graph as UNDIRECTED for connectivity.
  3. Run the lowpoint DFS. Collect articulation points.
  4. Rank each by the size of the component it separates:
     removing it splits the graph into pieces; the score
     is the size of the smaller piece.
  5. Join against your tier list. Any articulation point
     with a large separated component and a tier ≥ 2
     designation is your next incident.
```

That step-4 ranking is what makes the output usable: a graph of 400
services can easily have 60 articulation points, and most of them
separate a single leaf that nobody cares about. The ones that split off
40 services are the finding.

The same analysis on a physical network answers "which single fibre
cut partitions the region", which is why bridge-finding is a standard
step in network reliability review — and on a **2-edge-connected**
topology the answer should be *none*, which is a testable invariant you
can assert in CI against your topology-as-code.

**Biconnected components** generalise this: the maximal subgraphs with
no articulation point of their own. Push edges onto a stack during the
DFS and pop them when the `low[c] ≥ disc[u]` condition fires; each pop
is one biconnected component. Those components are your genuinely
redundant clusters.

**A simpler alternative.** Schmidt's **chain decomposition** (2013)
finds bridges and 2-connectivity in linear time with no `low` array at
all: build a DFS tree, then walk each back edge downward marking a
chain; edges not covered by any chain are exactly the bridges. It is
easier to get right than lowpoint arithmetic, which is worth something
given how many production bugs live in `≥` versus `>`.

---

## 10. Making these fast on the JVM

Every algorithm above is `O(V + E)` or a small polynomial. On a real
graph the difference between a good and a bad implementation is
**10–50×**, and almost none of it is in the algorithm.

### 10.1 Represent the graph as arrays, not objects

```
   OBJECT GRAPH (what you write first)
   Map<String, List<Edge>>   →  per neighbour:
     hash lookup + boxed Integer + Edge object header
     + a pointer chase into a random cache line
     ≈ 60–100 ns per edge on a large graph

   CSR / adjacency array (what you ship)
   int[] offset;   // length V+1
   int[] target;   // length E, sorted by source
   int[] weight;   // length E, parallel to target

   neighbours of v = target[offset[v] .. offset[v+1])
     → one sequential scan, prefetcher-friendly
     ≈ 1–4 ns per edge
```

The build step is a counting sort: count out-degrees, prefix-sum into
`offset`, then place each edge. It is `O(V + E)` and pays for itself on
the first traversal.

| Concern | Object graph | CSR arrays |
|---|---|---|
| Bytes per edge | ~48–64 | 8 (target + weight) |
| Traversal | pointer chase | sequential |
| GC pressure | high, long-lived | two arrays, zero churn |
| Mutation | easy | rebuild or use a delta layer |

**Intern node identifiers to dense `int` ids once**, at load time, with
a single `Object2IntOpenHashMap` (fastutil) or `HashMap<String,Integer>`
if you must. Every algorithm then indexes arrays. This one change
typically accounts for most of the 10–50×.

> **Java dev note.** The GC story matters as much as the cache story.
> A 100 M-edge object graph is ~5 GB of long-lived, pointer-dense old
> gen; every G1 or ZGC concurrent mark has to trace all of it. The same
> graph in CSR is two primitive arrays — **zero object references for
> the collector to follow**. Teams that move a graph service from
> objects to arrays routinely report GC pause profiles collapsing at
> the same time as throughput rising. If you have ever chosen a
> `ByteBuffer` over a `List<Record>` for exactly this reason, it is the
> same reason.

Useful JVM libraries as of 2026: **fastutil** and **HPPC** for
primitive collections; **JGraphT** (JDK 21+ since 1.6.0, actively
released — most recent module releases April 2026) when you want a
correct implementation of blossoms, Gomory-Hu or Edmonds-Karp more than
you want peak speed; **GraphHopper** if the problem is literally roads;
**Neo4j GDS** if the graph already lives in Neo4j and you want SCC,
WCC, Dijkstra and Yen's `k`-shortest-paths as procedures rather than
code.

### 10.2 The complexity sheet worth memorising

| Problem | Ship this | Complexity |
|---|---|---|
| SSSP, non-negative | Dijkstra + d-ary heap | `O(E log V)` |
| SSSP, negative edges | Bellman-Ford (+early exit) | `O(V·E)` |
| APSP, sparse | Johnson | `O(V·E + V² log V)` |
| APSP, dense | Floyd-Warshall | `O(V³)` |
| Point-to-point, roads | CH (static) / CRP (live) | `~0.1–1 ms` |
| SCC | Tarjan (iterative) | `O(V + E)` |
| Topological order | Kahn (+ PQ for determinism) | `O(V + E)` |
| Max flow, unit caps | Dinic | `O(E·√V)` |
| Max flow, general | push-relabel + gap + global | `O(V²·√E)` |
| Bipartite matching | Hopcroft-Karp (= Dinic) | `O(E·√V)` |
| Assignment (costs) | Jonker-Volgenant | `O(n³)` |
| General matching | Blossom (library) | `O(V³)` |
| MST | Kruskal + DSU, or Borůvka | `O(E log E)` |
| Bridges / articulation | lowpoint DFS or chains | `O(V + E)` |

---

## 11. Failure modes and debugging recipes

Each of these has cost a real team real time. The recipe is the part to
keep.

**1. Integer overflow on the `∞` sentinel.** `Integer.MAX_VALUE + w`
wraps negative and your Bellman-Ford relaxes through unreachable nodes.
*Recipe:* use `Integer.MAX_VALUE / 4` as `INF`, or skip relaxation when
`dist[u] == INF`. Add an assertion that no final distance exceeds
`INF/2`.

**2. Inadmissible heuristic in A\*.** Routes come back 1–3% long and
nothing crashes. *Recipe:* offline, sample 1 000 random `(s,t)` pairs,
run plain Dijkstra as an oracle, and assert exact equality of path
cost. Run it in CI on a fixed extract. This is a 30-line test that
protects a core product metric.

**3. CH built with one metric, queried with another.** After a
profile change or a traffic update, the shortcuts encode the old
weights. Answers are wrong, not slow. *Recipe:* stamp the graph with a
metric fingerprint (hash of the weight vector) at build time; refuse to
serve if the request profile's fingerprint differs. Then run the same
Dijkstra-oracle sample as above after every rebuild.

**4. Floating-point capacities in max flow.** Non-termination or a
subtly wrong value. *Recipe:* scale to integers at graph construction
(`round(x * 1000)`) and keep the scale factor in one constant. Assert
that all capacities are integral in the builder.

**5. Push-relabel without gap or global relabelling.** Runs, correct,
10–100× too slow, and the profile looks flat because the time is spread
across millions of tiny relabels. *Recipe:* count relabel operations
per unit of flow; if it exceeds a few times `V`, your heuristics are
missing or broken.

**6. Tarjan's `low` vs `index` in the cross-edge branch.** Merges
distinct SCCs. Produces plausible output. *Recipe:* property test
against Kosaraju on 10 000 random graphs of 20 nodes; compare the
partitions as sets of sets. Catches it in seconds.

**7. `StackOverflowError` on deep DFS.** *Recipe:* iterative rewrite
(4.4), or a dedicated thread with an explicit stack size. Never rely on
`-Xss` alone in a container where the JVM shares memory with a heap
limit you also tuned.

**8. Non-deterministic topological order.** Two CI machines produce
different orders, so cache keys diverge and the remote cache hit rate
quietly drops. *Recipe:* `PriorityQueue` keyed by a stable node id in
Kahn's algorithm. Assert the order is byte-identical across two runs in
CI.

**9. Union-find without union-by-size.** Path compression alone is
`O(log n)` amortised, which sounds fine until Kruskal on 50 M edges
spends 40% of its time in `find`. *Recipe:* both optimisations, always;
they are three lines together.

**10. Assuming a graph is bipartite.** Hopcroft-Karp returns a wrong
answer rather than throwing. *Recipe:* 2-colour it in the builder and
throw `IllegalArgumentException` on an odd cycle.

**11. Silent disconnection.** Your shortest-path service returns `∞`
for a pair and the caller renders "no route" instead of paging. Real
graphs get disconnected by data errors — a one-way tag flipped, a
service decommissioned. *Recipe:* run weakly-connected components
nightly and alert when the largest component drops below, say, 99.9%
of nodes.

---

## 12. Why not the alternatives

**"Just use a graph database."** Neo4j GDS, TigerGraph and friends give
you these algorithms as procedures, and for exploratory analysis that
is the right call. What you give up is latency and control: a routing
query that must answer in 1 ms, a build-graph cycle check that runs on
every edit, and a placement solver on the request path all need the
graph in-process, in arrays. Use the database for the analysis you run
weekly; use CSR for the check you run every second.

**"Just use an LP or MIP solver."** For assignment and flow, a solver
gets the same optimum and handles side constraints that flow cannot
express. It is also 10–1000× slower, non-deterministic in tie-breaking,
and a licensing conversation. The rule: if your problem is *exactly*
flow or assignment, use the combinatorial algorithm — it is faster,
integral by construction (no rounding), and gives you a cut or a dual
certificate to explain the answer. Reach for a MIP when the constraints
stop fitting.

**"Just use Spark GraphX / Pregel."** Distributed graph frameworks earn
their keep above roughly 10⁹ edges and for algorithms that are
naturally vertex-parallel (PageRank, connected components, label
propagation). Tarjan, Dinic and Hungarian are all fundamentally
*sequential* in ways that resist the BSP model; the distributed
versions exist but are far slower per edge. Most "big" graphs in a
backend company — service graphs, build graphs, dependency graphs — are
10⁵ to 10⁷ edges and fit on one machine with room to spare.

**"Just use a heuristic."** Sometimes correct: iSLIP beats exact
matching at nanosecond scale, and greedy dispatch beats Hungarian when
`n` blows past the solver's budget. The discipline is to *measure the
gap*: run the exact algorithm offline on yesterday's data and report
the percentage you are leaving on the table. A heuristic you have
never benchmarked against the optimum is not an engineering decision,
it is a guess.

**"Just use an LLM / a learned model."** Learned heuristics for graph
problems are an active research area and genuinely useful for *guiding*
search (learned node orderings for CH, learned dispatch timing at
DiDi). They do not replace the algorithm, because the value of these
algorithms is the guarantee: the min cut *is* the bottleneck, the
Hungarian assignment *is* optimal, the bridge *is* a single point of
failure. A model that is right 97% of the time cannot make those
statements.

---

## 13. Summary: what you should now be able to explain

- [ ] Why Dijkstra needs `w ≥ 0`, stated as an invariant rather than a
      rule, and the three ways real cost models go negative
- [ ] Bellman-Ford as DP over path length, why `V−1` rounds, and how to
      **extract** the negative cycle rather than just detect it
- [ ] That distance-vector routing is Bellman-Ford, that
      count-to-infinity is its convergence hole, and that BGP's AS-path
      is the predecessor chain shipped inline
- [ ] The potential trick — `w' = w + h(u) − h(v)` telescopes — and its
      four appearances: Johnson, A\*, min-cost flow, Hungarian duals
- [ ] Admissible vs consistent heuristics, why consistency means no
      reopening, and why ALT landmarks are admissible
- [ ] The correct bidirectional stopping criterion, and why "they met"
      is wrong
- [ ] Contraction hierarchies: shortcuts, witness search, up-down
      queries, and why live traffic forced the industry to CRP/MLD
- [ ] Tarjan's SCC including the `index` vs `low` trap, the iterative
      rewrite, and the condensation DAG
- [ ] Kahn vs DFS topological sort, and the SCC-then-BFS recipe that
      turns "cycle detected" into a three-line actionable error
- [ ] The critical path as a one-line DP, and why work off it is wasted
- [ ] Residual graphs, why the backward edge exists, and why
      Ford-Fulkerson is a method rather than an algorithm
- [ ] Edmonds-Karp's `O(V·E²)` proof, Dinic's phases and the
      current-arc optimisation, push-relabel's heights and the two
      mandatory heuristics
- [ ] Max-flow min-cut in both directions, and how to read the cut out
      of the residual graph as a diagnosis
- [ ] Three reductions to flow: placement feasibility, project
      selection (max closure), image segmentation
- [ ] Hopcroft-Karp as Dinic on a unit-capacity bipartite network, and
      the `√V`-phase argument
- [ ] Hungarian/JV as LP duality with a six-number optimality proof,
      and where batched assignment runs in production
- [ ] MST's cut and cycle properties, Borůvka as the parallel one, and
      the exact equivalence between MST and single-linkage clustering
- [ ] Mutual reachability distance and why HDBSCAN builds its MST with
      dual-tree Borůvka
- [ ] Articulation points vs bridges (`≥` vs `>`), and the trace-graph
      SPOF recipe with component-size ranking
- [ ] Why CSR beats an object graph by 10–50× on the JVM, and why the
      GC profile improves at the same time

**Next up in this part** — the graph-analytics document, which takes
the same graphs and asks *statistical* questions instead of structural
ones: PageRank as a stationary distribution (see
[Markov Chains](../../Mathematics-and-Statistics/Part-3-Probability/19-Markov-Chains-and-Stochastic-Processes.md)
for why it converges), community detection with Louvain and Leiden,
and the BSP execution model that runs them across a cluster. Where
this document computed **exact** answers on graphs that fit in memory,
that one computes **approximate** answers on graphs that do not. Pick
it up from the suite index:
[00-README-and-Learning-Path](../00-README-and-Learning-Path.md).
