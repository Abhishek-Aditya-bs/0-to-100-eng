# 18. Tree Isomorphism II

> **CSES 1701** · [Task page](https://cses.fi/problemset/task/1701)
> **Difficulty** ★★★★★ · **Pattern** Centroid rooting + AHU canonical form
> **LeetCode cousin** none — pure CP (951 is the rooted, binary case)
> **Harness** FastIO required

---

## 1. The problem

You get `t` test cases. Each gives `n`, then two **unrooted** trees on
`n` nodes, each as `n − 1` edges. Print `YES` if they are isomorphic,
`NO` otherwise. Identical input to problem 17 — the only change is that
node `1` is no longer a designated root.

**Input** — `t`, then per test: `n`, then `n − 1` edge lines for tree
one, then `n − 1` edge lines for tree two. **Output** — one `YES` or
`NO` per test.

| Quantity | Range |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n` | `2 ≤ n ≤ 10⁵` |
| Σ `n` over all tests | `≤ 10⁵` |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input
2
3
1 2
2 3
1 2
1 3
3
1 2
2 3
1 3
3 2

Output
YES
YES
```

Compare with problem 17, which printed `NO` for test 1 on the *same
input*. As rooted trees a chain below the root differs from a root with
two leaves; as unrooted trees both are just a path of three nodes.

---

## 2. What is really being asked

**Problem 17 is solved. The only missing piece is a root.** Once both
trees are rooted, AHU canonical ids answer the question in linear time.
So the question becomes: how do you pick a root in tree `A` and a root
in tree `B` that an isomorphism would have to line up?

**Picking node `1` does not work,** because node numbers are exactly
the information isomorphism is allowed to destroy. You need a root
defined by *structure* — a node that any isomorphism is forced to map
to the corresponding node of the other tree.

**The centroid is that node.** A centroid is a node whose removal
leaves no component with more than `n/2` nodes. It is defined purely by
component sizes, and an isomorphism preserves component sizes, so it
maps centroids to centroids. That makes it a legal anchor, and it is
the whole trick of this problem.

---

## 3. Brute force

**The honest first idea.** Root tree `A` at node `1`. Try rooting tree
`B` at every one of its `n` nodes and run the rooted isomorphism check
each time; if any root matches, print `YES`.

**Cost.** Time `O(n²)` per test, space `O(n)`.

```
n = 10⁵  ⇒  n² = 10¹⁰ node visits in one test
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** it is correct and it is only `n` times too slow — so
the fix is not a new algorithm, it is cutting `n` candidate roots down
to a constant number. Two, as it turns out.

The even more naive version, trying all `n!` labellings, is what the
stress test uses as an oracle at `n ≤ 7`; it is not an approach.

---

## 4. Optimal approach

**Every tree has exactly one or two centroids, and two centroids are
always adjacent.** That is the fact the whole solution stands on.

```
   path of 4 nodes: 1—2—3—4        n = 4,  n/2 = 2

     remove 1 → pieces {3}          max 3 > 2   not a centroid
     remove 2 → pieces {1}, {2}     max 2 ≤ 2   CENTROID
     remove 3 → pieces {2}, {1}     max 2 ≤ 2   CENTROID
     remove 4 → pieces {3}          max 3 > 2   not a centroid

   two centroids, 2 and 3, and they are neighbours
```

**Read it as:** "centroid" is a statement about the sizes of the pieces
left behind, and sizes survive relabelling — which is precisely why
this is a legal way to choose a root.

- `n/2` is integer division; for odd `n` the test `≤ ⌊n/2⌋` is the
  right one and yields exactly one centroid
- the piece "above" `v` has `n − sub[v]` nodes, where `sub` is the
  subtree size in an arbitrary rooting

### Putting it together

Let `C(A)` and `C(B)` be the two centroid sets. Any isomorphism maps
`C(A)` onto `C(B)`, so:

1. If `|C(A)| ≠ |C(B)|`, print `NO` immediately. This really happens:
   at `n = 4` a path has two centroids and a star has one.
2. If both have one centroid, compare `canon(A, c_A)` with
   `canon(B, c_B)`. One AHU call each.
3. If both have two, an isomorphism must send `c_A[0]` to *one* of
   `B`'s two centroids, so answer `YES` iff `canon(A, c_A[0])` equals
   `canon(B, c_B[0])` **or** `canon(B, c_B[1])`.

```
   sample test 1:  A = path 1—2—3        B = star, 1—2 and 1—3

     C(A) = {2}                      C(B) = {1}
     canon(A, 2): root 2, children 1 and 3, both leaves → "0,0,"
     canon(B, 1): root 1, children 2 and 3, both leaves → "0,0,"
     equal ids  ⇒  YES

   (rooted at node 1, problem 17 called these two different — the
    centroid is what erases that false distinction)
```

### The steps

1. Read both trees into flat `head / next / to` arrays.
2. Root each at node `1` with an **iterative BFS**, accumulate `sub[]`
   by walking the visit order backwards, and collect the nodes whose
   largest piece is `≤ n/2`. That is `O(n)` and needs no recursion —
   a `10⁵`-node path would overflow the stack (toolkit trap 5).
3. Run AHU from the chosen centroid(s), sharing **one dictionary**
   across all the `canon` calls of that test.
4. Compare ids per the three cases above.

**Invariant.** `canon(T, r)` depends only on the isomorphism class of
`T` rooted at `r` — that is problem 17's invariant, unchanged. This
problem adds only the second invariant: the centroid set is preserved
by every isomorphism, so rooting there is a canonical choice.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;

public class Main {

    // adjacency in three flat arrays; no objects in the hot loops
    static class Tree {
        int n;
        int[] head, nxt, to;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        StringBuilder out = new StringBuilder();
        while (t-- > 0) {
            int n = io.nextInt();
            Tree a = read(io, n), b = read(io, n);
            int[] ca = centroids(a), cb = centroids(b);
            HashMap<String, Integer> map = new HashMap<>();
            boolean ok;
            if (ca.length != cb.length) {
                ok = false;
            } else if (ca.length == 1) {
                ok = canon(a, ca[0], map) == canon(b, cb[0], map);
            } else {
                int x = canon(a, ca[0], map);
                ok = x == canon(b, cb[0], map)
                        || x == canon(b, cb[1], map);
            }
            out.append(ok ? "YES" : "NO").append('\n');
        }
        System.out.print(out);
        System.out.flush();
    }

    static Tree read(FastIO io, int n) throws IOException {
        Tree t = new Tree();
        t.n = n;
        t.head = new int[n + 1];
        Arrays.fill(t.head, -1);
        t.nxt = new int[2 * (n - 1)];
        t.to = new int[2 * (n - 1)];
        int ec = 0;
        for (int i = 0; i < n - 1; i++) {
            int x = io.nextInt(), y = io.nextInt();
            t.to[ec] = y; t.nxt[ec] = t.head[x]; t.head[x] = ec++;
            t.to[ec] = x; t.nxt[ec] = t.head[y]; t.head[y] = ec++;
        }
        return t;
    }

    // BFS order + parents, rooted wherever you ask
    static int[] bfs(Tree t, int root, int[] par) {
        int n = t.n;
        int[] order = new int[n];
        boolean[] seen = new boolean[n + 1];
        int qt = 0;
        order[qt++] = root; seen[root] = true; par[root] = 0;
        for (int qh = 0; qh < qt; qh++) {
            int u = order[qh];
            for (int e = t.head[u]; e != -1; e = t.nxt[e]) {
                int v = t.to[e];
                if (seen[v]) continue;
                seen[v] = true;
                par[v] = u;
                order[qt++] = v;
            }
        }
        return order;
    }

    // the 1 or 2 nodes whose removal leaves no piece bigger than n/2
    static int[] centroids(Tree t) {
        int n = t.n;
        int[] par = new int[n + 1];
        int[] order = bfs(t, 1, par);
        int[] sub = new int[n + 1];
        for (int i = 1; i <= n; i++) sub[i] = 1;
        for (int i = n - 1; i >= 1; i--) {
            int v = order[i];
            sub[par[v]] += sub[v];
        }
        int[] res = new int[2];
        int cnt = 0;
        for (int v = 1; v <= n && cnt < 2; v++) {
            int mx = n - sub[v];                 // the piece above v
            for (int e = t.head[v]; e != -1; e = t.nxt[e]) {
                int u = t.to[e];
                if (u == par[v]) continue;
                if (sub[u] > mx) mx = sub[u];    // a piece below v
            }
            if (mx <= n / 2) res[cnt++] = v;
        }
        return Arrays.copyOf(res, cnt);
    }

    // AHU canonical id of t rooted at `root`, ids shared via `map`
    static int canon(Tree t, int root, HashMap<String, Integer> map) {
        int n = t.n;
        int[] par = new int[n + 1];
        int[] order = bfs(t, root, par);
        int[] id = new int[n + 1];
        int[] buf = new int[n];
        StringBuilder sb = new StringBuilder();
        for (int i = n - 1; i >= 0; i--) {
            int u = order[i], k = 0;
            for (int e = t.head[u]; e != -1; e = t.nxt[e]) {
                int v = t.to[e];
                if (v == par[u]) continue;
                buf[k++] = id[v];
            }
            Arrays.sort(buf, 0, k);              // shape, not labels
            sb.setLength(0);
            for (int j = 0; j < k; j++) sb.append(buf[j]).append(',');
            String key = sb.toString();
            Integer got = map.get(key);
            if (got == null) { got = map.size(); map.put(key, got); }
            id[u] = got;
        }
        return id[root];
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
| Try all `n` roots | `O(n²)` | `O(n)` | ~100 s — TLE |
| Centroid + AHU | `O(n log n)` | `O(n)` | 0.16 s — AC |

At most three `canon` calls per test, each linear apart from the
per-node sort of child ids.

---

## 7. Gotchas

- **Two centroids is the case that fails.** Handling only one and
  silently taking `c[0]` passes the sample — the sample's trees have
  one centroid each — and then fails on any even-length path. Test
  `n = 2` by hand: both nodes are centroids.
- **Compare against *both* of `B`'s centroids.** Matching `c_A[0]` to
  `c_B[0]` alone rejects isomorphic trees whose centroid pair happens
  to be discovered in the opposite order.
- **Different centroid counts is an immediate `NO`**, and it is a real
  discriminator, not just an optimisation.
- **The largest piece at `v` is `max(n − sub[v], largest child sub)`.**
  Forgetting the `n − sub[v]` term marks every leaf a centroid.
- **Share the dictionary across all `canon` calls in a test**, exactly
  as in problem 17, or the ids are not comparable.
- **One `StringBuilder` for all `t` answers** — `t` reaches `1000`
  (trap 2).

---

## 8. Interview angle

- The transferable idea is **"canonicalise by finding an
  isomorphism-invariant anchor"**. Unrooted trees get the centroid;
  circular strings get the smallest rotation (Booth's algorithm);
  polygons get the lexicographically least turning sequence. Naming
  that family is a stronger answer than the centroid itself.
- **Expect "why the centroid and not the highest-degree node?"** —
  because degree is invariant but not *unique*: many nodes can share
  the maximum degree, so it does not cut the candidate roots to a
  constant. The centroid's one-or-two guarantee is the whole point.
  The tree *center* (midpoint of the diameter) is the other legal
  choice and also comes in ones and twos.
- **Then "does this generalise to graphs?"** No — general graph
  isomorphism has no known polynomial algorithm (Babai's quasi-poly
  bound is the state of the art). Trees are the tractable case
  precisely because the canonical form composes bottom-up.
- Transfers to LeetCode 652 and 951, and to any "are these two
  structures the same up to relabelling" dedup problem — the reflex is
  *canonical form, then equality*, never pairwise matching.
