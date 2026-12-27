/*
Problem 21: Minimum Cost For Tickets  [1-D Dynamic Programming | Medium]
LeetCode: 983 - https://leetcode.com/problems/minimum-cost-for-tickets/

--- PROBLEM STATEMENT ---
You have planned train trips for the year. `days` is a strictly increasing array of the
days (1..365) you will travel. Tickets are sold three ways:
  - a 1-day pass costing costs[0]
  - a 7-day pass costing costs[1]
  - a 30-day pass costing costs[2]
A pass bought on day d lets you travel for that many consecutive calendar days (e.g. a
7-day pass bought on day 2 covers days 2..8). Return the minimum money to travel every day
in `days`.
Constraints: 1 <= days.length <= 365, 1 <= days[i] <= 365 (strictly increasing),
costs.length == 3, 1 <= costs[i] <= 1000.
Example: days = [1,4,6,7,8,20], costs = [2,7,15]  ->  Output: 11
  (7-day pass on day 1 covers 1..7 for 7; 1-day passes on 8 and 20 cost 2+2; total 11.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse over the list of travel days: at the i-th travel day, try buying a 1/7/30-day pass,
skip to the first travel day not covered by that pass, and recurse, taking the min. Without
memoization each call branches three ways, so it is exponential in the number of travel
days. Memoizing on the travel-day index brings it down but the cleaner formulation is a
day-indexed DP described below.

--- OPTIMAL (how I'd explain it in an interview) ---
Define dp[d] = min cost to cover all travel up to and including calendar day d. Walk days
1..lastDay. If d is not a travel day, dp[d] = dp[d-1] (no new cost). If it is a travel day,
dp[d] = min(dp[d-1] + costs[0], dp[d-7] + costs[1], dp[d-30] + costs[2]) where indices below
0 clamp to 0. Each option means "buy this pass so today is covered, pay whatever it cost to
reach the day just before this pass started." Answer is dp[lastDay]. O(maxDay) time.
*/

import java.util.HashSet;
import java.util.Set;

class MinimumCostForTickets {
    public int mincostTickets(int[] days, int[] costs) {
        Set<Integer> travel = new HashSet<>();        // fast lookup: is day d a travel day?
        for (int d : days) travel.add(d);
        int last = days[days.length - 1];             // only need to plan through the last trip
        int[] dp = new int[last + 1];                 // dp[d] = min cost to cover days 1..d
        for (int d = 1; d <= last; d++) {
            if (!travel.contains(d)) {
                dp[d] = dp[d - 1];                    // not traveling today -> no extra cost
            } else {
                int one  = dp[d - 1] + costs[0];                 // 1-day pass covers today
                int seven = dp[Math.max(0, d - 7)] + costs[1];   // 7-day pass covers d-6..d
                int thirty = dp[Math.max(0, d - 30)] + costs[2]; // 30-day pass covers d-29..d
                dp[d] = Math.min(one, Math.min(seven, thirty));
            }
        }
        return dp[last];
    }

    public static void main(String[] args) {
        MinimumCostForTickets s = new MinimumCostForTickets();
        System.out.println(s.mincostTickets(new int[]{1,4,6,7,8,20}, new int[]{2,7,15}));        // 11
        System.out.println(s.mincostTickets(new int[]{1,2,3,4,5,6,7,8,9,10,30,31}, new int[]{2,7,15})); // 17
    }
}

/* COMPLEXITY: Time O(maxDay) up to O(365), Space O(maxDay).
   TIPS/GOTCHAS: Clamp d-7 / d-30 to 0 (a pass bought "before day 1" just costs the pass).
   Index by calendar day, not by trip index, to keep the recurrence simple. */
