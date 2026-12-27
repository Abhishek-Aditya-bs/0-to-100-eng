/*
Problem 67: Convert Binary Search Tree to Sorted Doubly Linked List  [Trees | Medium]
LeetCode: 426 - https://leetcode.com/problems/convert-binary-search-tree-to-sorted-doubly-linked-list/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Convert a Binary Search Tree to a sorted Circular Doubly-Linked List in place. For a
doubly-linked list, think of left as the predecessor pointer and right as the successor
pointer. The list must be circular: the predecessor of the first (smallest) element is
the last (largest) element, and the successor of the last element is the first element.
Return the pointer to the smallest element of the linked list. Node type:
    class Node { int val; Node left; Node right; }

Constraints:
 - Number of nodes is in [0, 2000]; -1000 <= Node.val <= 1000; values are unique; valid BST.

Example:
  Input:  root = [4,2,5,1,3]
  Output: A circular DLL in sorted order 1 <-> 2 <-> 3 <-> 4 <-> 5 (and 5 <-> 1 wraps).
  The returned pointer points at node 1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Do an in-order traversal, store all node references in a list, then iterate the list
wiring each node's left to the previous and right to the next, finally connecting the
ends to make it circular. This is O(N) time but uses O(N) extra space for the list, which
defeats the "in place" spirit of the problem even though it is simple to reason about.

--- OPTIMAL (how I'd explain it in an interview) ---
An in-order traversal of a BST yields nodes in sorted order, so I rewire pointers during
that traversal with O(1) extra state. I keep a `prev` pointer (last node visited) and a
`first` pointer (smallest). At each node I link prev.right = node and node.left = prev,
then advance prev. After traversal, first and prev are the smallest and largest nodes;
close the circle with first.left = prev and prev.right = first, and return first. O(N)
time, O(H) recursion stack, no auxiliary array.
*/

class ConvertBinarySearchTreeToSortedDoublyLinkedList {

    // BST / DLL node: left = predecessor, right = successor.
    static class Node {
        int val;
        Node left, right;
        Node(int v) { val = v; }
    }

    private Node first; // smallest node (head of the list)
    private Node prev;  // last node linked so far

    public Node treeToDoublyList(Node root) {
        if (root == null) return null;
        first = null;
        prev = null;
        inorder(root);
        // Close the circle: connect head and tail.
        first.left = prev;
        prev.right = first;
        return first;
    }

    // In-order traversal that wires up the doubly-linked list as it goes.
    private void inorder(Node node) {
        if (node == null) return;
        inorder(node.left);              // visit smaller values first

        if (prev == null) {
            first = node;                // the very first (smallest) node
        } else {
            prev.right = node;           // previous -> current
            node.left = prev;            // current -> previous
        }
        prev = node;                     // current becomes the new previous

        inorder(node.right);             // then larger values
    }

    public static void main(String[] args) {
        ConvertBinarySearchTreeToSortedDoublyLinkedList sol =
                new ConvertBinarySearchTreeToSortedDoublyLinkedList();

        // BST:      4
        //          / \
        //         2   5
        //        / \
        //       1   3
        Node root = new Node(4);
        root.left = new Node(2);
        root.right = new Node(5);
        root.left.left = new Node(1);
        root.left.right = new Node(3);

        Node head = sol.treeToDoublyList(root);

        // Walk forward exactly N steps to show the sorted circular list.
        StringBuilder fwd = new StringBuilder();
        Node cur = head;
        for (int i = 0; i < 5; i++) { fwd.append(cur.val).append(' '); cur = cur.right; }
        System.out.println("Forward:  " + fwd.toString().trim());   // 1 2 3 4 5
        System.out.println("Wraps to head? " + (cur == head));      // true (circular)

        // Walk backward from head (head.left is the largest) to confirm linkage.
        StringBuilder bwd = new StringBuilder();
        Node back = head.left;
        for (int i = 0; i < 5; i++) { bwd.append(back.val).append(' '); back = back.left; }
        System.out.println("Backward: " + bwd.toString().trim());   // 5 4 3 2 1
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack (no extra array).
   TIPS/GOTCHAS: Track `first` and `prev` as fields so they survive recursion. Wire links
   DURING the in-order visit, then close the circle once at the end. Handle the empty-tree
   case (return null) before dereferencing `first`/`prev`. */
