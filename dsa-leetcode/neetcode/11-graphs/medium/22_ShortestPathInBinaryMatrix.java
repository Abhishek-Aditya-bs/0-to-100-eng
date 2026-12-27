/*
Problem 22: Shortest Path in Binary Matrix  [Graphs | Medium]
LeetCode: 1091 - https://leetcode.com/problems/shortest-path-in-binary-matrix/

--- PROBLEM STATEMENT ---
Given an n x n binary matrix grid, return the length of the shortest CLEAR path from the
top-left cell (0,0) to the bottom-right cell (n-1,n-1), or -1 if none exists. A clear path
visits only cells with value 0 and may move in all 8 directions (the path length is the
number of visited cells, including both endpoints). All adjacent cells on the path must be
8-directionally connected.
Constraints: n == grid.length == grid[i].length, 1 <= n <= 100, grid[i][j] in {0,1}.

Example:
  Input: grid = [[0,0,0],[1,1,0],[1,1,0]]
  Output: 4
  (Path: (0,0)->(0,1)->(0,2)->(1,2)->(2,2)? -> length 4 via 8-dir diagonals.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every possible clear path from start to end using DFS/backtracking and keep the
minimum number of cells. Because each cell branches into up to 8 neighbors, the number of
paths is exponential, giving roughly O(8^(n^2)) time which is hopeless for n up to 100.
Space is O(n^2) for the recursion/visited stack. This explores far more than needed since
unweighted shortest paths don't require trying every route.

--- OPTIMAL (how I'd explain it in an interview) ---
Every move costs the same (1 cell), so this is an unweighted shortest-path problem and BFS
from (0,0) finds it directly. I push the start with distance 1, then expand level by level
over all 8 neighbors, marking cells visited (I overwrite grid to 1 to avoid an extra array).
The first time I dequeue the target I return its distance. If the start or end is blocked or
the queue empties without reaching the end, I return -1. This is O(n^2) time and space.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class ShortestPathInBinaryMatrix {
    public int shortestPathBinaryMatrix(int[][] grid) {
        int n = grid.length;
        // If either endpoint is blocked there is no clear path
        if (grid[0][0] == 1 || grid[n-1][n-1] == 1) return -1;

        int[][] dirs = {{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}}; // 8 directions
        Deque<int[]> queue = new ArrayDeque<>();
        queue.offer(new int[]{0, 0});
        grid[0][0] = 1; // mark visited

        int dist = 1; // path length counts cells, start counts as 1
        while (!queue.isEmpty()) {
            int size = queue.size();
            for (int i = 0; i < size; i++) {
                int[] cur = queue.poll();
                if (cur[0] == n-1 && cur[1] == n-1) return dist; // reached bottom-right
                for (int[] d : dirs) {
                    int nr = cur[0] + d[0], nc = cur[1] + d[1];
                    if (nr < 0 || nc < 0 || nr >= n || nc >= n) continue;
                    if (grid[nr][nc] != 0) continue; // blocked or already visited
                    grid[nr][nc] = 1; // mark visited as we enqueue (prevents re-adding)
                    queue.offer(new int[]{nr, nc});
                }
            }
            dist++; // advance one BFS level
        }
        return -1; // target never reached
    }

    public static void main(String[] args) {
        ShortestPathInBinaryMatrix sol = new ShortestPathInBinaryMatrix();
        int[][] g1 = {{0,1},{1,0}};
        System.out.println(sol.shortestPathBinaryMatrix(g1)); // expected 2
        int[][] g2 = {{0,0,0},{1,1,0},{1,1,0}};
        System.out.println(sol.shortestPathBinaryMatrix(g2)); // expected 4
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2).
   TIPS/GOTCHAS: Check both endpoints are 0 first. 8-directional moves (include diagonals).
   Path length counts CELLS not edges, so start the distance at 1. */
