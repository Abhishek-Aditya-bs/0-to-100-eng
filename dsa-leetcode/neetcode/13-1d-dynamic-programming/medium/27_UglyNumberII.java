/*
Problem 27: Ugly Number II  [1-D Dynamic Programming | Medium]
LeetCode: 264 - https://leetcode.com/problems/ugly-number-ii/

--- PROBLEM STATEMENT ---
An ugly number is a positive integer whose only prime factors are 2, 3, and 5. Given an
integer n, return the n-th ugly number. By convention 1 is the first ugly number.
Constraints: 1 <= n <= 1690.
Example: n = 10  ->  Output: 12
  (The sequence starts 1, 2, 3, 4, 5, 6, 8, 9, 10, 12, ... so the 10th is 12.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Check integers 1, 2, 3, ... one by one; for each, repeatedly divide out factors of 2, 3, 5 and
test whether the result reaches 1 (then it is ugly). Count ugly numbers until you hit the n-th.
Ugly numbers thin out rapidly, so you test enormously many non-ugly integers; this is far too
slow (the 1690th ugly number is about 2.1 billion).

--- OPTIMAL (how I'd explain it in an interview) ---
Build the sequence in order with three pointers. Every ugly number (after 1) is a previous
ugly number multiplied by 2, 3, or 5. Keep dp[] of ugly numbers and indices i2, i3, i5 marking
the smallest earlier ugly number not yet multiplied by that factor. The next ugly number is
min(dp[i2]*2, dp[i3]*3, dp[i5]*5); append it and advance every pointer whose product equals it
(advance all that tie, to skip duplicates like 6 = 2*3 = 3*2). O(n) time and space.
*/

class UglyNumberII {
    public int nthUglyNumber(int n) {
        int[] dp = new int[n];
        dp[0] = 1;                                   // the first ugly number
        int i2 = 0, i3 = 0, i5 = 0;                  // pointers into dp for the *2, *3, *5 streams
        for (int i = 1; i < n; i++) {
            int n2 = dp[i2] * 2, n3 = dp[i3] * 3, n5 = dp[i5] * 5;
            int next = Math.min(n2, Math.min(n3, n5));
            dp[i] = next;
            // advance EVERY pointer that produced this value -> dedupes (e.g. 6 from both 2*3 and 3*2)
            if (next == n2) i2++;
            if (next == n3) i3++;
            if (next == n5) i5++;
        }
        return dp[n - 1];
    }

    public static void main(String[] args) {
        UglyNumberII s = new UglyNumberII();
        System.out.println(s.nthUglyNumber(10));  // 12
        System.out.println(s.nthUglyNumber(1));   // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Use separate (non-else-if) checks so all tying pointers advance, otherwise
   duplicates like 6 are emitted twice. int suffices (1690th ugly number fits in int). */
