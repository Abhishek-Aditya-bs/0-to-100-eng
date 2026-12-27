# 09. Shortest Routes II

> **CSES 1672** · [Task page](https://cses.fi/problemset/task/1672)
> **Difficulty** ★★★☆☆ · **Pattern** All-pairs shortest paths
> **LeetCode cousin** Find the City With the Smallest Number of
> Neighbors at a Threshold Distance (LC 1334) — the same triple loop
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and `m` bidirectional roads, each with a length.
Then `q` queries arrive, each naming two cities, and each must be
answered with the length of the shortest route between them. If no
route exists, answer `-1`.

**Input.** First line `n`, `m`, `q`. Then `m` lines `a b c` — a road
between `a` and `b` of length `c`. Then `q` lines, each two cities.

**Output.** For each query, the shortest route length, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `m` | `1 ≤ m ≤ n²` |
| `q` | `1 ≤ q ≤ 10⁵` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 3 5
1 2 5
1 3 9
2 3 3
1 2
2 1
1 3
1 4
3 2

Output
5
5
8
-1
3
```

Query `1 → 3` is `8`, not the direct road's `9`, because `1 → 2 → 3`
costs `5 + 3`. City `4` has no road at all, so its query is `-1`.

---

## 2. What is really being asked

**The query count is the whole problem.** One shortest path here is a
five-minute Dijkstra. But `q = 10⁵` queries against only `n = 500`
cities means sources repeat constantly — at most `250 000` distinct
(source, target) pairs exist while you are asked `100 000` questions.

**So precompute the whole answer table and make each query an array
read.** That reframes the task as all-pairs shortest paths; at
`n = 500` the table is `250 000` longs — two megabytes.

**Dense graph, small `n`, all pairs — that triple names
Floyd-Warshall.** `m` can be `n²`, so `n³` fits the budget and `n`
Dijkstras do not. The choice is arithmetic, not laziness.

---

## 3. Brute force

**The honest first idea: one Dijkstra per query.** Weights are
positive and it is obviously correct. Say it out loud, then price it:
time `O(q · m log n)`, space `O(n + m)`.

```
q · m · log₂n = 10⁵ × 2.5·10⁵ × 9 ≈ 2.3 × 10¹¹
Java ≈ 10⁸ simple ops/s  ⇒  ~2300 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** a hundred thousand Dijkstras on a quarter-million-edge
graph is about forty minutes of work.

- `m` — edges, up to `n² = 2.5·10⁵`
- `log₂n ≈ 9` — the binary-heap factor at `n = 500`

**The obvious repair is to cache Dijkstra per source** — only `500`
sources exist. Real improvement, still not enough:

```
n · m · log₂n = 500 × 2.5·10⁵ × 9 ≈ 1.1 × 10⁹  ⇒  ~11 s  ⇒  TLE
n³            = 1.25 × 10⁸                     ⇒  ~0.4 s  ⇒  AC
```

**Read it as:** on a dense graph, `n` Dijkstras do *more* work than
Floyd-Warshall, because the heap's `log n` multiplies an `m` that is
already `n²` instead of vanishing into a flat array walk.

---

## 4. Optimal approach

Floyd-Warshall asks one question `n` times: *if I may route through
city `k`, does any pair get cheaper?*

```
                    k
                  ╱   ╲
         d[i][k] ╱     ╲ d[k][j]
                ╱       ╲
               i ─────── j
                 d[i][j]

  round k:  d[i][j] ← min( d[i][j] , d[i][k] + d[k][j] )
```

**Read it as:** in round `k` every pair `(i, j)` is offered exactly one
new option — detour through `k` — and keeps it only if it is cheaper.

- `d[i][j]` — best known cost from `i` to `j` so far
- `k` — the city unlocked as an allowed intermediate this round

**Steps.**

1. Fill `d` with `INF`, set `d[i][i] = 0`.
2. For each road `(a, b, c)`, `d[a][b] = d[b][a] = min(old, c)` — the
   `min` matters because the input may repeat a pair.
3. For `k = 1 … n`, for every `i`, for every `j`, relax as above.
4. Answer `(a, b)` as `d[a][b]`, or `-1` when it is `INF`.

**Invariant.** After round `k`, `d[i][j]` is the shortest route from
`i` to `j` using only cities `1 … k` as intermediates. After round `n`
every city is allowed, so `d` holds the true distances.

**`k` must be the outermost loop.** With `k` inside, round `k` reads
`d[i][k]` values that have not yet absorbed earlier intermediates and
the invariant breaks — a silent wrong answer, not a crash.

**Two constant-factor moves decide AC vs TLE in Java.** Hoist
`long[] di = d[i]` and `long[] dk = d[k]` out of the inner loop, and
`continue` the whole `i` row when `d[i][k]` is `INF`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), q = io.nextInt();

        long[][] d = new long[n][n];
        for (int i = 0; i < n; i++) {
            Arrays.fill(d[i], INF);
            d[i][i] = 0;              // a city reaches itself free
        }
        for (int e = 0; e < m; e++) {
            int a = io.nextInt() - 1, b = io.nextInt() - 1;
            long c = io.nextInt();    // c ≤ 1e9 fits an int
            if (c < d[a][b]) { d[a][b] = c; d[b][a] = c; }
        }

        for (int k = 0; k < n; k++) {
            long[] dk = d[k];
            for (int i = 0; i < n; i++) {
                long[] di = d[i];
                long ik = di[k];
                if (ik == INF) continue;   // k unreachable from i
                for (int j = 0; j < n; j++) {
                    long cand = ik + dk[j];
                    if (cand < di[j]) di[j] = cand;
                }
            }
        }

        for (int t = 0; t < q; t++) {
            int a = io.nextInt() - 1, b = io.nextInt() - 1;
            long v = d[a][b];
            io.println(v >= INF ? -1L : v);
        }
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
| Dijkstra per query | `O(q·m log n)` | `O(n+m)` | ~2300 s — TLE |
| Dijkstra per source | `O(n·m log n)` | `O(n²)` | ~11 s — TLE |
| Floyd-Warshall | `O(n³ + q)` | `O(n²)` | ~0.4 s — AC |

Memory: `500 × 500` longs = `2·10⁶` bytes, far under 512 MB.

---

## 7. Gotchas

- **`long`, not `int`.** A route can chain `499` edges of `10⁹`, so
  distances reach `~5·10¹¹` — 230× past `int`. Toolkit trap 3.
- **`INF` must not overflow.** `Long.MAX_VALUE` wraps on `INF + INF`.
  Use `Long.MAX_VALUE / 4` *and* keep the `if (ik == INF) continue`
  skip so the dangerous sum is never built.
- **Repeated roads.** The input may give two roads between one pair.
  Take the `min` on read; a blind assignment installs the longer one
  and fails a hidden test while passing the sample.
- **`q = 10⁵` output lines.** One `StringBuilder`, one flush —
  `System.out.println` per query is toolkit trap 2.

---

## 8. Interview angle

- **The probe is "why not Dijkstra?"** Answer with the two numbers,
  not with taste: dense graph plus many queries makes `n³` beat
  `n · m log n`.
- **Follow-up: negative weights.** Floyd-Warshall handles them
  unchanged (Dijkstra does not), and a negative cycle shows up as
  `d[i][i] < 0` after the loops — the bridge to CSES 1197.
- **Follow-up: reconstruct the path.** Keep `next[i][j]`, set it to
  `j` on an edge and to `next[i][k]` on a relaxation, then walk it.
  Transfers to LC 1334 and to transitive closure, where `min/+`
  becomes `OR/AND` on booleans.
