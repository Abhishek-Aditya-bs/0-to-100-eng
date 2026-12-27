/*
 * PROBLEM:
 *   Count the number of islands (connected components of 1s) in a 2D grid,
 *   where land cells are 1 and water cells are 0 (4-directional connectivity).
 *
 * APPROACH:
 *   - Scan every cell of the grid.
 *   - On hitting an unvisited land cell (1), increment the island count.
 *   - Flood-fill that whole island via recursive DFS, sinking visited land to 0.
 *   - DFS explores the 4 neighbors (up/down/left/right) of each land cell.
 *   - Bounds + value checks act as the base case for recursion.
 *
 * COMPLEXITY:
 *   Time:  O(rows * cols) — each cell visited a constant number of times.
 *   Space: O(rows * cols) — recursion stack in the worst case (all land).
 */
public class MatrixDFS {

    static void dfs(int[][] grid, int r, int c) {
        // Base case: out of bounds or water/visited cell.
        if (r < 0 || c < 0 || r >= grid.length || c >= grid[0].length || grid[r][c] != 1) {
            return;
        }
        grid[r][c] = 0; // sink this land cell to mark it visited
        dfs(grid, r + 1, c);
        dfs(grid, r - 1, c);
        dfs(grid, r, c + 1);
        dfs(grid, r, c - 1);
    }

    static int countIslands(int[][] grid) {
        if (grid == null || grid.length == 0) return 0;
        int count = 0;
        for (int r = 0; r < grid.length; r++) {
            for (int c = 0; c < grid[0].length; c++) {
                if (grid[r][c] == 1) {
                    count++;
                    dfs(grid, r, c);
                }
            }
        }
        return count;
    }

    public static void main(String[] args) {
        int[][] grid = {
            {1, 1, 0, 0, 0},
            {1, 1, 0, 0, 1},
            {0, 0, 0, 1, 1},
            {0, 0, 0, 0, 0},
            {1, 0, 1, 0, 1}
        };
        System.out.println("Number of islands: " + countIslands(grid)); // expect 5
    }
}
