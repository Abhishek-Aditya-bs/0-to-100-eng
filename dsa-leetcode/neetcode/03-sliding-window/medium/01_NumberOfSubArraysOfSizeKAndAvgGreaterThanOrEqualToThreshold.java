/*
Problem 01: Number of Sub Arrays of Size K and Avg Greater than or Equal to Threshold  [Sliding Window | Medium]
LeetCode: 1343 - https://leetcode.com/problems/number-of-sub-arrays-of-size-k-and-average-greater-than-or-equal-to-threshold/

--- PROBLEM STATEMENT ---
Given an array of integers arr and two integers k and threshold, return the number of
sub-arrays of size k and average greater than or equal to threshold.

Constraints:
  1 <= arr.length <= 10^5
  1 <= arr[i] <= 10^4
  1 <= k <= arr.length
  0 <= threshold <= 10^4

Worked example:
  Input: arr = [2,2,2,2,5,5,5,8], k = 3, threshold = 4
  Output: 3
  Explanation: Sub-arrays [2,5,5],[5,5,5] and [5,5,8] have averages 4, 5, 6 respectively.
  All other windows of size 3 have averages < 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every starting index i from 0 to n-k, take the window arr[i..i+k-1], sum its k elements,
divide by k, and check whether the average is >= threshold. Each window costs O(k) to sum,
and there are O(n) windows, so this is O(n*k) time and O(1) extra space. For n up to 1e5 and
k large this is too slow, because we re-sum overlapping elements repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a fixed-size sliding window. Instead of comparing average to threshold (which involves
division), compare the window SUM to k*threshold to stay in integer arithmetic. Compute the
first window's sum, then slide: add the new right element and subtract the element leaving on
the left. At each full-size window, test sum >= k*threshold and count it. This is O(n) time and
O(1) space since each element is added and removed exactly once.
*/

class NumberOfSubArraysOfSizeKAndAvgGreaterThanOrEqualToThreshold {

    public int numOfSubarrays(int[] arr, int k, int threshold) {
        // Compare sum against k*threshold to avoid floating-point division.
        long target = (long) k * threshold;
        long windowSum = 0;
        int count = 0;

        // Build the first window of size k.
        for (int i = 0; i < k; i++) {
            windowSum += arr[i];
        }
        if (windowSum >= target) count++;

        // Slide the window one step at a time across the rest of the array.
        for (int right = k; right < arr.length; right++) {
            windowSum += arr[right];          // add incoming element on the right
            windowSum -= arr[right - k];      // remove outgoing element on the left
            if (windowSum >= target) count++; // current full window qualifies?
        }

        return count;
    }

    public static void main(String[] args) {
        NumberOfSubArraysOfSizeKAndAvgGreaterThanOrEqualToThreshold sol =
                new NumberOfSubArraysOfSizeKAndAvgGreaterThanOrEqualToThreshold();

        System.out.println(sol.numOfSubarrays(new int[]{2, 2, 2, 2, 5, 5, 5, 8}, 3, 4)); // 3
        System.out.println(sol.numOfSubarrays(new int[]{11, 13, 17, 23, 29, 31, 7, 5, 2, 3}, 3, 5)); // 6
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Avoid division—compare sum to k*threshold (use long to dodge int overflow on big windows). */
