/*
Problem 06: Spiral Matrix II  [Math & Geometry | Medium]
LeetCode: 59 - https://leetcode.com/problems/spiral-matrix-ii/

--- PROBLEM STATEMENT ---
Given a positive integer n, generate an n x n matrix filled with the elements from 1 to n^2
in spiral order (start top-left, fill right, then down, then left, then up, spiraling inward).
Constraints: 1 <= n <= 20.
Example:
  Input:  n = 3
  Output: [[1,2,3],
           [8,9,4],
           [7,6,5]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate a walker starting at (0,0) moving right; at each step place the next counter value,
and when the next cell is out of bounds or already filled (nonzero), rotate the direction
clockwise. This works in O(n^2) time but relies on bounds/zero checks at every single cell and
direction-array bookkeeping, which is more error-prone than tracking boundaries.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the inverse of Spiral Matrix I: instead of reading in spiral order, we write a running
counter 1..n^2 in spiral order. Keep four shrinking boundaries (top, bottom, left, right) and a
counter `val`. Fill the top row left-to-right, the right column top-to-bottom, the bottom row
right-to-left, the left column bottom-to-top, shrinking each boundary after use. Since n x n is
always square, the standard layer loop fills exactly n^2 cells. Time O(n^2), space O(1) extra.
*/

import java.util.Arrays;

class SpiralMatrixII {

    public int[][] generateMatrix(int n) {
        int[][] m = new int[n][n];
        int top = 0, bottom = n - 1, left = 0, right = n - 1;
        int val = 1;                              // next number to place

        while (top <= bottom && left <= right) {
            for (int c = left; c <= right; c++) m[top][c] = val++;   // top row L->R
            top++;
            for (int r = top; r <= bottom; r++) m[r][right] = val++; // right col T->B
            right--;
            if (top <= bottom) {
                for (int c = right; c >= left; c--) m[bottom][c] = val++; // bottom row R->L
                bottom--;
            }
            if (left <= right) {
                for (int r = bottom; r >= top; r--) m[r][left] = val++;   // left col B->T
                left++;
            }
        }
        return m;
    }

    public static void main(String[] args) {
        SpiralMatrixII sol = new SpiralMatrixII();

        System.out.println(Arrays.deepToString(sol.generateMatrix(3)));
        // [[1, 2, 3], [8, 9, 4], [7, 6, 5]]

        System.out.println(Arrays.deepToString(sol.generateMatrix(1)));
        // [[1]]
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1) extra (output excluded).
   TIPS/GOTCHAS: Same boundary technique as Spiral Matrix I but WRITING a counter. Guards before
   the bottom row / left column matter for odd n where the center is filled by one of the first
   two passes. */
