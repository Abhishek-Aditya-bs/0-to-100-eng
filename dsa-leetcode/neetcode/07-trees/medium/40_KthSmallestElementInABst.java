/*
Problem 40: Kth Smallest Element In a Bst  [Trees | Medium]
LeetCode: 230 - https://leetcode.com/problems/kth-smallest-element-in-a-bst/

--- PROBLEM STATEMENT ---
Given the root of a binary search tree and an integer k, return the kth smallest value
(1-indexed) of all the values of the nodes in the tree.

Constraints:
- The number of nodes is n, with 1 <= k <= n <= 10^4.
- 0 <= Node.val <= 10^4.

Follow-up: If the BST is modified often (insert/delete) and you need to find the kth
smallest frequently, augment nodes with subtree sizes for O(log n) queries.

Example:
  Input:  root = [3,1,4,null,2], k = 1
  Output: 1
  (Sorted order is 1,2,3,4; the 1st smallest is 1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Traverse the whole tree collecting all values into a list, sort the list, and return the
element at index k-1. Sorting is O(n log n) time and the list uses O(n) space; you also
ignore the BST ordering entirely. It's simple and obviously correct but wastes the
structure that already encodes sorted order.

--- OPTIMAL (how I'd explain it in an interview) ---
An in-order traversal of a BST visits values in ascending order, so the kth node visited
is the answer. Walk in-order with a counter and STOP as soon as the counter reaches k —
no need to traverse the rest. Implement iteratively with a stack (or recursively with an
early exit). This is O(H + k) time and O(H) space, where H is the tree height, and avoids
sorting completely.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class KthSmallestElementInABst {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public int kthSmallest(TreeNode root, int k) {
        // Iterative in-order traversal; the kth popped node is the answer.
        Deque<TreeNode> stack = new ArrayDeque<>();
        TreeNode cur = root;

        while (cur != null || !stack.isEmpty()) {
            // Go as far left as possible, stacking nodes (smaller values are deeper-left).
            while (cur != null) {
                stack.push(cur);
                cur = cur.left;
            }
            cur = stack.pop(); // next smallest in ascending order
            if (--k == 0) return cur.val; // reached the kth; stop early
            cur = cur.right;   // then process the right subtree
        }
        return -1; // unreachable given 1 <= k <= n
    }

    public static void main(String[] args) {
        KthSmallestElementInABst sol = new KthSmallestElementInABst();

        // [3,1,4,null,2]
        TreeNode root = new TreeNode(3);
        root.left = new TreeNode(1);
        root.right = new TreeNode(4);
        root.left.right = new TreeNode(2);

        System.out.println(sol.kthSmallest(root, 1)); // 1
        System.out.println(sol.kthSmallest(root, 3)); // 3
    }
}

/* COMPLEXITY: Time O(H + k), Space O(H) for the stack.
   TIPS/GOTCHAS: In-order yields sorted order; decrement k and return at zero to short-circuit.
   For frequent queries on a mutating tree, augment nodes with subtree counts for O(log n). */
