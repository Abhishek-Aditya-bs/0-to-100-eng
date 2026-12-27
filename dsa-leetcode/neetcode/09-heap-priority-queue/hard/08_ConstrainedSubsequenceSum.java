/*
Problem 08: Constrained Subsequence Sum  [Heap / Priority Queue | Hard]
LeetCode: 1425 - https://leetcode.com/problems/constrained-subsequence-sum/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return the maximum sum of a non-empty
subsequence such that for every two consecutive elements in the subsequence, nums[i]
and nums[j] (with i < j), the condition j - i <= k is satisfied. A subsequence keeps
the original relative order; consecutive chosen indices must be within distance k.

Key constraints:
  - 1 <= k <= nums.length <= 10^5.
  - -10^4 <= nums[i] <= 10^4.

Worked example:
  Input:  nums = [10,2,-10,5,20], k = 2
  Output: 37
  Explanation: pick subsequence [10, 2, 5, 20] (indices 0,1,3,4); gaps are <= 2 and
  sum = 37.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Define dp[i] = best subsequence sum ending exactly at index i. Then dp[i] = nums[i] +
max(0, max dp[j] for i-k <= j < i). Computing that inner max by scanning the previous
k entries for each i gives O(n*k), which for n=10^5 and k=10^5 is 10^10 - too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Same DP, but speed up the windowed max. We need the maximum dp value over a sliding
window of the previous k indices. Use a max-heap storing (dp[j], j); for each i, pop
entries whose index is out of the window (j < i-k), then the heap top is the best
reachable predecessor. dp[i] = nums[i] + max(0, heapTop). Push (dp[i], i). The answer
is the max dp over all i. A monotonic deque gives O(n); the heap gives O(n log n),
which is the classic PQ-flavored solution.
*/

import java.util.PriorityQueue;

class ConstrainedSubsequenceSum {

    public int constrainedSubsetSum(int[] nums, int k) {
        int n = nums.length;
        // Max-heap of {dpValue, index}; lets us query the best predecessor in window.
        PriorityQueue<int[]> maxHeap = new PriorityQueue<>((a, b) -> b[0] - a[0]);

        int best = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            // Discard predecessors that are now farther than k away (out of window).
            while (!maxHeap.isEmpty() && maxHeap.peek()[1] < i - k) {
                maxHeap.poll();
            }
            // Best subsequence sum ending at i: take the best in-window dp if positive,
            // otherwise start fresh at nums[i].
            int prevBest = maxHeap.isEmpty() ? 0 : Math.max(0, maxHeap.peek()[0]);
            int dp = nums[i] + prevBest;

            best = Math.max(best, dp);
            maxHeap.offer(new int[]{dp, i}); // make dp available to future indices
        }
        return best;
    }

    public static void main(String[] args) {
        ConstrainedSubsequenceSum sol = new ConstrainedSubsequenceSum();
        System.out.println(sol.constrainedSubsetSum(new int[]{10, 2, -10, 5, 20}, 2)); // 37
        System.out.println(sol.constrainedSubsetSum(new int[]{-1, -2, -3}, 1));        // -1
        System.out.println(sol.constrainedSubsetSum(new int[]{10, -2, -10, -5, 20}, 2)); // 23
    }
}

/* COMPLEXITY: Time O(n log n) with the heap (O(n) with a monotonic deque), Space O(n).
   TIPS/GOTCHAS: Lazy-delete stale heap entries by checking the index against i-k at
   the TOP only. max(0, prevBest) lets a subsequence restart when all neighbors hurt;
   never force-include a negative predecessor. */
