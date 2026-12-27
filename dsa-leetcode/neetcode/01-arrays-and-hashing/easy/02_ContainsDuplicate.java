/*
Problem 02: Contains Duplicate  [Arrays & Hashing | Easy]
LeetCode: 217 - https://leetcode.com/problems/contains-duplicate/

--- PROBLEM STATEMENT ---
Given an integer array nums, return true if any value appears at least twice in the
array, and return false if every element is distinct.

Constraints:
  - 1 <= nums.length <= 10^5
  - -10^9 <= nums[i] <= 10^9

Example:
  Input:  nums = [1, 2, 3, 1]
  Output: true   (the value 1 appears twice)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to compare every pair of elements: for each index i, scan all
indices j > i and check whether nums[i] equals nums[j]. If any pair matches we return
true, otherwise false after all pairs are exhausted. This requires no extra memory but
the nested loops give O(n^2) time and O(1) space, which is too slow for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that a duplicate is just a value we have already seen, so we trade
space for speed using a HashSet. We iterate once, and before inserting each element we
check whether it is already in the set; if it is, we found a duplicate and return true.
This gives O(n) average time and O(n) space. (Alternatively, sorting first lets us
compare neighbors for O(n log n) time and O(1) extra space.)
*/

import java.util.HashSet;
import java.util.Set;

class ContainsDuplicate {

    public boolean containsDuplicate(int[] nums) {
        Set<Integer> seen = new HashSet<>();   // tracks values encountered so far
        for (int num : nums) {                 // single scan over the array
            if (!seen.add(num)) {              // add returns false if num was already present
                return true;                   // a repeat means a duplicate exists
            }
        }
        return false;                          // no element repeated -> all distinct
    }

    public static void main(String[] args) {
        ContainsDuplicate sol = new ContainsDuplicate();
        System.out.println(sol.containsDuplicate(new int[]{1, 2, 3, 1}));       // true
        System.out.println(sol.containsDuplicate(new int[]{1, 2, 3, 4}));       // false
    }
}

/* COMPLEXITY: Time O(n) average, Space O(n).  TIPS/GOTCHAS: HashSet.add returns false on an existing element, so one call both checks and inserts; values can be large/negative, so use int boxing not bit tricks. */
