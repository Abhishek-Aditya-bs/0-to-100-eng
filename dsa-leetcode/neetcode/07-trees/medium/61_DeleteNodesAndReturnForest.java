/*
Problem 61: Delete Nodes And Return Forest  [Trees | Medium]
LeetCode: 1110 - https://leetcode.com/problems/delete-nodes-and-return-forest/

--- PROBLEM STATEMENT ---
Given the root of a binary tree where each node has a distinct value, and a list
to_delete of node values to delete, delete all those nodes. After deletion the tree
breaks into a forest (a collection of disjoint trees). Return the roots of the trees
in the remaining forest in any order.

Constraints:
 - Nodes in tree: [1, 1000]; each node value is distinct and in [1, 1000].
 - to_delete length <= 1000; each value is distinct and in [1, 1000].

Example:
  Input:  root = [1,2,3,4,5,6,7], to_delete = [3,5]
  Output: [[1,2,null,4],[6],[7]]
  (Deleting 3 detaches 6 and 7 as new roots; deleting 5 just removes a leaf.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each value in to_delete I could search the whole tree for that node, unlink it
from its parent, and then add its still-existing children to a result list. Repeating
a full traversal per deletion value costs O(N * D) where D is the number of deletions,
and tracking parents/children separately is fiddly. It works but the repeated scans
are wasteful and the parent re-linking is error prone.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single DFS that returns the (possibly null) surviving subtree rooted at each node.
Pass down whether the current node's PARENT is alive. A node becomes a new forest root
if it itself survives AND its parent was deleted (or it's the original root). At each
node: recurse into children first (so they can register themselves as roots), then if
this node is in the delete set return null to its parent, else return the node. Use a
HashSet for O(1) delete lookups. One pass, O(N) time.
*/

import java.util.*;

class DeleteNodesAndReturnForest {

    // Minimal binary tree node.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    private Set<Integer> toDeleteSet;        // O(1) membership checks
    private List<TreeNode> forest;           // collected surviving roots

    public List<TreeNode> delNodes(TreeNode root, int[] to_delete) {
        toDeleteSet = new HashSet<>();
        for (int v : to_delete) toDeleteSet.add(v);
        forest = new ArrayList<>();
        // The original root is a forest root if it itself is not deleted.
        // Treat "parent alive = false" at the top so a surviving root registers.
        TreeNode survived = dfs(root, false);
        if (survived != null) forest.add(survived);
        return forest;
    }

    // Returns the surviving subtree rooted here, or null if this node is deleted.
    // parentExists tells whether this node's parent is still in the tree.
    private TreeNode dfs(TreeNode node, boolean parentExists) {
        if (node == null) return null;

        boolean deleted = toDeleteSet.contains(node.val);

        // This node is a NEW forest root when it survives but its parent is gone.
        if (!deleted && !parentExists) {
            // We don't add here directly to avoid double-add for the original root;
            // handled below uniformly: add when surviving-and-orphaned.
        }

        // Recurse: children's parent (this node) exists only if this node survives.
        node.left  = dfs(node.left,  !deleted);
        node.right = dfs(node.right, !deleted);

        if (deleted) {
            return null; // unlink from parent
        }
        // Surviving node whose parent was deleted/absent becomes a forest root.
        if (!parentExists) {
            forest.add(node);
            return null; // already recorded as a root; don't also hang it off a parent
        }
        return node;
    }

    public static void main(String[] args) {
        // Build:        1
        //             /   \
        //            2     3
        //           / \   / \
        //          4   5 6   7
        DeleteNodesAndReturnForest sol = new DeleteNodesAndReturnForest();
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.left.right = new TreeNode(5);
        root.right.left = new TreeNode(6);
        root.right.right = new TreeNode(7);

        List<TreeNode> result = sol.delNodes(root, new int[]{3, 5});
        // Print each surviving root's level-order for clarity.
        List<List<Integer>> printable = new ArrayList<>();
        for (TreeNode r : result) printable.add(levelOrder(r));
        System.out.println("Forest roots (level-order each): " + printable);
        // Expected (order may vary): [[1, 2, 4], [6], [7]]
    }

    private static List<Integer> levelOrder(TreeNode r) {
        List<Integer> out = new ArrayList<>();
        Queue<TreeNode> q = new LinkedList<>();
        q.add(r);
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            if (n == null) continue;
            out.add(n.val);
            q.add(n.left);
            q.add(n.right);
        }
        return out;
    }
}

/* COMPLEXITY: Time O(N), Space O(N) for the delete-set + recursion stack (O(H)).
   TIPS/GOTCHAS: Recurse into children BEFORE deciding this node's fate so detached
   children can register as roots. Don't add a node both as a root and as a parent's
   child — return null after recording an orphaned survivor. */
