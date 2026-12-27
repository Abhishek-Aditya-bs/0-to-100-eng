/*
Problem 21: Shortest Bridge  [Graphs | Medium]
LeetCode: 934 - https://leetcode.com/problems/shortest-bridge/

--- PROBLEM STATEMENT ---
You are given an n x n binary matrix grid where 1 represents land and 0 represents water.
There are exactly two islands (a group of 1's connected 4-directionally). You may change
0's into 1's to connect the two islands. Return the smallest number of 0's you must flip
to connect them.
Constraints: n == grid.length == grid[i].length, 2 <= n <= 100, grid[i][j] in {0,1},
exactly two islands exist.

Example:
  Input: grid = [[0,1,0],[0,0,0],[0,0,1]]
  Output: 2
  (Flip two water cells to bridge the corner islands.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every pair of land cells where one belongs to island A and the other to island B,
compute the Manhattan distance between them and take the minimum; the answer is that
minimum minus 1 (the cells flipped). Identifying which island a cell belongs to needs a
flood fill first, then comparing all A-vs-B cell pairs is O((n^2)^2) = O(n^4) in the worst
case, which is far too slow for dense grids. Space is O(n^2) for the island labeling.

--- OPTIMAL (how I'd explain it in an interview) ---
First DFS/BFS from any land cell to flood-fill ONE entire island, marking each of its cells
and pushing them all into a queue (these are the "level 0" frontier). Then run a multi-source
BFS outward: each step expands the frontier by one ring, incrementing a counter. The first
time we touch a cell of the OTHER island (a 1 we did not mark) we return the current step
count, since BFS guarantees the shortest expansion. This is O(n^2) time and space.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class ShortestBridge {
    private final int[][] DIRS = {{1,0},{-1,0},{0,1},{0,-1}};

    public int shortestBridge(int[][] grid) {
        int n = grid.length;
        Deque<int[]> queue = new ArrayDeque<>();
        boolean found = false;

        // Step 1: DFS flood-fill the FIRST island, mark cells as 2, seed the BFS queue
        for (int r = 0; r < n && !found; r++)
            for (int c = 0; c < n && !found; c++)
                if (grid[r][c] == 1) { dfs(grid, r, c, queue); found = true; }

        // Step 2: multi-source BFS expanding outward ring by ring until we hit the 2nd island
        int steps = 0;
        while (!queue.isEmpty()) {
            int size = queue.size();
            for (int i = 0; i < size; i++) {
                int[] cell = queue.poll();
                for (int[] d : DIRS) {
                    int nr = cell[0] + d[0], nc = cell[1] + d[1];
                    if (nr < 0 || nc < 0 || nr >= n || nc >= n) continue;
                    if (grid[nr][nc] == 2) continue;          // already part of our growing region
                    if (grid[nr][nc] == 1) return steps;       // reached the other island
                    grid[nr][nc] = 2;                          // flip this water cell into our region
                    queue.offer(new int[]{nr, nc});
                }
            }
            steps++; // finished one ring of water
        }
        return -1; // unreachable given exactly two islands
    }

    // Mark the whole first island with 2 and collect its cells as BFS sources
    private void dfs(int[][] grid, int r, int c, Deque<int[]> queue) {
        int n = grid.length;
        if (r < 0 || c < 0 || r >= n || c >= n || grid[r][c] != 1) return;
        grid[r][c] = 2;
        queue.offer(new int[]{r, c});
        for (int[] d : DIRS) dfs(grid, r + d[0], c + d[1], queue);
    }

    public static void main(String[] args) {
        ShortestBridge sol = new ShortestBridge();
        int[][] g1 = {{0,1},{1,0}};
        System.out.println(sol.shortestBridge(g1)); // expected 1
        int[][] g2 = {{0,1,0},{0,0,0},{0,0,1}};
        System.out.println(sol.shortestBridge(g2)); // expected 2
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2).
   TIPS/GOTCHAS: Flood-fill only ONE island first, then BFS outward. The answer is the
   number of water rings crossed (steps), so return BEFORE incrementing when you touch a 1. */
