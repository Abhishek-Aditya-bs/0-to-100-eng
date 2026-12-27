/*
Problem 14: Triangle  [1-D Dynamic Programming | Medium]
LeetCode: 120 - https://leetcode.com/problems/triangle/

--- PROBLEM STATEMENT ---
Given a triangle array, return the minimum path sum from top to bottom. For each
step you may move to an adjacent number on the row below: from index i on row r
you may move to index i or i+1 on row r+1.

Constraints:
  1 <= triangle.length <= 200
  triangle[0].length == 1
  triangle[r].length == triangle[r-1].length + 1
  -10^4 <= triangle[r][c] <= 10^4

Example:
  Input:  triangle = [[2],[3,4],[6,5,7],[4,1,8,3]]
  Output: 11   (2 + 3 + 5 + 1 = 11)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse from the top: at (row, col) take the cell value plus the min of the two
children (col and col+1) on the next row. This explores both branches at every
cell, giving O(2^n) time and O(n) stack depth. The two child paths overlap
heavily, so memoization or bottom-up tabulation removes the redundancy.

--- OPTIMAL (how I'd explain it in an interview) ---
Bottom-up DP using a 1-D array. Start dp = last row of the triangle. Process rows
from second-to-last up to the top: dp[c] = triangle[r][c] + min(dp[c], dp[c+1]).
Each cell folds in the best of its two reachable children. After processing the
top row, dp[0] holds the minimum total path sum. O(n^2) time but only O(n) space,
and it mutates a single rolling array in place.
*/

import java.util.*;

class Triangle {
    public int minimumTotal(List<List<Integer>> triangle) {
        int n = triangle.size();
        // dp starts as the bottom row's values (best path sum from each bottom cell)
        int[] dp = new int[n];
        List<Integer> last = triangle.get(n - 1);
        for (int c = 0; c < n; c++) dp[c] = last.get(c);

        // fold upward: each cell adds min of its two children below
        for (int r = n - 2; r >= 0; r--) {
            List<Integer> row = triangle.get(r);
            for (int c = 0; c <= r; c++) {
                dp[c] = row.get(c) + Math.min(dp[c], dp[c + 1]);
            }
        }
        return dp[0]; // top of the triangle holds the answer
    }

    public static void main(String[] args) {
        Triangle sol = new Triangle();
        List<List<Integer>> t = Arrays.asList(
                Arrays.asList(2),
                Arrays.asList(3, 4),
                Arrays.asList(6, 5, 7),
                Arrays.asList(4, 1, 8, 3));
        System.out.println(sol.minimumTotal(t)); // 11
        System.out.println(sol.minimumTotal(Arrays.asList(Arrays.asList(-10)))); // -10
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: Go bottom-up so each cell sees both children already computed;
   this avoids edge-handling for the triangle's left/right boundaries. */
