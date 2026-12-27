/*
Problem 06: Candy Crush  [Arrays & Hashing | Medium]
LeetCode: 723 - https://leetcode.com/problems/candy-crush/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an m x n grid "board" of candies (positive integers identify candy types; 0 means
empty), simulate the Candy Crush rules until the board is stable, then return it:
  1) If three or more candies of the same type are adjacent vertically or horizontally,
     all those candies crush simultaneously (become 0).
  2) After crushing, candies above empty cells fall down (gravity); empty cells end up on
     top of each column.
  3) Repeat until no more candies can be crushed.

Constraints: m == board.length; n == board[i].length; 3 <= m,n <= 50; 1 <= board[i][j] <= 2000;
0 means empty.

Example:
  Input:  board = [[110,5,112,113,114],[210,211,5,213,214],[310,311,3,313,314],
                   [410,411,412,5,414],[5,1,512,3,3],[610,4,1,613,614],[710,1,2,713,714],
                   [810,1,2,1,1],[1,1,1,2,2],[4,1,4,4,1014]]
  Output: stable board with all qualifying runs crushed and gravity applied.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would crush ONE group at a time, apply gravity, and restart scanning from
scratch, possibly re-detecting and partially handling overlapping runs incorrectly. Crushing
one group at a time can also break the "simultaneous" rule for overlapping horizontal and
vertical matches and leads to messy bookkeeping and extra passes.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is a mark-then-collapse loop. In each round: (1) scan rows and columns and
MARK every cell that is part of a run of 3+ by negating its value (a sign flag that keeps the
type), which respects simultaneity since marks don't disturb detection; (2) if nothing was
marked, the board is stable and we stop; (3) otherwise apply gravity per column, writing
non-marked candies to the bottom and filling the top with zeros. Repeat. Each round is
O(m*n) and the number of rounds is bounded, giving O((m*n)^2) worst case.
*/

class CandyCrush {

    static int[][] candyCrush(int[][] board) {
        int m = board.length, n = board[0].length;
        boolean stable = false;

        while (!stable) {
            stable = true;

            // STEP 1: mark horizontal runs of 3+ by negating (preserves type via |value|).
            for (int i = 0; i < m; i++) {
                for (int j = 0; j + 2 < n; j++) {
                    int v = Math.abs(board[i][j]);
                    if (v != 0 && v == Math.abs(board[i][j+1]) && v == Math.abs(board[i][j+2])) {
                        board[i][j] = board[i][j+1] = board[i][j+2] = -v; // mark negative
                        stable = false;
                    }
                }
            }
            // STEP 1b: mark vertical runs of 3+.
            for (int j = 0; j < n; j++) {
                for (int i = 0; i + 2 < m; i++) {
                    int v = Math.abs(board[i][j]);
                    if (v != 0 && v == Math.abs(board[i+1][j]) && v == Math.abs(board[i+2][j])) {
                        board[i][j] = board[i+1][j] = board[i+2][j] = -v;
                        stable = false;
                    }
                }
            }

            // STEP 2: apply gravity per column if anything was marked this round.
            if (!stable) {
                for (int j = 0; j < n; j++) {
                    int write = m - 1; // next slot to fill from the bottom
                    for (int i = m - 1; i >= 0; i--) {
                        if (board[i][j] > 0) {        // surviving candy (positive)
                            board[write--][j] = board[i][j];
                        }
                    }
                    while (write >= 0) board[write--][j] = 0; // empty cells on top
                }
            }
        }
        return board;
    }

    public static void main(String[] args) {
        int[][] board = {
            {110,5,112,113,114},
            {210,211,5,213,214},
            {310,311,3,313,314},
            {410,411,412,5,414},
            {5,1,512,3,3},
            {610,4,1,613,614},
            {710,1,2,713,714},
            {810,1,2,1,1},
            {1,1,1,2,2},
            {4,1,4,4,1014}
        };
        int[][] r = candyCrush(board);
        for (int[] row : r) {
            StringBuilder sb = new StringBuilder();
            for (int x : row) sb.append(x).append('\t');
            System.out.println(sb);
        }
    }
}

/* COMPLEXITY: Time O((m*n)^2) worst case (rounds * scan), Space O(1) extra (in place).
   TIPS/GOTCHAS: Negate to mark so detection stays simultaneous; only apply gravity after a
   full mark pass, and only move POSITIVE (surviving) cells. */
