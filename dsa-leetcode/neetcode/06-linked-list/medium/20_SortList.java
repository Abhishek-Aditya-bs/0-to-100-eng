/*
Problem 20: Sort List  [Linked List | Medium]
LeetCode: 148 - https://leetcode.com/problems/sort-list/

--- PROBLEM STATEMENT ---
Given the head of a linked list, return the list after sorting it in ascending order.
Follow-up: can you sort in O(n log n) time using O(1) (i.e. constant, non-recursion) space?
Constraints: number of nodes in [0, 5e4]; -1e5 <= Node.val <= 1e5.

Example:
  Input:  head = [4,2,1,3]
  Output: [1,2,3,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Copy all node values into an array, sort the array with Arrays.sort (O(n log n)), then write the
sorted values back into the existing nodes in order. It meets the time bound but uses O(n) extra
space for the array and does not really "sort the list" structurally — it sidesteps the pointer work.

--- OPTIMAL (how I'd explain it in an interview) ---
Merge sort is the natural fit for linked lists because merging is pointer-only with no random
access needed. Recursively: find the middle with slow/fast pointers, split into two halves,
sort each half, then merge the two sorted halves with a dummy-headed merge. This is O(n log n)
time. The recursive version uses O(log n) stack space; a bottom-up iterative merge sort achieves
the strict O(1)-space follow-up by merging runs of size 1, 2, 4, ... in place.
*/

class SortList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode sortList(ListNode head) {
        // Base case: empty or single node is already sorted
        if (head == null || head.next == null) return head;

        // Split the list into two halves using slow/fast pointers.
        ListNode mid = getMiddleAndSplit(head);

        // Recursively sort each half, then merge.
        ListNode left = sortList(head);
        ListNode right = sortList(mid);
        return merge(left, right);
    }

    // Find the middle, cut the list there, and return the head of the second half.
    private ListNode getMiddleAndSplit(ListNode head) {
        ListNode slow = head, fast = head.next; // fast starts ahead so first half <= second half
        while (fast != null && fast.next != null) {
            slow = slow.next;
            fast = fast.next.next;
        }
        ListNode secondHalf = slow.next;
        slow.next = null; // sever the link to form two independent lists
        return secondHalf;
    }

    // Merge two sorted lists into one sorted list.
    private ListNode merge(ListNode a, ListNode b) {
        ListNode dummy = new ListNode(0), tail = dummy;
        while (a != null && b != null) {
            if (a.val <= b.val) { tail.next = a; a = a.next; }
            else { tail.next = b; b = b.next; }
            tail = tail.next;
        }
        tail.next = (a != null) ? a : b; // attach the remaining nodes
        return dummy.next;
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
        SortList sol = new SortList();
        System.out.println(toStr(sol.sortList(build(new int[]{4, 2, 1, 3}))));        // [1,2,3,4]
        System.out.println(toStr(sol.sortList(build(new int[]{-1, 5, 3, 4, 0}))));    // [-1,0,3,4,5]
    }
}

/* COMPLEXITY: Time O(n log n); Space O(log n) for recursion (bottom-up merge sort -> O(1)).
   TIPS/GOTCHAS: Start fast at head.next when finding the middle so a 2-node list splits 1/1 and
   doesn't infinitely recurse. Always sever slow.next = null before recursing or the halves stay
   linked. */
