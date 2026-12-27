/*
Problem 03: Paint House  [1-D Dynamic Programming | Medium]
LeetCode: 256 - https://leetcode.com/problems/paint-house/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There is a row of n houses; each can be painted one of three colors: red, blue, or green.
The cost of painting each house with a certain color is given by an n x 3 cost matrix,
where costs[i][0], costs[i][1], costs[i][2] are the costs of painting house i red, blue,
and green respectively. No two ADJACENT houses may have the same color. Return the minimum
total cost to paint all houses.
Constraints: costs.length == n, costs[i].length == 3; 0 <= cost <= 20.

Example:
  Input:  costs = [[17,2,17],[16,16,5],[14,3,19]]
  Output: 10     (blue=2, green=5, blue=3 -> 2+5+3 = 10)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach tries every valid coloring via recursion: for each house pick a color
different from the previous house's color, recursing down the row and summing costs. With
3 choices (constrained to 2 after the first) at each of n houses, this is O(2^n)-ish /
exponential time. It revisits identical (house, lastColor) states many times, so it is
wasteful for larger n.

--- OPTIMAL (how I'd explain it in an interview) ---
Use DP where dp[i][c] = min total cost to paint houses 0..i with house i painted color c.
The recurrence: dp[i][c] = costs[i][c] + min(dp[i-1][other two colors]). Because only three
colors exist, each transition is just costs[i][c] plus the min of the other two previous
values. I can do this in place by overwriting each row using the previous row, giving O(n)
time and O(1) extra space. Answer is the min of the last row.
*/

class PaintHouse {

    public int minCost(int[][] costs) {
        if (costs == null || costs.length == 0) return 0;
        // Running min cost to reach previous house painted red/blue/green.
        int prevR = costs[0][0], prevB = costs[0][1], prevG = costs[0][2];
        for (int i = 1; i < costs.length; i++) {
            // Paint house i color X = its cost + cheapest valid previous (not X)
            int curR = costs[i][0] + Math.min(prevB, prevG);
            int curB = costs[i][1] + Math.min(prevR, prevG);
            int curG = costs[i][2] + Math.min(prevR, prevB);
            prevR = curR;
            prevB = curB;
            prevG = curG;
        }
        return Math.min(prevR, Math.min(prevB, prevG)); // best final color
    }

    public static void main(String[] args) {
        PaintHouse s = new PaintHouse();
        System.out.println(s.minCost(new int[][]{{17, 2, 17}, {16, 16, 5}, {14, 3, 19}})); // 10
        System.out.println(s.minCost(new int[][]{{7, 6, 2}}));                              // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Only 3 colors, so "min of the other two" is cheap. Generalizes to k
   colors (Paint House II) where you track the two smallest previous values to stay O(nk). */
