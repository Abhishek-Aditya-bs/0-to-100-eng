/*
Problem 04: Robot Collisions  [Stack | Hard]
LeetCode: 2751 - https://leetcode.com/problems/robot-collisions/

--- PROBLEM STATEMENT ---
There are n robots on a line. You are given arrays positions, healths, and a string
directions ('L' or 'R'), all of length n. Robot i starts at positions[i] with health
healths[i] moving in directions[i]. All move at the same speed simultaneously.
If two robots collide, the one with LOWER health is removed; the survivor's health
decreases by 1. If healths are equal, BOTH are removed. Robots moving the same direction
never collide. Return the healths of surviving robots in the ORDER OF THEIR ORIGINAL INDICES.
Constraints: 1 <= n <= 10^5, positions are distinct, 1 <= positions[i],healths[i] <= 10^9.

Example:
  positions = [3,5,2,6], healths = [10,10,15,12], directions = "RLRL"
  Sort by position: index2(R,15)@2, index0(R,10)@3, index1(L,10)@5, index3(L,12)@6.
  index1(L,10) meets index0(R,10): equal healths -> both die.
  index3(L,12) meets index2(R,15): 15>12 -> index3 dies, index2 -> 14.
  Only index2 survives. Output (survivors in original-index order): [14]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate time steps: at each tick advance every robot one unit and check all pairs for equal
positions, resolving collisions. With positions up to 10^9 and n up to 10^5 this is hopelessly
slow - potentially O(maxPos * n^2). Even an event-driven pairwise simulation without a clean
ordering is awkward. The brute idea is correct only conceptually; it does not scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Process robots in order of increasing position (collisions only happen between adjacent
survivors on the line). Keep a stack of right-moving robots' indices. For each robot in
positional order: if it moves R, push it. If it moves L, it will collide with the right-movers
behind it (top of stack), so resolve repeatedly: compare healths, removing the weaker (and
decrementing the survivor by 1) until either the stack top is consumed or the current L robot
dies. Survivors keep their final health stored by original index; output non-zero healths in
original index order. O(n log n) for the sort, O(n) for the stack pass.
*/

import java.util.Arrays;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;
import java.util.ArrayList;

class RobotCollisions {

    public List<Integer> survivedRobotsHealths(int[] positions, int[] healths, String directions) {
        int n = positions.length;

        // Order indices by position so adjacency on the line = adjacency in iteration.
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(positions[a], positions[b]));

        // Mutable working copy of healths, indexed by original index.
        int[] h = healths.clone();

        Deque<Integer> stack = new ArrayDeque<>(); // original indices of surviving right-movers

        for (int oi : order) {
            if (directions.charAt(oi) == 'R') {
                stack.push(oi);                    // moving right: nothing ahead yet to hit
                continue;
            }
            // Moving left: collide with right-movers behind (stack top), nearest first.
            boolean alive = true;
            while (alive && !stack.isEmpty()) {
                int top = stack.peek();
                if (h[top] < h[oi]) {
                    h[top] = 0;                    // right-mover dies
                    stack.pop();
                    h[oi] -= 1;                     // left-mover loses 1 health
                } else if (h[top] > h[oi]) {
                    h[top] -= 1;                    // left-mover dies
                    h[oi] = 0;
                    alive = false;
                } else {                            // equal -> both die
                    h[top] = 0;
                    h[oi] = 0;
                    stack.pop();
                    alive = false;
                }
            }
            // If it survived all right-movers, it continues left freely (health already set).
        }

        // Collect survivors (health > 0) in ORIGINAL index order.
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (h[i] > 0) result.add(h[i]);
        }
        return result;
    }

    public static void main(String[] args) {
        RobotCollisions rc = new RobotCollisions();
        System.out.println(rc.survivedRobotsHealths(
                new int[]{3, 5, 2, 6}, new int[]{10, 10, 15, 12}, "RLRL")); // [14]
        System.out.println(rc.survivedRobotsHealths(
                new int[]{1, 2, 5, 6}, new int[]{10, 10, 11, 11}, "RLRL")); // []
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(n).
   TIPS/GOTCHAS: Only opposite directions collide and only an R behind an L; a left-mover hits
   the nearest right-mover first, hence a stack of right-movers. Decrement the survivor's health
   by exactly 1 per collision, and remember the final output must be in original index order. */
