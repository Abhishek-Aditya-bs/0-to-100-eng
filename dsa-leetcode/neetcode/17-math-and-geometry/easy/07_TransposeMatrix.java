/*
Problem 07: Transpose Matrix  [Math & Geometry | Easy]
LeetCode: 867 - https://leetcode.com/problems/transpose-matrix/

--- PROBLEM STATEMENT ---
Given a 2D integer array matrix, return the transpose of matrix. The transpose flips the
matrix over its main diagonal, switching row and column indices: result[j][i] = matrix[i][j].
The matrix need NOT be square (m x n becomes n x m).
Constraints: 1 <= m, n <= 1000; 1 <= m*n <= 10^5; values fit in int.

Example:
  Input:  matrix = [[1,2,3],
                    [4,5,6]]
  Output: [[1,4],
           [2,5],
           [3,6]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For a square matrix you could swap elements in place across the diagonal (swap a[i][j] with
a[j][i] for j > i). But the problem allows non-square matrices, where an in-place swap is
impossible because the output has different dimensions (n x m vs m x n). So an in-place
approach does not generalize here.

--- OPTIMAL (how I'd explain it in an interview) ---
Allocate a fresh result array of size n x m (columns become rows). Then iterate every cell of
the input and assign result[j][i] = matrix[i][j], so each original element lands at its
mirrored position. This is a clean O(m*n) pass touching each element exactly once, with
O(m*n) output space (unavoidable for non-square transpose). Simple and direct.
*/

class TransposeMatrix {

    static int[][] transpose(int[][] matrix) {
        int m = matrix.length;          // original rows
        int n = matrix[0].length;       // original columns
        int[][] res = new int[n][m];    // transposed shape: n rows, m columns
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                res[j][i] = matrix[i][j];  // row<->column swap
            }
        }
        return res;
    }

    public static void main(String[] args) {
        int[][] a = {{1, 2, 3}, {4, 5, 6}};
        System.out.println(java.util.Arrays.deepToString(transpose(a)));
        // [[1, 4], [2, 5], [3, 6]]
        int[][] b = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        System.out.println(java.util.Arrays.deepToString(transpose(b)));
        // [[1, 4, 7], [2, 5, 8], [3, 6, 9]]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the new matrix.
   TIPS/GOTCHAS: Result dimensions are n x m (swapped). In-place only works for square
   matrices, so allocate a new array for the general case. */
