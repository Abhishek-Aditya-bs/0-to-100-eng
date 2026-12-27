/*
Problem 15: Leaf-Similar Trees  [Trees | Easy]
LeetCode: 872 - https://leetcode.com/problems/leaf-similar-trees/

--- PROBLEM STATEMENT ---
Consider all the leaves of a binary tree, from left to right; the sequence of
those leaf values is the tree's "leaf value sequence". Two binary trees are
leaf-similar if their leaf value sequences are the same. Given the roots of two
trees root1 and root2, return true if and only if they are leaf-similar.
Constraints: number of nodes in each tree is in [1, 200]; 0 <= Node.val <= 200.
Example:
  Input:  root1 = [3,5,1,6,2,9,8,null,null,7,4], root2 = [3,5,1,6,7,4,2,null,null,null,null,null,null,9,8]
  Output: true   (both leaf sequences are [6,7,4,9,8])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach is essentially also the intended one: collect each
tree's leaf sequence and compare. A "brute" variant might re-walk a tree
repeatedly or compare leaves by repeatedly scanning, but there's no cheaper way
than reading every node once to find the leaves. So the naive bound is O(N1+N2)
time and O(N1+N2) space to hold both sequences.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a DFS (preorder works) on each tree, appending a node's value to a list only
when it's a leaf (no left and no right child). The left-to-right DFS order
naturally produces the leaves in the required order. Then compare the two lists
for exact equality (values and length). One pass per tree, O(N1+N2) time. (For
huge trees you could compare lazily with two iterators to early-exit on the first
mismatch and use O(H) space, but list-compare is clear and within constraints.)
*/

import java.util.ArrayList;
import java.util.List;

class LeafSimilarTrees {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public boolean leafSimilar(TreeNode root1, TreeNode root2) {
        List<Integer> leaves1 = new ArrayList<>();
        List<Integer> leaves2 = new ArrayList<>();
        collectLeaves(root1, leaves1);   // gather leaves of tree1 left-to-right
        collectLeaves(root2, leaves2);   // gather leaves of tree2 left-to-right
        return leaves1.equals(leaves2);  // List.equals checks order + values + size
    }

    private void collectLeaves(TreeNode node, List<Integer> out) {
        if (node == null) return;                        // nothing to add
        if (node.left == null && node.right == null) {   // leaf detected
            out.add(node.val);
            return;
        }
        collectLeaves(node.left, out);   // explore left first (preserves left-to-right order)
        collectLeaves(node.right, out);  // then right
    }

    public static void main(String[] args) {
        LeafSimilarTrees sol = new LeafSimilarTrees();

        // root1 leaves: [6,7,4,9,8]
        TreeNode root1 = new TreeNode(3,
                new TreeNode(5, new TreeNode(6), new TreeNode(2, new TreeNode(7), new TreeNode(4))),
                new TreeNode(1, new TreeNode(9), new TreeNode(8)));
        // root2 leaves: [6,7,4,9,8]
        TreeNode root2 = new TreeNode(3,
                new TreeNode(5, new TreeNode(6), new TreeNode(7)),
                new TreeNode(1, new TreeNode(4), new TreeNode(2, new TreeNode(9), new TreeNode(8))));

        System.out.println(sol.leafSimilar(root1, root2)); // true

        TreeNode a = new TreeNode(1, new TreeNode(2), new TreeNode(3));
        TreeNode b = new TreeNode(1, new TreeNode(3), new TreeNode(2));
        System.out.println(sol.leafSimilar(a, b)); // false ([2,3] vs [3,2])
    }
}

/* COMPLEXITY: Time O(N1+N2) visiting all nodes; Space O(N1+N2) for leaf lists
   (plus O(H) recursion).
   TIPS/GOTCHAS: A single-node tree's only node is itself a leaf. Order matters —
   [2,3] and [3,2] are NOT leaf-similar even though they share the same values. */
