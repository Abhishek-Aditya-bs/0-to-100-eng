/*
Problem 17: Add Two Numbers II  [Linked List | Medium]
LeetCode: 445 - https://leetcode.com/problems/add-two-numbers-ii/

--- PROBLEM STATEMENT ---
You are given two non-empty linked lists representing two non-negative integers. The most
significant digit comes FIRST (forward order), one digit per node. Add the two numbers and
return the sum as a linked list, also in forward (most-significant-first) order.
Follow-up: solve it WITHOUT reversing the input lists.
Constraints: each list has [1, 100] nodes; 0 <= Node.val <= 9; no leading zeros except 0.

Example:
  Input:  l1 = [7,2,4,3], l2 = [5,6,4]   (i.e. 7243 + 564)
  Output: [7,8,0,7]                       (i.e. 7807)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Reverse both input lists so the least-significant digit comes first, run the standard column
addition from "Add Two Numbers" (carrying as you go), then reverse the result back to forward
order. This is O(n+m) time and O(1) extra space, but it mutates/reverses the inputs, which the
follow-up explicitly asks us to avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
Push every digit of each list onto its own stack. Pop from both stacks simultaneously (this
yields least-significant digits first) while tracking carry. Build the result by PREPENDING each
new digit to the front of the output list, which naturally produces most-significant-first order
without reversing any input. O(n+m) time, O(n+m) space for the stacks.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class AddTwoNumbersII {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode addTwoNumbers(ListNode l1, ListNode l2) {
        // Stacks let us process digits from least significant without reversing the lists
        Deque<Integer> s1 = new ArrayDeque<>();
        Deque<Integer> s2 = new ArrayDeque<>();
        for (ListNode n = l1; n != null; n = n.next) s1.push(n.val);
        for (ListNode n = l2; n != null; n = n.next) s2.push(n.val);

        ListNode head = null; // we build by prepending, so head is the most significant digit
        int carry = 0;
        while (!s1.isEmpty() || !s2.isEmpty() || carry != 0) {
            int a = s1.isEmpty() ? 0 : s1.pop();
            int b = s2.isEmpty() ? 0 : s2.pop();
            int sum = a + b + carry;
            carry = sum / 10;

            // Prepend the new digit so the final list is in forward order
            ListNode node = new ListNode(sum % 10);
            node.next = head;
            head = node;
        }
        return head;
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
        AddTwoNumbersII sol = new AddTwoNumbersII();
        System.out.println(toStr(sol.addTwoNumbers(build(new int[]{7, 2, 4, 3}), build(new int[]{5, 6, 4})))); // [7,8,0,7]
        System.out.println(toStr(sol.addTwoNumbers(build(new int[]{9, 9}), build(new int[]{1}))));             // [1,0,0]
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n + m) for the two stacks.
   TIPS/GOTCHAS: Prepending to the result is what avoids a final reverse and respects the
   "don't reverse the input" follow-up. Keep carry in the loop condition for cases like 99 + 1. */
