# 09. Permutation Inversions

> **CSES 2229** · [Task page](https://cses.fi/problemset/task/2229)
> **Difficulty** ★★★☆☆ · **Pattern** Mahonian numbers, sliding-window DP
> **LeetCode cousin** K Inverse Pairs Array (629) — the same problem
> **Harness** BufferedReader is fine

---

## 1. The problem

Count the permutations of `1, 2, …, n` that have exactly `k`
**inversions** — pairs `i < j` whose values come out of order,
`p_i > p_j` — modulo `10⁹ + 7`.

**Input** — one line with two integers `n` and `k`.

**Output** — one integer, the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `k` | `0 ≤ k ≤ n(n−1)/2` |
| max `k` | `124 750` at `n = 500` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
4 3          6
```

The six are `[1,4,3,2]`, `[2,3,4,1]`, `[2,4,1,3]`, `[3,1,4,2]`,
`[3,2,1,4]`, `[4,1,2,3]` — each has exactly three out-of-order pairs.

---

## 2. What is really being asked

**This is a bounded stars-and-bars count in disguise.** Permutations
are awkward to count by a property, digit vectors are not — so replace
the permutation by its **Lehmer code**:

```
c_i = #{ j < i : p_j > p_i }        0 ≤ c_i ≤ i − 1
```

**Read it as:** `c_i` counts how many earlier entries are bigger than
the one at position `i` — the inversions whose right endpoint is `i`.

- `c_i` — the `i`-th Lehmer digit; `c_1` is always 0
- `#{…}` — the size of that set

**The map `p → (c_1, …, c_n)` is a bijection** onto all digit vectors
obeying those bounds, and by construction

```
inv(p) = c_1 + c_2 + … + c_n
```

**Read it as:** every inversion is charged to exactly one right
endpoint, so summing the digits recovers the inversion count.

So the question becomes: **how many integer vectors with
`0 ≤ c_i ≤ i − 1` sum to `k`?** That is stars and bars with an upper
bound on every variable — the classic **inclusion–exclusion** setup.

**Do `n = 4, k = 3` by hand.** Digits are `c_2 ≤ 1`, `c_3 ≤ 2`,
`c_4 ≤ 3` (and `c_1 = 0`):

```
unbounded solutions of c_2+c_3+c_4 = 3 :  C(3+2, 2) = 10   stars/bars
subtract c_2 ≥ 2  (set c_2 = c_2'+2)   :  C(1+2, 2) =  3
subtract c_3 ≥ 3  (set c_3 = c_3'+3)   :  C(0+2, 2) =  1
no vector can break two bounds at once :             +0
                                           10 − 3 − 1 = 6 ✓
```

**Read it as:** count freely, then remove the vectors that overflow a
bound, adding back the double-overflows — here there are none.

- `C(m+r−1, r−1)` — stars and bars: `m` units into `r` ordered boxes

**Why not ship that formula?** In general it has one term per subset of
broken bounds — `2ⁿ⁻¹` terms. The DP below evaluates the same product
in `O(n·k)`.

---

## 3. Brute force

**The honest first idea.** Generate every permutation, count its
inversions in `O(n²)`, tally.

**Cost.** Time `O(n! · n²)`, space `O(n)`.

```
n = 500  ⇒  500! ≈ 10¹¹³⁴ permutations
n = 12   ⇒  12! · 144 ≈ 6.9 × 10¹⁰  ⇒  ~690 s
Java does ~10⁸ simple ops/s  ⇒  TLE from about n = 10
```

**Read it as:** factorial blow-up against `n = 500`. It is still how
the table below was checked — every `(n, k)` with `n ≤ 8` enumerated
exhaustively, exact agreement.

---

## 4. Optimal approach

**Build the permutation one element at a time.** Insert the value `i`
into a permutation of `1 … i−1`. Putting it at the very end adds no
inversion; each step leftward adds exactly one; the far left adds
`i − 1`. So the new element contributes any amount in `0 … i−1`,
independently of what was already there — this is the Lehmer digit
`c_i` again, now as a **multiplication principle** on choices.

```
dp[i][j] = dp[i−1][j] + dp[i−1][j−1] + … + dp[i−1][j−i+1]
```

**Read it as:** a permutation of `i` items with `j` inversions is one
of `i−1` items with `j − x` inversions, plus a new element inserted so
that it creates `x` of them, for some `0 ≤ x ≤ i−1`.

- `dp[i][j]` — permutations of `1 … i` with exactly `j` inversions
- `dp[1][0] = 1` — the single one-element permutation

Equivalently, as a **generating function** (the same statement, with
the bookkeeping done by `x`):

```
Σ  dp[n][j] · xʲ  =  (1) · (1+x) · (1+x+x²) ⋯ (1+x+⋯+x^{n−1})
j
```

**Read it as:** one factor per position, each factor listing that
position's legal Lehmer digits; multiplying polynomials adds exponents,
which is exactly summing the digits.

**The table, and the window that builds it.**

```
 n=1    1
 n=2    1  1
 n=3    1  2  2  1
 n=4    1  3  5  6  5  3  1
                 ▲
 dp[4][3] = dp[3][3] + dp[3][2] + dp[3][1] + dp[3][0]
          =    1     +    2     +    2     +    1    = 6  ✓

 row 3:   1     2     2     1
          └─────────────────┘  window of width i = 4, ending at j = 3
```

**Read it as:** each row entry is a contiguous sum of the row above, so
sliding one step right adds one entry at the front and drops one off
the back — `O(1)` per cell instead of `O(i)`.

**The algorithm.** Start with row 1 (`dp[0] = 1`). For `i = 2 … n`
sweep `j` upward keeping a running sum `win`: add `prev[j]`, and once
`j ≥ i` subtract `prev[j−i]`. Stop each sweep at `min(k, i(i−1)/2)` —
beyond that a permutation of `i` items has no inversions left to give.
Print `dp[k]`.

**Invariant.** Entering iteration `j`, `win` holds
`prev[j−i+1] + … + prev[j−1]`; after adding `prev[j]` and dropping
`prev[j−i]` it holds exactly the `i` terms the recurrence needs.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int k = Integer.parseInt(st.nextToken());
        long[] prev = new long[k + 1];
        long[] cur = new long[k + 1];
        prev[0] = 1;                       // the 1-element perm
        for (int i = 2; i <= n; i++) {
            int hi = Math.min(k, i * (i - 1) / 2);   // max inversions
            long win = 0;
            for (int j = 0; j <= hi; j++) {
                win += prev[j];                      // window grows
                if (win >= MOD) win -= MOD;
                if (j >= i) {                        // window slides
                    win -= prev[j - i];
                    if (win < 0) win += MOD;
                }
                cur[j] = win;
            }
            for (int j = hi + 1; j <= k; j++) cur[j] = 0;
            long[] t = prev; prev = cur; cur = t;
        }
        System.out.println(prev[k]);
    }
}
```

Conditional subtraction replaces `%` in the hot loop: two predictable
branches beat an integer division every time (toolkit §5).

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate permutations | `O(n!·n²)` | `O(n)` | dead past `n = 10` |
| DP, re-summing each cell | `O(n²k)` | `O(k)` | 3·10¹⁰, TLE |
| DP, sliding window | `O(n·k)` | `O(k)` | 2·10⁷ ops, 0.23 s |

The `hi` cap makes the real cost `Σ min(k, i(i−1)/2) ≈ 2·10⁷` rather
than `n·k = 6.2·10⁷`. Two `long[124751]` rows is about 2 MB.

---

## 7. Gotchas

- **Slide off `prev`, never off `cur`.** Writing the row in place and
  subtracting `cur[j−i]` reads a cell you already overwrote. Two rows
  and a swap, or a genuine prefix-sum array.
- **`win` needs the sign fix after the subtraction.** `prev[j−i]` can
  exceed the running sum's residue; `if (win < 0) win += MOD` is the
  cheap form of toolkit §6's `sub`.
- **`k = 0` must print 1 for every `n`** — the identity permutation.
  Guard loops that start at `j = 1`.
- **`i * (i-1) / 2` fits in `int`** at `n = 500` (124 750), but the
  row values are residues near `10⁹`, so the arrays must be `long`
  (toolkit trap 3).
- **`n = 1`** skips the loop entirely and prints `prev[k]`, which is 1
  at `k = 0` and 0 otherwise. Do not special-case it.

---

## 8. Interview angle

- **The probe is whether you re-encode the object.** "Count
  permutations with property X" is hard; "count bounded digit vectors"
  is standard stars and bars. Saying *Lehmer code* out loud — or just
  describing the insertion argument — is the signal.
- **The expected follow-up is "beat `O(n²k)`."** Consecutive cells are
  overlapping contiguous sums, so keep a running total — the same move
  that optimises subarray-sum DPs everywhere.
- **The harder follow-up is the closed form.** It is the coefficient of
  `xᵏ` in `Π (1−xⁱ)/(1−x)ⁿ`, i.e. inclusion–exclusion over which
  bounds get broken — `2ⁿ⁻¹` terms, so you evaluate the product by DP
  instead. Knowing *why* you do not use the closed form is the answer
  they want.
- **Transfers to** LeetCode 629 (K Inverse Pairs Array), which is this
  problem verbatim, and to bounded-knapsack counting, where the same
  window trick turns `O(n·k·limit)` into `O(n·k)`.
