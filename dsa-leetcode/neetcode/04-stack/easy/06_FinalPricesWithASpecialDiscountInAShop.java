/*
Problem 06: Final Prices With a Special Discount in a Shop  [Stack | Easy]
LeetCode: 1475 - https://leetcode.com/problems/final-prices-with-a-special-discount-in-a-shop/

--- PROBLEM STATEMENT ---
Given an integer array prices where prices[i] is the price of the i-th item in a shop,
there is a special discount: if you buy the i-th item, you receive a discount equal to
prices[j], where j is the SMALLEST index with j > i and prices[j] <= prices[i]. If no such
j exists, you get no discount. Return an integer array answer where answer[i] is the final
price you pay for the i-th item after applying the discount.

Constraints:
  1 <= prices.length <= 500
  1 <= prices[i] <= 1000

Example:
  Input:  prices = [8,4,6,2,3]
  Output: [4,2,4,2,3]
  Explanation: item0=8 discounted by 4 -> 4; item1=4 discounted by 2 -> 2;
               item2=6 discounted by 2 -> 4; item3=2 has no later <=2 -> 2; item4=3 -> 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each item i, scan forward through j = i+1 .. n-1 and take the first price that is <=
prices[i] as the discount; subtract it (or subtract nothing if none found). Two nested
loops give O(n^2) time and O(n) space for the answer array. Fine for n <= 500 but not the
"stack" insight the problem is testing.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the classic "next smaller-or-equal element to the right" pattern, solved with a
monotonic stack of indices. Iterate left to right; the stack holds indices of items still
waiting for a discount, kept in non-increasing price order. When the current price is <= the
price at the stack's top index, that current item is the discount for the top — pop it and
apply prices[i]. Then push the current index. Unpopped indices keep their full price. O(n).
*/

import java.util.Deque;
import java.util.ArrayDeque;
import java.util.Arrays;

class FinalPricesWithASpecialDiscountInAShop {

    public int[] finalPrices(int[] prices) {
        int n = prices.length;
        int[] answer = prices.clone();          // start with full prices; discount in place
        Deque<Integer> stack = new ArrayDeque<>(); // indices awaiting their discount
        for (int i = 0; i < n; i++) {
            // current price discounts every pending item whose price >= prices[i]
            while (!stack.isEmpty() && prices[stack.peek()] >= prices[i]) {
                int idx = stack.pop();          // this earlier item gets the discount
                answer[idx] = prices[idx] - prices[i];
            }
            stack.push(i);                      // i now waits for its own future discount
        }
        return answer;                          // leftover indices keep full price
    }

    public static void main(String[] args) {
        FinalPricesWithASpecialDiscountInAShop s = new FinalPricesWithASpecialDiscountInAShop();
        System.out.println(Arrays.toString(s.finalPrices(new int[]{8,4,6,2,3}))); // [4,2,4,2,3]
        System.out.println(Arrays.toString(s.finalPrices(new int[]{1,2,3,4,5}))); // [1,2,3,4,5]
        System.out.println(Arrays.toString(s.finalPrices(new int[]{10,1,1,6})));  // [9,0,1,6]
    }
}

/* COMPLEXITY: Time O(n) (each index pushed/popped once), Space O(n).
   TIPS/GOTCHAS: Use ">=" so EQUAL prices also discount (j with prices[j] <= prices[i]). Store indices, not values. */
