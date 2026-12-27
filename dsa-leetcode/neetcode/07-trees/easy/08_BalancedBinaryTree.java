/*
Problem 08: Balanced Binary Tree  [Trees | Easy]
LeetCode: 110 - https://leetcode.com/problems/balanced-binary-tree/

--- PROBLEM STATEMENT ---
Given a binary tree, determine if it is height-balanced: a tree where, for EVERY node, the heights of
its left and right subtrees differ by at most 1.
Constraints: number of nodes in [0, 5000]; node values in [-10^4, 10^4]. An empty tree is balanced.

Example:
  Input:  root = [3, 9, 20, null, null, 15, 7]
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node, compute the height of its left and right subtrees and check the difference is <= 1; then
recurse on both children to verify they're balanced too. Because computing height is itself an O(n)
traversal and we do it at every node, the total is O(n^2) in the worst case (skewed tree), with O(h)
recursion space. Correct but repeats height work.

--- OPTIMAL (how I'd explain it in an interview) ---
Fuse the height computation and the balance check into one bottom-up DFS. A helper returns a subtree's
height, but if any subtree is found unbalanced (or a child reports unbalanced), it returns a sentinel
(-1) that propagates up to short-circuit. At each node I compare child heights; if they differ by more
than 1, return -1, else return 1 + max(childHeights). Each node is visited once -> O(n) time, O(h) space.
*/

class BalancedBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean isBalanced(TreeNode root) {
        return height(root) != -1;   // -1 sentinel means "found an imbalance somewhere"
    }

    // Returns subtree height, or -1 if this subtree (or a descendant) is unbalanced.
    private int height(TreeNode node) {
        if (node == null) return 0;                  // empty subtree: height 0, balanced

        int leftHeight = height(node.left);
        if (leftHeight == -1) return -1;             // short-circuit: left already unbalanced

        int rightHeight = height(node.right);
        if (rightHeight == -1) return -1;            // short-circuit: right already unbalanced

        // Check the balance condition at the current node.
        if (Math.abs(leftHeight - rightHeight) > 1) return -1;

        return 1 + Math.max(leftHeight, rightHeight); // normal height, +1 for this node
    }

    public static void main(String[] args) {
        BalancedBinaryTree sol = new BalancedBinaryTree();

        // Balanced: [3, 9, 20, null, null, 15, 7].
        TreeNode balanced = new TreeNode(3);
        balanced.left = new TreeNode(9);
        balanced.right = new TreeNode(20);
        balanced.right.left = new TreeNode(15);
        balanced.right.right = new TreeNode(7);
        System.out.println(sol.isBalanced(balanced)); // expected true

        // Unbalanced: [1, 2, 2, 3, 3, null, null, 4, 4] (deep left subtree).
        TreeNode unbalanced = new TreeNode(1);
        unbalanced.left = new TreeNode(2);
        unbalanced.right = new TreeNode(2);
        unbalanced.left.left = new TreeNode(3);
        unbalanced.left.right = new TreeNode(3);
        unbalanced.left.left.left = new TreeNode(4);
        unbalanced.left.left.right = new TreeNode(4);
        System.out.println(sol.isBalanced(unbalanced)); // expected false
    }
}

/* COMPLEXITY: Time O(n) (single bottom-up DFS), Space O(h) recursion stack.
   TIPS/GOTCHAS: The -1 sentinel both signals imbalance AND short-circuits; avoids the O(n^2) top-down. */
