/*
Problem 06: Maximum Depth of Binary Tree  [Trees | Easy]
LeetCode: 104 - https://leetcode.com/problems/maximum-depth-of-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return its maximum depth: the number of nodes along the longest path
from the root down to the farthest leaf node.
Constraints: number of nodes in [0, 10^4]; node values in [-100, 100].

Example:
  Input:  root = [3, 9, 20, null, null, 15, 7]
  Output: 3   (path 3 -> 20 -> 15 or 3 -> 20 -> 7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There's no inefficient brute force worth coding; the natural idea is to explore every root-to-leaf path
and track the longest length. Any full traversal does this in O(n) time. The discussion point is whether
to use recursion (call-stack space) or an iterative BFS/DFS with an explicit structure, and what the
space cost of each is.

--- OPTIMAL (how I'd explain it in an interview) ---
Use recursion with the relation: depth(node) = 1 + max(depth(left), depth(right)), and depth(null) = 0.
Each node returns its own subtree height, and the root's value is the answer. Every node is visited once,
so it's O(n) time and O(h) space for the call stack. An iterative BFS counting levels is an equivalent
alternative if interviewers want to avoid recursion.
*/

class MaximumDepthOfBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // Recursive: depth = 1 + max of children depths.
    public int maxDepth(TreeNode root) {
        if (root == null) return 0;                          // empty subtree has depth 0
        int leftDepth = maxDepth(root.left);                 // longest path through left child
        int rightDepth = maxDepth(root.right);               // longest path through right child
        return 1 + Math.max(leftDepth, rightDepth);          // +1 counts the current node
    }

    public static void main(String[] args) {
        MaximumDepthOfBinaryTree sol = new MaximumDepthOfBinaryTree();

        // Build [3, 9, 20, null, null, 15, 7].
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(9);
        root.right = new TreeNode(20);
        root.right.left = new TreeNode(15);
        root.right.right = new TreeNode(7);

        System.out.println(sol.maxDepth(root)); // expected 3
        System.out.println(sol.maxDepth(null));  // expected 0
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack (O(n) worst case).
   TIPS/GOTCHAS: Depth counts NODES (so a single node = 1), not edges; null base case returns 0. */
