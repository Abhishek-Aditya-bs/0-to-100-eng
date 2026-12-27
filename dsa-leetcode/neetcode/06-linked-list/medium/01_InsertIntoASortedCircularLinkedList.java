/*
Problem 01: Insert into a Sorted Circular Linked List  [Linked List | Medium]
LeetCode: 708 - https://leetcode.com/problems/insert-into-a-sorted-circular-linked-list/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a node from a Circular Linked List which is sorted in non-descending order,
insert a new value insertVal into the list so that it remains sorted. The given
node can be any single node in the list and may not necessarily be the smallest
value. Return a reference to a node in the list after insertion (the inserted node).
If the list is empty (the given node is null), create a new single-node circular
list whose next points to itself, and return that node.

Constraints:
- 0 <= number of nodes <= 5*10^4
- -10^6 <= Node.val, insertVal <= 10^6

Example:
Input:  head = [3,4,1] (circular: 3->4->1->3...), insertVal = 2
Output: [3,4,1,2] (2 inserted between 1 and 3, list stays sorted)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to copy all node values into an array, append insertVal, sort the
array, then rebuild a brand new circular linked list from the sorted array. That is
O(n log n) time for the sort and O(n) extra space for the array. It works but throws
away the structure we were given and does far more work than necessary, since the
list is already sorted and we only need to splice one node into the right gap.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk one full loop starting from head looking at each adjacent pair (cur, cur.next).
Insert when one of three conditions holds: (1) insertVal fits between cur and cur.next
(cur.val <= insertVal <= cur.next.val); (2) we are at the boundary where the list
wraps (cur.val > cur.next.val) and insertVal is >= the max or <= the min; or (3) we
looped all the way back to head meaning all values are equal — insert anywhere. This
is a single O(n) pass with O(1) extra space.
*/

class InsertIntoASortedCircularLinkedList {

    // Circular-list node
    static class Node {
        int val;
        Node next;
        Node() {}
        Node(int val) { this.val = val; }
        Node(int val, Node next) { this.val = val; this.next = next; }
    }

    public Node insert(Node head, int insertVal) {
        Node toInsert = new Node(insertVal);

        // Case: empty list -> single node pointing to itself
        if (head == null) {
            toInsert.next = toInsert;
            return toInsert;
        }

        Node cur = head;
        while (true) {
            // Case 1: value fits in the ascending gap between cur and cur.next
            if (cur.val <= insertVal && insertVal <= cur.next.val) {
                break;
            }
            // Case 2: we are at the wrap point (largest -> smallest)
            else if (cur.val > cur.next.val) {
                // insertVal is a new max (>= largest) or new min (<= smallest)
                if (insertVal >= cur.val || insertVal <= cur.next.val) {
                    break;
                }
            }
            cur = cur.next;
            // Case 3: looped back to start (all values equal, or no gap found) -> insert here
            if (cur == head) {
                break;
            }
        }

        // Splice the new node in between cur and cur.next
        toInsert.next = cur.next;
        cur.next = toInsert;
        return toInsert;
    }

    // Print one loop of the circular list starting at head
    static void printCircular(Node head, int count) {
        StringBuilder sb = new StringBuilder("[");
        Node cur = head;
        for (int i = 0; i < count && cur != null; i++) {
            sb.append(cur.val);
            if (i < count - 1) sb.append(", ");
            cur = cur.next;
        }
        sb.append("]");
        System.out.println(sb);
    }

    public static void main(String[] args) {
        InsertIntoASortedCircularLinkedList sol = new InsertIntoASortedCircularLinkedList();

        // Build circular list 3 -> 4 -> 1 -> (back to 3)
        Node n3 = new Node(3), n4 = new Node(4), n1 = new Node(1);
        n3.next = n4; n4.next = n1; n1.next = n3;

        sol.insert(n3, 2);              // insert 2
        printCircular(n3, 4);           // expected [3, 4, 1, 2]

        // Empty list case
        Node single = sol.insert(null, 5);
        printCircular(single, 1);       // expected [5]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Handle null head separately; the cur==head break prevents an infinite
   loop when all values are equal or insertVal has no natural gap. */
