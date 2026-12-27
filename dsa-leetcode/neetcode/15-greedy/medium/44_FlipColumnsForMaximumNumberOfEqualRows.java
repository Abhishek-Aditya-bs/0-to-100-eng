/*
Problem 44: Flip Columns For Maximum Number of Equal Rows  [Greedy | Medium]
LeetCode: 1072 - https://leetcode.com/problems/flip-columns-for-maximum-number-of-equal-rows/

--- PROBLEM STATEMENT ---
You are given an m x n binary matrix `matrix`. You may choose any number of columns and flip
EVERY cell in each chosen column (0 -> 1, 1 -> 0). Return the maximum number of rows that can be
made to have all values equal (all 0s or all 1s) after some sequence of column flips.
Constraints: 1 <= m, n <= 300, matrix[i][j] is 0 or 1.
Example: Input matrix = [[0,0,0],[0,0,1],[1,1,0]] -> Output 2
  (flip the last column: rows become [0,0,1],[0,0,0],[1,1,1]; rows 1 and 2 are now uniform...
   actually flipping cols to make rows uniform, the max set of compatible rows has size 2).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach tries all 2^n subsets of columns to flip, and for each subset counts how many
rows became uniform — that is O(2^n * m * n), exponential in n (up to 300), completely infeasible.
You could instead, for each row, decide a flip pattern that makes it uniform and count rows sharing
it, but matching patterns naively pairwise is O(m^2 * n).

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: two rows can BOTH become uniform under the SAME set of column flips iff they are
identical or exact complements of each other. Normalize each row: if it starts with 1, flip the
whole row (so every pattern's first bit is 0). Identical and complementary rows then map to the
same normalized signature. Count signature frequencies in a hash map; the answer is the largest
count. This is O(m*n) time using string keys, no exponential search.
*/

import java.util.HashMap;
import java.util.Map;

class FlipColumnsForMaximumNumberOfEqualRows {
    static int maxEqualRowsAfterFlips(int[][] matrix) {
        Map<String, Integer> freq = new HashMap<>(); // normalized pattern -> count of rows
        int n = matrix[0].length;
        for (int[] row : matrix) {
            StringBuilder key = new StringBuilder();
            int first = row[0];                       // normalize so the pattern starts with 0
            for (int j = 0; j < n; j++) {
                // XOR with first: identical rows AND complementary rows produce the same key
                key.append(row[j] ^ first);
            }
            String k = key.toString();
            freq.merge(k, 1, Integer::sum);
        }
        int best = 0;
        for (int c : freq.values()) best = Math.max(best, c);
        return best;
    }

    public static void main(String[] args) {
        System.out.println(maxEqualRowsAfterFlips(new int[][]{{0, 1}, {1, 1}})); // 1
        System.out.println(maxEqualRowsAfterFlips(new int[][]{{0, 1}, {1, 0}})); // 2
        System.out.println(maxEqualRowsAfterFlips(new int[][]{{0, 0, 0}, {0, 0, 1}, {1, 1, 0}})); // 2
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the keys.
   TIPS/GOTCHAS: Rows that are equal OR exact complements are mutually compatible -> normalize
   relative to the first bit (XOR with row[0]) so both collapse to one key. The answer is the
   max bucket size. */
