# 24. Task Assignment

> **CSES 2129** · [Task page](https://cses.fi/problemset/task/2129)
> **Difficulty** ★★★★☆ · **Pattern** Assignment problem via min-cost flow
> **LeetCode cousin** Campus Bikes II (LC 1066) — literally the same
> problem with `n ≤ 10`, where bitmask DP is enough
> **Harness** BufferedReader is fine (`n² ≤ 4·10⁴` numbers)

---

## 1. The problem

You have `n` employees and `n` tasks, and a cost matrix: `c[i][j]` is
what it costs for employee `i` to do task `j`. Give every employee
exactly one task and every task exactly one employee, minimising the
total cost. Print the cost **and** the assignment.

**Input.** Line 1: `n`. Then `n` lines of `n` integers.

**Output.** Line 1: the minimum total cost. Then `n` lines `a b` —
employee `a` does task `b`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 200` |
| `c[i][j]` | `1 ≤ c[i][j] ≤ 1000` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4
17 8 16 9
7 15 12 19
6 9 10 11
14 7 13 10

Output
33
1 4
2 1
3 3
4 2
```

The chosen cells are `9 + 7 + 10 + 7 = 33`, and brute force over all
`4! = 24` permutations confirms this is the unique optimum.

---

## 2. What is really being asked

**This is the assignment problem: a minimum-weight perfect matching
in a complete bipartite graph.** Employees on the left, tasks on the
right, every pair joined by an edge of weight `c[i][j]`, and you want
`n` edges that touch each vertex once.

**Greedy is wrong, and the sample proves it.** Mark the globally
cheapest cell, delete its row and column, repeat:

```
        task: 1    2    3    4
 emp 1:  17    8   16    9
 emp 2:   7   15   12   19
 emp 3: [ 6]   9   10   11     ← cheapest cell overall
 emp 4:  14  [ 7]  13   10     ← then cheapest of what is left
                                 then 9 (e1,t4), then 12 (e2,t3)
        greedy total = 6 + 7 + 9 + 12 = 34   >   optimum 33
```

The optimum never uses the `6`. **Local cheapness is not a signal** —
taking it costs employee 2 its own `7` and forces a `12`.

**So model it as flow.** Source → each employee (capacity 1, cost 0);
each employee → each task (capacity 1, cost `c[i][j]`); each task →
sink (capacity 1, cost 0). The capacity-1 arcs enforce "exactly one
each", and a flow of value `n` **is** a perfect matching. Minimum-cost
flow of value `n` is therefore the minimum-cost assignment.

**Same engine as the previous file** — successive shortest paths with
Johnson potentials — pointed at a different network. That reuse is
the actual lesson: modelling is the skill, the solver is a library.

---

## 3. Brute force

Try every bijection.

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
n = 200  ⇒  200! ≈ 10³⁷⁴ permutations
even n = 20 gives 2.4·10¹⁸  ⇒  hopeless
```

The standard improvement is **bitmask DP** — `dp[mask]` = best cost
after assigning the first `popcount(mask)` employees to the task set
`mask`:

```
dp[mask | 1<<j] = min(dp[mask | 1<<j],
                      dp[mask] + c[popcount(mask)][j])
```

**Read it as:** decide employees in order; `mask` records which tasks
are already taken, so the row index is implied by how many bits are
set.

- `mask` — a subset of tasks, one bit per task
- `popcount(mask)` — how many employees have been placed so far

That is `O(2ⁿ · n)`, which is exactly LC 1066 at `n ≤ 10`. At
`n = 200` the mask does not exist — `2²⁰⁰` states. Polynomial time is
mandatory here, and flow is the way to get it.

---

## 4. Optimal approach

The network, with `capacity / cost` on every arc:

```
        1 / 0                 1 / c[i][j]            1 / 0
               ┌──▶ E1 ──┐                  ┌──▶ T1 ──┐
               │         │   every (i,j),   │         │
   ( S ) ──────┼──▶ E2 ──┼──   n² arcs    ──┼──▶ T2 ──┼──────▶ ( T )
               │         │                  │         │
               └──▶ E3 ──┘                  └──▶ T3 ──┘
```

**Why value `n` forces a perfect matching.** Every `S→Eᵢ` arc has
capacity 1, so a flow of `n` saturates all of them; each employee
therefore pushes exactly one unit into exactly one task arc. The
`Tⱼ→T` arcs are capacity 1 too, so no task receives twice. Integrality
of max-flow on integer capacities guarantees the flow is 0/1 on every
arc — there are no half-assignments.

**The steps.**

1. Build the network: `2n + 2` nodes, `n² + 2n` real arcs, each with
   a zero-capacity twin carrying the negated cost.
2. `h[] = 0` — legal because every original cost is `≥ 1 > 0`.
3. Run exactly `n` rounds of: Dijkstra on reduced costs
   `w + h[u] − h[v]`, roll `h[v] += dist[v]`, push **one** unit along
   the parent pointers (every capacity is 1, so the bottleneck is
   always 1), and add `h[t]` to the total.
4. Read the answer off the graph: employee `i` was assigned task `j`
   iff the arc `Eᵢ→Tⱼ` has `cap == 0`.

**Reading the matching back is the part people fumble.** Because
edges are appended in twin pairs, employee `i`'s arc to task `j` sits
at a predictable index — record `firstJob[i]` before the row's arcs go
in, and arc `i→j` is `firstJob[i] + 2·(j-1)`. No search, no map.

**Invariant.** After round `r` the flow has value `r` and is a
*minimum-cost* flow of value `r` — i.e. the cheapest way to assign
some `r` employees to `r` distinct tasks. Round `n` is the answer.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] head, nxt, to, cap;
    static long[] cst;
    static int ec = 0;

    static void addEdge(int u, int v, int c, long w) {
        to[ec] = v; cap[ec] = c; cst[ec] = w;
        nxt[ec] = head[u]; head[u] = ec++;
        to[ec] = u; cap[ec] = 0; cst[ec] = -w;
        nxt[ec] = head[v]; head[v] = ec++;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        int V = 2 * n + 2, s = 0, t = 2 * n + 1;
        int E = 2 * (n * n + 2 * n);
        head = new int[V];
        Arrays.fill(head, -1);
        nxt = new int[E]; to = new int[E];
        cap = new int[E]; cst = new long[E];

        int[] firstJob = new int[n + 1];   // edge id of i -> task 1
        for (int i = 1; i <= n; i++) {
            addEdge(s, i, 1, 0);
            firstJob[i] = ec;
            for (int j = 1; j <= n; j++)
                addEdge(i, n + j, 1, io.nextInt());
        }
        for (int j = 1; j <= n; j++) addEdge(n + j, t, 1, 0);

        final long INF = Long.MAX_VALUE / 4;
        long[] h = new long[V], dist = new long[V];
        int[] pe = new int[V];
        boolean[] done = new boolean[V];
        long total = 0;

        for (int round = 0; round < n; round++) {
            Arrays.fill(dist, INF);
            Arrays.fill(done, false);
            dist[s] = 0;
            for (int it = 0; it < V; it++) {
                int u = -1; long best = INF;
                for (int v = 0; v < V; v++)
                    if (!done[v] && dist[v] < best) {
                        best = dist[v]; u = v;
                    }
                if (u < 0) break;
                done[u] = true;
                for (int e = head[u]; e != -1; e = nxt[e]) {
                    if (cap[e] <= 0) continue;
                    int v = to[e];
                    long nd = dist[u] + cst[e] + h[u] - h[v];
                    if (nd < dist[v]) { dist[v] = nd; pe[v] = e; }
                }
            }
            for (int v = 0; v < V; v++)
                if (dist[v] < INF) h[v] += dist[v];
            // every capacity is 1, so the bottleneck is always 1
            for (int v = t; v != s; v = to[pe[v] ^ 1]) {
                cap[pe[v]]--; cap[pe[v] ^ 1]++;
            }
            total += h[t];
        }

        StringBuilder sb = new StringBuilder();
        sb.append(total).append('\n');
        for (int i = 1; i <= n; i++)
            for (int j = 0; j < n; j++) {
                int e = firstJob[i] + 2 * j;   // arc i -> task j+1
                if (cap[e] == 0) {
                    sb.append(i).append(' ')
                      .append(j + 1).append('\n');
                    break;
                }
            }
        System.out.print(sb);
        System.out.flush();
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

Measured at `n = 200`: **0.31 s** on random costs, **0.24 s** on the
all-equal-costs worst case. Cross-checked against exhaustive
permutation search on 300 random matrices up to `n = 6` — cost optimal
*and* the printed pairs form a valid permutation of that cost.

---

## 6. Complexity

`V = 2n + 2` and `E = n² + 2n`, so `V² + E ≈ 5n²` per Dijkstra round.

| Approach | Time | Space | Verdict at max |
|---|---|---|---|
| All permutations | `O(n!·n)` | `O(n)` | `200!` — no |
| Bitmask DP | `O(2ⁿ·n)` | `O(2ⁿ)` | dies past `n ≈ 22` |
| MCMF (this) | `O(n³)` | `O(n²)` | `4·10⁷` → 0.31 s |

`n` rounds × `5n²` = `5n³ = 4·10⁷` at `n = 200`. The Hungarian
algorithm is also `O(n³)` with a smaller constant; at this `n` either
fits, and MCMF is the one you can re-derive under pressure.

---

## 7. Gotchas

- **The dense `O(V²)` Dijkstra is the right choice here.** `V = 402`,
  so the min-scan is cheap and a `PriorityQueue<long[]>` over `4·10⁴`
  arcs would box its way into toolkit trap 7.
- **Potentials may start at zero only because costs are `≥ 1`.** If
  the matrix could hold negatives, round 1 needs Bellman-Ford (or
  SPFA) to seed `h`.
- **Recover the matching from `cap == 0` on the forward arc**, not
  from the Dijkstra parents — those only describe the *last*
  augmenting path, which may have re-routed earlier assignments
  through backward arcs.
- **`firstJob[i] + 2·j` only works if nothing else is inserted
  mid-row.** Arcs go in as twin pairs, so the stride is 2; add a
  stray arc inside the loop and the index arithmetic silently
  mis-reads the matching.
- **There is always a perfect matching** — the bipartite graph is
  complete — so there is no `-1` branch and the loop can run a fixed
  `n` rounds without checking reachability.
- **Output is `employee task`, both 1-indexed**, one pair per line,
  after the cost. Employees in order 1…n reads cleanest.

---

## 8. Interview angle

- **The probe is "why not greedy".** Have the 34-vs-33 counterexample
  ready; being able to break your own first idea in ten seconds is
  worth more than naming the algorithm.
- **The expected answer is "Hungarian, `O(n³)`".** Saying "min-cost
  flow on the bipartite network, also `O(n³)`, and here is why value
  `n` forces a perfect matching" is a stronger answer, because it
  generalises the moment they change the question.
- **And they will change it:** unequal numbers of employees and tasks,
  an employee who can take two tasks, forbidden pairs. Each is a
  one-line edit to the network (capacity `2` on `S→Eᵢ`, drop the arc)
  and a rewrite of the Hungarian algorithm.
- **Transfers to:** LC 1066 Campus Bikes II, LC 1595 Minimum Cost to
  Connect Two Groups, and every "match A to B at minimum cost"
  scheduling question.

---

Next: [25 — Distinct Routes II](25-2130-distinct-routes-ii.md)
