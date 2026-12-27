/*
Problem 24: Count the Number of Fair Pairs  [Binary Search | Medium]
LeetCode: 2563 - https://leetcode.com/problems/count-the-number-of-fair-pairs/

--- PROBLEM STATEMENT ---
Given a 0-indexed integer array nums of size n and two integers lower and upper, return
the number of fair pairs. A pair (i, j) is fair if:
  0 <= i < j < n, and
  lower <= nums[i] + nums[j] <= upper.

Constraints:
  1 <= nums.length <= 1e5
  -1e9 <= nums[i] <= 1e9
  -1e9 <= lower <= upper <= 1e9

Example:
  Input: nums = [0,1,7,4,4,5], lower = 3, upper = 6
  Output: 6
  (Fair pairs: (0,3),(0,4),(0,5),(1,3),(1,4),(1,5))

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Check every pair (i, j) with i < j, compute nums[i] + nums[j], and count those whose sum
lies in [lower, upper]. That is O(N^2) pairs which with N up to 1e5 is ~1e10 operations,
far too slow. Pair order does not matter for the sum, so much of this work is unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Since a pair's sum is order-independent, sort the array; this lets us count pairs by sum
range using binary search. Define count(bound) = number of pairs with sum < bound. The
answer is count(upper + 1) - count(lower), i.e. pairs with sum <= upper minus pairs with
sum < lower. To compute count(bound), for each i look only at j > i and binary-search the
largest j whose nums[i] + nums[j] < bound within the suffix. Sorting is O(N log N) and
the counting pass is O(N log N).
*/

import java.util.Arrays;

class CountTheNumberOfFairPairs {

    long countFairPairs(int[] nums, int lower, int upper) {
        Arrays.sort(nums); // order within a pair is irrelevant for the sum, so sorting is safe
        // pairs with sum <= upper  minus  pairs with sum <= lower-1.
        return countLessOrEqual(nums, upper) - countLessOrEqual(nums, lower - 1);
    }

    // Counts pairs (i, j), i < j, with nums[i] + nums[j] <= bound, on a SORTED array.
    private long countLessOrEqual(int[] nums, int bound) {
        long count = 0;
        int lo = 0, hi = nums.length - 1;
        // Two-pointer counting (equivalent to a binary search per i, but O(N) total here).
        while (lo < hi) {
            if (nums[lo] + nums[hi] <= bound) {
                // All elements in (lo, hi] pair with lo to satisfy the bound -> add that many.
                count += hi - lo;
                lo++;          // move left pointer up to consider the next smallest base
            } else {
                hi--;          // sum too large; shrink from the right
            }
        }
        return count;
    }

    public static void main(String[] args) {
        CountTheNumberOfFairPairs s = new CountTheNumberOfFairPairs();
        System.out.println(s.countFairPairs(new int[]{0, 1, 7, 4, 4, 5}, 3, 6)); // 6
        System.out.println(s.countFairPairs(new int[]{1, 7, 9, 2, 5}, 11, 11));  // 1
    }
}

/* COMPLEXITY: Time O(N log N) (sort dominates; counting is O(N)), Space O(1) extra.
   TIPS/GOTCHAS: Return type must be long (count can exceed Integer.MAX_VALUE). The
   count = countLE(upper) - countLE(lower-1) trick converts a range into two prefix counts. */
