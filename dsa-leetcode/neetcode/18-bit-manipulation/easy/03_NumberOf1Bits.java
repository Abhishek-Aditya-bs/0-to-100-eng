/*
Problem 03: Number of 1 Bits  [Bit Manipulation | Easy]
LeetCode: 191 - https://leetcode.com/problems/number-of-1-bits/

--- PROBLEM STATEMENT ---
Write a function that takes the binary representation of a positive integer `n`
and returns the number of set bits it has (also known as the Hamming weight).

Constraints:
  - 1 <= n <= 2^31 - 1

Example:
  Input:  n = 11   (binary 1011)
  Output: 3
  Explanation: The input has three set bits.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest method loops a fixed 32 times, each iteration checking the lowest
bit with (n & 1), adding it to a counter, and right-shifting n by 1. This is
O(32) = O(1) but always does the full 32 iterations regardless of how many bits
are actually set.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Brian Kernighan's trick: n & (n - 1) clears the lowest set bit of n. Repeat
until n becomes 0, counting how many times you cleared a bit. This loops only
once per set bit, so it is faster when few bits are set. (Integer.bitCount is
the built-in equivalent.) Either way it is constant time for a 32-bit int.
*/

class NumberOf1Bits {
    static int hammingWeight(int n) {
        int count = 0;
        while (n != 0) {
            n &= (n - 1);   // clears the lowest set bit
            count++;        // one set bit accounted for
        }
        return count;
    }

    public static void main(String[] args) {
        System.out.println(hammingWeight(11)); // 3  (1011)
        System.out.println(hammingWeight(128)); // 1  (10000000)
    }
}

/* COMPLEXITY: Time O(number of set bits) <= O(32) = O(1), Space O(1).
   TIPS/GOTCHAS: Use n & (n-1) (not a 32-iteration loop) to impress; in Java,
   right-shift the unsigned way (>>>) if you ever loop over negative ints. */
