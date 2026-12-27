/*
Problem 51: The Maze  [Graphs | Medium]
LeetCode: 490 - https://leetcode.com/problems/the-maze/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A ball sits in a maze of empty spaces (0) and walls (1). The ball can roll up, down,
left, or right, but it will NOT stop rolling until it hits a wall. Once stopped, it may
pick a new direction. Given the maze, the ball's start [row,col] and a destination
[row,col], return true if the ball can STOP exactly at the destination (it may pass
over the destination while rolling, but must come to rest there). Borders are walls.

Constraints:
  1 <= m, n <= 100; maze[i][j] is 0 or 1.
  start.length == destination.length == 2.
  Both start and destination are empty cells and are different.

Example:
  Input: maze = [[0,0,1,0,0],[0,0,0,0,0],[0,0,0,1,0],[1,1,0,1,1],[0,0,0,0,0]],
         start = [0,4], destination = [4,4]
  Output: true   (e.g., roll left, down, left, down, right, down, right)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to model every individual cell as a graph node and explore each step
one cell at a time. But that misrepresents the physics: the ball only "decides" at stop
points. Without tracking visited stop positions you would re-roll the same corridors
endlessly, giving exponential blowup. Even cell-by-cell BFS without dedup risks cycles.
So the brute force is essentially an uncontrolled DFS over moves, exponential in time.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: the graph nodes are the STOP positions, not individual cells. From a
stop position, for each of the 4 directions roll until a wall blocks the way; that
landing cell is a neighbor. Run BFS/DFS over these stop nodes, marking each stop visited
so we never reprocess it. If we ever stop on the destination, return true. This is a
plain reachability search on at most m*n stop nodes, so O(m*n) work overall.
*/

import java.util.ArrayDeque;
import java.util.Queue;

class TheMaze {
    // 4 movement directions: up, down, left, right
    private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    public boolean hasPath(int[][] maze, int[] start, int[] destination) {
        int m = maze.length, n = maze[0].length;
        boolean[][] visited = new boolean[m][n]; // marks STOP positions we've already expanded
        Queue<int[]> queue = new ArrayDeque<>();
        queue.offer(start);
        visited[start[0]][start[1]] = true;

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            // If this stop position is the destination, the ball can rest here -> success
            if (cur[0] == destination[0] && cur[1] == destination[1]) return true;

            for (int[] d : DIRS) {
                int r = cur[0], c = cur[1];
                // Roll in direction d until the next cell would be a wall or out of bounds
                while (r + d[0] >= 0 && r + d[0] < m && c + d[1] >= 0 && c + d[1] < n
                        && maze[r + d[0]][c + d[1]] == 0) {
                    r += d[0];
                    c += d[1];
                }
                // (r,c) is the resting cell after rolling; enqueue it if it's a new stop
                if (!visited[r][c]) {
                    visited[r][c] = true;
                    queue.offer(new int[]{r, c});
                }
            }
        }
        return false; // never stopped on the destination
    }

    public static void main(String[] args) {
        TheMaze sol = new TheMaze();
        int[][] maze = {
            {0, 0, 1, 0, 0},
            {0, 0, 0, 0, 0},
            {0, 0, 0, 1, 0},
            {1, 1, 0, 1, 1},
            {0, 0, 0, 0, 0}
        };
        System.out.println(sol.hasPath(maze, new int[]{0, 4}, new int[]{4, 4})); // true
        System.out.println(sol.hasPath(maze, new int[]{0, 4}, new int[]{3, 2})); // false (can't STOP there)
    }
}

/* COMPLEXITY: Time O(m*n) (each stop cell expanded once, rolling is amortized over corridor length),
   Space O(m*n) for visited + queue.
   TIPS/GOTCHAS: Mark stop positions as visited, NOT every cell rolled over. The ball must STOP on the
   destination - passing through it doesn't count, so check destination only at dequeue time. */
