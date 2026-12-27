/*
Problem 28: Maximum Beauty of an Array After Applying Operation  [Sliding Window | Medium]
LeetCode: 2779 - https://leetcode.com/problems/maximum-beauty-of-an-array-after-applying-operation/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array nums and a non-negative integer k. In one operation you may choose
an index i (not chosen before) and replace nums[i] with any integer in [nums[i]-k, nums[i]+k]. The
beauty of the array is the length of the longest subsequence consisting of equal elements. Return
the maximum possible beauty after applying the operation any number of times (each index at most
once).

Constraints: 1 <= nums.length <= 10^5, 0 <= nums[i], k <= 10^5.

Example:
  Input: nums = [4,6,1,2], k = 2
  Output: 3
  Explanation: Turn index 1 (6) into 4 and index 3 (2) into 4; with nums[0]=4 that gives a
  subsequence of three equal 4's. Maximum beauty is 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Each element can become any value in [nums[i]-k, nums[i]+k]. Two elements can be made equal iff
their intervals overlap, i.e. the larger minus the smaller is <= 2k. So for every candidate target
value, count how many intervals contain it. Trying many targets against all intervals is roughly
O(n^2) (or O(n * range)) time, which is too slow for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Since subsequence order doesn't matter, sort nums. Two values a <= b can be unified iff b - a <= 2k
(their +/-k intervals overlap). After sorting, I slide a window where the window is valid as long as
nums[right] - nums[left] <= 2k; whenever it exceeds 2k I advance left. The largest valid window size
is the maximum number of elements that can all be made equal, which is the answer. O(n log n) for
the sort plus O(n) for the window.
*/

import java.util.Arrays;

class MaximumBeautyOfAnArrayAfterApplyingOperation {

    public static int maximumBeauty(int[] nums, int k) {
        Arrays.sort(nums);                  // order doesn't matter for subsequences
        int left = 0, best = 0;
        for (int right = 0; right < nums.length; right++) {
            // two elements unify iff their values differ by at most 2k
            while (nums[right] - nums[left] > 2L * k) left++;
            best = Math.max(best, right - left + 1);
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(maximumBeauty(new int[]{4, 6, 1, 2}, 2)); // expect 3
        System.out.println(maximumBeauty(new int[]{1, 1, 1, 1}, 10)); // expect 4
    }
}

/* COMPLEXITY: Time O(n log n), Space O(1) extra (in-place sort).
   TIPS/GOTCHAS: The overlap condition is b - a <= 2k (not k) because each interval extends +/-k.
   Sorting is the key enabler; the window then runs in linear time. */
