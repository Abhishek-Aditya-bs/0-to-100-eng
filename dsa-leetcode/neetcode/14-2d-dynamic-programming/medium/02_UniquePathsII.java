/*
Problem 02: Unique Paths II  [2-D Dynamic Programming | Medium]
LeetCode: 63 - https://leetcode.com/problems/unique-paths-ii/

--- PROBLEM STATEMENT ---
Same robot/grid as Unique Paths, but now some cells contain obstacles (marked 1; empty cells
are 0). The robot can move only DOWN or RIGHT and cannot enter an obstacle cell. Return the
number of unique paths from top-left to bottom-right.
Constraints: m, n in [1, 100]; cell values are 0 or 1; answer fits in a 32-bit int.

Example:
  Input: obstacleGrid = [[0,0,0],[0,1,0],[0,0,0]]
  Output: 2   (the single middle obstacle blocks one of the otherwise-available paths)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse from (0,0) summing the DOWN and RIGHT branches, returning 0 immediately whenever the
current cell is an obstacle or out of bounds, and 1 when the destination is reached. As with
plain Unique Paths this branches exponentially, about O(2^(m+n)) time and O(m+n) stack depth,
because identical subproblems are recomputed many times.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the same additive DP (paths = above + left) but force any obstacle cell's count to 0 so it
contributes nothing downstream. I keep a rolling 1-D array dp where dp[j] is set to 0 on an
obstacle, else dp[j] += dp[j-1]. The start cell seeds dp[0] = 1 only if it isn't an obstacle.
This handles blocked first rows/columns automatically and runs in O(m*n) time, O(n) space.
*/

class UniquePathsII {
    public int uniquePathsWithObstacles(int[][] grid) {
        int n = grid[0].length;
        int[] dp = new int[n];
        // Seed start: 1 path if the start cell is open, else 0 (no path exists at all).
        dp[0] = grid[0][0] == 1 ? 0 : 1;

        for (int i = 0; i < grid.length; i++) {
            for (int j = 0; j < n; j++) {
                if (grid[i][j] == 1) {
                    dp[j] = 0;                 // obstacle: zero ways through this cell
                } else if (j > 0) {
                    dp[j] += dp[j - 1];        // above (current dp[j]) + left (dp[j-1])
                }
                // j == 0 with no obstacle: dp[0] keeps its "from above" value unchanged
            }
        }
        return dp[n - 1];
    }

    public static void main(String[] args) {
        UniquePathsII sol = new UniquePathsII();
        System.out.println(sol.uniquePathsWithObstacles(new int[][]{{0,0,0},{0,1,0},{0,0,0}})); // 2
        System.out.println(sol.uniquePathsWithObstacles(new int[][]{{0,1},{0,0}}));             // 1
    }
}

/* COMPLEXITY: Time O(m*n), Space O(n).
   TIPS/GOTCHAS: If start or end cell is an obstacle, answer is 0 (handled naturally). For j==0
   on an open cell, leave dp[0] as-is (it carries the "from above" value); don't add a left. */
