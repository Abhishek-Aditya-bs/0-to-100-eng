/*
Problem 03: Subarrays with K Different Integers  [Sliding Window | Hard]
LeetCode: 992 - https://leetcode.com/problems/subarrays-with-k-different-integers/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return the number of good subarrays of nums.
A good subarray is a contiguous subarray that contains exactly k distinct integers.
Constraints:
  - 1 <= nums.length <= 2 * 10^4
  - 1 <= nums[i], k <= nums.length
Example:
  Input:  nums = [1,2,1,2,3], k = 2
  Output: 7
  (good subarrays: [1,2],[2,1],[1,2],[2,1,2],[1,2,1],[1,2,1,2],[2,3])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subarray by picking a start and an end index, then count distinct values
inside using a hash set, and increment the answer whenever the distinct count equals k.
There are O(n^2) subarrays and counting distinct elements incrementally as the end grows
makes each start cost O(n), so total time is O(n^2). For n up to 2*10^4 this is around
4*10^8 operations, borderline-to-too-slow. Space is O(n) for the set.

--- OPTIMAL (how I'd explain it in an interview) ---
Counting "exactly k distinct" with a single sliding window is awkward because the window
cannot uniquely decide when to shrink. The trick is the identity exactly(k) = atMost(k) -
atMost(k-1). The helper atMost(m) counts subarrays with at most m distinct integers using a
standard variable-size window: expand right, and whenever distinct count exceeds m shrink
from the left; for each right pointer, (right - left + 1) new subarrays ending at right are
all valid, so add that to the total. Both helper calls are O(n), giving O(n) overall.
*/

import java.util.HashMap;

class SubarraysWithKDifferentIntegers {

    public int subarraysWithKDistinct(int[] nums, int k) {
        // exactly k = (at most k) - (at most k-1)
        return atMost(nums, k) - atMost(nums, k - 1);
    }

    // counts subarrays containing at most m distinct integers
    private int atMost(int[] nums, int m) {
        if (m < 0) return 0;
        HashMap<Integer, Integer> count = new HashMap<>();
        int left = 0, total = 0;
        for (int right = 0; right < nums.length; right++) {
            count.merge(nums[right], 1, Integer::sum);     // include nums[right]
            // shrink until at most m distinct values remain in the window
            while (count.size() > m) {
                int lv = nums[left];
                count.merge(lv, -1, Integer::sum);
                if (count.get(lv) == 0) count.remove(lv);   // value fully left the window
                left++;
            }
            // every subarray ending at `right` with start in [left..right] is valid
            total += right - left + 1;
        }
        return total;
    }

    public static void main(String[] args) {
        SubarraysWithKDifferentIntegers sol = new SubarraysWithKDifferentIntegers();
        System.out.println(sol.subarraysWithKDistinct(new int[]{1,2,1,2,3}, 2)); // 7
        System.out.println(sol.subarraysWithKDistinct(new int[]{1,2,1,3,4}, 3)); // 3
    }
}

/* COMPLEXITY: Time O(n) (two linear passes), Space O(k) for the count map.
   TIPS/GOTCHAS: The exactly(k)=atMost(k)-atMost(k-1) decomposition is the key insight;
   remove a key from the map when its count hits 0 so map.size() = true distinct count. */
