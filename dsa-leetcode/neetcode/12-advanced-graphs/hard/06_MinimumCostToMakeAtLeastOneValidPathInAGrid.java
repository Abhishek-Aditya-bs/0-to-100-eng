/*
Problem 06: Minimum Cost to Make at Least One Valid Path in a Grid  [Advanced Graphs | Hard]
LeetCode: 1368 - https://leetcode.com/problems/minimum-cost-to-make-at-least-one-valid-path-in-a-grid/

--- PROBLEM STATEMENT ---
Given an m x n grid. Each cell has a sign pointing to the next cell you should visit
if you are currently on this cell: 1 = right (i, j+1), 2 = left (i, j-1), 3 = down
(i+1, j), 4 = up (i-1, j). Some signs may form a path that does not lead to the
bottom-right cell. You can modify the sign on a cell with cost = 1 (you can change
each cell's sign at most once). Return the minimum cost to make the grid have at
least one valid path from the top-left cell (0,0) to the bottom-right (m-1,n-1).
Constraints: 1 <= m, n <= 100; grid[i][j] is in {1,2,3,4}.
Example:
  Input:  grid = [[1,1,1,1],[2,2,2,2],[1,1,1,1],[2,2,2,2]]
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually you could model each cell with 4 states (which direction its sign points)
and search over all combinations of sign changes to find a connected path with the
fewest modifications. That search space is 4^(mn), which is astronomically large.
A plain BFS counting "number of changes" as unweighted steps is wrong because some
moves are free (cost 0) and some cost 1, so uniform BFS gives an incorrect minimum.

--- OPTIMAL (how I'd explain it in an interview) ---
Build an implicit weighted graph: from each cell you can move to all 4 neighbors;
the edge that matches the cell's current arrow costs 0, the other three cost 1 (one
sign change). We want the cheapest path to (m-1,n-1), and since weights are only 0/1
this is textbook 0-1 BFS with a deque: relax neighbors, pushing cost-0 moves to the
front and cost-1 moves to the back, keeping the deque in sorted distance order. Each
cell is finalized once. Complexity: O(mn) time, O(mn) space.
*/

import java.util.*;

class MinimumCostToMakeAtLeastOneValidPathInAGrid {

    public int minCost(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        // dirs indexed to match sign values: 1=right,2=left,3=down,4=up.
        int[][] dirs = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};

        int[][] dist = new int[m][n];
        for (int[] row : dist) Arrays.fill(row, Integer.MAX_VALUE);
        dist[0][0] = 0;

        Deque<int[]> dq = new ArrayDeque<>(); // {row, col}; 0-1 BFS
        dq.offerFirst(new int[]{0, 0});

        while (!dq.isEmpty()) {
            int[] cur = dq.pollFirst();
            int r = cur[0], c = cur[1];
            for (int dir = 0; dir < 4; dir++) {
                int nr = r + dirs[dir][0], nc = c + dirs[dir][1];
                if (nr < 0 || nc < 0 || nr >= m || nc >= n) continue;
                // Following the existing arrow is free; any other direction costs 1.
                int cost = (grid[r][c] == dir + 1) ? 0 : 1;
                if (dist[r][c] + cost < dist[nr][nc]) {
                    dist[nr][nc] = dist[r][c] + cost;
                    if (cost == 0) dq.offerFirst(new int[]{nr, nc});
                    else dq.offerLast(new int[]{nr, nc});
                }
            }
        }
        return dist[m - 1][n - 1];
    }

    public static void main(String[] args) {
        MinimumCostToMakeAtLeastOneValidPathInAGrid sol = new MinimumCostToMakeAtLeastOneValidPathInAGrid();
        System.out.println(sol.minCost(new int[][]{
            {1, 1, 1, 1}, {2, 2, 2, 2}, {1, 1, 1, 1}, {2, 2, 2, 2}})); // 3
        System.out.println(sol.minCost(new int[][]{{1, 1, 3}, {3, 2, 2}, {1, 1, 4}})); // 0
        System.out.println(sol.minCost(new int[][]{{1, 2}, {4, 3}})); // 1
    }
}

/* COMPLEXITY: Time O(mn), Space O(mn). TIPS/GOTCHAS: Following the cell's own arrow
   = cost 0, any other direction = cost 1 -> 0-1 BFS deque. Make sure your direction
   index mapping matches the problem's sign encoding (1=R,2=L,3=D,4=U). */
