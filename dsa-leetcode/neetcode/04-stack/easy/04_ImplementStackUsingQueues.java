/*
Problem 04: Implement Stack Using Queues  [Stack | Easy]
LeetCode: 225 - https://leetcode.com/problems/implement-stack-using-queues/

--- PROBLEM STATEMENT ---
Implement a last-in-first-out (LIFO) stack using only standard queue operations
(push to back, peek/pop from front, size, is empty). Implement MyStack with:
  push(int x) -> push x onto the top of the stack.
  pop()       -> remove and return the element on the top of the stack.
  top()       -> return the element on the top of the stack (without removing).
  empty()     -> return whether the stack is empty.
You may use one or two queues, as long as you only use standard queue operations.

Constraints:
  1 <= x <= 9; at most 100 calls; pop/top are always called on a non-empty stack.

Example:
  push(1); push(2); top() -> 2; pop() -> 2; empty() -> false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest correct idea uses two queues. On push, enqueue x into a helper queue, then
move every element from the main queue behind it, then swap the two queues so the newest
element sits at the front. That makes pop/top trivial (front of queue) but push becomes
O(n) because of the element shuffling. Space is O(n).

--- OPTIMAL (how I'd explain it in an interview) ---
Use a SINGLE queue and make push the expensive operation (amortized still fine for this
problem). Enqueue the new element, then rotate the queue by dequeuing and re-enqueuing all
the OLDER elements behind it, so the newest element is now at the front. Now the queue's
front is always the stack top, so pop/top/empty are O(1). Push is O(n); all others O(1).
*/

import java.util.Queue;
import java.util.LinkedList;

class ImplementStackUsingQueues {

    private final Queue<Integer> q = new LinkedList<>();

    // Push: O(n) — rotate so the new element ends up at the front.
    public void push(int x) {
        q.offer(x);                       // add new element at the back
        int size = q.size();
        // move every PREVIOUS element behind x to reverse the order
        for (int i = 0; i < size - 1; i++) {
            q.offer(q.poll());            // dequeue front, enqueue at back
        }
    }

    public int pop() {
        return q.poll();                  // front is the stack top
    }

    public int top() {
        return q.peek();                  // front without removing
    }

    public boolean empty() {
        return q.isEmpty();
    }

    public static void main(String[] args) {
        ImplementStackUsingQueues st = new ImplementStackUsingQueues();
        st.push(1);
        st.push(2);
        System.out.println(st.top());   // 2
        System.out.println(st.pop());   // 2
        System.out.println(st.empty()); // false
        System.out.println(st.pop());   // 1
        System.out.println(st.empty()); // true
    }
}

/* COMPLEXITY: push O(n); pop/top/empty O(1). Space O(n).
   TIPS/GOTCHAS: Rotate size-1 elements after offering x so the newest sits at the front. Queue uses offer/poll/peek only. */
