/*
Problem 52: Find Words That Can Be Formed by Characters  [Arrays & Hashing | Easy]
LeetCode: 1160 - https://leetcode.com/problems/find-words-that-can-be-formed-by-characters/

--- PROBLEM STATEMENT ---
You are given an array of strings words and a string chars. A string is "good" if
it can be formed using the characters in chars, where each character in chars may
be used AT MOST ONCE per word. Return the sum of the lengths of all good strings.

Constraints:
- 1 <= words.length <= 1000
- 1 <= words[i].length, chars.length <= 100
- All strings consist of lowercase English letters.

Example:
  Input:  words = ["cat","bt","hat","tree"], chars = "atach"
  Output: 6
  ("cat" and "hat" are good -> 3 + 3 = 6)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each word, I could repeatedly take each of its characters and search through a
mutable copy of chars to "consume" a matching character, removing it so it can't be
reused. If every character of the word finds a match, the word is good. This nested
searching/removal is roughly O(words * wordLen * charsLen) and awkward to manage.

--- OPTIMAL (how I'd explain it in an interview) ---
Since the alphabet is just 26 lowercase letters, I precompute a frequency count of
chars ONCE. For each word I compute its own 26-letter frequency and check that for
every letter the word needs no more than chars provides. If it fits, I add the
word's length to the answer. Building the chars count is O(charsLen); each word is
O(wordLen + 26). Total O(totalChars), with O(26) extra space.
*/

class FindWordsThatCanBeFormedByCharacters {

    static int countCharacters(String[] words, String chars) {
        // Frequency of each available character, computed once.
        int[] avail = new int[26];
        for (char c : chars.toCharArray()) {
            avail[c - 'a']++;
        }

        int total = 0;
        for (String word : words) {
            int[] need = new int[26];
            for (char c : word.toCharArray()) {
                need[c - 'a']++; // how many of each letter this word needs
            }
            boolean good = true;
            for (int i = 0; i < 26; i++) {
                // Word needs more of some letter than chars can supply -> not good.
                if (need[i] > avail[i]) {
                    good = false;
                    break;
                }
            }
            if (good) {
                total += word.length(); // count its length toward the answer
            }
        }
        return total;
    }

    public static void main(String[] args) {
        System.out.println(countCharacters(new String[]{"cat", "bt", "hat", "tree"}, "atach")); // 6
        System.out.println(countCharacters(new String[]{"hello", "world", "leetcode"}, "welldonehoneyr")); // 10
    }
}

/* COMPLEXITY: Time O(totalChars), Space O(26)=O(1).
   TIPS/GOTCHAS: Each char of chars is usable once PER WORD; recompute the per-word need but reuse the avail count. */
