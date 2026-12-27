/*
Problem 65: Inorder Successor in BST II  [Trees | Medium]
LeetCode: 510 - https://leetcode.com/problems/inorder-successor-in-bst-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a node in a binary search tree, return the in-order successor of that node, or
null if it has none. The successor of a node is the node with the smallest key greater
than node.val. You have direct access to the node but NOT to the root of the tree.
Each node has a reference to its parent. The Node type is:
    class Node { int val; Node left; Node right; Node parent; }

Constraints:
 - The given node exists in a valid BST; all keys are distinct.
Follow up: solve it without ever looking up a node's value.

Example:
  Input:  tree = [2,1,3], node = 1     Output: 2   (1's in-order successor is 2)
  Input:  tree = [5,3,6,2,4,null,null,1], node = 6   Output: null (6 is the maximum)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Without the root I could first climb parent pointers to reach the root, then do a full
in-order traversal collecting nodes, and finally return the node right after the given
one. That ignores the BST/parent structure entirely and costs O(N) time and O(N) space —
far more than needed for what is fundamentally a local navigation problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Two cases. (1) If the node has a right child, the successor is the leftmost node of that
right subtree: go right once, then keep going left. (2) If there is no right child, the
successor is the nearest ancestor for which the node lies in its LEFT subtree: walk up
via parent pointers while the current node is its parent's RIGHT child; the first parent
where we are a left child (or null at the root) is the answer. This uses only structure,
no value comparisons, in O(h) time and O(1) space.
*/

class InorderSuccessorInBstII {

    // Node with a parent pointer, as required by this problem.
    static class Node {
        int val;
        Node left, right, parent;
        Node(int v) { val = v; }
    }

    public Node inorderSuccessor(Node node) {
        // Case 1: right subtree exists -> leftmost node of that subtree.
        if (node.right != null) {
            node = node.right;
            while (node.left != null) node = node.left;
            return node;
        }
        // Case 2: no right child -> climb until we are a LEFT child of our parent.
        while (node.parent != null && node == node.parent.right) {
            node = node.parent;
        }
        return node.parent; // first ancestor we ascend to via a left link, or null
    }

    public static void main(String[] args) {
        InorderSuccessorInBstII sol = new InorderSuccessorInBstII();

        // BST:        5
        //           /   \
        //          3     6
        //         / \
        //        2   4
        //       /
        //      1
        Node n5 = new Node(5), n3 = new Node(3), n6 = new Node(6),
             n2 = new Node(2), n4 = new Node(4), n1 = new Node(1);
        n5.left = n3; n3.parent = n5;
        n5.right = n6; n6.parent = n5;
        n3.left = n2; n2.parent = n3;
        n3.right = n4; n4.parent = n3;
        n2.left = n1; n1.parent = n2;

        // In-order: 1 2 3 4 5 6
        Node s1 = sol.inorderSuccessor(n3); // right subtree -> leftmost = 4
        System.out.println("successor(3) = " + (s1 == null ? "null" : s1.val)); // 4
        Node s2 = sol.inorderSuccessor(n4); // no right child, climb -> 5
        System.out.println("successor(4) = " + (s2 == null ? "null" : s2.val)); // 5
        Node s3 = sol.inorderSuccessor(n6); // maximum -> null
        System.out.println("successor(6) = " + (s3 == null ? "null" : s3.val)); // null
    }
}

/* COMPLEXITY: Time O(h) (h = tree height), Space O(1).
   TIPS/GOTCHAS: No root access — you must rely on parent pointers. Don't compare values;
   the relationship (am I my parent's right child?) is what drives the upward walk. The
   maximum node correctly returns null because we reach the root with parent == null. */
