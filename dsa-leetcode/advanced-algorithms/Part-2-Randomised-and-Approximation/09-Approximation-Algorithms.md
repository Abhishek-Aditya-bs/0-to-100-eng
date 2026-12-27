# Approximation Algorithms

> **Where this sits.** **Advanced-Algorithms → Part 2 (Randomised and
> Approximation)**. Part 1 approximated *answers to queries* — how many
> distinct ([03](../Part-1-Probabilistic-and-Streaming/03-HyperLogLog.md)),
> how often ([04](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md)),
> which quantile ([05](../Part-1-Probabilistic-and-Streaming/05-Quantile-Sketches.md))
> — because the exact answer cost too much **memory**. Part 2 so far has
> randomised *decisions*:
> [hash choice](07-Hash-Functions-at-Scale.md),
> [placement](08-Consistent-Hashing.md),
> [load balancing](09-Power-of-Two-Choices.md).
>
> This doc moves the axis again. Here the answer is *tiny* — a list of
> twelve nodes, a set of hosts to patch, an assignment of 4,000 test files
> to 16 CI shards. It fits in a Slack message. It is cheap to **check**.
> What you cannot afford is the **search**. The obstruction is not RAM and
> not IOPS; it is a complexity-theoretic wall, and unlike a RAM ceiling you
> cannot buy your way past it.
>
> **Punchline:** an approximation algorithm is a **contract with a number
> in it**. "Never worse than 2× optimal" is an invariant you can unit-test,
> alert on, and put in a design doc. A heuristic without a ratio is a
> promise that it worked on the instances you tried. Most of the time you
> want both: a guaranteed algorithm to bound the damage, a heuristic to
> beat the bound in practice, and — the part almost everyone skips — a
> **lower-bound certificate** so you know, on *this* instance, how much
> room is actually left.
>
> Next: [Online Algorithms and Cache Replacement](12-Online-Algorithms-and-Cache-Replacement.md),
> which replaces "I can see the whole input but cannot search it" with
> "I can search fine but cannot see the future."

---

## 1. The felt problem: NP-hardness shows up as a Jira ticket

You run a 240-node EKS cluster. FinOps has a number: 41% average CPU
utilisation, 38% memory, and a monthly bill that is the second-largest
line in the engineering budget. The ask is simple and reasonable: *pack
the same workloads onto fewer nodes.*

You write the obvious thing. You have a list of pod resource requests, a
node shape, and a loop. Then someone asks the question that ends the
afternoon:

> How do we know this is the fewest nodes?

You cannot answer it. Not "you have not computed it yet" — you cannot
compute it. The decision version of what you just wrote is **bin
packing**, which contains **Partition** as the special case "can these
items fit in exactly 2 bins", and Partition is one of Karp's original 21
NP-complete problems (1972). If you could answer *fewest nodes* in
polynomial time you would have shown P = NP, and the bill would be the
least interesting consequence.

```
  THE SHAPE OF THE WALL
  ══════════════════════════════════════════════════════════
   Problem size n:        20        50        200
   ──────────────────────────────────────────────────────
   Try every subset       1 ms      36 yr     heat death
   Try every ordering     77 yr     ∞         ∞
   Best exact solver      ~ms       ~s        hours .. ∞
   Greedy + a ratio       µs        µs        µs
  ══════════════════════════════════════════════════════════
   2^50 ns ≈ 13 days.  2^80 ns ≈ 38 million years.
   Moore's law buys you ONE extra item per 18 months.
```

**Read it as:** exponential search is not slow, it is *absent*. Doubling
your compute budget on a `2^n` algorithm buys exactly one more element.

> **Key idea.** NP-hardness is not a statement that a problem is *hard to
> code*. It is a statement that **no polynomial algorithm exists unless
> P = NP**, and it is *conditional*, *worst-case*, and *about exact
> optimality*. Every one of those three words is an escape hatch, and
> this document is about spending them deliberately.

### 1.1 The four exits, and their prices

When you hit an NP-hard optimisation problem you have exactly four moves.
Everything in this document is a refinement of one of them.

| Exit | You give up | You keep | Costs |
|---|---|---|---|
| Exact solver | Bounded runtime | Optimality | CPU, sometimes ∞ |
| **Approximation** | Optimality (by ρ) | Poly time + proof | ρ − 1 waste |
| Heuristic | The proof | Speed + good avg | Unknown tail |
| Change problem | Fidelity | Everything | Model risk |

- `ρ` (rho) — the **approximation ratio**, defined precisely in §2. Read
  it as "how many times worse than optimal, in the worst case".

The fourth exit is underrated and is what senior engineers actually do
most often: your cluster does not need the *minimum* node count, it needs
"under budget with 20% burst headroom", which is a different and much
easier problem. Section 12 comes back to this.

> **Java dev note.** You already ship two NP-hard solvers without
> noticing. Maven's dependency mediation is a constraint problem
> (nearest-wins is a *heuristic* — that is why `dependency:tree` sometimes
> resolves to something insane and you pin it by hand). And every
> `ForkJoinPool` work-stealing decision is an online scheduling
> approximation: the pool never computes an optimal task assignment, it
> runs a greedy list schedule, whose worst-case makespan bound we derive
> in §11 and which is `2 − 1/m`.

### 1.2 Which of your problems are actually NP-hard

Worth internalising, because the list is shorter and weirder than people
assume. All of these are things a platform engineer touches:

```
  NP-HARD, AND YOU SHIP IT WEEKLY
  ┌────────────────────────────┬──────────────────────────┐
  │ Fit pods onto fewest nodes │ BIN PACKING              │
  │ Split tests across shards  │ MAKESPAN / MULTIPROC.    │
  │ Min hosts to patch to kill │ VERTEX COVER / SET COVER │
  │   every vulnerable path    │                          │
  │ Min synthetic probes to    │ SET COVER                │
  │   cover every API route    │                          │
  │ Pick features under a      │ KNAPSACK                 │
  │   latency budget           │                          │
  │ Place replicas across AZs  │ k-CENTER / k-MEDIAN      │
  │ Order cache warmup fetches │ TSP-ish                  │
  │ Minimise Kafka partition   │ VECTOR BIN PACKING       │
  │   moves during rebalance   │                          │
  └────────────────────────────┴──────────────────────────┘

  POLYNOMIAL, DESPITE LOOKING HARD
  ┌────────────────────────────┬──────────────────────────┐
  │ Match jobs to workers 1:1  │ BIPARTITE MATCHING  O(V·E)│
  │ Min-cost flow / routing    │ MIN COST FLOW       poly  │
  │ Min spanning tree          │ MST            O(E log V) │
  │ Shortest path              │ DIJKSTRA       O(E+V logV)│
  │ Min cut                    │ STOER-WAGNER        poly  │
  └────────────────────────────┴──────────────────────────┘
```

The second box matters as much as the first. **Matching is polynomial and
covering is not** — one bipartite-matching-shaped reformulation of your
problem can move it from the top box to the bottom one, and that is worth
an hour of thought before you reach for a solver.

---

## 2. The idea in one picture: what a ratio actually promises

An approximation algorithm returns a *feasible* solution together with a
theorem about how far off it can be. The theorem is the product.

```
        cost
          ▲
          │                     ┌──────────────┐
   ρ·OPT ─┤ ░░░░░░░░░░░░░░░░░░░ │ ALG may live │
          │ ░░░░░░░░░░░░░░░░░░░ │ anywhere in  │
          │ ░░░░░░░░░░░░░░░░░░░ │ the shaded   │
          │ ░░░░░░░░░░░░░░░░░░░ │ band, on     │
     OPT ─┼─────●───────────────│ EVERY input  │
          │     ▲               └──────────────┘
          │     │  ALG on a typical instance
       LB ─┤ ─ ─┴─ ─ ─  computable lower bound
          │             (this is the number you
          │              can actually print)
          └──────────────────────────────────▶
                        instances
```

**Read it as:** the guarantee is a *ceiling over all inputs*, not a
prediction for your input. On your input the algorithm is usually much
better — and the way you find out how much better is the lower bound `LB`,
not the ratio `ρ`.

### 2.1 The definition, both directions

```
  minimisation:  ALG(I) ≤ ρ · OPT(I)   ∀ I,   ρ ≥ 1
  maximisation:  ALG(I) ≥ ρ · OPT(I)   ∀ I,   ρ ≤ 1
```

**Read it as:** on minimisation, `ρ` is a multiplier you may overspend by;
on maximisation, `ρ` is a fraction of the prize you are guaranteed.

- `I` — one concrete instance (one list of pods, one graph)
- `ALG(I)` — the objective value your algorithm returns on `I`
- `OPT(I)` — the objective value of the best possible solution on `I`,
  which you generally cannot compute
- `ρ` (rho) — the approximation ratio, a constant or a function of `n`

Beware the two conventions. Some papers write max-problem ratios as `≥ 1`
(a 2-approximation for max cut meaning `ALG ≥ OPT/2`). Both are in
circulation. **Always check which side of 1 the paper's `ρ` lives on**
before quoting a number in a design review.

### 2.2 Absolute vs asymptotic, and why the difference bites

This distinction is the single most common source of wrong claims in
production write-ups, and it has a concrete cost measured in nodes.

| Kind | Form | Reads as |
|---|---|---|
| **Absolute** | `ALG ≤ ρ·OPT` | true at every size |
| **Additive** | `ALG ≤ OPT + c` | fixed slack, ratio → 1 |
| **Asymptotic** | `ALG ≤ ρ·OPT + c` | ρ only in the limit |

First-Fit-Decreasing for bin packing is the canonical trap. Its bound
(Dósa and Sgall, *Theoretical Computer Science* 510, 2013 — tight, and
the additive constant took four decades to nail down) is:

```
  FFD(I) ≤ (11/9)·OPT(I) + 6/9
         = 1.2222·OPT(I) + 0.6667
```

**Read it as:** FFD never uses more than about 22% extra bins, *plus* two
thirds of a bin of unavoidable slop.

- `FFD(I)` — bins used by First-Fit-Decreasing on instance `I`
- `11/9 ≈ 1.2222` — the **asymptotic** ratio
- `6/9 ≈ 0.6667` — the **additive** term, which never goes away

Now do the arithmetic at two scales:

```
  OPT = 3 nodes   → bound = 3.67 + 0.67 = 4.33  → up to 4 nodes
                    worst case is 4/3 = 1.33×,  NOT 1.22×

  OPT = 300 nodes → bound = 366.7 + 0.67 ≈ 367
                    worst case is 1.224×,  ≈ the asymptotic ratio
```

**On a three-node cluster the "22% guarantee" is really a 33% guarantee.**
Section 10 builds the exact 3-vs-4 instance in millicores. Anyone quoting
`11/9` for a small cluster has quoted the wrong theorem.

### 2.3 Ratio is not the only quality axis

| Axis | Question it answers |
|---|---|
| Approximation ratio | Worst case vs optimal, offline |
| Competitive ratio | Worst case vs offline optimal, **online** |
| Regret | Cumulative loss vs best fixed action |
| Resource augmentation | ALG with `(1+β)` resources vs OPT with 1 |

- `β` (beta) — the fraction of extra resource you hand the algorithm;
  `β = 0.2` is "run with 20% headroom"

Competitive ratio is the same idea with the future removed; it owns the
next document, [Online Algorithms and Cache Replacement](12-Online-Algorithms-and-Cache-Replacement.md).
Resource augmentation (Kalyanasundaram and Pruhs, *JACM* 47(4), 2000) is
the most under-used of the four in infrastructure work and is exactly what
"cluster headroom" means: give the algorithm 20% more capacity and it
beats an optimal algorithm that has none. If you are allowed to add
headroom, say so out loud — it changes which theorems apply.

> **Java dev note.** A ratio is an **SLO for correctness-of-objective**.
> You already reason this way about latency: p99 < 200 ms is a worst-case
> band, and your median is 12 ms. `ALG ≤ 2·OPT` is the same statement
> about *quality* rather than *time*, and it is testable in exactly the
> same way — a property-based test that asserts the invariant against a
> computable lower bound. §13 has the jqwik recipe.

---

## 3. Greedy set cover, and where `ln n` comes from

### 3.1 The problem, in a form you have actually hit

