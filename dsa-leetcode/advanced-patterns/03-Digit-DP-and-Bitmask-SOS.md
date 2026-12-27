# Pattern 03: Digit DP & Sum Over Subsets (SOS) DP

Combinatorial Dynamic Programming focuses on counting arrangements, integers, or subsets that satisfy structural constraints over massive search spaces.

---

# Part 1: Digit Dynamic Programming (Digit DP)

## 1. First-Principles Intuition

### The Problem
Count how many integers $X \in [L, R]$ satisfy a predicate $P(X)$, where $R \le 10^{18}$. A linear scan is impossible ($O(R) = 10^{18}$ iterations).

### Prefix Reduction
Because $P(X)$ is evaluated over an interval, we decompose the range into two prefix queries:
$$\text{count}([L, R]) = f(R) - f(L - 1)$$
where $f(N)$ counts valid integers in $[0, N]$ (or $[1, N]$).

### Constructing Numbers from Most Significant Digit (MSD)
We construct the number digit-by-digit from left to right (MSD $\rightarrow$ LSD). At each index $i$, we choose a digit $d \in [0, 9]$.

```
                     Upper Bound N = 352
                         Index 0: MSD (Hundreds)
                         Index 1: Tens
                         Index 2: LSD (Ones)

                         [Root: Index 0]
                        /       |       \
               d=0,1,2          d=3           d > 3
              (Unbounded)     (TIGHT)       (INVALID)
               /       \         \
             d in [0..9]       d in [0..5]
```

---

## 2. The Four Fundamental State Parameters

A Digit DP function signature is structured as:
`long dfs(int index, int state, boolean isLimit, boolean isNum)`

| Parameter | Type | Purpose | Invariant / Behavior |
|---|---|---|---|
| `index` | `int` | Current digit position being placed | Ranges from $0$ to $\text{length}(N) - 1$. |
| `state` / `mask` | `int` | Problem-specific accumulator | Bitmask of used digits, remainder modulo $K$, digit sum, etc. |
| `isLimit` / `tight` | `boolean` | Indicates if prefix equals prefix of $N$ | If `true`, upper bound for current digit is $N[\text{index}]$; if `false`, upper bound is `9`. |
| `isNum` | `boolean` | Indicates if a non-zero digit has been placed | If `false`, placing `0` counts as a leading zero (does not affect state). |

### ⚠️ The Golden Memoization Rule
> **Never memoize states where `isLimit == true` or `isNum == false`!**
> 
> - When `isLimit == true`, the choices for remaining digits are restricted by the prefix of $N$, which is unique to this specific traversal branch.
> - When `isNum == false`, remaining choices represent numbers with fewer digits (leading zeros), which must not pollute full-length states.
> - **Only cache into `memo[index][state]` when `!isLimit && isNum`.**

---

## 3. Universal Digit DP Java Template

```java
package patterns.digitdp;

import java.util.Arrays;

public class DigitDPTemplate {

    private final Long[][] memo;
    private final char[] digits;

    public DigitDPTemplate(long n) {
        this.digits = String.valueOf(n).toCharArray();
        this.memo = new Long[digits.length][1 << 10]; // e.g., 10-bit state mask
    }

    public long count() {
        return dfs(0, 0, true, false);
    }

    private long dfs(int index, int mask, boolean isLimit, boolean isNum) {
        // Base Case: All digits processed
        if (index == digits.length) {
            return isNum ? 1 : 0; // Return 1 if a valid number was formed
        }

        // Return cached result only when choices are unrestricted
        if (!isLimit && isNum && memo[index][mask] != null) {
            return memo[index][mask];
        }

        long count = 0;

        // Choice 1: Skip placing a digit (maintain leading zero state)
        if (!isNum) {
            count += dfs(index + 1, mask, false, false);
        }

        // Determine range of allowed digits at current position
        int low = isNum ? 0 : 1; // If already a number, can place 0; otherwise start at 1
        int high = isLimit ? (digits[index] - '0') : 9;

        // Choice 2: Place digit d
        for (int d = low; d <= high; d++) {
            // Check problem-specific transition condition (e.g. no repeated digits)
            if ((mask & (1 << d)) == 0) {
                count += dfs(
                    index + 1,
                    mask | (1 << d),
                    isLimit && (d == high),
                    true
                );
            }
        }

        // Cache state if unrestricted
        if (!isLimit && isNum) {
            memo[index][mask] = count;
        }

        return count;
    }
}
```

