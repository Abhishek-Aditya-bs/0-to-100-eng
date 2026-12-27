/*
Problem 11: Largest Local Values in a Matrix  [Math & Geometry | Easy]
LeetCode: 2373 - https://leetcode.com/problems/largest-local-values-in-a-matrix/

--- PROBLEM STATEMENT ---
You are given an n x n integer matrix grid. Generate an (n-2) x (n-2) integer
matrix maxLocal such that maxLocal[i][j] is equal to the LARGEST value of the
3x3 submatrix in grid centered around row i+1 and column j+1.
In other words, for every 3x3 contiguous window in grid, the corresponding cell
in maxLocal holds the max of those 9 values.
Constraints: n == grid.length == grid[i].length, 3 <= n <= 100, 1 <= grid[i][j] <= 100.

Example:
  Input: grid = [[9,9,8,1],[5,6,2,6],[8,2,6,4],[6,2,2,2]]
  Output: [[9,9],[8,6]]
  (Top-left 3x3 max is 9, etc. Result is 2x2 since n=4 -> n-2=2.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute force IS basically the direct approach here because the problem
definition is itself a sliding window. For each of the (n-2)x(n-2) output cells,
scan the corresponding 3x3 block (9 cells) and take the maximum. There are
(n-2)^2 output cells and each costs 9 constant work, so total time is O(n^2) and
space is O(n^2) for the output. There is no asymptotically cheaper approach since
we must at least read every input cell, so the naive scan is already optimal.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the answer matrix has dimensions (n-2)x(n-2), and each
entry is just the max over a fixed-size 3x3 window. We iterate the top-left
corner of each window from (0,0) to (n-3,n-3), and for each window compute the
max of the 9 cells with two nested inner loops. Since the window size is constant
(9), this is effectively linear in the number of cells: O(n^2). No extra data
structures beyond the output are needed.
*/

class LargestLocalValuesInAMatrix {

    // Returns the (n-2)x(n-2) matrix of 3x3 local maxima.
    public int[][] largestLocal(int[][] grid) {
        int n = grid.length;
        int[][] maxLocal = new int[n - 2][n - 2]; // output is shrunk by 2 in each dim

        // Iterate over each 3x3 window's top-left corner (i, j).
        for (int i = 0; i < n - 2; i++) {
            for (int j = 0; j < n - 2; j++) {
                int best = 0; // values are >= 1, so 0 is a safe initial min
                // Scan the 3x3 block anchored at (i, j).
                for (int di = 0; di < 3; di++) {
                    for (int dj = 0; dj < 3; dj++) {
                        best = Math.max(best, grid[i + di][j + dj]);
                    }
                }
                maxLocal[i][j] = best; // record the local maximum
            }
        }
        return maxLocal;
    }

    public static void main(String[] args) {
        LargestLocalValuesInAMatrix sol = new LargestLocalValuesInAMatrix();

        int[][] grid1 = {{9, 9, 8, 1}, {5, 6, 2, 6}, {8, 2, 6, 4}, {6, 2, 2, 2}};
        int[][] r1 = sol.largestLocal(grid1);
        System.out.println("Test 1: " + java.util.Arrays.deepToString(r1)); // [[9, 9], [8, 6]]

        int[][] grid2 = {{1, 1, 1, 1, 1}, {1, 1, 1, 1, 1}, {1, 1, 2, 1, 1},
                         {1, 1, 1, 1, 1}, {1, 1, 1, 1, 1}};
        int[][] r2 = sol.largestLocal(grid2);
        System.out.println("Test 2: " + java.util.Arrays.deepToString(r2)); // [[2,2,2],[2,2,2],[2,2,2]]
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2) for output (O(1) extra).
   TIPS/GOTCHAS: Output dims are (n-2)x(n-2), not n x n. Window stride is 1; init max to 0 since values >= 1. */
