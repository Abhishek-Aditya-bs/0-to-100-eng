/*
Problem 33: Longest Strictly Increasing or Strictly Decreasing Subarray  [Arrays & Hashing | Easy]
LeetCode: 3105 - https://leetcode.com/problems/longest-strictly-increasing-or-strictly-decreasing-subarray/

--- PROBLEM STATEMENT ---
You are given an array of integers nums. Return the length of the longest subarray
of nums which is either strictly increasing or strictly decreasing.
- An array is strictly increasing if each element is strictly greater than its
  previous element (where one exists).
- An array is strictly decreasing if each element is strictly smaller than its
  previous element (where one exists).
A subarray is a contiguous, non-empty sequence of elements.

Constraints:
- 1 <= nums.length <= 50
- 1 <= nums[i] <= 50

Example:
  Input:  nums = [1,4,3,3,2]
  Output: 2     (longest strictly inc is [1,4]; longest strictly dec is [4,3] or [3,2])
  Input:  nums = [3,3,3,3]
  Output: 1
  Input:  nums = [3,2,1]
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could enumerate every subarray by choosing a start and end index, then check
whether that slice is strictly increasing or strictly decreasing by scanning it.
There are O(n^2) subarrays and verifying each costs up to O(n), so it's O(n^3)
overall (O(n^2) with incremental checks). Correct but unnecessary given the local
structure of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the answer is determined by consecutive run lengths, so I
sweep once tracking two running counters: inc (length of the current strictly
increasing run ending here) and dec (current strictly decreasing run). If the
current element is greater than the previous, inc grows and dec resets to 1; if
smaller, dec grows and inc resets; if equal, both reset to 1. I update the global
max each step. Single O(n) pass, O(1) space.
*/

class LongestStrictlyIncreasingOrStrictlyDecreasingSubarray {
    public int longestMonotonicSubarray(int[] nums) {
        int best = 1; // every single element is a valid length-1 subarray
        int inc = 1;  // length of current strictly increasing run ending at i
        int dec = 1;  // length of current strictly decreasing run ending at i

        for (int i = 1; i < nums.length; i++) {
            if (nums[i] > nums[i - 1]) {
                inc++;     // extend increasing run
                dec = 1;   // decreasing run breaks, restart at this element
            } else if (nums[i] < nums[i - 1]) {
                dec++;     // extend decreasing run
                inc = 1;   // increasing run breaks
            } else {
                inc = 1;   // equal values break BOTH (strictness required)
                dec = 1;
            }
            // Track the longest run found so far in either direction.
            best = Math.max(best, Math.max(inc, dec));
        }
        return best;
    }

    public static void main(String[] args) {
        LongestStrictlyIncreasingOrStrictlyDecreasingSubarray sol =
                new LongestStrictlyIncreasingOrStrictlyDecreasingSubarray();
        System.out.println(sol.longestMonotonicSubarray(new int[]{1,4,3,3,2})); // 2
        System.out.println(sol.longestMonotonicSubarray(new int[]{3,3,3,3}));   // 1
        System.out.println(sol.longestMonotonicSubarray(new int[]{3,2,1}));     // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Equal adjacent values reset BOTH counters to 1 because strict monotonicity
   forbids ties; never let inc/dec drop below 1. */
