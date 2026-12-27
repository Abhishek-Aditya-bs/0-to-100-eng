/*
Problem 30: Closest Prime Numbers in Range  [Math & Geometry | Medium]
LeetCode: 2523 - https://leetcode.com/problems/closest-prime-numbers-in-range/

--- PROBLEM STATEMENT ---
Given two positive integers left and right, find two integers num1 and num2 such
that: left <= num1 < num2 <= right, both num1 and num2 are prime, and num2 - num1
is the minimum among all such pairs. Return [num1, num2]. If no such pair exists,
return [-1, -1]. If multiple pairs have the same minimal difference, return the
pair with the smallest num1.

Constraints: 1 <= left <= right <= 1e6.

Example:
  Input: left = 10, right = 19
  Output: [11,13]   (primes in range: 11,13,17,19; closest gap is 13-11 = 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Iterate every number in [left, right], and for each test primality by trial
division up to its square root, collecting primes; then compare consecutive primes.
Primality per number is O(sqrt(R)) and there are up to R numbers, giving roughly
O((right-left) * sqrt(right)) time — acceptable but slower when called repeatedly.
Space O(1) beyond the prime list.

--- OPTIMAL (how I'd explain it in an interview) ---
Run a Sieve of Eratosthenes up to `right` once in O(R log log R), marking all
primes. Then scan [left, right], tracking the previous prime seen; whenever we find
a current prime with a known previous prime, compute the gap and keep the minimum
(ties resolved naturally by scanning left-to-right and only updating on a strict
improvement). The smallest possible prime gap (other than the special pair 2,3) is
2 (twin primes), so we can early-exit when a gap of 1 or 2 is found.
*/

import java.util.Arrays;

class ClosestPrimeNumbersInRange {

    public int[] closestPrimes(int left, int right) {
        // Sieve up to `right`.
        boolean[] composite = new boolean[right + 1];
        if (right >= 0) composite[0] = true;
        if (right >= 1) composite[1] = true;
        for (int i = 2; (long) i * i <= right; i++) {
            if (!composite[i])
                for (int j = i * i; j <= right; j += i)
                    composite[j] = true;
        }

        int prev = -1;            // last prime seen in range
        int bestDiff = Integer.MAX_VALUE;
        int[] ans = {-1, -1};

        for (int x = Math.max(left, 2); x <= right; x++) {
            if (!composite[x]) {  // x is prime
                if (prev != -1 && x - prev < bestDiff) {
                    bestDiff = x - prev;
                    ans[0] = prev;
                    ans[1] = x;
                    // Smallest possible gap is 2 (twins) except the pair (2,3) with gap 1; can't beat that.
                    if (bestDiff <= 2) return ans;
                }
                prev = x;
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        ClosestPrimeNumbersInRange sol = new ClosestPrimeNumbersInRange();
        System.out.println(Arrays.toString(sol.closestPrimes(10, 19))); // [11, 13]
        System.out.println(Arrays.toString(sol.closestPrimes(4, 6)));   // [-1, -1]
        System.out.println(Arrays.toString(sol.closestPrimes(1, 4)));   // [2, 3]
    }
}

/* COMPLEXITY: Time O(R log log R) for the sieve (R = right), Space O(R).
   TIPS/GOTCHAS: Scanning left-to-right with strict "< bestDiff" auto-picks the smallest num1 on ties; early-exit on gap<=2. */