You have 1,340 HTTP routes across 38 services. You have a catalogue of
possible synthetic probes; each probe exercises some subset of routes.
Probes cost money and add load. **Choose the fewest probes that touch
every route.**

That is **set cover**, exactly:

```
  Given  universe  U,  |U| = n
         a family  S = {S_1, …, S_m},  S_i ⊆ U,  ∪S_i = U
  Find   the smallest sub-family C ⊆ S with  ∪_{S ∈ C} S = U
```

**Read it as:** cover every element of `U` using as few of the given sets
as possible.

- `U` — the ground set (routes, log lines, vulnerable hosts, test cases)
- `n = |U|` — number of elements to cover
- `m` — number of available sets
- `C` — the chosen cover; `|C|` is what we minimise

Same shape, different clothes: minimising a regression suite so every
requirement is still exercised; choosing the fewest CDN PoPs so every
region is under 50 ms; choosing the fewest IAM policies that grant every
needed permission; choosing the fewest OS images that satisfy every
service's dependency set.

### 3.2 The algorithm is four lines

```
  C ← ∅ ;  R ← U                      // R = still uncovered
  while R ≠ ∅:
      pick S ∈ S maximising |S ∩ R|   // most new coverage
      C ← C ∪ {S} ;  R ← R \ S
  return C
```

### 3.3 The `ln n` bound, derived

This is the derivation worth knowing by heart, because it is short and
because the same "charge the cost to the elements" trick reappears in the
primal-dual method (§7).

**Setup.** Let `k = OPT`, the number of sets an optimal cover uses. Number
the elements `e_1, e_2, …, e_n` in the order greedy covers them (ties
broken arbitrarily within a set).

**Step 1 — the averaging step.** At any moment let `R` be the uncovered
set. The optimal cover's `k` sets cover all of `U`, hence they cover all
of `R`. By pigeonhole, one of those `k` sets covers at least `|R|/k`
elements of `R`. Greedy picks the *best* available set, so the set greedy
picks covers at least `|R|/k` new elements too.

```
  best new coverage available  ≥  |R| / k
```

**Read it as:** as long as `k` sets suffice to finish the job, some single
set must be doing at least a `1/k` share of the remaining work.

**Step 2 — pricing.** When greedy picks a set that covers `c` new
elements, charge cost `1/c` to each of those `c` elements. Total charge
per picked set is exactly 1, so:

```
  |C| = Σ price(e)        (e ∈ U)
```

**Read it as:** the number of sets greedy uses equals the sum of the
prices, because each set contributes exactly 1 unit spread over the
elements it newly covered.

**Step 3 — bound one price.** When `e_j` is covered, the elements
`e_j, e_{j+1}, …, e_n` are all still uncovered, so `|R| ≥ n − j + 1`. By
Step 1 the chosen set covers `c ≥ (n − j + 1)/k`, hence:

```
  price(e_j) ≤ k / (n − j + 1)
```

**Read it as:** elements covered early are cheap (a fat set covered them);
elements covered late are expensive, and the last one costs at most `k`.

**Step 4 — sum it.**

```
  |C| = Σ_j price(e_j)
      ≤ k · ( 1/n + 1/(n-1) + … + 1/2 + 1/1 )
      = k · H(n)
      ≤ k · (ln n + 1)
```

**Read it as:** greedy uses at most `ln n + 1` times as many sets as the
optimum.

- `H(n)` — the `n`-th harmonic number, `Σ_{i=1..n} 1/i`
- `H(n) = ln n + γ + O(1/n)`, with `γ` (gamma) ≈ 0.5772, the
  Euler-Mascheroni constant

```
  n            10      1,000     10^6      10^9
  H(n)        2.93      7.49     14.39     21.30
  ln n        2.30      6.91     13.82     20.72
  ──────────────────────────────────────────────
  ln n grows so slowly that "logarithmic
  approximation" is, at real scale, a small
  constant. At a billion routes greedy is
  within 21× — and in practice within ~1.1×.
```

The weighted version is the same proof with `1` replaced by the set's
weight: greedy picking the set minimising `w(S)/|S ∩ R|` gives
`ALG ≤ H(n)·OPT` for weighted set cover too (Chvátal, 1979).

### 3.4 Is `ln n` real, or just a weak proof?

Real. The classic bad family: two "cheap" sets that cover everything, and
a decoy chain that greedy walks down.

```
  U = 16 elements in two rows of 8

  row A:  a1 a2 a3 a4 a5 a6 a7 a8
  row B:  b1 b2 b3 b4 b5 b6 b7 b8

  OPT = { A , B }                              → 2 sets

  Decoys (each takes the RIGHT HALF of what
  is left, across both rows):
     C1 = {a5..a8, b5..b8}    8 elements
     C2 = {a3,a4, b3,b4}      4
     C3 = {a2, b2}            2
     C4 = {a1}                1
     C5 = {b1}                1

  Greedy sees C1 (8) tie with A (8) and B (8),
  breaks the tie badly, then is committed:
     C1 → C2 → C3 → C4 → C5                    → 5 sets

  ratio 5/2 = 2.5 at n = 16;  the family gives
  ≈ (1/2)·log2(n), i.e. Θ(log n), as n grows.
```

Feige's construction removes the tie-breaking crutch, so the lower bound
is genuine and not an artefact. Which raises the obvious engineering
question: is there something better than greedy?

**No.** Feige (*JACM* 45(4), 1998) showed that a `(1 − ε)·ln n`
approximation — `ε` (epsilon) being any fixed constant you shave off the
logarithm — implies NP ⊆ DTIME(n^(log log n)); Dinur and Steurer (STOC 2014, via
their analytical approach to parallel repetition) upgraded this to plain
**NP-hardness**. Greedy set cover — four lines, no data structures — is
*optimal among all polynomial-time algorithms* unless P = NP.

> **Key idea.** This is the highest-value thing a hardness result gives
> you: **permission to stop optimising.** Nobody on your team is going to
> beat a four-line greedy on set cover, and you can now say so with a
> citation instead of an opinion.

### 3.5 Implementation, and the constant that actually matters

Naively each round scans all `m` sets: `O(m · n)` per round, `O(m·n·|C|)`
total. Two fixes take it to near-linear in the input size `N = Σ|S_i|`:

```
  BUCKET QUEUE (integer priorities, no comparisons)
  ┌──────────────────────────────────────────────┐
  │ bucket[c] = list of sets with |S ∩ R| = c    │
  │ maintain a cursor at the highest non-empty c │
  │                                              │
  │ covering an element e decrements the count   │
  │ of every set containing e  →  move one       │
  │ bucket down.  Each (element, set) incidence  │
  │ is touched once.        TOTAL: O(N)          │
  └──────────────────────────────────────────────┘

  LAZY PRIORITY QUEUE (simpler, good enough)
  ┌──────────────────────────────────────────────┐
  │ push (staleCount, setId).  On poll, recompute│
  │ the true |S ∩ R|.  If it shrank, re-push and │
  │ continue.  Counts only decrease, so the top  │
  │ of the heap is valid once it survives one    │
  │ recheck.               TOTAL: O(N log m)     │
  └──────────────────────────────────────────────┘
```

> **Java dev note.** The lazy-PQ variant is the same pattern as lazy
> deletion in a Dijkstra implemented on `PriorityQueue<long[]>`: you never
> call `remove(Object)` (which is `O(n)` and will dominate your profile),
> you push a superseding entry and discard stale pops. Represent each set
> as a `java.util.BitSet` and `|S ∩ R|` becomes `S.cardinality()` after an
> `and(R)` — but note that allocates; for the hot loop keep `long[]` words
> and use `Long.bitCount` in a manual loop, which the JIT turns into
> `POPCNT`. On 1,340 routes that is 21 words per set: the entire structure
> for 10,000 candidate probes is 1.7 MB and the whole solve is under a
> millisecond.

---

## 4. Vertex cover: the 2-approximation that looks like a bug

### 4.1 The problem

Given `G = (V, E)`, find the smallest `C ⊆ V` such that every edge has at
least one endpoint in `C`.

Concretely: you have a service dependency graph and a CVE that is
exploitable only across a link where *both* ends are unpatched. Patching
is disruptive. **What is the smallest set of services to patch so that no
exploitable link remains?** That is vertex cover. Same shape: the minimum
set of transactions to abort to break every deadlock cycle edge; the
minimum set of feature flags to freeze so no conflicting pair is live.

### 4.2 The algorithm nobody believes on first reading

```
  C ← ∅
  while some edge (u,v) is uncovered:
      C ← C ∪ {u, v}          // add BOTH endpoints
  return C
```

It adds *both* endpoints. It does not look at degree. It looks strictly
worse than "repeatedly grab the highest-degree vertex". It is a
**2-approximation**, and the degree heuristic is not.

**Why it works.** The edges picked by the loop are pairwise
non-adjacent — once `(u,v)` is processed, every edge touching `u` or `v`
is covered and will never be picked. So the picked edges form a
**matching** `M`.

```
  ┌───────────────────────────────────────────────┐
  │  picked edges form a matching M               │
  │                                               │
  │   u1 ●━━━━━● v1      u2 ●━━━━━● v2            │
  │       │  ╲            ╱  │                    │
  │       │   ╲──────────╱   │   (other edges,    │
  │       ●    ●         ●   ●    all covered)    │
  │                                               │
  │  ANY cover must contain ≥ 1 endpoint of each  │
  │  matched edge, and those endpoints are all    │
  │  distinct  ⇒  OPT ≥ |M|                       │
  │  ALG takes both endpoints ⇒ ALG = 2|M|        │
  │                          ⇒ ALG ≤ 2·OPT        │
  └───────────────────────────────────────────────┘
```

```
  |M| ≤ OPT   and   ALG = 2·|M|   ⇒   ALG ≤ 2·OPT
```

**Read it as:** the matching is a *witness* — a proof of a lower bound on
the optimum — and the algorithm pays exactly twice the witness.

- `M` — a maximal matching (no edge can be added), not necessarily maximum

This is the whole trick of approximation algorithms in one paragraph:
**find a structure that is simultaneously a lower bound on OPT and a
recipe for a solution.** Everything in §6 and §7 is a more sophisticated
version of the same move.

### 4.3 Why the "obvious" greedy is worse

Repeatedly picking the maximum-degree vertex is `Θ(log n)`, not 2. The
counterexample family (Johnson 1974; Papadimitriou and Steiglitz):

```
  LEFT  L = n vertices        ← this is the optimum, size n
  RIGHT groups R_2 … R_n :
        R_i has ⌊n/i⌋ vertices, each joined to a
        distinct i-subset of L, subsets disjoint
        within a group.

  Every vertex of L ends up with degree ≈ H(n) − 1.
  Every vertex of R_n has degree n  → greedy eats R_n
  first, then R_{n-1}, … and never touches L.

  ALG = Σ_{i=2..n} ⌊n/i⌋ ≈ n·(H(n) − 1)
  OPT = n
  ───────────────────────────────────────────────
   n         OPT        greedy-by-degree    ratio
   100        100              419           4.2
   1,000    1,000            6,485           6.5
   10^6      10^6         1.39 × 10^7        13.9
```

> **Key idea.** The algorithm with the *better guarantee* is the one that
> looks dumber. "Take both endpoints" ignores structure and is therefore
> immune to structure being adversarial. "Take the biggest degree" is
> smarter on average and unboundedly worse on the tail. That trade
> recurs; §12 is about choosing which side of it you want.

In practice, run **both** and return the smaller — the guarantee is
preserved (it is `min(2·OPT, H(n)·OPT) ≤ 2·OPT`) and the greedy usually
wins on real graphs.

> **Java dev note.** JGraphT ships all of these in
> `org.jgrapht.alg.vertexcover`: `GreedyVCImpl` (degree greedy),
> `ClarksonTwoApproxVCImpl` and `BarYehudaEvenTwoApproxVCImpl` (weighted
> 2-approximations — Bar-Yehuda–Even is the primal-dual algorithm of §7),
> and `RecursiveExactVCImpl` for the branch-and-bound exact answer.
> JGraphT's own javadoc warns that `GreedyVCImpl` is "often, but not
> always" better and recommends the Clarkson 2-approximation when you need
> the floor. Take the hint and run both.

