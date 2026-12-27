/*
Problem 24: String Matching in an Array  [Arrays & Hashing | Easy]
LeetCode: 1408 - https://leetcode.com/problems/string-matching-in-an-array/

--- PROBLEM STATEMENT ---
Given an array of strings `words`, return all strings in `words` that are a SUBSTRING of
another word in `words`. You can return the answer in any order. A substring is a
contiguous sequence of characters within a string.

Constraints:
  - 1 <= words.length <= 100
  - 1 <= words[i].length <= 30
  - words[i] consists of lowercase English letters.
  - All words[i] are distinct.

Example:
  Input:  words = ["mass", "as", "hero", "superhero"]
  Output: ["as", "hero"]
  Explanation: "as" is a substring of "mass" and "hero" is a substring of "superhero".
  "mass" and "superhero" are not substrings of any other word.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compare every word against every other word: for each word i, check whether it appears
inside any word j (j != i). Java's String.contains handles the substring test for us. The
moment word i is found inside some other word, I add it to the result and move on. With n
words of max length m, this is O(n^2 * m) time and O(1) extra space beyond the output.
Given n <= 100 and m <= 30 this is tiny, so the brute force IS the practical solution.

--- OPTIMAL (how I'd explain it in an interview) ---
Since the input is small, the double loop with contains() is already optimal in practice;
the only real improvement is a constant-factor one. If we sort the words by length first,
a word can only be a substring of words that are at least as long, so we'd only compare
each word against longer ones. Asymptotically it's still O(n^2 * m), but it avoids a few
redundant comparisons. I'll keep the clear double-loop with contains() for readability.
*/

import java.util.ArrayList;
import java.util.List;

class StringMatchingInAnArray {

    public List<String> stringMatching(String[] words) {
        List<String> result = new ArrayList<>(); // words that are substrings of another

        for (int i = 0; i < words.length; i++) {
            for (int j = 0; j < words.length; j++) {
                if (i == j) continue; // a word can't count as a substring of itself

                // If words[i] occurs inside words[j], it qualifies; record once and stop.
                if (words[j].contains(words[i])) {
                    result.add(words[i]);
                    break; // no need to check other j once we found one container
                }
            }
        }

        return result;
    }

    public static void main(String[] args) {
        StringMatchingInAnArray s = new StringMatchingInAnArray();
        System.out.println(s.stringMatching(new String[]{"mass", "as", "hero", "superhero"})); // [as, hero]
        System.out.println(s.stringMatching(new String[]{"leetcode", "et", "code"}));          // [et, code]
    }
}

/* COMPLEXITY: Time O(n^2 * m) where m is max word length, Space O(1) beyond output.
   TIPS/GOTCHAS: Skip i == j and break after the first match so each qualifying word is
   added exactly once. */
