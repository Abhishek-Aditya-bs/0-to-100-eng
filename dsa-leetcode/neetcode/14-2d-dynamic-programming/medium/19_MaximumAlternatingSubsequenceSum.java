/*
Problem 19: Maximum Alternating Subsequence Sum  [2-D Dynamic Programming | Medium]
LeetCode: 1911 - https://leetcode.com/problems/maximum-alternating-subsequence-sum/

--- PROBLEM STATEMENT ---
The alternating sum of a 0-indexed array is the sum of elements at even indices minus the sum of
elements at odd indices (e.g. alt sum of [4,2,5,3] = (4+5) - (2+3) = 4). Given an array nums, return
the maximum alternating sum of any subsequence of nums (the subsequence is reindexed from 0 before
computing the alternating sum).
Constraints: 1 <= nums.length <= 10^5; 1 <= nums[i] <= 10^5.
Example: nums = [4,2,5,3] -> Output: 7 (choose [4,2,5]: (4+5) - 2 = 7).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subsequence, reindex it, compute its alternating sum, and keep the maximum. There are
2^n subsequences, so this is O(2^n * n) time — completely infeasible for n up to 10^5. It does confirm
the goal: greedily we want to add big values at even positions and subtract small ones at odd positions.

--- OPTIMAL (how I'd explain it in an interview) ---
At each element we are in one of two DP states based on the parity of the NEXT slot to fill: "even"
means the best alternating sum of a subsequence whose last taken element sat at an even index (so it
ends positive), and "odd" means it ends with a negative contribution. The two states form the 2-D DP.
Transition for value a: newEven = max(even, odd + a) — append a as a positive term; newOdd = max(odd,
even - a) — append a as a negative term. Initialize even = 0, odd = 0. Answer is even at the end. O(n).
*/

class MaximumAlternatingSubsequenceSum {
    public long maxAlternatingSum(int[] nums) {
        // even = best alt-sum of a subsequence ending on a '+' (even index) slot
        // odd  = best alt-sum of a subsequence ending on a '-' (odd index) slot
        long even = 0, odd = 0;
        for (int a : nums) {
            // Either keep prior best, or extend the odd-ending subsequence by adding a (now even)
            long newEven = Math.max(even, odd + a);
            // Either keep prior best, or extend the even-ending subsequence by subtracting a (now odd)
            long newOdd = Math.max(odd, even - a);
            even = newEven;
            odd = newOdd;
        }
        return even; // a maximal subsequence always ends on a positive (even) term
    }

    public static void main(String[] args) {
        MaximumAlternatingSubsequenceSum sol = new MaximumAlternatingSubsequenceSum();
        System.out.println(sol.maxAlternatingSum(new int[]{4, 2, 5, 3}));       // 7
        System.out.println(sol.maxAlternatingSum(new int[]{5, 6, 7, 8}));       // 8
        System.out.println(sol.maxAlternatingSum(new int[]{6, 2, 1, 2, 4, 5})); // 10
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (rolling 2-state DP).
   TIPS/GOTCHAS: Use long — sums can exceed int (up to ~10^5 * 10^5). Compute newEven/newOdd from the OLD values before assigning. The answer is always the 'even' state since a trailing negative never helps. */
