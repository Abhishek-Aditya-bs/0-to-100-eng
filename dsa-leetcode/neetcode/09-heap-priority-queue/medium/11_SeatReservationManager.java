/*
Problem 11: Seat Reservation Manager  [Heap / Priority Queue | Medium]
LeetCode: 1845 - https://leetcode.com/problems/seat-reservation-manager/

--- PROBLEM STATEMENT ---
Design a system that manages the reservation state of n seats numbered 1..n.
Implement SeatManager:
  - SeatManager(int n): initializes the manager with n seats, all available.
  - int reserve(): fetches the smallest-numbered available seat, reserves it, returns its number.
  - void unreserve(int seatNumber): unreserves the given seat (makes it available again).
Constraints: 1 <= n <= 1e5; reserve()/unreserve() called at most ~1e5 times; for unreserve,
the seat is guaranteed to currently be reserved.

Example:
  Input:  SeatManager(5); reserve(); reserve(); unreserve(2); reserve(); reserve(); reserve(); reserve(); unreserve(5)
  Output: -, 1, 2, -, 2, 3, 4, 5, -
  Explanation: seats taken in increasing order; unreserve(2) returns 2 to the pool so the next reserve() yields 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep a boolean array of size n marking each seat available/reserved. For reserve(), scan from
seat 1 to find the first available seat, mark it, and return it. For unreserve(seatNumber),
just flip the boolean back to available. unreserve is O(1) but reserve is O(n) per call because
of the linear scan, giving O(n) worst case per reserve and poor overall throughput when many
reservations happen.

--- OPTIMAL (how I'd explain it in an interview) ---
The only thing reserve() needs is the smallest available seat number, which is exactly what a
min-heap gives in O(log n). The trick is we don't need to pre-load all n seats: I keep a counter
'next' for the next never-touched seat, plus a min-heap holding only seats that were unreserved
(i.e., returned to the pool). reserve() pops the heap if non-empty else takes 'next++'. unreserve()
pushes the freed seat. Both ops are O(log n) with O(k) extra space where k is the number of holes.
*/

import java.util.PriorityQueue;

class SeatReservationManager {
    private final PriorityQueue<Integer> freed; // seats returned to the pool, min-heap
    private int next;                            // smallest seat never reserved yet

    public SeatReservationManager(int n) {
        freed = new PriorityQueue<>(); // natural ordering -> min-heap
        next = 1;                      // seats are 1-indexed
    }

    public int reserve() {
        // Prefer a previously-freed (smaller) seat if any exists.
        if (!freed.isEmpty()) {
            return freed.poll();
        }
        // Otherwise hand out the next fresh seat and advance the counter.
        return next++;
    }

    public void unreserve(int seatNumber) {
        // Return the seat to the pool so a future reserve() can reuse it.
        freed.offer(seatNumber);
    }

    public static void main(String[] args) {
        SeatReservationManager m = new SeatReservationManager(5);
        System.out.println(m.reserve());   // 1
        System.out.println(m.reserve());   // 2
        m.unreserve(2);                    // 2 back to pool
        System.out.println(m.reserve());   // 2 (smallest freed)
        System.out.println(m.reserve());   // 3
        System.out.println(m.reserve());   // 4
        System.out.println(m.reserve());   // 5
        m.unreserve(5);
        System.out.println(m.reserve());   // 5
    }
}

/* COMPLEXITY: Time O(log n) per reserve/unreserve, Space O(k) for freed seats.
   TIPS/GOTCHAS: Don't push all n seats into the heap up front (O(n) memory + slow init);
   lazily track unused seats with a counter and only heap the holes. Seats are 1-indexed. */
