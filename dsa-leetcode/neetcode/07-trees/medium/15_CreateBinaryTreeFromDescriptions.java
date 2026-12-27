/*
Problem 15: Create Binary Tree From Descriptions  [Trees | Medium]
LeetCode: 2196 - https://leetcode.com/problems/create-binary-tree-from-descriptions/

--- PROBLEM STATEMENT ---
You are given a 2D integer array descriptions where descriptions[i] = [parenti, childi, isLefti]:
  - parenti is the parent of childi.
  - If isLefti == 1, childi is the LEFT child of parenti; if isLefti == 0, it is the RIGHT child.
Construct the binary tree described and return its root. The test cases guarantee a valid tree.

Constraints:
  - 1 <= descriptions.length <= 10^4
  - Node values are unique and in [1, 10^5].
  - The descriptions form exactly one valid binary tree.

Example:
  Input:  descriptions = [[20,15,1],[20,17,0],[50,20,1],[50,80,0],[80,19,1]]
  Output: root = [50,20,80,15,17,19]
  Explanation: 50 is the root; 20 is its left child, 80 its right; 20 -> (15 left, 17 right);
               80 -> (19 left).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Find the root by checking, for each parent value, whether it ever appears as a child; the one
parent that is never a child is the root. Then repeatedly scan descriptions to attach children
to their parents. Naively re-scanning the whole list for each attachment is O(n^2). We still
need to materialize node objects keyed by value.

--- OPTIMAL (how I'd explain it in an interview) ---
One pass to build the structure using a HashMap<value, TreeNode> (create-on-demand), plus a
HashSet of all child values. For each [parent, child, isLeft]: get-or-create both nodes, link
the child onto the correct side of the parent, and record child in the children-set. After the
pass, the root is the single parent value NOT present in the children-set. O(n) time, O(n) space.
*/

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

class CreateBinaryTreeFromDescriptions {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode createBinaryTree(int[][] descriptions) {
        Map<Integer, TreeNode> nodes = new HashMap<>(); // value -> node (created on demand)
        Set<Integer> children = new HashSet<>();        // every value that appears as a child

        for (int[] d : descriptions) {
            int parentVal = d[0], childVal = d[1];
            boolean isLeft = d[2] == 1;

            // get-or-create parent and child nodes
            TreeNode parent = nodes.computeIfAbsent(parentVal, TreeNode::new);
            TreeNode child = nodes.computeIfAbsent(childVal, TreeNode::new);

            // link child to the correct side
            if (isLeft) parent.left = child;
            else parent.right = child;

            children.add(childVal); // mark child so it can't be the root
        }

        // Root = the one parent value never seen as a child.
        for (int[] d : descriptions) {
            if (!children.contains(d[0])) {
                return nodes.get(d[0]);
            }
        }
        return null; // unreachable for valid input
    }

    // Helper: level-order print (with nulls trimmed at the tail) to eyeball the result.
    private static String levelOrder(TreeNode root) {
        StringBuilder sb = new StringBuilder("[");
        java.util.Queue<TreeNode> q = new java.util.ArrayDeque<>();
        if (root != null) q.add(root);
        boolean first = true;
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            if (!first) sb.append(", ");
            first = false;
            if (n == null) { sb.append("null"); continue; }
            sb.append(n.val);
            if (n.left != null) q.add(n.left);
            if (n.right != null) q.add(n.right);
        }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        CreateBinaryTreeFromDescriptions sol = new CreateBinaryTreeFromDescriptions();

        int[][] descriptions = {{20,15,1},{20,17,0},{50,20,1},{50,80,0},{80,19,1}};
        TreeNode root = sol.createBinaryTree(descriptions);

        System.out.println("Root value: " + root.val);                 // 50
        System.out.println("Left/Right of root: " + root.left.val + "/" + root.right.val); // 20/80
        System.out.println("Level order: " + levelOrder(root));        // [50, 20, 80, 15, 17, 19]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the map + child set.
   TIPS/GOTCHAS: Use create-on-demand (computeIfAbsent) so a node referenced before its own row
   is reused, not duplicated. The root is the unique value that is a parent but never a child. */
