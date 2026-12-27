/*
Problem 56: Find Largest Value in Tree Row  [Trees | Medium]
LeetCode: 515 - https://leetcode.com/problems/find-largest-value-in-each-tree-row/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return an array of the largest value in each row (level)
of the tree, ordered from top to bottom.
Constraints: number of nodes in [0, 1e4]; -2^31 <= Node.val <= 2^31 - 1.
If the tree is empty, return an empty list.

Example:
  Input: root = [1,3,2,5,3,null,9]
  Output: [1, 3, 9]
  (Level 0 max = 1, level 1 max = 3, level 2 max = 9.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A straightforward idea is to first compute the tree height, then for each depth d from 0
to height-1 walk the whole tree to collect nodes at that depth and take the max. This
re-traverses the tree once per level, costing O(n * h) time, which is wasteful. It works
but repeatedly visits upper nodes. Better to gather per-level information in a single
sweep.

--- OPTIMAL (how I'd explain it in an interview) ---
Use BFS level-order traversal. For each level, process exactly the number of nodes
currently in the queue (the level size), track the running maximum across those nodes,
push their children, and append the level max to the result. One pass touches every node
once. Alternatively a DFS carrying the depth can update result[depth] = max(result[depth],
val). Both are O(n) time; BFS is the most natural fit for "per row".
*/

import java.util.*;

class FindLargestValueInTreeRow {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<Integer> largestValues(TreeNode root) {
        List<Integer> result = new ArrayList<>();
        if (root == null) return result;          // empty tree -> empty list

        Queue<TreeNode> queue = new LinkedList<>();
        queue.offer(root);
        while (!queue.isEmpty()) {
            int size = queue.size();              // number of nodes on this level
            int levelMax = Integer.MIN_VALUE;
            for (int i = 0; i < size; i++) {
                TreeNode node = queue.poll();
                levelMax = Math.max(levelMax, node.val);  // track max for the row
                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
            result.add(levelMax);                 // one max per level
        }
        return result;
    }

    public static void main(String[] args) {
        FindLargestValueInTreeRow sol = new FindLargestValueInTreeRow();
        // Build: [1,3,2,5,3,null,9]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(3);
        root.right = new TreeNode(2);
        root.left.left = new TreeNode(5);
        root.left.right = new TreeNode(3);
        root.right.right = new TreeNode(9);
        System.out.println("Row maxima: " + sol.largestValues(root)); // [1, 3, 9]
        System.out.println("Empty tree: " + sol.largestValues(null)); // []
    }
}

/* COMPLEXITY: Time O(n), Space O(w) where w is the max level width.
   TIPS/GOTCHAS: Snapshot queue.size() before the inner loop; init levelMax to Integer.MIN_VALUE (values can be negative). */
