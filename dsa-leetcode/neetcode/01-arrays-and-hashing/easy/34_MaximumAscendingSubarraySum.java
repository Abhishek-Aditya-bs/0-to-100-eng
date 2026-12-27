/*
Problem 34: Maximum Ascending Subarray Sum  [Arrays & Hashing | Easy]
LeetCode: 1800 - https://leetcode.com/problems/maximum-ascending-subarray-sum/

--- PROBLEM STATEMENT ---
Given an array of positive integers nums, return the maximum possible sum of an
ascending subarray in nums. A subarray is a contiguous sequence of numbers. A
subarray [nums[l], nums[l+1], ..., nums[r]] is ascending if for all i in [l, r-1]
we have nums[i] < nums[i+1]. A subarray of size 1 is trivially ascending.

Constraints:
- 1 <= nums.length <= 100
- 1 <= nums[i] <= 100

Example:
  Input:  nums = [10,20,30,5,10,50]
  Output: 65    (ascending subarray [5,10,50] sums to 65)
  Input:  nums = [10,20,30,40,50]
  Output: 150
  Input:  nums = [12,17,15,13,10,11,12]
  Output: 33    ([10,11,12])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could pick every start index, extend rightward while the sequence keeps strictly
ascending, summing as I go, and track the maximum sum. That is O(n^2) because each
start may scan most of the array. It's perfectly correct for the small constraints
here but recomputes overlapping ascending runs.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that ascending runs partition the array, so I only need a single
sweep maintaining the running sum of the CURRENT ascending run. While each element
is strictly greater than the previous, I add it to the running sum; the moment the
strict-ascending condition breaks I restart the running sum at the current element.
I keep a global maximum across all runs. One O(n) pass, O(1) space.
*/

class MaximumAscendingSubarraySum {
    public int maxAscendingSum(int[] nums) {
        int best = nums[0];    // best sum found so far (at least the first element)
        int current = nums[0]; // running sum of the current ascending run

        for (int i = 1; i < nums.length; i++) {
            if (nums[i] > nums[i - 1]) {
                current += nums[i]; // run continues ascending, accumulate
            } else {
                current = nums[i];  // run broke (equal or smaller); start fresh
            }
            best = Math.max(best, current); // update global maximum
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumAscendingSubarraySum sol = new MaximumAscendingSubarraySum();
        System.out.println(sol.maxAscendingSum(new int[]{10,20,30,5,10,50}));    // 65
        System.out.println(sol.maxAscendingSum(new int[]{12,17,15,13,10,11,12})); // 33
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The condition is STRICTLY greater (nums[i] > nums[i-1]); equal values break the
   run. Initialize both best and current to nums[0], not 0. */
