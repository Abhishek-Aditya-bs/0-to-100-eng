/*
Problem 04: Minimum Difference Between Highest And Lowest of K Scores  [Sliding Window | Easy]
LeetCode: 1984 - https://leetcode.com/problems/minimum-difference-between-highest-and-lowest-of-k-scores/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array nums, where nums[i] is the score of the
i-th student, and an integer k. Pick the scores of any k students so that the
difference between the highest and the lowest of the chosen k scores is
minimized. Return the minimum possible difference.

Key constraints:
  - 1 <= k <= nums.length <= 1000
  - 0 <= nums[i] <= 10^5

Example:
  Input:  nums = [9,4,1,7], k = 2
  Output: 2   (pick [9,7] -> 9 - 7 = 2, the smallest possible difference)

  Input:  nums = [90], k = 1
  Output: 0   (a single score -> difference 90 - 90 = 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subset of k students, compute the max minus the min within each
subset, and keep the smallest such difference. There are C(n, k) subsets, so this
is exponential in the worst case and far too slow. Even restricting to picking k
elements naively explodes combinatorially; it is correct but impractical.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: only the chosen min and max matter, and for a fixed min the best
max is the smallest possible. After sorting nums ascending, the k students giving
the smallest spread must be k CONSECUTIVE elements, because any non-consecutive
pick has a span at least as large. So sort, then slide a window of size k: the
difference is nums[i + k - 1] - nums[i] (last minus first in the sorted window).
Take the minimum over all windows. This is O(n log n) for the sort plus O(n) scan.
*/

import java.util.Arrays;

class MinimumDifferenceBetweenHighestAndLowestOfKScores {

    public int minimumDifference(int[] nums, int k) {
        // A single student always yields difference 0.
        if (k == 1) return 0;

        Arrays.sort(nums); // sort ascending so optimal k picks are contiguous

        int minDiff = Integer.MAX_VALUE;
        // Slide a window of size k over the sorted array.
        for (int i = 0; i + k - 1 < nums.length; i++) {
            // Window is nums[i .. i+k-1]; sorted, so min=nums[i], max=nums[i+k-1].
            int diff = nums[i + k - 1] - nums[i];
            minDiff = Math.min(minDiff, diff);
        }
        return minDiff;
    }

    public static void main(String[] args) {
        MinimumDifferenceBetweenHighestAndLowestOfKScores sol =
                new MinimumDifferenceBetweenHighestAndLowestOfKScores();

        System.out.println(sol.minimumDifference(new int[]{9, 4, 1, 7}, 2)); // 2
        System.out.println(sol.minimumDifference(new int[]{90}, 1));         // 0
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(log n) for sort recursion (O(1) extra otherwise).
   TIPS/GOTCHAS: Sorting is what makes the window valid - the optimal k scores are always contiguous
   after sorting. Handle k==1 -> 0 early. Window end index is i+k-1, not i+k. */
