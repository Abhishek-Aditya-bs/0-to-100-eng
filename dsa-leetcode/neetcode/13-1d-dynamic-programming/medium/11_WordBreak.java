/*
Problem 11: Word Break  [1-D Dynamic Programming | Medium]
LeetCode: 139 - https://leetcode.com/problems/word-break/

--- PROBLEM STATEMENT ---
Given a string s and a dictionary of strings wordDict, return true if s can be
segmented into a space-separated sequence of one or more dictionary words.
The same dictionary word may be reused multiple times in the segmentation.

Constraints:
  1 <= s.length <= 300
  1 <= wordDict.length <= 1000
  1 <= wordDict[i].length <= 20
  s and wordDict[i] consist of only lowercase English letters.
  All strings of wordDict are unique.

Example:
  Input:  s = "leetcode", wordDict = ["leet","code"]
  Output: true   (split as "leet code")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Use recursion: try every prefix of s; if a prefix is in the dictionary, recurse
on the remaining suffix. If any split succeeds, return true. Without memoization
this re-solves the same suffixes exponentially, giving O(2^n) time in the worst
case and O(n) recursion stack. The repeated subproblems are the obvious signal
that DP / memoization will help.

--- OPTIMAL (how I'd explain it in an interview) ---
Define dp[i] = true if s[i..end] can be segmented. Iterate i from the end of the
string backward. For each i, try every dictionary word w: if s starts with w at
index i and dp[i + w.length] is true, then dp[i] is true. dp[n] = true (empty
suffix). The answer is dp[0]. This is O(n * m * k) where m = dictionary size and
k = max word length, with O(n) space. A HashSet of words makes membership O(1).
*/

import java.util.*;

class WordBreak {
    public boolean wordBreak(String s, List<String> wordDict) {
        int n = s.length();
        // dp[i] = can s[i..n) be fully segmented into dictionary words
        boolean[] dp = new boolean[n + 1];
        dp[n] = true; // empty suffix is always segmentable

        // Build from the end backward so dp[i + len] is already computed
        for (int i = n - 1; i >= 0; i--) {
            for (String w : wordDict) {
                // word must fit and match starting at i, and the rest must be segmentable
                if (i + w.length() <= n && s.startsWith(w, i) && dp[i + w.length()]) {
                    dp[i] = true;
                    break; // one valid split is enough for this index
                }
            }
        }
        return dp[0];
    }

    public static void main(String[] args) {
        WordBreak sol = new WordBreak();
        System.out.println(sol.wordBreak("leetcode", Arrays.asList("leet", "code"))); // true
        System.out.println(sol.wordBreak("catsandog",
                Arrays.asList("cats", "dog", "sand", "and", "cat"))); // false
    }
}

/* COMPLEXITY: Time O(n * m * k), Space O(n)  (n=|s|, m=dict size, k=max word len).
   TIPS/GOTCHAS: Use s.startsWith(w, i) to avoid substring allocations; remember
   dp[n]=true is the base case representing the empty suffix. */
