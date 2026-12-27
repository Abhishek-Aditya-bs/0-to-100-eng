# 04. Coin Combinations II

> **CSES 1636** · [Task page](https://cses.fi/problemset/task/1636)
> **Difficulty** ★★★☆☆ · **Pattern** Unbounded knapsack, unordered
> **LeetCode cousin** Coin Change II (LC 518) — identical, with
> `amount ≤ 5000` instead of `10⁶`
> **Harness** BufferedReader is fine

---

## 1. The problem

Same setup as the previous problem — `n` denominations, unlimited
supply, target sum `x` — but now two ways are the same if they use the
same **multiset** of coins. `2 + 3` and `3 + 2` are one way, not two.
Print the count modulo `10⁹ + 7`.

**Input.** Line 1: `n` and `x`. Line 2: the `n` distinct coin values.

**Output.** One integer: the number of unordered ways, mod `10⁹ + 7`.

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
3
```

The three multisets are `{2,2,5}`, `{3,3,3}` and `{2,2,2,3}`. The
input is byte-for-byte the input of problem 03, which answered `8` —
CSES is making the point as loudly as it can.

---

## 2. What is really being asked

**Count multisets, not sequences.** The object changed even though
the story did not. Problem 03 counted compositions; this one counts
*partitions of `x` into parts from the coin set*. The answer here is
always `≤` the answer there — permutations get folded together.

**The fix is to impose a canonical order.** The old recurrence fails
because "what was the last coin?" partitions nothing — a multiset has
no last coin. So invent one: coins must be committed in a fixed order,
`c₁` first, then `c₂`. Every multiset then has exactly one legal build
sequence, and counting those counts multisets.

**That decision is spelled as a loop nesting.** Put the coin loop
outside. While the sum loop sweeps for coin `c₁`, no later coin has
been introduced yet, so nothing can interleave. A two-dimensional
table makes it obvious, and the one-dimensional code is just that
table with the rows overwritten in place:

```
dp[i][s] = ways to make s using only coins c1..ci
         = dp[i-1][s]        (use no more of coin ci)
         + dp[i][s - ci]     (use one more of coin ci)
```

**Read it as:** at each coin you either stop taking it and drop to the
previous row, or take one more and stay on the same row at a smaller
sum. The two branches are disjoint and cover everything.

- `dp[i][s - ci]` reads the **current** row — that is what makes the
  coin unbounded; a 0/1 knapsack would read `dp[i-1][s - ci]`

---

## 3. Brute force

**The honest first idea, and the buggy fix.** Enumerate sequences as
in problem 03, then divide out the permutations. It fails at once:
`{2,2,5}` has 3 arrangements and `{2,2,2,3}` has 4, so there is no
single divisor. The correction needs a multinomial per multiset —
i.e. enumerating the multisets, the thing you were avoiding.

**The honest brute force, then.** Enumerate multisets directly: try
every count `k₁ ≥ 0` for coin `c₁`, every `k₂ ≥ 0` for `c₂`, and so
on, keeping those with `Σ kᵢcᵢ = x`.

**Cost.** Time `O(Π (x/cᵢ + 1))`, space `O(n)`.

```
coins {2,3,5}, x = 9
   ⇒ (9/2+1)(9/3+1)(9/5+1) = 5 · 4 · 2 = 40 tuples
coins {1..100}, x = 10⁶
   ⇒ (10⁶+1)(5·10⁵+1)··· ≈ 10^400 tuples
Java ≈ 10⁸ ops/s ⇒ not finishing this century
```

**Read it as:** the search space is the product over coins of "how many
of this coin could I take", which multiplies out catastrophically. The
DP collapses that product into a sum: `n · x` instead of `Π (x/cᵢ)`.

- `Π` (capital pi) — a product over the coins, as `Σ` is a sum
- the structure it ignores: two tuples with the same running sum are
  interchangeable from then on

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[s] = ways to make s from the coins
                   processed so far, order ignored
transition on coin c, for s ascending:
             dp[s] = dp[s] + dp[s - c]
base       dp[0] = 1        (the empty multiset)
answer     dp[x]
order      coins OUTER, sum ascending INNER
```

**Read it as:** processing coin `c` upgrades the table from "ways
without `c`" to "ways with any number of `c`", and it does so in one
forward sweep because `dp[s - c]` on the left has already been
upgraded — so taking two, three, four copies of `c` is free.

- ascending sweep ⇒ unbounded (a coin may be reused)
- descending sweep ⇒ 0/1 (each item used at most once) — that is
  exactly the flip used in problem 07, Book Shop

**The table, one row per coin** — `{2,3,5}`, `x = 9`:

```
   s:      0  1  2  3  4  5  6  7  8  9
 ────────┼────────────────────────────────
 start   │ 1  0  0  0  0  0  0  0  0  0
 + c=2   │ 1  0  1  0  1  0  1  0  1  0
 + c=3   │ 1  0  1  1  1  1  2  1  2  2
 + c=5   │ 1  0  1  1  1  2  2  2  3  3
                                       ▲
                                    answer

 row "+c=2": only even sums are reachable, one way each
 row "+c=3": dp[6] = 2 is {2,2,2} and {3,3}
 row "+c=5": dp[9] = 2 + dp[4] = 2 + 1 = 3            ✓
```

**Read it as:** each row is a complete answer for a smaller coin set,
so you can sanity-check halfway through: after row `c=2` the table
says "sums of 2s", after `c=3` "sums of 2s and 3s".

**Why the same numbers give 8 in problem 03.** There `dp[9]` pulled
from `dp[7]`, `dp[6]`, `dp[4]` in one step, letting a 5 be inserted
before a 2 as well as after. Here the 5 is only ever appended after
the 2-and-3 phase, so each multiset is built exactly once.

**The steps.** Allocate `int[x+1]` with `dp[0] = 1`; for each coin `c`
sweep `s = c … x` doing `dp[s] += dp[s-c]`, subtracting `MOD` when it
is reached; print `dp[x]`.

**Invariant.** After the sweep for coin `cᵢ`, `dp[s]` equals the number
of multisets drawn from `{c₁ … cᵢ}` that sum to `s`, for every `s`.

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
        dp[0] = 1;                    // empty multiset

        // coin OUTER, sum ASCENDING -> unordered, unbounded
        for (int i = 0; i < n; i++) {
            int c = coins[i];
            for (int s = c; s <= x; s++) {
                int v = dp[s] + dp[s - c];   // < 2^31, safe
                dp[s] = v >= MOD ? v - MOD : v;
            }
        }

        System.out.println(dp[x]);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate multisets | `O(Π(x/cᵢ))` | `O(n)` | **TLE** at any real size |
| 2D table | `O(n·x)` | `O(n·x)` | **MLE**: `10⁸` ints = 400 MB |
| 1D rolling array | `O(n·x)` | `O(x)` | **Accepted**, 4 MB |

The 2D-to-1D compression is not a micro-optimisation here — the
honest 2D table does not fit in 512 MB.

---

## 7. Gotchas

- **Coin loop outside, always.** Inside, you compute problem 03 and
  print `8` on the sample instead of `3`. This is the single most
  common wrong submission on CSES.
- **Sweep ascending.** Descending turns unbounded into 0/1 and
  answers `1` on the sample (only `{2,2,5}` survives). Direction and
  nesting are two independent switches; know what each one buys.
- **`dp[s] + dp[s-c]` cannot overflow `int`.** Both are under
  `MOD ≈ 10⁹`, so the sum is under `2.1·10⁹` — barely inside
  `Integer.MAX_VALUE = 2.147·10⁹`. The conditional subtract is safe
  *and* faster than `%`. Recheck this if you change `MOD`.
- **`dp[0] = 1`**, and **start the inner loop at `s = c`** so a coin
  larger than `x` simply skips. An unreachable `x` answers `0`, never
  `-1`.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can explain *why* the
  loop swap changes the answer, not just that it does. The winning
  sentence: "the outer loop fixes a canonical order of commitment, so
  each multiset has exactly one build sequence."
- **The follow-up they ask next.** "Now each coin may be used at most
  once." Sweep the sum **backwards** — see problem 07. Interviewers
  love this pair because two one-character edits span four distinct
  problems.
- **The memory follow-up.** "Why not keep the 2D table?" `100 × 10⁶`
  ints is 400 MB against a 512 MB limit, and the recurrence reads
  only rows `i` and `i-1`. Spotting a *rolling* DP is a standard
  senior checkpoint.
- **Where the pattern transfers.** Coin Change II (LC 518) is this
  verbatim, and the same canonical-order trick counts integer
  partitions.
