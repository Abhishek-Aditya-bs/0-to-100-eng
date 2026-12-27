/*
Problem 55: Number of Zero-Filled Subarrays  [Arrays & Hashing | Medium]
LeetCode: 2348 - https://leetcode.com/problems/number-of-zero-filled-subarrays/

--- PROBLEM STATEMENT ---
Given an integer array nums, return the number of subarrays filled with 0.
A subarray is a contiguous non-empty sequence of elements.

Constraints:
  1 <= nums.length <= 10^5
  -10^9 <= nums[i] <= 10^9

Example:
  Input:  nums = [1, 3, 0, 0, 2, 0, 0, 4]
  Output: 6
  (Two runs of zeros of length 2 each; each run of length L contributes
   L*(L+1)/2 = 3 subarrays, so 3 + 3 = 6.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subarray (start, end) pair and check whether all of its elements
are zero, counting the ones that are. There are O(n^2) subarrays and validating
each can add another factor, so this is O(n^2) or worse and too slow for n up to
1e5. The inefficiency is rechecking overlapping ranges of zeros repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
A maximal run of consecutive zeros of length L contains exactly L*(L+1)/2
all-zero subarrays. So scan once, maintain a counter of the current consecutive
zero streak: on a zero, increment the streak and add the streak length to the
answer (each new zero extends 'streak' subarrays ending here); on a non-zero,
reset the streak to 0. This computes the same L*(L+1)/2 totals incrementally in
O(n) time, O(1) space. Use long for the answer to avoid overflow.
*/

class NumberOfZeroFilledSubarrays {

    public long zeroFilledSubarray(int[] nums) {
        long count = 0;     // total zero-filled subarrays (can exceed int range)
        long streak = 0;    // length of current consecutive run of zeros
        for (int x : nums) {
            if (x == 0) {
                streak++;        // extend the zero run
                count += streak; // 'streak' new subarrays end at this position
            } else {
                streak = 0;      // run broken; reset
            }
        }
        return count;
    }

    public static void main(String[] args) {
        NumberOfZeroFilledSubarrays sol = new NumberOfZeroFilledSubarrays();
        System.out.println(sol.zeroFilledSubarray(new int[]{1, 3, 0, 0, 2, 0, 0, 4})); // 6
        System.out.println(sol.zeroFilledSubarray(new int[]{0, 0, 0, 2, 0, 0}));       // 9
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: A run of L zeros gives L*(L+1)/2 subarrays; adding the running streak each step yields this incrementally. Return long - the count overflows int for long zero runs. */
