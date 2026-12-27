/*
Problem 26: Length of Longest Subarray With at Most K Frequency  [Sliding Window | Medium]
LeetCode: 2958 - https://leetcode.com/problems/length-of-longest-subarray-with-at-most-k-frequency/

--- PROBLEM STATEMENT ---
You are given an integer array nums and an integer k. The frequency of an element x is the number
of times it occurs in an array. An array is called "good" if the frequency of each element in it
is less than or equal to k. Return the length of the longest good subarray of nums.

Constraints: 1 <= nums.length <= 10^5, 1 <= nums[i] <= 10^9, 1 <= k <= nums.length.

Example:
  Input: nums = [1,2,3,1,2,3,1,2], k = 2
  Output: 6
  Explanation: The longest possible good subarray is [1,2,3,1,2,3]; every value occurs at most 2
  times. The whole array isn't good because 1 appears 3 times.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each start index, extend a subarray to the right while tracking each value's frequency in a
map. As soon as some value's frequency exceeds k, stop that start and record the length reached.
Examining every start is O(n^2) time with O(n) space for the map. Too slow at n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a "longest window such that no element appears more than k times" problem. I slide a
window with a frequency map. When I add nums[right] and its frequency becomes > k, I shrink from
the left, decrementing frequencies, until the offending element drops back to k. After
restoring validity, the window length right - left + 1 is a candidate for the answer. Each pointer
advances at most n times -> O(n) time, O(n) space.
*/

import java.util.HashMap;
import java.util.Map;

class LengthOfLongestSubarrayWithAtMostKFrequency {

    public static int maxSubarrayLength(int[] nums, int k) {
        Map<Integer, Integer> freq = new HashMap<>();
        int left = 0, best = 0;
        for (int right = 0; right < nums.length; right++) {
            int c = freq.merge(nums[right], 1, Integer::sum); // add element, get new count
            while (c > k) {                                   // window invalid -> shrink left
                int removed = freq.merge(nums[left], -1, Integer::sum);
                if (removed == 0) freq.remove(nums[left]);
                left++;
                c = freq.getOrDefault(nums[right], 0);        // re-check offender's frequency
            }
            best = Math.max(best, right - left + 1);          // valid window length
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(maxSubarrayLength(new int[]{1, 2, 3, 1, 2, 3, 1, 2}, 2)); // expect 6
        System.out.println(maxSubarrayLength(new int[]{1, 1, 1, 1}, 2));              // expect 2
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Only the just-added element can violate the constraint, so it suffices to shrink
   until that element's frequency returns to <= k. Values can be up to 10^9, so use a map not an array. */
