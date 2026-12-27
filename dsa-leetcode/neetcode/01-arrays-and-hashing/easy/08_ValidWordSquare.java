/*
Problem 08: Valid Word Square  [Arrays & Hashing | Easy]
LeetCode: 422 - https://leetcode.com/problems/valid-word-square/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a sequence of words (a List<String>), determine whether it forms a valid word
square. A sequence forms a valid word square if the k-th row and k-th column read the
exact same string, for all 0 <= k < max(numRows, numColumns). Rows may have different
lengths, so an out-of-range column character is treated as "missing".

Constraints:
  - 1 <= words.length <= 500
  - 1 <= words[i].length <= 500
  - Each word contains only lowercase English letters a-z.

Example:
  Input:  words = ["abcd", "bnrt", "crmy", "dtye"]
  Output: true
  Explanation: row0="abcd"=col0, row1="bnrt"=col1, row2="crmy"=col2, row3="dtye"=col3.
  Counter-example: ["ball","area","read","lady"] -> false (row2="read" but col2="lead").

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The literal approach is to build the transpose of the grid: for each column index,
walk down every row collecting characters into a new string, then compare each
constructed column string with the corresponding row word. This is intuitive but
allocates O(n*m) extra space for the transposed strings and is fiddly when rows have
unequal lengths, since you must handle the ragged edges while building columns.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that a word square is symmetric across its main diagonal, so the
character at (row r, col c) must equal the character at (row c, col r). I compare cells
directly without transposing: for every row r and column c within that row, I first
verify row c exists and is long enough to have a character at position r, then check
words[r][c] == words[c][r]. Any failure (missing cell or mismatch) means it is not a
square. This is O(total characters) time and O(1) extra space.
*/

import java.util.Arrays;
import java.util.List;

class ValidWordSquare {

    public boolean validWordSquare(List<String> words) {
        int rows = words.size();                          // number of rows in the grid
        for (int r = 0; r < rows; r++) {                  // examine every row
            String word = words.get(r);
            for (int c = 0; c < word.length(); c++) {     // and every column position within it
                // The mirrored cell is row c, column r. Row c must exist...
                if (c >= rows) return false;
                String mirrorRow = words.get(c);
                // ...and must be long enough to hold a character at position r.
                if (r >= mirrorRow.length()) return false;
                // Symmetry check: (r,c) must equal (c,r) for a valid word square.
                if (word.charAt(c) != mirrorRow.charAt(r)) return false;
            }
        }
        return true;                                      // all cells were symmetric
    }

    public static void main(String[] args) {
        ValidWordSquare sol = new ValidWordSquare();
        System.out.println(sol.validWordSquare(Arrays.asList("abcd", "bnrt", "crmy", "dtye"))); // true
        System.out.println(sol.validWordSquare(Arrays.asList("ball", "area", "read", "lady"))); // false
    }
}

/* COMPLEXITY: Time O(total chars), Space O(1).  TIPS/GOTCHAS: Rows are ragged, so before comparing (c,r) you must bounds-check both that row c exists and that it is long enough at index r; otherwise it's invalid. */
