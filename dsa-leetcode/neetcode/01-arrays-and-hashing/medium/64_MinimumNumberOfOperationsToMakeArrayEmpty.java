/*
Problem 64: Minimum Number of Operations to Make Array Empty  [Arrays & Hashing | Medium]
LeetCode: 2870 - https://leetcode.com/problems/minimum-number-of-operations-to-make-array-empty/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array nums of positive integers. You may apply either operation any
number of times:
  - Delete two elements with EQUAL values.
  - Delete three elements with EQUAL values.
Return the MINIMUM number of operations to make the array empty, or -1 if impossible.
Constraints: 2 <= nums.length <= 10^5; 1 <= nums[i] <= 10^6.

Worked example:
    Input:  nums = [2,3,3,2,2,4,2,3,4]
    Output: 4
    (counts: 2->4, 3->3, 4->2. ops = ceil(4/3)+ceil(3/3)+ceil(2/3) = 2+1+1 = 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Group equal values together, then for each group try every combination of 2s and 3s that sums to
the group size, minimizing the count of operations. You could even search/DP over how many pairs
vs triples. This is more work than needed; each group is independent and has a clean closed form.

--- OPTIMAL (how I'd explain it in an interview) ---
Each value is handled independently, so count the frequency of every value. A group of size 1 can
never be emptied (no valid op), so return -1. Otherwise the minimum ops for a group of size f is
ceil(f/3): greedily use threes and let the remainder (1 or 2) be covered by one extra op of size
2 or 3. Sum ceil(f/3) over all groups. One pass to count, one pass over the counts.
*/

import java.util.HashMap;
import java.util.Map;

class MinimumNumberOfOperationsToMakeArrayEmpty {

    public int minOperations(int[] nums) {
        // count frequency of each value
        Map<Integer, Integer> freq = new HashMap<>();
        for (int n : nums) freq.merge(n, 1, Integer::sum);

        int ops = 0;
        for (int f : freq.values()) {
            if (f == 1) return -1;        // a lone element can't be removed by a 2- or 3-op
            ops += (f + 2) / 3;            // ceil(f/3) via integer math
        }
        return ops;
    }

    public static void main(String[] args) {
        MinimumNumberOfOperationsToMakeArrayEmpty s = new MinimumNumberOfOperationsToMakeArrayEmpty();
        System.out.println(s.minOperations(new int[]{2, 3, 3, 2, 2, 4, 2, 3, 4})); // 4
        System.out.println(s.minOperations(new int[]{2, 1, 2, 2, 3, 3}));          // -1 (value 1 appears once)
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the frequency map.
   TIPS/GOTCHAS: ceil(f/3) = (f+2)/3 in integer arithmetic. The only impossible case is a
   frequency of exactly 1; every other frequency >= 2 is coverable by 2s and 3s. */
