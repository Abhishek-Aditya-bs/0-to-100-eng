/*
Problem 05: Longest Common Subsequence  [2-D Dynamic Programming | Medium]
LeetCode: 1143 - https://leetcode.com/problems/longest-common-subsequence/

--- PROBLEM STATEMENT ---
Given two strings text1 and text2, return the length of their longest common subsequence (LCS),
or 0 if none. A subsequence keeps relative order but may drop characters (no rearranging).
Constraints: 1 <= text1.length, text2.length <= 1000; lowercase English letters.

Example:
  Input: text1 = "abcde", text2 = "ace"
  Output: 3   ("ace" is a common subsequence of length 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on indices (i, j): if the characters match, take 1 + LCS(i+1, j+1); otherwise take the
max of LCS(i+1, j) and LCS(i, j+1). Without memoization this branches into roughly O(2^(m+n))
calls and re-solves overlapping (i, j) states repeatedly, with O(m+n) recursion depth. It is
correct but exponential and far too slow for length-1000 strings.

--- OPTIMAL (how I'd explain it in an interview) ---
The (i, j) subproblems overlap, so I fill a 2-D table dp where dp[i][j] is the LCS length of the
suffixes text1[i:] and text2[j:]. If the chars match, dp[i][j] = 1 + dp[i+1][j+1]; otherwise it
is max(dp[i+1][j], dp[i][j+1]). I iterate bottom-up with a sentinel zero row/column. Because each
row depends only on the next row, I can compress to two 1-D arrays for O(min(m,n)) space.
*/

class LongestCommonSubsequence {
    public int longestCommonSubsequence(String text1, String text2) {
        int m = text1.length(), n = text2.length();
        // dp[j] = LCS length of text1[i:] vs text2[j:]; extra column j=n is the zero sentinel.
        int[] dp = new int[n + 1];

        for (int i = m - 1; i >= 0; i--) {
            int[] next = new int[n + 1];               // represents row i+1 logically via 'dp'
            for (int j = n - 1; j >= 0; j--) {
                if (text1.charAt(i) == text2.charAt(j)) {
                    next[j] = 1 + dp[j + 1];           // chars match: extend diagonal
                } else {
                    next[j] = Math.max(dp[j], next[j + 1]); // skip a char from one string
                }
            }
            dp = next;
        }
        return dp[0];
    }

    public static void main(String[] args) {
        LongestCommonSubsequence sol = new LongestCommonSubsequence();
        System.out.println(sol.longestCommonSubsequence("abcde", "ace")); // 3
        System.out.println(sol.longestCommonSubsequence("abc", "def"));   // 0
    }
}

/* COMPLEXITY: Time O(m*n), Space O(n).
   TIPS/GOTCHAS: This is subsequence, not substring (gaps allowed). The +1 sentinel column lets
   dp[j+1]/next[j+1] reference "one past the end" without bounds checks. */
