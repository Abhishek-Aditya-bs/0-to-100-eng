# 26. Forbidden Cities

> **CSES 1705** · [Task page](https://cses.fi/problemset/task/1705)
> **Difficulty** ★★★★★ · **Pattern** Block-cut tree + LCA path test
> **LeetCode cousin** LC 1192 *Critical Connections* — the same
> `tin/low` DFS, one dimension down (bridges instead of cut vertices)
> **Harness** FastIO required

---

## 1. The problem

`n` cities, `m` two-way roads, and the road network is connected.
Answer `q` independent questions: **can Kaaleppi travel from `a` to `b`
without ever entering city `c`?**

**Input.** First line `n m q`; then `m` lines `a b`, one road each;
then `q` lines `a b c`.
**Output.** `YES` or `NO` for each query, one per line.

| Quantity | Bound |
|---|---|
| `n` cities | `1 ≤ n ≤ 10⁵` |
| `m` roads / `q` queries | `m ≤ 2·10⁵`, `q ≤ 10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5 6 3        YES
1 2          NO
1 3          YES
2 3
2 4
3 4
4 5
1 4 2
3 5 4
3 5 2
```

`1→3→4` dodges city `2`. Nothing reaches `5` without `4`, because the
road `4—5` is the only way in. City `2` is irrelevant to `3 → 5`.

---

## 2. What is really being asked

**"Does deleting one city disconnect `a` from `b`?"** Only an
articulation point can ever do that, and even then only for the pairs
it actually separates. So the question is not a search — it is a
lookup in a structure that already knows every cut vertex and which
pairs it splits.

**That structure is the block-cut tree.** Decompose the graph into
**biconnected components** ("blocks"): maximal chunks with no cut
vertex inside. Two blocks share at most one vertex, and a shared
vertex is exactly an articulation point. Build a tree with one node
per city *and* one node per block, joining each block to every city it
contains. It really is a tree, and non-cut cities end up as leaves.

**Inside a block, nobody is essential.** By Menger's theorem any two
vertices of a biconnected component are joined by two internally
disjoint paths, so deleting one vertex never separates them. All the
separating power lives at the cities that join blocks — precisely the
cities sitting *between* `a` and `b` on the block-cut tree path.

---

## 3. Brute force

**The honest first idea:** per query, BFS from `a`, refusing to expand
`c`, and see whether `b` shows up.

**Cost.** Time `O(q · (n + m))`, space `O(n + m)`.

```
q · (n + m) = 10⁵ × (10⁵ + 2·10⁵) = 3·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** each query is individually cheap and there are far too
many of them — the classic sign that the graph must be preprocessed
once into something that answers queries in `O(log n)`.

**The half-fix that tempts you:** run Tarjan once, mark the
articulation points, and answer `YES` whenever `c` is not one. That is
correct and it is free — but a path graph makes every interior city an
articulation point, so the hard case is untouched. You still need to
know *which pairs* each cut vertex separates.

---

## 4. Optimal approach

```
  graph                      block-cut tree

  1───2                         1    2    3
  │ ╳ │                          \   |   /
  3───4───5                        [B1 = 1,2,3,4]
                                        │
  B1 = {1,2,3,4}  biconnected            4          ← cut vertex
  B2 = {4,5}      the bridge             │
                                    [B2 = 4,5]
                                         │
                                         5

  query 3 → 5 banning 4 :  path 3 — B1 — 4 — B2 — 5 passes through 4
                           ⇒ NO
  query 3 → 5 banning 2 :  2 hangs off B1, not on that path  ⇒ YES
```

**Read it as:** every route from `a` to `b` enters and leaves the same
blocks in the same order, and the only cities it is *forced* through
are the cut vertices on the tree path between them.

1. **One DFS with `tin` / `low`.** Push each vertex on a stack when
   you enter it. When a child `v` of `u` satisfies `low[v] ≥ tin[u]`,
   pop the stack down to and including `v`: those vertices plus `u`
   are one block. Emit a block node and join it to each of them.
2. That yields a tree on `N = n + (#blocks) ≤ 2n` nodes. City nodes
   keep their original numbers, so queries need no translation.
3. **Root it and build binary lifting** for `O(log N)` LCA.
4. Answer a query with a path test:

```
 NO  when a == c  or  b == c
 NO  when d(a,c) + d(c,b) == d(a,b)      (c lies on the path)
 YES otherwise
 with  d(u,v) = dep[u] + dep[v] - 2·dep[lca(u,v)]
```

**Read it as:** in a tree, `c` is on the path `a … b` exactly when
going through `c` costs nothing extra — three LCA calls settle it.

- `dep[v]` — depth of `v` in the rooted block-cut tree
- `d(u,v)` — number of tree edges between `u` and `v`

**Invariant.** The block-cut tree path from `a` to `b` alternates
blocks and cut vertices, and it lists exactly the blocks every `a → b`
walk must cross and the cities it cannot avoid. A non-cut city is a
leaf, so it can only ever be an endpoint of that path — which is why
no separate "is `c` an articulation point?" test is needed.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] dep;
    static int[][] up;
    static int LOG;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), q = io.nextInt();
        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m], to = new int[2 * m];
        int ec = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        // ---- iterative BCC, emitting block-cut tree edges ----
        int[] tin = new int[n + 1], low = new int[n + 1];
        int[] vst = new int[n + 1];                 // vertex stack
        int[] sv = new int[n + 1];                  // frame: node
        int[] se = new int[n + 1];                  // frame: edge ptr
        int[] sp2 = new int[n + 1];                 // frame: in-edge
        int[] ba = new int[2 * n + 2], bb = new int[2 * n + 2];
        int bc = 0, blocks = 0, timer = 0, vtop = 0;
        for (int s = 1; s <= n; s++) {
            if (tin[s] != 0) continue;
            int sp = 0;
            tin[s] = low[s] = ++timer;
            vst[vtop++] = s;
            sv[sp] = s; sp2[sp] = -1; se[sp] = head[s]; sp++;
            while (sp > 0) {
                int u = sv[sp - 1], e = se[sp - 1];
                if (e != -1) {
                    se[sp - 1] = nxt[e];
                    // skip only the edge we came in on
                    if (e == (sp2[sp - 1] ^ 1)) continue;
                    int v = to[e];
                    if (tin[v] == 0) {
                        tin[v] = low[v] = ++timer;
                        vst[vtop++] = v;
                        sv[sp] = v; sp2[sp] = e;
                        se[sp] = head[v]; sp++;
                    } else if (tin[v] < low[u]) low[u] = tin[v];
                } else {
                    sp--;
                    if (sp == 0) break;
                    int p = sv[sp - 1];
                    if (low[u] < low[p]) low[p] = low[u];
                    if (low[u] >= tin[p]) {       // p closes a block
                        int b = n + (++blocks);
                        int w;
                        do {
                            w = vst[--vtop];
                            ba[bc] = b; bb[bc++] = w;
                        } while (w != u);
                        ba[bc] = b; bb[bc++] = p;
                    }
                }
            }
            vtop = 0;                                // drop the root
        }

        // ---- CSR for the block-cut tree ----
        int N = n + blocks;
        int[] hs = new int[N + 2];
        for (int i = 0; i < bc; i++) {
            hs[ba[i] + 1]++; hs[bb[i] + 1]++;
        }
        for (int v = 1; v <= N + 1; v++) hs[v] += hs[v - 1];
        int[] ad = new int[2 * bc];
        int[] cur = new int[N + 2];
        System.arraycopy(hs, 0, cur, 0, N + 2);
        for (int i = 0; i < bc; i++) {
            ad[cur[ba[i]]++] = bb[i];
            ad[cur[bb[i]]++] = ba[i];
        }

        // ---- BFS roots + binary lifting ----
        LOG = 1;
        while ((1 << LOG) <= N) LOG++;
        up = new int[LOG][N + 1];
        dep = new int[N + 1];
        int[] bfs = new int[N + 1];
        boolean[] seen = new boolean[N + 1];
        int qh = 0, qt = 0;
        for (int r = 1; r <= N; r++) {
            if (seen[r]) continue;
            seen[r] = true; up[0][r] = r; bfs[qt++] = r;
            while (qh < qt) {
                int u = bfs[qh++];
                for (int e = hs[u]; e < hs[u + 1]; e++) {
                    int v = ad[e];
                    if (!seen[v]) {
                        seen[v] = true;
                        dep[v] = dep[u] + 1;
                        up[0][v] = u; bfs[qt++] = v;
                    }
                }
            }
        }
        for (int k = 1; k < LOG; k++)
            for (int v = 1; v <= N; v++)
                up[k][v] = up[k - 1][up[k - 1][v]];

        for (int i = 0; i < q; i++) {
            int a = io.nextInt(), b = io.nextInt(), c = io.nextInt();
            if (a == c || b == c) { io.println("NO"); continue; }
            int dab = dep[a] + dep[b] - 2 * dep[lca(a, b)];
            int dac = dep[a] + dep[c] - 2 * dep[lca(a, c)];
            int dcb = dep[c] + dep[b] - 2 * dep[lca(c, b)];
            io.println(dac + dcb == dab ? "NO" : "YES");
        }
        io.flush();
    }

    // c blocks a from b exactly when c sits on the tree path a..b
    static int lca(int a, int b) {
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; d != 0; k++, d >>= 1)
            if ((d & 1) != 0) a = up[k][a];
        if (a == b) return a;
        for (int k = LOG - 1; k >= 0; k--)
            if (up[k][a] != up[k][b]) { a = up[k][a]; b = up[k][b]; }
        return up[0][a];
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
| BFS per query | `O(q(n+m))` | `O(n+m)` | `3·10¹⁰` — TLE |
| BCT + binary lifting | `O((n+m) + q log n)` | `O(n log n)` | 0.21 s |

