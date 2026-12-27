/*
Problem 22: Minimum Time Difference  [Math & Geometry | Medium]
LeetCode: 539 - https://leetcode.com/problems/minimum-time-difference/

--- PROBLEM STATEMENT ---
Given a list of 24-hour clock time points in "HH:MM" format, return the minimum
minutes difference between any two time-points in the list. Time wraps around
midnight (so 23:59 and 00:00 differ by 1 minute, not 1439).

Constraints: 2 <= timePoints.length <= 2*1e4; timePoints[i] is "HH:MM" (00:00..23:59).

Example:
  Input: timePoints = ["23:59","00:00"]
  Output: 1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Convert each time to minutes-since-midnight, then compare every pair, taking the
circular distance min(|a-b|, 1440-|a-b|) for each, and track the global minimum.
That is O(k^2) pairwise comparisons where k is the number of time points, which
is too slow for k up to 20000. Space is O(k) for the converted values.

--- OPTIMAL (how I'd explain it in an interview) ---
There are only 1440 distinct minute values in a day; by pigeonhole, if we have
more than 1440 time points two must be identical, so the answer is 0 (early exit).
Otherwise convert all to minutes and sort. The minimum difference can only occur
between adjacent times in sorted order. Scan adjacent pairs, and also wrap the
last-to-first across midnight (1440 - last + first). This is O(k log k) time.
*/

import java.util.Arrays;
import java.util.List;

class MinimumTimeDifference {

    public int findMinDifference(List<String> timePoints) {
        // Pigeonhole: only 1440 minutes in a day; >1440 points => a duplicate => answer 0.
        if (timePoints.size() > 1440) return 0;

        int[] mins = new int[timePoints.size()];
        for (int i = 0; i < timePoints.size(); i++) {
            String t = timePoints.get(i);
            int h = (t.charAt(0) - '0') * 10 + (t.charAt(1) - '0');
            int mm = (t.charAt(3) - '0') * 10 + (t.charAt(4) - '0');
            mins[i] = h * 60 + mm; // minutes since midnight
        }

        Arrays.sort(mins); // closest times become adjacent

        int best = Integer.MAX_VALUE;
        for (int i = 1; i < mins.length; i++) {
            best = Math.min(best, mins[i] - mins[i - 1]);
        }
        // Circular wrap: distance from the last time forward to the first (next day).
        int wrap = 1440 - mins[mins.length - 1] + mins[0];
        best = Math.min(best, wrap);
        return best;
    }

    public static void main(String[] args) {
        MinimumTimeDifference sol = new MinimumTimeDifference();
        System.out.println(sol.findMinDifference(Arrays.asList("23:59", "00:00")));        // 1
        System.out.println(sol.findMinDifference(Arrays.asList("00:00", "23:59", "00:00"))); // 0
    }
}

/* COMPLEXITY: Time O(k log k), Space O(k).
   TIPS/GOTCHAS: Don't forget the midnight wrap-around pair; the >1440 pigeonhole early-exit avoids overflow/cost. */
