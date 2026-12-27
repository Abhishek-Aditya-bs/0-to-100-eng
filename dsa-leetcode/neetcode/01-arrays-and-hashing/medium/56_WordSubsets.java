/*
Problem 56: Word Subsets  [Arrays & Hashing | Medium]
LeetCode: 916 - https://leetcode.com/problems/word-subsets/

--- PROBLEM STATEMENT ---
You are given two string arrays words1 and words2. A string b is a subset of
string a if every letter in b occurs in a, counting multiplicity (e.g. "wrr" is
a subset of "warrior" but not of "world"). A string a in words1 is "universal"
if every b in words2 is a subset of a. Return all universal strings in words1
(in any order).

Constraints:
  1 <= words1.length, words2.length <= 10^4
  1 <= words1[i].length, words2[i].length <= 10
  words1[i] and words2[i] consist only of lowercase English letters.
  All the strings of words1 are unique.

Example:
  Input:  words1 = ["amazon","apple","facebook","google","leetcode"]
          words2 = ["e","o"]
  Output: ["facebook","google","leetcode"]
  (Each must contain at least one 'e' and one 'o'.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each word a in words1, check against every word b in words2 whether b is a
subset of a by comparing letter counts. That is O(|words1| * |words2| * 26),
re-scanning all of words2 for each candidate. With both arrays up to 1e4 this
is ~2.6e9 operations, too slow. The redundancy is recomputing words2's
requirements over and over for every word in words1.

--- OPTIMAL (how I'd explain it in an interview) ---
Collapse all of words2 into a single requirement vector: for each letter, take
the MAXIMUM count it needs across all b in words2 (because a must satisfy every
b simultaneously, the binding constraint per letter is the max). This precompute
is O(sum of words2 lengths). Then for each a in words1, build its 26-letter
count and keep it only if it meets or exceeds the requirement in every position.
Total O(sum lengths * 26). One merged check instead of pairwise comparisons.
*/

import java.util.ArrayList;
import java.util.List;

class WordSubsets {

    public List<String> wordSubsets(String[] words1, String[] words2) {
        // Merge words2 into one max-frequency requirement vector.
        int[] need = new int[26];
        for (String b : words2) {
            int[] cnt = count(b);
            for (int i = 0; i < 26; i++) {
                need[i] = Math.max(need[i], cnt[i]); // per-letter max across all b
            }
        }

        List<String> result = new ArrayList<>();
        for (String a : words1) {
            int[] cnt = count(a);
            if (covers(cnt, need)) result.add(a); // a satisfies every requirement
        }
        return result;
    }

    // Letter-frequency vector for a word.
    private int[] count(String w) {
        int[] c = new int[26];
        for (int i = 0; i < w.length(); i++) c[w.charAt(i) - 'a']++;
        return c;
    }

    // True if cnt has at least 'need' of every letter.
    private boolean covers(int[] cnt, int[] need) {
        for (int i = 0; i < 26; i++) {
            if (cnt[i] < need[i]) return false;
        }
        return true;
    }

    public static void main(String[] args) {
        WordSubsets sol = new WordSubsets();
        System.out.println(sol.wordSubsets(
                new String[]{"amazon", "apple", "facebook", "google", "leetcode"},
                new String[]{"e", "o"})); // [facebook, google, leetcode]
        System.out.println(sol.wordSubsets(
                new String[]{"amazon", "apple", "facebook", "google", "leetcode"},
                new String[]{"lc", "eo"})); // [leetcode]
    }
}

/* COMPLEXITY: Time O(A + B) over total characters (x26), Space O(1) extra (fixed 26-size arrays).
   TIPS/GOTCHAS: Merge words2 with per-letter MAX (not sum); 'a' must satisfy all b simultaneously, so the strictest single-letter demand wins. */
