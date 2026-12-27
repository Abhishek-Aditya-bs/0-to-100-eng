# Spectral Methods and PageRank

> **Where this sits.** Twenty-first document in **Advanced-Algorithms**, in
> **Part 4 (Strings and Graphs)**.
> [19 — Advanced Graph Algorithms](19-Advanced-Graph-Algorithms.md) treated a
> graph as a *combinatorial* object: you walk it, you cut it, you match it, and
> every answer is a certificate you can hand to a colleague — this path, this
> cut, this cycle. That worldview has a blind spot exactly where the interesting
> product questions live. "Which of these forty thousand accounts matters?" is
> not a path query. "Is this service mesh one system or two systems pretending?"
> is not a cut query — a cut always exists; you want to know whether it is
> *cheap*. "What else is like this pin?" has no shortest path in it at all.
>
> **This doc owns:** the graph rewritten as a **matrix** — adjacency, degree,
> the three Laplacians, the random-walk transition matrix — and what their
> **eigenvalues** buy you: component counts, the **Fiedler value** and algebraic
> connectivity, conductance and **Cheeger's inequality**, mixing time, expansion.
> Then **PageRank**, derived twice (as a damped flow of importance and as the
> stationary distribution of a Markov chain), with **power iteration**, its
> convergence rate, and the damping factor read correctly as a deadline knob.
> Then **personalised PageRank** and **random walk with restart** as the same
> equation under three names, with the **local push** algorithm that made them
> shippable; **HITS** and hubs/authorities as the SVD of the adjacency matrix,
> plus **SALSA**; **spectral clustering** end to end as a seven-step recipe you
> can run; **DeepWalk** and **node2vec** as the bridge to machine learning, and
> the result that they are secretly factorising a Laplacian; **graph neural
> networks** in one honest section with a pointer onward; and how all of this is
> actually computed on graphs with billions of edges.
>
> Hard prerequisites:
> [Math 19 — Markov Chains](../../Mathematics-and-Statistics/Part-3-Probability/19-Markov-Chains-and-Stochastic-Processes.md)
> for stationarity, irreducibility and mixing, and
> [Math 04 — Decompositions](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/04-Decompositions-LU-QR-Cholesky-Eigen.md)
> for what an eigenvector *is*. Useful neighbours:
> [Math 05 — SVD and PCA](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/05-SVD-and-PCA.md)
> (section 8 here is literally an SVD) and
> [12 — Vector Search Foundations](../Part-3-Search-and-Indexing/12-Vector-Search-Foundations.md)
> (section 9 turns vectors into a graph and back).
>
> **Punchline:** every algorithm in this document is one line of linear algebra —
> `x ← M·x`, repeated — and the entire art is choosing `M` so that the fixed
> point is the answer to a business question.

> **Symbol clashes, flagged once so they never bite you.** `λ` (lambda) is an
> **eigenvalue** throughout; it is never an arrival rate here. `α` (alpha) is the
> **restart/teleport probability** in sections 6–7 and equals `1 − d`, where `d`
> is the **damping factor** of sections 5–6 — the PageRank literature and the
> random-walk-with-restart literature genuinely use both conventions, so this doc
> states which one is in force at the top of each section. `π` (pi) is a
> **stationary distribution**. `φ` (phi) is **conductance**. `σ` (sigma) is a
> **singular value** in section 8 only.

---

## 1. The felt problem: four questions traversal cannot answer

None of these are puzzles. All four land on backend teams, and all four are
eigenvector problems wearing a product costume.

```
  ┌───────────────────────────────────────────────────────┐
  │ 1. The centrality that ranked the bots first          │
  │    Fraud team ranks accounts by number of inbound      │
  │    transfers. Top 50 are all mules in one ring that    │
  │    inflate each other. Degree is trivially forgeable.  │
  │    You need "important *according to important*        │
  │    neighbours".                       → §5 PageRank    │
  ├───────────────────────────────────────────────────────┤
  │ 2. The mesh that was two systems                      │
  │    240 services, one call graph. A single low-traffic  │
  │    auth sidecar joins two dense halves. Nothing is     │
  │    disconnected, so no component algorithm fires; the  │
  │    graph is *nearly* disconnected and no traversal     │
  │    has a word for "nearly".      → §4 Fiedler value    │
  ├───────────────────────────────────────────────────────┤
  │ 3. "More like this", with no features                 │
  │    New item, no text, no image embedding, 14 clicks.   │
  │    Content models have nothing to chew on. The only    │
  │    signal is who touched it and what else they         │
  │    touched.                    → §7 personalised PR    │
  ├───────────────────────────────────────────────────────┤
  │ 4. The nightly job that wobbles                       │
  │    PageRank over 900M edges. Runs 6 h 40 m. The top-20 │
  │    list changes between runs with no data change, and  │
  │    the sum of all scores drifts to 0.51.               │
  │              → §5.8 dangling nodes, §13 debugging      │
  └───────────────────────────────────────────────────────┘
```

> **Key idea.** Doc 19's algorithms answer questions about **individual paths**.
> This document's algorithms answer questions about the **aggregate behaviour of
> all paths at once** — and a matrix power is exactly "all walks of length `k`,
> summed". That is not a metaphor. `(A^k)[i][j]` literally counts the walks of
> length `k` from `i` to `j`, which is why matrix algebra is the natural language
> for these questions and depth-first search is not.

**The one sentence that motivates the whole doc.** If you want a quantity that
depends on *global* graph structure — importance, near-separability, similarity
through many hops — you cannot compute it locally, and the cheapest global
summary a graph has is its **spectrum**: the eigenvalues of a matrix built from
its edges.

---

## 2. The idea in one picture: the graph becomes a matrix

```
   ONE GRAPH, FOUR MATRICES, FOUR QUESTIONS
   ═══════════════════════════════════════════════════════

           1───2                A = who touches whom
           │ \ │                D = diag(degree)
           3───4                L = D − A
                                P = D⁻¹A   (row-stochastic)
        ┌────────────────────────────────────────────┐
        │                                            │
        ▼                                            ▼
   ┌──────────┐                              ┌──────────────┐
   │ LAPLACIAN│  eigen-decompose             │  TRANSITION  │
   │    L     │  smallest eigenvalues        │      P       │
   └────┬─────┘                              └──────┬───────┘
        │                                           │
        │ λ₁ = 0 always                             │ λ₁ = 1 always
        │ #{λ = 0} = #components                    │ π P = π
        │ λ₂ = "how hard to split"                  │ |λ₂| = mixing
        │ eigvec(λ₂) = where to split               │ π = PageRank
        ▼                                           ▼
   connectivity, clustering,                importance, similarity,
   expansion, embeddings                    recommendation
        │                                           │
        └───────────────┬───────────────────────────┘
                        ▼
             SAME MATRIX, DIFFERENT END
        L_rw = I − P.  Every eigenvalue statement
        about one is an eigenvalue statement about
        the other:  λ(L_rw) = 1 − λ(P).
```

**The whole document in one sentence:** the *small* end of the Laplacian
spectrum tells you how the graph comes apart, and the *large* end of the
transition-matrix spectrum tells you where a walker ends up. These are the same
information viewed from opposite ends, because `L_rw = I − P`.

> **Java dev note.** You have met this duality before without the vocabulary. A
> service dependency graph's *connected components* are what your incident
> tooling shows you; its *near*-components are what actually determine blast
> radius. Doc 19 gave you `Tarjan` for the first. This doc gives you a
> continuous, sortable number for the second — and a continuous number is what
> you can put on a dashboard, alert on, and trend over a quarter.

---

## 3. The four matrices, and what each one is for

Fix an undirected graph `G = (V, E)` with `n = |V|` nodes and `m = |E|` edges.
Weights `w_ij ≥ 0`; unweighted means `w_ij ∈ {0, 1}`. Directed graphs get their
own treatment in section 5 — almost everything spectral is cleanest undirected,
and pretending otherwise is the source of half the bugs in section 13.

### 3.1 The definitions, on one card

```
   A   (n×n)   adjacency.  A[i][j] = w_ij, else 0.
   D   (n×n)   degree.     D[i][i] = Σ_j A[i][j] = d_i, else 0.

   L        =  D − A                    unnormalised Laplacian
   L_sym    =  I − D^(−1/2) A D^(−1/2)  symmetric normalised
   L_rw     =  I − D^(−1) A  =  I − P   random-walk normalised
   P        =  D^(−1) A                 transition matrix
```

**Read it as:** four matrices built from the same edge list. `L` measures raw
disagreement across edges; the two normalised versions divide that disagreement
by how busy each node is; `P` is the one-step random walk.

- `d_i` — the (weighted) degree of node `i`, the sum of its incident weights
- `I` — the `(n×n)` identity
- `D^(−1/2)` — elementwise `1/√d_i` on the diagonal; undefined for isolated
  nodes, which is why every implementation strips degree-0 nodes first

Shapes never change: `A`, `D`, `L`, `L_sym`, `L_rw`, `P` are all `(n×n)`, and
every vector you multiply them by is `(n,)` — a scalar score per node.

### 3.2 The identity that makes the Laplacian click

Everything about `L` follows from one algebraic fact. Derive it once and you
never have to memorise another Laplacian property.

```
  xᵀ L x  =  xᵀ D x − xᵀ A x

          =  Σ_i d_i·x_i²  −  Σ_i Σ_j A_ij·x_i·x_j

          =  ½ ( Σ_i d_i x_i²  −  2 Σ_i Σ_j A_ij x_i x_j
                                 +  Σ_j d_j x_j² )

  xᵀ L x  =  ½ Σ_i Σ_j  A_ij · (x_i − x_j)²
```

**Read it as:** if you put a number `x_i` on every node, the Laplacian quadratic
form is the total squared disagreement across all edges, weighted by edge weight.

- `x` — any vector in `ℝ^n`, one value per node; think "a signal on the graph"
- `xᵀ L x` — a single non-negative scalar: the "roughness" of that signal

Three consequences fall out immediately, and they are the load-bearing ones:

| Fact | Because |
|---|---|
| `L` is positive semidefinite | the form is a sum of squares, so `≥ 0` |
| `L · 1 = 0` | constant `x` has zero disagreement on every edge |
| `xᵀLx = 0` ⇔ `x` constant per component | each edge forces `x_i = x_j` |

> **Key idea.** The Laplacian is a **smoothness meter**. Minimising `xᵀLx`
> subject to a normalisation constraint asks: *give me the least-jagged possible
> non-trivial labelling of this graph.* Every use of `L` in this document — the
> Fiedler vector, spectral clustering, graph signal filtering inside a GCN — is
> that same optimisation with a different constraint bolted on.

### 3.3 Which Laplacian, and why the choice matters more than you think

The three Laplacians disagree whenever degrees are unequal — which is always, on
any real graph.

| Matrix | Eigen-range | Minimises | Use when |
|---|---|---|---|
| `L` | `[0, 2·d_max]` | RatioCut (balance by **count**) | degrees near-uniform |
| `L_sym` | `[0, 2]` | NCut (balance by **volume**) | default; power-law degrees |
| `L_rw` | `[0, 2]` | NCut | you want walk semantics |

`L_sym` and `L_rw` are similar matrices — `L_rw = D^(−1/2) L_sym D^(1/2)` — so
they share eigenvalues exactly, and their eigenvectors differ by a factor of
`D^(−1/2)`. That relationship is the single most useful thing to remember when a
library's output does not match your hand calculation: you are probably looking
at the other one's eigenvectors.

> **Practical rule.** On any graph with a heavy-tailed degree distribution — web,
> social, transaction, service-call, package-dependency, i.e. all of them — use a
> **normalised** Laplacian. The unnormalised `L` on a power-law graph reliably
> produces the degenerate answer: one cluster containing everything, plus `k−1`
> clusters containing exactly one high-degree node each. Von Luxburg's 2007
> tutorial ("A Tutorial on Spectral Clustering") makes this argument formally and
> is still the right first paper to read.

> **Java dev note.** `L`, `L_sym` and `L_rw` are the same data with three
> different normalisations, the way a `Comparator` on raw counts, on rates, and
> on z-scores are three different rankings of the same table. Nobody argues about
> which `Comparator` is "correct"; they argue about which one matches the
> decision. Same here. Pick the Laplacian that matches whether you care about
> *how many nodes* are on each side or *how much traffic* is.

---

## 4. What the spectrum tells you

Order the eigenvalues of `L` (or `L_sym`) ascending:

```
   0 = λ₁ ≤ λ₂ ≤ λ₃ ≤ … ≤ λ_n
```

**Read it as:** the Laplacian's eigenvalues are real, non-negative, and the
smallest is always exactly zero.

- `λ_k` — the `k`-th smallest eigenvalue; `λ₁ = 0` is guaranteed by `L·1 = 0`

### 4.1 Zero eigenvalues count connected components

**Theorem.** The multiplicity of eigenvalue 0 in `L` equals the number of
connected components of `G`, and the corresponding eigenspace is spanned by the
component indicator vectors.

