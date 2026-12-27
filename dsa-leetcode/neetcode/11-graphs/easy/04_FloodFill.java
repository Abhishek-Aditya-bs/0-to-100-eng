/*
Problem 04: Flood Fill  [Graphs | Easy]
LeetCode: 733 - https://leetcode.com/problems/flood-fill/

--- PROBLEM STATEMENT ---
You are given an image represented by an m x n integer grid `image` where image[i][j] is the pixel
value, and three integers sr, sc, and color. Perform a flood fill starting from pixel (sr, sc): change
that pixel's color to `color`, then change the color of any pixels connected 4-directionally
(up/down/left/right) to the starting pixel that share the starting pixel's ORIGINAL color, and so on
recursively for those newly recolored pixels. Return the modified image.

Constraints:
- m == image.length, n == image[i].length, 1 <= m, n <= 50
- 0 <= image[i][j], color < 2^16, 0 <= sr < m, 0 <= sc < n

Example:
Input: image = [[1,1,1],[1,1,0],[1,0,1]], sr = 1, sc = 1, color = 2
Output: [[2,2,2],[2,2,0],[2,0,1]]
Explanation: Starting from (1,1) with original color 1, all 4-connected pixels of color 1 are recolored 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't a meaningfully different "brute force" here beyond the graph traversal itself — you could
imagine repeatedly scanning the whole grid and recoloring any pixel adjacent to an already-filled pixel
until no change occurs, which is correct but wasteful at O((m*n)^2) since each full sweep only spreads
the fill by one layer. A single targeted traversal from the start pixel achieves the same result far
more efficiently.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a connected-component fill, so I do a DFS (or BFS) from (sr, sc). I record the starting pixel's
original color; if it already equals the new color I return immediately to avoid infinite recursion. I
recolor the current pixel, then recurse into the four neighbors only if they are in-bounds and still
hold the original color. Because each pixel is recolored at most once and then no longer matches the
original color, every cell is visited a constant number of times: O(m*n) time and O(m*n) worst-case
recursion stack (a single-color grid).
*/

import java.util.Arrays;

class FloodFill {

    public int[][] floodFill(int[][] image, int sr, int sc, int color) {
        int startColor = image[sr][sc];
        // if the target color is already the start color, nothing to do (also prevents infinite recursion)
        if (startColor != color) {
            dfs(image, sr, sc, startColor, color);
        }
        return image;
    }

    private void dfs(int[][] image, int r, int c, int startColor, int newColor) {
        // bounds check, then only proceed if this pixel still matches the original color
        if (r < 0 || r >= image.length || c < 0 || c >= image[0].length) return;
        if (image[r][c] != startColor) return;

        image[r][c] = newColor; // recolor current pixel

        // spread to the 4-connected neighbors
        dfs(image, r + 1, c, startColor, newColor);
        dfs(image, r - 1, c, startColor, newColor);
        dfs(image, r, c + 1, startColor, newColor);
        dfs(image, r, c - 1, startColor, newColor);
    }

    public static void main(String[] args) {
        FloodFill sol = new FloodFill();

        int[][] image1 = {{1, 1, 1}, {1, 1, 0}, {1, 0, 1}};
        System.out.println("Example 1: " + Arrays.deepToString(sol.floodFill(image1, 1, 1, 2)));
        // [[2, 2, 2], [2, 2, 0], [2, 0, 1]]

        int[][] image2 = {{0, 0, 0}, {0, 0, 0}};
        System.out.println("Example 2: " + Arrays.deepToString(sol.floodFill(image2, 0, 0, 0)));
        // [[0, 0, 0], [0, 0, 0]]  (no change: new color already equals start color)
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m*n) for the recursion stack in the worst case.
   TIPS/GOTCHAS: The crucial guard is startColor == color -> return early, otherwise the DFS recurses
   forever since recolored pixels would still equal the "original" color. */
