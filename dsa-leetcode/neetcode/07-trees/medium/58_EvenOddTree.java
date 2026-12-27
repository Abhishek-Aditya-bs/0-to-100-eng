/*
Problem 58: Even Odd Tree  [Trees | Medium]
LeetCode: 1609 - https://leetcode.com/problems/even-odd-tree/

--- PROBLEM STATEMENT ---
A binary tree is "Even-Odd" if it meets ALL of the following:
  - The root is at level index 0, its children at level 1, etc.
  - For every EVEN-indexed level, all nodes have ODD integer values, strictly increasing
    from left to right.
  - For every ODD-indexed level, all nodes have EVEN integer values, strictly decreasing
    from left to right.
Given the root, return true iff the tree is Even-Odd, else false.
Constraints: nodes in [1, 1e5]; 1 <= Node.val <= 1e6.

Example:
  Input: root = [1,10,4,3,null,7,9,12,8,6,null,null,2]
  Output: true

  Input: root = [5,4,2,3,3,7] -> Output: false (level 2 has equal values, not strictly increasing).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Collect each level's values into separate lists (one full traversal grouping by depth),
then for each list separately verify parity and monotonicity by scanning. This is O(n)
time but needs O(n) extra storage to hold all level lists, and you do two passes
(gather then validate). It is correct but stores more than necessary, since you only ever
need to compare a node to its immediate left neighbor on the same level.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single BFS level by level. For each level know whether it's even- or odd-indexed.
Walk the level left to right tracking the previous value; for an even level require each
value to be odd and strictly greater than the previous, for an odd level require each
value to be even and strictly less than the previous. Fail fast on any violation. Only the
previous value per level is stored, so O(width) queue space and O(n) time.
*/

import java.util.*;

class EvenOddTree {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean isEvenOddTree(TreeNode root) {
        Queue<TreeNode> queue = new LinkedList<>();
        queue.offer(root);
        boolean evenLevel = true;                 // level 0 is even-indexed

        while (!queue.isEmpty()) {
            int size = queue.size();
            // sentinel previous value: very small for even (need increasing), very large for odd
            int prev = evenLevel ? Integer.MIN_VALUE : Integer.MAX_VALUE;

            for (int i = 0; i < size; i++) {
                TreeNode node = queue.poll();
                int v = node.val;

                if (evenLevel) {
                    // even level: odd values, strictly increasing
                    if (v % 2 == 0 || v <= prev) return false;
                } else {
                    // odd level: even values, strictly decreasing
                    if (v % 2 != 0 || v >= prev) return false;
                }
                prev = v;

                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
            evenLevel = !evenLevel;               // flip parity for next level
        }
        return true;
    }

    public static void main(String[] args) {
        EvenOddTree sol = new EvenOddTree();
        // Build: [1,10,4,3,null,7,9,12,8,6,null,null,2]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(10);
        root.right = new TreeNode(4);
        root.left.left = new TreeNode(3);
        root.right.left = new TreeNode(7);
        root.right.right = new TreeNode(9);
        root.left.left.left = new TreeNode(12);
        root.left.left.right = new TreeNode(8);
        root.right.left.left = new TreeNode(6);
        root.right.right.right = new TreeNode(2);
        System.out.println("Is Even-Odd tree: " + sol.isEvenOddTree(root)); // true

        // Build: [5,4,2,3,3,7]
        TreeNode r2 = new TreeNode(5);
        r2.left = new TreeNode(4);
        r2.right = new TreeNode(2);
        r2.left.left = new TreeNode(3);
        r2.left.right = new TreeNode(3);
        r2.right.left = new TreeNode(7);
        System.out.println("Is Even-Odd tree: " + sol.isEvenOddTree(r2)); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(w) for the BFS queue.
   TIPS/GOTCHAS: "Strictly" means use <= / >= for the violation check; track only the previous value per level. */
