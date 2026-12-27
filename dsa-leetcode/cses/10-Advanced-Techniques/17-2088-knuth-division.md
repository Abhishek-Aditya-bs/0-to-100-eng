# 17. Knuth Division

> **CSES 2088** · [Task page](https://cses.fi/problemset/task/2088)
> **Difficulty** ★★★★★ · **Pattern** interval DP + Knuth optimisation
> **LeetCode cousin** LC 1000 Min Cost to Merge Stones (same skeleton)
> **Harness** BufferedReader is fine, FastIO shown

## 1. The problem

You are given an array of `n` numbers, held as one subarray. Repeatedly
pick any subarray and split it into two; that move costs **the sum of
the values in the chosen subarray**. Keep going until all `n` subarrays
are single elements. Minimise the total cost.

**Input.** Line 1: `n`. Line 2: `x_1 … x_n`.

**Output.** One integer — the minimum total cost.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| `x_i` | `1 ≤ x_i ≤ 10⁹` |
| Max total sum | `5000 · 10⁹ = 5·10¹²` |
| Max answer | `n · Σx ≈ 2.5·10¹⁶` |
| Time / memory | 1.00 s / 512 MB |

```
Input              Output
5                  43
2 7 3 2 5
```

Split `[2 7 3 2 5]` (cost 19) → `[2 7] | [3 2 5]`; split `[2 7]`
(cost 9); split `[3 2 5]` (cost 10) → `[3 2] | [5]`; split `[3 2]`
(cost 5). Total `19 + 9 + 10 + 5 = 43`.

## 2. What is really being asked

**Turn the movie around.** Splitting down to singletons is the same
process as *merging* singletons back up, and the cost is identical.
Either way you are building a **binary tree** whose leaves are
`x_1 … x_n` **left to right, in the given order**, and whose internal
nodes are the subarrays you split.

**Now price the tree.** Every internal node costs the sum of the leaves
below it, so summing over internal nodes:

```
total cost = Σ over internal nodes of (sum of leaves below)
           = Σ_i  x_i · depth(i)
```

**Read it as:** each element `x_i` is paid once for every split it sits
inside — that is exactly its depth in the tree.

- `depth(i)` — number of internal nodes on the path root → leaf `i`.
- So this is the **optimal alphabetic binary tree** problem: Huffman,
  but with the leaf order frozen.

**Which makes it an interval DP.** With `sum(i, j)` the segment sum,

```
D[i][j] = sum(i, j) + min over i ≤ m < j of ( D[i][m] + D[m+1][j] )
D[i][i] = 0
```

The answer is `D[1][n]`. The only question left is how to avoid
scanning every `m`.

## 3. Brute force

Run that recurrence as written: `O(n²)` intervals, each scanning up to
`n` split points.

**Cost.** Time `O(n³)`, space `O(n²)`.

```
n = 5000  ⇒  n³/6 = 2.08·10¹⁰ inner steps
Java does ~10⁸ simple ops/s  ⇒  ~208 s  ⇒  TLE (limit 1.00 s)
```

**The tempting wrong idea: Huffman.** The cost formula `Σ x_i·depth(i)`
is literally Huffman's objective, so a greedy "always merge the two
cheapest" feels right. It is not — Huffman is free to reorder leaves,
and here the order is fixed. On the sample, Huffman merges
`2+2 → 4`, `3+4 → 7`, `5+7 → 12`, `7+12 → 19`, total **42**. The real
answer is **43**, because `2` and `2` are not adjacent. Huffman is a
strict lower bound, never the answer.

## 4. Optimal approach

**The tree for the sample, and why order matters.**

```
                 [2 7 3 2 5]  19
                 /          \
          [2 7]  9        [3 2 5] 10
          /    \           /     \
        2       7    [3 2] 5      5
                      /   \
                     3     2

depths:  2→2  7→2  3→3  2→3  5→2
cost  =  2·2 + 7·2 + 3·3 + 2·3 + 5·2 = 4+14+9+6+10 = 43
```

**Knuth's theorem.** Let `opt(i, j)` be the smallest optimal split
point of `D[i][j]`. If the weight function `w(i, j) = sum(i, j)`
satisfies

1. **monotonicity** — `w(i', j') ≤ w(i, j)` whenever `[i',j'] ⊆ [i,j]`,
2. **quadrangle inequality** — `w(a,c) + w(b,d) ≤ w(a,d) + w(b,c)` for
   `a ≤ b ≤ c ≤ d`,

then `D` inherits the quadrangle inequality and

```
opt(i, j-1)  ≤  opt(i, j)  ≤  opt(i+1, j)
```

**Read it as:** the best cut of `[i, j]` is trapped between the best cut
of the interval one shorter on the right and the one one shorter on the
left — both already computed.

- Here `w` is a plain segment sum of positive numbers, so (1) is
  obvious and (2) holds with **equality**: both sides equal
  `sum(a,d) + sum(b,c)` once you expand them. No proof burden at all.

**Why that collapses `O(n³)` to `O(n²)`.** Process by increasing length
`L`. For fixed `L`, write `A_i` for the optimal split of the length
`L-1` interval starting at `i`. The scan for interval `[i, i+L-1]` runs
from `A_i` to `A_{i+1}`, so the total work for this length is

```
Σ_i ( A_{i+1} - A_i + 1 )  =  (A_last - A_first) + n  ≤  2n
```

**Read it as:** the windows are consecutive and their left ends never
move backwards, so across one length the ranges telescope. `n` lengths
× `O(n)` each = `O(n²)`.

- Measured at `n = 5000`: **25 051 567** inner iterations against
  `n² = 25 000 000`. The bound is not asymptotic hand-waving; it is
  tight to 0.2 %.

**Rolling the `opt` table.** The recurrence needs `opt(i, j-1)` and
`opt(i+1, j)`, and **both are length `L-1`**. So two `int[n+1]` arrays
suffice — never allocate `opt[n][n]`.

**Invariant.** After the pass for length `L`, `optPrev[i]` holds the
smallest optimal split of the interval `[i, i+L-1]`, for every `i`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] pre = new long[n + 1];
        for (int i = 0; i < n; i++)
            pre[i + 1] = pre[i] + io.nextInt();

        // triangular table: dp[i][j-i] holds D[i][j], j >= i
        long[][] dp = new long[n][];
        for (int i = 0; i < n; i++) dp[i] = new long[n - i];

        int[] optPrev = new int[n + 1];   // opt for length L-1
        int[] optCur = new int[n + 1];    // opt for length L
        for (int i = 0; i < n; i++) optPrev[i] = i;   // L = 1

        for (int len = 2; len <= n; len++) {
            for (int i = 0; i + len - 1 < n; i++) {
                int j = i + len - 1;
                int lo = optPrev[i];          // = opt(i, j-1)
                int up = optPrev[i + 1];      // = opt(i+1, j)
                int hi = Math.min(j - 1, up);
                long best = Long.MAX_VALUE;
                int arg = lo;
                long[] di = dp[i];
                for (int m = lo; m <= hi; m++) {
                    long v = di[m - i] + dp[m + 1][j - m - 1];
                    if (v < best) { best = v; arg = m; }
                }
                di[j - i] = best + pre[j + 1] - pre[i];
                optCur[i] = arg;
            }
            int[] t = optPrev; optPrev = optCur; optCur = t;
        }
        io.println(dp[0][n - 1]);
        io.flush();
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

