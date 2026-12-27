/*
Problem 32: Number of Enclaves  [Graphs | Medium]
LeetCode: 1020 - https://leetcode.com/problems/number-of-enclaves/

--- PROBLEM STATEMENT ---
Given an m x n binary matrix grid where 0 = sea and 1 = land. A move consists of
walking from one land cell to another 4-directionally adjacent land cell, or
walking off the boundary of the grid. Return the number of land cells from which
you CANNOT walk off the boundary of the grid in any number of moves.

Constraints:
- 1 <= m, n <= 500
- grid[i][j] is 0 or 1.

Example:
Input: grid = {{0,0,0,0},
               {1,0,1,0},
               {0,1,1,0},
               {0,0,0,0}}
Output: 3
(The 1s in the middle block cannot reach the boundary; the lone (1,0) cell can.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each land cell run a BFS/DFS to test whether it can reach any boundary cell;
if it never escapes, count it. Each search is O(m*n), and doing one per land cell
makes it O((m*n)^2) in the worst case, which is far too slow for 500x500 grids.
Space is O(m*n) per search.

--- OPTIMAL (how I'd explain it in an interview) ---
Invert the problem: instead of asking which cells escape, flood-fill from the
boundary inward. Any land cell connected to a border land cell can walk off, so
sink (set to 0) every land cell reachable from the four edges. After that pass,
every remaining 1 is an enclave that cannot escape. Sum them up. This is a single
O(m*n) flood-fill plus an O(m*n) count, with O(m*n) stack/queue space.
*/

class NumberOfEnclaves {

    // Sink all land reachable from (r,c) by setting it to 0.
    private static void dfs(int[][] grid, int r, int c) {
        int m = grid.length, n = grid[0].length;
        if (r < 0 || c < 0 || r >= m || c >= n || grid[r][c] == 0) return;
        grid[r][c] = 0;            // remove this escaping land
        dfs(grid, r + 1, c);
        dfs(grid, r - 1, c);
        dfs(grid, r, c + 1);
        dfs(grid, r, c - 1);
    }

    public static int numEnclaves(int[][] grid) {
        int m = grid.length, n = grid[0].length;

        // Step 1: remove all land connected to the boundary.
        for (int i = 0; i < m; i++) {
            dfs(grid, i, 0);
            dfs(grid, i, n - 1);
        }
        for (int j = 0; j < n; j++) {
            dfs(grid, 0, j);
            dfs(grid, m - 1, j);
        }

        // Step 2: remaining 1s are trapped enclaves.
        int count = 0;
        for (int i = 0; i < m; i++)
            for (int j = 0; j < n; j++)
                if (grid[i][j] == 1) count++;
        return count;
    }

    public static void main(String[] args) {
        int[][] grid = {
            {0,0,0,0},
            {1,0,1,0},
            {0,1,1,0},
            {0,0,0,0}
        };
        System.out.println("Enclaves: " + numEnclaves(grid)); // 3

        int[][] grid2 = {
            {0,1,1,0},
            {0,0,1,0},
            {0,0,1,0},
            {0,0,0,0}
        };
        System.out.println("Enclaves: " + numEnclaves(grid2)); // 0 (all reach top/right edge)
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n).
   TIPS/GOTCHAS: Same border-flood pattern as Closed Islands but you COUNT cells,
   not islands. For 500x500, recursion depth can be large; an explicit stack/BFS
   avoids stack-overflow risk. */
