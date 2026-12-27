/*
Problem 11: Target Sum  [2-D Dynamic Programming | Medium]
LeetCode: 494 - https://leetcode.com/problems/target-sum/

--- PROBLEM STATEMENT ---
You are given an integer array nums and an integer target. You want to build an
expression by adding one of the symbols '+' or '-' before each integer in nums and
then concatenating all the integers. Return the number of different expressions that
evaluate to target.
Constraints: 1 <= nums.length <= 20; 0 <= nums[i] <= 1000; sum(nums) <= 1000;
-1000 <= target <= 1000.
Example: nums = [1,1,1,1,1], target = 3 -> Output: 5
  (-1+1+1+1+1, +1-1+1+1+1, +1+1-1+1+1, +1+1+1-1+1, +1+1+1+1-1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every assignment of + / - to each element via recursion: at each index branch into
adding or subtracting nums[i], and count the leaf paths whose running sum equals target.
With n elements there are 2^n sign combinations, so time is O(2^n) and stack space O(n).
This is exponential and times out around n=20 in the worst case without memoization.

--- OPTIMAL (how I'd explain it in an interview) ---
The recursion repeats subproblems defined by (index, runningSum), so memoize on those two
dimensions — that is the 2-D DP. Alternatively, reduce to subset-sum: let P be the subset
assigned '+' and N the subset assigned '-'. Then sum(P) - sum(N) = target and sum(P)+sum(N)=S,
so sum(P) = (S + target) / 2. The answer is the number of subsets summing to that value, a
classic 0/1 knapsack count. If (S+target) is odd or |target| > S, the answer is 0.
*/

import java.util.HashMap;
import java.util.Map;

class TargetSum {
    // Approach 1: top-down DP memoized on (index, runningSum). Clear and matches the 2-D theme.
    public int findTargetSumWays(int[] nums, int target) {
        Map<String, Integer> memo = new HashMap<>(); // key = "index,sum"
        return dp(nums, 0, 0, target, memo);
    }

    private int dp(int[] nums, int i, int sum, int target, Map<String, Integer> memo) {
        // Base case: consumed all numbers -> 1 valid way if we hit target, else 0
        if (i == nums.length) return sum == target ? 1 : 0;
        String key = i + "," + sum;                 // 2-D state encoded as a string
        if (memo.containsKey(key)) return memo.get(key);
        // Branch: add nums[i] with '+' sign, then with '-' sign
        int ways = dp(nums, i + 1, sum + nums[i], target, memo)
                 + dp(nums, i + 1, sum - nums[i], target, memo);
        memo.put(key, ways);
        return ways;
    }

    // Approach 2: subset-sum reduction (0/1 knapsack count) — fastest, shown for completeness.
    public int findTargetSumWaysKnapsack(int[] nums, int target) {
        int total = 0;
        for (int x : nums) total += x;
        // Need sum(P) = (total + target) / 2 to be a non-negative integer
        if (Math.abs(target) > total || ((total + target) & 1) == 1) return 0;
        int subset = (total + target) / 2;
        int[] dp = new int[subset + 1]; // dp[s] = number of subsets summing to s
        dp[0] = 1;
        for (int num : nums)
            for (int s = subset; s >= num; s--) // iterate downward for 0/1 usage
                dp[s] += dp[s - num];
        return dp[subset];
    }

    public static void main(String[] args) {
        TargetSum sol = new TargetSum();
        System.out.println(sol.findTargetSumWays(new int[]{1, 1, 1, 1, 1}, 3));          // 5
        System.out.println(sol.findTargetSumWaysKnapsack(new int[]{1, 1, 1, 1, 1}, 3));  // 5
        System.out.println(sol.findTargetSumWays(new int[]{1}, 1));                        // 1
    }
}

/* COMPLEXITY: Time O(n*S), Space O(n*S) for memoized DP (S = sum of nums); knapsack is O(n*S) time, O(S) space.
   TIPS/GOTCHAS: Handle nums containing 0 (they double the ways). For knapsack reduction, check parity of (total+target) and that |target|<=total before dividing. */
