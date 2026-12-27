/*
Problem 02: The Maze III  [Graphs | Hard]
LeetCode: 499 - https://leetcode.com/problems/the-maze-iii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There is a ball in a maze with empty spaces (0) and walls (1). The ball can roll
up/down/left/right, but it won't stop rolling until it hits a wall. There is a
hole; when the ball stops at or rolls over the hole, it drops in. Given the maze,
the ball's start position, and the hole position, find the shortest distance
(number of empty cells traversed, not counting the start) for the ball to drop
into the hole. If several shortest paths exist, return the lexicographically
smallest instruction string of moves ('u','d','l','r'). If impossible, return
"impossible".

Constraints: m x n maze, m,n up to ~30. ball and hole are distinct empty cells.
The ball can pass over the hole while rolling; it falls in when passing it.

Example:
  Input:  maze = [[0,0,0,0,0],[1,1,0,0,1],[0,0,0,0,0],[0,1,0,0,1],[0,1,0,0,0]],
          ball = [4,3], hole = [0,1]
  Output: "lul"  (distance 6, lexicographically smallest among shortest paths)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every possible rolling path with DFS, tracking distance and the move
string, and keep the best one that lands in the hole. Without pruning this blows
up exponentially because the ball can revisit stop-points along different routes,
so it's intractable. Even with a visited set on stop cells it ignores the need to
jointly minimize (distance, lexicographic string), so naive DFS gives wrong/slow
results. Space is large due to the recursion and path strings.

--- OPTIMAL (how I'd explain it in an interview) ---
Run Dijkstra over "stop states": from a cell, roll in each of the 4 directions
until hitting a wall (or stop early if the hole is passed). Each roll produces a
new stop cell with an added distance and an appended move char. The priority
queue orders by (distance, path-string) so the first time we pop the hole we have
the shortest, lexicographically smallest path. Process directions in lex order
(d,l,r,u) so ties resolve correctly. Skip states already finalized with a better
(dist,path).
*/

import java.util.PriorityQueue;

class TheMazeIII {
    public String findShortestWay(int[][] maze, int[] ball, int[] hole) {
        int m = maze.length, n = maze[0].length;
        // Directions in lexicographic order of their move character.
        int[][] dirs = {{1, 0}, {0, -1}, {0, 1}, {-1, 0}}; // d, l, r, u
        char[] moveChar = {'d', 'l', 'r', 'u'};

        // Best (distance, path) reaching each stop cell.
        long[][] bestDist = new long[m][n];
        String[][] bestPath = new String[m][n];
        for (long[] row : bestDist) java.util.Arrays.fill(row, Long.MAX_VALUE);

        // State: distance, path string, row, col.
        PriorityQueue<State> pq = new PriorityQueue<>((a, b) -> {
            if (a.dist != b.dist) return Long.compare(a.dist, b.dist);
            return a.path.compareTo(b.path); // lexicographic tie-break
        });
        pq.offer(new State(0, "", ball[0], ball[1]));

        while (!pq.isEmpty()) {
            State cur = pq.poll();
            // Skip stale entries (a better path to this stop was already finalized).
            if (cur.dist > bestDist[cur.r][cur.c] ||
                (cur.dist == bestDist[cur.r][cur.c] &&
                 bestPath[cur.r][cur.c] != null &&
                 bestPath[cur.r][cur.c].compareTo(cur.path) <= 0
                 && !(cur.r == ball[0] && cur.c == ball[1] && cur.dist == 0))) {
                continue;
            }
            bestDist[cur.r][cur.c] = cur.dist;
            bestPath[cur.r][cur.c] = cur.path;

            if (cur.r == hole[0] && cur.c == hole[1]) return cur.path; // reached hole

            for (int dir = 0; dir < 4; dir++) {
                int r = cur.r, c = cur.c;
                long steps = cur.dist;
                boolean dropped = false;
                // Roll until hitting a wall or the boundary.
                while (true) {
                    int nr = r + dirs[dir][0], nc = c + dirs[dir][1];
                    if (nr < 0 || nr >= m || nc < 0 || nc >= n || maze[nr][nc] == 1) break;
                    r = nr; c = nc; steps++;
                    if (r == hole[0] && c == hole[1]) { dropped = true; break; }
                }
                String np = cur.path + moveChar[dir];
                // Push the new stop (or hole) state if it improves the best known.
                if (steps < bestDist[r][c] ||
                    (steps == bestDist[r][c] &&
                     (bestPath[r][c] == null || np.compareTo(bestPath[r][c]) < 0))) {
                    pq.offer(new State(steps, np, r, c));
                }
                if (dropped) continue; // already counted reaching the hole
            }
        }
        return "impossible";
    }

    private static class State {
        long dist; String path; int r, c;
        State(long dist, String path, int r, int c) {
            this.dist = dist; this.path = path; this.r = r; this.c = c;
        }
    }

    public static void main(String[] args) {
        TheMazeIII sol = new TheMazeIII();
        int[][] maze = {
            {0, 0, 0, 0, 0},
            {1, 1, 0, 0, 1},
            {0, 0, 0, 0, 0},
            {0, 1, 0, 0, 1},
            {0, 1, 0, 0, 0}
        };
        System.out.println(sol.findShortestWay(maze, new int[]{4, 3}, new int[]{0, 1})); // "lul"
        System.out.println(sol.findShortestWay(maze, new int[]{4, 3}, new int[]{3, 0})); // "impossible"
    }
}

/* COMPLEXITY: Time O(m*n * (m+n) * log) for the Dijkstra over stop states with
   string comparisons, Space O(m*n). TIPS/GOTCHAS: Roll past the hole only until
   you reach it (drop in mid-roll); order directions d<l<r<u and break ties on the
   path string so the lexicographically smallest shortest path wins. */
