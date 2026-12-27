/*
Problem 10: Maximum Product Subarray  [1-D Dynamic Programming | Medium]
LeetCode: 152 - https://leetcode.com/problems/maximum-product-subarray/

--- PROBLEM STATEMENT ---
Given an integer array nums, find a contiguous non-empty subarray that has the largest
product, and return that product. The answer is guaranteed to fit in a 32-bit integer.
Constraints: 1 <= nums.length <= 2*10^4; -10 <= nums[i] <= 10; product of any prefix
fits in a 32-bit integer.

Example:
  Input:  nums = [2,3,-2,4]
  Output: 6      (subarray [2,3] has the largest product)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach considers every contiguous subarray (O(n^2) of them) and multiplies its
elements, tracking the maximum product seen. Computing each product fresh is O(n), giving
O(n^3); reusing a running product per start index brings it to O(n^2). Still quadratic and
unnecessary, since negatives interact in a way we can track incrementally.

--- OPTIMAL (how I'd explain it in an interview) ---
The twist over max-sum (Kadane) is that a negative number flips a large negative into a
large positive, so I track BOTH the running maximum and running minimum product ending at
each index. At each element, the new candidates are {nums[i], maxSoFar*nums[i],
minSoFar*nums[i]}; the new max is the largest and the new min is the smallest of those.
When nums[i] is negative, swapping max/min naturally happens via these candidates. Keep a
global best. O(n) time, O(1) space.
*/

class MaximumProductSubarray {

    public int maxProduct(int[] nums) {
        int result = nums[0];
        int curMax = nums[0]; // max product of a subarray ending at current index
        int curMin = nums[0]; // min product ending here (could become max if * negative)
        for (int i = 1; i < nums.length; i++) {
            int n = nums[i];
            // Candidates: extend max, extend min, or restart at n.
            int tmpMax = Math.max(n, Math.max(curMax * n, curMin * n));
            curMin = Math.min(n, Math.min(curMax * n, curMin * n));
            curMax = tmpMax; // use saved value since curMin update needs old curMax
            result = Math.max(result, curMax);
        }
        return result;
    }

    public static void main(String[] args) {
        MaximumProductSubarray s = new MaximumProductSubarray();
        System.out.println(s.maxProduct(new int[]{2, 3, -2, 4}));  // 6
        System.out.println(s.maxProduct(new int[]{-2, 0, -1}));    // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Must track curMin too because a negative * curMin can become the new max.
   Compute tmpMax BEFORE overwriting curMin so curMin uses the old curMax (classic bug). */
