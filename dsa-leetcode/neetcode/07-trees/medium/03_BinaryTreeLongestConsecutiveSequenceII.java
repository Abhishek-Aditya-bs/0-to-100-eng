/*
Problem 03: Binary Tree Longest Consecutive Sequence II  [Trees | Medium]
LeetCode: 549 - https://leetcode.com/problems/binary-tree-longest-consecutive-sequence-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the length of the longest consecutive path.
A consecutive path is a sequence of nodes where consecutive values differ by 1.
The path can be either INCREASING or DECREASING (e.g. [1,2,3,4] or [4,3,2,1]) and,
crucially, it may go through a node and CHILD-PARENT-CHILD (i.e. a path that goes up
one branch and down another, bending at a single node). It does not have to pass
through the root.

Constraints:
- Number of nodes is in range [1, 3 * 10^4].
- -3 * 10^4 <= Node.val <= 3 * 10^4.

Example:
  Input:  root = [2,1,3]
            2
           / \
          1   3
  Output: 3
  (The path 1 -> 2 -> 3 is consecutive and length 3, bending at node 2.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively, from each node try every downward increasing path and every downward decreasing
path independently, then for each node combine its best increasing branch with its best
decreasing branch to form a bent path through it, taking the global max. Recomputing branch
lengths from scratch at every node makes it about O(N^2) time with O(H) stack — correct
but redundant because child results are recalculated for every ancestor.

--- OPTIMAL (how I'd explain it in an interview) ---
The insight is to compute, in a single bottom-up DFS, two values per node: the longest
INCREASING run starting at that node going down, and the longest DECREASING run starting
at it going down. A child contributes to the parent's increasing run if child = parent+1,
and to the decreasing run if child = parent-1. A path bent at the node has length
inc + dec - 1 (the node is counted once in each), so I update a global max with that. Each
node is processed once, giving O(N) time and O(H) stack space.
*/

class BinaryTreeLongestConsecutiveSequenceII {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private int best = 0; // longest consecutive (possibly bent) path length

    public int longestConsecutive(TreeNode root) {
        best = 0;
        dfs(root);
        return best;
    }

    // returns int[]{inc, dec}:
    //   inc = length of longest INCREASING path starting at node going downward
    //   dec = length of longest DECREASING path starting at node going downward
    private int[] dfs(TreeNode node) {
        if (node == null) return new int[]{0, 0};

        int inc = 1, dec = 1; // a single node is a length-1 run of both kinds

        // fold in each child's contribution if it continues a run
        for (TreeNode child : new TreeNode[]{node.left, node.right}) {
            if (child == null) continue;
            int[] c = dfs(child);
            if (child.val == node.val + 1) {
                inc = Math.max(inc, c[0] + 1); // child extends increasing run
            } else if (child.val == node.val - 1) {
                dec = Math.max(dec, c[1] + 1); // child extends decreasing run
            }
        }

        // a path bending at this node: up one side (dec) + down other (inc), node shared once
        best = Math.max(best, inc + dec - 1);

        return new int[]{inc, dec};
    }

    public static void main(String[] args) {
        BinaryTreeLongestConsecutiveSequenceII sol = new BinaryTreeLongestConsecutiveSequenceII();

        // Build:  2
        //        / \
        //       1   3
        TreeNode root = new TreeNode(2);
        root.left = new TreeNode(1);
        root.right = new TreeNode(3);

        System.out.println(sol.longestConsecutive(root)); // 3  (1->2->3)

        // Build:  1
        //          \
        //           2
        TreeNode root2 = new TreeNode(1);
        root2.right = new TreeNode(2);
        System.out.println(sol.longestConsecutive(root2)); // 2
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: The "-1" in inc+dec-1 is the classic off-by-one trap (node counted in both).
   A node can extend at most one of inc/dec via the same child, never both. */
