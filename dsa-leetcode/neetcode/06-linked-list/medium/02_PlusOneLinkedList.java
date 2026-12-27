/*
Problem 02: Plus One Linked List  [Linked List | Medium]
LeetCode: 369 - https://leetcode.com/problems/plus-one-linked-list/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a non-negative integer represented as a singly linked list of digits where the
most significant digit is at the head, add one to the integer and return the head of
the resulting linked list. Each node contains a single digit; there are no leading
zeros except for the number 0 itself.

Constraints:
- The number of nodes is in [1, 100].
- 0 <= Node.val <= 9
- The number does not contain leading zeros except for 0.

Example:
Input:  head = [1,2,3]   (the number 123)
Output: [1,2,4]          (123 + 1 = 124)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach reverses the list so the least significant digit is first, then
walks it adding one with carry propagation, then reverses it back. That is correct
and O(n) time, but it mutates list direction twice and is fiddly to get right. A
simpler-to-explain variant converts the digits to a number/BigInteger, adds one, and
rebuilds the list — but that breaks for very long lists that overflow, so it isn't
robust.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the "sentinel + rightmost non-nine" trick in a single forward pass. Add a dummy
head with value 0. Scan the list and remember the last node whose digit is not 9.
Adding one only changes digits from that node onward: increment that node by 1 and set
every 9 after it to 0. If no non-nine exists (e.g. 999), the dummy becomes 1 and we
return the dummy; otherwise return its next. This is O(n) time, O(1) space, no reversal.
*/

class PlusOneLinkedList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode() {}
        ListNode(int val) { this.val = val; }
        ListNode(int val, ListNode next) { this.val = val; this.next = next; }
    }

    public ListNode plusOne(ListNode head) {
        // Dummy/sentinel in front so a carry-out (e.g. 999 -> 1000) has a home
        ListNode dummy = new ListNode(0);
        dummy.next = head;

        // Find the rightmost node whose digit is NOT 9 (lastNotNine)
        ListNode lastNotNine = dummy;
        for (ListNode cur = head; cur != null; cur = cur.next) {
            if (cur.val != 9) {
                lastNotNine = cur;
            }
        }

        // Increment that node; all 9s to its right roll over to 0
        lastNotNine.val += 1;
        for (ListNode cur = lastNotNine.next; cur != null; cur = cur.next) {
            cur.val = 0;
        }

        // If we incremented the dummy, the number grew a digit -> return dummy
        return dummy.val == 0 ? dummy.next : dummy;
    }

    static ListNode build(int[] digits) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int d : digits) { cur.next = new ListNode(d); cur = cur.next; }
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
        PlusOneLinkedList sol = new PlusOneLinkedList();

        print(sol.plusOne(build(new int[]{1, 2, 3})));   // expected [1, 2, 4]
        print(sol.plusOne(build(new int[]{9, 9, 9})));   // expected [1, 0, 0, 0]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The dummy node elegantly handles the all-nines carry-out; without it
   you'd need to special-case prepending a new head node. */
