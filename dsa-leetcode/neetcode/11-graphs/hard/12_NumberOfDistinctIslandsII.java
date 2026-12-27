/*
Problem 12: Number of Distinct Islands II  [Graphs | Hard]
LeetCode: 711 - https://leetcode.com/problems/number-of-distinct-islands-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an m x n binary matrix grid, an island is a group of 1's connected 4-directionally
(up/down/left/right). All four edges of the grid are surrounded by water. Two islands are
considered the SAME if they have the same shape, OR the same shape after a rotation (90,
180, or 270 degrees) or a reflection (left/right or up/down). Return the number of distinct
islands under this equivalence.

Constraints:
- m == grid.length, n == grid[i].length
- Each dimension <= 50
- grid[i][j] is 0 or 1

Example:
  Input:  grid = [[1,1,0,0,0],
                  [1,0,0,0,0],
                  [0,0,0,0,1],
                  [0,0,0,1,1]]
  Output: 1
  (The two L-shaped islands match after a 180-degree rotation, so they count as one shape.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Find every island via DFS/BFS and record its set of cell coordinates. For each pair of
islands, try all 8 transforms (4 rotations x 2 reflections) of one and test whether, after
translation, it overlaps the other exactly. Comparing all O(k^2) pairs of islands with up to
8 transform-and-match checks each is slow and clumsy to implement correctly. It works but
the pairwise comparison is wasteful and error-prone.

--- OPTIMAL (how I'd explain it in an interview) ---
Compute a CANONICAL fingerprint per island so equal shapes hash to the same key. Collect the
island's cells, then generate all 8 symmetric variants of the point set: (x,y), (x,-y),
(-x,y), (-x,-y), (y,x), (y,-x), (-y,x), (-y,-x). For each variant, sort the points, translate
so the minimum corner sits at (0,0), and serialize. Among the 8 serialized strings pick the
lexicographically smallest as the canonical form. Insert each island's canonical string into
a HashSet; its size is the answer. This normalizes rotation and reflection uniformly.
Time O(m*n * log(m*n)) per island for sorting; Space O(m*n).
*/

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class NumberOfDistinctIslandsII {

    private int m, n;
    private int[][] grid;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public int numDistinctIslands2(int[][] grid) {
        this.grid = grid;
        this.m = grid.length;
        this.n = grid[0].length;
        Set<String> shapes = new HashSet<>();

        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (grid[i][j] == 1) {
                    List<int[]> cells = new ArrayList<>();
                    dfs(i, j, cells);                 // collect this island's cells
                    shapes.add(canonical(cells));     // add normalized fingerprint
                }
            }
        }
        return shapes.size();
    }

    // flood-fill one island, sinking visited land to 0, collecting coordinates
    private void dfs(int r, int c, List<int[]> cells) {
        if (r < 0 || r >= m || c < 0 || c >= n || grid[r][c] == 0) return;
        grid[r][c] = 0;                 // mark visited
        cells.add(new int[]{r, c});
        for (int[] d : DIRS) dfs(r + d[0], c + d[1], cells);
    }

    // produce the lexicographically smallest serialization over all 8 symmetries
    private String canonical(List<int[]> cells) {
        // 8 transforms of each (x,y): the dihedral group D4 (rotations + reflections)
        List<List<int[]>> variants = new ArrayList<>();
        for (int k = 0; k < 8; k++) variants.add(new ArrayList<>());

        for (int[] p : cells) {
            int x = p[0], y = p[1];
            variants.get(0).add(new int[]{x, y});
            variants.get(1).add(new int[]{x, -y});
            variants.get(2).add(new int[]{-x, y});
            variants.get(3).add(new int[]{-x, -y});
            variants.get(4).add(new int[]{y, x});
            variants.get(5).add(new int[]{y, -x});
            variants.get(6).add(new int[]{-y, x});
            variants.get(7).add(new int[]{-y, -x});
        }

        String best = null;
        for (List<int[]> v : variants) {
            String s = normalize(v);          // sort + translate to origin + serialize
            if (best == null || s.compareTo(best) < 0) best = s;
        }
        return best;
    }

    // sort points, shift so the smallest point becomes (0,0), then build a string key
    private String normalize(List<int[]> pts) {
        // sort by x then y so equal shapes list cells in the same order
        Collections.sort(pts, (a, b) -> a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]);
        int baseX = pts.get(0)[0], baseY = pts.get(0)[1];
        StringBuilder sb = new StringBuilder();
        for (int[] p : pts) {
            sb.append(p[0] - baseX).append(',').append(p[1] - baseY).append(';');
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        NumberOfDistinctIslandsII s = new NumberOfDistinctIslandsII();

        // Example 1: two L-shapes equivalent under 180-degree rotation -> 1
        int[][] g1 = {
                {1, 1, 0, 0, 0},
                {1, 0, 0, 0, 0},
                {0, 0, 0, 0, 1},
                {0, 0, 0, 1, 1}
        };
        System.out.println(s.numDistinctIslands2(g1)); // 1

        // Example 2: two genuinely different shapes -> 2
        NumberOfDistinctIslandsII s2 = new NumberOfDistinctIslandsII();
        int[][] g2 = {
                {1, 1, 1, 0, 0},
                {1, 0, 0, 0, 1},
                {0, 0, 0, 1, 1}
        };
        System.out.println(s2.numDistinctIslands2(g2)); // 2
    }
}

/* COMPLEXITY: Time O(m*n * log(m*n)), Space O(m*n).
   TIPS/GOTCHAS: There are exactly 8 symmetries (D4 group); reflections need the swapped-axis
   variants (y,x). Always translate by the post-sort minimum so shapes anchor identically, and
   pick the lexicographically smallest variant as the single canonical key. */
