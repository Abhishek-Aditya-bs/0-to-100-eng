/*
Problem 09: Remove Duplicates From Sorted Array  [Two Pointers | Easy]
LeetCode: 26 - https://leetcode.com/problems/remove-duplicates-from-sorted-array/

--- PROBLEM STATEMENT ---
Given an integer array nums sorted in non-decreasing order, remove the duplicates in-place
such that each unique element appears only once. The relative order of the elements should
be kept the same. Return k, the number of unique elements; the first k slots of nums must
hold those unique elements (the rest may be anything).

Constraints:
  - 1 <= nums.length <= 3 * 10^4
  - -100 <= nums[i] <= 100
  - nums is sorted in non-decreasing order.

Example:
  Input:  nums = [0,0,1,1,1,2,2,3,3,4]
  Output: 5, nums = [0,1,2,3,4,_,_,_,_,_]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach inserts every element into a LinkedHashSet to dedupe while preserving
order, then writes the set's contents back to the front of nums. That is O(n) time but
O(n) extra space for the set, and it ignores the fact that the array is already sorted so
duplicates are guaranteed to be adjacent.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the array is sorted, duplicates are adjacent. Keep a slow pointer marking the last
unique element written. Scan with a fast pointer; whenever nums[fast] differs from
nums[slow], it is a new unique value, so advance slow and copy it there. Return slow + 1 as
the count. This is a single in-place pass with O(1) extra space.
*/

import java.util.Arrays;

class RemoveDuplicatesFromSortedArray {

    public int removeDuplicates(int[] nums) {
        if (nums.length == 0) return 0;
        int slow = 0; // index of the last written unique element
        for (int fast = 1; fast < nums.length; fast++) {
            if (nums[fast] != nums[slow]) { // found a new distinct value
                slow++;
                nums[slow] = nums[fast];    // write it just after the last unique
            }
        }
        return slow + 1; // count of unique elements
    }

    public static void main(String[] args) {
        RemoveDuplicatesFromSortedArray sol = new RemoveDuplicatesFromSortedArray();

        int[] a = {0, 0, 1, 1, 1, 2, 2, 3, 3, 4};
        int k = sol.removeDuplicates(a);
        System.out.println(k + " " + Arrays.toString(Arrays.copyOf(a, k))); // 5 [0, 1, 2, 3, 4]

        int[] b = {1, 1, 2};
        int k2 = sol.removeDuplicates(b);
        System.out.println(k2 + " " + Arrays.toString(Arrays.copyOf(b, k2))); // 2 [1, 2]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Sorted input means duplicates are adjacent; return count = slow + 1, and elements beyond k don't matter. */
