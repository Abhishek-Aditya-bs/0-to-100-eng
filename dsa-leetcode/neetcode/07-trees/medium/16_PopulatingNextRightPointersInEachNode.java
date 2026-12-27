/*
Problem 16: Populating Next Right Pointers In Each Node  [Trees | Medium]
LeetCode: 116 - https://leetcode.com/problems/populating-next-right-pointers-in-each-node/

--- PROBLEM STATEMENT ---
You are given a PERFECT binary tree where all leaves are on the same level and every parent has two
children. Each node has an extra pointer 'next'. Populate each next pointer to point to its next node
to the RIGHT on the same level. If there is no next node to the right, next should be null.
Initially all next pointers are null.

Constraints:
  - Number of nodes is in [0, 2^12 - 1].
  - -1000 <= Node.val <= 1000.
Follow-up: Use only constant extra space (recursion stack does not count as extra).

Example:
  Input:  root = [1, 2, 3, 4, 5, 6, 7]
  Output: [1,#, 2,3,#, 4,5,6,7,#]
  Explanation: '#' marks the end of each level. 1->null; 2->3->null; 4->5->6->7->null.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Do a level-order BFS with a queue; for each level, link every node's next to the node dequeued
after it (and the last node's next to null). This is correct and O(n) time, but it uses O(width)
= O(n) queue space, which violates the constant-space follow-up.

--- OPTIMAL (how I'd explain it in an interview) ---
Exploit that the tree is PERFECT and that once a level's next pointers are set, we can traverse
that level like a linked list to wire up the next level — using only the pointers already in the
tree. Keep a 'leftmost' pointer to the start of the current level; walk it with a 'head' pointer
setting head.left.next = head.right, and head.right.next = head.next.left (when head.next exists).
Then descend to leftmost.left. O(n) time, O(1) extra space.
*/

class PopulatingNextRightPointersInEachNode {

    static class Node {
        public int val;
        public Node left, right, next;
        public Node() {}
        public Node(int val) { this.val = val; }
        public Node(int val, Node left, Node right, Node next) {
            this.val = val; this.left = left; this.right = right; this.next = next;
        }
    }

    public Node connect(Node root) {
        Node leftmost = root; // start of the current level
        while (leftmost != null && leftmost.left != null) { // perfect tree: left==null means leaves
            Node head = leftmost; // iterate across the current level via existing next pointers
            while (head != null) {
                head.left.next = head.right;            // link a node's two children
                if (head.next != null) {                 // bridge to the next parent's children
                    head.right.next = head.next.left;
                }
                head = head.next;                        // move right along the current level
            }
            leftmost = leftmost.left; // drop down to the leftmost node of the next level
        }
        return root;
    }

    public static void main(String[] args) {
        PopulatingNextRightPointersInEachNode sol = new PopulatingNextRightPointersInEachNode();

        // Build perfect tree [1,2,3,4,5,6,7]
        Node n4 = new Node(4), n5 = new Node(5), n6 = new Node(6), n7 = new Node(7);
        Node n2 = new Node(2, n4, n5, null), n3 = new Node(3, n6, n7, null);
        Node root = new Node(1, n2, n3, null);

        sol.connect(root);

        // Print each level using next pointers, ending with '#'.
        StringBuilder sb = new StringBuilder();
        Node levelStart = root;
        while (levelStart != null) {
            Node cur = levelStart;
            while (cur != null) { sb.append(cur.val).append(" -> "); cur = cur.next; }
            sb.append("#  ");
            levelStart = levelStart.left;
        }
        System.out.println(sb.toString().trim()); // 1 -> #  2 -> 3 -> #  4 -> 5 -> 6 -> 7 -> #
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (no queue).
   TIPS/GOTCHAS: Works only because the tree is PERFECT (every node has 0 or 2 children, all leaves
   same level). For LC 117 (NOT perfect), you must use a dummy-head pointer to thread the next level.
   Check head.next before dereferencing head.next.left. */
