/*
Problem 23: Minimum Operations to Make a Uni-Value Grid  [Math & Geometry | Medium]
LeetCode: 2033 - https://leetcode.com/problems/minimum-operations-to-make-a-uni-value-grid/

--- PROBLEM STATEMENT ---
Given a 2D integer grid and an integer x, in one operation you may add x or
subtract x from any single element. Return the minimum number of operations to
make every element of the grid equal. If it is impossible, return -1.

Constraints: 1 <= m, n <= 1e5, m*n <= 1e5; 1 <= x, grid[i][j] <= 1e4.

Example:
  Input: grid = [[2,4],[6,8]], x = 2
  Output: 4   (turn all to 4: 2->4 is 1 op, 6->4 is 1 op, 8->4 is 2 ops = 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Flatten the grid, then for every candidate target value try converting all
elements to it (each conversion costs |a-target|/x ops, only valid if divisible).
Trying every distinct element as the target and summing costs is O(N^2). It works
but is wasteful; space O(N) to hold the flattened array.

--- OPTIMAL (how I'd explain it in an interview) ---
Two elements can only ever be made equal if they share the same remainder mod x;
check that all elements have the same value mod the first element's remainder,
else return -1. The cost to a target T is sum |a-T|/x; minimizing sum of absolute
differences is the classic median trick — the optimal target is the median of the
sorted values. Sort, pick the median, sum |a-median|/x. This is O(N log N) time.
*/

import java.util.Arrays;

class MinimumOperationsToMakeAUniValueGrid {

    public int minOperations(int[][] grid, int x) {
        int m = grid.length, n = grid[0].length;
        int[] vals = new int[m * n];
        int idx = 0;
        for (int[] row : grid)
            for (int v : row)
                vals[idx++] = v;

        // All elements must share the same remainder mod x; otherwise impossible.
        int base = vals[0] % x;
        for (int v : vals)
            if (v % x != base) return -1;

        // Sum of |a - target| is minimized when target = median of the values.
        Arrays.sort(vals);
        int median = vals[vals.length / 2];

        // Each element needs |a - median| / x operations.
        int ops = 0;
        for (int v : vals)
            ops += Math.abs(v - median) / x;
        return ops;
    }

    public static void main(String[] args) {
        MinimumOperationsToMakeAUniValueGrid sol = new MinimumOperationsToMakeAUniValueGrid();
        System.out.println(sol.minOperations(new int[][]{{2, 4}, {6, 8}}, 2)); // 4
        System.out.println(sol.minOperations(new int[][]{{1, 5}, {2, 3}}, 1)); // 5
        System.out.println(sol.minOperations(new int[][]{{1, 2}, {3, 4}}, 2)); // -1
    }
}

/* COMPLEXITY: Time O(N log N) for the sort (N = m*n), Space O(N).
   TIPS/GOTCHAS: The median minimizes total absolute deviation; remember the mod-x feasibility check first. */
