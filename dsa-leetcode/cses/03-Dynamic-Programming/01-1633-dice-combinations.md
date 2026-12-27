# 01. Dice Combinations

> **CSES 1633** · [Task page](https://cses.fi/problemset/task/1633)
> **Difficulty** ★★☆☆☆ · **Pattern** Unbounded coin change, ordered
> **LeetCode cousin** Combination Sum IV (LC 377) — the same DP, same
> "order matters" trap
> **Harness** BufferedReader is fine

---

## 1. The problem

You throw a six-sided die one or more times. Count how many different
throw **sequences** add up to exactly `n`. Two sequences differ if the
list of throws differs — so `1+2` and `2+1` are two different answers,
not one. Print the count modulo `10⁹ + 7`.

**Input.** One line with a single integer `n`.

**Output.** One integer: the number of ways, modulo `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
3

Output
4
```

The four sequences are `1+1+1`, `1+2`, `2+1`, and `3`. Note that `1+2`
and `2+1` are counted separately — that single fact decides the whole
problem.

---

## 2. What is really being asked

**This is unbounded coin change with coins `{1,2,3,4,5,6}`, counting
ordered solutions.** Strip the die away and you are counting the
*compositions* of `n` whose parts are all at most 6. Each throw is a
coin you may reuse, and the sequence of throws is the order.

**The variant matters more than the algorithm.** Coin change comes in
four flavours and they are different DPs: unbounded vs 0/1, and count
vs minimise. On top of count there is a second axis — ordered
(sequences) vs unordered (multisets). This problem is
**unbounded · count · ordered**. Its twin, Coin Combinations II
(CSES 1636), is unbounded · count · *unordered* and needs the loops
swapped. Getting the axis wrong is the single most common failure.

**Ordered counting is the easy direction.** When order matters you can
ask "what was the *last* throw?" — six answers, partitioning the
sequences into six disjoint groups with no double counting. That
question *is* the recurrence. Unordered counting has no such clean
last-element handle, which is why it needs a different loop nesting.

---

## 3. Brute force

**The honest first idea.** Recurse. `f(rem)` tries every die face `d`
in `1..6`, and if `d ≤ rem` adds `f(rem - d)`; `f(0) = 1` because the
empty tail is one valid completion. Four correct lines — and a machine
that enumerates every answer one at a time. The answer is enormous.

**Cost.** Time `O(ways(n))`, space `O(n)` stack. The number of leaves
in the tree *is* the answer, and the answer grows like `ρⁿ` where `ρ`
is the root of `x⁶ = x⁵ + x⁴ + x³ + x² + x + 1`.

```
ρ ≈ 1.9836                (growth rate per unit of n)
n = 30   ⇒  ρ³⁰ ≈ 2.8 × 10⁹  leaves
n = 40   ⇒  ρ⁴⁰ ≈ 2.7 × 10¹² leaves
n = 10⁶  ⇒  ρ^(10⁶) ≈ 10^298000
Java ≈ 10⁸ simple ops/s  ⇒  n = 40 alone needs ~7.5 hours
```

**Read it as:** the recursion visits one node per partial sequence, and
partial sequences roughly double for every `+1` on `n`, so the brute
force dies somewhere around `n = 35` and is not in the same universe as
`n = 10⁶`.

- `ρ` (rho) — the hexanacci growth rate, the largest root of that
  polynomial
- the exponent is `10⁶ · log₁₀ ρ`; the answer fits in no machine type,
  which is exactly why CSES asks for it mod `10⁹ + 7`

**Memoising is necessary but not sufficient.** A cache collapses the
time to `O(6n)`, but recursive `f(10⁶)` is a call chain a million
frames deep and the JVM's ~512 kB default stack throws
`StackOverflowError` first (toolkit trap 5). Write it bottom-up.

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[i] = number of ordered throw sequences
                   summing to exactly i, mod 1e9+7
transition dp[i] = dp[i-1] + dp[i-2] + ... + dp[i-6]
                   (only terms with i-d >= 0)
base       dp[0] = 1        (the empty sequence)
answer     dp[n]
order      i ascending, 1 -> n
```

**Read it as:** every sequence ending in a throw of `d` is some
sequence summing to `i - d` with a `d` glued on the end, so classify by
the last throw and add up the six disjoint groups.

- `dp[0] = 1` is not a special case — it says "there is exactly one
  way to have thrown nothing and be at sum 0"
- the guard `i - d ≥ 0` is what clips the early rows below six terms

**The shape of the transition** — a six-wide window that slides right:

```
                  window of six predecessors
        ┌────┬────┬────┬────┬────┬────┐
   ...  │i-6 │i-5 │i-4 │i-3 │i-2 │i-1 │ ──▶ [ i ]
        └────┴────┴────┴────┴────┴────┘        ▲
           all six already final ──────────────┘

  i ascends, so every cell the window reads was
  computed in an earlier iteration.
```

**The DP table for the sample, `n = 3`:**

```
┌───────┬───┬───┬───┬───┐
│  i    │ 0 │ 1 │ 2 │ 3 │
├───────┼───┼───┼───┼───┤
│ dp[i] │ 1 │ 1 │ 2 │ 4 │
└───────┴───┴───┴───┴───┘
          ▲               ▲
        base           answer

dp[1] = dp[0]                       = 1
dp[2] = dp[1] + dp[0]               = 2
dp[3] = dp[2] + dp[1] + dp[0]       = 4   ✓ sample
dp[4] = 8,  dp[5] = 16,  dp[6] = 32
dp[7] = 32+16+8+4+2+1               = 63  (not 64)
```

**Read it as:** while `i < 7` the window is clipped by the left edge
and the counts are exactly `2^(i-1)`; at `i = 7` the six-face limit
finally bites and growth drops from 2 to `ρ ≈ 1.9836`.

**The steps.**

1. Allocate `int[] dp` of size `n + 1`. At `n = 10⁶` that is 4 MB,
   comfortably inside 512 MB.
2. Set `dp[0] = 1`.
3. For `i = 1 .. n`, sum `dp[i-d]` for `d = 1..6` while `d ≤ i`,
   accumulating in a `long`, then store `dp[i] = (int)(sum % MOD)`.
4. Print `dp[n]`.

**Invariant.** Before iteration `i`, every cell `dp[0..i-1]` already
holds its final value reduced mod `10⁹ + 7`; the loop only ever reads
to the left of the cursor.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int[] dp = new int[n + 1];
        dp[0] = 1;                       // empty sequence

        for (int i = 1; i <= n; i++) {
            long s = 0;                  // long: 6 * MOD > int
            for (int d = 1; d <= 6 && d <= i; d++) {
                s += dp[i - d];
            }
            dp[i] = (int) (s % MOD);     // one reduction per cell
        }

        System.out.println(dp[n]);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Naive recursion | `O(1.98ⁿ)` | `O(n)` stack | **TLE** past `n ≈ 35` |
| Memoised recursion | `O(6n)` | `O(n)` stack | **Stack overflow** |
| Bottom-up array | `O(6n)` | `O(n)` | **Accepted**, ~6·10⁶ ops |
| Matrix power | `O(6³ log n)` | `O(1)` | Overkill here, see §8 |

---

## 7. Gotchas

- **`dp[0] = 1`, never `0`.** With `dp[0] = 0` every cell stays zero
  and you print `0` on every test. The base case is the entire content
  of this DP; the loop is bookkeeping.
- **Accumulate in a `long`.** Six values up to `10⁹ + 6` sum to
  `6·10⁹`, overflowing `int` (`2.1·10⁹`) into a negative `dp[i]`.
  Toolkit trap 3; the `int` alternative is a subtract after each add.
- **Guard `d ≤ i`.** Without it `dp[i - d]` throws
  `ArrayIndexOutOfBoundsException` at `i = 1..5`.
- **This is the ordered count.** If you write the loops as
  `for (coin) for (sum)` you silently solve a *different* problem and
  get 1 instead of 4 on the sample. The die loop must be **inside**.
- **`n = 1` must print `1`** — the smallest input exercises the
  clipping. Test it before submitting.
- **Do not recurse.** Even memoised, depth `10⁶` overflows the JVM
  stack. Bottom-up is not a stylistic preference here.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can say *why* classing
  by the last throw is both exhaustive and non-overlapping: "every
  sequence has exactly one last element, and it is one of six values".
  Disjointness is the half people forget to state.
- **The follow-up they ask next.** "Now order does not matter." That
  is Coin Combinations II: swap the nesting to `for (coin) for (sum)`
  so each coin type is committed once, in a fixed order. Explaining
  that swap is the real test of DP understanding.
- **The scaling follow-up.** "Now `n ≤ 10¹⁸`." The recurrence is
  linear with constant coefficients, so build the `6×6` companion
  matrix and binary-exponentiate it: `O(6³ log n) ≈ 216 · 60` mults.
  Recognising a linear recurrence as a matrix power is the standard
  bridge from DP to `O(log n)`.
- **Where the pattern transfers.** Combination Sum IV (LC 377) is this
  DP with an arbitrary coin set; Climbing Stairs (LC 70) is the
  `{1,2}` special case. Seeing all three as one template is the point.
