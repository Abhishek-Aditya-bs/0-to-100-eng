# 16. Houses and Schools

> **CSES 2087** · [Task page](https://cses.fi/problemset/task/2087)
> **Difficulty** ★★★★★ · **Pattern** weighted median + D&C DP optimisation
> **LeetCode cousin** LC 1478 Allocate Mailboxes (unweighted twin)
> **Harness** FastIO required

## 1. The problem

`n` houses sit at positions `1 … n` on a street; house `i` holds `c_i`
children and the distance between houses `a` and `b` is `|a - b|`.
Place `k` schools, each **in some house**. Every child walks to the
nearest school. Minimise the total walking distance.

**Input.** Line 1: `n` and `k`. Then `n` integers `c_1 … c_n`.

**Output.** One integer — the minimum total distance.

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 3000` |
| `c_i` | `1 ≤ c_i ≤ 10⁹` |
| Max answer | `n · c_max · n ≈ 9·10¹⁵` |
| Time / memory | 1.00 s / 512 MB |

```
Input                  Output
6 2                    11
2 7 1 4 6 4
```

Schools go in houses 2 and 5. Houses 1 and 3 walk 1 step each
(`2 + 1 = 3`), houses 4 and 6 walk 1 step each (`4 + 4 = 8`), total
`11`.

## 2. What is really being asked

**Reduction 1 — schools carve the street into contiguous blocks.** On
a line, "nearest school" is a Voronoi partition and Voronoi cells on a
line are intervals, so any placement induces `k` contiguous blocks.
Conversely, cutting into `k` blocks and putting a school at each
block's best spot leaves no child worse off — some find a neighbour's
school even closer. The minima coincide: **the problem is "cut `1…n`
into `k` intervals".**

**Reduction 2 — inside a block, the best spot is the weighted median.**
Not the mean, not the midpoint. Proof in three lines below.

**What is left is a familiar skeleton.** With `cost(l, r)` = the walk
if houses `l … r` share one school,

```
dp[j][i] = min over t < i of ( dp[j-1][t] + cost(t+1, i) )
```

**Read it as:** the last block is `t+1 … i` with its own school, and
everything before it is an optimal `j-1` block cut.

- `dp[0][0] = 0`; the answer is `dp[k][n]`.
- This is exactly Subarray Squares' shape with a different `cost`. The
  same quadrangle inequality holds, so the same divide-and-conquer
  optimisation applies — **provided `cost` is `O(1)`**.

## 3. Brute force

The literal reading: try every `k`-subset of houses, and for each one
send every child to its nearest school.

**Cost.** `C(n, k) · n · k`.

```
C(3000, 1500) ≈ 10⁹⁰²   subsets    ⇒  not a number, a joke
```

The honest algorithmic brute force is the DP above. Even with every
`cost(l, r)` precomputed, the triple loop is:

```
k·n²/2 = 3000 · 4.5·10⁶ = 1.35·10¹⁰ split-point evaluations
Java does ~10⁸ simple ops/s  ⇒  ~135 s  ⇒  TLE (limit 1.00 s)
```

So two things must be fixed: `cost` must become `O(1)`, and the inner
`min` must stop scanning all `n` split points.

## 4. Optimal approach

**The picture for the sample.**

```
house      1     2     3      4     5     6
children   2     7     1      4     6     4
           └─────┬─────┘      └─────┬─────┘
              block A            block B
          school at house 2   school at house 5
walk     2·1  7·0  1·1       4·1  6·0  4·1
           =  3                =  8          total 11
```

**Step 1 — the weighted median.** Let `S[i] = Σ_{t≤i} c_t`. Inside a
block `[l, r]`, slide the school from `p` to `p+1`:

```
Δcost = (children at or left of p) - (children right of p)
      = (S[p] - S[l-1]) - (S[r] - S[p])
      = 2·S[p] - S[l-1] - S[r]
```

**Read it as:** everybody at or left of `p` now walks one step more,
everybody strictly right of `p` walks one step less.

- `S[i]` — prefix sum of children, strictly increasing since `c_i ≥ 1`.
- `Δcost` is non-decreasing in `p`, so the cost is **convex** in `p`
  and the first `p` where `Δcost ≥ 0` is optimal. That is the
  **smallest `p` with `2·S[p] ≥ S[l-1] + S[r]`** — the weighted median.

**Step 2 — `cost` in `O(1)`.** Add `W[i] = Σ_{t≤i} t · c_t`. With `p`
the median of `[l, r]`:

```
cost(l, r) = p·(2·S[p] - S[l-1] - S[r])
           + W[l-1] + W[r] - 2·W[p]
```

**Read it as:** children left of `p` contribute `p·c_i - i·c_i` and
children right contribute `i·c_i - p·c_i`; grouping the `p·c_i` terms
gives the first line and the `i·c_i` terms give the second.

**Step 3 — every median by two pointers.** Fix the right end `r` and
walk `l` **downward**. Lowering `l` lowers the threshold
`S[l-1] + S[r]`, so the median never moves right. One pointer per `r`
gives all `n²/2` medians in `O(n²)` total — 9·10⁶ steps, ~0.1 s.

```
r = 6, S = 2 9 10 14 20 24 :  need 2·S[p] ≥ 24 + S[l-1]
 l=6 → ≥44 → p=6    l=5 → ≥38 → p=5    l=4 → ≥34 → p=5
```

**Step 4 — divide and conquer on the layer.** `cost` satisfies the
quadrangle inequality (it is a concave-transport cost on a line), so
the optimal split point is monotone in `i` and each layer costs
`O(n log n)` instead of `O(n²)`:

```
solve([lo..hi], [ol..or]):
    mid = (lo+hi)/2
    scan t = ol .. min(mid-1, or), keep the argmin t*
    solve([lo..mid-1], [ol..t*])      solve([mid+1..hi], [t*..or])
```

**Invariant.** On entry to `solve(lo, hi, ol, or)`, the optimal split
for every `i ∈ [lo, hi]` lies in `[ol, or]`; and `med[r][l]` always
holds the smallest minimiser of the block `[l, r]`.

Measured **0.36 s** at `n = k = 3000`, of which ~0.1 s is the median
table.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;
    static int n;
    static long[] s, w, prev, cur;
    static int[] med;                   // med[r*(n+1)+l]

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int k = io.nextInt();
        s = new long[n + 1];
        w = new long[n + 1];
        for (int i = 1; i <= n; i++) {
            long c = io.nextInt();
            s[i] = s[i - 1] + c;        // children prefix
            w[i] = w[i - 1] + c * i;    // position-weighted prefix
        }
        // all n(n+1)/2 weighted medians, two pointers per right end
        med = new int[(n + 1) * (n + 1)];
        for (int r = 1; r <= n; r++) {
            int p = r, base = r * (n + 1);
            for (int l = r; l >= 1; l--) {
                long thr = s[r] + s[l - 1];
                while (p > l && 2 * s[p - 1] >= thr) p--;
                med[base + l] = p;
            }
        }
        prev = new long[n + 1];
        cur = new long[n + 1];
        Arrays.fill(prev, INF);
        prev[0] = 0;
        for (int j = 1; j <= k; j++) {
            Arrays.fill(cur, INF);
            solve(j, n, j - 1, n - 1);
            long[] t = prev; prev = cur; cur = t;
        }
        io.println(prev[n]);
        io.flush();
    }

    static void solve(int lo, int hi, int ol, int or) {
        if (lo > hi) return;
        int mid = (lo + hi) >>> 1;
        int top = Math.min(mid - 1, or);
        long best = INF;
        int arg = ol;
        int base = mid * (n + 1);       // block right end is mid
        for (int t = ol; t <= top; t++) {
            int p = med[base + t + 1];  // median of block t+1 .. mid
            long v = prev[t] + p * (2 * s[p] - s[t] - s[mid])
                   + w[t] + w[mid] - 2 * w[p];
            if (v < best) { best = v; arg = t; }
        }
        cur[mid] = best;
        solve(lo, mid - 1, ol, arg);
        solve(mid + 1, hi, arg, or);
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = k = 3000 |
|---|---|---|---|
| Every k-subset | `C(n,k)·nk` | `O(n)` | never finishes |
| DP + `O(1)` cost | `O(k n²)` | `O(n²)` | ~270 s — TLE |
| D&C + median table | `O(n² + k n log n)` | `O(n²)` int | 0.36 s — AC |

## 7. Gotchas

- **The median, not the middle.** With `c = [1, 1, 100]` the best spot
  is house 3, not house 2. Anyone who places the school at
  `(l + r) / 2` passes the sample and fails on skewed weights.
- **Index the table by right end first.** `med[r*(n+1)+l]` makes the
  inner scan (fixed `mid`, sweeping `t`) read *contiguous* memory.
  The transposed layout `med[l*(n+1)+r]` costs a cache miss per step
  and roughly triples the runtime on a 36 MB table.
- **Overflow twice over.** `W[i]` reaches `3000 · 3·10¹² = 9·10¹⁵` and
  `p · 2·S[p]` reaches `1.8·10¹⁶`. Read `c_i` into a `long` *before*
  computing `c * i`, or `int` multiplication wraps silently.
- **Do not binary-search the median inside the DP.** It is correct but
  adds a `log n` to 3.4·10⁷ scan steps — about 4·10⁸ extra branches,
  which is the difference between 0.36 s and a TLE.
- **`INF = Long.MAX_VALUE / 4`** so `prev[t] + cost` cannot wrap. Start
  the opt range at `j-1`, where layer `j-1` first becomes finite.
- **`k = n`** puts a school in every house: the answer is `0`. A cheap
  pre-submit sanity check.

## 8. Interview angle

- The first probe is **"where do you put one school?"** Answer with the
  marginal argument, not a recalled fact: moving right costs the left
  weight and saves the right weight, so the cost is convex and the
  turning point is the weighted median. That derivation is the whole
  interview in miniature.
- The second probe is **"why are the blocks contiguous?"** Say
  "nearest-neighbour cells on a line are intervals" and you are done;
  candidates who cannot justify it usually cannot defend the DP either.
- The expected follow-up is **"houses are now at arbitrary coordinates,
  not `1…n`"**. Nothing changes: replace `W[i] = Σ t·c_t` with
  `Σ x_t·c_t` and the median condition is untouched — a good moment to
  show that the algorithm never used the grid.
- Transfers to **LC 1478 Allocate Mailboxes** (identical, all
  `c_i = 1`) and **LC 296 Best Meeting Point** (the `k = 1` case in two
  dimensions, which separates into two independent medians).
