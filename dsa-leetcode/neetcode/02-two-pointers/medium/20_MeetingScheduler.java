/*
Problem 20: Meeting Scheduler  [Two Pointers | Medium]
LeetCode: 1229 - https://leetcode.com/problems/meeting-scheduler/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the availability time slots arrays slots1 and slots2 of two people and a meeting duration
duration, return the EARLIEST time slot that works for both of them and is of duration duration.
If there is no common time slot that satisfies the requirements, return an EMPTY array.

The format of a time slot is an array of two elements [start, end] representing an INCLUSIVE
time range from start to end. It is guaranteed that no two availability slots of the same person
intersect with each other (for any two slots of one person, either start1 > end2 or start2 > end1).

Key constraints:
  - 1 <= slots1.length, slots2.length <= 10^4
  - slots1[i].length == slots2[i].length == 2
  - slots1[i][0] < slots1[i][1] and slots2[i][0] < slots2[i][1]
  - 0 <= slots1[i][j], slots2[i][j] <= 10^9
  - 1 <= duration <= 10^6

Example:
  Input:  slots1 = [[10,50],[60,120],[140,210]], slots2 = [[0,15],[60,70]], duration = 8
  Output: [60,68]
  (Second example: same slots, duration = 12 -> Output: [] because no common window is long enough.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to compare EVERY slot of person 1 against EVERY slot of person 2, compute their
overlap [max(start), min(end)], and among all overlaps long enough for the meeting pick the one
with the earliest start. That double loop is O(m*n) comparisons, which is wasteful when both lists
are large. Sorting lets us scan both lists together far more efficiently.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: sort both slot lists by start time, then sweep with two pointers i and j. The overlap
of slots1[i] and slots2[j] is [max(starts), min(ends)]; if its length (min(ends) - max(starts)) is
at least duration, the earliest valid meeting starts at max(starts), so I return that immediately.
Otherwise I advance the pointer whose slot ENDS earlier (its slot can't help any later slot of the
other person), since the later-ending slot still has a chance to overlap the next one. O(m log m +
n log n) for sorting, O(m + n) for the sweep.
*/

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

class MeetingScheduler {

    public List<Integer> minAvailableDuration(int[][] slots1, int[][] slots2, int duration) {
        // sort both lists by start time so we can sweep with two pointers
        Arrays.sort(slots1, (a, b) -> Integer.compare(a[0], b[0]));
        Arrays.sort(slots2, (a, b) -> Integer.compare(a[0], b[0]));

        int i = 0, j = 0;
        while (i < slots1.length && j < slots2.length) {
            int start = Math.max(slots1[i][0], slots2[j][0]); // overlap begins at the later start
            int end = Math.min(slots1[i][1], slots2[j][1]);   // overlap ends at the earlier end

            // if the common window is long enough, this is the earliest valid meeting
            if (end - start >= duration) {
                return Arrays.asList(start, start + duration);
            }

            // advance the pointer whose slot ends first - it can't help later slots
            if (slots1[i][1] < slots2[j][1]) i++;
            else j++;
        }
        return Collections.emptyList();             // no common slot long enough
    }

    public static void main(String[] args) {
        MeetingScheduler sol = new MeetingScheduler();

        System.out.println(sol.minAvailableDuration(
                new int[][]{{10, 50}, {60, 120}, {140, 210}},
                new int[][]{{0, 15}, {60, 70}}, 8));   // [60, 68]

        System.out.println(sol.minAvailableDuration(
                new int[][]{{10, 50}, {60, 120}, {140, 210}},
                new int[][]{{0, 15}, {60, 70}}, 12));  // []
    }
}

/* COMPLEXITY: Time O(m log m + n log n) (sorting dominates), Space O(1) extra beyond the output.
   TIPS/GOTCHAS: Always advance the pointer with the SMALLER end time. Overlap length is
   min(ends) - max(starts); compare it directly to duration (the slot ends are exclusive-enough
   that no +1 is needed for the meeting window). Return [] (empty list) when nothing fits. */
