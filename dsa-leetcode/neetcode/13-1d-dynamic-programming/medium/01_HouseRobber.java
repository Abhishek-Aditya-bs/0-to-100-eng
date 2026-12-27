/*
Problem 01: House Robber  [1-D Dynamic Programming | Medium]
LeetCode: 198 - https://leetcode.com/problems/house-robber/

--- PROBLEM STATEMENT ---
You are a robber planning to rob houses along a street. Each house has a certain
amount of money stashed (nums[i]). The only constraint: you cannot rob two adjacent
houses on the same night (the security systems are connected). Return the maximum
amount of money you can rob without alerting the police.
Constraints: 1 <= nums.length <= 100; 0 <= nums[i] <= 400.

Example:
  Input:  nums = [2,7,9,3,1]
  Output: 12      (rob house 0 -> 9... actually rob houses 0,2,4 = 2+9+1 = 12)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is recursion: for each house, branch into "rob it (then skip the next)"
or "skip it (move to the next)", taking the max of the two branches. This explores
every valid subset of non-adjacent houses. Because each house spawns two recursive
calls, the time complexity is exponential O(2^n) with O(n) recursion-stack space.
This recomputes the same subproblems repeatedly, so it doesn't scale.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the classic linear DP. Define dp[i] = max money robbable considering houses
0..i. The recurrence is dp[i] = max(dp[i-1], dp[i-2] + nums[i]): either skip house i
(keep dp[i-1]) or rob it (nums[i] plus best up to i-2). Since each state only depends
on the previous two, I collapse the array into two rolling variables (rob1, rob2) and
sweep left to right in O(n) time and O(1) space.
*/

class HouseRobber {

    public int rob(int[] nums) {
        int rob1 = 0; // best up to house i-2
        int rob2 = 0; // best up to house i-1
        // At each house, decide: skip it (rob2) or take it (rob1 + n)
        for (int n : nums) {
            int take = rob1 + n;            // rob current house + best two-back
            int newMax = Math.max(take, rob2); // vs skipping current house
            rob1 = rob2;                   // shift window forward
            rob2 = newMax;
        }
        return rob2; // best considering all houses
    }

    public static void main(String[] args) {
        HouseRobber s = new HouseRobber();
        System.out.println(s.rob(new int[]{2, 7, 9, 3, 1})); // 12
        System.out.println(s.rob(new int[]{1, 2, 3, 1}));     // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Empty/single arrays handled naturally since rob1/rob2 start at 0.
   The two-rolling-variable trick is the canonical "interview-ready" version. */
