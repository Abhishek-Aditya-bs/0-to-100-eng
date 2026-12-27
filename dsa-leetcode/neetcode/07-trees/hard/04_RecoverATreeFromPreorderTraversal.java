/*
Problem 04: Recover a Tree From Preorder Traversal  [Trees | Hard]
LeetCode: 1028 - https://leetcode.com/problems/recover-a-tree-from-preorder-traversal/

--- PROBLEM STATEMENT ---
We run a pre-order depth-first traversal of a binary tree. At each step we output
D dashes (where D is the depth of the node) followed by the node's value. The root
node has depth 0; if a node has depth D, its immediate child has depth D + 1. Each
node has either 1 or 2 children. Given the output string S of this traversal,
recover the tree and return its root.

Constraints:
- The number of nodes is in the range [1, 1000].
- 1 <= Node.val <= 10^9.
- It is guaranteed the output S corresponds to a valid binary tree.

Example:
  Input:  S = "1-2--3--4-5--6--7"
  Output: [1,2,5,3,4,6,7]
          Tree:        1
                      / \
                     2   5
                    / \ / \
                   3  4 6  7

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to first parse S into a list of (depth, value) pairs, then
repeatedly scan that list to find, for each node, the next nodes at depth+1 that
belong to it as children, recursing on sublists. Splitting into sublists at each
recursion level and re-scanning is roughly O(n^2) in the worst case (a skewed tree)
and uses extra space for the slices, though it is conceptually straightforward.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: pre-order plus depth lets us use a stack whose size always equals the
current depth path from the root. I parse the string left to right; for each token
I count leading dashes to get the depth D and parse the value. I pop the stack until
its size equals D, so the top is exactly this node's parent. If the parent has no
left child I attach there, otherwise I attach as the right child. Then I push the
new node so it can parent deeper nodes. This is a single O(n) pass over the string
with O(h) stack space.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class RecoverATreeFromPreorderTraversal {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public TreeNode recoverFromPreorder(String traversal) {
        // Stack holds the current root-to-node path; its size equals current depth.
        Deque<TreeNode> stack = new ArrayDeque<>();
        int i = 0, n = traversal.length();

        while (i < n) {
            // 1) Count the leading dashes -> this node's depth.
            int depth = 0;
            while (i < n && traversal.charAt(i) == '-') {
                depth++;
                i++;
            }
            // 2) Parse the (possibly multi-digit) value.
            int val = 0;
            while (i < n && traversal.charAt(i) != '-') {
                val = val * 10 + (traversal.charAt(i) - '0');
                i++;
            }
            TreeNode node = new TreeNode(val);

            // 3) Pop until the stack size equals this node's depth -> top is the parent.
            while (stack.size() > depth) {
                stack.pop();
            }
            // 4) Attach to parent: left first, otherwise right.
            if (!stack.isEmpty()) {
                TreeNode parent = stack.peek();
                if (parent.left == null) parent.left = node;
                else parent.right = node;
            }
            // 5) Push so deeper nodes can find this one as their parent.
            stack.push(node);
        }

        // The bottom of the stack is the root; return it.
        TreeNode root = null;
        while (!stack.isEmpty()) root = stack.pop();
        return root;
    }

    // Pre-order print helper (skip nulls) to verify.
    static void preorder(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        sb.append(node.val).append(' ');
        preorder(node.left, sb);
        preorder(node.right, sb);
    }

    public static void main(String[] args) {
        RecoverATreeFromPreorderTraversal sol = new RecoverATreeFromPreorderTraversal();

        TreeNode r1 = sol.recoverFromPreorder("1-2--3--4-5--6--7");
        StringBuilder sb1 = new StringBuilder();
        preorder(r1, sb1);
        System.out.println("Preorder: " + sb1.toString().trim()); // 1 2 3 4 5 6 7

        TreeNode r2 = sol.recoverFromPreorder("1-401--349---90--88");
        StringBuilder sb2 = new StringBuilder();
        preorder(r2, sb2);
        System.out.println("Preorder: " + sb2.toString().trim()); // 1 401 349 90 88
    }
}

/* COMPLEXITY: Time O(n) single scan of the string, Space O(h) for the stack (h = tree height).
   TIPS/GOTCHAS: Stack size == depth is the trick to find the parent; values can be multi-digit so
   parse digit-by-digit, and attach to .left before .right since the traversal is pre-order. */
