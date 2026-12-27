/*
Problem 11: Surrounded Regions  [Graphs | Medium]
LeetCode: 130 - https://leetcode.com/problems/surrounded-regions/

--- PROBLEM STATEMENT ---
Given an m x n matrix `board` containing 'X' and 'O', capture all regions that are
4-directionally surrounded by 'X'. A region is captured by flipping all 'O's into 'X's
in that surrounded region. An 'O' is NOT captured if it (or any 'O' connected to it)
touches the border of the board.
Constraints: 1 <= m, n <= 200; board[i][j] is 'X' or 'O'.

Example:
Input:  [["X","X","X","X"],
         ["X","O","O","X"],
         ["X","X","O","X"],
         ["X","O","X","X"]]
Output: [["X","X","X","X"],
         ["X","X","X","X"],
         ["X","X","X","X"],
         ["X","O","X","X"]]
(The bottom-left 'O' is on the border, so it survives. The inner region is captured.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every 'O' cell, run a flood fill to find its whole connected region, and during the
flood check whether any cell in that region touches the border. If none does, flip the
whole region to 'X'. The trouble is overlapping work: regions get revisited repeatedly
unless I carefully cache results, making it awkward. Roughly O(m*n) per region with
bookkeeping, but it's error-prone to decide "surrounded" while exploring.

--- OPTIMAL (how I'd explain it in an interview) ---
Invert the logic: instead of finding surrounded regions, find the SAFE ones. Any 'O'
connected to the border can never be captured. So I do a DFS/BFS starting from every 'O'
on the four edges, marking all reachable 'O's with a temporary sentinel like '#'. After
that single sweep, every remaining 'O' must be surrounded, so I flip it to 'X', and I
restore every '#' back to 'O'. One pass over the border seeds plus the fills is O(m*n).
*/

class SurroundedRegions {

    // Capture surrounded regions in place.
    public void solve(char[][] board) {
        if (board == null || board.length == 0) return;
        int m = board.length, n = board[0].length;

        // Step 1: from every border 'O', mark all connected 'O's as safe ('#').
        for (int i = 0; i < m; i++) {
            dfs(board, i, 0);       // left column
            dfs(board, i, n - 1);   // right column
        }
        for (int j = 0; j < n; j++) {
            dfs(board, 0, j);       // top row
            dfs(board, m - 1, j);   // bottom row
        }

        // Step 2: anything still 'O' is surrounded -> capture it; '#' -> restore to 'O'.
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (board[i][j] == 'O') board[i][j] = 'X';
                else if (board[i][j] == '#') board[i][j] = 'O';
            }
        }
    }

    // Flood fill safe region starting at (r,c).
    private void dfs(char[][] board, int r, int c) {
        if (r < 0 || c < 0 || r >= board.length || c >= board[0].length) return;
        if (board[r][c] != 'O') return; // only spread through unvisited 'O'
        board[r][c] = '#';              // mark safe
        dfs(board, r + 1, c);
        dfs(board, r - 1, c);
        dfs(board, r, c + 1);
        dfs(board, r, c - 1);
    }

    public static void main(String[] args) {
        SurroundedRegions s = new SurroundedRegions();
        char[][] board = {
            {'X','X','X','X'},
            {'X','O','O','X'},
            {'X','X','O','X'},
            {'X','O','X','X'}
        };
        s.solve(board);
        for (char[] row : board) System.out.println(new String(row));
        // Expected:
        // XXXX
        // XXXX
        // XXXX
        // XOXX
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) worst-case recursion stack.
   TIPS/GOTCHAS: Solve the complement (border-connected = safe); use a temp sentinel so
   you don't confuse already-processed safe cells with to-be-captured ones. */
