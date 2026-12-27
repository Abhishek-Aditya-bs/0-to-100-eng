# 08. Distance Queries

> **CSES 1135** · [Task page](https://cses.fi/problemset/task/1135)
> **Difficulty** ★★★★☆ · **Pattern** LCA plus depth arithmetic
> **LeetCode cousin** Minimum Edge Weight Equilibrium Queries in a Tree
> (LC 2846) — same binary-lifting spine, richer payload per node
> **Harness** FastIO required

---

## 1. The problem

You are given a tree of `n` nodes. Answer `q` queries: for nodes `a`
and `b`, how many edges lie on the unique path between them?

**Input.** First line: `n` and `q`. Then `n − 1` lines, each an edge
`a b`. Then `q` lines, each a query `a b`. **Output.** `q` integers,
one per line — the answer to each query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 3
1 2
1 3
3 4
3 5
1 3
2 5
1 4

Output
1
3
2
```

The tree is `1—2`, `1—3`, `3—4`, `3—5`. `1` to `3` is one edge. `2` to
`5` goes `2—1—3—5`, three edges. `1` to `4` goes `1—3—4`, two.

---

## 2. What is really being asked

**A tree has exactly one path between any two nodes**, so "the
distance" is well defined and there is nothing to search — no BFS, no
Dijkstra, no shortest-path machinery. The path is forced; you only
have to *measure* it.

**Root the tree anywhere and the measurement becomes arithmetic.**
Once every node has a depth from the root, the path from `a` to `b`
climbs from `a` to their lowest common ancestor `L` and descends from
`L` to `b`. Both legs are depth differences. So this is problem 07
with one line of algebra bolted on top.

**The difference from 07 is the input format, and it is the whole
engineering story.** There, `e_i < i` handed you a topological order
for free. Here the edges are undirected and unordered: you must root
the tree yourself before any depth exists. That traversal, on a tree
that may be a `2·10⁵`-node path, is where Java submissions die.

---

## 3. Brute force

**The honest first idea.** Per query, BFS from `a` until you pop `b`,
and report the level you found it on. Correct, needs no preprocessing,
and is exactly what you should say first.

**Cost.** Time `O(n)` per query, space `O(n)`.

```
per query      = touch all n nodes = 2 × 10⁵
queries        = 2 × 10⁵
total          = 4 × 10¹⁰ operations
Java ≈ 10⁸/s   ⇒ ~400 s  ⇒ TLE (limit 1.00 s)
```

**Read it as:** each query is a full sweep of the tree and there are as
many queries as nodes, so the work is quadratic — 400× over budget.

- The fix is not a faster BFS. It is to **pay `O(n log n)` once** and
  make each query `O(log n)`, which is `~4·10⁶` total.

---

## 4. Optimal approach

Root at `1`. Then the `a`–`b` path is two straight climbs:

```
                    (1) root
                     │
                    (L) = lca(a, b)        dep[L]
                   ╱   ╲
         dep[a]−dep[L]  dep[b]−dep[L]
                 ╱       ╲
               (a)       (b)
```

```
dist(a, b) = dep[a] + dep[b] − 2·dep[L]
```

**Read it as:** walk up from `a` to the root and up from `b` to the
root; the two walks share the segment from `L` to the root, so adding
the depths counts that shared segment twice and you subtract it twice.

- `dep[v]` — number of edges from the root down to `v`, so `dep[1] = 0`
- `L` — `lca(a, b)`, the deepest node that is an ancestor of both
- Edge case for free: if `b` is an ancestor of `a` then `L = b` and the
  formula collapses to `dep[a] − dep[b]`, which is right.

**Steps.**

1. Read the edges into a **CSR-style adjacency** (`head`/`nxt`/`to`
   `int[]`s). No `List<List<Integer>>` — that is `4·10⁵` boxed
   `Integer`s in the hot loop, toolkit trap 6.
2. **Root the tree with an iterative BFS**, not recursion. One `int[]`
   queue; pop `u`, push every neighbour that is not `u`'s parent,
   recording `par[v]` and `dep[v] = dep[u] + 1`.
3. Build the binary-lifting table `up[k][v]` from `par`, exactly as in
   problem 07.
4. Per query, compute `L` by lifting and apply the formula.

**Why BFS and not a recursive DFS.** A CSES tree is allowed to be a
path of `2·10⁵` nodes. A recursive `dfs` would then nest `2·10⁵`
frames and the default ~512 kB JVM stack overflows at roughly `10⁴`.
BFS is the better of the two escapes here: the queue is a flat `int[]`,
it costs one array instead of a `1 << 26` stack thread, and it hands
you the nodes in an order where **every parent precedes its children**
— which problems 09 and 10 reuse for bottom-up accumulation.

**Invariant.** When BFS pops `u`, `dep[u]` and `par[u]` are already
final, because `u` was written exactly once, by its parent, and the
parent was popped earlier.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int LOG = 18;       // 2^18 > 2*10^5
    static int[][] up;
    static int[] dep;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int m = Math.max(2 * (n - 1), 1);
        int[] head = new int[n + 1];
        int[] nxt = new int[m], to = new int[m];
        Arrays.fill(head, -1);
        for (int i = 0, e = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[e] = b; nxt[e] = head[a]; head[a] = e++;
            to[e] = a; nxt[e] = head[b]; head[b] = e++;
        }
        up = new int[LOG][n + 1];
        dep = new int[n + 1];
        int[] order = new int[n];    // BFS queue: no recursion
        int qh = 0, qt = 0;
        order[qt++] = 1;
        up[0][1] = 1;                // root is its own parent
        while (qh < qt) {
            int u = order[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (v == up[0][u]) continue;   // skip the parent
                up[0][v] = u;
                dep[v] = dep[u] + 1;
                order[qt++] = v;
            }
        }
        for (int k = 1; k < LOG; k++) {
            int[] lo = up[k - 1], hi = up[k];
            for (int v = 1; v <= n; v++) hi[v] = lo[lo[v]];
        }
        for (int i = 0; i < q; i++) {
            int a = io.nextInt(), b = io.nextInt();
            int l = lca(a, b);
            io.println(dep[a] + dep[b] - 2 * dep[l]);
        }
        io.flush();                  // MANDATORY
    }

    static int lca(int a, int b) {
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; d != 0; k++, d >>= 1) {
            if ((d & 1) == 1) a = up[k][a];
        }
        if (a == b) return a;
        for (int k = LOG - 1; k >= 0; k--) {
            if (up[k][a] == up[k][b]) continue;
            a = up[k][a];
            b = up[k][b];
        }
        return up[0][a];
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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
| BFS per query | `O(n·q)` | `O(n)` | `4·10¹⁰` ops — TLE |
| BFS root + lifting | `O((n+q) log n)` | `O(n log n)` | `~7·10⁶` — AC |

---

## 7. Gotchas

- **Recursion is the failure mode, not the algorithm.** A recursive
  rooting DFS gets `StackOverflowError` on a path-shaped tree at about
  `10⁴` nodes. Use the `int[]` BFS queue above, or wrap the solve in
  `new Thread(null, Main::solve, "s", 1 << 26).start()` if you insist
  on recursion. This file uses BFS.
- **Skip the parent by identity, not by a `visited[]` bitmap.** The
  `v == up[0][u]` test is one comparison and needs no extra array; it
  is safe because a tree has no multi-edges. Setting `up[0][1] = 1`
  before the loop is what makes the root case work.
- **Undirected means two arcs per edge.** Size `nxt`/`to` at
  `2(n − 1)`, not `n − 1`. And guard `n = 1`, where that is zero and
  `new int[0]` is legal but `Math.max(…, 1)` is clearer.
- **The distance fits in an `int`** — it is at most `n − 1 < 2·10⁵`.
  This is one of the few tree problems where you do *not* need `long`;
  problems 10 and 11 in this folder do.
- **`dep[a] + dep[b] − 2·dep[l]`, not `− dep[l]`.** Subtracting once is
  the single most common bug here and it passes the sample when `L` is
  the root, since `dep[1] = 0`. The sample's query `(1, 4)` would not
  catch it either. Test on a query where both nodes are deep.

---

## 8. Interview angle

- **The probe is whether you reach for a shortest-path algorithm.**
  Saying "it's a tree, the path is unique, so this is depth
  arithmetic" is the signal they want in the first thirty seconds.
- **The follow-up is weighted edges.** Replace `dep` with a
  root-to-node weight sum `w[v]`; the formula
  `w[a] + w[b] − 2·w[L]` is unchanged, because it never used the fact
  that each edge costs `1`. Say that and you have shown the invariant
  rather than the special case.
- **The next follow-up is updates** — "now an edge weight changes".
  That kills binary lifting and pushes you to Euler tour plus a BIT
  (problem 11 in this folder) or heavy-light decomposition.
- **Transfers to:** LC 2846, LC 1483 (Kth Ancestor), and every
  "distance between two nodes in a tree" interview warm-up.
