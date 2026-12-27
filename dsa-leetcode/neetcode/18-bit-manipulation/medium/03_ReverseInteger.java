/*
Problem 03: Reverse Integer  [Bit Manipulation | Medium]
LeetCode: 7 - https://leetcode.com/problems/reverse-integer/

--- PROBLEM STATEMENT ---
Given a signed 32-bit integer x, return x with its digits reversed. If reversing x causes
the value to go outside the signed 32-bit integer range [-2^31, 2^31 - 1], then return 0.
Assume the environment does not allow you to store 64-bit integers (signed or unsigned).

Constraints:
  -2^31 <= x <= 2^31 - 1   (i.e. -2147483648 .. 2147483647)

Example:
  Input:  x = 123
  Output: 321
  Input:  x = -123  ->  -321
  Input:  x = 120   ->  21

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward idea is to convert the integer to a string, reverse the characters
(handling the sign separately), parse it back, and then check it against the 32-bit range.
That works and is O(d) over the digit count, but it leans on string allocation and parsing,
and you still must guard against overflow at parse time. The interesting constraint here is
doing it purely numerically without a wider 64-bit accumulator.

--- OPTIMAL (how I'd explain it in an interview) ---
Pop digits off the end with x % 10 and push them onto a result with result = result * 10 + digit.
The key is detecting overflow BEFORE it happens, using only 32-bit values: before multiplying,
check if result > INT_MAX/10 (or == and the next digit would exceed the last allowed digit),
and symmetrically for the negative bound; if so, return 0. Java's % keeps the sign of the
dividend, so negatives reverse naturally. This is O(number of digits) time, O(1) space.
*/

class ReverseInteger {
    public int reverse(int x) {
        int result = 0;
        while (x != 0) {
            int digit = x % 10; // last digit; keeps sign (e.g. -123 % 10 = -3)
            x /= 10;

            // Overflow check using only 32-bit ints, BEFORE doing result*10+digit.
            if (result > Integer.MAX_VALUE / 10 ||
               (result == Integer.MAX_VALUE / 10 && digit > 7)) return 0; // 2147483647 ends in 7
            if (result < Integer.MIN_VALUE / 10 ||
               (result == Integer.MIN_VALUE / 10 && digit < -8)) return 0; // -2147483648 ends in 8

            result = result * 10 + digit;
        }
        return result;
    }

    public static void main(String[] args) {
        ReverseInteger s = new ReverseInteger();
        System.out.println(s.reverse(123));         // 321
        System.out.println(s.reverse(-123));        // -321
        System.out.println(s.reverse(1534236469));  // 0 (overflows)
    }
}

/* COMPLEXITY: Time O(log10(x)) ~ number of digits, Space O(1).
   TIPS/GOTCHAS: Check overflow BEFORE multiplying; the digit-boundary cases use the last
   digit of INT_MAX (7) and INT_MIN (8). Java's % preserves the dividend's sign. */
