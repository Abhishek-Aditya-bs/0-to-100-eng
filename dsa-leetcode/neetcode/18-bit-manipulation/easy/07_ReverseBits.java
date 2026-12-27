/*
Problem 07: Reverse Bits  [Bit Manipulation | Easy]
LeetCode: 190 - https://leetcode.com/problems/reverse-bits/

--- PROBLEM STATEMENT ---
Reverse the bits of a given 32-bit unsigned integer.

Note: In Java there is no unsigned int type; the input is given as a signed
integer whose bit pattern is treated as unsigned. The bit pattern is the same
regardless of signedness.

Constraints:
  - The input must be a binary string of length 32.

Example:
  Input:  n = 43261596  (00000010100101000001111010011100)
  Output: 964176192     (00111001011110000010100101000000)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build the result by iterating 32 times: read the lowest bit of n, push it into
the result by left-shifting the result and OR-ing the bit in, then right-shift n.
This walks every bit once - O(32) = O(1). It is the standard, easy-to-explain
loop solution.

--- OPTIMAL (how I'd explain it in an interview) ---
The 32-iteration loop is already optimal for a single call (constant time). If
many numbers must be reversed, a divide-and-conquer mask swap is faster: swap
adjacent bits, then 2-bit groups, then nibbles, bytes, and halves using masks
like 0x55555555, 0x33333333, 0x0f0f0f0f - reversing in O(log 32) = 5 steps with
no loop. Below I show the clean, interview-friendly loop.
*/

class ReverseBits {
    // treat n's bit pattern as unsigned 32-bit and reverse it
    static int reverseBits(int n) {
        int result = 0;
        for (int i = 0; i < 32; i++) {
            result <<= 1;            // make room for the next bit
            result |= (n & 1);       // append n's current lowest bit
            n >>>= 1;                // unsigned shift to expose next bit
        }
        return result;
    }

    public static void main(String[] args) {
        System.out.println(reverseBits(43261596)); // 964176192
        System.out.println(reverseBits(1));        // -2147483648 (0x80000000)
    }
}

/* COMPLEXITY: Time O(32) = O(1), Space O(1).
   TIPS/GOTCHAS: Use >>> (unsigned right shift), not >>, or the sign bit gets
   replicated and corrupts the result for "negative"-pattern inputs. */
