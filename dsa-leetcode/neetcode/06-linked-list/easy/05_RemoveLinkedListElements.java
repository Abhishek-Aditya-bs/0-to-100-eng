/*
Problem 05: Remove Linked List Elements  [Linked List | Easy]
LeetCode: 203 - https://leetcode.com/problems/remove-linked-list-elements/

--- PROBLEM STATEMENT ---
Given the head of a linked list and an integer val, remove all nodes whose value equals
val and return the head of the modified list.
Constraints: number of nodes is in [0, 10^4]; 1 <= Node.val <= 50; 0 <= val <= 50.
Example:
  Input:  head = [1,2,6,3,4,5,6], val = 6
  Output: [1,2,3,4,5]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is to traverse the list collecting every node whose value is not val into
a new list (array or fresh linked list), then return that. This is O(n) time but uses O(n)
extra space and rebuilds nodes unnecessarily. Handling the head separately from interior
nodes also makes the logic clumsier than it needs to be.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a dummy node placed before the head so that deleting the real head is no different from
deleting any interior node. Keep a prev pointer; walk through the list, and whenever the
current node's value equals val, unlink it by setting prev.next = curr.next; otherwise
advance prev. Return dummy.next. This is one in-place pass, O(n) time and O(1) space, with
no special-casing for the head.
*/

class RemoveLinkedListElements {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode removeElements(ListNode head, int val) {
        ListNode dummy = new ListNode(0); // sentinel before head
        dummy.next = head;
        ListNode prev = dummy, curr = head;
        while (curr != null) {
            if (curr.val == val) {
                prev.next = curr.next; // unlink the matching node (prev stays put)
            } else {
                prev = curr;           // keep this node; advance prev
            }
            curr = curr.next;          // always advance curr
        }
        return dummy.next;             // new head (head itself may have been removed)
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    static String toString(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        while (head != null) { sb.append(head.val); if (head.next != null) sb.append(", "); head = head.next; }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        RemoveLinkedListElements sol = new RemoveLinkedListElements();
        System.out.println(toString(sol.removeElements(build(new int[]{1,2,6,3,4,5,6}), 6))); // [1, 2, 3, 4, 5]
        System.out.println(toString(sol.removeElements(build(new int[]{7,7,7,7}), 7)));        // []
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: The dummy node is the trick that lets
   you delete the head without a separate branch. Note prev does NOT advance on a deletion
   (consecutive matches must all be removed). */
