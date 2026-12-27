/*
Problem 05: Burst Balloons  [2-D Dynamic Programming | Hard]
LeetCode: 312 - https://leetcode.com/problems/burst-balloons/

--- PROBLEM STATEMENT ---
You have n balloons indexed 0..n-1, each with a number nums[i] painted on it. You burst all the
balloons. If you burst balloon i you gain nums[i-1] * nums[i] * nums[i+1] coins; the i-1 and i+1
refer to the CURRENT adjacent balloons after previous bursts. Balloons out of bounds are treated
as having value 1. Return the maximum coins you can collect.
Constraints: n == nums.length; 1 <= n <= 300; 0 <= nums[i] <= 100.

Example:
  Input:  nums = [3,1,5,8]
  Output: 167
  (Burst 1 -> 3*1*5=15, then 5 -> 3*5*8=120, then 3 -> 1*3*8=24, then 8 -> 1*8*1=8; total 167.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every order of bursting: pick which balloon to burst first, recurse on the remaining array,
and take the best. There are n! orderings, so this is factorial time. The difficulty is that
bursting a balloon changes the neighbors of every other balloon, so the subproblems are not
independent under the "which is first" framing - that is exactly what makes naive recursion both
slow and hard to memoize.

--- OPTIMAL (how I'd explain it in an interview) ---
The trick is to think about which balloon is burst LAST in an interval. Pad nums with 1 on both
ends. Define dp[l][r] = max coins from bursting all balloons strictly between l and r (exclusive).
If balloon k is the last burst in (l, r), its neighbors at that moment are exactly l and r, so it
contributes nums[l]*nums[k]*nums[r] plus the best of the two now-independent sub-intervals
dp[l][k] and dp[k][r]. I fill by increasing interval length. Answer is dp[0][n+1]. O(n^3) time.

*/

class BurstBalloons {
    public int maxCoins(int[] nums) {
        int n = nums.length;
        int[] a = new int[n + 2];
        a[0] = 1; a[n + 1] = 1;                 // virtual balloons with value 1 at both ends
        for (int i = 0; i < n; i++) a[i + 1] = nums[i];
        // dp[l][r] = max coins bursting all balloons strictly between indices l and r
        int[][] dp = new int[n + 2][n + 2];
        for (int len = 2; len <= n + 1; len++) {      // distance between l and r (exclusive span grows)
            for (int l = 0; l + len <= n + 1; l++) {
                int r = l + len;
                int best = 0;
                for (int k = l + 1; k < r; k++) {     // k = last balloon burst in (l, r)
                    int coins = a[l] * a[k] * a[r]     // burst k last: neighbors are l and r
                              + dp[l][k] + dp[k][r];   // plus the two independent sub-intervals
                    best = Math.max(best, coins);
                }
                dp[l][r] = best;
            }
        }
        return dp[0][n + 1];
    }

    public static void main(String[] args) {
        BurstBalloons s = new BurstBalloons();
        System.out.println(s.maxCoins(new int[]{3, 1, 5, 8})); // 167
        System.out.println(s.maxCoins(new int[]{1, 5}));       // 10
    }
}

/* COMPLEXITY: Time O(n^3), Space O(n^2).
   TIPS/GOTCHAS: Think "last to burst", not "first to burst" - that decouples the sub-intervals.
   Pad both ends with value 1 to handle boundary multiplications cleanly. */
