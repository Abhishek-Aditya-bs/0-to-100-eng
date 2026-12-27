/*
Problem 11: Profitable Schemes  [2-D Dynamic Programming | Hard]
LeetCode: 879 - https://leetcode.com/problems/profitable-schemes/

--- PROBLEM STATEMENT ---
There is a group of n members, and a list of crimes. The i-th crime generates a profit
of profit[i] and requires group[i] members to participate. If a member participates in
one crime, they can't participate in another crime. Any subset of crimes (a "scheme")
is profitable if it generates at least minProfit profit and uses at most n members.
Return the number of profitable schemes, modulo 1e9 + 7.

Constraints:
- 1 <= n <= 100, 0 <= minProfit <= 100
- 1 <= group.length <= 100, 1 <= group[i] <= 100
- profit.length == group.length, 0 <= profit[i] <= 100

Example:
  Input: n = 5, minProfit = 3, group = [2,2], profit = [2,3]
  Output: 2
  (Either commit crime 1 alone, or both crimes. Both yield profit >= 3 with <= 5 members.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Each crime is either included or not, so I'd enumerate all 2^k subsets. For each subset
I'd sum the members used and the profit, then count subsets where members <= n and
profit >= minProfit. This is exponential: O(2^k * k) time, infeasible for k up to 100.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a 0/1 knapsack with two dimensions: members used and profit accumulated. I cap
profit at minProfit (anything >= minProfit is "satisfied"). State dp[m][p] = number of
schemes using exactly m members with clamped profit p. For each crime I iterate members
and profit in reverse (0/1 knapsack) and add ways. Answer is sum over m<=n of dp[m][minProfit].
Time O(k * n * minProfit), space O(n * minProfit).
*/

class ProfitableSchemes {
    static final int MOD = 1_000_000_007;

    public int profitableSchemes(int n, int minProfit, int[] group, int[] profit) {
        // dp[m][p] = number of schemes using EXACTLY m members with clamped profit p
        int[][] dp = new int[n + 1][minProfit + 1];
        dp[0][0] = 1; // single base case: empty scheme uses 0 members, profit 0

        for (int i = 0; i < group.length; i++) {
            int g = group[i], pr = profit[i];
            // 0/1 knapsack: iterate members descending so each crime is used at most once
            for (int m = n; m >= g; m--) {
                for (int p = minProfit; p >= 0; p--) {
                    // clamp profit: anything above minProfit collapses to minProfit
                    int prevP = Math.max(0, p - pr);
                    dp[m][p] = (dp[m][p] + dp[m - g][prevP]) % MOD;
                }
            }
        }

        // sum schemes over every exact member count m<=n that reached minProfit
        int ans = 0;
        for (int m = 0; m <= n; m++) ans = (ans + dp[m][minProfit]) % MOD;
        return ans;
    }

    public static void main(String[] args) {
        ProfitableSchemes s = new ProfitableSchemes();
        System.out.println(s.profitableSchemes(5, 3, new int[]{2, 2}, new int[]{2, 3})); // 2
        System.out.println(s.profitableSchemes(10, 5, new int[]{2, 3, 5}, new int[]{6, 7, 8})); // 7
    }
}

/* COMPLEXITY: Time O(k * n * minProfit), Space O(n * minProfit).
   TIPS/GOTCHAS: Clamp profit to minProfit so the state stays bounded; iterate the
   members dimension in reverse for true 0/1 (each crime at most once). */
