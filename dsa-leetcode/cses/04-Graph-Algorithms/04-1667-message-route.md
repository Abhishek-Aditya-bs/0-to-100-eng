# 04. Message Route

> **CSES 1667** · [Task page](https://cses.fi/problemset/task/1667)
> **Difficulty** ★★☆☆☆ · **Pattern** BFS on a general graph, print path
> **LeetCode cousin** Word Ladder (LC 127) — the same "shortest hop
> count, then reconstruct" BFS on an implicit graph
> **Harness** FastIO required

---

## 1. The problem

A network of `n` computers and `m` two-way connections. Uolevi is at
computer `1`, Maija at computer `n`. Send a message along the fewest
computers possible and print the route itself.

**Input.** Two integers `n` and `m`, then `m` lines each holding `a`
and `b`: a connection between those computers.

**Output.** `k`, the minimum number of computers on a valid route, then
the route as `k` numbers. Any shortest route is accepted. If no route
exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |

**Example.**

```
Input
5 5
1 2
1 3
1 4
2 3
5 4

Output
3
1 4 5
```

Computer `5` touches only `4`, and `4` touches only `1`, so every route
is `1 → 4 → 5`: two hops, **three** computers. The counted quantity is
vertices, not edges.

---

## 2. What is really being asked

**Unweighted single-source shortest path, and BFS is the whole
answer.** Every connection costs the same, so the first time BFS
touches a computer it has touched it by a minimum number of hops. No
priority queue, no relaxation loop, no `log` factor.

**The only subtlety in the statement is `k`.** It counts *computers*,
not connections — so `k = hops + 1`. Printing the hop count is the
single most common wrong answer on this problem, and it passes nothing
except a route of length one.

**Everything else is bookkeeping you have already built.** A `par[]`
array filled at discovery time, walked backwards from `n`, gives the
route; it is problem 02's `from[]` with vertex ids instead of
direction codes. And `par[n] == 0` after the queue drains is exactly
the `IMPOSSIBLE` test.

---

## 3. Brute force

**The first thing you would say:** enumerate routes. Recurse from `1`,
keeping the current route as a visited set so it stays simple, and
every time you land on `n` compare the route length against the best
so far. Correct, and it needs no cleverness.

**Cost.** Time `O(n!)` in the worst case, space `O(n)` for the
recursion. On a dense graph the number of simple paths from `1` to `n`
is factorial in the vertex count, not polynomial.

```
complete graph on 20 vertices
simple 1→20 paths  = 18!  ≈ 6.4 × 10¹⁵
Java ≈ 10⁸ ops/s   ⇒  ~7 × 10⁷ s ≈ 2 years  ⇒  TLE
```

**Read it as:** at only twenty computers the path count already exceeds
what the judge can enumerate in years, and the limit here is `10⁵`.

- `18!` — the orderings of the eighteen intermediate vertices
- the enumeration is exponential in `n`, while BFS is linear in
  `n + m`; there is no tuning that closes that gap

**The near-miss: DFS instead of BFS.** A single DFS visits each vertex
once and does find *a* route, in `O(n + m)`. It is simply the wrong
route — DFS commits to the first branch it sees and can return a path
of length `n − 1` where a two-hop route exists. Fast and wrong is worse
than slow and right; say why you rejected it.

---

## 4. Optimal approach

BFS assigns computers to layers by hop count. Computer `n` lands in
exactly one layer, and that layer index is the hop count.

```
   layer 0        layer 1           layer 2

                  ┌───┐
              ┌──►│ 2 │──┐
              │   └───┘  │   the 2–3 edge joins two
   ┌───┐      │   ┌───┐  │   vertices in the SAME layer,
   │ 1 ├──────┼──►│ 3 │◄─┘   so it can never shorten
   └───┘      │   └───┘      anything
              │   ┌───┐        ┌───┐
              └──►│ 4 ├───────►│ 5 │
                  └───┘        └───┘

   par: 2←1, 3←1, 4←1, 5←4     route: 5 → 4 → 1, reversed
   hops = 2, k = hops + 1 = 3  ⇒  "3" then "1 4 5"
```

**The steps.**

1. Build flat `head`/`nxt`/`to` adjacency, two entries per connection.
2. BFS from `1` with an `int[]` queue. Mark discovery by writing
   `par[v] = u` at push time; `par[1] = 1` marks the source visited
   without pointing anywhere new.
3. Drain the queue, or break early once `n` is discovered — both are
   correct, and neither changes the asymptotics.
4. If `par[n] == 0`, print `IMPOSSIBLE` and stop.
5. Otherwise walk `n → 1` counting `k`, fill an `int[k]` back to
   front, and print `k` then the route.

**Why `par[v] = u` at push and never again.** The first discovery of
`v` happens on the earliest wavefront that can reach it, so that parent
edge lies on a shortest route. Overwriting `par[v]` later would splice
in a longer prefix and silently produce a non-shortest route that still
looks like a valid path.

**Invariant.** Every vertex in the queue has its final distance, and
the queue's distances are non-decreasing. Hence following `par` from
any discovered vertex yields a minimum-hop route to it.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m];
        int[] to = new int[2 * m];
        int ec = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        int[] par = new int[n + 1];     // 0 = undiscovered
        int[] q = new int[n];
        int hd = 0, tl = 0;
        par[1] = 1;                     // source marks itself
        q[tl++] = 1;
        while (hd < tl) {
            int u = q[hd++];
            if (u == n) break;          // early exit, still correct
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (par[v] == 0) {
                    par[v] = u;
                    q[tl++] = v;
                }
            }
        }

        if (par[n] == 0) {
            io.println("IMPOSSIBLE");
            io.flush();
            return;
        }
        int k = 1;                      // pass 1: measure
        for (int v = n; v != 1; v = par[v]) k++;
        int[] route = new int[k];       // pass 2: fill backwards
        int v = n;
        for (int i = k - 1; i > 0; i--) {
            route[i] = v;
            v = par[v];
        }
        route[0] = 1;

        io.println(k);
        for (int i = 0; i < k; i++) {
            if (i > 0) io.print(" ");
            io.print(route[i]);
        }
        io.println();
        io.flush();
    }

    // ---------- reusable harness ----------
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void println()         { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate simple paths | `O(n!)` | `O(n)` | astronomical — TLE |
| DFS, first route found | `O(n+m)` | `O(n+m)` | fast but **wrong** |
| BFS + parent array | `O(n+m)` | `O(n+m)` | ~0.15 s — AC |

`n + 2m = 5·10⁵` steps: each vertex dequeued once, each connection
scanned from both ends.

---

## 7. Gotchas

- **`k` is computers, not hops.** Print `hops + 1`. The sample answers
  `3` for a two-edge route — if your code prints `2` it fails every
  test but the trivial ones, and the sample is the warning.
- **Use `par[v] == 0` as the visited test, not a separate array, and
  set `par[1] = 1`.** Forgetting to mark the source lets BFS rediscover
  `1` through a neighbour, which creates a `par` cycle and makes the
  reconstruction loop spin forever.
- **Never overwrite `par[v]` after discovery.** A later, longer route
  reaching `v` must be ignored; overwriting produces a valid-looking
  path that is not shortest and fails on the length check only.
- **`IMPOSSIBLE` is one line, spelled exactly, with nothing after it.**
  Do not also print a `k`. The graph may be disconnected — `m ≥ 1` does
  not imply `1` reaches `n`.
- **Flat adjacency, not `ArrayList<Integer>[]`.** `4·10⁵` boxed
  endpoints in the BFS inner loop is toolkit trap 6 and costs an order
  of magnitude. Self-loops and duplicate connections are legal input
  and are handled for free by the `par[v] == 0` test.

---

## 8. Interview angle

- **The probe is why BFS and not DFS.** Both are `O(n + m)` and both
  return a route, so complexity does not separate them — only
  correctness does. A candidate who says "DFS, it's the same cost"
  has not understood what shortest means.
- **The follow-up is bidirectional BFS:** search from `1` and from `n`
  simultaneously and stop when the frontiers meet. On a graph with
  branching factor `b` and distance `d` it turns `O(b^d)` into
  `O(b^(d/2))` explored vertices — the standard answer for Word Ladder
  at scale, and the reason LC 127 has a "hard mode".
- **The second follow-up adds weights.** Once connections have latency,
  BFS is wrong and you need Dijkstra (see problem 08); if some latency
  can be negative, Dijkstra is wrong too and you need Bellman-Ford.
  Knowing which assumption each algorithm buys is the senior signal.
- **Transfers to:** LC 127 Word Ladder, LC 126 Word Ladder II (all
  shortest routes, not one), LC 1091 Shortest Path in Binary Matrix.
