/*
Problem 02: Min Cost Climbing Stairs  [1-D Dynamic Programming | Easy]
LeetCode: 746 - https://leetcode.com/problems/min-cost-climbing-stairs/

--- PROBLEM STATEMENT ---
You are given an integer array cost where cost[i] is the cost of stepping on the i-th
stair. Once you pay the cost, you can climb either 1 or 2 steps. You can start from the
step at index 0 or the step at index 1. Return the minimum cost to reach the top of the
floor (the position just past the last index).
Constraints: 2 <= cost.length <= 1000, 0 <= cost[i] <= 999.
Example:
  Input: cost = [10, 15, 20]
  Output: 15   (start at index 1, pay 15, climb 2 steps to the top)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively compute the minimum cost to reach the top from each starting index by trying
both a 1-step and a 2-step jump, paying cost[i] each time you stand on a stair. Take the
min of starting at index 0 or index 1. The same indices get recomputed across the branching
recursion, giving exponential time O(2^n) and O(n) stack space. Fine conceptually, too slow
for n up to 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
Define minCost(i) as the minimum cost to reach stair i. To stand on stair i you must have
come from i-1 or i-2 and paid that stair's cost, so minCost(i) = min(minCost(i-1)+cost[i-1],
minCost(i-2)+cost[i-2]). The top is index n, which needs no payment. Since each state depends
only on the previous two, I track two rolling variables. This yields O(n) time and O(1) space.
*/

import java.util.Arrays;

class MinCostClimbingStairs {
    static int minCostClimbingStairs(int[] cost) {
        int n = cost.length;
        // down2 = min cost to reach stair i-2, down1 = min cost to reach stair i-1.
        // Both 0 because we may start free at index 0 or index 1.
        int down2 = 0, down1 = 0;
        // Compute min cost to reach each position from 2 up to the top (index n).
        for (int i = 2; i <= n; i++) {
            // Arrive from one step below (pay cost[i-1]) or two steps below (pay cost[i-2]).
            int cur = Math.min(down1 + cost[i - 1], down2 + cost[i - 2]);
            down2 = down1; // slide the window forward
            down1 = cur;
        }
        return down1; // min cost to reach the top
    }

    public static void main(String[] args) {
        System.out.println(minCostClimbingStairs(new int[]{10, 15, 20}));            // 15
        System.out.println(minCostClimbingStairs(new int[]{1, 100, 1, 1, 1, 100, 1, 1, 100, 1})); // 6
        System.out.println(Arrays.toString(new int[]{10, 15, 20})); // show input
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The "top" is index n (past the last stair) and costs nothing; you pay when
   you stand on a stair, not when you leave it. Starting free at 0 or 1 = both seeds are 0. */
