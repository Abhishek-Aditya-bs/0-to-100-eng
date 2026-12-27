/*
Problem 25: Reverse Odd Levels of Binary Tree  [Trees | Medium]
LeetCode: 2415 - https://leetcode.com/problems/reverse-odd-levels-of-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a PERFECT binary tree, reverse the node values at each odd level of
the tree. The root is at level 0, its children at level 1, and so on. After reversing,
return the root. (A perfect binary tree has all leaves at the same level and every
parent has two children.)
Constraints: nodes in [1, 2^14]; 0 <= Node.val <= 10^5; tree is perfect.
Example:
  Input: root = [2,3,5,8,13,21,34]
  Output: [2,5,3,8,13,21,34]   (level 1 [3,5] -> [5,3]; level 2 unchanged)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach: BFS level by level, and for each odd level collect the node references
into a list, reverse the list of VALUES, and write them back onto the same nodes in
order. This is O(n) time and O(w) space for the widest level (~n/2). It's perfectly
correct but uses extra collections and an explicit reversal step per odd level.

--- OPTIMAL (how I'd explain it in an interview) ---
Exploit the perfect-tree symmetry: process pairs of subtrees that are mirror images of
each other. Do a DFS taking the left and right children of two symmetric nodes
simultaneously. At each even-to-odd boundary, swap the values of the two symmetric
nodes (left.left with right.right is wrong — we swap the two nodes that occupy mirrored
positions on the level). Recurse with (left.left, right.right) and (left.right,
right.left). Toggle a level flag so we only swap on odd levels. O(n) time, O(h) space.
*/

class ReverseOddLevelsOfBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode left, TreeNode right) {
            this.val = val; this.left = left; this.right = right;
        }
    }

    public TreeNode reverseOddLevels(TreeNode root) {
        // Start the symmetric DFS on root's two children; they sit on level 1 (odd)
        if (root != null) dfs(root.left, root.right, 1);
        return root;
    }

    // a and b are the mirrored node pair on the current level
    private void dfs(TreeNode a, TreeNode b, int level) {
        if (a == null || b == null) return; // reached past leaves (perfect tree => both null)

        if (level % 2 == 1) {               // odd level: swap the mirrored values
            int tmp = a.val; a.val = b.val; b.val = tmp;
        }
        // Recurse keeping mirror symmetry: outer-with-outer, inner-with-inner
        dfs(a.left, b.right, level + 1);
        dfs(a.right, b.left, level + 1);
    }

    private static void inorder(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        inorder(node.left, sb);
        sb.append(node.val).append(' ');
        inorder(node.right, sb);
    }

    public static void main(String[] args) {
        ReverseOddLevelsOfBinaryTree sol = new ReverseOddLevelsOfBinaryTree();

        // Build perfect tree [2,3,5,8,13,21,34]
        TreeNode root = new TreeNode(2,
            new TreeNode(3, new TreeNode(8), new TreeNode(13)),
            new TreeNode(5, new TreeNode(21), new TreeNode(34)));

        sol.reverseOddLevels(root);
        // Level order should be: 2 | 5 3 | 8 13 21 34
        System.out.println("Root: " + root.val);                       // 2
        System.out.println("L1: " + root.left.val + " " + root.right.val); // 5 3
        StringBuilder sb = new StringBuilder();
        inorder(root, sb);
        System.out.println("Inorder: " + sb.toString().trim());        // 8 5 13 2 21 3 34
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion (h = log n for a perfect tree).
   TIPS/GOTCHAS: Tree is guaranteed perfect, so the two recursion pointers stay in sync
   and both hit null together. Swap VALUES of mirrored nodes; don't rewire pointers. */
