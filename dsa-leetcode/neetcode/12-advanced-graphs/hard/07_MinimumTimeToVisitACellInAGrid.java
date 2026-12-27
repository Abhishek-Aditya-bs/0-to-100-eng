/*
Problem 07: Minimum Time to Visit a Cell In a Grid  [Advanced Graphs | Hard]
LeetCode: 2577 - https://leetcode.com/problems/minimum-time-to-visit-a-cell-in-a-grid/

--- PROBLEM STATEMENT ---
You are given an m x n matrix grid consisting of non-negative integers where
grid[row][col] represents the minimum time required to be able to visit that cell.
You start at the top-left cell (0,0) at time t=0 and must move to an adjacent cell
(up/down/left/right). Each move takes 1 second; you can only step into a cell once
the current time is >= grid value of that cell. Return the minimum time to reach
the bottom-right cell (m-1, n-1), or -1 if it is impossible.
Constraints: 2 <= m, n <= 1000; 0 <= grid[i][j] <= 10^5; grid[0][0] may be 0.
Key trick: you may move back and forth between two cells to "waste time" (each
back-and-forth burns 2 seconds, so parity matters).
Example:
  Input:  grid = [[0,1,3,2],[5,1,2,5],[4,3,8,6]]
  Output: 7

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You might try a plain BFS counting steps, but that ignores the waiting constraint:
sometimes you arrive too early and must idle (by pacing between two cells) until the
target cell's time requirement is met. Enumerating all possible wait-and-move
sequences explodes combinatorially because you can oscillate arbitrarily long, so a
naive state search has no clean bound and is infeasible.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a Dijkstra on a grid where the "distance" is the earliest arrival time. From
a cell at time t, moving to a neighbor takes 1 second, so arrival is at least t+1.
If the neighbor requires more time, we can pace back and forth to wait, but parity
matters: each oscillation adds 2, so the real arrival = max(t+1, grid[neighbor]
adjusted to the same parity as t+1). Use a min-heap keyed by arrival time. Immediate
edge case: if both grid[0][1] and grid[1][0] are > 1, the first step is impossible
-> return -1. Complexity: O(mn log(mn)) time, O(mn) space.
*/

import java.util.*;

class MinimumTimeToVisitACellInAGrid {

    public int minimumTime(int[][] grid) {
        // If both neighbors of the start need time > 1, we can never make a first move.
        if (grid[0][1] > 1 && grid[1][0] > 1) return -1;

        int m = grid.length, n = grid[0].length;
        int[][] best = new int[m][n];
        for (int[] row : best) Arrays.fill(row, Integer.MAX_VALUE);
        best[0][0] = 0;

        // Min-heap of {arrivalTime, row, col}.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[0] - b[0]);
        pq.offer(new int[]{0, 0, 0});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int t = cur[0], r = cur[1], c = cur[2];
            if (r == m - 1 && c == n - 1) return t; // first pop of target = minimum time
            if (t > best[r][c]) continue;           // stale heap entry

            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nc < 0 || nr >= m || nc >= n) continue;
                int arrive = t + 1; // a single step
                if (grid[nr][nc] > arrive) {
                    // Must wait. Pace back and forth until the requirement is met,
                    // preserving parity: each round trip adds 2 seconds.
                    int wait = grid[nr][nc] - arrive;
                    arrive += wait + (wait % 2 == 0 ? 0 : 1);
                }
                if (arrive < best[nr][nc]) {
                    best[nr][nc] = arrive;
                    pq.offer(new int[]{arrive, nr, nc});
                }
            }
        }
        return -1;
    }

    public static void main(String[] args) {
        MinimumTimeToVisitACellInAGrid sol = new MinimumTimeToVisitACellInAGrid();
        System.out.println(sol.minimumTime(new int[][]{{0, 1, 3, 2}, {5, 1, 2, 5}, {4, 3, 8, 6}})); // 7
        System.out.println(sol.minimumTime(new int[][]{{0, 2, 4}, {3, 2, 1}, {1, 0, 4}})); // -1
    }
}

/* COMPLEXITY: Time O(mn log(mn)), Space O(mn). TIPS/GOTCHAS: Dijkstra keyed by
   arrival time. When the target cell's required time exceeds your arrival, wait by
   pacing - but parity matters (round trip = +2), so round up to matching parity.
   Don't forget the -1 early exit when neither first move is reachable. */
