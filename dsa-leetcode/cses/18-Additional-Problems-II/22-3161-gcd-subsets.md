# 22. GCD Subsets

> **CSES 3161** · [Task page](https://cses.fi/problemset/task/3161)
> **Difficulty** ★★★☆☆ · **Pattern** Divisor sieve + inclusion–exclusion
> **LeetCode cousin** Number of Different Subsequences GCDs (1819)
> **Harness** FastIO required — `2·10⁵` in, `2·10⁵` out

---

## 1. The problem

Given an array of `n` integers, for **every** `k` from `1` to `n` count
the non-empty subsets whose greatest common divisor is exactly `k`.
Print all `n` counts modulo `10⁹ + 7`.

**Input** — line 1: `n`. Line 2: `n` integers `x_1 … x_n`.

**Output** — `n` integers separated by spaces: the count for
`k = 1, 2, …, n`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x_i` | `1 ≤ x_i ≤ n` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |

**Example**

```
Input             Output
5                 22 4 1 3 1
5 4 4 2 3
```

There are `2⁵ − 1 = 31` non-empty subsets. Four have gcd `2` (any
non-empty subset of `{4, 4, 2}` except the three whose gcd is `4`),
three have gcd `4` (`{4}`, `{4}`, `{4,4}` — the copies are distinct by
index), one has gcd `3`, one has gcd `5`, and the other `22` have gcd
`1`.

---

## 2. What is really being asked

**Classify it first: this is inclusion–exclusion on the divisor
lattice, not a DP and not a gcd-computation problem.** You will call
`gcd` exactly zero times in the final solution. That is the tell that
the problem lives in [07 — Mathematics] rather than in the DP folder.

**The pivot that makes it easy.** Counting subsets with gcd *exactly*
`d` is hard; counting subsets whose gcd is a *multiple* of `d` is
trivial. A subset's gcd is a multiple of `d` precisely when every
element it contains is a multiple of `d`. So if `cnt[d]` elements of
the array are divisible by `d`, the number of such subsets is
`2^cnt[d] − 1` — pick any non-empty sub-collection of them.

**Then peel.** "Multiple of `d`" is the sum of "exactly `d`", "exactly
`2d`", "exactly `3d`", … So sweep `d` from `n` down to `1`, and subtract
the already-known exact counts of the proper multiples. Every answer
depends only on strictly larger `d`, so one descending pass finishes it.

**The constraint `x_i ≤ n` is a gift, not decoration.** It caps the
value universe at `n`, so a bucket array `freq[1 … n]` fits and the
divisor sieve costs `n · (1 + 1/2 + 1/3 + …) ≈ n ln n`. With
`x_i ≤ 10⁹` the same idea would need the divisors of each value instead
of a sieve over the range.

---

## 3. Brute force

**The honest first idea.** A DP over gcd values. Keep `dp[g]` = number
of subsets built so far whose gcd is `g`; for each new element `x`,
every old subset either stays or absorbs `x`, changing its gcd to
`gcd(g, x)`.

```java
long[] dp = new long[n + 1];
for (int x : arr) {
    long[] nd = dp.clone();
    nd[x] = (nd[x] + 1) % MOD;                 // the singleton {x}
    for (int g = 1; g <= n; g++)
        if (dp[g] != 0) {
            int ng = gcd(g, x);
            nd[ng] = (nd[ng] + dp[g]) % MOD;
        }
    dp = nd;
}
```

**Cost.** Time `O(n² log n)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ inner steps, each with a gcd call
Java does ~10⁸ simple ops/s  ⇒  hours  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the DP is correct and is the right answer when `n ≤ 3000`
— it dies purely on size, and the fix is not a faster DP but a different
counting argument.

**Subset enumeration is not even worth stating**, but name it anyway so
the interviewer hears you reject it: `2^(2·10⁵)` subsets, a number with
sixty thousand digits.

---

## 4. Optimal approach

Work the sample by hand — this table *is* the algorithm:

```
 x = 5 4 4 2 3            n = 5

  d    :   1     2     3     4     5
  cnt  :   5     3     1     2     1     how many x_i are ÷ by d
  g[d] :  31     7     1     3     1     2^cnt[d] − 1

  peel downward:
   f[5] = g[5]                       = 1
   f[4] = g[4]                       = 3     (8, 12, … > n)
   f[3] = g[3]                       = 1
   f[2] = g[2] − f[4]        = 7 − 3 = 4
   f[1] = g[1] − f[2] − f[3] − f[4] − f[5]
        = 31 − 4 − 1 − 3 − 1         = 22
                                       ▲
                          matches the official output
```

**The two identities.**

```
g[d]  =  2^cnt[d] − 1          non-empty subsets, gcd divisible by d
g[d]  =  f[d] + f[2d] + f[3d] + …
f[d]  =  g[d] − ( f[2d] + f[3d] + … )
```

**Read it as:** a subset made only of multiples of `d` has a gcd that is
some multiple of `d`; sorting those subsets by their exact gcd splits
`g[d]` into the `f` terms, and the last line is that split rearranged.

- `cnt[d]` — how many array elements are divisible by `d`
- `f[d]` — the answer for `k = d`: subsets with gcd exactly `d`
- `g[d]` — the easy quantity: subsets with gcd a multiple of `d`

**The steps.**

1. Bucket the input: `freq[v]++` for each `x_i`. (`x_i ≤ n`, so this
   array exists.)
2. Precompute `pw[i] = 2^i mod 10⁹+7` for `i = 0 … n`.
3. For `d = n, n−1, …, 1`:
   - `cnt[d] = freq[d] + freq[2d] + freq[3d] + …`
   - `f[d] = pw[cnt[d]] − 1 − (f[2d] + f[3d] + …)`, normalised mod.
4. Print `f[1] … f[n]`.

**Why the two inner loops are cheap.** Both step by `d`, so together
they cost

```
Σ_{d=1..n}  2n/d  =  2n · H(n)  ≈  2n ln n
             = 2 · 2·10⁵ · 12.2  ≈  4.9·10⁶
```

**Read it as:** the harmonic series, not `n²` — `H(n)` is the `n`-th
harmonic number `1 + 1/2 + ⋯ + 1/n ≈ ln n`, about `12.2` at
`n = 2·10⁵`.

**Invariant.** When the loop reaches `d`, every `f[m]` for `m > d` is
final, so the subtraction sees only finished values.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] freq = new int[n + 1];
        for (int i = 0; i < n; i++) freq[io.nextInt()]++;

        long[] pw = new long[n + 1];
        pw[0] = 1;
        for (int i = 1; i <= n; i++) pw[i] = pw[i - 1] * 2 % MOD;

        long[] f = new long[n + 2];
        for (int d = n; d >= 1; d--) {
            int cnt = 0;
            for (int m = d; m <= n; m += d) cnt += freq[m];
            // start from "gcd is a multiple of d", then peel
            long v = pw[cnt] - 1;
            for (int m = 2 * d; m <= n; m += d) v -= f[m];
            v %= MOD;                 // |v| < 2^63 before this
            if (v < 0) v += MOD;
            f[d] = v;
        }

        StringBuilder sb = new StringBuilder();
        for (int d = 1; d <= n; d++) {
            if (d > 1) sb.append(' ');
            sb.append(f[d]);
        }
        io.println(sb);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ · n)` | `O(1)` | impossible |
| DP over gcd values | `O(n² log n)` | `O(n)` | `4·10¹⁰`, hours, TLE |
| Divisor sieve + peel | `O(n log n)` | `O(n)` | `~5·10⁶`, ~0.05 s, AC |

---

## 7. Gotchas

- **The subtraction goes negative.** `v` accumulates up to `n/d ≈ 2·10⁵`
  subtractions of values under `10⁹`, so it can reach `−2·10¹⁴`. That
  fits in a `long` — take `% MOD` once at the end and add `MOD` back if
  it is still negative. Taking `% MOD` inside the loop also works but
  costs `5·10⁶` extra divisions.
- **Descending `d` is mandatory.** `f[d]` reads `f[2d], f[3d], …`; an
  ascending sweep reads zeros and every answer collapses to `g[d]`.
- **Equal elements are distinct subsets.** Two copies of `4` give three
  subsets with gcd `4`, not one. The `2^cnt − 1` formula already counts
  by index, so this is free — but it is the first thing to check if the
  sample comes out small.
- **`pw` must reach `n`, not `cnt`.** `cnt[1] = n` when every element is
  counted, so the table needs index `n` to exist.
- **`x_i ≤ n` is what licences the sieve.** If a variant allows
  `x_i ≤ 10⁹`, the same identity holds but `cnt[d]` must be built from
  each value's divisors, and `d` ranges over divisors, not `1 … n`.
- **One line of output.** `2·10⁵` numbers via `StringBuilder`; a
  `println` per value is toolkit trap 2.

---

## 8. Interview angle

- **The probe.** "Count subsets with gcd exactly `k`" is a disguised
  test of whether you know the exact-vs-divisible flip. Say it out loud:
  *"counting 'divisible by `d`' is one line, and Möbius / peel-from-the-
  top converts that into 'exactly `d`'."*
- **The follow-up.** "Do it with Möbius directly." Then
  `f[1] = Σ_d μ(d) · (2^cnt[d] − 1)`, where `μ` (mu) is the Möbius
  function. The peel above is the same inversion computed iteratively,
  and it gives **all** `k` at once instead of only `k = 1`.
- **The trap they set.** Many candidates start the DP of section 3 and
  try to make it faster. There is no faster version of it; recognising
  that a correct approach must be abandoned rather than tuned is part of
  what is being measured.
- **Transfers to.** LeetCode 1819 (distinct subsequence GCDs) is the
  same sieve; the counting pairs-divisible-by-`k` family (2183) uses the
  identical divisor-bucket setup.
