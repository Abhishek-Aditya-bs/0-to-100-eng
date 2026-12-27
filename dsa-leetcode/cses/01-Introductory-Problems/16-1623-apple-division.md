# 16. Apple Division

> **CSES 1623** · [Task page](https://cses.fi/problemset/task/1623)
> **Difficulty** ★★☆☆☆ · **Pattern** Exhaustive subset bitmask search
> **LeetCode cousin** Partition Equal Subset Sum — LC 416
> **Harness** BufferedReader is fine

## 1. The problem

There are `n` apples with known weights. Split them into two groups —
every apple goes into exactly one group, and a group may be empty —
so that the difference between the two group weights is as small as
possible. Report that minimum difference.

**Input.** Line 1: the integer `n`. Line 2: `n` integers
`p₁ … pₙ`, the weights.

**Output.** One integer: the minimum possible difference.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 20` |
| `pᵢ` | `1 ≤ pᵢ ≤ 10⁹` |
| Total weight | up to `2·10¹⁰` |
| Time limit | 1.00 s |

**Example.**

```
Input:
5
3 2 7 4 1

Output:
1
```

Total weight is `17`, an odd number, so a perfect split is impossible
and `1` is the best conceivable answer. `{2, 3, 4}` weighs `9` and
`{1, 7}` weighs `8` — difference `1`, so the bound is achieved.

## 2. What is really being asked

**Each apple is an independent yes/no decision.** "Group 1 or group
2" for `n` apples is a point in `{0,1}ⁿ`, so the search space is
exactly `2ⁿ` assignments. There is no ordering, no adjacency, no
capacity — just a free binary choice per item.

**One number determines everything.** If group 1 has weight `s` and
the total is `T`, then group 2 weighs `T − s` and the objective is
`|s − (T − s)| = |2s − T|`. So you never track two sums; you track one
subset sum and read the answer off it.

**This is the partition problem, and `n ≤ 20` is the entire hint.**
`2²⁰ ≈ 10⁶` is small, while weights reaching `10⁹` make the textbook
subset-sum DP impossible. The constraints tell you which of the two
standard attacks to use — read them before choosing an algorithm.

## 3. Brute force

**Here brute force IS the intended solution.** Enumerate all `2ⁿ`
assignments, compute each subset sum, keep the smallest `|2s − T|`.
Nothing cleverer is expected and nothing cleverer is needed.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 20  ⇒  2²⁰ = 1 048 576 masks, 20 bit tests each
        ⇒  ~2·10⁷ simple operations
Java does ~10⁸ simple ops/s  ⇒  ~0.02 s  ⇒  accepted
```

So instead of a strawman, here are the two **worse** things people
actually reach for.

**Worse idea 1 — the subset-sum DP.** The reflex from LC 416 is a
boolean DP over achievable sums: `O(n · T)` time, `O(T)` space.

```
T = 20 · 10⁹ = 2·10¹⁰ achievable sums to track
memory: 2·10¹⁰ bits = 2.5 GB, even packed
Memory limit is 512 MB  ⇒  MLE before the clock starts
```

**This is the instructive failure.** The DP is *pseudo*-polynomial —
linear in the numeric value of `T`, not in its bit length. Small `n`
with huge values is exactly the regime where it loses to raw
enumeration. Recognising which of the two applies is the skill.

**Worse idea 2 — greedy, which is fast and wrong.** Sort descending,
put each apple on the currently lighter side. `O(n log n)` and
plausible-sounding. Counterexample, small enough to memorise:

```
weights 8 7 6 5 4     (total 30, so 15 / 15 is achievable)

greedy:  8 → A (8,0)     6 → B (8,13)     4 → tie → A (17,13)
         7 → B (8,7)     5 → A (13,13)
         result diff = 4

optimal: {8,7} = 15 and {6,5,4} = 15  ⇒  diff = 0
```

Greedy is off by 4 on five apples. Say this out loud before an
interviewer has to ask for a counterexample.

## 4. Optimal approach

**One bitmask is one partition.** Let bit `i` of the mask mean "apple
`i` goes to group 1". Then iterating `m` from `0` to `2ⁿ − 1` visits
every possible split exactly once.

```
 weights p =  [ 3 , 2 , 7 , 4 , 1 ]
 index         0   1   2   3   4

 mask m = 11 = 01011 in binary
           bit index:  4  3  2  1  0
           bit value:  0  1  0  1  1
                          │     │  └─ apple 0 (3) → group 1
                          │     └──── apple 1 (2) → group 1
                          └────────── apple 3 (4) → group 1

 group 1 = {3, 2, 4}  s = 9
 group 2 = {7, 1}     T − s = 17 − 9 = 8
 diff    = |2·9 − 17| = 1              ★ the sample answer
```

**Read it as:** the mask is the partition, the popcount is irrelevant,
and only the weighted sum of the set bits matters.

- `m` — the assignment, one bit per apple
- `s` — total weight of the apples whose bit is set
- `T` — total weight of all apples

**The objective, in one line.**

```
answer = min over all masks m of  | 2·s(m) − T |
```

**Read it as:** measure how far group 1's weight is from exactly half
the total, doubled so it stays an integer.

**The steps.**

1. Read `n` and the weights into `long[]`; accumulate `T` as a `long`.
2. For each mask `m` in `0 … 2ⁿ − 1`, sum the weights of set bits.
3. Track the minimum of `|2s − T|`.
4. Print it.

**Invariant.** After processing mask `m`, `best` is the minimum
difference over every partition encoded by a mask `≤ m` — so after the
last mask it is the minimum over all partitions, with no pruning and
therefore no correctness risk.

**A free 2× speedup.** A mask and its complement describe the same
partition with the groups swapped, so `|2s − T|` is identical. Fixing
bit 0 to `1` halves the loop. Not needed at `n = 20`, but it is the
first step toward meet in the middle.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static BufferedReader br;
    static StringTokenizer st;

    public static void main(String[] args) throws IOException {
        br = new BufferedReader(new InputStreamReader(System.in));
        int n = Integer.parseInt(next());

        long[] p = new long[n];
        long total = 0;
        for (int i = 0; i < n; i++) {
            p[i] = Long.parseLong(next());
            total += p[i];        // up to 2e10 — must be long
        }

        long best = Long.MAX_VALUE;
        int full = 1 << n;
        for (int m = 0; m < full; m++) {
            long s = 0;
            for (int i = 0; i < n; i++) {
                if ((m >> i & 1) == 1) s += p[i];
            }
            long diff = Math.abs(2 * s - total);
            if (diff < best) best = diff;
        }
        System.out.println(best);
    }

    // refills across line breaks, so layout cannot break us
    static String next() throws IOException {
        while (st == null || !st.hasMoreTokens()) {
            st = new StringTokenizer(br.readLine());
        }
        return st.nextToken();
    }
}
```

Every accumulator is `long`. `2 * s` can reach `4·10¹⁰`, which is
roughly 20× past `Integer.MAX_VALUE`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 20 |
|---|---|---|---|
| Greedy descending | `O(n log n)` | `O(1)` | Fast and **wrong** |
| Subset-sum DP | `O(n · T)` | `O(T)` | `T = 2·10¹⁰`, MLE |
| Bitmask enumeration | `O(2ⁿ · n)` | `O(n)` | ~2·10⁷ ops, passes |
| Meet in the middle | `O(2^(n/2) · n)` | `O(2^(n/2))` | Overkill here |

## 7. Gotchas

- **`int` overflow on the total.** `20 · 10⁹ = 2·10¹⁰` against
  `Integer.MAX_VALUE = 2 147 483 647`. Reading weights into `int[]` or
  accumulating into an `int` wraps to a negative total and prints
  nonsense on the largest tests. Every weight, sum and difference is a
  `long`.
- **`1 << n` needs `n ≤ 30`.** At `n = 20` it is `1 048 576` and fine,
  but the habit matters: `1 << 31` is negative and the loop never
  runs. For any `n` near 31, write `1L << n`.
- **A group may be empty.** Masks `0` and `2ⁿ − 1` are legal, and with
  `n = 1` the answer is `p₁` itself — do not skip the extremes.
- **Do not prune on "we already found 0".** A legal early exit, and
  the easiest way to introduce a bug for no measurable gain — `2·10⁷`
  operations finish in 20 ms regardless.
- **Initialise `best` to `Long.MAX_VALUE`, not `Integer.MAX_VALUE`.**
  With weights near `10⁹` and `n = 20`, a single-group split has
  difference `2·10¹⁰`, which is larger than `Integer.MAX_VALUE` — an
  `int` sentinel would never be beaten and you would print the
  sentinel.

## 8. Interview angle

- **What is probed:** reading `n ≤ 20` as an instruction. The
  interviewer wants to hear "exponential in `n` is fine here, and the
  weights are too large for a value-indexed DP" *before* you write
  code. That sentence is the whole design decision.
- **The follow-up:** "now `n ≤ 40`." Meet in the middle: enumerate the
  `2²⁰` subset sums of each half, sort one side, and binary-search it
  for the partner closest to `T/2 − s`. `O(2^(n/2) · n)` — about
  `2·10⁷` again. This is the single most reused trick in the whole
  "small `n`, big values" family.
- **The second follow-up:** "what if weights were at most `1000`?"
  Then `T ≤ 20 000` and the subset-sum DP wins outright at
  `O(n · T)`. Being able to switch based on the constraint, in both
  directions, is what separates a memorised solution from an
  understood one.
- **Transfers to:** LC 416 (Partition Equal Subset Sum), LC 698
  (Partition to K Equal Sum Subsets), LC 1755 (Closest Subsequence
  Sum — the meet-in-the-middle follow-up, verbatim).
