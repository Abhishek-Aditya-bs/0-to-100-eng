/*
Problem 19: Path With Maximum Minimum Value  [Heap / Priority Queue | Medium]
LeetCode: 1102 - https://leetcode.com/problems/path-with-maximum-minimum-value/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an m x n integer matrix grid, find a path from the top-left cell (0,0) to the bottom-right cell
(m-1, n-1) moving only in the 4 cardinal directions (up/down/left/right). The "score" of a path is the
MINIMUM value among all cells on that path. Return the maximum possible score over all such paths.
Constraints: 1 <= m, n <= 100; 0 <= grid[i][j] <= 1e9.

Example:
  Input:  grid = [[5,4,5],[1,2,6],[7,4,6]]
  Output: 4
  Explanation: best path is 5 -> 4 -> 5 -> 6 -> 6 (down the right side); its minimum cell value is 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all simple paths from (0,0) to (m-1,n-1) via DFS/backtracking, track the minimum cell value
on each, and keep the maximum of those minima. The number of distinct paths is exponential in the grid
size, so this blows up well before 100x100. Even with memoization the "minimum-so-far" state makes
caching awkward, so the plain enumeration is impractical.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a "maximize the bottleneck" problem (like Swim in Rising Water). Use a max-heap Dijkstra-style
greedy: always expand the unvisited reachable cell with the LARGEST value. Start from (0,0), track the
running path-minimum as the smallest cell value we've been forced to step on. Pop the highest-value
frontier cell, update the running minimum, and when we pop the target return that minimum — because we
always took the largest available cells, the minimum we were forced through is the best achievable.
O(m*n*log(m*n)). (Binary-search-on-answer + DFS, or Union-Find on sorted cells, are equivalent alternatives.)
*/

import java.util.PriorityQueue;

class PathWithMaximumMinimumValue {

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public int maximumMinimumPath(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        boolean[][] visited = new boolean[m][n];

        // Max-heap of [value, row, col] -> always expand the largest reachable cell.
        PriorityQueue<int[]> heap = new PriorityQueue<>((a, b) -> b[0] - a[0]);
        heap.offer(new int[]{grid[0][0], 0, 0});
        visited[0][0] = true;

        int result = grid[0][0]; // running minimum along the chosen path
        while (!heap.isEmpty()) {
            int[] cur = heap.poll();
            int val = cur[0], r = cur[1], c = cur[2];

            // Every cell we are forced to pop lowers (or keeps) the path minimum.
            result = Math.min(result, val);

            // Reached the destination: result is the maximized bottleneck value.
            if (r == m - 1 && c == n - 1) return result;

            for (int[] d : DIRS) {
                int nr = r + d[0], nc = c + d[1];
                if (nr >= 0 && nr < m && nc >= 0 && nc < n && !visited[nr][nc]) {
                    visited[nr][nc] = true;             // mark on push to avoid duplicates in heap
                    heap.offer(new int[]{grid[nr][nc], nr, nc});
                }
            }
        }
        return result; // grid is always connected so destination is reached
    }

    public static void main(String[] args) {
        PathWithMaximumMinimumValue s = new PathWithMaximumMinimumValue();
        System.out.println(s.maximumMinimumPath(new int[][]{{5, 4, 5}, {1, 2, 6}, {7, 4, 6}})); // 4
        System.out.println(s.maximumMinimumPath(new int[][]{{2, 2, 1, 2, 2, 2}, {1, 2, 2, 2, 1, 2}})); // 2
        System.out.println(s.maximumMinimumPath(new int[][]{{3, 4, 6, 3, 4}, {0, 2, 1, 1, 7},
                {8, 8, 3, 2, 7}, {3, 2, 4, 9, 8}, {4, 1, 2, 0, 0}, {4, 6, 5, 4, 3}})); // 3
    }
}

/* COMPLEXITY: Time O(m*n*log(m*n)), Space O(m*n).
   TIPS/GOTCHAS: Greedily expand the LARGEST reachable cell (max-heap), not the smallest; the answer is
   the minimum value you are forced to pop on the way to the target. Mark cells visited on push to keep
   the heap from holding stale duplicates. Equivalent to binary-search-on-answer + DFS connectivity check. */
