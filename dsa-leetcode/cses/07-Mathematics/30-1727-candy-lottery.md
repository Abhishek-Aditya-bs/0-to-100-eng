# 30. Candy Lottery

> **CSES 1727** · [Task page](https://cses.fi/problemset/task/1727)
> **Difficulty** ★★★☆☆ · **Pattern** Expected maximum via the CDF
> **LeetCode cousin** none — pure probability
> **Harness** BufferedReader is fine — two integers on one line

## 1. The problem

`n` children each independently receive a uniformly random integer
number of candies in `1 … k`. Print the **expected maximum** — the
average, over all `kⁿ` equally likely outcomes, of the largest value any
child received.

**Input.** One line: `n`, `k`.

**Output.** The expectation, **rounded to six decimal places**
(rounding half to even). So `2.444444`, never `2.44444` and never
`2.4444444`.

| Quantity | Range |
|---|---|
| `n` (children) | `1 ≤ n ≤ 100` |
| `k` (candies per child) | `1 ≤ k ≤ 100` |
| outcomes | `kⁿ`, up to `10²⁰⁰` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
2 3

Output:
2.444444
```

Two children, three possible values: of the nine outcomes, one has max
1, three have max 2, five have max 3, so the answer is
`(1 + 6 + 15)/9 = 22/9 = 2.4444…`.

## 2. What is really being asked

**Maxima are easy through the CDF and hard through the PDF.** "What is
the probability the maximum is *exactly* `v`?" forces you to reason
about which child achieved it. "What is the probability the maximum is
*at most* `v`?" is one line:

```
P(max ≤ v) = P(every child got ≤ v) = (v / k)ⁿ
```

**Read it as:** the maximum is at most `v` exactly when all `n`
independent draws are at most `v`, and each of those has probability
`v/k`. Independence turns "all of them" into a product, and the product
of `n` equal factors is a power.

- `v/k` — the chance one child's draw lands in `{1, …, v}`
- The exponent `n` is the *only* place the number of children appears

**Then the tail-sum formula finishes it.** For a random variable taking
values in `{1, …, k}`:

```
E[X] = Σ_{v=1..k} P(X ≥ v) = Σ_{v=0..k−1} P(X > v)
```

**Read it as:** instead of weighting each value by its probability,
stack `k` indicator layers — "is `X` at least 1?", "at least 2?", … —
and add their probabilities. Substituting `P(max > v) = 1 − (v/k)ⁿ`:

```
E[max] = Σ_{v=0..k−1} ( 1 − (v/k)ⁿ ) = k − Σ_{v=1..k−1} (v/k)ⁿ
```

**The real adversary here is the output rule, not the algorithm.** Any
formulation runs in microseconds. What decides Accepted versus Wrong
Answer is the phrase "rounding half to even" — see Step 4.

## 3. Brute force

**The honest first idea.** Enumerate every assignment of candies and
average the maxima.

**Cost.** Time `O(kⁿ · n)`, space `O(n)`.

```
kⁿ = 100¹⁰⁰ = 10²⁰⁰ outcomes
```

**But an honest DP does pass here, and you should say so.** Let
`f[i][v]` be the number of ways the first `i` children all stay `≤ v`;
that is just `vⁱ`, so the count with maximum exactly `v` is
`vⁿ − (v−1)ⁿ`. Summing `v · (vⁿ − (v−1)ⁿ)` over `v` is `O(k log n)`
big-integer work and is completely affordable.

```
k · log₂ n = 100 × 7 = 700 BigInteger multiplications  ⇒  ~1 ms
```

So the time limit is not the adversary on this problem. Neither form is
"too slow"; the tail-sum version is simply shorter to derive under
pressure and has no subtraction of near-equal huge numbers.

## 4. Optimal approach

**Step 1 — the `n = 2, k = 3` table, by hand.**

```
            child 2
           1   2   3
         ┌─────────────
       1 │ 1   2   3
child  2 │ 2   2   3        each cell holds max(c1, c2)
  1    3 │ 3   3   3

max value   1   2   3
count       1   3   5       = v² − (v−1)²  (the odd numbers)
                            total 9 = 3²

E[max] = (1·1 + 2·3 + 3·5) / 9 = 22/9 = 2.444444…
```

Cross-check with the tail form:
`E = 3 − ((1/3)² + (2/3)²) = 3 − (1/9 + 4/9) = 3 − 5/9 = 22/9`. ✓

**Step 2 — the formula, stated once.**

```
E[max] = k − Σ_{v=1}^{k−1} (v/k)ⁿ
```

- `k` — the tail-sum has `k` layers, each contributing at most 1
- `(v/k)ⁿ` — the probability that *every* child stayed at or below `v`
- Note `v` stops at `k−1`; the `v = k` term contributes `1 − 1 = 0`

**Step 3 — keep it exact, and here is the arithmetic reason.** Clear
denominators:

```
E[max] = ( k^(n+1) − Σ_{v=1}^{k−1} vⁿ ) / kⁿ
```

Both numerator and denominator are integers below `10²⁰²`, so
`BigInteger` holds them comfortably (about 670 bits) and `BigDecimal`
divides them to any scale with a rounding mode you choose. No floating
point is involved anywhere. `BigInteger` normally sits on the wrong side
of the 00-Java-Toolkit.md §5 budget — the `~10⁷ ops/s` boxed row — but
at 99 terms even that row leaves five orders of magnitude of slack.

**Step 4 — why `%.6f` on a `double` is not good enough.** Java's
`Formatter` rounds `HALF_UP`; the statement demands `HALF_EVEN`. Those
agree unless the true value lands exactly on a `…5` boundary at the
seventh decimal. Over the whole `100 × 100` input grid there are
**six** such exact ties:

```
(n, k)   exact value          %.6f        half-even
(7,  2)  1.9921875            1.992188    1.992188   same
(4,  4)  3.6171875            3.617188    3.617188   same
(7, 10)  9.1919575            9.191958    9.191958   same
(4, 20)  16.4833375           16.483338   16.483338  same
(3, 32)  24.4921875           24.492188   24.492188  same
(2, 64)  43.1640625           43.164063   43.164062  DIFFER ✗
```

**Read it as:** exactly one legal input in ten thousand separates the
two rounding modes, and `n = 2, k = 64` is it. `HALF_EVEN` keeps the
last kept digit even (`…62`), `HALF_UP` pushes away from zero (`…63`).

**Where ties come from, stated once.** A value `V` is an exact tie iff
`2·V·10⁶` is an odd integer. Since `10⁶ = 2⁶·5⁶`, that forces `V`'s
reduced denominator to be exactly `2⁷·5^b` — no factor of 3 allowed.
Here `k = 64 = 2⁶` makes `kⁿ` a pure power of two, and `n = 2` leaves
exactly `2⁷` after reduction: `43.1640625 = 5525 / 2⁷`. Notes 28 and 29
carry denominators with a stubborn factor of `3`, which is why ties are
far harder to hit there — and why all three files just round the way the
statement says instead of arguing about it.

**Step 5 — the budget.**

```
BigInteger pow calls : k − 1 = 99, each O(log n) = 7 mults
digits carried       : ~670 bits
one BigDecimal divide to scale 6
                     ⇒ well under 1 ms
```

**Invariant.** `num / den` is the exact rational `E[max]` at every
point; rounding happens exactly once, in the final `divide` call, with
the mode the statement names.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();

        BigInteger kk = BigInteger.valueOf(k);
        BigInteger den = kk.pow(n);              // k^n
        BigInteger sum = BigInteger.ZERO;        // sum of v^n, v < k
        for (int v = 1; v < k; v++)
            sum = sum.add(BigInteger.valueOf(v).pow(n));
        BigInteger num = den.multiply(kk).subtract(sum);

        // E[max] = (k^(n+1) - sum) / k^n, rounded half to even
        BigDecimal ans = new BigDecimal(num).divide(
                new BigDecimal(den), 6, RoundingMode.HALF_EVEN);
        System.out.println(ans.toPlainString());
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

| Approach | Time | Space | Verdict at max n, k |
|---|---|---|---|
| Enumerate outcomes | `O(kⁿ · n)` | `O(n)` | `10²⁰⁰` — absurd |
| `Math.pow` sum | `O(k)` | `O(1)` | fast, wrong at `(2, 64)` |
| Exact `BigInteger` | `O(k log n)` | `O(k log n)` bits | ~1 ms |

## 7. Gotchas

- **`HALF_EVEN`, not `%.6f`.** Java's `String.format("%.6f", x)` rounds
  half up. The single input that catches it is `n = 2, k = 64`, whose
  exact answer `43.1640625` must print as `43.164062`. Use
  `BigDecimal.divide(…, 6, RoundingMode.HALF_EVEN)`.
- **`toPlainString()`, not `toString()`.** `BigDecimal.toString()` may
  emit scientific notation; `toPlainString()` never does. At scale 6 it
  also guarantees the six digits, so `1` prints as `1.000000`.
- **The sum stops at `k − 1`.** Including `v = k` adds `(k/k)ⁿ = 1` and
  silently shifts the whole answer down by one. The `v = k` layer
  contributes `1 − 1 = 0`, which is why it is dropped.
- **`k = 1` must give `1.000000`.** The loop body never runs, `sum = 0`,
  `num = 1`, `den = 1`. Any formulation that divides by `k − 1`
  or assumes `k ≥ 2` breaks on this legal input.
- **`Math.pow((double) v / k, n)` also loses precision at large `n`.**
  The rounding bug is the headline, but `(99/100)¹⁰⁰` through a `double`
  carries about `10⁻¹⁶` relative error on each of 99 terms — still fine
  for six digits, yet it removes the only reason to prefer `double`.
- **Do not compute `P(max = v)` by "choose which child is the max".**
  Ties between children make inclusion-exclusion necessary and it is a
  standard way to lose twenty minutes. The CDF sidesteps all of it.

## 8. Interview angle

- The probe is **"give me `P(max ≤ v)`"**. If you answer `(v/k)ⁿ`
  immediately, the rest is bookkeeping. If you start with "the maximum
  is `v` when some child gets `v` and the others get less", you are
  heading into inclusion-exclusion and the interviewer will let you.
- The follow-up is **"now the expected minimum"**. Use the same CDF from
  the other end: `P(min > v) = ((k−v)/k)ⁿ`, so
  `E[min] = Σ_{v=0}^{k−1} ((k−v)/k)ⁿ`. Or notice the symmetry
  `v ↦ k+1−v` and write `E[min] = k + 1 − E[max]` in one line.
- The next follow-up is **"continuous uniform on `[0, 1]`"** —
  `P(max ≤ x) = xⁿ`, density `n x^(n−1)`, so `E[max] = n/(n+1)`. The
  discrete answer converges to `k · n/(n+1)` as `k` grows, which is a
  free sanity check on any formula you derive.
- The transferable tool is **`E[X] = Σ_{v≥1} P(X ≥ v)`** for
  non-negative integer variables. It is the fastest route to expected
  maxima, expected number of distinct values, and expected waiting
  times — and it is exactly the move that made this problem a one-liner.
