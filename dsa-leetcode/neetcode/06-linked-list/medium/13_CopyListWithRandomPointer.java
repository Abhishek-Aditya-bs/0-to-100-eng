/*
Problem 13: Copy List With Random Pointer  [Linked List | Medium]
LeetCode: 138 - https://leetcode.com/problems/copy-list-with-random-pointer/

--- PROBLEM STATEMENT ---
A linked list of length n is given where each node has a `next` pointer and an additional
`random` pointer that can point to any node in the list or to null. Construct a DEEP COPY of
the list: the copy consists of brand-new nodes whose val matches the original and whose next
and random pointers point to nodes in the new list (never to the original). Return the head
of the copied list.
Constraints: 0 <= n <= 1000; -1e4 <= Node.val <= 1e4; random points to a node or null.

Example:
  Input:  head = [[7,null],[13,0],[11,4],[10,2],[1,0]]
          (each pair = [val, index-that-random-points-to])
  Output: a deep copy with identical structure and random links.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Use a HashMap from each original node to its corresponding new node. First pass: create a
clone for every original node and store the mapping. Second pass: for each original node, wire
clone.next = map[orig.next] and clone.random = map[orig.random]. This is O(n) time but O(n)
extra space for the map. Clean and easy to reason about.

--- OPTIMAL (how I'd explain it in an interview) ---
Achieve O(1) extra space with the interleaving trick. Pass 1: insert each clone right after
its original (A -> A' -> B -> B' ...). Pass 2: set each clone's random via
orig.next.random = orig.random.next (the clone of the node that random points to sits right
after it). Pass 3: detach the cloned nodes to restore the original list and build the copy.
O(n) time, O(1) extra space (excluding output).
*/

class CopyListWithRandomPointer {

    static class Node {
        int val;
        Node next;
        Node random;
        Node(int val) { this.val = val; }
    }

    public Node copyRandomList(Node head) {
        if (head == null) return null;

        // Pass 1: interleave clones: A -> A' -> B -> B' -> ...
        Node cur = head;
        while (cur != null) {
            Node clone = new Node(cur.val);
            clone.next = cur.next; // clone points to original's next
            cur.next = clone;      // original now points to its clone
            cur = clone.next;      // jump to next original
        }

        // Pass 2: assign random pointers for clones.
        cur = head;
        while (cur != null) {
            // cur.next is the clone; cur.random.next is the clone of cur.random
            if (cur.random != null) cur.next.random = cur.random.next;
            cur = cur.next.next; // skip clone to reach next original
        }

        // Pass 3: separate the two interleaved lists, restoring the original.
        Node dummy = new Node(0);
        Node copyTail = dummy;
        cur = head;
        while (cur != null) {
            Node clone = cur.next;
            cur.next = clone.next;       // restore original list
            copyTail.next = clone;       // append clone to copy list
            copyTail = clone;
            cur = cur.next;
        }
        return dummy.next;
    }

    public static void main(String[] args) {
        CopyListWithRandomPointer sol = new CopyListWithRandomPointer();

        // Build: 7 -> 13 -> 11 -> 10 -> 1
        Node n7 = new Node(7), n13 = new Node(13), n11 = new Node(11), n10 = new Node(10), n1 = new Node(1);
        n7.next = n13; n13.next = n11; n11.next = n10; n10.next = n1;
        // random links
        n7.random = null; n13.random = n7; n11.random = n1; n10.random = n11; n1.random = n7;

        Node copy = sol.copyRandomList(n7);

        // Print each copied node's val and the val its random points to (or "null")
        StringBuilder sb = new StringBuilder();
        for (Node c = copy; c != null; c = c.next) {
            sb.append("[").append(c.val).append(",")
              .append(c.random == null ? "null" : c.random.val).append("] ");
        }
        System.out.println(sb.toString().trim());
        // Expected: [7,null] [13,7] [11,1] [10,11] [1,7]

        // Verify deep copy: copy head must be a different object than original head
        System.out.println("Is deep copy: " + (copy != n7));
    }
}

/* COMPLEXITY: Time O(n) three passes, Space O(1) extra (excluding the returned copy).
   TIPS/GOTCHAS: The interleaving trick assumes you can mutate the original list; always
   restore it in pass 3. If allowed O(n) space, the HashMap (orig -> clone) version is simpler
   and harder to get wrong. */
