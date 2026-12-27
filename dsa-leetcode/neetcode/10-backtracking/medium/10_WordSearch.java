/*
Problem 10: Word Search  [Backtracking | Medium]
LeetCode: 79 - https://leetcode.com/problems/word-search/

--- PROBLEM STATEMENT ---
Given an m x n grid of characters `board` and a string `word`, return true if
`word` exists in the grid. The word can be constructed from letters of
sequentially ADJACENT cells, where adjacent cells are horizontally or vertically
neighboring. The SAME cell may NOT be used more than once.

Constraints:
- m == board.length, n == board[i].length
- 1 <= m, n <= 6
- 1 <= word.length <= 15
- board and word consist of only lowercase and uppercase English letters.

Example:
  Input:  board = [["A","B","C","E"],
                   ["S","F","C","S"],
                   ["A","D","E","E"]],  word = "ABCCED"
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every cell as a possible starting point and, from each, explore all
length-|word| paths of adjacent cells, recording visited paths, and compare each
full path's letters against the word. Generating every path of that length and
only then comparing is wasteful — most diverge from the word on the first or
second character. Time is roughly O(m*n*4^L) where L=word length, with no early
cutoff in the naive comparison.

--- OPTIMAL (how I'd explain it in an interview) ---
DFS backtracking that prunes as soon as a character mismatches. From each cell
whose letter equals word[0], recurse into the four neighbors matching the next
character. Mark the current cell as visited (e.g., temporarily overwrite it with a
sentinel char) so it isn't reused within this path, then restore it on backtrack.
We succeed the instant the index reaches word.length. Early mismatch pruning keeps
the effective branching far below the 4^L worst case.
*/

class WordSearch {
    public boolean exist(char[][] board, String word) {
        int rows = board.length, cols = board[0].length;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                // Start DFS from every cell that matches the first character
                if (dfs(board, word, 0, r, c)) return true;
            }
        }
        return false;
    }

    private boolean dfs(char[][] board, String word, int idx, int r, int c) {
        if (idx == word.length()) return true;       // matched the whole word
        // Out of bounds or character mismatch -> dead end
        if (r < 0 || c < 0 || r >= board.length || c >= board[0].length
                || board[r][c] != word.charAt(idx)) {
            return false;
        }

        char tmp = board[r][c];
        board[r][c] = '#';                            // mark visited (sentinel)

        // Explore the four orthogonal neighbors for the next character
        boolean found = dfs(board, word, idx + 1, r + 1, c)
                || dfs(board, word, idx + 1, r - 1, c)
                || dfs(board, word, idx + 1, r, c + 1)
                || dfs(board, word, idx + 1, r, c - 1);

        board[r][c] = tmp;                            // restore on backtrack
        return found;
    }

    public static void main(String[] args) {
        WordSearch s = new WordSearch();
        char[][] board = {
                {'A', 'B', 'C', 'E'},
                {'S', 'F', 'C', 'S'},
                {'A', 'D', 'E', 'E'}
        };
        System.out.println(s.exist(board, "ABCCED")); // true
        System.out.println(s.exist(board, "SEE"));     // true
        System.out.println(s.exist(board, "ABCB"));    // false (cell reuse not allowed)
    }
}

/* COMPLEXITY: Time O(m*n*4^L) worst case (L=word length), Space O(L) recursion.
   TIPS/GOTCHAS: Temporarily overwriting the cell with a sentinel ('#') avoids a
   separate visited[][] array; MUST restore it on the way back out. Early
   mismatch return is what makes this fast in practice. */
