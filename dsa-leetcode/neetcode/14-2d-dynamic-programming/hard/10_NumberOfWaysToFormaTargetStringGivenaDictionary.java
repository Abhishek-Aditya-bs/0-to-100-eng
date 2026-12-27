/*
Problem 10: Number of Ways to Form a Target String Given a Dictionary  [2-D Dynamic Programming | Hard]
LeetCode: 1639 - https://leetcode.com/problems/number-of-ways-to-form-a-target-string-given-a-dictionary/

--- PROBLEM STATEMENT ---
You are given a list of strings "words" (all the same length) and a string "target". You form
target by choosing characters one by one: to pick the next target character you choose some word and
a column index, take words[someWord][col], and after that you may only use columns STRICTLY greater
than col for all subsequent picks (the column pointer only moves forward across all picks). Each
chosen character must equal the corresponding target character. Return the number of ways to form
target, modulo 1e9 + 7.
Constraints: 1 <= words.length <= 1000; 1 <= words[i].length <= 1000 (all equal); words and target
are lowercase letters; 1 <= target.length <= 1000.

Example:
  Input:  words = ["acca","bbbb","caca"], target = "aba"
  Output: 6

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively try to match each target character starting from every allowed column, branching over
which column to use next and summing the counts. The branching over columns for each target index
makes this exponential, and it repeatedly re-solves the same (target index, current column) states.
Even precomputing matches per column, naive recursion is far too slow for lengths up to 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
First precompute count[col][c] = how many words have character c at column col - this turns the
"choose any word" freedom into a single multiplier. Then dp over (target index i, column col):
dp[i][col] = ways to form target[i..] using columns >= col. At each column we either SKIP it
(dp[i][col+1]) or USE it to place target[i], contributing count[col][target[i]] * dp[i+1][col+1].
Iterating gives O(L * (L + target)) with L = word length. I implement it bottom-up with a 1-D dp
over target positions, sweeping columns from left to right.

*/

class NumberOfWaysToFormaTargetStringGivenaDictionary {
    public int numWays(String[] words, String target) {
        final int MOD = 1_000_000_007;
        int L = words[0].length();   // number of columns
        int m = target.length();

        // count[col][c] = number of words having letter c at column col
        int[][] count = new int[L][26];
        for (String w : words)
            for (int col = 0; col < L; col++)
                count[col][w.charAt(col) - 'a']++;

        // dp[i] = ways to form target[0..i) using the columns processed so far
        long[] dp = new long[m + 1];
        dp[0] = 1; // forming the empty prefix: one way
        for (int col = 0; col < L; col++) {
            // sweep i from high to low so dp[i-1] still refers to "before this column"
            for (int i = Math.min(col + 1, m); i >= 1; i--) {
                int c = target.charAt(i - 1) - 'a';
                // use this column to place target[i-1]: multiply available words by ways for the prefix
                dp[i] = (dp[i] + dp[i - 1] * count[col][c]) % MOD;
            }
        }
        return (int) dp[m];
    }

    public static void main(String[] args) {
        NumberOfWaysToFormaTargetStringGivenaDictionary s = new NumberOfWaysToFormaTargetStringGivenaDictionary();
        System.out.println(s.numWays(new String[]{"acca", "bbbb", "caca"}, "aba")); // 6
        System.out.println(s.numWays(new String[]{"abba", "baab"}, "bab"));         // 4
    }
}

/* COMPLEXITY: Time O(L*26 + L*m), Space O(L*26 + m) where L = word length, m = target length.
   TIPS/GOTCHAS: Precompute per-column letter frequencies so "pick any word" becomes a multiplier.
   The column pointer only moves forward; sweeping target index i high->low keeps the prior column's dp intact. */
