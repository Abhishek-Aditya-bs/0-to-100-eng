/*
Problem 08: Divide Intervals Into Minimum Number of Groups  [Intervals | Medium]
LeetCode: 2406 - https://leetcode.com/problems/divide-intervals-into-minimum-number-of-groups/

--- PROBLEM STATEMENT ---
You are given a 2D array `intervals` where intervals[i] = [left_i, right_i]
represents the INCLUSIVE interval [left_i, right_i]. You must divide the
intervals into one or more groups such that each interval belongs to exactly one
group, and no two intervals that intersect belong to the same group. Two
intervals intersect if they share at least one common number. Return the minimum
number of groups needed.

Constraints:
- 1 <= intervals.length <= 10^5
- intervals[i].length == 2
- 1 <= left_i <= right_i <= 10^6

Example:
  Input:  intervals = [[5,10],[6,8],[1,5],[2,3],[1,10]]
  Output: 3   (max number of intervals overlapping at a single point is 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This is exactly the interval-graph coloring / "minimum rooms" problem: the answer
is the maximum number of intervals overlapping at any single point. A brute
approach would, for every interval, count how many others intersect it, or sweep
each integer coordinate counting coverage. Per-coordinate sweeping over the
value range up to 10^6 is feasible but coarse; pairwise counting is O(n^2).

--- OPTIMAL (how I'd explain it in an interview) ---
Identical to Meeting Rooms II but intervals are INCLUSIVE, so an interval ending
at x conflicts with one starting at x. Use a min-heap of end times: sort by
start; for each interval, if the smallest end is strictly LESS than the current
start (heap.top < left, i.e. it has fully ended before this begins) pop it to
reuse that group, then push this interval's end. The heap size = max concurrent
overlap = minimum groups. O(n log n).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class DivideIntervalsIntoMinimumNumberOfGroups {

    public int minGroups(int[][] intervals) {
        // Sort by start time.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));

        PriorityQueue<Integer> ends = new PriorityQueue<>(); // smallest end on top
        for (int[] in : intervals) {
            // Inclusive intervals: a group is reusable only if its end < this start.
            if (!ends.isEmpty() && ends.peek() < in[0]) {
                ends.poll();
            }
            ends.offer(in[1]); // this interval occupies a group until its end
        }
        return ends.size(); // peak concurrency = minimum groups
    }

    public static void main(String[] args) {
        DivideIntervalsIntoMinimumNumberOfGroups s =
                new DivideIntervalsIntoMinimumNumberOfGroups();
        System.out.println(s.minGroups(
                new int[][]{{5, 10}, {6, 8}, {1, 5}, {2, 3}, {1, 10}})); // 3
        System.out.println(s.minGroups(
                new int[][]{{1, 3}, {5, 6}, {8, 10}, {11, 13}}));        // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n) for the heap.
   TIPS/GOTCHAS: Intervals are INCLUSIVE -> reuse condition is end < start (strict),
   unlike Meeting Rooms II where end <= start works. Answer = peak overlap count. */
