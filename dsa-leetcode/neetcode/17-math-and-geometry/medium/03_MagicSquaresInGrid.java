/*
Problem 03: Magic Squares In Grid  [Math & Geometry | Medium]
LeetCode: 840 - https://leetcode.com/problems/magic-squares-in-grid/

--- PROBLEM STATEMENT ---
A 3x3 "magic square" is a grid filled with the distinct numbers 1..9 such that every row,
every column, and both diagonals sum to the same value (which is necessarily 15). Given an
m x n integer `grid`, return how many 3x3 contiguous subgrids are magic squares.
Constraints: 1 <= m, n <= 10; 0 <= grid[i][j] <= 15.
Example:
  Input:  grid = [[4,3,8,4],
                  [9,5,1,9],
                  [2,7,6,2]]
  Output: 1
  (The left 3x3 block [[4,3,8],[9,5,1],[2,7,6]] is a magic square.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Slide a 3x3 window over every valid top-left corner (there are O(m*n) of them). For each
window verify it is a magic square by checking that all 9 values are a permutation of 1..9
and that 3 rows + 3 columns + 2 diagonals all sum to 15. Each check touches the 9 cells, so
the total cost is O(m*n) windows times O(1) per window = O(m*n). This is already efficient
given the tiny constraints, so "brute force" here is essentially the intended scan.

--- OPTIMAL (how I'd explain it in an interview) ---
The grid is at most 10x10, so we just iterate over each 3x3 window. A clean validity test:
(1) the center must be 5 (forced for any 1..9 magic square); (2) all 9 numbers are distinct
and lie in 1..9 (track with a boolean seen-set); (3) the eight lines (3 rows, 3 cols, 2 diags)
each sum to 15. Centering on 5 first is a cheap early reject. Count windows that pass.
Time O(m*n), space O(1).
*/

class MagicSquaresInGrid {

    public int numMagicSquaresInside(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        if (m < 3 || n < 3) return 0;          // no 3x3 window fits
        int count = 0;
        // r,c is the top-left corner of each candidate 3x3 window.
        for (int r = 0; r + 2 < m; r++) {
            for (int c = 0; c + 2 < n; c++) {
                if (isMagic(grid, r, c)) count++;
            }
        }
        return count;
    }

    private boolean isMagic(int[][] g, int r, int c) {
        // Center of any 1..9 magic square is always 5 -> cheap early reject.
        if (g[r + 1][c + 1] != 5) return false;

        // Verify the 9 values are exactly a permutation of 1..9 (distinct, in range).
        boolean[] seen = new boolean[16];      // values can be 0..15 per constraints
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int v = g[r + i][c + j];
                if (v < 1 || v > 9 || seen[v]) return false; // out of range or duplicate
                seen[v] = true;
            }
        }

        // All eight lines must sum to 15.
        for (int i = 0; i < 3; i++) {
            if (g[r + i][c] + g[r + i][c + 1] + g[r + i][c + 2] != 15) return false; // rows
            if (g[r][c + i] + g[r + 1][c + i] + g[r + 2][c + i] != 15) return false; // cols
        }
        if (g[r][c] + g[r + 1][c + 1] + g[r + 2][c + 2] != 15) return false;          // main diag
        if (g[r][c + 2] + g[r + 1][c + 1] + g[r + 2][c] != 15) return false;          // anti diag
        return true;
    }

    public static void main(String[] args) {
        MagicSquaresInGrid sol = new MagicSquaresInGrid();

        int[][] g1 = {{4, 3, 8, 4}, {9, 5, 1, 9}, {2, 7, 6, 2}};
        System.out.println(sol.numMagicSquaresInside(g1)); // 1

        int[][] g2 = {{8}};
        System.out.println(sol.numMagicSquaresInside(g2)); // 0
    }
}

/* COMPLEXITY: Time O(m*n), Space O(1).
   TIPS/GOTCHAS: Must be a permutation of 1..9 (NOT just any equal sums) - check distinctness and
   range. Center==5 is a fast pre-filter. Grids smaller than 3x3 have zero magic squares. */
