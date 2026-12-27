# 18. Investigation

> **CSES 1202** · [Task page](https://cses.fi/problemset/task/1202)
> **Difficulty** ★★★★☆ · **Pattern** Dijkstra carrying four DP values
> **LeetCode cousin** LC 1976 Number of Ways to Arrive at Destination
> — the same "Dijkstra plus a counter" shape, one statistic instead
> of four
> **Harness** FastIO required

---

## 1. The problem

Fly from city `1` to city `n` over one-way priced flights, and report
four numbers about the cheapest routes at once.

**Input.** First line `n` and `m`. Then `m` lines `a b c` — a one-way
flight from `a` to `b` costing `c`.

**Output.** Four integers on one line: the minimum total price; how
many minimum-price routes exist, mod `10⁹ + 7`; the fewest flights in
any minimum-price route; the most flights in any minimum-price route.
A route from `1` to `n` is guaranteed to exist.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Structure | directed, cycles allowed |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 4 5
1 2 4
2 4 5
1 3 2
3 4 3

Output
5 2 1 2
```

The cheapest price is `5`, reached two ways: the direct flight `1→4`
(one flight) and `1→3→4` costing `2 + 3` (two flights). So the flight
count over cheapest routes ranges from `1` to `2`.

---

## 2. What is really being asked

**One Dijkstra, four accumulators.** The distances are an ordinary
non-negative-weight shortest-path problem. The other three answers are
DP values that ride along on the same relaxations — a count, a min and
a max, all conditioned on "only among cheapest routes".

**The graph is not promised acyclic.** Nothing in the statement
forbids cycles, which immediately rules out the topological DP that
solved CSES 1680 and 1681. It also rules out plain BFS (edges are
weighted), 0-1 BFS (`c` is not restricted to `{0,1}`), Floyd-Warshall
(`n³ = 10¹⁵`) and Bellman-Ford (`n·m = 2·10¹⁰`). Non-negative weights
plus a sparse graph is exactly Dijkstra's territory.

**The cheapest routes form their own DAG.** Keep only the edges with
`dist[u] + c = dist[v]` and you get the *shortest-path DAG*: a graph
that is acyclic for free, because every edge strictly increases `dist`
when `c ≥ 1`. Counting routes and measuring hop counts on that DAG is
the 1681 DP again — but you never have to build it explicitly.

**Why one pass is enough.** Because every `c ≥ 1`, a node that feeds
`v` on a cheapest route has strictly smaller `dist`, so Dijkstra pops
it strictly earlier. By the time `v` is popped, every contribution to
its count, min-hops and max-hops has already arrived.

---

## 3. Brute force

**The honest first idea: DFS every route from `1` to `n`, track the
price and hop count, keep running statistics.** Correct by definition
and needs no theory at all.

**Cost.** Time `O(number of routes)`, space `O(n)`.

The statement's own "modulo `10⁹ + 7`" says the route count does not
fit in a `long`, so enumeration is hopeless before you write a line.
With cycles allowed, a naive DFS does not even terminate.

**The respectable near-miss: Bellman-Ford, then a DAG DP.** Relax all
`m` edges `n` times for the distances, then topologically sweep the
shortest-path DAG for the other three numbers. Correct, no heap, easy
to argue.

```
n · m = 10⁵ × 2·10⁵ = 2 × 10¹⁰ relaxations
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
Dijkstra: (n + m) log n ≈ 3·10⁵ × 17 ≈ 5 × 10⁶  ⇒  ~20 ms
```

**Read it as:** Bellman-Ford buys robustness against negative weights,
and this problem has none — you are paying `4000×` for insurance you
do not need.

- `n · m` — Bellman-Ford's relaxation count
- `log n ≈ 17` — heap depth at `n = 10⁵`

---

## 4. Optimal approach

Run Dijkstra with a hand-rolled binary heap over parallel `long[]` and
`int[]` arrays (toolkit trap 7: a `PriorityQueue<Integer>` boxes every
entry and costs an order of magnitude). Each node carries four values.

```
        dist  cnt  mn  mx
   ┌───┐ 0     1    0   0
   │ 1 │
   └─┬─┘
     │ 2          │ 5 (direct)
     ▼            │
   ┌───┐ 2  1  1  1
   │ 3 │          │
   └─┬─┘          │
     │ 3          │
     ▼            ▼
   ┌───────────────────────────────┐
   │ 4 : first  via 1  → 5, 1, 1, 1│
   │     then   via 3  → 5 ties:   │
   │       cnt 1+1 = 2             │
   │       mn  min(1, 1+1) = 1     │
   │       mx  max(1, 1+1) = 2     │
   └───────────────────────────────┘
```

**Read it as:** a strictly cheaper route *replaces* all four values; a
route that ties *merges* into them — add the count, keep the smaller
hop count and the larger one.

- `dist[v]` — cheapest price from `1` to `v`, a `long`
- `cnt[v]` — cheapest routes to `v`, mod `10⁹ + 7`
- `mn[v]`, `mx[v]` — fewest and most flights among those routes

**Steps.**

1. Read edges into CSR arrays `beg[]`, `to[]`, `w[]` — flat `int[]`,
   no boxed adjacency lists.
2. `dist[1] = 0`, `cnt[1] = 1`, `mn[1] = mx[1] = 0`; everything else
   `dist = INF`. Push `(0, 1)`.
3. Pop the smallest key. Skip it if that node is already finalised
   (lazy deletion — cheaper than a decrease-key heap).
4. For each edge `u → v` of weight `w`, let `nd = dist[u] + w`:
   - `nd < dist[v]` — overwrite all four values from `u` and push.
   - `nd = dist[v]` — `cnt[v] += cnt[u]` mod, `mn[v] = min(mn[v],
     mn[u]+1)`, `mx[v] = max(mx[v], mx[u]+1)`. **Do not push**: `v`
     is either still queued or its distance is already final.
5. Print the four values for node `n`.

**Invariant.** When `u` is popped for the first time, `dist[u]` is
final *and* so are `cnt[u]`, `mn[u]`, `mx[u]` — because every node
that can contribute to them has `dist < dist[u]` and was popped
earlier. This is the one line of the argument that `c ≥ 1` buys you;
with zero-weight edges allowed it would be false and you would have
to build the shortest-path DAG and sweep it separately.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] hk;            // heap keys = distances
    static int[] hv;             // heap values = nodes
    static int hn;

    static void push(long k, int v) {
        int i = hn++;
        hk[i] = k; hv[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (hk[p] <= hk[i]) break;
            swap(p, i);
            i = p;
        }
    }

    static void pop() {
        hk[0] = hk[--hn]; hv[0] = hv[hn];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hn && hk[l] < hk[s]) s = l;
            if (r < hn && hk[r] < hk[s]) s = r;
            if (s == i) break;
            swap(s, i);
            i = s;
        }
    }

    static void swap(int a, int b) {
        long t = hk[a]; hk[a] = hk[b]; hk[b] = t;
        int u = hv[a]; hv[a] = hv[b]; hv[b] = u;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m], ec = new int[m];
        int[] beg = new int[n + 2];

        for (int i = 0; i < m; i++) {
            int a = io.nextInt();
            ea[i] = a;
            eb[i] = io.nextInt();
            ec[i] = io.nextInt();
            beg[a + 1]++;
        }
        for (int v = 1; v <= n; v++) beg[v + 1] += beg[v];

        int[] to = new int[m], w = new int[m];
        int[] fill = new int[n + 2];
        System.arraycopy(beg, 0, fill, 0, n + 2);
        for (int i = 0; i < m; i++) {
            int p = fill[ea[i]]++;
            to[p] = eb[i];
            w[p] = ec[i];
        }

        final long INF = Long.MAX_VALUE / 4;
        long[] dist = new long[n + 1];
        long[] cnt = new long[n + 1];
        int[] mn = new int[n + 1], mx = new int[n + 1];
        boolean[] done = new boolean[n + 1];
        Arrays.fill(dist, INF);
        dist[1] = 0; cnt[1] = 1;

        hk = new long[m + 2];
        hv = new int[m + 2];
        push(0L, 1);

        while (hn > 0) {
            int u = hv[0];
            long d = hk[0];
            pop();
            if (done[u]) continue;   // lazy deletion of stale keys
            done[u] = true;
            for (int e = beg[u]; e < beg[u + 1]; e++) {
                int v = to[e];
                long nd = d + w[e];
                if (nd < dist[v]) {
                    dist[v] = nd;
                    cnt[v] = cnt[u];
                    mn[v] = mn[u] + 1;
                    mx[v] = mx[u] + 1;
                    push(nd, v);
                } else if (nd == dist[v]) {
                    cnt[v] = (cnt[v] + cnt[u]) % MOD;
                    if (mn[u] + 1 < mn[v]) mn[v] = mn[u] + 1;
                    if (mx[u] + 1 > mx[v]) mx[v] = mx[u] + 1;
                }
            }
        }

        StringBuilder out = new StringBuilder();
        out.append(dist[n]).append(' ').append(cnt[n]);
        out.append(' ').append(mn[n]).append(' ').append(mx[n]);
        io.println(out);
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
| Enumerate all routes | `O(2ⁿ)` | `O(n)` | never terminates |
| Bellman-Ford + DAG DP | `O(n·m)` | `O(n+m)` | `2·10¹⁰` — TLE |
| Dijkstra, four values | `O(m log n)` | `O(n+m)` | `5·10⁶` — AC |

`m log n ≈ 2·10⁵ × 17 ≈ 3.4·10⁶` heap operations, ~20 ms in Java.

---

## 7. Gotchas

- **`dist` must be `long`.** A route can use `n − 1 = 99 999` flights
  at `10⁹` each, so the maximum finite distance is about `10¹⁴` —
  five orders of magnitude past `int`. Toolkit trap 3.
- **Do not pack `(dist, node)` into one `long` here.** The usual
  `dist << 17 | node` trick overflows: `10¹⁴ × 2¹⁷ ≈ 1.3·10¹⁹`
  against a `long` ceiling of `9.2·10¹⁸`. That is why the solution
  uses a two-array heap instead of the toolkit's packing recipe —
  one of the rare problems where the packing shortcut breaks.
- **Do not push on the tie branch.** Pushing again on `nd == dist[v]`
  can double-count `cnt[v]` when the stale entry is popped, and it
  can also overflow a heap sized `m + 2`. The tie only merges
  statistics; it never changes a distance, so it never needs a push.
- **`mn`/`mx` are hop counts, not prices — plain `int` is right.** A
  route has at most `n − 1` flights, so they never leave `int` range,
  and they are never taken modulo. Reducing them mod `10⁹ + 7` by
  reflex is a silent wrong answer.
- **Only `cnt` is reduced mod `10⁹ + 7`.** Print `dist[n]` raw; it is
  a real price, not a residue. A common wrong submission takes the
  modulo of all four.
- **Cycles are allowed, so no topological sweep.** The shortest-path
  *sub*graph is acyclic, but the input graph is not. If you build the
  DAG explicitly, its topological sort must be Kahn's iterative
  queue — a recursive one dies at `n = 10⁵` on a path graph, toolkit
  trap 5.

---

## 8. Interview angle

- **The probe is "can you argue the single pass is correct?"** State
  it as: `c ≥ 1` means every predecessor on a cheapest route has a
  strictly smaller distance, so Dijkstra finalises it first. Then add
  the honest caveat — "if zero-weight edges were allowed I would
  build the shortest-path DAG and sweep it", which is the answer to
  the follow-up before it is asked.
- **Expect "what if edges could be free?"** Two-phase: Dijkstra for
  distances, keep the tight edges, topologically sort the resulting
  DAG (tight edges of weight `0` can still form... nothing, since a
  zero cycle would be a tie — say you would contract those SCCs).
- **Expect "what if prices could be negative?"** Then Dijkstra is
  wrong outright and you are in Bellman-Ford / SPFA territory,
  `O(n·m)` — which this input size rejects. Naming the boundary is
  worth as much as the code.
- **Transfers to** LC 1976 almost verbatim, and to LC 787 Cheapest
  Flights Within K Stops, where the extra "at most K" dimension is
  bolted onto the same relaxation loop.
