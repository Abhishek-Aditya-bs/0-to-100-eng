/*
Problem 05: Non Overlapping Intervals  [Intervals | Medium]
LeetCode: 435 - https://leetcode.com/problems/non-overlapping-intervals/

--- PROBLEM STATEMENT ---
Given an array of intervals where intervals[i] = [start_i, end_i], return the
minimum number of intervals you need to remove to make the rest of the intervals
non-overlapping. Intervals that only touch at a point (e.g. [1,2] and [2,3]) are
considered non-overlapping.

Constraints:
- 1 <= intervals.length <= 10^5
- intervals[i].length == 2
- -5*10^4 <= start_i < end_i <= 5*10^4

Example:
  Input:  intervals = [[1,2],[2,3],[3,4],[1,3]]
  Output: 1   (remove [1,3] and the remaining are non-overlapping)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This is the complement of "maximum number of non-overlapping intervals." A naive
approach tries all subsets / uses DP: sort by start, and for each interval
compute the longest chain of compatible intervals, taking O(n^2) DP. Answer is
n minus that longest chain. Correct but O(n^2), too slow at n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy activity-selection. Sort intervals by END time. Walk through keeping
`prevEnd` of the last interval we KEPT. If the current interval's start >=
prevEnd, it doesn't overlap, so keep it and update prevEnd. Otherwise it
overlaps the previously kept interval, so we must remove one; always remove the
one with the larger end (i.e., skip the current, since sorting by end means the
kept one already has the smallest end) and increment the removal count. Sorting
by end maximizes how many we keep, minimizing removals. O(n log n).
*/

import java.util.Arrays;

class NonOverlappingIntervals {

    public int eraseOverlapIntervals(int[][] intervals) {
        // Sort by end time: greedily keep intervals that finish earliest.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[1], b[1]));

        int removals = 0;
        int prevEnd = Integer.MIN_VALUE; // end of the last interval we kept

        for (int[] in : intervals) {
            if (in[0] >= prevEnd) {
                // No overlap with the kept interval: keep this one.
                prevEnd = in[1];
            } else {
                // Overlaps: must remove this one (it ends no earlier than kept).
                removals++;
            }
        }
        return removals;
    }

    public static void main(String[] args) {
        NonOverlappingIntervals s = new NonOverlappingIntervals();
        System.out.println(s.eraseOverlapIntervals(
                new int[][]{{1, 2}, {2, 3}, {3, 4}, {1, 3}})); // 1
        System.out.println(s.eraseOverlapIntervals(
                new int[][]{{1, 2}, {1, 2}, {1, 2}}));         // 2
    }
}

/* COMPLEXITY: Time O(n log n) (sort), Space O(log n) for sort.
   TIPS/GOTCHAS: Sort by END (not start) for the clean greedy. Touching endpoints
   are NOT overlaps, so the keep condition is start >= prevEnd (>=, not >). */
