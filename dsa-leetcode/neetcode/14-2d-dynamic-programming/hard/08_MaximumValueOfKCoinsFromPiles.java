/*
Problem 08: Maximum Value of K Coins From Piles  [2-D Dynamic Programming | Hard]
LeetCode: 2218 - https://leetcode.com/problems/maximum-value-of-k-coins-from-piles/

--- PROBLEM STATEMENT ---
There are n piles of coins on a table, each pile a stack given top-to-bottom. In one move you can
take the top coin of any pile and add it to your wallet; to take a coin you must have already taken
all coins above it in that pile. Given the piles and an integer k, return the maximum total value
of coins you can have after exactly k moves.
Constraints: n == piles.length; 1 <= n <= 1000; 1 <= piles[i][j] <= 10^5;
1 <= k <= sum(piles[i].length) <= 2000.

Example:
  Input:  piles = [[1,100,3],[7,8,9]], k = 2
  Output: 101  (take top two of pile 0: 1 + 100 = 101.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse over piles deciding, for each pile, how many of its top coins (0..pileSize) to take, and
branch on every split of the remaining budget across piles. The number of ways to distribute k
picks across n piles is combinatorial, so plain recursion without caching is exponential. It also
recomputes the same (pile index, coins remaining) state repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a grouped/bounded knapsack: each pile is a group from which you take a contiguous prefix
of size 0..min(pileSize, budget), and a prefix of size t has value = prefix-sum of the top t coins.
Define dp[j] = best value using the piles processed so far with exactly j total coins taken. For
each pile I iterate j from k down to 0 and, for each prefix length t, combine dp[j - t] + prefixSum.
Precomputing prefix sums per pile keeps it tight. Total work is bounded by O(k * sum(pileSizes)).

*/

import java.util.List;
import java.util.Arrays;

class MaximumValueOfKCoinsFromPiles {
    public int maxValueOfCoins(List<List<Integer>> piles, int k) {
        // dp[j] = max value taking exactly j coins from the piles considered so far
        int[] dp = new int[k + 1];
        for (List<Integer> pile : piles) {
            int size = pile.size();
            // prefix[t] = value of taking the top t coins from this pile
            int[] prefix = new int[size + 1];
            for (int t = 1; t <= size; t++) prefix[t] = prefix[t - 1] + pile.get(t - 1);

            // bounded-knapsack update: iterate total budget j from high to low
            for (int j = k; j >= 0; j--) {
                // try taking t coins from this pile (t from 1..min(size, j))
                for (int t = 1; t <= Math.min(size, j); t++) {
                    dp[j] = Math.max(dp[j], dp[j - t] + prefix[t]);
                }
                // t == 0 (take none) leaves dp[j] unchanged, already covered
            }
        }
        return dp[k];
    }

    public static void main(String[] args) {
        MaximumValueOfKCoinsFromPiles s = new MaximumValueOfKCoinsFromPiles();
        System.out.println(s.maxValueOfCoins(
                Arrays.asList(Arrays.asList(1, 100, 3), Arrays.asList(7, 8, 9)), 2)); // 101
        System.out.println(s.maxValueOfCoins(
                Arrays.asList(Arrays.asList(100), Arrays.asList(100), Arrays.asList(100),
                        Arrays.asList(100), Arrays.asList(100), Arrays.asList(100),
                        Arrays.asList(1, 1, 1, 1, 1, 1, 700)), 7)); // 706
    }
}

/* COMPLEXITY: Time O(k * total_coins) overall, Space O(k).
   TIPS/GOTCHAS: This is grouped knapsack where each "item" is a prefix of a pile. Iterate the budget
   j from high to low to avoid reusing the same pile twice; precompute per-pile prefix sums. */
