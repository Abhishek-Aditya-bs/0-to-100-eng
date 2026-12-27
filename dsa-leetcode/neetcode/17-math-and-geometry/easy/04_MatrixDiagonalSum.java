/*
Problem 04: Matrix Diagonal Sum  [Math & Geometry | Easy]
LeetCode: 1572 - https://leetcode.com/problems/matrix-diagonal-sum/

--- PROBLEM STATEMENT ---
Given a square matrix mat, return the sum of the matrix diagonals. Include the sum of all
the elements on the primary diagonal and all the elements on the secondary diagonal that
are NOT part of the primary diagonal (so any element shared by both diagonals is counted once).
Constraints: n == mat.length == mat[i].length; 1 <= n <= 100; 1 <= mat[i][j] <= 100.

Example:
  Input:  mat = [[1,2,3],
                 [4,5,6],
                 [7,8,9]]
  Output: 25   (primary 1+5+9 = 15, secondary 3+5+7 = 15, center 5 double-counted -> 25)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to scan the entire n x n matrix and for each cell check whether i == j
(primary diagonal) or i + j == n - 1 (secondary diagonal), adding qualifying cells. That
works but touches all n^2 cells when we really only need the 2n-1 diagonal cells, so it is
wasteful at O(n^2).

--- OPTIMAL (how I'd explain it in an interview) ---
Walk a single index i from 0 to n-1 and add both diagonal cells per step: mat[i][i] for the
primary diagonal and mat[i][n-1-i] for the secondary diagonal. This visits exactly the
diagonal cells in O(n). The only subtlety is the center cell on odd-sized matrices, which
lies on both diagonals and would be added twice, so when n is odd I subtract mat[n/2][n/2]
once to count it a single time.
*/

class MatrixDiagonalSum {

    static int diagonalSum(int[][] mat) {
        int n = mat.length;
        int sum = 0;
        for (int i = 0; i < n; i++) {
            sum += mat[i][i];          // primary diagonal element
            sum += mat[i][n - 1 - i];  // secondary diagonal element
        }
        // For odd n the center cell was added twice; remove one copy.
        if (n % 2 == 1) sum -= mat[n / 2][n / 2];
        return sum;
    }

    public static void main(String[] args) {
        int[][] a = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        System.out.println(diagonalSum(a));          // 25
        int[][] b = {{1, 1, 1, 1}, {1, 1, 1, 1}, {1, 1, 1, 1}, {1, 1, 1, 1}};
        System.out.println(diagonalSum(b));          // 8 (no overlap, even n)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Only subtract the center for ODD n (it sits on both diagonals).
   Secondary index is n-1-i, easy to off-by-one. */
