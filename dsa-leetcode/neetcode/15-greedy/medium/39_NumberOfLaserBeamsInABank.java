/*
Problem 39: Number of Laser Beams in a Bank  [Greedy | Medium]
LeetCode: 2125 - https://leetcode.com/problems/number-of-laser-beams-in-a-bank/

--- PROBLEM STATEMENT ---
Anti-theft security devices are activated inside a bank. You are given a 0-indexed binary string
array bank representing the floor plan, which is an m x n 2D matrix. bank[i] is a binary string
describing the i-th row; '1' means a security device at that cell, '0' means empty.
A laser beam exists between two devices if and only if: both are on two DIFFERENT rows r1 < r2,
AND for all rows between r1 and r2 (exclusive) there are no security devices. The number of beams
between two valid rows equals (devices in row r1) * (devices in row r2). Return the total number
of laser beams in the bank.

Constraints:
- m == bank.length, n == bank[i].length, 1 <= m, n <= 500
- bank[i][j] is '0' or '1'.

Example:
Input: bank = ["011001","000000","010100","001000"]
Output: 8
Explanation: Row 0 has 3 devices, row 2 has 2, row 3 has 1. (Row 1 is empty and ignored.)
Beams = 3*2 (rows 0&2) + 2*1 (rows 2&3) = 6 + 2 = 8.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every pair of rows, check whether all rows strictly between them are empty, and if so multiply
their device counts and add to the total. Checking emptiness between each pair is O(m) and there
are O(m^2) pairs, giving O(m^3) (or O(m^2 * n) with recounting). That is wasteful since empty rows
simply connect their nearest non-empty neighbors.

--- OPTIMAL (how I'd explain it in an interview) ---
Empty rows are transparent: beams only ever connect each non-empty row to the NEXT non-empty row.
So scan rows top to bottom, count '1's per row, skip rows with zero devices, and keep the device
count of the previous non-empty row. Whenever we find a non-empty row, add prev * current to the
answer and update prev to current. One pass over all cells: O(m * n) time, O(1) extra space.
*/

class NumberOfLaserBeamsInABank {

    public int numberOfBeams(String[] bank) {
        int total = 0;
        int prevCount = 0; // device count of the most recent non-empty row

        for (String row : bank) {
            int count = 0;
            for (int j = 0; j < row.length(); j++) {
                if (row.charAt(j) == '1') count++;
            }
            if (count > 0) {
                // Connect this row to the previous non-empty row.
                total += prevCount * count;
                prevCount = count; // this becomes the new "previous"
            }
            // Empty rows are skipped: prevCount unchanged, transparent to beams.
        }
        return total;
    }

    public static void main(String[] args) {
        NumberOfLaserBeamsInABank sol = new NumberOfLaserBeamsInABank();
        System.out.println(sol.numberOfBeams(new String[]{"011001", "000000", "010100", "001000"})); // 8
        System.out.println(sol.numberOfBeams(new String[]{"000", "111", "000"})); // 0
    }
}

/* COMPLEXITY: Time O(m * n), Space O(1).
   TIPS/GOTCHAS: Empty rows don't break beams; they're skipped and prevCount carries through.
   Only adjacent NON-EMPTY rows form beams (count1 * count2). */
