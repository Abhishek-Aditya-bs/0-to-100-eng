/*
Problem 01: Excel Sheet Column Title  [Math & Geometry | Easy]
LeetCode: 168 - https://leetcode.com/problems/excel-sheet-column-title/

--- PROBLEM STATEMENT ---
Given an integer columnNumber, return its corresponding column title as it appears
in an Excel sheet. The columns are labeled like a base-26 system but with a twist:
A -> 1, B -> 2, ..., Z -> 26, AA -> 27, AB -> 28, ...
Constraints: 1 <= columnNumber <= 2^31 - 1.

Example:
  Input:  columnNumber = 28
  Output: "AB"   (26 -> Z, 27 -> AA, 28 -> AB)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One might try to pre-generate all column titles up to columnNumber by counting from 1
and incrementing the title string like an odometer. That is O(n) in the number of
columns and wastes both time and memory because we only need a single answer. It also
gets clumsy handling the carry when a letter rolls over from Z back to A. Far better is
to compute the digits directly.

--- OPTIMAL (how I'd explain it in an interview) ---
This is essentially base-26 conversion, but it is "1-indexed" (bijective base-26): there
is no zero digit, so before each modulo step I subtract 1 to shift the range from 1..26
down to 0..25. Then digit = (columnNumber - 1) % 26 gives a letter 'A'..'Z', and I divide
columnNumber = (columnNumber - 1) / 26 to move to the next more-significant digit. I build
the string from least-significant digit to most, then reverse. This runs in O(log_26 n).
*/

class ExcelSheetColumnTitle {

    static String convertToTitle(int columnNumber) {
        StringBuilder sb = new StringBuilder();
        while (columnNumber > 0) {
            columnNumber--;                       // shift to 0-indexed (bijective base-26)
            int rem = columnNumber % 26;          // 0..25 -> maps to 'A'..'Z'
            sb.append((char) ('A' + rem));        // append current least-significant letter
            columnNumber /= 26;                   // move to next higher digit
        }
        return sb.reverse().toString();           // built backwards, so reverse
    }

    public static void main(String[] args) {
        System.out.println(convertToTitle(1));    // A
        System.out.println(convertToTitle(28));   // AB
        System.out.println(convertToTitle(701));  // ZY
    }
}

/* COMPLEXITY: Time O(log_26 n), Space O(log_26 n) for the output buffer.
   TIPS/GOTCHAS: The "columnNumber--" before % is the whole trick (no zero digit).
   Build digits least-significant first, then reverse. */
