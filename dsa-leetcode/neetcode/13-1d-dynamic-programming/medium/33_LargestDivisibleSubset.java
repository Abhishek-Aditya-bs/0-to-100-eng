/*
Problem 33: Largest Divisible Subset  [1-D Dynamic Programming | Medium]
LeetCode: 368 - https://leetcode.com/problems/largest-divisible-subset/

--- PROBLEM STATEMENT ---
Given a set of DISTINCT positive integers nums, return the largest subset answer
such that every pair (answer[i], answer[j]) of elements satisfies:
answer[i] % answer[j] == 0  OR  answer[j] % answer[i] == 0.
If there are multiple valid largest subsets, return any of them.
Constraints: 1 <= nums.length <= 1000, 1 <= nums[i] <= 2e9, all distinct.

Worked example:
  Input:  nums = [1,2,4,8]
  Output: [1,2,4,8]   (each divides the next; also [1,2,4] etc. would be valid
                       if it were the largest)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subset (2^n of them) and, for each, verify that every pair is
mutually divisible, keeping the largest valid one. Checking a subset is O(size^2)
or O(size) if sorted, so overall it's exponential O(2^n * n) - fine for tiny
inputs but impossible at n=1000.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: if I sort nums ascending, then for a divisible chain I only need to
check divisibility against the LARGEST element so far - in a sorted divisible set,
the biggest is divisible by all smaller ones transitively. So this reduces to a
"longest divisible chain", a Longest-Increasing-Subsequence style DP:
dp[i] = length of the best divisible subset ENDING at nums[i]. For each i, scan all
j < i; if nums[i] % nums[j] == 0 and dp[j]+1 > dp[i], extend it and record prev[i]=j
to reconstruct the chain. Finally backtrack from the index with the max dp. That is
O(n^2) time, O(n) space.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class LargestDivisibleSubset {

    public List<Integer> largestDivisibleSubset(int[] nums) {
        int n = nums.length;
        List<Integer> result = new ArrayList<>();
        if (n == 0) return result;

        // Sorting lets us only check divisibility against smaller predecessors.
        Arrays.sort(nums);

        int[] dp = new int[n];     // dp[i] = size of best divisible subset ending at i
        int[] prev = new int[n];   // prev[i] = index of previous element in that subset
        Arrays.fill(dp, 1);
        Arrays.fill(prev, -1);

        int maxIdx = 0; // index where the overall longest chain ends

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < i; j++) {
                // nums[i] >= nums[j] (sorted), so only nums[i] % nums[j] matters.
                if (nums[i] % nums[j] == 0 && dp[j] + 1 > dp[i]) {
                    dp[i] = dp[j] + 1;
                    prev[i] = j;
                }
            }
            if (dp[i] > dp[maxIdx]) maxIdx = i;
        }

        // Reconstruct by walking the prev[] chain back from the best endpoint.
        for (int i = maxIdx; i >= 0; i = prev[i]) {
            result.add(nums[i]);
            if (prev[i] == -1) break;
        }
        // Chain was built largest-to-smallest; order doesn't matter for the answer.
        return result;
    }

    public static void main(String[] args) {
        LargestDivisibleSubset s = new LargestDivisibleSubset();
        System.out.println(s.largestDivisibleSubset(new int[]{1,2,3}));   // [2,1] or [3,1]
        System.out.println(s.largestDivisibleSubset(new int[]{1,2,4,8})); // [8,4,2,1]
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: MUST sort first so only one divisibility direction is needed.
   Keep a prev[] array for reconstruction; the returned subset can be in any order. */
