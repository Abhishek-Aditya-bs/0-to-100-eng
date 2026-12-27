/*
Problem 28: Isomorphic Strings  [Arrays & Hashing | Easy]
LeetCode: 205 - https://leetcode.com/problems/isomorphic-strings/

--- PROBLEM STATEMENT ---
Given two strings s and t, determine if they are isomorphic. Two strings are
isomorphic if the characters in s can be replaced to get t. All occurrences of a
character must be replaced with another character while preserving the order of
characters. No two characters may map to the same character, but a character may
map to itself (the mapping must be a one-to-one bijection).

Constraints:
- 1 <= s.length <= 5 * 10^4
- t.length == s.length
- s and t consist of any valid ASCII characters.

Example:
  Input:  s = "egg",  t = "add"
  Output: true        (e->a, g->d; consistent and bijective)
  Input:  s = "foo",  t = "bar"
  Output: false       (o would need to map to both 'a' and 'r')

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every character position I could scan the rest of the string to verify that
wherever the same source character appears, the target character is identical, and
vice-versa for the reverse direction. That means for each index I do a linear scan,
giving O(n^2) time. It works but it re-checks the same pairs repeatedly, so it's
wasteful for long strings. Space stays O(1) beyond the inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that isomorphism requires a consistent BIJECTION: each source
char maps to exactly one target char AND each target char is mapped from exactly one
source char. I walk both strings together keeping two maps (forward s->t and reverse
t->s). At each index I check that any previously recorded mapping agrees with the
current pair; if either direction conflicts I return false. One pass, O(n) time.
*/

import java.util.HashMap;
import java.util.Map;

class IsomorphicStrings {
    public boolean isIsomorphic(String s, String t) {
        // Lengths are guaranteed equal by constraints, but guard anyway.
        if (s.length() != t.length()) return false;

        // forward maps a char in s -> the char it must become in t.
        Map<Character, Character> forward = new HashMap<>();
        // reverse maps a char in t -> the char in s it came from (ensures bijection).
        Map<Character, Character> reverse = new HashMap<>();

        for (int i = 0; i < s.length(); i++) {
            char a = s.charAt(i); // current source char
            char b = t.charAt(i); // current target char

            // If a already has a mapping, it must agree with b.
            if (forward.containsKey(a)) {
                if (forward.get(a) != b) return false; // conflict: a maps to two chars
            } else {
                forward.put(a, b); // record new forward mapping
            }

            // If b already is a target, it must originate from a (one-to-one check).
            if (reverse.containsKey(b)) {
                if (reverse.get(b) != a) return false; // two source chars map to same b
            } else {
                reverse.put(b, a); // record new reverse mapping
            }
        }
        // No conflicts in either direction => valid bijection => isomorphic.
        return true;
    }

    public static void main(String[] args) {
        IsomorphicStrings sol = new IsomorphicStrings();
        System.out.println(sol.isIsomorphic("egg", "add"));   // true
        System.out.println(sol.isIsomorphic("foo", "bar"));   // false
        System.out.println(sol.isIsomorphic("paper", "title")); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(k) where k is the alphabet size (bounded, so effectively O(1)).
   TIPS/GOTCHAS: You MUST check both directions; a single forward map wrongly accepts "ab" -> "aa". */
