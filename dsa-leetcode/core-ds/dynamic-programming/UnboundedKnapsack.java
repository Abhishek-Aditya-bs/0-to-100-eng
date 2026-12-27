/*
 * PROBLEM:
 *   Unbounded Knapsack — given item weights, values and a capacity W, maximize total
 *   value with total weight <= W; each item may be used an unlimited number of times.
 *
 * APPROACH:
 *   - State: dp[w] = max value achievable with capacity w.
 *   - Transition: dp[w] = max over all items i with weight wt<=w of dp[w-wt] + value.
 *   - Key difference from 0/1: iterate capacity UPWARD so an item's updated value
 *     can be reused within the same item pass (allowing repeats).
 *   - Base case: dp[0] = 0.
 *
 * COMPLEXITY:
 *   Time:  O(n * W)   (n items, W capacity)
 *   Space: O(W)
 */
public class UnboundedKnapsack {

    static int knapsack(int[] weights, int[] values, int W) {
        int[] dp = new int[W + 1];
        for (int i = 0; i < weights.length; i++) {
            int wt = weights[i], v = values[i];
            for (int w = wt; w <= W; w++) {                     // upward => item reusable
                dp[w] = Math.max(dp[w], dp[w - wt] + v);
            }
        }
        return dp[W];
    }

    public static void main(String[] args) {
        int[] weights = {1, 3, 4, 5};
        int[] values  = {10, 40, 50, 70};
        int W = 8;
        System.out.println("Max value: " + knapsack(weights, values, W));
    }
}
