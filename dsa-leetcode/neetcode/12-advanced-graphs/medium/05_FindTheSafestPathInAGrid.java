/*
Problem 05: Find the Safest Path in a Grid  [Advanced Graphs | Medium]
LeetCode: 2812 - https://leetcode.com/problems/find-the-safest-path-in-a-grid/

--- PROBLEM STATEMENT ---
You are given a 0-indexed n x n grid where grid[r][c] == 1 means a thief is there
and 0 means empty. You start at (0,0) and move up/down/left/right (you may enter
thief cells). The SAFENESS FACTOR of a path is the minimum Manhattan distance from
any cell on the path to ANY thief in the grid. Return the maximum safeness factor
over all paths from (0,0) to (n-1,n-1).
Constraints: 1 <= n <= 400; grid[i][j] in {0,1}; at least one thief exists.
Example:
  Input: grid = [[0,0,0,1],[0,0,0,0],[0,0,0,0],[1,0,0,0]]
  Output: 2

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Precompute each cell's distance to the nearest thief (e.g. for each empty cell scan
every thief: O(n^4)), then binary-search a candidate safeness S and BFS using only
cells whose distance >= S to check if start->end is reachable. The naive distance
computation dominates at O(n^4) for n up to 400, which is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Two phases. (1) Multi-source BFS from ALL thieves simultaneously to fill dist[r][c]
= Manhattan distance to nearest thief in O(n^2). (2) Find the path maximizing the
minimum dist along it — a max-min (widest-path) problem solved with a Dijkstra-like
MAX-heap: a cell's score is the best achievable "min distance so far", and we relax
neighbors with min(currentScore, dist[neighbor]). The first time we pop the
destination we return its score. Complexity O(n^2 log n).
*/

import java.util.ArrayDeque;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Queue;

class FindTheSafestPathInAGrid {

    public int maximumSafenessFactor(List<List<Integer>> grid) {
        int n = grid.size();
        int[][] dist = new int[n][n];
        for (int[] row : dist) java.util.Arrays.fill(row, -1);

        // Phase 1: multi-source BFS from every thief -> Manhattan dist to nearest thief.
        Queue<int[]> q = new ArrayDeque<>();
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (grid.get(r).get(c) == 1) { dist[r][c] = 0; q.offer(new int[]{r, c}); }
            }
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] cell = q.poll();
            int r = cell[0], c = cell[1];
            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nr >= n || nc < 0 || nc >= n || dist[nr][nc] != -1) continue;
                dist[nr][nc] = dist[r][c] + 1; // BFS layer = Manhattan distance
                q.offer(new int[]{nr, nc});
            }
        }

        // Phase 2: widest-path / max-min using a MAX-heap on safeness-so-far.
        int[][] safe = new int[n][n];                // best min-distance to reach cell
        for (int[] row : safe) java.util.Arrays.fill(row, -1);
        // {safenessSoFar, r, c}, larger safeness popped first.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> b[0] - a[0]);
        safe[0][0] = dist[0][0];
        pq.offer(new int[]{dist[0][0], 0, 0});

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int s = cur[0], r = cur[1], c = cur[2];
            if (r == n - 1 && c == n - 1) return s;  // best path to destination
            if (s < safe[r][c]) continue;            // stale entry
            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nr >= n || nc < 0 || nc >= n) continue;
                int ns = Math.min(s, dist[nr][nc]);  // path safeness limited by weakest cell
                if (ns > safe[nr][nc]) {
                    safe[nr][nc] = ns;
                    pq.offer(new int[]{ns, nr, nc});
                }
            }
        }
        return 0;
    }

    private static List<List<Integer>> toGrid(int[][] g) {
        List<List<Integer>> res = new java.util.ArrayList<>();
        for (int[] row : g) {
            List<Integer> r = new java.util.ArrayList<>();
            for (int v : row) r.add(v);
            res.add(r);
        }
        return res;
    }

    public static void main(String[] args) {
        FindTheSafestPathInAGrid sol = new FindTheSafestPathInAGrid();
        System.out.println(sol.maximumSafenessFactor(
                toGrid(new int[][]{{0, 0, 0, 1}, {0, 0, 0, 0}, {0, 0, 0, 0}, {1, 0, 0, 0}}))); // 2
        System.out.println(sol.maximumSafenessFactor(
                toGrid(new int[][]{{1, 0, 0}, {0, 0, 0}, {0, 0, 1}}))); // 0
    }
}

/* COMPLEXITY: Time O(n^2 log n), Space O(n^2).
   TIPS/GOTCHAS: Two phases — multi-source BFS then max-min Dijkstra. Relaxation uses
   min(score, dist[neighbor]) and the heap is a MAX-heap. Start/end can be thieves. */
