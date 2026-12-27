/*
Problem 01: Missing Element in Sorted Array  [Binary Search | Medium]
LeetCode: 1060 - https://leetcode.com/problems/missing-element-in-sorted-array/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an integer array nums sorted in ascending order with all UNIQUE elements,
and an integer k, return the k-th missing number starting from the leftmost
element of the array.
Constraints: 1 <= nums.length <= 5*10^4 ; 1 <= nums[i] <= 10^7 ; sorted ascending, unique.
Example:
  Input:  nums = [4,7,9,10], k = 3
  Output: 8
  Explanation: missing numbers are 5,6,8,11,... so the 3rd missing is 8.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Walk the array from left to right. Between every pair of consecutive elements the
count of missing numbers is nums[i+1]-nums[i]-1. Keep subtracting these counts from k
until k falls inside (or after) a gap, then compute the exact missing value. This is
O(n) time, O(1) space. It is simple but linear and doesn't exploit the sortedness fully.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of values missing BEFORE index i (relative to the start) is a monotonically
non-decreasing function: missing(i) = nums[i] - nums[0] - i. I binary search for the
largest index whose missing count is still < k. After the loop, the answer lies just
past that index: nums[lo-1] + (k - missing(lo-1)). Because missing(i) is monotonic,
binary search finds the boundary in O(log n) time, O(1) space.
*/

class MissingElementInSortedArray {

    public int missingElement(int[] nums, int k) {
        int n = nums.length;
        // missing count before index i = nums[i] - nums[0] - i
        // If even the last index doesn't accumulate k missing, answer overflows past the end.
        if (k > missing(nums, n - 1)) {
            return nums[n - 1] + (k - missing(nums, n - 1));
        }
        // Find first index where missing(idx) >= k (lower_bound on the monotonic function).
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (missing(nums, mid) < k) lo = mid + 1; // not enough missing yet, go right
            else hi = mid;                            // enough missing, stay/go left
        }
        // The k-th missing sits in the gap before index lo, anchored at nums[lo-1].
        return nums[lo - 1] + (k - missing(nums, lo - 1));
    }

    // How many numbers are missing between nums[0] and nums[idx].
    private int missing(int[] nums, int idx) {
        return nums[idx] - nums[0] - idx;
    }

    public static void main(String[] args) {
        MissingElementInSortedArray s = new MissingElementInSortedArray();
        System.out.println(s.missingElement(new int[]{4, 7, 9, 10}, 3)); // 8
        System.out.println(s.missingElement(new int[]{1, 2, 4}, 3));     // 6
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: missing(i)=nums[i]-nums[0]-i is monotonic -> binary search the boundary;
   handle the overflow case where k exceeds total gaps inside the array separately. */
