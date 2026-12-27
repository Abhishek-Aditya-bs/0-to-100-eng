/*
Problem 45: Unique Binary Search Trees II  [Trees | Medium]
LeetCode: 95 - https://leetcode.com/problems/unique-binary-search-trees-ii/

--- PROBLEM STATEMENT ---
Given an integer n, return all the structurally unique BSTs (binary search trees) which
have exactly n nodes of unique values from 1 to n. Return the answer in any order.
Constraints: 1 <= n <= 8.
Example:
  Input:  n = 3
  Output: [[1,null,2,null,3],[1,null,3,2],[2,1,3],[3,1,null,null,2],[3,2,null,1]]
          (the 5 distinct BST structures over values 1,2,3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually I want every tree, so the "brute" idea is: for each root choice, fully generate
every possible left subtree and every possible right subtree and combine them. Without any
reuse you would regenerate identical subtrees (e.g. all trees over {1} or {4,5}) many times
across different parent contexts, doing a lot of redundant work proportional to repeated
subproblems.

--- OPTIMAL (how I'd explain it in an interview) ---
Recursive divide-and-conquer over a value range [lo, hi]. For each root value i in [lo, hi],
recursively generate ALL valid left subtrees from [lo, i-1] and ALL valid right subtrees
from [i+1, hi], then take the Cartesian product: attach every left to every right under a
fresh root node i. Base case lo > hi returns a list containing a single null (so the product
still runs). The number of trees is Catalan(n), so this is optimal in output size; memoizing
by range can avoid rebuilding identical-shaped subtrees.
*/

import java.util.ArrayList;
import java.util.List;

class UniqueBinarySearchTreesII {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public List<TreeNode> generateTrees(int n) {
        if (n == 0) return new ArrayList<>();
        return build(1, n);
    }

    private List<TreeNode> build(int lo, int hi) {
        List<TreeNode> trees = new ArrayList<>();
        if (lo > hi) {
            trees.add(null);          // empty subtree placeholder so the product still pairs
            return trees;
        }
        for (int i = lo; i <= hi; i++) {                 // try each value as the root
            List<TreeNode> lefts = build(lo, i - 1);     // all left subtrees
            List<TreeNode> rights = build(i + 1, hi);    // all right subtrees
            for (TreeNode l : lefts) {                   // Cartesian product
                for (TreeNode r : rights) {
                    TreeNode root = new TreeNode(i);
                    root.left = l;
                    root.right = r;
                    trees.add(root);
                }
            }
        }
        return trees;
    }

    // Preorder serialization for compact verification.
    private static String preorder(TreeNode n) {
        if (n == null) return "#";
        return n.val + "," + preorder(n.left) + "," + preorder(n.right);
    }

    public static void main(String[] args) {
        UniqueBinarySearchTreesII s = new UniqueBinarySearchTreesII();
        List<TreeNode> res = s.generateTrees(3);
        System.out.println("n=3 produced " + res.size() + " unique BSTs (expect 5):");
        for (TreeNode t : res) System.out.println("  preorder " + preorder(t));

        System.out.println("n=1 produced " + s.generateTrees(1).size() + " (expect 1)");
    }
}

/* COMPLEXITY: Time/Space O(n * Catalan(n)) (dominated by the number of trees produced).
   TIPS/GOTCHAS: The lo>hi base case must return a list holding ONE null, not an empty list,
   otherwise the Cartesian product collapses and you lose half the trees. */
