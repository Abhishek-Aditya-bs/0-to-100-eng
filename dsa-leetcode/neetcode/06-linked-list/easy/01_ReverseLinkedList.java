/*
Problem 01: Reverse Linked List  [Linked List | Easy]
LeetCode: 206 - https://leetcode.com/problems/reverse-linked-list/

--- PROBLEM STATEMENT ---
Given the head of a singly linked list, reverse the list and return the new head.
Constraints: number of nodes is in [0, 5000]; -5000 <= Node.val <= 5000.
Example:
  Input:  head = [1,2,3,4,5]
  Output: [5,4,3,2,1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to walk the list once and push every value (or node) onto a stack or
into an array. Then pop them back / read them in reverse order and build a brand-new
linked list. This is simple to reason about but uses O(n) extra memory for the auxiliary
structure, and runs in O(n) time. It also allocates new nodes instead of reusing existing
ones, which is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Reverse the pointers in place with a single pass. Keep three references: prev (initially
null), curr (the node being processed), and a temporary next. For each node, save curr.next,
point curr.next back to prev, then advance prev and curr forward. When curr becomes null,
prev is the new head. This is O(n) time and O(1) space and reuses the existing nodes.
*/

class ReverseLinkedList {
    // Singly linked list node defined locally so the file compiles standalone.
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode reverseList(ListNode head) {
        ListNode prev = null;      // reversed portion starts empty
        ListNode curr = head;      // node we are currently flipping
        while (curr != null) {
            ListNode next = curr.next; // remember the rest of the list before we overwrite
            curr.next = prev;          // flip the pointer to face backwards
            prev = curr;               // prev marches forward into the reversed part
            curr = next;               // advance to the next node to process
        }
        return prev;               // prev is the last node we saw = new head
    }

    // Helper to build a list from an array.
    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    // Helper to print a list as [a, b, c].
    static String toString(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        while (head != null) { sb.append(head.val); if (head.next != null) sb.append(", "); head = head.next; }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        ReverseLinkedList sol = new ReverseLinkedList();
        System.out.println(toString(sol.reverseList(build(new int[]{1,2,3,4,5})))); // [5, 4, 3, 2, 1]
        System.out.println(toString(sol.reverseList(build(new int[]{1,2}))));       // [2, 1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: Always cache curr.next BEFORE
   rewiring curr.next, or you lose the rest of the list. Empty/single-node lists work
   for free since the loop returns head unchanged. */
