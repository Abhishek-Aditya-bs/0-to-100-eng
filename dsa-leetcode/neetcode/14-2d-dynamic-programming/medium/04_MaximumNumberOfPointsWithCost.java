/*
Problem 04: Maximum Number of Points with Cost  [2-D Dynamic Programming | Medium]
LeetCode: 1937 - https://leetcode.com/problems/maximum-number-of-points-with-cost/

--- PROBLEM STATEMENT ---
You are given an m x n integer matrix points. You start with 0 points and pick exactly one
cell in each row. Picking cell (r, c) adds points[r][c]. Between adjacent rows r and r+1, if you
pick columns c1 and c2, you lose abs(c1 - c2) points. Maximize the total score.
Constraints: 1 <= m, n <= 10^5; m * n <= 10^5; 0 <= points[r][c] <= 10^5.

Example:
  Input: points = [[1,2,3],[1,5,1],[3,1,1]]
  Output: 9   (pick col 2 in row 0 (3), col 1 in row 1 (5), col 0 in row 2 (3);
               penalties |2-1|+|1-0| = 2; total = 3+5+3 - 2 = 9)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each row, for each column, look back at every column of the previous row and take the best
prior score minus the column distance penalty. That inner double loop over columns makes the
transition O(n^2) per row, so the whole thing is O(m*n^2). With m*n up to 10^5 and n possibly
10^5, this blows up to ~10^10 and times out.

--- OPTIMAL (how I'd explain it in an interview) ---
Split the penalty abs(c1-c2) into two directions. For a fixed current column j, the best from
the left is max over c<=j of prev[c] + c (then subtract j), and from the right is max over
c>=j of prev[c] - c (then add j). I precompute a left-to-right running max of (prev[c] + c) and
a right-to-left running max of (prev[c] - c). Each cell then combines them in O(1), giving an
O(m*n) overall solution with O(n) space. Use long to avoid overflow.
*/

class MaximumNumberOfPointsWithCost {
    public long maxPoints(int[][] points) {
        int n = points[0].length;
        long[] prev = new long[n];
        for (int j = 0; j < n; j++) prev[j] = points[0][j];

        for (int i = 1; i < points.length; i++) {
            // left[j] = best (prev[c] + c) for c <= j  -> contributes (left[j] - j) to column j
            long[] left = new long[n];
            left[0] = prev[0] + 0;
            for (int j = 1; j < n; j++) left[j] = Math.max(left[j - 1], prev[j] + j);

            // right[j] = best (prev[c] - c) for c >= j -> contributes (right[j] + j) to column j
            long[] right = new long[n];
            right[n - 1] = prev[n - 1] - (n - 1);
            for (int j = n - 2; j >= 0; j--) right[j] = Math.max(right[j + 1], prev[j] - j);

            long[] cur = new long[n];
            for (int j = 0; j < n; j++) {
                long best = Math.max(left[j] - j, right[j] + j); // best transition into column j
                cur[j] = best + points[i][j];
            }
            prev = cur;
        }

        long ans = 0;
        for (long v : prev) ans = Math.max(ans, v);
        return ans;
    }

    public static void main(String[] args) {
        MaximumNumberOfPointsWithCost sol = new MaximumNumberOfPointsWithCost();
        System.out.println(sol.maxPoints(new int[][]{{1,2,3},{1,5,1},{3,1,1}})); // 9
        System.out.println(sol.maxPoints(new int[][]{{1,5},{2,3},{4,2}}));       // 11
    }
}

/* COMPLEXITY: Time O(m*n), Space O(n).
   TIPS/GOTCHAS: The prefix/suffix-max trick removes the abs() penalty's O(n) inner loop. Use
   long: scores can reach m * 10^5 = 10^10, which overflows int. */