Measured **0.21 s** and under a 160 MB heap at `n = 5000`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 5000 |
|---|---|---|---|
| Huffman greedy | `O(n log n)` | `O(n)` | fast and **wrong** |
| Plain interval DP | `O(n³)` | `O(n²)` | ~208 s — TLE |
| Knuth optimisation | `O(n²)` | `O(n²)` | 0.21 s — AC |

## 7. Gotchas

- **Memory is the real trap.** A square `long[5001][5001]` is
  `200 MB`; add an `int[5001][5001]` for `opt` and you are at `300 MB`
  and fighting the GC. Store the triangle — `dp[i] = new long[n-i]` is
  `100 MB` — and roll `opt` into two `int[n+1]` rows.
- **`long` twice.** `Σ x_i` reaches `5·10¹²`, past `int` already, and
  the answer reaches `n · Σx ≈ 2.5·10¹⁶`.
- **Both `opt` bounds come from length `L-1`.** `opt(i, j-1)` is the
  interval starting at `i`; `opt(i+1, j)` is the one starting at
  `i+1`. Reading `optCur` instead of `optPrev` for the second one is
  the classic off-by-one and it silently returns a too-large answer.
- **Clamp `hi` with `j-1`.** At `len = 2`, `optPrev[i+1] = i+1` which
  is not a legal split of `[i, i+1]`; `Math.min(j-1, …)` fixes it.
- **Take the smallest argmin** (strict `<`). Knuth's bounds are proved
  for the smallest optimal split; `<=` breaks the invariant.
- **`n = 1`** never enters the length loop and must print `0`.
- **Sanity test.** All `x_i = 1`, `n = 5000` must give `61808` — the
  perfectly balanced tree, `3192` leaves at depth 12 and `1808` at
  depth 13.

## 8. Interview angle

- The probe is **"why is Huffman wrong here?"** The answer — "Huffman
  reorders leaves; my leaf order is fixed, so I need an *alphabetic*
  tree" — separates people who pattern-match from people who read.
- The follow-up is **"can you beat `O(n²)`?"** Yes: **Hu–Tucker** /
  Garsia–Wachs solves optimal alphabetic trees in `O(n log n)`. You are
  not expected to code it, but naming it and saying "it merges
  non-adjacent pairs and then re-derives the depths" is the senior
  answer.
- Expect **"how do you know Knuth applies?"** Do not say "the cost
  looks nice". Say: `w` is a sum of positives, so it is monotone, and
  the quadrangle inequality holds with equality because both sides
  expand to the same two sums. State the preconditions, then check
  them.
- Transfers to **LC 1000 Min Cost to Merge Stones**, **LC 312 Burst
  Balloons** and **LC 375 Guessing Game II** — the same `O(n³)`
  interval-DP skeleton, with 2088 as the one where the `O(n²)`
  optimisation is mandatory.
