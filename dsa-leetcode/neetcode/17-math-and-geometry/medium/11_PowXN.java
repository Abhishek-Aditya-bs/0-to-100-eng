/*
Problem 11: Pow(x, n)  [Math & Geometry | Medium]
LeetCode: 50 - https://leetcode.com/problems/powx-n/

--- PROBLEM STATEMENT ---
Implement pow(x, n), which calculates x raised to the power n (x^n).
Constraints: -100.0 < x < 100.0; -2^31 <= n <= 2^31 - 1; n is an integer;
either x != 0 or n > 0; result guaranteed in range [-10^4, 10^4].
Example: Input x = 2.00000, n = 10  ->  Output 1024.00000
         Input x = 2.00000, n = -2  ->  Output 0.25000

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive way is to multiply x by itself |n| times in a loop, accumulating a
running product, and take the reciprocal at the end if n is negative. That is
O(n) time and O(1) space. The problem is that n can be up to ~2^31, so a linear
loop is far too slow and would time out. We need something logarithmic.

--- OPTIMAL (how I'd explain it in an interview) ---
Use fast exponentiation (binary/exponentiation by squaring). The key insight is
x^n = (x^2)^(n/2) when n is even, and x * x^(n-1) when n is odd. So I repeatedly
square the base and halve the exponent, multiplying the answer by the current base
whenever the current exponent bit is 1. This runs in O(log n). For negative n, I
convert n to a long (to avoid overflow on Integer.MIN_VALUE), negate it, and take
the reciprocal of the result.
*/

class PowXN {
    public double myPow(double x, int n) {
        // Promote to long so negating Integer.MIN_VALUE does not overflow.
        long exp = n;
        if (exp < 0) {            // x^-n == 1 / x^n
            x = 1 / x;
            exp = -exp;
        }
        double result = 1.0;
        // Exponentiation by squaring: process each bit of exp.
        while (exp > 0) {
            if ((exp & 1) == 1) { // current lowest bit set -> multiply in current base
                result *= x;
            }
            x *= x;               // square the base for the next bit
            exp >>= 1;            // move to next bit
        }
        return result;
    }

    public static void main(String[] args) {
        PowXN s = new PowXN();
        System.out.println(s.myPow(2.0, 10));  // expect 1024.0
        System.out.println(s.myPow(2.0, -2));  // expect 0.25
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Cast n to long before negating to dodge Integer.MIN_VALUE overflow;
   negative exponent => invert x first then treat exponent as positive. */
