# 12. Path Queries II

> **CSES 2134** · [Task page](https://cses.fi/problemset/task/2134)
> **Difficulty** ★★★★★ · **Pattern** Heavy-light decomposition + segment tree
> **LeetCode cousin** none — pure CP (nearest: LC 2846, Minimum Edge
> Weight Equilibrium Queries in a Tree)
> **Harness** FastIO required

## 1. The problem

A tree of `n` nodes, each holding a value. Process `q` interleaved
queries: set one node's value, or report the **maximum value on the
path** between two nodes.

**Input.** `n q`; then `v₁ … vₙ`; then `n-1` edge lines `a b`; then `q`
lines, each `1 s x` (set node `s` to `x`) or `2 a b` (max on path
`a…b`). **Output.** The answer to every type-2 query.

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| node ids `a, b, s` | `1 ≤ a, b, s ≤ n` |
| values `vᵢ`, `x` | `1 ≤ vᵢ, x ≤ 10⁹` |
| Time / memory | 1.00 s / 512 MB |

```
Input:                      Output:
5 3                         4 3
2 4 1 3 3
1 2
1 3
2 4
2 5
2 3 5
1 2 2
2 3 5
```

Path `3 → 1 → 2 → 5` carries `1, 2, 4, 3`, so the max is `4`. After
node 2 drops to `2` the same path carries `1, 2, 2, 3`, max `3`.

## 2. What is really being asked

**This is a segment tree wearing a tree costume.** Point update plus
range max is the most standard array structure there is. The only
obstacle is that a tree path is not a contiguous slice of any array —
until you pick the right array.

**The whole problem is the relabelling.** Find an order on the `n`
nodes such that every path is covered by `O(log n)` contiguous blocks.
Heavy-light decomposition is exactly that order, and then the data
structure is off the shelf.

**Updates kill the easy alternatives.** Binary-lifting max tables work
only when nothing changes: one write invalidates up to `n` ancestor
entries. HLD survives because a value lives in exactly **one** leaf.

## 3. Brute force

Root the tree, precompute parents, and per type-2 query walk both
endpoints upward one step at a time taking the max until they meet.
Type-1 is then free — write into `val[s]`.

**Cost.** Time `O(n)` per query, `O(1)` per update, space `O(n)`.

```
worst case: a path graph, query its two ends
q · n = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ node visits
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The tempting half-fix also fails.** Binary lifting with a companion
`maxUp[k][v]` answers in `O(log n)`, but `1 s x` forces an `O(n log n)`
rebuild because every ancestor of `s` holds a stale maximum.

## 4. Optimal approach

**Heavy-light decomposition.** Call the child with the largest subtree
a node's *heavy* child; all others are *light*. Heavy edges chain nodes
into vertical paths. Lay those chains out back to back in one array and
build one segment tree over it.

```
        1                sizes:  1→5   2→3   3→1   4→1   5→1
       ╱ ╲               heavy child of 1 is 2   (3 > 1)
      2   3              heavy child of 2 is 4   (tie → first)
     ╱ ╲
    4   5                chains:  A = 1 ═ 2 ═ 4    B = 5    C = 3

  base[] — the segment tree's leaf array
    idx     0     1     2     3     4
          ┌─────┬─────┬─────┬─────┬─────┐
   node   │  1  │  2  │  4  │  5  │  3  │
          ├─────┼─────┼─────┼─────┼─────┤
   value  │  2  │  4  │  3  │  3  │  1  │
          └─────┴─────┴─────┴─────┴─────┘
           └──── chain A ────┘    B     C
```

**Read it as:** each heavy chain is one contiguous run, chain top
first, so "climb from `x` to its chain head" is the single range
`[pos[hd[x]], pos[x]]`.

- `pos[x]` — index of node `x` in `base[]`
- `hd[x]` — topmost node of the chain containing `x`

Answering `2 a b` is a climb: while the endpoints sit in different
chains, swallow the whole chain slice under the endpoint whose chain
head is **deeper**, then jump that endpoint to the parent of its head.

```
  path 3 ─ 5      hd[3]=3  hd[5]=5  hd[2]=1  hd[1]=1

  step  endpoints  deeper head   slice taken   contributes
  ----  ---------  -----------   -----------   -----------
   1     3, 5      5  (dep 2)    base[3..3]         3
   2     3, 2      3  (dep 1)    base[4..4]         1
   3     1, 2      same chain    base[0..1]         4
                                        answer = 4
```

**The steps.** (1) BFS from node 1 for `par[]`, `dep[]`, and an order
where parents precede children. (2) Sweep that order backwards for
subtree sizes `sz[]`, then pick `hv[u]`, the heaviest child. (3)
Decompose with an explicit stack of chain heads: pop a head, walk
straight down its heavy chain assigning consecutive `pos[]`, push every
light child as a new head. (4) Build an iterative bottom-up max segment
tree. (5) `1 s x` is a point update at `pos[s]`; `2 a b` is the climb.

**Invariant.** Stepping to a light child at least halves the subtree
size, so any root-to-node path crosses fewer than `log₂ n` light edges
— at most `log₂ n` chains, each costing one `O(log n)` query.

**Recursion depth.** Nothing here recurses: the BFS order replaces the
first DFS and the decomposition uses an explicit `int[] stk`. A
path-shaped tree with `n = 2·10⁵` would blow the JVM's ~512 kB default
stack (toolkit trap 5); the iterative form needs no `1 << 26` thread.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static int[] seg, hd, pos, par, dep;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();
        int[] val = new int[n + 1];
        for (int i = 1; i <= n; i++) val[i] = io.nextInt();

        int m = Math.max(n - 1, 1);           // CSR adjacency
        int[] ea = new int[m], eb = new int[m], st = new int[n + 2];
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b; st[a + 1]++; st[b + 1]++;
        }
        for (int i = 1; i <= n; i++) st[i + 1] += st[i];
        int[] adj = new int[2 * m], fp = new int[n + 2];
        System.arraycopy(st, 0, fp, 0, n + 2);
        for (int i = 0; i < n - 1; i++) {
            adj[fp[ea[i]]++] = eb[i];
            adj[fp[eb[i]]++] = ea[i];
        }

        int[] ord = new int[n];               // BFS: parents first
        par = new int[n + 1];
        dep = new int[n + 1];
        ord[0] = 1;
        int cnt = 1;
        for (int i = 0; i < cnt; i++) {
            int u = ord[i];
            for (int j = st[u]; j < st[u + 1]; j++) {
                int v = adj[j];
                if (v == par[u]) continue;
                par[v] = u; dep[v] = dep[u] + 1; ord[cnt++] = v;
            }
        }

        int[] sz = new int[n + 1], hv = new int[n + 1];
        for (int i = 1; i <= n; i++) sz[i] = 1;
        for (int i = n - 1; i >= 1; i--)
            sz[par[ord[i]]] += sz[ord[i]];
        for (int u = 1; u <= n; u++) {        // hv[u] = heavy child
            int bc = 0, bs = 0;
            for (int j = st[u]; j < st[u + 1]; j++) {
                int v = adj[j];
                if (v != par[u] && sz[v] > bs) { bs = sz[v]; bc = v; }
            }
            hv[u] = bc;
        }

        hd = new int[n + 1];
        pos = new int[n + 1];
        int[] stk = new int[n + 1];
        int top = 0, cur = 0;
        stk[top++] = 1;
        while (top > 0) {                     // pop one chain head
            int h = stk[--top];
            for (int x = h; x != 0; x = hv[x]) {
                hd[x] = h; pos[x] = cur++;
                for (int j = st[x]; j < st[x + 1]; j++) {
                    int v = adj[j];
                    if (v != par[x] && v != hv[x]) stk[top++] = v;
                }
            }
        }

        seg = new int[2 * n];                 // iterative max segtree
        for (int u = 1; u <= n; u++) seg[n + pos[u]] = val[u];
        for (int i = n - 1; i > 0; i--)
            seg[i] = Math.max(seg[2 * i], seg[2 * i + 1]);

        while (q-- > 0) {
            if (io.nextInt() == 1) {
                int s = io.nextInt();
                update(pos[s], io.nextInt());
            } else {
                int a = io.nextInt(), b = io.nextInt();
                io.println(pathMax(a, b));
            }
        }
        io.flush();
    }

    static int pathMax(int a, int b) {
        int res = 0;                          // all values are >= 1
        while (hd[a] != hd[b]) {
            if (dep[hd[a]] < dep[hd[b]]) { int t = a; a = b; b = t; }
            res = Math.max(res, query(pos[hd[a]], pos[a] + 1));
            a = par[hd[a]];
        }
        if (dep[a] > dep[b]) { int t = a; a = b; b = t; }
        return Math.max(res, query(pos[a], pos[b] + 1));
    }

    static void update(int p, int v) {
        seg[p += n] = v;
        for (p >>= 1; p > 0; p >>= 1)
            seg[p] = Math.max(seg[2 * p], seg[2 * p + 1]);
    }

    static int query(int l, int r) {          // max on [l, r)
        int res = 0;
        for (l += n, r += n; l < r; l >>= 1, r >>= 1) {
            if ((l & 1) != 0) res = Math.max(res, seg[l++]);
            if ((r & 1) != 0) res = Math.max(res, seg[--r]);
        }
        return res;
    }

    // ---------- harness, see 00-Java-Toolkit.md ----------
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Walk the path per query | `O(nq)` = `4·10¹⁰` | `O(n)` | TLE, ~400 s |
| Binary lifting + max | update `O(n log n)` | `O(n log n)` | TLE on update-heavy tests |
| HLD + segment tree | query `O(log² n)`, update `O(log n)` | `O(n)` | AC, ~0.2 s |

`q log² n = 2·10⁵ × 18² ≈ 6.5·10⁷` segment tree steps — comfortable on
primitive `int[]` with FastIO.

## 7. Gotchas

- **Do not recurse.** Both DFS passes are replaced by a BFS order and
  an explicit chain-head stack. A recursive build dies on a path-shaped
  tree long before it runs out of time.
- **The identity for max is `0`, not `Integer.MIN_VALUE`.** Values are
  `≥ 1`, so an empty range returning `0` is harmless — and it stops the
  unused tail cells of a non-power-of-two segment tree from poisoning a
  query.
- **Swap by chain-head depth, not node depth.** `dep[a] < dep[b]`
  inside the loop passes the sample and fails on deep trees; you need
  `dep[hd[a]] < dep[hd[b]]`.
- **The final slice includes the LCA.** After the loop `[pos[a],
  pos[b]]` with `a` the shallower node covers the meeting node. This is
  node-weighted; an edge-weighted variant would start at `pos[a] + 1`.
- **Output format.** The sample block shows `4 3` on one line; CSES
  compares tokens, so one answer per line is accepted and is the safer
  habit.

## 8. Interview angle

- **The probe is "how do you make a tree path contiguous".** Naming HLD
  and stating the `log n` light-edge bound is the whole signal; the
  segment tree underneath is assumed knowledge.
- **The follow-up is "now make it sum", then "now add subtree
  updates".** Sum works unchanged; subtree updates want an Euler-tour
  BIT instead — a strong answer notes both orderings can coexist.
- **The other follow-up is "why not link-cut trees".** LCT gives
  `O(log n)` amortised and handles link/cut, but the constant and the
  code size are far worse when the tree never changes shape.
- **Transfers to** LC 2846 and LC 1483 (Kth Ancestor of a Tree Node) —
  both are the static, lifting-friendly half of this problem.
