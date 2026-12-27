/*
Problem 28: Valid Sudoku  [Arrays & Hashing | Medium]
LeetCode: 36 - https://leetcode.com/problems/valid-sudoku/

--- PROBLEM STATEMENT ---
Determine if a 9 x 9 Sudoku board is valid. Only the filled cells need to be
validated according to these rules: (1) each row must contain the digits 1-9
without repetition, (2) each column must contain the digits 1-9 without
repetition, (3) each of the nine 3 x 3 sub-boxes must contain the digits 1-9
without repetition. Empty cells are denoted by '.'. Note: a board may be valid
even if it is not solvable; only the already-placed numbers must obey the rules.

Constraints:
- board.length == 9 and board[i].length == 9
- board[i][j] is a digit '1'-'9' or '.'

Example:
  Input: board =
   [["5","3",".",".","7",".",".",".","."],
    ["6",".",".","1","9","5",".",".","."],
    [".","9","8",".",".",".",".","6","."],
    ["8",".",".",".","6",".",".",".","3"],
    ["4",".",".","8",".","3",".",".","1"],
    ["7",".",".",".","2",".",".",".","6"],
    [".","6",".",".",".",".","2","8","."],
    [".",".",".","4","1","9",".",".","5"],
    [".",".",".",".","8",".",".","7","9"]]
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Validate each constraint independently: for every row check for duplicates, for
every column check for duplicates, and for each of the nine 3x3 boxes check for
duplicates - three separate triple-nested scans. It works and is still bounded
(the board is fixed 9x9) but re-traverses the grid multiple times and repeats
duplicate-detection logic three ways.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single pass over all 81 cells, maintaining three groups of seen-sets: one
per row, one per column, and one per 3x3 box. The box index is computed as
(r/3)*3 + (c/3), mapping each cell to exactly one of the nine boxes. For each
filled cell, check whether the digit already exists in its row set, column set, or
box set; if so the board is invalid; otherwise record it in all three. This checks
all three rules together in O(81) time. Using boolean[9][9] arrays instead of hash
sets keeps it allocation-light.
*/

class ValidSudoku {
    public boolean isValidSudoku(char[][] board) {
        // seen[d-1] per row / column / box. Box index = (r/3)*3 + (c/3).
        boolean[][] rows = new boolean[9][9];
        boolean[][] cols = new boolean[9][9];
        boolean[][] boxes = new boolean[9][9];

        for (int r = 0; r < 9; r++) {
            for (int c = 0; c < 9; c++) {
                char ch = board[r][c];
                if (ch == '.') continue;          // empty cells are not validated
                int d = ch - '1';                 // map '1'..'9' -> 0..8
                int b = (r / 3) * 3 + (c / 3);     // which 3x3 box this cell belongs to
                // If this digit already appeared in its row, column, or box -> invalid.
                if (rows[r][d] || cols[c][d] || boxes[b][d]) return false;
                rows[r][d] = cols[c][d] = boxes[b][d] = true; // mark as seen everywhere
            }
        }
        return true;
    }

    public static void main(String[] args) {
        ValidSudoku sol = new ValidSudoku();
        char[][] valid = {
            {'5','3','.','.','7','.','.','.','.'},
            {'6','.','.','1','9','5','.','.','.'},
            {'.','9','8','.','.','.','.','6','.'},
            {'8','.','.','.','6','.','.','.','3'},
            {'4','.','.','8','.','3','.','.','1'},
            {'7','.','.','.','2','.','.','.','6'},
            {'.','6','.','.','.','.','2','8','.'},
            {'.','.','.','4','1','9','.','.','5'},
            {'.','.','.','.','8','.','.','7','9'}
        };
        System.out.println(sol.isValidSudoku(valid)); // true

        char[][] invalid = new char[9][9];
        for (char[] row : invalid) java.util.Arrays.fill(row, '.');
        invalid[0][0] = '8';
        invalid[3][0] = '8'; // same column duplicate
        System.out.println(sol.isValidSudoku(invalid)); // false
    }
}

/* COMPLEXITY: Time O(1) (fixed 81 cells, effectively O(n^2) for n=9), Space O(1) (fixed 9x9 tables).
   TIPS/GOTCHAS: Box index = (r/3)*3 + (c/3). Validate only filled cells; a valid board need not be solvable. */
