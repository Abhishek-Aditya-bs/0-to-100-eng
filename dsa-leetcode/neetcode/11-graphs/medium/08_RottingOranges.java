/*
Problem 08: Rotting Oranges  [Graphs | Medium]
LeetCode: 994 - https://leetcode.com/problems/rotting-oranges/

--- PROBLEM STATEMENT ---
You are given an m x n grid where each cell can have one of three values:
  0 = empty cell, 1 = fresh orange, 2 = rotten orange.
Every minute, any fresh orange that is 4-directionally adjacent to a rotten orange becomes
rotten. Return the MINIMUM number of minutes that must elapse until no cell has a fresh
orange. If this is impossible (some fresh orange can never rot), return -1.
Constraints: 1 <= m,n <= 10, grid[i][j] in {0,1,2}.

Example:
  Input: grid = [[2,1,1],[1,1,0],[0,1,1]]
  Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate minute by minute: each pass scan the whole grid, mark every fresh orange adjacent
to a rotten one, then apply all the changes, repeating until nothing changes. Counting passes
gives the answer. Each pass is O(m*n) and there can be up to O(m*n) passes, so worst case
O((m*n)^2). Space is O(m*n) for the snapshot to avoid same-minute chain reactions.

--- OPTIMAL (how I'd explain it in an interview) ---
This is shortest "spread time" = MULTI-SOURCE BFS. Seed a queue with all initially rotten
oranges and count fresh oranges. Process the queue level by level (each level = one minute);
for each rotten orange, rot its fresh neighbors, enqueue them, and decrement the fresh count.
The number of levels with at least one new rot is the elapsed minutes. At the end, if any
fresh remain, return -1. This is O(m*n) time and O(m*n) space.
*/

import java.util.*;

class RottingOranges {
    private static final int[][] DIRS = {{1,0},{-1,0},{0,1},{0,-1}};

    public int orangesRotting(int[][] grid) {
        int m = grid.length, n = grid[0].length, fresh = 0;
        Deque<int[]> queue = new ArrayDeque<>();

        // Seed with all rotten oranges; tally fresh oranges
        for (int r = 0; r < m; r++)
            for (int c = 0; c < n; c++) {
                if (grid[r][c] == 2) queue.offer(new int[]{r, c});
                else if (grid[r][c] == 1) fresh++;
            }

        if (fresh == 0) return 0; // nothing to rot

        int minutes = 0;
        while (!queue.isEmpty() && fresh > 0) {
            minutes++;                         // one minute per BFS level
            int levelSize = queue.size();
            for (int i = 0; i < levelSize; i++) {
                int[] cell = queue.poll();
                for (int[] d : DIRS) {
                    int nr = cell[0] + d[0], nc = cell[1] + d[1];
                    if (nr >= 0 && nc >= 0 && nr < m && nc < n && grid[nr][nc] == 1) {
                        grid[nr][nc] = 2;      // fresh -> rotten
                        fresh--;
                        queue.offer(new int[]{nr, nc});
                    }
                }
            }
        }
        return fresh == 0 ? minutes : -1; // leftover fresh => unreachable
    }

    public static void main(String[] args) {
        RottingOranges sol = new RottingOranges();
        System.out.println(sol.orangesRotting(new int[][]{{2,1,1},{1,1,0},{0,1,1}})); // 4
        System.out.println(sol.orangesRotting(new int[][]{{2,1,1},{0,1,1},{1,0,1}})); // -1
        System.out.println(sol.orangesRotting(new int[][]{{0,2}}));                    // 0
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n).
   TIPS/GOTCHAS: Process level-by-level (snapshot queue.size()) so one BFS level == one minute.
   Return 0 when no fresh oranges exist initially; return -1 if any fresh remain at the end. */
