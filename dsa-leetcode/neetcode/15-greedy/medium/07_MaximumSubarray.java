/*
Problem 07: Maximum Subarray  [Greedy | Medium]
LeetCode: 53 - https://leetcode.com/problems/maximum-subarray/

--- PROBLEM STATEMENT ---
Given an integer array nums, find the contiguous subarray (containing at least one number)
with the largest sum, and return that sum.
Constraints: 1 <= nums.length <= 10^5, -10^4 <= nums[i] <= 10^4.
Example:
  Input:  nums = [-2,1,-3,4,-1,2,1,-5,4]
  Output: 6   (subarray [4,-1,2,1])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every pair of start/end indices, sum that subarray, and track the maximum. Even with
a running inner sum (so you don't recompute from scratch), there are O(n^2) subarrays, giving
O(n^2) time and O(1) space. For n up to 10^5 the quadratic work is too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Kadane's algorithm, a greedy/DP one-pass scan. Maintain `cur`, the best subarray sum that
ENDS at the current index. At each element either extend the previous subarray (cur + x) or
start fresh at x, whichever is larger: cur = max(x, cur + x). The greedy insight is that a
negative running prefix can never help a future subarray, so we drop it. Track the global
maximum across all positions. This is a single O(n) pass with O(1) space.
*/

class MaximumSubarray {

    public int maxSubArray(int[] nums) {
        int cur = nums[0];   // best sum of a subarray ending at the current index
        int best = nums[0];  // best sum seen anywhere so far
        for (int i = 1; i < nums.length; i++) {
            // Either extend the running subarray or restart at nums[i].
            cur = Math.max(nums[i], cur + nums[i]);
            best = Math.max(best, cur);
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumSubarray sol = new MaximumSubarray();
        System.out.println(sol.maxSubArray(new int[]{-2, 1, -3, 4, -1, 2, 1, -5, 4})); // 6
        System.out.println(sol.maxSubArray(new int[]{-3, -1, -2}));                     // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Initialize both vars to nums[0] (subarray must be non-empty) so all-negative
   inputs return the largest single element. Greedy: drop a negative prefix by restarting. */
