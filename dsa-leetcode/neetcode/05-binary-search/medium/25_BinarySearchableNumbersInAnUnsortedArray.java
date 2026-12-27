/*
Problem 25: Binary Searchable Numbers in an Unsorted Array  [Binary Search | Medium]
LeetCode: 1966 - https://leetcode.com/problems/binary-searchable-numbers-in-an-unsorted-array/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Consider a binary-search-like function with parameters (sequence, target):
  while sequence is not empty:
    randomly choose a pivot element from the sequence
    if pivot == target: return true
    else if pivot < target: discard pivot and everything to its LEFT
    else (pivot > target): discard pivot and everything to its RIGHT
  return false
When the sequence is sorted this finds any target. When unsorted it may still work for
SOME values regardless of which pivots are randomly chosen. Given an array nums of UNIQUE
integers (sorted or not), return the count of values that are GUARANTEED to be found by
this function for every possible sequence of pivot choices.

Constraints:
  1 <= nums.length <= 1e5
  -1e5 <= nums[i] <= 1e5
  All values in nums are unique.

Example:
  Input: nums = [7]            -> Output: 1
  Input: nums = [-1,5,2]       -> Output: 1   (only 5 at index 1... see explanation)
  For nums=[1,2,5,4,3] the guaranteed-findable values are {1,2} -> Output 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each index i, verify the guarantee directly: every element to its left must be
smaller than nums[i] and every element to its right must be larger. Naively that is two
inner scans per element, O(N^2) overall. It correctly captures the condition but
re-scans the array for each element, which is wasteful for N up to 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: an element nums[i] is guaranteed findable iff it is greater than every
element to its left AND smaller than every element to its right. Equivalently, nums[i]
equals the running maximum of the prefix [0..i] and the running minimum of the suffix
[i..n-1]. Precompute a left-to-right prefix max and a right-to-left suffix min in O(N),
then count indices where prefixMax[i] == nums[i] == suffixMin[i]. This avoids the
quadratic re-scans.
*/

class BinarySearchableNumbersInAnUnsortedArray {

    int binarySearchableNumbers(int[] nums) {
        int n = nums.length;

        // prefixMax[i] = max of nums[0..i]; element must equal this (bigger than all on the left).
        int[] prefixMax = new int[n];
        prefixMax[0] = nums[0];
        for (int i = 1; i < n; i++) {
            prefixMax[i] = Math.max(prefixMax[i - 1], nums[i]);
        }

        // suffixMin[i] = min of nums[i..n-1]; element must equal this (smaller than all on the right).
        int[] suffixMin = new int[n];
        suffixMin[n - 1] = nums[n - 1];
        for (int i = n - 2; i >= 0; i--) {
            suffixMin[i] = Math.min(suffixMin[i + 1], nums[i]);
        }

        int count = 0;
        for (int i = 0; i < n; i++) {
            // Guaranteed findable: it's the prefix max AND the suffix min -> a valid pivot target.
            if (prefixMax[i] == nums[i] && suffixMin[i] == nums[i]) {
                count++;
            }
        }
        return count;
    }

    public static void main(String[] args) {
        BinarySearchableNumbersInAnUnsortedArray s = new BinarySearchableNumbersInAnUnsortedArray();
        System.out.println(s.binarySearchableNumbers(new int[]{7}));          // 1
        System.out.println(s.binarySearchableNumbers(new int[]{1, 2, 5, 4, 3})); // 2 (1 and 2)
        System.out.println(s.binarySearchableNumbers(new int[]{2, 1, 3, 5, 4})); // 2 (3 and 5)
    }
}

/* COMPLEXITY: Time O(N), Space O(N) for the prefix/suffix arrays (reducible to O(1) extra
   with two passes tracking running values). TIPS/GOTCHAS: Uniqueness lets us use strict
   equality with the running max/min; the "binary search" label refers to the simulated
   pivot-elimination procedure, not an explicit log-N search. */
