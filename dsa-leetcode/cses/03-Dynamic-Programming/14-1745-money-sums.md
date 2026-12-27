# 14. Money Sums

> **CSES 1745** · [Task page](https://cses.fi/problemset/task/1745)
> **Difficulty** ★★★☆☆ · **Pattern** 0/1 subset-sum reachability
> **LeetCode cousin** Partition Equal Subset Sum — LC 416
> **Harness** BufferedReader is fine

## 1. The problem

You have `n` coins with given values. Report **every distinct sum**
you can form by choosing some subset of them — each coin may be used
at most once, and the empty subset (sum `0`) does not count.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`, the values.

**Output.** Line 1: `k`, the number of distinct achievable sums.
Line 2: those `k` sums in ascending order.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 100` |
| `xᵢ` | `1 ≤ xᵢ ≤ 1000` |
| Largest possible sum | `100 · 1000 = 100 000` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4
4 2 5 2

Output:
9
2 4 5 6 7 8 9 11 13
```

The two `2`-coins are separate coins, so `2 + 2 = 4` is reachable even
though `4` also comes from the single `4`-coin — but it is counted
once. `1`, `3`, `10` and `12` cannot be made at all.

## 2. What is really being asked

**This is subset-sum, asked for every target at once.** The usual
phrasing — "can you hit exactly `T`?" — is one query; here the answer
is the full reachable set. Conveniently, the standard DP computes all
targets simultaneously, so this is cheaper than it sounds.

**Name the classic:** 0/1 knapsack, **reachability** variant. Not
count (how many subsets), not maximise (largest sum ≤ capacity) —
just a boolean "is this sum achievable". And **0/1, not unbounded**:
each coin is a physical object used at most once. That distinction is
one loop direction in the code and nothing else.

**The bound that makes it work.** Values are small and `n` is small,
so the total is at most `100 000`. A `boolean[100001]` is 100 kB — the
whole reachable set fits in a flat array indexed by the sum itself.
When the key range is known, use an array, not a `HashMap` (trap 6 in
00-Java-Toolkit.md).

**Duplicate coins are not a special case.** Two coins of value `2` are
two independent items; the DP never asks whether it has seen the value
before, so nothing needs deduplicating.

## 3. Brute force

**The honest first idea.** Enumerate all `2ⁿ` subsets, sum each one,
collect the sums in a set, sort and print.

**Cost.** Time `O(2ⁿ · n)`, space `O(2ⁿ)` worst case.

```
n = 100  ⇒  2¹⁰⁰ ≈ 1.3·10³⁰ subsets
n = 30   ⇒  2³⁰ · 30 ≈ 3·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~300 s at n = 30  ⇒  TLE
```

**The waste is obvious once you name it.** There are at most `100 001`
distinct sums but up to `2¹⁰⁰` subsets, so almost every subset
recomputes a sum some other subset already reached. Collapse subsets
into the only thing that matters — the running total — and the state
space drops from `2ⁿ` to `100 001`.

**A middle version that is correct but slow.** Keep a
`HashSet<Integer>` of reachable sums and, per coin, add `s + c` for
every `s` in it. That is `n × 10⁵ = 10⁷` hash operations with boxing —
roughly `10⁷` at Java's boxed rate of `10⁷` ops/s, so it lands near
1 s. Correct, but it is the slow version of an array scan.

## 4. Optimal approach

**One boolean per sum, updated coin by coin.** Start with only `0`
reachable. Adding a coin of value `c` shifts the whole reachable set
right by `c` and unions it with itself:

```
  before coin 5 :  0     2     4     6
                   │     │     │     │
              +5   ▼     ▼     ▼     ▼
  shifted     :          5     7     9    11
  after union :  0  2  4  5  6  7  9  11
```

**Read it as:** `reach' = reach ∪ (reach + c)`, the classic subset-sum
step, and exactly what a bitset shift-or does in one instruction.

- `reach + c` — every already-reachable sum with `c` added
- the union is why a sum reachable two different ways still counts once

### The DP, stated exactly

```
state      reach[s] = true  ⇔  some subset of the coins processed
                             so far sums to exactly s

transition for coin c, for every s:
               reach[s] = reach[s] OR reach[s - c]

base       reach[0] = true, everything else false

answer     every s in 1..total with reach[s] == true;
           k is how many there are

order      coins in any order (outer loop);
           s DESCENDING from total down to c (inner loop)
```

**Why the inner loop must run downwards.** `reach[s]` is written using
`reach[s - c]`, a *smaller* index. Going upwards, `reach[s - c]` may
already include this same coin — so the coin gets spent twice and you
have silently solved the **unbounded** knapsack instead:

```
coins = {2}, total = 6
  ascending  s = 2,4,6 : reach = {0,2,4,6}   ← 2 used 3 times  ✗
  descending s = 6,4,2 : reach = {0,2}       ← 2 used once     ✓
```

**Invariant.** After the `i`-th coin is processed, `reach` is exactly
the set of sums achievable by subsets of the first `i` coins.

### The table for the sample, coins `4 2 5 2`

`·` = unreachable, `#` = reachable:

```
  sum      0 1 2 3 4 5 6 7 8 9 10 11 12 13
  start    # · · · · · · · · ·  ·  ·  ·  ·
  +4       # · · · # · · · · ·  ·  ·  ·  ·
  +2       # · # · # · # · · ·  ·  ·  ·  ·
  +5       # · # · # # # # · #  ·  #  ·  ·
  +2       # · # · # # # # # #  ·  #  ·  #
```

The last row minus column `0` is `2 4 5 6 7 8 9 11 13` — nine sums,
matching the expected output.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        StringTokenizer st = new StringTokenizer(br.readLine());
        int[] x = new int[n];
        int total = 0;
        for (int i = 0; i < n; i++) {
            x[i] = Integer.parseInt(st.nextToken());
            total += x[i];
        }

        boolean[] reach = new boolean[total + 1];
        reach[0] = true;
        int cap = 0;                     // sum of coins seen so far
        for (int i = 0; i < n; i++) {
            int c = x[i];
            cap += c;
            for (int s = cap; s >= c; s--) {   // DOWNWARDS: 0/1
                if (reach[s - c]) reach[s] = true;
            }
        }

        int k = 0;
        StringBuilder sb = new StringBuilder();
        for (int s = 1; s <= total; s++) {
            if (reach[s]) {
                if (k > 0) sb.append(' ');
                sb.append(s);
                k++;
            }
        }
        System.out.print(k + "\n" + sb + "\n");
    }
}
```

`cap` keeps the inner loop from scanning sums that cannot possibly be
reachable yet — it roughly halves the work and costs one addition.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 100 |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ · n)` | `O(2ⁿ)` | Dies past n ≈ 30 |
| `HashSet` per coin | `O(n · S)` boxed | `O(S)` | ~1 s, risky |
| `boolean[]` DP | `O(n · S)` | `O(S)` | Accepted, 10⁷ ops |
| `long[]` bitset | `O(n · S / 64)` | `O(S/64)` | 1.6·10⁵ ops |

