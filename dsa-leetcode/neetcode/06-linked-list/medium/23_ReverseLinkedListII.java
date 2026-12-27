/*
Problem 23: Reverse Linked List II  [Linked List | Medium]
LeetCode: 92 - https://leetcode.com/problems/reverse-linked-list-ii/

--- PROBLEM STATEMENT ---
Given the head of a singly linked list and two integers left and right where
1 <= left <= right <= n, reverse the nodes from position left to position right
(1-indexed) and return the modified list.
Constraints: list size n in [1, 500]; -500 <= Node.val <= 500.

Example:
  Input:  head = [1,2,3,4,5], left = 2, right = 4
  Output: [1,4,3,2,5]
  (sublist [2,3,4] reversed to [4,3,2])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Walk to position left, then copy the values of nodes from left..right into an array.
Reverse the array, walk the same span again, and write the reversed values back into
those nodes in place. This is O(n) time but uses O(right-left) extra space and only
moves values, not pointers, which interviewers usually want you to avoid for a
"reverse linked list" question.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a dummy node before head so position 1 has a clean predecessor. Advance a
pointer "prev" to the node just before position left. Then do an in-place head-
insertion (a.k.a. reverse-by-splicing): repeatedly take the node right after the
sublist's current first node and move it to the front of the sublist, just after
prev. Doing this (right-left) times rotates the segment into reversed order in a
single pass. O(n) time, O(1) space.
*/

class ReverseLinkedListII {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int v) { val = v; }
    }

    public ListNode reverseBetween(ListNode head, int left, int right) {
        ListNode dummy = new ListNode(0);
        dummy.next = head;

        // prev = node just before the "left" position
        ListNode prev = dummy;
        for (int i = 1; i < left; i++) prev = prev.next;

        // "curr" is the first node of the sublist; it will drift to the tail end
        ListNode curr = prev.next;

        // Head-insertion: for each step, pull curr.next out and splice it after prev.
        for (int i = 0; i < right - left; i++) {
            ListNode move = curr.next;   // node to relocate to the front
            curr.next = move.next;       // detach 'move' from current position
            move.next = prev.next;       // 'move' points to old sublist front
            prev.next = move;            // prev now leads with 'move'
        }
        return dummy.next;
    }

    // ---- test helpers ----
    static ListNode build(int[] a) {
        ListNode d = new ListNode(0), c = d;
        for (int v : a) { c.next = new ListNode(v); c = c.next; }
        return d.next;
    }
    static String toStr(ListNode h) {
        StringBuilder sb = new StringBuilder("[");
        while (h != null) { sb.append(h.val); if (h.next != null) sb.append(","); h = h.next; }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        ReverseLinkedListII sol = new ReverseLinkedListII();
        System.out.println(toStr(sol.reverseBetween(build(new int[]{1,2,3,4,5}), 2, 4))); // [1,4,3,2,5]
        System.out.println(toStr(sol.reverseBetween(build(new int[]{5}), 1, 1)));         // [5]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use a dummy so left==1 is not a special case. Loop runs exactly
   right-left times; 'curr' stays fixed as the splice anchor while it slides right. */
