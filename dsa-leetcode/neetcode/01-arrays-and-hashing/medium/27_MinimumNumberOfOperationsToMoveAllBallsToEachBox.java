/*
Problem 27: Minimum Number of Operations to Move All Balls to Each Box  [Arrays & Hashing | Medium]
LeetCode: 1769 - https://leetcode.com/problems/minimum-number-of-operations-to-move-all-balls-to-each-box/

--- PROBLEM STATEMENT ---
You have `n` boxes given as a binary string `boxes` of length `n`, where
boxes[i] == '1' means the i-th box contains one ball and '0' means it is empty.
In one operation you may move a single ball from a box to an ADJACENT box (boxes
i and j are adjacent iff abs(i-j) == 1). After moving, a box may hold more than
one ball. Return an array `answer` of length `n` where answer[i] is the minimum
number of operations to bring ALL balls to the i-th box. Each answer[i] is
computed from the original (initial) configuration independently.

Constraints:
- n == boxes.length
- 1 <= n <= 2000
- boxes[i] is '0' or '1'

Example:
  Input:  boxes = "110"
  Output: [1,1,3]
  (box0: move ball from box1 -> 1 op; box1: move from box0 -> 1 op;
   box2: ball from box0 costs 2, ball from box1 costs 1 -> 3 ops)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each target box i, scan every other box j; if box j has a ball, add
abs(i - j) operations. This double loop is O(n^2). With n up to 2000 that is ~4
million operations - acceptable here, but it recomputes overlapping distance work
for every target and does not generalize to larger inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two linear sweeps. Going left to right, maintain `count` = balls seen so far
and `moves` = cost to gather all those left-side balls into the current box; as we
step right, every previously seen ball needs one more move, so moves += count,
then include the current box's ball in count. This accumulates the cost coming
from the left. A symmetric right-to-left sweep adds the cost coming from the
right. Summing both passes gives each answer[i] in O(n) total time, O(1) extra
space beyond the output.
*/

import java.util.*;

class MinimumNumberOfOperationsToMoveAllBallsToEachBox {
    public int[] minOperations(String boxes) {
        int n = boxes.length();
        int[] answer = new int[n];

        // Left-to-right pass: accumulate cost of moving all left-side balls rightward.
        int count = 0, moves = 0;
        for (int i = 0; i < n; i++) {
            answer[i] += moves;                       // cost from balls on the left
            count += boxes.charAt(i) - '0';           // include this box's ball going forward
            moves += count;                           // each left ball moves 1 step further right next
        }

        // Right-to-left pass: accumulate cost of moving all right-side balls leftward.
        count = 0;
        moves = 0;
        for (int i = n - 1; i >= 0; i--) {
            answer[i] += moves;                       // add cost from balls on the right
            count += boxes.charAt(i) - '0';
            moves += count;
        }
        return answer;
    }

    public static void main(String[] args) {
        MinimumNumberOfOperationsToMoveAllBallsToEachBox sol =
                new MinimumNumberOfOperationsToMoveAllBallsToEachBox();
        System.out.println(Arrays.toString(sol.minOperations("110")));   // [1, 1, 3]
        System.out.println(Arrays.toString(sol.minOperations("001011"))); // [11, 8, 5, 4, 3, 4]
    }
}

/* COMPLEXITY: Time O(n) (two passes), Space O(1) extra beyond the output array.
   TIPS/GOTCHAS: Add to answer BEFORE updating count in each step, else you over/under-count the current box. */
