# 24. Graph Paths II

> **CSES 1724** · [Task page](https://cses.fi/problemset/task/1724)
> **Difficulty** ★★★★★ · **Pattern** Min-plus matrix exponentiation
> **LeetCode cousin** Cheapest Flights Within K Stops (LC 787), with `k` a billion
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

A directed **weighted** graph has `n` nodes and `m` edges. Find the
minimum total weight of a walk from node 1 to node `n` that uses
**exactly** `k` edges. If no such walk exists, print `-1`.

**Input.** Line 1: `n`, `m`, `k`. Then `m` lines, each `a b c` — a
directed edge `a → b` of weight `c`.

**Output.** One integer: the minimum path length, or `-1`.

| Quantity | Range |
|---|---|
| `n` (nodes) | `1 ≤ n ≤ 100` |
| `m` (edges) | `1 ≤ m ≤ n(n−1)` |
| `k` (edges used) | `1 ≤ k ≤ 10⁹` |
| edge weight `c` | `1 ≤ c ≤ 10⁹` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
3 4 8
1 2 5
2 3 4
3 1 1
3 2 2

Output:
27
```

The cheapest 8-edge walk is `1→2`, then the 2-cycle `2→3→2` three
times, then `2→3`: `5 + 3·(4+2) + 4 = 27`.

## 2. What is really being asked

**This is Graph Paths I (CSES 1723) with two operators swapped.** There
the adjacency matrix counted walks and the answer was `(Aᵏ)[1][n]` under
ordinary `(+, ·)`. Here the same exponentiation runs in the **(min, +)
tropical semiring**: `min` takes the role of `+`, and `+` takes the role
of `·`.

**Why that is legal.** Matrix exponentiation needs one thing: that the
inner operator distributes over the outer one, which is what makes the
product associative. Compare the entry formulas:

```
counting   (A·B)[i][j] = Σ_t  A[i][t] ·  B[t][j]
shortest   (A⊗B)[i][j] = min_t ( A[i][t] + B[t][j] )
```

**Read it as:** both formulas split a two-hop walk at its middle node
`t`; one sums the counts, the other keeps the cheapest. The splitting
logic — what makes `W^(x+y) = W^x ⊗ W^y` true — is identical.

- `⊗` — the min-plus product, the tropical stand-in for matrix multiply
- `min_t` — over every possible midpoint node `t`
- `(min, +)` is a semiring because `c + min(x, y) = min(c+x, c+y)`

**`n ≤ 100` with `k ≤ 10⁹` is the tell.** Small `n` makes an `n³`
product affordable; a billion steps kills any per-step loop. Bellman-Ford
does not rescue you either: its usual `n−1`-pass bound does not apply
when you are forced to spend `k` edges even if a shorter walk exists.

## 3. Brute force

**The honest first idea.** Layered DP. Let `d[t][v]` be the cheapest
walk of exactly `t` edges from node 1 to `v`; start `d[0][1] = 0`, the
rest `∞`, then push forward:

```
d[t+1][v] = min over edges (u → v) of  d[t][u] + w(u, v)
```

**Read it as:** to stand on `v` after `t+1` edges you stood on some
in-neighbour `u` after `t` edges and paid one more edge.

**Cost.** Time `O(k · m)`, space `O(n)` with two rolling layers.

```
k · m = 10⁹ × 9900 ≈ 10¹³ relaxations
Java does ~10⁸ simple ops/s  ⇒  ~10⁵ s ≈ 28 hours  ⇒  TLE
```

The recurrence is right. It fails only because it walks `k` one step at
a time, and `k` is exactly the dimension that folds logarithmically.

## 4. Optimal approach

**Step 1 — build `W`.** `W[u][v]` is the cheapest single edge `u → v`,
or `∞` when there is none. Parallel edges collapse with `min`.

```
     to:  1    2    3
        ┌                ┐
from 1  │ ∞    5    ∞    │   edges: 1→2 (5), 2→3 (4),
     2  │ ∞    ∞    4    │          3→1 (1), 3→2 (2)
     3  │ 1    2    ∞    │
        └                ┘
```

**Step 2 — the min-plus square, by hand.** `W⊗W` holds the cheapest
walk of exactly **two** edges.

```
(W⊗W)[1][3] over midpoints t:  t=1: ∞+1   t=2: 5+4=9
                               t=3: ∞+∞         ⇒ 9

W²      ┌              ┐      W⁴      ┌              ┐
  =     │ ∞   ∞   9    │        =     │ ∞   15  15   │
        │ 5   6   ∞    │              │ 11  12  14   │
        │ ∞   6   6    │              │ 11  12  12   │
        └              ┘              └              ┘

W⁸ = W⁴ ⊗ W⁴ ⇒ W⁸[1][3] = min(∞+11, 15+14, 15+12) = 27   ✓
```

Check `27` against the path: `5 + 6 + 6 + 6 + 4`. Row 2 of `W²` says
"two edges from node 2 returns to node 2 for 6" — the cheap 2-cycle the
optimum rides three times.

**Step 3 — the identity element.** Binary exponentiation needs an `I`
with `I ⊗ M = M`. Translate the usual identity entry by entry: `1` is
the multiplicative unit, which here is `0`; `0` is the additive unit,
which here is `∞`.

```
counting I:  diag = 1,  off-diag = 0
tropical I:  diag = 0,  off-diag = ∞
```

**Read it as:** staying put costs nothing, and there is no zero-edge
walk between two different nodes.

**Step 4 — square your way up.** Same shape as `power` in
00-Java-Toolkit.md §6: square the matrix, consume one bit of `k`, fold
into the result when that bit is set.

```
cost = 2 · n³ · log₂ k
     = 2 · 100³ · 30 = 6 × 10⁷ add-and-compare
Java does ~10⁸ array ops/s  ⇒  comfortably inside 1.00 s
```

**Step 5 — the `∞` sentinel, chosen arithmetically.** A real answer can
reach `k · c = 10¹⁸`, and `mul` adds two entries either of which may be
`∞`. So `∞` must satisfy two inequalities:

```
∞ > 10¹⁸                    (never mistaken for a real cost)
∞ + ∞ < 9.22 × 10¹⁸         (never overflows a signed long)
```

`Long.MAX_VALUE / 4 ≈ 2.3 × 10¹⁸` satisfies both. `Long.MAX_VALUE`
itself fails the second line instantly.

**Invariant.** After consuming the low `b` bits of `k`,
`res = W^(k mod 2^b)` and the squared matrix is `W^(2^b)`, both under
`⊗`. The loop never holds a power it does not still need.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    // INF > 10^18 (max real cost) and 2*INF < Long.MAX_VALUE
    static final long INF = Long.MAX_VALUE / 4;
    static int n;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        long k = io.nextLong();

        long[][] w = new long[n][n];
        for (long[] row : w) Arrays.fill(row, INF);
        for (int i = 0; i < m; i++) {
            int u = io.nextInt() - 1;
            int v = io.nextInt() - 1;
            long c = io.nextLong();
            if (c < w[u][v]) w[u][v] = c;   // keep cheapest edge
        }

        long[][] res = identity();
        while (k > 0) {
            if ((k & 1) == 1) res = mul(res, w);
            w = mul(w, w);
            k >>= 1;
        }

        long ans = res[0][n - 1];
        io.println(ans >= INF ? -1L : ans);
        io.flush();
    }

    // tropical identity: 0 on the diagonal, INF elsewhere
    static long[][] identity() {
        long[][] e = new long[n][n];
        for (int i = 0; i < n; i++) {
            Arrays.fill(e[i], INF);
            e[i][i] = 0;
        }
        return e;
    }

    // (min,+) product: c[i][j] = min_t ( x[i][t] + y[t][j] )
    static long[][] mul(long[][] x, long[][] y) {
        long[][] c = new long[n][n];
        for (long[] row : c) Arrays.fill(row, INF);
        for (int i = 0; i < n; i++) {
            long[] ci = c[i];
            long[] xi = x[i];
            for (int t = 0; t < n; t++) {
                long v = xi[t];
                if (v >= INF) continue;     // no t-hop from i yet
                long[] yt = y[t];
                for (int j = 0; j < n; j++) {
                    long s = v + yt[j];
                    if (s < ci[j]) ci[j] = s;
                }
            }
        }
        return c;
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

        int nextInt() throws IOException { return (int) nextLong(); }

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

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max k |
|---|---|---|---|
| Enumerate walks | exponential | `O(k)` | hopeless |
| Layered DP | `O(k · n²)` | `O(n)` | `10¹³` ops — TLE |
| Min-plus power | `O(n³ log k)` | `O(n²)` | 4·10⁷ ops, ~100 ms |

## 7. Gotchas

- **`Long.MAX_VALUE` as `∞` overflows.** `∞ + ∞` wraps to a large
  negative, which then looks like the cheapest path in the world and
  poisons every later product. Use `Long.MAX_VALUE / 4`, and skip the
  row entirely when `x[i][t] >= INF`.
- **`-1` means "no walk of exactly `k` edges"**, not "node `n` is
  unreachable". A graph where `n` is reachable in 3 edges but has no
  4-edge walk still prints `-1` for `k = 4`. Test `>= INF`, not
  `== INF` — that is the claim you actually mean.
- **Parallel edges need `min`, not assignment.** `m ≤ n(n−1)` permits
  repeats; `w[u][v] = c` silently keeps the last one read.
- **The answer needs `long`.** `k · c` reaches `10¹⁸`; an `int`
  accumulator wraps roughly `10⁹` times over.
- **`mul` must allocate a fresh output.** Writing into `x` while still
  reading it corrupts everything after row 0 — a bug that only appears
  at `k ≥ 4`, past any test you hand-run.

## 8. Interview angle

- The probe is **"why is this still associative?"** Answer: `(min, +)`
  is a semiring — `+` distributes over `min` — and the associativity
  proof for matrix products only ever used distributivity. Saying that
  unprompted marks you as someone who saw the algebra, not the trick.
- The natural follow-up is **"same code, different question"**: swap in
  `(max, +)` for longest exactly-`k` walks, `(or, and)` for reachability,
  `(+, ·)` for counting (CSES 1723). One `mul` body, four problems.
- A sharper follow-up is **"now at most `k` edges"** — add a zero-weight
  self-loop at every node and the same power answers it; being able to
  say *why* the self-loop works is the real test.
- Transfers to LC 787 (Cheapest Flights Within K Stops), the same DP
  with `k ≤ 100` so the layered version survives. Floyd-Warshall is this
  semiring too: it is `W^(n−1)` computed in place.
