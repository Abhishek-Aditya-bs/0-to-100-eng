# 21. Visiting Cities

> **CSES 1203** · [Task page](https://cses.fi/problemset/task/1203)
> **Difficulty** ★★★★☆ · **Pattern** shortest-path DAG + cover sweep
> **LeetCode cousin** LC 1976 *Number of Ways to Arrive at Destination*
> **Harness** FastIO required

## 1. The problem

There are `n` cities and `m` priced one-way flights. You will fly from city 1
to city `n` **as cheaply as possible**. Which cities are you certain to visit —
that is, which cities lie on *every* minimum-price route?

**Input.** First line `n` and `m`; then `m` lines `a b c`: a flight `a → b`
costing `c`. A route from 1 to `n` is guaranteed to exist.

**Output.** First `k`, the number of certainly-visited cities; then those `k`
cities in increasing order.

| Quantity | Bound |
|---|---|
| `n` (cities) | `1 ≤ n ≤ 10⁵` |
| `m` (flights) | `1 ≤ m ≤ 2·10⁵` |
| `c` (price) | `1 ≤ c ≤ 10⁹` |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
5 6                      4
1 2 3                    1 3 4 5
1 3 4
2 3 1
2 4 5
3 4 1
4 5 8
```

Two routes cost 13: `1→2→3→4→5` and `1→3→4→5`. (`1→2→4→5` costs 16.) City 2 is
on the first route only, so the certain cities are 1, 3, 4, 5.

## 2. What is really being asked

**Two questions stacked.** First, *which cities can appear on a cheapest
route?* Second, *of those, which appear on all of them?* Keep them separate;
conflating them is the usual wrong answer.

**Question one is the classic two-Dijkstra trick.** Let `d1[v]` be the cheapest
price from 1 to `v`, and `d2[v]` the cheapest from `v` to `n` (Dijkstra on the
reversed graph). With `D = d1[n]`:

```
v is on some cheapest route   ⇔   d1[v] + d2[v] = D
```

**Read it as:** a city helps only if the best way in plus the best way out
still adds up to the global best price; one unit over and no cheapest route
can afford to pass through it.

- `d1`, `d2` — cheapest prices *to* `v` and *from* `v`; `∞` if unreachable
- `D` — the cheapest price overall, `d1[n]`

**Question two is problem 20 again.** Keep only those cities and only the
edges that are *tight* (`d1[u] + c + d2[v] = D`). The result is the
**shortest-path DAG**: every city in it sits on a cheapest route, every route
through it is cheapest. A city is certain exactly when it is on every source-
to-sink path of that DAG — an s-t dominator — and on a DAG that is the
interval-cover sweep from *Critical Cities*.

**The gift here is the ordering.** The sweep needs a topological order;
Dijkstra hands you one for free, because it finalises cities in non-decreasing
`d1` and every tight edge strictly increases `d1` (prices are `≥ 1`). No
topological sort, no SCCs: just record the pop order.

## 3. Brute force

**The honest first idea.** Delete each city in turn and re-run Dijkstra; if the
cheapest price changes (or the route disappears), that city was certain.

**Cost.** `n` Dijkstras, each `O(m log n)`.

```
n · m log n = 10⁵ × 2·10⁵ × 17 ≈ 3.4·10¹¹ operations
Java does ~10⁸ simple ops/s  ⇒  ~1 hour  ⇒  TLE (limit 1.00 s)
```

**The other tempting idea is worse.** "Enumerate every cheapest route and
intersect them" — a grid-shaped graph has exponentially many cheapest routes,
so the enumeration never even finishes for `n = 20`, let alone `10⁵`. Counting
routes is cheap (that is LC 1976); listing them is not.

## 4. Optimal approach

```
 d1: 0  3  4  5 13     d2: 13 10  9  8  0     D = 13

 tight?  1->2 : 0+3+10 = 13 yes   2->4 : 3+5+8 = 16 no
         1->3 : 0+4+ 9 = 13 yes   3->4 : 4+1+8 = 13 yes
         2->3 : 3+1+ 9 = 13 yes   4->5 : 5+8+0 = 13 yes

 kept cities in Dijkstra pop order (= d1 order):

   rank:    0      1      2      3      4
   city:   (1) -> (2) -> (3) -> (4) -> (5)
            └──── 1->3 ────┘  this tight edge spans rank 1
   cover:   0      1      0      0      0
   certain: 1             3      4      5
```

**Step 1 — two Dijkstras.** `d1` on the graph, `d2` on the reversed graph. Save
the order in which the first Dijkstra finalises cities; that array is already
sorted by `d1`.

**Step 2 — keep the useful cities.** Walk that order and keep `v` when
`d1[v] + d2[v] = D`, giving each kept city a rank `0, 1, 2, …` in `d1` order.
Rank 0 is city 1 and the last rank is city `n`.

**Step 3 — paint with the tight edges.** An edge `u → v` of price `c` is tight
when `d1[u] + c + d2[v] = D`. Because `c ≥ 1`, a tight edge always jumps
strictly forward in rank, so it paints the ranks strictly between its ends:

```
tight edge u -> v  :  diff[rank(u) + 1]++ ,  diff[rank(v)]--
cover(i)           =  diff[0] + diff[1] + … + diff[i]
city at rank i is certain  ⇔  cover(i) = 0
```

**Read it as:** a tight edge that hops over a city proves that city is
skippable while still paying the minimum; a city nobody hops over is certain.

- `diff` — difference array: `+1` where a painted range opens, `−1` one past
  its end, prefix-summed in the final pass
- `cover(i)` — how many tight edges step over rank `i`

**Step 4 — sweep once** over the ranks, collect the cities with `cover = 0`,
print them in increasing *city number* (not rank order).

**Invariant.** The kept cities, listed in Dijkstra pop order, are a topological
order of the tight DAG, and `cover(i)` counts exactly the tight edges that jump
over position `i`.

**Why ties are harmless.** Two kept cities can share the same `d1`, and their
relative rank is then arbitrary. Neither can be certain — a route reaching one
at price `d1` cannot also reach the other at the same price — and the sweep
agrees: the tight edge leaving the earlier one lands strictly past the later
one, painting it. The argument needs `c ≥ 1`; with zero-price flights the tight
subgraph could contain a cycle, `d1` would stop being a topological order, and
this entire approach collapses.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;
    static long[] hk;          // heap keys = distances
    static int[] hv;           // heap values = cities
    static int hn, ordLen;

    static void swap(int a, int b) {
        long t = hk[a]; hk[a] = hk[b]; hk[b] = t;
        int u = hv[a]; hv[a] = hv[b]; hv[b] = u;
    }

    static void push(long k, int v) {
        int i = hn++;
        hk[i] = k; hv[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (hk[p] <= hk[i]) break;
            swap(p, i); i = p;
        }
    }

    static int pop() {
        int top = hv[0];
        hk[0] = hk[--hn]; hv[0] = hv[hn];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hn && hk[l] < hk[s]) s = l;
            if (r < hn && hk[r] < hk[s]) s = r;
            if (s == i) break;
            swap(s, i); i = s;
        }
        return top;
    }

    // ord (may be null) receives cities in order of finalisation,
    // which is exactly non-decreasing distance order
    static void dijkstra(int src, int n, int[] st, int[] adj,
                         int[] wt, long[] d, int[] ord) {
        Arrays.fill(d, INF);
        boolean[] done = new boolean[n + 1];
        hn = 0; d[src] = 0; push(0L, src);
        int cnt = 0;
        while (hn > 0) {
            long k = hk[0];
            int v = pop();
            if (done[v]) continue;      // lazy deletion
            done[v] = true;
            if (ord != null) ord[cnt++] = v;
            for (int e = st[v]; e < st[v + 1]; e++) {
                int u = adj[e];
                long nd = k + wt[e];
                if (nd < d[u]) { d[u] = nd; push(nd, u); }
            }
        }
        ordLen = cnt;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m], ec = new int[m];
        int[] fs = new int[n + 2], rs = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt(), c = io.nextInt();
            ea[i] = a; eb[i] = b; ec[i] = c;
            fs[a + 1]++; rs[b + 1]++;
        }
        for (int v = 1; v <= n; v++) {
            fs[v + 1] += fs[v]; rs[v + 1] += rs[v];
        }
        int[] fp = fs.clone(), rp = rs.clone();
        int[] fadj = new int[m], fw = new int[m];
        int[] radj = new int[m], rw = new int[m];
        for (int i = 0; i < m; i++) {
            int p = fp[ea[i]]++;
            fadj[p] = eb[i]; fw[p] = ec[i];
            int q = rp[eb[i]]++;
            radj[q] = ea[i]; rw[q] = ec[i];
        }
        hk = new long[m + 2]; hv = new int[m + 2];
        long[] d1 = new long[n + 1], d2 = new long[n + 1];
        int[] ord = new int[n + 1];
        dijkstra(1, n, fs, fadj, fw, d1, ord);
        int len = ordLen;
        dijkstra(n, n, rs, radj, rw, d2, null);
        long best = d1[n];

        int[] rk = new int[n + 1];
        Arrays.fill(rk, -1);
        int[] good = new int[len];
        int g = 0;
        for (int i = 0; i < len; i++) {     // already sorted by d1
            int v = ord[i];
            if (d2[v] < INF && d1[v] + d2[v] == best) {
                rk[v] = g; good[g++] = v;
            }
        }
        int[] diff = new int[g + 2];
        for (int i = 0; i < m; i++) {
            int u = ea[i], v = eb[i];
            if (rk[u] < 0 || rk[v] < 0) continue;
            if (d1[u] + ec[i] + d2[v] != best) continue;  // DAG edge
            int x = rk[u], y = rk[v];
            if (y > x + 1) { diff[x + 1]++; diff[y]--; }
        }
        boolean[] crit = new boolean[n + 1];
        int cover = 0, cnt = 0;
        for (int i = 0; i < g; i++) {
            cover += diff[i];
            if (cover == 0) { crit[good[i]] = true; cnt++; }
        }
        io.println(cnt);
        StringBuilder out = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            if (crit[v]) out.append(v).append(' ');
        }
        if (out.length() > 0) out.setLength(out.length() - 1);
        io.println(out);
        io.flush();
    }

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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Delete a city, re-Dijkstra | `O(n·m log n)` | `O(n+m)` | ~1 hour, TLE |
| Enumerate cheapest routes | exponential | — | never finishes |
| Two Dijkstras + sweep | `O(m log n)` | `O(n + m)` | ~0.15 s, AC |

## 7. Gotchas

- **Distances are `long`.** `10⁵` hops at `10⁹` each reaches `10¹⁴`, about
  `10⁵` times past `int` (toolkit trap 3). Every distance array, every
  comparison and the sum `d1[u] + c + d2[v]` is `long`.
- **The packed-`long` priority queue does not fit here.** The usual CSES trick
  — `key << 20 | node` in a `PriorityQueue<Long>` — needs 47 bits of distance
  plus 17 bits of city index, and a signed `long` has 63. Hence the hand-rolled
  binary heap over `long[] hk` and `int[] hv`: no boxing (toolkit trap 7), no
  packing, no overflow.
- **Check `d2[v] < INF` before adding.** `INF + c + INF` does not overflow with
  `INF = Long.MAX_VALUE / 4`, but a city that reaches nothing must never be
  called useful; leave the guard in rather than relying on arithmetic luck.
- **Only tight edges paint.** Painting with every edge between two kept cities
  invents skips that cost more than `D`, and certain cities silently vanish
  from the answer.
- **Lazy deletion, not `decrease-key`.** The heap holds stale entries; the
  `done[v]` test discards them on pop. Without it the pop order repeats cities
  and the rank array is corrupted.
- **`n = 1` is legal.** Then `D = 0`, city 1 is the only city and the answer is
  `1` followed by `1`. The code handles it because rank 0 is never painted.

## 8. Interview angle

- **The probe is whether you know `d1[v] + d2[v] = D`.** It is the standard
  opener for every "which vertices/edges can lie on a shortest path" question,
  and the interviewer expects it within a minute of hearing the problem.
- **The follow-up is always "and which lie on *all* of them?"** That is where
  candidates stall. The move is to name the shortest-path DAG and then say
  "this is now an s-t dominator question on a DAG, which is a sweep" — the same
  machinery as problem 20, minus the work of building a topological order.
- **Expect "what breaks with zero-cost edges?"** Tight edges stop increasing
  `d1`, the tight subgraph can hold a cycle, and you must condense it first.
  Knowing the exact hypothesis your ordering rests on is the senior signal.
- **Transfers to** LC 1976 *Number of Ways to Arrive at Destination* (count
  paths in the same tight DAG) and LC 2662 / route-planning questions where
  "must-pass" nodes drive caching or pre-computation.
