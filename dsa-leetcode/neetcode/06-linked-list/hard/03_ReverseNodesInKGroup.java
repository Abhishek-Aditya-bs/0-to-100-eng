/*
Problem 03: Reverse Nodes In K Group  [Linked List | Hard]
LeetCode: 25 - https://leetcode.com/problems/reverse-nodes-in-k-group/

--- PROBLEM STATEMENT ---
Given the head of a linked list, reverse the nodes of the list k at a time, and return the
modified list.

k is a positive integer and is less than or equal to the length of the linked list. If the
number of nodes is not a multiple of k, then the left-out nodes at the end should remain as
they are (i.e., the final group of fewer than k nodes is left unreversed).

You may not alter the values in the list's nodes, only the nodes themselves may be changed.

Constraints:
  The number of nodes in the list is n.
  1 <= k <= n <= 5000
  0 <= Node.val <= 1000

Follow-up: Can you solve it in O(1) extra memory space?

Example:
  Input:  head = [1,2,3,4,5], k = 2
  Output: [2,1,4,3,5]
  Explanation: reverse [1,2]->[2,1] and [3,4]->[4,3]; the trailing [5] is < k so left as-is.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Walk the list copying values into an array, then process the array in chunks of k: for each
full chunk reverse that slice of the array, leaving any final partial chunk untouched, then
rebuild a new linked list from the array. This is O(n) time and O(n) extra space. The catch
is the problem says you may not change values, only relink nodes, so a value-copy approach is
technically disallowed even though it produces the right output - making it a poor interview
answer here.

--- OPTIMAL (how I'd explain it in an interview) ---
Reverse the pointers in place, group by group, using O(1) extra space. For each group first
probe k nodes ahead to confirm a full group of k exists; if fewer than k remain, stop and
leave them in place. To reverse a confirmed group, standard 3-pointer reversal flips the next
pointers of those k nodes. Maintain a `groupPrev` pointer (tail of the already-finished part)
so you can stitch the reversed group's new head onto it and reset groupPrev to the group's
new tail (the old head). A dummy head before the list makes connecting the first group clean.

I/O note: linked-list problem; ListNode is defined locally and main builds a small example.
*/

class ReverseNodesInKGroup {

    // Minimal singly linked list node, defined locally so the file compiles.
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode reverseKGroup(ListNode head, int k) {
        ListNode dummy = new ListNode(0); // sentinel before head
        dummy.next = head;

        ListNode groupPrev = dummy;       // node just before the group being reversed

        while (true) {
            // Step 1: find the k-th node from groupPrev (the last node of the current group).
            ListNode kth = groupPrev;
            for (int i = 0; i < k && kth != null; i++) {
                kth = kth.next;
            }
            if (kth == null) break;       // fewer than k nodes remain -> leave them as-is

            ListNode groupNext = kth.next; // first node of the NEXT group

            // Step 2: reverse the group [groupPrev.next .. kth] in place.
            // prev starts as groupNext so the group's tail links into the rest of the list.
            ListNode prev = groupNext;
            ListNode cur = groupPrev.next;
            while (cur != groupNext) {
                ListNode tmp = cur.next;  // save next before overwriting
                cur.next = prev;          // flip pointer
                prev = cur;
                cur = tmp;
            }

            // Step 3: stitch the reversed group back in.
            // groupPrev.next was the old head -> now the group's tail.
            ListNode newGroupTail = groupPrev.next; // old head becomes the tail
            groupPrev.next = kth;                   // kth is the new head of this group
            groupPrev = newGroupTail;               // advance to tail for the next iteration
        }

        return dummy.next;
    }

    // --- helpers for the demo ---
    static ListNode build(int... vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    static String toStr(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        while (head != null) {
            sb.append(head.val);
            if (head.next != null) sb.append(",");
            head = head.next;
        }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        ReverseNodesInKGroup sol = new ReverseNodesInKGroup();

        System.out.println(toStr(sol.reverseKGroup(build(1, 2, 3, 4, 5), 2))); // [2,1,4,3,5]
        System.out.println(toStr(sol.reverseKGroup(build(1, 2, 3, 4, 5), 3))); // [3,2,1,4,5]
    }
}

/* COMPLEXITY: Time O(n) (each node visited a constant number of times), Space O(1) iterative.
   TIPS/GOTCHAS: Always probe k nodes ahead BEFORE reversing so a trailing partial group is left
   intact. Seeding prev=groupNext during reversal auto-links the group's tail to the next group. */
