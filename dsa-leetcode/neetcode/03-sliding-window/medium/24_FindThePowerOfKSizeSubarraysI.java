/*
Problem 24: Find the Power of K-Size Subarrays I  [Sliding Window | Medium]
LeetCode: 3254 - https://leetcode.com/problems/find-the-power-of-k-size-subarrays-i/

--- PROBLEM STATEMENT ---
You are given an array of integers nums of length n and a positive integer k. The power of an
array is defined as: its maximum element if all of its elements are consecutive and sorted in
ascending order; otherwise -1. Return an integer array results of size n - k + 1 where
results[i] is the power of nums[i..(i+k-1)].

Constraints: 1 <= n == nums.length <= 500, 1 <= nums[i] <= 10^5, 1 <= k <= n.

Example:
  Input: nums = [1,2,3,4,3,2,5], k = 3
  Output: [3,4,-1,-1,-1]
  Explanation: [1,2,3]->3, [2,3,4]->4, [3,4,3] not consecutive->-1, [4,3,2] not ascending->-1,
  [3,2,5] not consecutive->-1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each of the n-k+1 windows of size k, walk through its elements and check whether each one is
exactly one more than the previous (consecutive ascending). If the whole window passes, the power
is the last (largest) element, else -1. Each window takes O(k), giving O(n*k) time, O(1) extra
space. With n <= 500 this is fine, but we can do better.

--- OPTIMAL (how I'd explain it in an interview) ---
A window is "consecutive ascending" iff every adjacent pair satisfies nums[i+1] == nums[i] + 1.
I precompute a running count of how many consecutive-ascending steps end at each index: if
nums[i] == nums[i-1]+1 the streak grows, else it resets to 1. A window [i, i+k-1] is valid iff
the streak at its right end is at least k; then the power is nums[i+k-1] (the max), else -1. This
is a single pass: O(n) time, O(1) extra space beyond output.
*/

import java.util.Arrays;

class FindThePowerOfKSizeSubarraysI {

    public static int[] resultsArray(int[] nums, int k) {
        int n = nums.length;
        int[] res = new int[n - k + 1];
        // streak = length of consecutive-ascending run ending at current index
        int streak = 1;
        for (int i = 0; i < n; i++) {
            if (i > 0 && nums[i] == nums[i - 1] + 1) streak++; // extends the ascending run
            else if (i > 0) streak = 1;                        // run broken, reset
            // window ending at i starts at i-k+1; it's valid if the run covers all k elements
            if (i >= k - 1) {
                res[i - k + 1] = (streak >= k) ? nums[i] : -1;
            }
        }
        return res;
    }

    public static void main(String[] args) {
        System.out.println(Arrays.toString(resultsArray(new int[]{1, 2, 3, 4, 3, 2, 5}, 3))); // [3,4,-1,-1,-1]
        System.out.println(Arrays.toString(resultsArray(new int[]{3, 2, 3, 2, 3, 2}, 2)));     // [-1,3,-1,3,-1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (output not counted).
   TIPS/GOTCHAS: k=1 windows are always valid (single element), and the streak reset handles the
   "not consecutive" and "not ascending" cases uniformly. */
