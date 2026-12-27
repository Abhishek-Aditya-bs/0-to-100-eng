/*
Problem 01: Path with Minimum Effort  [Advanced Graphs | Medium]
LeetCode: 1631 - https://leetcode.com/problems/path-with-minimum-effort/

--- PROBLEM STATEMENT ---
You are given a 2D array heights of size rows x columns, where heights[r][c]
is the height of cell (r, c). You start at the top-left cell (0,0) and want to
reach the bottom-right cell (rows-1, columns-1). You can move up/down/left/right.
The EFFORT of a route is the MAXIMUM absolute height difference between two
consecutive cells along the route. Return the minimum effort required to travel
from top-left to bottom-right.
Constraints: 1 <= rows, columns <= 100; 1 <= heights[r][c] <= 10^6.
Example:
  Input: heights = [[1,2,2],[3,8,2],[5,3,5]]
  Output: 2  (route 1->2->2->2->5 keeps max step diff = 2, better than going 1->3->5->3->5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Binary search the answer: try a candidate effort limit K and run a plain BFS/DFS
only crossing edges whose height-diff <= K; if you can reach the end, K works.
Binary search K over [0, 10^6]. That is O(rows*cols * log(maxHeight)) which is
fine, but a simpler "brute" intuition is to enumerate all paths via DFS, which is
exponential and infeasible. So even the naive correct approach already needs the
binary-search + reachability trick.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a minimax-path / "minimize the bottleneck edge" problem, perfect for a
Dijkstra variant. Define a cell's cost as the minimum possible maximum-edge-diff
to reach it. Use a min-heap ordered by that bottleneck cost. When we pop a cell we
have its final answer. Relaxation uses max(currentEffort, |hDiff|) instead of a
sum. The first time we pop the destination we return its effort.
Complexity O(rows*cols * log(rows*cols)).
*/

import java.util.PriorityQueue;

class PathWithMinimumEffort {

    public int minimumEffortPath(int[][] heights) {
        int rows = heights.length, cols = heights[0].length;
        // effort[r][c] = best-known minimum bottleneck effort to reach (r,c)
        int[][] effort = new int[rows][cols];
        for (int[] row : effort) java.util.Arrays.fill(row, Integer.MAX_VALUE);
        effort[0][0] = 0;

        // Min-heap entries: {effortToReach, row, col}, ordered by effort.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[0] - b[0]);
        pq.offer(new int[]{0, 0, 0});

        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int e = cur[0], r = cur[1], c = cur[2];
            // Reached destination with the minimal bottleneck effort -> done.
            if (r == rows - 1 && c == cols - 1) return e;
            // Stale entry guard: skip if a better effort was already finalized.
            if (e > effort[r][c]) continue;

            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nr >= rows || nc < 0 || nc >= cols) continue;
                // New bottleneck = max of path-so-far and this edge's diff.
                int newEffort = Math.max(e, Math.abs(heights[nr][nc] - heights[r][c]));
                if (newEffort < effort[nr][nc]) {
                    effort[nr][nc] = newEffort;
                    pq.offer(new int[]{newEffort, nr, nc});
                }
            }
        }
        return 0; // single cell grid
    }

    public static void main(String[] args) {
        PathWithMinimumEffort sol = new PathWithMinimumEffort();
        System.out.println(sol.minimumEffortPath(new int[][]{{1, 2, 2}, {3, 8, 2}, {5, 3, 5}})); // 2
        System.out.println(sol.minimumEffortPath(new int[][]{{1, 2, 3}, {3, 8, 4}, {5, 3, 5}})); // 1
    }
}

/* COMPLEXITY: Time O(R*C*log(R*C)), Space O(R*C).
   TIPS/GOTCHAS: It's minimax-Dijkstra: relax with max(...) not sum. Always guard
   against stale heap entries. Binary-search + BFS is an equally valid alternative. */
