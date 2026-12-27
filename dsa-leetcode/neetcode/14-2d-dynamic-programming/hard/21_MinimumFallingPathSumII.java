/*
 * Problem 21: Minimum Falling Path Sum II  [2-D Dynamic Programming | Hard]
 * LeetCode: 1289 - https://leetcode.com/problems/minimum-falling-path-sum-ii/
 *
 * --- PROBLEM STATEMENT ---
 * Given an n x n integer matrix grid, return the minimum sum of a falling path
 * with non-zero shifts. A "falling path with non-zero shifts" picks exactly one
 * element from each row such that no two elements chosen in ADJACENT rows are in
 * the same column.
 * Constraints: n == grid.length == grid[i].length, 1 <= n <= 200,
 *              -99 <= grid[i][j] <= 99.
 * Example:
 *   Input:  grid = [[1,2,3],[4,5,6],[7,8,9]]
 *   Output: 13          (best path is 1 -> 5 -> 7)
 *
 * --- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
 * The natural DP defines dp[i][j] = minimum falling-path cost ending at cell (i, j).
 * To compute dp[i][j] I look at every column c != j in the previous row and take the
 * minimum of dp[i-1][c], then add grid[i][j]. That inner scan over all previous
 * columns costs O(n) per cell, giving O(n^3) time overall with O(n^2) (or O(n) rolling)
 * space. For n up to 200 that is 8 million operations, acceptable but wasteful.
 *
 * --- OPTIMAL (how I'd explain it in an interview) ---
 * The key observation: when filling row i, every cell only needs "the smallest value
 * in the previous row from a DIFFERENT column". That is the overall minimum of the
 * previous row UNLESS this cell sits in the same column as that minimum, in which case
 * we use the SECOND smallest. So I keep just the two smallest values of the previous
 * row plus the column index of the smallest. Each cell then resolves in O(1), turning
 * the algorithm into O(n^2) time with O(1) extra space (rolling per row).
 */

class MinimumFallingPathSumII {

    public int minFallingPathSum(int[][] grid) {
        int n = grid.length;
        if (n == 1) return grid[0][0]; // single cell: only one path

        // Track the two smallest path-sums of the PREVIOUS row and the column
        // index where the smallest occurred. Initialize from row 0.
        int min1 = Integer.MAX_VALUE; // smallest value in previous row
        int min2 = Integer.MAX_VALUE; // second smallest value in previous row
        int min1Col = -1;             // column index of min1
        for (int j = 0; j < n; j++) {
            int v = grid[0][j];
            if (v < min1) {           // new smallest -> old smallest becomes second
                min2 = min1;
                min1 = v;
                min1Col = j;
            } else if (v < min2) {    // new second smallest
                min2 = v;
            }
        }

        // Process rows 1..n-1, recomputing the running two-minimums for each row.
        for (int i = 1; i < n; i++) {
            int curMin1 = Integer.MAX_VALUE;
            int curMin2 = Integer.MAX_VALUE;
            int curMin1Col = -1;
            for (int j = 0; j < n; j++) {
                // Best previous value from a DIFFERENT column:
                //   use min1 unless j is the column that produced min1, else min2.
                int best = (j != min1Col) ? min1 : min2;
                int val = grid[i][j] + best;
                if (val < curMin1) {  // maintain this row's two smallest
                    curMin2 = curMin1;
                    curMin1 = val;
                    curMin1Col = j;
                } else if (val < curMin2) {
                    curMin2 = val;
                }
            }
            min1 = curMin1;
            min2 = curMin2;
            min1Col = curMin1Col;
        }

        // After the last row, the smallest accumulated sum is the answer.
        return min1;
    }

    public static void main(String[] args) {
        MinimumFallingPathSumII sol = new MinimumFallingPathSumII();

        int[][] grid1 = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        System.out.println("Test 1 -> " + sol.minFallingPathSum(grid1)); // expected 13

        int[][] grid2 = {{7}};
        System.out.println("Test 2 -> " + sol.minFallingPathSum(grid2)); // expected 7
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1) extra (two minimums per row).
 * TIPS/GOTCHAS: The only trap is the same-column rule -> track BOTH the min and the
 * column it came from; cells in that column must fall back to the second min. */
