/*
Problem 02: Meeting Rooms  [Intervals | Easy]
LeetCode: 252 - https://leetcode.com/problems/meeting-rooms/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array of meeting time intervals where intervals[i] = [start_i, end_i],
determine whether a single person could attend ALL of the meetings. Return true if
no two meetings overlap, false otherwise. Touching at an endpoint is allowed: a
meeting that ends at t and another that starts at t do NOT conflict (intervals are
treated as half-open [start, end)).

Key constraints:
  0 <= intervals.length <= 10^4
  intervals[i].length == 2
  0 <= start_i < end_i <= 10^6

Worked example:
  Input:  intervals = [[0,30],[5,10],[15,20]]
  Output: false        ([0,30] overlaps with [5,10] and [15,20])

  Input:  intervals = [[7,10],[2,4]]
  Output: true         (no overlap)

--- BRUTE FORCE (approach only, NO code) ---
Compare every pair of meetings. Two intervals [s1,e1] and [s2,e2] overlap when
s1 < e2 AND s2 < e1. Run two nested loops over all pairs and return false the moment
any pair overlaps; if no pair overlaps, return true. This is O(n^2) time and O(1)
space — correct but wasteful because it re-checks far-apart meetings that can never
collide once we reason about ordering.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the meetings by start time. Once sorted, the only possible conflict for any
meeting is with the one immediately before it, so a single linear scan suffices:
if the current meeting's start is strictly less than the previous meeting's end,
they overlap and we return false. Otherwise the previous end advances and we move on.
If we finish the scan with no overlap, return true. Sorting dominates the cost at
O(n log n) time with O(1) (or O(log n) for the sort) extra space.
*/

import java.util.Arrays;

class MeetingRooms {

    public boolean canAttendMeetings(int[][] intervals) {
        // 0 or 1 meeting can never conflict.
        if (intervals == null || intervals.length <= 1) return true;

        // Sort by start time so any conflict is only with the immediate neighbor.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));

        // Walk adjacent pairs; a later start before the prior end means overlap.
        for (int i = 1; i < intervals.length; i++) {
            // Strict "<" — touching endpoints (prev end == next start) is fine.
            if (intervals[i][0] < intervals[i - 1][1]) {
                return false;
            }
        }
        return true;
    }

    public static void main(String[] args) {
        MeetingRooms sol = new MeetingRooms();

        // Example 1: [0,30] swallows the other two -> cannot attend all.
        System.out.println(sol.canAttendMeetings(
                new int[][]{{0, 30}, {5, 10}, {15, 20}}));   // Expected: false

        // Example 2: disjoint meetings -> can attend all.
        System.out.println(sol.canAttendMeetings(
                new int[][]{{7, 10}, {2, 4}}));               // Expected: true
    }
}

/* COMPLEXITY: Time O(n log n) for the sort + O(n) scan, Space O(1) extra (in-place sort).
   TIPS/GOTCHAS: Compare each start to the PREVIOUS end only after sorting; use strict
   "<" so back-to-back meetings (end == next start) are not falsely flagged as overlap. */
