/*
Problem 04: Maximum Number of Points From Grid Queries  [Graphs | Hard]
LeetCode: 2503 - https://leetcode.com/problems/maximum-number-of-points-from-grid-queries/

--- PROBLEM STATEMENT ---
You are given an m x n integer matrix grid and an array queries of size k. For
each queries[i], you start at the top-left cell (0,0) and repeat: if queries[i]
is STRICTLY greater than the current cell's value, you score 1 point the first
time you visit that cell, and may then move to any 4-directionally adjacent cell;
otherwise you stop. Cells may be revisited but only count once. answer[i] is the
maximum points obtainable for query i. Return answer.

Constraints: 2 <= m, n <= 1000; 4 <= m*n <= 10^5; 1 <= k <= 10^4;
1 <= grid[i][j], queries[i] <= 10^6.

Example:
  Input:  grid = [[1,2,3],[2,5,7],[3,5,1]], queries = [5,6,2]
  Output: [5,8,1]
  For query 5 you can reach 5 cells with value < 5; for 6 you reach 8 cells; for
  2 only the top-left (value 1) qualifies.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each query independently, BFS/DFS from (0,0) into any neighbor whose value is
strictly less than the query, counting unique reachable cells. That is O(m*n) per
query, so O(k * m * n) overall, which is too slow for k up to 10^4 and m*n up to
10^5. Space is O(m*n) per traversal for the visited grid.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the queries ascending and answer them offline with a single expanding BFS
driven by a min-heap keyed on cell value. The heap always exposes the smallest
unvisited frontier cell. For each query in increasing order, pop and absorb every
frontier cell whose value is strictly less than the query, incrementing a running
count and pushing its unvisited neighbors. Because queries are non-decreasing, the
region only grows, so the count carries forward. Map results back to original
query indices. This is O((m*n) log(m*n) + k log k).
*/

import java.util.PriorityQueue;
import java.util.Arrays;

class MaximumNumberOfPointsFromGridQueries {
    public int[] maxPoints(int[][] grid, int[] queries) {
        int m = grid.length, n = grid[0].length, k = queries.length;

        // Sort queries by value, remembering original positions.
        Integer[] order = new Integer[k];
        for (int i = 0; i < k; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(queries[a], queries[b]));

        int[] answer = new int[k];
        boolean[][] visited = new boolean[m][n];
        // Min-heap of {value, row, col}; smallest cell value at the top.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> Integer.compare(a[0], b[0]));
        pq.offer(new int[]{grid[0][0], 0, 0});
        visited[0][0] = true;

        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        int points = 0; // running count, monotonic as queries increase

        for (int idx : order) {
            int q = queries[idx];
            // Absorb every frontier cell strictly below the current query value.
            while (!pq.isEmpty() && pq.peek()[0] < q) {
                int[] cell = pq.poll();
                points++; // this cell is now reachable and scored once
                for (int[] d : dirs) {
                    int nr = cell[1] + d[0], nc = cell[2] + d[1];
                    if (nr < 0 || nr >= m || nc < 0 || nc >= n || visited[nr][nc]) continue;
                    visited[nr][nc] = true;
                    pq.offer(new int[]{grid[nr][nc], nr, nc});
                }
            }
            answer[idx] = points; // carry the accumulated region size
        }
        return answer;
    }

    public static void main(String[] args) {
        MaximumNumberOfPointsFromGridQueries sol = new MaximumNumberOfPointsFromGridQueries();
        int[][] grid = {{1, 2, 3}, {2, 5, 7}, {3, 5, 1}};
        System.out.println(Arrays.toString(sol.maxPoints(grid, new int[]{5, 6, 2}))); // [5, 8, 1]

        int[][] grid2 = {{5, 2, 1}, {1, 1, 2}};
        System.out.println(Arrays.toString(sol.maxPoints(grid2, new int[]{3}))); // [0]
    }
}

/* COMPLEXITY: Time O(m*n*log(m*n) + k*log k), Space O(m*n).
   TIPS/GOTCHAS: Process queries in ascending order so the BFS region only grows
   and the count carries over; the comparison is STRICTLY less than the query, and
   if grid[0][0] >= query the answer is 0. */
