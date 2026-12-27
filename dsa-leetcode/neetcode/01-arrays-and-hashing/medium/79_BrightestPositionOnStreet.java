/*
Problem 79: Brightest Position on Street  [Arrays & Hashing | Medium]
LeetCode: 2021 - https://leetcode.com/problems/brightest-position-on-street/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A straight street is a number line. lights is a 2D array where lights[i] = [position, range] means a
lamp at position lights up the inclusive interval [position - range, position + range]. The brightness
of a point p is the number of lamps illuminating p. Return the brightest position; if several positions
tie for maximum brightness, return the SMALLEST such position.

Constraints:
  1 <= lights.length <= 10^5,  -10^8 <= position <= 10^8,  0 <= range <= 10^8.

Example:
  Input:  lights = [[-3,2],[1,2],[3,3]]
  Output: -1
  Explanation: Lamps cover [-5,-1], [-1,3], [0,6]. Position -1 has brightness 2 and is the smallest
  among all positions reaching the max brightness of 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive method increments a counter for every integer position inside each lamp's interval, then
scans all positions for the maximum. Because positions span up to 4*10^8 and ranges can be huge, the
total number of incremented points is enormous — this is infeasible in both time and memory.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sweep line with difference events. Each lamp contributes +1 at its left endpoint (position-range)
and -1 just AFTER its right endpoint (position+range+1). Put these deltas into a TreeMap keyed by
coordinate so events are processed in ascending order. Sweep left to right maintaining a running
brightness sum; the coordinate where the running sum first hits its maximum is the answer. The TreeMap
keeps coordinates sorted so "smallest position" falls out naturally. O(n log n).
*/

import java.util.*;

class BrightestPositionOnStreet {

    static int brightestPosition(int[][] lights) {
        // coordinate -> net change in brightness starting at that coordinate
        TreeMap<Integer, Integer> diff = new TreeMap<>();
        for (int[] l : lights) {
            int left = l[0] - l[1];
            int rightExclusive = l[0] + l[1] + 1; // brightness drops AFTER the right endpoint
            diff.merge(left, 1, Integer::sum);     // lamp turns on
            diff.merge(rightExclusive, -1, Integer::sum); // lamp turns off
        }

        int running = 0, best = 0, ans = 0;
        boolean first = true;
        for (Map.Entry<Integer, Integer> e : diff.entrySet()) { // ascending coordinates
            running += e.getValue();         // apply all deltas at this coordinate
            if (first || running > best) {    // strictly greater -> first/smallest coord wins ties
                best = running;
                ans = e.getKey();
                first = false;
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        System.out.println(brightestPosition(new int[][]{{-3, 2}, {1, 2}, {3, 3}})); // -1
        System.out.println(brightestPosition(new int[][]{{1, 0}, {0, 1}}));          // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).  TIPS/GOTCHAS: Use range+1 for the closing event (interval
   is inclusive) and update the answer only on STRICTLY greater brightness so the smallest tie wins. */
