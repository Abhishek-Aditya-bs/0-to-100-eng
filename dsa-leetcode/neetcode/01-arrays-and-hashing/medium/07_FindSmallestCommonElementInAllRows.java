/*
Problem 07: Find Smallest Common Element in All Rows  [Arrays & Hashing | Medium]
LeetCode: 1198 - https://leetcode.com/problems/find-smallest-common-element-in-all-rows/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an m x n matrix "mat" where every row is sorted in strictly increasing order, return
the SMALLEST common element that appears in all rows. If there is no common element, return -1.

Constraints: m == mat.length; n == mat[i].length; 1 <= m,n <= 500;
1 <= mat[i][j] <= 1e4; each row is strictly increasing.

Example:
  Input:  mat = [[1,2,3,4,5],
                 [2,4,5,8,10],
                 [3,5,7,9,11],
                 [1,3,5,7,9]]
  Output: 5
  Explanation: 5 is the only value present in every row, hence it is the smallest common one.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach takes the first row and, for each of its values in increasing order,
binary-searches every other row for that value; the first value found in all rows is the
answer. That is O(n * m * log n). It works but performs many independent searches and does
not exploit a single combined scan of the values.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: count how many rows each value appears in using a frequency array sized to
the value range (values up to 1e4). Since each row is strictly increasing, every value in a
row is distinct, so I can simply tally each entry. The smallest value whose count equals m
(the number of rows) is the answer. Scan the frequency array ascending and return the first
value hitting count m, else -1. O(m*n) time.
*/

class FindSmallestCommonElementInAllRows {

    static int smallestCommonElement(int[][] mat) {
        int m = mat.length;
        int[] count = new int[10001]; // values are in [1, 1e4]

        // Tally each value's occurrences across all rows (rows strictly increasing => no dup per row).
        for (int[] row : mat) {
            for (int v : row) {
                count[v]++;
            }
        }

        // Smallest value present in every row has count == m.
        for (int v = 1; v <= 10000; v++) {
            if (count[v] == m) return v;
        }
        return -1; // no common element
    }

    public static void main(String[] args) {
        int[][] mat = {
            {1,2,3,4,5},
            {2,4,5,8,10},
            {3,5,7,9,11},
            {1,3,5,7,9}
        };
        System.out.println(smallestCommonElement(mat)); // 5
        int[][] none = {{1,2,3},{4,5,6}};
        System.out.println(smallestCommonElement(none)); // -1
    }
}

/* COMPLEXITY: Time O(m*n), Space O(V) where V = value range (1e4).
   TIPS/GOTCHAS: Counting works only because each row is STRICTLY increasing (no duplicates
   within a row); a value common to all rows has count exactly equal to the number of rows. */
