/*
Problem 13: Minimum Number of Days to Disconnect Island  [Advanced Graphs | Hard]
LeetCode: 1568 - https://leetcode.com/problems/minimum-number-of-days-to-disconnect-island/

--- PROBLEM STATEMENT ---
Given an m x n binary grid where 1 = land and 0 = water. An island is a
4-directionally connected group of 1s. The grid is "connected" if it has
EXACTLY ONE island. In one day you may change any single land cell (1) to water
(0). Return the minimum number of days to make the grid disconnected (zero
islands or >= 2 islands).
Constraints: 1 <= m, n <= 30; grid[i][j] in {0,1}.

Worked Example:
  Input:  grid = [[0,1,1,0],[0,1,1,0],[0,0,0,0]]
  Output: 2
  (A 2x2 block of land has no single articulation point; removing 2 cells
   disconnects it.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
We could try removing every subset of cells and count islands, but that's
exponential. A smarter brute force: try removing each single cell (k=1) and
check connectivity, then each pair (k=2). Since the answer is provably at most 2,
we never need to try k=3. Trying all single cells is O(cells * grid-scan) and all
pairs is O(cells^2 * grid-scan) - acceptable given the 30x30 bound but the pair
loop is the wasteful part if avoidable.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is the answer is always 0, 1, or 2. It's 0 if the grid already
has 0 or >= 2 islands. It's 1 if there exists an articulation point - a single
land cell whose removal splits the island (or leaves a single-cell island that
becomes 0). Otherwise it's 2, because any connected blob of land can always be
disconnected by removing a corner cell and one of its neighbors (at most 2 cells
on the "perimeter"). So we: count islands; if not exactly 1, return 0; else try
removing each land cell once and recount - if any yields a non-1 count, return 1;
else return 2.
*/

class MinimumNumberOfDaysToDisconnectIsland {

    public int minDays(int[][] grid) {
        // Already disconnected (0 or >= 2 islands)?
        if (countIslands(grid) != 1) return 0;

        int m = grid.length, n = grid[0].length;
        // Try removing exactly one cell - if it disconnects, answer is 1.
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (grid[i][j] == 1) {
                    grid[i][j] = 0;                          // remove
                    if (countIslands(grid) != 1) {           // disconnected!
                        grid[i][j] = 1;                      // restore
                        return 1;
                    }
                    grid[i][j] = 1;                          // restore
                }
            }
        }
        // No single cut works; a 2-cell cut always exists.
        return 2;
    }

    // Count connected components of land using flood-fill on a copy.
    private int countIslands(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        boolean[][] seen = new boolean[m][n];
        int count = 0;
        for (int i = 0; i < m; i++)
            for (int j = 0; j < n; j++)
                if (grid[i][j] == 1 && !seen[i][j]) {
                    count++;
                    dfs(grid, seen, i, j);
                    if (count > 1) return count; // early exit: already >= 2
                }
        return count;
    }

    private void dfs(int[][] grid, boolean[][] seen, int i, int j) {
        int m = grid.length, n = grid[0].length;
        if (i < 0 || j < 0 || i >= m || j >= n || seen[i][j] || grid[i][j] == 0) return;
        seen[i][j] = true;
        dfs(grid, seen, i + 1, j);
        dfs(grid, seen, i - 1, j);
        dfs(grid, seen, i, j + 1);
        dfs(grid, seen, i, j - 1);
    }

    public static void main(String[] args) {
        MinimumNumberOfDaysToDisconnectIsland s = new MinimumNumberOfDaysToDisconnectIsland();
        System.out.println(s.minDays(new int[][]{{0,1,1,0},{0,1,1,0},{0,0,0,0}})); // 2
        System.out.println(s.minDays(new int[][]{{1,1}}));                          // 2
        System.out.println(s.minDays(new int[][]{{1,0,1,0}}));                      // 0 (2 islands)
    }
}

/* COMPLEXITY: Time O((m*n)^2) - remove each cell then recount islands. Space O(m*n).
   TIPS/GOTCHAS: Answer is provably <= 2; never search for 3-cell cuts. Treat 0 OR
   >=2 islands as "disconnected". */
