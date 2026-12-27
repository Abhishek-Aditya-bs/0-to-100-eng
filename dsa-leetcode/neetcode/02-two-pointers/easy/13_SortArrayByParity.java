/*
Problem 13: Sort Array By Parity  [Two Pointers | Easy]
LeetCode: 905 - https://leetcode.com/problems/sort-array-by-parity/

--- PROBLEM STATEMENT ---
Given an integer array nums, move all the even integers at the beginning of the array
followed by all the odd integers. Return any array that satisfies this condition.

Constraints:
  1 <= nums.length <= 5000
  0 <= nums[i] <= 5000

Example:
  Input:  nums = [3,1,2,4]
  Output: [2,4,3,1]
  (Any arrangement with all evens before all odds is accepted, e.g. [4,2,3,1].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Allocate a new result array, do one pass copying every even number into it, then a
second pass copying every odd number after the evens. This is correct and easy to
reason about, runs in O(n) time, but uses O(n) extra space for the output buffer.
You could also stable-sort by the key (value % 2), which is O(n log n) and overkill
since order within a parity group doesn't matter.

--- OPTIMAL (how I'd explain it in an interview) ---
In-place partition with two pointers, like the Dutch-flag/quicksort partition idea.
Keep a left pointer scanning from the front and a right pointer from the back. When
left finds an odd value and right finds an even value, swap them; otherwise advance
whichever pointer is already correctly placed. When the pointers cross, all evens sit
before all odds. This is one pass, O(n) time and O(1) extra space, no allocation.
*/

import java.util.Arrays;

class SortArrayByParity {

    public int[] sortArrayByParity(int[] nums) {
        int left = 0, right = nums.length - 1;
        while (left < right) {
            if (nums[left] % 2 == 0) {
                left++; // even already on the left side -> keep it
            } else if (nums[right] % 2 == 1) {
                right--; // odd already on the right side -> keep it
            } else {
                // nums[left] is odd, nums[right] is even -> swap into correct sides
                int tmp = nums[left];
                nums[left] = nums[right];
                nums[right] = tmp;
                left++;
                right--;
            }
        }
        return nums;
    }

    public static void main(String[] args) {
        SortArrayByParity sol = new SortArrayByParity();
        System.out.println(Arrays.toString(sol.sortArrayByParity(new int[]{3, 1, 2, 4}))); // evens first, e.g. [4,2,3,1]
        System.out.println(Arrays.toString(sol.sortArrayByParity(new int[]{0}))); // [0]
    }
}

/* COMPLEXITY: Time O(n) single pass, Space O(1) in place. TIPS/GOTCHAS: Any valid
   partition is accepted (order within evens/odds is irrelevant); advance only the
   pointer that is already correctly placed and swap when both are misplaced. */
