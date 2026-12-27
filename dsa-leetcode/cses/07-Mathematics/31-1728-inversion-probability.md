# 31. Inversion Probability

> **CSES 1728** · [Task page](https://cses.fi/problemset/task/1728)
> **Difficulty** ★★☆☆☆ · **Pattern** Linearity of expectation on pairs
> **LeetCode cousin** Count of Smaller Numbers After Self (LC 315)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

An array has `n` slots. Slot `i` is filled with an integer drawn
uniformly at random from `1 … rᵢ`, independently of every other slot.
An **inversion** is a pair of positions `(a, b)` with `a < b` and
`x_a > x_b`. Report the expected number of inversions.

**Input.** Line 1: `n`. Line 2: `n` integers `r₁ … rₙ`.

**Output.** The expected number of inversions, **rounded to six
decimal places, rounding half to even**.

| Quantity | Range |
|---|---|
| `n` (array size) | `1 ≤ n ≤ 100` |
| `rᵢ` (ceiling of slot `i`) | `1 ≤ rᵢ ≤ 100` |
| pairs `(a,b)`, `a<b` | at most `4950` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
3
5 2 7

Output:
1.057143
```

Three pairs contribute. `(1,2)` is an inversion with probability
`7/10`, `(1,3)` with `10/35 = 2/7`, `(2,3)` with `1/14`. They sum to
`37/35 = 1.0571428…`, which prints as `1.057143`.

## 2. What is really being asked

**The array is a decoy.** There are up to `100¹⁰⁰` possible arrays.
You will never enumerate them, average them, or reason about the joint
distribution. The statement is engineered so that you never have to.

**Linearity of expectation is the entire problem.** Write the
inversion count as a sum of one indicator per pair, and the expected
value of the sum is the sum of the expected values — *regardless of
whether the indicators are independent*. They are not independent here
(pairs `(1,2)` and `(1,3)` share slot 1), and linearity does not care.
That "does not care" is why this theorem is the workhorse of every
expected-value interview question.

**So the question shrinks to one two-variable question.** Given two
independent uniforms `u ∈ 1…r_a` and `v ∈ 1…r_b`, what is
`P(u > v)`? Answer that with a counting argument, then add it up over
`4950` pairs. There is no dynamic programming and no simulation.

**Third, it is a real-number output.** That drags in Java's own trap —
`printf` is locale-sensitive — which is covered in §7.

## 3. Brute force

Enumerate every array the process can produce, count inversions in
each, divide by the number of arrays.

**Cost.** Time `O(Π rᵢ · n²)`, space `O(n)`.

```
arrays = r₁ · r₂ · … · rₙ ≤ 100¹⁰⁰ = 10²⁰⁰
atoms in the observable universe ≈ 10⁸⁰
⇒ not slow, impossible
```

The tempting rescue is **Monte Carlo**: sample `N` random arrays, count
inversions, average. The standard error of such an estimate shrinks
like `σ/√N`, so six-decimal accuracy needs

```
σ/√N ≤ 10⁻⁶   with σ ≈ 10   ⇒   N ≈ 10¹⁴ samples
each sample costs n² = 10⁴ ops  ⇒  10¹⁸ operations
```

Also TLE, and it would still be an approximation of an answer that has
a closed form. Simulation is the wrong instinct whenever the random
variable decomposes into a sum — which it does here.

- `σ` (sigma) — the standard deviation of one sample's inversion count

## 4. Optimal approach

**Step 1 — the indicator decomposition.** For each ordered pair of
positions `a < b` define

```
I(a,b) = 1  if x_a > x_b
       = 0  otherwise
```

Then the inversion count is `X = Σ_{a<b} I(a,b)`, and because an
indicator's expectation *is* the probability of the event it indicates,

```
E[X] = Σ_{a<b} P( x_a > x_b )
```

**Read it as:** the expected number of inversions is the sum, over all
pairs, of the probability that this particular pair is inverted.

- `E[·]` — expected value (the long-run average)
- `Σ_{a<b}` — sum over the `n(n−1)/2` index pairs with `a` before `b`

**Step 2 — one pair, drawn as a grid.** Slot `a` picks a row, slot `b`
picks a column, every cell equally likely. Mark the cells where the
row index beats the column index. With `r_a = 5`, `r_b = 2`:

```
              x_b = 1   2
            ┌───────────────┐
  x_a = 1   │    ·     ·    │   · = not an inversion
        2   │    ×     ·    │   × = inversion (u > v)
        3   │    ×     ×    │
        4   │    ×     ×    │
        5   │    ×     ×    │
            └───────────────┘
   10 cells total, 7 marked  ⇒  P = 7/10 = 0.7
```

**Step 3 — count the marks in closed form.** Fix the column `v`. The
rows that beat it are `v+1 … r_a`, so there are `max(0, r_a − v)` of
them. Summing over the columns that exist:

```
count(r_a, r_b) = Σ_{v=1}^{r_b} max(0, r_a − v)
```

The `max` stops contributing once `v ≥ r_a`, so let
`m = min(r_b, r_a − 1)` and the sum becomes an arithmetic series:

```
count = Σ_{v=1}^{m} (r_a − v) = m · r_a − m(m+1)/2
```

**Read it as:** take the first `m` columns, each of which contributes
`r_a` minus its own index, which is `m` copies of `r_a` less the
triangular number `1+2+…+m`.

- `m` — how many column values are actually beatable, clipped at
  `r_a − 1` because no value beats `r_a` itself

**Step 4 — trace the sample by hand.**

```
pair (1,2): r_a=5 r_b=2  m=min(2,4)=2  cnt=2·5−3 = 7   /10
pair (1,3): r_a=5 r_b=7  m=min(7,4)=4  cnt=4·5−10 = 10  /35
pair (2,3): r_a=2 r_b=7  m=min(7,1)=1  cnt=1·2−1 = 1   /14

E[X] = 7/10 + 10/35 + 1/14 = 7/10 + 5/14 = 37/35 = 1.0571428…
```

**The identity the algorithm rests on.** For every pair,
`P(u>v) + P(u<v) + P(u=v) = 1`, with
`P(u=v) = min(r_a, r_b)/(r_a·r_b)`. On the first pair that reads
`0.7 + 0.1 + 0.2 = 1` — a free self-test you can run mentally on any
pair while debugging.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] r = new int[n];
        for (int i = 0; i < n; i++) r[i] = io.nextInt();

        double exp = 0.0;
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                // cells (u,v) with u<=r[a], v<=r[b] and u>v
                long m = Math.min(r[b], r[a] - 1);
                long good = m * r[a] - m * (m + 1) / 2;
                exp += (double) good / ((double) r[a] * r[b]);
            }
        }

        // literal half-to-even at 6 dp, and locale-independent
        io.println(new BigDecimal(exp)
                .setScale(6, RoundingMode.HALF_EVEN)
                .toPlainString());
        io.flush();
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate all arrays | `O(Π rᵢ · n²)` | `O(n)` | `10²⁰⁰` — impossible |
| Monte Carlo to 10⁻⁶ | `O(N · n²)` | `O(n)` | `10¹⁸` ops — TLE |
| Pairwise expectation | `O(n²)` | `O(n)` | `4950` pairs — AC |

`O(n²)` here is 4950 iterations of about ten arithmetic ops. The
program finishes before the JVM has finished warming up.

## 7. Gotchas

- **Never `printf("%.6f")` without a locale.** `String.format` and
  `System.out.printf` use the default locale; on a `de_DE` or `fr_FR`
  JVM that prints `1,057143` with a comma and you get WA with correct
  math. Either pass `Locale.US` explicitly or, as above, use
  `BigDecimal.toPlainString()`, which has no locale at all.
- **Half-to-even is the stated rule, and `%.6f` is half-up.** They
  differ only when the exact value lands precisely on a `5` in the
  seventh decimal. `setScale(6, RoundingMode.HALF_EVEN)` on the
  `BigDecimal` built from the `double` honours the statement literally
  and costs one line.
- **`m = min(r_b, r_a − 1)`, not `min(r_b, r_a)`.** Using `r_a` adds a
  phantom column where `u > v` is impossible. On the sample it turns
  `7/10` into `12/10 > 1`, an instant tell that the clip is wrong.
- **`r_a = 1` must give zero.** Then `m = 0`, `good = 0`. Guard the
  formula with a small case, do not special-case it in code.
- **Keep the multiply in `long`.** `m · r_a` peaks at `99 · 100`, so
  `int` survives here — but write `long` anyway, because the identical
  triangular-number line overflows the moment someone raises `rᵢ` to
  `10⁹` in a follow-up.
- **`n = 1` prints `0.000000`, not `0`.** Six decimals always.

## 8. Interview angle

- The probe is whether you reach for **linearity of expectation** or
  for simulation. Saying "expectation is linear even for dependent
  variables, so I only need one pair at a time" in the first thirty
  seconds is the whole signal; the rest is arithmetic.
- The standard follow-up is **"now give me the variance."** Variance is
  *not* linear unless the terms are independent, and these are not —
  you need `Var(X) = Σ Var(Iᵢ) + 2 Σ Cov(Iᵢ, Iⱼ)` and covariance terms
  for pairs sharing an index. Knowing that the answer changes shape is
  what they are checking.
- The other follow-up is **"the `rᵢ` go up to `10⁹`."** Nothing breaks:
  the closed form is `O(1)` per pair and only the `long` discipline
  matters. That is the payoff for deriving a formula instead of
  looping over values.
- Transfers to LC 315 and LC 493 (Reverse Pairs) for the counting
  machinery, and to the whole "expected value of a sum of indicators"
  family — expected number of fixed points, expected collisions in a
  hash table, expected comparisons in quicksort.
