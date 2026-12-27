/*
Problem 10: Subtree of Another Tree  [Trees | Easy]
LeetCode: 572 - https://leetcode.com/problems/subtree-of-another-tree/

--- PROBLEM STATEMENT ---
Given the roots of two binary trees root and subRoot, return true if there is a subtree of root that is
identical (same structure and node values) to subRoot. A subtree of a tree T consists of a node in T and
ALL of that node's descendants. T is considered a subtree of itself.
Constraints: nodes of root in [1, 2000], nodes of subRoot in [1, 1000]; values in [-10^4, 10^4].

Example:
  Input:  root = [3, 4, 5, 1, 2], subRoot = [4, 1, 2]
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Walk every node of root; for each node, run a full "same tree" comparison against subRoot. If any node's
subtree exactly matches subRoot, return true. With m = nodes in root and n = nodes in subRoot, this is
O(m * n) time (a sameTree check up to n at each of m nodes) and O(h) recursion space. This is simple and
usually accepted given the small constraints — it's actually the standard expected answer here.

--- OPTIMAL (how I'd explain it in an interview) ---
For a faster guarantee, serialize both trees into strings using a traversal with explicit null markers
and unique delimiters (e.g., "^val" per node, "#" for null), then check whether subRoot's serialization
is a substring of root's serialization. With a linear-time string matcher (KMP), this is O(m + n) time
and O(m + n) space. The delimiter/null markers are essential so that, e.g., value 12 doesn't spuriously
match value 2. The O(m*n) traversal version is what I'd code unless asked for the optimal.
*/

class SubtreeOfAnotherTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // For each node in root, test whether the subtree rooted there equals subRoot.
    public boolean isSubtree(TreeNode root, TreeNode subRoot) {
        if (subRoot == null) return true;      // empty tree is a subtree of anything
        if (root == null) return false;        // ran out of nodes, can't match non-empty subRoot

        // Match here, OR somewhere in the left subtree, OR in the right subtree.
        if (isSameTree(root, subRoot)) return true;
        return isSubtree(root.left, subRoot) || isSubtree(root.right, subRoot);
    }

    // Standard identical-tree check (structure + values).
    private boolean isSameTree(TreeNode p, TreeNode q) {
        if (p == null && q == null) return true;
        if (p == null || q == null || p.val != q.val) return false;
        return isSameTree(p.left, q.left) && isSameTree(p.right, q.right);
    }

    public static void main(String[] args) {
        SubtreeOfAnotherTree sol = new SubtreeOfAnotherTree();

        // root = [3, 4, 5, 1, 2], subRoot = [4, 1, 2].
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(4);
        root.right = new TreeNode(5);
        root.left.left = new TreeNode(1);
        root.left.right = new TreeNode(2);

        TreeNode subRoot = new TreeNode(4);
        subRoot.left = new TreeNode(1);
        subRoot.right = new TreeNode(2);

        System.out.println(sol.isSubtree(root, subRoot)); // expected true

        // Same root, but subRoot = [4, 1, 2, null, null, 0] -> extra node, not a subtree.
        TreeNode subRoot2 = new TreeNode(4);
        subRoot2.left = new TreeNode(1);
        subRoot2.right = new TreeNode(2);
        subRoot2.right.left = new TreeNode(0); // root's "2" has no children -> mismatch
        System.out.println(sol.isSubtree(root, subRoot2)); // expected false
    }
}

/* COMPLEXITY: Time O(m * n) for the traversal approach (m = root nodes, n = subRoot nodes), Space O(h).
   TIPS/GOTCHAS: A subtree must include ALL descendants, not just a matching value prefix; isSameTree
   enforces that. The string-serialization + KMP approach gets it to O(m + n) if asked. */
