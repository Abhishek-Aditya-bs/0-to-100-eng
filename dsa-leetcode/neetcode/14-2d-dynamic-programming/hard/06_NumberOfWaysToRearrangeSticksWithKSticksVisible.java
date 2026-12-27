/*
Problem 06: Number of Ways to Rearrange Sticks With K Sticks Visible  [2-D Dynamic Programming | Hard]
LeetCode: 1866 - https://leetcode.com/problems/number-of-ways-to-rearrange-sticks-with-k-sticks-visible/

--- PROBLEM STATEMENT ---
There are n uniquely-sized sticks you want to arrange in a row. A stick is "visible" from the left
if there is no longer stick to its left. Count the number of arrangements (permutations) of the n
sticks such that exactly k of them are visible from the left. Return the answer modulo 1e9 + 7.
Constraints: 1 <= n <= 1000; 1 <= k <= n.

Example:
  Input:  n = 3, k = 2
  Output: 3
  (Arrangements of sizes {1,2,3} with exactly 2 left-visible: [1,3,2], [2,3,1], [2,1,3].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all n! permutations of the sticks, and for each scan left-to-right counting how many are
taller than everything before them (visible), keeping those with exactly k visible. This is O(n! * n)
which is astronomically large for n up to 1000. There is no way to enumerate permutations directly.

--- OPTIMAL (how I'd explain it in an interview) ---
Build the arrangement by inserting sticks in increasing size order, or equivalently reason about the
TALLEST stick's position. Define dp[n][k] = arrangements of n sticks with exactly k visible. Consider
the shortest stick: place it either at the leftmost position (it becomes visible -> dp[n-1][k-1]) or
in any of the other n-1 spots among the rest (it is hidden by a taller stick to its left ->
(n-1)*dp[n-1][k]). This gives the unsigned-Stirling-number recurrence dp[n][k] = dp[n-1][k-1] +
(n-1)*dp[n-1][k]. Fill the table with base dp[0][0]=1. O(n*k) time, reducible to O(k) space.

*/

class NumberOfWaysToRearrangeSticksWithKSticksVisible {
    public int rearrangeSticks(int n, int k) {
        final int MOD = 1_000_000_007;
        // dp[j] = arrangements with exactly j visible sticks, for the current count of sticks
        long[] dp = new long[k + 1];
        dp[0] = 1; // base: 0 sticks, 0 visible -> 1 way (empty)
        for (int i = 1; i <= n; i++) {
            // iterate j high->low so dp[j-1] still refers to the previous row (i-1 sticks)
            for (int j = Math.min(i, k); j >= 1; j--) {
                // place shortest stick first-visible (dp[j-1]) OR hidden in (i-1) spots ((i-1)*dp[j])
                dp[j] = (dp[j - 1] + (long) (i - 1) * dp[j]) % MOD;
            }
            dp[0] = 0; // with >=1 stick you cannot have 0 visible
        }
        return (int) dp[k];
    }

    public static void main(String[] args) {
        NumberOfWaysToRearrangeSticksWithKSticksVisible s = new NumberOfWaysToRearrangeSticksWithKSticksVisible();
        System.out.println(s.rearrangeSticks(3, 2));   // 3
        System.out.println(s.rearrangeSticks(5, 5));   // 1
        System.out.println(s.rearrangeSticks(20, 11)); // 647427950
    }
}

/* COMPLEXITY: Time O(n*k), Space O(k) with the rolling array.
   TIPS/GOTCHAS: These are unsigned Stirling numbers of the first kind. Sweep j from high to low on
   the 1-D dp so the previous row's values survive; cast (i-1) to long before multiplying to avoid overflow. */
