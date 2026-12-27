/*
Problem 10: Minimum Number of Arrows to Burst Balloons  [Intervals | Medium]
LeetCode: 452 - https://leetcode.com/problems/minimum-number-of-arrows-to-burst-balloons/

--- PROBLEM STATEMENT ---
There are some spherical balloons taped to a wall. Each balloon is given as a
horizontal interval points[i] = [x_start, x_end] (inclusive). An arrow shot
straight up at x bursts a balloon if x_start <= x <= x_end. Arrows travel
infinitely upward. Return the minimum number of arrows that must be shot to burst
all balloons.

Constraints:
- 1 <= points.length <= 10^5
- points[i].length == 2
- -2^31 <= x_start <= x_end <= 2^31 - 1  (use long-safe comparisons)

Example:
  Input:  points = [[10,16],[2,8],[1,6],[7,12]]
  Output: 2   (arrow at x=6 bursts [2,8],[1,6]; arrow at x=11 bursts [10,16],[7,12])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try to greedily/exhaustively cover balloons: pick a coordinate, see which
balloons it bursts, remove them, repeat, exploring different shot positions. A
naive search over candidate x positions and balloon subsets is exponential, and
even a per-pair overlap check is O(n^2). This is really a minimum-points-to-stab
problem; the brute version just rediscovers overlaps slowly.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the classic "minimum number of points to stab all intervals." Sort
balloons by END coordinate. Shoot the first arrow at the end of the
earliest-ending balloon; that arrow bursts every subsequent balloon whose start
<= that arrow position. Skip all those, and when a balloon starts strictly after
the current arrow, we need a NEW arrow placed at that balloon's end. Each new
arrow greedily covers the most balloons possible. O(n log n).
*/

import java.util.Arrays;

class MinimumNumberOfArrowsToBurstBalloons {

    public int findMinArrowShots(int[][] points) {
        if (points.length == 0) return 0;

        // Sort by END coordinate. Use Long.compare to avoid int overflow on subtraction.
        Arrays.sort(points, (a, b) -> Long.compare(a[1], b[1]));

        int arrows = 1;
        long arrowPos = points[0][1]; // first arrow at end of earliest-ending balloon

        for (int i = 1; i < points.length; i++) {
            // Balloon starts after current arrow -> it isn't burst; need a new arrow.
            if (points[i][0] > arrowPos) {
                arrows++;
                arrowPos = points[i][1]; // place new arrow at this balloon's end
            }
            // else: this balloon's start <= arrowPos, so the current arrow bursts it.
        }
        return arrows;
    }

    public static void main(String[] args) {
        MinimumNumberOfArrowsToBurstBalloons s = new MinimumNumberOfArrowsToBurstBalloons();
        System.out.println(s.findMinArrowShots(
                new int[][]{{10, 16}, {2, 8}, {1, 6}, {7, 12}})); // 2
        System.out.println(s.findMinArrowShots(
                new int[][]{{1, 2}, {3, 4}, {5, 6}, {7, 8}}));     // 4
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(log n) for sort.
   TIPS/GOTCHAS: Sort by END and compare with Long.compare to dodge int overflow
   (coords span full int range). New arrow only when start > current arrow position. */
