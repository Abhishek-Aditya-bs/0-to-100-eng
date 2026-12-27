/*
Problem 43: Score After Flipping Matrix  [Greedy | Medium]
LeetCode: 861 - https://leetcode.com/problems/score-after-flipping-matrix/

--- PROBLEM STATEMENT ---
You are given an m x n binary matrix `grid`. A move flips ALL values in a chosen row or a chosen
column (0 -> 1, 1 -> 0). After making any number of moves, each row is interpreted as a binary
number (left = most significant bit). Return the highest possible total sum of all these row
numbers.
Constraints: 1 <= m, n <= 20, grid[i][j] is 0 or 1.
Example: Input grid = [[0,0,1,1],[1,0,1,0],[1,1,0,0]] -> Output 39
  (after flips rows become 1111=15, 1001=9, 1111=15; sum = 39).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There are 2^m row-flip choices and 2^n column-flip choices, so trying every combination is
2^(m+n) which for n,m up to 20 is ~10^12 — far too slow. You could prune, but the real
observation is that flip order does not matter and each decision is independent, so we don't
need to search at all.

--- OPTIMAL (how I'd explain it in an interview) ---
Two greedy facts. First, the leftmost (most significant) bit dominates, so we want every row to
start with 1: flip any row whose first element is 0. Second, after fixing rows, for each remaining
column we flip it iff doing so increases the count of 1s in that column (i.e. if 1s < 0s). Then
compute each column's contribution: ones * (column place value). This is O(m*n) and needs no
search because each column's optimal state is independent once the leading bits are set.
*/

class ScoreAfterFlippingMatrix {
    static int matrixScore(int[][] grid) {
        int m = grid.length, n = grid[0].length;

        // Step 1: ensure every row's leading bit is 1 (flip the row if it starts with 0).
        for (int i = 0; i < m; i++) {
            if (grid[i][0] == 0) {
                for (int j = 0; j < n; j++) grid[i][j] ^= 1; // XOR 1 flips the bit
            }
        }

        // Step 2: column j contributes (place value) per 1. The first column is all 1s => m ones.
        int score = m * (1 << (n - 1));           // leftmost column fully set
        for (int j = 1; j < n; j++) {
            int ones = 0;
            for (int i = 0; i < m; i++) ones += grid[i][j];
            int best = Math.max(ones, m - ones);  // flip column if more 0s than 1s
            score += best * (1 << (n - 1 - j));   // add place value * number of 1s
        }
        return score;
    }

    public static void main(String[] args) {
        System.out.println(matrixScore(new int[][]{{0, 0, 1, 1}, {1, 0, 1, 0}, {1, 1, 0, 0}})); // 39
        System.out.println(matrixScore(new int[][]{{0}})); // 1
    }
}

/* COMPLEXITY: Time O(m*n), Space O(1) (flips done in place).
   TIPS/GOTCHAS: Leading bit is worth more than all lower bits combined, so always set it to 1
   first. After that, columns are independent; choose max(ones, m-ones). Use bit-shift for place
   values; n <= 20 keeps it within int. */
