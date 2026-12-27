/*
Problem 08: Verify Preorder Sequence in Binary Search Tree  [Trees | Medium]
LeetCode: 255 - https://leetcode.com/problems/verify-preorder-sequence-in-binary-search-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array of UNIQUE integers preorder, return true if it could be the preorder
traversal of some Binary Search Tree (BST). Assume all values are distinct.
Follow up: do it in O(N) time and O(1) extra space (the input array may be reused).

Constraints:
- 1 <= preorder.length <= 10^4.
- 1 <= preorder[i] <= 10^4 (all values unique).

Example:
  Input:  preorder = [5,2,1,3,6]
  Output: true
  (Valid BST:   5
               / \
              2   6
             / \
            1   3
   whose preorder is 5,2,1,3,6.)

  Input:  preorder = [5,2,6,1,3]
  Output: false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A natural brute force tries to reconstruct a BST from the preorder: the first element is the
root, then find the split point where values become greater than the root (start of the right
subtree) and recurse on the left and right segments with value bounds. If any element violates
its allowed (min,max) range the sequence is invalid. With a linear scan to find each split,
the worst case is O(N^2) time (skewed input) and O(H) recursion space. Correct but quadratic.

--- OPTIMAL (how I'd explain it in an interview) ---
The O(N) insight uses a monotonic stack mimicking the recursion. I keep a decreasing stack of
ancestors and a running lower bound 'low'. For each value: if it is smaller than 'low' the
sequence is invalid (we'd be placing it left of an ancestor we already turned right of). While
the value is greater than the stack top, we are moving into a right subtree, so I pop those
nodes and set 'low' to the last popped value (the new boundary). Then push the current value.
This processes each element a constant amortized number of times: O(N) time, O(N) stack
(or O(1) if you reuse the input array as the stack).
*/

import java.util.*;

class VerifyPreorderSequenceInBinarySearchTree {

    public boolean verifyPreorder(int[] preorder) {
        // monotonic (decreasing) stack of unprocessed left-side ancestors
        Deque<Integer> stack = new ArrayDeque<>();
        int low = Integer.MIN_VALUE; // every future value must exceed this lower bound

        for (int val : preorder) {
            // a value below 'low' would sit left of a node we've already gone right of -> invalid
            if (val < low) return false;

            // popping while val > top means we've entered a right subtree;
            // the last popped node becomes the new lower bound
            while (!stack.isEmpty() && val > stack.peek()) {
                low = stack.pop();
            }

            stack.push(val); // current value becomes a potential left-side ancestor
        }
        return true;
    }

    // O(1)-space variant: reuse the input array as the stack (shown for the follow-up).
    public boolean verifyPreorderInPlace(int[] preorder) {
        int low = Integer.MIN_VALUE;
        int i = -1; // top of the in-array stack (preorder[0..i])
        for (int val : preorder) {
            if (val < low) return false;
            while (i >= 0 && val > preorder[i]) {
                low = preorder[i--]; // "pop"
            }
            preorder[++i] = val;      // "push"
        }
        return true;
    }

    public static void main(String[] args) {
        VerifyPreorderSequenceInBinarySearchTree sol = new VerifyPreorderSequenceInBinarySearchTree();

        System.out.println(sol.verifyPreorder(new int[]{5, 2, 1, 3, 6})); // true
        System.out.println(sol.verifyPreorder(new int[]{5, 2, 6, 1, 3})); // false

        // in-place variant mutates input, so pass fresh arrays
        System.out.println(sol.verifyPreorderInPlace(new int[]{5, 2, 1, 3, 6})); // true
        System.out.println(sol.verifyPreorderInPlace(new int[]{5, 2, 6, 1, 3})); // false
    }
}

/* COMPLEXITY: Time O(N), Space O(N) (stack) or O(1) with the in-place variant.
   TIPS/GOTCHAS: 'low' only ever increases — once you pop ancestors going into a right
   subtree, nothing smaller than that boundary may appear again. Values are guaranteed unique. */
