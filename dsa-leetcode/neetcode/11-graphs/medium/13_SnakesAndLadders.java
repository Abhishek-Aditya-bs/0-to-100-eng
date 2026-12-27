/*
Problem 13: Snakes And Ladders  [Graphs | Medium]
LeetCode: 909 - https://leetcode.com/problems/snakes-and-ladders/

--- PROBLEM STATEMENT ---
You are given an n x n integer matrix `board` where the squares are labeled 1..n*n in a
Boustrophedon (zigzag) order, starting at the bottom-left. You start on square 1. Each
move you roll a die and advance 1..6 squares (capped at n*n). If a square has a snake or
ladder (board value != -1), you MUST move to that destination. Return the least number of
moves to reach square n*n, or -1 if impossible.
Constraints: n == board.length == board[i].length; 2 <= n <= 20; board[i][j] is -1 or in
[1, n*n]. You don't follow a snake/ladder from the destination of another snake/ladder.

Example:
Input:  board = [[-1,-1,-1,-1,-1,-1],
                 [-1,-1,-1,-1,-1,-1],
                 [-1,-1,-1,-1,-1,-1],
                 [-1,35,-1,-1,13,-1],
                 [-1,-1,-1,-1,-1,-1],
                 [-1,15,-1,-1,-1,-1]]
Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could try DFS exploring every dice sequence, recursing on all 6 outcomes from each
square. That explodes exponentially because the same squares get revisited along many
paths, and without memo it never terminates cleanly on cycles caused by snakes. Even with
memo it's awkward to define "min moves" recursively given snakes can send you backward.

--- OPTIMAL (how I'd explain it in an interview) ---
This is an unweighted shortest-path problem: each square is a node, and from square s you
have up to 6 outgoing edges to s+1..s+6 (each edge cost 1), with snakes/ladders rewriting
the landing square. BFS from square 1 gives the minimum number of moves because every edge
has equal weight. The only tricky part is converting a 1-based label to (row, col) under
the zigzag layout. Mark visited squares so we don't reprocess them. O(n^2) nodes/edges.
*/

import java.util.*;

class SnakesAndLadders {

    public int snakesAndLadders(int[][] board) {
        int n = board.length;
        int target = n * n;
        boolean[] visited = new boolean[target + 1]; // index by square label
        Deque<int[]> queue = new ArrayDeque<>();      // {square, moves}
        queue.add(new int[]{1, 0});
        visited[1] = true;

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            int square = cur[0], moves = cur[1];
            if (square == target) return moves;

            // Try all dice rolls 1..6.
            for (int d = 1; d <= 6 && square + d <= target; d++) {
                int next = square + d;
                int val = getValue(board, next, n); // follow snake/ladder if present
                if (val != -1) next = val;
                if (!visited[next]) {
                    visited[next] = true;
                    queue.add(new int[]{next, moves + 1});
                }
            }
        }
        return -1; // target unreachable
    }

    // Convert 1-based label to board value, handling boustrophedon layout.
    private int getValue(int[][] board, int label, int n) {
        int idx = label - 1;          // 0-based
        int row = idx / n;            // rows counted from the bottom
        int col = idx % n;
        int r = n - 1 - row;          // actual matrix row (bottom-up)
        // Odd rows from the bottom run right-to-left.
        if (row % 2 == 1) col = n - 1 - col;
        return board[r][col];
    }

    public static void main(String[] args) {
        SnakesAndLadders s = new SnakesAndLadders();
        int[][] board = {
            {-1,-1,-1,-1,-1,-1},
            {-1,-1,-1,-1,-1,-1},
            {-1,-1,-1,-1,-1,-1},
            {-1,35,-1,-1,13,-1},
            {-1,-1,-1,-1,-1,-1},
            {-1,15,-1,-1,-1,-1}
        };
        System.out.println(s.snakesAndLadders(board)); // 4
        System.out.println(s.snakesAndLadders(new int[][]{{-1,-1},{-1,3}})); // 1
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2).
   TIPS/GOTCHAS: BFS (not DFS) for fewest moves since edges are unweighted. The boustrophedon
   coordinate conversion is the easy place to slip; only follow one snake/ladder per landing. */
