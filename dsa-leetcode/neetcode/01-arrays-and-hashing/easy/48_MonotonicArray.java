/*
Problem 48: Monotonic Array  [Arrays & Hashing | Easy]
LeetCode: 896 - https://leetcode.com/problems/monotonic-array/

--- PROBLEM STATEMENT ---
An array is monotonic if it is either entirely non-increasing or entirely
non-decreasing. Given an integer array nums, return true if it is monotonic,
otherwise false.

Constraints:
- 1 <= nums.length <= 10^5
- -10^5 <= nums[i] <= 10^5

Example:
  Input:  nums = [6, 5, 4, 4]
  Output: true
  (non-increasing throughout)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is to run two independent checks: first scan the whole array to
verify it is non-decreasing, then scan again to verify it is non-increasing, and
return true if EITHER scan succeeds. This is still O(n) time and O(1) space, just
with two passes; it works but does redundant work since we can decide both in one
pass.

--- OPTIMAL (how I'd explain it in an interview) ---
I keep two boolean flags, "increasing" and "decreasing", both initially true. In a
single pass over adjacent pairs, if nums[i] > nums[i-1] the array can't be
non-increasing so I clear "decreasing"; if nums[i] < nums[i-1] it can't be
non-decreasing so I clear "increasing"; equal elements affect neither. At the end
the array is monotonic iff at least one flag survives. One pass, O(1) space.
*/

class MonotonicArray {

    static boolean isMonotonic(int[] nums) {
        boolean increasing = true; // still possibly non-decreasing
        boolean decreasing = true; // still possibly non-increasing
        for (int i = 1; i < nums.length; i++) {
            if (nums[i] > nums[i - 1]) {
                decreasing = false; // a rise breaks non-increasing
            }
            if (nums[i] < nums[i - 1]) {
                increasing = false; // a drop breaks non-decreasing
            }
        }
        // Monotonic if it stayed consistently one direction (or all equal).
        return increasing || decreasing;
    }

    public static void main(String[] args) {
        System.out.println(isMonotonic(new int[]{6, 5, 4, 4})); // true
        System.out.println(isMonotonic(new int[]{1, 3, 2}));    // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Equal adjacent values keep both flags alive (monotonic allows equality). Single pass beats two separate scans. */
