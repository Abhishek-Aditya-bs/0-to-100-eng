# 15. Fixed-Length Paths I

> **CSES 2080** · [Task page](https://cses.fi/problemset/task/2080)
> **Difficulty** ★★★★★ · **Pattern** Centroid decomposition + depth counts
> **LeetCode cousin** none — pure CP (nearest: Count Valid Paths in a
> Tree, LC 2867)
> **Harness** FastIO required

## 1. The problem

Given a tree of `n` nodes, count the **distinct paths made of exactly
`k` edges**. A path is an unordered pair of endpoints, so `u…v` and
`v…u` are the same path and are counted once.

**Input.** `n k`; then `n-1` edge lines `a b`.
**Output.** One integer, the number of such paths.

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 2·10⁵` |
| node ids `a, b` | `1 ≤ a, b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

```
Input:        Output:
5 2           4
1 2
2 3
3 4
3 5
```

The four 2-edge paths are `1-2-3`, `2-3-4`, `2-3-5` and `4-3-5`.

## 2. What is really being asked

**Every path in a tree has a unique topmost node.** That is the one
structural fact any tree-path-counting problem leans on. Pick a node
`c`; the paths of the tree split cleanly into those that *use* `c` and
those that live entirely in one component after `c` is deleted.

**Paths through `c` are a two-sum.** A path through `c` is two
downward legs from `c` into two *different* components, with lengths
`d₁ + d₂ = k`. Bucket the nodes by distance from `c` and that is a
counting-array lookup, not a search.

**The only question left is which `c` to pick.** Pick a centroid (file
14): every leftover component is at most half the size, so recursing
bottoms out in `O(log n)` levels and the total work is `O(n log n)`.
That construction is **centroid decomposition**, and this problem is
its cleanest possible demonstration.

## 3. Brute force

BFS from every node, count how many nodes sit at distance exactly `k`,
sum, divide by two because each path is found from both ends.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n BFS runs × O(n) edges each
n² = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ edge visits
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The obvious tree-DP is no better.** Rooting once and merging a
`depth → count` array up from each child works, but on a path graph
the arrays are `O(n)` long at every node and merging costs `O(n²)`.
The fix — merging small into large along the *long path* — is `O(n)`
but fiddly to get right under pressure. Centroid decomposition costs
one `log n` and is far easier to defend line by line.

## 4. Optimal approach

**Delete a centroid, count what crosses it, recurse on the rest.**

```
              ┌──────── c ────────┐
              │        ╱ ╲        │
          piece A   piece B   piece C          each ≤ n/2

  every path is exactly one of
    (a) through c        → counted now, at this level
    (b) inside one piece → counted later, when that piece
                           is decomposed in its turn
```

**Read it as:** `c` is removed from the graph before the pieces are
explored, so the two legs of a counted path can never bend back
through `c` or leak into a piece that was already charged.

- `c` — the centroid of the current component
- `dep[u]` — edge distance from `c` to `u`, so `dep[c] = 0`
- `cnt[d]` — how many nodes of *already-scanned* pieces sit at
  distance `d` from `c`

**Query before you insert.** Walk the pieces one at a time. For every
node of the current piece at depth `d`, add `cnt[k - d]`; only then
fold that piece's depths into `cnt`. A node can therefore only pair
with nodes from earlier pieces — never with its own.

```
  n = 5, k = 2, centroid = 3        cnt[] = [1, 0, 0, …]
                                            └ c itself, depth 0
            3
           ╱│╲            piece {2,1}   depths  2→1   1→2
          2 4 5             query  d=1: cnt[1]=0        +0
          │                        d=2: cnt[0]=1        +1   (1-2-3)
          1                 insert cnt[1]=1  cnt[2]=1

                          piece {4}     depth   4→1
                            query  d=1: cnt[1]=1        +1   (4-3-2)
                            insert cnt[1]=2

                          piece {5}     depth   5→1
                            query  d=1: cnt[1]=2        +2   (5-3-2,
                            insert cnt[1]=3                   5-3-4)

  through node 3: 4 paths. The pieces {1,2}, {4}, {5} hold no
  2-edge path of their own, so the total is 4.
```

**The steps.**

1. Push node 1 as the first component onto an explicit stack.
2. Pop a component root, BFS it over non-deleted nodes to get its node
   list and subtree sizes, then find its centroid `c`.
3. Mark `c` deleted. Set `cnt[0] = 1`.
4. For each surviving neighbour of `c`, BFS that piece with depths
   starting at `1`; query `cnt[k - d]` for every node, then insert.
5. Zero the touched `cnt` slots, and push each surviving neighbour as a
   new component.

**Invariant.** When a node at depth `d` performs its lookup, `cnt`
holds exactly the nodes of pieces already processed at this centroid,
plus `c`. So `cnt[k - d]` is the count of valid partners on the *other*
side, and every `k`-edge path through `c` is counted exactly once — by
whichever of its two endpoints is scanned second.

**Recursion depth.** None of this recurses. The decomposition uses an
explicit `int[] comp` stack of component roots and every traversal is a
BFS over an `int[]`. A path-shaped tree at `n = 2·10⁵` would blow the
JVM's ~512 kB default stack under recursive centroid decomposition
(toolkit trap 5), so the iterative form removes the failure mode rather
than papering over it with a `1 << 26` stack thread.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();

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
        int[] cnt = new int[n + 2], comp = new int[n + 5];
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

            gone[c] = true;                   // 3. count through c
            cnt[0] = 1;
            int maxD = 0;
            for (int j0 = st[c]; j0 < st[c + 1]; j0++) {
                int s = adj[j0];
                if (gone[s]) continue;
                int hi = 0;
                bfs[hi++] = s;
                par[s] = c;
                dep[s] = 1;
                for (int i = 0; i < hi; i++) {
                    int u = bfs[i];
                    for (int j = st[u]; j < st[u + 1]; j++) {
                        int v = adj[j];
                        if (gone[v] || v == par[u]) continue;
                        par[v] = u;
                        dep[v] = dep[u] + 1;
                        bfs[hi++] = v;
                    }
                }
                for (int i = 0; i < hi; i++) {        // query ...
                    int d = dep[bfs[i]];
                    if (d <= k) ans += cnt[k - d];
                }
                for (int i = 0; i < hi; i++) {        // ... then add
                    int d = dep[bfs[i]];
                    cnt[d]++;
                    if (d > maxD) maxD = d;
                }
            }
            for (int d = 0; d <= maxD; d++) cnt[d] = 0;

            for (int j = st[c]; j < st[c + 1]; j++)    // 4. recurse
                if (!gone[adj[j]]) comp[cTop++] = adj[j];
        }
        io.println(ans);
        io.flush();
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
| Root once, merge depth arrays | `O(n²)` on a path | `O(n)` | TLE |
| Centroid decomposition | `O(n log n)` = `3.6·10⁶` | `O(n)` | AC, ~0.25 s |

