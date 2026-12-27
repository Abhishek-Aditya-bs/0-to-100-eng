/*
Problem 42: Find Valid Matrix Given Row and Column Sums  [Greedy | Medium]
LeetCode: 1605 - https://leetcode.com/problems/find-valid-matrix-given-row-and-column-sums/

--- PROBLEM STATEMENT ---
You are given two arrays `rowSum` (length m) and `colSum` (length n) of non-negative integers,
where rowSum[i] is the required sum of the i-th row and colSum[j] is the required sum of the
j-th column of an m x n matrix of non-negative integers. Return ANY matrix that satisfies these
constraints. It is guaranteed a valid matrix exists (sum(rowSum) == sum(colSum)).
Constraints: 1 <= m, n <= 500, 0 <= rowSum[i], colSum[j] <= 10^8.
Example: Input rowSum = [3,8], colSum = [4,7] -> Output [[3,0],[1,7]]
  (row sums 3 and 8; col sums 4 and 7).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try to set up a linear system / flow problem and solve for feasible cell values, or
backtrack over cell assignments testing constraints. Both are heavy: backtracking is exponential
and a flow formulation is overkill for a problem that always has a solution. The insight that
makes those unnecessary is that we are free to return ANY valid matrix.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a greedy water-filling pass. For each cell (i, j), place the maximum it can absorb without
breaking either constraint: value = min(remaining rowSum[i], remaining colSum[j]). Then subtract
that value from both rowSum[i] and colSum[j]. Because total row demand equals total column demand,
greedily satisfying the smaller of the two each step always leaves a consistent remainder, so a
single O(m*n) pass produces a valid matrix. No backtracking needed.
*/

import java.util.Arrays;

class FindValidMatrixGivenRowAndColumnSums {
    static int[][] restoreMatrix(int[] rowSum, int[] colSum) {
        int m = rowSum.length, n = colSum.length;
        int[][] res = new int[m][n];
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                int v = Math.min(rowSum[i], colSum[j]); // greedily fill the tighter constraint
                res[i][j] = v;
                rowSum[i] -= v;                          // consume from row budget
                colSum[j] -= v;                          // consume from column budget
            }
        }
        return res;
    }

    public static void main(String[] args) {
        System.out.println(Arrays.deepToString(restoreMatrix(new int[]{3, 8}, new int[]{4, 7})));
        // e.g. [[3, 0], [1, 7]]
        System.out.println(Arrays.deepToString(restoreMatrix(new int[]{5, 7, 10}, new int[]{8, 6, 8})));
    }
}

/* COMPLEXITY: Time O(m*n), Space O(1) extra (output aside).
   TIPS/GOTCHAS: Always take min(rowSum[i], colSum[j]); subtracting from BOTH keeps the invariant.
   Guaranteed feasible because total row sum == total col sum, so the last cells resolve cleanly. */
