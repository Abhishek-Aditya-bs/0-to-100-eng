/*
Problem 23: Number of Longest Increasing Subsequence  [1-D Dynamic Programming | Medium]
LeetCode: 673 - https://leetcode.com/problems/number-of-longest-increasing-subsequence/

--- PROBLEM STATEMENT ---
Given an integer array nums, return the number of longest strictly increasing subsequences.
A subsequence keeps relative order but need not be contiguous; "longest" is by length.
Constraints: 1 <= nums.length <= 2000, -10^6 <= nums[i] <= 10^6.
Example: nums = [1,3,5,4,7]  ->  Output: 2
  (The LIS length is 4; the two LIS are [1,3,5,7] and [1,3,4,7].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subsequence (2^n of them), keep only the strictly increasing ones, find the
maximum length, then count how many achieve it. This is exponential in n and clearly
infeasible beyond ~20 elements. We need to fold "length" and "count" into the same DP pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep two arrays. len[i] = length of the longest increasing subsequence ending at i; cnt[i] =
how many such longest subsequences end at i. For each i, scan all j < i with nums[j] < nums[i]:
if len[j] + 1 > len[i] we found a strictly longer chain, so set len[i] = len[j] + 1 and inherit
cnt[i] = cnt[j]; if len[j] + 1 == len[i] we found another chain of the same best length, so add
cnt[i] += cnt[j]. Track the global max length and sum cnt[i] over all i whose len[i] equals it.
O(n^2) time, O(n) space.
*/

class NumberOfLongestIncreasingSubsequence {
    public int findNumberOfLIS(int[] nums) {
        int n = nums.length;
        int[] len = new int[n];   // len[i] = longest increasing subseq length ending at i
        int[] cnt = new int[n];   // cnt[i] = number of such longest subseqs ending at i
        int maxLen = 0, result = 0;

        for (int i = 0; i < n; i++) {
            len[i] = 1; cnt[i] = 1;                 // the element alone is a subsequence
            for (int j = 0; j < i; j++) {
                if (nums[j] < nums[i]) {            // can extend the chain ending at j
                    if (len[j] + 1 > len[i]) {
                        len[i] = len[j] + 1;        // strictly longer -> reset count
                        cnt[i] = cnt[j];
                    } else if (len[j] + 1 == len[i]) {
                        cnt[i] += cnt[j];           // same best length -> accumulate ways
                    }
                }
            }
            if (len[i] > maxLen) {                  // new global longest -> reset result
                maxLen = len[i];
                result = cnt[i];
            } else if (len[i] == maxLen) {          // ties contribute to the answer
                result += cnt[i];
            }
        }
        return result;
    }

    public static void main(String[] args) {
        NumberOfLongestIncreasingSubsequence s = new NumberOfLongestIncreasingSubsequence();
        System.out.println(s.findNumberOfLIS(new int[]{1,3,5,4,7}));  // 2
        System.out.println(s.findNumberOfLIS(new int[]{2,2,2,2,2}));  // 5 (each single 2 is an LIS of length 1)
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n). (An O(n log n) segment-tree version exists but is overkill in interviews.)
   TIPS/GOTCHAS: The "longer" branch must RESET cnt[i] = cnt[j], not add. Strictly increasing
   means equal elements never extend each other (see the all-2s test -> answer 5). */
