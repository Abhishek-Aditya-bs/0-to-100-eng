/*
Problem 10: Bitwise AND of Numbers Range  [Bit Manipulation | Medium]
LeetCode: 201 - https://leetcode.com/problems/bitwise-and-of-numbers-range/

--- PROBLEM STATEMENT ---
Given two integers left and right that represent the range [left, right], return the bitwise
AND of all numbers in this range, inclusive.

Constraints:
  0 <= left <= right <= 2^31 - 1

Example:
  Input:  left = 5, right = 7
  Output: 4
  (5=101, 6=110, 7=111 -> 101 & 110 & 111 = 100 = 4)
  Input:  left = 0, right = 0  ->  0
  Input:  left = 1, right = 2147483647  ->  0

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Loop i from left to right, AND-ing every value into an accumulator. This is O(right - left)
time, which can be up to ~2^31 iterations when the range is huge - effectively a timeout.
It also redundantly recomputes a result that, once it hits 0, can never recover. We need to
reason about which bits can possibly survive the AND across the whole range.

--- OPTIMAL (how I'd explain it in an interview) ---
The AND over a range keeps only the bits that are identical (and 1) across every number, which
is exactly the common binary prefix of left and right; all lower bits flip somewhere in between
and become 0. So shift both left and right right by one until they are equal, counting the shifts,
then shift the common value back left by that count to restore the trailing zeros. Equivalently,
repeatedly clear right's lowest set bit (right &= right - 1) until right <= left. Both are
O(number of bits) = O(32). O(1) space.
*/

class BitwiseANDOfNumbersRange {
    public int rangeBitwiseAnd(int left, int right) {
        int shift = 0;
        // Strip differing low bits until left and right share the same prefix.
        while (left < right) {
            left >>= 1;
            right >>= 1;
            shift++;
        }
        // Restore the common prefix to its original position; low bits are all 0.
        return left << shift;
    }

    public static void main(String[] args) {
        BitwiseANDOfNumbersRange s = new BitwiseANDOfNumbersRange();
        System.out.println(s.rangeBitwiseAnd(5, 7));            // 4
        System.out.println(s.rangeBitwiseAnd(0, 0));            // 0
        System.out.println(s.rangeBitwiseAnd(1, 2147483647));   // 0
    }
}

/* COMPLEXITY: Time O(32) (bit width), Space O(1).
   TIPS/GOTCHAS: The result is the common binary prefix of left and right padded with zeros.
   Alternative: while (right > left) right &= right - 1; return right & left. */
