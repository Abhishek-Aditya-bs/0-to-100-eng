/*
Problem 19: Ugly Number  [Math & Geometry | Easy]
LeetCode: 263 - https://leetcode.com/problems/ugly-number/

--- PROBLEM STATEMENT ---
An ugly number is a positive integer whose prime factors are limited to 2, 3, and 5.
Given an integer n, return true if n is an ugly number.
Note: 1 is typically treated as an ugly number (it has no prime factors). Numbers
<= 0 are not ugly.
Constraints: -2^31 <= n <= 2^31 - 1.

Example:
  Input: n = 6  -> Output: true   (6 = 2 * 3)
  Input: n = 1  -> Output: true   (1 has no prime factors)
  Input: n = 14 -> Output: false  (14 = 2 * 7, contains prime factor 7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is to fully factorize n: trial-divide by every integer from 2 up
to sqrt(n), collecting prime factors, then check that the only primes present are
2, 3, and 5. This is O(sqrt(n)) work and O(1) space, but it wastes effort testing
divisors like 7, 11, 13 that we don't actually need to enumerate.

--- OPTIMAL (how I'd explain it in an interview) ---
We only care about three primes. Reject n <= 0 immediately. Then greedily divide
out all factors of 2, then all factors of 3, then all factors of 5. If what
remains is exactly 1, then n was composed solely of 2s, 3s, and 5s and is ugly;
otherwise some other prime factor survived and it is not. Each division loop runs
O(log n) times, so total time is O(log n) with O(1) space.
*/

class UglyNumber {

    public boolean isUgly(int n) {
        if (n <= 0) return false;            // ugly numbers are positive
        // Strip out every factor of 2, then 3, then 5.
        for (int p : new int[]{2, 3, 5}) {
            while (n % p == 0) {
                n /= p;
            }
        }
        // If only 2/3/5 were factors, n reduces to 1.
        return n == 1;
    }

    public static void main(String[] args) {
        UglyNumber sol = new UglyNumber();
        System.out.println("6  -> " + sol.isUgly(6));   // true
        System.out.println("1  -> " + sol.isUgly(1));   // true
        System.out.println("14 -> " + sol.isUgly(14));  // false
        System.out.println("0  -> " + sol.isUgly(0));   // false
        System.out.println("30 -> " + sol.isUgly(30));  // true (2*3*5)
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Reject n <= 0 first (0 and negatives are not ugly). 1 is ugly. Divide out 2/3/5 fully, then check the remainder equals 1. */
