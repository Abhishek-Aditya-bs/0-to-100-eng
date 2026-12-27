/*
Problem 02: Best Time to Buy And Sell Stock  [Sliding Window | Easy]
LeetCode: 121 - https://leetcode.com/problems/best-time-to-buy-and-sell-stock/

--- PROBLEM STATEMENT ---
You are given an array prices where prices[i] is the price of a given stock on
the i-th day. You want to maximize your profit by choosing a single day to buy
one stock and a different day in the FUTURE to sell that stock. Return the
maximum profit you can achieve. If no profit is possible, return 0.

Key constraints:
  - 1 <= prices.length <= 10^5
  - 0 <= prices[i] <= 10^4

Example:
  Input:  prices = [7,1,5,3,6,4]
  Output: 5   (buy at price 1 on day 2, sell at price 6 on day 5: 6 - 1 = 5)

  Input:  prices = [7,6,4,3,1]
  Output: 0   (prices only fall, so the best move is not to trade)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every pair of days (i, j) with i < j, treating i as the buy day and j as the
sell day, and track the maximum of prices[j] - prices[i]. This examines all
possible buy/sell combinations and is correct, but the nested loop is O(n^2)
time and O(1) space, which is too slow for the 10^5 input size.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sliding-window / two-pointer mindset: a left pointer marks the cheapest buy
day seen so far and a right pointer scans forward as the sell day. Walk through
the prices once tracking the minimum price seen to the left of the current day.
At each day, the best profit if I sell today is price[today] - minSoFar; keep the
running maximum of that. If the current price drops below minSoFar, slide the buy
pointer there (it becomes the new cheapest buy). This is O(n) time, O(1) space.
*/

class BestTimeToBuyAndSellStock {

    public int maxProfit(int[] prices) {
        int minPrice = Integer.MAX_VALUE; // cheapest buy price seen so far (window's left)
        int maxProfit = 0;                // best profit found so far

        for (int price : prices) {
            if (price < minPrice) {
                // Found a cheaper buy day -> slide the buy pointer here.
                minPrice = price;
            } else if (price - minPrice > maxProfit) {
                // Selling today beats our previous best; record it.
                maxProfit = price - minPrice;
            }
        }
        return maxProfit;
    }

    public static void main(String[] args) {
        BestTimeToBuyAndSellStock sol = new BestTimeToBuyAndSellStock();

        System.out.println(sol.maxProfit(new int[]{7, 1, 5, 3, 6, 4})); // 5
        System.out.println(sol.maxProfit(new int[]{7, 6, 4, 3, 1}));    // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Must buy before selling, so track min ONLY to the left. Return 0 (not negative)
   when prices monotonically decrease. Initialize minPrice to MAX_VALUE so day 0 sets the baseline. */
