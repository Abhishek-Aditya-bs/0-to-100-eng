/*
Problem 31: Maximum Length of Pair Chain  [Greedy | Medium]
LeetCode: 646 - https://leetcode.com/problems/maximum-length-of-pair-chain/

--- PROBLEM STATEMENT ---
You are given an array of n pairs pairs[i] = [left_i, right_i] where left_i < right_i.
A pair p2 = [c, d] can follow a pair p1 = [a, b] if and only if b < c. A chain of
pairs can be formed in this fashion. Return the length of the longest chain which can
be formed. You do not need to use up all the given intervals; you can select pairs in
any order.

Constraints:
- n == pairs.length, 1 <= n <= 1000
- -1000 <= left_i < right_i <= 1000

Example:
Input: pairs = [[1,2],[2,3],[3,4]]
Output: 2
Explanation: The longest chain is [1,2] -> [3,4]. ([2,3] cannot follow [1,2] since 2 is not < 2.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This looks like Longest Increasing Subsequence. Sort by the first element, then run a DP
where dp[i] is the longest chain ending at pair i, checking all earlier pairs j with
right_j < left_i. That is O(n^2) time and O(n) space. It works for n=1000 but is wasteful
because we don't actually need ordering by start; chains can be greedily extended.

--- OPTIMAL (how I'd explain it in an interview) ---
This is the classic "maximum non-overlapping intervals" / activity-selection greedy. Sort
pairs by their SECOND element (the end). Greedily pick a pair whenever its start is strictly
greater than the end of the last chosen pair; that frees up the most room for future pairs.
Sorting by the earliest finishing time guarantees the optimal count. This is O(n log n) time
and O(1) extra space.
*/

import java.util.Arrays;

class MaximumLengthOfPairChain {

    public int findLongestChain(int[][] pairs) {
        // Sort by the end value so we always extend with the earliest finisher.
        Arrays.sort(pairs, (a, b) -> Integer.compare(a[1], b[1]));

        int count = 0;
        int currentEnd = Integer.MIN_VALUE; // end of the last pair added to the chain

        for (int[] p : pairs) {
            // p[0] is start; only chain it if it starts strictly after currentEnd.
            if (p[0] > currentEnd) {
                count++;              // take this pair
                currentEnd = p[1];    // advance the chain's end
            }
        }
        return count;
    }

    public static void main(String[] args) {
        MaximumLengthOfPairChain sol = new MaximumLengthOfPairChain();
        System.out.println(sol.findLongestChain(new int[][]{{1, 2}, {2, 3}, {3, 4}})); // 2
        System.out.println(sol.findLongestChain(new int[][]{{1, 2}, {7, 8}, {4, 5}})); // 3
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(1) extra.
   TIPS/GOTCHAS: Sort by END (not start). Condition is strict (>) because b < c is required. */
