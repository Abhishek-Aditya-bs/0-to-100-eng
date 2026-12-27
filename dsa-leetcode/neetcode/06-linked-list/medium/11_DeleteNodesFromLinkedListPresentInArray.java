/*
Problem 11: Delete Nodes From Linked List Present in Array  [Linked List | Medium]
LeetCode: 3217 - https://leetcode.com/problems/delete-nodes-from-linked-list-present-in-array/

--- PROBLEM STATEMENT ---
You are given an array of integers `nums` and the head of a linked list. Return the head
of the modified linked list after removing all nodes from the linked list that have a value
that exists in `nums`.
Constraints: 1 <= nums.length <= 1e5; 1 <= nums[i] <= 1e5; all nums distinct;
linked list length in [1, 1e5]; 1 <= Node.val <= 1e5; at least one node will remain.

Example:
  Input:  nums = [1,2,3], head = [1,2,3,4,5]
  Output: [4,5]
  (Nodes with values 1,2,3 are removed.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each linked list node, scan the entire nums array to check membership. If found, unlink
the node. Membership scan is O(m) per node and there are n nodes, so this is O(n*m) time and
O(1) extra space. This is wasteful because we repeatedly rescan nums for every node.

--- OPTIMAL (how I'd explain it in an interview) ---
Put all of nums into a HashSet for O(1) average membership checks. Use a dummy head node so
that deleting the original head is uniform with deleting any other node. Walk the list with a
`prev` pointer; whenever the next node's value is in the set, splice it out by pointing
prev.next to prev.next.next; otherwise advance prev. This is O(n + m) time and O(m) space.
*/

import java.util.HashSet;
import java.util.Set;

class DeleteNodesFromLinkedListPresentInArray {

    // Singly linked list node definition
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode modifiedList(int[] nums, ListNode head) {
        // Build a set for O(1) average membership lookups
        Set<Integer> toRemove = new HashSet<>();
        for (int x : nums) toRemove.add(x);

        // Dummy node simplifies removal of the head
        ListNode dummy = new ListNode(0);
        dummy.next = head;

        ListNode prev = dummy;
        // Inspect each node via prev.next
        while (prev.next != null) {
            if (toRemove.contains(prev.next.val)) {
                // Splice out the node; do NOT advance prev (new prev.next is unchecked)
                prev.next = prev.next.next;
            } else {
                // Keep node; move forward
                prev = prev.next;
            }
        }
        return dummy.next;
    }

    // Helper to build a list from an array
    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    // Helper to print a list
    static String toStr(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        while (head != null) { sb.append(head.val); if (head.next != null) sb.append(","); head = head.next; }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        DeleteNodesFromLinkedListPresentInArray sol = new DeleteNodesFromLinkedListPresentInArray();

        ListNode l1 = build(new int[]{1, 2, 3, 4, 5});
        System.out.println(toStr(sol.modifiedList(new int[]{1, 2, 3}, l1))); // [4,5]

        ListNode l2 = build(new int[]{1, 2, 1, 2, 1, 2});
        System.out.println(toStr(sol.modifiedList(new int[]{1}, l2)));       // [2,2,2]
    }
}

/* COMPLEXITY: Time O(n + m), Space O(m) for the set.
   TIPS/GOTCHAS: Use a dummy head so head removal is uniform; do NOT advance prev after a
   deletion since the new prev.next has not yet been checked. */
