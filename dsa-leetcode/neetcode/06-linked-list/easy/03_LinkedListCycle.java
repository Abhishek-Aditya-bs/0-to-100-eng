/*
Problem 03: Linked List Cycle  [Linked List | Easy]
LeetCode: 141 - https://leetcode.com/problems/linked-list-cycle/

--- PROBLEM STATEMENT ---
Given the head of a linked list, determine if the list has a cycle. A cycle exists if some
node can be reached again by continuously following the next pointer. Internally, pos is
the index the tail's next connects to (-1 if no cycle); pos is not passed as an argument.
Return true if there is a cycle, otherwise false.
Constraints: number of nodes is in [0, 10^4]; -10^5 <= Node.val <= 10^5.
Example:
  Input:  head = [3,2,0,-4], tail connects to node at index 1
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to walk the list and store every node reference we visit in a hash
set. At each node, check whether we've seen it before; if so there is a cycle, otherwise
add it and continue. Reaching null means no cycle. This is O(n) time but O(n) extra space
for the set, which we can avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Floyd's tortoise-and-hare two-pointer trick. Move a slow pointer one step and a fast
pointer two steps per iteration. If there is a cycle the fast pointer eventually laps the
slow pointer and they meet inside the loop; if there is no cycle the fast pointer reaches
null first. This is O(n) time and O(1) space because no auxiliary structure is needed.
*/

class LinkedListCycle {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public boolean hasCycle(ListNode head) {
        ListNode slow = head, fast = head; // both start at the head
        while (fast != null && fast.next != null) { // fast needs two valid hops
            slow = slow.next;          // tortoise: one step
            fast = fast.next.next;     // hare: two steps
            if (slow == fast) return true; // they collided -> a cycle exists
        }
        return false;                  // fast fell off the end -> no cycle
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    public static void main(String[] args) {
        LinkedListCycle sol = new LinkedListCycle();

        // Build [3,2,0,-4] then link tail -> node index 1 to create a cycle.
        ListNode head = build(new int[]{3,2,0,-4});
        ListNode n1 = head.next;       // node with value 2
        ListNode tail = head.next.next.next; // node with value -4
        tail.next = n1;                // create the cycle
        System.out.println(sol.hasCycle(head)); // true

        System.out.println(sol.hasCycle(build(new int[]{1,2}))); // false (no cycle)
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: Loop guard must check both fast and
   fast.next to avoid a NullPointerException when calling fast.next.next. Empty and
   single-node acyclic lists return false correctly. */
