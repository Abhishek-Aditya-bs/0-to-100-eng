/*
Problem 12: Merge Two Binary Trees  [Trees | Easy]
LeetCode: 617 - https://leetcode.com/problems/merge-two-binary-trees/

--- PROBLEM STATEMENT ---
You are given the roots of two binary trees root1 and root2. Imagine overlaying
one tree on the other; some nodes overlap and some do not. Merge the two trees
into a new tree: if two nodes overlap, sum their values into the merged node;
otherwise the non-null node (from whichever tree) is used as the node of the new
tree. Return the merged tree.
Constraints: number of nodes in each tree is in [0, 2000]; -10^4 <= Node.val <= 10^4.
Example:
  Input:  root1 = [1,3,2,5], root2 = [2,1,3,null,4,null,7]
  Output: [3,4,5,5,4,null,7]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't a meaningfully "brute" version here beyond the recursion itself, but
a clumsy approach would be to serialize both trees by position (e.g. into arrays
indexed by node position), pad missing slots, add elementwise, then rebuild a
tree from the merged array. That wastes O(2^H) space for sparse trees because a
positional array blows up exponentially with height. We avoid that entirely.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse over both trees in lockstep. If either node is null, return the other
node (nothing to merge against). Otherwise create/reuse a node whose value is the
sum of both nodes' values, then recursively merge the left children together and
the right children together. This visits each node of both trees once. I reuse
root1 in place to avoid extra allocation, which is allowed since we return a tree.
*/

class MergeTwoBinaryTrees {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public TreeNode mergeTrees(TreeNode root1, TreeNode root2) {
        if (root1 == null) return root2;        // nothing in tree1 here -> take tree2 node
        if (root2 == null) return root1;        // nothing in tree2 here -> take tree1 node
        root1.val += root2.val;                 // overlap: sum the two values (reuse root1)
        root1.left = mergeTrees(root1.left, root2.left);   // merge left subtrees
        root1.right = mergeTrees(root1.right, root2.right); // merge right subtrees
        return root1;
    }

    private static void printLevelOrder(TreeNode root) {
        java.util.Queue<TreeNode> q = new java.util.LinkedList<>();
        q.add(root);
        StringBuilder sb = new StringBuilder("[");
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            if (n == null) { sb.append("null,"); continue; }
            sb.append(n.val).append(",");
            q.add(n.left);
            q.add(n.right);
        }
        System.out.println(sb.toString().replaceAll("(,null)+$", "") + "]");
    }

    public static void main(String[] args) {
        MergeTwoBinaryTrees sol = new MergeTwoBinaryTrees();

        // root1 = [1,3,2,5]
        TreeNode r1 = new TreeNode(1,
                new TreeNode(3, new TreeNode(5), null),
                new TreeNode(2));
        // root2 = [2,1,3,null,4,null,7]
        TreeNode r2 = new TreeNode(2,
                new TreeNode(1, null, new TreeNode(4)),
                new TreeNode(3, null, new TreeNode(7)));

        TreeNode merged = sol.mergeTrees(r1, r2);
        printLevelOrder(merged); // [3,4,5,5,4,null,7]
    }
}

/* COMPLEXITY: Time O(min(N1,N2)) — recursion stops as soon as one branch is null
   so only overlapping nodes are processed; Space O(min(H1,H2)) recursion stack.
   TIPS/GOTCHAS: Returning the non-null subtree on null short-circuits whole
   branches (don't keep recursing into a missing tree). In-place reuse mutates
   root1; allocate a fresh node if the inputs must be preserved. */
