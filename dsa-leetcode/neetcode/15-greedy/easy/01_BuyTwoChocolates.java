/*
Problem 01: Buy Two Chocolates  [Greedy | Easy]
LeetCode: 2706 - https://leetcode.com/problems/buy-two-chocolates/

--- PROBLEM STATEMENT ---
You are given an integer array `prices` (prices of chocolates) and an integer `money`
(your starting money). You must buy EXACTLY two chocolates such that you still have a
non-negative amount of money left over, while minimizing the sum of the two chosen prices.
Return the leftover money after buying the two cheapest chocolates. If you cannot buy two
chocolates without going into debt, return `money` unchanged.
Constraints: 2 <= prices.length <= 50, 1 <= prices[i] <= 100, 1 <= money <= 100.
Example: Input prices = [1,2,2], money = 3 -> Output 0  (buy 1 and 2, leftover 3-3 = 0).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every unordered pair (i, j) with i < j, compute prices[i] + prices[j], and track the
minimum sum across all pairs. That double loop is O(n^2) time and O(1) space. After finding
the minimum pair sum, compare it against money and return money - minSum if affordable,
otherwise money. It works for the small constraints but does far more work than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
To minimize the sum of two chosen prices I only ever want the two smallest prices in the
array; their order does not matter. So I do a single linear scan tracking the smallest and
second-smallest values (min1 <= min2). The cheapest possible purchase is min1 + min2. If
that cost is within budget I return money - cost, otherwise I return money unchanged. This
is O(n) time, O(1) space, and avoids sorting entirely.
*/

class BuyTwoChocolates {
    static int buyChoco(int[] prices, int money) {
        int min1 = Integer.MAX_VALUE; // smallest price seen
        int min2 = Integer.MAX_VALUE; // second-smallest price seen
        for (int p : prices) {
            if (p < min1) {            // new smallest -> old smallest becomes second
                min2 = min1;
                min1 = p;
            } else if (p < min2) {     // not smallest but beats second-smallest
                min2 = p;
            }
        }
        int cost = min1 + min2;        // cheapest way to buy exactly two chocolates
        return cost <= money ? money - cost : money; // must stay non-negative
    }

    public static void main(String[] args) {
        System.out.println(buyChoco(new int[]{1, 2, 2}, 3)); // 0
        System.out.println(buyChoco(new int[]{3, 2, 3}, 3)); // 3 (cannot afford)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Track two minima in one pass instead of sorting; if cost > money you must
   return the ORIGINAL money (leftover must be non-negative), not a negative number. */
