/*
Problem 20: Cherry Pickup II  [2-D Dynamic Programming | Hard]
LeetCode: 1463 - https://leetcode.com/problems/cherry-pickup-ii/

--- PROBLEM STATEMENT ---
Given a rows x cols grid where grid[i][j] is the number of cherries in that cell, two robots
collect cherries. Robot #1 starts at the top-left (0,0), Robot #2 at the top-right (0,cols-1).
Both move down each step and can shift to one of three columns below (left-diagonal, straight,
right-diagonal), staying in bounds. When a robot passes through a cell it collects its cherries;
if both robots are on the same cell, the cherries are counted only once. Both robots must reach
the bottom row. Return the maximum cherries the two robots can collect together.

Constraints:
- rows == grid.length, cols == grid[i].length
- 2 <= rows, cols <= 70
- 0 <= grid[i][j] <= 100

Example:
  Input: grid = [[3,1,1],[2,5,1],[1,5,5],[2,1,1]]
  Output: 24

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Independently maximizing each robot's path is wrong because they share cells. The naive correct
approach explores all combinations of the two robots' column choices row by row: each robot has
up to 3 moves per step, giving 9^rows combinations - exponential and infeasible for rows up to 70.

--- OPTIMAL (how I'd explain it in an interview) ---
Both robots descend one row per step, so they are always on the same row. State is (row, col1,
col2). At each row collect grid[row][col1] + grid[row][col2] (once if col1==col2), then try all
3x3 = 9 next-column combinations and take the max for the next row. Process bottom-up (or memoized
top-down) over rows. Time O(rows * cols^2 * 9), space O(cols^2) with a rolling layer.
*/

class CherryPickupII {
    public int cherryPickup(int[][] grid) {
        int rows = grid.length, cols = grid[0].length;
        final int NEG = Integer.MIN_VALUE / 2;

        // dp[c1][c2] = best cherries from current row to bottom with robots at c1, c2
        int[][] dp = new int[cols][cols];
        for (int[] r : dp) java.util.Arrays.fill(r, NEG);
        // base: last row, robots at c1 and c2
        for (int c1 = 0; c1 < cols; c1++) {
            for (int c2 = 0; c2 < cols; c2++) {
                dp[c1][c2] = grid[rows - 1][c1] + (c1 == c2 ? 0 : grid[rows - 1][c2]);
            }
        }

        // process rows from second-to-last upward
        for (int row = rows - 2; row >= 0; row--) {
            int[][] next = new int[cols][cols];
            for (int[] r : next) java.util.Arrays.fill(r, NEG);
            for (int c1 = 0; c1 < cols; c1++) {
                for (int c2 = 0; c2 < cols; c2++) {
                    int cur = grid[row][c1] + (c1 == c2 ? 0 : grid[row][c2]);
                    int best = NEG;
                    // each robot moves to one of 3 columns (-1,0,+1)
                    for (int d1 = -1; d1 <= 1; d1++) {
                        for (int d2 = -1; d2 <= 1; d2++) {
                            int n1 = c1 + d1, n2 = c2 + d2;
                            if (n1 < 0 || n1 >= cols || n2 < 0 || n2 >= cols) continue;
                            best = Math.max(best, dp[n1][n2]);
                        }
                    }
                    next[c1][c2] = cur + best;
                }
            }
            dp = next;
        }
        // robots start at columns 0 and cols-1 in row 0
        return dp[0][cols - 1];
    }

    public static void main(String[] args) {
        CherryPickupII s = new CherryPickupII();
        System.out.println(s.cherryPickup(new int[][]{{3, 1, 1}, {2, 5, 1}, {1, 5, 5}, {2, 1, 1}})); // 24
        System.out.println(s.cherryPickup(new int[][]{
                {1, 0, 0, 0, 0, 0, 1},
                {2, 0, 0, 0, 0, 3, 0},
                {2, 0, 9, 0, 0, 0, 0},
                {0, 3, 0, 5, 4, 0, 0},
                {1, 0, 2, 3, 0, 0, 6}})); // 28
    }
}

/* COMPLEXITY: Time O(rows * cols^2 * 9), Space O(cols^2) rolling layer.
   TIPS/GOTCHAS: Both robots are always on the same row, so state is just (row, col1, col2).
   Add the shared cell's cherries only once (c1 == c2). Robots start at col 0 and col cols-1. */
