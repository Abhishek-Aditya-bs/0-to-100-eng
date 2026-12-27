/*
Problem 15: Longest Subarray With Maximum Bitwise AND  [Bit Manipulation | Medium]
LeetCode: 2419 - https://leetcode.com/problems/longest-subarray-with-maximum-bitwise-and/

--- PROBLEM STATEMENT ---
Given an integer array nums, the bitwise AND of a subarray is the AND of all its elements.
Among all subarrays whose bitwise AND is the MAXIMUM possible value, return the length of the
LONGEST such subarray.
Constraints: 1 <= nums.length <= 10^5, 1 <= nums[i] <= 10^6.
Example: nums = [1,2,3,3,2,2] -> Output 2.
  The maximum element is 3; the max AND value attainable is 3, achieved by the run [3,3] of
  length 2. Any subarray containing a non-3 would lower the AND.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every subarray, compute its AND, track the maximum AND seen and the longest length
achieving it. With nested loops and a running AND that's O(n^2). For n up to 1e5 that's ~1e10
operations — too slow. The trick is realizing what the maximum AND value actually is.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: ANDing more numbers can only keep or DECREASE bits, never increase them. So the
largest possible AND value of any subarray equals the maximum single element of the array
(a length-1 subarray of that max). To get AND == max with longer length, every element in the
subarray must equal max (any smaller value would drop bits). Therefore the answer is the length
of the longest consecutive run of the maximum element. One pass to find max, one pass (or the
same pass) to find the longest run of it. O(n) time, O(1) space.
*/

class LongestSubarrayWithMaximumBitwiseAND {

    public int longestSubarray(int[] nums) {
        // The maximum achievable AND is the maximum element (AND only clears bits).
        int max = 0;
        for (int v : nums) max = Math.max(max, v);

        // Answer = longest consecutive run of that maximum value.
        int best = 0;
        int run = 0;
        for (int v : nums) {
            if (v == max) {
                run++;                       // extend current run of max
                best = Math.max(best, run);
            } else {
                run = 0;                     // run broken
            }
        }
        return best;
    }

    public static void main(String[] args) {
        LongestSubarrayWithMaximumBitwiseAND s = new LongestSubarrayWithMaximumBitwiseAND();
        System.out.println(s.longestSubarray(new int[]{1, 2, 3, 3, 2, 2})); // expected 2
        System.out.println(s.longestSubarray(new int[]{1, 2, 3, 4}));       // expected 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The "maximum AND" is just the max element — recognizing this collapses the
   problem to the longest run of that value. Don't overthink it with subarray AND computations. */
