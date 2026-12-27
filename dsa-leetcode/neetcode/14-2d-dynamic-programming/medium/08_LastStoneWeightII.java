/*
Problem 08: Last Stone Weight II  [2-D Dynamic Programming | Medium]
LeetCode: 1049 - https://leetcode.com/problems/last-stone-weight-ii/

--- PROBLEM STATEMENT ---
You have a collection of stones with positive integer weights. Each turn you smash two stones x
and y (x <= y); if x == y both are destroyed, otherwise a stone of weight y - x remains. Return
the smallest possible weight of the last remaining stone (0 if none remains).
Constraints: 1 <= stones.length <= 30; 1 <= stones[i] <= 100.

Example:
  Input: stones = [2,7,4,1,8,1]
  Output: 1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate all smash orders: at each step pick any two stones, replace them with their difference,
recurse, and track the minimum final stone. With up to 30 stones the branching over pairs is
explosively combinatorial (worse than O(2^n)), so the naive simulation is intractable. It also
obscures the underlying structure of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Smashing is equivalent to assigning each stone a + or - sign and minimizing the absolute value of
the signed sum. To minimize |sum|, split the stones into two groups whose totals are as equal as
possible. So I want the largest achievable subset sum that is <= total/2 (a 0/1 subset-sum knapsack).
A boolean dp over reachable sums up to total/2 gives that best sum s; the answer is total - 2*s.
O(n * total) time, O(total) space.
*/

class LastStoneWeightII {
    public int lastStoneWeightII(int[] stones) {
        int total = 0;
        for (int s : stones) total += s;
        int half = total / 2;

        // dp[s] = true if some subset of stones sums exactly to s.
        boolean[] dp = new boolean[half + 1];
        dp[0] = true;
        for (int stone : stones) {
            for (int s = half; s >= stone; s--) {     // iterate downward: each stone used once
                if (dp[s - stone]) dp[s] = true;
            }
        }

        // Largest reachable subset sum <= total/2.
        int best = 0;
        for (int s = half; s >= 0; s--) {
            if (dp[s]) { best = s; break; }
        }
        return total - 2 * best;                      // difference between the two groups
    }

    public static void main(String[] args) {
        LastStoneWeightII sol = new LastStoneWeightII();
        System.out.println(sol.lastStoneWeightII(new int[]{2,7,4,1,8,1})); // 1
        System.out.println(sol.lastStoneWeightII(new int[]{31,26,33,21,40})); // 5
    }
}

/* COMPLEXITY: Time O(n * sum), Space O(sum).
   TIPS/GOTCHAS: Reframe as +/- sign assignment -> minimize |signed sum| -> balanced partition.
   Iterate the inner sum loop downward for a 0/1 (use-each-once) knapsack. */