---

## 4. LeetCode Problem Walkthrough: LC 1012 – Numbers With Repeated Digits (Hard)

### Problem
Given positive integer $N$, return the number of positive integers in $[1, N]$ that have **at least one repeated digit**.

### Strategy: Complementary Counting
$$\text{Repeated}(N) = N - \text{UniqueDigits}(N)$$
We use Digit DP to count numbers with **all unique digits** (i.e. every digit appears at most once), then subtract from $N$.

### Java Solution
```java
class Solution {
    private Long[][] memo;
    private char[] s;

    public int numDupDigitsAtMostN(int n) {
        this.s = String.valueOf(n).toCharArray();
        this.memo = new Long[s.length][1 << 10];

        long uniqueCount = dfs(0, 0, true, false);
        return (int) (n - uniqueCount);
    }

    private long dfs(int index, int mask, boolean isLimit, boolean isNum) {
        if (index == s.length) {
            return isNum ? 1 : 0;
        }

        if (!isLimit && isNum && memo[index][mask] != null) {
            return memo[index][mask];
        }

        long count = 0;

        // Skip placing a digit (leading zero)
        if (!isNum) {
            count += dfs(index + 1, mask, false, false);
        }

        int low = isNum ? 0 : 1;
        int high = isLimit ? (s[index] - '0') : 9;

        for (int d = low; d <= high; d++) {
            // Digit must NOT have been used before
            if ((mask & (1 << d)) == 0) {
                count += dfs(
                    index + 1,
                    mask | (1 << d),
                    isLimit && (d == high),
                    true
                );
            }
        }

        if (!isLimit && isNum) {
            memo[index][mask] = count;
        }

        return count;
    }
}
```

---

# Part 2: Sum Over Subsets (SOS) DP

## 1. First-Principles Intuition

### The Problem
Given an array $A$ of size $2^N$, for every bitmask $m \in [0, 2^N - 1]$, compute:
$$F(m) = \sum_{s \subseteq m} A[s]$$

### Complexity Comparison

```
1. Brute Force (Check all pairs):
   O(2^N * 2^N) = O(4^N)
   For N = 20: 4^20 ≈ 1.09 * 10^12 operations (TLE).

2. Iterate Submasks of Each Mask:
   for (mask = 0; mask < (1 << N); mask++)
       for (sub = mask; sub > 0; sub = (sub - 1) & mask)
   Total iterations = Sum(C(N, k) * 2^k) = (1 + 2)^N = 3^N.
   For N = 20: 3^20 ≈ 3.48 * 10^9 operations (TLE).

3. Sum Over Subsets (SOS) DP:
   O(N * 2^N)
   For N = 20: 20 * 2^20 = 20 * 1,048,576 ≈ 2.09 * 10^7 operations (< 0.05 seconds!).
```

---

## 2. SOS DP State Definition & Multidimensional Projection

We define the subproblem:
> **$dp(i, \text{mask})$**: The sum of $A[s]$ over all submasks $s \subseteq \text{mask}$ such that $s$ and $\text{mask}$ differ **only on the first $i$ bits** (bits $0, 1, \dots, i-1$).

