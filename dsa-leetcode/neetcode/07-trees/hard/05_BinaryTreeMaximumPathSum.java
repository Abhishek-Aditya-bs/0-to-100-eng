/*
Problem 05: Binary Tree Maximum Path Sum  [Trees | Hard]
LeetCode: 124 - https://leetcode.com/problems/binary-tree-maximum-path-sum/

--- PROBLEM STATEMENT ---
A path in a binary tree is a sequence of nodes where each pair of adjacent nodes in
the sequence has an edge connecting them. A node can only appear in the sequence at
most once. Note that the path does not need to pass through the root. The path sum
of a path is the sum of the node's values in the path. Given the root of a binary
tree, return the maximum path sum of any non-empty path.

Constraints:
- The number of nodes is in the range [1, 3 * 10^4].
- -1000 <= Node.val <= 1000.

Example:
  Input:  root = [-10,9,20,null,null,15,7]
  Output: 42
          Explanation: the optimal path is 15 -> 20 -> 7 with sum 15 + 20 + 7 = 42.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach treats every node as the highest ("turning") point of some path
and, for each such node, computes the best downward path into its left subtree and
the best downward path into its right subtree by separate traversals, then combines
them. Recomputing the best downward sum from scratch for every candidate node leads
to repeated work, giving roughly O(n^2) time in the worst case, with O(h) recursion
space. It is correct but redundant.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a single post-order DFS can both report a value upward and update a
global best. For each node I recursively get the best STRAIGHT downward gain from
the left and right children, clamping negatives to 0 (since we can choose not to
extend into a subtree that hurts). The best path that "turns" at this node is
node.val + leftGain + rightGain, which I use to update a global maximum. But what I
RETURN to my parent is node.val plus the larger of the two single-side gains, because
a path passing through the parent can only use one branch of this node. This is one
O(n) pass with O(h) recursion space.
*/

class BinaryTreeMaximumPathSum {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    // Global best path sum seen so far; start at smallest int so a single node wins.
    private int maxSum = Integer.MIN_VALUE;

    public int maxPathSum(TreeNode root) {
        maxSum = Integer.MIN_VALUE;
        maxGain(root);
        return maxSum;
    }

    // Returns the max gain if we continue a STRAIGHT path downward from `node`.
    private int maxGain(TreeNode node) {
        if (node == null) return 0;

        // Best downward gain from each child; clamp negatives to 0 (skip that branch).
        int leftGain = Math.max(maxGain(node.left), 0);
        int rightGain = Math.max(maxGain(node.right), 0);

        // Best path that TURNS at this node uses both branches + the node itself.
        int priceNewPath = node.val + leftGain + rightGain;
        maxSum = Math.max(maxSum, priceNewPath);

        // But upward we can only extend through ONE branch.
        return node.val + Math.max(leftGain, rightGain);
    }

    public static void main(String[] args) {
        BinaryTreeMaximumPathSum sol = new BinaryTreeMaximumPathSum();

        // Tree:   -10
        //         /  \
        //        9   20
        //            / \
        //           15  7
        TreeNode root = new TreeNode(-10);
        root.left = new TreeNode(9);
        root.right = new TreeNode(20);
        root.right.left = new TreeNode(15);
        root.right.right = new TreeNode(7);
        System.out.println(sol.maxPathSum(root)); // 42

        // Single negative node -> must return that node's value.
        TreeNode neg = new TreeNode(-3);
        System.out.println(sol.maxPathSum(neg));  // -3
    }
}

/* COMPLEXITY: Time O(n) one post-order pass, Space O(h) recursion stack (h = tree height).
   TIPS/GOTCHAS: Clamp child gains with max(...,0) to drop harmful branches; the value RETURNED
   uses only one branch while the value used to update the global max uses both. */
