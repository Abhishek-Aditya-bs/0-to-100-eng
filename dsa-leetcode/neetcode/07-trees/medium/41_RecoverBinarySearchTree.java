/*
Problem 41: Recover Binary Search Tree  [Trees | Medium]
LeetCode: 99 - https://leetcode.com/problems/recover-binary-search-tree/

--- PROBLEM STATEMENT ---
You are given the root of a Binary Search Tree (BST) where the values of EXACTLY two
nodes have been swapped by mistake. Recover the tree without changing its structure.
Constraints: number of nodes in [2, 1000]; -2^31 <= Node.val <= 2^31 - 1.
Example:
  Input:  [1,3,null,null,2]   (3 and 1 are swapped)
          1
           \
            3
           /
          2
  Output: [3,1,null,null,2]   (a valid BST after swapping 1 and 3 back)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Do an in-order traversal and dump all node values into a list. A correct BST yields a
strictly sorted in-order sequence, so I'd sort a copy of that list, compare element by
element with the original, and find the two positions that differ. Then walk the tree
again writing the sorted values back into the nodes in in-order order. That fixes it but
uses O(n) extra space for the value array and an extra sort O(n log n).

--- OPTIMAL (how I'd explain it in an interview) ---
In-order traversal of a BST must be strictly increasing. Two swapped nodes create one or
two "descents" (prev.val > curr.val). The FIRST violation: record first = prev. The LAST
violation: record second = curr. If the two swapped nodes are adjacent in-order there is
only one descent (first=prev, second=curr at the same spot). At the end just swap the
values of first and second. I can do this in O(1) extra space using Morris traversal, but
an iterative/recursive in-order with two pointers (first, second, prev) is the clean
interview answer using O(h) stack space.
*/

class RecoverBinarySearchTree {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    // Pointers shared across the recursive in-order walk.
    private TreeNode first, second, prev;

    public void recoverTree(TreeNode root) {
        first = second = prev = null;
        inorder(root);             // find the two misplaced nodes
        if (first != null && second != null) {
            int t = first.val;     // swap their values back
            first.val = second.val;
            second.val = t;
        }
    }

    private void inorder(TreeNode node) {
        if (node == null) return;
        inorder(node.left);                       // visit left subtree
        if (prev != null && prev.val > node.val) {// a descent = violation
            if (first == null) first = prev;      // first violation -> larger node
            second = node;                        // always update second -> smaller node
        }
        prev = node;                              // advance the previous pointer
        inorder(node.right);                      // visit right subtree
    }

    // Helper to print in-order so we can verify the result is sorted.
    private static void printInorder(TreeNode n, StringBuilder sb) {
        if (n == null) return;
        printInorder(n.left, sb);
        sb.append(n.val).append(' ');
        printInorder(n.right, sb);
    }

    public static void main(String[] args) {
        RecoverBinarySearchTree s = new RecoverBinarySearchTree();

        // Build [1,3,null,null,2]: 1->right 3->left 2  (1 and 3 swapped)
        TreeNode root = new TreeNode(1);
        root.right = new TreeNode(3);
        root.right.left = new TreeNode(2);
        s.recoverTree(root);
        StringBuilder sb = new StringBuilder();
        printInorder(root, sb);
        System.out.println("In-order after recover (should be sorted): " + sb.toString().trim());

        // Build [3,1,4,null,null,2] -> swapped 2 and 3 (non-adjacent case)
        TreeNode r2 = new TreeNode(3);
        r2.left = new TreeNode(1);
        r2.right = new TreeNode(4);
        r2.right.left = new TreeNode(2);
        s.recoverTree(r2);
        StringBuilder sb2 = new StringBuilder();
        printInorder(r2, sb2);
        System.out.println("In-order after recover (should be sorted): " + sb2.toString().trim());
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack (O(1) with Morris).
   TIPS/GOTCHAS: Set first only once (the larger node), but keep updating second every
   violation so the adjacent-swap single-descent case still works. */
