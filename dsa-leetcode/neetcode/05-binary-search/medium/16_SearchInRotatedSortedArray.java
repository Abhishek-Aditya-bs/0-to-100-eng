/*
Problem 16: Search In Rotated Sorted Array  [Binary Search | Medium]
LeetCode: 33 - https://leetcode.com/problems/search-in-rotated-sorted-array/

--- PROBLEM STATEMENT ---
There is an integer array nums sorted in ascending order (with DISTINCT values). Prior to being
passed to your function, nums is possibly rotated at an unknown pivot index k. Given nums after
the rotation and an integer target, return the index of target if it is in nums, or -1 if not.
You must write an algorithm with O(log n) runtime.
Constraints: 1 <= nums.length <= 5000, -1e4 <= nums[i], target <= 1e4, all values unique.

Example:
  Input: nums = [4,5,6,7,0,1,2], target = 0
  Output: 4
  Explanation: 0 is located at index 4 in the rotated array.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is a linear scan comparing each element to target and returning the first matching
index, else -1. It is simple and always correct regardless of rotation. But it runs in O(n), which
violates the O(log n) requirement and does not exploit the fact that the array is two sorted runs.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single modified binary search. At each step one half [lo..mid] or [mid..hi] is guaranteed to
be properly sorted. Determine which half is sorted by comparing nums[lo] <= nums[mid]. If the left
half is sorted and target lies within [nums[lo], nums[mid]], search left, else search right.
Symmetrically if the right half is sorted, check whether target lies in [nums[mid], nums[hi]] and
recurse into the appropriate half. This keeps one branch per step, giving O(log n).
*/

class SearchInRotatedSortedArray {

    public int search(int[] nums, int target) {
        int lo = 0, hi = nums.length - 1;
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            if (nums[mid] == target) return mid;     // found

            if (nums[lo] <= nums[mid]) {             // LEFT half [lo..mid] is sorted
                if (nums[lo] <= target && target < nums[mid]) {
                    hi = mid - 1;                    // target inside sorted left half
                } else {
                    lo = mid + 1;                    // otherwise go right
                }
            } else {                                 // RIGHT half [mid..hi] is sorted
                if (nums[mid] < target && target <= nums[hi]) {
                    lo = mid + 1;                    // target inside sorted right half
                } else {
                    hi = mid - 1;                    // otherwise go left
                }
            }
        }
        return -1;                                   // not found
    }

    public static void main(String[] args) {
        SearchInRotatedSortedArray s = new SearchInRotatedSortedArray();
        System.out.println(s.search(new int[]{4, 5, 6, 7, 0, 1, 2}, 0)); // 4
        System.out.println(s.search(new int[]{4, 5, 6, 7, 0, 1, 2}, 3)); // -1
        System.out.println(s.search(new int[]{1}, 1));                   // 0
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Use nums[lo] <= nums[mid] (inclusive) to decide the sorted half — equality
   matters when lo == mid. Check the exact boundary inequalities carefully to avoid off-by-one. */
