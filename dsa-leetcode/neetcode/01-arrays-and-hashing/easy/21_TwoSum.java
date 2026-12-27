/*
Problem 21: Two Sum  [Arrays & Hashing | Easy]
LeetCode: 1 - https://leetcode.com/problems/two-sum/

--- PROBLEM STATEMENT ---
Given an array of integers `nums` and an integer `target`, return the indices of the
two numbers that add up to `target`. Each input has exactly one solution, and you may
not use the same element twice. The answer can be returned in any order.

Constraints:
  - 2 <= nums.length <= 10^4
  - -10^9 <= nums[i] <= 10^9
  - -10^9 <= target <= 10^9
  - Exactly one valid answer exists.

Example:
  Input:  nums = [2, 7, 11, 15], target = 9
  Output: [0, 1]
  Explanation: nums[0] + nums[1] == 2 + 7 == 9.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I'd try every pair of indices with a nested loop: for each i, scan every j > i and check
whether nums[i] + nums[j] equals target. The first matching pair is returned. This is
simple and uses no extra memory, but it inspects up to n*(n-1)/2 pairs, giving O(n^2)
time and O(1) space, which is too slow for large arrays.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that for each value x, the partner I need is exactly target - x, so I
can ask "have I already seen the complement?" in O(1) using a hash map. I make a single
pass, and for each nums[i] I check whether its complement is already in the map; if so I
return the stored index and i. Otherwise I record nums[i] -> i and continue. One pass,
O(n) time, O(n) space, and it naturally handles negatives and duplicates.
*/

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

class TwoSum {

    public int[] twoSum(int[] nums, int target) {
        // Map from a value we've already seen -> the index it appeared at.
        Map<Integer, Integer> seen = new HashMap<>();

        for (int i = 0; i < nums.length; i++) {
            int complement = target - nums[i]; // the value that would complete the pair

            // If we saw the complement earlier, those two indices are the answer.
            if (seen.containsKey(complement)) {
                return new int[]{seen.get(complement), i};
            }

            // Otherwise remember the current value and its index for future lookups.
            seen.put(nums[i], i);
        }

        return new int[]{}; // unreachable given the guarantee of exactly one solution
    }

    public static void main(String[] args) {
        TwoSum s = new TwoSum();
        System.out.println(Arrays.toString(s.twoSum(new int[]{2, 7, 11, 15}, 9))); // [0, 1]
        System.out.println(Arrays.toString(s.twoSum(new int[]{3, 2, 4}, 6)));      // [1, 2]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Check for the complement BEFORE
   inserting the current element so you never pair an element with itself. */
