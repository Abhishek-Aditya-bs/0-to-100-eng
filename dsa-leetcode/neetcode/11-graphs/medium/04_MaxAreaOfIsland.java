/*
Problem 04: Max Area of Island  [Graphs | Medium]
LeetCode: 695 - https://leetcode.com/problems/max-area-of-island/

--- PROBLEM STATEMENT ---
You are given an m x n binary matrix grid. An island is a group of 1's (land) connected
4-directionally (horizontal or vertical). You may assume all four edges of the grid are
surrounded by water. The AREA of an island is the number of cells with value 1 in it.
Return the maximum area of an island in grid. If there is no island, return 0.
Constraints: 1 <= m,n <= 50, grid[i][j] is 0 or 1.

Example:
  Input: grid = [[0,0,1,0],[0,0,1,1],[0,0,0,0],[1,1,0,0]]
  Output: 3   (the top island has 3 cells; the bottom-left has 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could compute connectivity with union-find, then group all land cells by their root and
size each component, taking the maximum size. That works but maintaining DSU sizes and a
final grouping pass is more machinery than needed for a one-shot max query. Time is roughly
O(m*n) with the inverse-Ackermann factor; space O(m*n).

--- OPTIMAL (how I'd explain it in an interview) ---
Scan the grid; on each unvisited land cell run a flood-fill (DFS) that returns the count of
cells in that connected component, marking each visited cell as 0 to avoid recounting. Track
the running maximum of those component sizes. Every cell is visited once, so it's O(m*n)
time. The DFS returns 1 (current cell) plus the areas of its four neighbors.
*/

class MaxAreaOfIsland {
    public int maxAreaOfIsland(int[][] grid) {
        int max = 0;
        for (int r = 0; r < grid.length; r++)
            for (int c = 0; c < grid[0].length; c++)
                if (grid[r][c] == 1)               // unvisited land -> new island
                    max = Math.max(max, area(grid, r, c));
        return max;
    }

    // DFS returns the area of the island containing (r,c), sinking cells as it goes
    private int area(int[][] grid, int r, int c) {
        if (r < 0 || c < 0 || r >= grid.length || c >= grid[0].length || grid[r][c] == 0)
            return 0;
        grid[r][c] = 0; // mark visited so it isn't counted again
        return 1 + area(grid, r + 1, c) + area(grid, r - 1, c)
                 + area(grid, r, c + 1) + area(grid, r, c - 1);
    }

    public static void main(String[] args) {
        MaxAreaOfIsland sol = new MaxAreaOfIsland();
        int[][] g = {{0,0,1,0},{0,0,1,1},{0,0,0,0},{1,1,0,0}};
        System.out.println(sol.maxAreaOfIsland(g)); // expected 3
        System.out.println(sol.maxAreaOfIsland(new int[][]{{0,0},{0,0}})); // expected 0
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) recursion stack worst case.
   TIPS/GOTCHAS: Return 0 for out-of-bounds/water so the +1 accumulation stays correct.
   Same template as Number of Islands but DFS returns a size instead of just marking. */
