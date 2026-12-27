/*
Problem 06: Largest Odd Number in String  [Math & Geometry | Easy]
LeetCode: 1903 - https://leetcode.com/problems/largest-odd-number-in-string/

--- PROBLEM STATEMENT ---
You are given a string num, representing a large integer. Return the largest-valued odd
integer (as a string) that is a non-empty SUBSTRING of num, or an empty string "" if no
odd integer exists. The substring must be contiguous.
Constraints: 1 <= num.length <= 10^5; num consists of digits and represents no leading zeros.

Example:
  Input:  num = "52"
  Output: "5"   ("52" is even, "5" is the largest odd substring)
  (num = "4206" -> "" ; num = "35427" -> "35427")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every substring of num, filter those whose last digit is odd (so the value is odd),
and track the numerically largest. With O(n^2) substrings and big-integer comparisons this is
both slow and memory heavy for n up to 10^5, so it is impractical. We need to exploit the
structure of decimal numbers instead.

--- OPTIMAL (how I'd explain it in an interview) ---
A number is odd iff its last digit is odd. To maximize value we want the longest prefix that
ends in an odd digit, because keeping more leading digits (starting from index 0) always makes
a larger or equal number than dropping any from the left. So I scan from the right end and find
the rightmost odd digit at index i; the answer is the prefix num[0..i]. If no odd digit exists,
return "". This is a single O(n) pass with O(1) extra space.
*/

class LargestOddNumberInString {

    static String largestOddNumber(String num) {
        // Find the rightmost odd digit; the prefix up to it is the largest odd substring.
        for (int i = num.length() - 1; i >= 0; i--) {
            if ((num.charAt(i) - '0') % 2 == 1) {   // odd last digit -> odd number
                return num.substring(0, i + 1);     // keep all leading digits for max value
            }
        }
        return "";  // no odd digit at all
    }

    public static void main(String[] args) {
        System.out.println(largestOddNumber("52"));     // 5
        System.out.println(largestOddNumber("4206"));   // (empty)
        System.out.println(largestOddNumber("35427"));  // 35427
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (output substring aside).
   TIPS/GOTCHAS: Keep the WHOLE prefix up to the rightmost odd digit - don't trim leading
   digits, they only increase the value. Return "" when all digits are even. */
