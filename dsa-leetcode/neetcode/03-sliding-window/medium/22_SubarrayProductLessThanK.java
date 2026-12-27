/*
Problem 22: Subarray Product Less Than K  [Sliding Window | Medium]
LeetCode: 713 - https://leetcode.com/problems/subarray-product-less-than-k/

--- PROBLEM STATEMENT ---
Given an array of positive integers nums and an integer k, return the number of contiguous
subarrays where the product of all the elements in the subarray is strictly less than k.

Constraints: 1 <= nums.length <= 3*10^4, 1 <= nums[i] <= 1000, 0 <= k <= 10^6.

Example:
  Input: nums = [10,5,2,6], k = 100
  Output: 8
  Explanation: The 8 subarrays with product < 100 are:
  [10], [5], [2], [6], [10,5], [5,2], [2,6], [5,2,6]. Note [10,5,2] has product 100 (not < 100).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every starting index and extend the subarray to the right, multiplying elements into a
running product. Each time the running product stays below k, count that subarray; once it
reaches k we stop extending from that start (since all values are positive, the product only
grows). This is O(n^2) time, O(1) space — too slow for n = 30000.

--- OPTIMAL (how I'd explain it in an interview) ---
Because every element is a positive integer, the product is monotonic: growing the window can
only increase it. I keep a sliding window with a running product. I expand right, multiplying
in nums[right]; while the product is >= k I shrink from the left, dividing out nums[left]. For
each right, all subarrays ending at right with start in [left, right] are valid, contributing
(right - left + 1). Edge case: if k <= 1 the answer is 0 since products of positive ints are >= 1.
O(n) time, O(1) space.
*/

class SubarrayProductLessThanK {

    public static int numSubarrayProductLessThanK(int[] nums, int k) {
        if (k <= 1) return 0;          // no positive-int product can be < 1
        int left = 0, product = 1, count = 0;
        for (int right = 0; right < nums.length; right++) {
            product *= nums[right];                 // expand window
            while (product >= k) {                  // shrink until product < k
                product /= nums[left];
                left++;
            }
            count += right - left + 1;  // # of valid subarrays ending at right
        }
        return count;
    }

    public static void main(String[] args) {
        System.out.println(numSubarrayProductLessThanK(new int[]{10, 5, 2, 6}, 100)); // expect 8
        System.out.println(numSubarrayProductLessThanK(new int[]{1, 2, 3}, 0));        // expect 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Monotonic-window only works because all elements are positive. Guard k <= 1
   up front to avoid dividing by zero when shrinking. */
