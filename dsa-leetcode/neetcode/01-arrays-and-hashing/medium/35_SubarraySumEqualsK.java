/*
Problem 35: Subarray Sum Equals K  [Arrays & Hashing | Medium]
LeetCode: 560 - https://leetcode.com/problems/subarray-sum-equals-k/

--- PROBLEM STATEMENT ---
Given an array of integers nums and an integer k, return the total number of subarrays
whose sum equals k. A subarray is a contiguous non-empty sequence of elements.

Constraints:
- 1 <= nums.length <= 2*10^4
- -1000 <= nums[i] <= 1000
- -10^7 <= k <= 10^7

Example:
Input:  nums = [1,1,1], k = 2
Output: 2
(Subarrays [1,1] at indices (0,1) and (1,2) each sum to 2.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach considers every subarray: pick a start index, then extend an end index,
accumulating the running sum and incrementing a counter whenever it equals k. With a running
sum you avoid re-summing, but you still examine all O(n^2) subarrays. For n up to 2*10^4
that's around 4*10^8 operations — borderline too slow. It's simple and correct but does not
exploit the relationship between prefix sums.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a subarray sum equals prefixSum[j] - prefixSum[i]. So a subarray ending at j
sums to k exactly when some earlier prefix equals prefixSum[j] - k. I keep a HashMap of how
many times each running prefix sum has occurred (seeded with {0:1} for subarrays starting at
index 0). As I scan, I add to the answer the count of (currentPrefix - k) already seen, then
record the current prefix. This handles negatives correctly and runs in one O(n) pass.
*/

import java.util.*;

class SubarraySumEqualsK {
    public int subarraySum(int[] nums, int k) {
        // prefixCount: how many times each running prefix-sum value has been seen
        Map<Integer, Integer> prefixCount = new HashMap<>();
        prefixCount.put(0, 1); // empty prefix: enables subarrays starting at index 0

        int sum = 0, count = 0;
        for (int num : nums) {
            sum += num;                                  // running prefix sum up to current index
            // any earlier prefix == sum - k closes a subarray summing to k
            count += prefixCount.getOrDefault(sum - k, 0);
            prefixCount.merge(sum, 1, Integer::sum);     // record current prefix
        }
        return count;
    }

    public static void main(String[] args) {
        SubarraySumEqualsK sol = new SubarraySumEqualsK();
        System.out.println(sol.subarraySum(new int[]{1, 1, 1}, 2));     // expected 2
        System.out.println(sol.subarraySum(new int[]{1, 2, 3}, 3));     // expected 2 ([1,2] and [3])
        System.out.println(sol.subarraySum(new int[]{1, -1, 0}, 0));    // expected 3
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Seed the map with {0:1} or you miss subarrays starting at index 0. Works
   with negatives (sliding window would NOT). Look up BEFORE inserting the current prefix. */
