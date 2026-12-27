/*
Problem 53: Trim a Binary Search Tree  [Trees | Medium]
LeetCode: 669 - https://leetcode.com/problems/trim-a-binary-search-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary search tree and the boundaries low and high, trim the tree so
that all its elements lie in [low, high]. Trimming should not change the relative
structure of the remaining elements (the result remains a valid BST). Return the root of
the trimmed BST. The result may be reached by multiple valid answers but the structure
of remaining nodes is uniquely determined.
Constraints: nodes in [1, 1e4]; 0 <= Node.val, low, high <= 1e4; all values distinct.

Example:
  Input: root = [3,0,4,null,2,null,null,1], low = 1, high = 3
  Output: [3,2,null,1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could collect all in-range values via an in-order traversal into a sorted list, then
rebuild a balanced BST from them. That preserves the set of values but NOT the original
structure, which the problem requires, so it is actually incorrect for this problem. A
"do everything" approach also wastes O(n) extra space rebuilding the tree. The right
framing is to prune in place using BST ordering rather than collect-and-rebuild.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse using the BST property. If the current node's value is below low, the entire left
subtree is also below low, so discard the node and return the trimmed RIGHT subtree. If
above high, discard and return the trimmed LEFT subtree. Otherwise the node stays: trim
its left and right children recursively and reattach them. This visits each node once and
preserves structure. O(n) time, O(h) recursion stack.
*/

class TrimABinarySearchTree {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode trimBST(TreeNode root, int low, int high) {
        if (root == null) return null;

        if (root.val < low) {
            // node and its whole left subtree are too small -> keep only trimmed right side
            return trimBST(root.right, low, high);
        }
        if (root.val > high) {
            // node and its whole right subtree are too large -> keep only trimmed left side
            return trimBST(root.left, low, high);
        }
        // node is in range: trim both children and reattach
        root.left = trimBST(root.left, low, high);
        root.right = trimBST(root.right, low, high);
        return root;
    }

    // helper: in-order print to show the kept values in sorted order
    private void inorder(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        inorder(node.left, sb);
        sb.append(node.val).append(' ');
        inorder(node.right, sb);
    }

    public static void main(String[] args) {
        TrimABinarySearchTree sol = new TrimABinarySearchTree();
        // Build: [3,0,4,null,2,null,null,1]
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(0);
        root.right = new TreeNode(4);
        root.left.right = new TreeNode(2);
        root.left.right.left = new TreeNode(1);

        TreeNode trimmed = sol.trimBST(root, 1, 3);
        StringBuilder sb = new StringBuilder();
        sol.inorder(trimmed, sb);
        System.out.println("In-order of trimmed BST: " + sb.toString().trim()); // 1 2 3
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion (O(n) worst case for a skewed tree).
   TIPS/GOTCHAS: Use BST ordering to drop whole subtrees; do NOT collect-and-rebuild (loses structure). */
