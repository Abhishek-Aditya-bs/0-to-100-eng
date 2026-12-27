/*
Problem 09: Coin Change  [1-D Dynamic Programming | Medium]
LeetCode: 322 - https://leetcode.com/problems/coin-change/

--- PROBLEM STATEMENT ---
You are given an integer array coins (denominations) and an integer amount. Return the
fewest number of coins needed to make up that amount. You may use each coin an unlimited
number of times. If the amount cannot be made from any combination of the coins, return -1.
Constraints: 1 <= coins.length <= 12; 1 <= coins[i] <= 2^31-1; 0 <= amount <= 10^4.

Example:
  Input:  coins = [1,2,5], amount = 11
  Output: 3      (11 = 5 + 5 + 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach recurses on the remaining amount: for each coin, subtract it and recurse,
taking the minimum coin count over all choices down to amount 0. This explores an
exponential tree (branching by the number of coins at every level), O(coins^amount) in the
worst case. The same remaining-amount subproblem is solved many times, so it's far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Bottom-up DP. Let dp[a] = fewest coins to make amount a. Initialize dp[0]=0 and everything
else to "infinity" (amount+1 as a sentinel). For each amount a from 1..amount, try every
coin c <= a: dp[a] = min(dp[a], dp[a-c] + 1). This is unbounded-knapsack style. At the end,
if dp[amount] still equals the sentinel, the amount is unreachable, so return -1. Runs in
O(amount * coins) time and O(amount) space.
*/

class CoinChange {

    public int coinChange(int[] coins, int amount) {
        int sentinel = amount + 1; // larger than any real answer (max coins = amount of 1s)
        int[] dp = new int[amount + 1];
        java.util.Arrays.fill(dp, sentinel);
        dp[0] = 0; // zero coins make amount 0
        for (int a = 1; a <= amount; a++) {
            for (int c : coins) {
                if (c <= a) {
                    // use one coin c, plus best way to make the remainder
                    dp[a] = Math.min(dp[a], dp[a - c] + 1);
                }
            }
        }
        return dp[amount] > amount ? -1 : dp[amount]; // sentinel untouched => impossible
    }

    public static void main(String[] args) {
        CoinChange s = new CoinChange();
        System.out.println(s.coinChange(new int[]{1, 2, 5}, 11)); // 3
        System.out.println(s.coinChange(new int[]{2}, 3));        // -1
    }
}

/* COMPLEXITY: Time O(amount * coins.length), Space O(amount).
   TIPS/GOTCHAS: Use a sentinel of amount+1 (not Integer.MAX_VALUE) to avoid overflow on
   dp[a-c]+1. This counts MINIMUM coins; counting the NUMBER of combinations is a different DP. */
