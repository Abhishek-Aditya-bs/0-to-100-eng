/*
Problem 25: Pascals Triangle  [Arrays & Hashing | Easy]
LeetCode: 118 - https://leetcode.com/problems/pascals-triangle/

--- PROBLEM STATEMENT ---
Given an integer numRows, return the first numRows of Pascal's triangle. In Pascal's
triangle, each number is the sum of the two numbers directly above it; the edges are
always 1.

Constraints:
  - 1 <= numRows <= 30

Example:
  Input:  numRows = 5
  Output: [[1],[1,1],[1,2,1],[1,3,3,1],[1,4,6,4,1]]
  Explanation: Row r has r+1 entries; interior entry j equals prevRow[j-1] + prevRow[j].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A "from scratch" approach computes each entry directly with the binomial coefficient
C(r, j) = r! / (j! * (r-j)!) using factorials. This works but recomputing factorials per
cell is wasteful and risks overflow for larger r before you even divide. It's roughly
O(numRows^2) cells with extra factorial work per cell, so it's both slower and more
error-prone than building the triangle incrementally.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is the recurrence: every row starts and ends with 1, and each interior
value is the sum of the two values directly above it in the previous row. So I build row
by row, reusing the previously built row: for row r I set the ends to 1 and fill position
j with prevRow[j-1] + prevRow[j]. This generates exactly the needed cells once each,
giving O(numRows^2) time and O(numRows^2) space for the output (no overflow worries).
*/

import java.util.ArrayList;
import java.util.List;

class PascalsTriangle {

    public List<List<Integer>> generate(int numRows) {
        List<List<Integer>> triangle = new ArrayList<>(); // all rows of the triangle

        for (int r = 0; r < numRows; r++) {
            List<Integer> row = new ArrayList<>(); // row r has r+1 entries

            for (int j = 0; j <= r; j++) {
                if (j == 0 || j == r) {
                    row.add(1); // the two edges of every row are always 1
                } else {
                    // Interior value = sum of the two entries directly above it.
                    List<Integer> prev = triangle.get(r - 1);
                    row.add(prev.get(j - 1) + prev.get(j));
                }
            }

            triangle.add(row);
        }

        return triangle;
    }

    public static void main(String[] args) {
        PascalsTriangle s = new PascalsTriangle();
        System.out.println(s.generate(5)); // [[1],[1,1],[1,2,1],[1,3,3,1],[1,4,6,4,1]]
        System.out.println(s.generate(1)); // [[1]]
    }
}

/* COMPLEXITY: Time O(numRows^2), Space O(numRows^2) for the output.  TIPS/GOTCHAS: Build
   each row from the previous one to dodge factorial overflow; remember to set BOTH edges
   to 1 (j == 0 and j == r). */
