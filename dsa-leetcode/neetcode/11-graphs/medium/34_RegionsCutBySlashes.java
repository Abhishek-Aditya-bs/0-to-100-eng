/*
Problem 34: Regions Cut By Slashes  [Graphs | Medium]
LeetCode: 959 - https://leetcode.com/problems/regions-cut-by-slashes/

--- PROBLEM STATEMENT ---
An n x n grid is made of unit squares; each square contains a '/', '\\', or ' '
(blank). These slashes divide the square into regions. Adjacent squares share
edges, and slashes may connect across squares to form contiguous regions.
Return the number of regions.

Constraints:
- 1 <= n <= 30
- grid[i] consists of '/', '\\', and ' '.

Example:
Input: grid = {" /", "/ "}
Output: 1
(Note: in Java source "/ " means a slash then space; "\\ " is backslash+space.)
For grid = {"/\\","\\/"} the output is 5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The tricky part is a single cell can hold pieces of up to 4 regions, so you can't
treat one cell as one node. A naive idea is to upscale the grid 3x: each '/' or
'\\' becomes a diagonal line of marked pixels in a 3n x 3n binary grid, then count
the connected components of empty pixels via flood-fill. That works and is
O(n^2), but the 3x scaling and pixel bookkeeping is error-prone. Space is O(n^2).

--- OPTIMAL (how I'd explain it in an interview) ---
Split each cell into 4 triangles indexed 0=top,1=right,2=bottom,3=left and use
Union-Find over 4*n*n nodes. Within a cell: a blank ' ' merges all 4 triangles;
a '/' merges top+left and right+bottom; a '\\' merges top+right and bottom+left.
Across cells: a cell's bottom(2) unions with the cell-below's top(0), and its
right(1) unions with the right-neighbor's left(3). The number of distinct sets at
the end is the region count. This is O(n^2 * alpha) time, O(n^2) space.
*/

class RegionsCutBySlashes {

    private int[] parent;

    private int find(int x) {
        if (parent[x] != x) parent[x] = find(parent[x]);
        return parent[x];
    }

    private int components; // distinct sets remaining

    private void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra != rb) { parent[ra] = rb; components--; }
    }

    public int regionsBySlashes(String[] grid) {
        int n = grid.length;
        parent = new int[4 * n * n];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        components = 4 * n * n;

        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                int base = 4 * (r * n + c); // triangles: base+0 top,+1 right,+2 bottom,+3 left
                char ch = grid[r].charAt(c);

                // Intra-cell merges based on the character.
                if (ch == ' ') {
                    union(base + 0, base + 1);
                    union(base + 1, base + 2);
                    union(base + 2, base + 3);
                } else if (ch == '/') {
                    union(base + 0, base + 3); // top-left triangle group
                    union(base + 1, base + 2); // bottom-right triangle group
                } else { // '\\'
                    union(base + 0, base + 1); // top-right group
                    union(base + 2, base + 3); // bottom-left group
                }

                // Inter-cell merges (only need right and down neighbors).
                if (c + 1 < n) {
                    int rightBase = 4 * (r * n + (c + 1));
                    union(base + 1, rightBase + 3); // my right <-> neighbor's left
                }
                if (r + 1 < n) {
                    int downBase = 4 * ((r + 1) * n + c);
                    union(base + 2, downBase + 0);  // my bottom <-> neighbor's top
                }
            }
        }
        return components;
    }

    public static void main(String[] args) {
        RegionsCutBySlashes s = new RegionsCutBySlashes();
        // " /" and "/ "  -> backslash patterns differ; classic example:
        System.out.println("Regions: " + s.regionsBySlashes(new String[]{" /", "/ "})); // 2

        RegionsCutBySlashes s2 = new RegionsCutBySlashes();
        System.out.println("Regions: " + s2.regionsBySlashes(new String[]{"/\\", "\\/"})); // 5
    }
}

/* COMPLEXITY: Time O(n^2 * alpha(n)) ~ O(n^2), Space O(n^2).
   TIPS/GOTCHAS: Remember a single backslash in input is one char '\\' in Java
   source. Keep a live component counter that decrements on each successful union
   so you don't rescan roots at the end. */
