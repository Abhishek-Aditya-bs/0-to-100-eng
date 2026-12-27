/*
Problem 20: Convert 1D Array Into 2D Array  [Math & Geometry | Easy]
LeetCode: 2022 - https://leetcode.com/problems/convert-1d-array-into-2d-array/

--- PROBLEM STATEMENT ---
You are given a 0-indexed 1-dimensional integer array original, and two integers
m and n. You are tasked with creating a 2-dimensional array with m rows and n
columns using ALL the elements from original, filling it row by row (the first n
elements form the first row, the next n form the second, and so on).
If it is NOT possible to do so (i.e. m * n != original.length), return an empty
2D array.
Constraints: 1 <= original.length <= 5*10^4, 1 <= m, n <= 4*10^4.

Example:
  Input: original = [1,2,3,4], m = 2, n = 2
  Output: [[1,2],[3,4]]
  Input: original = [1,2,3], m = 1, n = 3 -> Output: [[1,2,3]]
  Input: original = [1,2], m = 1, n = 1   -> Output: [] (2 elements can't fit 1x1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach is to use two nested loops, one over rows and one
over columns, maintaining a running index into original to copy element by
element. First validate that m * n equals original.length, returning an empty
array otherwise. This is O(m*n) time and O(m*n) space for the output - which is
already optimal since we must place every element exactly once.

--- OPTIMAL (how I'd explain it in an interview) ---
The only real insight is the feasibility check: the conversion is possible exactly
when m * n == original.length, otherwise we return an empty array. Given that, the
mapping is direct: element at flat index k goes to row k/n, column k%n. We can
either loop with that index arithmetic or, more cleanly, copy n-element slices of
original into each row using System.arraycopy. Both are O(m*n) time and O(m*n)
output space.
*/

import java.util.Arrays;

class Convert1DArrayInto2DArray {

    public int[][] construct2DArray(int[] original, int m, int n) {
        // Feasibility: all elements must fill exactly an m x n grid.
        if (original.length != (long) m * n) {
            return new int[0][]; // empty 2D array when sizes don't match
        }

        int[][] result = new int[m][n];
        for (int i = 0; i < m; i++) {
            // Row i is the slice original[i*n .. i*n + n).
            System.arraycopy(original, i * n, result[i], 0, n);
        }
        return result;
    }

    public static void main(String[] args) {
        Convert1DArrayInto2DArray sol = new Convert1DArrayInto2DArray();

        System.out.println("[1,2,3,4], 2x2 -> "
                + Arrays.deepToString(sol.construct2DArray(new int[]{1, 2, 3, 4}, 2, 2))); // [[1,2],[3,4]]
        System.out.println("[1,2,3], 1x3 -> "
                + Arrays.deepToString(sol.construct2DArray(new int[]{1, 2, 3}, 1, 3)));     // [[1,2,3]]
        System.out.println("[1,2], 1x1 -> "
                + Arrays.deepToString(sol.construct2DArray(new int[]{1, 2}, 1, 1)));        // []
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for output.
   TIPS/GOTCHAS: Validate m*n == length first (use long to avoid int overflow on the multiply). Flat index k maps to row k/n, col k%n. */
