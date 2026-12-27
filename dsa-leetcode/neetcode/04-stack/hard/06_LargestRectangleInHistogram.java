/*
Problem 06: Largest Rectangle In Histogram  [Stack | Hard]
LeetCode: 84 - https://leetcode.com/problems/largest-rectangle-in-histogram/

--- PROBLEM STATEMENT ---
Given an array heights representing the heights of bars in a histogram where each bar has
width 1, return the area of the largest rectangle that can be formed within the histogram.
Constraints: 1 <= heights.length <= 10^5, 0 <= heights[i] <= 10^4.

Example:
  Input:  heights = [2,1,5,6,2,3]
  Output: 10
  The bars of height 5 and 6 form a rectangle of height 5 and width 2 = 10.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each bar i, treat heights[i] as the rectangle's height and expand left and right while
bars are at least as tall as heights[i]; the area is heights[i] * width. Take the max over all
bars. Finding the span for each bar is O(n), so the whole thing is O(n^2) time, O(1) space.
Correct but too slow for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a monotonic increasing stack of bar indices. As I sweep left to right, when the current bar
is shorter than the bar on the stack top, that popped bar can no longer extend right, so I
finalize its rectangle: its height is heights[popped], and its width spans from the new top+1 up
to the current index (so width = i - stack.peek() - 1, or i if the stack is empty). I keep the
running max area. Appending a sentinel height 0 at the end flushes everything. Each bar is pushed
and popped once, giving O(n) time and O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class LargestRectangleInHistogram {

    public int largestRectangleArea(int[] heights) {
        int n = heights.length;
        Deque<Integer> stack = new ArrayDeque<>(); // indices, heights increasing bottom->top
        int maxArea = 0;

        // Iterate one past the end; use height 0 as a sentinel to flush the stack.
        for (int i = 0; i <= n; i++) {
            int curHeight = (i == n) ? 0 : heights[i];

            // While current bar is shorter than the stack-top bar, finalize that bar's rectangle.
            while (!stack.isEmpty() && curHeight < heights[stack.peek()]) {
                int height = heights[stack.pop()];          // height of the rectangle
                // Width: from the bar just left of the new top, up to i (exclusive).
                int width = stack.isEmpty() ? i : i - stack.peek() - 1;
                maxArea = Math.max(maxArea, height * width);
            }
            stack.push(i);
        }
        return maxArea;
    }

    public static void main(String[] args) {
        LargestRectangleInHistogram s = new LargestRectangleInHistogram();
        System.out.println(s.largestRectangleArea(new int[]{2, 1, 5, 6, 2, 3})); // 10
        System.out.println(s.largestRectangleArea(new int[]{2, 4}));             // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: The width formula uses stack.peek() (the new top after popping), NOT the popped
   index. The sentinel 0 at i == n is what guarantees every remaining bar gets finalized. */
