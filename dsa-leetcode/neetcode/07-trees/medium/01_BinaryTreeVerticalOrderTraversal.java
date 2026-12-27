/*
Problem 01: Binary Tree Vertical Order Traversal  [Trees | Medium]
LeetCode: 314 - https://leetcode.com/problems/binary-tree-vertical-order-traversal/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the vertical order traversal of its
nodes' values (i.e., from top to bottom, column by column).
If two nodes are in the same row and column, the order should be from LEFT to RIGHT.
Assign the root column = 0; left child = col-1, right child = col+1.
Columns are reported from leftmost (smallest col) to rightmost (largest col).

Constraints:
- The number of nodes is in range [0, 100].
- -100 <= Node.val <= 100.

Example:
  Input:  root = [3,9,20,null,null,15,7]
            3
           / \
          9  20
            /  \
           15   7
  Output: [[9],[3,15],[20],[7]]
  (column -1 -> [9]; column 0 -> [3,15]; column 1 -> [20]; column 2 -> [7])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to first do a DFS recording each node together with its
(column, row) coordinate into a list, then sort that list by column, then by row,
then by insertion order to break ties. Grouping the sorted list by column gives the
answer. Sorting dominates the cost at O(N log N) time and O(N) space. It works but
the explicit sort is unnecessary if we visit nodes in the right order to begin with.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that a BFS level-order traversal naturally visits nodes top-to-bottom
and, within a level, left-to-right, which is exactly the tie-break rule we need. So I do
BFS carrying each node's column index in the queue, bucketing values into a HashMap keyed
by column while tracking the min and max column seen. At the end I emit columns from min
to max. BFS guarantees correct ordering without any sort, giving O(N) time and O(N) space.
*/

import java.util.*;

class BinaryTreeVerticalOrderTraversal {

    // Minimal binary tree node used so the file compiles standalone.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<List<Integer>> verticalOrder(TreeNode root) {
        List<List<Integer>> result = new ArrayList<>();
        if (root == null) return result; // empty tree -> empty answer

        // column index -> list of node values in BFS (top->bottom, left->right) order
        Map<Integer, List<Integer>> colMap = new HashMap<>();
        int minCol = 0, maxCol = 0; // track range of columns we have seen

        // BFS queue holds the node together with its column index
        Queue<TreeNode> nodeQ = new LinkedList<>();
        Queue<Integer> colQ = new LinkedList<>();
        nodeQ.offer(root);
        colQ.offer(0); // root sits at column 0

        while (!nodeQ.isEmpty()) {
            TreeNode node = nodeQ.poll();
            int col = colQ.poll();

            // append value into this column's bucket (BFS order keeps ties correct)
            colMap.computeIfAbsent(col, k -> new ArrayList<>()).add(node.val);

            // expand range as we discover wider columns
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);

            // left child shifts column left, right child shifts column right
            if (node.left != null) { nodeQ.offer(node.left); colQ.offer(col - 1); }
            if (node.right != null) { nodeQ.offer(node.right); colQ.offer(col + 1); }
        }

        // emit columns from leftmost to rightmost
        for (int c = minCol; c <= maxCol; c++) {
            result.add(colMap.get(c));
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreeVerticalOrderTraversal sol = new BinaryTreeVerticalOrderTraversal();

        // Build:    3
        //          / \
        //         9  20
        //           /  \
        //          15   7
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(9);
        root.right = new TreeNode(20);
        root.right.left = new TreeNode(15);
        root.right.right = new TreeNode(7);

        System.out.println(sol.verticalOrder(root)); // [[9], [3, 15], [20], [7]]

        System.out.println(sol.verticalOrder(null)); // []
    }
}

/* COMPLEXITY: Time O(N), Space O(N).
   TIPS/GOTCHAS: BFS (not DFS) is what makes the left-to-right tie-break free — DFS
   would require an extra sort. Don't forget the empty-tree case. */
