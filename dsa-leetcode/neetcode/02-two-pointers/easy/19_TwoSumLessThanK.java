/*
Problem 19: Two Sum Less Than K  [Two Pointers | Easy]
LeetCode: 1099 - https://leetcode.com/problems/two-sum-less-than-k/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array nums of integers and integer k, return the maximum sum such that there
exists i < j with nums[i] + nums[j] = sum and sum < k. If no i, j exist satisfying this
equation, return -1.

Constraints:
  1 <= nums.length <= 100
  1 <= nums[i] <= 1000
  1 <= k <= 2000

Example:
  Input:  nums = [34,23,1,24,75,33,54,8], k = 60
  Output: 58
  (34 + 24 = 58 < 60, and it is the largest such pair sum strictly below 60.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Check every pair (i, j) with i < j, compute nums[i] + nums[j], and track the maximum sum
that stays strictly below k. This is straightforward and correct, requiring O(n^2) time
to examine all pairs and O(1) extra space. For the small constraints here it would pass,
but it does redundant work and doesn't scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the array, then use two pointers: lo at the start and hi at the end. Compute
sum = nums[lo] + nums[hi]. If sum < k, this is a valid candidate, so update the best
answer and move lo right to try to grow the sum toward k. If sum >= k, the sum is too
big, so move hi left to shrink it. Each pointer moves at most n steps, giving O(n) after
the O(n log n) sort and O(1) extra space. Sorting lets us decide which pointer to move
greedily without missing the best feasible pair.
*/

import java.util.Arrays;

class TwoSumLessThanK {

    public int twoSumLessThanK(int[] nums, int k) {
        Arrays.sort(nums); // sort ascending to enable two-pointer scanning
        int lo = 0, hi = nums.length - 1;
        int best = -1; // best valid sum found so far (-1 if none)

        while (lo < hi) {
            int sum = nums[lo] + nums[hi];
            if (sum < k) {
                // valid pair; record it and try a larger sum by moving lo right
                best = Math.max(best, sum);
                lo++;
            } else {
                // sum too large (>= k); shrink it by moving hi left
                hi--;
            }
        }
        return best;
    }

    public static void main(String[] args) {
        TwoSumLessThanK sol = new TwoSumLessThanK();
        System.out.println(sol.twoSumLessThanK(new int[]{34, 23, 1, 24, 75, 33, 54, 8}, 60)); // 58
        System.out.println(sol.twoSumLessThanK(new int[]{10, 20, 30}, 15)); // -1
    }
}

/* COMPLEXITY: Time O(n log n) for the sort (linear two-pointer pass after),
   Space O(1) extra. TIPS/GOTCHAS: Comparison is STRICTLY less than k; return -1 when no
   feasible pair exists, and update best only when sum < k before advancing lo. */
