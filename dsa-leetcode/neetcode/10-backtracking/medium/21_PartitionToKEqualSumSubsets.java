/*
Problem 21: Partition to K Equal Sum Subsets  [Backtracking | Medium]
LeetCode: 698 - https://leetcode.com/problems/partition-to-k-equal-sum-subsets/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return true if it is possible to
divide this array into k non-empty subsets whose sums are all equal.

Constraints:
  - 1 <= k <= nums.length <= 16
  - 1 <= nums[i] <= 10^4
  - The frequency of each element is in the range [1, 4].

Example:
  Input:  nums = [4,3,2,3,5,2,1], k = 4
  Output: true
  Explanation: It's possible to divide it into 4 subsets (5), (1,4), (2,3),
               (2,3) each summing to 5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Brute force: try every way of assigning each of the n numbers to one of the k
buckets, then check if all bucket sums equal target = total/k. That is k^n
assignments, which is astronomically large (16 elements, up to 16 buckets).
Even pruning only when a bucket overshoots target leaves an exponential search.
Time is O(k^n), space O(n) for recursion. Far too slow without smart ordering
and pruning.

--- OPTIMAL (how I'd explain it in an interview) ---
First quick-reject: if total % k != 0, return false. Set target = total/k. Sort
descending so big numbers are placed first (fail fast). Instead of filling all k
buckets simultaneously, I fill ONE bucket at a time to target, then recurse to
fill the next bucket from the remaining unused elements. Key prunings: skip used
elements; if adding nums[i] exceeds the current bucket sum skip it; and if the
current bucket sum is 0 (empty) and placing the first element fails, break (no
other element will work for an empty bucket — symmetry pruning). Also skip
duplicates at the same decision level. Roughly O(k * 2^n) with strong pruning.
*/

import java.util.Arrays;

class PartitionToKEqualSumSubsets {

    public boolean canPartitionKSubsets(int[] nums, int k) {
        int total = 0;
        for (int x : nums) total += x;
        // If sum isn't divisible by k, equal partition is impossible.
        if (total % k != 0) return false;

        int target = total / k;
        // Sort descending: placing large values first fails fast and prunes hard.
        Integer[] arr = new Integer[nums.length];
        for (int i = 0; i < nums.length; i++) arr[i] = nums[i];
        Arrays.sort(arr, (a, b) -> b - a);

        // Any single element larger than target makes it impossible.
        if (arr[0] > target) return false;

        boolean[] used = new boolean[arr.length];
        // Fill k buckets one at a time, each up to target.
        return backtrack(arr, used, k, 0, 0, target);
    }

    // k = buckets still to fill; start = where to begin scanning for current bucket;
    // currentSum = sum accumulated in the current bucket.
    private boolean backtrack(Integer[] arr, boolean[] used, int k, int start,
                              int currentSum, int target) {
        // All buckets filled successfully.
        if (k == 0) return true;
        // Current bucket complete -> start a fresh bucket, scanning from 0 again.
        if (currentSum == target) {
            return backtrack(arr, used, k - 1, 0, 0, target);
        }

        for (int i = start; i < arr.length; i++) {
            if (used[i]) continue;
            // Pruning: don't overshoot the bucket.
            if (currentSum + arr[i] > target) continue;
            // Skip duplicate values at the same decision level to avoid redundant work.
            if (i > start && arr[i].equals(arr[i - 1]) && !used[i - 1]) continue;

            used[i] = true;
            if (backtrack(arr, used, k, i + 1, currentSum + arr[i], target)) return true;
            used[i] = false;

            // Symmetry pruning: if this was the first element of an empty bucket and
            // it failed, no other element can succeed either -> abandon this bucket.
            if (currentSum == 0) break;
        }
        return false;
    }

    public static void main(String[] args) {
        PartitionToKEqualSumSubsets sol = new PartitionToKEqualSumSubsets();
        System.out.println(sol.canPartitionKSubsets(new int[]{4, 3, 2, 3, 5, 2, 1}, 4)); // true
        System.out.println(sol.canPartitionKSubsets(new int[]{1, 2, 3, 4}, 3));          // false
    }
}

/* COMPLEXITY: Time O(k * 2^n), Space O(n) recursion + used array.
   TIPS/GOTCHAS: Sort descending + "break when currentSum==0 fails" is the killer
   pruning. Filling one bucket fully before the next beats filling all k at once. */
