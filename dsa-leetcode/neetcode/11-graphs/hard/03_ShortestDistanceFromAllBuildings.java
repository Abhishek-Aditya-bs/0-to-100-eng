/*
Problem 03: Shortest Distance from All Buildings  [Graphs | Hard]
LeetCode: 317 - https://leetcode.com/problems/shortest-distance-from-all-buildings/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an m x n grid where each cell is:
  0 - an empty land you can pass through and build a house on,
  1 - a building you cannot pass through,
  2 - an obstacle you cannot pass through.
You want to build a house on an empty land (0) that minimizes the total travel
distance to ALL buildings, where distance is measured in 4-directional Manhattan
steps via a valid path (you must be able to reach every building). Return the
minimum total distance, or -1 if no such land exists.

Constraints: 1 <= m, n <= ~50; there is at least one building.

Example:
  Input:  grid = [[1,0,2,0,1],[0,0,0,0,0],[0,0,1,0,0]]
  Output: 7
  Building the house at (1,2) gives total distance 3+3+1 = 7 to the three
  buildings, which is the minimum.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every empty land cell, run a BFS to compute its distance to each building and
sum them; pick the minimum valid total. With E empty cells and B buildings on an
m*n grid, each BFS is O(m*n), so starting a BFS from every empty cell costs
O((m*n)^2) in the worst case, which is wasteful because most cells are recomputed.
Space is O(m*n) for the BFS frontier.

--- OPTIMAL (how I'd explain it in an interview) ---
Run BFS from each BUILDING instead (there are usually far fewer buildings). Each
BFS accumulates, into a per-cell distance sum, the shortest distance from that
building to every reachable empty land, and increments a per-cell "reach count".
A candidate land cell is valid only if its reach count equals the total number of
buildings (reachable from all). The answer is the min total distance over valid
cells. This is O(B * m * n). Use a "seen" mark equal to the negative building
index trick (or a visited array per BFS) to avoid passing through other buildings.
*/

import java.util.ArrayDeque;
import java.util.Queue;

class ShortestDistanceFromAllBuildings {
    public int shortestDistance(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        int[] totalDist = new int[m * n];  // summed distance from all buildings
        int[] reach = new int[m * n];       // how many buildings can reach this cell
        int totalBuildings = 0;
        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (grid[i][j] != 1) continue;
                totalBuildings++;
                // BFS from this building over empty land only.
                boolean[][] visited = new boolean[m][n];
                Queue<int[]> q = new ArrayDeque<>();
                q.offer(new int[]{i, j});
                visited[i][j] = true;
                int dist = 0;

                while (!q.isEmpty()) {
                    int sz = q.size();
                    dist++; // distance to neighbors at the next layer
                    for (int s = 0; s < sz; s++) {
                        int[] cur = q.poll();
                        for (int[] d : dirs) {
                            int nr = cur[0] + d[0], nc = cur[1] + d[1];
                            if (nr < 0 || nr >= m || nc < 0 || nc >= n) continue;
                            if (visited[nr][nc] || grid[nr][nc] != 0) continue; // only walk empty land
                            visited[nr][nc] = true;
                            totalDist[nr * n + nc] += dist;
                            reach[nr * n + nc]++;
                            q.offer(new int[]{nr, nc});
                        }
                    }
                }
            }
        }

        int best = Integer.MAX_VALUE;
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                // Valid only if empty land reachable from EVERY building.
                if (grid[i][j] == 0 && reach[i * n + j] == totalBuildings) {
                    best = Math.min(best, totalDist[i * n + j]);
                }
            }
        }
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    public static void main(String[] args) {
        ShortestDistanceFromAllBuildings sol = new ShortestDistanceFromAllBuildings();
        int[][] grid = {
            {1, 0, 2, 0, 1},
            {0, 0, 0, 0, 0},
            {0, 0, 1, 0, 0}
        };
        System.out.println(sol.shortestDistance(grid)); // 7

        int[][] grid2 = {{1, 0}};
        System.out.println(sol.shortestDistance(grid2)); // 1
    }
}

/* COMPLEXITY: Time O(B * m * n) (B = number of buildings), Space O(m*n).
   TIPS/GOTCHAS: BFS from buildings (fewer) not lands; a cell counts only if its
   reach count == totalBuildings; obstacles (2) and other buildings block paths. */
