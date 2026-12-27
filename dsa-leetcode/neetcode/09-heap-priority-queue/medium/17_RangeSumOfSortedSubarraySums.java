/*
Problem 17: Range Sum of Sorted Subarray Sums  [Heap / Priority Queue | Medium]
LeetCode: 1508 - https://leetcode.com/problems/range-sum-of-sorted-subarray-sums/

--- PROBLEM STATEMENT ---
Given the array nums of n positive integers, compute the sum of every contiguous subarray. There are
n*(n+1)/2 such subarray sums. Sort all of those sums in non-decreasing order, then return the sum of
the values from index left to index right (1-indexed, inclusive). Because the answer can be large,
return it modulo 1e9 + 7.
Constraints: 1 <= n <= 1000; 1 <= nums[i] <= 100; 1 <= left <= right <= n*(n+1)/2.

Example:
  Input:  nums = [1,2,3,4], n = 4, left = 1, right = 5
  Output: 13
  Explanation: subarray sums sorted = [1,2,3,3,4,5,6,7,9,10]; sum of indices 1..5 = 1+2+3+3+4 = 13.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all O(n^2) subarray sums (using a running prefix to compute each sum in O(1)), store them in
a list, sort the list (O(n^2 log n)), then add up the entries from index left-1 to right-1. With
n up to 1000 there are up to ~500k sums; sorting them all is fine and straightforward, just memory-heavy.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a min-heap to generate subarray sums in increasing order without materializing all of them at once.
Seed the heap with each single-element subarray as [sum, startIndex, endIndex]. Pop the smallest; that's
the next sum in sorted order. To get the next candidate from that start, extend the subarray by one
element (endIndex+1) and push it. Pop right times, accumulating the sums whose 1-based rank is in
[left, right]. This yields the sorted order lazily in O(right * log n) heap operations.
*/

import java.util.PriorityQueue;

class RangeSumOfSortedSubarraySums {

    private static final int MOD = 1_000_000_007;

    public int rangeSum(int[] nums, int n, int left, int right) {
        // Heap entries: [currentSum, startIndex, endIndex]; ordered by currentSum ascending.
        PriorityQueue<int[]> heap = new PriorityQueue<>((a, b) -> a[0] - b[0]);

        // Seed with all length-1 subarrays.
        for (int i = 0; i < n; i++) heap.offer(new int[]{nums[i], i, i});

        long total = 0;
        // Pop sums in sorted order; ranks are 1-based.
        for (int rank = 1; rank <= right; rank++) {
            int[] cur = heap.poll();
            if (rank >= left) total = (total + cur[0]) % MOD; // inside [left, right]

            int sum = cur[0], start = cur[1], end = cur[2];
            // Extend this subarray by one element to produce the next candidate from this start.
            if (end + 1 < n) {
                heap.offer(new int[]{sum + nums[end + 1], start, end + 1});
            }
        }
        return (int) total;
    }

    public static void main(String[] args) {
        RangeSumOfSortedSubarraySums s = new RangeSumOfSortedSubarraySums();
        System.out.println(s.rangeSum(new int[]{1, 2, 3, 4}, 4, 1, 5));  // 13
        System.out.println(s.rangeSum(new int[]{1, 2, 3, 4}, 4, 3, 4));  // 6
        System.out.println(s.rangeSum(new int[]{1, 2, 3, 4}, 4, 1, 10)); // 50
    }
}

/* COMPLEXITY: Time O(right * log n) with the heap, Space O(n). (Brute force is O(n^2 log n).)
   TIPS/GOTCHAS: Ranks are 1-indexed and inclusive of both left and right. Take the modulo while
   accumulating to avoid overflow. The heap generates sums lazily so you never store all O(n^2) of them. */
