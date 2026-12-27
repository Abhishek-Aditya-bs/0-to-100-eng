/*
Problem 18: 2 Keys Keyboard  [2-D Dynamic Programming | Medium]
LeetCode: 650 - https://leetcode.com/problems/2-keys-keyboard/

--- PROBLEM STATEMENT ---
There is one character 'A' on a notepad. You can perform two operations: (1) Copy All — copy ALL
characters currently present (cannot copy a partial set); (2) Paste — paste the characters that were
last copied. Given an integer n, return the minimum number of operations to get exactly n 'A's on
the notepad.
Constraints: 1 <= n <= 1000.
Example: n = 3 -> Output: 3 (Copy All, Paste -> "AA", Paste -> "AAA").

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Search over states (currentCount, clipboardCount), branching on "Copy All" (clipboard <- current)
or "Paste" (current += clipboard), finding the fewest operations to reach n. The branching factor
makes naive BFS/DFS explore many redundant (count, clipboard) pairs, and the state space is large,
so without strong pruning this is exponential-ish and wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Reframe it: any optimal sequence consists of blocks where you Copy All once then Paste several times,
multiplying the count by a factor. Reaching n means writing n as a product of factors, and the cost
of a factor f is exactly f operations (1 copy + (f-1) pastes). So the answer is the sum of n's prime
factors. Equivalently, a 1-D DP: dp[i] = min over divisors j of i of dp[j] + i/j. The cleanest is to
repeatedly divide n by each factor starting at 2 and add that factor to the total. Runs in O(sqrt(n)).
*/

class TwoKeysKeyboard {
    // Prime-factor-sum solution: minimum ops = sum of prime factors of n.
    public int minSteps(int n) {
        int ops = 0;
        int factor = 2;
        // Repeatedly peel off the smallest factor; each factor f contributes f operations
        while (n > 1) {
            while (n % factor == 0) { // divide out all copies of this factor
                ops += factor;        // f ops to multiply current length by f (1 copy + (f-1) pastes)
                n /= factor;
            }
            factor++;
        }
        return ops;
    }

    // Alternative 1-D DP (clearer "DP" framing). dp[i] = min ops to reach i A's.
    public int minStepsDP(int n) {
        int[] dp = new int[n + 1];
        for (int i = 2; i <= n; i++) {
            dp[i] = i; // worst case: copy once then paste i-1 times (only valid when i is prime)
            for (int j = i - 1; j > 1; j--) {
                if (i % j == 0) {            // j is a divisor: build j then paste to reach i
                    dp[i] = dp[j] + i / j;   // i/j extra ops (1 copy + (i/j - 1) pastes)
                    break;                   // largest divisor gives the minimum, so stop
                }
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        TwoKeysKeyboard sol = new TwoKeysKeyboard();
        System.out.println(sol.minSteps(3));    // 3
        System.out.println(sol.minSteps(1));    // 0
        System.out.println(sol.minStepsDP(9));  // 6 (3 + 3)
    }
}

/* COMPLEXITY: Prime-factor solution Time O(sqrt(n)), Space O(1); DP version Time O(n*sqrt(n))-ish, Space O(n).
   TIPS/GOTCHAS: n = 1 needs 0 operations (already have one 'A'). Cost of a factor f is f, NOT f-1 — the Copy All counts too. Largest proper divisor in the DP yields the optimal split. */
