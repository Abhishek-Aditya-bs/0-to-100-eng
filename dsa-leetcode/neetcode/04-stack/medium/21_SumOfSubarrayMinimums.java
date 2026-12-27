/*
Problem 21: Sum of Subarray Minimums  [Stack | Medium]
LeetCode: 907 - https://leetcode.com/problems/sum-of-subarray-minimums/

--- PROBLEM STATEMENT ---
Given an array of integers arr, find the sum of min(b) over every (contiguous) subarray b
of arr. Since the answer may be large, return it MODULO 10^9 + 7.
Constraints: 1 <= arr.length <= 3*10^4; 1 <= arr[i] <= 3*10^4.

Example:
  Input:  arr = [3, 1, 2, 4]
  Output: 17
  Subarray minimums: [3],[1],[2],[4] -> 3,1,2,4 ; [3,1],[1,2],[2,4] -> 1,1,2 ;
  [3,1,2],[1,2,4] -> 1,1 ; [3,1,2,4] -> 1. Sum = 3+1+2+4+1+1+2+1+1+1 = 17.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates all O(n^2) subarrays; for each, track the running minimum as
you extend the right end and add it to the total. That is O(n^2) time, O(1) extra space.
For n up to 30,000 that's ~450 million operations and risks being too slow; it also misses
the elegant structural insight. We instead want each element's total contribution computed
directly rather than scanning every subarray.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: instead of summing per subarray, sum per ELEMENT — count how many subarrays
have arr[i] as their minimum, then add arr[i] * count. For element i, let 'left' be the
number of consecutive elements to its left that are strictly greater (so i stays the min),
and 'right' the number to its right that are greater-or-equal. The count of subarrays where
i is the min is left * right (asymmetric strict/non-strict tie-breaking avoids double
counting equal values). Two monotonic stacks (previous-less-element and next-less-or-equal)
compute these spans in O(n). Total = sum over i of arr[i] * left_i * right_i, all modulo
1e9+7. Time O(n), space O(n).
*/

import java.util.Deque;
import java.util.ArrayDeque;

class SumOfSubarrayMinimums {

    private static final int MOD = 1_000_000_007;

    public int sumSubarrayMins(int[] arr) {
        int n = arr.length;
        // left[i]  = # of subarrays ending at i where arr[i] is the min
        //          = i - (index of previous element strictly LESS than arr[i])
        // right[i] = # of subarrays starting at i where arr[i] is the min
        //          = (index of next element LESS-OR-EQUAL to arr[i]) - i
        // Strict on one side, non-strict on the other => equal values counted exactly once.
        int[] left = new int[n];
        int[] right = new int[n];
        Deque<Integer> stack = new ArrayDeque<>(); // indices, increasing-value monotonic

        // Previous Less Element (strict): pop while top value >= arr[i].
        for (int i = 0; i < n; i++) {
            while (!stack.isEmpty() && arr[stack.peek()] >= arr[i]) stack.pop();
            left[i] = stack.isEmpty() ? (i + 1) : (i - stack.peek());
            stack.push(i);
        }

        stack.clear();
        // Next Less-or-equal Element: pop while top value > arr[i].
        for (int i = n - 1; i >= 0; i--) {
            while (!stack.isEmpty() && arr[stack.peek()] > arr[i]) stack.pop();
            right[i] = stack.isEmpty() ? (n - i) : (stack.peek() - i);
            stack.push(i);
        }

        long sum = 0;
        for (int i = 0; i < n; i++) {
            // arr[i] is the min of exactly left[i]*right[i] subarrays; add its contribution.
            long contribution = (long) arr[i] * left[i] % MOD * right[i] % MOD;
            sum = (sum + contribution) % MOD;
        }
        return (int) sum;
    }

    public static void main(String[] args) {
        SumOfSubarrayMinimums sol = new SumOfSubarrayMinimums();
        System.out.println(sol.sumSubarrayMins(new int[]{3, 1, 2, 4}));         // 17
        System.out.println(sol.sumSubarrayMins(new int[]{11, 81, 94, 43, 3})); // 444
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the two span arrays and the stack.
   TIPS/GOTCHAS: The strict-vs-non-strict asymmetry (>= on the left pass, > on the right pass)
   is what prevents double-counting subarrays with duplicate minimums. Take MOD at each
   multiply step and use long to avoid overflow. */
