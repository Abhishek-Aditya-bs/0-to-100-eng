/*
Problem 18: Zigzag Conversion  [Math & Geometry | Medium]
LeetCode: 6 - https://leetcode.com/problems/zigzag-conversion/

--- PROBLEM STATEMENT ---
The string s is written in a zigzag pattern on a given number of rows, then read row
by row. For example "PAYPALISHIRING" with numRows = 3 is laid out as:
  P   A   H   N
  A P L S I I G
  Y   I   R
and read line by line gives "PAHNAPLSIIGYIR".
Implement convert(String s, int numRows) that returns the line-by-line reading.
Constraints: 1 <= s.length <= 1000; s contains letters, ',' and '.'; 1 <= numRows <= 1000.
Example: Input s = "PAYPALISHIRING", numRows = 3  ->  Output "PAHNAPLSIIGYIR"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A straightforward approach builds an actual 2D grid (numRows x numCols), walks the
characters in the zigzag path placing each into its cell, then reads the grid row by
row skipping empty cells. This works but wastes memory on a possibly large sparse grid
(O(numRows * numCols)) and requires computing column counts; the empty-cell bookkeeping
is fiddly.

--- OPTIMAL (how I'd explain it in an interview) ---
Skip the grid entirely. Keep one StringBuilder per row and simulate walking down then
up the rows. Track the current row and a direction (+1 going down, -1 going up); flip
the direction whenever you hit the top row (0) or the bottom row (numRows-1). Append
each character to its current row's builder. Finally concatenate all row builders in
order. Handle numRows == 1 as a special case (no zigzag, just return s). This is O(n)
time and O(n) space for output only.
*/

class ZigzagConversion {
    public String convert(String s, int numRows) {
        // With a single row there is no zigzag; the string is unchanged.
        if (numRows == 1) {
            return s;
        }
        StringBuilder[] rows = new StringBuilder[numRows];
        for (int i = 0; i < numRows; i++) {
            rows[i] = new StringBuilder();
        }

        int row = 0;        // current row index
        int dir = -1;       // will flip to +1 immediately at the top

        for (char c : s.toCharArray()) {
            rows[row].append(c);                 // place char into its row
            if (row == 0 || row == numRows - 1) {
                dir = -dir;                       // bounce at top or bottom
            }
            row += dir;                           // step to the next row
        }

        // Concatenate rows top-to-bottom for the final reading.
        StringBuilder result = new StringBuilder();
        for (StringBuilder r : rows) {
            result.append(r);
        }
        return result.toString();
    }

    public static void main(String[] args) {
        ZigzagConversion s = new ZigzagConversion();
        System.out.println(s.convert("PAYPALISHIRING", 3)); // expect PAHNAPLSIIGYIR
        System.out.println(s.convert("PAYPALISHIRING", 4)); // expect PINALSIGYAHRPI
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Special-case numRows == 1; flip direction exactly at row 0 and row numRows-1. */
