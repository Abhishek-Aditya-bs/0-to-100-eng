/*
Problem 09: Set Matrix Zeroes  [Math & Geometry | Medium]
LeetCode: 73 - https://leetcode.com/problems/set-matrix-zeroes/

--- PROBLEM STATEMENT ---
Given an m x n integer matrix, if an element is 0, set its entire row and entire column to 0.
Do it IN PLACE. Follow-up: an O(1) extra-space solution.
Constraints: 1 <= m, n <= 200; -2^31 <= cell <= 2^31 - 1.
Example:
  Input:  [[1,1,1],
           [1,0,1],
           [1,1,1]]
  Output: [[1,0,1],
           [0,0,0],
           [1,0,1]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Scan the matrix and record the indices of every row and every column that contains a zero into
two sets (or two boolean arrays). Then make a second pass and zero out any cell whose row or
column is marked. This is O(m*n) time but uses O(m + n) extra space for the marker arrays. A
truly naive variant would zero rows/columns as it finds zeros, which corrupts the scan because
the newly written zeros get mistaken for original zeros.

--- OPTIMAL (how I'd explain it in an interview) ---
Achieve O(1) extra space by reusing the matrix's own first row and first column as the marker
arrays. First record separately whether row 0 and column 0 themselves originally contain a zero
(two booleans). Then for each interior cell that is 0, mark matrix[i][0]=0 and matrix[0][j]=0.
Next, zero every interior cell whose row-marker or column-marker is 0. Finally, using the two
saved booleans, zero out the first row and first column if needed. Time O(m*n), space O(1).
*/

import java.util.Arrays;

class SetMatrixZeroes {

    public void setZeroes(int[][] matrix) {
        int m = matrix.length, n = matrix[0].length;

        // Did the first row / first column originally contain a zero?
        boolean firstRowZero = false, firstColZero = false;
        for (int j = 0; j < n; j++) if (matrix[0][j] == 0) firstRowZero = true;
        for (int i = 0; i < m; i++) if (matrix[i][0] == 0) firstColZero = true;

        // Use row 0 and col 0 as markers for interior cells.
        for (int i = 1; i < m; i++) {
            for (int j = 1; j < n; j++) {
                if (matrix[i][j] == 0) {
                    matrix[i][0] = 0;   // mark this row
                    matrix[0][j] = 0;   // mark this column
                }
            }
        }

        // Zero interior cells whose row or column marker is set.
        for (int i = 1; i < m; i++) {
            for (int j = 1; j < n; j++) {
                if (matrix[i][0] == 0 || matrix[0][j] == 0) matrix[i][j] = 0;
            }
        }

        // Finally apply the saved flags to the first row and first column.
        if (firstRowZero) for (int j = 0; j < n; j++) matrix[0][j] = 0;
        if (firstColZero) for (int i = 0; i < m; i++) matrix[i][0] = 0;
    }

    public static void main(String[] args) {
        SetMatrixZeroes sol = new SetMatrixZeroes();

        int[][] a = {{1, 1, 1}, {1, 0, 1}, {1, 1, 1}};
        sol.setZeroes(a);
        System.out.println(Arrays.deepToString(a)); // [[1, 0, 1], [0, 0, 0], [1, 0, 1]]

        int[][] b = {{0, 1, 2, 0}, {3, 4, 5, 2}, {1, 3, 1, 5}};
        sol.setZeroes(b);
        System.out.println(Arrays.deepToString(b)); // [[0,0,0,0],[0,4,5,0],[0,3,1,0]]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(1).
   TIPS/GOTCHAS: Save the first row/col flags BEFORE using them as markers, and apply them LAST -
   otherwise the markers get overwritten. Process interior cells (i,j >= 1) before touching row/col 0. */
