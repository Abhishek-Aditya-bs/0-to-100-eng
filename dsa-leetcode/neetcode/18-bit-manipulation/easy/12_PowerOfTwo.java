/*
Problem 12: Power of Two  [Bit Manipulation | Easy]
LeetCode: 231 - https://leetcode.com/problems/power-of-two/

--- PROBLEM STATEMENT ---
Given an integer n, return true if it is a power of two, otherwise return false.
An integer n is a power of two if there exists an integer x such that n == 2^x.

Constraints:
- -2^31 <= n <= 2^31 - 1

Example:
  Input:  n = 16
  Output: true   (16 == 2^4)

  Input:  n = 3
  Output: false  (3 is not 2^x for any integer x)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly divide n by 2 as long as it is even; if you ever hit a remainder
(n % 2 != 0 while n > 1) it is not a power of two, and if you reach exactly 1 it
is. Equivalently, keep multiplying a counter by 2 until you meet or exceed n.
Both are O(log n) time and O(1) space. Correct, but they use a loop and explicit
arithmetic where a single bit trick would do.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a positive power of two has EXACTLY ONE set bit in its binary form
(1, 10, 100, ...). Subtracting 1 from such a number flips that single bit to 0
and turns all lower bits to 1, so n and n-1 share no common bits. Therefore
n > 0 AND (n & (n - 1)) == 0 is true precisely for powers of two. The n > 0 guard
is essential to reject 0 and all negatives. This is O(1) time and O(1) space with
a single bitwise AND.
*/

class PowerOfTwo {

    // A power of two has exactly one set bit; clearing the lowest set bit yields 0.
    static boolean isPowerOfTwo(int n) {
        // n must be positive (rules out 0 and negatives), and n & (n-1) clears the
        // lowest set bit -- for a single-bit number this leaves exactly 0.
        return n > 0 && (n & (n - 1)) == 0;
    }

    public static void main(String[] args) {
        // Example 1: 16 = 2^4 -> true
        System.out.println("isPowerOfTwo(16) = " + isPowerOfTwo(16)); // true

        // Example 2: 3 is not a power of two -> false
        System.out.println("isPowerOfTwo(3) = " + isPowerOfTwo(3));   // false

        // Edge cases: 1 = 2^0 -> true; 0 and negatives -> false
        System.out.println("isPowerOfTwo(1) = " + isPowerOfTwo(1));   // true
        System.out.println("isPowerOfTwo(0) = " + isPowerOfTwo(0));   // false
        System.out.println("isPowerOfTwo(-16) = " + isPowerOfTwo(-16)); // false
    }
}

/* COMPLEXITY: Time O(1), Space O(1).
   TIPS/GOTCHAS: Never forget the n > 0 guard -- without it, 0 passes (0 & -1 == 0)
   and negatives can misbehave. n & (n-1) is the universal "clear lowest set bit" trick. */
