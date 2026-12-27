/*
Problem 03: Number of Islands  [Graphs | Medium]
LeetCode: 200 - https://leetcode.com/problems/number-of-islands/

--- PROBLEM STATEMENT ---
Given an m x n 2D binary grid which represents a map of '1's (land) and '0's (water),
return the number of islands. An island is surrounded by water and is formed by
connecting adjacent lands horizontally or vertically. You may assume all four edges of
the grid are all surrounded by water.
Constraints: 1 <= m,n <= 300, grid[i][j] is '0' or '1'.

Example:
  Input: grid = [['1','1','0','0'],['1','1','0','0'],['0','0','1','0'],['0','0','0','1']]
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The "naive" idea is to use a union-find / DSU where every land cell starts in its own set
and we union adjacent land cells; the number of distinct roots among land cells is the
answer. This works in near O(m*n) with path compression but adds DSU bookkeeping overhead
and is conceptually heavier than necessary for a simple connectivity count. Space is O(m*n).

--- OPTIMAL (how I'd explain it in an interview) ---
Scan every cell; when I hit an unvisited '1', that's a new island, so I increment the
counter and flood-fill (DFS/BFS) all connected land, marking it visited (e.g. overwrite to
'0') so it isn't counted again. Each cell is touched at most a constant number of times, so
the whole grid is processed in O(m*n) time. I use DFS here; an explicit BFS queue avoids
deep recursion on huge grids.
*/

class NumberOfIslands {
    public int numIslands(char[][] grid) {
        int m = grid.length, n = grid[0].length, islands = 0;
        for (int r = 0; r < m; r++) {
            for (int c = 0; c < n; c++) {
                if (grid[r][c] == '1') { // start of an unvisited island
                    islands++;
                    sink(grid, r, c);    // flood-fill to mark the whole island visited
                }
            }
        }
        return islands;
    }

    // DFS that "sinks" connected land cells by overwriting them with water
    private void sink(char[][] grid, int r, int c) {
        if (r < 0 || c < 0 || r >= grid.length || c >= grid[0].length || grid[r][c] != '1')
            return;
        grid[r][c] = '0';        // mark visited
        sink(grid, r + 1, c);    // down
        sink(grid, r - 1, c);    // up
        sink(grid, r, c + 1);    // right
        sink(grid, r, c - 1);    // left
    }

    public static void main(String[] args) {
        NumberOfIslands sol = new NumberOfIslands();
        char[][] g = {
            {'1','1','0','0'},
            {'1','1','0','0'},
            {'0','0','1','0'},
            {'0','0','0','1'}
        };
        System.out.println(sol.numIslands(g)); // expected 3
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) worst case (recursion stack / BFS queue).
   TIPS/GOTCHAS: Mutating the grid avoids a separate visited[] array; mention BFS as the
   safer choice for very large grids to avoid stack overflow. Only 4-directional moves. */
