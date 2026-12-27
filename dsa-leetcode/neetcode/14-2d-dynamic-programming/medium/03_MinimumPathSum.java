/*
Problem 03: Minimum Path Sum  [2-D Dynamic Programming | Medium]
LeetCode: 64 - https://leetcode.com/problems/minimum-path-sum/

--- PROBLEM STATEMENT ---
Given an m x n grid filled with non-negative numbers, find a path from top-left to bottom-right
that minimizes the sum of all numbers along the path. You can only move DOWN or RIGHT.
Constraints: m, n in [1, 200]; 0 <= grid[i][j] <= 200.

Example:
  Input: grid = [[1,3,1],[1,5,1],[4,2,1]]
  Output: 7   (path 1 -> 3 -> 1 -> 1 -> 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse from (0,0), at each cell adding its value plus the minimum of going DOWN or RIGHT until
reaching the destination. Each cell spawns two branches, giving roughly O(2^(m+n)) time and
O(m+n) recursion depth. The same cells get re-evaluated along overlapping subpaths, so this is
exponential and impractical for larger grids.

--- OPTIMAL (how I'd explain it in an interview) ---
The cheapest cost to reach a cell is its own value plus the smaller of the costs to reach the
cell above or to its left. I roll a 1-D dp array along the rows: dp[j] currently holds the
"above" cost, dp[j-1] the "left" cost, so dp[j] = grid[i][j] + min(dp[j], dp[j-1]). The first
row accumulates left-only and the first column accumulates above-only. O(m*n) time, O(n) space.
*/

class MinimumPathSum {
    public int minPathSum(int[][] grid) {
        int n = grid[0].length;
        int[] dp = new int[n];

        for (int i = 0; i < grid.length; i++) {
            for (int j = 0; j < n; j++) {
                if (i == 0 && j == 0) {
                    dp[j] = grid[0][0];                  // start cell
                } else if (i == 0) {
                    dp[j] = dp[j - 1] + grid[i][j];      // first row: only from left
                } else if (j == 0) {
                    dp[j] = dp[j] + grid[i][j];          // first column: only from above
                } else {
                    dp[j] = Math.min(dp[j], dp[j - 1]) + grid[i][j]; // min(above, left)
                }
            }
        }
        return dp[n - 1];
    }

    public static void main(String[] args) {
        MinimumPathSum sol = new MinimumPathSum();
        System.out.println(sol.minPathSum(new int[][]{{1,3,1},{1,5,1},{4,2,1}})); // 7
        System.out.println(sol.minPathSum(new int[][]{{1,2,3},{4,5,6}}));         // 12
    }
}

/* COMPLEXITY: Time O(m*n), Space O(n).
   TIPS/GOTCHAS: Handle the four cases (start / first row / first column / interior) carefully.
   In the rolling array, dp[j] before the update is the "above" value and dp[j-1] is "left". */
