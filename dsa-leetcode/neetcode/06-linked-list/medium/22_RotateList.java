/*
Problem 22: Rotate List  [Linked List | Medium]
LeetCode: 61 - https://leetcode.com/problems/rotate-list/

--- PROBLEM STATEMENT ---
Given the head of a linked list, rotate the list to the right by k places.
Constraints: list size in [0, 500]; -100 <= Node.val <= 100; 0 <= k <= 2*10^9.

Example:
  Input:  head = [1,2,3,4,5], k = 2
  Output: [4,5,1,2,3]
  (rotate right by 1 -> [5,1,2,3,4], by 2 -> [4,5,1,2,3])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Rotating right by one means moving the last node to the front. The naive approach
repeats this single rotation k times: each rotation walks to the tail (and the node
before it) which is O(n), so doing it k times is O(n*k). Since k can be up to 2e9,
this is far too slow and obviously wasteful because rotating by n returns the same
list, so most of that work is redundant.

--- OPTIMAL (how I'd explain it in an interview) ---
First compute the length n and find the tail in one pass. Rotating by k is the same
as rotating by k % n, so reduce k modulo n. Then close the list into a ring by
linking tail -> head. The new tail sits at position (n - k%n - 1) from the head;
walk there, set its next as the new head, and break the ring. One full traversal
plus a partial one -> O(n) time, O(1) space.
*/

class RotateList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int v) { val = v; }
    }

    public ListNode rotateRight(ListNode head, int k) {
        if (head == null || head.next == null || k == 0) return head; // nothing to do

        // 1) find length and tail
        int n = 1;
        ListNode tail = head;
        while (tail.next != null) { tail = tail.next; n++; }

        k %= n;                       // rotations beyond n are redundant
        if (k == 0) return head;      // no net rotation

        // 2) close into a ring
        tail.next = head;

        // 3) new tail is at index (n - k - 1); walk to it
        ListNode newTail = head;
        for (int i = 0; i < n - k - 1; i++) newTail = newTail.next;

        ListNode newHead = newTail.next; // new head follows new tail
        newTail.next = null;             // break the ring
        return newHead;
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
        RotateList sol = new RotateList();
        System.out.println(toStr(sol.rotateRight(build(new int[]{1,2,3,4,5}), 2))); // [4,5,1,2,3]
        System.out.println(toStr(sol.rotateRight(build(new int[]{0,1,2}), 4)));     // [2,0,1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Take k % n first (k may exceed length and be huge). Handle empty/
   single-node lists and k%n == 0 up front to avoid pointer mistakes. */
