/*
Problem 17: Arithmetic Slices II - Subsequence  [2-D Dynamic Programming | Hard]
LeetCode: 446 - https://leetcode.com/problems/arithmetic-slices-ii-subsequence/

--- PROBLEM STATEMENT ---
An arithmetic subsequence is a subsequence of at least 3 elements with a constant difference
between consecutive elements (e.g. [2,4,6,8] has difference 2). Given an integer array nums,
return the number of arithmetic subsequences. Subsequences chosen by different index sets are
counted separately even if values match. The answer fits in a 32-bit signed integer.

Constraints:
- 1 <= nums.length <= 1000
- -2^31 <= nums[i] <= 2^31 - 1

Example:
  Input: nums = [2,4,6,8,10]
  Output: 7
  ([2,4,6],[4,6,8],[6,8,10],[2,4,6,8],[4,6,8,10],[6,8,10],[2,4,6,8,10] etc. -> 7 total)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subsequence (2^n of them), check whether it has length >= 3 and a constant
common difference, and count it. That's exponential, O(2^n * n), and impossible for n up to
1000. Even restricting to triples and extending is awkward without sharing subproblem counts.

--- OPTIMAL (how I'd explain it in an interview) ---
For each index i and each common difference d, let dp[i] be a map from d to the number of
"weak" arithmetic subsequences (length >= 2) ending at i with difference d. For each j < i,
d = nums[i]-nums[j]; the count of weak sequences ending at j with diff d (call it cnt) can be
extended by nums[i]. Every such extension that had length >= 2 forms a valid (length >= 3)
sequence, so we add cnt to the answer, and we do dp[i][d] += cnt + 1 (the +1 is the new pair).
Use long differences to avoid overflow. Time O(n^2), space O(n^2) in maps.
*/

import java.util.HashMap;
import java.util.Map;

class ArithmeticSlicesII {
    public int numberOfArithmeticSlices(int[] nums) {
        int n = nums.length;
        int ans = 0;
        // dp[i] : map common-difference -> count of weak (len>=2) arithmetic subseqs ending at i
        Map<Long, Integer>[] dp = new HashMap[n];

        for (int i = 0; i < n; i++) {
            dp[i] = new HashMap<>();
            for (int j = 0; j < i; j++) {
                // use long to avoid 32-bit overflow on the difference
                long d = (long) nums[i] - nums[j];
                int cntAtJ = dp[j].getOrDefault(d, 0); // weak seqs ending at j with diff d
                // extending each of those by i creates a length>=3 (valid) subsequence
                ans += cntAtJ;
                // dp[i][d] gains: those extended seqs (cntAtJ) plus the new pair (j,i)
                dp[i].merge(d, cntAtJ + 1, Integer::sum);
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        ArithmeticSlicesII s = new ArithmeticSlicesII();
        System.out.println(s.numberOfArithmeticSlices(new int[]{2, 4, 6, 8, 10})); // 7
        System.out.println(s.numberOfArithmeticSlices(new int[]{7, 7, 7, 7, 7}));  // 16
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2) across the difference maps.
   TIPS/GOTCHAS: Count "weak" (len>=2) sequences so extension math is clean; only add to the
   answer when extending an existing weak seq (that guarantees len>=3). Use long for the diff. */
