/*
Problem 19: Cherry Pickup  [2-D Dynamic Programming | Hard]
LeetCode: 741 - https://leetcode.com/problems/cherry-pickup/

--- PROBLEM STATEMENT ---
Given an n x n grid where each cell is 0 (empty), 1 (a cherry), or -1 (a thorn/blocked), you
start at (0,0) and:
1. Walk to (n-1,n-1) moving only right or down through valid cells, collecting cherries.
2. Then walk back to (0,0) moving only left or up through valid cells, collecting cherries.
Picking up a cherry sets that cell to 0. Return the maximum cherries you can collect on the
round trip; if no valid round trip exists (no path), return 0.

Constraints:
- n == grid.length == grid[i].length, 1 <= n <= 50
- grid[i][j] is -1, 0, or 1; grid[0][0] and grid[n-1][n-1] are not -1.

Example:
  Input: grid = [[0,1,-1],[1,0,-1],[1,1,1]]
  Output: 5

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A greedy "best path down then best path back" is wrong because the two trips interact. The
naive correct idea is to enumerate all monotone paths to the corner and back, mark collected
cherries, and maximize - exponential in n and clearly intractable for n up to 50.

--- OPTIMAL (how I'd explain it in an interview) ---
A round trip down-then-back is equivalent to TWO people walking simultaneously from (0,0) to
(n-1,n-1), both only moving right/down. Since both take the same number of steps t, if person
1 is at row r1 then column = t - r1, similarly for person 2. State is (t, r1, r2). At each step
collect grid[r1][c1] plus grid[r2][c2] (only once if they're on the same cell). Transition over
the 4 move combos (down/right for each). Time O(n^3), space O(n^2) per step / O(n^3) memo.
*/

class CherryPickup {
    int[][] grid;
    int n;
    Integer[][][] memo;

    public int cherryPickup(int[][] grid) {
        this.grid = grid;
        this.n = grid.length;
        this.memo = new Integer[n][n][n]; // [r1][c1][r2]; r2 determines c2 = r1+c1-r2
        int res = dp(0, 0, 0);
        return Math.max(0, res); // no valid path -> 0
    }

    // two walkers at (r1,c1) and (r2,c2) where c2 = r1+c1 - r2 (same step count)
    private int dp(int r1, int c1, int r2) {
        int c2 = r1 + c1 - r2;
        // bounds / thorn checks
        if (r1 >= n || c1 >= n || r2 >= n || c2 >= n
                || grid[r1][c1] == -1 || grid[r2][c2] == -1) {
            return Integer.MIN_VALUE; // invalid path
        }
        if (r1 == n - 1 && c1 == n - 1) return grid[r1][c1]; // both reached the corner
        if (memo[r1][c1][r2] != null) return memo[r1][c1][r2];

        // cherries at the current two cells (count shared cell only once)
        int cherries = grid[r1][c1];
        if (r1 != r2 || c1 != c2) cherries += grid[r2][c2];

        // each walker moves down or right -> 4 combinations
        int best = Integer.MIN_VALUE;
        best = Math.max(best, dp(r1 + 1, c1, r2 + 1));     // both down
        best = Math.max(best, dp(r1 + 1, c1, r2));         // p1 down, p2 right
        best = Math.max(best, dp(r1, c1 + 1, r2 + 1));     // p1 right, p2 down
        best = Math.max(best, dp(r1, c1 + 1, r2));         // both right

        if (best == Integer.MIN_VALUE) return memo[r1][c1][r2] = Integer.MIN_VALUE;
        return memo[r1][c1][r2] = cherries + best;
    }

    public static void main(String[] args) {
        CherryPickup s = new CherryPickup();
        System.out.println(s.cherryPickup(new int[][]{{0, 1, -1}, {1, 0, -1}, {1, 1, 1}})); // 5
        System.out.println(s.cherryPickup(new int[][]{{1, 1, -1}, {1, -1, 1}, {-1, 1, 1}})); // 0
    }
}

/* COMPLEXITY: Time O(n^3), Space O(n^3) memo.
   TIPS/GOTCHAS: Model as two simultaneous downward walkers, not a there-and-back path. When
   both walkers share a cell, count its cherry only once. Return max(0, result) for no path. */
