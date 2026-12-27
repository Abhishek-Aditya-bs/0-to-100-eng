/*
Problem 06: Longest Palindromic Subsequence  [2-D Dynamic Programming | Medium]
LeetCode: 516 - https://leetcode.com/problems/longest-palindromic-subsequence/

--- PROBLEM STATEMENT ---
Given a string s, return the length of the longest palindromic subsequence in s. A subsequence
keeps relative order but may drop characters; it does not need to be contiguous.
Constraints: 1 <= s.length <= 1000; s consists of lowercase English letters.

Example:
  Input: s = "bbbab"
  Output: 4   ("bbbb" is a palindromic subsequence of length 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on a window [i, j]: if s[i] == s[j], it contributes 2 + solve(i+1, j-1); otherwise take
max(solve(i+1, j), solve(i, j-1)). Without memoization the matching/mismatching branches overlap
heavily, giving roughly O(2^n) time and O(n) recursion depth. Correct but exponential, so it is
unusable for n up to 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
A classic insight: the longest palindromic subsequence of s equals the LCS of s and its reverse.
But the direct interval DP is cleaner here. Let dp[i][j] be the answer for substring s[i..j]. If
the ends match, dp[i][j] = 2 + dp[i+1][j-1]; else max(dp[i+1][j], dp[i][j-1]). Single chars give
1. I fill by increasing length (or iterate i downward, j upward). O(n^2) time, O(n^2) space
(reducible to O(n)).
*/

class LongestPalindromicSubsequence {
    public int longestPalindromeSubseq(String s) {
        int n = s.length();
        // dp[i][j] = LPS length of substring s[i..j].
        int[][] dp = new int[n][n];

        for (int i = n - 1; i >= 0; i--) {
            dp[i][i] = 1;                              // single character is a palindrome of length 1
            for (int j = i + 1; j < n; j++) {
                if (s.charAt(i) == s.charAt(j)) {
                    dp[i][j] = 2 + dp[i + 1][j - 1];  // matching ends wrap an inner palindrome
                } else {
                    dp[i][j] = Math.max(dp[i + 1][j], dp[i][j - 1]); // drop one end
                }
            }
        }
        return dp[0][n - 1];
    }

    public static void main(String[] args) {
        LongestPalindromicSubsequence sol = new LongestPalindromicSubsequence();
        System.out.println(sol.longestPalindromeSubseq("bbbab")); // 4
        System.out.println(sol.longestPalindromeSubseq("cbbd"));  // 2
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2).
   TIPS/GOTCHAS: Iterate i from high to low so dp[i+1][...] is already computed. When i+1 > j-1
   (adjacent equal chars), dp[i+1][j-1] is 0 by default, correctly giving length 2. */
