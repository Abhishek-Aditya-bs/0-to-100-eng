/*
Problem 07: Regular Expression Matching  [2-D Dynamic Programming | Hard]
LeetCode: 10 - https://leetcode.com/problems/regular-expression-matching/

--- PROBLEM STATEMENT ---
Given an input string s and a pattern p, implement regular expression matching with support for:
  '.' Matches any single character.
  '*' Matches zero or more of the PRECEDING element.
The match must cover the ENTIRE input string (not partial).
Constraints: 1 <= s.length <= 20; 1 <= p.length <= 30; s is lowercase letters; p is lowercase
letters, '.', and '*'; each '*' has a valid preceding character or '.'.

Example:
  Input:  s = "aab", p = "c*a*b"
  Output: true
  ("c*" matches zero 'c', "a*" matches "aa", then "b" matches "b".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse character by character: match s[0] against p[0], and whenever p has a '*' branch into
"use it zero times" versus "use it once and stay". Without memoization the same (i, j) states are
revisited exponentially because each '*' doubles the recursion, giving exponential time in the
worst case (patterns full of '*'). Correct but too slow conceptually to leave unmemoized.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a 2-D DP where dp[i][j] = does s[i..] match p[j..]. Process from the end. A character matches
if p[j]=='.' or p[j]==s[i]. If the next pattern char is '*', we either skip the "x*" entirely
(dp[i][j+2]) OR, if the current chars match, consume one char of s and stay on the same pattern
(dp[i+1][j]). Otherwise (no '*'), require a single-char match and advance both. Base case
dp[m][n]=true (both exhausted). The answer is dp[0][0]. This is O(m*n) time and space.

*/

class RegularExpressionMatching {
    public boolean isMatch(String s, String p) {
        int m = s.length(), n = p.length();
        // dp[i][j] = whether s[i..] matches p[j..]
        boolean[][] dp = new boolean[m + 1][n + 1];
        dp[m][n] = true; // empty string matches empty pattern
        for (int i = m; i >= 0; i--) {
            for (int j = n - 1; j >= 0; j--) {
                // does the current single char match? (only meaningful if i < m)
                boolean firstMatch = i < m &&
                        (p.charAt(j) == s.charAt(i) || p.charAt(j) == '.');
                if (j + 1 < n && p.charAt(j + 1) == '*') {
                    // '*' case: skip "x*" (zero occurrences) OR consume one char if it matches
                    dp[i][j] = dp[i][j + 2] || (firstMatch && dp[i + 1][j]);
                } else {
                    // ordinary case: must match one char and advance both
                    dp[i][j] = firstMatch && dp[i + 1][j + 1];
                }
            }
        }
        return dp[0][0];
    }

    public static void main(String[] args) {
        RegularExpressionMatching s = new RegularExpressionMatching();
        System.out.println(s.isMatch("aa", "a"));      // false
        System.out.println(s.isMatch("aa", "a*"));     // true
        System.out.println(s.isMatch("aab", "c*a*b")); // true
        System.out.println(s.isMatch("mississippi", "mis*is*p*.")); // false
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n).
   TIPS/GOTCHAS: '*' binds to the char immediately before it, so look at p[j+1]=='*' to decide.
   The "zero occurrence" branch (dp[i][j+2]) must be checked even when the current char doesn't match. */
