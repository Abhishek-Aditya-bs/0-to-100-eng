/*
Problem 02: Binary Tree Longest Consecutive Sequence  [Trees | Medium]
LeetCode: 298 - https://leetcode.com/problems/binary-tree-longest-consecutive-sequence/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the length of the longest consecutive
INCREASING sequence path. The path must follow parent->child connections going
DOWNWARD (it cannot turn around or go upward through a parent). A consecutive
sequence means consecutive integers, e.g. 1,2,3 (each child = parent + 1).

Constraints:
- Number of nodes is in range [1, 3 * 10^4].
- -3 * 10^4 <= Node.val <= 3 * 10^4.

Example:
  Input:  root = [1,null,3,2,4,null,null,null,5]
            1
             \
              3
             / \
            2   4
                 \
                  5
  Output: 3
  (The longest consecutive path is 3 -> 4 -> 5, length 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach starts a fresh downward walk from every node, at each start greedily
extending while each child equals the current value + 1, and records the best length
found across all start nodes. Because a path can be retried from many starts this revisits
nodes repeatedly, costing roughly O(N^2) in the worst case (e.g. a long increasing chain)
with O(H) recursion stack. Correct but wasteful since subpaths get recomputed.

--- OPTIMAL (how I'd explain it in an interview) ---
The insight is that the longest increasing run ending at a child depends only on the run
ending at its parent, so one top-down DFS suffices. I pass down the current run length:
if a node's value equals parent+1 I extend the length, otherwise I reset it to 1. I update
a global maximum at every node and recurse into both children. This visits each node once,
giving O(N) time and O(H) stack space.
*/

class BinaryTreeLongestConsecutiveSequence {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private int best = 0; // global longest consecutive increasing path length

    public int longestConsecutive(TreeNode root) {
        best = 0;
        // start with parentVal that makes the root reset to length 1
        dfs(root, root == null ? 0 : root.val - 1, 0);
        return best;
    }

    // length = consecutive run length ending at this node's PARENT
    private void dfs(TreeNode node, int parentVal, int length) {
        if (node == null) return;

        // extend if this node continues the run (parent + 1), else restart at 1
        int cur = (node.val == parentVal + 1) ? length + 1 : 1;

        best = Math.max(best, cur); // record best seen so far

        // carry this node's value and run length down to its children
        dfs(node.left, node.val, cur);
        dfs(node.right, node.val, cur);
    }

    public static void main(String[] args) {
        BinaryTreeLongestConsecutiveSequence sol = new BinaryTreeLongestConsecutiveSequence();

        // Build:  1
        //          \
        //           3
        //          / \
        //         2   4
        //              \
        //               5
        TreeNode root = new TreeNode(1);
        root.right = new TreeNode(3);
        root.right.left = new TreeNode(2);
        root.right.right = new TreeNode(4);
        root.right.right.right = new TreeNode(5);

        System.out.println(sol.longestConsecutive(root)); // 3  (3->4->5)

        // Single node
        System.out.println(sol.longestConsecutive(new TreeNode(2))); // 1
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: Sequence must be strictly increasing AND go downward only — a child
   that is parent-1 does NOT count here (that's the "II" variant). Reset length to 1 on a break. */
