/*
Problem 03: Split Array Largest Sum  [Binary Search | Hard]
LeetCode: 410 - https://leetcode.com/problems/split-array-largest-sum/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, split nums into k non-empty CONTIGUOUS
subarrays so that the LARGEST sum among the k subarrays is minimized. Return that minimized
largest sum.
Constraints:
  1 <= nums.length <= 1000
  0 <= nums[i] <= 10^6
  1 <= k <= min(50, nums.length)
Example:
  Input: nums = [7,2,5,10,8], k = 2
  Output: 18
  Explanation: best split is [7,2,5] and [10,8] -> sums 14 and 18 -> largest = 18.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is DP: dp[i][j] = the minimized largest sum when splitting the first i
elements into j parts, transitioning by choosing where the last part begins. With prefix
sums the transition is O(n) per state and there are O(n*k) states, giving O(n^2 * k) time
and O(n*k) space. That works for the given bounds but is heavier and less elegant than the
binary-search-on-answer approach.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on the answer = the largest allowed subarray sum, call it cap. The feasibility
check is greedy: sweep through nums adding to the current part, and start a new part whenever
adding the next element would exceed cap; count how many parts that needs. If the count is
<= k, cap is feasible. Feasibility is monotonic in cap, so I search cap in [max(nums),
sum(nums)]: the lower bound because no single element can be split, the upper because one
part can hold everything. Keep the smallest feasible cap. Each check is O(n) => O(n log(sum)).
*/

class SplitArrayLargestSum {

    // Greedy: minimum number of contiguous parts needed so no part's sum exceeds cap.
    private static int partsNeeded(int[] nums, int cap) {
        int parts = 1;          // we always have at least one part
        long current = 0;       // running sum of the current part
        for (int v : nums) {
            if (current + v > cap) { // adding v would overflow this part
                parts++;             // close current part, open a new one
                current = v;         // v begins the new part
            } else {
                current += v;        // keep v in the current part
            }
        }
        return parts;
    }

    public static int splitArray(int[] nums, int k) {
        long lo = 0, hi = 0;
        for (int v : nums) {
            lo = Math.max(lo, v); // cap can't be below the biggest single element
            hi += v;              // cap never needs to exceed the total sum
        }
        // Binary search for the smallest cap that can be covered with <= k parts.
        while (lo < hi) {
            long mid = lo + (hi - lo) / 2;
            if (partsNeeded(nums, (int) mid) <= k) {
                hi = mid;         // feasible: try to shrink the cap
            } else {
                lo = mid + 1;     // too small: need a larger cap
            }
        }
        return (int) lo;          // lo == hi == minimized largest sum
    }

    public static void main(String[] args) {
        System.out.println(splitArray(new int[]{7,2,5,10,8}, 2)); // 18
        System.out.println(splitArray(new int[]{1,2,3,4,5}, 2));  // 9
        System.out.println(splitArray(new int[]{1,4,4}, 3));      // 4
    }
}

/* COMPLEXITY: Time O(n * log(sum - max)), Space O(1).
TIPS/GOTCHAS: lo = max(nums) (a single element is indivisible), hi = sum(nums).
"Minimize the maximum" => binary search the answer; on feasible move hi down. */
