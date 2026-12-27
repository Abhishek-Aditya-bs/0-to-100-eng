/*
Problem 29: Prime Subtraction Operation  [Math & Geometry | Medium]
LeetCode: 2601 - https://leetcode.com/problems/prime-subtraction-operation/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array nums. In one operation you may pick an
index i and a prime number p strictly less than nums[i], then subtract p from
nums[i] (each index can be operated on at most once). Return true if you can make
nums strictly increasing using any number of such operations, otherwise false.

Constraints: 1 <= nums.length <= 1000; 1 <= nums[i] <= 1000.

Example:
  Input: nums = [4,9,6,10]
  Output: true
  (Subtract 3 from idx0 -> [1,9,6,10]; subtract 7 from idx1 -> [1,2,6,10]; strictly increasing.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try, for each element, every prime less than it (or none) and recursively
check if some assignment yields a strictly increasing array. With up to ~168 primes
below 1000 per element and n elements, the search tree is exponential, far too slow.
Space is O(n) recursion depth. We need a greedy instead.

--- OPTIMAL (how I'd explain it in an interview) ---
Sieve all primes up to 1000 first. Process left to right keeping `prev` = the value
chosen for the previous element (start prev = 0). For nums[i], we want it as SMALL
as possible while still strictly greater than prev, because a smaller current value
gives the most room for later elements. So pick the LARGEST prime p < nums[i] such
that nums[i] - p > prev (subtract it); if no operation already gives nums[i] > prev,
keep it as is, else fail. Greedy minimization is optimal here. O(n * primes) time.
*/

class PrimeSubtractionOperation {

    public boolean primeSubOperation(int[] nums) {
        int MAX = 1000;
        // Sieve of Eratosthenes for primes up to MAX.
        boolean[] composite = new boolean[MAX + 1];
        composite[0] = composite[1] = true;
        for (int i = 2; i * i <= MAX; i++) {
            if (!composite[i])
                for (int j = i * i; j <= MAX; j += i)
                    composite[j] = true;
        }

        int prev = 0; // value of the previous (already-fixed) element; must stay strictly less
        for (int x : nums) {
            // Want the smallest possible value > prev: subtract the LARGEST prime p < x with x-p > prev.
            int best = x; // option: do nothing
            for (int p = x - 1; p >= 2; p--) {
                if (!composite[p] && x - p > prev) {
                    best = x - p; // largest such prime => smallest result still > prev
                    break;
                }
            }
            if (best <= prev) return false; // even after best move, not strictly increasing
            prev = best;
        }
        return true;
    }

    public static void main(String[] args) {
        PrimeSubtractionOperation sol = new PrimeSubtractionOperation();
        System.out.println(sol.primeSubOperation(new int[]{4, 9, 6, 10})); // true
        System.out.println(sol.primeSubOperation(new int[]{6, 8, 11, 12})); // true
        System.out.println(sol.primeSubOperation(new int[]{5, 8, 3}));      // false
    }
}

/* COMPLEXITY: Time O(n * V) where V <= 1000 (scan primes per element), Space O(V) for the sieve.
   TIPS/GOTCHAS: Greedily minimize each element (>prev); picking the largest valid prime achieves the smallest result. */
