/*
Problem 09: Count Sub Islands  [Graphs | Medium]
LeetCode: 1905 - https://leetcode.com/problems/count-sub-islands/

--- PROBLEM STATEMENT ---
You are given two m x n binary matrices grid1 and grid2, containing only 0s (water) and 1s
(land). An island is a 4-directionally connected group of 1s. An island in grid2 is a
"sub-island" if there is an island in grid1 that COMPLETELY CONTAINS it, i.e. EVERY cell of
the grid2 island is also land (1) in grid1 at the same position. Return the number of
sub-islands in grid2.
Constraints: m == grid1.length == grid2.length, n cols equal, 1 <= m,n <= 500, cells in {0,1}.

Example:
  Input: grid1 = [[1,1,1,0,0],[0,1,1,1,1],[0,0,0,0,0],[1,0,0,0,0],[1,1,0,1,1]]
         grid2 = [[1,1,1,0,0],[0,0,1,1,1],[0,1,0,0,0],[1,0,1,1,0],[0,1,0,1,0]]
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate each island in grid2 (via flood-fill), collect all its cells, then for each cell
check that grid1 has land there; count the island only if all checks pass. This is correct and
already O(m*n) overall, but a naive variant first counts then re-verifies in a second sweep,
or stops the DFS early on a mismatch and miscounts cells. Space O(m*n).

--- OPTIMAL (how I'd explain it in an interview) ---
For every unvisited grid2 island, flood-fill its ENTIRE component (don't stop early), marking
cells visited, while accumulating a boolean of whether ALL cells also have land in grid1. The
trick is to keep exploring all four directions even after finding a violating cell, so the
whole island gets marked exactly once; just AND the "is sub-island" flag. Increment the count
when the completed flood-fill reports every cell was contained in grid1. O(m*n) time/space.
*/

class CountSubIslands {
    public int countSubIslands(int[][] grid1, int[][] grid2) {
        int count = 0;
        for (int r = 0; r < grid2.length; r++)
            for (int c = 0; c < grid2[0].length; c++)
                if (grid2[r][c] == 1)                 // unvisited grid2 island
                    if (dfs(grid1, grid2, r, c)) count++;
        return count;
    }

    // Flood-fills the whole grid2 island; returns true iff EVERY cell is land in grid1.
    // Must explore all neighbors regardless of mismatch so the island is fully marked.
    private boolean dfs(int[][] grid1, int[][] grid2, int r, int c) {
        if (r < 0 || c < 0 || r >= grid2.length || c >= grid2[0].length || grid2[r][c] == 0)
            return true; // out of bounds / water doesn't violate containment
        grid2[r][c] = 0; // mark visited

        boolean isSub = grid1[r][c] == 1; // this cell must be land in grid1
        // AND with all four directions; call each explicitly (no short-circuit) to mark fully
        isSub &= dfs(grid1, grid2, r + 1, c);
        isSub &= dfs(grid1, grid2, r - 1, c);
        isSub &= dfs(grid1, grid2, r, c + 1);
        isSub &= dfs(grid1, grid2, r, c - 1);
        return isSub;
    }

    public static void main(String[] args) {
        CountSubIslands sol = new CountSubIslands();
        int[][] g1 = {{1,1,1,0,0},{0,1,1,1,1},{0,0,0,0,0},{1,0,0,0,0},{1,1,0,1,1}};
        int[][] g2 = {{1,1,1,0,0},{0,0,1,1,1},{0,1,0,0,0},{1,0,1,1,0},{0,1,0,1,0}};
        System.out.println(sol.countSubIslands(g1, g2)); // expected 3
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) recursion stack.
   TIPS/GOTCHAS: Use &= (bitwise/non-short-circuit AND) so the DFS still visits & marks the
   entire island even after a mismatch; using && would skip cells and over/under-count. */
