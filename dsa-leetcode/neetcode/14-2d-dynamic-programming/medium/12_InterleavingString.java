/*
Problem 12: Interleaving String  [2-D Dynamic Programming | Medium]
LeetCode: 97 - https://leetcode.com/problems/interleaving-string/

--- PROBLEM STATEMENT ---
Given strings s1, s2, and s3, find whether s3 is formed by an interleaving of s1 and s2.
An interleaving of two strings keeps the relative order of characters within each string
but may freely interleave them. s3 is an interleaving iff |s3| == |s1| + |s2| and s3 can be
split into chunks that alternately come from s1 and s2 in order.
Constraints: 0 <= s1.length, s2.length <= 100; 0 <= s3.length <= 200; lowercase ASCII.
Example: s1 = "aabcc", s2 = "dbbca", s3 = "aadbbcbcac" -> Output: true
         (s3 = "aadbbcbcac" interleaves "aabcc" and "dbbca").

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on (i, j) = how many chars consumed from s1 and s2. At each step, if the next char
of s3 (index i+j) matches s1[i], try consuming from s1; if it matches s2[j], try consuming
from s2. Return true if any path consumes all of both strings. Without memoization this branches
exponentially, roughly O(2^(m+n)) time, because overlapping (i, j) states are recomputed repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
The state (i, j) — characters used from s1 and s2 — fully determines progress, since the s3
position is i+j. Build a 2-D boolean DP where dp[i][j] is true if s3's first i+j chars are an
interleaving of s1's first i and s2's first j. dp[i][j] is true when (dp[i-1][j] and s1[i-1]==s3[i+j-1])
or (dp[i][j-1] and s2[j-1]==s3[i+j-1]). First reject immediately if lengths don't add up. This is
O(m*n) and can be space-reduced to one row.
*/

class InterleavingString {
    public boolean isInterleave(String s1, String s2, String s3) {
        int m = s1.length(), n = s2.length();
        // Lengths must add up, otherwise impossible
        if (m + n != s3.length()) return false;
        // dp[i][j] = s3[0..i+j) is an interleaving of s1[0..i) and s2[0..j)
        boolean[][] dp = new boolean[m + 1][n + 1];
        dp[0][0] = true; // empty + empty interleaves empty
        // First column: only s1 contributes
        for (int i = 1; i <= m; i++)
            dp[i][0] = dp[i - 1][0] && s1.charAt(i - 1) == s3.charAt(i - 1);
        // First row: only s2 contributes
        for (int j = 1; j <= n; j++)
            dp[0][j] = dp[0][j - 1] && s2.charAt(j - 1) == s3.charAt(j - 1);
        // Fill the grid
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                char c = s3.charAt(i + j - 1); // current char of s3 to match
                dp[i][j] = (dp[i - 1][j] && s1.charAt(i - 1) == c)   // took from s1
                        || (dp[i][j - 1] && s2.charAt(j - 1) == c);  // took from s2
            }
        }
        return dp[m][n];
    }

    public static void main(String[] args) {
        InterleavingString sol = new InterleavingString();
        System.out.println(sol.isInterleave("aabcc", "dbbca", "aadbbcbcac")); // true
        System.out.println(sol.isInterleave("aabcc", "dbbca", "aadbbbaccc")); // false
        System.out.println(sol.isInterleave("", "", ""));                      // true
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) (reducible to O(n) with a rolling 1-D row).
   TIPS/GOTCHAS: The early length check |s1|+|s2|==|s3| is essential. s3 index is always i+j-1, not a separate pointer. */
