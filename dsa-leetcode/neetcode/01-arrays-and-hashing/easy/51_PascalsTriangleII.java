/*
Problem 51: Pascal's Triangle II  [Arrays & Hashing | Easy]
LeetCode: 119 - https://leetcode.com/problems/pascals-triangle-ii/

--- PROBLEM STATEMENT ---
Given an integer rowIndex, return the rowIndex-th (0-indexed) row of Pascal's
triangle. In Pascal's triangle each number is the sum of the two numbers directly
above it; row 0 is [1], row 1 is [1,1], etc.
Follow-up: use only O(rowIndex) extra space.

Constraints:
- 0 <= rowIndex <= 33

Example:
  Input:  rowIndex = 3
  Output: [1, 3, 3, 1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build the whole triangle row by row from the top: start with [1], and to get the
next row sum adjacent pairs of the current row and pad with 1s on both ends, until
you reach rowIndex. Then return that last row. This is O(rowIndex^2) time but uses
O(rowIndex^2) space if you keep every row, which the follow-up wants to avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
I keep a single array of size rowIndex+1 and update it IN PLACE. For each new row I
iterate from RIGHT to LEFT, setting row[j] += row[j-1]; going right-to-left ensures
row[j-1] still holds the previous row's value when I read it (left-to-right would
clobber it). This computes each successive row using only one O(rowIndex) array.
Time stays O(rowIndex^2); space is O(rowIndex). (A closed-form binomial approach
also exists but in-place addition avoids overflow worries within constraints.)
*/

import java.util.ArrayList;
import java.util.List;

class PascalsTriangleII {

    static List<Integer> getRow(int rowIndex) {
        Integer[] row = new Integer[rowIndex + 1];
        java.util.Arrays.fill(row, 0);
        row[0] = 1; // every row starts with 1
        // Build rows 1..rowIndex on top of the same array.
        for (int i = 1; i <= rowIndex; i++) {
            // Right-to-left so row[j-1] is still the OLD (previous-row) value.
            for (int j = i; j > 0; j--) {
                row[j] = row[j] + row[j - 1]; // each cell = sum of two above
            }
        }
        return new ArrayList<>(java.util.Arrays.asList(row));
    }

    public static void main(String[] args) {
        System.out.println(getRow(3)); // [1, 3, 3, 1]
        System.out.println(getRow(0)); // [1]
    }
}

/* COMPLEXITY: Time O(rowIndex^2), Space O(rowIndex).
   TIPS/GOTCHAS: Update right-to-left in place; left-to-right would overwrite values still needed this row. */
