/*
Problem 25: Maximum Sum of Distinct Subarrays With Length K  [Sliding Window | Medium]
LeetCode: 2461 - https://leetcode.com/problems/maximum-sum-of-distinct-subarrays-with-length-k/

--- PROBLEM STATEMENT ---
You are given an integer array nums and an integer k. Find the maximum subarray sum of all the
subarrays of nums that meet the following conditions: the length of the subarray is k, and all
the elements of the subarray are distinct. Return the maximum subarray sum of all such subarrays;
if no subarray meets the conditions, return 0.

Constraints: 1 <= k <= nums.length <= 10^5, 1 <= nums[i] <= 10^5.

Example:
  Input: nums = [1,5,4,2,9,9,9], k = 3
  Output: 15
  Explanation: Subarrays of length 3 with distinct elements: [1,5,4]=10, [5,4,2]=11, [4,2,9]=15,
  [2,9,9] invalid, [9,9,9] invalid. Max is 15.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Slide a window of size k across the array. For each window, put its k elements into a set to test
distinctness and sum them up. If all k are distinct, update the best sum. Building a set per window
costs O(k), so total O(n*k) time and O(k) space. Too slow for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a fixed-size window of length k with a running sum and a frequency map of elements inside
it. As the right pointer advances I add nums[right] to the sum and bump its frequency; once the
window exceeds size k I remove the leftmost element from the sum and decrement its frequency
(erasing it when it hits zero). A window is valid (all distinct) exactly when the map's distinct-
key count equals k. Whenever the window is size k and valid, I update the best sum. O(n) time,
O(k) space.
*/

import java.util.HashMap;
import java.util.Map;

class MaximumSumOfDistinctSubarraysWithLengthK {

    public static long maximumSubarraySum(int[] nums, int k) {
        long best = 0, windowSum = 0;
        Map<Integer, Integer> freq = new HashMap<>();   // value -> count inside window
        int left = 0;
        for (int right = 0; right < nums.length; right++) {
            windowSum += nums[right];
            freq.merge(nums[right], 1, Integer::sum);    // add new element
            if (right - left + 1 > k) {                  // window too big -> evict leftmost
                windowSum -= nums[left];
                if (freq.merge(nums[left], -1, Integer::sum) == 0) freq.remove(nums[left]);
                left++;
            }
            // valid only when exactly k elements and all distinct (distinct keys == k)
            if (right - left + 1 == k && freq.size() == k) {
                best = Math.max(best, windowSum);
            }
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(maximumSubarraySum(new int[]{1, 5, 4, 2, 9, 9, 9}, 3)); // expect 15
        System.out.println(maximumSubarraySum(new int[]{4, 4, 4}, 3));              // expect 0
    }
}

/* COMPLEXITY: Time O(n), Space O(k).
   TIPS/GOTCHAS: Use long for the sum (up to 10^5 elements * 10^5). Distinctness check is simply
   freq.size() == k since duplicates collapse keys. */
