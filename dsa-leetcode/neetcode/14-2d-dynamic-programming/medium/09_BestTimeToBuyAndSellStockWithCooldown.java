/*
Problem 09: Best Time to Buy And Sell Stock With Cooldown  [2-D Dynamic Programming | Medium]
LeetCode: 309 - https://leetcode.com/problems/best-time-to-buy-and-sell-stock-with-cooldown/

--- PROBLEM STATEMENT ---
Given an array prices where prices[i] is the stock price on day i, maximize profit with as many
transactions as you like (buy then sell), with two rules: you can hold at most one share at a
time, and after you SELL you must COOLDOWN one full day before buying again.
Constraints: 1 <= prices.length <= 5000; 0 <= prices[i] <= 1000.

Example:
  Input: prices = [1,2,3,0,2]
  Output: 3   (buy@1, sell@3, cooldown, buy@0, sell@2 -> profit 2 + 1 = 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse day by day with a flag for whether you currently hold a share: when not holding you may
buy or skip; when holding you may sell (then jump two days ahead for cooldown) or skip. Each day
branches in two, giving roughly O(2^n) time and O(n) recursion depth. The same (day, holding)
states recur constantly, making the unmemoized version exponential and too slow at n = 5000.

--- OPTIMAL (how I'd explain it in an interview) ---
Track three running states by day: HOLD (own a share), SOLD (just sold today, so tomorrow is a
forced cooldown), and REST (idle and free to buy). Transitions: hold = max(prev hold, rest - price);
sold = hold + price; rest = max(prev rest, prev sold). The cooldown is enforced because you can
only enter HOLD from REST, and REST is only reachable the day after SOLD. Since each state needs
only yesterday's values, this is O(n) time and O(1) space.
*/

class BestTimeToBuyAndSellStockWithCooldown {
    public int maxProfit(int[] prices) {
        // hold: max profit while currently holding a share
        // sold: max profit having sold today (cooldown tomorrow)
        // rest: max profit while idle and free to buy
        int hold = Integer.MIN_VALUE, sold = 0, rest = 0;

        for (int price : prices) {
            int prevSold = sold;
            sold = hold + price;                       // sell the share we held
            hold = Math.max(hold, rest - price);       // keep holding, or buy from a rest day
            rest = Math.max(rest, prevSold);           // stay idle, or arrive here after a sale (cooldown done)
        }
        // End either idle or having just sold; holding to the end is never optimal.
        return Math.max(sold, rest);
    }

    public static void main(String[] args) {
        BestTimeToBuyAndSellStockWithCooldown sol = new BestTimeToBuyAndSellStockWithCooldown();
        System.out.println(sol.maxProfit(new int[]{1,2,3,0,2})); // 3
        System.out.println(sol.maxProfit(new int[]{1}));         // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Capture prevSold before overwriting sold this iteration. 'rest' can only inherit
   yesterday's 'sold', which is exactly what enforces the one-day cooldown after each sale. */
