/*
Problem 34: Count Strictly Increasing Subarrays  [1-D Dynamic Programming | Medium]
LeetCode: 2393 - https://leetcode.com/problems/count-strictly-increasing-subarrays/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an array nums of positive integers. Return the number of subarrays
of nums that are in STRICTLY increasing order. A subarray is a contiguous,
non-empty part of the array. (Single elements count as strictly increasing.)
Constraints: 1 <= nums.length <= 1e5, 1 <= nums[i] <= 1e6.
NOTE: the answer can be large, so use a 64-bit (long) accumulator.

Worked example:
  Input:  nums = [1,3,5,4,4,6]
  Output: 10
  Explanation:
    length 1: [1],[3],[5],[4],[4],[6]      -> 6
    length 2: [1,3],[3,5],[4,6]            -> 3
    length 3: [1,3,5]                      -> 1
  Total = 10.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every (start, end) pair of indices and check whether that subarray is
strictly increasing by scanning it. There are O(n^2) subarrays and validating each
is up to O(n), so the naive count is O(n^3); even reusing a flag while extending
the end pointer makes it O(n^2). For n=1e5 that's far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Count by RIGHT endpoint. Let cnt = number of strictly increasing subarrays ending
exactly at the current index. If nums[i] > nums[i-1] the increasing run continues,
so cnt grows by 1 (every run ending at i-1 extends, plus the singleton [nums[i]]).
Otherwise the run breaks and cnt resets to 1. Add cnt to a running total each step.
Equivalently: for each maximal strictly increasing run of length L, it contributes
L*(L+1)/2 subarrays. Single pass, O(n) time, O(1) space.
*/

class CountStrictlyIncreasingSubarrays {

    public long countSubarrays(int[] nums) {
        long total = 0; // overall answer (can exceed int range)
        long cnt = 1;   // # of strictly increasing subarrays ending at current index
        total += cnt;   // the first element forms one subarray on its own

        for (int i = 1; i < nums.length; i++) {
            if (nums[i] > nums[i - 1]) {
                // The increasing run continues: every prior run extends, +1 singleton.
                cnt += 1;
            } else {
                // Run broken: only the singleton [nums[i]] ends here.
                cnt = 1;
            }
            total += cnt;
        }
        return total;
    }

    public static void main(String[] args) {
        CountStrictlyIncreasingSubarrays s = new CountStrictlyIncreasingSubarrays();
        System.out.println(s.countSubarrays(new int[]{1,3,5,4,4,6})); // 10
        System.out.println(s.countSubarrays(new int[]{1,2,3,4,5}));   // 15
        System.out.println(s.countSubarrays(new int[]{5}));           // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Equal adjacent values are NOT strictly increasing -> reset cnt.
   Use long for the total; n=1e5 fully-increasing gives ~5e9 which overflows int. */
