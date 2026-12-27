/*
Problem 51: Maximum Frequency After Subarray Operation  [Greedy | Medium]
LeetCode: 3434 - https://leetcode.com/problems/maximum-frequency-after-subarray-operation/

--- PROBLEM STATEMENT ---
You are given an integer array nums of length n and an integer k.
You may perform the following operation EXACTLY ONCE:
  1. Choose a subarray nums[i..j] (0 <= i <= j <= n-1).
  2. Choose any integer x and add x to every element in that subarray.
Return the maximum possible frequency of the value k in nums after the operation.

Constraints:
  1 <= n == nums.length <= 1e5
  1 <= nums[i] <= 50
  1 <= k <= 50

Example:
  Input:  nums = [1,2,3,4,5,6], k = 1
  Output: 2
  Explanation: Add x = -5 to nums[2..5] -> [1,2,-2,-1,0,1]. Value 1 now appears twice.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every subarray [i..j] and, for that subarray, the only useful x values are k - nums[t]
for some index t inside it (so that element becomes k). For each (subarray, x) pair, recount
the frequency of k over the whole array. There are O(n^2) subarrays, O(n) candidate x values
each, and O(n) to recount, giving roughly O(n^4) (or O(n^3) with care). Way too slow for
n = 1e5; it just confirms the structure of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Note nums[i] in [1,50], so there are only 50 possible "source" values. If I commit to making
all chosen occurrences of some value v become k, I must add x = k - v over a subarray. Within
that subarray, every element equal to v turns into k (a +1 gain), but every element already
equal to k turns into k + (k - v) != k, losing it (a -1). Elements that are neither don't
matter. So for a fixed v != k, score each element +1 if it equals v, -1 if it equals k, else 0,
and run Kadane's algorithm to find the max-sum subarray = best net gain. Answer = (original
count of k) + max over all v of max(0, bestGain). The max(0, ...) lets us skip the op (gain 0).

CODE:
*/

class MaximumFrequencyAfterSubarrayOperation {

    public int maxFrequency(int[] nums, int k) {
        // Count how many k's already exist (these are "free", kept if we leave them outside the op).
        int baseCount = 0;
        for (int v : nums) {
            if (v == k) baseCount++;
        }

        int bestGain = 0; // net improvement from the single operation; 0 means "don't operate".

        // Try every possible source value v (1..50) that we convert into k.
        for (int v = 1; v <= 50; v++) {
            if (v == k) continue; // converting k into k via x=0 yields no change.

            // Kadane over a virtual array: +1 where nums equals v (gained k),
            // -1 where nums equals k (lost an existing k inside the subarray), 0 otherwise.
            int cur = 0;     // best subarray sum ending here
            int localBest = 0;
            for (int x : nums) {
                int delta = (x == v) ? 1 : (x == k) ? -1 : 0;
                cur = Math.max(delta, cur + delta); // extend or restart
                localBest = Math.max(localBest, cur);
            }
            bestGain = Math.max(bestGain, localBest);
        }

        return baseCount + bestGain;
    }

    public static void main(String[] args) {
        MaximumFrequencyAfterSubarrayOperation sol = new MaximumFrequencyAfterSubarrayOperation();

        // Example 1: add -5 to nums[2..5] -> 1 appears twice.
        System.out.println(sol.maxFrequency(new int[]{1, 2, 3, 4, 5, 6}, 1)); // expected 2

        // Example 2: all distinct from k, best is to convert one run of a value.
        System.out.println(sol.maxFrequency(new int[]{10, 2, 3, 4, 5, 5, 4, 3, 2, 2}, 10)); // expected 4
    }
}

/* COMPLEXITY: Time O(50 * n), Space O(1).
   TIPS/GOTCHAS: Remember to subtract existing k's that fall inside the chosen subarray (the -1
   term) — forgetting this overcounts. Clamp the operation's gain at 0 since the op is optional. */
