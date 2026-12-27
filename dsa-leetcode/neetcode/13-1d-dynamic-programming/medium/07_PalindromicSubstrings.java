/*
Problem 07: Palindromic Substrings  [1-D Dynamic Programming | Medium]
LeetCode: 647 - https://leetcode.com/problems/palindromic-substrings/

--- PROBLEM STATEMENT ---
Given a string s, return the total number of palindromic substrings in it. A substring is
a contiguous sequence of characters; substrings that occur at different start/end indices
count as distinct even if their text is identical.
Constraints: 1 <= s.length <= 1000; s consists of lowercase English letters.

Example:
  Input:  s = "aaa"
  Output: 6      ("a","a","a","aa","aa","aaa")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach checks every one of the O(n^2) substrings and tests each for being a
palindrome in O(n), counting the ones that pass. That's O(n^3) time. It's straightforward
but does redundant character comparisons across overlapping substrings, so it's too slow
for n near 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
Use "expand around center". There are 2n-1 centers (n single-char odd centers, n-1 gap
even centers). From each center, expand outward while both ends match; every successful
expansion step is itself a new palindromic substring, so I just increment a counter on
each valid expansion. Summing over all centers gives the total in O(n^2) time and O(1)
space, avoiding the redundant rechecks of the brute force.
*/

class PalindromicSubstrings {

    public int countSubstrings(String s) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            count += expand(s, i, i);     // odd-length palindromes centered at i
            count += expand(s, i, i + 1); // even-length palindromes centered between i,i+1
        }
        return count;
    }

    // Count palindromes expanding outward from (left, right).
    private int expand(String s, int left, int right) {
        int c = 0;
        while (left >= 0 && right < s.length() && s.charAt(left) == s.charAt(right)) {
            c++;       // current [left, right] window is a palindrome
            left--;
            right++;
        }
        return c;
    }

    public static void main(String[] args) {
        PalindromicSubstrings s = new PalindromicSubstrings();
        System.out.println(s.countSubstrings("aaa"));  // 6
        System.out.println(s.countSubstrings("abc"));  // 3
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1).
   TIPS/GOTCHAS: Same center-expansion skeleton as Longest Palindromic Substring, but here
   we COUNT each successful expansion instead of tracking the longest span. */
