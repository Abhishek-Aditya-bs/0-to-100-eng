/*
Problem 06: Daily Temperatures  [Stack | Medium]
LeetCode: 739 - https://leetcode.com/problems/daily-temperatures/

--- PROBLEM STATEMENT ---
Given an array of integers temperatures representing daily temperatures, return an
array answer such that answer[i] is the number of days you have to wait after day i
to get a warmer temperature. If there is no future day that is warmer, set answer[i]
to 0.
Constraints: 1 <= temperatures.length <= 10^5; 30 <= temperatures[i] <= 100.

Example:
  Input:  temperatures = [73,74,75,71,69,72,76,73]
  Output: [1,1,4,2,1,1,0,0]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each day i, scan forward through the later days until you find the first day with
a strictly higher temperature, and record the gap (or 0 if none). This nested scan is
O(n^2) time in the worst case (e.g. strictly decreasing temperatures) and O(1) extra
space beyond the output.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the classic "next greater element" pattern solved with a monotonic
decreasing stack of indices. Iterate left to right keeping a stack of days that are
still waiting for a warmer day. For each new day, while its temperature is greater
than the temperature at the index on top of the stack, that earlier day's answer is
found - pop it and record (currentIndex - poppedIndex). Then push the current index.
Each index is pushed and popped at most once, giving O(n) time and O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class DailyTemperatures {

    public int[] dailyTemperatures(int[] temperatures) {
        int n = temperatures.length;
        int[] answer = new int[n];                 // defaults to 0 (no warmer day)
        Deque<Integer> stack = new ArrayDeque<>();  // indices of days awaiting a warmer day
        for (int i = 0; i < n; i++) {
            // current day is warmer than the day on top -> resolve that day
            while (!stack.isEmpty() && temperatures[i] > temperatures[stack.peek()]) {
                int prev = stack.pop();
                answer[prev] = i - prev;            // days waited until a warmer day
            }
            stack.push(i); // current day now waits for its own warmer day
        }
        // any indices left in the stack never found a warmer day -> stay 0
        return answer;
    }

    public static void main(String[] args) {
        DailyTemperatures s = new DailyTemperatures();
        System.out.println(java.util.Arrays.toString(
                s.dailyTemperatures(new int[]{73,74,75,71,69,72,76,73}))); // [1,1,4,2,1,1,0,0]
        System.out.println(java.util.Arrays.toString(
                s.dailyTemperatures(new int[]{30,40,50,60})));             // [1,1,1,0]
    }
}

/* COMPLEXITY: Time O(n) - monotonic stack, each index pushed/popped once. Space O(n).
   TIPS/GOTCHAS: Store INDICES (not temperatures) so you can compute the day gap; use
   strict '>' so equal temperatures don't count as warmer. */
