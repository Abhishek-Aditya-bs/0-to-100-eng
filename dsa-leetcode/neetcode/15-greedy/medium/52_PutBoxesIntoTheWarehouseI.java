/*
Problem 52: Put Boxes Into the Warehouse I  [Greedy | Medium]
LeetCode: 1564 - https://leetcode.com/problems/put-boxes-into-the-warehouse-i/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given two arrays of positive integers, boxes and warehouse, representing the heights of
some boxes (unit width) and the heights of n rooms in a warehouse, labeled 0..n-1 from left to
right where warehouse[i] is the height of room i. Boxes are placed under these rules:
  1. Boxes can't be stacked.
  2. You may reorder the boxes freely.
  3. Boxes can only be pushed in from left to right.
  4. If a room's height is less than the box's height, the box (and everything behind it) stops
     before that room.
Return the maximum number of boxes that can be put into the warehouse.

Constraints:
  n == warehouse.length
  1 <= boxes.length, warehouse.length <= 1e5
  1 <= boxes[i], warehouse[i] <= 1e9

Example:
  Input:  boxes = [4,3,4,1], warehouse = [5,3,3,4,1]
  Output: 3
  Explanation: Effective room heights (prefix min) = [5,3,3,3,1]. Place 1, 3, and 4 -> 3 boxes.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since boxes can be reordered, you'd try assigning boxes to rooms greedily but might brute-force
permutations of box order to test how many fit when pushed left-to-right. That's factorial in
the number of boxes and clearly infeasible. The brute force mainly highlights the constraint:
a box can only occupy a room if it (and every room to its left up to its resting spot) admits it.

--- OPTIMAL (how I'd explain it in an interview) ---
A box pushed from the left can only reach a room if its height is <= the minimum room height
along the path, so the real capacity of room i is the prefix minimum of warehouse[0..i]. After
this transform, capacities are non-increasing (room 0 tallest, room n-1 shortest). Sort boxes
ascending and walk the rooms from RIGHT to LEFT (smallest capacity first). For the current
smallest remaining box, if it fits the current room, place it and advance to the next-larger box;
otherwise leave that room empty and try the next (taller) room with the same box. This greedy is
optimal because the shortest rooms can only hold the shortest boxes, so we satisfy them first.

CODE:
*/

import java.util.Arrays;

class PutBoxesIntoTheWarehouseI {

    public int maxBoxesInWarehouse(int[] boxes, int[] warehouse) {
        int n = warehouse.length;

        // Step 1: effective capacity of each room = prefix minimum from the left,
        // because a box must clear every room before reaching room i.
        int[] eff = new int[n];
        int running = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            running = Math.min(running, warehouse[i]);
            eff[i] = running; // non-increasing sequence
        }

        // Step 2: sort boxes ascending so we try the smallest box first.
        Arrays.sort(boxes);

        // Step 3: greedy two-pointer. eff is non-increasing, so the rightmost room (n-1) is the
        // smallest effective capacity. Walk rooms right->left (short->tall); for the current
        // smallest unplaced box, if it fits this room, place it and advance to the next box.
        int boxIdx = 0; // smallest box
        int placed = 0;
        for (int room = n - 1; room >= 0 && boxIdx < boxes.length; room--) {
            if (boxes[boxIdx] <= eff[room]) {
                // Fits: consume this room and move to the next-larger box.
                placed++;
                boxIdx++;
            }
            // If it doesn't fit, leave this room empty and try the next (taller) room
            // with the SAME box, since this box needs more height.
        }

        return placed;
    }

    public static void main(String[] args) {
        PutBoxesIntoTheWarehouseI sol = new PutBoxesIntoTheWarehouseI();

        // Example 1
        System.out.println(sol.maxBoxesInWarehouse(
                new int[]{4, 3, 4, 1}, new int[]{5, 3, 3, 4, 1})); // expected 3

        // Example 2
        System.out.println(sol.maxBoxesInWarehouse(
                new int[]{1, 2, 2, 3, 4}, new int[]{3, 4, 1, 2})); // expected 3

        // Example 3
        System.out.println(sol.maxBoxesInWarehouse(
                new int[]{1, 2, 3}, new int[]{1, 2, 3, 4})); // expected 1
    }
}

/* COMPLEXITY: Time O(m log m + n) for sorting m boxes and one pass over n rooms; Space O(n) for
   effective heights (can be O(1) by mutating warehouse in place).
   TIPS/GOTCHAS: The key transform is the prefix-minimum of room heights — without it you'd wrongly
   let a box pass a short room. Once capacities are non-increasing, scan rooms right->left and fit
   the smallest remaining box first. */
