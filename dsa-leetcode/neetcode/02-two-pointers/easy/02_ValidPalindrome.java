/*
Problem 02: Valid Palindrome  [Two Pointers | Easy]
LeetCode: 125 - https://leetcode.com/problems/valid-palindrome/

--- PROBLEM STATEMENT ---
A phrase is a palindrome if, after converting all uppercase letters to lowercase and
removing all non-alphanumeric characters, it reads the same forward and backward.
Alphanumeric characters include letters and numbers. Given a string s, return true if it
is a palindrome, or false otherwise.

Constraints:
  - 1 <= s.length <= 2 * 10^5
  - s consists only of printable ASCII characters.

Example:
  Input:  s = "A man, a plan, a canal: Panama"
  Output: true   (cleaned: "amanaplanacanalpanama")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to build a cleaned string by filtering out non-alphanumeric chars and
lowercasing, then build its reverse and compare the two strings for equality. That is O(n)
time but uses O(n) extra space for the filtered string and its reverse.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers from both ends. Skip any non-alphanumeric characters by advancing the
pointers, then compare the lowercased characters at left and right. If they ever differ,
it is not a palindrome. Move inward until the pointers cross. This avoids building any new
string, achieving O(1) extra space while still O(n) time.
*/

class ValidPalindrome {

    public boolean isPalindrome(String s) {
        int left = 0;
        int right = s.length() - 1;
        while (left < right) {
            // skip non-alphanumeric characters from the left
            while (left < right && !Character.isLetterOrDigit(s.charAt(left))) left++;
            // skip non-alphanumeric characters from the right
            while (left < right && !Character.isLetterOrDigit(s.charAt(right))) right--;
            // compare case-insensitively
            if (Character.toLowerCase(s.charAt(left)) != Character.toLowerCase(s.charAt(right))) {
                return false;
            }
            left++;
            right--;
        }
        return true;
    }

    public static void main(String[] args) {
        ValidPalindrome sol = new ValidPalindrome();
        System.out.println(sol.isPalindrome("A man, a plan, a canal: Panama")); // true
        System.out.println(sol.isPalindrome("race a car"));                     // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Keep the inner skip loops guarded by left < right to avoid overrun; an empty/space-only string is a valid palindrome. */
