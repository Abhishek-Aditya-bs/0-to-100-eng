/*
Problem 07: Middle of the Linked List  [Linked List | Easy]
LeetCode: 876 - https://leetcode.com/problems/middle-of-the-linked-list/

--- PROBLEM STATEMENT ---
Given the head of a singly linked list, return the middle node. If there are two middle
nodes (even length), return the second one.
Constraints: number of nodes is in [1, 100]; 1 <= Node.val <= 100.
Example:
  Input:  head = [1,2,3,4,5]
  Output: [3,4,5]   (the node with value 3 and the list from there on)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach makes two passes: first traverse the entire list counting the number of
nodes n, then traverse again stopping at index n/2 to reach the middle. This is O(n) time
and O(1) space, but it touches the list twice. It is correct but slightly less elegant than
the single-pass technique.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the fast/slow two-pointer technique in a single pass. Advance slow by one and fast by
two each iteration; when fast runs off the end, slow is sitting on the middle node. For an
even-length list this naturally lands on the second of the two middles, exactly as required.
This is O(n) time and O(1) space with a single traversal.
*/

class MiddleOfTheLinkedList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode middleNode(ListNode head) {
        ListNode slow = head, fast = head;
        while (fast != null && fast.next != null) { // fast moves twice as fast
            slow = slow.next;        // one step
            fast = fast.next.next;   // two steps
        }
        return slow; // when fast is done, slow is at the middle (2nd middle if even)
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
        MiddleOfTheLinkedList sol = new MiddleOfTheLinkedList();
        System.out.println(toString(sol.middleNode(build(new int[]{1,2,3,4,5}))));   // [3, 4, 5]
        System.out.println(toString(sol.middleNode(build(new int[]{1,2,3,4,5,6})))); // [4, 5, 6] (2nd middle)
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: The loop condition (fast != null &&
   fast.next != null) is what makes it return the SECOND middle on even-length lists.
   To return the first middle instead, loop while (fast.next != null && fast.next.next != null). */
