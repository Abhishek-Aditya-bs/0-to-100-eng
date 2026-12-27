/*
Problem 14: Range Sum of BST  [Trees | Easy]
LeetCode: 938 - https://leetcode.com/problems/range-sum-of-bst/

--- PROBLEM STATEMENT ---
Given the root of a binary search tree and two integers low and high, return the
sum of values of all nodes with a value in the inclusive range [low, high].
Constraints: number of nodes in [1, 2*10^4]; 1 <= Node.val <= 10^5;
1 <= low <= high <= 10^5; all Node.val are unique.
Example:
  Input:  root = [10,5,15,3,7,null,18], low = 7, high = 15
  Output: 32   (7 + 10 + 15)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Ignore the BST property: traverse every node (any order), and for each node add
its value to the running sum only if low <= val <= high. This is correct and
simple but always visits all N nodes even when large portions of the tree fall
entirely outside the range — wasted work. Time O(N), space O(H).

--- OPTIMAL (how I'd explain it in an interview) ---
Use the BST ordering to prune. At each node: if node.val < low, the entire left
subtree is also below low, so recurse only right. If node.val > high, the entire
right subtree is above high, so recurse only left. Otherwise the node is in range,
so add its value and recurse both sides. This skips whole subtrees that can't
contribute, doing far less than N work on average while staying O(N) worst case.
*/

class RangeSumOfBST {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public int rangeSumBST(TreeNode root, int low, int high) {
        if (root == null) return 0;                 // empty subtree contributes nothing
        if (root.val < low)                         // node and its left subtree are too small
            return rangeSumBST(root.right, low, high);
        if (root.val > high)                        // node and its right subtree are too big
            return rangeSumBST(root.left, low, high);
        // node is in [low, high]: count it and explore both sides
        return root.val
                + rangeSumBST(root.left, low, high)
                + rangeSumBST(root.right, low, high);
    }

    public static void main(String[] args) {
        RangeSumOfBST sol = new RangeSumOfBST();

        // [10,5,15,3,7,null,18]
        TreeNode root = new TreeNode(10,
                new TreeNode(5, new TreeNode(3), new TreeNode(7)),
                new TreeNode(15, null, new TreeNode(18)));

        System.out.println(sol.rangeSumBST(root, 7, 15));  // 32 (7+10+15)
        System.out.println(sol.rangeSumBST(root, 6, 10));  // 17 (7+10)
    }
}

/* COMPLEXITY: Time O(N) worst case but prunes subtrees outside [low,high];
   Space O(H) recursion stack.
   TIPS/GOTCHAS: The pruning only works because it's a BST — don't apply the
   left/right skip logic to an arbitrary binary tree. Range is inclusive on both ends. */
