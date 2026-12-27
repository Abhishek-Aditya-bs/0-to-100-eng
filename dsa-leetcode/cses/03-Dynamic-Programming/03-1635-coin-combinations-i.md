# 03. Coin Combinations I

> **CSES 1635** · [Task page](https://cses.fi/problemset/task/1635)
> **Difficulty** ★★☆☆☆ · **Pattern** Unbounded coin change, ordered
> **LeetCode cousin** Combination Sum IV (LC 377) — same DP, and LC
> makes the same ordered-vs-unordered warning
> **Harness** BufferedReader is fine

---

## 1. The problem

With `n` coin denominations in unlimited supply, count the ways to
form the sum `x`. Two ways are different if the **sequence** of coins
differs, so `2 + 3` and `3 + 2` are two ways. Print the count modulo
`10⁹ + 7`.

**Input.** Line 1: `n` and `x`. Line 2: the `n` distinct coin values.

**Output.** One integer: the number of ordered ways, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` (coin types) | `1 ≤ n ≤ 100` |
| `x` (target sum) | `1 ≤ x ≤ 10⁶` |
| `cᵢ` (coin value) | `1 ≤ cᵢ ≤ 10⁶` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
3 9
2 3 5

Output
8
```

The eight sequences are the three orderings of `{2,2,5}`, the four
orderings of `{2,2,2,3}`, and `3+3+3`. Only three *multisets* exist —
that difference is the whole point of this problem versus the next one.

---

## 2. What is really being asked

**This is problem 01 with a general coin set.** Dice Combinations was
this DP frozen at `{1,…,6}`. Here the coins are input and the answer
is still "count the ordered ways", so the recurrence is identical:
classify by the last coin laid down.

**Ordered means the recurrence is safe.** Every sequence has exactly
one final coin, one of the `n` denominations, so the sequences
reaching `s` split into `n` groups — "ending in `c₁`", … , "ending in
`cₙ`" — exhaustive and pairwise disjoint. That is the licence to add.

**The pair 1635 / 1636 is a single lesson.** Same input, same coins,
same sum, two different answers: 8 here, 3 in Coin Combinations II.
The code differs by which loop is outer. Learn the two orderings as a
matched pair or you will forever guess:

```
sum outer, coin inner  ⇒ ORDERED   (sequences)  → 1635
coin outer, sum inner  ⇒ UNORDERED (multisets)  → 1636
```

**Read it as:** if the sum loop is the outer one, every coin is free to
appear at any position, so permutations are counted separately; if the
coin loop is outer you finish with coin `c₁` before ever touching `c₂`,
which pins a canonical order and collapses permutations into one.

---

## 3. Brute force

**The honest first idea.** Recurse over the remaining sum, branching
on which coin comes next, counting the leaves that land on zero:
`f(0) = 1`, `f(s) = Σ f(s - c)` over coins `c ≤ s`. The recurrence is
already right; the implementation walks the answer one sequence at a
time, and the answer is astronomically large.

**Cost.** Time `O(answer)`, space `O(x / c_min)` stack.

```
coins {2,3,5}, x = 9    ⇒  8 leaves          (fine)
coins {2,3,5}, x = 60   ⇒  ~1.2 × 10⁹ leaves
coins {1..100}, x = 10⁶ ⇒  far past 10^300000
Java ≈ 10⁸ ops/s        ⇒  x = 60 already needs ~12 s
```

**Read it as:** the recursion does one unit of work per sequence it
counts, so its runtime is the size of the number it prints. Any
problem whose answer needs a modulus to be printable cannot be solved
by enumeration — that is a reliable tell.

- `c_min` — the smallest coin, which sets the recursion depth
- the modulus in the output spec is the hint: you are asked for a
  residue because the true count fits nowhere

**The fix is the standard one.** There are only `x + 1` distinct
arguments to `f`, so memoise — and since `f(10⁶)` recurses a million
frames past the ~512 kB stack (trap 5), do it bottom-up.

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[s] = number of ordered coin sequences
                   summing to exactly s, mod 1e9+7
transition dp[s] = sum over coins c <= s of dp[s-c]
base       dp[0] = 1        (the empty sequence)
answer     dp[x]
order      s ascending, 1 -> x, coins inner
```

**Read it as:** each way to reach `s` is a way to reach `s - c` with a
coin `c` appended, so add up what every coin can be appended to.

- `dp[0] = 1` seeds the whole table; with `0` everything stays `0`
- the coin loop is **inside** the sum loop — that nesting is what
  makes this the ordered count

**The fan-in at one cell** — coins `{2,3,5}` reaching `s = 9`:

```
   dp[4] ──(+5)──┐
   dp[6] ──(+3)──┼──▶  dp[9] = dp[4] + dp[6] + dp[7]
   dp[7] ──(+2)──┘            =  1   +  2   +  5  = 8

 every arrow is "append this coin last";
 the three sources are disjoint because the
 last coin of a sequence is unique
```

**The table for the sample** — coins `{2,3,5}`, `x = 9`:

```
 s     │ 0  1  2  3  4  5  6  7  8  9
───────┼──────────────────────────────
 dp[s] │ 1  0  1  1  1  3  2  5  6  8
       ▲                            ▲
     base                        answer

dp[1] = 0   no coin is <= 1
dp[5] = dp[3] + dp[2] + dp[0] = 1 + 1 + 1 = 3
dp[9] = dp[7] + dp[6] + dp[4] = 5 + 2 + 1 = 8   ✓
```

**Read it as:** `dp[5] = 3` counts `2+3`, `3+2` and `5` — already the
ordered flavour, since `2+3` and `3+2` are both there. Coin
Combinations II would print `2` for that cell.

**The steps.**

1. Allocate `int[x+1]`, set `dp[0] = 1`.
2. For `s = 1 .. x`: accumulate `dp[s-c]` over every coin `c ≤ s` in a
   `long`, then store `dp[s] = (int)(acc % MOD)`.
3. Print `dp[x]`.

**Invariant.** When the loop reaches `s`, every cell to its left is
the final ordered count for that sum, already reduced mod `10⁹ + 7`.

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
        int x = Integer.parseInt(st.nextToken());

        int[] coins = new int[n];
        st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++) {
            coins[i] = Integer.parseInt(st.nextToken());
        }

        int[] dp = new int[x + 1];
        dp[0] = 1;                    // empty sequence

        // sum OUTER, coin INNER -> ordered count
        for (int s = 1; s <= x; s++) {
            long acc = 0;             // <= 100 * (1e9) < 2^63
            for (int i = 0; i < n; i++) {
                int c = coins[i];
                if (c <= s) acc += dp[s - c];
            }
            dp[s] = (int) (acc % MOD);
        }

        System.out.println(dp[x]);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate sequences | `O(answer)` | `O(x)` | **TLE** past `x ≈ 50` |
| Memoised recursion | `O(n·x)` | `O(x)` | **Stack overflow** |
| Bottom-up, sum outer | `O(n·x)` | `O(x)` | **Accepted**, `10⁸` steps |

---

## 7. Gotchas

- **`dp[0] = 1`.** The empty sequence is one way to make zero. With
  `dp[0] = 0` every cell is zero and you print `0` on every test.
- **Accumulate in a `long`.** Up to 100 terms, each below `10⁹ + 7`,
  sum to `10¹¹` — 47× past `Integer.MAX_VALUE`. Toolkit trap 3.
  Reducing only once per cell is also faster than 100 `%` operations.
- **Loop order is correctness here, not performance.** Swapping to
  coin-outer silently computes Coin Combinations II and prints `3`
  instead of `8` on the sample. Run the sample before submitting;
  it is specifically built to separate the two.
- **Guard `c ≤ s`.** Coins can exceed `x`, so an unguarded
  `dp[s - c]` is an `ArrayIndexOutOfBoundsException` on test 1.
- **Unreachable sums are `0`, not an error.** With coins `{2}` and
  `x = 9` the answer is `0` — no `-1` here, unlike problem 02.
- **Do not `%` a negative.** Nothing goes negative here — but add a
  subtraction (inclusion-exclusion variants) and you need toolkit
  §6's `sub`, since Java's `%` keeps the dividend's sign.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you *ask* whether order
  matters before writing a line. It is the one clarifying question
  that separates the two problems, and asking it unprompted reads as
  seniority.
- **The follow-up they ask next.** "Print one valid combination too."
  Store, per cell, any coin that contributed, and walk back from `x`.
  Counting and reconstruction share the table; only the walk differs.
- **The complexity follow-up.** "`x ≤ 10⁹`, `n ≤ 5`, coins tiny." Then
  `O(n·x)` is dead and this becomes a linear recurrence of order
  `max(c)` — build the companion matrix and binary-exponentiate it,
  `O(c³ log x)`. Same jump as in problem 01.
- **Where the pattern transfers.** Combination Sum IV (LC 377) is
  this problem verbatim. Have an answer ready for its follow-up,
  "what if negatives are allowed?" — the state space stops being
  well-founded and you must cap the length.
