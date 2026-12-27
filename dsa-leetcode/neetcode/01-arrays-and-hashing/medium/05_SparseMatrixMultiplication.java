/*
Problem 05: Sparse Matrix Multiplication  [Arrays & Hashing | Medium]
LeetCode: 311 - https://leetcode.com/problems/sparse-matrix-multiplication/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given two sparse matrices mat1 (size m x k) and mat2 (size k x n), return the result of
mat1 x mat2. You may assume the multiplication is always valid (mat1's columns == mat2's
rows). Most entries are zero.

Constraints: m == mat1.length; k == mat1[i].length == mat2.length; n == mat2[i].length;
1 <= m,n,k <= 100; -100 <= entry <= 100.

Example:
  Input:  mat1 = [[1,0,0],[-1,0,3]]
          mat2 = [[7,0,0],[0,0,0],[0,0,1]]
  Output: [[7,0,0],[-7,0,3]]
  Explanation: result[0][0] = 1*7 = 7; result[1][0] = -1*7 = -7; result[1][2] = 3*1 = 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The standard triple loop computes result[i][j] = sum over p of mat1[i][p]*mat2[p][j], an
O(m*k*n) algorithm. For sparse matrices this wastes enormous work multiplying and adding
zeros that contribute nothing to the result.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: a zero in mat1[i][p] makes the entire inner contribution to that p zero,
so we should skip it. I iterate over the nonzero entries of mat1: for each nonzero
mat1[i][p], I walk row p of mat2 and add mat1[i][p]*mat2[p][j] into result[i][j] for every
nonzero mat2[p][j]. This visits only useful products. Complexity is proportional to the
number of nonzeros times n in the worst case, far better than dense multiply on sparse data.
*/

class SparseMatrixMultiplication {

    static int[][] multiply(int[][] mat1, int[][] mat2) {
        int m = mat1.length;
        int k = mat1[0].length;   // shared dimension
        int n = mat2[0].length;
        int[][] result = new int[m][n]; // zero-initialized by default

        for (int i = 0; i < m; i++) {
            for (int p = 0; p < k; p++) {
                if (mat1[i][p] == 0) continue;          // skip zero -> no contribution
                int v = mat1[i][p];
                for (int j = 0; j < n; j++) {
                    if (mat2[p][j] == 0) continue;      // skip zero on the other side too
                    result[i][j] += v * mat2[p][j];     // accumulate the dot-product term
                }
            }
        }
        return result;
    }

    public static void main(String[] args) {
        int[][] mat1 = {{1,0,0},{-1,0,3}};
        int[][] mat2 = {{7,0,0},{0,0,0},{0,0,1}};
        int[][] r = multiply(mat1, mat2);
        for (int[] row : r) {
            StringBuilder sb = new StringBuilder("[");
            for (int x : row) sb.append(x).append(' ');
            System.out.println(sb.append(']'));
        }
        // [7 0 0 ] / [-7 0 3 ]
    }
}

/* COMPLEXITY: Time O(m*k*n) worst case but skips zeros so ~O(nonzeros * n) on sparse input;
   Space O(m*n) for the result.
   TIPS/GOTCHAS: Loop order i,p,j (not i,j,p) lets you skip a whole inner loop when mat1[i][p]
   is zero. */
