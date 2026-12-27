/*
Problem 23: Out of Boundary Paths  [2-D Dynamic Programming | Medium]
LeetCode: 576 - https://leetcode.com/problems/out-of-boundary-paths/

--- PROBLEM STATEMENT ---
There is an m x n grid with a ball at position (startRow, startColumn). You may move the
ball to one of the four adjacent cells (up/down/left/right). You can make at most maxMove
moves. Count the number of paths that move the ball out of the grid boundary. Because the
answer can be large, return it modulo 1e9 + 7.

Constraints: 1 <= m, n <= 50; 0 <= maxMove <= 50;
             0 <= startRow < m; 0 <= startColumn < n.

Example:
  Input: m = 2, n = 2, maxMove = 2, startRow = 0, startColumn = 0
  Output: 6

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
DFS from the start: at each cell, if the ball is off the grid count 1 path, otherwise if
moves remain branch into all four neighbors and sum the results. With 4 choices per move
over maxMove moves this is O(4^maxMove) time and O(maxMove) stack space, which is far too
slow for maxMove up to 50.

--- OPTIMAL (how I'd explain it in an interview) ---
Cache states by (movesUsed, row, col) since many paths revisit the same cell with the
same moves left; this is a 3-D DP. Let dp[k][r][c] = number of ways to exit the boundary
starting at (r,c) using at most k moves. Each move adds the four neighbor results, and a
move that lands off-grid contributes 1. I iterate k from 1..maxMove, building from the
previous layer. Time is O(maxMove * m * n) and space O(m * n) with two rolling layers,
applying the modulus on every addition.
*/

class OutOfBoundaryPaths {
    private static final int MOD = 1_000_000_007;

    public int findPaths(int m, int n, int maxMove, int startRow, int startColumn) {
        // count[r][c] = ways to be at (r,c) after the current number of moves
        long[][] count = new long[m][n];
        count[startRow][startColumn] = 1;
        int[][] dirs = {{1,0},{-1,0},{0,1},{0,-1}};
        long result = 0;

        for (int move = 0; move < maxMove; move++) {
            long[][] next = new long[m][n];
            for (int r = 0; r < m; r++) {
                for (int c = 0; c < n; c++) {
                    if (count[r][c] == 0) continue;     // no balls here, skip
                    long ways = count[r][c];
                    for (int[] d : dirs) {
                        int nr = r + d[0], nc = c + d[1];
                        if (nr < 0 || nr >= m || nc < 0 || nc >= n) {
                            result = (result + ways) % MOD; // stepped off the grid -> a valid path
                        } else {
                            next[nr][nc] = (next[nr][nc] + ways) % MOD; // stays in grid
                        }
                    }
                }
            }
            count = next; // advance one move
        }
        return (int) result;
    }

    public static void main(String[] args) {
        OutOfBoundaryPaths sol = new OutOfBoundaryPaths();
        System.out.println(sol.findPaths(2, 2, 2, 0, 0)); // 6
        System.out.println(sol.findPaths(1, 3, 3, 0, 1)); // 12
    }
}

/* COMPLEXITY: Time O(maxMove * m * n), Space O(m * n).
   TIPS/GOTCHAS: Spreading counts outward (forward DP) avoids recursion; add to result whenever a move exits the grid. */
