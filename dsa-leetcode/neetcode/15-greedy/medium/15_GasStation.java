/*
Problem 15: Gas Station  [Greedy | Medium]
LeetCode: 134 - https://leetcode.com/problems/gas-station/

--- PROBLEM STATEMENT ---
There are n gas stations in a circle. gas[i] is the amount of fuel at station i, and cost[i] is the
fuel needed to travel from station i to station i+1 (wrapping around). You start with an empty tank at
some station and drive clockwise. Return the starting station index from which you can complete the
full circuit once, or -1 if impossible. The answer is guaranteed unique when it exists.
Constraints: n == gas.length == cost.length, 1 <= n <= 10^5, 0 <= gas[i], cost[i] <= 10^4.
Example: Input gas = [1,2,3,4,5], cost = [3,4,5,1,2]  Output: 3  (start at index 3).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every station as a starting point. For each start, simulate driving the full circle accumulating
tank = tank + gas[k] - cost[k]; if the tank ever goes negative this start fails, otherwise it succeeds.
With n starts each doing an O(n) simulation this is O(n^2) time and O(1) space, too slow for large n.

--- OPTIMAL (how I'd explain it in an interview) ---
Two facts make it linear. First, a solution exists iff total(gas) >= total(cost); if total fuel is less
than total cost, return -1. Second, scan once tracking a running `tank`; whenever tank dips below 0 at
station i, no station in [start..i] can be the answer (any earlier start would arrive here with even
less fuel), so reset start to i+1 and zero the tank. The single surviving start, given the total check
passes, is the unique answer. Time O(n), space O(1).
*/

class GasStation {
    public int canCompleteCircuit(int[] gas, int[] cost) {
        int total = 0;   // overall surplus across the whole loop
        int tank = 0;    // running surplus since the current candidate start
        int start = 0;   // current candidate starting station
        for (int i = 0; i < gas.length; i++) {
            int diff = gas[i] - cost[i];
            total += diff;
            tank += diff;
            if (tank < 0) {     // can't get past station i from the current start
                start = i + 1;  // next station becomes the new candidate
                tank = 0;       // restart the running surplus
            }
        }
        return total >= 0 ? start : -1; // feasible only if total fuel covers total cost
    }

    public static void main(String[] args) {
        GasStation s = new GasStation();
        System.out.println(s.canCompleteCircuit(new int[]{1, 2, 3, 4, 5}, new int[]{3, 4, 5, 1, 2})); // 3
        System.out.println(s.canCompleteCircuit(new int[]{2, 3, 4}, new int[]{3, 4, 3}));             // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The total-surplus check is what guarantees the reset-based start is valid; don't skip it.
   When tank goes negative, jump start to i+1 (not back one), since all of [start..i] are ruled out. */
