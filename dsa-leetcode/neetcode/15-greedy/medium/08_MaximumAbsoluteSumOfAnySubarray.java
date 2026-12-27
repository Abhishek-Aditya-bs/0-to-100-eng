/*
Problem 08: Maximum Absolute Sum of Any Subarray  [Greedy | Medium]
LeetCode: 1749 - https://leetcode.com/problems/maximum-absolute-sum-of-any-subarray/

--- PROBLEM STATEMENT ---
You are given an integer array nums. The absolute sum of a subarray [nums_l..nums_r] is
abs(sum of its elements). Return the maximum absolute sum of ANY (possibly empty) subarray.
Note: abs(x) = x if x >= 0 else -x. (An empty subarray has sum 0, so the answer is >= 0.)
Constraints: 1 <= nums.length <= 10^5, -10^4 <= nums[i] <= 10^4.
Example:
  Input:  nums = [1,-3,2,3,-4]
  Output: 5   (subarray [2,3] has sum 5; its absolute value 5 is the max)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subarray with a double loop, maintain its running sum, take the absolute
value, and track the maximum. There are O(n^2) subarrays so this is O(n^2) time and O(1)
space. With n up to 10^5 the quadratic scan is too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
The maximum absolute subarray sum is max(maxSubarraySum, -minSubarraySum): the largest
absolute value is achieved either by the most-positive subarray or the most-negative one.
So run TWO Kadane passes simultaneously in one loop, tracking the running max-ending-here and
min-ending-here, and keep global best of each. The answer is max(globalMax, -globalMin).
Allowing the empty subarray means both can be floored at 0, but with at least one element the
plain Kadane values already cover it. One O(n) pass, O(1) space.
*/

class MaximumAbsoluteSumOfAnySubarray {

    public int maxAbsoluteSum(int[] nums) {
        int curMax = 0, curMin = 0;   // best max-ending-here / min-ending-here (empty allowed -> 0 base)
        int best = 0;                  // running answer
        for (int x : nums) {
            curMax = Math.max(x, curMax + x); // Kadane for maximum sum
            curMin = Math.min(x, curMin + x); // Kadane for minimum sum
            best = Math.max(best, Math.max(curMax, -curMin)); // |max| or |min|
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumAbsoluteSumOfAnySubarray sol = new MaximumAbsoluteSumOfAnySubarray();
        System.out.println(sol.maxAbsoluteSum(new int[]{1, -3, 2, 3, -4})); // 5
        System.out.println(sol.maxAbsoluteSum(new int[]{2, -5, 1, -4, 3, -2})); // 8
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Answer = max(maxSubSum, -minSubSum). Run both Kadane variants in one loop.
   The most negative subarray gives the largest absolute value when negatives dominate. */
