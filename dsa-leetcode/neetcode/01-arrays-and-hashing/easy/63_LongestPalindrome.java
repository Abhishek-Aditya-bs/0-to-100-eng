/*
Problem 63: Longest Palindrome  [Arrays & Hashing | Easy]
LeetCode: 409 - https://leetcode.com/problems/longest-palindrome/

--- PROBLEM STATEMENT ---
Given a string `s` consisting of lowercase and/or uppercase English letters, return the
length of the LONGEST palindrome that can be built using those letters. Letters are
case-sensitive ('A' and 'a' count as different characters). You are not required to use all
the letters; you just want the longest palindrome you can form.

Constraints:
- 1 <= s.length <= 2000
- s consists of lowercase and/or uppercase English letters.

Example:
  Input:  s = "abccccdd"
  Output: 7
  Explanation: One longest palindrome is "dccaccd", length 7.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually I could try generating palindromic arrangements and check lengths, but the
combinatorial space is enormous and pointless. The cleaner naive idea is still to count
characters — there is no useful slower brute force; the counting argument below is the
intended approach.

--- OPTIMAL (how I'd explain it in an interview) ---
A palindrome uses each character an even number of times, with at most ONE character allowed
to sit in the exact middle an odd number of times. So I count the frequency of every
character. For each frequency I add the largest even number <= it (freq minus freq%2) to the
length. If ANY character had an odd frequency, I can place one such character in the center,
so I add 1 to the total. One pass to count, one pass over the counts. O(n) time, O(1) space.
*/

import java.util.*;

class LongestPalindrome {

    static int longestPalindrome(String s) {
        // Frequency of each character (case-sensitive, so use a map for full ASCII letters).
        Map<Character, Integer> freq = new HashMap<>();
        for (char c : s.toCharArray()) freq.merge(c, 1, Integer::sum);

        int length = 0;
        boolean hasOdd = false; // did we see any character with an odd count?
        for (int count : freq.values()) {
            length += count - (count % 2);     // add the largest even portion of this count
            if (count % 2 == 1) hasOdd = true; // an odd count leaves a spare char
        }
        // One leftover odd character can sit in the very center of the palindrome.
        if (hasOdd) length += 1;
        return length;
    }

    public static void main(String[] args) {
        System.out.println(longestPalindrome("abccccdd")); // 7
        System.out.println(longestPalindrome("a"));        // 1
        System.out.println(longestPalindrome("bb"));       // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (at most 52 distinct letters).  TIPS/GOTCHAS: Case-sensitive;
   add only even portions, then +1 if ANY odd count exists (single center character). */
