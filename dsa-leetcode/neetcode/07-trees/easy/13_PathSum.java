/*
Problem 13: Path Sum  [Trees | Easy]
LeetCode: 112 - https://leetcode.com/problems/path-sum/

--- PROBLEM STATEMENT ---
Given the root of a binary tree and an integer targetSum, return true if the tree
has a root-to-leaf path such that adding up all the values along the path equals
targetSum. A leaf is a node with no children.
Constraints: number of nodes in [0, 5000]; -1000 <= Node.val <= 1000;
-1000 <= targetSum <= 1000.
Example:
  Input:  root = [5,4,8,11,null,13,4,7,2,null,null,null,1], targetSum = 22
  Output: true   (path 5 -> 4 -> 11 -> 2 sums to 22)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every root-to-leaf path explicitly: do a DFS that builds the full list
of node values for each path, and when reaching a leaf, sum the collected list
and compare to targetSum. This works but stores O(H) values per path and re-sums
the whole path at each leaf, doing redundant work. Time is still O(N) nodes but
with extra constant overhead and O(N*H) summation in the worst case if you re-add
naively. We can avoid building/summing path lists entirely.

--- OPTIMAL (how I'd explain it in an interview) ---
Carry a "remaining" value down the recursion: subtract the current node's value
from targetSum as you descend. At a leaf, the path matches iff the remaining
equals zero. If a node is null, return false (an empty subtree can't be a leaf
path). Otherwise return true if either the left or right subtree can reach the
reduced remaining. This is one DFS pass, O(N) time, no auxiliary path storage.
*/

class PathSum {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public boolean hasPathSum(TreeNode root, int targetSum) {
        if (root == null) return false;                 // empty path can't satisfy a target
        int remaining = targetSum - root.val;           // consume this node's value
        if (root.left == null && root.right == null)    // reached a leaf
            return remaining == 0;                      // success only if nothing left to reach
        // otherwise try to complete the remaining sum down either subtree
        return hasPathSum(root.left, remaining) || hasPathSum(root.right, remaining);
    }

    public static void main(String[] args) {
        PathSum sol = new PathSum();

        // [5,4,8,11,null,13,4,7,2,null,null,null,1]
        TreeNode root = new TreeNode(5,
                new TreeNode(4, new TreeNode(11, new TreeNode(7), new TreeNode(2)), null),
                new TreeNode(8, new TreeNode(13), new TreeNode(4, null, new TreeNode(1))));

        System.out.println(sol.hasPathSum(root, 22)); // true  (5->4->11->2)
        System.out.println(sol.hasPathSum(root, 100)); // false
        System.out.println(sol.hasPathSum(null, 0));   // false (empty tree)
    }
}

/* COMPLEXITY: Time O(N) visit each node once; Space O(H) recursion stack
   (O(N) for a skewed tree, O(log N) if balanced).
   TIPS/GOTCHAS: A single node equal to targetSum IS a valid root-to-leaf path;
   an empty tree returns false even when targetSum is 0 because there is no leaf. */
