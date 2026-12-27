/*
Problem 02: Merge K Sorted Lists  [Linked List | Hard]
LeetCode: 23 - https://leetcode.com/problems/merge-k-sorted-lists/

--- PROBLEM STATEMENT ---
You are given an array of k linked-lists `lists`, each linked-list sorted in ascending order.
Merge all the linked-lists into one sorted linked-list and return its head.

Constraints:
  k == lists.length
  0 <= k <= 1e4
  0 <= lists[i].length <= 500
  -1e4 <= lists[i][j] <= 1e4
  lists[i] is sorted in ascending order.
  The sum of lists[i].length will not exceed 1e4.

Example:
  Input:  lists = [[1,4,5],[1,3,4],[2,6]]
  Output: [1,1,2,3,4,4,5,6]
  Explanation: merging the three sorted lists yields one sorted list.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Collect every node's value from all k lists into one big array, that is O(N) where N is the
total number of nodes. Sort the array in O(N log N), then rebuild a single linked list by
walking the sorted values. It works and is easy to reason about, costing O(N log N) time and
O(N) extra space, but it ignores the fact the inputs are already sorted and rebuilds nodes
from scratch.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a min-heap (PriorityQueue) of the current head node of each non-empty list, ordered by
value. Repeatedly poll the smallest node, append it to the result tail, and push that node's
`next` (if any) back into the heap. The heap never holds more than k nodes, so each of the N
pops/pushes costs O(log k), giving O(N log k) time and O(k) heap space. A dummy head node
simplifies tail appending. (Alternatively, divide-and-conquer pairwise merging also gives
O(N log k); the heap is the cleanest to code.)
*/

import java.util.PriorityQueue;

class MergeKSortedLists {

    // Minimal singly linked list node, defined locally so the file compiles.
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
        ListNode(int val, ListNode next) { this.val = val; this.next = next; }
    }

    public ListNode mergeKLists(ListNode[] lists) {
        if (lists == null || lists.length == 0) return null;

        // Min-heap ordered by node value; holds at most k nodes (one per list).
        PriorityQueue<ListNode> heap = new PriorityQueue<>((a, b) -> a.val - b.val);

        // Seed the heap with the head of every non-empty list.
        for (ListNode head : lists) {
            if (head != null) heap.offer(head);
        }

        ListNode dummy = new ListNode(0); // sentinel to simplify appending
        ListNode tail = dummy;

        while (!heap.isEmpty()) {
            ListNode smallest = heap.poll();   // globally smallest remaining node
            tail.next = smallest;              // splice it onto the result
            tail = smallest;
            if (smallest.next != null) {       // push the next node from that same list
                heap.offer(smallest.next);
            }
        }

        return dummy.next; // first real node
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
        MergeKSortedLists sol = new MergeKSortedLists();

        ListNode[] lists = { build(1, 4, 5), build(1, 3, 4), build(2, 6) };
        System.out.println(toStr(sol.mergeKLists(lists))); // [1,1,2,3,4,4,5,6]

        ListNode[] empty = {};
        System.out.println(toStr(sol.mergeKLists(empty))); // []
    }
}

/* COMPLEXITY: Time O(N log k) where N = total nodes, k = number of lists. Space O(k) for the heap.
   TIPS/GOTCHAS: Skip null heads when seeding the heap. Reuse existing nodes (re-link, don't
   re-allocate). Use a dummy head so the first append needs no special case. */
