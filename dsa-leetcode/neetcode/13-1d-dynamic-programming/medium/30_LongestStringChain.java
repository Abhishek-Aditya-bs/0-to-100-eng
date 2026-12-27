/*
Problem 30: Longest String Chain  [1-D Dynamic Programming | Medium]
LeetCode: 1048 - https://leetcode.com/problems/longest-string-chain/

--- PROBLEM STATEMENT ---
Given an array of words, wordA is a "predecessor" of wordB if you can insert exactly one letter
somewhere into wordA (without reordering the other characters) to make wordB. A word chain is a
sequence w1, w2, ... where each word is a predecessor of the next. Return the length of the
longest possible word chain using words from the list.
Constraints: 1 <= words.length <= 1000, 1 <= words[i].length <= 16, words[i] are lowercase English.
Example: words = ["a","b","ba","bca","bda","bdca"]  ->  Output: 4
  (One longest chain: "a" -> "ba" -> "bda" -> "bdca".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every word, recursively try every other word as the next link by checking the predecessor
relation, and take the longest chain. Comparing all pairs and recursing over chains without
memoization is exponential. Even pairwise predecessor checks across all pairs is O(n^2 * L), and
the recursion repeats subchains, so we need memoization plus a smarter way to find predecessors.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort words by length ascending, because a predecessor is always shorter by exactly one letter, so
a chain always goes short -> long. Keep a map dp: word -> longest chain ending at that word. For
each word, generate all of its possible predecessors by deleting one character at a time (only 16
deletions). If a predecessor is in dp, then dp[word] = max(dp[word], dp[predecessor] + 1). The
answer is the maximum value in dp. O(n * L^2) time (L deletions, each building an L-length string).
*/

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

class LongestStringChain {
    public int longestStrChain(String[] words) {
        Arrays.sort(words, (a, b) -> a.length() - b.length()); // process short -> long
        Map<String, Integer> dp = new HashMap<>();   // word -> longest chain length ending at it
        int best = 0;
        for (String word : words) {
            int cur = 1;                             // word alone is a chain of length 1
            // try every predecessor formed by deleting one character
            for (int i = 0; i < word.length(); i++) {
                String pred = word.substring(0, i) + word.substring(i + 1);
                if (dp.containsKey(pred)) {
                    cur = Math.max(cur, dp.get(pred) + 1); // extend the chain ending at pred
                }
            }
            dp.put(word, cur);
            best = Math.max(best, cur);
        }
        return best;
    }

    public static void main(String[] args) {
        LongestStringChain s = new LongestStringChain();
        System.out.println(s.longestStrChain(new String[]{"a","b","ba","bca","bda","bdca"}));     // 4
        System.out.println(s.longestStrChain(new String[]{"xbc","pcxbcf","xb","cxbc","pcxbc"}));   // 5
    }
}

/* COMPLEXITY: Time O(n*L^2) (n words, L<=16 deletions each building an O(L) string), Space O(n*L).
   TIPS/GOTCHAS: Sorting by length guarantees a predecessor is already in dp before its successor.
   Generate predecessors by deletion (only L of them) rather than comparing every pair of words. */
