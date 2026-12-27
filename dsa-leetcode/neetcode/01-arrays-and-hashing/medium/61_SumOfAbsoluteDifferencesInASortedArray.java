/*
Problem 61: Sum of Absolute Differences in a Sorted Array  [Arrays & Hashing | Medium]
LeetCode: 1685 - https://leetcode.com/problems/sum-of-absolute-differences-in-a-sorted-array/

--- PROBLEM STATEMENT ---
You are given an integer array nums sorted in NON-DECREASING order. Build and return
an integer array result of the same length such that:
    result[i] = sum over all j != i of |nums[i] - nums[j]|.
Constraints: 2 <= nums.length <= 10^5; 1 <= nums[i] <= nums[i+1] <= 10^4.

Worked example:
    Input:  nums = [2,3,5]
    Output: [4,3,5]
    (result[0] = |2-2|+|2-3|+|2-5| = 4; result[1] = 1+0+2 = 3; result[2] = 3+2+0 = 5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every index i, loop over every other index j and accumulate the absolute difference
|nums[i]-nums[j]|. That is a nested double loop, so O(n^2) time which is far too slow for
n up to 10^5 (10^10 operations). It uses O(n) output space. Correct but it ignores the fact
that the array is sorted, which is the whole point of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the array is sorted, for a fixed i every element to the LEFT is <= nums[i] and every
element to the RIGHT is >= nums[i], so I can drop the absolute value. The left contribution is
i*nums[i] - prefixSumLeft, and the right contribution is suffixSumRight - (n-1-i)*nums[i].
I keep a running left-sum and total-sum, so at each i the right-sum is total - left - nums[i].
This is a single pass, O(n) time using prefix-sum arithmetic.
*/

import java.util.Arrays;

class SumOfAbsoluteDifferencesInASortedArray {

    public int[] getSumAbsoluteDifferences(int[] nums) {
        int n = nums.length;
        int[] result = new int[n];

        // total sum of all elements (used to derive the right-side sum)
        long total = 0;
        for (int v : nums) total += v;

        long leftSum = 0; // sum of elements strictly to the left of i
        for (int i = 0; i < n; i++) {
            // elements to the right of i (excluding i itself)
            long rightSum = total - leftSum - nums[i];

            // left part: each of the i left elements is <= nums[i]
            long leftContribution = (long) i * nums[i] - leftSum;
            // right part: each of the (n-1-i) right elements is >= nums[i]
            long rightContribution = rightSum - (long) (n - 1 - i) * nums[i];

            result[i] = (int) (leftContribution + rightContribution);

            leftSum += nums[i]; // grow the prefix sum for the next index
        }
        return result;
    }

    public static void main(String[] args) {
        SumOfAbsoluteDifferencesInASortedArray s = new SumOfAbsoluteDifferencesInASortedArray();
        System.out.println(Arrays.toString(s.getSumAbsoluteDifferences(new int[]{2, 3, 5})));      // [4, 3, 5]
        System.out.println(Arrays.toString(s.getSumAbsoluteDifferences(new int[]{1, 4, 6, 8, 10}))); // [24, 15, 13, 15, 21]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the output (O(1) extra).
   TIPS/GOTCHAS: Use long for running sums to avoid int overflow (n up to 1e5, values up to 1e4).
   The trick is that sorting lets you remove the absolute value and split into left/right halves. */
