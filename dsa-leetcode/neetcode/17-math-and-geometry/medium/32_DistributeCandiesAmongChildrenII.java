/*
Problem 32: Distribute Candies Among Children II  [Math & Geometry | Medium]
LeetCode: 2929 - https://leetcode.com/problems/distribute-candies-among-children-ii/

--- PROBLEM STATEMENT ---
You are given two positive integers n and limit. Return the total number of ways to
distribute n candies among 3 children such that no child gets more than limit candies.
(Children are distinguishable, so (1,2,2) and (2,1,2) count separately.)

Constraints:
  - 1 <= n <= 10^6
  - 1 <= limit <= 10^6

Example:
  Input:  n = 5, limit = 2
  Output: 3
  Explanation: The only valid distributions are (1,2,2), (2,1,2), (2,2,1).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Iterate over how many candies the first child a gets (0..limit) and the second child b
gets (0..limit). The third child gets c = n - a - b. Count the triple as valid when c is
in [0, limit]. That is a double loop over the candy counts, so O(limit^2) time and O(1)
space. With limit up to 10^6 this is ~10^12 operations - far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix the first child's amount a from 0 to min(n, limit). The remaining rem = n - a must be
split between two children b + c = rem, each in [0, limit]. The number of valid (b, c)
pairs is the count of integers b with max(0, rem-limit) <= b <= min(rem, limit). That is a
simple range size: min(rem, limit) - max(0, rem - limit) + 1 (clamped to 0 if negative).
Summing this over all a is a single O(min(n, limit)) loop. (A pure O(1) inclusion-exclusion
formula also exists, but the linear loop is easy to derive correctly under interview
pressure.) Use long to avoid overflow.
*/

class DistributeCandiesAmongChildrenII {

    public long distributeCandies(int n, int limit) {
        long ways = 0;

        // First child can take a = 0..min(n, limit) candies.
        int maxA = Math.min(n, limit);
        for (int a = 0; a <= maxA; a++) {
            int rem = n - a;                 // candies left for children 2 and 3

            // Need b + c = rem with 0 <= b,c <= limit.
            // b ranges over [lo, hi]; c = rem - b is forced.
            int lo = Math.max(0, rem - limit); // ensures c = rem - b <= limit
            int hi = Math.min(rem, limit);     // ensures b <= limit and c >= 0

            if (hi >= lo) {
                ways += (hi - lo + 1);         // number of valid b values
            }
        }
        return ways;
    }

    public static void main(String[] args) {
        DistributeCandiesAmongChildrenII sol = new DistributeCandiesAmongChildrenII();
        System.out.println(sol.distributeCandies(5, 2)); // expected 3
        System.out.println(sol.distributeCandies(3, 3)); // expected 10
    }
}

/* COMPLEXITY: Time O(min(n, limit)), Space O(1).
   TIPS/GOTCHAS: Use long for the accumulator (count can exceed int). The inner two-child
   split reduces to a clamped integer range size; guard against an empty range (hi < lo). */
