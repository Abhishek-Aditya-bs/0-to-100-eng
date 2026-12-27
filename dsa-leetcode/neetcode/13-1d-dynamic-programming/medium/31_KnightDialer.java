/*
Problem 31: Knight Dialer  [1-D Dynamic Programming | Medium]
LeetCode: 935 - https://leetcode.com/problems/knight-dialer/

--- PROBLEM STATEMENT ---
A chess knight sits on a phone keypad laid out as:
    1 2 3
    4 5 6
    7 8 9
      0
Place the knight on ANY numeric cell, then make exactly n-1 valid knight jumps
(an L-shape: 2+1). Each cell it lands on (including the start) presses that
digit, so a number of length n is dialed. Return how many DISTINCT numbers of
length n can be dialed, modulo 1e9+7.
Constraints: 1 <= n <= 5000.

Worked example:
  Input:  n = 3
  Output: 46
  (e.g. starting at 5 is impossible past length 1 since 5 has no moves;
   sequences like 040, 060, 161, ... sum to 46 distinct numbers.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively try every path: start at each of the 10 digits, then branch to every
reachable digit for n-1 steps, counting leaves. Each digit has up to 3 moves, so
this is roughly O(3^n) time which explodes well before n=5000. It re-computes the
same (digit, remaining-steps) subproblems exponentially many times, which is the
clue that memoization / DP collapses it.

--- OPTIMAL (how I'd explain it in an interview) ---
The count of length-k numbers ENDING at digit d depends only on the counts ending
at digits that can jump TO d. So I keep dp[d] = number of valid length-i numbers
ending at d, hardcode the knight adjacency for the keypad, and roll it forward
n-1 times: newDp[d] = sum of dp[src] for every src that moves to d, taken mod p.
Start with dp[d]=1 for all 10 digits (length-1 numbers). The answer is the sum of
dp[] after the rolls. This is O(n) time, O(1) space. Apply the mod every step to
avoid overflow.
*/

class KnightDialer {

    // For each digit, the digits a knight can jump TO from it.
    // 5 is intentionally empty: no knight move lands on/leaves 5 usefully.
    private static final int[][] MOVES = {
        {4, 6},    // 0
        {6, 8},    // 1
        {7, 9},    // 2
        {4, 8},    // 3
        {0, 3, 9}, // 4
        {},        // 5 (no valid moves)
        {0, 1, 7}, // 6
        {2, 6},    // 7
        {1, 3},    // 8
        {2, 4}     // 9
    };

    private static final int MOD = 1_000_000_007;

    public int knightDialer(int n) {
        // dp[d] = count of valid numbers of current length ending at digit d.
        // Length 1: each digit alone is one valid number.
        long[] dp = new long[10];
        for (int d = 0; d < 10; d++) dp[d] = 1;

        // Perform n-1 jumps, rolling the dp forward each step.
        for (int step = 1; step < n; step++) {
            long[] next = new long[10];
            for (int src = 0; src < 10; src++) {
                // Spread src's count to every digit it can jump to.
                for (int dst : MOVES[src]) {
                    next[dst] = (next[dst] + dp[src]) % MOD;
                }
            }
            dp = next;
        }

        // Total distinct numbers = sum over all ending digits.
        long total = 0;
        for (long c : dp) total = (total + c) % MOD;
        return (int) total;
    }

    public static void main(String[] args) {
        KnightDialer s = new KnightDialer();
        System.out.println(s.knightDialer(1)); // 10
        System.out.println(s.knightDialer(2)); // 20
        System.out.println(s.knightDialer(3)); // 46
    }
}

/* COMPLEXITY: Time O(n) (10 digits x constant moves per step), Space O(1).
   TIPS/GOTCHAS: Apply mod at every accumulation; use long for intermediate sums.
   Digit 5 is a dead end, and 0 is only reachable from 4 and 6. */
