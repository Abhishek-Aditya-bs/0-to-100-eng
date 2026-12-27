/*
Problem 15: Valid Palindrome III  [1-D Dynamic Programming | Hard]
LeetCode: 1216 - https://leetcode.com/problems/valid-palindrome-iii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s and an integer k, return true if s is a k-palindrome. A string is a
k-palindrome if it can be transformed into a palindrome by removing AT MOST k characters.

Constraints:
  - 1 <= s.length <= 1000
  - s consists of only lowercase English letters
  - 1 <= k <= s.length

Example:
  Input:  s = "abcdeca", k = 2
  Output: true
  Explanation: Remove 'b' and 'e' to get "acdca", a palindrome. Two removals <= k.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A string is a k-palindrome iff the minimum number of deletions to make it a palindrome is
<= k. The naive recursion compares the two ends: if they match, recurse inward; if not, try
deleting either the left or right character and take the smaller result + 1. Without memoization
this branches exponentially (2^n), which is far too slow for n up to 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
The minimum deletions to make s a palindrome equals s.length() minus the length of the
Longest Palindromic Subsequence (LPS) of s. And LPS(s) equals the Longest Common Subsequence
of s and its reverse. So compute LCS(s, reverse(s)) with a standard O(n^2) DP table, then
check whether s.length() - LPS <= k. Equivalently you can run a direct interval DP where
dp[i][j] = min deletions to make substring s[i..j] a palindrome. Both are O(n^2) time. I'll
use the LPS-via-LCS formulation since it's clean and the same table size.
*/

class ValidPalindromeIII {

    public boolean isValidPalindrome(String s, int k) {
        int n = s.length();
        String rev = new StringBuilder(s).reverse().toString();

        // lcs[i][j] = LCS length of s[0..i-1] and rev[0..j-1].
        int[][] lcs = new int[n + 1][n + 1];
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= n; j++) {
                if (s.charAt(i - 1) == rev.charAt(j - 1)) {
                    lcs[i][j] = lcs[i - 1][j - 1] + 1; // matching char extends the common subsequence
                } else {
                    lcs[i][j] = Math.max(lcs[i - 1][j], lcs[i][j - 1]); // skip one side
                }
            }
        }

        int longestPalSubseq = lcs[n][n];      // LPS = LCS(s, reverse(s))
        int minDeletions = n - longestPalSubseq; // chars not part of the palindromic subsequence
        return minDeletions <= k;
    }

    public static void main(String[] args) {
        ValidPalindromeIII s = new ValidPalindromeIII();
        System.out.println(s.isValidPalindrome("abcdeca", 2)); // true
        System.out.println(s.isValidPalindrome("abbababa", 1)); // true
        System.out.println(s.isValidPalindrome("abcdeca", 1)); // false
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2) (reducible to O(n) with rolling rows).
   TIPS/GOTCHAS: Key reduction: minDeletions = n - LPS, and LPS(s) = LCS(s, reverse(s)).
   This avoids a custom interval DP and reuses the textbook LCS recurrence. */
