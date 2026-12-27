# 15. Tree Coin Collecting I

> **CSES 3114** · [Task page](https://cses.fi/problemset/task/3114)
> **Difficulty** ★★★★☆ · **Pattern** Multi-source BFS + path-min lifting
> **LeetCode cousin** Min Edge Weight Equilibrium Queries in a Tree (2846)
> **Harness** FastIO required

---

## 1. The problem

A tree has `n` nodes and some of them hold a coin. For each of `q`
queries `a b`, print the length of the shortest **walk** from `a` to
`b` that passes through at least one coin node. A walk may revisit
nodes and edges; length counts every edge traversal.

**Input** — line 1 holds `n` and `q`. Line 2 holds `c₁ … cₙ`, where
`cᵢ = 1` means node `i` holds a coin. The next `n − 1` lines hold the
edges, then `q` lines hold the queries. **Output** — `q` integers.

| Quantity | Range |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Coins | at least one node holds one |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input
5 4
1 0 0 1 0
2 4
2 3
1 3
3 5
1 5
3 2
4 4
5 5

Output
2
3
0
4
```

Coins sit on nodes `1` and `4`. Query `1 5` walks `1 → 3 → 5` and
collects the coin at its own start, so `2`. Query `4 4` starts on a
coin: `0`. Query `5 5` must leave node `5`, reach a coin and come back
— `5 → 3 → 1 → 3 → 5`, which is `4`.

---

## 2. What is really being asked

**A walk that must touch a coin is a path plus one out-and-back
detour.** Strip the story: you have to get from `a` to `b` anyway, which
costs `dist(a, b)`. The only extra freedom is where you step off the
path to grab a coin — and in a tree, stepping off and back costs
exactly twice the depth of the side trip.

**So define one number per node:** `d[v]`, the hop distance from `v` to
the nearest coin node. That is a **multi-source BFS** from every coin at
once, one linear sweep, done before any query is read.

**Then every query is a minimum over the path.** The detour is best
taken at whichever node of the `a … b` path is closest to a coin:

```
answer(a, b) = dist(a, b) + 2 · min{ d[v] : v on the path a … b }
```

**Read it as:** pay the direct distance, then pay twice the cheapest
side trip available anywhere along the way.

- `d[v]` — edges from `v` to the nearest coin; `0` if `v` holds one
- the path `a … b` **includes both endpoints and their LCA**

That makes this a path-aggregate query on a tree, exactly like problem
13 — max there, min here — so the machinery is **binary lifting** again.

---

## 3. Brute force

**The honest first idea.** Per query, breadth-first search the state
space `(node, have-I-seen-a-coin-yet)` and read off the distance to
`(b, true)`. It is correct and takes four lines.

**Cost.** Time `O(q · n)`, space `O(n)`.

```
q = 2·10⁵, n = 2·10⁵  ⇒  4·10¹⁰ state visits
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** a sweep per query is `2·10⁵` times over budget. All
per-query work must be `O(log n)`, so everything else is precomputed.

A second dead end worth rejecting out loud: "loop over all coins and
take `min(dist(a,c) + dist(c,b))` with an LCA". That is `O(q · coins ·
log n)`, and `coins` can be `n` — no better. The fix is to notice that
you never need to name the coin at all.

---

## 4. Optimal approach

**Why the formula is exact.** Take any walk from `a` to `b` through a
coin `c`. Let `v` be the node where the path from `c` joins the `a … b`
path — in a tree that meeting point is unique. Then

```
dist(a,c) + dist(c,b)
  = [dist(a,v) + dist(v,c)] + [dist(v,c) + dist(v,b)]
  = dist(a,b) + 2·dist(v,c)
  ≥ dist(a,b) + 2·d[v]
  ≥ dist(a,b) + 2·min over the path
```

**Read it as:** every coin-visiting walk is the direct path plus twice
some side trip hanging off it, so the best walk takes the shallowest
side trip on the path.

- `dist(x,y)` — edges on the unique tree path from `x` to `y`
- the first line is a lower bound on *any* walk through `c`, because a
  walk from `a` to `b` visiting `c` is at least `a → c` then `c → b`

The other direction is a construction: let `v*` be the argmin. Walk
`a → v*`, dive to `v*`'s nearest coin and come back, then `v* → b`.
That costs exactly `dist(a,b) + 2·d[v*]`. Both bounds meet, so the
formula is not an estimate — it is the answer.

```
   sample tree, * = holds a coin        d[v] = hops to a coin

        1*                              d[1] = 0    d[2] = 1
        │                               d[3] = 1    d[4] = 0
        3 ──── 5                        d[5] = 2
        │
        2
        │
        4*

   query (3, 2):  path = 3—2,  dist = 1
                  min d on path = min(1, 1) = 1
                  answer = 1 + 2·1 = 3

   query (5, 5):  path = {5},  dist = 0
                  min d on path = d[5] = 2
                  answer = 0 + 2·2 = 4
