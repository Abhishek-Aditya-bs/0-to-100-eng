/*
Problem 17: Search In Rotated Sorted Array II  [Binary Search | Medium]
LeetCode: 81 - https://leetcode.com/problems/search-in-rotated-sorted-array-ii/

--- PROBLEM STATEMENT ---
There is an integer array nums sorted in non-decreasing order (NOT necessarily distinct — DUPLICATES
allowed). Before being passed to your function nums is rotated at an unknown pivot. Given nums after
the rotation and an integer target, return true if target is in nums, or false otherwise.
Constraints: 1 <= nums.length <= 5000, -1e4 <= nums[i], target <= 1e4. Duplicates permitted.

Example:
  Input: nums = [2,5,6,0,0,1,2], target = 0
  Output: true
  Explanation: 0 is present in the rotated array.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is a linear scan comparing each element to target and returning true on a match,
false otherwise. It is always correct, even with duplicates and any rotation, but runs in O(n).
That ignores the (mostly) sorted structure, which we want to exploit for a faster average case.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the same modified binary search as the distinct version, but duplicates break the "which half
is sorted" test when nums[lo] == nums[mid] == nums[hi]: we cannot tell which side is sorted. In
that ambiguous case, simply shrink both ends (lo++, hi--) and continue. Otherwise, if the left half
is sorted check whether target lies in it and recurse accordingly; symmetrically for the right half.
Average runtime is O(log n), but worst case degrades to O(n) when many duplicates force the shrink.
*/

class SearchInRotatedSortedArrayII {

    public boolean search(int[] nums, int target) {
        int lo = 0, hi = nums.length - 1;
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            if (nums[mid] == target) return true;          // found

            // Ambiguous: ends equal mid -> can't decide sorted half, shrink both
            if (nums[lo] == nums[mid] && nums[mid] == nums[hi]) {
                lo++;
                hi--;
            } else if (nums[lo] <= nums[mid]) {            // LEFT half is sorted
                if (nums[lo] <= target && target < nums[mid]) {
                    hi = mid - 1;
                } else {
                    lo = mid + 1;
                }
            } else {                                       // RIGHT half is sorted
                if (nums[mid] < target && target <= nums[hi]) {
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
        }
        return false;                                      // not found
    }

    public static void main(String[] args) {
        SearchInRotatedSortedArrayII s = new SearchInRotatedSortedArrayII();
        System.out.println(s.search(new int[]{2, 5, 6, 0, 0, 1, 2}, 0)); // true
        System.out.println(s.search(new int[]{2, 5, 6, 0, 0, 1, 2}, 3)); // false
        System.out.println(s.search(new int[]{1, 0, 1, 1, 1}, 0));       // true
    }
}

/* COMPLEXITY: Time O(log n) average, O(n) worst (heavy duplicates), Space O(1).
   TIPS/GOTCHAS: The only change vs the distinct version is the lo==mid==hi ambiguity branch
   (lo++, hi--). Without it, duplicates can send the search into the wrong half. */
