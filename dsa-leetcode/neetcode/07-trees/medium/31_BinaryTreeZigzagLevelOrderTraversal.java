/*
Problem 31: Binary Tree Zigzag Level Order Traversal  [Trees | Medium]
LeetCode: 103 - https://leetcode.com/problems/binary-tree-zigzag-level-order-traversal/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the zigzag level order traversal of its
nodes' values. (i.e., from left to right, then right to left for the next level
and alternate between).

Constraints:
- The number of nodes is in the range [0, 2000].
- -100 <= Node.val <= 100.

Example:
  Input:  root = [3,9,20,null,null,15,7]
  Output: [[3],[20,9],[15,7]]
  (level 0 left->right: [3], level 1 right->left: [20,9], level 2 left->right: [15,7])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
First do a plain BFS level-order traversal collecting each level into its own list,
producing a list of levels left-to-right. Then iterate over the result and reverse
every odd-indexed level in place. This is two passes but still O(n) time; the reversal
pass adds an extra O(n) but does not change the asymptotic cost. Space is O(n) for the
output plus the queue. It works fine; the only downside is the explicit second pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single BFS keeping a boolean flag that flips each level. For each level, build the
level list but insert nodes at the front when the flag says right-to-left (using a
Deque/LinkedList addFirst) so we avoid a separate reversal pass. The queue holds one
level at a time; we record the level size up front so we know how many nodes to pop.
This is O(n) time and O(n) space and reads cleanly in one pass.
*/

import java.util.ArrayDeque;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

class BinaryTreeZigzagLevelOrderTraversal {

    // Minimal tree node so the file compiles standalone.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<List<Integer>> zigzagLevelOrder(TreeNode root) {
        List<List<Integer>> result = new LinkedList<>();
        if (root == null) return result;

        Queue<TreeNode> queue = new ArrayDeque<>();
        queue.offer(root);
        boolean leftToRight = true; // direction flag, flips each level

        while (!queue.isEmpty()) {
            int size = queue.size();                  // fix this level's node count
            LinkedList<Integer> level = new LinkedList<>(); // deque so we can addFirst

            for (int i = 0; i < size; i++) {
                TreeNode node = queue.poll();
                // Insert based on current direction to avoid a reversal pass.
                if (leftToRight) level.addLast(node.val);
                else level.addFirst(node.val);

                // Children always enqueued left-then-right; direction handled above.
                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
            result.add(level);
            leftToRight = !leftToRight; // flip for next level
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreeZigzagLevelOrderTraversal sol = new BinaryTreeZigzagLevelOrderTraversal();
        // Build: [3,9,20,null,null,15,7]
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(9);
        root.right = new TreeNode(20);
        root.right.left = new TreeNode(15);
        root.right.right = new TreeNode(7);

        System.out.println(sol.zigzagLevelOrder(root)); // [[3], [20, 9], [15, 7]]
        System.out.println(sol.zigzagLevelOrder(null));  // []
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the queue + output.
   TIPS/GOTCHAS: Capture queue.size() before the inner loop (it changes as you enqueue
   children). Use a Deque's addFirst for reverse levels instead of reversing afterward. */
