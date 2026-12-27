/*
Problem 19: Check if There is a Valid Partition For The Array  [1-D Dynamic Programming | Medium]
LeetCode: 2369 - https://leetcode.com/problems/check-if-there-is-a-valid-partition-for-the-array/

--- PROBLEM STATEMENT ---
Given a 0-indexed integer array nums, partition the array into one or more
contiguous subarrays. A partition is valid if EACH subarray is one of:
  1. Exactly 2 equal elements, e.g. [4,4].
  2. Exactly 3 equal elements, e.g. [9,9,9].
  3. Exactly 3 consecutive increasing elements differing by 1, e.g. [3,4,5].
Return true if at least one valid partition of the whole array exists.

Constraints:
  2 <= nums.length <= 10^5
  1 <= nums[i] <= 10^6

Example:
  Input:  nums = [4,4,4,5,6]
  Output: true   ([4,4] + [4,5,6])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
From each starting index, try consuming a block of size 2 or 3 if it forms a valid
group, then recurse on the rest; return true if any path consumes the whole array.
Without memoization the same suffix start indices are revisited exponentially. The
state is just "current index", so it collapses to a 1-D DP over positions.

--- OPTIMAL (how I'd explain it in an interview) ---
Let dp[i] = whether the prefix nums[0..i-1] can be validly partitioned. dp[0] =
true. For each i, dp[i] is true if either: (a) i>=2 and nums[i-1]==nums[i-2] and
dp[i-2]; or (b) i>=3 and (three equal OR three consecutive +1) on nums[i-3..i-1]
and dp[i-3]. The answer is dp[n]. O(n) time, O(n) space (reducible to O(1) since
only the last three states matter).
*/

class CheckIfThereIsAValidPartitionForTheArray {
    public boolean validPartition(int[] nums) {
        int n = nums.length;
        // dp[i] = can nums[0..i-1] (the first i elements) be validly partitioned
        boolean[] dp = new boolean[n + 1];
        dp[0] = true; // empty prefix is trivially valid

        for (int i = 2; i <= n; i++) {
            // option A: last group is two equal elements
            if (dp[i - 2] && nums[i - 1] == nums[i - 2]) {
                dp[i] = true;
            }
            if (i >= 3 && dp[i - 3]) {
                // option B1: three equal elements
                boolean threeEqual = nums[i - 1] == nums[i - 2] && nums[i - 2] == nums[i - 3];
                // option B2: three consecutive increasing by 1
                boolean threeConsec = nums[i - 1] == nums[i - 2] + 1 && nums[i - 2] == nums[i - 3] + 1;
                if (threeEqual || threeConsec) dp[i] = true;
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        CheckIfThereIsAValidPartitionForTheArray sol =
                new CheckIfThereIsAValidPartitionForTheArray();
        System.out.println(sol.validPartition(new int[]{4, 4, 4, 5, 6})); // true
        System.out.println(sol.validPartition(new int[]{1, 1, 1, 2}));    // false
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (or O(1) keeping only last 3 dp values).
   TIPS/GOTCHAS: Check i>=3 before the 3-element rules to avoid index underflow;
   the "+1" consecutive rule is strictly ascending by exactly one, not any order. */