**Proof, using only section 3.2.** If `Lx = 0` then `xᵀLx = 0`, so by the
identity every edge has `x_i = x_j`, so `x` is constant on each component.
Conversely any vector constant on each component gives zero disagreement on every
edge. So the null space is exactly the span of the `c` indicator vectors, and its
dimension is `c`. ∎

This is a genuinely useful sanity check that costs one eigenvalue computation:
**if `λ₂ > 0`, your graph is connected**. If `λ₂ = 0` to numerical precision, it
is not, and any downstream clustering, embedding or PageRank interpretation is
about to behave strangely.

### 4.2 The Fiedler value: connectivity as a continuous number

`λ₂` has a name — the **algebraic connectivity** or **Fiedler value**, after
Miroslav Fiedler's 1973 paper "Algebraic connectivity of graphs". Its eigenvector
is the **Fiedler vector**. It is the answer to "how *nearly* disconnected is this
graph", and its eigenvector is the answer to "*where* would it come apart".

The variational characterisation is where the meaning lives:

```
                          xᵀ L x
   λ₂  =    min      ─────────────────
          x ⊥ 1        xᵀ x
          x ≠ 0
```

**Read it as:** among all node labellings that are not constant (that is what
`x ⊥ 1` enforces) and have unit size, the smoothest possible one has roughness
`λ₂`, and `λ₂` is achieved by the Fiedler vector.

- `x ⊥ 1` — `x` sums to zero: some nodes positive, some negative
- the ratio `xᵀLx / xᵀx` — the **Rayleigh quotient**; see
  [Math 06 — Norms and Inner Products](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/06-Norms-Inner-Products-and-Projections.md)

Two classical bounds that give the number teeth (both Fiedler, for `G` not
complete):

```
   λ₂(L)  ≤  κ_vertex(G)  ≤  κ_edge(G)
```

**Read it as:** algebraic connectivity is a lower bound on how many nodes (and
therefore how many edges) you must delete to disconnect the graph.

- `κ_vertex` — minimum number of nodes whose removal disconnects `G`
- `κ_edge` — minimum number of edges whose removal disconnects `G`

So `λ₂ = 1.8` proves you need at least two node failures to partition the system.
Doc 19's articulation points give the same answer only for `κ_vertex = 1`; `λ₂`
grades the whole range, continuously, without enumerating anything.

### 4.3 Conductance, expansion, and Cheeger's inequality

Define, for a node subset `S`:

```
   vol(S)   =  Σ_{i ∈ S} d_i             (volume = total degree)
   cut(S)   =  Σ_{i ∈ S, j ∉ S} A_ij    (weight crossing out)

                      cut(S)
   φ(S)  =  ──────────────────────────
             min( vol(S), vol(V \ S) )

   h(G)  =  min over all S of φ(S)       (conductance of the graph)
```

**Read it as:** conductance is the fraction of a set's edge endpoints that leave
the set; a low-conductance set is a community — richly connected inside, barely
connected outside. `h(G)` is the best such set anywhere in the graph.

- `vol(S)` — the "size" of `S` measured in edge endpoints, not node count
- `V \ S` — the complement of `S`
- `h(G)` — also called the **Cheeger constant** or expansion

Finding `h(G)` exactly is NP-hard. **Cheeger's inequality** says the second
eigenvalue of the *normalised* Laplacian brackets it from both sides:

```
     λ₂(L_sym)
   ─────────────   ≤   h(G)   ≤   √( 2 · λ₂(L_sym) )
         2
```

**Read it as:** the spectral gap and the true best cut are within a square root
of each other — so a number you can compute in `O(m)` per iteration tells you,
within a quadratic factor, the answer to an NP-hard question.

> **Key idea.** Cheeger is the theoretical licence for every spectral method in
> this document. It converts "eigenvector of a matrix" into "provably decent
> graph cut", and the constructive half of the proof is an actual algorithm: sort
> the nodes by the eigenvector, try all `n−1` prefix cuts, keep the best. That is
> the **sweep cut**, and it is section 9's step 6 and section 7's step 4.

### 4.4 Worked micro-example: the barbell, entirely by hand

Six nodes. Two triangles, joined by a single edge. Small enough to check every
number; structured enough that every theorem above fires.

```
   THE BARBELL

     1───2           4───5
      \ /│            │\ /
       3─┼────────────┼─6
         (edge 3—4 is the bridge)

   Edges: 1-2, 1-3, 2-3, 3-4, 4-5, 4-6, 5-6      (m = 7)
   Degrees: d = [2, 2, 3, 3, 2, 2]               (Σ d = 14)
```

```
   L = D − A     (rows/cols in node order 1…6)

        1    2    3    4    5    6
   1 [  2   −1   −1    0    0    0 ]
   2 [ −1    2   −1    0    0    0 ]
   3 [ −1   −1    3   −1    0    0 ]
   4 [  0    0   −1    3   −1   −1 ]
   5 [  0    0    0   −1    2   −1 ]
   6 [  0    0    0   −1   −1    2 ]
```

Every row sums to zero — that is `L·1 = 0`, visible without computing anything.

```
   EIGENVALUES

   L      : 0,  0.4384,  3,  3,  3,  4.5616
   L_sym  : 0,  0.2047,  1.1667,  1.5,  1.5,  1.6287

   FIEDLER VECTOR of L  (the λ₂ = 0.4384 eigenvector)

   node :    1        2        3        4       5       6
   x_i  : −0.4647  −0.4647  −0.2610  0.2610  0.4647  0.4647
```

Read that vector as an instruction. It is negative on `{1,2,3}` and positive on
`{4,5,6}`; the bridge endpoints 3 and 4 sit closest to zero because they are the
least committed. Sign gives the partition; magnitude gives the confidence. The
"which side is positive" question has no answer — an eigenvector is only defined
up to sign, and section 13 lists the bugs that causes.

**Now the sweep.** Sort nodes by the Fiedler vector (using `L_rw`'s version,
i.e. divide by `√d_i` if you started from `L_sym`), then evaluate `φ` on each
prefix:

```
   prefix                    cut   vol   φ(S)
   ────────────────────────  ───   ───   ──────
   {1}                        2     2    1.0000
   {1,2}                      2     4    0.5000
   {1,2,3}                    1     7    0.1429   ← best
   {1,2,3,4}                  2    10    0.5000
   {1,2,3,4,5}                2    12    1.0000
```

`h(G) = 1/7 = 0.142857`, achieved exactly at the intuitive cut. Check Cheeger
against `λ₂(L_sym) = 0.2047`:

```
   0.2047 / 2      = 0.1023   ≤   0.1429   ✓
   √(2 × 0.2047)   = 0.6398   ≥   0.1429   ✓
```

Both sides hold, and the lower bound is tight to within 40% — typical. The upper
bound is loose, also typical: Cheeger's upper bound is worst-case over all
graphs, and your graph is not the worst case.

**Calibration table.** The same six nodes with different wiring, so that `λ₂`
becomes a number you have intuition about:

| Graph on 6 nodes | `λ₂(L)` | Reading |
|---|---|---|
| Path `P₆` | 0.2679 | maximally stringy, easiest to cut |
| **Barbell (above)** | **0.4384** | two clusters, one bridge |
| Cycle `C₆` | 1.0000 | no bottleneck, but low expansion |
| Complete `K₆` | 6.0000 | maximum for `n = 6`; `λ₂(K_n) = n` |
| Two disjoint triangles | 0.0000 | multiplicity-2 zero: 2 components |

> **Java dev note.** Compute `λ₂` on your service call graph weekly and chart it.
> A drop from 1.7 to 0.3 across a quarter is an architectural regression — the
> graph has grown a bottleneck — and the Fiedler vector's near-zero entries name
> the services on the seam. This is one `eigsh(k=2, sigma=0)` call on a CSR
> matrix built from your tracing store; it is a Grafana panel, not a project.

### 4.5 The spectral gap is a mixing time, and therefore a deadline

Since `L_rw = I − P`, the eigenvalues correspond one-for-one: `λ(L_rw) = 1 − λ(P)`.
So `λ₂(L_rw)` small ⇔ `λ₂(P)` close to 1 ⇔ the random walk mixes slowly. Write
`γ = λ₂(L_rw)` for the **spectral gap** (`γ`, gamma).

```
   t_relax  =  1 / γ                 (relaxation time, in steps)

   ‖ p_t − π ‖_TV   ≤   C · (1 − γ)^t
```

**Read it as:** the distance between the walk's distribution after `t` steps and
its stationary distribution shrinks geometrically, at rate `1 − γ`; the number of
steps needed is proportional to `1/γ`.

- `p_t` — the walker's distribution after `t` steps, shape `(n,)`
- `π` — stationary distribution; for an undirected walk, `π_i = d_i / (2m)`
- `‖·‖_TV` — total variation distance, half the L1 distance
- `C` — a constant depending on the start; see
  [Math 19](../../Mathematics-and-Statistics/Part-3-Probability/19-Markov-Chains-and-Stochastic-Processes.md)

For the barbell: the second-largest eigenvalue modulus of `P` is 0.7953, so
`t_relax = 1/(1 − 0.7953) = 4.89` steps. A six-node graph needs five steps to
forget where it started — because the bridge is a bottleneck, and this is exactly
the same number `λ₂` reported, viewed from the other end.

> **Key idea.** "This graph has communities", "this graph is hard to cut", "a
> random walk on this graph mixes slowly" and "`λ₂` is small" are **four
> phrasings of one fact**. When you internalise that, half the literature
> collapses into one idea and the other half becomes engineering detail.

### 4.6 Expanders, briefly, and the one you have already shipped

An **expander** is the opposite extreme: sparse (constant degree) yet every cut
is expensive, so `λ₂` is large and walks mix in `O(log n)` steps. The best
possible for a `d`-regular graph is the **Ramanujan** bound on the non-trivial
adjacency eigenvalues:

```
   |λ_i(A)|  ≤  2·√(d − 1)      for all i ≥ 2
```

**Read it as:** a `d`-regular graph whose non-trivial adjacency eigenvalues all
fit inside `2√(d−1)` is as well-connected as a sparse graph can be. Alon–Boppana
proves no infinite family can beat it.

Why an infrastructure engineer cares: a random `d`-regular graph is an expander
with high probability, and expansion is precisely the property you want from a
gossip overlay, an anti-entropy peer-selection scheme, or a shuffle topology. If
each node gossips to `d = 4` random peers, `O(log n)` rounds suffice to reach
everyone — and that log is the spectral gap in disguise. When someone proposes
"each node gossips to its rack neighbours only", they are proposing a graph with
a small `λ₂`, and the propagation delay you will measure in production is
`1/λ₂`.

---

## 5. PageRank, derived twice

**Convention for this section:** `d` (damping) is the probability of following a
link; `1 − d` is the teleport probability. Section 7 flips to `α = 1 − d`, the
restart probability, because that is the notation of the personalisation
literature. Same equation.

Directed graph now. `out(i)` is `i`'s out-neighbours, `outdeg(i) = |out(i)|`.

### 5.1 Derivation one: importance flows along links

Start from the sentence a product manager would write: *a page is important if
important pages link to it, and a link from a page with 400 outbound links is
worth less than a link from a page with 2.* Formalise it literally:

```
                            r_i
   r_j  =    Σ         ───────────
          i : i → j     outdeg(i)
```

**Read it as:** every node splits its own score evenly among its out-links, and a
node's score is the total it receives.

- `r_j` — the score of node `j`; the vector `r` has shape `(n,)` and sums to 1
- `i : i → j` — the in-neighbours of `j`

In matrix form, with `S` the row-stochastic link matrix (`S[i][j] = 1/outdeg(i)`
if `i → j`, else 0):

```
   r  =  Sᵀ r
```

**Read it as:** `r` is a left eigenvector of `S` with eigenvalue 1; equivalently
a fixed point of the flow.

Note the transpose. It is the single most common bug in a hand-rolled PageRank
(section 13), because `S` is *row*-stochastic — mass leaves along rows — so the
accumulation happens along columns.

### 5.2 The three ways this naive fixed point breaks

```
   ┌─────────────────────────────────────────────────┐
   │ (a) DANGLING NODES                              │
   │     outdeg(i) = 0 ⇒ row of S is all zero        │
   │     ⇒ S is sub-stochastic ⇒ mass LEAKS every    │
   │       iteration ⇒ every score decays to 0.      │
   ├─────────────────────────────────────────────────┤
   │ (b) RANK SINKS (reducibility)                   │
   │     A closed group with no links out absorbs    │
   │     all the mass. Everyone else gets 0.         │
   ├─────────────────────────────────────────────────┤
   │ (c) PERIODICITY                                 │
   │     A ⇄ B with nothing else: the distribution   │
   │     oscillates forever and never converges.     │
   └─────────────────────────────────────────────────┘
```

Concretely — four nodes, `P → Q → R ⇄ S`, no damping, starting all mass at `P`:

```
   t = 0 : P=1     Q=0     R=0     S=0
   t = 1 : P=0     Q=1     R=0     S=0
   t = 2 : P=0     Q=0     R=1     S=0
   t = 3 : P=0     Q=0     R=0     S=1
   t = 4 : P=0     Q=0     R=1     S=0     ← period 2, forever
```

