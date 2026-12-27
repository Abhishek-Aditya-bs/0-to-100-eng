/*
Problem 05: Maximum Number of Fish in a Grid  [Graphs | Medium]
LeetCode: 2658 - https://leetcode.com/problems/maximum-number-of-fish-in-a-grid/

--- PROBLEM STATEMENT ---
There is a 0-indexed 2D matrix grid of size m x n where (r,c) represents:
  - a LAND cell if grid[r][c] == 0, or
  - a WATER cell containing grid[r][c] fish if grid[r][c] > 0.
A fisher can start at any WATER cell and may repeatedly do either: catch all fish at the
current cell, or move to an ADJACENT water cell (4-directionally). Return the maximum number
of fish the fisher can catch if they choose their starting cell optimally, or 0 if no water.
Constraints: 1 <= m,n <= 10, 0 <= grid[i][j] <= 10.

Example:
  Input: grid = [[0,2,1,0],[4,0,0,3],[1,0,0,4],[0,3,2,0]]
  Output: 7
  (Start at (1,3)=3, move to (2,3)=4 -> total 7; no larger connected water region.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively, treat every water cell as a potential start and run a full traversal from it,
summing reachable fish, then take the max over all starts. Since the reachable set from any
cell is just its connected water component, this recomputes the same component sum once per
cell in it, giving O((m*n)^2) work. Space is O(m*n).

--- OPTIMAL (how I'd explain it in an interview) ---
Because the fisher can move freely within connected water, the total catchable from any
start equals the SUM of fish in its entire connected water component. So this reduces to:
find each connected component of water cells (4-directional) and sum its fish, then return
the largest component sum. One flood-fill per unvisited water cell, marking visited cells to
0, gives O(m*n) time and O(m*n) space.
*/

class MaximumNumberOfFishInAGrid {
    public int findMaxFish(int[][] grid) {
        int max = 0;
        for (int r = 0; r < grid.length; r++)
            for (int c = 0; c < grid[0].length; c++)
                if (grid[r][c] > 0)                       // unvisited water region
                    max = Math.max(max, dfs(grid, r, c));
        return max;
    }

    // DFS sums all fish in the connected water component containing (r,c)
    private int dfs(int[][] grid, int r, int c) {
        if (r < 0 || c < 0 || r >= grid.length || c >= grid[0].length || grid[r][c] == 0)
            return 0; // out of bounds or land/visited contributes nothing
        int fish = grid[r][c];
        grid[r][c] = 0; // mark visited (becomes land) to prevent recounting
        return fish + dfs(grid, r + 1, c) + dfs(grid, r - 1, c)
                    + dfs(grid, r, c + 1) + dfs(grid, r, c - 1);
    }

    public static void main(String[] args) {
        MaximumNumberOfFishInAGrid sol = new MaximumNumberOfFishInAGrid();
        int[][] g = {{0,2,1,0},{4,0,0,3},{1,0,0,4},{0,3,2,0}};
        System.out.println(sol.findMaxFish(g)); // expected 7
        System.out.println(sol.findMaxFish(new int[][]{{1,0,0},{0,0,0},{0,0,2}})); // expected 2
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n).
   TIPS/GOTCHAS: Key reduction is "max catch == largest connected-water-component fish sum".
   Treating 0 as both land and the visited marker keeps the DFS simple. */
