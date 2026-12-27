/*
Problem 26: Leftmost Column With at Least a One  [Binary Search | Medium]
LeetCode: 1428 - https://leetcode.com/problems/leftmost-column-with-at-least-a-one/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A row-sorted binary matrix has elements that are all 0 or 1, and each row is sorted in
non-decreasing order (so every row looks like 0...0 1...1). This is an INTERACTIVE
problem: you cannot read the matrix directly. You may only use the BinaryMatrix interface:
  - BinaryMatrix.get(row, col) -> the 0/1 value at (row, col)
  - BinaryMatrix.dimensions()  -> [rows, cols]
Return the 0-indexed leftmost column that contains at least one 1, or -1 if none exists.
Solutions making more than 1000 calls to get() are judged Wrong Answer.

Constraints:
  1 <= rows, cols <= 100
  mat[i][j] is 0 or 1; each row mat[i] is sorted non-decreasingly.

Example:
  Input: mat = [[0,0,0,1],[0,0,1,1],[0,1,1,1]]
  Output: 1   (column 1 is the leftmost column containing a 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Scan every cell, or binary-search each row independently for its first 1 and take the
minimum column found. Binary search per row is O(rows * log cols) get() calls, which is
fine for the call budget, but the plain full scan would be O(rows * cols) calls and can
exceed the 1000-call limit on a 100x100 matrix. The per-row approach ignores information
carried between rows.

--- OPTIMAL (how I'd explain it in an interview) ---
Start at the TOP-RIGHT corner (row 0, last column) and move like a staircase. Because each
row is sorted, if the current cell is 1 we record this column as a candidate and move LEFT
(maybe an even earlier 1 exists). If it is 0, we move DOWN to the next row (no earlier 1 is
possible in this row at or left of here that we have not already beaten). Each step removes
either a row or a column, so we make at most rows + cols get() calls -- well under 1000.
The last column where we saw a 1 is the answer, or -1 if we never did.
*/

import java.util.Arrays;
import java.util.List;

class LeftmostColumnWithAtLeastAOne {

    // The judge supplies this interface; here we provide a concrete stub backed by an int[][]
    // so the file compiles and main() can run an example.
    interface BinaryMatrix {
        int get(int row, int col);
        List<Integer> dimensions();
    }

    int leftMostColumnWithOne(BinaryMatrix binaryMatrix) {
        List<Integer> dim = binaryMatrix.dimensions();
        int rows = dim.get(0), cols = dim.get(1);

        int row = 0, col = cols - 1; // begin at the top-right corner
        int leftmost = -1;           // best (smallest) column with a 1 seen so far

        // Staircase walk: each iteration drops a row or a column.
        while (row < rows && col >= 0) {
            if (binaryMatrix.get(row, col) == 1) {
                leftmost = col;  // a 1 here; an earlier 1 might exist to the left
                col--;           // move left to probe for it
            } else {
                row++;           // this cell is 0; nothing useful left of here -> go down a row
            }
        }
        return leftmost;
    }

    // ---- Concrete implementation of the interface for local testing ----
    static class ArrayBinaryMatrix implements BinaryMatrix {
        private final int[][] mat;
        ArrayBinaryMatrix(int[][] mat) { this.mat = mat; }
        public int get(int row, int col) { return mat[row][col]; }
        public List<Integer> dimensions() {
            return Arrays.asList(mat.length, mat.length == 0 ? 0 : mat[0].length);
        }
    }

    public static void main(String[] args) {
        LeftmostColumnWithAtLeastAOne s = new LeftmostColumnWithAtLeastAOne();
        System.out.println(s.leftMostColumnWithOne(
                new ArrayBinaryMatrix(new int[][]{{0, 0, 0, 1}, {0, 0, 1, 1}, {0, 1, 1, 1}}))); // 1
        System.out.println(s.leftMostColumnWithOne(
                new ArrayBinaryMatrix(new int[][]{{0, 0}, {0, 0}}))); // -1
    }
}

/* COMPLEXITY: Time O(rows + cols) get() calls, Space O(1).
   TIPS/GOTCHAS: The staircase from top-right beats per-row binary search on call count
   (rows+cols vs rows*log cols) and never exceeds the 1000-call cap; remember to return -1
   when no 1 is ever seen. */
