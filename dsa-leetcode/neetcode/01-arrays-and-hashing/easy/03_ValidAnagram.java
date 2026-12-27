/*
Problem 03: Valid Anagram  [Arrays & Hashing | Easy]
LeetCode: 242 - https://leetcode.com/problems/valid-anagram/

--- PROBLEM STATEMENT ---
Given two strings s and t, return true if t is an anagram of s, and false otherwise.
An anagram is a word formed by rearranging the letters of another, using all original
letters exactly once.

Constraints:
  - 1 <= s.length, t.length <= 5 * 10^4
  - s and t consist of lowercase English letters.
  Follow-up: how would you adapt if inputs contained Unicode characters?

Example:
  Input:  s = "anagram", t = "nagaram"
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is to sort both strings and compare them for equality: if they are
anagrams, their sorted character sequences are identical. Sorting is easy to reason
about and uses little extra logic. The cost is O(n log n) time for the sort and O(n)
space (or O(1) if sorting in place on char arrays), which is fine but not optimal.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that two strings are anagrams exactly when they have the same
character frequencies. Since the alphabet is fixed (26 lowercase letters), I use a
size-26 integer count array: increment counts for s and decrement for t in one combined
pass. If any count is non-zero at the end (or if lengths differ), they are not anagrams.
This gives O(n) time and O(1) space. For Unicode, swap the array for a HashMap.
*/

class ValidAnagram {

    public boolean isAnagram(String s, String t) {
        if (s.length() != t.length()) return false; // different lengths can't be anagrams
        int[] count = new int[26];                   // frequency delta for each letter a-z
        for (int i = 0; i < s.length(); i++) {       // lengths are equal, one loop covers both
            count[s.charAt(i) - 'a']++;              // letter from s pushes the count up
            count[t.charAt(i) - 'a']--;              // matching letter from t pulls it back down
        }
        for (int c : count) {                        // after balancing, every count must be zero
            if (c != 0) return false;                // any leftover means a frequency mismatch
        }
        return true;                                 // perfectly balanced -> valid anagram
    }

    public static void main(String[] args) {
        ValidAnagram sol = new ValidAnagram();
        System.out.println(sol.isAnagram("anagram", "nagaram")); // true
        System.out.println(sol.isAnagram("rat", "car"));         // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed 26-slot array).  TIPS/GOTCHAS: Early-return on unequal lengths; the +/- on one shared array avoids two passes. Use a HashMap for Unicode follow-up. */
