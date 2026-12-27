/*
Problem 20: Sum of Square Numbers  [Math & Geometry | Medium]
LeetCode: 633 - https://leetcode.com/problems/sum-of-square-numbers/

--- PROBLEM STATEMENT ---
Given a non-negative integer c, decide whether there exist two non-negative integers
a and b such that a^2 + b^2 = c.
Constraints: 0 <= c <= 2^31 - 1.
Example: Input c = 5  ->  Output true   (1^2 + 2^2 = 5)
         Input c = 3  ->  Output false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Loop a from 0 up to sqrt(c); for each a compute the remainder c - a*a and then loop b
from 0 upward checking if b*b equals that remainder. That nested search is roughly
O(c) and can also be done as a single loop computing sqrt of the remainder, but the
truly naive double loop is far too slow for c near 2^31.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers. Set lo = 0 and hi = floor(sqrt(c)). Compute sum = lo*lo + hi*hi
(use long to avoid overflow). If sum == c return true; if sum < c we need a larger
sum so increment lo; if sum > c we need a smaller sum so decrement hi. Continue while
lo <= hi. This is O(sqrt(c)) time and O(1) space and never overflows because we cap
hi at sqrt(c) and use long arithmetic.
*/

class SumOfSquareNumbers {
    public boolean judgeSquareSum(int c) {
        long lo = 0;
        long hi = (long) Math.sqrt(c);   // largest possible single term

        while (lo <= hi) {
            long sum = lo * lo + hi * hi; // long math avoids 32-bit overflow
            if (sum == c) {
                return true;              // found a^2 + b^2 == c
            } else if (sum < c) {
                lo++;                     // too small -> grow the lower term
            } else {
                hi--;                     // too big -> shrink the upper term
            }
        }
        return false;
    }

    public static void main(String[] args) {
        SumOfSquareNumbers s = new SumOfSquareNumbers();
        System.out.println(s.judgeSquareSum(5));  // expect true
        System.out.println(s.judgeSquareSum(3));  // expect false
    }
}

/* COMPLEXITY: Time O(sqrt(c)), Space O(1).
   TIPS/GOTCHAS: Use long for the squared sum (c up to 2^31-1); cap hi at floor(sqrt(c)). */
