/*
Problem 07: Spiral Matrix III  [Math & Geometry | Medium]
LeetCode: 885 - https://leetcode.com/problems/spiral-matrix-iii/

--- PROBLEM STATEMENT ---
You start at cell (rStart, cStart) of an rows x cols grid facing EAST. You walk in a clockwise
spiral, visiting every cell. Whenever you would step outside the grid you still "move" (the
position can go off-grid) but only record cells that lie inside the grid. Return the coordinates
of all rows*cols grid cells in the order you visit them.
Constraints: 1 <= rows, cols <= 100; 0 <= rStart < rows; 0 <= cStart < cols.
Example:
  Input:  rows = 1, cols = 4, rStart = 0, cStart = 0
  Output: [[0,0],[0,1],[0,2],[0,3]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You cannot just sweep boundaries like Spiral Matrix I/II because the start can be anywhere and
the spiral expands OUTWARD past the grid edges. A naive idea of scanning fixed rings around the
center breaks when the center is off-center, because the rings are not symmetric within the grid
and you must skip the many off-grid cells while still counting steps correctly.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk an outward clockwise spiral by direction segments. The classic spiral step pattern is: go
1 step, turn; 1 step, turn; 2 steps, turn; 2 steps, turn; 3,3; ... i.e. the segment length
increases by 1 after every TWO direction changes. Cycle directions East->South->West->North.
At each move, if the current cell is inside the grid, record it. Stop once we have collected
rows*cols cells. The total path length is bounded by O((rows+cols)^2). Time O(max(rows,cols)^2),
space O(rows*cols) for the output.
*/

import java.util.Arrays;

class SpiralMatrixIII {

    public int[][] spiralMatrixIII(int rows, int cols, int rStart, int cStart) {
        int total = rows * cols;
        int[][] res = new int[total][2];
        int idx = 0;

        // Direction order: East, South, West, North (clockwise). dr/dc per direction.
        int[] dr = {0, 1, 0, -1};
        int[] dc = {1, 0, -1, 0};

        int r = rStart, c = cStart, dir = 0;
        int segLen = 1;                 // current segment length; grows every two turns

        // Record the starting cell (always inside the grid).
        res[idx++] = new int[]{r, c};

        while (idx < total) {
            // Two segments per length value: e.g. lengths 1,1, then 2,2, then 3,3, ...
            for (int twice = 0; twice < 2 && idx < total; twice++) {
                for (int step = 0; step < segLen; step++) {
                    r += dr[dir];       // move one cell in current direction
                    c += dc[dir];
                    if (r >= 0 && r < rows && c >= 0 && c < cols) { // record only in-grid cells
                        res[idx++] = new int[]{r, c};
                        if (idx == total) break;
                    }
                }
                dir = (dir + 1) % 4;     // turn clockwise after each segment
            }
            segLen++;                    // increase length after the pair of segments
        }
        return res;
    }

    public static void main(String[] args) {
        SpiralMatrixIII sol = new SpiralMatrixIII();

        System.out.println(Arrays.deepToString(sol.spiralMatrixIII(1, 4, 0, 0)));
        // [[0, 0], [0, 1], [0, 2], [0, 3]]

        System.out.println(Arrays.deepToString(sol.spiralMatrixIII(5, 6, 1, 4)));
        // 30 coordinates ending when all grid cells are collected
    }
}

/* COMPLEXITY: Time O((rows+cols)^2), Space O(rows*cols) for output.
   TIPS/GOTCHAS: Segment length increases by 1 after every TWO turns (the 1,1,2,2,3,3 pattern).
   You must keep "moving" off the grid but only RECORD in-grid cells; stop exactly at rows*cols. */
