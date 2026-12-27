/*
Problem 01: Concatenation of Array  [Arrays & Hashing | Easy]
LeetCode: 1929 - https://leetcode.com/problems/concatenation-of-array/

--- PROBLEM STATEMENT ---
Given an integer array nums of length n, create an array ans of length 2n where
ans[i] == nums[i] and ans[i + n] == nums[i] for 0 <= i < n. In other words, ans
is the concatenation of two copies of nums. Return the array ans.

Constraints:
  - n == nums.length
  - 1 <= n <= 1000
  - 1 <= nums[i] <= 1000

Example:
  Input:  nums = [1, 2, 1]
  Output: [1, 2, 1, 1, 2, 1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The most literal idea is to create the answer array of size 2n, then loop over the
original array twice writing each element into the next free slot, or even just build
a list, add all of nums, then add all of nums again, and convert back to an array.
That already meets the requirement, so there is not much of a "wasteful" brute force
here. Time is O(n) and space is O(n) for the output, which is unavoidable.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the second half is an exact copy of the first half, so we can
fill both halves in a single pass: for index i in nums, write nums[i] at position i
and at position i + n simultaneously. This avoids a second loop and keeps the logic
crisp. Time is O(n) and space is O(n) for the required output array (O(1) extra).
*/

import java.util.Arrays;

class ConcatenationOfArray {

    public int[] getConcatenation(int[] nums) {
        int n = nums.length;            // length of the original array
        int[] ans = new int[2 * n];     // result must hold two copies, so size 2n
        for (int i = 0; i < n; i++) {   // single pass over the original array
            ans[i] = nums[i];           // place element in the first half
            ans[i + n] = nums[i];       // mirror the same element into the second half
        }
        return ans;                     // ans is now nums concatenated with itself
    }

    public static void main(String[] args) {
        ConcatenationOfArray sol = new ConcatenationOfArray();
        System.out.println(Arrays.toString(sol.getConcatenation(new int[]{1, 2, 1}))); // [1, 2, 1, 1, 2, 1]
        System.out.println(Arrays.toString(sol.getConcatenation(new int[]{1, 3, 2, 1}))); // [1, 3, 2, 1, 1, 3, 2, 1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for output.  TIPS/GOTCHAS: Fill both halves in one loop using i and i+n; the extra space beyond the required output is O(1). */
