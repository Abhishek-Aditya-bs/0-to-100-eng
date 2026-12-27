/*
Problem 11: Maximum Sum of 3 Non-Overlapping Subarrays  [1-D Dynamic Programming | Hard]
LeetCode: 689 - https://leetcode.com/problems/maximum-sum-of-3-non-overlapping-subarrays/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, find three NON-OVERLAPPING subarrays of
length k each with maximum total sum, and return them as an array of their starting indices.
If there are multiple answers, return the lexicographically smallest one.

Constraints:
  - 1 <= nums.length <= 2 * 10^4
  - 1 <= nums[i] < 2^16
  - 1 <= k <= floor(nums.length / 3)

Example:
  Input:  nums = [1,2,1,2,6,7,5,1], k = 2
  Output: [0,3,5]
  Explanation: subarrays [1,2] (idx 0), [6,7] (idx 3), [5,1] (idx 5). Sum = 3+13+6 = 22.
               [3,5] could also be chosen but [0,3,5] is lexicographically smaller.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Precompute the window sum of every length-k subarray. Then try every triple of start
indices (i, j, l) with i + k <= j and j + k <= l, sum the three window sums, and keep the
best (lexicographically smallest on ties). There are O(n^3) such triples, so this is far too
slow for n up to 20000. Even reducing to O(n^2) by fixing the middle window is borderline.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix the MIDDLE window at start index j. The best left window must lie entirely in [0, j),
and the best right window in [j+k, n). Precompute window sums, then build two helper arrays:
left[j] = index of the best (earliest on tie) window in nums[0..j+k-1], and right[j] = index
of the best (earliest on tie) window in nums[j..n-1]. Sweep every valid middle j, combine
left[j-k] + middle + right[j+k], and track the max with lexicographic tie-breaking. This is
O(n) time. The earliest-on-tie scanning of left/right naturally gives the lexicographically
smallest answer.
*/

import java.util.Arrays;

class MaximumSumOf3NonOverlappingSubarrays {

    public int[] maxSumOfThreeSubarrays(int[] nums, int k) {
        int n = nums.length;
        int numWindows = n - k + 1; // number of length-k windows

        // windowSum[i] = sum of nums[i .. i+k-1]
        int[] windowSum = new int[numWindows];
        int running = 0;
        for (int i = 0; i < n; i++) {
            running += nums[i];
            if (i >= k) running -= nums[i - k]; // slide window
            if (i >= k - 1) windowSum[i - k + 1] = running;
        }

        // left[i] = start index of the best window in windows [0 .. i] (earliest on tie)
        int[] left = new int[numWindows];
        int best = 0;
        for (int i = 0; i < numWindows; i++) {
            if (windowSum[i] > windowSum[best]) best = i; // strict > keeps earliest index on tie
            left[i] = best;
        }

        // right[i] = start index of the best window in windows [i .. end] (earliest on tie)
        int[] right = new int[numWindows];
        best = numWindows - 1;
        for (int i = numWindows - 1; i >= 0; i--) {
            if (windowSum[i] >= windowSum[best]) best = i; // >= so we prefer the smaller index on tie
            right[i] = best;
        }

        int[] ans = new int[]{-1, -1, -1};
        int maxTotal = -1;
        // Fix middle window start j; left window ends before j, right window starts after j+k-1
        for (int j = k; j + k < numWindows + k - 1 + 1; j++) {
            // valid range: left needs j-k >= 0, right needs j+k <= numWindows-1
            if (j - k < 0 || j + k > numWindows - 1) continue;
            int l = left[j - k];
            int r = right[j + k];
            int total = windowSum[l] + windowSum[j] + windowSum[r];
            if (total > maxTotal) { // strict > preserves lexicographically smallest from left/right scans
                maxTotal = total;
                ans = new int[]{l, j, r};
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        MaximumSumOf3NonOverlappingSubarrays s = new MaximumSumOf3NonOverlappingSubarrays();
        System.out.println(Arrays.toString(s.maxSumOfThreeSubarrays(new int[]{1, 2, 1, 2, 6, 7, 5, 1}, 2))); // [0, 3, 5]
        System.out.println(Arrays.toString(s.maxSumOfThreeSubarrays(new int[]{1, 2, 1, 2, 1, 2, 1, 2, 1}, 2))); // [0, 2, 4]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Use strict > on the left scan and >= on the right scan (with reverse iteration)
   plus strict > when combining, so ties resolve to the lexicographically smallest index triple. */
