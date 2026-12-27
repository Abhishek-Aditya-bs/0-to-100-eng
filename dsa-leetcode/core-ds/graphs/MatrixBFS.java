/*
 * PROBLEM:
 *   Find the shortest path length on a 2D grid from a start cell to a target cell,
 *   moving 4-directionally and treating cells with value 1 as walls (blocked).
 *
 * APPROACH:
 *   - BFS explores the grid level by level, so the first time we reach the
 *     target, we have used the fewest steps.
 *   - Use a queue of cells plus a visited matrix to avoid revisiting.
 *   - Expand each dequeued cell to its 4 in-bounds, non-wall, unvisited neighbors.
 *   - Track distance per cell (or process level-by-level) and return on target hit.
 *   - Return -1 if the target is unreachable.
 *
 * COMPLEXITY:
 *   Time:  O(rows * cols) — each cell enqueued/dequeued at most once.
 *   Space: O(rows * cols) — queue and visited matrix.
 */
import java.util.ArrayDeque;
import java.util.Queue;

public class MatrixBFS {

    static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    static int shortestPath(int[][] grid, int sr, int sc, int tr, int tc) {
        int rows = grid.length, cols = grid[0].length;
        if (grid[sr][sc] == 1 || grid[tr][tc] == 1) return -1;

        boolean[][] visited = new boolean[rows][cols];
        Queue<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{sr, sc, 0}); // row, col, distance
        visited[sr][sc] = true;

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            int r = cur[0], c = cur[1], dist = cur[2];
            if (r == tr && c == tc) return dist;

            for (int[] d : DIRS) {
                int nr = r + d[0], nc = c + d[1];
                if (nr >= 0 && nc >= 0 && nr < rows && nc < cols
                        && !visited[nr][nc] && grid[nr][nc] == 0) {
                    visited[nr][nc] = true;
                    queue.add(new int[]{nr, nc, dist + 1});
                }
            }
        }
        return -1; // target unreachable
    }

    public static void main(String[] args) {
        int[][] grid = {
            {0, 0, 0, 1, 0},
            {1, 1, 0, 1, 0},
            {0, 0, 0, 0, 0},
            {0, 1, 1, 1, 0},
            {0, 0, 0, 1, 0}
        };
        int steps = shortestPath(grid, 0, 0, 4, 4);
        System.out.println("Shortest path length (0,0)->(4,4): " + steps); // expect 8
    }
}
