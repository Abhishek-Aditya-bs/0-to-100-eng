/*
Problem 05: Is Subsequence  [Arrays & Hashing | Easy]
LeetCode: 392 - https://leetcode.com/problems/is-subsequence/

--- PROBLEM STATEMENT ---
Given two strings s and t, return true if s is a subsequence of t, and false otherwise.
A subsequence of a string is a new string formed by deleting some (possibly zero)
characters without disturbing the relative order of the remaining characters
(e.g. "ace" is a subsequence of "abcde").

Constraints:
  - 0 <= s.length <= 100
  - 0 <= t.length <= 10^4
  - s and t consist only of lowercase English letters.

Example:
  Input:  s = "abc", t = "ahbgdc"
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to try to match s against t by, for each character of s, searching
forward in t from the last matched position; or even enumerate subsequences. The clean
naive framing is recursion: match the first char of s against t and recurse on the rest.
This still works but can be expressed more simply, and the recursive/branching version
risks redundant work; the practical bound is O(|s| + |t|) when written carefully.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is greedy two-pointer matching: walk one pointer through t, and advance
a second pointer through s only when the current characters match. Because order must be
preserved, greedily consuming the earliest matching character in t is always safe. If
the s pointer reaches the end of s, every character was matched in order, so return true.
This is a single linear pass: O(|t|) time and O(1) space.
*/

class IsSubsequence {

    public boolean isSubsequence(String s, String t) {
        int i = 0;                                   // pointer into s (chars we still need to match)
        for (int j = 0; j < t.length() && i < s.length(); j++) { // scan t left to right
            if (s.charAt(i) == t.charAt(j)) {        // current needed char found in t
                i++;                                 // advance s; this char is matched in order
            }
        }
        return i == s.length();                      // matched all of s -> it's a subsequence
    }

    public static void main(String[] args) {
        IsSubsequence sol = new IsSubsequence();
        System.out.println(sol.isSubsequence("abc", "ahbgdc"));  // true
        System.out.println(sol.isSubsequence("axc", "ahbgdc"));  // false
    }
}

/* COMPLEXITY: Time O(|t|), Space O(1).  TIPS/GOTCHAS: Greedy two pointers; only advance the s pointer on a match. Empty s is trivially a subsequence (returns true). */
