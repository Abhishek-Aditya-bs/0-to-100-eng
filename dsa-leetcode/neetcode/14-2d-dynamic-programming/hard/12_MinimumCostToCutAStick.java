/*
Problem 12: Minimum Cost to Cut a Stick  [2-D Dynamic Programming | Hard]
LeetCode: 1547 - https://leetcode.com/problems/minimum-cost-to-cut-a-stick/

--- PROBLEM STATEMENT ---
Given a wooden stick of length n units (positions 0..n) and an array cuts of positions
where cuts must be made, you can perform the cuts in any order. The cost of one cut is the
current length of the stick being cut. After a cut the stick splits into two smaller sticks;
future cuts cost the length of the sub-stick they fall on. Return the minimum total cost.

Constraints:
- 2 <= n <= 1e6
- 1 <= cuts.length <= 100, 1 <= cuts[i] <= n - 1, all cuts distinct

Example:
  Input: n = 7, cuts = [1,3,4,5]
  Output: 16
  (One optimal order yields total cost 16.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every order of performing the cuts: pick a cut, pay the current sub-stick length,
recurse on the two halves. That's effectively all permutations of cuts, O(m!) time, far
too slow for m up to 100. The order clearly matters, so naive permutation search is the
straightforward but intractable idea.

--- OPTIMAL (how I'd explain it in an interview) ---
This is interval/matrix-chain DP. Sort the cut positions and add sentinels 0 and n. Let
dp[i][j] = min cost to fully cut the stick segment between cut points i and j. The first
cut k made inside (i, j) costs points[j]-points[i] (the segment length) plus the cost of
the two resulting segments. We minimize over k. Build by increasing interval length.
Time O(m^3), space O(m^2), where m is number of cut points including sentinels.
*/

import java.util.Arrays;

class MinimumCostToCutAStick {
    public int minCost(int n, int[] cuts) {
        int m = cuts.length;
        // add sentinels 0 and n, then sort all cut positions
        int[] pts = Arrays.copyOf(cuts, m + 2);
        pts[m] = 0;
        pts[m + 1] = n;
        Arrays.sort(pts);

        int len = pts.length;
        // dp[i][j] = min cost to cut all interior points strictly between pts[i] and pts[j]
        int[][] dp = new int[len][len];

        // iterate by increasing gap between the two boundary points
        for (int gap = 2; gap < len; gap++) {
            for (int i = 0; i + gap < len; i++) {
                int j = i + gap;
                int best = Integer.MAX_VALUE;
                // try each interior cut k as the first cut in this segment
                for (int k = i + 1; k < j; k++) {
                    // cost = this segment's length + cost of left part + cost of right part
                    int cost = (pts[j] - pts[i]) + dp[i][k] + dp[k][j];
                    best = Math.min(best, cost);
                }
                dp[i][j] = best;
            }
        }
        return dp[0][len - 1];
    }

    public static void main(String[] args) {
        MinimumCostToCutAStick s = new MinimumCostToCutAStick();
        System.out.println(s.minCost(7, new int[]{1, 3, 4, 5})); // 16
        System.out.println(s.minCost(9, new int[]{5, 6, 1, 4, 2})); // 22
    }
}

/* COMPLEXITY: Time O(m^3), Space O(m^2) with m = cuts + 2 sentinels.
   TIPS/GOTCHAS: Add 0 and n as boundaries and sort; the segment-length cost depends only
   on the outer boundaries pts[i],pts[j], not on which cut is made first. */
