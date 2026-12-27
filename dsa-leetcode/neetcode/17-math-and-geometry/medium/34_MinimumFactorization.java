/*
Problem 34: Minimum Factorization  [Math & Geometry | Medium]
LeetCode: 625 - https://leetcode.com/problems/minimum-factorization/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a positive integer num, return the smallest positive integer x whose digits
(each between 1 and 9) multiply together to equal num. If there is no answer, or if the
answer does not fit inside a 32-bit signed integer, return 0.

Constraints:
  - 1 <= num <= 2^31 - 1

Example:
  Input:  num = 48
  Output: 68
  Explanation: 6 * 8 = 48, and 68 is the smallest such number.

  Input:  num = 15
  Output: 35
  Explanation: 3 * 5 = 15.

  Input:  num = 10
  Output: 0
  Explanation: 10 has prime factor 5 fine, but the other factor 2 leaves... actually
               10 = 2 * 5 gives "25" -> 25; but note num with a prime factor > 7 (like
               11, 13) returns 0 since no single digit 2-9 produces it.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
We want to break num into a multiset of single digits (2..9) whose product is num, then
arrange them to form the smallest number. A naive search would try every combination of
digit factors recursively, multiplying them out to see if they reach num - an exponential
search over factorizations. That blows up quickly and also makes it hard to guarantee the
minimal arrangement without extra bookkeeping.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedily extract the largest digits first: divide num by 9, then 8, ..., down to 2,
peeling off as many of each digit as possible. Collecting larger digits first means we
use the fewest digits overall, and pushing larger digits toward the most-significant end
would be wrong - instead we build the number with the largest extracted digits forming the
least significant places, so smaller digits land in higher places, yielding the minimum.
Concretely, repeatedly factor out the current digit and prepend it (smaller digits end up
leftmost). If after dividing by all of 2..9 num is not reduced to 1, a prime factor > 7
remains and the answer is 0. Finally check the result fits in a 32-bit int. Single-digit
num (1..9) returns itself. This is O(1)-ish: a constant number of digit values, each
dividing num a bounded number of times (factors are <= log num).
*/

class MinimumFactorization {

    public int smallestFactorization(int num) {
        // Single digit 1..9 maps to itself.
        if (num < 2) return num;

        long result = 0;   // accumulate digits; use long to detect overflow
        long place = 1;    // current decimal place value (1, 10, 100, ...)

        // Peel off largest digits first (9 down to 2).
        for (int digit = 9; digit >= 2; digit--) {
            // Extract every factor equal to `digit`.
            while (num % digit == 0) {
                num /= digit;
                // Place this digit at the current least-significant open position.
                // Extracting larger digits first puts them in lower places, leaving
                // higher places for the smaller digits -> minimal overall number.
                result = digit * place + result;
                place *= 10;
            }
        }

        // If num didn't fully reduce, it has a prime factor > 7 (e.g. 11, 13): no answer.
        if (num != 1) return 0;

        // Must fit in a 32-bit signed integer.
        if (result > Integer.MAX_VALUE) return 0;

        return (int) result;
    }

    public static void main(String[] args) {
        MinimumFactorization sol = new MinimumFactorization();
        System.out.println(sol.smallestFactorization(48)); // expected 68
        System.out.println(sol.smallestFactorization(15)); // expected 35
        System.out.println(sol.smallestFactorization(1));  // expected 1
        System.out.println(sol.smallestFactorization(11)); // expected 0 (prime > 7)
    }
}

/* COMPLEXITY: Time O(log num) (bounded digit extractions), Space O(1).
   TIPS/GOTCHAS: Extract from 9 down to 2 so smaller digits land in higher places.
   Accumulate in a long and check the 32-bit overflow at the end; if num doesn't reduce to
   1, a prime factor > 7 remains -> return 0. */
