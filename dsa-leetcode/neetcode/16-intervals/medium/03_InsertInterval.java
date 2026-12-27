/*
Problem 03: Insert Interval  [Intervals | Medium]
LeetCode: 57 - https://leetcode.com/problems/insert-interval/

--- PROBLEM STATEMENT ---
You are given an array of non-overlapping intervals `intervals` sorted by start,
and a `newInterval`. Insert newInterval into intervals such that the result is
still sorted by start and has no overlapping intervals (merging if necessary).
Return the resulting array of intervals.

Constraints:
- 0 <= intervals.length <= 10^4
- intervals[i] = [start_i, end_i], 0 <= start_i <= end_i <= 10^5
- intervals are sorted by start_i and non-overlapping.
- newInterval = [start, end], 0 <= start <= end <= 10^5

Example:
  Input:  intervals = [[1,3],[6,9]], newInterval = [2,5]
  Output: [[1,5],[6,9]]   (newInterval overlaps [1,3] -> merged to [1,5])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Append newInterval to the list, sort everything by start in O(n log n), then run
a standard merge-intervals sweep. This is simple and reuses a known routine, but
it wastes the fact that the input is already sorted. Time O(n log n), space O(n).

--- OPTIMAL (how I'd explain it in an interview) ---
Because the input is already sorted and disjoint, do one linear scan in three
phases: (1) copy all intervals ending before newInterval starts (no overlap on
the left); (2) merge every interval that overlaps newInterval by expanding
newInterval's start/end to cover them; push the merged interval once; (3) copy
the remaining intervals that start after newInterval ends. This is a single
O(n) pass with O(1) extra logic and no sorting.
*/

import java.util.ArrayList;
import java.util.List;

class InsertInterval {

    public int[][] insert(int[][] intervals, int[] newInterval) {
        List<int[]> result = new ArrayList<>();
        int i = 0, n = intervals.length;
        int ns = newInterval[0], ne = newInterval[1];

        // Phase 1: intervals entirely before newInterval (end < ns).
        while (i < n && intervals[i][1] < ns) {
            result.add(intervals[i++]);
        }

        // Phase 2: overlapping intervals (start <= ne). Expand the new interval.
        while (i < n && intervals[i][0] <= ne) {
            ns = Math.min(ns, intervals[i][0]);
            ne = Math.max(ne, intervals[i][1]);
            i++;
        }
        result.add(new int[]{ns, ne}); // push the (possibly) merged interval once

        // Phase 3: intervals entirely after newInterval.
        while (i < n) {
            result.add(intervals[i++]);
        }

        return result.toArray(new int[result.size()][]);
    }

    public static void main(String[] args) {
        InsertInterval s = new InsertInterval();
        print(s.insert(new int[][]{{1, 3}, {6, 9}}, new int[]{2, 5}));      // [1,5][6,9]
        print(s.insert(new int[][]{{1, 2}, {3, 5}, {6, 7}, {8, 10}, {12, 16}},
                new int[]{4, 8}));                                            // [1,2][3,10][12,16]
    }

    private static void print(int[][] r) {
        StringBuilder sb = new StringBuilder("[");
        for (int[] x : r) sb.append("[").append(x[0]).append(",").append(x[1]).append("]");
        System.out.println(sb.append("]"));
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for output.
   TIPS/GOTCHAS: Overlap test is intervals[i][0] <= ne (inclusive). Handle empty
   input and the case where newInterval goes at the very start or very end. */
