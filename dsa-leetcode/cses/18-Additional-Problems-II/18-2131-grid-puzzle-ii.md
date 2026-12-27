# 18. Grid Puzzle II

> **CSES 2131** · [Task page](https://cses.fi/problemset/task/2131)
> **Difficulty** ★★★★☆ · **Pattern** Min-cost max-flow (transportation)
> **LeetCode cousin** none — pure CP; nearest is Connect Two Groups (1595)
> **Harness** BufferedReader is fine

## 1. The problem

Every square of an `n × n` grid holds `c_ij` coins. Choose squares so
that row `i` contains exactly `a_i` chosen squares and column `j`
contains exactly `b_j` chosen squares, **maximising the coins you
collect**. Print that maximum `k`, then the grid as `X` / `.`. If the
counts cannot be met at all, print only `-1`.

**Input.** `n`; then `a_1 … a_n`; then `b_1 … b_n`; then `n` rows of
`n` values `c_ij`. The sums of `a` and `b` are guaranteed equal.

| Symbol | Meaning | Range |
|---|---|---|
| `n` | grid side | `1 ≤ n ≤ 50` |
| `a_i`, `b_j` | required counts | `0 ≤ a_i, b_j ≤ n` |
| `c_ij` | coins on a square | `0 ≤ c_ij ≤ 1000` |

**Example**

```
Input             Output
5                 32
0 1 3 2 0         .....
1 2 2 0 1         ..X..
2 5 1 5 1         .XX.X
0 2 5 1 2         XX...
3 8 9 3 5         .....
1 4 3 7 3
0 3 6 2 8
```

The chosen squares hold `5` (row 2), `8 + 9 + 5` (row 3) and `1 + 4`
(row 4), which is `32` — and the row and column counts match `a` and
`b` exactly.

## 2. What is really being asked

**Grid Puzzle I asked "does a grid exist". This one asks "which of the
many grids is best", and that single word destroys the greedy.** The
Gale–Ryser construction from file 17 produces *a* valid grid, and there
is no way to steer it toward value: it commits to the columns with the
largest residual demand, which has nothing to do with coins.

**The object is a transportation problem.** Rows are supplies of size
`a_i`, columns are demands of size `b_j`, and shipping one unit along
`(i, j)` earns `c_ij`. The one non-classical wrinkle is that each
`(i, j)` can carry **at most one unit** — a square is chosen or not, it
cannot be chosen twice. That is exactly a capacity of `1` on the middle
edges of a flow network.

**Fixed flow makes it easy.** The total shipped is forced to be
`Σ a_i`, so "maximum coins" and "minimum cost" are the same objective
under a sign flip. Run **min-cost max-flow**; if the max flow falls
short of `Σ a_i` the counts are unrealisable and the answer is `-1` —
which folds Grid Puzzle I's feasibility test into the same run.

## 3. Brute force

**The honest first idea.** Enumerate every subset of squares and keep
the valid ones.

**Cost.** Time `O(2^(n²) · n²)`, space `O(n²)`.

```
n = 50  ⇒  2^2500 subsets
Java does ~10⁸ simple ops/s  ⇒  the number has 753 digits
```

**The greedy everybody tries.** Sort the squares by `c_ij` descending
and take each one whose row and column still have room. Smallest
counterexample, `n = 2`, `a = b = (1, 1)`:

```
c = | 10   9 |      greedy takes 10, then row 2 is forced
    |  9   0 |      onto the 0        →  total 10
                    optimum is 9 + 9  →  total 18
```

The greedy has no way to pay a little now to unlock a lot later. That
"undo a past decision" is precisely what a residual edge in a flow
network buys you.

**The near-miss.** Clone row `i` into `a_i` copies and run Hungarian
on the resulting assignment matrix. Correct, but the matrix reaches
`2500 × 2500` and Hungarian is `O(V³)` — about `1.5·10¹⁰` operations,
and it throws away the structure that makes flow cheap.

## 4. Optimal approach

Build one network and run min-cost max-flow.

```
             cap a_i          cap 1              cap b_j
             cost 0           cost 1000-c_ij     cost 0
  ┌─────┐            ┌───────┐           ┌───────┐         ┌──────┐
  │ src │ ─────────▶ │ row i │ ────────▶ │ col j │ ──────▶ │ sink │
  └─────┘            └───────┘           └───────┘         └──────┘
     n edges          n·n edges            n edges

  V = 2n + 2 = 102        E = n² + 2n = 2600     F = Σ a_i ≤ 2500
```

**Read it as:** the source hands each row its quota, each square is a
one-unit pipe priced by how many coins it *wastes*, and each column
drains exactly its quota.

- `F` — the total flow, forced to equal `Σ a_i`
- `1000 − c_ij` — the "regret" of using that square

**Why `1000 − c_ij` and not `−c_ij`.** The flow value is fixed at `F`,
so

```
Σ (1000 − c_ij)  =  1000·F  −  Σ c_ij
```

**Read it as:** minimising regret and maximising coins are the same
problem, because the `1000·F` term is a constant.

- and every edge cost is now `≥ 0`, so the first Dijkstra runs with
  zero potentials and you never need a Bellman–Ford warm-up

**The algorithm — successive shortest paths.** Until the flow reaches
`F`: find the cheapest source→sink path in the residual graph, push the
bottleneck along it, and update the Johnson potentials
`pot[v] += dist[v]`. Potentials are mandatory because residual edges
carry **negative** cost and Dijkstra needs the reduced costs
`cost + pot[u] − pot[v]` to stay non-negative.

With `V = 102` a dense `O(V²)` Dijkstra beats a heap: no boxing, no
`PriorityQueue` (toolkit trap 7), and the per-round cost is
`V² + E ≈ 15 600`.

Steps: build the three edge layers, remembering each square's edge id;
run successive shortest paths until none exists; if the flow is below
`Σ a_i` print `-1`; otherwise a square is chosen exactly when its
forward edge is saturated (`cap == 0`), so sum those `c_ij` for `k`.

**Invariant.** After every augmentation the flow is a *minimum-cost*
flow of its own value — that is the successive-shortest-path theorem,
and it is why stopping at `F` gives the optimum rather than merely a
feasible answer.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;
import java.util.Arrays;

public class Main {

    static int[] head, nxt, to, cap, cst;
    static int ec = 0;

    static void add(int u, int v, int c, int w) {
        to[ec] = v; cap[ec] = c; cst[ec] = w;
        nxt[ec] = head[u]; head[u] = ec++;
        to[ec] = u; cap[ec] = 0; cst[ec] = -w;   // reverse is e ^ 1
        nxt[ec] = head[v]; head[v] = ec++;
    }

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(
                new BufferedReader(new InputStreamReader(System.in)));
        in.nextToken();
        int n = (int) in.nval;
        int[] a = new int[n], b = new int[n];
        for (int i = 0; i < n; i++) {
            in.nextToken(); a[i] = (int) in.nval;
        }
        for (int j = 0; j < n; j++) {
            in.nextToken(); b[j] = (int) in.nval;
        }
        int[][] c = new int[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                in.nextToken(); c[i][j] = (int) in.nval;
            }

        int V = 2 * n + 2, s = 2 * n, t = 2 * n + 1;
        head = new int[V];
        Arrays.fill(head, -1);
        int m = 2 * (n * n + 2 * n);
        nxt = new int[m]; to = new int[m];
        cap = new int[m]; cst = new int[m];
        int need = 0;
        for (int i = 0; i < n; i++) {
            add(s, i, a[i], 0); need += a[i];
        }
        for (int j = 0; j < n; j++) add(n + j, t, b[j], 0);
        int[][] eid = new int[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                eid[i][j] = ec;
                add(i, n + j, 1, 1000 - c[i][j]);   // cost >= 0
            }

        final long INF = Long.MAX_VALUE / 4;
        long[] pot = new long[V], dist = new long[V];
        int[] pre = new int[V];
        boolean[] done = new boolean[V];
        int flow = 0;
        while (flow < need) {
            Arrays.fill(dist, INF);
            Arrays.fill(done, false);
            dist[s] = 0;
            for (int it = 0; it < V; it++) {      // dense Dijkstra
                int u = -1;
                for (int v = 0; v < V; v++)
                    if (!done[v] && dist[v] < INF
                            && (u < 0 || dist[v] < dist[u])) u = v;
                if (u < 0) break;
                done[u] = true;
                for (int e = head[u]; e != -1; e = nxt[e]) {
                    if (cap[e] <= 0) continue;
                    int v = to[e];
                    long w = dist[u] + cst[e] + pot[u] - pot[v];
                    if (w < dist[v]) { dist[v] = w; pre[v] = e; }
                }
            }
            if (dist[t] >= INF) break;            // no more flow
            for (int v = 0; v < V; v++)
                pot[v] += (dist[v] >= INF ? dist[t] : dist[v]);
            int push = Integer.MAX_VALUE;
            for (int v = t; v != s; v = to[pre[v] ^ 1])
                push = Math.min(push, cap[pre[v]]);
            for (int v = t; v != s; v = to[pre[v] ^ 1]) {
                cap[pre[v]] -= push;
                cap[pre[v] ^ 1] += push;
            }
            flow += push;
        }
        if (flow < need) { System.out.println(-1); return; }

        long total = 0;
        char[] row = new char[n];
        StringBuilder sb = new StringBuilder();
        StringBuilder grid = new StringBuilder();
        for (int i = 0; i < n; i++) {
            Arrays.fill(row, '.');
            for (int j = 0; j < n; j++)
                if (cap[eid[i][j]] == 0) {
                    row[j] = 'X'; total += c[i][j];
                }
            grid.append(row).append('\n');
        }
        sb.append(total).append('\n').append(grid);
        System.out.print(sb);
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 50 |
|---|---|---|---|
| All subsets of squares | `O(2^(n²)·n²)` | `O(n²)` | 753-digit count |
| Value-greedy on sorted cells | `O(n² log n)` | `O(n²)` | fast and **wrong** |
| Hungarian on split rows | `O((n²)³)` ≈ `10¹⁰` | `O(n⁴)` | TLE |
| MCMF, dense Dijkstra | `O(F·(V²+E))` ≈ `4·10⁷` | `O(n²)` | ~170 ms, AC |

## 7. Gotchas

- **Capacity `1`, not infinity, on the row→column edges.** With an
  infinite cap the flow happily "chooses" a square twice and you get a
  larger, meaningless `k`.
- **Equal sums do not mean feasible.** The statement guarantees
  `Σ a = Σ b`, but `a = (2, 0)`, `b = (1, 1)` with `n = 2` still has no
  grid. Only "did the flow reach `Σ a_i`?" decides `-1`.
- **Potentials are not optional.** Costs start non-negative, but the
  moment you augment, the reverse edges carry `−(1000 − c_ij)`. Without
  `pot[]` Dijkstra silently returns a non-shortest path and `k` comes
  out low.
- **`e ^ 1` only pairs correctly if every edge is added with its
  reverse and the counter starts at `0`.** One stray single insertion
  shifts the parity and corrupts the graph.
- **Output order is `k` first, then `n` grid lines** — and just `-1`,
  with no grid, when infeasible. Ties mean several grids reach the same
  `k`; the judge accepts any of them.

## 8. Interview angle

- Score the point by **naming it**: "supplies, demands, unit capacity
  per cell — this is a transportation problem, so min-cost max-flow."
  Then draw the four-layer network before writing a line.
- The expected follow-up is **"why not the Hungarian algorithm?"**
  Because rows are not single units: you would clone row `i` into `a_i`
  copies and pay `O((n²)³)`. Flow keeps the compression.
- Second follow-up: **"what if the row counts were *at most* `a_i`
  rather than exactly?"** Then stop augmenting as soon as the cheapest
  path costs more than `1000` — each further unit would lose coins.
  Same code, one extra break.
- Worth knowing: the constraint matrix here is **totally unimodular**,
  so the LP relaxation is already integral — the theoretical reason the
  flow answer is optimal over integer grids.
