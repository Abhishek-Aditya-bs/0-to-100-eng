/*
Problem 24: Binary Tree Right Side View  [Trees | Medium]
LeetCode: 199 - https://leetcode.com/problems/binary-tree-right-side-view/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, imagine yourself standing on the right side of it.
Return the values of the nodes you can see ordered from top to bottom. The visible node
on each level is the rightmost node of that level.
Constraints: number of nodes in [0, 100]; -100 <= Node.val <= 100.
Example:
  Input: root = [1,2,3,null,5,null,4]
  Output: [1,3,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is to do a full level-order traversal building the complete list of
lists (problem 102), then take the last element of each level list. This is O(n) time
but stores every node value across all levels even though we only need one per level,
wasting O(n) extra space on data we immediately discard.

--- OPTIMAL (how I'd explain it in an interview) ---
The rightmost node on a level is the last node dequeued in a BFS pass over that level.
So run level-order BFS and, for each level, only append the value of the final node in
that level (when the loop index equals levelSize-1). Alternatively, a DFS that visits
right child before left and records the first node seen at each new depth also works.
Both are O(n) time; the BFS keeps O(n) space, the right-first DFS keeps O(h) space.
*/

import java.util.*;

class BinaryTreeRightSideView {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<Integer> rightSideView(TreeNode root) {
        List<Integer> result = new ArrayList<>();
        if (root == null) return result;

        Queue<TreeNode> queue = new LinkedList<>();
        queue.offer(root);

        while (!queue.isEmpty()) {
            int levelSize = queue.size();
            for (int i = 0; i < levelSize; i++) {
                TreeNode node = queue.poll();
                // The last node dequeued on this level is the rightmost visible one
                if (i == levelSize - 1) result.add(node.val);
                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreeRightSideView sol = new BinaryTreeRightSideView();

        // Build [1,2,3,null,5,null,4]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.right = new TreeNode(5);
        root.right.right = new TreeNode(4);

        System.out.println(sol.rightSideView(root)); // [1, 3, 4]
        System.out.println(sol.rightSideView(null));  // []
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the queue.
   TIPS/GOTCHAS: "Rightmost" means last in BFS order, not literally node.right — a left
   child can be visible if the right subtree is shorter. */
