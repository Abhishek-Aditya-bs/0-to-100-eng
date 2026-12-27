/*
Problem 01: Min Stack  [Stack | Medium]
LeetCode: 155 - https://leetcode.com/problems/min-stack/

--- PROBLEM STATEMENT ---
Design a stack that supports push, pop, top, and retrieving the minimum element
in constant time. Implement the MinStack class:
  - MinStack()            initializes the stack object.
  - void push(int val)    pushes val onto the stack.
  - void pop()            removes the element on the top of the stack.
  - int top()             gets the top element.
  - int getMin()          retrieves the minimum element in the stack.
All operations must run in O(1) time.
Constraints: -2^31 <= val <= 2^31 - 1; pop/top/getMin called only on non-empty stack;
at most 3*10^4 calls total.

Example:
  Input:  push(-2), push(0), push(-3), getMin(), pop(), top(), getMin()
  Output: getMin()->-3, top()->0, getMin()->-2

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Use a single stack for the values. push/pop/top are O(1) trivially. The catch is
getMin: scanning the whole stack each call is O(n), which violates the O(1)
requirement. So the naive design is O(1) for everything except getMin which is O(n)
time and O(n) space.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep a second "min stack" parallel to the main stack. Each entry of the min stack
holds the minimum of all elements at or below that position. On push, we push
min(val, currentMin) onto the min stack; on pop, we pop both stacks together. Then
getMin is just peeking the top of the min stack in O(1). All operations are O(1)
time at the cost of O(n) extra space. (Alternatively store deltas to save space.)
*/

import java.util.Deque;
import java.util.ArrayDeque;

class MinStack {
    // main stack holds the actual values
    private final Deque<Integer> stack = new ArrayDeque<>();
    // minStack[i] = minimum of all values currently at or below position i
    private final Deque<Integer> minStack = new ArrayDeque<>();

    public MinStack() {
        // both stacks start empty
    }

    public void push(int val) {
        stack.push(val);
        // the new running minimum is min(val, previous min)
        int curMin = minStack.isEmpty() ? val : Math.min(val, minStack.peek());
        minStack.push(curMin);
    }

    public void pop() {
        // pop both stacks together to keep them in sync
        stack.pop();
        minStack.pop();
    }

    public int top() {
        return stack.peek();
    }

    public int getMin() {
        // current minimum is always sitting on top of the min stack
        return minStack.peek();
    }

    public static void main(String[] args) {
        MinStack ms = new MinStack();
        ms.push(-2);
        ms.push(0);
        ms.push(-3);
        System.out.println("getMin -> " + ms.getMin()); // -3
        ms.pop();
        System.out.println("top    -> " + ms.top());     // 0
        System.out.println("getMin -> " + ms.getMin());  // -2
    }
}

/* COMPLEXITY: Time O(1) per operation, Space O(n) for the auxiliary min stack.
   TIPS/GOTCHAS: Push the running min (not just val) so duplicates of the min pop
   correctly; ArrayDeque is faster than the legacy java.util.Stack. */
