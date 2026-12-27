/*
Problem 14: Armstrong Number  [Math & Geometry | Easy]
LeetCode: 1134 - https://leetcode.com/problems/armstrong-number/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an integer n, return true if and only if it is an Armstrong number.
The k-digit number n is an Armstrong number if and only if the sum of each of
its digits raised to the power k is equal to n. (Here k is the number of digits.)
Constraints: 1 <= n <= 10^8.

Example:
  Input: n = 153 -> Output: true
  (153 has k = 3 digits; 1^3 + 5^3 + 3^3 = 1 + 125 + 27 = 153.)
  Input: n = 123 -> Output: false  (1^3 + 2^3 + 3^3 = 36 != 123.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Convert the number to a string to learn its digit count k, then iterate the
characters again to accumulate the sum of each digit raised to k, and compare to
n. This is straightforward and O(k) time, but it allocates a String and does two
passes. The string conversion is unnecessary overhead.

--- OPTIMAL (how I'd explain it in an interview) ---
First count the number of digits k by repeatedly dividing a copy of n by 10 (or
log10). Then make a second pass extracting each digit with % 10 and / 10, raise
it to the power k, and accumulate the running sum; if it ever exceeds n we can
stop early. Finally compare the sum to the original n. This is pure integer math,
O(k) time and O(1) space, with no string allocation.
*/

class ArmstrongNumber {

    public boolean isArmstrong(int n) {
        // Pass 1: count digits k.
        int k = 0;
        int tmp = n;
        while (tmp > 0) {
            k++;
            tmp /= 10;
        }

        // Pass 2: sum each digit raised to the k-th power.
        long sum = 0;       // use long to avoid overflow during accumulation
        tmp = n;
        while (tmp > 0) {
            int digit = tmp % 10;          // extract least-significant digit
            sum += power(digit, k);        // add digit^k
            tmp /= 10;                     // drop that digit
            if (sum > n) return false;     // early exit: already too big
        }
        return sum == n;
    }

    // Simple integer exponentiation (k is tiny, <= 9 here).
    private long power(int base, int exp) {
        long result = 1;
        for (int i = 0; i < exp; i++) result *= base;
        return result;
    }

    public static void main(String[] args) {
        ArmstrongNumber sol = new ArmstrongNumber();
        System.out.println("153 -> " + sol.isArmstrong(153)); // true
        System.out.println("123 -> " + sol.isArmstrong(123)); // false
        System.out.println("9474 -> " + sol.isArmstrong(9474)); // true (9^4+4^4+7^4+4^4)
        System.out.println("9 -> " + sol.isArmstrong(9));       // true (single digit, 9^1=9)
    }
}

/* COMPLEXITY: Time O(k) where k = number of digits, Space O(1).
   TIPS/GOTCHAS: k is the digit COUNT, raised per-digit - not a fixed cube. Use long for the running sum to dodge int overflow on large inputs. */
