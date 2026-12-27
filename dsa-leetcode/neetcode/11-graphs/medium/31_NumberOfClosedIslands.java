/*
Problem 31: Number of Closed Islands  [Graphs | Medium]
LeetCode: 1254 - https://leetcode.com/problems/number-of-closed-islands/

--- PROBLEM STATEMENT ---
Given a 2D grid of 0s (land) and 1s (water), an island is a maximal group of
4-directionally connected 0s. A CLOSED island is an island that is entirely
surrounded by water on all sides (i.e., none of its land cells touch the grid
border). Return the number of closed islands.

Constraints:
- 1 <= grid.length, grid[0].length <= 100
- grid[i][j] is 0 (land) or 1 (water).

Example:
Input: grid = {{1,1,1,1,1,1,1,0},
               {1,0,0,0,0,1,1,0},
               {1,0,1,0,1,1,1,0},
               {1,0,0,0,0,1,0,1},
               {1,1,1,1,1,1,1,0}}
Output: 2
(The land touching the border is not closed; only 2 islands are fully enclosed.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every land cell I could flood-fill the whole island it belongs to, collect
all its cells, and then check whether any of those cells sits on the border.
If none do, it's closed. The flood-fill already touches each cell once, so the
overall work is O(m*n), but the "naive" extra step of separately scanning the
collected cells for border membership is unnecessary bookkeeping. Space is
O(m*n) for the recursion/visited tracking.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: any island connected to the border can never be closed. So first I
flood-fill (sink to water) every land cell reachable from the four borders;
those are disqualified up front. After that, every remaining land cell belongs
to a closed island. I then scan the interior, and each time I hit unvisited land
I run one DFS to sink the whole island and count it once. This is a single pass
O(m*n) with O(m*n) recursion-stack space.
*/

class NumberOfClosedIslands {

    // Sink an island starting at (r,c): turn all connected 0s into 1s (water).
    private static void dfs(int[][] grid, int r, int c) {
        int m = grid.length, n = grid[0].length;
        // Out of bounds or already water -> stop.
        if (r < 0 || c < 0 || r >= m || c >= n || grid[r][c] == 1) return;
        grid[r][c] = 1;            // mark this land as visited by sinking it
        dfs(grid, r + 1, c);       // explore 4 directions
        dfs(grid, r - 1, c);
        dfs(grid, r, c + 1);
        dfs(grid, r, c - 1);
    }

    public static int closedIsland(int[][] grid) {
        int m = grid.length, n = grid[0].length;

        // Step 1: sink every land cell connected to the border (not closed).
        for (int i = 0; i < m; i++) {
            if (grid[i][0] == 0) dfs(grid, i, 0);
            if (grid[i][n - 1] == 0) dfs(grid, i, n - 1);
        }
        for (int j = 0; j < n; j++) {
            if (grid[0][j] == 0) dfs(grid, 0, j);
            if (grid[m - 1][j] == 0) dfs(grid, m - 1, j);
        }

        // Step 2: every remaining island is fully enclosed; count each once.
        int count = 0;
        for (int i = 1; i < m - 1; i++) {
            for (int j = 1; j < n - 1; j++) {
                if (grid[i][j] == 0) {
                    count++;        // found a new closed island
                    dfs(grid, i, j); // sink it so we don't recount
                }
            }
        }
        return count;
    }

    public static void main(String[] args) {
        int[][] grid = {
            {1,1,1,1,1,1,1,0},
            {1,0,0,0,0,1,1,0},
            {1,0,1,0,1,1,1,0},
            {1,0,0,0,0,1,0,1},
            {1,1,1,1,1,1,1,0}
        };
        System.out.println("Closed islands: " + closedIsland(grid)); // 2

        int[][] grid2 = {
            {0,0,1,0,0},
            {0,1,0,1,0},
            {0,1,1,1,0}
        };
        System.out.println("Closed islands: " + closedIsland(grid2)); // 1
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) recursion stack worst case.
   TIPS/GOTCHAS: Mutating the grid is the simplest "visited" marker; clear the
   border-connected land FIRST, otherwise you'd wrongly count border-touching islands. */
