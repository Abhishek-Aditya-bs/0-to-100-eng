/*
Problem 13: My Calendar I  [Intervals | Medium]
LeetCode: 729 - https://leetcode.com/problems/my-calendar-i/

--- PROBLEM STATEMENT ---
Implement a MyCalendar class to store your events without causing a double booking. A double
booking is two events whose time ranges intersect (overlap with positive length). Each event is a
half-open interval [start, end), so end is exclusive. Implement:
  MyCalendar()                 - initialize the calendar.
  boolean book(int start, int end) - return true and add the event if it can be added without a
                                     double booking; otherwise return false and do not add it.

Constraints:
  0 <= start < end <= 10^9
  At most 1000 calls to book.

Example:
  book(10,20) -> true
  book(15,25) -> false   (overlaps [10,20))
  book(20,30) -> true    ([20,30) touches but does not overlap [10,20))

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep a plain list of booked [start,end) intervals. On each book(), scan every stored interval and
check overlap with the classic test start < other.end && other.start < end. If none overlap, append
the new interval and return true; else return false. With m bookings this is O(m) per call and
O(m^2) overall, O(m) space. Acceptable for 1000 calls but linear scans are avoidable.

--- OPTIMAL (how I'd explain it in an interview) ---
Store intervals in a balanced BST keyed by start, e.g. a TreeMap<start,end>. For a new [start,end),
use floorKey(start) to find the latest event starting at/before it and ceilingKey(start) for the
earliest starting after it. The booking conflicts only if the floor event ends after start, or the
ceiling event starts before end. If neither conflicts, put(start,end) and return true. Each call is
O(log m) instead of O(m), giving O(m log m) total.
*/

import java.util.TreeMap;

class MyCalendarI {

    // Maps each event's start -> end. Keyed by start so we can binary-search neighbors.
    private final TreeMap<Integer, Integer> calendar = new TreeMap<>();

    public MyCalendarI() {
        // nothing to initialize beyond the empty map
    }

    public boolean book(int start, int end) {
        // Latest event that starts at or before `start`.
        Integer prevStart = calendar.floorKey(start);
        // It conflicts if it ends strictly after `start` (overlap with positive length).
        if (prevStart != null && calendar.get(prevStart) > start) return false;

        // Earliest event that starts at or after `start`.
        Integer nextStart = calendar.ceilingKey(start);
        // It conflicts if it begins before our new event ends.
        if (nextStart != null && nextStart < end) return false;

        // No conflict on either side -> record the booking.
        calendar.put(start, end);
        return true;
    }

    public static void main(String[] args) {
        MyCalendarI cal = new MyCalendarI();
        System.out.println(cal.book(10, 20)); // true
        System.out.println(cal.book(15, 25)); // false (overlaps [10,20))
        System.out.println(cal.book(20, 30)); // true  (touches at 20, no overlap)
    }
}

/* COMPLEXITY: Time O(log m) per book (O(m log m) total), Space O(m).
   TIPS/GOTCHAS: Intervals are half-open [start,end); touching endpoints (prev.end == start) is NOT
   a conflict, so use strict > and <. floorKey/ceilingKey only need the two nearest neighbors. */
