/*
Problem 47: Continuous Subarray Sum  [Arrays & Hashing | Medium]
LeetCode: 523 - https://leetcode.com/problems/continuous-subarray-sum/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return true if nums has a GOOD subarray, otherwise
false. A good subarray is a contiguous subarray of length AT LEAST 2 whose elements sum to a
multiple of k (i.e. the sum equals n*k for some integer n; note 0 is a multiple of every k).
Constraints: 1 <= nums.length <= 10^5; 0 <= nums[i] <= 10^9; 0 <= sum(nums) <= 2^31 - 1;
1 <= k <= 2^31 - 1.
Example: Input nums = [23,2,4,6,7], k = 6  Output true
  The subarray [2,4] has length 2 and sums to 6, a multiple of 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every pair of start/end indices forming a subarray of length >= 2, compute its sum, and
check whether that sum is divisible by k. Using running sums you can do the inner work cheaply, but
enumerating all O(n^2) subarrays is still quadratic and too slow for n = 10^5. The repeated scanning
over every subarray is the bottleneck.

--- OPTIMAL (how I'd explain it in an interview) ---
Use prefix sums modulo k. If two prefix sums have the SAME remainder mod k, the subarray strictly
between those two indices has a sum divisible by k. So scan left to right tracking the running sum
mod k, and store the EARLIEST index at which each remainder first appeared in a hash map. When the
current remainder was seen before and the gap between indices is at least 2, return true. Seed the
map with remainder 0 at index -1 so a prefix that is itself a multiple of k counts. O(n) time.
*/

import java.util.HashMap;
import java.util.Map;

class ContinuousSubarraySum {

    public boolean checkSubarraySum(int[] nums, int k) {
        // remainder (sum mod k) -> earliest index where that remainder occurred
        Map<Integer, Integer> firstIndexOfRemainder = new HashMap<>();
        firstIndexOfRemainder.put(0, -1); // empty prefix before index 0 has remainder 0

        int runningSum = 0;
        for (int i = 0; i < nums.length; i++) {
            runningSum += nums[i];
            int remainder = runningSum % k; // k >= 1, so this is safe

            if (firstIndexOfRemainder.containsKey(remainder)) {
                // Same remainder seen earlier => subarray between them is a multiple of k.
                // Require length >= 2, i.e. the earlier index is at least 2 positions back.
                if (i - firstIndexOfRemainder.get(remainder) >= 2) return true;
            } else {
                // Store only the FIRST occurrence to maximize subarray length potential.
                firstIndexOfRemainder.put(remainder, i);
            }
        }
        return false;
    }

    public static void main(String[] args) {
        ContinuousSubarraySum sol = new ContinuousSubarraySum();

        System.out.println(sol.checkSubarraySum(new int[]{23, 2, 4, 6, 7}, 6)); // true ([2,4])
        System.out.println(sol.checkSubarraySum(new int[]{23, 2, 6, 4, 7}, 13)); // false
        System.out.println(sol.checkSubarraySum(new int[]{0, 0}, 1));            // true ([0,0])
    }
}

/* COMPLEXITY: Time O(n) single pass, Space O(min(n, k)) for the remainder map.
   TIPS/GOTCHAS: Store the FIRST index per remainder and enforce the length->=2 gap; seed remainder 0
   at index -1. Two consecutive zeros sum to 0 which is a multiple of any k, so they return true. */
