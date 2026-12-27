/*
Problem 80: Uncommon Words from Two Sentences  [Arrays & Hashing | Easy]
LeetCode: 884 - https://leetcode.com/problems/uncommon-words-from-two-sentences/

--- PROBLEM STATEMENT ---
A sentence is a string of single-space separated words, each consisting of only
lowercase letters. A word is UNCOMMON if it appears exactly once in one of the
sentences and does not appear in the other sentence. Given two sentences s1 and s2,
return a list of all the uncommon words. You may return the answer in any order.

Constraints:
- 1 <= s1.length, s2.length <= 200
- s1 and s2 consist of lowercase English letters and single spaces.
- s1 and s2 do not have leading or trailing spaces.

Example:
Input:  s1 = "this apple is sweet", s2 = "this apple is sour"
Output: ["sweet","sour"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A direct approach is to split both sentences and, for each word, count how many
times it appears across BOTH sentences combined. A word qualifies if its total
count is exactly one. The naive counting could re-scan the lists for each word,
giving O(k^2) where k is the total number of words. It works but the repeated
scanning is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Key realization: "appears exactly once in one sentence and not at all in the other"
is equivalent to "appears exactly once across the concatenation of both sentences."
So merge all words into one frequency map (HashMap), then collect every word whose
total count equals 1. Building the map is O(k) and collecting is O(distinct words),
giving O(k) time and O(k) space overall.
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class UncommonWordsFromTwoSentences {

    static String[] uncommonFromSentences(String s1, String s2) {
        Map<String, Integer> count = new HashMap<>();
        // count words from both sentences in a single combined map
        for (String w : s1.split(" ")) count.merge(w, 1, Integer::sum);
        for (String w : s2.split(" ")) count.merge(w, 1, Integer::sum);

        List<String> result = new ArrayList<>();
        for (Map.Entry<String, Integer> e : count.entrySet()) {
            if (e.getValue() == 1) result.add(e.getKey());  // total count exactly 1 -> uncommon
        }
        return result.toArray(new String[0]);
    }

    public static void main(String[] args) {
        System.out.println(java.util.Arrays.toString(
                uncommonFromSentences("this apple is sweet", "this apple is sour")));
        // [sweet, sour]   (order may vary)
        System.out.println(java.util.Arrays.toString(
                uncommonFromSentences("apple apple", "banana")));
        // [banana]   ("apple" appears twice so it's not uncommon)
    }
}

/* COMPLEXITY: Time O(k), Space O(k) where k = total word count.  TIPS/GOTCHAS: The
   trick is realizing the two-sentence condition collapses to "global count == 1",
   so one combined frequency map solves it -- no need to keep two maps. */
