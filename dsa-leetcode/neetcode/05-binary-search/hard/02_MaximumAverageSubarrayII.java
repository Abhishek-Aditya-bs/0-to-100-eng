/*
Problem 02: Maximum Average Subarray II  [Binary Search | Hard]
LeetCode: 644 - https://leetcode.com/problems/maximum-average-subarray-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array nums of n integers and an integer k, find a CONTIGUOUS subarray whose
length is >= k that has the maximum average value, and return that maximum average.
Answers within 1e-5 of the actual answer are accepted.
Constraints:
  1 <= k <= n <= 10^4
  -10^4 <= nums[i] <= 10^4
Example:
  Input: nums = [1,12,-5,-6,50,3], k = 4
  Output: 12.75000
  Explanation: the subarray [50,3] has length 2 (< k), but [12,-5,-6,50] (len 4) avg 12.75,
  and when length >= k the best average obtainable is 12.75 from [-6,50,3] is 15.66.. wait
  the accepted answer is 12.75000 for k=4 (subarray [12,-5,-6,50]).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates every subarray of length >= k using prefix sums, computes
each average in O(1), and tracks the maximum. There are O(n^2) such subarrays, so this is
O(n^2) time and O(n) space. For n = 10^4 that is ~10^8 operations which is borderline and
not the intended solution given the floating-point tolerance hint.

--- OPTIMAL (how I'd explain it in an interview) ---
The key trick: binary search on the answer average x. "Does some subarray of length >= k
have average >= x?" is equivalent to asking whether some subarray of length >= k has
sum of (nums[i] - x) >= 0. Subtract x from every element, then check via prefix sums:
maintain prefix[j] and the minimum prefix seen up to position j-k, so for each right end
we test prefix[j] - minPrefix >= 0. If yes, raise lo; else lower hi. Because averages are
real, I iterate until hi - lo < 1e-5. Each check is O(n), giving O(n log((max-min)/eps)).
*/

class MaximumAverageSubarrayII {

    // Is there a length->=k subarray with average >= x?
    // Equivalent: subarray of (nums[i]-x) with length >= k and sum >= 0.
    private static boolean feasible(int[] nums, int k, double x) {
        int n = nums.length;
        // prefix[i] = sum of (nums[0..i-1] - x)
        double prefixSum = 0;     // running prefix of transformed values up to index i
        double[] prefix = new double[n + 1];
        for (int i = 0; i < n; i++) {
            prefix[i + 1] = prefix[i] + (nums[i] - x);
        }
        double minPrefix = 0;     // minimum prefix among indices that keep length >= k
        for (int j = k; j <= n; j++) {
            // window ending at j must start at <= j-k, so prefix index j-k just became eligible
            minPrefix = Math.min(minPrefix, prefix[j - k]);
            if (prefix[j] - minPrefix >= 0) return true; // found subarray with avg >= x
        }
        return false;
    }

    public static double findMaxAverage(int[] nums, int k) {
        double lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int v : nums) {           // average must lie between min and max element
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        // Binary search on the real-valued answer until within tolerance.
        while (hi - lo > 1e-5) {
            double mid = lo + (hi - lo) / 2.0;
            if (feasible(nums, k, mid)) lo = mid; // mid achievable, try larger average
            else hi = mid;                        // not achievable, lower it
        }
        return lo;
    }

    public static void main(String[] args) {
        System.out.printf("%.5f%n", findMaxAverage(new int[]{1,12,-5,-6,50,3}, 4)); // 12.75000
        System.out.printf("%.5f%n", findMaxAverage(new int[]{5}, 1));               // 5.00000
    }
}

/* COMPLEXITY: Time O(n * log((max-min)/eps)), Space O(n) for prefix array.
TIPS/GOTCHAS: Real-valued binary search => loop on (hi-lo > eps), never on integer mid.
Transform nums[i]-x so "avg >= x" becomes "max subarray sum (len>=k) >= 0". */
