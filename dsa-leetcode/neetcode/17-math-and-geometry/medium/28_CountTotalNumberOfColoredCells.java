/*
Problem 28: Count Total Number of Colored Cells  [Math & Geometry | Medium]
LeetCode: 2579 - https://leetcode.com/problems/count-total-number-of-colored-cells/

--- PROBLEM STATEMENT ---
There is an infinite 2D grid of uncolored cells. At minute 1, you color one
arbitrary cell blue. Every subsequent minute, you color blue every uncolored cell
that touches (shares an edge with) a blue cell. Given n, return the number of
colored cells at the end of minute n.

Constraints: 1 <= n <= 1e5.

Example:
  Input: n = 2
  Output: 5   (1 center cell, then its 4 edge-neighbors -> 5 cells, a plus shape)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could literally simulate the grid: use a set of colored coordinates and each
minute add all edge-neighbors of currently colored cells. After n minutes the
colored region is a diamond of "radius" n, containing O(n^2) cells, so simulation
costs O(n^2) time and O(n^2) space. Correct but unnecessary given the closed form.

--- OPTIMAL (how I'd explain it in an interview) ---
The colored region forms a diamond (a square rotated 45 degrees). At minute k the
diamond has rows of sizes 1,3,5,...,(2k-1),...,5,3,1. The total count follows the
centered-square-number formula: count(n) = 2*n*(n-1) + 1, equivalently
n^2 + (n-1)^2. Just evaluate the formula in O(1). Use long to avoid overflow since
n can be 1e5 (2*n*(n-1) approaches 2e10, exceeding int range).
*/

class CountTotalNumberOfColoredCells {

    public long coloredCells(int n) {
        // Diamond of radius n is a centered square number: 2*n*(n-1) + 1 = n^2 + (n-1)^2.
        long nn = n;
        return 2L * nn * (nn - 1) + 1; // long math to avoid int overflow at n=1e5
    }

    public static void main(String[] args) {
        CountTotalNumberOfColoredCells sol = new CountTotalNumberOfColoredCells();
        System.out.println(sol.coloredCells(1));      // 1
        System.out.println(sol.coloredCells(2));      // 5
        System.out.println(sol.coloredCells(3));      // 13
        System.out.println(sol.coloredCells(100000)); // 19999800001
    }
}

/* COMPLEXITY: Time O(1), Space O(1).
   TIPS/GOTCHAS: Use long — 2*n*(n-1) overflows int near n=1e5. Pattern 1,5,13,25 = centered square numbers. */
