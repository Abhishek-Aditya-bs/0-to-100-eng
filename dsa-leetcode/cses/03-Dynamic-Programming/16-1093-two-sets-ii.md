# 16. Two Sets II

> **CSES 1093** · [Task page](https://cses.fi/problemset/task/1093)
> **Difficulty** ★★★★☆ · **Pattern** Counting knapsack + double-count fix
> **LeetCode cousin** Partition Equal Subset Sum — LC 416 (count version)
> **Harness** BufferedReader is fine

## 1. The problem

Count the ways to split the numbers `1, 2, …, n` into **two sets of
equal sum**. The two sets are unlabelled, so a split and its mirror
image are the same way. Print the count modulo `10⁹ + 7`.

**Input.** The only input line has one integer `n`.

**Output.** One integer: the number of ways, modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| Total `1+…+n` | at most `125 250` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
7

Output:
4
```

`1+…+7 = 28`, so each side must total `14`. The four splits are
`{1,3,4,6}|{2,5,7}`, `{1,2,4,7}|{3,5,6}`, `{1,2,5,6}|{3,4,7}` and
`{1,6,7}|{2,3,4,5}`.

## 2. What is really being asked

**Name the classic: 0/1 knapsack, count variant.** Problem 14 (Money
Sums) asked *whether* a sum is reachable; this asks *in how many ways*
— same items-once-each loop, with `OR` replaced by `+` under a
modulus. The items are the fixed values `1..n`, which is the only
cosmetic difference.

**First, a parity gate.** The total is `n(n+1)/2`. If it is odd the
two halves cannot be equal and the answer is `0` — this happens
whenever `n ≡ 1` or `2 (mod 4)`.

**Then, the unlabelled-sets trap.** Counting subsets that sum to
`total/2` counts every split **twice**: once as the subset and once as
its complement. The answer needs that factor removed, and dividing by
two under a modulus is not a plain `/ 2`.

**The clean fix is to break the symmetry instead of repairing it.**
Pin the number `n` to the first set. Now every split is generated
exactly once — by the subset of `{1, …, n−1}` that joins `n` — so no
division is ever needed, and the target simply drops to
`total/2 − n`.

## 3. Brute force

**The honest first idea.** Enumerate every subset of `{1, …, n}`, sum
it, count the ones hitting `total/2`, divide by 2.

**Cost.** Time `O(2ⁿ · n)`, space `O(1)`.

```
n = 500  ⇒  2⁵⁰⁰ ≈ 3·10¹⁵⁰ subsets
n = 30   ⇒  2³⁰ · 30 ≈ 3·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~300 s at n = 30  ⇒  TLE
```

**Meet in the middle** would push it to `2^(n/2) = 2²⁵⁰` — still
hopeless, which is the tell that the intended solution is not subset
enumeration at all.

**The collapse.** Two subsets with the same sum are interchangeable
for everything that follows, so the state is not the subset but the
running sum: at most `62 626` values. That is the knapsack table.

## 4. Optimal approach

**The pinning trick, drawn:**

```
  numbers 1 .. n                   total = n(n+1)/2
  ┌──────────────────────────────────────────────┐
  │  set A  (contains n, pinned)   │   set B     │
  │  sum = total/2                 │ sum = total/2│
  └──────────────────────────────────────────────┘

  choose S ⊆ {1 .. n-1} with sum(S) = total/2 − n
  A = S ∪ {n}       B = everything else
```

**Read it as:** every equal split has `n` on exactly one side; call
that side A, and the split is determined by the rest of A.

- `S` — the part of set A other than the pinned `n`
- each split ↔ exactly one `S`, so the count is exact, not halved

### The DP, stated exactly

```
state      dp[s] = number of subsets of the items processed so far
                   that sum to exactly s   (mod 10⁹ + 7)

transition for item c = 1 .. n-1, for s descending:
               dp[s] = (dp[s] + dp[s - c]) mod (10⁹ + 7)

base       dp[0] = 1   (the empty subset), dp[s>0] = 0

answer     dp[target],  target = n(n+1)/4 − n
           (and 0 immediately if n(n+1)/2 is odd)

order      items ascending 1 → n-1 (any order works);
           s DESCENDING target → c, so each item is used once
```

**Read it as:** each new item either sits out (`dp[s]` unchanged) or
joins a subset that already summed to `s − c`.

- `dp[s - c]` — subsets one item short of `s`, before this item exists
- descending `s` — the 0/1 discipline from problem 14; ascending would
  let one number be used repeatedly

**Invariant.** After item `c` is folded in, `dp[s]` counts exactly the
subsets of `{1, …, c}` summing to `s`, every one of them once.

### The table for the sample, `n = 7`

`total = 28`, `half = 14`, pinned `7`, so `target = 7` and the items
are `1..6`:

```
  sum s      0  1  2  3  4  5  6  7
  start      1  0  0  0  0  0  0  0
  + item 1   1  1  0  0  0  0  0  0
  + item 2   1  1  1  1  0  0  0  0
  + item 3   1  1  1  2  1  1  1  0
  + item 4   1  1  1  2  2  2  2  2
  + item 5   1  1  1  2  2  3  3  3
  + item 6   1  1  1  2  2  3  4 [4]  ← dp[7] = 4
```

The four subsets counted in `dp[7]` are `{1,6}`, `{2,5}`, `{3,4}` and
`{1,2,4}` — add the pinned `7` to each and you get the four splits
listed in section 1.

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

        int total = n * (n + 1) / 2;       // <= 125 250, fits int
        if ((total & 1) == 1) {            // odd total: impossible
            System.out.println(0);
            return;
        }

        int target = total / 2 - n;        // n is pinned to set A
        long[] dp = new long[target + 1];
        dp[0] = 1;
        for (int c = 1; c <= n - 1; c++) {
            for (int s = target; s >= c; s--) {   // DOWNWARDS: 0/1
                dp[s] = (dp[s] + dp[s - c]) % MOD;
            }
        }
        System.out.println(dp[target]);
    }
}
```

`dp` is `long[]` so the addition never overflows before the modulo;
at `n = 500` that is `62 126` entries, half a megabyte. When the total is
even, `n ≥ 3` always holds, so `target ≥ 0` — no guard is needed.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 500 |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ · n)` | `O(1)` | Dies past n ≈ 30 |
| Meet in the middle | `O(2^(n/2))` | `O(2^(n/2))` | Still hopeless |
| Counting knapsack | `O(n·T) = O(n³)` | `O(T)` | Accepted, 3·10⁷ |

`T = n(n+1)/4 ≈ 6.3·10⁴` is the target, so the work is
`n · T ≈ 3·10⁷` modular additions — about a quarter of the 1-second
budget in Java.

## 7. Gotchas

- **The parity gate comes first.** For `n ≡ 1, 2 (mod 4)` the total is
  odd; without the early return `total / 2` silently rounds down and
  the DP happily counts subsets of a target that means nothing.
- **Do not divide by 2 with `/ 2`.** If you count subsets summing to
  `total/2` over all of `1..n`, the result is twice the answer *before*
  the modulo, and after it `x / 2` is meaningless. Either pin `n` as
  here, or multiply by `inv(2) = power(2, MOD-2, MOD)` from
  00-Java-Toolkit.md §6.
- **Descending inner loop.** Ascending makes each number reusable and
  overcounts badly — for `n = 7` it prints `14` instead of `4`.
- **Reduce inside the loop, not at the end.** `dp[s] + dp[s-c]` stays
  below `2·10⁹`, which fits a `long` but not an `int`; with `int[]` and
  a single modulo at the end the values wrap long before that.
- **`n = 1` must print `0`,** not crash. The parity gate returns
  before `target = −1` can size an array.

## 8. Interview angle

- **What is probed:** the double-count. Most candidates produce the
  right knapsack and then hand-wave the factor of two; saying "I will
  pin the largest element to one side so each split is generated once"
  is the answer interviewers want, because it generalises.
- **The follow-up:** "now the numbers are arbitrary, with duplicates."
  Pinning still works — pin any one element — but equal values make
  the two sets distinguishable in fewer ways, so you must be precise
  about what "the same split" means.
- **The second follow-up:** "split into `k` sets of equal sum." The DP
  state becomes a tuple of partial sums (or a bitmask over items for
  small `n`), and the problem jumps from knapsack to bitmask DP —
  LC 698 territory.
- **Transfers to:** LC 416 (Partition Equal Subset Sum), LC 494
  (Target Sum — the same counting knapsack with signs), LC 698
  (Partition to K Equal Sum Subsets).
