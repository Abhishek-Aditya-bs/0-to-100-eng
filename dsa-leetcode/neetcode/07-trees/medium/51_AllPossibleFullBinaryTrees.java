/*
Problem 51: All Possible Full Binary Trees  [Trees | Medium]
LeetCode: 894 - https://leetcode.com/problems/all-possible-full-binary-trees/

--- PROBLEM STATEMENT ---
Given an integer n, return a list of all possible FULL binary trees with n nodes.
Each node of every tree must have node.val == 0. A full binary tree is one in which
every node has either 0 or 2 children. You may return the answer in any order.
Constraints: 1 <= n <= 20. Node values are all 0.

Example:
  Input: n = 7
  Output: 5 distinct full binary trees (the 5 shapes possible with 7 nodes).
  (For n = 3 there is exactly 1 tree: root with two leaf children.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A full binary tree only exists for odd n (one root + an even number of nodes split
between two subtrees). The naive approach is to recursively try every way of splitting
the remaining n-1 nodes between left and right subtrees, regenerating subtrees from
scratch each time. Without caching, the same subproblem (build all trees of size k) is
recomputed exponentially many times, making it very slow. Time is exponential and the
recursion repeats identical work for repeated subtree sizes.

--- OPTIMAL (how I'd explain it in an interview) ---
Use recursion with memoization on the node count. Trees with n nodes: if n is even
return empty (impossible). For odd n, the root takes 1 node, then for every odd split
i of the left subtree (1, 3, 5, ...), the right gets n-1-i nodes. Combine every left
tree with every right tree by cloning a new root for each pair. Cache results per n so
each size is built once. The number of trees follows the Catalan-like sequence.
*/

import java.util.*;

class AllPossibleFullBinaryTrees {
    // TreeNode helper so the file compiles standalone
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // memo[n] = all full binary trees with n nodes
    private Map<Integer, List<TreeNode>> memo = new HashMap<>();

    public List<TreeNode> allPossibleFBT(int n) {
        if (memo.containsKey(n)) return memo.get(n);   // reuse computed size
        List<TreeNode> result = new ArrayList<>();

        if (n % 2 == 0) {                              // full tree impossible for even n
            memo.put(n, result);
            return result;
        }
        if (n == 1) {                                  // single node tree
            result.add(new TreeNode(0));
            memo.put(n, result);
            return result;
        }

        // root uses 1 node; split remaining n-1 between left (i) and right (n-1-i)
        for (int i = 1; i < n; i += 2) {               // left subtree must be odd-sized
            List<TreeNode> lefts = allPossibleFBT(i);
            List<TreeNode> rights = allPossibleFBT(n - 1 - i);
            // pair every left tree with every right tree under a fresh root
            for (TreeNode l : lefts) {
                for (TreeNode r : rights) {
                    TreeNode root = new TreeNode(0);
                    root.left = l;
                    root.right = r;
                    result.add(root);
                }
            }
        }
        memo.put(n, result);
        return result;
    }

    public static void main(String[] args) {
        AllPossibleFullBinaryTrees sol = new AllPossibleFullBinaryTrees();
        System.out.println("n=7 -> number of trees: " + sol.allPossibleFBT(7).size()); // 5
        System.out.println("n=3 -> number of trees: " + sol.allPossibleFBT(3).size()); // 1
        System.out.println("n=4 -> number of trees: " + sol.allPossibleFBT(4).size()); // 0 (even)
    }
}

/* COMPLEXITY: Time O(2^n) trees in worst case (Catalan growth), Space O(2^n) to store them.
   TIPS/GOTCHAS: Only odd n yields trees; memoize on node count to avoid recomputing sizes. */
