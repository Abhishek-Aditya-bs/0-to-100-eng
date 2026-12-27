/*
Problem 01: Minimum Operations to Make Binary Array Elements Equal to One I  [Greedy | Medium]
LeetCode: 3191 - https://leetcode.com/problems/minimum-operations-to-make-binary-array-elements-equal-to-one-i/

--- PROBLEM STATEMENT ---
You are given a binary array nums. In one operation you may choose any 3 CONSECUTIVE
elements and flip all of them (0->1, 1->0). Return the minimum number of operations to
make every element equal to 1, or -1 if it is impossible.
Constraints: 3 <= nums.length <= 10^5, nums[i] is 0 or 1.
Example:
  Input:  nums = [0,1,1,1,0,0]
  Output: 3
  (flip [0..2] -> [1,0,0,1,0,0]; flip [1..3] -> [1,1,1,0,0,0]; flip [3..5] -> all ones)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every subset / sequence of flip operations and check whether any
combination produces all ones, taking the minimum count. Even pruning to "each window of 3
is flipped 0 or 1 times" gives 2^(n-2) combinations, which is exponential. That is far too
slow for n up to 10^5. Time O(2^n), space O(n) for the recursion stack.

--- OPTIMAL (how I'd explain it in an interview) ---
Scan left to right. The leftmost 0 can ONLY be fixed by a window starting at that index
(any window starting earlier would have already passed it). So this is a greedy/forced
decision: whenever nums[i] == 0, we must flip the window [i, i+1, i+2], increment the
counter, and apply the flip to the next two elements. After processing index n-3, the last
two positions can no longer be the start of a window, so if either remains 0 it is
impossible -> return -1. This runs in a single O(n) pass.
*/

import java.util.Arrays;

class MinimumOperationsToMakeBinaryArrayElementsEqualToOneI {

    public int minOperations(int[] nums) {
        int n = nums.length;
        int ops = 0;
        // Only windows starting at i in [0, n-3] exist (need i, i+1, i+2).
        for (int i = 0; i + 2 < n; i++) {
            if (nums[i] == 0) {        // forced: must flip this window to fix nums[i]
                nums[i] ^= 1;          // flip the three consecutive elements
                nums[i + 1] ^= 1;
                nums[i + 2] ^= 1;
                ops++;
            }
        }
        // The last two elements can no longer be flipped; they must already be 1.
        if (nums[n - 1] == 0 || nums[n - 2] == 0) return -1;
        return ops;
    }

    public static void main(String[] args) {
        MinimumOperationsToMakeBinaryArrayElementsEqualToOneI sol = new MinimumOperationsToMakeBinaryArrayElementsEqualToOneI();
        System.out.println(sol.minOperations(new int[]{0, 1, 1, 1, 0, 0})); // 3
        System.out.println(sol.minOperations(new int[]{0, 1, 1, 1}));       // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (in-place flips).
   TIPS/GOTCHAS: The leftmost 0 forces a unique window start -> greedy is exact, no DP needed.
   Last two elements are unfixable; check them at the end for the -1 case. */
