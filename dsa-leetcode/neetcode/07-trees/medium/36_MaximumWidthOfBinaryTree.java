/*
Problem 36: Maximum Width of Binary Tree  [Trees | Medium]
LeetCode: 662 - https://leetcode.com/problems/maximum-width-of-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the maximum width of the tree. The width of a
level is the number of nodes between the leftmost and rightmost non-null nodes of that
level (INCLUDING the null nodes in between that would lie on the path to those end
nodes). The maximum width is the maximum width among all levels.

Constraints:
- The number of nodes is in the range [1, 3000].
- -100 <= Node.val <= 100.
- The answer fits in a 32-bit signed integer.

Example:
  Input:  root = [1,3,2,5,3,null,9]
  Output: 4
  (The widest level is the third: [5,3,null,9], width = 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Materialize the tree level by level as a full array including all null placeholders, then
for each level compute the distance between the first and last non-null entries. The
problem is that a skewed tree can blow the per-level array up to 2^h placeholders, so this
uses exponential O(2^h) time and space and overflows / TLEs quickly. Correct in spirit
but impractical.

--- OPTIMAL (how I'd explain it in an interview) ---
Assign each node a heap-style index: root = 0, a node with index i has children 2i+1
and 2i+2. The width of a level is rightmost_index - leftmost_index + 1. Do a BFS storing
(node, index) pairs; for each level, width = lastIndex - firstIndex + 1. To prevent index
overflow in deep skewed trees, normalize each level by subtracting the level's first index
from every node's index. This is O(n) time and O(n) space.
*/

import java.util.ArrayDeque;
import java.util.Queue;

class MaximumWidthOfBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // Pair a node with its heap-style positional index.
    private static class Item {
        TreeNode node;
        int index;
        Item(TreeNode node, int index) { this.node = node; this.index = index; }
    }

    public int widthOfBinaryTree(TreeNode root) {
        if (root == null) return 0;

        int maxWidth = 0;
        Queue<Item> queue = new ArrayDeque<>();
        queue.offer(new Item(root, 0));

        while (!queue.isEmpty()) {
            int size = queue.size();
            int first = 0, last = 0;
            // Normalize indices for this level using the leftmost node's index to avoid overflow.
            int offset = queue.peek().index;

            for (int i = 0; i < size; i++) {
                Item cur = queue.poll();
                int idx = cur.index - offset; // shift so leftmost becomes 0
                if (i == 0) first = idx;       // first node's normalized index
                if (i == size - 1) last = idx; // last node's normalized index

                // Children get heap indices relative to the normalized parent index.
                if (cur.node.left != null) queue.offer(new Item(cur.node.left, 2 * idx + 1));
                if (cur.node.right != null) queue.offer(new Item(cur.node.right, 2 * idx + 2));
            }
            maxWidth = Math.max(maxWidth, last - first + 1);
        }
        return maxWidth;
    }

    public static void main(String[] args) {
        MaximumWidthOfBinaryTree sol = new MaximumWidthOfBinaryTree();

        // [1,3,2,5,3,null,9]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(3);
        root.right = new TreeNode(2);
        root.left.left = new TreeNode(5);
        root.left.right = new TreeNode(3);
        root.right.right = new TreeNode(9);
        System.out.println(sol.widthOfBinaryTree(root)); // 4

        // Single node -> width 1
        System.out.println(sol.widthOfBinaryTree(new TreeNode(1))); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the queue.
   TIPS/GOTCHAS: Use heap indexing (2i+1, 2i+2) and normalize per level (subtract the
   level's first index) so deep/skewed trees don't overflow int. Width counts the implied
   nulls between the end nodes. */