That chain never converges: `{R,S}` is a rank sink *and* it is periodic. Both
failures are exactly the hypotheses of the Perron–Frobenius theorem that
`Math 19` establishes — irreducibility and aperiodicity — and both are violated.

### 5.3 Teleportation is not a story about bored users

The fix is one line, and it fixes all three failures simultaneously:

```
   G  =  d · S  +  (1 − d) · (1/n) · J
```

**Read it as:** the Google matrix is the link matrix scaled by the damping
factor, plus a uniform teleport that connects every node to every node.

- `G` — the `(n×n)` Google matrix, row-stochastic
- `J` — the all-ones `(n×n)` matrix
- `d` — damping factor; **0.85** since Page, Brin, Motwani and Winograd's 1998
  technical report "The PageRank Citation Ranking: Bringing Order to the Web"
- `n` — number of nodes

> **Key idea.** Teleportation is usually explained as "the surfer gets bored and
> types a new URL". That is a mnemonic, not the reason. The reason is
> **structural**: because `1 − d > 0`, every entry of `G` is strictly positive,
> so `G` is irreducible and aperiodic *by construction*, so Perron–Frobenius
> applies, so a unique stationary distribution exists and is reached from any
> start. Teleportation is not a model of user behaviour. It is a regulariser that
> buys you an existence-and-uniqueness theorem.

Apply it to the failing chain above, `d = 0.85`, and it converges in three
iterations to `[0.0375, 0.0694, 0.4625, 0.4306]`. Node `P` has no in-links at all,
so its score is exactly `(1−d)/n = 0.15/4 = 0.0375` — the **teleport floor**, the
minimum score any node can have. That floor is worth remembering; it is how you
sanity-check an implementation in one line.

### 5.4 Derivation two: the stationary distribution of a Markov chain

Same object, different starting point. Define a Markov chain on the nodes: from
node `i`, with probability `d` step to a uniformly random out-neighbour, and with
probability `1 − d` jump to a uniformly random node. That transition matrix is
exactly `G`. PageRank is its stationary distribution:

```
   π G  =  π ,    Σ_i π_i = 1 ,    π_i ≥ 0
```

**Read it as:** PageRank is the distribution that the random surfer's position
converges to, and equivalently the long-run fraction of time the surfer spends on
each page.

- `π` — the stationary distribution, shape `(n,)`, a row vector here

[Math 19 §14.1](../../Mathematics-and-Statistics/Part-3-Probability/19-Markov-Chains-and-Stochastic-Processes.md)
derives this in the probability suite's language and works a four-page example;
this document takes the algorithmic half. The two derivations are worth holding
simultaneously because they license different intuitions:

| View | Licenses |
|---|---|
| Flow of importance | "a link is a vote, weighted by the voter" |
| Stationary distribution | convergence proofs, mixing time, Monte Carlo |
| Linear system (§6.1) | preconditioners, direct solvers, incremental updates |

### 5.5 The iteration you actually implement

Nobody forms `G`. It is dense — `n²` entries — and `n` is in the hundreds of
millions. The implementation is **matrix-free**: you keep `S` implicitly as a
CSR edge list and fold the teleport and the dangling correction in as rank-1
updates.

```
   r_new  =  d · Sᵀ r
           + d · ( Σ_{i ∈ dangling} r_i ) · v
           + (1 − d) · v
```

**Read it as:** push each node's damped score along its out-links; collect all
the mass that fell off dangling nodes and redistribute it according to `v`; then
add the teleport term, also according to `v`.

- `v` — the **teleport distribution**, shape `(n,)`, sums to 1. Uniform `1/n`
  gives classic PageRank; any other `v` gives **personalised** PageRank (§7)
- `dangling` — the set of nodes with `outdeg = 0`

```
   ONE ITERATION, AS CODE-SHAPED PSEUDOCODE

   dangling_mass = 0
   for i in nodes:
       if outdeg[i] == 0:
           dangling_mass += r[i]
       else:
           share = d * r[i] / outdeg[i]
           for j in out(i):
               r_new[j] += share
   base = (1 - d) + d * dangling_mass
   for j in nodes:
       r_new[j] += base * v[j]
```

Cost per iteration: `O(m + n)` time, `O(n)` extra memory. Two rank vectors, one
CSR array. Nothing else.

> **Java dev note.** The inner loop is a scatter into `double[] rNew` indexed by
> `int[] colIdx` — a random write pattern with terrible locality. If you have ever
> profiled a Netty write path and found the cost was not the syscall but the
> cache misses on the buffer index, this is the same shape. Section 12.3 explains
> the *pull* reformulation, which turns the random writes into random reads and
> is usually 1.5–3× faster on the JVM because it removes the write-allocate
> traffic and lets you keep `rNew[j]` in a register across the whole row.

### 5.6 Convergence: the damping factor is a deadline knob

Power iteration converges at a rate set by the ratio of the two largest
eigenvalue moduli:

```
   ‖ r_t − π ‖   ≈   C · | λ₂ / λ₁ |^t   =   C · |λ₂|^t
```

**Read it as:** the error shrinks geometrically, and the base of that geometric
is the second-largest eigenvalue modulus, because `λ₁ = 1` for a stochastic
matrix.

- `λ₂` — second-largest eigenvalue modulus of `G`
- `C` — a constant depending on the starting vector

The key theorem, from Haveliwala and Kamvar's 2003 note "The Second Eigenvalue of
the Google Matrix":

```
   |λ₂(G)|  ≤  d
```

with equality whenever the link graph has at least two irreducible closed
subsets — which any real web graph does. So the iteration count you need is
**independent of graph size**:

| `d` | bound on `abs(λ₂)` | iters for 1e-6 | walk length |
|---|---|---|---|
| 0.50 | 0.50 | 20 | 2.0 hops |
| 0.85 | 0.85 | 85 | 6.7 hops |
| 0.90 | 0.90 | 131 | 10.0 hops |
| 0.95 | 0.95 | 269 | 20.0 hops |
| 0.99 | 0.99 | 1375 | 100.0 hops |

Expected walk length is `1/(1 − d)`: the surfer follows a Geometric number of
links before teleporting. That is the *actual* meaning of the damping factor —
**how many hops of link structure the score is allowed to see**. At `d = 0.85`
PageRank is a statement about roughly seven-hop neighbourhoods.

> **Key idea.** `d` is not a modelling parameter you tune for accuracy. It is
> simultaneously (a) the horizon in hops, (b) the convergence rate, and therefore
> (c) your job's runtime. Raising `d` from 0.85 to 0.95 triples your cluster bill
> and changes the ranking. Both effects are real; neither is usually intended.

### 5.7 Worked micro-example: six pages, honest numbers

```
   THE GRAPH

   A → B, C          E → D
   B → C             F → (nothing)     ← dangling
   C → A, F
   D → A, B

        E ──► D ──┬──► A ──┬──► B ──┐
                  │    ▲   │        │
                  └───►│   └───► C ◄┘
                       │         │
                       └─────────┤
                                 ▼
                                 F  (dangling)

   outdeg = [2, 1, 2, 2, 1, 0]
   indeg  = [2, 2, 2, 1, 0, 1]
```

`E` has **zero in-links**; `F` is dangling. Both facts will be visible in the
answer. Power iteration, `d = 0.85`, uniform teleport, dangling mass
redistributed uniformly:

```
   n    A        B        C        D        E        F      ‖err‖₁
  ──  ───────  ───────  ───────  ───────  ───────  ───────  ───────
   0  0.16667  0.16667  0.16667  0.16667  0.16667  0.16667  3.8e-01
   1  0.19028  0.19028  0.26111  0.19028  0.04861  0.11944  2.2e-01
   2  0.23376  0.20366  0.28453  0.08324  0.04192  0.15289  9.1e-02
   3  0.20296  0.18139  0.31912  0.08229  0.04666  0.16758  5.8e-02
   4  0.21934  0.16997  0.28918  0.08840  0.04874  0.18437  3.4e-02
   5  0.21159  0.18191  0.28882  0.09255  0.05112  0.17402  1.0e-02
   6  0.21173  0.17891  0.29420  0.09310  0.04965  0.17240  6.1e-03
   8  0.21254  0.17962  0.29281  0.09173  0.04972  0.17360  1.7e-03
  12  0.21300  0.17914  0.29244  0.09183  0.04963  0.17396  1.2e-04
   ∞  0.21296  0.17918  0.29245  0.09184  0.04964  0.17393    0
```

Five things to extract, all of them things you will need again:

**1. The error ratios track `|λ₂|`, not `d`.** Successive L1 errors give ratios
0.57, 0.41, 0.64, 0.58, 0.30, 0.61, 0.53, 0.55 — averaging about 0.53. The true
`|λ₂(G)|` for this graph is **0.52969**, well under the `d = 0.85` bound. The
bound is worst-case; small, well-connected graphs beat it comfortably. Do not
size your job from `d`; measure the observed ratio on a sample.

**2. `E`'s score is fully explained by arithmetic.** With no in-links, `E` can
only receive teleport mass and dangling mass:

```
   r_E  =  (1−d)/n  +  d · r_F / n
        =  0.15/6   +  0.85 × 0.173932 / 6
        =  0.025    +  0.024640
        =  0.049640      ✓ matches to 6 digits
```

If your implementation gets any other number for a node with no in-links, you
have a bug and you have just localised it to the teleport or dangling term.

**3. The ranking stabilises long before the values.** By `n = 2` the order is
`C > A > B > F > D > E`, which is the final answer, while the values are still
30% off. Search and ranking need the *order*. This is why the original Google
crawl converged usefully in ~50 iterations.

**4. `C` wins without the most in-links.** `A`, `B` and `C` all have in-degree 2.
`C` scores 0.292 against `A`'s 0.213 because `C`'s in-links come from `A` and `B`,
which are themselves well-fed — that is the recursion earning its keep, and it is
precisely what defeats scenario 1 in section 1.

**5. `d` reorders the results.** Same graph, four damping factors:

| `d` | Top-3 order | `r_F` | `r_D` |
|---|---|---|---|
| 0.50 | C, A, B | 0.1547 | 0.1443 |
| 0.85 | C, A, B | 0.1739 | 0.0918 |
| 0.95 | C, A, **F** | 0.1844 | 0.0732 |
| 0.99 | C, A, **F** | 0.1892 | 0.0654 |

`B` and `F` swap between `d = 0.85` and `d = 0.95`. On a six-node graph. Anyone
who tells you damping is a minor knob has not run this experiment.

### 5.8 Dangling nodes: three policies, three different answers

Same graph, same `d`, three standard treatments of `F`:

| Policy | `r_F` | Σ`r` | What it means |
|---|---|---|---|
| Redistribute uniformly | 0.1739 | 1.0000 | surfer teleports on hitting `F` |
| Leak (do nothing) | 0.0876 | **0.5036** | mass evaporates; scores meaningless |
| Self-loop on `F` | **0.5840** | 1.0000 | `F` absorbs everything it receives |

