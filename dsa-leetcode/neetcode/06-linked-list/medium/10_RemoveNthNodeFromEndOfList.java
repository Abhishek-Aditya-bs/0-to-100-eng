/*
Problem 10: Remove Nth Node From End of List  [Linked List | Medium]
LeetCode: 19 - https://leetcode.com/problems/remove-nth-node-from-end-of-list/

--- PROBLEM STATEMENT ---
Given the head of a linked list, remove the nth node from the end of the list and
return its head.

Constraints:
- The number of nodes is sz, with 1 <= sz <= 30.
- 0 <= Node.val <= 100
- 1 <= n <= sz

Example:
Input:  head = [1,2,3,4,5], n = 2
Output: [1,2,3,5]
Explanation: the 2nd node from the end (value 4) is removed.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The two-pass approach first walks the whole list to count its length L, then walks again
to the node at position L-n-1 (the node before the target) and unlinks the target. This
is O(L) time, O(1) space, and correct, but it traverses the list twice. Using a dummy
head simplifies the case where the head itself must be removed.

--- OPTIMAL (how I'd explain it in an interview) ---
Do it in a single pass with two pointers and a dummy node. Advance a `fast` pointer n
steps ahead, then move both `fast` and `slow` together until `fast` reaches the end. At
that point `slow` sits just before the node to remove, so we relink slow.next = slow.next.next.
The dummy head cleanly handles removing the original head. O(L) time, O(1) space, one pass.
*/

class RemoveNthNodeFromEndOfList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode removeNthFromEnd(ListNode head, int n) {
        // Dummy simplifies removing the head itself
        ListNode dummy = new ListNode(0);
        dummy.next = head;

        ListNode fast = dummy, slow = dummy;

        // Advance fast n+1 steps so the gap between slow and fast is n
        for (int i = 0; i <= n; i++) {
            fast = fast.next;
        }

        // Move both until fast falls off the end; slow stops before the target
        while (fast != null) {
            fast = fast.next;
            slow = slow.next;
        }

        // Unlink the nth-from-end node
        slow.next = slow.next.next;
        return dummy.next;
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
        RemoveNthNodeFromEndOfList sol = new RemoveNthNodeFromEndOfList();

        print(sol.removeNthFromEnd(build(new int[]{1, 2, 3, 4, 5}), 2)); // expected [1, 2, 3, 5]
        print(sol.removeNthFromEnd(build(new int[]{1}), 1));             // expected []
        print(sol.removeNthFromEnd(build(new int[]{1, 2}), 1));          // expected [1]
    }
}

/* COMPLEXITY: Time O(L), Space O(1).
   TIPS/GOTCHAS: Advance fast n+1 (not n) steps so slow lands BEFORE the target. The dummy
   node is essential for the edge case of removing the head (n == list length). */
