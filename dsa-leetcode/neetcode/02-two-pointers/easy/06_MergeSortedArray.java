/*
Problem 06: Merge Sorted Array  [Two Pointers | Easy]
LeetCode: 88 - https://leetcode.com/problems/merge-sorted-array/

--- PROBLEM STATEMENT ---
You are given two integer arrays nums1 and nums2, sorted in non-decreasing order, and two
integers m and n, representing the number of elements in nums1 and nums2 respectively.
Merge nums2 into nums1 as one sorted array. The final sorted array should be stored inside
nums1. nums1 has length m + n, where the first m elements are the ones to merge and the
last n are 0 placeholders to be ignored.

Constraints:
  - nums1.length == m + n, nums2.length == n
  - 0 <= m, n <= 200, 1 <= m + n <= 200
  - -10^9 <= nums1[i], nums2[j] <= 10^9

Example:
  Input:  nums1 = [1,2,3,0,0,0], m = 3, nums2 = [2,5,6], n = 3
  Output: [1,2,2,3,5,6]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to copy nums2's n elements into the tail of nums1 and then call a
sort over all m + n elements. That is O((m+n) log(m+n)) time and ignores the fact that
both inputs are already sorted, throwing away useful structure.

--- OPTIMAL (how I'd explain it in an interview) ---
Merge from the BACK. Use three pointers: i at the last real element of nums1 (m-1), j at
the last of nums2 (n-1), and k at the very end of nums1 (m+n-1). Repeatedly place the
larger of nums1[i]/nums2[j] at position k and step that pointer back. Writing from the end
guarantees we never overwrite an unprocessed nums1 element, so it is O(m + n) time and
fully in place with O(1) extra space.
*/

import java.util.Arrays;

class MergeSortedArray {

    public void merge(int[] nums1, int m, int[] nums2, int n) {
        int i = m - 1;            // last real element of nums1
        int j = n - 1;            // last element of nums2
        int k = m + n - 1;        // write position at the end of nums1
        while (j >= 0) {          // only need to keep going while nums2 has elements
            if (i >= 0 && nums1[i] > nums2[j]) {
                nums1[k--] = nums1[i--]; // nums1's element is larger, place it
            } else {
                nums1[k--] = nums2[j--]; // otherwise take from nums2
            }
        }
        // if i >= 0 remains, those nums1 elements are already in correct place
    }

    public static void main(String[] args) {
        MergeSortedArray sol = new MergeSortedArray();

        int[] a = {1, 2, 3, 0, 0, 0};
        sol.merge(a, 3, new int[]{2, 5, 6}, 3);
        System.out.println(Arrays.toString(a)); // [1, 2, 2, 3, 5, 6]

        int[] b = {0};
        sol.merge(b, 0, new int[]{1}, 1);
        System.out.println(Arrays.toString(b)); // [1]
    }
}

/* COMPLEXITY: Time O(m + n), Space O(1).
   TIPS/GOTCHAS: Merge from the back to avoid clobbering; loop while j >= 0 since leftover nums1 elements are already positioned. */
