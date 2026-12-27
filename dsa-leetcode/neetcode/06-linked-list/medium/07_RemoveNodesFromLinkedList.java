/*
Problem 07: Remove Nodes From Linked List  [Linked List | Medium]
LeetCode: 2487 - https://leetcode.com/problems/remove-nodes-from-linked-list/

--- PROBLEM STATEMENT ---
You are given the head of a linked list. Remove every node which has a node with a
strictly greater value anywhere to its right side. Return the head of the modified list.

Constraints:
- The number of nodes is in [1, 10^5].
- 1 <= Node.val <= 10^5

Example:
Input:  head = [5,2,13,3,8]
Output: [13,8]
Explanation: 5 is removed (13 to its right is bigger), 2 removed (13 bigger),
3 removed (8 bigger). 13 and 8 have nothing larger to their right.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node, scan everything to its right to check whether a strictly larger value
exists; if so, mark it for removal, then rebuild. That double scan is O(n^2) time and
O(1) extra space. It's intuitive but too slow for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
A node survives only if no node to its right is larger - i.e., the result is the chain
of "running maximums seen from the right." The cleanest method reverses the list, then
walks keeping a running max: drop any node smaller than the max so far, keep and update
on a new max, then reverse back. Equivalently, use a monotonic decreasing stack. Either
way it's O(n) time. (Recursion from the tail is the elegant variant shown below.)
*/

class RemoveNodesFromLinkedList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
        ListNode(int val, ListNode next) { this.val = val; this.next = next; }
    }

    // Recursive: process the rest of the list first, then decide if head survives.
    public ListNode removeNodes(ListNode head) {
        if (head == null || head.next == null) return head;

        // Recursively clean everything to the right
        ListNode nextKept = removeNodes(head.next);

        // If the largest survivor to the right is strictly greater, drop head
        if (nextKept.val > head.val) {
            return nextKept;
        }
        // Otherwise head is a running-max-from-right -> keep it
        head.next = nextKept;
        return head;
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    static void print(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        for (ListNode cur = head; cur != null; cur = cur.next) {
            sb.append(cur.val);
            if (cur.next != null) sb.append(", ");
        }
        System.out.println(sb.append("]"));
    }

    public static void main(String[] args) {
        RemoveNodesFromLinkedList sol = new RemoveNodesFromLinkedList();

        print(sol.removeNodes(build(new int[]{5, 2, 13, 3, 8}))); // expected [13, 8]
        print(sol.removeNodes(build(new int[]{1, 1, 1, 1})));      // expected [1, 1, 1, 1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for recursion/stack (O(1) if you reverse in place).
   TIPS/GOTCHAS: "strictly greater" means equal values are kept. The result equals the
   nodes that are running maxima scanning right-to-left. */
