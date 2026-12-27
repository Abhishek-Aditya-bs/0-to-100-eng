/*
Problem 02: Merge Two Sorted Lists  [Linked List | Easy]
LeetCode: 21 - https://leetcode.com/problems/merge-two-sorted-lists/

--- PROBLEM STATEMENT ---
You are given the heads of two sorted singly linked lists list1 and list2. Splice the two
lists together into one sorted list by reusing the existing nodes, and return the head of
the merged list.
Constraints: each list has [0, 50] nodes; -100 <= Node.val <= 100; both lists are sorted
in non-decreasing order.
Example:
  Input:  list1 = [1,2,4], list2 = [1,3,4]
  Output: [1,1,2,3,4,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to collect every value from both lists into one array, sort that
array, then build a new linked list from the sorted values. Sorting dominates at
O((m+n) log(m+n)) time and O(m+n) extra space. It throws away the fact that the inputs
are already sorted, so it does far more work than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a two-pointer merge like the merge step of merge sort. Create a dummy head and a tail
pointer. Repeatedly compare the front nodes of both lists, append the smaller one to the
tail, and advance that list. When one list is exhausted, attach the remainder of the other
list directly. This walks each node once, O(m+n) time and O(1) extra space, and reuses
nodes instead of allocating new ones.
*/

class MergeTwoSortedLists {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode mergeTwoLists(ListNode list1, ListNode list2) {
        ListNode dummy = new ListNode(0); // sentinel so we never special-case the head
        ListNode tail = dummy;            // always points at the last node placed
        while (list1 != null && list2 != null) {
            if (list1.val <= list2.val) { // pick the smaller front node (<= keeps it stable)
                tail.next = list1;        // splice it onto the result
                list1 = list1.next;       // advance that list
            } else {
                tail.next = list2;
                list2 = list2.next;
            }
            tail = tail.next;             // move tail to the node we just appended
        }
        tail.next = (list1 != null) ? list1 : list2; // attach whatever remains in one shot
        return dummy.next;                // skip the sentinel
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
        MergeTwoSortedLists sol = new MergeTwoSortedLists();
        System.out.println(toString(sol.mergeTwoLists(build(new int[]{1,2,4}), build(new int[]{1,3,4})))); // [1, 1, 2, 3, 4, 4]
        System.out.println(toString(sol.mergeTwoLists(build(new int[]{}), build(new int[]{0}))));          // [0]
    }
}

/* COMPLEXITY: Time O(m+n), Space O(1). TIPS/GOTCHAS: The dummy/sentinel node removes
   head-pointer edge cases. Don't forget to attach the leftover tail after the loop, and
   use <= (not <) to keep equal elements in a stable order. */
