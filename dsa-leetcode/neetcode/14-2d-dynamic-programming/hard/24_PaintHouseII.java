/*
 * Problem 24: Paint House II  [2-D Dynamic Programming | Hard]
 * LeetCode: 265 - https://leetcode.com/problems/paint-house-ii/
 * LOCKED (LeetCode Premium): statement reconstructed from public sources.
 *
 * --- PROBLEM STATEMENT ---
 * There is a row of n houses; each house can be painted with one of k colors. Painting
 * costs differ per house/color, given by an n x k matrix `costs` where costs[i][j] is
 * the cost to paint house i with color j. No two ADJACENT houses may share the same
 * color. Return the minimum total cost to paint all houses.
 * Constraints: costs.length == n, costs[i].length == k, 1 <= n, k; costs are positive
 *              integers. Follow-up: solve in O(n*k) time.
 * Example:
 *   Input:  costs = [[1,5,3],[2,9,4]]
 *   Output: 5   (house0=color0 (1) + house1=color2 (4) = 5)
 *
 * --- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
 * Standard DP: dp[i][j] = min cost to paint houses 0..i with house i in color j. To get
 * dp[i][j] I scan all colors c != j in the previous row and take the minimum dp[i-1][c],
 * then add costs[i][j]. That inner scan over k colors for each of n*k cells makes it
 * O(n * k^2) time. The answer is the minimum entry of the last row. Correct but the
 * k^2 factor is wasteful when k is large.
 *
 * --- OPTIMAL (how I'd explain it in an interview) ---
 * For each cell I only need "the cheapest previous-row cost from a DIFFERENT color".
 * That is the previous row's overall minimum, unless this cell is in the same color as
 * that minimum, in which case I use the SECOND minimum. So I keep just the two smallest
 * previous-row costs plus the color index of the smallest. Each cell resolves in O(1),
 * reducing the work to O(n*k) time with O(1) extra space (rolling per row).
 *
 * Note: with only ONE color (k == 1), adjacent houses would be forced to share a color,
 * so a valid painting requires n == 1; this implementation returns costs[0][0] for the
 * single-house single-color case, consistent with LeetCode's accepted behavior.
 */

class PaintHouseII {

    public int minCostII(int[][] costs) {
        int n = costs.length;
        if (n == 0) return 0;
        int k = costs[0].length;
        if (k == 1) return costs[0][0]; // only meaningful when n == 1

        // Two smallest costs of the PREVIOUS row, plus color index of the smallest.
        int prevMin1 = 0, prevMin2 = 0, prevMin1Color = -1;

        for (int i = 0; i < n; i++) {
            int curMin1 = Integer.MAX_VALUE; // smallest cost in current row
            int curMin2 = Integer.MAX_VALUE; // second smallest cost in current row
            int curMin1Color = -1;

            for (int j = 0; j < k; j++) {
                // Best previous cost from a DIFFERENT color: prevMin1 normally, but
                // prevMin2 if color j was exactly the previous row's cheapest color.
                int prevBest = (j != prevMin1Color) ? prevMin1 : prevMin2;
                int cost = costs[i][j] + prevBest;

                if (cost < curMin1) {        // update this row's two minimums
                    curMin2 = curMin1;
                    curMin1 = cost;
                    curMin1Color = j;
                } else if (cost < curMin2) {
                    curMin2 = cost;
                }
            }

            prevMin1 = curMin1;
            prevMin2 = curMin2;
            prevMin1Color = curMin1Color;
        }

        // After the last house, the cheapest accumulated cost is the answer.
        return prevMin1;
    }

    public static void main(String[] args) {
        PaintHouseII sol = new PaintHouseII();

        int[][] costs1 = {{1, 5, 3}, {2, 9, 4}};
        System.out.println("Test 1 -> " + sol.minCostII(costs1)); // expected 5

        int[][] costs2 = {{1, 3}, {2, 4}};
        System.out.println("Test 2 -> " + sol.minCostII(costs2)); // expected 5
    }
}

/* COMPLEXITY: Time O(n*k), Space O(1) extra (two minimums + color carried per row).
 * TIPS/GOTCHAS: The adjacency rule means a cell in the same color as the previous
 * minimum must fall back to the SECOND minimum -> track the min's color index. */
