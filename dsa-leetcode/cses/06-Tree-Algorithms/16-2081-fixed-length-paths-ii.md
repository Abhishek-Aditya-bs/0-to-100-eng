# 16. Fixed-Length Paths II

> **CSES 2081** · [Task page](https://cses.fi/problemset/task/2081)
> **Difficulty** ★★★★★ · **Pattern** Centroid decomposition + two pointers
> **LeetCode cousin** none — pure CP (nearest: Count Valid Paths in a
> Tree, LC 2867)
> **Harness** FastIO required

## 1. The problem

Given a tree of `n` nodes, count the distinct paths whose edge count
lies in the **closed window** `[k₁, k₂]`. A path is an unordered pair
of endpoints, counted once.

**Input.** `n k₁ k₂`; then `n-1` edge lines `a b`.
**Output.** One integer, the number of such paths.

| Quantity | Bound |
|---|---|
| `n`, `k₁`, `k₂` | `1 ≤ k₁ ≤ k₂ ≤ n ≤ 2·10⁵` |
| node ids `a, b` | `1 ≤ a, b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

```
Input:        Output:
5 2 3         6
1 2
2 3
3 4
3 5
```

Four paths have 2 edges (`1-2-3`, `2-3-4`, `2-3-5`, `4-3-5`) and two
have 3 edges (`1-2-3-4`, `1-2-3-5`). Four plus two is six.

## 2. What is really being asked

**This is file 15 with the point lookup widened into a range.** The
skeleton is identical: pick a centroid `c`, count the paths that cross
it, delete it, recurse on the pieces. Only the counting step changes.

**A range lookup wants a different counting shape.** In 2080 each node
at depth `d` needed `cnt[k - d]`, one slot. Here it needs
`cnt[k₁-d] + … + cnt[k₂-d]`, a whole band — so a plain counting array
no longer answers in `O(1)` and a Fenwick tree would add a `log n`.

**Flip to inclusion-exclusion instead.** Count **all** pairs in the
component whose two legs sum into the window, then subtract the pairs
that happen to share a piece — those are not paths through `c` and get
counted at a deeper level anyway. Both counts are a two-pointer sweep
over sorted depths, and **BFS already emits depths in sorted order**,
so the sort is free and the whole level stays linear.

## 3. Brute force

BFS from every node, count how many nodes land at distance between `k₁`
and `k₂`, sum, halve.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n BFS runs × O(n) edges each
n² = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ edge visits
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Running file 15's solution once per length is worse.** That is
`O(n log n)` per value of `k` and the window can hold `n` values —
`2·10⁵ × 3.6·10⁶` operations, a number with thirteen digits. The
window has to be absorbed *inside* one pass, not looped over.

## 4. Optimal approach

**One centroid, one inclusion-exclusion.**

```
      all pairs {u,v} of the component with
              k₁ ≤ dep(u) + dep(v) ≤ k₂                    ← A
    − pairs whose two endpoints sit in the same piece      ← Σ B
    ───────────────────────────────────────────────────────
    = paths through c whose length is in [k₁, k₂]
```

**Read it as:** for two nodes in *different* pieces, `dep(u) + dep(v)`
is the true path length, because the path must pass through `c`. For
two nodes in the *same* piece it is an overcount of a path that never
touches `c`, so it is removed — and that real path is counted later,
when that piece becomes its own component.

- `dep(u)` — edge distance from the centroid `c`, with `dep(c) = 0`
- `A` — the count over the whole component, `c` included
- `B` — the same count restricted to one piece, depths still measured
  from `c`

**The sort is free.** A BFS visits nodes in non-decreasing depth, so
writing `dep` into an array in visit order produces a sorted array with
no comparison sort and no exposure to trap 4.

```
  depths of the component, straight out of the BFS
        idx    0    1    2    3    4
             ┌────┬────┬────┬────┬────┐
             │ 0  │ 1  │ 1  │ 1  │ 2  │
             └────┴────┴────┴────┴────┘
               ▲                    ▲
               l                    r

  pairs with sum ≤ X, two pointers:
    d[l] + d[r] ≤ X  ⇒  every index in (l, r] pairs with l too,
                        so add r − l and advance l
    otherwise        ⇒  retreat r
  window count = (pairs ≤ k₂) − (pairs ≤ k₁ − 1)
```

**The trace on the sample.**

```
  n = 5, k₁ = 2, k₂ = 3, centroid = 3
  depths from node 3, BFS order:  0 1 1 1 2

    pairs with sum ≤ 3  = 10       pairs with sum ≤ 1  = 3
    A = 10 − 3 = 7

    piece {2,1}  depths 1 2  →  ≤3 gives 1, ≤1 gives 0  →  B = 1
    piece {4}    depth  1    →  no pair                 →  B = 0
    piece {5}    depth  1    →  no pair                 →  B = 0

  through node 3 : 7 − 1 = 6
  sub-components {1,2}, {4}, {5} contain no path of 2 or 3 edges
  answer = 6
```

**The steps.**

1. Push node 1 as the first component onto an explicit stack.
2. Pop a component, BFS it, size it, find its centroid `c`.
3. BFS again **from `c`** (still undeleted) recording depths in visit
   order; two-pointer that array for `A`.
4. Mark `c` deleted, then BFS each surviving piece with depths starting
   at `1` and subtract its `B`. Push each piece as a new component.
5. Add `A - ΣB` to the running total.

**Invariant.** After step 4 the running total has gained exactly the
paths whose highest point in the current decomposition is `c` — every
path in the tree has exactly one such centroid, so nothing is counted
twice and nothing is missed.

**Recursion depth.** Nothing recurses. Components live on an explicit
`int[] comp` stack and all three traversals are array-backed BFS. A
path-shaped tree at `n = 2·10⁵` would overflow the JVM's ~512 kB
default stack under recursive centroid decomposition (toolkit trap 5);
the iterative form removes that failure mode instead of hiding it
behind a `1 << 26` stack thread.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k1 = io.nextInt(), k2 = io.nextInt();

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

        boolean[] gone = new boolean[n + 1];
        int[] sz = new int[n + 1], par = new int[n + 1];
        int[] bfs = new int[n + 1], dep = new int[n + 1];
        int[] dv = new int[n + 1], comp = new int[n + 5];
        int cTop = 0;
        comp[cTop++] = 1;
        long ans = 0;

        while (cTop > 0) {
            int root = comp[--cTop];

            int cs = 0;                       // 1. collect component
            bfs[cs++] = root;
            par[root] = 0;
            for (int i = 0; i < cs; i++) {
                int u = bfs[i];
                for (int j = st[u]; j < st[u + 1]; j++) {
                    int v = adj[j];
                    if (gone[v] || v == par[u]) continue;
                    par[v] = u;
                    bfs[cs++] = v;
                }
            }
            for (int i = 0; i < cs; i++) sz[bfs[i]] = 1;
            for (int i = cs - 1; i >= 1; i--)
                sz[par[bfs[i]]] += sz[bfs[i]];

            int c = root;                     // 2. its centroid
            for (int i = 0; i < cs; i++) {
                int u = bfs[i], part = cs - sz[u];
                for (int j = st[u]; j < st[u + 1]; j++) {
                    int v = adj[j];
                    if (gone[v] || v == par[u]) continue;
                    if (sz[v] > part) part = sz[v];
                }
                if (part * 2 <= cs) { c = u; break; }
            }

            int hi = 0;                       // 3. depths from c
            bfs[hi] = c; dv[hi] = 0; hi++;
            par[c] = 0; dep[c] = 0;
            for (int i = 0; i < hi; i++) {
                int u = bfs[i];
                for (int j = st[u]; j < st[u + 1]; j++) {
                    int v = adj[j];
                    if (gone[v] || v == par[u]) continue;
                    par[v] = u;
                    dep[v] = dep[u] + 1;
                    dv[hi] = dep[v];
                    bfs[hi++] = v;
                }
            }
            long add = win(dv, hi, k1, k2);

            gone[c] = true;                   // 4. subtract pieces
            for (int j0 = st[c]; j0 < st[c + 1]; j0++) {
                int s = adj[j0];
                if (gone[s]) continue;
                int t = 0;
                bfs[t] = s; dv[t] = 1; t++;
                par[s] = c; dep[s] = 1;
                for (int i = 0; i < t; i++) {
                    int u = bfs[i];
                    for (int j = st[u]; j < st[u + 1]; j++) {
                        int v = adj[j];
                        if (gone[v] || v == par[u]) continue;
                        par[v] = u;
                        dep[v] = dep[u] + 1;
                        dv[t] = dep[v];
                        bfs[t++] = v;
                    }
                }
                add -= win(dv, t, k1, k2);
                comp[cTop++] = s;
            }
            ans += add;
        }
        io.println(ans);
        io.flush();
    }

    // pairs i < j with k1 <= d[i] + d[j] <= k2, d[] ascending
    static long win(int[] d, int m, int k1, int k2) {
        return atMost(d, m, k2) - atMost(d, m, k1 - 1);
    }

    static long atMost(int[] d, int m, int x) {
        if (x < 0) return 0;
        long r = 0;
        int l = 0, rt = m - 1;
        while (l < rt) {
            if (d[l] + d[rt] <= x) { r += rt - l; l++; }
            else rt--;
        }
        return r;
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
| BFS from every node | `O(n²)` = `4·10¹⁰` | `O(n)` | TLE, ~400 s |
| File 15's solver per `k` | `O(n² log n)` | `O(n)` | TLE by 10⁵× |
| Centroid + Fenwick band | `O(n log² n)` = `6.5·10⁷` | `O(n)` | AC but tight |
| Centroid + two pointers | `O(n log n)` = `3.6·10⁶` | `O(n)` | AC, ~0.4 s |

Each of the `≈ 18` levels does three linear BFS passes and two linear
two-pointer sweeps over the surviving nodes — no `log` inside the
level, which is the whole reason this beats the Fenwick version.

## 7. Gotchas

- **`long` for the answer and for the pair counts.** A star with
  `k₁ = k₂ = 2` has `C(n-1, 2) ≈ 2·10¹⁰` paths, and the intermediate
  `A` is larger still (toolkit trap 3). The depth array stays `int`.
- **Include the centroid itself, at depth 0.** Drop it and every path
  that *ends* at `c` vanishes from the count — the sample still passes,
  which is what makes this bug expensive.
- **Delete the centroid only after the depth BFS from it.** Set
  `gone[c] = true` first and that BFS returns a single node, `A` is
  zero, and the answer silently collapses to `0`.
- **Do not sort the depths.** The BFS emits them ascending; calling
  `Arrays.sort` per component adds a `log` per level and reintroduces
  trap 4's adversarial quicksort case for nothing.
- **The two-pointer adds `rt - l`, not `1`.** Once `d[l] + d[rt] ≤ x`
  holds, every index strictly between them also pairs with `l`, since
  the array is ascending. Adding `1` is the standard off-by-one here.
- **`k₁ - 1` can be `0`, never negative** (the statement gives
  `k₁ ≥ 1`), but keep the `x < 0` guard — it makes `atMost` safe to
  reuse for the edge-weighted variant where legs can be `0`.

## 8. Interview angle

- **The probe is whether a range breaks your counting structure.** The
  strong answer names both options — Fenwick over depths for
  `O(n log² n)`, or count-all-minus-same-piece with two pointers for
  `O(n log n)` — and says why the second is preferable in Java.
- **The follow-up is "weighted edges".** Depths stop being small
  integers, the counting array dies for good, and the two-pointer
  version survives unchanged as long as you sort each depth list —
  which is exactly why it is worth knowing.
- **The other follow-up is "count paths with XOR / sum equal to X".**
  Same skeleton, different bucket key; a hash map replaces the array
  and the same query-before-insert discipline applies.
- **Transfers to** LC 2867 and to every "count pairs with sum in a
  range" two-pointer problem — this is that classic array exercise
  lifted onto a tree.
