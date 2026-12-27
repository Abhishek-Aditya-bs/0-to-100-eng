/*
Problem 39: Validate Binary Search Tree  [Trees | Medium]
LeetCode: 98 - https://leetcode.com/problems/validate-binary-search-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, determine if it is a valid binary search tree (BST).
A valid BST is defined as: the left subtree of a node contains only nodes with keys
STRICTLY LESS than the node's key; the right subtree contains only nodes with keys
STRICTLY GREATER than the node's key; and both subtrees must themselves be BSTs.

Constraints:
- The number of nodes is in the range [1, 10^4].
- -2^31 <= Node.val <= 2^31 - 1.

Example:
  Input:  root = [5,1,4,null,null,3,6]
  Output: false
  (The right child 4 of root 5 is less than 5, violating the BST property.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A common but WRONG quick idea is to only check each node against its immediate children;
that fails because a deep descendant can violate an ancestor's bound. A correct naive
approach: for each node verify that every value in its left subtree is smaller and every
value in its right subtree is larger by fully traversing both subtrees. That re-traverses
subtrees at every node, costing O(n^2). Space is O(height).

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse carrying an allowed (low, high) open interval for each node: a node's value must be
strictly inside (low, high). Going left tightens the upper bound to the node's value; going
right tightens the lower bound. This validates against all ancestors at once in a single
O(n) DFS. Use Long bounds (or null sentinels) to handle Integer.MIN/MAX_VALUE node values
safely. Equivalently, an in-order traversal must be strictly increasing.
*/

class ValidateBinarySearchTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean isValidBST(TreeNode root) {
        // Use Long bounds so int extremes don't cause false negatives.
        return validate(root, Long.MIN_VALUE, Long.MAX_VALUE);
    }

    // Node's value must lie strictly within the open interval (low, high).
    private boolean validate(TreeNode node, long low, long high) {
        if (node == null) return true; // empty subtree is valid

        // Violates the inherited bounds from ancestors.
        if (node.val <= low || node.val >= high) return false;

        // Left subtree: upper bound becomes node.val; Right subtree: lower bound becomes node.val.
        return validate(node.left, low, node.val)
                && validate(node.right, node.val, high);
    }

    public static void main(String[] args) {
        ValidateBinarySearchTree sol = new ValidateBinarySearchTree();

        // [5,1,4,null,null,3,6] -> invalid
        TreeNode a = new TreeNode(5);
        a.left = new TreeNode(1);
        a.right = new TreeNode(4);
        a.right.left = new TreeNode(3);
        a.right.right = new TreeNode(6);
        System.out.println(sol.isValidBST(a)); // false

        // [2,1,3] -> valid
        TreeNode b = new TreeNode(2);
        b.left = new TreeNode(1);
        b.right = new TreeNode(3);
        System.out.println(sol.isValidBST(b)); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(height) recursion.
   TIPS/GOTCHAS: Validate with inherited (low,high) bounds, not just parent-child. Use strict
   inequalities and Long bounds to handle node values equal to Integer.MIN/MAX_VALUE. */
