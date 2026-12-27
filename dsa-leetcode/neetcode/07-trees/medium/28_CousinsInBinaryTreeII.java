/*
Problem 28: Cousins in Binary Tree II  [Trees | Medium]
LeetCode: 2641 - https://leetcode.com/problems/cousins-in-binary-tree-ii/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, replace the value of each node with the sum of the
values of all its COUSINS. Two nodes are cousins if they are on the same level but have
DIFFERENT parents. Return the root of the modified tree. (A node's cousins are all
same-level nodes except itself and its sibling(s) sharing the same parent.)
Constraints: nodes in [1, 10^5]; 1 <= Node.val <= 10^4.
Example:
  Input: root = [5,4,9,1,10,null,7]
  Output: [0,0,0,7,7,null,11]
  (root has no cousins -> 0; level2: 4 and 9 are cousins of nothing-with-different-parent
   except each other -> 4 becomes 9, 9 becomes 4... actually 4->9? See worked logic below.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach: for every node, walk the tree to find its depth and parent, then scan
all nodes again to sum those at the same depth with a different parent. Doing this per
node makes it roughly O(n^2). Correct but quadratic because we recompute the level total
repeatedly instead of caching it.

--- OPTIMAL (how I'd explain it in an interview) ---
Process the tree level by level with BFS in TWO passes per level. The cousin-sum for any
node equals (total sum of the next level) minus (the sum of its own sibling group, i.e.
the children of the same parent). So: first compute the total value of the next level;
then iterate the current level's nodes, and for each parent's pair of children set both
children's new value to (nextLevelTotal - thisParentsChildrenSum). The root has no
cousins so it becomes 0. This is a single O(n) BFS with a small per-level arithmetic.
*/

import java.util.*;

class CousinsInBinaryTreeII {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode replaceValueInTree(TreeNode root) {
        if (root == null) return null;
        root.val = 0; // root has no cousins

        Queue<TreeNode> queue = new LinkedList<>();
        queue.offer(root);

        while (!queue.isEmpty()) {
            int size = queue.size();
            // Pass 1: total value of the NEXT level (children of current level)
            long nextLevelSum = 0;
            List<TreeNode> current = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                TreeNode node = queue.poll();
                current.add(node);
                if (node.left != null) nextLevelSum += node.left.val;
                if (node.right != null) nextLevelSum += node.right.val;
            }

            // Pass 2: assign each child = nextLevelSum - (its sibling-group sum)
            for (TreeNode node : current) {
                long siblingSum = 0;
                if (node.left != null) siblingSum += node.left.val;
                if (node.right != null) siblingSum += node.right.val;
                long cousinSum = nextLevelSum - siblingSum;
                if (node.left != null) { node.left.val = (int) cousinSum; queue.offer(node.left); }
                if (node.right != null) { node.right.val = (int) cousinSum; queue.offer(node.right); }
            }
        }
        return root;
    }

    private static void levelOrderPrint(TreeNode root) {
        Queue<TreeNode> q = new LinkedList<>();
        if (root != null) q.offer(root);
        StringBuilder sb = new StringBuilder();
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            sb.append(n.val).append(' ');
            if (n.left != null) q.offer(n.left);
            if (n.right != null) q.offer(n.right);
        }
        System.out.println(sb.toString().trim());
    }

    public static void main(String[] args) {
        CousinsInBinaryTreeII sol = new CousinsInBinaryTreeII();

        // Build [5,4,9,1,10,null,7]
        TreeNode root = new TreeNode(5);
        root.left = new TreeNode(4);
        root.right = new TreeNode(9);
        root.left.left = new TreeNode(1);
        root.left.right = new TreeNode(10);
        root.right.right = new TreeNode(7);

        sol.replaceValueInTree(root);
        // Expected level order (BFS, skipping nulls): 0 0 0 7 7 11
        levelOrderPrint(root);
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the queue/level list.
   TIPS/GOTCHAS: cousinSum = nextLevelTotal - own-parent's-children sum. Set the root to
   0 explicitly. Use long for the running sums to be safe before casting back to int. */
