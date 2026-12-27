/*
Problem 35: Construct Binary Tree from Inorder and Postorder Traversal  [Trees | Medium]
LeetCode: 106 - https://leetcode.com/problems/construct-binary-tree-from-inorder-and-postorder-traversal/

--- PROBLEM STATEMENT ---
Given two integer arrays inorder and postorder where inorder is the inorder traversal
of a binary tree and postorder is the postorder traversal of the same tree, construct
and return the binary tree.

Constraints:
- 1 <= inorder.length <= 3000, postorder.length == inorder.length.
- inorder and postorder consist of unique values.
- Each value of postorder also appears in inorder.
- inorder and postorder are guaranteed to be valid traversals of the same tree.

Example:
  Input:  inorder = [9,3,15,20,7], postorder = [9,15,7,20,3]
  Output: [3,9,20,null,null,15,7]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The last element of postorder is the root. Find that root inside inorder by a linear
scan; everything left of it is the left subtree's inorder, everything right is the right
subtree's inorder. Slice postorder by those sizes and recurse on each side, repeatedly
allocating new sub-arrays. The linear search plus array slicing at each node gives
O(n^2) time and extra O(n^2) space for the copies, which is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Process postorder from the END: the current last unprocessed value is always the next
root. Build the RIGHT subtree before the LEFT (because postorder reversed is root-right-left).
Precompute a HashMap from value -> index in inorder for O(1) root location, and pass
inorder index bounds instead of copying arrays. A shared pointer into postorder walks
backward as we consume roots. This is O(n) time and O(n) space (map + recursion).
*/

import java.util.HashMap;
import java.util.Map;

class ConstructBinaryTreeFromInorderAndPostorderTraversal {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private int postIdx;                 // walks postorder from the end
    private Map<Integer, Integer> inPos; // value -> its index in inorder

    public TreeNode buildTree(int[] inorder, int[] postorder) {
        inPos = new HashMap<>();
        for (int i = 0; i < inorder.length; i++) inPos.put(inorder[i], i);
        postIdx = postorder.length - 1;  // start at the last postorder element (the root)
        return build(postorder, 0, inorder.length - 1);
    }

    // Build the subtree whose inorder range is [inLeft, inRight].
    private TreeNode build(int[] postorder, int inLeft, int inRight) {
        if (inLeft > inRight) return null; // empty range

        int rootVal = postorder[postIdx--]; // next root, consuming from the end
        TreeNode root = new TreeNode(rootVal);
        int mid = inPos.get(rootVal);        // root's position splits inorder

        // RIGHT first: postorder (reversed) is root, right, left.
        root.right = build(postorder, mid + 1, inRight);
        root.left = build(postorder, inLeft, mid - 1);
        return root;
    }

    // Helper: inorder traversal to verify the built tree.
    private static void inorderPrint(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        inorderPrint(node.left, sb);
        sb.append(node.val).append(" ");
        inorderPrint(node.right, sb);
    }

    public static void main(String[] args) {
        ConstructBinaryTreeFromInorderAndPostorderTraversal sol =
                new ConstructBinaryTreeFromInorderAndPostorderTraversal();

        int[] inorder = {9, 3, 15, 20, 7};
        int[] postorder = {9, 15, 7, 20, 3};
        TreeNode root = sol.buildTree(inorder, postorder);

        System.out.println("root = " + root.val); // 3
        StringBuilder sb = new StringBuilder();
        inorderPrint(root, sb);
        System.out.println("inorder of built tree: " + sb.toString().trim()); // 9 3 15 20 7
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the value->index map and recursion.
   TIPS/GOTCHAS: Build RIGHT child before LEFT when consuming postorder from the end.
   The HashMap lookup is what turns the O(n^2) brute force into O(n). */
