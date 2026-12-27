/*
Problem 12: Design Tic-Tac-Toe  [Arrays & Hashing | Medium]
LeetCode: 348 - https://leetcode.com/problems/design-tic-tac-toe/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a Tic-Tac-Toe game played on an n x n board by two players.
Implement TicTacToe:
  - TicTacToe(int n): initializes the object with board size n.
  - int move(int row, int col, int player): the player (1 or 2) makes a move at (row, col).
    Returns the player id (1 or 2) if that player wins after the move, otherwise 0.
A player wins if they place n marks in a full row, full column, or either diagonal.
Assume moves are valid (no repeated cells), and the game ends once someone wins.

Constraints:
  2 <= n <= 100,  player is 1 or 2,  1 <= row,col <= n (0-indexed), valid moves only.
  At most n^2 calls to move.

Example:
  TicTacToe t = new TicTacToe(3);
  t.move(0,0,1) -> 0
  t.move(0,2,2) -> 0
  t.move(2,2,1) -> 0
  t.move(1,1,2) -> 0
  t.move(2,0,1) -> 0
  t.move(1,0,2) -> 0
  t.move(2,1,1) -> 1   // player 1 completes the bottom row

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach stores the full n x n grid. After each move I scan the affected row, the affected
column, and (if relevant) both diagonals to see if all n cells belong to the same player. Each move
costs O(n) for scanning and the board uses O(n^2) space. That works, but we redo a lot of counting,
re-reading whole lines on every move even though only one cell changed.

--- OPTIMAL (how I'd explain it in an interview) ---
Track running counts instead of the board. Keep rows[i] and cols[j] arrays plus two scalars diag and
antiDiag. Map player 1 to +1 and player 2 to -1, and add that delta to the move's row count, column
count, and any diagonal it touches. A line is won exactly when its accumulated count reaches +n (player 1)
or -n (player 2). Each move is then O(1) time and the whole structure is O(n) space, no full board needed.
*/

class DesignTicTacToe {

    static class TicTacToe {
        private final int[] rows;   // signed count per row
        private final int[] cols;   // signed count per column
        private int diag;           // main diagonal (row == col)
        private int antiDiag;       // anti-diagonal (row + col == n-1)
        private final int n;

        TicTacToe(int n) {
            this.n = n;
            rows = new int[n];
            cols = new int[n];
        }

        int move(int row, int col, int player) {
            int delta = (player == 1) ? 1 : -1; // player 1 adds +1, player 2 adds -1
            rows[row] += delta;                 // update this row's running sum
            cols[col] += delta;                 // update this column's running sum
            if (row == col) diag += delta;             // on main diagonal
            if (row + col == n - 1) antiDiag += delta; // on anti-diagonal
            // If any touched line hit magnitude n, this player completed it.
            if (Math.abs(rows[row]) == n || Math.abs(cols[col]) == n
                    || Math.abs(diag) == n || Math.abs(antiDiag) == n) {
                return player;
            }
            return 0; // no winner yet
        }
    }

    public static void main(String[] args) {
        TicTacToe t = new TicTacToe(3);
        System.out.println(t.move(0, 0, 1)); // 0
        System.out.println(t.move(0, 2, 2)); // 0
        System.out.println(t.move(2, 2, 1)); // 0
        System.out.println(t.move(1, 1, 2)); // 0
        System.out.println(t.move(2, 0, 1)); // 0
        System.out.println(t.move(1, 0, 2)); // 0
        System.out.println(t.move(2, 1, 1)); // 1
    }
}

/* COMPLEXITY: move O(1) time, O(n) space total. TIPS/GOTCHAS: the +1/-1 signing trick avoids two
   separate counters per player; only check Math.abs(...) == n on the four lines the move touched. */
