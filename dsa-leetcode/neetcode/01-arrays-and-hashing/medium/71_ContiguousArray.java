/*
Problem 71: Contiguous Array  [Arrays & Hashing | Medium]
LeetCode: 525 - https://leetcode.com/problems/contiguous-array/

--- PROBLEM STATEMENT ---
Given a binary array nums (containing only 0s and 1s), return the maximum length of a
contiguous subarray with an equal number of 0 and 1.

Constraints:
  1 <= nums.length <= 10^5,  nums[i] is 0 or 1.

Example:
  Input:  nums = [0,1,0]
  Output: 2
  Explanation: [0,1] (or [1,0]) is the longest subarray with equal 0s and 1s.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea fixes a start index i, then extends an end index j, maintaining a running count
of zeros and ones in that window. Whenever the two counts are equal I update the best length.
Trying every (i, j) pair gives O(n^2) time and O(1) space, which is too slow for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Treat 0 as -1 and 1 as +1, then keep a running prefix sum. A subarray has equal 0s and 1s exactly
when its sum is 0, i.e. when the prefix sum at two indices is identical. Store the FIRST index at
which each prefix-sum value appears in a HashMap. When the same prefix sum recurs at index i, the
subarray between the first occurrence and i sums to 0, so its length is i - firstIndex. Seed the map
with sum 0 at index -1 so subarrays starting at index 0 are handled. One pass, O(n).
*/

import java.util.*;

class ContiguousArray {

    static int findMaxLength(int[] nums) {
        Map<Integer, Integer> firstIndexOfSum = new HashMap<>();
        firstIndexOfSum.put(0, -1); // prefix sum 0 "occurs" before the array starts
        int sum = 0;                // running balance: +1 for 1, -1 for 0
        int best = 0;
        for (int i = 0; i < nums.length; i++) {
            sum += (nums[i] == 1) ? 1 : -1; // map 0 -> -1, 1 -> +1
            if (firstIndexOfSum.containsKey(sum)) {
                // same balance seen earlier -> the gap between sums to zero
                best = Math.max(best, i - firstIndexOfSum.get(sum));
            } else {
                // record only the earliest index for this balance (maximizes future lengths)
                firstIndexOfSum.put(sum, i);
            }
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(findMaxLength(new int[]{0, 1, 0})); // 2
        System.out.println(findMaxLength(new int[]{0, 1, 1, 1, 1, 1, 0, 0, 0})); // 6
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Seed the map with (sum=0 -> index=-1) and store
   ONLY the first index per sum; storing later indices would shrink the measured length. */
