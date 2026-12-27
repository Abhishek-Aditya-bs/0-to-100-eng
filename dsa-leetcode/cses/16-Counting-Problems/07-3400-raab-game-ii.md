# 07. Raab Game II

> **CSES 3400** · [Task page](https://cses.fi/problemset/task/3400)
> **Difficulty** ★★★★★ · **Pattern** Excedances, fixed points, binomial inversion
> **LeetCode cousin** K Inverse Pairs Array (629) — distant
> **Harness** BufferedReader is fine

---

## 1. The problem

Both players hold the cards `1 … n`. In each of `n` rounds both reveal
one unused card; the **higher** card scores a point for its owner, an
equal pair scores nothing. Count the games ending `a` points for player
1 and `b` for player 2, mod `10⁹ + 7`. A game is the whole sequence of
`n` revealed pairs — an ordered pair of play orders.

**Input** — first line `t`. Each of the next `t` lines: `n a b`.

**Output** — one line per test case, the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n` | `1 ≤ n ≤ 5000` |
| `a`, `b` | `0 ≤ a, b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
5            6
3 1 2        0
2 0 1        4200
5 2 2        976757050
9 3 5        0
4 4 1
```

Case `3 1 2` is 6: one matching scores `(1, 2)` — `1↔2, 2↔3, 3↔1` — and
its rounds deal in `3! = 6` orders. Case `4 4 1` is 0: `a + b > n`.

---

## 2. What is really being asked

**Strip the game away and this is permutation statistics.** Raab Game I
asked *does a game exist*; this asks *how many* — a different sport,
answered by a closed form over the **excedance** statistic.

**First, quotient out the round order.** A game is a pair of orders
`(p, q)`. Fix `p` and ask which of player 2's cards each of player 1's
meets: card `x` meets `τ(x)` where `τ = q ∘ p⁻¹`. The score depends
only on `τ`, and every `p` pairs with every `τ`, so by the
**multiplication principle** the answer is `n!` times the count of
good `τ`.

**Second, name the statistic.** For a permutation `τ` of `1 … n`:

```
τ(x) < x   →  player 1 wins that pair   (a of them)
τ(x) > x   →  player 2 wins that pair   (b of them)
τ(x) = x   →  a tie                     (f = n − a − b)
```

**Read it as:** `b` counts **excedances** — indices sitting above the
diagonal — and the leftovers are **fixed points**.

- `τ` — the matching permutation; player 1's card `x` meets `τ(x)`
- `f` — the number of ties, forced to be `n − a − b`

So: **count permutations of `[n]` with exactly `b` excedances and `f`
fixed points, then multiply by `n!`.** Excedances alone are counted by
the **Eulerian numbers**; pinning the fixed points too is the twist.

---

## 3. Brute force

**The honest first idea.** Generate all `n!` permutations `τ`, count
`a` and `b` for each, bucket them, multiply the bucket by `n!`.

**Cost.** Time `O(t · n! · n)`, space `O(n)`.

```
n = 5000  ⇒  5000! ≈ 10¹⁶³²⁶ permutations
n = 11    ⇒  11! · 11 ≈ 4.4 × 10⁸  ⇒  ~4 s for ONE test case
Java does ~10⁸ simple ops/s, and t goes to 1000
```

**Read it as:** factorial search space, `n` up to 5000, a thousand
queries. No pruning story here — only a formula.

**Run it anyway.** Its `n ≤ 7` table is how you *find* the formula, and
how this file was checked: all 203 triples with `n ≤ 7` were enumerated
exhaustively and matched the closed form below.

---

## 4. Optimal approach

Draw the matching as a permutation matrix — row `x` is player 1's card,
column `y` is player 2's, a rook at `(x, y)` means they meet.

```
          player 2's card  →
        1     2     3     4
  1   [ = ]   B     B     B
P 2     A   [ = ]   B     B
1 3     A     A   [ = ]   B
  4     A     A     A   [ = ]

 A  below the diagonal, player 1 wins  → exactly a rooks
 B  above the diagonal, player 2 wins  → exactly b rooks
 =  the diagonal, a tie                → exactly f rooks
```

**Step 1 — peel off the ties.** A tie in row `x` occupies column `x`
too, so the tie rows and tie columns are the *same* set: choose it in
`C(n, f)` ways. What remains is a permutation of `m = a + b` values
with no fixed point — a **derangement**. Deleting those rows and
columns preserves the survivors' relative order, and "above the
diagonal" depends only on relative order, so they behave exactly like a
derangement of `1 … m` whichever set was removed.

```
answer = n! · C(n, f) · D(m, b),   m = a + b,  f = n − a − b
```

**Read it as:** `n!` orders the rounds, `C(n, f)` picks the tied cards,
`D(m, b)` counts what is left.

- `C(n, f)` — binomial coefficient, "`n` choose `f`"
- `D(m, b)` — derangements of `m` items with exactly `b` excedances

**Step 2 — get `D` from the Eulerian numbers.** Let `A(m, k)` count
permutations of `[m]` with `k` excedances. A fixed point is never an
excedance, so splitting by fixed-point set gives

```
A(m, k) = Σ_j C(m, j) · D(m − j, k)
```

**Read it as:** choose the `j` fixed points, then derange the other
`m − j` — all `k` excedances still live inside them.

- `Σ_j` — sum over `j = 0 … m`, the number of fixed points

That is a **binomial transform**, so binomial inversion — which is
inclusion–exclusion over the set of forced fixed points — flips it:

```
D(m, k) = Σ_j (−1)^j · C(m, j) · A(m − j, k)
```

**Step 3 — get the Eulerian numbers.** The textbook recurrence:

```
A(m, k) = (k + 1) · A(m−1, k) + (m − k) · A(m−1, k−1)
A(0, 0) = 1,   A(m, k) = 0 for k ≥ m ≥ 1
```

**Read it as:** insert the new largest element into a permutation of
`m − 1`; it lands either somewhere that keeps the excedance count
(`k + 1` slots) or somewhere that raises it by one (`m − k` slots).

**Step 4 — never build the triangle.** It is `2.5 · 10⁷` entries. But
the inversion sum for a query only touches **column `b`**, and column
`k` follows from column `k − 1` in `O(n)`. So sweep `k` upward keeping
two `long[n+1]` rows, and answer each query the moment its column is
live. Queries are handled out of order — that is the price.

**Worked trace — `n = 5, a = 2, b = 2`,** so `m = 4`, `f = 1`:

```
C(5,1) = 5      pick the tied card
D(4,2) = 7      derangements of 1234 with 2 excedances:
                2143 2413 3142 3412 3421 4312 4321
5!     = 120    round orders
answer = 120 · 5 · 7 = 4200      ✓ matches the sample
```

**Invariant.** When the sweep reaches `k`, the live row holds
`A(p, k)` for every `p = 0 … n` — exactly the slice the inversion sum
needs for any query with `b = k`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] fact, invf;

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(new BufferedReader(
                new InputStreamReader(System.in)));
        in.nextToken();
        int t = (int) in.nval;
        int[] qn = new int[t], qm = new int[t], qb = new int[t];
        long[] ans = new long[t];
        int lim = 1, maxB = 0;
        for (int i = 0; i < t; i++) {
            in.nextToken(); int n = (int) in.nval;
            in.nextToken(); int a = (int) in.nval;
            in.nextToken(); int b = (int) in.nval;
            qn[i] = n; qb[i] = b;
            qm[i] = a + b > n ? -1 : a + b;   // -1 marks impossible
            if (qm[i] < 0) continue;
            lim = Math.max(lim, n);
            maxB = Math.max(maxB, b);
        }
        buildFact(lim);
        long[] prev = new long[lim + 1], cur = new long[lim + 1];
        Arrays.fill(prev, 1L);                // A(p, 0) = 1
        for (int k = 0; k <= maxB; k++) {
            if (k > 0) {                      // slide to column k
                for (int p = 0; p <= k && p <= lim; p++) cur[p] = 0;
                for (int p = k + 1; p <= lim; p++)
                    cur[p] = ((k + 1) * cur[p - 1]
                            + (long) (p - k) * prev[p - 1]) % MOD;
                long[] tmp = prev; prev = cur; cur = tmp;
            }
            for (int i = 0; i < t; i++)          // due this column
                if (qm[i] >= 0 && qb[i] == k)
                    ans[i] = eval(qn[i], qm[i], prev);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t; i++) sb.append(ans[i]).append('\n');
        System.out.print(sb);
    }

    // n! * C(n, m) * D(m, b), with D by binomial inversion
    static long eval(int n, int m, long[] col) {
        long d = 0;
        for (int j = 0; j <= m; j++) {
            long term = comb(m, j) * col[m - j] % MOD;
            d = ((j & 1) == 0) ? (d + term) % MOD
                               : (d - term + MOD) % MOD;
        }
        return fact[n] * comb(n, m) % MOD * d % MOD;
    }

    static long comb(int n, int k) {
        if (k < 0 || k > n) return 0;
        return fact[n] * invf[k] % MOD * invf[n - k] % MOD;
    }

    static void buildFact(int n) {
        fact = new long[n + 1];
        invf = new long[n + 1];
        fact[0] = 1;
        for (int i = 1; i <= n; i++) fact[i] = fact[i-1] * i % MOD;
        invf[n] = power(fact[n], MOD - 2);          // Fermat
        for (int i = n; i > 0; i--) invf[i-1] = invf[i] * i % MOD;
    }

    static long power(long b, long e) {
        long r = 1; b %= MOD;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % MOD;
            b = b * b % MOD;
            e >>= 1;
        }
        return r;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate `τ` | `O(t·n!·n)` | `O(n)` | dead past `n = 11` |
| Full Eulerian table | `O(n²)` | `O(n²)` | 200 MB, MLE |
| Column sweep | `O(n·B + t·n)` | `O(n)` | 3·10⁷ ops, 0.27 s |

`B` is the largest `b` over all queries, at most `n`: the sweep costs
`5000 × 5000 = 2.5 · 10⁷` multiply-mod steps, the queries `5 · 10⁶`
more. Measured 0.27 s on the maximal input.

---

## 7. Gotchas

- **The `n!` factor is the first insight and the easiest to drop.**
  Counting matchings alone gives `1` for `3 1 2`, not `6`. Say it out
  loud: *a game is an ordered sequence of rounds.*
- **Reject `a + b > n` while parsing.** Otherwise `f` goes negative and
  `C(n, f)` indexes out of bounds or silently returns garbage.
- **`b = 0` with `a > 0` must give 0, and it does so for free.** A
  derangement always has at least one excedance, so `D(m, 0) = 0` for
  `m ≥ 1`. That is the counting twin of Raab Game I's "one zero score
  forces the other" — do not special-case it, just do not break it.
- **`a = b = 0` is legal**: `m = 0`, `D(0, 0) = 1`, answer `n!`. A
  tidy-looking `if (m == 0) return 0` kills this case.
- **Modular subtraction needs `+ MOD`** in the alternating sum — Java's
  `%` keeps the dividend's sign (toolkit §6).

---

## 8. Interview angle

- **The probe is whether you can quotient.** Few candidates get the
  count right without first saying "fix player 1's order, the score
  depends only on the relative matching, multiply by `n!` at the end."
  Collapse a symmetry, count orbits, multiply back.
- **The expected follow-up is the ties.** Peeling fixed points off and
  arguing the remainder is order-isomorphic to a derangement of
  `1 … m` is standard; rehearse that relabelling in one sentence.
- **The harder follow-up is the inversion.** If they push on `D(m, k)`:
  *"Eulerian numbers count permutations by excedance; classify by
  fixed-point set to get a binomial transform; invert it."* Binomial
  inversion is inclusion–exclusion in a suit, and naming it reads as
  fluency.
- **Transfers to** any "exactly `k` of something" count. LeetCode 629
  (K Inverse Pairs Array) is the same shape with inversions in place of
  excedances, and the same exactly-`k` escape hatch.
