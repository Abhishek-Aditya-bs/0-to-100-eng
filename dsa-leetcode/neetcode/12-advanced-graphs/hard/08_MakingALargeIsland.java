/*
Problem 08: Making A Large Island  [Advanced Graphs | Hard]
LeetCode: 827 - https://leetcode.com/problems/making-a-large-island/

--- PROBLEM STATEMENT ---
You are given an n x n binary matrix grid. You are allowed to change at most one 0
to be 1. Return the size of the largest island in grid after applying this operation.
An island is a 4-directionally connected group of 1s.
Constraints: n == grid.length == grid[i].length; 1 <= n <= 500; grid[i][j] is 0 or 1.
Example:
  Input:  grid = [[1,0],[0,1]]
  Output: 3   (flip one 0 to join the two single-cell islands -> size 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every 0 cell, temporarily flip it to 1, then run a flood fill (BFS/DFS) to
measure the island it now belongs to, track the max, and revert. Recomputing the
whole connected component from scratch for each of up to n^2 zero cells costs
O(n^2) per flip, giving O(n^4) overall - too slow for n up to 500.

--- OPTIMAL (how I'd explain it in an interview) ---
Two passes. First, label every island with a unique id (>= 2 to avoid clashing with
0/1) via flood fill and record each id's size in a map. Second, for every 0 cell,
look at its up-to-4 neighbors, collect the DISTINCT island ids around it, and the
candidate size is 1 (the flipped cell) plus the sum of those distinct islands' sizes.
Using distinct ids avoids double counting when two neighbors belong to the same
island. Also handle the all-1s case (answer = n*n, no zero to flip). Complexity:
O(n^2) time, O(n^2) space.
*/

import java.util.*;

class MakingALargeIsland {

    private int n;
    private int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public int largestIsland(int[][] grid) {
        n = grid.length;
        Map<Integer, Integer> sizeById = new HashMap<>();
        int id = 2; // start ids at 2 so they never collide with 0 or 1

        // Pass 1: flood fill each island, assign id, store its size.
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (grid[i][j] == 1) {
                    int size = fill(grid, i, j, id);
                    sizeById.put(id, size);
                    id++;
                }
            }
        }

        int best = 0;
        for (int s : sizeById.values()) best = Math.max(best, s); // best with no flip (all 1s)

        // Pass 2: try flipping each 0 and sum distinct neighbor island sizes.
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (grid[i][j] == 0) {
                    Set<Integer> seen = new HashSet<>();
                    int total = 1; // the flipped cell itself
                    for (int[] d : dirs) {
                        int ni = i + d[0], nj = j + d[1];
                        if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;
                        int neighborId = grid[ni][nj];
                        if (neighborId > 1 && seen.add(neighborId)) {
                            total += sizeById.get(neighborId); // add each distinct island once
                        }
                    }
                    best = Math.max(best, total);
                }
            }
        }
        return best;
    }

    // DFS flood fill: paints the island with `id` and returns its cell count.
    private int fill(int[][] grid, int r, int c, int id) {
        if (r < 0 || c < 0 || r >= n || c >= n || grid[r][c] != 1) return 0;
        grid[r][c] = id;
        int count = 1;
        for (int[] d : dirs) count += fill(grid, r + d[0], c + d[1], id);
        return count;
    }

    public static void main(String[] args) {
        MakingALargeIsland sol = new MakingALargeIsland();
        System.out.println(sol.largestIsland(new int[][]{{1, 0}, {0, 1}})); // 3
        System.out.println(sol.largestIsland(new int[][]{{1, 1}, {1, 0}})); // 4
        System.out.println(sol.largestIsland(new int[][]{{1, 1}, {1, 1}})); // 4 (all ones)
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2). TIPS/GOTCHAS: Label islands with ids >= 2
   so they don't clash with 0/1. When evaluating a flip, sum only DISTINCT neighbor
   ids (a Set) to avoid counting the same island twice. Handle the all-1s grid. */
