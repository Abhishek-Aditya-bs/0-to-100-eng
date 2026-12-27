/*
Problem 63: Convert BST to Greater Tree  [Trees | Medium]
LeetCode: 538 - https://leetcode.com/problems/convert-bst-to-greater-tree/
(Identical to LeetCode 1038 "Binary Search Tree to Greater Sum Tree".)

--- PROBLEM STATEMENT ---
Given the root of a Binary Search Tree (BST), convert it to a Greater Tree such that
every key of the original BST is changed to the original key plus the sum of all keys
greater than the original key in the BST. Return the root of the modified tree.

Constraints:
 - Number of nodes is in [0, 10^4]; -10^4 <= node.val <= 10^4; all values unique;
   the tree is a valid BST.

Example:
  Input:  root = [4,1,6,0,2,5,7,null,null,null,3,null,null,null,8]
  Output: [30,36,21,36,35,26,15,null,null,null,33,null,null,null,8]
  (e.g. node 8 has nothing greater -> stays 8; node 7 -> 7+8 = 15; etc.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node, traverse the whole tree summing every value strictly greater than it, then
add that sum to the node. That's an O(N) scan per node, O(N^2) total. Alternatively
collect all values, sort them, and for each node binary-search to sum the larger ones —
still O(N log N) plus extra space, and clumsier than necessary given the BST structure.

--- OPTIMAL (how I'd explain it in an interview) ---
A reverse in-order traversal (right, node, left) visits BST nodes from largest to
smallest. Keep a running accumulator of the sum of all larger values seen so far. When I
visit a node, I add it into the accumulator and overwrite the node's value with the
accumulator. Because larger values are always processed first, each node ends up as
itself plus everything bigger. One O(N) pass, O(H) stack space.
*/

class ConvertBstToGreaterTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    private int runningSum = 0; // sum of all values greater than current node

    public TreeNode convertBST(TreeNode root) {
        runningSum = 0;
        reverseInorder(root);
        return root;
    }

    // Visit right subtree first (larger values), then node, then left subtree.
    private void reverseInorder(TreeNode node) {
        if (node == null) return;
        reverseInorder(node.right);       // process everything bigger first
        runningSum += node.val;           // include this value in the accumulator
        node.val = runningSum;            // overwrite with original + all greater
        reverseInorder(node.left);        // then smaller values
    }

    public static void main(String[] args) {
        ConvertBstToGreaterTree sol = new ConvertBstToGreaterTree();

        // BST:        4
        //           /   \
        //          1     6
        //         / \   / \
        //        0   2 5   7
        //             \         \
        //              3         8
        TreeNode root = new TreeNode(4);
        root.left = new TreeNode(1);
        root.right = new TreeNode(6);
        root.left.left = new TreeNode(0);
        root.left.right = new TreeNode(2);
        root.left.right.right = new TreeNode(3);
        root.right.left = new TreeNode(5);
        root.right.right = new TreeNode(7);
        root.right.right.right = new TreeNode(8);

        sol.convertBST(root);
        // Print in-order (ascending keys) to verify the converted values.
        StringBuilder sb = new StringBuilder();
        inorder(root, sb);
        System.out.println("In-order of greater tree: " + sb.toString().trim());
        // Expected ascending: 36 36 35 33 30 26 21 15 8
    }

    private static void inorder(TreeNode n, StringBuilder sb) {
        if (n == null) return;
        inorder(n.left, sb);
        sb.append(n.val).append(' ');
        inorder(n.right, sb);
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: Go RIGHT first (reverse in-order). The accumulator must be a field /
   single-element holder so it persists across recursive calls — a plain int parameter
   would not propagate updates back up. */
