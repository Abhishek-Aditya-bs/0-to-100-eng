/*
Problem 01: Binary Search  [Binary Search | Easy]
LeetCode: 704 - https://leetcode.com/problems/binary-search/

--- PROBLEM STATEMENT ---
Given a sorted (ascending) array of distinct integers nums and an integer target,
return the index of target if it exists in nums, otherwise return -1.
You must write an algorithm with O(log n) runtime complexity.

Constraints:
  1 <= nums.length <= 10^4
  -10^4 < nums[i], target < 10^4
  All integers in nums are unique and sorted in ascending order.

Example:
  Input:  nums = [-1,0,3,5,9,12], target = 9
  Output: 4   (nums[4] == 9)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to linearly scan the array from left to right and compare
each element against the target, returning the index on a match and -1 otherwise.
This ignores the fact that the array is sorted, so it is O(n) time and O(1) space.
For a sorted array this throws away the structure that lets us do much better.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the array is sorted, I use binary search: maintain a [lo, hi] window and
repeatedly check the middle element. If it equals target I return mid; if it is
less than target the answer must be to the right so I move lo = mid + 1; otherwise
I move hi = mid - 1. Each step halves the search space, giving O(log n) time.
Key detail: compute mid as lo + (hi - lo) / 2 to avoid integer overflow.
*/

class BinarySearch {

    public int search(int[] nums, int target) {
        int lo = 0;                          // left boundary of search window
        int hi = nums.length - 1;            // right boundary (inclusive)

        while (lo <= hi) {                   // continue while window is non-empty
            int mid = lo + (hi - lo) / 2;    // overflow-safe midpoint
            if (nums[mid] == target) {       // found the target
                return mid;
            } else if (nums[mid] < target) { // target is in the right half
                lo = mid + 1;
            } else {                         // target is in the left half
                hi = mid - 1;
            }
        }
        return -1;                           // target not present
    }

    public static void main(String[] args) {
        BinarySearch sol = new BinarySearch();
        System.out.println(sol.search(new int[]{-1, 0, 3, 5, 9, 12}, 9)); // 4
        System.out.println(sol.search(new int[]{-1, 0, 3, 5, 9, 12}, 2)); // -1
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Use lo + (hi - lo)/2 to avoid overflow; loop condition is lo <= hi (inclusive hi). */
