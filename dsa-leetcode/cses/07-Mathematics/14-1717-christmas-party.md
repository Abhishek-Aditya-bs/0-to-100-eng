# 14. Christmas Party

> **CSES 1717** · [Task page](https://cses.fi/problemset/task/1717)
> **Difficulty** ★★★★☆ · **Pattern** Derangements, inclusion-exclusion
> **LeetCode cousin** Find the Derangement of An Array — LC 634
> **Harness** BufferedReader is fine

## 1. The problem

`n` children each bring one gift to a party. The gifts are
redistributed so that **every child receives a gift brought by someone
else** — nobody goes home with their own. Count the ways.

**Input.** One line: the integer `n`.
**Output.** The number of valid distributions, modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4

Output:
9
```

Of the `4! = 24` ways to hand out four gifts, `15` leave at least one
child holding their own, so `9` survive. The `9` are the permutations
of `1234` with no number in its own place: `2143 2341 2413 3142 3412
3421 4123 4312 4321`.

## 2. What is really being asked

**Count the permutations with no fixed point.** A distribution is a
permutation `π` of `1…n`, where `π(i)` is the child whose gift `i`
receives. "Nobody gets their own gift" is exactly `π(i) ≠ i` for all
`i`. Such a permutation is called a **derangement**, written `D(n)`.

**"No `i` satisfies a property" is the inclusion-exclusion shape.**
Counting the permutations that avoid *all* `n` bad events is the
textbook trigger: count everything, subtract each bad event, add back
the double-counted overlaps.

**Almost every gift exchange is a derangement.** `D(n)/n! → 1/e ≈
0.3679`, and it converges fast — `D(4)/4! = 9/24 = 0.375` is already
within two percent. Handy as a mental sanity check on your output.

- `π` (pi) — a permutation, here the "who gets whose gift" map
- `e` — Euler's number, `2.71828…`

## 3. Brute force

**The honest first idea.** Generate all `n!` permutations, throw away
any with `π(i) = i`, count the rest. It is the definition, executed.

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
n = 12   ⇒  12! ≈ 4.8·10⁸ permutations × 12 checks = 6·10⁹
Java does ~10⁸ simple ops/s  ⇒  ~60 s  ⇒  TLE at n = 12
n = 10⁶  ⇒  the answer alone has ~5.5 million digits
```

**The middling idea is a DP that also dies.** `dp[i][j]` = ways to
place the first `i` gifts leaving `j` children still unserved, filled
with a two-way transition. Correct, `O(n²)`, and at `n = 10⁶` that is
`10¹²` cells — a thousand times over budget.

**The shape of the answer settles it.** You need an `O(n)` recurrence
or a closed form, and nothing with a `n²` in it will do.

## 4. Optimal approach

**Step 1 — inclusion-exclusion, to derive rather than recall.** Let
`A_i` be the set of permutations with `π(i) = i` (child `i` gets their
own gift). We want the permutations in none of the `A_i`.

Fixing `k` specific children leaves the other `n − k` free, so any
intersection of `k` of these sets has size `(n − k)!`, and there are
`C(n, k)` ways to choose which `k`. Inclusion-exclusion gives

```
D(n) = Σ  (−1)^k · C(n, k) · (n − k)!
      k=0..n
```

**Read it as:** start from all `n!` permutations, subtract those
fixing one child, add back those fixing two (subtracted twice), and
alternate down to `k = n`.

- `C(n, k)` — choose which `k` children are fixed
- `(n − k)!` — the remaining children permute freely, fixed points
  included; that overlap is what the alternating sign repairs

**Worked numeric example — `n = 4`:**

```
┌───┬────────┬────────┬──────┬─────────┐
│ k │ C(4,k) │ (4−k)! │ sign │ term    │
├───┼────────┼────────┼──────┼─────────┤
│ 0 │   1    │   24   │  +   │  +24    │
│ 1 │   4    │    6   │  −   │  −24    │
│ 2 │   6    │    2   │  +   │  +12    │
│ 3 │   4    │    1   │  −   │   −4    │
│ 4 │   1    │    1   │  +   │   +1    │
└───┴────────┴────────┴──────┴─────────┘
                          total =  9
```

Nine, matching the sample. Expanding `C(n,k)(n−k)! = n!/k!` also gives
the famous form `D(n) = n! · Σ (−1)ᵏ/k!`, which is the truncated
series for `n!/e`.

**Step 2 — the recurrence, which is what we actually code.** The sum
above is `O(n)` too, but the recurrence needs no factorials and no
inverses. Ask where child 1's gift goes — say to child `i`, and there
are `n − 1` choices:

```
┌────────────────────────────────────────────────────┐
│ gift of child 1 goes to child i   (n−1 choices)    │
├────────────────────────────────────────────────────┤
│ case A: child i's gift goes back to child 1        │
│   1 and i form a closed swap and drop out          │
│   the other n−2 children are a fresh derangement   │
│                                     → D(n−2)       │
├────────────────────────────────────────────────────┤
│ case B: child i's gift does NOT go to child 1      │
│   child i is now simply forbidden from slot 1      │
│   so n−1 children each have exactly one forbidden  │
│   slot — a derangement of n−1 items                │
│                                     → D(n−1)       │
└────────────────────────────────────────────────────┘

D(n) = (n − 1) · ( D(n−1) + D(n−2) )
```

**Read it as:** pick the recipient (`n − 1` ways), then either close
the 2-cycle or relabel one forbidden slot; the two cases are disjoint
and cover everything.

Base cases `D(0) = 1` (the empty permutation is vacuously deranged)
and `D(1) = 0`. Then `D(2) = 1·(0+1) = 1`, `D(3) = 2·(1+0) = 2`,
`D(4) = 3·(2+1) = 9` ✓.

**Invariant.** Entering iteration `i`, `prev1 = D(i−1)` and
`prev2 = D(i−2)`, both already reduced mod `p`; the loop never holds
more than two values, so the whole solve is `O(1)` space.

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

        long prev2 = 1;   // D(0)
        long prev1 = 0;   // D(1)
        for (int i = 2; i <= n; i++) {
            // (i-1) is int, the right side is long -> widened
            long cur = (i - 1) * ((prev1 + prev2) % MOD) % MOD;
            prev2 = prev1;
            prev1 = cur;
        }
        System.out.println(prev1);   // n >= 1, so D(n) = prev1
    }
}
```

No array, no factorials, no modular inverse — `10⁶` iterations of one
add and two multiplies. The whole program is the recurrence.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Enumerate permutations | `O(n! · n)` | `O(n)` | dead past n ≈ 11 |
| Unserved-count DP | `O(n²)` | `O(n)` | 10¹² cells, TLE |
| Inclusion-exclusion sum | `O(n)` | `O(n)` | needs a fact table |
| Two-term recurrence | `O(n)` | `O(1)` | 3·10⁶ ops, ~10 ms |

The inclusion-exclusion sum is the same asymptotic class but needs
`fact` and `invFact` arrays (16 MB) to evaluate `n!/k!` mod `p`. The
recurrence needs neither.

## 7. Gotchas

- **`(prev1 + prev2)` must be reduced before the multiply.** Both are
  under `10⁹+7`, so the sum reaches `2·10⁹` — still fine in a `long`,
  but multiplying by `i−1 ≈ 10⁶` without reducing first gives
  `2·10¹⁵`, and stacking another would blow past `9.2·10¹⁸`. Reduce
  inside the parentheses and the bound is `10⁶ · 10⁹ = 10¹⁵`, safe.
- **`D(0) = 1`, not `0`.** The empty permutation has no fixed point,
  so it is a derangement. Setting it to `0` collapses everything to
  `0` from `D(2)` onward.
- **`n = 1` must print `0`.** The loop body never runs and `prev1` is
  already `0`. Verify it instead of assuming it — a solution that
  starts the loop at `i = 1` prints `0` for every `n`.
- **The alternative recurrence `D(n) = n·D(n−1) + (−1)ⁿ` needs
  `sub`.** For odd `n` the `−1` makes the value negative, and Java's
  `%` keeps the sign of the dividend, so you must add `MOD` back — the
  `sub` helper in `00-Java-Toolkit.md` §6 exists for exactly this.
- **Do not build a `long[n+1]`.** It works and costs 8 MB, but two
  rolling variables are strictly better and the interviewer will ask.

## 8. Interview angle

- **What is probed:** can you recognise "none of these `n` bad things
  happen" as inclusion-exclusion, and then *derive* the count rather
  than reciting `!n`? Stating `|A_i ∩ A_j| = (n−2)!` unprompted is the
  signal.
- **The follow-up:** "how many permutations have exactly `k` fixed
  points?" Answer: `C(n, k) · D(n − k)` — choose who is fixed, derange
  the rest. It is a one-line extension and they will ask for it.
- **The second follow-up:** "what fraction of permutations are
  derangements as `n → ∞`?" `1/e`. Knowing that the alternating sum is
  the Taylor series of `e⁻¹` shows you understand the formula rather
  than the recurrence.
- **Transfers to:** LC 634 (Find the Derangement of An Array) is
  literally this; the inclusion-exclusion habit transfers to LC 1359
  (Count All Valid Pickup and Delivery Options) and every "count
  arrangements avoiding a forbidden set" problem.
