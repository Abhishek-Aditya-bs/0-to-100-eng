/*
Problem 34: Check Completeness of a Binary Tree  [Trees | Medium]
LeetCode: 958 - https://leetcode.com/problems/check-completeness-of-a-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, determine if it is a complete binary tree. In a
complete binary tree, every level except possibly the last is completely filled, and
all nodes in the last level are as far left as possible. The last level may have
between 1 and 2^h nodes (inclusive).

Constraints:
- The number of nodes is in the range [1, 100].
- 1 <= Node.val <= 1000.

Example:
  Input:  root = [1,2,3,4,5,6]
  Output: true
  (Every level is full except the last, and the last-level nodes are leftmost.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Count the total number of nodes, then assign each node an index as if it were stored in
an array-backed heap (root=1, children of i are 2i and 2i+1). Do a traversal computing
each node's index; the tree is complete iff the maximum index equals the node count
(no "gaps"). This is O(n) time and O(n) space and is correct, but it requires tracking
indices that can grow large and a second comparison pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a BFS, but enqueue children unconditionally (including nulls). Once we pop a null, no
non-null node may appear afterward in a complete tree. So we set a flag when we first see
a null; if we later encounter a real node after that flag is set, the tree is not complete.
This is a single O(n) BFS, O(n) space for the queue, and needs no index arithmetic.
*/

import java.util.ArrayDeque;
import java.util.Queue;

class CheckCompletenessOfABinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean isCompleteTree(TreeNode root) {
        if (root == null) return true;

        Queue<TreeNode> queue = new ArrayDeque<>();
        queue.offer(root);
        boolean seenNull = false; // becomes true once a gap (null) is encountered

        while (!queue.isEmpty()) {
            TreeNode node = queue.poll();
            if (node == null) {
                seenNull = true; // mark the gap; no real node may follow
            } else {
                // A real node appearing after a gap breaks completeness.
                if (seenNull) return false;
                // Enqueue both children, including nulls, to detect gaps in order.
                queue.offer(node.left);
                queue.offer(node.right);
            }
        }
        return true;
    }

    public static void main(String[] args) {
        CheckCompletenessOfABinaryTree sol = new CheckCompletenessOfABinaryTree();

        // [1,2,3,4,5,6] -> complete
        TreeNode a = new TreeNode(1);
        a.left = new TreeNode(2); a.right = new TreeNode(3);
        a.left.left = new TreeNode(4); a.left.right = new TreeNode(5);
        a.right.left = new TreeNode(6);
        System.out.println(sol.isCompleteTree(a)); // true

        // [1,2,3,4,5,null,7] -> not complete (gap before node 7)
        TreeNode b = new TreeNode(1);
        b.left = new TreeNode(2); b.right = new TreeNode(3);
        b.left.left = new TreeNode(4); b.left.right = new TreeNode(5);
        b.right.right = new TreeNode(7);
        System.out.println(sol.isCompleteTree(b)); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the queue.
   TIPS/GOTCHAS: Enqueue null children too; the trick is "no real node after the first null".
   Don't skip nulls or you lose the gap information. */
