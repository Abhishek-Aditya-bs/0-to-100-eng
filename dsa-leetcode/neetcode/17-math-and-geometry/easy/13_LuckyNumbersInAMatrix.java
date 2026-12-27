/*
Problem 13: Lucky Numbers in a Matrix  [Math & Geometry | Easy]
LeetCode: 1380 - https://leetcode.com/problems/lucky-numbers-in-a-matrix/

--- PROBLEM STATEMENT ---
Given an m x n matrix of DISTINCT numbers, return all lucky numbers in any order.
A lucky number is an element that is BOTH the minimum element in its row AND the
maximum element in its column.
Constraints: m == mat.length, n == mat[i].length, 1 <= m, n <= 50,
1 <= mat[i][j] <= 10^5, all elements are distinct.

Example:
  Input: matrix = [[3,7,8],[9,11,13],[15,16,17]]
  Output: [15]
  (15 is the min of its row [15,16,17] and the max of its column [8,13,17].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each cell, check whether it is the smallest in its row and the largest in its
column by scanning the whole row and the whole column. That is O(m*n) cells and
each check costs O(m+n), giving O(m*n*(m+n)) time and O(1) extra space. It works
but redundantly rescans rows and columns many times.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute, in one pass, the minimum of each row and the maximum of each column.
A lucky number must equal its row-min and also be its column-max simultaneously.
Because all values are distinct, there can be at most one lucky number, but we
collect any cell where rowMin[i] == colMax[j] and that value sits at (i, j). A
clean trick: collect the set of all row-minimums and the set of all column-maxima;
their intersection is the answer. This runs in O(m*n) time using O(m+n) space.
*/

import java.util.ArrayList;
import java.util.List;

class LuckyNumbersInAMatrix {

    public List<Integer> luckyNumbers(int[][] matrix) {
        int m = matrix.length, n = matrix[0].length;

        // rowMin[i] = minimum value in row i.
        int[] rowMin = new int[m];
        for (int i = 0; i < m; i++) {
            int mn = Integer.MAX_VALUE;
            for (int j = 0; j < n; j++) mn = Math.min(mn, matrix[i][j]);
            rowMin[i] = mn;
        }

        // colMax[j] = maximum value in column j.
        int[] colMax = new int[n];
        for (int j = 0; j < n; j++) {
            int mx = Integer.MIN_VALUE;
            for (int i = 0; i < m; i++) mx = Math.max(mx, matrix[i][j]);
            colMax[j] = mx;
        }

        // A cell is lucky iff it equals both its row-min and its column-max.
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (matrix[i][j] == rowMin[i] && matrix[i][j] == colMax[j]) {
                    result.add(matrix[i][j]);
                }
            }
        }
        return result;
    }

    public static void main(String[] args) {
        LuckyNumbersInAMatrix sol = new LuckyNumbersInAMatrix();

        int[][] m1 = {{3, 7, 8}, {9, 11, 13}, {15, 16, 17}};
        System.out.println("Test 1: " + sol.luckyNumbers(m1)); // [15]

        int[][] m2 = {{1, 10, 4, 2}, {9, 3, 8, 7}, {15, 16, 17, 12}};
        System.out.println("Test 2: " + sol.luckyNumbers(m2)); // [12]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m+n).
   TIPS/GOTCHAS: Distinct values guarantee at most one lucky number. "min in row AND max in column" - don't swap the two conditions. */
