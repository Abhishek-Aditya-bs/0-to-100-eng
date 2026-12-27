/*
Problem 16: Count Square Submatrices with All Ones  [2-D Dynamic Programming | Medium]
LeetCode: 1277 - https://leetcode.com/problems/count-square-submatrices-with-all-ones/

--- PROBLEM STATEMENT ---
Given an m x n matrix of 0s and 1s, return how many square submatrices have all ones.
Constraints: 1 <= m, n <= 300; matrix[i][j] is 0 or 1.
Example: matrix =
  [0,1,1,1]
  [1,1,1,1]
  [0,1,1,1]
-> Output: 15 (10 squares of side 1, 4 of side 2, 1 of side 3 -> 10 + 4 + 1 = 15).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every cell, attempt to grow a square with that cell as a corner and count each all-ones square
of every size by re-scanning its cells. Checking a square of side k costs O(k^2), and summing over
all cells and sizes gives roughly O((m*n)*min(m,n)^2). That is far too slow for the 300x300 limit.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the Maximal-Square recurrence with a counting twist. Let dp[i][j] = the side of the largest
all-ones square ending (bottom-right) at (i, j). If the cell is 1, dp[i][j] = 1 + min(top, left,
top-left); if 0, dp[i][j] = 0. The crucial observation: dp[i][j] equals the NUMBER of all-ones squares
whose bottom-right corner is (i, j) (sides 1..dp[i][j] all fit). So the total count is simply the sum
of all dp[i][j] values. This is O(m*n).
*/

class CountSquareSubmatricesWithAllOnes {
    public int countSquares(int[][] matrix) {
        int m = matrix.length, n = matrix[0].length;
        // dp[i][j] = side of largest all-ones square with bottom-right corner (i, j)
        // It also equals the count of all-ones squares ending at (i, j).
        int[][] dp = new int[m][n];
        int total = 0;
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (matrix[i][j] == 1) {
                    if (i == 0 || j == 0) {
                        dp[i][j] = 1; // edge cells can only host a 1x1 square
                    } else {
                        // Limited by the three neighbors, just like Maximal Square
                        dp[i][j] = 1 + Math.min(dp[i - 1][j], Math.min(dp[i][j - 1], dp[i - 1][j - 1]));
                    }
                    total += dp[i][j]; // add count of squares ending here
                }
            }
        }
        return total;
    }

    public static void main(String[] args) {
        CountSquareSubmatricesWithAllOnes sol = new CountSquareSubmatricesWithAllOnes();
        System.out.println(sol.countSquares(new int[][]{{0, 1, 1, 1}, {1, 1, 1, 1}, {0, 1, 1, 1}})); // 15
        System.out.println(sol.countSquares(new int[][]{{1, 0, 1}, {1, 1, 0}, {1, 1, 0}}));            // 7
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) (reducible to O(n)).
   TIPS/GOTCHAS: Key insight is that dp value == number of squares ending at that cell, so summing dp gives the answer directly. Same recurrence as Maximal Square (#221) but accumulate instead of taking max. */
