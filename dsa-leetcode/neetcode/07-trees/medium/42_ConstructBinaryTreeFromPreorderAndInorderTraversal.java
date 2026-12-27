/*
Problem 42: Construct Binary Tree From Preorder And Inorder Traversal  [Trees | Medium]
LeetCode: 105 - https://leetcode.com/problems/construct-binary-tree-from-preorder-and-inorder-traversal/

--- PROBLEM STATEMENT ---
Given two integer arrays preorder and inorder where preorder is the preorder traversal of
a binary tree and inorder is the inorder traversal of the SAME tree, construct and return
the binary tree.
Constraints: 1 <= n <= 3000; values are unique; both arrays are valid traversals of the
same tree.
Example:
  Input:  preorder = [3,9,20,15,7], inorder = [9,3,15,20,7]
  Output: [3,9,20,null,null,15,7]
          3
         / \
        9  20
          /  \
         15   7

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The first element of preorder is always the root. I find that root inside inorder by a
linear scan; everything left of it is the left subtree's inorder, everything right is the
right subtree's inorder. I then split preorder accordingly and recurse. Each recursion does
an O(n) scan to locate the root in inorder, giving O(n^2) total time in the worst case (a
skewed tree), plus the cost of slicing subarrays.

--- OPTIMAL (how I'd explain it in an interview) ---
Same divide-and-conquer, but I precompute a HashMap from value -> index in inorder so root
lookup is O(1) instead of an O(n) scan. I keep a single moving pointer into preorder (the
next root to consume) and recurse with [inLeft, inRight] bounds into inorder. The left
subtree is built before the right because preorder is root-left-right. This gives O(n) time
and O(n) space for the map plus recursion.
*/

import java.util.HashMap;
import java.util.Map;

class ConstructBinaryTreeFromPreorderAndInorderTraversal {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    private int preIdx;                 // pointer to the next root in preorder
    private Map<Integer, Integer> inPos; // value -> index in inorder

    public TreeNode buildTree(int[] preorder, int[] inorder) {
        preIdx = 0;
        inPos = new HashMap<>();
        for (int i = 0; i < inorder.length; i++) inPos.put(inorder[i], i); // O(1) lookups
        return build(preorder, 0, inorder.length - 1);
    }

    private TreeNode build(int[] preorder, int inLeft, int inRight) {
        if (inLeft > inRight) return null;          // empty range -> no node
        int rootVal = preorder[preIdx++];           // consume next preorder value as root
        TreeNode root = new TreeNode(rootVal);
        int mid = inPos.get(rootVal);               // split point in inorder
        root.left = build(preorder, inLeft, mid - 1);   // build left first (preorder order)
        root.right = build(preorder, mid + 1, inRight); // then right
        return root;
    }

    // Level-order print for verification.
    private static String levelOrder(TreeNode root) {
        StringBuilder sb = new StringBuilder("[");
        java.util.ArrayDeque<TreeNode> q = new java.util.ArrayDeque<>();
        q.add(root);
        boolean first = true;
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            if (!first) sb.append(',');
            first = false;
            if (n == null) { sb.append("null"); continue; }
            sb.append(n.val);
            if (n.left != null) q.add(n.left);
            if (n.right != null) q.add(n.right);
        }
        return sb.append(']').toString();
    }

    public static void main(String[] args) {
        ConstructBinaryTreeFromPreorderAndInorderTraversal s =
                new ConstructBinaryTreeFromPreorderAndInorderTraversal();
        TreeNode t = s.buildTree(new int[]{3,9,20,15,7}, new int[]{9,3,15,20,7});
        System.out.println("Level order: " + levelOrder(t)); // expect 3,9,20,...,15,7,...

        TreeNode t2 = s.buildTree(new int[]{-1}, new int[]{-1});
        System.out.println("Level order: " + levelOrder(t2)); // [-1,null,null]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (hashmap + recursion).
   TIPS/GOTCHAS: Build LEFT subtree before RIGHT since preorder consumes root-left-right;
   the shared preIdx pointer must advance in exactly that recursion order. */
