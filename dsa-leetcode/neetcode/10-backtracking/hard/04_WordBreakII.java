/*
Problem 04: Word Break II  [Backtracking | Hard]
LeetCode: 140 - https://leetcode.com/problems/word-break-ii/

--- PROBLEM STATEMENT ---
Given a string s and a dictionary of words wordDict, add spaces in s to construct
a sentence where each word is a valid dictionary word. Return ALL such possible
sentences in any order. The same dictionary word may be reused multiple times.
Constraints: 1 <= s.length <= 20; 1 <= wordDict.length <= 1000;
1 <= words/letters length; s and words are lowercase; all wordDict words are unique.

Example:
  Input:  s = "catsanddog", wordDict = ["cat","cats","and","sand","dog"]
  Output: ["cats and dog","cat sand dog"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Brute force tries every position to cut the string: at each index, take every prefix
that is a dictionary word, then recursively break the remaining suffix the same way,
concatenating prefix + " " + (sentences from the suffix). Without memoization the same
suffix gets re-solved across many branches, giving exponential time (e.g. strings like
"aaaa...a" with dict {"a","aa"} produce exponentially many sentences AND redundant work).
Space is also exponential because every full sentence is stored.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtracking with memoization on the suffix (start index). The key insight is that the
set of sentences formable from s[start:] depends only on `start`, so cache it. For each
start, try each end where s[start:end] is in the dictionary; recurse on `end` to get all
sentence-tails, then prepend the current word to each. A HashSet gives O(1) dictionary
lookups. Memoization collapses overlapping subproblems; the cost is then bounded by the
number of distinct results we must enumerate, which is the unavoidable output size.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

class WordBreakII {

    public List<String> wordBreak(String s, List<String> wordDict) {
        Set<String> dict = new HashSet<>(wordDict);     // O(1) membership checks
        Map<Integer, List<String>> memo = new HashMap<>(); // start index -> all sentences
        return dfs(s, 0, dict, memo);
    }

    private List<String> dfs(String s, int start, Set<String> dict, Map<Integer, List<String>> memo) {
        if (memo.containsKey(start)) return memo.get(start);  // reuse solved suffix

        List<String> result = new ArrayList<>();
        if (start == s.length()) {
            result.add("");          // base case: empty suffix yields one empty sentence
            memo.put(start, result);
            return result;
        }

        // Try every prefix s[start:end] that is a dictionary word
        for (int end = start + 1; end <= s.length(); end++) {
            String word = s.substring(start, end);
            if (!dict.contains(word)) continue;

            // Recursively get all sentences for the remaining suffix
            List<String> tails = dfs(s, end, dict, memo);
            for (String tail : tails) {
                // join with a space unless the tail is empty (word is the last token)
                result.add(tail.isEmpty() ? word : word + " " + tail);
            }
        }

        memo.put(start, result);     // cache before returning
        return result;
    }

    public static void main(String[] args) {
        WordBreakII solver = new WordBreakII();

        System.out.println("Test 1 -> " + solver.wordBreak(
                "catsanddog", Arrays.asList("cat", "cats", "and", "sand", "dog")));
        // expect [cats and dog, cat sand dog] (order may vary)

        System.out.println("Test 2 -> " + solver.wordBreak(
                "pineapplepenapple",
                Arrays.asList("apple", "pen", "applepen", "pine", "pineapple")));
        // expect 3 sentences

        System.out.println("Test 3 -> " + solver.wordBreak(
                "catsandog", Arrays.asList("cats", "dog", "sand", "and", "cat")));
        // expect [] (no valid segmentation)
    }
}

/* COMPLEXITY: Time O(n^2 * 2^n) worst case dominated by enumerating all sentences (n^2 from substring + dict scan, output can be exponential), Space O(n^2 * 2^n) for stored sentences + O(n) recursion.
   TIPS/GOTCHAS: Memoize by START INDEX, not by remaining-string value, to avoid recomputation; handle the empty-tail base case so the last word isn't given a trailing space. */
