/*
Problem 08: Minimum Number of Removals to Make Mountain Array  [1-D Dynamic Programming | Hard]
LeetCode: 1671 - https://leetcode.com/problems/minimum-number-of-removals-to-make-mountain-array/

--- PROBLEM STATEMENT ---
An array is a mountain array if there exists an index i (0 < i < n-1) such that the elements
strictly increase up to i and strictly decrease after i (both sides must be non-empty). Given an
integer array nums, return the minimum number of elements to remove so that the remaining array
is a mountain array.

Constraints:
  - 3 <= nums.length <= 1000
  - 1 <= nums[i] <= 10^9
  - A valid mountain array can always be formed from the input.

Example:
  Input: nums = [2,1,1,5,6,2,3,1]
  Output: 3
  (Remove indices to leave [1,5,6,2,1], a valid mountain; 8 - kept 5 = 3 removals.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every subset of elements to keep, check whether the kept sequence forms a
strict mountain, and minimize removals. There are 2^n subsets, which is hopeless even at n=1000.
A slightly better naive version fixes each possible peak index and brute-forces the best strictly
increasing run to its left and strictly decreasing run to its right by checking all subsequences,
still exponential per peak.

--- OPTIMAL (how I'd explain it in an interview) ---
We want to KEEP the longest valid mountain subsequence, then removals = n - (that length).
Compute lis[i] = length of the longest strictly increasing subsequence ending at i (left side) and
lds[i] = length of the longest strictly decreasing subsequence starting at i (right side), each via
standard O(n^2) LIS DP (or O(n log n)). Index i can be a peak only if both lis[i] > 1 and lds[i] > 1
(non-empty slopes on both sides). The best mountain length with peak i is lis[i] + lds[i] - 1
(peak counted once). Answer = n - max over valid peaks.
*/

class MinimumNumberOfRemovalsToMakeMountainArray {
    public int minimumMountainRemovals(int[] nums) {
        int n = nums.length;
        int[] lis = new int[n]; // longest strictly increasing subsequence ENDING at i
        int[] lds = new int[n]; // longest strictly decreasing subsequence STARTING at i

        for (int i = 0; i < n; i++) {
            lis[i] = 1;
            for (int j = 0; j < i; j++)
                if (nums[j] < nums[i]) lis[i] = Math.max(lis[i], lis[j] + 1);
        }
        for (int i = n - 1; i >= 0; i--) {
            lds[i] = 1;
            for (int j = n - 1; j > i; j--)
                if (nums[j] < nums[i]) lds[i] = Math.max(lds[i], lds[j] + 1);
        }

        int bestKeep = 0;
        for (int i = 0; i < n; i++) {
            // A valid peak needs at least one element strictly smaller on EACH side.
            if (lis[i] > 1 && lds[i] > 1)
                bestKeep = Math.max(bestKeep, lis[i] + lds[i] - 1); // -1: peak counted twice
        }
        return n - bestKeep; // remove everything not part of the best mountain
    }

    public static void main(String[] args) {
        MinimumNumberOfRemovalsToMakeMountainArray s =
                new MinimumNumberOfRemovalsToMakeMountainArray();
        System.out.println(s.minimumMountainRemovals(new int[]{1,3,1}));               // 0
        System.out.println(s.minimumMountainRemovals(new int[]{2,1,1,5,6,2,3,1}));     // 3
    }
}

/* COMPLEXITY: Time O(n^2) (n<=1000 so fine; O(n log n) possible). Space O(n).
   TIPS/GOTCHAS: The peak MUST have a strict ascent AND strict descent - enforce lis[i]>1 && lds[i]>1,
   otherwise a pure increasing/decreasing run wrongly counts as a mountain. Subtract 1 to avoid
   double-counting the peak. */
