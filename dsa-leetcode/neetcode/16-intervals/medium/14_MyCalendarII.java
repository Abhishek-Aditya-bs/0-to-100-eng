/*
Problem 14: My Calendar II  [Intervals | Medium]
LeetCode: 731 - https://leetcode.com/problems/my-calendar-ii/

--- PROBLEM STATEMENT ---
Implement a MyCalendarTwo class to store events without causing a TRIPLE booking. A double booking
(two overlapping events) is allowed; a triple booking (three events all overlapping over some common
time) is not. Each event is a half-open interval [start, end). Implement:
  MyCalendarTwo()
  boolean book(int start, int end) - return true and add the event if adding it would not create a
                                     triple booking; otherwise return false and do not add it.

Constraints:
  0 <= start < end <= 10^9
  At most 1000 calls to book.

Example:
  book(10,20) -> true
  book(50,60) -> true
  book(10,40) -> true   (double-books [10,20) with first event - allowed)
  book(5,15)  -> false  (would triple-book [10,15))
  book(5,10)  -> true   ([5,10) touches but doesn't overlap)
  book(25,55) -> true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep one list of all booked intervals and a second list of "overlap" intervals (regions already
double-booked). On book(), first check the new interval against every overlap interval: if it
intersects any of them, a triple booking would occur, so reject. Otherwise, compute its intersection
with every booked interval and append those intersections to the overlaps list, then append the new
interval to the bookings list and accept. Each call scans both lists, so O(m) per call, O(m^2) total,
O(m) space.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sweep-line / difference map (TreeMap<time, delta>) of +1 at each event start and -1 at each
end. Tentatively apply the new event's +1/-1, then walk the map in time order accumulating the
running count of active events; if the count ever reaches 3 we'd have a triple booking, so undo the
tentative changes and return false. Otherwise keep them and return true. Each book scans the map,
O(m) per call worst case but with simple bookkeeping and small constants; the two-list approach above
is the canonical O(m) interview answer. Both run comfortably within the 1000-call limit.
*/

import java.util.ArrayList;
import java.util.List;

class MyCalendarII {

    // All confirmed events.
    private final List<int[]> bookings = new ArrayList<>();
    // Regions that are currently double-booked (overlap of two events).
    private final List<int[]> overlaps = new ArrayList<>();

    public MyCalendarII() { }

    public boolean book(int start, int end) {
        // If the new event hits any already-double-booked region, that's a triple booking.
        for (int[] ov : overlaps) {
            if (start < ov[1] && ov[0] < end) return false; // overlap test for half-open intervals
        }

        // Safe to add. Record any new double-booked regions it creates with existing events.
        for (int[] b : bookings) {
            int lo = Math.max(start, b[0]);
            int hi = Math.min(end, b[1]);
            if (lo < hi) overlaps.add(new int[]{lo, hi}); // intersection has positive length
        }

        bookings.add(new int[]{start, end});
        return true;
    }

    public static void main(String[] args) {
        MyCalendarII cal = new MyCalendarII();
        System.out.println(cal.book(10, 20)); // true
        System.out.println(cal.book(50, 60)); // true
        System.out.println(cal.book(10, 40)); // true
        System.out.println(cal.book(5, 15));  // false (triple-books [10,15))
        System.out.println(cal.book(5, 10));  // true
        System.out.println(cal.book(25, 55)); // true
    }
}

/* COMPLEXITY: Time O(m) per book (O(m^2) total), Space O(m).
   TIPS/GOTCHAS: Half-open overlap test is start < other.end && other.start < end. Check the overlaps
   list FIRST (reject triple) before mutating overlaps/bookings, so a rejected booking leaves no trace. */
