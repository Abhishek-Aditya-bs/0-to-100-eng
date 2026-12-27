/*
Problem 07: Online Stock Span  [Stack | Medium]
LeetCode: 901 - https://leetcode.com/problems/online-stock-span/

--- PROBLEM STATEMENT ---
Design an algorithm that collects daily price quotes for a stock and returns the
"span" of the stock's price for the current day. The span of the price on a given day
is the maximum number of consecutive days (ending on that day, going backward) for
which the price was less than or equal to the current day's price.
Implement the StockSpanner class:
  - StockSpanner()      initializes the object.
  - int next(int price) returns the span of the stock's price given today's price.
Constraints: 1 <= price <= 10^5; at most 10^4 calls to next.

Example:
  Input:  next(100), next(80), next(60), next(70), next(60), next(75), next(85)
  Output: 1, 1, 1, 2, 1, 4, 6
  (For price 75: days 60,70,60,75 are all <= 75 -> span 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store every price seen so far in a list. On each next(price) call, walk backward
through the stored prices counting consecutive days whose price is <= the current
price, stopping at the first higher price. A single call can be O(n) and across n
calls this is O(n^2) time with O(n) space for the history.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a monotonic decreasing stack of (price, span) pairs. When a new price arrives,
its span starts at 1, then we repeatedly pop every entry on top whose price is <=
the current price, adding that entry's already-computed span into the current span.
This "telescopes" past runs we previously summarized, so we never re-scan individual
days. Push the (price, accumulatedSpan) pair and return the span. Amortized O(1) per
call (each price pushed/popped once), O(n) total time and space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class OnlineStockSpan {

    // each stack entry is {price, span} where span already aggregates the days it absorbed
    private final Deque<int[]> stack = new ArrayDeque<>();

    public OnlineStockSpan() {
        // stack starts empty
    }

    public int next(int price) {
        int span = 1; // today itself always counts
        // absorb all previous days whose price is <= today's price
        while (!stack.isEmpty() && stack.peek()[0] <= price) {
            span += stack.pop()[1]; // add the popped entry's pre-computed span
        }
        stack.push(new int[]{price, span}); // record today with its total span
        return span;
    }

    public static void main(String[] args) {
        OnlineStockSpan s = new OnlineStockSpan();
        int[] prices = {100, 80, 60, 70, 60, 75, 85};
        StringBuilder out = new StringBuilder();
        for (int p : prices) out.append(s.next(p)).append(' ');
        System.out.println(out.toString().trim()); // 1 1 1 2 1 4 6
    }
}

/* COMPLEXITY: Time amortized O(1) per next (O(n) total), Space O(n).
   TIPS/GOTCHAS: Use '<=' so equal prices are included in the span; storing the
   aggregated span lets you skip already-counted days instead of re-scanning history. */
