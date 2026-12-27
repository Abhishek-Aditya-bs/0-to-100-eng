/*
Problem 02: Sum of Two Integers  [Bit Manipulation | Medium]
LeetCode: 371 - https://leetcode.com/problems/sum-of-two-integers/

--- PROBLEM STATEMENT ---
Given two integers a and b, return the sum of the two integers without using the
operators + and -.

Constraints:
  -1000 <= a, b <= 1000

Example:
  Input:  a = 2, b = 3
  Output: 5

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Without arithmetic operators you could fall back to incrementing/decrementing in a loop:
to add b, repeatedly increment a by 1, b times (and decrement for negatives). That is
O(|b|) time and conceptually still "adds" one at a time, so it sidesteps the spirit of the
problem and is slow for larger magnitudes. It also gets awkward with mixed signs. We want
a true bitwise construction of addition instead.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary addition splits into a sum-without-carry and a carry. The XOR a ^ b gives the bitwise
sum ignoring carries, and (a & b) << 1 gives the carry bits shifted into their next position.
Repeat: set a = a ^ b, b = carry, until there is no carry (b == 0). Negative numbers work
automatically because Java ints are two's complement and overflow wraps. This runs in at most
32 iterations, so O(1) time and O(1) space.
*/

class SumOfTwoIntegers {
    public int getSum(int a, int b) {
        // Loop until there is no carry left to propagate.
        while (b != 0) {
            int carry = (a & b) << 1; // bits where both are 1 produce a carry one position left
            a = a ^ b;                // sum without carry
            b = carry;                // feed carry back in as the new addend
        }
        return a;
    }

    public static void main(String[] args) {
        SumOfTwoIntegers s = new SumOfTwoIntegers();
        System.out.println(s.getSum(2, 3));   // 5
        System.out.println(s.getSum(-2, 3));  // 1
    }
}

/* COMPLEXITY: Time O(1) (<=32 iterations), Space O(1).
   TIPS/GOTCHAS: Relies on two's-complement wraparound for negatives; the loop terminates
   because the carry shifts left and eventually shifts out. */
