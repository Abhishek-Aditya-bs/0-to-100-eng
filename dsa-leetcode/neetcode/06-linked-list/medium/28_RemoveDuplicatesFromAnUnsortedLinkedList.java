/*
Problem 28: Remove Duplicates From an Unsorted Linked List  [Linked List | Medium]
LeetCode: 1836 - https://leetcode.com/problems/remove-duplicates-from-an-unsorted-linked-list/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the head of a singly linked list, delete ALL nodes whose value appears more
than once anywhere in the list, and return the head of the resulting list. Unlike
the classic "remove duplicates" problems, here we do not keep one copy of a repeated
value -- every node with a non-unique value is removed entirely.
Constraints: list size in [1, 10^5]; 1 <= Node.val <= 10^5.

Example:
  Input:  head = [1,2,3,2]
  Output: [1,3]
  (value 2 appears twice, so BOTH 2-nodes are deleted; 1 and 3 are unique)
  Input:  head = [2,1,1,2] -> Output: []   (both values repeat)
  Input:  head = [3,2,2,1,3,2,4] -> Output: [1,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node, walk the rest of the list to check whether its value occurs again,
and if so remove every node with that value. The nested scanning makes this O(n^2)
time. It is straightforward but slow, and the bookkeeping to delete multiple
scattered matches per pass is error-prone.

--- OPTIMAL (how I'd explain it in an interview) ---
Make two passes with a HashMap of value -> count. First pass: count how many times
each value occurs. Second pass: with a dummy head, walk the list and unlink any node
whose counted frequency is greater than 1, keeping only nodes whose value count is
exactly 1. The hash map gives O(1) frequency lookups, so the whole thing is O(n)
time and O(n) space.
*/

import java.util.HashMap;
import java.util.Map;

class RemoveDuplicatesFromAnUnsortedLinkedList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int v) { val = v; }
    }

    public ListNode deleteDuplicatesUnsorted(ListNode head) {
        // Pass 1: tally frequency of every value.
        Map<Integer, Integer> freq = new HashMap<>();
        for (ListNode c = head; c != null; c = c.next) {
            freq.merge(c.val, 1, Integer::sum);
        }

        // Pass 2: drop every node whose value count > 1.
        ListNode dummy = new ListNode(0);
        dummy.next = head;
        ListNode prev = dummy;
        ListNode curr = head;
        while (curr != null) {
            if (freq.get(curr.val) > 1) {
                prev.next = curr.next;  // unlink the duplicate node
            } else {
                prev = curr;            // keep it; advance prev
            }
            curr = curr.next;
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
        RemoveDuplicatesFromAnUnsortedLinkedList sol = new RemoveDuplicatesFromAnUnsortedLinkedList();
        System.out.println(toStr(sol.deleteDuplicatesUnsorted(build(new int[]{1,2,3,2}))));         // [1,3]
        System.out.println(toStr(sol.deleteDuplicatesUnsorted(build(new int[]{2,1,1,2}))));         // []
        System.out.println(toStr(sol.deleteDuplicatesUnsorted(build(new int[]{3,2,2,1,3,2,4}))));   // [1,4]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the frequency map.
   TIPS/GOTCHAS: This removes ALL copies of a repeated value, not just extras. Use a
   dummy head so deleting the original head node needs no special case. */
