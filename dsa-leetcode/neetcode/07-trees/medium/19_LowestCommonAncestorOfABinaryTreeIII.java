/*
Problem 19: Lowest Common Ancestor of a Binary Tree III  [Trees | Medium]
LeetCode: 1650 - https://leetcode.com/problems/lowest-common-ancestor-of-a-binary-tree-iii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given two nodes p and q of a binary tree, return their lowest common ancestor (LCA). Unlike the
standard variant, you are NOT given the root; instead, EACH node has a 'parent' pointer (the root's
parent is null). Each node also has 'val', 'left', and 'right'. The LCA is the lowest node that has
both p and q as descendants (a node may be a descendant of itself).

Constraints:
  - Number of nodes is in [2, 10^5]; values unique; p != q; both exist in the tree.

Example:
  Input:  tree [3,5,1,6,2,0,8,null,null,7,4], p = 5, q = 1
  Output: 3   (return the actual Node, whose val is 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Walk up from p following parent pointers, storing every ancestor (including p) in a HashSet. Then
walk up from q; the first node already in the set is the LCA. This is correct and O(h) time but
uses O(h) extra space for the set.

--- OPTIMAL (how I'd explain it in an interview) ---
This is exactly the "intersection of two linked lists" trick. Use two walkers a=p and b=q, each
climbing via parent pointers. When a walker reaches null, redirect it to the OTHER node's start.
After at most two passes they meet at the LCA (or both hit null simultaneously if disjoint). Because
each walker traverses depth(p)+depth(q) steps, they sync up at the first shared ancestor. O(h) time
and O(1) extra space.
*/

class LowestCommonAncestorOfABinaryTreeIII {

    static class Node {
        int val;
        Node left, right, parent;
        Node(int val) { this.val = val; }
    }

    public Node lowestCommonAncestor(Node p, Node q) {
        Node a = p, b = q;
        // Each pointer walks up; on hitting null it switches to the other start.
        // They travel equal total distance (dp + dq), so they align at the LCA.
        while (a != b) {
            a = (a == null) ? q : a.parent;
            b = (b == null) ? p : b.parent;
        }
        return a; // meeting point is the LCA (could be null only if no common ancestor)
    }

    public static void main(String[] args) {
        LowestCommonAncestorOfABinaryTreeIII sol = new LowestCommonAncestorOfABinaryTreeIII();

        // Build [3,5,1,6,2,0,8,null,null,7,4] with parent pointers.
        Node n3 = new Node(3), n5 = new Node(5), n1 = new Node(1);
        Node n6 = new Node(6), n2 = new Node(2), n0 = new Node(0), n8 = new Node(8);
        Node n7 = new Node(7), n4 = new Node(4);
        link(n3, n5, n1);
        link(n5, n6, n2);
        link(n2, n7, n4);
        link(n1, n0, n8);

        System.out.println("LCA(5,1) = " + sol.lowestCommonAncestor(n5, n1).val); // 3
        System.out.println("LCA(7,4) = " + sol.lowestCommonAncestor(n7, n4).val); // 2
        System.out.println("LCA(5,4) = " + sol.lowestCommonAncestor(n5, n4).val); // 5
    }

    // Helper to wire children + parent pointers.
    private static void link(Node parent, Node left, Node right) {
        parent.left = left; parent.right = right;
        if (left != null) left.parent = parent;
        if (right != null) right.parent = parent;
    }
}

/* COMPLEXITY: Time O(h) (h = tree height), Space O(1) extra.
   TIPS/GOTCHAS: The two-pointer "switch lists at null" trick guarantees both walkers travel the
   same total distance, so they meet at the LCA. The loop terminates even with no common ancestor
   (both become null at the same time). No root needed — parent pointers do the work. */
