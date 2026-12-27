/*
Problem 32: Partition Array for Maximum Sum  [1-D Dynamic Programming | Medium]
LeetCode: 1043 - https://leetcode.com/problems/partition-array-for-maximum-sum/

--- PROBLEM STATEMENT ---
Given an integer array arr, partition it into (contiguous) subarrays of length AT
MOST k. After partitioning, each subarray has all its values changed to become the
MAXIMUM value of that subarray. Return the largest sum of the array after
partitioning. Test cases are generated so the answer fits in a 32-bit integer.
Constraints: 1 <= arr.length <= 500, 0 <= arr[i] <= 1e9, 1 <= k <= arr.length.

Worked example:
  Input:  arr = [1,15,7,9,2,5,10], k = 3
  Output: 84
  Explanation: arr becomes [15,15,15,9,10,10,10] => sum 84.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively decide, at each index, how long the next block is (1..k), turn that
block into its max value times its length, and recurse on the remainder, taking
the best total. Without caching this branches into roughly O(k^n) recursion since
every starting index re-explores all block lengths repeatedly. It's correct but
hopelessly slow for n=500.

--- OPTIMAL (how I'd explain it in an interview) ---
Let dp[i] = best partitioned sum of the first i elements. To compute dp[i], I look
back at the last block ending at i: it can have length 1..k. As I extend that block
backward I track its running max, and the candidate value is
dp[i - len] + maxInBlock * len. dp[i] is the best such candidate. The running max
lets me evaluate all k block lengths in one inner sweep without recomputation.
That gives O(n*k) time and O(n) space.
*/

class PartitionArrayForMaximumSum {

    public int maxSumAfterPartitioning(int[] arr, int k) {
        int n = arr.length;
        // dp[i] = max sum achievable using the first i elements (arr[0..i-1]).
        int[] dp = new int[n + 1];
        dp[0] = 0; // empty prefix contributes nothing

        for (int i = 1; i <= n; i++) {
            int curMax = 0;
            // Try the last block to have length len = 1..k, ending at index i-1.
            for (int len = 1; len <= k && len <= i; len++) {
                // Element entering the block as we extend backward.
                curMax = Math.max(curMax, arr[i - len]);
                // Best = best sum before this block + this block flattened to its max.
                dp[i] = Math.max(dp[i], dp[i - len] + curMax * len);
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        PartitionArrayForMaximumSum s = new PartitionArrayForMaximumSum();
        System.out.println(s.maxSumAfterPartitioning(new int[]{1,15,7,9,2,5,10}, 3)); // 84
        System.out.println(s.maxSumAfterPartitioning(new int[]{1,4,1,5,7,3,6,1,9,9,3}, 4)); // 83
        System.out.println(s.maxSumAfterPartitioning(new int[]{1}, 1)); // 1
    }
}

/* COMPLEXITY: Time O(n*k), Space O(n).
   TIPS/GOTCHAS: Track the block max incrementally as you extend backward; guard
   len <= i so you don't read negative indices. dp is 1-indexed over the prefix. */
