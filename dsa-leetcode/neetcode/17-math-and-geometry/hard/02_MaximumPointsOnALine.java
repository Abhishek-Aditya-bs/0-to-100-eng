/*
Problem 02: Maximum Points on a Line  [Math & Geometry | Hard]
LeetCode: 149 - https://leetcode.com/problems/max-points-on-a-line/

--- PROBLEM STATEMENT ---
Given an array points where points[i] = [xi, yi] represents a point on the X-Y plane,
return the maximum number of points that lie on the same straight line.

Constraints:
  1 <= points.length <= 300
  points[i].length == 2
  -10^4 <= xi, yi <= 10^4
  All points are distinct.

Example:
  Input:  points = [[1,1],[2,2],[3,3]]
  Output: 3
  Explanation: All three points lie on the line y = x.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Pick every triple of points and test collinearity using the cross-product (area = 0)
test, tracking the largest set of mutually collinear points. Enumerating triples and
verifying lines is O(n^3) time and O(1) space; with n up to 300 that's ~27 million
checks which technically passes, but it's clumsy and easy to get the counting wrong.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix each point i as an anchor and look at the slope from i to every other point j.
All points sharing the same slope (relative to i) are collinear with i, so I count
slopes with a hash map and the biggest bucket + 1 (the anchor) gives the best line
through i. To avoid floating-point error I represent each slope as a reduced fraction
(dy/g, dx/g) using gcd, normalizing the sign so dx >= 0 and handling vertical/zero
cases consistently. Taking the max over all anchors gives the answer in O(n^2).
*/

import java.util.HashMap;
import java.util.Map;

class MaximumPointsOnALine {

    public int maxPoints(int[][] points) {
        int n = points.length;
        if (n <= 2) return n; // any 1 or 2 distinct points are trivially collinear

        int best = 1;
        for (int i = 0; i < n; i++) {
            // Map a normalized slope key -> count of points sharing that slope with point i.
            Map<String, Integer> slopeCount = new HashMap<>();
            for (int j = i + 1; j < n; j++) {
                int dx = points[j][0] - points[i][0];
                int dy = points[j][1] - points[i][1];

                int g = gcd(Math.abs(dx), Math.abs(dy)); // reduce the fraction dy/dx
                if (g != 0) { dx /= g; dy /= g; }

                // Normalize sign so the direction is canonical: keep dx >= 0,
                // and if dx == 0 (vertical) keep dy >= 0.
                if (dx < 0 || (dx == 0 && dy < 0)) { dx = -dx; dy = -dy; }

                String key = dx + "/" + dy;             // unique key per slope direction
                slopeCount.merge(key, 1, Integer::sum); // count this neighbour
            }
            // The fullest slope bucket plus the anchor point itself is the line size.
            for (int count : slopeCount.values()) {
                best = Math.max(best, count + 1);
            }
        }
        return best;
    }

    private int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    public static void main(String[] args) {
        MaximumPointsOnALine s = new MaximumPointsOnALine();
        System.out.println(s.maxPoints(new int[][]{{1, 1}, {2, 2}, {3, 3}})); // 3
        System.out.println(s.maxPoints(new int[][]{{1, 1}, {3, 2}, {5, 3}, {4, 1}, {2, 3}, {1, 4}})); // 4
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: Never compare slopes as doubles (precision bugs); reduce dy/dx by gcd and
   normalize the sign. Handle vertical lines (dx == 0) and the n <= 2 edge case. */
