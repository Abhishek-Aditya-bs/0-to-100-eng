/*
Problem 05: Valid Perfect Square  [Binary Search | Easy]
LeetCode: 367 - https://leetcode.com/problems/valid-perfect-square/

--- PROBLEM STATEMENT ---
Given a positive integer num, return true if num is a perfect square, or false otherwise.
A perfect square is an integer that is the square of an integer (e.g. 16 = 4*4).
You must not use any built-in library function such as sqrt.

Constraints:
  1 <= num <= 2^31 - 1

Example:
  Input:  num = 16
  Output: true   (4 * 4 == 16)
  Input:  num = 14
  Output: false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach tries every integer i from 1 upward, computing i*i and checking
whether it equals num, stopping once i*i exceeds num. This runs in O(sqrt(num)) time
and O(1) space. It is simple and correct but does a linear walk over candidate roots,
which is slower than necessary when num is large (up to ~2.1 billion).

--- OPTIMAL (how I'd explain it in an interview) ---
The square root, if integral, lies in [1, num], and i*i is monotonically increasing,
so I binary search the candidate root. For each mid I compare mid*mid against num:
equal means perfect square (true), smaller means search right, larger means search left.
I store mid*mid in a long to avoid overflow since mid*mid can exceed Integer.MAX_VALUE.
This reduces the work to O(log num).
*/

class ValidPerfectSquare {

    public boolean isPerfectSquare(int num) {
        long lo = 1;                         // smallest possible root
        long hi = num;                       // root can't exceed num

        while (lo <= hi) {
            long mid = lo + (hi - lo) / 2;   // candidate root
            long sq = mid * mid;             // long to avoid 32-bit overflow
            if (sq == num) {                 // exact perfect square
                return true;
            } else if (sq < num) {           // root must be larger
                lo = mid + 1;
            } else {                         // root must be smaller
                hi = mid - 1;
            }
        }
        return false;                        // no integer root found
    }

    public static void main(String[] args) {
        ValidPerfectSquare sol = new ValidPerfectSquare();
        System.out.println(sol.isPerfectSquare(16)); // true
        System.out.println(sol.isPerfectSquare(14)); // false
    }
}

/* COMPLEXITY: Time O(log num), Space O(1).
   TIPS/GOTCHAS: mid*mid overflows int for large num, so use long; problem forbids Math.sqrt. */
