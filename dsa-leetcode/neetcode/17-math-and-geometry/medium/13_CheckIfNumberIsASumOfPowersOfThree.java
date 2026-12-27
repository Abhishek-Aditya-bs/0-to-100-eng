/*
Problem 13: Check if Number is a Sum of Powers of Three  [Math & Geometry | Medium]
LeetCode: 1780 - https://leetcode.com/problems/check-if-number-is-a-sum-of-powers-of-three/

--- PROBLEM STATEMENT ---
Given an integer n, return true if it is possible to represent n as the sum of
distinct powers of three (3^x for distinct non-negative integers x). Otherwise
return false.
Constraints: 1 <= n <= 10^7.
Example: Input n = 12  ->  Output true   (12 = 3^1 + 3^2 = 3 + 9)
         Input n = 21  ->  Output false  (cannot be formed by distinct powers of 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is a subset/knapsack search: list all powers of three up to n
(3^0, 3^1, ... about 16 of them since 3^15 > 10^7) and try every subset to see if
any subset sums to n. That is 2^16 subsets which is ~65k and works, but it is more
work than needed and does not generalize the insight. Time roughly O(2^k) where
k ~ 16, space O(k).

--- OPTIMAL (how I'd explain it in an interview) ---
This is exactly the balanced/base-3 representation idea: n is a sum of DISTINCT
powers of three iff its base-3 representation contains only digits 0 and 1 (never a
2). Repeatedly take n % 3; if any remainder is 2, a power of three would have to be
used twice, so return false. Otherwise divide n by 3 and continue until n becomes 0.
This is O(log_3 n) time and O(1) space.
*/

class CheckIfNumberIsASumOfPowersOfThree {
    public boolean checkPowersOfThree(int n) {
        // Inspect each base-3 digit from least significant upward.
        while (n > 0) {
            if (n % 3 == 2) {   // digit 2 means a power of 3 used twice -> not distinct
                return false;
            }
            n /= 3;             // shift to next base-3 digit
        }
        return true;
    }

    public static void main(String[] args) {
        CheckIfNumberIsASumOfPowersOfThree s = new CheckIfNumberIsASumOfPowersOfThree();
        System.out.println(s.checkPowersOfThree(12));  // expect true
        System.out.println(s.checkPowersOfThree(21));  // expect false
    }
}

/* COMPLEXITY: Time O(log_3 n), Space O(1).
   TIPS/GOTCHAS: Key insight = base-3 digits must all be 0 or 1; a digit of 2 fails. */
