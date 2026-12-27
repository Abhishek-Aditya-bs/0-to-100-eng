/*
Problem 16: Car Pooling  [Heap / Priority Queue | Medium]
LeetCode: 1094 - https://leetcode.com/problems/car-pooling/

--- PROBLEM STATEMENT ---
There is a car with capacity empty seats. The car only drives east (positions increase, no backing up).
You are given trips where trips[i] = [numPassengers_i, from_i, to_i]: numPassengers_i passengers board
at location from_i and get off at location to_i. Return true if it is possible to pick up and drop off
all passengers for every trip without ever exceeding capacity, otherwise false.
Constraints: 1 <= trips.length <= 1000; 1 <= numPassengers_i <= 100; 0 <= from_i < to_i <= 1000;
1 <= capacity <= 1e5. Note: a passenger getting off at location X frees the seat for someone boarding at X.

Example:
  Input:  trips = [[2,1,5],[3,3,7]], capacity = 4
  Output: false   (between location 3 and 5 there are 2+3 = 5 passengers > capacity 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every integer location along the route, sum the passengers of all trips that are currently active
(from <= loc < to) and check it never exceeds capacity. With up to 1000 trips and 1000 locations that's
about O(maxLocation * trips) work. It's acceptable here but does redundant rescanning of all trips at
every position rather than tracking changes only at boarding/alighting points.

--- OPTIMAL (how I'd explain it in an interview) ---
Process events in order of location. Sort trips by start location and use a min-heap keyed by drop-off
location holding currently-onboard groups. Before boarding each trip, pop everyone whose to <= current
from (they've already exited, freeing seats). Add the new passengers; if the running onboard count ever
exceeds capacity, return false. This is O(n log n). (A difference-array / bucket approach over the 0..1000
location range is an even simpler O(n + range) alternative.)
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class CarPooling {

    public boolean carPooling(int[][] trips, int capacity) {
        // Sort by boarding (start) location so we handle pickups in travel order.
        Arrays.sort(trips, (a, b) -> a[1] - b[1]);

        // Min-heap of [dropOffLocation, passengers] for groups currently onboard.
        PriorityQueue<int[]> onboard = new PriorityQueue<>((a, b) -> a[0] - b[0]);
        int current = 0; // passengers currently in the car

        for (int[] trip : trips) {
            int pax = trip[0], from = trip[1], to = trip[2];

            // Drop off everyone whose destination is at or before this pickup point.
            while (!onboard.isEmpty() && onboard.peek()[0] <= from) {
                current -= onboard.poll()[1];
            }

            // Board the new passengers.
            current += pax;
            if (current > capacity) return false; // capacity exceeded at this point

            onboard.offer(new int[]{to, pax});
        }
        return true;
    }

    public static void main(String[] args) {
        CarPooling s = new CarPooling();
        System.out.println(s.carPooling(new int[][]{{2, 1, 5}, {3, 3, 7}}, 4)); // false
        System.out.println(s.carPooling(new int[][]{{2, 1, 5}, {3, 3, 7}}, 5)); // true
        System.out.println(s.carPooling(new int[][]{{3, 2, 7}, {3, 7, 9}, {8, 3, 9}}, 11)); // true
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n) for the heap.
   TIPS/GOTCHAS: A passenger dropping off at location X frees the seat exactly when someone boards at X,
   so use to <= from (not strictly <) when releasing seats. Sort by start before sweeping. */
