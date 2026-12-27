/*
Problem 03: N-th Tribonacci Number  [1-D Dynamic Programming | Easy]
LeetCode: 1137 - https://leetcode.com/problems/n-th-tribonacci-number/

--- PROBLEM STATEMENT ---
The Tribonacci sequence Tn is defined as: T0 = 0, T1 = 1, T2 = 1, and
Tn+3 = Tn + Tn+1 + Tn+2 for n >= 0. Given n, return the value of Tn.
Constraints: 0 <= n <= 37. The answer is guaranteed to fit within a 32-bit integer
(T37 = 1132436852).
Example:
  Input: n = 4
  Output: 4   (T3 = 0+1+1 = 2, T4 = 1+1+2 = 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively apply the definition: Tribonacci(n) = Tribonacci(n-1) + Tribonacci(n-2) +
Tribonacci(n-3) with the three base cases. Without memoization the same subproblems are
recomputed across an exponential recursion tree (branching factor 3), giving roughly
O(3^n) time and O(n) stack space. Correct but wasteful even for moderate n.

--- OPTIMAL (how I'd explain it in an interview) ---
Each term depends only on the previous three, so I build the sequence bottom-up while
keeping just three rolling variables (the last three values). At each step I sum them to
get the next term, then slide the window forward. This avoids any recomputation and uses
O(n) time with O(1) space. I handle the small base cases (n = 0, 1, 2) up front.
*/

class NthTribonacciNumber {
    static int tribonacci(int n) {
        // Base cases per the definition.
        if (n == 0) return 0;
        if (n == 1 || n == 2) return 1;
        int t0 = 0, t1 = 1, t2 = 1; // T0, T1, T2
        // Iterate from 3 to n, each time computing the next term as the sum of the prior three.
        for (int i = 3; i <= n; i++) {
            int cur = t0 + t1 + t2; // Ti = Ti-3 + Ti-2 + Ti-1
            t0 = t1;                // slide the window of the last three values
            t1 = t2;
            t2 = cur;
        }
        return t2; // Tn
    }

    public static void main(String[] args) {
        System.out.println(tribonacci(4));  // 4
        System.out.println(tribonacci(25)); // 1389537
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: It's Fibonacci with three terms instead of two; note T0=0 but T1=T2=1.
   Max n=37 fits in int (T37 = 1,132,436,852), so no overflow within constraints. */
