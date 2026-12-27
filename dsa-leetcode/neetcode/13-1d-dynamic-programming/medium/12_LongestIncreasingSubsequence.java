/*
Problem 12: Longest Increasing Subsequence  [1-D Dynamic Programming | Medium]
LeetCode: 300 - https://leetcode.com/problems/longest-increasing-subsequence/

--- PROBLEM STATEMENT ---
Given an integer array nums, return the length of the longest strictly increasing
subsequence. A subsequence is derived by deleting some or no elements without
changing the order of the remaining elements.

Constraints:
  1 <= nums.length <= 2500
  -10^4 <= nums[i] <= 10^4

Example:
  Input:  nums = [10,9,2,5,3,7,101,18]
  Output: 4   (one LIS is [2,3,7,101])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subsequence and check whether it is strictly increasing, tracking
the longest valid one. There are 2^n subsequences, so this is O(2^n) time. A
slightly better naive DP is O(n^2): dp[i] = length of LIS ending at index i,
computed by scanning all earlier indices j < i with nums[j] < nums[i]. The O(n^2)
version is usually the expected baseline answer.

--- OPTIMAL (how I'd explain it in an interview) ---
Patience-sorting / binary search in O(n log n). Maintain a list "tails" where
tails[k] is the smallest possible tail value of an increasing subsequence of
length k+1. For each number, binary-search the first tail >= it (lower_bound):
if found, replace it (keeps tails minimal); otherwise append (extends the LIS).
The length of tails is the LIS length. tails is not the actual subsequence but
its length is correct.
*/

import java.util.*;

class LongestIncreasingSubsequence {
    public int lengthOfLIS(int[] nums) {
        // tails[k] = smallest tail of any increasing subsequence of length k+1
        List<Integer> tails = new ArrayList<>();

        for (int x : nums) {
            // find first index in tails whose value >= x (lower bound)
            int lo = 0, hi = tails.size();
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tails.get(mid) < x) lo = mid + 1;
                else hi = mid;
            }
            if (lo == tails.size()) tails.add(x);   // x extends the longest run
            else tails.set(lo, x);                   // x replaces to keep tail minimal
        }
        return tails.size();
    }

    public static void main(String[] args) {
        LongestIncreasingSubsequence sol = new LongestIncreasingSubsequence();
        System.out.println(sol.lengthOfLIS(new int[]{10, 9, 2, 5, 3, 7, 101, 18})); // 4
        System.out.println(sol.lengthOfLIS(new int[]{0, 1, 0, 3, 2, 3}));            // 4
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Use lower_bound (first >= x) for STRICTLY increasing; switch to
   upper_bound (first > x) if the problem allows non-decreasing subsequences. */
