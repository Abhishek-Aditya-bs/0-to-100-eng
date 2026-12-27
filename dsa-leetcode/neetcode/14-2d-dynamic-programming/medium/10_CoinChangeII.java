/*
Problem 10: Coin Change II  [2-D Dynamic Programming | Medium]
LeetCode: 518 - https://leetcode.com/problems/coin-change-ii/

--- PROBLEM STATEMENT ---
Given an integer amount and an array coins of distinct coin denominations (infinite supply of
each), return the number of distinct combinations that make up amount. Order does not matter;
return 0 if it cannot be made. The answer fits in a signed 32-bit integer.
Constraints: 1 <= coins.length <= 300; 1 <= coins[i] <= 5000; 0 <= amount <= 5000.

Example:
  Input: amount = 5, coins = [1,2,5]
  Output: 4   (5; 2+2+1; 2+1+1+1; 1+1+1+1+1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on (coin index, remaining amount): either skip the current coin or use one copy of it
(staying on the same index since supply is unlimited). Summing both branches counts every
combination. Without memoization this re-explores the same (index, remaining) states over and
over, giving exponential time roughly O(2^(amount/min coin)) and O(amount) recursion depth.

--- OPTIMAL (how I'd explain it in an interview) ---
This is an unbounded-knapsack counting problem. I process coins one at a time on a 1-D dp array
where dp[a] = number of ways to form amount a using the coins seen so far. The key to avoid
counting permutations: loop coins in the OUTER loop and amounts in the INNER loop ascending, so
each combination is counted once in a fixed coin order. The update is dp[a] += dp[a - coin].
O(n * amount) time, O(amount) space.
*/

class CoinChangeII {
    public int change(int amount, int[] coins) {
        // dp[a] = number of combinations that sum to a using processed coins.
        int[] dp = new int[amount + 1];
        dp[0] = 1;                                    // one way to make 0: use nothing

        for (int coin : coins) {                      // OUTER: fix coin order -> combinations, not permutations
            for (int a = coin; a <= amount; a++) {    // INNER ascending -> coin reusable (unbounded)
                dp[a] += dp[a - coin];
            }
        }
        return dp[amount];
    }

    public static void main(String[] args) {
        CoinChangeII sol = new CoinChangeII();
        System.out.println(sol.change(5, new int[]{1,2,5})); // 4
        System.out.println(sol.change(3, new int[]{2}));     // 0
    }
}

/* COMPLEXITY: Time O(n * amount), Space O(amount).
   TIPS/GOTCHAS: Coins OUTER, amount INNER counts combinations; swapping the loops would count
   ordered permutations instead. Inner loop ascending allows reusing a coin (unbounded supply). */
