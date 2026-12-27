/*
Problem 15: Count Days Without Meetings  [Intervals | Medium]
LeetCode: 3169 - https://leetcode.com/problems/count-days-without-meetings/

--- PROBLEM STATEMENT ---
You are given a positive integer days representing the total number of days an employee is available
for work (starting from day 1). You are also given a 2D array meetings of size n where
meetings[i] = [start_i, end_i] (inclusive on both ends) denotes scheduled meetings. Return the count
of days when the employee is available for work but has no meeting scheduled. Meetings may overlap.

Constraints:
  1 <= days <= 10^9
  1 <= meetings.length <= 10^5
  meetings[i].length == 2
  1 <= start_i <= end_i <= days

Example:
  Input:  days = 10, meetings = [[5,7],[1,3],[9,10]]
  Output: 2
  Days 4 and 8 have no meeting; all other days (1-3, 5-7, 9-10) are covered.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Allocate a boolean array of size `days`, mark every day covered by any meeting, then count the unset
days. This is O(days + total meeting length) time and O(days) space. Since days can be up to 10^9,
this array is far too large to allocate, so the brute force is impractical at scale even though the
idea is straightforward.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the meetings by start day, then sweep left to right merging overlaps while tracking the furthest
covered day. Maintain a pointer `cur` = last day already accounted for. For each meeting, if its start
is beyond `cur+1` there is a free gap of (start - cur - 1) days to add to the answer; then advance
`cur` to max(cur, end). After processing all meetings, add any remaining free days from `cur+1`
through `days`. Time O(n log n), Space O(1) extra. We never materialize individual days.
*/

import java.util.Arrays;

class CountDaysWithoutMeetings {

    public int countDays(int days, int[][] meetings) {
        // Sort meetings by start day so we can sweep and merge in one pass.
        Arrays.sort(meetings, (a, b) -> Integer.compare(a[0], b[0]));

        int free = 0;
        int cur = 0; // furthest day fully accounted for so far (0 means nothing covered yet)

        for (int[] m : meetings) {
            int start = m[0], end = m[1];

            // If this meeting starts after the next uncovered day, count the gap before it.
            if (start > cur + 1) {
                free += start - cur - 1;
            }

            // Extend coverage to the furthest end seen (handles overlapping / nested meetings).
            cur = Math.max(cur, end);
        }

        // Any days after the last covered day up to `days` are also free.
        if (cur < days) {
            free += days - cur;
        }

        return free;
    }

    public static void main(String[] args) {
        CountDaysWithoutMeetings sol = new CountDaysWithoutMeetings();

        // Expected: 2 (days 4 and 8 are free)
        System.out.println(sol.countDays(10, new int[][]{{5, 7}, {1, 3}, {9, 10}}));

        // Expected: 1 (day 1 free; meetings cover days 2-5)
        System.out.println(sol.countDays(5, new int[][]{{2, 4}, {4, 5}}));

        // Expected: 0 (single meeting covers the whole range)
        System.out.println(sol.countDays(6, new int[][]{{1, 6}}));
    }
}

/* COMPLEXITY: Time O(n log n), Space O(1) extra (ignoring sort).
   TIPS/GOTCHAS: Days are 1-indexed and inclusive on both ends. Track the max end (not just the
   previous end) to absorb nested/overlapping meetings. Don't allocate a per-day array: days <= 1e9. */
