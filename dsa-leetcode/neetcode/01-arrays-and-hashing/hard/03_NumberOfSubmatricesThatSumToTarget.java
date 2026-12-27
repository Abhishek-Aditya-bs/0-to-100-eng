/*
Problem 03: Number of Submatrices that Sum to Target  [Arrays & Hashing | Hard]
LeetCode: 1074 - https://leetcode.com/problems/number-of-submatrices-that-sum-to-target/

--- PROBLEM STATEMENT ---
Given a matrix and an integer target, return the number of non-empty submatrices
that sum to target. A submatrix (x1,y1,x2,y2) is all cells matrix[x][y] with
x1<=x<=x2 and y1<=y<=y2. Two submatrices differ if any of their four coordinates
differ.
Constraints: 1 <= rows, cols <= 100; -1000 <= matrix[i][j] <= 1000;
             -10^8 <= target <= 10^8.

Example:
  Input:  matrix = [[0,1,0],[1,1,1],[0,1,0]], target = 0
  Output: 4   (the four 1x1 submatrices containing a 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every submatrix by choosing its top-left and bottom-right corners
(O(R^2 * C^2) choices) and sum the cells inside each (O(R*C) per sum), giving
O(R^3 * C^3) — way too slow. A 2D prefix-sum makes each submatrix sum O(1), cutting
it to O(R^2 * C^2) ≈ 10^8 for 100x100, which is borderline but still wasteful
compared to the optimal.

--- OPTIMAL (how I'd explain it in an interview) ---
Reduce 2D to 1D: fix a pair of rows (top, bottom). Compress those rows into a single
1D array where col[c] is the column sum from row top to row bottom (using a prefix
sum over rows so this collapse is O(C) per row pair). Now "submatrices bounded by
these two rows that sum to target" becomes the classic "count subarrays with sum =
target" on that 1D array, solved in O(C) with a HashMap of running-prefix-sum
frequencies. There are O(R^2) row pairs, each costing O(C), for O(R^2 * C) total.
*/

import java.util.HashMap;
import java.util.Map;

class NumberOfSubmatricesThatSumToTarget {

    public int numSubmatrixSumTarget(int[][] matrix, int target) {
        int rows = matrix.length, cols = matrix[0].length;

        // Build column-prefix sums per column: pre[r][c] = sum of matrix[0..r-1][c].
        // pre has one extra leading row of zeros for easy range subtraction.
        int[][] pre = new int[rows + 1][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                pre[r + 1][c] = pre[r][c] + matrix[r][c];

        int count = 0;
        // Fix the top and bottom row boundaries.
        for (int top = 0; top < rows; top++) {
            for (int bottom = top; bottom < rows; bottom++) {
                // Collapse rows [top..bottom] into a 1D array of column sums.
                // Then count subarrays summing to target via prefix-sum + HashMap.
                Map<Integer, Integer> freq = new HashMap<>();
                freq.put(0, 1);   // empty prefix has sum 0, occurring once
                int running = 0;
                for (int c = 0; c < cols; c++) {
                    int colSum = pre[bottom + 1][c] - pre[top][c]; // sum of this column slice
                    running += colSum;
                    // Number of earlier prefixes equal to (running - target) = subarrays = target.
                    count += freq.getOrDefault(running - target, 0);
                    freq.merge(running, 1, Integer::sum);
                }
            }
        }
        return count;
    }

    public static void main(String[] args) {
        NumberOfSubmatricesThatSumToTarget s = new NumberOfSubmatricesThatSumToTarget();
        System.out.println("Test 1: " + s.numSubmatrixSumTarget(
                new int[][]{{0, 1, 0}, {1, 1, 1}, {0, 1, 0}}, 0)); // 4
        System.out.println("Test 2: " + s.numSubmatrixSumTarget(
                new int[][]{{1, -1}, {-1, 1}}, 0));                // 5
    }
}

/* COMPLEXITY: Time O(R^2 * C), Space O(R*C) for prefix sums + O(C) for the map.
   TIPS/GOTCHAS: Collapse a fixed row band into 1D, then it's "subarray sum = K".
   Seed the HashMap with {0:1} so submatrices starting at column 0 are counted. */
