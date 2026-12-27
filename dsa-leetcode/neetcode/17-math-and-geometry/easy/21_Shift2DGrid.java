/*
Problem 21: Shift 2D Grid  [Math & Geometry | Easy]
LeetCode: 1260 - https://leetcode.com/problems/shift-2d-grid/

--- PROBLEM STATEMENT ---
Given a 2D grid of size m x n and an integer k, shift the grid k times.
In one shift operation:
  - Element at grid[i][j] moves to grid[i][j + 1].
  - Element at grid[i][n - 1] (last column) moves to grid[i + 1][0] (start of next row).
  - Element at grid[m - 1][n - 1] (bottom-right) moves to grid[0][0] (top-left, wraps around).
Return the 2D grid after applying the shift operation k times.

Constraints:
  - m == grid.length, n == grid[i].length
  - 1 <= m, n <= 50
  - 1 <= m * n <= 100 (effectively small)
  - 0 <= k <= 100, -1000 <= grid[i][j] <= 1000

Example:
  Input:  grid = [[1,2,3],[4,5,6],[7,8,9]], k = 1
  Output: [[9,1,2],[3,4,5],[6,7,8]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to literally perform the shift k separate times. Each single shift walks
every one of the m*n cells, moving each element one position forward (handling the row/grid
wrap). Repeating that k times costs O(k * m * n) time, with O(m * n) extra space for the
buffer used each pass. It works but it is wasteful because we re-touch every element k times.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the grid is just a flattened 1D array of length m*n that we rotate
right by k. Flatten index (i, j) -> i*n + j. After k shifts, the element originally at flat
index p lands at (p + k) mod (m*n). So I compute, for each new flat position, where its value
came from in a single pass: newGrid[(p + k) % total] = grid[p]. I reduce k mod total first so
huge k values do not matter. This is O(m * n) time and O(m * n) space, one pass, no repetition.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class Shift2DGrid {

    public List<List<Integer>> shiftGrid(int[][] grid, int k) {
        int m = grid.length;          // number of rows
        int n = grid[0].length;       // number of columns
        int total = m * n;            // total number of cells
        k %= total;                   // shifting by total is a no-op, so reduce k

        // Pre-build the result grid filled with placeholders so we can index any cell.
        List<List<Integer>> result = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            List<Integer> row = new ArrayList<>(Arrays.asList(new Integer[n]));
            result.add(row);
        }

        // Single pass: map each source cell to its destination flat index.
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                int flat = i * n + j;             // 1D index of the source cell
                int dest = (flat + k) % total;    // destination flat index after k shifts
                int destRow = dest / n;           // convert flat -> (row, col)
                int destCol = dest % n;
                result.get(destRow).set(destCol, grid[i][j]);
            }
        }
        return result;
    }

    public static void main(String[] args) {
        Shift2DGrid sol = new Shift2DGrid();

        int[][] grid1 = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        System.out.println(sol.shiftGrid(grid1, 1));
        // Expected: [[9, 1, 2], [3, 4, 5], [6, 7, 8]]

        int[][] grid2 = {{3, 8, 1, 9}, {19, 7, 2, 5}, {4, 6, 11, 10}, {12, 0, 21, 13}};
        System.out.println(sol.shiftGrid(grid2, 4));
        // Expected: [[12, 0, 21, 13], [3, 8, 1, 9], [19, 7, 2, 5], [4, 6, 11, 10]]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n). TIPS/GOTCHAS: Treat the grid as a flat array and
   rotate right; always do k %= (m*n) first so large k does not blow up or cause modulo errors. */
