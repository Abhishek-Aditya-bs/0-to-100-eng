/*
Problem 09: Remove Covered Intervals  [Intervals | Medium]
LeetCode: 1288 - https://leetcode.com/problems/remove-covered-intervals/

--- PROBLEM STATEMENT ---
Given an array `intervals` where intervals[i] = [l_i, r_i], remove all intervals
that are COVERED by another interval in the list. The interval [a,b) is covered
by [c,d) if and only if c <= a and b <= d. Return the number of remaining
intervals after removing all covered intervals.

Constraints:
- 1 <= intervals.length <= 1000
- intervals[i].length == 2
- 0 <= l_i < r_i <= 10^5
- All intervals are distinct.

Example:
  Input:  intervals = [[1,4],[3,6],[2,8]]
  Output: 2   ([3,6] is covered by [2,8]; [1,4] and [2,8] remain)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each interval, check every other interval to see whether it covers the first
(c <= a and b <= d). Mark covered ones and count the survivors. This double loop
is O(n^2). Correct and simple but doesn't exploit ordering.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort by start ascending; on ties (equal starts) sort by end DESCENDING so the
widest interval comes first and "covers" the narrower duplicates. Sweep keeping
`prevEnd` = the largest end seen among kept intervals. For each interval: if its
end <= prevEnd it is fully covered (same/earlier start guaranteed by sort), so
skip it; otherwise it extends beyond, so count it and update prevEnd. One
O(n log n) pass.
*/

import java.util.Arrays;

class RemoveCoveredIntervals {

    public int removeCoveredIntervals(int[][] intervals) {
        // Sort by start asc; for equal starts, longer interval (bigger end) first.
        Arrays.sort(intervals, (a, b) ->
                a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(b[1], a[1]));

        int count = 0;
        int prevEnd = 0; // largest end among intervals we have kept

        for (int[] in : intervals) {
            if (in[1] > prevEnd) {
                // Not covered: its right edge extends past everything kept so far.
                count++;
                prevEnd = in[1];
            }
            // else: end <= prevEnd AND start >= previous start => covered, skip.
        }
        return count;
    }

    public static void main(String[] args) {
        RemoveCoveredIntervals s = new RemoveCoveredIntervals();
        System.out.println(s.removeCoveredIntervals(new int[][]{{1, 4}, {3, 6}, {2, 8}})); // 2
        System.out.println(s.removeCoveredIntervals(new int[][]{{1, 4}, {2, 3}}));         // 1
    }
}

/* COMPLEXITY: Time O(n log n) (sort), Space O(log n) for sort.
   TIPS/GOTCHAS: The tie-break (equal start -> larger end first) is essential so
   shorter same-start intervals are seen as covered. Track only the MAX end kept. */
