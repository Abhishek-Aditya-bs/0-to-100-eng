/*
Problem 04: Rotate Image  [Math & Geometry | Medium]
LeetCode: 48 - https://leetcode.com/problems/rotate-image/

--- PROBLEM STATEMENT ---
You are given an n x n 2D matrix representing an image. Rotate the image by 90 degrees
clockwise, IN PLACE (you must modify the input matrix directly, no other 2D array).
Constraints: n == matrix.length == matrix[i].length; 1 <= n <= 20; -1000 <= cell <= 1000.
Example:
  Input:  [[1,2,3],
           [4,5,6],
           [7,8,9]]
  Output: [[7,4,1],
           [8,5,2],
           [9,6,3]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The obvious approach allocates a new n x n matrix and copies each element to its rotated
position: element (i, j) lands at (j, n-1-i). Then copy the result back into the input. This
is O(n^2) time but uses O(n^2) extra space, which violates the in-place requirement that makes
this problem interesting.

--- OPTIMAL (how I'd explain it in an interview) ---
A 90-degree clockwise rotation equals: transpose the matrix (swap a[i][j] with a[j][i]), then
reverse each row. The transpose flips across the main diagonal; reversing each row then mirrors
horizontally, and the two together produce the rotation. Both steps are in place and O(n^2)
time with O(1) extra space. (Alternatively, rotate four cells at a time in concentric rings.)
*/

import java.util.Arrays;

class RotateImage {

    public void rotate(int[][] matrix) {
        int n = matrix.length;

        // Step 1: transpose - swap a[i][j] with a[j][i] for j > i (upper triangle only).
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                int tmp = matrix[i][j];
                matrix[i][j] = matrix[j][i];
                matrix[j][i] = tmp;
            }
        }

        // Step 2: reverse each row -> completes the clockwise rotation.
        for (int i = 0; i < n; i++) {
            int lo = 0, hi = n - 1;
            while (lo < hi) {
                int tmp = matrix[i][lo];
                matrix[i][lo] = matrix[i][hi];
                matrix[i][hi] = tmp;
                lo++; hi--;
            }
        }
    }

    public static void main(String[] args) {
        RotateImage sol = new RotateImage();

        int[][] a = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        sol.rotate(a);
        System.out.println(Arrays.deepToString(a)); // [[7, 4, 1], [8, 5, 2], [9, 6, 3]]

        int[][] b = {{5, 1, 9, 11}, {2, 4, 8, 10}, {13, 3, 6, 7}, {15, 14, 12, 16}};
        sol.rotate(b);
        System.out.println(Arrays.deepToString(b)); // [[15,13,2,5],[14,3,4,1],[12,6,8,9],[16,7,10,11]]
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1).
   TIPS/GOTCHAS: For CLOCKWISE = transpose then reverse each ROW. For counter-clockwise =
   transpose then reverse each COLUMN. Transpose loop must start j at i+1 to avoid undoing swaps. */
