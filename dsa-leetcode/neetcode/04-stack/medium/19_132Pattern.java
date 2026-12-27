/*
Problem 19: 132 Pattern  [Stack | Medium]
LeetCode: 456 - https://leetcode.com/problems/132-pattern/

--- PROBLEM STATEMENT ---
Given an array of n integers nums, a 132 pattern is a subsequence of three indices
i < j < k such that nums[i] < nums[k] < nums[j]. Return true if there is a 132 pattern in
nums, otherwise return false.
Constraints: n == nums.length; 1 <= n <= 2*10^5; -10^9 <= nums[i] <= 10^9.

Example:
  Input:  nums = [3, 1, 4, 2]
  Output: true
  (Indices 1,2,3 -> values 1,4,2 satisfy 1 < 2 < 4, i.e. nums[i] < nums[k] < nums[j].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive method tries all triples of indices i < j < k and checks the inequality
nums[i] < nums[k] < nums[j]; that is O(n^3) time, O(1) space, hopeless for n = 200k. A
better-but-still-slow idea fixes j, tracks the minimum to its left as the candidate "1",
and scans the right side for a valid "2", which is O(n^2). Both re-scan too much; we need
to remember the best possible "2" (nums[k]) seen so far efficiently.

--- OPTIMAL (how I'd explain it in an interview) ---
Scan from RIGHT to LEFT maintaining a decreasing stack of candidate "3" values (nums[j]),
plus a variable 'third' that holds the best valid "2" — the largest nums[k] that already
had some larger element to its right (so it can play the '2' in '1-3-2'). For each current
value as a potential "1": if it is less than 'third', we found nums[i] < nums[k] < (that
popped nums[j]) → return true. Otherwise, while the stack top is smaller than the current
value, pop it and set 'third' to that popped value (it is now a confirmed valid "2" with a
bigger "3" to its right). Push the current value as a new candidate "3". Time O(n),
space O(n).
*/

import java.util.Deque;
import java.util.ArrayDeque;

class A132Pattern { // class name can't start with a digit; the "132" lives in the filename

    public boolean find132pattern(int[] nums) {
        Deque<Integer> stack = new ArrayDeque<>(); // decreasing stack of candidate "3" (nums[j]) values
        int third = Integer.MIN_VALUE;             // best valid "2" (nums[k]) found so far

        // Iterate right-to-left so elements to the right are already processed.
        for (int i = nums.length - 1; i >= 0; i--) {
            // If current value < 'third', current is the "1": nums[i] < third < (a previous larger).
            if (nums[i] < third) return true;

            // Pop smaller tops; each becomes a confirmed "2" with a bigger "3" to its right.
            while (!stack.isEmpty() && stack.peek() < nums[i]) {
                third = stack.pop();
            }
            stack.push(nums[i]); // current is a new candidate "3"
        }
        return false;
    }

    public static void main(String[] args) {
        A132Pattern sol = new A132Pattern();
        System.out.println(sol.find132pattern(new int[]{1, 2, 3, 4}));  // false
        System.out.println(sol.find132pattern(new int[]{3, 1, 4, 2}));  // true
        System.out.println(sol.find132pattern(new int[]{-1, 3, 2, 0})); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack.
   TIPS/GOTCHAS: Scanning right-to-left is the trick — 'third' is always a value that has a
   strictly larger element to its right. Initialize 'third' to Integer.MIN_VALUE so the
   first comparison can't false-positive. (Class is named A132Pattern; file is 19_132Pattern.java.) */
