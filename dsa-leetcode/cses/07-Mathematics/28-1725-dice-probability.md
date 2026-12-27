# 28. Dice Probability

> **CSES 1725** · [Task page](https://cses.fi/problemset/task/1725)
> **Difficulty** ★★☆☆☆ · **Pattern** Distribution DP (convolution)
> **LeetCode cousin** Number of Dice Rolls With Target Sum (LC 1155)
> **Harness** BufferedReader is fine — three integers on one line

## 1. The problem

You throw a fair six-sided die `n` times. Each throw gives `1…6`
uniformly and independently. What is the probability that the **total**
lands in `[a, b]` inclusive?

**Input.** One line: `n`, `a`, `b`.

**Output.** The probability, **rounded to six decimal places**
(rounding half to even). So `0.194444`, never `0.194444444` and never
`.194444`.

| Quantity | Range |
|---|---|
| `n` (throws) | `1 ≤ n ≤ 100` |
| `a`, `b` | `1 ≤ a ≤ b ≤ 6n` |
| possible sums | `n … 6n`, at most 501 values |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
2 9 10

Output:
0.194444
```

Of the 36 equally likely ordered pairs, 4 sum to 9 and 3 sum to 10, so
the answer is `7/36 = 0.19444…`, which rounds to `0.194444`.

## 2. What is really being asked

**Build the distribution of the sum, then read off a range.** Nothing
clever is asked; the only decisions are *what to store* and *what
numeric type* to store it in.

**The sum's distribution is a repeated convolution.** One die is the
flat vector `(1/6, 1/6, 1/6, 1/6, 1/6, 1/6)` on the values `1…6`. Two
dice is that vector convolved with itself, three dice is three copies,
and so on. Convolution of independent distributions **is** the "sum of
independent random variables" operation:

```
P(S_i = s) = Σ_{f = 1..6}  P(S_{i−1} = s − f) · (1/6)
```

**Read it as:** to land on total `s` after `i` throws you were on
`s − f` after `i−1` throws and then rolled face `f`; every `f` is
equally likely, so each path contributes one sixth.

- `S_i` — the running total after `i` throws
- `Σ_{f=1..6}` — over the six faces of the die

**The state space is tiny and that is the point.** Totals live in
`[n, 6n] ⊆ [1, 600]`. A DP over 601 buckets, repeated 100 times, is
`36 · n² ≈ 3.6·10⁵` floating-point adds — three orders of magnitude
under the budget. The whole difficulty of this problem is *output
formatting*, not the algorithm.

## 3. Brute force

**The honest first idea.** Enumerate every sequence of throws and count
the ones whose total lands in `[a, b]`.

**Cost.** Time `O(6ⁿ · n)`, space `O(n)`.

```
6ⁿ = 6¹⁰⁰ ≈ 6.5 × 10⁷⁷ sequences
the observable universe holds ~10⁸⁰ atoms
```

**The near miss, and why it also fails.** Keep the DP but store exact
integer *counts* instead of probabilities, then divide by `6ⁿ` at the
end. That is the right algorithm and it dies on the type:

```
long holds < 9.22 × 10¹⁸
6²⁴ = 4.74 × 10¹⁸   fits
6²⁵ = 2.84 × 10¹⁹   OVERFLOWS  ⇒ wrong from n = 25 onward
```

`BigInteger` would work — 100 throws needs about 259 bits — but you
would carry 250-bit numbers through `3.6·10⁵` additions to produce six
decimal digits. Divide as you go instead.

## 4. Optimal approach

**Step 1 — the `n = 2` table, by hand.** Enumerate the 36 ordered pairs
and read the anti-diagonals:

```
         second throw
        1   2   3   4   5   6
      ┌────────────────────────
    1 │ 2   3   4   5   6   7
    2 │ 3   4   5   6   7   8
f   3 │ 4   5   6   7   8   9
i   4 │ 5   6   7   8   9  10
r   5 │ 6   7   8   9  10  11
s   6 │ 7   8   9  10  11  12
t

sum   2  3  4  5  6  7  8  9 10 11 12
count 1  2  3  4  5  6  5  4  3  2  1     (36 total)
                          ▲  ▲
                          4  3   ⇒ 7/36 = 0.194444…
```

Every cell is equally likely, so counting cells on a diagonal *is*
computing the probability. The counts `1 2 3 4 5 6 5 4 3 2 1` are the
flat vector convolved with itself — the triangle you would expect.

**Step 2 — carry probabilities, not counts.** Start with
`dp[0] = 1.0` meaning "before any throw, the total is 0 with certainty".
One layer of the DP:

```
for each reachable total s:
    q = dp[s] / 6
    for f in 1..6:  next[s + f] += q
```

Dividing by 6 at every layer instead of once at the end keeps every
number in `[0, 1]`, which is exactly where `double` has its full 53 bits
of precision. No overflow is possible.

**Step 3 — why `double` is comfortably accurate.** Each layer does at
most 601 adds of values in `[0, 1]`, and you do 100 layers.

```
relative error per operation ≈ 2⁻⁵³ ≈ 1.1 × 10⁻¹⁶
worst-case growth over 100·601 ops (random walk) ≈ 10⁻¹³
six decimal places needs                          10⁻⁷
```

Thirteen digits of headroom against a seven-digit requirement. Doubles
are not a compromise here; they are the right tool.

**Step 4 — the range read-out.** Sum `dp[a … b]` after the last layer.
Sums below `n` are unreachable and hold `0.0`, so no clamping of `a` is
needed — the array already says zero.

**Step 5 — the output contract, exactly.** Six decimals, always:

```
answer 7/36  ⇒ "0.194444"
answer 0     ⇒ "0.000000"     (not "0", not "0.0")
answer 1     ⇒ "1.000000"
```

**Step 6 — take the "half to even" clause literally.** Java's
`String.format("%.6f", x)` rounds **half up**, which is a different rule
from the one the statement names. The two differ only when the value
sits exactly on a `…5` boundary at the seventh decimal:

```
V is an exact tie  ⇔  2 · V · 10⁶ is an odd integer
10⁶ = 2⁶ · 5⁶, so V's reduced denominator must be
exactly 2⁷ · 5^b  —  in particular, no factor of 3.
```

**Read it as:** ties are a statement about the *denominator*, not about
the digits. Here `V = M / 6ⁿ = M / (2ⁿ3ⁿ)`, so a tie would need `3ⁿ` to
cancel out of `M` entirely and leave exactly `2⁷` behind. A sweep over
every legal `(n, a, b)` with `n ≤ 100` finds no such input — but the
honest move is not to rely on that:

```
new BigDecimal(ans).setScale(6, RoundingMode.HALF_EVEN)
```

Two lines, exactly the stated rule, and it dodges the locale trap that
`%f` carries as a bonus. Problem 30 in this folder has an input where
the distinction really does decide the verdict.

**Step 7 — the budget.**

```
layers × totals × faces = 100 × 601 × 6 = 3.6 × 10⁵ adds
Java does ~10⁸ simple ops/s  ⇒  under 5 ms
```

**Invariant.** After layer `i`, `dp[s]` is exactly `P(S_i = s)` and
`Σ_s dp[s] = 1`. If that sum ever drifts from 1, you dropped a face.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), a = io.nextInt(), b = io.nextInt();

        double[] dp = new double[6 * n + 1];
        dp[0] = 1.0;                       // 0 throws, total 0
        for (int i = 1; i <= n; i++) {
            double[] nx = new double[6 * n + 1];
            int hi = 6 * (i - 1);       // max total so far
            for (int s = i - 1; s <= hi; s++) {
                double p = dp[s];
                if (p == 0.0) continue;
                double q = p / 6.0;        // each face equally likely
                for (int f = 1; f <= 6; f++) nx[s + f] += q;
            }
            dp = nx;                   // never update in place
        }

        double ans = 0.0;
        for (int s = a; s <= b; s++) ans += dp[s];
        // six decimals, rounded half to even, locale-independent
        System.out.println(new BigDecimal(ans)
            .setScale(6, RoundingMode.HALF_EVEN).toPlainString());
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate sequences | `O(6ⁿ · n)` | `O(n)` | `6.5·10⁷⁷` — absurd |
| `long` count DP | `O(n²)` | `O(n)` | wrong from `n = 25` |
| `double` prob. DP | `O(n²)` | `O(n)` | `3.6·10⁵` ops, <5 ms |

## 7. Gotchas

- **Six decimals, always.** `System.out.println(ans)` prints
  `0.19444444444444445`. Only a six-place rendering is accepted, and
  `toPlainString()` on a scale-6 `BigDecimal` guarantees it — `1` comes
  out as `1.000000`.
- **If you do reach for `%f`, pass `Locale.US`.** Under a comma-decimal
  locale `%f` emits `0,194444` and scores zero. `BigDecimal` has no
  locale, which is one more reason to prefer it here.
- **Never update the layer in place.** Writing `dp[s+f] += dp[s]/6`
  into the same array re-reads cells you just wrote, so a single throw
  gets counted many times. Allocate `nx` each layer (101 arrays of 601
  doubles is nothing) or iterate `s` downward with care.
- **Divide by 6 inside the loop, not once at the end.** Deferring the
  division means carrying counts up to `6¹⁰⁰`, which no primitive holds.
- **`a` can be below `n`.** The minimum achievable total is `n`, so
  `dp[s] = 0` for `s < n`. Summing from `a` is still correct — just do
  not "helpfully" clamp `a` to `n` and then mis-handle `b < n`.
- **`dp[0] = 1.0`, not `dp[1..6] = 1/6`.** Seeding the zero-throw state
  makes the loop uniform for all `i` and keeps `n = 1` correct for free.

## 8. Interview angle

- The probe is **"what is the type of your DP value?"** Saying
  "probability, so `double`" and then justifying it — answers in
  `[0,1]`, six digits wanted, 53 bits available — is a stronger answer
  than "counts, so `BigInteger`", because it shows you costed the
  precision instead of reaching for the safe-looking type.
- The follow-up is **"now `n = 10⁹`"**. The distribution DP is `O(n²)`
  and dies. Two real answers: a Central Limit Theorem normal
  approximation (`μ = 3.5n`, `σ = √(35n/12)`) if approximate is allowed,
  or matrix exponentiation if the question is a single total rather than
  a whole distribution — which is CSES 1096, Throwing Dice.
- The next follow-up is **"the die is biased"** — the DP is unchanged,
  you just replace `p/6` with `p · w[f]`. That the code barely moves is
  the point: a convolution does not care that the kernel is uniform.
- Transfers directly to LC 1155 (Number of Dice Rolls With Target Sum),
  which is this DP with `k` faces, modular counts instead of doubles,
  and a single target instead of a range.
