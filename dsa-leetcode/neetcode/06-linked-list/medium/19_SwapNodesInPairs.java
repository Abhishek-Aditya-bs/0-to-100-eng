/*
Problem 19: Swap Nodes In Pairs  [Linked List | Medium]
LeetCode: 24 - https://leetcode.com/problems/swap-nodes-in-pairs/

--- PROBLEM STATEMENT ---
Given a linked list, swap every two ADJACENT nodes and return its head. You must solve the
problem by swapping the nodes themselves (not just their values).
Constraints: number of nodes in [0, 100]; 0 <= Node.val <= 100.

Example:
  Input:  head = [1,2,3,4]
  Output: [2,1,4,3]
  (Swap (1,2) -> (2,1) and (3,4) -> (4,3).)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The trivially easy version is to walk the list two nodes at a time and swap their VALUES in
place. That is O(n) time / O(1) space and very simple, but the problem explicitly forbids it —
it requires re-linking the actual node objects, so this approach is not acceptable here.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a dummy node before the head so the first pair swaps uniformly. Keep a `prev` pointer that
sits just before the current pair. For each pair (first, second), rewire pointers:
prev.next = second, first.next = second.next, second.next = first. Then advance prev to `first`
(now the second element of the swapped pair) and repeat. Stops when fewer than two nodes remain.
O(n) time, O(1) space. (A clean recursive variant also exists, costing O(n) stack space.)
*/

class SwapNodesInPairs {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode swapPairs(ListNode head) {
        ListNode dummy = new ListNode(0);
        dummy.next = head;
        ListNode prev = dummy; // node sitting just before the pair to swap

        // Need at least two nodes ahead of prev to form a pair
        while (prev.next != null && prev.next.next != null) {
            ListNode first = prev.next;        // first node of the pair
            ListNode second = first.next;      // second node of the pair

            // Rewire: prev -> second -> first -> (rest)
            first.next = second.next;
            second.next = first;
            prev.next = second;

            // 'first' is now the tail of the swapped pair; move prev there
            prev = first;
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
        SwapNodesInPairs sol = new SwapNodesInPairs();
        System.out.println(toStr(sol.swapPairs(build(new int[]{1, 2, 3, 4})))); // [2,1,4,3]
        System.out.println(toStr(sol.swapPairs(build(new int[]{1, 2, 3}))));    // [2,1,3]
        System.out.println(toStr(sol.swapPairs(build(new int[]{}))));           // []
    }
}

/* COMPLEXITY: Time O(n), Space O(1) iterative.
   TIPS/GOTCHAS: The dummy node makes the head case identical to all others. After each swap,
   advance prev to the node that is now second (the old 'first'), not by two from where you were. */
