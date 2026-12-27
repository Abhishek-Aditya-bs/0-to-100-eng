/*
Problem 19: Sort an Array  [Arrays & Hashing | Medium]
LeetCode: 912 - https://leetcode.com/problems/sort-an-array/

--- PROBLEM STATEMENT ---
Given an array of integers nums, sort the array in ascending order and return it.
You must solve the problem WITHOUT using any built-in sort functions, in O(n log n) time
and with the smallest space complexity possible.

Constraints:
  1 <= nums.length <= 5 * 10^4
  -5 * 10^4 <= nums[i] <= 5 * 10^4

Example:
  Input:  nums = [5,2,3,1]
  Output: [1,2,3,5]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is an O(n^2) comparison sort such as selection or insertion sort: repeatedly find
the next smallest element and place it, or shift elements to insert each one into a growing sorted
prefix. Simple to write, but with n up to 5*10^4 the quadratic behavior is ~2.5 billion operations
worst case, too slow for the required O(n log n) bound.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a guaranteed O(n log n) divide-and-conquer sort. I'll implement merge sort: recursively split the
array into halves, sort each half, then merge the two sorted halves with a linear two-pointer merge.
This guarantees O(n log n) regardless of input (unlike naive quicksort, which can degrade to O(n^2) on
adversarial/duplicate-heavy inputs that LeetCode tests). The trade-off is O(n) auxiliary space for the
merge buffer. (Heap sort is an O(1)-space alternative.)
*/

import java.util.*;

class SortAnArray {

    int[] sortArray(int[] nums) {
        if (nums.length <= 1) return nums;
        int[] buffer = new int[nums.length];   // reusable scratch space for merges
        mergeSort(nums, 0, nums.length - 1, buffer);
        return nums;
    }

    // Sort nums[lo..hi] inclusive.
    private void mergeSort(int[] nums, int lo, int hi, int[] buf) {
        if (lo >= hi) return;                   // base case: single element
        int mid = lo + (hi - lo) / 2;           // midpoint (overflow-safe)
        mergeSort(nums, lo, mid, buf);          // sort left half
        mergeSort(nums, mid + 1, hi, buf);      // sort right half
        merge(nums, lo, mid, hi, buf);          // combine the two sorted halves
    }

    // Merge sorted nums[lo..mid] and nums[mid+1..hi].
    private void merge(int[] nums, int lo, int mid, int hi, int[] buf) {
        int i = lo, j = mid + 1, k = lo;
        while (i <= mid && j <= hi) {           // pick the smaller front element
            buf[k++] = (nums[i] <= nums[j]) ? nums[i++] : nums[j++];
        }
        while (i <= mid) buf[k++] = nums[i++];  // drain left remainder
        while (j <= hi)  buf[k++] = nums[j++];  // drain right remainder
        System.arraycopy(buf, lo, nums, lo, hi - lo + 1); // copy merged run back
    }

    public static void main(String[] args) {
        SortAnArray s = new SortAnArray();
        System.out.println(Arrays.toString(s.sortArray(new int[]{5, 2, 3, 1})));      // [1, 2, 3, 5]
        System.out.println(Arrays.toString(s.sortArray(new int[]{5, 1, 1, 2, 0, 0})));// [0, 0, 1, 1, 2, 5]
    }
}

/* COMPLEXITY: Time O(n log n) guaranteed, Space O(n) for the merge buffer. TIPS/GOTCHAS: merge sort is
   the safe choice on LeetCode because plain quicksort can hit O(n^2) on the duplicate-heavy adversarial
   test cases; use <= in the merge comparison to keep it stable. */
