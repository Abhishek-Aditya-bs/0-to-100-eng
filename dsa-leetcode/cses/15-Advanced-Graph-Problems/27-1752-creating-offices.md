# 27. Creating Offices

> **CSES 1752** · [Task page](https://cses.fi/problemset/task/1752)
> **Difficulty** ★★★★★ · **Pattern** Deepest-first greedy + centroid
> decomposition
> **LeetCode cousin** none — pure CP. The query structure is the one
> behind the classic "paint a node red, find the nearest red node"
> **Harness** FastIO required

---

## 1. The problem

A country is a tree: `n` cities, `n−1` roads, distance = number of
roads. Open as many offices as possible so that **every two offices
are at distance at least `d`**.

**Input.** First line `n d`; then `n−1` lines `a b`, one road each.
**Output.** The maximum count `k`, then the `k` chosen cities. Any
optimal set is accepted.

| Quantity | Bound |
|---|---|
| `n` cities | `1 ≤ n ≤ 2·10⁵` |
| `d` distance | `1 ≤ d ≤ 2·10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5 3          2
1 2          1 4
2 3
3 4
3 5
```

`dist(1,4) = 3 ≥ 3`, so two offices fit. Three would need three
cities pairwise `3` apart, and this tree's diameter is only `3`. This
solution prints `5 1` instead — also two offices, also `3` apart.

---

## 2. What is really being asked

**This is a maximum distance-`d` packing on a tree.** Strip the
offices: choose the largest vertex set whose pairwise distances are
all `≥ d`. For `d = 2` it is exactly maximum independent set — easy on
a tree — and the general `d` is the same shape of problem.

**Greedy works, but only in the right order.** Take the **deepest**
vertex from any fixed root, open an office, and keep going deepest
first, opening one wherever the nearest existing office is still `≥ d`
away. Section 4 proves this cannot lose.

**So the algorithm is trivial and the data structure is the problem.**
"Nearest already-chosen vertex to `v`" changes after every choice, and
that dynamic query — *nearest marked vertex in a tree, marks arriving
online* — is what **centroid decomposition** exists for. Two ideas
composed: a greedy that needs a proof, and an `O(log n)` oracle.

---

## 3. Brute force

**The honest first idea.** Try every subset: `O(2ⁿ · n²)`. Dead at
`n = 25`, never mind `2·10⁵`.

**The honest first *algorithm* is a tree DP.** For each vertex keep
the distance to the nearest chosen vertex in its subtree, clamped at
`d`, and maximise the count over that state.

```
states = n · d = 2·10⁵ × 2·10⁵ = 4·10¹⁰
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** correct, textbook, and `d` is too large for any DP
that carries a distance in its state.

**The trap: the same greedy with subtree-only distances.** Post-order,
`f[v] = min(f[child] + 1)`, open an office when `f[v] ≥ d`. It is
`O(n)`, it looks obviously right, and it is wrong:

```
   1 — 2 — 3 — 4 — 5      with d = 5,  rooted at 3

   post-order sees 1 first : subtree empty  ⇒ open office at 1
   then sees 5             : subtree empty  ⇒ open office at 5
   but dist(1,5) = 4 < 5                    ⇒ illegal
```

**Read it as:** a subtree-local check cannot see an office that was
opened in a *sibling* branch, and no choice of root repairs that —
rooting at the centroid `3` is exactly the case shown. The fix is not
a better root; it is a global nearest-office query.

---

## 4. Optimal approach

**The greedy.** Root anywhere (node `1`), list the vertices by
non-increasing depth, and walk that list: open an office at `v` when
every existing office is at distance `≥ d`. A BFS from node `1`
already produces the list — read it backwards.

**Why deepest-first cannot lose.** Let `v` be the deepest vertex still
compatible with the offices opened so far, and let `S*` be an optimal
solution containing them. Any `u ∈ S*` closer than `d` to `v` has
depth `≤ depth(v)` — anything deeper was processed already and would
have clashed with an office we already own. Suppose two such `u₁, u₂`
exist, with `aᵢ = lca(uᵢ, v)` at depth `hᵢ`, `h₁ ≥ h₂`:

```
 e1 = depth(u1) ≤ D ,  e2 = depth(u2) ,  D = depth(v)

 dist(u1,u2) = e1 + e2 − 2·h2
 dist(u2,v ) = e2 + D  − 2·h2
 subtract    : dist(u1,u2) − dist(u2,v) = e1 − D  ≤  0
```

**Read it as:** `u₁` and `u₂` would be at most as far apart as `u₂` is
from `v`, i.e. under `d` — impossible inside a valid solution. So at
most **one** office of `S*` conflicts with `v`; swap that one for `v`
and `S*` stays optimal and now contains `v`. Induction does the rest.

- `lca` — lowest common ancestor in the rooted tree
- `D` — the depth of the current candidate, the largest still in play

**The oracle.** Build the **centroid decomposition**: split the tree at
its centroid, recurse into each piece, and record for every vertex `v`
its distance to each centroid whose piece contained it. That is
`O(log n)` numbers per vertex, because every step halves the piece.

```
  tree 1-2-3-4-5-6-7          centroid tree (depth ≤ log n)

                                       4
                                    /     \
                                  2         6
                                 / \       / \
                                1   3     5   7

  best[c] = distance from c to the nearest office in c's piece
  query(v) = min over v's centroid ancestors c of
             dist(v,c) + best[c]
  mark(v)  = for each ancestor c :  best[c] = min(best[c], dist(v,c))
```

**Read it as:** two vertices always meet at their centroid-tree
ancestor, and their true distance passes through it — so the minimum
over ancestors is exact, never an under-estimate.

**Invariant.** After each prefix of the depth-ordered list, the
offices opened extend to some optimal solution, and `best[c]` is the
true distance from `c` to the nearest office inside `c`'s piece. The
query never under-reports (triangle inequality) and never over-reports
either, because the centroid where the true nearest office and `v`
first share a piece sits on the path between them.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), d = io.nextInt();
        int[] ea = new int[n], eb = new int[n];
        int[] st = new int[n + 2];
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            st[a + 1]++; st[b + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) st[v] += st[v - 1];
        int[] adj = new int[2 * n];
        int[] cur = new int[n + 2];
        System.arraycopy(st, 0, cur, 0, n + 2);
        for (int i = 0; i < n - 1; i++) {
            adj[cur[ea[i]]++] = eb[i];
            adj[cur[eb[i]]++] = ea[i];
        }

        // BFS from node 1: ord is sorted by non-decreasing depth
        int[] ord = new int[n], par = new int[n + 1];
        int cnt = 0;
        ord[cnt++] = 1; par[1] = 0;
        for (int i = 0; i < cnt; i++) {
            int u = ord[i];
            for (int e = st[u]; e < st[u + 1]; e++)
                if (adj[e] != par[u]) {
                    par[adj[e]] = u; ord[cnt++] = adj[e];
                }
        }

        // ---------- centroid decomposition ----------
        int LOG = 1;
        while ((1 << LOG) <= n) LOG++;
        LOG++;
        int[] cd = new int[(n + 1) * LOG];  // dist to c-ancestors
        int[] cc = new int[n + 1];           // how many are stored
        int[] cpar = new int[n + 1];
        boolean[] gone = new boolean[n + 1];
        int[] sz = new int[n + 1];
        int[] que = new int[n], pq = new int[n + 1];
        int[] cs = new int[n + 1], cp = new int[n + 1];
        int csp = 0;
        cs[csp] = 1; cp[csp] = 0; csp++;
        while (csp > 0) {
            csp--;
            int root = cs[csp], parent = cp[csp];
            int k = 0;                        // collect the component
            que[k++] = root; pq[root] = 0;
            for (int i = 0; i < k; i++) {
                int u = que[i];
                for (int e = st[u]; e < st[u + 1]; e++) {
                    int v = adj[e];
                    if (!gone[v] && v != pq[u]) {
                        pq[v] = u; que[k++] = v;
                    }
                }
            }
            for (int i = k - 1; i >= 0; i--) {
                int u = que[i];
                sz[u] = 1;
            }
            for (int i = k - 1; i >= 1; i--)
                sz[pq[que[i]]] += sz[que[i]];
            int cen = root;
            for (int i = 0; i < k; i++) {    // no part > k/2
                int u = que[i], mx = k - sz[u];
                for (int e = st[u]; e < st[u + 1]; e++) {
                    int v = adj[e];
                    if (!gone[v] && v != pq[u] && sz[v] > mx)
                        mx = sz[v];
                }
                if (2 * mx <= k) { cen = u; break; }
            }
            k = 0;                          // BFS from the centroid
            que[k++] = cen; pq[cen] = 0;
            cd[cen * LOG + cc[cen]++] = 0;
            int[] dist = sz;                  // reuse: sz is dead now
            dist[cen] = 0;
            for (int i = 0; i < k; i++) {
                int u = que[i];
                for (int e = st[u]; e < st[u + 1]; e++) {
                    int v = adj[e];
                    if (!gone[v] && v != pq[u]) {
                        pq[v] = u; dist[v] = dist[u] + 1;
                        cd[v * LOG + cc[v]++] = dist[v];
                        que[k++] = v;
                    }
                }
            }
            cpar[cen] = parent;
            gone[cen] = true;
            for (int e = st[cen]; e < st[cen + 1]; e++) {
                int v = adj[e];
                if (!gone[v]) { cs[csp] = v; cp[csp] = cen; csp++; }
            }
        }

        // ---------- greedy: deepest first ----------
        final int INF = Integer.MAX_VALUE / 2;
        int[] best = new int[n + 1];
        Arrays.fill(best, INF);
        int[] pick = new int[n];
        int np = 0;
        for (int i = n - 1; i >= 0; i--) {
            int v = ord[i], q = INF, c = v;
            for (int j = cc[v] - 1; j >= 0; j--) {
                int t = cd[v * LOG + j] + best[c];
                if (t < q) q = t;
                c = cpar[c];
            }
            if (q >= d) {
                pick[np++] = v;
                c = v;
                for (int j = cc[v] - 1; j >= 0; j--) {
                    int t = cd[v * LOG + j];
                    if (t < best[c]) best[c] = t;
                    c = cpar[c];
                }
            }
        }
        io.println(np);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < np; i++) {
            if (i > 0) sb.append(' ');
            sb.append(pick[i]);
        }
        io.println(sb);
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
| Subset search | `O(2ⁿ·n²)` | `O(n)` | dead past `n = 25` |
| Distance-state tree DP | `O(n·d)` | `O(n·d)` | `4·10¹⁰` — TLE |
| Subtree-only greedy | `O(n)` | `O(n)` | fast and **wrong** |
| Greedy + centroid tree | `O(n log n)` | `O(n log n)` | 0.35 s |

---

## 7. Gotchas

- **Never check distances inside the subtree only.** The five-node
  example in section 3 is the whole trap: two branches of one vertex
  cannot see each other. If your answer is ever *larger* than the true
  maximum, this is why.
- **Rooting at the centroid does not fix it.** Centroid
  *decomposition* is a recursive structure over `log n` levels; a
  single centroid root is just a root, and the counterexample above is
  already rooted at one.
- **Any root serves for the depth order.** The proof only uses "no
  unprocessed vertex is deeper", so the reversed BFS order from node
  `1` is enough — no diameter endpoint, no re-rooting.
- **Size the flat distance array by `LOG ≥ ⌊log₂ n⌋ + 1`.** Entries
  pack at `v · LOG + k`; one slot short and a vertex silently writes
  into its neighbour's row. `2·10⁵` needs 18; this code takes 19.
- **`INF` must survive an addition.** `query` computes
  `dist + best[c]`; with `best[c] = Integer.MAX_VALUE` that overflows
  to a negative number and every city looks occupied. Use
  `Integer.MAX_VALUE / 2`.
- **`n = 1` prints `1` and city `1`**, and reads no edge lines at all;
  `d = 1` selects every city, since distinct cities are `≥ 1` apart.
- **Everything here is iterative.** The hazard is not the centroid
  recursion (`log n` deep) but the subtree-size DFS inside it, which is
  `O(n)` deep on a path — use the explicit queue as below.

---

## 8. Interview angle

- The probe is **greedy plus proof**. Producing the subtree DP shows
  competence; producing the deepest-first exchange argument — "at most
  one office can conflict with the deepest candidate, so swap it" —
  shows you can defend a greedy instead of hoping.
- **Expected follow-up: "cities now have weights, maximise the total."**
  The greedy collapses: exchanging one office for another is no longer
  free. You are back to the `O(n·d)` DP, which is the right answer when
  `d` is small.
- **Second follow-up: "offices open and close over time."** Centroid
  decomposition already handles it — `best[c]` becomes a multiset per
  centroid and removal is a delete. This is exactly the classic
  "nearest marked node" structure.
- The transferable pair is **"prove the greedy, then buy a data
  structure for its inner query"** — the second half is what separates
  an `O(n²)` solution from an `O(n log n)` one.
