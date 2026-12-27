/*
Problem 76: Design Hit Counter  [Arrays & Hashing | Medium]
LeetCode: 362 - https://leetcode.com/problems/design-hit-counter/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a hit counter that counts the number of hits received in the past 5 minutes (300 seconds).
Implement the HitCounter class:
  - HitCounter(): initializes the counter.
  - void hit(int timestamp): records a hit at timestamp (in seconds).
  - int getHits(int timestamp): returns the number of hits in the past 300 seconds,
    i.e. hits with time in the range (timestamp - 300, timestamp].
Calls are made in chronological order (timestamps are non-decreasing). Several hits may share a
timestamp.

Constraints:
  1 <= timestamp <= 2*10^9,  timestamps are non-decreasing,  at most 300 calls total.

Example:
  Input:  hit(1); hit(2); hit(3); getHits(4) -> 3; hit(300); getHits(300) -> 4; getHits(301) -> 3
  Output: 3, then 4, then 3 (the hit at time 1 falls out of the 300s window at t=301).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest design stores every hit timestamp in a list/queue. getHits scans (or pops) entries older
than timestamp - 300 and counts the rest. If hits arrive in huge bursts this list can grow unbounded
and each getHits is O(number of hits in window), so memory and time degrade with traffic volume.

--- OPTIMAL (how I'd explain it in an interview) ---
Since the window is fixed at 300 seconds, use two circular buffers of size 300 indexed by
timestamp % 300: one holds the timestamp last stored in that slot, the other the hit count for that
second. On hit, if the slot's stored timestamp differs from the current one, the slot is stale, so
reset it; otherwise increment. getHits sums all 300 slots whose stored timestamp is within the last
300 seconds. This is O(1) memory (fixed 300 slots) and O(300) per query regardless of traffic.
*/

import java.util.*;

class DesignHitCounter {

    static class HitCounter {
        private static final int WINDOW = 300;
        private final int[] times = new int[WINDOW]; // timestamp currently owning each slot
        private final int[] hits  = new int[WINDOW]; // hit count for that second

        HitCounter() { }

        // Record a hit at timestamp (seconds), non-decreasing across calls.
        void hit(int timestamp) {
            int idx = timestamp % WINDOW;
            if (times[idx] != timestamp) {
                times[idx] = timestamp; // slot belonged to an old second -> reset
                hits[idx] = 1;
            } else {
                hits[idx]++;            // same second -> accumulate
            }
        }

        // Hits within the last 300 seconds: (timestamp - 300, timestamp].
        int getHits(int timestamp) {
            int total = 0;
            for (int i = 0; i < WINDOW; i++) {
                // slot is fresh only if its timestamp is still inside the window
                if (timestamp - times[i] < WINDOW) total += hits[i];
            }
            return total;
        }
    }

    public static void main(String[] args) {
        HitCounter hc = new HitCounter();
        hc.hit(1);
        hc.hit(2);
        hc.hit(3);
        System.out.println(hc.getHits(4));   // 3
        hc.hit(300);
        System.out.println(hc.getHits(300)); // 4
        System.out.println(hc.getHits(301)); // 3 (hit at t=1 expired)
    }
}

/* COMPLEXITY: hit O(1); getHits O(300) = O(1).  Space O(300) = O(1).  TIPS/GOTCHAS: Compare stored
   timestamp before counting so stale slots from >300s ago are ignored without explicit eviction. */
