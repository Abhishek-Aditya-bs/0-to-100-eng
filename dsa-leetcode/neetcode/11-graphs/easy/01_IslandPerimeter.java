/*
Problem 01: Island Perimeter  [Graphs | Easy]
LeetCode: 463 - https://leetcode.com/problems/island-perimeter/

--- PROBLEM STATEMENT ---
You are given row x col grid representing a map where grid[i][j] = 1 represents land and
grid[i][j] = 0 represents water. Grid cells are connected horizontally/vertically (not diagonally).
The grid is completely surrounded by water, and there is exactly one island (one or more connected
land cells). The island has no "lakes" (water inside that isn't connected to the surrounding water).
One cell is a square with side length 1. Determine the perimeter of the island.

Constraints:
- row == grid.length, col == grid[i].length, 1 <= row, col <= 100
- grid[i][j] is 0 or 1. There is exactly one island.

Example:
Input: grid = [[0,1,0,0],[1,1,1,0],[0,1,0,0],[1,1,0,0]]
Output: 16

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to do a DFS/BFS flood fill from the first land cell, walking the connected
component and counting an edge of perimeter every time a land cell touches water or the grid border.
This works and is O(R*C) time, but it requires a visited array and recursion/stack overhead just to
traverse one island. It is more machinery than the problem needs since every land cell already knows
its own neighbors.

--- OPTIMAL (how I'd explain it in an interview) ---
Each land cell contributes 4 to the perimeter, then we subtract 2 for every shared edge between two
adjacent land cells (each shared edge removes one side from each of the two cells). So I just scan the
grid once: for each land cell add 4, and for each of its right and down neighbors that is also land,
subtract 2. Counting only right and down avoids double counting the same shared edge. This is a single
pass, O(R*C) time and O(1) extra space, with no traversal or visited set required.
*/

class IslandPerimeter {

    public int islandPerimeter(int[][] grid) {
        int rows = grid.length;
        int cols = grid[0].length;
        int perimeter = 0;

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (grid[r][c] == 1) {
                    // every land cell starts by contributing all 4 of its sides
                    perimeter += 4;
                    // shared edge with the land cell directly above -> remove 2 sides
                    if (r > 0 && grid[r - 1][c] == 1) {
                        perimeter -= 2;
                    }
                    // shared edge with the land cell directly to the left -> remove 2 sides
                    if (c > 0 && grid[r][c - 1] == 1) {
                        perimeter -= 2;
                    }
                }
            }
        }
        return perimeter;
    }

    public static void main(String[] args) {
        IslandPerimeter sol = new IslandPerimeter();

        int[][] grid1 = {{0, 1, 0, 0}, {1, 1, 1, 0}, {0, 1, 0, 0}, {1, 1, 0, 0}};
        System.out.println("Example 1: " + sol.islandPerimeter(grid1)); // 16

        int[][] grid2 = {{1}};
        System.out.println("Example 2: " + sol.islandPerimeter(grid2)); // 4
    }
}

/* COMPLEXITY: Time O(R*C), Space O(1).
   TIPS/GOTCHAS: Only check up/left (or right/down) neighbors so each shared edge is subtracted once;
   subtract 2 per shared edge because both touching cells lose a side. */
