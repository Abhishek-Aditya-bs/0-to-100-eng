/*
Problem 06: Minimum Increment to Make Array Unique  [Greedy | Medium]
LeetCode: 945 - https://leetcode.com/problems/minimum-increment-to-make-array-unique/

--- PROBLEM STATEMENT ---
You are given an integer array nums. In one move you may increment any element by 1. Return
the minimum number of moves to make every value in nums UNIQUE.
Constraints: 1 <= nums.length <= 10^5, 0 <= nums[i] <= 10^5.
Example:
  Input:  nums = [3,2,1,2,1,7]
  Output: 6   (one optimal result is [3,4,1,2,5,7], total +6)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan for any duplicate value; when found, increment one copy by 1 and re-check,
looping until all values are distinct. Detecting duplicates with a set each round plus the
many single increments leads to roughly O(n * maxValue) work in the worst case (e.g. all
elements equal), which is far too slow. Space is O(n) for the seen-set.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the array first. Then scan left to right keeping `need`, the smallest value the current
element is allowed to take. If nums[i] >= need it is already fine; set need = nums[i] + 1.
Otherwise we must raise it up to `need`, costing (need - nums[i]) increments, then advance
need. Sorting makes the greedy choice optimal because the cheapest legal placement is always
the next free slot just above the previous element. This is O(n log n) for the sort plus an
O(n) pass; use long for the accumulator to avoid overflow.
*/

import java.util.Arrays;

class MinimumIncrementToMakeArrayUnique {

    public int minIncrementForUnique(int[] nums) {
        Arrays.sort(nums);              // process values in nondecreasing order
        long moves = 0;
        int need = 0;                   // smallest value the current element may occupy
        for (int v : nums) {
            if (v < need) {
                moves += need - v;      // bump v up to the next free slot
                need++;                 // that slot is now taken
            } else {
                need = v + 1;           // v is fine; next free slot is v+1
            }
        }
        return (int) moves;             // result fits in int per constraints
    }

    public static void main(String[] args) {
        MinimumIncrementToMakeArrayUnique sol = new MinimumIncrementToMakeArrayUnique();
        System.out.println(sol.minIncrementForUnique(new int[]{3, 2, 1, 2, 1, 7})); // 6
        System.out.println(sol.minIncrementForUnique(new int[]{1, 1, 1}));          // 3
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(1) extra (in-place sort).
   TIPS/GOTCHAS: After sorting, force each element to at least prev+1. Use a long accumulator
   while summing even though the final answer fits in int. */
