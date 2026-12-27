/*
Problem 54: Binary Search Tree Iterator  [Trees | Medium]
LeetCode: 173 - https://leetcode.com/problems/binary-search-tree-iterator/

--- PROBLEM STATEMENT ---
Implement the BSTIterator class that represents an iterator over the in-order traversal
of a binary search tree:
  BSTIterator(TreeNode root) initializes the object; pointer starts before the smallest.
  boolean hasNext()  returns true if there is a next number in in-order traversal.
  int next()         moves the pointer right and returns the next (next-smallest) number.
next() and hasNext() should run in average O(1) time and use O(h) memory, where h is the
tree height. You may assume next() is only called when a next number exists.
Constraints: nodes in [1, 1e5]; 0 <= Node.val <= 1e6; at most 1e5 calls to hasNext/next.

Example:
  Input: ["BSTIterator","next","next","hasNext","next","hasNext"]
         [[ [7,3,15,null,null,9,20] ], [], [], [], [], []]
  Output: [null, 3, 7, true, 9, true]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest design is to fully flatten the BST: run a complete in-order traversal in the
constructor, store all values in a list, and keep an index. next() returns list[index++]
and hasNext() checks the index. This gives O(1) per call but uses O(n) memory up front,
violating the O(h) space requirement, and pays O(n) work eagerly in the constructor even
if the caller only needs a few elements.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a controlled (lazy) in-order traversal with an explicit stack holding only the path of
left-spine nodes, which is at most O(h) deep. The constructor pushes all left children
from the root. next() pops the top (the current smallest), then pushes the left spine of
its right child. hasNext() just checks if the stack is non-empty. Each node is pushed and
popped exactly once, so next() is amortized O(1) and memory stays O(h).
*/

import java.util.*;

class BinarySearchTreeIterator {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    // ----- The required class API -----
    static class BSTIterator {
        private Deque<TreeNode> stack = new ArrayDeque<>();

        public BSTIterator(TreeNode root) {
            pushLeftSpine(root);                 // seed stack with leftmost path
        }

        public int next() {
            TreeNode node = stack.pop();         // top is the next-smallest unvisited node
            pushLeftSpine(node.right);           // its successors live in the right subtree's left spine
            return node.val;
        }

        public boolean hasNext() {
            return !stack.isEmpty();
        }

        // push a node and all of its left descendants
        private void pushLeftSpine(TreeNode node) {
            while (node != null) {
                stack.push(node);
                node = node.left;
            }
        }
    }

    public static void main(String[] args) {
        // Build: [7,3,15,null,null,9,20]
        TreeNode root = new TreeNode(7);
        root.left = new TreeNode(3);
        root.right = new TreeNode(15);
        root.right.left = new TreeNode(9);
        root.right.right = new TreeNode(20);

        BSTIterator it = new BSTIterator(root);
        System.out.println(it.next());     // 3
        System.out.println(it.next());     // 7
        System.out.println(it.hasNext());  // true
        System.out.println(it.next());     // 9
        System.out.println(it.hasNext());  // true
        System.out.println(it.next());     // 15
        System.out.println(it.next());     // 20
        System.out.println(it.hasNext());  // false
    }
}

/* COMPLEXITY: Time amortized O(1) per next()/hasNext(), Space O(h) for the stack.
   TIPS/GOTCHAS: Push only the left spine lazily; do not flatten the whole tree (would be O(n) space). */
