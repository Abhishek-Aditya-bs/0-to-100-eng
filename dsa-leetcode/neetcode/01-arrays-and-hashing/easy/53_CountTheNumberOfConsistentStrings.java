/*
Problem 53: Count the Number of Consistent Strings  [Arrays & Hashing | Easy]
LeetCode: 1684 - https://leetcode.com/problems/count-the-number-of-consistent-strings/

--- PROBLEM STATEMENT ---
You are given a string allowed and an array of strings words. A string is
"consistent" if ALL of its characters appear in the string allowed (allowed has
distinct characters). Return the number of consistent strings in words.

Constraints:
- 1 <= words.length <= 10^4
- 1 <= allowed.length <= 26
- 1 <= words[i].length <= 10
- allowed and words[i] consist of lowercase English letters; allowed's chars are distinct.

Example:
  Input:  allowed = "ab", words = ["ad","bd","aaab","baa","badab"]
  Output: 2
  (only "aaab" and "baa" use solely a/b)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each word, for each of its characters, scan the entire allowed string looking
for that character; if any character is not found, the word is inconsistent. This
nested scanning costs O(words * wordLen * allowedLen). It is correct but repeatedly
re-scans allowed for every character, which is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
With only 26 lowercase letters I build a boolean (or bitmask) set of allowed
characters ONCE. Then for each word I scan its characters and check membership in
O(1); if I ever hit a character not in the allowed set, the word is inconsistent
and I stop early. Otherwise I count it. Total time is O(allowedLen + totalWordChars)
with O(26) space. A 26-bit bitmask is an elegant alternative for the membership set.
*/

class CountTheNumberOfConsistentStrings {

    static int countConsistentStrings(String allowed, String[] words) {
        // Mark which letters are allowed (constant-time membership lookup).
        boolean[] ok = new boolean[26];
        for (char c : allowed.toCharArray()) {
            ok[c - 'a'] = true;
        }

        int count = 0;
        for (String word : words) {
            boolean consistent = true;
            for (char c : word.toCharArray()) {
                // Any disallowed character makes the whole word inconsistent.
                if (!ok[c - 'a']) {
                    consistent = false;
                    break;
                }
            }
            if (consistent) {
                count++;
            }
        }
        return count;
    }

    public static void main(String[] args) {
        System.out.println(countConsistentStrings("ab", new String[]{"ad", "bd", "aaab", "baa", "badab"})); // 2
        System.out.println(countConsistentStrings("cad", new String[]{"cc", "acd", "b", "ba", "bac", "bad", "ac", "d"})); // 4
    }
}

/* COMPLEXITY: Time O(allowedLen + totalWordChars), Space O(26)=O(1).
   TIPS/GOTCHAS: Break early on the first disallowed char. A 26-bit int bitmask also works for the allowed set. */
