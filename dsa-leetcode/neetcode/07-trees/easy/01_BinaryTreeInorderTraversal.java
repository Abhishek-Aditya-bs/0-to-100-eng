/*
Problem 01: Binary Tree Inorder Traversal  [Trees | Easy]
LeetCode: 94 - https://leetcode.com/problems/binary-tree-inorder-traversal/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return the inorder traversal of its nodes' values.
Inorder = Left subtree, then Node, then Right subtree.
Constraints: number of nodes in [0, 100]; node values in [-100, 100].

Example:
  Input:  root = [1, null, 2, 3]   (1 -> right=2, 2 -> left=3)
  Output: [1, 3, 2]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The most natural approach is plain recursion: recurse left, visit the current node, recurse right,
appending values to a result list. This is O(n) time since each node is touched once, and O(h) space
for the recursion call stack where h is the tree height (O(n) worst case for a skewed tree). It is
clean and correct, but interviewers often want to see the iterative version too, so I treat recursion
as the "baseline" and the explicit-stack iteration as the more impressive answer.

--- OPTIMAL (how I'd explain it in an interview) ---
I simulate the recursion with an explicit stack so there is no hidden call stack. Starting at the root,
I push nodes while walking all the way left; when I can't go left, I pop a node, record its value
(that's the "visit" step), then move to its right child and repeat the left-descent. This visits nodes
in Left-Node-Right order, giving O(n) time and O(h) space. Same asymptotics as recursion but explicit
control, which is the version interviewers like to discuss.
*/

import java.util.ArrayList;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;

class BinaryTreeInorderTraversal {

    // Minimal binary tree node so the file compiles on its own.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // Iterative inorder using an explicit stack.
    public List<Integer> inorderTraversal(TreeNode root) {
        List<Integer> result = new ArrayList<>();
        Deque<TreeNode> stack = new ArrayDeque<>();
        TreeNode curr = root;

        // Continue while there is a node to process or nodes pending on the stack.
        while (curr != null || !stack.isEmpty()) {
            // Walk as far left as possible, stacking each node on the way.
            while (curr != null) {
                stack.push(curr);
                curr = curr.left;
            }
            // No more left children: pop the deepest-left node and visit it.
            curr = stack.pop();
            result.add(curr.val);   // record value in Left-Node-Right order
            // Now explore the right subtree of the node we just visited.
            curr = curr.right;
        }
        return result;
    }

    public static void main(String[] args) {
        BinaryTreeInorderTraversal sol = new BinaryTreeInorderTraversal();

        // Build [1, null, 2, 3]: root 1 with right child 2, and 2 has left child 3.
        TreeNode root = new TreeNode(1);
        root.right = new TreeNode(2);
        root.right.left = new TreeNode(3);

        System.out.println(sol.inorderTraversal(root)); // expected [1, 3, 2]

        // Empty tree edge case.
        System.out.println(sol.inorderTraversal(null));  // expected []
    }
}

/* COMPLEXITY: Time O(n), Space O(h) for the stack (O(n) worst case, O(log n) balanced).
   TIPS/GOTCHAS: Don't forget to push-left BEFORE visiting; visiting happens on pop, not on push. */
