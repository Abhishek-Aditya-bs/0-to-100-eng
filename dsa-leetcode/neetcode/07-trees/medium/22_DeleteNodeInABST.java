/*
Problem 22: Delete Node in a BST  [Trees | Medium]
LeetCode: 450 - https://leetcode.com/problems/delete-node-in-a-bst/

--- PROBLEM STATEMENT ---
Given a root node reference of a BST and a key, delete the node with the given key in
the BST. Return the (possibly new) root reference of the modified BST. The deletion can
be divided into two stages: search for the node to remove; if found, delete it while
keeping the BST property intact.
Constraints: number of nodes in [0, 10^4]; -10^5 <= Node.val <= 10^5; values unique;
-10^5 <= key <= 10^5.
Example:
  Input: root = [5,3,6,2,4,null,7], key = 3
  Output: [5,4,6,2,null,null,7]  (one valid answer; node 3 replaced by its successor 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest correct approach: do an in-order traversal to dump all values except the
key into a sorted list, then rebuild a BST from scratch. This is O(n) time and O(n)
space and discards the existing structure entirely, rebuilding even untouched subtrees.
It works but is overkill — a BST deletion should only restructure the small neighborhood
around the deleted node.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse down using BST comparisons to locate the node. Once found there are three cases:
(1) leaf or single child — return the non-null child (or null) to splice it out; (2) two
children — find the in-order successor (smallest node in the right subtree), copy its
value into the current node, then recursively delete that successor from the right
subtree (the successor has at most one child, reducing to an easy case). This touches
only one root-to-leaf path, giving O(h) time.
*/

class DeleteNodeInABST {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode deleteNode(TreeNode root, int key) {
        if (root == null) return null;

        if (key < root.val) {
            // Key is in the left subtree
            root.left = deleteNode(root.left, key);
        } else if (key > root.val) {
            // Key is in the right subtree
            root.right = deleteNode(root.right, key);
        } else {
            // Found the node to delete
            if (root.left == null) return root.right;  // 0 or right-only child
            if (root.right == null) return root.left;  // left-only child

            // Two children: find in-order successor (min of right subtree)
            TreeNode succ = root.right;
            while (succ.left != null) succ = succ.left;
            root.val = succ.val;                         // copy successor value up
            root.right = deleteNode(root.right, succ.val); // delete the successor node
        }
        return root;
    }

    private static void inorder(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        inorder(node.left, sb);
        sb.append(node.val).append(' ');
        inorder(node.right, sb);
    }

    public static void main(String[] args) {
        DeleteNodeInABST sol = new DeleteNodeInABST();

        // Build [5,3,6,2,4,null,7]
        TreeNode root = new TreeNode(5);
        root.left = new TreeNode(3);
        root.right = new TreeNode(6);
        root.left.left = new TreeNode(2);
        root.left.right = new TreeNode(4);
        root.right.right = new TreeNode(7);

        root = sol.deleteNode(root, 3);
        StringBuilder sb = new StringBuilder();
        inorder(root, sb);
        System.out.println("Inorder after delete 3: " + sb.toString().trim()); // 2 4 5 6 7

        root = sol.deleteNode(root, 5); // delete root with two children
        sb.setLength(0);
        inorder(root, sb);
        System.out.println("Inorder after delete 5: " + sb.toString().trim()); // 2 4 6 7
    }
}

/* COMPLEXITY: Time O(h) (O(log n) balanced, O(n) skewed), Space O(h) recursion stack.
   TIPS/GOTCHAS: The tricky case is two children — copy in-order successor value, then
   recursively delete the successor (not the original) from the right subtree. */
