/*
Problem 02: N Queens II  [Backtracking | Hard]
LeetCode: 52 - https://leetcode.com/problems/n-queens-ii/

--- PROBLEM STATEMENT ---
The n-queens puzzle places n queens on an n x n chessboard so that no two queens
attack each other (no shared row, column, or diagonal). Instead of returning every
board, return only the COUNT of distinct solutions to the n-queens puzzle.
Constraints: 1 <= n <= 9.

Example:
  Input:  n = 4
  Output: 2
  (there are exactly two distinct ways to place 4 non-attacking queens on a 4x4 board)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach mirrors building every board: place one queen per row, try all n^n
column assignments, validate each full assignment for conflicts, and increment a counter
for valid ones. Validation of a board is O(n^2) and there are O(n^n) candidates, so it is
exponential and wasteful because it doesn't prune partial conflicts. We don't even need
to store the boards, but the naive count still explores far too many dead branches.

--- OPTIMAL (how I'd explain it in an interview) ---
Same backtracking skeleton as N Queens but we never materialize boards; we just count.
Place one queen per row, track occupied columns and both diagonal families (row+col and
row-col offset) in boolean sets for O(1) conflict checks, and increment the counter when
we successfully place a queen in the last row. A neat alternative is a bitmask version
that stores columns/diagonals as integer bitmasks, which is the same idea with constant-
factor speedups. Pruning invalid partial placements is what makes it tractable.
*/

class NQueensII {

    private int count;

    public int totalNQueens(int n) {
        count = 0;
        boolean[] cols = new boolean[n];        // occupied columns
        boolean[] diag1 = new boolean[2 * n];   // "/" diagonals, key = row + col
        boolean[] diag2 = new boolean[2 * n];   // "\" diagonals, key = row - col + (n-1)
        backtrack(0, n, cols, diag1, diag2);
        return count;
    }

    private void backtrack(int row, int n, boolean[] cols, boolean[] diag1, boolean[] diag2) {
        if (row == n) {                         // all rows filled -> one valid arrangement
            count++;
            return;
        }
        for (int col = 0; col < n; col++) {
            int d1 = row + col;
            int d2 = row - col + (n - 1);
            if (cols[col] || diag1[d1] || diag2[d2]) continue; // attacked -> skip

            cols[col] = diag1[d1] = diag2[d2] = true;   // place queen
            backtrack(row + 1, n, cols, diag1, diag2);
            cols[col] = diag1[d1] = diag2[d2] = false;  // remove queen (backtrack)
        }
    }

    public static void main(String[] args) {
        NQueensII solver = new NQueensII();
        System.out.println("n=4 -> " + solver.totalNQueens(4)); // expect 2
        System.out.println("n=1 -> " + solver.totalNQueens(1)); // expect 1
        System.out.println("n=8 -> " + solver.totalNQueens(8)); // expect 92
    }
}

/* COMPLEXITY: Time O(n!) pruned, Space O(n) for recursion + boolean sets (no boards stored).
   TIPS/GOTCHAS: Identical to N Queens but only a counter is needed - don't build boards. The bitmask variant is a common follow-up optimization. */
