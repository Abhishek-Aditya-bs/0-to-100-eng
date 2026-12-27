/*
Problem 17: Combination Sum IV  [1-D Dynamic Programming | Medium]
LeetCode: 377 - https://leetcode.com/problems/combination-sum-iv/

--- PROBLEM STATEMENT ---
Given an array of distinct integers nums and a target integer target, return the
number of possible combinations that add up to target. Note: different orderings
are counted as different combinations (so this is really counting ORDERED
sequences / permutations that sum to target).

Constraints:
  1 <= nums.length <= 200
  1 <= nums[i] <= 1000
  All elements of nums are unique.
  1 <= target <= 1000
  (Answer fits in a 32-bit signed integer.)

Example:
  Input:  nums = [1,2,3], target = 4
  Output: 7   ((1,1,1,1),(1,1,2),(1,2,1),(2,1,1),(1,3),(3,1),(2,2))

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse: from a remaining amount, subtract each num that fits and recurse on the
rest, counting 1 each time the remainder hits 0. Because order matters, every
distinct sequence is explored, which is exponential in target. The remainder is
the only state, so the same remainders recur constantly, pointing straight to a
1-D DP keyed by amount.

--- OPTIMAL (how I'd explain it in an interview) ---
Let dp[t] = number of ordered combinations summing to t. dp[0] = 1 (one way: the
empty sequence). Because order matters, the OUTER loop is over the amount t from 1
to target and the INNER loop over nums: dp[t] += dp[t - num] for each num <= t.
That inner-num loop lets every number be the "last" element, capturing all
orderings. The answer is dp[target]. O(target * n) time, O(target) space.
*/

class CombinationSumIV {
    public int combinationSum4(int[] nums, int target) {
        // dp[t] = number of ordered sequences from nums that sum to t
        int[] dp = new int[target + 1];
        dp[0] = 1; // empty sequence sums to 0

        // amount on the OUTSIDE so different orderings are counted separately
        for (int t = 1; t <= target; t++) {
            for (int num : nums) {
                if (num <= t) {
                    dp[t] += dp[t - num]; // num is the last element of the sequence
                }
            }
        }
        return dp[target];
    }

    public static void main(String[] args) {
        CombinationSumIV sol = new CombinationSumIV();
        System.out.println(sol.combinationSum4(new int[]{1, 2, 3}, 4)); // 7
        System.out.println(sol.combinationSum4(new int[]{9}, 3));       // 0
    }
}

/* COMPLEXITY: Time O(target * n), Space O(target).
   TIPS/GOTCHAS: Order-MATTERS => amount loop OUTER, nums loop INNER (opposite of
   Coin Change 2 where order doesn't matter). int is safe per the problem's range. */
