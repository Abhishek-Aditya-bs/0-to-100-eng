/*
Problem 38: Count Good Nodes In Binary Tree  [Trees | Medium]
LeetCode: 1448 - https://leetcode.com/problems/count-good-nodes-in-binary-tree/

--- PROBLEM STATEMENT ---
Given a binary tree root, a node X in the tree is named GOOD if in the path from the root
to X there are no nodes with a value GREATER than X (i.e., X is >= every value on the path
from the root to itself, root included). Return the number of good nodes in the binary tree.

Constraints:
- The number of nodes is in the range [1, 10^5].
- Each node's value is between [-10^4, 10^4].

Example:
  Input:  root = [3,1,4,3,null,1,5]
  Output: 4
  (Good nodes: root 3, the 4, the 3 under 1's left, and the 5. The 1's are blocked by 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every node, walk the explicit path from the root down to that node and check whether
any node on the path exceeds it; count the node if none does. Recomputing each root-to-node
path is O(height) per node, so the total is O(n * height) which is O(n^2) for a skewed tree.
It's straightforward but redundantly re-traverses shared prefixes of paths. Space is O(height).

--- OPTIMAL (how I'd explain it in an interview) ---
Carry the maximum value seen along the current root-to-node path as a parameter during a
single DFS. A node is good iff its value is >= that running max. Recurse into children with
an updated max = max(currentMax, node.val). This visits each node once, computing the answer
in O(n) time with O(height) recursion space, eliminating the repeated path re-walks.
*/

class CountGoodNodesInBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public int goodNodes(TreeNode root) {
        // Root is always good (nothing above it); start max at the smallest possible value.
        return dfs(root, Integer.MIN_VALUE);
    }

    // maxSoFar = greatest value on the path from root down to (but excluding) this node's parent step.
    private int dfs(TreeNode node, int maxSoFar) {
        if (node == null) return 0;

        // This node is good if no ancestor on the path is strictly greater than it.
        int count = (node.val >= maxSoFar) ? 1 : 0;

        // Pass the updated path-max down to both children.
        int newMax = Math.max(maxSoFar, node.val);
        count += dfs(node.left, newMax);
        count += dfs(node.right, newMax);
        return count;
    }

    public static void main(String[] args) {
        CountGoodNodesInBinaryTree sol = new CountGoodNodesInBinaryTree();

        // [3,1,4,3,null,1,5]
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(1);
        root.right = new TreeNode(4);
        root.left.left = new TreeNode(3);
        root.right.left = new TreeNode(1);
        root.right.right = new TreeNode(5);
        System.out.println(sol.goodNodes(root)); // 4

        // Single node is always good.
        System.out.println(sol.goodNodes(new TreeNode(1))); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(height) recursion.
   TIPS/GOTCHAS: "Good" uses >= (equal values still count). Seed the path max with
   Integer.MIN_VALUE so the root always qualifies. */
