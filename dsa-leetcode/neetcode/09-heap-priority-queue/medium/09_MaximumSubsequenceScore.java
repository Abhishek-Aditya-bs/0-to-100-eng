/*
Problem 09: Maximum Subsequence Score  [Heap / Priority Queue | Medium]
LeetCode: 2542 - https://leetcode.com/problems/maximum-subsequence-score/

--- PROBLEM STATEMENT ---
You are given two 0-indexed integer arrays nums1 and nums2 of equal length n, and a positive integer k.
You must choose a subsequence of indices of length EXACTLY k. For chosen indices, the score is:
  (sum of the selected nums1 values) * (minimum of the selected nums2 values).
Return the MAXIMUM possible score over all length-k index subsequences.
Constraints: n == nums1.length == nums2.length; 1 <= n <= 10^5; 0 <= nums1[i], nums2[j] <= 10^5;
1 <= k <= n.
Example:
  Input:  nums1 = [1,3,3,2], nums2 = [2,1,3,4], k = 3
  Output: 12
  Explanation: pick indices 0,2,3 -> nums1 sum = 1+3+2 = 6, nums2 min = min(2,3,4) = 2, score = 12.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every length-k subset of indices, compute the nums1 sum and the nums2 min for each, multiply,
and keep the max. There are C(n, k) subsets, which is exponential — utterly infeasible for n up to 10^5.
We need to exploit the structure of "sum times min" rather than brute enumeration.

--- OPTIMAL (how I'd explain it in an interview) ---
The score's min factor comes from nums2, so fix which element is the MINIMUM of nums2 in the chosen set:
sort the index pairs by nums2 DESCENDING. Iterate; the current pair's nums2 is the smallest seen so far,
so it acts as the min for any window using earlier (larger-nums2) elements. Keep a MIN-heap of the chosen
nums1 values and a running sum; once we have k elements, score = runningSum * currentNums2. When the heap
exceeds k, pop the SMALLEST nums1 value to keep the sum maximal. Track the best score. O(n log n).
*/

import java.util.*;

class MaximumSubsequenceScore {
    public long maxScore(int[] nums1, int[] nums2, int k) {
        int n = nums1.length;
        // Pair up and sort by nums2 DESCENDING so each step's nums2 is the running minimum.
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> nums2[b] - nums2[a]);

        // Min-heap of chosen nums1 values; we evict the smallest to maximize the kept sum.
        PriorityQueue<Integer> minHeap = new PriorityQueue<>();
        long sum = 0, best = 0;

        for (int i : idx) {
            minHeap.offer(nums1[i]);                 // tentatively include this index's nums1
            sum += nums1[i];
            if (minHeap.size() > k) {
                sum -= minHeap.poll();               // drop smallest nums1 to keep exactly k largest
            }
            if (minHeap.size() == k) {
                // nums2[i] is the smallest nums2 among the k chosen (sorted desc) -> it's the min factor.
                best = Math.max(best, sum * (long) nums2[i]);
            }
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumSubsequenceScore sol = new MaximumSubsequenceScore();
        System.out.println(sol.maxScore(new int[]{1,3,3,2}, new int[]{2,1,3,4}, 3));  // 12
        System.out.println(sol.maxScore(new int[]{4,2,3,1,1}, new int[]{7,5,10,9,6}, 1)); // 30
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Sort by nums2 DESC so the current element is the guaranteed min for the window. Use
   long for the product (sum up to ~10^10). Keep the k LARGEST nums1 via a min-heap eviction. */
