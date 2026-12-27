/*
Problem 01: Maximum Number of Ones  [Math & Geometry | Hard]
LeetCode: 1183 - https://leetcode.com/problems/maximum-number-of-ones/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Consider a matrix M of dimensions width x height where every cell is 0 or 1, and
any square sub-matrix of size sideLength x sideLength contains at most maxOnes ones.
Return the maximum possible number of ones that the matrix M can have.

Constraints:
  1 <= width, height <= 100
  1 <= sideLength <= width, height
  0 <= maxOnes <= sideLength * sideLength

Example:
  Input:  width = 3, height = 3, sideLength = 2, maxOnes = 1
  Output: 4
  Explanation: No 2x2 square may hold more than one 1. Best layout:
      [1, 0, 1]
      [0, 0, 0]
      [1, 0, 1]   -> 4 ones.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively we'd try to place ones cell by cell while checking that every sideLength x
sideLength window stays within the maxOnes budget. That's an exponential search over
2^(width*height) possible fillings (or a heavy constraint solver), which is utterly
infeasible even for a 100x100 grid. There's no simple polynomial brute force that is
also obviously correct, so the real work is finding the structural insight below.

--- OPTIMAL (how I'd explain it in an interview) ---
The whole grid is just a tiling of one sideLength x sideLength "stamp": cell (r, c)
in the grid maps to stamp cell (r % sideLength, c % sideLength), and EVERY square
window contains exactly one copy of each stamp position. So within a stamp we may
turn on at most maxOnes positions, and turning on stamp position p sets every grid
cell that maps to p. Count how many grid cells map to each of the sideLength^2 stamp
positions, sort those counts descending, and sum the largest maxOnes of them. The
count for stamp position (i, j) is ceil((height - i)/sideLength) * ceil((width - j)/sideLength).
*/

import java.util.Arrays;
import java.util.Collections;

class MaximumNumberOfOnes {

    public int maximumNumberOfOnes(int width, int height, int sideLength, int maxOnes) {
        // For each stamp position (i, j) within one sideLength x sideLength tile,
        // count how many grid cells map onto it. A grid cell (r, c) maps to
        // (r % sideLength, c % sideLength); the count of rows mapping to row i is
        // the number of rows r in [0, height) with r % sideLength == i.
        Integer[] counts = new Integer[sideLength * sideLength];
        int idx = 0;
        for (int i = 0; i < sideLength; i++) {
            // Number of rows in [0, height) congruent to i (mod sideLength).
            int rows = (height - i + sideLength - 1) / sideLength; // ceil((height - i)/sideLength)
            for (int j = 0; j < sideLength; j++) {
                // Number of columns in [0, width) congruent to j (mod sideLength).
                int cols = (width - j + sideLength - 1) / sideLength;
                counts[idx++] = rows * cols; // total grid cells controlled by stamp (i, j)
            }
        }

        // Greedily pick the maxOnes stamp positions that control the most grid cells.
        Arrays.sort(counts, Collections.reverseOrder());

        int total = 0;
        for (int k = 0; k < maxOnes; k++) {
            total += counts[k]; // sum the largest maxOnes counts
        }
        return total;
    }

    public static void main(String[] args) {
        MaximumNumberOfOnes s = new MaximumNumberOfOnes();
        // Expected 4: best 3x3 layout under 2x2 -> 1 constraint.
        System.out.println(s.maximumNumberOfOnes(3, 3, 2, 1)); // 4
        // Expected 6: under 2x2 -> 2 constraint.
        System.out.println(s.maximumNumberOfOnes(3, 3, 2, 2)); // 6
    }
}

/* COMPLEXITY: Time O(width*height + sideLength^2 * log(sideLength^2)), Space O(sideLength^2).
   TIPS/GOTCHAS: Key trick is the grid is a tiling of one stamp and each window holds exactly
   one copy of every stamp cell, so it reduces to "pick maxOnes most-frequent stamp positions". */
