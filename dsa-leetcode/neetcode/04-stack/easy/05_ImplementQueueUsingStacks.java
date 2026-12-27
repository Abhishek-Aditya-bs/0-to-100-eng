/*
Problem 05: Implement Queue using Stacks  [Stack | Easy]
LeetCode: 232 - https://leetcode.com/problems/implement-queue-using-stacks/

--- PROBLEM STATEMENT ---
Implement a first-in-first-out (FIFO) queue using only two stacks. The implemented queue
should support all standard queue operations (push, peek, pop, empty) using only standard
stack operations (push to top, peek/pop from top, size, is empty). Implement MyQueue:
  push(int x) -> push x to the back of the queue.
  pop()       -> remove and return the element from the front of the queue.
  peek()      -> return the element at the front of the queue.
  empty()     -> return whether the queue is empty.

Constraints:
  1 <= x <= 9; at most 100 calls; pop/peek are always called on a non-empty queue.

Example:
  push(1); push(2); peek() -> 1; pop() -> 1; empty() -> false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Make push do the reordering: keep one "main" stack holding elements in FIFO order. On each
push, dump the main stack into a temp stack, push the new element, then pour everything back
so the oldest element stays on top of the main stack. Then pop/peek are O(1), but every push
costs O(n). Space O(n).

--- OPTIMAL (how I'd explain it in an interview) ---
Use two stacks: an "in" stack for pushes and an "out" stack for pops. Push always goes to
"in" in O(1). For pop/peek, if "out" is empty, pour ALL of "in" into "out" — this reverses
the order so the oldest element ends up on top of "out". Then pop/peek from "out". Each
element is moved at most once from in to out, so all operations are AMORTIZED O(1).
*/

import java.util.Deque;
import java.util.ArrayDeque;

class ImplementQueueUsingStacks {

    private final Deque<Integer> in = new ArrayDeque<>();   // newest pushes land here
    private final Deque<Integer> out = new ArrayDeque<>();  // front of queue is on top here

    public void push(int x) {
        in.push(x);                      // O(1) — just stack the newest element
    }

    public int pop() {
        shiftIfNeeded();
        return out.pop();                // top of out is the queue front
    }

    public int peek() {
        shiftIfNeeded();
        return out.peek();
    }

    public boolean empty() {
        return in.isEmpty() && out.isEmpty();
    }

    // Move everything from 'in' to 'out' only when 'out' is empty (reverses order -> FIFO).
    private void shiftIfNeeded() {
        if (out.isEmpty()) {
            while (!in.isEmpty()) {
                out.push(in.pop());
            }
        }
    }

    public static void main(String[] args) {
        ImplementQueueUsingStacks q = new ImplementQueueUsingStacks();
        q.push(1);
        q.push(2);
        System.out.println(q.peek());  // 1
        System.out.println(q.pop());   // 1
        System.out.println(q.empty()); // false
        System.out.println(q.pop());   // 2
        System.out.println(q.empty()); // true
    }
}

/* COMPLEXITY: push O(1); pop/peek amortized O(1) (worst case O(n) on a refill). Space O(n).
   TIPS/GOTCHAS: Only refill 'out' when it is EMPTY — refilling early breaks FIFO order. */
