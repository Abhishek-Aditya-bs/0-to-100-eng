/*
Problem 01: Sum of All Subsets XOR Total  [Backtracking | Easy]
LeetCode: 1863 - https://leetcode.com/problems/sum-of-all-subset-xor-totals/

--- PROBLEM STATEMENT ---
The XOR total of an array is the bitwise XOR of all its elements, or 0 if the
array is empty. Given an array nums, return the sum of all XOR totals for every
subset of nums. Subsets with the same elements (by value) are counted multiple
times since they correspond to distinct index-selections.
Constraints: 1 <= nums.length <= 12, 1 <= nums[i] <= 20.

Worked example:
  Input:  nums = [1, 3]
  Output: 6
  The 4 subsets: [] -> 0, [1] -> 1, [3] -> 3, [1,3] -> 1^3 = 2.  Sum = 0+1+3+2 = 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There are 2^n subsets. I'd enumerate every subset, either by iterating a bitmask
from 0 to 2^n - 1 or by recursive backtracking that, at each index, branches into
"include this element" and "exclude this element". For each completed subset I XOR
its chosen elements and add that running XOR into a global total. This is the
backtracking pattern: build subsets along a decision tree and accumulate at the
leaves. Time is O(n * 2^n) (computing each subset's XOR), space O(n) for recursion.

--- OPTIMAL (how I'd explain it in an interview) ---
There is a slick O(n) closed form. Look at any single bit position: if at least one
number in nums has that bit set, then exactly half of the 2^n subsets produce a 1
at that bit in their XOR (the other half cancel it out). So each set bit, across
all numbers OR'd together, contributes (bitValue * 2^(n-1)) to the total. Hence the
answer is simply (OR of all elements) << (n - 1). The backtracking version is what
the interviewer usually wants here, so I show both and explain the bit trick.

I implement the backtracking (DFS include/exclude) as the primary solution and
also include the O(n) bit-trick as a sanity check.
*/

class SumOfAllSubsetsXORTotal {

    // ---- Primary: backtracking (include / exclude each element) ----
    public int subsetXORSum(int[] nums) {
        return dfs(nums, 0, 0); // start at index 0 with running XOR = 0
    }

    private int dfs(int[] nums, int idx, int currentXor) {
        // Base case: processed all elements; this leaf's XOR is one subset's total.
        if (idx == nums.length) {
            return currentXor;
        }
        // Branch 1: include nums[idx] -> XOR it into the running value.
        int include = dfs(nums, idx + 1, currentXor ^ nums[idx]);
        // Branch 2: exclude nums[idx] -> running value unchanged.
        int exclude = dfs(nums, idx + 1, currentXor);
        // Sum the totals coming from both halves of the decision tree.
        return include + exclude;
    }

    // ---- Optimal O(n) bit trick: (OR of all elements) << (n - 1) ----
    public int subsetXORSumFast(int[] nums) {
        int orAll = 0;
        for (int x : nums) orAll |= x;        // bit set if ANY element has it
        return orAll << (nums.length - 1);    // each such bit appears in half the subsets
    }

    public static void main(String[] args) {
        SumOfAllSubsetsXORTotal sol = new SumOfAllSubsetsXORTotal();

        int[] a = {1, 3};
        System.out.println("nums=[1,3] -> " + sol.subsetXORSum(a)
                + " (fast=" + sol.subsetXORSumFast(a) + "), expected 6");

        int[] b = {5, 1, 6};
        System.out.println("nums=[5,1,6] -> " + sol.subsetXORSum(b)
                + " (fast=" + sol.subsetXORSumFast(b) + "), expected 28");
    }
}

/* COMPLEXITY: Backtracking Time O(2^n), Space O(n) recursion stack. Bit trick Time/Space O(n)/O(1).
   TIPS/GOTCHAS: Empty subset contributes 0 (handled naturally). The bit trick works because every set
   bit across all numbers appears in exactly half (2^(n-1)) of the subsets' XOR totals. */
