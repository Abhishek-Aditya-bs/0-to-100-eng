/*
Problem 27: As Far from Land as Possible  [Graphs | Medium]
LeetCode: 1162 - https://leetcode.com/problems/as-far-from-land-as-possible/

--- PROBLEM STATEMENT ---
Given an n x n grid containing only 0 (water) and 1 (land), find a WATER cell whose distance
to the nearest land cell is maximized, and return that distance. Distance is Manhattan
distance: |x0-x1| + |y0-y1|. If the grid has no land or no water, return -1.
Constraints: n == grid.length == grid[i].length, 1 <= n <= 100, grid[i][j] in {0,1}.

Example:
  Input: grid = [[1,0,1],[0,0,0],[1,0,1]]
  Output: 2
  (The center water cell (1,1) is distance 2 from every corner land cell.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each water cell, scan every land cell and compute the Manhattan distance, keeping the
minimum (nearest land) for that water cell; the answer is the maximum of those minima over
all water cells. With up to n^2 water cells and n^2 land cells this is O(n^4) time, O(1)
extra space. It recomputes nearest-land independently for each water cell.

--- OPTIMAL (how I'd explain it in an interview) ---
Run a multi-source BFS seeded with ALL land cells simultaneously at distance 0. Expanding the
frontier ring by ring, every water cell is first reached via its NEAREST land cell, so the
BFS level at which a water cell is visited equals its distance to the closest land. The
answer is the number of expansion rings performed (the last level reached). Edge case: if
there is no land or no water, return -1. This is O(n^2) time and space.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class AsFarFromLandAsPossible {
    public int maxDistance(int[][] grid) {
        int n = grid.length;
        Deque<int[]> queue = new ArrayDeque<>();

        // Seed BFS with every land cell (multi-source)
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                if (grid[r][c] == 1) queue.offer(new int[]{r, c});

        // No land or all land -> no valid water cell
        if (queue.isEmpty() || queue.size() == n * n) return -1;

        int[][] dirs = {{1,0},{-1,0},{0,1},{0,-1}};
        int dist = -1;
        while (!queue.isEmpty()) {
            int size = queue.size();
            dist++; // each full ring adds 1 to the distance
            for (int i = 0; i < size; i++) {
                int[] cell = queue.poll();
                for (int[] d : dirs) {
                    int nr = cell[0] + d[0], nc = cell[1] + d[1];
                    if (nr < 0 || nc < 0 || nr >= n || nc >= n) continue;
                    if (grid[nr][nc] != 0) continue; // already land or visited
                    grid[nr][nc] = 1; // mark visited so it isn't re-expanded
                    queue.offer(new int[]{nr, nc});
                }
            }
        }
        return dist; // last ring level == farthest water cell's distance to land
    }

    public static void main(String[] args) {
        AsFarFromLandAsPossible sol = new AsFarFromLandAsPossible();
        System.out.println(sol.maxDistance(new int[][]{{1,0,1},{0,0,0},{1,0,1}})); // expected 2
        System.out.println(sol.maxDistance(new int[][]{{1,0,0},{0,0,0},{0,0,0}})); // expected 4
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2).
   TIPS/GOTCHAS: Multi-source BFS from ALL land cells at once is the trick. Return -1 if the
   grid is all-water or all-land. The answer is the count of expansion rings (last BFS level). */
