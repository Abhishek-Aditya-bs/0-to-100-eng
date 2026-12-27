# 10. High Score

> **CSES 1673** · [Task page](https://cses.fi/problemset/task/1673)
> **Difficulty** ★★★★☆ · **Pattern** Bellman-Ford, positive cycle
> **LeetCode cousin** Cheapest Flights Within K Stops (LC 787) — the
> same round-by-round edge relaxation, bounded instead of maximised
> **Harness** FastIO required

---

## 1. The problem

A game has `n` rooms and `m` one-way tunnels, each tunnel carrying a
score that may be negative. Start in room `1`, end in room `n`, reuse
any tunnel as often as you like, and maximise the total. If the score
can be made arbitrarily large, print `-1`.

**Input.** First line `n` and `m`. Then `m` lines `a b x` — a tunnel
`a → b` worth `x` points.

**Output.** The best obtainable score, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2500` |
| `m` | `1 ≤ m ≤ 5000` |
| `x` | `-10⁹ ≤ x ≤ 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 2 3
2 4 -1
1 3 -2
3 4 7
1 4 4

Output
5
```

Three routes exist: `1→2→4` scores `2`, `1→4` scores `4`, and
`1→3→4` scores `-2 + 7 = 5`. Taking the losing tunnel first pays off.

---

## 2. What is really being asked

**This is shortest path with the sign flipped.** Negate every score
and you want the minimum-cost path with negative edges allowed.
Dijkstra is disqualified on sight — it commits to a node the moment it
is popped, and a later negative edge beats that commitment. The named
algorithm for negative edges is **Bellman-Ford**.

**The `-1` case is the real content.** Tunnels may be reused, so a
cycle of positive total score sitting on a legal route is lapped
forever. "Arbitrarily large" is the statement asking you to detect a
positive cycle.

**Two reachability conditions, not one.** A positive cycle only breaks
the answer if you can reach it from room `1` *and* leave it for room
`n`. One stranded in a corner is scenery; "any positive cycle ⇒ `-1`"
is the classic wrong submission.

---

## 3. Brute force

**The honest first idea: enumerate routes.** DFS from room `1`, keep a
running score, record the best value seen at room `n`. With no repeats
that is the longest *simple* path. Time `O(n!)`, space `O(n)`.

```
routes in a dense graph on n nodes ≈ (n−1)!
n = 20    ⇒  ~1.2 × 10¹⁷   already hopeless
n = 2500  ⇒  (2499)!       past every physical bound
```

**Read it as:** enumeration dies before `n = 20`, never mind `2500`.

- `(n−1)!` — the orderings of the other rooms

**It is not merely slow, it is the wrong problem.** Longest *simple*
path is NP-hard, so no polynomial repair exists. The statement rescues
you by allowing repeats: the longest *walk* is polynomial, and is
either bounded or infinite. That reframing is the insight. (Dijkstra
on negated weights is the other dead end — fast and simply wrong: on
the sample it settles room `4` at `4` and never revisits it.)

---

## 4. Optimal approach

Bellman-Ford relaxes every edge, `n − 1` times, maximising instead of
minimising. Round `r` finishes every walk of at most `r` edges.

```
  round: 1    2    3   ...   n−1  │  n
         ├────┴────┴─────────┤    ▼
         every simple route      anything that STILL
         is settled here         improves is riding a
         (≤ n−1 edges)           positive cycle
```

**Read it as:** `n − 1` rounds settle every route that repeats no
room, so a further improvement proves that repeating pays.

- `round r` — one full pass over all `m` edges
- "improves" — `d[a] + x > d[b]` for some tunnel `a → b`

**Why one extra round suffices.** If no edge of a positive cycle `C`
relaxed, then `d[b] ≥ d[a] + x` on every edge of `C`; summing round
`C` cancels the `d` terms and yields `0 ≥ weight(C)`, contradicting
`weight(C) > 0`.

Now the two-sided reachability filter:

```
  1 ──►···──► ┌────────────────┐ ──►···──► n    ⇒  -1
              │ positive cycle │
              └────────────────┘
  1 ──►···──► ( + cycle )   ·  ·  ·   n   ⇒  finite (no way out)
```

**Read it as:** only a positive cycle sitting on a legal `1 → n` route
can inflate the score; any other is scenery.

**Steps.**

1. `d[1] = 0`, all other `d[v] = −∞`; never relax out of `−∞`.
2. Run `n − 1` maximising rounds over all `m` edges.
3. Run one more round; mark every node improved in it `bad`.
4. BFS forward from all `bad` nodes, marking what they reach.
5. Print `-1` if room `n` is marked, else `d[n]`.

**Invariant.** After round `r`, `d[v]` is the best score of a walk
from room `1` to `v` using at most `r` tunnels.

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
        int[] ea = new int[m], eb = new int[m], ew = new int[m];
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt() - 1;
            eb[i] = io.nextInt() - 1;
            ew[i] = io.nextInt();       // |x| ≤ 1e9 fits an int
        }

        final long NEG = Long.MIN_VALUE;
        long[] d = new long[n];
        Arrays.fill(d, NEG);
        d[0] = 0;

        boolean[] bad = new boolean[n];
        for (int r = 0; r < n; r++) {   // n-1 rounds + 1 detector
            boolean last = r == n - 1;
            for (int i = 0; i < m; i++) {
                long du = d[ea[i]];
                if (du == NEG) continue;   // unreachable source
                long cand = du + ew[i];
                if (cand > d[eb[i]]) {
                    d[eb[i]] = cand;
                    if (last) bad[eb[i]] = true;
                }
            }
        }

        int[] st = new int[n + 1];      // CSR adjacency for the BFS
        for (int i = 0; i < m; i++) st[ea[i] + 1]++;
        for (int v = 0; v < n; v++) st[v + 1] += st[v];
        int[] pos = st.clone();
        int[] adj = new int[m];
        for (int i = 0; i < m; i++) adj[pos[ea[i]]++] = eb[i];

        int[] q = new int[n];
        int qh = 0, qt = 0;
        for (int v = 0; v < n; v++) if (bad[v]) q[qt++] = v;
        while (qh < qt) {
            int u = q[qh++];
            for (int e = st[u]; e < st[u + 1]; e++) {
                int v = adj[e];
                if (!bad[v]) { bad[v] = true; q[qt++] = v; }
            }
        }

        io.println(bad[n - 1] ? -1L : d[n - 1]);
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
| Enumerate routes | `O(n!)` | `O(n)` | dead past n ≈ 20 |
| Dijkstra on `−x` | `O(m log n)` | `O(n+m)` | fast, wrong |
| Bellman-Ford + BFS | `O(n·m)` | `O(n+m)` | `1.25·10⁷` — AC |

`n · m = 2500 × 5000 = 1.25 × 10⁷` relaxations — ~30 ms in Java.

---

## 7. Gotchas

- **`long` for `d`.** A walk of `2499` tunnels at `10⁹` reaches
  `2.5·10¹²`, `1000×` past `int`. Toolkit trap 3.
- **Never relax out of `−∞`.** `Long.MIN_VALUE + x` silently wraps to
  a huge positive and paints the whole graph `bad`. The
  `if (du == NEG) continue` guard is load-bearing, not defensive.
- **Reachability both ways.** A cycle room `1` cannot reach never gets
  a finite `d`, so it never relaxes — that half is free. The forward
  BFS to room `n` is the half you must write.
- **Mark nodes, not cycles.** You never need the cycle itself; the
  nodes that relaxed in round `n` are a valid BFS seed, because every
  node of the cycle is reachable from any one of them.
- **`n = 1` with a self-loop.** Room `1` is also room `n`. A `+5`
  self-loop correctly prints `-1`; a `−5` one prints `0`. Both fall
  out of the code — but check, do not assume.

---

## 8. Interview angle

- **The probe is "why not Dijkstra?"** A negative edge can improve a
  node after it has been settled. The next question is "what breaks
  with a negative cycle?" — same machinery, other sign, CSES 1197.
- **Expect "longest path is NP-hard — why is this polynomial?"**
  Repeats are allowed, so you want the longest *walk*, which is either
  bounded by `n − 1` edges or infinite.
- **Follow-up: bound the tunnel count.** With "at most `k` tunnels"
  the positive cycle stops mattering and `k`-round Bellman-Ford *is*
  the answer — LC 787 exactly. Mention SPFA (queue-based
  Bellman-Ford) as the practical speed-up whose worst case is still
  `O(n·m)`, so it buys nothing you can promise.
