/*
Problem 04: Find Peak Element  [Binary Search | Medium]
LeetCode: 162 - https://leetcode.com/problems/find-peak-element/

--- PROBLEM STATEMENT ---
A peak element is one strictly greater than its neighbors. Given an array nums, return
the INDEX of any peak. Assume nums[-1] = nums[n] = -infinity (out-of-bounds neighbors
are treated as negative infinity). Adjacent elements are guaranteed not equal. Solve in
O(log n) time.
Constraints: 1 <= nums.length <= 1000 ; -2^31 <= nums[i] <= 2^31-1 ; nums[i] != nums[i+1].
Example:
  Input:  nums = [1,2,1,3,5,6,4]
  Output: 5   (nums[5]=6 is a peak; index 1 would also be valid)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Scan linearly and return the first index whose value is greater than its next neighbor
(or the last index). Because adjacent elements differ, such an index is always a peak.
That is O(n) time, O(1) space. It works but ignores the O(log n) requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on slope. At mid, if nums[mid] < nums[mid+1] we are on an ascending slope,
so a peak must exist to the right (lo = mid+1). Otherwise we are on a descending slope (or
at a peak), so a peak exists at mid or to the left (hi = mid). Since the boundaries act like
-infinity, the search always converges to some peak in O(log n) time, O(1) space.
*/

class FindPeakElement {

    public int findPeakElement(int[] nums) {
        int lo = 0, hi = nums.length - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (nums[mid] < nums[mid + 1]) {
                // Uphill to the right -> a peak must lie strictly to the right.
                lo = mid + 1;
            } else {
                // Downhill (or peak) here -> a peak is at mid or to the left.
                hi = mid;
            }
        }
        return lo; // lo == hi points at a peak
    }

    public static void main(String[] args) {
        FindPeakElement s = new FindPeakElement();
        System.out.println(s.findPeakElement(new int[]{1, 2, 1, 3, 5, 6, 4})); // 5 (or 1)
        System.out.println(s.findPeakElement(new int[]{1, 2, 3, 1}));          // 2
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Compare mid with mid+1 (always in range since lo<hi); never compare
   exact values to a target - you're following the slope, not searching for a value. */
