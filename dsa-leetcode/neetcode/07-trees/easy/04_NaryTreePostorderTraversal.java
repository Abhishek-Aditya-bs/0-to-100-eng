/*
Problem 04: N-ary Tree Postorder Traversal  [Trees | Easy]
LeetCode: 590 - https://leetcode.com/problems/n-ary-tree-postorder-traversal/

--- PROBLEM STATEMENT ---
Given the root of an n-ary tree (each node may have any number of children), return the postorder
traversal of its nodes' values. Postorder for an n-ary node = all children (left-to-right), then the node.
Constraints: number of nodes in [0, 10^4]; tree depth <= 1000; values are non-negative.

Example:
  Input:  root = [1, null, 3, 2, 4, null, 5, 6]
          (node 1 has children [3,2,4]; node 3 has children [5,6])
  Output: [5, 6, 3, 2, 4, 1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The baseline is recursion: for each node recurse into every child in order, then append the node's value
after all children are processed. Each node is visited once and each child link followed once, so it's
O(n) time and O(h) recursion-stack space (h = tree height). It's the cleanest mental model; the only
catch is iterating the children list rather than a fixed left/right pair.

--- OPTIMAL (how I'd explain it in an interview) ---
Same generalization of the binary trick: postorder (children..., Node) is the reverse of a "Node then
children right-to-left" preorder. Iteratively I push the root, pop a node, prepend its value to the
result, and push its children left-to-right (so the rightmost child is popped first). The result list,
built by prepending, comes out in true postorder. O(n) time, O(n) space, no recursion depth limit risk.
*/

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;

class NaryTreePostorderTraversal {

    // N-ary node: holds a list of children (LeetCode's standard Node definition).
    static class Node {
        public int val;
        public List<Node> children;
        public Node(int val) { this.val = val; this.children = new ArrayList<>(); }
    }

    // Iterative postorder via reversed traversal + prepend.
    public List<Integer> postorder(Node root) {
        LinkedList<Integer> result = new LinkedList<>();
        if (root == null) return result;

        Deque<Node> stack = new ArrayDeque<>();
        stack.push(root);

        while (!stack.isEmpty()) {
            Node node = stack.pop();
            result.addFirst(node.val);          // prepend -> reverse-order accumulation
            // Push children left-to-right; rightmost ends up on top, popped first.
            for (Node child : node.children) {
                stack.push(child);
            }
        }
        return result;
    }

    public static void main(String[] args) {
        NaryTreePostorderTraversal sol = new NaryTreePostorderTraversal();

        // Build [1, null, 3, 2, 4, null, 5, 6]: 1 -> [3,2,4]; 3 -> [5,6].
        Node root = new Node(1);
        Node n3 = new Node(3), n2 = new Node(2), n4 = new Node(4);
        Node n5 = new Node(5), n6 = new Node(6);
        n3.children.add(n5);
        n3.children.add(n6);
        root.children.add(n3);
        root.children.add(n2);
        root.children.add(n4);

        System.out.println(sol.postorder(root)); // expected [5, 6, 3, 2, 4, 1]
        System.out.println(sol.postorder(null));  // expected []
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (stack + output).
   TIPS/GOTCHAS: Push children LEFT-to-RIGHT here (so rightmost pops first); combined with addFirst it
   yields correct postorder. Recursion risks stack overflow at depth 1000, so iterative is safer. */
