/*
Problem 04: Stone Game III  [1-D Dynamic Programming | Hard]
LeetCode: 1406 - https://leetcode.com/problems/stone-game-iii/

--- PROBLEM STATEMENT ---
Alice and Bob play with a row of stones; stoneValue[i] is the value of the i-th stone (can be
negative). They alternate turns, Alice first. On each turn a player takes the first 1, 2, or 3
stones from the remaining front of the row. The score of each player is the sum of values of
stones they took. Both play optimally to maximize their own score. Return "Alice", "Bob", or
"Tie" for who wins.

Constraints:
  - 1 <= stoneValue.length <= 5 * 10^4
  - -1000 <= stoneValue[i] <= 1000

Example:
  Input: stoneValue = [1,2,3,7]
  Output: "Bob"
  (Whatever Alice takes from the front, Bob ends up ahead.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is recursion from index 0 where the current player tries taking 1, 2, or 3
stones and recurses on the rest, modeling the opponent's optimal play. Without caching, each
position branches three ways and overlapping subproblems are recomputed, giving roughly
exponential O(3^n) time, which is impossible for n up to 5*10^4. It's correct but only viable
for tiny arrays.

--- OPTIMAL (how I'd explain it in an interview) ---
Use suffix DP with the relative-score trick. Let dp[i] be the maximum score difference (current
player minus opponent) achievable using stones from index i to the end, assuming both play
optimally. The current player picks k=1,2,3 stones, gains their sum, and then faces the opponent
whose advantage from the rest is dp[i+k]; so dp[i] = max over k of (prefixSum of taken stones -
dp[i+k]). Subtracting dp[i+k] flips perspective to the opponent. dp[0] > 0 means Alice wins,
< 0 Bob, == 0 Tie. This is O(n) time, O(n) space.
*/

class StoneGameIII {
    public String stoneGameIII(int[] stoneValue) {
        int n = stoneValue.length;
        // dp[i] = best (myScore - opponentScore) for the player to move at index i.
        int[] dp = new int[n + 1]; // dp[n] = 0: no stones left
        for (int i = n - 1; i >= 0; i--) {
            int take = 0;
            dp[i] = Integer.MIN_VALUE;
            // Try taking 1, 2, or 3 stones from the front of the remaining suffix.
            for (int k = 0; k < 3 && i + k < n; k++) {
                take += stoneValue[i + k];          // running sum of stones I take this turn
                dp[i] = Math.max(dp[i], take - dp[i + k + 1]); // subtract opponent's best on the rest
            }
        }
        if (dp[0] > 0) return "Alice";
        if (dp[0] < 0) return "Bob";
        return "Tie";
    }

    public static void main(String[] args) {
        StoneGameIII s = new StoneGameIII();
        System.out.println(s.stoneGameIII(new int[]{1,2,3,7}));   // Bob
        System.out.println(s.stoneGameIII(new int[]{1,2,3,-9}));  // Alice
        System.out.println(s.stoneGameIII(new int[]{1,2,3,6}));   // Tie
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (reducible to O(1) with a 4-element rolling window).
   TIPS/GOTCHAS: The relative-score (difference) formulation is the key - dp[i] - dp[i+k]
   inverts whose turn it is. Values can be negative so a player may take fewer stones strategically. */
