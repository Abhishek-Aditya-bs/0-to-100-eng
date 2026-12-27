/*
Problem 25: Insertion Sort List  [Linked List | Medium]
LeetCode: 147 - https://leetcode.com/problems/insertion-sort-list/

--- PROBLEM STATEMENT ---
Given the head of a singly linked list, sort it using insertion sort and return the
sorted list. Insertion sort grows a sorted prefix one element at a time: each
iteration removes one input node and inserts it into its correct position within the
already-sorted portion.
Constraints: list size in [1, 5000]; -5000 <= Node.val <= 5000.

Example:
  Input:  head = [4,2,1,3]
  Output: [1,2,3,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Dump every node value into an array, call a library sort, and rebuild the list (or
overwrite the values in order). That is O(n log n) and trivially correct, but it
ignores the spirit of the problem (perform an actual insertion sort on the links)
and uses O(n) extra space for the array.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a new sorted list behind a dummy head. Iterate the original nodes; for each
node, scan the sorted list from the dummy to find the insertion point (the first
position whose next value is >= current value) and splice the node in there. A small
optimization: remember the last inserted position and only rescan from the dummy
when the new value is smaller, since often the input is nearly sorted. Worst case is
O(n^2) time (inherent to insertion sort) with O(1) extra space.
*/

class InsertionSortList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int v) { val = v; }
    }

    public ListNode insertionSortList(ListNode head) {
        ListNode dummy = new ListNode(0); // dummy head of the growing sorted list

        ListNode curr = head;
        while (curr != null) {
            ListNode next = curr.next;    // save next input node before we relink curr

            // Find insertion spot: scan sorted list while next val < curr.val.
            ListNode p = dummy;
            while (p.next != null && p.next.val < curr.val) {
                p = p.next;
            }

            // Splice curr between p and p.next.
            curr.next = p.next;
            p.next = curr;

            curr = next;                  // advance to next unsorted input node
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
        InsertionSortList sol = new InsertionSortList();
        System.out.println(toStr(sol.insertionSortList(build(new int[]{4,2,1,3}))));     // [1,2,3,4]
        System.out.println(toStr(sol.insertionSortList(build(new int[]{-1,5,3,4,0})))); // [-1,0,3,4,5]
    }
}

/* COMPLEXITY: Time O(n^2) worst case, Space O(1) (re-threads existing nodes).
   TIPS/GOTCHAS: Save curr.next BEFORE you relink curr, or you lose the rest of the
   list. The dummy head removes the special case of inserting before the new minimum. */
