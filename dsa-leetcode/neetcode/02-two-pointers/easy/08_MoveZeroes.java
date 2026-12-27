/*
Problem 08: Move Zeroes  [Two Pointers | Easy]
LeetCode: 283 - https://leetcode.com/problems/move-zeroes/

--- PROBLEM STATEMENT ---
Given an integer array nums, move all 0's to the end of it while maintaining the relative
order of the non-zero elements. You must do this in-place without making a copy of the array.

Constraints:
  - 1 <= nums.length <= 10^4
  - -2^31 <= nums[i] <= 2^31 - 1

Example:
  Input:  nums = [0,1,0,3,12]
  Output: [1,3,12,0,0]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach builds a new array, copies the non-zero elements in order, then fills the
remaining slots with zeros and copies back. That is O(n) time but O(n) extra space, which
violates the in-place requirement. Another naive idea repeatedly shifts elements on each
zero found, which can degrade to O(n^2).

--- OPTIMAL (how I'd explain it in an interview) ---
Use a slow pointer that marks the position where the next non-zero element should go. Scan
with a fast pointer; whenever it finds a non-zero value, swap it into the slow position and
advance slow. After the scan, all non-zero values are packed at the front in order and the
zeros have naturally bubbled to the back. Single pass, O(1) extra space.
*/

import java.util.Arrays;

class MoveZeroes {

    public void moveZeroes(int[] nums) {
        int slow = 0; // next index to place a non-zero element
        for (int fast = 0; fast < nums.length; fast++) {
            if (nums[fast] != 0) {
                // swap brings the non-zero forward and pushes a zero back
                int tmp = nums[slow];
                nums[slow] = nums[fast];
                nums[fast] = tmp;
                slow++;
            }
        }
    }

    public static void main(String[] args) {
        MoveZeroes sol = new MoveZeroes();

        int[] a = {0, 1, 0, 3, 12};
        sol.moveZeroes(a);
        System.out.println(Arrays.toString(a)); // [1, 3, 12, 0, 0]

        int[] b = {0};
        sol.moveZeroes(b);
        System.out.println(Arrays.toString(b)); // [0]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Swapping (not just copying) preserves relative order and keeps it in-place; slow only advances on non-zero. */
