/*
Problem 68: Find Common Characters  [Arrays & Hashing | Easy]
LeetCode: 1002 - https://leetcode.com/problems/find-common-characters/

--- PROBLEM STATEMENT ---
Given a string array words, return an array of all characters that show up in ALL
strings within words (including duplicates). You may return the answer in any order.

Constraints:
  - 1 <= words.length <= 100
  - 1 <= words[i].length <= 100
  - words[i] consists of lowercase English letters.

Example:
  Input:  words = ["bella","label","roller"]
  Output: ["e","l","l"]
  Explanation: 'e' appears in all three once; 'l' appears in all three at least twice,
               so it is included twice.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate character (a..z), count how many times it appears in every word and
take the minimum of those counts; that minimum is how many copies are common to all
words. Emit that many copies of the character. Repeatedly recomputing per-word counts
inside the per-character loop is the wasteful part, costing roughly O(26 * totalChars).

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a running 26-length array "min frequency seen so far across all words". Count
the first word's letters as the baseline, then for each subsequent word count its letters
and element-wise take the minimum with the running array. After processing all words, the
running array tells exactly how many copies of each letter are common; expand it into the
answer. One pass over all characters: O(totalChars) time, O(1) space.
*/

import java.util.ArrayList;
import java.util.List;

class FindCommonCharacters {

    public List<String> commonChars(String[] words) {
        // minCount[c] = the fewest times letter c has appeared in any word so far.
        int[] minCount = new int[26];
        // Initialize from the first word: count its letters.
        for (char ch : words[0].toCharArray()) minCount[ch - 'a']++;

        // Intersect with every remaining word by taking element-wise minimums.
        for (int w = 1; w < words.length; w++) {
            int[] count = new int[26];
            for (char ch : words[w].toCharArray()) count[ch - 'a']++;
            for (int c = 0; c < 26; c++) {
                // A letter is common only as often as the WEAKEST word allows.
                minCount[c] = Math.min(minCount[c], count[c]);
            }
        }

        // Expand the surviving counts into the result, duplicates included.
        List<String> result = new ArrayList<>();
        for (int c = 0; c < 26; c++) {
            for (int k = 0; k < minCount[c]; k++) {
                result.add(String.valueOf((char) ('a' + c)));
            }
        }
        return result;
    }

    public static void main(String[] args) {
        FindCommonCharacters sol = new FindCommonCharacters();
        System.out.println(sol.commonChars(new String[]{"bella", "label", "roller"})); // [e, l, l]
        System.out.println(sol.commonChars(new String[]{"cool", "lock", "cook"}));      // [c, o]
    }
}

/* COMPLEXITY: Time O(N) over total characters, Space O(1) (26-entry tables).  TIPS/GOTCHAS: Keep
   duplicates by emitting the MIN count copies of each letter; min across words handles "in all". */
