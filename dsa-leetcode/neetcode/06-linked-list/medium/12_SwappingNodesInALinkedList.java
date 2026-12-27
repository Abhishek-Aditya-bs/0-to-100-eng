/*
Problem 12: Swapping Nodes in a Linked List  [Linked List | Medium]
LeetCode: 1721 - https://leetcode.com/problems/swapping-nodes-in-a-linked-list/

--- PROBLEM STATEMENT ---
You are given the head of a linked list and an integer k. Swap the VALUES of the kth node
from the beginning and the kth node from the end (1-indexed), then return the list's head.
Constraints: number of nodes n in [1, 1e5]; 1 <= k <= n; 0 <= Node.val <= 100.

Example:
  Input:  head = [1,2,3,4,5], k = 2
  Output: [1,4,3,2,5]
  (2nd from front = 2, 2nd from end = 4; swap them.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
First traverse the whole list to count its length n. Then the kth from end is the
(n - k + 1)th from the front. Walk again to locate the kth node, walk a third time to locate
the (n-k+1)th node, then swap their values. This is correct and O(n) time / O(1) space but
uses multiple passes; we can do it in fewer passes.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a single pass with two pointers. Advance `first` k steps to land on the kth node from the
front. From that moment, start a `second` pointer at head and advance both first and second
together until first reaches the end; second then sits on the kth node from the end. Swap the
two stored node values. One pass, O(n) time, O(1) space.
*/

class SwappingNodesInALinkedList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode swapNodes(ListNode head, int k) {
        ListNode first = head;
        // Move 'first' to the kth node from the beginning
        for (int i = 1; i < k; i++) first = first.next;
        ListNode kFromStart = first; // remember the kth-from-front node

        // Start 'second' at head; advance both until 'first' hits the tail.
        ListNode second = head;
        while (first.next != null) {
            first = first.next;
            second = second.next;
        }
        // Now 'second' is the kth node from the end. Swap values.
        int tmp = kFromStart.val;
        kFromStart.val = second.val;
        second.val = tmp;

        return head;
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    static String toStr(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        while (head != null) { sb.append(head.val); if (head.next != null) sb.append(","); head = head.next; }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        SwappingNodesInALinkedList sol = new SwappingNodesInALinkedList();
        System.out.println(toStr(sol.swapNodes(build(new int[]{1, 2, 3, 4, 5}), 2))); // [1,4,3,2,5]
        System.out.println(toStr(sol.swapNodes(build(new int[]{7, 9, 6, 6, 7, 8, 3, 0, 9, 5}), 5))); // [7,9,6,6,8,7,3,0,9,5]
    }
}

/* COMPLEXITY: Time O(n) single pass, Space O(1).
   TIPS/GOTCHAS: Only values are swapped, not nodes/pointers. The gap technique works because
   after first advances k-1 steps, the remaining distance equals n-k, which is exactly where
   the kth-from-end node lies. */
