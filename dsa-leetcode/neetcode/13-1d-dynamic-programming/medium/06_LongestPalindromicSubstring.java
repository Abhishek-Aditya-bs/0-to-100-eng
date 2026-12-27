/*
Problem 06: Longest Palindromic Substring  [1-D Dynamic Programming | Medium]
LeetCode: 5 - https://leetcode.com/problems/longest-palindromic-substring/

--- PROBLEM STATEMENT ---
Given a string s, return the longest substring of s that is a palindrome (reads the same
forwards and backwards). A substring is a contiguous sequence of characters.
Constraints: 1 <= s.length <= 1000; s consists of digits and English letters.

Example:
  Input:  s = "babad"
  Output: "bab"   ("aba" is also a valid answer)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates all O(n^2) substrings and checks each for the palindrome
property in O(n), giving O(n^3) time overall. We track the longest one that passes the
check. Correct but slow: for n=1000 that's a billion operations, so we want something
better.

--- OPTIMAL (how I'd explain it in an interview) ---
Use "expand around center". Every palindrome has a center: either a single character
(odd length) or a gap between two characters (even length), giving 2n-1 possible centers.
From each center, expand outward while the two ends match, recording the longest span seen.
This is O(n^2) time and O(1) extra space, and it's simpler than the 2-D DP table while
having the same asymptotic cost. (Manacher's algorithm would push it to O(n) but is rarely
expected in interviews.)
*/

class LongestPalindromicSubstring {

    public String longestPalindrome(String s) {
        if (s == null || s.length() < 1) return "";
        int start = 0, end = 0; // bounds of best palindrome found
        for (int i = 0; i < s.length(); i++) {
            int len1 = expand(s, i, i);     // odd-length center at i
            int len2 = expand(s, i, i + 1); // even-length center between i and i+1
            int len = Math.max(len1, len2);
            if (len > end - start + 1) {
                // recompute bounds from the center i and the winning length
                start = i - (len - 1) / 2;
                end = i + len / 2;
            }
        }
        return s.substring(start, end + 1);
    }

    // Expand outward from (left, right) while characters match; return palindrome length.
    private int expand(String s, int left, int right) {
        while (left >= 0 && right < s.length() && s.charAt(left) == s.charAt(right)) {
            left--;
            right++;
        }
        return right - left - 1; // length once the loop overshoots by one on each side
    }

    public static void main(String[] args) {
        LongestPalindromicSubstring s = new LongestPalindromicSubstring();
        System.out.println(s.longestPalindrome("babad")); // bab (or aba)
        System.out.println(s.longestPalindrome("cbbd"));   // bb
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1).
   TIPS/GOTCHAS: Remember BOTH center types (odd via expand(i,i), even via expand(i,i+1)).
   The bound recomputation start=i-(len-1)/2 handles odd/even uniformly. */