```
Let mask = (b_{N-1} b_{N-2} ... b_i ... b_0)_2

When examining the i-th bit (0-indexed):

Case 1: The i-th bit of mask is 0 (b_i == 0).
        Since s ⊆ mask, s MUST also have 0 at the i-th bit.
        --> dp(i, mask) = dp(i - 1, mask)

Case 2: The i-th bit of mask is 1 (b_i == 1).
        s can have either 0 or 1 at the i-th bit!
        - Subsets with 1 at bit i: dp(i - 1, mask)
        - Subsets with 0 at bit i: dp(i - 1, mask ^ (1 << i))
        --> dp(i, mask) = dp(i - 1, mask) + dp(i - 1, mask ^ (1 << i))
```

### Visual Multidimensional Hypercube View
SOS DP processes the boolean hypercube dimension by dimension:

```
Dimension 0 (Bit 0):  [000 -> 001], [010 -> 011], [100 -> 101], [110 -> 111]
Dimension 1 (Bit 1):  [000 -> 010], [001 -> 011], [100 -> 110], [101 -> 111]
Dimension 2 (Bit 2):  [000 -> 100], [001 -> 101], [010 -> 110], [011 -> 111]
```

---

## 3. Space-Optimized SOS DP Java Implementation

Since each dimension $i$ depends only on dimension $i - 1$, we optimize space from $O(N \cdot 2^N)$ to **$O(2^N)$** in-place.

```java
package patterns.sosdp;

public class SumOverSubsetsDP {

    /**
     * Computes F[mask] = sum of A[submask] for all submask ⊆ mask.
     * Time Complexity:  O(N * 2^N)
     * Space Complexity: O(2^N)
     */
    public static long[] computeSubmaskSums(long[] a, int n) {
        int totalMasks = 1 << n;
        long[] dp = a.clone();

        for (int i = 0; i < n; i++) {
            int bit = 1 << i;
            for (int mask = 0; mask < totalMasks; mask++) {
                if ((mask & bit) != 0) {
                    dp[mask] += dp[mask ^ bit];
                }
            }
        }

        return dp;
    }

    /**
     * Computes G[mask] = sum of A[supermask] for all supermask ⊇ mask.
     * Time Complexity:  O(N * 2^N)
     * Space Complexity: O(2^N)
     */
    public static long[] computeSupermaskSums(long[] a, int n) {
        int totalMasks = 1 << n;
        long[] dp = a.clone();

        for (int i = 0; i < n; i++) {
            int bit = 1 << i;
            for (int mask = totalMasks - 1; mask >= 0; mask--) {
                if ((mask & bit) == 0) {
                    dp[mask] += dp[mask | bit];
                }
            }
        }

        return dp;
    }

    /**
     * Submask Möbius Inversion (Inverse of SOS DP):
     * Given F[mask] = sum_{s ⊆ mask} A[s], recovers original A[mask].
     */
    public static long[] submaskMobiusInversion(long[] f, int n) {
        int totalMasks = 1 << n;
        long[] a = f.clone();

        for (int i = 0; i < n; i++) {
            int bit = 1 << i;
            for (int mask = 0; mask < totalMasks; mask++) {
                if ((mask & bit) != 0) {
                    a[mask] -= a[mask ^ bit];
                }
            }
        }

        return a;
    }
}
```

---

## 4. Key Application: Compatible Pairs & Disjoint Masks

### Problem
Given an array `nums`, count pairs $(i, j)$ such that `nums[i] & nums[j] == 0`.

### SOS Reduction
`nums[i] & nums[j] == 0` is equivalent to:
$$nums[j] \subseteq (\sim nums[i] \;\&\; ((1 \ll N) - 1))$$
where $\sim nums[i]$ is the bitwise complement.
1. Populate frequency table `freq[val]`.
2. Compute `F = computeSubmaskSums(freq, N)`.
3. For each `x` in `nums`, the count of compatible elements is `F[complement(x)]`.
4. Total time: $O(N \cdot 2^N + M)$ where $M = \text{length}(nums)$, vastly faster than $O(M^2)$.
