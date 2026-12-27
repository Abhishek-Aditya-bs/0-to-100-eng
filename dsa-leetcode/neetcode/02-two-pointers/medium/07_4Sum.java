/*
Problem 07: 4Sum  [Two Pointers | Medium]
LeetCode: 18 - https://leetcode.com/problems/4sum/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer target, return all unique quadruplets
[nums[a], nums[b], nums[c], nums[d]] with distinct indices a, b, c, d such that the
four values sum to target. The solution set must not contain duplicate quadruplets.

Constraints:
  1 <= nums.length <= 200
  -10^9 <= nums[i] <= 10^9
  -10^9 <= target <= 10^9   (use long for sums to avoid int overflow)

Example:
  Input:  nums = [1,0,-1,0,-2,2], target = 0
  Output: [[-2,-1,1,2],[-2,0,0,2],[-1,0,0,1]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Four nested loops enumerate every quadruplet and keep those matching target, deduping
via a set of sorted tuples. That is O(n^4) time plus dedupe space. It is correct but
clearly too slow and wasteful; the four loops repeat a lot of comparison work that
sorting could prune.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort, then fix the two outer indices i and j with nested loops and reduce the inner
problem to Two Sum II on the sorted suffix via a (lo, hi) two-pointer sweep. Skip
duplicate values at each of the four positions to avoid repeated quadruplets, and use
long arithmetic since sums can overflow int. This gives O(n^3) time, a big improvement
over the quartic brute force, with O(1) extra space beyond output.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class FourSum {

    public List<List<Integer>> fourSum(int[] nums, int target) {
        Arrays.sort(nums);
        List<List<Integer>> res = new ArrayList<>();
        int n = nums.length;
        for (int i = 0; i < n - 3; i++) {
            if (i > 0 && nums[i] == nums[i - 1]) continue;       // skip duplicate first values
            for (int j = i + 1; j < n - 2; j++) {
                if (j > i + 1 && nums[j] == nums[j - 1]) continue; // skip duplicate second values
                int lo = j + 1, hi = n - 1;
                while (lo < hi) {
                    long sum = (long) nums[i] + nums[j] + nums[lo] + nums[hi]; // long avoids overflow
                    if (sum == target) {
                        res.add(Arrays.asList(nums[i], nums[j], nums[lo], nums[hi]));
                        lo++;
                        hi--;
                        while (lo < hi && nums[lo] == nums[lo - 1]) lo++; // skip dup lo
                        while (lo < hi && nums[hi] == nums[hi + 1]) hi--; // skip dup hi
                    } else if (sum < target) {
                        lo++;
                    } else {
                        hi--;
                    }
                }
            }
        }
        return res;
    }

    public static void main(String[] args) {
        FourSum sol = new FourSum();
        System.out.println(sol.fourSum(new int[]{1, 0, -1, 0, -2, 2}, 0));
        // [[-2, -1, 1, 2], [-2, 0, 0, 2], [-1, 0, 0, 1]]
        System.out.println(sol.fourSum(new int[]{2, 2, 2, 2, 2}, 8)); // [[2, 2, 2, 2]]
    }
}

/* COMPLEXITY: Time O(n^3), Space O(1) extra (excluding output / sort).
   TIPS/GOTCHAS: Cast to long for the sum - int overflow is a real trap with 10^9 values.
   Dedupe at all four positions. This is just 3Sum with one more fixed outer loop. */
