/*
Problem 32: Construct Quad Tree  [Trees | Medium]
LeetCode: 427 - https://leetcode.com/problems/construct-quad-tree/

--- PROBLEM STATEMENT ---
Given an n x n matrix grid of 0's and 1's (n is a power of 2), build a Quad Tree
representing it. A Quad Tree node has: val (the value of the region, only meaningful
when it's a leaf), isLeaf (true if the node is a leaf, i.e. the region is uniform),
and four children topLeft, topRight, bottomLeft, bottomRight. If a region is uniform
(all same value), make a leaf with that value; otherwise split it into four equal
quadrants and recurse.

Constraints:
- n == grid.length == grid[i].length
- n == 2^x where 0 <= x <= 6
- grid[i][j] is 0 or 1.

Example:
  Input:  grid = [[0,1],[1,0]]
  Output: internal node with 4 leaf children: TL=0, TR=1, BL=1, BR=0
  (Serialized: [[0,1],[1,0],[1,1],[1,0],[1,0]])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every candidate region, scan all its cells to check if they are uniform; if so make
a leaf, otherwise split into four quadrants and recurse. The cost of the uniformity scan
at each level sums to O(n^2) per level over log(n) levels, giving O(n^2 log n). It's
correct and simple but re-scans overlapping ranges repeatedly. Space is O(log n) recursion
depth plus the output tree.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse on regions defined by (row, col, size). First recurse into the four quadrants;
if all four children are leaves AND share the same val, collapse them into a single leaf
(merge). Otherwise return an internal node holding the four children. Checking uniformity
via merging children avoids a separate full-region scan and keeps each cell touched a
bounded number of times, yielding O(n^2) total. Space is O(log n) recursion depth.
*/

class ConstructQuadTree {

    // Quad tree node definition (mirrors LeetCode's Node).
    static class Node {
        public boolean val;
        public boolean isLeaf;
        public Node topLeft, topRight, bottomLeft, bottomRight;
        Node() {}
        Node(boolean val, boolean isLeaf) { this.val = val; this.isLeaf = isLeaf; }
    }

    public Node construct(int[][] grid) {
        return build(grid, 0, 0, grid.length);
    }

    // Build the quad tree for the square region whose top-left corner is (row,col) with side length 'size'.
    private Node build(int[][] grid, int row, int col, int size) {
        if (size == 1) {
            // Single cell is always a leaf.
            return new Node(grid[row][col] == 1, true);
        }

        int half = size / 2;
        // Recurse into the four quadrants.
        Node tl = build(grid, row, col, half);
        Node tr = build(grid, row, col + half, half);
        Node bl = build(grid, row + half, col, half);
        Node br = build(grid, row + half, col + half, half);

        // If all four are leaves with the same value, merge into one leaf.
        if (tl.isLeaf && tr.isLeaf && bl.isLeaf && br.isLeaf
                && tl.val == tr.val && tr.val == bl.val && bl.val == br.val) {
            return new Node(tl.val, true);
        }

        // Otherwise this is an internal node holding the four children.
        Node parent = new Node(true, false); // val of an internal node is conventionally true
        parent.topLeft = tl;
        parent.topRight = tr;
        parent.bottomLeft = bl;
        parent.bottomRight = br;
        return parent;
    }

    public static void main(String[] args) {
        ConstructQuadTree sol = new ConstructQuadTree();

        int[][] grid = {{0, 1}, {1, 0}};
        Node root = sol.construct(grid);
        // Root should be internal with four leaf children 0,1,1,0.
        System.out.println("root isLeaf=" + root.isLeaf
                + " TL=" + root.topLeft.val + " TR=" + root.topRight.val
                + " BL=" + root.bottomLeft.val + " BR=" + root.bottomRight.val);

        int[][] uniform = {{1, 1}, {1, 1}};
        Node leaf = sol.construct(uniform);
        // Uniform grid collapses to a single leaf with val=true.
        System.out.println("uniform isLeaf=" + leaf.isLeaf + " val=" + leaf.val);
    }
}

/* COMPLEXITY: Time O(n^2) (each cell visited a bounded number of times), Space O(log n) recursion.
   TIPS/GOTCHAS: Merge only when all four children are leaves AND equal. An internal node's
   val field is irrelevant—LeetCode accepts any value there, set it consistently (true). */
