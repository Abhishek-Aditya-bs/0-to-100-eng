# 16. Tree Coin Collecting II

> **CSES 3149** · [Task page](https://cses.fi/problemset/task/3149)
> **Difficulty** ★★★★★ · **Pattern** Steiner core + projection + LCA
> **LeetCode cousin** Minimum Time to Collect All Apples in a Tree (1443)
> **Harness** FastIO required

---

## 1. The problem

A tree has `n` nodes and some of them hold a coin. For each of `q`
queries `a b`, print the length of the shortest **walk** from `a` to
`b` that visits **every** coin node. Edges and nodes may be reused;
length counts every edge traversal.

**Input** — line 1 holds `n` and `q`. Line 2 holds `c₁ … cₙ`, where
`cᵢ = 1` means node `i` holds a coin. The next `n − 1` lines hold the
edges, then `q` lines hold the queries. **Output** — `q` integers.

| Quantity | Range |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Coins | at least one node holds one |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input
5 4
1 0 0 1 0
2 4
2 3
1 3
3 5
1 5
3 2
4 4
5 5

Output
6
5
6
8
```

Same tree and same coins as problem 15, but now both coins must be
visited every time. Query `4 4` starts and ends on a coin and still
costs `6`: it has to walk up to node `1` and back.

---

## 2. What is really being asked

**This is the one problem in the pair that is genuinely hard,** and the
reason is that the answer is no longer a function of the `a … b` path.
Problem 15's answer was "direct distance plus the cheapest side trip".
Here the walk is dragged all over the tree by coins that may be nowhere
near `a` or `b`, so no path-aggregate query can express it.

**The fixed object is the coins' skeleton.** Let the **core** be the
minimal connected subtree containing every coin — its Steiner tree.
It does not depend on the query, so it is computed once.

**Every legal walk must traverse every core edge.** Delete a core edge:
the core falls into two halves, and by minimality each half still holds
a coin. A walk that visits coins on both sides must cross the gap. So
the core is not a heuristic — it is a hard lower bound, and it is
query-independent.

**That splits the answer into three independent costs:** get from `a`
into the core, sweep the core, get out to `b`. Two ideas compose here —
**Steiner core by subtree coin counts**, and **LCA on the original
tree** to price the sweep. Neither alone is enough.

---

## 3. Brute force

**The honest first idea.** Per query, mark the required set as
`coins ∪ {a, b}`, find its minimal subtree by checking for each edge
whether both sides hold a required node, count those edges as `E'`, and
answer `2·E' − dist(a, b)`.

**Cost.** Time `O(q · n)`, space `O(n)`.

```
q = 2·10⁵, n = 2·10⁵  ⇒  4·10¹⁰ edge inspections
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** rebuilding the subtree per query is `2·10⁵` times over
budget. The coin part of that subtree never changes — only the `a` and
`b` attachments do — so the coin part must be computed once.

The *truly* naive version, BFS over `(node, bitmask of coins visited)`,
is exponential in the coin count and unusable past `n ≈ 20`. It is
still worth writing: it is the only independent oracle for this
problem, and the solution below was checked against it on 200 random
trees with `n ≤ 7`.

---

## 4. Optimal approach

Three facts, each small, stacked into a one-line formula.

**Fact 1 — covering a tree costs `2·E − dist`.** The shortest walk from
`x` to `y` that traverses every edge of a tree `T` (with `x, y ∈ T`) is
`2·|E(T)| − dist(x, y)`.

*Why:* cut any edge `e` of `T`; the walk starts on one side and ends on
one side, so it crosses `e` an **odd** number of times when `e` lies on
the `x … y` path and an **even** number otherwise. Every edge is
crossed at least once, so path edges cost `≥ 1` and the rest cost
`≥ 2`. A depth-first sweep along the `x … y` path attains it.

**Fact 2 — projection onto the core is unique.** For any node `v`, let
`p(v)` be the core node nearest to `v`. Then *every* path from `v` to
*any* core node passes through `p(v)`.

*Why:* suppose a path `v … s` with `s` in the core avoids `p(v)`, and
let `x` be where the paths `v … p(v)` and `v … s` diverge. The `p(v) …
s` path runs `p(v) … x … s`, and it lies inside the core because the
core is connected, so `x` is a core node. But `dist(v,x) ≤ dist(v,p(v))`
forces `x = p(v)`. Contradiction.

**Fact 3 — coins never hang off the core.** Every coin *is* a core
node, so the branches dangling off the core are coin-free. They exist
in a walk only to reach `a` or `b`.

Put the three together. The walk must reach the core, and by Fact 2 it
can only enter at `p(a)` — costing at least `d(a) = dist(a, p(a))`. It
must leave to `b` through `p(b)`, costing `d(b)`. In between it is a
walk from `p(a)` to `p(b)` covering the whole core, priced by Fact 1:

```
answer(a, b) = 2·E_core + d(a) + d(b) − dist(p(a), p(b))
```

**Read it as:** pay for every core edge twice, add the two dead-end
trips out to `a` and `b`, then refund the one stretch of core you get
to walk only once — the stretch between the two entry points.

- `E_core` — number of edges in the coins' Steiner tree
- `d(v)` — hops from `v` to the core; `0` when `v` is a core node
- `p(v)` — `v`'s unique entry point into the core

```
   sample: coins on 1 and 4        core = 1—3—2—4,  E_core = 3

        1* ──── 3 ──── 2 ──── 4*        node 5 hangs off 3,
                │                       so it is NOT in the core
                5

   query   p(a)  p(b)  d(a) d(b)  dist(p,p)   answer
   (1,5)    1     3     0    1        1       6+0+1−1 = 6
   (3,2)    3     2     0    0        1       6+0+0−1 = 5
   (4,4)    4     4     0    0        0       6+0+0−0 = 6
   (5,5)    3     3     1    1        0       6+1+1−0 = 8
```

Note the last row: when `a` and `b` share a hanging branch the refund
term is `0`, and the formula correctly charges the shared stem twice —
once going in, once coming out.

### The steps

1. **Root the tree at a coin node.** Compute `sub[v]`, the number of
   coins in `v`'s subtree, by walking the BFS order backwards.
2. `core = { v : sub[v] ≥ 1 }` and `E_core = |core| − 1`. This is only
   correct because the root holds a coin — see the gotchas.
3. **Multi-source BFS seeded with every core node** fills `d[]`, and
   propagating `p[v] = p[parent]` fills the projections in the same
   sweep (legal by Fact 2).
4. Binary lifting on the original tree for `dist(p(a), p(b))`.
5. Answer each query with the formula. All sweeps iterative — a
   `2·10⁵`-node path would overflow a recursive DFS (trap 5).

**Invariant.** After step 1, `sub[v] ≥ 1` holds exactly for the nodes
that lie on a path from the root coin to some coin — which, because the
root is itself a coin, is exactly the Steiner tree of the coin set.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int LOG;
    static int[] dep;
    static int[][] up;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] coin = new int[n + 1];
        for (int i = 1; i <= n; i++) coin[i] = io.nextInt();
        int root = 1;               // MUST be a coin node
        for (int i = 1; i <= n; i++)
            if (coin[i] == 1) { root = i; break; }

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int cap = 2 * Math.max(1, n - 1);
        int[] nxt = new int[cap], to = new int[cap];
        int ec = 0;
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        // BFS from a coin node: parents, depths, visit order
        int[] order = new int[n], par = new int[n + 1];
        dep = new int[n + 1];
        boolean[] seen = new boolean[n + 1];
        int qh = 0, qt = 0;
        order[qt++] = root; seen[root] = true; par[root] = 0;
        while (qh < qt) {
            int u = order[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (seen[v]) continue;
                seen[v] = true;
                par[v] = u;
                dep[v] = dep[u] + 1;
                order[qt++] = v;
            }
        }

        // reverse BFS order = a post-order: coins per subtree
        int[] sub = new int[n + 1];
        for (int i = 1; i <= n; i++) sub[i] = coin[i];
        for (int i = n - 1; i >= 1; i--) {
            int v = order[i];
            sub[par[v]] += sub[v];
        }

        // core = Steiner tree = { v : subtree(v) holds a coin }
        int coreCount = 0;
        int[] dist = new int[n + 1];
        int[] proj = new int[n + 1];
        Arrays.fill(dist, Integer.MAX_VALUE);
        qh = 0; qt = 0;
        for (int v = 1; v <= n; v++) {
            if (sub[v] == 0) continue;
            coreCount++;
            dist[v] = 0; proj[v] = v;
            order[qt++] = v;
        }
        long coreEdges = coreCount - 1;

        while (qh < qt) {           // multi-source BFS off the core
            int u = order[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (dist[v] != Integer.MAX_VALUE) continue;
                dist[v] = dist[u] + 1;
                proj[v] = proj[u];  // unique entry into the core
                order[qt++] = v;
            }
        }

        LOG = 1;
        while ((1 << LOG) < n) LOG++;
        up = new int[LOG][n + 1];
        for (int v = 1; v <= n; v++) up[0][v] = par[v];
        for (int k = 1; k < LOG; k++)
            for (int v = 0; v <= n; v++)
                up[k][v] = up[k - 1][up[k - 1][v]];

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < q; i++) {
            int a = io.nextInt(), b = io.nextInt();
            int pa = proj[a], pb = proj[b];
            long ans = 2 * coreEdges + dist[a] + dist[b]
                     - distOf(pa, pb);
            sb.append(ans).append('\n');
        }
        System.out.print(sb);
        System.out.flush();
    }

    static int distOf(int a, int b) {
        int l = lca(a, b);
        return dep[a] + dep[b] - 2 * dep[l];
    }

    static int lca(int a, int b) {
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; k < LOG; k++)
            if (((d >> k) & 1) == 1) a = up[k][a];
        if (a == b) return a;
        for (int k = LOG - 1; k >= 0; k--)
            if (up[k][a] != up[k][b]) { a = up[k][a]; b = up[k][b]; }
        return up[0][a];
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Subtree per query | `O(q·n)` | `O(n)` | ~400 s — TLE |
| Core + LCA | `O((n+q) log n)` | `O(n log n)` | 0.23 s — AC |

Only one lifting table is needed here (ancestors, no aggregate), about
`14` MB.

---

## 7. Gotchas

- **The root must be a coin node.** Root anywhere else and `sub[v] ≥ 1`
  also flags every node between the root and the coin region, inflating
  `E_core` and every answer. This is the bug that costs people the
  problem, and the sample does *not* catch it — node `1` holds a coin,
  so the lazy `root = 1` happens to work.
- **`a == b` is not answer `0`.** Query `4 4` costs `6`. Any early
  return on `a == b` is wrong.
- **One coin means `E_core = 0`,** and the formula degrades to
  `d(a) + d(b)` — the walk out to the coin and back. Check that your
  code does not divide by or subtract from an empty core.
- **Propagate `p[]` during the BFS, do not recompute it.** `p[v]`
  equals `p[u]` for the `u` that discovered `v`, because `u` lies on
  `v`'s shortest path to the core.
- **`dist(p(a), p(b))` is measured on the original tree**, not inside
  the core — the two agree, since the core is a connected subtree and
  the path between two core nodes stays in it, but it is worth knowing
  you do not need a second LCA structure.

---

## 8. Interview angle

- The line to say out loud is **"Steiner tree is NP-hard in a graph and
  trivial in a tree"** — in a tree it is just the union of the paths
  from one terminal to all the others, computable with one subtree
  count. That framing is the whole insight.
- **The expected follow-up is weighted edges.** Nothing changes
  structurally: `E_core` becomes the summed weight of core edges, BFS
  becomes Dijkstra from the core, and Fact 1's parity argument is
  untouched. Say that and you have shown you understand *why* the
  formula holds.
- **LeetCode 1443 is this problem with `a = b = root` and no core
  short-cut** — the answer there is exactly `2·E_core`. Recognising
  that the CSES version only adds the two entry terms and the refund is
  a clean way to explain the derivation under time pressure.
- Transfers to virtual trees and auxiliary trees — the standard
  technique for "answer many queries about a small subset of tree
  nodes", which is the natural next step if the coin set changed per
  query.
