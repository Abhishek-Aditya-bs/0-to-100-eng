/*
Problem 02: Search Insert Position  [Binary Search | Easy]
LeetCode: 35 - https://leetcode.com/problems/search-insert-position/

--- PROBLEM STATEMENT ---
Given a sorted array of distinct integers nums and a target value, return the index
if the target is found. If not, return the index where it would be if it were
inserted in order. You must write an algorithm with O(log n) runtime complexity.

Constraints:
  1 <= nums.length <= 10^4
  -10^4 <= nums[i], target <= 10^4
  nums contains distinct values sorted in ascending order.

Example:
  Input:  nums = [1,3,5,6], target = 5
  Output: 2
  (target 5 is found at index 2; for target 2 the answer would be 1, etc.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to walk the array left to right and return the first index whose
value is greater than or equal to the target; if none qualifies, return the array
length (insert at the end). This is a simple linear scan that ignores the sorted
property, costing O(n) time and O(1) space, which is too slow for the required bound.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a "lower bound" binary search: find the leftmost index where nums[index] >= target.
I keep a [lo, hi] window where hi starts at nums.length (one past the end, since the
answer can be the insert-at-end position). When nums[mid] < target the answer is to
the right (lo = mid + 1), otherwise it could be mid or earlier (hi = mid). When the
window collapses, lo is the insert position, which equals the found index on a match.
*/

class SearchInsertPosition {

    public int searchInsert(int[] nums, int target) {
        int lo = 0;                          // smallest possible insert index
        int hi = nums.length;                // one past end: target may go at the end

        while (lo < hi) {                    // narrow until lo == hi (the answer)
            int mid = lo + (hi - lo) / 2;    // overflow-safe midpoint
            if (nums[mid] < target) {        // mid is too small; answer is to the right
                lo = mid + 1;
            } else {                         // nums[mid] >= target; mid is a candidate
                hi = mid;
            }
        }
        return lo;                           // leftmost index where value >= target
    }

    public static void main(String[] args) {
        SearchInsertPosition sol = new SearchInsertPosition();
        System.out.println(sol.searchInsert(new int[]{1, 3, 5, 6}, 5)); // 2
        System.out.println(sol.searchInsert(new int[]{1, 3, 5, 6}, 2)); // 1
        System.out.println(sol.searchInsert(new int[]{1, 3, 5, 6}, 7)); // 4
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: hi starts at nums.length (not length-1) so an end-insert is reachable; use hi = mid (not mid-1) on the >= branch. */
