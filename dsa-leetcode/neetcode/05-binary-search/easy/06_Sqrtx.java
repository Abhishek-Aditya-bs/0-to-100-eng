/*
Problem 06: Sqrt(x)  [Binary Search | Easy]
LeetCode: 69 - https://leetcode.com/problems/sqrtx/

--- PROBLEM STATEMENT ---
Given a non-negative integer x, return the square root of x rounded down to the
nearest integer. The returned integer should be non-negative as well. You must not
use any built-in exponent function or operator (e.g. pow(x, 0.5) or x ** 0.5).

Constraints:
  0 <= x <= 2^31 - 1

Example:
  Input:  x = 8
  Output: 2
  Explanation: sqrt(8) = 2.828..., rounded down is 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach counts up i = 0, 1, 2, ... while i*i <= x and returns the last i
that satisfied it. This is O(sqrt(x)) time and O(1) space. It is straightforward but
linear in the magnitude of the root, which for x near 2.1 billion means tens of
thousands of iterations - more than we need.

--- OPTIMAL (how I'd explain it in an interview) ---
I want the largest integer r with r*r <= x, which is monotonic, so I binary search r
over [0, x]. For each mid I test mid*mid <= x using a long to avoid overflow; if it
holds I record mid as a candidate floor and search higher, otherwise I search lower.
When the window collapses, the recorded answer is floor(sqrt(x)). This is O(log x).
Edge case: x = 0 returns 0, which the loop handles naturally.
*/

class Sqrtx {

    public int mySqrt(int x) {
        long lo = 0;                         // sqrt(0) = 0
        long hi = x;                         // sqrt(x) <= x for x >= 1
        long ans = 0;                        // best floor(sqrt) candidate found

        while (lo <= hi) {
            long mid = lo + (hi - lo) / 2;   // candidate root
            if (mid * mid <= x) {            // mid is a valid floor; try larger
                ans = mid;
                lo = mid + 1;
            } else {                         // mid too big; try smaller
                hi = mid - 1;
            }
        }
        return (int) ans;                    // floor of the true square root
    }

    public static void main(String[] args) {
        Sqrtx sol = new Sqrtx();
        System.out.println(sol.mySqrt(8)); // 2
        System.out.println(sol.mySqrt(4)); // 2
        System.out.println(sol.mySqrt(0)); // 0
    }
}

/* COMPLEXITY: Time O(log x), Space O(1).
   TIPS/GOTCHAS: use long for mid*mid to avoid overflow; we want the LARGEST r with r*r <= x (floor), not an exact match. */
