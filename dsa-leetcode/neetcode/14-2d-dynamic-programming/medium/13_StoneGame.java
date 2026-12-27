/*
Problem 13: Stone Game  [2-D Dynamic Programming | Medium]
LeetCode: 877 - https://leetcode.com/problems/stone-game/

--- PROBLEM STATEMENT ---
Alice and Bob play with an even number of piles arranged in a row; piles[i] stones in pile i.
The total number of stones across all piles is odd (so there are no ties). Players alternate
turns, Alice first. On a turn a player takes the entire pile from either the start or the end of
the row. The player with the most stones at the end wins. Assuming both play optimally, return
true if Alice wins.
Constraints: 2 <= piles.length <= 500 (even); 1 <= piles[i] <= 500; sum is odd.
Example: piles = [5,3,4,5] -> Output: true (Alice takes 5 at the end, etc., and always wins).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Model it as a minimax recursion on the subarray [i..j]: the current player picks piles[i] or
piles[j], the opponent then plays optimally on the remaining range, and we track the score
difference (current player's stones minus opponent's). Without caching, every range branches into
two, producing O(2^n) calls and overlapping subproblems. The naive recursion is exponential.

--- OPTIMAL (how I'd explain it in an interview) ---
Use interval DP where dp[i][j] is the maximum score difference the player to move can achieve on
piles[i..j]. The recurrence is dp[i][j] = max(piles[i] - dp[i+1][j], piles[j] - dp[i][j-1]) — taking
a pile adds its value but flips the sign of the opponent's best result on the rest. Alice wins iff
dp[0][n-1] > 0. This is O(n^2). (Trick: because the count is even and total is odd, Alice can always
win by choosing all even-indexed or all odd-indexed piles, so the answer is literally always true —
but the DP is the general, interview-expected solution.)
*/

class StoneGame {
    public boolean stoneGame(int[] piles) {
        int n = piles.length;
        // dp[i][j] = best (current player minus opponent) score difference on piles[i..j]
        int[][] dp = new int[n][n];
        // Base case: single pile — current player simply takes it
        for (int i = 0; i < n; i++) dp[i][i] = piles[i];
        // Expand by interval length
        for (int len = 2; len <= n; len++) {
            for (int i = 0; i + len - 1 < n; i++) {
                int j = i + len - 1;
                // Take left pile: gain piles[i], opponent then gets dp[i+1][j]; or take right pile
                dp[i][j] = Math.max(piles[i] - dp[i + 1][j], piles[j] - dp[i][j - 1]);
            }
        }
        // Alice (first mover) wins if her advantage over the whole row is positive
        return dp[0][n - 1] > 0;
    }

    public static void main(String[] args) {
        StoneGame sol = new StoneGame();
        System.out.println(sol.stoneGame(new int[]{5, 3, 4, 5})); // true
        System.out.println(sol.stoneGame(new int[]{3, 7, 2, 3})); // true
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2) (reducible to O(n)).
   TIPS/GOTCHAS: dp stores a score DIFFERENCE, not absolute stones. The mathematical shortcut "always true" works only under this problem's constraints (even count + odd sum); the DP is the safe general answer. */
