# 33. Download Speed

> **CSES 1694** · [Task page](https://cses.fi/problemset/task/1694)
> **Difficulty** ★★★★☆ · **Pattern** Maximum flow, Dinic's algorithm
> **LeetCode cousin** none — pure CP. LeetCode only ever asks for the
> bipartite-matching special case, never general max-flow
> **Harness** BufferedReader is fine (`m ≤ 1000` lines)

---

## 1. The problem

A network has `n` computers and `m` **one-way** connections. A
connection `a → b` can carry data at speed `c`. Computer `1` is the
server and computer `n` is yours. Data may be routed through any
number of intermediate computers and split across several routes.
What is the maximum total download speed at computer `n`?

**Input.** First line `n` and `m`. Then `m` lines `a b c` — computer
`a` can send to computer `b` at speed `c`.

**Output.** One integer: the maximum download speed.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `m` | `1 ≤ m ≤ 1000` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 2 3
2 4 2
1 3 4
3 4 5
4 1 3

Output
6
```

Route 2 units along `1→2→4` (throttled by the `2` on `2→4`) and 4
units along `1→3→4` (throttled by the `4` on `1→3`). Total `6`. The
connection `4→1` points back at the server and can carry nothing
useful.

---

## 2. What is really being asked

**This is max-flow, stated almost without disguise.** "Speed" is
capacity, "computer" is vertex, "split across routes" is the flow
conservation law. Any problem that says *rate*, *bandwidth*,
*throughput* or *simultaneous* over a network of capacitated links is
a flow problem. The only work is recognising it and then typing a
correct Dinic.

**The thing that makes flow non-obvious is that greedy is wrong.**
Pick the fattest path, saturate it, repeat — and you can strand
capacity. A path you chose early can block two better paths later. The
fix is not a smarter choice of path; it is the ability to **undo** a
choice after the fact.

**Residual edges are the undo button.** Every forward edge of capacity
`c` gets a partner edge in the opposite direction with capacity `0`.
Pushing `f` units forward decreases the forward capacity by `f` and
*increases* the backward capacity by `f`. A later augmenting path that
takes that backward edge is literally cancelling part of an earlier
decision. Once you have that, greedy becomes correct: keep augmenting
until no path exists, and the result is provably optimal.

**Dinic is the practical algorithm.** It groups augmenting paths into
phases: BFS to build a level graph (shortest-path layers from the
source), then push a *blocking flow* through that layer graph with
DFS. Each phase strictly increases the source-sink distance, so there
are at most `V` phases. That is what turns a capacity-dependent
running time into a graph-size-dependent one.

---

## 3. Brute force

**The honest first idea: Ford-Fulkerson with DFS.** Find any path from
`1` to `n` with spare capacity, push as much as it allows, repeat.
Correct if you include residual edges — but the running time depends
on the *numbers*, not the graph.

**Cost.** Time `O(E · maxflow)`, space `O(V + E)`.

```
maxflow ≤ (capacity leaving computer 1) ≤ 1000 × 10⁹ = 10¹²
each augmentation costs O(E) = 10³ edge scans
worst case 10¹² × 10³ = 10¹⁵ ops  ⇒  ~4 months  ⇒  TLE (1.00 s)
```

**Read it as:** if each augmenting path happens to push only one unit,
the algorithm runs once per unit of flow, and there can be `10¹²`
units.

- `maxflow` — the answer itself, bounded by the total capacity out of
  the source
- `O(E)` — the cost of one DFS through the residual graph

**The classic anti-test.** Two fat parallel paths joined by a
capacity-`1` cross edge in the middle. A DFS that always takes the
cross edge alternates direction forever, moving one unit per
augmentation. With capacities of `10⁹` that is `2·10⁹` augmentations
on a four-node graph.

**The intermediate fix.** Choose the *shortest* augmenting path by BFS
instead of any path — that is Edmonds-Karp, `O(V · E²)` = `500 · 10⁶`
= `5·10⁸`, independent of capacities but still uncomfortable. Dinic
does the same BFS once per phase instead of once per path, and lands
at `O(V² · E)` = `2.5·10⁸` worst case with a constant far below it.

---

## 4. Optimal approach

First, the representation. Store edges in **pairs**: edge `e` and edge
`e ^ 1` are each other's residual partner, so flipping direction is
one XOR with no lookup table.

```
  original:      u ──── capacity 5 ────▶ v

  stored as:     e     = (u→v)  cap 5
                 e ^ 1 = (v→u)  cap 0

  after pushing 3 units through e:
                 e     = (u→v)  cap 2      (2 units still free)
                 e ^ 1 = (v→u)  cap 3      (3 units are undoable)
```

**Read it as:** the pair of capacities always sums to the original
capacity, so the reverse capacity *is* the current flow, and taking
the reverse edge on a later path cancels flow you already sent.

- `cap[e]` — residual capacity, how much more can be pushed on `e`
- `e ^ 1` — the partner edge; requires edges be appended two at a time
  starting from index 0

Now the algorithm on the sample:

```
      1 ──3──▶ 2 ──2──▶ 4          (4→1 with cap 3 ignored:
      │                 ▲           it points into the source)
      └──4──▶ 3 ──5─────┘

  phase 1  BFS levels from 1:   L0 {1}   L1 {2,3}   L2 {4}
           blocking flow, only following level u → level u+1:
               1→2→4   bottleneck min(3, 2) = 2
               1→3→4   bottleneck min(4, 5) = 4
           flow so far = 6

  phase 2  residual out of 1:  1→2 has 1 left, 1→3 has 0 left
           from 2:  2→4 is saturated, 2→1 goes backwards
           BFS cannot reach 4  ⇒  stop
```

**Read it as:** one BFS phase found both useful routes at once, and
the second BFS proved no route remains — at which point the flow is
maximum.

- "level" — BFS distance from the source in the residual graph
- "blocking flow" — a flow on the level graph where every
  source-to-sink level-respecting path has at least one saturated edge

**Steps.**

1. Read edges. For each `a b c`, `addEdge(a, b, c)` — forward `c`,
   backward `0`. Duplicate edges are fine: just add both.
2. **BFS** from `1` over edges with `cap > 0`, recording `level[v]`.
   If `n` is unreachable, the flow is maximum — stop.
3. Copy `head` into an iterator array `it[]`. This is the *current
   arc* optimisation: once an edge is exhausted for this phase, `it`
   steps past it and never looks at it again in this phase. Without
   it, Dinic degrades to `O(V · E²)`.
4. **DFS** from `1`, following only edges with `cap > 0` and
   `level[v] == level[u] + 1`, returning the bottleneck of the path
   found. Subtract it from every forward edge and add it to every
   partner. Repeat until DFS returns `0`.
5. Add the phase's flow to the total and go back to step 2.

**Invariant.** After each phase the shortest residual path from `1` to
`n` is strictly longer than it was before, so there are at most `V`
phases and the loop terminates.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] head, nxt, to, level, it;
    static long[] cap;
    static int cnt = 0, n;

    // forward edge at index cnt, its residual at cnt ^ 1
    static void addEdge(int u, int v, long c) {
        to[cnt] = v; cap[cnt] = c;
        nxt[cnt] = head[u]; head[u] = cnt++;
        to[cnt] = u; cap[cnt] = 0;
        nxt[cnt] = head[v]; head[v] = cnt++;
    }

    static boolean bfs(int s, int t, int[] q) {
        Arrays.fill(level, -1);
        int qh = 0, qt = 0;
        level[s] = 0; q[qt++] = s;
        while (qh < qt) {
            int u = q[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (cap[e] > 0 && level[v] < 0) {
                    level[v] = level[u] + 1;
                    q[qt++] = v;
                }
            }
        }
        return level[t] >= 0;
    }

    // returns the bottleneck of one level-respecting path
    static long dfs(int u, int t, long f) {
        if (u == t) return f;
        for (; it[u] != -1; it[u] = nxt[it[u]]) {
            int e = it[u], v = to[e];
            if (cap[e] > 0 && level[v] == level[u] + 1) {
                long d = dfs(v, t, Math.min(f, cap[e]));
                if (d > 0) {
                    cap[e] -= d;
                    cap[e ^ 1] += d;   // undo credit
                    return d;
                }
            }
        }
        level[u] = -1;                 // u leads nowhere this phase
        return 0;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        head = new int[n + 1];
        Arrays.fill(head, -1);
        nxt = new int[2 * m];
        to = new int[2 * m];
        cap = new long[2 * m];
        level = new int[n + 1];
        it = new int[n + 1];

        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            long c = io.nextLong();
            addEdge(a, b, c);
        }

        if (n == 1) { io.println(0); io.flush(); return; }

        int[] q = new int[n + 1];
        long flow = 0;                 // up to 10^12: must be long
        while (bfs(1, n, q)) {
            System.arraycopy(head, 0, it, 0, n + 1);  // current arc
            long f;
            while ((f = dfs(1, n, Long.MAX_VALUE)) > 0) flow += f;
        }
        io.println(flow);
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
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

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Greedy, no residuals | `O(E²)` | `O(V+E)` | fast and **wrong** |
| Ford-Fulkerson, DFS | `O(E · maxflow)` | `O(V+E)` | `10¹⁵` — TLE |
| Edmonds-Karp, BFS | `O(V · E²)` | `O(V+E)` | `5·10⁸` — risky |
| Dinic + current arc | `O(V² · E)` | `O(V+E)` | `2.5·10⁸` — AC |

The `2.5·10⁸` is a worst-case bound that real inputs never approach:
each phase costs `O(E)` per augmenting path plus `O(E)` for the BFS,
and on a graph with `m = 1000` edges the number of phases is a handful,
not 500. Expect single-digit milliseconds.

---

## 7. Gotchas

- **The answer is a `long`.** `m · c` reaches `1000 × 10⁹ = 10¹²`,
  which is `500×` past `int`. Both the accumulator *and* the capacity
  array must be `long`, and `Math.min(f, cap[e])` must be the `long`
  overload — this is trap 3 in 00-Java-Toolkit.md at full volume.
- **The current-arc array is not an optimisation, it is the
  algorithm.** Dropping `it[]` and restarting each DFS from `head[u]`
  re-walks saturated edges and turns `O(V² E)` into `O(V E²)`. Copy
  `head` into `it` once per phase, never once per path.
- **Recursion depth here is fine — and that is a deliberate
  judgement.** The DFS recurses once per level, and levels are bounded
  by `n ≤ 500`, so worst-case depth is 500 frames against a ~512 kB
  stack. That is safe. Contrast with the `n = 2·10⁵` problems earlier
  in this folder, where 00-Java-Toolkit.md §4.3 forces an explicit
  stack. Do not port this recursive Dinic to a 10⁵-node flow problem
  without converting it first.
- **`level[u] = -1` on a dead end.** Without that line the DFS
  re-explores a vertex that already proved useless in this phase. It
  is one line and it is worth a large constant factor.
- **Edges are directed here.** `addEdge(a, b, c)` gives the reverse
  partner capacity `0`, not `c`. Giving it `c` silently solves the
  *undirected* version of the problem — which is the right thing for
  the very next problem in this folder (CSES 1695) and wrong here.
- **The FastIO harness here is habit, not necessity.** `m ≤ 1000`
  input lines will not TLE under `BufferedReader`. It is pasted in
  anyway because it is the house default and costs nothing — but do
  not mistake this for a problem where the I/O is the bottleneck.
- **Duplicate and self-loop connections are legal.** Add every line as
  its own edge pair; a self-loop `a→a` contributes nothing and needs
  no special case. The guard `if (n == 1)` exists only because source
  and sink coinciding would make the augmenting loop never terminate.

---

## 8. Interview angle

- **The probe is recognition, then the residual-edge explanation.**
  Say "max-flow" within thirty seconds, then be able to answer *why*
  greedy path selection is safe once reverse edges exist. Candidates
  who can code Dinic from memory but cannot explain the undo argument
  get found out by exactly one follow-up.
- **Expect "what is the min cut?"** By max-flow min-cut, the answer
  equals the cheapest set of connections whose removal disconnects `1`
  from `n`, and the cut is readable straight off the final residual
  graph: everything reachable from `1` is one side. That is the whole
  content of the next problem in this folder, CSES 1695.
- **Expect "what if a computer, not a link, has a speed limit?"**
  Vertex splitting: replace `v` with `v_in → v_out` carrying the
  vertex's capacity, and rewire every incoming edge to `v_in` and
  outgoing to `v_out`. This is the single most common max-flow
  modelling follow-up.
- **Transfers to** nothing on LeetCode directly, which is itself the
  point — flow is a competitive-programming and systems-modelling
  tool. Where it does surface in industry interviews it is as
  scheduling, bipartite assignment, or network reliability.
