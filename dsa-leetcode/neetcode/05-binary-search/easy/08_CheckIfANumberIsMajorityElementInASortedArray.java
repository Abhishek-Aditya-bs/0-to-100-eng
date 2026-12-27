/*
Problem 08: Check If a Number Is Majority Element in a Sorted Array  [Binary Search | Easy]
LeetCode: 1150 - https://leetcode.com/problems/check-if-a-number-is-majority-element-in-a-sorted-array/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an integer array nums sorted in non-decreasing order and an integer target,
return true if target is a majority element, or false otherwise. A majority element
appears more than nums.length / 2 times in the array.

Constraints:
  1 <= nums.length <= 1000
  1 <= nums[i], target <= 10^9
  nums is sorted in non-decreasing order.

Example:
  Input:  nums = [2,4,5,5,5,5,5,6,6], target = 5
  Output: true
  Explanation: 5 appears 5 times and length is 9; 5 > 9/2, so it is a majority element.
  Input:  nums = [10,100,101,101], target = 101  ->  false (2 is not > 4/2).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach scans the whole array counting how many times target appears, then
checks whether that count is greater than n/2. This is O(n) time and O(1) space. It
works fine for n <= 1000 but ignores the sorted ordering, which lets us locate the
block of equal values much faster than a full linear count.

--- OPTIMAL (how I'd explain it in an interview) ---
Since the array is sorted, all copies of target form a contiguous block. I binary
search for the leftmost index 'first' where nums >= target (lower bound). Then I check
the index first + n/2: if it is in bounds AND nums[first + n/2] == target, the target
spans more than half the array (more than n/2 occurrences), so I return true. This is
O(log n) time. (Equivalently, find lower and upper bounds and compare the count to n/2.)
*/

class CheckIfANumberIsMajorityElementInASortedArray {

    public boolean isMajorityElement(int[] nums, int target) {
        int n = nums.length;
        int first = lowerBound(nums, target);   // leftmost index with nums[i] >= target

        // target absent, or its block can't reach past the midpoint -> not majority.
        // If the first occurrence is at 'first', a majority requires the element at
        // index first + n/2 to also equal target (more than n/2 copies).
        int probe = first + n / 2;
        return probe < n && nums[probe] == target;
    }

    // Returns the first index i where nums[i] >= target (n if none).
    private int lowerBound(int[] nums, int target) {
        int lo = 0;
        int hi = nums.length;                    // exclusive upper bound
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (nums[mid] < target) {            // target lies strictly to the right
                lo = mid + 1;
            } else {                             // nums[mid] >= target; candidate
                hi = mid;
            }
        }
        return lo;
    }

    public static void main(String[] args) {
        CheckIfANumberIsMajorityElementInASortedArray sol =
                new CheckIfANumberIsMajorityElementInASortedArray();
        System.out.println(sol.isMajorityElement(new int[]{2, 4, 5, 5, 5, 5, 5, 6, 6}, 5)); // true
        System.out.println(sol.isMajorityElement(new int[]{10, 100, 101, 101}, 101));        // false
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: majority means strictly MORE than n/2; the trick "nums[first + n/2] == target" proves the block exceeds half - bounds-check probe < n. */