### 4.4 What 2 costs you, and whether anyone can do better

The honest ceiling, as of August 2026:

| Result | Bound | Under |
|---|---|---|
| Best known algorithm | `2 − Θ(1/√log n)` | nothing |
| Dinur–Safra 2005 | no `1.3606` | P ≠ NP |
| Khot–Minzer–Safra 2018 | no `√2 ≈ 1.4142` | P ≠ NP |
| Khot–Regev 2008 | no `2 − ε` | Unique Games |

Fifty years of work has not moved the practical ratio below 2 by more
than a vanishing term, and under the Unique Games Conjecture it never
will. **The 2-approximation is, for engineering purposes, the answer.**

---

## 5. Local search: the technique you are already running

### 5.1 What it is, formally

Pick a neighbourhood relation `N(x)` — the set of solutions reachable
from `x` by one small move. Repeat: if some `y ∈ N(x)` is better, move to
it. Stop at a **local optimum**.

```
   objective
      ▲
      │        ╭╮                 global optimum
      │   ╭╮   ││        ╭─╮         ↓
      │  ╱  ╲ ╱  ╲   ╭╮ ╱   ╲     ╭─────╮
      │ ╱    ▼    ╲ ╱  ╲╱     ╲  ╱       ╲
      │╱  local    ▼            ▼         ╲
      └────────────────────────────────────▶
                 solution space

   The GUARANTEE comes from a local-optimality
   INEQUALITY, not from finding the global one:
   "no single move improves things" is itself a
   system of constraints you can sum up.
```

That last sentence is the whole method. You never argue that local search
finds the best solution. You argue that *the absence of an improving move*
forces an inequality, and you sum those inequalities over all vertices,
all facilities, all machines.

### 5.2 Max cut in five lines, with the proof

Partition `V` into `(S, V\S)`. Move a vertex to the other side whenever
that increases the number of crossing edges.

At a local optimum, every vertex `v` has at least half of its incident
edges crossing — otherwise moving `v` would strictly increase the cut.

```
  2 · |cut|  =  Σ_v  cutdeg(v)          (each cut edge counted twice)
             ≥  Σ_v  deg(v) / 2         (local optimality, per vertex)
             =  2·|E| / 2  =  |E|

  ⇒  |cut| ≥ |E| / 2 ≥ OPT / 2
```

**Read it as:** at a local optimum at least half of all edges cross the
cut, and since no cut can exceed all edges, we are within a factor 2 of
the best cut.

- `cutdeg(v)` — number of edges from `v` to the *other* side
- `deg(v)` — total degree of `v`

**Termination.** Every move increases an integer bounded by `|E|`, so
there are at most `|E|` moves. That is not an accident of this problem —
it is the general worry: local search terminates when the potential is a
bounded integer, and is only *pseudo*-polynomial when the potential is a
real number (e.g. weighted costs). The standard fix is to accept a move
only when it improves by a factor `(1 + ε/n)`, which caps the iteration
count at `O((n/ε)·log(initial/OPT))` at the cost of `(1+ε)` in the ratio.
Remember that trick; it is how every production local search stops.

