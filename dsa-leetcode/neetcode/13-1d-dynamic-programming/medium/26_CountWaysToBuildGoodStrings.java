/*
Problem 26: Count Ways to Build Good Strings  [1-D Dynamic Programming | Medium]
LeetCode: 2466 - https://leetcode.com/problems/count-ways-to-build-good-strings/

--- PROBLEM STATEMENT ---
Given integers zero, one, low, high, build a string starting from "" by repeatedly either
appending 'zero' copies of '0' or 'one' copies of '1' (any number of times, any order). A
"good" string is one whose final length is in [low, high] inclusive. Return the number of
distinct good strings modulo 1e9+7.
Constraints: 1 <= zero, one, low, high <= 10^5, 1 <= low <= high.
Example: low = 3, high = 3, zero = 1, one = 1  ->  Output: 8
  (Every binary string of length 3, i.e. 000..111, is reachable -> 2^3 = 8.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on the current length: from length L, branch to L+zero (append zeros) and L+one
(append ones), counting any state whose length lands in [low, high], stopping once length
exceeds high. The recursion tree is exponential because the same length L is revisited along
many different append orders. Memoizing on L removes the duplication.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a counting / unbounded-step DP. dp[i] = number of distinct strings of length exactly i.
dp[0] = 1 (the empty string). For i from 1..high: dp[i] = dp[i-zero] (if i>=zero) + dp[i-one]
(if i>=one), all mod 1e9+7. Each completed string of length i ending in a block of zeros came
from a string of length i-zero, and similarly for ones, so the two transitions count exactly
the distinct strings. Sum dp[i] for i in [low, high] for the answer. O(high) time and space.
*/

class CountWaysToBuildGoodStrings {
    public int countGoodStrings(int low, int high, int zero, int one) {
        final int MOD = 1_000_000_007;
        long[] dp = new long[high + 1];              // dp[i] = # distinct strings of length i
        dp[0] = 1;                                   // empty string: exactly one way
        long ans = 0;
        for (int i = 1; i <= high; i++) {
            if (i >= zero) dp[i] = (dp[i] + dp[i - zero]) % MOD; // last block was 'zero' zeros
            if (i >= one)  dp[i] = (dp[i] + dp[i - one])  % MOD; // last block was 'one' ones
            if (i >= low)  ans = (ans + dp[i]) % MOD;            // length in [low,high] -> good
        }
        return (int) ans;
    }

    public static void main(String[] args) {
        CountWaysToBuildGoodStrings s = new CountWaysToBuildGoodStrings();
        System.out.println(s.countGoodStrings(3, 3, 1, 1));   // 8
        System.out.println(s.countGoodStrings(2, 3, 1, 2));   // 5
    }
}

/* COMPLEXITY: Time O(high), Space O(high).
   TIPS/GOTCHAS: Take the modulo on every addition. dp[0]=1 is the seed for both transitions.
   We count by length, not by enumerating strings, because identical lengths are interchangeable. */