---

## 7. Gotchas

- **`a == c` or `b == c` is `NO`.** Kaaleppi cannot start inside or
  finish inside the forbidden city. This one line is the most common
  wrong answer on this problem — the path test alone says `YES`
  because `c` is an *endpoint*, not an interior node.
- **Skip the parent by edge id, not by vertex.** With `if (v == par)`
  a parallel road `u—v` is mistaken for the road you arrived on, `low`
  never drops, and you invent cut vertices that are not there. Compare
  `e == (inEdge ^ 1)` on half-edge ids instead.
- **`n = 10⁵` needs an iterative DFS.** This solution carries its own
  `sv` / `se` / `sp2` frame arrays; the alternative is the `1 << 26`
  stack thread from 00-Java-Toolkit §4.3. A plain recursive Tarjan
  dies on a path graph at roughly `10⁴` nodes.
- **Reset the vertex stack per component.** The DFS root is never
  popped by a block close — it stays behind and poisons the next
  component's first block.
- **Size everything by `N = n + blocks`, not `n`.** The lifting table,
  the depths and the BFS queue all live on the block-cut tree, which
  can have nearly `2n` nodes; `LOG` must cover `N`.
- **The DFS-root special case disappears for free.** Blocks are closed
  in the *parent's* frame, so "the root is a cut vertex only with ≥ 2
  children" needs no code — the root simply attaches to as many blocks
  as it closes.

---

## 8. Interview angle

- The probe is recognising that "which single vertex separates `a` from
  `b`" is **static structure, not per-query search**. Saying
  "biconnected components, block-cut tree, then it is a tree path
  query" is the whole answer; the code is bookkeeping.
- **Expected follow-up: "forbid a road instead of a city."** Easier —
  compress 2-edge-connected components into the **bridge tree** and ask
  whether that bridge lies on the tree path. Problem 25 in this folder
  builds the same object for a different purpose.
- **Second follow-up: "forbid two cities."** The block-cut tree stops
  being enough; you are into triconnectivity and SPQR trees. Knowing
  where the technique ends is worth as much as knowing it.
- Transfers to **LC 1192 Critical Connections** (the same `tin/low`
  DFS) and the path test itself is the standard "is `x` on the path
  from `u` to `v`?" trick that shows up in every tree-query set.
