/*
Problem 22: Minimum Falling Path Sum  [2-D Dynamic Programming | Medium]
LeetCode: 931 - https://leetcode.com/problems/minimum-falling-path-sum/

--- PROBLEM STATEMENT ---
Given an n x n integer matrix, return the minimum sum of any falling path through the
matrix. A falling path starts at any element in the first row and chooses, at each step,
the element directly below or diagonally left/right below (column index changes by at
most 1). So from (row, col) you may move to (row+1, col-1), (row+1, col), or (row+1, col+1).

Constraints: n == matrix.length == matrix[i].length; 1 <= n <= 100;
             -100 <= matrix[i][j] <= 100.

Example:
  Input: matrix = [[2,1,3],[6,5,4],[7,8,9]]
  Output: 13
  (One min path: 1 -> 4 -> 8 = 13)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every falling path: from each starting column recursively branch into the (up to)
three reachable cells in the next row and track the running sum, taking the minimum at
the end. The branching factor is 3 over n rows, giving O(3^n) time and O(n) stack space.
This is exponential and only works for tiny grids.

--- OPTIMAL (how I'd explain it in an interview) ---
Use bottom-up DP where dp[r][c] = minimum falling-path sum starting at cell (r,c). Then
dp[r][c] = matrix[r][c] + min(dp[r+1][c-1], dp[r+1][c], dp[r+1][c+1]), with the last row
as the base case (dp = its own value). The answer is the minimum over the top row. Since
each row only depends on the row beneath it, I keep just one 1-D array and update it
upward, giving O(n^2) time and O(n) space.
*/

class MinimumFallingPathSum {
    public int minFallingPathSum(int[][] matrix) {
        int n = matrix.length;
        // dp holds min falling-path sums for the row currently below the one we process
        int[] dp = matrix[n - 1].clone(); // base case: last row equals its own values

        for (int r = n - 2; r >= 0; r--) {       // process rows from second-to-last upward
            int[] next = new int[n];
            for (int c = 0; c < n; c++) {
                int best = dp[c];                 // move straight down
                if (c > 0)     best = Math.min(best, dp[c - 1]); // diagonal down-left
                if (c < n - 1) best = Math.min(best, dp[c + 1]); // diagonal down-right
                next[c] = matrix[r][c] + best;
            }
            dp = next;
        }

        int ans = Integer.MAX_VALUE;
        for (int v : dp) ans = Math.min(ans, v); // best start across the top row
        return ans;
    }

    public static void main(String[] args) {
        MinimumFallingPathSum sol = new MinimumFallingPathSum();
        System.out.println(sol.minFallingPathSum(new int[][]{{2,1,3},{6,5,4},{7,8,9}})); // 13
        System.out.println(sol.minFallingPathSum(new int[][]{{-19,57},{-40,-5}}));        // -59
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: Guard column boundaries when reading diagonals; negative values mean you cannot stop early. */
