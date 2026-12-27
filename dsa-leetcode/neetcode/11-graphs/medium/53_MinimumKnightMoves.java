/*
Problem 53: Minimum Knight Moves  [Graphs | Medium]
LeetCode: 1197 - https://leetcode.com/problems/minimum-knight-moves/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
On an INFINITE chessboard (coordinates from -inf to +inf) a knight starts at [0,0]. A
knight makes one of 8 L-shaped moves: two squares in a cardinal direction then one square
orthogonally (i.e. (+/-1,+/-2) and (+/-2,+/-1)). Return the minimum number of moves to
reach the target square [x,y]. The answer is guaranteed to exist.

Constraints:
  -300 <= x, y <= 300
  0 <= |x| + |y| <= 300

Example:
  Input: x = 5, y = 5
  Output: 4   ([0,0] -> [2,1] -> [4,2] -> [3,4] -> [5,5])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive BFS from [0,0] explores all 8 knight moves level by level until it reaches
[x,y]. On a truly infinite board with no bounds, the frontier explodes outward and the
visited set grows quadratically with distance, so for far targets it's slow and memory
heavy. Without symmetry it also wastes time exploring all four quadrants identically.
Roughly O(D^2) states where D is the distance, with a large constant.

--- OPTIMAL (how I'd explain it in an interview) ---
BFS still gives the shortest path on this unweighted graph, but we shrink the search using
two ideas. First, exploit symmetry: the knight's distance to (x,y) equals the distance to
(|x|,|y|), so fold the target into the first quadrant. Second, bound the search: an optimal
path never needs to stray far past the target, so cap coordinates with a small margin (e.g.
allow going to -2 to handle near-origin maneuvering). BFS with a visited set over this
bounded region finds the answer in O(max(|x|,|y|)^2) time, which is small for |x|+|y|<=300.
*/

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.HashSet;
import java.util.Set;

class MinimumKnightMoves {
    private static final int[][] MOVES = {
        {1, 2}, {2, 1}, {-1, 2}, {-2, 1},
        {1, -2}, {2, -1}, {-1, -2}, {-2, -1}
    };

    public int minKnightMoves(int x, int y) {
        // Symmetry: distance to (x,y) == distance to (|x|,|y|); work in the first quadrant
        x = Math.abs(x);
        y = Math.abs(y);

        Queue<int[]> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.offer(new int[]{0, 0});
        visited.add("0,0");
        int steps = 0;

        while (!queue.isEmpty()) {
            int size = queue.size();
            // Process the whole current BFS level; first time we hit (x,y) is the minimum
            for (int i = 0; i < size; i++) {
                int[] cur = queue.poll();
                if (cur[0] == x && cur[1] == y) return steps;

                for (int[] mv : MOVES) {
                    int nx = cur[0] + mv[0];
                    int ny = cur[1] + mv[1];
                    String key = nx + "," + ny;
                    // Bound the search: allow a small negative margin (-2) for maneuvering near origin,
                    // and don't wander far beyond the target.
                    if (nx >= -2 && ny >= -2 && nx <= x + 2 && ny <= y + 2 && !visited.contains(key)) {
                        visited.add(key);
                        queue.offer(new int[]{nx, ny});
                    }
                }
            }
            steps++;
        }
        return -1; // unreachable (won't happen per constraints)
    }

    public static void main(String[] args) {
        MinimumKnightMoves sol = new MinimumKnightMoves();
        System.out.println(sol.minKnightMoves(2, 1)); // 1
        System.out.println(sol.minKnightMoves(5, 5)); // 4
    }
}

/* COMPLEXITY: Time O(max(|x|,|y|)^2) bounded BFS, Space O(max(|x|,|y|)^2) for the visited set.
   TIPS/GOTCHAS: Use abs() symmetry to fold into one quadrant. Keep a SMALL negative margin (-2)
   in the bound - cutting off all negatives breaks optimal paths for targets near the origin. */
