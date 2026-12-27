/*
Problem 03: Valid Palindrome II  [Two Pointers | Easy]
LeetCode: 680 - https://leetcode.com/problems/valid-palindrome-ii/

--- PROBLEM STATEMENT ---
Given a string s, return true if the s can be a palindrome after deleting AT MOST one
character from it.

Constraints:
  - 1 <= s.length <= 10^5
  - s consists of lowercase English letters.

Example:
  Input:  s = "abca"
  Output: true   (delete 'c' -> "aba", or delete 'b' -> "aca")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to try removing each character one at a time, producing n candidate
strings, and check whether any of them is a palindrome. Each palindrome check is O(n), and
there are n removals, so this is O(n^2) time and O(n) space per candidate string built.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers from both ends moving inward while characters match. At the first mismatch
you have exactly one deletion budget: the offending char must be either s[left] or s[right].
So check if the substring with left+1..right is a palindrome OR left..right-1 is a palindrome.
A helper does a plain two-pointer palindrome check on a range. This is O(n) because the
initial scan is linear and the helper runs at most once.
*/

class ValidPalindromeII {

    public boolean validPalindrome(String s) {
        int left = 0;
        int right = s.length() - 1;
        while (left < right) {
            if (s.charAt(left) != s.charAt(right)) {
                // first mismatch: try skipping the left char OR the right char
                return isPalindrome(s, left + 1, right) || isPalindrome(s, left, right - 1);
            }
            left++;
            right--;
        }
        return true; // already a palindrome, zero deletions used
    }

    // standard two-pointer palindrome check over the inclusive range [i, j]
    private boolean isPalindrome(String s, int i, int j) {
        while (i < j) {
            if (s.charAt(i) != s.charAt(j)) return false;
            i++;
            j--;
        }
        return true;
    }

    public static void main(String[] args) {
        ValidPalindromeII sol = new ValidPalindromeII();
        System.out.println(sol.validPalindrome("abca")); // true
        System.out.println(sol.validPalindrome("abc"));  // false
        System.out.println(sol.validPalindrome("aba"));  // true (no deletion needed)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: At the mismatch you must try BOTH deletions; the budget is "at most one", so an already-palindromic string returns true. */
