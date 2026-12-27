# 16. Longest Flight Route

> **CSES 1680** · [Task page](https://cses.fi/problemset/task/1680)
> **Difficulty** ★★★☆☆ · **Pattern** DAG longest path, topological DP
> **LeetCode cousin** LC 329 Longest Increasing Path in a Matrix —
> the same DAG-longest-path DP wearing a grid costume
> **Harness** FastIO required

---

## 1. The problem

You are given a directed graph with **no directed cycles**. Find a
path from city `1` to city `n` that visits the maximum number of
cities, and print both the count and the path itself.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a one-way
flight from `a` to `b`.

**Output.** First the maximum number of cities on the route, then the
cities in visiting order. Any optimal route is accepted. If city `n`
is unreachable from city `1`, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Structure | guaranteed acyclic |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5 5
1 2
2 5
1 3
3 4
4 5

Output
4
1 3 4 5
```

Two routes reach city 5: `1 2 5` visits three cities, `1 3 4 5`
visits four. The longer one wins — this asks for *most cities*, not
fewest.

---

## 2. What is really being asked

**Longest path is NP-hard — except the statement quietly removes the
hardness.** "There are no directed cycles" is not flavour text. In a
general graph, longest simple path is Hamiltonian-path-hard. On a DAG
it collapses to one linear-time DP, because there is no way to gain
by revisiting: every walk is already simple.

**The object is a DP over a topological order.** Let `dp[v]` be the
most cities on any route from `1` to `v`. Then
`dp[v] = 1 + max over incoming edges u→v of dp[u]`. That recurrence is
only well-founded if every `u` is finished before `v` starts — which
is exactly what a topological order guarantees.

**Reachability is half the problem.** A node with no incoming edges is
a legal *topological* start but not a legal *route* start unless it is
city `1`. The DP must carry an explicit "unreachable" state, not a
zero, or it will happily build a route that begins nowhere.

**And the answer is a path, not a number.** One parent pointer per
node, written at the moment a node's best value improves, turns the DP
table back into the route.

---

## 3. Brute force

**The honest first idea: DFS from city 1, try every route, keep the
longest.** No memo, just recursion with the current path on the stack.
It is obviously correct — it literally enumerates every route.

**Cost.** Time `O(number of distinct routes)`, space `O(n)`.

The route count in a DAG is exponential. Chain `k` diamonds — each a
node that splits into two and rejoins — and you get `2ᵏ` routes on
`3k + 1` nodes:

```
n = 10⁵ nodes  ⇒  ~3·10⁴ diamonds  ⇒  2³·¹⁰⁴ routes
Java does ~10⁸ simple ops/s  ⇒  heat death  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the graph is small but the set of paths through it is
not, so any algorithm that touches paths one at a time is dead before
it starts. The fix is to touch *nodes* one at a time instead.

- `2³·¹⁰⁴` — routes through a diamond chain, the standard DAG blow-up
- `3k + 1` — nodes consumed per `k` diamonds

**The near-miss worth naming.** Add a memo and the same DFS becomes
`O(n + m)` and correct. It still fails on CSES, for a reason that has
nothing to do with complexity: a path graph of `10⁵` nodes means
`10⁵` nested stack frames, and the JVM's default ~512 kB stack gives
out around `10⁴`. That is `StackOverflowError`, not TLE — see §7.

---

## 4. Optimal approach

Run **Kahn's algorithm** (BFS-style topological sort with an indegree
counter) and relax each edge at the moment its tail is popped. Kahn's
is chosen over a recursive DFS topological sort for one concrete
reason: it is a `while` loop over an `int[]` queue, so `n = 10⁵` costs
nothing in stack depth.

```
   dp=1  ┌───┐
         │ 1 │
         └─┬─┘
      ┌────┴────┐
      ▼         ▼
   ┌───┐      ┌───┐  dp=2
   │ 2 │      │ 3 │
   └─┬─┘      └─┬─┘
     │          ▼
     │        ┌───┐  dp=3
     │        │ 4 │
     │        └─┬─┘
     └────┬─────┘
          ▼
        ┌───┐   dp = max(dp[2], dp[4]) + 1
        │ 5 │       = max(2, 3) + 1 = 4
        └───┘   par[5] = 4, because 4 was the better parent
```

**Read it as:** each node takes the best value among its already
finished predecessors and adds one for itself; the predecessor that
won is recorded so the route can be walked back afterwards.

- `dp[v]` — most cities on a route from `1` to `v`, or `−1` if no
  route from `1` reaches `v` at all
- `par[v]` — the predecessor that produced `dp[v]`

**Steps.**

1. Read the edges once into `ea[]`, `eb[]`; count out-degree per node
   and indegree per node in the same pass.
2. Prefix-sum the out-degrees into a CSR adjacency (`beg[]` + `adj[]`)
   — one flat `int[]`, no `ArrayList<Integer>` anywhere.
3. `dp[1] = 1`, every other `dp[v] = −1`. Seed the queue with every
   node of indegree `0`.
