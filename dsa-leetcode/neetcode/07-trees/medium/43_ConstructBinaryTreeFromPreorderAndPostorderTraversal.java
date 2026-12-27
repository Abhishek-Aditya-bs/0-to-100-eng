/*
Problem 43: Construct Binary Tree from Preorder and Postorder Traversal  [Trees | Medium]
LeetCode: 889 - https://leetcode.com/problems/construct-binary-tree-from-preorder-and-postorder-traversal/

--- PROBLEM STATEMENT ---
Given two integer arrays preorder and postorder where preorder is the preorder traversal of
a binary tree and postorder is the postorder traversal of the SAME tree, reconstruct and
return the binary tree. If multiple answers exist you may return any of them.
Constraints: 1 <= n <= 30; values are unique; both are valid traversals of the same tree.
Example:
  Input:  preorder = [1,2,4,5,3,6,7], postorder = [4,5,2,6,7,3,1]
  Output: [1,2,3,4,5,6,7]
          1
         / \
        2   3
       /\   /\
      4 5  6  7

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
preorder[0] is the root and postorder[last] is also the root. The element right after the
root in preorder (preorder[1]) must be the root of the LEFT subtree; I find that value in
postorder to learn the size of the left subtree, then split both arrays and recurse. Naive
implementation does an O(n) scan per node to locate that left-root in postorder, giving
O(n^2) overall plus array-slicing overhead.

--- OPTIMAL (how I'd explain it in an interview) ---
Same idea but I precompute a HashMap value -> index in postorder for O(1) lookups, and use
index bounds instead of slicing. I maintain a moving pointer into preorder (next root). For
each node: the next preorder value is its left child's root; its position in postorder tells
me where the left subtree ends, which lets me bound left and right recursions. The ambiguity
(a node with one child can't be distinguished) is fine because the problem allows any valid
answer. O(n) time and space.
*/

import java.util.HashMap;
import java.util.Map;

class ConstructBinaryTreeFromPreorderAndPostorderTraversal {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    private int preIdx;                    // next root to consume from preorder
    private Map<Integer, Integer> postPos; // value -> index in postorder

    public TreeNode constructFromPrePost(int[] preorder, int[] postorder) {
        preIdx = 0;
        postPos = new HashMap<>();
        for (int i = 0; i < postorder.length; i++) postPos.put(postorder[i], i);
        return build(preorder, 0, postorder.length - 1);
    }

    private TreeNode build(int[] pre, int postLeft, int postRight) {
        if (postLeft > postRight) return null;        // empty range
        TreeNode root = new TreeNode(pre[preIdx++]);  // consume preorder root
        if (postLeft == postRight) return root;       // leaf, nothing left to split
        int leftRootVal = pre[preIdx];                // next preorder val = left child root
        int leftRootPostIdx = postPos.get(leftRootVal);
        // postorder[postLeft..leftRootPostIdx] is the LEFT subtree.
        root.left = build(pre, postLeft, leftRootPostIdx);
        // postorder[leftRootPostIdx+1 .. postRight-1] is the RIGHT subtree (exclude root).
        root.right = build(pre, leftRootPostIdx + 1, postRight - 1);
        return root;
    }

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
        ConstructBinaryTreeFromPreorderAndPostorderTraversal s =
                new ConstructBinaryTreeFromPreorderAndPostorderTraversal();
        TreeNode t = s.constructFromPrePost(
                new int[]{1,2,4,5,3,6,7}, new int[]{4,5,2,6,7,3,1});
        System.out.println("Level order: " + levelOrder(t)); // 1,2,3,4,5,6,7,...

        TreeNode t2 = s.constructFromPrePost(new int[]{1}, new int[]{1});
        System.out.println("Level order: " + levelOrder(t2)); // [1,null,null]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   GOTCHAS: Guard the leaf case (postLeft==postRight) before reading pre[preIdx], else you
   index out of bounds; the reconstruction is non-unique but any valid tree is accepted. */
