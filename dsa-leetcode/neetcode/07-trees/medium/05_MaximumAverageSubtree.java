/*
Problem 05: Maximum Average Subtree  [Trees | Medium]
LeetCode: 1120 - https://leetcode.com/problems/maximum-average-subtree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the maximum average value of a subtree of
that tree. A subtree is any node together with ALL of its descendants. The average
of a subtree is the sum of its node values divided by the number of nodes in it.
Answers within 1e-5 of the actual answer are accepted.

Constraints:
- Number of nodes is in range [1, 10^4].
- 0 <= Node.val <= 10^5.

Example:
  Input:  root = [5,6,1]
            5
           / \
          6   1
  Output: 6.00000
  (Averages: subtree {6}=6, subtree {1}=1, whole {5,6,1}=(5+6+1)/3=4. Max = 6.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach visits every node and, for each, traverses its entire subtree to compute
the sum and the node count, divides to get the average, and tracks the maximum. Because each
node triggers a full subtree scan, the total cost is about O(N^2) time with O(H) stack. It is
simple but repeatedly recomputes overlapping subtree sums for ancestors.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that a subtree's sum and count are just the node's own value/1 plus the
sums and counts of its two children, so a single post-order DFS computes them in one pass.
At each node I combine the left and right (sum, count) pairs, form this subtree's average,
update a global maximum, and return the (sum, count) pair upward. This examines each node
exactly once for O(N) time and O(H) stack space.
*/

class MaximumAverageSubtree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private double best = 0.0; // maximum subtree average seen

    public double maximumAverageSubtree(TreeNode root) {
        best = 0.0;
        dfs(root);
        return best;
    }

    // returns long[]{sum, count} for the subtree rooted at node
    private long[] dfs(TreeNode node) {
        if (node == null) return new long[]{0, 0};

        long[] left = dfs(node.left);   // (sum, count) of left subtree
        long[] right = dfs(node.right); // (sum, count) of right subtree

        long sum = node.val + left[0] + right[0]; // total sum incl. this node
        long count = 1 + left[1] + right[1];       // total node count incl. this node

        // average of THIS subtree; update global best
        best = Math.max(best, (double) sum / count);

        return new long[]{sum, count};
    }

    public static void main(String[] args) {
        MaximumAverageSubtree sol = new MaximumAverageSubtree();

        // Build:  5
        //        / \
        //       6   1
        TreeNode root = new TreeNode(5);
        root.left = new TreeNode(6);
        root.right = new TreeNode(1);

        System.out.println(sol.maximumAverageSubtree(root)); // 6.0

        System.out.println(sol.maximumAverageSubtree(new TreeNode(20))); // 20.0
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: Use long for the running sum to avoid overflow (up to 1e4 nodes * 1e5).
   Return (sum, count) — never return precomputed averages, since averages don't combine. */
