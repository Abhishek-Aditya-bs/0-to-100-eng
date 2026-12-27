/*
Problem 20: Check if Move Is Legal  [Graphs | Medium]
LeetCode: 1958 - https://leetcode.com/problems/check-if-move-is-legal/

--- PROBLEM STATEMENT ---
You are given an 8x8 `board` of characters: '.' empty, 'W' white, 'B' black. You place a
piece of color `color` at empty cell (rMove, cMove). The move is LEGAL if that cell becomes
an endpoint of a "good line". A good line is a horizontal/vertical/diagonal line of >= 3
cells where the two endpoints are your `color`, and every cell strictly between them is the
OPPOSITE color (no empties, all opponent). Return true if placing the piece makes at least
one good line in any of the 8 directions.
Constraints: board.length == board[i].length == 8; board[rMove][cMove] == '.';
color is 'W' or 'B'.

Example:
Input:  board has row 4 = [".",".",".","B",".",".",".","."] with W pieces arranged so that
        placing 'W' at (4,3) sandwiches Bs between two Ws; color='W', rMove=4, cMove=3.
Output: true  (a good line of length >= 3 is formed in some direction)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The board is fixed at 8x8, so there's no asymptotic blow-up to worry about — the natural
approach IS essentially the intended one. A truly naive idea is to enumerate every line
through the cell and validate it fully; but since lines are short and bounded, scanning
each of the 8 directions is already cheap and direct.

--- OPTIMAL (how I'd explain it in an interview) ---
First conceptually set board[rMove][cMove] = color. Then for each of the 8 directions
(the cell's "graph neighbors"), walk outward: the very first step must land on the OPPOSITE
color (so the line has interior opponent cells). Keep stepping while seeing opponent cells;
if you eventually land on your own color after >= 1 opponent cell, that's a good line of
length >= 3 -> legal. If you hit an empty cell, the board edge, or your color immediately,
that direction fails. If any of the 8 directions yields a good line, return true. O(8*8)=O(1).
*/

class CheckIfMoveIsLegal {

    private static final int[][] DIRS = {
        {0,1},{0,-1},{1,0},{-1,0},{1,1},{1,-1},{-1,1},{-1,-1}
    };

    public boolean checkMove(char[][] board, int rMove, int cMove, char color) {
        board[rMove][cMove] = color; // tentatively place the piece (it's the endpoint)
        for (int[] d : DIRS) {
            if (isGoodLine(board, rMove, cMove, d[0], d[1], color)) {
                return true; // any single good line makes the move legal
            }
        }
        return false;
    }

    // Walk from (r,c) in direction (dr,dc); a good line ends at our color with all
    // strictly-between cells being the opponent's, length >= 3.
    private boolean isGoodLine(char[][] board, int r, int c, int dr, int dc, char color) {
        char opp = (color == 'W') ? 'B' : 'W';
        int length = 1;       // starting cell is our endpoint
        r += dr; c += dc;
        while (r >= 0 && r < 8 && c >= 0 && c < 8) {
            char cell = board[r][c];
            if (cell == '.') return false;            // gap breaks the line
            length++;
            if (cell == color) {
                // closing endpoint: valid only if there were opponent cells between (len>=3)
                return length >= 3;
            }
            // cell == opp: keep extending through opponent run
            r += dr; c += dc;
        }
        return false; // ran off the board without closing
    }

    public static void main(String[] args) {
        CheckIfMoveIsLegal s = new CheckIfMoveIsLegal();

        // Place 'W' at (4,3); Bs to the right closed by a W -> good horizontal line.
        char[][] b1 = {
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','B','B','B','W'}, // (4,3)=., (4,4..6)=B, (4,7)=W
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'}
        };
        System.out.println(s.checkMove(b1, 4, 3, 'W')); // true

        // No opponent run to sandwich -> illegal.
        char[][] b2 = {
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','W','.','.','.','.'}, // placing W next to nothing
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'},
            {'.','.','.','.','.','.','.','.'}
        };
        System.out.println(s.checkMove(b2, 4, 4, 'W')); // false
    }
}

/* COMPLEXITY: Time O(1) (fixed 8x8 board, 8 directions of length <=8), Space O(1).
   TIPS/GOTCHAS: The immediate neighbor in a direction MUST be the opponent's color; an empty
   cell anywhere in the run kills that direction. Good line length must be >= 3. */
