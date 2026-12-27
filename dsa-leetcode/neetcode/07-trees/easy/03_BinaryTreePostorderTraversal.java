/*
Problem 03: Binary Tree Postorder Traversal  [Trees | Easy]
LeetCode: 145 - https://leetcode.com/problems/binary-tree-postorder-traversal/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the postorder traversal of its nodes' values.
Postorder = Left subtree, then Right subtree, then Node.
Constraints: number of nodes in [0, 100]; node values in [-100, 100].

Example:
  Input:  root = [1, null, 2, 3]   (1 -> right=2, 2 -> left=3)
  Output: [3, 2, 1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursion is the baseline: recurse left, recurse right, then visit the node, appending its value last.
O(n) time, O(h) recursion-stack space. Genuine iterative postorder is the trickiest of the three orders
because a node must be visited only after BOTH its children, so a single pop-and-visit stack scheme
doesn't directly work; that's why I prefer the clever reversed-preorder trick iteratively.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: postorder (Left-Right-Node) is the reverse of a modified preorder (Node-Right-Left). So I
do an iterative preorder but push LEFT before RIGHT (instead of right before left), which yields
Node-Right-Left, and I prepend each visited value to the front of the result (or append then reverse).
The final list is exactly Left-Right-Node. This is O(n) time and O(h) space, and it sidesteps the
two-children-before-parent bookkeeping that makes naive iterative postorder painful.
*/

import java.util.LinkedList;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;

class BinaryTreePostorderTraversal {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // Iterative postorder via reversed (Node-Right-Left) traversal.
    public List<Integer> postorderTraversal(TreeNode root) {
        LinkedList<Integer> result = new LinkedList<>(); // LinkedList lets us addFirst in O(1)
        if (root == null) return result;

        Deque<TreeNode> stack = new ArrayDeque<>();
        stack.push(root);

        while (!stack.isEmpty()) {
            TreeNode node = stack.pop();
            result.addFirst(node.val);  // prepend -> builds reverse of Node-Right-Left = Left-Right-Node
            // Push LEFT then RIGHT so RIGHT is processed first -> produces Node-Right-Left order.
            if (node.left != null) stack.push(node.left);
            if (node.right != null) stack.push(node.right);
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreePostorderTraversal sol = new BinaryTreePostorderTraversal();

        // Build [1, null, 2, 3].
        TreeNode root = new TreeNode(1);
        root.right = new TreeNode(2);
        root.right.left = new TreeNode(3);

        System.out.println(sol.postorderTraversal(root)); // expected [3, 2, 1]
        System.out.println(sol.postorderTraversal(null));  // expected []
    }
}

/* COMPLEXITY: Time O(n), Space O(h) for the stack + O(n) output (O(n) worst case stack).
   TIPS/GOTCHAS: addFirst + push(left)-then-push(right) is the trick; mirror of preorder, then reversed. */
