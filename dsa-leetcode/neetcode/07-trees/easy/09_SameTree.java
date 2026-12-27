/*
Problem 09: Same Tree  [Trees | Easy]
LeetCode: 100 - https://leetcode.com/problems/same-tree/

--- PROBLEM STATEMENT ---
Given the roots of two binary trees p and q, return true if they are the SAME: structurally identical
and with every corresponding node holding the same value.
Constraints: number of nodes in [0, 100]; node values in [-10^4, 10^4].

Example:
  Input:  p = [1, 2, 3], q = [1, 2, 3]
  Output: true
  (p = [1,2], q = [1,null,2] would be false — different structure)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One naive idea is to serialize each tree (e.g., preorder with explicit nulls) into a string or list and
compare the two serializations for equality. That works in O(n) time but uses O(n) extra space for the
serialized forms and is clunkier to reason about regarding null markers. A direct structural comparison
avoids building those intermediate representations.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse on both trees in lockstep. Base cases: if both nodes are null they match (true); if exactly one
is null, or values differ, they don't match (false). Otherwise return true only if the current values
are equal AND the left subtrees match AND the right subtrees match. Each pair of corresponding nodes is
compared once, giving O(n) time (n = nodes in the smaller tree) and O(h) recursion-stack space.
*/

class SameTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean isSameTree(TreeNode p, TreeNode q) {
        // Both empty at this position -> trivially identical here.
        if (p == null && q == null) return true;
        // Exactly one empty, or values differ -> mismatch.
        if (p == null || q == null || p.val != q.val) return false;
        // Values match; recurse so both left AND both right subtrees must also match.
        return isSameTree(p.left, q.left) && isSameTree(p.right, q.right);
    }

    public static void main(String[] args) {
        SameTree sol = new SameTree();

        // p = [1, 2, 3], q = [1, 2, 3]  -> same.
        TreeNode p = new TreeNode(1);
        p.left = new TreeNode(2);
        p.right = new TreeNode(3);
        TreeNode q = new TreeNode(1);
        q.left = new TreeNode(2);
        q.right = new TreeNode(3);
        System.out.println(sol.isSameTree(p, q)); // expected true

        // a = [1, 2], b = [1, null, 2] -> different structure.
        TreeNode a = new TreeNode(1);
        a.left = new TreeNode(2);
        TreeNode b = new TreeNode(1);
        b.right = new TreeNode(2);
        System.out.println(sol.isSameTree(a, b)); // expected false
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Check the BOTH-null and EXACTLY-one-null cases before dereferencing .val to avoid NPE. */
