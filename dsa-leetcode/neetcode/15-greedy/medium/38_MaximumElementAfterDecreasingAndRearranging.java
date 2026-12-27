/*
Problem 38: Maximum Element After Decreasing and Rearranging  [Greedy | Medium]
LeetCode: 1846 - https://leetcode.com/problems/maximum-element-after-decreasing-and-rearranging/

--- PROBLEM STATEMENT ---
You are given an array of positive integers arr. Perform some operations (possibly none) on arr
so that it satisfies these conditions:
- The value of the first element in arr must be 1.
- The absolute difference between any two adjacent elements must be <= 1
  (i.e. abs(arr[i] - arr[i-1]) <= 1 for all i where 1 <= i < arr.length).
There are two allowed operations: (1) Decrease the value of any element to a smaller positive
integer. (2) Rearrange the elements in any order. Return the maximum possible value of an element
in arr after performing the operations to satisfy the conditions.

Constraints:
- 1 <= arr.length <= 10^5
- 1 <= arr[i] <= 10^9

Example:
Input: arr = [2,2,1,2,1]
Output: 2
Explanation: Rearrange/decrease to e.g. [1,2,2,2,1]; max element satisfying the rules is 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually, try every target maximum M and check whether the multiset can be arranged as a
sequence starting at 1 and increasing by at most 1 each step up to M. Validating each M is O(n)
and M can be large, making naive search expensive. We can compute the answer directly instead.

--- OPTIMAL (how I'd explain it in an interview) ---
Since we can rearrange and only decrease, the best arrangement is non-decreasing starting at 1
and rising as fast as possible: each element can be at most (previous + 1). Sort the array, force
arr[0] = 1, then for each subsequent element set it to min(itself, previous + 1). After this pass
the last element is the maximum achievable value (the array is now sorted-feasible). O(n log n)
for the sort, O(n) for the sweep.
*/

import java.util.Arrays;

class MaximumElementAfterDecreasingAndRearranging {

    public int maximumElementAfterDecrementingAndRearranging(int[] arr) {
        Arrays.sort(arr);

        arr[0] = 1; // first element must be 1
        for (int i = 1; i < arr.length; i++) {
            // Each element can rise by at most 1 over its predecessor (or stay smaller).
            if (arr[i] > arr[i - 1] + 1) {
                arr[i] = arr[i - 1] + 1;
            }
            // else leave arr[i] as-is (it's already <= prev+1 after sorting)
        }
        // The final element is now the largest feasible value.
        return arr[arr.length - 1];
    }

    public static void main(String[] args) {
        MaximumElementAfterDecreasingAndRearranging sol =
                new MaximumElementAfterDecreasingAndRearranging();
        System.out.println(sol.maximumElementAfterDecrementingAndRearranging(new int[]{2, 2, 1, 2, 1})); // 2
        System.out.println(sol.maximumElementAfterDecrementingAndRearranging(new int[]{100, 1, 1000})); // 3
        System.out.println(sol.maximumElementAfterDecrementingAndRearranging(new int[]{1, 2, 3, 4, 5})); // 5
    }
}

/* COMPLEXITY: Time O(n log n) for sort, Space O(1) (sort in place; answer = last element).
   TIPS/GOTCHAS: After sorting, clamp each element to prev+1; the answer is simply the last value.
   Don't forget arr[0] must be set to 1 even if the smallest value was larger. */
