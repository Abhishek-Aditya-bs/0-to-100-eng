/*
Problem 28: New 21 Game  [1-D Dynamic Programming | Medium]
LeetCode: 837 - https://leetcode.com/problems/new-21-game/

--- PROBLEM STATEMENT ---
Alice starts with 0 points. While her score is strictly less than k, she draws a number
uniformly at random from [1, maxPts] and adds it to her score; each draw is independent. She
stops as soon as her score is >= k. Return the probability that her final score is <= n.
Answers within 1e-5 of the true value are accepted.
Constraints: 0 <= k <= n <= 10^4, 1 <= maxPts <= 10^4.
Example: n = 21, k = 17, maxPts = 10  ->  Output: 0.73278

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Let f(x) = probability of ending <= n starting from current score x. If x >= k, Alice stops, so
f(x) = 1 if x <= n else 0. Otherwise f(x) = average of f(x+1..x+maxPts). Computing this naively
recomputes a window sum of maxPts terms for every score, giving O(k * maxPts) work (up to 1e8),
and a pure recursion without memoization is exponential. We need to reuse the window sum.

--- OPTIMAL (how I'd explain it in an interview) ---
Edge case: if k == 0 (Alice never draws) or n >= k - 1 + maxPts (every possible final score is
<= n) the answer is 1.0. Otherwise compute dp[x] from high x down to 0. For x >= k it is a
terminal: dp[x] = 1 if x <= n else 0. For x < k, dp[x] = windowSum / maxPts where windowSum =
dp[x+1] + ... + dp[x+maxPts]. Maintain windowSum incrementally as x decreases (add dp[x+1],
drop dp[x+1+maxPts]) so each step is O(1). Answer is dp[0]. O(n) time, O(n) space.
*/

class New21Game {
    public double new21Game(int n, int k, int maxPts) {
        // If she never draws, or even the max draw can't exceed n, she is guaranteed <= n.
        if (k == 0 || n >= k - 1 + maxPts) return 1.0;

        double[] dp = new double[n + 1];             // dp[x] = P(final <= n | current score x)
        double windowSum = 0;                        // running sum of dp[x+1..x+maxPts]
        for (int x = k; x <= n; x++) {               // scores >= k are terminal and <= n -> prob 1
            dp[x] = 1.0;
            windowSum += dp[x];                       // seed window with terminal states in range
        }
        // scores k..(k-1+maxPts) that exceed n contribute 0, so they are simply not added.

        for (int x = k - 1; x >= 0; x--) {
            dp[x] = windowSum / maxPts;               // average over the next maxPts outcomes
            windowSum += dp[x];                       // slide window left: include new dp[x]...
            int drop = x + maxPts;                    // ...and drop the one that left the window
            if (drop <= n) windowSum -= dp[drop];
        }
        return dp[0];
    }

    public static void main(String[] args) {
        New21Game s = new New21Game();
        System.out.printf("%.5f%n", s.new21Game(10, 1, 10));  // 1.00000
        System.out.printf("%.5f%n", s.new21Game(6, 1, 10));   // 0.60000
        System.out.printf("%.5f%n", s.new21Game(21, 17, 10)); // 0.73278
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Handle the k==0 / guaranteed-win edge case first to avoid divide-by-zero and
   index issues. The sliding window (not recomputing the maxPts-length sum) is what makes it
   O(n) instead of O(n*maxPts). Only terminal scores in [k, n] seed prob 1. */
