/*
Problem 04: Find K-th Smallest Pair Distance  [Binary Search | Hard]
LeetCode: 719 - https://leetcode.com/problems/find-k-th-smallest-pair-distance/

--- PROBLEM STATEMENT ---
The distance of a pair (a, b) is |a - b|. Given an integer array nums and an integer k,
return the k-th (1-based) smallest distance among all the n*(n-1)/2 pairs nums[i], nums[j]
with i < j.
Constraints:
  n == nums.length, 2 <= n <= 10^4
  0 <= nums[i] <= 10^6
  1 <= k <= n*(n-1)/2
Example:
  Input: nums = [1,3,1], k = 1
  Output: 0
  Explanation: pairs and distances: (1,3)=2, (1,1)=0, (3,1)=2. Sorted: 0,2,2. 1st smallest = 0.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach computes all n*(n-1)/2 pairwise distances, sorts them, and returns the
element at index k-1. Generating the distances is O(n^2) time and O(n^2) space, plus an
O(n^2 log n) sort. For n = 10^4 that is ~5*10^7 pairs which is too much memory and time,
so it does not scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort nums, then binary search on the answer distance d. The feasibility question is "how
many pairs have distance <= d?", which I count in O(n) using a sliding window over the
sorted array: for each right index, advance a left pointer until nums[right]-nums[left] <= d,
then every element in [left, right) forms a valid pair with right, adding (right-left). If
that count is >= k, the k-th distance is <= d, so I lower hi; otherwise raise lo. The
distance search range is [0, max-min]. Total O(n log n + n log(maxDist)).
*/

import java.util.Arrays;

class FindKthSmallestPairDistance {

    // Number of pairs (i<j) with distance <= d, using a sliding window on sorted nums.
    private static int countPairsAtMost(int[] nums, int d) {
        int count = 0;
        int left = 0;
        for (int right = 0; right < nums.length; right++) {
            // shrink window from the left until the span fits within d
            while (nums[right] - nums[left] > d) left++;
            // all indices in [left, right) pair with `right` and have distance <= d
            count += right - left;
        }
        return count;
    }

    public static int smallestDistancePair(int[] nums, int k) {
        Arrays.sort(nums);                       // distances only depend on sorted order
        int lo = 0;                              // smallest possible distance
        int hi = nums[nums.length - 1] - nums[0]; // largest possible distance
        // Binary search the smallest distance d that has >= k pairs at distance <= d.
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (countPairsAtMost(nums, mid) >= k) {
                hi = mid;        // enough pairs <= mid, the k-th lies at <= mid
            } else {
                lo = mid + 1;    // too few, the k-th distance is larger
            }
        }
        return lo;
    }

    public static void main(String[] args) {
        System.out.println(smallestDistancePair(new int[]{1,3,1}, 1));   // 0
        System.out.println(smallestDistancePair(new int[]{1,1,1}, 2));   // 0
        System.out.println(smallestDistancePair(new int[]{1,6,1}, 3));   // 5
    }
}

/* COMPLEXITY: Time O(n log n + n log(maxDist)), Space O(1) beyond the sort.
TIPS/GOTCHAS: Binary search the distance value, not an index. The count uses a monotone
sliding window (left never moves backward), keeping each feasibility check O(n). */
