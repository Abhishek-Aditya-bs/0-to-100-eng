/*
Problem 03: Remove Duplicates From Sorted Array II  [Two Pointers | Medium]
LeetCode: 80 - https://leetcode.com/problems/remove-duplicates-from-sorted-array-ii/

--- PROBLEM STATEMENT ---
Given a sorted (non-decreasing) integer array nums, remove duplicates IN PLACE so
that each unique element appears AT MOST TWICE. The relative order must be kept.
Return k, the number of kept elements; the first k slots of nums must hold the
result. Use O(1) extra memory.

Constraints:
  1 <= nums.length <= 3 * 10^4
  -10^4 <= nums[i] <= 10^4
  nums is sorted in non-decreasing order

Example:
  Input:  nums = [1,1,1,2,2,3]
  Output: 5, nums first 5 = [1,1,2,2,3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach counts occurrences using a HashMap (or a frequency pass) and rebuilds
the array keeping at most two of each value into a new list, then copies back. That is
O(n) time but O(n) extra space and ignores the fact the array is already sorted. It
also does redundant counting work the sorted structure makes unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the array is sorted, duplicates are adjacent. Use a slow write pointer k and
a fast read pointer scanning every element. We keep an element if k < 2 (the first two
positions always qualify) OR the candidate differs from the element two slots back,
nums[k-2]. That single comparison enforces the "at most twice" rule generically. One
pass, O(1) extra space.
*/

import java.util.Arrays;

class RemoveDuplicatesFromSortedArrayII {

    public int removeDuplicates(int[] nums) {
        int k = 0; // write index = count of kept elements so far
        for (int n : nums) {
            // keep n if we have fewer than 2 kept, or it differs from the one 2 back
            if (k < 2 || n != nums[k - 2]) {
                nums[k++] = n;
            }
        }
        return k;
    }

    public static void main(String[] args) {
        RemoveDuplicatesFromSortedArrayII sol = new RemoveDuplicatesFromSortedArrayII();
        int[] a = {1, 1, 1, 2, 2, 3};
        int k = sol.removeDuplicates(a);
        System.out.println(k + " -> " + Arrays.toString(Arrays.copyOf(a, k))); // 5 -> [1, 1, 2, 2, 3]

        int[] b = {0, 0, 1, 1, 1, 1, 2, 3, 3};
        int k2 = sol.removeDuplicates(b);
        System.out.println(k2 + " -> " + Arrays.toString(Arrays.copyOf(b, k2))); // 7 -> [0, 0, 1, 1, 2, 3, 3]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Compare against nums[k-2] (not the raw read pointer) since the kept
   prefix is what defines validity. Generalizes to "at most m" by checking nums[k-m]. */
