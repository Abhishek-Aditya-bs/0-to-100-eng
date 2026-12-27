/*
Problem 18: Minimum Distance between BST Nodes  [Trees | Easy]
LeetCode: 783 - https://leetcode.com/problems/minimum-distance-between-bst-nodes/

--- PROBLEM STATEMENT ---
Given the root of a binary search tree, return the minimum difference between the
values of any two different nodes in the tree.
Constraints: number of nodes in [2, 100]; 0 <= Node.val <= 10^5. (This is the
same problem as LeetCode 530, "Minimum Absolute Difference in BST".)
Example:
  Input:  root = [4,2,6,1,3]
  Output: 1   (e.g. |2-1| = 1, the smallest gap among sorted values 1,2,3,4,6)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Collect all node values into a list, then compare every pair to find the smallest
absolute difference. That's O(N^2) comparisons. A small improvement: collect all
values, sort them, and the answer is the minimum gap between adjacent sorted
values — O(N log N). Both ignore that a BST is already "sorted" by structure.

--- OPTIMAL (how I'd explain it in an interview) ---
For any BST, an in-order traversal visits values in strictly increasing order.
The minimum difference must therefore be between two values that are ADJACENT in
that sorted order. So do an in-order DFS, keep the previously visited value, and
at each node update the answer with (current - previous). This finds the answer
in one traversal, O(N) time, O(H) space — no sorting and no pairwise comparison.
*/

class MinimumDistanceBetweenBSTNodes {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    private Integer prev = null;             // value of the previously visited node (in-order)
    private int minDiff = Integer.MAX_VALUE; // running minimum adjacent difference

    public int minDiffInBST(TreeNode root) {
        prev = null;
        minDiff = Integer.MAX_VALUE;
        inorder(root);
        return minDiff;
    }

    private void inorder(TreeNode node) {
        if (node == null) return;
        inorder(node.left);                  // 1) all smaller values first
        if (prev != null)                    // 2) compare with immediate in-order predecessor
            minDiff = Math.min(minDiff, node.val - prev); // strictly increasing -> no abs needed
        prev = node.val;                     // 3) this node becomes the new predecessor
        inorder(node.right);                 // 4) then the larger values
    }

    public static void main(String[] args) {
        MinimumDistanceBetweenBSTNodes sol = new MinimumDistanceBetweenBSTNodes();

        // [4,2,6,1,3]  -> sorted values 1,2,3,4,6 -> min gap = 1
        TreeNode root = new TreeNode(4,
                new TreeNode(2, new TreeNode(1), new TreeNode(3)),
                new TreeNode(6));
        System.out.println(sol.minDiffInBST(root)); // 1

        // [1,0,48,null,null,12,49] -> sorted 0,1,12,48,49 -> min gap = 1
        TreeNode root2 = new TreeNode(1,
                new TreeNode(0),
                new TreeNode(48, new TreeNode(12), new TreeNode(49)));
        System.out.println(sol.minDiffInBST(root2)); // 1
    }
}

/* COMPLEXITY: Time O(N) single in-order pass; Space O(H) recursion stack.
   TIPS/GOTCHAS: In-order of a BST is sorted, so the answer is always between
   adjacent visited values — comparing all pairs is unnecessary. Track prev across
   the whole traversal, not just within one subtree. */
