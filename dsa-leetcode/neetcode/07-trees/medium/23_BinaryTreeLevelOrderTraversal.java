/*
Problem 23: Binary Tree Level Order Traversal  [Trees | Medium]
LeetCode: 102 - https://leetcode.com/problems/binary-tree-level-order-traversal/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the level order traversal of its nodes' values
(i.e., from left to right, level by level). The result is a list of lists, one inner
list per tree level.
Constraints: number of nodes in [0, 2000]; -1000 <= Node.val <= 1000.
Example:
  Input: root = [3,9,20,null,null,15,7]
  Output: [[3],[9,20],[15,7]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach: first compute the height of the tree, then for each level index 0..h-1
do a separate DFS that collects nodes at exactly that depth. Each level scan walks much
of the tree, giving roughly O(n * h) time in the worst case (O(n^2) for a skewed tree).
It produces the right answer but redundantly re-traverses the tree once per level.

--- OPTIMAL (how I'd explain it in an interview) ---
Breadth-first search with a queue naturally visits nodes level by level. The trick to
separate levels is to snapshot the queue size at the start of each iteration: that count
is exactly the number of nodes on the current level. Pop that many nodes, record their
values into one list, and enqueue their children for the next level. This visits each
node once, so it's O(n) time and O(n) space for the queue/output.
*/

import java.util.*;

class BinaryTreeLevelOrderTraversal {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<List<Integer>> levelOrder(TreeNode root) {
        List<List<Integer>> result = new ArrayList<>();
        if (root == null) return result;

        Queue<TreeNode> queue = new LinkedList<>();
        queue.offer(root);

        while (!queue.isEmpty()) {
            int levelSize = queue.size();          // nodes on the current level
            List<Integer> level = new ArrayList<>();
            for (int i = 0; i < levelSize; i++) {
                TreeNode node = queue.poll();
                level.add(node.val);               // collect this level's value
                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
            result.add(level);                     // one inner list per level
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreeLevelOrderTraversal sol = new BinaryTreeLevelOrderTraversal();

        // Build [3,9,20,null,null,15,7]
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(9);
        root.right = new TreeNode(20);
        root.right.left = new TreeNode(15);
        root.right.right = new TreeNode(7);

        System.out.println(sol.levelOrder(root)); // [[3], [9, 20], [15, 7]]
        System.out.println(sol.levelOrder(null));  // []
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (queue + output).
   TIPS/GOTCHAS: Snapshot queue.size() BEFORE the inner loop so newly added children
   don't bleed into the current level count. Handle empty root up front. */
