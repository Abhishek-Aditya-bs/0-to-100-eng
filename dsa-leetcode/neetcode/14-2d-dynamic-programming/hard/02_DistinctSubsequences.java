/*
Problem 02: Distinct Subsequences  [2-D Dynamic Programming | Hard]
LeetCode: 115 - https://leetcode.com/problems/distinct-subsequences/

--- PROBLEM STATEMENT ---
Given two strings s and t, return the number of distinct subsequences of s which equal t.
A subsequence is formed by deleting some (possibly zero) characters of s without changing the
relative order of the remaining characters. The answer fits in a 32-bit signed integer.
Constraints: 1 <= s.length, t.length <= 1000; both consist of English letters.

Example:
  Input:  s = "rabbbit", t = "rabbit"
  Output: 3
  (There are 3 ways to pick "rabbit" from "rabbbit" by choosing which 'b's to keep.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every subsequence of s by recursively keeping or dropping each character, and count
those equal to t. There are 2^len(s) subsequences, so this is exponential and impossible for
length 1000. Even pruning by matching t greedily branches too much because each character of s
that matches the current t character can either be used or skipped.

--- OPTIMAL (how I'd explain it in an interview) ---
Define dp[i][j] = number of distinct ways the first i chars of s form the first j chars of t.
Recurrence: dp[i][j] always inherits dp[i-1][j] (skip s[i-1]); additionally, if s[i-1]==t[j-1]
we may match them, adding dp[i-1][j-1]. Base case dp[i][0]=1 (the empty target is matched one
way: delete everything). I fill the table bottom-up; the answer is dp[m][n]. This is O(m*n) time
and can be reduced to O(n) space using a single 1-D row updated right-to-left.

*/

class DistinctSubsequences {
    public int numDistinct(String s, String t) {
        int m = s.length(), n = t.length();
        // dp[j] = ways to form t[0..j) using the portion of s processed so far
        long[] dp = new long[n + 1];
        dp[0] = 1; // empty target is always matchable exactly one way
        for (int i = 1; i <= m; i++) {
            char cs = s.charAt(i - 1);
            // iterate j right-to-left so dp[j-1] still holds the previous row's value
            for (int j = n; j >= 1; j--) {
                if (cs == t.charAt(j - 1)) {
                    dp[j] += dp[j - 1]; // option to match s[i-1] with t[j-1]
                }
                // else dp[j] unchanged = skip s[i-1] (carry previous row)
            }
        }
        return (int) dp[n];
    }

    public static void main(String[] args) {
        DistinctSubsequences s = new DistinctSubsequences();
        System.out.println(s.numDistinct("rabbbit", "rabbit")); // 3
        System.out.println(s.numDistinct("babgbag", "bag"));     // 5
    }
}

/* COMPLEXITY: Time O(m*n), Space O(n) with the rolling row.
   TIPS/GOTCHAS: Use long internally to avoid overflow during accumulation; the right-to-left
   sweep on the 1-D array is essential to keep the "previous row" values intact. */
