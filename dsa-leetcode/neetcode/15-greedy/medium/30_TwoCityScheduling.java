/*
Problem 30: Two City Scheduling  [Greedy | Medium]
LeetCode: 1029 - https://leetcode.com/problems/two-city-scheduling/

--- PROBLEM STATEMENT ---
A company is interviewing 2n people. Given the array costs where costs[i] = [aCosti, bCosti], the
cost of flying the i-th person to city A is aCosti and to city B is bCosti. Return the minimum
total cost to fly every person to a city such that exactly n people arrive in city A and exactly n
people arrive in city B.

Constraints: 2n == costs.length; 2 <= costs.length <= 100; costs.length is even; 1 <= cost <= 1000.

Example:
  Input:  costs = [[10,20],[30,200],[400,50],[30,20]]
  Output: 110

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to enumerate every way to choose which n of the 2n people go to city A (the rest
go to B) and sum the corresponding costs, keeping the minimum. That's C(2n, n) combinations, which
grows exponentially. A DP on (index, number assigned to A) reduces it to O(n^2) which is fine here,
but a simpler greedy gives O(n log n).

--- OPTIMAL (how I'd explain it in an interview) ---
Imagine everyone first flies to city A; the total is sum of all aCosti. To satisfy the "n in B"
requirement we must "refund" n people by sending them to B instead, paying (bCosti - aCosti) extra
for each switched person. To minimize total cost we switch the n people with the smallest (most
negative) bCosti - aCosti difference. So sort people by (bCost - aCost) ascending, send the first n
to city B and the remaining n to city A, summing accordingly. This greedy is O(n log n).
*/

import java.util.Arrays;

class TwoCityScheduling {
    public int twoCitySchedCost(int[][] costs) {
        // Sort by how much cheaper B is than A: most B-favoring people come first.
        Arrays.sort(costs, (x, y) -> (x[1] - x[0]) - (y[1] - y[0]));
        int n = costs.length / 2;                    // n people per city
        int total = 0;
        for (int i = 0; i < costs.length; i++) {
            // First n (B is relatively cheapest) go to city B; the rest go to city A.
            if (i < n) total += costs[i][1];         // city B cost
            else total += costs[i][0];               // city A cost
        }
        return total;
    }

    public static void main(String[] args) {
        TwoCityScheduling s = new TwoCityScheduling();
        System.out.println(s.twoCitySchedCost(
                new int[][]{{10, 20}, {30, 200}, {400, 50}, {30, 20}}));        // 110
        System.out.println(s.twoCitySchedCost(
                new int[][]{{259, 770}, {448, 54}, {926, 667}, {184, 139},
                            {840, 118}, {577, 469}}));                          // 1859
    }
}

/* COMPLEXITY: Time O(n log n), Space O(1) (in-place sort).
   TIPS/GOTCHAS: Sort by (bCost - aCost). Smallest differences (B much cheaper) go to B; remaining
   go to A. Exactly half to each city - the sort guarantees the optimal split. */
