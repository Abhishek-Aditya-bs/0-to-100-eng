/*
Problem 12: Power of Four  [Math & Geometry | Easy]
LeetCode: 342 - https://leetcode.com/problems/power-of-four/

--- PROBLEM STATEMENT ---
Given an integer n, return true if it is a power of four. Otherwise, return false.
An integer n is a power of four if there exists an integer x such that n == 4^x.
Constraints: -2^31 <= n <= 2^31 - 1.
Follow up: Could you solve it without loops/recursion?

Example:
  Input: n = 16  -> Output: true   (4^2 = 16)
  Input: n = 5   -> Output: false
  Input: n = 1   -> Output: true   (4^0 = 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to repeatedly divide n by 4 as long as it is divisible by 4,
then check whether we land exactly on 1. We first reject non-positive numbers.
Each division shrinks n by a factor of 4, so the loop runs O(log4 n) times and
uses O(1) space. This works fine but uses a loop, which the follow-up asks us to
avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
A power of four is a special case of a power of two. First insight: it must be
positive and have exactly one set bit, i.e. (n & (n-1)) == 0, which identifies
powers of two. Second insight: among powers of two, the powers of four have their
single set bit in an EVEN position (bits 0, 2, 4, ...). The mask 0x55555555
(binary ...0101) has 1s in exactly those even positions, so (n & 0x55555555) != 0
confirms the bit sits in an even slot. Combining both checks gives an O(1)
branchless test. (An alternative: powers of four satisfy (n - 1) % 3 == 0.)
*/

class PowerOfFour {

    // O(1) bit-manipulation check, no loops/recursion (satisfies follow-up).
    public boolean isPowerOfFour(int n) {
        // 1) Must be positive.
        // 2) (n & (n - 1)) == 0 -> exactly one set bit -> power of two.
        // 3) (n & 0x55555555) != 0 -> that single bit lies in an even position -> power of four.
        return n > 0 && (n & (n - 1)) == 0 && (n & 0x55555555) != 0;
    }

    public static void main(String[] args) {
        PowerOfFour sol = new PowerOfFour();
        System.out.println("16 -> " + sol.isPowerOfFour(16)); // true
        System.out.println("5  -> " + sol.isPowerOfFour(5));  // false
        System.out.println("1  -> " + sol.isPowerOfFour(1));  // true
        System.out.println("64 -> " + sol.isPowerOfFour(64)); // true (4^3)
        System.out.println("8  -> " + sol.isPowerOfFour(8));  // false (power of 2, not 4)
    }
}

/* COMPLEXITY: Time O(1), Space O(1).
   TIPS/GOTCHAS: Power-of-two test alone is not enough (8 passes it); the even-bit mask 0x55555555 distinguishes powers of four. Reject n <= 0 first. */
