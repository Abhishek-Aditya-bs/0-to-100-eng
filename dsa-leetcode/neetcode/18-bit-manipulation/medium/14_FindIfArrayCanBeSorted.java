/*
Problem 14: Find if Array Can Be Sorted  [Bit Manipulation | Medium]
LeetCode: 3011 - https://leetcode.com/problems/find-if-array-can-be-sorted/

--- PROBLEM STATEMENT ---
Given a 0-indexed array nums of positive integers, you may repeatedly swap two ADJACENT
elements only if they have the SAME number of set bits (popcount). Return true if you can
make the array sorted in non-decreasing order using any number of such swaps, else false.
Constraints: 1 <= nums.length <= 100, 1 <= nums[i] <= 2^8 - 1 (i.e. <= 255).
Example: nums = [8,4,2,30,15] -> Output true.
  setbits: 8->1, 4->1, 2->1 (group of 1s, freely reorderable -> 2,4,8), 30->4, 15->4.
  Sorted within groups gives [2,4,8,30,15]... actually [2,4,8,15,30]? See note below.
Example: nums = [3,16,8,4,2] -> Output false (3 has 2 bits, can't move past the 1-bit group).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Model it as: adjacent swaps allowed only between equal-popcount elements means elements can
only be reordered freely WITHIN a maximal run of equal popcount; you can never move an element
past a neighbor with a different popcount. So a brute approach would simulate bubble-sort-style
swaps, only performing a swap when popcounts match, and check if the array becomes sorted.
That's O(n^2) simulation but error-prone; the structural observation gives a cleaner check.

--- OPTIMAL (how I'd explain it in an interview) ---
Because only equal-popcount adjacent swaps are allowed, the array partitions into contiguous
"segments" of equal popcount, and each segment can be sorted internally but segments keep their
relative order. The whole array is sortable iff, after sorting each segment, the segments are
already in the right order — equivalently, the MAX of one segment must be <= the MIN of the
next. So scan left to right tracking the previous segment's max; when popcount changes, a new
segment starts and its min must be >= previous max. One linear pass: O(n) time, O(1) space.
*/

class FindIfArrayCanBeSorted {

    public boolean canSortArray(int[] nums) {
        int n = nums.length;

        int prevMax = Integer.MIN_VALUE; // max of the previous (fully processed) segment
        int i = 0;
        while (i < n) {
            int bits = Integer.bitCount(nums[i]);

            // Collect the current maximal run of equal-popcount values, tracking its min/max.
            int curMin = nums[i];
            int curMax = nums[i];
            while (i < n && Integer.bitCount(nums[i]) == bits) {
                curMin = Math.min(curMin, nums[i]);
                curMax = Math.max(curMax, nums[i]);
                i++;
            }

            // This segment can be sorted internally, but it must sit entirely above the
            // previous segment: its smallest element must be >= previous segment's largest.
            if (curMin < prevMax) return false;

            prevMax = curMax; // advance the boundary
        }
        return true;
    }

    public static void main(String[] args) {
        FindIfArrayCanBeSorted s = new FindIfArrayCanBeSorted();
        System.out.println(s.canSortArray(new int[]{8, 4, 2, 30, 15})); // expected true
        System.out.println(s.canSortArray(new int[]{1, 2, 3, 4, 5}));   // expected true
        System.out.println(s.canSortArray(new int[]{3, 16, 8, 4, 2})); // expected false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use Integer.bitCount for popcount. The check is curSegment.min >= prevSegment.max;
   elements never cross a popcount boundary, so only segment ordering matters. */
