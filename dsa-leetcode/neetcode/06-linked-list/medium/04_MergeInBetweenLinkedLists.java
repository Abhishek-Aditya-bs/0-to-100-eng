/*
Problem 04: Merge in Between Linked Lists  [Linked List | Medium]
LeetCode: 1669 - https://leetcode.com/problems/merge-in-between-linked-lists/

--- PROBLEM STATEMENT ---
You are given two linked lists, list1 and list2. Remove list1's nodes from the ath node
to the bth node (inclusive, 0-indexed), and splice list2 in their place. Return the head
of the resulting list.

Constraints:
- 3 <= list1.length <= 10^4
- 1 <= a <= b < list1.length - 1
- 1 <= list2.length <= 10^4

Example:
Input:  list1 = [10,1,13,6,9,5], a = 3, b = 4, list2 = [1000000,1000001,1000002]
Output: [10,1,13,1000000,1000001,1000002,5]
Explanation: nodes at index 3 (6) and 4 (9) are removed and list2 is inserted there.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach copies list1's values into an array, slices out indices a..b, inserts
list2's values, and rebuilds a brand new list. That is O(n + m) time but O(n + m) extra
space and discards the original node objects. It works but ignores that this is a pure
pointer-splicing problem we can do in place.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk list1 to find two pointers: the node just before index a (call it before) and the
node just after index b (call it after). Then walk list2 to its tail. Splice by setting
before.next = list2 head and list2Tail.next = after. The removed segment is detached
automatically. Single pass over each list, O(1) extra space.
*/

class MergeInBetweenLinkedLists {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode mergeInBetween(ListNode list1, int a, int b, ListNode list2) {
        // Advance to the node just BEFORE index a
        ListNode before = list1;
        for (int i = 0; i < a - 1; i++) {
            before = before.next;
        }

        // From `before`, advance to the node just AFTER index b
        ListNode after = before;
        for (int i = 0; i < b - a + 2; i++) {
            after = after.next;
        }

        // Splice list2 in: before -> list2 ... -> tail -> after
        before.next = list2;
        ListNode tail = list2;
        while (tail.next != null) {
            tail = tail.next;   // find list2's last node
        }
        tail.next = after;

        return list1;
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
        MergeInBetweenLinkedLists sol = new MergeInBetweenLinkedLists();

        ListNode list1 = build(new int[]{10, 1, 13, 6, 9, 5});
        ListNode list2 = build(new int[]{1000000, 1000001, 1000002});
        print(sol.mergeInBetween(list1, 3, 4, list2));
        // expected [10, 1, 13, 1000000, 1000001, 1000002, 5]
    }
}

/* COMPLEXITY: Time O(n + m), Space O(1).
   TIPS/GOTCHAS: Be careful with the loop counts - `before` ends at index a-1, then move
   (b-a)+2 more steps to reach the node right after b. Off-by-one here is the classic bug. */
