/*
Problem 22: Integer Break  [1-D Dynamic Programming | Medium]
LeetCode: 343 - https://leetcode.com/problems/integer-break/

--- PROBLEM STATEMENT ---
Given an integer n, break it into the sum of at least two positive integers and maximize the
product of those integers. Return the maximum product you can get.
Constraints: 2 <= n <= 58.
Example: n = 10  ->  Output: 36  (10 = 3 + 3 + 4, product 3*3*4 = 36)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively try every first piece i in 1..n-1: the value contributed is max(i, breakProduct(n-i))
because n-i can either be left whole (only valid when it was already split off something) or
broken further. Taking the max over all i with naive recursion repeats subproblems and is
exponential. Memoizing on n makes it polynomial; the tabulated version below is cleanest.

--- OPTIMAL (how I'd explain it in an interview) ---
Two views. DP: dp[i] = max product obtainable by breaking i into >=2 parts; dp[i] = max over
j in 1..i-1 of max(j, dp[j]) * (i - j)... or simply max(j*(i-j), j*dp[i-j]). O(n^2). The math
insight: to maximize a product with a fixed sum, use as many 3s as possible because 3 beats
2 and 4 (4 = 2+2 gives same). So for n>4, repeatedly peel off 3s; handle the remainder of
1 by turning a 3+1 into 2+2 (i.e. multiply by 4 instead of 3*1). This gives an O(1)-ish loop.
*/

class IntegerBreak {
    // DP solution (clear, always correct).
    public int integerBreak(int n) {
        int[] dp = new int[n + 1];
        dp[1] = 1;                                  // base: a lone 1 contributes factor 1
        for (int i = 2; i <= n; i++) {
            for (int j = 1; j < i; j++) {
                // split i into j and (i-j); the (i-j) part may stay whole or be broken (dp[i-j])
                int best = Math.max(j * (i - j), j * dp[i - j]);
                dp[i] = Math.max(dp[i], best);
            }
        }
        return dp[n];
    }

    // Math solution: maximize number of 3s.
    public int integerBreakMath(int n) {
        if (n <= 3) return n - 1;                   // 2->1, 3->2 (must split into >=2 parts)
        int product = 1;
        while (n > 4) { product *= 3; n -= 3; }     // peel off 3s while a good chunk remains
        return product * n;                         // remaining n is 2,3, or 4 -> use as-is
    }

    public static void main(String[] args) {
        IntegerBreak s = new IntegerBreak();
        System.out.println(s.integerBreak(2));       // 1
        System.out.println(s.integerBreak(10));      // 36
        System.out.println(s.integerBreakMath(10));  // 36
    }
}

/* COMPLEXITY: DP Time O(n^2) Space O(n); Math Time O(n) Space O(1).
   TIPS/GOTCHAS: "at least two parts" means n itself is not a valid product; that's why
   dp uses max(j*(i-j), ...) and the math base case returns n-1 for n<=3. */
