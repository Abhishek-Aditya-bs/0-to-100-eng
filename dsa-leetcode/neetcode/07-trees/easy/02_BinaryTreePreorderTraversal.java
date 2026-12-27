/*
Problem 02: Binary Tree Preorder Traversal  [Trees | Easy]
LeetCode: 144 - https://leetcode.com/problems/binary-tree-preorder-traversal/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the preorder traversal of its nodes' values.
Preorder = Node, then Left subtree, then Right subtree.
Constraints: number of nodes in [0, 100]; node values in [-100, 100].

Example:
  Input:  root = [1, null, 2, 3]   (1 -> right=2, 2 -> left=3)
  Output: [1, 2, 3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The baseline is recursion: visit the node first (append its value), then recurse left, then recurse
right. Each node is processed exactly once, so it's O(n) time and O(h) recursion-stack space. It's
trivially correct and easy to write, but it relies on the implicit call stack, so I'd present it then
pivot to the iterative version for the "explain the mechanics" credit.

--- OPTIMAL (how I'd explain it in an interview) ---
I use an explicit stack. Push the root, then loop: pop a node, record its value (visit = on pop), and
push its right child first and left child second. Pushing right before left guarantees the left child
comes off the stack next, preserving Node-Left-Right order. This is O(n) time and O(h) space, with
explicit control over the traversal that interviewers like to see.
*/

import java.util.ArrayList;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;

class BinaryTreePreorderTraversal {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // Iterative preorder using an explicit stack.
    public List<Integer> preorderTraversal(TreeNode root) {
        List<Integer> result = new ArrayList<>();
        if (root == null) return result;        // nothing to traverse

        Deque<TreeNode> stack = new ArrayDeque<>();
        stack.push(root);                       // seed the stack with the root

        while (!stack.isEmpty()) {
            TreeNode node = stack.pop();
            result.add(node.val);               // visit on pop -> Node first
            // Push right BEFORE left so left is processed next (LIFO ordering).
            if (node.right != null) stack.push(node.right);
            if (node.left != null) stack.push(node.left);
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreePreorderTraversal sol = new BinaryTreePreorderTraversal();

        // Build [1, null, 2, 3].
        TreeNode root = new TreeNode(1);
        root.right = new TreeNode(2);
        root.right.left = new TreeNode(3);

        System.out.println(sol.preorderTraversal(root)); // expected [1, 2, 3]
        System.out.println(sol.preorderTraversal(null));  // expected []
    }
}

/* COMPLEXITY: Time O(n), Space O(h) for the stack (O(n) worst case).
   TIPS/GOTCHAS: Push RIGHT then LEFT — reversing them silently gives Node-Right-Left order. */
