/*
Problem 18: Perfect Squares  [1-D Dynamic Programming | Medium]
LeetCode: 279 - https://leetcode.com/problems/perfect-squares/

--- PROBLEM STATEMENT ---
Given an integer n, return the least number of perfect square numbers (1, 4, 9,
16, ...) that sum to n. A perfect square is an integer that is the square of an
integer.

Constraints:
  1 <= n <= 10^4

Example:
  Input:  n = 12
  Output: 3   (12 = 4 + 4 + 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on the remaining value: subtract each perfect square <= remainder and
recurse, taking the minimum count to reach 0. Without memoization this re-solves
the same remainders repeatedly, making it exponential. The state is just the
remaining amount, which screams unbounded-knapsack-style DP (squares may repeat).

--- OPTIMAL (how I'd explain it in an interview) ---
Let dp[i] = fewest perfect squares summing to i. dp[0] = 0; initialize the rest to
infinity. For each i from 1 to n, try every square j*j <= i and set dp[i] =
min(dp[i], dp[i - j*j] + 1). The answer is dp[n]. This is O(n * sqrt(n)) time and
O(n) space. (Mathematically Lagrange's four-square theorem bounds the answer to
at most 4, enabling an O(sqrt n) trick, but the DP is the standard expected
solution.)
*/

import java.util.*;

class PerfectSquares {
    public int numSquares(int n) {
        // dp[i] = minimum count of perfect squares that sum to i
        int[] dp = new int[n + 1];
        Arrays.fill(dp, Integer.MAX_VALUE);
        dp[0] = 0; // zero needs zero squares

        for (int i = 1; i <= n; i++) {
            // try every perfect square j*j that fits into i
            for (int j = 1; j * j <= i; j++) {
                int sq = j * j;
                dp[i] = Math.min(dp[i], dp[i - sq] + 1);
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        PerfectSquares sol = new PerfectSquares();
        System.out.println(sol.numSquares(12)); // 3
        System.out.println(sol.numSquares(13)); // 2  (4 + 9)
    }
}

/* COMPLEXITY: Time O(n * sqrt(n)), Space O(n).
   TIPS/GOTCHAS: dp[0]=0 is the base case; squares can repeat (unbounded knapsack).
   Lagrange's theorem guarantees the answer is always 1, 2, 3, or 4. */
