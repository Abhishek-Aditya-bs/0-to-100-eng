/*
Problem 13: Painting the Walls  [2-D Dynamic Programming | Hard]
LeetCode: 2742 - https://leetcode.com/problems/painting-the-walls/

--- PROBLEM STATEMENT ---
You have n walls to paint, with two painters:
- A paid painter paints wall i in time[i] units and costs cost[i].
- A free painter paints any wall in 1 unit of time at cost 0, but can ONLY be used while
  the paid painter is occupied (busy).
Return the minimum total cost to paint all n walls.

Constraints:
- 1 <= n == cost.length == time.length <= 500
- 1 <= cost[i] <= 1e6, 1 <= time[i] <= 500

Example:
  Input: cost = [1,2,3,2], time = [1,2,3,2]
  Output: 3
  (Paid painter paints walls 0 and 1 -> cost 1+2=3, busy for 1+2=3 units; free painter
   paints the other 2 walls in that time.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each wall decide paid vs free. If a wall is painted by the paid painter it adds time[i]
to the "free budget" and cost[i] to the bill; if free it consumes 1 unit of that budget.
The validity condition is sum(time of paid walls) >= count(free walls). I'd recursively try
both choices for each wall, 2^n combinations, O(2^n) time - too slow for n up to 500.

--- OPTIMAL (how I'd explain it in an interview) ---
Reframe: each paid wall i "covers" time[i]+1 walls total (itself plus time[i] free ones).
So it's a knapsack: choose a subset of paid walls whose total (time[i]+1) >= n, minimizing
cost. Let dp[j] = min cost to cover at least j walls. Process walls; for remaining capacity
clamp index at n (covering more than n is fine). dp[0]=0, dp[j>0]=INF initially.
Time O(n^2), space O(n).
*/

import java.util.Arrays;

class PaintingTheWalls {
    public int paintWalls(int[] cost, int[] time) {
        int n = cost.length;
        // dp[j] = min cost to have "covered" at least j walls
        long[] dp = new long[n + 1];
        Arrays.fill(dp, Long.MAX_VALUE / 2); // big sentinel, avoid overflow
        dp[0] = 0; // covering zero walls costs nothing

        for (int i = 0; i < n; i++) {
            // this paid wall covers (time[i] + 1) walls and costs cost[i]
            // 0/1 knapsack: iterate target descending
            for (int j = n; j >= 1; j--) {
                // covering 'j' walls = pay for wall i (covers time[i]+1) then need the rest
                int prev = Math.max(0, j - (time[i] + 1));
                dp[j] = Math.min(dp[j], dp[prev] + cost[i]);
            }
        }
        return (int) dp[n];
    }

    public static void main(String[] args) {
        PaintingTheWalls s = new PaintingTheWalls();
        System.out.println(s.paintWalls(new int[]{1, 2, 3, 2}, new int[]{1, 2, 3, 2})); // 3
        System.out.println(s.paintWalls(new int[]{2, 3, 4, 2}, new int[]{1, 1, 1, 1})); // 4
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: Key insight is each paid wall covers time[i]+1 walls; clamp the covered
   count at n so "over-covering" still counts. Use a large but non-overflowing sentinel. */
