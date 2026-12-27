/*
Problem 19: Symmetric Tree  [Trees | Easy]
LeetCode: 101 - https://leetcode.com/problems/symmetric-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, check whether it is a mirror of itself, i.e.
symmetric around its center.
Constraints: number of nodes in [1, 1000]; -100 <= Node.val <= 100.
Example:
  Input:  root = [1,2,2,3,4,4,3]
  Output: true
  (the left subtree [2,3,4] mirrors the right subtree [2,4,3])
  Counter-example: [1,2,2,null,3,null,3] -> false.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One approach is to build the mirror image of the tree (swap every node's left and
right children into a new tree) and then check whether the original and the
mirrored tree are structurally identical with equal values. This works but
allocates a whole second tree (O(N) extra space) and does two full passes. We can
decide symmetry directly without constructing anything.

--- OPTIMAL (how I'd explain it in an interview) ---
Symmetry means the left and right subtrees are mirror images of each other. Define
a helper isMirror(a, b): if both are null -> true; if exactly one is null or their
values differ -> false; otherwise recurse comparing a.left with b.right AND
a.right with b.left (the cross-pairing is what enforces the mirror). Call it on
root.left and root.right. One pass, O(N) time, O(H) stack. (A BFS variant pushes
nodes in mirrored pairs into a queue for the same check iteratively.)
*/

class SymmetricTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public boolean isSymmetric(TreeNode root) {
        if (root == null) return true;                  // empty tree is trivially symmetric
        return isMirror(root.left, root.right);         // compare the two halves
    }

    private boolean isMirror(TreeNode a, TreeNode b) {
        if (a == null && b == null) return true;        // both empty -> mirrored
        if (a == null || b == null) return false;       // exactly one empty -> not mirrored
        if (a.val != b.val) return false;               // values must match at mirror positions
        // cross-compare: a's left mirrors b's right, a's right mirrors b's left
        return isMirror(a.left, b.right) && isMirror(a.right, b.left);
    }

    public static void main(String[] args) {
        SymmetricTree sol = new SymmetricTree();

        // [1,2,2,3,4,4,3] -> symmetric
        TreeNode sym = new TreeNode(1,
                new TreeNode(2, new TreeNode(3), new TreeNode(4)),
                new TreeNode(2, new TreeNode(4), new TreeNode(3)));
        System.out.println(sol.isSymmetric(sym)); // true

        // [1,2,2,null,3,null,3] -> not symmetric
        TreeNode notSym = new TreeNode(1,
                new TreeNode(2, null, new TreeNode(3)),
                new TreeNode(2, null, new TreeNode(3)));
        System.out.println(sol.isSymmetric(notSym)); // false
    }
}

/* COMPLEXITY: Time O(N) each node compared once; Space O(H) recursion stack.
   TIPS/GOTCHAS: The key is the CROSS pairing (a.left vs b.right, a.right vs
   b.left) — comparing same-side children checks equality, not mirror symmetry.
   Handle the "exactly one null" case before dereferencing .val. */
