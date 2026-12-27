/*
Problem 07: Walls And Gates  [Graphs | Medium]
LeetCode: 286 - https://leetcode.com/problems/walls-and-gates/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an m x n grid rooms initialized with these three possible values:
  -1   = a WALL or obstacle.
   0   = a GATE.
  INF  = an empty room (use Integer.MAX_VALUE = 2147483647 to represent INF).
Fill each empty room with the distance to its NEAREST gate (4-directional moves). If it is
impossible to reach a gate, leave the room as INF. Modify the grid in place.
Constraints: m == rooms.length, n == rooms[i].length, 1 <= m,n <= 250.

Example:
  Input:  [[INF,-1,0,INF],[INF,INF,INF,-1],[INF,-1,INF,-1],[0,-1,INF,INF]]
  Output: [[3,-1,0,1],[2,2,1,-1],[1,-1,2,-1],[0,-1,3,4]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each empty room, run a separate BFS to find the closest gate and record that distance.
With up to m*n empty rooms each doing an O(m*n) BFS, this is O((m*n)^2) time, which is far
too slow on a 250x250 grid. Space per BFS is O(m*n).

--- OPTIMAL (how I'd explain it in an interview) ---
Run a single MULTI-SOURCE BFS starting from ALL gates simultaneously. Seed a queue with every
gate (distance 0); BFS expands level by level into empty rooms, and the first time a room is
reached the distance is minimal (BFS guarantees shortest unweighted path). We only ever
overwrite cells still at INF, which also serves as the visited marker. Each cell enters the
queue once, giving O(m*n) time and O(m*n) space.
*/

import java.util.*;

class WallsAndGates {
    private static final int INF = Integer.MAX_VALUE;
    private static final int[][] DIRS = {{1,0},{-1,0},{0,1},{0,-1}};

    public void wallsAndGates(int[][] rooms) {
        if (rooms == null || rooms.length == 0) return;
        int m = rooms.length, n = rooms[0].length;
        Deque<int[]> queue = new ArrayDeque<>();

        // Seed BFS with every gate as a simultaneous source
        for (int r = 0; r < m; r++)
            for (int c = 0; c < n; c++)
                if (rooms[r][c] == 0) queue.offer(new int[]{r, c});

        // Multi-source BFS expands outward; first visit sets the minimal distance
        while (!queue.isEmpty()) {
            int[] cell = queue.poll();
            int r = cell[0], c = cell[1];
            for (int[] d : DIRS) {
                int nr = r + d[0], nc = c + d[1];
                // only enqueue empty rooms still at INF (unvisited & not wall/gate)
                if (nr >= 0 && nc >= 0 && nr < m && nc < n && rooms[nr][nc] == INF) {
                    rooms[nr][nc] = rooms[r][c] + 1; // distance = parent's distance + 1
                    queue.offer(new int[]{nr, nc});
                }
            }
        }
    }

    public static void main(String[] args) {
        WallsAndGates sol = new WallsAndGates();
        int[][] rooms = {
            {INF, -1,  0,  INF},
            {INF, INF, INF, -1},
            {INF, -1,  INF, -1},
            {0,   -1,  INF, INF}
        };
        sol.wallsAndGates(rooms);
        for (int[] row : rooms) System.out.println(Arrays.toString(row));
        // expected: [3,-1,0,1] / [2,2,1,-1] / [1,-1,2,-1] / [0,-1,3,4]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the BFS queue.
   TIPS/GOTCHAS: Multi-source BFS (all gates at once) is the trick; single-source-per-room is
   quadratic. Unreached rooms stay INF. Checking rooms[nr][nc]==INF doubles as the visited test. */
