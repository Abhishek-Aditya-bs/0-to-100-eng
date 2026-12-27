/*
Problem 05: Median of Two Sorted Arrays  [Binary Search | Hard]
LeetCode: 4 - https://leetcode.com/problems/median-of-two-sorted-arrays/

--- PROBLEM STATEMENT ---
Given two sorted arrays nums1 and nums2 of sizes m and n, return the median of the two
sorted arrays combined. The overall run time complexity should be O(log(m+n)).
Constraints:
  nums1.length == m, nums2.length == n, 0 <= m,n <= 1000, 1 <= m+n <= 2000
  -10^6 <= nums1[i], nums2[i] <= 10^6
Example:
  Input: nums1 = [1,3], nums2 = [2]
  Output: 2.00000
  Explanation: merged = [1,2,3], median = 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach merges the two sorted arrays into one sorted array (like the merge step
of merge sort) and picks the middle element(s). That is O(m+n) time and O(m+n) space. It is
simple and correct, but it does not meet the required O(log(m+n)) bound, so it is only the
warm-up answer.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search a PARTITION of the smaller array. Pick a cut i in nums1; the matching cut in
nums2 is j = (m+n+1)/2 - i so the left half always holds half the total elements. A partition
is valid when maxLeft1 <= minRight2 AND maxLeft2 <= minRight1. If maxLeft1 > minRight2, i is
too far right (move hi down); otherwise move lo up. Once valid, the median comes from the
boundary elements: max of the two left maxima for odd total, averaged with min of the right
minima for even. Searching over the smaller array gives O(log(min(m,n))).
*/

class MedianOfTwoSortedArrays {

    public static double findMedianSortedArrays(int[] nums1, int[] nums2) {
        // Always binary search over the smaller array to keep the range minimal.
        if (nums1.length > nums2.length) return findMedianSortedArrays(nums2, nums1);

        int m = nums1.length, n = nums2.length;
        int half = (m + n + 1) / 2;   // size of the combined left half (favoring left when odd)
        int lo = 0, hi = m;           // i = how many of nums1 go to the left half

        while (lo <= hi) {
            int i = lo + (hi - lo) / 2;  // cut in nums1
            int j = half - i;            // cut in nums2 so left half has `half` elements

            // Boundary values around each cut (use +/-infinity at the array edges).
            int maxLeft1  = (i == 0) ? Integer.MIN_VALUE : nums1[i - 1];
            int minRight1 = (i == m) ? Integer.MAX_VALUE : nums1[i];
            int maxLeft2  = (j == 0) ? Integer.MIN_VALUE : nums2[j - 1];
            int minRight2 = (j == n) ? Integer.MAX_VALUE : nums2[j];

            if (maxLeft1 <= minRight2 && maxLeft2 <= minRight1) {
                // Valid partition found.
                if ((m + n) % 2 == 1) {
                    // Odd total: median is the largest element on the left side.
                    return Math.max(maxLeft1, maxLeft2);
                }
                // Even total: average the boundary of left and right halves.
                return (Math.max(maxLeft1, maxLeft2) + Math.min(minRight1, minRight2)) / 2.0;
            } else if (maxLeft1 > minRight2) {
                hi = i - 1;   // took too many from nums1, move the cut left
            } else {
                lo = i + 1;   // took too few from nums1, move the cut right
            }
        }
        throw new IllegalArgumentException("Input arrays are not sorted.");
    }

    public static void main(String[] args) {
        System.out.println(findMedianSortedArrays(new int[]{1,3}, new int[]{2}));     // 2.0
        System.out.println(findMedianSortedArrays(new int[]{1,2}, new int[]{3,4}));   // 2.5
    }
}

/* COMPLEXITY: Time O(log(min(m,n))), Space O(1).
TIPS/GOTCHAS: Search the SMALLER array; guard the four boundaries with MIN/MAX_VALUE for
empty-side cuts. j = (m+n+1)/2 - i keeps the left half correctly sized for both parities. */
