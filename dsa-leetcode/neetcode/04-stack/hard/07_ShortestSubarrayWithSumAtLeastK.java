/*
Problem 07: Shortest Subarray with Sum at Least K  [Stack | Hard]
LeetCode: 862 - https://leetcode.com/problems/shortest-subarray-with-sum-at-least-k/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return the length of the shortest non-empty
contiguous subarray whose sum is at least k. If there is no such subarray, return -1.
Note: nums may contain NEGATIVE numbers (this is what makes it hard).
Constraints: 1 <= nums.length <= 10^5, -10^5 <= nums[i] <= 10^5, 1 <= k <= 10^9.

Example:
  Input:  nums = [2,-1,2], k = 3
  Output: 3
  The whole array sums to 3 (>= k); no shorter subarray reaches 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every start index and extend the end, accumulating the sum, recording the shortest
window whose sum reaches k. That's O(n^2) time and O(1) space. A sliding window does NOT work
here because negatives mean growing the window can decrease the sum, so the monotonic
shrink/grow invariant of the classic positive-only sliding window breaks down.

--- OPTIMAL (how I'd explain it in an interview) ---
Build prefix sums P where P[j] - P[i] is the sum of nums[i..j-1]. We want the smallest j-i with
P[j] - P[i] >= k. Maintain a monotonic INCREASING deque of candidate indices i (by prefix value).
For each j: (1) while P[j] - P[front] >= k, that front gives a valid window - record j-front and
pop it from the front (it can never give a shorter window for a later j). (2) while P[j] <= P[back],
pop the back, because a later j would always prefer the smaller, more-recent prefix index. Then
push j. Both ends are monotonic, each index enters/leaves once: O(n) time, O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class ShortestSubarrayWithSumAtLeastK {

    public int shortestSubarray(int[] nums, int k) {
        int n = nums.length;
        long[] prefix = new long[n + 1];                 // long to avoid overflow
        for (int i = 0; i < n; i++) prefix[i + 1] = prefix[i] + nums[i];

        Deque<Integer> deque = new ArrayDeque<>();        // indices, prefix values increasing
        int best = Integer.MAX_VALUE;

        for (int j = 0; j <= n; j++) {
            // (1) Pop fronts that already satisfy the >= k condition; they yield valid windows.
            while (!deque.isEmpty() && prefix[j] - prefix[deque.peekFirst()] >= k) {
                best = Math.min(best, j - deque.pollFirst());
            }
            // (2) Maintain increasing prefix values: drop backs that are >= current prefix.
            while (!deque.isEmpty() && prefix[deque.peekLast()] >= prefix[j]) {
                deque.pollLast();
            }
            deque.offerLast(j);
        }
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    public static void main(String[] args) {
        ShortestSubarrayWithSumAtLeastK s = new ShortestSubarrayWithSumAtLeastK();
        System.out.println(s.shortestSubarray(new int[]{2, -1, 2}, 3));   // 3
        System.out.println(s.shortestSubarray(new int[]{1, 2}, 4));       // -1
        System.out.println(s.shortestSubarray(new int[]{84, -37, 32, 40, 95}, 167)); // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Use long prefix sums (values can hit 10^10). Popping a satisfied front is safe
   because any later j would only give a longer window from that same front. This is the negatives
   variant - a plain two-pointer sliding window is WRONG here. */
