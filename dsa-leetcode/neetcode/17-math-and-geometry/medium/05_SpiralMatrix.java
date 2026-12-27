/*
Problem 05: Spiral Matrix  [Math & Geometry | Medium]
LeetCode: 54 - https://leetcode.com/problems/spiral-matrix/

--- PROBLEM STATEMENT ---
Given an m x n matrix, return all its elements in spiral order (start at top-left, go right,
then down, then left, then up, spiraling inward).
Constraints: 1 <= m, n <= 10; -100 <= cell <= 100.
Example:
  Input:  [[1,2,3],
           [4,5,6],
           [7,8,9]]
  Output: [1,2,3,6,9,8,7,4,5]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One naive idea simulates a walker that turns right whenever the next cell is out of bounds or
already visited, using a separate visited[][] matrix to track progress. That works and is
O(m*n) time, but it costs O(m*n) extra space for the visited grid and the turn-bookkeeping is
fiddly to get exactly right.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain four boundaries: top, bottom, left, right. Repeatedly traverse the top row left-to-
right (then top++), the right column top-to-bottom (then right--), the bottom row right-to-left
(then bottom--), and the left column bottom-to-top (then left++). After each side, shrink that
boundary; guard the bottom-row and left-column passes with top<=bottom and left<=right so we
don't double-visit the last row/column in odd shapes. Time O(m*n), space O(1) beyond the output.
*/

import java.util.ArrayList;
import java.util.List;

class SpiralMatrix {

    public List<Integer> spiralOrder(int[][] matrix) {
        List<Integer> res = new ArrayList<>();
        if (matrix.length == 0) return res;

        int top = 0, bottom = matrix.length - 1;
        int left = 0, right = matrix[0].length - 1;

        while (top <= bottom && left <= right) {
            // 1) top row, left -> right
            for (int c = left; c <= right; c++) res.add(matrix[top][c]);
            top++;

            // 2) right column, top -> bottom
            for (int r = top; r <= bottom; r++) res.add(matrix[r][right]);
            right--;

            // 3) bottom row, right -> left (only if a row remains)
            if (top <= bottom) {
                for (int c = right; c >= left; c--) res.add(matrix[bottom][c]);
                bottom--;
            }

            // 4) left column, bottom -> top (only if a column remains)
            if (left <= right) {
                for (int r = bottom; r >= top; r--) res.add(matrix[r][left]);
                left++;
            }
        }
        return res;
    }

    public static void main(String[] args) {
        SpiralMatrix sol = new SpiralMatrix();

        int[][] a = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        System.out.println(sol.spiralOrder(a)); // [1, 2, 3, 6, 9, 8, 7, 4, 5]

        int[][] b = {{1, 2, 3, 4}, {5, 6, 7, 8}, {9, 10, 11, 12}};
        System.out.println(sol.spiralOrder(b)); // [1, 2, 3, 4, 8, 12, 11, 10, 9, 5, 6, 7]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(1) extra (output excluded).
   TIPS/GOTCHAS: The two inner guards (top<=bottom, left<=right) before the bottom row and left
   column are essential for non-square matrices and single row/column inputs to avoid duplicates. */
