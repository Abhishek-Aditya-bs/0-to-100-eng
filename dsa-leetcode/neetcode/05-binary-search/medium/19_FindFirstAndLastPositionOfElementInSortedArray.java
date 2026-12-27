/*
Problem 19: Find First And Last Position of Element In Sorted Array  [Binary Search | Medium]
LeetCode: 34 - https://leetcode.com/problems/find-first-and-last-position-of-element-in-sorted-array/

--- PROBLEM STATEMENT ---
Given an array of integers nums sorted in non-decreasing order, find the starting and ending
position of a given target value. If target is not found in the array, return [-1, -1].
You must write an algorithm with O(log n) runtime complexity.
Constraints: 0 <= nums.length <= 1e5, -1e9 <= nums[i], target <= 1e9, nums sorted ascending.

Example:
  Input: nums = [5,7,7,8,8,10], target = 8
  Output: [3,4]
  Explanation: 8 first appears at index 3 and last appears at index 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to linearly scan from the left for the first occurrence of target and from the
right for the last occurrence, recording the two indices. It is correct and simple, but runs in
O(n), which violates the required O(log n) and ignores the array being sorted.

--- OPTIMAL (how I'd explain it in an interview) ---
Run two binary searches. The first finds the leftmost index where nums[i] == target: when nums[mid]
equals target, record it and keep searching left (hi = mid - 1). The second finds the rightmost
occurrence: on a match, record and keep searching right (lo = mid + 1). Equivalently, use
lower_bound(target) and lower_bound(target+1)-1. If the leftmost search finds nothing, return
[-1, -1]. Each search is O(log n), so total O(log n).
*/

class FindFirstAndLastPositionOfElementInSortedArray {

    public int[] searchRange(int[] nums, int target) {
        int first = findBound(nums, target, true);   // leftmost index of target
        if (first == -1) return new int[]{-1, -1};    // target absent
        int last = findBound(nums, target, false);    // rightmost index of target
        return new int[]{first, last};
    }

    // If findFirst, return leftmost index of target; else rightmost. -1 if not present.
    private int findBound(int[] nums, int target, boolean findFirst) {
        int lo = 0, hi = nums.length - 1, result = -1;
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            if (nums[mid] == target) {
                result = mid;                  // record match
                if (findFirst) {
                    hi = mid - 1;              // keep searching to the left
                } else {
                    lo = mid + 1;              // keep searching to the right
                }
            } else if (nums[mid] < target) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return result;
    }

    public static void main(String[] args) {
        FindFirstAndLastPositionOfElementInSortedArray s =
                new FindFirstAndLastPositionOfElementInSortedArray();
        System.out.println(java.util.Arrays.toString(s.searchRange(new int[]{5, 7, 7, 8, 8, 10}, 8))); // [3, 4]
        System.out.println(java.util.Arrays.toString(s.searchRange(new int[]{5, 7, 7, 8, 8, 10}, 6))); // [-1, -1]
        System.out.println(java.util.Arrays.toString(s.searchRange(new int[]{}, 0)));                  // [-1, -1]
    }
}

/* COMPLEXITY: Time O(log n) (two binary searches), Space O(1).
   TIPS/GOTCHAS: On a match don't return immediately — keep moving toward the boundary to find
   the extreme index. Handle the empty array; check the first search before doing the second. */
