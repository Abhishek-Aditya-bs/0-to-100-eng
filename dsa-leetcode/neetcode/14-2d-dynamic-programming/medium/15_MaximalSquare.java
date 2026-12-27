/*
Problem 15: Maximal Square  [2-D Dynamic Programming | Medium]
LeetCode: 221 - https://leetcode.com/problems/maximal-square/

--- PROBLEM STATEMENT ---
Given an m x n binary matrix filled with '0's and '1's, find the largest square containing only
'1's and return its area.
Constraints: 1 <= m, n <= 300; matrix[i][j] is '0' or '1'.
Example: matrix =
  ["1","0","1","0","0"]
  ["1","0","1","1","1"]
  ["1","1","1","1","1"]
  ["1","0","0","1","0"]
-> Output: 4 (a 2x2 square of 1's, area = side^2 = 4).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every cell that holds a '1', treat it as the top-left corner and expand outward, checking
increasingly larger squares (side 1, 2, 3, ...) for being all 1's. Track the largest valid side.
Verifying a square of side k costs O(k^2), so over all cells this is roughly O((m*n)*min(m,n)^2),
far too slow for 300x300 grids.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a 2-D DP where dp[i][j] is the side length of the largest all-ones square whose bottom-right
corner is cell (i, j). If matrix[i][j] == '1', then dp[i][j] = 1 + min(dp[i-1][j], dp[i][j-1],
dp[i-1][j-1]); a square here is limited by the smallest square ending at its top, left, and top-left
neighbors. If the cell is '0', dp[i][j] = 0. Track the maximum side seen; the answer is side*side.
This is O(m*n) time and can use O(n) space.
*/

class MaximalSquare {
    public int maximalSquare(char[][] matrix) {
        int m = matrix.length, n = matrix[0].length;
        // dp[i][j] = side of largest all-ones square with bottom-right corner at (i-1, j-1)
        int[][] dp = new int[m + 1][n + 1]; // padded row/col of zeros simplifies boundaries
        int maxSide = 0;
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (matrix[i - 1][j - 1] == '1') {
                    // Bounded by the smallest of the three neighboring squares, plus this cell
                    dp[i][j] = 1 + Math.min(dp[i - 1][j], Math.min(dp[i][j - 1], dp[i - 1][j - 1]));
                    maxSide = Math.max(maxSide, dp[i][j]);
                }
                // else dp stays 0 (a '0' cell can't end any square)
            }
        }
        return maxSide * maxSide; // area = side^2
    }

    public static void main(String[] args) {
        MaximalSquare sol = new MaximalSquare();
        char[][] m1 = {
            {'1', '0', '1', '0', '0'},
            {'1', '0', '1', '1', '1'},
            {'1', '1', '1', '1', '1'},
            {'1', '0', '0', '1', '0'}
        };
        System.out.println(sol.maximalSquare(m1));                       // 4
        System.out.println(sol.maximalSquare(new char[][]{{'0'}}));      // 0
        System.out.println(sol.maximalSquare(new char[][]{{'1'}}));      // 1
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) (reducible to O(n) with a rolling row + a saved diagonal).
   TIPS/GOTCHAS: Return side*side (area), not the side. The min-of-three recurrence works for squares only — rectangles need a different (histogram) approach. Padding by 1 avoids boundary checks. */
