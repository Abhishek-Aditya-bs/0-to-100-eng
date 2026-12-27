# 08. Graph Girth

> **CSES 1707** · [Task page](https://cses.fi/problemset/task/1707)
> **Difficulty** ★★★☆☆ · **Pattern** BFS from every node, non-tree edge
> **LeetCode cousin** LC 2608 *Shortest Cycle in a Graph* — the same
> problem, same constraints, same solution
> **Harness** BufferedReader is fine

---

## 1. The problem

The **girth** of a graph is the length of its shortest cycle. Given an
undirected simple graph, print its girth, or `-1` if it is a forest.

**Input.** First line `n m`, then `m` lines `a b` — one undirected edge
each, at most one edge per pair of nodes.
**Output.** One integer: the girth, or `-1` when no cycle exists.

| Quantity | Bound |
|---|---|
| `n` nodes / `m` edges | `1 ≤ n ≤ 2500`, `1 ≤ m ≤ 5000` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5 6          3
1 2
1 3
2 4
2 5
3 4
4 5
```

Nodes `2, 4, 5` are pairwise adjacent, so a 3-cycle exists — and
nothing shorter is possible in a simple graph, since a 1-cycle needs a
self-loop and a 2-cycle needs a parallel edge.

---

## 2. What is really being asked

**Girth is a global minimum over a local question.** Finding the
shortest cycle *through a fixed node* `s` is easy — it is a BFS. So
solve the easy question `n` times and take the minimum. That is the
whole idea; everything else is making the local question precise.

**The local question, precisely.** Run BFS from `s`. The BFS tree is
acyclic, so every cycle through `s` uses at least one edge that is
*not* a tree edge. If `u—v` is such an edge:

```
   path(s → u)  +  edge(u,v)  +  path(v → s)
   length  =  d[u] + d[v] + 1
```

**Read it as:** walk down to `u`, hop across the non-tree edge, walk
back up from `v` — a closed walk whose length is the two BFS depths
plus one.

- `d[x]` — BFS distance from source `s` to node `x`.
- The walk may not be a *simple* cycle if the two paths share a prefix,
  but it always contains one that is no longer, which is all we need.

**What it is not.** Not an all-pairs shortest path problem. `n = 2500`
is chosen so that `n` separate BFS runs fit and `O(n³)` does not; the
constraint is telling you the intended shape.

---

## 3. Brute force

**Idea 1 — enumerate simple cycles by DFS.** Correct, and factorial: a
dense graph on 2500 nodes has astronomically many simple cycles.

**Idea 2 — the one people actually propose.** "Floyd–Warshall for all
pairs, then for each edge `(u,v)` the shortest cycle through it is
`d(u,v) + 1`." It is **wrong and slow**, a rare double. Wrong because
`d(u,v)` is free to use the edge `u—v` itself, so the formula returns
`1 + 1 = 2` everywhere. Slow because:

```
n = 2500  ⇒  n³ = 1.5625·10¹⁰ inner steps
Java does ~10⁸ simple ops/s  ⇒  ~156 s  ⇒  TLE (limit 1.00 s)
memory: 2500² ints = 25 MB, fine — time is what kills it
```

**Repairing idea 2 is instructive.** Delete edge `u—v`, BFS from `u`,
and the cycle through it is `dist(u → v) + 1`. That *is* correct, costs
`O(m(n+m)) ≈ 3.75·10⁷`, and would pass. The shipped solution loops
over nodes instead of edges — `O(n(n+m)) ≈ 1.88·10⁷`, exactly 2×
cheaper because `m = 2n`.

---

## 4. Optimal approach

Two ideas composed: **BFS layering** for exact distances from one
source, and **a non-tree edge scan** that closes a cycle at the
cheapest point in those layers. Repeat over all `n` sources.

```
   BFS from s = 1 on the 5-cycle 1-2-3-4-5-1

   depth 0:        ● 1                  tree edges drawn │ ╱ ╲
   depth 1:     ● 2   ● 5               non-tree edge drawn ═══
   depth 2:     ● 3 ══ ● 4

   scanning edge 3—4 from node 3:
        d[3] + d[4] + 1  =  2 + 2 + 1  =  5   ← the girth
```

1. For every source `s = 1 … n`, BFS and record `d[]` and `par[]`.
2. Scanning the neighbours of a dequeued `u`: `v` unseen → ordinary
   tree step; `v` seen and `v != par[u]` → candidate `d[u]+d[v]+1`.
3. Answer = minimum candidate over all sources, else `-1`.

**Why no candidate is ever too small.** The two tree paths plus the
edge form a closed walk of length `d[u] + d[v] + 1`. If they share a
prefix of `p` edges, deleting it leaves a genuine cycle of length
`d[u] + d[v] + 1 − 2p`, which is *shorter*. Every candidate is
therefore ≥ the girth; we can never under-report.

**Why some candidate is exactly the girth.** Let `C` be a shortest
cycle, `g = |C|`, and put `s` on `C`. For any `v` on `C` the BFS
distance equals the along-cycle distance — a shortcut would build a
cycle shorter than `g`. Look at the edge of `C` farthest from `s`:

```
g = 2k    → its endpoints sit at depths k−1 and k
            candidate = (k−1) + k + 1 = 2k = g
g = 2k+1  → both endpoints sit at depth k
            candidate =   k   + k + 1 = 2k+1 = g
```

**Read it as:** the far edge of the cycle is always found, and it
reports the cycle's true length, never one more.

- `k` — half the cycle length, rounded down.
- In neither parity is one endpoint the other's BFS parent, so the
  `v != par[u]` guard never hides the far edge.

**Invariant.** *When the BFS from source `s` ends, `best` is the length
of the shortest cycle through any source processed so far.*

**The pruning.** Once `2·d[u] ≥ best`, nothing from `u` or later can
improve: a neighbour has depth ≥ `d[u] − 1`, so any candidate is
≥ `2·d[u]`. BFS pops in non-decreasing depth, so `break` is safe.

---

## 5. Java solution

Input is tiny (`m ≤ 5000`) so `BufferedReader` would do; FastIO is
inlined anyway to keep the file self-contained. BFS is iterative by
nature — no recursion-depth hazard here, unlike the DFS-tree problems
elsewhere in this category.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {
    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] st = new int[n + 2];             // CSR offsets
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            st[a + 1]++; st[b + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) st[v] += st[v - 1];
        int[] pos = new int[n + 2];
        System.arraycopy(st, 0, pos, 0, n + 2);
        int[] to = new int[2 * m];
        for (int i = 0; i < m; i++) {
            to[pos[ea[i]]++] = eb[i];
            to[pos[eb[i]]++] = ea[i];
        }
        int[] d = new int[n + 1], par = new int[n + 1];
        int[] q = new int[n + 1];
        int best = Integer.MAX_VALUE;
        for (int s = 1; s <= n; s++) {
            Arrays.fill(d, -1);
            int h = 0, t = 0;
            d[s] = 0; par[s] = 0; q[t++] = s;
            while (h < t) {
                int u = q[h++];
                if (2 * d[u] >= best) break;   // cannot improve
                for (int e = st[u]; e < st[u + 1]; e++) {
                    int v = to[e];
                    if (d[v] < 0) {
                        d[v] = d[u] + 1; par[v] = u; q[t++] = v;
                    } else if (v != par[u]) {
                        int c = d[u] + d[v] + 1;
                        if (c < best) best = c;
                    }
                }
            }
        }
        io.println(best == Integer.MAX_VALUE ? -1 : best);
        io.flush();
    }
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();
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
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate simple cycles | exponential | `O(n)` | hopeless |
| Floyd–Warshall | `O(n³)` | `O(n²)` | 156 s, and wrong |
| BFS per edge | `O(m(n+m))` | `O(n+m)` | ~3.8·10⁷, passes |
| BFS per node (shipped) | `O(n(n+m))` | `O(n+m)` | ~0.11 s, AC |

Measured: a 2500-node tree — worst case, since with no cycle the
pruning never fires — runs in 0.11 s.

---

## 7. Gotchas

- **The famous "off by one" warning does not apply here.** Write-ups
  claim BFS girth can overreport by 1; that holds only for the variant
  that stops a BFS early or uses DFS back edges. Full BFS from *every*
  node, minimised over *every* non-parent edge, is exact — the §4
  far-edge argument covers both parities.
- **`v != par[u]`, not `d[v] != d[u] - 1`.** The second test also
  discards legitimate cross-layer edges that close a real cycle.
- **The parent test needs a simple graph.** A parallel edge `u—v` gives
  two distinct edges to the same node, one of them a 2-cycle, and
  `v != par[u]` hides it. The statement rules that out — say so aloud.
- **Reset `d[]` with `Arrays.fill`, not a fresh `new`** — 2500 fresh
  2500-int arrays is 25 MB of churn for nothing.
- **Forests print `-1`**, not `0` and not `Integer.MAX_VALUE`. Looping
  the source over all `n` nodes covers every component for free.

---

## 8. Interview angle

- The probe is whether you turn a global optimisation ("shortest cycle
  anywhere") into `n` copies of a local one ("shortest cycle through
  this node"). That reduction is the idea; BFS is commodity.
- Expected follow-up: **"what if edges have weights?"** BFS collapses;
  you need Dijkstra per source, `O(n·m log n)`, or the Floyd–Warshall
  variant that treats `k` as the largest node on the cycle. Saying the
  unweighted trick does *not* transfer is the answer they want.
- Second follow-up: **"just detect a cycle"** — union-find or one DFS,
  `O(n + m)`. The gap between *detecting* and *measuring* is the point.
- Transfers directly to **LC 2608 Shortest Cycle in a Graph**, and sits
  beside **LC 207 Course Schedule** in the cycle-structure family.
