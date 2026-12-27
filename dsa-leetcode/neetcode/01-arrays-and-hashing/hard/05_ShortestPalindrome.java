/*
Problem 05: Shortest Palindrome  [Arrays & Hashing | Hard]
LeetCode: 214 - https://leetcode.com/problems/shortest-palindrome/

--- PROBLEM STATEMENT ---
Given a string s, you may convert it to a palindrome by adding characters IN FRONT
of it. Return the shortest palindrome you can form this way.
Constraints: 0 <= s.length <= 5*10^4; s consists of lowercase English letters.

Example:
  Input:  s = "aacecaaa"
  Output: "aaacecaaa"
  (longest palindromic PREFIX is "aacecaa"; reverse the trailing "a" and prepend)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Find the longest prefix of s that is itself a palindrome. Try the whole string,
then shrink by one character, checking each candidate prefix for palindrome-ness in
O(n). Once found (say length p), take the remaining suffix s[p..], reverse it, and
prepend. Checking each of n prefixes at O(n) each is O(n^2), which is too slow for
n = 5*10^4.

--- OPTIMAL (how I'd explain it in an interview) ---
The longest palindromic PREFIX of s equals the longest prefix of s that is also a
suffix of reverse(s). Build the string t = s + '#' + reverse(s) where '#' is a
separator not in the alphabet, then compute the KMP failure (longest
proper-prefix-suffix) array on t. The last value, lps[t.length-1], is exactly the
length of the longest palindromic prefix of s. The characters of s beyond that
length, reversed, must be prepended. This is O(n) time and space.
*/

class ShortestPalindrome {

    public String shortestPalindrome(String s) {
        if (s == null || s.length() <= 1) return s;

        String rev = new StringBuilder(s).reverse().toString();
        // Separator '#' prevents overlap counting across the boundary.
        String combined = s + "#" + rev;

        int[] lps = buildLps(combined);
        // Longest palindromic prefix length = matched prefix/suffix at the end.
        int palPrefixLen = lps[combined.length() - 1];

        // The part of s NOT covered by the palindromic prefix, reversed, goes in front.
        String toPrepend = new StringBuilder(s.substring(palPrefixLen)).reverse().toString();
        return toPrepend + s;
    }

    // Standard KMP longest-proper-prefix-which-is-also-suffix table.
    private int[] buildLps(String p) {
        int n = p.length();
        int[] lps = new int[n];
        int len = 0; // length of the current matching prefix
        for (int i = 1; i < n; i++) {
            // Fall back while mismatch and we still have prefix to retract.
            while (len > 0 && p.charAt(i) != p.charAt(len)) {
                len = lps[len - 1];
            }
            if (p.charAt(i) == p.charAt(len)) {
                len++;
            }
            lps[i] = len;
        }
        return lps;
    }

    public static void main(String[] args) {
        ShortestPalindrome s = new ShortestPalindrome();
        System.out.println("Test 1: " + s.shortestPalindrome("aacecaaa")); // aaacecaaa
        System.out.println("Test 2: " + s.shortestPalindrome("abcd"));     // dcbabcd
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the combined string and the LPS array.
   TIPS/GOTCHAS: Use a separator ('#') between s and reverse(s) so the matched
   length never exceeds |s|. The KMP table's final entry IS the longest palindromic prefix. */
