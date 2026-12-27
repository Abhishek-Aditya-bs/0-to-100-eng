/*
Problem 10: Number of Subsequences That Satisfy The Given Sum Condition  [Two Pointers | Medium]
LeetCode: 1498 - https://leetcode.com/problems/number-of-subsequences-that-satisfy-the-given-sum-condition/

--- PROBLEM STATEMENT ---
Given an array nums of integers and an integer target, return the number of non-empty
subsequences of nums such that the sum of the MINIMUM and MAXIMUM element of the
subsequence is <= target. Since the answer may be large, return it modulo 10^9 + 7.

Constraints:
  1 <= nums.length <= 10^5
  1 <= nums[i] <= 10^6
  1 <= target <= 10^6

Example:
  Input:  nums = [3,5,6,7], target = 9
  Output: 4
  (Valid: [3],[3,5],[3,5,6] -> wait; the 4 subsequences are [3],[3,5],[3,5,6],[3,6]?
   Actually min+max<=9: [3],[3,5],[3,6],[3,5,6] but [3,5,6] min+max=3+6=9 ok -> 4 total
   counting only those whose min+max<=9.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all 2^n subsequences, compute each one's min and max, and count those whose
min + max <= target. This is exponential time, completely infeasible for n up to 10^5.
Even smarter subset enumeration cannot escape the combinatorial blowup directly.

--- OPTIMAL (how I'd explain it in an interview) ---
A subsequence's min+max depends only on its smallest and largest VALUES, not order, so
SORT the array first - this does not change which subsets are valid. Use two pointers
lo and hi. If nums[lo] + nums[hi] <= target, then any subset of the elements strictly
between lo and hi can be freely included while keeping lo as the min and hi as the
boundary, contributing 2^(hi - lo) subsequences; add that and advance lo. Otherwise hi
is too big, so decrement hi. Precompute powers of two modulo 1e9+7. O(n log n) for the
sort, O(n) for the sweep.
*/

import java.util.Arrays;

class NumberOfSubsequencesThatSatisfyTheGivenSumCondition {

    public int numSubseq(int[] nums, int target) {
        final int MOD = 1_000_000_007;
        Arrays.sort(nums);                 // only min/max values matter, so order is irrelevant
        int n = nums.length;

        // precompute pow2[i] = 2^i % MOD for fast subset-count lookup
        int[] pow2 = new int[n];
        pow2[0] = 1;
        for (int i = 1; i < n; i++) {
            pow2[i] = (int) ((pow2[i - 1] * 2L) % MOD);
        }

        long ans = 0;
        int lo = 0, hi = n - 1;
        while (lo <= hi) {
            if (nums[lo] + nums[hi] <= target) {
                // nums[lo] is the min; any subset of the (hi - lo) elements between them works
                ans = (ans + pow2[hi - lo]) % MOD;
                lo++; // try a larger minimum
            } else {
                hi--; // current max too large, shrink it
            }
        }
        return (int) ans;
    }

    public static void main(String[] args) {
        NumberOfSubsequencesThatSatisfyTheGivenSumCondition sol =
                new NumberOfSubsequencesThatSatisfyTheGivenSumCondition();
        System.out.println(sol.numSubseq(new int[]{3, 5, 6, 7}, 9));   // 4
        System.out.println(sol.numSubseq(new int[]{3, 3, 6, 8}, 10));  // 6
        System.out.println(sol.numSubseq(new int[]{2, 3, 3, 4, 6, 7}, 12)); // 61
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(n) for pow2 table.
   TIPS/GOTCHAS: Sorting is valid because only min+max matter. The count for a fixed lo
   is 2^(hi-lo) - the free in/out choice of the elements between the chosen min and bound.
   Take everything modulo 1e9+7 and precompute powers of two. */
