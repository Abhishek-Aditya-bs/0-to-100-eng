/*
Problem 05: Minimum Obstacle Removal to Reach Corner  [Advanced Graphs | Hard]
LeetCode: 2290 - https://leetcode.com/problems/minimum-obstacle-removal-to-reach-corner/

--- PROBLEM STATEMENT ---
You are given a 0-indexed 2D integer array grid of size m x n. Each cell has one of
two values: 0 (empty, you can move through it) or 1 (an obstacle that can be removed).
You can move up, down, left, or right between adjacent cells. Return the minimum
number of obstacles to remove so you can move from the top-left cell (0,0) to the
bottom-right cell (m-1, n-1).
Constraints: 1 <= m, n <= 10^5; 1 <= m*n <= 10^5; grid[i][j] is 0 or 1;
grid[0][0] == grid[m-1][n-1] == 0.
Example:
  Input:  grid = [[0,1,1],[1,1,0],[1,1,0]]
  Output: 2   (remove the obstacles at (0,1) and (0,2), then go along the top/right)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could treat every cell as a node and run a generic shortest path where stepping
into an obstacle costs 1 and stepping into an empty cell costs 0, then use plain
Dijkstra with a binary min-heap. That is correct but the heap overhead is
O(mn log(mn)). A weaker brute force - trying all subsets of obstacles to remove - is
exponential and infeasible at these sizes.

--- OPTIMAL (how I'd explain it in an interview) ---
Edge weights are only 0 (move to empty cell) or 1 (move into an obstacle), so this is
a perfect fit for 0-1 BFS using a deque instead of a priority queue. Maintain a dist
array. When relaxing a neighbor: if it's empty (cost 0) push it to the FRONT of the
deque; if it's an obstacle (cost 1) push it to the BACK. This keeps the deque in
non-decreasing distance order, giving each node a finalized shortest distance in
O(mn) time and O(mn) space - faster than Dijkstra by dropping the log factor.
*/

import java.util.*;

class MinimumObstacleRemovalToReachCorner {

    public int minimumObstacles(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        int[][] dist = new int[m][n];
        for (int[] row : dist) Arrays.fill(row, Integer.MAX_VALUE);
        dist[0][0] = 0;

        // 0-1 BFS deque holding {row, col}; front = smallest distance.
        Deque<int[]> dq = new ArrayDeque<>();
        dq.offerFirst(new int[]{0, 0});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        while (!dq.isEmpty()) {
            int[] cur = dq.pollFirst();
            int r = cur[0], c = cur[1];
            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nc < 0 || nr >= m || nc >= n) continue;
                int w = grid[nr][nc]; // 1 if obstacle (must remove), else 0
                if (dist[r][c] + w < dist[nr][nc]) {
                    dist[nr][nc] = dist[r][c] + w;
                    // Cost 0 -> front (process sooner); cost 1 -> back.
                    if (w == 0) dq.offerFirst(new int[]{nr, nc});
                    else dq.offerLast(new int[]{nr, nc});
                }
            }
        }
        return dist[m - 1][n - 1];
    }

    public static void main(String[] args) {
        MinimumObstacleRemovalToReachCorner sol = new MinimumObstacleRemovalToReachCorner();
        System.out.println(sol.minimumObstacles(new int[][]{{0, 1, 1}, {1, 1, 0}, {1, 1, 0}})); // 2
        System.out.println(sol.minimumObstacles(new int[][]{{0, 1, 0, 0, 0}, {0, 1, 0, 1, 0}, {0, 0, 0, 1, 0}})); // 0
    }
}

/* COMPLEXITY: Time O(mn), Space O(mn). TIPS/GOTCHAS: Weights are only 0/1 -> use
   0-1 BFS (deque) not Dijkstra. Push cost-0 moves to the front, cost-1 to the back;
   the cost is on the cell you ENTER (the obstacle being removed). */
