/*
Problem 52: Find Bottom Left Tree Value  [Trees | Medium]
LeetCode: 513 - https://leetcode.com/problems/find-bottom-left-tree-value/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the leftmost value in the last row of the tree.
Constraints: number of nodes in [1, 1e4]; -2^31 <= Node.val <= 2^31 - 1.

Example:
  Input: root = [1,2,3,4,null,5,6,null,null,7]
  Output: 7
  (The deepest row is [7], and the leftmost value there is 7.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Do a DFS tracking each node's depth, recording the value of the first node encountered
at a new maximum depth. This works but conceptually you must be careful to visit the
left subtree before the right so the "first at deepest level" is truly the leftmost.
Time O(n), space O(h) for recursion. It's not really brute vs optimal here; both are
linear. The simplest mental model is level-order which makes "bottom-left" obvious.

--- OPTIMAL (how I'd explain it in an interview) ---
Use BFS level order but enqueue the RIGHT child before the LEFT child. Then the last
node dequeued in the whole traversal is the leftmost node of the deepest level. This
avoids tracking depths explicitly: just remember the value of every node as you pop it,
and the final one popped is the answer. Single pass, O(n) time, O(width) queue space.
*/

import java.util.*;

class FindBottomLeftTreeValue {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public int findBottomLeftValue(TreeNode root) {
        Queue<TreeNode> queue = new LinkedList<>();
        queue.offer(root);
        int leftmost = root.val;
        while (!queue.isEmpty()) {
            TreeNode node = queue.poll();
            leftmost = node.val;                 // last popped = leftmost of deepest level
            // enqueue right first, then left, so left ends up popped last on the bottom row
            if (node.right != null) queue.offer(node.right);
            if (node.left != null)  queue.offer(node.left);
        }
        return leftmost;
    }

    public static void main(String[] args) {
        FindBottomLeftTreeValue sol = new FindBottomLeftTreeValue();
        // Build: [1,2,3,4,null,5,6,null,null,7]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.right.left = new TreeNode(5);
        root.right.right = new TreeNode(6);
        root.right.left.left = new TreeNode(7);
        System.out.println("Bottom-left value: " + sol.findBottomLeftValue(root)); // 7

        TreeNode single = new TreeNode(42);
        System.out.println("Bottom-left value: " + sol.findBottomLeftValue(single)); // 42
    }
}

/* COMPLEXITY: Time O(n), Space O(w) where w is the max width of the tree.
   TIPS/GOTCHAS: Enqueue right-then-left so the last dequeued node is the bottom-left one. */
