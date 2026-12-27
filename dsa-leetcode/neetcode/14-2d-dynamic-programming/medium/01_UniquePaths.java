/*
Problem 01: Unique Paths  [2-D Dynamic Programming | Medium]
LeetCode: 62 - https://leetcode.com/problems/unique-paths/

--- PROBLEM STATEMENT ---
A robot is at the top-left corner of an m x n grid. It can only move either DOWN or RIGHT
at any point. It wants to reach the bottom-right corner. Return the number of unique paths.
Constraints: 1 <= m, n <= 100; the answer is guaranteed to be <= 2 * 10^9 (fits in int).

Example:
  Input: m = 3, n = 7
  Output: 28

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse from (0,0): paths(i,j) = paths(i+1,j) + paths(i,j+1), with base case 1 when we hit
the bottom-right cell. This explores every path independently, branching twice at each cell,
so it runs in roughly O(2^(m+n)) time and O(m+n) recursion-stack space. It recomputes the
same subproblems exponentially many times, which is far too slow for a 100x100 grid.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of ways to reach a cell equals ways-from-above + ways-from-left. Build a DP table
where dp[i][j] holds unique paths to (i,j); the first row and first column are all 1 (only one
straight-line path). Since each row only depends on the previous row, I compress it to a single
1-D array of length n and sweep left to right, where dp[j] += dp[j-1]. This is O(m*n) time and
O(n) space. (A pure-math alternative is the binomial C(m+n-2, m-1).)
*/

class UniquePaths {
    public int uniquePaths(int m, int n) {
        // dp[j] = unique paths to current row, column j. Init row 0 = all 1s.
        int[] dp = new int[n];
        for (int j = 0; j < n; j++) dp[j] = 1;

        // For each subsequent row, dp[j] (from above) += dp[j-1] (from left).
        for (int i = 1; i < m; i++) {
            for (int j = 1; j < n; j++) {
                dp[j] += dp[j - 1];
            }
        }
        return dp[n - 1];
    }

    public static void main(String[] args) {
        UniquePaths sol = new UniquePaths();
        System.out.println(sol.uniquePaths(3, 7)); // 28
        System.out.println(sol.uniquePaths(3, 2)); // 3
    }
}

/* COMPLEXITY: Time O(m*n), Space O(n).
   TIPS/GOTCHAS: First row/column are always 1. The rolling 1-D array works because dp[j-1]
   was already updated this row (the "left" value) while dp[j] still holds the "above" value. */
