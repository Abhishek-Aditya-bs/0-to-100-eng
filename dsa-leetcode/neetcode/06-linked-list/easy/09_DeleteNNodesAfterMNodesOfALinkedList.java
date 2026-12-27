/*
Problem 09: Delete N Nodes After M Nodes of a Linked List  [Linked List | Easy]
LeetCode: 1474 - https://leetcode.com/problems/delete-n-nodes-after-m-nodes-of-a-linked-list/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the head of a linked list and two integers m and n, traverse the list and: keep the
first m nodes starting from the head, then delete the next n nodes; repeat this keep-m /
delete-n pattern until the end of the list is reached. Return the head of the modified list.
Constraints: number of nodes is in [1, 10^4]; 1 <= m, n <= 1000; 0 <= Node.val <= 1000.
Example:
  Input:  head = [1,2,3,4,5,6,7,8,9,10,11,12,13], m = 2, n = 3
  Output: [1,2,6,7,11,12]
  Explanation: keep 1->2, delete 3->4->5; keep 6->7, delete 8->9->10; keep 11->12, delete 13.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach copies the surviving node values into a new array/list: walk the list with
a counter, appending values during the "keep m" window and skipping during the "delete n"
window, then rebuild a fresh linked list from the kept values. This is O(total nodes) time
but uses O(kept) extra space and allocates new nodes rather than reusing the originals.

--- OPTIMAL (how I'd explain it in an interview) ---
Modify the list in place with a single pointer. Repeatedly: advance through m nodes to land
on the last kept node, then from there skip ahead n nodes without keeping them, and splice
the kept node's next to point past the deleted segment. Continue from the new next until the
list ends. This is O(total nodes) time and O(1) extra space, reusing existing nodes.
*/

class DeleteNNodesAfterMNodesOfALinkedList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode deleteNodes(ListNode head, int m, int n) {
        ListNode curr = head;
        while (curr != null) {
            // Keep m nodes: move to the m-th node (the last node we retain in this block).
            for (int i = 1; i < m && curr != null; i++) {
                curr = curr.next;
            }
            if (curr == null) break; // ran out while keeping -> done

            // Skip n nodes starting right after curr (these get deleted).
            ListNode skip = curr.next;
            for (int i = 0; i < n && skip != null; i++) {
                skip = skip.next;
            }
            curr.next = skip; // splice past the deleted segment
            curr = skip;      // continue from the first surviving node after deletion
        }
        return head; // first m >= 1 nodes are always kept, so head is unchanged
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
        DeleteNNodesAfterMNodesOfALinkedList sol = new DeleteNNodesAfterMNodesOfALinkedList();
        System.out.println(toString(sol.deleteNodes(build(new int[]{1,2,3,4,5,6,7,8,9,10,11,12,13}), 2, 3))); // [1, 2, 6, 7, 11, 12]
        System.out.println(toString(sol.deleteNodes(build(new int[]{1,2,3,4,5,6,7,8,9,10,11}), 1, 3)));        // [1, 5, 9]
    }
}

/* COMPLEXITY: Time O(total nodes), Space O(1). TIPS/GOTCHAS: Loop the keep phase from i=1
   so curr ends on the m-th node (not past it). Guard every advance with a null check since
   m or n may exceed the remaining length. Since m >= 1, the head is always retained. */