```

### The steps

1. Multi-source BFS: seed the queue with **every** coin node at
   distance `0`, sweep once, and `d[]` is filled. One pass, `O(n)`.
2. Root the tree at `1` with an **iterative BFS** (never a recursive
   DFS — `n = 2·10⁵` on a path graph overflows the stack, trap 5),
   recording `depth` and `parent`.
3. Binary lifting with a minimum carried along the jump:
   `mn[k][v] = min(mn[k-1][v], mn[k-1][up[k-1][v]])`, where
   `mn[0][v] = d[v]`.
4. Per query, climb to the LCA collecting the running minimum, then
   `dist = dep[a] + dep[b] − 2·dep[lca]` and print `dist + 2·best`.

**Invariant.** `mn[k][v]` is the minimum of `d[]` over the `2ᵏ` nodes
`v, up[0][v], …` **excluding** the node `up[k][v]` itself. Getting that
half-open convention wrong by one node is the bug that makes the sample
pass and the judge fail.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int LOG;
    static int[] dep, dist;
    static int[][] up, mn;
    static int lcaOut;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] coin = new int[n + 1];
        for (int i = 1; i <= n; i++) coin[i] = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * Math.max(1, n - 1)];
        int[] to = new int[2 * Math.max(1, n - 1)];
        int ec = 0;
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        // multi-source BFS: dist[v] = hops from v to nearest coin
        dist = new int[n + 1];
        Arrays.fill(dist, Integer.MAX_VALUE);
        int[] queue = new int[n];
        int qh = 0, qt = 0;
        for (int i = 1; i <= n; i++)
            if (coin[i] == 1) { dist[i] = 0; queue[qt++] = i; }
        while (qh < qt) {
            int u = queue[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (dist[v] != Integer.MAX_VALUE) continue;
                dist[v] = dist[u] + 1;
                queue[qt++] = v;
            }
        }

        // root at 1 with an iterative BFS (no recursion at n = 2e5)
        LOG = 1;
        while ((1 << LOG) < n) LOG++;
        dep = new int[n + 1];
        up = new int[LOG][n + 1];
        mn = new int[LOG][n + 1];
        boolean[] seen = new boolean[n + 1];
        qh = 0; qt = 0;
        queue[qt++] = 1; seen[1] = true;
        up[0][1] = 0; mn[0][1] = dist[1];
        while (qh < qt) {
            int u = queue[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (seen[v]) continue;
                seen[v] = true;
                dep[v] = dep[u] + 1;
                up[0][v] = u;
                mn[0][v] = dist[v];
                queue[qt++] = v;
            }
        }
        mn[0][0] = Integer.MAX_VALUE;   // sentinel above the root
        for (int k = 1; k < LOG; k++) {
            for (int v = 0; v <= n; v++) {
                int mid = up[k - 1][v];
                up[k][v] = up[k - 1][mid];
                mn[k][v] = Math.min(mn[k - 1][v], mn[k - 1][mid]);
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < q; i++) {
            int a = io.nextInt(), b = io.nextInt();
            int best = pathMin(a, b);
            int d = dep[a] + dep[b] - 2 * dep[lcaOut];
            sb.append(d + 2L * best).append('\n');
        }
        System.out.print(sb);
        System.out.flush();
    }

    // min dist[] over the nodes of path a..b; LCA lands in lcaOut
    static int pathMin(int a, int b) {
        int res = Integer.MAX_VALUE;
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; k < LOG; k++) {
            if (((d >> k) & 1) == 1) {
                res = Math.min(res, mn[k][a]);
                a = up[k][a];
            }
        }
        if (a == b) { lcaOut = a; return Math.min(res, dist[a]); }
        for (int k = LOG - 1; k >= 0; k--) {
            if (up[k][a] != up[k][b]) {
                res = Math.min(res, Math.min(mn[k][a], mn[k][b]));
                a = up[k][a];
                b = up[k][b];
            }
        }
        lcaOut = up[0][a];
        res = Math.min(res, Math.min(dist[a], dist[b]));
        return Math.min(res, dist[lcaOut]);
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
| State BFS per query | `O(q·n)` | `O(n)` | ~400 s — TLE |
| BFS + path-min lift | `O((n+q) log n)` | `O(n log n)` | 0.27 s — AC |

Memory is the two `18 × (2·10⁵)` tables, about `29` MB — large but
well inside 512 MB.

---

## 7. Gotchas

- **`a == b` is not answer `0`.** The path is the single node `a`, so
  the answer is `2·d[a]`. The sample's `5 5` query is exactly this
  test, and it is the one that catches a "return 0 early" shortcut.
- **The sentinel above the root must be `+∞`, not `0`.** `mn[0][0]` is
  the slot for the non-existent parent of the root; leaving it at `0`
  makes every path minimum collapse to zero and prints `dist(a,b)` for
  everything. Set it to `Integer.MAX_VALUE` before building the table.
- **The minimum must include both endpoints and the LCA.** After the
  descent loop you still owe `min(d[a], d[b], d[lca])`. Omit it and
  queries whose best node is the LCA come out too large.
- **Multi-source BFS, not `n` single-source BFS runs.** Seeding the
  queue with all coins at once is what makes `d[]` cost `O(n)`; it is
  the same trick as LeetCode 542 (01 Matrix) and 994 (Rotting Oranges).
- **Use `long` when you print** if you are nervous: `dist + 2·d` peaks
  near `6·10⁵`, comfortably inside `int`, but the habit costs nothing.

---

## 8. Interview angle

- The interviewer wants the **reduction**, not the code: "a constrained
  walk in a tree is the direct path plus twice a side trip". Once you
  say that, the rest is standard LCA plumbing and they will let you
  hand-wave it.
- **The follow-up is the coin-weighted version:** edges have lengths,
  or you must *end* on a coin. Both keep the same shape — swap BFS for
  Dijkstra from the coin set, or drop the `2·` factor.
- **The much harder follow-up is "visit *every* coin"**, which is the
  next problem in this folder (CSES 3149). Different machinery: the
  answer stops being a path-minimum and becomes a Steiner-tree
  traversal.
- Transfers to the LeetCode LCA-plus-path-aggregate family (2846, 1483,
  236) and to every multi-source BFS distance-field problem (542, 994,
  1091).
