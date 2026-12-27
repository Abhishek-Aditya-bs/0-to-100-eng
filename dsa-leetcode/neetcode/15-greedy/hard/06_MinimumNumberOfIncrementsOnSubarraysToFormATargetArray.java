/*
Problem 06: Minimum Number of Increments on Subarrays to Form a Target Array  [Greedy | Hard]
LeetCode: 1526 - https://leetcode.com/problems/minimum-number-of-increments-on-subarrays-to-form-a-target-array/

--- PROBLEM STATEMENT ---
You are given an integer array target. You start with an array initial of the
same length filled entirely with 0s. In one operation you choose any contiguous
subarray of initial and increment EACH of its elements by 1. Return the MINIMUM
number of operations needed to turn initial into target.

Constraints: 1 <= target.length <= 10^5 ; 1 <= target[i] <= 10^5.

Example:
  Input:  target = [1,2,3,2,1]
  Output: 3
  [0..] +1 over whole array -> [1,1,1,1,1]; +1 over indices 1..3 -> [1,2,2,2,1];
  +1 over index 2 -> [1,2,3,2,1]. Total 3 operations.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate: repeatedly find the longest contiguous run of positions still needing
increment, add 1 across it, and count one operation, until every position
reaches its target. Each operation lowers the remaining "height" somewhere, and
the number of operations equals roughly the total amount of work divided by run
lengths. Naive simulation can be O(n * max(target)) which blows up when values
reach 10^5. We need a closed-form count instead.

--- OPTIMAL (how I'd explain it in an interview) ---
Think of the target as a "skyline" of bars. Each operation raises a contiguous
band by 1. Scan left to right comparing each bar to the previous one. The first
bar needs target[0] operations to build from 0. For every later bar, if it is
TALLER than the previous bar (target[i] > target[i-1]), those extra
target[i]-target[i-1] layers must be started fresh here (they cannot be extended
from the shorter left neighbor); if it is shorter or equal, the needed layers are
already covered by operations flowing in from the left. So the answer is
target[0] + sum over i of max(0, target[i] - target[i-1]). Single O(n) pass.
*/

class MinimumNumberOfIncrementsOnSubarraysToFormATargetArray {
    public int minNumberOperations(int[] target) {
        // First bar must be raised from 0 to target[0].
        long ops = target[0];
        // Each later bar only needs new operations for the height it exceeds its
        // left neighbor by; downhill steps are free (covered from the left).
        for (int i = 1; i < target.length; i++) {
            if (target[i] > target[i - 1]) {
                ops += target[i] - target[i - 1];
            }
        }
        return (int) ops;
    }

    public static void main(String[] args) {
        MinimumNumberOfIncrementsOnSubarraysToFormATargetArray s =
                new MinimumNumberOfIncrementsOnSubarraysToFormATargetArray();
        System.out.println(s.minNumberOperations(new int[]{1, 2, 3, 2, 1})); // 3
        System.out.println(s.minNumberOperations(new int[]{3, 1, 1, 2}));    // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Only "uphill" differences cost new operations; downhill/flat
   steps reuse operations from the left. Sum equals total rising height. */
