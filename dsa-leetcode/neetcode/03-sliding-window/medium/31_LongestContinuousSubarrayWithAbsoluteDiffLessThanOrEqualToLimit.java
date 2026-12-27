/*
Problem 31: Longest Continuous Subarray With Absolute Diff Less Than or Equal to Limit  [Sliding Window | Medium]
LeetCode: 1438 - https://leetcode.com/problems/longest-continuous-subarray-with-absolute-diff-less-than-or-equal-to-limit/

--- PROBLEM STATEMENT ---
Given an array of integers `nums` and an integer `limit`, return the size of the longest non-empty
subarray such that the absolute difference between ANY two elements of this subarray is <= limit.
Equivalently, within the window: (max element - min element) <= limit.

Constraints:
  - 1 <= nums.length <= 1e5
  - 1 <= nums[i] <= 1e9
  - 0 <= limit <= 1e9

Example:
  Input:  nums = [8, 2, 4, 7], limit = 4
  Output: 2
  Explanation:
    [8]       max-min = 0  <= 4  (size 1)
    [8,2]     max-min = 6  > 4
    [2,4]     max-min = 2  <= 4  (size 2)
    [4,7]     max-min = 3  <= 4  (size 2)
    [2,4,7]   max-min = 5  > 4
  The longest valid subarray has size 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every subarray. For each start index i, extend the end index j to the right,
and while extending track the running max and min of nums[i..j]. As soon as (max - min) exceeds limit,
that start is exhausted, so move to i+1. Each window check is O(1) if you keep running max/min, but
there are O(n^2) subarrays to consider, giving O(n^2) time and O(1) extra space. For n up to 1e5 this
is roughly 1e10 operations and will time out.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sliding window with two monotonic deques to query the window's max and min in O(1) amortized.
maxDeque is decreasing (front = current window max); minDeque is increasing (front = current window min).
Expand the right edge each step, pushing into both deques while popping elements that break monotonicity.
After adding, if (maxDeque.front - minDeque.front) > limit, the window is invalid, so advance the left
edge one step and pop from a deque whenever its front equals the element leaving the window. Each index
is pushed/popped from each deque at most once, so the whole pass is O(n) time and O(n) space.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class LongestContinuousSubarrayWithAbsoluteDiffLessThanOrEqualToLimit {

    public int longestSubarray(int[] nums, int limit) {
        // maxDeque: monotonically decreasing -> front holds the max of the current window
        Deque<Integer> maxDeque = new ArrayDeque<>();
        // minDeque: monotonically increasing -> front holds the min of the current window
        Deque<Integer> minDeque = new ArrayDeque<>();

        int left = 0;      // left edge of the window
        int best = 0;      // answer: longest valid window length seen

        for (int right = 0; right < nums.length; right++) {
            int val = nums[right];

            // Maintain decreasing order in maxDeque: drop smaller values from the back.
            while (!maxDeque.isEmpty() && maxDeque.peekLast() < val) {
                maxDeque.pollLast();
            }
            maxDeque.offerLast(val);

            // Maintain increasing order in minDeque: drop larger values from the back.
            while (!minDeque.isEmpty() && minDeque.peekLast() > val) {
                minDeque.pollLast();
            }
            minDeque.offerLast(val);

            // If window max - min exceeds limit, shrink from the left until it is valid again.
            while (maxDeque.peekFirst() - minDeque.peekFirst() > limit) {
                // The element leaving the window is nums[left]; remove it from a deque
                // only if it is that deque's current front (i.e. it was the extreme value).
                if (maxDeque.peekFirst() == nums[left]) {
                    maxDeque.pollFirst();
                }
                if (minDeque.peekFirst() == nums[left]) {
                    minDeque.pollFirst();
                }
                left++;
            }

            // Window [left..right] is now valid; record its size.
            best = Math.max(best, right - left + 1);
        }

        return best;
    }

    public static void main(String[] args) {
        LongestContinuousSubarrayWithAbsoluteDiffLessThanOrEqualToLimit sol =
                new LongestContinuousSubarrayWithAbsoluteDiffLessThanOrEqualToLimit();

        // Example 1: expected 2
        int[] nums1 = {8, 2, 4, 7};
        System.out.println(sol.longestSubarray(nums1, 4)); // -> 2

        // Example 2: [2,4,7,2] is the longest valid window, expected 4
        int[] nums2 = {10, 1, 2, 4, 7, 2};
        System.out.println(sol.longestSubarray(nums2, 5)); // -> 4

        // Example 3: limit 0 means all elements must be equal, expected 3
        int[] nums3 = {4, 2, 2, 2, 4, 4, 2, 2};
        System.out.println(sol.longestSubarray(nums3, 0)); // -> 3
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (each index enters/leaves each deque once).
   TIPS/GOTCHAS: Store VALUES (not indices) so the front-equals-nums[left] check is clean; with
   duplicates you must still pop only when the front matches the leaving value, never both blindly. */
