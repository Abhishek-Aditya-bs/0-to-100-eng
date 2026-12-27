/*
Problem 41: Word Pattern  [Arrays & Hashing | Easy]
LeetCode: 290 - https://leetcode.com/problems/word-pattern/

--- PROBLEM STATEMENT ---
Given a pattern and a string s, find if s follows the same pattern. "Follows" means there is a
bijection (one-to-one and onto mapping) between each letter in pattern and each non-empty word
in s. Words in s are separated by single spaces.

Constraints:
  1 <= pattern.length <= 300
  pattern contains only lowercase English letters.
  1 <= s.length <= 3000
  s contains lowercase English letters and spaces, no leading/trailing spaces, single spaces.

Example:
  Input:  pattern = "abba", s = "dog cat cat dog"
  Output: true
  (a<->dog, b<->cat is a valid bijection.)
  (pattern="abba", s="dog cat cat fish" -> false, since a maps to both dog and fish.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is, for each pattern character, to scan all earlier positions to check whether
that same character previously aligned with the same word and vice-versa, validating consistency
pairwise. This nested checking is roughly O(n^2) over the tokens and is awkward to reason about,
though it gives the right answer. Space is O(n) to hold the split words.

--- OPTIMAL (how I'd explain it in an interview) ---
The key is to enforce a true bijection with two hash maps: one from pattern char to word and one
from word to pattern char. I split s into words; if the word count differs from pattern length I
return false immediately. Walking position by position, I verify each existing mapping is
consistent in both directions, and reject if either side already maps to something different.
One pass gives O(n) time and O(n) space.
*/

import java.util.HashMap;
import java.util.Map;

class WordPattern {
    public boolean wordPattern(String pattern, String s) {
        String[] words = s.split(" ");
        // Lengths must match: each pattern char binds to exactly one word.
        if (pattern.length() != words.length) {
            return false;
        }
        Map<Character, String> charToWord = new HashMap<>(); // forward mapping
        Map<String, Character> wordToChar = new HashMap<>(); // reverse mapping (ensures bijection)

        for (int i = 0; i < words.length; i++) {
            char c = pattern.charAt(i);
            String w = words[i];

            // If c was seen before, it must map to the same word.
            if (charToWord.containsKey(c)) {
                if (!charToWord.get(c).equals(w)) return false;
            } else if (wordToChar.containsKey(w)) {
                // c is new but w is already taken by another char -> not one-to-one.
                return false;
            } else {
                // First time seeing both: record the pairing in both directions.
                charToWord.put(c, w);
                wordToChar.put(w, c);
            }
        }
        return true;
    }

    public static void main(String[] args) {
        WordPattern s = new WordPattern();
        System.out.println(s.wordPattern("abba", "dog cat cat dog"));  // true
        System.out.println(s.wordPattern("abba", "dog cat cat fish")); // false
        System.out.println(s.wordPattern("aaaa", "dog cat cat dog"));  // false
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Need BOTH directions of mapping; a single
   map fails cases like "abba" / "dog dog dog dog". Also check length mismatch up front. */