For reference, the semidefinite-programming algorithm of Goemans and
Williamson (*JACM* 42(6), 1995) gets 0.87856 for max cut, and under the
Unique Games Conjecture (Khot, Kindler, Mossel, O'Donnell 2007) that
constant is optimal. Local search gets 0.5 for five lines of code.

### 5.3 The guarantees worth memorising

| Problem | Move | Ratio |
|---|---|---|
| Max cut | flip one vertex | 1/2 |
| Max directed cut | flip one vertex | 1/3 |
| k-median | swap 1 facility | 5 |
| k-median | swap p facilities | 3 + 2/p |
| k-means | swap p facilities | 9 + ε |

The `k`-median results are Arya, Garg, Khandekar, Meyerson, Munagala and
Pandit (*SIAM J. Comput.* 33(3), 2004); `k`-means local search is Kanungo
et al. (2002). Both are the reason "run `k`-means++ then do local swaps"
is a defensible production choice rather than folklore.

### 5.4 Where you are already running local search

```
  ┌──────────────────────┬──────────────────────────────┐
  │ Kubernetes           │ move a pod off an under-used │
  │ descheduler v0.36.0  │ node; HighNodeUtilization     │
  │ (20 May 2026)        │ and LowNodeUtilization are    │
  │                      │ literally neighbourhood defs  │
  ├──────────────────────┼──────────────────────────────┤
  │ Karpenter v1.14.1    │ consolidation: try replacing  │
  │ LTS (21 Aug 2026)    │ N nodes with N−1, or a big    │
  │                      │ node with a cheaper shape     │
  ├──────────────────────┼──────────────────────────────┤
  │ Cruise Control       │ partition/leader swaps under  │
  │ 2.5.146 (Nov 2025)   │ a LEXICOGRAPHIC goal list —   │
  │                      │ hard goals then soft goals    │
  ├──────────────────────┼──────────────────────────────┤
  │ JVM JIT register     │ graph colouring + spill/       │
  │ allocator            │ re-materialise local moves    │
  └──────────────────────┴──────────────────────────────┘
```

> **Java dev note.** Cruise Control is the cleanest example in the JVM
> world of a *goal-stack* local search, and it teaches the right lesson:
> its objective is not a single number but an ordered list of goals
> (`RackAwareGoal`, `ReplicaCapacityGoal`, `DiskCapacityGoal`, then soft
> ones like `LeaderReplicaDistributionGoal`). Lexicographic objectives
> destroy most approximation guarantees — you cannot sum inequalities
> across incomparable objectives — which is why Cruise Control ships a
> *proposal preview* and a human approval step rather than a ratio. When
> your objective is a priority list, expect a heuristic, and design the
> review gate accordingly.

---

## 6. LP relaxation and rounding, worked end to end

### 6.1 The move

Integer programs are NP-hard. Linear programs are polynomial (Khachiyan
1979; and in practice simplex or interior point are fast). So:

```
   ┌──────────────┐  drop integrality  ┌──────────────┐
   │  INTEGER     │ ─────────────────▶ │  LINEAR      │
   │  PROGRAM     │   x ∈ {0,1}        │  PROGRAM     │
   │  (NP-hard)   │      ↓             │  (poly time) │
   │              │   0 ≤ x ≤ 1        │              │
   └──────────────┘                    └──────┬───────┘
                                              │ solve
          ┌───────────────────────────────────┘
          ▼
   ┌──────────────┐   ROUND    ┌────────────────────┐
   │ fractional   │ ─────────▶ │ integral solution  │
   │ x* (useless  │            │ feasible, provably │
   │ by itself)   │            │ ≤ ρ · LP  ≤ ρ·OPT  │
   └──────────────┘            └────────────────────┘

   The LP value is ALSO a LOWER BOUND on OPT.
   You get the algorithm AND the certificate from
   one solve. That is the whole appeal.
```

Because the LP's feasible region *contains* every integer solution,
`LP ≤ OPT` for a minimisation problem — always. So if the rounding step
costs at most a factor `ρ` over the LP, you have `ALG ≤ ρ·LP ≤ ρ·OPT`
without ever knowing `OPT`.

### 6.2 Vertex cover, written as an LP

```
  minimise    Σ_v  w_v · x_v
  subject to  x_u + x_v ≥ 1     for every edge (u,v) ∈ E
              x_v ∈ [0, 1]      for every v ∈ V
```

**Read it as:** buy fractions of vertices as cheaply as possible, subject
to every edge having at least one whole vertex-unit spread over its two
endpoints.

- `x_v` — how much of vertex `v` we buy; the integer program forces
  `x_v ∈ {0,1}` ("in the cover or not")
- `w_v` — the cost of putting `v` in the cover (patching cost, say);
  unweighted means all `w_v = 1`

**The rounding rule.** `C = { v : x*_v ≥ 1/2 }`.

**Feasibility.** For any edge, `x*_u + x*_v ≥ 1`, so at least one of them
is `≥ 1/2`. Every edge is covered. ✓

**Ratio.** Each `v ∈ C` has `x*_v ≥ 1/2`, so `1 ≤ 2·x*_v`:

```
  w(C) = Σ_{v ∈ C} w_v  ≤  Σ_{v ∈ C} 2·w_v·x*_v
                        ≤  2 · Σ_{v ∈ V} w_v·x*_v
                        =  2 · LP  ≤  2 · OPT
```

**Read it as:** everything we bought, we had already half-paid for in the
LP, so we overspend by at most 2×.

### 6.3 The worked micro-example, with the honest surprise

Four services. `a`, `b`, `c` are mutually reachable (a triangle);
`d` talks only to `a`.

```
        b
       ╱ ╲
      ╱   ╲
     a─────c        edges: ab, bc, ca, ad
     │
     d
```

**Exact optimum.** `{a, b}` covers `ab`, `ca`, `ad` (all touch `a` or `b`)
and `bc` (touches `b`). So `OPT = 2`.

**Solve the LP.** Two different optimal vertex solutions, both worth 2.0:

```
  Solution P (half-integral, a genuine LP vertex)
    x_a = x_b = x_c = x_d = 0.5        LP value = 2.0
    check ab: .5+.5 = 1.0 ✓   bc ✓   ca ✓   ad ✓

  Solution Q (integral, also a vertex)
    x_a = 1, x_b = 1, x_c = 0, x_d = 0  LP value = 2.0
    check ab: 1+1 ≥ 1 ✓  bc: 1+0 ≥ 1 ✓
          ca: 0+1 ≥ 1 ✓  ad: 1+0 ≥ 1 ✓
```

Solution P really is an extreme point: the four edge constraints are all
tight there and the four constraint rows are linearly independent, so a
simplex solver can and will return it.

**Now round both.**

```
  round(P):  every x = 0.5 ≥ 0.5  →  C = {a,b,c,d},  |C| = 4
  round(Q):  a and b only         →  C = {a,b},      |C| = 2

  OPT = 2.  LP = 2.  Rounding P gives EXACTLY 2×OPT.
```

> **Key idea.** The guarantee holds — 4 ≤ 2 × 2 — but **which optimal LP
> solution your solver hands back changes the answer by a factor of two.**
> Changing solver, changing the presolve settings, or upgrading HiGHS can
> silently double your node count while every test still passes. If you
> ship LP rounding, pin the solver version and either post-process (drop
> any vertex whose removal keeps the cover valid — that fixes P to
> `{a,b,c}` or better) or ask the solver for a vertex of the *integral*
> face when one exists.

The post-processing step is cheap and mandatory in practice: a single
"can I delete this and stay feasible?" pass over the chosen set is `O(E)`
and never hurts the guarantee.

### 6.4 Half-integrality: why VC's LP is unusually well-behaved

Every extreme point of the vertex cover LP has all coordinates in
`{0, 1/2, 1}` (Nemhauser and Trotter, 1975). Two consequences you can
use:

- The `x = 1` vertices are in **some** optimal cover, and the `x = 0`
  vertices are out of some optimal cover. So you can **fix them and
  recurse on only the half-valued vertices** — a genuine kernelisation.
- The **integrality gap** is exactly 2: on the complete graph `K_n` the
  LP pays `n/2` (all halves) while `OPT = n − 1`. As `n → ∞` the ratio
  → 2.

```
       LP value on K_n  =  n/2
       OPT       on K_n  =  n − 1
       ratio → 2
  ⇒ NO rounding scheme applied to THIS LP can
    ever beat 2. To beat 2 you must change the
    RELAXATION (add odd-cycle cuts, or lift to
    an SDP), not the rounding.
```

**Read it as:** the integrality gap is a hard ceiling on the whole
technique for a given formulation. Before spending a sprint on a cleverer
rounding, compute the gap of the formulation you have.

### 6.5 Randomised rounding: set cover again, from the LP side

Set cover's LP is `min Σ x_S` subject to `Σ_{S ∋ e} x_S ≥ 1` for each
element `e`. Round it *randomly*: include set `S` with probability `x*_S`,
independently, and repeat the whole draw `t` times, taking the union.

For one round, the probability element `e` is missed is:

```
  Pr[e uncovered]  =  Π_{S ∋ e} (1 − x*_S)
                   ≤  Π_{S ∋ e} e^(−x*_S)
                   =  e^( −Σ_{S ∋ e} x*_S )
                   ≤  e^(−1)   ≈  0.368
```

**Read it as:** using `1 − z ≤ e^(−z)` and the LP constraint that the
`x*` over sets containing `e` sum to at least 1, each element survives a
round with probability at most `1/e`.

After `t = c·ln n` rounds, `Pr[e uncovered] ≤ n^(−c)`; union bound over
`n` elements gives failure probability `≤ n^(1−c)`. Expected cost is
`t · LP = O(log n)·OPT`. Same `ln n` as greedy, arrived at from the
opposite direction — and the concentration machinery is the Chernoff
bound derived in
[Expectation, Variance and Concentration](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md).

### 6.6 The one to know for scheduling: LST rounding

Lenstra, Shmoys and Tardos (*Mathematical Programming* 46, 1990) gives a
**2-approximation for makespan on unrelated machines** — job `j` takes
`p_ij` on machine `i`, with no relation between machines. This is the real
model for heterogeneous clusters (a job on a GPU node vs a CPU node).

```
  1. Guess a target makespan T (binary search on it).
  2. PARAMETRIC PRUNING: delete every variable x_ij
     with p_ij > T. A schedule of makespan T could
     not have used it anyway.
  3. LP:  Σ_i x_ij = 1            (each job assigned)
          Σ_j p_ij · x_ij ≤ T     (each machine's load)
          x_ij ≥ 0
  4. KEY STRUCTURAL FACT: an extreme point of this
     LP has at most m fractionally-assigned jobs,
     and the bipartite graph of fractional (job,
     machine) pairs is a PSEUDOFOREST — every
     connected component has at most one cycle.
  5. That structure admits a PERFECT MATCHING of
     fractional jobs to distinct machines. Assign
     along it.
  6. Each machine gets ≤ T from the integral part
     plus ≤ T from its ONE extra job (step 2 caps
     any single job at T).       ⇒  makespan ≤ 2T
```

Hardness matches closely: no `3/2 − ε` approximation unless P = NP (same
paper). Thirty-six years later, **2 is still the best known constant**,
which is a fact worth having in your pocket the next time someone
proposes to "just optimise the placement properly".

> **Java dev note.** You would not implement this. You would model it and
> call a solver: OR-Tools **v9.15** (12 January 2026) ships first-class
> Java bindings (`com.google.ortools.linearsolver.MPSolver` for LP/MIP,
> `com.google.ortools.sat.CpModel` for CP-SAT), and HiGHS **v1.15.1**
> (2 July 2026) is the strongest open-source LP/MIP core if you want to
> stay off a commercial licence. Two practical warnings: OR-Tools ships
> native libraries per platform, so your `linux/arm64` Graviton nodes need
> the matching artifact and your Docker build needs `glibc` (Alpine will
> fail at `System.loadLibrary`); and give the solver a wall-clock limit
> (`setTimeLimit`) plus a MIP gap, because "polynomial" is about the LP
> relaxation, not about the branch-and-bound tree above it.

---

## 7. Primal-dual: the LP argument without the LP solver

### 7.1 Why bother

LP rounding needs a solver: a dependency, a native library, a licence
question, a latency you do not control. The **primal-dual method** gets
the same guarantee with a `while` loop, and — this is the part that earns
its keep in production — it hands you a **numeric lower-bound certificate
for your specific instance**, computed for free along the way.

### 7.2 The dual of vertex cover is a matching

```
  PRIMAL  min  Σ_v w_v x_v                 DUAL  max  Σ_e y_e
     s.t. x_u + x_v ≥ 1  ∀ (u,v) ∈ E          s.t. Σ_{e ∋ v} y_e ≤ w_v
          x ≥ 0                                    y ≥ 0
```

**Read it as:** the primal buys vertices to cover edges; the dual sells
"value" to edges, and no vertex may have more than its own cost loaded
onto the edges touching it.

- `y_e` — the dual variable on edge `e`; think of it as how much of the
  covering budget edge `e` has claimed
- weak duality: **any** feasible `y` satisfies `Σ y_e ≤ LP ≤ OPT`

In the unweighted case the dual is exactly a fractional matching, which
is why the matching in §4.2 was a lower bound — that was primal-dual in
disguise, with `y_e = 1` on the matched edges.

### 7.3 The algorithm

```
  y ← 0 ;  C ← ∅
  while some edge e = (u,v) has both ends not tight:
      raise y_e until u or v becomes TIGHT,
        where v is tight ⟺ Σ_{e ∋ v} y_e = w_v
      add every newly tight vertex to C
  return C, and also return Σ_e y_e
```

**Analysis.** Every `v ∈ C` is tight, so `w_v = Σ_{e ∋ v} y_e`. Summing
over `C`, each edge is counted at most twice (it has two endpoints):

```
  w(C) = Σ_{v ∈ C} Σ_{e ∋ v} y_e  ≤  2 · Σ_e y_e  ≤  2 · OPT
```

**Read it as:** the cover's cost is paid entirely out of the dual, and
the dual can be double-charged at most once per endpoint, giving 2.

This is `BarYehudaEvenTwoApproxVCImpl` in JGraphT, and Bar-Yehuda and Even
published it in 1981 — before the LP-rounding framing existed.

### 7.4 The certificate, which is the actual product

```
  ┌───────────────────────────────────────────────┐
  │   THE SEESAW YOU CAN PRINT ON A DASHBOARD     │
  │                                               │
  │   Σ y_e ────────── OPT ────────── w(C)        │
  │   (dual, computed) (unknown)  (your answer)   │
  │      ▲                              ▲         │
  │      └──────── you know BOTH ───────┘         │
  │                                               │
  │   instance gap = w(C) / Σ y_e                 │
  │                                               │
  │   worst-case theorem says gap ≤ 2.            │
  │   On YOUR graph it is usually 1.02–1.15,      │
  │   and now you can say so with a number.       │
  └───────────────────────────────────────────────┘
```

> **Key idea.** The worst-case ratio answers "how bad could this ever
> get". The **instance gap** answers "how much money is left on the table
> right now", which is the question your manager is actually asking.
> Every technique in this document that produces a lower bound —
> matchings, LP values, duals, the `Σ sizes / capacity` bound in §10 —
> should be logged as a metric, not just used in a proof.

### 7.5 Where else primal-dual shows up

Goemans and Williamson turned this into a general framework (*SIAM J.
Comput.* 24(2), 1995) covering constrained forest problems: **Steiner
forest**, generalised Steiner network, prize-collecting variants — all
2-approximations from the same "raise duals until something goes tight,
then prune" skeleton, all solver-free. If you ever need to build a
minimum-cost overlay network connecting specified pairs of regions, that
is the paper.

> **Java dev note.** The primal-dual loop is `O(E)` with a union-find and
> allocates nothing per iteration — it is a perfectly reasonable thing to
> run inside a Spring `@Scheduled` reconciler every 30 seconds on a graph
> of a few thousand nodes. Emit both numbers as Micrometer gauges:
> `cover.cost` and `cover.lower_bound`. Alert on the *ratio* crossing a
> threshold, not on the cost — cost rises when the graph grows, the ratio
> rises only when your algorithm is genuinely doing badly.

---

## 8. PTAS and FPTAS: buying accuracy by the ε

### 8.1 The definitions, and the trap in the second one

An **approximation scheme** takes `ε` (epsilon — the accuracy you ask
for) as an *input* and returns a `(1 + ε)`-approximation (minimisation) or
a `(1 − ε)`-approximation (maximisation).

| Class | Runtime | Example |
|---|---|---|
| **PTAS** | poly in `n` for each fixed ε | Euclidean TSP |
| **EPTAS** | `f(1/ε) · poly(n)` | makespan, fixed m |
| **FPTAS** | poly in `n` **and** `1/ε` | knapsack |

- PTAS permits `n^(1/ε)` or worse. At `ε = 0.1` that is `n^10`.
- EPTAS pulls the `ε` out of the exponent on `n` but `f` may be
  `2^(2^(1/ε))`, which is worse than useless.
- FPTAS is the only one of the three that is unconditionally practical.

```
  A PTAS WITH RUNTIME n^(1/ε):  n = 1000
  ┌────────┬─────────────┬──────────────────────┐
  │   ε    │  exponent   │  operations          │
  ├────────┼─────────────┼──────────────────────┤
  │  0.5   │      2       │  10^6      instant   │
  │  0.2   │      5       │  10^15     ~11 days  │
  │  0.1   │     10       │  10^30     no        │
  │  0.05  │     20       │  10^60     no        │
  └────────┴─────────────┴──────────────────────┘
   "There is a PTAS" is a statement about the
   complexity CLASS, not about your Tuesday.
   ALWAYS read the exponent before celebrating.
```

The containment picture:

```
   ┌───────────────────────────────────────────┐
   │  NPO  (all NP optimisation problems)      │
   │  ┌─────────────────────────────────────┐  │
   │  │ APX  (some constant-factor approx)  │  │
   │  │   vertex cover 2 · max cut 0.878    │  │
   │  │   bin packing · metric TSP 1.5      │  │
   │  │  ┌───────────────────────────────┐  │  │
   │  │  │ PTAS   Euclidean TSP,          │  │  │
   │  │  │        makespan (identical m)  │  │  │
   │  │  │  ┌─────────────────────────┐   │  │  │
   │  │  │  │ FPTAS   knapsack        │   │  │  │
   │  │  │  └─────────────────────────┘   │  │  │
   │  │  └───────────────────────────────┘  │  │
   │  └─────────────────────────────────────┘  │
   │   OUTSIDE APX: set cover (ln n),          │
   │   general TSP (no constant), clique       │
   └───────────────────────────────────────────┘
   All containments are STRICT unless P = NP.
```

### 8.2 The knapsack FPTAS, derived

**Problem.** `n` items, item `i` has profit `p_i` and weight `w_i`;
capacity `W`. Maximise total profit subject to total weight `≤ W`.

**Why the textbook DP is not polynomial.** The classic
`dp[i][w]` table is `O(n·W)`. `W` is written in binary, so `W` can be
`2^64` with an input of 20 bytes: that is *pseudo*-polynomial, polynomial
in the *value* of `W`, exponential in its *length*.

**The move: make the profits small instead.** Profits are what we
approximate, so we can afford to destroy their low-order bits.

```
  drop any item with w_i > W          (it can never fit)
  P_max ← max_i p_i                   (so OPT ≥ P_max)
  K ← ε · P_max / n                   (the scaling quantum)
  p'_i ← ⌊ p_i / K ⌋                  (rounded-down profits)
  solve EXACTLY by DP over the scaled profits:
     minW[i][q] = min weight using items 1..i
                  to reach scaled profit exactly q
  return the best q with minW[n][q] ≤ W
```

**Read it as:** quantise profits into buckets of size `K`, then solve the
quantised problem perfectly. The quantisation error is what you pay.

- `K` — the quantum; each item loses at most `K` of profit to rounding
- `P_max` — the largest single profit, a lower bound on `OPT`
- `ε` (epsilon) — the accuracy parameter you choose

**Runtime.** Scaled profits are at most `P_max/K = n/ε`, so the total
scaled profit is at most `n²/ε`. The DP is `n` items × `n²/ε` profit
values:

```
  O( n³ / ε )        classic scaling FPTAS
```

**Read it as:** polynomial in `n` *and* in `1/ε`, with no dependence on
`W` at all — which is exactly the definition of an FPTAS.

**Error, in four lines.** Let `S*` be an optimal set and `S` the set the
DP returns. Scaling down loses at most `K` per item, and `S*` has at most
`n` items:

```
  p(S)  ≥  K · Σ_{i∈S} p'_i          (floor loses ≤ K each)
        ≥  K · Σ_{i∈S*} p'_i         (DP is optimal on p')
        ≥  Σ_{i∈S*} (p_i − K)
        =  OPT − n·K
        =  OPT − ε·P_max
        ≥  OPT − ε·OPT  =  (1 − ε)·OPT
```

**Read it as:** each of the at-most-`n` chosen items loses under `K` of
profit; `n·K` was defined to be `ε·P_max`; and `P_max ≤ OPT` because the
single best item is always a feasible solution.

That last inequality is why we set `K` in terms of `P_max` rather than
some absolute unit: it converts an *additive* error into a *relative* one.
Notice how everything hinged on finding a cheap lower bound on `OPT` —
the same theme as §4.2, §6.1 and §7.4.

### 8.3 Small honest numbers

Capacity `W = 10`. Four items, deliberately near-identical:

```
  item    profit   weight
    A       100       5
    B        99       5
    C        97       5
    D        95       5

  Only two items fit.  OPT = A + B = 199.
```

**Run with ε = 0.5** (a deliberately sloppy 50% ask):

```
  K = ε·P_max/n = 0.5 · 100 / 4 = 12.5

  p'_A = ⌊100/12.5⌋ = 8
  p'_B = ⌊ 99/12.5⌋ = ⌊7.92⌋ = 7
  p'_C = ⌊ 97/12.5⌋ = ⌊7.76⌋ = 7
  p'_D = ⌊ 95/12.5⌋ = ⌊7.60⌋ = 7

  Best scaled pair = 8 + 7 = 15, achieved by
  A+B, A+C and A+D — a THREE-WAY TIE.
  The DP may return A+D  →  true profit 195.

  error   = 199 − 195 = 4        (2.0% off)
  allowed = ε·OPT = 0.5 · 199 = 99.5
```

**Run with ε = 0.1:**

```
  K = 0.1 · 100 / 4 = 2.5
  p'_A = 40,  p'_B = 39,  p'_C = 38,  p'_D = 38
  Best scaled pair = 40 + 39 = 79  →  A + B  →  199 = OPT
```

Two lessons, both load-bearing:

1. **The guarantee was wildly loose.** Promised 50% error, delivered 2%.
   That is typical, and it is exactly why you must never size capacity off
   the worst-case ratio (§13).
2. **The failure mode is ties, not drift.** Scaling collapses distinct
   profits into equal buckets and the DP picks arbitrarily among them. If
   your profits are near-uniform — which is the common case for
   "importance scores" — a coarse `ε` turns your careful ranking into a
   coin flip. Break ties on the *unscaled* profit; it costs nothing and
   recovers most of the loss.

### 8.4 What the state of the art actually is

Knapsack's FPTAS is one of the most-optimised objects in algorithms, and
it moved recently:

| Result | Runtime | Year |
|---|---|---|
| Textbook scaling | `O(n³/ε)` | 1975 |
| Lawler / Kellerer–Pferschy | `Õ(n + 1/ε³)` | 1979–2004 |
| Deng, Jin, Mao | `Õ(n + (1/ε)^(11/5))` | 2023 |
| Mao; Chen–Lyu–Jin | `Õ(n + (1/ε)²)` | STOC 2024 |

And it is **done**: under the (min,+)-convolution hypothesis there is no
`O((n + 1/ε)^(2−δ))` FPTAS for any constant `δ` (delta) `> 0`, so the STOC 2024
bound is optimal up to polylog factors. (Mao, *(1−ε)-Approximation of
Knapsack in Nearly Quadratic Time*, STOC 2024; Chen, Lyu, Jin; the
matching conditional lower bound comes from Cygan et al. and Künnemann et
al. on (min,+)-convolution.)

### 8.5 The rule that tells you when an FPTAS is impossible

> **Key idea.** A problem that is **strongly NP-hard** — NP-hard even when
> all numbers in the input are bounded by a polynomial in `n` — admits no
> FPTAS unless P = NP.

**Why.** An FPTAS with `ε < 1/(n·p_max)` would have error smaller than the
smallest gap between two distinct objective values, hence would be exact,
and would run in polynomial time because `1/ε` is polynomial. Contradiction.

This one line settles a lot of arguments:

| Problem | Strongly NP-hard? | Best scheme |
|---|---|---|
| Knapsack | no (numbers matter) | **FPTAS** |
| Bin packing | **yes** | APTAS only |
| Makespan (m fixed) | no | FPTAS |
| Makespan (m input) | **yes** | PTAS/EPTAS |
| Set cover | yes, and worse | none (ln n) |

Bin packing is the one to remember, because it explains §10: you can get
`(1 + ε)·OPT + O(1)` bins (an *asymptotic* PTAS, de la Vega and Lueker
1981), but never `(1 + ε)·OPT` flat — deciding "2 bins or 3?" is
Partition, so any algorithm beating `3/2` absolute would solve an
NP-complete problem.

> **Java dev note.** Two mechanical traps in the scaled DP. First,
> `int` overflow: the scaled profit axis is `n²/ε` wide, which for
> `n = 10^5, ε = 0.01` is `10^12` — use `long` for the profit index and
> size the array by the *actual* `Σ p'_i`, not the bound. Second, the DP
> is a `long[]` of `minWeight` indexed by profit, iterated **downward**
> over profits for the 0/1 case, exactly like the classic 1-D knapsack —
> get that loop direction wrong and you silently allow each item to be
> taken many times, which does not throw and does not fail small tests.
> A `long[]` of `10^7` entries is 80 MB and will visibly move your GC;
> the modern `Õ(n + 1/ε²)` algorithms exist precisely to avoid that array.

---

## 9. Inapproximability: what a hardness proof buys you on a Tuesday

### 9.1 The machine that produces these results

The **PCP theorem** (Arora, Safra; Arora, Lund, Motwani, Sudan, Szegedy,
1992/98) says every NP proof can be rewritten so a verifier reading
`O(1)` random bits of it is convinced. Equivalently: for some NP-hard
problems it is hard to distinguish "all constraints satisfiable" from
"at most a `0.9` fraction satisfiable". That **gap** is the whole game —
an algorithm with ratio better than the gap would decide the underlying
NP-complete problem.

```
   YES instances          NO instances
   value ≥ c              value ≤ s
   ────────●──────────────────●─────────▶
           c                  s
           └──── the GAP ─────┘
   Any ρ-approximation with ρ < c/s would tell
   the two apart in poly time  ⇒  P = NP.
```

### 9.2 The table worth pinning above your desk

| Problem | Best known | Hard beyond | Under |
|---|---|---|---|
| Vertex cover | 2 | √2 ≈ 1.414 | P ≠ NP |
| Vertex cover | 2 | 2 − ε | UGC |
| Set cover | ln n | (1−o(1))·ln n | P ≠ NP |
| Max 3-SAT | 7/8 | 7/8 + ε | P ≠ NP |
| Max cut | 0.8786 | 0.8786 | UGC |
| Metric TSP | 3/2 − 10^−36 | 123/122 | P ≠ NP |
| General TSP | none | any constant | P ≠ NP |
| Max clique | n / polylog n | n^(1−ε) | P ≠ NP |
| Bin packing | asympt. 1+ε | 3/2 absolute | P ≠ NP |

Sources: Khot–Minzer–Safra (STOC 2017/*Annals* 2018) for √2;
Khot–Regev (2008) for 2−ε; Dinur–Steurer (STOC 2014) for set cover;
Håstad (*JACM* 2001) for the tight 7/8 on Max 3-SAT — note that a
**random assignment** already achieves 7/8, so on that problem all the
cleverness in the world is worth zero; Karlin, Klein and Oveis Gharan
(STOC 2021 / *Operations Research* 2023) broke Christofides–Serdyukov's
3/2 for metric TSP by `ε > 10^−36`, which is a genuine mathematical
landmark and a practical irrelevance, and is worth quoting exactly for
that contrast.

### 9.3 What to actually do with a hardness result

**Doctrine 1 — stop tuning.** If your heuristic sits within a few percent
of the hardness threshold, the remaining headroom is bounded by a theorem.
Redirect the sprint.

**Doctrine 2 — change the instance class, not the algorithm.** Hardness is
worst-case over *all* inputs. Real inputs have structure, and structure
often collapses the hardness:

```
  Vertex cover, general graph        → 2, and stuck
  Vertex cover, bipartite graph      → EXACT (König:
       min VC = max matching, poly)
  Vertex cover, planar graph         → PTAS (Baker)
  Vertex cover, tree                 → EXACT, linear DP
  Vertex cover, OPT = k small        → FPT, 1.2738^k·poly
  ───────────────────────────────────────────────────
  Bin packing, item sizes ≥ 1/3      → few per bin, easy
  Bin packing, ≤ 5 distinct sizes    → EXACT via config
       ILP with a constant number of columns
```

Before accepting a ratio, ask what is true of *your* pods, *your*
dependency graph. "All our containers request between 250m and 2000m on a
4000m node" is a structural fact that changes which theorem is binding.

**Doctrine 3 — change the objective.** Absolute → asymptotic. Optimality →
bicriteria. Or buy resource augmentation: 10% headroom is often cheaper
than any algorithmic improvement that is even theoretically available.

> **Java dev note.** Doctrine 2 has a JVM-flavoured version you use every
> day: `HashMap` is `O(n)` in the worst case and `O(1)` in practice
> because real keys are not adversarial — until someone
> [makes them adversarial](07-Hash-Functions-at-Scale.md). Structural
> assumptions that buy you performance are only safe when the input is not
> chosen by an attacker. Scheduling inputs come from your own developers,
> so the assumption is usually fine; WAF rule inputs do not, so it is not.

---

## 10. Bin packing, FFD, and why this is the Kubernetes scheduler

### 10.1 The problem, and the exact mapping

```
  Items of size s_1 … s_n ∈ (0, 1];  bins of capacity 1.
  Minimise the number of bins used.

  ┌──────────────────┬───────────────────────────────┐
  │ bin packing      │ Kubernetes                    │
  ├──────────────────┼───────────────────────────────┤
  │ bin              │ node (its Allocatable)        │
  │ item             │ pod (its resource REQUESTS)   │
  │ item size        │ requests / allocatable        │
  │ #bins            │ #nodes  →  the invoice        │
  │ capacity 1       │ allocatable = capacity        │
  │                  │   − kube-reserved             │
  │                  │   − system-reserved           │
  │                  │   − eviction-hard             │
  │ 2 dimensions     │ CPU **and** memory (§10.5)    │
  │ online arrivals  │ pods created over time        │
  │ items leave      │ pods terminate → holes        │
  └──────────────────┴───────────────────────────────┘
```

Note the row that catches people: `allocatable` is meaningfully smaller
than `capacity`. On a typical `m6i.xlarge` (4 vCPU, 16 GiB), allocatable
lands near 3920m CPU and about 14.2 GiB — so a "4 vCPU node" packs 3.92
vCPU of requests, and a pod requesting exactly `1000m` fits **three**
times, not four. Bin-packing arithmetic done against `capacity` instead
of `allocatable` is wrong before the algorithm even runs.

### 10.2 The algorithms and their bounds

| Algorithm | Bins scanned | Bound |
|---|---|---|
| NextFit | last only | `2·OPT` |
| FirstFit | all, in order | `⌊1.7·OPT⌋` |
| BestFit | tightest fit | `⌊1.7·OPT⌋` |
| **FirstFitDecreasing** | sorted desc | `(11/9)OPT + 6/9` |
| BestFitDecreasing | sorted desc | same as FFD |

FirstFit's `⌊1.7·OPT⌋` is **absolute and tight** (Dósa and Sgall, STACS
2013 — the asymptotic 1.7 dated from 1974 and the absolute version took
another 39 years). FFD's `(11/9)OPT + 6/9` is also tight (Dósa and Sgall,
*TCS* 510, 2013).

Sorting descending is the entire difference between 1.7 and 1.22. **One
`Comparator.reverseOrder()` is worth roughly 28% of your node count in
the worst case**, which is the highest return-on-effort line in this
document.

### 10.3 Worked micro-example: the 3-vs-4 node instance

Nodes of 4000m allocatable CPU. Nine pods:

```
   2 × 2000m      (two "big" services)
   3 × 1333m      (three mid-tier)
   4 × 1000m      (four sidecar-ish)

   total requests = 4000 + 3999 + 4000 = 11,999m
   lower bound    = ⌈11999 / 4000⌉ = 3 nodes
```

**FFD** sorts descending: `2000, 2000, 1333, 1333, 1333, 1000, 1000,
1000, 1000`.

```
  node1: 2000 → 2000
         1333 → 3333        (+1000 would be 4333 ✗)
  node2: 2000 → 2000
         1333 → 3333        (+1000 ✗)
  node3: 1333 → 1333
         1000 → 2333
         1000 → 3333        (+1000 ✗)
  node4: 1000 → 1000

  FFD = 4 nodes.  Free space: 667+667+667+3000
```

**Optimal** is 3 — you just have to not be greedy:

```
  node1: 2000 + 2000                 = 4000  ✓
  node2: 1333 + 1333 + 1333          = 3999  ✓
  node3: 1000 + 1000 + 1000 + 1000   = 4000  ✓
```

```
   ┌─────────── FFD (4 nodes) ────────────┐
   │ n1 ████████████░░░░  2000+1333       │
   │ n2 ████████████░░░░  2000+1333       │
   │ n3 ████████████░░░░  1333+1000+1000  │
   │ n4 ████░░░░░░░░░░░░  1000            │
   └──────────────────────────────────────┘
   ┌─────────── OPT (3 nodes) ────────────┐
   │ n1 ████████████████  2000+2000       │
   │ n2 ████████████████  1333×3          │
   │ n3 ████████████████  1000×4          │
   └──────────────────────────────────────┘

   33% more nodes than necessary, and the
   FFD bound permits it: 11/9·3 + 6/9 = 4.33
```

This is the §2.2 point made concrete: at `OPT = 3` the "22% guarantee"
allows 33%, and FFD takes it. It is also the reason a small cluster
benefits far more from an exact solver than a large one — at 3 nodes the
gap is a third of your bill; at 300 nodes it is 2%.

### 10.4 What Kubernetes actually does — and it is not FFD

> **Key idea.** The default kube-scheduler **spreads, it does not pack.**
> `NodeResourcesFit` defaults to the `LeastAllocated` scoring strategy,
> which prefers the *emptiest* node. Out of the box you are running the
> opposite of bin packing, on purpose, for availability.

Verified against Kubernetes **v1.37.0** (released 26 August 2026); the
strategy names have been stable since the `kubescheduler.config.k8s.io/v1`
API. To pack, you must ask:

```yaml
apiVersion: kubescheduler.config.k8s.io/v1
kind: KubeSchedulerConfiguration
profiles:
- schedulerName: bin-packing
  pluginConfig:
  - name: NodeResourcesFit
    args:
      scoringStrategy:
        type: MostAllocated
        resources:
        - name: cpu
          weight: 1
        - name: memory
          weight: 1
```

`RequestedToCapacityRatio` is the more expressive option — you hand it a
piecewise-linear utilisation→score curve:

```yaml
      scoringStrategy:
        type: RequestedToCapacityRatio
        resources:
        - name: cpu
          weight: 3
        - name: memory
          weight: 1
        requestedToCapacityRatio:
          shape:
          - utilization: 0
            score: 0
          - utilization: 100
            score: 10
```

The node score is:

```
  NodeScore = Σ_r ( score_r · weight_r ) / Σ_r weight_r
  utilisation_r = (requested_r + used_r) / allocatable_r · 100
```

**Read it as:** each resource's utilisation is mapped through the shape
curve to a 0–10 score, then the per-resource scores are combined as a
weighted average.

- `r` — a resource (cpu, memory, or an extended resource like
  `nvidia.com/gpu`)
- rising shape (0→0, 100→10) = **pack**; falling shape (0→10, 100→0) =
  **spread**, which is the `LeastAllocated` default in different clothes

The shape is where the real engineering lives. A rising *staircase* that
plateaus at, say, 80% utilisation packs hard up to 80% and then stops
caring — which is how you bin-pack while preserving burst headroom. A
pure 0→10 ramp will fill nodes to 99% and then your first traffic spike
becomes a CPU-throttling incident.

Full mechanics — filter/score/bind, `PodTopologySpreadConstraints`,
preemption, and the interaction with the Cluster Autoscaler — are in
[Scheduling, Resources and Autoscaling](../../Platform-Engineering-and-SRE/Part-1-Kubernetes-Depth/03-Scheduling-Resources-and-Autoscaling.md).
The cost framing is in
[FinOps and Cloud Cost Engineering](../../Platform-Engineering-and-SRE/Part-5-Platform-and-Cost/26-FinOps-and-Cloud-Cost-Engineering.md);
the headroom question is
[Capacity Planning and Load Testing](../../Platform-Engineering-and-SRE/Part-4-SRE-Practice/19-Capacity-Planning-and-Load-Testing.md).

### 10.5 Two dimensions ruin everything

CPU and memory are packed **simultaneously**. That is **vector bin
packing**, and it is qualitatively harder than the 1-D story:

```
  Node: 4000m CPU, 16 GiB RAM

  pod P: 3500m CPU,  1 GiB      (CPU-heavy)
  pod Q:  200m CPU, 14 GiB      (RAM-heavy)

  P + Q fits perfectly.   P + P does not.  Q + Q does not.

  A 1-D scheduler scoring on CPU alone happily puts
  P and P together and OOMKills nothing — it just
  strands 30 GiB of RAM across two nodes and bills
  you for it. "Stranded" resource is the term of art.
```

| Fact | Value |
|---|---|
| FFD in `d` dims | `d + 7/10` (Garey et al. 1976) |
| Best known | `ln d + 0.807 + ε` |
| Hardness (large `d`) | no `d^(1−ε)` approximation |
| No APTAS even at `d = 2` | Woeginger 1997 |

The `ln d + 0.807` result is Bansal, Eliáš and Khan (SODA 2016; improved
via iterative randomised rounding, 2022). The practical reading: with
`d = 2` the theory is close to the 1-D story, so CPU+memory packing is
tractable; but each extra scarce dimension you add — GPU, ephemeral
storage, network bandwidth, `hugepages`, PID limits, an
`extended-resource` for a licence — degrades the achievable ratio, and
adding a fifth dimension because one team wanted a soft quota is a real
cost, not an abstraction.

The mitigation that works is **normalising the aspect ratio**: pick node
shapes whose CPU:RAM ratio matches your workload mix (`c`-family for
CPU-heavy, `r`-family for memory-heavy) so that a pod is roughly the same
"size" in both dimensions. Vector bin packing with all items on the
diagonal *is* 1-D bin packing.

### 10.6 Pods leave: dynamic bin packing, and why you need a second loop

Classic bin packing is offline. Kubernetes is **online with departures**,
which is strictly worse — an adversary can create holes you cannot fill.
No online algorithm beats a competitive ratio of **1.54278** even without
departures (Balogh, Békési, Dósa, Epstein, Levin, 2018–2021); the best
known online algorithm achieves about **1.578** (same group, ESA 2018).

So production does the only sane thing: **run an online algorithm for
admission, and a periodic offline re-pack for cleanup.**

```
   ┌──────────────┐   pod created    ┌──────────────┐
   │ kube-        │ ───────────────▶ │ online       │
   │ scheduler    │   ~ms budget     │ decision,    │
   └──────────────┘                  │ never moved  │
                                     └──────┬───────┘
        pods terminate over hours           │
                    ▼                       ▼
              ┌─────────────────────────────────┐
              │ FRAGMENTATION: 240 nodes at 41% │
              └─────────────┬───────────────────┘
                            ▼
   ┌────────────────────────────────────────────┐
   │ SECOND LOOP (offline-ish, minutes budget)  │
   │  • descheduler v0.36.0: evict from under-  │
   │    used nodes (LowNodeUtilization) and     │
   │    over-used ones (HighNodeUtilization)    │
   │  • Karpenter v1.14.1 LTS consolidation:    │
   │    simulate "can these pods fit on fewer   │
   │    or cheaper nodes?" and replace          │
   │  • both are gated by PodDisruptionBudgets  │
   └────────────────────────────────────────────┘
```

This is the same architecture as an LSM compactor: cheap append-only
writes online, expensive reorganisation offline, with the reorganisation
rate-limited so it never competes with the foreground. Compare
[LSM-Trees and B-Trees](../Part-3-Search-and-Indexing/17-LSM-Trees-and-B-Trees.md).

### 10.7 Real deployments, real numbers

- **Google Autopilot** (Rzadca et al., EuroSys 2020): autopiloted jobs
  run at **23% slack** versus **46%** for hand-tuned ones. Slack here is
  the gap between requested and actually used — the input to the packing
  problem, not the packing itself. **Fixing your requests is worth more
  than fixing your packer**, and it is strictly easier.
- **Google LAVA** (arXiv:2412.09840, December 2024, revised June 2025;
  Ling, Worah, McKinley et al.): lifetime-aware VM placement in
  production. Reported gains: stranded compute **−3%**, stranded memory
  **−2%**, empty hosts **+2.3 to +9.2 percentage points**. Those are the
  honest magnitudes at hyperscale — single-digit percentages, worth
  enormous money, and nowhere near the 22% that the FFD bound might have
  led you to expect.
- **Karpenter v1.14.1 LTS** (21 August 2026, supported to July 2027):
  consolidation plus instance-type flexibility. The flexibility matters
  more than the packing — allowing 30 instance types means the bin *size*
  is a decision variable, which is a strictly easier problem than packing
  into fixed bins.

> **Key idea.** Ranked by realised savings, in order:
> **(1) fix over-requested pods** (Autopilot's 46%→23%),
> **(2) let the bin size vary** (Karpenter instance flexibility),
> **(3) pack better** (`MostAllocated`, FFD-style),
> **(4) defragment** (descheduler/consolidation).
> The algorithm everyone wants to talk about is third.

---

## 11. Scheduling approximations, and your CI pipeline

### 11.1 Makespan on identical machines

`n` jobs with processing times `p_j`, `m` identical machines, minimise the
completion time of the last job. NP-hard even for `m = 2` (it is
Partition again).

**Graham's list scheduling** (1966): take jobs in any order, assign each
to the currently least-loaded machine.

Let `j*` be the job that finishes last, starting at time `s`. Every
machine was busy throughout `[0, s]` — otherwise `j*` would have gone
there — so:

```
  s  ≤  ( Σ_j p_j  −  p_{j*} ) / m

  ALG = s + p_{j*}
      ≤ (Σ p_j)/m  +  p_{j*}·(1 − 1/m)
      ≤ OPT        +  OPT·(1 − 1/m)
      = (2 − 1/m) · OPT
```

**Read it as:** the average load is a lower bound on OPT, and so is the
single longest job; list scheduling pays at most one of each.

- `Σ p_j / m` — the average machine load, `≤ OPT` always
- `p_{j*} ≤ OPT` — no schedule can finish faster than its longest job

**LPT** (Longest Processing Time first) sorts descending and then runs the
same loop. Graham (1969) proved:

```
  LPT ≤ ( 4/3 − 1/(3m) ) · OPT     and this is tight
```

**Read it as:** sorting longest-first cuts the worst case from about 2×
to about 1.33×, and the improvement gets *better* with fewer machines.

- `m` — the number of machines (CI shards, executors, worker pods)

### 11.2 Worked example: 7 test files, 3 CI shards

Durations in minutes: `5, 5, 4, 4, 3, 3, 3`. Total 27, so the lower bound
is `max(27/3, 5) = 9`.

```
  ARRIVAL ORDER (3,3,3,4,4,5,5) — list scheduling
    3→A(3)  3→B(3)  3→C(3)
    4→A(7)  4→B(7)  5→C(8)  5→A(12)
    ┌──────────────────────────────────┐
    │ A ███████████████████████  12 ✗  │
    │ B ██████████████            7    │
    │ C ████████████████          8    │
    └──────────────────────────────────┘
    makespan 12    (bound 2 − 1/3 = 1.67 → ≤ 15)

  SORTED DESCENDING (5,5,4,4,3,3,3) — LPT
    5→A(5)  5→B(5)  4→C(4)  4→C(8)
    3→A(8)  3→B(8)  3→A(11)
    ┌──────────────────────────────────┐
    │ A ████████████████████    11     │
    │ B ██████████████          8      │
    │ C ██████████████          8      │
    └──────────────────────────────────┘
    makespan 11    (bound 4/3 − 1/9 = 11/9 = 1.222)

  OPTIMAL
    A: 5+4 = 9    B: 5+4 = 9    C: 3+3+3 = 9
    ┌──────────────────────────────────┐
    │ A ████████████████  9            │
    │ B ████████████████  9            │
    │ C ████████████████  9            │
    └──────────────────────────────────┘
```

This instance is **exactly tight** for LPT: `11 / 9 = 4/3 − 1/(3·3)`. Tiny
tight instances like this are the best unit tests you will ever write for
a scheduler, because they fail loudly the moment someone "optimises" the
tie-breaking.

One sort took your pipeline from 12 minutes to 11. And note what the
optimal schedule needed: pairing a 5 with a 4, which no greedy rule finds
because it requires looking ahead.

> **Java dev note.** This is literally your test sharding. Maven Surefire
> and Gradle both split by *file count* or alphabetically by default,
> which is list scheduling in the worst possible order — one slow
> integration-test class lands on a shard with four other slow ones and
> that shard becomes your pipeline's critical path. The fix is three
> lines: persist per-class durations from the last green build (Surefire
> already writes them into `target/surefire-reports/*.xml`, Gradle into
> its XML results), sort descending, assign each class to the shard with
> the smallest running total. You have just implemented LPT and bought a
> `4/3 − 1/(3m)` guarantee. Teams routinely take 30–40% off wall-clock CI
> time this way, because real duration distributions are far more skewed
> than the example above. See
> [CI/CD Pipeline Design](../../Platform-Engineering-and-SRE/Part-2-IaC-and-Delivery/09-CI-CD-Pipeline-Design.md).

### 11.3 The rest of the scheduling ladder

| Model | Best ratio | Note |
|---|---|---|
| Identical, `m` input | PTAS | Hochbaum–Shmoys 1987 |
| Identical, `m` fixed | FPTAS | numbers matter |
| **Unrelated** `p_ij` | **2** | LST 1990, §6.6 |
| Unrelated, hardness | no 3/2 | same paper |
| Precedence constraints | `2 − 1/m` | list sched. still works |
| Online, no lookahead | 1.9201 | competitive; see doc 12 |

Two things to carry away. First, identical machines have a PTAS but not
an FPTAS, because the problem is strongly NP-hard (§8.5) — the numbers in
a scheduling instance are durations, and rounding them does not shrink the
combinatorics. Second, **`2` for unrelated machines has stood since 1990**,
so if your cluster is genuinely heterogeneous, stop looking for the
optimal placement algorithm and start looking at whether you can make the
machines less unrelated.

---

## 12. Guarantee or heuristic? The actual decision

### 12.1 The uncomfortable empirical fact

Guaranteed algorithms frequently **lose** to unguaranteed ones on real
data. This is not a scandal; it is what "worst case" means.

| Problem | Guaranteed | Typical heuristic |
|---|---|---|
| Metric TSP | Christofides 3/2 | LKH: ~1–2% off OPT |
| Bin packing | FFD ≤ 1.22·OPT+0.67 | BFD: ~1–2% off OPT |
| Vertex cover | matching 2× | degree greedy: ~1.05× |
| Max cut | GW 0.878 | tabu/SDP+local: ~0.99 |

Christofides is roughly 10% above optimal on typical TSPLIB instances
while Lin–Kernighan–Helsgaun, which promises nothing, lands within about
1%. If you only ever measure the average, the guarantee looks like dead
weight.

### 12.2 What the guarantee is actually for

```
  ┌────────────────────────────────────────────────┐
  │ A GUARANTEE BUYS YOU FOUR THINGS               │
  ├────────────────────────────────────────────────┤
  │ 1. A BOUNDED BLAST RADIUS. Your capacity model │
  │    can size for ρ·LB. A heuristic's tail is    │
  │    unknown, so you size for "hope".            │
  │ 2. A TESTABLE INVARIANT. assert ALG ≤ ρ·LB is  │
  │    a property test that catches regressions a  │
  │    golden-file test never will.                │
  │ 3. AN ARGUMENT THAT ENDS. "Provably ≤ 2×" beats│
  │    "it looked fine in staging" in every design │
  │    review, permanently.                        │
  │ 4. SAFETY UNDER INPUT DRIFT. Heuristics are    │
  │    tuned on the distribution you had. The      │
  │    guarantee survives the migration that       │
  │    changes it.                                 │
  └────────────────────────────────────────────────┘
```

Point 4 is the one that bites in practice. Your packing heuristic was
tuned when every pod requested 500m–2000m; then a team ships a 3800m
inference sidecar and the distribution the heuristic was fitted to no
longer exists. The 2-approximation does not care.

### 12.3 The hybrid that actually ships

```
   ┌─────────────────────────────────────────────┐
   │ 1. Compute a LOWER BOUND  (LB)              │
   │    ceil(Σ requests / allocatable), the LP,  │
   │    the dual, a maximal matching — cheap.    │
   ├─────────────────────────────────────────────┤
   │ 2. Run the GUARANTEED algorithm → baseline, │
   │    plus the theorem ALG ≤ ρ·LB.             │
   ├─────────────────────────────────────────────┤
   │ 3. Run the HEURISTIC / local search from    │
   │    that baseline. Keep it only if better.   │
   │    You can never do worse than step 2.      │
   ├─────────────────────────────────────────────┤
   │ 4. STOP when (best − LB)/LB < target_gap,   │
   │    or the time budget expires.              │
   ├─────────────────────────────────────────────┤
   │ 5. EMIT best, LB and the gap as metrics.    │
   └─────────────────────────────────────────────┘
```

This is not an invention; it is exactly what a MIP solver does. The
`MIPGap` parameter you set on Gurobi or CBC, or `RELATIVE_MIP_GAP` in
OR-Tools, is step 4 — the solver stops when the incumbent and the dual
bound are within tolerance. Setting `MIPGap = 0.01` means "prove me
within 1% and stop", and it is very often 100× faster than proving
optimality. Steal the pattern even when you are not using a solver.

### 12.4 Choosing by instance size

| Scale | Approach | Budget |
|---|---|---|
| `n ≤ 30` | exact DP / brute force | ms |
| `n ≤ a few 1,000` | CP-SAT or MIP with a gap | s–min |
| `n ≤ 10^5` | approximation + local search | ms–s |
| `n > 10^6` | greedy, streaming, online | µs–ms |
| any, hard SLA | greedy + bound, always | µs |

The middle row is where most engineers under-reach. CP-SAT (OR-Tools
v9.15) will solve a 1,000-item bin-packing instance to proven optimality
in seconds on a laptop, and a several-thousand-item one to a 1% gap. If
your re-pack loop runs every 15 minutes, that is well inside budget and
you get the *actual* optimum plus a proof. Do not write a heuristic for a
problem a solver closes in three seconds.

### 12.5 When a heuristic is the correct professional choice

- **The objective is a priority list**, not a number (Cruise Control's
  goal stack). No ratio exists to guarantee.
- **The constraints are soft and negotiable**, so "optimal" is undefined.
- **The instance is adversarially small**, where the additive term
  dominates and you should just solve it exactly.
- **The real bottleneck is elsewhere** — see §10.7: fixing requests beat
  fixing the packer by an order of magnitude.

State the choice explicitly in the design doc: "we use a heuristic with
no guarantee; the blast radius is bounded operationally by X". That
sentence is what separates a decision from an accident.

---

## 13. Failure modes and debugging recipes

### 13.1 The five ways this goes wrong

| Failure | Symptom |
|---|---|
| Asymptotic ratio at small `n` | 33% over on a 3-node cluster |
| Ratio quoted vs an unknown OPT | "we're within 20%" — of what? |
| 1-D reasoning, `d`-D problem | stranded RAM, empty CPU |
| Wrong objective | packed to 99%, then throttled |
| Guarantee used for sizing | provisioned for `ρ·LB`, wasted |

The fourth is the most expensive in practice. Minimising node count and
maximising availability are different objectives, and the packing
literature optimises only the first. A cluster packed to the theoretical
minimum has **zero** headroom for a burst, a node failure, or a rolling
update — the update alone needs `maxSurge` worth of free capacity that
your optimal packing does not have. Pack to a *target utilisation* (the
shaped scoring curve of §10.4), never to the minimum.

### 13.2 Recipe 1 — compute the lower bound and stop arguing

The single most useful five minutes you can spend on a packing complaint.

```
  # sum of all CPU requests across running pods, in millicores
  kubectl get pods -A -o json \
    | jq '[ .items[]
            | select(.status.phase=="Running")
            | .spec.containers[].resources.requests.cpu // "0"
            | if endswith("m") then rtrimstr("m")|tonumber
              else tonumber*1000 end ] | add'

  # total allocatable CPU across nodes, in millicores
  kubectl get nodes -o json \
    | jq '[ .items[].status.allocatable.cpu
            | if endswith("m") then rtrimstr("m")|tonumber
              else tonumber*1000 end ] | add'
```

Then:

```
  LB_cpu = ceil( Σ cpu_requests / allocatable_cpu_per_node )
  LB_mem = ceil( Σ mem_requests / allocatable_mem_per_node )
  LB_big = number of pods with any request > 50% of a node
  LB     = max( LB_cpu, LB_mem, LB_big )

  gap = current_node_count / LB
```

**Read it as:** you cannot use fewer nodes than the total demand in any
single dimension requires, and pods needing more than half a node each
need their own. The largest of these bounds is the floor.

Interpreting the gap is the whole point:

```
  gap ≈ 1.0–1.2  → packing is near-optimal. The problem
                   is REQUESTS, not placement. Go read
                   §10.7 and fix requests. (Most common.)
  gap ≈ 1.2–1.5  → real packing headroom. Enable
                   MostAllocated / consolidation.
  gap > 2.0      → something structural: anti-affinity,
                   topology spread, taints, DaemonSets,
                   or a stranded second dimension. The
                   packer is not your problem.
```

### 13.3 Recipe 2 — the property test that catches regressions

```java
// jqwik: assert the THEOREM, not a golden file.
@Property(tries = 5_000)
void ffdRespectsItsBound(
        @ForAll @Size(min = 1, max = 200)
        List<@IntRange(min = 1, max = 4000) Integer> requests) {

    final int cap = 4000;                       // allocatable
    int used = firstFitDecreasing(requests, cap);

    // Lower bound: volume, plus "big items need own bin".
    long sum   = requests.stream()
                         .mapToLong(Integer::longValue).sum();
    long lbVol = (sum + cap - 1) / cap;
    long lbBig = requests.stream().filter(r -> 2 * r > cap).count();
    long lb    = Math.max(Math.max(lbVol, lbBig), 1);

    // Dosa & Sgall 2013, tight: FFD <= 11/9 OPT + 6/9,
    // and OPT >= lb, so this must hold for every input.
    int allowed = (int) Math.floor(11.0 * lb / 9.0 + 6.0 / 9.0);
    assertThat(used).isLessThanOrEqualTo(allowed);

    // Feasibility is separate and must also hold.
    assertThat(totalAssigned(requests)).isEqualTo(requests.size());
}
```

> **Java dev note.** Note what this test does *not* do: it never computes
> the optimum, so it runs in microseconds and scales to thousands of
> random instances per build. The lower bound is doing all the work.
> This is the single highest-value testing pattern in this document, and
> it generalises: for any approximation you ship, the pair
> *(cheap lower bound, proved ratio)* gives you an oracle-free property
> test. Add a shrinking-friendly generator and jqwik will hand you the
> minimal failing instance, which is usually a two-item counterexample
> that makes the bug obvious.

### 13.4 Recipe 3 — FFD in Java, with the certificate

```java
/** First-Fit-Decreasing. Returns bin index per item. */
static int[] ffd(int[] sizes, int capacity) {
    Integer[] idx = IntStream.range(0, sizes.length)
                             .boxed().toArray(Integer[]::new);
    Arrays.sort(idx, (a, b) -> sizes[b] - sizes[a]);   // descending

    int[] remaining = new int[sizes.length];  // free space per bin
    int[] assign    = new int[sizes.length];
    int bins = 0;

    for (int i : idx) {
        int placed = -1;
        for (int b = 0; b < bins; b++) {          // FIRST fit
            if (remaining[b] >= sizes[i]) { placed = b; break; }
        }
        if (placed < 0) {
            placed = bins++; remaining[placed] = capacity;
        }
        remaining[placed] -= sizes[i];
        assign[i] = placed;
    }
    return assign;
}
```

The inner scan makes this `O(n²)` worst case. For `n` in the thousands
that is fine (a few milliseconds); if it is not, replace the scan with a
segment tree over `remaining[]` keyed by max free space, giving
`O(n log n)`. **Best**-Fit-Decreasing is the same loop with a `TreeMap<
Integer, Deque<Integer>>` from free-space to bin ids and a `ceilingEntry`
lookup — same `11/9` bound, usually a hair better in practice, and
`O(n log n)` for free.

Always log the pair, never just the answer:

```
  bins_used=41 lower_bound=37 gap=1.108 bound_allows=46
```

That line tells an on-call engineer everything: the packer is 11% off a
provable floor, and the theorem permitted up to 46, so nothing is broken.

---

## 14. Why not the alternatives

| Alternative | When it wins | Why it usually loses |
|---|---|---|
| Exact MIP / CP-SAT | `n ≲ few thousand`, minutes available | Runtime has no ceiling; one bad instance hangs the reconcile loop. Always pair with a time limit **and** a gap. |
| Pure heuristic | Objective is a priority list; instance is tiny | No bound means no capacity model and no regression test that can fail meaningfully. |
| Metaheuristics (SA, GA, tabu) | Messy multi-objective problems where nothing else applies | Hyperparameters become a second system to operate; almost always beaten by local search from a guaranteed start (§12.3). |
| ML-learned policy | Huge instance volume, stable distribution, tolerance for occasional bad outputs (LAVA, Autopilot) | Needs a training pipeline, drifts silently, and still needs the classical lower bound to know it is working. |
| Just add nodes | The gap is under ~15% and engineering time is scarce | Perfectly rational at small scale; stops being rational once the bill is a headcount. |

The honest summary: **classical approximation is the floor you build on,
not the ceiling you aim for.** LAVA is machine learning on top of a
packing heuristic, and it is still measured against a classical stranded-
resource baseline.

---

## 15. Summary: what you should now be able to explain

- [ ] Why NP-hardness is a *conditional, worst-case, exact-optimality*
      statement, and that all three words are escape hatches.
- [ ] `ALG ≤ ρ·OPT` for minimisation, `ALG ≥ ρ·OPT` for maximisation, and
      why you must check which side of 1 a paper's `ρ` sits on.
- [ ] The difference between **absolute** `ρ·OPT` and **asymptotic**
      `ρ·OPT + c`, and why FFD's "22%" is 33% on a three-node cluster.
- [ ] Greedy set cover, and the four-step derivation of `k·H(n)` via
      pricing elements at `k/(n−j+1)`.
- [ ] That `(1−o(1))·ln n` is NP-hard (Dinur–Steurer 2014), so the
      four-line greedy is *optimal* — permission to stop tuning.
- [ ] Why "add both endpoints" is a 2-approximation for vertex cover and
      "take the highest degree" is only `Θ(log n)`.
- [ ] Local search as a proof technique: sum the local-optimality
      inequalities; max cut `≥ |E|/2` in three lines.
- [ ] LP relaxation → round at `1/2` → `2·LP ≤ 2·OPT`; that the LP value
      is *also* your lower bound; and that the integrality gap caps the
      whole technique for a given formulation.
- [ ] Why two different optimal LP solutions on a 4-vertex graph round to
      2 vertices and to 4.
- [ ] Primal-dual as "the LP argument without the solver", and the dual
      value as a per-instance certificate you put on a dashboard.
- [ ] PTAS vs FPTAS, why `n^(1/ε)` is a lie at `ε = 0.1`, and the knapsack
      FPTAS with `K = ε·P_max/n` and its `OPT − n·K` error accounting.
- [ ] Why strong NP-hardness rules out an FPTAS, and hence why bin packing
      has only an *asymptotic* PTAS.
- [ ] Bin packing = Kubernetes scheduling, why the default scheduler
      **spreads** (`LeastAllocated`), and the YAML that makes it pack.
- [ ] Why vector (CPU+memory) packing is genuinely harder, what stranded
      resource is, and why matching node aspect ratio to workload fixes it.
- [ ] LPT for CI test sharding, its `4/3 − 1/(3m)` bound, and the tight
      7-job instance.
- [ ] The hybrid: lower bound → guaranteed baseline → local search → stop
      on gap → emit the gap as a metric.
- [ ] The `kubectl`/`jq` lower-bound recipe and how to read the gap.

### The one-paragraph version, for a design doc

> This problem is NP-hard, so we do not compute the optimum. We compute a
> lower bound `LB` (total demand divided by node capacity, plus the
> large-item bound), run First-Fit-Decreasing, which is provably within
> `11/9·OPT + 6/9`, then improve it with local search under a 200 ms
> budget. We export `bins_used`, `lower_bound` and their ratio as metrics
> and alert when the ratio exceeds 1.3 for an hour. On current traffic the
> ratio is 1.08, so at most 8% of node spend is attributable to placement;
> the remaining waste is over-requested pods, tracked separately.

### Where to go next

[Online Algorithms and Cache Replacement](12-Online-Algorithms-and-Cache-Replacement.md)
keeps the "prove a ratio" discipline but removes the ability to see the
whole input — competitive analysis, and why LRU is `k`-competitive and
what beats it. Approximation and competitive ratios are the same idea
measured against different baselines, and §10.6's split between an online
admission decision and an offline re-pack is precisely the seam between
the two documents.

Adjacent reading:
[Scheduling, Resources and Autoscaling](../../Platform-Engineering-and-SRE/Part-1-Kubernetes-Depth/03-Scheduling-Resources-and-Autoscaling.md)
for the scheduler mechanics this doc treats as a bin packer;
[Convex Optimization, Lagrangian and KKT](../../Mathematics-and-Statistics/Part-2-Calculus-and-Optimization/12-Convex-Optimization-Lagrangian-KKT.md)
for the duality that §7 uses without deriving;
[Discrete Math for Engineers](../../Mathematics-and-Statistics/Part-6-Applied/31-Discrete-Math-for-Engineers.md)
for the harmonic-number and pigeonhole machinery;
[Practice: Lab and Drills](../Part-5-Structures-and-Practice/26-Practice-Lab-and-Drills.md)
to build FFD, the property test and the primal-dual cover in Java with
JMH numbers. The suite map is the
[learning path](../00-README-and-Learning-Path.md).

---

## 16. Sources

**Foundational.** Karp, *Reducibility among combinatorial problems*,
1972 (Partition, vertex cover, set cover among the 21). Johnson,
*Approximation algorithms for combinatorial problems*, JCSS 9(3), 1974
(greedy set cover, FirstFit). Chvátal, *A greedy heuristic for the
weighted set-covering problem*, Math. of OR 4(3), 1979. Graham,
*Bounds for certain multiprocessing anomalies*, Bell System Tech. J. 45,
1966 (list scheduling `2 − 1/m`) and *Bounds on multiprocessing timing
anomalies*, SIAM J. Appl. Math. 17(2), 1969 (LPT `4/3 − 1/3m`).
Nemhauser and Trotter, *Vertex packings: structural properties and
algorithms*, Math. Programming 8, 1975 (half-integrality). Bar-Yehuda and
Even, *A linear-time approximation algorithm for the weighted vertex
cover problem*, J. Algorithms 2(2), 1981 (primal-dual). Ibarra and Kim,
JACM 22(4), 1975, and Lawler, Math. of OR 4(4), 1979 (knapsack FPTAS).
de la Vega and Lueker, *Bin packing can be solved within 1+ε in linear
time*, Combinatorica 1(4), 1981. Karmarkar and Karp, FOCS 1982
(`OPT + O(log² OPT)` bins). Lenstra, Shmoys and Tardos, *Approximation
algorithms for scheduling unrelated parallel machines*, Math. Programming
46, 1990. Hochbaum and Shmoys, *Using dual approximation algorithms for
scheduling problems*, JACM 34(1), 1987.

**Hardness.** Arora, Lund, Motwani, Sudan, Szegedy, *Proof verification
and the hardness of approximation problems*, JACM 45(3), 1998 (PCP).
Feige, *A threshold of ln n for approximating set cover*, JACM 45(4),
1998. Håstad, *Some optimal inapproximability results*, JACM 48(4), 2001
(Max 3-SAT 7/8). Dinur and Safra, *On the hardness of approximating
minimum vertex cover*, Annals of Math. 162(1), 2005 (1.3606).
Khot and Regev, *Vertex cover might be hard to approximate to within
2 − ε*, JCSS 74(3), 2008. Khot, Kindler, Mossel, O'Donnell, SIAM J.
Comput. 37(1), 2007 (max cut optimality under UGC). Dinur and Steurer,
*Analytical approach to parallel repetition*, STOC 2014 (set cover
`(1−o(1))·ln n` becomes NP-hard). Khot, Minzer, Safra, *On independent
sets, 2-to-2 games and Grassmann graphs*, STOC 2017 / Annals of Math.
188(1), 2018 (vertex cover `√2`). Woeginger, *There is no asymptotic PTAS
for two-dimensional vector packing*, IPL 64(6), 1997.

**Modern (verified August/September 2026).** Dósa and Sgall, *First Fit
bin packing: a tight analysis*, STACS 2013, LIPIcs 20, 538–549 (absolute
1.7) and *Tight absolute bound for First Fit Decreasing bin-packing*,
Theoretical Computer Science 510, 2013 (`11/9 OPT + 6/9`). Balogh,
Békési, Dósa, Epstein, Levin, ESA 2018 and follow-ups (online bin packing:
1.578 algorithm, 1.54278 lower bound). Hoberg and Rothvoss, SODA 2017
(`OPT + O(log OPT)`). Bansal, Eliáš, Khan, *Improved approximation for
vector bin packing*, SODA 2016, and *…via iterative randomized rounding*,
arXiv:2205.12828, 2022 (`ln d + 0.807`). Arya, Garg, Khandekar, Meyerson,
Munagala, Pandit, SIAM J. Comput. 33(3), 2004 (`k`-median local search).
Goemans and Williamson, JACM 42(6), 1995 (max cut SDP) and SIAM J.
Comput. 24(2), 1995 (primal-dual framework). Karlin, Klein, Oveis Gharan,
STOC 2021 / Operations Research 71(4), 2023 (metric TSP `3/2 − 10^−36`).
Mao, *(1−ε)-approximation of knapsack in nearly quadratic time*, STOC
2024 / SIAM J. Comput. 2025, and Chen, Lyu, Jin, STOC 2024
(`Õ(n + 1/ε²)`, matching the (min,+)-convolution conditional lower bound).

**Systems and deployments (verified August/September 2026).**
Verma, Pedrosa, Korupolu, Oppenheimer, Tune, Wilkes, *Large-scale cluster
management at Google with Borg*, EuroSys 2015. Rzadca et al.,
*Autopilot: workload autoscaling at Google*, EuroSys 2020 (slack 46% →
23%). Ling, Worah, McKinley et al., *LAVA: lifetime-aware VM allocation
with learned distributions*, arXiv:2412.09840, December 2024, revised
June 2025 (stranded compute −3%, memory −2%, empty hosts +2.3 to +9.2 pp).
Kubernetes **v1.37.0** (26 August 2026); `kubescheduler.config.k8s.io/v1`
`NodeResourcesFit` with `LeastAllocated` (default), `MostAllocated`,
`RequestedToCapacityRatio` — see the Kubernetes *Resource Bin Packing*
docs. Kubernetes SIG descheduler **v0.36.0** (20 May 2026). Karpenter
**v1.14.1 LTS** (21 August 2026, supported to July 2027). LinkedIn Cruise
Control **2.5.146** (5 November 2025). Google OR-Tools **v9.15**
(12 January 2026). HiGHS **v1.15.1** (2 July 2026). JGraphT
`org.jgrapht.alg.vertexcover` (`GreedyVCImpl`, `ClarksonTwoApproxVCImpl`,
`BarYehudaEvenTwoApproxVCImpl`, `RecursiveExactVCImpl`).

**Textbooks.** Vazirani, *Approximation Algorithms*, Springer 2001 — the
shortest path into the LP/primal-dual material in §6 and §7. Williamson
and Shmoys, *The Design of Approximation Algorithms*, CUP 2011 — free PDF
from the authors, and the better reference for the modern framing.
