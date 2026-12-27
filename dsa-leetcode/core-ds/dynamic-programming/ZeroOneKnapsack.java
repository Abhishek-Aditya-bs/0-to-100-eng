/*
 * PROBLEM:
 *   0/1 Knapsack — given item weights, values and a capacity W, choose a subset
 *   of items to maximize total value such that total weight <= W; each item used at most once.
 *
 * APPROACH:
 *   - State: dp[i][w] = max value using first i items with capacity w.
 *   - Transition: for item i (weight wt, value v):
 *       skip it    -> dp[i-1][w]
 *       take it     -> dp[i-1][w-wt] + v   (only if wt <= w)
 *     dp[i][w] = max(skip, take).
 *   - Base case: dp[0][*] = 0 (no items => no value).
 *   - 1D optimization: collapse to dp[w]; iterate w DOWNWARD so each item is used once.
 *
 * COMPLEXITY:
 *   Time:  O(n * W)        (n items, W capacity)
 *   Space: O(n * W) for 2D, O(W) for the 1D version.
 */
public class ZeroOneKnapsack {

    // 2D DP
    static int knapsack2D(int[] weights, int[] values, int W) {
        int n = weights.length;
        int[][] dp = new int[n + 1][W + 1];
        for (int i = 1; i <= n; i++) {
            int wt = weights[i - 1], v = values[i - 1];
            for (int w = 0; w <= W; w++) {
                dp[i][w] = dp[i - 1][w];                       // skip item i
                if (wt <= w) {                                  // take item i
                    dp[i][w] = Math.max(dp[i][w], dp[i - 1][w - wt] + v);
                }
            }
        }
        return dp[n][W];
    }

    // 1D space-optimized DP — iterate capacity downward to enforce "at most once"
    static int knapsack1D(int[] weights, int[] values, int W) {
        int[] dp = new int[W + 1];
        for (int i = 0; i < weights.length; i++) {
            int wt = weights[i], v = values[i];
            for (int w = W; w >= wt; w--) {                     // downward => each item once
                dp[w] = Math.max(dp[w], dp[w - wt] + v);
            }
        }
        return dp[W];
    }

    public static void main(String[] args) {
        int[] weights = {1, 3, 4, 5};
        int[] values  = {1, 4, 5, 7};
        int W = 7;
        System.out.println("Max value (2D): " + knapsack2D(weights, values, W));
        System.out.println("Max value (1D): " + knapsack1D(weights, values, W));
    }
}
