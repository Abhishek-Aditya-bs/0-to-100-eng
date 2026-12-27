/*
Problem 04: Minimum Number of Operations to Make Array Continuous  [Sliding Window | Hard]
LeetCode: 2009 - https://leetcode.com/problems/minimum-number-of-operations-to-make-array-continuous/

--- PROBLEM STATEMENT ---
You are given an integer array nums. In one operation you can replace any element of nums
with any integer. nums is considered continuous if both of these hold:
  - All elements in nums are unique.
  - The difference between the maximum and minimum element equals nums.length - 1.
Return the minimum number of operations to make nums continuous.
Constraints:
  - 1 <= nums.length <= 10^5
  - 1 <= nums[i] <= 10^9
Example:
  Input:  nums = [4,2,5,3]   Output: 0   (already continuous: unique, max-min = 3 = n-1)
  Input:  nums = [1,2,3,5,6] Output: 1   (e.g. change 1->4 giving {2,3,4,5,6})

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A final continuous array of length n occupies some range [x, x + n - 1]. We could try
every possible starting value x and count how many of the original elements already fall in
that range and are usable, replacing the rest. Since values go up to 10^9 the range of x is
enormous, and naively counting elements in each window is O(n) per candidate, leading to an
intractable time. Space is O(1). This is far too slow without restricting candidate windows.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: the kept elements must be DISTINCT and fit in a window of width n-1, so it is
optimal to anchor each candidate window's lower bound at one of the existing distinct values.
Deduplicate and sort the array. For each distinct value as the window's left end x, the
window is [x, x + n - 1]; use a sliding window (or binary search) over the sorted unique
array to count how many distinct elements fall inside. Those can be kept; the remaining
n - kept elements must be changed. Minimize n - kept over all anchors. Sorting dominates at
O(n log n), and the window scan is O(n).
*/

import java.util.Arrays;

class MinimumNumberOfOperationsToMakeArrayContinuous {

    public int minOperations(int[] nums) {
        int n = nums.length;
        Arrays.sort(nums);

        // deduplicate in place into unique[0..m-1]
        int m = 0;
        int[] unique = new int[n];
        for (int i = 0; i < n; i++) {
            if (i == 0 || nums[i] != nums[i - 1]) unique[m++] = nums[i];
        }

        int maxKept = 0;
        int right = 0;
        // anchor window's left at each distinct value unique[left]
        for (int left = 0; left < m; left++) {
            // window covers values [unique[left], unique[left] + n - 1]
            long high = (long) unique[left] + n - 1;
            // advance right while the value still fits inside the window
            while (right < m && unique[right] <= high) {
                right++;
            }
            // unique[left..right-1] are the distinct values we can keep
            maxKept = Math.max(maxKept, right - left);
        }

        // elements not kept must be replaced
        return n - maxKept;
    }

    public static void main(String[] args) {
        MinimumNumberOfOperationsToMakeArrayContinuous sol =
                new MinimumNumberOfOperationsToMakeArrayContinuous();
        System.out.println(sol.minOperations(new int[]{4,2,5,3}));     // 0
        System.out.println(sol.minOperations(new int[]{1,2,3,5,6}));   // 1
        System.out.println(sol.minOperations(new int[]{1,10,100,1000}));// 3
    }
}

/* COMPLEXITY: Time O(n log n) for sort, Space O(n) for the dedup array.
   TIPS/GOTCHAS: Window width is n-1 based on the ORIGINAL length n, not the unique count;
   use long for the upper bound to avoid int overflow when value ~10^9 plus n. */
