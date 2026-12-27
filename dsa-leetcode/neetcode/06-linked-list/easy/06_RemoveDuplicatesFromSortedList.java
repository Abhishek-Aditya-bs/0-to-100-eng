/*
Problem 06: Remove Duplicates From Sorted List  [Linked List | Easy]
LeetCode: 83 - https://leetcode.com/problems/remove-duplicates-from-sorted-list/

--- PROBLEM STATEMENT ---
Given the head of a sorted singly linked list, delete all duplicates so that each value
appears only once, and return the head of the sorted list (which stays sorted).
Constraints: number of nodes is in [0, 300]; -100 <= Node.val <= 100; the list is sorted
in non-decreasing order.
Example:
  Input:  head = [1,1,2,3,3]
  Output: [1,2,3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach ignores the sorted property and uses a hash set: traverse the list, and
for each node check whether its value is already in the set, unlinking it if so. This is
O(n) time but O(n) extra space. Because duplicates are guaranteed to be adjacent in a
sorted list, the set is unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Since the list is sorted, identical values are always adjacent. Walk a single pointer
through the list: whenever the current node's value equals the next node's value, skip the
next node by setting curr.next = curr.next.next (and stay on curr to catch runs of three
or more equal values); otherwise advance curr. This is one in-place pass, O(n) time and
O(1) space.
*/

class RemoveDuplicatesFromSortedList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode deleteDuplicates(ListNode head) {
        ListNode curr = head;
        while (curr != null && curr.next != null) {
            if (curr.val == curr.next.val) {
                curr.next = curr.next.next; // drop the duplicate; don't advance (handle runs)
            } else {
                curr = curr.next;           // distinct value -> move on
            }
        }
        return head; // head is never removed, so it stays the same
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
        RemoveDuplicatesFromSortedList sol = new RemoveDuplicatesFromSortedList();
        System.out.println(toString(sol.deleteDuplicates(build(new int[]{1,1,2,3,3})))); // [1, 2, 3]
        System.out.println(toString(sol.deleteDuplicates(build(new int[]{1,1,1}))));      // [1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: Do NOT advance curr when you delete a
   duplicate, otherwise three-in-a-row values (e.g. 1,1,1) leave a stray duplicate. Relies
   on the input being sorted so duplicates are adjacent. */
