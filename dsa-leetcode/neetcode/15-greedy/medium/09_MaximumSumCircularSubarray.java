/*
Problem 09: Maximum Sum Circular Subarray  [Greedy | Medium]
LeetCode: 918 - https://leetcode.com/problems/maximum-sum-circular-subarray/

--- PROBLEM STATEMENT ---
Given a CIRCULAR integer array nums of length n, return the maximum possible sum of a
non-empty subarray. Circular means the end connects to the start, so a subarray may wrap
(e.g. indices n-1, 0, 1). Each element may be used at most once in a subarray.
Constraints: 1 <= n <= 3*10^4, -3*10^4 <= nums[i] <= 3*10^4.
Example:
  Input:  nums = [5,-3,5]
  Output: 10   (wrap-around subarray [5,5] using indices 2 and 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every starting index and every length up to n, walking circularly (index modulo n) and
summing, while tracking the maximum. There are O(n) starts and O(n) lengths, so O(n^2) time
and O(1) space. With n up to 3*10^4 the quadratic approach is slow and clumsy to reason about
for the wrap-around case.

--- OPTIMAL (how I'd explain it in an interview) ---
A circular max subarray is either NON-wrapping or WRAPPING. The non-wrapping best is plain
Kadane maximum (maxSub). A wrapping subarray equals total - (some middle non-wrapping
subarray), so it is maximized by removing the MINIMUM subarray: total - minSub. The answer is
max(maxSub, total - minSub). Special case: if every element is negative, total - minSub
equals 0 (we'd remove everything), which is invalid because the subarray must be non-empty;
in that case just return maxSub. One O(n) pass running Kadane for both max and min.
*/

class MaximumSumCircularSubarray {

    public int maxSubarraySumCircular(int[] nums) {
        int total = 0;
        int curMax = 0, maxSum = nums[0];   // Kadane for maximum subarray
        int curMin = 0, minSum = nums[0];   // Kadane for minimum subarray
        for (int x : nums) {
            total += x;
            curMax = Math.max(x, curMax + x);
            maxSum = Math.max(maxSum, curMax);
            curMin = Math.min(x, curMin + x);
            minSum = Math.min(minSum, curMin);
        }
        // If maxSum < 0 all elements are negative -> the wrap case would be empty; return maxSum.
        if (maxSum < 0) return maxSum;
        // Otherwise best is either non-wrapping (maxSum) or wrapping (total - minSum).
        return Math.max(maxSum, total - minSum);
    }

    public static void main(String[] args) {
        MaximumSumCircularSubarray sol = new MaximumSumCircularSubarray();
        System.out.println(sol.maxSubarraySumCircular(new int[]{5, -3, 5}));     // 10
        System.out.println(sol.maxSubarraySumCircular(new int[]{-3, -2, -3}));   // -2 (all negative)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: answer = max(maxSub, total - minSub). MUST special-case all-negative arrays
   (maxSum < 0) or the wrap formula returns an invalid empty subarray sum of 0. */
