/*
Problem 53: Number of Ways to Split Array  [Arrays & Hashing | Medium]
LeetCode: 2270 - https://leetcode.com/problems/number-of-ways-to-split-array/

--- PROBLEM STATEMENT ---
Given a 0-indexed integer array nums of length n, index i is a valid split if:
  1. The sum of the first i+1 elements >= the sum of the last n-i-1 elements, and
  2. There is at least one element to the right of i, i.e. 0 <= i < n-1.
Return the number of valid splits.

Constraints:
  2 <= nums.length <= 10^5
  -10^5 <= nums[i] <= 10^5   (values can be negative)

Example:
  Input:  nums = [10, 4, -8, 7]
  Output: 2
  (i=0: 10 >= 3 valid; i=1: 14 >= -1 valid; i=2: 6 >= 7 invalid)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate split index i from 0 to n-2, separately sum the left part
(0..i) and the right part (i+1..n-1) and compare them. Each split recomputes
two sums in O(n), so total time is O(n^2). For n up to 1e5 that's ~1e10
operations, far too slow. The redundant re-summing across overlapping ranges
is what we want to eliminate.

--- OPTIMAL (how I'd explain it in an interview) ---
Compute the total sum once. Walk a running prefix sum from left to right; at
index i the left sum is prefix and the right sum is total - prefix. Check
left >= right in O(1) per index, counting valid splits, but only for indices
i in 0..n-2 (must leave at least one element on the right). Use long for sums
to avoid overflow since values are signed and n is large. Single pass, O(n)
time, O(1) extra space.
*/

class NumberOfWaysToSplitArray {

    public int waysToSplitArray(int[] nums) {
        long total = 0;
        for (int x : nums) total += x;   // total sum (use long to avoid overflow)

        int ways = 0;
        long left = 0;                   // running prefix sum of nums[0..i]
        // Stop at n-2: index n-1 would leave nothing on the right (invalid).
        for (int i = 0; i < nums.length - 1; i++) {
            left += nums[i];
            long right = total - left;   // sum of nums[i+1 .. n-1]
            if (left >= right) ways++;   // valid split
        }
        return ways;
    }

    public static void main(String[] args) {
        NumberOfWaysToSplitArray sol = new NumberOfWaysToSplitArray();
        System.out.println(sol.waysToSplitArray(new int[]{10, 4, -8, 7})); // 2
        System.out.println(sol.waysToSplitArray(new int[]{2, 3, 1, 0}));   // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use long for the sums (n=1e5 * value 1e5 overflows int); the loop must end at n-2 so the right side is never empty. */
