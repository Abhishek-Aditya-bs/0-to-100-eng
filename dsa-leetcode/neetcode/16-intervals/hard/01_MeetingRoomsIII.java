/*
Problem 01: Meeting Rooms III  [Intervals | Hard]
LeetCode: 2402 - https://leetcode.com/problems/meeting-rooms-iii/

--- PROBLEM STATEMENT ---
You are given an integer n (rooms numbered 0..n-1) and a 2D array meetings where
meetings[i] = [start, end] is held during the half-closed interval [start, end).
All start values are unique. Allocation rules:
  1. Each meeting takes the unused room with the LOWEST number.
  2. If no room is free, the meeting is DELAYED until one frees up; the delayed
     meeting keeps the SAME duration (end - start).
  3. When a room frees, the delayed meeting with the EARLIEST original start gets it.
Return the room number that held the MOST meetings (ties -> lowest room number).

Constraints: 1 <= n <= 100, 1 <= meetings.length <= 1e5, 0 <= start < end <= 5e5,
all start unique.

Example:
  Input:  n = 2, meetings = [[0,10],[1,5],[2,7],[3,4]]
  Output: 0
  (room 0 holds {[0,10),[10,11)}, room 1 holds {[1,5),[5,10)} -> both 2, return 0)

--- BRUTE FORCE (approach only, NO code) ---
Sort meetings by start. Maintain an end-time per room. For each meeting, scan all n
rooms to find a free one (room.endTime <= meeting.start) with the lowest index; if
none, find the room that frees earliest and delay the meeting to start then for the
original duration. Increment that room's counter. Scanning n rooms per meeting gives
O(m * n) time which, with m up to 1e5 and n up to 100, is ~1e7 but the room-pick logic
is fiddly to keep correct. O(n) space.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort meetings by start. Keep two heaps: a min-heap of FREE room indices (lowest number
pops first), and a min-heap of BUSY rooms ordered by (freeTime, roomIndex). For each
meeting, first release every busy room whose freeTime <= meeting.start back to the free
heap. If a free room exists, assign it and push (end, room) to busy. Otherwise pop the
busy room that frees earliest, delay the meeting so its new end = thatFreeTime + duration,
and re-push. Count meetings per room and return the max (lowest index on tie).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class MeetingRoomsIII {

    public int mostBooked(int n, int[][] meetings) {
        // Sort meetings by start time so we process them in chronological order.
        Arrays.sort(meetings, (a, b) -> Integer.compare(a[0], b[0]));

        long[] count = new long[n];           // meetings held per room
        // free rooms: ordered by room index (lowest number first).
        PriorityQueue<Integer> free = new PriorityQueue<>();
        for (int i = 0; i < n; i++) free.add(i);
        // busy rooms: long[]{freeTime, roomIndex}, ordered by freeTime then index.
        PriorityQueue<long[]> busy = new PriorityQueue<>(
                (a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));

        for (int[] m : meetings) {
            long start = m[0], end = m[1];
            // Release all rooms that are free by the time this meeting wants to start.
            while (!busy.isEmpty() && busy.peek()[0] <= start) {
                free.add((int) busy.poll()[1]);
            }
            if (!free.isEmpty()) {
                // A room is available now -> take the lowest-numbered one.
                int room = free.poll();
                busy.add(new long[]{end, room});
                count[room]++;
            } else {
                // No room free: take the one that frees earliest, delay this meeting.
                long[] earliest = busy.poll();
                long freeTime = earliest[0];
                int room = (int) earliest[1];
                long duration = end - start;          // keep original duration
                busy.add(new long[]{freeTime + duration, room});
                count[room]++;
            }
        }

        // Pick room with most meetings; ties broken by lowest index.
        int best = 0;
        for (int i = 1; i < n; i++) {
            if (count[i] > count[best]) best = i;
        }
        return best;
    }

    public static void main(String[] args) {
        MeetingRoomsIII s = new MeetingRoomsIII();
        System.out.println(s.mostBooked(2, new int[][]{{0,10},{1,5},{2,7},{3,4}})); // 0
        System.out.println(s.mostBooked(3, new int[][]{{1,20},{2,10},{3,5},{4,9},{6,8}})); // 1
    }
}

/* COMPLEXITY: Time O(m log m + m log n), Space O(n).
   TIPS/GOTCHAS: Use long for times since delayed meetings can push end times far out;
   release ALL eligible busy rooms before checking the free heap, and order busy by
   (freeTime, roomIndex) so ties pick the lowest room. */
