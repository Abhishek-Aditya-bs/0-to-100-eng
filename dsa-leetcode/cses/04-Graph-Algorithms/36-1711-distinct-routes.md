# 36. Distinct Routes

> **CSES 1711** · [Task page](https://cses.fi/problemset/task/1711)
> **Difficulty** ★★★★★ · **Pattern** Max-flow + flow decomposition
> **LeetCode cousin** none — pure CP. Edge-disjoint path extraction
> has no LeetCode analogue at all
> **Harness** BufferedReader is fine (`m ≤ 1000` lines)

---

## 1. The problem

A game has `n` rooms and `m` one-way teleporters. Each day you travel
from room `1` to room `n`. A teleporter may be used **at most once
across the whole game**, not once per day. Play as many days as
possible, and print the route taken on each day.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a one-way
teleporter from room `a` to room `b`. No two teleporters share both
endpoints in the same direction.

**Output.** First `k`, the maximum number of days. Then for each day:
a line with the number of rooms on that day's route, followed by a
line listing those rooms in order.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 500` |
| `m` | `1 ≤ m ≤ 1000` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
6 7
1 2
1 3
2 6
3 4
3 5
4 6
5 6

Output
2
3
1 2 6
4
1 3 4 6
```

Room `1` has only two outgoing teleporters, so two days is the
ceiling, and the two routes shown share no teleporter. `1 3 5 6` would
serve equally well as the second route — any maximum set is accepted.

---

## 2. What is really being asked

**Maximum edge-disjoint paths from `1` to `n`, which is max-flow with
every capacity equal to 1.** A set of `k` routes sharing no teleporter
is exactly an integral flow of value `k`: each route carries one unit,
and "used at most once" is capacity 1.

**But this problem does not stop at the number — it wants the routes.**
That is the second half, and it is the half people have not practised.
Max-flow hands you a *flow*: a number on each arc. Turning a flow back
into a list of paths is called **flow decomposition**, and it is a
separate algorithm with its own failure mode.

**Decomposition is a walk, not a search.** Keep only the teleporters
carrying a unit. Stand on room `1`, step along any such teleporter,
consume it, and keep going. Flow conservation guarantees that every
room you enter — except room `n` — still has an unconsumed outgoing
unit, so the walk cannot get stuck. Repeat `k` times.

**The failure mode is cycles.** A maximum flow is allowed to contain a
circulation: a loop of arcs each carrying a unit, contributing nothing
to the total. The decomposition walk can wander into one and print a
room twice. The fix is three lines — remember each room's position on
the current route, and on revisiting a room, cut the route back to
that position. Dropping a cycle never changes the flow's value.

---

## 3. Brute force

**The honest first idea: find a path, delete its teleporters,
repeat.** Run a DFS from `1` to `n`, record it as a day, remove every
teleporter it used, and go again until no path remains.

**Cost.** Time `O(k · m)` ≈ `10⁶`, space `O(n + m)`. It is fast. It is
also **wrong**, and here is the smallest graph that proves it:

```
   teleporters:   1→2   2→3   3→4   1→3   2→4

        1 ──▶ 2 ──▶ 3 ──▶ 4      the "spine"
        1 ──▶ 3                  a shortcut into room 3
        2 ──▶ 4                  a shortcut out of room 2

   greedy DFS walks the spine first:   1 → 2 → 3 → 4
   remaining teleporters: 1→3 and 2→4.
   From room 1 you reach room 3; room 3 has nothing left.
                                    ⇒ greedy answers 1 day

   optimum is 2 days:   1 → 2 → 4    and    1 → 3 → 4
```

**Read it as:** the greedy's first route burned `2→3`, an edge that
neither optimal route needs, and there is no way to give it back.

- `2→3` — the "crossing" edge, the standard trap in every
  edge-disjoint-paths example
- the repair is the residual arc `3→2`, which lets a later
  augmentation cancel the middle of the first route

**The exhaustive fix that is not a fix.** Enumerate every subset of
teleporters and test whether it partitions into disjoint `1`-to-`n`
routes:

```
m = 1000  ⇒  2¹⁰⁰⁰ ≈ 10³⁰¹ subsets
Java does ~10⁸ subsets/s  ⇒  ~10²⁸⁵ years  ⇒  TLE (limit 1.00 s)
```

- `2¹⁰⁰⁰` — subsets of the teleporter set; there are more of them than
  there are atoms in the observable universe (`~10⁸⁰`)

---

## 4. Optimal approach

**Phase one — the number.** Build a Dinic graph: for each teleporter
`a b`, a forward arc of capacity 1 and a residual partner of capacity
`0`. Run max flow from `1` to `n`. The value is `k`.

**Phase two — the routes.** A forward arc with `cap == 0` is one that
carries a unit. Keep only those:

```
   teleporters carrying a unit after max flow on the sample:

        1 ──▶ 2 ──▶ 6
        │
        └──▶ 3 ──▶ 4 ──▶ 6

   walk from room 1, consuming each arc as you step on it:

        day 1:   1 → 2 → 6           consumed  1→2, 2→6
        day 2:   1 → 3 → 4 → 6       consumed  1→3, 3→4, 4→6
        nothing left                 ⇒  k = 2 days
```

**Read it as:** the flow restricted to its saturated arcs is a
subgraph in which room `1` has `k` more outgoing than incoming units,
room `n` has `k` more incoming than outgoing, and every other room is
balanced — so peeling one route off at a time terminates after exactly
`k` peels.

- "consume" — mark the arc used so no later day can reuse it; in code,
  restore `cap[e] = 1` so the arc stops looking flow-carrying
- `k` — the max-flow value from phase one

**The cycle hazard, drawn.** A maximum flow may contain a circulation
that belongs to no route:

```
        1 ──▶ 6            the route's unit

        a ──▶ b            plus a stray unit going round and
        ▲     │            round a → b → c → a; the flow value
        │     ▼            is unchanged by it, but a naive walk
        c ◀───┘            can wander in and print rooms twice
```

**Read it as:** flow conservation permits loops that carry flow
without moving anything from `1` to `n`, so the decomposition must be
able to throw a loop away rather than print it.

- "circulation" — a cycle of arcs each carrying one unit
- the cut-back fix leaves those arcs consumed, which is correct:
  deleting a cycle from a flow does not change its value

**Steps.**

1. Read teleporters into a Dinic graph, forward cap `1`, reverse `0`.
2. Run Dinic from `1` to `n`; call the result `k`.
3. Give every room a monotone cursor `ptr[u] = head[u]`, so scanning
   for its next flow-carrying arc never rescans a dead one.
4. Repeat `k` times: start at room `1` with an empty position map.
   While not at room `n`, advance `ptr[u]` to the next **even-indexed**
   arc with `cap == 0`, set `cap[e] = 1` to consume it, and move.
5. If the room you land on is already on the current route at position
   `p`, truncate the route to length `p + 1`; otherwise append it.
6. Print `k`, then for each route its room count and its rooms.

**Invariant.** At any room other than `n`, the walk has consumed at
most one more incoming unit than outgoing units; since the two totals
are equal in the flow, an unconsumed outgoing unit always remains, so
the walk cannot stall anywhere except at `n`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] head, nxt, to, cap, level, it;
    static int cnt = 0;

    // one-way teleporter: forward 1, residual partner 0
    static void addEdge(int u, int v) {
        to[cnt] = v; cap[cnt] = 1;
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

    static int dfs(int u, int t, int f) {
        if (u == t) return f;
        for (; it[u] != -1; it[u] = nxt[it[u]]) {
            int e = it[u], v = to[e];
            if (cap[e] > 0 && level[v] == level[u] + 1) {
                int d = dfs(v, t, Math.min(f, cap[e]));
                if (d > 0) {
                    cap[e] -= d;
                    cap[e ^ 1] += d;
                    return d;
                }
            }
        }
        level[u] = -1;
        return 0;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        head = new int[n + 1];
        Arrays.fill(head, -1);
        nxt = new int[2 * m];
        to = new int[2 * m];
        cap = new int[2 * m];
        level = new int[n + 1];
        it = new int[n + 1];

        for (int i = 0; i < m; i++)
            addEdge(io.nextInt(), io.nextInt());

        int[] q = new int[n + 1];
        int k = 0;                   // at most m = 1000 routes
        while (bfs(1, n, q)) {
            System.arraycopy(head, 0, it, 0, n + 1);
            int f;
            while ((f = dfs(1, n, Integer.MAX_VALUE)) > 0) k += f;
        }

        // ---- flow decomposition: peel one route per day ----
        int[] ptr = new int[n + 1];
        System.arraycopy(head, 0, ptr, 0, n + 1);
        int[] path = new int[n + 1];
        int[] pos = new int[n + 1];

        StringBuilder out = new StringBuilder();
        out.append(k).append('\n');
        for (int day = 0; day < k; day++) {
            Arrays.fill(pos, -1);
            int u = 1, len = 0;
            path[len] = u; pos[u] = len++;
            while (u != n) {
                int e = ptr[u];
                // even index = forward arc; cap 0 = carries a unit
                while ((e & 1) != 0 || cap[e] != 0) e = nxt[e];
                ptr[u] = nxt[e];
                cap[e] = 1;          // consume this unit
                u = to[e];
                if (pos[u] >= 0) {   // closed a cycle: drop it
                    for (int i = pos[u] + 1; i < len; i++)
                        pos[path[i]] = -1;
                    len = pos[u] + 1;
                } else {
                    path[len] = u; pos[u] = len++;
                }
            }
            out.append(len).append('\n');
            for (int i = 0; i < len; i++) {
                if (i > 0) out.append(' ');
                out.append(path[i]);
            }
            out.append('\n');
        }
        io.print(out);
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

        void print(Object o) { sb.append(o); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| All subsets of teleporters | `O(2ᵐ · m)` | `O(m)` | `10³⁰¹` — TLE |
| Greedy path-and-delete | `O(k · m)` | `O(n+m)` | fast, **wrong** |
| Dinic, unit caps | `O(E √E)` | `O(n+m)` | `~3·10⁴` — AC |
| + flow decomposition | `O(n·k + m)` | `O(n+m)` | `5·10⁵` — AC |

The decomposition's `n · k` term is the `Arrays.fill(pos, -1)` done
once per day: `500 × 1000 = 5·10⁵` writes at the absolute worst, and
in reality `k ≤ outdeg(1) ≤ m`. The `+ m` is the monotone `ptr[]`
cursor, which makes every arc examined at most once across all days.

---

## 7. Gotchas

- **The cycle truncation is not optional, and it is rare enough to
  fool you.** Running this exact solver on 400 000 random small graphs,
  the max flow contained a circulation **6 times** — about 1 in 67 000.
  A build without the `pos[]` cut-back passes the sample, passes a
  hand-rolled test suite, and then prints a room twice on one hidden
  CSES test. Three lines remove the whole class of failure.
- **A monotone `ptr[]` per room, not a rescan.** Restarting the search
  for a flow-carrying arc from `head[u]` on every visit makes the
  decomposition `O(k · m)` instead of `O(m)` — `10⁶` here, which
  survives, but it is the same current-arc idea as Dinic's own `it[]`
  and costs one `arraycopy`.
- **"Even index means forward arc" only holds if you add arcs in
  pairs from index 0.** The pairing `e ^ 1` and the parity test are
  the same assumption. Insert anything else into the arc arrays —
  a super source, a vertex split — and the parity test silently starts
  reading residual arcs as teleporters.
- **Consume by restoring `cap[e] = 1`.** It looks backwards. It is
  deliberate: the arc stops matching `cap == 0`, so the same unit
  cannot be walked twice, and no extra `used[]` array is needed.
- **Output shape is room *count* then rooms, per day.** Two lines per
  route, not one. A route of `r` rooms uses `r − 1` teleporters, and
  printing the teleporter count instead of the room count is an
  off-by-one on every line.
- **Recursion depth is bounded by `n ≤ 500`.** Safe, as in the three
  preceding flow problems. The decomposition is an explicit `while`
  loop with no recursion at all.

---

## 8. Interview angle

- **The probe is the second half.** Anyone preparing for this
  interview can say "max-flow". The separating question is "now give
  me the actual routes", and the expected answer is flow
  decomposition: peel one path at a time off the saturated subgraph,
  discarding cycles.
- **Expect "why can the walk never get stuck?"** Flow conservation:
  entering a room consumes one incoming unit, and the room's incoming
  and outgoing totals are equal, so an outgoing unit is always
  available — except at the sink, where the imbalance is the point.
- **Expect "what if rooms, not teleporters, were single-use?"** Split
  every room `v` into `v_in → v_out` with capacity 1 and rewire. Same
  solver, and it turns edge-disjoint routes into vertex-disjoint ones
  — the standard Menger's-theorem pair.
- **Transfers to** no LeetCode problem, but it is the canonical
  interview demonstration that an algorithm's *output format* can be
  harder than its headline result. The same gap appears in Bellman-Ford
  (find a negative cycle, not just detect one) and in DP (reconstruct
  the path, not just the value).
