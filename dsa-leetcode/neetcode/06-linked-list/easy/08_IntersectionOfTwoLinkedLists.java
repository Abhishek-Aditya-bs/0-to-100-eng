/*
Problem 08: Intersection of Two Linked Lists  [Linked List | Easy]
LeetCode: 160 - https://leetcode.com/problems/intersection-of-two-linked-lists/

--- PROBLEM STATEMENT ---
Given the heads of two singly linked lists headA and headB, return the node at which the
two lists intersect (the first shared node by reference). If they do not intersect, return
null. The lists must retain their original structure, and there are no cycles.
Constraints: lists have [1, 3*10^4] / [1, 10^4] nodes; intersection (if any) is at a single
node from which both lists share the same tail.
Example:
  Input:  A = [4,1,8,4,5], B = [5,6,1,8,4,5], they share the tail starting at node value 8
  Output: the node with value 8 (intersection)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach stores every node reference from list A in a hash set, then walks list B
checking each node against the set; the first node found in the set is the intersection.
This is O(m+n) time but O(m) extra space for the set. An even more naive version compares
every node of A against every node of B, which is O(m*n) time.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers pA and pB starting at headA and headB. Each step advance both by one; when
a pointer reaches the end, redirect it to the OTHER list's head. After at most m+n steps the
pointers have traveled equal total distance (lenA+lenB) and meet at the intersection node,
or both become null simultaneously if there is no intersection. This is O(m+n) time and
O(1) space, no extra structures.
*/

class IntersectionOfTwoLinkedLists {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode getIntersectionNode(ListNode headA, ListNode headB) {
        if (headA == null || headB == null) return null;
        ListNode pA = headA, pB = headB;
        while (pA != pB) {               // stops when they meet (node or both null)
            pA = (pA == null) ? headB : pA.next; // switch to B after finishing A
            pB = (pB == null) ? headA : pB.next; // switch to A after finishing B
        }
        return pA; // intersection node, or null if no intersection
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    public static void main(String[] args) {
        IntersectionOfTwoLinkedLists sol = new IntersectionOfTwoLinkedLists();

        // Build a shared tail [8,4,5]; A = 4,1 -> shared; B = 5,6,1 -> shared.
        ListNode shared = build(new int[]{8,4,5});
        ListNode headA = build(new int[]{4,1});
        ListNode headB = build(new int[]{5,6,1});
        headA.next.next = shared; // 4 -> 1 -> 8 -> 4 -> 5
        headB.next.next.next = shared; // 5 -> 6 -> 1 -> 8 -> 4 -> 5

        ListNode ans = sol.getIntersectionNode(headA, headB);
        System.out.println(ans == null ? "null" : ans.val); // 8

        // No intersection case.
        System.out.println(sol.getIntersectionNode(build(new int[]{2,6,4}), build(new int[]{1,5})) == null); // true
    }
}

/* COMPLEXITY: Time O(m+n), Space O(1). TIPS/GOTCHAS: When a pointer hits null, jump to the
   OTHER list's head (not its own) — this equalizes path lengths. The loop must redirect on
   null (not on tail) so that two non-intersecting lists make both pointers null at the same
   time and exit. Compare by reference (==), not by value. */