4. Pop `u`. For each edge `u → v`: if `dp[u] ≥ 0` and `dp[u] + 1`
   beats `dp[v]`, overwrite `dp[v]` and set `par[v] = u`. Then
   decrement `indeg[v]` and push `v` when it hits `0`.
5. If `dp[n] < 0` print `IMPOSSIBLE`. Otherwise walk `par` back from
   `n` for `dp[n]` hops, filling an array from the end, and print it.

**Invariant.** When `u` is popped, every edge into `u` has already
been relaxed, so `dp[u]` is final and will never change again.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] beg = new int[n + 2];
        int[] indeg = new int[n + 1];

        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            beg[a + 1]++;            // bucket count for CSR
            indeg[b]++;
        }
        for (int v = 1; v <= n; v++) beg[v + 1] += beg[v];

        int[] adj = new int[m];
        int[] fill = new int[n + 2];
        System.arraycopy(beg, 0, fill, 0, n + 2);
        for (int i = 0; i < m; i++) adj[fill[ea[i]]++] = eb[i];

        int[] dp = new int[n + 1];
        int[] par = new int[n + 1];
        Arrays.fill(dp, -1);         // -1 = not reachable from 1
        dp[1] = 1;                   // the route "1" has one city

        int[] q = new int[n];
        int qh = 0, qt = 0;
        for (int v = 1; v <= n; v++)
            if (indeg[v] == 0) q[qt++] = v;

        while (qh < qt) {            // Kahn: a loop, not recursion
            int u = q[qh++];
            int du = dp[u];
            for (int e = beg[u]; e < beg[u + 1]; e++) {
                int v = adj[e];
                if (du >= 0 && du + 1 > dp[v]) {
                    dp[v] = du + 1;
                    par[v] = u;
                }
                if (--indeg[v] == 0) q[qt++] = v;
            }
        }

        if (dp[n] < 0) {
            io.println("IMPOSSIBLE");
            io.flush();
            return;
        }

        int k = dp[n];
        int[] path = new int[k];
        for (int v = n; k > 0; v = par[v]) path[--k] = v;

        StringBuilder line = new StringBuilder();
        for (int i = 0; i < path.length; i++) {
            if (i > 0) line.append(' ');
            line.append(path[i]);
        }
        io.println(dp[n]);
        io.println(line);
        io.flush();
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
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
| Enumerate every route | `O(2ⁿ)` | `O(n)` | astronomically TLE |
| Memoised recursive DFS | `O(n+m)` | `O(n)` stack | StackOverflowError |
| Kahn + DP + parents | `O(n+m)` | `O(n+m)` | `3·10⁵` steps — AC |

`n + m = 10⁵ + 2·10⁵ = 3·10⁵` array touches — a few milliseconds.

---

## 7. Gotchas

- **Unreachable nodes must be `−1`, not `0`.** Kahn's queue is seeded
  with *every* indegree-zero node, and most of them are not city `1`.
  Initialise `dp` to `0` and a route can silently "start" at an
  unrelated source, producing a too-long answer that still prints a
  plausible path. This is the single most common wrong answer here.
- **Recursion depth is the real hazard, not complexity.** A memoised
  DFS is `O(n + m)` and still dies: the anti-test is a path graph
  `1→2→3→…→10⁵`, which needs `10⁵` frames against a ~512 kB default
  stack. Kahn's loop is the fix used here; if you insist on the
  recursive shape, wrap it in the `1 << 26` stack thread from
  00-Java-Toolkit.md §4.3 — those are the only two options.
- **Count cities, not flights.** `dp[1] = 1`, and the sample answer is
  `4` for a three-edge route. Seeding `dp[1] = 0` is off by one on
  every single test.
- **`IMPOSSIBLE` is exact.** Uppercase, no quotes, nothing else
  printed — no `0` on a preceding line.
- **CSR, not `ArrayList<Integer>[]`.** `2·10⁵` boxed `Integer`s in the
  adjacency is trap 6 in 00-Java-Toolkit.md; the flat `int[]` version
  above is both faster and smaller.
- **The graph is acyclic by promise, so skip the cycle check.** Kahn's
  would leave nodes unpopped on a cyclic input, but you are told that
  cannot happen — do not spend code defending against it.

---

## 8. Interview angle

- **The probe is "why is this tractable at all?"** Say out loud that
  longest path is NP-hard in general and that acyclicity is what buys
  you the linear DP. Candidates who start coding without naming that
  sound like they memorised a template.
- **Expect "now give me the path, not the length."** Parent pointers,
  written only when the value strictly improves, then reverse. It is
  the same reconstruction move as Bellman-Ford's cycle in CSES 1197.
- **Follow-up: longest path in an undirected tree.** Also polynomial,
  also not this algorithm — it is the two-BFS diameter trick. Knowing
  where the DAG argument stops is the point of the question.
- **Transfers to** LC 329 (memoised DFS over an implicit DAG where
  edges point uphill) and LC 210 Course Schedule II, which is Kahn's
  algorithm with the DP deleted.
