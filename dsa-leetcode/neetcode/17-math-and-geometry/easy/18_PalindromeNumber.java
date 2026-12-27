/*
Problem 18: Palindrome Number  [Math & Geometry | Easy]
LeetCode: 9 - https://leetcode.com/problems/palindrome-number/

--- PROBLEM STATEMENT ---
Given an integer x, return true if x is a palindrome, and false otherwise.
An integer is a palindrome when it reads the same forward and backward (e.g. 121).
Constraints: -2^31 <= x <= 2^31 - 1.
Follow up: Could you solve it without converting the integer to a string?

Example:
  Input: x = 121  -> Output: true
  Input: x = -121 -> Output: false  (reads 121- backward, not equal)
  Input: x = 10   -> Output: false  (reads 01 backward)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Convert the integer to a string and compare it to its reverse, or two-pointer the
characters from both ends inward. This is clean and O(d) time, but it allocates a
String, which the follow-up explicitly asks us to avoid. Negative numbers are
immediately false because of the leading minus sign.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: we only need to reverse HALF of the number to compare. Negatives
are never palindromes, and any number ending in 0 (except 0 itself) cannot be one
because it would need a leading 0. We peel digits off the back of x and build a
reversed half, stopping once the reversed half becomes >= the remaining front half.
For even digit counts the two halves should match; for odd counts we drop the
middle digit (reverted/10). Pure integer math, O(d) time, O(1) space.
*/

class PalindromeNumber {

    public boolean isPalindrome(int x) {
        // Negatives are never palindromes; numbers ending in 0 (but not 0) can't be.
        if (x < 0 || (x % 10 == 0 && x != 0)) return false;

        int reverted = 0;
        // Build the reversed second half until it reaches/passes the first half.
        while (x > reverted) {
            reverted = reverted * 10 + x % 10; // append last digit of x to reverted
            x /= 10;                           // drop last digit of x
        }
        // Even length: x == reverted. Odd length: drop the middle digit via /10.
        return x == reverted || x == reverted / 10;
    }

    public static void main(String[] args) {
        PalindromeNumber sol = new PalindromeNumber();
        System.out.println("121  -> " + sol.isPalindrome(121));  // true
        System.out.println("-121 -> " + sol.isPalindrome(-121)); // false
        System.out.println("10   -> " + sol.isPalindrome(10));   // false
        System.out.println("12321-> " + sol.isPalindrome(12321));// true
        System.out.println("0    -> " + sol.isPalindrome(0));    // true
    }
}

/* COMPLEXITY: Time O(d) (d = number of digits), Space O(1) - no string used.
   TIPS/GOTCHAS: Reverse only half to avoid int overflow. Handle trailing-zero numbers and negatives up front; odd lengths need reverted/10. */