`S = 100 000` is the maximum total. The bitset row is the same DP with
64 sums updated per machine word.

## 7. Gotchas

- **The descending inner loop is the whole problem.** Ascending turns
  a 0/1 knapsack into an unbounded one: on the sample it prints
  `2 4 5 6 7 8 9 10 11 12 13`, eleven sums instead of nine, with the
  extra `10` and `12` made by spending a coin twice.
- **Size the array by the real total, not by `100 001`.** Both work,
  but `total` also bounds the final print loop; scanning to `100 000`
  when the coins sum to `13` prints nothing extra yet wastes the scan.
- **Exclude `0` from the output.** `reach[0]` is true by construction
  (the empty subset) and printing it gives `k + 1` sums — a one-line
  off-by-one that the sample catches.
- **Sums, not coins, are deduplicated.** Do not `Arrays.sort` and
  remove duplicate coin values "to save work": dropping the second `2`
  loses the sums `8` and `13`.
- **Print `k` on its own line.** Two lines of output, and the second
  one is space-separated on a single line — not one sum per line.

## 8. Interview angle

- **What is probed:** whether you can state the 0/1 versus unbounded
  distinction as a loop direction. "Descending for 0/1, ascending for
  unbounded" is the sentence interviewers are listening for.
- **The follow-up:** "count the subsets that reach each sum, not just
  whether one exists." Replace `boolean` with `long` counts modulo
  `10⁹ + 7` and `OR` with `+` — same loop, same direction.
- **The second follow-up:** "now `n ≤ 1000` and `xᵢ ≤ 10⁵`." `S` hits
  `10⁸`, so the flat array stops fitting; the bitset
  (`bits[w] |= bits[w] << c`, done by hand on `long[]`) buys the 64×
  you need.
- **Transfers to:** LC 416 (Partition Equal Subset Sum — "is `total/2`
  reachable?"), LC 494 (Target Sum), LC 698 (K Equal Subsets), and
  every "can this total be made" interview question.
