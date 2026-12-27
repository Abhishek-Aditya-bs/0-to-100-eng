/*
Problem 20: Edit Distance  [2-D Dynamic Programming | Medium]
LeetCode: 72 - https://leetcode.com/problems/edit-distance/

--- PROBLEM STATEMENT ---
Given two strings word1 and word2, return the minimum number of operations required to convert word1
into word2. Permitted operations on word1: insert a character, delete a character, or replace a
character.
Constraints: 0 <= word1.length, word2.length <= 500; lowercase English letters.
Example: word1 = "horse", word2 = "ros" -> Output: 3
  (horse -> rorse [replace h->r] -> rose [delete r] -> ros [delete e]).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on the suffixes (i, j) of word1 and word2: if the current characters match, recurse on the
next pair; otherwise take 1 + the minimum of the three branches — insert, delete, replace — each
shrinking one or both strings. Without memoization the same (i, j) subproblems are recomputed across
many branches, giving roughly O(3^(m+n)) time, which is exponential and far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
The state (i, j) = number of characters consumed from word1 and word2 fully captures progress, so use
a 2-D DP. dp[i][j] = min edits to turn word1[0..i) into word2[0..j). Base cases: dp[i][0] = i (delete
all), dp[0][j] = j (insert all). If word1[i-1] == word2[j-1], dp[i][j] = dp[i-1][j-1] (free match);
otherwise dp[i][j] = 1 + min(dp[i-1][j] delete, dp[i][j-1] insert, dp[i-1][j-1] replace). Answer is
dp[m][n]. O(m*n) time, reducible to O(n) space.
*/

class EditDistance {
    public int minDistance(String word1, String word2) {
        int m = word1.length(), n = word2.length();
        // dp[i][j] = min edits to convert word1[0..i) into word2[0..j)
        int[][] dp = new int[m + 1][n + 1];
        // Base cases: converting to/from an empty string costs that many deletes/inserts
        for (int i = 0; i <= m; i++) dp[i][0] = i;
        for (int j = 0; j <= n; j++) dp[0][j] = j;
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (word1.charAt(i - 1) == word2.charAt(j - 1)) {
                    dp[i][j] = dp[i - 1][j - 1];               // characters match: no extra cost
                } else {
                    dp[i][j] = 1 + Math.min(dp[i - 1][j - 1],  // replace
                                  Math.min(dp[i - 1][j],        // delete from word1
                                           dp[i][j - 1]));      // insert into word1
                }
            }
        }
        return dp[m][n];
    }

    public static void main(String[] args) {
        EditDistance sol = new EditDistance();
        System.out.println(sol.minDistance("horse", "ros"));       // 3
        System.out.println(sol.minDistance("intention", "execution")); // 5
        System.out.println(sol.minDistance("", "abc"));            // 3
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) (reducible to O(n) with a rolling row + saved diagonal).
   TIPS/GOTCHAS: Don't forget the base-case row/column (empty-string conversions). The three operations map to dp[i-1][j-1] (replace), dp[i-1][j] (delete), dp[i][j-1] (insert). */
