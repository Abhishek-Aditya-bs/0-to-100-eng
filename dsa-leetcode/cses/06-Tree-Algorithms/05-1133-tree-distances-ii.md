# 05. Tree Distances II

> **CSES 1133** · [Task page](https://cses.fi/problemset/task/1133)
> **Difficulty** ★★★★☆ · **Pattern** Rerooting DP, invertible sum
> **LeetCode cousin** Sum of Distances in Tree (834)
> **Harness** FastIO required

---

## 1. The problem

You are given a tree with `n` nodes. For **every** node, print the sum
of its distances to all other nodes, distance being the edge count on
the unique path between them.

**Input** — line 1 holds `n`. The next `n-1` lines each hold two
integers `a b`, an edge between `a` and `b`.

**Output** — `n` integers: for each node `1, 2, …, n`, the sum of
distances from that node to every other node.

| Quantity | Range |
|---|---|
| `n` (nodes) | `1 ≤ n ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Answer magnitude | up to ~`2·10¹⁰` — needs `long` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input
5
1 2
1 3
3 4
3 5

Output
6 9 5 8 8
```

From node 1 the distances are `1,1,2,2` → 6. From node 3 they are
`1,2,1,1` → 5, the smallest — node 3 sits nearest the centre of mass.
From node 2 everything is one edge further than from node 1, over four
other nodes, so `6 + 4 - 1 = 9`.

---

## 2. What is really being asked

**This is file 04 with `max` replaced by `Σ`, and that swap makes it
easier.** Max is not invertible: excluding one child means remembering
the top two. Sum **is** invertible — excluding a child is a
subtraction. That collapses the whole out-tree pass into one identity.

**What changes when the root moves one edge?** Move the root from `p`
to its child `c`. Every node inside `c`'s subtree gets one edge
*closer*, every node outside gets one edge *farther*, and nothing else
changes — every path either crosses the edge `(p,c)` or does not.

```
ans[c] = ans[p] - sz[c] + (n - sz[c])
       = ans[p] + n - 2·sz[c]
```

**Read it as:** shifting the root across one edge costs `+1` for the
`n - sz[c]` nodes left behind and pays `-1` for the `sz[c]` nodes you
moved toward.

- `sz[c]` — number of nodes in `c`'s subtree under the original root
- `ans[v]` — the answer for node `v`, a `long`

**So the whole problem is three linear sweeps:** subtree sizes,
`ans[root] = Σ depth[v]`, then propagate the identity down. No
top-two, no exclusion bookkeeping, no second aggregate.

---

## 3. Brute force

**The honest first idea.** BFS from every node and sum the distance
array you get.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n · (n + m) ≈ 2·10⁵ · 4·10⁵ = 8·10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~800 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `n` full traversals is five orders of magnitude over
budget, so `n` answers must come out of a constant number of passes.

- `m` — edge count, exactly `n - 1`

**The half-fix that still fails.** Computing `ans[1]` in `O(n)` and
then each other node from scratch is still `O(n²)`. The saving must
come from deriving `ans[c]` **from `ans[p]`** in `O(1)`.

---

## 4. Optimal approach

The rerooting step, drawn as the edge being crossed:

```
 crossing edge (p ─ c) moves the root one step down

   ┌─────────────────────┐ ┌─────────────────────┐
   │   everything else   │ │     subtree(c)      │
   │     n - sz[c]       │ │       sz[c]         │
   │       nodes         │ │       nodes         │
   └──────────┬──────────┘ └──────────┬──────────┘
        each gets +1              each gets -1
              │                         │
              ▼                         ▼
       ans[c] = ans[p] + (n - sz[c]) - sz[c]
              = ans[p] + n - 2·sz[c]
```

**Read it as:** one edge crossed, two bulk updates, `O(1)` work — the
sum aggregate lets you settle a whole side of the tree with a single
multiply-free expression.

The two-pass shape, spelled out:

```
 PASS 1  reverse BFS order   (children before parents)
         sz[v] = 1 + Σ sz[child]
         depth was already filled during the BFS itself

 PASS 2  forward BFS order   (parents before children)
         ans[1] = Σ depth[v]                      ← seed
         ans[c] = ans[p] + n - 2·sz[c]            ← slide
```

**Read it as:** pass 1 measures how heavy each subtree is; pass 2
walks the tree from the root outward, sliding the answer across one
edge at a time.

- `depth[v]` — edges from the root to `v`, filled by the BFS
- the seed `ans[1] = Σ depth[v]` is the only place a real sum is
  computed; every other answer is derived in `O(1)`

**Why no recursion.** Both passes are plain `for` loops over the BFS
`order` array. On the chain test a recursive `dfs` overflows the
~512 kB default JVM stack, roughly `10⁴` frames (toolkit §4.3). Fix A,
`new Thread(null, Main::solve, "main", 1 << 26)`, would also work, but
rerooting needs both directions anyway, so `order` is free.

**The algorithm.**

1. Build undirected CSR adjacency.
2. BFS from node 1 filling `par[]`, `order[]`, `depth[]`.
3. Backwards over `order`: `sz[v]` starts at 1, add it into
   `sz[par[v]]`. Accumulate `total += depth[v]` as a `long`.
4. `ans[1] = total`.
5. Forwards over `order`: for every child `c` of `v`,
   `ans[c] = ans[v] + n - 2L*sz[c]`.
6. Print `ans[1 … n]` in one flush.

**Invariant.** When pass 2 reaches node `v`, `ans[v]` already equals
`Σ dist(v, u)` over all `u`, so every child can be derived from it
with one addition.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = Math.max(1, n - 1);
        int[] ea = new int[m], eb = new int[m];
        int[] deg = new int[n + 2];
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            deg[a]++; deg[b]++;
        }

        int[] head = new int[n + 2];
        for (int v = 1; v <= n; v++) {
            head[v + 1] = head[v] + deg[v];
        }
        int[] pos = new int[n + 2];
        System.arraycopy(head, 0, pos, 0, n + 2);
        int[] adj = new int[Math.max(1, 2 * (n - 1))];
        for (int i = 0; i < n - 1; i++) {
            adj[pos[ea[i]]++] = eb[i];
            adj[pos[eb[i]]++] = ea[i];
        }

        int[] par = new int[n + 1];
        int[] order = new int[n];
        int[] depth = new int[n + 1];
        int tail = 0;
        order[tail++] = 1;
        for (int h = 0; h < tail; h++) {
            int u = order[h];
            for (int j = head[u]; j < head[u + 1]; j++) {
                int w = adj[j];
                if (w != par[u]) {
                    par[w] = u;
                    depth[w] = depth[u] + 1;
                    order[tail++] = w;
                }
            }
        }

        int[] sz = new int[n + 1];
        long total = 0;
        for (int v = 1; v <= n; v++) sz[v] = 1;
        for (int i = n - 1; i >= 0; i--) {     // PASS 1: sizes up
            int v = order[i];
            total += depth[v];                 // long: up to ~2e10
            if (v != 1) sz[par[v]] += sz[v];
        }

        long[] ans = new long[n + 1];
        ans[1] = total;
        for (int i = 0; i < n; i++) {          // PASS 2: slide down
            int v = order[i];
            for (int j = head[v]; j < head[v + 1]; j++) {
                int c = adj[j];
                if (c == par[v]) continue;
                ans[c] = ans[v] + n - 2L * sz[c];
            }
        }

        StringBuilder sb = new StringBuilder(n * 12);
        for (int v = 1; v <= n; v++) {
            sb.append(ans[v]);
            sb.append(v == n ? '\n' : ' ');
        }
        io.print(sb);
        io.flush();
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

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| BFS from every node | `O(n²)` | `O(n)` | ~800 s, TLE |
| Rerooting, sum form | `O(n)` | `O(n)` | ~25 ms, AC |

