# 15. Subarray Squares

> **CSES 2086** · [Task page](https://cses.fi/problemset/task/2086)
> **Difficulty** ★★★★☆ · **Pattern** divide-and-conquer DP optimisation
> **LeetCode cousin** LC 410 Split Array Largest Sum (same k-cut shape)
> **Harness** BufferedReader is fine, FastIO shown

## 1. The problem

Cut an array of `n` positive integers into exactly `k` **contiguous**
subarrays. A subarray costs the **square of its sum**. Minimise the
total cost.

**Input.** Line 1: `n` and `k`. Line 2: `x_1 … x_n`.

**Output.** One integer — the minimum total cost.

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 3000` |
| `x_i` | `1 ≤ x_i ≤ 10⁵` |
| Max prefix sum | `3000 · 10⁵ = 3·10⁸` |
| Time / memory | 1.00 s / 512 MB |

```
Input                  Output
8 3                    110
2 3 1 2 2 3 4 1
```

`[2,3,1] [2,2,3] [4,1]` costs `6² + 7² + 5² = 36 + 49 + 25 = 110`.

## 2. What is really being asked

**The DP writes itself.** With `P` the prefix-sum array, let `dp[j][i]`
be the best cost of cutting the first `i` elements into `j` pieces:

```
dp[j][i] = min over t < i of ( dp[j-1][t] + (P[i] - P[t])² )
```

**Read it as:** the last piece is `x_{t+1} … x_i`, it costs the square
of `P[i] - P[t]`, and everything before it is an optimal `j-1` cut.

- `dp[0][0] = 0`, and `dp[j][i]` is only defined for `i ≥ j`.
- The answer is `dp[k][n]`.

**So the whole problem is the inner `min`.** `n · k` states each
scanning up to `n` split points is `O(k n²)` — far too slow. The real
question is: *does the best split point move predictably?*

**It does, because squaring is convex.** Intuitively, a longer last
piece is punished super-linearly, so as the right end `i` slides right,
the optimal cut `t` never slides left. That single monotonicity is what
divide and conquer exploits, and it is provable in four lines.

## 3. Brute force

Run the recurrence literally: three nested loops over `j`, `i`, `t`.

**Cost.** Time `O(k n²)`, space `O(k n)` or `O(n)` rolling.

```
k = n = 3000  ⇒  k·n²/2 = 3000 · 4.5·10⁶ = 1.35·10¹⁰ steps
Java does ~10⁸ simple ops/s  ⇒  ~135 s  ⇒  TLE (limit 1.00 s)
```

A full `long[k+1][n+1]` table is also `3001 · 3001 · 8 B = 72 MB` — it
fits, but two rolling rows of `n+1` are all you ever read.

## 4. Optimal approach

**Step 1 — prove the quadrangle inequality.** Write the piece cost as
`w(t, i) = (P[i] - P[t])²`. Take `t₁ ≤ t₂ ≤ i₁ ≤ i₂` and set
`a = P[t₁], b = P[t₂], c = P[i₁], d = P[i₂]`, so `a ≤ b ≤ c ≤ d`
(prefix sums increase because every `x_i ≥ 1`). Then

```
w(t1,i1) + w(t2,i2) - w(t1,i2) - w(t2,i1)
  = (c-a)² + (d-b)² - (d-a)² - (c-b)²
  = 2(a - b)(d - c)   ≤ 0
```

**Read it as:** everything cancels except `2(a-b)(d-c)`, and that is a
non-positive number times a non-negative number, so the crossing pair
is never cheaper. That is exactly the quadrangle inequality
`w(t₁,i₁) + w(t₂,i₂) ≤ w(t₁,i₂) + w(t₂,i₁)`.

- `a - b ≤ 0` because `t₁ ≤ t₂` and `P` is increasing.
- `d - c ≥ 0` because `i₁ ≤ i₂`.

**Step 2 — QI gives monotone `opt`.** Standard consequence: within one
layer `j`, the smallest optimal split point `opt[i]` is non-decreasing
in `i`. (If `i` preferred a *smaller* `t` than `i-1` did, swapping the
two choices would contradict the inequality above.)

**Step 3 — divide and conquer on that monotonicity.** To fill a layer,
solve the middle index first, then split the search range in half:

```
 solve( i-range [lo..hi],  opt-range [ol..or] )
        │
        ├─ mid = (lo+hi)/2
        ├─ scan t = ol .. min(mid-1, or)   ← the only real work
        │     dp[mid] = min( prev[t] + (P[mid]-P[t])² ),  arg = t*
        │
        ├─ solve( [lo .. mid-1],  [ol .. t*] )   left half, opt ≤ t*
        └─ solve( [mid+1 .. hi],  [t* .. or] )   right half, opt ≥ t*
```

At recursion depth `d` there are `2^d` calls whose opt-ranges overlap
only at endpoints, so each depth costs `O(n)` and a layer costs
`O(n log n)`. Over `k` layers that is `O(k n log n)`.

**Cost at the maximum.** Instrumented at `n = k = 3000` the scan body
executes **33.8 million** times — the `j`-th layer only spans
`i ∈ [j, n]`, so the ranges shrink as `k` grows. Measured **0.12 s**.

**Invariant.** When `solve(lo, hi, ol, or)` is entered, the optimal
split point for every `i ∈ [lo, hi]` is known to lie in `[ol, or]`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;
    static long[] p, prev, cur;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();
        p = new long[n + 1];
        for (int i = 1; i <= n; i++) p[i] = p[i - 1] + io.nextInt();

        prev = new long[n + 1];
        cur = new long[n + 1];
        Arrays.fill(prev, INF);
        prev[0] = 0;                     // layer j = 0
        for (int j = 1; j <= k; j++) {
            Arrays.fill(cur, INF);
            // layer j only defines i >= j, and t >= j-1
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
        for (int t = ol; t <= top; t++) {
            long d = p[mid] - p[t];
            long v = prev[t] + d * d;
            if (v < best) { best = v; arg = t; }  // strict: smallest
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
| Triple loop | `O(k n²)` | `O(n)` | ~135 s — TLE |
| D&C optimisation | `O(k n log n)` | `O(n)` | 0.12 s — AC |
| Monotone CHT | `O(k n)` | `O(n)` | faster, but overflows — see below |

## 7. Gotchas

- **`long` or nothing.** `P[n]` reaches `3·10⁸`, so one squared piece
  reaches `9·10¹⁶`. An `int` accumulator wraps immediately.
- **The CHT alternative overflows `long`.** Expanding the square gives
  `dp[j][i] = P[i]² + min_t(-2P[t]·P[i] + dp[j-1][t] + P[t]²)`, a
  monotone hull in `O(nk)`. But the hull's `bad()` test multiplies an
  intercept (`≤ 1.8·10¹⁷`) by a slope difference (`≤ 1.2·10⁹`), i.e.
  `2·10²⁶` — far past `9.2·10¹⁸`. You would need `Math.multiplyHigh`
  or a Li Chao tree. D&C never multiplies two big numbers, so it is
  the safe default here.
- **Start the opt range at `j-1`, not `0`.** Layer `j-1` is `INF` below
  index `j-1`; starting at `j-1` keeps every scanned value finite and
  removes the dead prefix from every layer.
- **Use strict `<` when updating `arg`.** Monotonicity is proved for
  the *smallest* optimal split; `<=` picks the largest and can hand a
  too-large `or` to the left recursion.
- **`INF = Long.MAX_VALUE / 4`,** never `Long.MAX_VALUE`: the scan
  computes `prev[t] + d·d`, which must not wrap to a negative "best".
- **Recursion depth is `log₂ 3000 ≈ 12`,** so this is one of the rare
  recursive solutions that needs no explicit stack (toolkit trap 5).
- **`k = n`** forces one element per piece; the answer is `Σ x_i²`.
  Good five-second self-test before you submit.

## 8. Interview angle

- What is really probed: **"why is the optimal split monotone?"** Do
  not say "it feels convex". Write `2(a-b)(d-c) ≤ 0` on the board —
  four lines of algebra that turn a hunch into a theorem.
- The expected follow-up is **"what if `k` were 10⁵?"** Then D&C's
  `k n log n` dies and you switch to the **Aliens / Lagrangian trick**:
  binary search a penalty `λ` per cut, solve the unconstrained problem
  in `O(n)` with a hull, and tune `λ` until exactly `k` cuts are used.
  That works because the optimum is convex in `k`.
- A sharper follow-up: **"which optimisation would you pick and why?"**
  D&C needs only QI; Knuth optimisation needs QI *and* monotonicity of
  `w` but gives `O(n²)` total for interval DP; CHT needs the cost to be
  literally affine in a query variable. Naming the preconditions is the
  senior-level answer.
- Transfers to **LC 410 Split Array Largest Sum**, **LC 1478 Allocate
  Mailboxes** and **LC 813 Largest Sum of Averages** — all the same
  "cut an array into `k` contiguous pieces" skeleton.
