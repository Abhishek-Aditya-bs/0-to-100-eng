/*
Problem 10: Pacific Atlantic Water Flow  [Graphs | Medium]
LeetCode: 417 - https://leetcode.com/problems/pacific-atlantic-water-flow/

--- PROBLEM STATEMENT ---
There is an m x n rectangular island that borders both the Pacific Ocean (top and left edges)
and the Atlantic Ocean (bottom and right edges). The island is given as an m x n integer
matrix heights where heights[r][c] is the height above sea level of cell (r,c). Water can flow
from a cell to a 4-directionally adjacent cell with height LESS THAN OR EQUAL to the current
cell's height. Return a list of grid coordinates [r,c] from which rain water can flow to BOTH
the Pacific and the Atlantic oceans.
Constraints: 1 <= m,n <= 200, 0 <= heights[r][c] <= 10^5.

Example:
  Input: heights = [[1,2,2,3,5],[3,2,3,4,4],[2,4,5,3,1],[6,7,1,4,5],[5,1,1,2,4]]
  Output: [[0,4],[1,3],[1,4],[2,2],[3,0],[3,1],[4,0]]  (order may vary)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each cell, run a DFS/BFS to see whether water can reach the Pacific edges AND, separately,
the Atlantic edges, following the "downhill-or-equal" rule. With m*n starting cells and an
O(m*n) search each, this is O((m*n)^2) time, which is too slow for a 200x200 grid. Space O(m*n).

--- OPTIMAL (how I'd explain it in an interview) ---
Reverse the problem: instead of asking which cells can reach an ocean, ask which cells the
ocean can reach by flowing UPHILL (current <= neighbor). Run a multi-source flood-fill from all
Pacific border cells marking everything reachable into a `pacific` set, and another from all
Atlantic border cells into an `atlantic` set. Any cell present in BOTH sets can drain to both
oceans. Two traversals over the grid give O(m*n) time and O(m*n) space.
*/

import java.util.*;

class PacificAtlanticWaterFlow {
    private static final int[][] DIRS = {{1,0},{-1,0},{0,1},{0,-1}};
    private int m, n;
    private int[][] h;

    public List<List<Integer>> pacificAtlantic(int[][] heights) {
        h = heights; m = heights.length; n = heights[0].length;
        boolean[][] pacific = new boolean[m][n];  // reachable from Pacific (top/left)
        boolean[][] atlantic = new boolean[m][n]; // reachable from Atlantic (bottom/right)

        // Flow uphill inward from the two Pacific borders (top row, left column)
        for (int c = 0; c < n; c++) { dfs(0, c, pacific); dfs(m - 1, c, atlantic); }
        for (int r = 0; r < m; r++) { dfs(r, 0, pacific); dfs(r, n - 1, atlantic); }

        // Cells reachable by BOTH oceans drain to both
        List<List<Integer>> result = new ArrayList<>();
        for (int r = 0; r < m; r++)
            for (int c = 0; c < n; c++)
                if (pacific[r][c] && atlantic[r][c])
                    result.add(List.of(r, c));
        return result;
    }

    // Reverse flood-fill: from an ocean cell we may move to a neighbor with height >= current
    private void dfs(int r, int c, boolean[][] visited) {
        visited[r][c] = true;
        for (int[] d : DIRS) {
            int nr = r + d[0], nc = c + d[1];
            if (nr >= 0 && nc >= 0 && nr < m && nc < n
                    && !visited[nr][nc] && h[nr][nc] >= h[r][c]) // uphill-or-equal flow back
                dfs(nr, nc, visited);
        }
    }

    public static void main(String[] args) {
        PacificAtlanticWaterFlow sol = new PacificAtlanticWaterFlow();
        int[][] heights = {
            {1,2,2,3,5},
            {3,2,3,4,4},
            {2,4,5,3,1},
            {6,7,1,4,5},
            {5,1,1,2,4}
        };
        System.out.println(sol.pacificAtlantic(heights));
        // expected (any order): [0,4],[1,3],[1,4],[2,2],[3,0],[3,1],[4,0]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the two visited matrices + recursion.
   TIPS/GOTCHAS: Reverse the flow direction (>= when searching from the ocean inward) — this is
   the key insight that turns O((m*n)^2) into O(m*n). Border cells trivially reach their ocean. */
