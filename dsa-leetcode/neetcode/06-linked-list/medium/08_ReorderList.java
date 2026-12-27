/*
Problem 08: Reorder List  [Linked List | Medium]
LeetCode: 143 - https://leetcode.com/problems/reorder-list/

--- PROBLEM STATEMENT ---
You are given the head of a singly linked list. The list is L0 -> L1 -> ... -> L(n-1).
Reorder it to: L0 -> L(n-1) -> L1 -> L(n-2) -> L2 -> L(n-3) -> ...
You may not modify the values in the nodes, only the node pointers themselves.

Constraints:
- The number of nodes is in [1, 5*10^4].
- 1 <= Node.val <= 1000

Example:
Input:  head = [1,2,3,4]
Output: [1,4,2,3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach copies all node references into an array/list for O(1) indexed
access, then uses two pointers (front and back) to relink them in the alternating
order. That's O(n) time but O(n) extra space for the array of node references. Correct
and easy to reason about, just not space-optimal.

--- OPTIMAL (how I'd explain it in an interview) ---
Do it in three in-place steps with O(1) space. (1) Find the middle with slow/fast
pointers. (2) Reverse the second half of the list. (3) Merge the two halves by
alternating nodes from the first half and the reversed second half. Each step is a
linear pass, so total O(n) time and no extra space beyond a few pointers.
*/

class ReorderList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public void reorderList(ListNode head) {
        if (head == null || head.next == null) return;

        // Step 1: find middle (slow ends at end of first half)
        ListNode slow = head, fast = head;
        while (fast.next != null && fast.next.next != null) {
            slow = slow.next;
            fast = fast.next.next;
        }

        // Step 2: reverse the second half (starts at slow.next)
        ListNode second = slow.next;
        slow.next = null;            // split the list into two halves
        ListNode prev = null;
        while (second != null) {
            ListNode tmp = second.next;
            second.next = prev;      // reverse the pointer
            prev = second;
            second = tmp;
        }
        second = prev;               // head of the reversed second half

        // Step 3: merge the two halves, alternating nodes
        ListNode first = head;
        while (second != null) {
            ListNode t1 = first.next, t2 = second.next;
            first.next = second;     // weave second-half node after first-half node
            second.next = t1;
            first = t1;
            second = t2;
        }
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
        ReorderList sol = new ReorderList();

        ListNode a = build(new int[]{1, 2, 3, 4});
        sol.reorderList(a);
        print(a);   // expected [1, 4, 2, 3]

        ListNode b = build(new int[]{1, 2, 3, 4, 5});
        sol.reorderList(b);
        print(b);   // expected [1, 5, 2, 4, 3]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Cut the list (slow.next = null) before reversing or you'll create a
   cycle. The merge loop is driven by `second` being null since it's the shorter/equal half. */
