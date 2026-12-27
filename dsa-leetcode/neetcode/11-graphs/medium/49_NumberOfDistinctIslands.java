/*
Problem 49: Number of Distinct Islands  [Graphs | Medium]
LeetCode: 694 - https://leetcode.com/problems/number-of-distinct-islands/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a 2D binary grid where 1 = land and 0 = water, an island is a maximal group of 1's
connected 4-directionally (up/down/left/right). Two islands are considered the SAME if and only
if one can be TRANSLATED (shifted, but not rotated or reflected) to exactly overlap the other.
Return the number of DISTINCT island shapes.
Constraints: 1 <= m, n <= 50; grid[i][j] is 0 or 1.

Example:
Input: grid = [[1,1,0,0,0],
               [1,1,0,0,0],
               [0,0,0,1,1],
               [0,0,0,1,1]]
Output: 1
Explanation: Both islands are 2x2 squares; one is a pure translation of the other -> 1 distinct.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Find each island with DFS/BFS and store its set of absolute cell coordinates. Then compare every
pair of islands by trying all possible translations to see if their coordinate sets match. With k
islands this pairwise translate-and-compare is roughly O(k^2 * cells) and is awkward to implement
correctly. It works but is needlessly expensive.

--- OPTIMAL (how I'd explain it in an interview) ---
Give each island a canonical signature that is translation-invariant, then count distinct
signatures with a HashSet. Two clean signature choices: (a) NORMALIZED coordinates — record every
cell relative to the island's top-left-most cell (subtract the first/anchor cell), or (b) the DFS
PATH shape — record the sequence of moves (e.g. 'U','D','L','R') plus a back marker so different
shapes can't alias. I use the relative-coordinate signature: DFS each unvisited land cell, collect
(r-r0, c-c0) for all its cells, turn that into a string key, and add to a set. Answer = set size.
O(m*n) time, O(m*n) space.
*/

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class NumberOfDistinctIslands {

    public int numDistinctIslands(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        boolean[][] visited = new boolean[m][n];
        Set<String> shapes = new HashSet<>();

        for (int r = 0; r < m; r++) {
            for (int c = 0; c < n; c++) {
                if (grid[r][c] == 1 && !visited[r][c]) {
                    List<int[]> cells = new ArrayList<>();
                    dfs(grid, visited, r, c, cells);      // gather all cells of this island
                    shapes.add(canonical(cells, r, c));   // translation-invariant signature
                }
            }
        }
        return shapes.size();
    }

    private void dfs(int[][] grid, boolean[][] visited, int r, int c, List<int[]> cells) {
        int m = grid.length, n = grid[0].length;
        if (r < 0 || c < 0 || r >= m || c >= n || visited[r][c] || grid[r][c] == 0) return;
        visited[r][c] = true;
        cells.add(new int[]{r, c});
        dfs(grid, visited, r + 1, c, cells);
        dfs(grid, visited, r - 1, c, cells);
        dfs(grid, visited, r, c + 1, cells);
        dfs(grid, visited, r, c - 1, cells);
    }

    // normalize every cell against the island's anchor (r0,c0) -> shape independent of position
    private String canonical(List<int[]> cells, int r0, int c0) {
        StringBuilder sb = new StringBuilder();
        for (int[] cell : cells) {
            sb.append(cell[0] - r0).append(',').append(cell[1] - c0).append(';');
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        NumberOfDistinctIslands s = new NumberOfDistinctIslands();
        System.out.println(s.numDistinctIslands(new int[][]{
                {1, 1, 0, 0, 0},
                {1, 1, 0, 0, 0},
                {0, 0, 0, 1, 1},
                {0, 0, 0, 1, 1}})); // 1

        System.out.println(s.numDistinctIslands(new int[][]{
                {1, 1, 0, 1, 1},
                {1, 0, 0, 0, 0},
                {0, 0, 0, 0, 1},
                {1, 1, 0, 1, 1}})); // 3
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n).
   TIPS/GOTCHAS: "Distinct" = up to TRANSLATION only (no rotation/reflection). The anchor must be
   the FIRST cell visited by DFS for relative coords to be consistent. A path-signature with a
   back-track marker also works and avoids storing all coordinates. */
