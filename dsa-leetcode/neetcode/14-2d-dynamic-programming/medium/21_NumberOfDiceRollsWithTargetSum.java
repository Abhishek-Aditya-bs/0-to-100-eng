/*
Problem 21: Number of Dice Rolls with Target Sum  [2-D Dynamic Programming | Medium]
LeetCode: 1155 - https://leetcode.com/problems/number-of-dice-rolls-with-target-sum/

--- PROBLEM STATEMENT ---
You have n dice, and each die has k faces numbered from 1 to k. Return the number of
possible ways (out of k^n total) to roll the dice so the sum of the face-up numbers
equals target. Since the answer may be large, return it modulo 1e9 + 7.

Constraints: 1 <= n, k <= 30; 1 <= target <= 1000.

Example:
  Input: n = 2, k = 6, target = 7
  Output: 6
  (Pairs summing to 7: (1,6),(2,5),(3,4),(4,3),(5,2),(6,1))

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every combination of face values for the n dice and count how many sum to
target. That is k^n combinations, so time is O(k^n) which blows up immediately for
n,k up to 30. Space is O(n) for the recursion stack. Clearly infeasible.

--- OPTIMAL (how I'd explain it in an interview) ---
Define dp[i][s] = number of ways to reach sum s using the first i dice. To extend from
i-1 dice to i dice, the i-th die shows some face f in 1..k, so dp[i][s] = sum over
f of dp[i-1][s-f]. Base case dp[0][0] = 1 (zero dice, sum 0). Answer is dp[n][target].
This is O(n * target * k) time and O(n * target) space (reducible to O(target) with
a rolling 1-D array). Take everything mod 1e9+7.
*/

class NumberOfDiceRollsWithTargetSum {
    private static final int MOD = 1_000_000_007;

    public int numRollsToTarget(int n, int k, int target) {
        // dp[s] = ways to achieve sum s with the dice processed so far
        long[] dp = new long[target + 1];
        dp[0] = 1; // zero dice -> only sum 0 is reachable, in exactly 1 way

        for (int die = 1; die <= n; die++) {
            long[] next = new long[target + 1];
            for (int s = 1; s <= target; s++) {
                // current die can show face f in 1..k
                for (int f = 1; f <= k && f <= s; f++) {
                    next[s] = (next[s] + dp[s - f]) % MOD; // add ways to reach s-f before this die
                }
            }
            dp = next; // roll forward
        }
        return (int) dp[target];
    }

    public static void main(String[] args) {
        NumberOfDiceRollsWithTargetSum sol = new NumberOfDiceRollsWithTargetSum();
        System.out.println(sol.numRollsToTarget(2, 6, 7)); // 6
        System.out.println(sol.numRollsToTarget(30, 30, 500)); // 222616187
    }
}

/* COMPLEXITY: Time O(n * target * k), Space O(target).
   TIPS/GOTCHAS: Use long accumulation and apply MOD every addition; base case dp[0]=1 is essential. */
