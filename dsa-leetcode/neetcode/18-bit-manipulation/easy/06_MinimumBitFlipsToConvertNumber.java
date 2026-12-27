/*
Problem 06: Minimum Bit Flips to Convert Number  [Bit Manipulation | Easy]
LeetCode: 2220 - https://leetcode.com/problems/minimum-bit-flips-to-convert-number/

--- PROBLEM STATEMENT ---
A bit flip of a number x changes a single bit of its binary representation from
0 to 1 or from 1 to 0. Given two integers `start` and `goal`, return the minimum
number of bit flips required to convert start into goal.

Constraints:
  - 0 <= start, goal <= 10^9

Example:
  Input:  start = 10, goal = 7
  Output: 3
  Explanation: 10 = 1010, 7 = 0111. Flip the 1st, 3rd, and 4th bits (from LSB)
  to get 0111. Three flips.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compare the two numbers bit by bit: for each of the 32 positions, extract the
bit from start and from goal, and increment a counter whenever they differ. This
is O(32) = O(1) but requires explicit shifting/masking at every position.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of differing bit positions between start and goal is exactly the
popcount of their XOR. XOR yields a 1 in every position where the two numbers
disagree, so Integer.bitCount(start ^ goal) gives the answer directly in one
expression. Constant time.
*/

class MinimumBitFlipsToConvertNumber {
    static int minBitFlips(int start, int goal) {
        // XOR marks every differing bit with a 1; count those 1s
        return Integer.bitCount(start ^ goal);
    }

    public static void main(String[] args) {
        System.out.println(minBitFlips(10, 7)); // 3
        System.out.println(minBitFlips(3, 4));  // 3  (011 vs 100)
    }
}

/* COMPLEXITY: Time O(1) (fixed 32-bit width), Space O(1).
   TIPS/GOTCHAS: "min flips to convert" == "count of differing bits" == popcount
   of the XOR; this is the canonical Hamming-distance trick. */
