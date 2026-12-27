/*
Problem 01: Insert Greatest Common Divisors in Linked List  [Math & Geometry | Medium]
LeetCode: 2807 - https://leetcode.com/problems/insert-greatest-common-divisors-in-linked-list/

--- PROBLEM STATEMENT ---
Given the head of a linked list in which each node holds an integer, insert a new node
between every pair of adjacent nodes whose value is the greatest common divisor (GCD)
of those two adjacent values. Return the head of the modified list.
Constraints: number of nodes in [1, 5000]; 1 <= Node.val <= 1000.
Example:
  Input:  head = [18, 6, 10, 3]
  Output: [18, 6, 6, 2, 10, 1, 3]
  (gcd(18,6)=6, gcd(6,10)=2, gcd(10,3)=1 inserted between the respective pairs.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is the same as the optimal one for this problem: there is no real "brute
force" beyond walking the list. A wasteful variant would be to first collect all values
into an array, recompute GCDs, then rebuild a brand-new list, which costs O(n) extra space.
Computing GCD by trial division (checking every candidate from min(a,b) down to 1) instead
of Euclid would make each GCD O(min(a,b)) ~ O(1000) here, so overall O(n * maxVal).

--- OPTIMAL (how I'd explain it in an interview) ---
Walk the list with a single pointer. For each node that has a successor, compute the GCD of
the current value and the next value using the Euclidean algorithm (O(log val)), splice a
new node carrying that GCD between them, then advance past the inserted node to the original
next node. This is one in-place pass, no extra data structures. Single-node lists return
unchanged. Time O(n log maxVal), space O(1) extra (ignoring the created nodes).
*/

class InsertGreatestCommonDivisorsInLinkedList {

    // Singly linked list node.
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
        ListNode(int val, ListNode next) { this.val = val; this.next = next; }
    }

    public ListNode insertGreatestCommonDivisors(ListNode head) {
        ListNode cur = head;                       // pointer to the "left" node of each pair
        while (cur != null && cur.next != null) {  // need a successor to form a pair
            ListNode nxt = cur.next;               // original next node
            int g = gcd(cur.val, nxt.val);         // GCD of the adjacent values
            cur.next = new ListNode(g, nxt);       // splice the GCD node in between
            cur = nxt;                             // skip the inserted node; move to original next
        }
        return head;
    }

    // Euclidean algorithm: O(log(min(a,b))).
    private int gcd(int a, int b) {
        while (b != 0) {
            int t = b;
            b = a % b;
            a = t;
        }
        return a;
    }

    // Helpers for testing.
    private static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    private static String toStr(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        while (head != null) { sb.append(head.val); if (head.next != null) sb.append(", "); head = head.next; }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        InsertGreatestCommonDivisorsInLinkedList sol = new InsertGreatestCommonDivisorsInLinkedList();

        ListNode a = build(new int[]{18, 6, 10, 3});
        System.out.println(toStr(sol.insertGreatestCommonDivisors(a))); // [18, 6, 6, 2, 10, 1, 3]

        ListNode b = build(new int[]{7});
        System.out.println(toStr(sol.insertGreatestCommonDivisors(b))); // [7]
    }
}

/* COMPLEXITY: Time O(n log maxVal), Space O(1) extra.
   TIPS/GOTCHAS: Advance to the ORIGINAL next node (not cur.next) after inserting, or you'll
   loop forever re-processing the new GCD node. Single-node and empty lists need no work. */
