/*
Problem 06: 3Sum  [Two Pointers | Medium]
LeetCode: 15 - https://leetcode.com/problems/3sum/

--- PROBLEM STATEMENT ---
Given an integer array nums, return all unique triplets [nums[i], nums[j], nums[k]]
such that i, j, k are distinct indices and nums[i] + nums[j] + nums[k] == 0. The
solution set must not contain duplicate triplets (order within/among triplets does
not matter).

Constraints:
  3 <= nums.length <= 3000
  -10^5 <= nums[i] <= 10^5

Example:
  Input:  nums = [-1,0,1,2,-1,-4]
  Output: [[-1,-1,2],[-1,0,1]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all triplets with three nested loops and keep those summing to zero, using a
set to dedupe. That is O(n^3) time and additional space for the dedupe set. It works
but the cubic time is far too slow for n up to 3000, and deduping sorted-triplet keys
adds constant overhead per candidate.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the array first. Fix the first element with an outer loop, then run a two-pointer
sweep (lo, hi) on the remaining sorted suffix to find pairs summing to -nums[i]. Sorting
lets us move pointers deterministically and skip duplicates cheaply: skip equal values
for the fixed index and after recording a triplet skip equal lo/hi values. This yields
O(n^2) time with O(1) extra space beyond the output.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class ThreeSum {

    public List<List<Integer>> threeSum(int[] nums) {
        Arrays.sort(nums); // sorting enables two-pointer sweep + easy dedupe
        List<List<Integer>> res = new ArrayList<>();
        int n = nums.length;
        for (int i = 0; i < n - 2; i++) {
            if (nums[i] > 0) break;                 // sorted: no way to reach 0 with positive start
            if (i > 0 && nums[i] == nums[i - 1]) continue; // skip duplicate fixed values
            int lo = i + 1, hi = n - 1;
            while (lo < hi) {
                int sum = nums[i] + nums[lo] + nums[hi];
                if (sum == 0) {
                    res.add(Arrays.asList(nums[i], nums[lo], nums[hi]));
                    lo++;
                    hi--;
                    // skip duplicate values at both pointers to avoid repeated triplets
                    while (lo < hi && nums[lo] == nums[lo - 1]) lo++;
                    while (lo < hi && nums[hi] == nums[hi + 1]) hi--;
                } else if (sum < 0) {
                    lo++; // need a larger sum
                } else {
                    hi--; // need a smaller sum
                }
            }
        }
        return res;
    }

    public static void main(String[] args) {
        ThreeSum sol = new ThreeSum();
        System.out.println(sol.threeSum(new int[]{-1, 0, 1, 2, -1, -4})); // [[-1, -1, 2], [-1, 0, 1]]
        System.out.println(sol.threeSum(new int[]{0, 0, 0}));             // [[0, 0, 0]]
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1) extra (excluding output / sort overhead).
   TIPS/GOTCHAS: Dedupe at THREE places - the fixed index, and lo/hi after a hit. The
   "break when nums[i] > 0" prune is a nice optimization on sorted data. */
