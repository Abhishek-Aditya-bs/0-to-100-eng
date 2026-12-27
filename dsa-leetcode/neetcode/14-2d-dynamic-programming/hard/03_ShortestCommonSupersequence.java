/*
Problem 03: Shortest Common Supersequence  [2-D Dynamic Programming | Hard]
LeetCode: 1092 - https://leetcode.com/problems/shortest-common-supersequence/

--- PROBLEM STATEMENT ---
Given two strings str1 and str2, return the shortest string that has both str1 and str2 as
subsequences. If multiple answers exist, return any of them. A string s is a subsequence of t
if deleting some characters of t (keeping order) yields s.
Constraints: 1 <= str1.length, str2.length <= 1000; lowercase English letters.

Example:
  Input:  str1 = "abac", str2 = "cab"
  Output: "cabac"
  ("abac" is a subsequence: c[abac]; "cab" is a subsequence: [cab]ac.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try interleaving the two strings in every valid way that preserves each one's order and keep the
shortest result that contains both as subsequences. The number of interleavings is combinatorial
(C(m+n, m)), so this blows up exponentially. Trying all merges and checking the subsequence
property each time is hopelessly slow for lengths up to 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
The shortest common supersequence length is m + n - LCS(str1, str2): we write both strings but
only write each shared LCS character once. So I first compute the Longest Common Subsequence DP
table, then reconstruct the SCS by walking the table from the bottom-right: when characters match,
emit it once and move diagonally; otherwise move toward the larger LCS neighbor and emit the
character we are leaving behind. Finally append any leftover prefix of either string and reverse.
This is O(m*n) time and space.

*/

class ShortestCommonSupersequence {
    public String shortestCommonSupersequence(String str1, String str2) {
        int m = str1.length(), n = str2.length();
        // dp[i][j] = LCS length of str1[0..i) and str2[0..j)
        int[][] dp = new int[m + 1][n + 1];
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (str1.charAt(i - 1) == str2.charAt(j - 1))
                    dp[i][j] = dp[i - 1][j - 1] + 1;       // chars match -> extend LCS
                else
                    dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]); // drop one char
            }
        }
        // Reconstruct SCS by walking the dp table from (m, n) back to (0, 0)
        StringBuilder sb = new StringBuilder();
        int i = m, j = n;
        while (i > 0 && j > 0) {
            if (str1.charAt(i - 1) == str2.charAt(j - 1)) {
                sb.append(str1.charAt(i - 1)); // shared char written once
                i--; j--;
            } else if (dp[i - 1][j] >= dp[i][j - 1]) {
                sb.append(str1.charAt(i - 1)); // take from str1
                i--;
            } else {
                sb.append(str2.charAt(j - 1)); // take from str2
                j--;
            }
        }
        // append remaining prefix of whichever string is left
        while (i > 0) sb.append(str1.charAt(--i));
        while (j > 0) sb.append(str2.charAt(--j));
        return sb.reverse().toString(); // we built it backwards
    }

    public static void main(String[] args) {
        ShortestCommonSupersequence s = new ShortestCommonSupersequence();
        System.out.println(s.shortestCommonSupersequence("abac", "cab")); // e.g. "cabac"
        System.out.println(s.shortestCommonSupersequence("aaaaaaaa", "aaaaaaaa")); // "aaaaaaaa"
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the LCS table needed during reconstruction.
   TIPS/GOTCHAS: SCS length = m + n - LCS. Multiple valid answers exist; the tie-break (>=) just
   decides which one. Remember to reverse the StringBuilder since we append from the end. */
