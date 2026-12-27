# 13. MST Edge Cost

> **CSES 3409** · [Task page](https://cses.fi/problemset/task/3409)
> **Difficulty** ★★★★☆ · **Pattern** Kruskal + path-max binary lifting
> **LeetCode cousin** Critical and Pseudo-Critical Edges in MST (1489)
> **Harness** FastIO required

---

## 1. The problem

Given a connected, simple, weighted undirected graph, print for every
input edge — in input order — the cheapest spanning tree that is
*forced* to contain that edge.

**Input** — line 1 holds `n` and `m`; the next `m` lines hold `a b w`,
an edge of weight `w` between `a` and `b`. **Output** — `m` integers,
one per input edge, in input order.

| Quantity | Range |
|---|---|
| `n`, `m` | `1 ≤ n ≤ 10⁵`, `1 ≤ m ≤ 2·10⁵` |
| `w` | `1 ≤ w ≤ 10⁹` |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input
5 6
1 2 4
1 3 2
2 4 2
3 4 1
3 5 4
4 5 3

Output
10
8
8
8
9
8
```

The free MST is `{3-4 (1), 1-3 (2), 2-4 (2), 4-5 (3)}`, cost `8`. Four
answers are `8` because those edges are in it already; forcing `1-2 (4)`
costs `8 + 4 − 2 = 10`, forcing `3-5 (4)` costs `8 + 4 − 3 = 9`.

---

## 2. What is really being asked

**An edge is either already in the MST or it is not.** If it is,
forcing it changes nothing and the answer is the plain MST cost `M`.
If it is not, you must pay to smuggle it in.

**Smuggling it in creates exactly one cycle.** A spanning tree has
`n − 1` edges and no cycle; add `e = (a, b)` and you have `n` edges on
`n` nodes, so exactly one cycle exists — the unique MST path `a … b`,
closed up by `e`. To be a tree again you delete one cycle edge, and
`e` is off limits.

**So the problem is one query asked `m` times:** what is the heaviest
edge on the MST path between `a` and `b`? The MST is Kruskal, the query
is binary lifting. **Two textbook pieces composed** — neither alone
gets you near an answer.

---

## 3. Brute force

**The honest first idea.** For each edge: take it for free, pre-merge
its endpoints in a union-find, run Kruskal over the other `m − 1`
edges, print the total.

**Cost.** Time `O(m² α(n))` — `α` is inverse Ackermann, below `5` for
any real `n`, so read it as a constant — and space `O(m)`.

```
m = 2·10⁵  ⇒  m² = 4·10¹⁰ union-find operations
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `m` independent Kruskal runs overshoot by a factor of
`2·10⁵`. Build the MST **once**, then *query* it. Write this version
locally anyway — it is the oracle you stress-test against.

---

## 4. Optimal approach

Two MST properties do the work. State them precisely; the sloppy
versions are false.

**Cut property.** For any split of the nodes into `S` and `V ∖ S`, a
lightest edge crossing it belongs to some MST. This is the *building*
rule — it is why Kruskal is correct.

**Cycle property.** For any cycle, an edge that is *strictly* heaviest
on that cycle belongs to **no** MST. This is the *discarding* rule, and
it is the one this solution rests on.

```
   MST of the sample, cost M = 8

        1 ──2── 3 ──1── 4 ──2── 2
                        │ 3
                        5

   force 1—2 (w = 4) in  ⇒  exactly one cycle appears

        ┌───────── w = 4 ─────────┐
        │                         │
        1 ──2── 3 ──1── 4 ──2── 2

   heaviest on the MST path 1 … 2 = max(2, 1, 2) = 2
   drop it:  8 + 4 − 2 = 10
```

**Read it as:** one added edge makes one cycle; delete the heaviest
edge of that cycle other than `e` itself.

### Why heaviest is optimal, not merely legal

Run Kruskal twice in lockstep on the same edge order: once on `G`, once
on `G` with `a` and `b` glued into a single node (write it `G/e`).

1. The partitions stay identical **except** that in `G/e` the blocks of
   `a` and `b` start out already merged.
2. So every edge gets the same verdict in both runs — except the first
   edge joining `a`'s block to `b`'s block in `G`, *taken* in `G` and
   *skipped* in `G/e`.
3. Kruskal walks weights upward, so that edge is the **last** edge of
   the path `a … b` to be added — the **heaviest** on it. Call it `f`.
4. After it the partitions agree again, forever.

So `MST(G/e) = M − w(f)` exactly, and the forced answer is
`w(e) + M − w(f)`. Kruskal is optimal on `G/e`, so this is a genuine
minimum, not merely some tree that happens to contain `e`.

**Sanity check.** For a non-MST edge `w(e) ≥ w(f)` comes free: Kruskal
skipped `e` because its endpoints were already joined, so every path
edge was processed earlier and is no heavier. No answer can fall below
`M` — if one does, your path-max query is broken.

### The steps

1. Sort edges by weight, packing `(w, index)` into one `long` so you
   sort a primitive array (toolkit trap 4).
2. Kruskal with union-find; record `M` and a flag per input edge.
3. Root the MST at `1` with an **iterative BFS** filling `depth`,
   `parent`, `weight-to-parent`.
4. Binary lifting: `mx[k][v] = max(mx[k-1][v], mx[k-1][up[k-1][v]])`.
5. Edge `i` answers `M` if flagged, else `M + w − pathMax(a, b)`.

**Invariant.** After Kruskal processes every edge of weight `≤ x`, the
union-find blocks are exactly the components of the subgraph of edges
of weight `≤ x` — which is what makes "already connected" mean "a
no-heavier path already exists".

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {
    static int LOG;
    static int[] dsu, dep;
    static int[][] up, mx;     // 2^k-th ancestor, heaviest on jump

    static int find(int x) {   // path halving, never recursive
        while (dsu[x] != x) { dsu[x] = dsu[dsu[x]]; x = dsu[x]; }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m], ew = new int[m];
        long[] ord = new long[m];
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt(); eb[i] = io.nextInt();
            ew[i] = io.nextInt();
            ord[i] = ((long) ew[i] << 32) | i;  // weight, then id
        }
        Arrays.sort(ord);                       // primitives, trap 4

        dsu = new int[n + 1];
        for (int i = 1; i <= n; i++) dsu[i] = i;
        boolean[] inMst = new boolean[m];
        long total = 0;            // 1e5 * 1e9 = 1e14, must be long
        int taken = 0;
        for (int k = 0; k < m && taken < n - 1; k++) {
            int i = (int) ord[k];
            int ra = find(ea[i]), rb = find(eb[i]);
            if (ra == rb) continue;             // cycle: skip
            dsu[ra] = rb; inMst[i] = true;
            total += ew[i]; taken++;
        }

        int[] head = new int[n + 1];            // MST adjacency
        Arrays.fill(head, -1);
        int cap = Math.max(1, 2 * taken), ec = 0;
        int[] nx = new int[cap], to = new int[cap], wt = new int[cap];
        for (int i = 0; i < m; i++) {
            if (!inMst[i]) continue;
            to[ec] = eb[i]; wt[ec] = ew[i];
            nx[ec] = head[ea[i]]; head[ea[i]] = ec++;
            to[ec] = ea[i]; wt[ec] = ew[i];
            nx[ec] = head[eb[i]]; head[eb[i]] = ec++;
        }

        LOG = 1;
        while ((1 << LOG) < n) LOG++;
        dep = new int[n + 1];
        up = new int[LOG][n + 1];
        mx = new int[LOG][n + 1];
        int[] bfs = new int[n];    // iterative: a 1e5-node path would
        int qt = 0;                // overflow a recursive DFS stack
        bfs[qt++] = 1;
        for (int qh = 0; qh < qt; qh++) {
            int u = bfs[qh];
            for (int e = head[u]; e != -1; e = nx[e]) {
                int v = to[e];
                if (v == up[0][u]) continue;    // that is the parent
                dep[v] = dep[u] + 1;
                up[0][v] = u; mx[0][v] = wt[e];
                bfs[qt++] = v;
            }
        }
        for (int k = 1; k < LOG; k++)
            for (int v = 1; v <= n; v++) {
                int j = up[k - 1][v];
                up[k][v] = up[k - 1][j];
                mx[k][v] = Math.max(mx[k - 1][v], mx[k - 1][j]);
            }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < m; i++)
            sb.append(inMst[i] ? total
                    : total + ew[i] - pathMax(ea[i], eb[i]))
              .append('\n');
        System.out.print(sb);
        System.out.flush();
    }

    // heaviest edge on the MST path a..b
    static int pathMax(int a, int b) {
        int res = 0;
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; k < LOG; k++)
            if (((d >> k) & 1) == 1) {
                res = Math.max(res, mx[k][a]); a = up[k][a];
            }
        if (a == b) return res;
        for (int k = LOG - 1; k >= 0; k--)
            if (up[k][a] != up[k][b]) {
                res = Math.max(res, Math.max(mx[k][a], mx[k][b]));
                a = up[k][a]; b = up[k][b];
            }
        // the two edges just below the LCA: never drop this line
        return Math.max(res, Math.max(mx[0][a], mx[0][b]));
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
| Kruskal per edge | `O(m² α)` | `O(m)` | ~400 s — TLE |
| Kruskal + lifting | `O(m log m)` | `O(n log n)` | 0.24 s — AC |

