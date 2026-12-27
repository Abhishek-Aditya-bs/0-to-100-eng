/*
Problem 04: Valid Word Abbreviation  [Two Pointers | Easy]
LeetCode: 408 - https://leetcode.com/problems/valid-word-abbreviation/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A string can be abbreviated by replacing any number of non-adjacent, non-empty substrings
with their lengths. The lengths must not have leading zeros. Given a string word and an
abbreviation abbr, return whether the string matches the given abbreviation.
For example "substitution" -> "s10n", "sub4u4", "12", "su3i1u2on" are valid; "s55n"
(adjacent numbers), "s010n" (leading zero), "s0ubstitution" (empty substring) are invalid.

Constraints:
  - 1 <= word.length, abbr.length <= 10
  - word consists of only lowercase English letters.
  - abbr consists of lowercase English letters and digits.
  - All integers in abbr fit in a 32-bit integer.

Example:
  Input:  word = "internationalization", abbr = "i12iz4n"
  Output: true   ("i" + 12 chars + "iz" + 4 chars + "n")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is to fully expand the abbreviation into a regex or an explicit string by
parsing each number and emitting that many wildcard placeholders, then match against word.
Building/expanding strings costs extra space, and handling leading-zero/empty-substring
edge cases inside an expanded representation is awkward; effectively O(n) time but O(n) space.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk both strings with two pointers i (word) and j (abbr). When abbr[j] is a letter, it must
match word[i] and both advance. When abbr[j] is a digit, parse the full multi-digit number,
rejecting a leading zero immediately, then jump pointer i forward by that count. At the end
both pointers must land exactly at the ends. This is a single linear pass with O(1) space.
*/

class ValidWordAbbreviation {

    public boolean validWordAbbreviation(String word, String abbr) {
        int i = 0, j = 0;             // i -> word, j -> abbr
        int m = word.length(), n = abbr.length();
        while (i < m && j < n) {
            char c = abbr.charAt(j);
            if (Character.isDigit(c)) {
                if (c == '0') return false;     // leading zero is invalid
                int num = 0;
                while (j < n && Character.isDigit(abbr.charAt(j))) {
                    num = num * 10 + (abbr.charAt(j) - '0'); // parse multi-digit number
                    j++;
                }
                i += num;             // skip 'num' characters in word
            } else {
                // letter must match the current word character
                if (word.charAt(i) != c) return false;
                i++;
                j++;
            }
        }
        // both must be fully consumed for an exact match
        return i == m && j == n;
    }

    public static void main(String[] args) {
        ValidWordAbbreviation sol = new ValidWordAbbreviation();
        System.out.println(sol.validWordAbbreviation("internationalization", "i12iz4n")); // true
        System.out.println(sol.validWordAbbreviation("apple", "a2e"));                    // false
    }
}

/* COMPLEXITY: Time O(m + n), Space O(1).
   TIPS/GOTCHAS: Reject leading zeros (c == '0') before accumulating; verify BOTH pointers reach the end so trailing leftovers fail. */
