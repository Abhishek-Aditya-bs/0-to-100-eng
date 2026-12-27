/*
Problem 15: Find Minimum In Rotated Sorted Array  [Binary Search | Medium]
LeetCode: 153 - https://leetcode.com/problems/find-minimum-in-rotated-sorted-array/

--- PROBLEM STATEMENT ---
Suppose an array of length n sorted in ascending order is rotated between 1 and n times. Given
the rotated array nums of UNIQUE elements, return the minimum element. You must write an algorithm
that runs in O(log n) time.
Constraints: n == nums.length, 1 <= n <= 5000, -5000 <= nums[i] <= 5000, all values unique,
nums is a rotation of a strictly ascending array.

Example:
  Input: nums = [3,4,5,1,2]
  Output: 1
  Explanation: The original sorted array [1,2,3,4,5] was rotated 3 times; the minimum is 1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is a single linear scan tracking the smallest element seen, returning it at the
end. This is trivially correct and works for any array. However it runs in O(n) time, which fails
the required O(log n) constraint and ignores the sorted/rotated structure entirely.

--- OPTIMAL (how I'd explain it in an interview) ---
Use binary search on the rotation pivot. Compare nums[mid] with nums[hi]. If nums[mid] > nums[hi],
the minimum must lie to the RIGHT of mid (the rotation point is after mid), so move lo = mid + 1.
Otherwise the minimum is at mid or to its LEFT, so move hi = mid. Loop while lo < hi; when they
meet, lo points at the minimum. Comparing with the right end (not the left) cleanly handles the
already-sorted (non-rotated) case. Runtime O(log n).
*/

class FindMinimumInRotatedSortedArray {

    public int findMin(int[] nums) {
        int lo = 0, hi = nums.length - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (nums[mid] > nums[hi]) {   // min is strictly to the right of mid
                lo = mid + 1;
            } else {                      // min is at mid or to its left
                hi = mid;
            }
        }
        return nums[lo];                  // lo == hi points at the minimum
    }

    public static void main(String[] args) {
        FindMinimumInRotatedSortedArray s = new FindMinimumInRotatedSortedArray();
        System.out.println(s.findMin(new int[]{3, 4, 5, 1, 2}));      // 1
        System.out.println(s.findMin(new int[]{4, 5, 6, 7, 0, 1, 2})); // 0
        System.out.println(s.findMin(new int[]{11, 13, 15, 17}));     // 11 (no rotation)
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Compare nums[mid] against nums[hi], NOT nums[lo] — comparing with lo breaks on
   the non-rotated case. Use hi = mid (not mid - 1) since mid could be the minimum itself. */
