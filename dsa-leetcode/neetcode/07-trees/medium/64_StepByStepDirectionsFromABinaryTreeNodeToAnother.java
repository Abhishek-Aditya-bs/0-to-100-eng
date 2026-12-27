/*
Problem 64: Step-By-Step Directions From a Binary Tree Node to Another  [Trees | Medium]
LeetCode: 2096 - https://leetcode.com/problems/step-by-step-directions-from-a-binary-tree-node-to-another/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree with n nodes; each node has a unique value
from 1 to n. You are also given integers startValue and destValue denoting the start
and destination nodes respectively. Find the shortest path and return the directions
as a string of 'L' (left child), 'R' (right child), and 'U' (move to parent).

Constraints:
 - n is in [2, 10^5]; node values are 1..n and unique; startValue != destValue, both exist.

Example:
  Input:  root = [5,1,2,3,null,6,4], startValue = 3, destValue = 6
  Output: "UURL"
  Explanation: 3 -> 1 (U) -> 5 (U) -> 2 (R) -> 6 (L).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could find the lowest common ancestor (LCA) of start and dest, then build the path
from start up to the LCA (all 'U's) and from the LCA down to dest, concatenating them.
That works but requires a separate LCA computation plus two more path searches, three
traversals and more bookkeeping than necessary; still O(N) but with redundant passes.

--- OPTIMAL (how I'd explain it in an interview) ---
Find the root-to-start path and the root-to-dest path as strings of L/R via one DFS each.
Strip the common prefix (that shared prefix is the path down to the LCA, common to both).
The remaining part of the start path tells how many steps to climb up — replace every
character with 'U'. Append the remaining part of the dest path unchanged (the downward
directions from the LCA). The result is the concatenation. Two O(N) DFS passes, O(N) space.
*/

class StepByStepDirectionsFromABinaryTreeNodeToAnother {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public String getDirections(TreeNode root, int startValue, int destValue) {
        StringBuilder startPath = new StringBuilder();
        StringBuilder destPath = new StringBuilder();
        findPath(root, startValue, startPath); // root -> start as L/R string
        findPath(root, destValue, destPath);   // root -> dest  as L/R string

        // Drop the common prefix (shared route down to the LCA).
        int i = 0;
        int min = Math.min(startPath.length(), destPath.length());
        while (i < min && startPath.charAt(i) == destPath.charAt(i)) i++;

        StringBuilder ans = new StringBuilder();
        // Every remaining step in the start path becomes an upward move 'U'.
        for (int k = i; k < startPath.length(); k++) ans.append('U');
        // Remaining dest-path steps are the downward directions, kept as-is.
        ans.append(destPath, i, destPath.length());
        return ans.toString();
    }

    // DFS that records the L/R path from root to the node with value `target`.
    // Returns true once found; uses backtracking on the StringBuilder.
    private boolean findPath(TreeNode node, int target, StringBuilder path) {
        if (node == null) return false;
        if (node.val == target) return true;

        path.append('L');
        if (findPath(node.left, target, path)) return true;
        path.deleteCharAt(path.length() - 1); // backtrack L

        path.append('R');
        if (findPath(node.right, target, path)) return true;
        path.deleteCharAt(path.length() - 1); // backtrack R

        return false;
    }

    public static void main(String[] args) {
        StepByStepDirectionsFromABinaryTreeNodeToAnother sol =
                new StepByStepDirectionsFromABinaryTreeNodeToAnother();

        // Tree:        5
        //            /   \
        //           1     2
        //          /     / \
        //         3     6   4
        TreeNode root = new TreeNode(5);
        root.left = new TreeNode(1);
        root.right = new TreeNode(2);
        root.left.left = new TreeNode(3);
        root.right.left = new TreeNode(6);
        root.right.right = new TreeNode(4);

        System.out.println("start=3 dest=6 -> " + sol.getDirections(root, 3, 6)); // UURL
        System.out.println("start=2 dest=1 -> " + sol.getDirections(root, 2, 1)); // UL
    }
}

/* COMPLEXITY: Time O(N) to locate each node, Space O(N) for the path strings/stack.
   TIPS/GOTCHAS: Convert ONLY the leftover start-path chars to 'U' (their actual L/R
   value is irrelevant going up). Keep the leftover dest-path chars verbatim. Don't forget
   to strip the common prefix or you'll go up to the root unnecessarily. */
