/*
Problem 24: Range Sum Query 2D Immutable  [Arrays & Hashing | Medium]
LeetCode: 304 - https://leetcode.com/problems/range-sum-query-2d-immutable/

--- PROBLEM STATEMENT ---
Given a 2D matrix `matrix`, handle multiple queries of the following type:
Calculate the sum of the elements of `matrix` inside the rectangle defined by its
upper-left corner (row1, col1) and lower-right corner (row2, col2).
Implement the NumMatrix class:
  NumMatrix(int[][] matrix) initializes the object with the integer matrix.
  int sumRegion(int row1, int col1, int row2, int col2) returns the sum of the
  elements inside the described rectangle (inclusive).
You must design an algorithm where sumRegion works in O(1) time.

Constraints:
- m == matrix.length, n == matrix[i].length
- 1 <= m, n <= 200
- -10^4 <= matrix[i][j] <= 10^4
- 0 <= row1 <= row2 < m, 0 <= col1 <= col2 < n
- At most 10^4 calls to sumRegion

Example:
  NumMatrix([[3,0,1,4,2],[5,6,3,2,1],[1,2,0,1,5],[4,1,0,1,7],[1,0,3,0,5]])
  sumRegion(2,1,4,3) -> 8

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each query, simply loop over every cell in the rectangle and add it up. That
is O((r2-r1)(c2-c1)) per query, up to O(m*n) in the worst case. With up to 10^4
queries on a 200x200 matrix this is ~4*10^8 operations - too slow and clearly
fails the required O(1)-per-query bound, since every query re-scans cells.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute a 2D prefix-sum table once in the constructor: prefix[i][j] holds the
sum of the sub-rectangle from (0,0) to (i-1,j-1). Using a (m+1)x(n+1) table with a
zero border avoids edge-case branching. Any rectangle sum is then found in O(1)
by inclusion-exclusion: total = P[r2+1][c2+1] - P[r1][c2+1] - P[r2+1][c1] +
P[r1][c1]. We subtract the top and left strips and add back the corner that got
subtracted twice. Build is O(m*n); each query is O(1).
*/

class RangeSumQuery2DImmutable {

    static class NumMatrix {
        private final int[][] prefix; // prefix[i][j] = sum of matrix[0..i-1][0..j-1]

        public NumMatrix(int[][] matrix) {
            int m = matrix.length, n = matrix[0].length;
            // Extra row/col of zeros so we never index out of bounds.
            prefix = new int[m + 1][n + 1];
            for (int i = 0; i < m; i++) {
                for (int j = 0; j < n; j++) {
                    // current cell + sum above + sum left - double-counted top-left block
                    prefix[i + 1][j + 1] = matrix[i][j]
                            + prefix[i][j + 1]
                            + prefix[i + 1][j]
                            - prefix[i][j];
                }
            }
        }

        public int sumRegion(int row1, int col1, int row2, int col2) {
            // Inclusion-exclusion over the prefix table (shifted by +1).
            return prefix[row2 + 1][col2 + 1]
                    - prefix[row1][col2 + 1]   // remove rows above the rectangle
                    - prefix[row2 + 1][col1]   // remove cols left of the rectangle
                    + prefix[row1][col1];      // add back the corner removed twice
        }
    }

    public static void main(String[] args) {
        int[][] m = {
            {3,0,1,4,2},
            {5,6,3,2,1},
            {1,2,0,1,5},
            {4,1,0,1,7},
            {1,0,3,0,5}
        };
        NumMatrix nm = new NumMatrix(m);
        System.out.println(nm.sumRegion(2,1,4,3)); // 8
        System.out.println(nm.sumRegion(1,1,2,2)); // 11
        System.out.println(nm.sumRegion(1,2,2,4)); // 12
    }
}

/* COMPLEXITY: Constructor O(m*n) time & space; sumRegion O(1).
   TIPS/GOTCHAS: Use a (m+1)x(n+1) padded table to avoid boundary checks. Inclusion-exclusion signs are the classic trap. */
