/*
Problem 20: Lowest Common Ancestor of a Binary Search Tree  [Trees | Medium]
LeetCode: 235 - https://leetcode.com/problems/lowest-common-ancestor-of-a-binary-search-tree/

--- PROBLEM STATEMENT ---
Given a binary SEARCH tree (BST) and two nodes p and q in it, find their lowest common ancestor (LCA).
The LCA is the lowest node that has both p and q as descendants (a node may be a descendant of itself).
BST property: for any node, all left-subtree values are smaller and all right-subtree values are larger.

Constraints:
  - Number of nodes is in [2, 10^5]; all values unique; p != q; both p and q exist in the BST.

Example:
  Input:  root = [6,2,8,0,4,7,9,null,null,3,5], p = 2, q = 8
  Output: 6
  Explanation: 2 < 6 < 8, so p and q sit on opposite sides of 6 -> 6 is the split point / LCA.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Ignore the BST ordering and treat it like a general binary tree: post-order DFS that returns a node
if it equals p or q, and returns the current node when both sides come back non-null. This works in
O(n) time and O(h) stack but wastes the sorted structure of the BST.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the BST ordering to walk down from the root in one direction only. If both p and q are greater
than the current node, the LCA must be in the right subtree; if both are smaller, go left. The moment
they diverge (one <= node <= other, i.e. the current node sits between them, inclusive), the current
node is the split point and hence the LCA. This is O(h) time and O(1) space (iterative).
*/

class LowestCommonAncestorOfABinarySearchTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode lowestCommonAncestor(TreeNode root, TreeNode p, TreeNode q) {
        TreeNode cur = root;
        while (cur != null) {
            if (p.val > cur.val && q.val > cur.val) {
                cur = cur.right;        // both targets are larger -> go right
            } else if (p.val < cur.val && q.val < cur.val) {
                cur = cur.left;         // both targets are smaller -> go left
            } else {
                return cur;             // they split here (or one equals cur) -> this is the LCA
            }
        }
        return null; // unreachable for valid input
    }

    public static void main(String[] args) {
        LowestCommonAncestorOfABinarySearchTree sol = new LowestCommonAncestorOfABinarySearchTree();

        // Build BST [6,2,8,0,4,7,9,null,null,3,5]
        TreeNode n6 = new TreeNode(6), n2 = new TreeNode(2), n8 = new TreeNode(8);
        TreeNode n0 = new TreeNode(0), n4 = new TreeNode(4), n7 = new TreeNode(7), n9 = new TreeNode(9);
        TreeNode n3 = new TreeNode(3), n5 = new TreeNode(5);
        n6.left = n2; n6.right = n8;
        n2.left = n0; n2.right = n4;
        n4.left = n3; n4.right = n5;
        n8.left = n7; n8.right = n9;

        System.out.println("LCA(2,8) = " + sol.lowestCommonAncestor(n6, n2, n8).val); // 6
        System.out.println("LCA(2,4) = " + sol.lowestCommonAncestor(n6, n2, n4).val); // 2 (2 is ancestor of 4)
        System.out.println("LCA(3,5) = " + sol.lowestCommonAncestor(n6, n3, n5).val); // 4
    }
}

/* COMPLEXITY: Time O(h) (h = height; O(log n) balanced, O(n) skewed), Space O(1) iterative.
   TIPS/GOTCHAS: Leverage the BST ordering — never explore both subtrees. The split happens when the
   current node value lies between p and q (inclusive of equality, since a node can be its own ancestor). */
