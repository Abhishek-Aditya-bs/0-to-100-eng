# 12. MST Edge Set Check

> **CSES 3408** · [Task page](https://cses.fi/problemset/task/3408)
> **Difficulty** ★★★★★ · **Pattern** weight-class contraction + query DSU
> **LeetCode cousin** LC 1489 *Find Critical and Pseudo-Critical Edges in
> MST*, generalised from one edge to a whole set
> **Harness** FastIO required

---

## 1. The problem

A connected, simple, weighted graph with edges numbered `1 … m`. For
each of `q` edge sets, decide whether **all** its edges can belong to
**one and the same** minimum spanning tree.

**Input.** First line `n m q`, then `m` lines `a b w`, then `2q` lines:
a size line and a line of edge indices per set. Total size ≤ `m`.
**Output.** `YES` or `NO` per set.

| Quantity | Bound |
|---|---|
| `n` nodes / `m` edges | `1 ≤ n ≤ 10⁵`, `1 ≤ m ≤ 2·10⁵` |
| `q` sets / weight `w` | `1 ≤ q ≤ 2·10⁵`, `1 ≤ w ≤ 10⁹` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
graph      the 4 sets   Output   why
5 6 4      3            YES      {2,3,4}: weights 2,2,1, and e5
1 2 4      2 3 4                          or e6 completes it
1 3 2      1            NO       {1}: (1,2,4) is in no MST at all
2 4 2      1            YES      {2,6}: they sit in different
3 4 1      2                              weight classes
3 5 3      2 6          NO       {5,6}: both weigh 3, and together
4 5 3      2                              they close a cycle
           5 6
```

The MST weight is `8`. Set 4 is the interesting one: edges 5 and 6 each
appear in *some* MST, yet taking both closes a cycle with the weight-1
edge `(3,4)` — no MST holds both.

---

## 2. What is really being asked

**This is not problem 11 applied `k` times.** Set 4 of the sample is
two edges that each pass the single-edge test and fail together. The
question is joint feasibility, and every conflict lives *inside* one
weight class.

**The structural fact that makes it tractable.** For weight class `w`,
contract every connected component of `G(<w)` — the subgraph of edges
strictly lighter than `w` — into one node. The class's own edges then
form a multigraph `G_w` on those contracted nodes. Any MST picks a
**spanning forest of `G_w`**, and whichever forest it picks the
components afterwards are identical. The classes never interact.

```
F ⊆ some MST
   ⇔  for every weight w,
      F_w is acyclic in  G_w = contract( components of G(<w) )
```

**Read it as:** a set is feasible exactly when, weight by weight, its
edges form a forest on the contracted graph.

- `F_w` — the edges of `F` whose weight is `w`.
- "Acyclic" bans self-loops: an edge whose endpoints landed in the
  *same* contracted node is a loop, which is problem 11's `NO`.
- Two class edges joining the same pair of contracted nodes are
  parallel — also a cycle. That is exactly sample set 4.

---

## 3. Brute force

**Idea 1 — force the set, then finish greedily.** Union the set's
edges (rejecting if they already cycle), run Kruskal over the rest in
increasing weight, and compare the total to the unconstrained MST
weight; equal ⇒ `YES`. Correct.

**Cost.** One full Kruskal pass per query after a single global sort.

```
one pass  ≈ 2·10⁵ union/find steps
q passes  = 2·10⁵ × 2·10⁵ = 4·10¹⁰ steps
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Idea 2 — the tempting wrong one.** Run problem 11's per-edge test and
answer `YES` when every listed edge passes. `O(m α)`, fast and
**wrong**: sample set 4 is two individually-valid edges that cannot
coexist. The fix is to ask what resource they compete for — a weight
class.

**Read the constraint line.** "The total number of edges in all sets is
at most `m`" is the problem telling you the intended cost is `O(1)`
amortised per *listed* edge: no per-query work scaling with `n` or `m`.

---

## 4. Optimal approach

Two ideas composed: **the Kruskal weight-class contraction** from
problem 11, now recorded rather than merely tested, and **a per-query
union-find over the contracted labels** that checks acyclicity in
`O(α)` per listed edge.

```
  class   components of G(<w)      the class's edges, contracted
  -----   -------------------      ----------------------------
  w=1     {1} {2} {3} {4} {5}      (3,4)      3 — 4
  w=2     {1} {2} A {5}            (1,3) → 1—A   (2,4) → 2—A
  w=3     B {5}                    (3,5) → B—5   (4,5) → B—5
  w=4     C                        (1,2) → self-loop on C

     A = {3,4}     B = {1,2,3,4}     C = everything

  {5,6} → B—5 and B—5 : parallel pair ⇒ cycle ⇒ NO
  {1}   → self-loop on C             ⇒ cycle ⇒ NO
  {2,6} → 1—A and B—5, different classes, each a forest ⇒ YES
```

1. Sort edges by weight and sweep the classes upward with a global
   DSU, exactly as in problem 11.
2. **Before merging** a class, record its edges' contracted endpoints
   `ra[i]`, `rb[i]`, handing every distinct DSU root met inside this
   class a **fresh, globally unique integer label**. Then merge.
3. Per query, feed the recorded label pairs into a second DSU: a pair
   with `ra == rb`, or one that closes a cycle, means `NO`.
4. Reset that second DSU **lazily**, with a per-query stamp —
   `Arrays.fill` over a `2m` label space for `2·10⁵` queries would be
   `8·10¹⁰` writes on its own.

**Why the labels must be fresh per class.** A query lists its edges in
arbitrary order, so classes arrive interleaved. Index the second DSU by
*node id* and two classes can name the same node as a component root —
then the lazy reset clobbers one class's state the moment the other
touches that node. A new label per (class, root) pair puts each class
in a disjoint integer range, so one stamp per query suffices and edges
may arrive in any order. At most 2 labels per edge, so `2m` in all.

**Invariant.** *When a class is labelled, the global DSU is exactly the
component structure of `G(<w)`; each label names one of those
components, and no label is ever reused by a different class.*

**Why the criterion is correct.** For any MST `T` and any `w`, `T`'s
edges lighter than `w` connect the same vertex sets as *all* edges
lighter than `w` — otherwise swap a heavy tree edge for a light
non-tree edge and beat `T`. So contracting `G(<w)`'s components
contracts connected *subtrees* of `T`, and contracting subtrees of a
tree leaves a tree: `T`'s weight-`w` edges are acyclic in `G_w`, hence
so is any subset. Conversely, if every `F_w` is acyclic, run Kruskal
taking `F_w` first inside each class — none is rejected, the forest
extends, and Kruskal under any tie-break yields an MST.

---

## 5. Java solution

Two disjoint-set structures: the global one sweeps weight classes with
union by size, and the query one (`p2`, `stamp`) lives over the label
space and resets lazily against the query number.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {
    static int[] par, sz, p2, stamp;

    static int find(int x) {          // global DSU, path halving
        while (par[x] != x) { par[x] = par[par[x]]; x = par[x]; }
        return x;
    }

    static int f2(int x, int tk) {    // query DSU, lazily reset
        if (stamp[x] != tk) { stamp[x] = tk; p2[x] = x; return x; }
        while (p2[x] != x) { p2[x] = p2[p2[x]]; x = p2[x]; }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), q = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        long[] key = new long[m];     // (w << 18) | edge index
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt(); eb[i] = io.nextInt();
            key[i] = ((long) io.nextInt() << 18) | i;
        }
        Random rnd = new Random(12345);
        for (int i = m - 1; i > 0; i--) {      // beat Trap 4
            int j = rnd.nextInt(i + 1);
            long t = key[i]; key[i] = key[j]; key[j] = t;
        }
        Arrays.sort(key);

        par = new int[n + 1]; sz = new int[n + 1];
        int[] lab = new int[n + 1], mark = new int[n + 1];
        for (int v = 1; v <= n; v++) { par[v] = v; sz[v] = 1; }
        int[] ra = new int[m], rb = new int[m];
        int nl = 0, cls = 0, k = 0;      // nl = labels minted
        while (k < m) {
            long w = key[k] >>> 18;
            int j = k;
            while (j < m && (key[j] >>> 18) == w) j++;
            cls++;
            for (int t = k; t < j; t++) {      // label the class
                int i = (int) (key[t] & 0x3FFFF);
                int x = find(ea[i]);
                if (mark[x] != cls) { mark[x] = cls; lab[x] = ++nl; }
                ra[i] = lab[x];
                int y = find(eb[i]);
                if (mark[y] != cls) { mark[y] = cls; lab[y] = ++nl; }
                rb[i] = lab[y];
            }
            for (int t = k; t < j; t++) {      // then merge it
                int i = (int) (key[t] & 0x3FFFF);
                int x = find(ea[i]), y = find(eb[i]);
                if (x == y) continue;
                if (sz[x] < sz[y]) { int s = x; x = y; y = s; }
                par[y] = x; sz[x] += sz[y];
            }
            k = j;
        }

        p2 = new int[nl + 1]; stamp = new int[nl + 1];
        for (int qq = 1; qq <= q; qq++) {
            int c = io.nextInt();
            boolean good = true;
            for (int t = 0; t < c; t++) {
                int id = io.nextInt() - 1;
                if (!good) continue;           // still drain the line
                int x = f2(ra[id], qq), y = f2(rb[id], qq);
                if (x == y) { good = false; continue; }
                p2[y] = x;
            }
            io.println(good ? "YES" : "NO");
        }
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
| Forced Kruskal per query | `O(q·m·α)` | `O(n+m)` | ~400 s, TLE |
| Per-edge test only | `O(m α)` | `O(n+m)` | fast, **wrong** |
| Contract + query DSU | `O(m log m + Σ\|F\| α)` | `O(n+m)` | 0.33 s, AC |

`Σ|F| ≤ m` by the statement, so the query phase is linear overall.
Measured at `n = 10⁵`, `m = q = 2·10⁵`: 0.33 s, and 0.24 s when every
weight is equal (a single giant class).

---

## 7. Gotchas

- **Checking each edge separately is wrong**, and it is the failure
  mode this problem exists to catch. Sample set `{5,6}` is two
  individually-valid edges that cannot share an MST.
- **Fresh labels per weight class, not node ids.** Classes interleave
  inside a query, so a node-indexed query DSU lets one class's lazy
  reset destroy another's state. It passes the sample and fails on a
  four-node graph — the bug that costs an hour.
- **Reset the query DSU lazily**, by comparing `stamp[x]` against the
  query number and re-initialising one slot at a time.
- **Drain the whole set even after `NO`**, or every later query reads
  shifted input. The `continue` does that; an early `break` would not.
- **Edge indices are 1-based**, so subtract one; `(w << 18) | i` needs
  `m < 2¹⁸ = 262144`, true at `m ≤ 2·10⁵`.
- **Labels reach `2m`**, not `n`: size `p2` and `stamp` by the label
  counter, never by the node count.

---

## 8. Interview angle

- The probe is whether you can state the **weight-class decomposition
  lemma**: for every MST and every `w`, the components formed by edges
  lighter than `w` are the same. Say that sentence and the rest of the
  design is bookkeeping.
- Expected follow-up: **"which single edges are in *every* MST?"** In
  some MST *and* a bridge in its own contracted multigraph `G_w` —
  which is problem 11 plus a bridge-finding pass per class.
- Second follow-up: **"how many MSTs are there?"** Multiply the
  spanning-forest counts of each `G_w` (Matrix-Tree per class) — the
  independence of the classes is what licenses the multiplication, and
  that is the same lemma again.
- Transfers to **LC 1489**; the lazily-reset stamped DSU is reusable in
  any "many small independent queries over one shared structure"
  problem where clearing state would dominate the runtime.
