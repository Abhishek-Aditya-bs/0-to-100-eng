/*
Problem 14: Number of Ways to Stay in the Same Place After Some Steps  [2-D Dynamic Programming | Hard]
LeetCode: 1269 - https://leetcode.com/problems/number-of-ways-to-stay-in-the-same-place-after-some-steps/

--- PROBLEM STATEMENT ---
You have a pointer at index 0 in an array of length arrLen. Each step you may move the
pointer one position left, one position right, or stay in place, but it must never go
outside the array bounds [0, arrLen-1]. Given steps, return the number of ways to be back
at index 0 after exactly that many steps, modulo 1e9 + 7.

Constraints:
- 1 <= steps <= 500
- 1 <= arrLen <= 1e6

Example:
  Input: steps = 3, arrLen = 2
  Output: 4
  (Right,Left,Stay ; Right,Stay,Left ; Stay,Right,Left ; Stay,Stay,Stay)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively explore: from each position try the three moves and recurse with one fewer
step, counting paths that end at index 0 with zero steps left. Without memoization this is
3^steps branching, exponential and far too slow for steps up to 500.

--- OPTIMAL (how I'd explain it in an interview) ---
DP over (stepsRemaining, position). The crucial bound: after s steps you can be at most s
positions from index 0, so cap the reachable width at min(arrLen, steps/2 + 1) - this keeps
arrLen's huge value from mattering. dp[p] = ways to be at position p with current step count;
transition dp_new[p] = dp[p] + dp[p-1] + dp[p+1]. Iterate steps times, answer is dp[0].
Time O(steps * min(arrLen, steps)), space O(min(arrLen, steps)).
*/

class NumberOfWaysToStayInTheSamePlaceAfterSomeSteps {
    static final int MOD = 1_000_000_007;

    public int numWays(int steps, int arrLen) {
        // can never travel further than steps/2 from origin and still return
        int maxPos = Math.min(arrLen - 1, steps / 2);
        long[] dp = new long[maxPos + 1];
        dp[0] = 1; // start at index 0

        for (int s = 0; s < steps; s++) {
            long[] next = new long[maxPos + 1];
            for (int p = 0; p <= maxPos; p++) {
                long ways = dp[p];                          // stay
                if (p > 0) ways += dp[p - 1];               // came from left
                if (p < maxPos) ways += dp[p + 1];          // came from right
                next[p] = ways % MOD;
            }
            dp = next;
        }
        return (int) dp[0];
    }

    public static void main(String[] args) {
        NumberOfWaysToStayInTheSamePlaceAfterSomeSteps s = new NumberOfWaysToStayInTheSamePlaceAfterSomeSteps();
        System.out.println(s.numWays(3, 2)); // 4
        System.out.println(s.numWays(2, 4)); // 2
        System.out.println(s.numWays(4, 2)); // 8
    }
}

/* COMPLEXITY: Time O(steps * min(arrLen, steps)), Space O(min(arrLen, steps)).
   TIPS/GOTCHAS: The reachable window is bounded by steps/2, not arrLen - that's what tames
   arrLen up to 1e6. Watch off-by-one on maxPos = min(arrLen-1, steps/2). */
