/*
Problem 23: Widest Vertical Area Between Two Points Containing No Points  [Math & Geometry | Easy]
LeetCode: 1637 - https://leetcode.com/problems/widest-vertical-area-between-two-points-containing-no-points/

--- PROBLEM STATEMENT ---
Given n points on a 2D plane where points[i] = [xi, yi], return the widest vertical area between
two points such that no points are inside the area.
  - A vertical area is an area of FIXED width that extends infinitely along the y-axis (infinite height).
  - The widest vertical area is the one with the maximum width.
  - Points on the EDGE of a vertical area are NOT considered inside it.
In effect: the answer is the maximum gap between x-coordinates of points; y-coordinates are irrelevant.

Constraints:
  - n == points.length, 2 <= n <= 10^5
  - points[i].length == 2
  - 0 <= xi, yi <= 10^9

Example:
  Input:  points = [[8,7],[9,9],[7,4],[9,7]]
  Output: 1
  Explanation: sorted x's are 7,8,9,9; the largest gap between consecutive x's is 1 (8->9 or 7->8).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to consider every pair of points (i, j) as the two boundaries of a vertical
strip, then for each pair check whether any other point's x lies strictly between them; if none
does, that strip is valid and we track its width |xi - xj|. Verifying each of the O(n^2) pairs
requires another O(n) scan, giving O(n^3) time (or O(n^2) with a sorted-x membership check). This
is far too slow for n up to 10^5 and does more work than needed.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that y-coordinates don't matter at all — only the spread along x matters. A
valid empty strip can only sit between two x-values that are ADJACENT once the x's are sorted,
because any non-adjacent pair would enclose a point. So I extract all x-coordinates, sort them,
and take the maximum difference between consecutive sorted values. That single max gap is the
widest empty vertical area. Sorting dominates at O(n log n) time with O(1) extra space (in place).
*/

import java.util.Arrays;

class WidestVerticalAreaBetweenTwoPointsContainingNoPoints {

    public int maxWidthOfVerticalArea(int[][] points) {
        int n = points.length;

        // Only x-coordinates matter; collect them into a 1D array.
        int[] xs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = points[i][0];
        }

        // Sort x's so the widest empty strip lies between adjacent values.
        Arrays.sort(xs);

        // Scan consecutive pairs and track the largest gap.
        int maxGap = 0;
        for (int i = 1; i < n; i++) {
            maxGap = Math.max(maxGap, xs[i] - xs[i - 1]);
        }
        return maxGap;
    }

    public static void main(String[] args) {
        WidestVerticalAreaBetweenTwoPointsContainingNoPoints sol =
                new WidestVerticalAreaBetweenTwoPointsContainingNoPoints();

        int[][] p1 = {{8, 7}, {9, 9}, {7, 4}, {9, 7}};
        System.out.println(sol.maxWidthOfVerticalArea(p1)); // Expected: 1

        int[][] p2 = {{3, 1}, {9, 0}, {1, 0}, {1, 4}, {5, 3}, {8, 8}};
        System.out.println(sol.maxWidthOfVerticalArea(p2)); // Expected: 3 (sorted x: 1,1,3,5,8,9 -> max gap 5->8 = 3)
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(n) for the x-array (O(1) if sorting in place).
   TIPS/GOTCHAS: Ignore y entirely; the answer is just the max gap between adjacent sorted x-values. */
