/*
Problem 24: Largest Submatrix With Rearrangements  [Math & Geometry | Medium]
LeetCode: 1727 - https://leetcode.com/problems/largest-submatrix-with-rearrangements/

--- PROBLEM STATEMENT ---
Given a binary matrix `matrix`, you may reorder the columns of the matrix in any
order. Return the area of the largest submatrix within the rearranged matrix where
every element of the submatrix is 1.

Constraints: m == matrix.length; n == matrix[i].length; 1 <= m*n <= 1e5;
             matrix[i][j] is 0 or 1.

Example:
  Input: matrix = [[0,0,1],[1,1,1],[1,0,1]]
  Output: 4
  (Reorder columns; the largest all-ones submatrix has area 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since columns can be permuted freely, you might try enumerating column orderings
or every subset of rows/columns and check the all-ones area. Enumerating column
permutations is n! and even subset enumeration is exponential, hopelessly slow.
This is purely conceptual; it would be exponential time.

--- OPTIMAL (how I'd explain it in an interview) ---
First transform each cell into the count of consecutive 1's ending at that cell
going upward (column-wise prefix of 1's): if matrix[i][j]==1 then height = height
above + 1, else 0. Now, because we can freely reorder columns, for each row we
sort that row's heights descending. A sorted height h at position k (0-indexed)
means there are k+1 columns each with height >= h, forming a rectangle of area
h*(k+1). Take the max over all rows and positions. This is O(m * n log n) time.
*/

import java.util.Arrays;

class LargestSubmatrixWithRearrangements {

    public int largestSubmatrix(int[][] matrix) {
        int m = matrix.length, n = matrix[0].length;

        // Step 1: build column-wise heights of consecutive 1's ending at each row.
        for (int i = 1; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (matrix[i][j] == 1) matrix[i][j] += matrix[i - 1][j];
            }
        }

        int best = 0;
        // Step 2: for each row, sort heights descending; columns are freely reorderable.
        for (int i = 0; i < m; i++) {
            int[] row = matrix[i].clone();
            Arrays.sort(row);             // ascending
            // Walk from the tallest; at index k from the right there are (count) columns >= row value.
            for (int k = n - 1, width = 1; k >= 0; k--, width++) {
                int h = row[k];           // this height
                best = Math.max(best, h * width); // width columns all have height >= h
            }
        }
        return best;
    }

    public static void main(String[] args) {
        LargestSubmatrixWithRearrangements sol = new LargestSubmatrixWithRearrangements();
        System.out.println(sol.largestSubmatrix(new int[][]{{0, 0, 1}, {1, 1, 1}, {1, 0, 1}})); // 4
        System.out.println(sol.largestSubmatrix(new int[][]{{1, 0, 1, 0, 1}}));                  // 3
        System.out.println(sol.largestSubmatrix(new int[][]{{0, 0}, {0, 0}}));                    // 0
    }
}

/* COMPLEXITY: Time O(m * n log n) (sort per row), Space O(n) per row clone.
   TIPS/GOTCHAS: Heights are per-column prefixes; sorting per row works only because columns can be permuted. */
