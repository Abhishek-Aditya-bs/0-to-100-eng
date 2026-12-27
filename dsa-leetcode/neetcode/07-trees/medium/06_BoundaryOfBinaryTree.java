/*
Problem 06: Boundary of Binary Tree  [Trees | Medium]
LeetCode: 545 - https://leetcode.com/problems/boundary-of-binary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the values of its boundary in ANTI-CLOCKWISE
order starting from the root. The boundary consists of, concatenated without duplicates:
  1. the root,
  2. the LEFT boundary (excluding leaves) top-to-bottom,
  3. all LEAVES left-to-right,
  4. the RIGHT boundary (excluding leaves) bottom-to-top.
Left boundary: path from root going down preferring left child (if no left child, take
right) until a leaf; the leaf itself is excluded (it's covered by the leaves pass).
Right boundary: symmetric, preferring right child. The root is not part of left/right
boundary lists. If the root has no children, it is the only boundary element.

Constraints:
- Number of nodes is in range [1, 10^4].
- -1000 <= Node.val <= 1000.

Example:
  Input:  the tree built in main():
                 1
               /   \
              2     3
             / \   /
            4   5 6
               / \  \
              7   8  9
                     \
                     10
  Output: [1,2,4,7,8,10,9,6,3]
  (root=1; left boundary excl leaves=[2]; leaves L->R=[4,7,8,10]; right boundary
   from 3->6->9 collected then reversed bottom-to-top, leaf 10 excluded = [9,6,3].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive way computes the three pieces with three separate full traversals and then stitches
them together, deduplicating by scanning for overlaps (the bottom-left and bottom-right
leaves can appear in both a boundary list and the leaves list). The dedup and multiple passes
are awkward and error-prone, though still O(N) time and O(N) space. The difficulty is purely
about correctly avoiding double-counting corner leaves, not about asymptotic cost.

--- OPTIMAL (how I'd explain it in an interview) ---
The clean strategy is three targeted passes that are constructed to never overlap. First add
the root (if it has children). Second, walk the left boundary iteratively from root.left
downward, adding only NON-leaf nodes. Third, a single DFS collects leaves left-to-right.
Fourth, walk the right boundary from root.right downward collecting non-leaf nodes into a
stack, then pop them so they come out bottom-to-top. Excluding leaves from the boundary walks
is exactly what prevents duplicates. This is O(N) time and O(N) space.
*/

import java.util.*;

class BoundaryOfBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<Integer> boundaryOfBinaryTree(TreeNode root) {
        List<Integer> res = new ArrayList<>();
        if (root == null) return res;

        // root is always first in anti-clockwise order
        res.add(root.val);

        // a single-node tree: root is the entire boundary
        if (root.left == null && root.right == null) return res;

        // 1) LEFT boundary (top->bottom), excluding leaves
        TreeNode cur = root.left;
        while (cur != null) {
            if (!isLeaf(cur)) res.add(cur.val);            // skip leaves (added in leaf pass)
            cur = (cur.left != null) ? cur.left : cur.right; // prefer left, else right
        }

        // 2) all LEAVES left-to-right (DFS preorder naturally gives L->R)
        addLeaves(root, res);

        // 3) RIGHT boundary (top->bottom) collected, then reversed to bottom->top
        Deque<Integer> stack = new ArrayDeque<>();
        cur = root.right;
        while (cur != null) {
            if (!isLeaf(cur)) stack.push(cur.val);           // skip leaves
            cur = (cur.right != null) ? cur.right : cur.left; // prefer right, else left
        }
        while (!stack.isEmpty()) res.add(stack.pop());        // bottom-to-top

        return res;
    }

    private boolean isLeaf(TreeNode n) {
        return n.left == null && n.right == null;
    }

    // collect leaf values in left-to-right order
    private void addLeaves(TreeNode node, List<Integer> res) {
        if (node == null) return;
        if (isLeaf(node)) { res.add(node.val); return; }
        addLeaves(node.left, res);
        addLeaves(node.right, res);
    }

    public static void main(String[] args) {
        BoundaryOfBinaryTree sol = new BoundaryOfBinaryTree();

        //              1
        //            /   \
        //           2     3
        //          / \   /
        //         4   5 6
        //            / \  \
        //           7   8  9
        //                   \
        //                   10
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.left.right = new TreeNode(5);
        root.right.left = new TreeNode(6);
        root.left.right.left = new TreeNode(7);
        root.left.right.right = new TreeNode(8);
        root.right.left.right = new TreeNode(9);
        root.right.left.right.right = new TreeNode(10);

        System.out.println(sol.boundaryOfBinaryTree(root)); // [1, 2, 4, 7, 8, 10, 9, 6, 3]

        System.out.println(sol.boundaryOfBinaryTree(new TreeNode(99))); // [99]
    }
}

/* COMPLEXITY: Time O(N), Space O(N) (output + stack/recursion).
   TIPS/GOTCHAS: Excluding leaves from left/right boundary walks is what avoids the
   double-counting of corner leaves. Single-node tree must return just [root] (no boundary walk). */
