/*
Problem 04: Trapping Rain Water II  [Advanced Graphs | Hard]
LeetCode: 407 - https://leetcode.com/problems/trapping-rain-water-ii/

--- PROBLEM STATEMENT ---
Given an m x n integer matrix heightMap representing the height of each unit cell in
a 2D elevation map, return the volume of water it can trap after raining. Water can
only escape off the boundary of the grid; interior cells trap water up to the height
of the lowest "wall" surrounding them on every escape path.
Constraints: m == heightMap.length, n == heightMap[0].length; 1 <= m, n <= 200;
0 <= heightMap[i][j] <= 2 * 10^4.
Example:
  Input:  heightMap = [[1,4,3,1,3,2],[3,2,1,3,2,4],[2,3,3,2,3,1]]
  Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Unlike the 1D version, you cannot just take min(maxLeft, maxRight): water in 2D
leaks through the lowest gap in ALL directions. A naive idea is, for each cell,
search every path to the boundary and find the path whose maximum height is lowest;
that bottleneck minus the cell height is the trapped water. Doing this independently
per cell is hugely expensive (roughly O((mn)^2) or worse), so it doesn't scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Think of water filling from the outside in. Push all boundary cells into a min-heap
keyed by height; these are the initial "walls". Repeatedly pop the lowest wall and
look at its unvisited neighbors: the effective water level there is the max of the
current wall height and the neighbor's own height. If the neighbor is lower than the
current wall, it traps (wall - neighborHeight) water. Push the neighbor back with
its new effective height. Processing lowest-walls-first guarantees correctness.
Complexity: O(mn log(mn)) time, O(mn) space.
*/

import java.util.*;

class TrappingRainWaterII {

    public int trapRainWater(int[][] heightMap) {
        int m = heightMap.length, n = heightMap[0].length;
        if (m < 3 || n < 3) return 0; // need an interior to trap anything

        boolean[][] visited = new boolean[m][n];
        // Min-heap of {height, row, col}; the current lowest surrounding wall.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[0] - b[0]);

        // Seed all border cells - water can freely escape past them.
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (i == 0 || i == m - 1 || j == 0 || j == n - 1) {
                    pq.offer(new int[]{heightMap[i][j], i, j});
                    visited[i][j] = true;
                }
            }
        }

        int water = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!pq.isEmpty()) {
            int[] cell = pq.poll();
            int h = cell[0], r = cell[1], c = cell[2];
            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nc < 0 || nr >= m || nc >= n || visited[nr][nc]) continue;
                visited[nr][nc] = true;
                // If neighbor sits below the current wall, the gap fills with water.
                if (heightMap[nr][nc] < h) water += h - heightMap[nr][nc];
                // New wall height for this neighbor is max(wall, its own height).
                pq.offer(new int[]{Math.max(h, heightMap[nr][nc]), nr, nc});
            }
        }
        return water;
    }

    public static void main(String[] args) {
        TrappingRainWaterII sol = new TrappingRainWaterII();
        System.out.println(sol.trapRainWater(new int[][]{
            {1, 4, 3, 1, 3, 2}, {3, 2, 1, 3, 2, 4}, {2, 3, 3, 2, 3, 1}})); // 4
        System.out.println(sol.trapRainWater(new int[][]{
            {3, 3, 3, 3, 3}, {3, 2, 2, 2, 3}, {3, 2, 1, 2, 3},
            {3, 2, 2, 2, 3}, {3, 3, 3, 3, 3}})); // 10
    }
}

/* COMPLEXITY: Time O(mn log(mn)), Space O(mn). TIPS/GOTCHAS: Fill from the border
   inward with a min-heap; the trapped level is max(currentWall, cellHeight). Mark a
   cell visited when you PUSH it, not when you pop, to avoid double counting. */
