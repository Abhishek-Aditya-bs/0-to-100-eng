/*
Problem 14: Palindrome Permutation  [Arrays & Hashing | Easy]
LeetCode: 266 - https://leetcode.com/problems/palindrome-permutation/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s, determine whether SOME permutation of its characters can form a
palindrome. Return true if at least one arrangement is a palindrome, otherwise false.

Constraints:
- 1 <= s.length <= 5000
- s consists of lowercase English letters.

Example:
  Input:  s = "code"      Output: false
  Input:  s = "aab"       Output: true   (e.g. "aba")
  Input:  s = "carerac"   Output: true   (e.g. "racecar")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The literal brute force is to generate every permutation of s and test each for being a
palindrome, returning true on the first hit. That is factorial O(n! * n) time and is
hopelessly slow beyond tiny strings, so it is purely conceptual. Even a smarter naive
version that counts each character with nested scans is O(n^2). We can do far better.

--- OPTIMAL (how I'd explain it in an interview) ---
A string can be rearranged into a palindrome iff at most one character has an odd count
(that lone odd char sits in the middle; everything else pairs symmetrically). So I count
character frequencies in one pass and then count how many are odd. I can even avoid a
final scan by toggling membership in a HashSet/bit-mask as I go: add the char if absent,
remove it if present, and at the end the set size (number of odd-count chars) must be <= 1.
That is O(n) time and O(1) space since the alphabet is fixed.
*/

import java.util.HashSet;

class PalindromePermutation {
    public boolean canPermutePalindrome(String s) {
        // Track characters currently seen an ODD number of times.
        HashSet<Character> oddChars = new HashSet<>();
        for (char c : s.toCharArray()) {
            if (oddChars.contains(c)) {
                oddChars.remove(c);  // this char's count became even -> drop it
            } else {
                oddChars.add(c);     // this char's count became odd -> track it
            }
        }
        // Palindrome possible iff at most one character has an odd count.
        return oddChars.size() <= 1;
    }

    public static void main(String[] args) {
        PalindromePermutation sol = new PalindromePermutation();
        System.out.println(sol.canPermutePalindrome("code"));    // false
        System.out.println(sol.canPermutePalindrome("aab"));     // true
        System.out.println(sol.canPermutePalindrome("carerac")); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (alphabet bounded by 26).  TIPS/GOTCHAS: The rule is
   "at most one" odd-count char (handles both even- and odd-length palindromes). */
