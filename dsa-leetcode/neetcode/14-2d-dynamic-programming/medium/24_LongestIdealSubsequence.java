/*
Problem 24: Longest Ideal Subsequence  [2-D Dynamic Programming | Medium]
LeetCode: 2370 - https://leetcode.com/problems/longest-ideal-subsequence/

--- PROBLEM STATEMENT ---
You are given a string s consisting of lowercase letters and an integer k. A subsequence t
of s is "ideal" if, for every pair of adjacent characters in t, the absolute difference of
their positions in the alphabet is at most k (i.e. |t[i] - t[i+1]| <= k). Return the length
of the longest ideal subsequence of s.

Constraints: 1 <= s.length <= 1e5; 0 <= k <= 25; s is lowercase English letters.

Example:
  Input: s = "acfgbd", k = 2
  Output: 4
  ("acbd": a->c diff 2, c->b diff 1, b->d diff 2 — all <= 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all subsequences and check each for the adjacency-difference condition, keeping
the longest valid one. There are 2^n subsequences, so this is O(2^n * n) time — completely
infeasible for n up to 1e5. A standard O(n^2) longest-subsequence DP comparing every prior
index also exists but is still too slow at 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: the constraint is on letter values, and there are only 26 of them. Let
dp[c] = length of the longest ideal subsequence ending in letter c. Scanning s left to
right, for the current character ch we look at all letters within distance k of ch
(at most 2k+1 of them), take the best dp value among them, add 1, and update dp[ch].
This is a 26-bucket DP processed in one pass: O(n * 26) time and O(26) space. The answer
is the maximum over all dp[c].
*/

class LongestIdealSubsequence {
    public int longestIdealString(String s, int k) {
        // dp[c] = longest ideal subsequence ending with letter ('a' + c)
        int[] dp = new int[26];
        int best = 0;

        for (int i = 0; i < s.length(); i++) {
            int ch = s.charAt(i) - 'a';
            int cur = 0;
            // consider all letters within k of the current letter as the previous element
            int lo = Math.max(0, ch - k);
            int hi = Math.min(25, ch + k);
            for (int c = lo; c <= hi; c++) {
                cur = Math.max(cur, dp[c]); // best chain we can extend
            }
            dp[ch] = cur + 1;               // append current char
            best = Math.max(best, dp[ch]);
        }
        return best;
    }

    public static void main(String[] args) {
        LongestIdealSubsequence sol = new LongestIdealSubsequence();
        System.out.println(sol.longestIdealString("acfgbd", 2)); // 4
        System.out.println(sol.longestIdealString("abcd", 3));    // 4
    }
}

/* COMPLEXITY: Time O(n * 26), Space O(26).
   TIPS/GOTCHAS: Window over letters (not indices) collapses the classic O(n^2) LIS-style DP; clamp the window to [0,25]. */
