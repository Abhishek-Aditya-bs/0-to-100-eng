/*
Problem 04: Count Univalue Subtrees  [Trees | Medium]
LeetCode: 250 - https://leetcode.com/problems/count-univalue-subtrees/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the number of uni-value subtrees.
A uni-value subtree means all nodes of the subtree have the SAME value.
(A single leaf node is a uni-value subtree.)

Constraints:
- Number of nodes is in range [0, 1000].
- -1000 <= Node.val <= 1000.

Example:
  Input:  root = [5,1,5,5,5,null,5]
            5
           / \
          1   5
         / \   \
        5   5   5
  Output: 4
  (The four uni-value subtrees: the three leaf 5's, plus the right subtree rooted
   at the top-right 5 whose only child is 5. The left subtree rooted at 1 is NOT
   uni-value because 1 != its 5 children.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach iterates over every node and, for each, runs a separate traversal of
its whole subtree checking whether all values equal the root's value, incrementing a counter
when they do. Because each node triggers a full subtree scan, this costs about O(N^2) time
in skewed/large trees with O(H) stack. It is straightforward but recomputes the same subtree
checks many times.

--- OPTIMAL (how I'd explain it in an interview) ---
The insight is that a subtree is uni-value iff both child subtrees are uni-value AND each
existing child's value equals the current node's value. So one post-order DFS suffices: I
recurse into children first, and a node is uni-value only if both recursive calls returned
true and any present child matches the node's value. When that holds I increment the count
and return true upward; otherwise return false. Each node is examined once, giving O(N) time
and O(H) stack space.
*/

class CountUnivalueSubtrees {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private int count = 0; // number of uni-value subtrees found

    public int countUnivalSubtrees(TreeNode root) {
        count = 0;
        dfs(root);
        return count;
    }

    // returns true if the subtree rooted at node is uni-value
    private boolean dfs(TreeNode node) {
        if (node == null) return true; // null doesn't break a parent's uni-value status

        // recurse FIRST (post-order) so we always evaluate both children
        boolean leftUni = dfs(node.left);
        boolean rightUni = dfs(node.right);

        // if either side isn't uni-value, this subtree can't be
        if (!leftUni || !rightUni) return false;

        // a present child must match this node's value
        if (node.left != null && node.left.val != node.val) return false;
        if (node.right != null && node.right.val != node.val) return false;

        // all checks passed: this subtree is uni-value
        count++;
        return true;
    }

    public static void main(String[] args) {
        CountUnivalueSubtrees sol = new CountUnivalueSubtrees();

        // Build:    5
        //          / \
        //         1   5
        //        / \   \
        //       5   5   5
        TreeNode root = new TreeNode(5);
        root.left = new TreeNode(1);
        root.right = new TreeNode(5);
        root.left.left = new TreeNode(5);
        root.left.right = new TreeNode(5);
        root.right.right = new TreeNode(5);

        System.out.println(sol.countUnivalSubtrees(root)); // 4

        System.out.println(sol.countUnivalSubtrees(null)); // 0
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: Must recurse into BOTH children before short-circuiting, otherwise you
   miss counting uni-value subtrees on the unvisited side. Treat null as "true" so leaves count. */
