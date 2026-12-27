/*
Problem 08: Car Fleet  [Stack | Medium]
LeetCode: 853 - https://leetcode.com/problems/car-fleet/

--- PROBLEM STATEMENT ---
There are n cars going to the same destination along a one-lane road. The destination
is `target` miles away. Given arrays position[] and speed[] (the i-th car starts at
position[i] and travels at speed[i] miles/hour), a faster car catches up to a slower
car ahead and then must drive at the slower car's speed (they form a "fleet"). A car
fleet is a non-empty set of cars driving at the same position and same speed. A single
car is also a fleet. If a car catches up to a fleet right at the destination, it counts
as one fleet. Return the number of car fleets that will arrive at the destination.

Constraints: n == position.length == speed.length, 1 <= n <= 1e5,
0 < target <= 1e6, 0 <= position[i] < target (all distinct), 0 < speed[i] <= 1e6.

Example:
  Input: target = 12, position = [10,8,0,5,3], speed = [2,4,1,1,3]
  Output: 3
  (Cars at 10 and 8 form one fleet arriving at t=1; cars at 0 and 5 -> car at 3 catches
   them forming fleets; total distinct arrival fleets = 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively I could simulate time step by step, advancing every car and merging any car that
reaches the car ahead, recomputing speeds on collision. That is messy and slow because
collisions happen at fractional times and merging logic is error-prone. A cleaner brute
force is to compute every car's arrival time and repeatedly scan to merge cars that would
collide before the target, which is O(n^2). Either way it's quadratic and over-engineered.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: sort cars by starting position descending (closest to target first), and
compute each car's time-to-target = (target - position)/speed. Walk from the car nearest
the target backwards. Maintain a stack of fleet "lead times". A car behind forms a NEW
fleet only if its time-to-target is strictly greater than the fleet ahead of it (it can't
catch up); otherwise it merges into that fleet (caps at the slower lead time). The number
of elements that survive on the stack is the fleet count. O(n log n) for the sort.
*/

import java.util.Arrays;

class CarFleet {
    public int carFleet(int target, int[] position, int[] speed) {
        int n = position.length;
        // Pair each car with its position so we can sort by position.
        int[][] cars = new int[n][2];
        for (int i = 0; i < n; i++) {
            cars[i][0] = position[i];
            cars[i][1] = speed[i];
        }
        // Sort by position DESCENDING: cars closest to the target are processed first.
        Arrays.sort(cars, (a, b) -> b[0] - a[0]);

        // Stack holds the time-to-target of each surviving fleet lead.
        double[] stack = new double[n];
        int top = 0; // number of fleets currently on the stack

        for (int i = 0; i < n; i++) {
            // Time for this car to reach the target if unobstructed.
            double time = (double) (target - cars[i][0]) / cars[i][1];
            // If this car is slower-arriving (time >) than the fleet ahead, it cannot
            // catch up -> it starts its own fleet. Push it.
            if (top == 0 || time > stack[top - 1]) {
                stack[top++] = time;
            }
            // Else (time <= lead's time) it catches the fleet ahead and merges: do nothing.
        }
        return top; // surviving fleets
    }

    public static void main(String[] args) {
        CarFleet sol = new CarFleet();
        System.out.println(sol.carFleet(12, new int[]{10,8,0,5,3}, new int[]{2,4,1,1,3})); // 3
        System.out.println(sol.carFleet(10, new int[]{3}, new int[]{3}));                   // 1
        System.out.println(sol.carFleet(100, new int[]{0,2,4}, new int[]{4,2,1}));          // 1
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(n) for the stack.
   TIPS/GOTCHAS: Sort by position DESCENDING and compare arrival TIME; a car merges when its
   time <= the fleet ahead (it gets capped by the slower car), forms a new fleet only when strictly greater. */
