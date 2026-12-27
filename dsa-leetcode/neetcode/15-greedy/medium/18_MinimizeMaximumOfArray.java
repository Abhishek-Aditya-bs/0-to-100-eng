/*
Problem 18: Minimize Maximum of Array  [Greedy | Medium]
LeetCode: 2439 - https://leetcode.com/problems/minimize-maximum-of-array/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array nums of n non-negative integers. In one operation you choose an index i
with 1 <= i < n and nums[i] > 0, decrease nums[i] by 1, and increase nums[i-1] by 1. You may perform any
number of operations. Return the minimum possible value of the maximum element of nums afterward.
Constraints: n == nums.length, 2 <= n <= 10^5, 0 <= nums[i] <= 10^9.
Example: Input nums = [3,7,1,6]  Output: 5  (e.g. push value left to reach [5,5,2,5]).
Example: Input nums = [10,1]  Output: 10  (value can only flow left, so 10 is stuck).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Binary search on the answer X: "can we make every element <= X?" To check, walk left to right carrying a
spillover budget; each element can offload its excess above X only onto earlier positions (which is what
the operation allows). Verifying one X is O(n) and the search range is up to max value, so it is
O(n log(maxValue)). It works but a direct greedy is simpler and avoids the log factor.

--- OPTIMAL (how I'd explain it in an interview) ---
Crucial constraint: value can only move LEFT, never right. So for any prefix nums[0..i], the total sum is
fixed and the best achievable maximum within that prefix is the ceiling of its average, ceil(prefixSum/(i+1)),
since you can level a prefix down to its average but cannot push surplus rightward out of it. The global
answer is the maximum of these prefix-average ceilings over all i. One linear pass with a running sum does
it. Time O(n), space O(1). (Use long for the sum to avoid overflow.)
*/

class MinimizeMaximumOfArray {
    public int minimizeArrayValue(int[] nums) {
        long sum = 0;     // prefix sum (long to avoid overflow: up to 10^5 * 10^9)
        long ans = 0;
        for (int i = 0; i < nums.length; i++) {
            sum += nums[i];
            // ceil(sum / (i+1)) without floating point: (sum + i) / (i + 1)
            long prefixCeil = (sum + i) / (i + 1);
            ans = Math.max(ans, prefixCeil); // answer is bounded below by every prefix's best max
        }
        return (int) ans;
    }

    public static void main(String[] args) {
        MinimizeMaximumOfArray s = new MinimizeMaximumOfArray();
        System.out.println(s.minimizeArrayValue(new int[]{3, 7, 1, 6})); // 5
        System.out.println(s.minimizeArrayValue(new int[]{10, 1}));      // 10
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Values only move left -> each prefix is independent and bounded by its ceil-average.
   Use long for the running sum; compute the ceiling as (sum + i)/(i+1) to stay integer-safe. */
