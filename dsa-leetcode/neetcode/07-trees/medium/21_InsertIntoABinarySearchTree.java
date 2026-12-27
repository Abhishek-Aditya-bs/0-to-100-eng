/*
Problem 21: Insert into a Binary Search Tree  [Trees | Medium]
LeetCode: 701 - https://leetcode.com/problems/insert-into-a-binary-search-tree/

--- PROBLEM STATEMENT ---
You are given the root node of a binary search tree (BST) and a value to insert.
Return the root node of the BST after the insertion. It is guaranteed that the new
value does not exist in the original BST. The input value is guaranteed to NOT exist
in the tree. Any valid BST insertion is accepted (multiple answers possible).
Constraints: number of nodes in [0, 10^4]; -10^8 <= Node.val, val <= 10^8;
all values are unique.
Example:
  Input: root = [4,2,7,1,3], val = 5
  Output: [4,2,7,1,3,5]   (5 inserted as left child of 7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to collect all node values via an in-order traversal, append the new
value, sort the list, and rebuild a balanced BST from scratch. That ignores the BST
property we already have and costs O(n) time plus O(n) space for the array, and the
rebuild changes the existing tree shape entirely. It is correct but wasteful because
insertion in a BST should only touch one root-to-leaf path, not the whole structure.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: a new value in a BST always lands at a leaf position, and the path to
it is fully determined by comparisons. Walk down from the root: if val is smaller go
left, if larger go right, until you hit a null child slot — that null is exactly where
the new node belongs. Create the node there and return the (unchanged) root. This runs
in O(h) time where h is the tree height (O(log n) balanced, O(n) skewed). I'll use an
iterative walk to keep space O(1).
*/

class InsertIntoABinarySearchTree {

    // Standard BST node
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode insertIntoBST(TreeNode root, int val) {
        // Empty tree: the new node becomes the root
        if (root == null) return new TreeNode(val);

        TreeNode cur = root;
        while (true) {
            if (val < cur.val) {
                // Go left; if no left child, this slot is the insertion point
                if (cur.left == null) { cur.left = new TreeNode(val); break; }
                cur = cur.left;
            } else {
                // Go right; if no right child, insert here (val is guaranteed unique)
                if (cur.right == null) { cur.right = new TreeNode(val); break; }
                cur = cur.right;
            }
        }
        return root; // root reference never changes for a non-empty tree
    }

    // In-order traversal to verify BST ordering (should print sorted)
    private static void inorder(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        inorder(node.left, sb);
        sb.append(node.val).append(' ');
        inorder(node.right, sb);
    }

    public static void main(String[] args) {
        InsertIntoABinarySearchTree sol = new InsertIntoABinarySearchTree();

        // Build [4,2,7,1,3]
        TreeNode root = new TreeNode(4);
        root.left = new TreeNode(2);
        root.right = new TreeNode(7);
        root.left.left = new TreeNode(1);
        root.left.right = new TreeNode(3);

        root = sol.insertIntoBST(root, 5);
        StringBuilder sb = new StringBuilder();
        inorder(root, sb);
        System.out.println("Inorder after insert 5: " + sb.toString().trim()); // 1 2 3 4 5 7

        // Insert into empty tree
        TreeNode r2 = sol.insertIntoBST(null, 10);
        System.out.println("Empty-tree insert root: " + r2.val); // 10
    }
}

/* COMPLEXITY: Time O(h) (O(log n) balanced, O(n) skewed), Space O(1) iterative.
   TIPS/GOTCHAS: New value always becomes a leaf; only the path to it is traversed.
   Handle the null-root case separately and remember to return the original root. */
