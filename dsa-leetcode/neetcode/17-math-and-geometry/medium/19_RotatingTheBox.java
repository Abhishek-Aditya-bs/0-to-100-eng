/*
Problem 19: Rotating the Box  [Math & Geometry | Medium]
LeetCode: 1861 - https://leetcode.com/problems/rotating-the-box/

--- PROBLEM STATEMENT ---
You are given an m x n matrix box representing a side-view of a box; each cell is:
  '#' = a stone,  '*' = a stationary obstacle,  '.' = empty.
The box is rotated 90 degrees CLOCKWISE. After rotation, gravity makes the stones
fall (downward in the rotated frame) until they rest on the box bottom, an obstacle,
or another stone. Return the matrix representing the box after rotation + settling.
Constraints: 1 <= m, n <= 500; each cell is '#', '*' or '.'.
Example: box = [["#",".","#"]]  ->  Output [["."],["#"],["#"]]
  Before rotation stones slide right; after clockwise rotation it becomes a column.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could first rotate the matrix 90 degrees clockwise into a new grid, then simulate
gravity by repeatedly scanning columns and letting each stone fall one cell per pass
until nothing moves. The repeated full-grid passes until stable can cost O((m*n) *
maxFall) which is wasteful, and reasoning about gravity in the rotated orientation is
error-prone.

--- OPTIMAL (how I'd explain it in an interview) ---
Apply gravity FIRST in the original orientation, where gravity (after a clockwise
rotation) pulls stones toward the RIGHT of each row. For each row, scan from right to
left keeping a "write pointer" at the lowest empty slot; when I see a stone I place it
at the write pointer and decrement it, and when I see an obstacle I reset the write
pointer to just left of it (obstacles don't move). Then rotate the settled grid 90
clockwise: result[c][m-1-r] = box[r][c]. Each step is a single linear pass, giving
O(m*n) time.
*/

class RotatingTheBox {
    public char[][] rotateTheBox(char[][] box) {
        int m = box.length, n = box[0].length;

        // Step 1: settle stones to the right within each row (pre-rotation gravity).
        for (int r = 0; r < m; r++) {
            int write = n - 1;                 // lowest available landing slot
            for (int c = n - 1; c >= 0; c--) {
                if (box[r][c] == '*') {
                    write = c - 1;             // obstacle blocks; reset slot to its left
                } else if (box[r][c] == '#') {
                    box[r][c] = '.';           // pick up the stone
                    box[r][write] = '#';       // drop it at the write pointer
                    write--;                   // next stone lands one cell left
                }
                // '.' is ignored
            }
        }

        // Step 2: rotate 90 degrees clockwise into an n x m grid.
        char[][] res = new char[n][m];
        for (int r = 0; r < m; r++) {
            for (int c = 0; c < n; c++) {
                res[c][m - 1 - r] = box[r][c]; // clockwise mapping
            }
        }
        return res;
    }

    public static void main(String[] args) {
        RotatingTheBox s = new RotatingTheBox();
        char[][] box = {{'#', '.', '#'}};
        char[][] out = s.rotateTheBox(box);
        for (char[] row : out) {
            System.out.println(new String(row));  // expect lines: . , # , #
        }
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the output grid.
   TIPS/GOTCHAS: Settle gravity (toward the right) BEFORE rotating; obstacles '*' never move
   and reset the landing pointer; clockwise rotation maps box[r][c] -> res[c][m-1-r]. */
