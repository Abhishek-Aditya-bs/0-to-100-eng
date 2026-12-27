/*
Problem 54: Ransom Note  [Arrays & Hashing | Easy]
LeetCode: 383 - https://leetcode.com/problems/ransom-note/

--- PROBLEM STATEMENT ---
Given two strings ransomNote and magazine, return true if ransomNote can be
constructed by using the letters from magazine, and false otherwise. Each letter
in magazine can be used at most once.

Constraints:
- 1 <= ransomNote.length, magazine.length <= 10^5
- ransomNote and magazine consist of lowercase English letters.

Example:
  Input:  ransomNote = "aa", magazine = "aab"
  Output: true
  ("aa" needs two a's; magazine supplies two a's)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each character of ransomNote, search through a mutable copy of magazine for a
matching letter and "cross it out" so it can't be reused; if a needed letter can't
be found, return false. This consuming-search approach is O(noteLen * magLen) time
and clumsy because of the in-place deletions.

--- OPTIMAL (how I'd explain it in an interview) ---
Because both strings are lowercase letters, I count letter frequencies of magazine
in a 26-element array (one pass). Then I scan ransomNote, decrementing the count for
each needed letter; if any count drops below zero, magazine lacks enough of that
letter, so I return false immediately. If I finish, every letter was covered, return
true. Time O(noteLen + magLen), space O(26).
*/

class RansomNote {

    static boolean canConstruct(String ransomNote, String magazine) {
        int[] supply = new int[26];
        // Tally how many of each letter the magazine provides.
        for (char c : magazine.toCharArray()) {
            supply[c - 'a']++;
        }
        // Consume letters needed by the note; fail if any runs out.
        for (char c : ransomNote.toCharArray()) {
            if (--supply[c - 'a'] < 0) {
                return false; // not enough of this letter in the magazine
            }
        }
        return true; // every required letter was available
    }

    public static void main(String[] args) {
        System.out.println(canConstruct("aa", "aab"));  // true
        System.out.println(canConstruct("aa", "ab"));   // false
    }
}

/* COMPLEXITY: Time O(noteLen + magLen), Space O(26)=O(1).
   TIPS/GOTCHAS: Count magazine first, then decrement; pre-decrement and check < 0 to fail fast. */
