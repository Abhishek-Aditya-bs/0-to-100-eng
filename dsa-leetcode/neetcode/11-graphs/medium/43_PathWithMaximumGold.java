/*
Problem 43: Path with Maximum Gold  [Graphs | Medium]
LeetCode: 1219 - https://leetcode.com/problems/path-with-maximum-gold/

--- PROBLEM STATEMENT ---
In a gold mine grid of size m x n, each cell grid[i][j] is the amount of gold there (0 means
empty). Collect the maximum gold under these rules: every time you move to a cell you collect
all its gold; from a cell you can walk up/down/left/right to an adjacent cell; you cannot visit
the same cell more than once; you cannot step on a cell with 0 gold. You may START and STOP at
any cell that has gold.
Constraints: 1 <= m, n <= 15; 0 <= grid[i][j] <= 100; at most 25 cells contain gold.

Example:
Input: grid = [[0,6,0],[5,8,7],[0,9,0]]
Output: 24
Explanation: Path 9 -> 8 -> 7 collects 9+8+7 = 24.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There is no closed-form shortcut: because any gold cell can be a start and you may not revisit
cells, you must explore paths. The naive idea is the same as the optimal one — exhaustive DFS
backtracking from every gold cell. The branching factor is up to 4 per step and paths can be as
long as the number of gold cells (<= 25), so worst case is roughly O(m*n*4^k); the tight
constraints (<=25 gold cells) are what make this feasible.

--- OPTIMAL (how I'd explain it in an interview) ---
DFS with backtracking starting from each cell that has gold. At a cell, add its gold, mark it
visited (set to 0 temporarily), recurse into the four neighbors keeping the best result, then
RESTORE the cell's value on the way out (backtrack) so other starting paths can reuse it. We try
every gold cell as a start and take the global maximum. Marking-and-restoring avoids a separate
visited array. Constraints (<=25 gold cells) keep the exponential search small.
*/

class PathWithMaximumGold {

    public int getMaximumGold(int[][] grid) {
        int best = 0;
        // try starting a path at every gold cell
        for (int r = 0; r < grid.length; r++) {
            for (int c = 0; c < grid[0].length; c++) {
                if (grid[r][c] != 0) {
                    best = Math.max(best, dfs(grid, r, c));
                }
            }
        }
        return best;
    }

    private int dfs(int[][] grid, int r, int c) {
        // out of bounds or empty cell -> contributes nothing
        if (r < 0 || c < 0 || r >= grid.length || c >= grid[0].length || grid[r][c] == 0) return 0;

        int gold = grid[r][c];
        grid[r][c] = 0; // mark visited so we don't revisit it within this path

        // explore all 4 directions, keep the most gold any single continuation yields
        int down  = dfs(grid, r + 1, c);
        int up    = dfs(grid, r - 1, c);
        int right = dfs(grid, r, c + 1);
        int left  = dfs(grid, r, c - 1);
        int bestNeighbor = Math.max(Math.max(down, up), Math.max(right, left));

        grid[r][c] = gold; // backtrack: restore for other starting paths
        return gold + bestNeighbor;
    }

    public static void main(String[] args) {
        PathWithMaximumGold s = new PathWithMaximumGold();
        System.out.println(s.getMaximumGold(new int[][]{{0, 6, 0}, {5, 8, 7}, {0, 9, 0}})); // 24
        System.out.println(s.getMaximumGold(new int[][]{
                {1, 0, 7}, {2, 0, 6}, {3, 4, 5}, {0, 3, 0}, {9, 0, 20}})); // 28
    }
}

/* COMPLEXITY: Time O(m*n*4^k) worst case (k = gold cells), Space O(k) recursion depth.
   TIPS/GOTCHAS: Must backtrack (restore cell value) since paths can start anywhere. Skip 0 cells
   entirely. No need for a separate visited matrix — set the cell to 0 during recursion. */
