/*
Problem 60: Delete Leaves With a Given Value  [Trees | Medium]
LeetCode: 1325 - https://leetcode.com/problems/delete-leaves-with-a-given-value/

--- PROBLEM STATEMENT ---
Given a binary tree root and an integer target, delete all the LEAF nodes with value
equal to target. Note that once you delete a leaf node with value target, if its parent
node becomes a leaf node and has the value target, it should also be deleted (you need
to continue doing that until you cannot). Return the modified tree.
Constraints: nodes in [1, 3000]; 1 <= Node.val, target <= 1000.

Example:
  Input: root = [1,2,3,2,null,2,4], target = 2
  Output: [1,null,3,null,4]
  (Delete leaves with value 2; some parents then become value-2 leaves and are removed too.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly sweep the whole tree: in each full pass find every leaf equal to target and
remove it, then repeat the entire pass until a pass removes nothing. Because deleting a
leaf can turn its parent into a deletable leaf, you may need many passes, giving roughly
O(n * h) or worse in the degenerate chain case. It works but redundantly re-traverses the
tree many times instead of handling the cascade in one shot.

--- OPTIMAL (how I'd explain it in an interview) ---
Use post-order recursion (children before parent). Recurse into the left and right
subtrees first and reassign them to the possibly-pruned results. After both children are
processed, check if the current node is NOW a leaf (both children null) with value equal
to target; if so, return null to delete it. Because children are pruned before the parent
is examined, the cascade is handled naturally in a single traversal. O(n) time, O(h) stack.
*/

class DeleteLeavesWithAGivenValue {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode removeLeafNodes(TreeNode root, int target) {
        if (root == null) return null;

        // post-order: prune children first so the cascade is captured in one pass
        root.left = removeLeafNodes(root.left, target);
        root.right = removeLeafNodes(root.right, target);

        // after pruning, if this node became a target-valued leaf, delete it
        if (root.left == null && root.right == null && root.val == target) {
            return null;
        }
        return root;
    }

    // helper: pre-order print using "null" for missing nodes, for quick visual check
    private void preorder(TreeNode node, StringBuilder sb) {
        if (node == null) { sb.append("null "); return; }
        sb.append(node.val).append(' ');
        preorder(node.left, sb);
        preorder(node.right, sb);
    }

    public static void main(String[] args) {
        DeleteLeavesWithAGivenValue sol = new DeleteLeavesWithAGivenValue();
        // Build: [1,2,3,2,null,2,4]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(2);
        root.right.left = new TreeNode(2);
        root.right.right = new TreeNode(4);

        TreeNode result = sol.removeLeafNodes(root, 2);
        StringBuilder sb = new StringBuilder();
        sol.preorder(result, sb);
        System.out.println("Pre-order after deletion: " + sb.toString().trim());
        // Expected tree: [1,null,3,null,4] -> preorder: 1 null 3 null 4 null null
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Must use POST-order so child deletions cascade to parents in one pass; reassign root.left/right to the recursive results. */
