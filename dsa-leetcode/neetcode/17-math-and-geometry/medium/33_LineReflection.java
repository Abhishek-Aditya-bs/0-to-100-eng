/*
Problem 33: Line Reflection  [Math & Geometry | Medium]
LeetCode: 356 - https://leetcode.com/problems/line-reflection/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given n points on a 2D plane, determine whether there exists a line parallel to the
y-axis that reflects the given points symmetrically. In other words, decide if there is
a vertical line such that after reflecting all points across it, the resulting set of
points is identical to the original set. There can be repeated points.

Constraints:
  - n == points.length, 1 <= n <= 10^4
  - -10^8 <= points[i][0], points[i][1] <= 10^8

Example:
  Input:  points = [[1,1],[-1,1]]
  Output: true
  Explanation: The vertical line x = 0 reflects (1,1) to (-1,1) and vice versa.

  Input:  points = [[1,1],[-1,-1]]
  Output: false
  Explanation: No vertical line maps this set onto itself.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would test many candidate vertical lines and, for each, reflect every
point and verify the reflected set equals the original. Even restricting candidate lines
to those determined by pairs of points, checking each candidate against all n points is
about O(n^2) time (or worse with O(n^2) candidate lines). For n up to 10^4 the quadratic
membership checking is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
If a vertical line of symmetry x = m exists, it must lie exactly midway between the
smallest and largest x-coordinates, so 2m = minX + maxX. Reflection sends (x, y) to
(2m - x, y); using the doubled value sum = minX + maxX avoids fractions. Store every
point in a hash set keyed by its (x, y) coordinates. Then for each point verify its mirror
(sum - x, y) is also present in the set. If all points have their mirror, the line works;
otherwise it cannot. This is O(n) time and O(n) space, and repeated points are handled
naturally because we only check membership, not multiplicity.
*/

import java.util.HashSet;
import java.util.Set;

class LineReflection {

    public boolean isReflected(int[][] points) {
        long minX = Long.MAX_VALUE, maxX = Long.MIN_VALUE;
        Set<String> seen = new HashSet<>();

        // Record all distinct points and track x-range.
        for (int[] p : points) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            seen.add(p[0] + "#" + p[1]); // encode coordinates as a key
        }

        // The axis of symmetry (if any) is x = (minX + maxX) / 2.
        // Work with the doubled value to stay in integers.
        long sum = minX + maxX;

        // Every point must have its mirror (sum - x, y) present.
        for (int[] p : points) {
            long mirrorX = sum - p[0];
            if (!seen.contains(mirrorX + "#" + p[1])) {
                return false;
            }
        }
        return true;
    }

    public static void main(String[] args) {
        LineReflection sol = new LineReflection();
        System.out.println(sol.isReflected(new int[][]{{1, 1}, {-1, 1}}));  // true (x = 0)
        System.out.println(sol.isReflected(new int[][]{{1, 1}, {-1, -1}})); // false
        System.out.println(sol.isReflected(new int[][]{{0, 0}}));           // true (single point)
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: The line is the midpoint of min/max x; use the doubled sum (minX+maxX) to
   avoid fractional coordinates. Use a set so duplicate points don't break the check, and
   widen to long since coordinate sums can exceed int range. */
