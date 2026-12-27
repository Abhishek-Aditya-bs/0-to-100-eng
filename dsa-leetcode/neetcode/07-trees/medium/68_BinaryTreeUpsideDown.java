/*
Problem 68: Binary Tree Upside Down  [Trees | Medium]
LeetCode: 156 - https://leetcode.com/problems/binary-tree-upside-down/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree where every right node is either a leaf with a sibling
(a left child sharing the same parent) or is empty, turn the tree upside down and return
the new root. The transformation, applied level by level along the left spine, is:
  - the original left child becomes the new root,
  - the original root becomes its right child,
  - the original right child becomes its left child.

Constraints:
 - Number of nodes is in [0, 10]. Every right node has a sibling (a left child of the
   same parent) and every right node has no children of its own.

Example:
  Input:  [1,2,3,4,5]          Output: [4,5,2,null,null,3,1]
        1                              4
       / \                           / \
      2   3            ===>          5   2
     / \                                / \
    4   5                              3   1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could collect the left spine and the right children into arrays via a downward walk,
then rebuild a brand-new tree from the bottom up using those saved references. That is
O(N) time but uses O(N) auxiliary space and rebuilds nodes you already have, which is more
work and more error-prone than rewiring the existing pointers directly.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk down the left spine while rewiring pointers in place. Keep `curr`, its `parent`, and
the `parentRight` sibling. At each node: save the current left and right children, then set
curr.left = parentRight and curr.right = parent (this performs the flip), and advance:
parent = curr, parentRight = the saved right, curr = the saved left. When curr becomes null,
the previous node (the deepest-left node) is the new root. O(N) time, O(1) extra space; a
clean recursive version (recurse to the leftmost node, rewire on the way back) also works.
*/

class BinaryTreeUpsideDown {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    // Iterative in-place rewiring along the left spine. O(1) space.
    public TreeNode upsideDownBinaryTree(TreeNode root) {
        TreeNode curr = root;
        TreeNode parent = null;       // node that should become curr's right child
        TreeNode parentRight = null;  // node that should become curr's left child

        while (curr != null) {
            TreeNode nextLeft = curr.left;   // descend along the left spine next
            TreeNode currRight = curr.right; // save before overwriting

            // Flip: old right sibling becomes left, old parent becomes right.
            curr.left = parentRight;
            curr.right = parent;

            // Advance one level down the original left spine.
            parent = curr;
            parentRight = currRight;
            curr = nextLeft;
        }
        // `parent` now holds the deepest-left node = the new root.
        return parent;
    }

    public static void main(String[] args) {
        BinaryTreeUpsideDown sol = new BinaryTreeUpsideDown();

        // Build:      1
        //            / \
        //           2   3
        //          / \
        //         4   5
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.left.right = new TreeNode(5);

        TreeNode newRoot = sol.upsideDownBinaryTree(root);

        // Expected new tree:   4
        //                     / \
        //                    5   2
        //                       / \
        //                      3   1
        System.out.println("new root = " + newRoot.val);                 // 4
        System.out.println("root.left = " + newRoot.left.val);           // 5
        System.out.println("root.right = " + newRoot.right.val);         // 2
        System.out.println("root.right.left = " + newRoot.right.left.val);   // 3
        System.out.println("root.right.right = " + newRoot.right.right.val); // 1
    }
}

/* COMPLEXITY: Time O(N) (single walk down the left spine), Space O(1) iterative.
   TIPS/GOTCHAS: Save curr.left and curr.right BEFORE overwriting them or you'll lose the
   path. The new root is the original leftmost node. Handle null root (returns null). The
   problem guarantees right nodes are childless leaves, so only the left spine needs walking. */
