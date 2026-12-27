/*
Problem 22: The Number of Beautiful Subsets  [Backtracking | Medium]
LeetCode: 2597 - https://leetcode.com/problems/the-number-of-beautiful-subsets/

--- PROBLEM STATEMENT ---
You are given an array nums of positive integers and a positive integer k. A
subset of nums is "beautiful" if it does NOT contain two integers whose absolute
difference equals k. Return the number of non-empty beautiful subsets of nums.

A subset is formed by deleting some (possibly none) elements; two subsets are
different if the chosen indices differ.

Constraints:
  - 1 <= nums.length <= 18
  - 1 <= nums[i], k <= 1000

Example:
  Input:  nums = [2,4,6], k = 2
  Output: 4
  Explanation: Beautiful subsets: [2], [4], [6], [2,6]. ([2,4],[4,6],[2,4,6]
               contain a pair differing by 2.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all 2^n subsets. For each non-empty subset, check every pair to see if
any two elements differ by exactly k; if none do, count it. Checking pairs is
O(n^2) per subset, giving O(2^n * n^2). With n up to 18 that's ~270M pair checks
worst case — borderline but wasteful, and it does no pruning of clearly-invalid
branches early.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtracking with a running frequency map. At each index decide include or skip
the element. We may include nums[i] only if neither nums[i]-k nor nums[i]+k is
currently in our chosen set (tracked by a count map). When we include, increment
its count; on backtrack, decrement. Every time we have at least one element
chosen we count a valid beautiful subset (we count at the leaf by tracking size,
or simply add 1 for each complete include/skip path that is non-empty). This
prunes invalid branches the moment a conflicting pair would form. Complexity is
O(2^n) in the worst case but with heavy pruning in practice.
*/

import java.util.HashMap;
import java.util.Map;

class TheNumberOfBeautifulSubsets {

    private int count = 0;

    public int beautifulSubsets(int[] nums, int k) {
        // freq tracks how many times each value is currently in our subset.
        Map<Integer, Integer> freq = new HashMap<>();
        backtrack(nums, k, 0, freq, 0);
        return count;
    }

    // chosen = number of elements currently selected (to skip counting the empty set).
    private void backtrack(int[] nums, int k, int idx, Map<Integer, Integer> freq, int chosen) {
        if (idx == nums.length) {
            // Count this subset if it is non-empty.
            if (chosen > 0) count++;
            return;
        }

        // Branch 1: skip nums[idx].
        backtrack(nums, k, idx + 1, freq, chosen);

        // Branch 2: include nums[idx] only if it forms no pair differing by k.
        int v = nums[idx];
        boolean conflict = freq.getOrDefault(v - k, 0) > 0 || freq.getOrDefault(v + k, 0) > 0;
        if (!conflict) {
            freq.merge(v, 1, Integer::sum);       // mark v as used
            backtrack(nums, k, idx + 1, freq, chosen + 1);
            freq.merge(v, -1, Integer::sum);      // undo for backtracking
        }
    }

    public static void main(String[] args) {
        TheNumberOfBeautifulSubsets sol = new TheNumberOfBeautifulSubsets();
        System.out.println(sol.beautifulSubsets(new int[]{2, 4, 6}, 2)); // 4
        System.out.println(sol.beautifulSubsets(new int[]{1}, 1));       // 1
    }
}

/* COMPLEXITY: Time O(2^n) worst case (pruned in practice), Space O(n) for the
   frequency map + recursion stack.
   TIPS/GOTCHAS: Use a COUNT map (not a set) because the same value can appear
   multiple times; decrementing on backtrack matters. Exclude the empty subset. */
