/*
Problem 04: Replace Elements With Greatest Element On Right Side  [Arrays & Hashing | Easy]
LeetCode: 1299 - https://leetcode.com/problems/replace-elements-with-greatest-element-on-right-side/

--- PROBLEM STATEMENT ---
Given an array arr, replace every element with the greatest element among the elements
to its right, and replace the last element with -1. Return the resulting array.

Constraints:
  - 1 <= arr.length <= 10^4
  - 1 <= arr[i] <= 10^5

Example:
  Input:  arr = [17, 18, 5, 4, 6, 1]
  Output: [18, 6, 6, 6, 1, -1]
  Explanation: index 0 -> max(18,5,4,6,1)=18; index 4 -> max(1)=1; last -> -1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach is, for each index i, scan all elements to its right and
take their maximum, then write that into a result (using -1 for the last index since it
has nothing to its right). This directly mirrors the problem definition and is easy to
verify, but the nested scan over suffixes gives O(n^2) time and O(1) extra space, which
is wasteful because we recompute overlapping suffix maxima repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the "greatest element to the right" can be maintained
incrementally if we walk the array from right to left. I keep a running maximum of
everything seen so far (initialized to -1 for the last position). At each index I save
the current running max as the answer for that slot, then update the running max with
the original value before moving left. This is a single backward pass: O(n) time and
O(1) extra space (in-place).
*/

import java.util.Arrays;

class ReplaceElementsWithGreatestElementOnRightSide {

    public int[] replaceElements(int[] arr) {
        int maxRight = -1;                       // greatest element to the right; -1 for the last slot
        for (int i = arr.length - 1; i >= 0; i--) { // traverse from the end toward the start
            int current = arr[i];                // remember this element before we overwrite it
            arr[i] = maxRight;                    // its answer is the max of everything to its right
            if (current > maxRight) {             // update the running max with the original value
                maxRight = current;
            }
        }
        return arr;                               // array is modified in place and returned
    }

    public static void main(String[] args) {
        ReplaceElementsWithGreatestElementOnRightSide sol = new ReplaceElementsWithGreatestElementOnRightSide();
        System.out.println(Arrays.toString(sol.replaceElements(new int[]{17, 18, 5, 4, 6, 1}))); // [18, 6, 6, 6, 1, -1]
        System.out.println(Arrays.toString(sol.replaceElements(new int[]{400})));                 // [-1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) in-place.  TIPS/GOTCHAS: Traverse right-to-left and capture arr[i] BEFORE overwriting it; the last element always becomes -1. */
