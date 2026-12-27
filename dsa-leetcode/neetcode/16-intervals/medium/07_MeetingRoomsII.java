/*
Problem 07: Meeting Rooms II  [Intervals | Medium]
LeetCode: 253 - https://leetcode.com/problems/meeting-rooms-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array of meeting time intervals `intervals` where
intervals[i] = [start_i, end_i], return the minimum number of conference rooms
required so that no two meetings assigned to the same room overlap in time.
A meeting that ends exactly when another starts (end == start) does NOT conflict.

Constraints:
- 1 <= intervals.length <= 10^4
- 0 <= start_i < end_i <= 10^6

Example:
  Input:  intervals = [[0,30],[5,10],[15,20]]
  Output: 2   ([0,30] overlaps both others; [5,10] and [15,20] can share a room)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The answer equals the maximum number of meetings active at any instant. A brute
approach picks every distinct time point (or sweeps each unit of time) and counts
how many intervals cover it, taking the max. With coordinate compression that is
O(n^2) comparisons of point-vs-interval. Correct but quadratic.

--- OPTIMAL (how I'd explain it in an interview) ---
Two classic O(n log n) options. (A) Min-heap of end times: sort meetings by
start; for each meeting, if the earliest-ending room (heap top) is free
(top <= start) reuse it (pop), then push this meeting's end; heap size at the end
is the max rooms. (B) Chronological sweep: sort start times and end times
separately; walk a pointer through each, incrementing room count on a start and
decrementing when a start passes an end; track the peak. Both give the maximum
concurrent overlap.
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class MeetingRoomsII {

    // Min-heap approach: heap holds end times of meetings currently using a room.
    public int minMeetingRooms(int[][] intervals) {
        if (intervals.length == 0) return 0;

        // Process meetings in start order.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));

        PriorityQueue<Integer> endTimes = new PriorityQueue<>(); // earliest end on top
        for (int[] m : intervals) {
            // If the soonest-freeing room is done (end <= start), reuse it.
            if (!endTimes.isEmpty() && endTimes.peek() <= m[0]) {
                endTimes.poll();
            }
            endTimes.offer(m[1]); // occupy a room until this meeting ends
        }
        // Rooms that never freed up = peak concurrency.
        return endTimes.size();
    }

    public static void main(String[] args) {
        MeetingRoomsII s = new MeetingRoomsII();
        System.out.println(s.minMeetingRooms(new int[][]{{0, 30}, {5, 10}, {15, 20}})); // 2
        System.out.println(s.minMeetingRooms(new int[][]{{7, 10}, {2, 4}}));            // 1
    }
}

/* COMPLEXITY: Time O(n log n) (sort + heap ops), Space O(n) for the heap.
   TIPS/GOTCHAS: end == start is NOT a conflict, so reuse a room with peek() <= start.
   The heap size at the end is the answer (don't subtract anything). */