Memory is the two lifting tables: `2 · 17 · 10⁵` ints ≈ `14` MB.

---

## 7. Gotchas

- **`M` must be `long`.** `10⁵` edges times `10⁹` is `10¹⁴`; an `int`
  wraps silently and every answer is garbage (trap 3).
- **Do not recurse to root the MST.** The worst case is a path of
  `10⁵` nodes; a recursive DFS throws `StackOverflowError`, which CSES
  reports as a runtime error, not a wrong answer (trap 5).
- **`pathMax` must finish with the two edges hanging below the LCA.**
  Dropping that last `Math.max` still passes the sample and fails any
  query whose answer is exactly that edge — the silent bug here.
- **Sort the edges but answer in input order.** Keep the index inside
  the packed `long`; printing in sorted order is an instant WA.

---

## 8. Interview angle

- The interviewer wants you to **say the cycle property out loud** and
  separate it from the cut property. "The strict maximum on a cycle is
  in no MST" is the whole answer; the rest is typing.
- **The follow-up is the mirror problem** — is an edge in *every* MST,
  in *some*, or in none? Same machinery: in some iff
  `w(e) ≤ pathMax(a, b)`, in every iff `w(e) < pathMax(a, b)`. That is
  LeetCode 1489 verbatim.
- **The second follow-up is "now drop the `log n`".** Sort the non-tree
  edges by weight and sweep with a union-find whose `find` walks *up
  the MST*, collapsing each consumed tree edge into its parent:
  `O(m α)` offline, no tables — the "skip the cells you already
  painted" trick.
