/*
Problem 32: Best Time to Buy And Sell Stock II  [Arrays & Hashing | Medium]
LeetCode: 122 - https://leetcode.com/problems/best-time-to-buy-and-sell-stock-ii/

--- PROBLEM STATEMENT ---
You are given an integer array prices where prices[i] is the price of a given stock on the
i-th day. On each day, you may decide to buy and/or sell the stock. You can only hold at
most one share at any time. However, you can buy it then immediately sell it on the same
day. Find and return the maximum profit you can achieve.

Constraints:
- 1 <= prices.length <= 3*10^4
- 0 <= prices[i] <= 10^4

Example:
Input:  prices = [7,1,5,3,6,4]
Output: 7
(Buy on day 2 (price 1), sell on day 3 (price 5) -> profit 4. Buy on day 4 (price 3),
 sell on day 5 (price 6) -> profit 3. Total = 7.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach explores every possible set of buy/sell decisions: at each day you can
buy, sell, or do nothing, and you recurse over all combinations to find the maximum profit.
This branches exponentially or, with memoization on (day, holding-state), becomes a DP of
O(n) states but is still more machinery than needed. The pure brute-force recursion without
memo is O(2^n), which is impractical. It works conceptually but is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: since unlimited transactions are allowed with no fees, the maximum profit is
simply the sum of every upward price movement. Whenever tomorrow's price is higher than
today's, we "capture" that difference as profit — this is equivalent to buying at every
local minimum and selling at every local maximum. So I just add prices[i] - prices[i-1]
whenever it's positive. This greedy sweep runs in a single O(n) pass with O(1) space.
*/

class BestTimeToBuyAndSellStockII {
    public int maxProfit(int[] prices) {
        int profit = 0;
        // capture every positive day-over-day delta; summing them equals the best multi-transaction profit
        for (int i = 1; i < prices.length; i++) {
            if (prices[i] > prices[i - 1]) {
                profit += prices[i] - prices[i - 1]; // ride each rising segment
            }
        }
        return profit;
    }

    public static void main(String[] args) {
        BestTimeToBuyAndSellStockII sol = new BestTimeToBuyAndSellStockII();
        System.out.println(sol.maxProfit(new int[]{7, 1, 5, 3, 6, 4})); // expected 7
        System.out.println(sol.maxProfit(new int[]{1, 2, 3, 4, 5}));    // expected 4 (one long climb)
        System.out.println(sol.maxProfit(new int[]{7, 6, 4, 3, 1}));    // expected 0 (always falling)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Greedy works only because transactions are unlimited and free. Summing
   adjacent gains equals capturing every valley-to-peak run; never add negative deltas. */
