/*
Problem 16: Add Two Numbers  [Linked List | Medium]
LeetCode: 2 - https://leetcode.com/problems/add-two-numbers/

--- PROBLEM STATEMENT ---
You are given two non-empty linked lists representing two non-negative integers. The digits are
stored in REVERSE order, one digit per node. Add the two numbers and return the sum as a linked
list, also in reverse order. Assume the numbers have no leading zeros except the number 0 itself.
Constraints: each list has [1, 100] nodes; 0 <= Node.val <= 9.

Example:
  Input:  l1 = [2,4,3], l2 = [5,6,4]   (i.e. 342 + 465)
  Output: [7,0,8]                       (i.e. 807)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One could fully traverse both lists to reconstruct the two integers (or BigIntegers since they
can be long), add them, then split the sum's digits back into a reversed linked list. This works
but risks overflow for large inputs unless you use BigInteger, and it does extra conversion work
instead of operating directly on the structure given.

--- OPTIMAL (how I'd explain it in an interview) ---
Because digits are already reversed, the list heads are the least-significant digits, so we can
add column-by-column exactly like grade-school addition. Walk both lists together carrying any
overflow into the next column: sum = a + b + carry, emit sum % 10, carry = sum / 10. Continue
until both lists are exhausted and carry is 0. A dummy head keeps result-building clean. O(max(n,m)).
*/

class AddTwoNumbers {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode addTwoNumbers(ListNode l1, ListNode l2) {
        ListNode dummy = new ListNode(0);
        ListNode cur = dummy;
        int carry = 0;

        // Continue while there are digits left in either list or a pending carry
        while (l1 != null || l2 != null || carry != 0) {
            int a = (l1 != null) ? l1.val : 0; // treat missing digit as 0
            int b = (l2 != null) ? l2.val : 0;
            int sum = a + b + carry;

            carry = sum / 10;                  // overflow into next column
            cur.next = new ListNode(sum % 10); // current column digit
            cur = cur.next;

            if (l1 != null) l1 = l1.next;
            if (l2 != null) l2 = l2.next;
        }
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
        AddTwoNumbers sol = new AddTwoNumbers();
        System.out.println(toStr(sol.addTwoNumbers(build(new int[]{2, 4, 3}), build(new int[]{5, 6, 4})))); // [7,0,8]
        System.out.println(toStr(sol.addTwoNumbers(build(new int[]{9, 9, 9}), build(new int[]{1}))));       // [0,0,0,1]
    }
}

/* COMPLEXITY: Time O(max(n, m)), Space O(max(n, m)) for the result list.
   TIPS/GOTCHAS: Don't forget the trailing carry (e.g. 999 + 1) by keeping carry in the loop
   condition. Reversed storage is what makes simple left-to-right addition work. */
