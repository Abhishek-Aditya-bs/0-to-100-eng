/*
Problem 75: Count Unguarded Cells in the Grid  [Arrays & Hashing | Medium]
LeetCode: 2257 - https://leetcode.com/problems/count-unguarded-cells-in-the-grid/

--- PROBLEM STATEMENT ---
You are given integers m and n for a 0-indexed m x n grid, plus 2D arrays guards and walls where
guards[i] = [row, col] and walls[j] = [row, col]. A guard can see every cell in the four cardinal
directions (N, E, S, W) from its position UNLESS obstructed by a wall or another guard. A cell is
guarded if at least one guard can see it. Return the number of unoccupied cells that are NOT guarded.

Constraints:
  2 <= m, n <= 10^5,  2 <= m*n <= 10^5,  all guard/wall positions are unique.

Example:
  Input:  m = 4, n = 6, guards = [[0,0],[1,1],[2,3]], walls = [[0,1],[2,2],[1,4]]
  Output: 7

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A direct approach, for each unoccupied cell, scans outward in all four directions to check whether
some guard sees it before any wall/guard blocks the line. With up to m*n cells and O(m+n) scanning
per cell, this becomes roughly O(m*n*(m+n)) which is too slow. It re-walks the same rays repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a grid of states: mark guard and wall cells first. Then process each guard once: shoot a ray
in each of the four directions, marking every empty cell as "guarded" until the ray hits a wall, a
guard, or the boundary. Marking is a simple state on the cell so re-visiting a guarded cell is cheap;
each ray step does O(1) work. Finally count cells that are empty AND not guarded. Total work is O(m*n)
for setup plus O(m*n) for all rays combined.
*/

import java.util.*;

class CountUnguardedCellsInTheGrid {

    // Cell states.
    static final int EMPTY = 0, GUARDED = 1, GUARD = 2, WALL = 3;

    static int countUnguarded(int m, int n, int[][] guards, int[][] walls) {
        int[][] grid = new int[m][n];
        for (int[] g : guards) grid[g[0]][g[1]] = GUARD; // place guards
        for (int[] w : walls)  grid[w[0]][w[1]] = WALL;  // place walls

        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}; // N, S, W, E
        for (int[] g : guards) {
            for (int[] d : dirs) {
                int r = g[0] + d[0], c = g[1] + d[1];
                // Advance until boundary / wall / another guard blocks the ray.
                while (r >= 0 && r < m && c >= 0 && c < n
                        && grid[r][c] != WALL && grid[r][c] != GUARD) {
                    grid[r][c] = GUARDED; // mark empty/already-guarded cell as guarded
                    r += d[0];
                    c += d[1];
                }
            }
        }

        int unguarded = 0;
        for (int i = 0; i < m; i++)
            for (int j = 0; j < n; j++)
                if (grid[i][j] == EMPTY) unguarded++; // empty AND not guarded
        return unguarded;
    }

    public static void main(String[] args) {
        System.out.println(countUnguarded(4, 6,
                new int[][]{{0, 0}, {1, 1}, {2, 3}},
                new int[][]{{0, 1}, {2, 2}, {1, 4}})); // 7
        System.out.println(countUnguarded(3, 3,
                new int[][]{{1, 1}},
                new int[][]{{0, 1}, {1, 0}, {2, 1}, {1, 2}})); // 4
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n).  TIPS/GOTCHAS: A guarded cell can still block nothing — only
   WALL and GUARD block rays; keep marking through already-GUARDED cells so a ray isn't cut short. */
