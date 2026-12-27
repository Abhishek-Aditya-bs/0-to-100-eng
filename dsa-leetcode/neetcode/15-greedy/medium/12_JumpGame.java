/*
Problem 12: Jump Game  [Greedy | Medium]
LeetCode: 55 - https://leetcode.com/problems/jump-game/

--- PROBLEM STATEMENT ---
You are given an integer array nums. You are initially positioned at the array's first index, and
each element nums[i] represents the maximum jump length from that position. Return true if you can
reach the last index, or false otherwise.
Constraints: 1 <= nums.length <= 10^4, 0 <= nums[i] <= 10^5.
Example: Input nums = [2,3,1,1,4]  Output: true  (jump 1 step from index 0 to 1, then 3 steps to the end).
Counterexample: nums = [3,2,1,0,4] -> false (you always land on index 3 which has value 0, a dead end).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat it as a reachability search / recursion: from each index try every jump length 1..nums[i] and
recurse to see if any leads to the last index, memoizing visited indices to avoid recomputation.
Pure recursion without memo is exponential O(2^n); with memoization it becomes O(n^2) time and O(n)
space because from each of n positions we may branch over up to n jump targets.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy single pass tracking the farthest index reachable so far. Walk left to right; at each index i,
first check that i is still within `reach` (if i > reach we got stuck and return false). Then extend
reach = max(reach, i + nums[i]). If reach ever covers the last index we can return true. We never need
to enumerate individual jumps because reaching index i implies every index <= reach is reachable.
Time O(n), space O(1).
*/

class JumpGame {
    public boolean canJump(int[] nums) {
        int reach = 0;                       // farthest index reachable so far
        for (int i = 0; i < nums.length; i++) {
            if (i > reach) return false;     // current index is beyond anything we can reach -> stuck
            reach = Math.max(reach, i + nums[i]); // extend the frontier from here
            if (reach >= nums.length - 1) return true; // can already cover the last index
        }
        return true;                         // loop completed: last index is reachable
    }

    public static void main(String[] args) {
        JumpGame s = new JumpGame();
        System.out.println(s.canJump(new int[]{2, 3, 1, 1, 4})); // true
        System.out.println(s.canJump(new int[]{3, 2, 1, 0, 4})); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: A single-element array is already at the goal -> true. Watch the early-exit: i > reach means a 0 trapped us. */
