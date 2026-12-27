/*
Problem 38: Find All Numbers Disappeared in An Array  [Arrays & Hashing | Easy]
LeetCode: 448 - https://leetcode.com/problems/find-all-numbers-disappeared-in-an-array/

--- PROBLEM STATEMENT ---
Given an array nums of n integers where each value is in the range [1, n], return a list of
all the integers in the range [1, n] that do NOT appear in nums. Some numbers may appear
twice and others may be missing entirely.

Constraints:
  n == nums.length
  1 <= n <= 10^5
  1 <= nums[i] <= n
  Follow-up: solve in O(n) time using O(1) extra space (the output list does not count).

Example:
  Input:  nums = [4,3,2,7,8,2,3,1]
  Output: [5,6]
  (Numbers 1..8 expected; 5 and 6 never appear.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is to put every element of nums into a hash set, then iterate i from 1 to n
and collect every i that is not in the set. This runs in O(n) time but uses O(n) extra space
for the set. Alternatively a boolean "seen" array of size n+1 does the same thing with the
same O(n) extra space. Both are correct but neither meets the O(1) extra-space follow-up.

--- OPTIMAL (how I'd explain it in an interview) ---
The trick is to use the array itself as a hash table since values lie in [1, n]. For each value
v in nums, I mark its "home" index (v-1) as visited by negating the number stored there. After
one pass, any index i that still holds a positive value was never marked, meaning the number
i+1 never appeared, so I collect i+1. I take absolute value when reading to ignore prior
negation marks. This is O(n) time and O(1) extra space (the result list aside).
*/

import java.util.ArrayList;
import java.util.List;

class FindAllNumbersDisappearedInAnArray {
    public List<Integer> findDisappearedNumbers(int[] nums) {
        // Pass 1: for each value, negate the element sitting at index (value-1) as a "seen" mark.
        for (int i = 0; i < nums.length; i++) {
            int idx = Math.abs(nums[i]) - 1;   // abs() because a slot may already be negated
            if (nums[idx] > 0) {
                nums[idx] = -nums[idx];        // mark that the number (idx+1) is present
            }
        }
        // Pass 2: any still-positive slot means that index's number was never marked -> missing.
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < nums.length; i++) {
            if (nums[i] > 0) {
                result.add(i + 1);             // i+1 is the missing value
            }
        }
        return result;
    }

    public static void main(String[] args) {
        FindAllNumbersDisappearedInAnArray s = new FindAllNumbersDisappearedInAnArray();
        System.out.println(s.findDisappearedNumbers(new int[]{4, 3, 2, 7, 8, 2, 3, 1})); // [5, 6]
        System.out.println(s.findDisappearedNumbers(new int[]{1, 1}));                   // [2]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra.  TIPS/GOTCHAS: Always read with Math.abs since a
   slot might already be negated; the negation mutates the input which interviewers may flag. */
