/*
Problem 17: Coin Path  [1-D Dynamic Programming | Hard]
LeetCode: 656 - https://leetcode.com/problems/coin-path/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an integer array coins (1-indexed conceptually) and an integer maxJump. From
index i you may jump to any index in the range [i+1, i+maxJump]. coins[i] is the cost of
landing on index i. If coins[i] == -1, index i cannot be visited at all. Start at index 1
(the first element) and reach the last index with MINIMUM total cost. Return the path as a
list of 1-indexed positions. If multiple minimum-cost paths exist, return the lexicographically
smallest one. If it's impossible to reach the end, return an empty list.

Constraints:
  - 1 <= coins.length <= 1000
  - -1 <= coins[i] <= 100
  - 1 <= maxJump <= 100
  - coins.length and maxJump fit in int

Example:
  Input:  coins = [1,2,4,-1,2], maxJump = 2
  Output: [1,3,5]
  Explanation: cost = coins[0]+coins[2]+coins[4] = 1+4+2 = 7. Index 4 (value -1) is unreachable
               so we jump 1 -> 3 -> 5 (using 1-indexed positions).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse from index 0: try every jump of length 1..maxJump, accumulate cost, and at the end keep
the cheapest full path. Without memoization the number of paths is exponential in n (each
position branching up to maxJump ways), which is infeasible. We also need careful tie-breaking
to return the lexicographically smallest path, which the naive enumeration handles only by
comparing full paths.

--- OPTIMAL (how I'd explain it in an interview) ---
DP from the END backwards. Let dp[i] = minimum cost to travel from index i to the last index,
and next[i] = the chosen next index on that optimal path. Process i from n-1 down to 0: skip
indices with coins[i] == -1; otherwise scan j in [i+1, i+maxJump] and pick the j giving the
smallest coins[i] + dp[j], breaking ties toward the SMALLER j (which yields the lexicographically
smallest path because we build it left-to-right from index 0). Finally, if dp[0] is reachable,
follow next[] from 0 to reconstruct the path (converting to 1-indexed). O(n * maxJump) time.
*/

import java.util.ArrayList;
import java.util.List;

class CoinPath {

    public List<Integer> cheapestJump(int[] coins, int maxJump) {
        int n = coins.length;
        List<Integer> result = new ArrayList<>();
        if (n == 0 || coins[n - 1] == -1) return result; // can't even land on the end

        long[] dp = new long[n];   // min cost from i to the end
        int[] next = new int[n];   // next index on the optimal path (-1 = none)
        final long INF = Long.MAX_VALUE / 2;

        for (int i = 0; i < n; i++) { dp[i] = INF; next[i] = -1; }
        dp[n - 1] = coins[n - 1];  // standing on the last index costs its own coin

        // Fill dp from right to left.
        for (int i = n - 2; i >= 0; i--) {
            if (coins[i] == -1) continue; // forbidden cell, unreachable
            // Try every reachable jump destination.
            for (int j = i + 1; j <= i + maxJump && j < n; j++) {
                if (dp[j] == INF) continue; // can't reach the end from j
                long cost = coins[i] + dp[j];
                // Strict < keeps the SMALLEST j on ties -> lexicographically smallest path.
                if (cost < dp[i]) {
                    dp[i] = cost;
                    next[i] = j;
                }
            }
        }

        if (dp[0] == INF) return result; // end unreachable from start

        // Reconstruct path (convert 0-indexed -> 1-indexed).
        for (int i = 0; i != -1; i = next[i]) {
            result.add(i + 1);
        }
        return result;
    }

    public static void main(String[] args) {
        CoinPath s = new CoinPath();
        System.out.println(s.cheapestJump(new int[]{1, 2, 4, -1, 2}, 2)); // [1, 3, 5]
        System.out.println(s.cheapestJump(new int[]{1, 2, 4, -1, 2}, 1)); // [] (index 4 blocks the only path)
    }
}

/* COMPLEXITY: Time O(n * maxJump), Space O(n).
   TIPS/GOTCHAS: Process right-to-left and use STRICT < so the earliest (smallest) next index wins
   ties, giving the lexicographically smallest path when reconstructed forward from index 0. */