The leak policy is the classic bug behind incident 4 in section 1: the score sum
decays iteration by iteration —
`1.000 → 0.858 → 0.798 → 0.721 → 0.656 → 0.596 → … → 0.504` — and settles at a
graph-dependent constant that is not 1. Every downstream threshold ("flag
accounts above 0.001") silently changes meaning.

The self-loop policy is worse in a subtler way: it makes dangling nodes the
highest-ranked nodes in the graph, which on a web crawl means your top results
are PDFs and images.

**Why this is not an edge case.** Common Crawl publishes host- and domain-level
hyperlink graphs. In the December 2025 – February 2026 domain-level graph
(134.2 million nodes), **87.6 million nodes — 65.2% — are dangling**, and the
largest strongly connected component covers only 33.2 million nodes (24.73%)
*(as of the published statistics for that release)*. Two thirds of the graph is a
policy decision, not data. The most recent release at the time of writing, built
from the June/July/August 2026 crawls, has 235.0 million host-level nodes and
3.1 billion host-level edges *(as of September 2026)*.

> **Java dev note.** Assert `Math.abs(sum - 1.0) < 1e-9` at the end of every
> iteration and fail the job, not the dashboard. This is the same discipline as
> checking that your `Collector`'s `combiner` is associative: a conservation law
> you can test cheaply catches a whole class of bugs that otherwise surface as
> "the numbers look a bit off" six weeks later.

### 5.9 Choosing `d`, honestly

```
   d → 0        r → uniform teleport vector v.
                Link structure ignored entirely.

   d = 0.5      ~2-hop view. Fast (20 iters). Close to a
                smoothed in-degree. Good when the graph is
                noisy or adversarial.

   d = 0.85     ~7-hop view. The default since 1998.
                Chosen because it was the largest value that
                converged fast enough on 1998 hardware, and
                it stuck.

   d = 0.95+    ~20+ hop view. Slow, and increasingly
                dominated by the graph's largest structures.
                More sensitive to link spam, because a spam
                farm's effect compounds over more hops.

   d → 1        No stationary distribution guarantee at all.
                Power iteration may not converge.
```

Practical guidance: **0.85 unless you can demonstrate otherwise on a held-out
ranking metric**. If you lower it, you buy runtime and adversarial robustness and
you sell long-range structure. Neo4j's Graph Data Science library ships
`dampingFactor: 0.85`, `maxIterations: 20`, `tolerance: 1e-7` as defaults
*(GDS 2026.07, as of September 2026)* — note that `maxIterations: 20` will
truncate before `tolerance` is reached at `d = 0.85`, so the shipped default is
"converge the ranking, not the values". That is a deliberate and correct choice
for most uses, and a silent one if you did not know.

---

## 6. Faster than power iteration

**Convention:** this section uses both `d` and `α = 1 − d`; each equation states
which.

### 6.1 PageRank is a sparse linear solve

Rearrange the fixed point (uniform dangling handled, `v` the teleport vector):

```
   r  =  d · Sᵀ r  +  (1 − d) · v

   ( I − d · Sᵀ ) r  =  (1 − d) · v
```

**Read it as:** PageRank is the solution of a sparse linear system whose matrix
is strictly diagonally dominant.

- `I − d·Sᵀ` — an `(n×n)` sparse matrix, invertible because `d < 1`

That reframing unlocks the entire numerical-linear-algebra toolbox, and it is
also the cleanest way to see *why* the method is stable: `‖d·Sᵀ‖₁ = d < 1`, so the
Neumann series `Σ_k (d·Sᵀ)^k` converges absolutely. Power iteration is literally
that series accumulated term by term, and each term `k` is "the contribution of
all `k`-hop paths, discounted by `d^k`".

```
   r  =  (1 − d) · Σ_{k=0..∞}  d^k · (Sᵀ)^k · v
```

**Read it as:** PageRank is a discounted sum over all walks of every length, with
walks of length `k` discounted by `d^k` — Katz centrality with a specific
normalisation, and the reason `1/(1−d)` is "the horizon in hops".

### 6.2 Extrapolation, Gauss–Seidel, Krylov

| Method | Typical speedup | Cost of adopting |
|---|---|---|
| Jacobi (= power iteration) | 1× | baseline |
| Gauss–Seidel / in-place update | 1.5–2× fewer iters | breaks BSP parallelism |
| Quadratic extrapolation | 25–30% fewer iters | ~20 lines, occasional |
| Krylov (GMRES, BiCGSTAB) | 2–5× on hard `d` | preconditioner, memory |
| Aggregation / multilevel | large on clustered graphs | build a hierarchy |

Two notes that matter in practice. **Gauss–Seidel** — using updated values within
the same sweep instead of the previous iteration's — converges meaningfully
faster in serial and is exactly what you cannot do in a BSP/Pregel superstep,
which is one reason distributed PageRank runs more iterations than a
single-machine one. **Quadratic extrapolation** (Kamvar et al., WWW 2003,
"Extrapolation Methods for Accelerating PageRank Computations") periodically
estimates and subtracts the second and third eigenvector components from the
current iterate; it costs a handful of vector operations every ~10 iterations and
reports 25–30% fewer iterations on web graphs. Both are worth having when `d` is
high.

### 6.3 Monte Carlo PageRank

You do not have to solve anything. Simulate.

```
   for each node u, launch R walks from u:
       at each step:  with prob (1−d) stop
                      else follow a uniform random out-edge
   score(v) ∝ total number of visits to v across all walks
```

Each walk has expected length `1/(1−d)`, so total work is `O(n·R/(1−d))`
independent of `m`, and it is embarrassingly parallel with no synchronisation.
Avrachenkov et al. (2007, "Monte Carlo Methods in PageRank Computation") showed
that a **single walk per node** already gives a good approximation of the *high*
PageRank values — which is all a top-`k` ranking needs. The error is
`O(1/√R)` per node by the standard concentration argument in
[Math 17](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md).

This matters far more for **personalised** PageRank (§7), where you cannot afford
a full iteration per query.

### 6.4 Local push: the algorithm that made PPR practical

Andersen, Chung and Lang (FOCS 2006, "Local Graph Partitioning using PageRank
Vectors") gave a method that computes an approximate PPR vector while touching
only a neighbourhood of the seed, with a work bound that **does not depend on
`n` or `m` at all**.

Maintain two vectors: `p` (the answer so far) and `res` (undistributed
residual). Start `res = e_s`, the indicator of the seed.

```
   FORWARD PUSH (α = restart probability)

   while ∃ u with  res[u] > ε · deg(u):
       p[u]   += α · res[u]
       share   = (1 − α) · res[u] / deg(u)
       for v in neighbours(u):
           res[v] += share
       res[u]  = 0
```

**Read it as:** repeatedly take a node holding too much undistributed mass, keep
an `α` fraction of it as final answer, and spread the rest to its neighbours.

- `ε` (epsilon) — the residual tolerance; smaller means more work, more accuracy
- `α` — restart probability, `= 1 − d`
- `deg(u)` — degree of `u`; the threshold is degree-scaled so hubs are not
  starved

**The work bound.** Each push at `u` moves at least `ε·deg(u)` residual and
converts `α` of it into permanent `p` mass; total `p` mass is at most 1;
therefore the total number of pushes is at most `1/(ε·α)`, and the total work is
at most `1/(ε·α)` edge traversals.

```
   total pushes  ≤  1 / (ε · α)

   ε = 1e-6, α = 0.15   ⇒   ≤ 6.7 million edge touches
   — on a graph of any size, including a trillion edges.
```

**Read it as:** the cost of a personalised PageRank query is set by the accuracy
you ask for, not by the size of the graph. That single property is why
personalised PageRank is a serving-time algorithm and global PageRank is a batch
job.

> **Java dev note.** The push loop is a work queue with a threshold — a
> `PriorityQueue<Integer>` keyed on `res[u]/deg[u]`, or in practice an
> `ArrayDeque` plus a `boolean[] inQueue`, because FIFO order is nearly as good
> and avoids the heap. It is structurally identical to a Dijkstra relaxation
> loop, and identical to a bounded work-stealing task queue: bounded total work,
> unbounded per-node work, dedupe on enqueue.

---

## 7. Personalised PageRank and random walk with restart

**Convention:** `α` is the restart probability, `1 − α` the continue
probability. `α = 0.15` corresponds to `d = 0.85`.

### 7.1 One equation, three names

```
   ppr(s)  =  α · e_s  +  (1 − α) · Pᵀ · ppr(s)
```

**Read it as:** the personalised PageRank vector for seed `s` is the stationary
distribution of a walk that, at every step, restarts at `s` with probability `α`
and otherwise follows a random out-edge.

- `e_s` — the indicator vector of the seed, shape `(n,)`, one at `s`
- `ppr(s)` — shape `(n,)`, sums to 1; `ppr(s)[j]` is "how much of `s`'s
  attention lands on `j`"
- `P` — row-stochastic transition matrix; directed or undirected

The literature calls this three things, and they are the same equation:

| Name | Community | Seed is |
|---|---|---|
| Personalised PageRank | web / IR (Jeh & Widom, WWW 2003) | a user's bookmarks |
| Random walk with restart | data mining (Tong et al., ICDM 2006) | a query node |
| Topic-sensitive PageRank | IR (Haveliwala, WWW 2002) | a topic's page set |

The only real distinction is the shape of the seed distribution: a single node, a
handful of nodes, or a weighted set. Nothing about the mathematics changes.

```
   GLOBAL PAGERANK          PERSONALISED PAGERANK
   ─────────────────        ─────────────────────
   teleport → uniform       teleport → seed set

        ┌───┐                     ┌───┐
        │ ▓ │ all nodes           │ ▓ │ only s
        │ ▓ │ equally             │   │
        │ ▓ │                     │   │
        └───┘                     └───┘
     one vector, whole      one vector PER SEED,
     graph, batch job       served at query time
     answers "important"    answers "related to s"
```

### 7.2 Linearity, and the precomputation it buys

The PPR operator is **linear in the teleport vector**. From the linear-system
form, `ppr(v) = α(I − (1−α)Pᵀ)^(−1) v`, so:

```
   ppr( a·u + b·w )  =  a · ppr(u)  +  b · ppr(w)
```

**Read it as:** the PPR vector of a mixture of seeds is the same mixture of their
individual PPR vectors.

- `u`, `w` — any two teleport distributions; `a + b = 1`, `a, b ≥ 0`

This is the entire basis of Jeh and Widom's *hub decomposition*: precompute
`ppr(e_h)` for a set of hub nodes, then answer any query whose seed set is a
mixture of hubs by a weighted sum, at serving time, with no walk. It is also why
"recommend for this user" reduces to "average the PPR vectors of the twenty items
they touched last".

The catch, and it is a real one: full personalisation needs `n` vectors of length
`n`. Fogaras et al. (2005) proved matching lower bounds showing you cannot have
exact full personalisation in sub-quadratic space — which is precisely why the
field went to sampling and push.

### 7.3 The four ways to compute a PPR vector

| Method | Cost per query | Error | Use when |
|---|---|---|---|
| Direct solve | `O(n³)` once | exact | `n` ≤ ~10⁴ |
| Power iteration | `O(m/α)` | `ε` after `log(ε)/log(1−α)` | batch, few seeds |
| Forward push (§6.4) | `O(1/(εα))` | additive `ε·deg` | online, one seed |
| Monte Carlo walks | `O(R/α)` | `O(1/√R)` | online, top-`k` only |

The production answer is usually **both of the last two**: FORA (Wang et al.,
KDD 2017) runs forward push to a coarse threshold and then finishes with random
walks from the residual, getting push's determinism where mass is concentrated
and sampling's cheapness in the tail. That hybrid is the standard modern
single-source PPR algorithm and is what most graph databases implement under the
hood.

### 7.4 Worked micro-example: push from a seed, with the trace

Back to the barbell of §4.4. Seed at node 1, `α = 0.15`, `ε = 1e-3`.

```
   push  node  amount    p (running answer)
   ────  ────  ───────   ─────────────────────────────────
    1     1    1.00000   [.150 .000 .000 .000 .000 .000]
    2     2    0.42500   [.150 .064 .000 .000 .000 .000]
    3     3    0.60562   [.150 .064 .091 .000 .000 .000]
    4     1    0.35222   [.203 .064 .091 .000 .000 .000]
    5     2    0.32129   [.203 .112 .091 .000 .000 .000]
    6     3    0.28624   [.203 .112 .134 .000 .000 .000]
    …
   88   (terminates: all res[u] ≤ ε·deg(u))
```

```
   RESULT

   node        1        2        3        4        5        6
   exact  0.30638  0.20112  0.25026  0.12201  0.06012  0.06012
   push   0.30556  0.20010  0.24888  0.12039  0.05915  0.05925
   err    0.00082  0.00102  0.00138  0.00162  0.00097  0.00087

   residual mass left undistributed: 0.00668
   pushes performed: 88   (bound 1/(εα) = 6667)
```

Two lessons. **The bound is loose by two orders of magnitude** on a graph with no
hubs; budget from measurement, not the bound. And **the answer is honest about
what it does not know**: the residual is a certificate of remaining error, so you
can decide at query time whether to keep pushing. A Monte Carlo estimate gives
you nothing comparable.

**The sweep, again.** Rank nodes by `p[u]/deg(u)` (degree normalisation is
mandatory — see §7.6) and evaluate `φ` on prefixes:

```
   order:  1, 2, 3, 4, 6, 5
   {1}            φ = 1.0000
   {1,2}          φ = 0.5000
   {1,2,3}        φ = 0.1429   ← best; the correct community
   {1,2,3,4}      φ = 0.5000
```

We recovered the optimal community around node 1 **without an eigenvector and
without touching the whole graph**. That is the ACL result: push plus sweep finds
a set of conductance `O(√(φ·log n))` when one of conductance `φ` exists near the
seed. It is *the* local clustering algorithm, and it is what "find this account's
fraud ring" should actually run.

### 7.5 In the real world: Pixie, WTF, and the shape of a graph recommender

**Pinterest Pixie** (Eksombatchai et al., WWW 2018) is the canonical deployment
and the numbers are still the ones to quote:

```
   PIXIE, AS PUBLISHED (WWW 2018)
   ═══════════════════════════════════════════════════
   graph          3 billion nodes, 17 billion edges
                  (bipartite: pins ↔ boards)
   held           entirely in memory on one machine
   algorithm      Monte Carlo random walk with restart
   walk budget    ~100,000 steps per query
   throughput     1,200 recommendation requests /sec/server
   latency        60 ms
   impact         up to 50% higher engagement vs. the
                  previous Hadoop batch system; systems
                  backed by Pixie contributed >80% of all
                  user engagement on Pinterest
```

Three design decisions in there are worth stealing. **They chose sampling over
solving** — 100,000 steps is a Monte Carlo estimate, not a converged vector,
because 60 ms is the budget and the top-`k` is all that matters. **They kept the
graph in RAM on one machine** — 17 billion edges in a compact representation fits,
and avoiding a network hop per walk step is worth more than any distributed
cleverness. **They used early stopping**: terminate when the top candidates'
visit counts stabilise, which usually happens well before the step budget.

**Twitter's "Who To Follow"** (Gupta et al., WWW 2013) made the same call five
years earlier with Cassovary, an in-memory JVM graph engine, and combined random
walks with **SALSA** (§8.4). Their stated reason for single-machine in-memory was
not performance but *architectural simplicity* — they shipped the service in
months rather than quarters.

> **Java dev note.** Cassovary was a JVM in-memory graph engine, and its central
> trick is one you can reuse today: store the adjacency as `int[]` arrays in CSR
> form and never allocate a node object. A 17-billion-edge graph as objects would
> be a GC catastrophe; as two primitive arrays it is a bounded, ageing-free
> allocation the collector never scans. Doc 19 §10.1 makes the same argument for
> traversal; it applies with more force here because you touch the arrays
> hundreds of thousands of times per request.

### 7.6 Failure modes of PPR recommendations

These are the four that show up in every graph recommender post-mortem:

| Symptom | Cause | Fix |
|---|---|---|
| Top-`k` is the same globally popular items for every seed | walk drifts to high-degree hubs; `ppr` correlates with degree | rank by `ppr[u]/deg(u)`, or subtract global PageRank |
| Recommendations too narrow / same board | `α` too high, walk never leaves the 1-hop ring | lower `α` (0.15 → 0.05) or force minimum walk length |
| Latency spikes on power users | seed set of 200 items × walk budget each | cap seed set; weight by recency; use the linearity of §7.2 |
| Results unstable run to run | Monte Carlo variance with too few walks | raise `R`, or switch to push for the head |

The first one is worth dwelling on because it is the most common and the least
obvious. Unnormalised PPR is *pulled toward* the stationary distribution, which on
an undirected graph is proportional to degree. The item that appears in everyone's
top-10 is not related to everyone; it is just big. Degree normalisation costs one
division and typically changes the top-10 substantially.

---

## 8. HITS, hubs and authorities

### 8.1 The mutual recursion

Kleinberg's HITS (JACM 1999, "Authoritative Sources in a Hyperlinked
Environment") was developed at the same time as PageRank with a different model.
Each node gets **two** scores:

```
   a  =  Aᵀ h            (authority = sum of pointing hubs)
   h  =  A  a            (hub = sum of pointed-to authorities)
```

**Read it as:** a good authority is pointed to by good hubs; a good hub points to
good authorities. The two definitions feed each other.

- `a` — authority vector, shape `(n,)`; "this page has the content"
- `h` — hub vector, shape `(n,)`; "this page is a good list of links"
- `A` — adjacency matrix of the directed graph, `A[i][j] = 1` if `i → j`

Substituting one into the other:

```
   a  =  (Aᵀ A) a               h  =  (A Aᵀ) h
```

**Read it as:** the authority vector is the principal eigenvector of `AᵀA`, and
the hub vector is the principal eigenvector of `AAᵀ`.

### 8.2 It is the SVD of the adjacency matrix

Those are exactly the matrices whose eigenvectors are the singular vectors of
`A`. So:

```
   A  =  U Σ Vᵀ

   h  =  u₁    (first left singular vector)
   a  =  v₁    (first right singular vector)
   λ₁(AᵀA)  =  σ₁²
```

**Read it as:** HITS is the rank-1 truncated SVD of the adjacency matrix. Hubs
are the left singular vector, authorities the right one.

- `σ₁` (sigma) — the largest singular value of `A`
- `U`, `V` — orthonormal `(n×n)`; `Σ` diagonal `(n×n)`

That connection is not a curiosity — it tells you the convergence rate
(`(σ₂/σ₁)²` per HITS iteration, because you are power-iterating `AᵀA`), it tells
you what "HITS with `k` communities" would mean (take more singular vectors), and
it connects the whole thing to
[Math 05 — SVD and PCA](../../Mathematics-and-Statistics/Part-1-Linear-Algebra/05-SVD-and-PCA.md).

### 8.3 Worked micro-example, and the collapse you will hit

Same six-page graph as §5.7.

```
   HITS ITERATIONS (normalised each step)

   t  authorities A…F
   1  [.5345 .5345 .5345 .2673 .0000 .2673]
   2  [.5551 .6344 .4758 .0793 .0000 .2379]
   3  [.5637 .6539 .4509 .0225 .0000 .2255]
   4  [.5684 .6578 .4407 .0064 .0000 .2235]
   6  [.5734 .6579 .4331 .0005 .0000 .2253]
   ∞  [.5774 .6565 .4285 .0000 .0000 .2280]

   hubs at ∞
      [.5774 .2280 .4285 .6565 .0000 .0000]

   singular values of A:  1.8794  1.5321  1.0  1.0  0.347
   convergence rate (σ₂/σ₁)² = 0.665 per iteration
```

**`D`'s authority collapses to exactly zero.** `D`'s only in-link comes from `E`;
`E`'s hub score depends on `D`'s authority; the loop drains itself to zero over
six iterations. HITS has no teleport, so nothing floors it. This is the
structural difference from PageRank, where `D` scored a perfectly respectable
0.0918 and `E` had a guaranteed floor of `(1−d)/n`.

Compare the two rankings on the same graph:

| Node | PageRank (d=0.85) | HITS authority | Disagreement |
|---|---|---|---|
| A | 0.2130 (2nd) | 0.5774 (2nd) | — |
| B | 0.1792 (3rd) | 0.6565 (**1st**) | B is the top authority |
| C | 0.2925 (**1st**) | 0.4285 (3rd) | C is a hub *and* authority |
| D | 0.0918 (5th) | 0.0000 (5th) | HITS zeroes it |
| F | 0.1739 (4th) | 0.2280 (4th) | — |

**Why PageRank won at web scale.** Three reasons, all engineering rather than
philosophical:

1. **Query independence.** PageRank is computed once per crawl. HITS as
   published is computed on a query-dependent base set — the top ~200 results
   plus their neighbours — which means a graph computation inside the query path.
   In 1999 that was fatal.
2. **Instability and topic drift.** The base set for "jaguar" pulls in car sites
   and cat sites; the principal eigenvector picks whichever community is
   tightly-knit, and small base-set changes flip the answer. This is the
   **tightly-knit community effect**, and it is a known failure of taking a
   single principal eigenvector of an unnormalised matrix.
3. **No teleport, no guarantees.** No damping means no irreducibility guarantee,
   the zero-collapse above, and susceptibility to a mutually-linking spam block.

### 8.4 SALSA, and why Twitter shipped it

Lempel and Moran's SALSA (WWW9, 2000) keeps HITS's two-score structure but runs
the walk on the **normalised** bipartite hub/authority graph rather than the raw
adjacency. Concretely, one step forward along an edge, one step backward, each
step choosing uniformly among available edges. That normalisation kills the
tightly-knit community effect, because a node with 10,000 out-links no longer
gets 10,000 units of influence.

```
   HITS   : a = Aᵀ A a          (unnormalised — hubs with more
                                 out-links dominate)

   SALSA  : a = (A_c)ᵀ A_r a    (row- and column-normalised —
                                 influence is conserved)

   where  A_r = row-normalised A,  A_c = column-normalised A
```

**Read it as:** SALSA is HITS with degree normalisation, which turns the
eigenvector problem into a random walk on a bipartite graph and makes the answer
depend on connection *patterns* rather than raw out-degree.

Twitter's WTF used a personalised variant of SALSA over a "circle of trust"
computed by personalised PageRank: run PPR from the user to get a few hundred
trusted accounts, build the bipartite hub/authority graph on that neighbourhood,
run SALSA, recommend the top authorities. Note the composition — PPR to define
the neighbourhood, SALSA to rank inside it. That two-stage shape (cheap local
retrieval, then expensive local ranking) is the same architecture as retrieve-
then-rerank in [16 — Inverted Indexes and BM25](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md),
and it is the right default for any graph recommender.

---

## 9. Spectral clustering, end to end

This is the algorithm the whole first half was building toward. It works on
*any* data you can define pairwise similarity for — not just graphs — which is
why it shows up in image segmentation, embedding analysis and log clustering.

### 9.1 The algorithm, all seven steps

```
  ┌─ 1. BUILD A SIMILARITY GRAPH ────────────────────────┐
  │    k-NN, mutual k-NN, ε-ball, or fully connected     │
  │    with a Gaussian kernel. Symmetrise.               │
  ├─ 2. WEIGHT THE EDGES ────────────────────────────────┤
  │    w_ij = exp( − ‖x_i − x_j‖² / (2·σ²) )             │
  ├─ 3. FORM THE LAPLACIAN ──────────────────────────────┤
  │    L_sym = I − D^(−1/2) A D^(−1/2)                   │
  ├─ 4. TAKE THE k SMALLEST EIGENVECTORS ────────────────┤
  │    U = [u₁ … u_k],  shape (n × k)                    │
  ├─ 5. ROW-NORMALISE ───────────────────────────────────┤
  │    U'[i] = U[i] / ‖U[i]‖    (Ng–Jordan–Weiss step)   │
  ├─ 6. CLUSTER THE ROWS ────────────────────────────────┤
  │    k-means on the n rows of U' (each a point in ℝ^k) │
  ├─ 7. MAP BACK ────────────────────────────────────────┤
  │    row i's cluster = node i's cluster                │
  └──────────────────────────────────────────────────────┘
```

Step 5 is what distinguishes Ng–Jordan–Weiss (NIPS 2001) from Shi–Malik (PAMI
2000, "Normalized Cuts and Image Segmentation"), which uses `L_rw` and skips the
row normalisation. Both are in production libraries; the difference is usually
small and both beat unnormalised `L`.

### 9.2 Why it works: the relaxation

For two clusters, the ideal objective is:

```
                           cut(S, V\S)        cut(S, V\S)
   NCut(S)   =    ─────────────────────  +  ────────────────
                        vol(S)                  vol(V \ S)
```

**Read it as:** the normalised cut charges the boundary weight against the volume
of *both* sides, so it prefers balanced splits over shaving off one node.

Minimising `NCut` over all subsets is NP-hard. The trick: write it as a quadratic
form. There is a specific indicator vector `f` (positive constant on `S`, negative
constant on the complement, chosen so `f ⊥ D·1` and `fᵀDf = vol(V)`) for which

```
   NCut(S)  =  fᵀ L f / (fᵀ D f)
```

**Read it as:** the combinatorial objective is exactly a Rayleigh quotient of the
Laplacian, restricted to vectors with a very particular two-valued structure.

The hardness lives entirely in the constraint that `f` take only two values. Drop
it — **relax** `f` to any real vector — and the minimiser is the second
eigenvector of `L_rw` by the Rayleigh–Ritz theorem. Then round back to a discrete
partition by sign, by sweep, or by k-means. That is the whole method:

```
   NP-hard discrete problem
        │  relax integrality
        ▼
   continuous eigenvector problem  (polynomial)
        │  round (sign / sweep / k-means)
        ▼
   approximate discrete solution
```

Cheeger's inequality (§4.3) is the guarantee that the rounding does not lose too
much. Without Cheeger, this is a heuristic; with it, it is an approximation
algorithm.

### 9.3 Choosing `k`: the eigengap

```
   Look at λ₁ ≤ λ₂ ≤ … ≤ λ_{k+1}.  Choose k such that
   λ₁ … λ_k are all small and λ_{k+1} is markedly larger.
   The index of the largest gap is your k.
```

The justification is the ideal case: if the graph really has `k` components, the
first `k` eigenvalues are exactly 0 and the `(k+1)`-th is strictly positive. If
the graph has `k` *nearly* separated clusters, perturbation theory says the first
`k` eigenvalues are near zero and the gap survives.

### 9.4 Worked micro-example: three triangles in a ring

Nine nodes. Three triangles `{1,2,3}`, `{4,5,6}`, `{7,8,9}`, joined in a ring by
three single edges `3–4`, `6–7`, `9–1`.

```
   L_sym EIGENVALUES

   0.00000  0.27793  0.27793  1.12994  1.12994
   1.33333  1.59213  1.59213  1.66667

   GAPS between consecutive eigenvalues

   λ₂−λ₁ = 0.278   λ₃−λ₂ = 0.000   λ₄−λ₃ = 0.852  ← largest
   λ₅−λ₄ = 0.000   λ₆−λ₅ = 0.203   λ₇−λ₆ = 0.259
```

The largest gap sits after the third eigenvalue, so **`k = 3`** — which is the
right answer, and note it was not given to the algorithm. Note also the *pair* of
equal eigenvalues (0.27793 twice): the ring symmetry makes them degenerate, so
the individual eigenvectors are arbitrary within their 2-dimensional subspace.
Only the subspace is meaningful. Section 13 lists what happens when you forget
this.

Taking the three smallest eigenvectors and row-normalising gives a 3-dimensional
embedding:

```
   node       coord 1   coord 2   coord 3
   ────       ───────   ───────   ───────
     1         0.6098   −0.3415   −0.7153   ┐
     2         0.5044   −0.5945   −0.6262   ├ cluster A
     3         0.6098   −0.6966   −0.3781   ┘
     4         0.6098   −0.4487    0.6533   ┐
     5         0.5044   −0.2451    0.8280   ├ cluster B
     6         0.6098    0.0209    0.7923   ┘
     7         0.6098    0.7902    0.0619   ┐
     8         0.5044    0.8396   −0.2018   ├ cluster C
     9         0.6098    0.6757   −0.4142   ┘
```

k-means with `k = 3` recovers exactly `{1,2,3}`, `{4,5,6}`, `{7,8,9}`. Two
observations from the numbers: **coordinate 1 is nearly constant** — it is the
trivial eigenvector, carrying only degree information, which is why real
implementations either drop it or let k-means ignore it; and the three clusters
are separated almost entirely in coordinates 2 and 3, sitting at roughly 120° from
each other on a circle, which is the ring's symmetry showing through.

For the barbell of §4.4 the same procedure gives gaps `0.205, 0.962, 0.333, …`,
largest after the second eigenvalue, so `k = 2`. Also correct.

### 9.5 The knobs that actually decide the answer

Ranked by how much damage they do when wrong:

| Knob | Wrong value → symptom | Sane default |
|---|---|---|
| Graph construction | too sparse ⇒ disconnected ⇒ garbage | mutual k-NN, `k ≈ log n` |
| Kernel width `σ` | too large ⇒ one blob; too small ⇒ dust | median pairwise distance |
| Laplacian choice | `L` on power-law ⇒ singleton clusters | `L_sym` |
| `k` | no gap ⇒ no clusters exist | eigengap, then validate |
| Eigensolver tolerance | silent non-convergence | see §13 |

> **Key idea.** Spectral clustering's output is decided by the **graph you
> built**, not by the eigensolver. Ninety percent of "spectral clustering gave a
> bad answer" is "I built a bad similarity graph". Always check `λ₂ > 0` before
> trusting anything: if the k-NN graph is disconnected, the algorithm is
> reporting your construction artefact back to you.

### 9.6 Cost, and the point where you must stop

Naive spectral clustering is `O(n³)` for the dense eigendecomposition and `O(n²)`
memory for the similarity matrix. On 100,000 points that is 10 GB and hours; on a
million it is impossible.

The escapes, in the order you should try them:

1. **Sparsify.** A k-NN graph with `k = 15` on `n` points has `15n` edges instead
   of `n²`. Build it with the ANN structures from
   [13 — HNSW](../Part-3-Search-and-Indexing/13-HNSW.md) rather than exact
   neighbours — approximate neighbours are fine, because the Laplacian only cares
   about the aggregate structure.
2. **Iterative eigensolver.** ARPACK (implicitly restarted Lanczos) or LOBPCG,
   both `O(m)` per matrix-vector product. Never `numpy.linalg.eigh` on anything
   over ~5,000 nodes.
3. **Nyström approximation.** Sample `p ≪ n` landmark columns, approximate the
   eigenvectors from the `p × p` submatrix. Fowlkes et al. (2004) is the standard
   reference; it is the same low-rank trick as
   [14 — IVF and Quantization](../Part-3-Search-and-Indexing/14-IVF-and-Quantization.md).
4. **Stop and use something else.** Past a few million nodes, Louvain/Leiden
   modularity optimisation or local push (§6.4) will finish and spectral
   clustering will not.

In `scikit-learn` (1.8.0, released December 2025; 1.9.0 current *as of September
2026*), `SpectralClustering` exposes `eigen_solver` in `{arpack, lobpcg, amg}`.
Two documented traps worth internalising: `amg` requires `pyamg` and is faster on
large sparse problems but **can be numerically unstable**, and for `lobpcg`/`amg`
values of `eigen_tol < 1e-5` "may lead to convergence issues and should be
avoided". If you have been setting a tight tolerance to be safe, you have been
making it worse.

---

## 10. Node embeddings: the bridge to machine learning

Everything so far produced *scores* — one number per node — or *partitions*. A
downstream model wants **vectors**: a fixed-length, dense representation per node
that you can feed to a gradient-boosted tree, a logistic regression, or a two-
tower retriever.

### 10.1 DeepWalk: sentences made of nodes

Perozzi, Al-Rfou and Skiena (KDD 2014) noticed that node-visit frequencies in
truncated random walks follow a power law, exactly as word frequencies do in text
— so word2vec's machinery transfers directly.

```
   DEEPWALK

   for each node u, for each of γ walks:
       walk = truncated uniform random walk of length t from u
       treat the walk as a sentence, nodes as words
   run skip-gram with negative sampling, window w
   → embedding matrix Z, shape (n × dim)
```

The objective, in plain text:

```
   max  Σ_(u,c) [ log σ( z_u · z_c )
                  + Σ_{j=1..K} E_{n~Pn} log σ( − z_u · z_nj ) ]
```

**Read it as:** make a node's vector close to the vectors of nodes that co-occur
with it in a walk, and far from `K` randomly sampled nodes that do not.

- `z_u` — embedding of node `u`, shape `(dim,)`; typical `dim` = 128
- `σ(x)` — the logistic sigmoid `1/(1 + e^(−x))`
- `(u, c)` — a centre/context pair inside a sliding window over one walk
- `K` — negative samples per positive, typically 5
- `Pn` — noise distribution, typically degree^0.75

Typical published hyperparameters: `γ = 10` walks per node, walk length `t = 80`,
window `w = 10`, `dim = 128`.

### 10.2 node2vec: two knobs, and the memory bill nobody budgets

Grover and Leskovec (KDD 2016) replaced the uniform walk with a **second-order
biased** walk. Having just moved `t → v`, the unnormalised probability of moving
`v → x` is:

```
   α(t, x)  =  1/p   if  dist(t, x) = 0   (go back to t)
               1     if  dist(t, x) = 1   (common neighbour)
               1/q   if  dist(t, x) = 2   (move outward)
```

**Read it as:** `p` controls how likely the walk is to immediately backtrack, and
`q` controls whether it stays near where it came from or ventures outward.

- `p` — return parameter; large `p` discourages revisiting
- `q` — in-out parameter; `q > 1` ⇒ BFS-like, local; `q < 1` ⇒ DFS-like, far
- `dist(t, x)` — shortest-path distance from the previous node `t` to candidate
  `x`, which is 0, 1 or 2 by construction

```
   q > 1  (BFS-like)              q < 1  (DFS-like)
   ─────────────────              ─────────────────
   stays in the local             wanders far from
   neighbourhood                  the start
        │                              │
        ▼                              ▼
   captures STRUCTURAL             captures HOMOPHILY
   EQUIVALENCE: two nodes          / COMMUNITY: nodes in
   with similar local roles        the same dense region
   (both bridges, both leaves)     get similar vectors
   get similar vectors
```

That is a genuinely useful knob — "similar role" and "same community" are
different questions and node2vec lets you ask either — but it comes with a cost
that the paper mentions and blog posts do not.

**The memory bill.** A second-order walk's transition distribution depends on the
*edge* you arrived by, not just the node. Precomputing alias tables for
`O(1)`-time sampling therefore needs one table per directed edge, sized by the
target's degree:

```
   alias table entries  =  Σ_{(u,v) ∈ E}  deg(v)
                        ≈  m · E[deg]        (worse with skew)
```

**Read it as:** node2vec's preprocessing memory is edges times average degree,
not edges — and on a power-law graph the expectation is dominated by hubs.

- `m` — number of edges
- `E[deg]` — mean degree, but the sum is driven by the heavy tail

Concretely: a graph with 100 million edges and mean degree 20 needs on the order
of 2 billion alias entries — hundreds of gigabytes. This is *the* reason node2vec
does not appear in production at web scale, and why teams either cap degrees, use
rejection sampling instead of alias tables, or fall back to DeepWalk.

### 10.3 The punchline: these are matrix factorisations of the Laplacian

Qiu et al. (WSDM 2018, "Network Embedding as Matrix Factorization: Unifying
DeepWalk, LINE, PTE, and node2vec") proved that all four methods, with negative
sampling, implicitly factorise a closed-form matrix. For DeepWalk:

```
                       vol(G)      1     T
   M  =  log(  ───────────── · ─── Σ  (D⁻¹A)^r  D⁻¹  )  − log(K)
                    1           T  r=1
```

**Read it as:** DeepWalk is implicitly computing, then factorising, the log of an
averaged `T`-step random-walk transition matrix scaled by graph volume — a
function of the normalised Laplacian and nothing else.

- `T` — the skip-gram window size
- `vol(G)` — sum of all degrees, `= 2m` undirected
- `K` — number of negative samples
- `(D⁻¹A)^r` — the `r`-step transition matrix; note `D⁻¹A = P = I − L_rw`

> **Key idea.** The bridge to machine learning is not a leap. **DeepWalk is
> spectral clustering with extra steps.** Both compute a function of the
> normalised Laplacian and take a low-rank factorisation of it; spectral
> clustering takes the eigenvectors directly, DeepWalk takes an SGD approximation
> of a log-transformed, window-averaged version. The transformation is what makes
> the vectors useful for downstream classifiers — the log makes the scale
> additive, the windowing mixes hop distances — but the underlying object is the
> graph's spectrum either way.

The paper's NetMF algorithm computes that matrix explicitly and factorises it,
reporting up to 50% improvement over DeepWalk and LINE on standard node
classification benchmarks — which is a useful reminder that "run word2vec on it"
was leaving accuracy on the table.

### 10.4 What breaks in production

| Problem | Why | Mitigation |
|---|---|---|
| **Transductive only** | vectors exist only for nodes seen at training time; a new node has none | GraphSAGE-style inductive model (§11), or PPR features |
| **Embedding spaces are not comparable across runs** | random init + SGD ⇒ arbitrary rotation and sign; cosine similarity between run-A and run-B vectors is meaningless | retrain downstream together, or Procrustes-align |
| **Retraining is the whole cost** | a daily graph refresh means a daily embedding job | incremental methods, or refresh weekly and accept staleness |
| **No node features** | ignores the text, price, age you already have | concatenate features, or use a GNN |
| **Degree bias** | hubs get well-trained vectors, the tail does not | negative-sampling distribution, degree-aware evaluation |

The second row is the one that ambushes teams. Two runs of node2vec on the *same
graph* produce embeddings with near-identical downstream accuracy and near-zero
cosine similarity to each other. Any pipeline that caches vectors and compares
them across a retrain boundary is silently broken. A useful alternative for
similarity-only use cases: skip embeddings entirely and use approximate PPR
scores as the similarity, which are deterministic, interpretable, and require no
retraining.

---

## 11. Graph neural networks, in one section and a pointer

### 11.1 Message passing is a normalised adjacency multiply

The graph convolutional network (Kipf and Welling, ICLR 2017) is one line:

```
   H^(l+1)  =  σ( Â · H^(l) · W^(l) )

   where   Ã = A + I,   D̃ = degree of Ã
           Â = D̃^(−1/2) · Ã · D̃^(−1/2)
```

**Read it as:** each layer averages every node's feature vector with its
neighbours' (that is the `Â` multiply), applies a learned linear map, and applies
a nonlinearity.

- `H^(l)` — node features at layer `l`, shape `(n × f_l)`; `H^(0)` = raw features
- `W^(l)` — learned weights, shape `(f_l × f_{l+1})`
- `Â` — symmetrically normalised adjacency **with self-loops**, shape `(n × n)`
- `σ` — elementwise nonlinearity, usually ReLU

Shapes end to end, for a graph with 1 million nodes and 64 input features going
to 32 hidden: `Â (1e6 × 1e6, sparse, m nnz) · H (1e6 × 64) · W (64 × 32)`
→ `H' (1e6 × 32)`. The sparse multiply costs `O(m · f)`; the dense multiply costs
`O(n · f_l · f_{l+1})`.

**The spectral reading**, which is why this section belongs in this document:
`Â = I − L_sym` (up to the self-loop adjustment). Defferrard et al. (NIPS 2016)
derived graph convolution as a Chebyshev polynomial filter on the Laplacian
spectrum, and GCN is its first-order truncation. So a GCN layer is a **low-pass
filter on the graph**: it suppresses the high-eigenvalue (jagged, high-frequency)
components of the node signal and keeps the low-eigenvalue (smooth) ones. That
is the same object as section 3.2's smoothness meter, now with learned weights.

### 11.2 Over-smoothing is power iteration you did not want

Stack `L` layers of the same low-pass filter and you are applying `Â^L`. As
`L → ∞`, `Â^L` converges to a rank-1 projection onto the dominant eigenvector,
which for the normalised adjacency is proportional to `√degree`. Every node's
representation converges to the same vector, scaled by degree.

```
   OVER-SMOOTHING, IN THE VOCABULARY OF §5.6

   deep GCN  =  power iteration on Â
   ⇒ representations → dominant eigenvector
   ⇒ all nodes look alike
   ⇒ node classification accuracy collapses past ~4 layers

   The rate is |λ₂(Â)|^L — the SAME spectral gap that
   governed mixing time in §4.5. A graph that mixes fast
   over-smooths fast.
```

That is the single most useful fact in this section: **the spectral gap predicts
how deep your GNN can be.** Small `λ₂` (clustered graph) tolerates more layers;
expander-like graph over-smooths in two or three.

### 11.3 PPR as an architecture: APPNP and PPRGo

The fix that most directly ties back to this document: stop stacking layers and
propagate with personalised PageRank instead. APPNP (Gasteiger/Klicpera et al.,
ICLR 2019, "Predict then Propagate") does exactly that:

```
   Z^(0)  =  f_θ(X)                       (an MLP on features)
   Z^(k+1)  =  (1 − α) · Â · Z^(k)  +  α · Z^(0)
```

**Read it as:** compute predictions from features first, then diffuse them across
the graph with a personalised-PageRank propagation that keeps pulling each node
back toward its own prediction.

- `f_θ` — a plain MLP; all the parameters live here
- `α` — teleport probability, typically 0.1–0.2
- `Z^(k)` — predictions after `k` propagation steps, shape `(n × classes)`

The `α · Z^(0)` term is the teleport of §5.3, and it is what prevents
over-smoothing: the fixed point is a PPR-weighted average, not the dominant
eigenvector. You get an effectively infinite receptive field with a fixed,
small parameter count. PPRGo (Bojchevski et al., KDD 2020) makes it scalable by
precomputing sparse approximate PPR vectors with the push algorithm of §6.4 and
propagating only over those — which is section 6 and section 11 shaking hands.

### 11.4 Where the field actually is, as of September 2026

| Model family | One-line summary | When |
|---|---|---|
| GCN / GraphSAGE | neighbour averaging; SAGE samples and is **inductive** | baseline; SAGE if new nodes appear |
| GAT | attention weights over neighbours | heterogeneous edge importance |
| APPNP / PPRGo | PPR propagation, shallow parameters | large graphs, over-smoothing |
| Graph transformers | global attention plus structural encodings | small graphs; molecules |
| Graph foundation models | pretrain across graphs, transfer | emerging; see below |

Real deployments worth citing rather than hand-waving at:

- **PinSage** (Ying et al., KDD 2018): GraphSAGE over Pinterest's 3-billion-node
  graph, using random walks to define neighbourhoods. Reported roughly **30%
  relative improvement in user engagement**, a **25% increase in impressions** for
  the Shop the Look product, and preference in about 60% of head-to-head
  comparisons.
- **Google's Graph Foundation Model** (Google Research, 2025): a model that
  generalises to previously unseen graphs, trained on relational tables converted
  to graphs, running on TPU over graphs of billions of nodes and edges. Reported
  **3× to 40× gains in average precision** on internal classification tasks
  including ads spam detection *(as of the published 2025 results)*. The
  significant claim is transfer: conventional GNNs only work on the graph they
  were trained on.
- Tooling *(as of September 2026)*: **PyTorch Geometric 2.8** supports PyTorch
  2.9–2.12 and Python 3.10–3.14; **DGL** remains available with GraphBolt data
  loading; **cuGraph-GNN** provides GPU sampling underneath both.

**The pointer onward.** GNNs are a machine-learning topic that this suite
deliberately does not own. For the mathematics of the attention mechanism that
graph transformers borrow, see
[Math 28 — The Math Behind Transformers](../../Mathematics-and-Statistics/Part-6-Applied/28-The-Math-Behind-Transformers.md).
For a production system where graph features and GNNs sit next to gradient
boosting in a real decision path, see
[Real-Time Fraud Detection](../../System-Design/FinTech-and-Payment-Engines/06-Real-Time-Fraud-Detection.md).

> **Key idea.** Before you reach for a GNN, compute PageRank, personalised
> PageRank from a few seeds, degree, clustering coefficient and a spectral
> embedding, and feed those five columns to the gradient-boosted tree you already
> have in production. In a large fraction of tabular-plus-graph problems that
> closes most of the gap, ships in a week, and does not need a new serving stack.
> Reach for the GNN when the features have to be *learned jointly with* the
> propagation.

---

## 12. Computing these at scale

### 12.1 The cost model: SpMV is memory-bandwidth bound

Every algorithm in this document is repeated sparse matrix-vector multiplication.
The cost model is therefore identical for all of them, and it is not about flops.

```
   PER ITERATION, PER EDGE:
     read  1 column index      4 bytes  (int32, sequential)
     read  1 source rank       8 bytes  (float64, RANDOM)
     1 multiply, 1 add         2 flops

   arithmetic intensity ≈ 2 flops / 12 bytes ≈ 0.17 flop/byte
```

**Read it as:** you do one sixth of a floating-point operation per byte moved. A
modern CPU can do roughly 10–50 flops per byte of bandwidth. You are therefore
**bandwidth-bound by two orders of magnitude**, and every optimisation that
matters is a memory optimisation.

Worked sizing, using the real Common Crawl host graph (235.0 million nodes,
3.1 billion edges, *as of the June/July/August 2026 release*):

```
   MEMORY

   column indices, int32     3.1e9 × 4   =  12.4 GB
   row offsets,   int64      2.35e8 × 8  =   1.9 GB
   two rank vectors, f64     2.35e8×8×2  =   3.8 GB
   two rank vectors, f32     2.35e8×4×2  =   1.9 GB
                                            ────────
   total, f64                              ~18.1 GB

   BYTES TOUCHED PER ITERATION
   indices 12.4 GB + random rank reads 24.8 GB ≈ 37 GB

   TIME PER ITERATION
   at 200 GB/s peak (ideal)              0.19 s
   at 20–30% effective (random gather)   0.6 – 1.0 s
   → 40 iterations ≈ 25 – 40 seconds
```

That is the honest number, and it is the one that should govern your architecture
decisions: **the whole 2026 Common Crawl host graph fits in one large server's
RAM and one PageRank run takes well under a minute.** The reflex to reach for a
100-node Spark cluster is, for graphs of this size, usually wrong — you will
spend more time shuffling than the single machine spends computing.

### 12.2 Layout and compression

```
   CSR (compressed sparse row) — the only layout worth using

   offsets : [0, 2, 3, 5, 7, 8, 8]        (n+1 int64)
   indices : [1,2, 2, 0,5, 0,1, 3]        (m int32)
             └A─┘ └B┘└─C─┘└─D─┘ └E┘

   node i's out-neighbours =
       indices[ offsets[i] : offsets[i+1] ]
```

Three optimisations that pay for themselves, in order of return:

1. **Relabel nodes by locality.** Sorting nodes so that linked nodes get nearby
   IDs turns random rank reads into near-sequential ones. On web graphs, sorting
   by reversed host name (`com.example.www`) does this for free, because most
   links are intra-site. Expect 2–5× on the gather.
2. **Delta-encode and compress.** The WebGraph framework (Boldi and Vigna, WWW
   2004) stores web graphs at a few bits per link — on the order of 2–3 bits for
   host-sorted graphs — using gap encoding plus reference compression against
   similar adjacency lists. You trade decode CPU for bandwidth, and since you are
   bandwidth-bound, you win.
3. **Use float32 for the rank vector** once you have decided your convergence
   tolerance is above 1e-6. Halves the most random part of the traffic. Do not do
   this if you need 1e-8; see §13.

### 12.3 Push vs pull, and the BSP model

```
   PUSH (scatter)                PULL (gather)
   ─────────────────────         ─────────────────────
   for u in nodes:               for v in nodes:
     s = r[u]/outdeg[u]            acc = 0
     for w in out(u):              for u in in(v):
       rNew[w] += s                  acc += r[u]/outdeg[u]
                                   rNew[v] = acc

   random WRITES                 random READS
   needs atomics when            no synchronisation:
   parallel                      each v owned by one thread
   good when few active          good when most nodes active
```

Pull is the default for PageRank because every node is active every iteration,
there are no atomics, and `acc` lives in a register. Push wins for personalised
PageRank and for the local algorithms of §6.4, where only a tiny frontier is
active. Serious engines (and every GPU implementation) switch between them based
on frontier size — the direction-optimising idea from BFS, applied to SpMV.

The **BSP / Pregel model** (Malewicz et al., SIGMOD 2010) is the distributed
version: "think like a vertex", supersteps separated by global barriers, messages
along edges. Its cost is exactly the barrier — a straggler partition stalls
everyone, and you cannot do Gauss–Seidel because updates within a superstep are
invisible to each other.

### 12.4 Partitioning a power-law graph

The thing that makes distributed graph processing hard is that a hash partition
of a power-law graph is catastrophically imbalanced.

```
   EDGE-CUT (partition vertices)
   ──────────────────────────────
   A hub with 40 million edges lands on one machine.
   That machine sends/receives 40M messages per
   superstep. Everyone waits.

   VERTEX-CUT (partition edges, replicate vertices)
   ────────────────────────────────────────────────
   The hub is split across k machines, each holding a
   share of its edges plus a replica of the vertex.
   Partial sums are combined once per superstep.
   Communication ∝ replication factor, not degree.
```

Vertex-cut is what PowerGraph introduced and what every modern engine uses. The
practical takeaway for someone sizing a job: **your runtime is set by the
highest-degree vertex's replication factor**, not by the average degree, and any
capacity plan built on `m/p` edges per machine will be wrong by the skew.

### 12.5 The 2026 tooling landscape

| Tool | Status *(Sept 2026)* | Use it when |
|---|---|---|
| SuiteSparse:GraphBLAS + LAGraph | 10.3.1 / 1.2.1, in SuiteSparse 7.12.2 (Feb 2026) | you want algorithms as semiring algebra, single node, C |
| cuGraph (CUDA-X) | RAPIDS rebranded to CUDA-X on 11 Aug 2026 | one or more GPUs, up to tens of billions of edges |
| nx-cugraph | GPU backend for NetworkX | you already wrote NetworkX code |
| Neo4j GDS | 2026.07 | the graph already lives in Neo4j |
| Spark GraphFrames | 0.11.0 (Apr 2026) | the data is already in Spark DataFrames |
| Apache Giraph | **retired** (Attic, Feb 2024) | never |

Notes that will save you a week:

- **GraphX is deprecated as of Spark 4.0.** GraphFrames is removing its dependency
  on it — GraphX is deprecated from GraphFrames at 1.0 and removed entirely at
  2.0, with algorithms being reimplemented DataFrame-natively *(as of the 0.11.0
  release, April 2026)*. Do not start new work on GraphX.
- **nx-cugraph is a zero-code-change accelerator.** Set
  `NX_CUGRAPH_AUTOCONFIG=True` and NetworkX dispatches supported algorithms to
  the GPU. Published figures include **101× on PageRank** (124 s → 1.22 s) and
  **70× on a 4-million-node US patent citation graph**. If your prototype is
  NetworkX and it is too slow, try this before rewriting anything.
- **Multi-GPU PageRank** on a DGX-2 has been reported ranking half a billion nodes
  over 16 billion links "in a few seconds", and the technique has been extended to
  multi-trillion-edge graphs on 2,048 GPUs (IEEE, 2022).
- **GraphBLAS is the sleeper.** PageRank in GraphBLAS is a few lines of semiring
  algebra, and the library handles push/pull switching, masking and parallelism
  for you. If you are writing C or C++ and want one dependency, this is it.

```
   THE DECISION LADDER — take the first rung that fits

   1. Fits in one machine's RAM (≲ 30 B edges)?
        → single node: GraphBLAS, or cuGraph on one GPU
   2. Fits across the GPUs of one box (≲ 100 B edges)?
        → multi-GPU cuGraph
   3. Bigger than that?
        → distributed BSP with vertex-cut partitioning
   ────────────────────────────────────────────────────
   Do not skip rungs. Step 3 costs an order of magnitude
   more operational effort than step 1 and is usually
   slower for anything that would have fit on step 1.
```

### 12.6 Incremental and streaming

Real graphs change continuously and you rarely want a full recompute. Three
approaches, in increasing order of effort:

1. **Recompute with a warm start.** Initialise power iteration from yesterday's
   vector instead of uniform. On a graph that changed by 1%, this typically cuts
   iterations by more than half, because you start inside the convergent region.
   Free; do this always.
2. **Local repair with push.** An edge insertion at `u` perturbs PPR only near
   `u`. Push a correction from `u` with the residual initialised to the delta —
   the same algorithm as §6.4, seeded differently. Bounded work per update.
3. **Maintain approximate PPR indexes.** There is a real literature on index
   maintenance for PPR on evolving graphs (see the ACM SIGMOD/PODS work on
   incremental index-update schemes for PPR). Worth it only if PPR is your
   product's serving path.

> **Java dev note.** The warm-start trick is the same instinct as keeping a
> `HikariCP` pool warm across deploys, or as an LSM-tree's incremental compaction:
> you already paid for state that is 99% still valid, so amortise it instead of
> discarding it. The failure mode is also the same — stale state that nobody
> invalidates. If node IDs are reassigned between runs, a warm start silently
> initialises from the wrong vector and converges to the right answer slowly while
> looking fine. Version your ID mapping.

---

## 13. Failure modes and debugging recipes

Ten things that go wrong, with the check that localises each.

**1. Scores sum to less than 1 and drift downward.**
Dangling nodes leaking (§5.8). Check: print `sum(r)` every iteration. If it
decays monotonically toward a constant below 1, you have not handled `outdeg=0`.
Fix: redistribute dangling mass through `v`.

**2. Every score equals `(1−d)/n`.**
You transposed wrong, or your adjacency is empty. Check: `sum(A) == m`. Then
check a single known node by hand: a node with one in-link from a node of
out-degree 2 should get `(1−d)/n + d·r_source/2` plus dangling share.

**3. PageRank ranks the wrong direction.**
The classic. You computed `S·r` instead of `Sᵀ·r`, so you ranked pages by who
they link *to*. Check with an asymmetric toy: a star where 100 nodes all point to
one hub. Correct PageRank puts the hub first by a wide margin. If it puts the
leaves first, transpose.

**4. Power iteration will not converge.**
`d` too close to 1, or you removed the teleport. Check: `d < 1` strictly, and
`sum(v) == 1`. Then print `‖r_t − r_{t−1}‖₁` per iteration — it should decay
geometrically with ratio around `|λ₂|`. If it oscillates with period 2, you have
a bipartite/periodic structure and no teleport.

**5. Spectral clustering returns one giant cluster and `k−1` singletons.**
Almost always a disconnected or near-disconnected similarity graph, or the
unnormalised Laplacian on power-law degrees. Check:

```
   compute the k+1 smallest eigenvalues of L_sym
   count how many are < 1e-10  →  that is your component count
   if it is > 1, the graph is disconnected: raise the kNN k,
   or cluster each component separately
```

**6. ARPACK raises "did not converge" or returns garbage.**
Asking for the *smallest* eigenvalues with `which='SM'` is numerically the worst
thing you can ask ARPACK to do, because Lanczos converges to extremal eigenvalues
of large magnitude first. Fix: use shift-invert (`sigma=0`, which internally
finds largest eigenvalues of `(L − σI)^(−1)`), or use LOBPCG, or compute the
largest eigenvalues of `2I − L_sym` and subtract. In `scipy`:

```
   scipy.sparse.linalg.eigsh(L, k=5, sigma=0, which='LM')
```

not `which='SM'`.

**7. The clustering changes between runs on identical input.**
Two independent causes, and you must distinguish them. (a) k-means initialisation
— fix the `random_state`, or use `k-means++` with more restarts. (b) **Degenerate
eigenvalues** — if `λ₂ = λ₃` (as in §9.4's ring, where both are 0.27793), the
individual eigenvectors are arbitrary within their subspace and *only the
subspace is well-defined*. Any code that treats "the second eigenvector" as a
canonical object is wrong. Check for near-equal eigenvalues before debugging
anything else.

**8. Embeddings from two runs have near-zero cosine similarity.**
Not a bug (§10.4). SGD embeddings are defined up to rotation. Never compare
vectors across training runs; compare downstream metrics, or Procrustes-align
first.

**9. Convergence stalls at ~1e-7 and never improves.**
Float32. The relative precision of `float32` is about `1.2e-7`, so an L1
tolerance below that is unreachable — the iteration is bouncing on rounding
noise. Either accept 1e-6, or switch the rank vector to `float64`. See
[Math 14 — Numerical Stability](../../Mathematics-and-Statistics/Part-2-Calculus-and-Optimization/14-Numerical-Stability-and-Precision.md).

**10. Personalised PageRank returns the same items for every seed.**
Degree bias (§7.6). Check: compute the Spearman correlation between your PPR
output and global PageRank. If it is above ~0.9, you are serving popularity.
Divide by degree and re-check.

**A five-minute sanity harness worth keeping in the repo:**

```
   TEST 1  star graph, 100 leaves → 1 hub
           assert rank[hub] is the maximum
   TEST 2  two disjoint triangles
           assert L has eigenvalue 0 with multiplicity 2
   TEST 3  symmetric graph with an automorphism
           assert symmetric nodes get IDENTICAL scores
           (exact equality, not approximate — symmetry is
            preserved exactly by power iteration)
   TEST 4  node with zero in-links
           assert score == (1-d)/n + d*dangling_mass/n
   TEST 5  after every iteration
           assert abs(sum(r) - 1.0) < 1e-9
```

Test 3 is the underrated one. Graph symmetries become exact symmetries of the
stationary vector, so any asymmetry in your output on a symmetric input is a bug
you can find in minutes rather than a numerical artefact you argue about for
days.

---

## 14. Why not the alternatives

**"Just use in-degree / follower count."** Trivially gameable, which is the
entire reason PageRank exists. Ten mutual-follow bots give each other in-degree
9; PageRank gives them nothing, because none of them receives mass from outside
the ring. If you are ranking anything an adversary cares about, degree is not a
metric, it is a target.

**"Use betweenness centrality — it measures actual flow."** It measures something
genuinely different and often more relevant (bridging, brokerage). It also costs
`O(V·E)` with Brandes's algorithm — on 235 million nodes and 3.1 billion edges
that is not a slow job, it is an impossible one. Approximate betweenness by
sampling sources is real and works; budget it as its own project, and note it
answers "who is a chokepoint", not "who is important".

**"Eigenvector centrality is simpler — no damping factor to justify."** True, and
it is the `d = 1` case, which means it has no existence guarantee on a directed
graph, collapses onto the dominant strongly connected component, and gives zero
to everything upstream of it. On an undirected connected graph it is fine and
PageRank is overkill. On a directed graph it is a trap. Katz centrality (`Σ β^k
A^k`) sits between the two and is a defensible choice when you want the "sum over
all walks" reading without the stochastic normalisation.

**"Louvain or Leiden instead of spectral clustering."** Usually correct at scale,
and this is the honest recommendation for graphs above a few million nodes:
modularity optimisation is near-linear, needs no eigensolver, and finds a
hierarchy for free. What you give up: (a) no `k`, you get whatever the resolution
parameter yields; (b) modularity has a **resolution limit** — it provably cannot
find communities below a size that scales with `√m`; (c) no continuous embedding
to feed downstream. Spectral clustering earns its cost when you need the
embedding, when `k` is known, or when you need the Cheeger guarantee.

**"Skip PPR, use vector similarity on embeddings."** Reasonable when you have good
embeddings and a working ANN index — see
[13 — HNSW](../Part-3-Search-and-Indexing/13-HNSW.md). Two things PPR gives you
that embeddings do not: it works with **no features at all** (the cold-start case
that motivated §1's incident 3), and it is **deterministic and explainable** —
you can show a user the actual paths. The strongest production systems run both
and blend.

**"Just use a GNN."** A GNN needs labels, a training pipeline, a feature store and
a serving stack. PageRank needs an edge list. Before you build the first, compute
the second and check how much of the gap it closes — as §11.4's callout argues,
often most of it. Reach for the GNN when propagation and representation genuinely
have to be learned together, not because graphs are fashionable.

**"An LLM can reason over the graph."** It can reason over a *description* of a
small neighbourhood, which is useful for explanation and triage. It cannot
compute a stationary distribution over 3 billion nodes, and a model that is right
97% of the time cannot make the statements this document's algorithms make:
`π` **is** the stationary distribution, the sweep cut's conductance **is** within
Cheeger's bound, the residual **is** the remaining error.

---

## 15. Summary: what you should now be able to explain

- [ ] Why `(A^k)[i][j]` counts length-`k` walks, and why that makes matrix
      algebra the natural language for global graph questions
- [ ] The Laplacian quadratic form `xᵀLx = ½ ΣΣ A_ij (x_i − x_j)²`, derived, and
      the three properties that fall straight out of it
- [ ] Why the multiplicity of eigenvalue 0 equals the component count, proved in
      four lines
- [ ] The Fiedler value as algebraic connectivity, its Rayleigh-quotient
      definition, and `λ₂ ≤ κ_vertex ≤ κ_edge`
- [ ] Conductance, the Cheeger inequality in both directions, and why it is the
      licence for every spectral method here
- [ ] Which Laplacian to use on a power-law graph, and the specific degenerate
      answer the unnormalised one gives
- [ ] That "has communities", "hard to cut", "mixes slowly" and "`λ₂` is small"
      are four phrasings of one fact
- [ ] PageRank derived as damped importance flow **and** as a stationary
      distribution, and why the second derivation is the one that proves
      convergence
- [ ] The three structural failures — dangling nodes, rank sinks, periodicity —
      and why teleportation fixes all three at once by making `G` strictly
      positive
- [ ] The matrix-free iteration you would actually write, including the dangling
      correction, and its `O(m + n)` cost
- [ ] `|λ₂(G)| ≤ d`, why iteration count is therefore independent of graph size,
      and why the observed rate is usually better than the bound
- [ ] The damping factor read three ways: hop horizon `1/(1−d)`, convergence
      rate, and cluster bill — and a worked case where `d` reorders the results
- [ ] Three dangling-node policies, the mass-decay signature of the wrong one,
      and why two thirds of a real web graph is dangling
- [ ] PageRank as a sparse linear solve, and the Neumann series reading as a
      discounted sum over all walks
- [ ] Forward push, its `1/(εα)` work bound, and why that bound being independent
      of `n` is what makes PPR a serving-time algorithm
- [ ] Personalised PageRank, its linearity in the teleport vector, and the hub
      decomposition that linearity buys
- [ ] Pixie's four production numbers and the three design decisions behind them
- [ ] The degree-bias failure of raw PPR recommendations and its one-line fix
- [ ] HITS as the rank-1 SVD of the adjacency matrix, its `(σ₂/σ₁)²` convergence,
      and the zero-collapse that teleportation would have prevented
- [ ] Why PageRank beat HITS on three engineering grounds, and what SALSA changed
- [ ] Spectral clustering as seven concrete steps, with the NCut relaxation and
      the rounding that follows
- [ ] The eigengap heuristic, worked on a graph where it gives the right `k`, and
      why degenerate eigenvalues make individual eigenvectors meaningless
- [ ] Why the similarity graph, not the eigensolver, decides the answer
- [ ] DeepWalk and node2vec as walks fed to skip-gram, the `p`/`q` knobs as
      structural-equivalence versus homophily, and node2vec's `Σ deg(v)` memory
      bill
- [ ] That these are implicit factorisations of a Laplacian-derived matrix
      (Qiu et al., WSDM 2018) — the sentence that makes §10 and §4 one topic
- [ ] Why embeddings from two runs are not comparable, and what to do instead
- [ ] A GCN layer as a learned low-pass filter on the graph spectrum, and
      over-smoothing as unwanted power iteration at rate `|λ₂(Â)|^L`
- [ ] APPNP as teleportation inside a neural network, and PPRGo as §6.4 inside
      APPNP
- [ ] Why SpMV is bandwidth-bound at ~0.17 flop/byte, and the arithmetic that
      says a 3.1-billion-edge PageRank is under a minute on one machine
- [ ] Push versus pull, when each wins, and why BSP forbids Gauss–Seidel
- [ ] Vertex-cut versus edge-cut partitioning, and why the max-degree vertex sets
      your distributed runtime
- [ ] The 2026 tooling landscape: GraphX deprecated, Giraph retired, GraphBLAS
      and cuGraph ascendant, nx-cugraph as the zero-effort accelerator
- [ ] The five-test sanity harness, especially why exact symmetry preservation is
      the fastest bug-finder you have

**Next up in this part** — the graph-analytics document, which takes these same
matrices and asks about *community structure* rather than *node importance*:
modularity and its resolution limit, Louvain and Leiden (and exactly which
Louvain defect Leiden fixes), label propagation, connected components at scale,
and the BSP execution model these all share. It is the counterpart to section 9:
where spectral clustering computes a global embedding and cuts it, those methods
optimise a local objective greedily and scale further. Pick it up from the suite
index: [00-README-and-Learning-Path](../00-README-and-Learning-Path.md).

### Primary sources worth reading in the original

- Page, Brin, Motwani, Winograd (1998), *The PageRank Citation Ranking: Bringing
  Order to the Web* — Stanford technical report. Patent US 6,285,999, granted
  September 2001, has expired; the algorithm is unencumbered.
- Fiedler (1973), *Algebraic connectivity of graphs* — where `λ₂` gets its name.
- Kleinberg (1999), *Authoritative Sources in a Hyperlinked Environment* — HITS.
- Lempel and Moran (2000), *SALSA: The Stochastic Approach for Link-Structure
  Analysis*.
- Shi and Malik (2000), *Normalized Cuts and Image Segmentation*; Ng, Jordan and
  Weiss (2001), *On Spectral Clustering*; von Luxburg (2007), *A Tutorial on
  Spectral Clustering* — read the tutorial first.
- Jeh and Widom (2003), *Scaling Personalized Web Search*; Haveliwala (2002),
  *Topic-Sensitive PageRank*; Haveliwala and Kamvar (2003), *The Second
  Eigenvalue of the Google Matrix*.
- Andersen, Chung and Lang (2006), *Local Graph Partitioning using PageRank
  Vectors* — the push algorithm and the sweep guarantee.
- Perozzi et al. (2014), *DeepWalk*; Grover and Leskovec (2016), *node2vec*;
  Qiu et al. (2018), *Network Embedding as Matrix Factorization*.
- Eksombatchai et al. (2018), *Pixie*; Ying et al. (2018), *PinSage*; Gupta et
  al. (2013), *WTF: The Who To Follow Service at Twitter*.
- Malewicz et al. (2010), *Pregel*; Boldi and Vigna (2004), *The WebGraph
  Framework*.
