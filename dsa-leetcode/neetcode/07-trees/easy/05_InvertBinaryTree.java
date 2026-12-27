/*
Problem 05: Invert Binary Tree  [Trees | Easy]
LeetCode: 226 - https://leetcode.com/problems/invert-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, invert the tree (mirror it: swap every node's left and right child)
and return its root.
Constraints: number of nodes in [0, 100]; node values in [-100, 100].

Example:
  Input:  root = [4, 2, 7, 1, 3, 6, 9]
  Output: [4, 7, 2, 9, 6, 3, 1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't really a "wasteful" brute force here; the naive idea is just to traverse every node and
swap its two children. Any complete traversal (DFS or BFS) that swaps children works and is already
optimal at O(n) time. The only "cost" axis to discuss is recursion-stack vs explicit-queue space.

--- OPTIMAL (how I'd explain it in an interview) ---
Recursively swap each node's left and right children, then recurse into both subtrees (order doesn't
matter). Base case: a null node returns null. The swap at the root plus recursive swaps everywhere
produces the full mirror. It's O(n) time since each node is visited once, and O(h) space for the call
stack. (Famously, this is the problem that a Homebrew author couldn't whiteboard.)
*/

import java.util.LinkedList;
import java.util.Queue;

class InvertBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // Recursive mirror: swap children at every node.
    public TreeNode invertTree(TreeNode root) {
        if (root == null) return null;          // base case: empty subtree

        // Swap the two children references.
        TreeNode temp = root.left;
        root.left = root.right;
        root.right = temp;

        // Recurse into both subtrees (now swapped) to invert them too.
        invertTree(root.left);
        invertTree(root.right);

        return root;
    }

    // Helper: BFS level-order print so we can eyeball the inversion.
    static java.util.List<Integer> levelOrder(TreeNode root) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        if (root == null) return out;
        Queue<TreeNode> q = new LinkedList<>();
        q.add(root);
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            out.add(n.val);
            if (n.left != null) q.add(n.left);
            if (n.right != null) q.add(n.right);
        }
        return out;
    }

    public static void main(String[] args) {
        InvertBinaryTree sol = new InvertBinaryTree();

        // Build [4, 2, 7, 1, 3, 6, 9].
        TreeNode root = new TreeNode(4);
        root.left = new TreeNode(2);
        root.right = new TreeNode(7);
        root.left.left = new TreeNode(1);
        root.left.right = new TreeNode(3);
        root.right.left = new TreeNode(6);
        root.right.right = new TreeNode(9);

        TreeNode inverted = sol.invertTree(root);
        System.out.println(levelOrder(inverted)); // expected [4, 7, 2, 9, 6, 3, 1]
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack (O(n) worst case skewed).
   TIPS/GOTCHAS: Swap children BEFORE/independent of recursing — just be consistent; both orders work. */
