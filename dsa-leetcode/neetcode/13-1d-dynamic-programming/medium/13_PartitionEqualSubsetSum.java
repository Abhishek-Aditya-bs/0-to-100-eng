/*
Problem 13: Partition Equal Subset Sum  [1-D Dynamic Programming | Medium]
LeetCode: 416 - https://leetcode.com/problems/partition-equal-subset-sum/

--- PROBLEM STATEMENT ---
Given an integer array nums, return true if you can partition the array into two
subsets such that the sum of elements in both subsets is equal.

Constraints:
  1 <= nums.length <= 200
  1 <= nums[i] <= 100

Example:
  Input:  nums = [1,5,11,5]
  Output: true   ([1,5,5] and [11] both sum to 11)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This reduces to: can a subset sum to total/2? The brute force tries every subset
via recursion (include/exclude each element) checking if any reaches target =
total/2. That is O(2^n) time. If the total sum is odd, immediately return false
since no equal split exists. The exponential blow-up motivates a subset-sum DP.

--- OPTIMAL (how I'd explain it in an interview) ---
0/1 subset-sum DP. Let target = total/2 (false right away if total is odd). Use a
boolean dp where dp[t] = can we form sum t. Initialize dp[0] = true. For each
number, iterate t from target down to num (reverse order so each item is used at
most once) and set dp[t] |= dp[t - num]. The answer is dp[target]. This is
O(n * target) time and O(target) space.
*/

class PartitionEqualSubsetSum {
    public boolean canPartition(int[] nums) {
        int total = 0;
        for (int x : nums) total += x;
        if (total % 2 != 0) return false; // can't split an odd total evenly
        int target = total / 2;

        // dp[t] = some subset sums exactly to t
        boolean[] dp = new boolean[target + 1];
        dp[0] = true; // empty subset sums to 0

        for (int num : nums) {
            // reverse iteration => each num counted at most once (0/1 knapsack)
            for (int t = target; t >= num; t--) {
                dp[t] = dp[t] || dp[t - num];
            }
            if (dp[target]) return true; // early exit
        }
        return dp[target];
    }

    public static void main(String[] args) {
        PartitionEqualSubsetSum sol = new PartitionEqualSubsetSum();
        System.out.println(sol.canPartition(new int[]{1, 5, 11, 5})); // true
        System.out.println(sol.canPartition(new int[]{1, 2, 3, 5}));   // false
    }
}

/* COMPLEXITY: Time O(n * sum/2), Space O(sum/2).
   TIPS/GOTCHAS: Iterate t DOWNWARD so each element is used once; odd total is an
   instant false. This is the classic 0/1 knapsack space-optimization pattern. */