Halving forces at most `log₂(2·10⁵) ≈ 18` levels, and each level
touches every surviving node once — that is the whole cost argument.

## 7. Gotchas

- **The answer needs `long`.** A star graph with `k = 2` has
  `C(n-1, 2) ≈ 2·10¹⁰` paths, ten times past `Integer.MAX_VALUE`
  (toolkit trap 3). `cnt[]` stays `int` — its entries never exceed `n`.
- **Query the whole piece before inserting any of it.** Interleaving
  the two loops lets a node pair with its own subtree and counts
  bogus "paths" that revisit the centroid.
- **Mark the centroid deleted *before* exploring its pieces.** If you
  delete it after, the BFS walks straight through `c` into a sibling
  piece and every path is counted twice.
- **Reset only the slots you touched.** `Arrays.fill(cnt, 0)` per
  centroid is `O(n)` per level and turns `O(n log n)` into `O(n²)` —
  the classic way this solution TLEs while looking correct.
- **Size the component stack for `n`, not for the recursion depth.**
  Each node becomes a centroid exactly once, so there are exactly `n`
  components in total and `n + 5` slots are enough.
- **`k` can be larger than any real path.** `d ≤ k` guards the array
  read; without it, a deep piece indexes `cnt` at a negative slot.

## 8. Interview angle

- **The probe is "how do you avoid `O(n²)` path pairs".** Saying
  "every path has a highest node, so fix that node and count legs" is
  the insight; centroid decomposition is just how you make the choice
  of node cheap.
- **The follow-up is "prove the `log n` depth".** One line: the
  centroid leaves every piece at `≤ n/2`, so the component size halves
  at every level and a node appears in at most `log₂ n` components.
- **The next follow-up is a range of lengths** — that is literally the
  next file (CSES 2081), where the `cnt[k-d]` lookup becomes a range
  sum and needs a BIT or a sliding prefix.
- **Transfers to** LC 2867 (Count Valid Paths in a Tree) and LC 1519's
  subtree-pairing idea; both reward the "fix the meeting point" framing
  even when the tree is small enough for a simpler method.
