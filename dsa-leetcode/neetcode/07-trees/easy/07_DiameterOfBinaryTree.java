/*
Problem 07: Diameter of Binary Tree  [Trees | Easy]
LeetCode: 543 - https://leetcode.com/problems/diameter-of-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the length of the diameter: the length of the LONGEST path
between any two nodes, measured in number of EDGES. This path may or may not pass through the root.
Constraints: number of nodes in [1, 10^4]; node values in [-100, 100].

Example:
  Input:  root = [1, 2, 3, 4, 5]
  Output: 3   (path 4 -> 2 -> 1 -> 3, which is 3 edges)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node, compute the height of its left subtree and the height of its right subtree; the longest
path "through" that node is leftHeight + rightHeight (edges). Do this for every node and take the
maximum. Computing height separately per node re-walks subtrees repeatedly, giving O(n^2) time in the
worst case (skewed tree), with O(h) recursion space. Correct but redundant.

--- OPTIMAL (how I'd explain it in an interview) ---
Combine the work: a single post-order DFS returns each subtree's height while, as a side effect,
updating a global maximum diameter. At each node, the candidate diameter is leftHeight + rightHeight
(edges through this node), and the value returned upward is 1 + max(leftHeight, rightHeight). Because
each subtree's height is computed exactly once, this is O(n) time and O(h) space — eliminating the
repeated height recomputation of the brute force.
*/

class DiameterOfBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private int maxDiameter = 0; // tracks best diameter (in edges) seen so far

    public int diameterOfBinaryTree(TreeNode root) {
        maxDiameter = 0;     // reset for safety if called multiple times
        height(root);        // single DFS computes heights and updates maxDiameter
        return maxDiameter;
    }

    // Returns the height (in edges) of the subtree rooted at node;
    // side effect: updates maxDiameter with the path that bends at this node.
    private int height(TreeNode node) {
        if (node == null) return 0;                  // null contributes height 0 (in edges)

        int leftHeight = height(node.left);          // edges down the left side
        int rightHeight = height(node.right);        // edges down the right side

        // Longest path passing THROUGH this node = left edges + right edges.
        maxDiameter = Math.max(maxDiameter, leftHeight + rightHeight);

        // Height returned upward: 1 edge to this node + taller child.
        return 1 + Math.max(leftHeight, rightHeight);
    }

    public static void main(String[] args) {
        DiameterOfBinaryTree sol = new DiameterOfBinaryTree();

        // Build [1, 2, 3, 4, 5].
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.left.right = new TreeNode(5);

        System.out.println(sol.diameterOfBinaryTree(root)); // expected 3

        // Single node -> diameter 0.
        System.out.println(sol.diameterOfBinaryTree(new TreeNode(1))); // expected 0
    }
}

/* COMPLEXITY: Time O(n) (one DFS), Space O(h) recursion stack.
   TIPS/GOTCHAS: Diameter is in EDGES not nodes; combine height + diameter in one pass to avoid O(n^2). */
