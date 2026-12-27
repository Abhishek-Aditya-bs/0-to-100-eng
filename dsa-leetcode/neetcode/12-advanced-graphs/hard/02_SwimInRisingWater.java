/*
Problem 02: Swim In Rising Water  [Advanced Graphs | Hard]
LeetCode: 778 - https://leetcode.com/problems/swim-in-rising-water/

--- PROBLEM STATEMENT ---
You are given an n x n integer matrix grid where each value grid[i][j] represents
the elevation at that point. The rain starts to fall; at time t the water level is
t, so a cell is submerged (passable) once t >= grid[i][j]. You can swim from a cell
to a 4-directionally adjacent cell only if both cells are at or below the current
water level, and swimming is instantaneous. Starting at the top-left cell (0,0),
return the least time until you can reach the bottom-right cell (n-1, n-1).
Constraints: n == grid.length == grid[i].length; 1 <= n <= 50;
0 <= grid[i][j] < n*n; all values are unique (a permutation of 0..n*n-1).
Example:
  Input:  grid = [[0,2],[1,3]]
  Output: 3   (at t=3 both 2,1,3 are submerged so a path 0->1->3 exists)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Binary search the answer t over the range [0, n*n-1]. For each candidate t, run a
BFS/DFS from (0,0) using only cells with elevation <= t and check if (n-1,n-1) is
reachable. Pick the smallest feasible t. This is O(n^2 log(n^2)) time and O(n^2)
space, which is fine, but it does a fresh full search per candidate.

--- OPTIMAL (how I'd explain it in an interview) ---
The cost of any path is the MAXIMUM elevation along it, and we want to minimize that
maximum (a minimax / bottleneck shortest path). Use a Dijkstra-style min-heap keyed
by "max elevation seen on the path so far". Pop the cell with the smallest such
bottleneck, relax its neighbors with newCost = max(curCost, neighborElevation), and
stop when we pop the target. Because grid values are unique, this finds the minimum
time directly in O(n^2 log n) with O(n^2) space. (A Kruskal/union-find on sorted
cells also works.)
*/

import java.util.*;

class SwimInRisingWater {

    public int swimInWater(int[][] grid) {
        int n = grid.length;
        boolean[][] visited = new boolean[n][n];
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        // Min-heap of {bottleneck so far, row, col}; pop smallest bottleneck first.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[0] - b[0]);
        pq.offer(new int[]{grid[0][0], 0, 0});

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int time = cur[0], r = cur[1], c = cur[2];
            if (visited[r][c]) continue;     // already finalized with a better bottleneck
            visited[r][c] = true;
            if (r == n - 1 && c == n - 1) return time; // reached target => answer

            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nc < 0 || nr >= n || nc >= n || visited[nr][nc]) continue;
                // New path's bottleneck is the larger of current time and the cell's elevation.
                pq.offer(new int[]{Math.max(time, grid[nr][nc]), nr, nc});
            }
        }
        return -1; // unreachable (won't happen for valid grids)
    }

    public static void main(String[] args) {
        SwimInRisingWater sol = new SwimInRisingWater();
        System.out.println(sol.swimInWater(new int[][]{{0, 2}, {1, 3}})); // 3
        System.out.println(sol.swimInWater(new int[][]{
            {0, 1, 2, 3, 4}, {24, 23, 22, 21, 5}, {12, 13, 14, 15, 16},
            {11, 17, 18, 19, 20}, {10, 9, 8, 7, 6}})); // 16
    }
}

/* COMPLEXITY: Time O(n^2 log n), Space O(n^2). TIPS/GOTCHAS: It's a minimax
   (bottleneck) shortest path - relax with max(), not sum. Guard against re-popping
   finalized cells with a visited check, since the heap may hold stale entries. */
