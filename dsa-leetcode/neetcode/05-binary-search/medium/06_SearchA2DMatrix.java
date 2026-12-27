/*
Problem 06: Search a 2D Matrix  [Binary Search | Medium]
LeetCode: 74 - https://leetcode.com/problems/search-a-2d-matrix/

--- PROBLEM STATEMENT ---
You are given an m x n integer matrix with two properties:
  - Each row is sorted in non-decreasing order (left to right).
  - The first integer of each row is greater than the last integer of the previous row.
Given an integer target, return true if target is in the matrix, else false.
Must run in O(log(m*n)) time.
Constraints: 1 <= m,n <= 100 ; -10^4 <= matrix[i][j], target <= 10^4.
Example:
  Input:  matrix = [[1,3,5,7],[10,11,16,20],[23,30,34,60]], target = 3
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Scan every cell and compare to target, or do a per-row linear scan. That is O(m*n) time,
O(1) space. Correct but ignores the strong ordering and misses the O(log(m*n)) requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Because rows are sorted AND each row's first element exceeds the previous row's last, the
whole matrix is one sorted sequence when read row-major. Treat indices 0..m*n-1 as a single
sorted array and binary search; map a flat index idx to (idx / n, idx % n). Standard binary
search then runs in O(log(m*n)) time, O(1) space.
*/

class SearchA2DMatrix {

    public boolean searchMatrix(int[][] matrix, int target) {
        int m = matrix.length, n = matrix[0].length;
        int lo = 0, hi = m * n - 1;          // treat the grid as one flat sorted array
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            int val = matrix[mid / n][mid % n]; // unflatten index into (row, col)
            if (val == target) return true;
            else if (val < target) lo = mid + 1;
            else hi = mid - 1;
        }
        return false;
    }

    public static void main(String[] args) {
        SearchA2DMatrix s = new SearchA2DMatrix();
        int[][] m = {{1, 3, 5, 7}, {10, 11, 16, 20}, {23, 30, 34, 60}};
        System.out.println(s.searchMatrix(m, 3));  // true
        System.out.println(s.searchMatrix(m, 13)); // false
    }
}

/* COMPLEXITY: Time O(log(m*n)), Space O(1).
   TIPS/GOTCHAS: The "first of each row > last of previous row" guarantee is what lets you
   flatten; row = idx/n and col = idx%n - use the COLUMN count n for both, not m. */
