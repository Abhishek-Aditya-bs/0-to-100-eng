/*
Problem 20: Maximum Subarray Min Product  [1-D Dynamic Programming | Medium]
LeetCode: 1856 - https://leetcode.com/problems/maximum-subarray-min-product/

--- PROBLEM STATEMENT ---
The min-product of an array is the minimum value in it multiplied by its sum.
Given an array of positive integers nums (0-indexed), return the maximum
min-product of any NON-EMPTY contiguous subarray. Since the answer may be large,
return it modulo 10^9 + 7. NOTE: compute the maximum WITHOUT the modulo first,
then apply the modulo at the very end.

Constraints:
  1 <= nums.length <= 10^5
  1 <= nums[i] <= 10^7

Example:
  Input:  nums = [1,2,3,2]
  Output: 14   (subarray [2,3,2]: min=2, sum=7, product=14)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subarray (O(n^2) of them), and for each track its minimum and sum,
then maximize min*sum. Computing min and sum incrementally keeps each subarray
O(1), so the whole thing is O(n^2) time and O(1) extra space. That is too slow for
n up to 10^5, which pushes us toward a monotonic-stack approach.

--- OPTIMAL (how I'd explain it in an interview) ---
For each element nums[i], treat it as the MINIMUM of a subarray. The best subarray
where nums[i] is the min is the maximal window where all elements are >= nums[i].
Use a monotonic increasing stack to find, for each i, the previous-smaller and
next-smaller boundaries; the window (left, right) is the largest range where
nums[i] is the minimum. With a prefix-sum array, that window's sum is O(1), and
the candidate answer is nums[i] * windowSum. Take the max over all i, then mod.
O(n) time, O(n) space.
*/

import java.util.*;

class MaximumSubarrayMinProduct {
    public int maxSumMinProduct(int[] nums) {
        int n = nums.length;
        // prefix[i] = sum of nums[0..i-1]; window sum = prefix[r+1] - prefix[l]
        long[] prefix = new long[n + 1];
        for (int i = 0; i < n; i++) prefix[i + 1] = prefix[i] + nums[i];

        long best = 0;
        Deque<Integer> stack = new ArrayDeque<>(); // indices, values increasing

        // Iterate to n inclusive; the sentinel pass (i==n) flushes the stack.
        for (int i = 0; i <= n; i++) {
            int cur = (i == n) ? 0 : nums[i]; // 0 sentinel forces all to pop (positives only)
            while (!stack.isEmpty() && nums[stack.peek()] >= cur) {
                int mid = stack.pop();              // nums[mid] is the min of its window
                // left boundary is element below mid on the stack (exclusive); +1 -> inclusive start
                int left = stack.isEmpty() ? 0 : stack.peek() + 1;
                int right = i - 1;                   // window ends just before i
                long windowSum = prefix[right + 1] - prefix[left];
                best = Math.max(best, windowSum * nums[mid]);
            }
            stack.push(i);
        }
        return (int) (best % 1_000_000_007L);
    }

    public static void main(String[] args) {
        MaximumSubarrayMinProduct sol = new MaximumSubarrayMinProduct();
        System.out.println(sol.maxSumMinProduct(new int[]{1, 2, 3, 2}));       // 14
        System.out.println(sol.maxSumMinProduct(new int[]{2, 3, 3, 1, 2}));    // 18
        System.out.println(sol.maxSumMinProduct(new int[]{3, 1, 5, 6, 4, 2})); // 60
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Compute the max product as a LONG before applying mod (modding
   early breaks the comparison). Monotonic stack finds each element's max window
   as the minimum; push a 0 sentinel at the end to flush remaining indices. */
