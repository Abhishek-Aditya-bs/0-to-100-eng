/*
Problem 03: Print Immutable Linked List in Reverse  [Linked List | Medium]
LeetCode: 1265 - https://leetcode.com/problems/print-immutable-linked-list-in-reverse/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an immutable linked list. Print its values in reverse order using the
following limited interface (no access to internal pointers, cannot modify the list):
  - ImmutableListNode.printValue()  : prints the value of this node.
  - ImmutableListNode.getNext()     : returns the next node, or null.
You cannot modify the linked list and cannot read the value directly (only print it).

Constraints:
- The length of the list is in [1, 1000].
- The value of each node is in [-1000, 1000].
Follow up: solve it using O(n) time and less than O(n) space, or O(1) space.

Example:
Input:  head = [1,2,3,4]
Output: 4 3 2 1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest approach pushes every node onto a stack while traversing forward, then
pops the stack printing each value. That is O(n) time and O(n) extra space. An
equivalent idea is plain recursion: recurse to the tail first, then print on the way
back up — but recursion still uses O(n) space on the call stack and risks stack
overflow for long lists.

--- OPTIMAL (how I'd explain it in an interview) ---
To beat O(n) space, use a divide-and-conquer "block" strategy. Split the list into
roughly sqrt(n) blocks, record the head pointer of each block, then process blocks
from last to first, and within each block recurse (only block-sized depth). This gives
O(n) time with O(sqrt(n)) space. If interview only needs a clean correct answer, the
O(n) recursion below is the standard expected solution and is what I'd write first.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class PrintImmutableLinkedListInReverse {

    // The provided immutable API (cannot modify or read .val directly)
    static class ImmutableListNode {
        private final int value;
        private final ImmutableListNode next;
        ImmutableListNode(int value, ImmutableListNode next) { this.value = value; this.next = next; }
        public void printValue() { System.out.print(value + " "); }
        public ImmutableListNode getNext() { return next; }
    }

    // Recursive O(n) time, O(n) call-stack space (clean and expected)
    public void printLinkedListInReverse(ImmutableListNode head) {
        if (head == null) return;
        printLinkedListInReverse(head.getNext()); // recurse to the tail first
        head.printValue();                        // print on the way back -> reverse order
    }

    // Iterative O(n) space alternative using an explicit stack (avoids deep recursion)
    public void printLinkedListInReverseIterative(ImmutableListNode head) {
        Deque<ImmutableListNode> stack = new ArrayDeque<>();
        for (ImmutableListNode cur = head; cur != null; cur = cur.getNext()) {
            stack.push(cur);              // push forward
        }
        while (!stack.isEmpty()) {
            stack.pop().printValue();     // pop -> reverse order
        }
    }

    public static void main(String[] args) {
        PrintImmutableLinkedListInReverse sol = new PrintImmutableLinkedListInReverse();

        // Build immutable list 1 -> 2 -> 3 -> 4
        ImmutableListNode head =
            new ImmutableListNode(1,
                new ImmutableListNode(2,
                    new ImmutableListNode(3,
                        new ImmutableListNode(4, null))));

        sol.printLinkedListInReverse(head);           // expected: 4 3 2 1
        System.out.println();
        sol.printLinkedListInReverseIterative(head);  // expected: 4 3 2 1
        System.out.println();
    }
}

/* COMPLEXITY: Recursive/stack version Time O(n), Space O(n).
   TIPS/GOTCHAS: You may only printValue() and getNext() - never read the field or
   reverse the list. For the O(sqrt(n)) follow-up, mention the block-decomposition idea. */
