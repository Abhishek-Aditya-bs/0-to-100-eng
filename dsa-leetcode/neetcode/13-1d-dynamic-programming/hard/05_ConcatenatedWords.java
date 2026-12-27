/*
Problem 05: Concatenated Words  [1-D Dynamic Programming | Hard]
LeetCode: 472 - https://leetcode.com/problems/concatenated-words/

--- PROBLEM STATEMENT ---
Given an array of strings words (all distinct, no duplicates), return all the concatenated words
in the list. A concatenated word is a string that is composed entirely of AT LEAST TWO shorter
words (each non-empty) from the given array (the components may repeat and may be any other words
in the list, but the word itself counts only if built from at least two others).

Constraints:
  - 1 <= words.length <= 10^4
  - 1 <= sum of words[i].length <= 10^5
  - words[i] consists of lowercase English letters.
  - All words are unique.

Example:
  Input: words = ["cat","cats","dog","catsdog","dogcat"]
  Output: ["catsdog","dogcat"]
  ("catsdog" = "cats"+"dog"; "dogcat" = "dog"+"cat".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is, for each word, to try every possible way of splitting it into pieces and
check whether each piece exists in the set, exploring all 2^(len-1) cut positions recursively.
This exponential split enumeration per word, multiplied across up to 10^4 words, is far too slow.
Even with a hash set lookup for membership, the unbounded recursion without memoization revisits
the same suffixes many times.

--- OPTIMAL (how I'd explain it in an interview) ---
Put all words in a hash set for O(1) membership. For each word, run a 1-D word-break DP:
dp[j] = true if the prefix of length j can be formed by concatenating dictionary words. dp[0] is
true; for each end index j we look back to a split point i where dp[i] is true and the substring
i..j is in the set (excluding using the whole word itself). The word qualifies if dp[len] is true
AND it was built from at least two pieces (enforced by forbidding the full-string match / requiring
i>0 or j<len in the inner check). Per word this is O(len^2) substring checks.
*/

import java.util.*;

class ConcatenatedWords {
    public List<String> findAllConcatenatedWordsInADict(String[] words) {
        Set<String> dict = new HashSet<>(Arrays.asList(words));
        List<String> res = new ArrayList<>();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (canForm(w, dict)) res.add(w);
        }
        return res;
    }

    // Word-break DP that requires using at least two dictionary words (i.e., not the word itself).
    private boolean canForm(String w, Set<String> dict) {
        int len = w.length();
        boolean[] dp = new boolean[len + 1];
        dp[0] = true; // empty prefix is trivially formable
        for (int j = 1; j <= len; j++) {
            for (int i = 0; i < j; i++) {
                if (!dp[i]) continue; // prefix up to i not formable, skip
                // Disallow matching the whole word as a single piece (would be "at least one", not two).
                if (i == 0 && j == len) continue;
                if (dict.contains(w.substring(i, j))) { dp[j] = true; break; }
            }
        }
        return dp[len];
    }

    public static void main(String[] args) {
        ConcatenatedWords s = new ConcatenatedWords();
        System.out.println(s.findAllConcatenatedWordsInADict(
                new String[]{"cat","cats","dog","catsdog","dogcat"})); // [catsdog, dogcat]
        System.out.println(s.findAllConcatenatedWordsInADict(
                new String[]{"a","b","ab","abc"}));                    // [ab]
    }
}

/* COMPLEXITY: Time O(W * L^2) where W=#words, L=max word length (substring + set lookup per pair).
   Space O(sum of lengths) for the set plus O(L) per DP.
   TIPS/GOTCHAS: The (i==0 && j==len) skip is what enforces "at least two" pieces - otherwise every
   word trivially forms itself. Empty-string words must be filtered out first. */
