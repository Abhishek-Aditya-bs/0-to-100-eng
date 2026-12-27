/*
Problem 01: Longest Increasing Path In a Matrix  [2-D Dynamic Programming | Hard]
LeetCode: 329 - https://leetcode.com/problems/longest-increasing-path-in-a-matrix/

--- PROBLEM STATEMENT ---
Given an m x n integers matrix, return the length of the longest increasing path in matrix.
From each cell you can move in four directions: left, right, up, or down. You may NOT move
diagonally or move outside the boundary (wrap-around is not allowed). Every step must go to a
strictly greater value.
Constraints: 1 <= m, n <= 200; 0 <= matrix[i][j] <= 2^31 - 1.

Example:
  Input:  [[9,9,4],[6,6,8],[2,1,1]]
  Output: 4   (the path 1 -> 2 -> 6 -> 9 has length 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
From every cell run a DFS that explores all strictly-increasing neighbor paths and tracks the
maximum depth reached. Because each cell triggers an independent search and paths overlap
heavily, the same sub-paths are recomputed many times. In the worst case this is exponential
in the number of cells, far too slow for a 200x200 grid.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the longest increasing path STARTING at a cell depends only on that cell
(its value forces which neighbors are reachable), so it is a pure function of the cell -> memoize
it. I run DFS from each cell but cache memo[r][c] = longest path starting there. Because edges
only go from smaller to larger values, the graph is a DAG, so there are no cycles and memoization
is well-defined. Each cell is computed once, giving O(m*n) work. Answer is the max over all cells.

*/

class LongestIncreasingPathInaMatrix {
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public int longestIncreasingPath(int[][] matrix) {
        if (matrix == null || matrix.length == 0) return 0;
        int m = matrix.length, n = matrix[0].length;
        int[][] memo = new int[m][n]; // memo[r][c] = longest increasing path starting at (r,c); 0 = uncomputed
        int best = 0;
        for (int r = 0; r < m; r++)
            for (int c = 0; c < n; c++)
                best = Math.max(best, dfs(matrix, r, c, memo)); // try every cell as a start
        return best;
    }

    private int dfs(int[][] matrix, int r, int c, int[][] memo) {
        if (memo[r][c] != 0) return memo[r][c]; // already solved this cell
        int m = matrix.length, n = matrix[0].length;
        int longest = 1; // the cell itself counts as length 1
        for (int[] d : DIRS) {
            int nr = r + d[0], nc = c + d[1];
            // only move to in-bounds, strictly larger neighbor (guarantees DAG, no cycles)
            if (nr >= 0 && nr < m && nc >= 0 && nc < n && matrix[nr][nc] > matrix[r][c]) {
                longest = Math.max(longest, 1 + dfs(matrix, nr, nc, memo));
            }
        }
        memo[r][c] = longest; // cache before returning
        return longest;
    }

    public static void main(String[] args) {
        LongestIncreasingPathInaMatrix s = new LongestIncreasingPathInaMatrix();
        System.out.println(s.longestIncreasingPath(new int[][]{{9, 9, 4}, {6, 6, 8}, {2, 1, 1}})); // 4
        System.out.println(s.longestIncreasingPath(new int[][]{{3, 4, 5}, {3, 2, 6}, {2, 2, 1}})); // 4 (3->4->5->6)
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for memo + recursion stack.
   TIPS/GOTCHAS: Strictly-increasing edges make it a DAG so plain memoization works (no visited set needed).
   Don't reset memo per start cell - share it across all starts. */
