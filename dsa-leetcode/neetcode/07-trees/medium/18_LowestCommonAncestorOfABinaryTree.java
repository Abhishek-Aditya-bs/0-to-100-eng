/*
Problem 18: Lowest Common Ancestor of a Binary Tree  [Trees | Medium]
LeetCode: 236 - https://leetcode.com/problems/lowest-common-ancestor-of-a-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree and two nodes p and q in it, find their lowest common ancestor (LCA).
The LCA of p and q is the lowest (deepest) node that has both p and q as descendants (a node is
allowed to be a descendant of itself). It is NOT a BST, so values give no ordering hint.

Constraints:
  - Number of nodes is in [2, 10^5]. Values are unique; p != q; p and q both exist in the tree.

Example:
  Input:  root = [3,5,1,6,2,0,8,null,null,7,4], p = 5, q = 1
  Output: 3
  Explanation: 5 is in the left subtree of 3 and 1 is in the right subtree, so the LCA is 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Find the root-to-node path (as a list) for both p and q via DFS, then walk both paths from the top
and return the last node where they agree. This works in O(n) time but needs two traversals plus
O(n) extra space to store the two paths.

--- OPTIMAL (how I'd explain it in an interview) ---
Single post-order DFS. Recurse left and right. Base case: if the current node is null, or equals p,
or equals q, return it. If both the left and right recursive calls return non-null, the current node
is the split point and therefore the LCA. Otherwise propagate up whichever side is non-null. This
finds the LCA in one pass: O(n) time, O(h) recursion-stack space.
*/

class LowestCommonAncestorOfABinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode lowestCommonAncestor(TreeNode root, TreeNode p, TreeNode q) {
        // Base case: hit the bottom, or found one of the targets.
        if (root == null || root == p || root == q) return root;

        TreeNode left = lowestCommonAncestor(root.left, p, q);   // search left subtree
        TreeNode right = lowestCommonAncestor(root.right, p, q); // search right subtree

        // p and q split across both subtrees -> current node is the LCA.
        if (left != null && right != null) return root;

        // Otherwise, both (or one) target(s) lie on a single side; bubble it up.
        return left != null ? left : right;
    }

    public static void main(String[] args) {
        LowestCommonAncestorOfABinaryTree sol = new LowestCommonAncestorOfABinaryTree();

        // Build [3,5,1,6,2,0,8,null,null,7,4]
        TreeNode n3 = new TreeNode(3), n5 = new TreeNode(5), n1 = new TreeNode(1);
        TreeNode n6 = new TreeNode(6), n2 = new TreeNode(2), n0 = new TreeNode(0), n8 = new TreeNode(8);
        TreeNode n7 = new TreeNode(7), n4 = new TreeNode(4);
        n3.left = n5; n3.right = n1;
        n5.left = n6; n5.right = n2;
        n2.left = n7; n2.right = n4;
        n1.left = n0; n1.right = n8;

        System.out.println("LCA(5,1) = " + sol.lowestCommonAncestor(n3, n5, n1).val); // 3
        System.out.println("LCA(5,4) = " + sol.lowestCommonAncestor(n3, n5, n4).val); // 5 (5 is ancestor of 4)
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Compare by reference (root == p), not by value, in general LCA. The "node is a
   descendant of itself" rule is why returning root on a match works. Both p and q are guaranteed
   present, so no extra existence check is needed for this variant. */
