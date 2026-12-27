/*
Problem 01: N Queens  [Backtracking | Hard]
LeetCode: 51 - https://leetcode.com/problems/n-queens/

--- PROBLEM STATEMENT ---
The n-queens puzzle places n queens on an n x n chessboard so that no two queens
attack each other. Two queens attack each other if they share the same row, the
same column, or the same diagonal. Return ALL distinct solutions; each solution is
a board drawn with 'Q' for a queen and '.' for an empty square.
Constraints: 1 <= n <= 9.

Example:
  Input:  n = 4
  Output: [[".Q..","...Q","Q...","..Q."],
           ["..Q.","Q...","...Q",".Q.."]]
  (the two distinct ways to place 4 queens on a 4x4 board)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively, I could choose n squares out of n*n and check whether the chosen placement
is a valid configuration of n non-attacking queens. That is C(n*n, n) combinations,
which explodes combinatorially and is hopeless even for small n. A slightly better
naive version places one queen per row but still tries all n^n column assignments and
validates each, costing O(n^n) time. Both ignore the structure that lets us prune early.

--- OPTIMAL (how I'd explain it in an interview) ---
Place exactly one queen per row and backtrack column by column. The key insight is
O(1) conflict checking using three boolean sets: one for columns, one for the "/"
diagonals (indexed by row+col), and one for the "\" diagonals (indexed by row-col,
offset by n-1 to stay non-negative). For each row I try every free column, mark the
three sets, recurse to the next row, then unmark. When I reach row n I record the board.
Pruning via the sets cuts the search drastically below the naive bounds.
*/

import java.util.ArrayList;
import java.util.List;

class NQueens {

    public List<List<String>> solveNQueens(int n) {
        List<List<String>> result = new ArrayList<>();
        int[] queenCol = new int[n];          // queenCol[r] = column of the queen in row r
        boolean[] cols = new boolean[n];       // occupied columns
        boolean[] diag1 = new boolean[2 * n];  // "/" diagonals, key = row + col
        boolean[] diag2 = new boolean[2 * n];  // "\" diagonals, key = row - col + (n-1)
        backtrack(0, n, queenCol, cols, diag1, diag2, result);
        return result;
    }

    private void backtrack(int row, int n, int[] queenCol,
                           boolean[] cols, boolean[] diag1, boolean[] diag2,
                           List<List<String>> result) {
        if (row == n) {                        // placed a queen in every row -> valid board
            result.add(buildBoard(queenCol, n));
            return;
        }
        for (int col = 0; col < n; col++) {
            int d1 = row + col;                // index for "/" diagonal
            int d2 = row - col + (n - 1);      // index for "\" diagonal (shifted positive)
            if (cols[col] || diag1[d1] || diag2[d2]) continue; // square is attacked -> skip

            // place queen and mark all three constraints
            queenCol[row] = col;
            cols[col] = diag1[d1] = diag2[d2] = true;

            backtrack(row + 1, n, queenCol, cols, diag1, diag2, result);

            // undo (backtrack)
            cols[col] = diag1[d1] = diag2[d2] = false;
        }
    }

    private List<String> buildBoard(int[] queenCol, int n) {
        List<String> board = new ArrayList<>();
        for (int r = 0; r < n; r++) {
            char[] line = new char[n];
            for (int c = 0; c < n; c++) line[c] = '.';
            line[queenCol[r]] = 'Q';           // place the queen in its recorded column
            board.add(new String(line));
        }
        return board;
    }

    public static void main(String[] args) {
        NQueens solver = new NQueens();

        List<List<String>> sols4 = solver.solveNQueens(4);
        System.out.println("n=4 -> " + sols4.size() + " solution(s):");
        for (List<String> board : sols4) {
            for (String row : board) System.out.println("  " + row);
            System.out.println();
        }

        System.out.println("n=1 -> " + solver.solveNQueens(1).size() + " solution(s)"); // expect 1
        System.out.println("n=8 -> " + solver.solveNQueens(8).size() + " solution(s)"); // expect 92
    }
}

/* COMPLEXITY: Time O(n!) (one queen per row, pruned by column/diagonal sets), Space O(n) for the recursion + sets (plus O(n^2) per emitted board).
   TIPS/GOTCHAS: Use row+col and row-col+(n-1) to map both diagonal families to array indices in O(1); always undo every mark on the way back up. */
