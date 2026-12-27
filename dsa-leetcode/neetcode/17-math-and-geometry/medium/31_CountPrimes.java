/*
Problem 31: Count Primes  [Math & Geometry | Medium]
LeetCode: 204 - https://leetcode.com/problems/count-primes/

--- PROBLEM STATEMENT ---
Given an integer n, return the number of prime numbers that are strictly less than n.
A prime number is a natural number greater than 1 that has no positive divisors
other than 1 and itself.

Constraints:
  - 0 <= n <= 5 * 10^6

Example:
  Input:  n = 10
  Output: 4
  Explanation: There are 4 primes less than 10: 2, 3, 5, 7.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every number i from 2 to n-1, test whether it is prime by trial division: check
if any number from 2 up to sqrt(i) divides it evenly. If none divides it, it is prime
and we increment a counter. Each primality test costs O(sqrt(i)), and we do it for ~n
numbers, giving roughly O(n * sqrt(n)) time and O(1) space. For n up to 5 million this
is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the Sieve of Eratosthenes. Maintain a boolean array marking whether each number is
composite. Start at the first prime, 2, and mark all of its multiples as composite; then
move to the next unmarked number and repeat. Crucially we only need to sieve primes up
to sqrt(n), and we can start marking each prime p from p*p (smaller multiples were already
marked by smaller primes). Finally count the numbers still marked prime. This runs in
O(n log log n) time with O(n) space, which handles the largest inputs comfortably.
*/

class CountPrimes {

    public int countPrimes(int n) {
        // No primes below 2.
        if (n < 3) return 0;

        // isComposite[i] == true means i is NOT prime.
        boolean[] isComposite = new boolean[n];

        int count = 0;

        // Sieve: only need to test factors p with p*p < n.
        for (int p = 2; (long) p * p < n; p++) {
            if (isComposite[p]) continue;            // already marked -> skip
            // Mark multiples of p starting at p*p (smaller multiples already marked).
            for (int multiple = p * p; multiple < n; multiple += p) {
                isComposite[multiple] = true;
            }
        }

        // Count everything from 2..n-1 still flagged as prime.
        for (int i = 2; i < n; i++) {
            if (!isComposite[i]) count++;
        }
        return count;
    }

    public static void main(String[] args) {
        CountPrimes sol = new CountPrimes();
        System.out.println(sol.countPrimes(10)); // expected 4 (2,3,5,7)
        System.out.println(sol.countPrimes(0));  // expected 0
        System.out.println(sol.countPrimes(2));  // expected 0 (none strictly < 2)
    }
}

/* COMPLEXITY: Time O(n log log n), Space O(n).
   TIPS/GOTCHAS: Use (long) p*p to avoid int overflow; start marking at p*p, not 2*p;
   "strictly less than n" means count primes in [2, n-1]. */
