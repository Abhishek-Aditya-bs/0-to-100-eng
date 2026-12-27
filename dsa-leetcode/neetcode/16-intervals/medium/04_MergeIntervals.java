/*
Problem 04: Merge Intervals  [Intervals | Medium]
LeetCode: 56 - https://leetcode.com/problems/merge-intervals/

--- PROBLEM STATEMENT ---
Given an array of intervals where intervals[i] = [start_i, end_i], merge all
overlapping intervals and return an array of the non-overlapping intervals that
cover all the intervals in the input.

Constraints:
- 1 <= intervals.length <= 10^4
- intervals[i].length == 2
- 0 <= start_i <= end_i <= 10^4

Example:
  Input:  intervals = [[1,3],[2,6],[8,10],[15,18]]
  Output: [[1,6],[8,10],[15,18]]   ([1,3] and [2,6] overlap -> [1,6])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly compare every pair of intervals; if any two overlap, replace them
with their union and restart the scan. Keep going until a full pass makes no
merges. Each pass is O(n^2) and you may need O(n) passes, giving roughly O(n^3)
worst case. Correct but far too slow for large inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the intervals by start. Then sweep left to right keeping a "current" merged
interval. For each next interval, if its start <= current end they overlap, so
extend current end to max(current end, next end); otherwise current is finished,
push it and start a new current. Sorting guarantees any overlap is with the
immediately preceding merged block. Time is dominated by the sort: O(n log n).
*/

import java.util.Arrays;

class MergeIntervals {

    public int[][] merge(int[][] intervals) {
        // Sort by start so overlaps are always with the previous merged block.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));

        int[][] res = new int[intervals.length][2];
        int idx = 0;
        int[] cur = intervals[0];

        for (int i = 1; i < intervals.length; i++) {
            if (intervals[i][0] <= cur[1]) {
                // Overlap: extend the current interval's end.
                cur[1] = Math.max(cur[1], intervals[i][1]);
            } else {
                // No overlap: finalize cur and move to the next interval.
                res[idx++] = cur;
                cur = intervals[i];
            }
        }
        res[idx++] = cur; // push the last accumulated interval
        return Arrays.copyOf(res, idx);
    }

    public static void main(String[] args) {
        MergeIntervals s = new MergeIntervals();
        System.out.println(Arrays.deepToString(
                s.merge(new int[][]{{1, 3}, {2, 6}, {8, 10}, {15, 18}}))); // [[1,6],[8,10],[15,18]]
        System.out.println(Arrays.deepToString(
                s.merge(new int[][]{{1, 4}, {4, 5}})));                    // [[1,5]]
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(n) output / O(log n) sort.
   TIPS/GOTCHAS: Touching intervals like [1,4] and [4,5] DO merge (use <=).
   Always sort first; forgetting the final push of `cur` drops the last block. */
