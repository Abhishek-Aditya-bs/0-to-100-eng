/*
Problem 52: The Maze II  [Graphs | Medium]
LeetCode: 505 - https://leetcode.com/problems/the-maze-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Same rolling-ball maze as "The Maze": empty spaces (0), walls (1), and the ball rolls in
a chosen direction until it hits a wall before it can turn. Given the maze, start
[row,col] and destination [row,col], return the SHORTEST distance (number of empty cells
travelled, counting start->landing including the last stop cell but not the start) for the
ball to STOP at the destination. If the ball cannot stop at the destination, return -1.

Constraints:
  1 <= m, n <= 100; maze[i][j] is 0 or 1.
  start.length == destination.length == 2; both are distinct empty cells.

Example:
  Input: maze = [[0,0,1,0,0],[0,0,0,0,0],[0,0,0,1,0],[1,1,0,1,1],[0,0,0,0,0]],
         start = [0,4], destination = [4,4]
  Output: 12   (shortest distance in cells travelled to stop at the destination)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach explores all stop-to-stop paths with DFS and tracks the minimum total
distance found that ends on the destination, without using best-known distances to prune.
Because a single stop can be reached via many longer routes, this re-expands the same
positions repeatedly and is exponential in the worst case. Plain BFS doesn't directly work
either: edges between stops have different lengths (corridor lengths), so the first time
BFS reaches a stop isn't guaranteed to be the cheapest.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a weighted shortest-path problem: nodes are stop positions and edge weights are the
number of cells rolled. Run Dijkstra with a min-heap keyed on accumulated distance. Pop the
closest stop, roll in each direction to find neighbor stops with their roll lengths, and
relax distances, pushing improved ones. The first time the destination is popped (or simply
the recorded dist[dest]) gives the answer. Track a dist[][] array initialized to infinity to
prune worse paths. O(m*n log(m*n)) time.
*/

import java.util.PriorityQueue;
import java.util.Arrays;

class TheMazeII {
    private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    public int shortestDistance(int[][] maze, int[] start, int[] destination) {
        int m = maze.length, n = maze[0].length;
        int[][] dist = new int[m][n]; // best known cells-travelled to STOP at each cell
        for (int[] row : dist) Arrays.fill(row, Integer.MAX_VALUE);
        dist[start[0]][start[1]] = 0;

        // Min-heap of {row, col, distance}, ordered by distance (Dijkstra)
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[2] - b[2]);
        pq.offer(new int[]{start[0], start[1], 0});

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int cr = cur[0], cc = cur[1], cd = cur[2];
            // Stale entry: a shorter distance to this stop was already finalized
            if (cd > dist[cr][cc]) continue;

            for (int[] d : DIRS) {
                int r = cr, c = cc, steps = 0;
                // Roll until the next cell is a wall or out of bounds; count cells travelled
                while (r + d[0] >= 0 && r + d[0] < m && c + d[1] >= 0 && c + d[1] < n
                        && maze[r + d[0]][c + d[1]] == 0) {
                    r += d[0];
                    c += d[1];
                    steps++;
                }
                int nd = cd + steps; // distance to the resting cell (r,c)
                // Relax: if we found a cheaper way to stop at (r,c), record and push
                if (nd < dist[r][c]) {
                    dist[r][c] = nd;
                    pq.offer(new int[]{r, c, nd});
                }
            }
        }

        return dist[destination[0]][destination[1]] == Integer.MAX_VALUE
                ? -1 : dist[destination[0]][destination[1]];
    }

    public static void main(String[] args) {
        TheMazeII sol = new TheMazeII();
        int[][] maze = {
            {0, 0, 1, 0, 0},
            {0, 0, 0, 0, 0},
            {0, 0, 0, 1, 0},
            {1, 1, 0, 1, 1},
            {0, 0, 0, 0, 0}
        };
        System.out.println(sol.shortestDistance(maze, new int[]{0, 4}, new int[]{4, 4})); // 12
        System.out.println(sol.shortestDistance(maze, new int[]{0, 4}, new int[]{3, 2})); // -1
    }
}

/* COMPLEXITY: Time O(m*n*log(m*n)) (Dijkstra over up to m*n stop nodes, rolling amortized),
   Space O(m*n) for dist + heap.
   TIPS/GOTCHAS: Edge weights differ (corridor lengths) so BFS won't give shortest - use Dijkstra.
   Skip stale heap entries (cd > dist) to keep it efficient. Distance counts cells moved, not turns. */
