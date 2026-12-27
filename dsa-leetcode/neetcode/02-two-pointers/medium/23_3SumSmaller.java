/*
Problem 23: 3Sum Smaller  [Two Pointers | Medium]
LeetCode: 259 - https://leetcode.com/problems/3sum-smaller/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array of n integers nums and an integer target, return the number of index
triplets i, j, k with 0 <= i < j < k < n such that:
    nums[i] + nums[j] + nums[k] < target

Key constraints: n == nums.length; 0 <= n <= 3500; -100 <= nums[i] <= 100;
-100 <= target <= 100. Follow-up: solve in O(n^2) time.

Worked example:
  Input:  nums = [-2, 0, 1, 3], target = 2
  Output: 2
  Explanation: the triplets with sum < 2 are [-2,0,1] (=-1) and [-2,0,3] (=1).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every triplet with three nested loops i < j < k, compute the sum, and count
those strictly less than target. That is O(n^3) time and O(1) extra space. It is correct
but too slow for n up to 3500 (~7 billion iterations), so it won't pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the array first so we can reason about ordering. Fix the leftmost element with index
i, then run two pointers left = i+1 and right = n-1. If nums[i] + nums[left] + nums[right]
< target, then because the array is sorted EVERY element between left and right also forms
a valid triplet with nums[i] and nums[left], so I add (right - left) at once and advance
left. Otherwise the sum is too big, so I decrement right. The counting shortcut is the key
trick. Sorting is O(n log n) and the two-pointer sweep per i is O(n), giving O(n^2) total.
*/

import java.util.Arrays;

class ThreeSumSmaller {

    public int threeSumSmaller(int[] nums, int target) {
        if (nums == null || nums.length < 3) return 0;
        Arrays.sort(nums);                 // sorting enables the two-pointer shortcut
        int count = 0;
        int n = nums.length;

        for (int i = 0; i < n - 2; i++) {  // fix the smallest element of the triplet
            int left = i + 1, right = n - 1;
            while (left < right) {
                int sum = nums[i] + nums[left] + nums[right];
                if (sum < target) {
                    // nums[left] paired with any element in (left, right] also works,
                    // since the array is sorted -> count them all at once.
                    count += right - left;
                    left++;
                } else {
                    // sum too large; shrink from the right to reduce it
                    right--;
                }
            }
        }
        return count;
    }

    public static void main(String[] args) {
        ThreeSumSmaller sol = new ThreeSumSmaller();

        // Example 1 -> 2
        System.out.println("Test 1: " + sol.threeSumSmaller(new int[]{-2, 0, 1, 3}, 2));

        // Example 2 -> 10 ; triplets with sum<5 from [3,1,0,-2,5,3] (sorted: [-2,0,1,3,3,5])
        System.out.println("Test 2: " + sol.threeSumSmaller(new int[]{3, 1, 0, -2, 5, 3}, 5));
    }
}

/* COMPLEXITY: Time O(n^2) (sort O(n log n) + sweep O(n^2)), Space O(1) (or O(log n) for sort).
   TIPS/GOTCHAS: The count += (right - left) batch-add is the crux — adding 1 per hit is wrong.
   Condition is STRICT (< target), and handle n < 3 to avoid out-of-bounds. */
