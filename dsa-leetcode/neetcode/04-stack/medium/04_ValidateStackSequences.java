/*
Problem 04: Validate Stack Sequences  [Stack | Medium]
LeetCode: 946 - https://leetcode.com/problems/validate-stack-sequences/

--- PROBLEM STATEMENT ---
Given two integer arrays pushed and popped, each a permutation of the same distinct
values, return true if and only if this could be the result of a sequence of push
and pop operations on an initially empty stack. That is, the values were pushed in
the order given by pushed and could be popped in the order given by popped.
Constraints: 1 <= pushed.length <= 1000; pushed.length == popped.length; values are
distinct and popped is a permutation of pushed.

Example:
  Input:  pushed = [1,2,3,4,5], popped = [4,5,3,2,1]
  Output: true
  (push 1,2,3,4; pop 4; push 5; pop 5,3,2,1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try to enumerate all possible interleavings of push and pop operations and check
whether any of them produces the popped order. The number of valid push/pop
interleavings is Catalan-number large, so this brute-force search is exponential in
time and impractical for n up to 1000.

--- OPTIMAL (how I'd explain it in an interview) ---
Simulate the process directly with one stack. Iterate over pushed: push each value,
then greedily pop while the stack top equals the next expected value in popped
(advancing a popped pointer). Greedy popping is safe because each value is distinct,
so whenever the needed value is on top there is no reason to delay popping it. If at
the end the popped pointer consumed every element (stack empty), the sequence is
valid. This is O(n) time and O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class ValidateStackSequences {

    public boolean validateStackSequences(int[] pushed, int[] popped) {
        Deque<Integer> stack = new ArrayDeque<>();
        int j = 0; // pointer into popped: the next value we expect to pop
        for (int val : pushed) {
            stack.push(val); // push values in the given order
            // greedily pop while the top matches the next expected pop value
            while (!stack.isEmpty() && j < popped.length && stack.peek() == popped[j]) {
                stack.pop();
                j++;
            }
        }
        // valid iff we managed to pop everything in the required order
        return stack.isEmpty();
    }

    public static void main(String[] args) {
        ValidateStackSequences s = new ValidateStackSequences();
        System.out.println(s.validateStackSequences(new int[]{1,2,3,4,5}, new int[]{4,5,3,2,1})); // true
        System.out.println(s.validateStackSequences(new int[]{1,2,3,4,5}, new int[]{4,3,5,1,2})); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(n). Each element is pushed and popped at most once.
   TIPS/GOTCHAS: Greedy pop works only because values are distinct; checking stack.isEmpty()
   at the end is cleaner than checking j == popped.length (they are equivalent here). */
