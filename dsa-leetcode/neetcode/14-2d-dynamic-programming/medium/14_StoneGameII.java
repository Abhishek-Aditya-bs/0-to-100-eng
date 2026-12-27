/*
Problem 14: Stone Game II  [2-D Dynamic Programming | Medium]
LeetCode: 1140 - https://leetcode.com/problems/stone-game-ii/

--- PROBLEM STATEMENT ---
Piles of stones are arranged in a row; piles[i] is the (positive) number of stones in pile i.
Alice and Bob take turns, Alice first. M starts at 1. On a player's turn they take all stones in
the first X remaining piles where 1 <= X <= 2M, then set M = max(M, X). The game ends when all
stones are taken. Both play optimally to maximize their own total. Return the maximum stones Alice
can get.
Constraints: 1 <= piles.length <= 100; 1 <= piles[i] <= 10^4.
Example: piles = [2,7,9,4,4] -> Output: 10
  (Alice takes 1 pile, Bob takes 2, Alice takes 2 -> 2 + 4 + 4 = 10.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse on state (i, M): the current player chooses X in [1..2M], taking piles[i..i+X-1], then the
opponent plays optimally on (i+X, max(M,X)). The current player's best is the total remaining minus
what the opponent can secure. Branching over every X at every position without caching explores an
exponential number of game lines, so the plain recursion is too slow for n=100.

--- OPTIMAL (how I'd explain it in an interview) ---
Memoize on the 2-D state (i, M). Precompute a suffix-sum array so "total stones from i to end" is
O(1). Define dp(i, M) = max stones the current mover can collect from piles[i..]. For each X in
[1..2M], the mover takes suffix[i] - dp(i+X, max(M,X)) (their share equals everything remaining minus
the opponent's optimal share). Take the max over X. There are O(n^2) states and each tries O(n) values
of X, giving O(n^3); with n<=100 that is fast. Answer is dp(0, 1).
*/

class StoneGameII {
    private int[] suffix; // suffix[i] = sum of piles[i..n-1]
    private Integer[][] memo;
    private int n;

    public int stoneGameII(int[] piles) {
        n = piles.length;
        suffix = new int[n + 1];
        for (int i = n - 1; i >= 0; i--) suffix[i] = suffix[i + 1] + piles[i]; // build suffix sums
        memo = new Integer[n][n + 1]; // M can reach up to n
        return dp(0, 1);
    }

    private int dp(int i, int M) {
        if (i >= n) return 0;                       // no piles left
        if (2 * M >= n - i) return suffix[i];       // can grab all remaining piles in one move
        if (memo[i][M] != null) return memo[i][M];
        int best = 0;
        // Try taking X = 1..2M piles
        for (int X = 1; X <= 2 * M; X++) {
            // Current player gets all remaining minus opponent's optimal share on the rest
            int gain = suffix[i] - dp(i + X, Math.max(M, X));
            best = Math.max(best, gain);
        }
        memo[i][M] = best;
        return best;
    }

    public static void main(String[] args) {
        StoneGameII sol = new StoneGameII();
        System.out.println(sol.stoneGameII(new int[]{2, 7, 9, 4, 4})); // 10
        System.out.println(sol.stoneGameII(new int[]{1, 2, 3, 4, 5, 100})); // 104
    }
}

/* COMPLEXITY: Time O(n^3), Space O(n^2) for the memo table.
   TIPS/GOTCHAS: Use suffix sums so each state is O(2M) not O(n). Update M = max(M, X), never M = X. dp returns the CURRENT mover's stones, so subtraction flips perspective each call. */