Three linear sweeps and one `long[n+1]`. The dominant cost at
`n = 2·10⁵` is formatting `2·10⁵` longs into the output buffer, which
is why the `StringBuilder` is pre-sized.

---

## 7. Gotchas

- **`long` is mandatory, and `int` overflows silently.** On a chain,
  the end node's answer is `n(n-1)/2 ≈ 2·10¹⁰`, ten times past
  `Integer.MAX_VALUE`. Toolkit trap 3. Note `2L * sz[c]` — without the
  `L`, `n - 2*sz[c]` is computed in `int` (fine here) but the habit of
  promoting early is what saves you when weights appear.
- **`ans[c] = ans[p] + n - 2·sz[c]` uses `sz` under the ORIGINAL
  root.** Do not try to "update" `sz` as you reroot. The identity is
  stated in terms of the fixed rooting from pass 1 and stays correct
  the whole way down.
- **Seed only the root.** Writing `ans[v] = Σ depth` for every `v` is
  the `O(n²)` trap in disguise. Exactly one node gets a real sum.
- **`n = 1` prints `0`** — guard `adj` against `2*(n-1) = 0`.
- **Recursion dies on the chain test**, and `2·10⁵` `println` calls
  (toolkit trap 2) cost more than the whole algorithm.

---

## 8. Interview angle

- **The probe is "derive the transition at the whiteboard."** Do not
  quote `ans[p] + n - 2·sz[c]` from memory. Draw the edge, say "these
  `sz[c]` nodes get closer by one, those `n - sz[c]` get farther by
  one", and let the formula fall out. That derivation is the answer
  they are grading.
- **The follow-up is "why was Tree Distances I harder?"** Because
  `max` has no inverse. Say that sentence — it is the cleanest way to
  show you understand *why* rerooting sometimes needs prefix/suffix
  arrays or a top-two, and sometimes needs one subtraction.
- **The second follow-up is weighted edges.** Replace `depth[w] =
  depth[u] + 1` with `+ w`, and the slide becomes
  `ans[c] = ans[p] + w·(n - 2·sz[c])`. Everything else is unchanged,
  and every accumulator must already be `long`.
- **Transfers to** LeetCode 834 (literally this problem), 2581 and
  1519 — the "compute once at the root, then slide across each edge"
  shape is the entire rerooting family.
