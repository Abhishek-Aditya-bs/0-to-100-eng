/*
Problem 21: Partition List  [Linked List | Medium]
LeetCode: 86 - https://leetcode.com/problems/partition-list/

--- PROBLEM STATEMENT ---
Given the head of a linked list and a value x, partition it such that all nodes
less than x come before nodes greater than or equal to x. You must preserve the
original relative order of the nodes in each of the two partitions.
Constraints: list size in [0, 200]; -100 <= Node.val, x <= 100.

Example:
  Input:  head = [1,4,3,2,5,2], x = 3
  Output: [1,2,2,4,3,5]
  (nodes < 3 keep order: 1,2,2 ; nodes >= 3 keep order: 4,3,5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Collect all node values into an array, then do a stable partition by copying all
values < x in original order followed by all values >= x in original order, and
rebuild a new linked list from that array. This is O(n) time but uses O(n) extra
space for the array, and feels clunky because it ignores that we already have
pointers we can simply re-thread.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two dummy-headed lists: a "less" list for nodes with val < x and a "greater"
list for nodes with val >= x. Walk the original list once, appending each node to
the correct tail; because we append in traversal order, relative order within each
partition is preserved automatically. Finally, link the less-tail to the greater-
head and terminate the greater-tail with null. O(n) time, O(1) extra space.
*/

class PartitionList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int v) { val = v; }
    }

    public ListNode partition(ListNode head, int x) {
        ListNode lessDummy = new ListNode(0);    // dummy head for nodes < x
        ListNode greaterDummy = new ListNode(0); // dummy head for nodes >= x
        ListNode less = lessDummy, greater = greaterDummy; // running tails

        while (head != null) {
            if (head.val < x) {            // belongs to "less" partition
                less.next = head;
                less = less.next;
            } else {                       // belongs to "greater-or-equal" partition
                greater.next = head;
                greater = greater.next;
            }
            head = head.next;
        }

        greater.next = null;               // terminate the greater list (avoid cycles)
        less.next = greaterDummy.next;     // stitch less -> greater
        return lessDummy.next;             // first real less node (or greater head)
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
        PartitionList sol = new PartitionList();
        System.out.println(toStr(sol.partition(build(new int[]{1,4,3,2,5,2}), 3))); // [1,2,2,4,3,5]
        System.out.println(toStr(sol.partition(build(new int[]{2,1}), 2)));         // [1,2]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (re-threads existing nodes, no copies).
   TIPS/GOTCHAS: Always set greater.next = null at the end, else you risk a cycle
   when the original last node had val < x. Dummy heads remove edge-case branching. */
