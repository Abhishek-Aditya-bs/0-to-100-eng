/*
Problem 43: Grid Game  [Arrays & Hashing | Medium]
LeetCode: 2017 - https://leetcode.com/problems/grid-game/

--- PROBLEM STATEMENT ---
You are given a 0-indexed 2 x n integer matrix grid where grid[r][c] is the points at cell (r, c).
Two robots start at (0, 0) and want to reach (1, n-1), moving only right or down. Robot 1 goes first
along some path, collecting and ZEROING every cell on its path. Then robot 2 traverses, collecting
the remaining points on its path. Robot 1 wants to MINIMIZE robot 2's total; robot 2 wants to
MAXIMIZE its own total. Both play optimally; return the points collected by robot 2.
Constraints: grid.length == 2; n == grid[r].length; 1 <= n <= 5*10^4; 1 <= grid[r][c] <= 10^5.
Example: Input grid = [[2,5,4],[1,5,1]]  Output 4
  Robot 1 drops down so that robot 2's best remaining path collects 0 + 0 + 4 + 0 = 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Robot 1's path on a 2-row grid is fully described by the single column k where it steps down from
the top row to the bottom row. So there are n candidate paths. For each candidate, zero out that
path, then run robot 2's optimal collection (which is itself another "best column to drop" choice),
and take robot 1's preferred (minimum) outcome. Recomputing robot 2's best from scratch for each k
by re-summing rows is O(n) per k, giving O(n^2) overall, which is too slow for n = 5*10^4.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix robot 1's drop column k. After it clears its path, the only nonzero cells robot 2 can reach are:
the TOP row strictly to the RIGHT of k (sum of grid[0][k+1..n-1]) or the BOTTOM row strictly to the
LEFT of k (sum of grid[1][0..k-1]). Robot 2 takes the larger of those two. Robot 1 chooses k to
minimize that maximum. Maintain a running prefix of the bottom row (left) and a suffix of the top
row (right) so each k is evaluated in O(1); answer = min over k of max(topRight, bottomLeft).
*/

class GridGame {

    public long gridGame(int[][] grid) {
        int n = grid[0].length;

        // topRight = sum of top row strictly to the right of the current drop column k.
        // Start with the full top row minus grid[0][0] (k=0 case: everything right of column 0).
        long topRight = 0;
        for (int c = 1; c < n; c++) topRight += grid[0][c];

        long bottomLeft = 0;          // sum of bottom row strictly to the left of k; empty when k=0
        long answer = Long.MAX_VALUE;

        for (int k = 0; k < n; k++) {
            // Robot 2's best, given robot 1 drops at column k:
            // it grabs the larger untouched region.
            long robot2Best = Math.max(topRight, bottomLeft);
            answer = Math.min(answer, robot2Best); // robot 1 minimizes robot 2's gain

            // Slide the drop column from k to k+1:
            // top cell just past k stops being "to the right", bottom cell at k becomes "to the left".
            if (k + 1 < n) topRight -= grid[0][k + 1];
            bottomLeft += grid[1][k];
        }
        return answer;
    }

    public static void main(String[] args) {
        GridGame sol = new GridGame();

        System.out.println(sol.gridGame(new int[][]{{2, 5, 4}, {1, 5, 1}}));      // 4
        System.out.println(sol.gridGame(new int[][]{{3, 3, 1}, {8, 5, 2}}));      // 4
        System.out.println(sol.gridGame(new int[][]{{1, 3, 1, 15}, {1, 3, 3, 1}})); // 7
    }
}

/* COMPLEXITY: Time O(n) single pass after an O(n) prefix setup, Space O(1).
   TIPS/GOTCHAS: Use long - row sums can reach 5*10^4 * 10^5 = 5*10^9 and overflow int. The robot-1
   path on 2 rows is just "which column to drop", which is the whole reason this collapses to O(n). */
