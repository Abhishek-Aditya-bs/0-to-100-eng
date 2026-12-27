# 08. Shortest Routes I

> **CSES 1671** · [Task page](https://cses.fi/problemset/task/1671)
> **Difficulty** ★★★★☆ · **Pattern** Dijkstra with a primitive heap
> **LeetCode cousin** Network Delay Time (LC 743) — Dijkstra from one
> source, LC just takes the maximum of the distances at the end
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and `m` one-way flights; flight `i` goes from `a`
to `b` with length `c`. Print the shortest route length from city `1`
to every city `1 … n`.

**Input.** Two integers `n` and `m`, then `m` lines of `a b c`.

**Output.** `n` integers: the shortest route lengths to cities
`1, 2, …, n`. The first is always `0`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input
3 4
1 2 6
1 3 2
3 2 3
1 3 4

Output
0 5 2
```

City `3` is reached directly for `2` — the second `1→3` flight of
length `4` is simply worse. City `2` costs `6` direct, but `1→3→2`
costs `2 + 3 = 5`, so `5` wins. Duplicate flights are legal input.

---

## 2. What is really being asked

**Textbook single-source shortest path with non-negative weights, which
names exactly one algorithm: Dijkstra.** Walk through the alternatives
out loud, because the constraint line decides each one:

- **BFS** needs equal weights. Here `c` ranges over `1 … 10⁹`, so BFS
  is simply wrong, not slow.
- **0-1 BFS** (deque) needs weights in `{0, 1}`. Not this.
- **Floyd-Warshall** computes all pairs in `O(n³)` — `10¹⁵` — and you
  only need one source anyway.
- **Bellman-Ford** handles negative weights at `O(n·m)`. The
  constraint `1 ≤ c` rules negatives out, so you are paying for a
  capability you do not need. See §3 for the arithmetic.
- **Dijkstra** is `O((n + m) log n)` and needs exactly the guarantee
  the statement gives: `c ≥ 1 > 0`.

**The second, quieter question is Java engineering.** `n − 1` hops of
`10⁹` reaches `10¹⁴`, so every distance is a `long` (toolkit trap 3).
And a `PriorityQueue<Integer>` in the relax loop drops you to the
`10⁷` ops/s tier (trap 7), so the heap must stay primitive.

---

## 3. Brute force

**The honest first idea is Bellman-Ford:** relax every flight `n − 1`
times over. After round `k`, every city whose shortest route uses at
most `k` flights is final, and no shortest route uses more than `n − 1`
flights. No heap needed at all.

**Cost.** Time `O(n · m)`, space `O(n + m)`.

```
n = 10⁵,  m = 2·10⁵
n · m = 10⁵ × 2·10⁵ = 2 × 10¹⁰ relaxations
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** twenty billion relaxations is two hundred seconds
against a one-second limit — off by more than two orders of magnitude.

- one "relaxation" is a compare and a conditional store; the
  early-exit variant helps friendly graphs and not the worst case

**And SPFA is not the fix.** The queue-based Bellman-Ford variant is
fast on random graphs and has the same `O(n·m)` worst case, which CSES
does construct. Reaching for SPFA because "it is usually fast" is
exactly the reasoning an interviewer will push back on.

**What Dijkstra buys.** With `c ≥ 1`, the smallest unsettled distance
can never be improved later, so each city needs settling **once**
instead of `n` rounds. That replaces the factor `n` with a factor
`log n`: `2·10¹⁰` becomes about `3·10⁵ × 17 ≈ 5·10⁶`.

---

## 4. Optimal approach

Keep a frontier of tentative distances in a min-heap. Repeatedly settle
the smallest — it can no longer improve — and relax its out-flights.

```
   1 ──6──► 2          heap trace (dist, city)
   │        ▲
   2        3          push (0,1)
   │        │          pop (0,1)  settle d[1]=0
   ▼        │            relax 1→2 (6): push (6,2)
   3 ───────┘            relax 1→3 (2): push (2,3)
   ▲                     relax 1→3 (4): push (4,3)  ← stale later
   └──4── 1            pop (2,3)  settle d[3]=2
                         relax 3→2 (3): push (5,2)
                       pop (4,3)  d[3] already 2 < 4 ⇒ SKIP
                       pop (5,2)  settle d[2]=5
                       pop (6,2)  d[2] already 5 < 6 ⇒ SKIP

   final d = [0, 5, 2]
```

**The steps.**

1. Build flat directed adjacency: `head`/`nxt`/`to`/`wt`, one entry per
   flight (not two — flights are one-way).
2. `dist[1] = 0`, everything else `Long.MAX_VALUE`. Push `(0, 1)`.
3. Pop the smallest `(d, u)`. If `d > dist[u]`, it is a stale copy —
   skip it. This **lazy deletion** is what lets the heap stay a plain
   array with no decrease-key operation.
4. Otherwise relax each out-flight `u → v` of length `w`: if
   `dist[u] + w < dist[v]`, write it and push `(dist[v], v)`.
5. When the heap empties, print `dist[1 … n]`.

**Invariant.** When `(d, u)` is popped with `d == dist[u]`, `dist[u]`
is final. It holds because every edge is non-negative: any other route
to `u` goes through some vertex still in the heap, whose tentative
distance is `≥ d`, so that route costs `≥ d` too. **This is the exact
step that a single negative edge breaks** — and the only reason
Bellman-Ford exists.

**Heap size.** Lazy deletion pushes at most one entry per successful
relaxation plus the source, so `m + 1` slots always suffice. No
resizing, no `ArrayList`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static long[] hk;               // heap keys (distances)
    static int[] hv;                // heap values (cities)
    static int hs;                  // heap size

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[m];     // one entry: flights are one-way
        int[] to = new int[m];
        int[] wt = new int[m];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt(), c = io.nextInt();
            to[i] = b; wt[i] = c;
            nxt[i] = head[a]; head[a] = i;
        }

        long[] dist = new long[n + 1];
        Arrays.fill(dist, Long.MAX_VALUE);
        hk = new long[m + 2];       // lazy deletion ⇒ m+1 is enough
        hv = new int[m + 2];
        hs = 0;
        dist[1] = 0;
        push(0L, 1);
        while (hs > 0) {
            long d = hk[0];
            int u = hv[0];
            pop();
            if (d > dist[u]) continue;      // stale heap entry
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                long nd = d + wt[e];        // long: up to ~10^14
                if (nd < dist[v]) {
                    dist[v] = nd;
                    push(nd, v);
                }
            }
        }

        for (int i = 1; i <= n; i++) {
            if (i > 1) io.print(" ");
            io.print(dist[i]);
        }
        io.println();
        io.flush();
    }

    static void push(long k, int v) {
        int i = hs++;
        hk[i] = k; hv[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (hk[p] <= hk[i]) break;
            swap(p, i);
            i = p;
        }
    }

    static void pop() {
        hk[0] = hk[--hs]; hv[0] = hv[hs];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hs && hk[l] < hk[s]) s = l;
            if (r < hs && hk[r] < hk[s]) s = r;
            if (s == i) break;
            swap(s, i);
            i = s;
        }
    }

    static void swap(int a, int b) {
        long tk = hk[a]; hk[a] = hk[b]; hk[b] = tk;
        int tv = hv[a]; hv[a] = hv[b]; hv[b] = tv;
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
| Floyd-Warshall | `O(n³)` | `O(n²)` | 10¹⁵ — hopeless |
| Bellman-Ford | `O(n·m)` | `O(n+m)` | ~200 s — TLE |
| SPFA | `O(n·m)` worst | `O(n+m)` | hackable — TLE |
| Dijkstra, array heap | `O(m log m)` | `O(n+m)` | ~0.3 s — AC |

`m log m ≈ 2·10⁵ × 18 ≈ 3.6·10⁶` heap operations, each a handful of
`long` compares on a primitive array.

---

## 7. Gotchas

- **`dist` must be `long`.** A route of `n − 1 = 99 999` hops at
  `c = 10⁹` reaches `10¹⁴`, about fifty thousand times the `int` range.
  With `int` the distances wrap negative, and the wrap is silent —
  Dijkstra then "settles" nonsense without ever throwing.
- **Do not pack `(dist, city)` into one `long`.** It is the usual trick
  and it does **not** fit here: `dist` needs 47 bits and `city` needs
  17, which is 64 — one bit past a signed `long`. Parallel `long[]` and
  `int[]` heap arrays are the correct primitive answer.
- **Skip stale entries with `if (d > dist[u]) continue;`.** Without it
  a city is expanded once per push, and the relax loop re-runs on
  already-final distances. It is not a micro-optimisation; on a dense
  graph it is the difference between `O(m log m)` and far worse.
- **Flights are one-way.** Adding the reverse edge is the single most
  common wrong answer on this problem — it passes the sample, because
  the sample's answers happen to be unchanged, and fails test 2.
- **Duplicate flights between the same pair are legal** (the sample has
  two `1→3` flights). Anything that stores one weight per city pair in
  a map, keeping the last rather than the minimum, is wrong. The
  adjacency list keeps both and Dijkstra picks the better one.

---

## 8. Interview angle

- **The probe is "why is Dijkstra correct", and they want the exchange
  argument** — the popped minimum cannot be improved because every
  alternative route leaves through a frontier vertex whose tentative
  distance is already at least as large, and edges are non-negative.
  Say where it breaks: one negative edge and the invariant is gone.
- **The follow-up is negative weights**, which is Bellman-Ford at
  `O(n·m)`, and then "what if there is a negative cycle" — an `n`-th
  round that still relaxes something proves one exists. CSES has both
  as separate problems, and they are the natural next files.
- **"Count the shortest routes" and "k shortest routes"** are the same
  Dijkstra with extra state per vertex, not new algorithms. Spotting
  that the skeleton is unchanged is the senior signal.
- **Transfers to:** LC 743 Network Delay Time, LC 1631 Path With
  Minimum Effort, LC 787 Cheapest Flights Within K Stops (where the
  hop limit forces Bellman-Ford back in), LC 1514 Path with Maximum
  Probability.
